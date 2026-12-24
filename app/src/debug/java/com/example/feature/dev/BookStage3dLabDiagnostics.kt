package com.example.feature.dev

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Temporary temporal diagnostics for the 3D Lab rotation investigation.
 *
 * Debug-only and diagnostic-only: this records how touch events arrive, wait in the
 * camera queue and become per-frame angular steps. It never feeds back into the
 * gesture, camera or renderer. Recording is off unless a session is started
 * explicitly from the Lab diagnostics sheet; while off, every record call is a
 * single boolean check.
 *
 * Time bases: receive/enqueue/flush instants are `System.nanoTime()` (monotonic).
 * Pointer sample timestamps (`PointerInputChange.uptimeMillis` and historical
 * changes) are `SystemClock.uptimeMillis()`. At session start both clocks are
 * captured together, so a sample age at flush is
 * `(startUptimeMs + (flushNanos - startNanos) / 1e6) - sampleUptimeMs`.
 * Frame timestamps come from `withFrameNanos`, which uses the same monotonic
 * nanoTime base as the Choreographer frame time.
 *
 * Storage is pre-allocated primitive arrays. When any buffer fills, recording
 * stops and [overflowed] is set; the gesture itself is never blocked and memory
 * never grows during a session. No personal data is recorded: only timestamps,
 * counts, deltas, angles and frame times.
 */
class LabMotionDiagnostics(
  private val eventCapacity: Int = DEFAULT_EVENT_CAPACITY,
  private val opCapacity: Int = DEFAULT_OP_CAPACITY,
  private val frameCapacity: Int = DEFAULT_FRAME_CAPACITY,
  private val historicalCapacity: Int = DEFAULT_HISTORICAL_CAPACITY,
  private val gestureCapacity: Int = DEFAULT_GESTURE_CAPACITY,
) {
  var isRecording: Boolean = false
    private set

  var overflowed: Boolean = false
    private set

  var hasData: Boolean = false
    private set

  private var sessionStartNanos: Long = NO_TIME
  private var sessionStartUptimeMs: Long = 0L
  private var sessionEndNanos: Long = 0L

  // Pointer events, one row per awaitPointerEvent delivery (plus first down).
  private val eventReceiveNanos = LongArray(eventCapacity)
  private val eventUptimeMs = LongArray(eventCapacity)
  private val eventPreviousUptimeMs = LongArray(eventCapacity)
  private val eventPressedCount = IntArray(eventCapacity)
  private val eventChangeCount = IntArray(eventCapacity)
  private val eventHistoricalCount = IntArray(eventCapacity)
  private val eventHistoricalFirstUptimeMs = LongArray(eventCapacity)
  private val eventHistoricalLastUptimeMs = LongArray(eventCapacity)
  private val eventDeltaXPx = FloatArray(eventCapacity)
  private val eventDeltaYPx = FloatArray(eventCapacity)
  private var eventCount: Int = 0

  // Every historical sample timestamp, in arrival order (may be grouped).
  private val historicalUptimeMs = LongArray(historicalCapacity)
  private var historicalCount: Int = 0

  // Camera queue operations (orbit/pinch enqueues).
  private val opEnqueueNanos = LongArray(opCapacity)
  private val opType = IntArray(opCapacity)
  private val opDeltaXPx = FloatArray(opCapacity)
  private val opDeltaYPx = FloatArray(opCapacity)
  private val opSampleUptimeMs = LongArray(opCapacity)
  private var opCount: Int = 0

  // Flush frames from the withFrameNanos loop.
  private val frameNanos = LongArray(frameCapacity)
  private val frameFlushStartNanos = LongArray(frameCapacity)
  private val frameFlushDurationNanos = LongArray(frameCapacity)
  private val frameOpsProcessed = IntArray(frameCapacity)
  private val frameDeltaYawDeg = FloatArray(frameCapacity)
  private val frameDeltaPitchDeg = FloatArray(frameCapacity)
  private val frameNewestSampleAgeMs = FloatArray(frameCapacity)
  private val frameOldestSampleAgeMs = FloatArray(frameCapacity)
  private val frameInteracting = BooleanArray(frameCapacity)
  private var frameCount: Int = 0

  // Gesture (finger down) intervals, for active-window statistics.
  private val gestureStartNanos = LongArray(gestureCapacity)
  private val gestureEndNanos = LongArray(gestureCapacity)
  private var gestureCount: Int = 0
  private var openGestureStartNanos: Long = NO_TIME

  // Sample timestamps represented by operations enqueued since the last flush.
  private var pendingNewestSampleUptimeMs: Long = NO_TIME
  private var pendingOldestSampleUptimeMs: Long = NO_TIME

  fun start(
    nowNanos: Long,
    nowUptimeMs: Long,
    gestureAlreadyActive: Boolean,
  ) {
    clear()
    sessionStartNanos = nowNanos
    sessionStartUptimeMs = nowUptimeMs
    sessionEndNanos = NO_TIME
    isRecording = true
    if (gestureAlreadyActive) openGestureStartNanos = nowNanos
  }

  fun stop(nowNanos: Long) {
    if (!isRecording) return
    closeOpenGesture(nowNanos)
    sessionEndNanos = nowNanos
    isRecording = false
  }

  fun clear() {
    isRecording = false
    overflowed = false
    hasData = false
    eventCount = 0
    historicalCount = 0
    opCount = 0
    frameCount = 0
    gestureCount = 0
    openGestureStartNanos = NO_TIME
    pendingNewestSampleUptimeMs = NO_TIME
    pendingOldestSampleUptimeMs = NO_TIME
    sessionStartNanos = NO_TIME
    sessionStartUptimeMs = 0L
    sessionEndNanos = NO_TIME
  }

  private fun markOverflow() {
    overflowed = true
    isRecording = false
    hasData = true
  }

  fun onGestureStart(nowNanos: Long) {
    if (!isRecording) return
    if (openGestureStartNanos == NO_TIME) openGestureStartNanos = nowNanos
  }

  fun onGestureEnd(nowNanos: Long) {
    if (!isRecording) return
    closeOpenGesture(nowNanos)
  }

  private fun closeOpenGesture(nowNanos: Long) {
    val start = openGestureStartNanos
    if (start == NO_TIME) return
    openGestureStartNanos = NO_TIME
    if (gestureCount >= gestureCapacity) {
      markOverflow()
      return
    }
    gestureStartNanos[gestureCount] = start
    gestureEndNanos[gestureCount] = nowNanos
    gestureCount++
    hasData = true
  }

  fun recordHistoricalSample(uptimeMs: Long) {
    if (!isRecording) return
    if (historicalCount >= historicalCapacity) {
      markOverflow()
      return
    }
    historicalUptimeMs[historicalCount++] = uptimeMs
  }

  fun recordPointerEvent(
    receiveNanos: Long,
    eventUptimeMsValue: Long,
    previousUptimeMs: Long,
    pressedCount: Int,
    changeCount: Int,
    historicalCountValue: Int,
    historicalFirstUptimeMs: Long,
    historicalLastUptimeMs: Long,
    deltaXPx: Float,
    deltaYPx: Float,
  ) {
    if (!isRecording) return
    if (eventCount >= eventCapacity) {
      markOverflow()
      return
    }
    val i = eventCount++
    eventReceiveNanos[i] = receiveNanos
    eventUptimeMs[i] = eventUptimeMsValue
    eventPreviousUptimeMs[i] = previousUptimeMs
    eventPressedCount[i] = pressedCount
    eventChangeCount[i] = changeCount
    eventHistoricalCount[i] = historicalCountValue
    eventHistoricalFirstUptimeMs[i] = historicalFirstUptimeMs
    eventHistoricalLastUptimeMs[i] = historicalLastUptimeMs
    eventDeltaXPx[i] = deltaXPx
    eventDeltaYPx[i] = deltaYPx
    hasData = true
  }

  fun recordEnqueue(
    enqueueNanos: Long,
    type: Int,
    deltaXPx: Float,
    deltaYPx: Float,
    newestSampleUptimeMs: Long,
    oldestSampleUptimeMs: Long,
  ) {
    if (!isRecording) return
    if (opCount >= opCapacity) {
      markOverflow()
      return
    }
    val i = opCount++
    opEnqueueNanos[i] = enqueueNanos
    opType[i] = type
    opDeltaXPx[i] = deltaXPx
    opDeltaYPx[i] = deltaYPx
    opSampleUptimeMs[i] = newestSampleUptimeMs
    if (newestSampleUptimeMs != NO_TIME) {
      if (pendingNewestSampleUptimeMs == NO_TIME || newestSampleUptimeMs > pendingNewestSampleUptimeMs) {
        pendingNewestSampleUptimeMs = newestSampleUptimeMs
      }
    }
    if (oldestSampleUptimeMs != NO_TIME) {
      if (pendingOldestSampleUptimeMs == NO_TIME || oldestSampleUptimeMs < pendingOldestSampleUptimeMs) {
        pendingOldestSampleUptimeMs = oldestSampleUptimeMs
      }
    }
    hasData = true
  }

  /** Drops pending-sample tracking after a flush that happened outside the frame loop (reset). */
  fun noteExternalFlush() {
    pendingNewestSampleUptimeMs = NO_TIME
    pendingOldestSampleUptimeMs = NO_TIME
  }

  fun recordFrame(
    frameTimeNanos: Long,
    flushStartNanos: Long,
    flushDurationNanos: Long,
    opsProcessed: Int,
    deltaYawDeg: Float,
    deltaPitchDeg: Float,
    interacting: Boolean,
  ) {
    if (!isRecording) return
    if (frameCount >= frameCapacity) {
      markOverflow()
      return
    }
    val i = frameCount++
    frameNanos[i] = frameTimeNanos
    frameFlushStartNanos[i] = flushStartNanos
    frameFlushDurationNanos[i] = flushDurationNanos
    frameOpsProcessed[i] = opsProcessed
    frameDeltaYawDeg[i] = deltaYawDeg
    frameDeltaPitchDeg[i] = deltaPitchDeg
    frameNewestSampleAgeMs[i] = sampleAgeMs(flushStartNanos, pendingNewestSampleUptimeMs)
    frameOldestSampleAgeMs[i] = sampleAgeMs(flushStartNanos, pendingOldestSampleUptimeMs)
    frameInteracting[i] = interacting
    noteExternalFlush()
    hasData = true
  }

  private fun sampleAgeMs(flushStartNanos: Long, sampleUptimeMs: Long): Float {
    if (sampleUptimeMs == NO_TIME || sessionStartNanos == NO_TIME) return Float.NaN
    val flushUptimeMs = sessionStartUptimeMs + (flushStartNanos - sessionStartNanos) / 1_000_000.0
    return (flushUptimeMs - sampleUptimeMs.toDouble()).toFloat()
  }

  val recordedEventCount: Int
    get() = eventCount

  val recordedFrameCount: Int
    get() = frameCount

  /**
   * Session summary. Definitions (also printed in the export):
   * - Active window: time with a finger down (gesture intervals). Rates use it so
   *   idle time between gestures does not dilute them.
   * - Event interval: between consecutive delivered pointer events, only pairs
   *   where both had a pressed pointer and the gap is at most 100ms.
   * - Sample: one historical point or one pressed change in a delivered event.
   * - Frame interval: between consecutive flush frame timestamps whose gap is at
   *   most 50ms and at least 80% covered by a gesture interval.
   * - Base frame interval: 10th percentile of frame intervals, an estimate of the
   *   vsync period (8.33ms at 120Hz). Skipped vsyncs between two flushes are
   *   inferred as round(gap / base) - 1 when gap > 1.4 * base, and counted as
   *   zero-motion frames in the active step series.
   * - Angular step: sqrt(dyaw^2 + dpitch^2) applied by one flush. The active step
   *   series is every flush step with ops > 0 plus inferred zero steps, in order.
   * - Zero-motion frame: active step below [ZERO_STEP_EPSILON_DEG].
   * - CV: population standard deviation / mean of the active step series.
   * - Sample age: flush instant minus timestamp of the newest sample represented
   *   in that flush (oldest tracked separately in raw data).
   */
  fun summary(nowNanos: Long): LabMotionSummary {
    val endNanos =
      when {
        sessionEndNanos != NO_TIME -> sessionEndNanos
        isRecording -> nowNanos
        frameCount > 0 -> frameNanos[frameCount - 1]
        eventCount > 0 -> eventReceiveNanos[eventCount - 1]
        else -> sessionStartNanos
      }
    val sessionDurationMs =
      if (sessionStartNanos == NO_TIME) 0.0 else (endNanos - sessionStartNanos) / 1_000_000.0

    var activeDurationMs = 0.0
    for (i in 0 until gestureCount) {
      activeDurationMs += (gestureEndNanos[i] - gestureStartNanos[i]) / 1_000_000.0
    }
    if (openGestureStartNanos != NO_TIME) {
      activeDurationMs += (endNanos - openGestureStartNanos) / 1_000_000.0
    }

    val eventIntervalsMs = ArrayList<Double>()
    var pressedChangeTotal = 0L
    var historicalTotal = 0L
    for (i in 0 until eventCount) {
      pressedChangeTotal += eventPressedCount[i]
      historicalTotal += eventHistoricalCount[i]
      if (i > 0 && eventPressedCount[i] > 0 && eventPressedCount[i - 1] > 0) {
        val gapMs = (eventReceiveNanos[i] - eventReceiveNanos[i - 1]) / 1_000_000.0
        if (gapMs in 0.0..MAX_EVENT_INTERVAL_MS) eventIntervalsMs.add(gapMs)
      }
    }
    val sampleTotal = pressedChangeTotal + historicalTotal
    val activeSeconds = activeDurationMs / 1000.0
    val eventRateHz = if (activeSeconds > 0) eventCount / activeSeconds else Double.NaN
    val sampleRateHz = if (activeSeconds > 0) sampleTotal / activeSeconds else Double.NaN

    // Historical sample intervals, sorted copy so grouped/out-of-order batches
    // cannot produce negative intervals.
    val historicalIntervalsMs = ArrayList<Double>()
    if (historicalCount > 1) {
      val sorted = historicalUptimeMs.copyOf(historicalCount)
      sorted.sort()
      for (i in 1 until sorted.size) {
        val gap = (sorted[i] - sorted[i - 1]).toDouble()
        if (gap in 0.0..MAX_EVENT_INTERVAL_MS) historicalIntervalsMs.add(gap)
      }
    }

    val frameIntervalsMs = ArrayList<Double>()
    for (i in 1 until frameCount) {
      val gapMs = (frameNanos[i] - frameNanos[i - 1]) / 1_000_000.0
      if (gapMs in 0.0..MAX_FRAME_INTERVAL_MS && gestureCoverage(frameNanos[i - 1], frameNanos[i]) >= 0.8) {
        frameIntervalsMs.add(gapMs)
      }
    }
    val baseFrameIntervalMs = percentile(frameIntervalsMs, 10.0)

    // Active step series: flush steps plus inferred skipped-vsync zero steps.
    val stepsDeg = ArrayList<Double>()
    var zeroThenHighPairs = 0
    var previousStepWasZero = false
    var meanStepForPairs = 0.0
    run {
      val flushSteps = ArrayList<Double>()
      for (i in 0 until frameCount) {
        if (frameOpsProcessed[i] > 0) flushSteps.add(stepDeg(i))
      }
      meanStepForPairs = if (flushSteps.isEmpty()) 0.0 else flushSteps.average()
    }
    for (i in 0 until frameCount) {
      if (i > 0 && baseFrameIntervalMs.isFinite() && baseFrameIntervalMs > 0) {
        val gapMs = (frameNanos[i] - frameNanos[i - 1]) / 1_000_000.0
        if (
          gapMs > baseFrameIntervalMs * 1.4 &&
            gapMs <= MAX_FRAME_INTERVAL_MS &&
            gestureCoverage(frameNanos[i - 1], frameNanos[i]) >= 0.8
        ) {
          val skipped = (gapMs / baseFrameIntervalMs).roundToInt() - 1
          repeat(skipped.coerceAtLeast(0)) {
            stepsDeg.add(0.0)
            previousStepWasZero = true
          }
        }
      }
      if (frameOpsProcessed[i] > 0) {
        val step = stepDeg(i)
        stepsDeg.add(step)
        if (previousStepWasZero && meanStepForPairs > 0 && step > 1.5 * meanStepForPairs) {
          zeroThenHighPairs++
        }
        previousStepWasZero = step < ZERO_STEP_EPSILON_DEG
      }
    }

    val stepMean = if (stepsDeg.isEmpty()) Double.NaN else stepsDeg.average()
    val stepStdDev =
      if (stepsDeg.isEmpty() || !stepMean.isFinite()) {
        Double.NaN
      } else {
        var acc = 0.0
        for (s in stepsDeg) acc += (s - stepMean) * (s - stepMean)
        sqrt(acc / stepsDeg.size)
      }
    val stepCv =
      if (stepMean.isFinite() && stepMean > 0 && stepStdDev.isFinite()) stepStdDev / stepMean
      else Double.NaN
    val zeroFrames = stepsDeg.count { it < ZERO_STEP_EPSILON_DEG }
    val highSteps =
      if (stepMean.isFinite() && stepMean > 0) stepsDeg.count { it > 1.5 * stepMean } else 0

    val newestAgesMs = ArrayList<Double>()
    val oldestAgesMs = ArrayList<Double>()
    val flushDurationsMs = ArrayList<Double>()
    var opsTotal = 0L
    var framesOverBudget = 0
    for (i in 0 until frameCount) {
      opsTotal += frameOpsProcessed[i]
      if (!frameNewestSampleAgeMs[i].isNaN()) newestAgesMs.add(frameNewestSampleAgeMs[i].toDouble())
      if (!frameOldestSampleAgeMs[i].isNaN()) oldestAgesMs.add(frameOldestSampleAgeMs[i].toDouble())
      flushDurationsMs.add(frameFlushDurationNanos[i] / 1_000_000.0)
    }
    for (gap in frameIntervalsMs) {
      if (gap > FRAME_BUDGET_120HZ_MS * 1.5) framesOverBudget++
    }

    return LabMotionSummary(
      sessionDurationMs = sessionDurationMs,
      activeDurationMs = activeDurationMs,
      eventCount = eventCount,
      sampleCount = sampleTotal,
      historicalCount = historicalTotal,
      opCount = opCount,
      opsProcessedTotal = opsTotal,
      flushFrameCount = frameCount,
      activeStepCount = stepsDeg.size,
      gestureCount = gestureCount + if (openGestureStartNanos != NO_TIME) 1 else 0,
      overflowed = overflowed,
      eventRateHz = eventRateHz,
      sampleRateHz = sampleRateHz,
      eventIntervalP50Ms = percentile(eventIntervalsMs, 50.0),
      eventIntervalP95Ms = percentile(eventIntervalsMs, 95.0),
      eventIntervalP99Ms = percentile(eventIntervalsMs, 99.0),
      historicalIntervalP50Ms = percentile(historicalIntervalsMs, 50.0),
      historicalIntervalP95Ms = percentile(historicalIntervalsMs, 95.0),
      baseFrameIntervalMs = baseFrameIntervalMs,
      frameIntervalP50Ms = percentile(frameIntervalsMs, 50.0),
      frameIntervalP95Ms = percentile(frameIntervalsMs, 95.0),
      frameIntervalP99Ms = percentile(frameIntervalsMs, 99.0),
      frameIntervalsOverBudget = framesOverBudget,
      frameIntervalCount = frameIntervalsMs.size,
      stepMeanDeg = stepMean,
      stepP95Deg = percentile(stepsDeg, 95.0),
      stepMaxDeg = stepsDeg.maxOrNull() ?: Double.NaN,
      stepCv = stepCv,
      zeroMotionFrames = zeroFrames,
      zeroMotionPercent =
        if (stepsDeg.isEmpty()) Double.NaN else zeroFrames * 100.0 / stepsDeg.size,
      highStepCount = highSteps,
      highStepPercent =
        if (stepsDeg.isEmpty()) Double.NaN else highSteps * 100.0 / stepsDeg.size,
      zeroThenHighPairs = zeroThenHighPairs,
      sampleAgeMeanMs = if (newestAgesMs.isEmpty()) Double.NaN else newestAgesMs.average(),
      sampleAgeP95Ms = percentile(newestAgesMs, 95.0),
      sampleAgeMaxMs = newestAgesMs.maxOrNull() ?: Double.NaN,
      oldestSampleAgeP95Ms = percentile(oldestAgesMs, 95.0),
      flushDurationP50Ms = percentile(flushDurationsMs, 50.0),
      flushDurationP95Ms = percentile(flushDurationsMs, 95.0),
      flushDurationMaxMs = flushDurationsMs.maxOrNull() ?: Double.NaN,
    )
  }

  private fun stepDeg(frameIndex: Int): Double {
    val dyaw = frameDeltaYawDeg[frameIndex].toDouble()
    val dpitch = frameDeltaPitchDeg[frameIndex].toDouble()
    return sqrt(dyaw * dyaw + dpitch * dpitch)
  }

  /** Fraction of [fromNanos, toNanos] covered by recorded gesture intervals. */
  private fun gestureCoverage(fromNanos: Long, toNanos: Long): Double {
    if (toNanos <= fromNanos) return 0.0
    var covered = 0L
    for (i in 0 until gestureCount) {
      val overlapStart = maxOf(fromNanos, gestureStartNanos[i])
      val overlapEnd = minOf(toNanos, gestureEndNanos[i])
      if (overlapEnd > overlapStart) covered += overlapEnd - overlapStart
    }
    if (openGestureStartNanos != NO_TIME) {
      val overlapStart = maxOf(fromNanos, openGestureStartNanos)
      if (toNanos > overlapStart) covered += toNanos - overlapStart
    }
    return covered.toDouble() / (toNanos - fromNanos).toDouble()
  }

  fun exportText(nowNanos: Long): String {
    val s = summary(nowNanos)
    val sb = StringBuilder()
    sb.appendLine("# Dipe Libris 3D Lab motion diagnostics (temporary, debug only)")
    sb.appendLine("# Time bases: receive/enqueue/flush = System.nanoTime; sample uptime = SystemClock.uptimeMillis;")
    sb.appendLine("# frame_time_nanos = withFrameNanos frame time. Ages use the session-start clock offset.")
    sb.appendLine("# Zero-motion frame: active angular step < $ZERO_STEP_EPSILON_DEG deg, including inferred skipped vsyncs.")
    sb.appendLine("# Active window: finger-down gesture intervals. Frame interval: flush-to-flush gap <= 50ms")
    sb.appendLine("# with >=80% gesture coverage. Base frame interval: p10 of frame intervals (vsync estimate).")
    sb.appendLine()
    sb.appendLine("== SUMMARY ==")
    sb.append(s.toText())
    sb.appendLine()
    sb.appendLine("== EVENTS CSV ==")
    sb.appendLine(
      "index,receive_nanos,event_uptime_ms,previous_uptime_ms,pressed_count,change_count," +
        "historical_count,historical_first_uptime_ms,historical_last_uptime_ms,delta_x_px,delta_y_px"
    )
    for (i in 0 until eventCount) {
      sb.append(i).append(',').append(eventReceiveNanos[i]).append(',')
        .append(eventUptimeMs[i]).append(',').append(eventPreviousUptimeMs[i]).append(',')
        .append(eventPressedCount[i]).append(',').append(eventChangeCount[i]).append(',')
        .append(eventHistoricalCount[i]).append(',')
        .append(eventHistoricalFirstUptimeMs[i]).append(',')
        .append(eventHistoricalLastUptimeMs[i]).append(',')
        .append(fmt(eventDeltaXPx[i].toDouble())).append(',')
        .append(fmt(eventDeltaYPx[i].toDouble())).appendLine()
    }
    sb.appendLine()
    sb.appendLine("== HISTORICAL SAMPLE UPTIME MS CSV ==")
    sb.appendLine("index,uptime_ms")
    for (i in 0 until historicalCount) {
      sb.append(i).append(',').append(historicalUptimeMs[i]).appendLine()
    }
    sb.appendLine()
    sb.appendLine("== QUEUE OPS CSV ==")
    sb.appendLine("index,enqueue_nanos,type,delta_x_px,delta_y_px,sample_uptime_ms")
    for (i in 0 until opCount) {
      sb.append(i).append(',').append(opEnqueueNanos[i]).append(',')
        .append(if (opType[i] == OP_ORBIT) "orbit" else "pinch").append(',')
        .append(fmt(opDeltaXPx[i].toDouble())).append(',')
        .append(fmt(opDeltaYPx[i].toDouble())).append(',')
        .append(opSampleUptimeMs[i]).appendLine()
    }
    sb.appendLine()
    sb.appendLine("== FLUSH FRAMES CSV ==")
    sb.appendLine(
      "index,frame_time_nanos,flush_start_nanos,flush_duration_ms,ops_processed," +
        "delta_yaw_deg,delta_pitch_deg,step_deg,newest_sample_age_ms,oldest_sample_age_ms,interacting"
    )
    for (i in 0 until frameCount) {
      sb.append(i).append(',').append(frameNanos[i]).append(',')
        .append(frameFlushStartNanos[i]).append(',')
        .append(fmt(frameFlushDurationNanos[i] / 1_000_000.0)).append(',')
        .append(frameOpsProcessed[i]).append(',')
        .append(fmt(frameDeltaYawDeg[i].toDouble())).append(',')
        .append(fmt(frameDeltaPitchDeg[i].toDouble())).append(',')
        .append(fmt(stepDeg(i))).append(',')
        .append(fmt(frameNewestSampleAgeMs[i].toDouble())).append(',')
        .append(fmt(frameOldestSampleAgeMs[i].toDouble())).append(',')
        .append(if (frameInteracting[i]) 1 else 0).appendLine()
    }
    sb.appendLine()
    sb.appendLine("== GESTURE INTERVALS CSV ==")
    sb.appendLine("index,start_nanos,end_nanos,duration_ms")
    for (i in 0 until gestureCount) {
      sb.append(i).append(',').append(gestureStartNanos[i]).append(',')
        .append(gestureEndNanos[i]).append(',')
        .append(fmt((gestureEndNanos[i] - gestureStartNanos[i]) / 1_000_000.0)).appendLine()
    }
    return sb.toString()
  }

  companion object {
    const val OP_ORBIT: Int = 0
    const val OP_PINCH: Int = 1
    const val NO_TIME: Long = Long.MIN_VALUE
    const val ZERO_STEP_EPSILON_DEG: Double = 0.001
    const val FRAME_BUDGET_120HZ_MS: Double = 8.333
    private const val MAX_EVENT_INTERVAL_MS: Double = 100.0
    private const val MAX_FRAME_INTERVAL_MS: Double = 50.0
    private const val DEFAULT_EVENT_CAPACITY: Int = 32768
    private const val DEFAULT_OP_CAPACITY: Int = 32768
    private const val DEFAULT_FRAME_CAPACITY: Int = 32768
    private const val DEFAULT_HISTORICAL_CAPACITY: Int = 98304
    private const val DEFAULT_GESTURE_CAPACITY: Int = 4096
  }
}

data class LabMotionSummary(
  val sessionDurationMs: Double,
  val activeDurationMs: Double,
  val eventCount: Int,
  val sampleCount: Long,
  val historicalCount: Long,
  val opCount: Int,
  val opsProcessedTotal: Long,
  val flushFrameCount: Int,
  val activeStepCount: Int,
  val gestureCount: Int,
  val overflowed: Boolean,
  val eventRateHz: Double,
  val sampleRateHz: Double,
  val eventIntervalP50Ms: Double,
  val eventIntervalP95Ms: Double,
  val eventIntervalP99Ms: Double,
  val historicalIntervalP50Ms: Double,
  val historicalIntervalP95Ms: Double,
  val baseFrameIntervalMs: Double,
  val frameIntervalP50Ms: Double,
  val frameIntervalP95Ms: Double,
  val frameIntervalP99Ms: Double,
  val frameIntervalsOverBudget: Int,
  val frameIntervalCount: Int,
  val stepMeanDeg: Double,
  val stepP95Deg: Double,
  val stepMaxDeg: Double,
  val stepCv: Double,
  val zeroMotionFrames: Int,
  val zeroMotionPercent: Double,
  val highStepCount: Int,
  val highStepPercent: Double,
  val zeroThenHighPairs: Int,
  val sampleAgeMeanMs: Double,
  val sampleAgeP95Ms: Double,
  val sampleAgeMaxMs: Double,
  val oldestSampleAgeP95Ms: Double,
  val flushDurationP50Ms: Double,
  val flushDurationP95Ms: Double,
  val flushDurationMaxMs: Double,
) {
  fun toText(): String {
    val sb = StringBuilder()
    sb.appendLine("session_duration_ms=${fmt(sessionDurationMs)}")
    sb.appendLine("active_gesture_duration_ms=${fmt(activeDurationMs)}")
    sb.appendLine("gestures=$gestureCount")
    sb.appendLine("pointer_events=$eventCount")
    sb.appendLine("samples_incl_historical=$sampleCount")
    sb.appendLine("historical_points=$historicalCount")
    sb.appendLine("queue_ops_enqueued=$opCount")
    sb.appendLine("queue_ops_processed=$opsProcessedTotal")
    sb.appendLine("flush_frames=$flushFrameCount")
    sb.appendLine("active_steps_incl_inferred_zero=$activeStepCount")
    sb.appendLine("overflowed=$overflowed")
    sb.appendLine("event_rate_hz_active=${fmt(eventRateHz)}")
    sb.appendLine("sample_rate_hz_active=${fmt(sampleRateHz)}")
    sb.appendLine("event_interval_ms_p50=${fmt(eventIntervalP50Ms)}")
    sb.appendLine("event_interval_ms_p95=${fmt(eventIntervalP95Ms)}")
    sb.appendLine("event_interval_ms_p99=${fmt(eventIntervalP99Ms)}")
    sb.appendLine("historical_interval_ms_p50=${fmt(historicalIntervalP50Ms)}")
    sb.appendLine("historical_interval_ms_p95=${fmt(historicalIntervalP95Ms)}")
    sb.appendLine("base_frame_interval_ms_est=${fmt(baseFrameIntervalMs)}")
    sb.appendLine("frame_interval_ms_p50=${fmt(frameIntervalP50Ms)}")
    sb.appendLine("frame_interval_ms_p95=${fmt(frameIntervalP95Ms)}")
    sb.appendLine("frame_interval_ms_p99=${fmt(frameIntervalP99Ms)}")
    sb.appendLine("frame_intervals_count=$frameIntervalCount")
    sb.appendLine("frame_intervals_over_1p5x_8p33ms=$frameIntervalsOverBudget")
    sb.appendLine("angular_step_deg_mean=${fmt(stepMeanDeg)}")
    sb.appendLine("angular_step_deg_p95=${fmt(stepP95Deg)}")
    sb.appendLine("angular_step_deg_max=${fmt(stepMaxDeg)}")
    sb.appendLine("angular_step_cv=${fmt(stepCv)}")
    sb.appendLine("zero_motion_frames=$zeroMotionFrames")
    sb.appendLine("zero_motion_percent=${fmt(zeroMotionPercent)}")
    sb.appendLine("steps_over_1p5x_mean=$highStepCount")
    sb.appendLine("steps_over_1p5x_mean_percent=${fmt(highStepPercent)}")
    sb.appendLine("zero_then_high_pairs=$zeroThenHighPairs")
    sb.appendLine("newest_sample_age_ms_mean=${fmt(sampleAgeMeanMs)}")
    sb.appendLine("newest_sample_age_ms_p95=${fmt(sampleAgeP95Ms)}")
    sb.appendLine("newest_sample_age_ms_max=${fmt(sampleAgeMaxMs)}")
    sb.appendLine("oldest_sample_age_ms_p95=${fmt(oldestSampleAgeP95Ms)}")
    sb.appendLine("flush_duration_ms_p50=${fmt(flushDurationP50Ms)}")
    sb.appendLine("flush_duration_ms_p95=${fmt(flushDurationP95Ms)}")
    sb.appendLine("flush_duration_ms_max=${fmt(flushDurationMaxMs)}")
    return sb.toString()
  }
}

internal fun fmt(value: Double): String =
  if (value.isNaN() || value.isInfinite()) "na" else String.format(Locale.US, "%.3f", value)

/** Nearest-rank percentile; NaN for empty input. */
internal fun percentile(values: List<Double>, percent: Double): Double {
  if (values.isEmpty()) return Double.NaN
  val sorted = values.sorted()
  val rank = (percent / 100.0 * sorted.size).let { kotlin.math.ceil(it).toInt() }
  return sorted[(rank - 1).coerceIn(0, sorted.lastIndex)]
}

/** Signed smallest angular difference from [fromDeg] to [toDeg], in [-180, 180]. */
internal fun angularDeltaDeg(fromDeg: Float, toDeg: Float): Float {
  var delta = (toDeg - fromDeg) % 360f
  if (delta > 180f) delta -= 360f
  if (delta < -180f) delta += 360f
  return if (abs(delta) == 0f) 0f else delta
}
