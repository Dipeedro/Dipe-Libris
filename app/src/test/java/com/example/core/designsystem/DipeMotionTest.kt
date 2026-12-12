package com.example.core.designsystem

import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.example.core.designsystem.DipeMotion.microPressScale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DipeMotionTest {

  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun defaultMotionConfigProvidesSemanticSpecsWithoutReduceMotion() {
    val motion = DipeMotionConfig(reduceMotion = false)

    assertEquals(320, motion.coverRevealDuration)
    assertEquals(450, motion.bookTurnDuration)
    assertEquals(360, motion.sharedCoverDuration)
    assertEquals(280, motion.sectionEntranceDuration)
    assertEquals(12.dp, motion.parallaxMaxOffsetDp)
    assertEquals(320, motion.pageTransitionDuration)
    assertEquals(300, motion.bottomSheetDuration)
    assertEquals(120, motion.microDuration)

    val coverSpec = motion.coverRevealSpec<Float>()
    assertTrue(coverSpec is TweenSpec)

    val turnSpec = motion.bookTurnSpec<Float>()
    assertTrue(turnSpec !is SnapSpec)

    val sectionSpec = motion.sectionEntranceSpec<Float>(100)
    assertTrue(sectionSpec is TweenSpec)
  }

  @Test
  fun reduceMotionConfigForcesSnapsAndZeroDurations() {
    val motion = DipeMotionConfig(reduceMotion = true)

    assertEquals(0, motion.coverRevealDuration)
    assertEquals(0, motion.bookTurnDuration)
    assertEquals(0, motion.sharedCoverDuration)
    assertEquals(0, motion.sectionEntranceDuration)
    assertEquals(0.dp, motion.parallaxMaxOffsetDp)
    assertEquals(0, motion.pageTransitionDuration)
    assertEquals(0, motion.bottomSheetDuration)
    assertEquals(0, motion.microDuration)

    assertTrue(motion.coverRevealSpec<Float>() is SnapSpec)
    assertTrue(motion.bookTurnSpec<Float>() is SnapSpec)
    assertTrue(motion.sharedCoverSpec<Float>() is SnapSpec)
    assertTrue(motion.sectionEntranceSpec<Float>() is SnapSpec)
    assertTrue(motion.pageTransitionSpec<Float>() is SnapSpec)
    assertTrue(motion.bottomSheetSpec<Float>() is SnapSpec)
    assertTrue(motion.microInteractionSpec<Float>() is SnapSpec)
  }

  @Test
  fun rememberEntranceProgressInstantlyReachesOneWhenReduceMotionIsTrue() {
    var progressValue = 0f
    composeTestRule.setContent {
      DipeLibrisTheme(userReduceMotion = true) {
        progressValue = DipeMotion.rememberEntranceProgress(key = "test_progress")
      }
    }
    composeTestRule.waitForIdle()
    assertEquals(1f, progressValue, 0.001f)
  }

  @Composable
  private fun TestHarness(
    tag: String,
    isPressedState: androidx.compose.runtime.MutableState<Boolean>,
    reduceMotionState: androidx.compose.runtime.MutableState<Boolean>,
    onScaleChanged: (Float) -> Unit,
  ) {
    DipeLibrisTheme(userReduceMotion = reduceMotionState.value) {
      Box(
        modifier =
          Modifier.testTag(tag)
            .size(50.dp)
            .microPressScale(
              isPressed = isPressedState.value,
              onScaleChanged = onScaleChanged,
            )
      )
    }
  }

  @Test
  fun microPressScaleAnimatesDownWhenPressedAndReturnsToOriginalWhenReleased() {
    val isPressedState = mutableStateOf(false)
    val reduceMotionState = mutableStateOf(false)
    var currentScale = 0f

    composeTestRule.mainClock.autoAdvance = false

    composeTestRule.setContent {
      TestHarness(
        tag = "press_target",
        isPressedState = isPressedState,
        reduceMotionState = reduceMotionState,
        onScaleChanged = { currentScale = it },
      )
    }

    // 1. Initial scale when isPressed = false
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(1f, currentScale, 0.001f)
    assertEquals(
      1f,
      composeTestRule
        .onNodeWithTag("press_target")
        .fetchSemanticsNode()
        .config[DipeMotion.MicroPressScaleKey],
      0.001f,
    )

    // 2. Press starts: isPressed = true
    composeTestRule.runOnUiThread {
      isPressedState.value = true
      androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // Halfway through 120ms tween (60ms)
    composeTestRule.mainClock.advanceTimeBy(60)
    assertTrue("Scale should be animating downwards between 0.96 and 1.0: $currentScale", currentScale in 0.96f..1.0f)
    assertTrue("Scale should have departed from 1.0f: $currentScale", currentScale < 1.0f)

    // Complete the press animation (remaining 80ms)
    composeTestRule.mainClock.advanceTimeBy(80)
    assertEquals(0.96f, currentScale, 0.001f)
    assertEquals(
      0.96f,
      composeTestRule
        .onNodeWithTag("press_target")
        .fetchSemanticsNode()
        .config[DipeMotion.MicroPressScaleKey],
      0.001f,
    )

    // 3. Release: isPressed = false
    composeTestRule.runOnUiThread {
      isPressedState.value = false
      androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // Halfway back
    composeTestRule.mainClock.advanceTimeBy(60)
    assertTrue("Scale should be animating back upwards: $currentScale", currentScale in 0.96f..1.0f)
    assertTrue("Scale should have departed from 0.96f: $currentScale", currentScale > 0.96f)

    // Complete the release animation
    composeTestRule.mainClock.advanceTimeBy(80)
    assertEquals(1f, currentScale, 0.001f)
    assertEquals(
      1f,
      composeTestRule
        .onNodeWithTag("press_target")
        .fetchSemanticsNode()
        .config[DipeMotion.MicroPressScaleKey],
      0.001f,
    )
  }

  @Test
  fun microPressScaleSnapsInstantlyWhenReduceMotionIsTrue() {
    val isPressedState = mutableStateOf(false)
    val reduceMotionState = mutableStateOf(true)
    var currentScale = 0f

    composeTestRule.mainClock.autoAdvance = false

    composeTestRule.setContent {
      TestHarness(
        tag = "press_target_instant",
        isPressedState = isPressedState,
        reduceMotionState = reduceMotionState,
        onScaleChanged = { currentScale = it },
      )
    }

    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(1f, currentScale, 0.001f)

    // When setting isPressed = true, scale must snap to 0.96f instantly without tweening
    composeTestRule.runOnUiThread {
      isPressedState.value = true
      androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
    }
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(0.96f, currentScale, 0.001f)
    assertEquals(
      0.96f,
      composeTestRule
        .onNodeWithTag("press_target_instant")
        .fetchSemanticsNode()
        .config[DipeMotion.MicroPressScaleKey],
      0.001f,
    )

    // When setting isPressed = false, scale must snap back to 1f instantly
    composeTestRule.runOnUiThread {
      isPressedState.value = false
      androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
    }
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(1f, currentScale, 0.001f)
    assertEquals(
      1f,
      composeTestRule
        .onNodeWithTag("press_target_instant")
        .fetchSemanticsNode()
        .config[DipeMotion.MicroPressScaleKey],
      0.001f,
    )
  }

  @Test
  fun changingReduceMotionToTrueMidAnimationImmediatelyInterruptsAndSnapsToTarget() {
    val isPressedState = mutableStateOf(false)
    val reduceMotionState = mutableStateOf(false)
    var currentScale = 0f

    composeTestRule.mainClock.autoAdvance = false

    composeTestRule.setContent {
      TestHarness(
        tag = "press_target_interrupted",
        isPressedState = isPressedState,
        reduceMotionState = reduceMotionState,
        onScaleChanged = { currentScale = it },
      )
    }

    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(1f, currentScale, 0.001f)

    // Start pressing with reduceMotion = false
    composeTestRule.runOnUiThread {
      isPressedState.value = true
      androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
    }
    composeTestRule.mainClock.advanceTimeByFrame()

    // Advance 40ms into the 120ms animation
    composeTestRule.mainClock.advanceTimeBy(40)
    assertTrue("Scale must be in flight: $currentScale", currentScale < 1.0f && currentScale > 0.96f)

    // Mid-animation: reduceMotion switches from false to true!
    composeTestRule.runOnUiThread {
      reduceMotionState.value = true
      androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
    }
    composeTestRule.mainClock.advanceTimeBy(32)

    // Must be interrupted immediately and snapped to targetScale (0.96f)
    assertEquals(0.96f, currentScale, 0.001f)
    assertEquals(
      0.96f,
      composeTestRule
        .onNodeWithTag("press_target_interrupted")
        .fetchSemanticsNode()
        .config[DipeMotion.MicroPressScaleKey],
      0.001f,
    )
  }

  @Test
  fun inFlightPressScaleSemanticsPublishingIsDisabledByDefault() {
    org.junit.Assert.assertFalse(DipeMotion.reportInFlightPressScaleSemantics)
  }
}
