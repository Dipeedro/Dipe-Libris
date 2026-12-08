package com.example.core.sensory

import android.os.SystemClock
import android.view.View
import com.example.core.data.local.preferences.PreferencesRepository
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

internal data class SensorySpec(
  val hapticCue: HapticCue?,
  val soundAsset: SoundAsset?,
  val cooldownMs: Long,
)

class AndroidSensoryFeedbackController(
  private val preferencesRepository: PreferencesRepository,
  private val soundEngine: SoundEngine,
  private val hapticPerformer: HapticPerformer,
  private val uptimeMillisProvider: () -> Long = { SystemClock.uptimeMillis() },
) : SensoryFeedbackController {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  @Volatile private var soundEffectsEnabled: Boolean = true
  @Volatile private var hapticFeedbackEnabled: Boolean = true
  @Volatile private var hostViewRef: WeakReference<View>? = null

  private val lastPlayedAtByKey = ConcurrentHashMap<String, Long>()

  init {
    scope.launch {
      preferencesRepository.preferences.collect { prefs ->
        soundEffectsEnabled = prefs.soundEffectsEnabled
        hapticFeedbackEnabled = prefs.hapticFeedbackEnabled
        if (prefs.soundEffectsEnabled) {
          soundEngine.preload()
        }
      }
    }
  }

  override fun preload() {
    if (soundEffectsEnabled) {
      soundEngine.preload()
    }
  }

  override fun attachHostView(view: View) {
    hostViewRef = WeakReference(view)
  }

  override fun detachHostView(view: View) {
    if (hostViewRef?.get() === view) {
      hostViewRef = null
    }
  }

  override fun dispatch(event: SensoryEvent, anchorView: View?) {
    if (!soundEffectsEnabled && !hapticFeedbackEnabled) return
    val spec = specFor(event)
    val key = cooldownKeyFor(event)
    val nowMs = uptimeMillisProvider()
    val previousMs = lastPlayedAtByKey[key]
    if (previousMs != null && (nowMs - previousMs) < spec.cooldownMs) {
      return
    }
    lastPlayedAtByKey[key] = nowMs

    if (hapticFeedbackEnabled && spec.hapticCue != null) {
      val resolvedView = anchorView ?: hostViewRef?.get()
      hapticPerformer.perform(spec.hapticCue, resolvedView)
    }
    if (soundEffectsEnabled && spec.soundAsset != null) {
      soundEngine.play(spec.soundAsset)
    }
  }

  override fun release() {
    hostViewRef = null
    lastPlayedAtByKey.clear()
    scope.cancel()
    soundEngine.release()
  }

  internal companion object {
    fun cooldownKeyFor(event: SensoryEvent): String =
      when (event) {
        is SensoryEvent.FavoriteToggled -> "FavoriteToggled"
        else -> event::class.simpleName ?: "SensoryEvent"
      }

    fun specFor(event: SensoryEvent): SensorySpec =
      when (event) {
        SensoryEvent.NavTabSelected ->
          SensorySpec(HapticCue.LIGHT_TICK, SoundAsset.NAV_TICK, cooldownMs = 80L)
        SensoryEvent.FilterChipToggled ->
          SensorySpec(HapticCue.LIGHT_TICK, SoundAsset.FILTER_TAP, cooldownMs = 60L)
        SensoryEvent.BookOpened ->
          SensorySpec(HapticCue.CONTEXT_TAP, SoundAsset.BOOK_OPEN, cooldownMs = 220L)
        SensoryEvent.CoverFlippedForward ->
          SensorySpec(HapticCue.GESTURE_END, SoundAsset.COVER_TURN, cooldownMs = 140L)
        SensoryEvent.CoverReturned ->
          SensorySpec(null, SoundAsset.COVER_RETURN, cooldownMs = 140L)
        SensoryEvent.EditionPaged ->
          SensorySpec(HapticCue.LIGHT_TICK, SoundAsset.EDITION_SLIDE, cooldownMs = 90L)
        SensoryEvent.ProgressStepped ->
          SensorySpec(HapticCue.LIGHT_TICK, SoundAsset.STEP_TICK, cooldownMs = 45L)
        SensoryEvent.ProgressSaved ->
          SensorySpec(HapticCue.CONFIRM, SoundAsset.PROGRESS_SAVE, cooldownMs = 180L)
        is SensoryEvent.FavoriteToggled ->
          SensorySpec(
            hapticCue = if (event.isFavorite) HapticCue.CONTEXT_TAP else HapticCue.LIGHT_TICK,
            soundAsset = if (event.isFavorite) SoundAsset.FAVORITE_ON else SoundAsset.FAVORITE_OFF,
            cooldownMs = 100L,
          )
        SensoryEvent.BookAdded ->
          SensorySpec(HapticCue.CONFIRM, SoundAsset.BOOK_ADDED, cooldownMs = 180L)
        SensoryEvent.IsbnDetected ->
          SensorySpec(HapticCue.CONFIRM, SoundAsset.BOOK_ADDED, cooldownMs = 300L)
        SensoryEvent.NoteSaved ->
          SensorySpec(HapticCue.CONFIRM, SoundAsset.NOTE_SAVED, cooldownMs = 180L)
        SensoryEvent.ReadingCompleted ->
          SensorySpec(HapticCue.CONFIRM, SoundAsset.READING_COMPLETE, cooldownMs = 240L)
        SensoryEvent.ValidationRejected ->
          SensorySpec(HapticCue.REJECT, SoundAsset.GENTLE_ERROR, cooldownMs = 220L)
        SensoryEvent.SheetOpened ->
          SensorySpec(null, SoundAsset.SHEET_OPEN, cooldownMs = 180L)
      }
  }
}
