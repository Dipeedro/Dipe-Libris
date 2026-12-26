package com.example.feature.library

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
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
