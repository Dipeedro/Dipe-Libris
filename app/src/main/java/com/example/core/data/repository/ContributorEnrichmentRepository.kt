package com.example.core.data.repository

import com.example.core.bibliographic.network.ContributorEnrichmentSource
import com.example.core.bibliographic.network.HttpContributorEnrichmentSource
import com.example.core.bibliographic.network.OpenLibraryAuthorData
import com.example.core.bibliographic.network.WikidataAuthorData
import com.example.core.data.local.db.ContributorDao
import com.example.core.data.local.db.ContributorEntity
import com.example.core.data.local.media.ContributorPhotoLicensePolicy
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
 * - Identifiers are never transferred and contributors are never merged here.
 * - When both OLID and QID exist, the cross-references each source declares
 *   about the other are checked before combining. A contradiction marks the
 *   row CONFLICT and merges nothing.
 * - Manually customized editorial data is never overwritten; external data
 *   only fills absent fields on customized rows. On non-customized rows a
 *   refresh may update fields, but empty/partial/failed responses never erase
 *   existing values.
 * - Biography selection: Portuguese first, otherwise the Open Library text in
 *   its original language. Fragments from different sources are never mixed
 *   into an artificial biography, and nothing is machine-translated.
 * - Photographs come only from the confirmed identifier. A Commons photograph
 *   with a known compatible license is preferred and stored in app-private
 *   persistent storage for offline use. An Open Library photograph without a
 *   declared license remains a remote reference with provenance and is never
 *   downloaded permanently or represented as offline.
 */
class ContributorEnrichmentRepository(
  private val contributorDao: ContributorDao,
  private val source: ContributorEnrichmentSource,
  private val photoStorage: ContributorPhotoStorage? = null,
  private val clock: () -> Long = { System.currentTimeMillis() },
  private val freshnessMillis: Long = DEFAULT_FRESHNESS_MILLIS,
) {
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
        ensured.photoLocalPath != null && ensured.photoLocalPath != row.photoLocalPath
      row = ensured
      if (storedNewPhoto && !forceRefresh) {
        return ContributorEnrichmentResult(ContributorEnrichmentOutcome.ENRICHED, row)
      }
    }

    val ids = parseExternalIds(row.externalIdsJson).orEmpty()
    val olid =
      ids[CandidateContributor.KEY_OPENLIBRARY_AUTHOR]
        ?.trim()?.removePrefix("/authors/")
        ?.takeIf { HttpContributorEnrichmentSource.OLID_REGEX.matches(it) }
    val qid =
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
    val openLibrary =
      if (needsLicensedPhotoDiscovery) null
      else olid?.let { source.fetchOpenLibraryAuthor(it) }
    val wikidata = qid?.let { source.fetchWikidataAuthor(it) }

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
      if (merged.photoLocalPath != null && merged.photoLocalPath != row.photoLocalPath) {
        runCatching { photoStorage?.deleteManaged(merged.photoLocalPath) }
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
      photoReference = merged.photoReference,
      photoSource = merged.photoSource,
      photoLocalPath = merged.photoLocalPath,
      photoLocalStoredAtEpochMillis = merged.photoLocalStoredAtEpochMillis,
      lastEnrichmentAtEpochMillis = merged.lastEnrichmentAtEpochMillis,
    )
    // The previous file is removed only after the database points at its
    // validated replacement (or at no local file).
    if (
      plan.previousLocalPathToDelete != null &&
        plan.previousLocalPathToDelete != merged.photoLocalPath
    ) {
      runCatching { photoStorage?.deleteManaged(plan.previousLocalPathToDelete) }
    }
    if (merged.photoLocalPath != null && merged.photoLocalPath != row.photoLocalPath) {
      cleanupPhotoOrphans()
    }
    val changed =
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
    if (isLocalPhotoValid(row)) return false
    return !ContributorPhotoLicensePolicy.isDownloadAllowed(row.photoReference, row.photoSource)
  }

  /**
   * Downloads the already-persisted licensed photograph, if needed. A valid
   * existing file is reused without network access. A missing/corrupt file is
   * represented honestly by clearing the local path if re-download fails; the
   * remote reference and provenance are preserved.
   */
  private suspend fun ensureLocalPhoto(
    row: ContributorEntity,
    now: Long,
  ): ContributorEntity {
    // A protected customized package is never downloaded over, cleared or
    // deleted, whichever component of it is present.
    if (row.hasProtectedCustomizedPhotoPackage()) return row
    val storage = photoStorage ?: return row
    val reference = row.photoReference?.trim().orEmpty()
    if (!ContributorPhotoLicensePolicy.isDownloadAllowed(reference, row.photoSource)) {
      return row
    }
    if (isLocalPhotoValid(row)) return row

    val downloadUrl = photoDisplayUrl(reference) ?: return clearInvalidLocalPhoto(row)
    val stored = runCatching { storage.store(row.id, reference, downloadUrl) }.getOrNull()
      ?: return clearInvalidLocalPhoto(row)
    if (!stillCanonicalSnapshot(row)) {
      runCatching { storage.deleteManaged(stored.path) }
      return row
    }
    contributorDao.updateContributorLocalPhoto(row.id, stored.path, now)
    if (row.photoLocalPath != null && row.photoLocalPath != stored.path) {
      runCatching { storage.deleteManaged(row.photoLocalPath) }
    }
    cleanupPhotoOrphans()
    return row.copy(photoLocalPath = stored.path, photoLocalStoredAtEpochMillis = now)
  }

  private suspend fun clearInvalidLocalPhoto(row: ContributorEntity): ContributorEntity {
    if (row.photoLocalPath == null && row.photoLocalStoredAtEpochMillis == null) return row
    if (!stillCanonicalSnapshot(row)) return row
    contributorDao.updateContributorLocalPhoto(row.id, null, null)
    return row.copy(photoLocalPath = null, photoLocalStoredAtEpochMillis = null)
  }

  private suspend fun isLocalPhotoValid(row: ContributorEntity): Boolean {
    val storage = photoStorage ?: return false
    val reference = row.photoReference?.trim().orEmpty()
    val localPath = row.photoLocalPath ?: return false
    if (reference.isBlank()) return false
    if (File(localPath).name != InternalContributorPhotoStorage.fileNameFor(row.id, reference)) {
      return false
    }
    return storage.resolveValidFile(localPath) != null
  }

  private suspend fun cleanupPhotoOrphans() {
    val storage = photoStorage ?: return
    runCatching {
      storage.cleanupOrphans(contributorDao.getContributorPhotoLocalPaths().toSet())
    }
  }

  private data class PhotoCandidate(
    val reference: String,
    val source: String,
    val downloadAllowed: Boolean,
  )

  private data class MergePlan(
    val contributor: ContributorEntity,
    val previousLocalPathToDelete: String?,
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
        val reference = "wikimedia-commons:$fileName"
        val source = commonsPhotoSource(wikidata)
        PhotoCandidate(
          reference = reference,
          source = source,
          downloadAllowed =
            ContributorPhotoLicensePolicy.isDownloadAllowed(reference, source),
        )
      }
    val openLibraryCandidate =
      openLibrary?.photoIds?.firstOrNull()?.let { photoId ->
        PhotoCandidate(
          reference = "openlibrary:$photoId",
          source = "openlibrary;license=not-provided-by-api;attribution=Open Library",
          downloadAllowed = false,
        )
      }

    // A licensed Commons photograph wins because it can be stored offline.
    // Otherwise Open Library remains the primary online display source, with
    // Commons as fallback. A downloadable existing photograph is never
    // downgraded to a remote-only replacement.
    val existingDownloadAllowed =
      ContributorPhotoLicensePolicy.isDownloadAllowed(row.photoReference, row.photoSource)
    val incomingPhoto =
      when {
        commonsCandidate?.downloadAllowed == true -> commonsCandidate
        existingDownloadAllowed && !row.photoReference.isNullOrBlank() -> null
        openLibraryCandidate != null -> openLibraryCandidate
        else -> commonsCandidate
      }

    var photoReference = row.photoReference
    var photoSource = row.photoSource
    var photoLocalPath = row.photoLocalPath
    var photoLocalStoredAt = row.photoLocalStoredAtEpochMillis
    var previousLocalPathToDelete: String? = null

    val mayAcceptPhoto =
      incomingPhoto != null && !row.hasProtectedCustomizedPhotoPackage()
    if (mayAcceptPhoto) {
      val sameReference = incomingPhoto.reference == row.photoReference
      if (sameReference) {
        // Provenance may become more complete (for example, a license that
        // was unknown in Marco 3); the photograph itself does not change.
        photoSource = incomingPhoto.source
        if (incomingPhoto.downloadAllowed && !isLocalPhotoValid(row)) {
          val stored = storeCandidate(row.id, incomingPhoto)
          if (stored != null) {
            previousLocalPathToDelete = row.photoLocalPath
            photoLocalPath = stored
            photoLocalStoredAt = now
          } else if (photoLocalPath != null) {
            // The old path was missing/corrupt; do not claim offline access.
            previousLocalPathToDelete = photoLocalPath
            photoLocalPath = null
            photoLocalStoredAt = null
          }
        }
      } else if (incomingPhoto.downloadAllowed && photoStorage != null) {
        val stored = storeCandidate(row.id, incomingPhoto)
        if (stored != null) {
          previousLocalPathToDelete = row.photoLocalPath
          photoReference = incomingPhoto.reference
          photoSource = incomingPhoto.source
          photoLocalPath = stored
          photoLocalStoredAt = now
        } else if (row.photoReference.isNullOrBlank()) {
          // No previous photograph to protect: keep the remote reference for
          // online display and a later local-storage retry.
          photoReference = incomingPhoto.reference
          photoSource = incomingPhoto.source
          photoLocalPath = null
          photoLocalStoredAt = null
        }
        // If a previous photograph exists and the replacement download
        // failed, every previous photo field is preserved untouched.
      } else {
        // Remote-only replacement (including Open Library without a declared
        // license). Any previous local file no longer represents the current
        // reference and is deleted only after the database update.
        previousLocalPathToDelete = row.photoLocalPath
        photoReference = incomingPhoto.reference
        photoSource = incomingPhoto.source
        photoLocalPath = null
        photoLocalStoredAt = null
      }
    }

    return MergePlan(
      contributor =
        row.copy(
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
          photoReference = photoReference,
          photoSource = photoSource,
          photoLocalPath = photoLocalPath,
          photoLocalStoredAtEpochMillis = photoLocalStoredAt,
          lastEnrichmentAtEpochMillis = now,
        ),
      previousLocalPathToDelete = previousLocalPathToDelete,
    )
  }

  private suspend fun storeCandidate(contributorId: Long, candidate: PhotoCandidate): String? {
    val storage = photoStorage ?: return null
    val downloadUrl = photoDisplayUrl(candidate.reference) ?: return null
    return runCatching { storage.store(contributorId, candidate.reference, downloadUrl) }
      .getOrNull()
      ?.path
  }

  private fun commonsPhotoSource(wikidata: WikidataAuthorData): String =
    buildString {
      append("wikimedia-commons")
      append(";license=").append(sanitizeProvenance(wikidata.imageLicense ?: "unknown"))
      wikidata.imageArtist?.takeIf { it.isNotBlank() }?.let {
        append(";artist=").append(sanitizeProvenance(it))
      }
      val attribution = wikidata.imageAttribution?.takeIf { it.isNotBlank() }
        ?: wikidata.imageArtist?.takeIf { it.isNotBlank() }
        ?: "Wikimedia Commons"
      append(";attribution=").append(sanitizeProvenance(attribution))
      wikidata.imageCredit?.takeIf { it.isNotBlank() }?.let {
        append(";credit=").append(sanitizeProvenance(it))
      }
      wikidata.imageLicenseUrl?.takeIf { it.isNotBlank() }?.let {
        append(";licenseUrl=").append(sanitizeProvenance(it))
      }
    }

  private fun sanitizeProvenance(value: String): String =
    value.replace(';', ',').replace('\n', ' ').replace('\r', ' ').trim()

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
