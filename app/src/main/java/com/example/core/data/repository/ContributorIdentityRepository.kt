package com.example.core.data.repository

import androidx.room.RoomDatabase
import androidx.room.withTransaction
import com.example.core.bibliographic.network.AuthorIdentityCandidateSource
import com.example.core.bibliographic.network.ExternalAuthorCandidate
import com.example.core.bibliographic.network.ExternalCandidateSearchResult
import com.example.core.bibliographic.network.HttpContributorEnrichmentSource
import com.example.core.data.local.db.ContributorDao
import com.example.core.data.local.db.ContributorEntity
import com.example.core.model.BibliographicMath
import com.example.core.model.CandidateContributor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

enum class IdentityAssociationOutcome {
  ASSOCIATED,
  ALREADY_SAME_GROUP,
  UNASSOCIATED,
  CONFIRMED,
  CONFLICT_EXTERNAL_IDS,
  CONFLICT_CUSTOMIZED,
  CONFLICT_STATE,
  NOT_FOUND,
  INVALID,
}

data class IdentityAssociationResult(
  val outcome: IdentityAssociationOutcome,
  val canonicalId: Long? = null,
  /** Editorial fields whose customized values disagree, when relevant. */
  val conflictingFields: List<String> = emptyList(),
  /** Canonical row already owning a selected external identifier, if any. */
  val existingOwnerId: Long? = null,
  val existingOwnerName: String? = null,
  /** Every canonical group physically owning a conflicting identifier. */
  val existingOwnerIds: List<Long> = emptyList(),
) {
  val succeeded: Boolean
    get() =
      outcome == IdentityAssociationOutcome.ASSOCIATED ||
        outcome == IdentityAssociationOutcome.ALREADY_SAME_GROUP ||
        outcome == IdentityAssociationOutcome.UNASSOCIATED ||
        outcome == IdentityAssociationOutcome.CONFIRMED
}

/** A different local group offered for explicit same-person association. */
data class LocalAuthorCandidate(
  val canonical: ContributorEntity,
  val memberIds: List<Long>,
  val workTitles: List<String>,
)

/**
 * Marco 5A central canonical-identity layer.
 *
 * One canonical row owns the external identifiers and enrichment; alias rows
 * keep their stable local id, original name and every work/edition link, and
 * point at the canonical row. Association is only ever an explicit user act:
 * nothing here matches by name to write, copies identifiers between rows,
 * merges rows physically, deletes anything, or queries external sources as a
 * side effect of associating.
 */
class ContributorIdentityRepository(
  private val contributorDao: ContributorDao,
  private val database: RoomDatabase? = null,
  private val candidateSource: AuthorIdentityCandidateSource? = null,
) {
  /**
   * Serializes identity writes in-process even when a caller constructed the
   * repository without the Room database. In production this wraps the Room
   * transaction, so validation and writes cannot interleave with another
   * identity operation. External identifiers live in JSON, so no honest
   * unique database constraint can express source/id ownership without a
   * separate identifier table; this central transactional check is the
   * ownership guarantee for Marco 5A.1.
   */
  private val identityWriteMutex = Mutex()

  /** Canonical row for any local id, following aliases without cycles. */
  suspend fun canonicalOf(contributorId: Long): ContributorEntity? {
    var row = contributorDao.getContributorById(contributorId) ?: return null
    val visited = mutableSetOf(row.id)
    while (true) {
      val nextId = row.canonicalContributorId ?: return row
      if (nextId == row.id || nextId in visited) return null
      val next = contributorDao.getContributorById(nextId) ?: return null
      visited += next.id
      row = next
    }
  }

  suspend fun canonicalIdOf(contributorId: Long): Long? = canonicalOf(contributorId)?.id

  /** Canonical row plus every alias, for any member id. */
  suspend fun groupOf(contributorId: Long): List<ContributorEntity> {
    val canonical = canonicalOf(contributorId) ?: return emptyList()
    return contributorDao.getContributorGroup(canonical.id)
  }

  suspend fun aliasesOf(canonicalId: Long): List<ContributorEntity> =
    contributorDao.getContributorAliases(canonicalId)

  /**
   * Other local groups with the same normalized name (or the same name
   * tokens in another order), offered only as candidates for explicit
   * confirmation. Same name is never proof.
   */
  suspend fun localCandidatesFor(contributorId: Long): List<LocalAuthorCandidate> {
    val row = contributorDao.getContributorById(contributorId) ?: return emptyList()
    val ownCanonicalId = canonicalOf(contributorId)?.id ?: return emptyList()
    // Exact normalized name, plus the same token multiset in another
    // order ("Rowling, J. K." vs "J. K. Rowling"): offering a
    // candidate is not proof, association stays an explicit act, but
    // a split OLID/QID identity must have a reachable resolution.
    val longestToken =
      row.normalizedName.split(' ').filter { it.isNotBlank() }
        .maxByOrNull { it.length }
    val sameName =
      if (longestToken == null) {
        contributorDao.findAllByNormalizedName(row.normalizedName)
      } else {
        contributorDao.findByNormalizedNameContaining(longestToken).filter { candidate ->
          candidate.normalizedName == row.normalizedName ||
            candidate.normalizedName.split(' ').filter { it.isNotBlank() }.sorted() ==
              row.normalizedName.split(' ').filter { it.isNotBlank() }.sorted()
        }
      }
    val otherCanonicalIds =
      sameName.mapNotNull { canonicalOf(it.id)?.id }.distinct()
        .filter { it != ownCanonicalId }
    return otherCanonicalIds.mapNotNull { canonicalId ->
      val group = contributorDao.getContributorGroup(canonicalId)
      val canonical = group.firstOrNull { it.id == canonicalId } ?: return@mapNotNull null
      val memberIds = group.map { it.id }
      val titles =
        contributorDao.observeWorkLinksForContributors(memberIds).first()
          .map { it.workTitle }.distinct()
      LocalAuthorCandidate(canonical, memberIds, titles)
    }
  }

  /**
   * External candidates located by name for comparison only. Open Library
   * and Wikidata candidates are combined solely on an exact declared
   * cross-reference; otherwise they stay separate and the user decides.
   */
  suspend fun searchExternalCandidates(name: String): ExternalCandidateSearchResult {
    val source =
      candidateSource
        ?: return ExternalCandidateSearchResult(
          candidates = emptyList(),
          failedSources = setOf("openlibrary", "wikidata"),
        )
    val failedSources = mutableSetOf<String>()
    val openLibrary =
      runCatching { source.searchOpenLibraryAuthors(name) }
        .getOrElse {
          failedSources += "openlibrary"
          emptyList()
        }
    val wikidata =
      runCatching { source.searchWikidataAuthors(name) }
        .getOrElse {
          failedSources += "wikidata"
          emptyList()
        }
    val combined = combineCandidates(openLibrary, wikidata)
    val ownership = externalIdOwnership()
    val normalizedQuery = BibliographicMath.normalizeText(name)
    val candidates =
      combined
        .map { candidate ->
          val occurrences =
            listOfNotNull(
                candidate.openLibraryOlid?.let {
                  ownership.occurrences[CandidateContributor.KEY_OPENLIBRARY_AUTHOR to it]
                },
                candidate.wikidataQid?.let {
                  ownership.occurrences[CandidateContributor.KEY_WIKIDATA_AUTHOR to it]
                },
              )
              .flatten()
          val ownerGroups = occurrences.map { it.canonical }.distinctBy { it.id }
          when {
            occurrences.isEmpty() -> candidate
            occurrences.size > 1 || ownerGroups.size > 1 ->
              candidate.copy(
                existingOwnerId = null,
                existingOwnerName = null,
                existingOwnerConflict = true,
              )
            else ->
              candidate.copy(
                existingOwnerId = ownerGroups.single().id,
                existingOwnerName = ownerGroups.single().name,
              )
          }
        }
        .sortedWith(
          compareByDescending<ExternalAuthorCandidate> {
              BibliographicMath.normalizeText(it.name) == normalizedQuery
            }
            .thenByDescending { it.sources.size }
        )
    return ExternalCandidateSearchResult(candidates, failedSources)
  }

  /**
   * Explicitly declares two local groups are the same person. Groups
   * carrying complementary identifiers (OLID on one side, QID on the
   * other) unite under the source canonical, which then owns the
   * union; a different identifier for the same source, duplicate
   * ownership, or conflicting customized editorial data is blocked
   * without any write. Nothing here ever unites by name alone.
   */
  suspend fun associateLocal(
    sourceId: Long,
    targetId: Long,
  ): IdentityAssociationResult = inTransaction {
    val sourceCanonical = canonicalOf(sourceId)
      ?: return@inTransaction IdentityAssociationResult(IdentityAssociationOutcome.NOT_FOUND)
    val targetCanonical = canonicalOf(targetId)
      ?: return@inTransaction IdentityAssociationResult(IdentityAssociationOutcome.NOT_FOUND)
    if (sourceCanonical.id == targetCanonical.id) {
      return@inTransaction IdentityAssociationResult(
        IdentityAssociationOutcome.ALREADY_SAME_GROUP,
        canonicalId = sourceCanonical.id,
      )
    }
    // A CONFLICT state alone no longer dead-ends association: the
    // identifier checks below still block duplicate ownership,
    // unparseable ids and two identifier-owning groups. An explicit
    // user declaration that passes those checks is the resolution
    // path out of conflict.
    val sourceGroup = contributorDao.getContributorGroup(sourceCanonical.id)
    val targetGroup = contributorDao.getContributorGroup(targetCanonical.id)
    val sourceIds = groupExternalIds(sourceGroup, sourceCanonical.id)
    val targetIds = groupExternalIds(targetGroup, targetCanonical.id)
    if (sourceIds == null || targetIds == null) {
      return@inTransaction IdentityAssociationResult(
        IdentityAssociationOutcome.CONFLICT_EXTERNAL_IDS,
        canonicalId = sourceCanonical.id,
      )
    }
    // A pre-existing duplicate owner anywhere makes ownership ambiguous.
    // Associating must not silently legitimize the first row found.
    val ownership = externalIdOwnership()
    val duplicatedOwnerIds =
      (sourceIds + targetIds).flatMap { (source, id) ->
        val occurrences = ownership.occurrences[source to id].orEmpty()
        if (occurrences.size > 1) {
          occurrences.map { it.canonical.id }
        } else {
          emptyList()
        }
      }.distinct()
    if (duplicatedOwnerIds.isNotEmpty() || ownership.hasUnparseableIds && (sourceIds.isNotEmpty() || targetIds.isNotEmpty())) {
      return@inTransaction IdentityAssociationResult(
        IdentityAssociationOutcome.CONFLICT_EXTERNAL_IDS,
        canonicalId = sourceCanonical.id,
        existingOwnerIds = duplicatedOwnerIds,
      )
    }
    // Complementary identifiers (for example OLID on one side, QID
    // on the other) are exactly the split identity this explicit
    // declaration resolves: the user, not the name, says these are
    // one person. A different identifier for the same source is a
    // real conflict and is still refused without any write.
    val sameSourceConflict =
      sourceIds.any { (source, id) ->
        val other = targetIds[source]
        other != null && other != id
      }
    if (sameSourceConflict) {
      return@inTransaction IdentityAssociationResult(
        IdentityAssociationOutcome.CONFLICT_EXTERNAL_IDS,
        canonicalId = sourceCanonical.id,
        existingOwnerId = targetCanonical.id,
        existingOwnerName = targetCanonical.name,
      )
    }
    val finalCanonical =
      when {
        targetIds.isNotEmpty() && sourceIds.isEmpty() -> targetCanonical
        else -> sourceCanonical
      }
    val losingGroup = if (finalCanonical.id == sourceCanonical.id) targetGroup else sourceGroup
    val customizedConflicts =
      customizedConflicts(sourceGroup, targetGroup, finalCanonical, losingGroup)
    if (customizedConflicts.isNotEmpty()) {
      return@inTransaction IdentityAssociationResult(
        IdentityAssociationOutcome.CONFLICT_CUSTOMIZED,
        canonicalId = sourceCanonical.id,
        conflictingFields = customizedConflicts,
      )
    }
    // Redirect every losing row straight at the final canonical: no chains,
    // no cycles, links and local names untouched. Aliases move before the
    // losing canonical so persistence guards never see a chain, even
    // transiently inside the transaction.
    losingGroup
      .sortedWith(compareBy<ContributorEntity> { it.canonicalContributorId == null }.thenBy { it.id })
      .forEach { row ->
        contributorDao.updateCanonicalContributorId(row.id, finalCanonical.id)
      }
    // The final canonical owns the union of the valid identifiers;
    // the losing canonical's identifiers move with the explicit
    // declaration and its stored JSON is cleared, so no alias ever
    // carries identifiers. Malformed entries stored before
    // validation existed are cleaned from every row of both groups:
    // they are not an identity and must not survive as one.
    val mergedIds = sourceIds + targetIds
    (sourceGroup + targetGroup).distinctBy { it.id }.forEach { row ->
      val stored = parseContributorExternalIds(row.externalIdsJson)
      val desired =
        when {
          row.id == finalCanonical.id ->
            mergedIds.takeIf { it.isNotEmpty() }?.let { Json.encodeToString(it) }
          stored.isNullOrEmpty() -> row.externalIdsJson
          else -> null
        }
      if (desired != row.externalIdsJson) {
        contributorDao.updateContributorExternalIds(row.id, desired)
      }
    }
    val desiredState =
      if (mergedIds.isNotEmpty()) {
        ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL
      } else {
        ContributorEntity.IDENTITY_UNRESOLVED
      }
    if (finalCanonical.identityResolutionState != desiredState) {
      contributorDao.updateContributorIdentityState(finalCanonical.id, desiredState)
    }
    IdentityAssociationResult(
      IdentityAssociationOutcome.ASSOCIATED,
      canonicalId = finalCanonical.id,
    )
  }

  /**
   * Undoes one alias association. The row, its links and its local data stay;
   * external identifiers are never duplicated. An alias that somehow carries
   * identifiers duplicated on the canonical row blocks the operation.
   */
  suspend fun unassociate(aliasId: Long): IdentityAssociationResult = inTransaction {
    val row = contributorDao.getContributorById(aliasId)
      ?: return@inTransaction IdentityAssociationResult(IdentityAssociationOutcome.NOT_FOUND)
    val canonicalId = row.canonicalContributorId
      ?: return@inTransaction IdentityAssociationResult(
        IdentityAssociationOutcome.INVALID,
        canonicalId = row.id,
      )
    val canonical = canonicalOf(aliasId)
      ?: return@inTransaction IdentityAssociationResult(IdentityAssociationOutcome.INVALID)
    val aliasIdsRaw = parseContributorExternalIds(row.externalIdsJson)
    val canonicalIdsRaw = parseContributorExternalIds(canonical.externalIdsJson)
    if (aliasIdsRaw == null || canonicalIdsRaw == null) {
      return@inTransaction IdentityAssociationResult(
        IdentityAssociationOutcome.CONFLICT_EXTERNAL_IDS,
        canonicalId = canonical.id,
      )
    }
    // Only valid identifiers are an identity. A malformed entry
    // stored before validation existed is cleaned on unassociation
    // and never promotes the row to confirmed.
    val aliasIds = validContributorExternalIds(aliasIdsRaw)
    val ownership = externalIdOwnership()
    val duplicatedOwnerIds =
      aliasIds.flatMap { (source, id) ->
        ownership.occurrences[source to id].orEmpty()
          .filter { it.row.id != row.id }
          .map { it.canonical.id }
      }.distinct()
    if (
      duplicatedOwnerIds.isNotEmpty() ||
        (aliasIds.isNotEmpty() && ownership.hasUnparseableIds)
    ) {
      return@inTransaction IdentityAssociationResult(
        IdentityAssociationOutcome.CONFLICT_EXTERNAL_IDS,
        canonicalId = canonical.id,
        existingOwnerIds = duplicatedOwnerIds,
      )
    }
    contributorDao.updateCanonicalContributorId(row.id, null)
    if (aliasIdsRaw != aliasIds) {
      contributorDao.updateContributorExternalIds(
        row.id,
        aliasIds.takeIf { it.isNotEmpty() }?.let { Json.encodeToString(it) },
      )
    }
    if (
      aliasIds.isNotEmpty() &&
        row.identityResolutionState == ContributorEntity.IDENTITY_UNRESOLVED
    ) {
      contributorDao.updateContributorIdentityState(
        row.id,
        ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
      )
    } else if (
      aliasIds.isEmpty() &&
        row.identityResolutionState == ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL
    ) {
      contributorDao.updateContributorIdentityState(
        row.id,
        ContributorEntity.IDENTITY_UNRESOLVED,
      )
    }
    IdentityAssociationResult(
      IdentityAssociationOutcome.UNASSOCIATED,
      canonicalId = row.id,
    )
  }

  /**
   * Explicitly confirms an external identity on the canonical row. Existing
   * identifiers are preserved, a different identifier for the same source is
   * never substituted, and an identifier owned by another group returns that
   * owner so the UI can offer local association instead of copying the id.
   * Customized editorial data is not touched.
   */
  suspend fun confirmExternalIdentity(
    contributorId: Long,
    openLibraryOlid: String?,
    wikidataQid: String?,
  ): IdentityAssociationResult = inTransaction {
    val canonical = canonicalOf(contributorId)
      ?: return@inTransaction IdentityAssociationResult(IdentityAssociationOutcome.NOT_FOUND)
    // Explicit confirmation is also the exit from CONFLICT: the checks
    // below still refuse a different identifier for the same source,
    // duplicate ownership and identifiers owned by another group. Only
    // a compatible, unequivocal candidate clears the conflict state.
    val incoming = buildMap {
      openLibraryOlid?.trim()?.removePrefix("/authors/")
        ?.takeIf { HttpContributorEnrichmentSource.OLID_REGEX.matches(it) }
        ?.let { put(CandidateContributor.KEY_OPENLIBRARY_AUTHOR, it) }
      wikidataQid?.trim()
        ?.takeIf { HttpContributorEnrichmentSource.QID_REGEX.matches(it) }
        ?.let { put(CandidateContributor.KEY_WIKIDATA_AUTHOR, it) }
    }
    if (incoming.isEmpty()) {
      return@inTransaction IdentityAssociationResult(
        IdentityAssociationOutcome.INVALID,
        canonicalId = canonical.id,
      )
    }
    val group = contributorDao.getContributorGroup(canonical.id)
    // The whole group is inspected: an identifier physically stored on an
    // alias is never copied to the canonical row, never silently replaced
    // by a different identifier, and duplicate physical ownership inside
    // the group is an inconsistency, not permission to proceed.
    val ownership = externalIdOwnership()
    val existing = groupExternalIds(group, canonical.id)
      ?: return@inTransaction IdentityAssociationResult(
        IdentityAssociationOutcome.CONFLICT_EXTERNAL_IDS,
        canonicalId = canonical.id,
        existingOwnerIds =
          incoming.flatMap { (source, id) ->
            val occurrences = ownership.occurrences[source to id].orEmpty()
            if (occurrences.size > 1) {
              occurrences.map { it.canonical.id }
            } else {
              emptyList()
            }
          }.distinct(),
      )
    if (ownership.hasUnparseableIds) {
      return@inTransaction IdentityAssociationResult(
        IdentityAssociationOutcome.CONFLICT_EXTERNAL_IDS,
        canonicalId = canonical.id,
      )
    }
    for ((source, id) in incoming) {
      val stored = existing[source]
      if (stored != null && stored != id) {
        return@inTransaction IdentityAssociationResult(
          IdentityAssociationOutcome.CONFLICT_EXTERNAL_IDS,
          canonicalId = canonical.id,
        )
      }
    }
    // Every identifier already stored on this group is revalidated,
    // not only the incoming ones: confirming with a free QID must
    // not clear CONFLICT while a pre-existing OLID is still owned
    // by another group too. Duplicate ownership stays visible and
    // blocks the write entirely.
    for ((source, id) in existing + incoming) {
      val occurrences = ownership.occurrences[source to id].orEmpty()
      val ownerGroups = occurrences.map { it.canonical }.distinctBy { it.id }
      if (occurrences.size > 1 || ownerGroups.size > 1) {
        return@inTransaction IdentityAssociationResult(
          IdentityAssociationOutcome.CONFLICT_EXTERNAL_IDS,
          canonicalId = canonical.id,
          existingOwnerIds = ownerGroups.map { it.id },
        )
      }
      val owner = ownerGroups.singleOrNull()
      if (owner != null && owner.id != canonical.id) {
        return@inTransaction IdentityAssociationResult(
          IdentityAssociationOutcome.CONFLICT_EXTERNAL_IDS,
          canonicalId = canonical.id,
          existingOwnerId = owner.id,
          existingOwnerName = owner.name,
          existingOwnerIds = listOf(owner.id),
        )
      }
    }
    val merged = existing + incoming
    // Writing the valid-only merged map also cleans any malformed
    // entry stored before validation existed; malformed entries on
    // aliases are cleared, never laundered into a confirmation.
    val canonicalStored = parseContributorExternalIds(canonical.externalIdsJson)
    if (canonicalStored != merged) {
      contributorDao.updateContributorExternalIds(
        canonical.id,
        Json.encodeToString(merged),
      )
    }
    group.filter { it.id != canonical.id }.forEach { row ->
      val aliasIds = parseContributorExternalIds(row.externalIdsJson)
      if (aliasIds != null && aliasIds.isNotEmpty() && validContributorExternalIds(aliasIds).isEmpty()) {
        contributorDao.updateContributorExternalIds(row.id, null)
      }
    }
    if (
      canonical.identityResolutionState != ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL
    ) {
      contributorDao.updateContributorIdentityState(
        canonical.id,
        ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
      )
    }
    IdentityAssociationResult(
      IdentityAssociationOutcome.CONFIRMED,
      canonicalId = canonical.id,
    )
  }

  private suspend fun <T> inTransaction(block: suspend () -> T): T =
    identityWriteMutex.withLock {
      if (database != null) database.withTransaction { block() } else block()
    }

  /**
   * Valid canonical identifiers for a group, or null when ownership
   * is not unequivocal: unparseable JSON, different valid
   * identifiers for one source, the same valid identifier on
   * multiple physical rows, or a valid identifier physically stored
   * on an alias instead of the canonical row. Malformed entries
   * stored before validation existed are not identifiers: they are
   * ignored here and cleaned by the writing operations.
   */
  private fun groupExternalIds(
    group: List<ContributorEntity>,
    canonicalId: Long,
  ): Map<String, String>? {
    val canonicalIds = mutableMapOf<String, String>()
    val physicalOwners = mutableMapOf<Pair<String, String>, Long>()
    for (row in group) {
      val ids =
        validContributorExternalIds(
          parseContributorExternalIds(row.externalIdsJson) ?: return null
        )
      if (row.id != canonicalId && ids.isNotEmpty()) return null
      for ((source, id) in ids) {
        val previousOwner = physicalOwners.put(source to id, row.id)
        if (previousOwner != null && previousOwner != row.id) return null
        val previous = canonicalIds[source]
        if (previous != null && previous != id) return null
        canonicalIds[source] = id
      }
    }
    return canonicalIds
  }

  private fun customizedConflicts(
    first: List<ContributorEntity>,
    second: List<ContributorEntity>,
    finalCanonical: ContributorEntity,
    losingGroup: List<ContributorEntity>,
  ): List<String> {
    // One boolean flag is the only customization marker in the model, so a
    // non-blank editorial value on a customized row is treated as the
    // user's data. A filled field on a non-customized row is external data
    // and does not by itself create a customized conflict.
    val fields: List<Pair<String, (ContributorEntity) -> String?>> =
      listOf(
        "name" to { it.name },
        "biography" to { it.biography },
        "biographySource" to { it.biographySource },
        "biographyLanguage" to { it.biographyLanguage },
        "birthDateText" to { it.birthDateText },
        "deathDateText" to { it.deathDateText },
        "nationality" to { it.nationality },
        "occupationsJson" to { it.occupationsJson },
        "occupationSource" to { it.occupationSource },
        "grammaticalGender" to { it.grammaticalGender },
        "grammaticalGenderSource" to { it.grammaticalGenderSource },
        "photoReference" to { it.photoReference },
        "photoSource" to { it.photoSource },
        "photoLocalPath" to { it.photoLocalPath },
        "photoLocalStoredAtEpochMillis" to {
          it.photoLocalStoredAtEpochMillis?.toString()
        },
        "photoReferencesJson" to { it.photoReferencesJson },
      )
    fun clean(value: String?): String? = value?.trim()?.takeIf { it.isNotBlank() }
    return fields.mapNotNull { (field, value) ->
      val firstValues =
        first.filter { it.isEditorialDataCustomized }
          .mapNotNull { clean(value(it)) }.distinct()
      val secondValues =
        second.filter { it.isEditorialDataCustomized }
          .mapNotNull { clean(value(it)) }.distinct()
      val customizedDisagreement =
        firstValues.isNotEmpty() && secondValues.isNotEmpty() &&
          firstValues.toSet() != secondValues.toSet()
      // Customized data on the losing side would disappear from the
      // canonical presentation if it differs from the final canonical row,
      // even when the canonical value came from an external source. Name
      // variants are the exception: the local name stays on the alias and
      // in the work context, so a variant alone does not block.
      val losingCustomizedHidden =
        field != "name" &&
          losingGroup.any { row ->
            row.isEditorialDataCustomized &&
              clean(value(row)) != null &&
              clean(value(row)) != clean(value(finalCanonical))
          }
      field.takeIf { customizedDisagreement || losingCustomizedHidden }
    }
  }

  private data class ExternalIdOccurrence(
    val row: ContributorEntity,
    val canonical: ContributorEntity,
  )

  private data class ExternalIdOwnership(
    val occurrences: Map<Pair<String, String>, List<ExternalIdOccurrence>>,
    val hasUnparseableIds: Boolean,
  )

  /**
   * Every physical occurrence of every exact source/id pair. No first row
   * wins: callers must treat multiple occurrences as an explicit conflict,
   * distinguishing duplicate rows inside one group from duplicate groups.
   */
  private suspend fun externalIdOwnership(): ExternalIdOwnership {
    val occurrences =
      mutableMapOf<Pair<String, String>, MutableList<ExternalIdOccurrence>>()
    var hasUnparseableIds = false
    contributorDao.getContributorsWithExternalIds().forEach { row ->
      val ids = parseContributorExternalIds(row.externalIdsJson)
      if (ids == null) {
        hasUnparseableIds = true
        return@forEach
      }
      val canonical = canonicalOf(row.id) ?: row
      validContributorExternalIds(ids).forEach { (source, id) ->
        occurrences.getOrPut(source to id) { mutableListOf() } +=
          ExternalIdOccurrence(row, canonical)
      }
    }
    return ExternalIdOwnership(occurrences, hasUnparseableIds)
  }

  private fun combineCandidates(
    openLibrary: List<ExternalAuthorCandidate>,
    wikidata: List<ExternalAuthorCandidate>,
  ): List<ExternalAuthorCandidate> {
    val remainingWikidata = wikidata.toMutableList()
    val combined = mutableListOf<ExternalAuthorCandidate>()
    for (ol in openLibrary) {
      val match =
        remainingWikidata.firstOrNull { wd ->
          (ol.wikidataQid != null && ol.wikidataQid == wd.wikidataQid) ||
            (wd.openLibraryOlid != null && wd.openLibraryOlid == ol.openLibraryOlid)
        }
      if (match == null) {
        combined += ol
      } else {
        remainingWikidata.remove(match)
        combined +=
          ol.copy(
            wikidataQid = ol.wikidataQid ?: match.wikidataQid,
            birthDateText = ol.birthDateText ?: match.birthDateText,
            deathDateText = ol.deathDateText ?: match.deathDateText,
            evidence = ol.evidence ?: match.evidence,
            topWorkTitle = ol.topWorkTitle ?: match.topWorkTitle,
            occupations = match.occupations,
            grammaticalGender = match.grammaticalGender,
            sources = ol.sources + match.sources,
          )
      }
    }
    combined += remainingWikidata
    return combined
  }
}

/**
 * Marco 5A.2: a customized photograph package is protected when ANY of its
 * components is present, not only the reference. Reference, source and
 * provenance (including license, artist and attribution embedded in
 * [ContributorEntity.photoSource]), local path and storage timestamp form
 * one coherent bundle: enrichment must not overwrite, discard or delete
 * any part of it, and association treats differing bundles as a conflict.
 * The single customization flag is the model's only marker, so a present
 * component on a customized row is treated as the user's own data.
 */
internal fun ContributorEntity.hasProtectedCustomizedPhotoPackage(): Boolean =
  isEditorialDataCustomized &&
    (!photoReference.isNullOrBlank() ||
      !photoSource.isNullOrBlank() ||
      !photoLocalPath.isNullOrBlank() ||
      photoLocalStoredAtEpochMillis != null ||
      !photoReferencesJson.isNullOrBlank())

/**
 * Only well-formed OLID/QID values from the known sources are an
 * identity. Anything else stored in the JSON — malformed values,
 * unknown sources — is dropped here and cleaned by writing
 * operations instead of being laundered into a confirmation.
 */
internal fun validContributorExternalIds(
  ids: Map<String, String>
): Map<String, String> =
  buildMap {
    ids.forEach { (source, rawId) ->
      val cleanId = rawId.trim().removePrefix("/authors/")
      val valid =
        when (source.trim()) {
          CandidateContributor.KEY_OPENLIBRARY_AUTHOR ->
            HttpContributorEnrichmentSource.OLID_REGEX.matches(cleanId)
          CandidateContributor.KEY_WIKIDATA_AUTHOR ->
            HttpContributorEnrichmentSource.QID_REGEX.matches(cleanId)
          else -> false
        }
      if (valid) put(source.trim(), cleanId)
    }
  }

/** Null when the stored JSON is present but unparseable. */
internal fun parseContributorExternalIds(raw: String?): Map<String, String>? {
  val clean = raw?.trim().orEmpty()
  if (clean.isEmpty()) return emptyMap()
  return runCatching { Json.decodeFromString<Map<String, String>>(clean) }.getOrNull()
}

/**
 * Canonical row for enrichment/profile reads, following aliases defensively.
 * Returns the row itself when it is already canonical.
 */
internal suspend fun ContributorDao.resolveCanonicalRow(
  contributorId: Long
): ContributorEntity? {
  var row = getContributorById(contributorId) ?: return null
  val visited = mutableSetOf(row.id)
  while (true) {
    val nextId = row.canonicalContributorId ?: return row
    if (nextId == row.id || nextId in visited) return null
    val next = getContributorById(nextId) ?: return null
    visited += next.id
    row = next
  }
}
