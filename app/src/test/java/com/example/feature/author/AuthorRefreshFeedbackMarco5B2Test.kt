package com.example.feature.author

import com.example.core.data.local.db.ContributorEntity
import com.example.core.data.repository.ContributorEnrichmentOutcome
import com.example.core.data.repository.ContributorEnrichmentResult
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Marco 5B.2 (slice C): manual-refresh feedback mapping, refresh-button
 * visibility semantics and biography-language display. The profile and
 * enrichment repositories are concrete Room-backed classes, so the
 * ViewModel feedback path is covered through the extracted pure mapping
 * the ViewModel itself uses; origin gating (automatic and
 * post-confirmation enrichment stay silent) lives in the ViewModel.
 */
class AuthorRefreshFeedbackMarco5B2Test {

  private fun feedback(
    outcome: ContributorEnrichmentOutcome,
    isPartial: Boolean = false,
  ): AuthorRefreshFeedback? =
    authorRefreshFeedbackFor(
      ContributorEnrichmentResult(outcome = outcome, isPartial = isPartial)
    )

  @Test
  fun enrichedCompleteIsUpdated() {
    assertEquals(
      AuthorRefreshFeedback.UPDATED,
      feedback(ContributorEnrichmentOutcome.ENRICHED),
    )
  }

  @Test
  fun enrichedPartialIsPartialNeverUpdated() {
    assertEquals(
      AuthorRefreshFeedback.PARTIAL,
      feedback(ContributorEnrichmentOutcome.ENRICHED, isPartial = true),
    )
  }

  @Test
  fun noDataCompleteIsNoData() {
    // Covers both "already current" and "no usable data"; the copy
    // ("no new information") is honest for both.
    assertEquals(
      AuthorRefreshFeedback.NO_DATA,
      feedback(ContributorEnrichmentOutcome.NO_DATA),
    )
  }

  @Test
  fun noDataPartialIsPartial() {
    assertEquals(
      AuthorRefreshFeedback.PARTIAL,
      feedback(ContributorEnrichmentOutcome.NO_DATA, isPartial = true),
    )
  }

  @Test
  fun failedAndNotFoundAreFailed() {
    assertEquals(
      AuthorRefreshFeedback.FAILED,
      feedback(ContributorEnrichmentOutcome.FAILED),
    )
    assertEquals(
      AuthorRefreshFeedback.FAILED,
      feedback(ContributorEnrichmentOutcome.FAILED, isPartial = true),
    )
    assertEquals(
      AuthorRefreshFeedback.FAILED,
      feedback(ContributorEnrichmentOutcome.NOT_FOUND),
    )
  }

  @Test
  fun skippedFreshIsUnchangedAndNoIdentifierIsNoData() {
    assertEquals(
      AuthorRefreshFeedback.UNCHANGED,
      feedback(ContributorEnrichmentOutcome.SKIPPED_FRESH),
    )
    assertEquals(
      AuthorRefreshFeedback.NO_DATA,
      feedback(ContributorEnrichmentOutcome.SKIPPED_NO_IDENTIFIER),
    )
  }

  @Test
  fun conflictAndIdentitySkipStaySilent() {
    // The profile's own conflict/identity state already announces these;
    // feedback must not duplicate the alert.
    assertNull(feedback(ContributorEnrichmentOutcome.CONFLICT_DETECTED))
    assertNull(
      feedback(ContributorEnrichmentOutcome.CONFLICT_DETECTED, isPartial = true)
    )
    assertNull(feedback(ContributorEnrichmentOutcome.SKIPPED_IDENTITY))
  }

  @Test
  fun refreshStaysVisibleWhileRefreshingButNotTappable() {
    val confirmed =
      AuthorPresentation(
        contributorId = 1,
        name = "Machado de Assis",
        identityState = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
      )
    val idle =
      AuthorDetailUiState(isLoading = false, presentation = confirmed)
    assertTrue(idle.isRefreshVisible)
    assertTrue(idle.canRefresh)

    val refreshing = idle.copy(isRefreshing = true)
    assertTrue(refreshing.isRefreshVisible)
    assertFalse(refreshing.canRefresh)

    val unresolved =
      idle.copy(
        presentation =
          confirmed.copy(
            identityState = ContributorEntity.IDENTITY_UNRESOLVED
          )
      )
    assertFalse(unresolved.isRefreshVisible)
    assertFalse(unresolved.canRefresh)
  }

  @Test
  fun biographyLanguageDisplayNameIsLocalizedAndNeverInvented() {
    val ptBr = Locale.forLanguageTag("pt-BR")
    assertEquals(
      "português (Brasil)",
      biographyLanguageDisplayName("pt-br", ptBr),
    )
    assertEquals("inglês", biographyLanguageDisplayName("en", ptBr))
    assertEquals(
      "English",
      biographyLanguageDisplayName("en", Locale.ENGLISH),
    )
    assertNull(biographyLanguageDisplayName(null, ptBr))
    assertNull(biographyLanguageDisplayName("", ptBr))
    assertNull(biographyLanguageDisplayName("  ", ptBr))
    assertNull(biographyLanguageDisplayName("not a tag!", ptBr))
  }
}
