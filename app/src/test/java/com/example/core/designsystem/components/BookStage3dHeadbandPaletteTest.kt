package com.example.core.designsystem.components

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.example.core.designsystem.DipeCoverPaletteEntry
import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BookStage3dHeadbandPaletteTest {

  private fun colorDist(a: Color, b: Color): Float {
    val dr = a.red - b.red
    val dg = a.green - b.green
    val db = a.blue - b.blue
    return hypot(hypot(dr, dg), db)
  }

  private fun makeSolidWithCenterArtwork(
    bgRgb: Int,
    centerRgb: Int,
    titleRgb: Int,
  ): Bitmap {
    val bmp = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888)
    val c = AndroidCanvas(bmp)
    val p = Paint()
    p.color = bgRgb
    c.drawRect(0f, 0f, 200f, 300f, p)
    p.color = centerRgb
    c.drawCircle(100f, 160f, 60f, p)
    p.color = titleRgb
    c.drawRect(36f, 44f, 164f, 80f, p)
    c.drawRect(48f, 236f, 152f, 258f, p)
    return bmp
  }

  @Test
  fun oklchRoundTripAndGamutMappingPreserveLightnessAndHue() {
    val samples = listOf(
      Color(0xFF1E4D7A),
      Color(0xFFA63A2E),
      Color(0xFF2D6A4F),
      Color(0xFFD8B23C),
      Color(0xFF5C3D7A),
      Color(0xFFEDE6D6),
      Color(0xFF1E1B18),
      Color(0xFF2A9D8F),
    )
    for (orig in samples) {
      val oklch = BookStage3dHeadbandPalette.srgbToOklch(orig)
      val back = BookStage3dHeadbandPalette.oklchToSrgb(oklch)
      assertTrue("Red round-trip mismatch for $orig -> $back", abs(orig.red - back.red) < 0.015f)
      assertTrue("Green round-trip mismatch for $orig -> $back", abs(orig.green - back.green) < 0.015f)
      assertTrue("Blue round-trip mismatch for $orig -> $back", abs(orig.blue - back.blue) < 0.015f)
    }

    // Out-of-gamut chroma should clamp smoothly while keeping L and H close to target.
    val extreme = OklchColor(l = 0.50f, c = 0.35f, hDeg = 215f)
    val mapped = BookStage3dHeadbandPalette.oklchToSrgb(extreme)
    val mappedOklch = BookStage3dHeadbandPalette.srgbToOklch(mapped)
    assertTrue("Mapped sRGB channels must stay in [0,1]", mapped.red in 0f..1f && mapped.green in 0f..1f && mapped.blue in 0f..1f)
    assertTrue("Lightness preserved (${mappedOklch.l})", abs(mappedOklch.l - extreme.l) < 0.025f)
    assertTrue("Hue preserved (${mappedOklch.hDeg})", BookStage3dHeadbandPalette.hueDistanceDeg(mappedOklch.hDeg, extreme.hDeg) < 6f)
  }

  @Test
  fun complementaryHuesRespectEditorialChromaAndThemeLightnessBounds() {
    val grounds = listOf(
      "Blue" to Color(0xFF1E4D7A),
      "Teal" to Color(0xFF1F6E70),
      "Red" to Color(0xFFA63A2E),
      "Green" to Color(0xFF2D6A4F),
      "Yellow" to Color(0xFFD8B23C),
      "Purple" to Color(0xFF5C3D7A),
    )
    val expectedRanges = mapOf(
      BookStageThemeTone.PAPER to 0.40f..0.52f,
      BookStageThemeTone.SEPIA to 0.38f..0.49f,
      BookStageThemeTone.INK to 0.44f..0.56f,
    )

    for (theme in BookStageThemeTone.entries) {
      val lRange = expectedRanges.getValue(theme)
      for ((name, ground) in grounds) {
        val res =
          BookStage3dHeadbandPalette.resolve(
            groundColor = ground,
            groundConfidence = 0.95f,
            themeTone = theme,
            enableAdaptive = true,
          )
        assertFalse("$name/$theme should adapt", res.usedFullFallback)
        assertTrue(
          "$name/$theme chroma ${res.targetOklch.c} must stay in [0.06, 0.13]",
          res.targetOklch.c in 0.06f..0.13f,
        )
        assertTrue(
          "$name/$theme lightness ${res.targetOklch.l} must stay in $lRange",
          res.targetOklch.l in lRange,
        )
        // Softened hue should remain clearly distinct from ground hue (roughly opposite side of wheel).
        val hueSep = BookStage3dHeadbandPalette.hueDistanceDeg(res.groundOklch.hDeg, res.targetOklch.hDeg)
        assertTrue("$name/$theme complement separation $hueSep must exceed 125 deg", hueSep >= 125f)
      }
    }

    // Specific neon/acid softening checks:
    val purpleComp = BookStage3dHeadbandPalette.softenComplementaryHue(305f) // raw 125 (acid yellow-green)
    assertTrue("Purple complement should steer smoothly toward olive/sage ($purpleComp)", purpleComp in 94f..146f)
    val redComp = BookStage3dHeadbandPalette.softenComplementaryHue(28f) // raw 208 (electric cyan)
    assertTrue("Red complement should shift toward slate petrol ($redComp)", redComp in 212f..238f)
    val greenComp = BookStage3dHeadbandPalette.softenComplementaryHue(155f) // raw 335 (neon magenta)
    assertTrue("Green complement should shift toward dusty burgundy/oxblood ($greenComp)", greenComp >= 352f || greenComp <= 25f)
  }

  @Test
  fun neutralLowConfidenceAndDisabledFlagsReturnExactThemeFallback() {
    val neutrals = listOf(
      Color(0xFFFFFFFF),
      Color(0xFFEDE6D6),
      Color(0xFF9C9891),
      Color(0xFF282624),
      Color(0xFF000000),
    )

    for (theme in BookStageThemeTone.entries) {
      val (fbAccent, fbCream) = BookStage3dHeadbandPalette.fallbackThreads(theme)

      for (neutral in neutrals) {
        val res = BookStage3dHeadbandPalette.resolve(neutral, groundConfidence = 1.0f, themeTone = theme)
        assertTrue("Neutral $neutral/$theme must fall back", res.usedFullFallback)
        assertEquals(fbAccent.toArgb(), res.accentColor.toArgb())
        assertEquals(fbCream.toArgb(), res.companionColor.toArgb())
      }

      for (conf in listOf(0f, 0.15f, 0.28f, 0.31f)) {
        val res = BookStage3dHeadbandPalette.resolve(Color(0xFF1E4D7A), groundConfidence = conf, themeTone = theme)
        assertTrue("Low confidence $conf/$theme must fall back", res.usedFullFallback)
        assertEquals(fbAccent.toArgb(), res.accentColor.toArgb())
        assertEquals(fbCream.toArgb(), res.companionColor.toArgb())
      }

      val disabled = BookStage3dHeadbandPalette.resolve(Color(0xFF1E4D7A), groundConfidence = 1.0f, themeTone = theme, enableAdaptive = false)
      assertTrue("Disabled adaptive must fall back", disabled.usedFullFallback)
      assertEquals(fbAccent.toArgb(), disabled.accentColor.toArgb())
      assertEquals(fbCream.toArgb(), disabled.companionColor.toArgb())
    }
  }

  @Test
  fun intermediateConfidenceBlendsMonotonicallyWithoutJumpsAndIsDeterministic() {
    val ground = Color(0xFF1E4D7A)
    val (fbAccent, _) = BookStage3dHeadbandPalette.fallbackThreads(BookStageThemeTone.PAPER)
    val confidences = listOf(0.30f, 0.42f, 0.55f, 0.68f, 0.85f)
    val results = confidences.map { c ->
      BookStage3dHeadbandPalette.resolve(ground, groundConfidence = c, themeTone = BookStageThemeTone.PAPER)
    }

    for (i in 0 until results.lastIndex) {
      assertTrue(
        "adaptiveWeight must increase monotonically: ${results[i].adaptiveWeight} -> ${results[i + 1].adaptiveWeight}",
        results[i + 1].adaptiveWeight >= results[i].adaptiveWeight,
      )
      val d0 = colorDist(results[i].accentColor, fbAccent)
      val d1 = colorDist(results[i + 1].accentColor, fbAccent)
      assertTrue("Accent must smoothly diverge from fallback ($d0 -> $d1)", d1 >= d0 - 1e-4f)
    }

    // Determinism across repeated evaluations
    val repeat = BookStage3dHeadbandPalette.resolve(ground, groundConfidence = 0.85f, themeTone = BookStageThemeTone.PAPER)
    assertEquals(results.last().accentColor.toArgb(), repeat.accentColor.toArgb())
    assertEquals(results.last().companionColor.toArgb(), repeat.companionColor.toArgb())
  }

  @Test
  fun groundExtractionResistsCentralIllustrationsAndDetectsThinBordersAndAmbiguity() {
    // 1. Solid dark blue background with huge bright yellow/red center illustration & title must still detect blue ground.
    val blueBmp = makeSolidWithCenterArtwork(
      bgRgb = AndroidColor.rgb(0x1E, 0x4D, 0x7A),
      centerRgb = AndroidColor.rgb(0xEE, 0xB8, 0x22),
      titleRgb = AndroidColor.rgb(0xFF, 0x44, 0x22),
    )
    val blueAnalysis = requireNotNull(BookCoverAnalyzer.analyzeSoftwareBitmap(blueBmp))
    blueBmp.recycle()
    assertTrue("Blue ground must have high confidence (${blueAnalysis.groundConfidence})", blueAnalysis.groundConfidence >= 0.72f)
    assertTrue(
      "Ground color must remain blue, not central yellow/red (${blueAnalysis.groundColor})",
      blueAnalysis.groundColor.blue > blueAnalysis.groundColor.red + 0.22f,
    )

    // 2. Thin decorative gold frame around a uniform green ground should recover inner green ground.
    val framedBmp = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888)
    val fc = AndroidCanvas(framedBmp)
    val fp = Paint()
    fp.color = AndroidColor.rgb(0xD8, 0xB2, 0x3C)
    fc.drawRect(0f, 0f, 200f, 300f, fp)
    fp.color = AndroidColor.rgb(0x2D, 0x6A, 0x4F)
    fc.drawRect(18f, 24f, 182f, 276f, fp)
    val framedAnalysis = requireNotNull(BookCoverAnalyzer.analyzeSoftwareBitmap(framedBmp))
    framedBmp.recycle()
    assertTrue("Framed green cover should stay confident (${framedAnalysis.groundConfidence})", framedAnalysis.groundConfidence >= 0.55f)
    assertTrue(
      "Thin outer gold frame must yield inner green ground (${framedAnalysis.groundColor})",
      framedAnalysis.groundColor.green > framedAnalysis.groundColor.red + 0.12f,
    )

    // 3. 50/50 split cover (blue left, red right) must report low confidence and fall back.
    val splitBmp = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888)
    val sc = AndroidCanvas(splitBmp)
    val sp = Paint()
    sp.color = AndroidColor.rgb(0x1E, 0x4D, 0x7A)
    sc.drawRect(0f, 0f, 100f, 300f, sp)
    sp.color = AndroidColor.rgb(0xA6, 0x3A, 0x2E)
    sc.drawRect(100f, 0f, 200f, 300f, sp)
    val splitAnalysis = requireNotNull(BookCoverAnalyzer.analyzeSoftwareBitmap(splitBmp))
    splitBmp.recycle()
    assertTrue("50/50 split cover must have low confidence (${splitAnalysis.groundConfidence})", splitAnalysis.groundConfidence <= 0.30f)
    val splitRes = BookStage3dHeadbandPalette.resolve(splitAnalysis.groundColor, splitAnalysis.groundConfidence, BookStageThemeTone.PAPER)
    assertTrue("50/50 split cover must trigger full fallback", splitRes.usedFullFallback)

    // 4. Complex multi-quadrant gradient cover must report low confidence and fall back.
    val complexBmp = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888)
    val cc = AndroidCanvas(complexBmp)
    val cp = Paint()
    cp.shader = LinearGradient(
      0f, 0f, 200f, 300f,
      intArrayOf(
        AndroidColor.rgb(210, 60, 40),
        AndroidColor.rgb(40, 120, 200),
        AndroidColor.rgb(60, 170, 90),
        AndroidColor.rgb(220, 180, 45),
      ),
      null,
      Shader.TileMode.CLAMP,
    )
    cc.drawRect(0f, 0f, 200f, 300f, cp)
    cp.shader = null
    cp.color = AndroidColor.rgb(20, 20, 25)
    cc.drawRect(0f, 0f, 100f, 150f, cp)
    cp.color = AndroidColor.rgb(235, 195, 50)
    cc.drawRect(100f, 150f, 200f, 300f, cp)
    val complexAnalysis = requireNotNull(BookCoverAnalyzer.analyzeSoftwareBitmap(complexBmp))
    complexBmp.recycle()
    assertTrue("Complex cover must have low confidence (${complexAnalysis.groundConfidence})", complexAnalysis.groundConfidence <= 0.30f)
    val complexRes = BookStage3dHeadbandPalette.resolve(complexAnalysis.groundColor, complexAnalysis.groundConfidence, BookStageThemeTone.PAPER)
    assertTrue("Complex cover must trigger full fallback", complexRes.usedFullFallback)

    // 5. Typographic cover derives groundColor from clothColor with high confidence.
    val paletteEntry =
      DipeCoverPaletteEntry.fromCloth(
        cloth = Color(0xFF2D5B47),
        darkInk = Color(0xFF1E1B18),
        lightInk = Color(0xFFF6F0E4),
      )
    val typoAnalysis = BookCoverAnalyzer.analyzeTypographicCover(paletteEntry, "Dom Casmurro", "Machado de Assis")
    assertEquals(paletteEntry.clothColor.toArgb(), typoAnalysis.groundColor.toArgb())
    assertTrue("Typographic ground confidence must be high (${typoAnalysis.groundConfidence})", typoAnalysis.groundConfidence >= 0.80f)
  }
}
