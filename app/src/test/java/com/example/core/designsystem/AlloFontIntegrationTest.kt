package com.example.core.designsystem

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.ResourceFont
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import androidx.test.core.app.ApplicationProvider
import com.example.R
import org.junit.Assert.assertEquals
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
class AlloFontIntegrationTest {

  @get:Rule val composeTestRule = createComposeRule()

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

  @OptIn(ExperimentalTextApi::class)
  @Test
  fun alloFontFamilyRegistersConfigBAxesFor460_560_660AndApi24Fallback() {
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

    val density = Density(density = 1f, fontScale = 1f)
    val expectedWeightsBySlot =
      mapOf(
        FontWeight.Thin to 160f,
        FontWeight.ExtraLight to 260f,
        FontWeight.Light to 360f,
        FontWeight.Normal to 460f,
        FontWeight.Medium to 560f,
        FontWeight.SemiBold to 660f,
        FontWeight.Bold to 760f,
        FontWeight.ExtraBold to 860f,
        FontWeight.Black to 900f,
      )
    defaultResourceFonts.forEach { rf ->
      val axes = rf.variationSettings.settings.associate { it.axisName to it.toVariationValue(density) }
      assertEquals(expectedWeightsBySlot[rf.weight] ?: -1f, axes["wght"] ?: -1f, 0.01f)
      assertEquals(14f, axes["opsz"] ?: -1f, 0.01f)
      assertEquals(85f, axes["ROND"] ?: -1f, 0.01f)
    }

    val api24List = buildAlloFontFamily(sdkInt = 24) as FontListFontFamily
    assertEquals(9, api24List.fonts.size)
    api24List.fonts.filterIsInstance<ResourceFont>().forEach { rf ->
      assertTrue("API 24 fallback must omit dynamic variationSettings", rf.variationSettings.settings.isEmpty())
    }

    composeTestRule.setContent {
      Text(
        text = "Allo typography ready",
        style = TextStyle(fontFamily = AlloFontFamily, fontWeight = FontWeight.Medium, fontSize = 16.sp),
      )
      Text(
        text = "Allo bold sample",
        style = TextStyle(fontFamily = AlloFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 24.sp),
      )
    }

    composeTestRule.onNodeWithText("Allo typography ready").assertIsDisplayed()
    composeTestRule.onNodeWithText("Allo bold sample").assertIsDisplayed()
  }

  @Test
  fun alloProductionWeights460_560_660RenderDistinctRasterizedPixels() {
    var rootView: View? = null
    val weightState = mutableStateOf(FontWeight.Normal)

    composeTestRule.setContent {
      rootView = LocalView.current.rootView
      Box(modifier = Modifier.background(Color.White).padding(24.dp)) {
        Text(
          text = "AaBbGg Clara Leituras 1234",
          style =
            TextStyle(
              fontFamily = AlloFontFamily,
              fontWeight = weightState.value,
              fontSize = 28.sp,
              color = Color.Black,
            ),
        )
      }
    }

    val view = rootView!!
    val bmp460 = captureViewBitmap(view)

    composeTestRule.runOnIdle { weightState.value = FontWeight.Medium }
    val bmp560 = captureViewBitmap(view)

    composeTestRule.runOnIdle { weightState.value = FontWeight.SemiBold }
    val bmp660 = captureViewBitmap(view)

    val diff460vs560 = countDifferentPixels(bmp460, bmp560)
    val diff560vs660 = countDifferentPixels(bmp560, bmp660)
    val diff460vs660 = countDifferentPixels(bmp460, bmp660)

    assertTrue("Expected wght 460 vs 560 to differ visually (diff=$diff460vs560)", diff460vs560 > 40)
    assertTrue("Expected wght 560 vs 660 to differ visually (diff=$diff560vs660)", diff560vs660 > 40)
    assertTrue("Expected wght 460 vs 660 to differ visually (diff=$diff460vs660)", diff460vs660 > 80)

    bmp460.recycle()
    bmp560.recycle()
    bmp660.recycle()
  }

  @Test
  fun classicEditorialProductionUsesAlloConfigBWithLibronDisplayAndMonoMetadata() {
    val (mat, ext) = buildClassicEditorialTypographyBundle()
    assertEquals(LibronFontFamily, ext.displayFontFamily)
    assertEquals(AlloFontFamily, ext.bodyFontFamily)
    assertNotEquals(InterFontFamily, ext.bodyFontFamily)

    assertEquals(LibronFontFamily, mat.displayLarge.fontFamily)
    assertEquals(AlloFontFamily, mat.bodyLarge.fontFamily)
    assertEquals(AlloFontFamily, mat.bodyMedium.fontFamily)
    assertEquals(AlloFontFamily, mat.labelLarge.fontFamily)
    assertEquals(JetBrainsMonoFontFamily, mat.labelSmall.fontFamily)

    assertEquals(AlloFontFamily, ext.uiBody.fontFamily)
    assertEquals(AlloFontFamily, ext.navBarLabel.fontFamily)
    assertEquals(FontWeight.Medium, ext.navBarLabel.fontWeight)
    assertEquals(AlloFontFamily, ext.navBarLabelActive.fontFamily)
    assertEquals(FontWeight.SemiBold, ext.navBarLabelActive.fontWeight)
    assertEquals(AlloFontFamily, ext.uiTitle.fontFamily)
    assertEquals(FontWeight.SemiBold, ext.uiTitle.fontWeight)

    // Author stays on Allo Normal 460 with NO italic
    assertEquals(AlloFontFamily, ext.bookAuthor.fontFamily)
    assertEquals(FontWeight.Normal, ext.bookAuthor.fontWeight)
    assertEquals(FontStyle.Normal, ext.bookAuthor.fontStyle)

    // Libron editorial styles and intentional non-author italics remain preserved
    assertEquals(LibronFontFamily, ext.editorial.workTitle.fontFamily)
    assertEquals(FontStyle.Italic, ext.editorial.workSubtitle.fontStyle)
    assertEquals(FontStyle.Italic, ext.editorial.quoteExcerpt.fontStyle)
  }
}
