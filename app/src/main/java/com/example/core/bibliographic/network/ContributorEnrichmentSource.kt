package com.example.core.bibliographic.network

import com.example.core.model.BibliographicMath
import com.example.core.model.ContributorGrammaticalGender
import java.net.URLEncoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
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
  /** Declared P21 grammatical gender; null when absent or conflicting. */
  val grammaticalGender: ContributorGrammaticalGender? = null,
  /** Minimal provenance, e.g. wikidata:P21:Q6581072. */
  val grammaticalGenderSource: String? = null,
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
  /**
   * Marco 5B.2.1: a necessary subquery (reference labels or Commons license
   * inspection) failed technically, so this payload may be missing data the
   * entity actually declares. A legitimately empty subquery answer (the
   * property/label/metadata simply does not exist) does not set this.
   * Enrichment classification must treat the aggregate as partial, never
   * complete, when this is set.
   */
  val hasIncompleteSubqueries: Boolean = false,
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
    val root =
      runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
        ?: return null
    // Marco 5B.2.3: syntactically valid JSON whose consumed fields have
    // unexpected types is a technical failure of this source (null), so
    // aggregate classification can mark partial/total failure. A field
    // that is absent or JSON null is a legitimate absence; values are
    // never converted from another type or invented.
    if (!isValidOpenLibraryPayload(root)) return null
    val bioElement = root["bio"]
    val bioRaw =
      when (bioElement) {
        is JsonObject -> bioElement.stringOrNull("value")
        is JsonPrimitive -> bioElement.takeIf { it.isString }?.contentOrNull
        else -> null
      }
    return OpenLibraryAuthorData(
      olid = clean,
      name = root.stringOrNull("name")?.let { BibliographicMath.sanitizeDisplayText(it) },
      alternateNames =
        (root["alternate_names"] as? JsonArray)?.mapNotNull {
          (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.contentOrNull
            ?.let { n -> BibliographicMath.sanitizeDisplayText(n) }
        } ?: emptyList(),
      biography = BibliographicMath.stripHtmlTags(bioRaw)?.takeIf { it.isNotBlank() },
      biographyLanguage = null,
      birthDateText = root.stringOrNull("birth_date")?.takeIf { it.isNotBlank() },
      deathDateText = root.stringOrNull("death_date")?.takeIf { it.isNotBlank() },
      photoIds =
        (root["photos"] as? JsonArray)?.mapNotNull {
          (it as? JsonPrimitive)?.longOrNull?.takeIf { id -> id > 0 }
        } ?: emptyList(),
      wikidataQid =
        (root["remote_ids"] as? JsonObject)?.stringOrNull("wikidata")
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
    val root =
      runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
        ?: return null
    val entity =
      (root["entities"] as? JsonObject)?.get(clean) as? JsonObject ?: return null
    if (entity.containsKey("missing")) return null
    // Marco 5B.2.3: validate labels, descriptions and every consumed
    // claim property before interpreting them. Unexpected structure is a
    // technical failure of the main payload (null), never an exception
    // escaping aggregate classification and never a complete success.
    // Absent properties remain legitimate absence.
    if (!isValidWikidataPayload(entity)) return null

    val descriptions = entity["descriptions"] as? JsonObject
    val descriptionLang =
      listOf("pt-br", "pt", "en").firstOrNull { lang ->
        (descriptions?.get(lang) as? JsonObject)?.stringOrNull("value")
          ?.isNotBlank() == true
      }
    val labels = entity["labels"] as? JsonObject
    val label =
      listOf("pt-br", "pt", "en").firstNotNullOfOrNull { lang ->
        (labels?.get(lang) as? JsonObject)?.stringOrNull("value")
      }?.let { BibliographicMath.sanitizeDisplayText(it) }

    val claims = entity["claims"] as? JsonObject ?: JsonObject(emptyMap())
    // Marco 5B.2: every claim below is read through the conservative rank,
    // precision, calendar and conflict rules in rankedClaimValues /
    // claimDateText / uniqueClaimString. Ambiguity omits the field instead
    // of picking the first statement the API happened to return.
    val imageFileName =
      uniqueClaimString(claims, "P18") { raw ->
        raw.trim().removePrefix("File:").takeIf { it.isNotBlank() }
      }
    val licenseResult = imageFileName?.let { fetchCommonsLicense(it) }
    val license = licenseResult?.metadata

    // Nationality (P27) and occupation (P106) are entity references; resolve
    // their labels in one extra read-only call.
    val refQids =
      (claimEntityIds(claims, "P27") + claimEntityIds(claims, "P106")).distinct().take(10)
    val refLabelsResult = if (refQids.isEmpty()) emptyMap() else fetchLabels(refQids)
    val refLabels = refLabelsResult.orEmpty()
    // Marco 5B.2.1: a technically failed necessary subquery makes the whole
    // Wikidata payload incomplete. Legitimately empty answers (no label in
    // the requested languages, no Commons metadata for the file) are not
    // failures and do not set this.
    val hasIncompleteSubqueries =
      licenseResult?.failed == true || refLabelsResult == null
    val declaredGender = grammaticalGender(claims)

    return WikidataAuthorData(
      qid = clean,
      label = label,
      description =
        descriptionLang?.let { lang ->
          (descriptions?.get(lang) as? JsonObject)?.stringOrNull("value")
            ?.let { BibliographicMath.stripHtmlTags(it) }?.takeIf { it.isNotBlank() }
        },
      descriptionLanguage = descriptionLang,
      birthDateText = claimDateText(claims, "P569"),
      deathDateText = claimDateText(claims, "P570"),
      nationality =
        claimEntityIds(claims, "P27").mapNotNull { refLabels[it] }
          .map { it.trim() }.filter { it.isNotBlank() }.distinct()
          .takeIf { it.isNotEmpty() }?.joinToString(", "),
      occupations =
        claimEntityIds(claims, "P106").mapNotNull { refLabels[it] }
          .map { it.trim() }.filter { it.isNotBlank() }.distinct().take(MAX_OCCUPATIONS),
      grammaticalGender = declaredGender?.first,
      grammaticalGenderSource = declaredGender?.second,
      imageFileName = imageFileName,
      imageLicense = license?.license,
      imageArtist = license?.artist,
      imageAttribution = license?.attribution,
      imageCredit = license?.credit,
      imageLicenseUrl = license?.licenseUrl,
      openLibraryId =
        uniqueClaimString(claims, "P648") { raw ->
          raw.trim().removePrefix("/authors/").takeIf { OLID_REGEX.matches(it) }
        },
      // Human only when Q5 survives the rank rules: a deprecated Q5, or a
      // normal Q5 superseded by a preferred non-human instance-of, is not
      // enough to call the entity a person.
      isHuman = "Q5" in claimEntityIds(claims, "P31"),
      hasIncompleteSubqueries = hasIncompleteSubqueries,
    )
  }

  private data class CommonsImageMetadata(
    val license: String?,
    val artist: String?,
    val attribution: String?,
    val credit: String?,
    val licenseUrl: String?,
  )

  /**
   * Outcome of a necessary subquery. [failed] is a technical failure (HTTP,
   * network or unparseable payload); a well-formed answer that simply has
   * no metadata is a legitimate empty result with [failed] false.
   */
  private data class CommonsLicenseResult(
    val metadata: CommonsImageMetadata?,
    val failed: Boolean,
  )

  /** License and attribution metadata from Commons extmetadata, when available. */
  private suspend fun fetchCommonsLicense(fileName: String): CommonsLicenseResult {
    val title = URLEncoder.encode("File:$fileName", "UTF-8")
    val url =
      "$commonsApiUrl?action=query&titles=$title&prop=imageinfo&iiprop=extmetadata&format=json"
    val body = getText(url) ?: return CommonsLicenseResult(null, failed = true)
    val root =
      runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
        ?: return CommonsLicenseResult(null, failed = true)
    // Marco 5B.2.2: syntactically valid JSON with an unexpected structure
    // is a technical failure of this subquery, never a legitimate absence
    // and never an uncaught exception escaping classification. Every level
    // that is present must have the expected type; only a genuinely absent
    // page, imageinfo or extmetadata is a legitimate empty answer.
    val query = root["query"] as? JsonObject
      ?: return CommonsLicenseResult(null, failed = true)
    val pages = query["pages"] as? JsonObject
      ?: return CommonsLicenseResult(null, failed = true)
    val pageElement = pages.values.firstOrNull()
    val page =
      if (pageElement == null) {
        null
      } else {
        pageElement as? JsonObject
          ?: return CommonsLicenseResult(null, failed = true)
      }
    val imageInfoElement = page?.get("imageinfo")
    val imageInfo =
      if (imageInfoElement == null) {
        null
      } else {
        val imageInfoArray = imageInfoElement as? JsonArray
          ?: return CommonsLicenseResult(null, failed = true)
        imageInfoArray.firstOrNull()
          ?.let { it as? JsonObject ?: return CommonsLicenseResult(null, failed = true) }
      }
    val extElement = imageInfo?.get("extmetadata")
    val ext =
      if (extElement == null) {
        null
      } else {
        extElement as? JsonObject
          ?: return CommonsLicenseResult(null, failed = true)
      }
    var malformed = false
    fun meta(key: String): String? {
      val entry = ext?.get(key) ?: return null
      val entryObject = entry as? JsonObject
      if (entryObject == null) {
        malformed = true
        return null
      }
      val value = entryObject["value"] ?: return null
      val primitive = value as? JsonPrimitive
      if (primitive == null || !primitive.isString) {
        malformed = true
        return null
      }
      return primitive.contentOrNull
        ?.let { BibliographicMath.stripHtmlTags(it) }?.takeIf { it.isNotBlank() }
    }
    val metadata =
      CommonsImageMetadata(
        license = meta("LicenseShortName") ?: meta("UsageTerms"),
        artist = meta("Artist"),
        attribution = meta("Attribution"),
        credit = meta("Credit"),
        licenseUrl = meta("LicenseUrl"),
      )
    if (malformed) return CommonsLicenseResult(null, failed = true)
    return CommonsLicenseResult(metadata = metadata, failed = false)
  }

  /**
   * Reference labels, or null when the subquery failed technically. A
   * well-formed answer in which some entity simply has no label in the
   * requested languages is a legitimate empty result for that entity.
   */
  private suspend fun fetchLabels(qids: List<String>): Map<String, String>? {
    val url =
      "$wikidataApiUrl?action=wbgetentities&ids=${qids.joinToString("|")}" +
        "&props=labels&languages=pt-br|pt|en&format=json"
    val body = getText(url) ?: return null
    val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
      ?: return null
    // Marco 5B.2.2: unexpected structure is a technical failure (null),
    // while a well-formed entity without labels in the requested
    // languages is a legitimate empty result for that entity.
    val entities = root["entities"] as? JsonObject ?: return null
    return buildMap {
      for ((id, element) in entities) {
        val entity = element as? JsonObject ?: return null
        val labelsElement = entity["labels"] ?: continue
        val labels = labelsElement as? JsonObject ?: return null
        var label: String? = null
        for (lang in listOf("pt-br", "pt", "en")) {
          val entry = labels[lang] ?: continue
          val entryObject = entry as? JsonObject ?: return null
          val value = entryObject["value"] ?: continue
          val primitive = value as? JsonPrimitive ?: return null
          if (!primitive.isString) return null
          val text = primitive.contentOrNull?.takeIf { it.isNotBlank() } ?: continue
          label = BibliographicMath.sanitizeDisplayText(text)
          break
        }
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
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

  // Marco 5B.2.3 structural validation of the two main payloads. Absent
  // and JSON-null fields are legitimate absence. A present consumed field
  // with an incompatible type makes the whole source answer a technical
  // failure; the repository then classifies partial (other source valid)
  // or total failure (1-hour backoff), preserving valid data. Fields and
  // claim properties this fetcher does not consume are not validated.
  private fun JsonElement?.isAbsent(): Boolean = this == null || this is JsonNull

  private fun JsonObject.hasOptionalString(key: String): Boolean {
    val value = this[key]
    return value.isAbsent() || (value as? JsonPrimitive)?.isString == true
  }

  private fun isValidOpenLibraryPayload(root: JsonObject): Boolean {
    if (!root.hasOptionalString("name") ||
      !root.hasOptionalString("birth_date") ||
      !root.hasOptionalString("death_date")
    ) {
      return false
    }
    val bio = root["bio"]
    val bioValid =
      when {
        bio.isAbsent() -> true
        bio is JsonPrimitive -> bio.isString
        bio is JsonObject ->
          bio.hasOptionalString("value") && bio.hasOptionalString("type")
        else -> false
      }
    if (!bioValid) return false

    val alternateNames = root["alternate_names"]
    if (!alternateNames.isAbsent() &&
      (alternateNames !is JsonArray ||
        alternateNames.any { (it as? JsonPrimitive)?.isString != true })
    ) {
      return false
    }
    val photos = root["photos"]
    if (!photos.isAbsent() &&
      (photos !is JsonArray ||
        photos.any {
          val primitive = it as? JsonPrimitive
          primitive == null || primitive.isString || primitive.longOrNull == null
        })
    ) {
      return false
    }
    val remoteIds = root["remote_ids"]
    return remoteIds.isAbsent() ||
      (remoteIds is JsonObject && remoteIds.hasOptionalString("wikidata"))
  }

  private fun isValidWikidataPayload(entity: JsonObject): Boolean {
    for (sectionName in listOf("labels", "descriptions")) {
      val section = entity[sectionName]
      if (section.isAbsent()) continue
      if (section !is JsonObject) return false
      for (language in listOf("pt-br", "pt", "en")) {
        val entry = section[language]
        if (entry.isAbsent()) continue
        if (entry !is JsonObject ||
          !entry.hasOptionalString("value") ||
          !entry.hasOptionalString("language")
        ) {
          return false
        }
      }
    }

    val claims = entity["claims"]
    if (claims.isAbsent()) return true
    if (claims !is JsonObject) return false
    for (property in CONSUMED_CLAIM_PROPERTIES) {
      val statements = claims[property]
      if (statements.isAbsent()) continue
      if (statements !is JsonArray) return false
      for (item in statements) {
        if (!isValidClaimStatement(property, item)) return false
      }
    }
    return true
  }

  private fun isValidClaimStatement(property: String, item: JsonElement): Boolean {
    val statement = item as? JsonObject ?: return false
    if (!statement.hasOptionalString("rank") ||
      !statement.hasOptionalString("id") ||
      !statement.hasOptionalString("type")
    ) {
      return false
    }
    val mainsnak = statement["mainsnak"] as? JsonObject ?: return false
    if (!mainsnak.hasOptionalString("snaktype") ||
      !mainsnak.hasOptionalString("property") ||
      !mainsnak.hasOptionalString("datatype")
    ) {
      return false
    }
    val datavalue = mainsnak["datavalue"]
    if (!datavalue.isAbsent() &&
      (datavalue !is JsonObject || !datavalue.hasOptionalString("type"))
    ) {
      return false
    }
    val snakType = mainsnak.stringOrNull("snaktype")
    if (snakType != null && snakType != "value") return true
    val value = (datavalue as? JsonObject)?.get("value")
    if (value.isAbsent()) return false
    return when (property) {
      "P18", "P648" -> (value as? JsonPrimitive)?.isString == true
      "P21", "P27", "P31", "P106" ->
        value is JsonObject &&
          (value["id"] as? JsonPrimitive)?.isString == true
      "P569", "P570" -> {
        if (value !is JsonObject ||
          !value.hasOptionalString("time") ||
          !value.hasOptionalString("calendarmodel")
        ) {
          false
        } else {
          val precision = value["precision"]
          precision.isAbsent() ||
            ((precision as? JsonPrimitive)?.takeIf { !it.isString }
              ?.contentOrNull?.toIntOrNull() != null)
        }
      }
      else -> true
    }
  }

  /**
   * Marco 5B.2 conservative claim reading, applied to every property this
   * fetcher consumes (P18, P21, P27, P31, P106, P569, P570, P648):
   *
   * - Deprecated statements never contribute, and neither do statements with
   *   an unknown rank.
   * - When any preferred statement exists, only preferred statements are
   *   read; normal statements are superseded even if every preferred value
   *   turns out unusable (somevalue/novalue, Julian calendar, ambiguous).
   *   The field is then omitted rather than falling back to a value the
   *   editors explicitly ranked below another one.
   * - Without preferred statements, normal statements are read. A missing
   *   rank is treated as normal: real wbgetentities payloads always carry
   *   a rank, but older fixtures omit it and meant an ordinary statement.
   * - A missing snaktype is likewise read as an ordinary value snak, while
   *   an explicit somevalue/novalue contributes no value.
   */
  private fun rankedClaimValues(claims: JsonObject, property: String): List<JsonElement> {
    val statements = claims[property] as? JsonArray ?: return emptyList()
    val preferred = mutableListOf<JsonElement?>()
    val normal = mutableListOf<JsonElement?>()
    for (item in statements) {
      val statement = item as? JsonObject ?: continue
      val tier =
        when (statement.stringOrNull("rank")) {
          "preferred" -> preferred
          "normal", null -> normal
          else -> continue // deprecated or unknown rank: never read
        }
      val mainsnak =
        statement["mainsnak"] as? JsonObject
      val snakType = mainsnak?.stringOrNull("snaktype")
      val value =
        if (mainsnak == null || (snakType != null && snakType != "value")) {
          null
        } else {
          (mainsnak["datavalue"] as? JsonObject)?.get("value")
        }
      tier += value
    }
    val chosen = if (preferred.isNotEmpty()) preferred else normal
    return chosen.filterNotNull()
  }

  /**
   * Declared sex/gender (P21) for grammatical rendering only. Rank rules
   * are inherited from [claimEntityIds]: deprecated/unknown ranks never
   * contribute and preferred supersedes normal. Values in the same
   * grammatical category agree; values spanning categories are a real
   * conflict and omit the field. An unrecognized declared value is OTHER,
   * never a guess from name, photo or biography.
   */
  private fun grammaticalGender(
    claims: JsonObject
  ): Pair<ContributorGrammaticalGender, String>? {
    val ids = claimEntityIds(claims, "P21")
    if (ids.isEmpty()) return null
    val categories =
      ids.map { qid ->
        when (qid) {
          // female, trans woman, cisgender woman, female organism
          "Q6581072", "Q1052281", "Q15145778", "Q43445" ->
            ContributorGrammaticalGender.FEMININE
          // male, trans man, cisgender man, male organism
          "Q6581097", "Q2449503", "Q15145779", "Q44148" ->
            ContributorGrammaticalGender.MASCULINE
          else -> ContributorGrammaticalGender.OTHER
        }
      }.distinct()
    val category = categories.singleOrNull() ?: return null
    return category to "wikidata:P21:${ids.joinToString(",")}"
  }

  /** Entity references (P21/P27/P31/P106); several distinct values are legitimate. */
  private fun claimEntityIds(claims: JsonObject, property: String): List<String> =
    rankedClaimValues(claims, property)
      .mapNotNull { value ->
        (value as? JsonObject)?.stringOrNull("id")
      }
      .filter { QID_REGEX.matches(it) }
      .distinct()

  /**
   * Single-valued string claim (P18 photo, P648 cross-reference): repeated
   * copies of the same normalized value are fine, but two distinct valid
   * values are ambiguous and omit the field instead of guessing.
   */
  private fun uniqueClaimString(
    claims: JsonObject,
    property: String,
    normalize: (String) -> String?,
  ): String? =
    rankedClaimValues(claims, property)
      .mapNotNull { value ->
        (value as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.let(normalize)
      }
      .distinct()
      .singleOrNull()

  private data class ClaimDate(
    val year: Int,
    val month: Int?,
    val day: Int?,
    val precision: Int,
  ) {
    fun render(): String {
      val y = year.toString().padStart(4, '0')
      return when (precision) {
        11 -> "$y-${month!!.toString().padStart(2, '0')}-${day!!.toString().padStart(2, '0')}"
        10 -> "$y-${month!!.toString().padStart(2, '0')}"
        else -> y
      }
    }

    /** Two dates agree when every component both of them state is equal. */
    fun compatibleWith(other: ClaimDate): Boolean =
      year == other.year &&
        (month == null || other.month == null || month == other.month) &&
        (day == null || other.day == null || day == other.day)
  }

  /**
   * Date claim (P569/P570) rendered at its stated precision: 11 = day
   * (YYYY-MM-DD), 10 = month (YYYY-MM), 9 = year (YYYY). Coarser
   * precisions and anything finer than a day are omitted, never rounded.
   *
   * Only Gregorian dates are read. Real payloads always carry
   * calendarmodel "http://www.wikidata.org/entity/Q1985727" for Gregorian
   * (Q1985786 is Julian); a missing or different calendarmodel is omitted
   * without conversion, because a Julian date silently relabeled as
   * Gregorian would be wrong by days. The bare "Q1985727" and the https
   * form of the same URI are accepted as the same calendar.
   *
   * Conflict rule within the chosen rank tier: the value at the highest
   * precision wins only when it is unique at that precision and compatible
   * with every other valid value. Distinct values at the same precision,
   * or a finer value contradicting a coarser one, omit the date.
   */
  private fun claimDateText(claims: JsonObject, property: String): String? {
    val dates =
      rankedClaimValues(claims, property).mapNotNull { parseClaimDate(it) }.distinct()
    if (dates.isEmpty()) return null
    val highestPrecision = dates.maxOf { it.precision }
    val candidate = dates.filter { it.precision == highestPrecision }.singleOrNull()
      ?: return null
    if (dates.any { !it.compatibleWith(candidate) }) return null
    return candidate.render()
  }

  private fun parseClaimDate(value: JsonElement): ClaimDate? {
    val obj = value as? JsonObject ?: return null
    if (obj.stringOrNull("calendarmodel") !in GREGORIAN_CALENDAR_MODELS) return null
    val precision =
      (obj["precision"] as? JsonPrimitive)?.takeIf { !it.isString }
        ?.contentOrNull?.toIntOrNull()
        ?: return null
    if (precision !in 9..11) return null
    val time = obj.stringOrNull("time") ?: return null
    // Real payloads look like "+1839-06-21T00:00:00Z"; the leading "+" may
    // be absent, a "-" (year zero or earlier) never matches. Month/day are
    // "00" placeholders below their precision and are only validated at or
    // above it.
    val match = TIME_REGEX.matchEntire(time) ?: return null
    val year = match.groupValues[1].toIntOrNull()?.takeIf { it > 0 } ?: return null
    val month =
      if (precision >= 10) {
        match.groupValues[2].toIntOrNull()?.takeIf { it in 1..12 } ?: return null
      } else {
        null
      }
    val day =
      if (precision == 11) {
        match.groupValues[3].toIntOrNull()
          ?.takeIf { it in 1..daysInMonth(year, month!!) }
          ?: return null
      } else {
        null
      }
    return ClaimDate(year = year, month = month, day = day, precision = precision)
  }

  private fun daysInMonth(year: Int, month: Int): Int =
    when (month) {
      2 -> if ((year % 4 == 0 && year % 100 != 0) || year % 400 == 0) 29 else 28
      4, 6, 9, 11 -> 30
      else -> 31
    }

  companion object {
    val OLID_REGEX = Regex("OL[0-9]+A")
    val QID_REGEX = Regex("Q[0-9]+")
    const val MAX_OCCUPATIONS = 6

    /** Every Wikidata claim property read by this fetcher. */
    val CONSUMED_CLAIM_PROPERTIES =
      listOf("P18", "P21", "P27", "P31", "P106", "P569", "P570", "P648")

    /** Gregorian calendar (Q1985727) as declared in real time claim values. */
    val GREGORIAN_CALENDAR_MODELS =
      setOf(
        "http://www.wikidata.org/entity/Q1985727",
        "https://www.wikidata.org/entity/Q1985727",
        "Q1985727",
      )

    val TIME_REGEX = Regex("""\+?(\d{4,})-(\d{2})-(\d{2})(?:T\d{2}:\d{2}:\d{2}Z)?""")
  }
}
