package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.WindowWidthClass
import com.example.core.localization.LocalAppLanguage
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import com.example.feature.home.HomeScreen
import com.example.feature.home.HomeUiState
import com.example.feature.library.BookSearchScreen
import com.example.feature.library.BookSearchUiState
import com.example.feature.library.LibraryScreen
import com.example.feature.library.LibraryUiState
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HandPaintedIllustrationIntegrationTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val context: Context
    get() = ApplicationProvider.getApplicationContext()

  @Test
  fun illustrationAssets_areHighResTransparentPngsWithCenteredArtworkAndClearAlphaMargins() {
    val expected =
      listOf(
        Triple(R.drawable.ill_catalogue_book, 910, 852),
        Triple(R.drawable.ill_book_search, 816, 874),
        Triple(R.drawable.ill_empty_library, 844, 906),
      )

    expected.forEach { (resId, expectedW, expectedH) ->
      val opts =
        BitmapFactory.Options().apply {
          inScaled = false
          inPreferredConfig = Bitmap.Config.ARGB_8888
        }
      val androidBmp = BitmapFactory.decodeResource(context.resources, resId, opts)
      try {
        assertEquals(expectedW, androidBmp.width)
        assertEquals(expectedH, androidBmp.height)
      } finally {
        androidBmp.recycle()
      }

      val pngBytes = context.resources.openRawResource(resId).use { it.readBytes() }
      assertEquals(0x89.toByte(), pngBytes[0])
      assertEquals('P'.code.toByte(), pngBytes[1])
      assertEquals('N'.code.toByte(), pngBytes[2])
      assertEquals('G'.code.toByte(), pngBytes[3])

      val ihdr = ByteBuffer.wrap(pngBytes, 16, 10)
      val width = ihdr.int
      val height = ihdr.int
      val bitDepth = ihdr.get().toInt() and 0xFF
      val colorType = ihdr.get().toInt() and 0xFF
      assertEquals(expectedW, width)
      assertEquals(expectedH, height)
      assertEquals(8, bitDepth)
      assertEquals("Expected RGBA PNG colorType=6 for $resId", 6, colorType)

      val bufferedImage = ImageIO.read(ByteArrayInputStream(pngBytes))
      assertTrue("Expected alpha raster on $resId", bufferedImage.colorModel.hasAlpha())

      val corners =
        listOf(
          0 to 0,
          width - 1 to 0,
          0 to height - 1,
          width - 1 to height - 1,
        )
      corners.forEach { (x, y) ->
        val alpha = (bufferedImage.getRGB(x, y) ushr 24) and 0xFF
        assertEquals("Expected transparent corner ($x,$y) for $resId", 0, alpha)
      }

      var semiTransparentCount = 0
      var opaqueCount = 0
      for (y in 0 until height step 2) {
        for (x in 0 until width step 2) {
          val a = (bufferedImage.getRGB(x, y) ushr 24) and 0xFF
          if (a in 1..254) semiTransparentCount++
          if (a == 255) opaqueCount++
        }
      }
      assertTrue("Expected feathered semi-transparent edge pixels on $resId", semiTransparentCount > 100)
      assertTrue("Expected opaque interior artwork pixels on $resId", opaqueCount > 10_000)
    }
  }

  @Test
  @Config(qualifiers = "w411dp-h891dp-port")
  fun catalogueCard_portraitPaper_displaysIllustrationCopyAndAction() {
    assertCatalogueCard(
      widthClass = WindowWidthClass.COMPACT,
      themeMode = AppThemeMode.PAPER,
      minIllustrationSize = 96.dp,
      viewportWidth = 411.dp,
    )
  }

  @Test
  @Config(qualifiers = "w840dp-h390dp-land")
  fun catalogueCard_landscapeSepia_displaysIllustrationCopyAndAction() {
    assertCatalogueCard(
      widthClass = WindowWidthClass.MEDIUM,
      themeMode = AppThemeMode.SEPIA,
      minIllustrationSize = 108.dp,
      viewportWidth = 840.dp,
    )
  }

  @Test
  @Config(qualifiers = "w1024dp-h768dp-land")
  fun catalogueCard_tabletInk_displaysIllustrationCopyAndAction() {
    assertCatalogueCard(
      widthClass = WindowWidthClass.EXPANDED,
      themeMode = AppThemeMode.INK,
      minIllustrationSize = 108.dp,
      viewportWidth = 1024.dp,
    )
  }

  @Test
  @Config(qualifiers = "w411dp-h891dp-port")
  fun searchCard_portraitPaper_displaysIllustrationCopyAndAction() {
    assertSearchCard(
      widthClass = WindowWidthClass.COMPACT,
      themeMode = AppThemeMode.PAPER,
      minIllustrationSize = 96.dp,
      viewportWidth = 411.dp,
    )
  }

  @Test
  @Config(qualifiers = "w840dp-h390dp-land")
  fun searchCard_landscapeSepia_displaysIllustrationCopyAndAction() {
    assertSearchCard(
      widthClass = WindowWidthClass.MEDIUM,
      themeMode = AppThemeMode.SEPIA,
      minIllustrationSize = 108.dp,
      viewportWidth = 840.dp,
    )
  }

  @Test
  @Config(qualifiers = "w1024dp-h768dp-land")
  fun searchCard_tabletInk_displaysIllustrationCopyAndAction() {
    assertSearchCard(
      widthClass = WindowWidthClass.EXPANDED,
      themeMode = AppThemeMode.INK,
      minIllustrationSize = 108.dp,
      viewportWidth = 1024.dp,
    )
  }

  @Test
  @Config(qualifiers = "w411dp-h891dp-port")
  fun homeEmptyState_portraitPaper_displaysProminentBookshelfIllustrationAndActions() {
    assertHomeEmptyState(
      widthClass = WindowWidthClass.COMPACT,
      themeMode = AppThemeMode.PAPER,
      minIllustrationSize = 148.dp,
      viewportWidth = 411.dp,
      viewportHeight = 891.dp,
    )
  }

  @Test
  @Config(qualifiers = "w840dp-h390dp-land")
  fun homeEmptyState_landscapeSepia_displaysProminentBookshelfIllustrationAndActions() {
    assertHomeEmptyState(
      widthClass = WindowWidthClass.MEDIUM,
      themeMode = AppThemeMode.SEPIA,
      minIllustrationSize = 140.dp,
      viewportWidth = 840.dp,
      viewportHeight = 390.dp,
    )
  }

  @Test
  @Config(qualifiers = "w1024dp-h768dp-land")
  fun homeEmptyState_tabletInk_displaysProminentBookshelfIllustrationAndActions() {
    assertHomeEmptyState(
      widthClass = WindowWidthClass.EXPANDED,
      themeMode = AppThemeMode.INK,
      minIllustrationSize = 200.dp,
      viewportWidth = 1024.dp,
      viewportHeight = 768.dp,
    )
  }

  private fun assertCatalogueCard(
    widthClass: WindowWidthClass,
    themeMode: AppThemeMode,
    minIllustrationSize: Dp,
    viewportWidth: Dp,
  ) {
    var addClicked = 0
    val expectedTitle = context.getString(R.string.library_empty_title)
    val expectedBody = context.getString(R.string.library_empty_body)

    composeTestRule.setContent {
      CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ENGLISH) {
        DipeLibrisTheme(themeMode = themeMode, userReduceMotion = true) {
          LibraryScreen(
            uiState = LibraryUiState(totalCatalogCount = 0, books = emptyList()),
            widthClass = widthClass,
            onSearchChange = {},
            onStatusFilterChange = {},
            onSortOrderChange = {},
            onViewModeChange = {},
            onOpenAddBook = { addClicked++ },
            onOpenBook = {},
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("library_empty_catalogue_illustration").performScrollTo().assertIsDisplayed()
    val bounds =
      composeTestRule.onNodeWithTag("library_empty_catalogue_illustration").getUnclippedBoundsInRoot()
    assertTrue("Catalogue width ${bounds.width} < $minIllustrationSize", bounds.width >= minIllustrationSize)
    assertTrue("Catalogue height ${bounds.height} < $minIllustrationSize", bounds.height >= minIllustrationSize)
    assertTrue("Catalogue overflows right edge: ${bounds.right} > $viewportWidth", bounds.right <= viewportWidth)

    composeTestRule.onNodeWithText(expectedTitle).performScrollTo().assertIsDisplayed()
    composeTestRule.onAllNodesWithText(expectedBody).onFirst().assertIsDisplayed()
    composeTestRule.onNodeWithTag("library_empty_add_button").performScrollTo().assertIsDisplayed().performClick()
    assertEquals(1, addClicked)
  }

  private fun assertSearchCard(
    widthClass: WindowWidthClass,
    themeMode: AppThemeMode,
    minIllustrationSize: Dp,
    viewportWidth: Dp,
  ) {
    var manualClicked = 0
    val expectedTitle = context.getString(R.string.search_empty_prompt_title)
    val expectedBody = context.getString(R.string.search_empty_prompt_body)

    composeTestRule.setContent {
      CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ENGLISH) {
        DipeLibrisTheme(themeMode = themeMode, userReduceMotion = true) {
          BookSearchScreen(
            uiState = BookSearchUiState(query = "", hasSearched = false),
            widthClass = widthClass,
            onQueryChange = {},
            onSubmitSearch = {},
            onExpandSecondarySources = {},
            onOpenScanner = {},
            onManualCatalog = { manualClicked++ },
            onToggleGroupExpanded = {},
            onLoadMoreEditions = {},
            onSelectEdition = {},
            onOpenExistingBook = {},
            onDismissDuplicate = {},
            onDuplicateAddCopy = { _, _, _ -> },
            onDuplicateAddEdition = { _, _ -> },
            onDuplicateSaveSeparately = {},
            onNavigateBack = {},
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("search_empty_prompt_illustration").assertIsDisplayed()
    val bounds =
      composeTestRule.onNodeWithTag("search_empty_prompt_illustration").getUnclippedBoundsInRoot()
    assertTrue("Search width ${bounds.width} < $minIllustrationSize", bounds.width >= minIllustrationSize)
    assertTrue("Search height ${bounds.height} < $minIllustrationSize", bounds.height >= minIllustrationSize)
    assertTrue("Search overflows right edge: ${bounds.right} > $viewportWidth", bounds.right <= viewportWidth)

    composeTestRule.onNodeWithText(expectedTitle).assertIsDisplayed()
    composeTestRule.onNodeWithText(expectedBody).assertIsDisplayed()
    composeTestRule.onNodeWithTag("search_manual_button").performScrollTo().assertIsDisplayed().performClick()
    assertEquals(1, manualClicked)
  }

  private fun assertHomeEmptyState(
    widthClass: WindowWidthClass,
    themeMode: AppThemeMode,
    minIllustrationSize: Dp,
    viewportWidth: Dp,
    viewportHeight: Dp,
  ) {
    var chooseLibraryClicked = 0
    var catalogBookClicked = 0

    composeTestRule.setContent {
      CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ENGLISH) {
        DipeLibrisTheme(themeMode = themeMode, userReduceMotion = true) {
          HomeScreen(
            uiState = HomeUiState(currentlyReading = emptyList(), isLoading = false),
            widthClass = widthClass,
            onOpenBook = {},
            onChooseFromLibrary = { chooseLibraryClicked++ },
            onCatalogBook = { catalogBookClicked++ },
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("home_empty_stage").assertIsDisplayed()
    composeTestRule.onNodeWithTag("home_empty_illustration").assertIsDisplayed()

    val illBounds = composeTestRule.onNodeWithTag("home_empty_illustration").getUnclippedBoundsInRoot()
    assertTrue(
      "Home illustration (${illBounds.width}) < $minIllustrationSize on $widthClass",
      illBounds.width >= minIllustrationSize,
    )
    assertTrue(
      "Home illustration exceeds viewport height (${illBounds.bottom} > $viewportHeight) on $widthClass",
      illBounds.bottom <= viewportHeight,
    )
    assertTrue(
      "Home illustration exceeds viewport width (${illBounds.right} > $viewportWidth) on $widthClass",
      illBounds.right <= viewportWidth,
    )

    composeTestRule
      .onNodeWithTag("home_empty_choose_library_button")
      .assertIsDisplayed()
      .performClick()
    composeTestRule
      .onNodeWithTag("home_empty_catalog_book_button")
      .assertIsDisplayed()
      .performClick()

    assertEquals(1, chooseLibraryClicked)
    assertEquals(1, catalogBookClicked)
  }
}
