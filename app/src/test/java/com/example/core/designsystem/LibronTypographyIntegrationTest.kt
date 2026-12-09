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
  fun classicEditorialUsesLibronAndInterWithIsolatedEditorialStyles() {
    val (materialTypography, extensions) = buildClassicEditorialTypographyBundle()
    assertEquals(LibronFontFamily, extensions.displayFontFamily)
    assertEquals(InterFontFamily, extensions.bodyFontFamily)
    assertEquals(LibronFontFamily, materialTypography.displayLarge.fontFamily)
    assertEquals(InterFontFamily, materialTypography.bodyLarge.fontFamily)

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

  @Test
  fun composeThemeExposesLibronDisplayAndEditorialStyles() {
    var resolvedThemeDisplayFamily: Any? = null
    var resolvedEditorialTitleFamily: Any? = null

    composeTestRule.setContent {
      DipeLibrisTheme {
        resolvedThemeDisplayFamily = MaterialTheme.typography.displayLarge.fontFamily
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

    composeTestRule.onNodeWithText("Grande Sertão: Veredas — edição comentada").assertIsDisplayed()
    composeTestRule
      .onNodeWithText("A travessia poética pelo sertão mineiro, entre coragem e memória.")
      .assertIsDisplayed()
    assertEquals(LibronFontFamily, resolvedThemeDisplayFamily)
    assertEquals(LibronFontFamily, resolvedEditorialTitleFamily)
  }

  @Test
  fun materialTypographyPreservesClassicEditorialHierarchyAndTabularSmallLabel() {
    val (materialTypography, _) = buildClassicEditorialTypographyBundle()

    assertEquals(LibronFontFamily, materialTypography.displayLarge.fontFamily)
    assertEquals(LibronFontFamily, materialTypography.displayMedium.fontFamily)
    assertEquals(LibronFontFamily, materialTypography.headlineLarge.fontFamily)
    assertEquals(LibronFontFamily, materialTypography.headlineMedium.fontFamily)
    assertEquals(LibronFontFamily, materialTypography.headlineSmall.fontFamily)
    assertEquals(LibronFontFamily, materialTypography.titleLarge.fontFamily)

    assertEquals(InterFontFamily, materialTypography.titleMedium.fontFamily)
    assertEquals(InterFontFamily, materialTypography.titleSmall.fontFamily)
    assertEquals(InterFontFamily, materialTypography.bodyLarge.fontFamily)
    assertEquals(InterFontFamily, materialTypography.bodyMedium.fontFamily)
    assertEquals(InterFontFamily, materialTypography.bodySmall.fontFamily)
    assertEquals(InterFontFamily, materialTypography.labelLarge.fontFamily)
    assertEquals(InterFontFamily, materialTypography.labelMedium.fontFamily)

    assertEquals(JetBrainsMonoFontFamily, materialTypography.labelSmall.fontFamily)
    assertEquals("tnum", materialTypography.labelSmall.fontFeatureSettings)
  }

  @Test
  fun semanticUiAndNavigationTokensStayOnInterWithRegisteredWeights() {
    val allowedVariableWeights = setOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold)
    val (_, ext) = buildClassicEditorialTypographyBundle()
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

  @Test
  fun bibliographicTokensUseLibronAndCompatibleClassicEditorialWeights() {
    val (_, ext) = buildClassicEditorialTypographyBundle()

    listOf(ext.bookListTitle, ext.bookCardTitle, ext.bookCoverTitle, ext.bookSpineTitle).forEach { style ->
      assertEquals(LibronFontFamily, style.fontFamily)
      assertEquals(FontWeight.Normal, style.fontWeight)
      assertTrue(style.lineHeight.isSpecified)
      assertTrue(style.lineHeight > style.fontSize)
    }

    assertEquals(LibronFontFamily, ext.bookAuthor.fontFamily)
    assertEquals(FontWeight.Normal, ext.bookAuthor.fontWeight)
    assertEquals(FontStyle.Italic, ext.bookAuthor.fontStyle)
    assertTrue(ext.bookAuthor.lineHeight.isSpecified)
    assertTrue(ext.bookAuthor.lineHeight > ext.bookAuthor.fontSize)

    assertEquals(LibronFontFamily, ext.bookCoverMonogram.fontFamily)
    assertEquals(FontWeight.Bold, ext.bookCoverMonogram.fontWeight)

    assertTrue(ext.bookListTitle.fontSize > ext.bookCardTitle.fontSize)
    assertTrue(ext.bookCardTitle.fontSize > ext.bookAuthor.fontSize)
  }

  @Test
  fun libronTokensNeverUseUnmappedMediumOrSemiBoldWeightsInClassicEditorial() {
    val allowedLibronWeights = setOf(FontWeight.Normal, FontWeight.Bold)
    val (mat, ext) = buildClassicEditorialTypographyBundle()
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
          "Libron style $libronStyle must only use Normal (400) or Bold (700)",
          libronStyle.fontWeight in allowedLibronWeights,
        )
      }
  }

  @Test
  fun monospaceAndTabularNumericTokensPreserveIdentityAndExplicitMetrics() {
    val allowedVariableWeights = setOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold)
    val (_, ext) = buildClassicEditorialTypographyBundle()

    assertEquals(JetBrainsMonoFontFamily, ext.monoMetadata.fontFamily)
    assertEquals(12.5.sp, ext.monoMetadata.fontSize)
    assertEquals(17.sp, ext.monoMetadata.lineHeight)
    assertEquals("tnum", ext.monoMetadata.fontFeatureSettings)

    assertEquals(JetBrainsMonoFontFamily, ext.monoMetadataCompact.fontFamily)
    assertEquals(FontWeight.Normal, ext.monoMetadataCompact.fontWeight)
    assertTrue(ext.monoMetadataCompact.lineHeight.isSpecified)
    assertTrue(ext.monoMetadataCompact.lineHeight > ext.monoMetadataCompact.fontSize)
    assertTrue(ext.monoMetadata.fontSize > ext.monoMetadataCompact.fontSize)
    assertEquals("tnum", ext.monoMetadataCompact.fontFeatureSettings)

    assertEquals(LibronFontFamily, ext.metricHeroNumber.fontFamily)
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

  @Test
  fun allFourThemesComposeCleanlyWithClassicEditorialTokens() {
    val observedDisplayFamilies = mutableMapOf<AppThemeMode, Any?>()
    val observedUiBodyFamilies = mutableMapOf<AppThemeMode, Any?>()
    val observedMetricRowFamilies = mutableMapOf<AppThemeMode, Any?>()
    val observedLibronFamilies = mutableMapOf<AppThemeMode, Any?>()

    composeTestRule.setContent {
      AppThemeMode.entries.forEach { mode ->
        DipeLibrisTheme(themeMode = mode) {
          observedDisplayFamilies[mode] = DipeTheme.typography.bookCardTitle.fontFamily
          observedUiBodyFamilies[mode] = DipeTheme.typography.uiBody.fontFamily
          observedMetricRowFamilies[mode] = DipeTheme.typography.metricRowValue.fontFamily
          observedLibronFamilies[mode] = DipeTheme.typography.editorial.synopsisBody.fontFamily
        }
      }
    }

    AppThemeMode.entries.forEach { mode ->
      assertEquals(LibronFontFamily, observedDisplayFamilies[mode])
      assertEquals(InterFontFamily, observedUiBodyFamilies[mode])
      assertEquals(InterFontFamily, observedMetricRowFamilies[mode])
      assertEquals(LibronFontFamily, observedLibronFamilies[mode])
    }
  }
}
