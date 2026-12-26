package com.example.core.designsystem.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C1 first-frame readiness: the stage must never present provisional
 * materials. These cases mirror the opening sequence of the Book Detail
 * hero, cold cache and warm cache, including the state machine that feeds
 * the gate (warm bitmap + cold analysis was the spine-color swap).
 */
class StageFirstFrameReadinessTest {

  private fun ready(
    hasActiveCoverUri: Boolean = true,
    hasPresentableCover: Boolean,
    isPhotoLoading: Boolean,
    analysisState: StagePhotoAnalysisState,
    isAnalysisSettled: Boolean,
  ): Boolean =
    isStageFirstFrameReady(
      hasActiveCoverUri = hasActiveCoverUri,
      hasPresentableCover = hasPresentableCover,
      isPhotoLoading = isPhotoLoading,
      analysisState = analysisState,
      isAnalysisSettled = isAnalysisSettled,
    )

  private fun action(
    hasActiveCoverUri: Boolean = true,
    analysisState: StagePhotoAnalysisState,
    isAnalysisSettled: Boolean,
    hasPresentableCover: Boolean,
    isPhotoLoading: Boolean,
    hasResolvedPhotoAnalysis: Boolean = false,
  ): StagePhotoAnalysisAction =
    stagePhotoAnalysisAction(
      hasActiveCoverUri = hasActiveCoverUri,
      analysisState = analysisState,
      isAnalysisSettled = isAnalysisSettled,
      hasPresentableCover = hasPresentableCover,
      isPhotoLoading = isPhotoLoading,
      hasResolvedPhotoAnalysis = hasResolvedPhotoAnalysis,
    )

  @Test
  fun typographicBookIsReadyImmediately() {
    assertTrue(
      ready(
        hasActiveCoverUri = false,
        hasPresentableCover = false,
        isPhotoLoading = false,
        analysisState = StagePhotoAnalysisState.UNAVAILABLE,
        isAnalysisSettled = true,
      )
    )
  }

  @Test
  fun coldCacheWaitsForCoverAndAnalysis() {
    // Cover still loading, analysis pending: nothing presented.
    assertFalse(
      ready(
        hasPresentableCover = false,
        isPhotoLoading = true,
        analysisState = StagePhotoAnalysisState.PENDING,
        isAnalysisSettled = false,
      )
    )
    // Cover decoded but analysis still pending: spine/back colors would be
    // provisional, still nothing presented.
    assertFalse(
      ready(
        hasPresentableCover = true,
        isPhotoLoading = false,
        analysisState = StagePhotoAnalysisState.PENDING,
        isAnalysisSettled = false,
      )
    )
    // Both settled: final appearance presented.
    assertTrue(
      ready(
        hasPresentableCover = true,
        isPhotoLoading = false,
        analysisState = StagePhotoAnalysisState.RESOLVED,
        isAnalysisSettled = true,
      )
    )
  }

  @Test
  fun warmBitmapColdAnalysisAnalyzesCachedBitmapAndGateStaysClosed() {
    // Opening from library/home: cached bitmap presentable, analysis cold,
    // stage-size decode still loading. The machine must analyze the cached
    // bitmap, never settle as unavailable mid-load.
    assertEquals(
      StagePhotoAnalysisAction.ANALYZE_PRESENTABLE,
      action(
        analysisState = StagePhotoAnalysisState.PENDING,
        isAnalysisSettled = false,
        hasPresentableCover = true,
        isPhotoLoading = true,
      ),
    )
    // Before the attempt resolves, the gate is closed even though a cover
    // is presentable.
    assertFalse(
      ready(
        hasPresentableCover = true,
        isPhotoLoading = true,
        analysisState = StagePhotoAnalysisState.PENDING,
        isAnalysisSettled = false,
      )
    )
    // A transient unavailable raised mid-load must not open the gate with
    // provisional typographic materials.
    assertFalse(
      ready(
        hasPresentableCover = true,
        isPhotoLoading = true,
        analysisState = StagePhotoAnalysisState.UNAVAILABLE,
        isAnalysisSettled = false,
      )
    )
    // Analysis of the cached bitmap resolves: first visible frame already
    // carries the photo palette, without waiting for the stage decode.
    val (state, settled) =
      stagePhotoAnalysisAfterAttempt(analysisResolved = true, isPhotoLoading = true)
    assertEquals(StagePhotoAnalysisState.RESOLVED, state)
    assertTrue(settled)
    assertTrue(
      ready(
        hasPresentableCover = true,
        isPhotoLoading = true,
        analysisState = state,
        isAnalysisSettled = settled,
      )
    )
  }

  @Test
  fun warmCachePresentsOnFirstFrame() {
    // Cached bitmap presentable + cached analysis resolved synchronously,
    // stage decode may still be loading.
    assertTrue(
      ready(
        hasPresentableCover = true,
        isPhotoLoading = true,
        analysisState = StagePhotoAnalysisState.RESOLVED,
        isAnalysisSettled = true,
      )
    )
    assertEquals(
      StagePhotoAnalysisAction.KEEP_SETTLED,
      action(
        analysisState = StagePhotoAnalysisState.RESOLVED,
        isAnalysisSettled = true,
        hasPresentableCover = true,
        isPhotoLoading = true,
        hasResolvedPhotoAnalysis = true,
      ),
    )
    // Cached analysis but no bitmap yet: wait for the cover itself rather
    // than showing final materials around a missing front cover.
    assertFalse(
      ready(
        hasPresentableCover = false,
        isPhotoLoading = true,
        analysisState = StagePhotoAnalysisState.RESOLVED,
        isAnalysisSettled = true,
      )
    )
  }

  @Test
  fun failedLoadSettlesIntoTypographicFallback() {
    // Load settled without a cover: machine settles unavailable and the
    // typographic appearance is final.
    assertEquals(
      StagePhotoAnalysisAction.SETTLE_UNAVAILABLE,
      action(
        analysisState = StagePhotoAnalysisState.PENDING,
        isAnalysisSettled = false,
        hasPresentableCover = false,
        isPhotoLoading = false,
      ),
    )
    assertTrue(
      ready(
        hasPresentableCover = false,
        isPhotoLoading = false,
        analysisState = StagePhotoAnalysisState.UNAVAILABLE,
        isAnalysisSettled = true,
      )
    )
    // But a resolved photo palette without its cover is not final yet; the
    // rejection path swaps the active URI and resets the state.
    assertFalse(
      ready(
        hasPresentableCover = false,
        isPhotoLoading = false,
        analysisState = StagePhotoAnalysisState.RESOLVED,
        isAnalysisSettled = true,
      )
    )
  }

  @Test
  fun errorWithCachedBitmapStillAnalyzesAndSettles() {
    // Stage decode errored but a cached bitmap is presentable: analyze it
    // instead of discarding the cover or deadlocking the gate.
    assertEquals(
      StagePhotoAnalysisAction.ANALYZE_PRESENTABLE,
      action(
        analysisState = StagePhotoAnalysisState.PENDING,
        isAnalysisSettled = false,
        hasPresentableCover = true,
        isPhotoLoading = false,
      ),
    )
    val (state, settled) =
      stagePhotoAnalysisAfterAttempt(analysisResolved = true, isPhotoLoading = false)
    assertTrue(
      ready(
        hasPresentableCover = true,
        isPhotoLoading = false,
        analysisState = state,
        isAnalysisSettled = settled,
      )
    )
  }

  @Test
  fun failedAnalysisWithCoverIsFinalOnlyOnceSettled() {
    // Extraction failed on the cached bitmap while the stage decode is
    // still loading: not final, gate stays closed for the stage attempt.
    val (pendingState, pendingSettled) =
      stagePhotoAnalysisAfterAttempt(analysisResolved = false, isPhotoLoading = true)
    assertEquals(StagePhotoAnalysisState.PENDING, pendingState)
    assertFalse(pendingSettled)
    assertFalse(
      ready(
        hasPresentableCover = true,
        isPhotoLoading = true,
        analysisState = pendingState,
        isAnalysisSettled = pendingSettled,
      )
    )
    // Extraction failed on the final drawable: typographic-derived
    // materials around the photo front are final, gate must not deadlock,
    // and a later drawable identity must not re-analyze and swap colors.
    val (state, settled) =
      stagePhotoAnalysisAfterAttempt(analysisResolved = false, isPhotoLoading = false)
    assertEquals(StagePhotoAnalysisState.UNAVAILABLE, state)
    assertTrue(settled)
    assertTrue(
      ready(
        hasPresentableCover = true,
        isPhotoLoading = false,
        analysisState = state,
        isAnalysisSettled = settled,
      )
    )
    assertEquals(
      StagePhotoAnalysisAction.KEEP_SETTLED,
      action(
        analysisState = state,
        isAnalysisSettled = settled,
        hasPresentableCover = true,
        isPhotoLoading = false,
      ),
    )
  }

  @Test
  fun resolvedStateWithoutAnalysisObjectDoesNotKeepSettled() {
    // Inconsistent resolved flag without an analysis must re-attempt rather
    // than present provisional materials.
    assertEquals(
      StagePhotoAnalysisAction.ANALYZE_PRESENTABLE,
      action(
        analysisState = StagePhotoAnalysisState.RESOLVED,
        isAnalysisSettled = true,
        hasPresentableCover = true,
        isPhotoLoading = false,
        hasResolvedPhotoAnalysis = false,
      ),
    )
  }
}
