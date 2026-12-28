package com.example.feature.library

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookDetailStageGestureTest {
  private val slop = 18f

  @Test
  fun belowTouchSlopStaysUndecided() {
    assertEquals(
      BookDetailStageGestureLock.UNDECIDED,
      bookDetailStageGestureLock(Offset(17f, 0f), slop),
    )
    assertEquals(
      BookDetailStageGestureLock.UNDECIDED,
      bookDetailStageGestureLock(Offset(0f, -17f), slop),
    )
    assertEquals(
      BookDetailStageGestureLock.UNDECIDED,
      bookDetailStageGestureLock(Offset(12f, 12f), slop),
    )
  }

  @Test
  fun horizontalDominantLocksRotationBothDirections() {
    assertEquals(
      BookDetailStageGestureLock.ROTATE,
      bookDetailStageGestureLock(Offset(40f, 12f), slop),
    )
    assertEquals(
      BookDetailStageGestureLock.ROTATE,
      bookDetailStageGestureLock(Offset(-40f, -12f), slop),
    )
  }

  // Marco 6D: only a normal release of a rotation-locked contact starts
  // inertia. Scroll lock (which a second finger also forces), cancellation,
  // reduce-motion and a finger held still before release never do.
  @Test
  fun inertiaReleaseGateAcceptsOnlyFreshRotationRelease() {
    assertTrue(
      bookDetailStageInertiaReleaseAllowed(
        lock = BookDetailStageGestureLock.ROTATE,
        reduceMotion = false,
        cancelled = false,
        millisSinceLastSignificantMove = 0L,
      )
    )
    assertTrue(
      bookDetailStageInertiaReleaseAllowed(
        lock = BookDetailStageGestureLock.ROTATE,
        reduceMotion = false,
        cancelled = false,
        millisSinceLastSignificantMove = INERTIA_PHANTOM_GUARD_MILLIS,
      )
    )
  }

  @Test
  fun inertiaReleaseGateRejectsPhantomScrollCancelAndReduceMotion() {
    // Held still before release: no phantom momentum from old samples.
    assertFalse(
      bookDetailStageInertiaReleaseAllowed(
        lock = BookDetailStageGestureLock.ROTATE,
        reduceMotion = false,
        cancelled = false,
        millisSinceLastSignificantMove = INERTIA_PHANTOM_GUARD_MILLIS + 1L,
      )
    )
    // Scroll lock, including the second-finger abandonment path.
    assertFalse(
      bookDetailStageInertiaReleaseAllowed(
        lock = BookDetailStageGestureLock.SCROLL,
        reduceMotion = false,
        cancelled = false,
        millisSinceLastSignificantMove = 0L,
      )
    )
    assertFalse(
      bookDetailStageInertiaReleaseAllowed(
        lock = BookDetailStageGestureLock.UNDECIDED,
        reduceMotion = false,
        cancelled = false,
        millisSinceLastSignificantMove = 0L,
      )
    )
    // Cancelled contact.
    assertFalse(
      bookDetailStageInertiaReleaseAllowed(
        lock = BookDetailStageGestureLock.ROTATE,
        reduceMotion = false,
        cancelled = true,
        millisSinceLastSignificantMove = 0L,
      )
    )
    // Reduce motion: direct drag still works, autonomous motion does not.
    assertFalse(
      bookDetailStageInertiaReleaseAllowed(
        lock = BookDetailStageGestureLock.ROTATE,
        reduceMotion = true,
        cancelled = false,
        millisSinceLastSignificantMove = 0L,
      )
    )
  }

  @Test
  fun verticalDominantAndTiesLockScroll() {
    assertEquals(
      BookDetailStageGestureLock.SCROLL,
      bookDetailStageGestureLock(Offset(12f, 40f), slop),
    )
    assertEquals(
      BookDetailStageGestureLock.SCROLL,
      bookDetailStageGestureLock(Offset(-12f, -40f), slop),
    )
    assertEquals(
      BookDetailStageGestureLock.SCROLL,
      bookDetailStageGestureLock(Offset(30f, 30f), slop),
    )
  }
}
