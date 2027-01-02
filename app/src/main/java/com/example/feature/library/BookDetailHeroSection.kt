package com.example.feature.library

import android.app.Activity
import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.LocalDipeTypography
import com.example.core.designsystem.WindowWidthClass
import com.example.core.designsystem.components.BookCoverAnalyzer
import com.example.core.designsystem.components.BookCoverVisualAnalysis
import com.example.core.designsystem.components.BookStage3dAutoReturnPhase
import com.example.core.designsystem.components.BookStage3dCameraState
import com.example.core.designsystem.components.CinematicBook3dStage
import com.example.core.designsystem.components.EditorialMetadataStrip
import com.example.core.model.AppLanguage
import com.example.core.model.Edition
import com.example.core.model.EditionWithBookCopies
import com.example.core.model.Work
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Alpha the hero layer displays. Marco 2 handoff must be synchronous: the
 * overlay leaves composition in the same recomposition that reports
 * [sharedCoverRevealed], while the effect that snaps the E animatable runs
 * after composition. Deriving alpha here means that frame already shows the
 * hero instead of one frame with no book. Other origins pass false and keep
 * the E entrance untouched.
 */
internal fun bookDetailHeroDisplayedAlpha(
  sharedCoverRevealed: Boolean,
  stageAlpha: Float,
  sharedCoverHeroHidden: Boolean = false,
): Float =
  when {
    // Marco 3: the return overlay is the single visible representation.
    sharedCoverHeroHidden -> 0f
    sharedCoverRevealed -> 1f
    else -> stageAlpha
  }

/** E-layer values a hero composition starts from. */
internal data class BookDetailHeroEntranceState(
  val alpha: Float,
  val offsetYDp: Float,
  val scale: Float,
)

/**
 * Scroll re-entry must not replay the entrance: when this exact edition
 * was already presented in this detail opening (state hoisted above the
 * LazyColumn item, which is disposed when scrolled away), the hero is
 * born at rest. A different edition, or first opening, keeps the E
 * entrance. Edition switches while composed still hide/reveal below.
 */
internal fun bookDetailHeroEntranceInitialState(
  presentedEditionKey: String?,
  editionKey: String,
): BookDetailHeroEntranceState =
  if (presentedEditionKey != null && presentedEditionKey == editionKey) {
    BookDetailHeroEntranceState(alpha = 1f, offsetYDp = 0f, scale = 1f)
  } else {
    BookDetailHeroEntranceState(alpha = 0f, offsetYDp = 10f, scale = 0.99f)
  }

internal data class HeroCircleButtonColors(
  val background: Color,
  val icon: Color,
)

/**
 * Exact top-bar circular button palette derived from the active Libris theme:
 * - Paper: #FAF8F3 bg / #635D55 icon
 * - Sepia: #F1E9D6 bg / #635545 icon
 * - Tinta: #12110F bg / #A79F93 icon
 */
internal fun bookDetailHeroCircleButtonColors(
  colorScheme: ColorScheme,
): HeroCircleButtonColors =
  HeroCircleButtonColors(
    background = colorScheme.background,
    icon = colorScheme.onSurfaceVariant,
  )

@Composable
private fun HeroCircleButton(
  onClick: () -> Unit,
  testTag: String,
  containerColor: Color,
  content: @Composable () -> Unit,
) {
  Box(
    contentAlignment = Alignment.Center,
    modifier =
      Modifier.size(48.dp)
        .testTag(testTag)
        .clickable(
          role = Role.Button,
          interactionSource = remember { MutableInteractionSource() },
          indication = ripple(bounded = false, radius = 24.dp),
          onClick = onClick,
        ),
  ) {
    Surface(
      shape = CircleShape,
      color = containerColor,
      shadowElevation = 0.dp,
      tonalElevation = 0.dp,
      modifier = Modifier.size(44.dp),
    ) {
      Box(contentAlignment = Alignment.Center) { content() }
    }
  }
}

/** Dense sampling keeps the shader's piecewise-linear interpolation smooth. */
internal const val BOOK_DETAIL_HERO_GRADIENT_STOP_COUNT = 65

/**
 * Quintic smootherstep dissolve amount at [fraction] of the hero height.
 * The geometry is unchanged: full color through 0.16 and pure background
 * from 0.66 onward. Unlike cubic smoothstep, both slope and curvature are
 * zero at the ends, so the dissolve neither starts nor stops abruptly.
 */
internal fun bookDetailHeroGradientDissolve(fraction: Float): Float {
  val x = ((fraction - 0.16f) / 0.50f).coerceIn(0f, 1f)
  return x * x * x * (x * (x * 6f - 15f) + 10f)
}

/**
 * Gradient color at [fraction], interpolated in OKLab rather than sRGB.
 * A straight OKLab path preserves the color's presence through the middle
 * of the dissolve instead of collapsing through a grayish mauve band.
 * Exact endpoints are returned untouched.
 */
internal fun bookDetailHeroGradientColorAt(
  coverColor: Color,
  background: Color,
  fraction: Float,
): Color {
  val dissolve = bookDetailHeroGradientDissolve(fraction)
  return when {
    dissolve <= 0f -> coverColor
    dissolve >= 1f -> background
    else -> coverColor.toOklab().mix(background.toOklab(), dissolve).toColor()
  }
}

/**
 * Cover backdrop stops. [coverColor] is already resolved and vividly tamed
 * by [BackdropColorResolver] for the active theme, including Tinta; this
 * function only holds it at the top and dissolves it into the background.
 *
 * Android interpolates linearly between gradient stops, so sampling the
 * curve at only a few points turns its slope into a staircase with visible
 * kinks. Sixty-five stops make adjacent slope changes imperceptible while
 * keeping the same hold and dissolve geometry in every theme.
 */
internal fun bookDetailHeroGradientStops(
  coverColor: Color?,
  background: Color,
  isDarkTheme: Boolean,
): List<Pair<Float, Color>> {
  if (coverColor == null) return listOf(0f to background, 1f to background)
  val top = coverColor.toOklab()
  val bottom = background.toOklab()
  return (0 until BOOK_DETAIL_HERO_GRADIENT_STOP_COUNT).map { i ->
    val fraction = i / (BOOK_DETAIL_HERO_GRADIENT_STOP_COUNT - 1).toFloat()
    val dissolve = bookDetailHeroGradientDissolve(fraction)
    val color =
      when {
        dissolve <= 0f -> coverColor
        dissolve >= 1f -> background
        else -> top.mix(bottom, dissolve).toColor()
      }
    fraction to color
  }
}

/**
 * Awaits the remaining foreground wait for [generation] on [camera], consuming
 * each elapsed segment exactly once before checking whether the wait is done,
 * and calls [BookStage3dCameraState.beginAutoReturn] only once remaining time
 * reaches zero. Cancellation preserves partial foreground elapsed time in
 * `finally` without forcing continuation or starting the return.
 */
internal suspend fun awaitAndBeginBookDetailAutoReturn(
  camera: BookStage3dCameraState,
  generation: Int,
  elapsedRealtimeMillis: () -> Long = { SystemClock.elapsedRealtime() },
  delayMillis: suspend (Long) -> Unit = { delay(it) },
): Boolean {
  while (
    camera.autoReturnPhase == BookStage3dAutoReturnPhase.WAITING &&
      camera.autoReturnGeneration == generation
  ) {
    val remainingMillis = camera.autoReturnWaitRemainingMillis(generation)
    if (remainingMillis <= 0L) {
      return camera.beginAutoReturn(generation)
    }
    val segmentStartMillis = elapsedRealtimeMillis()
    var segmentConsumed = false
    try {
      delayMillis(remainingMillis)
      camera.consumeAutoReturnWait(
        generation = generation,
        elapsedMillis = (elapsedRealtimeMillis() - segmentStartMillis).coerceAtLeast(0L),
      )
      segmentConsumed = true
    } finally {
      if (!segmentConsumed) {
        camera.consumeAutoReturnWait(
          generation = generation,
          elapsedMillis = (elapsedRealtimeMillis() - segmentStartMillis).coerceAtLeast(0L),
        )
      }
    }
  }
  return false
}

/**
 * Status-bar polarity for the gradient color currently behind the bar.
 * Returns null when [current] already has the right polarity, so scroll
 * layout callbacks can keep bounds in a plain holder and write snapshot
 * state only on an actual polarity flip.
 */
internal fun bookDetailHeroStatusPolarityUpdate(
  current: Boolean?,
  coverColor: Color,
  background: Color,
  bounds: Rect?,
): Boolean? {
  val topColor =
    if (bounds == null || bounds.height <= 0f) {
      coverColor
    } else {
      val fraction = (-bounds.top / bounds.height).coerceIn(0f, 1f)
      bookDetailHeroGradientColorAt(coverColor, background, fraction)
    }
  val resolved =
    BackdropColorResolver.resolveUseDarkStatusIcons(
      topColor = topColor,
      previousUseDarkStatusIcons = current,
    )
  return resolved.takeIf { it != current }
}

/**
 * Hero spacers for the first-fold budget. Stage→title is fixed at 68dp, so
 * the title top never moves with title length or viewport budget; a longer
 * title grows downward. The metadata strip is equidistant: the space
 * author→metadata equals metadata→reading card (the hero bottom padding,
 * with no extra gap added by the caller). Both share the remaining budget
 * equally, with a 24dp minimum each; past that the hero grows taller than
 * the target and the page scrolls, never clipping or overlapping.
 * [availableFlex] is the height left for the two equidistant spaces once
 * every fixed child and the fixed stage→title space are measured; null
 * means no budget (natural rhythm, landscape).
 */
internal data class BookDetailHeroSpacers(
  val stageToTitle: Dp,
  val authorToMetadata: Dp,
  val bottomPadding: Dp,
)

internal fun bookDetailHeroSpacers(availableFlex: Dp?): BookDetailHeroSpacers {
  val stageToTitle = 68.dp
  if (availableFlex == null) {
    return BookDetailHeroSpacers(stageToTitle, 84.dp, 49.dp)
  }
  val each = maxOf(availableFlex / 2, 24.dp)
  return BookDetailHeroSpacers(stageToTitle, each, each)
}

@Composable
internal fun BookDetailHeroSection(
  work: Work,
  editions: List<EditionWithBookCopies>,
  focusedEdition: Edition?,
  heroMetadata: BookDetailHeroMetadata,
  focusedIndex: Int,
  onSelectEdition: (Long) -> Unit,
  widthClass: WindowWidthClass,
  language: AppLanguage,
  horizontalPadding: Dp,
  onNavigateBack: () -> Unit,
  onOpenEditActions: () -> Unit,
  onToggleFavorite: (Boolean) -> Unit,
  topInsetPadding: Dp = 0.dp,
  modifier: Modifier = Modifier,
  // First-fold anchoring: when set, the hero aims for exactly this height.
  // Stage→title stays fixed; the metadata strip sits equidistant between
  // the title block and the reading card below. When even the minimum
  // equidistant spaces overflow the target, the hero grows past it instead
  // of clipping anything. Null keeps the natural rhythm (landscape).
  targetHeight: Dp? = null,
  // Marco 2 shared-element: when the grid transition owns the entrance, the
  // E settle-in must not run concurrently; the hero stage stays hidden until
  // handoff reveals it instantly. Other origins keep the E entrance.
  sharedCoverSuppressEntrance: Boolean = false,
  sharedCoverRevealed: Boolean = false,
  // Marco 3: hide the hero while the return overlay owns the book.
  sharedCoverHeroHidden: Boolean = false,
  // Args: bounds (real, unclipped), cover width, stage height, edition
  // id, params, settled, visible fraction of the book in the window.
  onStageBoundsChanged: ((Rect, Dp, Dp, Long?, BookDetailStageParams, Boolean, Float) -> Unit)? = null,
  // Presented-edition memory + camera retained above the LazyColumn item
  // so scroll dispose/re-entry neither replays the E entrance nor loses
  // the pose. Null keeps the standalone hero behavior.
  presentedEditionKey: String? = null,
  onEditionPresented: ((String) -> Unit)? = null,
  retainedStageCamera: BookStage3dCameraState? = null,
  onStagePoseProviderChanged: (((() -> com.example.core.designsystem.components.BookStage3dPose)?) -> Unit)? = null,
  // Marco 4B: non-null only for a single unambiguous primary contributor
  // whose name is exactly the displayed author; otherwise plain text.
  heroAuthorContributorId: Long? = null,
  heroAuthorAutoIdentify: Boolean = false,
  onOpenAuthor: ((Long) -> Unit)? = null,
  onIdentifyAuthor: ((Long) -> Unit)? = null,
  // Pending metadata suggestions: the top-bar update button only exists
  // while there is something to review, immediately left of favorite.
  pendingSuggestionsCount: Int = 0,
  onReviewSuggestions: () -> Unit = {},
) {
  // The backdrop comes from the Stage's own settled cover analysis, never
  // a second extraction. It is keyed by work, not edition: changing edition
  // keeps the previous resolved color as the crossfade source until the new
  // settled analysis arrives, so the stage never dips through the theme
  // background. A cached analysis seeds the first frame synchronously.
  var coverAnalysis by remember(work.id) {
    mutableStateOf<BookCoverVisualAnalysis?>(
      focusedEdition?.coverUri?.takeIf { it.isNotBlank() }?.let {
        BookCoverAnalyzer.getCached(it)
      }
    )
  }
  LaunchedEffect(work.id, focusedEdition?.id, focusedEdition?.coverUri) {
    focusedEdition?.coverUri?.takeIf { it.isNotBlank() }?.let { uri ->
      BookCoverAnalyzer.getCached(uri)?.let { coverAnalysis = it }
    }
  }
  val heroBackground = MaterialTheme.colorScheme.background
  val isDarkTheme = heroBackground.luminance() < 0.5f
  val backdropTheme =
    when {
      isDarkTheme -> BackdropTheme.TINTA
      heroBackground.toOklab().distanceTo(Color(0xFFF1E9D6).toOklab()) <
        heroBackground.toOklab().distanceTo(Color(0xFFFAF8F3).toOklab()) ->
        BackdropTheme.SEPIA
      else -> BackdropTheme.PAPER
    }
  var useDarkStatusIcons by remember(work.id, backdropTheme) {
    mutableStateOf<Boolean?>(null)
  }
  val backdropResolution =
    remember(coverAnalysis, backdropTheme, heroBackground, useDarkStatusIcons) {
      coverAnalysis?.let {
        BackdropColorResolver.resolve(
          analysis = it,
          theme = backdropTheme,
          background = heroBackground,
          previousUseDarkStatusIcons = useDarkStatusIcons,
        )
      }
    }
  LaunchedEffect(backdropResolution?.useDarkStatusIcons) {
    backdropResolution?.useDarkStatusIcons?.let { useDarkStatusIcons = it }
  }
  val motion = DipeTheme.motion
  val animatedCoverColorState =
    animateColorAsState(
      targetValue = backdropResolution?.color ?: heroBackground,
      animationSpec = motion.standardTween(durationMillis = 420),
      label = "bookDetailHeroCoverColor",
    )
  val animatedCoverColor by animatedCoverColorState
  val gradientStops =
    remember(animatedCoverColor, heroBackground, isDarkTheme) {
      bookDetailHeroGradientStops(
        coverColor = animatedCoverColor,
        background = heroBackground,
        isDarkTheme = isDarkTheme,
      )
    }
  val gradientBrush =
    remember(gradientStops) {
      Brush.verticalGradient(colorStops = gradientStops.toTypedArray())
    }

  // The gradient passes behind the status bar, so icon polarity follows the
  // actual animated top color while the hero top is under the bar. Bounds
  // are tracked below; once scrolled past the dissolve, the theme polarity
  // returns. Hysteresis in the resolver prevents flicker mid-crossfade.
  // Bounds live in a plain holder, never snapshot state: writing them on
  // scroll frames recomposed the whole hero (and traversed the Stage)
  // dozens of times per fling. Only an actual status-icon polarity flip
  // writes state; layout and color-animation callbacks share this update.
  val heroBoundsHolder =
    remember(work.id) {
      object {
        var bounds: Rect? = null
      }
    }
  val resolvedUseDarkStatusIconsState =
    remember(work.id, backdropTheme) {
      mutableStateOf(
        BackdropColorResolver.resolveUseDarkStatusIcons(
          topColor = backdropResolution?.color ?: heroBackground,
          previousUseDarkStatusIcons = useDarkStatusIcons,
        )
      )
    }
  val resolvedUseDarkStatusIcons by resolvedUseDarkStatusIconsState
  val latestHeroBackground by rememberUpdatedState(heroBackground)
  fun updateStatusPolarity() {
    bookDetailHeroStatusPolarityUpdate(
      current = resolvedUseDarkStatusIconsState.value,
      coverColor = animatedCoverColorState.value,
      background = latestHeroBackground,
      bounds = heroBoundsHolder.bounds,
    )?.let { resolvedUseDarkStatusIconsState.value = it }
  }
  // The 420 ms backdrop crossfade can flip polarity without any scroll;
  // observe the animation state outside composition so those frames do
  // not recompose the hero just to recolor status icons.
  LaunchedEffect(animatedCoverColorState, heroBackground) {
    snapshotFlow { animatedCoverColorState.value }.collect { updateStatusPolarity() }
  }
  val view = LocalView.current
  if (!view.isInEditMode) {
    SideEffect {
      val window = (view.context as? Activity)?.window
      if (window != null) {
        WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars =
          resolvedUseDarkStatusIcons
      }
    }
    DisposableEffect(view, isDarkTheme) {
      onDispose {
        val window = (view.context as? Activity)?.window
        if (window != null) {
          WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars =
            !isDarkTheme
        }
      }
    }
  }
  // Flat circular top controls derived from the active Libris theme
  // (Paper, Sepia, Tinta). HeroCircleButton carries 2.dp transparent touch
  // padding around its 44.dp visual circle, so horizontal/top offsets
  // cancel it out while spacedBy(4.dp) gives an 8.dp visual gap between
  // Favoritar and Editar.
  val heroButtonColors = bookDetailHeroCircleButtonColors(MaterialTheme.colorScheme)
  // The update-suggestions glyph and the filled favorite heart follow the
  // gradient: their tint is the resolved backdrop top color, adjusted only
  // in lightness when it would not read on the opaque circle. Before the
  // cover analysis settles there is no backdrop color yet, so they keep
  // the theme secondary and crossfade into the backdrop hue with the same
  // 420 ms rhythm as the gradient itself. Back, edit and the empty heart
  // stay on the neutral theme icon color.
  val heroAccentIconTarget =
    backdropResolution?.color?.let { backdropColor ->
      BackdropColorResolver.resolveAccentIconColor(
        backdropColor = backdropColor,
        circleBackground = heroButtonColors.background,
      )
    } ?: MaterialTheme.colorScheme.secondary
  val animatedHeroAccentIconColor by
    animateColorAsState(
      targetValue = heroAccentIconTarget,
      animationSpec = motion.standardTween(durationMillis = 420),
      label = "bookDetailHeroAccentIconColor",
    )

  // Stage D: one persistent cinematic book for the focused edition.
  // Horizontal drags rotate it through the decoupled Lab camera;
  // vertical drags are left unconsumed for the detail scroll. Edition
  // changes are explicit controls below, never a swipe on the book.
  val stageCoverWidth = if (widthClass == WindowWidthClass.COMPACT) 200.dp else 220.dp
  val stageHeight = if (widthClass == WindowWidthClass.COMPACT) 360.dp else 400.dp
  // Keying the camera by work+edition makes the initial pose
  // deterministic on every edition change, in the first composition.
  val localStageCamera =
    remember(work.id, focusedEdition?.id) { BookStage3dCameraState() }
  val stageCamera = retainedStageCamera ?: localStageCamera
  val stagePoseProvider = remember(stageCamera) { { stageCamera.pose } }
  LaunchedEffect(stageCamera) {
    for (ignored in stageCamera.frameWakeups) {
      // Marco 6D: while momentum remains, keep waking per frame and
      // integrate it by real elapsed time; when neither deltas nor
      // inertia are active the loop suspends again, as before.
      var lastFrameNanos: Long? = null
      while (
        stageCamera.hasPendingCameraUpdates ||
          stageCamera.isInertiaActive ||
          stageCamera.isAutoReturnActive
      ) {
        withFrameNanos { frameNanos ->
          stageCamera.flushPendingCameraUpdates()
          val previous = lastFrameNanos
          if (previous != null) {
            val dtSeconds = (frameNanos - previous) / 1_000_000_000f
            if (stageCamera.isInertiaActive) {
              stageCamera.advanceInertia(dtSeconds)
            } else if (stageCamera.isAutoReturnActive) {
              // A background gap pauses the return inside
              // advanceAutoReturn instead of jumping the pose.
              stageCamera.advanceAutoReturn(dtSeconds)
            }
          }
          lastFrameNanos = frameNanos
        }
      }
    }
  }
  val stageParams =
    remember(work, focusedEdition) { bookDetailStageParams(work, focusedEdition) }
  // Marco 3: register the live camera pose so a return starts from the
  // exact presented orientation. Capture flushes pending camera deltas
  // first, so a back press mid-drag does not lose the last movement.
  // Keyed only by the camera: the shell callback is stable, and a
  // dispose (hero scrolled out of the LazyColumn) invalidates the
  // return snapshot in the controller.
  val latestOnStagePoseProviderChanged by
    rememberUpdatedState(onStagePoseProviderChanged)
  val capturePoseProvider =
    remember(stageCamera) {
      {
        stageCamera.flushPendingCameraUpdates()
        // Marco 6D: back during momentum freezes the exact presented
        // pose; the hero must not keep turning behind the return
        // overlay and reappear elsewhere on a fallback.
        stageCamera.stopInertia()
        stageCamera.pose
      }
    }
  DisposableEffect(stageCamera) {
    latestOnStagePoseProviderChanged?.invoke(capturePoseProvider)
    onDispose {
      stageCamera.stopInertia()
      latestOnStagePoseProviderChanged?.invoke(null)
    }
  }
  // Latest stage bounds in a plain holder, not snapshot state: writing
  // state on every detail-scroll frame would recompose the hero.
  val stageBoundsHolder =
    remember {
      object {
        var bounds: Rect? = null
        var visibleFraction: Float = 1f
      }
    }

  // Stage E: cinematic edition transition on the single Stage. The book
  // recedes briefly in the direction of travel, the edition swaps while
  // the layer is invisible (so materials never mix), and the new book
  // settles in only when the C1 gate reports final materials ready.
  // No fixed delay simulates readiness; reduce-motion snaps via
  // DipeTheme.motion specs. Rapid requests coalesce: only the latest
  // target is ever selected.
  // Automatic return rest wait: 5 s of foreground time only, after
  // inertia has fully ended (the camera schedules the wait). Each
  // resumed segment consumes its elapsed time into the camera, so
  // backgrounding neither fires the return unseen nor restarts or
  // jumps it on foreground. Generation checks make a wait callback
  // from a cancelled interaction inert. Reduce-motion cancels any
  // armed wait/return and never starts autonomous motion.
  val lifecycleOwner = LocalLifecycleOwner.current
  var isResumed by
    remember(lifecycleOwner) {
      mutableStateOf(
        lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
      )
    }
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, _ ->
      isResumed =
        lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    isResumed =
      lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }
  LaunchedEffect(
    stageCamera,
    stageCamera.autoReturnPhase,
    stageCamera.autoReturnGeneration,
    isResumed,
    motion.reduceMotion,
  ) {
    if (motion.reduceMotion) {
      stageCamera.cancelAutoReturn()
      return@LaunchedEffect
    }
    if (
      stageCamera.autoReturnPhase != BookStage3dAutoReturnPhase.WAITING ||
        !isResumed
    ) {
      return@LaunchedEffect
    }
    awaitAndBeginBookDetailAutoReturn(
      camera = stageCamera,
      generation = stageCamera.autoReturnGeneration,
    )
  }
  val editionKey = stageParams.backArtworkKey
  val entranceInitialState =
    remember(work.id) {
      bookDetailHeroEntranceInitialState(presentedEditionKey, editionKey)
    }
  val stageAlpha = remember { Animatable(entranceInitialState.alpha) }
  val stageOffsetXDp = remember { Animatable(0f) }
  val stageOffsetYDp = remember { Animatable(entranceInitialState.offsetYDp) }
  val stageScale = remember { Animatable(entranceInitialState.scale) }
  var readyEditionKey by remember { mutableStateOf<String?>(null) }
  var lastSeenEditionKey by remember { mutableStateOf<String?>(null) }

  // Edition changed outside the controls (or first swap after the
  // fade-out): keep the layer hidden until readiness so the reveal
  // never pops in at full opacity.
  LaunchedEffect(editionKey) {
    if (lastSeenEditionKey != null && lastSeenEditionKey != editionKey) {
      stageAlpha.snapTo(0f)
      stageOffsetXDp.snapTo(0f)
      stageOffsetYDp.snapTo(6f)
      stageScale.snapTo(0.99f)
    }
    lastSeenEditionKey = editionKey
  }
  // Marco 2 handoff: reveal instantly, no second entrance animation.
  LaunchedEffect(sharedCoverRevealed) {
    if (sharedCoverRevealed) {
      stageAlpha.snapTo(1f)
      stageOffsetXDp.snapTo(0f)
      stageOffsetYDp.snapTo(0f)
      stageScale.snapTo(1f)
    }
  }
  // Reveal, synced to C1 readiness for the currently focused edition.
  LaunchedEffect(readyEditionKey, editionKey, sharedCoverSuppressEntrance, sharedCoverRevealed) {
    if (
      readyEditionKey == editionKey &&
        stageAlpha.value < 1f &&
        !(sharedCoverSuppressEntrance && !sharedCoverRevealed)
    ) {
      launch { stageAlpha.animateTo(1f, motion.standardTween(320)) }
      launch { stageOffsetXDp.animateTo(0f, motion.standardTween(320)) }
      launch { stageOffsetYDp.animateTo(0f, motion.standardTween(320)) }
      stageScale.animateTo(1f, motion.standardTween(320))
    }
  }
  // Marco 3: report the real hero presentation for the return snapshot.
  // Settled means C1 final materials for this edition and the E layer
  // fully at rest; the return overlay may only take over from there,
  // otherwise the takeover would jump from a still-settling hero.
  val heroSettled =
    readyEditionKey == editionKey &&
      stageAlpha.value == 1f &&
      stageOffsetXDp.value == 0f &&
      stageOffsetYDp.value == 0f &&
      stageScale.value == 1f
  val latestOnEditionPresented by rememberUpdatedState(onEditionPresented)
  LaunchedEffect(heroSettled, editionKey) {
    if (heroSettled) latestOnEditionPresented?.invoke(editionKey)
  }
  val latestStageParams by rememberUpdatedState(stageParams)
  val latestFocusedEditionId by rememberUpdatedState(focusedEdition?.id)
  val latestHeroSettled by rememberUpdatedState(heroSettled)
  val latestOnStageBoundsChanged by rememberUpdatedState(onStageBoundsChanged)
  fun reportStageBounds(bounds: Rect) {
    latestOnStageBoundsChanged?.invoke(
      bounds,
      stageCoverWidth,
      stageHeight,
      latestFocusedEditionId,
      latestStageParams,
      latestHeroSettled,
      stageBoundsHolder.visibleFraction,
    )
  }
  // Re-report when identity/readiness changes even if bounds did not
  // move; scroll movement reports directly from onGloballyPositioned.
  LaunchedEffect(stageParams, focusedEdition?.id, heroSettled) {
    stageBoundsHolder.bounds?.let { bounds -> reportStageBounds(bounds) }
  }

  // Stable Stage callbacks + skippable host below: inline lambdas were
  // recreated by every hero recomposition and made the expensive Stage
  // composition re-execute with it during scroll.
  val latestEditionKey by rememberUpdatedState(editionKey)
  val onStageFirstFrameReadyChanged =
    remember {
      { ready: Boolean ->
        readyEditionKey = if (ready) latestEditionKey else null
      }
    }
  val onStageCoverVisualAnalysisChanged =
    remember {
      { analysis: BookCoverVisualAnalysis? ->
        if (analysis != null) coverAnalysis = analysis
      }
    }

  val density = LocalDensity.current
  // This Compose version has no WindowInfo.containerSize; configuration
  // screen size shares the boundsInWindow coordinate space closely
  // enough for the visible-fraction gate (same approach as the gallery).
  val configuration = LocalConfiguration.current
  val windowWidthPx = with(density) { configuration.screenWidthDp.dp.toPx() }.toInt()
  val windowHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }.toInt()

  // Custom layout: every child is measured once with unbounded height, so
  // a long title/author/metadata block is never clipped. The flexible
  // spacers absorb the difference against [targetHeight] (see
  // bookDetailHeroSpacers); when even the minimum spacers do not fit, the
  // hero simply grows taller than the target and the caller scrolls.
  Layout(
    modifier =
      modifier
        .fillMaxWidth()
        .onGloballyPositioned {
          heroBoundsHolder.bounds = it.boundsInWindow()
          updateStatusPolarity()
        }
        .background(gradientBrush)
        .testTag("book_detail_hero_gradient"),
    content = {
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .padding(horizontal = (horizontalPadding - 2.dp).coerceAtLeast(0.dp))
            .layoutId("hero_top_bar"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        HeroCircleButton(
          onClick = onNavigateBack,
          testTag = "book_detail_back_button",
          containerColor = heroButtonColors.background,
      ) {
          Icon(
            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
            contentDescription = stringResource(R.string.cd_back),
            tint = heroButtonColors.icon,
            modifier = Modifier.size(20.dp),
          )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          if (pendingSuggestionsCount > 0) {
            HeroCircleButton(
              onClick = onReviewSuggestions,
              testTag = "book_detail_update_suggestions_button",
              containerColor = heroButtonColors.background,
            ) {
              Icon(
                painter = painterResource(R.drawable.ic_detail_update_suggestions),
                contentDescription =
                  stringResource(R.string.detail_suggestions_banner, pendingSuggestionsCount),
                tint = animatedHeroAccentIconColor,
                modifier = Modifier.size(20.dp),
              )
            }
          }
          HeroCircleButton(
            onClick = { onToggleFavorite(work.isFavorite) },
            testTag = "book_detail_favorite_button",
            containerColor = heroButtonColors.background,
          ) {
            Icon(
              imageVector =
                if (work.isFavorite) Icons.Filled.Favorite
                else Icons.Outlined.FavoriteBorder,
              contentDescription = stringResource(R.string.cd_toggle_favorite),
              tint =
                if (work.isFavorite) animatedHeroAccentIconColor
                else heroButtonColors.icon,
              modifier = Modifier.size(20.dp),
            )
          }
          HeroCircleButton(
            onClick = onOpenEditActions,
            testTag = "book_detail_edit_button",
            containerColor = heroButtonColors.background,
          ) {
            Icon(
              imageVector = Icons.Outlined.Edit,
              contentDescription = stringResource(R.string.book_detail_edit),
              tint = heroButtonColors.icon,
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }

      Box(
        modifier =
          Modifier.fillMaxWidth()
            .height(stageHeight)
            .onGloballyPositioned {
              // Real unclipped bounds: boundsInWindow() pre-clips a
              // partially off-screen stage, which displaced the return
              // overlay by exactly the clipped amount.
              val bounds = it.sharedCoverRealBoundsInWindow()
              stageBoundsHolder.bounds = bounds
              stageBoundsHolder.visibleFraction =
                sharedCoverHeroVisibleFraction(
                  stageBounds = bounds,
                  coverWidthPx = with(density) { stageCoverWidth.toPx() },
                  stageHeightPx = with(density) { stageHeight.toPx() },
                  windowWidthPx = windowWidthPx,
                  windowHeightPx = windowHeightPx,
                )
              reportStageBounds(bounds)
            }
            .bookDetailStageRotationGesture(stageCamera, motion.reduceMotion)
            .testTag("book_detail_edition_cover_${focusedEdition?.id ?: 0L}")
            .layoutId("hero_stage"),
        contentAlignment = Alignment.Center,
      ) {
        Box(
          modifier =
            Modifier.fillMaxWidth()
              .height(stageHeight)
              .graphicsLayer {
                // Synchronous handoff: when the shared-cover overlay leaves,
                // this layer is already opaque and settled in the same
                // frame. The LaunchedEffect snap only syncs the E state
                // for after the controller clears.
                alpha =
                  bookDetailHeroDisplayedAlpha(
                    sharedCoverRevealed,
                    stageAlpha.value,
                    sharedCoverHeroHidden,
                  )
                translationX = if (sharedCoverRevealed) 0f else stageOffsetXDp.value.dp.toPx()
                translationY = if (sharedCoverRevealed) 0f else stageOffsetYDp.value.dp.toPx()
                scaleX = if (sharedCoverRevealed) 1f else stageScale.value
                scaleY = if (sharedCoverRevealed) 1f else stageScale.value
              }
      ) {
          BookDetailStageHost(
            params = stageParams,
            poseProvider = stagePoseProvider,
            coverWidthDp = stageCoverWidth,
            stageHeightDp = stageHeight,
            onFirstFrameReadyChanged = onStageFirstFrameReadyChanged,
            onCoverVisualAnalysisChanged = onStageCoverVisualAnalysisChanged,
          )
        }
      }

      Column(
        modifier = Modifier.layoutId("hero_title_block"),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Text(
          text = work.title,
          style = LocalDipeTypography.current.editorialMasthead,
          color = MaterialTheme.colorScheme.onBackground,
          textAlign = TextAlign.Center,
          modifier = Modifier.padding(horizontal = horizontalPadding),
        )
        work.subtitle?.takeIf { it.isNotBlank() }?.let { sub ->
          Spacer(modifier = Modifier.height(2.dp))
          Text(
            text = sub,
            style =
              DipeTheme.typography.bookListTitle.copy(
                fontStyle = FontStyle.Italic,
                fontSize = 16.sp,
                lineHeight = 22.sp,
              ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = horizontalPadding),
          )
        }
        Spacer(modifier = Modifier.height(DipeSpacing.xs))
        Text(
          text = work.author,
          style = DipeTheme.typography.bookAuthor.copy(fontSize = 15.sp, lineHeight = 20.sp),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
          modifier =
            Modifier.padding(horizontal = horizontalPadding)
              .then(
                if (
                  heroAuthorContributorId != null &&
                    (onOpenAuthor != null || onIdentifyAuthor != null)
                ) {
                  Modifier.clickable(role = Role.Button) {
                      if (heroAuthorAutoIdentify) {
                        (onIdentifyAuthor ?: onOpenAuthor)?.invoke(heroAuthorContributorId)
                      } else {
                        onOpenAuthor?.invoke(heroAuthorContributorId)
                      }
                    }
                    .testTag("book_detail_hero_author_link")
                } else {
                  Modifier.testTag("book_detail_hero_author_text")
                }
              ),
        )
      }

      EditorialMetadataStrip(
        items =
          listOf(
            stringResource(R.string.book_detail_pages_label) to heroMetadata.pagesDisplay,
            stringResource(R.string.book_detail_year_label) to heroMetadata.yearDisplay,
            stringResource(R.string.book_detail_edition_label) to heroMetadata.editionDisplay,
          ),
        showDividers = false,
        modifier =
          Modifier.padding(horizontal = horizontalPadding)
            .widthIn(max = 540.dp)
            .layoutId("hero_metadata"),
      )
    },
  ) { measurables, constraints ->
    val looseConstraints =
      constraints.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity)
    val placeables =
      measurables.associate { measurable ->
        (measurable.layoutId as String) to measurable.measure(looseConstraints)
      }
    val topBar = placeables.getValue("hero_top_bar")
    val stage = placeables.getValue("hero_stage")
    val titleBlock = placeables.getValue("hero_title_block")
    val metadataStrip = placeables.getValue("hero_metadata")

    val topPaddingPx =
      (topInsetPadding + DipeSpacing.compact - 2.dp).coerceAtLeast(0.dp).roundToPx()
    val topBarToStagePx = DipeSpacing.sm.roundToPx()
    val fixedHeightPx =
      topPaddingPx +
        topBar.height +
        topBarToStagePx +
        stage.height +
        titleBlock.height +
        metadataStrip.height
    val spacers =
      bookDetailHeroSpacers(
        availableFlex =
          targetHeight?.let {
            (it.roundToPx() - fixedHeightPx - 68.dp.roundToPx()).toDp()
          }
      )
    val stageToTitlePx = spacers.stageToTitle.roundToPx()
    val authorToMetadataPx = spacers.authorToMetadata.roundToPx()
    val bottomPaddingPx = spacers.bottomPadding.roundToPx()
    val naturalHeightPx =
      fixedHeightPx + stageToTitlePx + authorToMetadataPx + bottomPaddingPx
    // When the target is reachable the hero is exactly that tall; when it
    // is not, the minimum spacers win and the hero grows.
    val heightPx =
      maxOf(naturalHeightPx, targetHeight?.roundToPx() ?: 0)
        .coerceIn(constraints.minHeight, constraints.maxHeight)
    val widthPx =
      if (constraints.hasBoundedWidth) {
        constraints.maxWidth
      } else {
        placeables.values.maxOf { it.width }
      }.coerceIn(constraints.minWidth, constraints.maxWidth)

    layout(widthPx, heightPx) {
      var y = topPaddingPx
      topBar.placeRelative((widthPx - topBar.width) / 2, y)
      y += topBar.height + topBarToStagePx
      stage.placeRelative((widthPx - stage.width) / 2, y)
      y += stage.height + stageToTitlePx
      titleBlock.placeRelative((widthPx - titleBlock.width) / 2, y)
      y += titleBlock.height + authorToMetadataPx
      metadataStrip.placeRelative((widthPx - metadataStrip.width) / 2, y)
    }
  }
}


/**
 * Stage E transition targeting: rapid previous/next requests accumulate
 * from the pending target instead of the still-focused edition, so
 * next-next lands two editions ahead and only the latest request selects.
 * Returns null when the accumulated target leaves the edition range.
 */
internal fun bookDetailEditionTransitionTarget(
  focusedIndex: Int,
  pendingTargetIndex: Int?,
  delta: Int,
  editionCount: Int,
): Int? {
  if (editionCount <= 0) return null
  val target = (pendingTargetIndex ?: focusedIndex) + delta
  return target.takeIf { it in 0 until editionCount }
}

internal fun isLatestEditionTransition(generation: Int, currentGeneration: Int): Boolean =
  generation == currentGeneration

internal enum class BookDetailStageGestureLock {
  UNDECIDED,
  ROTATE,
  SCROLL,
}

/**
 * Direction lock for the hero book: once cumulative movement reaches touch
 * slop, the dominant axis wins for the whole contact. Ties go to scroll so
 * a touch starting on the book never traps the page.
 */
internal fun bookDetailStageGestureLock(
  cumulativeDelta: Offset,
  touchSlopPx: Float,
): BookDetailStageGestureLock {
  val absX = kotlin.math.abs(cumulativeDelta.x)
  val absY = kotlin.math.abs(cumulativeDelta.y)
  if (maxOf(absX, absY) < touchSlopPx) return BookDetailStageGestureLock.UNDECIDED
  return if (absX > absY) {
    BookDetailStageGestureLock.ROTATE
  } else {
    BookDetailStageGestureLock.SCROLL
  }
}

/**
 * Marco 6D release gate for momentum. Only a normal release of a
 * rotation-locked contact starts inertia: scroll, a second finger, a
 * cancelled contact and reduce-motion never do, and a finger held still
 * before release must not resurrect old velocity samples as phantom
 * momentum.
 */
internal fun bookDetailStageInertiaReleaseAllowed(
  lock: BookDetailStageGestureLock,
  reduceMotion: Boolean,
  cancelled: Boolean,
  millisSinceLastSignificantMove: Long,
): Boolean =
  lock == BookDetailStageGestureLock.ROTATE &&
    !reduceMotion &&
    !cancelled &&
    millisSinceLastSignificantMove <= INERTIA_PHANTOM_GUARD_MILLIS

internal const val INERTIA_PHANTOM_GUARD_MILLIS: Long = 80L

// OptIn: PointerInputChange.historical (real between-event samples) is
// still experimental in this Compose version; the Lab already uses it.
@OptIn(ExperimentalComposeUiApi::class)
private fun Modifier.bookDetailStageRotationGesture(
  camera: BookStage3dCameraState,
  reduceMotion: Boolean,
): Modifier =
  pointerInput(camera, reduceMotion) {
    awaitEachGesture {
      val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
      // Marco 6D: a new touch is a physical brake. Velocity dies before the
      // direction lock is even decided (touching to scroll also brakes);
      // the pose is preserved exactly, so there is no jump and no velocity
      // accumulates between independent gestures.
      camera.stopInertia()
      var lock = BookDetailStageGestureLock.UNDECIDED
      var previousPosition = down.position
      // Marco 6D.1: release velocity goes through the consistency gate in
      // BookDetailStageReleaseVelocityTracker; historical samples are fed
      // with their real timestamps so the fit and the gate both see where
      // the finger actually was between delivered events.
      val releaseVelocityTracker = BookDetailStageReleaseVelocityTracker()
      fun feedVelocitySamples(change: PointerInputChange) {
        for (historical in change.historical) {
          releaseVelocityTracker.addSample(historical.uptimeMillis, historical.position)
        }
        releaseVelocityTracker.addSample(change.uptimeMillis, change.position)
      }
      feedVelocitySamples(down)
      var significantAnchor = down.position
      var lastSignificantMoveUptimeMillis = down.uptimeMillis
      val significantMoveThresholdPx = 4f * density
      camera.isInteracting = true
      try {
        while (true) {
          val event = awaitPointerEvent(PointerEventPass.Initial)
          val change = event.changes.firstOrNull { it.id == down.id } ?: break
          if (!change.pressed) {
            if (lock == BookDetailStageGestureLock.ROTATE) change.consume()
            // A normal rotation release arms the automatic return rest
            // behavior (unless reduce-motion): momentum runs first when
            // allowed, then the camera schedules the 5 s wait at its
            // natural end; a held-still or slow release simply waits
            // from the presented pose. Scroll, second finger and
            // cancellation never arm it.
            val normalRotationRelease =
              lock == BookDetailStageGestureLock.ROTATE &&
                event.type == PointerEventType.Release &&
                !reduceMotion
            if (
              bookDetailStageInertiaReleaseAllowed(
                lock = lock,
                reduceMotion = reduceMotion,
                // This Compose version has no public isCanceled on the
                // change; only a genuine Release event may start momentum,
                // anything else ending the contact is treated as cancel.
                cancelled = event.type != PointerEventType.Release,
                millisSinceLastSignificantMove =
                  change.uptimeMillis - lastSignificantMoveUptimeMillis,
              )
            ) {
              // Historical samples of the release event are real final
              // travel; the release position itself is only fed when it
              // moved, so ACTION_UP cannot bend the estimate (6D.1).
              for (historical in change.historical) {
                releaseVelocityTracker.addSample(historical.uptimeMillis, historical.position)
              }
              val velocity =
                releaseVelocityTracker.releaseVelocityPxPerSec(
                  releaseUptimeMillis = change.uptimeMillis,
                  releasePosition = change.position,
                  density = density,
                )
              val angular =
                camera.angularVelocityDegPerSec(
                  velocityPxPerSec = velocity,
                  density = density,
                )
              camera.startInertia(
                yawVelDegPerSec = angular.x,
                pitchVelDegPerSec = angular.y,
              )
            }
            if (normalRotationRelease) {
              camera.armAutoReturnAfterManualRelease()
            }
            break
          }
          feedVelocitySamples(change)
          if ((change.position - significantAnchor).getDistance() >= significantMoveThresholdPx) {
            significantAnchor = change.position
            lastSignificantMoveUptimeMillis = change.uptimeMillis
          }
          // A second finger is not zoom in this stage; abandon rotation and
          // leave the contact to the parent instead of inventing a gesture.
          // It also never starts inertia: the lock leaves ROTATE here.
          if (event.changes.count { it.pressed } > 1) {
            lock = BookDetailStageGestureLock.SCROLL
            break
          }
          when (lock) {
            BookDetailStageGestureLock.UNDECIDED -> {
              if (change.isConsumed) {
                lock = BookDetailStageGestureLock.SCROLL
                break
              }
              val cumulative = change.position - down.position
              lock = bookDetailStageGestureLock(cumulative, viewConfiguration.touchSlop)
              if (lock == BookDetailStageGestureLock.ROTATE) {
                // Apply the whole displacement since touch-down, including
                // the slop distance, so rotation stays proportional to the
                // finger with no lost travel or jump. The vertical part is
                // the camera's existing pitch mapping, clamped as in Lab.
                camera.enqueueOrbitDrag(deltaPx = cumulative, density = density)
                change.consume()
              } else if (lock == BookDetailStageGestureLock.SCROLL) {
                break
              }
            }
            BookDetailStageGestureLock.ROTATE -> {
              val delta = change.position - previousPosition
              if (delta != Offset.Zero) {
                camera.enqueueOrbitDrag(deltaPx = delta, density = density)
              }
              change.consume()
            }
            BookDetailStageGestureLock.SCROLL -> break
          }
          previousPosition = change.position
        }
      } finally {
        // Every exit (release, scroll, second finger, cancel) closes the
        // tracker with the gesture; no samples leak into the next contact.
        releaseVelocityTracker.reset()
        camera.isInteracting = false
      }
    }
  }

/**
 * Skippable Stage boundary. Every parameter is stable while the hero
 * scrolls (immutable params, remembered pose provider and callbacks), so
 * hero recompositions no longer traverse the Stage composition or
 * invalidate its Canvas. Geometry, materials and inertia are untouched.
 */
@Composable
private fun BookDetailStageHost(
  params: BookDetailStageParams,
  poseProvider: () -> com.example.core.designsystem.components.BookStage3dPose,
  coverWidthDp: Dp,
  stageHeightDp: Dp,
  onFirstFrameReadyChanged: (Boolean) -> Unit,
  onCoverVisualAnalysisChanged: (BookCoverVisualAnalysis?) -> Unit,
) {
  CinematicBook3dStage(
    title = params.title,
    author = params.author,
    coverUri = params.coverUri,
    publisherText = params.publisherText,
    publicationYear = params.publicationYear,
    totalPages = params.totalPages,
    poseProvider = poseProvider,
    coverWidthDp = coverWidthDp,
    backArtworkKey = params.backArtworkKey,
    onFirstFrameReadyChanged = onFirstFrameReadyChanged,
    onCoverVisualAnalysisChanged = onCoverVisualAnalysisChanged,
    modifier = Modifier.fillMaxWidth().height(stageHeightDp).testTag("book_detail_stage"),
  )
}
