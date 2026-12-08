package com.example.feature.library

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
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
import com.example.core.designsystem.resolveColorScheme
import com.example.core.designsystem.resolveSemanticColors
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import com.example.core.model.BookCopy
import com.example.core.model.CatalogBook
import com.example.core.model.Edition
import com.example.core.model.Genre
import com.example.core.model.LibrarySortOrder
import com.example.core.model.LibraryViewMode
import com.example.core.model.ReadingStatus
import com.example.core.model.TypographyPreset
import com.example.core.model.Work
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h915dp-port-xxhdpi")
class LibraryTypographyTest {

  @get:Rule val composeTestRule = createComposeRule()

  private fun ptContext(): Context =
    LocaleManager.createLocalizedContext(
      ApplicationProvider.getApplicationContext(),
      AppLanguage.PORTUGUESE_BR,
    )

  @Composable
  private fun PtLocalizedScope(content: @Composable () -> Unit) {
    val localized = remember { ptContext() }
    CompositionLocalProvider(
      LocalContext provides localized,
      LocalConfiguration provides localized.resources.configuration,
      LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
    ) {
      content()
    }
  }

  private fun SemanticsNodeInteraction.resolvedTextLayout(): TextLayoutResult {
    val results = mutableListOf<TextLayoutResult>()
    val node = fetchSemanticsNode()
    val action = node.config[SemanticsActions.GetTextLayoutResult]
    action.action?.invoke(results)
    assertTrue("Expected TextLayoutResult on semantics node", results.isNotEmpty())
    return results.first()
  }

  private val sampleFantasy =
    Genre(
      id = 10L,
      slug = "fantasy",
      nameEn = "Fantasy",
      namePt = "Fantasia",
    )

  private fun sampleBook(
    id: Long = 1L,
    title: String = "Grande Sertão: Veredas",
    author: String = "João Guimarães Rosa",
    presetOverride: TypographyPreset? = null,
  ): CatalogBook =
    CatalogBook(
      work =
        Work(
          id = id,
          title = title,
          author = author,
          status = ReadingStatus.READING,
          isFavorite = true,
          primaryGenreId = sampleFantasy.id,
          typographyPresetOverride = presetOverride,
          createdAtEpochMillis = 1000L,
          updatedAtEpochMillis = 2000L,
        ),
      primaryEdition =
        Edition(
          id = 10L + id,
          workId = id,
          totalPages = 624,
          publicationYear = 2019,
          language = "en",
          isPrimary = true,
        ),
      primaryCopy = BookCopy(id = 20L + id, editionId = 10L + id, currentPage = 312),
      primaryGenre = sampleFantasy,
      editionCount = 2,
      copyCount = 2,
      activeSessionId = 100L + id,
      activeProgressPercent = 50f,
      activeCurrentPage = 312,
      activeTotalPages = 624,
      pendingSuggestionsCount = 3,
    )

  @Test
  fun libraryHeaderSearchChipsGridAndEmptyStatesResolveSemanticTokensAcrossAllThreePresets() {
    var activePreset by mutableStateOf(TypographyPreset.CLASSIC_EDITORIAL)
    var searchQuery by mutableStateOf("")
    var statusFilter by mutableStateOf<ReadingStatus?>(null)
    var genreFilter by mutableStateOf<Long?>(sampleFantasy.id)
    var totalCatalogCount by mutableStateOf(1)
    var books by mutableStateOf(listOf(sampleBook()))

    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme(typographyPreset = activePreset, userReduceMotion = true) {
          LibraryScreen(
            uiState =
              LibraryUiState(
                books = books,
                totalCatalogCount = totalCatalogCount,
                readingCount = if (totalCatalogCount > 0) 1 else 0,
                searchQuery = searchQuery,
                statusFilter = statusFilter,
                genreFilter = genreFilter,
                availableGenres = listOf(sampleFantasy),
                viewMode = LibraryViewMode.GRID,
              ),
            widthClass = WindowWidthClass.COMPACT,
            onSearchChange = { searchQuery = it },
            onStatusFilterChange = {
              statusFilter = it
              books = if (it == ReadingStatus.FINISHED) emptyList() else listOf(sampleBook())
            },
            onGenreFilterChange = { genreFilter = it },
            onSortOrderChange = {},
            onViewModeChange = {},
            onOpenAddBook = {},
            onOpenBook = {},
          )
        }
      }
    }

    val context = ptContext()
    val libraryTitle = context.getString(R.string.nav_library)
    val addBookLabel = context.getString(R.string.library_add_book)
    val filterAllLabel = context.getString(R.string.library_filter_all)
    val readingChipLabel = context.getString(R.string.status_reading)
    val searchPlaceholder = context.getString(R.string.library_search_placeholder)
    val subtitleExpected =
      context.getString(
        R.string.library_subtitle_with_reading,
        context.resources.getQuantityString(R.plurals.volumes_count, 1, 1),
        1,
      )

    TypographyPreset.entries.forEach { preset ->
      activePreset = preset
      composeTestRule.waitForIdle()

      val expectedDisplay = displayFontFamilyFor(preset)

      // Header masthead & functional controls
      assertEquals(
        expectedDisplay,
        composeTestRule.onNodeWithText(libraryTitle).resolvedTextLayout().layoutInput.style.fontFamily,
      )
      assertEquals(
        InterFontFamily,
        composeTestRule.onNodeWithText(subtitleExpected).resolvedTextLayout().layoutInput.style.fontFamily,
      )
      val addButtonStyle =
        composeTestRule.onNodeWithText(addBookLabel, useUnmergedTree = true).resolvedTextLayout().layoutInput.style
      assertEquals(InterFontFamily, addButtonStyle.fontFamily)
      assertEquals(FontWeight.Medium, addButtonStyle.fontWeight)

      assertEquals(
        InterFontFamily,
        composeTestRule.onNodeWithText(searchPlaceholder, useUnmergedTree = true).resolvedTextLayout().layoutInput.style.fontFamily,
      )

      // Chips stay on Inter uiLabel
      assertEquals(
        InterFontFamily,
        composeTestRule.onNodeWithText("Fantasia", useUnmergedTree = true).resolvedTextLayout().layoutInput.style.fontFamily,
      )
      assertEquals(
        InterFontFamily,
        composeTestRule.onNodeWithText(filterAllLabel, useUnmergedTree = true).resolvedTextLayout().layoutInput.style.fontFamily,
      )
      assertEquals(
        InterFontFamily,
        composeTestRule.onNodeWithText(readingChipLabel, useUnmergedTree = true).resolvedTextLayout().layoutInput.style.fontFamily,
      )

      // Grid card: title & author follow displayFamily, metadata uses Mono + tnum
      val gridTitles = composeTestRule.onAllNodesWithText("Grande Sertão: Veredas", useUnmergedTree = true)
      val gridTitleLayouts =
        gridTitles.fetchSemanticsNodes().mapIndexed { idx, _ -> gridTitles[idx].resolvedTextLayout() }
      assertTrue(gridTitleLayouts.isNotEmpty())
      gridTitleLayouts.forEach { layout ->
        assertEquals(expectedDisplay, layout.layoutInput.style.fontFamily)
        assertFalse(layout.didOverflowHeight)
      }

      val gridAuthorLayout =
        composeTestRule.onNodeWithText("João Guimarães Rosa", useUnmergedTree = true).resolvedTextLayout()
      assertEquals(expectedDisplay, gridAuthorLayout.layoutInput.style.fontFamily)
      assertEquals(13.5.sp, gridAuthorLayout.layoutInput.style.fontSize)
      assertFalse(gridAuthorLayout.didOverflowHeight)

      val statusMetaLayout =
        composeTestRule.onNodeWithText("$readingChipLabel · 50%", useUnmergedTree = true).resolvedTextLayout()
      assertEquals(JetBrainsMonoFontFamily, statusMetaLayout.layoutInput.style.fontFamily)
      assertEquals("tnum", statusMetaLayout.layoutInput.style.fontFeatureSettings)

      val editionsText = context.resources.getQuantityString(R.plurals.editions_short_count, 2, 2)
      val editionsMetaLayout =
        composeTestRule.onNodeWithText(editionsText, useUnmergedTree = true).resolvedTextLayout()
      assertEquals(JetBrainsMonoFontFamily, editionsMetaLayout.layoutInput.style.fontFamily)
      assertEquals("tnum", editionsMetaLayout.layoutInput.style.fontFeatureSettings)

      val pendingBadgeLayout =
        composeTestRule.onNodeWithText("+3", useUnmergedTree = true).resolvedTextLayout()
      assertEquals(JetBrainsMonoFontFamily, pendingBadgeLayout.layoutInput.style.fontFamily)
      assertEquals("tnum", pendingBadgeLayout.layoutInput.style.fontFeatureSettings)

      val langBadgeLayout =
        composeTestRule.onNodeWithText("EN", useUnmergedTree = true).resolvedTextLayout()
      assertEquals(JetBrainsMonoFontFamily, langBadgeLayout.layoutInput.style.fontFamily)
    }

    // Verify search input text uses Inter under LITERARY_PRESS
    activePreset = TypographyPreset.LITERARY_PRESS
    composeTestRule.onNodeWithTag("library_search_input").performTextInput("Guimarães")
    composeTestRule.waitForIdle()
    assertEquals(
      InterFontFamily,
      composeTestRule.onNodeWithText("Guimarães", useUnmergedTree = true).resolvedTextLayout().layoutInput.style.fontFamily,
    )

    // Verify filtered empty state under LITERARY_PRESS
    searchQuery = ""
    composeTestRule.onNodeWithTag("library_filter_finished").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("library_filtered_empty_stage").assertIsDisplayed()
    val filteredTitle = context.getString(R.string.library_empty_filtered_new_title)
    val showAllLabel = context.getString(R.string.library_empty_filtered_show_all)
    assertEquals(
      CormorantGaramondFontFamily,
      composeTestRule.onNodeWithText(filteredTitle).resolvedTextLayout().layoutInput.style.fontFamily,
    )
    assertEquals(
      InterFontFamily,
      composeTestRule.onNodeWithText(showAllLabel, useUnmergedTree = true).resolvedTextLayout().layoutInput.style.fontFamily,
    )

    // Verify empty catalog state under LITERARY_PRESS
    statusFilter = null
    totalCatalogCount = 0
    books = emptyList()
    composeTestRule.waitForIdle()
    val emptyTitle = context.getString(R.string.library_empty_title)
    val emptyBody = context.getString(R.string.library_empty_body)
    assertEquals(
      CormorantGaramondFontFamily,
      composeTestRule.onNodeWithText(emptyTitle).resolvedTextLayout().layoutInput.style.fontFamily,
    )
    val emptyBodyNodes = composeTestRule.onAllNodesWithText(emptyBody)
    val emptyBodyCount = emptyBodyNodes.fetchSemanticsNodes().size
    assertTrue(emptyBodyCount >= 1)
    for (idx in 0 until emptyBodyCount) {
      assertEquals(
        InterFontFamily,
        emptyBodyNodes[idx].resolvedTextLayout().layoutInput.style.fontFamily,
      )
    }
    assertEquals(
      InterFontFamily,
      composeTestRule
        .onNode(
          hasText(addBookLabel) and hasAnyAncestor(hasTestTag("library_empty_add_button")),
          useUnmergedTree = true,
        )
        .resolvedTextLayout()
        .layoutInput
        .style
        .fontFamily,
    )
  }

  @Test
  fun listShelfGalleryAndModePillResolveTypographyAcrossAllThreePresets() {
    var activePreset by mutableStateOf(TypographyPreset.CLASSIC_EDITORIAL)
    var viewMode by mutableStateOf(LibraryViewMode.LIST)
    val book = sampleBook(title = "Memórias Póstumas de Brás Cubas", author = "Machado de Assis")

    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme(typographyPreset = activePreset, userReduceMotion = true) {
          LibraryScreen(
            uiState =
              LibraryUiState(
                books = listOf(book),
                totalCatalogCount = 1,
                readingCount = 1,
                viewMode = viewMode,
              ),
            widthClass = WindowWidthClass.COMPACT,
            onSearchChange = {},
            onStatusFilterChange = {},
            onSortOrderChange = {},
            onViewModeChange = { viewMode = it },
            onOpenAddBook = {},
            onOpenBook = {},
          )
        }
      }
    }

    val context = ptContext()
    val listPillLabel = context.getString(R.string.library_view_list)
    val actionStatusLabel = context.getString(R.string.library_row_action_status)
    val actionDetailsLabel = context.getString(R.string.library_row_action_details)
    val actionRemoveLabel = context.getString(R.string.library_row_action_remove)

    TypographyPreset.entries.forEach { preset ->
      activePreset = preset
      val expectedDisplay = displayFontFamilyFor(preset)

      // 1) LIST mode
      viewMode = LibraryViewMode.LIST
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("library_list_book_1").assertIsDisplayed()

      val listTitleLayout =
        composeTestRule.onNodeWithText(book.title, useUnmergedTree = true).resolvedTextLayout()
      assertEquals(expectedDisplay, listTitleLayout.layoutInput.style.fontFamily)
      assertEquals(17.sp, listTitleLayout.layoutInput.style.fontSize)
      assertFalse(listTitleLayout.didOverflowHeight)

      val listAuthorLayout =
        composeTestRule.onNodeWithText(book.author, useUnmergedTree = true).resolvedTextLayout()
      assertEquals(expectedDisplay, listAuthorLayout.layoutInput.style.fontFamily)
      assertEquals(13.5.sp, listAuthorLayout.layoutInput.style.fontSize)
      assertFalse(listAuthorLayout.didOverflowHeight)

      val pagesLayout =
        composeTestRule.onNodeWithText("624 p.", useUnmergedTree = true).resolvedTextLayout()
      assertEquals(JetBrainsMonoFontFamily, pagesLayout.layoutInput.style.fontFamily)
      assertEquals("tnum", pagesLayout.layoutInput.style.fontFeatureSettings)

      // Verify 3-dot DropdownMenu actions stay on Inter uiLabel
      composeTestRule.onNodeWithTag("library_list_more_1").performClick()
      composeTestRule.waitForIdle()
      assertEquals(
        InterFontFamily,
        composeTestRule.onNodeWithText(actionStatusLabel).resolvedTextLayout().layoutInput.style.fontFamily,
      )
      assertEquals(
        InterFontFamily,
        composeTestRule.onNodeWithText(actionDetailsLabel).resolvedTextLayout().layoutInput.style.fontFamily,
      )
      assertEquals(
        InterFontFamily,
        composeTestRule.onNodeWithText(actionRemoveLabel).resolvedTextLayout().layoutInput.style.fontFamily,
      )
      // Dismiss menu by clicking details (no-op in test)
      composeTestRule.onNodeWithTag("library_list_action_details_1").performClick()
      composeTestRule.waitForIdle()

      // 2) SHELF mode (spines)
      viewMode = LibraryViewMode.SHELF
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("library_shelf_book_1").assertIsDisplayed()
      val spineTitleLayout =
        composeTestRule.onNodeWithText(book.title, useUnmergedTree = true).resolvedTextLayout()
      assertEquals(expectedDisplay, spineTitleLayout.layoutInput.style.fontFamily)
      assertFalse(spineTitleLayout.didOverflowHeight)

      // 3) GALLERY mode
      viewMode = LibraryViewMode.GALLERY
      composeTestRule.waitForIdle()
      composeTestRule
        .onNodeWithTag("library_lazy_column")
        .performScrollToNode(hasTestTag("library_gallery_book_1"))
      composeTestRule.onNodeWithTag("library_gallery_book_1").assertIsDisplayed()

      val galleryTitles = composeTestRule.onAllNodesWithText(book.title, useUnmergedTree = true)
      val galleryHeroLayout =
        galleryTitles.fetchSemanticsNodes()
          .mapIndexed { idx, _ -> galleryTitles[idx].resolvedTextLayout() }
          .first { it.layoutInput.style.fontSize == 24.sp }
      assertEquals(expectedDisplay, galleryHeroLayout.layoutInput.style.fontFamily)
      assertFalse(galleryHeroLayout.didOverflowHeight)

      val galleryAuthorLayout =
        composeTestRule.onNodeWithText(book.author, useUnmergedTree = true).resolvedTextLayout()
      assertEquals(expectedDisplay, galleryAuthorLayout.layoutInput.style.fontFamily)
      assertEquals(13.5.sp, galleryAuthorLayout.layoutInput.style.fontSize)
      assertFalse(galleryAuthorLayout.didOverflowHeight)

      val galleryPctLayout =
        composeTestRule.onNodeWithText("50%", useUnmergedTree = true).resolvedTextLayout()
      assertEquals(JetBrainsMonoFontFamily, galleryPctLayout.layoutInput.style.fontFamily)
      assertEquals("tnum", galleryPctLayout.layoutInput.style.fontFeatureSettings)

      val stripLabelLayout =
        composeTestRule
          .onNodeWithText(context.getString(R.string.book_detail_pages_label).uppercase(), useUnmergedTree = true)
          .resolvedTextLayout()
      assertEquals(JetBrainsMonoFontFamily, stripLabelLayout.layoutInput.style.fontFamily)

      val stripValueLayout =
        composeTestRule.onNodeWithText("624", useUnmergedTree = true).resolvedTextLayout()
      assertEquals(InterFontFamily, stripValueLayout.layoutInput.style.fontFamily)
      assertEquals("tnum", stripValueLayout.layoutInput.style.fontFeatureSettings)
    }

    // 4) Trigger view mode pill under LITERARY_PRESS (GRID -> LIST) and verify Inter uiLabel
    viewMode = LibraryViewMode.GRID
    activePreset = TypographyPreset.LITERARY_PRESS
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("library_view_mode_trigger").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("library_view_mode_pill").assertIsDisplayed()
    assertEquals(
      InterFontFamily,
      composeTestRule.onNodeWithText(listPillLabel, useUnmergedTree = true).resolvedTextLayout().layoutInput.style.fontFamily,
    )
  }

  @Test
  fun libraryFiltersSheetChipsAndFooterResolveInterWhileTitleFollowsPreset() {
    var activePreset by mutableStateOf(TypographyPreset.CLASSIC_EDITORIAL)

    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme(typographyPreset = activePreset, userReduceMotion = true) {
          LibraryFiltersSheet(
            filteredCount = 3,
            genreFilter = null,
            availableGenres = listOf(sampleFantasy),
            sortOrder = LibrarySortOrder.RECENTLY_ADDED,
            onGenreFilterChange = {},
            onSortOrderChange = {},
            onClearFilters = {},
            onDismiss = {},
          )
        }
      }
    }

    val context = ptContext()
    val sheetTitle = context.getString(R.string.library_filters_sheet_title)
    val genreSection = context.getString(R.string.library_filters_genre_section).uppercase()
    val sortSection = context.getString(R.string.library_filters_sort_section).uppercase()
    val allGenresLabel = context.getString(R.string.library_filters_all_genres)
    val recentSortLabel = context.getString(R.string.library_sort_recent)
    val titleSortLabel = context.getString(R.string.library_sort_title)
    val clearLabel = context.getString(R.string.library_filters_clear_short)
    val showLabel = context.resources.getQuantityString(R.plurals.library_filters_show_books, 2, 3)

    TypographyPreset.entries.forEach { preset ->
      activePreset = preset
      composeTestRule.waitForIdle()

      val expectedDisplay = displayFontFamilyFor(preset)
      assertEquals(
        expectedDisplay,
        composeTestRule.onNodeWithText(sheetTitle).resolvedTextLayout().layoutInput.style.fontFamily,
      )
      assertEquals(
        JetBrainsMonoFontFamily,
        composeTestRule.onNodeWithText(genreSection).resolvedTextLayout().layoutInput.style.fontFamily,
      )
      assertEquals(
        JetBrainsMonoFontFamily,
        composeTestRule.onNodeWithText(sortSection).resolvedTextLayout().layoutInput.style.fontFamily,
      )
      assertEquals(
        InterFontFamily,
        composeTestRule.onNodeWithText(allGenresLabel, useUnmergedTree = true).resolvedTextLayout().layoutInput.style.fontFamily,
      )
      assertEquals(
        InterFontFamily,
        composeTestRule.onNodeWithText("Fantasia", useUnmergedTree = true).resolvedTextLayout().layoutInput.style.fontFamily,
      )
      assertEquals(
        InterFontFamily,
        composeTestRule.onNodeWithText(recentSortLabel, useUnmergedTree = true).resolvedTextLayout().layoutInput.style.fontFamily,
      )
      assertEquals(
        InterFontFamily,
        composeTestRule.onNodeWithText(titleSortLabel, useUnmergedTree = true).resolvedTextLayout().layoutInput.style.fontFamily,
      )
      assertEquals(
        InterFontFamily,
        composeTestRule.onNodeWithText(clearLabel, useUnmergedTree = true).resolvedTextLayout().layoutInput.style.fontFamily,
      )
      assertEquals(
        InterFontFamily,
        composeTestRule.onNodeWithText(showLabel, useUnmergedTree = true).resolvedTextLayout().layoutInput.style.fontFamily,
      )
    }

    val pillBounds = composeTestRule.onNodeWithTag("library_genre_filter_fantasy").fetchSemanticsNode().boundsInRoot
    val labelBounds = composeTestRule.onNodeWithText("Fantasia", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val leftPadding = labelBounds.left - pillBounds.left
    val rightPadding = pillBounds.right - labelBounds.right
    assertTrue("Expected balanced horizontal padding on iconless pill", abs(leftPadding - rightPadding) <= 2f)
    assertTrue("Expected vertical centering on iconless pill", abs(pillBounds.center.y - labelBounds.center.y) <= 2f)
  }

  @Test
  fun libraryStatusAndDeleteDialogsRespectBookPresetOverrideWhileKeepingFunctionalUiInInter() {
    val bookWithOverride =
      sampleBook(
        id = 7L,
        title = "Vidas Secas",
        author = "Graciliano Ramos",
        presetOverride = TypographyPreset.LITERARY_PRESS,
      )
    val bookWithoutOverride =
      sampleBook(
        id = 7L,
        title = "Vidas Secas",
        author = "Graciliano Ramos",
        presetOverride = null,
      )
    var globalPreset by mutableStateOf(TypographyPreset.CLASSIC_EDITORIAL)
    var currentBook by mutableStateOf(bookWithOverride)
    var updatedStatus: ReadingStatus? = null
    var deletedId: Long? = null

    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme(typographyPreset = globalPreset, userReduceMotion = true) {
          LibraryScreen(
            uiState =
              LibraryUiState(
                books = listOf(currentBook),
                totalCatalogCount = 1,
                readingCount = 1,
                viewMode = LibraryViewMode.LIST,
              ),
            widthClass = WindowWidthClass.COMPACT,
            onSearchChange = {},
            onStatusFilterChange = {},
            onSortOrderChange = {},
            onViewModeChange = {},
            onOpenAddBook = {},
            onOpenBook = {},
            onUpdateBookStatus = { _, status -> updatedStatus = status },
            onDeleteBook = { deletedId = it },
          )
        }
      }
    }

    val context = ptContext()
    val statusDialogTitle = context.getString(R.string.library_status_dialog_title)
    val finishedChoiceLabel = context.getString(R.string.status_finished)
    val cancelLabel = context.getString(R.string.book_cancel_action)
    val deleteTitle = context.getString(R.string.book_delete_confirm_title)
    val deleteMessage = context.getString(R.string.book_delete_confirm_message)
    val deleteAction = context.getString(R.string.book_delete_confirm_action)

    // 1) Status dialog on book with LITERARY_PRESS override while global is CLASSIC_EDITORIAL
    composeTestRule.onNodeWithTag("library_list_more_7").performClick()
    composeTestRule.onNodeWithTag("library_list_action_status_7").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("library_status_dialog").assertIsDisplayed()

    assertEquals(
      CormorantGaramondFontFamily,
      composeTestRule.onNodeWithText(statusDialogTitle).resolvedTextLayout().layoutInput.style.fontFamily,
    )
    assertEquals(
      InterFontFamily,
      composeTestRule
        .onNode(
          hasText(finishedChoiceLabel) and hasAnyAncestor(hasTestTag("library_status_dialog")),
          useUnmergedTree = true,
        )
        .resolvedTextLayout()
        .layoutInput
        .style
        .fontFamily,
    )
    assertEquals(
      InterFontFamily,
      composeTestRule
        .onNode(
          hasText(cancelLabel) and hasAnyAncestor(hasTestTag("library_status_dialog")),
          useUnmergedTree = true,
        )
        .resolvedTextLayout()
        .layoutInput
        .style
        .fontFamily,
    )
    composeTestRule.onNodeWithTag("library_status_choice_finished").performClick()
    composeTestRule.waitForIdle()
    assertEquals(ReadingStatus.FINISHED, updatedStatus)

    // 2) Delete dialog on book with LITERARY_PRESS override
    composeTestRule.onNodeWithTag("library_list_more_7").performClick()
    composeTestRule.onNodeWithTag("library_list_action_remove_7").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("library_delete_confirm_dialog").assertIsDisplayed()

    assertEquals(
      CormorantGaramondFontFamily,
      composeTestRule.onNodeWithText(deleteTitle).resolvedTextLayout().layoutInput.style.fontFamily,
    )
    assertEquals(
      InterFontFamily,
      composeTestRule.onNodeWithText(deleteMessage).resolvedTextLayout().layoutInput.style.fontFamily,
    )
    assertEquals(
      InterFontFamily,
      composeTestRule.onNodeWithText(deleteAction, useUnmergedTree = true).resolvedTextLayout().layoutInput.style.fontFamily,
    )
    assertEquals(
      InterFontFamily,
      composeTestRule.onNodeWithText(cancelLabel, useUnmergedTree = true).resolvedTextLayout().layoutInput.style.fontFamily,
    )

    // Dismiss dialog, switch to null override + MODERN_ARCHIVE, reopen -> dialog falls back to global Lora
    composeTestRule
      .onNode(
        hasText(cancelLabel) and hasAnyAncestor(hasTestTag("library_delete_confirm_dialog")),
        useUnmergedTree = true,
      )
      .performClick()
    composeTestRule.waitForIdle()

    globalPreset = TypographyPreset.MODERN_ARCHIVE
    currentBook = bookWithoutOverride
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("library_list_more_7").performClick()
    composeTestRule.onNodeWithTag("library_list_action_remove_7").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("library_delete_confirm_dialog").assertIsDisplayed()

    assertEquals(
      LoraFontFamily,
      composeTestRule.onNodeWithText(deleteTitle).resolvedTextLayout().layoutInput.style.fontFamily,
    )

    composeTestRule.onNodeWithTag("library_delete_confirm_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals(7L, deletedId)
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w1280dp-h800dp-land-xhdpi")
  fun libraryWorksAcrossAllFourThemesAndExpandedLandscapeWithoutClipping() {
    var activeTheme by mutableStateOf(AppThemeMode.PAPER)
    val book = sampleBook(title = "Os Sertões", author = "Euclides da Cunha")

    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme(
          themeMode = activeTheme,
          typographyPreset = TypographyPreset.LITERARY_PRESS,
          userReduceMotion = true,
        ) {
          LibraryScreen(
            uiState =
              LibraryUiState(
                books = listOf(book),
                totalCatalogCount = 1,
                readingCount = 1,
                viewMode = LibraryViewMode.GRID,
              ),
            widthClass = WindowWidthClass.EXPANDED,
            onSearchChange = {},
            onStatusFilterChange = {},
            onSortOrderChange = {},
            onViewModeChange = {},
            onOpenAddBook = {},
            onOpenBook = {},
          )
        }
      }
    }

    val context = ptContext()
    val libraryTitle = context.getString(R.string.nav_library)
    val filterAllLabel = context.getString(R.string.library_filter_all)

    AppThemeMode.entries.forEach { themeMode ->
      activeTheme = themeMode
      composeTestRule.waitForIdle()

      val headerLayout = composeTestRule.onNodeWithText(libraryTitle).resolvedTextLayout()
      assertEquals(CormorantGaramondFontFamily, headerLayout.layoutInput.style.fontFamily)
      assertFalse(headerLayout.didOverflowHeight)

      val authorLayout =
        composeTestRule.onNodeWithText("Euclides da Cunha", useUnmergedTree = true).resolvedTextLayout()
      assertEquals(CormorantGaramondFontFamily, authorLayout.layoutInput.style.fontFamily)
      assertFalse(authorLayout.didOverflowHeight)

      val chipLayout =
        composeTestRule.onNodeWithText(filterAllLabel, useUnmergedTree = true).resolvedTextLayout()
      assertEquals(InterFontFamily, chipLayout.layoutInput.style.fontFamily)
      assertFalse(chipLayout.didOverflowHeight)
    }
  }

  @Test
  fun libraryFilterPillsHaveWarmBrownSemanticColorsConsistentIconSpacingAndFavoriteOption() {
    val readingFav =
      sampleBook(id = 1L, title = "Dom Casmurro", author = "Machado de Assis")
        .let { it.copy(work = it.work.copy(status = ReadingStatus.READING, isFavorite = true)) }
    val finishedNonFav =
      sampleBook(id = 2L, title = "Iracema", author = "José de Alencar")
        .let { it.copy(work = it.work.copy(status = ReadingStatus.FINISHED, isFavorite = false)) }

    var activeTheme by mutableStateOf(AppThemeMode.PAPER)
    var statusFilter by mutableStateOf<ReadingStatus?>(null)
    var favoriteOnly by mutableStateOf(false)
    val allBooks = listOf(readingFav, finishedNonFav)

    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme(themeMode = activeTheme, userReduceMotion = true) {
          val filtered =
            allBooks.filter { book ->
              (statusFilter == null || book.status == statusFilter) && (!favoriteOnly || book.isFavorite)
            }
          LibraryScreen(
            uiState =
              LibraryUiState(
                books = filtered,
                totalCatalogCount = allBooks.size,
                readingCount = 1,
                statusFilter = statusFilter,
                favoriteOnly = favoriteOnly,
                viewMode = LibraryViewMode.GRID,
              ),
            widthClass = WindowWidthClass.COMPACT,
            onSearchChange = {},
            onStatusFilterChange = { statusFilter = it },
            onFavoriteFilterChange = { favoriteOnly = it },
            onSortOrderChange = {},
            onViewModeChange = {},
            onOpenAddBook = {},
            onOpenBook = {},
          )
        }
      }
    }

    val context = ptContext()
    // 1. Paused and Abandoned filter pills are removed
    composeTestRule.onNodeWithTag("library_filter_paused").assertDoesNotExist()
    composeTestRule.onNodeWithTag("library_filter_abandoned").assertDoesNotExist()
    composeTestRule.onNodeWithText(context.getString(R.string.status_paused)).assertDoesNotExist()
    composeTestRule.onNodeWithText(context.getString(R.string.status_abandoned)).assertDoesNotExist()

    // 2. Consistent icon-to-label horizontal gap and vertical alignment across all pills
    val rowMatcher =
      SemanticsMatcher("LibraryFilterScrollRow") {
        androidx.compose.ui.semantics.SemanticsProperties.HorizontalScrollAxisRange in it.config
      } and hasScrollToNodeAction() and hasAnyDescendant(hasTestTag("library_filter_all"))

    val keys = listOf("all", "unread", "reading", "finished", "favorite")
    val gapsPx = mutableListOf<Float>()
    keys.forEach { key ->
      composeTestRule.onNode(rowMatcher).performScrollToNode(hasTestTag("library_filter_$key"))
      composeTestRule.waitForIdle()
      val iconBounds =
        composeTestRule
          .onNodeWithTag("library_filter_icon_$key", useUnmergedTree = true)
          .fetchSemanticsNode()
          .boundsInRoot
      val labelBounds =
        composeTestRule
          .onNodeWithTag("library_filter_label_$key", useUnmergedTree = true)
          .fetchSemanticsNode()
          .boundsInRoot
      val gap = labelBounds.left - iconBounds.right
      assertTrue("Expected positive horizontal gap for $key, got $gap", gap > 0f)
      gapsPx.add(gap)
      val verticalDiff = abs(iconBounds.center.y - labelBounds.center.y)
      assertTrue(
        "Expected vertical alignment within 4px for $key, got $verticalDiff",
        verticalDiff <= 4f,
      )
    }
    val maxGap = gapsPx.max()
    val minGap = gapsPx.min()
    assertTrue("Expected invariant icon-text gap across pills, gaps=$gapsPx", (maxGap - minGap) <= 2f)

    // 3. Selecting Favorito preserves gap & filters books strictly by isFavorite
    composeTestRule.onNodeWithTag("library_filter_favorite").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("library_filter_favorite").assertIsSelected()
    composeTestRule.onNodeWithTag("library_filter_all").assertIsNotSelected()
    composeTestRule.onNodeWithTag("library_grid_book_1").assertIsDisplayed()
    composeTestRule.onNodeWithTag("library_grid_book_2").assertDoesNotExist()

    val selectedFavIconBounds =
      composeTestRule.onNodeWithTag("library_filter_icon_favorite", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val selectedFavLabelBounds =
      composeTestRule.onNodeWithTag("library_filter_label_favorite", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val selectedGap = selectedFavLabelBounds.left - selectedFavIconBounds.right
    assertTrue(
      "Expected icon-text gap unchanged when selected: $selectedGap vs $minGap",
      abs(selectedGap - minGap) <= 2f,
    )

    // 4. Semantic colors across Paper, Sepia, Ink, and System (light & dark):
    // theme-adapted warm taupe (R > G > B), distinct from primary and bottom bar terracotta, with #FAF8F3 editorial white content
    val expectedByTheme =
      listOf(
        Triple(AppThemeMode.PAPER, false, Color(0xFFB8A38C)),
        Triple(AppThemeMode.SEPIA, false, Color(0xFFA38A70)),
        Triple(AppThemeMode.INK, false, Color(0xFF7C6653)),
        Triple(AppThemeMode.SYSTEM, false, Color(0xFFB8A38C)),
        Triple(AppThemeMode.SYSTEM, true, Color(0xFF7C6653)),
      )
    expectedByTheme.forEach { (themeMode, isSystemDark, expectedBg) ->
      activeTheme = themeMode
      composeTestRule.waitForIdle()
      val (scheme, _) = resolveColorScheme(themeMode, isSystemDark)
      val semantic = resolveSemanticColors(scheme)
      val bg = semantic.filterPillSelectedContainer
      val fg = semantic.filterPillSelectedContent
      assertEquals(expectedBg, bg)
      assertEquals(Color(0xFFFAF8F3), fg)
      assertEquals(Color(0xFFB8A38C), semantic.filterPillContent)
      assertNotEquals(scheme.primary, bg)
      assertNotEquals(semantic.bottomNavContainer, bg)
      assertTrue("Expected warm taupe R > G > B for $themeMode/$isSystemDark", bg.red > bg.green && bg.green > bg.blue)
    }
  }
}
