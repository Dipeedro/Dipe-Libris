package com.example.feature.library

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.example.R
import com.example.core.designsystem.DipeTheme
import com.example.core.model.BookDetailAggregate
import com.example.core.model.Edition
import com.example.core.model.ReadingProgressMath

@Composable
internal fun BookDetailModalHost(
  detail: BookDetailAggregate,
  focusedEdition: Edition?,
  modalState: BookDetailModalState,
  actions: BookDetailActions,
  onSelectAndScrollToEdition: (Long) -> Unit,
  isCheckingUpdates: Boolean = false,
  isFeaturedOnHome: Boolean = false,
  isDeleting: Boolean = false,
  pendingOperations: Set<BookDetailOperation> = emptySet(),
  operationError: BookDetailOperation? = null,
  onDismissOperationError: () -> Unit = {},
) {
  LaunchedEffect(detail, pendingOperations) {
    modalState.reconcile(detail, pendingOperations)
  }
  val sheetOperation =
    when {
      modalState.showWorkEditSheet -> BookDetailOperation.WORK_EDIT
      modalState.showAddEditionSheet -> BookDetailOperation.ADD_EDITION
      modalState.editingEdition != null -> BookDetailOperation.EDIT_EDITION
      modalState.addingCopyForEditionId != null -> BookDetailOperation.ADD_COPY
      modalState.editingCopy != null ->
        if (BookDetailOperation.DELETE_COPY in pendingOperations) {
          BookDetailOperation.DELETE_COPY
        } else {
          BookDetailOperation.EDIT_COPY
        }
      modalState.showQuickProgressSheet -> BookDetailOperation.PROGRESS
      modalState.startJourneyMode != null -> BookDetailOperation.START_JOURNEY
      modalState.editionPendingDelete != null -> BookDetailOperation.DELETE_EDITION
      modalState.showSuggestionsSheet -> BookDetailOperation.SUGGESTION
      modalState.showEditActionsSheet -> BookDetailOperation.DELETE_BOOK
      else -> null
    }
  val work = detail.work
  val editions = detail.editions
  val activeJourney = detail.activeJourney

  if (modalState.showEditActionsSheet) {
    val focusedEditionCopies =
      editions.firstOrNull { it.edition.id == focusedEdition?.id }?.copies.orEmpty()
    BookDetailEditSheet(
      editions = editions,
      focusedEdition = focusedEdition,
      workTitle = work.title,
      workAuthor = work.author,
      focusedEditionCopies = focusedEditionCopies,
      activeReadingCopyId = activeJourney?.copy?.id,
      isCheckingUpdates = isCheckingUpdates,
      isFeaturedOnHome = isFeaturedOnHome,
      isDeleting = isDeleting,
      onDismiss = { modalState.showEditActionsSheet = false },
      onOpenWorkEdit = { modalState.openWorkEdit() },
      onCheckMetadataUpdates = {
        modalState.dismissAll()
        actions.onCheckMetadataUpdates()
      },
      onToggleFeaturedOnHome = actions.onToggleFeaturedOnHome,
      onOpenEditionEdit = { edition -> modalState.openEditionEdit(edition) },
      onOpenEditCopy = { copy -> modalState.openCopyEdit(copy) },
      onOpenAddCopy = { edition -> modalState.openAddCopy(edition.id) },
      onSetPrimaryEdition = { editionId ->
        modalState.dismissAll()
        actions.onSetPrimaryEdition(editionId)
      },
      onOpenAddEdition = { modalState.openAddEdition() },
      onOpenComparison = { modalState.openComparison() },
      onRequestDeleteEdition = { edition -> modalState.requestDeleteEdition(edition) },
      onConfirmDeleteBook = {
        // Keep the sheet mounted while deleting: pending and error stay
        // visible, and navigation pops this entry only after success.
        actions.onConfirmDelete { success ->
          if (success) modalState.dismissAll()
        }
      },
    )
  }

  if (modalState.showWorkEditSheet) {
    WorkEditSheet(
      initialTitle = work.title,
      initialAuthor = work.author,
      initialOriginalTitle = work.originalTitle,
      isSaving = BookDetailOperation.WORK_EDIT in pendingOperations,
      onDismiss = { modalState.showWorkEditSheet = false },
      onSave = { newTitle, newAuthor ->
        actions.onUpdateWorkMetadata(newTitle, newAuthor, work.originalTitle) { success ->
          if (success) modalState.showWorkEditSheet = false
        }
      },
      onSaveWithOriginalTitle = { newTitle, newAuthor, newOriginalTitle ->
        actions.onUpdateWorkMetadata(
          newTitle,
          newAuthor,
          newOriginalTitle?.trim()?.ifEmpty { null },
        ) { success ->
          if (success) modalState.showWorkEditSheet = false
        }
      },
    )
  }

  if (modalState.showAddEditionSheet) {
    EditionEditorSheet(
      workTitle = work.title,
      workAuthor = work.author,
      initialEdition = null,
      isSaving = BookDetailOperation.ADD_EDITION in pendingOperations,
      onDismiss = { modalState.showAddEditionSheet = false },
      onSave = { submission ->
        actions.onAddEdition(submission) { success ->
          if (success) modalState.showAddEditionSheet = false
        }
      },
    )
  }

  modalState.editingEdition?.let { targetEdition ->
    EditionEditorSheet(
      workTitle = work.title,
      workAuthor = work.author,
      initialEdition = targetEdition,
      isSaving = BookDetailOperation.EDIT_EDITION in pendingOperations,
      onDismiss = { modalState.editingEdition = null },
      onSave = { submission ->
        actions.onUpdateEdition(
          targetEdition.copy(
            publisherOrNote = submission.publisherOrNote,
            publicationYear = submission.publicationYear,
            totalPages = submission.totalPages,
            // The submitted ISBN replaces the split fields instead of
            // coexisting with them, so editing or clearing it sticks.
            isbn = submission.isbn,
            isbn10 = null,
            isbn13 = null,
            language = submission.language,
            format = submission.format,
            translator = submission.translator,
            isPrimary = submission.isPrimary,
          ),
          submission.pickedCoverUri,
          submission.removeCover,
        ) { success ->
          if (success) modalState.editingEdition = null
        }
      },
    )
  }

  modalState.addingCopyForEditionId?.let { editionId ->
    CopyEditorSheet(
      initialCopy = null,
      hasActiveJourney = activeJourney != null,
      isCurrentlyActiveCopy = false,
      isSaving = BookDetailOperation.ADD_COPY in pendingOperations,
      onDismiss = { modalState.addingCopyForEditionId = null },
      onSave = { submission ->
        actions.onAddCopy(editionId, submission) { success ->
          if (success) modalState.addingCopyForEditionId = null
        }
      },
    )
  }

  modalState.editingCopy?.let { targetCopy ->
    val isCurrentlyActive = activeJourney?.copy?.id == targetCopy.id
    CopyEditorSheet(
      initialCopy = targetCopy,
      hasActiveJourney = activeJourney != null,
      isCurrentlyActiveCopy = isCurrentlyActive,
      isSaving =
        BookDetailOperation.EDIT_COPY in pendingOperations ||
          BookDetailOperation.DELETE_COPY in pendingOperations,
      onDismiss = { modalState.editingCopy = null },
      onSave = { submission ->
        actions.onUpdateCopy(
          targetCopy.copy(
            mediaType = submission.mediaType,
            label = submission.label,
            physicalFormat = submission.physicalFormat,
            locationOrPlatform = submission.locationOrPlatform,
            personalNote = submission.personalNote,
            condition = submission.condition,
            acquisitionOrigin = submission.acquisitionOrigin,
            customCopyCode = submission.customCopyCode,
            pricePaidMinorUnits = submission.pricePaidMinorUnits,
            currencyCode = submission.currencyCode,
          ),
          submission.setAsActiveReadingCopy,
        ) { success ->
          if (success) modalState.editingCopy = null
        }
      },
      onDeleteCopy = {
        actions.onDeleteCopy(targetCopy.id) { success ->
          if (success) modalState.editingCopy = null
        }
      },
    )
  }

  if (modalState.showQuickProgressSheet && activeJourney != null) {
    val totalPages =
      ReadingProgressMath.effectiveTotalPages(
        activeJourney.edition?.totalPages,
        activeJourney.session.totalPagesSnapshot,
      )
    QuickProgressSheet(
      isSaving = BookDetailOperation.PROGRESS in pendingOperations,
      bookTitle = work.title,
      initialPage = activeJourney.session.currentPage,
      totalPages = totalPages,
      initialPercent = activeJourney.session.progressPercent,
      onDismiss = { modalState.showQuickProgressSheet = false },
      onSavePage = { page, note ->
        actions.onUpdateProgressByPage(activeJourney.session.id, page, note) { success ->
          if (success) {
            modalState.showQuickProgressSheet = false
            actions.onProgressUpdated()
          }
        }
      },
      onSavePercent = { percent, note ->
        actions.onUpdateProgressByPercent(activeJourney.session.id, percent, note) { success ->
          if (success) {
            modalState.showQuickProgressSheet = false
            actions.onProgressUpdated()
          }
        }
      },
      onMarkFinished = { note ->
        actions.onCompleteJourneyWithUndo(activeJourney.session.id, note) { success ->
          if (success) modalState.showQuickProgressSheet = false
        }
      },
    )
  }

  modalState.startJourneyMode?.let { mode ->
    if (editions.size >= 2) {
      StartReadingJourneySheet(
        isSaving = BookDetailOperation.START_JOURNEY in pendingOperations,
        mode = mode,
        editions = editions,
        preferredEditionId = focusedEdition?.id,
        onDismiss = { modalState.startJourneyMode = null },
        onStart = { copyId, note ->
          val onResult: (Boolean) -> Unit = { success ->
            if (success) modalState.startJourneyMode = null
          }
          if (mode == StartJourneyMode.REREAD) {
            actions.onStartReread(copyId, note, onResult)
          } else {
            actions.onStartJourney(copyId, note, onResult)
          }
        },
      )
    }
  }

  if (modalState.showComparisonSheet && editions.size >= 2) {
    EditionComparisonSheet(
      workTitle = work.title,
      workAuthor = work.author,
      editions = editions,
      onSelectEdition = onSelectAndScrollToEdition,
      onDismiss = { modalState.showComparisonSheet = false },
    )
  }

  modalState.editionPendingDelete?.let { target ->
    AlertDialog(
      onDismissRequest = { modalState.editionPendingDelete = null },
      shape = MaterialTheme.shapes.large,
      containerColor = MaterialTheme.colorScheme.surface,
      title = {
        Text(
          text = stringResource(R.string.book_detail_delete_edition_confirm_title),
          style = MaterialTheme.typography.headlineSmall,
        )
      },
      text = {
        Text(
          text =
          stringResource(
            R.string.book_detail_delete_edition_confirm_message_named,
            editionIdentityLabel(target),
          ),
          style = DipeTheme.typography.uiBody,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            actions.onDeleteEdition(target.id) { success ->
              if (success) modalState.editionPendingDelete = null
            }
          },
          enabled = BookDetailOperation.DELETE_EDITION !in pendingOperations,
          modifier =
            Modifier.minimumInteractiveComponentSize()
              .testTag("edition_delete_confirm_button"),
        ) {
          Text(
            text = stringResource(R.string.book_delete_confirm_action),
            style = DipeTheme.typography.uiLabel,
            color = MaterialTheme.colorScheme.error,
          )
        }
      },
      dismissButton = {
        TextButton(
          onClick = { modalState.editionPendingDelete = null },
          modifier = Modifier.minimumInteractiveComponentSize(),
        ) {
          Text(
            text = stringResource(R.string.book_cancel_action),
            style = DipeTheme.typography.uiLabel,
          )
        }
      },
    )
  }

  if (modalState.showSuggestionsSheet && detail.pendingSuggestions.isNotEmpty()) {
    MetadataSuggestionsSheet(
      isSaving = BookDetailOperation.SUGGESTION in pendingOperations,
      suggestions = detail.pendingSuggestions,
      onAccept = actions.onAcceptSuggestion,
      onReject = actions.onRejectSuggestion,
      onDismiss = { modalState.showSuggestionsSheet = false },
    )
  }
  val bannerOperation =
    operationError?.takeIf { it != sheetOperation } ?: sheetOperation?.takeIf {
      it in pendingOperations || it == operationError
    }
  if (bannerOperation != null) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
      Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 6.dp,
        modifier =
          Modifier.padding(horizontal = 24.dp, vertical = 24.dp)
            .testTag(
              if (bannerOperation == operationError) {
                "book_detail_operation_error"
              } else {
                "book_detail_operation_pending"
              }
            ),
      ) {
        TextButton(
          onClick = onDismissOperationError,
          enabled = bannerOperation == operationError,
          modifier = Modifier.minimumInteractiveComponentSize(),
        ) {
          Text(
            text =
              stringResource(
                if (bannerOperation == operationError) {
                  R.string.book_detail_operation_failed
                } else {
                  R.string.book_detail_operation_saving
                }
              ),
            style = DipeTheme.typography.uiLabel,
            color =
              if (bannerOperation == operationError) {
                MaterialTheme.colorScheme.error
              } else {
                MaterialTheme.colorScheme.onSurfaceVariant
              },
          )
        }
      }
    }
  }
}
