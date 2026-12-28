package com.example.feature.library

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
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
 * Marco 5 hardening: lifecycle-aware watchdogs, generation-carrying
 * callbacks, back-during-entry cancellation, and the Grid 70% gate.
 */
@RunWith(RobolectricTestRunner::class)
class SharedCoverMarco5Test {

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
  private val card = Rect(left = 500f, top = 700f, right = 700f, bottom = 1000f)

  private class TestLifecycleOwner : LifecycleOwner {
    override val lifecycle = LifecycleRegistry(this)
  }

  // Keep the owner referenced: LifecycleRegistry holds it weakly.
  private fun resumedOwner(): TestLifecycleOwner {
    val owner = TestLifecycleOwner()
    owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_START)
    owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    return owner
  }

  private fun TestLifecycleOwner.background() {
    lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
    lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
  }

  private fun TestLifecycleOwner.foreground() {
    lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_START)
    lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
  }

  // D: Grid 70% gate ------------------------------------------------------

  @Test
  fun gridGateAcceptsAtAndAboveSeventyPercentVisibleArea() {
    // Cover 200x300 in a 1080x2400 window.
    val full = Rect(100f, 500f, 300f, 800f)
    assertTrue(sharedCoverGridEntryAllowed(full, 1080, 2400))
    // 90% height visible (30px below the fold).
    assertTrue(sharedCoverGridEntryAllowed(Rect(100f, 2130f, 300f, 2430f), 1080, 2400))
    // 75% height visible.
    assertTrue(sharedCoverGridEntryAllowed(Rect(100f, 2175f, 300f, 2475f), 1080, 2400))
    // Exactly 70% height visible: accepted.
    assertTrue(sharedCoverGridEntryAllowed(Rect(100f, 2190f, 300f, 2490f), 1080, 2400))
    // Exactly 70% from the top (scrolled under the window top).
    assertTrue(sharedCoverGridEntryAllowed(Rect(100f, -90f, 300f, 210f), 1080, 2400))
  }

  @Test
  fun gridGateRejectsBelowSeventyPercentAndOutside() {
    // 69% height visible.
    assertFalse(sharedCoverGridEntryAllowed(Rect(100f, 2193f, 300f, 2493f), 1080, 2400))
    // 50% visible.
    assertFalse(sharedCoverGridEntryAllowed(Rect(100f, 2250f, 300f, 2550f), 1080, 2400))
    // Fully below / above the window.
    assertFalse(sharedCoverGridEntryAllowed(Rect(100f, 2400f, 300f, 2700f), 1080, 2400))
    assertFalse(sharedCoverGridEntryAllowed(Rect(100f, -300f, 300f, 0f), 1080, 2400))
    // Degenerate window.
    assertFalse(sharedCoverGridEntryAllowed(Rect(100f, 500f, 300f, 800f), 0, 2400))
  }

  @Test
  fun gridGateUsesAreaNotSingleDimension() {
    // Lateral clipping: 70% width visible, full height -> accepted.
    assertTrue(sharedCoverGridEntryAllowed(Rect(-60f, 500f, 140f, 800f), 1080, 2400))
    assertTrue(sharedCoverGridEntryAllowed(Rect(940f, 500f, 1140f, 800f), 1080, 2400))
    // 69% width visible -> rejected.
    assertFalse(sharedCoverGridEntryAllowed(Rect(-62f, 500f, 138f, 800f), 1080, 2400))
    // 90% width x 80% height = 72% area -> accepted even though neither
    // dimension alone is fully visible.
    assertTrue(sharedCoverGridEntryAllowed(Rect(-20f, 2160f, 180f, 2460f), 1080, 2400))
    // 80% x 80% = 64% area -> rejected; a height-only gate would pass it.
    assertFalse(sharedCoverGridEntryAllowed(Rect(-40f, 2160f, 160f, 2460f), 1080, 2400))
    // Fraction helper reports the real area ratio.
    assertEquals(
      0.64f,
      sharedCoverVisibleAreaFraction(Rect(-40f, 2160f, 160f, 2460f), 1080, 2400),
      0.0001f,
    )
  }

  @Test
  fun gridGateDiscountsHeaderViewportOcclusion() {
    // Grid viewport below a 400px occluding header.
    val viewport = Rect(0f, 400f, 1080f, 2400f)
    // Cover fully in window but 100/300 hidden under the header: 66.7%.
    assertFalse(
      sharedCoverGridEntryAllowed(Rect(100f, 300f, 300f, 600f), 1080, 2400, viewport),
    )
    // Exactly 70% below the header line: accepted.
    assertTrue(
      sharedCoverGridEntryAllowed(Rect(100f, 310f, 300f, 610f), 1080, 2400, viewport),
    )
    // Without the viewport the same cover would pass on window alone.
    assertTrue(sharedCoverGridEntryAllowed(Rect(100f, 300f, 300f, 600f), 1080, 2400))
  }

  // C: back during entry (controller decisions) ---------------------------

  @Test
  fun backBeforeOverlayPreventsOpeningAndLateCallbacksAreInert() {
    val controller = SharedCoverTransitionController()
    assertTrue(controller.start(book(), origin))
    val generation = controller.requestGeneration
    assertEquals(
      SharedCoverEntryCancelAction.PREVENT_OPENING,
      controller.beginEntryCancel(),
    )
    assertFalse(controller.isActive)
    // Late readiness for the cancelled generation cannot navigate it.
    assertFalse(controller.markNavigated(generation))
    assertEquals(SharedCoverPhase.FALLBACK, controller.phase)
    // A fresh opening afterwards is unaffected by the old generation.
    controller.clear(generation)
    assertTrue(controller.start(book(workId = 8L, editionId = 12L), origin))
    assertFalse(controller.markNavigated(generation))
    assertEquals(SharedCoverPhase.PREPARING, controller.phase)
    assertTrue(controller.markNavigated(controller.requestGeneration))
    assertEquals(SharedCoverPhase.WAITING_DESTINATION, controller.phase)
  }

  @Test
  fun backWhileWaitingPopsAndHandsOffSynchronously() {
    val controller = SharedCoverTransitionController()
    assertTrue(controller.start(book(), origin, itemIndex = 5))
    controller.markNavigated()
    assertEquals(7L, controller.hiddenOriginWorkId)
    assertEquals(
      SharedCoverEntryCancelAction.POP_AND_FINISH,
      controller.beginEntryCancel(),
    )
    assertEquals(SharedCoverPhase.ENTRY_CANCEL_DONE, controller.phase)
    assertFalse(controller.isActive)
    assertEquals(0f, controller.displayedFormation, 0.0001f)
    // Card stays hidden until the scroll restore lands, so it never
    // flashes at the pre-restore scroll position.
    assertEquals(7L, controller.hiddenOriginWorkId)
    assertEquals(7L, controller.returnGridRestore?.workId)
    controller.onReturnGridRestored(controller.requestGeneration)
    assertNull(controller.hiddenOriginWorkId)
    controller.clear()
    assertNull(controller.returnOrigin)
    assertNull(controller.entryOrigin)
    assertNull(controller.returnGridRestore)
  }

  @Test
  fun backActionMatrixCoversEntryCancelAndNormalReturn() {
    assertEquals(
      SharedCoverBackAction.CANCEL_ENTRY,
      sharedCoverBackAction(isReturnActive = false, canReturn = false, isEntryActive = true),
    )
    assertEquals(
      SharedCoverBackAction.IGNORE,
      sharedCoverBackAction(
        isReturnActive = false,
        canReturn = false,
        isEntryCancelling = true,
      ),
    )
    assertEquals(
      SharedCoverBackAction.IGNORE,
      sharedCoverBackAction(isReturnActive = true, canReturn = true),
    )
    assertEquals(
      SharedCoverBackAction.BEGIN_RETURN,
      sharedCoverBackAction(isReturnActive = false, canReturn = true),
    )
    assertEquals(
      SharedCoverBackAction.POP,
      sharedCoverBackAction(isReturnActive = false, canReturn = false),
    )
  }

  // B: generation guards ---------------------------------------------------

  @Test
  fun staleGenerationCallbacksCannotTouchCurrentRequest() {
    val controller = SharedCoverTransitionController()
    assertTrue(controller.start(book(), origin))
    val stale = controller.requestGeneration
    controller.markNavigated()
    // Abandon and replace with a different cover.
    controller.cancel()
    controller.clear()
    assertTrue(controller.start(book(workId = 8L, editionId = 12L), origin))
    val current = controller.requestGeneration
    assertTrue(current != stale)
    // Stale fallback/cancel/clear/markNavigated are all inert.
    assertFalse(controller.fallback(stale))
    assertFalse(controller.cancel(stale))
    controller.clear(stale)
    assertFalse(controller.markNavigated(stale))
    assertEquals(SharedCoverPhase.PREPARING, controller.phase)
    assertEquals(8L, controller.request?.workId)
    // Stale destination bounds do not seed the current flight.
    controller.markNavigated(current)
    controller.onDestinationBounds(8L, 12L, destination, 200.dp, 360.dp, generation = stale)
    assertNull(controller.destinationBoundsInWindow)
    controller.onDestinationBounds(8L, 12L, destination, 200.dp, 360.dp, generation = current)
    assertEquals(destination, controller.destinationBoundsInWindow)
    // Cleanup is idempotent and generation-scoped.
    controller.fallback(current)
    assertFalse(controller.fallback(current))
    controller.clear(current)
    controller.clear(current)
    assertEquals(SharedCoverPhase.IDLE, controller.phase)
    assertNull(controller.request)
  }

  @Test
  fun concurrentStartsKeepSingleOwner() {
    val controller = SharedCoverTransitionController()
    assertTrue(controller.start(book(), origin))
    // Double tap same cover and tap on a different cover: both refused.
    assertFalse(controller.start(book(), origin))
    assertFalse(controller.start(book(workId = 8L, editionId = 12L), origin))
    assertEquals(7L, controller.request?.workId)
    assertEquals(1L, controller.requestGeneration)
  }

  @Test
  fun staleReturnCardBoundsAreInert() {
    val controller = SharedCoverTransitionController()
    assertTrue(controller.start(book(), origin, itemIndex = 5))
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
    controller.fallback()
    controller.clear()
    controller.onHeroPoseProvider { BookStage3dPose(yawDeg = -28f, pitchDeg = 15f) }
    assertTrue(controller.beginReturn(7L))
    val generation = controller.requestGeneration
    controller.markReturnNavigated(generation)
    controller.onReturnGridRestored(generation)
    // Bounds from an earlier generation never become the destination.
    controller.onReturnCardBounds(7L, 11L, card, generation = generation - 1)
    assertFalse(controller.request?.cardBoundsMeasured == true)
    controller.onReturnCardBounds(7L, 11L, card, generation = generation)
    assertTrue(controller.request?.cardBoundsMeasured == true)
    assertEquals(card, controller.request?.originBoundsInWindow)
  }

  // A + B + C: composed effects -------------------------------------------

  private fun setEffects(
    controller: SharedCoverTransitionController,
    lifecycle: Lifecycle? = null,
    onPrepareTimeout: (Long?) -> Unit = {},
    onReturnPrepareTimeout: (Long?) -> Unit = {},
  ) {
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      SharedCoverTransitionEffects(
        controller = controller,
        onPrepareTimeout = onPrepareTimeout,
        onReturnPrepareTimeout = onReturnPrepareTimeout,
        lifecycle = lifecycle,
      )
      Text("shell")
    }
    composeTestRule.runOnIdle {}
  }

  @Test
  fun backgroundPrepareTimeoutDoesNotNavigateAndForegroundRecovers() {
    val owner = resumedOwner()
    val lifecycle = owner.lifecycle
    val controller = SharedCoverTransitionController()
    var prepareTimeouts = 0
    assertTrue(controller.start(book(), origin))
    setEffects(controller, lifecycle, onPrepareTimeout = { prepareTimeouts += 1 })
    // Background before readiness: wall clock must not fire the timeout.
    owner.background()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.runOnIdle {}
    composeTestRule.mainClock.advanceTimeBy(10_000)
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.PREPARING, controller.phase)
    assertEquals(0, prepareTimeouts)
    // Foreground: full timeout restarts, then deterministic fallback.
    owner.foreground()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.runOnIdle {}
    composeTestRule.mainClock.advanceTimeBy(2_000)
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.PREPARING, controller.phase)
    composeTestRule.mainClock.advanceTimeBy(600)
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.FALLBACK, controller.phase)
    assertEquals(1, prepareTimeouts)
    // Cleanup still lands; no orphan overlay state.
    composeTestRule.mainClock.advanceTimeBy(700)
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.IDLE, controller.phase)
    assertNull(controller.request)
  }

  @Test
  fun backgroundWaitingDestinationDoesNotFallBackAndFlightResumes() {
    val owner = resumedOwner()
    val lifecycle = owner.lifecycle
    val controller = SharedCoverTransitionController()
    assertTrue(controller.start(book(), origin))
    setEffects(controller, lifecycle)
    controller.markNavigated()
    composeTestRule.runOnIdle {}
    owner.background()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.runOnIdle {}
    composeTestRule.mainClock.advanceTimeBy(10_000)
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.WAITING_DESTINATION, controller.phase)
    // Foreground again: hero bounds arrive and the flight completes.
    owner.foreground()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.runOnIdle {}
    controller.onDestinationBounds(7L, 11L, destination, 200.dp, 360.dp)
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.ANIMATING, controller.phase)
    composeTestRule.mainClock.advanceTimeBy(2_700)
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.DONE, controller.phase)
    assertTrue(controller.revealedFor(7L))
  }

  @Test
  fun staleWatchdogDeadlineDoesNotFireInsideNewerRequest() {
    val controller = SharedCoverTransitionController()
    var prepareTimeoutWorkId: Long? = null
    assertTrue(controller.start(book(), origin))
    setEffects(controller, onPrepareTimeout = { prepareTimeoutWorkId = it })
    composeTestRule.mainClock.advanceTimeBy(2_000)
    // First request abandoned; second starts in the same phase. The old
    // 2.5s deadline must not fire 500ms into the new request.
    controller.cancel()
    controller.clear()
    assertTrue(controller.start(book(workId = 8L, editionId = 12L), origin))
    composeTestRule.runOnIdle {}
    composeTestRule.mainClock.advanceTimeBy(1_000)
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.PREPARING, controller.phase)
    assertNull(prepareTimeoutWorkId)
    composeTestRule.mainClock.advanceTimeBy(1_600)
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.FALLBACK, controller.phase)
    assertEquals(8L, prepareTimeoutWorkId)
  }

  @Test
  fun cleanupOfFinishedTransitionDoesNotClearNewerRequest() {
    val controller = SharedCoverTransitionController()
    assertTrue(controller.start(book(), origin))
    setEffects(controller)
    controller.markNavigated()
    controller.onDestinationBounds(7L, 11L, destination, 200.dp, 360.dp)
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.runOnIdle {}
    composeTestRule.mainClock.advanceTimeBy(2_700)
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.DONE, controller.phase)
    // New opening inside the 600ms cleanup window keeps its request.
    assertTrue(controller.start(book(workId = 8L, editionId = 12L), origin))
    composeTestRule.runOnIdle {}
    composeTestRule.mainClock.advanceTimeBy(700)
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.PREPARING, controller.phase)
    assertEquals(8L, controller.request?.workId)
  }

  @Test
  fun cancelAndCompletionRaceLandsInFallbackOnce() {
    val controller = SharedCoverTransitionController()
    assertTrue(controller.start(book(), origin))
    setEffects(controller)
    controller.markNavigated()
    controller.onDestinationBounds(7L, 11L, destination, 200.dp, 360.dp)
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.runOnIdle {}
    composeTestRule.mainClock.advanceTimeBy(1_000)
    assertEquals(SharedCoverPhase.ANIMATING, controller.phase)
    // Watchdog-style fallback races the running clock; clock completion
    // afterwards must not resurrect DONE or strand the overlay.
    assertTrue(controller.fallback(controller.requestGeneration))
    composeTestRule.mainClock.advanceTimeBy(4_000)
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.IDLE, controller.phase)
    assertFalse(controller.isActive)
    assertNull(controller.hiddenOriginWorkId)
  }

  @Test
  fun backDuringFlightReversesToOriginProportionally() {
    val controller = SharedCoverTransitionController()
    assertTrue(controller.start(book(), origin, itemIndex = 5))
    setEffects(controller)
    controller.markNavigated()
    controller.onDestinationBounds(7L, 11L, destination, 200.dp, 360.dp)
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.runOnIdle {}
    composeTestRule.mainClock.advanceTimeBy(2_000)
    assertEquals(SharedCoverPhase.ANIMATING, controller.phase)
    val formationAtBack = controller.displayedFormation
    assertTrue(formationAtBack in 0.01f..0.99f)

    assertEquals(
      SharedCoverEntryCancelAction.POP_AND_RETURN,
      controller.beginEntryCancel(),
    )
    assertEquals(SharedCoverPhase.ENTRY_CANCELLING, controller.phase)
    // Origin card stays hidden while the overlay is the one owner, and
    // the restore instruction targets the exact Grid card.
    assertEquals(7L, controller.hiddenOriginWorkId)
    assertEquals(SharedCoverOrigin.GRID, controller.returnGridRestore?.origin)
    // Double back while cancelling: consumed, nothing changes.
    assertEquals(SharedCoverEntryCancelAction.IGNORE, controller.beginEntryCancel())
    assertEquals(SharedCoverPhase.ENTRY_CANCELLING, controller.phase)

    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.runOnIdle {}
    composeTestRule.mainClock.advanceTimeBy(400)
    assertEquals(SharedCoverPhase.ENTRY_CANCELLING, controller.phase)
    assertTrue(controller.displayedFormation < formationAtBack)
    composeTestRule.mainClock.advanceTimeBy(700)
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.ENTRY_CANCEL_DONE, controller.phase)
    assertEquals(0f, controller.displayedFormation, 0.0001f)
    assertEquals(0f, controller.displayedTravelFactor, 0.0001f)
    controller.onReturnGridRestored(controller.requestGeneration)
    assertNull(controller.hiddenOriginWorkId)
    // Cleanup drops the retained origin: no detail to return from.
    composeTestRule.mainClock.advanceTimeBy(700)
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.IDLE, controller.phase)
    assertNull(controller.returnOrigin)
    assertNull(controller.entryOrigin)
    // And a new opening afterwards works normally.
    assertTrue(controller.start(book(workId = 8L, editionId = 12L), origin))
    controller.markNavigated()
    controller.onDestinationBounds(8L, 12L, destination, 200.dp, 360.dp)
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.runOnIdle {}
    composeTestRule.mainClock.advanceTimeBy(2_700)
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.DONE, controller.phase)
    assertTrue(controller.revealedFor(8L))
  }

  @Test
  fun backDuringHomeFlightReturnsToHighlightAndReportsRestore() {
    val controller = SharedCoverTransitionController()
    assertTrue(controller.start(book(), origin, origin = SharedCoverOrigin.HOME))
    // Marco 4C: the featured identity is retained for the return.
    assertEquals(SharedCoverOrigin.HOME, controller.returnOrigin?.origin)
    setEffects(controller)
    controller.markNavigated()
    controller.onDestinationBounds(7L, 11L, destination, 200.dp, 360.dp)
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.runOnIdle {}
    composeTestRule.mainClock.advanceTimeBy(1_500)
    assertEquals(
      SharedCoverEntryCancelAction.POP_AND_RETURN,
      controller.beginEntryCancel(),
    )
    // Marco 4C: Home validates the highlight and re-measures its bounds
    // through the same restore contract; no scroll is invented.
    val restore = controller.returnGridRestore
    assertEquals(SharedCoverOrigin.HOME, restore?.origin)
    assertEquals(7L, restore?.workId)
    assertEquals(11L, restore?.editionId)
    assertEquals(7L, controller.hiddenOriginWorkId)
    val generation = controller.requestGeneration
    controller.onReturnGridRestored(generation)
    controller.onReturnCardBounds(7L, 11L, card, generation = generation)
    assertEquals(card, controller.request?.originBoundsInWindow)
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.runOnIdle {}
    composeTestRule.mainClock.advanceTimeBy(900)
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.ENTRY_CANCEL_DONE, controller.phase)
    assertNull(controller.hiddenOriginWorkId)
  }

  @Test
  fun backDuringGalleryFlightRestoresGalleryCard() {
    val controller = SharedCoverTransitionController()
    assertTrue(
      controller.start(
        book(),
        origin,
        itemIndex = 3,
        firstVisibleItemIndex = 2,
        firstVisibleItemScrollOffset = 40,
        origin = SharedCoverOrigin.GALLERY,
      ),
    )
    setEffects(controller)
    controller.markNavigated()
    controller.onDestinationBounds(7L, 11L, destination, 200.dp, 360.dp)
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.runOnIdle {}
    composeTestRule.mainClock.advanceTimeBy(1_000)
    assertEquals(
      SharedCoverEntryCancelAction.POP_AND_RETURN,
      controller.beginEntryCancel(),
    )
    val restore = controller.returnGridRestore
    assertEquals(SharedCoverOrigin.GALLERY, restore?.origin)
    assertEquals(3, restore?.itemIndex)
    // Re-measured card bounds refine the landing target mid-flight.
    val generation = controller.requestGeneration
    controller.onReturnGridRestored(generation)
    controller.onReturnCardBounds(7L, 11L, card, generation = generation)
    assertEquals(card, controller.request?.originBoundsInWindow)
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.runOnIdle {}
    composeTestRule.mainClock.advanceTimeBy(900)
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.ENTRY_CANCEL_DONE, controller.phase)
    assertNull(controller.hiddenOriginWorkId)
  }

  @Test
  fun backgroundReturnPrepareDoesNotPopAndForegroundRecovers() {
    val owner = resumedOwner()
    val lifecycle = owner.lifecycle
    val controller = SharedCoverTransitionController()
    var returnTimeouts = 0
    assertTrue(controller.start(book(), origin, itemIndex = 5))
    setEffects(controller, lifecycle, onReturnPrepareTimeout = { returnTimeouts += 1 })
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
    composeTestRule.mainClock.advanceTimeBy(2_700)
    composeTestRule.runOnIdle {}
    composeTestRule.mainClock.advanceTimeBy(700)
    composeTestRule.runOnIdle {}
    controller.onHeroPoseProvider { BookStage3dPose(yawDeg = -28f, pitchDeg = 15f) }
    assertTrue(controller.beginReturn(7L))
    composeTestRule.runOnIdle {}
    // Background during return preparation: no unseen pop.
    owner.background()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.runOnIdle {}
    composeTestRule.mainClock.advanceTimeBy(10_000)
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.RETURN_PREPARING, controller.phase)
    assertEquals(0, returnTimeouts)
    // Foreground: readiness never comes, timeout pops exactly once.
    owner.foreground()
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.runOnIdle {}
    composeTestRule.mainClock.advanceTimeBy(2_600)
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.FALLBACK, controller.phase)
    assertEquals(1, returnTimeouts)
  }

  @Test
  fun afterDetailLandsBackIsNormalReturnNotEntryCancel() {
    val controller = SharedCoverTransitionController()
    assertTrue(controller.start(book(), origin, itemIndex = 5))
    setEffects(controller)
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
    composeTestRule.mainClock.advanceTimeBy(2_700)
    composeTestRule.runOnIdle {}
    assertEquals(SharedCoverPhase.DONE, controller.phase)
    // Entry cancel no longer applies; the Marco 3 return owns back.
    assertEquals(SharedCoverEntryCancelAction.NONE, controller.beginEntryCancel())
    composeTestRule.mainClock.advanceTimeBy(700)
    composeTestRule.runOnIdle {}
    controller.onHeroPoseProvider { BookStage3dPose(yawDeg = -28f, pitchDeg = 15f) }
    assertTrue(controller.canReturn(7L))
    assertTrue(controller.beginReturn(7L))
    assertEquals(SharedCoverPhase.RETURN_PREPARING, controller.phase)
  }
}
