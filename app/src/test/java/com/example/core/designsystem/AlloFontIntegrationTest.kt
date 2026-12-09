package com.example.core.designsystem

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.ResourceFont
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import androidx.test.core.app.ApplicationProvider
import com.example.R
import com.example.core.model.TypographyPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AlloFontIntegrationTest {

  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun alloVariableFontResourceLoadsAndLicenseFilePreservesSilOfl11() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val typeface = ResourcesCompat.getFont(context, R.font.allo_variable)
    assertNotNull("Expected R.font.allo_variable to load cleanly", typeface)

    val licenseText =
      context.resources.openRawResource(R.raw.allo_ofl_license).bufferedReader().use {
        it.readText()
      }
    assertTrue(licenseText.contains("Copyright 2026 Josh Puckett"))
    assertTrue(licenseText.contains("The Inter Project Authors"))
    assertTrue(licenseText.contains("SIL OPEN FONT LICENSE Version 1.1"))
  }

  @Test
  fun alloFontFamilyRegistersVariableWeightsAndSupportsConfigurableAxes() {
    val defaultList = AlloFontFamily as FontListFontFamily
    val defaultResourceFonts = defaultList.fonts.filterIsInstance<ResourceFont>()

    assertEquals(9, defaultList.fonts.size)
    assertEquals(9, defaultResourceFonts.size)
    assertTrue(defaultResourceFonts.all { it.resId == R.font.allo_variable })
    assertTrue(defaultResourceFonts.all { it.style == FontStyle.Normal })
    assertEquals(
      setOf(
        FontWeight.Thin,
        FontWeight.ExtraLight,
        FontWeight.Light,
        FontWeight.Normal,
        FontWeight.Medium,
        FontWeight.SemiBold,
        FontWeight.Bold,
        FontWeight.ExtraBold,
        FontWeight.Black,
      ),
      defaultResourceFonts.map { it.weight }.toSet(),
    )

    val customAllo = buildAlloFontFamily(opticalSize = 32f, roundness = 100f) as FontListFontFamily
    assertEquals(9, customAllo.fonts.size)

    composeTestRule.setContent {
      Text(
        text = "Allo typography ready",
        style = TextStyle(fontFamily = AlloFontFamily, fontWeight = FontWeight.Medium, fontSize = 16.sp),
      )
      Text(
        text = "Allo rounded sample",
        style = TextStyle(fontFamily = customAllo, fontWeight = FontWeight.Bold, fontSize = 24.sp),
      )
    }

    composeTestRule.onNodeWithText("Allo typography ready").assertIsDisplayed()
    composeTestRule.onNodeWithText("Allo rounded sample").assertIsDisplayed()
  }

  @Test
  fun existingTypographyPresetsRemainUnchangedAndDoNotUseAlloYet() {
    TypographyPreset.entries.forEach { preset ->
      val (mat, ext) = buildTypographyBundle(preset)
      assertNotEquals(AlloFontFamily, ext.displayFontFamily)
      assertNotEquals(AlloFontFamily, ext.bodyFontFamily)
      assertNotEquals(AlloFontFamily, mat.displayLarge.fontFamily)
      assertNotEquals(AlloFontFamily, mat.bodyLarge.fontFamily)
      assertNotEquals(AlloFontFamily, ext.uiBody.fontFamily)
      assertNotEquals(AlloFontFamily, ext.navBarLabel.fontFamily)
      assertNotEquals(AlloFontFamily, ext.editorial.workTitle.fontFamily)
    }
    assertEquals(LibronFontFamily, displayFontFamilyFor(TypographyPreset.CLASSIC_EDITORIAL))
    assertEquals(InterFontFamily, bodyFontFamilyFor(TypographyPreset.CLASSIC_EDITORIAL))
  }
}
