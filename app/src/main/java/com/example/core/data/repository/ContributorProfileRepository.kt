package com.example.core.data.repository

import com.example.core.data.local.db.ContributorDao
import com.example.core.data.local.db.ContributorEntity
import com.example.core.data.local.db.ContributorWorkLinkRow
import com.example.core.model.ContributorRole
import com.example.core.model.ContributorWorkSummary
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

/** Marco 5A: opened row, its canonical row and the whole alias group. */
data class ContributorProfile(
  val opened: ContributorEntity,
  val canonical: ContributorEntity,
  val group: List<ContributorEntity>,
) {
  val isAlias: Boolean
    get() = opened.id != canonical.id
}

/**
 * Marco 4A foundation for the Author Detail screen, extended in Marco 5A:
 * reactive local contributor data and the works already in the user's
 * library, always keyed by the stable local contributor id and never by
 * name. Opening any alias resolves and observes the canonical group, so
 * identity, enrichment and works are the group's, while links stay intact.
 */
class ContributorProfileRepository(
  private val contributorDao: ContributorDao,
) {
  @OptIn(ExperimentalCoroutinesApi::class)
  fun observeProfile(contributorId: Long): Flow<ContributorProfile?> =
    contributorDao.observeContributorById(contributorId).flatMapLatest { opened ->
      if (opened == null) {
        flowOf(null)
      } else {
        val canonicalId = opened.canonicalContributorId ?: opened.id
        contributorDao.observeContributorGroup(canonicalId).map { group ->
          val canonical = group.firstOrNull { it.id == canonicalId }
          if (canonical == null) {
            // Canonical row vanished (FK SET NULL normally prevents this):
            // fall back to the opened row alone instead of a broken profile.
            ContributorProfile(opened, opened, listOf(opened))
          } else {
            ContributorProfile(opened, canonical, group)
          }
        }
      }
    }

  /** Canonical row for any member id. */
  fun observeContributor(contributorId: Long): Flow<ContributorEntity?> =
    observeProfile(contributorId).map { it?.canonical }

  @OptIn(ExperimentalCoroutinesApi::class)
  fun observeWorks(contributorId: Long): Flow<List<ContributorWorkSummary>> =
    observeProfile(contributorId)
      .map { profile -> profile?.group?.map { it.id }?.sorted().orEmpty() }
      .distinctUntilChanged()
      .flatMapLatest { memberIds ->
        if (memberIds.isEmpty()) {
          flowOf(emptyList())
        } else {
          contributorDao.observeWorkLinksForContributors(memberIds).map { rows ->
            groupWorks(rows)
          }
        }
      }

  /**
   * Exact normalized-name candidates for the high-confidence author search
   * gate. Callers must require a single confirmed row; homonyms stay
   * ambiguous and are never resolved by this lookup.
   */
  suspend fun findByNormalizedName(normalizedName: String): List<ContributorEntity> =
    contributorDao.findAllByNormalizedName(normalizedName)

  /** Canonical row for any member id (Marco 5A). */
  suspend fun canonicalOf(contributorId: Long): ContributorEntity? =
    contributorDao.resolveCanonicalRow(contributorId)

  companion object {
    /** Occupation labels persisted as a JSON array in schema 8. */
    fun parseOccupations(occupationsJson: String?): List<String> {
      if (occupationsJson.isNullOrBlank()) return emptyList()
      return runCatching { Json.decodeFromString<List<String>>(occupationsJson) }
        .getOrDefault(emptyList())
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .distinct()
    }

    fun encodeOccupations(occupations: List<String>): String? {
      val clean =
        occupations.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(MAX_OCCUPATIONS)
      return if (clean.isEmpty()) null else Json.encodeToString(clean)
    }

    const val MAX_OCCUPATIONS = 6

    private fun groupWorks(rows: List<ContributorWorkLinkRow>): List<ContributorWorkSummary> {
      val grouped = rows.groupBy { it.workId }
      return grouped.values
        .map { workRows ->
          val first = workRows.first()
          val roles =
            workRows.map { it.role }.distinct().sortedBy { roleRank(it) }
          val editionIds = workRows.mapNotNull { it.editionId }.distinct()
          val representative =
            workRows.firstOrNull { it.editionId != null && it.editionIsPrimary == true }
              ?: workRows.firstOrNull { it.editionId != null }
          ContributorWorkSummary(
            workId = first.workId,
            title = first.workTitle,
            author = first.workAuthor,
            subtitle = first.workSubtitle,
            roles = roles,
            editionIds = editionIds,
            representativeEditionId =
              representative?.editionId ?: first.primaryEditionId,
            coverUri =
              representative?.editionCoverUri ?: first.primaryEditionCoverUri,
            publicationYear =
              representative?.editionPublicationYear
                ?: first.primaryEditionPublicationYear,
          )
        }
        .sortedWith(
          compareBy<ContributorWorkSummary> { summary ->
              summary.roles.minOfOrNull { roleRank(it) } ?: Int.MAX_VALUE
            }
            .thenBy { it.title.lowercase() }
            .thenBy { it.workId }
        )
    }

    private fun roleRank(role: ContributorRole): Int =
      when (role) {
        ContributorRole.AUTHOR -> 0
        ContributorRole.CO_AUTHOR -> 1
        ContributorRole.EDITOR_ORGANIZER -> 2
        ContributorRole.TRANSLATOR -> 3
        ContributorRole.ILLUSTRATOR -> 4
        ContributorRole.PREFACE_BY -> 5
        ContributorRole.OTHER -> 6
      }
  }
}
