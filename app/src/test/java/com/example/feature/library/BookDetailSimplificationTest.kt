package com.example.feature.library

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.WindowWidthClass
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import com.example.core.model.BookCopy
import com.example.core.model.BookDetailAggregate
import com.example.core.model.DiaryEntry
import com.example.core.model.Edition
import com.example.core.model.EditionWithBookCopies
import com.example.core.model.ReadingJourneySummary
import com.example.core.model.ReadingSession
import com.example.core.model.ReadingStatus
import com.example.core.model.Work
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h915dp-port-xxhdpi")
class BookDetailSimplificationTest {

  @get:Rule val composeTestRule = createComposeRule()

  private fun ptContext(): Context {
    val base = ApplicationProvider.getApplicationContext<Context>()
    return LocaleManager.createLocalizedContext(base, AppLanguage.PORTUGUESE_BR)
  }

  private fun buildLoaded(
    status: ReadingStatus,
    editions: List<EditionWithBookCopies>,
    hasPastJourney: Boolean = false,
    diaryNotes: List<DiaryEntry> = emptyList(),
  ): BookDetailUiState.Loaded {
    val work =
      Work(
        id = 1L,
        title = "Monet",
        author = "Nathalia Brodskaïa",
        status = status,
        createdAtEpochMillis = 1_000L,
        updatedAtEpochMillis = 1_000L,
      )
    val pastJourneys =
      if (hasPastJourney) {
        val firstEd = editions.firstOrNull()?.edition
        val firstCopy = editions.firstOrNull()?.copies?.firstOrNull()
        listOf(
          ReadingJourneySummary(
            session =
              ReadingSession(
                id = 99L,
                workId = 1L,
                copyId = firstCopy?.id,
                currentPage = 300,
                totalPagesSnapshot = firstEd?.totalPages ?: 300,
                progressPercent = 100f,
                status = ReadingStatus.FINISHED,
                startEpochMillis = 1_000L,
                endEpochMillis = 2_000L,
              ),
            copy = firstCopy,
            edition = firstEd,
            logs = emptyList(),
          )
        )
      } else {
        emptyList()
      }
    return BookDetailUiState.Loaded(
      detail =
        BookDetailAggregate(
          work = work,
          editions = editions,
          activeJourney = null,
          journeys = pastJourneys,
        ),
      diaryNotes = diaryNotes,
      focusedEditionId = editions.firstOrNull()?.edition?.id,
    )
  }

  private fun singleEdition(withCopy: Boolean = true): List<EditionWithBookCopies> {
    val ed = Edition(id = 10L, workId = 1L, publisherOrNote = "Taschen", publicationYear = 2011, totalPages = 950, isPrimary = true)
    val copies = if (withCopy) listOf(BookCopy(id = 101L, editionId = 10L, label = "Físico")) else emptyList()
    return listOf(EditionWithBookCopies(ed, copies))
  }

  private fun twoEditions(): List<EditionWithBookCopies> {
    val ed1 = Edition(id = 10L, workId = 1L, publisherOrNote = "Taschen", publicationYear = 2011, totalPages = 950, isPrimary = true)
    val ed2 = Edition(id = 11L, workId = 1L, publisherOrNote = "Cosac Naify", publicationYear = 2014, totalPages = 960, isPrimary = false)
    return listOf(
      EditionWithBookCopies(ed1, listOf(BookCopy(id = 101L, editionId = 10L, label = "Capa dura"))),
      EditionWithBookCopies(ed2, listOf(BookCopy(id = 102L, editionId = 11L, label = "Brochura"))),
    )
  }

  @Test
  fun singleEditionStartsReadingDirectlyWithoutSheet() {
    val ctx = ptContext()
    var startedCopyId: Long? = -1L
    var startedCount = 0

    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides ctx,
        LocalConfiguration provides ctx.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
          BookDetailScreen(
            uiState = buildLoaded(status = ReadingStatus.UNREAD, editions = singleEdition()),
            widthClass = WindowWidthClass.COMPACT,
            onToggleFavorite = {},
            onUpdateStatus = {},
            onOpenDiary = {},
            onConfirmDelete = {},
            onNavigateBack = {},
            onStartJourney = { copyId, _, onResult -> onResult(true);
              startedCopyId = copyId
              startedCount++
            },
          )
        }
      }
    }

    composeTestRule.onNodeWithTag("book_detail_start_reading_button").performClick()
    composeTestRule.waitForIdle()

    assertEquals(1, startedCount)
    assertEquals(101L, startedCopyId)
    composeTestRule.onNodeWithTag("start_journey_sheet").assertDoesNotExist()
  }

  @Test
  fun singleEditionStartsRereadDirectlyWithoutSheet() {
    val ctx = ptContext()
    var rereadCopyId: Long? = -1L
    var rereadCount = 0

    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides ctx,
        LocalConfiguration provides ctx.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.SEPIA) {
          BookDetailScreen(
            uiState =
              buildLoaded(
                status = ReadingStatus.FINISHED,
                editions = singleEdition(),
                hasPastJourney = true,
              ),
            widthClass = WindowWidthClass.COMPACT,
            onToggleFavorite = {},
            onUpdateStatus = {},
            onOpenDiary = {},
            onConfirmDelete = {},
            onNavigateBack = {},
            onStartReread = { copyId, _, onResult -> onResult(true);
              rereadCopyId = copyId
              rereadCount++
            },
          )
        }
      }
    }

    composeTestRule.onNodeWithTag("book_detail_start_reread_button").performClick()
    composeTestRule.waitForIdle()

    assertEquals(1, rereadCount)
    assertEquals(101L, rereadCopyId)
    composeTestRule.onNodeWithTag("start_journey_sheet").assertDoesNotExist()
  }

  @Test
  fun multipleEditionsKeepChoiceSheetOpenForStartAndReread() {
    val ctx = ptContext()
    var startedCount = 0

    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides ctx,
        LocalConfiguration provides ctx.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.INK) {
          BookDetailScreen(
            uiState = buildLoaded(status = ReadingStatus.UNREAD, editions = twoEditions()),
            widthClass = WindowWidthClass.COMPACT,
            onToggleFavorite = {},
            onUpdateStatus = {},
            onOpenDiary = {},
            onConfirmDelete = {},
            onNavigateBack = {},
            onStartJourney = { _, _, onResult -> startedCount++; onResult(true) },
          )
        }
      }
    }

    composeTestRule.onNodeWithTag("book_detail_start_reading_button").performClick()
    composeTestRule.waitForIdle()

    assertEquals(0, startedCount)
    composeTestRule.onNodeWithTag("start_journey_sheet").assertIsDisplayed()
  }

  @Test
  fun noEditionsSafelySkipsStartAndSheet() {
    val ctx = ptContext()
    var started = false
    var reread = false

    assertEquals(StartJourneyResolution.NoEdition, resolveStartJourneyAction(emptyList()))
    assertEquals(
      StartJourneyResolution.Direct(copyId = null),
      resolveStartJourneyAction(singleEdition(withCopy = false)),
    )

    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides ctx,
        LocalConfiguration provides ctx.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme {
          BookDetailScreen(
            uiState = buildLoaded(status = ReadingStatus.UNREAD, editions = emptyList()),
            widthClass = WindowWidthClass.COMPACT,
            onToggleFavorite = {},
            onUpdateStatus = {},
            onOpenDiary = {},
            onConfirmDelete = {},
            onNavigateBack = {},
            onStartJourney = { _, _, onResult -> started = true; onResult(true) },
            onStartReread = { _, _, onResult -> reread = true; onResult(true) },
          )
        }
      }
    }

    composeTestRule.onNodeWithTag("book_detail_start_reading_button").performClick()
    composeTestRule.waitForIdle()

    assertFalse(started)
    assertFalse(reread)
    composeTestRule.onNodeWithTag("start_journey_sheet").assertDoesNotExist()
  }

  @Test
  fun removesRedundantActionsBelowStatusAndDiaryButtonWhileKeepingEditSheetActionsAndNotes() {
    val ctx = ptContext()
    val sampleNote =
      DiaryEntry(
        id = 7L,
        workId = 1L,
        content = "Reflexão preservada no histórico.",
        createdAtEpochMillis = 5_000L,
      )

    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides ctx,
        LocalConfiguration provides ctx.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
          BookDetailScreen(
            uiState =
              buildLoaded(
                status = ReadingStatus.UNREAD,
                editions = singleEdition(),
                diaryNotes = listOf(sampleNote),
              ),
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

    // Removed from main Book Detail scroll body
    composeTestRule.onNodeWithTag("book_detail_add_copy_button").assertDoesNotExist()
    composeTestRule.onNodeWithTag("book_detail_edit_edition_button").assertDoesNotExist()
    composeTestRule.onNodeWithTag("book_detail_lazy_column").performScrollToNode(hasTestTag("book_detail_open_diary_button"))
    composeTestRule.onNodeWithTag("book_detail_open_diary_button").assertIsDisplayed()

    // Historical note remains readable (status pills now live in the
    // anchored first fold, so scroll to the note itself)
    composeTestRule
      .onNodeWithTag("book_detail_lazy_column")
      .performScrollToNode(androidx.compose.ui.test.hasText("Reflexão preservada no histórico."))
    composeTestRule.onNodeWithText("Reflexão preservada no histórico.").assertIsDisplayed()
    assertTrue(
      composeTestRule
        .onAllNodes(androidx.compose.ui.test.hasText("Novo exemplar"))
        .fetchSemanticsNodes()
        .isEmpty()
    )

    // Both actions are present and functional inside the Edit sheet
    composeTestRule
      .onNodeWithTag("book_detail_lazy_column")
      .performScrollToNode(hasTestTag("book_detail_edit_button"))
    composeTestRule.onNodeWithTag("book_detail_edit_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("book_detail_edit_edition_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("edition_editor_sheet").assertIsDisplayed()
    composeTestRule.onNodeWithTag("edition_cancel_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("book_detail_edit_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("book_detail_edit_sheet_add_copy_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("copy_editor_sheet").assertIsDisplayed()
  }
}
