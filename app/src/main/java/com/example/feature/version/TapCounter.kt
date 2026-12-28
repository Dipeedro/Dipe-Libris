package com.example.feature.version

/**
 * Seven-tap unlock state machine. Pure and clock-injected for tests.
 * No feedback of any kind is produced while counting; reaching the
 * target emits a single unlock and resets, so leaving Dev Mode always
 * requires seven fresh taps.
 */
class TapCounter(
  private val targetTaps: Int = 7,
  private val windowMs: Long = 1_500L,
  private val clock: () -> Long,
) {
  private var count: Int = 0
  private var lastTapAtMs: Long? = null

  val currentCount: Int get() = count

  /** Returns true exactly once, on the tap that completes the sequence. */
  fun onTap(): Boolean {
    val now = clock()
    val last = lastTapAtMs
    count = if (last == null || now - last > windowMs) 1 else count + 1
    lastTapAtMs = now
    if (count >= targetTaps) {
      reset()
      return true
    }
    return false
  }

  fun reset() {
    count = 0
    lastTapAtMs = null
  }
}
