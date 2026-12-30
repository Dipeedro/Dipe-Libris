package com.example.feature.author

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.data.local.db.ContributorEntity
import com.example.core.data.repository.ContributorEnrichmentRepository
import com.example.core.data.repository.ContributorProfileRepository
import com.example.core.model.ContributorWorkSummary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class AuthorDetailUiState(
  val isLoading: Boolean = true,
  val presentation: AuthorPresentation? = null,
  val works: List<ContributorWorkSummary> = emptyList(),
  val isRefreshing: Boolean = false,
) {
  val notFound: Boolean
    get() = !isLoading && presentation == null

  /** Manual refresh is only meaningful for a confirmed external identity. */
  val canRefresh: Boolean
    get() = presentation?.isConfirmed == true && !isRefreshing
}

/**
 * Author Detail state keyed exclusively by the local contributor id.
 *
 * Local data is observed immediately; enrichment runs once per entry in the
 * background (the repository enforces CONFIRMED_EXTERNAL, the 30-day
 * freshness window, per-contributor locking and failure preservation).
 * Recomposition never triggers a query.
 */
class AuthorDetailViewModel(
  private val contributorId: Long,
  profileRepository: ContributorProfileRepository?,
  private val enrichmentRepository: ContributorEnrichmentRepository?,
) : ViewModel() {

  private val isRefreshing = MutableStateFlow(false)
  private var refreshInFlight = false

  val uiState: StateFlow<AuthorDetailUiState> =
    if (profileRepository == null) {
      MutableStateFlow(AuthorDetailUiState(isLoading = false))
    } else {
      combine(
          profileRepository.observeContributor(contributorId),
          profileRepository.observeWorks(contributorId),
          isRefreshing,
        ) { contributor, works, refreshing ->
          AuthorDetailUiState(
            isLoading = false,
            presentation = contributor?.toAuthorPresentation(),
            works = works,
            isRefreshing = refreshing,
          )
        }
        .stateIn(
          scope = viewModelScope,
          started = SharingStarted.WhileSubscribed(5_000),
          initialValue = AuthorDetailUiState(),
        )
    }

  init {
    // First opening: background enrichment. The repository itself refuses
    // UNRESOLVED/CONFLICT and fresh rows, so this never queries by name and
    // never repeats inside the freshness window.
    launchEnrichment(forceRefresh = false)
  }

  fun refresh() {
    if (uiState.value.presentation?.identityState !=
      ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL
    ) {
      return
    }
    launchEnrichment(forceRefresh = true)
  }

  private fun launchEnrichment(forceRefresh: Boolean) {
    val repository = enrichmentRepository ?: return
    if (refreshInFlight) return
    refreshInFlight = true
    isRefreshing.value = true
    viewModelScope.launch {
      try {
        runCatching { repository.enrichIfNeeded(contributorId, forceRefresh) }
      } finally {
        refreshInFlight = false
        isRefreshing.value = false
      }
    }
  }
}
