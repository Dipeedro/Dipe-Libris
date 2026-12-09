package com.example.feature.dev.allo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.ResourceFont
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import com.example.BuildConfig
import com.example.R
import com.example.core.data.local.preferences.UserPreferences
import com.example.core.designsystem.AlloFontFamily
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.InterFontFamily
import com.example.core.designsystem.JetBrainsMonoFontFamily
import com.example.core.designsystem.LibronFontFamily
import com.example.core.designsystem.WindowWidthClass
import com.example.core.designsystem.buildClassicEditorialTypographyBundle
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import com.example.feature.settings.SettingsScreen
import com.example.navigation.AlloTypographyLabRoute
import com.example.navigation.TopLevelDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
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
class AlloTypographyLabTest {

  @get:Rule val composeTestRule = createComposeRule()

  private fun ptContext(): Context =
    LocaleManager.createLocalizedContext(
      ApplicationProvider.getApplicationContext(),
      AppLanguage.PORTUGUESE_BR,
    )

  private fun SemanticsNodeInteraction.resolvedStyle(): TextStyle {
    val results = mutableListOf<TextLayoutResult>()
    val action = fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
    action.action?.invoke(results)
    assertTrue("Expected TextLayoutResult on semantics node", results.isNotEmpty())
    return results.first().layoutInput.style
  }

  private fun assertUsesAlloResourceFont(family: FontFamily?) {
    val listFamily = family as? FontListFontFamily
    assertNotNull("Expected FontListFontFamily for Allo UI slot, got $family", listFamily)
    val resourceFonts = listFamily!!.fonts.filterIsInstance<ResourceFont>()
    assertTrue("Expected ResourceFont entries in Allo family", resourceFonts.isNotEmpty())
    assertTrue(
      "Expected all font entries to reference R.font.allo_variable",
      resourceFonts.all { it.resId == R.font.allo_variable },
    )
    assertNotEquals(InterFontFamily, family)
    assertNotEquals(LibronFontFamily, family)
  }

  private fun captureViewBitmap(rootView: View): Bitmap {
    composeTestRule.waitForIdle()
    val w = rootView.width
    val h = rootView.height
    assertTrue("Root view dimensions must be positive ($w x $h)", w > 0 && h > 0)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    rootView.draw(canvas)
    return bmp
  }

  private fun countDifferentPixels(a: Bitmap, b: Bitmap): Int {
    val width = minOf(a.width, b.width)
    val height = minOf(a.height, b.height)
    var diff = 0
    for (y in 0 until height) {
      for (x in 0 until width) {
        if (a.getPixel(x, y) != b.getPixel(x, y)) diff++
      }
    }
    return diff
  }

  @Test
  fun variableFontCapabilitiesAndApi24FallbackReportCleanly() {
    val api36Report = AlloVariableFontCapabilities.currentReport(sdkInt = Build.VERSION_CODES.O)
    assertTrue(api36Report.supportsVariableAxes)
    assertTrue(api36Report.supportedAxesDescription.contains("FontVariation"))

    val api24Report = AlloVariableFontCapabilities.currentReport(sdkInt = Build.VERSION_CODES.N)
    assertFalse(api24Report.supportsVariableAxes)
    assertTrue(api24Report.fallbackExplanation.contains("minSdk"))
    assertTrue(api24Report.fallbackExplanation.contains("24"))

    val exactApi36 =
      buildExactAlloFontFamily(
        weight = 650,
        opticalSize = 24f,
        roundness = 85f,
        sdkInt = 36,
      )
    val axisMap36 = AlloVariableFontCapabilities.inspectAxisSettings(exactApi36)
    assertEquals(650f, axisMap36["wght"] ?: -1f, 0.01f)
    assertEquals(24f, axisMap36["opsz"] ?: -1f, 0.01f)
    assertEquals(85f, axisMap36["ROND"] ?: -1f, 0.01f)

    // API 24 fallback must build cleanly without dynamic FontVariation settings
    val exactApi24 =
      buildExactAlloFontFamily(
        weight = 650,
        opticalSize = 24f,
        roundness = 85f,
        sdkInt = 24,
      )
    val axisMap24 = AlloVariableFontCapabilities.inspectAxisSettings(exactApi24)
    assertTrue("API 24 fallback should omit FontVariation settings", axisMap24.isEmpty())

    val uiRoleApi24 =
      buildAlloUiRoleFontFamily(
        config = AlloAxisConfig(weight = 520, opticalSize = 18f, roundness = 75f),
        sdkInt = 24,
      ) as FontListFontFamily
    assertEquals(9, uiRoleApi24.fonts.size)
  }

  @Test
  fun empiricalVariableAxesProduceVisuallyDistinctRasterizedPixelsForWghtOpszAndRond() {
    var rootView: View? = null
    val familyState =
      androidx.compose.runtime.mutableStateOf(
        buildExactAlloFontFamily(weight = 100, opticalSize = 14f, roundness = 50f, sdkInt = 36)
      )
    val weightState = androidx.compose.runtime.mutableStateOf(FontWeight(100))

    composeTestRule.setContent {
      rootView = LocalView.current.rootView
      Box(modifier = Modifier.background(Color.White).padding(24.dp)) {
        Text(
          text = "AaBbGg 0123456789",
          style =
            TextStyle(
              fontFamily = familyState.value,
              fontWeight = weightState.value,
              fontSize = 36.sp,
              color = Color.Black,
            ),
        )
      }
    }

    val view = rootView!!
    val bmpWght100 = captureViewBitmap(view)

    // 1. Compare wght=100 vs wght=900
    composeTestRule.runOnIdle {
      familyState.value =
        buildExactAlloFontFamily(weight = 900, opticalSize = 14f, roundness = 50f, sdkInt = 36)
      weightState.value = FontWeight(900)
    }
    val bmpWght900 = captureViewBitmap(view)
    val wghtDiff = countDifferentPixels(bmpWght100, bmpWght900)
    assertTrue("Expected wght 100 vs 900 to differ visually (diffPixels=$wghtDiff)", wghtDiff > 100)

    // 2. Compare ROND=0 vs ROND=100 at fixed weight=700, opsz=14
    composeTestRule.runOnIdle {
      familyState.value =
        buildExactAlloFontFamily(weight = 700, opticalSize = 14f, roundness = 0f, sdkInt = 36)
      weightState.value = FontWeight(700)
    }
    val bmpRond0 = captureViewBitmap(view)

    composeTestRule.runOnIdle {
      familyState.value =
        buildExactAlloFontFamily(weight = 700, opticalSize = 14f, roundness = 100f, sdkInt = 36)
    }
    val bmpRond100 = captureViewBitmap(view)
    val rondDiff = countDifferentPixels(bmpRond0, bmpRond100)
    assertTrue("Expected ROND 0 vs 100 to differ visually (diffPixels=$rondDiff)", rondDiff > 25)

    // 3. Compare opsz=9 vs opsz=32 at fixed weight=400, ROND=50
    composeTestRule.runOnIdle {
      familyState.value =
        buildExactAlloFontFamily(weight = 400, opticalSize = 9f, roundness = 50f, sdkInt = 36)
      weightState.value = FontWeight(400)
    }
    val bmpOpsz9 = captureViewBitmap(view)

    composeTestRule.runOnIdle {
      familyState.value =
        buildExactAlloFontFamily(weight = 400, opticalSize = 32f, roundness = 50f, sdkInt = 36)
    }
    val bmpOpsz32 = captureViewBitmap(view)
    val opszDiff = countDifferentPixels(bmpOpsz9, bmpOpsz32)
    assertTrue("Expected opsz 9 vs 32 to differ visually (diffPixels=$opszDiff)", opszDiff > 20)

    bmpWght100.recycle()
    bmpWght900.recycle()
    bmpRond0.recycle()
    bmpRond100.recycle()
    bmpOpsz9.recycle()
    bmpOpsz32.recycle()
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h915dp-port-xxhdpi")
  fun studioControlsUpdateAxesIndependentlyForSlotsAAndBAndResetCleanly() {
    val localized = ptContext()
    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides localized,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        AlloTypographyLabScreen(initialThemeMode = AppThemeMode.PAPER, onNavigateBack = {})
      }
    }

    composeTestRule.onNodeWithTag("allo_typography_lab_root").assertIsDisplayed()
    composeTestRule.onNodeWithTag("allo_dock_summary").assertTextEquals("wght 400 · opsz 14 · ROND 50")

    // Apply preset on Slot A and verify diagnostic reflects exact FontVariation axes
    composeTestRule.onNodeWithTag("allo_preset_display_smooth").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("allo_dock_summary").performScrollTo().assertTextEquals("wght 600 · opsz 32 · ROND 70")
    composeTestRule
      .onNodeWithTag("allo_lab_list")
      .performScrollToNode(hasTestTag("allo_tab_studio"))
    composeTestRule
      .onNodeWithTag("allo_studio_applied_axes_diagnostic")
      .performScrollTo()
      .assertIsDisplayed()

    // Scroll back up to dock and switch to Slot B: Slot B keeps its own independent defaults
    composeTestRule
      .onNodeWithTag("allo_lab_list")
      .performScrollToNode(hasTestTag("allo_variable_dock"))
    composeTestRule.onNodeWithTag("allo_slot_toggle_b").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("allo_dock_summary").performScrollTo().assertTextEquals("wght 460 · opsz 14 · ROND 85")

    // Reset Slot B back to Allo default (400 / 14 / 50)
    composeTestRule.onNodeWithTag("allo_reset_defaults_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("allo_dock_summary").performScrollTo().assertTextEquals("wght 400 · opsz 14 · ROND 50")

    // Apply crisp_editorial on Slot B, copy Slot B -> Slot A, and confirm Slot A matches
    composeTestRule.onNodeWithTag("allo_preset_crisp_editorial").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("allo_dock_summary").performScrollTo().assertTextEquals("wght 400 · opsz 14 · ROND 0")
    composeTestRule.onNodeWithTag("allo_copy_slot_button").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("allo_slot_toggle_a").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("allo_dock_summary").performScrollTo().assertTextEquals("wght 400 · opsz 14 · ROND 0")
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w1280dp-h800dp-land-xhdpi")
  fun controlledComparisonPreservesLibronAndMonoWhileSwitchingOnlyInterToAllo() {
    val localized = ptContext()
    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides localized,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        AlloTypographyLabScreen(initialThemeMode = AppThemeMode.PAPER, onNavigateBack = {})
      }
    }

    composeTestRule.onNodeWithTag("allo_lab_tab_compare").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("allo_dock_expand_toggle").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("allo_lab_list").performScrollToNode(hasTestTag("allo_tab_compare"))
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("compare_inter_libron_title").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("compare_allo_libron_title").performScrollTo().assertIsDisplayed()

    // Libron & JetBrains Mono MUST stay identical in both Mode A and Mode B
    assertEquals(
      LibronFontFamily,
      composeTestRule.onNodeWithTag("compare_inter_libron_title").resolvedStyle().fontFamily,
    )
    assertEquals(
      LibronFontFamily,
      composeTestRule.onNodeWithTag("compare_allo_libron_title").resolvedStyle().fontFamily,
    )
    assertEquals(
      LibronFontFamily,
      composeTestRule.onNodeWithTag("compare_inter_libron_author").resolvedStyle().fontFamily,
    )
    val alloAuthorStyle =
      composeTestRule.onNodeWithTag("compare_allo_libron_author").resolvedStyle()
    assertUsesAlloResourceFont(alloAuthorStyle.fontFamily)
    assertEquals(FontWeight.Normal, alloAuthorStyle.fontWeight)
    assertEquals(androidx.compose.ui.text.font.FontStyle.Normal, alloAuthorStyle.fontStyle)
    assertEquals(
      JetBrainsMonoFontFamily,
      composeTestRule.onNodeWithTag("compare_inter_mono_meta").resolvedStyle().fontFamily,
    )
    assertEquals(
      JetBrainsMonoFontFamily,
      composeTestRule.onNodeWithTag("compare_allo_mono_meta").resolvedStyle().fontFamily,
    )

    // Functional UI tokens MUST be Inter in Mode A and Allo in Mode B, keeping equal nominal font sizes
    val interTitleStyle = composeTestRule.onNodeWithTag("compare_inter_ui_title").resolvedStyle()
    val alloTitleStyle = composeTestRule.onNodeWithTag("compare_allo_ui_title").resolvedStyle()
    assertEquals(InterFontFamily, interTitleStyle.fontFamily)
    assertUsesAlloResourceFont(alloTitleStyle.fontFamily)
    assertEquals(interTitleStyle.fontSize, alloTitleStyle.fontSize)

    val interBodyStyle = composeTestRule.onNodeWithTag("compare_inter_ui_body").resolvedStyle()
    val alloBodyStyle = composeTestRule.onNodeWithTag("compare_allo_ui_body").resolvedStyle()
    assertEquals(InterFontFamily, interBodyStyle.fontFamily)
    assertUsesAlloResourceFont(alloBodyStyle.fontFamily)
    assertEquals(interBodyStyle.fontSize, alloBodyStyle.fontSize)

    val interButtonStyle =
      composeTestRule.onNodeWithTag("compare_inter_button_label", useUnmergedTree = true).resolvedStyle()
    val alloButtonStyle =
      composeTestRule.onNodeWithTag("compare_allo_button_label", useUnmergedTree = true).resolvedStyle()
    assertEquals(InterFontFamily, interButtonStyle.fontFamily)
    assertUsesAlloResourceFont(alloButtonStyle.fontFamily)

    val interPillStyle =
      composeTestRule.onNodeWithTag("compare_inter_pill_selected", useUnmergedTree = true).resolvedStyle()
    val alloPillStyle =
      composeTestRule.onNodeWithTag("compare_allo_pill_selected", useUnmergedTree = true).resolvedStyle()
    assertEquals(InterFontFamily, interPillStyle.fontFamily)
    assertUsesAlloResourceFont(alloPillStyle.fontFamily)
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h915dp-port-xxhdpi")
  fun allSixLabTabsComponentCategoriesScreenPreviewsThemesAndFontScalesRenderCleanly() {
    val localized = ptContext()
    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides localized,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        AlloTypographyLabScreen(initialThemeMode = AppThemeMode.PAPER, onNavigateBack = {})
      }
    }

    // 1. Test all 4 themes
    AppThemeMode.entries.forEach { mode ->
      composeTestRule.onNodeWithTag("allo_lab_theme_${mode.name.lowercase()}").performClick()
      composeTestRule.waitForIdle()
    }
    composeTestRule.onNodeWithTag("allo_lab_theme_paper").performClick()

    // Collapse dock so tab content sits cleanly inside viewport across tab switches
    composeTestRule.onNodeWithTag("allo_dock_expand_toggle").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    // 2. Components Lab categories
    composeTestRule.onNodeWithTag("allo_lab_tab_components").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("allo_lab_list").performScrollToNode(hasTestTag("allo_tab_components"))
    composeTestRule.waitForIdle()
    AlloComponentCategory.entries.forEach { category ->
      composeTestRule
        .onNodeWithTag("allo_comp_cat_${category.name.lowercase()}")
        .performScrollTo()
        .performClick()
      composeTestRule.waitForIdle()
    }
    composeTestRule.onNodeWithTag("allo_comp_toggle_inter").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("allo_comp_toggle_allo").performScrollTo().performClick()

    // 3. Full Screen Previews across all 7 targets
    composeTestRule.onNodeWithTag("allo_lab_list").performScrollToNode(hasTestTag("allo_lab_back_button"))
    composeTestRule.onNodeWithTag("allo_lab_tab_screens").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("allo_lab_list").performScrollToNode(hasTestTag("allo_tab_screens"))
    composeTestRule.waitForIdle()
    AlloScreenPreviewTarget.entries.forEach { target ->
      composeTestRule
        .onNodeWithTag("allo_screen_target_${target.name.lowercase()}")
        .performScrollTo()
        .performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("allo_screen_preview_frame").performScrollTo().assertIsDisplayed()
    }
    composeTestRule.onNodeWithTag("allo_screen_toggle_inter").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("allo_screen_toggle_allo").performScrollTo().performClick()

    // 4. Reading & Accessibility tab + font scale simulation
    composeTestRule.onNodeWithTag("allo_lab_list").performScrollToNode(hasTestTag("allo_lab_back_button"))
    composeTestRule.onNodeWithTag("allo_lab_tab_reading").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("allo_lab_list").performScrollToNode(hasTestTag("allo_tab_reading"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("allo_font_scale_85").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("allo_font_scale_150").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("allo_contrast_report").performScrollTo().assertIsDisplayed()

    // 5. Specimen Gallery tab
    composeTestRule.onNodeWithTag("allo_lab_list").performScrollToNode(hasTestTag("allo_lab_back_button"))
    composeTestRule.onNodeWithTag("allo_lab_tab_specimen").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("allo_lab_list").performScrollToNode(hasTestTag("allo_tab_specimen"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Aa Bb Cc").performScrollTo().assertIsDisplayed()
    composeTestRule
      .onAllNodesWithText("Á À Â Ã É Ê Í Ó Ô Õ Ú Ü Ç", substring = true)
      .onFirst()
      .performScrollTo()
      .assertIsDisplayed()
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w360dp-h780dp-port-xhdpi")
  fun rendersCompactPhoneWithoutOverflowOrCrash() {
    val localized = ptContext()
    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides localized,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        AlloTypographyLabScreen(initialThemeMode = AppThemeMode.SEPIA, onNavigateBack = {})
      }
    }
    composeTestRule.onNodeWithText("COMPACT", substring = true).assertIsDisplayed()
    composeTestRule.onNodeWithTag("allo_lab_tab_compare").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("allo_dock_expand_toggle").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("allo_lab_list").performScrollToNode(hasTestTag("allo_tab_compare"))
    composeTestRule.onNodeWithTag("compare_allo_libron_title").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("compare_allo_ui_body").performScrollTo().assertIsDisplayed()
  }

  @Test
  fun settingsEntryIsDebugOnlyIsolatedAndLeavesProductionClassicEditorialUntouched() {
    assertFalse(TopLevelDestination.entries.any { it.route == AlloTypographyLabRoute })

    val (prodMat, prodExt) = buildClassicEditorialTypographyBundle()
    assertEquals(LibronFontFamily, prodExt.displayFontFamily)
    assertEquals(AlloFontFamily, prodExt.bodyFontFamily)
    assertEquals(LibronFontFamily, prodMat.displayLarge.fontFamily)
    assertEquals(AlloFontFamily, prodMat.bodyLarge.fontFamily)
    assertEquals(JetBrainsMonoFontFamily, prodMat.labelSmall.fontFamily)

    var opened = false
    val localized = ptContext()
    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides localized,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme {
          SettingsScreen(
            preferences = UserPreferences(language = AppLanguage.PORTUGUESE_BR),
            widthClass = WindowWidthClass.COMPACT,
            onSelectLanguage = {},
            onSelectTheme = {},
            onSelectDefaultLibraryView = {},
            onToggleReduceMotion = {},
            onNavigateBack = {},
            onOpenAlloTypographyLab = { opened = true },
          )
        }
      }
    }

    if (BuildConfig.DEBUG) {
      composeTestRule
        .onNodeWithTag("settings_lazy_column")
        .performScrollToNode(hasTestTag("settings_dev_allo_typography_lab"))
      composeTestRule.onNodeWithTag("settings_dev_allo_typography_lab").performClick()
      assertTrue(opened)
    }
  }
}
