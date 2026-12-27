package com.example.feature.library

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.core.designsystem.WindowWidthClass
import com.example.core.designsystem.components.CinematicBook3dStage
import com.example.core.model.CatalogBook
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * Marco 2: Biblioteca Grid -> Book Detail shared-element formation.
 *
 * One transient controller owns the whole experience. The grid captures the
 * artwork bounds, the overlay (drawn above navigation in the shell) prepares
 * the real [CinematicBook3dStage] invisibly over the still-visible origin
 * until the C1 gate reports final materials, then navigation happens under
 * the overlay, the hero reports its real stage bounds, and a single progress
 * clock drives travel (position/scale) and formationProgress together. At
 * progress 1 the overlay stage box coincides exactly with the hero stage box,
 * so handoff is a same-frame swap with no visual jump.
 *
 * Duration: the brief asks for a nominal 4-6s contextual animation. The Lab
 * sweet spot was 2.5s for formation alone; with travel added we take the
 * floor of the brief, 4s, with an asymmetric front-loaded curve so formation
 * is perceptible from the start and the long tail is accommodation at the
 * hero. Pedro judges on device; calibrating down is a one-constant change.
 */
internal const val SHARED_COVER_DURATION_MS = 4_000
internal const val SHARED_COVER_PREPARE_TIMEOUT_MS = 2_500L
internal const val SHARED_COVER_DESTINATION_TIMEOUT_MS = 1_500L
internal const val SHARED_COVER_ANIMATION_WATCHDOG_MS = SHARED_COVER_DURATION_MS + 1_000L

internal enum class SharedCoverPhase {
  IDLE,
  /** Overlay stage composed invisibly over the origin, waiting for C1. */
  PREPARING,
  /** Navigated; overlay visible flat at origin, waiting for hero bounds. */
  WAITING_DESTINATION,
  ANIMATING,
  /** Handoff done: overlay gone, hero revealed without the E entrance. */
  DONE,
  /** Clean fallback: overlay gone, hero uses the normal E entrance. */
  FALLBACK,
}

internal data class SharedCoverRequest(
  val generation: Long,
  val workId: Long,
  val editionId: Long?,
  val params: BookDetailStageParams,
  val originBoundsInWindow: Rect,
)

internal class SharedCoverTransitionController {
  var phase by mutableStateOf(SharedCoverPhase.IDLE)
    private set
  var request by mutableStateOf<SharedCoverRequest?>(null)
    private set
  var destinationBoundsInWindow by mutableStateOf<Rect?>(null)
    private set
  var destinationCoverWidthDp by mutableStateOf<Dp?>(null)
    private set
  var destinationStageHeightDp by mutableStateOf<Dp?>(null)
    private set
  var requestGeneration by mutableStateOf(0L)
    private set

  /** Single progress clock, 0..1 linear in time; curves map it below. */
  val progress = Animatable(0f)

  /**
   * Progress the overlay may display. The raw clock keeps its final value
   * after DONE/clear, so reading it while a later request is PREPARING or
   * WAITING_DESTINATION would show the previous transition's formed book at
   * the destination before this animation starts. Only ANIMATING (and the
   * terminal DONE state) may expose the clock; every earlier phase is the
   * flat cover at the origin, deterministically.
   */
  val displayedProgress: Float
    get() = sharedCoverDisplayedProgress(phase, progress.value)

  val isActive: Boolean
    get() =
      phase == SharedCoverPhase.PREPARING ||
        phase == SharedCoverPhase.WAITING_DESTINATION ||
        phase == SharedCoverPhase.ANIMATING

  /** Origin artwork hides only once the overlay is the visible representation. */
  val hiddenOriginWorkId: Long?
    get() =
      if (phase == SharedCoverPhase.WAITING_DESTINATION || phase == SharedCoverPhase.ANIMATING) {
        request?.workId
      } else {
        null
      }

  fun start(book: CatalogBook, originBoundsInWindow: Rect): Boolean {
    if (isActive) return false
    if (!originBoundsInWindow.isValidSharedCoverBounds()) return false
    requestGeneration += 1L
    request =
      SharedCoverRequest(
        generation = requestGeneration,
        workId = book.work.id,
        editionId = book.primaryEdition?.id,
        params = bookDetailStageParams(book.work, book.primaryEdition),
        originBoundsInWindow = originBoundsInWindow,
      )
    destinationBoundsInWindow = null
    destinationCoverWidthDp = null
    destinationStageHeightDp = null
    phase = SharedCoverPhase.PREPARING
    return true
  }

  /** C1 ready in the overlay: caller navigates, then calls [markNavigated]. */
  fun markNavigated() {
    if (phase == SharedCoverPhase.PREPARING) {
      phase = SharedCoverPhase.WAITING_DESTINATION
    }
  }

  fun onDestinationBounds(
    workId: Long,
    editionId: Long?,
    boundsInWindow: Rect,
    coverWidthDp: Dp,
    stageHeightDp: Dp,
  ) {
    val current = request ?: return
    if (current.workId != workId) return
    if (!isActive) return
    if (!boundsInWindow.isValidSharedCoverBounds()) return
    // The hero must present the same edition the grid cover represented;
    // otherwise landing would swap identity, so fall back to the E entrance.
    if (current.editionId != null && editionId != null && current.editionId != editionId) {
      fallback()
      return
    }
    destinationBoundsInWindow = boundsInWindow
    destinationCoverWidthDp = coverWidthDp
    destinationStageHeightDp = stageHeightDp
  }

  suspend fun animateToHero() {
    if (phase != SharedCoverPhase.WAITING_DESTINATION) return
    if (destinationBoundsInWindow == null) return
    val generation = request?.generation ?: return
    phase = SharedCoverPhase.ANIMATING
    try {
      progress.snapTo(0f)
      progress.animateTo(
        targetValue = 1f,
        animationSpec = tween(durationMillis = SHARED_COVER_DURATION_MS, easing = LinearEasing),
      )
    } catch (cancelled: CancellationException) {
      // A cancelled clock must never strand the overlay. Only the current
      // generation may fall back: a stale job from an earlier request must
      // not tear down a newer transition that replaced it.
      if (request?.generation == generation && phase == SharedCoverPhase.ANIMATING) {
        phase = SharedCoverPhase.FALLBACK
      }
      throw cancelled
    }
    if (request?.generation == generation && phase == SharedCoverPhase.ANIMATING) {
      phase = SharedCoverPhase.DONE
    }
  }

  fun fallback() {
    if (isActive) phase = SharedCoverPhase.FALLBACK
  }

  fun cancel() {
    if (isActive) phase = SharedCoverPhase.FALLBACK
  }

  fun clear() {
    phase = SharedCoverPhase.IDLE
    request = null
    destinationBoundsInWindow = null
    destinationCoverWidthDp = null
    destinationStageHeightDp = null
  }

  /** Hero entrance suppression for exactly the work this transition serves. */
  fun suppressesEntranceFor(workId: Long): Boolean =
    request?.workId == workId &&
      (phase == SharedCoverPhase.PREPARING ||
        phase == SharedCoverPhase.WAITING_DESTINATION ||
        phase == SharedCoverPhase.ANIMATING ||
        phase == SharedCoverPhase.DONE)

  fun revealedFor(workId: Long): Boolean =
    request?.workId == workId && phase == SharedCoverPhase.DONE
}

/**
 * Shell orchestration for one shared-cover request.
 *
 * The animation trigger is keyed by request identity and destination
 * presence, deliberately not by phase or the destination Rect: animateToHero
 * itself moves WAITING_DESTINATION -> ANIMATING, and keying the effect by
 * phase would cancel the very coroutine running the clock (the Marco 2
 * stuck-flat-cover bug). Bounds refinements likewise must not restart it.
 */
@Composable
internal fun SharedCoverTransitionEffects(
  controller: SharedCoverTransitionController,
  onPrepareTimeout: (Long?) -> Unit,
) {
  LaunchedEffect(controller.phase) {
    when (controller.phase) {
      SharedCoverPhase.PREPARING -> {
        delay(SHARED_COVER_PREPARE_TIMEOUT_MS)
        if (controller.phase == SharedCoverPhase.PREPARING) {
          val workId = controller.request?.workId
          controller.fallback()
          onPrepareTimeout(workId)
        }
      }
      SharedCoverPhase.WAITING_DESTINATION -> {
        delay(SHARED_COVER_DESTINATION_TIMEOUT_MS)
        if (controller.phase == SharedCoverPhase.WAITING_DESTINATION) {
          controller.fallback()
        }
      }
      SharedCoverPhase.ANIMATING -> {
        // Watchdog: if the clock somehow never lands, release the overlay
        // and let the normal E entrance take over instead of stranding it.
        delay(SHARED_COVER_ANIMATION_WATCHDOG_MS)
        if (controller.phase == SharedCoverPhase.ANIMATING) {
          controller.fallback()
        }
      }
      SharedCoverPhase.DONE, SharedCoverPhase.FALLBACK -> {
        delay(600)
        controller.clear()
      }
      SharedCoverPhase.IDLE -> Unit
    }
  }
  LaunchedEffect(controller.requestGeneration) {
    // Wait for navigation + destination inside one generation-keyed job.
    // Phase and bounds are observed, never keys, so entering ANIMATING (or
    // a bounds refinement) cannot cancel the clock it just started.
    snapshotFlow {
        controller.phase == SharedCoverPhase.WAITING_DESTINATION &&
          controller.destinationBoundsInWindow != null
      }
      .first { it }
    controller.animateToHero()
  }
}

internal fun Rect.isValidSharedCoverBounds(): Boolean =
  width > 8f && height > 8f && left.isFinite() && top.isFinite() && width.isFinite() &&
    height.isFinite()

/** Front-loaded asymmetric curve: decided start, long accommodation. */
internal val SharedCoverFormationEasing = CubicBezierEasing(0.22f, 0.61f, 0.21f, 1f)
internal val SharedCoverTravelEasing = CubicBezierEasing(0.33f, 0.72f, 0.24f, 1f)

internal fun sharedCoverDisplayedProgress(phase: SharedCoverPhase, clock: Float): Float =
  when (phase) {
    SharedCoverPhase.ANIMATING, SharedCoverPhase.DONE -> clock.coerceIn(0f, 1f)
    SharedCoverPhase.IDLE,
    SharedCoverPhase.PREPARING,
    SharedCoverPhase.WAITING_DESTINATION,
    SharedCoverPhase.FALLBACK -> 0f
  }

internal fun sharedCoverFormationProgress(clock: Float): Float =
  SharedCoverFormationEasing.transform(clock.coerceIn(0f, 1f))

internal fun sharedCoverTravelFactor(clock: Float): Float =
  SharedCoverTravelEasing.transform(clock.coerceIn(0f, 1f))

internal data class SharedCoverTransform(val scale: Float, val translation: Offset)

/**
 * Transform for the overlay stage box. The box is laid out at the destination
 * stage rect (estimated before the hero reports) with transform origin at its
 * top-left. At travel 0 the flat cover inside the stage (centered at
 * stageW/2, stageH*0.47, width [coverWidthPx]) coincides exactly with the
 * origin artwork rect; at travel 1 scale/translation are identity, so the
 * overlay coincides with the hero stage box pixel for pixel.
 */
internal fun sharedCoverTransform(
  originBounds: Rect,
  destinationBounds: Rect,
  coverWidthPx: Float,
  travelFactor: Float,
): SharedCoverTransform {
  val travel = travelFactor.coerceIn(0f, 1f)
  val startScale = (originBounds.width / coverWidthPx.coerceAtLeast(1f)).coerceAtLeast(0.01f)
  val scale = startScale + (1f - startScale) * travel
  val localCoverCenter =
    Offset(destinationBounds.width * 0.5f, destinationBounds.height * 0.47f)
  val startTranslation =
    originBounds.center - destinationBounds.topLeft - localCoverCenter * startScale
  val translation = startTranslation * (1f - travel)
  return SharedCoverTransform(scale = scale, translation = translation)
}

/** Window bounds -> overlay-local bounds. */
internal fun Rect.toOverlayLocal(overlayRootBoundsInWindow: Rect): Rect =
  translate(-overlayRootBoundsInWindow.left, -overlayRootBoundsInWindow.top)

@Composable
internal fun SharedCoverTransitionOverlay(
  controller: SharedCoverTransitionController,
  widthClass: WindowWidthClass,
  onOverlayReady: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val request = controller.request ?: return
  if (!controller.isActive) return
  val density = LocalDensity.current
  var rootBounds by remember { mutableStateOf<Rect?>(null) }

  val coverWidthDp =
    controller.destinationCoverWidthDp
      ?: if (widthClass == WindowWidthClass.COMPACT) 200.dp else 220.dp
  val stageHeightDp =
    controller.destinationStageHeightDp
      ?: if (widthClass == WindowWidthClass.COMPACT) 360.dp else 400.dp
  val coverWidthPx = with(density) { coverWidthDp.toPx() }
  val stageHeightPx = with(density) { stageHeightDp.toPx() }

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .onGloballyPositioned { rootBounds = it.boundsInWindow() }
        // Consume touches so repeat taps / scroll cannot fight the transition.
        .pointerInput(controller) {
          awaitPointerEventScope {
            while (true) {
              val event = awaitPointerEvent()
              event.changes.forEach { it.consume() }
            }
          }
        }
        .testTag("shared_cover_overlay"),
  ) {
    val root = rootBounds ?: return@Box
    val originLocal = request.originBoundsInWindow.toOverlayLocal(root)
    val destinationLocal =
      controller.destinationBoundsInWindow?.toOverlayLocal(root)
        ?: estimatedDestinationBounds(root.size.width, stageHeightPx)
    val stageWidthDp = with(density) { destinationLocal.width.toDp() }
    val formationProvider =
      remember(controller) { { sharedCoverFormationProgress(controller.displayedProgress) } }

    Box(
      modifier =
        Modifier
          .offset {
            IntOffset(
              destinationLocal.left.roundToInt(),
              destinationLocal.top.roundToInt(),
            )
          }
          .size(width = stageWidthDp, height = stageHeightDp)
          .graphicsLayer {
            val transform =
              sharedCoverTransform(
                originBounds = originLocal,
                destinationBounds = destinationLocal,
                coverWidthPx = coverWidthPx,
                travelFactor = sharedCoverTravelFactor(controller.displayedProgress),
              )
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = transform.scale
            scaleY = transform.scale
            translationX = transform.translation.x
            translationY = transform.translation.y
            // Invisible while preparing: the origin artwork stays the single
            // visible representation until C1 materials are final.
            alpha = if (controller.phase == SharedCoverPhase.PREPARING) 0f else 1f
          }
          .testTag("shared_cover_stage"),
    ) {
      CinematicBook3dStage(
        title = request.params.title,
        author = request.params.author,
        coverUri = request.params.coverUri,
        publisherText = request.params.publisherText,
        publicationYear = request.params.publicationYear,
        totalPages = request.params.totalPages,
        coverWidthDp = coverWidthDp,
        backArtworkKey = request.params.backArtworkKey,
        onFirstFrameReadyChanged = { ready ->
          if (ready) onOverlayReady()
        },
        formationProgressProvider = formationProvider,
        modifier = Modifier.fillMaxSize(),
      )
    }
  }
}

private fun estimatedDestinationBounds(rootWidthPx: Float, stageHeightPx: Float): Rect {
  // Hero column is capped at 820dp; before the hero reports, estimate its
  // stage box so the flat cover can sit exactly on the origin. The transform
  // compensates, so the estimate never moves the visible cover.
  val width = rootWidthPx
  return Rect(left = 0f, top = 0f, right = width, bottom = stageHeightPx)
}
