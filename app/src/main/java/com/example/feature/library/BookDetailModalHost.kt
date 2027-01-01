package com.example.feature.library

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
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
) {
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
      onOpenWorkEdit = {
        modalState.showEditActionsSheet = false
        modalState.showWorkEditSheet = true
      },
      onCheckMetadataUpdates = {
        modalState.showEditActionsSheet = false
        actions.onCheckMetadataUpdates()
      },
      onToggleFeaturedOnHome = actions.onToggleFeaturedOnHome,
      onOpenEditionEdit = { edition ->
        modalState.showEditActionsSheet = false
        modalState.editingEdition = edition
      },
      onOpenEditCopy = { copy ->
        modalState.showEditActionsSheet = false
        modalState.editingCopy = copy
      },
      onOpenAddCopy = { edition ->
        modalState.showEditActionsSheet = false
        modalState.addingCopyForEditionId = edition.id
      },
      onSetPrimaryEdition = { editionId ->
        modalState.showEditActionsSheet = false
        actions.onSetPrimaryEdition(editionId)
      },
      onOpenAddEdition = {
        modalState.showEditActionsSheet = false
        modalState.showAddEditionSheet = true
      },
      onOpenComparison = {
        modalState.showEditActionsSheet = false
        modalState.showComparisonSheet = true
      },
      onRequestDeleteEdition = { edition ->
        modalState.showEditActionsSheet = false
        modalState.editionPendingDelete = edition
      },
      onRequestDeleteBook = {
        modalState.showEditActionsSheet = false
        modalState.showDeleteConfirmation = true
      },
    )
  }

  if (modalState.showWorkEditSheet) {
    WorkEditSheet(
      initialTitle = work.title,
      initialAuthor = work.author,
      initialOriginalTitle = work.originalTitle,
      onDismiss = { modalState.showWorkEditSheet = false },
      onSave = { newTitle, newAuthor ->
        actions.onUpdateWorkMetadata(newTitle, newAuthor)
        modalState.showWorkEditSheet = false
      },
      onSaveWithOriginalTitle = { newTitle, newAuthor, newOriginalTitle ->
        val prevOrig = work.originalTitle?.trim()?.ifEmpty { null }
        val nextOrig = newOriginalTitle?.trim()?.ifEmpty { null }
        if (prevOrig != nextOrig) {
          actions.onUpdateWorkDetails(
            work.copy(
              title = newTitle,
              author = newAuthor,
              originalTitle = nextOrig,
            )
          )
        } else {
          actions.onUpdateWorkMetadata(newTitle, newAuthor)
        }
        modalState.showWorkEditSheet = false
      },
    )
  }

  if (modalState.showAddEditionSheet) {
    EditionEditorSheet(
      workTitle = work.title,
      workAuthor = work.author,
      initialEdition = null,
      onDismiss = { modalState.showAddEditionSheet = false },
      onSave = { submission ->
        actions.onAddEdition(submission)
        modalState.showAddEditionSheet = false
      },
    )
  }

  modalState.editingEdition?.let { targetEdition ->
    EditionEditorSheet(
      workTitle = work.title,
      workAuthor = work.author,
      initialEdition = targetEdition,
      onDismiss = { modalState.editingEdition = null },
      onSave = { submission ->
        actions.onUpdateEdition(
          targetEdition.copy(
            publisherOrNote = submission.publisherOrNote,
            publicationYear = submission.publicationYear,
            totalPages = submission.totalPages,
            isbn = submission.isbn,
            language = submission.language,
            format = submission.format,
            translator = submission.translator,
            isPrimary = submission.isPrimary,
          ),
          submission.pickedCoverUri,
          submission.removeCover,
        )
        modalState.editingEdition = null
      },
    )
  }

  modalState.addingCopyForEditionId?.let { editionId ->
    CopyEditorSheet(
      initialCopy = null,
      hasActiveJourney = activeJourney != null,
      isCurrentlyActiveCopy = false,
      onDismiss = { modalState.addingCopyForEditionId = null },
      onSave = { submission ->
        actions.onAddCopy(editionId, submission)
        modalState.addingCopyForEditionId = null
      },
    )
  }

  modalState.editingCopy?.let { targetCopy ->
    val isCurrentlyActive = activeJourney?.copy?.id == targetCopy.id
    CopyEditorSheet(
      initialCopy = targetCopy,
      hasActiveJourney = activeJourney != null,
      isCurrentlyActiveCopy = isCurrentlyActive,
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
        )
        modalState.editingCopy = null
      },
      onDeleteCopy = {
        actions.onDeleteCopy(targetCopy.id)
        modalState.editingCopy = null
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
      bookTitle = work.title,
      initialPage = activeJourney.session.currentPage,
      totalPages = totalPages,
      initialPercent = activeJourney.session.progressPercent,
      onDismiss = { modalState.showQuickProgressSheet = false },
      onSavePage = { page, note ->
        actions.onUpdateProgressByPage(activeJourney.session.id, page, note)
        modalState.showQuickProgressSheet = false
        actions.onProgressUpdated()
      },
      onSavePercent = { percent, note ->
        actions.onUpdateProgressByPercent(activeJourney.session.id, percent, note)
        modalState.showQuickProgressSheet = false
        actions.onProgressUpdated()
      },
      onMarkFinished = { note ->
        actions.onCompleteJourneyWithUndo(activeJourney.session.id, note)
        modalState.showQuickProgressSheet = false
      },
    )
  }

  modalState.startJourneyMode?.let { mode ->
    if (editions.size < 2) {
      modalState.startJourneyMode = null
    } else {
      StartReadingJourneySheet(
        mode = mode,
        editions = editions,
        preferredEditionId = focusedEdition?.id,
        onDismiss = { modalState.startJourneyMode = null },
        onStart = { copyId, note ->
          if (mode == StartJourneyMode.REREAD) {
            actions.onStartReread(copyId, note)
          } else {
            actions.onStartJourney(copyId, note)
          }
          modalState.startJourneyMode = null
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
            actions.onDeleteEdition(target.id)
            modalState.editionPendingDelete = null
          },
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

  if (modalState.showDeleteConfirmation) {
    AlertDialog(
      onDismissRequest = { modalState.showDeleteConfirmation = false },
      shape = MaterialTheme.shapes.large,
      containerColor = MaterialTheme.colorScheme.surface,
      title = {
        Text(
          text = stringResource(R.string.book_delete_confirm_title),
          style = MaterialTheme.typography.headlineSmall,
        )
      },
      text = {
        Text(
          text = stringResource(R.string.book_delete_confirm_message),
          style = DipeTheme.typography.uiBody,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            modalState.showDeleteConfirmation = false
            actions.onConfirmDelete()
          },
          modifier =
            Modifier.minimumInteractiveComponentSize().testTag("book_delete_confirm_button"),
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
          onClick = { modalState.showDeleteConfirmation = false },
          modifier =
            Modifier.minimumInteractiveComponentSize().testTag("book_delete_cancel_button"),
        ) {
          Text(
            text = stringResource(R.string.book_cancel_action),
            style = DipeTheme.typography.uiLabel,
          )
        }
      },
      modifier = Modifier.testTag("book_delete_confirm_dialog"),
    )
  }

  if (modalState.showSuggestionsSheet && detail.pendingSuggestions.isNotEmpty()) {
    MetadataSuggestionsSheet(
      suggestions = detail.pendingSuggestions,
      onAccept = actions.onAcceptSuggestion,
      onReject = actions.onRejectSuggestion,
      onDismiss = { modalState.showSuggestionsSheet = false },
    )
  }
}
