package com.example.core.data.repository

import com.example.core.bibliographic.network.ContributorEnrichmentSource
import com.example.core.bibliographic.network.HttpContributorEnrichmentSource
import com.example.core.bibliographic.network.OpenLibraryAuthorData
import com.example.core.bibliographic.network.WikidataAuthorData
import com.example.core.data.local.db.ContributorDao
import com.example.core.data.local.db.ContributorEntity
import com.example.core.data.local.media.ContributorPhotoReference
import com.example.core.data.local.media.ContributorPhotoReferences
import com.example.core.data.local.media.ContributorPhotoStorage
import com.example.core.data.local.media.InternalContributorPhotoStorage
import com.example.core.data.local.media.StoredContributorPhoto
import com.example.core.model.CandidateContributor
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

enum class ContributorEnrichmentOutcome {
  /**
   * The attempt changed the local row (merged data and/or a validated
   * cross-reference). [ContributorEnrichmentResult.isPartial] says whether
   * the aggregate source result was nevertheless incomplete.
   */
  ENRICHED,

  /**
   * Sources answered but nothing changed: either they had nothing usable or
   * what they offered did not replace local data. Existing data is preserved.
   * [ContributorEnrichmentResult.isPartial] distinguishes a partial aggregate
   * (for example one applicable source failed) from a complete/empty answer.
   */
  NO_DATA,

  /** Identity is UNRESOLVED or CONFLICT: automatic enrichment is forbidden. */
  SKIPPED_IDENTITY,

  /** Confirmed state but no valid OLID/QID persisted. */
  SKIPPED_NO_IDENTIFIER,

  /** Enriched recently enough; re-entry does not query again. */
  SKIPPED_FRESH,

  /** OLID and QID cross-references disagree; row marked CONFLICT, nothing merged. */
  CONFLICT_DETECTED,

  /**
   * Total failure of the consulted sources; local editorial data is preserved
   * and only the retry/backoff base is recorded. A partial aggregate is never
   * reported as FAILED: it is ENRICHED or NO_DATA with
   * [ContributorEnrichmentResult.isPartial] set.
   */
  FAILED,

  NOT_FOUND,
}

data class ContributorEnrichmentResult(
  val outcome: ContributorEnrichmentOutcome,
  val contributor: ContributorEntity? = null,
  /**
   * Marco 5B.2: the aggregate attempt was partial — at least one applicable
   * source answered while another applicable source failed, was not consulted
   * (licensed-photo discovery consults Wikidata only), or a newly validated
   * cross-reference made a second source applicable whose fetch then failed.
   * False for complete, empty, total-failure and skipped attempts.
   */
  val isPartial: Boolean = false,
)

/**
 * On-demand biographical enrichment for contributors with confirmed external
 * identity. The future Author Detail screen calls this on opening while local
 * data is already visible; this service only fills/refreshes editorial fields
 * in the background.
 *
 * Hard rules:
 * - Only CONFIRMED_EXTERNAL rows are enriched automatically. UNRESOLVED and
 *   CONFLICT rows are never queried, and lookup is by OLID/QID only, never by
 *   name.
 * - Contributors are never merged here and identifiers are never copied to
 *   aliases. Marco 5B.1: a cross-reference declared by the already confirmed
 *   source itself may complete the OLID/QID pair on the canonical row, but
 *   only through the Marco 5A ownership validation. A contradiction or an
 *   identifier owned by another group marks the row CONFLICT and merges
 *   nothing; name matching never creates identity.
 * - Manually customized editorial data is never overwritten; external data
 *   only fills absent fields on customized rows. On non-customized rows a
 *   refresh may update fields, but empty/partial/failed responses never erase
 *   existing values.
 * - Biography selection is deterministic by tier, evaluating the Open
 *   Library candidate, the Wikidata candidate and the existing text:
 *   substantial Portuguese > substantial unknown/other language > short
 *   Portuguese > short unknown/other language. Substantial means at least
 *   240 characters or at least 40 words. A refresh may replace the existing
 *   biography only with a candidate of the same or a higher tier (so a short
 *   Wikidata description never downgrades a substantial Open Library text,
 *   while a same-tier source correction is accepted). A present customized
 *   biography is untouchable; an absent one may be filled. Fragments from
 *   different sources are never mixed into an artificial biography, nothing
 *   is machine-translated, and an undeclared Open Library language stays
 *   null — it is never invented.
 * - Freshness (Marco 5B.2) reuses the existing lastEnrichmentAtEpochMillis
 *   column with no schema change. The field is the base of the last attempt
 *   from which eligibility is measured, not necessarily the attempt instant:
 *   a complete attempt stamps `now` (eligible again after the 30-day
 *   freshness window), while a partial/empty/total-failure attempt stamps
 *   `now - freshnessMillis + retryWindow` (24 hours / 7 days / 1 hour), so
 *   the single existing freshness check yields exactly that retry window.
 *   Classification is over the aggregate of applicable sources — a source is
 *   applicable when its identifier is present after cross-reference
 *   completion. Partial, empty and failed attempts never erase valid local
 *   data; a total failure records only the backoff base.
 * - Photographs come only from the confirmed identifier and coexist as
 *   independently provenanced references. A Commons photograph with a known
 *   compatible license and complete attribution is preferred and stored in
 *   app-private persistent storage for offline use. An Open Library
 *   photograph without a declared license remains a remote reference with
 *   provenance and is never downloaded permanently or represented as
 *   offline. Load failures never delete a reference.
 */
class ContributorEnrichmentRepository(
  private val contributorDao: ContributorDao,
  private val source: ContributorEnrichmentSource,
  private val photoStorage: ContributorPhotoStorage? = null,
  private val clock: () -> Long = { System.currentTimeMillis() },
  private val freshnessMillis: Long = DEFAULT_FRESHNESS_MILLIS,
  identityRepository: ContributorIdentityRepository? = null,
) {
  private val identityRepository =
    identityRepository ?: ContributorIdentityRepository(contributorDao)
  private val inFlightLocks = ConcurrentHashMap<Long, Mutex>()

  /**
   * Marco 5B.2.1: licensed-photo discovery attempts already made in this
   * process, keyed by contributor id to the complete-attempt stamp they
   * were made against. Discovery never moves that stamp (it must neither
   * shorten nor renew the complete window), so without this guard every
   * opening inside the window would repeat the consultation. A new
   * complete stamp re-arms discovery; a process restart allows one more
   * attempt, which is bounded and never a cycle.
   */
  private val discoveryAttemptedStamps = ConcurrentHashMap<Long, Long>()

  /**
   * One targeted grammatical-gender backfill attempt per contributor and
   * freshness stamp in this process. It preserves the stamp exactly, so
   * without this guard an author whose Wikidata entity declares no P21
   * (or a failed consultation) would be queried on every opening.
   */
  private val genderBackfillAttemptedStamps = ConcurrentHashMap<Long, Long>()

  /**
   * Marco 5B.3 P1: photograph materialization attempts already made in
   * this process, keyed by contributor, reference source and reference.
   * A failed download is not retried on every profile opening or
   * recomposition in the same session; a process restart allows one more
   * attempt, an explicit manual refresh always may retry, and a new
   * reference is never blocked by an earlier reference's failure. Success
   * clears the entry. Nothing here is persisted and freshness (5B.2) is
   * untouched. Concurrent calls for one contributor are already
   * serialized by [inFlightLocks]; the set itself is concurrent.
   */
  private val materializationAttempted = ConcurrentHashMap.newKeySet<String>()

  private fun materializationKey(
    contributorId: Long,
    item: ContributorPhotoReference,
  ): String = "$contributorId|${item.source}|${item.reference}"

  suspend fun enrichIfNeeded(
    contributorId: Long,
    forceRefresh: Boolean = false,
  ): ContributorEnrichmentResult {
    // Marco 5A: aliases never query independently. Any member id resolves
    // to the canonical row, which alone owns identifiers and enrichment.
    val canonical = contributorDao.resolveCanonicalRow(contributorId)
      ?: return ContributorEnrichmentResult(ContributorEnrichmentOutcome.NOT_FOUND)
    val lock = inFlightLocks.getOrPut(canonical.id) { Mutex() }
    return lock.withLock { enrichLocked(canonical.id, forceRefresh) }
  }

  /**
   * Targeted backfill for authors confirmed before grammatical gender was
   * persisted. Sequential and bounded to canonical confirmed rows missing
   * the field; [enrichIfNeeded] preserves the freshness stamp and refuses
   * unresolved/conflict identities. A failure for one author never stops
   * the others or erases local data.
   */
  suspend fun backfillMissingGrammaticalGender(): Int {
    var attempted = 0
    for (row in contributorDao.getContributorsWithExternalIds()) {
      if (row.canonicalContributorId != null ||
        row.identityResolutionState != ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL ||
        !row.grammaticalGender.isNullOrBlank()
      ) {
        continue
      }
      val ids = parseExternalIds(row.externalIdsJson).orEmpty()
      val hasIdentifier =
        ids[CandidateContributor.KEY_WIKIDATA_AUTHOR]
          ?.trim()?.let { HttpContributorEnrichmentSource.QID_REGEX.matches(it) } == true ||
          ids[CandidateContributor.KEY_OPENLIBRARY_AUTHOR]
            ?.trim()?.removePrefix("/authors/")
            ?.let { HttpContributorEnrichmentSource.OLID_REGEX.matches(it) } == true
      if (!hasIdentifier) continue
      attempted++
      try {
        enrichIfNeeded(row.id)
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        // Bounded background backfill: local data stays as it was and the
        // next process/manual refresh may try again.
      }
    }
    return attempted
  }

  private suspend fun enrichLocked(
    contributorId: Long,
    forceRefresh: Boolean,
  ): ContributorEnrichmentResult {
    var row =
      contributorDao.getContributorById(contributorId)
        ?: return ContributorEnrichmentResult(ContributorEnrichmentOutcome.NOT_FOUND)

    if (row.identityResolutionState != ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL) {
      return ContributorEnrichmentResult(ContributorEnrichmentOutcome.SKIPPED_IDENTITY, row)
    }

    val now = clock()

    // Rows enriched before Marco 4A may already carry a licensed Commons
    // reference without a local file. Materialize it without re-querying the
    // bibliographic sources, even inside the freshness window.
    val ensured = ensureLocalPhoto(row, now, allowRetry = forceRefresh)
    if (ensured.row != row) {
      val storedNewPhoto =
        photoLocalPaths(ensured.row).any { it !in photoLocalPaths(row) }
      row = ensured.row
      if (storedNewPhoto && !forceRefresh && !row.grammaticalGender.isNullOrBlank()) {
        return ContributorEnrichmentResult(ContributorEnrichmentOutcome.ENRICHED, row)
      }
    }

    val ids = parseExternalIds(row.externalIdsJson).orEmpty()
    var olid =
      ids[CandidateContributor.KEY_OPENLIBRARY_AUTHOR]
        ?.trim()?.removePrefix("/authors/")
        ?.takeIf { HttpContributorEnrichmentSource.OLID_REGEX.matches(it) }
    var qid =
      ids[CandidateContributor.KEY_WIKIDATA_AUTHOR]
        ?.trim()?.takeIf { HttpContributorEnrichmentSource.QID_REGEX.matches(it) }
    if (olid == null && qid == null) {
      return ContributorEnrichmentResult(
        ContributorEnrichmentOutcome.SKIPPED_NO_IDENTIFIER,
        row,
      )
    }

    val last = row.lastEnrichmentAtEpochMillis
    val stampAge = last?.let { now - it }
    val fresh = !forceRefresh && stampAge != null && stampAge in 0 until freshnessMillis
    // Marco 5B.2: retry-encoded stamps (partial/empty/failure) sit in the
    // final EMPTY_RETRY_MILLIS slice of the freshness window by construction.
    // Licensed-photo discovery may bypass freshness only before that slice;
    // inside it the encoded retry window itself governs, so a discovery
    // attempt is not repeated on every opening while its retry is pending.
    // A genuine complete stamp in that final slice simply waits for the
    // full refresh, which consults Wikidata anyway.
    val needsLicensedPhotoDiscovery =
      fresh &&
        (stampAge ?: Long.MAX_VALUE) < freshnessMillis - EMPTY_RETRY_MILLIS &&
        discoveryAttemptedStamps[row.id] != last &&
        needsLicensedPhotoDiscovery(row, qid)
    if (needsLicensedPhotoDiscovery) {
      last?.let { discoveryAttemptedStamps[row.id] = it }
    }
    // Authors confirmed before P21 was persisted get one targeted
    // consultation inside the freshness window instead of waiting up to
    // 30 days. Like photo discovery it preserves the stamp exactly and
    // is attempted once per process/stamp when P21 is absent or fails.
    val needsGenderBackfill =
      fresh &&
        row.grammaticalGender.isNullOrBlank() &&
        genderBackfillAttemptedStamps[row.id] != last
    if (needsGenderBackfill) {
      genderBackfillAttemptedStamps[row.id] = last!!
    }
    val complementaryAttempt = needsLicensedPhotoDiscovery || needsGenderBackfill
    if (fresh && !complementaryAttempt) {
      return ContributorEnrichmentResult(ContributorEnrichmentOutcome.SKIPPED_FRESH, row)
    }

    // Inside the freshness window, a missing offline photograph or missing
    // declared grammatical gender is the only reason to consult a source
    // again. Wikidata is consulted directly when its QID is known; Open
    // Library is consulted only to discover a declared QID when needed.
    // Marco
    // 5B.2.1: such a complementary attempt preserves the complete window
    // exactly — it neither shortens the remaining eligibility nor renews
    // it, and it never stamps a complete biographic success. The result is
    // still classified (partial/empty/failed) for feedback, but the stamp
    // written is the original complete stamp.
    var openLibraryConsulted = false
    var wikidataConsulted = false
    var openLibrary =
      if (complementaryAttempt && qid != null) {
        null
      } else {
        olid?.let {
          openLibraryConsulted = true
          source.fetchOpenLibraryAuthor(it)
        }
      }
    var wikidata =
      qid?.let {
        wikidataConsulted = true
        source.fetchWikidataAuthor(it)
      }

    // Marco 5B.1 cross-reference completion. Only the identifier declared
    // by the already confirmed source is offered, and only for the missing
    // side of the pair. Persistence goes through the 5A identity layer:
    // existing identifiers are preserved, aliases receive nothing, and an
    // identifier owned by another canonical group is a conflict, never a
    // copy or an automatic local association.
    var crossReferenceAdded = false
    val declaredOlid =
      if (olid == null) {
        wikidata?.openLibraryId?.trim()?.removePrefix("/authors/")
          ?.takeIf { HttpContributorEnrichmentSource.OLID_REGEX.matches(it) }
      } else {
        null
      }
    val declaredQid =
      if (qid == null) {
        openLibrary?.wikidataQid?.trim()
          ?.takeIf { HttpContributorEnrichmentSource.QID_REGEX.matches(it) }
      } else {
        null
      }
    if (declaredOlid != null || declaredQid != null) {
      if (!stillCanonicalSnapshot(row)) {
        return ContributorEnrichmentResult(ContributorEnrichmentOutcome.FAILED, row)
      }
      val confirmation =
        identityRepository.confirmExternalIdentity(
          contributorId = row.id,
          openLibraryOlid = declaredOlid,
          wikidataQid = declaredQid,
        )
      if (!confirmation.succeeded) {
        contributorDao.updateContributorIdentityState(
          row.id,
          ContributorEntity.IDENTITY_CONFLICT,
        )
        return ContributorEnrichmentResult(
          ContributorEnrichmentOutcome.CONFLICT_DETECTED,
          row.copy(identityResolutionState = ContributorEntity.IDENTITY_CONFLICT),
        )
      }
      crossReferenceAdded = true
      olid = olid ?: declaredOlid
      qid = qid ?: declaredQid
      row = contributorDao.getContributorById(row.id) ?: row
      // The newly validated identifier makes the other source accessible in
      // this same enrichment. Its failure does not undo the validated
      // cross-reference or discard the first source's data.
      if (declaredQid != null && wikidata == null) {
        wikidataConsulted = true
        wikidata = source.fetchWikidataAuthor(declaredQid)
      }
      if (declaredOlid != null && openLibrary == null && !complementaryAttempt) {
        openLibraryConsulted = true
        openLibrary = source.fetchOpenLibraryAuthor(declaredOlid)
      }
    }

    if (openLibrary == null && wikidata == null) {
      // Marco 5B.2 total failure: every consulted source failed to answer
      // (in licensed-photo discovery that is Wikidata alone). Valid local
      // data is preserved; only the 1-hour backoff base is recorded, as a
      // safe empty merge of the current row's own editorial fields — there
      // is no timestamp-only DAO write and none is added. If the canonical
      // snapshot moved while sources were answering (association, conflict
      // or customization), that change wins and nothing is stamped.
      if (!stillCanonicalSnapshot(row)) {
        return ContributorEnrichmentResult(ContributorEnrichmentOutcome.FAILED, row)
      }
      val current = contributorDao.getContributorById(row.id) ?: row
      val stamped =
        current.copy(
          lastEnrichmentAtEpochMillis =
            if (complementaryAttempt) {
              // A failed complementary consultation does not invalidate
              // the previous complete success.
              current.lastEnrichmentAtEpochMillis
            } else {
              attemptStamp(AttemptClassification.FAILED, now)
            },
        )
      contributorDao.updateContributorEnrichment(
        id = stamped.id,
        biography = stamped.biography,
        biographySource = stamped.biographySource,
        biographyLanguage = stamped.biographyLanguage,
        birthDateText = stamped.birthDateText,
        deathDateText = stamped.deathDateText,
        nationality = stamped.nationality,
        occupationsJson = stamped.occupationsJson,
        occupationSource = stamped.occupationSource,
        grammaticalGender = stamped.grammaticalGender,
        grammaticalGenderSource = stamped.grammaticalGenderSource,
        photoReference = stamped.photoReference,
        photoSource = stamped.photoSource,
        photoLocalPath = stamped.photoLocalPath,
        photoLocalStoredAtEpochMillis = stamped.photoLocalStoredAtEpochMillis,
        photoReferencesJson = stamped.photoReferencesJson,
        lastEnrichmentAtEpochMillis = stamped.lastEnrichmentAtEpochMillis,
      )
      return ContributorEnrichmentResult(ContributorEnrichmentOutcome.FAILED, stamped)
    }

    if (!stillCanonicalSnapshot(row)) {
      return ContributorEnrichmentResult(ContributorEnrichmentOutcome.FAILED, row)
    }

    // Compatibility gate before combining sources: each source may declare
    // the other's identifier. Absence of a cross-reference is not a
    // contradiction (the pair was captured together bibliographically), but
    // a declared cross-reference pointing elsewhere is.
    val crossConflict =
      (openLibrary?.wikidataQid != null && qid != null && openLibrary.wikidataQid != qid) ||
        (wikidata?.openLibraryId != null && olid != null && wikidata.openLibraryId != olid)
    if (crossConflict) {
      contributorDao.updateContributorIdentityState(
        row.id,
        ContributorEntity.IDENTITY_CONFLICT,
      )
      return ContributorEnrichmentResult(
        ContributorEnrichmentOutcome.CONFLICT_DETECTED,
        row.copy(identityResolutionState = ContributorEntity.IDENTITY_CONFLICT),
      )
    }

    // Aggregate classification over the sources applicable after
    // cross-reference completion. A second source that became applicable
    // through a validated cross-reference and then failed makes the attempt
    // partial (24-hour retry), never a total failure and never complete.
    val classification =
      classifyAttempt(
        openLibraryApplicable = olid != null,
        wikidataApplicable = qid != null,
        openLibraryConsulted = openLibraryConsulted,
        wikidataConsulted = wikidataConsulted,
        openLibrary = openLibrary,
        wikidata = wikidata,
        crossReferenceAdded = crossReferenceAdded,
        licensedPhotoDiscoveryOnly = complementaryAttempt,
      )
    val plan =
      merge(
        row,
        openLibrary,
        wikidata,
        now,
        // Discovery preserves the original complete stamp exactly.
        if (complementaryAttempt) {
          row.lastEnrichmentAtEpochMillis
        } else {
          attemptStamp(classification, now)
        },
        completeAttempt = classification == AttemptClassification.COMPLETE,
        manualRefresh = forceRefresh,
        attemptedMaterializationKeys = ensured.attemptedKeys,
      )
    val merged = plan.contributor
    if (!stillCanonicalSnapshot(row)) {
      plan.downloadedPhotos.forEach { stored ->
        deleteCreatedPhotoIfUnreferenced(stored, photoLocalPaths(row))
      }
      return ContributorEnrichmentResult(ContributorEnrichmentOutcome.FAILED, row)
    }
    contributorDao.updateContributorEnrichment(
      id = merged.id,
      biography = merged.biography,
      biographySource = merged.biographySource,
      biographyLanguage = merged.biographyLanguage,
      birthDateText = merged.birthDateText,
      deathDateText = merged.deathDateText,
      nationality = merged.nationality,
      occupationsJson = merged.occupationsJson,
      occupationSource = merged.occupationSource,
      grammaticalGender = merged.grammaticalGender,
      grammaticalGenderSource = merged.grammaticalGenderSource,
      photoReference = merged.photoReference,
      photoSource = merged.photoSource,
      photoLocalPath = merged.photoLocalPath,
      photoLocalStoredAtEpochMillis = merged.photoLocalStoredAtEpochMillis,
      photoReferencesJson = merged.photoReferencesJson,
      lastEnrichmentAtEpochMillis = merged.lastEnrichmentAtEpochMillis,
    )
    // A replaced invalid file is removed only after the database points at
    // its validated replacement. Files still referenced by any photograph
    // in the collection are never deleted here.
    plan.previousLocalPathsToDelete.forEach { path ->
      deleteReplacedInvalidPhoto(path, photoLocalPaths(merged))
    }
    if (photoLocalPaths(merged).any { it !in photoLocalPaths(row) }) {
      cleanupPhotoOrphans()
    }
    val changed =
      crossReferenceAdded ||
        merged.copy(lastEnrichmentAtEpochMillis = row.lastEnrichmentAtEpochMillis) != row
    return ContributorEnrichmentResult(
      outcome =
        if (changed) ContributorEnrichmentOutcome.ENRICHED
        else ContributorEnrichmentOutcome.NO_DATA,
      contributor = merged,
      isPartial = classification == AttemptClassification.PARTIAL,
    )
  }

  /**
   * Marco 5A.1: after any network/download step, the row must still be the
   * same canonical, confirmed identity with the same identifiers and
   * customization state before anything is persisted. Association or a
   * conflict marked while sources were answering wins over enrichment.
   */
  private suspend fun stillCanonicalSnapshot(snapshot: ContributorEntity): Boolean {
    val current = contributorDao.getContributorById(snapshot.id) ?: return false
    return current.canonicalContributorId == null &&
      current.identityResolutionState ==
        ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL &&
      current.externalIdsJson == snapshot.externalIdsJson &&
      current.isEditorialDataCustomized == snapshot.isEditorialDataCustomized
  }

  private suspend fun needsLicensedPhotoDiscovery(
    row: ContributorEntity,
    qid: String?,
  ): Boolean {
    if (photoStorage == null || qid == null) return false
    if (row.hasProtectedCustomizedPhotoPackage()) return false
    val references = effectivePhotoReferences(row)
    if (references.any { it.downloadAllowed && isLocalPhotoValid(row.id, it) }) {
      return false
    }
    // A known downloadable candidate is materialized by ensureLocalPhoto;
    // only an author with no such candidate needs Wikidata discovery.
    return references.none { it.downloadAllowed }
  }

  private data class EnsuredLocalPhoto(
    val row: ContributorEntity,
    val attemptedKeys: Set<String> = emptySet(),
  )

  /**
   * Downloads already-persisted licensed photographs, if needed. Every
   * reference keeps its own local file. A valid existing file is reused
   * without network access.
   *
   * Marco 5B.3 P1/P1.1: a failed attempt is remembered for the rest of
   * the process (unless [allowRetry], an explicit manual refresh) so
   * opening the profile again, online or offline, does not repeat the
   * download. Cancellation is never recorded as a failure. Failure never
   * clears, replaces or invalidates the previously persisted local path,
   * provenance or metadata: the reference is only repointed after the new
   * file was downloaded and validated by storage, and a transient network
   * failure never becomes definitive absence. Automatic opening stops
   * after the first newly materialized photograph, as before; an explicit
   * manual refresh reaches every eligible reference in fallback order.
   */
  private suspend fun ensureLocalPhoto(
    row: ContributorEntity,
    now: Long,
    allowRetry: Boolean = false,
  ): EnsuredLocalPhoto {
    // A protected customized package is never downloaded over, cleared or
    // deleted, whichever component of it is present.
    if (row.hasProtectedCustomizedPhotoPackage()) return EnsuredLocalPhoto(row)
    val storage = photoStorage ?: return EnsuredLocalPhoto(row)
    var references = effectivePhotoReferences(row)
    var changed = false
    val attemptedKeys = mutableSetOf<String>()
    val storedPhotos = mutableListOf<StoredContributorPhoto>()
    for (item in references.filter { it.downloadAllowed }) {
      val key = materializationKey(row.id, item)
      if (isLocalPhotoValid(row.id, item)) {
        materializationAttempted.remove(key)
        continue
      }
      if (!allowRetry && key in materializationAttempted) continue
      attemptedKeys += key
      val downloadUrl = photoDisplayUrl(item.reference)
      val stored =
        downloadUrl?.let { storePhoto(storage, row.id, item.reference, it) }
      if (stored != null) {
        storedPhotos += stored
        if (!stillCanonicalSnapshot(row)) {
          storedPhotos.forEach {
            deleteCreatedPhotoIfUnreferenced(it, photoLocalPaths(row))
          }
          return EnsuredLocalPhoto(row, attemptedKeys)
        }
        materializationAttempted.remove(key)
        references =
          references.map {
            if (it.reference == item.reference) {
              it.copy(localPath = stored.path, localStoredAtEpochMillis = now)
            } else {
              it
            }
          }
        changed = true
        if (!allowRetry) break
      } else {
        // Failure: remember the attempt for this session and leave the
        // persisted item exactly as it was.
        materializationAttempted += key
      }
    }
    if (!changed) return EnsuredLocalPhoto(row, attemptedKeys)
    if (!stillCanonicalSnapshot(row)) {
      storedPhotos.forEach {
        deleteCreatedPhotoIfUnreferenced(it, photoLocalPaths(row))
      }
      return EnsuredLocalPhoto(row, attemptedKeys)
    }
    val updated = row.withPhotoReferences(references)
    contributorDao.updateContributorLocalPhoto(
      id = row.id,
      photoReference = updated.photoReference,
      photoSource = updated.photoSource,
      photoLocalPath = updated.photoLocalPath,
      photoLocalStoredAtEpochMillis = updated.photoLocalStoredAtEpochMillis,
      photoReferencesJson = updated.photoReferencesJson,
    )
    cleanupPhotoOrphans()
    return EnsuredLocalPhoto(updated, attemptedKeys)
  }

  /**
   * Stores one photograph, converting ordinary storage/network failure to
   * null. Cancellation keeps its coroutine semantics and is never
   * converted into a materialization failure or recorded in the guard.
   */
  private suspend fun storePhoto(
    storage: ContributorPhotoStorage,
    contributorId: Long,
    reference: String,
    downloadUrl: String,
  ): StoredContributorPhoto? =
    try {
      storage.store(contributorId, reference, downloadUrl)
    } catch (e: CancellationException) {
      throw e
    } catch (_: Throwable) {
      null
    }

  /**
   * Deletes only a file this operation created and that no persisted row
   * references. A valid pre-existing file ([StoredContributorPhoto
   * .alreadyExisted]), a path already claimed by the snapshot, and a path
   * another current row references are never removed because a snapshot
   * changed, an operation was cancelled, or operations raced. When
   * ownership/reference cannot be proven, the file is left for the
   * age-gated orphan cleanup instead of being deleted speculatively.
   */
  private suspend fun deleteCreatedPhotoIfUnreferenced(
    stored: StoredContributorPhoto,
    protectedPaths: Set<String>,
  ) {
    if (stored.alreadyExisted || stored.path in protectedPaths) return
    val storage = photoStorage ?: return
    val currentPaths =
      try {
        contributorDao.getContributorPhotoStorageRows().flatMap { row ->
          buildList {
            row.photoLocalPath?.let { add(it) }
            ContributorPhotoReferences.parse(row.photoReferencesJson)
              .mapNotNullTo(this) { it.localPath }
          }
        }.toSet()
      } catch (e: CancellationException) {
        throw e
      } catch (_: Throwable) {
        return
      }
    if (stored.path in currentPaths) return
    try {
      storage.deleteManaged(stored.path)
    } catch (e: CancellationException) {
      throw e
    } catch (_: Throwable) {
      // Age-gated orphan cleanup remains the fallback.
    }
  }

  /**
   * After the database points at a validated replacement, a previous path
   * is removed only when it is no longer referenced and is not a valid
   * photograph. A valid pre-existing file is never deleted by this
   * operation; orphan cleanup owns genuinely unreferenced files.
   */
  private suspend fun deleteReplacedInvalidPhoto(
    path: String,
    referencedPaths: Set<String>,
  ) {
    if (path in referencedPaths) return
    val storage = photoStorage ?: return
    try {
      if (storage.resolveValidFile(path) == null) {
        storage.deleteManaged(path)
      }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Throwable) {
      // Age-gated orphan cleanup remains the fallback.
    }
  }

  private suspend fun isLocalPhotoValid(
    contributorId: Long,
    item: ContributorPhotoReference,
  ): Boolean {
    val storage = photoStorage ?: return false
    val localPath = item.localPath ?: return false
    if (File(localPath).name !=
      InternalContributorPhotoStorage.fileNameFor(contributorId, item.reference)
    ) {
      return false
    }
    return storage.resolveValidFile(localPath) != null
  }

  private suspend fun cleanupPhotoOrphans() {
    val storage = photoStorage ?: return
    try {
      val validPaths =
        contributorDao.getContributorPhotoStorageRows().flatMap { stored ->
          buildList {
            stored.photoLocalPath?.let { add(it) }
            ContributorPhotoReferences.parse(stored.photoReferencesJson)
              .mapNotNullTo(this) { it.localPath }
          }
        }.toSet()
      storage.cleanupOrphans(validPaths)
    } catch (e: CancellationException) {
      throw e
    } catch (_: Throwable) {
      // Orphan cleanup is opportunistic and age-gated.
    }
  }

  private fun effectivePhotoReferences(
    row: ContributorEntity
  ): List<ContributorPhotoReference> =
    ContributorPhotoReferences.effective(
      photoReferencesJson = row.photoReferencesJson,
      photoReference = row.photoReference,
      photoSource = row.photoSource,
      photoLocalPath = row.photoLocalPath,
      photoLocalStoredAtEpochMillis = row.photoLocalStoredAtEpochMillis,
    )

  private fun photoLocalPaths(row: ContributorEntity): Set<String> =
    buildSet {
      row.photoLocalPath?.let { add(it) }
      effectivePhotoReferences(row).mapNotNullTo(this) { it.localPath }
    }

  /**
   * Writes the collection as source of truth and mirrors its first item
   * into the legacy single-photo columns.
   */
  private fun ContributorEntity.withPhotoReferences(
    references: List<ContributorPhotoReference>
  ): ContributorEntity {
    val normalized = ContributorPhotoReferences.normalize(references)
    val primary = normalized.firstOrNull()
    return copy(
      photoReference = primary?.reference,
      photoSource = primary?.let { ContributorPhotoReferences.encodeLegacySource(it) },
      photoLocalPath = primary?.localPath,
      photoLocalStoredAtEpochMillis = primary?.localStoredAtEpochMillis,
      photoReferencesJson = ContributorPhotoReferences.encode(normalized),
    )
  }

  /**
   * Marco 5B.2 aggregate outcome of one attempt, over every applicable
   * source (identifier present after cross-reference completion):
   * - COMPLETE: every applicable source answered and at least one carried
   *   usable data (or a cross-reference was validated). Retry after the full
   *   freshness window (30 days by default).
   * - PARTIAL: at least one applicable source answered with usable data
   *   while another applicable source failed or was not consulted, or a
   *   licensed-photo-discovery attempt (Wikidata only) found data. Also an
   *   answered-but-empty source beside a failed applicable source, because
   *   the failed source might have carried data. Retry after 24 hours.
   * - EMPTY: consulted sources answered but none carried usable data and no
   *   applicable source failed. Retry after 7 days.
   * - FAILED: no consulted source answered. Retry after 1 hour.
   */
  private enum class AttemptClassification {
    COMPLETE,
    PARTIAL,
    EMPTY,
    FAILED,
  }

  private fun classifyAttempt(
    openLibraryApplicable: Boolean,
    wikidataApplicable: Boolean,
    openLibraryConsulted: Boolean,
    wikidataConsulted: Boolean,
    openLibrary: OpenLibraryAuthorData?,
    wikidata: WikidataAuthorData?,
    crossReferenceAdded: Boolean,
    licensedPhotoDiscoveryOnly: Boolean,
  ): AttemptClassification {
    val answered =
      (openLibraryConsulted && openLibrary != null) ||
        (wikidataConsulted && wikidata != null)
    if (!answered) return AttemptClassification.FAILED
    val anyApplicableFailed =
      (openLibraryApplicable && openLibraryConsulted && openLibrary == null) ||
        (wikidataApplicable && wikidataConsulted && wikidata == null) ||
        // Marco 5B.2.1: the entity answered but a necessary subquery
        // (labels, Commons license) failed technically, so declared data
        // may be missing. That is partial, never complete. A legitimately
        // empty subquery answer does not set this flag.
        wikidata?.hasIncompleteSubqueries == true
    val anyApplicableUnconsulted =
      (openLibraryApplicable && !openLibraryConsulted) ||
        (wikidataApplicable && !wikidataConsulted)
    val hasUsableData =
      crossReferenceAdded ||
        openLibrary?.hasUsableData() == true ||
        wikidata?.hasUsableData() == true
    return when {
      // Empty beside a failed applicable source is partial knowledge, not
      // an empty aggregate: the failed source might have carried data.
      !hasUsableData && !anyApplicableFailed -> AttemptClassification.EMPTY
      anyApplicableFailed ||
        anyApplicableUnconsulted ||
        licensedPhotoDiscoveryOnly -> AttemptClassification.PARTIAL
      else -> AttemptClassification.COMPLETE
    }
  }

  /**
   * Encodes the retry window into the existing timestamp column:
   * `now - freshnessMillis + retryWindow`, with a complete attempt stamping
   * `now` itself. The stored value is therefore the eligibility base of the
   * last attempt; its duration until re-eligibility depends on the result.
   */
  private fun attemptStamp(
    classification: AttemptClassification,
    now: Long,
  ): Long =
    when (classification) {
      AttemptClassification.COMPLETE -> now
      AttemptClassification.PARTIAL -> now - freshnessMillis + PARTIAL_RETRY_MILLIS
      AttemptClassification.EMPTY -> now - freshnessMillis + EMPTY_RETRY_MILLIS
      AttemptClassification.FAILED -> now - freshnessMillis + FAILURE_RETRY_MILLIS
    }

  /** Editorially usable payload; identity declarations alone do not count. */
  private fun OpenLibraryAuthorData.hasUsableData(): Boolean =
    !biography.isNullOrBlank() ||
      !birthDateText.isNullOrBlank() ||
      !deathDateText.isNullOrBlank() ||
      photoIds.any { it > 0 }

  private fun WikidataAuthorData.hasUsableData(): Boolean =
    !description.isNullOrBlank() ||
      !birthDateText.isNullOrBlank() ||
      !deathDateText.isNullOrBlank() ||
      !nationality.isNullOrBlank() ||
      occupations.any { it.isNotBlank() } ||
      grammaticalGender != null ||
      !imageFileName.isNullOrBlank()

  /**
   * Marco 5B.2 biography tier: substantial Portuguese (3) > substantial
   * unknown/other language (2) > short Portuguese (1) > short unknown/other
   * (0). Substantial means at least [SUBSTANTIAL_BIOGRAPHY_CHARS] characters
   * or at least [SUBSTANTIAL_BIOGRAPHY_WORDS] words. Only a declared
   * Portuguese language tag counts as Portuguese; null is unknown.
   */
  private fun biographyTier(text: String, language: String?): Int {
    val trimmed = text.trim()
    val substantial =
      trimmed.length >= SUBSTANTIAL_BIOGRAPHY_CHARS ||
        trimmed.split(Regex("\\s+")).count { it.isNotBlank() } >=
          SUBSTANTIAL_BIOGRAPHY_WORDS
    val portuguese =
      language
        ?.trim()
        ?.lowercase()
        ?.split('-', '_')
        ?.firstOrNull() == "pt"
    return when {
      substantial && portuguese -> 3
      substantial -> 2
      portuguese -> 1
      else -> 0
    }
  }

  /** Parsed date with precision: 3 = day, 2 = month, 1 = year, 0 = unknown. */
  private data class DateValue(
    val year: Int?,
    val month: Int?,
    val day: Int?,
    val precision: Int,
  ) {
    fun compatibleWith(other: DateValue): Boolean =
      (year == null || other.year == null || year == other.year) &&
        (month == null || other.month == null || month == other.month) &&
        (day == null || other.day == null || day == other.day)
  }

  private fun parseDateValue(raw: String?): DateValue? {
    val text = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
    // Marco 5B.2.3: signed ISO years keep their sign in the semantic
    // value, so "-0044-03-15" can never be read or grouped as year 44.
    // Year zero is not a valid year in these formats and is rejected
    // outright instead of being stored literally.
    Regex("""^([+-]?\d{4})-(\d{2})-(\d{2})$""").matchEntire(text)?.let {
      val year = it.groupValues[1].toInt().takeIf { y -> y != 0 } ?: return null
      val month = it.groupValues[2].toInt().takeIf { m -> m in 1..12 } ?: return null
      val day =
        it.groupValues[3].toInt().takeIf { d -> d in 1..daysInMonth(year, month) }
          ?: return null
      return DateValue(year, month, day, precision = 3)
    }
    Regex("""^([+-]?\d{4})-(\d{2})$""").matchEntire(text)?.let {
      val year = it.groupValues[1].toInt().takeIf { y -> y != 0 } ?: return null
      return DateValue(
        year,
        it.groupValues[2].toInt().takeIf { m -> m in 1..12 } ?: return null,
        day = null,
        precision = 2,
      )
    }
    Regex("""^([+-]?\d{4})$""").matchEntire(text)?.let {
      val year = it.groupValues[1].toInt().takeIf { y -> y != 0 } ?: return null
      return DateValue(year, null, null, precision = 1)
    }
    // Legacy free text from Open Library, e.g. "21 June 1839", "June 1839",
    // "21 de junho de 1839". Month names in English and Portuguese.
    val months =
      mapOf(
        "january" to 1, "janeiro" to 1, "february" to 2, "fevereiro" to 2,
        "march" to 3, "março" to 3, "marco" to 3, "april" to 4, "abril" to 4,
        "may" to 5, "maio" to 5, "june" to 6, "junho" to 6,
        "july" to 7, "julho" to 7, "august" to 8, "agosto" to 8,
        "september" to 9, "setembro" to 9, "october" to 10, "outubro" to 10,
        "november" to 11, "novembro" to 11, "december" to 12, "dezembro" to 12,
      )
    val lower = text.lowercase()
    // The optional minus belongs to the year: "15 March -0044" is year
    // -44, never year 44. A four-digit day token is not captured here
    // because explicit days below are at most three digits.
    val year =
      Regex("""(?<![\d-])(-?\d{4})(?!\d)""").find(lower)?.groupValues?.get(1)?.toInt()
    if (year == 0) return DateValue(null, null, null, precision = 0)
    val monthEntry = months.entries.firstOrNull { (name, _) ->
      Regex("""\b${Regex.escape(name)}\b""").containsMatchIn(lower)
    }
    val month = monthEntry?.value
    // An explicitly stated day is validated as stated, including values
    // outside 1..31 such as 0, 32 or 99. It must not be dropped so the
    // impossible text can survive as month precision or be stored
    // literally. Supported placements are the legacy day-first form
    // ("32 June 1839", "32 de junho de 1839") and month-first with a
    // following year ("June 32, 1839").
    val explicitDayText =
      monthEntry?.let { (name, _) ->
        val monthPattern = Regex.escape(name)
        Regex(
            """(?<![\d-])([+-]?\d{1,3})(?:st|nd|rd|th)?\s+(?:de\s+)?$monthPattern\b"""
          )
          .find(lower)?.groupValues?.get(1)
          ?: Regex(
              """\b$monthPattern\b\s+([+-]?\d{1,3})(?:st|nd|rd|th)?(?:\s*,)?\s+-?\d{4}(?!\d)"""
            )
            .find(lower)?.groupValues?.get(1)
      }
    val explicitDay = explicitDayText?.toIntOrNull()
    return when {
      explicitDayText != null -> {
        if (year != null && month != null && explicitDay != null &&
          explicitDay in 1..daysInMonth(year, month)
        ) {
          DateValue(year, month, explicitDay, precision = 3)
        } else {
          DateValue(null, null, null, precision = 0)
        }
      }
      year != null && month != null -> DateValue(year, month, null, precision = 2)
      year != null -> DateValue(year, null, null, precision = 1)
      else -> DateValue(null, null, null, precision = 0)
    }
  }

  private fun daysInMonth(year: Int, month: Int): Int =
    when (month) {
      2 -> if ((year % 4 == 0 && year % 100 != 0) || year % 400 == 0) 29 else 28
      4, 6, 9, 11 -> 30
      else -> 31
    }

  /**
   * Marco 5B.2.1 date merge: existing valid data is never degraded. A new
   * date replaces the existing one only when it is strictly more precise
   * and compatible with it (completing, not correcting by guesswork). Equal
   * precision conflicts and coarser values preserve the existing date, in
   * complete attempts too: lower or equal precision is not evidence of
   * correction. With no existing date, the finest compatible candidate
   * wins; equally fine conflicting candidates omit the field.
   */
  private fun pickDate(
    existing: String?,
    candidates: List<String?>,
    customized: Boolean,
  ): String? {
    val incoming =
      candidates.mapNotNull { raw ->
        raw?.trim()?.takeIf { it.isNotBlank() }?.let { it to parseDateValue(it) }
      }.filter { it.second != null && it.second!!.precision > 0 }
        .map { it.first to it.second!! }
        // Marco 5B.2.2: group by the parsed semantic value, not the raw
        // string. "21 June 1839" (Open Library) and "1839-06-21"
        // (Wikidata) are the same date at the same precision and must
        // count as agreement, not as two conflicting winners. Among
        // equivalent representations the ISO form is kept, so the stored
        // text stays localizable; an existing equivalent representation
        // is preserved by the branches below.
        .groupBy { it.second }
        .values
        .map { group ->
          group.firstOrNull { Regex("""^[+-]?\d{4}(-\d{2}){0,2}$""").matches(it.first) }
            ?: group.first()
        }
    if (incoming.isEmpty()) return existing
    if (existing.isNullOrBlank()) {
      val finest = incoming.maxOf { it.second.precision }
      val best = incoming.filter { it.second.precision == finest }
      val chosen = best.singleOrNull() ?: return null
      if (incoming.any { !it.second.compatibleWith(chosen.second) }) return null
      return chosen.first
    }
    if (customized) return existing
    val existingValue = parseDateValue(existing) ?: return existing
    val completing =
      incoming.filter {
        it.second.precision > existingValue.precision &&
          it.second.compatibleWith(existingValue)
      }
    if (completing.isEmpty()) return existing
    val finest = completing.maxOf { it.second.precision }
    return completing.filter { it.second.precision == finest }
      .singleOrNull()?.first ?: existing
  }

  /**
   * Marco 5B.2.1 nationality merge, same protection as occupations: a
   * partial attempt may fill an empty field or widen the known set, never
   * shrink or contradict it. A complete attempt may update it.
   */
  private fun pickNationality(
    existing: String?,
    incoming: String?,
    customized: Boolean,
    completeAttempt: Boolean,
  ): String? {
    if (incoming.isNullOrBlank()) return existing
    if (existing.isNullOrBlank()) return incoming
    if (customized) return existing
    if (completeAttempt) return incoming
    fun parts(value: String) =
      value.split(",").map { it.trim() }.filter { it.isNotBlank() }.toSet()
    return if (parts(incoming).containsAll(parts(existing))) incoming else existing
  }

  private data class MergePlan(
    val contributor: ContributorEntity,
    val downloadedPhotos: List<StoredContributorPhoto> = emptyList(),
    val previousLocalPathsToDelete: List<String> = emptyList(),
  )

  private suspend fun merge(
    row: ContributorEntity,
    openLibrary: OpenLibraryAuthorData?,
    wikidata: WikidataAuthorData?,
    now: Long,
    enrichmentStamp: Long?,
    completeAttempt: Boolean,
    manualRefresh: Boolean = false,
    attemptedMaterializationKeys: Set<String> = emptySet(),
  ): MergePlan {
    val customized = row.isEditorialDataCustomized

    // Biography (Marco 5B.2): both candidates and the existing text are
    // evaluated by tier — substantial Portuguese (3) > substantial
    // unknown/other language (2) > short Portuguese (1) > short
    // unknown/other (0); substantial is >= 240 chars or >= 40 words. The
    // best candidate wins deterministically (higher tier, then longer text,
    // then Open Library before Wikidata); texts are never mixed. It replaces
    // the existing biography only when its tier is the same or higher, so a
    // short Wikidata description never downgrades a substantial Open Library
    // biography, while a same-tier refresh may accept a source correction.
    // A present customized biography is untouchable; an absent biography
    // (customized or not) accepts the best candidate. An undeclared Open
    // Library language stays null and tiers as unknown, never invented.
    data class BioCandidate(
      val text: String,
      val source: String,
      val language: String?,
      val sourceOrder: Int,
    ) {
      val tier: Int = biographyTier(text, language)
    }
    val incomingBio =
      listOfNotNull(
          openLibrary?.biography?.takeIf { it.isNotBlank() }?.let {
            BioCandidate(it, SOURCE_OPEN_LIBRARY, openLibrary.biographyLanguage, 0)
          },
          wikidata?.description?.takeIf { it.isNotBlank() }?.let {
            BioCandidate(it, SOURCE_WIKIDATA, wikidata.descriptionLanguage, 1)
          },
        )
        .maxWithOrNull(
          compareBy<BioCandidate> { it.tier }
            .thenBy { it.text.trim().length }
            .thenBy { -it.sourceOrder }
        )
    val acceptBio =
      incomingBio != null &&
        when {
          row.biography.isNullOrBlank() -> true
          customized -> false
          else ->
            incomingBio.tier >=
              biographyTier(row.biography, row.biographyLanguage)
        }

    // Marco 5B.2.1 merge protection: a partial (or discovery-only) attempt
    // may complete empty fields but never impoverish valid existing data.
    // Occupations are replaced only by a complete attempt, by filling an
    // empty field, or by a strict superset of what is already known; a
    // smaller or merely different partial list is preserved against.
    val existingOccupations =
      ContributorProfileRepository.parseOccupations(row.occupationsJson)
    val incomingOccupations =
      wikidata?.occupations.orEmpty()
        .map { it.trim() }.filter { it.isNotBlank() }.distinct()
    val incomingOccupationsJson =
      ContributorProfileRepository.encodeOccupations(incomingOccupations)
    val acceptOccupations =
      incomingOccupationsJson != null &&
        when {
          existingOccupations.isEmpty() -> true
          customized -> false
          completeAttempt -> true
          else -> incomingOccupations.containsAll(existingOccupations)
        }

    val commonsCandidate =
      wikidata?.imageFileName?.takeIf { it.isNotBlank() }?.let { fileName ->
        ContributorPhotoReference(
          reference = "wikimedia-commons:$fileName",
          source = "wikimedia-commons",
          externalId = fileName,
          license = wikidata.imageLicense?.takeIf { it.isNotBlank() } ?: "unknown",
          licenseUrl = wikidata.imageLicenseUrl?.takeIf { it.isNotBlank() },
          artist = wikidata.imageArtist?.takeIf { it.isNotBlank() },
          // No generic attribution is synthesized: a CC BY photograph
          // without its own attribution/artist stays ineligible for display.
          attribution = wikidata.imageAttribution?.takeIf { it.isNotBlank() },
          credit = wikidata.imageCredit?.takeIf { it.isNotBlank() },
          validationState = ContributorPhotoReference.VALIDATION_METADATA_VERIFIED,
        )
      }
    val openLibraryCandidates =
      openLibrary?.photoIds.orEmpty().distinct().filter { it > 0 }.map { photoId ->
        ContributorPhotoReference(
          reference = "openlibrary:$photoId",
          source = "openlibrary",
          externalId = photoId.toString(),
          license = "not-provided-by-api",
          attribution = "Open Library",
        )
      }
    val incomingCandidates = listOfNotNull(commonsCandidate) + openLibraryCandidates

    val protectedPhotoPackage = row.hasProtectedCustomizedPhotoPackage()
    val existingReferences = effectivePhotoReferences(row)
    var references = existingReferences
    val downloadedPhotos = mutableListOf<StoredContributorPhoto>()
    val previousLocalPathsToDelete = mutableListOf<String>()

    if (!protectedPhotoPackage && incomingCandidates.isNotEmpty()) {
      val existingPrimaryReference = existingReferences.firstOrNull()?.reference
      val incomingReferences = incomingCandidates.map { it.reference }.toSet()
      val mergedByReference = linkedMapOf<String, ContributorPhotoReference>()
      existingReferences.forEach { mergedByReference[it.reference] = it }
      incomingCandidates.forEach { candidate ->
        val existing = mergedByReference[candidate.reference]
        mergedByReference[candidate.reference] =
          if (existing == null) {
            candidate.copy(preferenceOrder = mergedByReference.size)
          } else {
            mergePhotoMetadata(existing, candidate)
          }
      }
      references = mergedByReference.values.toList()

      // Materialize incoming downloadable references. Existing references
      // were already attempted by ensureLocalPhoto before the source query;
      // attemptedMaterializationKeys prevents a second download of those in
      // this same call. Marco 5B.3 P1.1: an explicit manual refresh is not
      // blocked by the automatic session guard and reaches every eligible
      // incoming reference in the existing fallback order. Automatic
      // enrichment keeps its previous one-download behavior and guard.
      val incomingDownloadable =
        references.filter {
          it.reference in incomingReferences &&
            it.downloadAllowed &&
            !isLocalPhotoValid(row.id, it)
        }
      val downloadable =
        if (manualRefresh) {
          incomingDownloadable.filter {
            materializationKey(row.id, it) !in attemptedMaterializationKeys
          }
        } else {
          listOfNotNull(
            incomingDownloadable.firstOrNull {
              materializationKey(row.id, it) !in materializationAttempted &&
                materializationKey(row.id, it) !in attemptedMaterializationKeys
            }
          )
        }
      if (photoStorage != null) {
        for (candidate in downloadable) {
          val key = materializationKey(row.id, candidate)
          val stored = storeCandidate(row.id, candidate)
          if (stored != null) {
            materializationAttempted.remove(key)
            downloadedPhotos += stored
            candidate.localPath
              ?.takeIf { it != stored.path }
              ?.let { previousLocalPathsToDelete += it }
            references =
              references.map {
                if (it.reference == candidate.reference) {
                  it.copy(
                    localPath = stored.path,
                    localStoredAtEpochMillis = now,
                  )
                } else {
                  it
                }
              }
          } else {
            materializationAttempted += key
          }
          // Marco 5B.3 P1: download failure never deletes the reference,
          // never clears its previously persisted local path, provenance or
          // metadata, and never discards the previous photograph. The item
          // is only repointed after a validated replacement exists.
        }
      }

      references =
        orderPhotoReferences(
          references = references,
          existingPrimaryReference = existingPrimaryReference,
          incomingReferences = incomingReferences,
          contributorId = row.id,
        )
    }

    val photoRow =
      if (protectedPhotoPackage || incomingCandidates.isEmpty()) {
        // Preserve the customized package byte-for-byte, including a null
        // collection on a pre-5B.1 customized row.
        row
      } else {
        row.withPhotoReferences(references)
      }

    return MergePlan(
      contributor =
        photoRow.copy(
          biography = if (acceptBio) incomingBio!!.text else row.biography,
          biographySource = if (acceptBio) incomingBio!!.source else row.biographySource,
          biographyLanguage =
            if (acceptBio) incomingBio!!.language else row.biographyLanguage,
          birthDateText =
            pickDate(
              row.birthDateText,
              listOf(openLibrary?.birthDateText, wikidata?.birthDateText),
              customized,
            ),
          deathDateText =
            pickDate(
              row.deathDateText,
              listOf(openLibrary?.deathDateText, wikidata?.deathDateText),
              customized,
            ),
          nationality =
            pickNationality(row.nationality, wikidata?.nationality, customized, completeAttempt),
          occupationsJson =
            if (acceptOccupations) incomingOccupationsJson else row.occupationsJson,
          occupationSource =
            if (acceptOccupations) SOURCE_WIKIDATA else row.occupationSource,
          grammaticalGender =
            when {
              wikidata?.grammaticalGender == null -> row.grammaticalGender
              row.grammaticalGender.isNullOrBlank() ->
                wikidata.grammaticalGender.name
              customized -> row.grammaticalGender
              completeAttempt -> wikidata.grammaticalGender.name
              else -> row.grammaticalGender
            },
          grammaticalGenderSource =
            when {
              wikidata?.grammaticalGender == null -> row.grammaticalGenderSource
              row.grammaticalGender.isNullOrBlank() ->
                wikidata.grammaticalGenderSource
              customized -> row.grammaticalGenderSource
              completeAttempt -> wikidata.grammaticalGenderSource
              else -> row.grammaticalGenderSource
            },
          lastEnrichmentAtEpochMillis = enrichmentStamp,
        ),
      downloadedPhotos = downloadedPhotos,
      previousLocalPathsToDelete = previousLocalPathsToDelete,
    )
  }

  /**
   * Deterministic preference: valid local licensed photograph, previous
   * primary, incoming Commons, incoming Open Library, other eligible
   * references, then ineligible references retained for provenance.
   * Relative order inside each band is the stored/source order.
   */
  private suspend fun orderPhotoReferences(
    references: List<ContributorPhotoReference>,
    existingPrimaryReference: String?,
    incomingReferences: Set<String>,
    contributorId: Long,
  ): List<ContributorPhotoReference> {
    val localValid = mutableSetOf<String>()
    references.forEach { item ->
      if (item.downloadAllowed && isLocalPhotoValid(contributorId, item)) {
        localValid += item.reference
      }
    }
    fun band(item: ContributorPhotoReference): Int =
      when {
        item.reference in localValid -> 0
        !ContributorPhotoReferences.isDisplayEligible(item) -> 5
        item.reference == existingPrimaryReference -> 1
        item.reference in incomingReferences &&
          item.source == "wikimedia-commons" -> 2
        item.reference in incomingReferences -> 3
        else -> 4
      }
    return references
      .withIndex()
      .sortedWith(compareBy({ band(it.value) }, { it.index }))
      .mapIndexed { index, indexed -> indexed.value.copy(preferenceOrder = index) }
  }

  private fun mergePhotoMetadata(
    existing: ContributorPhotoReference,
    incoming: ContributorPhotoReference,
  ): ContributorPhotoReference {
    val incomingLicense =
      incoming.license?.takeUnless {
        it.equals("unknown", ignoreCase = true) &&
          !existing.license.isNullOrBlank() &&
          !existing.license.equals("unknown", ignoreCase = true)
      }
    return ContributorPhotoReferences.mergeMetadata(
      existing,
      incoming.copy(license = incomingLicense),
    ).copy(preferenceOrder = existing.preferenceOrder)
  }

  private suspend fun storeCandidate(
    contributorId: Long,
    candidate: ContributorPhotoReference,
  ): StoredContributorPhoto? {
    val storage = photoStorage ?: return null
    val downloadUrl = photoDisplayUrl(candidate.reference) ?: return null
    return storePhoto(storage, contributorId, candidate.reference, downloadUrl)
  }

  private fun parseExternalIds(raw: String?): Map<String, String>? {
    if (raw.isNullOrBlank()) return null
    return runCatching { Json.decodeFromString<Map<String, String>>(raw) }.getOrNull()
  }

  companion object {
    const val SOURCE_OPEN_LIBRARY = "openlibrary"
    const val SOURCE_WIKIDATA = "wikidata"

    /**
     * Complete-attempt freshness window: re-entry within it never re-queries
     * the sources (licensed-photo discovery aside, see enrichLocked). It is
     * also the base from which partial/empty/failure retry windows are
     * encoded into lastEnrichmentAtEpochMillis.
     */
    const val DEFAULT_FRESHNESS_MILLIS: Long = 30L * 24 * 60 * 60 * 1000

    /** Marco 5B.2 retry window after a partial aggregate attempt. */
    const val PARTIAL_RETRY_MILLIS: Long = 24L * 60 * 60 * 1000

    /** Marco 5B.2 retry window after an empty aggregate attempt. */
    const val EMPTY_RETRY_MILLIS: Long = 7L * 24 * 60 * 60 * 1000

    /** Marco 5B.2 backoff after a total source failure. */
    const val FAILURE_RETRY_MILLIS: Long = 60L * 60 * 1000

    /** Marco 5B.2 substantial-biography thresholds (either one suffices). */
    const val SUBSTANTIAL_BIOGRAPHY_CHARS: Int = 240
    const val SUBSTANTIAL_BIOGRAPHY_WORDS: Int = 40

    /**
     * Derivable display/download URL for a persisted photo reference. The
     * reference is the identity; the URL itself is never persisted. Open
     * Library URLs are for online display only under the Marco 4A license
     * policy; licensed Commons URLs may also be downloaded locally.
     */
    fun photoDisplayUrl(photoReference: String?): String? {
      val reference = photoReference?.trim().orEmpty()
      return when {
        reference.startsWith("openlibrary:") -> {
          val id = reference.removePrefix("openlibrary:").toLongOrNull() ?: return null
          "https://covers.openlibrary.org/a/id/$id-L.jpg?default=false"
        }
        reference.startsWith("wikimedia-commons:") -> {
          val file = reference.removePrefix("wikimedia-commons:")
          if (file.isBlank()) null
          else
            "https://commons.wikimedia.org/wiki/Special:FilePath/" +
              java.net.URLEncoder.encode(file, "UTF-8").replace("+", "%20") +
              "?width=800"
        }
        else -> null
      }
    }
  }
}
