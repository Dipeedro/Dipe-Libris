package com.example.core.bibliographic.network

import com.example.core.model.BibliographicMath
import java.net.URLEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Marco 3: remote editorial data for a contributor whose external identity is
 * already confirmed. Fetching is always by identifier (OLID / QID), never by
 * name, so a homonym can never be enriched with another person's biography or
 * photograph. Nothing here persists; the repository decides what may be saved.
 */
data class OpenLibraryAuthorData(
  val olid: String,
  val name: String? = null,
  val alternateNames: List<String> = emptyList(),
  val biography: String? = null,
  /** Open Library does not declare the biography language; null means unknown. */
  val biographyLanguage: String? = null,
  val birthDateText: String? = null,
  val deathDateText: String? = null,
  /** Provider photo ids from the author record, in source order. */
  val photoIds: List<Long> = emptyList(),
  /** Cross-reference declared by Open Library itself (remote_ids.wikidata). */
  val wikidataQid: String? = null,
)

data class WikidataAuthorData(
  val qid: String,
  val label: String? = null,
  /** Short biographical description, Portuguese preferred by the fetcher. */
  val description: String? = null,
  val descriptionLanguage: String? = null,
  val birthDateText: String? = null,
  val deathDateText: String? = null,
  val nationality: String? = null,
  /** Occupation labels in source order, capped by the fetcher. */
  val occupations: List<String> = emptyList(),
  /** Wikimedia Commons file name from P18, without the "File:" prefix. */
  val imageFileName: String? = null,
  /** License short name from Commons imageinfo, when it could be inspected. */
  val imageLicense: String? = null,
  val imageArtist: String? = null,
  val imageAttribution: String? = null,
  val imageCredit: String? = null,
  val imageLicenseUrl: String? = null,
  /** Cross-reference declared by Wikidata itself (P648 Open Library ID). */
  val openLibraryId: String? = null,
  /** Declared instance-of human (P31=Q5); candidate search requires this. */
  val isHuman: Boolean = false,
)

interface ContributorEnrichmentSource {
  /** Null means the source could not be read (network, HTTP error, bad payload). */
  suspend fun fetchOpenLibraryAuthor(olid: String): OpenLibraryAuthorData?

  suspend fun fetchWikidataAuthor(qid: String): WikidataAuthorData?
}

/**
 * HTTP implementation reusing the shared bibliographic OkHttp client.
 *
 * Endpoints (read-only, by identifier only):
 * - Open Library: GET https://openlibrary.org/authors/{OLID}.json
 * - Wikidata: GET https://www.wikidata.org/w/api.php?action=wbgetentities
 *   &ids={QID}&props=claims|descriptions|labels&languages=pt-br|pt|en
 * - Commons (license inspection for the P18 image only):
 *   GET https://commons.wikimedia.org/w/api.php?action=query&titles=File:{name}
 *   &prop=imageinfo&iiprop=extmetadata
 */
class HttpContributorEnrichmentSource(
  private val client: OkHttpClient = BibliographicHttpClients.okHttpClient,
  private val openLibraryBaseUrl: String = "https://openlibrary.org",
  private val wikidataApiUrl: String = "https://www.wikidata.org/w/api.php",
  private val commonsApiUrl: String = "https://commons.wikimedia.org/w/api.php",
) : ContributorEnrichmentSource {

  private val json = BibliographicHttpClients.json

  override suspend fun fetchOpenLibraryAuthor(olid: String): OpenLibraryAuthorData? {
    val clean = olid.trim().removePrefix("/authors/")
    if (!OLID_REGEX.matches(clean)) return null
    val body = getText("$openLibraryBaseUrl/authors/$clean.json") ?: return null
    val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
    val bioElement = root["bio"]
    val bioRaw =
      when (bioElement) {
        is JsonObject -> bioElement["value"]?.jsonPrimitive?.contentOrNull
        else -> bioElement?.jsonPrimitive?.contentOrNull
      }
    return OpenLibraryAuthorData(
      olid = clean,
      name = root.stringOrNull("name")?.let { BibliographicMath.sanitizeDisplayText(it) },
      alternateNames =
        root["alternate_names"]?.jsonArray?.mapNotNull {
          it.jsonPrimitive.contentOrNull?.let { n -> BibliographicMath.sanitizeDisplayText(n) }
        } ?: emptyList(),
      biography = BibliographicMath.stripHtmlTags(bioRaw)?.takeIf { it.isNotBlank() },
      biographyLanguage = null,
      birthDateText = root.stringOrNull("birth_date")?.takeIf { it.isNotBlank() },
      deathDateText = root.stringOrNull("death_date")?.takeIf { it.isNotBlank() },
      photoIds =
        root["photos"]?.jsonArray?.mapNotNull {
          it.jsonPrimitive.contentOrNull?.toLongOrNull()?.takeIf { id -> id > 0 }
        } ?: emptyList(),
      wikidataQid =
        root["remote_ids"]?.jsonObject?.stringOrNull("wikidata")
          ?.trim()?.takeIf { QID_REGEX.matches(it) },
    )
  }

  override suspend fun fetchWikidataAuthor(qid: String): WikidataAuthorData? {
    val clean = qid.trim()
    if (!QID_REGEX.matches(clean)) return null
    val url =
      "$wikidataApiUrl?action=wbgetentities&ids=$clean" +
        "&props=claims|descriptions|labels&languages=pt-br|pt|en&format=json"
    val body = getText(url) ?: return null
    val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
    val entity = root["entities"]?.jsonObject?.get(clean)?.jsonObject ?: return null
    if (entity.containsKey("missing")) return null

    val descriptions = entity["descriptions"]?.jsonObject
    val descriptionLang =
      listOf("pt-br", "pt", "en").firstOrNull { lang ->
        descriptions?.get(lang)?.jsonObject?.stringOrNull("value")?.isNotBlank() == true
      }
    val labels = entity["labels"]?.jsonObject
    val label =
      listOf("pt-br", "pt", "en").firstNotNullOfOrNull { lang ->
        labels?.get(lang)?.jsonObject?.stringOrNull("value")
      }?.let { BibliographicMath.sanitizeDisplayText(it) }

    val claims = entity["claims"]?.jsonObject ?: JsonObject(emptyMap())
    val imageFileName =
      claimStringValues(claims, "P18").firstOrNull()
        ?.removePrefix("File:")?.takeIf { it.isNotBlank() }
    val license = imageFileName?.let { fetchCommonsLicense(it) }

    // Nationality (P27) and occupation (P106) are entity references; resolve
    // their labels in one extra read-only call.
    val refQids =
      (claimEntityIds(claims, "P27") + claimEntityIds(claims, "P106")).distinct().take(10)
    val refLabels = if (refQids.isEmpty()) emptyMap() else fetchLabels(refQids)

    return WikidataAuthorData(
      qid = clean,
      label = label,
      description =
        descriptionLang?.let { lang ->
          descriptions?.get(lang)?.jsonObject?.stringOrNull("value")
            ?.let { BibliographicMath.stripHtmlTags(it) }?.takeIf { it.isNotBlank() }
        },
      descriptionLanguage = descriptionLang,
      birthDateText = claimTimeValues(claims, "P569").firstOrNull(),
      deathDateText = claimTimeValues(claims, "P570").firstOrNull(),
      nationality =
        claimEntityIds(claims, "P27").mapNotNull { refLabels[it] }
          .takeIf { it.isNotEmpty() }?.joinToString(", "),
      occupations =
        claimEntityIds(claims, "P106").mapNotNull { refLabels[it] }
          .map { it.trim() }.filter { it.isNotBlank() }.distinct().take(MAX_OCCUPATIONS),
      imageFileName = imageFileName,
      imageLicense = license?.license,
      imageArtist = license?.artist,
      imageAttribution = license?.attribution,
      imageCredit = license?.credit,
      imageLicenseUrl = license?.licenseUrl,
      openLibraryId =
        claimStringValues(claims, "P648").firstOrNull()
          ?.trim()?.removePrefix("/authors/")?.takeIf { OLID_REGEX.matches(it) },
      isHuman = "Q5" in claimEntityIds(claims, "P31"),
    )
  }

  private data class CommonsImageMetadata(
    val license: String?,
    val artist: String?,
    val attribution: String?,
    val credit: String?,
    val licenseUrl: String?,
  )

  /** License and attribution metadata from Commons extmetadata, when available. */
  private suspend fun fetchCommonsLicense(fileName: String): CommonsImageMetadata? {
    val title = URLEncoder.encode("File:$fileName", "UTF-8")
    val url =
      "$commonsApiUrl?action=query&titles=$title&prop=imageinfo&iiprop=extmetadata&format=json"
    val body = getText(url) ?: return null
    val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
    val pages = root["query"]?.jsonObject?.get("pages")?.jsonObject ?: return null
    val page = pages.values.firstOrNull()?.jsonObject ?: return null
    val ext =
      page["imageinfo"]?.jsonArray?.firstOrNull()?.jsonObject
        ?.get("extmetadata")?.jsonObject ?: return null
    fun meta(key: String): String? =
      ext[key]?.jsonObject?.stringOrNull("value")
        ?.let { BibliographicMath.stripHtmlTags(it) }?.takeIf { it.isNotBlank() }
    return CommonsImageMetadata(
      license = meta("LicenseShortName") ?: meta("UsageTerms"),
      artist = meta("Artist"),
      attribution = meta("Attribution"),
      credit = meta("Credit"),
      licenseUrl = meta("LicenseUrl"),
    )
  }

  private suspend fun fetchLabels(qids: List<String>): Map<String, String> {
    val url =
      "$wikidataApiUrl?action=wbgetentities&ids=${qids.joinToString("|")}" +
        "&props=labels&languages=pt-br|pt|en&format=json"
    val body = getText(url) ?: return emptyMap()
    val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
      ?: return emptyMap()
    val entities = root["entities"]?.jsonObject ?: return emptyMap()
    return buildMap {
      for ((id, element) in entities) {
        val labels = element.jsonObject["labels"]?.jsonObject ?: continue
        val label =
          listOf("pt-br", "pt", "en").firstNotNullOfOrNull { lang ->
            labels[lang]?.jsonObject?.stringOrNull("value")
          }?.let { BibliographicMath.sanitizeDisplayText(it) }
        if (label != null) put(id, label)
      }
    }
  }

  private suspend fun getText(url: String): String? =
    runCatching {
        val request = Request.Builder().url(url).get().build()
        val response = client.executeTextCall(request)
        if (response.isSuccessful) response.body else null
      }
      .getOrNull()

  private fun JsonObject.stringOrNull(key: String): String? =
    this[key]?.jsonPrimitive?.contentOrNull

  private fun claimValues(claims: JsonObject, property: String): List<JsonObject> =
    claims[property]?.jsonArray?.mapNotNull { item ->
      runCatching {
          item.jsonObject["mainsnak"]?.jsonObject
            ?.get("datavalue")?.jsonObject?.get("value")?.jsonObject
        }
        .getOrNull()
    } ?: emptyList()

  private fun claimEntityIds(claims: JsonObject, property: String): List<String> =
    claimValues(claims, property).mapNotNull { it.stringOrNull("id") }
      .filter { QID_REGEX.matches(it) }

  private fun claimStringValues(claims: JsonObject, property: String): List<String> =
    claims[property]?.jsonArray?.mapNotNull { item ->
      runCatching {
          item.jsonObject["mainsnak"]?.jsonObject
            ?.get("datavalue")?.jsonObject?.get("value")?.jsonPrimitive?.contentOrNull
        }
        .getOrNull()
    } ?: emptyList()

  /** Time claims keep the source representation, trimmed of the time part. */
  private fun claimTimeValues(claims: JsonObject, property: String): List<String> =
    claimValues(claims, property).mapNotNull { value ->
      value.stringOrNull("time")?.substringBefore('T')?.removePrefix("+")
        ?.takeIf { it.isNotBlank() }
    }

  companion object {
    val OLID_REGEX = Regex("OL[0-9]+A")
    val QID_REGEX = Regex("Q[0-9]+")
    const val MAX_OCCUPATIONS = 6
  }
}
