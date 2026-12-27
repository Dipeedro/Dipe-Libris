package com.example.feature.library

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import com.example.core.model.CatalogBook
import com.example.core.model.Edition
import com.example.core.model.Work
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
    // Asymmetric front-loaded curve: formation is already perceptible in the
    // first tenth of the 4s clock, unlike a symmetric ease-in-out.
    assertTrue(sharedCoverFormationProgress(0.1f) > 0.2f)
    assertTrue(sharedCoverFormationProgress(0.25f) > 0.45f)
    // Long accommodation: the last tenth moves little.
    assertTrue(sharedCoverFormationProgress(1f) - sharedCoverFormationProgress(0.9f) < 0.05f)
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
}
