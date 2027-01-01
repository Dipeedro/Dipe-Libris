package com.example.feature.home

import android.content.res.Configuration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.WindowWidthClass
import com.example.core.designsystem.components.BookCoverArtwork
import com.example.core.designsystem.components.DipeEditorialIllustration
import com.example.core.designsystem.components.EditorialIllustration
import com.example.core.designsystem.components.EditorialProgressBar
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.CatalogBook
import com.example.feature.library.QuickProgressSheet
import com.example.feature.library.SharedCoverGridRestore
import com.example.feature.library.SharedCoverOrigin
import com.example.feature.library.publisherDisplayName
import com.example.feature.library.sharedCoverAspectCompatible
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun HomeScreen(
  uiState: HomeUiState,
  widthClass: WindowWidthClass,
  onOpenBook: (Long) -> Unit,
  modifier: Modifier = Modifier,
  /**
   * Marco 4A: shared-element entry from the featured cover. Receives the
   * book and the artwork bounds in window, captured only after the
   * entrance cascade settled and only when the artwork matches the 2:3
   * Crop contract; every other tap falls back to [onOpenBook].
   */
  onOpenFeaturedBook: ((CatalogBook, Rect) -> Unit)? = null,
  /** Work whose featured artwork the transition overlay now represents. */
  sharedCoverHiddenWorkId: Long? = null,
  /**
   * Marco 4C: cinematic return to the featured highlight. Present only
   * while a HOME-origin return (or entry cancel landing on Home) is in
   * flight; Home validates the featured identity/edition, reports the
   * restore applied, then reports the real artwork bounds re-measured
   * where the highlight is. Any identity/edition/aspect mismatch reports
   * unavailable instead: the overlay falls back cleanly and never flies
   * to another book or a re-cropped cover.
   */
  sharedCoverReturnRestore: SharedCoverGridRestore? = null,
  onSharedCoverReturnCardBounds: ((Long, Long?, Rect) -> Unit)? = null,
  onSharedCoverReturnRestored: ((Long) -> Unit)? = null,
  onSharedCoverReturnUnavailable: ((Long) -> Unit)? = null,
  onChooseFromLibrary: () -> Unit = {},
  onCatalogBook: () -> Unit = {},
  onUpdateProgressByPage: (book: CatalogBook, page: Int, note: String?) -> Unit = { _, _, _ -> },
  onUpdateProgressByPageWithTotal:
    ((book: CatalogBook, page: Int, note: String?, totalPages: Int?) -> Unit)? = null,
  onUpdateProgressByPercent: (book: CatalogBook, percent: Float, note: String?) -> Unit = { _, _, _ -> },
  onCompleteReading: (CatalogBook) -> Unit = {},
  onCompleteReadingWithUndo: (book: CatalogBook, note: String?) -> Unit = { book, _ ->
    onCompleteReading(book)
  },
) {
  val language = LocalAppLanguage.current
  val listState = rememberLazyListState()
  val horizontalPadding = DipeSpacing.horizontalMargin(widthClass)
  val featuredReading = uiState.featuredBook ?: uiState.currentlyReading.firstOrNull()
  val featuredBookId = featuredReading?.id
  var progressSheetBook by remember { mutableStateOf<CatalogBook?>(null) }
  var progressSheetFocusTotal by remember { mutableStateOf(false) }

  // Marco 4C return restore, mirroring the library contract without
  // scroll: the single-item LazyColumn recomposes at the top and the
  // highlight bounds are re-measured where it actually is. Only a HOME
  // restore belongs here; anything else is inert.
  val homeReturnRestore =
    sharedCoverReturnRestore?.takeIf { it.origin == SharedCoverOrigin.HOME }
  var handledReturnGeneration by remember { mutableStateOf<Long?>(null) }
  var appliedReturnGeneration by remember { mutableStateOf<Long?>(null) }
  var latestFeaturedArtworkBounds by
    remember(featuredBookId) { mutableStateOf<Rect?>(null) }
  // Cascade suppression latch: once a return targets this featured book,
  // the entrance cascade stays settled for this composition, including
  // after the restore clears at the landing (no replay under/after the
  // overlay). A different featured book later cascades normally.
  var cascadeSuppressedForWorkId by remember { mutableStateOf<Long?>(null) }
  val returnTargetsFeatured =
    homeReturnRestore != null &&
      featuredReading != null &&
      featuredReading.id == homeReturnRestore.workId
  val suppressCascade =
    returnTargetsFeatured ||
      (featuredBookId != null && cascadeSuppressedForWorkId == featuredBookId)
  LaunchedEffect(returnTargetsFeatured, featuredBookId) {
    if (returnTargetsFeatured) cascadeSuppressedForWorkId = featuredBookId
  }
  // Bounds only after the restore is reported applied (the controller
  // enforces the same gate); a Fit/clipped artwork outside the 2:3 Crop
  // contract reports unavailable instead of bounds that would land
  // re-cropped or squashed.
  val reportReturnBounds: (SharedCoverGridRestore, Long?, Rect) -> Unit =
    { restore, editionId, bounds ->
      if (sharedCoverAspectCompatible(bounds.width, bounds.height)) {
        onSharedCoverReturnCardBounds?.invoke(restore.workId, editionId, bounds)
      } else {
        onSharedCoverReturnUnavailable?.invoke(restore.generation)
      }
    }
  LaunchedEffect(
    homeReturnRestore?.generation,
    uiState.isLoading,
    featuredReading?.id,
    featuredReading?.primaryEdition?.id,
  ) {
    val restore = homeReturnRestore ?: return@LaunchedEffect
    if (handledReturnGeneration == restore.generation) return@LaunchedEffect
    // Still loading is not proof the highlight is gone; wait for data.
    if (uiState.isLoading) return@LaunchedEffect
    val featured = featuredReading
    if (
      featured == null ||
        featured.id != restore.workId ||
        (restore.editionId != null && featured.primaryEdition?.id != restore.editionId)
    ) {
      // Featured changed/absent (e.g. finished in the detail) or its
      // primary edition was switched: clean fallback, never fly to a
      // different book or presentation.
      handledReturnGeneration = restore.generation
      onSharedCoverReturnUnavailable?.invoke(restore.generation)
      return@LaunchedEffect
    }
    handledReturnGeneration = restore.generation
    appliedReturnGeneration = restore.generation
    onSharedCoverReturnRestored?.invoke(restore.generation)
    // Layout may have positioned the artwork before this effect ran;
    // flush the buffered real bounds now that the restore is applied.
    latestFeaturedArtworkBounds?.let { bounds ->
      reportReturnBounds(restore, featured.primaryEdition?.id, bounds)
    }
  }

  if (uiState.isLoading) {
    Box(modifier = modifier.fillMaxSize())
    return
  }

  val reduceMotion = DipeTheme.motion.reduceMotion
  val hasAnyReadingBooks = featuredReading != null
  val coverCascadeProgress =
    remember(featuredBookId, hasAnyReadingBooks, reduceMotion) {
      Animatable(if (reduceMotion || !hasAnyReadingBooks || suppressCascade) 1f else 0f)
    }
  val titleMetaProgress =
    remember(featuredBookId, reduceMotion) {
      Animatable(if (reduceMotion || featuredBookId == null || suppressCascade) 1f else 0f)
    }
  val progressStageProgress =
    remember(featuredBookId, reduceMotion) {
      Animatable(if (reduceMotion || featuredBookId == null || suppressCascade) 1f else 0f)
    }
  val homeShadowProgress =
    remember(featuredBookId, hasAnyReadingBooks, reduceMotion) {
      Animatable(if (reduceMotion || !hasAnyReadingBooks || suppressCascade) 1f else 0f)
    }

  LaunchedEffect(featuredBookId, hasAnyReadingBooks, reduceMotion, suppressCascade) {
    if (reduceMotion || !hasAnyReadingBooks || suppressCascade) {
      coverCascadeProgress.snapTo(1f)
      titleMetaProgress.snapTo(1f)
      progressStageProgress.snapTo(1f)
      homeShadowProgress.snapTo(1f)
    } else {
      coverCascadeProgress.snapTo(0f)
      homeShadowProgress.snapTo(0f)
      if (featuredBookId != null) {
        titleMetaProgress.snapTo(0f)
        progressStageProgress.snapTo(0f)
      }

      val coverJob =
        launch {
          coverCascadeProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
          )
        }
      val titleJob =
        if (featuredBookId != null) {
          launch {
            delay(80L)
            titleMetaProgress.animateTo(
              targetValue = 1f,
              animationSpec = tween(durationMillis = 330, easing = FastOutSlowInEasing),
            )
          }
        } else {
          null
        }
      val progressJob =
        if (featuredBookId != null) {
          launch {
            delay(150L)
            progressStageProgress.animateTo(
              targetValue = 1f,
              animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
            )
          }
        } else {
          null
        }

      coverJob.join()
      titleJob?.join()
      progressJob?.join()

      homeShadowProgress.animateTo(
        targetValue = 1f,
        animationSpec = tween(durationMillis = 1000, easing = FastOutSlowInEasing),
      )
    }
  }
  val screenCoverProgressProvider: () -> Float = { coverCascadeProgress.value }
  // Marco 4A settle gate: the cascade Animatable itself is the contract.
  // Settled means its animation finished at 1 (alpha/translation at rest);
  // no arbitrary delay presumes the cover stopped moving. Reduce-motion
  // snaps to 1, so it is settled immediately (the shell still opens
  // normally under reduce-motion).
  val coverSettledProvider: () -> Boolean =
    { !coverCascadeProgress.isRunning && coverCascadeProgress.value >= 1f }
  val homeShadowProgressProvider: () -> Float = { homeShadowProgress.value }

  val centerPrimaryStage = true
  val configuration = LocalConfiguration.current

  BoxWithConstraints(
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.TopCenter,
  ) {
    val viewportMaxHeight = maxHeight
    val isLandscape =
      (configuration.orientation == Configuration.ORIENTATION_LANDSCAPE && maxWidth >= 380.dp) ||
        (maxWidth > maxHeight && maxWidth >= 440.dp)
    val isCompactHeight = maxHeight < 480.dp
    val additionalTabletTopSpacing =
      DipeSpacing.editorialHeaderTopSpacing(widthClass = widthClass, isLandscape = isLandscape)
    val topContentPadding =
      when {
        isLandscape && centerPrimaryStage ->
          if (widthClass == WindowWidthClass.COMPACT) 0.dp else additionalTabletTopSpacing
        isCompactHeight -> DipeSpacing.xs
        else -> DipeSpacing.md + additionalTabletTopSpacing
      }
    val bottomContentPadding =
      when {
        isLandscape && centerPrimaryStage -> DipeSpacing.xs
        centerPrimaryStage && isCompactHeight -> DipeSpacing.sm
        centerPrimaryStage -> DipeSpacing.md
        else -> DipeSpacing.xl
      }
    val minStageHeight =
      (maxHeight - topContentPadding - bottomContentPadding).coerceAtLeast(160.dp)
    val maxContentWidth = if (widthClass == WindowWidthClass.COMPACT) 760.dp else 880.dp

    LazyColumn(
      state = listState,
      modifier = Modifier.widthIn(max = maxContentWidth).fillMaxSize().testTag("home_lazy_column"),
      contentPadding =
        PaddingValues(
          start = horizontalPadding,
          end = horizontalPadding,
          top = topContentPadding,
          bottom = bottomContentPadding,
        ),
      verticalArrangement =
        if (centerPrimaryStage) Arrangement.Top else Arrangement.spacedBy(DipeSpacing.lg),
    ) {
      item(key = "home_currently_reading", contentType = "currently_reading") {
        Box(
          modifier =
            if (centerPrimaryStage) {
              Modifier.fillMaxWidth().heightIn(min = minStageHeight)
            } else {
              Modifier.fillMaxWidth()
            },
          contentAlignment = Alignment.Center,
        ) {
          if (featuredReading == null) {
            HomeEmptyStage(
              stageAvailableHeight = minStageHeight,
              onChooseFromLibrary = onChooseFromLibrary,
              onCatalogBook = onCatalogBook,
              modifier = Modifier.testTag("home_empty_stage"),
            )
          } else {
            val onFeaturedClick =
              remember(featuredReading.id, onOpenBook) { { onOpenBook(featuredReading.id) } }
            FeaturedReadingShowcase(
              book = featuredReading,
              widthClass = widthClass,
              isLandscape = isLandscape,
              viewportMaxHeight = viewportMaxHeight,
              stageAvailableHeight = minStageHeight,
              language = language,
              coverProgressProvider = screenCoverProgressProvider,
              shadowProgressProvider = homeShadowProgressProvider,
              titleMetaProgressProvider = { titleMetaProgress.value },
              progressStageProgressProvider = { progressStageProgress.value },
              onClick = onFeaturedClick,
              onOpenFeaturedBook = onOpenFeaturedBook,
              artworkHidden = sharedCoverHiddenWorkId == featuredReading.id,
              coverSettledProvider = coverSettledProvider,
              // Marco 4C: real artwork bounds for the return landing,
              // buffered until the restore is applied, then reported
              // (and refined on every reposition, e.g. rotation).
              onArtworkBoundsChanged =
                if (returnTargetsFeatured) {
                  { workId, editionId, bounds ->
                    latestFeaturedArtworkBounds = bounds
                    val restore = homeReturnRestore!!
                    if (
                      appliedReturnGeneration == restore.generation &&
                        workId == restore.workId
                    ) {
                      reportReturnBounds(restore, editionId, bounds)
                    }
                  }
                } else {
                  null
                },
              onUpdateProgress = {
                progressSheetFocusTotal = false
                progressSheetBook = featuredReading
              },
              onDefineTotal = {
                progressSheetFocusTotal = true
                progressSheetBook = featuredReading
              },
            )
          }
        }
      }
    }
  }

  progressSheetBook?.let { target ->
      QuickProgressSheet(
        bookTitle = target.title,
        initialPage = target.activeCurrentPage ?: target.primaryCopy?.currentPage ?: 0,
        totalPages = target.totalPages,
        initialPercent = target.activeProgressPercent ?: 0f,
        focusTotalPagesOnOpen = progressSheetFocusTotal,
        requireTotalPagesIfMissing = progressSheetFocusTotal,
        onDismiss = { progressSheetBook = null },
        onSavePage = { page, note ->
          onUpdateProgressByPage(target, page, note)
          progressSheetBook = null
        },
        onSavePageWithTotal = { page, note, enteredTotal ->
          if (onUpdateProgressByPageWithTotal != null) {
            onUpdateProgressByPageWithTotal(target, page, note, enteredTotal)
          } else {
            onUpdateProgressByPage(target, page, note)
          }
          progressSheetBook = null
        },
        onSavePercent = { percent, note ->
          onUpdateProgressByPercent(target, percent, note)
          progressSheetBook = null
        },
        onMarkFinished = { note ->
          onCompleteReadingWithUndo(target, note)
          progressSheetBook = null
        },
      )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FeaturedReadingShowcase(
  book: CatalogBook,
  widthClass: WindowWidthClass,
  isLandscape: Boolean,
  viewportMaxHeight: Dp,
  stageAvailableHeight: Dp,
  language: AppLanguage,
  coverProgressProvider: () -> Float,
  shadowProgressProvider: () -> Float,
  titleMetaProgressProvider: () -> Float,
  progressStageProgressProvider: () -> Float,
  onClick: () -> Unit,
  onOpenFeaturedBook: ((CatalogBook, Rect) -> Unit)? = null,
  artworkHidden: Boolean = false,
  coverSettledProvider: () -> Boolean = { true },
  /** Marco 4C: real artwork bounds (work, edition, bounds) for the return. */
  onArtworkBoundsChanged: ((Long, Long?, Rect) -> Unit)? = null,
  onUpdateProgress: () -> Unit,
  onDefineTotal: () -> Unit,
) {
  val progressPercent = book.activeProgressPercent
  val currentPage = book.activeCurrentPage
  val isSideBySide = isLandscape || widthClass == WindowWidthClass.EXPANDED
  val showTotalInProgress = progressPercent != null && currentPage != null && book.totalPages != null

  val metadataParts =
    remember(book.totalPages, book.publicationYear, book.editionNote, language, showTotalInProgress) {
      buildList {
        if (!showTotalInProgress) {
          book.totalPages?.let { add(LocaleManager.formatInteger(it, language) + " p.") }
        }
        book.publicationYear?.let { add(it.toString()) }
        publisherDisplayName(book.editionNote)?.let { add(it) }
      }
    }

  val density = LocalDensity.current
  val risePx = with(density) { 14.dp.toPx() }
  val titleMetaCascadeModifier =
    Modifier.graphicsLayer {
      val p = titleMetaProgressProvider()
      alpha = p
      translationY = (1f - p) * risePx
    }
  val progressCascadeModifier =
    Modifier.graphicsLayer {
      val p = progressStageProgressProvider()
      alpha = p
      translationY = (1f - p) * risePx
    }

  val openBookActionLabel = stringResource(R.string.home_open_book)

  // Marco 4A: artwork bounds in window, the same capture the grid uses.
  var artworkBoundsInWindow by remember(book.id) { mutableStateOf<Rect?>(null) }
  // One open decision for cover and title taps: shared entry only when
  // settled, measured and 2:3-compatible; otherwise the normal opening,
  // without consuming the tap or capturing provisional bounds. A Fit
  // photograph outside 2:3 therefore opens normally, never re-cropped.
  val onFeaturedOpen: () -> Unit = {
    val bounds = artworkBoundsInWindow
    if (
      onOpenFeaturedBook != null &&
        coverSettledProvider() &&
        bounds != null &&
        sharedCoverAspectCompatible(bounds.width, bounds.height)
    ) {
      onOpenFeaturedBook(book, bounds)
    } else {
      onClick()
    }
  }
  // Marco 3.2 identity, exactly as the grid passes it: same string, same
  // patina seed, same caches, in repose and during the transition.
  val materialIdentityKey = "work-${book.work.id}-edition-${book.primaryEdition?.id ?: 0L}"
  val materialTotalPages = book.primaryEdition?.totalPages?.takeIf { it > 0 }

  if (isSideBySide) {
    val maxCoverHeight =
      if (isLandscape) {
        minOf(
          viewportMaxHeight * 0.64f,
          (stageAvailableHeight - 32.dp).coerceAtLeast(140.dp),
        ).coerceAtLeast(140.dp)
      } else {
        (viewportMaxHeight * 0.64f).coerceAtLeast(150.dp)
      }
    val maxCoverWidthHint = (maxCoverHeight * 0.72f).coerceIn(132.dp, 236.dp)
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .padding(horizontal = DipeSpacing.xs, vertical = DipeSpacing.xs)
          .testTag("home_reading_book_${book.id}"),
      horizontalArrangement = Arrangement.Center,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(
        modifier =
          Modifier.clip(RoundedCornerShape(16.dp))
            .clickable(
              interactionSource = remember { MutableInteractionSource() },
              indication = null,
              role = Role.Button,
              onClickLabel = openBookActionLabel,
              onClick = onFeaturedOpen,
            )
            .padding(
              start = 16.dp,
              top = 16.dp,
              bottom = 16.dp,
              end = DipeSpacing.md,
            )
            .testTag("home_featured_book_area"),
        contentAlignment = Alignment.Center,
      ) {
        BookCoverArtwork(
          title = book.title,
          author = book.author,
          coverUri = book.coverUri,
          elevated = true,
          shadowElevation = 12.dp,
          entranceKey = "home_featured_${book.id}",
          entranceProgress = coverProgressProvider,
          applyEntranceScale = false,
          shadowProgress = shadowProgressProvider,
          widthHintDp = maxCoverWidthHint,
          contentScale = ContentScale.Fit,
          materialIdentityKey = materialIdentityKey,
          materialTotalPages = materialTotalPages,
          modifier =
            Modifier.heightIn(max = maxCoverHeight)
              .widthIn(max = 260.dp)
              .onGloballyPositioned {
                val bounds = it.boundsInWindow()
                artworkBoundsInWindow = bounds
                onArtworkBoundsChanged?.invoke(book.id, book.primaryEdition?.id, bounds)
              }
              .graphicsLayer { alpha = if (artworkHidden) 0f else 1f },
        )
      }
      Column(
        modifier =
          Modifier.weight(1f)
            .widthIn(max = 440.dp)
            .padding(start = DipeSpacing.md),
        horizontalAlignment = Alignment.Start,
      ) {
        FeaturedBookIdentityBlock(
          book = book,
          metadataParts = metadataParts,
          centered = false,
          isLandscape = isLandscape,
          onOpenBook = onFeaturedOpen,
          openBookActionLabel = openBookActionLabel,
          modifier = titleMetaCascadeModifier.testTag("home_featured_details_area"),
        )
        FeaturedBookProgressBlock(
          book = book,
          progressPercent = progressPercent,
          currentPage = currentPage,
          language = language,
          centered = false,
          isLandscape = isLandscape,
          progressModifier = progressCascadeModifier,
          onUpdateProgress = onUpdateProgress,
          onDefineTotal = onDefineTotal,
        )
      }
    }
  } else {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .padding(horizontal = DipeSpacing.xs, vertical = DipeSpacing.sm)
          .testTag("home_reading_book_${book.id}"),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      val featuredWidth = if (widthClass == WindowWidthClass.COMPACT) 204.dp else 224.dp
      Column(
        modifier =
          Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(
              interactionSource = remember { MutableInteractionSource() },
              indication = null,
              role = Role.Button,
              onClickLabel = openBookActionLabel,
              onClick = onFeaturedOpen,
            )
            .padding(horizontal = DipeSpacing.xs, vertical = DipeSpacing.xs)
            .testTag("home_featured_book_area"),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Box(
          modifier = Modifier.padding(16.dp),
          contentAlignment = Alignment.Center,
        ) {
          BookCoverArtwork(
            title = book.title,
            author = book.author,
            coverUri = book.coverUri,
            elevated = true,
            shadowElevation = 12.dp,
            entranceKey = "home_featured_${book.id}",
            entranceProgress = coverProgressProvider,
            applyEntranceScale = false,
            shadowProgress = shadowProgressProvider,
            widthHintDp = featuredWidth,
            materialIdentityKey = materialIdentityKey,
            materialTotalPages = materialTotalPages,
            modifier =
              Modifier.width(featuredWidth)
                .onGloballyPositioned {
                  val bounds = it.boundsInWindow()
                  artworkBoundsInWindow = bounds
                  onArtworkBoundsChanged?.invoke(book.id, book.primaryEdition?.id, bounds)
                }
                .graphicsLayer { alpha = if (artworkHidden) 0f else 1f },
          )
        }

        Spacer(modifier = Modifier.height(DipeSpacing.sm))

        FeaturedBookIdentityBlock(
          book = book,
          metadataParts = metadataParts,
          centered = true,
          isLandscape = false,
          onOpenBook = null,
          openBookActionLabel = openBookActionLabel,
          modifier = titleMetaCascadeModifier,
        )
      }

      FeaturedBookProgressBlock(
        book = book,
        progressPercent = progressPercent,
        currentPage = currentPage,
        language = language,
        centered = true,
        isLandscape = false,
        progressModifier = progressCascadeModifier,
        onUpdateProgress = onUpdateProgress,
        onDefineTotal = onDefineTotal,
      )
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FeaturedBookIdentityBlock(
  book: CatalogBook,
  metadataParts: List<String>,
  centered: Boolean,
  isLandscape: Boolean,
  onOpenBook: (() -> Unit)?,
  openBookActionLabel: String,
  modifier: Modifier = Modifier,
) {
  val textAlign = if (centered) TextAlign.Center else TextAlign.Start
  val columnAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start
  val clickableModifier =
    if (onOpenBook != null) {
      Modifier.clip(RoundedCornerShape(12.dp))
        .clickable(
          interactionSource = remember { MutableInteractionSource() },
          indication = null,
          role = Role.Button,
          onClickLabel = openBookActionLabel,
          onClick = onOpenBook,
        )
        .padding(vertical = DipeSpacing.xs)
    } else {
      Modifier
    }

  Column(
    modifier = Modifier.fillMaxWidth().then(clickableModifier).then(modifier),
    horizontalAlignment = columnAlignment,
  ) {
    Text(
      text = book.title,
      style = MaterialTheme.typography.displayMedium,
      color = MaterialTheme.colorScheme.onBackground,
      textAlign = textAlign,
      maxLines = if (isLandscape) 2 else 3,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.fillMaxWidth(),
    )

    Spacer(modifier = Modifier.height(DipeSpacing.xs))

    if (isLandscape) {
      Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(DipeSpacing.xxs),
      ) {
        Text(
          text = book.author,
          style = DipeTheme.typography.bookAuthor,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Start,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        if (metadataParts.isNotEmpty()) {
          Text(
            text = metadataParts.joinToString(" · "),
            style = DipeTheme.typography.monoMetadata,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Start,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    } else {
      FlowRow(
        horizontalArrangement =
          Arrangement.spacedBy(
            DipeSpacing.compact,
            if (centered) Alignment.CenterHorizontally else Alignment.Start,
          ),
        verticalArrangement = Arrangement.spacedBy(DipeSpacing.xxs),
      ) {
        Text(
          text = book.author,
          style = DipeTheme.typography.bookAuthor,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = textAlign,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.align(Alignment.CenterVertically),
        )
        if (metadataParts.isNotEmpty()) {
          Text(
            text = metadataParts.joinToString(" · "),
            style = DipeTheme.typography.monoMetadata,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = textAlign,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.CenterVertically),
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FeaturedBookProgressBlock(
  book: CatalogBook,
  progressPercent: Float?,
  currentPage: Int?,
  language: AppLanguage,
  centered: Boolean,
  isLandscape: Boolean,
  progressModifier: Modifier,
  onUpdateProgress: () -> Unit,
  onDefineTotal: () -> Unit,
) {
  if (progressPercent == null && book.activeSessionId == null) return

  val textAlign = if (centered) TextAlign.Center else TextAlign.Start
  val columnAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start
  val hasKnownTotal = (book.totalPages ?: 0) > 0
  val updateProgressActionLabel = stringResource(R.string.journey_update_progress)

  Spacer(modifier = Modifier.height(if (hasKnownTotal) DipeSpacing.compact else DipeSpacing.xs))
  if (hasKnownTotal) {
    val progressParts =
      buildList {
        if (book.activeRereadNumber != null && book.activeRereadNumber > 1) {
          add(stringResource(R.string.journey_reread_label, book.activeRereadNumber))
        }
        if (currentPage != null && book.totalPages != null) {
          add(
            stringResource(
              R.string.journey_page_of_total,
              LocaleManager.formatInteger(currentPage, language),
              LocaleManager.formatInteger(book.totalPages!!, language),
            )
          )
        } else if (currentPage != null && currentPage > 0) {
          add(
            stringResource(
              R.string.journey_page_only,
              LocaleManager.formatInteger(currentPage, language),
            )
          )
        }
        add(LocaleManager.formatPercent(progressPercent ?: 0f, language))
      }

    Column(
      modifier =
        (if (isLandscape) Modifier.fillMaxWidth() else Modifier.widthIn(max = 264.dp).fillMaxWidth())
          .then(progressModifier)
          .clip(RoundedCornerShape(10.dp))
          .defaultMinSize(minHeight = 48.dp)
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            role = Role.Button,
            onClickLabel = updateProgressActionLabel,
            onClick = onUpdateProgress,
          )
          .padding(vertical = DipeSpacing.sm)
          .testTag("home_featured_progress_trigger"),
      horizontalAlignment = columnAlignment,
      verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
    ) {
      EditorialProgressBar(
        progressPercent = progressPercent ?: 0f,
        height = 3.dp,
        modifier = Modifier.testTag("home_featured_progress_bar"),
      )
      Text(
        text = progressParts.joinToString(" · "),
        style = DipeTheme.typography.monoMetadata,
        color = MaterialTheme.colorScheme.secondary,
        textAlign = textAlign,
        modifier = Modifier.testTag("home_featured_progress_label"),
      )
    }
  } else {
    val safePage = (currentPage ?: book.primaryCopy?.currentPage ?: 0).coerceAtLeast(0)
    val pageUnknownBase =
      stringResource(
        R.string.journey_page_total_unknown,
        LocaleManager.formatInteger(safePage, language),
      )
    val pageUnknownLabel =
      if (book.activeRereadNumber != null && book.activeRereadNumber > 1) {
        "${stringResource(R.string.journey_reread_label, book.activeRereadNumber)} · $pageUnknownBase"
      } else {
        pageUnknownBase
      }

    FlowRow(
      modifier =
        (if (isLandscape) Modifier.fillMaxWidth() else Modifier.widthIn(max = 320.dp).fillMaxWidth())
          .then(progressModifier),
      horizontalArrangement =
        Arrangement.spacedBy(
          DipeSpacing.sm,
          if (centered) Alignment.CenterHorizontally else Alignment.Start,
        ),
      verticalArrangement = Arrangement.Center,
    ) {
      Box(
        modifier =
          Modifier.align(Alignment.CenterVertically)
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(
              interactionSource = remember { MutableInteractionSource() },
              indication = null,
              role = Role.Button,
              onClickLabel = updateProgressActionLabel,
              onClick = onUpdateProgress,
            )
            .padding(horizontal = DipeSpacing.xs)
            .testTag("home_featured_progress_trigger"),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = pageUnknownLabel,
          style = DipeTheme.typography.monoMetadata,
          color = MaterialTheme.colorScheme.secondary,
          textAlign = textAlign,
          modifier = Modifier.testTag("home_featured_progress_label"),
        )
      }
      Box(
        modifier =
          Modifier.align(Alignment.CenterVertically)
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(CircleShape)
            .clickable(
              role = Role.Button,
              onClick = onDefineTotal,
            )
            .padding(horizontal = DipeSpacing.xs)
            .testTag("home_define_total_link"),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = stringResource(R.string.journey_define_total_action),
          style = DipeTheme.typography.uiLabel.copy(textDecoration = TextDecoration.Underline),
          color = MaterialTheme.colorScheme.secondary,
        )
      }
    }
  }
}

private data class HomeEmptyCopyVariant(
  val titleRes: Int,
  val bodyRes: Int,
)

private val HomeEmptyCopyVariants =
  listOf(
    HomeEmptyCopyVariant(
      titleRes = R.string.home_empty_variant_1_title,
      bodyRes = R.string.home_empty_variant_1_body,
    ),
    HomeEmptyCopyVariant(
      titleRes = R.string.home_empty_variant_2_title,
      bodyRes = R.string.home_empty_variant_2_body,
    ),
    HomeEmptyCopyVariant(
      titleRes = R.string.home_empty_variant_3_title,
      bodyRes = R.string.home_empty_variant_3_body,
    ),
    HomeEmptyCopyVariant(
      titleRes = R.string.home_empty_variant_4_title,
      bodyRes = R.string.home_empty_variant_4_body,
    ),
  )

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeEmptyStage(
  stageAvailableHeight: Dp = 520.dp,
  onChooseFromLibrary: () -> Unit,
  onCatalogBook: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val reduceMotion = DipeTheme.motion.reduceMotion
  val copyVariant = remember { HomeEmptyCopyVariants.random() }
  val titleText = stringResource(copyVariant.titleRes)
  val bodyText = stringResource(copyVariant.bodyRes)

  // Staggered entrance values read strictly during draw/graphicsLayer phase (zero recomposition)
  val illustrationProgress = remember(reduceMotion) { Animatable(if (reduceMotion) 1f else 0f) }
  val textProgress = remember(reduceMotion) { Animatable(if (reduceMotion) 1f else 0f) }
  val primaryButtonProgress = remember(reduceMotion) { Animatable(if (reduceMotion) 1f else 0f) }
  val secondaryButtonProgress = remember(reduceMotion) { Animatable(if (reduceMotion) 1f else 0f) }

  if (!reduceMotion) {
    LaunchedEffect(Unit) {
      launch {
        illustrationProgress.animateTo(
          targetValue = 1f,
          animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        )
      }
      launch {
        delay(80L)
        textProgress.animateTo(
          targetValue = 1f,
          animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        )
      }
      launch {
        delay(170L)
        primaryButtonProgress.animateTo(
          targetValue = 1f,
          animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing),
        )
      }
      launch {
        delay(250L)
        secondaryButtonProgress.animateTo(
          targetValue = 1f,
          animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing),
        )
      }
    }
  }

  val idlePhaseProvider: () -> Float =
    if (!reduceMotion) {
      val transition = rememberInfiniteTransition(label = "home_empty_emblem_idle")
      val phaseState =
        transition.animateFloat(
          initialValue = 0f,
          targetValue = 1f,
          animationSpec =
            infiniteRepeatable(
              animation = tween(durationMillis = 4200, easing = LinearEasing),
              repeatMode = RepeatMode.Reverse,
            ),
          label = "home_empty_emblem_breath",
        )
      val provider: () -> Float = { phaseState.value }
      provider
    } else {
      val staticProvider: () -> Float = { 0.5f }
      staticProvider
    }

  val density = LocalDensity.current
  val riseOffsetPx = with(density) { 18.dp.toPx() }
  val buttonRisePx = with(density) { 14.dp.toPx() }

  BoxWithConstraints(
    modifier = modifier.fillMaxWidth(),
    contentAlignment = Alignment.Center,
  ) {
    val useTwoColumns = maxWidth >= 520.dp

    if (useTwoColumns) {
      val illustrationSize =
        if (maxWidth >= 700.dp && stageAvailableHeight >= 320.dp) {
          212.dp
        } else {
          (stageAvailableHeight * 0.72f).coerceIn(140.dp, 188.dp)
        }
      Row(
        modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp).padding(vertical = DipeSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xl, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        HomeEmptyBookEmblem(
          illustrationSize = illustrationSize,
          reduceMotion = reduceMotion,
          idlePhaseProvider = idlePhaseProvider,
          modifier =
            Modifier.graphicsLayer {
              val p = illustrationProgress.value
              alpha = p
              translationY = (1f - p) * riseOffsetPx
            },
        )

        Column(
          modifier = Modifier.weight(1f, fill = false).widthIn(max = 480.dp),
          horizontalAlignment = Alignment.Start,
        ) {
          Column(
            modifier =
              Modifier.graphicsLayer {
                val p = textProgress.value
                alpha = p
                translationY = (1f - p) * buttonRisePx
              },
            verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
          ) {
            Text(
              text = titleText,
              style = MaterialTheme.typography.headlineSmall,
              color = MaterialTheme.colorScheme.onBackground,
              textAlign = TextAlign.Start,
            )
            Text(
              text = bodyText,
              style = DipeTheme.typography.uiBody,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Start,
            )
          }

          Spacer(modifier = Modifier.height(DipeSpacing.md))

          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(DipeSpacing.compact),
            verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
          ) {
            HomeEmptyPrimaryActionButton(
              onClick = onChooseFromLibrary,
              modifier =
                Modifier.graphicsLayer {
                  val p = primaryButtonProgress.value
                  alpha = p
                  translationY = (1f - p) * buttonRisePx
                },
            )
            HomeEmptySecondaryActionButton(
              onClick = onCatalogBook,
              modifier =
                Modifier.graphicsLayer {
                  val p = secondaryButtonProgress.value
                  alpha = p
                  translationY = (1f - p) * buttonRisePx
                },
            )
          }
        }
      }
    } else {
      val illustrationSize = (stageAvailableHeight * 0.34f).coerceIn(148.dp, 184.dp)
      Column(
        modifier = Modifier.fillMaxWidth().widthIn(max = 400.dp).padding(vertical = DipeSpacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        HomeEmptyBookEmblem(
          illustrationSize = illustrationSize,
          reduceMotion = reduceMotion,
          idlePhaseProvider = idlePhaseProvider,
          modifier =
            Modifier.graphicsLayer {
              val p = illustrationProgress.value
              alpha = p
              translationY = (1f - p) * riseOffsetPx
            },
        )

        Spacer(modifier = Modifier.height(DipeSpacing.md))

        Column(
          modifier =
            Modifier.fillMaxWidth().graphicsLayer {
              val p = textProgress.value
              alpha = p
              translationY = (1f - p) * buttonRisePx
            },
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
        ) {
          Text(
            text = titleText,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
          )
          Text(
            text = bodyText,
            style = DipeTheme.typography.uiBody,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
          )
        }

        Spacer(modifier = Modifier.height(DipeSpacing.lg))

        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(DipeSpacing.compact),
        ) {
          HomeEmptyPrimaryActionButton(
            onClick = onChooseFromLibrary,
            modifier =
              Modifier.graphicsLayer {
                val p = primaryButtonProgress.value
                alpha = p
                translationY = (1f - p) * buttonRisePx
              },
          )
          HomeEmptySecondaryActionButton(
            onClick = onCatalogBook,
            modifier =
              Modifier.graphicsLayer {
                val p = secondaryButtonProgress.value
                alpha = p
                translationY = (1f - p) * buttonRisePx
              },
          )
        }
      }
    }
  }
}

@Composable
private fun HomeEmptyPrimaryActionButton(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Button(
    onClick = onClick,
    shape = CircleShape,
    colors =
      ButtonDefaults.buttonColors(
        containerColor = MaterialTheme.colorScheme.secondary,
        contentColor = MaterialTheme.colorScheme.onSecondary,
      ),
    contentPadding = PaddingValues(horizontal = DipeSpacing.lg, vertical = DipeSpacing.compact),
    modifier = modifier.heightIn(min = 48.dp).testTag("home_empty_choose_library_button"),
  ) {
    Text(
      text = stringResource(R.string.home_empty_choose_library),
      style = DipeTheme.typography.uiLabel,
      maxLines = 1,
    )
  }
}

@Composable
private fun HomeEmptySecondaryActionButton(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  OutlinedButton(
    onClick = onClick,
    shape = CircleShape,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    colors =
      ButtonDefaults.outlinedButtonColors(
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
      ),
    contentPadding = PaddingValues(horizontal = DipeSpacing.lg, vertical = DipeSpacing.compact),
    modifier = modifier.heightIn(min = 48.dp).testTag("home_empty_catalog_book_button"),
  ) {
    Text(
      text = stringResource(R.string.home_shortcut_add_volume),
      style = DipeTheme.typography.uiLabel,
      maxLines = 1,
    )
  }
}

@Composable
private fun HomeEmptyBookEmblem(
  illustrationSize: Dp,
  reduceMotion: Boolean,
  idlePhaseProvider: () -> Float,
  modifier: Modifier = Modifier,
) {
  val density = LocalDensity.current
  val maxFloatPx = remember(density) { with(density) { 2.5.dp.toPx() } }

  Box(
    modifier = modifier.size(illustrationSize),
    contentAlignment = Alignment.Center,
  ) {
    EditorialIllustration(
      illustration = DipeEditorialIllustration.EMPTY_LIBRARY,
      modifier =
        Modifier.fillMaxSize()
          .graphicsLayer {
            if (!reduceMotion) {
              val t = idlePhaseProvider()
              val wave = (1f - kotlin.math.cos(t * kotlin.math.PI.toFloat())) * 0.5f
              translationY = (0.5f - wave) * maxFloatPx
            }
          },
      testTag = "home_empty_illustration",
    )
  }
}

