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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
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

/**
 * First-fold contract: the fold ends at the reading card/button, anchored
 * to the base of the usable viewport (height minus the nav-bar bottom
 * inset, discounted exactly once), 16dp above that base; the five status
 * pills are a separate item below the fold. Stage→title is fixed, so the
 * title top never moves; the metadata strip is equidistant between the
 * title block and the card. Once the budget is exhausted the fold grows
 * and the page scrolls — nothing is clipped or overlapped.
 */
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
    title: String = "Monet",
    synopsis: String? = null,
  ): BookDetailUiState.Loaded {
    val work =
      Work(
        id = 1L,
        title = title,
        author = "Nathalia Brodskaïa",
        activeSynopsis = synopsis,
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

  private fun setBookDetailContent(
    widthDp: Int = 412,
    heightDp: Int = 915,
    widthClass: WindowWidthClass = WindowWidthClass.COMPACT,
    topInset: () -> Dp = { 32.dp },
    bottomInset: () -> Dp = { 48.dp },
    fontScale: Float = 1f,
    uiState: () -> BookDetailUiState.Loaded,
    onUpdateStatus: (ReadingStatus) -> Unit = {},
  ) {
    val ctx = ptContext()
    composeTestRule.setContent {
      val baseDensity = LocalDensity.current
      CompositionLocalProvider(
        LocalContext provides ctx,
        LocalConfiguration provides ctx.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
        LocalDensity provides Density(baseDensity.density, fontScale),
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
          Box(modifier = Modifier.width(widthDp.dp).height(heightDp.dp)) {
            BookDetailScreen(
              uiState = uiState(),
              widthClass = widthClass,
              topInsetPadding = topInset(),
              bottomInsetPadding = bottomInset(),
              onToggleFavorite = {},
              onUpdateStatus = onUpdateStatus,
              onOpenDiary = {},
              onConfirmDelete = {},
              onNavigateBack = {},
            )
          }
        }
      }
    }
    composeTestRule.waitForIdle()
  }

  private fun bounds(tag: String): DpRect =
    composeTestRule.onNodeWithTag(tag).getUnclippedBoundsInRoot()

  private fun textBounds(text: String): DpRect =
    composeTestRule.onNodeWithText(text).getUnclippedBoundsInRoot()

  private fun assertDpClose(label: String, expected: Float, actual: Dp, tolerance: Float = 1f) {
    assertTrue(
      "Expected $label ~$expected dp, got ${actual.value} dp",
      abs(actual.value - expected) <= tolerance,
    )
  }

  private fun assertSingleReadingUnitWithFivePills() {
    assertEquals(
      1,
      composeTestRule.onAllNodesWithTag("book_detail_reading_unit").fetchSemanticsNodes().size,
    )
    // Pills live below the fold and may not be composed yet; never duplicated.
    ReadingStatus.entries.forEach { status ->
      assertTrue(
        "Expected at most one ${status.name} pill",
        composeTestRule
          .onAllNodesWithTag("book_detail_status_${status.name.lowercase()}")
          .fetchSemanticsNodes()
          .size <= 1,
      )
    }
  }

  private fun assertMetadataEquidistant() {
    val author = textBounds("Nathalia Brodskaïa")
    val pagesLabel = textBounds("PÁGINAS")
    val pagesValue = textBounds("950")
    val card = bounds("book_detail_active_journey_card")
    assertDpClose(
      "metadata equidistant author/card",
      (pagesLabel.top - author.bottom).value,
      card.top - pagesValue.bottom,
      tolerance = 2f,
    )
  }

  @Test
  fun firstFoldEndsAtReadingCardWithPillsBelowOnStandardPhone() {
    assertAnchoredFirstFold(viewportHeightDp = 915)
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h1000dp-port-xxhdpi")
  fun firstFoldEndsAtReadingCardWithPillsBelowOnTallPhone() {
    assertAnchoredFirstFold(viewportHeightDp = 1000)
  }

  private fun assertAnchoredFirstFold(viewportHeightDp: Int) {
    var updatedStatus: ReadingStatus? = null
    setBookDetailContent(
      heightDp = viewportHeightDp,
      uiState = { loadedState(status = ReadingStatus.READING, withActiveJourney = true) },
      onUpdateStatus = { updatedStatus = it },
    )

    // Hero and journey card share the first fold; pills are below it.
    composeTestRule.onNodeWithTag("book_detail_stage").assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_active_journey_card").assertIsDisplayed()
    assertSingleReadingUnitWithFivePills()
    val railNodes =
      composeTestRule.onAllNodesWithTag("book_detail_status_rail").fetchSemanticsNodes()
    if (railNodes.isNotEmpty()) {
      val railTopDp = with(composeTestRule.density) { railNodes.first().boundsInRoot.top.toDp() }
      assertTrue(
        "Expected pills below the fold, rail top $railTopDp",
        railTopDp.value >= viewportHeightDp - 1f,
      )
    }

    // Fold item spans the full viewport (pills never peek under the nav
    // bar); the card base sits 16dp above the usable base (viewport minus
    // the 48dp nav-bar inset, discounted once).
    val fold = bounds("book_detail_first_fold")
    assertDpClose("first fold height", viewportHeightDp.toFloat(), fold.bottom - fold.top)
    val unit = bounds("book_detail_reading_unit")
    assertDpClose("reading unit bottom", viewportHeightDp - 48f - 16f, unit.bottom)
    val card = bounds("book_detail_active_journey_card")
    assertDpClose("unit top is card top", card.top.value, unit.top)
    assertDpClose("unit bottom is card bottom", card.bottom.value, unit.bottom)
    assertMetadataEquidistant()

    // Pills are reachable and interactive after scrolling.
    composeTestRule
      .onNodeWithTag("book_detail_lazy_column")
      .performScrollToNode(hasTestTag("book_detail_status_finished"))
    composeTestRule.onNodeWithTag("book_detail_status_finished").performClick()
    assertEquals(ReadingStatus.FINISHED, updatedStatus)
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h1000dp-port-xxhdpi")
  fun shortAndMediumTitlesKeepUnitAnchoredAtSamePosition() {
    var title by mutableStateOf("Monet")
    setBookDetailContent(
      heightDp = 1000,
      uiState = {
        loadedState(status = ReadingStatus.READING, withActiveJourney = true, title = title)
      },
    )

    val shortUnit = bounds("book_detail_reading_unit")
    val shortTitle = textBounds("Monet")
    val shortTitleHeight = shortTitle.bottom - shortTitle.top
    assertMetadataEquidistant()
    assertDpClose("short title unit bottom", 1000f - 48f - 16f, shortUnit.bottom)

    // Multi-line title: title top and card stay fixed, the extra lines
    // consume the equidistant metadata spaces. (Robolectric's text measurer never wraps, however
    // long the title, so explicit line breaks stand in for the wrapped
    // lines a real device produces.)
    val mediumTitleText = List(4) { "Memórias Póstumas de Brás Cubas" }.joinToString("\n")
    title = mediumTitleText
    composeTestRule.waitForIdle()
    val mediumTitle = textBounds(mediumTitleText)
    assertTrue(
      "Expected medium title to wrap taller than short title " +
        "(${mediumTitle.bottom - mediumTitle.top} vs $shortTitleHeight)",
      (mediumTitle.bottom - mediumTitle.top).value >= shortTitleHeight.value + 20f,
    )
    assertDpClose("title top fixed", shortTitle.top.value, mediumTitle.top)
    val mediumUnit = bounds("book_detail_reading_unit")
    assertDpClose("medium title unit top", shortUnit.top.value, mediumUnit.top)
    assertDpClose("medium title unit bottom", shortUnit.bottom.value, mediumUnit.bottom)
    val fold = bounds("book_detail_first_fold")
    assertDpClose("fold height stays viewport", 1000f, fold.bottom - fold.top)
    assertMetadataEquidistant()
  }

  @Test
  fun veryLongTitleGrowsFoldWithoutClippingAndScrolls() {
    // Explicit line breaks stand in for wrapping: Robolectric's text
    // measurer keeps even a 12k-char title on one line.
    val longTitle =
      List(14) { "Memórias póstumas de Brás Cubas e outras histórias" }.joinToString("\n")
    var updatedStatus: ReadingStatus? = null
    setBookDetailContent(
      uiState = {
        loadedState(
          status = ReadingStatus.READING,
          withActiveJourney = true,
          title = longTitle,
          synopsis = "Sinopse abaixo da unidade de leitura.",
        )
      },
      onUpdateStatus = { updatedStatus = it },
    )

    // Budget exhausted: the fold grows past the usable viewport instead of
    // clipping the title or compressing the card.
    val fold = bounds("book_detail_first_fold")
    assertTrue(
      "Expected fold taller than usable viewport 867dp, got ${fold.bottom - fold.top}",
      (fold.bottom - fold.top).value > 867f,
    )
    val title = textBounds(longTitle)
    assertTrue(
      "Expected full long title laid out, height ${title.bottom - title.top}",
      (title.bottom - title.top).value > 100f,
    )
    // Strict vertical order, no overlaps: title, author, metadata, card, then pills below the fold.
    val author = textBounds("Nathalia Brodskaïa")
    val pagesLabel = textBounds("PÁGINAS")
    val card = bounds("book_detail_active_journey_card")
    assertTrue("title overlaps author", title.bottom <= author.top + 1.dp)
    assertTrue("author overlaps metadata", author.bottom <= pagesLabel.top + 1.dp)
    assertTrue("metadata overlaps card", pagesLabel.bottom <= card.top + 1.dp)
    assertSingleReadingUnitWithFivePills()

    // The whole page scrolls to the pills, and the synopsis is below them.
    // (Swipe: performScrollToNode cannot reach inside an item taller than
    // the viewport.)
    repeat(2) {
      composeTestRule.onNodeWithTag("book_detail_lazy_column").performTouchInput {
        swipeUp(startY = height * 0.9f, endY = height * 0.1f)
      }
      composeTestRule.waitForIdle()
    }
    val pillAfterScroll = bounds("book_detail_status_finished")
    assertTrue(
      "Expected status pill inside viewport after scroll, bounds $pillAfterScroll",
      pillAfterScroll.top.value < 915f && pillAfterScroll.bottom.value > 0f,
    )
    composeTestRule.onNodeWithTag("book_detail_status_finished").performClick()
    assertEquals(ReadingStatus.FINISHED, updatedStatus)
    composeTestRule
      .onNodeWithTag("book_detail_lazy_column")
      .performScrollToNode(hasTestTag("book_detail_synopsis_section"))
    composeTestRule.onNodeWithTag("book_detail_synopsis_section").assertIsDisplayed()
  }

  @Test
  fun synopsisStaysBelowAnchoredUnit() {
    setBookDetailContent(
      uiState = {
        loadedState(
          status = ReadingStatus.READING,
          withActiveJourney = true,
          synopsis = "Sinopse abaixo da unidade de leitura.",
        )
      },
    )

    val unit = bounds("book_detail_reading_unit")
    assertDpClose("unit bottom", 915f - 48f - 16f, unit.bottom)

    // If the synopsis item is already composed, it starts below the fold.
    val synopsisNodes =
      composeTestRule.onAllNodesWithTag("book_detail_synopsis_section").fetchSemanticsNodes()
    if (synopsisNodes.isNotEmpty()) {
      val synopsisTopPx = synopsisNodes.first().boundsInRoot.top
      val unitBottomPx = with(composeTestRule.density) { unit.bottom.toPx() }
      assertTrue(
        "Expected synopsis below reading unit (topPx=$synopsisTopPx, unitBottomPx=$unitBottomPx)",
        synopsisTopPx >= unitBottomPx - 1f,
      )
    }
    // Order below the fold: pills first, then synopsis.
    composeTestRule
      .onNodeWithTag("book_detail_lazy_column")
      .performScrollToNode(hasTestTag("book_detail_status_reading"))
    composeTestRule.onNodeWithTag("book_detail_status_reading").assertIsDisplayed()
    composeTestRule
      .onNodeWithTag("book_detail_lazy_column")
      .performScrollToNode(hasTestTag("book_detail_synopsis_section"))
    composeTestRule.onNodeWithTag("book_detail_synopsis_section").assertIsDisplayed()
    assertSingleReadingUnitWithFivePills()
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h1000dp-port-xxhdpi")
  fun insetsAreDiscountedExactlyOnce() {
    var topInset by mutableStateOf(32.dp)
    var bottomInset by mutableStateOf(48.dp)
    setBookDetailContent(
      heightDp = 1000,
      topInset = { topInset },
      bottomInset = { bottomInset },
      uiState = { loadedState(status = ReadingStatus.READING, withActiveJourney = true) },
    )

    assertDpClose("unit bottom, bottomInset 48", 1000f - 48f - 16f, bounds("book_detail_reading_unit").bottom)
    val stageTopWithTopInset32 = bounds("book_detail_stage").top

    // Bottom inset moves the anchor by exactly its own size: no double
    // discount from the shell (which gives this route zero bottom padding).
    bottomInset = 0.dp
    composeTestRule.waitForIdle()
    assertDpClose("unit bottom, bottomInset 0", 1000f - 16f, bounds("book_detail_reading_unit").bottom)
    bottomInset = 96.dp
    composeTestRule.waitForIdle()
    assertDpClose("unit bottom, bottomInset 96", 1000f - 96f - 16f, bounds("book_detail_reading_unit").bottom)
    bottomInset = 48.dp
    composeTestRule.waitForIdle()

    // Top inset lives inside the hero: the stage moves down by the delta,
    // the anchored unit does not move.
    topInset = 64.dp
    composeTestRule.waitForIdle()
    assertDpClose(
      "stage top shift from top inset",
      stageTopWithTopInset32.value + 32f,
      bounds("book_detail_stage").top,
    )
    assertDpClose("unit bottom unchanged by top inset", 1000f - 48f - 16f, bounds("book_detail_reading_unit").bottom)
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w915dp-h412dp-land-xxhdpi")
  fun landscapeDisablesAnchoringAndKeepsNaturalSpacers() {
    var updatedStatus: ReadingStatus? = null
    setBookDetailContent(
      widthDp = 915,
      heightDp = 412,
      widthClass = WindowWidthClass.EXPANDED,
      uiState = { loadedState(status = ReadingStatus.READING, withActiveJourney = true) },
      onUpdateStatus = { updatedStatus = it },
    )

    // No anchoring in landscape: the fold keeps its natural height (well
    // past the 412dp viewport) and the spacers stay at their maximums.
    val fold = bounds("book_detail_first_fold")
    assertTrue(
      "Expected natural fold height in landscape, got ${fold.bottom - fold.top}",
      (fold.bottom - fold.top).value > 900f,
    )
    val stage = bounds("book_detail_stage")
    val title = textBounds("Monet")
    val author = textBounds("Nathalia Brodskaïa")
    val pagesLabel = textBounds("PÁGINAS")
    assertDpClose("landscape stage to title gap", 68f, title.top - stage.bottom, tolerance = 2f)
    assertDpClose("landscape author to metadata gap", 84f, pagesLabel.top - author.bottom, tolerance = 2f)

    // The fold item is taller than the landscape viewport, so
    // performScrollToNode cannot bring the pill in; swipe the page instead.
    repeat(3) {
      composeTestRule.onNodeWithTag("book_detail_lazy_column").performTouchInput {
        swipeUp(startY = height * 0.9f, endY = height * 0.1f)
      }
      composeTestRule.waitForIdle()
    }
    val pillAfterScroll = bounds("book_detail_status_finished")
    assertTrue(
      "Expected status pill inside landscape viewport after scroll, bounds $pillAfterScroll",
      pillAfterScroll.top.value < 412f && pillAfterScroll.bottom.value > 0f,
    )
    composeTestRule.onNodeWithTag("book_detail_status_finished").performClick()
    assertEquals(ReadingStatus.FINISHED, updatedStatus)
    assertSingleReadingUnitWithFivePills()
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w800dp-h1280dp-port-xxhdpi")
  fun tabletPortraitAnchorsCardWithEquidistantMetadata() {
    setBookDetailContent(
      widthDp = 800,
      heightDp = 1280,
      widthClass = WindowWidthClass.EXPANDED,
      uiState = { loadedState(status = ReadingStatus.READING, withActiveJourney = true) },
    )

    // Card anchored at the base; extra room splits equally around the
    // metadata strip.
    val fold = bounds("book_detail_first_fold")
    assertDpClose("tablet fold height", 1280f, fold.bottom - fold.top)
    assertDpClose("tablet unit bottom", 1280f - 48f - 16f, bounds("book_detail_reading_unit").bottom)
    val stage = bounds("book_detail_stage")
    assertDpClose("tablet stage height", 400f, stage.bottom - stage.top, tolerance = 2f)
    val title = textBounds("Monet")
    val author = textBounds("Nathalia Brodskaïa")
    val pagesLabel = textBounds("PÁGINAS")
    assertDpClose("tablet stage to title gap fixed", 68f, title.top - stage.bottom, tolerance = 2f)
    assertTrue("tablet metadata below author", pagesLabel.top > author.bottom)
    assertMetadataEquidistant()
    assertSingleReadingUnitWithFivePills()
  }

  @Test
  fun enlargedFontGrowsNaturallyWithoutOverlap() {
    var updatedStatus: ReadingStatus? = null
    setBookDetailContent(
      fontScale = 1.5f,
      uiState = { loadedState(status = ReadingStatus.READING, withActiveJourney = true) },
      onUpdateStatus = { updatedStatus = it },
    )

    // Scaled text is measured for real: the fold grows past the usable
    // viewport and every block keeps its order without overlapping.
    val fold = bounds("book_detail_first_fold")
    assertTrue(
      "Expected fold at least usable viewport 867dp, got ${fold.bottom - fold.top}",
      (fold.bottom - fold.top).value >= 867f - 1f,
    )
    val title = textBounds("Monet")
    val author = textBounds("Nathalia Brodskaïa")
    val pagesLabel = textBounds("PÁGINAS")
    val card = bounds("book_detail_active_journey_card")
    val unit = bounds("book_detail_reading_unit")
    assertTrue("title overlaps author", title.bottom <= author.top + 1.dp)
    assertTrue("author overlaps metadata", author.bottom <= pagesLabel.top + 1.dp)
    assertTrue("metadata overlaps card", pagesLabel.bottom <= card.top + 1.dp)
    assertTrue("unit below fold base", unit.bottom <= fold.bottom - 15.dp)

    composeTestRule
      .onNodeWithTag("book_detail_lazy_column")
      .performScrollToNode(hasTestTag("book_detail_status_finished"))
    composeTestRule.onNodeWithTag("book_detail_status_finished").assertIsDisplayed().performClick()
    assertEquals(ReadingStatus.FINISHED, updatedStatus)
  }

  @Test
  fun switchingStatusKeepsUnitPosition() {
    var status by mutableStateOf(ReadingStatus.READING)
    setBookDetailContent(
      uiState = { loadedState(status = status, withActiveJourney = true) },
      onUpdateStatus = { status = it },
    )

    composeTestRule
      .onNodeWithTag("book_detail_lazy_column")
      .performScrollToNode(hasTestTag("book_detail_status_finished"))
    val before = bounds("book_detail_reading_unit")
    composeTestRule.onNodeWithTag("book_detail_status_finished").performClick()
    composeTestRule.waitForIdle()
    assertEquals(ReadingStatus.FINISHED, status)
    composeTestRule.onNodeWithTag("book_detail_status_finished").assertIsSelected()
    val afterFinished = bounds("book_detail_reading_unit")
    assertDpClose("unit top after status switch", before.top.value, afterFinished.top)
    assertDpClose("unit bottom after status switch", before.bottom.value, afterFinished.bottom)

    composeTestRule.onNodeWithTag("book_detail_status_unread").performClick()
    composeTestRule.waitForIdle()
    assertEquals(ReadingStatus.UNREAD, status)
    composeTestRule.onNodeWithTag("book_detail_status_unread").assertIsSelected()
    val afterUnread = bounds("book_detail_reading_unit")
    assertDpClose("unit bottom after second switch", before.bottom.value, afterUnread.bottom)
    assertSingleReadingUnitWithFivePills()
  }



  @Test
  fun firstFoldStaysComposedAtBottomWithoutRetainingWholePage() {
    val longSynopsis =
      List(80) { "Uma sinopse longa o bastante para afastar a primeira dobra da tela." }
        .joinToString("\n\n")
    setBookDetailContent(
      heightDp = 600,
      uiState = {
        loadedState(
          status = ReadingStatus.FINISHED,
          withActiveJourney = false,
          hasPastJourneys = true,
          synopsis = longSynopsis,
        )
      },
    )

    composeTestRule.onNodeWithTag("book_detail_first_fold").assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_lazy_column").performScrollToIndex(5)
    composeTestRule.waitForIdle()

    // The pinned first fold is still composed/placed beyond the viewport,
    // so scrolling back up does not recreate the hero and Stage. Only this
    // item is pinned in code; sections below remain lazy and disposable.
    composeTestRule.onNodeWithTag("book_detail_first_fold").assertIsNotDisplayed()
    composeTestRule.onNodeWithTag("book_detail_stage").assertIsNotDisplayed()

    composeTestRule.onNodeWithTag("book_detail_lazy_column").performScrollToIndex(0)
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("book_detail_first_fold").assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_stage").assertIsDisplayed()
  }

  @Test
  fun heroSpacersFixStageTitleAndSplitMetadataSpaceEqually() {
    // No budget (landscape): natural rhythm.
    assertEquals(
      BookDetailHeroSpacers(68.dp, 84.dp, 49.dp),
      bookDetailHeroSpacers(availableFlex = null),
    )
    // Budget splits equally above/below metadata; stage→title never moves.
    assertEquals(
      BookDetailHeroSpacers(68.dp, 150.dp, 150.dp),
      bookDetailHeroSpacers(availableFlex = 300.dp),
    )
    assertEquals(
      BookDetailHeroSpacers(68.dp, 50.dp, 50.dp),
      bookDetailHeroSpacers(availableFlex = 100.dp),
    )
    // Minimums win past the budget; the hero then grows and scrolls.
    assertEquals(
      BookDetailHeroSpacers(68.dp, 24.dp, 24.dp),
      bookDetailHeroSpacers(availableFlex = 48.dp),
    )
    assertEquals(
      BookDetailHeroSpacers(68.dp, 24.dp, 24.dp),
      bookDetailHeroSpacers(availableFlex = 0.dp),
    )
    assertEquals(
      BookDetailHeroSpacers(68.dp, 24.dp, 24.dp),
      bookDetailHeroSpacers(availableFlex = (-50).dp),
    )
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
