package com.example.feature.library

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.example.R
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.DipeMotion
import com.example.core.designsystem.WindowWidthClass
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
import com.example.core.model.Work
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h915dp-port-xxhdpi")
class LibraryMotionTest {

  @get:Rule val composeTestRule = createComposeRule()

  @org.junit.Before
  fun enableInFlightPressSemantics() {
    DipeMotion.reportInFlightPressScaleSemantics = true
  }

  @org.junit.After
  fun resetInFlightPressSemantics() {
    DipeMotion.reportInFlightPressScaleSemantics = false
  }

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

  private val sampleFantasy =
    Genre(
      id = 10L,
      slug = "fantasy",
      nameEn = "Fantasy",
      namePt = "Fantasia",
    )

  private val sampleBooks =
    listOf(
      CatalogBook(
        work =
          Work(
            id = 1L,
            title = "Dom Casmurro",
            author = "Machado de Assis",
            status = ReadingStatus.READING,
            isFavorite = true,
            primaryGenreId = sampleFantasy.id,
            createdAtEpochMillis = 2000L,
            updatedAtEpochMillis = 2000L,
          ),
        primaryEdition =
          Edition(
            id = 11L,
            workId = 1L,
            totalPages = 256,
            publicationYear = 1899,
            language = "pt",
            isPrimary = true,
          ),
        primaryCopy = BookCopy(id = 21L, editionId = 11L, currentPage = 128),
        primaryGenre = sampleFantasy,
        activeSessionId = 101L,
        activeProgressPercent = 50f,
        activeCurrentPage = 128,
        activeTotalPages = 256,
      ),
      CatalogBook(
        work =
          Work(
            id = 2L,
            title = "Iracema",
            author = "José de Alencar",
            status = ReadingStatus.FINISHED,
            isFavorite = false,
            primaryGenreId = null,
            createdAtEpochMillis = 1000L,
            updatedAtEpochMillis = 1000L,
          ),
        primaryEdition =
          Edition(
            id = 12L,
            workId = 2L,
            totalPages = 160,
            publicationYear = 1865,
            language = "pt",
            isPrimary = true,
          ),
        primaryCopy = BookCopy(id = 22L, editionId = 12L, currentPage = 160),
      ),
    )

  @Test
  fun filterPillMicroPressScaleAnimatesWhenNormalAndSnapsWhenReduceMotionIsTrue() {
    var reduceMotion by mutableStateOf(false)
    composeTestRule.mainClock.autoAdvance = false

    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme(userReduceMotion = reduceMotion) {
          LibraryFilterPill(
            label = "Lendo",
            selected = false,
            onClick = {},
            modifier = androidx.compose.ui.Modifier.testTag("pill_motion_test"),
          )
        }
      }
    }

    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(
      1f,
      composeTestRule
        .onNodeWithTag("pill_motion_test")
        .fetchSemanticsNode()
        .config[DipeMotion.MicroPressScaleKey],
      0.001f,
    )

    // Press down with reduceMotion = false -> interpolates between 0.97f and 1.0f
    composeTestRule.onNodeWithTag("pill_motion_test").performTouchInput { down(center) }
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.mainClock.advanceTimeBy(48)
    val midPressScale =
      composeTestRule
        .onNodeWithTag("pill_motion_test")
        .fetchSemanticsNode()
        .config[DipeMotion.MicroPressScaleKey]
    assertTrue("Expected in-flight press scale in (0.97, 1.0), got $midPressScale", midPressScale > 0.97f && midPressScale < 1f)

    composeTestRule.mainClock.advanceTimeBy(120)
    assertEquals(
      0.97f,
      composeTestRule
        .onNodeWithTag("pill_motion_test")
        .fetchSemanticsNode()
        .config[DipeMotion.MicroPressScaleKey],
      0.001f,
    )

    composeTestRule.onNodeWithTag("pill_motion_test").performTouchInput { up() }
    composeTestRule.mainClock.advanceTimeBy(160)
    assertEquals(
      1f,
      composeTestRule
        .onNodeWithTag("pill_motion_test")
        .fetchSemanticsNode()
        .config[DipeMotion.MicroPressScaleKey],
      0.001f,
    )

    // Toggle reduceMotion = true -> snaps on first frame
    composeTestRule.runOnUiThread { reduceMotion = true }
    composeTestRule.mainClock.advanceTimeByFrame()

    composeTestRule.onNodeWithTag("pill_motion_test").performTouchInput { down(center) }
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(
      0.97f,
      composeTestRule
        .onNodeWithTag("pill_motion_test")
        .fetchSemanticsNode()
        .config[DipeMotion.MicroPressScaleKey],
      0.001f,
    )

    composeTestRule.onNodeWithTag("pill_motion_test").performTouchInput { up() }
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(
      1f,
      composeTestRule
        .onNodeWithTag("pill_motion_test")
        .fetchSemanticsNode()
        .config[DipeMotion.MicroPressScaleKey],
      0.001f,
    )
  }

  @Test
  fun libraryHeaderTriggersUseMicroPressScaleAndRespectReduceMotion() {
    var reduceMotion by mutableStateOf(false)
    composeTestRule.mainClock.autoAdvance = false

    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme(userReduceMotion = reduceMotion) {
          LibraryScreen(
            uiState =
              LibraryUiState(
                books = sampleBooks,
                totalCatalogCount = sampleBooks.size,
                readingCount = 1,
                viewMode = LibraryViewMode.GRID,
              ),
            widthClass = WindowWidthClass.COMPACT,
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

    composeTestRule.mainClock.advanceTimeByFrame()

    // View mode trigger smooth press
    composeTestRule.onNodeWithTag("library_view_mode_trigger").performTouchInput { down(center) }
    composeTestRule.mainClock.advanceTimeByFrame()
    composeTestRule.mainClock.advanceTimeBy(48)
    val midModeScale =
      composeTestRule
        .onNodeWithTag("library_view_mode_trigger")
        .fetchSemanticsNode()
        .config[DipeMotion.MicroPressScaleKey]
    assertTrue("Expected in-flight mode trigger scale in (0.94, 1.0), got $midModeScale", midModeScale > 0.94f && midModeScale < 1f)
    composeTestRule.mainClock.advanceTimeBy(120)
    assertEquals(
      0.94f,
      composeTestRule
        .onNodeWithTag("library_view_mode_trigger")
        .fetchSemanticsNode()
        .config[DipeMotion.MicroPressScaleKey],
      0.001f,
    )
    composeTestRule.onNodeWithTag("library_view_mode_trigger").performTouchInput { up() }
    composeTestRule.mainClock.advanceTimeBy(160)
    assertEquals(
      1f,
      composeTestRule
        .onNodeWithTag("library_view_mode_trigger")
        .fetchSemanticsNode()
        .config[DipeMotion.MicroPressScaleKey],
      0.001f,
    )

    // Filters trigger snaps instantly when reduceMotion = true
    composeTestRule.runOnUiThread { reduceMotion = true }
    composeTestRule.mainClock.advanceTimeByFrame()

    composeTestRule.onNodeWithTag("library_sort_button").performTouchInput { down(center) }
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(
      0.94f,
      composeTestRule
        .onNodeWithTag("library_sort_button")
        .fetchSemanticsNode()
        .config[DipeMotion.MicroPressScaleKey],
      0.001f,
    )
    composeTestRule.onNodeWithTag("library_sort_button").performTouchInput { up() }
    composeTestRule.mainClock.advanceTimeByFrame()
    assertEquals(
      1f,
      composeTestRule
        .onNodeWithTag("library_sort_button")
        .fetchSemanticsNode()
        .config[DipeMotion.MicroPressScaleKey],
      0.001f,
    )
  }

  @Test
  fun filterSelectionAndRemovalWorkSmoothlyAcrossAllThemesAndReduceMotionModes() {
    var activeTheme by mutableStateOf(AppThemeMode.PAPER)
    var reduceMotion by mutableStateOf(false)
    var statusFilter by mutableStateOf<ReadingStatus?>(null)
    var favoriteOnly by mutableStateOf(false)
    var genreFilter by mutableStateOf<Long?>(sampleFantasy.id)

    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme(themeMode = activeTheme, userReduceMotion = reduceMotion) {
          val filtered =
            sampleBooks.filter { book ->
              (statusFilter == null || book.status == statusFilter) &&
                (!favoriteOnly || book.isFavorite) &&
                (genreFilter == null || book.work.primaryGenreId == genreFilter)
            }
          LibraryScreen(
            uiState =
              LibraryUiState(
                books = filtered,
                totalCatalogCount = sampleBooks.size,
                readingCount = 1,
                statusFilter = statusFilter,
                favoriteOnly = favoriteOnly,
                genreFilter = genreFilter,
                availableGenres = listOf(sampleFantasy),
                viewMode = LibraryViewMode.GRID,
              ),
            widthClass = WindowWidthClass.COMPACT,
            onSearchChange = {},
            onStatusFilterChange = {
              statusFilter = it
              favoriteOnly = false
            },
            onFavoriteFilterChange = {
              favoriteOnly = it
              if (it) statusFilter = null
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

    listOf(false, true).forEach { rm ->
      reduceMotion = rm
      AppThemeMode.entries.forEach { theme ->
        activeTheme = theme
        statusFilter = null
        favoriteOnly = false
        genreFilter = sampleFantasy.id
        composeTestRule.waitForIdle()

        // Active genre chip is displayed and indicator dot stays absent
        composeTestRule.onNodeWithTag("library_active_genre_chip").assertIsDisplayed()
        composeTestRule.onNodeWithTag("library_sort_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("library_filters_active_dot").assertDoesNotExist()
        composeTestRule.onNodeWithTag("library_grid_book_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("library_grid_book_2").assertDoesNotExist()

        // Remove genre filter via active chip -> both books visible, active chip gone
        composeTestRule.onNodeWithTag("library_active_genre_chip").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("library_active_genre_chip").assertDoesNotExist()
        composeTestRule.onNodeWithTag("library_filters_active_dot").assertDoesNotExist()
        composeTestRule.onNodeWithTag("library_grid_book_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("library_grid_book_2").assertIsDisplayed()

        // Select Finished filter -> only book 2 visible; All deselected
        composeTestRule.onNodeWithTag("library_filter_finished").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("library_filter_finished").assertIsSelected()
        composeTestRule.onNodeWithTag("library_filter_all").assertIsNotSelected()
        composeTestRule.onNodeWithTag("library_grid_book_2").assertIsDisplayed()
        composeTestRule.onNodeWithTag("library_grid_book_1").assertDoesNotExist()

        // Select Unread filter -> filtered empty stage appears
        composeTestRule.onNodeWithTag("library_filter_unread").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("library_filtered_empty_stage").assertIsDisplayed()

        // Tap All -> restores all books
        composeTestRule.onNodeWithTag("library_filter_all").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("library_filter_all").assertIsSelected()
        composeTestRule.onNodeWithTag("library_grid_book_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("library_grid_book_2").assertIsDisplayed()
      }
    }
  }

  @Test
  fun cyclingAllFourViewModesUpdatesPillAndPreservesContentWithAndWithoutReduceMotion() {
    var reduceMotion by mutableStateOf(false)
    var viewMode by mutableStateOf(LibraryViewMode.GRID)

    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme(userReduceMotion = reduceMotion) {
          LibraryScreen(
            uiState =
              LibraryUiState(
                books = sampleBooks,
                totalCatalogCount = sampleBooks.size,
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
    val listLabel = context.getString(R.string.library_view_list)
    val shelfLabel = context.getString(R.string.library_view_shelf)
    val galleryLabel = context.getString(R.string.library_view_mode_pill_gallery)
    val gridLabel = context.getString(R.string.library_view_grid)

    listOf(false, true).forEach { rm ->
      reduceMotion = rm
      viewMode = LibraryViewMode.GRID
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("library_grid_book_1").assertIsDisplayed()

      // GRID -> LIST
      composeTestRule.onNodeWithTag("library_view_mode_trigger").performClick()
      composeTestRule.waitForIdle()
      assertEquals(LibraryViewMode.LIST, viewMode)
      composeTestRule.onNodeWithTag("library_view_mode_pill").assertIsDisplayed()
      composeTestRule.onNodeWithText(listLabel, useUnmergedTree = true).assertIsDisplayed()
      composeTestRule.onNodeWithTag("library_list_book_1").assertIsDisplayed()

      // LIST -> SHELF
      composeTestRule.onNodeWithTag("library_view_mode_trigger").performClick()
      composeTestRule.waitForIdle()
      assertEquals(LibraryViewMode.SHELF, viewMode)
      composeTestRule.onNodeWithText(shelfLabel, useUnmergedTree = true).assertIsDisplayed()
      composeTestRule.onNodeWithTag("library_shelf_book_1").assertIsDisplayed()

      // SHELF -> GALLERY
      composeTestRule.onNodeWithTag("library_view_mode_trigger").performClick()
      composeTestRule.waitForIdle()
      assertEquals(LibraryViewMode.GALLERY, viewMode)
      composeTestRule.onNodeWithText(galleryLabel, useUnmergedTree = true).assertIsDisplayed()
      composeTestRule
        .onNodeWithTag("library_lazy_column")
        .performScrollToNode(hasTestTag("library_gallery_book_1"))
      composeTestRule.onNodeWithTag("library_gallery_book_1").assertIsDisplayed()

      // GALLERY -> GRID
      composeTestRule.onNodeWithTag("library_view_mode_trigger").performClick()
      composeTestRule.waitForIdle()
      assertEquals(LibraryViewMode.GRID, viewMode)
      composeTestRule.onNodeWithText(gridLabel, useUnmergedTree = true).assertIsDisplayed()
      composeTestRule.onNodeWithTag("library_grid_book_1").assertIsDisplayed()
    }
  }

  @Test
  fun filtersSheetSortSelectionTransitionsCheckIndicatorCleanly() {
    var reduceMotion by mutableStateOf(false)
    var sortOrder by mutableStateOf(LibrarySortOrder.RECENTLY_ADDED)
    var genreFilter by mutableStateOf<Long?>(null)

    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme(userReduceMotion = reduceMotion) {
          LibraryFiltersSheet(
            filteredCount = 2,
            genreFilter = genreFilter,
            availableGenres = listOf(sampleFantasy),
            sortOrder = sortOrder,
            onGenreFilterChange = { genreFilter = it },
            onSortOrderChange = { sortOrder = it },
            onClearFilters = {
              genreFilter = null
              sortOrder = LibrarySortOrder.RECENTLY_ADDED
            },
            onDismiss = {},
          )
        }
      }
    }

    listOf(false, true).forEach { rm ->
      reduceMotion = rm
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithTag("library_sort_option_recently_added").assertIsSelected()
      composeTestRule.onNodeWithTag("library_sort_option_title_asc").assertIsNotSelected()

      composeTestRule.onNodeWithTag("library_sort_option_title_asc").performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("library_sort_option_title_asc").assertIsSelected()
      composeTestRule.onNodeWithTag("library_sort_option_recently_added").assertIsNotSelected()

      composeTestRule.onNodeWithTag("library_genre_filter_fantasy").performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("library_genre_filter_fantasy").assertIsSelected()

      composeTestRule.onNodeWithTag("library_filters_clear_button").performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("library_sort_option_recently_added").assertIsSelected()
      composeTestRule.onNodeWithTag("library_genre_filter_all").assertIsSelected()
    }
  }

  @Test
  fun sharedCoverReturnRestoresScrollAndRemeasuresExactCard() {
    // Marco 3: the return must restore the captured grid scroll and only
    // then report the exact origin card bounds as the destination.
    val books =
      (1L..30L).map { id ->
        CatalogBook(
          work =
            Work(
              id = id,
              title = "Livro $id",
              author = "Autor $id",
              createdAtEpochMillis = id,
              updatedAtEpochMillis = id,
            ),
          primaryEdition =
            Edition(
              id = 100L + id,
              workId = id,
              totalPages = 200,
              publicationYear = 2020,
              language = "pt",
              isPrimary = true,
            ),
          primaryCopy = BookCopy(id = 200L + id, editionId = 100L + id),
        )
      }
    var restoredGeneration: Long? = null
    var unavailableGeneration: Long? = null
    var reportedWorkId: Long? = null
    var reportedEditionId: Long? = null
    var reportedBounds: Rect? = null
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme(userReduceMotion = true) {
          LibraryScreen(
            uiState =
              LibraryUiState(
                books = books,
                totalCatalogCount = books.size,
                readingCount = 0,
                viewMode = LibraryViewMode.GRID,
              ),
            widthClass = WindowWidthClass.COMPACT,
            onSearchChange = {},
            onStatusFilterChange = {},
            onSortOrderChange = {},
            onViewModeChange = {},
            onOpenAddBook = {},
            onOpenBook = {},
            sharedCoverHiddenWorkId = 23L,
            sharedCoverReturnRestore =
              SharedCoverGridRestore(
                generation = 42L,
                workId = 23L,
                itemIndex = 22,
                firstVisibleItemIndex = 20,
                firstVisibleItemScrollOffset = 0,
              ),
            sharedCoverReturnTargetWorkId = 23L,
            onSharedCoverReturnCardBounds = { workId, editionId, bounds ->
              reportedWorkId = workId
              reportedEditionId = editionId
              reportedBounds = bounds
            },
            onSharedCoverReturnRestored = { restoredGeneration = it },
            onSharedCoverReturnUnavailable = { unavailableGeneration = it },
          )
        }
      }
    }

    // Restore scrolls, lays out, then signals; bounds follow the signal.
    repeat(12) {
      composeTestRule.mainClock.advanceTimeByFrame()
      composeTestRule.runOnIdle {}
    }
    assertEquals(42L, restoredGeneration)
    assertEquals(null, unavailableGeneration)
    assertEquals(23L, reportedWorkId)
    assertEquals(123L, reportedEditionId)
    assertTrue((reportedBounds?.width ?: 0f) > 8f)
    assertTrue((reportedBounds?.height ?: 0f) > 8f)
    // The exact card is composed at the restored scroll position.
    composeTestRule.onNodeWithTag("library_grid_book_23").assertIsDisplayed()
  }
}
