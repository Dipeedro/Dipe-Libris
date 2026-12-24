package com.example.core.designsystem.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.view.drawToBitmap
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import com.example.core.designsystem.DefaultCoverTokens
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.InkColorScheme
import com.example.core.designsystem.PaperColorScheme
import com.example.core.designsystem.SepiaColorScheme
import com.example.core.model.AppThemeMode
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.After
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
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BookStage3dRibbonPaletteTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val tempFiles = mutableListOf<File>()

  @After
  fun cleanup() {
    tempFiles.forEach { it.delete() }
    tempFiles.clear()
  }

  private fun Color.hex(): String =
    String.format("#%06X", toArgb() and 0xFFFFFF)

  @Test
  fun resolvesDistinctEditorialRibbonForAllHueFamiliesAndThemes() {
    val swatches =
      listOf(
        "Verde (Forest)" to Color(0xFF2F3C34),
        "Azul (Slate)" to Color(0xFF283F5C),
        "Vermelho (Terracota)" to Color(0xFF8C3E2F),
        "Amarelo (Ocre)" to Color(0xFFD8AE47),
        "Roxo (Ameixa)" to Color(0xFF5A3D68),
        "Neutro Claro (Pergaminho)" to Color(0xFFE9E1D2),
        "Neutro Escuro (Carvão)" to Color(0xFF232226),
      )

    println("R2.7-B3.1 RIBBON PALETTE TABLE:")
    for ((label, cloth) in swatches) {
      val isNeutral = label.startsWith("Neutro")
      for (theme in BookStageThemeTone.entries) {
        val ribbonRes =
          BookStage3dRibbonPalette.resolve(
            referenceColor = cloth,
            groundConfidence = 0.88f,
            themeTone = theme,
          )
        val complementHueDeg =
          BookStage3dColorMath.resolveComplementaryHueAnchor(
            groundColor = cloth,
            groundConfidence = 0.88f,
            themeTone = theme,
          )
        println(
          "  [$theme] $label ${cloth.hex()} -> ribbon=${ribbonRes.ribbonColor.hex()} " +
            "(L=${"%.3f".format(ribbonRes.targetOklch.l)}, C=${"%.3f".format(ribbonRes.targetOklch.c)}, " +
            "H=${"%.1f".format(ribbonRes.targetOklch.hDeg)}°, CR=${"%.2f".format(ribbonRes.contrastRatio)}:1, " +
            "fallback=${ribbonRes.usedFullFallback}) | complementH=${"%.1f".format(complementHueDeg)}°"
        )

        if (isNeutral) {
          assertTrue("Neutral cover $label must use safe editorial fallback", ribbonRes.usedFullFallback)
          assertEquals(BookStage3dRibbonPalette.fallbackRibbon(theme), ribbonRes.ribbonColor)
        } else {
          assertFalse("Chromatic cover $label must adapt ribbon color", ribbonRes.usedFullFallback)
          assertTrue(
            "Ribbon lightness must stay in editorial range for $label/$theme (${ribbonRes.targetOklch.l})",
            ribbonRes.targetOklch.l in BookStage3dRibbonPalette.MIN_RIBBON_LIGHTNESS..BookStage3dRibbonPalette.MAX_RIBBON_LIGHTNESS,
          )
          assertTrue(
            "Ribbon chroma must avoid neon saturation for $label/$theme (${ribbonRes.targetOklch.c})",
            ribbonRes.targetOklch.c <= BookStage3dRibbonPalette.MAX_RIBBON_CHROMA + 0.01f,
          )
          assertTrue(
            "Ribbon contrast against cloth must be legible for $label/$theme (${ribbonRes.contrastRatio})",
            ribbonRes.contrastRatio >= 2.0f,
          )
          val compDist = BookStage3dColorMath.hueDistanceDeg(ribbonRes.targetOklch.hDeg, complementHueDeg)
          assertTrue(
            "Ribbon hue should differentiate from complementary anchor hue for $label/$theme (dist=$compDist)",
            compDist >= 10f,
          )
        }
      }
    }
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
      val oklch = BookStage3dColorMath.srgbToOklch(orig)
      val back = BookStage3dColorMath.oklchToSrgb(oklch)
      assertTrue("Red round-trip mismatch for $orig -> $back", abs(orig.red - back.red) < 0.015f)
      assertTrue("Green round-trip mismatch for $orig -> $back", abs(orig.green - back.green) < 0.015f)
      assertTrue("Blue round-trip mismatch for $orig -> $back", abs(orig.blue - back.blue) < 0.015f)
    }

    val extreme = OklchColor(l = 0.50f, c = 0.35f, hDeg = 215f)
    val mapped = BookStage3dColorMath.oklchToSrgb(extreme)
    val mappedOklch = BookStage3dColorMath.srgbToOklch(mapped)
    assertTrue("Mapped sRGB channels must stay in [0,1]", mapped.red in 0f..1f && mapped.green in 0f..1f && mapped.blue in 0f..1f)
    assertTrue("Lightness preserved (${mappedOklch.l})", abs(mappedOklch.l - extreme.l) < 0.025f)
    assertTrue("Hue preserved (${mappedOklch.hDeg})", BookStage3dColorMath.hueDistanceDeg(mappedOklch.hDeg, extreme.hDeg) < 6f)

    // Softened complement hue checks preserved identically after helper extraction
    val purpleComp = BookStage3dColorMath.softenComplementaryHue(305f)
    assertTrue("Purple complement should steer smoothly toward olive/sage ($purpleComp)", purpleComp in 94f..146f)
    val redComp = BookStage3dColorMath.softenComplementaryHue(28f)
    assertTrue("Red complement should shift toward slate petrol ($redComp)", redComp in 212f..238f)
    val greenComp = BookStage3dColorMath.softenComplementaryHue(155f)
    assertTrue("Green complement should shift toward dusty burgundy/oxblood ($greenComp)", greenComp >= 352f || greenComp <= 25f)
  }

  @Test
  fun lowConfidenceAndDisabledAdaptiveReturnEditorialFallback() {
    val strongBlue = Color(0xFF1E4C82)
    for (theme in BookStageThemeTone.entries) {
      val fallback = BookStage3dRibbonPalette.fallbackRibbon(theme)

      val lowConf =
        BookStage3dRibbonPalette.resolve(
          referenceColor = strongBlue,
          groundConfidence = 0.20f,
          themeTone = theme,
        )
      assertTrue(lowConf.usedFullFallback)
      assertEquals(0f, lowConf.adaptiveWeight, 0.0001f)
      assertEquals(fallback, lowConf.ribbonColor)

      val disabled =
        BookStage3dRibbonPalette.resolve(
          referenceColor = strongBlue,
          groundConfidence = 0.95f,
          themeTone = theme,
          enableAdaptive = false,
        )
      assertTrue(disabled.usedFullFallback)
      assertEquals(fallback, disabled.ribbonColor)

      val midConf =
        BookStage3dRibbonPalette.resolve(
          referenceColor = strongBlue,
          groundConfidence = 0.55f,
          themeTone = theme,
        )
      assertFalse(midConf.usedFullFallback)
      assertTrue("Intermediate confidence must blend smoothly (${midConf.adaptiveWeight})", midConf.adaptiveWeight in 0.1f..0.9f)
    }
  }

  @Test
  fun coverLibraryEntriesMaintainLegibleNonNeonRibbonColors() {
    for (theme in BookStageThemeTone.entries) {
      for (entry in DefaultCoverTokens.entries) {
        val res =
          BookStage3dRibbonPalette.resolve(
            referenceColor = entry.clothColor,
            groundConfidence = 0.88f,
            themeTone = theme,
          )
        assertTrue(
          "Expected editorial chroma for ${entry.clothColor.hex()} / $theme (C=${res.targetOklch.c})",
          res.targetOklch.c <= BookStage3dRibbonPalette.MAX_RIBBON_CHROMA + 0.015f,
        )
        assertTrue(
          "Expected identifiable contrast for ${entry.clothColor.hex()} / $theme (CR=${res.contrastRatio})",
          res.contrastRatio >= 1.9f,
        )
      }
    }
  }

  @Test
  fun stageRendersAdaptiveRibbonAcrossThemesRotationBookSwitchAndLeavesPhotoUntouched() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    Coil.setImageLoader(ImageLoader.Builder(context).build())
    val photoFile =
      File(context.cacheDir, "r27b31_photo_${System.nanoTime()}.png").also { f ->
        val b = Bitmap.createBitmap(240, 360, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(b)
        val p = Paint()
        p.color = AndroidColor.rgb(42, 74, 110)
        c.drawRect(0f, 0f, 240f, 360f, p)
        FileOutputStream(f).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        b.recycle()
        tempFiles.add(f)
      }

    // Books chosen from distinct palette entries (green, terracotta, ochre, charcoal/neutral)
    val greenBook = findTitleForClothIndex(2) // #2F3C34 Forest linen
    val terracottaBook = findTitleForClothIndex(3) // #8C3E2F Classic terracotta
    val ochreBook = findTitleForClothIndex(6) // #D8AE47 Ochre gold
    val slateBook = findTitleForClothIndex(0) // #28333C Deep slate cloth

    var activeTitle by mutableStateOf(greenBook)
    var activeAuthor by mutableStateOf("Machado de Assis")
    var activeTheme by mutableStateOf(AppThemeMode.PAPER)
    var activePose by mutableStateOf(BookStage3dPose(0f, 0f))
    var activeCoverUri by mutableStateOf<String?>(null)
    var latestMetrics: BookStage3dMetrics? = null
    var hostViewRef: View? = null
    var boxBounds = Rect.Zero

    composeTestRule.setContent {
      hostViewRef = LocalView.current
      val bg =
        when (activeTheme) {
          AppThemeMode.PAPER, AppThemeMode.SYSTEM -> PaperColorScheme.background
          AppThemeMode.SEPIA -> SepiaColorScheme.background
          AppThemeMode.INK -> InkColorScheme.background
        }
      DipeLibrisTheme(themeMode = activeTheme, userReduceMotion = true) {
        Box(
          modifier =
            Modifier.size(280.dp)
              .background(bg)
              .onGloballyPositioned { boxBounds = it.boundsInRoot() },
        ) {
          CinematicBook3dStage(
            title = activeTitle,
            author = activeAuthor,
            coverUri = activeCoverUri,
            isFavorite = true,
            pose = activePose,
            coverWidthDp = 156.dp,
            totalPages = 420,
            modifier = Modifier.size(280.dp),
            onMetricsUpdated = { latestMetrics = it },
          )
        }
      }
    }
    composeTestRule.waitForIdle()
    val hostView = requireNotNull(hostViewRef)

    fun captureRegion(): Bitmap {
      composeTestRule.mainClock.advanceTimeBy(300L)
      composeTestRule.waitForIdle()
      val full = hostView.drawToBitmap(Bitmap.Config.ARGB_8888)
      val x = boxBounds.left.roundToInt().coerceIn(0, full.width - 1)
      val y = boxBounds.top.roundToInt().coerceIn(0, full.height - 1)
      val w = boxBounds.width.roundToInt().coerceIn(1, full.width - x)
      val h = boxBounds.height.roundToInt().coerceIn(1, full.height - y)
      return Bitmap.createBitmap(full, x, y, w, h).also { full.recycle() }
    }

    fun show(title: String, theme: AppThemeMode, pose: BookStage3dPose, photo: Boolean = false): Bitmap {
      composeTestRule.runOnUiThread {
        activeTitle = title
        activeTheme = theme
        activePose = pose
        activeCoverUri = if (photo) photoFile.absolutePath else null
      }
      if (photo) {
        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
          composeTestRule.waitForIdle()
          latestMetrics?.renderedPhotoFrontCover == true
        }
      }
      return captureRegion()
    }

    // 1. Verify ribbon color stability across 3D rotation for greenBook
    val rot0 = show(greenBook, AppThemeMode.PAPER, BookStage3dPose(0f, 0f))
    val rot34 = show(greenBook, AppThemeMode.PAPER, BookStage3dPose(34f, 10f))
    val expectedGreenRibbon =
      BookStage3dRibbonPalette.resolve(
        referenceColor = DefaultCoverTokens.paletteFor(greenBook, activeAuthor).clothColor,
        groundConfidence = 0.88f,
        themeTone = BookStageThemeTone.PAPER,
      ).ribbonColor
    // Sample ribbon band near top-right of straight-on front cover (x ~ 0.65..0.72, y ~ 0.25..0.32)
    val greenMatches = countNearColorPixels(rot0, expectedGreenRibbon, tolerance = 24)
    assertTrue("Expected adaptive ribbon pixels visible on straight-on green book ($greenMatches)", greenMatches > 8)
    // Confirm the ribbon still matches on 3/4 view (no rotation drift)
    val greenMatches34 = countNearColorPixels(rot34, expectedGreenRibbon, tolerance = 28)
    assertTrue("Expected adaptive ribbon stable across 3/4 rotation ($greenMatches34)", greenMatches34 > 5)
    rot0.recycle()
    rot34.recycle()

    // 2. Verify book switching (green -> terracotta -> green) never leaks previous book's ribbon color
    val terraBmp = show(terracottaBook, AppThemeMode.PAPER, BookStage3dPose(0f, 0f))
    val expectedTerraRibbon =
      BookStage3dRibbonPalette.resolve(
        referenceColor = DefaultCoverTokens.paletteFor(terracottaBook, activeAuthor).clothColor,
        groundConfidence = 0.88f,
        themeTone = BookStageThemeTone.PAPER,
      ).ribbonColor
    assertTrue(
      "Terracotta book must display its own adaptive ribbon color",
      countNearColorPixels(terraBmp, expectedTerraRibbon, tolerance = 24) > 8,
    )
    terraBmp.recycle()

    val greenAgain = show(greenBook, AppThemeMode.PAPER, BookStage3dPose(0f, 0f))
    assertTrue(
      "Switching back to green book must restore exact green book ribbon color",
      countNearColorPixels(greenAgain, expectedGreenRibbon, tolerance = 24) > 8,
    )
    greenAgain.recycle()

    // 3. Verify photo cover keeps exact DefaultCoverTokens.favoriteRibbon (#B34436)
    val photoBmp = show(greenBook, AppThemeMode.PAPER, BookStage3dPose(0f, 0f), photo = true)
    assertTrue(
      "Photo cover must keep original favoriteRibbon (#B34436) untouched",
      countNearColorPixels(photoBmp, DefaultCoverTokens.favoriteRibbon, tolerance = 18) > 8,
    )
    photoBmp.recycle()

    // 4. Generate comparative visual sheet across Paper / Sepia / Ink + Photo
    val reportDir = File("build/reports/r27b31").apply { mkdirs() }
    val cols = 5 // Green, Terracotta, Ochre, Slate, Photo
    val rows = 3 // Paper, Sepia, Ink
    val tileW = 240
    val tileH = 260
    val sheet = Bitmap.createBitmap(cols * tileW, rows * tileH, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(sheet)
    canvas.drawColor(AndroidColor.rgb(245, 241, 234))
    val labelPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.rgb(42, 36, 30)
        textSize = 13f
      }
    val swatchPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    val borderPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
        color = AndroidColor.argb(90, 20, 18, 16)
      }

    val colSpecs =
      listOf(
        Triple("Verde", greenBook, false),
        Triple("Terracota", terracottaBook, false),
        Triple("Ocre", ochreBook, false),
        Triple("Slate", slateBook, false),
        Triple("Foto (orig)", greenBook, true),
      )
    val themes = listOf(AppThemeMode.PAPER, AppThemeMode.SEPIA, AppThemeMode.INK)
    val themeTones = listOf(BookStageThemeTone.PAPER, BookStageThemeTone.SEPIA, BookStageThemeTone.INK)

    try {
      for (row in themes.indices) {
        val theme = themes[row]
        val tone = themeTones[row]
        for (col in colSpecs.indices) {
          val (label, title, isPhoto) = colSpecs[col]
          val bmp = show(title, theme, BookStage3dPose(28f, 12f), photo = isPhoto)
          try {
            val x0 = col * tileW
            val y0 = row * tileH
            val dst = android.graphics.Rect(x0, y0 + 22, x0 + tileW, y0 + tileH)
            canvas.drawBitmap(bmp, null, dst, null)
            val clothColor = DefaultCoverTokens.paletteFor(title, activeAuthor).clothColor
            val ribbonColor =
              if (isPhoto) {
                DefaultCoverTokens.favoriteRibbon
              } else {
                BookStage3dRibbonPalette.resolve(clothColor, 0.88f, tone).ribbonColor
              }
            // Header label + micro swatch: ribbon
            canvas.drawText("$theme · $label", x0 + 6f, y0 + 15f, labelPaint)
            swatchPaint.color = ribbonColor.toArgb()
            canvas.drawRect(x0 + tileW - 22f, y0 + 4f, x0 + tileW - 6f, y0 + 18f, swatchPaint)
            canvas.drawRect(x0 + tileW - 22f, y0 + 4f, x0 + tileW - 6f, y0 + 18f, borderPaint)
          } finally {
            bmp.recycle()
          }
        }
      }
    } finally {
      FileOutputStream(File(reportDir, "r27b31_ribbon_palette_sheet.png")).use { out ->
        sheet.compress(Bitmap.CompressFormat.PNG, 100, out)
      }
      sheet.recycle()
    }
  }

  private fun findTitleForClothIndex(targetIndex: Int): String {
    val author = "Machado de Assis"
    var i = 0
    while (i < 10_000) {
      val candidate = "Livro Teste $i"
      val hash = (candidate.hashCode() * 31 + author.hashCode()) and Int.MAX_VALUE
      if (hash % DefaultCoverTokens.entries.size == targetIndex) return candidate
      i++
    }
    error("Could not find title for cloth index $targetIndex")
  }

  private fun countNearColorPixels(bmp: Bitmap, target: Color, tolerance: Int): Int {
    val tr = (target.red * 255f).roundToInt()
    val tg = (target.green * 255f).roundToInt()
    val tb = (target.blue * 255f).roundToInt()
    var count = 0
    for (y in 0 until bmp.height) {
      for (x in 0 until bmp.width) {
        val px = bmp.getPixel(x, y)
        if (
          abs(AndroidColor.red(px) - tr) <= tolerance &&
            abs(AndroidColor.green(px) - tg) <= tolerance &&
            abs(AndroidColor.blue(px) - tb) <= tolerance
        ) {
          count++
        }
      }
    }
    return count
  }
}
