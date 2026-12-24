package com.example.feature.dev

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookStage3dLabDiagnosticsTest {

  private fun ms(value: Long): Long = value * 1_000_000L

  @Test
  fun percentileUsesNearestRankAndHandlesEmpty() {
    assertTrue(percentile(emptyList(), 50.0).isNaN())
    val values = (1..100).map { it.toDouble() }
    assertEquals(50.0, percentile(values, 50.0), 0.0)
    assertEquals(95.0, percentile(values, 95.0), 0.0)
    assertEquals(99.0, percentile(values, 99.0), 0.0)
    assertEquals(10.0, percentile(values, 10.0), 0.0)
  }

  @Test
  fun angularDeltaCrossesZeroWithoutJump() {
    assertEquals(2f, angularDeltaDeg(359f, 1f), 0.0001f)
    assertEquals(-2f, angularDeltaDeg(1f, 359f), 0.0001f)
    assertEquals(0f, angularDeltaDeg(90f, 90f), 0.0f)
  }

  @Test
  fun disabledRecorderRecordsNothingAndCameraIsUnchanged() {
    val diagnostics = LabMotionDiagnostics()
    diagnostics.recordPointerEvent(
      receiveNanos = ms(10),
      eventUptimeMsValue = 10,
      previousUptimeMs = 2,
      pressedCount = 1,
      changeCount = 1,
      historicalCountValue = 0,
      historicalFirstUptimeMs = LabMotionDiagnostics.NO_TIME,
      historicalLastUptimeMs = LabMotionDiagnostics.NO_TIME,
      deltaXPx = 5f,
      deltaYPx = 0f,
    )
    diagnostics.recordEnqueue(ms(10), LabMotionDiagnostics.OP_ORBIT, 5f, 0f, 10, 2)
    diagnostics.recordFrame(ms(16), ms(16), 1000, 1, 1f, 0f, interacting = true)
    assertFalse(diagnostics.hasData)
    assertEquals(0, diagnostics.recordedEventCount)
    assertEquals(0, diagnostics.recordedFrameCount)

    // The camera path itself is untouched by diagnostics existing or not.
    val withDiagnostics = BookStage3dLabCameraState()
    val withoutDiagnostics = BookStage3dLabCameraState()
    repeat(7) {
      withDiagnostics.enqueueOrbitDrag(Offset(13f, -4f), density = 2.75f)
      withoutDiagnostics.enqueueOrbitDrag(Offset(13f, -4f), density = 2.75f)
    }
    withDiagnostics.flushPendingCameraUpdates()
    withoutDiagnostics.flushPendingCameraUpdates()
    assertEquals(withoutDiagnostics.yawDeg, withDiagnostics.yawDeg, 0.0f)
    assertEquals(withoutDiagnostics.pitchDeg, withDiagnostics.pitchDeg, 0.0f)
  }

  @Test
  fun summaryComputesRatesStepsAgesAndZeroFrames() {
    val d = LabMotionDiagnostics()
    // Session starts at nano 0 / uptime 1000ms, finger already down.
    d.start(nowNanos = 0L, nowUptimeMs = 1000L, gestureAlreadyActive = true)

    // Events every 8ms for 80ms, each carrying 1 historical point 4ms older,
    // so samples arrive at 250Hz while delivered events arrive at 125Hz.
    for (i in 0..10) {
      val uptime = 1000L + i * 8L
      d.recordHistoricalSample(uptime - 4)
      d.recordPointerEvent(
        receiveNanos = ms(i * 8L),
        eventUptimeMsValue = uptime,
        previousUptimeMs = uptime - 8,
        pressedCount = 1,
        changeCount = 1,
        historicalCountValue = 1,
        historicalFirstUptimeMs = uptime - 4,
        historicalLastUptimeMs = uptime - 4,
        deltaXPx = 10f,
        deltaYPx = 0f,
      )
      d.recordEnqueue(
        enqueueNanos = ms(i * 8L),
        type = LabMotionDiagnostics.OP_ORBIT,
        deltaXPx = 10f,
        deltaYPx = 0f,
        newestSampleUptimeMs = uptime,
        oldestSampleUptimeMs = uptime - 4,
      )
    }

    // Flush frames at 0, 8, 24, 32, 40ms: the 16ms gap infers one skipped
    // vsync (zero step) followed by a double step.
    val frameTimesMs = longArrayOf(0, 8, 24, 32, 40)
    val steps = floatArrayOf(1f, 1f, 2f, 1f, 1f)
    for (i in frameTimesMs.indices) {
      d.recordFrame(
        frameTimeNanos = ms(frameTimesMs[i]),
        flushStartNanos = ms(frameTimesMs[i]),
        flushDurationNanos = ms(1),
        opsProcessed = 1,
        deltaYawDeg = steps[i],
        deltaPitchDeg = 0f,
        interacting = true,
      )
    }
    d.onGestureEnd(ms(80))
    d.stop(ms(80))

    val s = d.summary(ms(80))
    assertEquals(11, s.eventCount)
    assertEquals(22L, s.sampleCount)
    assertEquals(11L, s.historicalCount)
    assertEquals(137.5, s.eventRateHz, 0.001) // 11 events / 0.08s active
    assertEquals(275.0, s.sampleRateHz, 0.001)
    assertEquals(8.0, s.eventIntervalP50Ms, 0.001)
    assertEquals(8.0, s.baseFrameIntervalMs, 0.001)
    assertEquals(8.0, s.frameIntervalP50Ms, 0.001)
    assertEquals(16.0, s.frameIntervalP95Ms, 0.001)
    // Active steps: 1,1,0(inferred),2,1,1 -> mean 1, one zero, one > 1.5x mean.
    assertEquals(6, s.activeStepCount)
    assertEquals(1.0, s.stepMeanDeg, 0.001)
    assertEquals(1, s.zeroMotionFrames)
    assertEquals(100.0 / 6.0, s.zeroMotionPercent, 0.001)
    assertEquals(1, s.highStepCount)
    assertEquals(1, s.zeroThenHighPairs)
    assertTrue(s.stepCv > 0.5)
    // Newest pending sample at first flush is the last enqueued (uptime 1080),
    // flushed at uptime-equivalent 1000 -> age -80ms in this synthetic setup
    // where every enqueue precedes every flush. Only finiteness is asserted
    // here; exact age math is covered by the dedicated test below.
    assertTrue(s.sampleAgeMeanMs.isFinite())
    assertEquals(1.0, s.flushDurationP50Ms, 0.001)
    assertFalse(s.overflowed)
  }

  @Test
  fun sampleAgeUsesSessionClockOffset() {
    val d = LabMotionDiagnostics()
    d.start(nowNanos = ms(500), nowUptimeMs = 10_000L, gestureAlreadyActive = true)
    d.recordEnqueue(
      enqueueNanos = ms(508),
      type = LabMotionDiagnostics.OP_ORBIT,
      deltaXPx = 10f,
      deltaYPx = 0f,
      newestSampleUptimeMs = 10_004L,
      oldestSampleUptimeMs = 10_000L,
    )
    // Flush 16ms after session start: uptime-equivalent 10016, newest age 12ms.
    d.recordFrame(
      frameTimeNanos = ms(516),
      flushStartNanos = ms(516),
      flushDurationNanos = ms(1),
      opsProcessed = 1,
      deltaYawDeg = 1f,
      deltaPitchDeg = 0f,
      interacting = true,
    )
    d.stop(ms(520))
    val s = d.summary(ms(520))
    assertEquals(12.0, s.sampleAgeMeanMs, 0.001)
    assertEquals(12.0, s.sampleAgeMaxMs, 0.001)
    assertEquals(16.0, s.oldestSampleAgeP95Ms, 0.001)
  }

  @Test
  fun groupedAndOutOfOrderHistoricalSamplesDoNotBreakStatistics() {
    val d = LabMotionDiagnostics()
    d.start(nowNanos = 0L, nowUptimeMs = 0L, gestureAlreadyActive = true)
    // One delivered event carrying a batch whose historical timestamps arrive
    // grouped and out of order, as batched MotionEvents can present them.
    val batch = longArrayOf(24, 8, 16, 32)
    for (t in batch) d.recordHistoricalSample(t)
    d.recordPointerEvent(
      receiveNanos = ms(33),
      eventUptimeMsValue = 40,
      previousUptimeMs = 0,
      pressedCount = 1,
      changeCount = 1,
      historicalCountValue = batch.size,
      historicalFirstUptimeMs = 8,
      historicalLastUptimeMs = 32,
      deltaXPx = 40f,
      deltaYPx = 0f,
    )
    d.recordEnqueue(ms(33), LabMotionDiagnostics.OP_ORBIT, 40f, 0f, 40, 8)
    d.recordFrame(ms(40), ms(40), ms(1), 1, 2f, 0f, interacting = true)
    d.onGestureEnd(ms(50))
    d.stop(ms(50))

    val s = d.summary(ms(50))
    assertEquals(4L, s.historicalCount)
    // Sorted historical intervals are 8,8,8 regardless of arrival order.
    assertEquals(8.0, s.historicalIntervalP50Ms, 0.001)
    assertEquals(8.0, s.historicalIntervalP95Ms, 0.001)
    // Raw export preserves arrival order for later analysis.
    val export = d.exportText(ms(50))
    assertTrue(export.contains("== EVENTS CSV =="))
    assertTrue(export.contains("== FLUSH FRAMES CSV =="))
    assertTrue(export.contains("angular_step_cv="))
    val historicalSection = export.substringAfter("== HISTORICAL SAMPLE UPTIME MS CSV ==")
    assertTrue(historicalSection.indexOf("0,24") < historicalSection.indexOf("1,8"))
  }

  @Test
  fun overflowStopsRecordingWithoutGrowing() {
    val d =
      LabMotionDiagnostics(
        eventCapacity = 2,
        opCapacity = 2,
        frameCapacity = 2,
        historicalCapacity = 2,
        gestureCapacity = 2,
      )
    d.start(nowNanos = 0L, nowUptimeMs = 0L, gestureAlreadyActive = true)
    repeat(5) { i ->
      d.recordPointerEvent(
        receiveNanos = ms(i * 8L),
        eventUptimeMsValue = i * 8L,
        previousUptimeMs = (i - 1) * 8L,
        pressedCount = 1,
        changeCount = 1,
        historicalCountValue = 0,
        historicalFirstUptimeMs = LabMotionDiagnostics.NO_TIME,
        historicalLastUptimeMs = LabMotionDiagnostics.NO_TIME,
        deltaXPx = 1f,
        deltaYPx = 0f,
      )
    }
    assertTrue(d.overflowed)
    assertFalse(d.isRecording)
    assertEquals(2, d.recordedEventCount)
  }

  @Test
  fun clearResetsSessionAndBuffers() {
    val d = LabMotionDiagnostics()
    d.start(nowNanos = 0L, nowUptimeMs = 0L, gestureAlreadyActive = false)
    d.recordFrame(ms(8), ms(8), ms(1), 1, 1f, 0f, interacting = true)
    assertTrue(d.hasData)
    d.clear()
    assertFalse(d.hasData)
    assertFalse(d.isRecording)
    assertEquals(0, d.recordedFrameCount)
    val s = d.summary(ms(16))
    assertEquals(0, s.flushFrameCount)
    assertTrue(s.stepCv.isNaN())
  }
}
