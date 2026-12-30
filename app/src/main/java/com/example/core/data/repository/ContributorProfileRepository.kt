package com.example.core.data.repository

import com.example.core.data.local.db.ContributorDao
import com.example.core.data.local.db.ContributorEntity
import com.example.core.data.local.db.ContributorWorkLinkRow
import com.example.core.model.ContributorRole
import com.example.core.model.ContributorWorkSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

/**
 * Marco 4A foundation for the future Author Detail screen: reactive local
 * contributor data and the works already in the user's library, always keyed
 * by the stable local contributor id and never by name.
 */
class ContributorProfileRepository(
  private val contributorDao: ContributorDao,
) {
  fun observeContributor(contributorId: Long): Flow<ContributorEntity?> =
    contributorDao.observeContributorById(contributorId)

  fun observeWorks(contributorId: Long): Flow<List<ContributorWorkSummary>> =
    contributorDao.observeWorkLinksForContributor(contributorId).map { rows ->
      groupWorks(rows)
    }

  /**
   * Exact normalized-name candidates for the high-confidence author search
   * gate. Callers must require a single confirmed row; homonyms stay
   * ambiguous and are never resolved by this lookup.
   */
  suspend fun findByNormalizedName(normalizedName: String): List<ContributorEntity> =
    contributorDao.findAllByNormalizedName(normalizedName)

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
