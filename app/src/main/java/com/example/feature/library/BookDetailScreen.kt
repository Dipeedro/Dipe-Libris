package com.example.feature.library

import android.app.Activity
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.WindowWidthClass
import com.example.core.designsystem.components.EditorialEmptyState
import com.example.core.designsystem.components.EditorialSectionHeader
import com.example.core.designsystem.components.EditorialSubscreenTopBar
import com.example.core.localization.LocalAppLanguage
import com.example.core.model.BookCopy
import com.example.core.model.Edition
import com.example.core.model.EditionWithBookCopies
import com.example.core.model.ReadingStatus
import com.example.core.model.Work
import com.example.core.sensory.SensoryEvent
import com.example.core.sensory.rememberSensoryDispatcher
import kotlinx.coroutines.launch

@Composable
fun BookDetailScreen(
  uiState: BookDetailUiState,
  widthClass: WindowWidthClass,
  onToggleFavorite: (Boolean) -> Unit,
  onUpdateStatus: (ReadingStatus) -> Unit,
  onOpenDiary: () -> Unit,
  onConfirmDelete: () -> Unit,
  onNavigateBack: () -> Unit,
  modifier: Modifier = Modifier,
  onSelectEdition: (Long) -> Unit = {},
  onUpdateWorkMetadata: (title: String, author: String) -> Unit = { _, _ -> },
  onAddEdition: (EditionEditorSubmission) -> Unit = {},
  onUpdateEdition: (edition: Edition, pickedCoverUri: Uri?, removeCover: Boolean) -> Unit = { _, _, _ -> },
  onSetPrimaryEdition: (Long) -> Unit = {},
  onDeleteEdition: (Long) -> Unit = {},
  onAddCopy: (editionId: Long, CopyEditorSubmission) -> Unit = { _, _ -> },
  onUpdateCopy: (BookCopy, setAsActiveReadingCopy: Boolean) -> Unit = { _, _ -> },
  onDeleteCopy: (Long) -> Unit = {},
  onStartJourney: (copyId: Long?, note: String?) -> Unit = { _, _ -> },
  onStartReread: (copyId: Long?, note: String?) -> Unit = { _, _ -> },
  onUpdateProgressByPage: (sessionId: Long, page: Int, note: String?) -> Unit = { _, _, _ -> },
  onUpdateProgressByPercent: (sessionId: Long, percent: Float, note: String?) -> Unit = { _, _, _ -> },
  onPauseJourney: (Long) -> Unit = {},
  onResumeJourney: (Long) -> Unit = {},
  onCompleteJourney: (Long) -> Unit = {},
  onCompleteJourneyWithUndo: (sessionId: Long, note: String?) -> Unit = { id, _ ->
    onCompleteJourney(id)
  },
  onProgressUpdated: () -> Unit = {},
  onSwitchActiveCopy: (sessionId: Long, copyId: Long) -> Unit = { _, _ -> },
  onCheckMetadataUpdates: () -> Unit = {},
  onAcceptSuggestion: (Long) -> Unit = {},
  onRejectSuggestion: (Long) -> Unit = {},
  onUpdateWorkDetails: (Work) -> Unit = {},
  onToggleFeaturedOnHome: (Boolean) -> Unit = {},
  topInsetPadding: Dp = 0.dp,
) {
  val view = LocalView.current
  if (!view.isInEditMode && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
    DisposableEffect(view) {
      val window = (view.context as? Activity)?.window
      @Suppress("DEPRECATION")
      val previousColor = window?.statusBarColor
      if (window != null) {
        @Suppress("DEPRECATION")
        window.statusBarColor = android.graphics.Color.TRANSPARENT
      }
      onDispose {
        if (window != null && previousColor != null) {
          @Suppress("DEPRECATION")
          window.statusBarColor = previousColor
        }
      }
    }
  }

  val language = LocalAppLanguage.current
  val resources = LocalContext.current.resources
  val sensory = rememberSensoryDispatcher()
  val horizontalPadding = DipeSpacing.horizontalMargin(widthClass)
  val scope = rememberCoroutineScope()
  val modalState = rememberBookDetailModalState()

  val actions =
    BookDetailActions(
      onToggleFavorite = onToggleFavorite,
      onUpdateStatus = onUpdateStatus,
      onOpenDiary = onOpenDiary,
      onConfirmDelete = onConfirmDelete,
      onNavigateBack = onNavigateBack,
      onSelectEdition = onSelectEdition,
      onUpdateWorkMetadata = onUpdateWorkMetadata,
      onAddEdition = onAddEdition,
      onUpdateEdition = onUpdateEdition,
      onSetPrimaryEdition = onSetPrimaryEdition,
      onDeleteEdition = onDeleteEdition,
      onAddCopy = onAddCopy,
      onUpdateCopy = onUpdateCopy,
      onDeleteCopy = onDeleteCopy,
      onStartJourney = onStartJourney,
      onStartReread = onStartReread,
      onUpdateProgressByPage = onUpdateProgressByPage,
      onUpdateProgressByPercent = onUpdateProgressByPercent,
      onPauseJourney = onPauseJourney,
      onResumeJourney = onResumeJourney,
      onCompleteJourney = onCompleteJourney,
      onCompleteJourneyWithUndo = onCompleteJourneyWithUndo,
      onProgressUpdated = onProgressUpdated,
      onSwitchActiveCopy = onSwitchActiveCopy,
      onCheckMetadataUpdates = onCheckMetadataUpdates,
      onAcceptSuggestion = onAcceptSuggestion,
      onRejectSuggestion = onRejectSuggestion,
      onUpdateWorkDetails = onUpdateWorkDetails,
      onToggleFeaturedOnHome = onToggleFeaturedOnHome,
    )

  when (uiState) {
    BookDetailUiState.Loading -> {
      BookDetailLoadingContent(
        horizontalPadding = horizontalPadding,
        topInsetPadding = topInsetPadding,
        onNavigateBack = onNavigateBack,
        modifier = modifier,
      )
    }

    BookDetailUiState.NotFound -> {
      BookDetailNotFoundContent(
        horizontalPadding = horizontalPadding,
        topInsetPadding = topInsetPadding,
        onNavigateBack = onNavigateBack,
        modifier = modifier,
      )
    }

    is BookDetailUiState.Loaded -> {
      val detail = uiState.detail
      val work = detail.work
      val editions = detail.editions
      val diaryNotes = uiState.diaryNotes
      val activeJourney = detail.activeJourney
      val focusedIndex =
        remember(editions, uiState.focusedEditionId) {
          editions.indexOfFirst { it.edition.id == uiState.focusedEditionId }.takeIf { it >= 0 } ?: 0
        }
      val focusedEditionWithCopies: EditionWithBookCopies? = editions.getOrNull(focusedIndex)
      val focusedEdition = focusedEditionWithCopies?.edition

      val lazyListState = rememberLazyListState()
      val heroVisible by remember {
        derivedStateOf { lazyListState.firstVisibleItemIndex == 0 }
      }
      val pagerState =
        rememberPagerState(
          initialPage = focusedIndex,
          pageCount = { editions.size.coerceAtLeast(1) },
        )

      LaunchedEffect(pagerState.settledPage, editions) {
        val settledEdition = editions.getOrNull(pagerState.settledPage)?.edition
        if (settledEdition != null && settledEdition.id != uiState.focusedEditionId) {
          sensory(SensoryEvent.EditionPaged)
          actions.onSelectEdition(settledEdition.id)
        }
      }

      LaunchedEffect(focusedIndex, editions.size, heroVisible) {
        if (heroVisible && editions.isNotEmpty() && pagerState.currentPage != focusedIndex) {
          pagerState.animateScrollToPage(focusedIndex)
        }
      }

      val scrollToEdition: (Long) -> Unit = { targetEditionId ->
        if (targetEditionId != uiState.focusedEditionId) {
          sensory(SensoryEvent.EditionPaged)
        }
        actions.onSelectEdition(targetEditionId)
        val targetIdx = editions.indexOfFirst { it.edition.id == targetEditionId }
        if (targetIdx >= 0) {
          scope.launch { pagerState.animateScrollToPage(targetIdx) }
        }
      }

      val heroMetadata =
        rememberBookDetailHeroMetadata(
          work = work,
          focusedEdition = focusedEdition,
          language = language,
          unspecifiedLabel = stringResource(R.string.book_detail_unspecified),
        )

        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
          LazyColumn(
            state = lazyListState,
            modifier =
              Modifier.widthIn(max = 820.dp).fillMaxSize().testTag("book_detail_lazy_column"),
            contentPadding = PaddingValues(bottom = DipeSpacing.xxl),
            verticalArrangement = Arrangement.spacedBy(DipeSpacing.xl),
          ) {
            item(key = "detail_hero", contentType = "hero") {
              BookDetailHeroSection(
                work = work,
                editions = editions,
                focusedEdition = focusedEdition,
                heroMetadata = heroMetadata,
                pagerState = pagerState,
                widthClass = widthClass,
                language = language,
                horizontalPadding = horizontalPadding,
                isCheckingUpdates = uiState.isCheckingUpdates,
                isFeaturedOnHome = uiState.isFeaturedOnHome,
                onNavigateBack = actions.onNavigateBack,
                onOpenWorkEdit = { modalState.showWorkEditSheet = true },
                onToggleFavorite = actions.onToggleFavorite,
                onOpenEditionEdit = { edition -> modalState.editingEdition = edition },
                onSetPrimaryEdition = actions.onSetPrimaryEdition,
                onOpenAddEdition = { modalState.showAddEditionSheet = true },
                onOpenComparison = { modalState.showComparisonSheet = true },
                onRequestDeleteEdition = { edition -> modalState.editionPendingDelete = edition },
                onCheckMetadataUpdates = actions.onCheckMetadataUpdates,
                onToggleFeaturedOnHome = actions.onToggleFeaturedOnHome,
                topInsetPadding = topInsetPadding,
              )
            }

            if (detail.pendingSuggestions.isNotEmpty()) {
              item(key = "detail_pending_suggestions", contentType = "suggestions_banner") {
                PendingSuggestionsBanner(
                  suggestionsCount = detail.pendingSuggestions.size,
                  onReviewSuggestions = { modalState.showSuggestionsSheet = true },
                  modifier = Modifier.padding(horizontal = horizontalPadding),
                )
              }
            }

            item(key = "detail_reading_journey", contentType = "reading_journey") {
              CurrentReadingJourneySection(
                activeJourney = activeJourney,
                hasPastJourneys = detail.journeys.isNotEmpty(),
                workStatus = work.status,
                focusedEditionId = focusedEdition?.id,
                language = language,
                onOpenProgress = { modalState.showQuickProgressSheet = true },
                onStartReading = { modalState.startJourneyModeIsReread = false },
                onStartReread = { modalState.startJourneyModeIsReread = true },
                onPause = { activeJourney?.let { actions.onPauseJourney(it.session.id) } },
                onResume = { activeJourney?.let { actions.onResumeJourney(it.session.id) } },
                onFinish = { activeJourney?.let { actions.onCompleteJourney(it.session.id) } },
                onJumpToReadingEdition = scrollToEdition,
                modifier = Modifier.padding(horizontal = horizontalPadding),
              )
            }

            item(key = "detail_status", contentType = "status_selector") {
              ReadingStatusSection(
                currentStatus = work.status,
                onUpdateStatus = actions.onUpdateStatus,
                modifier = Modifier.padding(horizontal = horizontalPadding),
              )
            }

            if (focusedEdition != null) {
              item(key = "detail_copies", contentType = "copies_section") {
                EditionCopiesSection(
                  copies = focusedEditionWithCopies.copies,
                  activeJourney = activeJourney,
                  onAddCopy = { modalState.addingCopyForEditionId = focusedEdition.id },
                  onEditCopy = { copy -> modalState.editingCopy = copy },
                  onSwitchToCopy = actions.onSwitchActiveCopy,
                  modifier = Modifier.padding(horizontal = horizontalPadding),
                )
              }
            }

            if (!work.activeSynopsis.isNullOrBlank()) {
              item(key = "detail_synopsis", contentType = "synopsis_section") {
                WorkSynopsisSection(
                  synopsis = work.activeSynopsis,
                  modifier = Modifier.padding(horizontal = horizontalPadding),
                )
              }
            }

            if (detail.contributors.isNotEmpty()) {
              item(key = "detail_contributors", contentType = "contributors_section") {
                WorkContributorsSection(
                  contributors = detail.contributors,
                  modifier = Modifier.padding(horizontal = horizontalPadding),
                )
              }
            }

            item(key = "detail_notes_header", contentType = "section_header") {
              EditorialSectionHeader(
                title = stringResource(R.string.book_detail_notes_section),
                modifier = Modifier.padding(horizontal = horizontalPadding),
              )
            }

            if (diaryNotes.isEmpty()) {
              item(key = "detail_no_notes", contentType = "empty_notes") {
                Text(
                  text = stringResource(R.string.book_detail_no_notes),
                  style = DipeTheme.typography.uiBody,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(horizontal = horizontalPadding),
                )
              }
            } else {
              val previewNotes = diaryNotes.take(3)
              items(
                items = previewNotes,
                key = { it.id },
                contentType = { "detail_note" },
              ) { note ->
                DiaryNotePreviewCard(
                  note = note,
                  language = language,
                  modifier = Modifier.padding(horizontal = horizontalPadding),
                )
              }
            }

            item(key = "detail_open_diary_action", contentType = "diary_action") {
              OpenDiaryActionButton(
                onOpenDiary = actions.onOpenDiary,
                modifier = Modifier.padding(horizontal = horizontalPadding),
              )
            }

            item(key = "detail_history", contentType = "reading_history") {
              ReadingHistorySection(
                journeys = detail.journeys,
                language = language,
                resources = resources,
                modifier = Modifier.padding(horizontal = horizontalPadding),
              )
            }

            item(key = "detail_delete", contentType = "delete_action") {
              DeleteBookSection(
                isDeleting = uiState.isDeleting,
                onRequestDelete = { modalState.showDeleteConfirmation = true },
                modifier = Modifier.padding(horizontal = horizontalPadding),
              )
            }
          }
        }

      BookDetailModalHost(
        detail = detail,
        focusedEdition = focusedEdition,
        modalState = modalState,
        actions = actions,
        onSelectAndScrollToEdition = scrollToEdition,
      )
    }
  }
}

@Composable
private fun BookDetailLoadingContent(
  horizontalPadding: Dp,
  topInsetPadding: Dp,
  onNavigateBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    Column(
      modifier =
        Modifier.widthIn(max = 820.dp)
          .fillMaxSize()
          .padding(
            start = horizontalPadding,
            top = topInsetPadding + DipeSpacing.md,
            end = horizontalPadding,
            bottom = DipeSpacing.md,
          ),
    ) {
      EditorialSubscreenTopBar(
        title = null,
        backButtonTag = "book_detail_back_button",
        onNavigateBack = onNavigateBack,
        floatingButtonChrome = true,
      )
      Box(
        modifier = Modifier.fillMaxSize().testTag("book_detail_loading"),
        contentAlignment = Alignment.Center,
      ) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(DipeSpacing.md),
        ) {
          CircularProgressIndicator(strokeWidth = 2.dp)
          Text(
            text = stringResource(R.string.book_detail_loading),
            style = DipeTheme.typography.uiBody,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
private fun BookDetailNotFoundContent(
  horizontalPadding: Dp,
  topInsetPadding: Dp,
  onNavigateBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    Column(
      modifier =
        Modifier.widthIn(max = 820.dp)
          .fillMaxSize()
          .padding(
            start = horizontalPadding,
            top = topInsetPadding + DipeSpacing.md,
            end = horizontalPadding,
            bottom = DipeSpacing.md,
          ),
      verticalArrangement = Arrangement.spacedBy(DipeSpacing.lg),
    ) {
      EditorialSubscreenTopBar(
        title = null,
        backButtonTag = "book_detail_back_button",
        onNavigateBack = onNavigateBack,
        floatingButtonChrome = true,
      )
      EditorialEmptyState(
        icon = Icons.AutoMirrored.Outlined.LibraryBooks,
        title = stringResource(R.string.book_detail_not_found_title),
        body = stringResource(R.string.book_detail_not_found_body),
        actionLabel = stringResource(R.string.book_detail_not_found_action),
        actionTestTag = "book_detail_not_found_back_button",
        onAction = onNavigateBack,
        modifier = Modifier.testTag("book_detail_not_found"),
      )
    }
  }
}
