package com.example.feature.library

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.WindowWidthClass
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import com.example.core.model.BookCopy
import com.example.core.model.BookDetailAggregate
import com.example.core.model.CatalogBook
import com.example.core.model.Edition
import com.example.core.model.EditionWithBookCopies
import com.example.core.model.LibraryViewMode
import com.example.core.model.MetadataSuggestion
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
class LibraryUiPackageTest {

  @get:Rule val composeTestRule = createComposeRule()

  private fun ptContext(): Context {
    val base = ApplicationProvider.getApplicationContext<Context>()
    return LocaleManager.createLocalizedContext(base, AppLanguage.PORTUGUESE_BR)
  }

  @Test
  fun libraryListAuthorKeepsOnlyFirstAuthor() {
    assertEquals("Caju", libraryListAuthor("Caju, Coautor, Organizador"))
    assertEquals("J. K. Rowling", libraryListAuthor("J. K. Rowling"))
    assertEquals("", libraryListAuthor(""))
  }

  @Test
  fun detailUpdateButtonOnlyWithSuggestionsLeftOfFavoriteOpensReview() {
    val ctx = ptContext()
    var withSuggestions by mutableStateOf(true)
    val work =
      Work(
        id = 1L,
        title = "Título",
        author = "Caju, Coautor, Organizador",
        createdAtEpochMillis = 1_000L,
        updatedAtEpochMillis = 1_000L,
      )
    val edition = Edition(id = 10L, workId = 1L, totalPages = 200, isPrimary = true)
    fun loaded() =
      BookDetailUiState.Loaded(
        detail =
          BookDetailAggregate(
            work = work,
            editions =
              listOf(EditionWithBookCopies(edition, listOf(BookCopy(id = 101L, editionId = 10L)))),
            activeJourney = null,
            journeys = emptyList(),
            pendingSuggestions =
              if (withSuggestions) {
                listOf(
                  MetadataSuggestion(
                    id = 91L,
                    workId = 1L,
                    editionId = 10L,
                    fieldName = "publicationYear",
                    suggestedValue = "2026",
                    sourceName = "Open Library",
                    reason = "reason_missing",
                  )
                )
              } else {
                emptyList()
              },
          ),
        diaryNotes = emptyList(),
        focusedEditionId = 10L,
      )

    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides ctx,
        LocalConfiguration provides ctx.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.SEPIA) {
          BookDetailScreen(
            uiState = loaded(),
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

    composeTestRule.onNodeWithTag("book_detail_suggestions_banner").assertDoesNotExist()
    val updateBounds =
      composeTestRule.onNodeWithTag("book_detail_update_suggestions_button").assertIsDisplayed()
        .getUnclippedBoundsInRoot()
    val favoriteBounds =
      composeTestRule.onNodeWithTag("book_detail_favorite_button").getUnclippedBoundsInRoot()
    assertTrue(updateBounds.right <= favoriteBounds.left)

    composeTestRule.onNodeWithTag("book_detail_update_suggestions_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("metadata_suggestions_sheet").assertIsDisplayed()
  }

  @Test
  fun detailWithoutSuggestionsHasNoUpdateButton() {
    val ctx = ptContext()
    val work =
      Work(
        id = 1L,
        title = "Título",
        author = "Caju",
        createdAtEpochMillis = 1_000L,
        updatedAtEpochMillis = 1_000L,
      )
    val edition = Edition(id = 10L, workId = 1L, totalPages = 200, isPrimary = true)
    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides ctx,
        LocalConfiguration provides ctx.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
          BookDetailScreen(
            uiState =
              BookDetailUiState.Loaded(
                detail =
                  BookDetailAggregate(
                    work = work,
                    editions =
                      listOf(
                        EditionWithBookCopies(
                          edition,
                          listOf(BookCopy(id = 101L, editionId = 10L)),
                        )
                      ),
                    activeJourney = null,
                    journeys = emptyList(),
                  ),
                diaryNotes = emptyList(),
                focusedEditionId = 10L,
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
    composeTestRule.onNodeWithTag("book_detail_update_suggestions_button").assertDoesNotExist()
    composeTestRule.onNodeWithTag("book_detail_favorite_button").assertIsDisplayed()
  }

  private fun catalogBook() =
    CatalogBook(
      work =
        Work(
          id = 7L,
          title = "Título",
          author = "Caju, Coautor, Organizador",
          createdAtEpochMillis = 1_000L,
          updatedAtEpochMillis = 1_000L,
        ),
      primaryEdition =
        Edition(
          id = 70L,
          workId = 7L,
          totalPages = 200,
          publicationYear = 2026,
          language = "en",
          isPrimary = true,
        ),
      primaryCopy = null,
      editionCount = 3,
    )

  @Test
  fun listShowsOnlyAuthorAndStatusMenuIsCompactPopWithIcons() {
    val ctx = ptContext()
    var updatedStatus: ReadingStatus? = null
    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides ctx,
        LocalConfiguration provides ctx.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.SEPIA) {
          LibraryScreen(
            uiState =
              LibraryUiState(
                books = listOf(catalogBook()),
                totalCatalogCount = 1,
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
          )
        }
      }
    }

    // The clickable card merges semantics; the author node lives in the unmerged tree.
    composeTestRule.onNodeWithTag("library_list_author_7", useUnmergedTree = true).assertExists()
    composeTestRule.onNodeWithText("Caju", useUnmergedTree = true).assertExists()
    composeTestRule.onNodeWithText("Caju, Coautor, Organizador").assertDoesNotExist()
    // No language tag in list view either (edition language is "en", app language pt-BR).
    composeTestRule.onNodeWithText("EN").assertDoesNotExist()

    composeTestRule.onNodeWithTag("library_list_more_7").performClick()
    composeTestRule.onNodeWithTag("library_list_action_status_7").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("library_status_dialog").assertIsDisplayed()
    composeTestRule.onNodeWithTag("library_status_dialog_close").assertIsDisplayed()
    composeTestRule.onNodeWithText("Cancelar").assertDoesNotExist()
    ReadingStatus.entries.forEach { status ->
      composeTestRule
        .onNodeWithTag("library_status_choice_${status.name.lowercase()}")
        .assertIsDisplayed()
    }
    composeTestRule.onNodeWithTag("library_status_choice_finished").performClick()
    composeTestRule.waitForIdle()
    assertEquals(ReadingStatus.FINISHED, updatedStatus)
    composeTestRule.onNodeWithTag("library_status_dialog").assertDoesNotExist()
  }

  @Test
  fun galleryHasNoLanguagePillNorEditionCount() {
    val ctx = ptContext()
    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides ctx,
        LocalConfiguration provides ctx.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
          LibraryScreen(
            uiState =
              LibraryUiState(
                books = listOf(catalogBook()),
                totalCatalogCount = 1,
                viewMode = LibraryViewMode.GALLERY,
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
    composeTestRule.onNodeWithTag("library_gallery_book_7").assertIsDisplayed()
    composeTestRule.onNodeWithText("EN").assertDoesNotExist()
    composeTestRule.onNodeWithText("3 ed.").assertDoesNotExist()
  }
}
