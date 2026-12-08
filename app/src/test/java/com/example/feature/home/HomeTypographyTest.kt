package com.example.feature.home

import android.content.Context
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import com.example.R
import com.example.core.designsystem.CormorantGaramondFontFamily
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.InterFontFamily
import com.example.core.designsystem.JetBrainsMonoFontFamily
import com.example.core.designsystem.LoraFontFamily
import com.example.core.designsystem.WindowWidthClass
import com.example.core.designsystem.displayFontFamilyFor
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import com.example.core.model.ArchiveSnapshot
import com.example.core.model.BookCopy
import com.example.core.model.CatalogBook
import com.example.core.model.Edition
import com.example.core.model.ReadingStatus
import com.example.core.model.TypographyPreset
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
class HomeTypographyTest {

  @get:Rule val composeTestRule = createComposeRule()

  private fun ptContext(): Context =
    LocaleManager.createLocalizedContext(
      ApplicationProvider.getApplicationContext(),
      AppLanguage.PORTUGUESE_BR,
    )

  private fun SemanticsNodeInteraction.resolvedTextLayout(): TextLayoutResult {
    val results = mutableListOf<TextLayoutResult>()
    val node = fetchSemanticsNode()
    val action = node.config[SemanticsActions.GetTextLayoutResult]
    action.action?.invoke(results)
    assertTrue("Expected TextLayoutResult on semantics node", results.isNotEmpty())
    return results.first()
  }

  private fun sampleReadingBooks(
    featuredOverride: TypographyPreset? = null,
    knownTotalPages: Boolean = true,
  ): List<CatalogBook> {
    val featured =
      CatalogBook(
        work =
          Work(
            id = 1L,
            title = "Dom Casmurro",
            author = "Machado de Assis",
            status = ReadingStatus.READING,
            typographyPresetOverride = featuredOverride,
          ),
        primaryEdition =
          Edition(
            id = 10L,
            workId = 1L,
            totalPages = if (knownTotalPages) 320 else null,
            publicationYear = 2021,
            publisherOrNote = "Edição comentada",
            isPrimary = true,
          ),
        primaryCopy = BookCopy(id = 20L, editionId = 10L, currentPage = 144),
        activeSessionId = 100L,
        activeProgressPercent = if (knownTotalPages) 45f else null,
        activeCurrentPage = 144,
        activeTotalPages = if (knownTotalPages) 320 else null,
      )
    val secondary =
      CatalogBook(
        work =
          Work(
            id = 2L,
            title = "A Hora da Estrela",
            author = "Clarice Lispector",
            status = ReadingStatus.READING,
          ),
        primaryEdition =
          Edition(
            id = 11L,
            workId = 2L,
            totalPages = 96,
            publicationYear = 2020,
            isPrimary = true,
          ),
        primaryCopy = BookCopy(id = 21L, editionId = 11L, currentPage = 40),
        activeSessionId = 101L,
        activeProgressPercent = 42f,
        activeCurrentPage = 40,
        activeTotalPages = 96,
      )
    return listOf(featured, secondary)
  }

  @Test
  fun homeFeaturedAndCurrentlyReadingPlateResolveCorrectTypographyAcrossAllThreePresets() {
    var activePreset by mutableStateOf(TypographyPreset.CLASSIC_EDITORIAL)
    val books = sampleReadingBooks()
    val uiState =
      HomeUiState(
        currentlyReading = books,
        snapshot = ArchiveSnapshot(readingCount = 2),
        isLoading = false,
      )

    composeTestRule.setContent {
      val localized = remember { ptContext() }
      CompositionLocalProvider(
        LocalContext provides localized,
        LocalConfiguration provides localized.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(typographyPreset = activePreset, userReduceMotion = true) {
          HomeScreen(
            uiState = uiState,
            widthClass = WindowWidthClass.COMPACT,
            onOpenBook = {},
          )
        }
      }
    }

    val context = ptContext()
    val mastheadTitle = context.getString(R.string.home_masthead_title)
    val openBookLabel = context.getString(R.string.home_open_book)
    val updateProgressLabel = context.getString(R.string.journey_update_progress)
    val alsoReadingHeader = context.getString(R.string.home_section_also_reading).uppercase()
    val unexpectedSubtitle =
      "2 ${context.resources.getQuantityString(R.plurals.home_overview_reading_label, 2)}"

    TypographyPreset.entries.forEach { preset ->
      activePreset = preset
      composeTestRule.waitForIdle()

      val expectedDisplay = displayFontFamilyFor(preset)

      // Masthead title, reading counter, and redundant action buttons must not exist
      composeTestRule.onNodeWithText(mastheadTitle).assertDoesNotExist()
      composeTestRule.onNodeWithText(unexpectedSubtitle).assertDoesNotExist()
      composeTestRule.onNodeWithText(openBookLabel).assertDoesNotExist()
      composeTestRule.onNodeWithText(updateProgressLabel).assertDoesNotExist()
      composeTestRule.onNodeWithTag("home_update_progress_button").assertDoesNotExist()

      // Featured book details: title & author follow displayFamily, metadata & progress use Mono + tnum
      composeTestRule.onNodeWithTag("home_lazy_column").performScrollToNode(hasTestTag("home_reading_book_1"))
      val featuredTitleNodes = composeTestRule.onAllNodesWithText("Dom Casmurro", useUnmergedTree = true)
      val featuredTitleLayouts =
        featuredTitleNodes.fetchSemanticsNodes().mapIndexed { idx, _ ->
          featuredTitleNodes[idx].resolvedTextLayout()
        }
      val heroTitleLayout = featuredTitleLayouts.first { it.layoutInput.style.fontSize == 26.sp }
      assertEquals(expectedDisplay, heroTitleLayout.layoutInput.style.fontFamily)
      assertFalse(heroTitleLayout.didOverflowHeight)

      val featuredAuthorLayout =
        composeTestRule.onNodeWithText("Machado de Assis", useUnmergedTree = true).resolvedTextLayout()
      assertEquals(expectedDisplay, featuredAuthorLayout.layoutInput.style.fontFamily)
      assertEquals(13.5.sp, featuredAuthorLayout.layoutInput.style.fontSize)
      if (preset == TypographyPreset.CLASSIC_EDITORIAL) {
        assertEquals(FontWeight.Normal, featuredAuthorLayout.layoutInput.style.fontWeight)
        assertEquals(FontStyle.Italic, featuredAuthorLayout.layoutInput.style.fontStyle)
      }
      assertFalse(featuredAuthorLayout.didOverflowHeight)

      val metadataLayout =
        composeTestRule.onNodeWithText("2021 · Edição comentada", useUnmergedTree = true).resolvedTextLayout()
      assertEquals(JetBrainsMonoFontFamily, metadataLayout.layoutInput.style.fontFamily)
      assertEquals("tnum", metadataLayout.layoutInput.style.fontFeatureSettings)

      val progressLayout =
        composeTestRule.onNodeWithTag("home_featured_progress_label", useUnmergedTree = true).resolvedTextLayout()
      assertEquals(JetBrainsMonoFontFamily, progressLayout.layoutInput.style.fontFamily)
      assertEquals("tnum", progressLayout.layoutInput.style.fontFeatureSettings)

      // Secondary reading section & CurrentlyReadingPlate
      composeTestRule.onNodeWithTag("home_lazy_column").performScrollToNode(hasTestTag("home_reading_book_2"))
      assertEquals(
        JetBrainsMonoFontFamily,
        composeTestRule.onNodeWithText(alsoReadingHeader).resolvedTextLayout().layoutInput.style.fontFamily,
      )

      val plateTitleNodes = composeTestRule.onAllNodesWithText("A Hora da Estrela", useUnmergedTree = true)
      val plateTitleLayouts =
        plateTitleNodes.fetchSemanticsNodes().mapIndexed { idx, _ ->
          plateTitleNodes[idx].resolvedTextLayout()
        }
      val plateTitleLayout = plateTitleLayouts.first { it.layoutInput.style.fontSize == 16.sp }
      assertEquals(expectedDisplay, plateTitleLayout.layoutInput.style.fontFamily)
      assertEquals(21.sp, plateTitleLayout.layoutInput.style.lineHeight)
      assertFalse(plateTitleLayout.didOverflowHeight)

      val plateAuthorLayout =
        composeTestRule.onNodeWithText("Clarice Lispector", useUnmergedTree = true).resolvedTextLayout()
      assertEquals(expectedDisplay, plateAuthorLayout.layoutInput.style.fontFamily)
      assertEquals(13.5.sp, plateAuthorLayout.layoutInput.style.fontSize)
      assertFalse(plateAuthorLayout.didOverflowHeight)

      val platePctLayout =
        composeTestRule.onNodeWithText("42%", useUnmergedTree = true).resolvedTextLayout()
      assertEquals(JetBrainsMonoFontFamily, platePctLayout.layoutInput.style.fontFamily)
      assertEquals("tnum", platePctLayout.layoutInput.style.fontFeatureSettings)
    }
  }

  @Test
  fun defineTotalPagesActionUsesInterUiLabelAcrossAllPresetsAndDoesNotClip() {
    var activePreset by mutableStateOf(TypographyPreset.CLASSIC_EDITORIAL)
    val unknownTotalBooks = listOf(sampleReadingBooks(knownTotalPages = false).first())

    composeTestRule.setContent {
      val localized = remember { ptContext() }
      CompositionLocalProvider(
        LocalContext provides localized,
        LocalConfiguration provides localized.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(typographyPreset = activePreset, userReduceMotion = true) {
          HomeScreen(
            uiState =
              HomeUiState(
                currentlyReading = unknownTotalBooks,
                snapshot = ArchiveSnapshot(readingCount = 1),
                isLoading = false,
              ),
            widthClass = WindowWidthClass.COMPACT,
            onOpenBook = {},
          )
        }
      }
    }

    val defineTotalText = ptContext().getString(R.string.journey_define_total_action)
    TypographyPreset.entries.forEach { preset ->
      activePreset = preset
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithTag("home_define_total_link").assertIsDisplayed()
      val linkLayout = composeTestRule.onNodeWithText(defineTotalText).resolvedTextLayout()
      assertEquals(InterFontFamily, linkLayout.layoutInput.style.fontFamily)
      assertEquals(FontWeight.Medium, linkLayout.layoutInput.style.fontWeight)
      assertFalse(linkLayout.didOverflowHeight)
    }
  }

  @Test
  fun homeEmptyStateUsesInterForBodyAndButtonsAndDisplayFamilyForTitleAcrossAllPresets() {
    var activePreset by mutableStateOf(TypographyPreset.CLASSIC_EDITORIAL)

    composeTestRule.setContent {
      val localized = remember { ptContext() }
      CompositionLocalProvider(
        LocalContext provides localized,
        LocalConfiguration provides localized.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(typographyPreset = activePreset, userReduceMotion = true) {
          HomeScreen(
            uiState = HomeUiState(currentlyReading = emptyList(), isLoading = false),
            widthClass = WindowWidthClass.COMPACT,
            onOpenBook = {},
          )
        }
      }
    }

    val context = ptContext()
    val chooseLibraryText = context.getString(R.string.home_empty_choose_library)
    val catalogBookText = context.getString(R.string.home_shortcut_add_volume)
    val candidateTitles =
      listOf(
        context.getString(R.string.home_empty_variant_1_title),
        context.getString(R.string.home_empty_variant_2_title),
        context.getString(R.string.home_empty_variant_3_title),
        context.getString(R.string.home_empty_variant_4_title),
      )
    val candidateBodies =
      listOf(
        context.getString(R.string.home_empty_variant_1_body),
        context.getString(R.string.home_empty_variant_2_body),
        context.getString(R.string.home_empty_variant_3_body),
        context.getString(R.string.home_empty_variant_4_body),
      )

    TypographyPreset.entries.forEach { preset ->
      activePreset = preset
      composeTestRule.waitForIdle()

      val expectedDisplay = displayFontFamilyFor(preset)
      val matchedTitle =
        candidateTitles.first { title ->
          composeTestRule.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty()
        }
      val matchedBody =
        candidateBodies.first { body ->
          composeTestRule.onAllNodesWithText(body).fetchSemanticsNodes().isNotEmpty()
        }

      assertEquals(expectedDisplay, composeTestRule.onNodeWithText(matchedTitle).resolvedTextLayout().layoutInput.style.fontFamily)
      assertEquals(InterFontFamily, composeTestRule.onNodeWithText(matchedBody).resolvedTextLayout().layoutInput.style.fontFamily)
      assertEquals(InterFontFamily, composeTestRule.onNodeWithText(chooseLibraryText).resolvedTextLayout().layoutInput.style.fontFamily)
      assertEquals(InterFontFamily, composeTestRule.onNodeWithText(catalogBookText).resolvedTextLayout().layoutInput.style.fontFamily)
    }
  }

  @Test
  fun homeQuickProgressSheetRespectsWorkTypographyPresetOverrideWithoutChangingGlobalPreset() {
    val booksWithOverride = sampleReadingBooks(featuredOverride = TypographyPreset.LITERARY_PRESS)
    val booksWithoutOverride = sampleReadingBooks(featuredOverride = null)

    var globalPreset by mutableStateOf(TypographyPreset.CLASSIC_EDITORIAL)
    var books by mutableStateOf(booksWithOverride)

    composeTestRule.setContent {
      val localized = remember { ptContext() }
      CompositionLocalProvider(
        LocalContext provides localized,
        LocalConfiguration provides localized.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(typographyPreset = globalPreset, userReduceMotion = true) {
          HomeScreen(
            uiState =
              HomeUiState(
                currentlyReading = books,
                snapshot = ArchiveSnapshot(readingCount = 2),
                isLoading = false,
              ),
            widthClass = WindowWidthClass.COMPACT,
            onOpenBook = {},
          )
        }
      }
    }

    val context = ptContext()
    val sheetTitle = context.getString(R.string.progress_sheet_title)
    val saveAction = context.getString(R.string.book_save_action)

    // Home under CLASSIC_EDITORIAL uses Libron for author, while sheet opened via progress bar with LITERARY_PRESS override uses CormorantGaramond
    composeTestRule.onNodeWithTag("home_lazy_column").performScrollToNode(hasTestTag("home_featured_progress_trigger"))
    composeTestRule.onNodeWithTag("home_featured_progress_trigger").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("quick_progress_sheet").assertIsDisplayed()
    assertEquals(
      CormorantGaramondFontFamily,
      composeTestRule.onNodeWithText(sheetTitle).resolvedTextLayout().layoutInput.style.fontFamily,
    )

    // Dismiss sheet by saving and verify with null override under MODERN_ARCHIVE -> Lora
    composeTestRule.onNodeWithTag("progress_save_button").performClick()
    composeTestRule.waitForIdle()

    globalPreset = TypographyPreset.MODERN_ARCHIVE
    books = booksWithoutOverride
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("home_lazy_column").performScrollToNode(hasTestTag("home_featured_progress_trigger"))
    composeTestRule.onNodeWithTag("home_featured_progress_trigger").performClick()
    composeTestRule.waitForIdle()

    assertEquals(
      LoraFontFamily,
      composeTestRule.onNodeWithText(sheetTitle).resolvedTextLayout().layoutInput.style.fontFamily,
    )
    composeTestRule.onNodeWithText(saveAction).assertIsDisplayed()
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w1280dp-h800dp-land-xhdpi")
  fun homeWorksAcrossAllFourThemesAndExpandedLandscapeWithoutClipping() {
    var activeTheme by mutableStateOf(AppThemeMode.PAPER)
    val books = sampleReadingBooks()
    var openedBookId: Long? = null

    composeTestRule.setContent {
      val localized = remember { ptContext() }
      CompositionLocalProvider(
        LocalContext provides localized,
        LocalConfiguration provides localized.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(
          themeMode = activeTheme,
          typographyPreset = TypographyPreset.LITERARY_PRESS,
          userReduceMotion = true,
        ) {
          HomeScreen(
            uiState =
              HomeUiState(
                currentlyReading = books,
                snapshot = ArchiveSnapshot(readingCount = 2),
                isLoading = false,
              ),
            widthClass = WindowWidthClass.EXPANDED,
            onOpenBook = { openedBookId = it },
          )
        }
      }
    }

    val context = ptContext()
    val mastheadTitle = context.getString(R.string.home_masthead_title)
    val openBookLabel = context.getString(R.string.home_open_book)
    val updateProgressLabel = context.getString(R.string.journey_update_progress)

    AppThemeMode.entries.forEach { themeMode ->
      activeTheme = themeMode
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithText(mastheadTitle).assertDoesNotExist()
      composeTestRule.onNodeWithText(openBookLabel).assertDoesNotExist()
      composeTestRule.onNodeWithText(updateProgressLabel).assertDoesNotExist()

      val authorLayout = composeTestRule.onNodeWithText("Machado de Assis").resolvedTextLayout()
      assertEquals(CormorantGaramondFontFamily, authorLayout.layoutInput.style.fontFamily)
      assertFalse(authorLayout.didOverflowHeight)

      val progressLayout =
        composeTestRule.onNodeWithTag("home_featured_progress_label", useUnmergedTree = true).resolvedTextLayout()
      assertEquals(JetBrainsMonoFontFamily, progressLayout.layoutInput.style.fontFamily)
      assertFalse(progressLayout.didOverflowHeight)
    }

    // Both independent tap areas work in expanded landscape
    composeTestRule.onNodeWithTag("home_featured_book_area").performClick()
    composeTestRule.waitForIdle()
    assertEquals(1L, openedBookId)

    composeTestRule.onNodeWithTag("home_featured_progress_bar", useUnmergedTree = true).performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("quick_progress_sheet").assertIsDisplayed()
  }

  @Test
  fun homeFeaturedBookAreaAndProgressBarWorkIndependentlyAndSaveUpdatedProgress() {
    val book = sampleReadingBooks(knownTotalPages = true).first()
    var openedBookId: Long? = null
    var savedBookId: Long? = null
    var savedPage: Int? = null

    composeTestRule.setContent {
      val localized = remember { ptContext() }
      CompositionLocalProvider(
        LocalContext provides localized,
        LocalConfiguration provides localized.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(typographyPreset = TypographyPreset.CLASSIC_EDITORIAL, userReduceMotion = true) {
          HomeScreen(
            uiState =
              HomeUiState(
                currentlyReading = listOf(book),
                snapshot = ArchiveSnapshot(readingCount = 1),
                isLoading = false,
              ),
            widthClass = WindowWidthClass.COMPACT,
            onOpenBook = { openedBookId = it },
            onUpdateProgressByPage = { target, page, _ ->
              savedBookId = target.id
              savedPage = page
            },
          )
        }
      }
    }

    val context = ptContext()
    composeTestRule.onNodeWithText(context.getString(R.string.home_masthead_title)).assertDoesNotExist()
    composeTestRule
      .onNodeWithText("1 ${context.resources.getQuantityString(R.plurals.home_overview_reading_label, 1)}")
      .assertDoesNotExist()
    composeTestRule.onNodeWithText(context.getString(R.string.home_open_book)).assertDoesNotExist()
    composeTestRule.onNodeWithText(context.getString(R.string.journey_update_progress)).assertDoesNotExist()
    composeTestRule.onNodeWithTag("home_update_progress_button").assertDoesNotExist()

    // 1) Tapping cover/book area opens Book Detail and does NOT open QuickProgressSheet
    composeTestRule.onNodeWithTag("home_featured_book_area").performClick()
    composeTestRule.waitForIdle()
    assertEquals(1L, openedBookId)
    composeTestRule.onNodeWithTag("quick_progress_sheet").assertDoesNotExist()

    // 2) Tapping progress bar opens QuickProgressSheet and does NOT trigger Book Detail again
    openedBookId = null
    composeTestRule.onNodeWithTag("home_featured_progress_bar", useUnmergedTree = true).performClick()
    composeTestRule.waitForIdle()
    assertEquals(null, openedBookId)
    composeTestRule.onNodeWithTag("quick_progress_sheet").assertIsDisplayed()

    // 3) Increment progress by +10 pages (144 -> 154) and save
    composeTestRule.onNodeWithTag("progress_step_plus_10").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("progress_save_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    assertEquals(1L, savedBookId)
    assertEquals(154, savedPage)
    composeTestRule.onNodeWithTag("quick_progress_sheet").assertDoesNotExist()
  }

  private class SpyIndicationNodeFactory : IndicationNodeFactory {
    var createCount = 0
    var drawCount = 0

    override fun create(interactionSource: InteractionSource): DelegatableNode {
      createCount += 1
      return object : Modifier.Node(), DrawModifierNode {
        override fun ContentDrawScope.draw() {
          drawCount += 1
          drawContent()
        }
      }
    }

    override fun equals(other: Any?): Boolean = this === other

    override fun hashCode(): Int = System.identityHashCode(this)
  }

  @Test
  fun homeFeaturedBookAndProgressAreasHaveNoPressVisualIndicationWhilePreservingClicks() {
    val spyIndication = SpyIndicationNodeFactory()
    val book = sampleReadingBooks(knownTotalPages = true).first()
    var openedBookId: Long? = null

    composeTestRule.setContent {
      val localized = remember { ptContext() }
      CompositionLocalProvider(
        LocalContext provides localized,
        LocalConfiguration provides localized.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(typographyPreset = TypographyPreset.CLASSIC_EDITORIAL, userReduceMotion = true) {
          CompositionLocalProvider(LocalIndication provides spyIndication) {
            HomeScreen(
              uiState =
                HomeUiState(
                  currentlyReading = listOf(book),
                  snapshot = ArchiveSnapshot(readingCount = 1),
                  isLoading = false,
                ),
              widthClass = WindowWidthClass.COMPACT,
              onOpenBook = { openedBookId = it },
            )
          }
        }
      }
    }

    composeTestRule
      .onNodeWithTag("home_featured_book_area")
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
    composeTestRule
      .onNodeWithTag("home_featured_progress_trigger")
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))

    // Press and hold featured book area -> zero indication created or drawn; releasing opens detail
    composeTestRule.onNodeWithTag("home_featured_book_area").performTouchInput {
      down(center)
      advanceEventTime(500L)
    }
    composeTestRule.waitForIdle()
    assertEquals(0, spyIndication.createCount)
    assertEquals(0, spyIndication.drawCount)

    composeTestRule.onNodeWithTag("home_featured_book_area").performTouchInput { up() }
    composeTestRule.waitForIdle()
    assertEquals(1L, openedBookId)

    // Press and hold progress bar trigger -> zero indication created or drawn; releasing opens sheet
    composeTestRule.onNodeWithTag("home_featured_progress_trigger").performTouchInput {
      down(center)
      advanceEventTime(500L)
    }
    composeTestRule.waitForIdle()
    assertEquals(0, spyIndication.createCount)
    assertEquals(0, spyIndication.drawCount)

    composeTestRule.onNodeWithTag("home_featured_progress_trigger").performTouchInput { up() }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("quick_progress_sheet").assertIsDisplayed()
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w1280dp-h800dp-land-xhdpi")
  fun homeLandscapeBookCoverDetailsAndProgressHaveNoPressVisualIndication() {
    val spyIndication = SpyIndicationNodeFactory()
    val book = sampleReadingBooks(knownTotalPages = true).first()
    var openedBookCount = 0

    composeTestRule.setContent {
      val localized = remember { ptContext() }
      CompositionLocalProvider(
        LocalContext provides localized,
        LocalConfiguration provides localized.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(typographyPreset = TypographyPreset.CLASSIC_EDITORIAL, userReduceMotion = true) {
          CompositionLocalProvider(LocalIndication provides spyIndication) {
            HomeScreen(
              uiState =
                HomeUiState(
                  currentlyReading = listOf(book),
                  snapshot = ArchiveSnapshot(readingCount = 1),
                  isLoading = false,
                ),
              widthClass = WindowWidthClass.EXPANDED,
              onOpenBook = { openedBookCount += 1 },
            )
          }
        }
      }
    }

    composeTestRule.onNodeWithTag("home_featured_book_area").performTouchInput {
      down(center)
      advanceEventTime(500L)
      up()
    }
    composeTestRule.onNodeWithTag("home_featured_details_area").performTouchInput {
      down(center)
      advanceEventTime(500L)
      up()
    }
    composeTestRule.waitForIdle()
    assertEquals(2, openedBookCount)
    assertEquals(0, spyIndication.createCount)
    assertEquals(0, spyIndication.drawCount)

    composeTestRule.onNodeWithTag("home_featured_progress_trigger").performTouchInput {
      down(center)
      advanceEventTime(500L)
      up()
    }
    composeTestRule.waitForIdle()
    assertEquals(0, spyIndication.createCount)
    assertEquals(0, spyIndication.drawCount)
    composeTestRule.onNodeWithTag("quick_progress_sheet").assertIsDisplayed()
  }
}
