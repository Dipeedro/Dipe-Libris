package com.example.feature.library

import com.example.core.designsystem.components.BookStage3dAutoReturnPhase
import com.example.core.designsystem.components.BookStage3dCameraState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookDetailAutoReturnFlowTest {

  private fun cameraAfterInertia(
    yawDeg: Float = 120f,
    pitchDeg: Float = -10f,
    yawVelDegPerSec: Float = 300f,
  ): BookStage3dCameraState {
    val camera = BookStage3dCameraState(initialYawDeg = yawDeg, initialPitchDeg = pitchDeg)
    camera.startInertia(yawVelDegPerSec = yawVelDegPerSec, pitchVelDegPerSec = 0f)
    camera.armAutoReturnAfterManualRelease()
    assertEquals(BookStage3dAutoReturnPhase.IDLE, camera.autoReturnPhase)
    // Drain stale wakeup from startInertia so subsequent wakeup checks reflect beginAutoReturn.
    camera.frameWakeups.tryReceive()
    var guard = 0
    while (camera.isInertiaActive && guard++ < 1_000) {
      camera.advanceInertia(1f / 120f)
    }
    assertFalse(camera.isInertiaActive)
    assertEquals(BookStage3dAutoReturnPhase.WAITING, camera.autoReturnPhase)
    assertEquals(BookStage3dCameraState.AUTO_RETURN_WAIT_MILLIS, camera.autoReturnWaitRemainingMillisForTest)
    return camera
  }

  @Test
  fun normalFlowConsumesFullWaitBeforeBeginningReturn() = runTest {
    val camera = cameraAfterInertia()
    val generation = camera.autoReturnGeneration
    var clockMillis = 1_000L
    val delays = mutableListOf<Long>()

    val started =
      awaitAndBeginBookDetailAutoReturn(
        camera = camera,
        generation = generation,
        elapsedRealtimeMillis = { clockMillis },
        delayMillis = { wait ->
          delays += wait
          clockMillis += wait
        },
      )

    assertTrue(started)
    assertEquals(listOf(5_000L), delays)
    assertEquals(0L, camera.autoReturnWaitRemainingMillisForTest)
    assertEquals(BookStage3dAutoReturnPhase.RETURNING, camera.autoReturnPhase)
    assertTrue(camera.isAutoReturnActive)
    assertEquals(generation + 1, camera.autoReturnGeneration)
  }

  @Test
  fun residualWaitIsAwaitedAndConsumedBeforeBeginningReturn() = runTest {
    val camera = cameraAfterInertia()
    val generation = camera.autoReturnGeneration
    var clockMillis = 10_000L
    val delays = mutableListOf<Long>()

    val started =
      awaitAndBeginBookDetailAutoReturn(
        camera = camera,
        generation = generation,
        elapsedRealtimeMillis = { clockMillis },
        delayMillis = { wait ->
          delays += wait
          // Simulate waking up 3 ms early on the first wait segment.
          clockMillis += if (delays.size == 1) wait - 3L else wait
          // Confirm return has not begun while remaining time is still positive.
          if (delays.size == 2) {
            assertEquals(BookStage3dAutoReturnPhase.WAITING, camera.autoReturnPhase)
            assertEquals(3L, camera.autoReturnWaitRemainingMillisForTest)
          }
        },
      )

    assertTrue(started)
    assertEquals(listOf(5_000L, 3L), delays)
    assertEquals(0L, camera.autoReturnWaitRemainingMillisForTest)
    assertEquals(BookStage3dAutoReturnPhase.RETURNING, camera.autoReturnPhase)
  }

  @Test
  fun cancellationMidWaitConsumesOnlyElapsedForegroundTimeOnce() = runTest {
    val camera = cameraAfterInertia()
    val generation = camera.autoReturnGeneration
    var clockMillis = 500L
    var cancelled = false

    try {
      awaitAndBeginBookDetailAutoReturn(
        camera = camera,
        generation = generation,
        elapsedRealtimeMillis = { clockMillis },
        delayMillis = {
          clockMillis += 2_000L
          throw CancellationException("paused")
        },
      )
    } catch (_: CancellationException) {
      cancelled = true
    }

    assertTrue(cancelled)
    assertEquals(BookStage3dAutoReturnPhase.WAITING, camera.autoReturnPhase)
    assertEquals(3_000L, camera.autoReturnWaitRemainingMillisForTest)
    assertEquals(generation, camera.autoReturnGeneration)
    assertFalse(camera.isAutoReturnActive)
  }

  @Test
  fun backgroundIntervalIsExcludedAndForegroundResumeCompletesRemainingWait() = runTest {
    val camera = cameraAfterInertia()
    val generation = camera.autoReturnGeneration
    var clockMillis = 1_000L
    val secondRunDelays = mutableListOf<Long>()

    // First foreground segment: 1.8 s elapsed, then paused to background.
    try {
      awaitAndBeginBookDetailAutoReturn(
        camera = camera,
        generation = generation,
        elapsedRealtimeMillis = { clockMillis },
        delayMillis = {
          clockMillis += 1_800L
          throw CancellationException("background")
        },
      )
    } catch (_: CancellationException) {
      // Expected on background transition.
    }
    assertEquals(3_200L, camera.autoReturnWaitRemainingMillisForTest)

    // 60 seconds pass while in background; no coroutine runs.
    clockMillis += 60_000L
    assertEquals(3_200L, camera.autoReturnWaitRemainingMillisForTest)
    assertEquals(BookStage3dAutoReturnPhase.WAITING, camera.autoReturnPhase)

    // Resume foreground: awaits only the remaining 3.2 s and starts returning.
    val started =
      awaitAndBeginBookDetailAutoReturn(
        camera = camera,
        generation = generation,
        elapsedRealtimeMillis = { clockMillis },
        delayMillis = { wait ->
          secondRunDelays += wait
          clockMillis += wait
        },
      )

    assertTrue(started)
    assertEquals(listOf(3_200L), secondRunDelays)
    assertEquals(0L, camera.autoReturnWaitRemainingMillisForTest)
    assertEquals(BookStage3dAutoReturnPhase.RETURNING, camera.autoReturnPhase)
  }

  @Test
  fun newTouchCancelsWaitAndStaleGenerationCannotBeginReturnOrConsumeNewWait() = runTest {
    val camera = cameraAfterInertia()
    val staleGeneration = camera.autoReturnGeneration
    var clockMillis = 2_000L

    val started =
      awaitAndBeginBookDetailAutoReturn(
        camera = camera,
        generation = staleGeneration,
        elapsedRealtimeMillis = { clockMillis },
        delayMillis = { wait ->
          // User touches the book mid-wait, then releases again starting a fresh wait.
          camera.stopInertia()
          camera.applyOrbitDrag(androidx.compose.ui.geometry.Offset(60f, 0f), density = 1f)
          camera.armAutoReturnAfterManualRelease()
          clockMillis += wait
        },
      )

    assertFalse(started)
    assertEquals(BookStage3dAutoReturnPhase.WAITING, camera.autoReturnPhase)
    assertTrue(camera.autoReturnGeneration > staleGeneration)
    assertEquals(
      BookStage3dCameraState.AUTO_RETURN_WAIT_MILLIS,
      camera.autoReturnWaitRemainingMillisForTest,
    )
    assertFalse(camera.isAutoReturnActive)
  }

  @Test
  fun afterWaitCompletesFifteenSecondReturnWakesFrameLoopAndLandsCanonical() = runTest {
    val camera = cameraAfterInertia(yawDeg = 120f, pitchDeg = -10f)
    val generation = camera.autoReturnGeneration
    var clockMillis = 0L

    val started =
      awaitAndBeginBookDetailAutoReturn(
        camera = camera,
        generation = generation,
        elapsedRealtimeMillis = { clockMillis },
        delayMillis = { wait -> clockMillis += wait },
      )

    assertTrue(started)
    assertTrue(camera.frameWakeups.tryReceive().isSuccess)
    assertTrue(camera.isAutoReturnActive)

    // Advance 15 s using the existing smootherstep path: still moving at 7.5 s and 14.9 s, done at 15.0 s.
    repeat(75) { camera.advanceAutoReturn(0.1f) }
    assertTrue(camera.isAutoReturnActive)
    repeat(74) { camera.advanceAutoReturn(0.1f) }
    assertTrue(camera.isAutoReturnActive)
    camera.advanceAutoReturn(0.1f)
    assertFalse(camera.isAutoReturnActive)
    assertEquals(BookStage3dAutoReturnPhase.IDLE, camera.autoReturnPhase)
    assertEquals(BookStage3dCameraState.DEFAULT_YAW_DEG, camera.yawDeg, 0.001f)
    assertEquals(BookStage3dCameraState.DEFAULT_PITCH_DEG, camera.pitchDeg, 0.001f)
  }
}
