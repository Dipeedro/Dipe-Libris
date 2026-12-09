package com.example.navigation

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.EndSquircleShape
import com.example.core.designsystem.InkColorScheme
import com.example.core.designsystem.PaperColorScheme
import com.example.core.designsystem.SepiaColorScheme
import com.example.core.designsystem.resolveColorScheme
import com.example.core.designsystem.resolveSemanticColors
import com.example.core.designsystem.wcagContrastRatio
import com.example.core.di.DefaultAppContainer
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class DipeNavigationShellAdaptiveTest {

  @get:Rule val composeTestRule = createComposeRule()

  private fun ptContext(): Context =
    LocaleManager.createLocalizedContext(
      ApplicationProvider.getApplicationContext(),
      AppLanguage.PORTUGUESE_BR,
    )

  private fun captureRootBitmap(rootView: View?): Bitmap {
    composeTestRule.waitForIdle()
    val view = rootView!!
    val w = view.width
    val h = view.height
    assertTrue("View dimensions must be positive ($w x $h)", w > 0 && h > 0)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    view.draw(Canvas(bmp))

    val center = bmp.getPixel(w / 2, h / 2)
    var hasVariance = false
    for (y in 0 until h step 16) {
      for (x in 0 until w step 16) {
        if (bmp.getPixel(x, y) != center) {
          hasVariance = true
          break
        }
      }
      if (hasVariance) break
    }
    assertTrue("Rendered bitmap must not be uniform", hasVariance)
    return bmp
  }

  private fun saveRenderBitmap(bmp: Bitmap, name: String) {
    val dir = File("build/reports/nav-adaptive-renders").apply { mkdirs() }
    val outFile = File(dir, "$name.png")
    FileOutputStream(outFile).use { stream ->
      assertTrue(bmp.compress(Bitmap.CompressFormat.PNG, 100, stream))
    }
    assertTrue(outFile.exists() && outFile.length() > 2048L)
  }

  private fun saveRender(rootView: View?, name: String) {
    val bmp = captureRootBitmap(rootView)
    saveRenderBitmap(bmp, name)
    bmp.recycle()
  }

  private fun assertAllFourRailDestinationsVisibleWithoutClipping(rootHeightDp: Float) {
    listOf("nav_rail_home", "nav_rail_library", "nav_rail_statistics", "nav_rail_profile").forEach { tag ->
      val node = composeTestRule.onNodeWithTag(tag)
      node.assertIsDisplayed()
      val bounds = node.getBoundsInRoot()
      assertTrue("$tag top (${bounds.top}) must be >= 0.dp", bounds.top >= 0.dp)
      assertTrue(
        "$tag bottom (${bounds.bottom}) must be <= $rootHeightDp.dp",
        bounds.bottom.value <= rootHeightDp + 0.5f,
      )
    }
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h915dp-port-xxhdpi")
  fun phonePortrait_usesBottomNavBar() {
    val context = ptContext()
    val container = DefaultAppContainer(context)

    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides context,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
          DipeNavigationShell(container = container)
        }
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodes(hasTestTag("nav_tab_home")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("nav_tab_home").assertIsDisplayed()
    composeTestRule.onNodeWithTag("dipe_navigation_rail").assertDoesNotExist()
    // Bottom bar is icon-only: no visible label texts, >= 48dp touch targets
    listOf("Leitura", "Biblioteca", "Estatísticas", "Perfil").forEach { label ->
      composeTestRule.onNodeWithText(label).assertDoesNotExist()
    }
    listOf("nav_tab_home", "nav_tab_library", "nav_tab_statistics", "nav_tab_profile").forEach { tag ->
      val bounds = composeTestRule.onNodeWithTag(tag).getBoundsInRoot()
      assertTrue("$tag width must be >= 48.dp", (bounds.right - bounds.left).value >= 48f)
      assertTrue("$tag height must be >= 48.dp", (bounds.bottom - bounds.top).value >= 48f)
    }
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w568dp-h320dp-land-mdpi")
  fun phoneCompactLandscape_568x320_usesSideRailWithoutClippingDestinations() {
    val context = ptContext()
    val container = DefaultAppContainer(context)
    var capturedView: View? = null

    composeTestRule.setContent {
      capturedView = LocalView.current.rootView
      CompositionLocalProvider(
        LocalContext provides context,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
          DipeNavigationShell(container = container)
        }
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodes(hasTestTag("dipe_navigation_rail")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("dipe_navigation_rail").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_tab_home").assertDoesNotExist()
    assertAllFourRailDestinationsVisibleWithoutClipping(rootHeightDp = 320f)
    saveRender(capturedView, "phone_compact_landscape_paper_568x320")
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w915dp-h412dp-land-xxhdpi")
  fun phoneLandscape_915x412_usesSideRail() {
    val context = ptContext()
    val container = DefaultAppContainer(context)
    var capturedView: View? = null

    composeTestRule.setContent {
      capturedView = LocalView.current.rootView
      CompositionLocalProvider(
        LocalContext provides context,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
          DipeNavigationShell(container = container)
        }
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodes(hasTestTag("dipe_navigation_rail")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("dipe_navigation_rail").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_tab_home").assertDoesNotExist()
    assertAllFourRailDestinationsVisibleWithoutClipping(rootHeightDp = 412f)
    saveRender(capturedView, "phone_landscape_paper_915x412")
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w800dp-h1280dp-port-xhdpi")
  fun tabletPortrait_usesBottomNavBarAndPreservesMediumWidthClassForScreens() {
    val context = ptContext()
    val container = DefaultAppContainer(context)
    var capturedView: View? = null

    composeTestRule.setContent {
      capturedView = LocalView.current.rootView
      CompositionLocalProvider(
        LocalContext provides context,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
          DipeNavigationShell(container = container)
        }
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodes(hasTestTag("nav_tab_profile")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("nav_tab_home").assertIsDisplayed()
    composeTestRule.onNodeWithTag("dipe_navigation_rail").assertDoesNotExist()
    saveRender(capturedView, "tablet_portrait_paper_800x1280")

    // Navigate to Profile -> Settings and verify Settings still uses MEDIUM non-compact 4-swatch row
    composeTestRule.onNodeWithTag("nav_tab_profile").performClick()
    composeTestRule.waitForIdle()
    composeTestRule
      .onNodeWithTag("profile_lazy_column")
      .performScrollToNode(hasTestTag("profile_settings_button"))
    composeTestRule.onNodeWithTag("profile_settings_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule
      .onNodeWithTag("settings_lazy_column")
      .performScrollToNode(hasTestTag("settings_theme_paper"))

    val paperBounds = composeTestRule.onNodeWithTag("settings_theme_paper").getBoundsInRoot()
    val sepiaBounds = composeTestRule.onNodeWithTag("settings_theme_sepia").getBoundsInRoot()
    assertEquals(
      "Tablet portrait must preserve non-compact widthClass in Settings theme row",
      paperBounds.top.value,
      sepiaBounds.top.value,
      2f,
    )
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w800dp-h1280dp-port-xhdpi")
  fun tabletPortraitBottomBar_rendersTerracottaPixelsAcrossAllFourThemes() {
    val context = ptContext()
    val container = DefaultAppContainer(context)
    var currentTheme by mutableStateOf(AppThemeMode.PAPER)
    var capturedView: View? = null

    composeTestRule.setContent {
      capturedView = LocalView.current.rootView
      CompositionLocalProvider(
        LocalContext provides context,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = currentTheme) {
          DipeNavigationShell(container = container)
        }
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodes(hasTestTag("nav_tab_home")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("dipe_navigation_rail").assertDoesNotExist()

    fun assertBottomTerracottaAndSave(expectedBg: Color, neutralRailBg: Color, renderName: String) {
      composeTestRule.waitForIdle()
      val bmp = captureRootBitmap(capturedView)
      val sampleX = bmp.width / 2
      val sampleY = bmp.height - 6
      val pixel = bmp.getPixel(sampleX, sampleY)
      assertEquals(
        "$renderName bottom bar pixel must match terracotta (${Integer.toHexString(expectedBg.toArgb())})",
        expectedBg.toArgb(),
        pixel,
      )
      assertNotEquals(
        "$renderName bottom bar pixel must not use neutral rail surfaceContainerHigh",
        neutralRailBg.toArgb(),
        pixel,
      )
      saveRenderBitmap(bmp, renderName)
      bmp.recycle()
    }

    assertBottomTerracottaAndSave(
      expectedBg = Color(0xFFA6442E),
      neutralRailBg = PaperColorScheme.surfaceContainerHigh,
      renderName = "tablet_portrait_paper_800x1280",
    )

    currentTheme = AppThemeMode.SEPIA
    assertBottomTerracottaAndSave(
      expectedBg = Color(0xFF9A4426),
      neutralRailBg = SepiaColorScheme.surfaceContainerHigh,
      renderName = "tablet_portrait_sepia_800x1280",
    )

    currentTheme = AppThemeMode.INK
    assertBottomTerracottaAndSave(
      expectedBg = Color(0xFF8C3B26),
      neutralRailBg = InkColorScheme.surfaceContainerHigh,
      renderName = "tablet_portrait_ink_800x1280",
    )

    currentTheme = AppThemeMode.SYSTEM
    assertBottomTerracottaAndSave(
      expectedBg = Color(0xFFA6442E),
      neutralRailBg = PaperColorScheme.surfaceContainerHigh,
      renderName = "tablet_portrait_system_light_800x1280",
    )
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w800dp-h1280dp-port-night-xhdpi")
  fun tabletPortraitBottomBar_systemDarkTheme_rendersInkTerracotta() {
    val context = ptContext()
    val container = DefaultAppContainer(context)
    var capturedView: View? = null

    composeTestRule.setContent {
      capturedView = LocalView.current.rootView
      CompositionLocalProvider(
        LocalContext provides context,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.SYSTEM) {
          DipeNavigationShell(container = container)
        }
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodes(hasTestTag("nav_tab_home")).fetchSemanticsNodes().isNotEmpty()
    }
    val bmp = captureRootBitmap(capturedView)
    val pixel = bmp.getPixel(bmp.width / 2, bmp.height - 6)
    assertEquals(Color(0xFF8C3B26).toArgb(), pixel)
    assertNotEquals(InkColorScheme.surfaceContainerHigh.toArgb(), pixel)
    saveRenderBitmap(bmp, "tablet_portrait_system_dark_800x1280")
    bmp.recycle()
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w1280dp-h800dp-land-xhdpi")
  fun tabletLandscape_usesSymmetricSideRailAcrossThemes() {
    val context = ptContext()
    val container = DefaultAppContainer(context)
    var currentTheme by mutableStateOf(AppThemeMode.PAPER)
    var capturedView: View? = null

    composeTestRule.setContent {
      capturedView = LocalView.current.rootView
      CompositionLocalProvider(
        LocalContext provides context,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = currentTheme) {
          DipeNavigationShell(container = container)
        }
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodes(hasTestTag("dipe_navigation_rail")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("dipe_navigation_rail").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_rail_home").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_tab_home").assertDoesNotExist()
    assertAllFourRailDestinationsVisibleWithoutClipping(rootHeightDp = 800f)
    listOf("Biblioteca", "Estatísticas", "Perfil").forEach { railLabel ->
      composeTestRule.onNodeWithText(railLabel).assertIsDisplayed()
    }

    val railBounds = composeTestRule.onNodeWithTag("dipe_navigation_rail").getBoundsInRoot()
    assertEquals(
      "Side rail top and bottom outer margins must be symmetric",
      railBounds.top.value,
      (800.dp - railBounds.bottom).value,
      1f,
    )

    fun assertSideRailTerracottaAndSave(expectedBg: Color, renderName: String) {
      composeTestRule.waitForIdle()
      val bmp = captureRootBitmap(capturedView)
      val density = context.resources.displayMetrics.density
      val sampleX = (24 * density).toInt()
      val sampleY = (24 * density).toInt()
      val pixel = bmp.getPixel(sampleX, sampleY)
      assertEquals(
        "$renderName side rail pixel must match terracotta (${Integer.toHexString(expectedBg.toArgb())})",
        expectedBg.toArgb(),
        pixel,
      )
      saveRenderBitmap(bmp, renderName)
      bmp.recycle()
    }

    assertSideRailTerracottaAndSave(Color(0xFFA6442E), "tablet_landscape_paper_1280x800")

    currentTheme = AppThemeMode.INK
    composeTestRule.waitForIdle()
    assertSideRailTerracottaAndSave(Color(0xFF8C3B26), "tablet_landscape_ink_1280x800")

    currentTheme = AppThemeMode.SEPIA
    composeTestRule.waitForIdle()
    assertSideRailTerracottaAndSave(Color(0xFF9A4426), "tablet_landscape_sepia_1280x800")
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w1280dp-h800dp-land-mdpi")
  fun sideRail_withAsymmetricSystemInsets_appliesSymmetricOuterVerticalMargin() {
    val context = ptContext()
    val container = DefaultAppContainer(context)

    composeTestRule.setContent {
      val view = LocalView.current
      ViewCompat.setOnApplyWindowInsetsListener(view) { _, _ ->
        WindowInsetsCompat.Builder()
          .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, 32, 0, 0))
          .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 12))
          .build()
      }
      ViewCompat.requestApplyInsets(view)
      CompositionLocalProvider(
        LocalContext provides context,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
          DipeNavigationShell(container = container)
        }
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodes(hasTestTag("dipe_navigation_rail")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.waitForIdle()

    val railBounds = composeTestRule.onNodeWithTag("dipe_navigation_rail").getBoundsInRoot()
    val topMargin = railBounds.top.value
    val bottomMargin = (800.dp - railBounds.bottom).value
    assertEquals("Top and bottom rail margins must be identical", topMargin, bottomMargin, 1f)
    assertAllFourRailDestinationsVisibleWithoutClipping(rootHeightDp = 800f)
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w893dp-h533dp-land-hdpi")
  fun compactTabletLandscape_893x533_usesSideRail() {
    val context = ptContext()
    val container = DefaultAppContainer(context)

    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides context,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
          DipeNavigationShell(container = container)
        }
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodes(hasTestTag("dipe_navigation_rail")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("dipe_navigation_rail").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_tab_home").assertDoesNotExist()
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w632dp-h800dp-port-xhdpi")
  fun verticalSplitScreenOnTablet_632x800_usesBottomNavBar() {
    val context = ptContext()
    val container = DefaultAppContainer(context)

    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides context,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
          DipeNavigationShell(container = container)
        }
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodes(hasTestTag("nav_tab_home")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("nav_tab_home").assertIsDisplayed()
    composeTestRule.onNodeWithTag("dipe_navigation_rail").assertDoesNotExist()
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w420dp-h360dp-land-mdpi")
  fun narrowSplitScreen_below480dpWidth_usesBottomNavBarEvenWhenWiderThanTall() {
    val context = ptContext()
    val container = DefaultAppContainer(context)

    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides context,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
          DipeNavigationShell(container = container)
        }
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodes(hasTestTag("nav_tab_home")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("nav_tab_home").assertIsDisplayed()
    composeTestRule.onNodeWithTag("dipe_navigation_rail").assertDoesNotExist()
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w800dp-h460dp-land-xhdpi")
  fun horizontalSplitScreenOnTablet_800x460_usesSideRail() {
    val context = ptContext()
    val container = DefaultAppContainer(context)

    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides context,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
          DipeNavigationShell(container = container)
        }
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodes(hasTestTag("dipe_navigation_rail")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("dipe_navigation_rail").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_tab_home").assertDoesNotExist()
    assertAllFourRailDestinationsVisibleWithoutClipping(rootHeightDp = 460f)
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w1280dp-h1280dp-xhdpi")
  fun orientationTransition_portraitToLandscapeAndBack_preservesDestinationAndSelection() {
    val context = ptContext()
    val container = DefaultAppContainer(context)
    var isPortrait by mutableStateOf(true)

    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides context,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.SEPIA) {
          Box(
            modifier =
              Modifier.size(
                width = if (isPortrait) 800.dp else 1280.dp,
                height = if (isPortrait) 1280.dp else 800.dp,
              )
          ) {
            DipeNavigationShell(container = container)
          }
        }
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodes(hasTestTag("nav_tab_library")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("nav_tab_library").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("library_add_book_button").assertIsDisplayed()

    // Rotate portrait -> landscape
    isPortrait = false
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodes(hasTestTag("dipe_navigation_rail")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("nav_rail_library").assertIsSelected()
    composeTestRule.onNodeWithTag("library_add_book_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_tab_library").assertDoesNotExist()

    // Rotate landscape -> portrait
    isPortrait = true
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodes(hasTestTag("nav_tab_library")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("nav_tab_library").assertIsSelected()
    composeTestRule.onNodeWithTag("library_add_book_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("dipe_navigation_rail").assertDoesNotExist()
  }

  @Test
  fun endSquircleShape_hasSymmetricTopAndBottomCurvesInLtrAndRtlAcrossCompactAndExpandedHeights() {
    val shape = EndSquircleShape(cornerRadius = 24.dp)
    val density = Density(1f)

    listOf(
      Size(104f, 272f), // compact landscape after symmetric insets
      Size(104f, 412f), // standard phone landscape
      Size(120f, 600f), // medium height
      Size(104f, 760f), // expanded tablet landscape
    ).forEach { size ->
      val ltrOutline = shape.createOutline(size, LayoutDirection.Ltr, density) as Outline.Generic
      val ltrBounds = ltrOutline.path.getBounds()
      assertEquals(0f, ltrBounds.left, 0.01f)
      assertEquals(size.width, ltrBounds.right, 0.01f)
      assertEquals(0f, ltrBounds.top, 0.01f)
      assertEquals(size.height, ltrBounds.bottom, 0.01f)

      val ltrTopCornerMid = androidx.compose.ui.graphics.Path().apply {
        addRect(androidx.compose.ui.geometry.Rect(size.width - 2f, 1f, size.width, 3f))
      }
      val ltrBottomCornerMid = androidx.compose.ui.graphics.Path().apply {
        addRect(androidx.compose.ui.geometry.Rect(size.width - 2f, size.height - 3f, size.width, size.height - 1f))
      }
      assertFalse(
        "LTR TopEnd outer pixel should be clipped by squircle for $size",
        intersects(ltrOutline.path, ltrTopCornerMid),
      )
      assertFalse(
        "LTR BottomEnd outer pixel should be clipped symmetrically by squircle for $size",
        intersects(ltrOutline.path, ltrBottomCornerMid),
      )
      val ltrLeftTop = androidx.compose.ui.graphics.Path().apply {
        addRect(androidx.compose.ui.geometry.Rect(0.5f, 0.5f, 2f, 2f))
      }
      val ltrLeftBottom = androidx.compose.ui.graphics.Path().apply {
        addRect(androidx.compose.ui.geometry.Rect(0.5f, size.height - 2f, 2f, size.height - 0.5f))
      }
      assertTrue("LTR TopStart edge stays flush square for $size", intersects(ltrOutline.path, ltrLeftTop))
      assertTrue("LTR BottomStart edge stays flush square for $size", intersects(ltrOutline.path, ltrLeftBottom))

      val rtlOutline = shape.createOutline(size, LayoutDirection.Rtl, density) as Outline.Generic
      val rtlTopLeftCorner = androidx.compose.ui.graphics.Path().apply {
        addRect(androidx.compose.ui.geometry.Rect(0f, 1f, 2f, 3f))
      }
      val rtlBottomLeftCorner = androidx.compose.ui.graphics.Path().apply {
        addRect(androidx.compose.ui.geometry.Rect(0f, size.height - 3f, 2f, size.height - 1f))
      }
      val rtlRightTop = androidx.compose.ui.graphics.Path().apply {
        addRect(androidx.compose.ui.geometry.Rect(size.width - 2f, 0.5f, size.width - 0.5f, 2f))
      }
      assertFalse("RTL TopStart outer pixel clipped for $size", intersects(rtlOutline.path, rtlTopLeftCorner))
      assertFalse("RTL BottomStart outer pixel clipped for $size", intersects(rtlOutline.path, rtlBottomLeftCorner))
      assertTrue("RTL TopEnd edge stays flush square for $size", intersects(rtlOutline.path, rtlRightTop))
      assertNotEquals(Offset.Zero, Offset(ltrBounds.width, ltrBounds.height))
    }
  }

  @Test
  fun navigationColorsAndContrast_areThemeDerivedAcrossPaperInkSepiaAndSystem() {
    val cases =
      listOf(
        Triple("PAPER", resolveColorScheme(AppThemeMode.PAPER, isSystemDark = false).first, PaperColorScheme),
        Triple("INK", resolveColorScheme(AppThemeMode.INK, isSystemDark = false).first, InkColorScheme),
        Triple("SEPIA", resolveColorScheme(AppThemeMode.SEPIA, isSystemDark = false).first, SepiaColorScheme),
        Triple("SYSTEM_LIGHT", resolveColorScheme(AppThemeMode.SYSTEM, isSystemDark = false).first, PaperColorScheme),
        Triple("SYSTEM_DARK", resolveColorScheme(AppThemeMode.SYSTEM, isSystemDark = true).first, InkColorScheme),
      )

    cases.forEach { (name, scheme, expectedScheme) ->
      assertEquals(expectedScheme, scheme)
      val semantic = resolveSemanticColors(scheme)

      // 1. Semantic token bindings
      assertEquals("$name container", scheme.surfaceContainerHigh, semantic.navBarContainer)
      assertEquals("$name selected icon/indicator", scheme.secondary, semantic.navBarContent)
      assertEquals("$name muted item", scheme.onSurfaceVariant, semantic.navBarContentMuted)

      val compositedPill = semantic.navBarActiveIndicator.compositeOver(semantic.navBarContainer)
      assertNotEquals(
        "$name active rail indicator must visibly differentiate from container",
        semantic.navBarContainer,
        compositedPill,
      )

      // 2. Selected text: MUST meet >= 4.5:1 WCAG AA against both container and rail active pill
      val selectedTextOnBar = wcagContrastRatio(semantic.navBarSelectedLabel, semantic.navBarContainer)
      val selectedTextOnPill = wcagContrastRatio(semantic.navBarSelectedLabel, compositedPill)
      assertTrue(
        "$name selected label on bar contrast ($selectedTextOnBar) must be >= 4.5",
        selectedTextOnBar >= 4.5f,
      )
      assertTrue(
        "$name selected label on rail pill contrast ($selectedTextOnPill) must be >= 4.5",
        selectedTextOnPill >= 4.5f,
      )

      // 3. Selected icon & bottom indicator: MUST maintain terracotta/copper identity and pass >= 3.0:1 UI contrast
      val selectedIconOnBar = wcagContrastRatio(semantic.navBarContent, semantic.navBarContainer)
      val selectedIconOnPill = wcagContrastRatio(semantic.navBarContent, compositedPill)
      assertTrue(
        "$name selected icon/indicator on bar ($selectedIconOnBar) must be >= 3.0",
        selectedIconOnBar >= 3.0f,
      )
      assertTrue(
        "$name selected icon on rail pill ($selectedIconOnPill) must be >= 3.0",
        selectedIconOnPill >= 3.0f,
      )

      // 4. Unselected icon (scheme.onSurfaceVariant >= 3.0:1 UI) & unselected text (navBarMutedLabel >= 4.5:1 WCAG AA)
      val mutedIconOnBar = wcagContrastRatio(semantic.navBarContentMuted, semantic.navBarContainer)
      assertTrue(
        "$name unselected icon contrast ($mutedIconOnBar) must be >= 3.0",
        mutedIconOnBar >= 3.0f,
      )
      val mutedTextOnBar = wcagContrastRatio(semantic.navBarMutedLabel, semantic.navBarContainer)
      assertTrue(
        "$name unselected text contrast ($mutedTextOnBar) must be >= 4.5",
        mutedTextOnBar >= 4.5f,
      )
    }
  }

  @Test
  fun bottomNavColorsAndContrast_restoreOriginalTerracottaAcrossAllFourThemes() {
    data class BottomExpectation(
      val name: String,
      val themeMode: AppThemeMode,
      val isSystemDark: Boolean,
      val expectedContainer: Color,
      val expectedActive: Color,
      val expectedMuted: Color,
    )

    val expected =
      listOf(
        BottomExpectation(
          name = "PAPER",
          themeMode = AppThemeMode.PAPER,
          isSystemDark = false,
          expectedContainer = Color(0xFFA6442E),
          expectedActive = Color(0xFFFAF8F3),
          expectedMuted = Color(0xFFF1E6DF),
        ),
        BottomExpectation(
          name = "SEPIA",
          themeMode = AppThemeMode.SEPIA,
          isSystemDark = false,
          expectedContainer = Color(0xFF9A4426),
          expectedActive = Color(0xFFF3ECDC),
          expectedMuted = Color(0xFFE8DCC8),
        ),
        BottomExpectation(
          name = "INK",
          themeMode = AppThemeMode.INK,
          isSystemDark = false,
          expectedContainer = Color(0xFF8C3B26),
          expectedActive = Color(0xFFFAF8F3),
          expectedMuted = Color(0xFFEBDED4),
        ),
        BottomExpectation(
          name = "SYSTEM_LIGHT",
          themeMode = AppThemeMode.SYSTEM,
          isSystemDark = false,
          expectedContainer = Color(0xFFA6442E),
          expectedActive = Color(0xFFFAF8F3),
          expectedMuted = Color(0xFFF1E6DF),
        ),
        BottomExpectation(
          name = "SYSTEM_DARK",
          themeMode = AppThemeMode.SYSTEM,
          isSystemDark = true,
          expectedContainer = Color(0xFF8C3B26),
          expectedActive = Color(0xFFFAF8F3),
          expectedMuted = Color(0xFFEBDED4),
        ),
      )

    expected.forEach { item ->
      val (scheme, _) = resolveColorScheme(item.themeMode, isSystemDark = item.isSystemDark)
      val semantic = resolveSemanticColors(scheme)

      assertEquals("${item.name} bottomNavContainer", item.expectedContainer, semantic.bottomNavContainer)
      assertEquals("${item.name} bottomNavContent", item.expectedActive, semantic.bottomNavContent)
      assertEquals("${item.name} bottomNavContentMuted", item.expectedMuted, semantic.bottomNavContentMuted)

      // Bottom terracotta bar must keep dark luminance so system navigation bar icons stay light
      assertTrue(
        "${item.name} bottom bar background luminance must be < 0.5",
        semantic.bottomNavContainer.luminance() < 0.5f,
      )

      // Separate WCAG AA checks: text >= 4.5:1, icons & indicator >= 3.0:1
      val activeContrast = wcagContrastRatio(semantic.bottomNavContent, semantic.bottomNavContainer)
      val mutedContrast = wcagContrastRatio(semantic.bottomNavContentMuted, semantic.bottomNavContainer)
      assertTrue("${item.name} active text/icon/indicator contrast ($activeContrast) >= 4.5", activeContrast >= 4.5f)
      assertTrue("${item.name} unselected text contrast ($mutedContrast) >= 4.5", mutedContrast >= 4.5f)
      assertTrue("${item.name} unselected icon contrast ($mutedContrast) >= 3.0", mutedContrast >= 3.0f)

      // Both bottom bar and side rail share the terracotta identity
      assertEquals("${item.name} bottomNavContainer", item.expectedContainer, semantic.bottomNavContainer)
      val copperActivePill = semantic.bottomNavContent.copy(alpha = 0.16f).compositeOver(semantic.bottomNavContainer)
      assertNotEquals("${item.name} active copper pill must differentiate from container", semantic.bottomNavContainer, copperActivePill)
      val activeOnPillContrast = wcagContrastRatio(semantic.bottomNavContent, copperActivePill)
      assertTrue("${item.name} active text on copper pill contrast ($activeOnPillContrast) >= 4.0", activeOnPillContrast >= 4.0f)
    }
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h915dp-port-xxhdpi")
  fun phonePortraitBottomBar_rendersTerracottaAcrossPaperInkAndSepia() {
    val context = ptContext()
    val container = DefaultAppContainer(context)
    var currentTheme by mutableStateOf(AppThemeMode.PAPER)
    var capturedView: View? = null

    composeTestRule.setContent {
      capturedView = LocalView.current.rootView
      CompositionLocalProvider(
        LocalContext provides context,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = currentTheme) {
          DipeNavigationShell(container = container)
        }
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodes(hasTestTag("nav_tab_home")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("nav_tab_home").assertIsDisplayed()
    saveRender(capturedView, "phone_portrait_bottom_paper_412x915")

    currentTheme = AppThemeMode.SEPIA
    composeTestRule.waitForIdle()
    saveRender(capturedView, "phone_portrait_bottom_sepia_412x915")

    currentTheme = AppThemeMode.INK
    composeTestRule.waitForIdle()
    saveRender(capturedView, "phone_portrait_bottom_ink_412x915")
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w1280dp-h800dp-land-xhdpi")
  fun tabletLandscape_headerHasGenerousTopBreathingRoom() {
    val context = ptContext()
    val container = DefaultAppContainer(context)

    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides context,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
          DipeNavigationShell(container = container)
        }
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodes(hasTestTag("home_empty_stage")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.waitForIdle()

    val homeStageBounds = composeTestRule.onNodeWithTag("home_empty_stage").getBoundsInRoot()
    assertTrue(
      "Tablet landscape Home stage (${homeStageBounds.top}) must have generous top breathing room (>= 36.dp)",
      homeStageBounds.top.value >= 36f,
    )

    composeTestRule.onNodeWithTag("nav_rail_library").performClick()
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule
        .onAllNodes(hasText("Biblioteca") and !hasClickAction())
        .fetchSemanticsNodes()
        .isNotEmpty()
    }
    val libraryTitleBounds =
      composeTestRule.onNode(hasText("Biblioteca") and !hasClickAction()).getBoundsInRoot()
    assertTrue(
      "Tablet landscape title Biblioteca (${libraryTitleBounds.top}) must have generous editorial breathing room (>= 36.dp)",
      libraryTitleBounds.top.value >= 36f,
    )
  }

  private fun intersects(
    a: androidx.compose.ui.graphics.Path,
    b: androidx.compose.ui.graphics.Path,
  ): Boolean {
    val result = androidx.compose.ui.graphics.Path()
    result.op(a, b, androidx.compose.ui.graphics.PathOperation.Intersect)
    return !result.getBounds().isEmpty
  }
}
