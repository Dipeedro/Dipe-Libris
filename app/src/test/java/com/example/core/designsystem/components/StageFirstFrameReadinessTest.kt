package com.example.core.designsystem.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C1 first-frame readiness: the stage must never present provisional
 * materials. These cases mirror the opening sequence of the Book Detail
 * hero, cold cache and warm cache.
 */
class StageFirstFrameReadinessTest {

  @Test
  fun typographicBookIsReadyImmediately() {
    assertTrue(
      isStageFirstFrameReady(
        hasActiveCoverUri = false,
        hasPresentableCover = false,
        isPhotoLoading = false,
        analysisState = StagePhotoAnalysisState.UNAVAILABLE,
      )
    )
  }

  @Test
  fun coldCacheWaitsForCoverAndAnalysis() {
    // Cover still loading, analysis pending: nothing presented.
    assertFalse(
      isStageFirstFrameReady(
        hasActiveCoverUri = true,
        hasPresentableCover = false,
        isPhotoLoading = true,
        analysisState = StagePhotoAnalysisState.PENDING,
      )
    )
    // Cover decoded but analysis still pending: spine/back colors would be
    // provisional, still nothing presented.
    assertFalse(
      isStageFirstFrameReady(
        hasActiveCoverUri = true,
        hasPresentableCover = true,
        isPhotoLoading = false,
        analysisState = StagePhotoAnalysisState.PENDING,
      )
    )
    // Both settled: final appearance presented.
    assertTrue(
      isStageFirstFrameReady(
        hasActiveCoverUri = true,
        hasPresentableCover = true,
        isPhotoLoading = false,
        analysisState = StagePhotoAnalysisState.RESOLVED,
      )
    )
  }

  @Test
  fun warmCachePresentsOnFirstFrame() {
    // Cached bitmap presentable + cached analysis resolved synchronously.
    assertTrue(
      isStageFirstFrameReady(
        hasActiveCoverUri = true,
        hasPresentableCover = true,
        isPhotoLoading = false,
        analysisState = StagePhotoAnalysisState.RESOLVED,
      )
    )
    // Cached analysis but no bitmap yet: wait for the cover itself rather
    // than showing final materials around a missing front cover.
    assertFalse(
      isStageFirstFrameReady(
        hasActiveCoverUri = true,
        hasPresentableCover = false,
        isPhotoLoading = true,
        analysisState = StagePhotoAnalysisState.RESOLVED,
      )
    )
  }

  @Test
  fun failedLoadSettlesIntoTypographicFallback() {
    // Load settled without a cover and analysis unavailable: typographic
    // appearance is final.
    assertTrue(
      isStageFirstFrameReady(
        hasActiveCoverUri = true,
        hasPresentableCover = false,
        isPhotoLoading = false,
        analysisState = StagePhotoAnalysisState.UNAVAILABLE,
      )
    )
    // But a resolved photo palette without its cover is not final yet; the
    // rejection path swaps the active URI and resets the state.
    assertFalse(
      isStageFirstFrameReady(
        hasActiveCoverUri = true,
        hasPresentableCover = false,
        isPhotoLoading = false,
        analysisState = StagePhotoAnalysisState.RESOLVED,
      )
    )
  }

  @Test
  fun failedAnalysisWithCoverIsFinal() {
    // Extraction failed: typographic-derived materials around the photo
    // front are the final appearance, gate must not deadlock.
    assertTrue(
      isStageFirstFrameReady(
        hasActiveCoverUri = true,
        hasPresentableCover = true,
        isPhotoLoading = false,
        analysisState = StagePhotoAnalysisState.UNAVAILABLE,
      )
    )
  }
}
