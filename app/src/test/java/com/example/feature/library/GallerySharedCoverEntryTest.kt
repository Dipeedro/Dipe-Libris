package com.example.feature.library

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.WindowWidthClass
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.CatalogBook
import com.example.core.model.Edition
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
import org.robolectric.annotation.GraphicsMode

/**
 * Marco 4B: the Gallery enlarged cover opens through the same
 * shared-element transition as the Grid, only when the entrance cascade
 * settled and the artwork is effectively visible in the window. List and
 * Spine keep their current openings, with no shared callback at all.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h915dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GallerySharedCoverEntryTest {

  @get:Rule val composeTestRule = createComposeRule()

  private fun ptContext(): Context =
    LocaleManager.createLocalizedContext(
      ApplicationProvider.getApplicationContext(),
      AppLanguage.PORTUGUESE_BR,
    )

  private fun book(id: Long): CatalogBook =
    CatalogBook(
      work =
        Work(
          id = id,
          title = "Livro $id",
          author = "Autora $id",
          status = ReadingStatus.READING,
        ),
      primaryEdition =
        Edition(
          id = id * 10,
          workId = id,
          totalPages = 320,
          publicationYear = 2021,
          isPrimary = true,
        ),
      primaryCopy = null,
    )

  private fun setLibrary(
    viewMode: LibraryViewMode,
    reduceMotion: Boolean,
    books: List<CatalogBook> = listOf(book(1L), book(2L), book(3L)),
    contentOffsetY: Int = 0,
    onOpenBook: (Long) -> Unit,
    onOpenGalleryBook: (CatalogBook, Rect, Int, Int, Int) -> Unit,
    onOpenGridBook: (CatalogBook, Rect, Int, Int, Int) -> Unit = { _, _, _, _, _ -> },
  ) {
    composeTestRule.setContent {
      val localized = remember { ptContext() }
      CompositionLocalProvider(
        LocalContext provides localized,
        LocalConfiguration provides localized.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(userReduceMotion = reduceMotion) {
          Box(modifier = Modifier.fillMaxSize()) {
            LibraryScreen(
              uiState =
                LibraryUiState(
                  books = books,
                  totalCatalogCount = books.size,
                  viewMode = viewMode,
                ),
              widthClass = WindowWidthClass.COMPACT,
              onSearchChange = {},
              onStatusFilterChange = {},
              onSortOrderChange = {},
              onViewModeChange = {},
              onOpenAddBook = {},
              onOpenBook = onOpenBook,
              onOpenGridBook = onOpenGridBook,
              onOpenGalleryBook = onOpenGalleryBook,
              modifier = Modifier.offset(y = contentOffsetY.dp),
            )
          }
        }
      }
    }
  }

  @Test
  fun settledVisibleGalleryCoverOpensSharedWithArtworkBoundsAndScroll() {
    // Reduce-motion snaps the cascade to settled; the shell still routes
    // reduce-motion to a normal opening, here we pin the Gallery
    // contract: settled + visible delivers book, artwork bounds (not the
    // whole card) and the scroll snapshot for the return.
    var normalOpens = 0
    var sharedBook: CatalogBook? = null
    var sharedBounds: Rect? = null
    var sharedIndex = -1
    var sharedFirstVisible = -1
    var sharedOffset = -1
    setLibrary(
      viewMode = LibraryViewMode.GALLERY,
      reduceMotion = true,
      onOpenBook = { normalOpens++ },
      onOpenGalleryBook = { opened, bounds, index, firstVisible, offset ->
        sharedBook = opened
        sharedBounds = bounds
        sharedIndex = index
        sharedFirstVisible = firstVisible
        sharedOffset = offset
      },
    )
    composeTestRule.onNodeWithTag("library_gallery_book_1").performClick()
    composeTestRule.runOnIdle {
      assertEquals(0, normalOpens)
      assertEquals(1L, sharedBook?.id)
      assertEquals(10L, sharedBook?.primaryEdition?.id)
      val bounds = sharedBounds ?: error("shared bounds not delivered")
      assertTrue(bounds.width > 0f && bounds.height > 0f)
      // Artwork only, 2:3 Crop contract, not the full-width card.
      assertEquals(2f / 3f, bounds.width / bounds.height, 0.01f)
      assertEquals(0, sharedIndex)
      assertEquals(0, sharedFirstVisible)
      assertEquals(0, sharedOffset)
    }
  }

  @Test
  fun tapDuringCascadeOpensNormallyAndAfterSettlingOpensShared() {
    var normalOpens = 0
    var sharedOpens = 0
    composeTestRule.mainClock.autoAdvance = false
    setLibrary(
      viewMode = LibraryViewMode.GALLERY,
      reduceMotion = false,
      onOpenBook = { normalOpens++ },
      onOpenGalleryBook = { _, _, _, _, _ -> sharedOpens++ },
    )
    // Cascade still running: bounds would not include the entrance
    // scale/translation, so the tap opens normally, no overlay.
    composeTestRule.onNodeWithTag("library_gallery_book_1").performClick()
    composeTestRule.runOnIdle {
      assertEquals(1, normalOpens)
      assertEquals(0, sharedOpens)
    }
    // Let the 600ms screen cascade finish; now the same tap is shared.
    composeTestRule.mainClock.advanceTimeBy(1_500L)
    composeTestRule.onNodeWithTag("library_gallery_book_1").performClick()
    composeTestRule.runOnIdle {
      assertEquals(1, normalOpens)
      assertEquals(1, sharedOpens)
    }
  }

  @Test
  fun coverMostlyOffWindowOpensNormally() {
    // Shift the whole library up so the first cover sits mostly above
    // the window while the card (metadata included) is still tappable:
    // the flight must not be born off-screen.
    var normalOpens = 0
    var sharedOpens = 0
    var sharedBounds: Rect? = null
    setLibrary(
      viewMode = LibraryViewMode.GALLERY,
      reduceMotion = true,
      contentOffsetY = -450,
      onOpenBook = { normalOpens++ },
      onOpenGalleryBook = { _, bounds, _, _, _ ->
        sharedOpens++
        sharedBounds = bounds
      },
    )
    // Tap the metadata area at the bottom of the card, still on-screen,
    // while the cover itself is mostly above the window.
    val nodeBounds =
      composeTestRule.onNodeWithTag("library_gallery_book_1").fetchSemanticsNode().boundsInWindow
    composeTestRule.onNodeWithTag("library_gallery_book_1").performTouchInput {
      click(Offset(center.x, center.y * 1.8f))
    }
    composeTestRule.runOnIdle {
      assertEquals(
        "normal=$normalOpens shared=$sharedOpens node=$nodeBounds bounds=$sharedBounds",
        1,
        normalOpens,
      )
      assertEquals(0, sharedOpens)
    }
  }

  @Test
  fun listAndSpineKeepNormalOpeningWithoutSharedTransition() {
    var normalOpens = mutableListOf<Long>()
    var sharedOpens = 0
    setLibrary(
      viewMode = LibraryViewMode.LIST,
      reduceMotion = true,
      onOpenBook = { normalOpens.add(it) },
      onOpenGalleryBook = { _, _, _, _, _ -> sharedOpens++ },
      onOpenGridBook = { _, _, _, _, _ -> sharedOpens++ },
    )
    composeTestRule.onNodeWithTag("library_list_book_1").performClick()
    composeTestRule.runOnIdle {
      assertEquals(listOf(1L), normalOpens)
      assertEquals(0, sharedOpens)
    }
  }

  @Test
  fun spineKeepsNaturalPopOpeningWithoutSharedTransition() {
    var normalOpens = mutableListOf<Long>()
    var sharedOpens = 0
    setLibrary(
      viewMode = LibraryViewMode.SHELF,
      reduceMotion = true,
      onOpenBook = { normalOpens.add(it) },
      onOpenGalleryBook = { _, _, _, _, _ -> sharedOpens++ },
      onOpenGridBook = { _, _, _, _, _ -> sharedOpens++ },
    )
    composeTestRule.onNodeWithTag("library_shelf_book_1").performClick()
    composeTestRule.runOnIdle {
      assertEquals(listOf(1L), normalOpens)
      assertEquals(0, sharedOpens)
    }
  }
}
