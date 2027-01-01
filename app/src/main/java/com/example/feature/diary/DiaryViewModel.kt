package com.example.feature.diary

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.data.repository.DiaryRepository
import com.example.core.data.repository.LibraryRepository
import com.example.core.model.CatalogBook
import com.example.core.model.DiaryEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
sealed interface DiaryUiState {
  @Immutable data object Loading : DiaryUiState

  @Immutable
  data class Loaded(
    val book: CatalogBook,
    val entries: List<DiaryEntry>,
    val isSaving: Boolean = false,
    val saveFailed: Boolean = false,
  ) : DiaryUiState

  @Immutable data object NotFound : DiaryUiState
}

class DiaryViewModel(
  private val workId: Long,
  private val diaryRepository: DiaryRepository,
  libraryRepository: LibraryRepository,
) : ViewModel() {

  private val isSaving = MutableStateFlow(false)
  private val saveFailed = MutableStateFlow(false)

  val uiState: StateFlow<DiaryUiState> =
    combine(
        libraryRepository.observeBook(workId),
        diaryRepository.observeEntriesForWork(workId),
        isSaving,
        saveFailed,
      ) { book, entries, saving, failed ->
        if (book == null) {
          DiaryUiState.NotFound
        } else {
          DiaryUiState.Loaded(
            book = book,
            entries = entries,
            isSaving = saving,
            saveFailed = failed,
          )
        }
      }
      .flowOn(Dispatchers.Default)
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DiaryUiState.Loading,
      )

  fun addEntry(content: String, onResult: (Boolean) -> Unit = {}) {
    if (content.isBlank() || isSaving.value) {
      onResult(false)
      return
    }
    isSaving.value = true
    saveFailed.value = false
    viewModelScope.launch {
      var success = false
      try {
        diaryRepository.addEntry(content = content, workId = workId)
        success = true
      } catch (e: CancellationException) {
        isSaving.value = false
        throw e
      } catch (_: Exception) {
        saveFailed.value = true
      } finally {
        isSaving.value = false
      }
      onResult(success)
    }
  }

  fun deleteEntry(entryId: Long) {
    if (isSaving.value) return
    isSaving.value = true
    saveFailed.value = false
    viewModelScope.launch {
      try {
        diaryRepository.deleteEntry(entryId)
      } catch (e: CancellationException) {
        isSaving.value = false
        throw e
      } catch (_: Exception) {
        saveFailed.value = true
      } finally {
        isSaving.value = false
      }
    }
  }
}
