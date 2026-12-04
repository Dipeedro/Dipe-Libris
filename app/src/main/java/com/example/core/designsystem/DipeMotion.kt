package com.example.core.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Centralized cinematic motion utilities and animation helpers for Dipe Libris.
 * Respects system and theme reduce-motion configuration.
 */
object DipeMotion {

  val MicroPressScaleKey = SemanticsPropertyKey<Float>("MicroPressScale")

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
   * Smoothly animates scale using [DipeMotionConfig.microInteractionSpec].
   * Snaps immediately to the target state without interpolation when reduce-motion is active.
   */
  fun Modifier.microPressScale(
    isPressed: Boolean,
    scaleDown: Float = 0.96f,
    onScaleChanged: ((Float) -> Unit)? = null,
  ): Modifier = composed {
    val motion = DipeTheme.motion
    val targetScale = if (isPressed) scaleDown else 1f
    val animatable = remember { Animatable(targetScale) }

    LaunchedEffect(targetScale, motion.reduceMotion) {
      if (motion.reduceMotion) {
        animatable.snapTo(targetScale)
        onScaleChanged?.invoke(targetScale)
      } else {
        animatable.animateTo(
          targetValue = targetScale,
          animationSpec = motion.microInteractionSpec(),
          block = {
            onScaleChanged?.invoke(value)
          },
        )
        onScaleChanged?.invoke(animatable.value)
      }
    }

    LaunchedEffect(Unit) {
      onScaleChanged?.invoke(animatable.value)
    }

    this
      .semantics {
        set(MicroPressScaleKey, animatable.value)
      }
      .graphicsLayer {
        scaleX = animatable.value
        scaleY = animatable.value
      }
  }
}
