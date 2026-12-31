package com.example.core.data.local.media

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Marco 5B.1: one independently provenanced author photograph.
 *
 * [reference] is the stable provider reference already used by earlier
 * Marcos (`openlibrary:<id>`, `wikimedia-commons:<file>`, or a manual local
 * reference). Every item carries its own source, license and attribution:
 * metadata from one photograph must never be borrowed by another.
 * [validationState] is descriptive only. A transient load failure is a UI
 * event, never a reason to delete or permanently disable a reference.
 */
@Serializable
data class ContributorPhotoReference(
  val reference: String,
  val source: String,
  val externalId: String? = null,
  val license: String? = null,
  val licenseUrl: String? = null,
  val artist: String? = null,
  val attribution: String? = null,
  val credit: String? = null,
  val preferenceOrder: Int = 0,
  val localPath: String? = null,
  val localStoredAtEpochMillis: Long? = null,
  val validationState: String = VALIDATION_UNVERIFIED,
) {
  /** Stable identity inside one contributor's collection. */
  val stableId: String
    get() = reference

  val downloadAllowed: Boolean
    get() =
      ContributorPhotoLicensePolicy.isDownloadAllowed(
        reference,
        ContributorPhotoReferences.encodeLegacySource(this),
      ) && ContributorPhotoReferences.isDisplayEligible(this)

  companion object {
    const val VALIDATION_UNVERIFIED = "UNVERIFIED"
    const val VALIDATION_METADATA_VERIFIED = "METADATA_VERIFIED"
  }
}

/**
 * Encoding, legacy conversion and display eligibility for the photograph
 * collection stored in `contributors.photoReferencesJson`.
 *
 * Compatibility contract: when the JSON collection is present it is the
 * source of truth. The pre-5B.1 columns (`photoReference`, `photoSource`,
 * `photoLocalPath`, `photoLocalStoredAtEpochMillis`) are preserved and kept
 * as a mirror of the first reference in preference order for older readers
 * and diagnostics. A legacy reference missing from the JSON (for example a
 * row inserted by an older code path) is merged back in rather than lost.
 */
object ContributorPhotoReferences {
  private val json = Json { ignoreUnknownKeys = true }

  fun parse(raw: String?): List<ContributorPhotoReference> {
    if (raw.isNullOrBlank()) return emptyList()
    val decoded =
      runCatching {
          json.decodeFromString<List<ContributorPhotoReference>>(raw)
        }
        .getOrNull() ?: return emptyList()
    return normalize(decoded)
  }

  fun encode(references: List<ContributorPhotoReference>): String? {
    val normalized = normalize(references)
    return if (normalized.isEmpty()) null else json.encodeToString(normalized)
  }

  fun normalize(
    references: List<ContributorPhotoReference>
  ): List<ContributorPhotoReference> {
    val byReference = linkedMapOf<String, ContributorPhotoReference>()
    references.forEach { item ->
      val reference = item.reference.trim()
      if (reference.isBlank()) return@forEach
      val clean =
        item.copy(
          reference = reference,
          source = item.source.trim().ifBlank { sourceOf(reference) },
          externalId = item.externalId?.trim()?.takeIf { it.isNotBlank() }
            ?: externalIdOf(reference),
          license = item.license?.trim()?.takeIf { it.isNotBlank() },
          licenseUrl = item.licenseUrl?.trim()?.takeIf { it.isNotBlank() },
          artist = item.artist?.trim()?.takeIf { it.isNotBlank() },
          attribution = item.attribution?.trim()?.takeIf { it.isNotBlank() },
          credit = item.credit?.trim()?.takeIf { it.isNotBlank() },
          localPath = item.localPath?.trim()?.takeIf { it.isNotBlank() },
        )
      val existing = byReference[reference]
      byReference[reference] =
        if (existing == null) clean else mergeMetadata(existing, clean)
    }
    return byReference.values
      .sortedWith(
        compareBy<ContributorPhotoReference> { it.preferenceOrder }
          .thenBy { it.reference }
      )
      .mapIndexed { index, item -> item.copy(preferenceOrder = index) }
  }

  /** Converts the pre-5B.1 single-photo columns without losing provenance. */
  fun fromLegacy(
    photoReference: String?,
    photoSource: String?,
    photoLocalPath: String?,
    photoLocalStoredAtEpochMillis: Long?,
  ): List<ContributorPhotoReference> {
    val reference = photoReference?.trim()?.takeIf { it.isNotBlank() }
    val provenance = ContributorPhotoLicensePolicy.parsePhotoSource(photoSource)
    val hasAnyComponent =
      reference != null ||
        !photoSource.isNullOrBlank() ||
        !photoLocalPath.isNullOrBlank() ||
        photoLocalStoredAtEpochMillis != null
    if (!hasAnyComponent) return emptyList()
    val effectiveReference = reference ?: LEGACY_UNRESOLVED_REFERENCE
    return listOf(
      ContributorPhotoReference(
        reference = effectiveReference,
        source = provenance["source"] ?: sourceOf(effectiveReference),
        externalId = externalIdOf(effectiveReference),
        license = provenance["license"],
        licenseUrl = provenance["licenseurl"],
        artist = provenance["artist"],
        attribution = provenance["attribution"],
        credit = provenance["credit"],
        preferenceOrder = 0,
        localPath = photoLocalPath?.trim()?.takeIf { it.isNotBlank() },
        localStoredAtEpochMillis = photoLocalStoredAtEpochMillis,
        validationState = ContributorPhotoReference.VALIDATION_UNVERIFIED,
      )
    )
  }

  /**
   * Effective collection for a row: JSON when present, legacy conversion
   * otherwise, with a missing legacy reference merged back in. A direct
   * legacy local-path update is reflected into its matching item.
   */
  fun effective(
    photoReferencesJson: String?,
    photoReference: String?,
    photoSource: String?,
    photoLocalPath: String?,
    photoLocalStoredAtEpochMillis: Long?,
  ): List<ContributorPhotoReference> {
    val collection = parse(photoReferencesJson)
    val legacy =
      fromLegacy(
        photoReference,
        photoSource,
        photoLocalPath,
        photoLocalStoredAtEpochMillis,
      )
    if (collection.isEmpty()) return legacy
    if (legacy.isEmpty()) return collection
    val legacyItem = legacy.single()
    val matching = collection.firstOrNull { it.reference == legacyItem.reference }
    return if (matching == null) {
      normalize(collection + legacyItem.copy(preferenceOrder = collection.size))
    } else {
      normalize(
        collection.map { item ->
          if (item.reference != legacyItem.reference) {
            item
          } else {
            // Marco 5B.1.1: the JSON item is the authority for rich
            // metadata. The legacy mirror is a lossy compatibility encoding
            // (older writers sanitized free text), so it may only fill
            // fields the JSON item genuinely lacks, for this exact
            // reference; it never overwrites or degrades license, artist,
            // attribution or credit, and a null legacy local path never
            // erases the JSON file state.
            item.copy(
              source = item.source.ifBlank { legacyItem.source },
              externalId = item.externalId ?: legacyItem.externalId,
              license = item.license ?: legacyItem.license,
              licenseUrl = item.licenseUrl ?: legacyItem.licenseUrl,
              artist = item.artist ?: legacyItem.artist,
              attribution = item.attribution ?: legacyItem.attribution,
              credit = item.credit ?: legacyItem.credit,
              localPath = item.localPath ?: legacyItem.localPath,
              localStoredAtEpochMillis =
                if (item.localPath != null) {
                  item.localStoredAtEpochMillis
                } else {
                  legacyItem.localStoredAtEpochMillis
                },
              validationState =
                if (
                  item.validationState ==
                    ContributorPhotoReference.VALIDATION_METADATA_VERIFIED
                ) {
                  item.validationState
                } else {
                  legacyItem.validationState
                },
              preferenceOrder = item.preferenceOrder,
            )
          }
        }
      )
    }
  }

  fun mergeMetadata(
    existing: ContributorPhotoReference,
    incoming: ContributorPhotoReference,
  ): ContributorPhotoReference =
    existing.copy(
      source = incoming.source.takeIf { it.isNotBlank() } ?: existing.source,
      externalId = incoming.externalId ?: existing.externalId,
      license = incoming.license ?: existing.license,
      licenseUrl = incoming.licenseUrl ?: existing.licenseUrl,
      artist = incoming.artist ?: existing.artist,
      attribution = incoming.attribution ?: existing.attribution,
      credit = incoming.credit ?: existing.credit,
      localPath = incoming.localPath ?: existing.localPath,
      localStoredAtEpochMillis =
        incoming.localStoredAtEpochMillis ?: existing.localStoredAtEpochMillis,
      validationState =
        if (
          incoming.validationState ==
            ContributorPhotoReference.VALIDATION_METADATA_VERIFIED
        ) {
          incoming.validationState
        } else {
          existing.validationState
        },
    )

  /**
   * Legacy `key=value;key=value` provenance for the mirror columns.
   *
   * Marco 5B.1.1: free-text values are percent-escaped instead of
   * sanitized, so attribution containing `;`, `=`, accents or significant
   * internal spaces round-trips literally through the mirror instead of
   * being degraded (older writers replaced `;` with `,`, which is exactly
   * the loss the JSON-authority rule in [effective] now guards against).
   * [ContributorPhotoLicensePolicy.parsePhotoSource] decodes the escapes;
   * unescaped legacy values keep parsing as before.
   */
  fun encodeLegacySource(item: ContributorPhotoReference): String =
    buildString {
      append(escapeLegacyValue(item.source.ifBlank { sourceOf(item.reference) }))
      item.license?.let { append(";license=").append(escapeLegacyValue(it)) }
      item.artist?.let { append(";artist=").append(escapeLegacyValue(it)) }
      item.attribution?.let { append(";attribution=").append(escapeLegacyValue(it)) }
      item.credit?.let { append(";credit=").append(escapeLegacyValue(it)) }
      item.licenseUrl?.let { append(";licenseUrl=").append(escapeLegacyValue(it)) }
    }

  private fun escapeLegacyValue(value: String): String =
    value
      .replace("%", "%25")
      .replace(";", "%3B")
      .replace("=", "%3D")
      .replace("\n", "%0A")
      .replace("\r", "%0D")

  fun sourceOf(reference: String): String =
    when {
      reference.startsWith("openlibrary:") -> "openlibrary"
      reference.startsWith("wikimedia-commons:") -> "wikimedia-commons"
      reference.startsWith("manual:") -> "manual"
      else -> "legacy"
    }

  fun externalIdOf(reference: String): String? =
    when {
      reference.startsWith("openlibrary:") ->
        reference.removePrefix("openlibrary:").takeIf { it.isNotBlank() }
      reference.startsWith("wikimedia-commons:") ->
        reference.removePrefix("wikimedia-commons:").takeIf { it.isNotBlank() }
      else -> null
    }

  /**
   * Whether this exact photograph may be shown with the metadata it carries.
   *
   * - Open Library keeps the established policy: online display with Open
   *   Library provenance, never presented as openly licensed or offline.
   * - Commons requires a known license. Public domain/CC0 need no credit;
   *   attribution-bearing licenses need attribution or artist on this item.
   *   Unknown, fair-use and undeclared licenses are not presumed usable.
   * - Manual/legacy references are displayable only from a local file,
   *   which is the user's own data rather than a remote claim.
   */
  fun isDisplayEligible(item: ContributorPhotoReference): Boolean {
    val reference = item.reference.trim()
    return when {
      reference.startsWith("openlibrary:") ->
        reference.removePrefix("openlibrary:").toLongOrNull()?.let { it > 0 } == true &&
          (!item.attribution.isNullOrBlank() || !item.artist.isNullOrBlank() ||
            item.source.equals("openlibrary", ignoreCase = true))
      reference.startsWith("wikimedia-commons:") -> {
        if (externalIdOf(reference).isNullOrBlank()) return false
        val license = item.license?.trim().orEmpty()
        if (!isKnownCommonsLicense(license)) return false
        // A generic legacy "Wikimedia Commons" attribution does not
        // identify the photographer and never satisfies CC BY & friends;
        // licenses that need no attribution are unaffected.
        !requiresAttribution(license) || hasSpecificAttribution(item)
      }
      else -> !item.localPath.isNullOrBlank()
    }
  }

  fun requiresAttribution(rawLicense: String?): Boolean {
    val license = normalizedLicense(rawLicense)
    if (license.isBlank()) return true
    if (
      license == "public domain" ||
        license.startsWith("public domain ") ||
        license == "pd" ||
        license.startsWith("pd-") ||
        license == "cc0" ||
        license.startsWith("cc0 ") ||
        license.startsWith("creative commons zero")
    ) {
      return false
    }
    return license.contains("cc by") ||
      license.contains("creative commons attribution") ||
      license.contains("gfdl") ||
      license.contains("gnu free documentation") ||
      license.contains("attribution")
  }

  private fun isKnownCommonsLicense(rawLicense: String?): Boolean {
    val license = normalizedLicense(rawLicense)
    if (license.isBlank()) return false
    if (
      license.contains("not-provided") ||
        license.contains("unknown") ||
        license.contains("fair use") ||
        license == "copyright" ||
        license.startsWith("copyright ")
    ) {
      return false
    }
    return ContributorPhotoLicensePolicy.isCompatibleLicense(license) ||
      license.contains("cc by") ||
      license.contains("creative commons attribution") ||
      license.contains("gfdl") ||
      license.contains("gnu free documentation")
  }

  private fun normalizedLicense(rawLicense: String?): String =
    rawLicense
      ?.trim()
      ?.lowercase()
      ?.replace('_', ' ')
      ?.replace(Regex("\\s+"), " ")
      .orEmpty()

  /**
   * Marco 5B.1.1: pre-5B.1 enrichment synthesized the attribution
   * "Wikimedia Commons" when neither artist nor attribution was known, and
   * the 9→10 migration preserved that text verbatim. The platform name is
   * provenance, not identification of the photographer, so on its own it
   * never satisfies an attribution-bearing license. The stored text itself
   * is preserved untouched; it is only treated as absent for eligibility.
   */
  fun isGenericLegacyAttribution(value: String?): Boolean {
    val normalized =
      value
        ?.trim()
        ?.lowercase()
        ?.replace('-', ' ')
        ?.replace('_', ' ')
        ?.replace(Regex("\\s+"), " ")
        ?.trim('.', ',', ';', ':', ' ')
        .orEmpty()
    return normalized in GENERIC_LEGACY_ATTRIBUTIONS
  }

  /** Attribution or artist specific to this photograph, if any. */
  fun hasSpecificAttribution(item: ContributorPhotoReference): Boolean =
    (!item.attribution.isNullOrBlank() &&
      !isGenericLegacyAttribution(item.attribution)) ||
      (!item.artist.isNullOrBlank() && !isGenericLegacyAttribution(item.artist))

  private val GENERIC_LEGACY_ATTRIBUTIONS =
    setOf(
      "wikimedia commons",
      "wikimedia commons contributors",
      "commons wikimedia org",
      "commons.wikimedia.org",
    )

  const val LEGACY_UNRESOLVED_REFERENCE = "legacy:unresolved-photo"
}
