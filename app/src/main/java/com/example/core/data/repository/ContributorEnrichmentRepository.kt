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
import com.example.core.model.CandidateContributor
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

enum class ContributorEnrichmentOutcome {
  /** Remote data was read and merged into the local row. */
  ENRICHED,

  /** Sources answered but had nothing usable; local data untouched. */
  NO_DATA,

  /** Identity is UNRESOLVED or CONFLICT: automatic enrichment is forbidden. */
  SKIPPED_IDENTITY,

  /** Confirmed state but no valid OLID/QID persisted. */
  SKIPPED_NO_IDENTIFIER,

  /** Enriched recently enough; re-entry does not query again. */
  SKIPPED_FRESH,

  /** OLID and QID cross-references disagree; row marked CONFLICT, nothing merged. */
  CONFLICT_DETECTED,

  /** Network/source failure; local data untouched and retry stays possible. */
  FAILED,

  NOT_FOUND,
}

data class ContributorEnrichmentResult(
  val outcome: ContributorEnrichmentOutcome,
  val contributor: ContributorEntity? = null,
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
 * - Biography selection: Portuguese first, otherwise the Open Library text in
 *   its original language. Fragments from different sources are never mixed
 *   into an artificial biography, and nothing is machine-translated.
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
    val ensured = ensureLocalPhoto(row, now)
    if (ensured != row) {
      val storedNewPhoto =
        photoLocalPaths(ensured).any { it !in photoLocalPaths(row) }
      row = ensured
      if (storedNewPhoto && !forceRefresh) {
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
    val fresh = !forceRefresh && last != null && now - last in 0 until freshnessMillis
    val needsLicensedPhotoDiscovery = fresh && needsLicensedPhotoDiscovery(row, qid)
    if (fresh && !needsLicensedPhotoDiscovery) {
      return ContributorEnrichmentResult(ContributorEnrichmentOutcome.SKIPPED_FRESH, row)
    }

    // Inside the freshness window, a missing offline photograph is the only
    // reason to consult a source again, and Wikidata/Commons is the only
    // source that can provide a licensed downloadable photograph.
    var openLibrary =
      if (needsLicensedPhotoDiscovery) null
      else olid?.let { source.fetchOpenLibraryAuthor(it) }
    var wikidata = qid?.let { source.fetchWikidataAuthor(it) }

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
        wikidata = source.fetchWikidataAuthor(declaredQid)
      }
      if (declaredOlid != null && openLibrary == null && !needsLicensedPhotoDiscovery) {
        openLibrary = source.fetchOpenLibraryAuthor(declaredOlid)
      }
    }

    if (openLibrary == null && wikidata == null) {
      // Every applicable source failed to answer. Nothing is written, not even
      // the attempt timestamp, so a later opening may retry.
      return ContributorEnrichmentResult(ContributorEnrichmentOutcome.FAILED, row)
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

    val plan = merge(row, openLibrary, wikidata, now)
    val merged = plan.contributor
    if (!stillCanonicalSnapshot(row)) {
      plan.downloadedLocalPaths
        .filter { it !in photoLocalPaths(row) }
        .forEach { runCatching { photoStorage?.deleteManaged(it) } }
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
    plan.previousLocalPathsToDelete
      .filter { it !in photoLocalPaths(merged) }
      .forEach { runCatching { photoStorage?.deleteManaged(it) } }
    if (photoLocalPaths(merged).any { it !in photoLocalPaths(row) }) {
      cleanupPhotoOrphans()
    }
    val changed =
      crossReferenceAdded ||
        merged.copy(lastEnrichmentAtEpochMillis = row.lastEnrichmentAtEpochMillis) != row
    return ContributorEnrichmentResult(
      if (changed) ContributorEnrichmentOutcome.ENRICHED
      else ContributorEnrichmentOutcome.NO_DATA,
      merged,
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

  /**
   * Downloads an already-persisted licensed photograph, if needed. Every
   * reference keeps its own local file. A valid existing file is reused
   * without network access; a missing/corrupt file is cleared only on its
   * own item when re-download fails, preserving the remote reference,
   * provenance and every fallback reference.
   */
  private suspend fun ensureLocalPhoto(
    row: ContributorEntity,
    now: Long,
  ): ContributorEntity {
    // A protected customized package is never downloaded over, cleared or
    // deleted, whichever component of it is present.
    if (row.hasProtectedCustomizedPhotoPackage()) return row
    val storage = photoStorage ?: return row
    var references = effectivePhotoReferences(row)
    var changed = false
    for (item in references.filter { it.downloadAllowed }) {
      if (isLocalPhotoValid(row.id, item)) continue
      val downloadUrl = photoDisplayUrl(item.reference)
      val stored =
        downloadUrl?.let {
          runCatching { storage.store(row.id, item.reference, it) }.getOrNull()
        }
      if (stored != null) {
        if (!stillCanonicalSnapshot(row)) {
          runCatching { storage.deleteManaged(stored.path) }
          return row
        }
        references =
          references.map {
            if (it.reference == item.reference) {
              it.copy(localPath = stored.path, localStoredAtEpochMillis = now)
            } else {
              it
            }
          }
        changed = true
        break
      }
      if (item.localPath != null || item.localStoredAtEpochMillis != null) {
        references =
          references.map {
            if (it.reference == item.reference) {
              it.copy(localPath = null, localStoredAtEpochMillis = null)
            } else {
              it
            }
          }
        changed = true
      }
      // A transient failure on one reference does not delete it and does
      // not prevent trying another downloadable reference.
    }
    if (!changed) return row
    if (!stillCanonicalSnapshot(row)) return row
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
    return updated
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
    runCatching {
      val validPaths =
        contributorDao.getContributorPhotoStorageRows().flatMap { stored ->
          buildList {
            stored.photoLocalPath?.let { add(it) }
            ContributorPhotoReferences.parse(stored.photoReferencesJson)
              .mapNotNullTo(this) { it.localPath }
          }
        }.toSet()
      storage.cleanupOrphans(validPaths)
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

  private data class MergePlan(
    val contributor: ContributorEntity,
    val downloadedLocalPaths: List<String> = emptyList(),
    val previousLocalPathsToDelete: List<String> = emptyList(),
  )

  private suspend fun merge(
    row: ContributorEntity,
    openLibrary: OpenLibraryAuthorData?,
    wikidata: WikidataAuthorData?,
    now: Long,
  ): MergePlan {
    val customized = row.isEditorialDataCustomized

    // A present field on a customized row is untouchable. On a plain row a
    // refresh may replace it, but only with a non-blank incoming value.
    fun pick(existing: String?, incoming: String?): String? =
      when {
        incoming.isNullOrBlank() -> existing
        existing.isNullOrBlank() -> incoming
        customized -> existing
        else -> incoming
      }

    // Biography: Portuguese first (Wikidata description), otherwise the Open
    // Library text untouched in its original language. Never mixed, never
    // translated, and a Portuguese biography is never downgraded to another
    // language by a later refresh.
    val incomingBio: Triple<String, String, String?>? =
      when {
        !wikidata?.description.isNullOrBlank() &&
          wikidata?.descriptionLanguage?.startsWith("pt") == true ->
          Triple(wikidata.description!!, SOURCE_WIKIDATA, wikidata.descriptionLanguage)
        !openLibrary?.biography.isNullOrBlank() ->
          Triple(openLibrary.biography!!, SOURCE_OPEN_LIBRARY, openLibrary.biographyLanguage)
        !wikidata?.description.isNullOrBlank() ->
          Triple(wikidata.description!!, SOURCE_WIKIDATA, wikidata.descriptionLanguage)
        else -> null
      }
    val existingBioIsPortuguese = row.biographyLanguage?.startsWith("pt") == true
    val incomingBioIsPortuguese = incomingBio?.third?.startsWith("pt") == true
    val acceptBio =
      incomingBio != null &&
        (row.biography.isNullOrBlank() ||
          (!customized && !(existingBioIsPortuguese && !incomingBioIsPortuguese)))

    val incomingOccupationsJson =
      ContributorProfileRepository.encodeOccupations(wikidata?.occupations.orEmpty())
    val acceptOccupations =
      incomingOccupationsJson != null &&
        (row.occupationsJson.isNullOrBlank() || !customized)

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
    val downloadedLocalPaths = mutableListOf<String>()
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

      // Materialize only an incoming downloadable reference. Existing
      // downloadable references were already attempted by ensureLocalPhoto
      // before the source query; retrying them here would duplicate work.
      val downloadable =
        references.firstOrNull {
          it.reference in incomingReferences &&
            it.downloadAllowed &&
            !isLocalPhotoValid(row.id, it)
        }
      if (downloadable != null && photoStorage != null) {
        val stored = storeCandidate(row.id, downloadable)
        if (stored != null) {
          downloadedLocalPaths += stored
          downloadable.localPath
            ?.takeIf { it != stored }
            ?.let { previousLocalPathsToDelete += it }
          references =
            references.map {
              if (it.reference == downloadable.reference) {
                it.copy(localPath = stored, localStoredAtEpochMillis = now)
              } else {
                it
              }
            }
        } else if (downloadable.localPath != null) {
          // The previous local claim was missing/corrupt. Clear only this
          // item's local path; its remote reference and all fallbacks stay.
          references =
            references.map {
              if (it.reference == downloadable.reference) {
                it.copy(localPath = null, localStoredAtEpochMillis = null)
              } else {
                it
              }
            }
        }
        // Download failure never deletes the reference, whether it is new
        // or pre-existing, and never discards the previous photograph.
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
          biography = if (acceptBio) incomingBio!!.first else row.biography,
          biographySource = if (acceptBio) incomingBio!!.second else row.biographySource,
          biographyLanguage = if (acceptBio) incomingBio!!.third else row.biographyLanguage,
          birthDateText =
            pick(row.birthDateText, openLibrary?.birthDateText ?: wikidata?.birthDateText),
          deathDateText =
            pick(row.deathDateText, openLibrary?.deathDateText ?: wikidata?.deathDateText),
          nationality = pick(row.nationality, wikidata?.nationality),
          occupationsJson =
            if (acceptOccupations) incomingOccupationsJson else row.occupationsJson,
          occupationSource =
            if (acceptOccupations) SOURCE_WIKIDATA else row.occupationSource,
          lastEnrichmentAtEpochMillis = now,
        ),
      downloadedLocalPaths = downloadedLocalPaths,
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
  ): String? {
    val storage = photoStorage ?: return null
    val downloadUrl = photoDisplayUrl(candidate.reference) ?: return null
    return runCatching { storage.store(contributorId, candidate.reference, downloadUrl) }
      .getOrNull()
      ?.path
  }

  private fun parseExternalIds(raw: String?): Map<String, String>? {
    if (raw.isNullOrBlank()) return null
    return runCatching { Json.decodeFromString<Map<String, String>>(raw) }.getOrNull()
  }

  companion object {
    const val SOURCE_OPEN_LIBRARY = "openlibrary"
    const val SOURCE_WIKIDATA = "wikidata"

    /** Re-entry within this window never re-queries the sources. */
    const val DEFAULT_FRESHNESS_MILLIS: Long = 30L * 24 * 60 * 60 * 1000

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
