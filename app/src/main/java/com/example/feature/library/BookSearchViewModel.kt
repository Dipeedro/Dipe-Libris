package com.example.feature.library

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.bibliographic.cover.CoverIntelligenceEngine
import com.example.core.bibliographic.domain.HybridSearchOrchestrator
import com.example.core.bibliographic.domain.SearchActivityCoordinator
import com.example.core.data.local.preferences.PreferencesRepository
import com.example.core.data.repository.ContributorProfileRepository
import com.example.core.data.repository.LibraryRepository
import com.example.core.bibliographic.domain.QueryIntentParser
import com.example.core.model.BibliographicMath
import com.example.feature.author.AuthorPresentation
import com.example.core.di.BibliographicDraftStore
import com.example.core.di.BookReviewMode
import com.example.core.di.ReviewDraftPayload
import com.example.core.model.CatalogBook
import com.example.core.model.DuplicateAssessment
import com.example.core.model.Genre
import com.example.core.model.HybridSearchResponse
import com.example.core.model.SearchEditionCandidate
import com.example.core.model.SearchWorkGroup
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class PendingDuplicatePrompt(
  val candidate: SearchEditionCandidate,
  val assessment: DuplicateAssessment,
)

@Immutable
data class BookSearchUiState(
  val query: String = "",
  val isSearching: Boolean = false,
  val hasSearched: Boolean = false,
  val response: HybridSearchResponse? = null,
  val expandedGroupIds: Set<String> = emptySet(),
  val loadingMoreEditionsForGroups: Set<String> = emptySet(),
  val genresBySlug: Map<String, Genre> = emptyMap(),
  val duplicatePrompt: PendingDuplicatePrompt? = null,
  val localLiveMatches: List<CatalogBook> = emptyList(),
  val isLoadingMoreResults: Boolean = false,
  val isSecondaryLanguagesExpanded: Boolean = false,
  val isDerivativeWorksExpanded: Boolean = false,
  val expandedSecondaryEditionGroupIds: Set<String> = emptySet(),
  val exhaustedEditionGroupIds: Set<String> = emptySet(),
  val editionWindowLimits: Map<String, Int> = emptyMap(),
  val hasPartialFailureWarning: Boolean = false,
  val hasSearchError: Boolean = false,
  val selectedEditionId: String? = null,
  val refiningGroupIds: Set<String> = emptySet(),
  /** High-confidence promoted author result, shown before the books. */
  val promotedAuthor: AuthorPresentation? = null,
)

class BookSearchViewModel(
  initialQuery: String?,
  private val orchestrator: HybridSearchOrchestrator,
  private val libraryRepository: LibraryRepository,
  private val preferencesRepository: PreferencesRepository,
  private val draftStore: BibliographicDraftStore,
  private val searchActivityCoordinator: SearchActivityCoordinator? = null,
  private val coverIntelligenceEngine: CoverIntelligenceEngine? = null,
  private val contributorProfileRepository: ContributorProfileRepository? = null,
) : ViewModel() {

  private val query = MutableStateFlow(initialQuery?.trim().orEmpty())
  private val isSearching = MutableStateFlow(false)
  private val hasSearched = MutableStateFlow(false)
  private val response = MutableStateFlow<HybridSearchResponse?>(null)
  private val expandedGroupIds = MutableStateFlow<Set<String>>(emptySet())
  private val loadingMoreEditions = MutableStateFlow<Set<String>>(emptySet())
  private val duplicatePrompt = MutableStateFlow<PendingDuplicatePrompt?>(null)
  private val localLiveMatches = MutableStateFlow<List<CatalogBook>>(emptyList())
  private val isLoadingMoreResults = MutableStateFlow(false)
  private val isSecondaryLanguagesExpanded = MutableStateFlow(false)
  private val isDerivativeWorksExpanded = MutableStateFlow(false)
  private val expandedSecondaryEditionGroupIds = MutableStateFlow<Set<String>>(emptySet())
  private val exhaustedEditionGroupIds = MutableStateFlow<Set<String>>(emptySet())
  private val editionWindowLimits = MutableStateFlow<Map<String, Int>>(emptyMap())
  private val hasPartialFailureWarning = MutableStateFlow(false)
  private val hasSearchError = MutableStateFlow(false)
  private val selectedEditionId = MutableStateFlow<String?>(null)
  private val refiningGroupIds = MutableStateFlow<Set<String>>(emptySet())
  private val promotedAuthor = MutableStateFlow<AuthorPresentation?>(null)
  private var authorPromotionJob: Job? = null

  private val searchGenerationId = AtomicLong(0L)
  private var localSearchJob: Job? = null
  private var searchJob: Job? = null
  private var paginationJob: Job? = null
  private var userToggledGroupInCurrentSearch: Boolean = false
  private val activeCoverRefinements = mutableMapOf<String, Job>()
  private val refinedGroupCoverSignatures = mutableMapOf<String, String>()

  private val editionExpansionState =
    combine(
      expandedSecondaryEditionGroupIds,
      exhaustedEditionGroupIds,
      editionWindowLimits,
      hasPartialFailureWarning,
      hasSearchError,
    ) { secEditions, exhausted, windowLimits, partialWarning, searchError ->
      EditionAndErrorState(
        expandedSecondaryEditionGroupIds = secEditions,
        exhaustedEditionGroupIds = exhausted,
        editionWindowLimits = windowLimits,
        hasPartialFailureWarning = partialWarning,
        hasSearchError = searchError,
      )
    }

  private val extraState =
    combine(
      localLiveMatches,
      isLoadingMoreResults,
      isSecondaryLanguagesExpanded,
      isDerivativeWorksExpanded,
      editionExpansionState,
    ) { localMatches, loadingMore, secondaryExpanded, derivativeExpanded, expansion ->
      ExtraSearchState(
        localMatches = localMatches,
        loadingMoreResults = loadingMore,
        secondaryExpanded = secondaryExpanded,
        derivativeExpanded = derivativeExpanded,
        expandedSecondaryEditionGroupIds = expansion.expandedSecondaryEditionGroupIds,
        exhaustedEditionGroupIds = expansion.exhaustedEditionGroupIds,
        editionWindowLimits = expansion.editionWindowLimits,
        hasPartialFailureWarning = expansion.hasPartialFailureWarning,
        hasSearchError = expansion.hasSearchError,
      )
    }

  private val detailState =
    combine(
      expandedGroupIds,
      loadingMoreEditions,
      libraryRepository.observeGenres(),
      duplicatePrompt,
    ) { expanded, loadingMore, genres, dupPrompt ->
      QuadState(expanded, loadingMore, genres.associateBy { it.slug }, dupPrompt)
    }

  private val selectionAndRefiningState =
    combine(
      detailState,
      extraState,
      selectedEditionId,
      refiningGroupIds,
    ) { quad, extra, selectedId, refiningIds ->
      SelectionAndRefiningState(
        quad = quad,
        extra = extra,
        selectedId = selectedId,
        refiningGroupIds = refiningIds,
      )
    }

  private val baseUiState: StateFlow<BookSearchUiState> =
    combine(
        query,
        isSearching,
        hasSearched,
        response,
        selectionAndRefiningState,
      ) { currentQuery, searching, searched, searchResponse, combined ->
        val quad = combined.quad
        val extra = combined.extra
        BookSearchUiState(
          query = currentQuery,
          isSearching = searching,
          hasSearched = searched,
          response = searchResponse,
          expandedGroupIds = quad.expanded,
          loadingMoreEditionsForGroups = quad.loadingMore,
          genresBySlug = quad.genresBySlug,
          duplicatePrompt = quad.duplicatePrompt,
          localLiveMatches = extra.localMatches,
          isLoadingMoreResults = extra.loadingMoreResults,
          isSecondaryLanguagesExpanded = extra.secondaryExpanded,
          isDerivativeWorksExpanded = extra.derivativeExpanded,
          expandedSecondaryEditionGroupIds = extra.expandedSecondaryEditionGroupIds,
          exhaustedEditionGroupIds = extra.exhaustedEditionGroupIds,
          editionWindowLimits = extra.editionWindowLimits,
          hasPartialFailureWarning = extra.hasPartialFailureWarning,
          hasSearchError = extra.hasSearchError,
          selectedEditionId = combined.selectedId,
          refiningGroupIds = combined.refiningGroupIds,
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = BookSearchUiState(query = initialQuery?.trim().orEmpty()),
      )

  val uiState: StateFlow<BookSearchUiState> =
    combine(baseUiState, promotedAuthor) { state, author ->
        state.copy(promotedAuthor = author)
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = BookSearchUiState(query = initialQuery?.trim().orEmpty()),
      )

  private data class SelectionAndRefiningState(
    val quad: QuadState,
    val extra: ExtraSearchState,
    val selectedId: String?,
    val refiningGroupIds: Set<String>,
  )

  private data class QuadState(
    val expanded: Set<String>,
    val loadingMore: Set<String>,
    val genresBySlug: Map<String, Genre>,
    val duplicatePrompt: PendingDuplicatePrompt?,
  )

  private data class EditionAndErrorState(
    val expandedSecondaryEditionGroupIds: Set<String>,
    val exhaustedEditionGroupIds: Set<String>,
    val editionWindowLimits: Map<String, Int>,
    val hasPartialFailureWarning: Boolean,
    val hasSearchError: Boolean,
  )

  private data class ExtraSearchState(
    val localMatches: List<CatalogBook>,
    val loadingMoreResults: Boolean,
    val secondaryExpanded: Boolean,
    val derivativeExpanded: Boolean,
    val expandedSecondaryEditionGroupIds: Set<String>,
    val exhaustedEditionGroupIds: Set<String>,
    val editionWindowLimits: Map<String, Int>,
    val hasPartialFailureWarning: Boolean,
    val hasSearchError: Boolean,
  )

  init {
    val scanned = draftStore.consumeScannedIsbn()
    val seedQuery = scanned ?: initialQuery?.trim()?.takeIf { it.isNotEmpty() }
    if (!seedQuery.isNullOrEmpty()) {
      query.value = seedQuery
      submitSearch()
    }
  }

  fun onResumeCheckScannedIsbn() {
    val scanned = draftStore.consumeScannedIsbn() ?: return
    query.value = scanned
    submitSearch()
  }

  /**
   * Instantaneous local-only library feedback while typing (no external API calls until Buscar/Enter).
   */
  fun setQuery(newQuery: String) {
    query.value = newQuery
    promotedAuthor.value = null
    authorPromotionJob?.cancel()
    localSearchJob?.cancel()
    val trimmed = newQuery.trim()
    if (trimmed.isEmpty()) {
      localLiveMatches.value = emptyList()
      return
    }
    localSearchJob =
      viewModelScope.launch {
        delay(80L)
        localLiveMatches.value = runCatching { orchestrator.findLocalMatchesOnly(trimmed) }.getOrDefault(emptyList())
      }
  }

  fun submitSearch(expandSecondarySources: Boolean = false) {
    val q = query.value.trim()
    if (q.isEmpty()) return

    val activeGeneration = searchGenerationId.incrementAndGet()
    resolvePromotedAuthor(q, activeGeneration)
    searchJob?.cancel()
    paginationJob?.cancel()
    cancelCoverRefinements()
    isLoadingMoreResults.value = false
    userToggledGroupInCurrentSearch = false
    expandedGroupIds.value = emptySet()
    isSecondaryLanguagesExpanded.value = false
    isDerivativeWorksExpanded.value = false
    expandedSecondaryEditionGroupIds.value = emptySet()
    exhaustedEditionGroupIds.value = emptySet()
    editionWindowLimits.value = emptyMap()
    loadingMoreEditions.value = emptySet()
    hasPartialFailureWarning.value = false
    hasSearchError.value = false
    selectedEditionId.value = null
    if (response.value?.query?.trim()?.equals(q, ignoreCase = true) == false) {
      response.value = null
      hasSearched.value = false
    }

    searchJob =
      viewModelScope.launch {
        isSearching.value = true
        searchActivityCoordinator?.onSearchStarted()
        var lastPartialFallback: HybridSearchResponse? = null
        try {
          val preferredLang = preferencesRepository.preferences.first().language.tag
          orchestrator
            .searchProgressive(
              rawQuery = q,
              preferredLanguage = preferredLang,
              expandSecondary = expandSecondarySources,
            )
            .collect { partialOrFinal ->
              if (searchGenerationId.get() != activeGeneration) return@collect

              if (partialOrFinal.localMatches.isNotEmpty()) {
                localLiveMatches.value = partialOrFinal.localMatches
              }

              // Hold uncurated partial provider snapshots behind the loading state until
              // aggregation + Stage 1.3 pre-display cover curation completes.
              if (partialOrFinal.isPartialResult) {
                if (hasAnyWorksInResponse(partialOrFinal)) {
                  lastPartialFallback = partialOrFinal
                }
                return@collect
              }

              val curatedResp = prepareResponseForDisplayIfNeeded(partialOrFinal, refineTopThree = true)
              if (searchGenerationId.get() != activeGeneration) return@collect

              recordPreRefinedSignatures(curatedResp)
              val prevResp = response.value
              val mergedWithRefined = preserveUnchangedRefinedPresentations(prevResp, curatedResp)
              response.value = mergedWithRefined
              suppressPromotedAuthorOnTitleCollision(mergedWithRefined)
              hasSearched.value = true
              hasSearchError.value = false
              hasPartialFailureWarning.value = false
              localLiveMatches.value = mergedWithRefined.localMatches

              // Auto-expand only on completion if there is 1 curated work group or ISBN lookup
              if (!userToggledGroupInCurrentSearch) {
                val allVisible =
                  mergedWithRefined.workGroups
                    .ifEmpty { mergedWithRefined.secondaryWorkGroups }
                    .ifEmpty { mergedWithRefined.derivativeWorkGroups }
                if (allVisible.size == 1 || mergedWithRefined.isIsbnQuery) {
                  val targetGroup = allVisible.first()
                  val autoExpanded = setOf(targetGroup.groupId)
                  expandedGroupIds.value = autoExpanded
                }
              }
              isSearching.value = false
            }
        } catch (ce: CancellationException) {
          throw ce
        } catch (_: Exception) {
          if (searchGenerationId.get() == activeGeneration) {
            val fallbackPartial = lastPartialFallback
            val currentResp = response.value
            val currentHasResults = hasAnyWorksInResponse(currentResp)
            if (currentHasResults) {
              hasPartialFailureWarning.value = true
            } else if (fallbackPartial != null && hasAnyWorksInResponse(fallbackPartial)) {
              val preparedFallback =
                runCatching { prepareResponseForDisplayIfNeeded(fallbackPartial, refineTopThree = true) }
                  .getOrElse { fallbackPartial }
              if (searchGenerationId.get() == activeGeneration) {
                recordPreRefinedSignatures(preparedFallback)
                response.value = preparedFallback.copy(isPartialResult = false)
                hasSearched.value = true
                hasSearchError.value = false
                hasPartialFailureWarning.value = true
              }
            } else {
              hasSearchError.value = true
              hasSearched.value = true
            }
          }
        } finally {
          searchActivityCoordinator?.onSearchFinished()
          if (searchGenerationId.get() == activeGeneration) {
            isSearching.value = false
          }
        }
      }
  }

  /**
   * Local-only high-confidence author lookup. No external query, no
   * identity creation: promotion requires the pipeline's person-intent
   * signal plus exactly one confirmed local contributor with the exact
   * normalized name and no exact-title collision.
   */
  private fun resolvePromotedAuthor(rawQuery: String, generation: Long) {
    authorPromotionJob?.cancel()
    promotedAuthor.value = null
    val repository = contributorProfileRepository ?: return
    val authorPart =
      authorQueryPartForPromotion(QueryIntentParser.parse(rawQuery)) ?: return
    val normalized = BibliographicMath.normalizeText(authorPart)
    if (normalized.isBlank()) return
    authorPromotionJob =
      viewModelScope.launch {
        val candidates =
          runCatching { repository.findByNormalizedName(normalized) }
            .getOrDefault(emptyList())
        if (searchGenerationId.get() != generation) return@launch
        val knownTitles =
          localLiveMatches.value.map { it.title } +
            response.value?.let { resp ->
              (resp.workGroups + resp.secondaryWorkGroups + resp.derivativeWorkGroups)
                .map { it.canonicalTitle } + resp.localMatches.map { it.title }
            }.orEmpty()
        val canonicalByCandidateId =
          candidates.mapNotNull { candidate ->
            repository.canonicalOf(candidate.id)?.let { candidate.id to it }
          }.toMap()
        if (searchGenerationId.get() != generation) return@launch
        promotedAuthor.value =
          promotedAuthorForSearch(
            rawQuery,
            candidates,
            knownTitles,
            canonicalByCandidateId,
          )
      }
  }

  private fun suppressPromotedAuthorOnTitleCollision(resp: HybridSearchResponse) {
    val author = promotedAuthor.value ?: return
    val normalizedAuthor = BibliographicMath.normalizeText(author.name)
    val titles =
      (resp.workGroups + resp.secondaryWorkGroups + resp.derivativeWorkGroups)
        .map { it.canonicalTitle } + resp.localMatches.map { it.title }
    if (titles.any { BibliographicMath.normalizeText(it) == normalizedAuthor }) {
      promotedAuthor.value = null
    }
  }

  private fun preserveUnchangedRefinedPresentations(
    previous: HybridSearchResponse?,
    incoming: HybridSearchResponse,
  ): HybridSearchResponse {
    if (previous == null) return incoming
    val prevRefined =
      (previous.workGroups + previous.secondaryWorkGroups + previous.derivativeWorkGroups)
        .filter { it.galleryPresentation?.slots?.any { slot -> slot.isLevel2Refined } == true }
        .associateBy { it.groupId }
    if (prevRefined.isEmpty()) return incoming

    fun mergeList(groups: List<SearchWorkGroup>): List<SearchWorkGroup> =
      groups.map { group ->
        val prev = prevRefined[group.groupId] ?: return@map group
        val prevKeys = prev.editions.map { it.candidateId to it.orderedCoverUrls }
        val newKeys = group.editions.map { it.candidateId to it.orderedCoverUrls }
        if (prevKeys == newKeys) {
          group.copy(
            editions = prev.editions,
            galleryPresentation = prev.galleryPresentation,
          )
        } else {
          group
        }
      }

    return incoming.copy(
      workGroups = mergeList(incoming.workGroups),
      secondaryWorkGroups = mergeList(incoming.secondaryWorkGroups),
      derivativeWorkGroups = mergeList(incoming.derivativeWorkGroups),
    )
  }

  fun dismissPartialFailureWarning() {
    hasPartialFailureWarning.value = false
  }

  fun loadNextPage() {
    val currentResp = response.value ?: return
    if (isSearching.value || isLoadingMoreResults.value || !currentResp.hasMoreResults) return
    val activeGeneration = searchGenerationId.get()
    paginationJob?.cancel()
    paginationJob =
      viewModelScope.launch {
        isLoadingMoreResults.value = true
        searchActivityCoordinator?.onSearchStarted()
        try {
          val preferredLang = preferencesRepository.preferences.first().language.tag
          val updated =
            orchestrator.loadNextPage(
              currentResponse = currentResp,
              preferredLanguage = preferredLang,
              expandSecondary = currentResp.expandedSecondarySources,
            )
          val validatedTail = prepareResponseForDisplayIfNeeded(updated, refineTopThree = false)
          if (searchGenerationId.get() == activeGeneration) {
            val preserved = preserveUnchangedRefinedPresentations(currentResp, validatedTail)
            recordPreRefinedSignatures(preserved)
            response.value = preserved
            hasPartialFailureWarning.value = false
          }
        } catch (ce: CancellationException) {
          throw ce
        } catch (_: Exception) {
          if (searchGenerationId.get() == activeGeneration) {
            hasPartialFailureWarning.value = true
          }
        } finally {
          searchActivityCoordinator?.onSearchFinished()
          isLoadingMoreResults.value = false
        }
      }
  }

  fun toggleSecondaryLanguagesExpanded() {
    isSecondaryLanguagesExpanded.value = !isSecondaryLanguagesExpanded.value
  }

  fun toggleDerivativeWorksExpanded() {
    isDerivativeWorksExpanded.value = !isDerivativeWorksExpanded.value
  }

  fun toggleGroupExpanded(groupId: String) {
    userToggledGroupInCurrentSearch = true
    if (groupId in expandedGroupIds.value) {
      expandedGroupIds.value = expandedGroupIds.value - groupId
      activeCoverRefinements.remove(groupId)?.cancel()
      refiningGroupIds.value = refiningGroupIds.value - groupId
      return
    }
    if (groupId in refiningGroupIds.value) {
      activeCoverRefinements.remove(groupId)?.cancel()
      refiningGroupIds.value = refiningGroupIds.value - groupId
      return
    }

    val resp = response.value ?: return
    val group =
      (resp.workGroups + resp.secondaryWorkGroups + resp.derivativeWorkGroups)
        .firstOrNull { it.groupId == groupId }
    if (group == null || !needsGalleryRefinementForGroup(group)) {
      expandedGroupIds.value = expandedGroupIds.value + groupId
      return
    }

    // Deferred group (index >= 3 or secondary/derivative): validate & cluster covers
    // BEFORE revealing the expanded gallery cleanly in place.
    refineGroupAndRunAfter(groupId) {
      expandedGroupIds.value = expandedGroupIds.value + groupId
    }
  }

  fun toggleGroupSecondaryEditionsExpanded(groupId: String) {
    val nextExpandedState = groupId !in expandedSecondaryEditionGroupIds.value
    if (groupId !in expandedGroupIds.value || coverIntelligenceEngine == null) {
      expandedSecondaryEditionGroupIds.value =
        expandedSecondaryEditionGroupIds.value.let { current ->
          if (nextExpandedState) current + groupId else current - groupId
        }
      return
    }
    if (!nextExpandedState) {
      expandedSecondaryEditionGroupIds.value = expandedSecondaryEditionGroupIds.value - groupId
      return
    }
    val windowLimit = editionWindowLimits.value[groupId] ?: DEFAULT_EDITION_WINDOW_SIZE
    refineGroupAndRunAfter(
      groupId = groupId,
      windowLimitOverride = windowLimit,
      includeSecondaryOverride = true,
    ) {
      expandedSecondaryEditionGroupIds.value = expandedSecondaryEditionGroupIds.value + groupId
    }
  }

  fun expandLocalEditionsWindow(groupId: String) {
    val current = editionWindowLimits.value
    val nextLimit = (current[groupId] ?: DEFAULT_EDITION_WINDOW_SIZE) + EDITION_WINDOW_INCREMENT
    if (groupId !in expandedGroupIds.value || coverIntelligenceEngine == null) {
      editionWindowLimits.value = current + (groupId to nextLimit)
      return
    }
    val includeSecondary = groupId in expandedSecondaryEditionGroupIds.value
    refineGroupAndRunAfter(
      groupId = groupId,
      windowLimitOverride = nextLimit,
      includeSecondaryOverride = includeSecondary,
    ) {
      editionWindowLimits.value = editionWindowLimits.value + (groupId to nextLimit)
    }
  }

  fun loadMoreEditionsForWork(group: SearchWorkGroup) {
    if ((group.externalWorkKey == null && group.canonicalTitle.isBlank()) ||
      group.groupId in loadingMoreEditions.value ||
      group.groupId in exhaustedEditionGroupIds.value
    ) {
      return
    }
    val activeGeneration = searchGenerationId.get()
    viewModelScope.launch {
      loadingMoreEditions.value = loadingMoreEditions.value + group.groupId
      try {
        val preferredLang = preferencesRepository.preferences.first().language.tag
        val currentQuery = response.value?.query
        val expandedResult = orchestrator.expandWorkEditionsDetailed(group, preferredLang, currentQuery)
        var updatedGroup = expandedResult.group
        if (!expandedResult.hasMoreToLoad) {
          exhaustedEditionGroupIds.value = exhaustedEditionGroupIds.value + group.groupId
        }
        val nextLimit =
          if (updatedGroup.editions.size > group.editions.size) {
            val prevLimit = editionWindowLimits.value[group.groupId] ?: DEFAULT_EDITION_WINDOW_SIZE
            if (updatedGroup.editions.size > prevLimit) updatedGroup.editions.size else prevLimit
          } else {
            editionWindowLimits.value[group.groupId] ?: DEFAULT_EDITION_WINDOW_SIZE
          }
        val includeSecondary = group.groupId in expandedSecondaryEditionGroupIds.value
        val engine = coverIntelligenceEngine
        if (engine != null && group.groupId in expandedGroupIds.value && updatedGroup.editions.isNotEmpty()) {
          updatedGroup =
            runCatching {
              engine.refineWorkGroupGalleryCovers(
                group = updatedGroup,
                maxEditionsToInspect = maxOf(12, nextLimit * 2),
                targetVisibleSlots = nextLimit,
                includeSecondaryTier = includeSecondary,
              )
            }.getOrElse { err ->
              if (err is CancellationException) throw err
              updatedGroup
            }
          refinedGroupCoverSignatures[group.groupId] =
            buildGalleryCoverSignature(updatedGroup, nextLimit, includeSecondary)
        }
        if (searchGenerationId.get() != activeGeneration) return@launch
        if (updatedGroup.editions.size > group.editions.size) {
          val currentLimits = editionWindowLimits.value
          val prevLimit = currentLimits[group.groupId] ?: DEFAULT_EDITION_WINDOW_SIZE
          if (updatedGroup.editions.size > prevLimit) {
            editionWindowLimits.value = currentLimits + (group.groupId to updatedGroup.editions.size)
          }
        }
        val currentResp = response.value ?: return@launch
        response.value = replaceGroupInResponse(currentResp, updatedGroup)
        orchestrator.persistUpdatedGroupPresentation(updatedGroup)
      } catch (ce: CancellationException) {
        throw ce
      } catch (_: Exception) {
        // Keep existing work group visible if edition expansion fails unexpectedly
      } finally {
        loadingMoreEditions.value = loadingMoreEditions.value - group.groupId
      }
    }
  }

  private fun hasAnyWorksInResponse(resp: HybridSearchResponse?): Boolean =
    resp != null && (
      resp.workGroups.isNotEmpty() ||
        resp.secondaryWorkGroups.isNotEmpty() ||
        resp.derivativeWorkGroups.isNotEmpty() ||
        resp.localMatches.isNotEmpty()
      )

  private fun replaceGroupInResponse(
    resp: HybridSearchResponse,
    updatedGroup: SearchWorkGroup,
  ): HybridSearchResponse =
    resp.copy(
      workGroups = resp.workGroups.map { if (it.groupId == updatedGroup.groupId) updatedGroup else it },
      secondaryWorkGroups = resp.secondaryWorkGroups.map { if (it.groupId == updatedGroup.groupId) updatedGroup else it },
      derivativeWorkGroups = resp.derivativeWorkGroups.map { if (it.groupId == updatedGroup.groupId) updatedGroup else it },
    )

  private suspend fun prepareResponseForDisplayIfNeeded(
    resp: HybridSearchResponse,
    refineTopThree: Boolean,
  ): HybridSearchResponse {
    val engine = coverIntelligenceEngine ?: return resp
    val gate = Semaphore(4)

    return coroutineScope {
      val topPrimaryLimit =
        if (refineTopThree && resp.workGroups.isNotEmpty()) minOf(3, resp.workGroups.size) else 0
      val topSecondaryFallbackLimit =
        if (refineTopThree && resp.workGroups.isEmpty()) minOf(3, resp.secondaryWorkGroups.size) else 0

      suspend fun processGroup(
        group: SearchWorkGroup,
        idx: Int,
        fullLimit: Int,
        mainCoverCap: Int,
      ): SearchWorkGroup {
        val presentation = group.galleryPresentation
        val alreadyCuratedFull =
          presentation?.slots?.any { it.isLevel2Refined } == true ||
            (presentation?.isFullyRefined == true)
        val alreadyValidatedMain =
          presentation != null && presentation.hasAnyValidatedCover
        return when {
          idx < fullLimit && !alreadyCuratedFull && group.editions.isNotEmpty() -> {
            runCatching {
              engine.refineWorkGroupGalleryCovers(
                group = group,
                maxEditionsToInspect = 12,
                targetVisibleSlots = DEFAULT_EDITION_WINDOW_SIZE,
                includeSecondaryTier = false,
              )
            }.getOrElse { err ->
              if (err is CancellationException) throw err
              group
            }
          }
          idx >= fullLimit && idx < mainCoverCap && !alreadyValidatedMain && group.editions.isNotEmpty() -> {
            gate.withPermit {
              runCatching { engine.validateMainCoverForGroup(group) }.getOrElse { err ->
                if (err is CancellationException) throw err
                group
              }
            }
          }
          else -> group
        }
      }

      val priDeferred =
        resp.workGroups.mapIndexed { idx, group ->
          async { processGroup(group, idx, topPrimaryLimit, 15) }
        }
      val secDeferred =
        resp.secondaryWorkGroups.mapIndexed { idx, group ->
          async { processGroup(group, idx, topSecondaryFallbackLimit, 8) }
        }
      val derivDeferred =
        resp.derivativeWorkGroups.mapIndexed { idx, group ->
          async { processGroup(group, idx, 0, 8) }
        }

      resp.copy(
        workGroups = priDeferred.awaitAll(),
        secondaryWorkGroups = secDeferred.awaitAll(),
        derivativeWorkGroups = derivDeferred.awaitAll(),
      )
    }
  }

  private fun recordPreRefinedSignatures(resp: HybridSearchResponse) {
    (resp.workGroups + resp.secondaryWorkGroups + resp.derivativeWorkGroups).forEach { group ->
      val pres = group.galleryPresentation ?: return@forEach
      if (pres.slots.any { it.isLevel2Refined } || pres.isFullyRefined) {
        val windowLimit = editionWindowLimits.value[group.groupId] ?: DEFAULT_EDITION_WINDOW_SIZE
        val includeSecondary = group.groupId in expandedSecondaryEditionGroupIds.value
        refinedGroupCoverSignatures[group.groupId] =
          buildGalleryCoverSignature(group, windowLimit, includeSecondary)
      }
    }
  }

  private fun needsGalleryRefinementForGroup(
    group: SearchWorkGroup,
    windowLimitOverride: Int? = null,
    includeSecondaryOverride: Boolean? = null,
  ): Boolean {
    if (coverIntelligenceEngine == null || group.editions.isEmpty()) return false
    val windowLimit = windowLimitOverride ?: editionWindowLimits.value[group.groupId] ?: DEFAULT_EDITION_WINDOW_SIZE
    val includeSecondary = includeSecondaryOverride ?: (group.groupId in expandedSecondaryEditionGroupIds.value)
    val signature = buildGalleryCoverSignature(group, windowLimit, includeSecondary)
    if (refinedGroupCoverSignatures[group.groupId] == signature) return false
    val pres = group.galleryPresentation ?: return true
    if (pres.isFullyRefined && (!includeSecondary || group.secondaryTierEditions.isEmpty())) {
      refinedGroupCoverSignatures[group.groupId] = signature
      return false
    }
    val relevantSlots = group.visibleGallerySlots(includeSecondaryTier = includeSecondary)
    val poolSize =
      if (includeSecondary) {
        group.editions.size
      } else {
        group.primaryTierEditions.size
      }
    val targetCount = minOf(windowLimit, poolSize)
    val refinedVisibleCount = relevantSlots.count { it.isLevel2Refined }
    val poolExhaustedByCount = pres.inspectedEditionCount >= poolSize
    if (targetCount > 0 && refinedVisibleCount >= targetCount) {
      refinedGroupCoverSignatures[group.groupId] = signature
      return false
    }
    if (poolExhaustedByCount && relevantSlots.isNotEmpty() && refinedVisibleCount >= minOf(windowLimit, relevantSlots.size)) {
      refinedGroupCoverSignatures[group.groupId] = signature
      return false
    }
    return true
  }

  private fun refineGroupAndRunAfter(
    groupId: String,
    windowLimitOverride: Int? = null,
    includeSecondaryOverride: Boolean? = null,
    onCompleted: () -> Unit,
  ) {
    val engine = coverIntelligenceEngine
    val resp = response.value ?: return
    val group =
      (resp.workGroups + resp.secondaryWorkGroups + resp.derivativeWorkGroups)
        .firstOrNull { it.groupId == groupId }
        ?: return
    if (engine == null || group.editions.isEmpty()) {
      onCompleted()
      return
    }

    val windowLimit = windowLimitOverride ?: editionWindowLimits.value[groupId] ?: DEFAULT_EDITION_WINDOW_SIZE
    val includeSecondary = includeSecondaryOverride ?: (groupId in expandedSecondaryEditionGroupIds.value)
    val maxInspect = maxOf(12, windowLimit * 2)
    val signature = buildGalleryCoverSignature(group, windowLimit, includeSecondary)

    if (!needsGalleryRefinementForGroup(group, windowLimit, includeSecondary)) {
      refinedGroupCoverSignatures[groupId] = signature
      onCompleted()
      return
    }

    val activeGeneration = searchGenerationId.get()
    activeCoverRefinements.remove(groupId)?.cancel()
    refiningGroupIds.value = refiningGroupIds.value + groupId
    activeCoverRefinements[groupId] =
      viewModelScope.launch {
        try {
          val refinedGroup =
            engine.refineWorkGroupGalleryCovers(
              group = group,
              maxEditionsToInspect = maxInspect,
              targetVisibleSlots = windowLimit,
              includeSecondaryTier = includeSecondary,
            )
          if (searchGenerationId.get() != activeGeneration) return@launch
          refinedGroupCoverSignatures[groupId] =
            buildGalleryCoverSignature(refinedGroup, windowLimit, includeSecondary)
          val latestResp = response.value ?: return@launch
          response.value = replaceGroupInResponse(latestResp, refinedGroup)
          orchestrator.persistUpdatedGroupPresentation(refinedGroup)
          if (searchGenerationId.get() == activeGeneration) {
            onCompleted()
          }
        } catch (ce: CancellationException) {
          throw ce
        } catch (_: Throwable) {
          if (searchGenerationId.get() == activeGeneration) {
            onCompleted()
          }
        } finally {
          activeCoverRefinements.remove(groupId)
          refiningGroupIds.value = refiningGroupIds.value - groupId
        }
      }
  }

  private fun buildGalleryCoverSignature(
    group: SearchWorkGroup,
    windowLimit: Int,
    includeSecondary: Boolean,
  ): String {
    val inspectLimit = maxOf(12, windowLimit * 2)
    val inspectedMeta =
      "w=$windowLimit:sec=$includeSecondary:total=${group.editions.size}:" +
        "refined=${group.galleryPresentation?.inspectedEditionCount ?: -1}"
    val editionPart =
      group.editions.take(inspectLimit).joinToString("|") { ed ->
        "${ed.candidateId}:${ed.bestCover?.imageUrl.orEmpty()}"
      }
    return "$inspectedMeta::$editionPart"
  }

  private fun cancelCoverRefinements() {
    activeCoverRefinements.values.forEach { it.cancel() }
    activeCoverRefinements.clear()
    refinedGroupCoverSignatures.clear()
    refiningGroupIds.value = emptySet()
  }

  override fun onCleared() {
    cancelCoverRefinements()
    super.onCleared()
  }

  companion object {
    const val DEFAULT_EDITION_WINDOW_SIZE = 6
    const val EDITION_WINDOW_INCREMENT = 8
  }

  fun toggleSelectedEdition(candidate: SearchEditionCandidate) {
    selectedEditionId.value =
      if (selectedEditionId.value == candidate.candidateId) null else candidate.candidateId
  }

  fun selectEditionCandidate(
    candidate: SearchEditionCandidate,
    onReadyForReview: () -> Unit,
  ) {
    selectedEditionId.value = candidate.candidateId
    viewModelScope.launch {
      try {
        val chosenTitle = candidate.editionTitle?.takeIf { it.isNotBlank() } ?: candidate.workTitle
        val alternateTitle =
          (candidate.originalTitle?.takeIf { it.isNotBlank() } ?: candidate.workTitle)
            .takeIf { it != chosenTitle }
        val assessment =
          libraryRepository.assessDuplicates(
            isbn13 = candidate.isbn13,
            isbn10 = candidate.isbn10,
            externalWorkKey = candidate.externalWorkKey,
            title = chosenTitle,
            author = candidate.primaryAuthorsText,
            alternateTitle = alternateTitle,
          )
        when (assessment) {
          DuplicateAssessment.NoMatch -> {
            draftStore.setReviewDraft(
              ReviewDraftPayload(
                mode = BookReviewMode.IMPORTED,
                candidate = candidate,
              )
            )
            onReadyForReview()
          }
          else -> {
            duplicatePrompt.value = PendingDuplicatePrompt(candidate = candidate, assessment = assessment)
          }
        }
      } catch (ce: CancellationException) {
        throw ce
      } catch (_: Exception) {
        draftStore.setReviewDraft(
          ReviewDraftPayload(
            mode = BookReviewMode.IMPORTED,
            candidate = candidate,
          )
        )
        onReadyForReview()
      }
    }
  }

  fun dismissDuplicatePrompt() {
    duplicatePrompt.value = null
  }

  fun proceedAddCopyToExistingEdition(
    candidate: SearchEditionCandidate,
    existingEditionId: Long,
    existingWorkId: Long,
    onReadyForReview: () -> Unit,
  ) {
    duplicatePrompt.value = null
    draftStore.setReviewDraft(
      ReviewDraftPayload(
        mode = BookReviewMode.ADD_COPY_TO_EDITION,
        candidate = candidate,
        targetWorkId = existingWorkId,
        targetEditionId = existingEditionId,
      )
    )
    onReadyForReview()
  }

  fun proceedAddEditionToExistingWork(
    candidate: SearchEditionCandidate,
    existingWorkId: Long,
    onReadyForReview: () -> Unit,
  ) {
    duplicatePrompt.value = null
    draftStore.setReviewDraft(
      ReviewDraftPayload(
        mode = BookReviewMode.ADD_EDITION_TO_WORK,
        candidate = candidate,
        targetWorkId = existingWorkId,
      )
    )
    onReadyForReview()
  }

  fun proceedSaveAsSeparateWork(
    candidate: SearchEditionCandidate,
    onReadyForReview: () -> Unit,
  ) {
    duplicatePrompt.value = null
    draftStore.setReviewDraft(
      ReviewDraftPayload(
        mode = BookReviewMode.IMPORTED,
        candidate = candidate,
      )
    )
    onReadyForReview()
  }

  fun startManualRegistration(onReadyForReview: () -> Unit) {
    val trimmed = query.value.trim().takeIf { it.isNotEmpty() }
    draftStore.setReviewDraft(
      ReviewDraftPayload(
        mode = BookReviewMode.MANUAL,
        prefillTitleOrIsbn = trimmed,
      )
    )
    onReadyForReview()
  }
}
