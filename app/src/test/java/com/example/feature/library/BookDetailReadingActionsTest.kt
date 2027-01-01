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
  fun pausedStateShowsNormalResumeButtonInsteadOfStatsCard() {
    val ctx = ptContext()
    var resumeClicks = 0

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
            onFinish = {},
            onJumpToReadingEdition = {},
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    // Paused: the normal primary button replaces the statistics card,
    // keeping only a discreet caption of where reading stopped.
    composeTestRule.onNodeWithTag("book_detail_active_journey_card").assertDoesNotExist()
    composeTestRule.onNodeWithTag("book_detail_update_progress_button").assertDoesNotExist()
    composeTestRule.onNodeWithTag("book_detail_pause_button").assertDoesNotExist()
    composeTestRule.onNodeWithText("Pausado em p. 120 de 300 · 40%").assertIsDisplayed()
    composeTestRule.onNodeWithText("Retomar leitura").assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_resume_button").assertIsDisplayed().performClick()

    assertEquals(1, resumeClicks)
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

  private fun setSection(
    activeJourney: ReadingJourneySummary?,
    hasPastJourneys: Boolean,
    workStatus: ReadingStatus,
    onStartReading: (StartJourneyMode) -> Unit = {},
    onStartReread: () -> Unit = {},
  ) {
    val ctx = ptContext()
    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides ctx,
        LocalConfiguration provides ctx.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
          CurrentReadingJourneySection(
            activeJourney = activeJourney,
            hasPastJourneys = hasPastJourneys,
            workStatus = workStatus,
            focusedEditionId = 2L,
            language = AppLanguage.PORTUGUESE_BR,
            onOpenProgress = {},
            onStartReading = onStartReading,
            onStartReread = onStartReread,
            onPause = {},
            onResume = {},
            onFinish = {},
            onJumpToReadingEdition = {},
          )
        }
      }
    }
    composeTestRule.waitForIdle()
  }

  @Test
  fun abandonedBookInvitesReaderBackInsteadOfReread() {
    var mode: StartJourneyMode? = null
    var rereadClicks = 0
    setSection(
      activeJourney = null,
      hasPastJourneys = true,
      workStatus = ReadingStatus.ABANDONED,
      onStartReading = { mode = it },
      onStartReread = { rereadClicks++ },
    )

    composeTestRule.onNodeWithText("Nova releitura").assertDoesNotExist()
    composeTestRule.onNodeWithText("Volte a ler").assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_return_reading_button").performClick()

    assertEquals(StartJourneyMode.RETURN, mode)
    assertEquals(0, rereadClicks)
  }

  @Test
  fun pausedWithoutActiveJourneyResumesThroughStartAction() {
    var mode: StartJourneyMode? = null
    setSection(
      activeJourney = null,
      hasPastJourneys = false,
      workStatus = ReadingStatus.PAUSED,
      onStartReading = { mode = it },
    )

    composeTestRule.onNodeWithText("Retomar leitura").assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_resume_button").performClick()

    assertEquals(StartJourneyMode.RESUME, mode)
  }

  @Test
  fun finishedBookOffersRereadAndUnreadOffersStart() {
    var rereadClicks = 0
    setSection(
      activeJourney = null,
      hasPastJourneys = true,
      workStatus = ReadingStatus.FINISHED,
      onStartReread = { rereadClicks++ },
    )

    composeTestRule.onNodeWithText("Nova releitura").assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_start_reread_button").performClick()
    assertEquals(1, rereadClicks)
  }
}
