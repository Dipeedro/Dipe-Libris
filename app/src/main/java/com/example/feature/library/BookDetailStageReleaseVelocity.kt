package com.example.feature.library

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlin.math.abs
import kotlin.math.sign

/**
 * Marco 6D.1: release-velocity estimation for hero inertia, with a
 * consistency gate between the tracker's fitted velocity and the finger's
 * actual recent displacement.
 *
 * The Compose [VelocityTracker] fits a parabola over roughly the last
 * 100 ms. When the finger brakes hard to a near stop and rests for a short
 * plateau before lifting, that parabola's derivative extrapolates past
 * zero and reports velocity opposite to the gesture's real movement,
 * which used to launch momentum backwards (audit: up to ~28 deg of
 * contrary travel). The exponential integrator and its parameters were
 * correct; only this estimate was not.
 *
 * The gate is per axis and purely relative to the gesture itself: a
 * fitted velocity is accepted only when the net displacement over a
 * recent window (50 ms, with a 20 ms tail as the reference for a genuine
 * reversal whose wide-window net still points the old way) has the same
 * sign and clears a small deadband, and its magnitude is capped at a
 * multiple of the recent average velocity. Both directions are equally
 * valid; nothing here discards a sign, it discards disagreement with
 * where the finger actually went. A clean flick, including a deliberate
 * reversal before release, agrees with its recent displacement and
 * passes through unchanged.
 *
 * Sample hygiene: exact-duplicate positions are never fed (they carry no
 * positional information and a duplicated release sample at a later
 * timestamp bends the parabola further past zero), out-of-order samples
 * are dropped, and historical samples are fed with their real
 * timestamps by the caller. Stillness before release is still accounted
 * for, because the gate's displacement windows end at the release time
 * and position even when the release sample itself is a duplicate.
 *
 * All methods must be called from the main thread (pointer input).
 */
internal class BookDetailStageReleaseVelocityTracker {
  private val velocityTracker = VelocityTracker()

  // Ring of recently fed samples, oldest at ringHead. Primitive arrays:
  // no allocation per sample, and 128 entries cover the gate windows even
  // with historical-sample bursts.
  private val sampleTimesMillis = LongArray(RING_CAPACITY)
  private val sampleX = FloatArray(RING_CAPACITY)
  private val sampleY = FloatArray(RING_CAPACITY)
  private var ringHead: Int = 0
  private var ringSize: Int = 0

  private var lastFedUptimeMillis: Long = Long.MIN_VALUE
  private var lastFedPosition: Offset? = null

  /** Diagnostic/test view: samples actually fed after duplicate filtering. */
  internal var fedSampleCount: Int = 0
    private set

  /**
   * Feeds one real sample (down, move, historical or release). Duplicate
   * positions and out-of-order timestamps are ignored, so the history
   * only ever contains positions the finger really occupied, each once,
   * with its real timestamp.
   */
  fun addSample(
    uptimeMillis: Long,
    position: Offset,
  ) {
    if (!position.x.isFinite() || !position.y.isFinite()) return
    if (uptimeMillis < lastFedUptimeMillis) return
    if (position == lastFedPosition) return
    velocityTracker.addPosition(uptimeMillis, position)
    val slot =
      if (ringSize < RING_CAPACITY) {
        val index = (ringHead + ringSize) % RING_CAPACITY
        ringSize++
        index
      } else {
        val index = ringHead
        ringHead = (ringHead + 1) % RING_CAPACITY
        index
      }
    sampleTimesMillis[slot] = uptimeMillis
    sampleX[slot] = position.x
    sampleY[slot] = position.y
    lastFedUptimeMillis = uptimeMillis
    lastFedPosition = position
    fedSampleCount++
  }

  /**
   * Validated release velocity in px/s. A release position that really
   * moved since the last sample is fed as the final real sample; a
   * release at the same position adds nothing to the fit, so ACTION_UP
   * cannot alter the estimate by itself. Each axis is then gated
   * against the gesture's recent net displacement on that axis.
   */
  fun releaseVelocityPxPerSec(
    releaseUptimeMillis: Long,
    releasePosition: Offset,
    density: Float,
  ): Offset {
    addSample(releaseUptimeMillis, releasePosition)
    val raw = velocityTracker.calculateVelocity()
    val deadbandPx = DEADBAND_DP * density.coerceAtLeast(1f)
    return Offset(
      x =
        validatedAxisVelocityPxPerSec(
          rawVelocityPxPerSec = raw.x,
          endUptimeMillis = releaseUptimeMillis,
          endPositionPx = releasePosition.x,
          xAxis = true,
          deadbandPx = deadbandPx,
        ),
      y =
        validatedAxisVelocityPxPerSec(
          rawVelocityPxPerSec = raw.y,
          endUptimeMillis = releaseUptimeMillis,
          endPositionPx = releasePosition.y,
          xAxis = false,
          deadbandPx = deadbandPx,
        ),
    )
  }

  /** Ends the gesture: fitted history and ring are cleared together. */
  fun reset() {
    velocityTracker.resetTracking()
    ringHead = 0
    ringSize = 0
    lastFedUptimeMillis = Long.MIN_VALUE
    lastFedPosition = null
    fedSampleCount = 0
  }

  private fun validatedAxisVelocityPxPerSec(
    rawVelocityPxPerSec: Float,
    endUptimeMillis: Long,
    endPositionPx: Float,
    xAxis: Boolean,
    deadbandPx: Float,
  ): Float {
    if (!rawVelocityPxPerSec.isFinite() || rawVelocityPxPerSec == 0f) return 0f
    // A reference window validates the fitted velocity when the finger's
    // net displacement over it points the same way and is more than
    // jitter. The wide window is the primary reference; the short tail
    // additionally validates a genuine reversal, whose wide-window net
    // can still point the old way (or balance to zero) while the finger
    // is unambiguously travelling the new way at release. A braking
    // plateau validates nothing: its tail net is ~zero and its wide net
    // points against the extrapolated derivative.
    var fastestMatchingAveragePxPerSec = 0f
    for (windowMillis in GATE_WINDOWS_MILLIS) {
      val net = netDisplacement(endUptimeMillis, endPositionPx, xAxis, windowMillis)
      if (
        net.spanMillis > 0L &&
          abs(net.px) >= deadbandPx &&
          net.px.sign == rawVelocityPxPerSec.sign
      ) {
        val averagePxPerSec = abs(net.px) * 1_000f / net.spanMillis
        if (averagePxPerSec > fastestMatchingAveragePxPerSec) {
          fastestMatchingAveragePxPerSec = averagePxPerSec
        }
      }
    }
    if (fastestMatchingAveragePxPerSec == 0f) return 0f
    // Magnitude cap: under constant acceleration the release velocity is
    // twice the window average, so 3x the fastest matching recent
    // average leaves clean and snapping flicks untouched while bounding
    // parabola extrapolation that agrees in sign but not in scale.
    val capPxPerSec = fastestMatchingAveragePxPerSec * MAX_VELOCITY_TO_RECENT_AVERAGE_RATIO
    return rawVelocityPxPerSec.coerceIn(-capPxPerSec, capPxPerSec)
  }

  /**
   * Net displacement on one axis over the [windowMillis] ending at the
   * release point, linearly interpolating the position at the window
   * start between the bracketing real samples. When the gesture is
   * younger than the window, the span is the gesture's real age inside
   * it. The release point is the endpoint even when its sample was a
   * filtered duplicate, so a held-still finger nets ~zero.
   */
  private fun netDisplacement(
    endUptimeMillis: Long,
    endPositionPx: Float,
    xAxis: Boolean,
    windowMillis: Long,
  ): NetDisplacement {
    val windowStartMillis = endUptimeMillis - windowMillis
    var previousTimeMillis = Long.MIN_VALUE
    var previousPositionPx = 0f
    var startPositionPx: Float? = null
    var effectiveStartMillis = endUptimeMillis
    // Walk fed samples in chronological order, then the release point as
    // the final point (it may be later than the last fed sample when the
    // release position duplicated it, or equal when it was fed).
    for (index in 0..ringSize) {
      val isEndpoint = index == ringSize
      val timeMillis: Long
      val positionPx: Float
      if (isEndpoint) {
        if (ringSize > 0 && previousTimeMillis >= endUptimeMillis) break
        timeMillis = endUptimeMillis
        positionPx = endPositionPx
      } else {
        val slot = (ringHead + index) % RING_CAPACITY
        timeMillis = sampleTimesMillis[slot]
        if (timeMillis > endUptimeMillis) break
        positionPx = if (xAxis) sampleX[slot] else sampleY[slot]
      }
      if (startPositionPx == null) {
        when {
          timeMillis >= windowStartMillis -> {
            // First point inside the window. Interpolate against the
            // previous point when one exists before the window start;
            // otherwise the gesture began inside the window and this
            // point is the honest start.
            if (previousTimeMillis != Long.MIN_VALUE && timeMillis > previousTimeMillis) {
              val fraction =
                (windowStartMillis - previousTimeMillis).toFloat() /
                  (timeMillis - previousTimeMillis).toFloat()
              startPositionPx =
                previousPositionPx + (positionPx - previousPositionPx) * fraction
              effectiveStartMillis = windowStartMillis
            } else {
              startPositionPx = positionPx
              effectiveStartMillis = timeMillis
            }
          }
          else -> {
            previousTimeMillis = timeMillis
            previousPositionPx = positionPx
          }
        }
      }
    }
    val start = startPositionPx ?: return NetDisplacement(px = 0f, spanMillis = 0L)
    return NetDisplacement(
      px = endPositionPx - start,
      spanMillis = endUptimeMillis - effectiveStartMillis,
    )
  }

  private class NetDisplacement(
    val px: Float,
    val spanMillis: Long,
  )

  private companion object {
    const val RING_CAPACITY: Int = 128

    // Recent-displacement references for the consistency gate: a 50 ms
    // window (inside the tracker's ~100 ms fit horizon, long enough to
    // span a braking plateau) and a 20 ms tail that recognizes a genuine
    // reversal already travelling the new way at release.
    val GATE_WINDOWS_MILLIS: LongArray = longArrayOf(50L, 20L)

    // Net displacement below this is jitter/stillness, not travel: it
    // validates no momentum in either direction. At typical densities
    // this is a few px, far below any flick that could start inertia.
    const val DEADBAND_DP: Float = 1.5f

    const val MAX_VELOCITY_TO_RECENT_AVERAGE_RATIO: Float = 3f
  }
}
