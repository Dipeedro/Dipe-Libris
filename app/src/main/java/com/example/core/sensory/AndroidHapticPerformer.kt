package com.example.core.sensory

import android.content.Context
import android.os.Build
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View

enum class HapticCue {
  LIGHT_TICK,
  CONTEXT_TAP,
  GESTURE_END,
  CONFIRM,
  REJECT,
}

interface HapticPerformer {
  fun perform(cue: HapticCue, anchorView: View?): Boolean
}

class AndroidHapticPerformer(context: Context) : HapticPerformer {

  private val appContext = context.applicationContext

  private val hasHardwareVibrator: Boolean by lazy {
    runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          val manager =
            appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
          manager?.defaultVibrator?.hasVibrator() ?: true
        } else {
          @Suppress("DEPRECATION")
          val vibrator = appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
          vibrator?.hasVibrator() ?: true
        }
      }
      .getOrDefault(true)
  }

  override fun perform(cue: HapticCue, anchorView: View?): Boolean {
    val view = anchorView ?: return false
    if (!hasHardwareVibrator) return false
    val constant = resolveHapticConstant(cue, Build.VERSION.SDK_INT)
    return runCatching {
        // Passing flags = 0 respects Android system touch feedback & accessibility settings.
        view.performHapticFeedback(constant)
      }
      .getOrDefault(false)
  }

  companion object {
    internal fun resolveHapticConstant(cue: HapticCue, sdkInt: Int): Int =
      when (cue) {
        HapticCue.LIGHT_TICK -> HapticFeedbackConstants.CLOCK_TICK
        HapticCue.CONTEXT_TAP -> HapticFeedbackConstants.CONTEXT_CLICK
        HapticCue.GESTURE_END ->
          if (sdkInt >= Build.VERSION_CODES.R) HapticFeedbackConstants.GESTURE_END
          else HapticFeedbackConstants.CONTEXT_CLICK
        HapticCue.CONFIRM ->
          if (sdkInt >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM
          else HapticFeedbackConstants.VIRTUAL_KEY
        HapticCue.REJECT ->
          if (sdkInt >= Build.VERSION_CODES.R) HapticFeedbackConstants.REJECT
          else HapticFeedbackConstants.CONTEXT_CLICK
      }
  }
}
