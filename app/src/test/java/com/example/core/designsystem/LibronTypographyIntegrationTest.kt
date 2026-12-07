package com.example.core.designsystem

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.ResourceFont
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import androidx.test.core.app.ApplicationProvider
import com.example.R
import com.example.core.model.AppThemeMode
import com.example.core.model.TypographyPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LibronTypographyIntegrationTest {

  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun libronStaticFontResourcesResolveCleanly() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val expectedFontRes =
      listOf(
        R.font.libron_regular,
        R.font.libron_italic,
        R.font.libron_bold,
        R.font.libron_bold_italic,
      )

    expectedFontRes.forEach { resId ->
      val typeface = ResourcesCompat.getFont(context, resId)
      assertNotNull("Expected font resource $resId to load", typeface)
    }
  }

  @Test
  fun libronSilOflLicenseResourcePreservesAttributionAndReservedName() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val licenseText =
      context.resources.openRawResource(R.raw.libron_ofl_license).bufferedReader().use {
        it.readText()
      }

    assertTrue(licenseText.contains("SIL OPEN FONT LICENSE Version 1.1"))
    assertTrue(licenseText.contains("Newsreader (c) 2020 The Newsreader Project Authors"))
    assertTrue(licenseText.contains("Readerly (c) 2026 Nico Verbruggen"))
    assertTrue(licenseText.contains("Libron (c) 2026 Nico Verbruggen"))
    assertTrue(licenseText.contains("with Reserved Font Name Libron."))
  }

  @Test
  fun libronFontFamilyMapsStrictlyFourOfficialStaticStyles() {
    val listFamily = LibronFontFamily as FontListFontFamily
    val resourceFonts = listFamily.fonts.filterIsInstance<ResourceFont>()

    assertEquals(4, listFamily.fonts.size)
    assertEquals(4, resourceFonts.size)

    val mappedEntries =
      resourceFonts.map { Triple(it.resId, it.weight, it.style) }.toSet()
    assertEquals(
      setOf(
        Triple(R.font.libron_regular, FontWeight.Normal, FontStyle.Normal),
        Triple(R.font.libron_italic, FontWeight.Normal, FontStyle.Italic),
        Triple(R.font.libron_bold, FontWeight.Bold, FontStyle.Normal),
        Triple(R.font.libron_bold_italic, FontWeight.Bold, FontStyle.Italic),
      ),
      mappedEntries,
    )
  }

  @Test
  fun typographyPresetsUseLibronForClassicEditorialWhileKeepingEditorialStylesIsolated() {
    assertEquals(LibronFontFamily, displayFontFamilyFor(TypographyPreset.CLASSIC_EDITORIAL))
    assertEquals(InterFontFamily, bodyFontFamilyFor(TypographyPreset.CLASSIC_EDITORIAL))

    assertEquals(CormorantGaramondFontFamily, displayFontFamilyFor(TypographyPreset.LITERARY_PRESS))
    assertEquals(LoraFontFamily, bodyFontFamilyFor(TypographyPreset.LITERARY_PRESS))

    assertEquals(LoraFontFamily, displayFontFamilyFor(TypographyPreset.MODERN_ARCHIVE))
    assertEquals(InterFontFamily, bodyFontFamilyFor(TypographyPreset.MODERN_ARCHIVE))

    TypographyPreset.entries.forEach { preset ->
      val (materialTypography, extensions) = buildTypographyBundle(preset)
      assertEquals(displayFontFamilyFor(preset), extensions.displayFontFamily)
      assertEquals(bodyFontFamilyFor(preset), extensions.bodyFontFamily)
      assertEquals(displayFontFamilyFor(preset), materialTypography.displayLarge.fontFamily)
      assertEquals(bodyFontFamilyFor(preset), materialTypography.bodyLarge.fontFamily)

      assertSame(DefaultEditorialReadingStyles, extensions.editorial)
      assertEquals(LibronFontFamily, extensions.editorial.workTitle.fontFamily)
      assertEquals(FontWeight.Normal, extensions.editorial.workTitle.fontWeight)
      assertEquals(FontStyle.Normal, extensions.editorial.workTitle.fontStyle)

      assertEquals(LibronFontFamily, extensions.editorial.workSubtitle.fontFamily)
      assertEquals(FontStyle.Italic, extensions.editorial.workSubtitle.fontStyle)

      assertEquals(LibronFontFamily, extensions.editorial.sectionHeading.fontFamily)
      assertEquals(FontWeight.Bold, extensions.editorial.sectionHeading.fontWeight)

      assertEquals(LibronFontFamily, extensions.editorial.synopsisBody.fontFamily)
      assertTrue(
        extensions.editorial.synopsisBody.lineHeight > extensions.editorial.synopsisBody.fontSize,
      )
      assertEquals(LibronFontFamily, extensions.editorial.quoteExcerpt.fontFamily)
      assertEquals(FontStyle.Italic, extensions.editorial.quoteExcerpt.fontStyle)
      assertEquals(LibronFontFamily, extensions.editorial.reflectionBody.fontFamily)
    }
  }

  @Test
  fun composeThemeAndTypographyScopeExposeLibronEditorialStylesWithoutAlteringGlobalTheme() {
    var resolvedPresetDisplayFamily: Any? = null
    var resolvedEditorialTitleFamily: Any? = null

    composeTestRule.setContent {
      DipeLibrisTheme(typographyPreset = TypographyPreset.CLASSIC_EDITORIAL) {
        DipeTypographyScope(presetOverride = TypographyPreset.LITERARY_PRESS) {
          resolvedPresetDisplayFamily = MaterialTheme.typography.displayLarge.fontFamily
          resolvedEditorialTitleFamily = DipeTheme.typography.editorial.workTitle.fontFamily

          Text(
            text = "Grande Sertão: Veredas — edição comentada",
            style = DipeTheme.typography.editorial.workTitle,
          )
          Text(
            text = "A travessia poética pelo sertão mineiro, entre coragem e memória.",
            style = DipeTheme.typography.editorial.synopsisBody,
          )
        }
      }
    }

    composeTestRule.onNodeWithText("Grande Sertão: Veredas — edição comentada").assertIsDisplayed()
    composeTestRule
      .onNodeWithText("A travessia poética pelo sertão mineiro, entre coragem e memória.")
      .assertIsDisplayed()
    assertEquals(CormorantGaramondFontFamily, resolvedPresetDisplayFamily)
    assertEquals(LibronFontFamily, resolvedEditorialTitleFamily)
  }

  @Test
  fun materialTypographyPreservesExistingBehaviorAcrossAllPresets() {
    TypographyPreset.entries.forEach { preset ->
      val expectedDisplay = displayFontFamilyFor(preset)
      val expectedBody = bodyFontFamilyFor(preset)
      val (materialTypography, _) = buildTypographyBundle(preset)

      assertEquals(expectedDisplay, materialTypography.displayLarge.fontFamily)
      assertEquals(expectedDisplay, materialTypography.displayMedium.fontFamily)
      assertEquals(expectedDisplay, materialTypography.headlineLarge.fontFamily)
      assertEquals(expectedDisplay, materialTypography.headlineMedium.fontFamily)
      assertEquals(expectedDisplay, materialTypography.headlineSmall.fontFamily)
      assertEquals(expectedDisplay, materialTypography.titleLarge.fontFamily)

      assertEquals(expectedBody, materialTypography.titleMedium.fontFamily)
      assertEquals(expectedBody, materialTypography.titleSmall.fontFamily)
      assertEquals(expectedBody, materialTypography.bodyLarge.fontFamily)
      assertEquals(expectedBody, materialTypography.bodyMedium.fontFamily)
      assertEquals(expectedBody, materialTypography.bodySmall.fontFamily)
      assertEquals(expectedBody, materialTypography.labelLarge.fontFamily)
      assertEquals(expectedBody, materialTypography.labelMedium.fontFamily)

      assertEquals(JetBrainsMonoFontFamily, materialTypography.labelSmall.fontFamily)
      assertEquals("tnum", materialTypography.labelSmall.fontFeatureSettings)
    }
  }

  @Test
  fun semanticUiAndNavigationTokensStayOnInterWithRegisteredWeightsAcrossAllPresets() {
    val allowedVariableWeights = setOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold)

    TypographyPreset.entries.forEach { preset ->
      val (_, ext) = buildTypographyBundle(preset)
      val uiTokens = listOf(ext.uiTitle, ext.uiBody, ext.uiBodySmall, ext.uiLabel, ext.uiLabelMedium)

      uiTokens.forEach { style ->
        assertEquals(InterFontFamily, style.fontFamily)
        assertTrue("Expected registered Inter weight on $style", style.fontWeight in allowedVariableWeights)
        assertNotEquals(FontWeight.Bold, style.fontWeight)
        assertTrue("Expected explicit lineHeight on $style", style.lineHeight.isSpecified)
        assertTrue("Expected lineHeight > fontSize on $style", style.lineHeight > style.fontSize)
      }

      assertTrue(ext.uiTitle.fontSize > ext.uiBody.fontSize)
      assertTrue(ext.uiBody.fontSize > ext.uiBodySmall.fontSize)
      assertTrue(ext.uiLabel.fontSize > ext.uiLabelMedium.fontSize)

      assertEquals(InterFontFamily, ext.navBarLabel.fontFamily)
      assertEquals(FontWeight.Medium, ext.navBarLabel.fontWeight)
      assertEquals(12.sp, ext.navBarLabel.fontSize)
      assertEquals(16.sp, ext.navBarLabel.lineHeight)
      assertEquals(0.sp, ext.navBarLabel.letterSpacing)

      assertEquals(InterFontFamily, ext.navBarLabelActive.fontFamily)
      assertEquals(FontWeight.SemiBold, ext.navBarLabelActive.fontWeight)
      assertEquals(12.sp, ext.navBarLabelActive.fontSize)
      assertEquals(16.sp, ext.navBarLabelActive.lineHeight)
      assertEquals(0.sp, ext.navBarLabelActive.letterSpacing)
    }
  }

  @Test
  fun bibliographicTokensTrackPresetDisplayFamilyAndCompatibleLibronWeights() {
    TypographyPreset.entries.forEach { preset ->
      val expectedDisplay = displayFontFamilyFor(preset)
      val (_, ext) = buildTypographyBundle(preset)
      val isClassic = preset == TypographyPreset.CLASSIC_EDITORIAL

      listOf(ext.bookListTitle, ext.bookCardTitle, ext.bookCoverTitle, ext.bookSpineTitle).forEach { style ->
        assertEquals(expectedDisplay, style.fontFamily)
        assertEquals(FontWeight.Normal, style.fontWeight)
        assertTrue(style.lineHeight.isSpecified)
        assertTrue(style.lineHeight > style.fontSize)
      }

      assertEquals(expectedDisplay, ext.bookAuthor.fontFamily)
      assertEquals(if (isClassic) FontWeight.Normal else FontWeight.Medium, ext.bookAuthor.fontWeight)
      assertEquals(if (isClassic) FontStyle.Italic else FontStyle.Normal, ext.bookAuthor.fontStyle)
      assertTrue(ext.bookAuthor.lineHeight.isSpecified)
      assertTrue(ext.bookAuthor.lineHeight > ext.bookAuthor.fontSize)

      assertEquals(expectedDisplay, ext.bookCoverMonogram.fontFamily)
      assertEquals(if (isClassic) FontWeight.Bold else FontWeight.Medium, ext.bookCoverMonogram.fontWeight)

      assertTrue(ext.bookListTitle.fontSize > ext.bookCardTitle.fontSize)
      assertTrue(ext.bookCardTitle.fontSize > ext.bookAuthor.fontSize)
    }
  }

  @Test
  fun libronTokensNeverUseUnmappedMediumOrSemiBoldWeightsAcrossAllPresets() {
    val allowedLibronWeights = setOf(FontWeight.Normal, FontWeight.Bold)

    TypographyPreset.entries.forEach { preset ->
      val (mat, ext) = buildTypographyBundle(preset)
      val allStyles =
        listOf(
          mat.displayLarge,
          mat.displayMedium,
          mat.displaySmall,
          mat.headlineLarge,
          mat.headlineMedium,
          mat.headlineSmall,
          mat.titleLarge,
          mat.titleMedium,
          mat.titleSmall,
          mat.bodyLarge,
          mat.bodyMedium,
          mat.bodySmall,
          mat.labelLarge,
          mat.labelMedium,
          mat.labelSmall,
          ext.editorialMasthead,
          ext.navBarLabel,
          ext.navBarLabelActive,
          ext.uiTitle,
          ext.uiBody,
          ext.uiBodySmall,
          ext.uiLabel,
          ext.uiLabelMedium,
          ext.bookCardTitle,
          ext.bookListTitle,
          ext.bookAuthor,
          ext.monoMetadata,
          ext.monoMetadataCompact,
          ext.progressHeroNumber,
          ext.metricHeroNumber,
          ext.metricRowValue,
          ext.editorialKicker,
          ext.bookCoverTitle,
          ext.bookCoverMonogram,
          ext.bookCoverAuthor,
          ext.bookSpineTitle,
          ext.editorial.workTitle,
          ext.editorial.workSubtitle,
          ext.editorial.sectionHeading,
          ext.editorial.synopsisBody,
          ext.editorial.quoteExcerpt,
          ext.editorial.reflectionBody,
        )

      allStyles
        .filter { it.fontFamily == LibronFontFamily }
        .forEach { libronStyle ->
          assertTrue(
            "Libron style $libronStyle in $preset must only use Normal (400) or Bold (700)",
            libronStyle.fontWeight in allowedLibronWeights,
          )
        }
    }
  }

  @Test
  fun monospaceAndTabularNumericTokensPreserveIdentityAndExplicitMetrics() {
    val allowedVariableWeights = setOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold)

    TypographyPreset.entries.forEach { preset ->
      val expectedDisplay = displayFontFamilyFor(preset)
      val (_, ext) = buildTypographyBundle(preset)

      // Existing monoMetadata preserved
      assertEquals(JetBrainsMonoFontFamily, ext.monoMetadata.fontFamily)
      assertEquals(12.5.sp, ext.monoMetadata.fontSize)
      assertEquals(17.sp, ext.monoMetadata.lineHeight)
      assertEquals("tnum", ext.monoMetadata.fontFeatureSettings)

      // New monoMetadataCompact
      assertEquals(JetBrainsMonoFontFamily, ext.monoMetadataCompact.fontFamily)
      assertEquals(FontWeight.Normal, ext.monoMetadataCompact.fontWeight)
      assertTrue(ext.monoMetadataCompact.lineHeight.isSpecified)
      assertTrue(ext.monoMetadataCompact.lineHeight > ext.monoMetadataCompact.fontSize)
      assertTrue(ext.monoMetadata.fontSize > ext.monoMetadataCompact.fontSize)
      assertEquals("tnum", ext.monoMetadataCompact.fontFeatureSettings)

      // Tabular numeric tokens
      assertEquals(expectedDisplay, ext.metricHeroNumber.fontFamily)
      assertEquals("tnum", ext.metricHeroNumber.fontFeatureSettings)
      assertTrue(ext.metricHeroNumber.fontWeight in allowedVariableWeights)
      assertTrue(ext.metricHeroNumber.lineHeight.isSpecified)

      assertEquals(InterFontFamily, ext.metricRowValue.fontFamily)
      assertEquals(FontWeight.Medium, ext.metricRowValue.fontWeight)
      assertEquals(14.sp, ext.metricRowValue.fontSize)
      assertEquals(18.sp, ext.metricRowValue.lineHeight)
      assertEquals(0.05.sp, ext.metricRowValue.letterSpacing)
      assertEquals("tnum", ext.metricRowValue.fontFeatureSettings)

      assertTrue(ext.metricHeroNumber.fontSize > ext.metricRowValue.fontSize)
    }
  }

  @Test
  fun allFourThemesAndPresetOverrideComposeCleanlyWithNewSemanticTokens() {
    val observedDisplayFamilies = mutableMapOf<AppThemeMode, Any?>()
    var overrideUiBodyFamily: Any? = null
    var overrideNavLabelFamily: Any? = null
    var overrideBookCardFamily: Any? = null
    var overrideMetricHeroFamily: Any? = null
    var overrideMetricRowFamily: Any? = null
    var overrideLibronFamily: Any? = null

    composeTestRule.setContent {
      AppThemeMode.entries.forEach { mode ->
        DipeLibrisTheme(themeMode = mode, typographyPreset = TypographyPreset.LITERARY_PRESS) {
          observedDisplayFamilies[mode] = DipeTheme.typography.bookCardTitle.fontFamily
        }
      }

      DipeLibrisTheme(
        themeMode = AppThemeMode.PAPER,
        typographyPreset = TypographyPreset.CLASSIC_EDITORIAL,
      ) {
        DipeTypographyScope(presetOverride = TypographyPreset.LITERARY_PRESS) {
          overrideUiBodyFamily = DipeTheme.typography.uiBody.fontFamily
          overrideNavLabelFamily = DipeTheme.typography.navBarLabel.fontFamily
          overrideBookCardFamily = DipeTheme.typography.bookCardTitle.fontFamily
          overrideMetricHeroFamily = DipeTheme.typography.metricHeroNumber.fontFamily
          overrideMetricRowFamily = DipeTheme.typography.metricRowValue.fontFamily
          overrideLibronFamily = DipeTheme.typography.editorial.synopsisBody.fontFamily
        }
      }
    }

    AppThemeMode.entries.forEach { mode ->
      assertEquals(CormorantGaramondFontFamily, observedDisplayFamilies[mode])
    }
    assertEquals(InterFontFamily, overrideUiBodyFamily)
    assertEquals(InterFontFamily, overrideNavLabelFamily)
    assertEquals(CormorantGaramondFontFamily, overrideBookCardFamily)
    assertEquals(CormorantGaramondFontFamily, overrideMetricHeroFamily)
    assertEquals(InterFontFamily, overrideMetricRowFamily)
    assertEquals(LibronFontFamily, overrideLibronFamily)
  }
}
