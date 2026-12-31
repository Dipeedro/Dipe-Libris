package com.example.core.data.repository

import com.example.core.data.local.db.ContributorDao
import com.example.core.data.local.db.ContributorEntity
import com.example.core.data.local.db.ContributorWorkLinkRow
import com.example.core.data.local.media.ContributorPhotoLicensePolicy
import com.example.core.data.local.media.ContributorPhotoStorage
import com.example.core.model.BibliographicMath
import com.example.core.model.CandidateContributor
import java.io.File
import java.net.URI
import kotlinx.coroutines.flow.first
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Preview shown before the user explicitly copies the diagnostic JSON. */
data class AuthorDiagnosticTargetPreview(
  val requestedName: String,
  val normalizedName: String,
  val matches: List<AuthorDiagnosticMatchPreview>,
) {
  val matchCount: Int get() = matches.size
}

data class AuthorDiagnosticMatchPreview(
  val localId: Long,
  val storedName: String,
  val identityState: String?,
  val workLinkCount: Int,
)

data class AuthorDiagnosticExport(
  val previews: List<AuthorDiagnosticTargetPreview>,
  val json: String,
)

/**
 * Temporary, read-only diagnostic for the Machado de Assis / J. K. Rowling
 * author investigation. It deliberately resolves only those two exact
 * normalized names and returns every matching local row, including
 * duplicates. It never writes to Room, touches timestamps, downloads images
 * or makes an external request.
 */
class AuthorDiagnosticExporter(
  private val contributorDao: ContributorDao,
  private val photoStorage: ContributorPhotoStorage? = null,
) {
  suspend fun load(): AuthorDiagnosticExport {
    val targetExports = TARGET_NAMES.map { requestedName -> loadTarget(requestedName) }
    val root = buildJsonObject {
      put("diagnostic", "temporary_author_identity")
      put("readOnly", true)
      putJsonArray("targets") {
        targetExports.forEach { add(it.json) }
      }
    }
    return AuthorDiagnosticExport(
      previews = targetExports.map { it.preview },
      json = PRETTY_JSON.encodeToString(JsonElement.serializer(), root),
    )
  }

  private suspend fun loadTarget(requestedName: String): TargetExport {
    val normalizedName = BibliographicMath.normalizeText(requestedName)
    val rows = contributorDao.findAllByNormalizedName(normalizedName)
    val matches = rows.map { row ->
      val links = contributorDao.observeWorkLinksForContributor(row.id).first()
      MatchExport(row = row, links = links, json = matchJson(row, links))
    }
    val preview = AuthorDiagnosticTargetPreview(
      requestedName = requestedName,
      normalizedName = normalizedName,
      matches = matches.map { match ->
        AuthorDiagnosticMatchPreview(
          localId = match.row.id,
          storedName = match.row.name,
          identityState = match.row.identityResolutionState,
          workLinkCount = match.links.size,
        )
      },
    )
    val json = buildJsonObject {
      put("requestedName", requestedName)
      put("normalizedName", normalizedName)
      put("matchCount", matches.size)
      putJsonArray("matches") {
        matches.forEach { add(it.json) }
      }
    }
    return TargetExport(preview = preview, json = json)
  }

  private suspend fun matchJson(
    row: ContributorEntity,
    links: List<ContributorWorkLinkRow>,
  ) = buildJsonObject {
    val externalIds = parseExternalIds(row.externalIdsJson)
    val photoProvenance = sanitizedPhotoProvenance(row.photoSource)
    val localPath = row.photoLocalPath?.takeIf { it.isNotBlank() }
    val localFileExists = localPath?.let { path ->
      runCatching { File(path).isFile }.getOrDefault(false)
    } ?: false
    val localFileValid = when {
      localPath == null -> false
      photoStorage == null -> null
      else -> runCatching { photoStorage.resolveValidFile(localPath) != null }
        .getOrDefault(false)
    }

    put("localId", row.id)
    put("storedName", row.name)
    put("normalizedName", row.normalizedName)
    putNullableString("identityState", row.identityResolutionState)
    putJsonObject("externalIds") {
      putNullableString(
        "openLibraryOlid",
        externalIds[CandidateContributor.KEY_OPENLIBRARY_AUTHOR],
      )
      putNullableString(
        "wikidataQid",
        externalIds[CandidateContributor.KEY_WIKIDATA_AUTHOR],
      )
      put("externalIdsJsonPresent", !row.externalIdsJson.isNullOrBlank())
      put(
        "externalIdsJsonParseable",
        row.externalIdsJson.isNullOrBlank() || parseExternalIdsOrNull(row.externalIdsJson) != null,
      )
    }
    putJsonObject("biography") {
      put("present", !row.biography.isNullOrBlank())
      put("characterCount", row.biography?.length ?: 0)
      putNullableString("source", row.biographySource)
      putNullableString("language", row.biographyLanguage)
    }
    putNullableString("birthDate", row.birthDateText)
    putNullableString("deathDate", row.deathDateText)
    putNullableString("nationality", row.nationality)
    putJsonArray("occupations") {
      ContributorProfileRepository.parseOccupations(row.occupationsJson).forEach { add(it) }
    }
    putNullableString("occupationSource", row.occupationSource)
    putJsonObject("photo") {
      put("referencePresent", !row.photoReference.isNullOrBlank())
      putNullableString("reference", sanitizePhotoReference(row.photoReference))
      putNullableString("source", photoProvenance["source"])
      putNullableString("license", photoProvenance["license"])
      putNullableString("attribution", photoProvenance["attribution"])
      putNullableString("artist", photoProvenance["artist"])
      putNullableString("credit", photoProvenance["credit"])
      putNullableString("licenseUrl", photoProvenance["licenseurl"])
      putNullableString(
        "sanitizedPhotoSource",
        photoProvenance.entries
          .joinToString(";") { (key, value) -> "$key=$value" }
          .takeIf { it.isNotBlank() },
      )
      putNullableString("localRelativePath", relativeLocalPath(localPath))
      put("localFileExists", localFileExists)
      if (localFileValid == null) {
        put("localFileValid", JsonNull)
      } else {
        put("localFileValid", localFileValid)
      }
      putNullableLong("localStoredAtEpochMillis", row.photoLocalStoredAtEpochMillis)
    }
    putNullableLong("lastEnrichmentAtEpochMillis", row.lastEnrichmentAtEpochMillis)
    put("editorialDataCustomized", row.isEditorialDataCustomized)
    putJsonArray("workLinks") {
      links.forEach { link ->
        add(
          buildJsonObject {
            put("linkId", link.linkId)
            put("workId", link.workId)
            putNullableLong("editionId", link.editionId)
            put("workTitle", link.workTitle)
            put("role", link.role.name)
            put("displayOrder", link.displayOrder)
          },
        )
      }
    }
  }

  private data class TargetExport(
    val preview: AuthorDiagnosticTargetPreview,
    val json: JsonElement,
  )

  private data class MatchExport(
    val row: ContributorEntity,
    val links: List<ContributorWorkLinkRow>,
    val json: JsonElement,
  )

  companion object {
    val TARGET_NAMES = listOf("Machado de Assis", "J. K. Rowling")

    @OptIn(ExperimentalSerializationApi::class)
    private val PRETTY_JSON = Json {
      prettyPrint = true
      prettyPrintIndent = "  "
    }

    private val PHOTO_SOURCE_KEYS = listOf(
      "source",
      "license",
      "attribution",
      "artist",
      "credit",
      "licenseurl",
    )

    private fun parseExternalIds(raw: String?): Map<String, String> =
      parseExternalIdsOrNull(raw).orEmpty()
        .mapKeys { it.key.trim() }
        .mapValues { it.value.trim() }
        .filterValues { it.isNotBlank() }

    private fun parseExternalIdsOrNull(raw: String?): Map<String, String>? {
      if (raw.isNullOrBlank()) return emptyMap()
      return runCatching { Json.decodeFromString<Map<String, String>>(raw) }.getOrNull()
    }

    private fun sanitizedPhotoProvenance(raw: String?): Map<String, String> {
      val parsed = ContributorPhotoLicensePolicy.parsePhotoSource(raw)
      return PHOTO_SOURCE_KEYS.mapNotNull { key ->
        val value = parsed[key]?.let(::sanitizeProvenanceValue)?.takeIf { it.isNotBlank() }
        value?.let { key to it }
      }.toMap()
    }

    private fun sanitizeProvenanceValue(raw: String): String {
      val clean = raw.replace(Regex("[\\u0000-\\u001F\\u007F]"), " ").trim()
      return sanitizeUrlIfPresent(clean).take(500)
    }

    private fun sanitizePhotoReference(raw: String?): String? {
      val reference = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
      val sanitized = when {
        reference.startsWith("http://") || reference.startsWith("https://") ->
          sanitizeUrlIfPresent(reference)
        reference.startsWith("/") -> File(reference).name
        else -> reference.substringBefore('?').substringBefore('#')
      }
      return sanitized.replace(Regex("[\\u0000-\\u001F\\u007F]"), " ").trim().take(500)
        .takeIf { it.isNotBlank() }
    }

    /** Keeps scheme/host/path only; credentials, query and fragment never leave the device. */
    private fun sanitizeUrlIfPresent(raw: String): String {
      if (!raw.startsWith("http://") && !raw.startsWith("https://")) return raw
      return runCatching {
        val uri = URI(raw)
        URI(uri.scheme, null, uri.host, uri.port, uri.path, null, null).toString()
      }.getOrElse {
        raw.substringBefore('?').substringBefore('#')
          .replace(Regex("^(https?://)[^/@]+@"), "$1")
      }
    }

    private fun relativeLocalPath(rawPath: String?): String? {
      val path = rawPath?.trim()?.takeIf { it.isNotBlank() } ?: return null
      val segments = path.replace('\\', '/').split('/').filter { it.isNotBlank() }
      if (segments.isEmpty()) return null
      val managedIndex = segments.lastIndexOf("contributor_photos")
      return if (managedIndex >= 0) {
        segments.drop(managedIndex).joinToString("/")
      } else {
        segments.last()
      }
    }
  }
}

private fun JsonObjectBuilder.putNullableString(key: String, value: String?) {
  if (value == null) put(key, JsonNull) else put(key, value)
}

private fun JsonObjectBuilder.putNullableLong(key: String, value: Long?) {
  if (value == null) put(key, JsonNull) else put(key, value)
}
