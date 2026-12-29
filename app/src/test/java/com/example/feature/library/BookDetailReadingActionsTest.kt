package com.example.feature.library

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import com.example.core.model.ReadingJourneySummary
import com.example.core.model.ReadingSession
import com.example.core.model.ReadingStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h915dp-port-xxhdpi")
class BookDetailReadingActionsTest {

  @get:Rule val composeTestRule = createComposeRule()

  private fun ptContext(): Context {
    val base = ApplicationProvider.getApplicationContext<Context>()
    return LocaleManager.createLocalizedContext(base, AppLanguage.PORTUGUESE_BR)
  }

  private fun journeySummary(status: ReadingStatus): ReadingJourneySummary =
    ReadingJourneySummary(
      session =
        ReadingSession(
          id = 10L,
          workId = 1L,
          copyId = null,
          rereadNumber = 1,
          status = status,
          currentPage = 120,
          totalPagesSnapshot = 300,
          progressPercent = 40f,
          startEpochMillis = 1_000L,
        ),
      edition = null,
      copy = null,
      logs = emptyList(),
    )

  @Test
  fun readingStateShowsExpandedPrimaryActionAndEqualCircularIconButtons() {
    val ctx = ptContext()
    var progressClicks = 0
    var pauseClicks = 0
    var finishClicks = 0

    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides ctx,
        LocalConfiguration provides ctx.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
          CurrentReadingJourneySection(
            activeJourney = journeySummary(ReadingStatus.READING),
            hasPastJourneys = false,
            workStatus = ReadingStatus.READING,
            focusedEditionId = 2L,
            language = AppLanguage.PORTUGUESE_BR,
            onOpenProgress = { progressClicks++ },
            onStartReading = {},
            onStartReread = {},
            onPause = { pauseClicks++ },
            onResume = {},
            onFinish = { finishClicks++ },
            onJumpToReadingEdition = {},
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    val updateBounds =
      composeTestRule
        .onNodeWithTag("book_detail_update_progress_button")
        .assertIsDisplayed()
        .getUnclippedBoundsInRoot()
    val pauseBounds =
      composeTestRule
        .onNodeWithTag("book_detail_pause_button")
        .assertIsDisplayed()
        .getUnclippedBoundsInRoot()
    val finishBounds =
      composeTestRule
        .onNodeWithTag("book_detail_finish_button")
        .assertIsDisplayed()
        .getUnclippedBoundsInRoot()

    val updateWidth = updateBounds.right - updateBounds.left
    val pauseWidth = pauseBounds.right - pauseBounds.left
    val pauseHeight = pauseBounds.bottom - pauseBounds.top
    val finishWidth = finishBounds.right - finishBounds.left
    val finishHeight = finishBounds.bottom - finishBounds.top

    assertTrue("Expected expanded Atualizar progresso button, got $updateWidth", updateWidth >= 180.dp)
    assertEquals(48.dp, pauseWidth)
    assertEquals(48.dp, pauseHeight)
    assertEquals(pauseWidth, finishWidth)
    assertEquals(pauseHeight, finishHeight)

    composeTestRule.onNodeWithText("Atualizar progresso").assertIsDisplayed()
    composeTestRule.onNodeWithText("Pausar").assertDoesNotExist()
    composeTestRule.onNodeWithText("Concluir").assertDoesNotExist()

    composeTestRule.onNodeWithContentDescription("Pausar leitura").assertIsDisplayed().performClick()
    composeTestRule.onNodeWithContentDescription("Concluir leitura").assertIsDisplayed().performClick()
    composeTestRule.onNodeWithTag("book_detail_update_progress_button").performClick()

    assertEquals(1, progressClicks)
    assertEquals(1, pauseClicks)
    assertEquals(1, finishClicks)
  }

  @Test
  fun pausedStatePreservesResumeTextAndCircularFinishButton() {
    val ctx = ptContext()
    var resumeClicks = 0
    var finishClicks = 0

    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides ctx,
        LocalConfiguration provides ctx.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.SEPIA) {
          CurrentReadingJourneySection(
            activeJourney = journeySummary(ReadingStatus.PAUSED),
            hasPastJourneys = false,
            workStatus = ReadingStatus.PAUSED,
            focusedEditionId = 2L,
            language = AppLanguage.PORTUGUESE_BR,
            onOpenProgress = {},
            onStartReading = {},
            onStartReread = {},
            onPause = {},
            onResume = { resumeClicks++ },
            onFinish = { finishClicks++ },
            onJumpToReadingEdition = {},
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("book_detail_pause_button").assertDoesNotExist()
    composeTestRule.onNodeWithTag("book_detail_resume_button").assertIsDisplayed().performClick()
    composeTestRule.onNodeWithContentDescription("Concluir leitura").assertIsDisplayed().performClick()
    composeTestRule.onNodeWithText("Concluir").assertDoesNotExist()

    assertEquals(1, resumeClicks)
    assertEquals(1, finishClicks)
  }

  @Test
  fun readingControlsRenderInDarkTintaTheme() {
    val ctx = ptContext()
    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides ctx,
        LocalConfiguration provides ctx.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.INK) {
          CurrentReadingJourneySection(
            activeJourney = journeySummary(ReadingStatus.READING),
            hasPastJourneys = false,
            workStatus = ReadingStatus.READING,
            focusedEditionId = 2L,
            language = AppLanguage.PORTUGUESE_BR,
            onOpenProgress = {},
            onStartReading = {},
            onStartReread = {},
            onPause = {},
            onResume = {},
            onFinish = {},
            onJumpToReadingEdition = {},
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("book_detail_update_progress_button").assertIsDisplayed()
    composeTestRule.onNodeWithContentDescription("Pausar leitura").assertIsDisplayed()
    composeTestRule.onNodeWithContentDescription("Concluir leitura").assertIsDisplayed()
  }
}
