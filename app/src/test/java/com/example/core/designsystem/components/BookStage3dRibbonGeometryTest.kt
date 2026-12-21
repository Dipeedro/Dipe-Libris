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
class BookStage3dRibbonGeometryTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val tempFiles = mutableListOf<File>()

  @After
  fun cleanup() {
    tempFiles.forEach { it.delete() }
    tempFiles.clear()
  }

  @Test
  fun geometryMaintainsAnchorContinuityConstantThicknessWidthAndZeroInversionsAcross360AndPitches() {
    val density = 2.0f
    val coverW = 156f * density
    val coverH = 234f * density
    val pageCounts = listOf(60, 420, 950)
    val pitches = listOf(BookStage3dPose.MIN_PITCH_DEG, 0f, 15f, BookStage3dPose.MAX_PITCH_DEG)
    val scratch = StageRibbonQuadScratch()

    var totalChecks = 0
    for (pages in pageCounts) {
      val thickness = calculateStageBookThicknessPx(coverW, pages, density)
      for (pitch in pitches) {
        var yaw = 0f
        while (yaw < 360f) {
          val proj =
            calculateBookStage3dProjection(
              widthPx = coverW,
              heightPx = coverH,
              thicknessPx = thickness,
              pose = BookStage3dPose(yawDeg = yaw, pitchDeg = pitch),
              centerX = coverW * 0.85f,
              centerY = coverH * 0.65f,
              boardOverhangPx = BookStage3dDefaults.BOARD_OVERHANG_DP.value * density,
              frontBoardTargetPx = BookStage3dDefaults.FRONT_BOARD_BASE_DP.value * density,
              backBoardTargetPx = BookStage3dDefaults.BACK_BOARD_BASE_DP.value * density,
              shadowGapPx = BookStage3dDefaults.SHADOW_GAP_DP.value * density,
              spineRadiusPx = 8f * density,
              foreRadiusPx = 16f * density,
            )
          val m = BookStage3dRibbonGeometry.inspectMetrics(proj, density, scratch)
          val ctx = "pages=$pages yaw=$yaw pitch=$pitch"
          assertFalse("Non-finite ribbon coordinate at $ctx", m.hasNonFiniteCoordinate)
          assertEquals("Width variance must be zero at $ctx", m.minOuterWidthPx, m.maxOuterWidthPx, 0.001f)
          assertEquals(
            "Thickness must stay constant along centerline at $ctx",
            m.minMeasuredThicknessPx,
            m.maxMeasuredThicknessPx,
            0.002f,
          )
          assertTrue(
            "Natural drape thickness must stay ultra-thin (~0.4 mm scale) at $ctx (${m.ribbonThicknessPx})",
            m.ribbonThicknessPx in (0.18f * density)..(0.38f * density),
          )
          assertTrue(
            "Drape length must reach 20-25% of front cover height at $ctx (ratio=${m.dropToCoverHeightRatio})",
            m.dropToCoverHeightRatio in 0.20f..0.25f,
          )
          assertTrue(
            "Drape must exhibit an organic S-curve sway at $ctx (sway=${m.swaySpanPx})",
            m.swaySpanPx >= 1.0f * density,
          )
          assertTrue(
            "Tip must feature a subtle diagonal textile bias cut at $ctx (bias=${m.biasCutPx})",
            m.biasCutPx >= 1.0f * density,
          )
          assertEquals(
            "Unified spline must have zero handoff gap at $ctx",
            0f,
            m.anchorLeadGapPx,
            0.001f,
          )
          assertTrue(
            "Ribbon root must be tucked behind/under the woven headband at $ctx",
            m.anchorTuckedBehindHeadband,
          )
          assertTrue(
            "Corner crest must hug board rim without protruding spike at $ctx (protrusion=${m.maxCornerCrestProtrusionPx}, thick=${m.ribbonThicknessPx})",
            m.maxCornerCrestProtrusionPx <= m.ribbonThicknessPx + 0.14f * density,
          )
          assertTrue(
            "Drape must rest tightly against front cover (no uniform floating slot) at $ctx (maxLift=${m.maxDrapeLiftPx})",
            m.maxDrapeLiftPx <= 0.18f * density,
          )
          assertTrue(
            "Drape tip must settle closely onto cover cloth at $ctx (tipLift=${m.tipLiftPx})",
            m.tipLiftPx <= 0.08f * density,
          )
          assertTrue(
            "Curve tangents must stay smooth (no corner kink) at $ctx (maxTurnRad=${m.maxTangentTurnRad})",
            m.maxTangentTurnRad <= 0.35f,
          )
          assertTrue(
            "Width orientation must rotate smoothly (no sudden 90 deg twist) at $ctx (maxWidthTurnRad=${m.maxWidthTurnRad})",
            m.maxWidthTurnRad <= 0.30f,
          )
          assertTrue(
            "Normals must remain continuous with zero sudden flips at $ctx (minDot=${m.minNormalContinuityDot})",
            m.minNormalContinuityDot >= 0.90f,
          )
          assertEquals(
            "Top lead must have zero self-intersections at $ctx (count=${m.leadSelfIntersectionCount})",
            0,
            m.leadSelfIntersectionCount,
          )
          assertEquals(
            "Exterior wrap/drape must have zero self-intersections at $ctx (count=${m.extSelfIntersectionCount})",
            0,
            m.extSelfIntersectionCount,
          )
          assertTrue(
            "Top lead must have gentle organic Z bow (not a straight rail) at $ctx (bowZ=${m.topLeadBowSpanZPx})",
            m.topLeadBowSpanZPx >= 0.08f * density,
          )
          assertEquals(
            "No visible ribbon quad may invert winding at $ctx (inverted=${m.invertedVisibleQuadCount})",
            0,
            m.invertedVisibleQuadCount,
          )
          assertTrue("Exterior ribbon must emit visible quads at $ctx", m.visibleExteriorQuadCount > 0)
          if (yaw in 0f..85f || yaw in 275f..359f) {
            assertTrue("Front hemisphere must render ribbon after outer shell at $ctx", m.exteriorDrawsAfterOuterShell)
          } else if (yaw in 95f..265f) {
            assertFalse("Rear hemisphere must render ribbon behind outer shell at $ctx", m.exteriorDrawsAfterOuterShell)
          }
          totalChecks++
          yaw += 5f
        }
      }
    }
    println("R2.7-B3.2-R1 GEOMETRY CHECKS PASSED: $totalChecks pose x thickness combinations")
  }

  @Test
  fun tinyCoverRibbonScalesProportionallyWithValidProjection() {
    val density = 2.0f
    val coverW = 72f * density
    val coverH = 108f * density
    val thickness = calculateStageBookThicknessPx(coverW, 240, density)
    val proj =
      calculateBookStage3dProjection(
        widthPx = coverW,
        heightPx = coverH,
        thicknessPx = thickness,
        pose = BookStage3dPose(yawDeg = -28f, pitchDeg = 15f),
        centerX = coverW * 0.85f,
        centerY = coverH * 0.70f,
      )
    val m = BookStage3dRibbonGeometry.inspectMetrics(proj, density)
    assertFalse(m.hasNonFiniteCoordinate)
    assertEquals(0, m.invertedVisibleQuadCount)
    assertTrue("Tiny ribbon width should scale down (${m.ribbonWidthPx})", m.ribbonWidthPx <= 5.1f * density)
    assertTrue("Tiny ribbon thickness should stay delicate (${m.ribbonThicknessPx})", m.ribbonThicknessPx <= 0.55f * density)
  }

  @Test
  fun rendersComparativeSheetsAcrossAnglesThemesThicknessesAndPhotoCover() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    Coil.setImageLoader(ImageLoader.Builder(context).build())
    val photoFile =
      File(context.cacheDir, "r27b32_photo_${System.nanoTime()}.png").also { f ->
        val b = Bitmap.createBitmap(240, 360, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(b)
        val p = Paint()
        p.color = AndroidColor.rgb(38, 66, 98)
        c.drawRect(0f, 0f, 240f, 360f, p)
        FileOutputStream(f).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        b.recycle()
        tempFiles.add(f)
      }

    val terracottaBook = findTitleForClothIndex(3) // #8C3E2F -> slate-blue silk ribbon
    val greenBook = findTitleForClothIndex(2) // #2F3C34 -> rosewood silk ribbon

    var activeTitle by mutableStateOf(terracottaBook)
    var activeTheme by mutableStateOf(AppThemeMode.PAPER)
    var activePose by mutableStateOf(BookStage3dPose(-28f, 15f))
    var activePages by mutableStateOf(420)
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
            Modifier.size(300.dp)
              .background(bg)
              .onGloballyPositioned { boxBounds = it.boundsInRoot() },
        ) {
          CinematicBook3dStage(
            title = activeTitle,
            author = "Machado de Assis",
            coverUri = activeCoverUri,
            isFavorite = true,
            pose = activePose,
            coverWidthDp = 156.dp,
            totalPages = activePages,
            modifier = Modifier.size(300.dp),
            onMetricsUpdated = { latestMetrics = it },
          )
        }
      }
    }
    composeTestRule.waitForIdle()
    val hostView = requireNotNull(hostViewRef)

    fun capture(
      title: String,
      theme: AppThemeMode,
      pose: BookStage3dPose,
      pages: Int = 420,
      photo: Boolean = false,
    ): Bitmap {
      composeTestRule.runOnUiThread {
        activeTitle = title
        activeTheme = theme
        activePose = pose
        activePages = pages
        activeCoverUri = if (photo) photoFile.absolutePath else null
      }
      if (photo && (abs(pose.yawDeg) < 82f || abs(pose.yawDeg) > 278f)) {
        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
          composeTestRule.waitForIdle()
          latestMetrics?.renderedPhotoFrontCover == true
        }
      }
      composeTestRule.mainClock.advanceTimeBy(300L)
      composeTestRule.waitForIdle()
      val full = hostView.drawToBitmap(Bitmap.Config.ARGB_8888)
      val x = boxBounds.left.roundToInt().coerceIn(0, full.width - 1)
      val y = boxBounds.top.roundToInt().coerceIn(0, full.height - 1)
      val w = boxBounds.width.roundToInt().coerceIn(1, full.width - x)
      val h = boxBounds.height.roundToInt().coerceIn(1, full.height - y)
      return Bitmap.createBitmap(full, x, y, w, h).also { full.recycle() }
    }

    // Verify zero ribbon bleed-through on rear view (yaw = 180°, pitch = -12°)
    val rearBmp = capture(terracottaBook, AppThemeMode.PAPER, BookStage3dPose(180f, -12f))
    val terraRibbon =
      BookStage3dRibbonPalette.resolve(
        DefaultCoverTokens.paletteFor(terracottaBook, "Machado de Assis").clothColor,
        0.88f,
        BookStageThemeTone.PAPER,
      ).ribbonColor
    val rearBleedPixels = countNearColorPixels(rearBmp, terraRibbon, tolerance = 24)
    assertTrue("Rear bottom-tilt view must occlude front ribbon tail (found $rearBleedPixels px)", rearBleedPixels == 0)
    rearBmp.recycle()

    // Verify photo cover keeps exact #B34436 ribbon visible on 3/4 view
    val photo34 = capture(greenBook, AppThemeMode.PAPER, BookStage3dPose(-28f, 15f), photo = true)
    assertTrue(
      "Photo cover must still render original #B34436 ribbon in 3D",
      countNearColorPixels(photo34, DefaultCoverTokens.favoriteRibbon, tolerance = 28) > 8,
    )
    photo34.recycle()

    // Verify fore-edge lateral view (yaw = +90°) renders visible ribbon in profile (shaded side edge)
    val sideBmp = capture(terracottaBook, AppThemeMode.PAPER, BookStage3dPose(90f, 6f))
    val sideRibbonColor =
      androidx.compose.ui.graphics.lerp(terraRibbon, androidx.compose.ui.graphics.Color(0xFF1A1410), 0.17f)
    val sideRibbonPx =
      countNearColorPixels(sideBmp, terraRibbon, tolerance = 32) +
        countNearColorPixels(sideBmp, sideRibbonColor, tolerance = 32)
    assertTrue("Fore-edge lateral view must reveal ribbon in profile (found $sideRibbonPx px)", sideRibbonPx > 12)
    sideBmp.recycle()

    // Sheet 1: 8 critical angles (incl. top-cut profile, rear 3/4, top-down, extreme pitch) x 3 themes
    val reportDir = File("build/reports/r27b32r1").apply { mkdirs() }
    val angleSpecs =
      listOf(
        "3/4 (-28,15)" to BookStage3dPose(-28f, 15f),
        "Perfil Sup (90,20)" to BookStage3dPose(90f, 20f),
        "Lateral (90,6)" to BookStage3dPose(90f, 6f),
        "Topo (0,26)" to BookStage3dPose(0f, 26f),
        "Lombada (270,22)" to BookStage3dPose(270f, 22f),
        "Tras 3/4 (150,20)" to BookStage3dPose(150f, 20f),
        "Traseira (180,15)" to BookStage3dPose(180f, 15f),
        "Pitch- (-28,-26)" to BookStage3dPose(-28f, -26f),
      )
    val themes = listOf(AppThemeMode.PAPER, AppThemeMode.SEPIA, AppThemeMode.INK)
    val tileW = 210
    val tileH = 232
    val sheet1 = Bitmap.createBitmap(angleSpecs.size * tileW, themes.size * tileH, Bitmap.Config.ARGB_8888)
    val c1 = AndroidCanvas(sheet1)
    c1.drawColor(AndroidColor.rgb(245, 241, 234))
    val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.rgb(40, 35, 30); textSize = 12f }
    try {
      for (row in themes.indices) {
        val theme = themes[row]
        for (col in angleSpecs.indices) {
          val (label, pose) = angleSpecs[col]
          val bmp = capture(terracottaBook, theme, pose)
          try {
            val x0 = col * tileW
            val y0 = row * tileH
            c1.drawBitmap(bmp, null, android.graphics.Rect(x0, y0 + 18, x0 + tileW, y0 + tileH), null)
            c1.drawText("$theme · $label", x0 + 5f, y0 + 13f, labelPaint)
          } finally {
            bmp.recycle()
          }
        }
      }
    } finally {
      FileOutputStream(File(reportDir, "r27b32r1_critical_angles_themes_sheet.png")).use {
        sheet1.compress(Bitmap.CompressFormat.PNG, 100, it)
      }
      sheet1.recycle()
    }

    // Sheet 2: Thicknesses (60p, 420p, 950p) + Photo + Close-up zoomed macros (profile, rear 3/4, headband, corner)
    val variantSpecs =
      listOf(
        Triple("60p (Fino)", terracottaBook, 60 to false),
        Triple("420p (Médio)", terracottaBook, 420 to false),
        Triple("950p (Grosso)", terracottaBook, 950 to false),
        Triple("Verde 420p", greenBook, 420 to false),
        Triple("Foto 420p", greenBook, 420 to true),
      )
    val rowPoses = listOf("3/4 (-28,15)" to BookStage3dPose(-28f, 15f), "Lateral (90,8)" to BookStage3dPose(90f, 8f))
    val sheet2 = Bitmap.createBitmap(variantSpecs.size * tileW, (rowPoses.size + 1) * tileH, Bitmap.Config.ARGB_8888)
    val c2 = AndroidCanvas(sheet2)
    c2.drawColor(AndroidColor.rgb(245, 241, 234))
    try {
      for (row in rowPoses.indices) {
        val (poseLabel, pose) = rowPoses[row]
        for (col in variantSpecs.indices) {
          val (label, title, cfg) = variantSpecs[col]
          val (pages, isPhoto) = cfg
          val bmp = capture(title, AppThemeMode.PAPER, pose, pages = pages, photo = isPhoto)
          try {
            val x0 = col * tileW
            val y0 = row * tileH
            c2.drawBitmap(bmp, null, android.graphics.Rect(x0, y0 + 18, x0 + tileW, y0 + tileH), null)
            c2.drawText("$label · $poseLabel", x0 + 5f, y0 + 13f, labelPaint)
          } finally {
            bmp.recycle()
          }
        }
      }
      // Row 3: Macro close-up crops on exact critical zones (corner wrap, top profile, lateral contact, rear 3/4, headband)
      val macroSpecs =
        listOf(
          Triple("Macro 3/4 Terracota", terracottaBook, BookStage3dPose(-28f, 15f) to (420 to false)),
          Triple("Macro Perfil Sup 90°", terracottaBook, BookStage3dPose(90f, 20f) to (420 to false)),
          Triple("Macro Tras 3/4 (150,20)", terracottaBook, BookStage3dPose(150f, 20f) to (420 to false)),
          Triple("Macro Cabeceado (270,22)", terracottaBook, BookStage3dPose(270f, 22f) to (420 to false)),
          Triple("Macro Foto 3/4", greenBook, BookStage3dPose(-28f, 15f) to (420 to true)),
        )
      val macroRowY = rowPoses.size * tileH
      for (col in macroSpecs.indices) {
        val (label, title, pair) = macroSpecs[col]
        val (pose, cfg) = pair
        val (pages, isPhoto) = cfg
        val bmp = capture(title, AppThemeMode.PAPER, pose, pages = pages, photo = isPhoto)
        try {
          val cw = (bmp.width * 0.42f).roundToInt()
          val ch = (bmp.height * 0.42f).roundToInt()
          val sx =
            when {
              pose.yawDeg == 90f -> (bmp.width * 0.29f).roundToInt()
              pose.yawDeg == 150f -> (bmp.width * 0.16f).roundToInt()
              pose.yawDeg == 270f -> (bmp.width * 0.28f).roundToInt()
              else -> (bmp.width * 0.36f).roundToInt()
            }
          val sy = (bmp.height * 0.04f).roundToInt()
          val src = android.graphics.Rect(sx, sy, (sx + cw).coerceAtMost(bmp.width), (sy + ch).coerceAtMost(bmp.height))
          val x0 = col * tileW
          c2.drawBitmap(bmp, src, android.graphics.Rect(x0, macroRowY + 18, x0 + tileW, macroRowY + tileH), null)
          c2.drawText(label, x0 + 5f, macroRowY + 13f, labelPaint)
        } finally {
          bmp.recycle()
        }
      }
    } finally {
      FileOutputStream(File(reportDir, "r27b32r1_thickness_photo_macros_sheet.png")).use {
        sheet2.compress(Bitmap.CompressFormat.PNG, 100, it)
      }
      sheet2.recycle()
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

  private fun countNearColorPixels(bmp: Bitmap, target: androidx.compose.ui.graphics.Color, tolerance: Int): Int {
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
