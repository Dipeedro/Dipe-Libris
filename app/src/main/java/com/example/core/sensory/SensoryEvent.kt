package com.example.core.sensory

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView

/**
 * Typed semantic sensory events across Dipe Libris.
 * Screens emit user-intent events; mapping to concrete haptics and audio lives centrally.
 */
sealed interface SensoryEvent {
  data object NavTabSelected : SensoryEvent
  data object FilterChipToggled : SensoryEvent
  data object BookOpened : SensoryEvent
  data object CoverFlippedForward : SensoryEvent
  data object CoverReturned : SensoryEvent
  data object EditionPaged : SensoryEvent
  data object ProgressStepped : SensoryEvent
  data object ProgressSaved : SensoryEvent
  data class FavoriteToggled(val isFavorite: Boolean) : SensoryEvent
  data object BookAdded : SensoryEvent
  data object IsbnDetected : SensoryEvent
  data object NoteSaved : SensoryEvent
  data object ReadingCompleted : SensoryEvent
  data object ValidationRejected : SensoryEvent
  data object SheetOpened : SensoryEvent
}

interface SensoryFeedbackController {
  fun preload()

  fun attachHostView(view: View)

  fun detachHostView(view: View)

  fun dispatch(event: SensoryEvent, anchorView: View? = null)

  fun release()
}

object NoOpSensoryFeedbackController : SensoryFeedbackController {
  override fun preload() = Unit

  override fun attachHostView(view: View) = Unit

  override fun detachHostView(view: View) = Unit

  override fun dispatch(event: SensoryEvent, anchorView: View?) = Unit

  override fun release() = Unit
}

val LocalSensoryFeedback =
  staticCompositionLocalOf<SensoryFeedbackController> { NoOpSensoryFeedbackController }

/**
 * Convenience dispatcher bound to the active [LocalView] and [LocalSensoryFeedback].
 * Safe to invoke from click handlers, snackbar/sheet callbacks, and motion edge latches.
 */
@Composable
fun rememberSensoryDispatcher(): (SensoryEvent) -> Unit {
  val controller = LocalSensoryFeedback.current
  val view = LocalView.current
  return remember(controller, view) {
    { event -> controller.dispatch(event, anchorView = view) }
  }
}
