package com.example.feature.library

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.util.VelocityTracker
import com.example.core.designsystem.components.BookStage3dCameraState
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Marco 6D.1: the release-velocity consistency gate. The tracker's
 * parabola fit extrapolates past zero when the finger brakes to a near
 * stop before lifting, inventing momentum opposite to the gesture. These
 * tests pin the gate against synthetic finger streams: clean flicks in
 * both directions pass through, braking/plateau profiles produce no
 * contrary momentum, a genuine reversal still works, and the strong
 * flick keeps its Marco 6D residual travel.
 */
class BookDetailStageReleaseVelocityTest {
  private val density = 2.75f

  /** Feeds [samples] as moves, then releases at ([releaseMillis], [releasePosition]). */
  private fun releaseVelocity(
    samples: List<Pair<Long, Offset>>,
    releaseMillis: Long,
    releasePosition: Offset,
    density: Float = this.density,
  ): Offset {
    val tracker = BookDetailStageReleaseVelocityTracker()
    for ((timeMillis, position) in samples) tracker.addSample(timeMillis, position)
    return tracker.releaseVelocityPxPerSec(releaseMillis, releasePosition, density)
  }

  /** Constant-velocity stream; release continues the same motion one step later. */
  private fun constantVelocityRelease(
    velocityPxPerSec: Offset,
    durationMillis: Long = 96L,
    stepMillis: Long = 8L,
  ): Offset {
    val origin = Offset(500f, 500f)
    val samples =
      (0L..durationMillis step stepMillis).map { timeMillis ->
        timeMillis to
          origin +
            Offset(
              velocityPxPerSec.x * timeMillis / 1_000f,
              velocityPxPerSec.y * timeMillis / 1_000f,
            )
      }
    val releaseMillis = durationMillis + stepMillis
    val releasePosition =
      origin +
        Offset(
          velocityPxPerSec.x * releaseMillis / 1_000f,
          velocityPxPerSec.y * releaseMillis / 1_000f,
        )
    return releaseVelocity(samples, releaseMillis, releasePosition)
  }

  /**
   * Hard braking profile: ease-out cubic travel of [distancePx] over
   * [durationMillis], ending at rest. This is the shape whose parabola
   * fit overshoots past zero.
   */
  private fun brakingSamples(
    distancePx: Float = 320f,
    durationMillis: Long = 130L,
    stepMillis: Long = 8L,
    yAxis: Boolean = false,
  ): List<Pair<Long, Offset>> {
    val samples = mutableListOf<Pair<Long, Offset>>()
    var timeMillis = 0L
    while (timeMillis < durationMillis) {
      val u = timeMillis.toFloat() / durationMillis
      val travelled = distancePx * (1f - (1f - u) * (1f - u) * (1f - u))
      samples +=
        timeMillis to
          if (yAxis) Offset(500f, 500f + travelled) else Offset(500f + travelled, 500f)
      timeMillis += stepMillis
    }
    samples +=
      durationMillis to
        if (yAxis) Offset(500f, 500f + distancePx) else Offset(500f + distancePx, 500f)
    return samples
  }

  /** Total yaw travel (unwrapped) the validated velocity produces in the camera. */
  private fun residualYawTravelDeg(
    validatedPxPerSec: Offset,
    startYawDeg: Float = 0f,
    density: Float = this.density,
  ): Pair<Float, Float> {
    val camera = BookStage3dCameraState(initialYawDeg = startYawDeg, initialPitchDeg = 0f)
    val angular = camera.angularVelocityDegPerSec(validatedPxPerSec, density)
    camera.startInertia(yawVelDegPerSec = angular.x, pitchVelDegPerSec = angular.y)
    var travelDeg = 0f
    var previousYawDeg = camera.yawDeg
    var guard = 0
    while (camera.isInertiaActive && guard++ < 2_000) {
      camera.advanceInertia(1f / 120f)
      var deltaDeg = camera.yawDeg - previousYawDeg
      if (deltaDeg > 180f) deltaDeg -= 360f
      if (deltaDeg < -180f) deltaDeg += 360f
      travelDeg += deltaDeg
      previousYawDeg = camera.yawDeg
    }
    return travelDeg to camera.yawDeg
  }

  @Test
  fun cleanPositiveFlickPassesThroughUnchanged() {
    val validated = constantVelocityRelease(Offset(1_200f, 0f))
    assertEquals(1_200f, validated.x, 60f)
    assertEquals(0f, validated.y, 1f)
  }

  @Test
  fun cleanNegativeFlickPassesThroughUnchanged() {
    // The gate is consistency with the gesture, never a sign rule: a
    // leftward flick keeps its full negative velocity.
    val validated = constantVelocityRelease(Offset(-1_200f, 0f))
    assertEquals(-1_200f, validated.x, 60f)
    assertEquals(0f, validated.y, 1f)
  }

  @Test
  fun decelerationToNearZeroNeverInverts() {
    // Linear braking from 1800 px/s to a 60 px/s creep, released while
    // still creeping forward: no contrary momentum, and what remains is
    // below the camera's minimum start velocity.
    val samples =
      (0L..120L step 8L).map { timeMillis ->
        val t = timeMillis / 1_000f
        val deceleration = (1_800f - 60f) / 0.12f
        timeMillis to Offset(500f + 1_800f * t - 0.5f * deceleration * t * t, 500f)
      }
    val validated = releaseVelocity(samples, 120L, samples.last().second)
    assertTrue("validated ${validated.x} inverted", validated.x >= 0f)
    assertTrue("validated ${validated.x} too large", validated.x <= 180f)
    val (travelDeg, _) = residualYawTravelDeg(validated)
    assertEquals(0f, travelDeg, 0.001f)

    // Hard ease-out braking released exactly at rest, no plateau: the
    // raw fit already points backwards here, the gate must not.
    val braking = brakingSamples()
    val brakingValidated = releaseVelocity(braking, 130L, braking.last().second)
    assertTrue("braking validated ${brakingValidated.x} inverted", brakingValidated.x >= 0f)
  }

  @Test
  fun plateau25msProducesNoContraryMomentum() {
    val samples = brakingSamples()
    val restPosition = samples.last().second
    // Finger rests 25 ms (duplicate-position move samples included, as a
    // real device may deliver) before lifting at the same position.
    val withPlateau = samples + listOf(138L to restPosition, 146L to restPosition)
    val validated = releaseVelocity(withPlateau, 155L, restPosition)
    assertEquals(0f, validated.x, 0.001f)
    val (travelDeg, _) = residualYawTravelDeg(validated)
    assertEquals(0f, travelDeg, 0.001f)
  }

  @Test
  fun variedPlateausNeverProduceContraryMomentum() {
    val samples = brakingSamples()
    val restPosition = samples.last().second
    for (plateauMillis in listOf(8L, 16L, 25L, 40L, 70L)) {
      val validated = releaseVelocity(samples, 130L + plateauMillis, restPosition)
      assertTrue(
        "plateau ${plateauMillis}ms validated ${validated.x} inverted",
        validated.x >= 0f,
      )
      if (plateauMillis >= 25L) {
        assertEquals("plateau ${plateauMillis}ms", 0f, validated.x, 0.001f)
      }
    }
  }

  @Test
  fun releaseAtSamePositionDoesNotAlterEstimate() {
    // Same gesture twice; the second tracker is additionally fed
    // duplicate-position samples during the hold and at release. The
    // estimate and the fed-sample count must be identical: ACTION_UP at
    // an unchanged position cannot bend the fit.
    val samples =
      (0L..96L step 8L).map { timeMillis ->
        timeMillis to Offset(500f + 1_200f * timeMillis / 1_000f, 500f)
      }
    val lastPosition = samples.last().second

    val plain = BookDetailStageReleaseVelocityTracker()
    for ((timeMillis, position) in samples) plain.addSample(timeMillis, position)
    val plainCountBeforeRelease = plain.fedSampleCount
    val plainVelocity = plain.releaseVelocityPxPerSec(112L, lastPosition, density)
    assertEquals(plainCountBeforeRelease, plain.fedSampleCount)

    val duplicated = BookDetailStageReleaseVelocityTracker()
    for ((timeMillis, position) in samples) duplicated.addSample(timeMillis, position)
    duplicated.addSample(104L, lastPosition)
    duplicated.addSample(108L, lastPosition)
    val duplicatedVelocity = duplicated.releaseVelocityPxPerSec(112L, lastPosition, density)

    assertEquals(plain.fedSampleCount, duplicated.fedSampleCount)
    assertEquals(plainVelocity.x, duplicatedVelocity.x, 0.001f)
    assertEquals(plainVelocity.y, duplicatedVelocity.y, 0.001f)
    assertTrue("clean flick lost: ${plainVelocity.x}", plainVelocity.x > 1_000f)
  }

  @Test
  fun irregularTimestampsUseRealTimes() {
    // Constant 1000 px/s sampled at irregular real timestamps, including
    // a historical-style burst; the estimate follows the real times.
    val timesMillis = listOf(0L, 3L, 11L, 12L, 13L, 27L, 31L, 47L, 52L, 68L, 71L, 89L, 96L)
    val samples = timesMillis.map { timeMillis ->
      timeMillis to Offset(500f + timeMillis.toFloat(), 500f)
    }
    val validated = releaseVelocity(samples, 104L, Offset(604f, 500f))
    assertEquals(1_000f, validated.x, 50f)
  }

  @Test
  fun intentionalReversalBeforeReleaseKeepsNewDirection() {
    // Fast right, then fast left for 64 ms, released moving left.
    val samples = mutableListOf<Pair<Long, Offset>>()
    var timeMillis = 0L
    var x = 500f
    samples += timeMillis to Offset(x, 500f)
    repeat(12) {
      timeMillis += 8L
      x += 1_200f * 0.008f
      samples += timeMillis to Offset(x, 500f)
    }
    repeat(8) {
      timeMillis += 8L
      x -= 1_200f * 0.008f
      samples += timeMillis to Offset(x, 500f)
    }
    val validated =
      releaseVelocity(samples, timeMillis + 8L, Offset(x - 1_200f * 0.008f, 500f))
    assertTrue("reversal validated ${validated.x}", validated.x < -600f)
    assertTrue("reversal overshoot ${validated.x}", validated.x >= -3_600f)

    // Balanced reversal: the 50 ms net displacement cancels to ~zero
    // (25 ms right, 25 ms left at the same speed); the 20 ms tail still
    // proves the finger is travelling left at release.
    val balanced = mutableListOf<Pair<Long, Offset>>()
    var balancedTime = 0L
    var balancedX = 500f
    balanced += balancedTime to Offset(balancedX, 500f)
    repeat(25) {
      balancedTime += 5L
      balancedX += 1_200f * 0.005f
      balanced += balancedTime to Offset(balancedX, 500f)
    }
    repeat(4) {
      balancedTime += 5L
      balancedX -= 1_200f * 0.005f
      balanced += balancedTime to Offset(balancedX, 500f)
    }
    val balancedValidated =
      releaseVelocity(
        balanced,
        balancedTime + 5L,
        Offset(balancedX - 1_200f * 0.005f, 500f),
      )
    assertTrue("balanced reversal validated ${balancedValidated.x}", balancedValidated.x < -300f)
  }

  @Test
  fun shortGestureNearZeroProducesNoGhostMomentum() {
    // 6 px of travel over 40 ms: below any honest flick.
    val slow =
      listOf(
        0L to Offset(500f, 500f),
        16L to Offset(503f, 501f),
        32L to Offset(505f, 501f),
        40L to Offset(506f, 502f),
      )
    val slowValidated = releaseVelocity(slow, 48L, Offset(506f, 502f))
    val (slowTravelDeg, _) = residualYawTravelDeg(slowValidated)
    assertEquals(0f, slowTravelDeg, 0.001f)

    // Sub-deadband jitter around a point validates nothing either way.
    val jitter =
      listOf(
        0L to Offset(500f, 500f),
        10L to Offset(502f, 499f),
        20L to Offset(499f, 501f),
        30L to Offset(501f, 500f),
        40L to Offset(500f, 500f),
      )
    val jitterValidated = releaseVelocity(jitter, 48L, Offset(500f, 500f))
    assertEquals(0f, jitterValidated.x, 0.001f)
    assertEquals(0f, jitterValidated.y, 0.001f)
  }

  @Test
  fun strongFlickKeepsExpectedResidualTravel() {
    // Stronger inertia calibration: a strong flick reaches the 540
    // deg/s yaw cap and travels ~213 deg of residual (v0 * tau 0.40
    // minus the discarded sub-threshold tail). The gate must not clip it.
    val validated = constantVelocityRelease(Offset(2_200f, 0f))
    assertEquals(2_200f, validated.x, 110f)
    val (travelDeg, _) = residualYawTravelDeg(validated)
    assertTrue("residual travel $travelDeg deg", abs(travelDeg) in 200f..220f)
  }

  @Test
  fun strongFlickCrosses360Continuously() {
    // Leftward flick (positive yaw) starting at 350 deg wraps through
    // 360 with the same total travel, no pose jump at the seam.
    val validated = constantVelocityRelease(Offset(-2_200f, 0f))
    val (travelDeg, finalYawDeg) = residualYawTravelDeg(validated, startYawDeg = 350f)
    assertTrue("travel $travelDeg deg", travelDeg in 200f..220f)
    assertTrue("final yaw $finalYawDeg deg", finalYawDeg in 195f..210f)
  }

  @Test
  fun yawAndPitchGatedIndependently() {
    // Clean horizontal flick, vertical braking plateau: yaw velocity
    // survives whole, pitch validates to zero.
    val horizontal = brakingSamples(yAxis = true)
    val restY = horizontal.last().second.y
    val diagonalSamples =
      horizontal.map { (timeMillis, position) ->
        timeMillis to Offset(500f + 1_200f * timeMillis / 1_000f, position.y)
      }
    val diagonalValidated =
      releaseVelocity(
        diagonalSamples,
        155L,
        Offset(500f + 1_200f * 0.155f, restY),
      )
    assertTrue("yaw axis validated ${diagonalValidated.x}", diagonalValidated.x > 1_000f)
    assertEquals(0f, diagonalValidated.y, 0.001f)

    // Mirror: horizontal braking plateau, clean vertical flick.
    val vertical = brakingSamples()
    val restX = vertical.last().second.x
    val mirrorSamples =
      vertical.map { (timeMillis, position) ->
        timeMillis to Offset(position.x, 500f + 600f * timeMillis / 1_000f)
      }
    val mirrorValidated =
      releaseVelocity(mirrorSamples, 155L, Offset(restX, 500f + 600f * 0.155f))
    assertEquals(0f, mirrorValidated.x, 0.001f)
    assertTrue("pitch axis validated ${mirrorValidated.y}", mirrorValidated.y > 480f)
  }

  @Test
  fun regressionBrakingPlateauNoLongerReturnsBook() {
    // Audit scenario: hard braking to rest, ~25 ms plateau, release at
    // the same position. The old path fed plateau duplicates plus a
    // duplicated release sample into the raw tracker; reproduce it to
    // prove the contrary momentum was real (~60 deg of return travel
    // at the stronger tau), then prove the gated path produces none.
    val samples = brakingSamples()
    val restPosition = samples.last().second

    val oldTracker = VelocityTracker()
    for ((timeMillis, position) in samples) oldTracker.addPosition(timeMillis, position)
    oldTracker.addPosition(138L, restPosition)
    oldTracker.addPosition(146L, restPosition)
    oldTracker.addPosition(155L, restPosition)
    val oldRawVelocity = oldTracker.calculateVelocity()
    assertTrue(
      "old path raw velocity ${oldRawVelocity.x} should point backwards",
      oldRawVelocity.x < 0f,
    )
    val (oldTravelDeg, _) =
      residualYawTravelDeg(Offset(oldRawVelocity.x, oldRawVelocity.y))
    assertTrue(
      "old path contrary travel $oldTravelDeg deg",
      abs(oldTravelDeg) in 50f..70f,
    )

    val validated = releaseVelocity(samples, 155L, restPosition)
    assertEquals(0f, validated.x, 0.001f)
    assertEquals(0f, validated.y, 0.001f)
    val (travelDeg, _) = residualYawTravelDeg(validated)
    assertEquals(0f, travelDeg, 0.001f)
  }

  @Test
  fun resetClearsHistoryBetweenGestures() {
    val tracker = BookDetailStageReleaseVelocityTracker()
    val samples = brakingSamples()
    for ((timeMillis, position) in samples) tracker.addSample(timeMillis, position)
    tracker.reset()
    assertEquals(0, tracker.fedSampleCount)
    // A fresh short gesture after reset sees none of the old velocity.
    tracker.addSample(1_000L, Offset(500f, 500f))
    tracker.addSample(1_016L, Offset(504f, 500f))
    val validated = tracker.releaseVelocityPxPerSec(1_024L, Offset(504f, 500f), density)
    assertFalse(validated.x < 0f)
    val (travelDeg, _) = residualYawTravelDeg(validated)
    assertEquals(0f, travelDeg, 0.001f)
  }
}
