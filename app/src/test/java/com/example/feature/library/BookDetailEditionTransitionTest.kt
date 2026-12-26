package com.example.feature.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookDetailEditionTransitionTest {

  @Test
  fun singleStepFromFocusedEdition() {
    assertEquals(1, bookDetailEditionTransitionTarget(0, null, 1, 3))
    assertEquals(0, bookDetailEditionTransitionTarget(1, null, -1, 3))
  }

  @Test
  fun rapidRequestsAccumulateFromPendingTarget() {
    // next-next before the first selection lands goes two editions ahead.
    assertEquals(2, bookDetailEditionTransitionTarget(0, 1, 1, 4))
    // next then previous nets back to the focused edition.
    assertEquals(1, bookDetailEditionTransitionTarget(1, 2, -1, 4))
    // previous-previous accumulates downward.
    assertEquals(0, bookDetailEditionTransitionTarget(2, 1, -1, 4))
  }

  @Test
  fun accumulatedTargetOutsideRangeIsRejected() {
    assertNull(bookDetailEditionTransitionTarget(0, null, -1, 3))
    assertNull(bookDetailEditionTransitionTarget(2, null, 1, 3))
    assertNull(bookDetailEditionTransitionTarget(0, 2, 1, 3))
    assertNull(bookDetailEditionTransitionTarget(2, 0, -1, 3))
    assertNull(bookDetailEditionTransitionTarget(0, null, 1, 0))
    assertNull(bookDetailEditionTransitionTarget(0, null, 1, 1))
  }

  @Test
  fun onlyLatestGenerationMaySelect() {
    assertTrue(isLatestEditionTransition(3, 3))
    assertFalse(isLatestEditionTransition(2, 3))
    assertFalse(isLatestEditionTransition(4, 3))
  }
}
