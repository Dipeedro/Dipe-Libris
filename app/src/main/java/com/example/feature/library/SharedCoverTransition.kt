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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.core.designsystem.WindowWidthClass
import com.example.core.designsystem.components.BookStage3dPose
import com.example.core.designsystem.components.CinematicBook3dStage
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.core.model.CatalogBook
import com.example.core.model.ReadingStatus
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
 * Marco 6A choreography: the entry clock is 2.5s (the Lab sweet spot)
 * with a near-linear formation curve, so the Marco 1 per-property
 * smoothsteps do the drawing instead of being rushed by a front-loaded
 * bezier, and travel lags formation by 6% of the timeline so the cover
 * gains body on the card (desprendimento) before it departs. Groove,
 * shadow and travel settle together at the landing; there is no dead
 * accommodation tail.
 *
 * Marco 3 reuses this exact controller, overlay, coordinate space and
 * formation motor for the return. The grid origin identity and scroll
 * snapshot are retained transiently while the detail is open; on back the
 * overlay is prepared invisibly over the hero (same C1 gate), navigation
 * pops under it, the library restores scroll and re-measures the exact
 * card, and one return clock drives formation 1 -> 0 plus travel back
 * to the card artwork. No second transition system, no invented bounds:
 * if the exact card cannot be re-measured, it falls back cleanly.
 *
 * Marco 6A: the return is 1s with its own reversal curves (not a temporal
 * mirror of the entry): the book leaves the hero still formed, un-forms
 * through the whole trip and flattens only at the landing.
 */
/** Marco 6A entry duration: 2.5s, the Lab formation sweet spot. */
internal const val SHARED_COVER_DURATION_MS = 2_500
/** Marco 6A: the return is a 1s physical reversal of the formation. */
internal const val SHARED_COVER_RETURN_DURATION_MS = 1_000
internal const val SHARED_COVER_PREPARE_TIMEOUT_MS = 2_500L
internal const val SHARED_COVER_DESTINATION_TIMEOUT_MS = 1_500L
internal const val SHARED_COVER_ANIMATION_WATCHDOG_MS = SHARED_COVER_DURATION_MS + 1_000L
internal const val SHARED_COVER_RETURN_WATCHDOG_MS = SHARED_COVER_RETURN_DURATION_MS + 1_000L
/** Marco 6A: entry-cancel reversal is proportional to the visual state
 * already formed/travelled, between these bounds (see
 * [sharedCoverEntryCancelDurationMs]). */
internal const val SHARED_COVER_ENTRY_CANCEL_MIN_DURATION_MS = 250
internal const val SHARED_COVER_ENTRY_CANCEL_MAX_DURATION_MS = 1_000
internal const val SHARED_COVER_ENTRY_CANCEL_WATCHDOG_MS =
  SHARED_COVER_ENTRY_CANCEL_MAX_DURATION_MS + 1_000L
/** Marco 5 Grid gate: cinema only when >=70% of the real cover is visible. */
internal const val SHARED_COVER_GRID_MIN_VISIBLE_FRACTION = 0.70f
/** Return gate: below 70% of the hero book on screen, back is the normal pop. */
internal const val SHARED_COVER_RETURN_MIN_VISIBLE_FRACTION = 0.70f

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
  /**
   * Marco 5: back during the entry flight. Navigation already popped to
   * the origin under the overlay; the single clock reverses to 0 in a
   * duration proportional to the visual state (Marco 6A, 250-1000ms),
   * un-forming onto the origin card/highlight.
   */
  ENTRY_CANCELLING,
  /** Entry-cancel handoff done: overlay gone, origin cover revealed. */
  ENTRY_CANCEL_DONE,
}

internal enum class SharedCoverDirection {
  ENTRY,
  RETURN,
}

/**
 * Marco 4A/4B/4C: explicit typed entry origin. The request carries it;
 * back consults it instead of inferring from the previous route or the
 * book. GRID and GALLERY return cinematographically to their own mode;
 * HOME returns cinematographically to the featured highlight (Marco 4C).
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
 * Exact origin retained transiently while its detail is open. [origin]
 * says which surface the snapshot belongs to (Marco 4B: GRID or GALLERY
 * scroll; Marco 4C: the HOME featured highlight, whose scroll indices
 * are dummy zeros because Home re-measures the highlight where it is),
 * so the return restores that surface's state and never lands elsewhere.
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

/**
 * Restore instruction the origin surface applies before re-measuring the
 * exact artwork: scroll for GRID/GALLERY, identity validation for HOME
 * (Marco 4C: [editionId] is the retained primary edition the featured
 * highlight must still represent, or the return falls back cleanly).
 */
internal data class SharedCoverGridRestore(
  val generation: Long,
  val workId: Long,
  val editionId: Long? = null,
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
/** Real (unclipped) artwork bounds in window coordinates. */
internal fun LayoutCoordinates.sharedCoverRealBoundsInWindow(): Rect =
  Rect(
    offset = positionInWindow(),
    size = Size(size.width.toFloat(), size.height.toFloat()),
  )

/**
 * Marco 5: fraction of the real cover area that is actually visible:
 * intersection of the unclipped bounds with the window and, when given,
 * the clipping viewport (grid bounds below the occluding header). Area,
 * not a single dimension: lateral and vertical clipping multiply.
 * `boundsInWindow()` cannot feed this: it pre-clips the rect, so a
 * half-off-screen cover looks like a smaller fully-visible one.
 */
internal fun sharedCoverVisibleAreaFraction(
  realBounds: Rect,
  windowWidthPx: Int,
  windowHeightPx: Int,
  viewportBoundsInWindow: Rect? = null,
): Float {
  if (!realBounds.isValidSharedCoverBounds()) return 0f
  if (windowWidthPx <= 0 || windowHeightPx <= 0) return 0f
  var visibleLeft = maxOf(realBounds.left, 0f)
  var visibleTop = maxOf(realBounds.top, 0f)
  var visibleRight = minOf(realBounds.right, windowWidthPx.toFloat())
  var visibleBottom = minOf(realBounds.bottom, windowHeightPx.toFloat())
  if (viewportBoundsInWindow != null) {
    visibleLeft = maxOf(visibleLeft, viewportBoundsInWindow.left)
    visibleTop = maxOf(visibleTop, viewportBoundsInWindow.top)
    visibleRight = minOf(visibleRight, viewportBoundsInWindow.right)
    visibleBottom = minOf(visibleBottom, viewportBoundsInWindow.bottom)
  }
  val visibleWidth = (visibleRight - visibleLeft).coerceAtLeast(0f)
  val visibleHeight = (visibleBottom - visibleTop).coerceAtLeast(0f)
  return (visibleWidth * visibleHeight) / (realBounds.width * realBounds.height)
}

/**
 * Canonical book rect inside the hero stage box: cover is 2:3, centered
 * horizontally, with its center at 47% of the stage height (the same
 * local center the overlay transform lands on). The stage box itself is
 * full-width and taller than the book, so gating the return on the box
 * would call a mostly-off-screen book visible.
 */
internal fun sharedCoverHeroBookBounds(
  stageBounds: Rect,
  coverWidthPx: Float,
  stageHeightPx: Float,
): Rect {
  if (!stageBounds.isValidSharedCoverBounds() || coverWidthPx <= 0f || stageHeightPx <= 0f) {
    return Rect.Zero
  }
  val coverHeightPx = coverWidthPx * 1.5f
  val centerX = stageBounds.left + stageBounds.width * 0.5f
  val centerY = stageBounds.top + stageHeightPx * 0.47f
  return Rect(
    left = centerX - coverWidthPx * 0.5f,
    top = centerY - coverHeightPx * 0.5f,
    right = centerX + coverWidthPx * 0.5f,
    bottom = centerY + coverHeightPx * 0.5f,
  )
}

internal fun sharedCoverHeroVisibleFraction(
  stageBounds: Rect,
  coverWidthPx: Float,
  stageHeightPx: Float,
  windowWidthPx: Int,
  windowHeightPx: Int,
): Float =
  sharedCoverVisibleAreaFraction(
    sharedCoverHeroBookBounds(stageBounds, coverWidthPx, stageHeightPx),
    windowWidthPx,
    windowHeightPx,
  )

internal fun sharedCoverReturnVisibilityAllowed(visibleFraction: Float): Boolean =
  visibleFraction >= SHARED_COVER_RETURN_MIN_VISIBLE_FRACTION - 0.0001f

/**
 * A book opened from Home that is now finished no longer belongs to the
 * Home highlight (auto-featured reading shelf): its return lands in the
 * Library grid instead of flying to a highlight that no longer shows it.
 * Every other status keeps the typed origin untouched.
 */
internal fun sharedCoverReturnOriginForStatus(
  entryOrigin: SharedCoverOrigin?,
  currentStatus: ReadingStatus?,
): SharedCoverOrigin? =
  if (entryOrigin == SharedCoverOrigin.HOME && currentStatus == ReadingStatus.FINISHED) {
    SharedCoverOrigin.GRID
  } else {
    entryOrigin
  }

/**
 * Marco 5 Grid gate (Grid only; Gallery/Home/List/Spine gates are
 * untouched): the cinematic entry needs at least 70% of the real cover
 * area visible. Below that the tap opens naturally, with no overlay,
 * formation, flash or delay, and back is the normal pop. The small
 * tolerance only absorbs float area arithmetic at exactly 70%.
 */
internal fun sharedCoverGridEntryAllowed(
  realBounds: Rect,
  windowWidthPx: Int,
  windowHeightPx: Int,
  viewportBoundsInWindow: Rect? = null,
): Boolean {
  if (!sharedCoverAspectCompatible(realBounds.width, realBounds.height)) return false
  return sharedCoverVisibleAreaFraction(
    realBounds,
    windowWidthPx,
    windowHeightPx,
    viewportBoundsInWindow,
  ) >= SHARED_COVER_GRID_MIN_VISIBLE_FRACTION - 0.0001f
}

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
  // Fraction of the canonical hero book rect inside the window, from
  // unclipped bounds. The cinematic return requires >= 70%.
  val visibleFraction: Float = 1f,
)

/**
 * Exact latest hero presentation in plain mutable fields. Scroll layout
 * callbacks update this holder every frame; allocating a snapshot data
 * object per frame was hot-path churn. A [SharedCoverHeroSnapshot] is
 * materialized only when publishing an identity/readiness/gate change to
 * composition or when a return actually begins.
 */
internal class SharedCoverHeroExactHolder {
  var hasValue: Boolean = false
    private set
  var workId: Long = 0L
    private set
  var editionId: Long? = null
    private set
  var params: BookDetailStageParams? = null
    private set
  var boundsInWindow: Rect = Rect.Zero
    private set
  var coverWidthDp: Dp = 0.dp
    private set
  var stageHeightDp: Dp = 0.dp
    private set
  var settled: Boolean = false
    private set
  var visibleFraction: Float = 1f
    private set

  fun update(
    workId: Long,
    editionId: Long?,
    params: BookDetailStageParams,
    boundsInWindow: Rect,
    coverWidthDp: Dp,
    stageHeightDp: Dp,
    settled: Boolean,
    visibleFraction: Float,
  ) {
    hasValue = true
    this.workId = workId
    this.editionId = editionId
    this.params = params
    this.boundsInWindow = boundsInWindow
    this.coverWidthDp = coverWidthDp
    this.stageHeightDp = stageHeightDp
    this.settled = settled
    this.visibleFraction = visibleFraction.coerceIn(0f, 1f)
  }

  fun clear() {
    hasValue = false
    params = null
    settled = false
    visibleFraction = 1f
  }

  fun snapshot(): SharedCoverHeroSnapshot? {
    val currentParams = params ?: return null
    if (!hasValue) return null
    return SharedCoverHeroSnapshot(
      workId = workId,
      editionId = editionId,
      params = currentParams,
      boundsInWindow = boundsInWindow,
      coverWidthDp = coverWidthDp,
      stageHeightDp = stageHeightDp,
      settled = settled,
      visibleFraction = visibleFraction,
    )
  }
}

/** What a back press means while a shared-cover transition may own it. */
internal enum class SharedCoverBackAction {
  /** A return/cancel is already in flight: consume, never pop twice. */
  IGNORE,
  BEGIN_RETURN,
  /** Marco 5: entry still flying; back cancels it onto the origin. */
  CANCEL_ENTRY,
  POP,
}

internal fun sharedCoverBackAction(
  isReturnActive: Boolean,
  canReturn: Boolean,
  isEntryActive: Boolean = false,
  isEntryCancelling: Boolean = false,
): SharedCoverBackAction =
  when {
    isReturnActive || isEntryCancelling -> SharedCoverBackAction.IGNORE
    isEntryActive -> SharedCoverBackAction.CANCEL_ENTRY
    canReturn -> SharedCoverBackAction.BEGIN_RETURN
    else -> SharedCoverBackAction.POP
  }

/** What the shell must do with navigation for an entry-cancel request. */
internal enum class SharedCoverEntryCancelAction {
  /** No entry flight owns this back press. */
  NONE,
  /** Still preparing (overlay invisible, not navigated): just do not open. */
  PREVENT_OPENING,
  /** Navigated but still flat at the origin: pop, handoff is synchronous. */
  POP_AND_FINISH,
  /** Flying: pop under the overlay and reverse the clock to the origin. */
  POP_AND_RETURN,
  /** A cancel is already reversing: consume the press, change nothing. */
  IGNORE,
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
  // Home-opened book finished in the detail: navigation must replace
  // Home+detail with the Library under the overlay, not pop to Home.
  val returnToLibraryFromHome: Boolean = false,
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
   * in the exact holder and is what beginReturn actually uses.
   */
  var heroSnapshot by mutableStateOf<SharedCoverHeroSnapshot?>(null)
    private set
  private val heroSnapshotExact = SharedCoverHeroExactHolder()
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
        phase == SharedCoverPhase.RETURN_ANIMATING ||
        phase == SharedCoverPhase.ENTRY_CANCELLING

  /** Entry flight that a back press can still cancel (Marco 5). */
  val isEntryActive: Boolean
    get() =
      request?.direction == SharedCoverDirection.ENTRY &&
        (phase == SharedCoverPhase.PREPARING ||
          phase == SharedCoverPhase.WAITING_DESTINATION ||
          phase == SharedCoverPhase.ANIMATING)

  val isEntryCancelling: Boolean
    get() = phase == SharedCoverPhase.ENTRY_CANCELLING

  /** Marco 5: async callbacks carry their generation; stale is inert. */
  fun isCurrentGeneration(generation: Long): Boolean =
    request?.generation == generation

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

  /**
   * Restore instruction for the origin surface while a return is in
   * flight, and while an entry cancel is landing back on a Grid/Gallery
   * card or the Home highlight: popping the detail recomposes the origin
   * at scroll 0, so the exact artwork must be restored/validated and
   * re-measured before the cover can land on it. The ENTRY_CANCEL_DONE
   * window keeps the instruction alive long enough for the synchronous
   * (still-flat) cancel to restore/validate too.
   */
  val returnGridRestore: SharedCoverGridRestore?
    get() {
      val origin = returnOrigin ?: return null
      val current = request ?: return null
      val restoring =
        (current.direction == SharedCoverDirection.RETURN && isReturnActive) ||
          phase == SharedCoverPhase.ENTRY_CANCELLING ||
          phase == SharedCoverPhase.ENTRY_CANCEL_DONE
      if (!restoring) return null
      return SharedCoverGridRestore(
        generation = current.generation,
        workId = origin.workId,
        editionId = origin.editionId,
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

  /**
   * Origin artwork hides only once the overlay is the visible
   * representation. After an entry cancel lands on a Grid/Gallery card it
   * stays hidden until the scroll restore is applied, so the card never
   * flashes at the pre-restore scroll position; cleanup bounds the wait.
   */
  val hiddenOriginWorkId: Long?
    get() =
      if (
        phase == SharedCoverPhase.WAITING_DESTINATION ||
          phase == SharedCoverPhase.ANIMATING ||
          phase == SharedCoverPhase.RETURN_WAITING_GRID ||
          phase == SharedCoverPhase.RETURN_ANIMATING ||
          phase == SharedCoverPhase.ENTRY_CANCELLING ||
          (phase == SharedCoverPhase.ENTRY_CANCEL_DONE &&
            returnOrigin != null &&
            returnRestoreAppliedGeneration != request?.generation)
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
    // Defense in depth behind the origin gates: a clipped/non-2:3 rect can
    // never seed a faithful flight; the caller opens naturally instead.
    if (!sharedCoverAspectCompatible(originBoundsInWindow.width, originBoundsInWindow.height)) {
      return false
    }
    requestGeneration += 1L
    val params = bookDetailStageParams(book.work, book.primaryEdition)
    // Retain the exact card identity + scroll snapshot for the Marco 3
    // return. Transient only: cleared when the return lands/falls back or
    // the user leaves the detail by another path.
    entryOrigin = origin
    // Every typed origin retains its exact artwork identity to return
    // to, tagged with its surface. Marco 4C: a Home entry retains the
    // featured identity too (scroll indices stay dummy zeros; Home has
    // no scroll to restore and re-measures the highlight where it is).
    returnOrigin =
      SharedCoverGridOrigin(
        workId = book.work.id,
        editionId = book.primaryEdition?.id,
        params = params,
        itemIndex = itemIndex.coerceAtLeast(0),
        firstVisibleItemIndex = firstVisibleItemIndex.coerceAtLeast(0),
        firstVisibleItemScrollOffset = firstVisibleItemScrollOffset.coerceAtLeast(0),
        origin = origin,
      )
    heroSnapshot = null
    heroSnapshotExact.clear()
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

  /**
   * C1 ready in the overlay: caller navigates, then calls [markNavigated].
   * Marco 5: the readiness callback carries its request generation; a late
   * callback from an earlier request must not navigate/advance the current
   * one. Returns whether this generation owned the transition.
   */
  fun markNavigated(generation: Long? = null): Boolean {
    if (generation != null && !isCurrentGeneration(generation)) return false
    if (phase != SharedCoverPhase.PREPARING) return false
    phase = SharedCoverPhase.WAITING_DESTINATION
    return true
  }

  /**
   * Marco 5: back during the entry flight. Deterministic per phase:
   * PREPARING never opens; WAITING_DESTINATION is still flat on the
   * origin cover, so the caller pops and the handoff is synchronous;
   * ANIMATING pops under the overlay and [animateEntryCancel] reverses
   * the single clock to the origin card/highlight, proportionally to how
   * much of the flight is visually done (Marco 6A). A second
   * press while cancelling is consumed with no state change. After the
   * detail has landed (DONE) this is NONE and back is the normal
   * origin-dependent return/pop.
   */
  fun beginEntryCancel(): SharedCoverEntryCancelAction {
    val current = request ?: return SharedCoverEntryCancelAction.NONE
    if (current.direction != SharedCoverDirection.ENTRY) {
      return SharedCoverEntryCancelAction.NONE
    }
    return when (phase) {
      SharedCoverPhase.PREPARING -> {
        // Overlay still invisible and navigation never happened: abandon
        // the preparation. Late readiness/timeout for this generation is
        // inert (phase + generation guards), and the shell drops the
        // retained origin because the user stayed on the origin route.
        phase = SharedCoverPhase.FALLBACK
        SharedCoverEntryCancelAction.PREVENT_OPENING
      }
      SharedCoverPhase.WAITING_DESTINATION -> {
        phase = SharedCoverPhase.ENTRY_CANCEL_DONE
        SharedCoverEntryCancelAction.POP_AND_FINISH
      }
      SharedCoverPhase.ANIMATING -> {
        if (progress.value <= 0f) {
          phase = SharedCoverPhase.ENTRY_CANCEL_DONE
          SharedCoverEntryCancelAction.POP_AND_FINISH
        } else {
          phase = SharedCoverPhase.ENTRY_CANCELLING
          SharedCoverEntryCancelAction.POP_AND_RETURN
        }
      }
      SharedCoverPhase.ENTRY_CANCELLING -> SharedCoverEntryCancelAction.IGNORE
      else -> SharedCoverEntryCancelAction.NONE
    }
  }

  /**
   * Reverse the entry clock to the origin. Taking the shared Animatable
   * cancels the forward job; its CancellationException sees
   * ENTRY_CANCELLING (not WAITING/ANIMATING) and must not fall back.
   * Completion is generation+phase guarded, so a stale cancel can never
   * finish or clear a newer request.
   */
  suspend fun animateEntryCancel() {
    if (phase != SharedCoverPhase.ENTRY_CANCELLING) return
    val generation = request?.generation ?: return
    // Marco 6A: duration from the visual state at the back press, not
    // from elapsed time alone; retracing the same clock keeps every
    // property continuous back to the origin configuration.
    val durationMs = sharedCoverEntryCancelDurationMs(progress.value)
    try {
      progress.animateTo(
        targetValue = 0f,
        animationSpec = tween(durationMillis = durationMs, easing = LinearEasing),
      )
    } catch (cancelled: CancellationException) {
      if (isCurrentGeneration(generation) &&
        phase == SharedCoverPhase.ENTRY_CANCELLING) {
        phase = SharedCoverPhase.FALLBACK
      }
      throw cancelled
    }
    if (isCurrentGeneration(generation) && phase == SharedCoverPhase.ENTRY_CANCELLING) {
      phase = SharedCoverPhase.ENTRY_CANCEL_DONE
    }
  }

  fun onHeroPoseProvider(provider: (() -> BookStage3dPose)?) {
    heroPoseProvider = provider
    if (provider == null && !isReturnActive) {
      // Hero left composition (scrolled away in the detail LazyColumn or
      // detail closing): its last bounds/pose are no longer presented, so
      // a return must not fly in from a ghost position.
      heroSnapshot = null
      heroSnapshotExact.clear()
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
    visibleFraction: Float = 1f,
    generation: Long? = null,
  ) {
    if (!boundsInWindow.isValidSharedCoverBounds()) return
    // Marco 5: bounds reported for an earlier generation (delayed layout
    // callback after a newer request started) are inert, snapshot included.
    if (generation != null && request != null && !isCurrentGeneration(generation)) return
    // Always retain the latest real hero presentation for this work: the
    // return must start from the book exactly as presented (edition,
    // materials, bounds), even after the entry request has cleared.
    if (returnOrigin?.workId == workId && params != null) {
      // Exact fields update in place; no snapshot allocation per scroll
      // frame. Only publish to composition when identity, readiness or
      // the 70% gate actually changes.
      heroSnapshotExact.update(
        workId = workId,
        editionId = editionId,
        params = params,
        boundsInWindow = boundsInWindow,
        coverWidthDp = coverWidthDp,
        stageHeightDp = stageHeightDp,
        settled = heroSettled,
        visibleFraction = visibleFraction,
      )
      val previous = heroSnapshot
      if (
        previous == null ||
          previous.workId != workId ||
          previous.editionId != editionId ||
          previous.params != params ||
          previous.coverWidthDp != coverWidthDp ||
          previous.stageHeightDp != stageHeightDp ||
          previous.settled != heroSettled ||
          (previous.boundsInWindow.bottom <= 0f) != (boundsInWindow.bottom <= 0f) ||
          sharedCoverReturnVisibilityAllowed(previous.visibleFraction) !=
            sharedCoverReturnVisibilityAllowed(heroSnapshotExact.visibleFraction)
      ) {
        heroSnapshot = heroSnapshotExact.snapshot()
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
   * [currentCardEditionId] is the edition the origin artwork represents now
   * (primary/active in the detail aggregate); when known and different
   * from the captured origin, refuse before preparing instead of landing
   * by fallback after the pop.
   */
  fun canReturn(
    workId: Long,
    currentCardEditionId: Long? = null,
    currentStatus: ReadingStatus? = null,
  ): Boolean {
    if (isActive) return false
    // Marco 4A/4B/4C: Grid, Gallery and Home entries all return
    // cinematographically, each to its own surface, by explicit typed
    // origin, never by heuristic. No typed origin, no return.
    if (entryOrigin == null) return false
    val origin = returnOrigin ?: return false
    if (origin.workId != workId) return false
    // Subscribe composition to readiness/identity changes; exact bounds
    // come from the non-state holder.
    heroSnapshot ?: return false
    val hero = heroSnapshotExact
    if (!hero.hasValue) return false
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
    // At least 70% of the book itself must be on screen (unclipped
    // bounds, canonical book rect). Below that, back is the normal
    // pop/fallback instead of a flight from a mostly-hidden book.
    if (!sharedCoverReturnVisibilityAllowed(hero.visibleFraction)) return false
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
  fun beginReturn(
    workId: Long,
    currentCardEditionId: Long? = null,
    currentStatus: ReadingStatus? = null,
  ): Boolean {
    if (!canReturn(workId, currentCardEditionId, currentStatus)) return false
    val retainedOrigin = returnOrigin ?: return false
    // Finished Home book: retarget the retained origin to the Library
    // grid (dummy scroll; the library correctively scrolls to the card).
    val returnToLibraryFromHome =
      retainedOrigin.origin == SharedCoverOrigin.HOME &&
        currentStatus == ReadingStatus.FINISHED
    val origin =
      if (returnToLibraryFromHome) {
        retainedOrigin.copy(
          itemIndex = 0,
          firstVisibleItemIndex = 0,
          firstVisibleItemScrollOffset = 0,
          origin = SharedCoverOrigin.GRID,
        )
      } else {
        retainedOrigin
      }
    returnOrigin = origin
    val hero = heroSnapshotExact.snapshot() ?: return false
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
        // The return request carries the retained origin (GRID/GALLERY/
        // HOME), never a fixed one, so restore targets that surface.
        origin = origin.origin,
        capturedPose = heroPoseProvider?.invoke(),
        cardBoundsMeasured = false,
        returnToLibraryFromHome = returnToLibraryFromHome,
      )
    destinationBoundsInWindow = hero.boundsInWindow
    destinationCoverWidthDp = hero.coverWidthDp
    destinationStageHeightDp = hero.stageHeightDp
    returnRestoreAppliedGeneration = null
    phase = SharedCoverPhase.RETURN_PREPARING
    return true
  }

  /** C1 ready in the return overlay: caller pops, then calls this. */
  fun markReturnNavigated(generation: Long? = null): Boolean {
    if (generation != null && !isCurrentGeneration(generation)) return false
    if (phase != SharedCoverPhase.RETURN_PREPARING) return false
    phase = SharedCoverPhase.RETURN_WAITING_GRID
    return true
  }

  /**
   * The library applied the captured scroll (plus any corrective scroll).
   * Only bounds measured from here on may become the destination.
   */
  fun onReturnGridRestored(generation: Long) {
    val current = request ?: return
    if (current.generation != generation) return
    val restoring =
      (current.direction == SharedCoverDirection.RETURN &&
        (phase == SharedCoverPhase.RETURN_WAITING_GRID ||
          phase == SharedCoverPhase.RETURN_ANIMATING)) ||
        phase == SharedCoverPhase.ENTRY_CANCELLING ||
        phase == SharedCoverPhase.ENTRY_CANCEL_DONE
    if (!restoring) return
    returnRestoreAppliedGeneration = generation
  }

  /**
   * The exact origin artwork cannot be recovered (not in the origin
   * mode, filtered out, removed, featured changed or outside the 2:3
   * contract): fall back now instead of holding the formed overlay
   * until the destination timeout. Never animate to an invented or
   * re-cropped position.
   */
  fun onReturnRestoreUnavailable(generation: Long) {
    val current = request ?: return
    if (current.generation != generation) return
    if (phase == SharedCoverPhase.RETURN_WAITING_GRID ||
      phase == SharedCoverPhase.RETURN_ANIMATING ||
      phase == SharedCoverPhase.ENTRY_CANCELLING) {
      // Marco 4C: also mid-flight (e.g. the Home Fit artwork leaves the
      // 2:3 contract when its photo finishes loading after the flight
      // started toward the placeholder bounds): overlay goes away and
      // the highlight reveals, never lands re-cropped.
      fallback(generation)
    } else if (phase == SharedCoverPhase.ENTRY_CANCEL_DONE) {
      // Card cannot be recovered; stop holding it hidden.
      returnRestoreAppliedGeneration = generation
    }
  }

  /**
   * Real bounds of the exact origin card, re-measured after the library
   * restored scroll. Old entry coordinates are never reused as a target.
   */
  fun onReturnCardBounds(
    workId: Long,
    editionId: Long?,
    boundsInWindow: Rect,
    generation: Long? = null,
  ) {
    val current = request ?: return
    if (generation != null && current.generation != generation) return
    // Return landing and entry-cancel landing share this re-measured card
    // contract; both update the single origin rect the overlay flies to.
    if (current.direction != SharedCoverDirection.RETURN &&
      phase != SharedCoverPhase.ENTRY_CANCELLING) return
    if (current.workId != workId) return
    if (phase != SharedCoverPhase.RETURN_WAITING_GRID &&
      phase != SharedCoverPhase.RETURN_ANIMATING &&
      phase != SharedCoverPhase.ENTRY_CANCELLING) return
    // Bounds measured before the scroll restore belong to the wrong
    // layout; accepting them would start the flight to a stale position
    // and then jump when the restore lands.
    if (returnRestoreAppliedGeneration != current.generation) return
    if (!boundsInWindow.isValidSharedCoverBounds()) return
    // Primary edition changed while in the detail: the card no longer
    // represents this book presentation, so land by clean fallback.
    if (current.editionId != null && editionId != null && current.editionId != editionId) {
      fallback(current.generation)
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
    heroSnapshotExact.clear()
    returnRestoreAppliedGeneration = null
    heroPoseProvider = null
  }

  fun clearReturnContextIfOther(workId: Long) {
    if (returnOrigin?.workId != workId) clearReturnContext()
  }

  /**
   * Clean fallback. Marco 5: generation-guarded and idempotent — a stale
   * watchdog/callback for an earlier request can never tear down the
   * current one, and repeating it changes nothing.
   */
  fun fallback(generation: Long? = null): Boolean {
    if (generation != null && !isCurrentGeneration(generation)) return false
    if (!isActive) return false
    phase = SharedCoverPhase.FALLBACK
    return true
  }

  fun cancel(generation: Long? = null): Boolean = fallback(generation)

  fun clear(generation: Long? = null) {
    // Marco 5: the delayed cleanup of a finished transition must not
    // clear a newer request that started inside the cleanup window.
    if (generation != null && request != null && !isCurrentGeneration(generation)) return
    // Entry completion retains the grid origin + hero snapshot so the
    // Marco 3 return can start later; a finished/fallen return drops it.
    // A cancelled entry also drops it: no detail is open to return from.
    val wasReturn = request?.direction == SharedCoverDirection.RETURN
    val wasEntryCancel = phase == SharedCoverPhase.ENTRY_CANCEL_DONE
    phase = SharedCoverPhase.IDLE
    request = null
    destinationBoundsInWindow = null
    destinationCoverWidthDp = null
    destinationStageHeightDp = null
    if (wasReturn || wasEntryCancel) {
      entryOrigin = null
      returnOrigin = null
      heroSnapshot = null
      heroSnapshotExact.clear()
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
        phase == SharedCoverPhase.ENTRY_CANCELLING ||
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
  lifecycle: Lifecycle? = null,
  onPrepareTimeout: (Long?) -> Unit = {},
  onReturnPrepareTimeout: (Long?) -> Unit = {},
) {
  // Marco 5 lifecycle policy: every wall-clock timeout/watchdog/cleanup
  // below counts foreground time only. The animation clock is frame
  // driven and already pauses in background; a plain delay() does not,
  // which let a backgrounded prepare/return timeout navigate or pop
  // unseen. While below RESUMED the timeout effect is not running at
  // all; on foreground it restarts the full timeout for the current
  // phase+generation and revalidates both before firing, so recovery is
  // deterministic: continue the transition, or fall back cleanly, never
  // an orphan overlay and never persisted progress. A null lifecycle
  // (tests/previews without an owner) keeps the plain foreground policy.
  var isResumed by
    remember(lifecycle) {
      mutableStateOf(lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) ?: true)
    }
  DisposableEffect(lifecycle) {
    if (lifecycle == null) {
      isResumed = true
      onDispose {}
    } else {
      val observer = LifecycleEventObserver { _, _ ->
        isResumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
      }
      lifecycle.addObserver(observer)
      isResumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
      onDispose { lifecycle.removeObserver(observer) }
    }
  }
  // Marco 5: keyed by phase AND generation. Phase alone let an earlier
  // request's deadline fire inside a later request that happened to be
  // in the same phase; the captured generation is revalidated at fire
  // time as well, so stale watchdogs are inert.
  LaunchedEffect(controller.phase, controller.requestGeneration, isResumed) {
    if (!isResumed) return@LaunchedEffect
    val generation = controller.requestGeneration
    fun stillCurrent(phase: SharedCoverPhase): Boolean =
      controller.phase == phase && controller.isCurrentGeneration(generation)
    when (controller.phase) {
      SharedCoverPhase.PREPARING -> {
        delay(SHARED_COVER_PREPARE_TIMEOUT_MS)
        if (stillCurrent(SharedCoverPhase.PREPARING)) {
          val workId = controller.request?.workId
          controller.fallback(generation)
          onPrepareTimeout(workId)
        }
      }
      SharedCoverPhase.WAITING_DESTINATION -> {
        delay(SHARED_COVER_DESTINATION_TIMEOUT_MS)
        if (stillCurrent(SharedCoverPhase.WAITING_DESTINATION)) {
          controller.fallback(generation)
        }
      }
      SharedCoverPhase.ANIMATING -> {
        // Watchdog: if the clock somehow never lands, release the overlay
        // and let the normal E entrance take over instead of stranding it.
        delay(SHARED_COVER_ANIMATION_WATCHDOG_MS)
        if (stillCurrent(SharedCoverPhase.ANIMATING)) {
          controller.fallback(generation)
        }
      }
      SharedCoverPhase.RETURN_PREPARING -> {
        delay(SHARED_COVER_PREPARE_TIMEOUT_MS)
        if (stillCurrent(SharedCoverPhase.RETURN_PREPARING)) {
          val workId = controller.request?.workId
          controller.fallback(generation)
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
        if (stillCurrent(SharedCoverPhase.RETURN_WAITING_GRID)) {
          controller.fallback(generation)
        }
      }
      SharedCoverPhase.RETURN_ANIMATING -> {
        delay(SHARED_COVER_RETURN_WATCHDOG_MS)
        if (stillCurrent(SharedCoverPhase.RETURN_ANIMATING)) {
          controller.fallback(generation)
        }
      }
      SharedCoverPhase.ENTRY_CANCELLING -> {
        delay(SHARED_COVER_ENTRY_CANCEL_WATCHDOG_MS)
        if (stillCurrent(SharedCoverPhase.ENTRY_CANCELLING)) {
          controller.fallback(generation)
        }
      }
      SharedCoverPhase.ENTRY_CANCEL_DONE -> {
        delay(600)
        // Keep the restore instruction alive until the library applied
        // it (bounded), so a slow restore is not cut mid-scroll.
        if (controller.returnOrigin != null &&
          controller.returnRestoreAppliedGeneration != generation) {
          delay(SHARED_COVER_DESTINATION_TIMEOUT_MS)
        }
        controller.clear(generation)
      }
      SharedCoverPhase.DONE,
      SharedCoverPhase.RETURN_DONE,
      SharedCoverPhase.FALLBACK -> {
        delay(600)
        // Generation-guarded: a newer request started inside this window
        // keeps its overlay; this cleanup becomes a no-op.
        controller.clear(generation)
      }
      SharedCoverPhase.IDLE -> Unit
    }
  }
  LaunchedEffect(controller.requestGeneration) {
    // Wait for navigation + destination inside one generation-keyed job.
    // Phase and bounds are observed, never keys, so entering ANIMATING (or
    // a bounds refinement) cannot cancel the clock it just started. The
    // clock itself is frame driven, so backgrounding pauses it in place
    // and foreground resumes from the same progress; only the wall-clock
    // watchdogs above needed the lifecycle gate.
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
  // Marco 5: entry-cancel reversal, keyed by generation + cancelling
  // phase. Starting it takes the shared Animatable, which cancels the
  // forward job above without falling back (see animateEntryCancel).
  LaunchedEffect(controller.requestGeneration, controller.phase) {
    if (controller.phase == SharedCoverPhase.ENTRY_CANCELLING) {
      controller.animateEntryCancel()
    }
  }
}

internal fun Rect.isValidSharedCoverBounds(): Boolean =
  width > 8f && height > 8f && left.isFinite() && top.isFinite() && width.isFinite() &&
    height.isFinite()

/**
 * Marco 6A entry formation: near-linear in the global clock with soft
 * extremes. The Marco 1 per-property windows (boards, pose, thickness,
 * overhang, groove, shadow) are themselves smoothsteps of this value;
 * the old front-loaded bezier rushed them all in the first third and
 * left a 2s dead tail. Here formation crosses 0.5 near 1.0s of 2.5s and
 * consolidation (groove/shadow) finishes with the landing.
 */
internal val SharedCoverFormationEasing = CubicBezierEasing(0.30f, 0.05f, 0.35f, 0.95f)

/**
 * Marco 6A entry travel: the clock is remapped through a window that
 * starts at 6% of the timeline (150ms), so the cover gains body still
 * on the card before the main displacement begins (desprendimento).
 * The window is continuous, not a step, and travel still lands exactly
 * at 1 with the hero handoff.
 */
internal const val SHARED_COVER_TRAVEL_LAG_FRACTION = 0.06f
internal val SharedCoverTravelEasing = CubicBezierEasing(0.40f, 0f, 0.25f, 1f)

/**
 * Marco 6A return curves, calibrated for the 1s reversal instead of
 * mirroring the entry: the book leaves the hero still formed
 * (formation ~0.87 at 200ms), un-forms through the whole trip and is
 * flat only at the landing. Travel departs decidedly and lands soft.
 */
internal val SharedCoverReturnFormationEasing = CubicBezierEasing(0.38f, 0f, 0.30f, 1f)
internal val SharedCoverReturnTravelEasing = CubicBezierEasing(0.30f, 0.10f, 0.25f, 1f)

internal fun sharedCoverDisplayedProgress(phase: SharedCoverPhase, clock: Float): Float =
  when (phase) {
    SharedCoverPhase.ANIMATING, SharedCoverPhase.DONE -> clock.coerceIn(0f, 1f)
    SharedCoverPhase.RETURN_ANIMATING -> clock.coerceIn(0f, 1f)
    SharedCoverPhase.RETURN_DONE -> 1f
    // Entry cancel retraces the entry curves as the clock reverses.
    SharedCoverPhase.ENTRY_CANCELLING -> clock.coerceIn(0f, 1f)
    SharedCoverPhase.ENTRY_CANCEL_DONE -> 0f
    SharedCoverPhase.IDLE,
    SharedCoverPhase.PREPARING,
    SharedCoverPhase.WAITING_DESTINATION,
    SharedCoverPhase.RETURN_PREPARING,
    SharedCoverPhase.RETURN_WAITING_GRID,
    SharedCoverPhase.FALLBACK -> 0f
  }

internal fun sharedCoverFormationProgress(clock: Float): Float =
  SharedCoverFormationEasing.transform(clock.coerceIn(0f, 1f))

internal fun sharedCoverTravelFactor(clock: Float): Float {
  val remapped =
    ((clock.coerceIn(0f, 1f) - SHARED_COVER_TRAVEL_LAG_FRACTION) /
      (1f - SHARED_COVER_TRAVEL_LAG_FRACTION))
      .coerceIn(0f, 1f)
  return SharedCoverTravelEasing.transform(remapped)
}

/**
 * Marco 6A entry-cancel duration from the visual state at the back
 * press: the larger of formed amount and travelled amount (formation
 * already carries consolidation, since groove/shadow are its late
 * windows), scaled to the 1s reversal regime and clamped to
 * [250, 1000]ms. Back near the card reverses short; back near the
 * landing retraces the full regime. Deterministic in the clock value
 * the overlay is actually displaying.
 */
internal fun sharedCoverEntryCancelDurationMs(clock: Float): Int {
  val visualWork =
    maxOf(sharedCoverFormationProgress(clock), sharedCoverTravelFactor(clock))
  return (visualWork * SHARED_COVER_ENTRY_CANCEL_MAX_DURATION_MS)
    .roundToInt()
    .coerceIn(
      SHARED_COVER_ENTRY_CANCEL_MIN_DURATION_MS,
      SHARED_COVER_ENTRY_CANCEL_MAX_DURATION_MS,
    )
}

/**
 * Return formation/travel remaining at [clock]: own reversal curves
 * (Marco 6A), 1 at the hero and 0 only at the landing. One clock;
 * formationProgress is derived.
 */
internal fun sharedCoverReturnFormationProgress(clock: Float): Float =
  1f - SharedCoverReturnFormationEasing.transform(clock.coerceIn(0f, 1f))

internal fun sharedCoverReturnTravelFactor(clock: Float): Float =
  1f - SharedCoverReturnTravelEasing.transform(clock.coerceIn(0f, 1f))

internal fun sharedCoverDisplayedFormation(phase: SharedCoverPhase, clock: Float): Float =
  when (phase) {
    SharedCoverPhase.ANIMATING, SharedCoverPhase.DONE ->
      sharedCoverFormationProgress(clock)
    SharedCoverPhase.RETURN_PREPARING, SharedCoverPhase.RETURN_WAITING_GRID -> 1f
    SharedCoverPhase.RETURN_ANIMATING -> sharedCoverReturnFormationProgress(clock)
    SharedCoverPhase.RETURN_DONE -> 0f
    SharedCoverPhase.ENTRY_CANCELLING -> sharedCoverFormationProgress(clock)
    SharedCoverPhase.ENTRY_CANCEL_DONE -> 0f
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
    SharedCoverPhase.ENTRY_CANCELLING -> sharedCoverTravelFactor(clock)
    SharedCoverPhase.ENTRY_CANCEL_DONE -> 0f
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
  onOverlayReady: (Long) -> Unit,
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

    // Marco 5: one stage instance per request generation, so the C1
    // readiness callback always belongs to the request that composed it
    // and a late callback from an earlier stage reports its own (stale)
    // generation instead of advancing the current request.
    key(request.generation) {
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
          if (ready) onOverlayReady(request.generation)
        },
        formationProgressProvider = formationProvider,
        modifier = Modifier.fillMaxSize(),
      )
    }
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
