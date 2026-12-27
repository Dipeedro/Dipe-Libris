package com.example.feature.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.example.core.designsystem.components.BookStage3dPose
import com.example.core.model.CatalogBook
import com.example.core.model.Edition
import com.example.core.model.Work
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Regression for the Marco 2 stuck-flat-cover bug: the shell trigger used to
 * be keyed by phase, so animateToHero moving to ANIMATING cancelled its own
 * coroutine at progress 0. These tests compose the exact effects the shell
 * installs, drive navigation/bounds, and advance the frame clock past 4s.
 */
@RunWith(RobolectricTestRunner::class)
class SharedCoverTransitionEffectsTest {

  @get:Rule val composeTestRule = createComposeRule()

  private fun book(workId: Long = 7L, editionId: Long = 11L): CatalogBook =
    CatalogBook(
      work = Work(id = workId, title = "Dom Casmurro", author = "Machado de Assis"),
      primaryEdition =
        Edition(id = editionId, workId = workId, coverUri = "file:///cover.jpg", totalPages = 256),
      primaryCopy = null,
    )

  private val origin = Rect(left = 40f, top = 300f, right = 240f, bottom = 600f)
  private val destination = Rect(left = 0f, top = 120f, right = 1080f, bottom = 1200f)

  private fun setShellEffects(controller: SharedCoverTransitionController) {
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      SharedCoverTransitionEffects(controller) {}
      if (controller.revealedFor(7L) || controller.revealedFor(8L)) {
        Text("hero revealed")
      }
    }
  }

  @Test
  fun shellTriggerRunsClockToDoneAndRevealsHero() {
    val controller = SharedCoverTransitionController()
    assertTrue(controller.start(book(), origin))
    setShellEffects(controller)
    composeTestRule.runOnIdle {}

    // Navigation under the overlay, then the hero reports real bounds.
    controller.markNavigated()
    controller.onDestinationBounds(7L, 11L, destination, 200.dp, 360.dp)
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.ANIMATING, controller.phase)

    // Entering ANIMATING must not cancel the clock: progress advances.
    composeTestRule.mainClock.advanceTimeBy(1_000)
    assertEquals(SharedCoverPhase.ANIMATING, controller.phase)
    assertTrue(controller.progress.value > 0.1f)

    // A bounds refinement mid-flight must not restart or cancel it either.
    controller.onDestinationBounds(
      7L,
      11L,
      destination.translate(2f, 3f),
      200.dp,
      360.dp,
    )
    composeTestRule.mainClock.advanceTimeBy(3_200)
    composeTestRule.runOnIdle {}

    assertEquals(1f, controller.progress.value, 0.0001f)
    assertEquals(SharedCoverPhase.DONE, controller.phase)
    assertTrue(controller.revealedFor(7L))
    assertFalse(controller.isActive)
    composeTestRule.onNodeWithText("hero revealed").assertIsDisplayed()

    // Transient state cleans itself up after handoff.
    composeTestRule.mainClock.advanceTimeBy(700)
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.IDLE, controller.phase)
  }

  @Test
  fun secondTransitionWaitingDisplaysFlatCoverDespiteInheritedClock() {
    val controller = SharedCoverTransitionController()
    assertTrue(controller.start(book(), origin))
    setShellEffects(controller)
    composeTestRule.runOnIdle {}
    controller.markNavigated()
    controller.onDestinationBounds(7L, 11L, destination, 200.dp, 360.dp)
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.runOnIdle {}
    composeTestRule.mainClock.advanceTimeBy(4_200)
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.DONE, controller.phase)
    composeTestRule.mainClock.advanceTimeBy(700)
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.IDLE, controller.phase)
    // The raw clock intentionally retains 1 after handoff/clear.
    assertEquals(1f, controller.progress.value, 0.0001f)

    assertTrue(controller.start(book(workId = 8L, editionId = 12L), origin))
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.PREPARING, controller.phase)
    assertEquals(0f, controller.displayedProgress, 0.0001f)

    controller.markNavigated()
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.WAITING_DESTINATION, controller.phase)
    assertEquals(1f, controller.progress.value, 0.0001f)
    assertEquals(0f, controller.displayedProgress, 0.0001f)
    assertEquals(0f, sharedCoverFormationProgress(controller.displayedProgress), 0.0001f)
    assertEquals(0f, sharedCoverTravelFactor(controller.displayedProgress), 0.0001f)

    // The second transition still animates and lands normally.
    controller.onDestinationBounds(8L, 12L, destination, 200.dp, 360.dp)
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.runOnIdle {}
    composeTestRule.mainClock.advanceTimeBy(4_200)
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.DONE, controller.phase)
    assertTrue(controller.revealedFor(8L))
  }

  @Test
  fun handoffNeverLeavesFrameWithoutOverlayOrHero() {
    val controller = SharedCoverTransitionController()
    assertTrue(controller.start(book(), origin))
    var capturedHeroAlpha = -1f
    var capturedOverlayPresent = false
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      SharedCoverTransitionEffects(controller) {}
      val revealed = controller.revealedFor(7L)
      // Capture composed presence, not raw phase: DONE is set between
      // frames, and overlay removal + hero reveal land in the same next
      // recomposition. That composed frame is the one the user sees.
      capturedOverlayPresent = controller.isActive
      // Mirror the hero layer: E alpha is still 0 until its effect snaps,
      // so only the synchronous revealed derivation can cover handoff.
      // Capture at composition: that is the frame the overlay leaves, and
      // Robolectric does not guarantee a draw pass to observe the layer.
      capturedHeroAlpha = bookDetailHeroDisplayedAlpha(revealed, stageAlpha = 0f)
      Box(Modifier.size(10.dp).graphicsLayer { alpha = capturedHeroAlpha })
      if (capturedOverlayPresent) Text("overlay present")
    }
    composeTestRule.runOnIdle {}
    controller.markNavigated()
    controller.onDestinationBounds(7L, 11L, destination, 200.dp, 360.dp)

    var frames = 0
    while (controller.phase != SharedCoverPhase.DONE && frames < 400) {
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.runOnIdle {}
      assertTrue(
        "frame $frames phase=${controller.phase} heroAlpha=$capturedHeroAlpha",
        capturedOverlayPresent || capturedHeroAlpha == 1f,
      )
      frames++
    }
    assertEquals(SharedCoverPhase.DONE, controller.phase)
    assertFalse(controller.isActive)
    // One more frame composes the handoff: overlay out, hero opaque.
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.runOnIdle {}
    assertFalse(capturedOverlayPresent)
    assertEquals(1f, capturedHeroAlpha, 0.0001f)
  }

  @Test
  fun cancellingEffectsMidAnimationFallsBackWithoutStrandedOverlay() {
    val controller = SharedCoverTransitionController()
    assertTrue(controller.start(book(), origin))
    var showEffects by mutableStateOf(true)
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      if (showEffects) SharedCoverTransitionEffects(controller) {}
    }
    composeTestRule.runOnIdle {}
    controller.markNavigated()
    controller.onDestinationBounds(7L, 11L, destination, 200.dp, 360.dp)
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.runOnIdle {}
    composeTestRule.mainClock.advanceTimeBy(500)
    assertEquals(SharedCoverPhase.ANIMATING, controller.phase)

    // Leaving composition cancels the clock job.
    showEffects = false
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.runOnIdle {}

    assertEquals(SharedCoverPhase.FALLBACK, controller.phase)
    assertFalse(controller.isActive)
    assertFalse(controller.suppressesEntranceFor(7L))
  }

  @Test
  fun staleGenerationCancellationDoesNotTearDownNewerTransition() {
    val controller = SharedCoverTransitionController()
    assertTrue(controller.start(book(), origin))
    setShellEffects(controller)
    composeTestRule.runOnIdle {}
    controller.markNavigated()
    controller.onDestinationBounds(7L, 11L, destination, 200.dp, 360.dp)
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.runOnIdle {}
    composeTestRule.mainClock.advanceTimeBy(300)
    assertEquals(SharedCoverPhase.ANIMATING, controller.phase)

    // First request is abandoned and a newer one replaces it. The stale
    // clock is cancelled when the new one takes the shared Animatable; its
    // CancellationException must not fall back the newer generation.
    controller.cancel()
    controller.clear()
    assertTrue(controller.start(book(workId = 8L, editionId = 12L), origin))
    composeTestRule.runOnIdle {}
    controller.markNavigated()
    controller.onDestinationBounds(8L, 12L, destination, 200.dp, 360.dp)
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.runOnIdle {}
    composeTestRule.mainClock.advanceTimeBy(500)
    assertEquals(SharedCoverPhase.ANIMATING, controller.phase)
    assertEquals(8L, controller.request?.workId)

    composeTestRule.mainClock.advanceTimeBy(3_800)
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.DONE, controller.phase)
    assertTrue(controller.revealedFor(8L))
  }

  // Marco 3: return -------------------------------------------------------

  private val card = Rect(left = 500f, top = 700f, right = 700f, bottom = 1000f)

  /** Drive a full entry to DONE/clear, then begin the return. */
  private fun beginReturnAfterEntry(controller: SharedCoverTransitionController) {
    assertTrue(
      controller.start(
        book(),
        origin,
        itemIndex = 5,
        firstVisibleItemIndex = 4,
        firstVisibleItemScrollOffset = 120,
      ),
    )
    setShellEffects(controller)
    composeTestRule.runOnIdle {}
    controller.markNavigated()
    controller.onDestinationBounds(
      workId = 7L,
      editionId = 11L,
      boundsInWindow = destination,
      coverWidthDp = 200.dp,
      stageHeightDp = 360.dp,
      params = bookDetailStageParams(book().work, book().primaryEdition),
      heroSettled = true,
    )
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.runOnIdle {}
    composeTestRule.mainClock.advanceTimeBy(4_200)
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.DONE, controller.phase)
    composeTestRule.mainClock.advanceTimeBy(700)
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.IDLE, controller.phase)
    controller.onHeroPoseProvider { BookStage3dPose(yawDeg = -28f, pitchDeg = 15f) }
    // Origin + hero snapshot retained across entry cleanup.
    assertTrue(controller.canReturn(7L))
    assertTrue(controller.beginReturn(7L))
    assertEquals(SharedCoverPhase.RETURN_PREPARING, controller.phase)
    assertEquals(1f, controller.displayedFormation, 0.0001f)
    controller.markReturnNavigated()
    // Let the phase-keyed timeout effect actually launch for this phase.
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.RETURN_WAITING_GRID, controller.phase)
    assertTrue(controller.heroHiddenFor(7L))
    assertEquals(7L, controller.hiddenOriginWorkId)
  }

  @Test
  fun returnClockUnformsToZeroAndHandsOffToCard() {
    val controller = SharedCoverTransitionController()
    beginReturnAfterEntry(controller)

    // Card bounds only count after the grid scroll restore is applied.
    controller.onReturnCardBounds(7L, 11L, card)
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.RETURN_WAITING_GRID, controller.phase)

    controller.onReturnGridRestored(controller.request?.generation ?: -1L)
    controller.onReturnCardBounds(7L, 11L, card)
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.RETURN_ANIMATING, controller.phase)

    // Marco 3.1: return clock is exactly 800ms; entry stays 4s.
    assertEquals(800, SHARED_COVER_RETURN_DURATION_MS)
    assertEquals(4_000, SHARED_COVER_DURATION_MS)
    composeTestRule.mainClock.advanceTimeBy(400)
    assertEquals(SharedCoverPhase.RETURN_ANIMATING, controller.phase)
    assertTrue(controller.displayedFormation in 0.01f..0.99f)
    assertTrue(controller.displayedTravelFactor in 0.01f..0.99f)
    assertEquals(7L, controller.hiddenOriginWorkId)

    composeTestRule.mainClock.advanceTimeBy(500)
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.RETURN_DONE, controller.phase)
    assertEquals(0f, controller.displayedFormation, 0.0001f)
    assertEquals(0f, controller.displayedTravelFactor, 0.0001f)
    assertFalse(controller.isActive)
    // Handoff: overlay gone and card revealed in the same state.
    assertNull(controller.hiddenOriginWorkId)
    assertFalse(controller.heroHiddenFor(7L))

    composeTestRule.mainClock.advanceTimeBy(700)
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.IDLE, controller.phase)
    assertNull(controller.returnOrigin)
    assertNull(controller.heroSnapshot)
  }

  @Test
  fun returnHandoffNeverLeavesFrameWithoutOverlayOrCard() {
    val controller = SharedCoverTransitionController()
    var capturedOverlayPresent = false
    var capturedCardAlpha = -1f
    composeTestRule.mainClock.autoAdvance = false
    // Compose the shell effects plus the two representations whose
    // composed presence the user actually sees each frame.
    assertTrue(
      controller.start(
        book(),
        origin,
        itemIndex = 5,
        firstVisibleItemIndex = 4,
        firstVisibleItemScrollOffset = 120,
      ),
    )
    composeTestRule.setContent {
      SharedCoverTransitionEffects(controller) {}
      capturedOverlayPresent = controller.isActive
      capturedCardAlpha = if (controller.hiddenOriginWorkId == 7L) 0f else 1f
      if (capturedOverlayPresent) Text("overlay present")
    }
    composeTestRule.runOnIdle {}
    controller.markNavigated()
    controller.onDestinationBounds(
      workId = 7L,
      editionId = 11L,
      boundsInWindow = destination,
      coverWidthDp = 200.dp,
      stageHeightDp = 360.dp,
      params = bookDetailStageParams(book().work, book().primaryEdition),
      heroSettled = true,
    )
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.runOnIdle {}
    composeTestRule.mainClock.advanceTimeBy(4_200)
    composeTestRule.runOnIdle {}
    composeTestRule.mainClock.advanceTimeBy(700)
    composeTestRule.runOnIdle {}
    controller.onHeroPoseProvider { BookStage3dPose(yawDeg = -28f, pitchDeg = 15f) }
    assertTrue(controller.beginReturn(7L))
    controller.markReturnNavigated()
    controller.onReturnGridRestored(controller.request?.generation ?: -1L)
    controller.onReturnCardBounds(7L, 11L, card)

    var frames = 0
    while (controller.phase != SharedCoverPhase.RETURN_DONE && frames < 400) {
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.runOnIdle {}
      assertTrue(
        "frame $frames phase=${controller.phase} cardAlpha=$capturedCardAlpha",
        capturedOverlayPresent || capturedCardAlpha == 1f,
      )
      frames++
    }
    assertEquals(SharedCoverPhase.RETURN_DONE, controller.phase)
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.runOnIdle {}
    assertFalse(capturedOverlayPresent)
    assertEquals(1f, capturedCardAlpha, 0.0001f)
  }

  @Test
  fun returnWaitingForMissingCardFallsBackWithoutStrandedOverlay() {
    val controller = SharedCoverTransitionController()
    beginReturnAfterEntry(controller)

    // Exact card never re-measured (removed/filtered): destination
    // timeout falls back cleanly to the restored library.
    composeTestRule.mainClock.advanceTimeBy(1_600)
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.FALLBACK, controller.phase)
    assertFalse(controller.isActive)
    assertNull(controller.hiddenOriginWorkId)
    assertFalse(controller.heroHiddenFor(7L))

    composeTestRule.mainClock.advanceTimeBy(700)
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.IDLE, controller.phase)
    assertNull(controller.returnOrigin)
  }
}
