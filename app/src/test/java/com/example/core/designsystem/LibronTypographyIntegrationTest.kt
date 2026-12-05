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
import androidx.core.content.res.ResourcesCompat
import androidx.test.core.app.ApplicationProvider
import com.example.R
import com.example.core.model.TypographyPreset
import org.junit.Assert.assertEquals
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
  fun existingTypographyPresetsRemainUnchangedWhileEditorialStylesStayIsolated() {
    assertEquals(PlayfairDisplayFontFamily, displayFontFamilyFor(TypographyPreset.CLASSIC_EDITORIAL))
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
}
