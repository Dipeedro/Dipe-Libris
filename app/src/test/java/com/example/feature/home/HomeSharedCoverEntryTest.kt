package com.example.feature.home

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import android.graphics.Bitmap
import android.view.View
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.WindowWidthClass
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.ArchiveSnapshot
import com.example.core.model.BookCopy
import com.example.core.model.CatalogBook
import com.example.core.model.Edition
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
 * Marco 4A: the Home featured cover opens through the shared-element
 * transition only after its entrance cascade settled, with artwork bounds
 * matching the 2:3 Crop contract and the Marco 3.2 material identity
 * already on the flat cover. Before settling, taps open normally.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h915dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeSharedCoverEntryTest {

  @get:Rule val composeTestRule = createComposeRule()

  private fun ptContext(): Context =
    LocaleManager.createLocalizedContext(
      ApplicationProvider.getApplicationContext(),
      AppLanguage.PORTUGUESE_BR,
    )

  private fun featuredBook(): CatalogBook =
    CatalogBook(
      work =
        Work(
          id = 1L,
          title = "Dom Casmurro",
          author = "Machado de Assis",
          status = ReadingStatus.READING,
        ),
      primaryEdition =
        Edition(
          id = 10L,
          workId = 1L,
          totalPages = 320,
          publicationYear = 2021,
          isPrimary = true,
        ),
      primaryCopy = BookCopy(id = 20L, editionId = 10L, currentPage = 144),
      activeSessionId = 100L,
      activeProgressPercent = 45f,
      activeCurrentPage = 144,
      activeTotalPages = 320,
    )

  private var hostView: View? = null

  private fun setHome(
    reduceMotion: Boolean,
    onOpenBook: (Long) -> Unit,
    onOpenFeaturedBook: (CatalogBook, Rect) -> Unit,
  ) {
    val book = featuredBook()
    composeTestRule.setContent {
      val localized = remember { ptContext() }
      CompositionLocalProvider(
        LocalContext provides localized,
        LocalConfiguration provides localized.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(userReduceMotion = reduceMotion) {
          hostView = LocalView.current
          HomeScreen(
            uiState =
              HomeUiState(
                currentlyReading = listOf(book),
                snapshot = ArchiveSnapshot(readingCount = 1),
                isLoading = false,
              ),
            widthClass = WindowWidthClass.COMPACT,
            onOpenBook = onOpenBook,
            onOpenFeaturedBook = onOpenFeaturedBook,
          )
        }
      }
    }
  }

  @Test
  fun settledFeaturedCoverOpensSharedWithArtworkBounds() {
    // Reduce-motion snaps the cascade to settled; the shell still routes
    // reduce-motion to a normal opening, here we pin the Home contract:
    // settled + measured + 2:3 delivers book and artwork bounds.
    var normalOpens = 0
    var sharedBook: CatalogBook? = null
    var sharedBounds: Rect? = null
    setHome(
      reduceMotion = true,
      onOpenBook = { normalOpens++ },
      onOpenFeaturedBook = { book, bounds ->
        sharedBook = book
        sharedBounds = bounds
      },
    )
    composeTestRule.onNodeWithTag("home_featured_book_area").performClick()
    composeTestRule.runOnIdle {
      assertEquals(0, normalOpens)
      assertEquals(1L, sharedBook?.id)
      val bounds = sharedBounds ?: error("shared bounds not delivered")
      assertTrue(bounds.width > 0f && bounds.height > 0f)
      // Artwork only, 2:3 Crop contract, not the whole showcase block.
      assertEquals(2f / 3f, bounds.width / bounds.height, 0.01f)
    }
  }

  @Test
  fun tapDuringCascadeOpensNormallyAndAfterSettlingOpensShared() {
    var normalOpens = 0
    var sharedOpens = 0
    composeTestRule.mainClock.autoAdvance = false
    setHome(
      reduceMotion = false,
      onOpenBook = { normalOpens++ },
      onOpenFeaturedBook = { _, _ -> sharedOpens++ },
    )
    // Cascade still running (cover alpha/translation not at rest): the
    // gate must not capture provisional bounds or start the overlay.
    composeTestRule.onNodeWithTag("home_featured_book_area").performClick()
    composeTestRule.runOnIdle {
      assertEquals(1, normalOpens)
      assertEquals(0, sharedOpens)
    }
    // Let the 320ms cover cascade finish; now the same tap is shared.
    composeTestRule.mainClock.advanceTimeBy(1_000L)
    composeTestRule.onNodeWithTag("home_featured_book_area").performClick()
    composeTestRule.runOnIdle {
      assertEquals(1, normalOpens)
      assertEquals(1, sharedOpens)
    }
  }

  @Test
  fun featuredTypographicCoverCarriesMaterialInRepose() {
    var sharedBounds: Rect? = null
    setHome(
      reduceMotion = true,
      onOpenBook = {},
      onOpenFeaturedBook = { _, bounds -> sharedBounds = bounds },
    )
    // Deliver the exact artwork bounds through the shared-entry contract,
    // then draw the host view manually (captureToImage times out on the
    // Home lazy column under Robolectric; the canonical tests draw too).
    composeTestRule.onNodeWithTag("home_featured_book_area").performClick()
    lateinit var bitmap: Bitmap
    composeTestRule.runOnIdle {
      val view = hostView ?: error("host view not captured")
      val bounds = sharedBounds ?: error("shared bounds not delivered")
      val full =
        Bitmap.createBitmap(
          view.width.coerceAtLeast(1),
          view.height.coerceAtLeast(1),
          Bitmap.Config.ARGB_8888,
        )
      view.draw(android.graphics.Canvas(full))
      // boundsInWindow vs view-local: the host view fills the window in
      // this harness, so window coordinates crop directly.
      val left = bounds.left.toInt().coerceIn(0, full.width - 1)
      val top = bounds.top.toInt().coerceIn(0, full.height - 1)
      val cropW = bounds.width.toInt().coerceIn(1, full.width - left)
      val cropH = bounds.height.toInt().coerceIn(1, full.height - top)
      bitmap = Bitmap.createBitmap(full, left, top, cropW, cropH)
      full.recycle()
    }
    // Sample a cloth patch inside the cover, away from title/author ink:
    // patina + linen weave make it non-flat; a plain cloth ground (the
    // pre-4A Home) would be a single color there.
    val colors = mutableSetOf<Int>()
    val x0 = (bitmap.width * 0.30f).toInt()
    val x1 = (bitmap.width * 0.45f).toInt()
    val y0 = (bitmap.height * 0.06f).toInt()
    val y1 = (bitmap.height * 0.12f).toInt()
    for (y in y0 until y1 step 2) {
      for (x in x0 until x1 step 2) {
        colors.add(bitmap.getPixel(x, y))
      }
    }
    assertTrue(
      "expected patina/weave variation on the featured cover, got ${colors.size} colors",
      colors.size > 8,
    )
  }
}
