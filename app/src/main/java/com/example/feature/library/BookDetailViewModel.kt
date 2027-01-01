package com.example.feature.library

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.data.local.media.CoverStorageManager
import com.example.core.data.local.preferences.PreferencesRepository
import com.example.core.data.local.preferences.UserPreferences
import com.example.core.data.repository.DiaryRepository
import com.example.core.data.repository.JourneyCompletionSnapshot
import com.example.core.data.repository.LibraryRepository
import com.example.core.data.repository.MetadataUpdateRepository
import com.example.core.data.repository.ReadingJourneyRepository
import com.example.core.model.BookCopy
import com.example.core.model.BookDetailAggregate
import com.example.core.model.CatalogBook
import com.example.core.model.CopyMediaType
import com.example.core.model.DiaryEntry
import com.example.core.model.Edition
import com.example.core.model.EditionFormat
import com.example.core.model.EditionWithBookCopies
import com.example.core.model.ReadingStatus
import com.example.core.model.Work
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.launch

enum class BookDetailOperation {
  FAVORITE,
  FEATURED,
  STATUS,
  WORK_EDIT,
  CHECK_UPDATES,
  SUGGESTION,
  ADD_EDITION,
  EDIT_EDITION,
  PRIMARY_EDITION,
  DELETE_EDITION,
  ADD_COPY,
  EDIT_COPY,
  DELETE_COPY,
  START_JOURNEY,
  PROGRESS,
  JOURNEY_CONTROL,
  DELETE_BOOK,
}

@Immutable
sealed interface BookDetailUiState {
  @Immutable data object Loading : BookDetailUiState

  @Immutable
  data class Loaded(
    val detail: BookDetailAggregate,
    val diaryNotes: List<DiaryEntry>,
    val focusedEditionId: Long? = null,
    val isDeleting: Boolean = false,
    val isCheckingUpdates: Boolean = false,
    val isFeaturedOnHome: Boolean = false,
    val pendingOperations: Set<BookDetailOperation> = emptySet(),
    val operationError: BookDetailOperation? = null,
  ) : BookDetailUiState {
    constructor(
      book: CatalogBook,
      diaryNotes: List<DiaryEntry>,
      isDeleting: Boolean = false,
    ) : this(
      detail =
        BookDetailAggregate(
          work = book.work,
          editions =
            listOfNotNull(
              book.primaryEdition?.let { ed ->
                EditionWithBookCopies(
                  edition = ed,
                  copies = listOfNotNull(book.primaryCopy),
                )
              }
            ),
          activeJourney = null,
          journeys = emptyList(),
        ),
      diaryNotes = diaryNotes,
      focusedEditionId = book.primaryEdition?.id,
      isDeleting = isDeleting,
      isCheckingUpdates = false,
    )

    val book: CatalogBook
      get() {
        val activeEd =
          detail.activeJourney?.edition
            ?: detail.editions.firstOrNull { it.edition.isPrimary }?.edition
            ?: detail.editions.firstOrNull()?.edition
        val activeCopy =
          detail.activeJourney?.copy
            ?: detail.editions.firstOrNull { it.edition.id == activeEd?.id }?.copies?.firstOrNull()
        return CatalogBook(
          work = detail.work,
          primaryEdition = activeEd,
          primaryCopy = activeCopy,
          editionCount = detail.editions.size,
          copyCount = detail.totalCopiesCount,
          activeSessionId = detail.activeJourney?.session?.id,
          activeProgressPercent = detail.activeJourney?.session?.progressPercent,
          activeCurrentPage = detail.activeJourney?.session?.currentPage,
          activeTotalPages = activeEd?.totalPages ?: detail.activeJourney?.session?.totalPagesSnapshot,
          activeRereadNumber = detail.activeJourney?.session?.rereadNumber,
          activeCopyMediaType = activeCopy?.mediaType,
          activeCopyLabel = activeCopy?.label,
          primaryGenre = detail.work.primaryGenre,
          pendingSuggestionsCount = detail.pendingSuggestions.size,
        )
      }
  }

  @Immutable data object NotFound : BookDetailUiState
}

class BookDetailViewModel(
  private val workId: Long,
  private val libraryRepository: LibraryRepository,
  diaryRepository: DiaryRepository,
  private val readingJourneyRepository: ReadingJourneyRepository? = null,
  private val coverStorageManager: CoverStorageManager? = null,
  private val metadataUpdateRepository: MetadataUpdateRepository? = null,
  private val preferencesRepository: PreferencesRepository? = null,
) : ViewModel() {

  private val pendingOperations = MutableStateFlow<Set<BookDetailOperation>>(emptySet())
  private val operationError = MutableStateFlow<BookDetailOperation?>(null)
  private val deleteCompleted = MutableStateFlow(false)
  private val focusedEditionId = MutableStateFlow<Long?>(null)
  private var missingSynopsisCheckStarted = false

  init {
    val updater = metadataUpdateRepository
    if (updater != null) {
      viewModelScope.launch {
        libraryRepository.observeBookDetail(workId).collect { detail ->
          if (!missingSynopsisCheckStarted && detail != null && detail.work.activeSynopsis.isNullOrBlank()) {
            missingSynopsisCheckStarted = true
            val preferredLang = preferencesRepository?.preferences?.first()?.language?.tag
            try {
              updater.checkMissingSynopsisForWork(workId = workId, preferredLanguage = preferredLang)
            } catch (e: CancellationException) {
              throw e
            } catch (_: Exception) {
              // Background complement only; a later explicit check can retry.
              missingSynopsisCheckStarted = false
            }
          }
        }
      }
    }
  }

  val uiState: StateFlow<BookDetailUiState> =
    combine(
        combine(
          libraryRepository.observeBookDetail(workId),
          diaryRepository.observeEntriesForWork(workId),
          focusedEditionId,
          pendingOperations,
          operationError,
        ) { detail, notes, requestedEditionId, pending, error ->
          detail?.let {
            val resolvedEditionId =
              requestedEditionId?.takeIf { id -> detail.editions.any { it.edition.id == id } }
                ?: detail.activeJourney?.edition?.id
                ?: detail.editions.firstOrNull { it.edition.isPrimary }?.edition?.id
                ?: detail.editions.firstOrNull()?.edition?.id

            BookDetailUiState.Loaded(
              detail = detail,
              diaryNotes = notes,
              focusedEditionId = resolvedEditionId,
              isDeleting = BookDetailOperation.DELETE_BOOK in pending,
              isCheckingUpdates = BookDetailOperation.CHECK_UPDATES in pending,
              pendingOperations = pending,
              operationError = error,
            )
          }
        },
        preferencesRepository?.preferences ?: flowOf(UserPreferences()),
        deleteCompleted,
      ) { baseState, prefs, deleted ->
        when {
          baseState != null ->
            baseState.copy(isFeaturedOnHome = prefs.featuredBookId == workId)
          deleted -> null
          else -> BookDetailUiState.NotFound
        }
      }
      .scan<BookDetailUiState?, BookDetailUiState>(BookDetailUiState.Loading) { previous, next ->
        // After a successful delete the aggregate disappears before
        // navigation pops this entry. Retain the last Loaded frame instead
        // of flashing NotFound or unmounting the confirmation sheet.
        next ?: (previous as? BookDetailUiState.Loaded)?.copy(isDeleting = true)
          ?: BookDetailUiState.NotFound
      }
      .flowOn(Dispatchers.Default)
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = BookDetailUiState.Loading,
      )

  fun dismissOperationError() {
    operationError.value = null
  }

  private fun runOperation(
    operation: BookDetailOperation,
    onResult: (Boolean) -> Unit = {},
    block: suspend () -> Boolean,
  ) {
    if (operation in pendingOperations.value) {
      onResult(false)
      return
    }
    pendingOperations.value = pendingOperations.value + operation
    if (operationError.value == operation) operationError.value = null
    viewModelScope.launch {
      var success = false
      try {
        success = block()
        if (!success) operationError.value = operation
      } catch (e: CancellationException) {
        pendingOperations.value = pendingOperations.value - operation
        throw e
      } catch (_: Exception) {
        operationError.value = operation
        success = false
      } finally {
        pendingOperations.value = pendingOperations.value - operation
      }
      onResult(success)
    }
  }

  fun selectEdition(editionId: Long) {
    focusedEditionId.value = editionId
  }

  fun toggleFavorite(currentFavorite: Boolean) {
    runOperation(BookDetailOperation.FAVORITE) {
      libraryRepository.toggleFavorite(workId, currentFavorite)
      true
    }
  }

  fun setFeaturedOnHome(featured: Boolean, onResult: (Boolean) -> Unit = {}) {
    val prefsRepo = preferencesRepository ?: return
    runOperation(BookDetailOperation.FEATURED, onResult) {
      prefsRepo.setFeaturedBookId(if (featured) workId else null)
      true
    }
  }

  fun updateStatus(status: ReadingStatus) {
    runOperation(BookDetailOperation.STATUS) {
      libraryRepository.updateReadingStatus(workId, status)
      true
    }
  }

  fun updateWorkMetadata(
    title: String,
    author: String,
    originalTitle: String? = null,
    onResult: (Boolean) -> Unit = {},
  ) {
    runOperation(BookDetailOperation.WORK_EDIT, onResult) {
      libraryRepository.updateWorkMetadataWithOriginalTitle(
        workId = workId,
        title = title,
        author = author,
        originalTitle = originalTitle,
      )
      true
    }
  }

  fun updateWorkDetails(
    work: Work,
    editedMaskDelta: Long = 0L,
    onResult: (Boolean) -> Unit = {},
  ) {
    runOperation(BookDetailOperation.WORK_EDIT, onResult) {
      libraryRepository.updateWorkDetails(work = work, editedMaskDelta = editedMaskDelta)
      true
    }
  }

  fun checkMetadataUpdates(onResult: (Int) -> Unit = {}) {
    val updater = metadataUpdateRepository ?: return
    var count = 0
    runOperation(BookDetailOperation.CHECK_UPDATES, { success -> if (success) onResult(count) }) {
      val preferredLang = preferencesRepository?.preferences?.first()?.language?.tag
      count = updater.checkUpdatesForWork(workId = workId, preferredLanguage = preferredLang)
      true
    }
  }

  fun acceptMetadataSuggestion(suggestionId: Long) {
    val updater = metadataUpdateRepository ?: return
    runOperation(BookDetailOperation.SUGGESTION) {
      updater.acceptSuggestion(suggestionId)
      true
    }
  }

  fun rejectMetadataSuggestion(suggestionId: Long) {
    val updater = metadataUpdateRepository ?: return
    runOperation(BookDetailOperation.SUGGESTION) {
      updater.rejectSuggestion(suggestionId)
      true
    }
  }

  fun addEdition(
    publisherOrNote: String?,
    publicationYear: Int?,
    totalPages: Int?,
    isbn: String?,
    pickedCoverUri: Uri?,
    language: String?,
    format: EditionFormat?,
    translator: String?,
    setAsPrimary: Boolean,
    alsoCreateCopy: Boolean = true,
    copyMediaType: CopyMediaType = CopyMediaType.PHYSICAL,
    copyLabel: String? = null,
    onResult: (Boolean) -> Unit = {},
  ) {
    runOperation(BookDetailOperation.ADD_EDITION, onResult) {
      val importedPath =
        pickedCoverUri?.let { uri ->
          coverStorageManager?.importCoverFromUri(uri)
            ?: throw IllegalStateException("Cover import failed")
        }
      val newEditionId =
        libraryRepository.addEdition(
          workId = workId,
          publisherOrNote = publisherOrNote,
          publicationYear = publicationYear,
          totalPages = totalPages,
          isbn = isbn,
          coverUri = importedPath,
          language = language,
          format = format,
          translator = translator,
          setAsPrimary = setAsPrimary,
          alsoCreateCopy = alsoCreateCopy,
          copyMediaType = copyMediaType,
          copyLabel = copyLabel,
        )
      focusedEditionId.value = newEditionId
      true
    }
  }

  fun updateEdition(
    edition: Edition,
    pickedCoverUri: Uri?,
    removeCover: Boolean,
    onResult: (Boolean) -> Unit = {},
  ) {
    runOperation(BookDetailOperation.EDIT_EDITION, onResult) {
      val finalCoverUri =
        when {
          pickedCoverUri != null ->
            coverStorageManager?.importCoverFromUri(pickedCoverUri)
              ?: throw IllegalStateException("Cover import failed")
          removeCover -> null
          else -> edition.coverUri
        }
      libraryRepository.updateEdition(edition.copy(coverUri = finalCoverUri))
      true
    }
  }

  fun setPrimaryEdition(editionId: Long) {
    runOperation(BookDetailOperation.PRIMARY_EDITION) {
      libraryRepository.setPrimaryEdition(workId, editionId)
      true
    }
  }

  fun deleteEdition(editionId: Long, onResult: (Boolean) -> Unit = {}) {
    runOperation(BookDetailOperation.DELETE_EDITION, onResult) {
      val deleted = libraryRepository.deleteEdition(workId, editionId)
      if (deleted && focusedEditionId.value == editionId) {
        focusedEditionId.value = null
      }
      deleted
    }
  }

  fun addCopy(
    editionId: Long,
    mediaType: CopyMediaType,
    label: String?,
    physicalFormat: String?,
    locationOrPlatform: String?,
    personalNote: String?,
    setAsActiveReadingCopy: Boolean,
    onResult: (Boolean) -> Unit = {},
  ) {
    runOperation(BookDetailOperation.ADD_COPY, onResult) {
      libraryRepository.addCopy(
        editionId = editionId,
        mediaType = mediaType,
        label = label,
        physicalFormat = physicalFormat,
        locationOrPlatform = locationOrPlatform,
        personalNote = personalNote,
        setAsActiveReadingCopy = setAsActiveReadingCopy,
      )
      true
    }
  }

  fun updateCopy(
    copy: BookCopy,
    setAsActiveReadingCopy: Boolean = false,
    onResult: (Boolean) -> Unit = {},
  ) {
    runOperation(BookDetailOperation.EDIT_COPY, onResult) {
      libraryRepository.updateCopy(copy)
      if (setAsActiveReadingCopy) {
        val currentSession =
          (uiState.value as? BookDetailUiState.Loaded)?.detail?.activeJourney?.session
        if (currentSession != null) {
          val journeyRepo = readingJourneyRepository
            ?: throw IllegalStateException("Journey repository unavailable")
          journeyRepo.switchActiveCopy(currentSession.id, copy.id)
        }
      }
      true
    }
  }

  fun deleteCopy(copyId: Long, onResult: (Boolean) -> Unit = {}) {
    runOperation(BookDetailOperation.DELETE_COPY, onResult) {
      libraryRepository.deleteCopy(copyId)
      true
    }
  }

  fun startJourney(
    copyId: Long?,
    notes: String? = null,
    onResult: (Boolean) -> Unit = {},
  ) {
    val journeyRepo = readingJourneyRepository
    if (journeyRepo == null) {
      operationError.value = BookDetailOperation.START_JOURNEY
      onResult(false)
      return
    }
    runOperation(BookDetailOperation.START_JOURNEY, onResult) {
      journeyRepo.startJourney(workId = workId, copyId = copyId, notes = notes)
      true
    }
  }

  fun startReread(
    copyId: Long?,
    notes: String? = null,
    onResult: (Boolean) -> Unit = {},
  ) {
    val journeyRepo = readingJourneyRepository
    if (journeyRepo == null) {
      operationError.value = BookDetailOperation.START_JOURNEY
      onResult(false)
      return
    }
    runOperation(BookDetailOperation.START_JOURNEY, onResult) {
      journeyRepo.startReread(workId = workId, copyId = copyId, notes = notes)
      true
    }
  }

  fun updateProgressByPage(
    sessionId: Long,
    page: Int,
    note: String? = null,
    markFinishedIfComplete: Boolean = true,
    onResult: (Boolean) -> Unit = {},
  ) {
    val journeyRepo = readingJourneyRepository
    if (journeyRepo == null) {
      operationError.value = BookDetailOperation.PROGRESS
      onResult(false)
      return
    }
    runOperation(BookDetailOperation.PROGRESS, onResult) {
      journeyRepo.updateProgressByPage(
        sessionId = sessionId,
        page = page,
        note = note,
        markFinishedIfComplete = markFinishedIfComplete,
      )
      true
    }
  }

  fun updateProgressByPercent(
    sessionId: Long,
    percent: Float,
    note: String? = null,
    markFinishedIfComplete: Boolean = true,
    onResult: (Boolean) -> Unit = {},
  ) {
    val journeyRepo = readingJourneyRepository
    if (journeyRepo == null) {
      operationError.value = BookDetailOperation.PROGRESS
      onResult(false)
      return
    }
    runOperation(BookDetailOperation.PROGRESS, onResult) {
      journeyRepo.updateProgressByPercent(
        sessionId = sessionId,
        percent = percent,
        note = note,
        markFinishedIfComplete = markFinishedIfComplete,
      )
      true
    }
  }

  fun pauseJourney(sessionId: Long) {
    val journeyRepo = readingJourneyRepository ?: return
    runOperation(BookDetailOperation.JOURNEY_CONTROL) {
      journeyRepo.pauseJourney(sessionId)
      true
    }
  }

  fun resumeJourney(sessionId: Long) {
    val journeyRepo = readingJourneyRepository ?: return
    runOperation(BookDetailOperation.JOURNEY_CONTROL) {
      journeyRepo.resumeJourney(sessionId)
      true
    }
  }

  fun completeJourney(sessionId: Long) {
    val journeyRepo = readingJourneyRepository ?: return
    runOperation(BookDetailOperation.JOURNEY_CONTROL) {
      journeyRepo.completeJourney(sessionId)
      true
    }
  }

  fun completeJourneyWithUndo(
    sessionId: Long,
    note: String? = null,
    onCompleted: (JourneyCompletionSnapshot) -> Unit,
    onResult: (Boolean) -> Unit = {},
  ) {
    val journeyRepo = readingJourneyRepository
    if (journeyRepo == null) {
      operationError.value = BookDetailOperation.PROGRESS
      onResult(false)
      return
    }
    var snapshot: JourneyCompletionSnapshot? = null
    runOperation(
      BookDetailOperation.PROGRESS,
      { success ->
        if (success) snapshot?.let(onCompleted)
        onResult(success)
      },
    ) {
      snapshot =
        journeyRepo.completeJourneyWithUndoSnapshot(sessionId = sessionId, note = note)
      snapshot != null
    }
  }

  fun restoreCompletion(snapshot: JourneyCompletionSnapshot) {
    val journeyRepo = readingJourneyRepository ?: return
    runOperation(BookDetailOperation.JOURNEY_CONTROL) {
      journeyRepo.restoreJourneyCompletion(snapshot)
      true
    }
  }

  fun abandonJourney(sessionId: Long) {
    val journeyRepo = readingJourneyRepository ?: return
    runOperation(BookDetailOperation.JOURNEY_CONTROL) {
      journeyRepo.abandonJourney(sessionId)
      true
    }
  }

  fun switchActiveCopy(sessionId: Long, copyId: Long) {
    val journeyRepo = readingJourneyRepository ?: return
    runOperation(BookDetailOperation.JOURNEY_CONTROL) {
      journeyRepo.switchActiveCopy(sessionId, copyId)
      true
    }
  }

  fun deleteBook(onResult: (Boolean) -> Unit = {}) {
    runOperation(
      BookDetailOperation.DELETE_BOOK,
      { success ->
        if (success) deleteCompleted.value = true
        onResult(success)
      },
    ) {
      val prefsRepo = preferencesRepository
      if (prefsRepo != null && prefsRepo.preferences.first().featuredBookId == workId) {
        prefsRepo.setFeaturedBookId(null)
      }
      libraryRepository.deleteBook(workId)
      true
    }
  }
}
