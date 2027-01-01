package com.example.feature.library

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.InkColorScheme
import com.example.core.designsystem.PaperColorScheme
import com.example.core.designsystem.SepiaColorScheme
import com.example.core.designsystem.WindowWidthClass
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.BookCopy
import com.example.core.model.BookDetailAggregate
import com.example.core.model.CopyMediaType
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
    val backBounds = composeTestRule.onNodeWithTag("book_detail_back_button").getUnclippedBoundsInRoot()
    val favoriteBounds =
      composeTestRule.onNodeWithTag("book_detail_favorite_button").getUnclippedBoundsInRoot()
    val editBounds = composeTestRule.onNodeWithTag("book_detail_edit_button").getUnclippedBoundsInRoot()

    assertTrue("Expected Voltar (${backBounds.left}) < Favoritar (${favoriteBounds.left})", backBounds.left < favoriteBounds.left)
    assertTrue("Expected Favoritar (${favoriteBounds.left}) < Editar (${editBounds.left})", favoriteBounds.left < editBounds.left)

    // 48dp minimum touch targets preserved and 4dp gap between touch bounds (8dp visual gap between 44dp circles).
    assertTrue("Expected Voltar width >= 48dp", backBounds.right - backBounds.left >= 47.5.dp)
    assertTrue("Expected Favoritar width >= 48dp", favoriteBounds.right - favoriteBounds.left >= 47.5.dp)
    assertTrue("Expected Editar width >= 48dp", editBounds.right - editBounds.left >= 47.5.dp)
    val touchGap = editBounds.left - favoriteBounds.right
    assertTrue("Expected subtle extra gap (~4dp) between Favoritar and Editar, got $touchGap", touchGap >= 3.5.dp && touchGap <= 4.5.dp)

    composeTestRule.onNodeWithTag("book_detail_favorite_button").performClick()
    assertEquals(false, favorited)
    composeTestRule.onNodeWithTag("book_detail_edit_sheet").assertDoesNotExist()
  }

  @Test
  fun topBarButtonColorsMatchExactPaperSepiaAndTintaSpecs() {
    val paper = bookDetailHeroCircleButtonColors(PaperColorScheme)
    assertEquals(Color(0xFFFAF8F3), paper.background)
    assertEquals(Color(0xFF635D55), paper.icon)

    val sepia = bookDetailHeroCircleButtonColors(SepiaColorScheme)
    assertEquals(Color(0xFFF1E9D6), sepia.background)
    assertEquals(Color(0xFF635545), sepia.icon)

    val tinta = bookDetailHeroCircleButtonColors(InkColorScheme)
    assertEquals(Color(0xFF12110F), tinta.background)
    assertEquals(Color(0xFFA79F93), tinta.icon)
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
    // Sem botão X: fecha por gesto, voltar ou toque fora.
    composeTestRule.onNodeWithTag("book_detail_edit_sheet_close_button").assertDoesNotExist()
    composeTestRule.onNodeWithTag("book_detail_admin_group_work").assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_admin_group_editions").assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_admin_group_library").assertIsDisplayed()

    composeTestRule.onNodeWithTag("book_detail_edit_work_button").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_check_updates_button").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_feature_home_button").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_edit_edition_button").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_edit_sheet_edit_copy_button").assertDoesNotExist()
    composeTestRule.onNodeWithTag("book_detail_edit_sheet_add_copy_button").performScrollTo().assertIsDisplayed()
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
            onDeleteEdition = { editionId, onResult -> deletedEditionId = editionId; onResult(true) },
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
    composeTestRule.onNodeWithTag("book_detail_feature_home_button").assertIsOn()
    composeTestRule.onNodeWithTag("book_detail_edit_edition_button").performScrollTo().assertIsDisplayed()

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
    composeTestRule
      .onNodeWithText(
        "Esta ação exclui permanentemente a edição Companhia das Letras · 2019 e os exemplares vinculados a ela."
      )
      .assertIsDisplayed()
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

    // Delete book confirmation happens inline in the pill: first tap asks,
    // tapping the question cancels, and only the check deletes.
    composeTestRule.onNodeWithTag("book_detail_edit_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("book_detail_delete_button").performScrollTo().performClick()
    composeTestRule.onNodeWithText("Tem certeza?").assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_delete_cancel_button").performClick()
    composeTestRule.onNodeWithTag("book_detail_delete_button").assertIsDisplayed()
    assertEquals(false, deletedBook)
    composeTestRule.onNodeWithTag("book_detail_delete_button").performClick()
    composeTestRule.onNodeWithTag("book_detail_delete_confirm_button").performClick()
    assertTrue(deletedBook)
  }

  @Test
  fun singleCopyEditActionIsMovedToEditSheetAndSavesSameCopy() {
    val ctx = ptContext()
    val copy = BookCopy(id = 201L, editionId = 10L, label = "Estante sala")
    var savedCopy: BookCopy? = null
    val state =
      BookDetailUiState.Loaded(
        detail =
          BookDetailAggregate(
            work = sampleWork().copy(activeSynopsis = "Sinopse de teste."),
            editions = listOf(EditionWithBookCopies(editionOne(), listOf(copy))),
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
            onUpdateCopy = { updated, _, onResult -> savedCopy = updated; onResult(true) },
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    // Not present inline between status pills and synopsis
    composeTestRule.onNodeWithTag("book_detail_copy_201").assertDoesNotExist()
    composeTestRule.onNodeWithText("Estante sala").assertDoesNotExist()

    // Present once in the Edit sheet alongside Editar edição and Novo exemplar
    composeTestRule.onNodeWithTag("book_detail_edit_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals(
      1,
      composeTestRule.onAllNodesWithTag("book_detail_edit_sheet_edit_copy_button").fetchSemanticsNodes().size,
    )
    composeTestRule.onNodeWithTag("book_detail_edit_edition_button").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_edit_sheet_edit_copy_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("copy_editor_sheet").assertIsDisplayed()
    composeTestRule.onNodeWithText("Editar exemplar").assertIsDisplayed()
    composeTestRule.onNodeWithTag("copy_label_input").performTextReplacement("Estante escritório")
    composeTestRule.onNodeWithTag("copy_save_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    assertEquals(201L, savedCopy?.id)
    assertEquals("Estante escritório", savedCopy?.label)
  }

  @Test
  fun multipleCopiesExpandInEditSheetAndEditExactSelectedCopy() {
    val ctx = ptContext()
    val copyA = BookCopy(id = 201L, editionId = 10L, label = "Capa dura", mediaType = CopyMediaType.PHYSICAL)
    val copyB = BookCopy(id = 202L, editionId = 10L, label = "Kindle", mediaType = CopyMediaType.DIGITAL)
    var savedCopy: BookCopy? = null
    val state =
      BookDetailUiState.Loaded(
        detail =
          BookDetailAggregate(
            work = sampleWork().copy(activeSynopsis = "Sinopse de teste."),
            editions = listOf(EditionWithBookCopies(editionOne(), listOf(copyA, copyB))),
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
            onUpdateCopy = { updated, _, onResult -> savedCopy = updated; onResult(true) },
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("book_detail_copy_201").assertDoesNotExist()
    composeTestRule.onNodeWithTag("book_detail_copy_202").assertDoesNotExist()

    composeTestRule.onNodeWithTag("book_detail_edit_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals(
      1,
      composeTestRule.onAllNodesWithTag("book_detail_edit_sheet_edit_copy_button").fetchSemanticsNodes().size,
    )
    // Expand inline copy picker
    composeTestRule.onNodeWithTag("book_detail_edit_sheet_edit_copy_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("book_detail_edit_sheet_copy_201").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_edit_sheet_copy_202").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("copy_editor_sheet").assertIsDisplayed()
    composeTestRule.onNodeWithText("Kindle").assertIsDisplayed()
    composeTestRule.onNodeWithTag("copy_label_input").performTextReplacement("Kobo Clara")
    composeTestRule.onNodeWithTag("copy_save_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    assertEquals(202L, savedCopy?.id)
    assertEquals("Kobo Clara", savedCopy?.label)
  }
}
