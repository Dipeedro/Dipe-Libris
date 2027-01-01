package com.example.feature.library

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.core.designsystem.components.editionFormatLabel
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.BookCopy
import com.example.core.model.BookDetailAggregate
import com.example.core.model.Edition
import com.example.core.model.ReadingStatus
import com.example.core.model.Work

@Immutable
internal data class BookDetailActions(
  val onToggleFavorite: (Boolean) -> Unit,
  val onUpdateStatus: (ReadingStatus) -> Unit,
  val onOpenDiary: () -> Unit,
  val onConfirmDelete: ((Boolean) -> Unit) -> Unit,
  val onNavigateBack: () -> Unit,
  val onSelectEdition: (Long) -> Unit,
  val onUpdateWorkMetadata: (title: String, author: String, originalTitle: String?, onResult: (Boolean) -> Unit) -> Unit,
  val onAddEdition: (EditionEditorSubmission, (Boolean) -> Unit) -> Unit,
  val onUpdateEdition: (edition: Edition, pickedCoverUri: Uri?, removeCover: Boolean, onResult: (Boolean) -> Unit) -> Unit,
  val onSetPrimaryEdition: (Long) -> Unit,
  val onDeleteEdition: (Long, (Boolean) -> Unit) -> Unit,
  val onAddCopy: (editionId: Long, CopyEditorSubmission, (Boolean) -> Unit) -> Unit,
  val onUpdateCopy: (BookCopy, setAsActiveReadingCopy: Boolean, onResult: (Boolean) -> Unit) -> Unit,
  val onDeleteCopy: (Long, (Boolean) -> Unit) -> Unit,
  val onStartJourney: (copyId: Long?, note: String?, onResult: (Boolean) -> Unit) -> Unit,
  val onStartReread: (copyId: Long?, note: String?, onResult: (Boolean) -> Unit) -> Unit,
  val onUpdateProgressByPage: (sessionId: Long, page: Int, note: String?, onResult: (Boolean) -> Unit) -> Unit,
  val onUpdateProgressByPercent: (sessionId: Long, percent: Float, note: String?, onResult: (Boolean) -> Unit) -> Unit,
  val onPauseJourney: (Long) -> Unit,
  val onResumeJourney: (Long) -> Unit,
  val onCompleteJourney: (Long) -> Unit,
  val onCompleteJourneyWithUndo: (sessionId: Long, note: String?, onResult: (Boolean) -> Unit) -> Unit,
  val onProgressUpdated: () -> Unit,
  val onSwitchActiveCopy: (sessionId: Long, copyId: Long) -> Unit,
  val onCheckMetadataUpdates: () -> Unit,
  val onAcceptSuggestion: (Long) -> Unit,
  val onRejectSuggestion: (Long) -> Unit,
  val onUpdateWorkDetails: (Work, (Boolean) -> Unit) -> Unit,
  val onToggleFeaturedOnHome: (Boolean) -> Unit = {},
)

/**
 * How the primary reading button frames starting a journey, by book state:
 * first read, continuing/resuming, a reread after finishing, or coming back
 * to an abandoned book. Only [REREAD] uses the reread action; the others
 * start (or resume) a journey through the regular start action.
 */
internal enum class StartJourneyMode {
  START,
  CONTINUE,
  RESUME,
  REREAD,
  RETURN,
}

@Stable
internal class BookDetailModalState {
  var editionPendingDelete by mutableStateOf<Edition?>(null)
  var showWorkEditSheet by mutableStateOf(false)
  var showAddEditionSheet by mutableStateOf(false)
  var editingEdition by mutableStateOf<Edition?>(null)
  var addingCopyForEditionId by mutableStateOf<Long?>(null)
  var editingCopy by mutableStateOf<BookCopy?>(null)
  var showQuickProgressSheet by mutableStateOf(false)
  var startJourneyMode by mutableStateOf<StartJourneyMode?>(null)
  var showComparisonSheet by mutableStateOf(false)
  var showEditActionsSheet by mutableStateOf(false)
  var showSuggestionsSheet by mutableStateOf(false)

  fun dismissAll() {
    editionPendingDelete = null
    showWorkEditSheet = false
    showAddEditionSheet = false
    editingEdition = null
    addingCopyForEditionId = null
    editingCopy = null
    showQuickProgressSheet = false
    startJourneyMode = null
    showComparisonSheet = false
    showEditActionsSheet = false
    showSuggestionsSheet = false
  }

  fun openEditActions() { dismissAll(); showEditActionsSheet = true }
  fun openWorkEdit() { dismissAll(); showWorkEditSheet = true }
  fun openAddEdition() { dismissAll(); showAddEditionSheet = true }
  fun openEditionEdit(edition: Edition) { dismissAll(); editingEdition = edition }
  fun openAddCopy(editionId: Long) { dismissAll(); addingCopyForEditionId = editionId }
  fun openCopyEdit(copy: BookCopy) { dismissAll(); editingCopy = copy }
  fun openQuickProgress() { dismissAll(); showQuickProgressSheet = true }
  fun openStartJourney(mode: StartJourneyMode) { dismissAll(); startJourneyMode = mode }
  fun openComparison() { dismissAll(); showComparisonSheet = true }
  fun openSuggestions() { dismissAll(); showSuggestionsSheet = true }
  fun requestDeleteEdition(edition: Edition) { dismissAll(); editionPendingDelete = edition }

  /**
   * Drops flags whose target no longer exists, so a sheet can never reopen
   * by itself when its condition becomes true again later. A sheet whose
   * write is in flight is left alone: its draft is still being saved.
   */
  fun reconcile(
    detail: BookDetailAggregate,
    pendingOperations: Set<BookDetailOperation> = emptySet(),
  ) {
    if (detail.activeJourney == null &&
      BookDetailOperation.PROGRESS !in pendingOperations
    ) {
      showQuickProgressSheet = false
    }
    if (detail.editions.size < 2) {
      showComparisonSheet = false
      if (BookDetailOperation.START_JOURNEY !in pendingOperations) {
        startJourneyMode = null
      }
    }
    if (detail.pendingSuggestions.isEmpty() &&
      BookDetailOperation.SUGGESTION !in pendingOperations
    ) {
      showSuggestionsSheet = false
    }
    if (editingEdition != null &&
      detail.editions.none { it.edition.id == editingEdition?.id } &&
      BookDetailOperation.EDIT_EDITION !in pendingOperations
    ) {
      editingEdition = null
    }
    if (addingCopyForEditionId != null &&
      detail.editions.none { it.edition.id == addingCopyForEditionId } &&
      BookDetailOperation.ADD_COPY !in pendingOperations
    ) {
      addingCopyForEditionId = null
    }
    if (editionPendingDelete != null &&
      detail.editions.none { it.edition.id == editionPendingDelete?.id } &&
      BookDetailOperation.DELETE_EDITION !in pendingOperations
    ) {
      editionPendingDelete = null
    }
    if (editingCopy != null &&
      detail.editions.flatMap { it.copies }.none { it.id == editingCopy?.id } &&
      BookDetailOperation.EDIT_COPY !in pendingOperations &&
      BookDetailOperation.DELETE_COPY !in pendingOperations
    ) {
      editingCopy = null
    }
  }
}

@Composable
internal fun rememberBookDetailModalState(): BookDetailModalState =
  remember { BookDetailModalState() }

@Immutable
internal data class BookDetailHeroMetadata(
  val pagesDisplay: String,
  val yearDisplay: String,
  val editionDisplay: String,
  val secondaryMetaLine: String,
)

@Composable
internal fun rememberBookDetailHeroMetadata(
  focusedEdition: Edition?,
  language: AppLanguage,
  unspecifiedLabel: String,
): BookDetailHeroMetadata {
  val pagesDisplay =
    remember(focusedEdition?.totalPages, language, unspecifiedLabel) {
      focusedEdition?.totalPages?.let { LocaleManager.formatInteger(it, language) } ?: unspecifiedLabel
    }
  val yearDisplay =
    remember(focusedEdition?.publicationYear, unspecifiedLabel) {
      focusedEdition?.publicationYear?.toString() ?: unspecifiedLabel
    }
  val editionDisplay =
    remember(focusedEdition?.publisherOrNote, unspecifiedLabel) {
      publisherDisplayName(focusedEdition?.publisherOrNote) ?: unspecifiedLabel
    }
  val seriesDisplay =
    remember(focusedEdition?.seriesName, focusedEdition?.seriesVolume) {
      focusedEdition?.seriesName?.takeIf { it.isNotBlank() }?.let { series ->
        val vol = focusedEdition.seriesVolume?.takeIf { it.isNotBlank() }
        if (vol != null) "$series #$vol" else series
      }
    }
  val formatLabel = focusedEdition?.format?.let { editionFormatLabel(it) }
  val secondaryMetaLine =
    remember(focusedEdition, formatLabel, seriesDisplay) {
      listOfNotNull(
          focusedEdition?.editionLabel?.takeIf { it.isNotBlank() },
          formatLabel,
          focusedEdition?.language?.takeIf { it.isNotBlank() },
          focusedEdition?.translator?.takeIf { it.isNotBlank() },
          seriesDisplay,
          (focusedEdition?.isbn13 ?: focusedEdition?.isbn)?.takeIf { it.isNotBlank() }?.let { "ISBN $it" },
        )
        .joinToString(" · ")
    }
  return BookDetailHeroMetadata(
    pagesDisplay = pagesDisplay,
    yearDisplay = yearDisplay,
    editionDisplay = editionDisplay,
    secondaryMetaLine = secondaryMetaLine,
  )
}
