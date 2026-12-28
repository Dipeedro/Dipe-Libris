package com.example.core.designsystem.components

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.exp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Marco 6D: exponential angular momentum in the hero camera. The integrator
 * is analytic over real elapsed time, so these tests pin the physics, not a
 * frame count.
 */
class BookStage3dCameraInertiaTest {

  private fun camera(yaw: Float = 0f, pitch: Float = 0f) =
    BookStage3dCameraState(initialYawDeg = yaw, initialPitchDeg = pitch)

  @Test
  fun exponentialDecayMatchesAnalyticPositionAndVelocity() {
    val camera = camera()
    camera.startInertia(yawVelDegPerSec = 300f, pitchVelDegPerSec = 0f)

    // One tau of elapsed time: delta = v0 * tau * (1 - e^-1), v = v0 / e.
    camera.advanceInertia(BookStage3dCameraState.INERTIA_YAW_TAU_SECONDS)

    val expectedDelta = 300f * 0.24f * (1f - exp(-1f))
    assertEquals(expectedDelta, camera.yawDeg, 0.01f)
    assertEquals(300f * exp(-1f), camera.inertiaVelocityDegPerSec.x, 0.01f)
  }

  @Test
  fun sameElapsedTimeGivesSamePoseAtAnyRefreshRate() {
    val finalYaws =
      listOf(60, 90, 120, 144).map { hz ->
        val camera = camera()
        camera.startInertia(yawVelDegPerSec = 300f, pitchVelDegPerSec = 0f)
        // Half a second split at each refresh rate.
        repeat(hz / 2) { camera.advanceInertia(1f / hz) }
        camera.yawDeg
      }
    val spread = finalYaws.max() - finalYaws.min()
    assertTrue("refresh-rate spread was $spread deg: $finalYaws", spread < 0.05f)
  }

  @Test
  fun initialVelocityIsClampedAndSlowReleasesDoNotStart() {
    val camera = camera()
    camera.startInertia(yawVelDegPerSec = 2_000f, pitchVelDegPerSec = -500f)
    assertEquals(540f, camera.inertiaVelocityDegPerSec.x, 0.001f)
    assertEquals(-75f, camera.inertiaVelocityDegPerSec.y, 0.001f)

    val slow = camera()
    slow.startInertia(yawVelDegPerSec = 44f, pitchVelDegPerSec = 24f)
    assertFalse(slow.isInertiaActive)
  }

  @Test
  fun releasePreservesPoseAndFirstFrameContinuesAtGestureSpeed() {
    val camera = camera(yaw = 100f, pitch = 10f)
    camera.startInertia(yawVelDegPerSec = 360f, pitchVelDegPerSec = 0f)
    // Starting momentum never moves the book by itself.
    assertEquals(100f, camera.yawDeg, 0.001f)

    // ~1/120 s later the book has travelled close to v * dt: no speed jump.
    camera.advanceInertia(1f / 120f)
    val travelled = camera.yawDeg - 100f
    assertTrue("travelled $travelled deg in one frame", travelled in 2.8f..3.05f)
  }

  @Test
  fun newGestureBrakePreservesExactPose() {
    val camera = camera()
    camera.startInertia(yawVelDegPerSec = 400f, pitchVelDegPerSec = 50f)
    camera.advanceInertia(0.1f)
    val poseBeforeBrake = camera.pose

    camera.stopInertia()

    assertFalse(camera.isInertiaActive)
    assertEquals(poseBeforeBrake.yawDeg, camera.yawDeg, 0.001f)
    assertEquals(poseBeforeBrake.pitchDeg, camera.pitchDeg, 0.001f)
    assertFalse(camera.advanceInertia(0.1f))
    assertEquals(poseBeforeBrake.yawDeg, camera.yawDeg, 0.001f)
  }

  @Test
  fun totalResidualTravelIsVelocityTimesTauMinusDiscardedTail() {
    val camera = camera()
    camera.startInertia(yawVelDegPerSec = 300f, pitchVelDegPerSec = 0f)
    var guard = 0
    while (camera.isInertiaActive && guard++ < 1_000) {
      camera.advanceInertia(1f / 120f)
    }
    assertFalse(camera.isInertiaActive)
    // v0 * tau = 72 deg; the sub-threshold tail (~2.4 deg) is discarded by
    // zeroing velocity, never by snapping the pose.
    assertTrue("residual travel was ${camera.yawDeg} deg", camera.yawDeg in 68f..71f)
  }

  @Test
  fun pitchClampStopsWithoutBounceOrStoredEnergy() {
    val camera = camera(pitch = 25f)
    camera.startInertia(yawVelDegPerSec = 0f, pitchVelDegPerSec = 75f)
    repeat(60) { camera.advanceInertia(1f / 120f) }

    assertEquals(BookStage3dPose.MAX_PITCH_DEG, camera.pitchDeg, 0.001f)
    assertEquals(0f, camera.inertiaVelocityDegPerSec.y, 0.001f)
    assertFalse(camera.isInertiaActive)

    val negative = camera(pitch = -25f)
    negative.startInertia(yawVelDegPerSec = 0f, pitchVelDegPerSec = -75f)
    repeat(60) { negative.advanceInertia(1f / 120f) }
    assertEquals(BookStage3dPose.MIN_PITCH_DEG, negative.pitchDeg, 0.001f)
    assertFalse(negative.isInertiaActive)
  }

  @Test
  fun yawWrapsContinuouslyInBothDirections() {
    val forward = camera(yaw = 350f)
    forward.startInertia(yawVelDegPerSec = 300f, pitchVelDegPerSec = 0f)
    forward.advanceInertia(0.1f)
    val expectedForward = 350f + 300f * 0.24f * (1f - exp(-0.1f / 0.24f)) - 360f
    assertEquals(expectedForward, forward.yawDeg, 0.01f)

    val backward = camera(yaw = 10f)
    backward.startInertia(yawVelDegPerSec = -300f, pitchVelDegPerSec = 0f)
    backward.advanceInertia(0.1f)
    val expectedBackward = 10f - 300f * 0.24f * (1f - exp(-0.1f / 0.24f)) + 360f
    assertEquals(expectedBackward, backward.yawDeg, 0.01f)
  }

  @Test
  fun angularVelocityUsesOrbitMappingAndSigns() {
    val camera = camera()
    // 1000 px/s at density 2 = 500 dp/s. Drag right decreases yaw, drag
    // down increases pitch, exactly as applyOrbitDrag maps displacement.
    val angular = camera.angularVelocityDegPerSec(Offset(1_000f, 1_000f), density = 2f)
    assertEquals(-360f, angular.x, 0.01f)
    assertEquals(140f, angular.y, 0.01f)
  }

  @Test
  fun backCaptureFreezesExactPresentedPose() {
    val camera = camera(yaw = 200f, pitch = 5f)
    camera.startInertia(yawVelDegPerSec = 450f, pitchVelDegPerSec = 40f)
    camera.advanceInertia(0.08f)

    // The hero capture provider flushes deltas, stops inertia, then reads
    // the pose; the return transition departs from exactly this pose.
    camera.flushPendingCameraUpdates()
    camera.stopInertia()
    val captured = camera.pose

    assertFalse(camera.advanceInertia(0.5f))
    assertEquals(captured.yawDeg, camera.yawDeg, 0.001f)
    assertEquals(captured.pitchDeg, camera.pitchDeg, 0.001f)
  }

  @Test
  fun lifecycleGapCancelsInsteadOfJumpingAndResetClearsVelocity() {
    val camera = camera(yaw = 90f)
    camera.startInertia(yawVelDegPerSec = 400f, pitchVelDegPerSec = 0f)

    // Zero/negative/NaN dt never moves or corrupts the pose.
    assertTrue(camera.advanceInertia(0f))
    assertTrue(camera.advanceInertia(-1f))
    assertTrue(camera.advanceInertia(Float.NaN))
    assertEquals(90f, camera.yawDeg, 0.001f)

    // A long gap (background return) cancels: pose stays as presented.
    assertFalse(camera.advanceInertia(5f))
    assertFalse(camera.isInertiaActive)
    assertEquals(90f, camera.yawDeg, 0.001f)

    camera.startInertia(yawVelDegPerSec = 400f, pitchVelDegPerSec = 50f)
    camera.snapReset()
    assertFalse(camera.isInertiaActive)
    assertEquals(BookStage3dCameraState.DEFAULT_YAW_DEG, camera.yawDeg, 0.001f)
  }

  @Test
  fun velocityDecaysMonotonicallyAndNeverReversesAlone() {
    val camera = camera()
    camera.startInertia(yawVelDegPerSec = -500f, pitchVelDegPerSec = 0f)
    var previous = abs(camera.inertiaVelocityDegPerSec.x)
    var guard = 0
    while (camera.isInertiaActive && guard++ < 1_000) {
      camera.advanceInertia(1f / 90f)
      val current = camera.inertiaVelocityDegPerSec.x
      assertTrue(current <= 0f)
      assertTrue(abs(current) <= previous + 0.001f)
      previous = abs(current)
    }
    assertFalse(camera.isInertiaActive)
  }
}
