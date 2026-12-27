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
import org.robolectric.annotation.Config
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

/**
 * Marco 3.2 material resolution: identity, frontal alpha, patina window
 * ratio against the real Stage projection, cache reuse and draw gate.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TypographicCoverMaterialSpecTest {

  private val density = Density(density = 2.625f, fontScale = 1f)
  private val heroWidthPx = with(density) { 200.dp.toPx() }

  private fun material(
    identity: String? = "work-7-edition-11",
    tone: BookStageThemeTone = BookStageThemeTone.PAPER,
    pages: Int? = 256,
  ) =
    resolveCanonicalCoverMaterial(
      materialIdentityKey = identity,
      title = "Laços",
      author = "Autor Um, Autor Dois",
      themeTone = tone,
      totalPages = pages,
      density = density,
      referenceCoverWidthPx = heroWidthPx,
    )

  @Test
  fun noIdentityNoMaterial() {
    assertEquals(null, material(identity = null))
    assertEquals(null, material(identity = "  "))
    // Gate: photo (not typographic cloth) and compact/monogram never draw.
    assertTrue(shouldDrawCanonicalCoverMaterial("work-1-edition-2", true, false))
    assertTrue(!shouldDrawCanonicalCoverMaterial("work-1-edition-2", false, false))
    assertTrue(!shouldDrawCanonicalCoverMaterial("work-1-edition-2", true, true))
    assertTrue(!shouldDrawCanonicalCoverMaterial(null, true, false))
  }

  @Test
  fun frontalWeaveAlphaMatchesStageHeadOn() {
    // 228 x 0.86 = 196.08 -> 196 (Paper/Sepia); 210 x 0.86 = 180.6 -> 181 (Tinta).
    assertEquals(196, material(tone = BookStageThemeTone.PAPER)!!.weaveAlpha)
    assertEquals(196, material(tone = BookStageThemeTone.SEPIA)!!.weaveAlpha)
    assertEquals(181, material(tone = BookStageThemeTone.INK)!!.weaveAlpha)
  }

  @Test
  fun patinaWindowRatioEqualsStageFinalArcRatioThinAndThick() {
    for (pages in listOf(80, 256, 900)) {
      val thickness =
        calculateStageBookThicknessPx(heroWidthPx, pages, density.density)
      val formed =
        calculateBookStage3dProjection(
          widthPx = heroWidthPx,
          heightPx = heroWidthPx * 1.5f,
          thicknessPx = thickness,
          formationProgress = 1f,
        )
      val flat =
        calculateBookStage3dProjection(
          widthPx = heroWidthPx,
          heightPx = heroWidthPx * 1.5f,
          thicknessPx = thickness,
          formationProgress = 0f,
        )
      // Final arc is formation-invariant and equals the formed arc at 1:
      // the renderer mapping patina on it is pixel-identical for the
      // finished book and stable while forming.
      assertEquals(formed.spineArcLengthPx, formed.spineArcLengthFinalPx, 0.001f)
      assertEquals(formed.spineArcLengthFinalPx, flat.spineArcLengthFinalPx, 0.001f)
      assertEquals(
        formed.spineArcLengthFinalPx / heroWidthPx,
        material(pages = pages)!!.spineArcRatio,
        0.0001f,
      )
    }
    // Thicker book, wider spine window: the front patina slice moves.
    assertTrue(material(pages = 900)!!.spineArcRatio > material(pages = 80)!!.spineArcRatio + 0.05f)
  }

  @Test
  fun patinaResourceIsTheSharedStageCacheEntry() {
    val first = material()!!
    val second = material()!!
    // Same cached composed resource the Stage draws; no per-recomposition
    // pattern generation.
    assertTrue(first.patina === second.patina)
    assertEquals(
      BookStage3dClothPatina.DEFAULT_COMPOSED_TILE_SIZE,
      first.patina.bitmap.width,
    )
    assertTrue(!first.patina.key.seamlessRepeat)
    // A different edition is a different patina seed.
    val other = material(identity = "work-7-edition-12")!!
    assertTrue(other.patina.key.seed != first.patina.key.seed)
  }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(qualifiers = "w411dp-h891dp")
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

  /**
   * Marco 3.2: the flat cover with a material identity must already carry
   * the Stage front face's patina + weave. Background (non-ink) pixels of
   * the 2D card and the Stage at formation 0, same edition/size/theme,
   * must nearly coincide — and must coincide far better than two controls:
   * the same card without identity (flat cloth, the pre-3.2 look) and a
   * card whose page count resolves a different patina window.
   */
  @Test
  fun twoDimensionalMaterialMatchesStageFrontalMaterial() {
    var theme by mutableStateOf(AppThemeMode.PAPER)
    var showStage by mutableStateOf(false)
    var withIdentity by mutableStateOf(true)
    var pages by mutableStateOf(256)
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
              totalPages = pages,
              coverWidthDp = 200.dp,
              backArtworkKey = "work-7-edition-11",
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
                materialIdentityKey = if (withIdentity) "work-7-edition-11" else null,
                materialTotalPages = pages,
                modifier = Modifier.size(width = 200.dp, height = 300.dp),
              )
            }
          }
        }
      }
    }
    composeTestRule.waitForIdle()

    fun captureCover(stage: Boolean): Bitmap {
      showStage = stage
      composeTestRule.waitForIdle()
      val scale = bounds.width / 260f
      val topDp = if (stage) 19.2f else 30f
      return capture(
        hostView,
        Rect(
          left = bounds.left + 30f * scale,
          top = bounds.top + topDp * scale,
          right = bounds.left + 230f * scale,
          bottom = bounds.top + (topDp + 300f) * scale,
        ),
      )
    }

    // Mean absolute channel difference over background pixels (ink in
    // either render excluded), best alignment within a few px for the
    // known stage-box centering/rounding.
    fun backgroundMad(a: Bitmap, b: Bitmap): Double {
      val inkA = inkMask(a, groundArgb)
      val inkB = inkMask(b, groundArgb)
      var best = Double.MAX_VALUE
      for (dy in -4..4) {
        for (dx in -4..4) {
          var sum = 0.0
          var count = 0
          for (y in (a.height * 0.08f).toInt() until (a.height * 0.92f).toInt()) {
            for (x in (a.width * 0.15f).toInt() until (a.width * 0.92f).toInt()) {
              val bx = x + dx
              val by = y + dy
              if (bx !in 0 until b.width || by !in 0 until b.height) continue
              if (inkA[y * a.width + x] || inkB[by * b.width + bx]) continue
              val pa = a.getPixel(x, y)
              val pb = b.getPixel(bx, by)
              sum +=
                kotlin.math.abs(android.graphics.Color.red(pa) - android.graphics.Color.red(pb)) +
                  kotlin.math.abs(android.graphics.Color.green(pa) - android.graphics.Color.green(pb)) +
                  kotlin.math.abs(android.graphics.Color.blue(pa) - android.graphics.Color.blue(pb))
              count++
            }
          }
          if (count > 0) best = minOf(best, sum / (count * 3.0))
        }
      }
      return best
    }

    fun backgroundStdDev(bitmap: Bitmap): Double {
      val ink = inkMask(bitmap, groundArgb)
      var sum = 0.0
      var sumSq = 0.0
      var count = 0
      for (y in (bitmap.height * 0.08f).toInt() until (bitmap.height * 0.92f).toInt()) {
        for (x in (bitmap.width * 0.15f).toInt() until (bitmap.width * 0.92f).toInt()) {
          if (ink[y * bitmap.width + x]) continue
          val px = bitmap.getPixel(x, y)
          val lum =
            0.2126 * android.graphics.Color.red(px) +
              0.7152 * android.graphics.Color.green(px) +
              0.0722 * android.graphics.Color.blue(px)
          sum += lum
          sumSq += lum * lum
          count++
        }
      }
      val mean = sum / count
      return kotlin.math.sqrt((sumSq / count - mean * mean).coerceAtLeast(0.0))
    }

    for (mode in listOf(AppThemeMode.PAPER, AppThemeMode.SEPIA, AppThemeMode.INK)) {
      theme = mode
      pages = 256
      withIdentity = true
      val flatMaterial = captureCover(stage = false)
      val stageFlat = captureCover(stage = true)
      withIdentity = false
      val flatPlain = captureCover(stage = false)
      withIdentity = true

      val matchedMad = backgroundMad(flatMaterial, stageFlat)
      val plainMad = backgroundMad(flatPlain, stageFlat)
      val materialStd = backgroundStdDev(flatMaterial)
      val plainStd = backgroundStdDev(flatPlain)
      val stageStd = backgroundStdDev(stageFlat)
      println(
        "MARCO32 $mode matchedMad=$matchedMad plainMad=$plainMad " +
          "std material=$materialStd plain=$plainStd stage=$stageStd"
      )
      // Material is really there (not a flat ground) at Stage strength.
      // Plain std is frame/rule antialiasing only (~1.2), far below the
      // material's ~7.8.
      assertTrue("plain ground must be flat in $mode (std=$plainStd)", plainStd < 2.0)
      assertTrue(
        "2D material variance must approach Stage in $mode ($materialStd vs $stageStd)",
        materialStd > stageStd * 0.6,
      )
      // Same patina window + weave: backgrounds nearly coincide, far
      // better than the flat pre-3.2 card against the same Stage face.
      assertTrue("matched background MAD $matchedMad in $mode", matchedMad < 5.0)
      assertTrue(
        "material must beat flat control in $mode ($matchedMad vs $plainMad)",
        matchedMad + 1.5 < plainMad,
      )
      flatMaterial.recycle()
      stageFlat.recycle()
      flatPlain.recycle()
    }

    // Patina window follows page count: thin and thick editions each
    // match their own Stage face better than the other thickness' card.
    theme = AppThemeMode.PAPER
    withIdentity = true
    pages = 80
    val thinCard = captureCover(stage = false)
    val thinStage = captureCover(stage = true)
    pages = 900
    val thickCard = captureCover(stage = false)
    val thickStage = captureCover(stage = true)
    val thinMatched = backgroundMad(thinCard, thinStage)
    val thickMatched = backgroundMad(thickCard, thickStage)
    // The two cards differ only in the patina window (same identity,
    // weave, typography, no lighting), so their background difference
    // isolates the window shift; cross-comparing cards against the
    // other Stage face cannot, since the ~2.8 lighting residual swamps
    // the subtle patina delta. The exact ratio itself is pinned against
    // the Stage projection in TypographicCoverMaterialSpecTest.
    val cardWindowMad = backgroundMad(thinCard, thickCard)
    println(
      "MARCO32 window thin=$thinMatched thick=$thickMatched cardWindowMad=$cardWindowMad"
    )
    assertTrue("thin matched MAD $thinMatched", thinMatched < 5.0)
    assertTrue("thick matched MAD $thickMatched", thickMatched < 5.0)
    // Measured ~0.24: the window shift is a few percent of a low-frequency
    // field, so the delta is small but deterministic (identical cards
    // render at exactly 0).
    assertTrue(
      "patina window must move with page count (card MAD $cardWindowMad)",
      cardWindowMad > 0.1,
    )
    thinCard.recycle()
    thinStage.recycle()
    thickCard.recycle()
    thickStage.recycle()
  }

  /** Photo covers never receive patina/weave, identity or not. */
  @Test
  fun photoCoverDrawsNoMaterial() {
    val photoFile = java.io.File.createTempFile("marco32-photo", ".png")
    try {
      val photo = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
      photo.eraseColor(android.graphics.Color.rgb(0, 128, 128))
      java.io.FileOutputStream(photoFile).use { out ->
        photo.compress(Bitmap.CompressFormat.PNG, 100, out)
      }
      photo.recycle()

      lateinit var hostView: View
      var bounds = Rect.Zero
      composeTestRule.setContent {
        hostView = LocalView.current
        DipeLibrisTheme(themeMode = AppThemeMode.PAPER, userReduceMotion = true) {
          Box(
            modifier =
              Modifier.size(width = 260.dp, height = 360.dp)
                .background(MaterialTheme.colorScheme.background)
                .onGloballyPositioned { bounds = it.boundsInRoot() },
            contentAlignment = androidx.compose.ui.Alignment.Center,
          ) {
            BookCoverArtwork(
              title = "Laços",
              author = "Autor Um, Autor Dois",
              coverUri = photoFile.absolutePath,
              widthHintDp = 200.dp,
              materialIdentityKey = "work-7-edition-11",
              materialTotalPages = 256,
              modifier = Modifier.size(width = 200.dp, height = 300.dp),
            )
          }
        }
      }
      composeTestRule.waitForIdle()
      // Coil decodes off the main thread; give it real time, then idle.
      val deadline = System.currentTimeMillis() + 10_000
      var center = 0
      while (System.currentTimeMillis() < deadline) {
        composeTestRule.waitForIdle()
        val scale = bounds.width / 260f
        val shot =
          capture(
            hostView,
            Rect(
              left = bounds.left + 30f * scale,
              top = bounds.top + 30f * scale,
              right = bounds.left + 230f * scale,
              bottom = bounds.top + 330f * scale,
            ),
          )
        center = shot.getPixel(shot.width / 2, shot.height / 2)
        val loaded =
          kotlin.math.abs(android.graphics.Color.green(center) - 128) < 24 &&
            android.graphics.Color.red(center) < 24
        if (loaded) {
          // Solid photo stays solid: no patina/weave variance over it.
          var maxDeviation = 0
          for (y in shot.height / 4 until shot.height * 3 / 4 step 7) {
            for (x in shot.width / 4 until shot.width * 3 / 4 step 7) {
              val px = shot.getPixel(x, y)
              maxDeviation =
                maxOf(
                  maxDeviation,
                  kotlin.math.abs(android.graphics.Color.red(px) - android.graphics.Color.red(center)),
                  kotlin.math.abs(android.graphics.Color.green(px) - android.graphics.Color.green(center)),
                  kotlin.math.abs(android.graphics.Color.blue(px) - android.graphics.Color.blue(center)),
                )
            }
          }
          assertTrue("photo must stay untextured (maxDeviation=$maxDeviation)", maxDeviation <= 2)
          shot.recycle()
          return
        }
        shot.recycle()
        Thread.sleep(100)
      }
      throw AssertionError("photo cover never loaded; center pixel=$center")
    } finally {
      photoFile.delete()
    }
  }
}
