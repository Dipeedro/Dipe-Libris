package com.example.core.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ObserverModifierNode
import androidx.compose.ui.node.SemanticsModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateSemantics
import androidx.compose.ui.node.observeReads
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Centralized cinematic motion utilities and animation helpers for Dipe Libris.
 * Respects system and theme reduce-motion configuration.
 */
object DipeMotion {

  val MicroPressScaleKey = SemanticsPropertyKey<Float>("MicroPressScale")

  /**
   * Keeps production free of per-frame semantics invalidation during press scale interpolation.
   * Settled press/release/snap values are always published; UI tests inspecting mid-flight scale
   * strictly through semantics can opt in temporarily.
   */
  internal var reportInFlightPressScaleSemantics: Boolean = false

  /**
   * Remembers and runs an entrance animation progress value (0f to 1f),
   * instantly snapping to 1f when reduce-motion is enabled.
   */
  @Composable
  fun rememberEntranceProgress(
    key: Any? = null,
    enabled: Boolean = true,
    durationMillis: Int = 320,
  ): Float {
    val motion = DipeTheme.motion
    val animatable = remember(key) { Animatable(if (motion.reduceMotion || !enabled) 1f else 0f) }

    LaunchedEffect(key, motion.reduceMotion, enabled) {
      if (motion.reduceMotion || !enabled) {
        animatable.snapTo(1f)
      } else {
        animatable.animateTo(
          targetValue = 1f,
          animationSpec = motion.standardTween(durationMillis),
        )
      }
    }
    return animatable.value
  }

  /**
   * Applies subtle parallax translation to editorial sections or background layers,
   * completely bypassed when reduce-motion is active.
   */
  fun Modifier.editorialParallax(
    offsetProvider: () -> Float,
    maxOffset: Dp = 12.dp,
  ): Modifier = composed {
    val motion = DipeTheme.motion
    if (motion.reduceMotion) {
      this
    } else {
      this.graphicsLayer {
        val progress = offsetProvider().coerceIn(-1f, 1f)
        translationY = progress * maxOffset.toPx()
      }
    }
  }

  /**
   * Applies a responsive micro-interaction scale feedback for press and selection states.
   * Implemented via [Modifier.Node] so scale interpolation runs purely inside the graphics-layer
   * placement pass without modifier subcomposition or per-frame recomposition/semantics churn.
   * Snaps immediately to the target state without interpolation when reduce-motion is active.
   */
  fun Modifier.microPressScale(
    isPressed: Boolean,
    scaleDown: Float = 0.96f,
    onScaleChanged: ((Float) -> Unit)? = null,
  ): Modifier =
    this.then(
      MicroPressScaleElement(
        isPressed = isPressed,
        scaleDown = scaleDown,
        onScaleChanged = onScaleChanged,
      )
    )
}

private class MicroPressScaleElement(
  private val isPressed: Boolean,
  private val scaleDown: Float,
  private val onScaleChanged: ((Float) -> Unit)?,
) : ModifierNodeElement<MicroPressScaleNode>() {

  override fun create(): MicroPressScaleNode =
    MicroPressScaleNode(
      isPressed = isPressed,
      scaleDown = scaleDown,
      onScaleChanged = onScaleChanged,
    )

  override fun update(node: MicroPressScaleNode) {
    node.updateParams(
      isPressed = isPressed,
      scaleDown = scaleDown,
      onScaleChanged = onScaleChanged,
    )
  }

  override fun InspectorInfo.inspectableProperties() {
    name = "microPressScale"
    properties["isPressed"] = isPressed
    properties["scaleDown"] = scaleDown
  }

  // Always invoke update() when the modifier's enclosing scope recomposes so flips of the
  // staticCompositionLocalOf LocalDipeMotion are observed immediately on Compose 1.7.x;
  // MicroPressScaleNode.updateParams() is an O(1) primitive check when nothing changed.
  override fun equals(other: Any?): Boolean = false

  override fun hashCode(): Int = System.identityHashCode(this)
}

private class MicroPressScaleNode(
  private var isPressed: Boolean,
  private var scaleDown: Float,
  private var onScaleChanged: ((Float) -> Unit)?,
) :
  Modifier.Node(),
  LayoutModifierNode,
  CompositionLocalConsumerModifierNode,
  ObserverModifierNode,
  SemanticsModifierNode {

  private var motionConfig: DipeMotionConfig = DipeMotionConfig(reduceMotion = false)
  private val animatable = Animatable(if (isPressed) scaleDown else 1f)
  // Non-snapshot backing field prevents reading Animatable state during applySemantics().
  private var reportedScale: Float = animatable.value
  private var lastTargetScale: Float = animatable.value
  private var lastReduceMotion: Boolean = false
  private var animationJob: Job? = null

  private fun targetScale(): Float = if (isPressed) scaleDown else 1f

  private fun refreshMotionConfig() {
    observeReads { motionConfig = currentValueOf(LocalDipeMotion) }
  }

  override fun onAttach() {
    refreshMotionConfig()
    val initial = targetScale()
    lastTargetScale = initial
    lastReduceMotion = motionConfig.reduceMotion
    reportedScale = initial
    if (animatable.value != initial) {
      animationJob?.cancel()
      animationJob =
        coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
          animatable.snapTo(initial)
        }
    }
    onScaleChanged?.invoke(initial)
    invalidateSemantics()
  }

  override fun onDetach() {
    animationJob?.cancel()
    animationJob = null
  }

  override fun onObservedReadsChanged() {
    val previousReduceMotion = motionConfig.reduceMotion
    refreshMotionConfig()
    if (motionConfig.reduceMotion != previousReduceMotion) {
      syncScaleIfNeeded(force = true)
    }
  }

  fun updateParams(
    isPressed: Boolean,
    scaleDown: Float,
    onScaleChanged: ((Float) -> Unit)?,
  ) {
    this.isPressed = isPressed
    this.scaleDown = scaleDown
    this.onScaleChanged = onScaleChanged
    if (isAttached) {
      refreshMotionConfig()
      syncScaleIfNeeded(force = false)
    }
  }

  private fun syncScaleIfNeeded(force: Boolean) {
    val target = targetScale()
    val reduceMotion = motionConfig.reduceMotion
    if (!force && target == lastTargetScale && reduceMotion == lastReduceMotion) {
      return
    }
    lastTargetScale = target
    lastReduceMotion = reduceMotion
    animationJob?.cancel()
    if (reduceMotion) {
      reportedScale = target
      animationJob =
        coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
          animatable.snapTo(target)
        }
      onScaleChanged?.invoke(target)
      invalidateSemantics()
    } else {
      val spec = motionConfig.microInteractionSpec<Float>()
      animationJob =
        coroutineScope.launch {
          animatable.animateTo(
            targetValue = target,
            animationSpec = spec,
            block = {
              reportedScale = value
              onScaleChanged?.invoke(value)
              if (DipeMotion.reportInFlightPressScaleSemantics) {
                invalidateSemantics()
              }
            },
          )
          reportedScale = animatable.value
          onScaleChanged?.invoke(animatable.value)
          invalidateSemantics()
        }
    }
  }

  override fun MeasureScope.measure(
    measurable: Measurable,
    constraints: Constraints,
  ): MeasureResult {
    val placeable = measurable.measure(constraints)
    return layout(placeable.width, placeable.height) {
      placeable.placeWithLayer(0, 0) {
        val scale = animatable.value
        scaleX = scale
        scaleY = scale
      }
    }
  }

  override fun SemanticsPropertyReceiver.applySemantics() {
    this[DipeMotion.MicroPressScaleKey] = reportedScale
  }
}
