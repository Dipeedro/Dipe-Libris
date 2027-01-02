package com.example.feature.library

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import com.example.core.designsystem.components.BookStage3dPose
import com.example.core.model.CatalogBook
import com.example.core.model.Edition
import com.example.core.model.ReadingStatus
import com.example.core.model.Work
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedCoverTransitionTest {

  private fun book(workId: Long = 7L, editionId: Long = 11L): CatalogBook =
    CatalogBook(
      work = Work(id = workId, title = "Dom Casmurro", author = "Machado de Assis"),
      primaryEdition =
        Edition(id = editionId, workId = workId, coverUri = "file:///cover.jpg", totalPages = 256),
      primaryCopy = null,
    )

  private val origin = Rect(left = 40f, top = 300f, right = 240f, bottom = 600f)
  private val destination = Rect(left = 0f, top = 120f, right = 1080f, bottom = 1200f)

  @Test
  fun transformStartsExactlyOnOriginAndEndsIdentityOnHero() {
    val coverWidthPx = 600f
    val start = sharedCoverTransform(origin, destination, coverWidthPx, travelFactor = 0f)
    // Rendered flat-cover center at travel 0 equals the origin center.
    val localCoverCenter = Offset(destination.width * 0.5f, destination.height * 0.47f)
    val renderedCenter =
      destination.topLeft + start.translation + localCoverCenter * start.scale
    assertEquals(origin.center.x, renderedCenter.x, 0.01f)
    assertEquals(origin.center.y, renderedCenter.y, 0.01f)
    // Rendered cover width equals the origin artwork width: no crop/scale jump.
    assertEquals(origin.width, coverWidthPx * start.scale, 0.01f)

    val end = sharedCoverTransform(origin, destination, coverWidthPx, travelFactor = 1f)
    assertEquals(1f, end.scale, 0.0001f)
    assertEquals(0f, end.translation.x, 0.0001f)
    assertEquals(0f, end.translation.y, 0.0001f)
  }

  @Test
  fun boundsConvertFromWindowToOverlayLocal() {
    val root = Rect(left = 0f, top = 80f, right = 1080f, bottom = 2400f)
    val local = origin.toOverlayLocal(root)
    assertEquals(40f, local.left, 0.01f)
    assertEquals(220f, local.top, 0.01f)
    assertEquals(origin.width, local.width, 0.01f)
    assertEquals(origin.height, local.height, 0.01f)
  }

  @Test
  fun singleClockCurvesAreMonotonicPerceptibleEarlyAndExactAtEnds() {
    assertEquals(0f, sharedCoverFormationProgress(0f), 0.0001f)
    assertEquals(1f, sharedCoverFormationProgress(1f), 0.0001f)
    assertEquals(0f, sharedCoverTravelFactor(0f), 0.0001f)
    assertEquals(1f, sharedCoverTravelFactor(1f), 0.0001f)
    var previousFormation = 0f
    var previousTravel = 0f
    for (step in 1..100) {
      val clock = step / 100f
      val formation = sharedCoverFormationProgress(clock)
      val travel = sharedCoverTravelFactor(clock)
      assertTrue(formation >= previousFormation)
      assertTrue(travel >= previousTravel)
      previousFormation = formation
      previousTravel = travel
    }
    // Marco 6A distribution: formation is progressive from the start but
    // no longer concentrated in the first third (the old front-loaded
    // curve delivered 0.57 at 20% of the clock and left a dead tail).
    assertTrue(sharedCoverFormationProgress(0.1f) in 0.01f..0.15f)
    assertTrue(sharedCoverFormationProgress(0.2f) < 0.30f)
    assertTrue(sharedCoverFormationProgress(0.5f) in 0.60f..0.80f)
    // Consolidation is still moving in the last fifth and finishes
    // exactly at the landing: no dead tail, no snap.
    assertTrue(sharedCoverFormationProgress(0.8f) in 0.90f..0.98f)
    assertTrue(sharedCoverFormationProgress(1f) - sharedCoverFormationProgress(0.8f) > 0.02f)
    // Desprendimento: travel lags formation early (6% window), then
    // catches up and lands together with it.
    assertEquals(0f, sharedCoverTravelFactor(SHARED_COVER_TRAVEL_LAG_FRACTION), 0.0001f)
    assertTrue(sharedCoverTravelFactor(0.1f) < sharedCoverFormationProgress(0.1f))
    assertTrue(sharedCoverTravelFactor(0.25f) < sharedCoverFormationProgress(0.25f))
    assertTrue(sharedCoverTravelFactor(0.5f) in 0.60f..0.80f)
    assertTrue(sharedCoverTravelFactor(0.9f) > 0.95f)
  }

  @Test
  fun controllerKeepsEditionIdentityAndHidesOriginOnlyWhenOverlayVisible() {
    val controller = SharedCoverTransitionController()
    assertTrue(controller.start(book(), origin))
    assertEquals(SharedCoverPhase.PREPARING, controller.phase)
    // Preparing: origin remains the single visible representation.
    assertNull(controller.hiddenOriginWorkId)
    assertTrue(controller.suppressesEntranceFor(7L))
    assertFalse(controller.revealedFor(7L))
    // Repeat taps cannot start a second transition.
    assertFalse(controller.start(book(workId = 8L), origin))

    controller.markNavigated()
    assertEquals(7L, controller.hiddenOriginWorkId)

    controller.onDestinationBounds(7L, 11L, destination, 200.dp, 360.dp)
    assertEquals(destination, controller.destinationBoundsInWindow)
    // Bounds for another work are ignored.
    controller.onDestinationBounds(99L, 11L, origin, 200.dp, 360.dp)
    assertEquals(destination, controller.destinationBoundsInWindow)
  }

  @Test
  fun editionMismatchAndInvalidBoundsFallBackCleanly() {
    val controller = SharedCoverTransitionController()
    assertFalse(controller.start(book(), Rect(0f, 0f, 4f, 4f)))
    assertEquals(SharedCoverPhase.IDLE, controller.phase)

    assertTrue(controller.start(book(), origin))
    controller.markNavigated()
    // Hero presenting a different edition must not receive the landing.
    controller.onDestinationBounds(7L, 999L, destination, 200.dp, 360.dp)
    assertEquals(SharedCoverPhase.FALLBACK, controller.phase)
    assertFalse(controller.suppressesEntranceFor(7L))
    assertNull(controller.hiddenOriginWorkId)

    controller.clear()
    assertEquals(SharedCoverPhase.IDLE, controller.phase)
    assertNull(controller.request)
  }

  @Test
  fun fallbackBeforeNavigationReleasesSuppression() {
    val controller = SharedCoverTransitionController()
    assertTrue(controller.start(book(), origin))
    controller.fallback()
    assertEquals(SharedCoverPhase.FALLBACK, controller.phase)
    assertFalse(controller.isActive)
    assertFalse(controller.suppressesEntranceFor(7L))
  }

  // Marco 3: return -------------------------------------------------------

  private val card = Rect(left = 500f, top = 700f, right = 700f, bottom = 1000f)

  /** Entry completed/cleared with a settled hero snapshot retained. */
  private fun controllerReadyToReturn(
    heroEditionId: Long = 11L,
    heroSettled: Boolean = true,
    entryOrigin: SharedCoverOrigin = SharedCoverOrigin.GRID,
    heroBounds: Rect = destination,
    heroVisibleFraction: Float = 1f,
  ): SharedCoverTransitionController {
    val controller = SharedCoverTransitionController()
    assertTrue(
      controller.start(
        book(),
        origin,
        itemIndex = 5,
        firstVisibleItemIndex = 4,
        firstVisibleItemScrollOffset = 120,
        origin = entryOrigin,
      ),
    )
    controller.markNavigated()
    controller.onDestinationBounds(
      workId = 7L,
      editionId = heroEditionId,
      boundsInWindow = heroBounds,
      coverWidthDp = 200.dp,
      stageHeightDp = 360.dp,
      params = bookDetailStageParams(book().work, book().primaryEdition),
      heroSettled = heroSettled,
      visibleFraction = heroVisibleFraction,
    )
    controller.onHeroPoseProvider { BookStage3dPose(yawDeg = -28f, pitchDeg = 15f) }
    // Entry handoff cleanup retains origin + hero snapshot for the return.
    controller.fallback()
    controller.clear()
    assertEquals(SharedCoverPhase.IDLE, controller.phase)
    return controller
  }

  @Test
  fun returnCurvesUnformMonotonicallyFromOneToZero() {
    assertEquals(1f, sharedCoverReturnFormationProgress(0f), 0.0001f)
    assertEquals(0f, sharedCoverReturnFormationProgress(1f), 0.0001f)
    assertEquals(1f, sharedCoverReturnTravelFactor(0f), 0.0001f)
    assertEquals(0f, sharedCoverReturnTravelFactor(1f), 0.0001f)
    var previousFormation = 1f
    var previousTravel = 1f
    for (step in 1..100) {
      val clock = step / 100f
      val formation = sharedCoverReturnFormationProgress(clock)
      val travel = sharedCoverReturnTravelFactor(clock)
      assertTrue(formation <= previousFormation)
      assertTrue(travel <= previousTravel)
      previousFormation = formation
      previousTravel = travel
    }
    // Marco 6A reversal: leaves the hero still formed, un-forms through
    // the whole trip and is flat only at the landing (the old mirrored
    // curve collapsed to ~0.09 by 400ms and slid flat the rest).
    assertTrue(sharedCoverReturnFormationProgress(0.2f) > 0.80f)
    assertTrue(sharedCoverReturnFormationProgress(0.4f) in 0.35f..0.60f)
    assertTrue(sharedCoverReturnFormationProgress(0.6f) in 0.05f..0.30f)
    assertTrue(sharedCoverReturnFormationProgress(0.8f) > 0.01f)
    assertTrue(sharedCoverReturnFormationProgress(0.9f) < 0.05f)
    // Travel departs decidedly and lands soft.
    assertTrue(sharedCoverReturnTravelFactor(0.2f) in 0.65f..0.85f)
    assertTrue(sharedCoverReturnTravelFactor(0.7f) < 0.15f)
    // Displayed state by phase: formed at hero while waiting, flat at done.
    assertEquals(
      1f,
      sharedCoverDisplayedFormation(SharedCoverPhase.RETURN_WAITING_GRID, 0f),
      0.0001f,
    )
    assertEquals(
      0f,
      sharedCoverDisplayedFormation(SharedCoverPhase.RETURN_DONE, 1f),
      0.0001f,
    )
    assertEquals(
      0f,
      sharedCoverDisplayedTravelFactor(SharedCoverPhase.RETURN_DONE, 1f),
      0.0001f,
    )
  }

  @Test
  fun entryCancelDurationIsProportionalToVisualState() {
    // Marco 6A: 250-1000ms from the visual state (formed/travelled),
    // monotonic in the clock, exact at both bounds.
    assertEquals(2_500, SHARED_COVER_DURATION_MS)
    assertEquals(1_000, SHARED_COVER_RETURN_DURATION_MS)
    assertEquals(250, sharedCoverEntryCancelDurationMs(0f))
    assertEquals(250, sharedCoverEntryCancelDurationMs(0.1f))
    val at25 = sharedCoverEntryCancelDurationMs(0.25f)
    val at50 = sharedCoverEntryCancelDurationMs(0.5f)
    val at75 = sharedCoverEntryCancelDurationMs(0.75f)
    assertTrue(at25 in 250..400)
    assertTrue(at50 in 600..800)
    assertTrue(at75 in 850..1_000)
    assertEquals(1_000, sharedCoverEntryCancelDurationMs(1f))
    var previous = 0
    for (step in 0..100) {
      val duration = sharedCoverEntryCancelDurationMs(step / 100f)
      assertTrue(duration in 250..1_000)
      assertTrue(duration >= previous)
      previous = duration
    }
    // Visual, not just elapsed: at 25% of the clock only ~27% of the
    // formation exists, so the reversal is far below 25% of the entry.
    assertTrue(at25 < SHARED_COVER_DURATION_MS / 4)
  }

  @Test
  fun backActionConsumesRepeatPressesDuringReturn() {
    assertEquals(
      SharedCoverBackAction.IGNORE,
      sharedCoverBackAction(isReturnActive = true, canReturn = false),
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

  @Test
  fun correctiveScrollOnlyWhenExactCardNotVisible() {
    assertNull(sharedCoverReturnCorrectiveScrollIndex(5, listOf(4, 5, 6, 7), 20))
    assertEquals(5, sharedCoverReturnCorrectiveScrollIndex(5, listOf(0, 1, 2, 3), 20))
    assertNull(sharedCoverReturnCorrectiveScrollIndex(20, listOf(0, 1), 20))
    assertNull(sharedCoverReturnCorrectiveScrollIndex(-1, listOf(0, 1), 20))
  }

  @Test
  fun returnKeepsExactIdentityScrollAndWaitsForRestoreBeforeBounds() {
    val controller = controllerReadyToReturn()
    // Exact origin identity + scroll snapshot survived entry cleanup.
    assertEquals(7L, controller.returnOrigin?.workId)
    assertEquals(11L, controller.returnOrigin?.editionId)
    assertEquals(5, controller.returnOrigin?.itemIndex)
    assertEquals(4, controller.returnOrigin?.firstVisibleItemIndex)
    assertEquals(120, controller.returnOrigin?.firstVisibleItemScrollOffset)
    assertTrue(controller.canReturn(7L))
    assertFalse(controller.canReturn(8L))

    assertTrue(controller.beginReturn(7L))
    assertEquals(SharedCoverPhase.RETURN_PREPARING, controller.phase)
    assertEquals(1f, controller.displayedFormation, 0.0001f)
    assertEquals(1f, controller.displayedTravelFactor, 0.0001f)
    // Hero stays the visible representation while the overlay prepares.
    assertFalse(controller.heroHiddenFor(7L))
    assertNull(controller.hiddenOriginWorkId)
    // Repeat back cannot start a second return.
    assertFalse(controller.beginReturn(7L))

    controller.markReturnNavigated()
    assertEquals(SharedCoverPhase.RETURN_WAITING_GRID, controller.phase)
    assertTrue(controller.heroHiddenFor(7L))
    assertEquals(7L, controller.hiddenOriginWorkId)
    val restore = controller.returnGridRestore
    assertEquals(7L, restore?.workId)
    assertEquals(5, restore?.itemIndex)
    assertEquals(4, restore?.firstVisibleItemIndex)
    assertEquals(120, restore?.firstVisibleItemScrollOffset)

    // Bounds measured before scroll restore are stale and rejected.
    controller.onReturnCardBounds(7L, 11L, card)
    assertFalse(controller.request?.cardBoundsMeasured ?: true)
    // A stale generation cannot mark the restore applied either.
    controller.onReturnGridRestored((restore?.generation ?: 0L) + 99L)
    controller.onReturnCardBounds(7L, 11L, card)
    assertFalse(controller.request?.cardBoundsMeasured ?: true)

    controller.onReturnGridRestored(restore?.generation ?: -1L)
    controller.onReturnCardBounds(7L, 11L, card)
    assertTrue(controller.request?.cardBoundsMeasured ?: false)
    assertEquals(card, controller.request?.originBoundsInWindow)
    assertEquals(11L, controller.request?.editionId)
  }

  @Test
  fun pureScrollBoundsDoNotRepublishHeroSnapshotButGateCrossingDoes() {
    val controller = controllerReadyToReturn()
    val published = controller.heroSnapshot
    val params = bookDetailStageParams(book().work, book().primaryEdition)
    // Pure scroll movement: exact holder updates, composition signal is
    // the very same object, so the detail does not recompose per frame.
    val shifted = Rect(left = 0f, top = 80f, right = 1080f, bottom = 1160f)
    controller.onDestinationBounds(
      workId = 7L,
      editionId = 11L,
      boundsInWindow = shifted,
      coverWidthDp = 200.dp,
      stageHeightDp = 360.dp,
      params = params,
      heroSettled = true,
      visibleFraction = 0.9f,
    )
    assertSame(published, controller.heroSnapshot)
    assertTrue(controller.canReturn(7L))
    // Crossing below the 70% gate republishes so back recomposes.
    controller.onDestinationBounds(
      workId = 7L,
      editionId = 11L,
      boundsInWindow = shifted,
      coverWidthDp = 200.dp,
      stageHeightDp = 360.dp,
      params = params,
      heroSettled = true,
      visibleFraction = 0.69f,
    )
    assertNotSame(published, controller.heroSnapshot)
    assertFalse(controller.canReturn(7L))
    // Back above the gate, beginReturn uses the exact latest bounds.
    controller.onDestinationBounds(
      workId = 7L,
      editionId = 11L,
      boundsInWindow = shifted,
      coverWidthDp = 200.dp,
      stageHeightDp = 360.dp,
      params = params,
      heroSettled = true,
      visibleFraction = 0.9f,
    )
    assertTrue(controller.beginReturn(7L))
    assertEquals(shifted, controller.destinationBoundsInWindow)
  }

  @Test
  fun canReturnRequiresSettledHeroWithSameEdition() {
    assertFalse(controllerReadyToReturn(heroSettled = false).canReturn(7L))
    assertFalse(controllerReadyToReturn(heroEditionId = 999L).canReturn(7L))
    assertTrue(controllerReadyToReturn().canReturn(7L))
    // Primary/active edition changed in the detail: refuse before preparing.
    assertFalse(controllerReadyToReturn().canReturn(7L, currentCardEditionId = 999L))
    assertTrue(controllerReadyToReturn().canReturn(7L, currentCardEditionId = 11L))
    // Hero disposed (scrolled out of the detail): no ghost-position return.
    val disposed = controllerReadyToReturn()
    disposed.onHeroPoseProvider(null)
    assertFalse(disposed.canReturn(7L))
    assertNull(disposed.heroSnapshot)
    // No grid origin at all: normal pop.
    assertFalse(SharedCoverTransitionController().canReturn(7L))
  }

  @Test
  fun returnCardEditionMismatchFallsBackAndClearDropsContext() {
    val controller = controllerReadyToReturn()
    assertTrue(controller.beginReturn(7L))
    controller.markReturnNavigated()
    controller.onReturnGridRestored(controller.request?.generation ?: -1L)
    // Primary edition changed in the detail: card no longer represents
    // this presentation, so land by clean fallback, never swap identity.
    controller.onReturnCardBounds(7L, 999L, card)
    assertEquals(SharedCoverPhase.FALLBACK, controller.phase)
    assertNull(controller.hiddenOriginWorkId)
    assertFalse(controller.heroHiddenFor(7L))

    controller.clear()
    assertEquals(SharedCoverPhase.IDLE, controller.phase)
    assertNull(controller.returnOrigin)
    assertNull(controller.heroSnapshot)
    assertFalse(controller.canReturn(7L))
  }

  @Test
  fun returnRestoreUnavailableFallsBackWithoutInventedDestination() {
    val controller = controllerReadyToReturn()
    assertTrue(controller.beginReturn(7L))
    controller.markReturnNavigated()
    val generation = controller.request?.generation ?: -1L
    controller.onReturnRestoreUnavailable(generation + 99L)
    assertEquals(SharedCoverPhase.RETURN_WAITING_GRID, controller.phase)
    controller.onReturnRestoreUnavailable(generation)
    assertEquals(SharedCoverPhase.FALLBACK, controller.phase)
    assertFalse(controller.isActive)
    assertNull(controller.hiddenOriginWorkId)
  }

  // Marco 4A: Home origin -------------------------------------------------

  @Test
  fun homeOriginIsTypedAndArmsCinematicReturnToHighlight() {
    // Marco 4C: a Home entry retains the featured identity (dummy scroll
    // indices) and arms the cinematic return to the highlight.
    val controller = SharedCoverTransitionController()
    assertTrue(controller.start(book(), origin, origin = SharedCoverOrigin.HOME))
    assertEquals(SharedCoverOrigin.HOME, controller.request?.origin)
    assertEquals(SharedCoverOrigin.HOME, controller.entryOrigin)
    assertEquals(SharedCoverOrigin.HOME, controller.returnOrigin?.origin)
    assertEquals(7L, controller.returnOrigin?.workId)
    assertEquals(11L, controller.returnOrigin?.editionId)
    assertEquals(0, controller.returnOrigin?.itemIndex)
    assertEquals(0, controller.returnOrigin?.firstVisibleItemIndex)
    assertEquals(0, controller.returnOrigin?.firstVisibleItemScrollOffset)

    // Entry lands and clears; typed origin + retained identity survive
    // for the back decision. Without a settled hero snapshot the return
    // still refuses (normal pop), exactly like Grid/Gallery.
    controller.markNavigated()
    assertEquals(7L, controller.hiddenOriginWorkId)
    controller.onDestinationBounds(7L, 11L, destination, 200.dp, 360.dp)
    assertEquals(destination, controller.destinationBoundsInWindow)
    controller.fallback()
    controller.clear()
    assertEquals(SharedCoverOrigin.HOME, controller.entryOrigin)
    assertEquals(7L, controller.returnOrigin?.workId)
    assertFalse(controller.canReturn(7L))

    // Leaving the detail drops the typed origin with the return context.
    controller.clearReturnContext()
    assertNull(controller.entryOrigin)
    assertNull(controller.returnOrigin)
  }

  @Test
  fun homeReturnRequiresMatchingIdentityAndPropagatesOrigin() {
    val controller = controllerReadyToReturn(entryOrigin = SharedCoverOrigin.HOME)
    assertEquals(SharedCoverOrigin.HOME, controller.entryOrigin)
    assertTrue(controller.canReturn(7L))
    assertTrue(controller.canReturn(7L, currentCardEditionId = 11L))
    // Primary edition switched in the detail: refuse before preparing.
    assertFalse(controller.canReturn(7L, currentCardEditionId = 999L))
    assertFalse(controller.beginReturn(7L, currentCardEditionId = 999L))
    assertEquals(
      SharedCoverBackAction.BEGIN_RETURN,
      sharedCoverBackAction(isReturnActive = false, canReturn = controller.canReturn(7L)),
    )

    assertTrue(controller.beginReturn(7L, currentCardEditionId = 11L))
    // The return request carries HOME, never a fixed library mode.
    assertEquals(SharedCoverOrigin.HOME, controller.request?.origin)
    assertEquals(11L, controller.request?.editionId)
    controller.markReturnNavigated()
    assertEquals(SharedCoverPhase.RETURN_WAITING_GRID, controller.phase)
    assertTrue(controller.heroHiddenFor(7L))
    assertEquals(7L, controller.hiddenOriginWorkId)
    // Restore instruction tells Home which identity/edition to validate.
    val restore = controller.returnGridRestore
    assertEquals(SharedCoverOrigin.HOME, restore?.origin)
    assertEquals(7L, restore?.workId)
    assertEquals(11L, restore?.editionId)

    // Bounds before the restore is applied are rejected, and bounds
    // carrying a stale generation are inert even after it.
    controller.onReturnCardBounds(7L, 11L, card, generation = restore?.generation)
    assertFalse(controller.request?.cardBoundsMeasured ?: true)
    controller.onReturnGridRestored(restore?.generation ?: -1L)
    controller.onReturnCardBounds(7L, 11L, card, generation = (restore?.generation ?: 0L) + 99L)
    assertFalse(controller.request?.cardBoundsMeasured ?: true)
    // Re-measured highlight bounds become the landing destination.
    controller.onReturnCardBounds(7L, 11L, card, generation = restore?.generation)
    assertTrue(controller.request?.cardBoundsMeasured ?: false)
    assertEquals(card, controller.request?.originBoundsInWindow)
  }

  @Test
  fun homeReturnUnavailableFallsBackWithoutInventedDestination() {
    val controller = controllerReadyToReturn(entryOrigin = SharedCoverOrigin.HOME)
    assertTrue(controller.beginReturn(7L))
    controller.markReturnNavigated()
    val generation = controller.request?.generation ?: -1L
    // Stale generation inert; current generation (featured changed,
    // absent, edition switched or Fit outside 2:3) falls back cleanly.
    controller.onReturnRestoreUnavailable(generation + 99L)
    assertEquals(SharedCoverPhase.RETURN_WAITING_GRID, controller.phase)
    controller.onReturnRestoreUnavailable(generation)
    assertEquals(SharedCoverPhase.FALLBACK, controller.phase)
    assertFalse(controller.isActive)
    assertNull(controller.hiddenOriginWorkId)
    assertFalse(controller.heroHiddenFor(7L))
  }

  @Test
  fun gridOriginStaysTypedAndKeepsCinematicReturn() {
    val controller = controllerReadyToReturn()
    assertEquals(SharedCoverOrigin.GRID, controller.entryOrigin)
    assertTrue(controller.canReturn(7L))
    assertEquals(
      SharedCoverBackAction.BEGIN_RETURN,
      sharedCoverBackAction(isReturnActive = false, canReturn = controller.canReturn(7L)),
    )
  }

  // Marco 4B: Gallery origin ----------------------------------------------

  @Test
  fun galleryOriginIsTypedArmsReturnAndPropagatesMode() {
    val controller = controllerReadyToReturn(entryOrigin = SharedCoverOrigin.GALLERY)
    assertEquals(SharedCoverOrigin.GALLERY, controller.entryOrigin)
    // Exact identity + scroll snapshot retained, tagged GALLERY.
    assertEquals(SharedCoverOrigin.GALLERY, controller.returnOrigin?.origin)
    assertEquals(7L, controller.returnOrigin?.workId)
    assertEquals(11L, controller.returnOrigin?.editionId)
    assertEquals(5, controller.returnOrigin?.itemIndex)
    assertEquals(4, controller.returnOrigin?.firstVisibleItemIndex)
    assertEquals(120, controller.returnOrigin?.firstVisibleItemScrollOffset)
    assertTrue(controller.canReturn(7L))
    assertEquals(
      SharedCoverBackAction.BEGIN_RETURN,
      sharedCoverBackAction(isReturnActive = false, canReturn = controller.canReturn(7L)),
    )

    assertTrue(controller.beginReturn(7L))
    // The return request carries GALLERY, never a fixed GRID.
    assertEquals(SharedCoverOrigin.GALLERY, controller.request?.origin)
    assertEquals(11L, controller.request?.editionId)
    controller.markReturnNavigated()
    assertEquals(SharedCoverPhase.RETURN_WAITING_GRID, controller.phase)
    assertTrue(controller.heroHiddenFor(7L))
    assertEquals(7L, controller.hiddenOriginWorkId)
    // Restore instruction tells the library to reposition the Gallery.
    val restore = controller.returnGridRestore
    assertEquals(SharedCoverOrigin.GALLERY, restore?.origin)
    assertEquals(5, restore?.itemIndex)
    assertEquals(4, restore?.firstVisibleItemIndex)
    assertEquals(120, restore?.firstVisibleItemScrollOffset)

    // Bounds before restore are stale; after restore the exact card
    // bounds become the destination (re-measured, never entry coords).
    controller.onReturnCardBounds(7L, 11L, card)
    assertFalse(controller.request?.cardBoundsMeasured ?: true)
    controller.onReturnGridRestored(restore?.generation ?: -1L)
    controller.onReturnCardBounds(7L, 11L, card)
    assertTrue(controller.request?.cardBoundsMeasured ?: false)
    assertEquals(card, controller.request?.originBoundsInWindow)
  }

  @Test
  fun galleryReturnUnavailableOrEditionMismatchFallsBackCleanly() {
    // Origin item gone / mode changed: unavailable -> clean fallback,
    // never an invented destination.
    val unavailable = controllerReadyToReturn(entryOrigin = SharedCoverOrigin.GALLERY)
    assertTrue(unavailable.beginReturn(7L))
    unavailable.markReturnNavigated()
    unavailable.onReturnRestoreUnavailable(unavailable.request?.generation ?: -1L)
    assertEquals(SharedCoverPhase.FALLBACK, unavailable.phase)
    assertFalse(unavailable.isActive)
    assertNull(unavailable.hiddenOriginWorkId)

    // Primary edition changed in the detail: refuse before preparing.
    val switched = controllerReadyToReturn(entryOrigin = SharedCoverOrigin.GALLERY)
    assertFalse(switched.canReturn(7L, currentCardEditionId = 999L))
    assertFalse(switched.beginReturn(7L, currentCardEditionId = 999L))
  }

  @Test
  fun galleryVisibilityGateRequiresEffectivelyVisibleArtwork() {
    // Fully inside a 1080x2400 window.
    assertTrue(sharedCoverBoundsVisibleInWindow(Rect(100f, 200f, 688f, 1082f), 1080, 2400))
    // Metadata tap with the cover scrolled above the fold: normal open.
    assertFalse(sharedCoverBoundsVisibleInWindow(Rect(100f, -900f, 688f, -18f), 1080, 2400))
    // Only a sliver at the top edge: not effectively visible.
    assertFalse(sharedCoverBoundsVisibleInWindow(Rect(100f, -800f, 688f, 82f), 1080, 2400))
    // More than half below the fold still counts as visible.
    assertTrue(sharedCoverBoundsVisibleInWindow(Rect(100f, 1900f, 688f, 2782f), 1080, 2400))
    // Mostly below the fold: normal open.
    assertFalse(sharedCoverBoundsVisibleInWindow(Rect(100f, 2200f, 688f, 3082f), 1080, 2400))
    // boundsInWindow() clips to the window: a cover mostly above the
    // fold reports a squashed rect at the top edge, rejected by aspect.
    assertFalse(sharedCoverBoundsVisibleInWindow(Rect(324f, 0f, 912f, 231f), 1236, 2745))
    // Degenerate inputs never fly.
    assertFalse(sharedCoverBoundsVisibleInWindow(Rect(0f, 0f, 0f, 0f), 1080, 2400))
    assertFalse(sharedCoverBoundsVisibleInWindow(Rect(100f, 200f, 688f, 1082f), 0, 2400))
  }

  @Test
  fun scrollReentryDoesNotReplayHeroEntranceButEditionSwitchDoes() {
    // Same edition already presented in this opening: born at rest.
    val reentry = bookDetailHeroEntranceInitialState("work-7-edition-11", "work-7-edition-11")
    assertEquals(1f, reentry.alpha, 0.0001f)
    assertEquals(0f, reentry.offsetYDp, 0.0001f)
    assertEquals(1f, reentry.scale, 0.0001f)
    // First opening and a different edition keep the E entrance.
    for (state in
      listOf(
        bookDetailHeroEntranceInitialState(null, "work-7-edition-11"),
        bookDetailHeroEntranceInitialState("work-7-edition-11", "work-7-edition-12"),
      )) {
      assertEquals(0f, state.alpha, 0.0001f)
      assertEquals(10f, state.offsetYDp, 0.0001f)
      assertEquals(0.99f, state.scale, 0.0001f)
    }
  }

  @Test
  fun returnUsesRealUnclippedHeroBoundsWithoutOffset() {
    // Stage partially above the window: real bounds keep negative top
    // and full height; the overlay destination is exactly that rect.
    val clippedStage = Rect(left = 0f, top = -240f, right = 1080f, bottom = 840f)
    val controller =
      controllerReadyToReturn(heroBounds = clippedStage, heroVisibleFraction = 0.85f)
    assertEquals(clippedStage, controller.heroSnapshot?.boundsInWindow)
    assertTrue(controller.beginReturn(7L))
    assertEquals(clippedStage, controller.destinationBoundsInWindow)
    assertEquals(-240f, controller.destinationBoundsInWindow?.top ?: 0f, 0.01f)
    assertEquals(1080f, controller.destinationBoundsInWindow?.height ?: 0f, 0.01f)
  }

  @Test
  fun heroBookVisibilityUsesBookRectAndSeventyPercentGate() {
    // Stage 1080x1080 at top -240, cover 600px wide: book is 600x900,
    // center y = -240 + 0.47*1080 = 267.6, so top = -182.4 and the
    // visible height fraction is 717.6/900 = 0.797.
    val stage = Rect(left = 0f, top = -240f, right = 1080f, bottom = 840f)
    val bookBounds = sharedCoverHeroBookBounds(stage, coverWidthPx = 600f, stageHeightPx = 1080f)
    assertEquals(240f, bookBounds.left, 0.01f)
    assertEquals(-182.4f, bookBounds.top, 0.01f)
    assertEquals(840f, bookBounds.right, 0.01f)
    assertEquals(717.6f, bookBounds.bottom, 0.01f)
    assertEquals(
      0.7973f,
      sharedCoverHeroVisibleFraction(stage, 600f, 1080f, 1080, 2400),
      0.001f,
    )
    assertFalse(sharedCoverReturnVisibilityAllowed(0.69f))
    assertTrue(sharedCoverReturnVisibilityAllowed(0.70f))
    assertTrue(sharedCoverReturnVisibilityAllowed(0.71f))
    // Controller gate: below 70% is the normal fallback, at/above flies.
    assertFalse(controllerReadyToReturn(heroVisibleFraction = 0.69f).canReturn(7L))
    assertFalse(controllerReadyToReturn(heroVisibleFraction = 0.69f).beginReturn(7L))
    assertTrue(controllerReadyToReturn(heroVisibleFraction = 0.70f).canReturn(7L))
    assertTrue(controllerReadyToReturn(heroVisibleFraction = 1f).canReturn(7L))
  }

  @Test
  fun finishedHomeBookReturnsToLibraryGridOtherStatusesStayHome() {
    assertEquals(
      SharedCoverOrigin.GRID,
      sharedCoverReturnOriginForStatus(SharedCoverOrigin.HOME, ReadingStatus.FINISHED),
    )
    for (status in
      listOf(
        ReadingStatus.UNREAD,
        ReadingStatus.READING,
        ReadingStatus.PAUSED,
        ReadingStatus.ABANDONED,
        null,
      )) {
      assertEquals(
        SharedCoverOrigin.HOME,
        sharedCoverReturnOriginForStatus(SharedCoverOrigin.HOME, status),
      )
    }
    assertEquals(
      SharedCoverOrigin.GRID,
      sharedCoverReturnOriginForStatus(SharedCoverOrigin.GRID, ReadingStatus.FINISHED),
    )
    assertEquals(
      SharedCoverOrigin.GALLERY,
      sharedCoverReturnOriginForStatus(SharedCoverOrigin.GALLERY, ReadingStatus.FINISHED),
    )

    val finished = controllerReadyToReturn(entryOrigin = SharedCoverOrigin.HOME)
    assertTrue(finished.canReturn(7L, currentStatus = ReadingStatus.FINISHED))
    assertTrue(finished.beginReturn(7L, currentStatus = ReadingStatus.FINISHED))
    assertEquals(SharedCoverOrigin.GRID, finished.request?.origin)
    assertTrue(finished.request?.returnToLibraryFromHome ?: false)
    finished.markReturnNavigated()
    val restore = finished.returnGridRestore
    assertEquals(SharedCoverOrigin.GRID, restore?.origin)
    assertEquals(7L, restore?.workId)
    assertEquals(11L, restore?.editionId)

    val stillReading = controllerReadyToReturn(entryOrigin = SharedCoverOrigin.HOME)
    assertTrue(stillReading.beginReturn(7L, currentStatus = ReadingStatus.READING))
    assertEquals(SharedCoverOrigin.HOME, stillReading.request?.origin)
    assertFalse(stillReading.request?.returnToLibraryFromHome ?: true)
  }

  @Test
  fun aspectCompatibilityKeepsCropContractAndRejectsFitOutliers() {
    // Portrait Home / grid / typographic: exactly 2:3.
    assertTrue(sharedCoverAspectCompatible(400f, 600f))
    assertTrue(sharedCoverAspectCompatible(408f, 612f))
    // A photographic cover whose intrinsic ratio is near 2:3 coincides.
    assertTrue(sharedCoverAspectCompatible(660f, 1000f))
    // Fit photographs outside tolerance open normally, never re-cropped.
    assertFalse(sharedCoverAspectCompatible(600f, 600f))
    assertFalse(sharedCoverAspectCompatible(900f, 600f))
    assertFalse(sharedCoverAspectCompatible(300f, 900f))
    assertFalse(sharedCoverAspectCompatible(0f, 600f))
    assertFalse(sharedCoverAspectCompatible(Float.NaN, 600f))
  }
}
