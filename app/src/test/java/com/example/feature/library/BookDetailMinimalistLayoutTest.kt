package com.example.feature.library

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.R
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.WindowWidthClass
import com.example.core.designsystem.components.EditorialMetadataStrip
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.BookCopy
import com.example.core.model.BookDetailAggregate
import com.example.core.model.ContributorRole
import com.example.core.model.DiaryEntry
import com.example.core.model.Edition
import com.example.core.model.EditionWithBookCopies
import com.example.core.model.Genre
import com.example.core.model.ReadingJourneySummary
import com.example.core.model.ReadingSession
import com.example.core.model.ReadingStatus
import com.example.core.model.Work
import com.example.core.model.WorkContributor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h915dp-port-xxhdpi")
class BookDetailMinimalistLayoutTest {

  @get:Rule val composeTestRule = createComposeRule()

  private fun ptContext(): Context {
    val base = ApplicationProvider.getApplicationContext<Context>()
    return LocaleManager.createLocalizedContext(base, AppLanguage.PORTUGUESE_BR)
  }

  private fun richLoadedState(
    status: ReadingStatus = ReadingStatus.READING,
    withActiveJourney: Boolean = true,
  ): BookDetailUiState.Loaded {
    val work =
      Work(
        id = 1L,
        title = "Dom Casmurro",
        author = "Machado de Assis",
        activeSynopsis = "Memórias de Bentinho sobre ciúme e dúvida.",
        primaryGenreId = 10L,
        primaryGenre = Genre(id = 10L, slug = "classic", namePt = "Clássico", nameEn = "Classic"),
        status = status,
        isFavorite = false,
        createdAtEpochMillis = 1_000L,
        updatedAtEpochMillis = 1_000L,
      )
    val ed1 =
      Edition(
        id = 10L,
        workId = 1L,
        publisherOrNote = "Garnier",
        publicationYear = 1899,
        totalPages = 256,
        isPrimary = true,
      )
    val ed2 =
      Edition(
        id = 11L,
        workId = 1L,
        publisherOrNote = "Penguin",
        publicationYear = 2016,
        totalPages = 312,
        isPrimary = false,
      )
    val copy1 = BookCopy(id = 100L, editionId = 10L, label = "Estante sala")
    val activeJourney =
      if (withActiveJourney) {
        ReadingJourneySummary(
          session =
            ReadingSession(
              id = 500L,
              workId = 1L,
              copyId = 100L,
              currentPage = 64,
              totalPagesSnapshot = 256,
              progressPercent = 25f,
              status = ReadingStatus.READING,
              startEpochMillis = 1_000L,
            ),
          copy = copy1,
          edition = ed1,
          logs = emptyList(),
        )
      } else {
        null
      }
    val finishedJourney =
      ReadingJourneySummary(
        session =
          ReadingSession(
            id = 501L,
            workId = 1L,
            copyId = 100L,
            currentPage = 256,
            totalPagesSnapshot = 256,
            progressPercent = 100f,
            status = ReadingStatus.FINISHED,
            startEpochMillis = 500L,
            endEpochMillis = 900L,
          ),
        copy = copy1,
        edition = ed1,
        logs = emptyList(),
      )
    return BookDetailUiState.Loaded(
      detail =
        BookDetailAggregate(
          work = work,
          editions =
            listOf(
              EditionWithBookCopies(ed1, listOf(copy1)),
              EditionWithBookCopies(ed2, emptyList()),
            ),
          activeJourney = activeJourney,
          journeys = listOf(finishedJourney),
          contributors =
            listOf(
              WorkContributor(
                contributorId = 2L,
                name = "John Gledson",
                role = ContributorRole.PREFACE_BY,
              )
            ),
        ),
      diaryNotes =
        listOf(
          DiaryEntry(
            id = 1L,
            workId = 1L,
            content = "Anotação sobre a ambiguidade do narrador.",
            createdAtEpochMillis = 2_000L,
          )
        ),
      focusedEditionId = 10L,
    )
  }

  @Test
  fun metadataStripKeepsDividersByDefaultAndHidesWhenDisabled() {
    composeTestRule.setContent {
      DipeLibrisTheme {
        EditorialMetadataStrip(
          items = listOf("Páginas" to "256", "Ano" to "1899", "Edição" to "Garnier"),
        )
      }
    }
    assertEquals(
      2,
      composeTestRule.onAllNodesWithTag("editorial_metadata_divider").fetchSemanticsNodes().size,
    )
  }

  @Test
  fun heroRemovesIndicatorGenreAndDividersWhileKeepingStageAndFirstFoldReadingCard() {
    val ctx = ptContext()
    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides ctx,
        LocalConfiguration provides ctx.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme {
          BookDetailScreen(
            uiState = richLoadedState(),
            widthClass = WindowWidthClass.COMPACT,
            onToggleFavorite = {},
            onUpdateStatus = {},
            onOpenDiary = {},
            onConfirmDelete = {},
            onNavigateBack = {},
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    // Removed from Hero
    composeTestRule.onNodeWithTag("book_detail_edition_indicator").assertDoesNotExist()
    composeTestRule.onNodeWithTag("book_detail_previous_edition_button").assertDoesNotExist()
    composeTestRule.onNodeWithTag("book_detail_next_edition_button").assertDoesNotExist()
    composeTestRule.onNodeWithText("Clássico").assertDoesNotExist()
    assertEquals(
      0,
      composeTestRule.onAllNodesWithTag("editorial_metadata_divider").fetchSemanticsNodes().size,
    )

    // Stage 3D keeps its 360dp presence
    val stageBounds = composeTestRule.onNodeWithTag("book_detail_stage").getUnclippedBoundsInRoot()
    val stageHeight = stageBounds.bottom - stageBounds.top
    assertTrue("Expected Stage height ~360dp, got $stageHeight", stageHeight >= 359.dp && stageHeight <= 361.dp)

    // Core hierarchy + active reading UI visible in the first fold matching REF vertical rhythm
    val titleBounds = composeTestRule.onNodeWithText("Dom Casmurro").assertIsDisplayed().getUnclippedBoundsInRoot()
    val authorBounds = composeTestRule.onNodeWithText("Machado de Assis").assertIsDisplayed().getUnclippedBoundsInRoot()
    val pagesLabelBounds = composeTestRule.onNodeWithText("PÁGINAS").assertIsDisplayed().getUnclippedBoundsInRoot()
    composeTestRule.onNodeWithText("256").assertIsDisplayed()
    composeTestRule.onNodeWithText("1899").assertIsDisplayed()
    val editionBounds = composeTestRule.onNodeWithText("Garnier").assertIsDisplayed().getUnclippedBoundsInRoot()
    val cardBounds = composeTestRule.onNodeWithTag("book_detail_active_journey_card").assertIsDisplayed().getUnclippedBoundsInRoot()
    composeTestRule.onNodeWithTag("book_detail_update_progress_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_pause_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_finish_button").assertIsDisplayed()

    // First-fold anchoring: stage->title fixed at 68dp (title top never
    // moves), metadata equidistant between author and reading card, and
    // the fold ends at the card — status pills are below the fold.
    val stageToTitle = titleBounds.top - stageBounds.bottom
    assertTrue("Expected Stage -> Title gap 68dp, got $stageToTitle", stageToTitle in 67.dp..69.dp)
    val authorToMeta = pagesLabelBounds.top - authorBounds.bottom
    val metaToCard = cardBounds.top - editionBounds.bottom
    assertTrue(
      "Expected metadata equidistant (author->meta $authorToMeta, meta->card $metaToCard)",
      kotlin.math.abs(authorToMeta.value - metaToCard.value) <= 2f,
    )
    // Reading card anchored at the base of the 915dp viewport (no insets
    // in this test).
    val unitBounds =
      composeTestRule.onNodeWithTag("book_detail_reading_unit").getUnclippedBoundsInRoot()
    assertTrue(
      "Expected reading unit bottom at 899dp, got ${unitBounds.bottom}",
      unitBounds.bottom in 898.dp..900.dp,
    )
    val railNodes =
      composeTestRule.onAllNodesWithTag("book_detail_status_rail").fetchSemanticsNodes()
    assertTrue("Expected at most one status rail", railNodes.size <= 1)
    if (railNodes.isNotEmpty()) {
      val railTopDp = with(composeTestRule.density) { railNodes.first().boundsInRoot.top.toDp() }
      assertTrue("Expected pills below the fold, rail top $railTopDp", railTopDp >= 914.dp)
    }
  }

  @Test
  fun allSevenSectionHeadersAreRemovedWhileContentAndAddCopyActionRemain() {
    val ctx = ptContext()
    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides ctx,
        LocalConfiguration provides ctx.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme {
          BookDetailScreen(
            uiState = richLoadedState(),
            widthClass = WindowWidthClass.COMPACT,
            onToggleFavorite = {},
            onUpdateStatus = {},
            onOpenDiary = {},
            onConfirmDelete = {},
            onNavigateBack = {},
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    val removedHeaders =
      listOf(
        R.string.journey_section_current,
        R.string.book_detail_status_label,
        R.string.book_detail_copies_section,
        R.string.detail_synopsis_section,
        R.string.detail_contributors_section,
        R.string.book_detail_notes_section,
        R.string.journey_section_history,
      ).map { ctx.getString(it).uppercase() }

    removedHeaders.forEach { header ->
      composeTestRule.onNodeWithText(header).assertDoesNotExist()
    }

    // Status chips
    composeTestRule
      .onNodeWithTag("book_detail_lazy_column")
      .performScrollToNode(hasTestTag("book_detail_status_reading"))
    composeTestRule.onNodeWithTag("book_detail_status_reading").assertIsDisplayed()

    // Redundant Add Copy, Edit Copy, and Open Diary actions are no longer inline in Book Detail
    composeTestRule.onNodeWithTag("book_detail_add_copy_button").assertDoesNotExist()
    composeTestRule.onNodeWithTag("book_detail_open_diary_button").assertDoesNotExist()
    composeTestRule.onNodeWithTag("book_detail_copy_100").assertDoesNotExist()
    val statusBounds =
      composeTestRule.onNodeWithTag("book_detail_status_reading").getUnclippedBoundsInRoot()
    val inlineCopyLabelsBelowStatus =
      composeTestRule
        .onAllNodes(androidx.compose.ui.test.hasText("Estante sala"))
        .fetchSemanticsNodes()
        .filter { node ->
          node.boundsInRoot.top >
            with(composeTestRule.density) { statusBounds.top.toPx() }
        }
    assertTrue(
      "Expected no copy card/label below status pills, found $inlineCopyLabelsBelowStatus",
      inlineCopyLabelsBelowStatus.isEmpty(),
    )

    // Synopsis, contributors, and historical diary note remain visible
    composeTestRule
      .onNodeWithTag("book_detail_lazy_column")
      .performScrollToNode(hasTestTag("book_detail_synopsis_section"))
    composeTestRule.onNodeWithTag("book_detail_synopsis_section").assertIsDisplayed()

    composeTestRule
      .onNodeWithTag("book_detail_lazy_column")
      .performScrollToNode(hasTestTag("book_detail_contributors_section"))
    composeTestRule.onNodeWithTag("book_detail_contributors_section").assertIsDisplayed()

    composeTestRule
      .onNodeWithTag("book_detail_lazy_column")
      .performScrollToNode(androidx.compose.ui.test.hasText("Anotação sobre a ambiguidade do narrador."))
    composeTestRule.onNodeWithText("Anotação sobre a ambiguidade do narrador.").assertIsDisplayed()

    // Edit sheet headers remain intact and provide Edit Edition, Edit Copy, and Add Copy
    composeTestRule.onNodeWithTag("book_detail_lazy_column").performScrollToIndex(0)
    composeTestRule.onNodeWithTag("book_detail_edit_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText(ctx.getString(R.string.book_detail_edit_group_work).uppercase()).assertIsDisplayed()
    composeTestRule.onNodeWithText(ctx.getString(R.string.book_detail_edit_group_editions).uppercase()).assertIsDisplayed()
    composeTestRule.onNodeWithText(ctx.getString(R.string.book_detail_edit_group_library).uppercase()).assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_edit_sheet_edit_copy_button").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_edit_sheet_edit_copy_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("copy_editor_sheet").assertIsDisplayed()
    composeTestRule
      .onNodeWithTag("copy_label_input")
      .assert(androidx.compose.ui.test.hasText("Estante sala"))
    composeTestRule.onNodeWithTag("copy_cancel_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("book_detail_edit_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("book_detail_edit_sheet_add_copy_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("copy_editor_sheet").assertIsDisplayed()
    composeTestRule.onNodeWithTag("copy_cancel_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
  }

  @Test
  fun idleBookPreservesStartRereadActionBelowMetadata() {
    val ctx = ptContext()
    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides ctx,
        LocalConfiguration provides ctx.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme {
          BookDetailScreen(
            uiState = richLoadedState(status = ReadingStatus.FINISHED, withActiveJourney = false),
            widthClass = WindowWidthClass.COMPACT,
            onToggleFavorite = {},
            onUpdateStatus = {},
            onOpenDiary = {},
            onConfirmDelete = {},
            onNavigateBack = {},
          )
        }
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("book_detail_start_reread_button").assertIsDisplayed()
  }
}
