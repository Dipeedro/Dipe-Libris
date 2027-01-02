package com.example.core.bibliographic.network

import com.example.core.model.BibliographicMath
import com.example.core.model.ContributorGrammaticalGender
import java.io.IOException
import java.net.URLEncoder
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Marco 5A: external author identity candidates for the assisted association
 * flow. Searching by name only LOCATES candidates for the user to compare;
 * it never confirms identity and nothing here persists. Confirmation is an
 * explicit user act in the identity repository.
 */
data class ExternalAuthorCandidate(
  val name: String,
  val alternateNames: List<String> = emptyList(),
  val openLibraryOlid: String? = null,
  val wikidataQid: String? = null,
  val birthDateText: String? = null,
  val deathDateText: String? = null,
  /** Open Library top work / Wikidata description, as comparison evidence. */
  val evidence: String? = null,
  /**
   * Structured Open Library top-work title, when declared. This is
   * the only candidate work evidence strong enough for automatic
   * identification; a free-text description never is.
   */
  val topWorkTitle: String? = null,
  val occupations: List<String> = emptyList(),
  val grammaticalGender: ContributorGrammaticalGender? = null,
  /** Sources that declared this candidate: "openlibrary" and/or "wikidata". */
  val sources: Set<String> = emptySet(),
  /** Local canonical row already owning one of these identifiers, if any. */
  val existingOwnerId: Long? = null,
  val existingOwnerName: String? = null,
  /** The identifier is physically owned by more than one row/group. */
  val existingOwnerConflict: Boolean = false,
) {
  val hasIdentifier: Boolean
    get() = openLibraryOlid != null || wikidataQid != null
}

/** Candidates plus sources that failed; failure is never an empty result. */
data class ExternalCandidateSearchResult(
  val candidates: List<ExternalAuthorCandidate>,
  val failedSources: Set<String> = emptySet(),
)

interface AuthorIdentityCandidateSource {
  suspend fun searchOpenLibraryAuthors(name: String): List<ExternalAuthorCandidate>

  suspend fun searchWikidataAuthors(name: String): List<ExternalAuthorCandidate>
}

/**
 * HTTP implementation reusing the shared bibliographic OkHttp client.
 *
 * - Open Library: GET /search/authors.json?q={name} (key, alternate names,
 *   dates, top work), then the author record by OLID for the declared
 *   Wikidata cross-reference.
 * - Wikidata: wbsearchentities by label, then the entity by QID through the
 *   Marco 3 fetcher for dates, occupations and the declared Open Library
 *   cross-reference.
 *
 * Candidates from both sources are combined by the repository only when a
 * cross-reference matches exactly.
 */
class HttpAuthorIdentityCandidateSource(
  private val client: OkHttpClient = BibliographicHttpClients.okHttpClient,
  private val openLibraryBaseUrl: String = "https://openlibrary.org",
  private val wikidataApiUrl: String = "https://www.wikidata.org/w/api.php",
  private val enrichmentSource: ContributorEnrichmentSource =
    HttpContributorEnrichmentSource(client = client),
) : AuthorIdentityCandidateSource {

  private val json = BibliographicHttpClients.json

  override suspend fun searchOpenLibraryAuthors(
    name: String
  ): List<ExternalAuthorCandidate> {
    val query = name.trim()
    if (query.isEmpty()) return emptyList()
    val encoded = URLEncoder.encode(query, "UTF-8")
    val body = getText("$openLibraryBaseUrl/search/authors.json?q=$encoded&limit=$MAX_CANDIDATES")
    val root =
      runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
        ?: throw IOException("Open Library author search returned an unreadable payload")
    val docs =
      root["docs"]?.jsonArray
        ?: throw IOException("Open Library author search returned no docs array")
    return docs.mapNotNull { element ->
      val doc = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
      val olid =
        doc.stringOrNull("key")?.trim()?.removePrefix("/authors/")
          ?.takeIf { HttpContributorEnrichmentSource.OLID_REGEX.matches(it) }
          ?: return@mapNotNull null
      val candidateName =
        doc.stringOrNull("name")?.let { BibliographicMath.sanitizeDisplayText(it) }
          ?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
      // Declared cross-reference only; absence is not a contradiction.
      val detail = enrichmentSource.fetchOpenLibraryAuthor(olid)
      ExternalAuthorCandidate(
        name = candidateName,
        alternateNames =
          doc["alternate_names"]?.jsonArray?.mapNotNull {
            it.jsonPrimitive.contentOrNull
              ?.let { n -> BibliographicMath.sanitizeDisplayText(n) }
              ?.takeIf { n -> n.isNotBlank() }
          } ?: detail?.alternateNames.orEmpty(),
        openLibraryOlid = olid,
        wikidataQid = detail?.wikidataQid,
        birthDateText =
          doc.stringOrNull("birth_date")?.takeIf { it.isNotBlank() }
            ?: detail?.birthDateText,
        deathDateText =
          doc.stringOrNull("death_date")?.takeIf { it.isNotBlank() }
            ?: detail?.deathDateText,
        evidence = doc.stringOrNull("top_work")?.takeIf { it.isNotBlank() },
        topWorkTitle = doc.stringOrNull("top_work")?.takeIf { it.isNotBlank() },
        sources = setOf(SOURCE_OPEN_LIBRARY),
      )
    }
  }

  override suspend fun searchWikidataAuthors(
    name: String
  ): List<ExternalAuthorCandidate> {
    val query = name.trim()
    if (query.isEmpty()) return emptyList()
    val encoded = URLEncoder.encode(query, "UTF-8")
    val body =
      getText(
        "$wikidataApiUrl?action=wbsearchentities&search=$encoded" +
          "&language=pt&uselang=pt&type=item&limit=$MAX_CANDIDATES&format=json"
      )
    val root =
      runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
        ?: throw IOException("Wikidata author search returned an unreadable payload")
    val results =
      root["search"]?.jsonArray
        ?: throw IOException("Wikidata author search returned no search array")
    return results.mapNotNull { element ->
      val item = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
      val qid =
        item.stringOrNull("id")?.trim()
          ?.takeIf { HttpContributorEnrichmentSource.QID_REGEX.matches(it) }
          ?: return@mapNotNull null
      val detail =
        enrichmentSource.fetchWikidataAuthor(qid)
          ?: throw IOException("Wikidata entity $qid could not be verified")
      // A street, museum, work or other homonymous entity is not an author
      // candidate. Only an entity declared instance-of human (P31=Q5) is
      // offered for identity confirmation.
      if (!detail.isHuman) return@mapNotNull null
      val candidateName =
        detail?.label
          ?: item.stringOrNull("label")?.let { BibliographicMath.sanitizeDisplayText(it) }
          ?: return@mapNotNull null
      ExternalAuthorCandidate(
        name = candidateName,
        alternateNames =
          item["aliases"]?.jsonArray?.mapNotNull {
            it.jsonPrimitive.contentOrNull
              ?.let { n -> BibliographicMath.sanitizeDisplayText(n) }
              ?.takeIf { n -> n.isNotBlank() }
          } ?: emptyList(),
        openLibraryOlid = detail?.openLibraryId,
        wikidataQid = qid,
        birthDateText = detail?.birthDateText,
        deathDateText = detail?.deathDateText,
        evidence =
          detail?.description ?: item.stringOrNull("description")?.takeIf { it.isNotBlank() },
        occupations = detail?.occupations.orEmpty(),
        grammaticalGender = detail?.grammaticalGender,
        sources = setOf(SOURCE_WIKIDATA),
      )
    }
  }

  private suspend fun getText(url: String): String {
    val request = Request.Builder().url(url).get().build()
    val response = client.executeTextCall(request)
    if (!response.isSuccessful) {
      throw IOException("Author candidate search failed with HTTP ${response.code}")
    }
    return response.body ?: throw IOException("Author candidate search returned an empty body")
  }

  private fun kotlinx.serialization.json.JsonObject.stringOrNull(key: String): String? =
    this[key]?.jsonPrimitive?.contentOrNull

  companion object {
    const val SOURCE_OPEN_LIBRARY = "openlibrary"
    const val SOURCE_WIKIDATA = "wikidata"
    const val MAX_CANDIDATES = 8
  }
}
