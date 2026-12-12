package com.example.core.sensory

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import androidx.annotation.RawRes
import androidx.core.content.ContextCompat
import com.example.R
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

enum class SoundAsset(
  @param:RawRes val resId: Int,
  val volume: Float,
  val priority: Int,
) {
  NAV_TICK(R.raw.sfx_nav_tick, volume = 0.58f, priority = 1),
  FILTER_TAP(R.raw.sfx_filter_tap, volume = 0.55f, priority = 1),
  STEP_TICK(R.raw.sfx_step_tick, volume = 0.52f, priority = 1),
  EDITION_SLIDE(R.raw.sfx_edition_slide, volume = 0.62f, priority = 1),
  SHEET_OPEN(R.raw.sfx_sheet_open, volume = 0.56f, priority = 1),
  BOOK_OPEN(R.raw.sfx_book_open, volume = 0.70f, priority = 2),
  COVER_TURN(R.raw.sfx_cover_turn, volume = 0.72f, priority = 2),
  COVER_RETURN(R.raw.sfx_cover_return, volume = 0.58f, priority = 1),
  PROGRESS_SAVE(R.raw.sfx_progress_save, volume = 0.76f, priority = 2),
  FAVORITE_ON(R.raw.sfx_favorite_on, volume = 0.74f, priority = 2),
  FAVORITE_OFF(R.raw.sfx_favorite_off, volume = 0.62f, priority = 2),
  BOOK_ADDED(R.raw.sfx_book_added, volume = 0.78f, priority = 3),
  NOTE_SAVED(R.raw.sfx_note_saved, volume = 0.72f, priority = 2),
  READING_COMPLETE(R.raw.sfx_reading_complete, volume = 0.84f, priority = 3),
  GENTLE_ERROR(R.raw.sfx_gentle_error, volume = 0.70f, priority = 3),
}

interface SoundEngine {
  fun preload()

  fun play(asset: SoundAsset): Boolean

  fun release()
}

class SoundPoolAudioEngine(
  context: Context,
  ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : SoundEngine {

  private val appContext = context.applicationContext
  private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
  private val audioManager =
    runCatching { appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }.getOrNull()

  private val preloadStarted = AtomicBoolean(false)
  private val ringerReceiverRegistered = AtomicBoolean(false)
  private val released = AtomicBoolean(false)
  private val soundIds = ConcurrentHashMap<SoundAsset, Int>()
  private val loadedSampleIds = ConcurrentHashMap<Int, Boolean>()

  @Volatile private var soundPool: SoundPool? = null
  @Volatile private var cachedRingerAllowed: Boolean = true

  private val ringerModeReceiver =
    object : BroadcastReceiver() {
      override fun onReceive(context: Context?, intent: Intent?) {
        if (intent?.action != AudioManager.RINGER_MODE_CHANGED_ACTION) return
        val mode = intent.getIntExtra(AudioManager.EXTRA_RINGER_MODE, AudioManager.RINGER_MODE_NORMAL)
        cachedRingerAllowed = mode == AudioManager.RINGER_MODE_NORMAL
      }
    }

  override fun preload() {
    if (released.get() || !preloadStarted.compareAndSet(false, true)) return
    scope.launch {
      if (released.get()) return@launch
      registerRingerReceiver()
      refreshRingerAllowed()
      val pool =
        runCatching {
            val attrs =
              AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            SoundPool.Builder()
              .setMaxStreams(MAX_CONCURRENT_STREAMS)
              .setAudioAttributes(attrs)
              .build()
          }
          .getOrNull() ?: return@launch

      pool.setOnLoadCompleteListener { _, sampleId, status ->
        if (status == 0) {
          loadedSampleIds[sampleId] = true
        }
      }
      soundPool = pool

      SoundAsset.entries.forEach { asset ->
        if (released.get()) return@forEach
        runCatching {
          val id = pool.load(appContext, asset.resId, 1)
          if (id > 0) {
            soundIds[asset] = id
          }
        }
      }
    }
  }

  override fun play(asset: SoundAsset): Boolean {
    if (released.get() || !cachedRingerAllowed) return false
    val pool =
      soundPool ?: run {
        preload()
        return false
      }
    val sampleId = soundIds[asset] ?: return false
    if (loadedSampleIds[sampleId] != true) return false

    // Dispatch AudioManager check and SoundPool playback off the Main thread to avoid
    // synchronous Binder IPC during the initial animation frame of a tap.
    scope.launch {
      if (released.get() || !isSystemAudioPermitted()) return@launch
      runCatching {
        pool.play(
          sampleId,
          asset.volume,
          asset.volume,
          asset.priority,
          0,
          1.0f,
        )
      }
    }
    return true
  }

  private fun registerRingerReceiver() {
    if (!ringerReceiverRegistered.compareAndSet(false, true)) return
    runCatching {
      ContextCompat.registerReceiver(
        appContext,
        ringerModeReceiver,
        IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION),
        ContextCompat.RECEIVER_NOT_EXPORTED,
      )
    }.onFailure {
      ringerReceiverRegistered.set(false)
    }
  }

  private fun refreshRingerAllowed(): Boolean {
    val manager = audioManager ?: return true
    val allowed =
      runCatching { manager.ringerMode == AudioManager.RINGER_MODE_NORMAL }.getOrDefault(true)
    cachedRingerAllowed = allowed
    return allowed
  }

  private fun isSystemAudioPermitted(): Boolean {
    val manager = audioManager ?: return true
    val ringerAllowed = refreshRingerAllowed()
    val callModeNormal = runCatching { manager.mode == AudioManager.MODE_NORMAL }.getOrDefault(true)
    return ringerAllowed && callModeNormal
  }

  override fun release() {
    if (!released.compareAndSet(false, true)) return
    if (ringerReceiverRegistered.compareAndSet(true, false)) {
      runCatching { appContext.unregisterReceiver(ringerModeReceiver) }
    }
    scope.cancel()
    loadedSampleIds.clear()
    soundIds.clear()
    runCatching { soundPool?.release() }
    soundPool = null
  }

  private companion object {
    const val MAX_CONCURRENT_STREAMS = 3
  }
}
