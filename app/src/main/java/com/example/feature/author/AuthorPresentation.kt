package com.example.feature.author

import androidx.compose.runtime.Immutable
import com.example.core.data.local.db.ContributorEntity
import com.example.core.data.local.media.ContributorPhotoReference
import com.example.core.data.local.media.ContributorPhotoReferences
import com.example.core.data.repository.ContributorEnrichmentRepository
import com.example.core.data.repository.ContributorProfileRepository
import com.example.core.data.repository.parseContributorExternalIds
import com.example.core.data.repository.validContributorExternalIds
import com.example.core.model.ContributorGrammaticalGender
import com.example.core.model.ContributorRole
import com.example.core.model.WorkContributor
import java.io.File

/**
 * Presentation-safe view of a contributor (Marco 4B).
 *
 * Identity rules are enforced here, in the presentation layer only; nothing
 * is deleted or rewritten:
 * - CONFIRMED_EXTERNAL may show enriched biography, dates, nationality,
 *   occupation and photograph with provenance.
 * - UNRESOLVED shows local identity and works. External enrichment is not
 *   presented as confirmed; only explicitly customized editorial data may
 *   appear, because that is the user's own data.
 * - CONFLICT shows local identity and works only. Biography, occupation and
 *   photograph (including a locally downloaded file) are suppressed until
 *   the identity is resolved.
 */
/**
 * One displayable photograph attempt. Local and remote models of the same
 * reference are separate attempts sharing the same credit, so a corrupt
 * local file can fall back to its remote reference before the next photo.
 */
@Immutable
data class AuthorPhotoOption(
  val stableId: String,
  val model: Any,
  val attribution: String? = null,
  val artist: String? = null,
  val credit: String? = null,
  val license: String? = null,
  val licenseUrl: String? = null,
  val sourceLabel: String? = null,
) {
  /** Credit for exactly this photograph, never borrowed from another. */
  val creditText: String
    get() =
      listOfNotNull(
          attribution,
          artist?.takeIf { it != attribution },
          credit?.takeIf { it != attribution && it != artist },
          license?.takeIf { !it.contains("not-provided", ignoreCase = true) },
          authorSourceLabel(sourceLabel),
        )
        .distinct()
        .joinToString(" · ")
}

@Immutable
data class AuthorPresentation(
  val contributorId: Long,
  /** Local row the user opened from; may be an alias of [contributorId]. */
  val originContributorId: Long? = null,
  val name: String,
  /**
   * Marco 5A.2: distinct local name forms stored on explicitly associated
   * alias rows, shown discreetly under the canonical title. Never external
   * alternate names, never the canonical name repeated.
   */
  val localNameVariants: List<String> = emptyList(),
  val identityState: String,
  /** True only when valid OLID and QID are both already stored. */
  val hasCompleteExternalIdentity: Boolean = false,
  val biography: String? = null,
  val biographySource: String? = null,
  /**
   * Declared language of [biography] exactly as persisted (Marco 5B.2), or
   * null when the source did not declare one — never invented here. The
   * screen decides how (and whether) to display it.
   */
  val biographyLanguage: String? = null,
  val birthDateText: String? = null,
  val deathDateText: String? = null,
  val nationality: String? = null,
  val occupations: List<String> = emptyList(),
  /** Role in the work this presentation was opened from, when known. */
  val role: ContributorRole? = null,
  val occupationSource: String? = null,
  val grammaticalGender: ContributorGrammaticalGender? = null,
  /** App-private licensed photo file, preferred offline. */
  val photoLocalPath: String? = null,
  /** Derivable remote display URL; never persisted, online only. */
  val photoRemoteUrl: String? = null,
  val photoAttribution: String? = null,
  val photoLicense: String? = null,
  val photoSourceLabel: String? = null,
  /** Eligible photographs in deterministic preference order (Marco 5B.1). */
  val photos: List<AuthorPhotoOption> = emptyList(),
) {
  val isConfirmed: Boolean
    get() = identityState == ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL

  val isConflict: Boolean
    get() = identityState == ContributorEntity.IDENTITY_CONFLICT

  val isUnresolved: Boolean
    get() = identityState == ContributorEntity.IDENTITY_UNRESOLVED

  /** Any real persisted biography releases the Book Detail author click. */
  val hasBiography: Boolean
    get() = !biography.isNullOrBlank()

  /**
   * One short occupation line, never a paragraph. The profession matching
   * the person's role in this work comes first; see
   * [OccupationGenderFormatter.orderedForRole].
   */
  val occupationLine: String?
    get() =
      OccupationGenderFormatter.orderedForRole(occupations, role, grammaticalGender)
        .take(2)
        .joinToString(" · ")
        .takeIf { it.isNotBlank() }

  /**
   * Marco 5B.2: dates are shown exactly as persisted, only trimmed. Partial
   * ISO dates (YYYY, YYYY-MM, YYYY-MM-DD) stay in that legible partial form —
   * no missing month/day is invented and no locale format is assumed here,
   * since this presentation carries no locale. Legacy free-text dates from
   * older sources (for example "21 June 1839") pass through intact.
   */
  val datesLine: String?
    get() {
      val birth = birthDateText?.trim()?.takeIf { it.isNotBlank() }
      val death = deathDateText?.trim()?.takeIf { it.isNotBlank() }
      return when {
        birth != null && death != null -> "$birth – $death"
        birth != null -> birth
        death != null -> "– $death"
        else -> null
      }
    }

  /** First eligible photograph attempt, if any. */
  val photoModel: Any?
    get() = photos.firstOrNull()?.model
}

fun ContributorEntity.toAuthorPresentation(): AuthorPresentation {
  // A row marked confirmed whose stored identifiers are all
  // malformed (written before validation existed) is not confirmed:
  // present it as unresolved so identification is offered and the
  // explicit confirmation/association cleans the malformed entry
  // instead of laundering it.
  val validExternalIds =
    parseContributorExternalIds(externalIdsJson)
      ?.let { validContributorExternalIds(it) }
      .orEmpty()
  val hasValidExternalIds = validExternalIds.isNotEmpty()
  val effectiveIdentityState =
    if (
      identityResolutionState == ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL &&
        !hasValidExternalIds
    ) {
      ContributorEntity.IDENTITY_UNRESOLVED
    } else {
      identityResolutionState
    }
  val confirmed = effectiveIdentityState == ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL
  val conflict = effectiveIdentityState == ContributorEntity.IDENTITY_CONFLICT
  val showEditorial = confirmed || (!conflict && isEditorialDataCustomized)
  val photos =
    if (showEditorial) {
      ContributorPhotoReferences.effective(
          photoReferencesJson = photoReferencesJson,
          photoReference = photoReference,
          photoSource = photoSource,
          photoLocalPath = photoLocalPath,
          photoLocalStoredAtEpochMillis = photoLocalStoredAtEpochMillis,
        )
        .toAuthorPhotoOptions()
    } else {
      emptyList()
    }
  val primaryPhoto = photos.firstOrNull()
  return AuthorPresentation(
    contributorId = id,
    name = name,
    identityState = effectiveIdentityState,
    hasCompleteExternalIdentity =
      validExternalIds.containsKey(
        com.example.core.model.CandidateContributor.KEY_OPENLIBRARY_AUTHOR
      ) &&
        validExternalIds.containsKey(
          com.example.core.model.CandidateContributor.KEY_WIKIDATA_AUTHOR
        ),
    biography = biography?.takeIf { showEditorial && it.isNotBlank() },
    biographySource = biographySource?.takeIf { showEditorial && it.isNotBlank() },
    biographyLanguage = biographyLanguage?.takeIf { showEditorial && it.isNotBlank() },
    birthDateText = birthDateText?.takeIf { showEditorial && it.isNotBlank() },
    deathDateText = deathDateText?.takeIf { showEditorial && it.isNotBlank() },
    nationality = nationality?.takeIf { showEditorial && it.isNotBlank() },
    occupations =
      if (showEditorial) ContributorProfileRepository.parseOccupations(occupationsJson)
      else emptyList(),
    occupationSource = occupationSource?.takeIf { showEditorial && it.isNotBlank() },
    grammaticalGender =
      if (showEditorial) {
        ContributorGrammaticalGender.fromPersisted(grammaticalGender)
      } else {
        null
      },
    photoLocalPath =
      (primaryPhoto?.model as? File)?.absolutePath
        ?.takeIf { showEditorial && it.isNotBlank() },
    photoRemoteUrl =
      (primaryPhoto?.model as? String)?.takeIf { showEditorial && it.isNotBlank() },
    photoAttribution = primaryPhoto?.attribution ?: primaryPhoto?.artist,
    photoLicense = primaryPhoto?.license,
    photoSourceLabel = primaryPhoto?.sourceLabel,
    photos = photos,
  )
}

/**
 * Eligible display attempts in stored preference order. Ineligible
 * references (for example a CC BY photograph without attribution) are
 * retained in persistence but never offered to Coil or credited.
 */
fun List<ContributorPhotoReference>.toAuthorPhotoOptions(): List<AuthorPhotoOption> =
  filter { ContributorPhotoReferences.isDisplayEligible(it) }
    .flatMap { item ->
      val models =
        buildList<Any> {
          item.localPath
            ?.takeIf { it.isNotBlank() && File(it).isFile }
            ?.let { add(File(it)) }
          ContributorEnrichmentRepository.photoDisplayUrl(item.reference)
            ?.let { add(it) }
        }
      models.map { model ->
        AuthorPhotoOption(
          stableId = item.stableId,
          model = model,
          attribution = item.attribution,
          artist = item.artist,
          credit = item.credit,
          license = item.license,
          licenseUrl = item.licenseUrl,
          sourceLabel = item.source,
        )
      }
    }

/** Compact presentation for the Book Detail block and the search result. */
fun WorkContributor.toAuthorPresentation(): AuthorPresentation {
  // Marco 5A.1: identity/editorial data come from the canonical row via
  // the DAO, while the displayed name and navigation origin stay the local
  // row credited on this work.
  val confirmed =
    identityResolutionState == ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL
  val conflict = identityResolutionState == ContributorEntity.IDENTITY_CONFLICT
  val showEditorial = confirmed || (!conflict && isEditorialDataCustomized)
  val photos =
    if (showEditorial) {
      ContributorPhotoReferences.effective(
          photoReferencesJson = photoReferencesJson,
          photoReference = photoReference,
          photoSource = photoSource,
          photoLocalPath = photoLocalPath,
          photoLocalStoredAtEpochMillis = null,
        )
        .toAuthorPhotoOptions()
    } else {
      emptyList()
    }
  val primaryPhoto = photos.firstOrNull()
  return AuthorPresentation(
    contributorId = canonicalContributorId ?: contributorId,
    originContributorId = contributorId,
    name = name,
    identityState = identityResolutionState ?: ContributorEntity.IDENTITY_UNRESOLVED,
    biography = biography?.takeIf { showEditorial && it.isNotBlank() },
    occupations = if (showEditorial) occupations else emptyList(),
    role = role,
    grammaticalGender = if (showEditorial) grammaticalGender else null,
    photoLocalPath = (primaryPhoto?.model as? File)?.absolutePath,
    photoRemoteUrl = primaryPhoto?.model as? String,
    photoAttribution = primaryPhoto?.attribution ?: primaryPhoto?.artist,
    photoLicense = primaryPhoto?.license,
    photoSourceLabel = primaryPhoto?.sourceLabel,
    photos = photos,
  )
}

/**
 * Primary authors for the compact Book Detail block: work-level author,
 * co-author and organizer links, deduplicated by local contributor id,
 * preserving display order. Edition-level roles (translator, illustrator)
 * stay in the contributor pills; people are never merged by name.
 */
fun primaryAuthorContributors(
  contributors: List<WorkContributor>
): List<WorkContributor> =
  contributors
    .filter {
      it.contributorId > 0 &&
        it.editionId == null &&
        it.role in
          setOf(
            ContributorRole.AUTHOR,
            ContributorRole.CO_AUTHOR,
            ContributorRole.EDITOR_ORGANIZER,
          )
    }
    .sortedWith(compareBy<WorkContributor> { it.displayOrder }.thenBy { it.contributorId })
    .distinctBy { it.canonicalContributorId ?: it.contributorId }

/**
 * Book Detail contributor hierarchy: only authors and co-authors carry the
 * full photographic block. Every other contributor (translator,
 * illustrator, editor/organizer, preface, other) is secondary and renders
 * smaller with a role icon instead of a photograph. One entry per person:
 * the strongest role wins across work/edition links and aliases, so an
 * author who also translated never appears twice. Secondary contributors
 * are ordered by role, then by their stored display order.
 */
data class BookContributorHierarchy(
  val fullAuthors: List<WorkContributor>,
  val secondary: List<WorkContributor>,
) {
  val isEmpty: Boolean
    get() = fullAuthors.isEmpty() && secondary.isEmpty()
}

fun bookContributorHierarchy(
  contributors: List<WorkContributor>
): BookContributorHierarchy {
  fun roleRank(role: ContributorRole): Int =
    when (role) {
      ContributorRole.AUTHOR -> 0
      ContributorRole.CO_AUTHOR -> 1
      ContributorRole.TRANSLATOR -> 2
      ContributorRole.ILLUSTRATOR -> 3
      ContributorRole.EDITOR_ORGANIZER -> 4
      ContributorRole.PREFACE_BY -> 5
      ContributorRole.OTHER -> 6
    }
  val bestByPerson =
    contributors
      .filter { it.contributorId > 0 }
      .groupBy { it.canonicalContributorId ?: it.contributorId }
      .values
      .map { links ->
        links.sortedWith(
            compareBy<WorkContributor> { roleRank(it.role) }
              .thenBy { if (it.editionId == null) 0 else 1 }
              .thenBy { it.displayOrder }
              .thenBy { it.contributorId }
          )
          .first()
      }
  val ordering =
    compareBy<WorkContributor> { roleRank(it.role) }
      .thenBy { it.displayOrder }
      .thenBy { it.contributorId }
  return BookContributorHierarchy(
    fullAuthors =
      bestByPerson
        .filter {
          it.role == ContributorRole.AUTHOR || it.role == ContributorRole.CO_AUTHOR
        }
        .sortedWith(ordering),
    secondary =
      bestByPerson
        .filter {
          it.role != ContributorRole.AUTHOR && it.role != ContributorRole.CO_AUTHOR
        }
        .sortedWith(ordering),
  )
}

/**
 * The Hero author name may only become a link when exactly one primary
 * contributor exists and its name is exactly the displayed work author.
 * A real biography opens the profile; an unresolved author opens automatic
 * identification instead of being a dead click. Anything else keeps the
 * Hero as plain text; the string is never split or matched by similarity.
 */
fun unambiguousHeroAuthor(
  workAuthor: String,
  contributors: List<WorkContributor>,
  allowUnresolved: Boolean = false,
): WorkContributor? {
  val primary = primaryAuthorContributors(contributors)
  val single = primary.singleOrNull() ?: return null
  return single.takeIf {
    val presentation = it.toAuthorPresentation()
    it.name.trim() == workAuthor.trim() &&
      (presentation.hasBiography || (allowUnresolved && presentation.isUnresolved))
  }
}

/** Editorial monogram initials: first and last name initials. */
fun authorMonogram(name: String): String {
  val parts = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
  if (parts.isEmpty()) return "?"
  val first = parts.first().firstOrNull()?.uppercaseChar() ?: '?'
  val last =
    if (parts.size > 1) parts.last().firstOrNull()?.uppercaseChar() else null
  return if (last != null && last != first) "$first$last" else "$first"
}

/** Human source label for persisted provenance keys. */
fun authorSourceLabel(source: String?): String? =
  when (source?.trim()?.lowercase()) {
    "openlibrary", "open library" -> "Open Library"
    "wikidata" -> "Wikidata"
    "wikimedia-commons", "wikimedia commons" -> "Wikimedia Commons"
    else -> source?.takeIf { it.isNotBlank() }
  }

/**
 * Distinct local variants for the Author Detail secondary line. Only names
 * stored on explicitly associated local rows qualify; deduplication ignores
 * case and redundant whitespace while preserving the first stored spelling.
 * The canonical name itself is never repeated as a variant.
 */
fun localNameVariants(
  canonicalName: String,
  groupNames: List<String>,
): List<String> {
  fun key(name: String): String =
    name.trim().replace(Regex("\\s+"), " ").lowercase()
  val seen = mutableSetOf(key(canonicalName))
  return groupNames.mapNotNull { raw ->
    val display = raw.trim().replace(Regex("\\s+"), " ")
    if (display.isBlank() || !seen.add(key(display))) null else display
  }
}
