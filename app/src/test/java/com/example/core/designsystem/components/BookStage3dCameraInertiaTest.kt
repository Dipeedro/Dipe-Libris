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
    // Split into frame-sized steps: a single step above the frame-gap
    // limit is treated as a background gap and cancels by design.
    repeat(4) {
      camera.advanceInertia(BookStage3dCameraState.INERTIA_YAW_TAU_SECONDS / 4f)
    }

    val expectedDelta = 300f * BookStage3dCameraState.INERTIA_YAW_TAU_SECONDS * (1f - exp(-1f))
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
    // v0 * tau = 120 deg; the sub-threshold tail (~3.2 deg) is discarded
    // by zeroing velocity, never by snapping the pose.
    assertTrue("residual travel was ${camera.yawDeg} deg", camera.yawDeg in 115f..119f)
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
    val expectedForward =
        350f + 300f * 0.40f * (1f - exp(-0.1f / 0.40f)) - 360f
    assertEquals(expectedForward, forward.yawDeg, 0.01f)

    val backward = camera(yaw = 10f)
    backward.startInertia(yawVelDegPerSec = -300f, pitchVelDegPerSec = 0f)
    backward.advanceInertia(0.1f)
    val expectedBackward =
        10f - 300f * 0.40f * (1f - exp(-0.1f / 0.40f)) + 360f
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

  @Test
  fun strongerInertiaTravelsFartherAndLongerProportionally() {
    fun residualAndFrames(velocity: Float): Pair<Float, Int> {
      val camera = camera()
      camera.startInertia(yawVelDegPerSec = velocity, pitchVelDegPerSec = 0f)
      var frames = 0
      while (camera.isInertiaActive && frames < 1_000) {
        camera.advanceInertia(1f / 120f)
        frames += 1
      }
      return camera.yawDeg to frames
    }

    val (slowTravel, slowFrames) = residualAndFrames(100f)
    val (fastTravel, fastFrames) = residualAndFrames(540f)
    // Tau 0.40: 100 deg/s -> ~37 deg, capped flick -> ~213 deg over
    // ~1.68 s (202 frames at 120 Hz), versus ~130 deg / ~0.96 s before.
    assertTrue("slow travel $slowTravel", slowTravel in 35f..39f)
    assertTrue("fast travel $fastTravel", fastTravel in 210f..215f)
    assertTrue("fast frames $fastFrames", fastFrames in 190..215)
    assertTrue(fastTravel > slowTravel * 5f)
    assertTrue(fastFrames > slowFrames)
  }

  private fun advanceReturnSeconds(
    camera: BookStage3dCameraState,
    seconds: Float,
  ) {
    var remaining = seconds
    while (remaining > 0f) {
      val step = minOf(0.1f, remaining)
      camera.advanceAutoReturn(step)
      remaining -= step
    }
  }

  private fun cameraWaitingToReturn(
    yaw: Float,
    pitch: Float,
  ): BookStage3dCameraState {
    val camera = camera(yaw = yaw, pitch = pitch)
    camera.armAutoReturnAfterManualRelease()
    return camera
  }

  @Test
  fun waitStartsOnlyAfterInertiaFullyEndsAndLastsFiveSeconds() {
    val camera = camera(yaw = 120f, pitch = 0f)
    camera.startInertia(yawVelDegPerSec = 300f, pitchVelDegPerSec = 0f)
    camera.armAutoReturnAfterManualRelease()
    assertEquals(BookStage3dAutoReturnPhase.IDLE, camera.autoReturnPhase)

    var guard = 0
    while (camera.isInertiaActive && guard++ < 1_000) {
      camera.advanceInertia(1f / 120f)
    }
    assertEquals(BookStage3dAutoReturnPhase.WAITING, camera.autoReturnPhase)
    val generation = camera.autoReturnGeneration
    assertEquals(5_000L, camera.autoReturnWaitRemainingMillisForTest)

    // Before 5 s of foreground wait the return must not begin.
    camera.consumeAutoReturnWait(generation, 4_999L)
    assertFalse(camera.beginAutoReturn(generation))
    assertEquals(BookStage3dAutoReturnPhase.WAITING, camera.autoReturnPhase)

    camera.consumeAutoReturnWait(generation, 1L)
    assertTrue(camera.beginAutoReturn(generation))
    assertEquals(BookStage3dAutoReturnPhase.RETURNING, camera.autoReturnPhase)
  }

  @Test
  fun waitWithoutInertiaAndCancellationInvalidateStaleCallback() {
    val camera = camera(yaw = 120f, pitch = 0f)
    camera.armAutoReturnAfterManualRelease()
    assertEquals(BookStage3dAutoReturnPhase.WAITING, camera.autoReturnPhase)
    val staleGeneration = camera.autoReturnGeneration

    // New interaction during the wait cancels the schedule.
    camera.stopInertia()
    assertEquals(BookStage3dAutoReturnPhase.IDLE, camera.autoReturnPhase)
    camera.consumeAutoReturnWait(staleGeneration, 5_000L)
    assertFalse(camera.beginAutoReturn(staleGeneration))
    assertEquals(120f, camera.yawDeg, 0.001f)
  }

  @Test
  fun returnLastsFifteenSecondsAndLandsExactlyCanonical() {
    val camera = cameraWaitingToReturn(yaw = 120f, pitch = -10f)
    val generation = camera.autoReturnGeneration
    camera.consumeAutoReturnWait(generation, 5_000L)
    assertTrue(camera.beginAutoReturn(generation))

    // Smootherstep midpoint is exactly half the travel at 7.5 s.
    advanceReturnSeconds(camera, 7.5f)
    // No residual direction was imparted, so the return takes the
    // shortest angular path: 120 -> 332 is -148 deg, midpoint 46.
    val expectedMidYaw =
      120f +
        BookStage3dCameraState.autoReturnYawDeltaDeg(
          120f,
          BookStage3dCameraState.DEFAULT_YAW_DEG,
          residualDirection = 0,
        ) / 2f
    assertEquals(expectedMidYaw, camera.yawDeg, 0.05f)
    assertEquals(
      (-10f + BookStage3dCameraState.DEFAULT_PITCH_DEG) / 2f,
      camera.pitchDeg,
      0.05f,
    )
    assertTrue(camera.isAutoReturnActive)

    advanceReturnSeconds(camera, 7.4f)
    assertTrue(camera.isAutoReturnActive)
    advanceReturnSeconds(camera, 0.1f)
    assertFalse(camera.isAutoReturnActive)
    assertEquals(BookStage3dCameraState.DEFAULT_YAW_DEG, camera.yawDeg, 0.001f)
    assertEquals(BookStage3dCameraState.DEFAULT_PITCH_DEG, camera.pitchDeg, 0.001f)
  }

  @Test
  fun returnYawTrajectoryRespectsResidualDirectionWithoutSmallOvershootTurn() {
    // Substantial reversal against residual motion: continue the long
    // way in the residual direction instead of inverting.
    assertEquals(
      -228f,
      BookStage3dCameraState.autoReturnYawDeltaDeg(200f, 332f, residualDirection = -1),
      0.001f,
    )
    assertEquals(
      228f,
      BookStage3dCameraState.autoReturnYawDeltaDeg(104f, 332f, residualDirection = 1),
      0.001f,
    )
    // Small overshoot past canonical settles back the short way.
    assertEquals(
      -18f,
      BookStage3dCameraState.autoReturnYawDeltaDeg(350f, 332f, residualDirection = 1),
      0.001f,
    )
    // No residual direction: shortest path, continuous across 360.
    assertEquals(
      -38f,
      BookStage3dCameraState.autoReturnYawDeltaDeg(10f, 332f, residualDirection = 0),
      0.001f,
    )
  }

  @Test
  fun returnCrosses360ContinuouslyAndPitchNeverBounces() {
    val camera = cameraWaitingToReturn(yaw = 10f, pitch = 26f)
    val generation = camera.autoReturnGeneration
    camera.consumeAutoReturnWait(generation, 5_000L)
    assertTrue(camera.beginAutoReturn(generation))

    var previousPitch = camera.pitchDeg
    repeat(150) {
      camera.advanceAutoReturn(0.1f)
      // Pitch moves monotonically toward canonical, never past it.
      assertTrue(camera.pitchDeg <= previousPitch + 0.001f)
      assertTrue(camera.pitchDeg >= BookStage3dCameraState.DEFAULT_PITCH_DEG - 0.001f)
      previousPitch = camera.pitchDeg
    }
    assertEquals(BookStage3dCameraState.DEFAULT_YAW_DEG, camera.yawDeg, 0.001f)
    assertEquals(BookStage3dCameraState.DEFAULT_PITCH_DEG, camera.pitchDeg, 0.001f)
  }

  @Test
  fun interruptingReturnPreservesPoseAndStaleAdvanceIsInert() {
    val camera = cameraWaitingToReturn(yaw = 120f, pitch = 0f)
    val generation = camera.autoReturnGeneration
    camera.consumeAutoReturnWait(generation, 5_000L)
    assertTrue(camera.beginAutoReturn(generation))
    advanceReturnSeconds(camera, 3f)
    val poseAtInterrupt = camera.pose

    // New touch / back capture path.
    camera.stopInertia()

    assertEquals(BookStage3dAutoReturnPhase.IDLE, camera.autoReturnPhase)
    assertFalse(camera.advanceAutoReturn(0.1f))
    assertEquals(poseAtInterrupt.yawDeg, camera.yawDeg, 0.001f)
    assertEquals(poseAtInterrupt.pitchDeg, camera.pitchDeg, 0.001f)
  }

  @Test
  fun backgroundGapPausesReturnAndWaitSegmentsAccumulateForegroundOnly() {
    val camera = cameraWaitingToReturn(yaw = 120f, pitch = 0f)
    val generation = camera.autoReturnGeneration
    // Two foreground segments with a background interval between them:
    // only consumed foreground time counts toward the 5 s.
    camera.consumeAutoReturnWait(generation, 2_000L)
    assertFalse(camera.beginAutoReturn(generation))
    camera.consumeAutoReturnWait(generation, 3_000L)
    assertTrue(camera.beginAutoReturn(generation))

    advanceReturnSeconds(camera, 2f)
    val poseBeforeBackground = camera.pose
    // Long frame gap on foreground return: no jump, still returning.
    assertTrue(camera.advanceAutoReturn(30f))
    assertEquals(poseBeforeBackground.yawDeg, camera.yawDeg, 0.001f)
    assertEquals(poseBeforeBackground.pitchDeg, camera.pitchDeg, 0.001f)

    advanceReturnSeconds(camera, 13f)
    assertEquals(BookStage3dCameraState.DEFAULT_YAW_DEG, camera.yawDeg, 0.001f)
  }
}
