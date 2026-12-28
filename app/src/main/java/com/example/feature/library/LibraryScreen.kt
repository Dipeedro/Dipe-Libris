package com.example.feature.library

import android.content.res.Configuration
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ViewColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.designsystem.DipeMotion.microPressScale
import com.example.core.designsystem.DipeMotionConfig
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.InkColorScheme
import com.example.core.designsystem.SepiaColorScheme
import com.example.core.designsystem.WindowWidthClass
import com.example.core.designsystem.components.BookCoverArtwork
import com.example.core.designsystem.components.BookSpineTile
import com.example.core.designsystem.components.CompactEditorialSearchPill
import com.example.core.designsystem.components.DipeEditorialIllustration
import com.example.core.designsystem.components.EditorialEmptyState
import com.example.core.designsystem.components.EditorialMasthead
import com.example.core.designsystem.components.EditorialMetadataStrip
import com.example.core.designsystem.components.EditorialProgressBar
import com.example.core.designsystem.components.EditorialSurfaceCard
import com.example.core.designsystem.components.MicroMetadataItem
import com.example.core.designsystem.components.MinimalLanguageBadge
import com.example.core.designsystem.components.readingStatusAccentColor
import com.example.core.designsystem.components.readingStatusLabel
import com.example.core.designsystem.components.shouldShowMinimalLanguageBadge
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.CatalogBook
import com.example.core.model.LibrarySortOrder
import com.example.core.model.LibraryViewMode
import com.example.core.model.ReadingStatus
import com.example.core.sensory.SensoryEvent
import com.example.core.sensory.rememberSensoryDispatcher
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged

private const val HEADER_COLLAPSE_ANIM_MS = 300
private const val HEADER_COOLDOWN_MS = 350L
private const val COVER_ENTRANCE_DURATION_MS = 600
private const val VIEW_MODE_PILL_DURATION_MS = 1200L

private const val LIBRARY_CONTENT_ENTER_MS = 170
private const val LIBRARY_CONTENT_EXIT_MS = 120

@Immutable
private data class LibraryControlsPalette(
  val controlAccentColor: Color,
  val filterUnselectedContainer: Color,
  val filterUnselectedText: Color,
  val filterUnselectedIcon: Color,
  val filterSelectedContainer: Color,
  val filterSelectedText: Color,
  val filterSelectedIcon: Color,
)

private val SepiaLibraryControlsPalette =
  LibraryControlsPalette(
    controlAccentColor = Color(0xFFB8A38C),
    filterUnselectedContainer = Color(0xFFF5EFE0),
    filterUnselectedText = Color(0xFFB8A38C),
    filterUnselectedIcon = Color(0xFFB8A38C),
    filterSelectedContainer = Color(0xFFB8A38C),
    filterSelectedText = Color(0xFFFAF8F3),
    filterSelectedIcon = Color(0xFFFAF8F3),
  )

private val PaperLibraryControlsPalette =
  LibraryControlsPalette(
    controlAccentColor = Color(0xFFBCB7AA),
    filterUnselectedContainer = Color(0xFFEDEAE3),
    filterUnselectedText = Color(0xFFBCB7AA),
    filterUnselectedIcon = Color(0xFFBCB7AA),
    filterSelectedContainer = Color(0xFFBCB7AA),
    filterSelectedText = Color(0xFFEDEAE3),
    filterSelectedIcon = Color(0xFFEDEAE3),
  )

private val InkLibraryControlsPalette =
  LibraryControlsPalette(
    controlAccentColor = Color(0xFFB8A38C),
    filterUnselectedContainer = Color(0xFF1A1815),
    filterUnselectedText = Color(0xFFB8A38C),
    filterUnselectedIcon = Color(0xFFB8A38C),
    filterSelectedContainer = Color(0xFF5B3423),
    filterSelectedText = Color(0xFFFAF8F3),
    filterSelectedIcon = Color(0xFFFAF8F3),
  )

@Composable
private fun rememberLibraryControlsPalette(): LibraryControlsPalette {
  val background = MaterialTheme.colorScheme.background
  return remember(background) {
    when (background) {
      InkColorScheme.background -> InkLibraryControlsPalette
      SepiaColorScheme.background -> SepiaLibraryControlsPalette
      else -> PaperLibraryControlsPalette
    }
  }
}

private enum class LibraryHeaderState {
  EXPANDED,
  COLLAPSED,
}

private enum class LibraryBodyStage {
  EMPTY_CATALOG,
  FILTERED_EMPTY,
  GRID,
  LIST,
  SHELF,
  GALLERY,
}

private data class LibraryFilterKey(
  val statusFilter: ReadingStatus? = null,
  val favoriteOnly: Boolean = false,
  val genreFilter: Long? = null,
  val sortOrder: LibrarySortOrder = LibrarySortOrder.RECENTLY_ADDED,
)

private data class LibraryBodyContentKey(
  val stage: LibraryBodyStage,
  val filterKey: LibraryFilterKey,
)

internal fun libraryContentEnterTransition(motion: DipeMotionConfig): EnterTransition =
  if (motion.reduceMotion) {
    EnterTransition.None
  } else {
    fadeIn(animationSpec = motion.standardTween(LIBRARY_CONTENT_ENTER_MS))
  }

internal fun libraryContentExitTransition(motion: DipeMotionConfig): ExitTransition =
  if (motion.reduceMotion) {
    ExitTransition.None
  } else {
    fadeOut(animationSpec = motion.standardTween(LIBRARY_CONTENT_EXIT_MS))
  }

private class LibraryHeaderScrollAccumulator {
  var activeDirection: Int = 0
  var accumulatedPx: Float = 0f
  var cooldownUntilUptimeMs: Long = 0L
  var reservedHeaderHeightPx: Int = 0
  var firstItemSpanPx: Int = 0

  fun reset() {
    activeDirection = 0
    accumulatedPx = 0f
  }
}

@Composable
internal fun LibraryScreen(
  uiState: LibraryUiState,
  widthClass: WindowWidthClass,
  onSearchChange: (String) -> Unit,
  onStatusFilterChange: (ReadingStatus?) -> Unit,
  onSortOrderChange: (LibrarySortOrder) -> Unit,
  onViewModeChange: (LibraryViewMode) -> Unit,
  onOpenAddBook: () -> Unit,
  onOpenBook: (Long) -> Unit,
  onToggleFavorite: (CatalogBook) -> Unit = {},
  modifier: Modifier = Modifier,
  onGenreFilterChange: (Long?) -> Unit = {},
  onUpdateBookStatus: (Long, ReadingStatus) -> Unit = { _, _ -> },
  onDeleteBook: (Long) -> Unit = {},
  onFavoriteFilterChange: (Boolean) -> Unit = {},
  // Marco 2: grid-only shared-element origin. Null keeps the normal open.
  // Args: book, artwork bounds, item index, first visible index/offset
  // (scroll snapshot retained for the Marco 3 return).
  onOpenGridBook: ((CatalogBook, Rect, Int, Int, Int) -> Unit)? = null,
  // Marco 4B: gallery-only shared-element origin, same contract as the
  // grid one. Null keeps the normal open. List/Spine never receive it.
  onOpenGalleryBook: ((CatalogBook, Rect, Int, Int, Int) -> Unit)? = null,
  sharedCoverHiddenWorkId: Long? = null,
  // Marco 3 return: restore scroll, then re-measure the exact origin card.
  sharedCoverReturnRestore: SharedCoverGridRestore? = null,
  sharedCoverReturnTargetWorkId: Long? = null,
  onSharedCoverReturnCardBounds: ((Long, Long?, Rect) -> Unit)? = null,
  onSharedCoverReturnRestored: ((Long) -> Unit)? = null,
  onSharedCoverReturnUnavailable: ((Long) -> Unit)? = null,
) {
  val language = LocalAppLanguage.current
  val density = LocalDensity.current
  val reduceMotion = DipeTheme.motion.reduceMotion
  val sensory = rememberSensoryDispatcher()
  val configuration = LocalConfiguration.current
  val bodyStage =
    when {
      uiState.totalCatalogCount == 0 -> LibraryBodyStage.EMPTY_CATALOG
      uiState.books.isEmpty() -> LibraryBodyStage.FILTERED_EMPTY
      uiState.viewMode == LibraryViewMode.GRID -> LibraryBodyStage.GRID
      uiState.viewMode == LibraryViewMode.LIST -> LibraryBodyStage.LIST
      uiState.viewMode == LibraryViewMode.SHELF -> LibraryBodyStage.SHELF
      else -> LibraryBodyStage.GALLERY
    }
  val activeFilterKey =
    if (
      bodyStage == LibraryBodyStage.EMPTY_CATALOG ||
        bodyStage == LibraryBodyStage.FILTERED_EMPTY
    ) {
      LibraryFilterKey()
    } else {
      LibraryFilterKey(
        statusFilter = uiState.statusFilter,
        favoriteOnly = uiState.favoriteOnly,
        genreFilter = uiState.genreFilter,
        sortOrder = uiState.sortOrder,
      )
    }
  val latestActiveFilterKey by rememberUpdatedState(activeFilterKey)
  val bodyContentKey = LibraryBodyContentKey(stage = bodyStage, filterKey = activeFilterKey)
  val gridStatesByFilter = remember { mutableMapOf<LibraryFilterKey, LazyGridState>() }
  val listStatesByFilter = remember { mutableMapOf<LibraryFilterKey, LazyListState>() }
  val shelfStatesByFilter = remember { mutableMapOf<LibraryFilterKey, LazyListState>() }
  val galleryStatesByFilter = remember { mutableMapOf<LibraryFilterKey, LazyListState>() }
  val gridState =
    remember(activeFilterKey) { gridStatesByFilter.getOrPut(activeFilterKey) { LazyGridState() } }
  val listModeState =
    remember(activeFilterKey) { listStatesByFilter.getOrPut(activeFilterKey) { LazyListState() } }
  val shelfModeState =
    remember(activeFilterKey) { shelfStatesByFilter.getOrPut(activeFilterKey) { LazyListState() } }
  val galleryModeState =
    remember(activeFilterKey) { galleryStatesByFilter.getOrPut(activeFilterKey) { LazyListState() } }
  val activeListState =
    when (uiState.viewMode) {
      LibraryViewMode.LIST -> listModeState
      LibraryViewMode.SHELF -> shelfModeState
      LibraryViewMode.GALLERY -> galleryModeState
      LibraryViewMode.GRID -> listModeState
    }

  // Marco 3/4B: before the return overlay may travel, restore the scroll
  // captured at entry (Grid or Gallery, per the typed origin) so the exact
  // origin card composes and can be re-measured. Filters/sort/view mode
  // live in the ViewModel and are already restored; this only repositions
  // the lazy container of the origin mode. If ordering changed in the
  // detail and the card is not visible after the captured scroll, scroll
  // minimally to the card itself. Bounds are only reported after the
  // restore is applied (appliedReturnGeneration), never from the
  // pre-restore layout. If the card is gone (removed/filtered) or the
  // library is not in the origin mode, report unavailable so the
  // controller falls back cleanly instead of holding the formed overlay.
  var restoredReturnGeneration by remember { mutableStateOf<Long?>(null) }
  var appliedReturnGeneration by remember { mutableStateOf<Long?>(null) }
  val returnTargetPresent =
    sharedCoverReturnRestore != null &&
      uiState.books.any { it.id == sharedCoverReturnRestore.workId }
  LaunchedEffect(
    sharedCoverReturnRestore?.generation,
    uiState.viewMode,
    returnTargetPresent,
    uiState.totalCatalogCount,
  ) {
    val restore = sharedCoverReturnRestore ?: return@LaunchedEffect
    if (restoredReturnGeneration == restore.generation) return@LaunchedEffect
    val expectedMode =
      if (restore.origin == SharedCoverOrigin.GALLERY) {
        LibraryViewMode.GALLERY
      } else {
        LibraryViewMode.GRID
      }
    if (uiState.viewMode != expectedMode) {
      onSharedCoverReturnUnavailable?.invoke(restore.generation)
      return@LaunchedEffect
    }
    val targetIndex = uiState.books.indexOfFirst { it.id == restore.workId }
    if (targetIndex < 0) {
      // Books still loading (empty catalog snapshot) is not proof the card
      // is gone; only a loaded catalog without the target is.
      if (uiState.totalCatalogCount > 0) {
        onSharedCoverReturnUnavailable?.invoke(restore.generation)
      }
      return@LaunchedEffect
    }
    // Same restore contract for both containers; only the state differs.
    val scrollToCaptured: suspend (Int, Int) -> Unit = { index, offset ->
      if (expectedMode == LibraryViewMode.GALLERY) {
        galleryModeState.scrollToItem(index = index, scrollOffset = offset)
      } else {
        gridState.scrollToItem(index = index, scrollOffset = offset)
      }
    }
    val visibleItemIndices: () -> List<Int> = {
      if (expectedMode == LibraryViewMode.GALLERY) {
        galleryModeState.layoutInfo.visibleItemsInfo.map { it.index }
      } else {
        gridState.layoutInfo.visibleItemsInfo.map { it.index }
      }
    }
    scrollToCaptured(
      restore.firstVisibleItemIndex.coerceIn(0, uiState.books.lastIndex),
      restore.firstVisibleItemScrollOffset,
    )
    // Let the restored scroll lay out before judging visibility; checking
    // stale layoutInfo would trigger an unnecessary corrective jump.
    withFrameNanos {}
    withFrameNanos {}
    val corrective =
      sharedCoverReturnCorrectiveScrollIndex(
        targetItemIndex = targetIndex,
        visibleItemIndices = visibleItemIndices(),
        itemCount = uiState.books.size,
      )
    if (corrective != null) {
      scrollToCaptured(corrective, 0)
      withFrameNanos {}
      withFrameNanos {}
    }
    // Mark restored only at the end: if this effect is cancelled midway
    // (key change, recomposition), a later run must retry the restore.
    restoredReturnGeneration = restore.generation
    appliedReturnGeneration = restore.generation
    onSharedCoverReturnRestored?.invoke(restore.generation)
  }

  var showFiltersSheet by remember { mutableStateOf(false) }
  var containerWidthPx by remember { mutableIntStateOf(0) }
  var headerState by rememberSaveable { mutableStateOf(LibraryHeaderState.EXPANDED) }
  val collapseFractionAnim = remember {
    Animatable(if (headerState == LibraryHeaderState.COLLAPSED) 1f else 0f)
  }
  val scrollAccumulator = remember { LibraryHeaderScrollAccumulator() }

  var statusDialogBook by remember { mutableStateOf<CatalogBook?>(null) }
  var deleteConfirmBook by remember { mutableStateOf<CatalogBook?>(null) }

  var modePillMode by remember { mutableStateOf<LibraryViewMode?>(null) }
  var pendingUserViewModeChange by remember { mutableStateOf(false) }

  var initialCoverEntranceDone by rememberSaveable { mutableStateOf(reduceMotion) }
  val screenCoverProgress =
    remember(reduceMotion) { Animatable(if (reduceMotion || initialCoverEntranceDone) 1f else 0f) }
  LaunchedEffect(reduceMotion, uiState.books.isNotEmpty()) {
    if (reduceMotion || initialCoverEntranceDone) {
      screenCoverProgress.snapTo(1f)
      initialCoverEntranceDone = true
    } else if (uiState.books.isNotEmpty()) {
      screenCoverProgress.animateTo(
        targetValue = 1f,
        animationSpec = tween(durationMillis = COVER_ENTRANCE_DURATION_MS, easing = FastOutSlowInEasing),
      )
      initialCoverEntranceDone = true
    }
  }
  val screenCoverProgressProvider: () -> Float =
    remember(screenCoverProgress) { { screenCoverProgress.value } }
  // Marco 4B gate: the cascade's own Animatable is the settled contract
  // (no arbitrary delay). While it runs, artwork bounds do not include
  // the entrance scale/translation, so Gallery taps open normally.
  val screenCoverSettledProvider: () -> Boolean =
    remember(screenCoverProgress) {
      { !screenCoverProgress.isRunning && screenCoverProgress.value >= 1f }
    }

  LaunchedEffect(uiState.viewMode) {
    if (pendingUserViewModeChange) {
      pendingUserViewModeChange = false
      modePillMode = uiState.viewMode
      delay(VIEW_MODE_PILL_DURATION_MS)
      modePillMode = null
    }
  }

  val isGridActive = uiState.viewMode == LibraryViewMode.GRID && uiState.books.isNotEmpty()
  val minDeltaPx = remember(density) { with(density) { 2.dp.toPx() } }
  val collapseDownThresholdPx = remember(density) { with(density) { 56.dp.toPx() } }
  val expandUpThresholdPx = remember(density) { with(density) { 320.dp.toPx() } }
  val topOffsetThresholdPx = remember(density) { with(density) { 8.dp.roundToPx() } }
  val fallbackHeaderHeightPx = remember(density) { with(density) { 96.dp.roundToPx() } }

  LaunchedEffect(headerState, reduceMotion) {
    val target = if (headerState == LibraryHeaderState.COLLAPSED) 1f else 0f
    if (reduceMotion) {
      collapseFractionAnim.snapTo(target)
    } else if (collapseFractionAnim.value != target) {
      collapseFractionAnim.animateTo(
        targetValue = target,
        animationSpec = tween(durationMillis = HEADER_COLLAPSE_ANIM_MS, easing = FastOutSlowInEasing),
      )
    }
  }

  val headerNestedScrollConnection =
    remember(
      isGridActive,
      activeListState,
      uiState.books.isEmpty(),
      minDeltaPx,
      collapseDownThresholdPx,
      expandUpThresholdPx,
      topOffsetThresholdPx,
      fallbackHeaderHeightPx,
    ) {
      object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
          if (uiState.books.isEmpty()) {
            scrollAccumulator.reset()
            return Offset.Zero
          }

          val dy = available.y
          if (abs(dy) < minDeltaPx) {
            return Offset.Zero
          }

          val firstIndex: Int
          val firstOffset: Int
          val canScrollForward: Boolean
          val canScrollBackward: Boolean
          if (isGridActive) {
            firstIndex = gridState.firstVisibleItemIndex
            firstOffset = gridState.firstVisibleItemScrollOffset
            canScrollForward = gridState.canScrollForward
            canScrollBackward = gridState.canScrollBackward
            if (firstIndex == 0) {
              val firstRowItem = gridState.layoutInfo.visibleItemsInfo.firstOrNull()
              if (firstRowItem != null) {
                scrollAccumulator.firstItemSpanPx =
                  firstRowItem.size.height + gridState.layoutInfo.mainAxisItemSpacing
              }
            }
          } else {
            firstIndex = activeListState.firstVisibleItemIndex
            firstOffset = activeListState.firstVisibleItemScrollOffset
            canScrollForward = activeListState.canScrollForward
            canScrollBackward = activeListState.canScrollBackward
            if (firstIndex == 0) {
              val firstListItem = activeListState.layoutInfo.visibleItemsInfo.firstOrNull()
              if (firstListItem != null) {
                scrollAccumulator.firstItemSpanPx =
                  firstListItem.size + activeListState.layoutInfo.mainAxisItemSpacing
              }
            }
          }

          if (!canScrollBackward && !canScrollForward) {
            scrollAccumulator.reset()
            return Offset.Zero
          }

          if ((dy < 0f && !canScrollForward) || (dy > 0f && !canScrollBackward)) {
            scrollAccumulator.reset()
            return Offset.Zero
          }

          val nowMs = SystemClock.uptimeMillis()
          if (collapseFractionAnim.isRunning || nowMs < scrollAccumulator.cooldownUntilUptimeMs) {
            scrollAccumulator.reset()
            return Offset.Zero
          }

          val direction = if (dy < 0f) 1 else -1
          if (direction != scrollAccumulator.activeDirection) {
            scrollAccumulator.accumulatedPx = 0f
            scrollAccumulator.activeDirection = direction
          }
          scrollAccumulator.accumulatedPx += abs(dy)

          val headerGatePx =
            if (scrollAccumulator.reservedHeaderHeightPx > 0) scrollAccumulator.reservedHeaderHeightPx
            else fallbackHeaderHeightPx
          val hasPassedHeader =
            when {
              firstIndex == 0 -> firstOffset >= headerGatePx
              firstIndex == 1 && scrollAccumulator.firstItemSpanPx > 0 ->
                (scrollAccumulator.firstItemSpanPx + firstOffset) >= headerGatePx
              else -> true
            }
          val isAtTop = firstIndex == 0 && firstOffset <= topOffsetThresholdPx

          when (headerState) {
            LibraryHeaderState.EXPANDED -> {
              if (
                scrollAccumulator.activeDirection == 1 &&
                  scrollAccumulator.accumulatedPx >= collapseDownThresholdPx &&
                  hasPassedHeader
              ) {
                headerState = LibraryHeaderState.COLLAPSED
                scrollAccumulator.cooldownUntilUptimeMs = nowMs + HEADER_COOLDOWN_MS
                scrollAccumulator.reset()
              }
            }

            LibraryHeaderState.COLLAPSED -> {
              if (
                isAtTop ||
                  (scrollAccumulator.activeDirection == -1 &&
                    scrollAccumulator.accumulatedPx >= expandUpThresholdPx)
              ) {
                headerState = LibraryHeaderState.EXPANDED
                scrollAccumulator.cooldownUntilUptimeMs = nowMs + HEADER_COOLDOWN_MS
                scrollAccumulator.reset()
              }
            }
          }
          return Offset.Zero
        }
      }
    }

  LaunchedEffect(
    isGridActive,
    activeListState,
    uiState.books.isEmpty(),
    uiState.statusFilter,
    uiState.genreFilter,
    uiState.searchQuery,
  ) {
    if (uiState.books.isEmpty()) {
      scrollAccumulator.reset()
      headerState = LibraryHeaderState.EXPANDED
      return@LaunchedEffect
    }
    snapshotFlow {
        val index =
          if (isGridActive) gridState.firstVisibleItemIndex else activeListState.firstVisibleItemIndex
        val offset =
          if (isGridActive) gridState.firstVisibleItemScrollOffset
          else activeListState.firstVisibleItemScrollOffset
        index == 0 && offset <= topOffsetThresholdPx
      }
      .distinctUntilChanged()
      .collect { atTop ->
        if (atTop && headerState == LibraryHeaderState.COLLAPSED) {
          val waitMs =
            maxOf(0L, scrollAccumulator.cooldownUntilUptimeMs - SystemClock.uptimeMillis())
          if (waitMs > 0L) delay(waitMs)
          while (collapseFractionAnim.isRunning) {
            delay(16L)
          }
          val stillAtTop =
            if (isGridActive) {
              gridState.firstVisibleItemIndex == 0 &&
                gridState.firstVisibleItemScrollOffset <= topOffsetThresholdPx
            } else {
              activeListState.firstVisibleItemIndex == 0 &&
                activeListState.firstVisibleItemScrollOffset <= topOffsetThresholdPx
            }
          if (stillAtTop && headerState == LibraryHeaderState.COLLAPSED) {
            scrollAccumulator.cooldownUntilUptimeMs = SystemClock.uptimeMillis() + HEADER_COOLDOWN_MS
            scrollAccumulator.reset()
            headerState = LibraryHeaderState.EXPANDED
          }
        }
      }
  }

  val collapseFraction = collapseFractionAnim.value

  val activeReadingCount =
    remember(uiState.readingCount, uiState.books, uiState.totalCatalogCount) {
      if (uiState.readingCount > 0) {
        uiState.readingCount
      } else if (
        uiState.statusFilter == null &&
          !uiState.favoriteOnly &&
          uiState.genreFilter == null &&
          uiState.searchQuery.isBlank()
      ) {
        uiState.books.count { it.status == ReadingStatus.READING }
      } else {
        0
      }
    }

  val subtitle =
    if (uiState.totalCatalogCount > 0) {
      val volumesCount = uiState.totalCatalogCount
      val volumesPlural = if (volumesCount == 1) 1 else 2
      val volumesText = pluralStringResource(R.plurals.volumes_count, volumesPlural, volumesCount)
      if (activeReadingCount > 0) {
        stringResource(R.string.library_subtitle_with_reading, volumesText, activeReadingCount)
      } else {
        volumesText
      }
    } else {
      stringResource(R.string.library_empty_body)
    }

  val activeGenre =
    remember(uiState.genreFilter, uiState.availableGenres) {
      uiState.availableGenres.firstOrNull { it.id == uiState.genreFilter }
    }
  val hasActiveSheetBadge =
    uiState.genreFilter != null || uiState.sortOrder != LibrarySortOrder.RECENTLY_ADDED
  val horizontalPadding = DipeSpacing.horizontalMargin(widthClass)

  val spinesPerShelf =
    remember(containerWidthPx, horizontalPadding, density) {
      if (containerWidthPx <= 0) {
        5
      } else {
        val availableWidthDp =
          with(density) { containerWidthPx.toDp() }.coerceAtMost(960.dp) - (horizontalPadding * 2)
        val spineWidthDp = 56.dp
        val shelfInnerWidth = (availableWidthDp - (DipeSpacing.md * 2)).coerceAtLeast(spineWidthDp)
        (((shelfInnerWidth + DipeSpacing.xs) / (spineWidthDp + DipeSpacing.xs)).toInt()).coerceAtLeast(1)
      }
    }

  val handleCycleViewMode: () -> Unit = {
    val nextMode = nextViewMode(uiState.viewMode)
    sensory(SensoryEvent.FilterChipToggled)
    pendingUserViewModeChange = true
    onViewModeChange(nextMode)
  }

  val handleClearAllFilters: () -> Unit = {
    if (uiState.searchQuery.isNotEmpty()) onSearchChange("")
    if (uiState.favoriteOnly) onFavoriteFilterChange(false)
    if (uiState.statusFilter != null) onStatusFilterChange(null)
    if (uiState.genreFilter != null) onGenreFilterChange(null)
  }

  BoxWithConstraints(
    modifier = modifier.fillMaxSize().onSizeChanged { containerWidthPx = it.width },
    contentAlignment = Alignment.TopCenter,
  ) {
    val containerMaxHeight = maxHeight
    val isLandscape =
      (configuration.orientation == Configuration.ORIENTATION_LANDSCAPE && maxWidth >= 380.dp) ||
        (maxWidth > maxHeight && maxWidth >= 440.dp)

    Box(modifier = Modifier.widthIn(max = 960.dp).fillMaxSize()) {
      LibraryHeaderReserveScaffold(
        onHeaderHeightMeasured = { scrollAccumulator.reservedHeaderHeightPx = it },
        header = {
          if (isLandscape) {
            LibraryLandscapeHeader(
              widthClass = widthClass,
              horizontalPadding = horizontalPadding,
              searchQuery = uiState.searchQuery,
              statusFilter = uiState.statusFilter,
              favoriteOnly = uiState.favoriteOnly,
              activeGenreName = activeGenre?.localizedName(language),
              viewMode = uiState.viewMode,
              hasActiveSheetBadge = hasActiveSheetBadge,
              isCollapsed = headerState == LibraryHeaderState.COLLAPSED,
              collapseFraction = collapseFraction,
              onSearchChange = onSearchChange,
              onStatusFilterChange = onStatusFilterChange,
              onFavoriteFilterChange = onFavoriteFilterChange,
              onClearGenreFilter = { onGenreFilterChange(null) },
              onCycleViewMode = handleCycleViewMode,
              onOpenFiltersSheet = { showFiltersSheet = true },
              onOpenAddBook = onOpenAddBook,
            )
          } else {
            LibraryPortraitHeader(
              widthClass = widthClass,
              horizontalPadding = horizontalPadding,
              subtitle = subtitle,
              searchQuery = uiState.searchQuery,
              statusFilter = uiState.statusFilter,
              favoriteOnly = uiState.favoriteOnly,
              activeGenreName = activeGenre?.localizedName(language),
              viewMode = uiState.viewMode,
              hasActiveSheetBadge = hasActiveSheetBadge,
              isCollapsed = headerState == LibraryHeaderState.COLLAPSED,
              collapseFraction = collapseFraction,
              onSearchChange = onSearchChange,
              onStatusFilterChange = onStatusFilterChange,
              onFavoriteFilterChange = onFavoriteFilterChange,
              onClearGenreFilter = { onGenreFilterChange(null) },
              onCycleViewMode = handleCycleViewMode,
              onOpenFiltersSheet = { showFiltersSheet = true },
              onOpenAddBook = onOpenAddBook,
            )
          }
        },
        body = { reservedTopHeight ->
          val listTopPadding =
            reservedTopHeight + if (isLandscape) DipeSpacing.md else 11.dp
          val motion = DipeTheme.motion
          val itemFadeInSpec = remember(motion.reduceMotion) { motion.standardTween<Float>(160) }
          val itemFadeOutSpec = remember(motion.reduceMotion) { motion.standardTween<Float>(120) }
          val itemPlacementSpec =
            remember(motion.reduceMotion) { motion.editorialSpring<androidx.compose.ui.unit.IntOffset>() }
          AnimatedContent(
            targetState = bodyContentKey,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
              if (motion.reduceMotion) {
                EnterTransition.None togetherWith ExitTransition.None
              } else {
                (libraryContentEnterTransition(motion) togetherWith
                  libraryContentExitTransition(motion))
                  .using(SizeTransform(clip = false))
              }
            },
            label = "library_body_stage",
          ) { stageKey ->
            when (stageKey.stage) {
              LibraryBodyStage.EMPTY_CATALOG -> {
                Box(
                  modifier =
                    Modifier.fillMaxSize()
                      .verticalScroll(rememberScrollState())
                      .padding(
                        start = horizontalPadding,
                        end = horizontalPadding,
                        top = listTopPadding,
                        bottom = DipeSpacing.xxl,
                      ),
                  contentAlignment = Alignment.Center,
                ) {
                  EditorialEmptyState(
                    illustration = DipeEditorialIllustration.CATALOGUE_BOOK,
                    illustrationTestTag = "library_empty_catalogue_illustration",
                    title = stringResource(R.string.library_empty_title),
                    body = stringResource(R.string.library_empty_body),
                    actionLabel = stringResource(R.string.library_add_book),
                    actionTestTag = "library_empty_add_button",
                    onAction = onOpenAddBook,
                  )
                }
              }

              LibraryBodyStage.FILTERED_EMPTY -> {
                LibraryFilteredEmptyStage(
                  isLandscape = isLandscape,
                  topReservedPadding = reservedTopHeight,
                  horizontalPadding = horizontalPadding,
                  onShowAll = handleClearAllFilters,
                )
              }

              LibraryBodyStage.GRID -> {
                val columns =
                  when (widthClass) {
                    WindowWidthClass.COMPACT -> 2
                    WindowWidthClass.MEDIUM -> 3
                    WindowWidthClass.EXPANDED -> 4
                  }

                val stageGridState =
                  remember(stageKey.filterKey) {
                    gridStatesByFilter.getOrPut(stageKey.filterKey) { LazyGridState() }
                  }
                DisposableEffect(stageKey.filterKey) {
                  onDispose {
                    if (stageKey.filterKey != latestActiveFilterKey) {
                      gridStatesByFilter.remove(stageKey.filterKey)
                    }
                  }
                }

                // Marco 5 Grid gate viewport: the grid extends behind the
                // occluding header (body is full-size, header placed over
                // it), so the effectively visible region starts below the
                // reserved header height, not at the grid/window top.
                var gridViewportBounds by remember { mutableStateOf<Rect?>(null) }
                val reservedHeaderPx = with(density) { reservedTopHeight.toPx() }
                LazyVerticalGrid(
                  state = stageGridState,
                  columns = GridCells.Fixed(columns),
                  modifier =
                    Modifier.fillMaxSize()
                      .nestedScroll(headerNestedScrollConnection)
                      .onGloballyPositioned {
                        gridViewportBounds = it.sharedCoverRealBoundsInWindow()
                      }
                      .testTag("library_grid"),
                  contentPadding =
                    PaddingValues(
                      start = horizontalPadding,
                      end = horizontalPadding,
                      top = listTopPadding,
                      bottom = DipeSpacing.xxl,
                    ),
                  horizontalArrangement = Arrangement.spacedBy(20.dp),
                  verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                  itemsIndexed(
                    items = uiState.books,
                    key = { _, it -> it.id },
                    contentType = { _, _ -> "grid_book" },
                  ) { index, book ->
                    val onBookClick = remember(book.id, onOpenBook) { { onOpenBook(book.id) } }
                    val gridItemModifier =
                      if (motion.reduceMotion) {
                        Modifier
                      } else {
                        Modifier.animateItem(
                          fadeInSpec = itemFadeInSpec,
                          fadeOutSpec = itemFadeOutSpec,
                          placementSpec = itemPlacementSpec,
                        )
                      }
                    LibraryGridCard(
                      book = book,
                      coverProgressProvider = screenCoverProgressProvider,
                      coverSettledProvider = screenCoverSettledProvider,
                      visibleViewportProvider = {
                        gridViewportBounds?.let { viewport ->
                          viewport.copy(top = viewport.top + reservedHeaderPx)
                        }
                      },
                      onClick = onBookClick,
                      onOpenGridBook =
                        onOpenGridBook?.let { open ->
                          { openedBook, bounds ->
                            open(
                              openedBook,
                              bounds,
                              index,
                              stageGridState.firstVisibleItemIndex,
                              stageGridState.firstVisibleItemScrollOffset,
                            )
                          }
                        },
                      artworkHidden = sharedCoverHiddenWorkId == book.id,
                      // Only report destination bounds after the scroll
                      // restore landed; earlier bounds belong to the
                      // pre-restore layout and would strand the flight.
                      onArtworkBoundsChanged =
                        if (
                          sharedCoverReturnTargetWorkId == book.id &&
                            appliedReturnGeneration != null &&
                            appliedReturnGeneration == sharedCoverReturnRestore?.generation
                        ) {
                          { bounds ->
                            onSharedCoverReturnCardBounds?.invoke(
                              book.id,
                              book.primaryEdition?.id,
                              bounds,
                            )
                          }
                        } else {
                          null
                        },
                      modifier = gridItemModifier,
                    )
                  }
                }
              }

              LibraryBodyStage.LIST -> {
                val stageListState =
                  remember(stageKey.filterKey) {
                    listStatesByFilter.getOrPut(stageKey.filterKey) { LazyListState() }
                  }
                DisposableEffect(stageKey.filterKey) {
                  onDispose {
                    if (stageKey.filterKey != latestActiveFilterKey) {
                      listStatesByFilter.remove(stageKey.filterKey)
                    }
                  }
                }

                LazyColumn(
                  state = stageListState,
                  modifier =
                    Modifier.fillMaxSize()
                      .nestedScroll(headerNestedScrollConnection)
                      .testTag("library_lazy_column"),
                  contentPadding =
                    PaddingValues(
                      start = horizontalPadding,
                      end = horizontalPadding,
                      top = listTopPadding,
                      bottom = DipeSpacing.xxl,
                    ),
                  verticalArrangement = Arrangement.spacedBy(DipeSpacing.compact),
                ) {
                  items(
                    items = uiState.books,
                    key = { it.id },
                    contentType = { "list_book" },
                  ) { book ->
                    val onBookClick = remember(book.id, onOpenBook) { { onOpenBook(book.id) } }
                    val listItemModifier =
                      if (motion.reduceMotion) {
                        Modifier
                      } else {
                        Modifier.animateItem(
                          fadeInSpec = itemFadeInSpec,
                          fadeOutSpec = itemFadeOutSpec,
                          placementSpec = itemPlacementSpec,
                        )
                      }
                    LibraryListRow(
                      book = book,
                      coverProgressProvider = screenCoverProgressProvider,
                      onClick = onBookClick,
                      onChangeStatus = { statusDialogBook = book },
                      onViewDetails = onBookClick,
                      onRemove = { deleteConfirmBook = book },
                      modifier = listItemModifier,
                    )
                  }
                }
              }

              LibraryBodyStage.SHELF -> {
                val availableShelfHeightDp =
                  (containerMaxHeight - listTopPadding - DipeSpacing.xxl).coerceAtLeast(280.dp)
                val desiredShelfCount =
                  ((availableShelfHeightDp.value + 160f) / 286f).toInt().coerceIn(2, 6)
                val shelfRows =
                  remember(uiState.books, spinesPerShelf, desiredShelfCount) {
                    val chunks = uiState.books.chunked(spinesPerShelf)
                    val missingRows = (desiredShelfCount - chunks.size).coerceAtLeast(0)
                    chunks + List(missingRows) { emptyList() }
                  }

                val stageShelfState =
                  remember(stageKey.filterKey) {
                    shelfStatesByFilter.getOrPut(stageKey.filterKey) { LazyListState() }
                  }
                DisposableEffect(stageKey.filterKey) {
                  onDispose {
                    if (stageKey.filterKey != latestActiveFilterKey) {
                      shelfStatesByFilter.remove(stageKey.filterKey)
                    }
                  }
                }

                LazyColumn(
                  state = stageShelfState,
                  modifier =
                    Modifier.fillMaxSize()
                      .nestedScroll(headerNestedScrollConnection)
                      .testTag("library_lazy_column"),
                  contentPadding =
                    PaddingValues(
                      start = horizontalPadding,
                      end = horizontalPadding,
                      top = listTopPadding,
                      bottom = DipeSpacing.xxl,
                    ),
                  verticalArrangement = Arrangement.spacedBy(DipeSpacing.compact),
                ) {
                  itemsIndexed(
                    items = shelfRows,
                    key = { index, row -> row.firstOrNull()?.id ?: "empty_shelf_$index" },
                    contentType = { _, _ -> "shelf_row" },
                  ) { _, shelfBooks ->
                    LibraryShelfRow(
                      shelfBooks = shelfBooks,
                      coverProgressProvider = screenCoverProgressProvider,
                      onOpenBook = onOpenBook,
                    )
                  }
                }
              }

              LibraryBodyStage.GALLERY -> {
                val stageGalleryState =
                  remember(stageKey.filterKey) {
                    galleryStatesByFilter.getOrPut(stageKey.filterKey) { LazyListState() }
                  }
                DisposableEffect(stageKey.filterKey) {
                  onDispose {
                    if (stageKey.filterKey != latestActiveFilterKey) {
                      galleryStatesByFilter.remove(stageKey.filterKey)
                    }
                  }
                }

                LazyColumn(
                  state = stageGalleryState,
                  modifier =
                    Modifier.fillMaxSize()
                      .nestedScroll(headerNestedScrollConnection)
                      .testTag("library_lazy_column"),
                  contentPadding =
                    PaddingValues(
                      start = horizontalPadding,
                      end = horizontalPadding,
                      top = listTopPadding,
                      bottom = DipeSpacing.xxl,
                    ),
                  verticalArrangement = Arrangement.spacedBy(DipeSpacing.compact),
                ) {
                  itemsIndexed(
                    items = uiState.books,
                    key = { _, it -> it.id },
                    contentType = { _, _ -> "gallery_book" },
                  ) { index, book ->
                    val onBookClick = remember(book.id, onOpenBook) { { onOpenBook(book.id) } }
                    val galleryItemModifier =
                      if (motion.reduceMotion) {
                        Modifier
                      } else {
                        Modifier.animateItem(
                          fadeInSpec = itemFadeInSpec,
                          fadeOutSpec = itemFadeOutSpec,
                          placementSpec = itemPlacementSpec,
                        )
                      }
                    LibraryGalleryItem(
                      book = book,
                      coverProgressProvider = screenCoverProgressProvider,
                      coverSettledProvider = screenCoverSettledProvider,
                      onClick = onBookClick,
                      onOpenGalleryBook =
                        onOpenGalleryBook?.let { open ->
                          { openedBook, bounds ->
                            open(
                              openedBook,
                              bounds,
                              index,
                              stageGalleryState.firstVisibleItemIndex,
                              stageGalleryState.firstVisibleItemScrollOffset,
                            )
                          }
                        },
                      artworkHidden = sharedCoverHiddenWorkId == book.id,
                      // Only report destination bounds after the scroll
                      // restore landed, exactly like the Grid card.
                      onArtworkBoundsChanged =
                        if (
                          sharedCoverReturnTargetWorkId == book.id &&
                            appliedReturnGeneration != null &&
                            appliedReturnGeneration == sharedCoverReturnRestore?.generation
                        ) {
                          { bounds ->
                            onSharedCoverReturnCardBounds?.invoke(
                              book.id,
                              book.primaryEdition?.id,
                              bounds,
                            )
                          }
                        } else {
                          null
                        },
                      modifier = galleryItemModifier,
                    )
                  }
                }
              }
            }
          }
        },
      )

      var lastModePillMode by remember { mutableStateOf<LibraryViewMode?>(null) }
      if (modePillMode != null) {
        lastModePillMode = modePillMode
      }

      AnimatedVisibility(
        visible = modePillMode != null,
        enter =
          if (reduceMotion) fadeIn(snap())
          else fadeIn(tween(160, easing = FastOutSlowInEasing)) +
            slideInVertically(tween(180, easing = FastOutSlowInEasing)) { it / 3 },
        exit =
          if (reduceMotion) fadeOut(snap())
          else fadeOut(tween(180, easing = FastOutSlowInEasing)),
        modifier =
          Modifier.align(Alignment.BottomCenter)
            .padding(bottom = DipeSpacing.md),
      ) {
        lastModePillMode?.let { activeMode ->
          val motion = DipeTheme.motion
          Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shadowElevation = 2.dp,
            modifier =
              Modifier.animateContentSize(animationSpec = motion.standardTween(140))
                .semantics { liveRegion = LiveRegionMode.Polite }
                .testTag("library_view_mode_pill"),
          ) {
            AnimatedContent(
              targetState = activeMode,
              transitionSpec = {
                if (motion.reduceMotion) {
                  EnterTransition.None togetherWith ExitTransition.None
                } else {
                  (fadeIn(animationSpec = motion.microInteractionSpec()) togetherWith
                    fadeOut(animationSpec = motion.standardTween(90)))
                    .using(SizeTransform(clip = false))
                }
              },
              label = "library_view_mode_pill_content",
            ) { targetMode ->
              Row(
                modifier = Modifier.padding(horizontal = DipeSpacing.md, vertical = DipeSpacing.sm),
                horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = viewModeIcon(targetMode),
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
                Text(
                  text = viewModePillLabel(targetMode),
                  style = DipeTheme.typography.uiLabel,
                  maxLines = 1,
                  softWrap = false,
                )
              }
            }
          }
        }
      }
    }
  }

  if (showFiltersSheet) {
    LibraryFiltersSheet(
      filteredCount = uiState.books.size,
      genreFilter = uiState.genreFilter,
      availableGenres = uiState.availableGenres,
      sortOrder = uiState.sortOrder,
      onGenreFilterChange = onGenreFilterChange,
      onSortOrderChange = onSortOrderChange,
      onClearFilters = {
        onGenreFilterChange(null)
        onSortOrderChange(LibrarySortOrder.RECENTLY_ADDED)
      },
      onDismiss = { showFiltersSheet = false },
    )
  }

  statusDialogBook?.let { target ->
      AlertDialog(
        onDismissRequest = { statusDialogBook = null },
        shape = MaterialTheme.shapes.large,
        containerColor = DipeTheme.colors.surfaceElevated,
        title = {
          Text(
            text = stringResource(R.string.library_status_dialog_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
          )
        },
        text = {
          Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.xxs)) {
            ReadingStatus.entries.forEach { status ->
              val selected = target.status == status
              Row(
                modifier =
                  Modifier.fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .clickable {
                      onUpdateBookStatus(target.id, status)
                      statusDialogBook = null
                    }
                    .minimumInteractiveComponentSize()
                    .padding(horizontal = DipeSpacing.sm, vertical = DipeSpacing.xs)
                    .testTag("library_status_choice_${status.name.lowercase()}"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Row(
                  horizontalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Box(
                    modifier =
                      Modifier.size(8.dp)
                        .clip(CircleShape)
                        .background(readingStatusAccentColor(status)),
                  )
                  Text(
                    text = readingStatusLabel(status),
                    style = DipeTheme.typography.uiBody,
                    color =
                      if (selected) MaterialTheme.colorScheme.secondary
                      else MaterialTheme.colorScheme.onSurface,
                  )
                }
                if (selected) {
                  Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
            }
          }
        },
        confirmButton = {
          TextButton(onClick = { statusDialogBook = null }) {
            Text(
              text = stringResource(R.string.book_cancel_action),
              style = DipeTheme.typography.uiLabel,
            )
          }
        },
        modifier = Modifier.testTag("library_status_dialog"),
      )
  }

  deleteConfirmBook?.let { target ->
      AlertDialog(
        onDismissRequest = { deleteConfirmBook = null },
        shape = MaterialTheme.shapes.large,
        containerColor = DipeTheme.colors.surfaceElevated,
        title = {
          Text(
            text = stringResource(R.string.book_delete_confirm_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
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
          Button(
            onClick = {
              onDeleteBook(target.id)
              deleteConfirmBook = null
            },
            shape = CircleShape,
            colors =
              ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
              ),
            modifier = Modifier.heightIn(min = 48.dp).testTag("library_delete_confirm_button"),
          ) {
            Text(
              text = stringResource(R.string.book_delete_confirm_action),
              style = DipeTheme.typography.uiLabel,
            )
          }
        },
        dismissButton = {
          TextButton(
            onClick = { deleteConfirmBook = null },
            modifier = Modifier.heightIn(min = 48.dp),
          ) {
            Text(
              text = stringResource(R.string.book_cancel_action),
              style = DipeTheme.typography.uiLabel,
            )
          }
        },
        modifier = Modifier.testTag("library_delete_confirm_dialog"),
      )
  }
}

@Composable
private fun LibraryHeaderReserveScaffold(
  onHeaderHeightMeasured: (Int) -> Unit,
  header: @Composable () -> Unit,
  body: @Composable (reservedHeaderHeight: Dp) -> Unit,
) {
  val density = LocalDensity.current
  SubcomposeLayout(modifier = Modifier.fillMaxSize()) { constraints ->
    val looseConstraints = constraints.copy(minWidth = 0, minHeight = 0)
    val headerPlaceables = subcompose("header", header).map { it.measure(looseConstraints) }
    val headerHeightPx = headerPlaceables.maxOfOrNull { it.height } ?: 0
    onHeaderHeightMeasured(headerHeightPx)
    val headerHeightDp = with(density) { headerHeightPx.toDp() }
    val bodyPlaceables =
      subcompose("body") { body(headerHeightDp) }.map { it.measure(constraints) }

    layout(constraints.maxWidth, constraints.maxHeight) {
      bodyPlaceables.forEach { it.placeRelative(0, 0) }
      headerPlaceables.forEach { it.placeRelative(0, 0) }
    }
  }
}

@Composable
private fun LibraryPortraitHeader(
  widthClass: WindowWidthClass,
  horizontalPadding: Dp,
  subtitle: String,
  searchQuery: String,
  statusFilter: ReadingStatus?,
  favoriteOnly: Boolean,
  activeGenreName: String?,
  viewMode: LibraryViewMode,
  hasActiveSheetBadge: Boolean,
  isCollapsed: Boolean,
  collapseFraction: Float,
  onSearchChange: (String) -> Unit,
  onStatusFilterChange: (ReadingStatus?) -> Unit,
  onFavoriteFilterChange: (Boolean) -> Unit,
  onClearGenreFilter: () -> Unit,
  onCycleViewMode: () -> Unit,
  onOpenFiltersSheet: () -> Unit,
  onOpenAddBook: () -> Unit,
) {
  val density = LocalDensity.current
  val tabletTopSpacing =
    DipeSpacing.editorialHeaderTopSpacing(widthClass = widthClass, isLandscape = false)
  var topSectionHeightPx by remember { mutableIntStateOf(0) }
  val topOffsetPx = collapseFraction * topSectionHeightPx.toFloat()
  val topFadeAlpha = (1f - (collapseFraction * 1.45f)).coerceIn(0f, 1f)
  val isCompactSearch = isCollapsed || collapseFraction > 0.25f
  val searchPlaceholder =
    if (isCompactSearch) stringResource(R.string.library_search_placeholder_compact)
    else stringResource(R.string.library_search_placeholder)

  val buttonSizePx = remember(density) { with(density) { 48.dp.toPx() } }
  val buttonGapPx = remember(density) { with(density) { DipeSpacing.compact.toPx() } }
  val addSlotPx = buttonSizePx + buttonGapPx
  val twoButtonsSlotPx = (buttonSizePx * 2f) + (buttonGapPx * 2f)

  Box(modifier = Modifier.fillMaxWidth().clipToBounds()) {
    // Backdrop surface whose visual bounds move cleanly up with Sticky section (zero height reflow)
    Box(
      modifier =
        Modifier.matchParentSize()
          .graphicsLayer { translationY = -topOffsetPx }
          .background(MaterialTheme.colorScheme.background),
    )

    Column(modifier = Modifier.fillMaxWidth()) {
      // Rows 1 & 2: Title + "+ Catalogar livro" button, and "N livros · M em leitura"
      Column(
        modifier =
          Modifier.fillMaxWidth()
            .onSizeChanged { topSectionHeightPx = it.height }
            .graphicsLayer {
              translationY = -topOffsetPx
              alpha = topFadeAlpha
            }
            .padding(horizontal = horizontalPadding)
            .padding(top = tabletTopSpacing, bottom = DipeSpacing.xs),
      ) {
        EditorialMasthead(
          title = stringResource(R.string.nav_library),
          subtitle = subtitle,
          trailingContent = {
            Button(
              onClick = {
                if (collapseFraction < 0.85f) onOpenAddBook()
              },
              shape = CircleShape,
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = MaterialTheme.colorScheme.secondary,
                  contentColor = MaterialTheme.colorScheme.onSecondary,
                ),
              contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
              modifier = Modifier.minimumInteractiveComponentSize().testTag("library_add_book_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.Add,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(DipeSpacing.xs))
              Text(
                text = stringResource(R.string.library_add_book),
                style = DipeTheme.typography.uiLabel,
                maxLines = 1,
                softWrap = false,
              )
            }
          },
        )
      }

      // Sticky Rows 3 & 4 (total height <= 112.dp when pinned at top)
      Column(
        modifier =
          Modifier.fillMaxWidth()
            .graphicsLayer { translationY = -topOffsetPx }
            .padding(top = DipeSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(11.dp),
      ) {
        // Row 3: Search pill + [Mode] + [Filters] (+ circular [+] appearing on collapse)
        Box(
          modifier =
            Modifier.fillMaxWidth()
              .padding(horizontal = horizontalPadding),
          contentAlignment = Alignment.CenterStart,
        ) {
          val controlsPalette = rememberLibraryControlsPalette()
          CompactEditorialSearchPill(
            query = searchQuery,
            onQueryChange = onSearchChange,
            placeholder = searchPlaceholder,
            clearContentDescription = stringResource(R.string.library_clear_search),
            inputTestTag = "library_search_input",
            imeAction = ImeAction.Done,
            trailingInsetPx = { twoButtonsSlotPx + (collapseFraction * addSlotPx) },
            placeholderOverflowClip = isCompactSearch,
            placeholderColor = controlsPalette.controlAccentColor,
            searchIconColor = controlsPalette.controlAccentColor,
            modifier = Modifier.fillMaxWidth(),
          )

          Row(
            modifier =
              Modifier.align(Alignment.CenterEnd)
                .graphicsLayer {
                  translationX = (1f - collapseFraction) * addSlotPx
                },
            horizontalArrangement = Arrangement.spacedBy(DipeSpacing.compact),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            LibraryViewModeTrigger(
              viewMode = viewMode,
              onCycleViewMode = onCycleViewMode,
            )
            LibraryFiltersTrigger(
              hasActiveSheetBadge = hasActiveSheetBadge,
              onOpenFiltersSheet = onOpenFiltersSheet,
            )
            Spacer(modifier = Modifier.size(48.dp))
          }

          if (collapseFraction > 0.02f) {
            Box(
              modifier =
                Modifier.align(Alignment.CenterEnd)
                  .graphicsLayer {
                    alpha = collapseFraction
                    val s = 0.72f + (0.28f * collapseFraction)
                    scaleX = s
                    scaleY = s
                  },
            ) {
              LibraryCompactAddButton(
                onClick = onOpenAddBook,
                testTag = "library_compact_add_book_button",
                clickable = collapseFraction >= 0.15f,
              )
            }
          }
        }

        // Row 4: Horizontal status filter chips
        LibraryStatusChipsRow(
          horizontalPadding = horizontalPadding,
          statusFilter = statusFilter,
          favoriteOnly = favoriteOnly,
          activeGenreName = activeGenreName,
          onStatusFilterChange = onStatusFilterChange,
          onFavoriteFilterChange = onFavoriteFilterChange,
          onClearGenreFilter = onClearGenreFilter,
        )
      }
    }
  }
}

@Composable
private fun LibraryLandscapeHeader(
  widthClass: WindowWidthClass,
  horizontalPadding: Dp,
  searchQuery: String,
  statusFilter: ReadingStatus?,
  favoriteOnly: Boolean,
  activeGenreName: String?,
  viewMode: LibraryViewMode,
  hasActiveSheetBadge: Boolean,
  isCollapsed: Boolean,
  collapseFraction: Float,
  onSearchChange: (String) -> Unit,
  onStatusFilterChange: (ReadingStatus?) -> Unit,
  onFavoriteFilterChange: (Boolean) -> Unit,
  onClearGenreFilter: () -> Unit,
  onCycleViewMode: () -> Unit,
  onOpenFiltersSheet: () -> Unit,
  onOpenAddBook: () -> Unit,
) {
  val density = LocalDensity.current
  val tabletTopSpacing =
    DipeSpacing.editorialHeaderTopSpacing(widthClass = widthClass, isLandscape = true)
  val titleGapPx = remember(density) { with(density) { DipeSpacing.compact.toPx() } }
  var titleSlotWidthPx by remember { mutableIntStateOf(0) }
  val titleAlpha = (1f - (collapseFraction * 1.45f)).coerceIn(0f, 1f)
  val isCompactSearch = isCollapsed || collapseFraction > 0.25f
  val searchPlaceholder =
    if (isCompactSearch) stringResource(R.string.library_search_placeholder_compact)
    else stringResource(R.string.library_search_placeholder)

  Surface(color = MaterialTheme.colorScheme.background) {
    Box(modifier = Modifier.fillMaxWidth().clipToBounds()) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(top = tabletTopSpacing)
      ) {
        // Row 1 (48dp): Smaller serif "Biblioteca" left (hides on scroll), flexible search center, [Mode][Filters][+] right with uniform 12dp spacing
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPadding),
          horizontalArrangement = Arrangement.spacedBy(DipeSpacing.compact),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
          ) {
            Text(
              text = stringResource(R.string.nav_library),
              style = MaterialTheme.typography.headlineMedium,
              color = MaterialTheme.colorScheme.onBackground,
              maxLines = 1,
              softWrap = false,
              modifier =
                Modifier.onSizeChanged { titleSlotWidthPx = it.width + titleGapPx.toInt() }
                  .graphicsLayer {
                    alpha = titleAlpha
                    translationX = -collapseFraction * (titleSlotWidthPx * 0.55f)
                  },
            )

            val controlsPalette = rememberLibraryControlsPalette()
            CompactEditorialSearchPill(
              query = searchQuery,
              onQueryChange = onSearchChange,
              placeholder = searchPlaceholder,
              clearContentDescription = stringResource(R.string.library_clear_search),
              inputTestTag = "library_search_input",
              imeAction = ImeAction.Done,
              leadingInsetPx = { (1f - collapseFraction) * titleSlotWidthPx.toFloat() },
              placeholderOverflowClip = isCompactSearch,
              placeholderColor = controlsPalette.controlAccentColor,
              searchIconColor = controlsPalette.controlAccentColor,
              modifier = Modifier.fillMaxWidth(),
            )
          }

          Row(
            horizontalArrangement = Arrangement.spacedBy(DipeSpacing.compact),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            LibraryViewModeTrigger(
              viewMode = viewMode,
              onCycleViewMode = onCycleViewMode,
            )
            LibraryFiltersTrigger(
              hasActiveSheetBadge = hasActiveSheetBadge,
              onOpenFiltersSheet = onOpenFiltersSheet,
            )
            LibraryCompactAddButton(
              onClick = onOpenAddBook,
              testTag = "library_add_book_button",
            )
          }
        }

        // Row 2 (48dp): Horizontal status chips with trailing contentPadding (total sticky height = 96dp <= 96dp)
        LibraryStatusChipsRow(
          horizontalPadding = horizontalPadding,
          trailingExtraPadding = DipeSpacing.md,
          statusFilter = statusFilter,
          favoriteOnly = favoriteOnly,
          activeGenreName = activeGenreName,
          onStatusFilterChange = onStatusFilterChange,
          onFavoriteFilterChange = onFavoriteFilterChange,
          onClearGenreFilter = onClearGenreFilter,
        )
      }
    }
  }
}

private val LibraryStatusFilterOptions =
  listOf(
    ReadingStatus.UNREAD,
    ReadingStatus.READING,
    ReadingStatus.FINISHED,
  )

private fun readingStatusFilterIcon(status: ReadingStatus): ImageVector =
  when (status) {
    ReadingStatus.UNREAD -> Icons.Outlined.BookmarkBorder
    ReadingStatus.READING -> Icons.AutoMirrored.Outlined.MenuBook
    ReadingStatus.FINISHED -> Icons.Outlined.CheckCircle
    ReadingStatus.PAUSED, ReadingStatus.ABANDONED -> Icons.Outlined.BookmarkBorder
  }

@Composable
private fun LibraryStatusChipsRow(
  horizontalPadding: Dp,
  statusFilter: ReadingStatus?,
  favoriteOnly: Boolean,
  activeGenreName: String?,
  onStatusFilterChange: (ReadingStatus?) -> Unit,
  onFavoriteFilterChange: (Boolean) -> Unit,
  onClearGenreFilter: () -> Unit,
  trailingExtraPadding: Dp = 0.dp,
) {
  val reduceMotion = DipeTheme.motion.reduceMotion
  val fadeBackgroundColor = MaterialTheme.colorScheme.background
  val controlsPalette = rememberLibraryControlsPalette()

  val statusRowState = rememberLazyListState()
  LaunchedEffect(activeGenreName) {
    if (activeGenreName != null) {
      statusRowState.scrollToItem(0)
    }
  }
  val rightFadeAlpha by
    animateFloatAsState(
      targetValue = if (statusRowState.canScrollForward) 1f else 0f,
      animationSpec =
        if (reduceMotion) snap()
        else tween(durationMillis = 180, easing = FastOutSlowInEasing),
      label = "library_chips_right_fade",
    )

  val motion = DipeTheme.motion

  Box(modifier = Modifier.fillMaxWidth()) {
    LazyRow(
      state = statusRowState,
      contentPadding =
        PaddingValues(
          start = horizontalPadding,
          end = horizontalPadding + trailingExtraPadding,
        ),
      horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (activeGenreName != null) {
        item(key = "active_genre_chip", contentType = "genre_active") {
          val chipModifier =
            if (reduceMotion) {
              Modifier
            } else {
              Modifier.animateItem(
                fadeInSpec = motion.standardTween(160),
                fadeOutSpec = motion.standardTween(120),
                placementSpec = motion.editorialSpring(),
              )
            }
          LibraryFilterPill(
            label = activeGenreName,
            selected = true,
            onClick = onClearGenreFilter,
            trailingIcon = Icons.Outlined.Close,
            trailingIconContentDescription = stringResource(R.string.library_filters_clear),
            selectedContainerColor = controlsPalette.filterSelectedContainer,
            selectedContentColor = controlsPalette.filterSelectedText,
            selectedIconColor = controlsPalette.filterSelectedIcon,
            labelTestTag = "library_active_genre_label",
            modifier = chipModifier.testTag("library_active_genre_chip"),
          )
        }
      }

      item(key = "filter_all", contentType = "status_filter") {
        val chipModifier =
          if (reduceMotion) {
            Modifier
          } else {
            Modifier.animateItem(
              fadeInSpec = motion.standardTween(160),
              fadeOutSpec = motion.standardTween(120),
              placementSpec = motion.editorialSpring(),
            )
          }
        LibraryFilterPill(
          label = stringResource(R.string.library_filter_all),
          selected = statusFilter == null && !favoriteOnly,
          onClick = {
            if (favoriteOnly) onFavoriteFilterChange(false)
            if (statusFilter != null) onStatusFilterChange(null)
          },
          leadingIcon = Icons.AutoMirrored.Outlined.LibraryBooks,
          selectedContainerColor = controlsPalette.filterSelectedContainer,
          selectedContentColor = controlsPalette.filterSelectedText,
          selectedIconColor = controlsPalette.filterSelectedIcon,
          unselectedContainerColor = controlsPalette.filterUnselectedContainer,
          unselectedContentColor = controlsPalette.filterUnselectedText,
          unselectedIconColor = controlsPalette.filterUnselectedIcon,
          leadingIconTestTag = "library_filter_icon_all",
          labelTestTag = "library_filter_label_all",
          modifier = chipModifier.testTag("library_filter_all"),
        )
      }

      items(LibraryStatusFilterOptions, key = { it.name }, contentType = { "status_filter" }) { status ->
        val selected = !favoriteOnly && statusFilter == status
        val key = status.name.lowercase()
        val chipModifier =
          if (reduceMotion) {
            Modifier
          } else {
            Modifier.animateItem(
              fadeInSpec = motion.standardTween(160),
              fadeOutSpec = motion.standardTween(120),
              placementSpec = motion.editorialSpring(),
            )
          }
        LibraryFilterPill(
          label = readingStatusLabel(status),
          selected = selected,
          onClick = {
            val nextStatus = if (selected) null else status
            if (favoriteOnly) onFavoriteFilterChange(false)
            if (statusFilter != nextStatus) onStatusFilterChange(nextStatus)
          },
          leadingIcon = readingStatusFilterIcon(status),
          selectedContainerColor = controlsPalette.filterSelectedContainer,
          selectedContentColor = controlsPalette.filterSelectedText,
          selectedIconColor = controlsPalette.filterSelectedIcon,
          unselectedContainerColor = controlsPalette.filterUnselectedContainer,
          unselectedContentColor = controlsPalette.filterUnselectedText,
          unselectedIconColor = controlsPalette.filterUnselectedIcon,
          leadingIconTestTag = "library_filter_icon_$key",
          labelTestTag = "library_filter_label_$key",
          modifier = chipModifier.testTag("library_filter_$key"),
        )
      }

      item(key = "filter_favorite", contentType = "status_filter") {
        val chipModifier =
          if (reduceMotion) {
            Modifier
          } else {
            Modifier.animateItem(
              fadeInSpec = motion.standardTween(160),
              fadeOutSpec = motion.standardTween(120),
              placementSpec = motion.editorialSpring(),
            )
          }
        LibraryFilterPill(
          label = stringResource(R.string.library_filter_favorite),
          selected = favoriteOnly,
          onClick = {
            val next = !favoriteOnly
            onFavoriteFilterChange(next)
            if (next && statusFilter != null) {
              onStatusFilterChange(null)
            }
          },
          leadingIcon = Icons.Outlined.FavoriteBorder,
          selectedContainerColor = controlsPalette.filterSelectedContainer,
          selectedContentColor = controlsPalette.filterSelectedText,
          selectedIconColor = controlsPalette.filterSelectedIcon,
          unselectedContainerColor = controlsPalette.filterUnselectedContainer,
          unselectedContentColor = controlsPalette.filterUnselectedText,
          unselectedIconColor = controlsPalette.filterUnselectedIcon,
          leadingIconTestTag = "library_filter_icon_favorite",
          labelTestTag = "library_filter_label_favorite",
          modifier = chipModifier.testTag("library_filter_favorite"),
        )
      }
    }

    Spacer(
      modifier =
        Modifier.matchParentSize()
          .graphicsLayer { alpha = rightFadeAlpha }
          .drawWithCache {
            val fadeWidthPx = 32.dp.toPx().coerceAtMost(size.width)
            val startX = (size.width - fadeWidthPx).coerceAtLeast(0f)
            val brush =
              Brush.horizontalGradient(
                colors = listOf(Color.Transparent, fadeBackgroundColor),
                startX = startX,
                endX = size.width,
              )
            onDrawBehind {
              if (fadeWidthPx > 0f && size.height > 0f) {
                drawRect(
                  brush = brush,
                  topLeft = Offset(startX, 0f),
                  size = Size(fadeWidthPx, size.height),
                )
              }
            }
          },
    )
  }
}

@Composable
private fun LibraryViewModeTrigger(
  viewMode: LibraryViewMode,
  onCycleViewMode: () -> Unit,
) {
  val motion = DipeTheme.motion
  val controlsPalette = rememberLibraryControlsPalette()
  val nextMode = nextViewMode(viewMode)
  val interactionSource = remember { MutableInteractionSource() }
  val isPressed by interactionSource.collectIsPressedAsState()

  Surface(
    onClick = onCycleViewMode,
    interactionSource = interactionSource,
    shape = CircleShape,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentColor = controlsPalette.controlAccentColor,
    modifier =
      Modifier.size(48.dp)
        .microPressScale(isPressed = isPressed, scaleDown = 0.94f)
        .testTag("library_view_mode_trigger"),
  ) {
    Box(contentAlignment = Alignment.Center) {
      AnimatedContent(
        targetState = nextMode,
        transitionSpec = {
          if (motion.reduceMotion) {
            EnterTransition.None togetherWith ExitTransition.None
          } else {
            (fadeIn(animationSpec = motion.microInteractionSpec()) +
              scaleIn(animationSpec = motion.microInteractionSpec(), initialScale = 0.84f)) togetherWith
              (fadeOut(animationSpec = motion.standardTween(90)) +
                scaleOut(animationSpec = motion.standardTween(90), targetScale = 0.84f))
          }
        },
        label = "library_view_mode_trigger_icon",
      ) { targetMode ->
        Icon(
          imageVector = viewModeIcon(targetMode),
          tint = controlsPalette.controlAccentColor,
          contentDescription = stringResource(R.string.library_view_mode_cd),
          modifier = Modifier.size(20.dp),
        )
      }
    }
  }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun LibraryFiltersTrigger(
  hasActiveSheetBadge: Boolean,
  onOpenFiltersSheet: () -> Unit,
) {
  val motion = DipeTheme.motion
  val controlsPalette = rememberLibraryControlsPalette()
  val interactionSource = remember { MutableInteractionSource() }
  val isPressed by interactionSource.collectIsPressedAsState()

  val containerColorState =
    animateColorAsState(
      targetValue =
        if (hasActiveSheetBadge) MaterialTheme.colorScheme.secondaryContainer
        else MaterialTheme.colorScheme.surfaceContainerLow,
      animationSpec = motion.standardTween(180),
      label = "library_filters_trigger_bg",
    )
  val contentColorState =
    animateColorAsState(
      targetValue =
        if (hasActiveSheetBadge) MaterialTheme.colorScheme.secondary
        else controlsPalette.controlAccentColor,
      animationSpec = motion.standardTween(180),
      label = "library_filters_trigger_fg",
    )
  val contentColorProducer = remember(contentColorState) { ColorProducer { contentColorState.value } }

  Box(
    contentAlignment = Alignment.Center,
    modifier =
      Modifier.size(48.dp)
        .microPressScale(isPressed = isPressed, scaleDown = 0.94f)
        .clip(CircleShape)
        .drawBehind { drawCircle(color = containerColorState.value) }
        .clickable(
          interactionSource = interactionSource,
          indication = LocalIndication.current,
          role = androidx.compose.ui.semantics.Role.Button,
          onClick = onOpenFiltersSheet,
        )
        .testTag("library_sort_button"),
  ) {
    Icon(
      painter = rememberVectorPainter(Icons.Outlined.Tune),
      tint = contentColorProducer,
      contentDescription = stringResource(R.string.library_filters_cd),
      modifier = Modifier.size(20.dp),
    )
  }
}

@Composable
private fun LibraryCompactAddButton(
  onClick: () -> Unit,
  testTag: String,
  clickable: Boolean = true,
) {
  if (clickable) {
    Surface(
      onClick = onClick,
      shape = CircleShape,
      color = MaterialTheme.colorScheme.secondary,
      contentColor = MaterialTheme.colorScheme.onSecondary,
      modifier =
        Modifier.size(48.dp)
          .testTag(testTag),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = Icons.Outlined.Add,
          contentDescription = stringResource(R.string.library_add_book),
          modifier = Modifier.size(20.dp),
        )
      }
    }
  } else {
    Surface(
      shape = CircleShape,
      color = MaterialTheme.colorScheme.secondary,
      contentColor = MaterialTheme.colorScheme.onSecondary,
      modifier =
        Modifier.size(48.dp)
          .testTag(testTag),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = Icons.Outlined.Add,
          contentDescription = stringResource(R.string.library_add_book),
          modifier = Modifier.size(20.dp),
        )
      }
    }
  }
}

@Composable
private fun LibraryFilteredEmptyStage(
  isLandscape: Boolean,
  topReservedPadding: Dp,
  horizontalPadding: Dp,
  onShowAll: () -> Unit,
) {
  Box(
    modifier =
      Modifier.fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(
          start = horizontalPadding,
          end = horizontalPadding,
          top = topReservedPadding + DipeSpacing.md,
          bottom = DipeSpacing.xl,
        )
        .testTag("library_filtered_empty_stage"),
    contentAlignment = Alignment.Center,
  ) {
    if (isLandscape) {
      Row(
        modifier = Modifier.widthIn(max = 520.dp),
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.lg, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier =
            Modifier.size(72.dp)
              .clip(CircleShape)
              .background(MaterialTheme.colorScheme.secondaryContainer),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Outlined.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(30.dp),
          )
        }
        Column(
          horizontalAlignment = Alignment.Start,
          verticalArrangement = Arrangement.spacedBy(DipeSpacing.md),
        ) {
          Text(
            text = stringResource(R.string.library_empty_filtered_new_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Start,
          )
          Button(
            onClick = onShowAll,
            shape = CircleShape,
            colors =
              ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary,
              ),
            contentPadding = PaddingValues(horizontal = DipeSpacing.lg, vertical = DipeSpacing.compact),
            modifier = Modifier.heightIn(min = 48.dp).testTag("library_empty_show_all_button"),
          ) {
            Text(
              text = stringResource(R.string.library_empty_filtered_show_all),
              style = DipeTheme.typography.uiLabel,
              maxLines = 1,
            )
          }
        }
      }
    } else {
      Column(
        modifier = Modifier.fillMaxWidth().widthIn(max = 360.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(DipeSpacing.md),
      ) {
        Box(
          modifier =
            Modifier.size(76.dp)
              .clip(CircleShape)
              .background(MaterialTheme.colorScheme.secondaryContainer),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Outlined.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(32.dp),
          )
        }
        Text(
          text = stringResource(R.string.library_empty_filtered_new_title),
          style = MaterialTheme.typography.headlineSmall,
          color = MaterialTheme.colorScheme.onBackground,
          textAlign = TextAlign.Center,
        )
        Button(
          onClick = onShowAll,
          shape = CircleShape,
          colors =
            ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.secondary,
              contentColor = MaterialTheme.colorScheme.onSecondary,
            ),
          contentPadding = PaddingValues(horizontal = DipeSpacing.lg, vertical = DipeSpacing.compact),
          modifier = Modifier.heightIn(min = 48.dp).testTag("library_empty_show_all_button"),
        ) {
          Text(
            text = stringResource(R.string.library_empty_filtered_show_all),
            style = DipeTheme.typography.uiLabel,
            maxLines = 1,
          )
        }
      }
    }
  }
}

private fun nextViewMode(current: LibraryViewMode): LibraryViewMode =
  when (current) {
    LibraryViewMode.GRID -> LibraryViewMode.LIST
    LibraryViewMode.LIST -> LibraryViewMode.SHELF
    LibraryViewMode.SHELF -> LibraryViewMode.GALLERY
    LibraryViewMode.GALLERY -> LibraryViewMode.GRID
  }

@Composable
private fun viewModeIcon(mode: LibraryViewMode) =
  when (mode) {
    LibraryViewMode.GRID -> Icons.Outlined.GridView
    LibraryViewMode.LIST -> Icons.AutoMirrored.Outlined.ViewList
    LibraryViewMode.SHELF -> Icons.Outlined.ViewColumn
    LibraryViewMode.GALLERY -> Icons.Outlined.PhotoLibrary
  }

@Composable
private fun viewModePillLabel(mode: LibraryViewMode): String =
  when (mode) {
    LibraryViewMode.GRID -> stringResource(R.string.library_view_grid)
    LibraryViewMode.LIST -> stringResource(R.string.library_view_list)
    LibraryViewMode.SHELF -> stringResource(R.string.library_view_shelf)
    LibraryViewMode.GALLERY -> stringResource(R.string.library_view_mode_pill_gallery)
  }

@Composable
private fun LibraryGridCard(
  book: CatalogBook,
  coverProgressProvider: () -> Float,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  onOpenGridBook: ((CatalogBook, Rect) -> Unit)? = null,
  artworkHidden: Boolean = false,
  onArtworkBoundsChanged: ((Rect) -> Unit)? = null,
  coverSettledProvider: () -> Boolean = { true },
  visibleViewportProvider: () -> Rect? = { null },
) {
  var artworkBoundsInWindow by remember(book.id) { mutableStateOf<Rect?>(null) }
  // Marco 3: when this card becomes the return destination after scroll
  // restore, report the already-measured bounds even if layout does not
  // change again; onGloballyPositioned alone might never refire.
  val reportArtworkBounds = onArtworkBoundsChanged != null
  LaunchedEffect(reportArtworkBounds, artworkBoundsInWindow) {
    if (reportArtworkBounds) {
      artworkBoundsInWindow?.let { bounds -> onArtworkBoundsChanged?.invoke(bounds) }
    }
  }
  val showActiveProgress =
    (book.status == ReadingStatus.READING || book.status == ReadingStatus.PAUSED) &&
      book.activeProgressPercent != null

  // Window size for the Marco 5 visibility gate, same coordinate space
  // as the real artwork bounds (see Gallery item).
  val configuration = LocalConfiguration.current
  val density = LocalDensity.current
  val windowWidthPx = with(density) { configuration.screenWidthDp.dp.toPx() }.toInt()
  val windowHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }.toInt()
  Box(
    modifier =
      modifier
        .clickable {
          // Marco 5 Grid gate: cinema only with the entrance cascade
          // settled (bounds exclude its scale/translation) and at least
          // 70% of the real cover area visible in window+viewport.
          // Below that, natural opening: no overlay, formation, flash
          // or delay, and back/scroll behave normally.
          val bounds = artworkBoundsInWindow
          if (
            onOpenGridBook != null &&
              bounds != null &&
              coverSettledProvider() &&
              sharedCoverGridEntryAllowed(
                bounds,
                windowWidthPx,
                windowHeightPx,
                visibleViewportProvider(),
              )
          ) {
            onOpenGridBook(book, bounds)
          } else {
            onClick()
          }
        }
        .testTag("library_grid_book_${book.id}"),
  ) {
    BookCoverArtwork(
      title = book.title,
      author = book.author,
      coverUri = book.coverUri,
      elevated = true,
      shadowElevation = 8.dp,
      // Marco 3.2: same stable identity + page count the detail adapter
      // gives the Stage, so the card already carries the book's patina
      // and weave before formation starts.
      materialIdentityKey = "work-${book.work.id}-edition-${book.primaryEdition?.id ?: 0L}",
      materialTotalPages = book.primaryEdition?.totalPages?.takeIf { it > 0 },
      entranceKey = "lib_grid_${book.id}",
      entranceProgress = coverProgressProvider,
      bottomProgressPercent = if (showActiveProgress) book.activeProgressPercent else null,
      // Match Gallery widthHintDp so GRID <-> GALLERY shares decoded Coil memory-cache entries.
      widthHintDp = 196.dp,
      modifier =
        Modifier.fillMaxWidth()
          .onGloballyPositioned {
            // Marco 5: real unclipped bounds (position+size).
            // boundsInWindow() pre-clips to the window, which made a
            // partially off-screen cover look like a smaller fully
            // visible one and seeded flights from a squashed rect.
            val bounds = it.sharedCoverRealBoundsInWindow()
            artworkBoundsInWindow = bounds
            onArtworkBoundsChanged?.invoke(bounds)
          }
          .graphicsLayer { alpha = if (artworkHidden) 0f else 1f },
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibraryListRow(
  book: CatalogBook,
  coverProgressProvider: () -> Float,
  onClick: () -> Unit,
  onChangeStatus: () -> Unit,
  onViewDetails: () -> Unit,
  onRemove: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val language = LocalAppLanguage.current
  val statusColor = readingStatusAccentColor(book.status)
  val showActiveProgress =
    (book.status == ReadingStatus.READING || book.status == ReadingStatus.PAUSED) &&
      book.activeProgressPercent != null
  var menuExpanded by remember { mutableStateOf(false) }

  EditorialSurfaceCard(
    modifier = modifier.testTag("library_list_book_${book.id}"),
    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    shape = MaterialTheme.shapes.medium,
    contentPadding = PaddingValues(DipeSpacing.md),
    onClick = onClick,
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.compact),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        BookCoverArtwork(
          title = book.title,
          author = book.author,
          coverUri = book.coverUri,
          compact = true,
          elevated = true,
          shadowElevation = 8.dp,
          entranceKey = "lib_list_${book.id}",
          entranceProgress = coverProgressProvider,
          widthHintDp = 50.dp,
          modifier = Modifier.width(50.dp),
        )
        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = book.title,
              style = DipeTheme.typography.bookListTitle,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f),
            )
            MinimalLanguageBadge(
              languageTag = book.primaryEdition?.language,
              hideIfMatchesAppLanguage = true,
            )
          }
          Text(
            text = book.author,
            style = DipeTheme.typography.bookAuthor,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )

          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(DipeSpacing.xxs),
          ) {
            Row(
              horizontalArrangement = Arrangement.spacedBy(5.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(statusColor))
              val statusStr =
                if (showActiveProgress) {
                  "${readingStatusLabel(book.status)} · ${LocaleManager.formatPercent(book.activeProgressPercent!!, language)}"
                } else {
                  readingStatusLabel(book.status)
                }
              Text(
                text = statusStr,
                style = DipeTheme.typography.monoMetadata.copy(fontSize = 11.5.sp),
                color = statusColor,
                maxLines = 2,
              )
            }

            book.totalPages?.let { pages ->
              MicroMetadataItem(
                icon = Icons.AutoMirrored.Outlined.MenuBook,
                text = "${LocaleManager.formatInteger(pages, language)} p.",
              )
            }

            if (book.editionCount > 1) {
              MicroMetadataItem(
                icon = Icons.Outlined.Layers,
                text = pluralStringResource(R.plurals.editions_short_count, book.editionCount, book.editionCount),
              )
            }
          }
        }
        Box {
          IconButton(
            onClick = { menuExpanded = true },
            modifier =
              Modifier.minimumInteractiveComponentSize().testTag("library_list_more_${book.id}"),
          ) {
            Icon(
              imageVector = Icons.Outlined.MoreVert,
              contentDescription = stringResource(R.string.cd_book_actions),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          val menuContainerColor = Color(0xFFE8DEC6)
          val menuContentColor = Color(0xFF7B6E5D)
          val menuItemColors =
            MenuDefaults.itemColors(
              textColor = menuContentColor,
              leadingIconColor = menuContentColor,
            )

          DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            shape = MaterialTheme.shapes.large,
            containerColor = menuContainerColor,
          ) {
            DropdownMenuItem(
              colors = menuItemColors,
              leadingIcon = {
                Icon(
                  painter = painterResource(R.drawable.ic_menu_status),
                  contentDescription = null,
                  tint = menuContentColor,
                  modifier = Modifier.size(18.dp),
                )
              },
              text = {
                Text(
                  text = stringResource(R.string.library_row_action_status),
                  style = DipeTheme.typography.uiLabel,
                  color = menuContentColor,
                )
              },
              onClick = {
                menuExpanded = false
                onChangeStatus()
              },
              modifier = Modifier.testTag("library_list_action_status_${book.id}"),
            )
            DropdownMenuItem(
              colors = menuItemColors,
              leadingIcon = {
                Icon(
                  painter = painterResource(R.drawable.ic_menu_details),
                  contentDescription = null,
                  tint = menuContentColor,
                  modifier = Modifier.size(18.dp),
                )
              },
              text = {
                Text(
                  text = stringResource(R.string.library_row_action_details),
                  style = DipeTheme.typography.uiLabel,
                  color = menuContentColor,
                )
              },
              onClick = {
                menuExpanded = false
                onViewDetails()
              },
              modifier = Modifier.testTag("library_list_action_details_${book.id}"),
            )
            DropdownMenuItem(
              colors = menuItemColors,
              leadingIcon = {
                Icon(
                  painter = painterResource(R.drawable.ic_menu_remove),
                  contentDescription = null,
                  tint = menuContentColor,
                  modifier = Modifier.size(18.dp),
                )
              },
              text = {
                Text(
                  text = stringResource(R.string.library_row_action_remove),
                  style = DipeTheme.typography.uiLabel,
                  color = menuContentColor,
                )
              },
              onClick = {
                menuExpanded = false
                onRemove()
              },
              modifier = Modifier.testTag("library_list_action_remove_${book.id}"),
            )
          }
        }
      }

      if (showActiveProgress) {
        EditorialProgressBar(progressPercent = book.activeProgressPercent!!, height = 2.dp)
      }
    }
  }
}

@Composable
private fun LibraryShelfRow(
  shelfBooks: List<CatalogBook>,
  coverProgressProvider: () -> Float,
  onOpenBook: (Long) -> Unit,
) {
  Column(
    modifier = Modifier.fillMaxWidth().padding(top = DipeSpacing.sm, bottom = DipeSpacing.sm),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = DipeSpacing.md),
      horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
      verticalAlignment = Alignment.Bottom,
    ) {
      if (shelfBooks.isEmpty()) {
        Spacer(modifier = Modifier.height(224.dp))
      } else {
        shelfBooks.forEach { book ->
          val spineHeight =
            remember(book.title) { (224 + ((book.title.hashCode() and Int.MAX_VALUE) % 36)).dp }
          val onBookClick = remember(book.id, onOpenBook) { { onOpenBook(book.id) } }
          BookSpineTile(
            title = book.title,
            author = book.author,
            height = spineHeight,
            width = 56.dp,
            hasActiveReading = book.status == ReadingStatus.READING,
            hasMultipleCopies = book.copyCount > 1,
            elevated = true,
            shadowElevation = 8.dp,
            entranceKey = "lib_shelf_${book.id}",
            entranceProgress = coverProgressProvider,
            modifier =
              Modifier.clickable(onClick = onBookClick)
                .testTag("library_shelf_book_${book.id}"),
          )
        }
      }
    }
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .height(6.dp)
          .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    )
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .height(3.dp)
          .background(MaterialTheme.colorScheme.surfaceContainerLow),
    )
  }
}

@Composable
private fun LibraryGalleryItem(
  book: CatalogBook,
  coverProgressProvider: () -> Float,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  coverSettledProvider: () -> Boolean = { true },
  onOpenGalleryBook: ((CatalogBook, Rect) -> Unit)? = null,
  artworkHidden: Boolean = false,
  onArtworkBoundsChanged: ((Rect) -> Unit)? = null,
) {
  val language = LocalAppLanguage.current
  var artworkBoundsInWindow by remember(book.id) { mutableStateOf<Rect?>(null) }
  // Marco 4B: when this item becomes the return destination after scroll
  // restore, report the already-measured bounds even if layout does not
  // change again; onGloballyPositioned alone might never refire.
  val reportArtworkBounds = onArtworkBoundsChanged != null
  LaunchedEffect(reportArtworkBounds, artworkBoundsInWindow) {
    if (reportArtworkBounds) {
      artworkBoundsInWindow?.let { bounds -> onArtworkBoundsChanged?.invoke(bounds) }
    }
  }
  // Window size for the visibility gate (this Compose version has no
  // WindowInfo.containerSize); boundsInWindow shares this coordinate
  // space, and the gate only needs the effectively-visible fraction.
  val configuration = LocalConfiguration.current
  val density = LocalDensity.current
  val windowWidthPx = with(density) { configuration.screenWidthDp.dp.toPx() }.toInt()
  val windowHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }.toInt()
  val pagesValue =
    book.totalPages?.let { LocaleManager.formatInteger(it, language) }
      ?: stringResource(R.string.book_detail_unspecified)
  val yearValue = book.publicationYear?.toString() ?: stringResource(R.string.book_detail_unspecified)
  val statusValue = readingStatusLabel(book.status)
  val showActiveProgress =
    (book.status == ReadingStatus.READING || book.status == ReadingStatus.PAUSED) &&
      book.activeProgressPercent != null

  EditorialSurfaceCard(
    modifier = modifier.testTag("library_gallery_book_${book.id}"),
    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    contentPadding = PaddingValues(horizontal = DipeSpacing.lg, vertical = DipeSpacing.xl),
    onClick = {
      // Marco 4B: the whole card is clickable, so the shared opening
      // needs both gates: entrance cascade settled (real Animatable
      // state, no delay) and the artwork effectively visible in the
      // window. A metadata tap with the cover off-screen, or any tap
      // during the cascade, opens normally without capturing bounds.
      val bounds = artworkBoundsInWindow
      if (
        onOpenGalleryBook != null &&
          bounds != null &&
          coverSettledProvider() &&
          sharedCoverBoundsVisibleInWindow(bounds, windowWidthPx, windowHeightPx)
      ) {
        onOpenGalleryBook(book, bounds)
      } else {
        onClick()
      }
    },
  ) {
    Column(
      modifier = Modifier.fillMaxWidth(),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(DipeSpacing.lg),
    ) {
      BookCoverArtwork(
        title = book.title,
        author = book.author,
        coverUri = book.coverUri,
        elevated = true,
        shadowElevation = 8.dp,
        // Marco 3.2: same material identity as the Grid card/Stage.
        materialIdentityKey = "work-${book.work.id}-edition-${book.primaryEdition?.id ?: 0L}",
        materialTotalPages = book.primaryEdition?.totalPages?.takeIf { it > 0 },
        entranceKey = "lib_gallery_${book.id}",
        entranceProgress = coverProgressProvider,
        widthHintDp = 196.dp,
        modifier =
          Modifier.width(196.dp)
            .onGloballyPositioned {
              val bounds = it.boundsInWindow()
              artworkBoundsInWindow = bounds
              onArtworkBoundsChanged?.invoke(bounds)
            }
            .graphicsLayer { alpha = if (artworkHidden) 0f else 1f },
      )
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
      ) {
        Text(
          text = book.title,
          style = MaterialTheme.typography.headlineLarge,
          color = MaterialTheme.colorScheme.onBackground,
          textAlign = TextAlign.Center,
        )
        Text(
          text = book.author,
          style = DipeTheme.typography.bookAuthor,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )
        val showGalleryBadge =
          remember(book.primaryEdition?.language, language) {
            shouldShowMinimalLanguageBadge(
              languageTag = book.primaryEdition?.language,
              appLanguage = language,
              hideIfMatchesAppLanguage = true,
            )
          }
        if (showGalleryBadge || book.editionCount > 1) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            MinimalLanguageBadge(
              languageTag = book.primaryEdition?.language,
              hideIfMatchesAppLanguage = true,
            )
            if (book.editionCount > 1) {
              MicroMetadataItem(
                icon = Icons.Outlined.Layers,
                text =
                  pluralStringResource(
                    R.plurals.editions_short_count,
                    book.editionCount,
                    book.editionCount,
                  ),
              )
            }
          }
        }
      }

      if (showActiveProgress) {
        Column(
          modifier = Modifier.widthIn(max = 260.dp).fillMaxWidth(),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
        ) {
          EditorialProgressBar(progressPercent = book.activeProgressPercent!!, height = 3.dp)
          Text(
            text = LocaleManager.formatPercent(book.activeProgressPercent!!, language),
            style = DipeTheme.typography.monoMetadata,
            color = MaterialTheme.colorScheme.secondary,
          )
        }
      }

      EditorialMetadataStrip(
        items =
          listOf(
            stringResource(R.string.book_detail_status_label) to statusValue,
            stringResource(R.string.book_detail_pages_label) to pagesValue,
            stringResource(R.string.book_detail_year_label) to yearValue,
          ),
        modifier = Modifier.widthIn(max = 420.dp),
      )
    }
  }
}
