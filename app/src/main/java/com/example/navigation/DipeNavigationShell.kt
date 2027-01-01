package com.example.navigation

import androidx.activity.compose.BackHandler
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.R
import com.example.core.designsystem.DipeElevation
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.EndSquircleShape
import com.example.core.designsystem.TopSquircleShape
import com.example.core.designsystem.WindowWidthClass
import com.example.core.dev.DevToolsBridge
import com.example.core.di.AppContainer
import com.example.core.history.HistoryRepository
import com.example.core.model.LibraryViewMode
import com.example.core.model.ReadingStatus
import com.example.core.sensory.SensoryEvent
import com.example.core.sensory.rememberSensoryDispatcher
import com.example.core.ui.dipeFactory
import com.example.feature.devmode.DevAuthorDiagnosticScreen
import com.example.feature.devmode.DevBuildsScreen
import com.example.feature.devmode.DevCommitDetailScreen
import com.example.feature.devmode.DevCommitListScreen
import com.example.feature.devmode.DevModeHubScreen
import com.example.feature.devmode.DevModeLockedScreen
import com.example.feature.author.AuthorDetailScreen
import com.example.feature.author.AuthorDetailViewModel
import com.example.feature.diary.DiaryScreen
import com.example.feature.diary.DiaryViewModel
import com.example.feature.diary.NewDiaryEntrySheet
import com.example.feature.home.HomeScreen
import com.example.feature.home.HomeViewModel
import com.example.feature.library.BookDetailScreen
import com.example.feature.library.BookDetailViewModel
import com.example.feature.library.BookReviewScreen
import com.example.feature.library.BookReviewViewModel
import com.example.feature.library.BookSearchScreen
import com.example.feature.library.BookSearchViewModel
import com.example.feature.library.IsbnScannerScreen
import com.example.feature.library.LibraryScreen
import com.example.feature.library.LibraryViewModel
import com.example.feature.library.SharedCoverBackAction
import com.example.feature.library.SharedCoverEntryCancelAction
import com.example.feature.library.SharedCoverOrigin
import com.example.feature.library.SharedCoverPhase
import com.example.feature.library.sharedCoverBackAction
import com.example.feature.library.sharedCoverReturnOriginForStatus
import com.example.feature.library.SharedCoverTransitionController
import com.example.feature.library.SharedCoverTransitionEffects
import com.example.feature.library.SharedCoverTransitionOverlay
import com.example.feature.profile.EditProfileSheet
import com.example.feature.profile.ProfileScreen
import com.example.feature.profile.ProfileViewModel
import com.example.feature.settings.SettingsScreen
import com.example.feature.settings.SettingsViewModel
import com.example.feature.statistics.StatisticsScreen
import com.example.feature.statistics.StatisticsViewModel
import com.example.feature.version.VersionInfoScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Replaces a finished featured book's detail with the Library without
 * putting that detail into Home's saved back stack.
 *
 * The detail must leave the stack before the tab switch: popping
 * Home+detail with `saveState = true` saves both destinations, so the
 * next Home tab tap restores the finished book's detail instead of Home.
 * Popping the detail first leaves only Home to save; both operations run
 * synchronously under the shared-cover overlay when the return is
 * cinematic, so no intermediate Home frame is drawn.
 */
internal fun NavController.navigateToLibraryFromFinishedHomeDetail() {
  if (currentDestination?.hasRoute(BookDetailRoute::class) == true) {
    popBackStack()
  }
  navigate(LibraryRoute) {
    popUpTo(HomeRoute) {
      inclusive = true
      saveState = true
    }
    launchSingleTop = true
    restoreState = true
  }
}

internal fun NavController.navigateToTopLevelDestination(route: Any) {
  navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
  }
}

@Composable
fun DipeNavigationShell(
  container: AppContainer,
  modifier: Modifier = Modifier,
) {
  val navController = rememberNavController()
  val navBackStackEntry by navController.currentBackStackEntryAsState()
  val currentDestination = navBackStackEntry?.destination
  val motion = DipeTheme.motion
  val sensory = rememberSensoryDispatcher()
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val snackbarHostState = remember { SnackbarHostState() }
  val progressUpdatedMessage = stringResource(R.string.progress_updated_snackbar)
  val undoLabel = stringResource(R.string.action_undo)

  val showProgressUpdatedSnackbar: () -> Unit = {
    scope.launch {
      snackbarHostState.currentSnackbarData?.dismiss()
      snackbarHostState.showSnackbar(
        message = progressUpdatedMessage,
        duration = SnackbarDuration.Short,
      )
    }
  }

  val showCompletionUndoSnackbar: (bookTitle: String, onUndo: () -> Unit) -> Unit =
    { bookTitle, onUndo ->
      val message = context.resources.getString(R.string.progress_completed_snackbar, bookTitle)
      scope.launch {
        snackbarHostState.currentSnackbarData?.dismiss()
        val result =
          snackbarHostState.showSnackbar(
            message = message,
            actionLabel = undoLabel,
            duration = SnackbarDuration.Long,
          )
        if (result == SnackbarResult.ActionPerformed) {
          onUndo()
        }
      }
    }

  val homeViewModel: HomeViewModel =
    viewModel(
      factory =
        dipeFactory(container) {
          HomeViewModel(
            libraryRepository = it.libraryRepository,
            statisticsRepository = it.statisticsRepository,
            readingJourneyRepository = it.readingJourneyRepository,
            preferencesRepository = it.preferencesRepository,
          )
        }
    )
  val libraryViewModel: LibraryViewModel =
    viewModel(
      factory =
        dipeFactory(container) {
          LibraryViewModel(
            libraryRepository = it.libraryRepository,
            preferencesRepository = it.preferencesRepository,
            coverStorageManager = it.coverStorageManager,
            metadataUpdateRepository = it.metadataUpdateRepository,
            coverUpgradeCoordinator = it.coverUpgradeCoordinator,
          )
        }
    )
  val statisticsViewModel: StatisticsViewModel =
    viewModel(factory = dipeFactory(container) { StatisticsViewModel(it.statisticsRepository) })
  val profileViewModel: ProfileViewModel =
    viewModel(
      factory =
        dipeFactory(container) { ProfileViewModel(it.preferencesRepository, it.libraryRepository) }
    )

  var showEditProfileSheet by remember { mutableStateOf(false) }

  // Dev Mode access is temporary and in-memory only: leaving the dev
  // routes (or process death) locks it again, so re-entry always needs
  // the seven taps. Never persisted, no menu entry.
  var devModeUnlocked by remember { mutableStateOf(false) }
  val historyRepository = remember(context) { HistoryRepository(context.applicationContext) }
  LaunchedEffect(currentDestination) {
    val dest = currentDestination
    val inDevMode =
      dest != null &&
        (dest.hasRoute(DevModeRoute::class) ||
          dest.hasRoute(DevCommitListRoute::class) ||
          dest.hasRoute(DevCommitDetailRoute::class) ||
          dest.hasRoute(DevBuildsRoute::class) ||
          dest.hasRoute(DevAuthorDiagnosticRoute::class))
    if (!inDevMode) devModeUnlocked = false
  }

  val isTopLevel =
    currentDestination?.let { dest ->
      TopLevelDestination.entries.any { top -> dest.hasRoute(top.route::class) }
    } ?: true

  // Marco 2/3: grid <-> detail shared-element formation, owned here above
  // the NavHost so origin, overlay and hero share one coordinate space.
  val sharedCover = remember { SharedCoverTransitionController() }
  val openBookWithSensory: (Long) -> Unit =
    remember(navController, sensory) {
      { workId ->
        // Openings that did not come from the grid have no card to return
        // to; drop any retained origin from an earlier grid opening, even
        // for the same work: the return belongs to that navigation only.
        sharedCover.clearReturnContext()
        sensory(SensoryEvent.BookOpened)
        navController.navigate(BookDetailRoute(workId))
      }
    }
  val openGridBookWithSharedCover:
    (com.example.core.model.CatalogBook, androidx.compose.ui.geometry.Rect, Int, Int, Int) -> Unit =
    remember(navController, sensory, motion.reduceMotion) {
      { book, originBounds, itemIndex, firstVisibleItemIndex, firstVisibleItemScrollOffset ->
        when {
          sharedCover.isActive -> Unit // repeat taps during the transition
          motion.reduceMotion -> {
            sharedCover.clearReturnContext()
            openBookWithSensory(book.id)
          }
          sharedCover.start(
            book,
            originBounds,
            itemIndex,
            firstVisibleItemIndex,
            firstVisibleItemScrollOffset,
          ) -> sensory(SensoryEvent.BookOpened)
          else -> openBookWithSensory(book.id)
        }
      }
    }
  // Marco 4B: Gallery enlarged cover, same controller/overlay/clock as
  // the grid entry; the typed GALLERY origin arms the cinematic return
  // to the Gallery mode (scroll snapshot retained like the grid's).
  val openGalleryBookWithSharedCover:
    (com.example.core.model.CatalogBook, androidx.compose.ui.geometry.Rect, Int, Int, Int) -> Unit =
    remember(navController, sensory, motion.reduceMotion) {
      { book, originBounds, itemIndex, firstVisibleItemIndex, firstVisibleItemScrollOffset ->
        when {
          sharedCover.isActive -> Unit // repeat taps during the transition
          motion.reduceMotion -> {
            sharedCover.clearReturnContext()
            openBookWithSensory(book.id)
          }
          sharedCover.start(
            book,
            originBounds,
            itemIndex,
            firstVisibleItemIndex,
            firstVisibleItemScrollOffset,
            origin = SharedCoverOrigin.GALLERY,
          ) -> sensory(SensoryEvent.BookOpened)
          else -> openBookWithSensory(book.id)
        }
      }
    }
  // Marco 4A/4C: Home featured cover, same controller/overlay/clock as
  // the grid entry; only the typed origin differs, so back returns
  // cinematographically to the featured highlight (Marco 4C).
  val openHomeBookWithSharedCover:
    (com.example.core.model.CatalogBook, androidx.compose.ui.geometry.Rect) -> Unit =
    remember(navController, sensory, motion.reduceMotion) {
      { book, originBounds ->
        when {
          sharedCover.isActive -> Unit // repeat taps during the transition
          motion.reduceMotion -> {
            sharedCover.clearReturnContext()
            openBookWithSensory(book.id)
          }
          sharedCover.start(book, originBounds, origin = SharedCoverOrigin.HOME) ->
            sensory(SensoryEvent.BookOpened)
          else -> openBookWithSensory(book.id)
        }
      }
    }
  // Marco 3/4C: back from a shared-cover detail starts the cinematic return
  // when identity/edition/hero still match; anything else pops normally.
  // Finished Home book lands in the Library: prepare a grid that is
  // guaranteed to contain the card (no search/status/favorite/genre
  // filter can hide it), then replace Home+detail with Library. Used by
  // both the cinematic return and the normal fallback.
  val prepareLibraryGridReturn: () -> Unit = {
    libraryViewModel.setSearchQuery("")
    libraryViewModel.setStatusFilter(null)
    libraryViewModel.setFavoriteFilter(false)
    libraryViewModel.setGenreFilter(null)
    libraryViewModel.setViewMode(LibraryViewMode.GRID)
  }
  val navigateToLibraryFromHomeDetail: () -> Unit = {
    prepareLibraryGridReturn()
    navController.navigateToLibraryFromFinishedHomeDetail()
  }
  val homeFinishedReturn: (ReadingStatus?) -> Boolean = { status ->
    sharedCover.entryOrigin == SharedCoverOrigin.HOME &&
      sharedCoverReturnOriginForStatus(sharedCover.entryOrigin, status) ==
        SharedCoverOrigin.GRID
  }
  val tryBeginSharedCoverReturn: (Long, Long?, ReadingStatus?) -> Boolean =
    remember(motion.reduceMotion) {
      { workId, cardEditionId, status ->
        if (homeFinishedReturn(status)) prepareLibraryGridReturn()
        !motion.reduceMotion && sharedCover.beginReturn(workId, cardEditionId, status)
      }
    }
  // One back decision for the top-bar button and system back. While a
  // return is preparing/active, repeat presses are consumed: falling
  // through to popBackStack would pop the detail early and the overlay
  // readiness callback would then pop a second time.
  val sharedCoverBackActionFor: (Long, Long?, ReadingStatus?) -> SharedCoverBackAction =
    { workId, cardEditionId, status ->
      sharedCoverBackAction(
        isReturnActive = sharedCover.isReturnActive,
        canReturn =
          !motion.reduceMotion && sharedCover.canReturn(workId, cardEditionId, status),
        isEntryActive = sharedCover.isEntryActive,
        isEntryCancelling = sharedCover.isEntryCancelling,
      )
    }
  // Marco 5: back during the entry flight cancels it onto the origin
  // (Grid/Gallery card or Home highlight) instead of snapping. The
  // controller decides per phase; navigation pops exactly once, under
  // the overlay, only when the flight had already navigated. Before the
  // overlay is visible (PREPARING) the opening is simply prevented and
  // the user stays on the origin. One owner: the overlay cover.
  val onSharedCoverEntryCancelBack: () -> Unit = {
    when (sharedCover.beginEntryCancel()) {
      SharedCoverEntryCancelAction.PREVENT_OPENING,
      SharedCoverEntryCancelAction.IGNORE,
      SharedCoverEntryCancelAction.NONE -> Unit
      SharedCoverEntryCancelAction.POP_AND_FINISH,
      SharedCoverEntryCancelAction.POP_AND_RETURN -> {
        if (!navController.popBackStack()) {
          // Nothing to pop (route already changed): never strand the
          // overlay over a screen it does not belong to.
          sharedCover.fallback(sharedCover.request?.generation)
        }
      }
    }
  }
  val onBookDetailBack: (Long, Long?, ReadingStatus?) -> Unit = { workId, cardEditionId, status ->
    // Normal fallback (book <70% visible, reduce-motion, identity
    // mismatch): finished Home book still lands in the Library, never
    // back on a Home highlight that no longer shows it.
    val fallbackBack: () -> Unit = {
      if (homeFinishedReturn(status)) {
        sharedCover.clearReturnContext()
        navigateToLibraryFromHomeDetail()
      } else {
        navController.popBackStack()
      }
    }
    when (sharedCoverBackActionFor(workId, cardEditionId, status)) {
      SharedCoverBackAction.IGNORE -> Unit
      SharedCoverBackAction.CANCEL_ENTRY -> onSharedCoverEntryCancelBack()
      SharedCoverBackAction.BEGIN_RETURN ->
        if (!tryBeginSharedCoverReturn(workId, cardEditionId, status)) {
          fallbackBack()
        }
      SharedCoverBackAction.POP -> fallbackBack()
    }
  }
  // Stable callbacks so hero/grid effects keyed by them do not restart on
  // every shell recomposition.
  val onSharedCoverReturnCardBounds:
    (Long, Long?, androidx.compose.ui.geometry.Rect) -> Unit =
    remember {
      { workId, editionId, bounds ->
        sharedCover.onReturnCardBounds(
          workId,
          editionId,
          bounds,
          generation = sharedCover.returnGridRestore?.generation,
        )
      }
    }
  val onSharedCoverReturnRestored: (Long) -> Unit =
    remember { { generation -> sharedCover.onReturnGridRestored(generation) } }
  val onSharedCoverReturnUnavailable: (Long) -> Unit =
    remember { { generation -> sharedCover.onReturnRestoreUnavailable(generation) } }
  val onHeroStagePoseProviderChanged:
    (((() -> com.example.core.designsystem.components.BookStage3dPose)?) -> Unit) =
    remember { { provider -> sharedCover.onHeroPoseProvider(provider) } }
  // Marco 5 lifecycle: readiness is an async callback and must not
  // navigate/pop while backgrounded. A ready signal that arrives below
  // RESUMED is parked with its generation and revalidated on foreground
  // (generation, phase and route) before it may navigate exactly once.
  val lifecycleOwner = LocalLifecycleOwner.current
  var pendingOverlayReadyGeneration by remember { mutableStateOf<Long?>(null) }
  var resumeTick by remember { mutableStateOf(0) }
  // Expected-destination guards: readiness/timeout callbacks must never
  // navigate/pop from wherever the user already went (double-pop to Home
  // if back was pressed while the overlay was still preparing), and
  // Marco 5 adds the generation guard: a late callback from an earlier
  // request is inert even if phase and route happen to match again.
  val executeOverlayReady: (Long) -> Unit =
    remember(navController) {
      { generation ->
        if (sharedCover.isCurrentGeneration(generation)) {
          val workId = sharedCover.request?.workId
          val destination = navController.currentDestination
          when {
            sharedCover.phase == SharedCoverPhase.PREPARING && workId != null -> {
              // Expected origin route by typed origin: never navigate from
              // wherever the user already went.
              val onOriginRoute =
                when (sharedCover.request?.origin) {
                  SharedCoverOrigin.HOME -> destination?.hasRoute(HomeRoute::class) == true
                  else -> destination?.hasRoute(LibraryRoute::class) == true
                }
              if (onOriginRoute) {
                navController.navigate(BookDetailRoute(workId))
                sharedCover.markNavigated(generation)
              } else {
                sharedCover.cancel(generation)
              }
            }
            sharedCover.phase == SharedCoverPhase.RETURN_PREPARING -> {
              if (destination?.hasRoute(BookDetailRoute::class) == true) {
                if (sharedCover.request?.returnToLibraryFromHome == true) {
                  navigateToLibraryFromHomeDetail()
                } else {
                  navController.popBackStack()
                }
                sharedCover.markReturnNavigated(generation)
              } else {
                sharedCover.cancel(generation)
              }
            }
          }
        }
      }
    }
  val onSharedCoverOverlayReady: (Long) -> Unit =
    remember(navController, lifecycleOwner) {
      { generation ->
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
          executeOverlayReady(generation)
        } else {
          pendingOverlayReadyGeneration = generation
        }
      }
    }
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        // Foreground revalidation: parked readiness first (it may
        // navigate/pop once, fully revalidated), then the route/phase
        // reconciliation below re-runs via resumeTick.
        pendingOverlayReadyGeneration?.let { generation ->
          pendingOverlayReadyGeneration = null
          executeOverlayReady(generation)
        }
        resumeTick += 1
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }
  SharedCoverTransitionEffects(
    controller = sharedCover,
    lifecycle = lifecycleOwner.lifecycle,
    onPrepareTimeout = { workId ->
      // Readiness never settled: clean fallback to normal navigation,
      // only if the user is still on the typed origin route and this
      // timeout still belongs to the current request (the effects layer
      // already revalidated generation+phase before invoking).
      val onOriginRoute =
        when (sharedCover.request?.origin) {
          SharedCoverOrigin.HOME ->
            navController.currentDestination?.hasRoute(HomeRoute::class) == true
          else -> navController.currentDestination?.hasRoute(LibraryRoute::class) == true
        }
      if (workId != null &&
        sharedCover.request?.workId == workId &&
        sharedCover.phase == SharedCoverPhase.FALLBACK &&
        onOriginRoute) {
        navController.navigate(BookDetailRoute(workId))
      }
    },
    onReturnPrepareTimeout = { workId ->
      // Return readiness never settled: the user asked to leave, pop,
      // only if still on the detail of the same work.
      if (workId != null &&
        sharedCover.request?.workId == workId &&
        sharedCover.phase == SharedCoverPhase.FALLBACK &&
        navController.currentDestination?.hasRoute(BookDetailRoute::class) == true) {
        if (sharedCover.request?.returnToLibraryFromHome == true) {
          navigateToLibraryFromHomeDetail()
        } else {
          navController.popBackStack()
        }
      }
    },
  )
  LaunchedEffect(currentDestination, sharedCover.phase, resumeTick) {
    // Back / navigation away mid-transition: never strand the overlay.
    val onDetail = currentDestination?.hasRoute(BookDetailRoute::class) == true
    val onLibrary = currentDestination?.hasRoute(LibraryRoute::class) == true
    val onHome = currentDestination?.hasRoute(HomeRoute::class) == true
    val onEntryOriginRoute =
      when (sharedCover.request?.origin) {
        SharedCoverOrigin.HOME -> onHome
        else -> onLibrary
      }
    when {
      // Preparing on the wrong destination (back pressed during entry or
      // return preparation): cancel instead of navigating from there.
      currentDestination != null &&
        sharedCover.phase == SharedCoverPhase.PREPARING && !onEntryOriginRoute ->
        sharedCover.cancel()
      currentDestination != null &&
        sharedCover.phase == SharedCoverPhase.RETURN_PREPARING && !onDetail ->
        sharedCover.cancel()
      // Entry expects to land on the detail; return and entry-cancel
      // expect the origin route (library or Home highlight).
      sharedCover.isActive &&
        sharedCover.phase != SharedCoverPhase.PREPARING &&
        sharedCover.phase != SharedCoverPhase.RETURN_PREPARING &&
        sharedCover.phase != SharedCoverPhase.ENTRY_CANCELLING &&
        sharedCover.request?.direction ==
          com.example.feature.library.SharedCoverDirection.ENTRY &&
        !onDetail -> sharedCover.cancel()
      sharedCover.phase == SharedCoverPhase.ENTRY_CANCELLING &&
        currentDestination != null &&
        !onEntryOriginRoute -> sharedCover.cancel()
      // Marco 4C: the return lands on its typed origin route (Home
      // highlight vs library mode); guarding a Home return by the
      // library route would cancel it on the first frame after the pop.
      sharedCover.isReturnActive &&
        sharedCover.phase != SharedCoverPhase.RETURN_PREPARING &&
        !(if (sharedCover.request?.origin == SharedCoverOrigin.HOME) onHome else onLibrary) ->
        sharedCover.cancel()
      // Left the detail by a non-return path (delete, normal pop after an
      // edition switch, ...): the retained origin no longer applies.
      (onLibrary || onHome) && !sharedCover.isActive -> sharedCover.clearReturnContext()
    }
  }

  val navigateToTopLevel: (TopLevelDestination) -> Unit =
    remember(navController, sensory) {
      { destination ->
        val alreadyOnTab =
          navController.currentDestination?.hasRoute(destination.route::class) == true
        if (!alreadyOnTab) {
          sensory(SensoryEvent.NavTabSelected)
        }
        navController.navigateToTopLevelDestination(destination.route)
      }
    }

  val enterSpec = remember(motion) { motion.standardTween<Float>(220) }
  val exitSpec = remember(motion) { motion.standardTween<Float>(220) }

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val widthClass = WindowWidthClass.fromWidth(maxWidth)
    val useRail = maxWidth > maxHeight && maxWidth >= 480.dp
    val hasBottomNavBar = isTopLevel && !useRail
    val view = LocalView.current
    val bottomNavContainerColor = DipeTheme.colors.bottomNavContainer
    val sideRailContainerColor = DipeTheme.colors.bottomNavContainer
    val canvasColor = DipeTheme.colors.canvas
    val layoutDirection = LocalLayoutDirection.current
    val density = LocalDensity.current
    val navBarOnLeftEdge =
      isTopLevel && useRail && WindowInsets.navigationBars.getLeft(density, layoutDirection) > 0
    val systemNavEdgeColor =
      when {
        hasBottomNavBar -> bottomNavContainerColor
        navBarOnLeftEdge -> sideRailContainerColor
        else -> canvasColor
      }
    val isDarkSystemNavEdge = systemNavEdgeColor.luminance() < 0.5f

    if (!view.isInEditMode) {
      SideEffect {
        val window = view.context.findActivity()?.window
        if (window != null) {
          val insetsController = WindowCompat.getInsetsController(window, view)
          insetsController.isAppearanceLightNavigationBars = !isDarkSystemNavEdge
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
          }
          @Suppress("DEPRECATION")
          window.navigationBarColor = android.graphics.Color.TRANSPARENT
        }
      }
    }

    Scaffold(
      containerColor = DipeTheme.colors.canvas,
      contentWindowInsets = WindowInsets.safeDrawing,
      snackbarHost = {
        SnackbarHost(hostState = snackbarHostState) { data ->
          DipeShellSnackbar(data = data)
        }
      },
      bottomBar = {
        if (isTopLevel && !useRail) {
          EditorialBottomNavBar(
            currentDestination = currentDestination,
            onNavigate = navigateToTopLevel,
          )
        }
      },
    ) { innerPadding ->
      Row(modifier = Modifier.fillMaxSize()) {
        if (isTopLevel && useRail) {
          EditorialSideNavBar(
            currentDestination = currentDestination,
            onNavigate = navigateToTopLevel,
          )
        }

        val safeEdgePadding = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
        val effectiveEndPadding =
          maxOf(
            innerPadding.calculateEndPadding(layoutDirection),
            safeEdgePadding.calculateEndPadding(layoutDirection),
          )
        val contentStartPadding =
          if (isTopLevel && useRail) 0.dp
          else maxOf(
            innerPadding.calculateStartPadding(layoutDirection),
            safeEdgePadding.calculateStartPadding(layoutDirection),
          )
        val topSafePadding = innerPadding.calculateTopPadding()
        val navBarBottomPadding = innerPadding.calculateBottomPadding()
        val isBookDetailRoute = currentDestination?.hasRoute(BookDetailRoute::class) == true
        Box(
          modifier =
            Modifier.weight(1f)
              .fillMaxHeight()
              .padding(
                start = contentStartPadding,
                end = effectiveEndPadding,
                bottom = if (isBookDetailRoute) 0.dp else navBarBottomPadding,
              )
        ) {
          NavHost(
            navController = navController,
            startDestination = HomeRoute,
            enterTransition = { fadeIn(animationSpec = enterSpec) },
            exitTransition = { fadeOut(animationSpec = exitSpec) },
            popEnterTransition = { fadeIn(animationSpec = enterSpec) },
            popExitTransition = { fadeOut(animationSpec = exitSpec) },
          ) {
            composable<HomeRoute> {
              val homeState by homeViewModel.uiState.collectAsStateWithLifecycle()
              Box(modifier = Modifier.fillMaxSize().padding(top = topSafePadding)) {
                HomeScreen(
                uiState = homeState,
                widthClass = widthClass,
                onOpenBook = openBookWithSensory,
                onOpenFeaturedBook = openHomeBookWithSharedCover,
                sharedCoverHiddenWorkId = sharedCover.hiddenOriginWorkId,
                // Marco 4C: only a HOME restore reaches Home; a library
                // restore must never be validated against the highlight.
                sharedCoverReturnRestore =
                  sharedCover.returnGridRestore?.takeIf {
                    it.origin == SharedCoverOrigin.HOME
                  },
                onSharedCoverReturnCardBounds = onSharedCoverReturnCardBounds,
                onSharedCoverReturnRestored = onSharedCoverReturnRestored,
                onSharedCoverReturnUnavailable = onSharedCoverReturnUnavailable,
                onChooseFromLibrary = { navigateToTopLevel(TopLevelDestination.LIBRARY) },
                onCatalogBook = { navController.navigate(BookSearchRoute()) },
                onUpdateProgressByPage = { book, page, note ->
                  homeViewModel.updateProgressByPage(book = book, page = page, note = note)
                  showProgressUpdatedSnackbar()
                },
                onUpdateProgressByPageWithTotal = { book, page, note, updatedTotal ->
                  homeViewModel.updateProgressByPage(
                    book = book,
                    page = page,
                    note = note,
                    updatedTotalPages = updatedTotal,
                  )
                  showProgressUpdatedSnackbar()
                },
                onUpdateProgressByPercent = { book, percent, note ->
                  homeViewModel.updateProgressByPercent(book = book, percent = percent, note = note)
                  showProgressUpdatedSnackbar()
                },
                onCompleteReading = { book -> homeViewModel.completeReading(book) },
                onCompleteReadingWithUndo = { book, note ->
                  homeViewModel.completeReadingWithUndo(book = book, note = note) { snapshot ->
                    showCompletionUndoSnackbar(book.title) {
                      homeViewModel.undoCompletion(snapshot)
                    }
                  }
                },
              )
              }
            }

            composable<LibraryRoute> {
              val libraryState by libraryViewModel.uiState.collectAsStateWithLifecycle()
              Box(modifier = Modifier.fillMaxSize().padding(top = topSafePadding)) {
                LibraryScreen(
                uiState = libraryState,
                widthClass = widthClass,
                onSearchChange = libraryViewModel::setSearchQuery,
                onStatusFilterChange = libraryViewModel::setStatusFilter,
                onFavoriteFilterChange = libraryViewModel::setFavoriteFilter,
                onGenreFilterChange = libraryViewModel::setGenreFilter,
                onSortOrderChange = libraryViewModel::setSortOrder,
                onViewModeChange = libraryViewModel::setViewMode,
                onOpenAddBook = { navController.navigate(BookSearchRoute()) },
                onOpenBook = openBookWithSensory,
                onOpenGridBook = openGridBookWithSharedCover,
                onOpenGalleryBook = openGalleryBookWithSharedCover,
                sharedCoverHiddenWorkId = sharedCover.hiddenOriginWorkId,
                // Marco 4C: only a library (Grid/Gallery) restore reaches
                // the library; a HOME restore belongs to the highlight.
                sharedCoverReturnRestore =
                  sharedCover.returnGridRestore?.takeIf {
                    it.origin != SharedCoverOrigin.HOME
                  },
                sharedCoverReturnTargetWorkId = sharedCover.returnTargetWorkId,
                onSharedCoverReturnCardBounds = onSharedCoverReturnCardBounds,
                onSharedCoverReturnRestored = onSharedCoverReturnRestored,
                onSharedCoverReturnUnavailable = onSharedCoverReturnUnavailable,
                onToggleFavorite = { book ->
                  sensory(SensoryEvent.FavoriteToggled(isFavorite = !book.isFavorite))
                  libraryViewModel.toggleFavorite(book)
                },
                onUpdateBookStatus = libraryViewModel::updateStatus,
                onDeleteBook = { workId -> libraryViewModel.deleteBook(workId) },
              )
              }
            }

            composable<BookSearchRoute> { backStackEntry ->
              val route = backStackEntry.toRoute<BookSearchRoute>()
              val searchViewModel: BookSearchViewModel =
                viewModel(
                  factory =
                    dipeFactory(container) {
                      BookSearchViewModel(
                        initialQuery = route.initialQuery,
                        orchestrator = it.hybridSearchOrchestrator,
                        libraryRepository = it.libraryRepository,
                        preferencesRepository = it.preferencesRepository,
                        draftStore = it.bibliographicDraftStore,
                        searchActivityCoordinator = it.searchActivityCoordinator,
                        coverIntelligenceEngine = it.coverIntelligenceEngine,
                        contributorProfileRepository = it.contributorProfileRepository,
                      )
                    }
                )
              DisposableEffect(backStackEntry, searchViewModel) {
                val observer =
                  LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                      searchViewModel.onResumeCheckScannedIsbn()
                    }
                  }
                backStackEntry.lifecycle.addObserver(observer)
                onDispose { backStackEntry.lifecycle.removeObserver(observer) }
              }
              val searchState by searchViewModel.uiState.collectAsStateWithLifecycle()
              Box(modifier = Modifier.fillMaxSize().padding(top = topSafePadding)) {
                BookSearchScreen(
                uiState = searchState,
                widthClass = widthClass,
                onQueryChange = searchViewModel::setQuery,
                onSubmitSearch = { searchViewModel.submitSearch(expandSecondarySources = false) },
                onExpandSecondarySources = {
                  searchViewModel.submitSearch(expandSecondarySources = true)
                },
                onOpenScanner = { navController.navigate(IsbnScannerRoute) },
                onManualCatalog = {
                  searchViewModel.startManualRegistration {
                    navController.navigate(BookReviewRoute(mode = "manual"))
                  }
                },
                onToggleGroupExpanded = searchViewModel::toggleGroupExpanded,
                onLoadMoreEditions = searchViewModel::loadMoreEditionsForWork,
                onSelectEdition = { candidate ->
                  searchViewModel.selectEditionCandidate(candidate) {
                    navController.navigate(BookReviewRoute(mode = "imported"))
                  }
                },
                onOpenExistingBook = openBookWithSensory,
                onOpenAuthor = { contributorId ->
                  navController.navigate(AuthorDetailRoute(contributorId)) {
                    launchSingleTop = true
                  }
                },
                onDismissDuplicate = searchViewModel::dismissDuplicatePrompt,
                onDuplicateAddCopy = { candidate, editionId, workId ->
                  searchViewModel.proceedAddCopyToExistingEdition(
                    candidate = candidate,
                    existingEditionId = editionId,
                    existingWorkId = workId,
                  ) {
                    navController.navigate(BookReviewRoute(mode = "add_copy", targetWorkId = workId))
                  }
                },
                onDuplicateAddEdition = { candidate, workId ->
                  searchViewModel.proceedAddEditionToExistingWork(
                    candidate = candidate,
                    existingWorkId = workId,
                  ) {
                    navController.navigate(
                      BookReviewRoute(mode = "add_edition", targetWorkId = workId)
                    )
                  }
                },
                onDuplicateSaveSeparately = { candidate ->
                  searchViewModel.proceedSaveAsSeparateWork(candidate) {
                    navController.navigate(BookReviewRoute(mode = "imported"))
                  }
                },
                onNavigateBack = { navController.popBackStack() },
                onLoadMoreResults = searchViewModel::loadNextPage,
                onToggleSecondaryLanguages = searchViewModel::toggleSecondaryLanguagesExpanded,
                onToggleDerivativeWorks = searchViewModel::toggleDerivativeWorksExpanded,
                onToggleGroupSecondaryEditions = searchViewModel::toggleGroupSecondaryEditionsExpanded,
                onShowMoreLocalEditions = searchViewModel::expandLocalEditionsWindow,
                onToggleEditionSelection = searchViewModel::toggleSelectedEdition,
              )
              }
            }

            composable<IsbnScannerRoute> {
              Box(modifier = Modifier.fillMaxSize().padding(top = topSafePadding)) {
                IsbnScannerScreen(
                  widthClass = widthClass,
                  onIsbnDetected = { detectedIsbn ->
                    sensory(SensoryEvent.IsbnDetected)
                    container.bibliographicDraftStore.setScannedIsbn(detectedIsbn)
                    navController.popBackStack()
                  },
                  onNavigateBack = { navController.popBackStack() },
                )
              }
            }

            composable<BookReviewRoute> { backStackEntry ->
              val route = backStackEntry.toRoute<BookReviewRoute>()
              val reviewViewModel: BookReviewViewModel =
                viewModel(
                  factory =
                    dipeFactory(container) {
                      BookReviewViewModel(
                        modeArg = route.mode,
                        targetWorkIdArg = route.targetWorkId.takeIf { it > 0L },
                        prefillArg = route.prefill,
                        libraryRepository = it.libraryRepository,
                        coverStorageManager = it.coverStorageManager,
                        preferencesRepository = it.preferencesRepository,
                        draftStore = it.bibliographicDraftStore,
                        coverIntelligenceEngine = it.coverIntelligenceEngine,
                      )
                    }
                )
              val reviewState by reviewViewModel.uiState.collectAsStateWithLifecycle()
              Box(modifier = Modifier.fillMaxSize().padding(top = topSafePadding)) {
                BookReviewScreen(
                  uiState = reviewState,
                  widthClass = widthClass,
                  viewModel = reviewViewModel,
                  onNavigateBack = { navController.popBackStack() },
                  onSavedWork = { savedWorkId ->
                    // Not a grid opening: no card to return to.
                    sharedCover.clearReturnContext()
                    sensory(SensoryEvent.BookAdded)
                    navController.navigate(BookDetailRoute(savedWorkId)) {
                      popUpTo(LibraryRoute) { inclusive = false }
                      launchSingleTop = true
                    }
                  },
                )
              }
            }

            composable<BookDiaryRoute> { backStackEntry ->
              val route = backStackEntry.toRoute<BookDiaryRoute>()
              val diaryViewModel: DiaryViewModel =
                viewModel(
                  key = "book_diary_${route.workId}",
                  factory =
                    dipeFactory(container) {
                      DiaryViewModel(
                        workId = route.workId,
                        diaryRepository = it.diaryRepository,
                        libraryRepository = it.libraryRepository,
                      )
                    },
                )
              val diaryState by diaryViewModel.uiState.collectAsStateWithLifecycle()
              var showNewDiarySheet by remember { mutableStateOf(false) }

              Box(modifier = Modifier.fillMaxSize().padding(top = topSafePadding)) {
                DiaryScreen(
                  uiState = diaryState,
                  widthClass = widthClass,
                  onOpenNewEntry = { showNewDiarySheet = true },
                  onDeleteEntry = diaryViewModel::deleteEntry,
                  onNavigateBack = { navController.popBackStack() },
                )
              }

              val loadedBook =
                (diaryState as? com.example.feature.diary.DiaryUiState.Loaded)?.book
              if (showNewDiarySheet && loadedBook != null) {
                val diaryLoaded =
                  diaryState as? com.example.feature.diary.DiaryUiState.Loaded
                NewDiaryEntrySheet(
                  bookTitle = loadedBook.title,
                  isSaving = diaryLoaded?.isSaving == true,
                  saveFailed = diaryLoaded?.saveFailed == true,
                  onDismiss = { showNewDiarySheet = false },
                  onSave = { content ->
                    diaryViewModel.addEntry(content = content) { success ->
                      if (success) {
                        sensory(SensoryEvent.NoteSaved)
                        showNewDiarySheet = false
                      }
                    }
                  },
                )
              }
            }

            composable<StatisticsRoute> {
              val snapshot by statisticsViewModel.snapshot.collectAsStateWithLifecycle()
              Box(modifier = Modifier.fillMaxSize().padding(top = topSafePadding)) {
                StatisticsScreen(
                  snapshot = snapshot,
                  widthClass = widthClass,
                )
              }
            }

            composable<ProfileRoute> {
              val profileState by profileViewModel.uiState.collectAsStateWithLifecycle()
              Box(modifier = Modifier.fillMaxSize().padding(top = topSafePadding)) {
                ProfileScreen(
                  uiState = profileState,
                  widthClass = widthClass,
                  onEditIdentity = { showEditProfileSheet = true },
                  onOpenSettings = { navController.navigate(SettingsRoute) },
                  onOpenBook = openBookWithSensory,
                )
              }
            }

            composable<SettingsRoute> {
              val settingsViewModel: SettingsViewModel =
                viewModel(
                  factory = dipeFactory(container) { SettingsViewModel(it.preferencesRepository) }
                )
              val prefs by settingsViewModel.preferences.collectAsStateWithLifecycle()
              Box(modifier = Modifier.fillMaxSize().padding(top = topSafePadding)) {
                SettingsScreen(
                  preferences = prefs,
                  widthClass = widthClass,
                  onSelectLanguage = settingsViewModel::setLanguage,
                  onSelectTheme = settingsViewModel::setThemeMode,
                  onSelectDefaultLibraryView = settingsViewModel::setDefaultLibraryViewMode,
                  onToggleReduceMotion = settingsViewModel::setReduceMotion,
                  onToggleSoundEffects = settingsViewModel::setSoundEffectsEnabled,
                  onToggleHapticFeedback = settingsViewModel::setHapticFeedbackEnabled,
                  onOpen3dLab =
                    if (DevToolsBridge.isLabAvailable) {
                      { DevToolsBridge.navigateTo3dLab(navController) }
                    } else {
                      null
                    },
                  onOpenVersionHistory = { navController.navigate(VersionInfoRoute) },
                  onNavigateBack = { navController.popBackStack() },
                )
              }
            }

            composable<VersionInfoRoute> {
              Box(modifier = Modifier.fillMaxSize().padding(top = topSafePadding)) {
                VersionInfoScreen(
                  widthClass = widthClass,
                  onNavigateBack = { navController.popBackStack() },
                  onUnlockDevMode = {
                    devModeUnlocked = true
                    navController.navigate(DevModeRoute)
                  },
                  repository = historyRepository,
                )
              }
            }

            composable<DevModeRoute> {
              Box(modifier = Modifier.fillMaxSize().padding(top = topSafePadding)) {
                if (devModeUnlocked) {
                  DevModeHubScreen(
                    widthClass = widthClass,
                    onNavigateBack = { navController.popBackStack() },
                    onOpenCommits = { navController.navigate(DevCommitListRoute) },
                    onOpenBuilds = { navController.navigate(DevBuildsRoute) },
                    onOpenCommit = { seq -> navController.navigate(DevCommitDetailRoute(seq)) },
                    onOpenAuthorDiagnostic = {
                      navController.navigate(DevAuthorDiagnosticRoute)
                    },
                    repository = historyRepository,
                  )
                } else {
                  DevModeLockedScreen(widthClass) { navController.popBackStack() }
                }
              }
            }

            composable<DevCommitListRoute> {
              Box(modifier = Modifier.fillMaxSize().padding(top = topSafePadding)) {
                if (devModeUnlocked) {
                  DevCommitListScreen(
                    widthClass = widthClass,
                    onNavigateBack = { navController.popBackStack() },
                    onOpenCommit = { seq -> navController.navigate(DevCommitDetailRoute(seq)) },
                    repository = historyRepository,
                  )
                } else {
                  DevModeLockedScreen(widthClass) { navController.popBackStack() }
                }
              }
            }

            composable<DevCommitDetailRoute> { backStackEntry ->
              val route = backStackEntry.toRoute<DevCommitDetailRoute>()
              Box(modifier = Modifier.fillMaxSize().padding(top = topSafePadding)) {
                if (devModeUnlocked) {
                  DevCommitDetailScreen(
                    seq = route.seq,
                    widthClass = widthClass,
                    onNavigateBack = { navController.popBackStack() },
                    repository = historyRepository,
                  )
                } else {
                  DevModeLockedScreen(widthClass) { navController.popBackStack() }
                }
              }
            }

            composable<DevBuildsRoute> {
              Box(modifier = Modifier.fillMaxSize().padding(top = topSafePadding)) {
                if (devModeUnlocked) {
                  DevBuildsScreen(
                    widthClass = widthClass,
                    onNavigateBack = { navController.popBackStack() },
                    repository = historyRepository,
                  )
                } else {
                  DevModeLockedScreen(widthClass) { navController.popBackStack() }
                }
              }
            }

            composable<DevAuthorDiagnosticRoute> {
              Box(modifier = Modifier.fillMaxSize().padding(top = topSafePadding)) {
                if (devModeUnlocked) {
                  DevAuthorDiagnosticScreen(
                    widthClass = widthClass,
                    onNavigateBack = { navController.popBackStack() },
                    exporter = container.authorDiagnosticExporter,
                  )
                } else {
                  DevModeLockedScreen(widthClass) { navController.popBackStack() }
                }
              }
            }

            DevToolsBridge.registerNavDestinations(
              navGraphBuilder = this,
              navController = navController,
              container = container,
              widthClass = widthClass,
              topInsetPadding = topSafePadding,
            )

                        composable<AuthorDetailRoute> { backStackEntry ->
              val route = backStackEntry.toRoute<AuthorDetailRoute>()
              val authorViewModel: AuthorDetailViewModel =
                viewModel(
                  key = "author_detail_${route.contributorId}_${route.autoIdentify}",
                  factory =
                    dipeFactory(container) {
                      AuthorDetailViewModel(
                        contributorId = route.contributorId,
                        profileRepository = it.contributorProfileRepository,
                        enrichmentRepository = it.contributorEnrichmentRepository,
                        identityRepository = it.contributorIdentityRepository,
                        autoIdentify = route.autoIdentify,
                      )
                    },
                )
              val authorState by authorViewModel.uiState.collectAsStateWithLifecycle()
              AuthorDetailScreen(
                uiState = authorState,
                widthClass = widthClass,
                onNavigateBack = { navController.popBackStack() },
                onOpenWork = { workId ->
                  // Normal navigation: no shared-cover origin exists here.
                  sharedCover.clearReturnContext()
                  navController.navigate(BookDetailRoute(workId))
                },
                onRefresh = authorViewModel::refresh,
                onIdentify = authorViewModel::openIdentify,
                onCloseIdentify = authorViewModel::closeIdentify,
                onSelectLocalCandidate = authorViewModel::selectLocalCandidate,
                onSelectExternalCandidate = authorViewModel::selectExternalCandidate,
                onCancelPendingConfirmation = authorViewModel::cancelPendingConfirmation,
                onConfirmPending = authorViewModel::confirmPending,
                onUnassociate = authorViewModel::unassociate,
                onRetryOperation = authorViewModel::retryOperation,
                onDismissOperationError = authorViewModel::dismissOperationError,
                onDismissRefreshFeedback = authorViewModel::dismissRefreshFeedback,
                onDismissAutoIdentifyFeedback = authorViewModel::dismissAutoIdentifyFeedback,
                topInsetPadding = topSafePadding,
              )
            }

            composable<BookDetailRoute> { backStackEntry ->
              val route = backStackEntry.toRoute<BookDetailRoute>()
              val bookDetailViewModel: BookDetailViewModel =
                viewModel(
                  key = "book_detail_${route.workId}",
                  factory =
                    dipeFactory(container) {
                      BookDetailViewModel(
                        workId = route.workId,
                        libraryRepository = it.libraryRepository,
                        diaryRepository = it.diaryRepository,
                        readingJourneyRepository = it.readingJourneyRepository,
                        coverStorageManager = it.coverStorageManager,
                        metadataUpdateRepository = it.metadataUpdateRepository,
                        preferencesRepository = it.preferencesRepository,
                      )
                    },
                )
              val bookDetailState by bookDetailViewModel.uiState.collectAsStateWithLifecycle()
              // Edition the grid card represents now; if primary/active
              // changed in the detail, the return refuses before preparing.
              val currentCardEditionId =
                (bookDetailState as? com.example.feature.library.BookDetailUiState.Loaded)
                  ?.book
                  ?.primaryEdition
                  ?.id
              val currentReadingStatus =
                (bookDetailState as? com.example.feature.library.BookDetailUiState.Loaded)
                  ?.book
                  ?.work
                  ?.status
              val detailEntryId = backStackEntry.id
              val isDeletingBook =
                (bookDetailState as? com.example.feature.library.BookDetailUiState.Loaded)
                  ?.isDeleting == true
              BackHandler(enabled = isDeletingBook) {}
              // System back mirrors the top-bar back: cinematic return
              // when this detail came from the grid, normal pop otherwise.
              // Sheets/modals composed later register their own handlers
              // and keep priority.
              BackHandler(
                enabled =
                  sharedCoverBackActionFor(
                    route.workId,
                    currentCardEditionId,
                    currentReadingStatus,
                  ) != SharedCoverBackAction.POP || homeFinishedReturn(currentReadingStatus)
              ) {
                onBookDetailBack(route.workId, currentCardEditionId, currentReadingStatus)
              }
              BookDetailScreen(
                sharedCoverSuppressEntrance = sharedCover.suppressesEntranceFor(route.workId),
                sharedCoverRevealed = sharedCover.revealedFor(route.workId),
                sharedCoverHeroHidden = sharedCover.heroHiddenFor(route.workId),
                onHeroStageBoundsChanged =
                  { bounds, coverWidth, stageHeight, editionId, params, settled, visibleFraction ->
                    sharedCover.onDestinationBounds(
                      workId = route.workId,
                      editionId = editionId,
                      boundsInWindow = bounds,
                      coverWidthDp = coverWidth,
                      stageHeightDp = stageHeight,
                      params = params,
                      heroSettled = settled,
                      visibleFraction = visibleFraction,
                    )
                  },
                onHeroStagePoseProviderChanged = onHeroStagePoseProviderChanged,
                uiState = bookDetailState,
                widthClass = widthClass,
                topInsetPadding = topSafePadding,
                bottomInsetPadding = navBarBottomPadding,
                onToggleFavorite = { currentFavorite ->
                  sensory(SensoryEvent.FavoriteToggled(isFavorite = !currentFavorite))
                  bookDetailViewModel.toggleFavorite(currentFavorite)
                },
                onUpdateStatus = bookDetailViewModel::updateStatus,
                onOpenDiary = {
                  if (!isDeletingBook) {
                    navController.navigate(BookDiaryRoute(route.workId)) {
                      launchSingleTop = true
                    }
                  }
                },
                onOpenAuthor = { contributorId ->
                  if (!isDeletingBook) {
                    navController.navigate(AuthorDetailRoute(contributorId)) {
                      launchSingleTop = true
                    }
                  }
                },
                onIdentifyAuthor = { contributorId ->
                  if (!isDeletingBook) {
                    navController.navigate(
                      AuthorDetailRoute(contributorId, autoIdentify = true)
                    ) {
                      launchSingleTop = true
                    }
                  }
                },
                onConfirmDelete = { onResult ->
                  bookDetailViewModel.deleteBook { success ->
                    onResult(success)
                    if (success) {
                      sharedCover.clearReturnContext()
                      // Pop exactly this detail entry, never whatever route
                      // happens to be on top when the async delete lands.
                      navController.popBackStack(detailEntryId, true)
                    }
                  }
                },
                onNavigateBack = {
                  if (!isDeletingBook) {
                    onBookDetailBack(route.workId, currentCardEditionId, currentReadingStatus)
                  }
                },
                onDismissOperationError = bookDetailViewModel::dismissOperationError,
                onSelectEdition = bookDetailViewModel::selectEdition,
                onUpdateWorkMetadata = { newTitle, newAuthor, originalTitle, onResult ->
                  bookDetailViewModel.updateWorkMetadata(
                    title = newTitle,
                    author = newAuthor,
                    originalTitle = originalTitle,
                    onResult = onResult,
                  )
                },
                onUpdateWorkDetails = { updatedWork, onResult ->
                  bookDetailViewModel.updateWorkDetails(work = updatedWork, onResult = onResult)
                },
                onAddEdition = { sub, onResult ->
                  bookDetailViewModel.addEdition(
                    publisherOrNote = sub.publisherOrNote,
                    publicationYear = sub.publicationYear,
                    totalPages = sub.totalPages,
                    isbn = sub.isbn,
                    pickedCoverUri = sub.pickedCoverUri,
                    language = sub.language,
                    format = sub.format,
                    translator = sub.translator,
                    setAsPrimary = sub.isPrimary,
                    alsoCreateCopy = true,
                    copyMediaType = sub.initialCopyMediaType,
                    copyLabel = sub.initialCopyLabel,
                    onResult = onResult,
                  )
                },
                onUpdateEdition = { edition, pickedCoverUri, removeCover, onResult ->
                  bookDetailViewModel.updateEdition(
                    edition = edition,
                    pickedCoverUri = pickedCoverUri,
                    removeCover = removeCover,
                    onResult = onResult,
                  )
                },
                onSetPrimaryEdition = bookDetailViewModel::setPrimaryEdition,
                onDeleteEdition = { editionId, onResult ->
                  bookDetailViewModel.deleteEdition(editionId, onResult)
                },
                onAddCopy = { editionId, sub, onResult ->
                  bookDetailViewModel.addCopy(
                    editionId = editionId,
                    mediaType = sub.mediaType,
                    label = sub.label,
                    physicalFormat = sub.physicalFormat,
                    locationOrPlatform = sub.locationOrPlatform,
                    personalNote = sub.personalNote,
                    setAsActiveReadingCopy = sub.setAsActiveReadingCopy,
                    onResult = onResult,
                  )
                },
                onUpdateCopy = { copy, setAsActive, onResult ->
                  bookDetailViewModel.updateCopy(
                    copy = copy,
                    setAsActiveReadingCopy = setAsActive,
                    onResult = onResult,
                  )
                },
                onDeleteCopy = { copyId, onResult -> bookDetailViewModel.deleteCopy(copyId, onResult) },
                onStartJourney = { copyId, note, onResult ->
                  bookDetailViewModel.startJourney(copyId = copyId, notes = note, onResult = onResult)
                },
                onStartReread = { copyId, note, onResult ->
                  bookDetailViewModel.startReread(copyId = copyId, notes = note, onResult = onResult)
                },
                onUpdateProgressByPage = { sessionId, page, note, onResult ->
                  bookDetailViewModel.updateProgressByPage(
                    sessionId = sessionId,
                    page = page,
                    note = note,
                    onResult = onResult,
                  )
                },
                onUpdateProgressByPercent = { sessionId, percent, note, onResult ->
                  bookDetailViewModel.updateProgressByPercent(
                    sessionId = sessionId,
                    percent = percent,
                    note = note,
                    onResult = onResult,
                  )
                },
                onPauseJourney = bookDetailViewModel::pauseJourney,
                onResumeJourney = bookDetailViewModel::resumeJourney,
                onCompleteJourney = { sessionId ->
                  sensory(SensoryEvent.ReadingCompleted)
                  bookDetailViewModel.completeJourney(sessionId)
                },
                onCompleteJourneyWithUndo = { sessionId, note, onResult ->
                  val loadedTitle =
                    (bookDetailState as? com.example.feature.library.BookDetailUiState.Loaded)
                      ?.detail
                      ?.work
                      ?.title
                      .orEmpty()
                  bookDetailViewModel.completeJourneyWithUndo(
                    sessionId = sessionId,
                    note = note,
                    onCompleted = { snapshot ->
                      sensory(SensoryEvent.ReadingCompleted)
                      showCompletionUndoSnackbar(loadedTitle) {
                        bookDetailViewModel.restoreCompletion(snapshot)
                      }
                    },
                    onResult = onResult,
                  )
                },
                onProgressUpdated = showProgressUpdatedSnackbar,
                onSwitchActiveCopy = bookDetailViewModel::switchActiveCopy,
                onCheckMetadataUpdates = {
                  bookDetailViewModel.checkMetadataUpdates { foundCount ->
                    val message =
                      if (foundCount > 0) {
                        context.resources.getString(R.string.library_updates_found, foundCount)
                      } else {
                        context.resources.getString(R.string.library_updates_checked_none, 1)
                      }
                    scope.launch {
                      snackbarHostState.currentSnackbarData?.dismiss()
                      snackbarHostState.showSnackbar(
                        message = message,
                        duration = SnackbarDuration.Short,
                      )
                    }
                  }
                },
                onAcceptSuggestion = bookDetailViewModel::acceptMetadataSuggestion,
                onRejectSuggestion = bookDetailViewModel::rejectMetadataSuggestion,
                onToggleFeaturedOnHome = { featured ->
                  bookDetailViewModel.setFeaturedOnHome(featured) { success ->
                    if (!success) return@setFeaturedOnHome
                    sensory(SensoryEvent.FilterChipToggled)
                    val message =
                    context.getString(
                      if (featured) R.string.book_detail_featured_added_snackbar
                      else R.string.book_detail_featured_removed_snackbar,
                    )
                    scope.launch {
                      snackbarHostState.currentSnackbarData?.dismiss()
                      snackbarHostState.showSnackbar(
                        message = message,
                        duration = SnackbarDuration.Short,
                      )
                    }
                  }
                },
              )
            }
          }
        }
      }
    }

    // Marco 5: while the entry flight owns the screen, system back is
    // consumed here (composed after the NavHost, so it wins over the
    // detail handler during the flight; sheets cannot be open under the
    // touch-consuming overlay). PREPARING prevents the opening, the
    // flight reverses onto the origin, and a second press while
    // cancelling is consumed. Once the detail has landed this handler
    // disables and back is the normal origin-dependent return/pop.
    BackHandler(enabled = sharedCover.isEntryActive || sharedCover.isEntryCancelling) {
      onSharedCoverEntryCancelBack()
    }
    SharedCoverTransitionOverlay(
      controller = sharedCover,
      widthClass = widthClass,
      onOverlayReady = onSharedCoverOverlayReady,
    )
  }

  if (showEditProfileSheet) {
    val profileState by profileViewModel.uiState.collectAsStateWithLifecycle()
    EditProfileSheet(
      initialName = profileState.preferences.readerName,
      initialBio = profileState.preferences.readerBio,
      onDismiss = { showEditProfileSheet = false },
      onSave = { name, bio ->
        profileViewModel.updateIdentity(name = name, bio = bio) {
          showEditProfileSheet = false
        }
      },
    )
  }
}

@Composable
private fun EditorialBottomNavBar(
  currentDestination: NavDestination?,
  onNavigate: (TopLevelDestination) -> Unit,
  modifier: Modifier = Modifier,
) {
  val motion = DipeTheme.motion
  val squircleTopShape = remember { TopSquircleShape(cornerRadius = 24.dp) }
  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = squircleTopShape,
    color = DipeTheme.colors.bottomNavContainer,
    tonalElevation = DipeElevation.flat,
    shadowElevation = DipeElevation.flat,
  ) {
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .windowInsetsPadding(
            WindowInsets.navigationBars.union(
              WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
            )
          )
          .padding(
            start = DipeSpacing.md,
            end = DipeSpacing.md,
            top = DipeSpacing.compact,
            bottom = DipeSpacing.compact,
          )
          .heightIn(min = 52.dp)
          .selectableGroup(),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      TopLevelDestination.entries.forEach { dest ->
        val selected = currentDestination?.hasRoute(dest.route::class) == true
        val label = stringResource(dest.labelRes)
        val indicatorFraction by
          animateFloatAsState(
            targetValue = if (selected) 1f else 0f,
            animationSpec = motion.standardTween(180),
            label = "nav_tab_indicator_${dest.routeKey}",
          )
        val selectionProgressState =
          animateFloatAsState(
            targetValue = if (selected) 1f else 0f,
            animationSpec = motion.standardTween(180),
            label = "nav_tab_selection_progress_${dest.routeKey}",
          )

        Column(
          modifier =
            Modifier.weight(1f)
              .defaultMinSize(minWidth = 48.dp, minHeight = 52.dp)
              .clip(MaterialTheme.shapes.medium)
              .selectable(
                selected = selected,
                onClick = { onNavigate(dest) },
                role = Role.Tab,
              )
              .padding(horizontal = DipeSpacing.xs, vertical = DipeSpacing.xs)
              .testTag("nav_tab_${dest.routeKey}"),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
        ) {
          Box(
            modifier = Modifier.height(2.5.dp).fillMaxWidth(),
            contentAlignment = Alignment.Center,
          ) {
            if (indicatorFraction > 0.01f) {
              Box(
                modifier =
                  Modifier.width(26.dp * indicatorFraction)
                    .height(2.5.dp)
                    .background(
                      color = DipeTheme.colors.bottomNavContent,
                      shape = CircleShape,
                    )
              )
            }
          }
          Box(
            modifier = Modifier.size(24.dp),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = dest.unselectedIcon,
              contentDescription = label,
              tint = DipeTheme.colors.bottomNavContentMuted,
              modifier =
                Modifier.size(24.dp)
                  .graphicsLayer { alpha = (1f - selectionProgressState.value).coerceIn(0f, 1f) },
            )
            Icon(
              imageVector = dest.selectedIcon,
              contentDescription = null,
              tint = DipeTheme.colors.bottomNavContent,
              modifier =
                Modifier.size(24.dp)
                  .graphicsLayer { alpha = selectionProgressState.value.coerceIn(0f, 1f) },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun EditorialSideNavBar(
  currentDestination: NavDestination?,
  onNavigate: (TopLevelDestination) -> Unit,
  modifier: Modifier = Modifier,
) {
  val motion = DipeTheme.motion
  val layoutDirection = LocalLayoutDirection.current
  val sidebarShape = remember { EndSquircleShape(cornerRadius = 24.dp) }
  val realSystemInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
  val startSafeInset = realSystemInsets.calculateStartPadding(layoutDirection)
  val topSystemInset = realSystemInsets.calculateTopPadding()
  val bottomSystemInset = realSystemInsets.calculateBottomPadding()
  val symmetricVerticalMargin = maxOf(topSystemInset, bottomSystemInset)
  val activePillColor = DipeTheme.colors.bottomNavContent.copy(alpha = 0.16f)

  Box(
    modifier =
      modifier
        .fillMaxHeight()
        .padding(top = symmetricVerticalMargin, bottom = symmetricVerticalMargin)
  ) {
    Surface(
      modifier = Modifier.fillMaxHeight().testTag("dipe_navigation_rail"),
      shape = sidebarShape,
      color = DipeTheme.colors.bottomNavContainer,
      tonalElevation = DipeElevation.flat,
      shadowElevation = DipeElevation.flat,
    ) {
      BoxWithConstraints(modifier = Modifier.fillMaxHeight()) {
        val railUsefulHeight = maxHeight
        val isCompactHeight = railUsefulHeight < 360.dp
        val outerVerticalPadding = if (isCompactHeight) DipeSpacing.sm else DipeSpacing.md
        val itemGap = if (isCompactHeight) DipeSpacing.xs else DipeSpacing.compact
        val itemVerticalPadding = if (isCompactHeight) 6.dp else 10.dp
        val iconLabelGap = if (isCompactHeight) 2.dp else 4.dp

        Column(
          modifier =
            Modifier.verticalScroll(rememberScrollState())
              .heightIn(min = railUsefulHeight)
              .padding(
                start = startSafeInset + DipeSpacing.md,
                end = DipeSpacing.md,
                top = outerVerticalPadding,
                bottom = outerVerticalPadding,
              )
              .width(IntrinsicSize.Max)
              .widthIn(min = 104.dp)
              .selectableGroup(),
          verticalArrangement = Arrangement.spacedBy(itemGap, Alignment.CenterVertically),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          TopLevelDestination.entries.forEach { dest ->
            val selected = currentDestination?.hasRoute(dest.route::class) == true
            val label = stringResource(dest.labelRes)
            val pillColor by
              animateColorAsState(
                targetValue = if (selected) activePillColor else Color.Transparent,
                animationSpec = motion.standardTween(180),
                label = "nav_rail_pill_${dest.routeKey}",
              )
            val iconColor =
              if (selected) DipeTheme.colors.bottomNavContent else DipeTheme.colors.bottomNavContentMuted
            val labelColor =
              if (selected) DipeTheme.colors.bottomNavContent else DipeTheme.colors.bottomNavContentMuted
            val labelStyle =
              if (selected) DipeTheme.typography.navBarLabelActive
              else DipeTheme.typography.navBarLabel

            Column(
              modifier =
                Modifier.fillMaxWidth()
                  .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                  .clip(CircleShape)
                  .background(pillColor)
                  .selectable(
                    selected = selected,
                    onClick = { onNavigate(dest) },
                    role = Role.Tab,
                  )
                  .padding(horizontal = 14.dp, vertical = itemVerticalPadding)
                  .testTag("nav_rail_${dest.routeKey}"),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(iconLabelGap, Alignment.CenterVertically),
            ) {
              Icon(
                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                contentDescription = label,
                tint = iconColor,
                modifier = Modifier.size(22.dp),
              )
              Text(
                text = label,
                style = labelStyle,
                color = labelColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
internal fun DipeShellSnackbar(data: SnackbarData) {
  val baseTypography = MaterialTheme.typography
  val uiBody = DipeTheme.typography.uiBody
  val uiLabel = DipeTheme.typography.uiLabel
  val snackbarTypography =
    remember(baseTypography, uiBody, uiLabel) {
      baseTypography.copy(
        bodyMedium = uiBody,
        labelLarge = uiLabel,
      )
    }

  MaterialTheme(
    colorScheme = MaterialTheme.colorScheme,
    typography = snackbarTypography,
    shapes = MaterialTheme.shapes,
  ) {
    Snackbar(
      snackbarData = data,
      shape = MaterialTheme.shapes.medium,
      containerColor = DipeTheme.colors.inkActionContainer,
      contentColor = DipeTheme.colors.inkActionContent,
      actionColor = DipeTheme.colors.inkActionContent,
    )
  }
}

private tailrec fun Context.findActivity(): Activity? =
  when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
  }
