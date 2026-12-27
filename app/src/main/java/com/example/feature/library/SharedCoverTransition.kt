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
import com.example.core.designsystem.components.BookStage3dPose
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
 *
 * Marco 3 reuses this exact controller, overlay, coordinate space and
 * formation motor for the return. The grid origin identity and scroll
 * snapshot are retained transiently while the detail is open; on back the
 * overlay is prepared invisibly over the hero (same C1 gate), navigation
 * pops under it, the library restores scroll and re-measures the exact
 * card, and one mirrored 800ms clock (Marco 3.1) drives formation 1 -> 0 plus travel back
 * to the card artwork. No second transition system, no invented bounds:
 * if the exact card cannot be re-measured, it falls back cleanly.
 */
/** Marco 2 entry duration, approved on device; do not change in Marco 3.1. */
internal const val SHARED_COVER_DURATION_MS = 4_000
/** Marco 3.1: the return is a fast 800ms reversal of the same formation. */
internal const val SHARED_COVER_RETURN_DURATION_MS = 800
internal const val SHARED_COVER_PREPARE_TIMEOUT_MS = 2_500L
internal const val SHARED_COVER_DESTINATION_TIMEOUT_MS = 1_500L
internal const val SHARED_COVER_ANIMATION_WATCHDOG_MS = SHARED_COVER_DURATION_MS + 1_000L
internal const val SHARED_COVER_RETURN_WATCHDOG_MS = SHARED_COVER_RETURN_DURATION_MS + 1_000L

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
  /** Return: overlay composed invisibly over the hero, waiting for C1. */
  RETURN_PREPARING,
  /** Return: popped to the library, formed at hero, waiting for card bounds. */
  RETURN_WAITING_GRID,
  RETURN_ANIMATING,
  /** Return handoff done: overlay gone, grid card revealed same frame. */
  RETURN_DONE,
}

internal enum class SharedCoverDirection {
  ENTRY,
  RETURN,
}

/**
 * Marco 4A/4B: explicit typed entry origin. The request carries it; back
 * consults it instead of inferring from the previous route or the book.
 * GRID and GALLERY keep the Marco 3 cinematic return to their own mode;
 * HOME pops normally.
 */
internal enum class SharedCoverOrigin {
  GRID,
  HOME,
  GALLERY,
}

/**
 * Whether artwork bounds match the approved 2:3 Crop contract closely
 * enough for the overlay (Crop) to coincide with the touched cover.
 * Portrait Home and typographic covers are exactly 2:3; a side-by-side
 * Fit photograph outside tolerance must open normally instead of being
 * silently re-cropped by the transition.
 */
internal fun sharedCoverAspectCompatible(width: Float, height: Float): Boolean {
  if (!width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f) return false
  val target = 2f / 3f
  val ratio = width / height
  return kotlin.math.abs(ratio - target) / target <= 0.03f
}

/**
 * Exact library origin retained transiently while its detail is open.
 * [origin] says which mode the scroll snapshot belongs to (Marco 4B:
 * GRID or GALLERY), so the return restores that mode's state and never
 * lands in the other one.
 */
internal data class SharedCoverGridOrigin(
  val workId: Long,
  val editionId: Long?,
  val params: BookDetailStageParams,
  val itemIndex: Int,
  val firstVisibleItemIndex: Int,
  val firstVisibleItemScrollOffset: Int,
  val origin: SharedCoverOrigin = SharedCoverOrigin.GRID,
)

/** Scroll instruction the library applies before re-measuring the card. */
internal data class SharedCoverGridRestore(
  val generation: Long,
  val workId: Long,
  val itemIndex: Int,
  val firstVisibleItemIndex: Int,
  val firstVisibleItemScrollOffset: Int,
  val origin: SharedCoverOrigin = SharedCoverOrigin.GRID,
)

/**
 * Marco 4B gate: the Gallery card is clickable as a whole, so a tap on
 * the metadata must not launch a flight from a cover that is off-screen.
 * The artwork counts as effectively visible only when at least half of
 * its area intersects the window; otherwise the opening is normal.
 * `boundsInWindow()` clips the rect to the window, so a partially
 * off-screen cover reports a squashed rect that looks fully visible;
 * the 2:3 aspect check rejects those clipped bounds, which could never
 * seed a faithful flight anyway.
 */
internal fun sharedCoverBoundsVisibleInWindow(
  bounds: Rect,
  windowWidthPx: Int,
  windowHeightPx: Int,
): Boolean {
  if (!bounds.isValidSharedCoverBounds()) return false
  if (!sharedCoverAspectCompatible(bounds.width, bounds.height)) return false
  if (windowWidthPx <= 0 || windowHeightPx <= 0) return false
  val visibleWidth =
    (minOf(bounds.right, windowWidthPx.toFloat()) - maxOf(bounds.left, 0f)).coerceAtLeast(0f)
  val visibleHeight =
    (minOf(bounds.bottom, windowHeightPx.toFloat()) - maxOf(bounds.top, 0f)).coerceAtLeast(0f)
  return visibleWidth * visibleHeight >= 0.5f * bounds.width * bounds.height
}

/** Latest real hero presentation, captured for an exact return start. */
internal data class SharedCoverHeroSnapshot(
  val workId: Long,
  val editionId: Long?,
  val params: BookDetailStageParams,
  val boundsInWindow: Rect,
  val coverWidthDp: Dp,
  val stageHeightDp: Dp,
  // True only when C1 materials are final and the E layer is fully settled
  // (alpha 1, no offset/scale). Returning earlier would jump from the
  // still-settling hero to the formed overlay.
  val settled: Boolean = false,
)

/** What a back press means while a shared-cover transition may own it. */
internal enum class SharedCoverBackAction {
  /** A return is already in flight: consume the press, never pop twice. */
  IGNORE,
  BEGIN_RETURN,
  POP,
}

internal fun sharedCoverBackAction(
  isReturnActive: Boolean,
  canReturn: Boolean,
): SharedCoverBackAction =
  when {
    isReturnActive -> SharedCoverBackAction.IGNORE
    canReturn -> SharedCoverBackAction.BEGIN_RETURN
    else -> SharedCoverBackAction.POP
  }

internal data class SharedCoverRequest(
  val generation: Long,
  val workId: Long,
  val editionId: Long?,
  val params: BookDetailStageParams,
  val originBoundsInWindow: Rect,
  val direction: SharedCoverDirection = SharedCoverDirection.ENTRY,
  val origin: SharedCoverOrigin = SharedCoverOrigin.GRID,
  val capturedPose: BookStage3dPose? = null,
  val cardBoundsMeasured: Boolean = direction == SharedCoverDirection.ENTRY,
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
  /** Retained grid origin for Marco 3; survives entry DONE/clear. */
  var returnOrigin by mutableStateOf<SharedCoverGridOrigin?>(null)
    private set
  /**
   * Typed origin of the entry that opened the current detail. Retained
   * after entry DONE/clear (like [returnOrigin]) so back can consult it;
   * dropped with the return context. Null when no shared entry owns the
   * detail (normal openings clear it via [clearReturnContext]).
   */
  var entryOrigin by mutableStateOf<SharedCoverOrigin?>(null)
    private set
  /**
   * Readiness/identity signal for composition (canReturn). Bounds in this
   * snapshot may lag scroll by design: writing state on every scroll frame
   * would recompose the detail route. The exact latest presentation lives
   * in [heroSnapshotExact] and is what beginReturn actually uses.
   */
  var heroSnapshot by mutableStateOf<SharedCoverHeroSnapshot?>(null)
    private set
  private var heroSnapshotExact: SharedCoverHeroSnapshot? = null
  /**
   * Generation whose grid scroll restore has actually been applied. Card
   * bounds reported before this are measured at the pre-restore scroll and
   * must never become the return destination.
   */
  var returnRestoreAppliedGeneration by mutableStateOf<Long?>(null)
    private set
  private var heroPoseProvider: (() -> BookStage3dPose)? = null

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
        phase == SharedCoverPhase.ANIMATING ||
        phase == SharedCoverPhase.RETURN_PREPARING ||
        phase == SharedCoverPhase.RETURN_WAITING_GRID ||
        phase == SharedCoverPhase.RETURN_ANIMATING

  val isReturnActive: Boolean
    get() =
      phase == SharedCoverPhase.RETURN_PREPARING ||
        phase == SharedCoverPhase.RETURN_WAITING_GRID ||
        phase == SharedCoverPhase.RETURN_ANIMATING

  /** Formation the overlay displays, derived from the single clock. */
  val displayedFormation: Float
    get() = sharedCoverDisplayedFormation(phase, progress.value)

  /** Travel factor the overlay displays: 0 = card artwork, 1 = hero box. */
  val displayedTravelFactor: Float
    get() = sharedCoverDisplayedTravelFactor(phase, progress.value)

  /** Restore instruction for the library while a return is in flight. */
  val returnGridRestore: SharedCoverGridRestore?
    get() {
      val origin = returnOrigin ?: return null
      val current = request ?: return null
      if (current.direction != SharedCoverDirection.RETURN || !isReturnActive) return null
      return SharedCoverGridRestore(
        generation = current.generation,
        workId = origin.workId,
        itemIndex = origin.itemIndex,
        firstVisibleItemIndex = origin.firstVisibleItemIndex,
        firstVisibleItemScrollOffset = origin.firstVisibleItemScrollOffset,
        origin = origin.origin,
      )
    }

  val returnTargetWorkId: Long?
    get() =
      if (request?.direction == SharedCoverDirection.RETURN && isReturnActive) {
        request?.workId
      } else {
        null
      }

  /** Origin artwork hides only once the overlay is the visible representation. */
  val hiddenOriginWorkId: Long?
    get() =
      if (
        phase == SharedCoverPhase.WAITING_DESTINATION ||
          phase == SharedCoverPhase.ANIMATING ||
          phase == SharedCoverPhase.RETURN_WAITING_GRID ||
          phase == SharedCoverPhase.RETURN_ANIMATING
      ) {
        request?.workId
      } else {
        null
      }

  /** Hero hides only once the return overlay is the visible representation. */
  fun heroHiddenFor(workId: Long): Boolean =
    request?.workId == workId &&
      request?.direction == SharedCoverDirection.RETURN &&
      (phase == SharedCoverPhase.RETURN_WAITING_GRID ||
        phase == SharedCoverPhase.RETURN_ANIMATING)

  fun start(
    book: CatalogBook,
    originBoundsInWindow: Rect,
    itemIndex: Int = 0,
    firstVisibleItemIndex: Int = 0,
    firstVisibleItemScrollOffset: Int = 0,
    origin: SharedCoverOrigin = SharedCoverOrigin.GRID,
  ): Boolean {
    if (isActive) return false
    if (!originBoundsInWindow.isValidSharedCoverBounds()) return false
    requestGeneration += 1L
    val params = bookDetailStageParams(book.work, book.primaryEdition)
    // Retain the exact card identity + scroll snapshot for the Marco 3
    // return. Transient only: cleared when the return lands/falls back or
    // the user leaves the detail by another path.
    entryOrigin = origin
    // Only a library entry (Grid or Gallery) retains a card to return
    // to, tagged with its mode. A Home entry must never arm the Marco 3
    // return, even for the same work.
    returnOrigin =
      if (origin == SharedCoverOrigin.GRID || origin == SharedCoverOrigin.GALLERY) {
        SharedCoverGridOrigin(
          workId = book.work.id,
          editionId = book.primaryEdition?.id,
          params = params,
          itemIndex = itemIndex.coerceAtLeast(0),
          firstVisibleItemIndex = firstVisibleItemIndex.coerceAtLeast(0),
          firstVisibleItemScrollOffset = firstVisibleItemScrollOffset.coerceAtLeast(0),
          origin = origin,
        )
      } else {
        null
      }
    heroSnapshot = null
    heroSnapshotExact = null
    returnRestoreAppliedGeneration = null
    request =
      SharedCoverRequest(
        generation = requestGeneration,
        workId = book.work.id,
        editionId = book.primaryEdition?.id,
        params = params,
        originBoundsInWindow = originBoundsInWindow,
        origin = origin,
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

  fun onHeroPoseProvider(provider: (() -> BookStage3dPose)?) {
    heroPoseProvider = provider
    if (provider == null && !isReturnActive) {
      // Hero left composition (scrolled away in the detail LazyColumn or
      // detail closing): its last bounds/pose are no longer presented, so
      // a return must not fly in from a ghost position.
      heroSnapshot = null
      heroSnapshotExact = null
    }
  }

  fun onDestinationBounds(
    workId: Long,
    editionId: Long?,
    boundsInWindow: Rect,
    coverWidthDp: Dp,
    stageHeightDp: Dp,
    params: BookDetailStageParams? = null,
    heroSettled: Boolean = false,
  ) {
    if (!boundsInWindow.isValidSharedCoverBounds()) return
    // Always retain the latest real hero presentation for this work: the
    // return must start from the book exactly as presented (edition,
    // materials, bounds), even after the entry request has cleared.
    if (returnOrigin?.workId == workId && params != null) {
      val snapshot =
        SharedCoverHeroSnapshot(
          workId = workId,
          editionId = editionId,
          params = params,
          boundsInWindow = boundsInWindow,
          coverWidthDp = coverWidthDp,
          stageHeightDp = stageHeightDp,
          settled = heroSettled,
        )
      heroSnapshotExact = snapshot
      // Only publish to composition when identity/readiness/visibility
      // actually changes; pure scroll movement stays in the exact holder.
      val previous = heroSnapshot
      if (
        previous == null ||
          previous.workId != snapshot.workId ||
          previous.editionId != snapshot.editionId ||
          previous.params != snapshot.params ||
          previous.coverWidthDp != snapshot.coverWidthDp ||
          previous.stageHeightDp != snapshot.stageHeightDp ||
          previous.settled != snapshot.settled ||
          (previous.boundsInWindow.bottom <= 0f) != (snapshot.boundsInWindow.bottom <= 0f)
      ) {
        heroSnapshot = snapshot
      }
    }
    val current = request ?: return
    if (current.workId != workId) return
    if (current.direction != SharedCoverDirection.ENTRY) return
    if (!isActive) return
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
    if (request?.direction != SharedCoverDirection.ENTRY) return
    if (phase != SharedCoverPhase.WAITING_DESTINATION) return
    if (destinationBoundsInWindow == null) return
    val generation = request?.generation ?: return
    try {
      // Zero the inherited clock while WAITING still masks it; entering
      // ANIMATING first could draw one frame at the opposite extreme.
      progress.snapTo(0f)
      if (request?.generation != generation ||
        phase != SharedCoverPhase.WAITING_DESTINATION) return
      phase = SharedCoverPhase.ANIMATING
      progress.animateTo(
        targetValue = 1f,
        animationSpec = tween(durationMillis = SHARED_COVER_DURATION_MS, easing = LinearEasing),
      )
    } catch (cancelled: CancellationException) {
      // A cancelled clock must never strand the overlay. Only the current
      // generation may fall back: a stale job from an earlier request must
      // not tear down a newer transition that replaced it.
      if (request?.generation == generation &&
        (phase == SharedCoverPhase.WAITING_DESTINATION ||
          phase == SharedCoverPhase.ANIMATING)) {
        phase = SharedCoverPhase.FALLBACK
      }
      throw cancelled
    }
    if (request?.generation == generation && phase == SharedCoverPhase.ANIMATING) {
      phase = SharedCoverPhase.DONE
    }
  }

  /**
   * Whether a cinematic return can start for exactly this detail.
   * [currentCardEditionId] is the edition the grid card represents now
   * (primary/active in the detail aggregate); when known and different
   * from the captured origin, refuse before preparing instead of landing
   * by fallback after the pop.
   */
  fun canReturn(workId: Long, currentCardEditionId: Long? = null): Boolean {
    if (isActive) return false
    // Marco 4A/4B: only a library entry (Grid or Gallery) returns
    // cinematographically, each to its own mode; a Home entry pops
    // normally, by explicit typed origin, never by heuristic.
    if (entryOrigin != SharedCoverOrigin.GRID && entryOrigin != SharedCoverOrigin.GALLERY) {
      return false
    }
    val origin = returnOrigin ?: return false
    if (origin.workId != workId) return false
    // Subscribe composition to readiness/identity changes; exact bounds
    // come from the non-state holder.
    heroSnapshot ?: return false
    val hero = heroSnapshotExact ?: return false
    if (heroPoseProvider == null) return false
    if (
      currentCardEditionId != null &&
        origin.editionId != null &&
        currentCardEditionId != origin.editionId
    ) {
      return false
    }
    if (hero.workId != workId) return false
    if (!hero.boundsInWindow.isValidSharedCoverBounds()) return false
    // The overlay starts exactly as the hero is presented; if the E layer
    // is still settling (or C1 has not reported final materials), taking
    // over would jump. Back falls back to the normal pop instead.
    if (!hero.settled) return false
    // Hero must be at least partially on screen; a scrolled-away hero
    // falls back to the normal pop instead of flying in from nowhere.
    if (hero.boundsInWindow.bottom <= 0f) return false
    // The card represents the primary edition captured at entry. If the
    // user switched edition in the detail, landing would swap identity.
    if (origin.editionId != null && hero.editionId != null && origin.editionId != hero.editionId) {
      return false
    }
    return true
  }

  /**
   * Begin the return: overlay prepares invisibly over the hero until the
   * same C1 gate reports final materials, then the caller pops navigation
   * and calls [markReturnNavigated]. Returns false for a normal pop.
   */
  fun beginReturn(workId: Long, currentCardEditionId: Long? = null): Boolean {
    if (!canReturn(workId, currentCardEditionId)) return false
    val origin = returnOrigin ?: return false
    val hero = heroSnapshotExact ?: return false
    requestGeneration += 1L
    request =
      SharedCoverRequest(
        generation = requestGeneration,
        workId = workId,
        editionId = hero.editionId ?: origin.editionId,
        params = hero.params,
        // Placeholder until the exact card is re-measured after scroll
        // restore; never displayed (travel stays at the hero while waiting).
        originBoundsInWindow = hero.boundsInWindow,
        direction = SharedCoverDirection.RETURN,
        // The return request carries the retained mode (GRID/GALLERY),
        // never a fixed one, so restore targets the origin mode.
        origin = origin.origin,
        capturedPose = heroPoseProvider?.invoke(),
        cardBoundsMeasured = false,
      )
    destinationBoundsInWindow = hero.boundsInWindow
    destinationCoverWidthDp = hero.coverWidthDp
    destinationStageHeightDp = hero.stageHeightDp
    returnRestoreAppliedGeneration = null
    phase = SharedCoverPhase.RETURN_PREPARING
    return true
  }

  /** C1 ready in the return overlay: caller pops, then calls this. */
  fun markReturnNavigated() {
    if (phase == SharedCoverPhase.RETURN_PREPARING) {
      phase = SharedCoverPhase.RETURN_WAITING_GRID
    }
  }

  /**
   * The library applied the captured scroll (plus any corrective scroll).
   * Only bounds measured from here on may become the destination.
   */
  fun onReturnGridRestored(generation: Long) {
    val current = request ?: return
    if (current.direction != SharedCoverDirection.RETURN) return
    if (current.generation != generation) return
    if (phase != SharedCoverPhase.RETURN_WAITING_GRID &&
      phase != SharedCoverPhase.RETURN_ANIMATING) return
    returnRestoreAppliedGeneration = generation
  }

  /**
   * The exact card cannot be recovered (not in Grid mode, filtered out or
   * removed): fall back now instead of holding the formed overlay until
   * the destination timeout. Never animate to an invented position.
   */
  fun onReturnRestoreUnavailable(generation: Long) {
    val current = request ?: return
    if (current.direction != SharedCoverDirection.RETURN) return
    if (current.generation != generation) return
    if (phase == SharedCoverPhase.RETURN_WAITING_GRID) fallback()
  }

  /**
   * Real bounds of the exact origin card, re-measured after the library
   * restored scroll. Old entry coordinates are never reused as a target.
   */
  fun onReturnCardBounds(workId: Long, editionId: Long?, boundsInWindow: Rect) {
    val current = request ?: return
    if (current.direction != SharedCoverDirection.RETURN) return
    if (current.workId != workId) return
    if (phase != SharedCoverPhase.RETURN_WAITING_GRID &&
      phase != SharedCoverPhase.RETURN_ANIMATING) return
    // Bounds measured before the scroll restore belong to the wrong
    // layout; accepting them would start the flight to a stale position
    // and then jump when the restore lands.
    if (returnRestoreAppliedGeneration != current.generation) return
    if (!boundsInWindow.isValidSharedCoverBounds()) return
    // Primary edition changed while in the detail: the card no longer
    // represents this book presentation, so land by clean fallback.
    if (current.editionId != null && editionId != null && current.editionId != editionId) {
      fallback()
      return
    }
    if (current.originBoundsInWindow != boundsInWindow || !current.cardBoundsMeasured) {
      request = current.copy(originBoundsInWindow = boundsInWindow, cardBoundsMeasured = true)
    }
  }

  suspend fun animateReturn() {
    if (request?.direction != SharedCoverDirection.RETURN) return
    if (phase != SharedCoverPhase.RETURN_WAITING_GRID) return
    if (request?.cardBoundsMeasured != true) return
    val generation = request?.generation ?: return
    try {
      progress.snapTo(0f)
      if (request?.generation != generation ||
        phase != SharedCoverPhase.RETURN_WAITING_GRID) return
      phase = SharedCoverPhase.RETURN_ANIMATING
      progress.animateTo(
        targetValue = 1f,
        animationSpec = tween(durationMillis = SHARED_COVER_RETURN_DURATION_MS, easing = LinearEasing),
      )
    } catch (cancelled: CancellationException) {
      if (request?.generation == generation &&
        (phase == SharedCoverPhase.RETURN_WAITING_GRID ||
          phase == SharedCoverPhase.RETURN_ANIMATING)) {
        phase = SharedCoverPhase.FALLBACK
      }
      throw cancelled
    }
    if (request?.generation == generation && phase == SharedCoverPhase.RETURN_ANIMATING) {
      phase = SharedCoverPhase.RETURN_DONE
    }
  }

  /** Drop the retained origin when leaving by a non-return path. */
  fun clearReturnContext() {
    if (isReturnActive) return
    entryOrigin = null
    returnOrigin = null
    heroSnapshot = null
    heroSnapshotExact = null
    returnRestoreAppliedGeneration = null
    heroPoseProvider = null
  }

  fun clearReturnContextIfOther(workId: Long) {
    if (returnOrigin?.workId != workId) clearReturnContext()
  }

  fun fallback() {
    if (isActive) phase = SharedCoverPhase.FALLBACK
  }

  fun cancel() {
    if (isActive) phase = SharedCoverPhase.FALLBACK
  }

  fun clear() {
    // Entry completion retains the grid origin + hero snapshot so the
    // Marco 3 return can start later; a finished/fallen return drops it.
    val wasReturn = request?.direction == SharedCoverDirection.RETURN
    phase = SharedCoverPhase.IDLE
    request = null
    destinationBoundsInWindow = null
    destinationCoverWidthDp = null
    destinationStageHeightDp = null
    if (wasReturn) {
      entryOrigin = null
      returnOrigin = null
      heroSnapshot = null
      heroSnapshotExact = null
      returnRestoreAppliedGeneration = null
      heroPoseProvider = null
    }
  }

  /** Hero entrance suppression for exactly the work this transition serves. */
  fun suppressesEntranceFor(workId: Long): Boolean =
    request?.direction == SharedCoverDirection.ENTRY &&
      request?.workId == workId &&
      (phase == SharedCoverPhase.PREPARING ||
        phase == SharedCoverPhase.WAITING_DESTINATION ||
        phase == SharedCoverPhase.ANIMATING ||
        phase == SharedCoverPhase.DONE)

  fun revealedFor(workId: Long): Boolean =
    request?.direction == SharedCoverDirection.ENTRY &&
      request?.workId == workId &&
      phase == SharedCoverPhase.DONE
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
  onPrepareTimeout: (Long?) -> Unit = {},
  onReturnPrepareTimeout: (Long?) -> Unit = {},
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
      SharedCoverPhase.RETURN_PREPARING -> {
        delay(SHARED_COVER_PREPARE_TIMEOUT_MS)
        if (controller.phase == SharedCoverPhase.RETURN_PREPARING) {
          val workId = controller.request?.workId
          controller.fallback()
          // The user already asked to leave: pop normally, no stranded
          // detail and no overlay.
          onReturnPrepareTimeout(workId)
        }
      }
      SharedCoverPhase.RETURN_WAITING_GRID -> {
        // Exact card never re-measured (removed, filtered out, layout
        // gone): clean fallback to the restored library, never an
        // invented destination.
        delay(SHARED_COVER_DESTINATION_TIMEOUT_MS)
        if (controller.phase == SharedCoverPhase.RETURN_WAITING_GRID) {
          controller.fallback()
        }
      }
      SharedCoverPhase.RETURN_ANIMATING -> {
        delay(SHARED_COVER_RETURN_WATCHDOG_MS)
        if (controller.phase == SharedCoverPhase.RETURN_ANIMATING) {
          controller.fallback()
        }
      }
      SharedCoverPhase.DONE, SharedCoverPhase.RETURN_DONE, SharedCoverPhase.FALLBACK -> {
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
        (controller.phase == SharedCoverPhase.WAITING_DESTINATION &&
          controller.destinationBoundsInWindow != null) ||
          (controller.phase == SharedCoverPhase.RETURN_WAITING_GRID &&
            controller.request?.cardBoundsMeasured == true)
      }
      .first { it }
    if (controller.request?.direction == SharedCoverDirection.RETURN) {
      controller.animateReturn()
    } else {
      controller.animateToHero()
    }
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
    SharedCoverPhase.RETURN_ANIMATING -> clock.coerceIn(0f, 1f)
    SharedCoverPhase.RETURN_DONE -> 1f
    SharedCoverPhase.IDLE,
    SharedCoverPhase.PREPARING,
    SharedCoverPhase.WAITING_DESTINATION,
    SharedCoverPhase.RETURN_PREPARING,
    SharedCoverPhase.RETURN_WAITING_GRID,
    SharedCoverPhase.FALLBACK -> 0f
  }

internal fun sharedCoverFormationProgress(clock: Float): Float =
  SharedCoverFormationEasing.transform(clock.coerceIn(0f, 1f))

internal fun sharedCoverTravelFactor(clock: Float): Float =
  SharedCoverTravelEasing.transform(clock.coerceIn(0f, 1f))

/**
 * Return curves: the same asymmetric easings mirrored, so un-forming is
 * perceptible from the start (formation drops decidedly) and the final
 * flattening/landing into the grid accommodates elegantly instead of
 * snapping flat at the end. One clock; formationProgress is derived.
 */
internal fun sharedCoverReturnFormationProgress(clock: Float): Float =
  1f - SharedCoverFormationEasing.transform(clock.coerceIn(0f, 1f))

internal fun sharedCoverReturnTravelFactor(clock: Float): Float =
  1f - SharedCoverTravelEasing.transform(clock.coerceIn(0f, 1f))

internal fun sharedCoverDisplayedFormation(phase: SharedCoverPhase, clock: Float): Float =
  when (phase) {
    SharedCoverPhase.ANIMATING, SharedCoverPhase.DONE ->
      sharedCoverFormationProgress(clock)
    SharedCoverPhase.RETURN_PREPARING, SharedCoverPhase.RETURN_WAITING_GRID -> 1f
    SharedCoverPhase.RETURN_ANIMATING -> sharedCoverReturnFormationProgress(clock)
    SharedCoverPhase.RETURN_DONE -> 0f
    SharedCoverPhase.IDLE,
    SharedCoverPhase.PREPARING,
    SharedCoverPhase.WAITING_DESTINATION,
    SharedCoverPhase.FALLBACK -> 0f
  }

internal fun sharedCoverDisplayedTravelFactor(phase: SharedCoverPhase, clock: Float): Float =
  when (phase) {
    SharedCoverPhase.ANIMATING, SharedCoverPhase.DONE -> sharedCoverTravelFactor(clock)
    SharedCoverPhase.RETURN_PREPARING, SharedCoverPhase.RETURN_WAITING_GRID -> 1f
    SharedCoverPhase.RETURN_ANIMATING -> sharedCoverReturnTravelFactor(clock)
    SharedCoverPhase.RETURN_DONE -> 0f
    SharedCoverPhase.IDLE,
    SharedCoverPhase.PREPARING,
    SharedCoverPhase.WAITING_DESTINATION,
    SharedCoverPhase.FALLBACK -> 0f
  }

/**
 * After restoring the captured scroll, decide whether the exact card still
 * needs a corrective scroll (ordering changed while in the detail).
 * Returns the item index to scroll to, or null when already visible.
 */
internal fun sharedCoverReturnCorrectiveScrollIndex(
  targetItemIndex: Int,
  visibleItemIndices: List<Int>,
  itemCount: Int,
): Int? {
  if (targetItemIndex !in 0 until itemCount) return null
  return if (targetItemIndex in visibleItemIndices) null else targetItemIndex
}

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
      remember(controller) { { controller.displayedFormation } }
    val capturedPose = request.capturedPose
    val poseProvider =
      remember(request.generation, capturedPose) {
        capturedPose?.let { pose -> { pose } }
      }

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
                travelFactor = controller.displayedTravelFactor,
              )
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = transform.scale
            scaleY = transform.scale
            translationX = transform.translation.x
            translationY = transform.translation.y
            // Invisible while preparing: the origin artwork (entry) or the
            // hero itself (return) stays the single visible representation
            // until C1 materials are final.
            alpha =
              if (
                controller.phase == SharedCoverPhase.PREPARING ||
                  controller.phase == SharedCoverPhase.RETURN_PREPARING
              ) {
                0f
              } else {
                1f
              }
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
        poseProvider = poseProvider,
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
