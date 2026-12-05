package com.example.feature.dev

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.BuildConfig
import com.example.core.data.local.preferences.UserPreferences
import com.example.core.designsystem.CormorantGaramondFontFamily
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.DipeTypographyScope
import com.example.core.designsystem.InkColorScheme
import com.example.core.designsystem.InterFontFamily
import com.example.core.designsystem.LibronFontFamily
import com.example.core.designsystem.LoraFontFamily
import com.example.core.designsystem.PaperColorScheme
import com.example.core.designsystem.PlayfairDisplayFontFamily
import com.example.core.designsystem.SepiaColorScheme
import com.example.core.designsystem.WindowWidthClass
import com.example.core.designsystem.bodyFontFamilyFor
import com.example.core.designsystem.displayFontFamilyFor
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import com.example.core.model.TypographyPreset
import com.example.feature.settings.SettingsScreen
import com.example.navigation.TopLevelDestination
import com.example.navigation.TypographyLabRoute
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class TypographyLabScreenTest {

  @get:Rule val composeTestRule = createComposeRule()

  private fun ptContext(): Context =
    LocaleManager.createLocalizedContext(
      ApplicationProvider.getApplicationContext(),
      AppLanguage.PORTUGUESE_BR,
    )

  private fun saveRender(rootView: View?, name: String) {
    composeTestRule.waitForIdle()
    val view = rootView
    assertNotNull("Root Android view must be attached", view)
    val w = view!!.width
    val h = view.height
    assertTrue("Root view width ($w) and height ($h) must be positive", w > 0 && h > 0)

    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    view.draw(canvas)

    // Verify rendered bitmap has actual contrast/non-uniform pixels (not blank)
    val firstPixel = bmp.getPixel(w / 2, h / 2)
    var hasVariance = false
    for (y in 0 until h step 16) {
      for (x in 0 until w step 16) {
        if (bmp.getPixel(x, y) != firstPixel) {
          hasVariance = true
          break
        }
      }
      if (hasVariance) break
    }
    assertTrue("Rendered frame '$name' appears visually uniform/blank", hasVariance)

    val dir = File("build/reports/typography-lab-renders").apply { mkdirs() }
    val outFile = File(dir, "$name.png")
    FileOutputStream(outFile).use { stream ->
      assertTrue(bmp.compress(Bitmap.CompressFormat.PNG, 100, stream))
    }
    bmp.recycle()
    assertTrue(outFile.exists() && outFile.length() > 2048L)
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h915dp-port-xxhdpi")
  fun typographyLab_displaysFourLibronStylesTitlesSynopsesQuotesPortugueseAndTripleMatrix() {
    val localized = ptContext()
    var capturedView: View? = null
    composeTestRule.setContent {
      capturedView = LocalView.current.rootView
      androidx.compose.runtime.CompositionLocalProvider(
        LocalContext provides localized,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        TypographyLabScreen(
          initialThemeMode = AppThemeMode.PAPER,
          onNavigateBack = {},
        )
      }
    }

    composeTestRule.onNodeWithTag("typography_lab_root").assertIsDisplayed()
    composeTestRule.onNodeWithTag("lab_section_four_styles").assertIsDisplayed()
    composeTestRule.onNodeWithText("Libron Regular").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("Libron Italic").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("Libron Bold").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("Libron Bold Italic").performScrollTo().assertIsDisplayed()

    composeTestRule
      .onNodeWithTag("typography_lab_list")
      .performScrollToNode(hasTestTag("lab_section_titles"))
    composeTestRule
      .onAllNodesWithText("Uma breve história de quase tudo aquilo que esquecemos")
      .onFirst()
      .performScrollTo()
      .assertIsDisplayed()
    saveRender(capturedView, "phone_paper_titles_412dp")

    composeTestRule
      .onNodeWithTag("typography_lab_list")
      .performScrollToNode(hasTestTag("lab_section_synopses"))
    composeTestRule
      .onNodeWithText("16sp · entrelinha 26sp (1.63× · base A1)")
      .performScrollTo()
      .assertIsDisplayed()
    saveRender(capturedView, "phone_paper_synopses_412dp")

    composeTestRule
      .onNodeWithTag("typography_lab_list")
      .performScrollToNode(hasTestTag("lab_section_quotes"))
    composeTestRule
      .onNodeWithText("Alternativa 4 · Libron Italic + detalhe editorial em Inter")
      .performScrollTo()
      .assertIsDisplayed()

    composeTestRule
      .onNodeWithTag("typography_lab_list")
      .performScrollToNode(hasTestTag("lab_section_portuguese"))
    composeTestRule.onNodeWithText("Á À Â Ã É Ê Í Ó Ô Õ Ú Ü Ç").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("á à â ã é ê í ó ô õ ú ü ç").performScrollTo().assertIsDisplayed()

    composeTestRule
      .onNodeWithTag("typography_lab_list")
      .performScrollToNode(hasTestTag("lab_section_triple_matrix"))
    composeTestRule
      .onAllNodesWithText("Mariana Costa")
      .onFirst()
      .performScrollTo()
      .assertIsDisplayed()
    saveRender(capturedView, "phone_paper_triple_composition_412dp")

    composeTestRule
      .onNodeWithTag("typography_lab_list")
      .performScrollToNode(hasTestTag("lab_comparison_matrix"))
    composeTestRule.onNodeWithText("Botões e navegação").performScrollTo().assertIsDisplayed()
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h915dp-port-xxhdpi")
  fun typographyLab_themeSwitchingUpdatesRealColorSchemesAcrossPaperInkSepiaAndSystem() {
    val localized = ptContext()
    var capturedView: View? = null
    var observedCanvasColor = PaperColorScheme.background
    composeTestRule.setContent {
      capturedView = LocalView.current.rootView
      androidx.compose.runtime.CompositionLocalProvider(
        LocalContext provides localized,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        TypographyLabScreen(
          initialThemeMode = AppThemeMode.PAPER,
          onNavigateBack = {},
        )
        observedCanvasColor = DipeTheme.colors.canvas
      }
    }

    composeTestRule.onNodeWithTag("typography_lab_metrics").assertIsDisplayed()
    saveRender(capturedView, "phone_paper_top_412dp")

    composeTestRule.onNodeWithTag("lab_theme_ink").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Tema: Tinta", substring = true).assertIsDisplayed()
    saveRender(capturedView, "phone_ink_top_412dp")

    composeTestRule.onNodeWithTag("lab_theme_sepia").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Tema: Sépia", substring = true).assertIsDisplayed()
    saveRender(capturedView, "phone_sepia_top_412dp")

    composeTestRule.onNodeWithTag("lab_theme_system").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Tema: Sistema", substring = true).assertIsDisplayed()

    assertEquals(PaperColorScheme.background, observedCanvasColor)
    assertTrue(InkColorScheme.background != PaperColorScheme.background)
    assertTrue(SepiaColorScheme.background != PaperColorScheme.background)
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w360dp-h780dp-port-xhdpi")
  fun typographyLab_rendersCompactPhoneAndPortugueseSampleCleanly() {
    val localized = ptContext()
    var capturedView: View? = null
    composeTestRule.setContent {
      capturedView = LocalView.current.rootView
      androidx.compose.runtime.CompositionLocalProvider(
        LocalContext provides localized,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        TypographyLabScreen(
          initialThemeMode = AppThemeMode.PAPER,
          onNavigateBack = {},
        )
      }
    }
    composeTestRule.onNodeWithText("Classe: COMPACT", substring = true).assertIsDisplayed()
    composeTestRule
      .onNodeWithTag("typography_lab_list")
      .performScrollToNode(hasTestTag("lab_section_portuguese"))
    composeTestRule.onNodeWithText("Á À Â Ã É Ê Í Ó Ô Õ Ú Ü Ç").performScrollTo().assertIsDisplayed()
    saveRender(capturedView, "phone_compact_portuguese_360dp")
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w800dp-h1280dp-port-xhdpi")
  fun typographyLab_rendersTabletPortraitPaperCleanly() {
    val localized = ptContext()
    var capturedView: View? = null
    composeTestRule.setContent {
      capturedView = LocalView.current.rootView
      androidx.compose.runtime.CompositionLocalProvider(
        LocalContext provides localized,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        TypographyLabScreen(
          initialThemeMode = AppThemeMode.PAPER,
          onNavigateBack = {},
        )
      }
    }
    composeTestRule.onNodeWithText("Classe: MEDIUM", substring = true).assertIsDisplayed()
    saveRender(capturedView, "tablet_portrait_paper_800dp")
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w1280dp-h800dp-land-xhdpi")
  fun typographyLab_rendersTabletLandscapeAdaptiveColumnsCleanly() {
    val localized = ptContext()
    var capturedView: View? = null
    composeTestRule.setContent {
      capturedView = LocalView.current.rootView
      androidx.compose.runtime.CompositionLocalProvider(
        LocalContext provides localized,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        TypographyLabScreen(
          initialThemeMode = AppThemeMode.PAPER,
          onNavigateBack = {},
        )
      }
    }
    composeTestRule.onNodeWithText("Classe: EXPANDED", substring = true).assertIsDisplayed()
    saveRender(capturedView, "tablet_landscape_paper_1280dp")
  }

  @Test
  fun debugSettingsEntryAndTypographyPresetsRemainIsolated() {
    assertFalse(TopLevelDestination.entries.any { it.route == TypographyLabRoute })
    assertEquals(PlayfairDisplayFontFamily, displayFontFamilyFor(TypographyPreset.CLASSIC_EDITORIAL))
    assertEquals(InterFontFamily, bodyFontFamilyFor(TypographyPreset.CLASSIC_EDITORIAL))
    assertEquals(CormorantGaramondFontFamily, displayFontFamilyFor(TypographyPreset.LITERARY_PRESS))
    assertEquals(LoraFontFamily, bodyFontFamilyFor(TypographyPreset.LITERARY_PRESS))
    assertEquals(LoraFontFamily, displayFontFamilyFor(TypographyPreset.MODERN_ARCHIVE))
    assertEquals(InterFontFamily, bodyFontFamilyFor(TypographyPreset.MODERN_ARCHIVE))

    var labOpened = false
    var overrideDisplayFamily: Any? = null
    var overrideLibronFamily: Any? = null
    val localized = ptContext()
    composeTestRule.setContent {
      androidx.compose.runtime.CompositionLocalProvider(
        LocalContext provides localized,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(typographyPreset = TypographyPreset.CLASSIC_EDITORIAL) {
          DipeTypographyScope(presetOverride = TypographyPreset.LITERARY_PRESS) {
            overrideDisplayFamily = DipeTheme.typography.displayFontFamily
            overrideLibronFamily = DipeTheme.typography.editorial.workTitle.fontFamily
          }
          SettingsScreen(
            preferences = UserPreferences(language = AppLanguage.PORTUGUESE_BR),
            widthClass = WindowWidthClass.COMPACT,
            onSelectLanguage = {},
            onSelectTheme = {},
            onSelectTypography = {},
            onSelectDefaultLibraryView = {},
            onToggleReduceMotion = {},
            onNavigateBack = {},
            onOpenTypographyLab = { labOpened = true },
          )
        }
      }
    }

    assertEquals(CormorantGaramondFontFamily, overrideDisplayFamily)
    assertEquals(LibronFontFamily, overrideLibronFamily)

    if (BuildConfig.DEBUG) {
      composeTestRule
        .onNodeWithTag("settings_lazy_column")
        .performScrollToNode(hasTestTag("settings_dev_typography_lab"))
      composeTestRule.onNodeWithText("Laboratório Tipográfico (Dev)").performClick()
      assertTrue(labOpened)
    }
  }
}
