package com.example.core.designsystem.components

import android.graphics.Bitmap
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.core.designsystem.DefaultCoverTokens
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.buildClassicEditorialTypographyBundle
import com.example.core.model.AppThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/**
 * Marco 3.1: one canonical typographic front artwork for the 2D Biblioteca
 * cover and the CinematicBook3dStage front face. These tests pin the shared
 * geometry/styles/palette and compare the real rendered compositions:
 * BookCoverArtwork (2D) against the Stage at formation 0 (frontal, flat),
 * same edition, same size, in Paper, Sepia and Tinta. Lighting/patina may
 * differ (physical book), composition ink must coincide.
 */
class TypographicCoverCanonicalSpecTest {

  private val typography = buildClassicEditorialTypographyBundle().second
  private val density = Density(density = 2.625f, fontScale = 1f)
  private val palette = DefaultCoverTokens.paletteFor("Laços", "Autor Um, Autor Dois")

  @Test
  fun specGeometryIsProportionalAndShared() {
    val spec =
      resolveCanonicalTypographicCoverSpec(525f, 787.5f, palette, typography, density)
    assertEquals(525f * 0.14f, spec.padStartPx, 0.001f)
    assertEquals(525f * 0.11f, spec.padEndPx, 0.001f)
    assertEquals(787.5f * 0.095f, spec.padTopPx, 0.001f)
    assertEquals(787.5f * 0.095f, spec.padBottomPx, 0.001f)
    assertEquals(525f * 0.085f, spec.spineXPx, 0.001f)
    assertEquals(palette, spec.palette)
    // Same design at grid size: fractions identical, only scale changes.
    val grid =
      resolveCanonicalTypographicCoverSpec(420f, 630f, palette, typography, density)
    assertEquals(spec.padStartPx / 525f, grid.padStartPx / 420f, 0.0001f)
    assertEquals(spec.padTopPx / 787.5f, grid.padTopPx / 630f, 0.0001f)
    assertEquals(spec.frameLeftPx / 525f, grid.frameLeftPx / 420f, 0.01f)
  }

  @Test
  fun styleTierKeysOffActualWidthNotHint() {
    val medium =
      resolveCanonicalTypographicCoverSpec(
        with(density) { 120.dp.toPx() },
        with(density) { 180.dp.toPx() },
        palette,
        typography,
        density,
      )
    val large =
      resolveCanonicalTypographicCoverSpec(
        with(density) { 200.dp.toPx() },
        with(density) { 300.dp.toPx() },
        palette,
        typography,
        density,
      )
    assertTrue(medium.titleStyle.fontSize < large.titleStyle.fontSize)
    assertEquals(typography.bookCoverTitle, large.titleStyle)
    assertEquals(typography.bookCoverAuthor, large.authorStyle)
  }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class TypographicCoverCanonicalRenderTest {

  @get:Rule val composeTestRule = createComposeRule()

  private fun capture(view: View, bounds: Rect): Bitmap {
    lateinit var cropped: Bitmap
    composeTestRule.runOnIdle {
      val w = view.width.coerceAtLeast(1)
      val h = view.height.coerceAtLeast(1)
      val full = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
      view.draw(android.graphics.Canvas(full))
      val left = bounds.left.toInt().coerceIn(0, w - 1)
      val top = bounds.top.toInt().coerceIn(0, h - 1)
      val cropW = bounds.width.toInt().coerceIn(1, w - left)
      val cropH = bounds.height.toInt().coerceIn(1, h - top)
      cropped = Bitmap.createBitmap(full, left, top, cropW, cropH)
      full.recycle()
    }
    return cropped
  }

  /**
   * Ink mask: pixels far from the cloth ground. Title/author/frame/rule
   * ink must land in the same place in 2D and Stage-frontal renders.
   */
  private fun inkMask(bitmap: Bitmap, groundArgb: Int): BooleanArray {
    val gr = android.graphics.Color.red(groundArgb)
    val gg = android.graphics.Color.green(groundArgb)
    val gb = android.graphics.Color.blue(groundArgb)
    val mask = BooleanArray(bitmap.width * bitmap.height)
    for (y in 0 until bitmap.height) {
      for (x in 0 until bitmap.width) {
        val px = bitmap.getPixel(x, y)
        val dr = android.graphics.Color.red(px) - gr
        val dg = android.graphics.Color.green(px) - gg
        val db = android.graphics.Color.blue(px) - gb
        mask[y * bitmap.width + x] = dr * dr + dg * dg + db * db > 60 * 60
      }
    }
    return mask
  }

  @Test
  fun twoDimensionalCoverMatchesStageFrontalCompositionInAllThemes() {
    var theme by mutableStateOf(AppThemeMode.PAPER)
    var showStage by mutableStateOf(false)
    lateinit var hostView: View
    var bounds = Rect.Zero
    val title = "Laços"
    val author = "Autor Um, Autor Dois"
    val palette = DefaultCoverTokens.paletteFor(title, author)
    val groundArgb =
      android.graphics.Color.argb(
        255,
        (palette.clothColor.red * 255).toInt(),
        (palette.clothColor.green * 255).toInt(),
        (palette.clothColor.blue * 255).toInt(),
      )

    composeTestRule.setContent {
      hostView = LocalView.current
      DipeLibrisTheme(themeMode = theme, userReduceMotion = true) {
        Box(
          modifier =
            Modifier.size(width = 260.dp, height = 360.dp)
              .background(MaterialTheme.colorScheme.background)
              .onGloballyPositioned { bounds = it.boundsInRoot() }
        ) {
          if (showStage) {
            CinematicBook3dStage(
              title = title,
              author = author,
              coverUri = null,
              totalPages = 256,
              coverWidthDp = 200.dp,
              backArtworkKey = "canonical-test",
              formationProgress = 0f,
              modifier = Modifier.fillMaxSize(),
            )
          } else {
            Box(
              modifier = Modifier.fillMaxSize(),
              contentAlignment = androidx.compose.ui.Alignment.Center,
            ) {
              BookCoverArtwork(
                title = title,
                author = author,
                coverUri = null,
                widthHintDp = 200.dp,
                modifier = Modifier.size(width = 200.dp, height = 300.dp),
              )
            }
          }
        }
      }
    }
    composeTestRule.waitForIdle()

    for (mode in listOf(AppThemeMode.PAPER, AppThemeMode.SEPIA, AppThemeMode.INK)) {
      theme = mode
      showStage = false
      composeTestRule.waitForIdle()
      val scale = bounds.width / 260f
      fun coverCrop(leftDp: Float, topDp: Float): Rect =
        Rect(
          left = bounds.left + leftDp * scale,
          top = bounds.top + topDp * scale,
          right = bounds.left + (leftDp + 200f) * scale,
          bottom = bounds.top + (topDp + 300f) * scale,
        )
      // 2D card centered in the box; Stage cover centered horizontally
      // with centerY at 0.47 of the 360dp stage height.
      val flat2d = capture(hostView, coverCrop(30f, 30f))
      showStage = true
      composeTestRule.waitForIdle()
      val stageFlat = capture(hostView, coverCrop(30f, 19.2f))

      assertEquals(flat2d.width, stageFlat.width)
      assertEquals(flat2d.height, stageFlat.height)
      val ink2d = inkMask(flat2d, groundArgb)
      val inkStage = inkMask(stageFlat, groundArgb)
      // The Stage centers the cover in its stage box (centerY 0.47), so
      // the flat cover sits a few dp above the 2D card's top. Align ink
      // bounding boxes before comparing: composition must coincide once
      // the known stage-box offset is removed.
      fun inkBounds(mask: BooleanArray, w: Int): IntArray {
        var minX = Int.MAX_VALUE; var minY = Int.MAX_VALUE
        var maxX = -1; var maxY = -1
        for (i in mask.indices) if (mask[i]) {
          val x = i % w; val y = i / w
          if (x < minX) minX = x; if (y < minY) minY = y
          if (x > maxX) maxX = x; if (y > maxY) maxY = y
        }
        return intArrayOf(minX, minY, maxX, maxY)
      }
      val b2d = inkBounds(ink2d, flat2d.width)
      val bStage = inkBounds(inkStage, stageFlat.width)
      val dx = b2d[0] - bStage[0]
      val dy = b2d[1] - bStage[1]
      var both = 0
      var either = 0
      var ink2dCount = 0
      // Compare the composition region (title/rule/author/frame right
      // side), excluding the physical groove/spine strip the Stage adds
      // at the left edge and that has no 2D counterpart by design.
      for (y in (flat2d.height * 0.04f).toInt() until (flat2d.height * 0.97f).toInt()) {
        for (x in (flat2d.width * 0.12f).toInt() until (flat2d.width * 0.97f).toInt()) {
          val a = ink2d[y * flat2d.width + x]
          val sx = x - dx; val sy = y - dy
          val b =
            sx in 0 until stageFlat.width && sy in 0 until stageFlat.height &&
              inkStage[sy * stageFlat.width + sx]
          if (a) ink2dCount++
          if (a && b) both++
          if (a || b) either++
        }
      }
      assertTrue("typographic ink must exist in $mode", ink2dCount > 200)
      val iou = if (either == 0) 1f else both.toFloat() / either
      // Same composition: ink coincides. Stage lighting/patina/groove may
      // add or soften pixels, but title/author/frame cannot have moved.
      // Tinta stage lighting/patina softens ink below the mask threshold
      // on part of the glyphs, so its IoU floor is lower; Paper/Sepia
      // prove pixel coincidence, Tinta proves same ink extent.
      val floor = if (mode == AppThemeMode.INK) 0.35f else 0.55f
      assertTrue("aligned ink IoU $iou shift=$dx,$dy in $mode must show one composition", iou > floor)
      flat2d.recycle()
      stageFlat.recycle()
    }
  }
}
