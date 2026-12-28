package com.example.core.designsystem.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import kotlin.math.exp
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel

/**
 * Production camera for [CinematicBook3dStage] (integration stage A).
 *
 * Moved verbatim from the debug 3D Lab so production and Lab share one
 * implementation: same pose defaults, limits, orbit mapping and
 * frame-synchronized input queue. No diagnostic or telemetry code lives here.
 */
/** Autonomous rest behavior after a manual hero interaction. */
enum class BookStage3dAutoReturnPhase {
  IDLE,
  WAITING,
  RETURNING,
}

@Stable
class BookStage3dCameraState(
  initialYawDeg: Float = DEFAULT_YAW_DEG,
  initialPitchDeg: Float = DEFAULT_PITCH_DEG,
  initialZoom: Float = DEFAULT_ZOOM,
) {
  var yawDeg by mutableFloatStateOf(normalizeStageAngleDeg(initialYawDeg))
    private set

  var pitchDeg by
    mutableFloatStateOf(
      initialPitchDeg.coerceIn(BookStage3dPose.MIN_PITCH_DEG, BookStage3dPose.MAX_PITCH_DEG)
    )
    private set

  var zoom by mutableFloatStateOf(initialZoom.coerceIn(MIN_ZOOM, MAX_ZOOM))
    private set

  var panX by mutableFloatStateOf(0f)
    private set

  var panY by mutableFloatStateOf(0f)
    private set

  var isInteracting by mutableStateOf(false)
    internal set

  // Cached pose instance: repeated reads between camera updates return the same object
  // instead of allocating a new BookStage3dPose on every read.
  private var cachedPose: BookStage3dPose? = null
  private var cachedPoseYawDeg: Float = Float.NaN
  private var cachedPosePitchDeg: Float = Float.NaN

  val pose: BookStage3dPose
    get() {
      val currentYaw = yawDeg
      val currentPitch = pitchDeg
      val cached = cachedPose
      if (cached != null && cachedPoseYawDeg == currentYaw && cachedPosePitchDeg == currentPitch) {
        return cached
      }
      val created = BookStage3dPose(yawDeg = currentYaw, pitchDeg = currentPitch)
      cachedPose = created
      cachedPoseYawDeg = currentYaw
      cachedPosePitchDeg = currentPitch
      return created
    }

  /**
   * Frame-synchronized camera input (rotation refinement stages 1-2).
   *
   * Touch events only accumulate ordered operations here; [flushPendingCameraUpdates]
   * replays them in the exact order received, at most once per frame, driven by the
   * screen's `withFrameNanos` loop. Consecutive orbit deltas with the same density are
   * coalesced into one summed delta, which is mathematically identical because orbit
   * mapping is linear at a fixed zoom; a pinch operation between orbit deltas breaks
   * coalescing so zoom damping still sees the same sequence as immediate application.
   * Storage is reusable primitive arrays: no allocation in steady state.
   *
   * All methods must be called from the main thread (pointer input and frame loop).
   */
  private var pendingOpTypes = IntArray(INITIAL_PENDING_CAPACITY)
  private var pendingOpValues = FloatArray(INITIAL_PENDING_CAPACITY * PENDING_OP_STRIDE)
  private var pendingOpCount: Int = 0

  val hasPendingCameraUpdates: Boolean
    get() = pendingOpCount > 0

  /** Diagnostic read-only view of the queue depth; does not affect flushing. */
  internal val pendingCameraUpdateCount: Int
    get() = pendingOpCount

  /**
   * Conflated wake-up for the frame loop: enqueueing signals it, and the loop suspends
   * here while the book is idle, so no frame work runs without interaction. A signal
   * sent while no loop is collecting stays buffered (conflated to one), so pending
   * deltas are flushed when the screen re-enters instead of being lost.
   */
  private val frameWakeupChannel = Channel<Unit>(Channel.CONFLATED)

  val frameWakeups: ReceiveChannel<Unit>
    get() = frameWakeupChannel

  fun enqueueOrbitDrag(
    deltaPx: Offset,
    density: Float,
  ) {
    if (!deltaPx.x.isFinite() || !deltaPx.y.isFinite()) return
    if (deltaPx.x == 0f && deltaPx.y == 0f) return
    val last = pendingOpCount - 1
    if (
      last >= 0 &&
        pendingOpTypes[last] == OP_ORBIT &&
        pendingOpValues[last * PENDING_OP_STRIDE + 2] == density
    ) {
      pendingOpValues[last * PENDING_OP_STRIDE] += deltaPx.x
      pendingOpValues[last * PENDING_OP_STRIDE + 1] += deltaPx.y
    } else {
      val slot = appendPendingOp(OP_ORBIT)
      pendingOpValues[slot] = deltaPx.x
      pendingOpValues[slot + 1] = deltaPx.y
      pendingOpValues[slot + 2] = density
    }
    frameWakeupChannel.trySend(Unit)
  }

  fun enqueuePinchPan(
    zoomFactor: Float,
    panDelta: Offset,
    centroid: Offset,
    viewportSize: IntSize,
  ) {
    if (!zoomFactor.isFinite() || zoomFactor <= 0f) return
    val slot = appendPendingOp(OP_PINCH)
    pendingOpValues[slot] = zoomFactor
    pendingOpValues[slot + 1] = panDelta.x
    pendingOpValues[slot + 2] = panDelta.y
    pendingOpValues[slot + 3] = centroid.x
    pendingOpValues[slot + 4] = centroid.y
    pendingOpValues[slot + 5] = viewportSize.width.toFloat()
    pendingOpValues[slot + 6] = viewportSize.height.toFloat()
    frameWakeupChannel.trySend(Unit)
  }

  private fun appendPendingOp(type: Int): Int {
    if (pendingOpCount == pendingOpTypes.size) {
      val newCapacity = pendingOpTypes.size * 2
      pendingOpTypes = pendingOpTypes.copyOf(newCapacity)
      pendingOpValues = pendingOpValues.copyOf(newCapacity * PENDING_OP_STRIDE)
    }
    val index = pendingOpCount++
    pendingOpTypes[index] = type
    return index * PENDING_OP_STRIDE
  }

  /**
   * Applies every accumulated operation in received order, exactly as immediate
   * per-event application would have. Returns true when anything was applied.
   * Calling it with nothing pending is a no-op, so an idle frame costs nothing.
   */
  fun flushPendingCameraUpdates(): Boolean {
    if (pendingOpCount == 0) return false
    val count = pendingOpCount
    // Clear first: applying an operation never enqueues, and a re-entrant flush
    // from a state observer must not replay the same deltas twice.
    pendingOpCount = 0
    for (i in 0 until count) {
      val slot = i * PENDING_OP_STRIDE
      when (pendingOpTypes[i]) {
        OP_ORBIT ->
          applyOrbitDrag(
            deltaPx = Offset(pendingOpValues[slot], pendingOpValues[slot + 1]),
            density = pendingOpValues[slot + 2],
          )
        OP_PINCH ->
          applyPinchPan(
            zoomFactor = pendingOpValues[slot],
            panDelta = Offset(pendingOpValues[slot + 1], pendingOpValues[slot + 2]),
            centroid = Offset(pendingOpValues[slot + 3], pendingOpValues[slot + 4]),
            viewportSize =
              IntSize(pendingOpValues[slot + 5].toInt(), pendingOpValues[slot + 6].toInt()),
          )
      }
    }
    return true
  }

  fun clearPendingCameraUpdates() {
    pendingOpCount = 0
  }

  /**
   * Angular momentum after a flick (Marco 6D). Viscous exponential decay,
   * integrated analytically over real elapsed time:
   *
   * ```
   * v(t) = v0 * e^(-t/tau)
   * delta in a frame = v * tau * (1 - e^(-dt/tau))
   * ```
   *
   * Splitting the same interval at 60/90/120/144 Hz yields the same total
   * displacement (up to float error), the initial velocity is exactly the
   * gesture's angular velocity (no jump on release), and the total residual
   * travel is `v0 * tau`, which is what the parameters below calibrate.
   * Pitch settles faster and is capped lower: its range is only +/-26 deg
   * and the gesture is horizontal-dominant, so the vertical component is
   * secondary. Hitting the pitch clamp zeroes pitch velocity (no bounce, no
   * stored energy). Plain primitive fields: no allocation, no new cache.
   */
  private var inertiaYawVelDegPerSec: Float = 0f
  private var inertiaPitchVelDegPerSec: Float = 0f

  val isInertiaActive: Boolean
    get() = inertiaYawVelDegPerSec != 0f || inertiaPitchVelDegPerSec != 0f

  /** Diagnostic/test view of the current angular velocity, deg/s. */
  internal val inertiaVelocityDegPerSec: Offset
    get() = Offset(inertiaYawVelDegPerSec, inertiaPitchVelDegPerSec)

  /**
   * Automatic return to the canonical pose after manual interaction.
   * The hero arms it on a normal rotation release; if momentum is still
   * running the wait is only scheduled when [advanceInertia] observes the
   * natural end, so the 5 s rest always follows the complete inertia.
   * [autoReturnGeneration] is the token that makes stale wait callbacks
   * inert: every schedule, cancellation and return start advances it.
   * Plain primitive fields, no allocation or cache.
   */
  var autoReturnPhase by mutableStateOf(BookStage3dAutoReturnPhase.IDLE)
    private set

  var autoReturnGeneration by mutableIntStateOf(0)
    private set

  private var autoReturnPendingAfterInertia: Boolean = false
  private var autoReturnWaitRemainingMillis: Long = 0L
  private var autoReturnElapsedSeconds: Float = 0f
  private var autoReturnStartYawDeg: Float = DEFAULT_YAW_DEG
  private var autoReturnYawTravelDeg: Float = 0f
  private var autoReturnStartPitchDeg: Float = DEFAULT_PITCH_DEG

  /** Sign of the last manual/inertial yaw motion: -1, 0 or +1. */
  private var lastManualYawDirection: Int = 0

  val isAutoReturnActive: Boolean
    get() = autoReturnPhase == BookStage3dAutoReturnPhase.RETURNING

  internal val autoReturnWaitRemainingMillisForTest: Long
    get() = autoReturnWaitRemainingMillis

  /**
   * Arms the rest behavior for a normal manual release. With momentum
   * running this only records intent; the wait starts at the natural end
   * of inertia. Without momentum the wait starts immediately.
   */
  fun armAutoReturnAfterManualRelease() {
    if (isInertiaActive) {
      autoReturnPendingAfterInertia = true
    } else {
      scheduleAutoReturnWait()
    }
  }

  private fun scheduleAutoReturnWait() {
    autoReturnPendingAfterInertia = false
    if (isAtCanonicalPose()) {
      autoReturnPhase = BookStage3dAutoReturnPhase.IDLE
      autoReturnWaitRemainingMillis = 0L
      autoReturnGeneration += 1
      return
    }
    autoReturnWaitRemainingMillis = AUTO_RETURN_WAIT_MILLIS
    autoReturnPhase = BookStage3dAutoReturnPhase.WAITING
    autoReturnGeneration += 1
  }

  private fun isAtCanonicalPose(): Boolean {
    val yawDelta = ((DEFAULT_YAW_DEG - yawDeg + 540f) % 360f) - 180f
    return abs(yawDelta) < AUTO_RETURN_POSE_EPSILON_DEG &&
      abs(DEFAULT_PITCH_DEG - pitchDeg) < AUTO_RETURN_POSE_EPSILON_DEG
  }

  /**
   * Consumes foreground wait time for [generation]. The hero calls this
   * when a resumed wait segment ends (background, cancellation), so the
   * 5 s are foreground time only and never jump on return to foreground.
   * Stale generations are inert.
   */
  fun consumeAutoReturnWait(
    generation: Int,
    elapsedMillis: Long,
  ) {
    if (
      autoReturnPhase != BookStage3dAutoReturnPhase.WAITING ||
        generation != autoReturnGeneration ||
        elapsedMillis <= 0L
    ) {
      return
    }
    autoReturnWaitRemainingMillis =
      (autoReturnWaitRemainingMillis - elapsedMillis).coerceAtLeast(0L)
  }

  internal fun autoReturnWaitRemainingMillis(generation: Int): Long =
    if (
      autoReturnPhase == BookStage3dAutoReturnPhase.WAITING &&
        generation == autoReturnGeneration
    ) {
      autoReturnWaitRemainingMillis
    } else {
      0L
    }

  /**
   * Starts the 15 s return if [generation] is still the current wait and
   * its foreground time has fully elapsed. Captures the presented pose
   * and the trajectory exactly once.
   */
  fun beginAutoReturn(generation: Int): Boolean {
    if (
      autoReturnPhase != BookStage3dAutoReturnPhase.WAITING ||
        generation != autoReturnGeneration ||
        autoReturnWaitRemainingMillis > 0L
    ) {
      return false
    }
    autoReturnStartYawDeg = yawDeg
    autoReturnStartPitchDeg = pitchDeg
    autoReturnYawTravelDeg =
      autoReturnYawDeltaDeg(
        startYawDeg = yawDeg,
        targetYawDeg = DEFAULT_YAW_DEG,
        residualDirection = lastManualYawDirection,
      )
    autoReturnElapsedSeconds = 0f
    autoReturnPhase = BookStage3dAutoReturnPhase.RETURNING
    autoReturnGeneration += 1
    frameWakeupChannel.trySend(Unit)
    return true
  }

  /**
   * Advances the return by real foreground frame time. Quintic
   * smootherstep (6t^5 - 15t^4 + 10t^3) has zero velocity and zero
   * acceleration at both ends: discreet start, soft arrival, monotonic
   * pitch with no bounce. A long frame gap (background) pauses instead
   * of jumping, so the 15 s are active foreground time. Returns true
   * while the return remains active.
   */
  fun advanceAutoReturn(dtSeconds: Float): Boolean {
    if (autoReturnPhase != BookStage3dAutoReturnPhase.RETURNING) return false
    if (!dtSeconds.isFinite() || dtSeconds <= 0f) return true
    if (dtSeconds > INERTIA_MAX_FRAME_GAP_SECONDS) return true
    autoReturnElapsedSeconds += dtSeconds
    val t = (autoReturnElapsedSeconds / AUTO_RETURN_DURATION_SECONDS).coerceIn(0f, 1f)
    if (t >= 1f) {
      yawDeg = DEFAULT_YAW_DEG
      pitchDeg = DEFAULT_PITCH_DEG
      autoReturnPhase = BookStage3dAutoReturnPhase.IDLE
      autoReturnGeneration += 1
      return false
    }
    val eased = t * t * t * (t * (t * 6f - 15f) + 10f)
    yawDeg = normalizeStageAngleDeg(autoReturnStartYawDeg + autoReturnYawTravelDeg * eased)
    pitchDeg = autoReturnStartPitchDeg + (DEFAULT_PITCH_DEG - autoReturnStartPitchDeg) * eased
    return true
  }

  /**
   * User priority: cancels any pending wait or running return and
   * invalidates callbacks from the cancelled generation. The presented
   * pose is preserved exactly for manual control to continue from.
   */
  fun cancelAutoReturn() {
    if (
      autoReturnPhase == BookStage3dAutoReturnPhase.IDLE &&
        !autoReturnPendingAfterInertia
    ) {
      return
    }
    autoReturnPendingAfterInertia = false
    autoReturnWaitRemainingMillis = 0L
    autoReturnElapsedSeconds = 0f
    autoReturnPhase = BookStage3dAutoReturnPhase.IDLE
    autoReturnGeneration += 1
  }

  /**
   * Converts a linear finger velocity (px/s) to angular velocity (deg/s)
   * with exactly the orbit-drag mapping, zoom damping included, so the
   * book leaves the finger at the speed it had under it.
   */
  fun angularVelocityDegPerSec(
    velocityPxPerSec: Offset,
    density: Float,
  ): Offset {
    if (!velocityPxPerSec.x.isFinite() || !velocityPxPerSec.y.isFinite()) return Offset.Zero
    val safeDensity = density.coerceAtLeast(1f)
    val zoomDamping = 1f + (zoom - 1f).coerceAtLeast(0f) * 0.28f
    return Offset(
      x = -(velocityPxPerSec.x / safeDensity) * (ORBIT_YAW_DEG_PER_DP / zoomDamping),
      y = (velocityPxPerSec.y / safeDensity) * (ORBIT_PITCH_DEG_PER_DP / zoomDamping),
    )
  }

  /**
   * Starts momentum from an angular velocity. Axes below their minimum do
   * not start (residual travel would be a few degrees of autonomous drift);
   * axes above their cap are clamped so an extreme flick cannot spin the
   * book through a full turn on its own. Wakes the frame loop.
   */
  fun startInertia(
    yawVelDegPerSec: Float,
    pitchVelDegPerSec: Float,
  ) {
    inertiaYawVelDegPerSec =
      if (yawVelDegPerSec.isFinite() && abs(yawVelDegPerSec) >= INERTIA_YAW_MIN_START_DEG_PER_SEC) {
        yawVelDegPerSec.coerceIn(-INERTIA_YAW_MAX_DEG_PER_SEC, INERTIA_YAW_MAX_DEG_PER_SEC)
      } else {
        0f
      }
    inertiaPitchVelDegPerSec =
      if (
        pitchVelDegPerSec.isFinite() &&
          abs(pitchVelDegPerSec) >= INERTIA_PITCH_MIN_START_DEG_PER_SEC
      ) {
        pitchVelDegPerSec.coerceIn(
          -INERTIA_PITCH_MAX_DEG_PER_SEC,
          INERTIA_PITCH_MAX_DEG_PER_SEC,
        )
      } else {
        0f
      }
    if (inertiaYawVelDegPerSec != 0f) {
      lastManualYawDirection = if (inertiaYawVelDegPerSec > 0f) 1 else -1
    }
    if (isInertiaActive) frameWakeupChannel.trySend(Unit)
  }

  private fun zeroInertiaVelocity() {
    inertiaYawVelDegPerSec = 0f
    inertiaPitchVelDegPerSec = 0f
  }

  /**
   * Immediate brake: velocity dies, pose is preserved exactly. This is
   * also the user-priority path (new touch, back capture, edition
   * change, dispose), so it cancels any armed wait or running return.
   */
  fun stopInertia() {
    zeroInertiaVelocity()
    cancelAutoReturn()
  }

  private fun onInertiaFinishedNaturally() {
    if (autoReturnPendingAfterInertia) {
      scheduleAutoReturnWait()
    }
  }

  /**
   * Advances momentum by [dtSeconds] of real elapsed time. Returns true
   * while motion remains. A non-positive or non-finite dt is a no-op; a gap
   * longer than [INERTIA_MAX_FRAME_GAP_SECONDS] (background return, long
   * stall) cancels instead of integrating a jump: the book stays exactly
   * where it was presented. Axes stop below their velocity threshold by
   * zeroing velocity only, never by correcting the pose, so there is no
   * snap at rest and no imperceptible residual consuming frames.
   */
  fun advanceInertia(dtSeconds: Float): Boolean {
    if (!isInertiaActive) return false
    if (!dtSeconds.isFinite() || dtSeconds <= 0f) return true
    if (dtSeconds > INERTIA_MAX_FRAME_GAP_SECONDS) {
      // Background gap: momentum ends without a jump. An armed rest wait
      // is scheduled now and only counts foreground time in the hero.
      zeroInertiaVelocity()
      onInertiaFinishedNaturally()
      return false
    }
    if (inertiaYawVelDegPerSec != 0f) {
      val decay = exp(-dtSeconds / INERTIA_YAW_TAU_SECONDS)
      val deltaDeg = inertiaYawVelDegPerSec * INERTIA_YAW_TAU_SECONDS * (1f - decay)
      yawDeg = normalizeStageAngleDeg(yawDeg + deltaDeg)
      inertiaYawVelDegPerSec *= decay
      if (abs(inertiaYawVelDegPerSec) < INERTIA_YAW_STOP_DEG_PER_SEC) {
        inertiaYawVelDegPerSec = 0f
      }
    }
    if (inertiaPitchVelDegPerSec != 0f) {
      val decay = exp(-dtSeconds / INERTIA_PITCH_TAU_SECONDS)
      val deltaDeg = inertiaPitchVelDegPerSec * INERTIA_PITCH_TAU_SECONDS * (1f - decay)
      val unclamped = pitchDeg + deltaDeg
      pitchDeg =
        unclamped.coerceIn(BookStage3dPose.MIN_PITCH_DEG, BookStage3dPose.MAX_PITCH_DEG)
      inertiaPitchVelDegPerSec *= decay
      if (
        pitchDeg != unclamped ||
          abs(inertiaPitchVelDegPerSec) < INERTIA_PITCH_STOP_DEG_PER_SEC
      ) {
        // Clamp hit: no bounce and no stored energy pushing against the
        // limit. Threshold stop: same zero-velocity-only rule as yaw.
        inertiaPitchVelDegPerSec = 0f
      }
    }
    if (!isInertiaActive) onInertiaFinishedNaturally()
    return isInertiaActive
  }

  fun applyOrbitDrag(
    deltaPx: Offset,
    density: Float,
  ) {
    if (!deltaPx.x.isFinite() || !deltaPx.y.isFinite()) return
    val safeDensity = density.coerceAtLeast(1f)
    val zoomDamping = 1f + (zoom - 1f).coerceAtLeast(0f) * 0.28f
    val dxDp = deltaPx.x / safeDensity
    val dyDp = deltaPx.y / safeDensity

    val yawDeltaDeg = -dxDp * (ORBIT_YAW_DEG_PER_DP / zoomDamping)
    if (abs(yawDeltaDeg) > AUTO_RETURN_POSE_EPSILON_DEG) {
      lastManualYawDirection = if (yawDeltaDeg > 0f) 1 else -1
    }
    yawDeg = normalizeStageAngleDeg(yawDeg + yawDeltaDeg)
    pitchDeg =
      (pitchDeg + dyDp * (ORBIT_PITCH_DEG_PER_DP / zoomDamping)).coerceIn(
        BookStage3dPose.MIN_PITCH_DEG,
        BookStage3dPose.MAX_PITCH_DEG,
      )
  }

  fun applyPinchPan(
    zoomFactor: Float,
    panDelta: Offset,
    centroid: Offset,
    viewportSize: IntSize,
  ) {
    if (!zoomFactor.isFinite() || zoomFactor <= 0f) return
    val safePanDeltaX = if (panDelta.x.isFinite()) panDelta.x else 0f
    val safePanDeltaY = if (panDelta.y.isFinite()) panDelta.y else 0f

    val oldZoom = zoom
    val newZoom = (oldZoom * zoomFactor).coerceIn(MIN_ZOOM, MAX_ZOOM)
    val ratio = newZoom / oldZoom.coerceAtLeast(0.01f)

    val vpW = viewportSize.width.toFloat().coerceAtLeast(1f)
    val vpH = viewportSize.height.toFloat().coerceAtLeast(1f)
    val pivotX = vpW * 0.5f
    val pivotY = vpH * 0.47f
    val cRelX = (if (centroid.x.isFinite()) centroid.x else pivotX) - pivotX
    val cRelY = (if (centroid.y.isFinite()) centroid.y else pivotY) - pivotY

    val rawPanX = cRelX + safePanDeltaX - (cRelX - panX) * ratio
    val rawPanY = cRelY + safePanDeltaY - (cRelY - panY) * ratio

    val panEnvelope =
      ((newZoom - 0.95f) / 0.55f).coerceIn(0f, 1f) * 0.18f +
        (newZoom - 1f).coerceAtLeast(0f) * 0.38f
    val maxPanX = vpW * panEnvelope
    val maxPanY = vpH * panEnvelope

    zoom = newZoom
    panX = rawPanX.coerceIn(-maxPanX, maxPanX)
    panY = rawPanY.coerceIn(-maxPanY, maxPanY)
  }

  fun snapReset() {
    stopInertia()
    clearPendingCameraUpdates()
    yawDeg = DEFAULT_YAW_DEG
    pitchDeg = DEFAULT_PITCH_DEG
    zoom = DEFAULT_ZOOM
    panX = 0f
    panY = 0f
  }

  suspend fun reset(reduceMotion: Boolean) {
    // Any not-yet-flushed touch delta belongs to the pre-reset pose; the screen
    // flushes before triggering reset, and clearing here keeps a stale delta
    // from landing on top of the reset animation.
    stopInertia()
    clearPendingCameraUpdates()
    if (reduceMotion) {
      snapReset()
      return
    }
    val startYaw = yawDeg
    val startPitch = pitchDeg
    val startZoom = zoom
    val startPanX = panX
    val startPanY = panY
    val shortestYawDelta = ((DEFAULT_YAW_DEG - startYaw + 540f) % 360f) - 180f

    if (
      kotlin.math.abs(shortestYawDelta) < 0.2f &&
        kotlin.math.abs(DEFAULT_PITCH_DEG - startPitch) < 0.2f &&
        kotlin.math.abs(DEFAULT_ZOOM - startZoom) < 0.005f &&
        kotlin.math.abs(startPanX) < 0.5f &&
        kotlin.math.abs(startPanY) < 0.5f
    ) {
      snapReset()
      return
    }

    val progress = Animatable(0f)
    progress.animateTo(
      targetValue = 1f,
      animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
    ) {
      val t = value
      yawDeg = normalizeStageAngleDeg(startYaw + shortestYawDelta * t)
      pitchDeg = startPitch + (DEFAULT_PITCH_DEG - startPitch) * t
      zoom = startZoom + (DEFAULT_ZOOM - startZoom) * t
      panX = startPanX * (1f - t)
      panY = startPanY * (1f - t)
    }
    snapReset()
  }

  companion object {
    val DEFAULT_YAW_DEG: Float = normalizeStageAngleDeg(BookStage3dPose.DEFAULT_YAW_DEG)
    const val DEFAULT_PITCH_DEG: Float = BookStage3dPose.DEFAULT_PITCH_DEG
    const val DEFAULT_ZOOM: Float = 1.0f
    const val MIN_ZOOM: Float = 0.65f
    const val MAX_ZOOM: Float = 4.0f
    private const val ORBIT_YAW_DEG_PER_DP: Float = 0.72f
    private const val ORBIT_PITCH_DEG_PER_DP: Float = 0.28f
    private const val OP_ORBIT: Int = 0
    private const val OP_PINCH: Int = 1
    private const val PENDING_OP_STRIDE: Int = 7
    private const val INITIAL_PENDING_CAPACITY: Int = 16

    // Inertia parameters. Residual travel is v0 * tau and time to the
    // stop threshold is tau * ln(v0 / stop): at the unchanged 540 deg/s
    // cap, yaw tau 0.24 -> 0.40 s takes a strong flick from ~130 deg /
    // ~0.96 s to ~216 deg / ~1.68 s, and a moderate 300 deg/s release
    // from 72 deg to 120 deg, preserving the gesture-speed relation
    // without completing a turn alone. Pitch tau 0.16 -> 0.24 s takes
    // the capped residual from 12 deg to 18 deg inside its +/-26 deg
    // range. Stop thresholds drop slightly so the longer tail settles
    // instead of cutting; discarded tail stays ~3 deg of yaw.
    internal const val INERTIA_YAW_TAU_SECONDS: Float = 0.40f
    internal const val INERTIA_YAW_MAX_DEG_PER_SEC: Float = 540f
    internal const val INERTIA_YAW_MIN_START_DEG_PER_SEC: Float = 45f
    internal const val INERTIA_YAW_STOP_DEG_PER_SEC: Float = 8f
    internal const val INERTIA_PITCH_TAU_SECONDS: Float = 0.24f
    internal const val INERTIA_PITCH_MAX_DEG_PER_SEC: Float = 75f
    internal const val INERTIA_PITCH_MIN_START_DEG_PER_SEC: Float = 25f
    internal const val INERTIA_PITCH_STOP_DEG_PER_SEC: Float = 6f
    internal const val INERTIA_MAX_FRAME_GAP_SECONDS: Float = 0.25f

    internal const val AUTO_RETURN_WAIT_MILLIS: Long = 5_000L
    internal const val AUTO_RETURN_DURATION_SECONDS: Float = 15f
    private const val AUTO_RETURN_POSE_EPSILON_DEG: Float = 0.2f

    /**
     * Yaw trajectory for the automatic return. The shortest path is the
     * default, but when it would reverse a substantial residual
     * direction (more than 60 deg against the motion the user just
     * imparted) the book instead continues in that direction the long
     * way around, so the return never reads as an unexpected inversion.
     * A small overshoot past canonical still settles back the short way.
     */
    internal fun autoReturnYawDeltaDeg(
      startYawDeg: Float,
      targetYawDeg: Float,
      residualDirection: Int,
    ): Float {
      val shortest = ((targetYawDeg - startYawDeg + 540f) % 360f) - 180f
      if (residualDirection == 0 || shortest == 0f) return shortest
      val reversesResidual = (shortest > 0f) != (residualDirection > 0)
      return if (reversesResidual && abs(shortest) > 60f) {
        shortest + residualDirection * 360f
      } else {
        shortest
      }
    }
  }
}

@Composable
fun rememberBookStage3dCameraState(): BookStage3dCameraState =
  remember { BookStage3dCameraState() }
