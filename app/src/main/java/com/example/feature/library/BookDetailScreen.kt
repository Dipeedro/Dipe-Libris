package com.example.feature.library

import android.app.Activity
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.WindowWidthClass
import com.example.core.designsystem.components.BookStage3dCameraState
import com.example.core.designsystem.components.EditorialEmptyState
import com.example.core.designsystem.components.EditorialSubscreenTopBar
import com.example.core.localization.LocalAppLanguage
import com.example.core.model.BookCopy
import com.example.core.model.Edition
import com.example.core.model.EditionWithBookCopies
import com.example.core.model.ReadingStatus
import com.example.core.model.Work
import com.example.core.sensory.SensoryEvent
import com.example.core.sensory.rememberSensoryDispatcher
import com.example.feature.author.bookContributorHierarchy
import com.example.feature.author.toAuthorPresentation
import com.example.feature.author.unambiguousHeroAuthor

/**
 * Extra top space for the synopsis item so the status pills sit equidistant
 * between the reading card and the synopsis title.
 *
 * Card→pills is not just the LazyColumn's [DipeSpacing.lg]: the first-fold
 * item spans the full viewport height while the card anchors to the usable
 * height, [bottomInsetPadding] above the item's end, with [DipeSpacing.md]
 * of hero bottom padding below the card. So card→pills =
 * bottomInset + md + lg, whereas pills→synopsis was only lg. The
 * compensation is exactly bottomInset + md, reduced by however much the
 * fold content grew past the usable height (long titles), never below md.
 * Landscape keeps the natural rhythm, where card→pills is md + lg.
 */
internal fun synopsisTopCompensation(
  bottomInsetPadding: Dp,
  firstFoldExcessOverUsable: Dp = 0.dp,
  anchoredFirstFold: Boolean = true,
): Dp =
  if (anchoredFirstFold) {
    (DipeSpacing.md + bottomInsetPadding - firstFoldExcessOverUsable)
      .coerceAtLeast(DipeSpacing.md)
  } else {
    DipeSpacing.md
  }

/**
 * Keeps only the first-fold LazyColumn item composed and placed while it
 * is beyond the viewport. This is the narrow equivalent of retaining one
 * page for the hero: returning from the bottom does not pay the cold
 * composition, measure and first Stage draw again, while every section
 * below the fold remains lazy and disposable. The pin is released when
 * this detail composition leaves, so it does not retain the whole page or
 * leak into another book.
 */
@Composable
private fun PinBookDetailFirstFold() {
  val pinnableContainer = LocalPinnableContainer.current
  DisposableEffect(pinnableContainer) {
    val pinnedHandle = pinnableContainer?.pin()
    onDispose { pinnedHandle?.release() }
  }
}

internal sealed interface StartJourneyResolution {
  data object NoEdition : StartJourneyResolution

  data class Direct(val copyId: Long?) : StartJourneyResolution

  data object ChooseEdition : StartJourneyResolution
}

internal fun resolveStartJourneyAction(
  editions: List<EditionWithBookCopies>,
): StartJourneyResolution =
  when (editions.size) {
    0 -> StartJourneyResolution.NoEdition
    1 -> StartJourneyResolution.Direct(copyId = editions.single().copies.firstOrNull()?.id)
    else -> StartJourneyResolution.ChooseEdition
  }

@Composable
internal fun BookDetailScreen(
  uiState: BookDetailUiState,
  widthClass: WindowWidthClass,
  onToggleFavorite: (Boolean) -> Unit,
  onUpdateStatus: (ReadingStatus) -> Unit,
  onOpenDiary: () -> Unit,
  onConfirmDelete: ((Boolean) -> Unit) -> Unit,
  onOpenAuthor: (Long) -> Unit = {},
  onIdentifyAuthor: (Long) -> Unit = onOpenAuthor,
  onNavigateBack: () -> Unit,
  modifier: Modifier = Modifier,
  onSelectEdition: (Long) -> Unit = {},
  onUpdateWorkMetadata: (title: String, author: String, originalTitle: String?, onResult: (Boolean) -> Unit) -> Unit = { _, _, _, onResult -> onResult(true) },
  onAddEdition: (EditionEditorSubmission, (Boolean) -> Unit) -> Unit = { _, onResult -> onResult(true) },
  onUpdateEdition: (edition: Edition, pickedCoverUri: Uri?, removeCover: Boolean, onResult: (Boolean) -> Unit) -> Unit = { _, _, _, onResult -> onResult(true) },
  onSetPrimaryEdition: (Long) -> Unit = {},
  onDeleteEdition: (Long, (Boolean) -> Unit) -> Unit = { _, onResult -> onResult(true) },
  onAddCopy: (editionId: Long, CopyEditorSubmission, (Boolean) -> Unit) -> Unit = { _, _, onResult -> onResult(true) },
  onUpdateCopy: (BookCopy, setAsActiveReadingCopy: Boolean, onResult: (Boolean) -> Unit) -> Unit = { _, _, onResult -> onResult(true) },
  onDeleteCopy: (Long, (Boolean) -> Unit) -> Unit = { _, onResult -> onResult(true) },
  onStartJourney: (copyId: Long?, note: String?, onResult: (Boolean) -> Unit) -> Unit = { _, _, onResult -> onResult(true) },
  onStartReread: (copyId: Long?, note: String?, onResult: (Boolean) -> Unit) -> Unit = { _, _, onResult -> onResult(true) },
  onUpdateProgressByPage: (sessionId: Long, page: Int, note: String?, onResult: (Boolean) -> Unit) -> Unit = { _, _, _, onResult -> onResult(true) },
  onUpdateProgressByPercent: (sessionId: Long, percent: Float, note: String?, onResult: (Boolean) -> Unit) -> Unit = { _, _, _, onResult -> onResult(true) },
  onPauseJourney: (Long) -> Unit = {},
  onResumeJourney: (Long) -> Unit = {},
  onCompleteJourney: (Long) -> Unit = {},
  onCompleteJourneyWithUndo: (sessionId: Long, note: String?, onResult: (Boolean) -> Unit) -> Unit =
    { id, _, onResult ->
      onCompleteJourney(id)
      onResult(true)
    },
  onProgressUpdated: () -> Unit = {},
  onSwitchActiveCopy: (sessionId: Long, copyId: Long) -> Unit = { _, _ -> },
  onCheckMetadataUpdates: () -> Unit = {},
  onAcceptSuggestion: (Long) -> Unit = {},
  onRejectSuggestion: (Long) -> Unit = {},
  onUpdateWorkDetails: (Work, (Boolean) -> Unit) -> Unit = { _, onResult -> onResult(true) },
  onDismissOperationError: () -> Unit = {},
  onToggleFeaturedOnHome: (Boolean) -> Unit = {},
  topInsetPadding: Dp = 0.dp,
  bottomInsetPadding: Dp = 0.dp,
  sharedCoverSuppressEntrance: Boolean = false,
  sharedCoverRevealed: Boolean = false,
  sharedCoverHeroHidden: Boolean = false,
  onHeroStageBoundsChanged: ((Rect, Dp, Dp, Long?, BookDetailStageParams, Boolean, Float) -> Unit)? = null,
  onHeroStagePoseProviderChanged: (((() -> com.example.core.designsystem.components.BookStage3dPose)?) -> Unit)? = null,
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
  val modalState =
    remember((uiState as? BookDetailUiState.Loaded)?.detail?.work?.id) {
      BookDetailModalState()
    }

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
      val focusedEdition = editions.getOrNull(focusedIndex)?.edition
      // Retained above the LazyColumn first-fold item as a second guard:
      // the item itself is pinned below, and re-entry must neither replay
      // the hero entrance nor reset the book pose. Edition switches still
      // animate because only the latest presented edition is remembered.
      var presentedHeroEditionKey by remember(work.id) { mutableStateOf<String?>(null) }
      val retainedStageCameras =
        remember(work.id) { mutableMapOf<Long?, BookStage3dCameraState>() }
      val retainedStageCamera =
        retainedStageCameras.getOrPut(focusedEdition?.id) { BookStage3dCameraState() }

      val lazyListState = rememberLazyListState()
      val scrollToEdition: (Long) -> Unit = { targetEditionId ->
        if (targetEditionId != uiState.focusedEditionId) {
          sensory(SensoryEvent.EditionPaged)
        }
        actions.onSelectEdition(targetEditionId)
      }

      val heroMetadata =
        rememberBookDetailHeroMetadata(
          focusedEdition = focusedEdition,
          language = language,
          unspecifiedLabel = stringResource(R.string.book_detail_unspecified),
        )

        BoxWithConstraints(
          modifier = modifier.fillMaxSize(),
          contentAlignment = Alignment.TopCenter,
        ) {
          val usableHeight = (maxHeight - bottomInsetPadding).coerceAtLeast(0.dp)
          val anchoredFirstFold = maxWidth <= maxHeight
          // How far the fold content grew past the usable height; feeds
          // the synopsis top compensation so the pills stay equidistant
          // even when a long title makes the fold taller than the screen.
          var firstFoldExcessOverUsable by
            remember(work.id) { mutableStateOf(0.dp) }
          LazyColumn(
            state = lazyListState,
            modifier =
              Modifier.widthIn(max = 820.dp).fillMaxSize().testTag("book_detail_lazy_column"),
            contentPadding = PaddingValues(bottom = DipeSpacing.xxl + bottomInsetPadding),
            verticalArrangement = Arrangement.spacedBy(DipeSpacing.lg),
          ) {
            item(key = "detail_first_fold", contentType = "first_fold") {
              PinBookDetailFirstFold()
              // First fold ends at the reading card/button, anchored to
              // the base of the usable viewport; the five status pills are
              // a separate item below the fold. The card is measured once,
              // then the hero once with the remaining budget: stage→title
              // is fixed, the metadata strip sits equidistant between the
              // title block and the card, and once the budget is exhausted
              // the fold grows taller than the viewport and the whole page
              // scrolls. Nothing is clipped, overlapped or scrolled
              // internally. Landscape keeps the natural rhythm.
              SubcomposeLayout(
                modifier = Modifier.fillMaxWidth().testTag("book_detail_first_fold")
              ) { constraints ->
                val looseConstraints =
                  constraints.copy(
                    minWidth = 0,
                    minHeight = 0,
                    maxHeight = Constraints.Infinity,
                  )
                val unitPlaceable =
                  subcompose("reading_unit") {
                    Column(
                      modifier =
                        Modifier.fillMaxWidth().testTag("book_detail_reading_unit")
                    ) {
                      CurrentReadingJourneySection(
                        activeJourney = activeJourney,
                        hasPastJourneys = detail.journeys.isNotEmpty(),
                        workStatus = work.status,
                        focusedEditionId = focusedEdition?.id,
                        language = language,
                        onOpenProgress = { modalState.openQuickProgress() },
                        onStartReading = { mode ->
                          when (val resolution = resolveStartJourneyAction(editions)) {
                            StartJourneyResolution.NoEdition -> Unit
                            is StartJourneyResolution.Direct -> actions.onStartJourney(resolution.copyId, null) {}
                            StartJourneyResolution.ChooseEdition -> modalState.openStartJourney(mode)
                          }
                        },
                        onStartReread = {
                          when (val resolution = resolveStartJourneyAction(editions)) {
                            StartJourneyResolution.NoEdition -> Unit
                            is StartJourneyResolution.Direct -> actions.onStartReread(resolution.copyId, null) {}
                            StartJourneyResolution.ChooseEdition -> modalState.openStartJourney(StartJourneyMode.REREAD)
                          }
                        },
                        onPause = { activeJourney?.let { actions.onPauseJourney(it.session.id) } },
                        onResume = { activeJourney?.let { actions.onResumeJourney(it.session.id) } },
                        onFinish = { activeJourney?.let { actions.onCompleteJourney(it.session.id) } },
                        onJumpToReadingEdition = scrollToEdition,
                        modifier = Modifier.padding(horizontal = horizontalPadding),
                      )
                    }
                  }.first().measure(looseConstraints)

                // No gap between hero and card: the hero bottom padding
                // is the metadata→card space, equal to author→metadata.
                val bottomPaddingPx = DipeSpacing.md.roundToPx()
                val targetPx = usableHeight.roundToPx()
                val heroTargetHeight =
                  if (anchoredFirstFold) {
                    (targetPx - unitPlaceable.height - bottomPaddingPx).toDp()
                  } else {
                    null
                  }
                val heroPlaceable =
                  subcompose("hero") {
                    val heroAuthor =
                      unambiguousHeroAuthor(
                        work.author,
                        detail.contributors,
                        allowUnresolved = true,
                      )
                    BookDetailHeroSection(
                      work = work,
                      editions = editions,
                      focusedEdition = focusedEdition,
                      heroMetadata = heroMetadata,
                      focusedIndex = focusedIndex,
                      onSelectEdition = scrollToEdition,
                      widthClass = widthClass,
                      language = language,
                      horizontalPadding = horizontalPadding,
                      onNavigateBack = actions.onNavigateBack,
                      onOpenEditActions = { modalState.openEditActions() },
                      onToggleFavorite = actions.onToggleFavorite,
                      topInsetPadding = topInsetPadding,
                      sharedCoverSuppressEntrance = sharedCoverSuppressEntrance,
                      sharedCoverRevealed = sharedCoverRevealed,
                      sharedCoverHeroHidden = sharedCoverHeroHidden,
                      onStageBoundsChanged = onHeroStageBoundsChanged,
                      presentedEditionKey = presentedHeroEditionKey,
                      onEditionPresented = { presentedHeroEditionKey = it },
                      retainedStageCamera = retainedStageCamera,
                      onStagePoseProviderChanged = onHeroStagePoseProviderChanged,
                      heroAuthorContributorId = heroAuthor?.contributorId,
                      heroAuthorAutoIdentify =
                        heroAuthor?.toAuthorPresentation()?.isUnresolved == true,
                      onOpenAuthor = onOpenAuthor,
                      onIdentifyAuthor = onIdentifyAuthor,
                      pendingSuggestionsCount = detail.pendingSuggestions.size,
                      onReviewSuggestions = { modalState.openSuggestions() },
                      targetHeight = heroTargetHeight,
                    )
                  }.first().measure(looseConstraints)

                val contentHeightPx =
                  heroPlaceable.height + unitPlaceable.height + bottomPaddingPx
                val excessOverUsable =
                  (contentHeightPx - targetPx).coerceAtLeast(0).toDp()
                if (excessOverUsable != firstFoldExcessOverUsable) {
                  firstFoldExcessOverUsable = excessOverUsable
                }
                // The fold item spans the full viewport height so the
                // status pills below it never peek into the nav-bar area;
                // the card itself anchors to the usable height above.
                val itemHeightPx =
                  if (anchoredFirstFold) {
                    maxOf(maxHeight.roundToPx(), contentHeightPx)
                  } else {
                    contentHeightPx
                  }
                val itemWidthPx =
                  maxOf(heroPlaceable.width, unitPlaceable.width)
                    .coerceIn(constraints.minWidth, constraints.maxWidth)
                layout(itemWidthPx, itemHeightPx) {
                  heroPlaceable.placeRelative(0, 0)
                  unitPlaceable.placeRelative(
                    0,
                    maxOf(targetPx, contentHeightPx) -
                      bottomPaddingPx -
                      unitPlaceable.height,
                  )
                }
              }
            }

            item(key = "detail_status", contentType = "status_section") {
              ReadingStatusSection(
                currentStatus = work.status,
                onUpdateStatus = actions.onUpdateStatus,
                modifier = Modifier.padding(horizontal = horizontalPadding),
              )
            }

            if (!work.activeSynopsis.isNullOrBlank()) {
              item(key = "detail_synopsis", contentType = "synopsis_section") {
                WorkSynopsisSection(
                  synopsis = work.activeSynopsis,
                  topSpacing =
                    synopsisTopCompensation(
                      bottomInsetPadding = bottomInsetPadding,
                      firstFoldExcessOverUsable = firstFoldExcessOverUsable,
                      anchoredFirstFold = anchoredFirstFold,
                    ),
                  modifier = Modifier.padding(horizontal = horizontalPadding),
                )
              }
            }

            if (!bookContributorHierarchy(detail.contributors).isEmpty) {
              item(key = "detail_author_block", contentType = "author_block_section") {
                BookDetailAuthorBlockSection(
                  contributors = detail.contributors,
                  onOpenAuthor = onOpenAuthor,
                  onIdentifyAuthor = onIdentifyAuthor,
                  modifier = Modifier.padding(horizontal = horizontalPadding),
                )
              }
            }

            item(key = "detail_diary_header", contentType = "diary_header") {
              Row(
                modifier =
                  Modifier.fillMaxWidth().padding(horizontal = horizontalPadding),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = stringResource(R.string.nav_diary),
                  style = MaterialTheme.typography.headlineSmall,
                  color = MaterialTheme.colorScheme.onSurface,
                  modifier = Modifier.weight(1f),
                )
                TextButton(
                  onClick = actions.onOpenDiary,
                  modifier = Modifier.testTag("book_detail_open_diary_button"),
                ) {
                  Text(
                    text =
                      stringResource(
                        if (diaryNotes.isEmpty()) {
                          R.string.diary_new_entry
                        } else {
                          R.string.book_detail_open_diary
                        }
                      ),
                    style = DipeTheme.typography.uiLabel,
                  )
                }
              }
            }
            if (diaryNotes.isEmpty()) {
              item(key = "detail_no_notes", contentType = "empty_notes") {
                Text(
                  text = stringResource(R.string.book_detail_no_notes),
                  style = DipeTheme.typography.uiBody,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier =
                    Modifier.padding(horizontal = horizontalPadding)
                      .clickable(onClick = actions.onOpenDiary)
                      .testTag("book_detail_no_notes_open_diary"),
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
                  modifier =
                    Modifier.padding(horizontal = horizontalPadding)
                      .clickable(onClick = actions.onOpenDiary)
                      .testTag("book_detail_note_preview_${note.id}"),
                )
              }
            }

            item(key = "detail_history", contentType = "reading_history") {
              ReadingHistorySection(
                journeys = detail.journeys,
                language = language,
                resources = resources,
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
        isCheckingUpdates = uiState.isCheckingUpdates,
        isFeaturedOnHome = uiState.isFeaturedOnHome,
        isDeleting = uiState.isDeleting,
        pendingOperations = uiState.pendingOperations,
        operationError = uiState.operationError,
        onDismissOperationError = onDismissOperationError,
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
