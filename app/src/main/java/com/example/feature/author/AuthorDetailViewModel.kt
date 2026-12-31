package com.example.feature.author

import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.bibliographic.network.ExternalAuthorCandidate
import com.example.core.data.local.db.ContributorEntity
import com.example.core.data.repository.ContributorEnrichmentRepository
import com.example.core.data.repository.ContributorIdentityRepository
import com.example.core.data.repository.ContributorProfile
import com.example.core.data.repository.ContributorProfileRepository
import com.example.core.data.repository.IdentityAssociationOutcome
import com.example.core.data.repository.IdentityAssociationResult
import com.example.core.data.repository.LocalAuthorCandidate
import com.example.core.data.repository.parseContributorExternalIds
import com.example.core.model.CandidateContributor
import com.example.core.model.ContributorWorkSummary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Marco 5A assisted-identification sheet state. Cancel writes nothing. */
@Immutable
data class AuthorIdentifyUiState(
  val isOpen: Boolean = false,
  val isSearching: Boolean = false,
  /** A confirmed identity write is running; cancel/confirm are disabled. */
  val isOperationInFlight: Boolean = false,
  /** External/local candidate lookup failed; distinct from no candidates. */
  val searchFailed: Boolean = false,
  val localCandidates: List<LocalAuthorCandidate> = emptyList(),
  val externalCandidates: List<ExternalAuthorCandidate> = emptyList(),
  val pendingLocal: LocalAuthorCandidate? = null,
  val pendingExternal: ExternalAuthorCandidate? = null,
  /** External candidate whose identifier already belongs to another group. */
  val pendingOwnerAssociation: ExternalAuthorCandidate? = null,
  val lastOutcome: IdentityAssociationOutcome? = null,
)

/** Why an identity write did not complete, for the profile error surface. */
enum class AuthorOperationErrorKind {
  /** Domain refused: identity/customized/state conflict. Nothing changed. */
  CONFLICT,

  /** Unexpected persistence failure. The write did not complete. */
  FAILED,

  /**
   * Marco 5A.3: the domain rejected the operation as invalid or not found
   * and reconciliation proved it was not already applied. This is not a
   * transient failure, so no retry is offered until conditions change.
   */
  INVALID,
}

/**
 * Marco 5A.2: identity-write error shown on the profile itself, outside the
 * identification sheet, so dismissing the sheet never hides the failure.
 * [canRetry] re-runs the same explicitly confirmed operation through full
 * domain validation; it never repeats a completed write automatically.
 */
@Immutable
data class AuthorOperationError(
  val kind: AuthorOperationErrorKind,
  val canRetry: Boolean,
)

@Immutable
data class AuthorDetailUiState(
  val isLoading: Boolean = true,
  val presentation: AuthorPresentation? = null,
  val works: List<ContributorWorkSummary> = emptyList(),
  val isRefreshing: Boolean = false,
  val openedContributorId: Long = 0,
  val canonicalContributorId: Long = 0,
  val groupMemberIds: List<Long> = emptyList(),
  val identify: AuthorIdentifyUiState = AuthorIdentifyUiState(),
  val operationError: AuthorOperationError? = null,
  /**
   * Marco 5A.3: any identity write (association, external confirmation,
   * unassociation or retry) is running, whether or not the identification
   * sheet is open. The screen blocks navigation and shows progress from
   * this single state, so leaving can never orphan the result.
   */
  val isIdentityOperationInFlight: Boolean = false,
) {
  val notFound: Boolean
    get() = !isLoading && presentation == null

  /** Manual refresh is only meaningful for a confirmed external identity. */
  val canRefresh: Boolean
    get() = presentation?.isConfirmed == true && !isRefreshing

  /** Assisted identification is offered while the canonical row is unresolved. */
  val canIdentify: Boolean
    get() =
      presentation?.identityState == ContributorEntity.IDENTITY_UNRESOLVED

  val isAlias: Boolean
    get() = openedContributorId != 0L && openedContributorId != canonicalContributorId
}

/**
 * Author Detail state keyed exclusively by the local contributor id.
 *
 * Marco 5A: opening any alias resolves and observes the canonical group;
 * works reunite every alias without duplicating. Local data is observed
 * immediately; enrichment runs once per entry in the background on the
 * canonical row only. Assisted identification separates declaring two local
 * records the same person from confirming an external identity, and neither
 * happens without explicit confirmation.
 */
class AuthorDetailViewModel(
  private val contributorId: Long,
  profileRepository: ContributorProfileRepository?,
  private val enrichmentRepository: ContributorEnrichmentRepository?,
  private val identityRepository: ContributorIdentityRepository? = null,
) : ViewModel() {

  private val isRefreshing = MutableStateFlow(false)
  private val identifyState = MutableStateFlow(AuthorIdentifyUiState())
  private var refreshInFlight = false
  private val identityOperationInFlight = AtomicBoolean(false)
  private val operationErrorState = MutableStateFlow<AuthorOperationError?>(null)

  /** Last explicitly confirmed operation that failed; retry revalidates it. */
  private var retryableOperation: IdentityOperation? = null

  /** Invalidates stale candidate searches after close/reopen. */
  private var identifyGeneration = 0

  private sealed interface IdentityOperation {
    data class Associate(val canonicalId: Long, val otherCanonicalId: Long) :
      IdentityOperation

    data class ConfirmExternal(
      val canonicalId: Long,
      val openLibraryOlid: String?,
      val wikidataQid: String?,
    ) : IdentityOperation

    data class Unassociate(val aliasId: Long) : IdentityOperation
  }

  val uiState: StateFlow<AuthorDetailUiState> =
    if (profileRepository == null) {
      MutableStateFlow(
        AuthorDetailUiState(isLoading = false, openedContributorId = contributorId)
      )
    } else {
      combine(
          profileRepository.observeProfile(contributorId),
          profileRepository.observeWorks(contributorId),
          isRefreshing,
          identifyState,
          operationErrorState,
        ) { profile, works, refreshing, identify, operationError ->
          AuthorDetailUiState(
            isLoading = false,
            presentation = profile?.toPresentation(),
            works = works,
            isRefreshing = refreshing,
            openedContributorId = contributorId,
            canonicalContributorId = profile?.canonical?.id ?: 0,
            groupMemberIds = profile?.group?.map { it.id }.orEmpty(),
            identify = identify,
            operationError = operationError,
            isIdentityOperationInFlight = identify.isOperationInFlight,
          )
        }
        .stateIn(
          scope = viewModelScope,
          started = SharingStarted.WhileSubscribed(5_000),
          initialValue =
            AuthorDetailUiState(openedContributorId = contributorId),
        )
    }

  init {
    // First opening: background enrichment. The repository resolves the
    // canonical row and itself refuses UNRESOLVED/CONFLICT and fresh rows.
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

  /**
   * Opens assisted identification and locates candidates; writes nothing.
   * Marco 5A.2: the in-flight guard covers opening too, so repeated taps or
   * callbacks can never start a second flow or a competing search while an
   * identity write (association, confirmation or unassociation) is running.
   */
  fun openIdentify() {
    val repository = identityRepository ?: return
    if (identityOperationInFlight.get()) return
    if (identifyState.value.isOpen) return
    val canonicalId = uiState.value.canonicalContributorId
    val name = uiState.value.presentation?.name ?: return
    if (canonicalId == 0L) return
    // Starting a new operation clears the previous error surface.
    operationErrorState.value = null
    retryableOperation = null
    val generation = ++identifyGeneration
    identifyState.value =
      AuthorIdentifyUiState(isOpen = true, isSearching = true)
    viewModelScope.launch {
      val localResult = runCatching { repository.localCandidatesFor(canonicalId) }
      val externalResult = runCatching { repository.searchExternalCandidates(name) }
      val searchFailed =
        localResult.isFailure ||
          externalResult.isFailure ||
          externalResult.getOrNull()?.failedSources?.isNotEmpty() == true
      identifyState.update { state ->
        if (!state.isOpen || generation != identifyGeneration) state
        else
          state.copy(
            isSearching = false,
            localCandidates = localResult.getOrDefault(emptyList()),
            externalCandidates =
              externalResult.getOrNull()?.candidates.orEmpty(),
            searchFailed = searchFailed,
          )
      }
    }
  }

  fun closeIdentify() {
    // While a confirmed write runs, dismissal is refused here and the sheet
    // itself is non-dismissible, so it can never vanish invisibly.
    if (identityOperationInFlight.get()) return
    identifyGeneration++
    identifyState.value = AuthorIdentifyUiState()
  }

  fun selectLocalCandidate(candidate: LocalAuthorCandidate) {
    if (identityOperationInFlight.get() || !identifyState.value.isOpen) return
    identifyState.update {
      it.copy(pendingLocal = candidate, pendingExternal = null, pendingOwnerAssociation = null)
    }
  }

  fun selectExternalCandidate(candidate: ExternalAuthorCandidate) {
    if (identityOperationInFlight.get() || !identifyState.value.isOpen) return
    if (candidate.existingOwnerConflict) {
      identifyState.update {
        it.copy(
          pendingLocal = null,
          pendingExternal = null,
          pendingOwnerAssociation = null,
          lastOutcome = IdentityAssociationOutcome.CONFLICT_EXTERNAL_IDS,
        )
      }
      return
    }
    val ownerId = candidate.existingOwnerId
    identifyState.update {
      if (ownerId != null && ownerId != uiState.value.canonicalContributorId) {
        it.copy(
          pendingLocal = null,
          pendingExternal = null,
          pendingOwnerAssociation = candidate,
        )
      } else {
        it.copy(
          pendingLocal = null,
          pendingExternal = candidate,
          pendingOwnerAssociation = null,
        )
      }
    }
  }

  fun cancelPendingConfirmation() {
    // Before confirmation this closes the dialog and writes nothing. Once
    // a confirmed write has started, cancel is disabled rather than
    // pretending the database operation was reverted.
    if (identityOperationInFlight.get()) return
    identifyState.update {
      it.copy(pendingLocal = null, pendingExternal = null, pendingOwnerAssociation = null)
    }
  }

  fun confirmPending() {
    val state = identifyState.value
    val canonicalId = uiState.value.canonicalContributorId
    if (canonicalId == 0L) return
    val operation =
      when {
        state.pendingLocal != null ->
          IdentityOperation.Associate(canonicalId, state.pendingLocal.canonical.id)
        state.pendingOwnerAssociation?.existingOwnerId != null ->
          IdentityOperation.Associate(
            canonicalId,
            state.pendingOwnerAssociation.existingOwnerId,
          )
        state.pendingExternal != null ->
          IdentityOperation.ConfirmExternal(
            canonicalId,
            state.pendingExternal.openLibraryOlid,
            state.pendingExternal.wikidataQid,
          )
        else -> return
      }
    runIdentityOperation(operation)
  }

  fun unassociate() {
    if (!uiState.value.isAlias) return
    if (identifyState.value.isOpen) return
    runIdentityOperation(IdentityOperation.Unassociate(contributorId))
  }

  /**
   * Marco 5A.3: re-runs the failed, explicitly confirmed operation only
   * after reconciling with the current domain state. If the write already
   * landed (for example the interface disappeared while it committed),
   * the UI reconciles to success without repeating it. Otherwise domain
   * validation runs again from scratch.
   */
  fun retryOperation() {
    val operation = retryableOperation ?: return
    if (operationErrorState.value?.canRetry != true) return
    runIdentityOperation(operation, reconcileFirst = true)
  }

  /**
   * True when the database already reflects [operation]'s intended end
   * state, so repeating the write would be a blind duplicate.
   */
  private suspend fun isAlreadyApplied(
    repository: ContributorIdentityRepository,
    operation: IdentityOperation,
  ): Boolean =
    when (operation) {
      is IdentityOperation.Associate -> {
        val source = repository.canonicalIdOf(operation.canonicalId)
        val target = repository.canonicalIdOf(operation.otherCanonicalId)
        source != null && source == target
      }
      is IdentityOperation.ConfirmExternal -> {
        val canonical = repository.canonicalOf(operation.canonicalId)
        val stored =
          canonical?.let { parseContributorExternalIds(it.externalIdsJson) }
        stored != null &&
          (operation.openLibraryOlid == null ||
            stored[CandidateContributor.KEY_OPENLIBRARY_AUTHOR] ==
              operation.openLibraryOlid.trim().removePrefix("/authors/")) &&
          (operation.wikidataQid == null ||
            stored[CandidateContributor.KEY_WIKIDATA_AUTHOR] ==
              operation.wikidataQid.trim()) &&
          (operation.openLibraryOlid != null || operation.wikidataQid != null)
      }
      is IdentityOperation.Unassociate ->
        repository.canonicalIdOf(operation.aliasId) == operation.aliasId
    }

  private fun appliedOutcome(operation: IdentityOperation): IdentityAssociationOutcome =
    when (operation) {
      is IdentityOperation.Associate ->
        IdentityAssociationOutcome.ALREADY_SAME_GROUP
      is IdentityOperation.ConfirmExternal -> IdentityAssociationOutcome.CONFIRMED
      is IdentityOperation.Unassociate -> IdentityAssociationOutcome.UNASSOCIATED
    }

  fun dismissOperationError() {
    if (identityOperationInFlight.get()) return
    operationErrorState.value = null
    retryableOperation = null
  }

  private fun runIdentityOperation(
    operation: IdentityOperation,
    reconcileFirst: Boolean = false,
  ) {
    val repository = identityRepository ?: return
    // The in-flight state flips synchronously, in the same call that
    // accepts the confirmation, so sheet dismissal and navigation guards
    // observe it before any later event can be dispatched. There is no
    // interval where the write runs unprotected.
    if (!identityOperationInFlight.compareAndSet(false, true)) return
    operationErrorState.value = null
    identifyState.update { it.copy(isOperationInFlight = true) }
    viewModelScope.launch {
      try {
        // Marco 5A.3: a confirmed identity write is never cancelled by
        // the interface disappearing. NonCancellable lets the Room
        // transaction reach a definitive commit/rollback even if the
        // user navigates away and this ViewModel is cleared; returning
        // re-reads the real state from the database instead of presuming
        // failure or repeating an unknown-result write.
        val result =
          withContext(NonCancellable) {
            if (reconcileFirst && isAlreadyApplied(repository, operation)) {
              // Already concluded: reconcile, never repeat the write.
              return@withContext IdentityAssociationResult(appliedOutcome(operation))
            }
            when (operation) {
              is IdentityOperation.Associate ->
                repository.associateLocal(
                  operation.canonicalId,
                  operation.otherCanonicalId,
                )
              is IdentityOperation.ConfirmExternal ->
                repository.confirmExternalIdentity(
                  operation.canonicalId,
                  operation.openLibraryOlid,
                  operation.wikidataQid,
                )
              is IdentityOperation.Unassociate ->
                repository.unassociate(operation.aliasId)
            }
          }
        when {
          result.succeeded -> {
            retryableOperation = null
            operationErrorState.value = null
            identifyGeneration++
            identifyState.value =
              AuthorIdentifyUiState(lastOutcome = result.outcome)
            if (operation is IdentityOperation.ConfirmExternal) {
              // Identity was just confirmed explicitly; enrich canonical.
              launchEnrichment(forceRefresh = true)
            }
          }
          result.outcome == IdentityAssociationOutcome.INVALID ||
            result.outcome == IdentityAssociationOutcome.NOT_FOUND -> {
            // Marco 5A.3: invalid/not-found is not a transient failure.
            // First prove whether the intended end state already holds
            // (concluded through another path); if so reconcile as
            // success. Otherwise surface a truthful, non-retryable error
            // instead of an infinite retry with a false message.
            val applied =
              withContext(NonCancellable) {
                runCatching { isAlreadyApplied(repository, operation) }
                  .getOrDefault(false)
              }
            identifyGeneration++
            if (applied) {
              retryableOperation = null
              operationErrorState.value = null
              identifyState.value =
                AuthorIdentifyUiState(lastOutcome = appliedOutcome(operation))
            } else {
              retryableOperation = null
              identifyState.value =
                AuthorIdentifyUiState(lastOutcome = result.outcome)
              operationErrorState.value =
                AuthorOperationError(
                  kind = AuthorOperationErrorKind.INVALID,
                  canRetry = false,
                )
            }
          }
          else -> {
            // Identity conflict: nothing was written. The error lives on
            // the profile; a manual retry revalidates in the domain and
            // only succeeds once conditions actually change.
            retryableOperation = operation
            identifyGeneration++
            identifyState.value =
              AuthorIdentifyUiState(lastOutcome = result.outcome)
            operationErrorState.value =
              AuthorOperationError(
                kind = AuthorOperationErrorKind.CONFLICT,
                canRetry = true,
              )
          }
        }
      } catch (e: CancellationException) {
        // The write itself ran NonCancellable above; cancellation here can
        // only arrive before it started or after it finished, never as a
        // simulated rollback of an in-flight transaction.
        throw e
      } catch (e: Exception) {
        // Safe logging only: exception type, never messages or user data.
        // A persistence exception inside the Room transaction rolls back,
        // so a manual retry is a legitimate new attempt that revalidates.
        Log.w("AuthorDetail", "identity write failed: ${e.javaClass.simpleName}")
        retryableOperation = operation
        identifyGeneration++
        identifyState.value = AuthorIdentifyUiState()
        operationErrorState.value =
          AuthorOperationError(AuthorOperationErrorKind.FAILED, canRetry = true)
      } finally {
        identityOperationInFlight.set(false)
        identifyState.update { it.copy(isOperationInFlight = false) }
      }
    }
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

  private fun ContributorProfile.toPresentation(): AuthorPresentation {
    val base =
      canonical.toAuthorPresentation().copy(
        localNameVariants =
          localNameVariants(canonical.name, group.map { it.name })
      )
    // Customized editorial data on the opened alias is the user's own data
    // and stays visible; it is never overwritten by the canonical row.
    if (opened.id == canonical.id || !opened.isEditorialDataCustomized || base.isConflict) {
      return base
    }
    val own = opened.toAuthorPresentation()
    // Bundles move together: biography with source/language, occupations
    // with their source, and photograph reference/local file with its
    // license, attribution and source label. Fields from two rows are
    // never combined into one apparently coherent provenance.
    val useOwnBiography = own.biography != null
    val useOwnOccupations = own.occupations.isNotEmpty()
    val useOwnPhoto = own.photos.isNotEmpty()
    return base.copy(
      biography = if (useOwnBiography) own.biography else base.biography,
      biographySource =
        if (useOwnBiography) own.biographySource else base.biographySource,
      biographyLanguage =
        if (useOwnBiography) own.biographyLanguage else base.biographyLanguage,
      birthDateText = own.birthDateText ?: base.birthDateText,
      deathDateText = own.deathDateText ?: base.deathDateText,
      nationality = own.nationality ?: base.nationality,
      occupations = if (useOwnOccupations) own.occupations else base.occupations,
      occupationSource =
        if (useOwnOccupations) own.occupationSource else base.occupationSource,
      photoLocalPath = if (useOwnPhoto) own.photoLocalPath else base.photoLocalPath,
      photoRemoteUrl = if (useOwnPhoto) own.photoRemoteUrl else base.photoRemoteUrl,
      photoAttribution =
        if (useOwnPhoto) own.photoAttribution else base.photoAttribution,
      photoLicense = if (useOwnPhoto) own.photoLicense else base.photoLicense,
      photoSourceLabel =
        if (useOwnPhoto) own.photoSourceLabel else base.photoSourceLabel,
      photos = if (useOwnPhoto) own.photos else base.photos,
    )
  }
}
