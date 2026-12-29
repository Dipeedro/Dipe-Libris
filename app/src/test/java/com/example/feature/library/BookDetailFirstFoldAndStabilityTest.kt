package com.example.feature.library

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.WindowWidthClass
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import com.example.core.model.BookCopy
import com.example.core.model.BookDetailAggregate
import com.example.core.model.Edition
import com.example.core.model.EditionWithBookCopies
import com.example.core.model.ReadingJourneySummary
import com.example.core.model.ReadingSession
import com.example.core.model.ReadingStatus
import com.example.core.model.Work
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h915dp-port-xxhdpi")
class BookDetailFirstFoldAndStabilityTest {

  @get:Rule val composeTestRule = createComposeRule()

  private fun ptContext(): Context {
    val base = ApplicationProvider.getApplicationContext<Context>()
    return LocaleManager.createLocalizedContext(base, AppLanguage.PORTUGUESE_BR)
  }

  private fun loadedState(
    status: ReadingStatus,
    withActiveJourney: Boolean,
    hasPastJourneys: Boolean = false,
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
    val edition =
      Edition(
        id = 10L,
        workId = 1L,
        publicationYear = 2011,
        totalPages = 950,
        isPrimary = true,
      )
    val copy = BookCopy(id = 100L, editionId = 10L, label = "Físico")
    val activeJourney =
      if (withActiveJourney) {
        ReadingJourneySummary(
          session =
            ReadingSession(
              id = 50L,
              workId = 1L,
              copyId = 100L,
              rereadNumber = 3,
              currentPage = 120,
              totalPagesSnapshot = 950,
              progressPercent = 12.6f,
              status = status,
              startEpochMillis = 1_000L,
            ),
          copy = copy,
          edition = edition,
          logs = emptyList(),
        )
      } else {
        null
      }
    val pastJourneys =
      if (hasPastJourneys) {
        listOf(
          ReadingJourneySummary(
            session =
              ReadingSession(
                id = 49L,
                workId = 1L,
                copyId = 100L,
                currentPage = 950,
                totalPagesSnapshot = 950,
                progressPercent = 100f,
                status = ReadingStatus.FINISHED,
                startEpochMillis = 500L,
                endEpochMillis = 900L,
              ),
            copy = copy,
            edition = edition,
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
          editions = listOf(EditionWithBookCopies(edition, listOf(copy))),
          activeJourney = activeJourney,
          journeys = pastJourneys,
        ),
      diaryNotes = emptyList(),
      focusedEditionId = 10L,
    )
  }

  @Test
  fun firstFoldHidesStatusSelectorOnStandardPhoneAndKeepsItScrollable() {
    assertFirstFoldExcludesStatusSelector(viewportHeightDp = 915)
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h1000dp-port-xxhdpi")
  fun firstFoldHidesStatusSelectorOnTallPhoneAndKeepsItScrollable() {
    assertFirstFoldExcludesStatusSelector(viewportHeightDp = 1000)
  }

  private fun assertFirstFoldExcludesStatusSelector(viewportHeightDp: Int) {
    val ctx = ptContext()
    var updatedStatus: ReadingStatus? = null
    val viewportHeight = viewportHeightDp.dp

    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides ctx,
        LocalConfiguration provides ctx.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
          Box(modifier = Modifier.width(412.dp).height(viewportHeight)) {
            BookDetailScreen(
              uiState = loadedState(status = ReadingStatus.READING, withActiveJourney = true),
              widthClass = WindowWidthClass.COMPACT,
              topInsetPadding = 32.dp,
              bottomInsetPadding = 48.dp,
              onToggleFavorite = {},
              onUpdateStatus = { updatedStatus = it },
              onOpenDiary = {},
              onConfirmDelete = {},
              onNavigateBack = {},
            )
          }
        }
      }
    }
    composeTestRule.waitForIdle()

    // First fold elements must be visible.
    composeTestRule.onNodeWithTag("book_detail_stage").assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_active_journey_card").assertIsDisplayed()

    val firstFoldBounds =
      composeTestRule.onNodeWithTag("book_detail_first_fold").getUnclippedBoundsInRoot()
    assertTrue(
      "Expected first fold height >= $viewportHeight, got ${firstFoldBounds.bottom - firstFoldBounds.top}",
      firstFoldBounds.bottom - firstFoldBounds.top >= viewportHeight - 0.5.dp,
    )

    // None of the status selector controls should be composed/visible inside the initial viewport.
    ReadingStatus.entries.forEach { status ->
      val nodes =
        composeTestRule
          .onAllNodesWithTag("book_detail_status_${status.name.lowercase()}")
          .fetchSemanticsNodes()
      if (nodes.isNotEmpty()) {
        val top = nodes.first().boundsInRoot.top
        assertTrue(
          "Expected ${status.name} below first fold ($viewportHeight), got topPx=$top",
          top >= with(composeTestRule.density) { viewportHeight.toPx() } - 1f,
        )
      }
    }

    // Scrolling reveals status selector above the safe bottom area and keeps it interactive.
    composeTestRule
      .onNodeWithTag("book_detail_lazy_column")
      .performScrollToNode(hasTestTag("book_detail_status_finished"))
    composeTestRule.onNodeWithTag("book_detail_status_finished").assertIsDisplayed().performClick()
    assertEquals(ReadingStatus.FINISHED, updatedStatus)
  }

  @Test
  fun readingAreaHeightIsIdenticalAcrossStatesAndStartButtonIsCenteredFixedHeight() {
    val ctx = ptContext()
    var state by mutableStateOf(
      Triple(ReadingStatus.UNREAD, false, false)
    )
    var theme by mutableStateOf(AppThemeMode.PAPER)

    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides ctx,
        LocalConfiguration provides ctx.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = theme) {
          val (status, hasActive, hasPast) = state
          val loaded = loadedState(status, hasActive, hasPast)
          Box(modifier = Modifier.width(364.dp)) {
            CurrentReadingJourneySection(
              activeJourney = loaded.detail.activeJourney,
              hasPastJourneys = loaded.detail.journeys.isNotEmpty(),
              workStatus = loaded.detail.work.status,
              focusedEditionId = 10L,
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
    }

    val measuredHeights = mutableMapOf<String, Float>()

    fun captureHeight(label: String) {
      composeTestRule.waitForIdle()
      val bounds =
        composeTestRule.onNodeWithTag("book_detail_reading_area").getUnclippedBoundsInRoot()
      measuredHeights[label] = (bounds.bottom - bounds.top).value
    }

    // 1. UNREAD -> "Iniciar leitura"
    captureHeight("unread")
    val areaUnread =
      composeTestRule.onNodeWithTag("book_detail_reading_area").getUnclippedBoundsInRoot()
    val startBtn =
      composeTestRule
        .onNodeWithTag("book_detail_start_reading_button")
        .assertIsDisplayed()
        .getUnclippedBoundsInRoot()
    assertEquals(56f, (startBtn.bottom - startBtn.top).value, 0.5f)
    assertTrue((startBtn.right - startBtn.left).value >= 219.5f)
    val areaCenterX = (areaUnread.left.value + areaUnread.right.value) / 2f
    val btnCenterX = (startBtn.left.value + startBtn.right.value) / 2f
    assertTrue(
      "Expected Start Reading button horizontally centered ($btnCenterX vs $areaCenterX)",
      abs(areaCenterX - btnCenterX) <= 1f,
    )

    // 2. READING -> active card
    state = Triple(ReadingStatus.READING, true, false)
    captureHeight("reading")

    // 3. PAUSED -> active card with Resume
    state = Triple(ReadingStatus.PAUSED, true, false)
    captureHeight("paused")

    // 4. FINISHED -> "Iniciar releitura"
    state = Triple(ReadingStatus.FINISHED, false, true)
    captureHeight("finished")
    val rereadBtn =
      composeTestRule
        .onNodeWithTag("book_detail_start_reread_button")
        .assertIsDisplayed()
        .getUnclippedBoundsInRoot()
    assertEquals(56f, (rereadBtn.bottom - rereadBtn.top).value, 0.5f)

    // 5. Verify all themes keep exact same height for "Iniciar leitura"
    listOf(AppThemeMode.PAPER, AppThemeMode.SEPIA, AppThemeMode.INK).forEach { mode ->
      theme = mode
      state = Triple(ReadingStatus.UNREAD, false, false)
      captureHeight("unread_${mode.name}")
    }

    val baseline = measuredHeights.getValue("unread")
    measuredHeights.forEach { (label, h) ->
      assertTrue(
        "Expected zero vertical jump ($label=$h vs unread=$baseline); all=$measuredHeights",
        abs(h - baseline) <= 0.5f,
      )
    }
  }
}
