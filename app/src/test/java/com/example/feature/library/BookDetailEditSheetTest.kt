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
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.WindowWidthClass
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.BookDetailAggregate
import com.example.core.model.Edition
import com.example.core.model.EditionWithBookCopies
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
class BookDetailEditSheetTest {

  @get:Rule val composeTestRule = createComposeRule()

  private fun ptContext(): Context {
    val base = ApplicationProvider.getApplicationContext<Context>()
    return LocaleManager.createLocalizedContext(base, AppLanguage.PORTUGUESE_BR)
  }

  private fun sampleWork() =
    Work(
      id = 1L,
      title = "Grande Sertão: Veredas",
      author = "João Guimarães Rosa",
      status = ReadingStatus.READING,
      isFavorite = false,
      createdAtEpochMillis = 1_000L,
      updatedAtEpochMillis = 1_000L,
    )

  private fun editionOne() =
    Edition(
      id = 10L,
      workId = 1L,
      publisherOrNote = "Nova Fronteira",
      publicationYear = 2001,
      totalPages = 624,
      isPrimary = true,
    )

  private fun editionTwo() =
    Edition(
      id = 11L,
      workId = 1L,
      publisherOrNote = "Companhia das Letras",
      publicationYear = 2019,
      totalPages = 560,
      isPrimary = false,
    )

  @Test
  fun topBarOrdersBackThenFavoriteThenEditAndFavoriteStaysDirect() {
    var favorited: Boolean? = null
    val ctx = ptContext()
    val state =
      BookDetailUiState.Loaded(
        detail =
          BookDetailAggregate(
            work = sampleWork(),
            editions = listOf(EditionWithBookCopies(editionOne(), emptyList())),
            activeJourney = null,
            journeys = emptyList(),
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
        DipeLibrisTheme {
          BookDetailScreen(
            uiState = state,
            widthClass = WindowWidthClass.COMPACT,
            onToggleFavorite = { favorited = it },
            onUpdateStatus = {},
            onOpenDiary = {},
            onConfirmDelete = {},
            onNavigateBack = {},
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    val backLeft = composeTestRule.onNodeWithTag("book_detail_back_button").getUnclippedBoundsInRoot().left
    val favoriteLeft =
      composeTestRule.onNodeWithTag("book_detail_favorite_button").getUnclippedBoundsInRoot().left
    val editLeft = composeTestRule.onNodeWithTag("book_detail_edit_button").getUnclippedBoundsInRoot().left

    assertTrue("Expected Voltar ($backLeft) < Favoritar ($favoriteLeft)", backLeft < favoriteLeft)
    assertTrue("Expected Favoritar ($favoriteLeft) < Editar ($editLeft)", favoriteLeft < editLeft)

    composeTestRule.onNodeWithTag("book_detail_favorite_button").performClick()
    assertEquals(false, favorited)
    composeTestRule.onNodeWithTag("book_detail_edit_sheet").assertDoesNotExist()
  }

  @Test
  fun singleEditionSheetShowsGroupsAndHidesMultiEditionActions() {
    val ctx = ptContext()
    val state =
      BookDetailUiState.Loaded(
        detail =
          BookDetailAggregate(
            work = sampleWork(),
            editions = listOf(EditionWithBookCopies(editionOne(), emptyList())),
            activeJourney = null,
            journeys = emptyList(),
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
        DipeLibrisTheme {
          BookDetailScreen(
            uiState = state,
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

    composeTestRule.onNodeWithTag("book_detail_edit_button").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("book_detail_edit_sheet").assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_admin_group_work").assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_admin_group_editions").assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_admin_group_library").assertIsDisplayed()

    composeTestRule.onNodeWithTag("book_detail_edit_work_button").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_check_updates_button").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_feature_home_button").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_edit_edition_button").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_add_edition_button").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_delete_button").performScrollTo().assertIsDisplayed()

    composeTestRule.onNodeWithTag("book_detail_set_primary_edition_button").assertDoesNotExist()
    composeTestRule.onNodeWithTag("book_detail_compare_editions_button").assertDoesNotExist()
    composeTestRule.onNodeWithTag("book_detail_delete_edition_button").assertDoesNotExist()
  }

  @Test
  fun multiEditionNonPrimarySheetShowsAllActionsAndPreservesCallbacks() {
    var checkedUpdates = false
    var featuredToggled: Boolean? = null
    var primarySetId: Long? = null
    var deletedEditionId: Long? = null
    var deletedBook = false
    val ctx = ptContext()

    var uiState by mutableStateOf(
      BookDetailUiState.Loaded(
        detail =
          BookDetailAggregate(
            work = sampleWork(),
            editions =
              listOf(
                EditionWithBookCopies(editionOne(), emptyList()),
                EditionWithBookCopies(editionTwo(), emptyList()),
              ),
            activeJourney = null,
            journeys = emptyList(),
          ),
        diaryNotes = emptyList(),
        focusedEditionId = 11L,
        isFeaturedOnHome = false,
      )
    )

    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides ctx,
        LocalConfiguration provides ctx.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme {
          BookDetailScreen(
            uiState = uiState,
            widthClass = WindowWidthClass.COMPACT,
            onToggleFavorite = {},
            onUpdateStatus = {},
            onOpenDiary = {},
            onConfirmDelete = { deletedBook = true },
            onNavigateBack = {},
            onCheckMetadataUpdates = { checkedUpdates = true },
            onToggleFeaturedOnHome = {
              featuredToggled = it
              uiState = uiState.copy(isFeaturedOnHome = it)
            },
            onSetPrimaryEdition = { primarySetId = it },
            onDeleteEdition = { deletedEditionId = it },
          )
        }
      }
    }

    // Check metadata updates
    composeTestRule.onNodeWithTag("book_detail_edit_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("book_detail_check_updates_button").performScrollTo().performClick()
    assertTrue(checkedUpdates)
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("book_detail_edit_sheet").assertDoesNotExist()

    // Toggle featured stays inside the sheet
    composeTestRule.onNodeWithTag("book_detail_edit_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("book_detail_feature_home_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertEquals(true, featuredToggled)
    composeTestRule.onNodeWithTag("book_detail_edit_sheet").assertIsDisplayed()
    composeTestRule
      .onNodeWithTag("book_detail_feature_home_hint", useUnmergedTree = true)
      .assertIsDisplayed()

    // Set primary edition (closes sheet and invokes callback)
    composeTestRule
      .onNodeWithTag("book_detail_set_primary_edition_button")
      .performScrollTo()
      .performClick()
    assertEquals(11L, primarySetId)

    // Delete focused edition requires confirmation
    composeTestRule.onNodeWithTag("book_detail_edit_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule
      .onNodeWithTag("book_detail_delete_edition_button")
      .performScrollTo()
      .performClick()
    composeTestRule.onNodeWithTag("edition_delete_confirm_button").performClick()
    assertEquals(11L, deletedEditionId)

    // Edit edition sheet
    composeTestRule.onNodeWithTag("book_detail_edit_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("book_detail_edit_edition_button").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("edition_editor_sheet").assertIsDisplayed()
    composeTestRule.onNodeWithTag("edition_cancel_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    // Add edition sheet
    composeTestRule.onNodeWithTag("book_detail_edit_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("book_detail_add_edition_button").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("edition_editor_sheet").assertIsDisplayed()
    composeTestRule.onNodeWithTag("edition_cancel_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    // Delete book confirmation
    composeTestRule.onNodeWithTag("book_detail_edit_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("book_detail_delete_button").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("book_delete_confirm_dialog").assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_delete_confirm_button").performClick()
    assertTrue(deletedBook)
  }
}
