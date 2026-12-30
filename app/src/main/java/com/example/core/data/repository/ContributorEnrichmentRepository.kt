package com.example.core.data.repository

import com.example.core.bibliographic.network.ContributorEnrichmentSource
import com.example.core.bibliographic.network.HttpContributorEnrichmentSource
import com.example.core.bibliographic.network.OpenLibraryAuthorData
import com.example.core.bibliographic.network.WikidataAuthorData
import com.example.core.data.local.db.ContributorDao
import com.example.core.data.local.db.ContributorEntity
import com.example.core.model.CandidateContributor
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
 * Marco 3: on-demand biographical enrichment for contributors with confirmed
 * external identity. There is no Author Detail screen yet, so this is the
 * callable service the future screen will invoke on first opening: local data
 * is returned immediately by callers, this only fills/refreshes editorial
 * fields in the background.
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
 * - Photographs come only from the confirmed identifier (Open Library photo
 *   id or Wikidata P18 Commons file). Only the reference and its provenance
 *   are persisted; the image itself is loaded/cached by Coil later, never
 *   downloaded permanently here.
 */
class ContributorEnrichmentRepository(
  private val contributorDao: ContributorDao,
  private val source: ContributorEnrichmentSource,
  private val clock: () -> Long = { System.currentTimeMillis() },
  private val freshnessMillis: Long = DEFAULT_FRESHNESS_MILLIS,
) {
  private val inFlightLocks = ConcurrentHashMap<Long, Mutex>()

  suspend fun enrichIfNeeded(
    contributorId: Long,
    forceRefresh: Boolean = false,
  ): ContributorEnrichmentResult {
    val lock = inFlightLocks.getOrPut(contributorId) { Mutex() }
    return lock.withLock { enrichLocked(contributorId, forceRefresh) }
  }

  private suspend fun enrichLocked(
    contributorId: Long,
    forceRefresh: Boolean,
  ): ContributorEnrichmentResult {
    val row =
      contributorDao.getContributorById(contributorId)
        ?: return ContributorEnrichmentResult(ContributorEnrichmentOutcome.NOT_FOUND)

    if (row.identityResolutionState != ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL) {
      return ContributorEnrichmentResult(ContributorEnrichmentOutcome.SKIPPED_IDENTITY, row)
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

    val now = clock()
    val last = row.lastEnrichmentAtEpochMillis
    if (!forceRefresh && last != null && now - last in 0 until freshnessMillis) {
      return ContributorEnrichmentResult(ContributorEnrichmentOutcome.SKIPPED_FRESH, row)
    }

    val openLibrary = olid?.let { source.fetchOpenLibraryAuthor(it) }
    val wikidata = qid?.let { source.fetchWikidataAuthor(it) }

    if (openLibrary == null && wikidata == null) {
      // Every applicable source failed to answer. Nothing is written, not even
      // the attempt timestamp, so a later opening may retry.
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

    val merged = merge(row, openLibrary, wikidata, now)
    contributorDao.updateContributorEnrichment(
      id = merged.id,
      biography = merged.biography,
      biographySource = merged.biographySource,
      biographyLanguage = merged.biographyLanguage,
      birthDateText = merged.birthDateText,
      deathDateText = merged.deathDateText,
      nationality = merged.nationality,
      photoReference = merged.photoReference,
      photoSource = merged.photoSource,
      lastEnrichmentAtEpochMillis = merged.lastEnrichmentAtEpochMillis,
    )
    val changed =
      merged.copy(lastEnrichmentAtEpochMillis = row.lastEnrichmentAtEpochMillis) != row
    return ContributorEnrichmentResult(
      if (changed) ContributorEnrichmentOutcome.ENRICHED
      else ContributorEnrichmentOutcome.NO_DATA,
      merged,
    )
  }

  private fun merge(
    row: ContributorEntity,
    openLibrary: OpenLibraryAuthorData?,
    wikidata: WikidataAuthorData?,
    now: Long,
  ): ContributorEntity {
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

    // Photograph: only from the confirmed identifier. Open Library photo id
    // first (primary source), otherwise the Wikidata P18 Commons file.
    val incomingPhoto: Pair<String, String>? =
      when {
        openLibrary?.photoIds?.isNotEmpty() == true ->
          "openlibrary:${openLibrary.photoIds.first()}" to
            "openlibrary;license=not-provided-by-api;attribution=Open Library"
        !wikidata?.imageFileName.isNullOrBlank() ->
          "wikimedia-commons:${wikidata.imageFileName}" to
            buildString {
              append("wikimedia-commons")
              append(";license=").append(wikidata.imageLicense ?: "unknown")
              wikidata.imageArtist?.let { append(";artist=").append(it) }
              append(";attribution=Wikimedia Commons")
            }
        else -> null
      }
    val acceptPhoto =
      incomingPhoto != null && (row.photoReference.isNullOrBlank() || !customized)

    return row.copy(
      biography = if (acceptBio) incomingBio!!.first else row.biography,
      biographySource = if (acceptBio) incomingBio!!.second else row.biographySource,
      biographyLanguage = if (acceptBio) incomingBio!!.third else row.biographyLanguage,
      birthDateText =
        pick(row.birthDateText, openLibrary?.birthDateText ?: wikidata?.birthDateText),
      deathDateText =
        pick(row.deathDateText, openLibrary?.deathDateText ?: wikidata?.deathDateText),
      nationality = pick(row.nationality, wikidata?.nationality),
      photoReference = if (acceptPhoto) incomingPhoto!!.first else row.photoReference,
      photoSource = if (acceptPhoto) incomingPhoto!!.second else row.photoSource,
      lastEnrichmentAtEpochMillis = now,
    )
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
     * Derivable display URL for a persisted photo reference, for Coil to load
     * and cache. The reference is the identity; the URL is never persisted.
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
