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
            "Grosgrain ribbon thickness must stay delicate (~0.46dp scale) at $ctx (${m.ribbonThicknessPx / density}dp)",
            m.ribbonThicknessPx in (0.26f * density)..(0.56f * density),
          )
          if (pages >= 420) {
            assertTrue(
              "Standard/thick book ribbon width must be visibly wider than R1 at $ctx (${m.ribbonWidthPx / density}dp)",
              m.ribbonWidthPx >= 8.0f * density,
            )
          } else {
            assertTrue(
              "Thin book ribbon width must still scale generously at $ctx (${m.ribbonWidthPx / density}dp)",
              m.ribbonWidthPx >= 7.0f * density,
            )
          }
          assertTrue(
            "Drape length must reach 20-25% of front cover height at $ctx (ratio=${m.dropToCoverHeightRatio})",
            m.dropToCoverHeightRatio in 0.20f..0.25f,
          )
          assertTrue(
            "Drape must exhibit an organic S-curve sway at $ctx (sway=${m.swaySpanPx})",
            m.swaySpanPx >= 1.2f * density,
          )
          assertTrue(
            "Tip must feature a subtle diagonal textile bias cut at $ctx (bias=${m.biasCutPx})",
            m.biasCutPx >= 1.2f * density,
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
            "Exit arch must rise visibly above headband pocket at $ctx (arch=${m.maxExitArchHeightPx / density}dp)",
            m.maxExitArchHeightPx >= 0.90f * density,
          )
          assertTrue(
            "Exit arch must stay below the board rim silhouette, never spike over it at $ctx (arch=${m.maxExitArchHeightPx / density}dp)",
            m.maxExitArchHeightPx <= 1.35f * density,
          )
          assertTrue(
            "Top diagonal flow must detach visibly from front inner wall at $ctx (wallGap=${m.minWallClearancePx / density}dp)",
            m.minWallClearancePx >= 0.15f * density,
          )
          assertTrue(
            "UV-locked grosgrain transverse ribs must be populated at $ctx (ribs=${m.ribLineCount})",
            m.ribLineCount >= 40,
          )
          assertTrue(
            "Height-aware cast shadow quads on top pages must be generated at $ctx (sh=${m.pageShadowQuadCount})",
            m.pageShadowQuadCount >= 8,
          )
          assertTrue(
            "Rim crest must actually pass over the board top edge at $ctx (protrusion=${m.maxCornerCrestProtrusionPx / density}dp)",
            m.maxCornerCrestProtrusionPx >= 0.30f * density,
          )
          assertTrue(
            "Rim crest must stay bounded without extreme spike at $ctx (protrusion=${m.maxCornerCrestProtrusionPx / density}dp)",
            m.maxCornerCrestProtrusionPx <= 1.20f * density,
          )
          assertTrue(
            "Drape must settle softly near front cover at $ctx (maxLift=${m.maxDrapeLiftPx / density}dp)",
            m.maxDrapeLiftPx <= 0.45f * density,
          )
          assertTrue(
            "Drape tip must settle closely onto cover cloth at $ctx (tipLift=${m.tipLiftPx / density}dp)",
            m.tipLiftPx <= 0.18f * density,
          )
          assertTrue(
            "Curve tangents must stay smooth (no corner kink) at $ctx (maxTurnRad=${m.maxTangentTurnRad})",
            m.maxTangentTurnRad <= 0.55f,
          )
          assertTrue(
            "Width orientation must rotate smoothly (no sudden twist) at $ctx (maxWidthTurnRad=${m.maxWidthTurnRad})",
            m.maxWidthTurnRad <= 0.42f,
          )
          assertTrue(
            "Normals must remain continuous with zero sudden flips at $ctx (minDot=${m.minNormalContinuityDot})",
            m.minNormalContinuityDot >= 0.80f,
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
            "Top lead must have clear diagonal S-bow (not a straight rail) at $ctx (bowZ=${m.topLeadBowSpanZPx / density}dp)",
            m.topLeadBowSpanZPx >= 0.8f * density,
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
      val diagProj =
        calculateBookStage3dProjection(
          widthPx = coverW,
          heightPx = coverH,
          thicknessPx = calculateStageBookThicknessPx(coverW, pages, density),
          pose = BookStage3dPose(yawDeg = 67f, pitchDeg = 26f),
          centerX = coverW * 0.85f,
          centerY = coverH * 0.65f,
          boardOverhangPx = BookStage3dDefaults.BOARD_OVERHANG_DP.value * density,
          frontBoardTargetPx = BookStage3dDefaults.FRONT_BOARD_BASE_DP.value * density,
          backBoardTargetPx = BookStage3dDefaults.BACK_BOARD_BASE_DP.value * density,
          shadowGapPx = BookStage3dDefaults.SHADOW_GAP_DP.value * density,
          spineRadiusPx = 8f * density,
          foreRadiusPx = 16f * density,
        )
      val dm = BookStage3dRibbonGeometry.inspectMetrics(diagProj, density, scratch)
      println(
        "R2 DIAG ${pages}p (67,26): w=${"%.2f".format(dm.ribbonWidthPx / density)}dp " +
          "t=${"%.2f".format(dm.ribbonThicknessPx / density)}dp " +
          "arch=${"%.2f".format(dm.maxExitArchHeightPx / density)}dp " +
          "wallGap=${"%.2f".format(dm.minWallClearancePx / density)}dp " +
          "bowZ=${"%.2f".format(dm.topLeadBowSpanZPx / density)}dp " +
          "crest=${"%.2f".format(dm.maxCornerCrestProtrusionPx / density)}dp " +
          "maxTurn=${"%.3f".format(dm.maxTangentTurnRad)}rad " +
          "maxWTurn=${"%.3f".format(dm.maxWidthTurnRad)}rad " +
          "minNDot=${"%.3f".format(dm.minNormalContinuityDot)} " +
          "ribs=${dm.ribLineCount} pSh=${dm.pageShadowQuadCount} " +
          "drapeLift=${"%.2f".format(dm.maxDrapeLiftPx / density)}dp " +
          "tipLift=${"%.2f".format(dm.tipLiftPx / density)}dp"
      )
    }
    println("R2.7-B3.2-R2 GEOMETRY CHECKS PASSED: $totalChecks pose x thickness combinations")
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
    assertTrue("Tiny ribbon width should scale down (${m.ribbonWidthPx / density}dp)", m.ribbonWidthPx <= 8.3f * density)
    assertTrue("Tiny ribbon thickness should stay delicate (${m.ribbonThicknessPx / density}dp)", m.ribbonThicknessPx <= 0.56f * density)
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

    // Sheet 1: 8 critical angles (leading with 3D Lab 67,+26 matching 64849/64867) x 3 themes
    val reportDir = File("build/reports/r27b32r2").apply { mkdirs() }
    val angleSpecs =
      listOf(
        "Lab (67,26)" to BookStage3dPose(67f, 26f),
        "3/4 (-28,15)" to BookStage3dPose(-28f, 15f),
        "Topo (0,26)" to BookStage3dPose(0f, 26f),
        "Lateral (90,6)" to BookStage3dPose(90f, 6f),
        "Perfil Sup (90,20)" to BookStage3dPose(90f, 20f),
        "Lombada (270,22)" to BookStage3dPose(270f, 22f),
        "Tras 3/4 (150,20)" to BookStage3dPose(150f, 20f),
        "Traseira (180,15)" to BookStage3dPose(180f, 15f),
      )
    val themes = listOf(AppThemeMode.PAPER, AppThemeMode.SEPIA, AppThemeMode.INK)
    val tileW = 240
    val tileH = 264
    val sheet1 = Bitmap.createBitmap(angleSpecs.size * tileW, themes.size * tileH, Bitmap.Config.ARGB_8888)
    val c1 = AndroidCanvas(sheet1)
    c1.drawColor(AndroidColor.rgb(245, 241, 234))
    val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.rgb(40, 35, 30); textSize = 12f }
    try {
      for (row in themes.indices) {
        val theme = themes[row]
        for (col in angleSpecs.indices) {
          val (label, pose) = angleSpecs[col]
          val bmp = capture(terracottaBook, theme, pose, pages = 600)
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
      FileOutputStream(File(reportDir, "r27b32r2_critical_angles_themes_sheet.png")).use {
        sheet1.compress(Bitmap.CompressFormat.PNG, 100, it)
      }
      sheet1.recycle()
    }

    // Sheet 2: Thicknesses (60p, 420p, 600p Lab, 950p, Foto 420p) + Lateral + Macro close-ups matching 64849.png & 64867.png
    val variantSpecs =
      listOf(
        Triple("60p (Fino)", terracottaBook, 60 to false),
        Triple("420p (Médio)", terracottaBook, 420 to false),
        Triple("600p (Grande Sertão)", "Grande Sertão: Veredas", 600 to false),
        Triple("950p (Grosso)", terracottaBook, 950 to false),
        Triple("Foto 420p", greenBook, 420 to true),
      )
    val rowPoses = listOf("Lab (67,26)" to BookStage3dPose(67f, 26f), "Lateral (90,8)" to BookStage3dPose(90f, 8f))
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
      // Row 3: Tight macro crops directly mirroring 64849.png & 64867.png
      val macroSpecs =
        listOf(
          Triple("Macro Terracota (67,26)", terracottaBook, BookStage3dPose(67f, 26f) to (600 to false)),
          Triple("Macro Verde (67,26)", greenBook, BookStage3dPose(67f, 26f) to (600 to false)),
          Triple("Macro Perfil Sup (90,20)", terracottaBook, BookStage3dPose(90f, 20f) to (600 to false)),
          Triple("Macro Tras 3/4 (150,20)", terracottaBook, BookStage3dPose(150f, 20f) to (600 to false)),
          Triple("Macro Foto (67,26)", greenBook, BookStage3dPose(67f, 26f) to (600 to true)),
        )
      val macroRowY = rowPoses.size * tileH
      for (col in macroSpecs.indices) {
        val (label, title, pair) = macroSpecs[col]
        val (pose, cfg) = pair
        val (pages, isPhoto) = cfg
        val bmp = capture(title, AppThemeMode.PAPER, pose, pages = pages, photo = isPhoto)
        try {
          val cw = (bmp.width * 0.44f).roundToInt()
          val ch = (bmp.height * 0.44f).roundToInt()
          val sx =
            when {
              pose.yawDeg == 67f -> (bmp.width * 0.28f).roundToInt()
              pose.yawDeg == 90f -> (bmp.width * 0.28f).roundToInt()
              pose.yawDeg == 150f -> (bmp.width * 0.16f).roundToInt()
              else -> (bmp.width * 0.34f).roundToInt()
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
      FileOutputStream(File(reportDir, "r27b32r2_thickness_photo_macros_sheet.png")).use {
        sheet2.compress(Bitmap.CompressFormat.PNG, 100, it)
      }
      sheet2.recycle()
    }

    // Standalone macro sheet is rendered at true xxhdpi resolution by rendersHighResMacro6726ComparisonSheet()
  }

  @Test
  @Config(sdk = [36], qualifiers = "xxhdpi")
  fun rendersHighResMacro6726ComparisonSheet() {
    val terracottaBook = findTitleForClothIndex(3)
    var activeTitle by mutableStateOf(terracottaBook)
    var activePose by mutableStateOf(BookStage3dPose(67f, 26f))
    var hostViewRef: View? = null
    var boxBounds = Rect.Zero

    composeTestRule.setContent {
      hostViewRef = LocalView.current
      DipeLibrisTheme(themeMode = AppThemeMode.PAPER, userReduceMotion = true) {
        Box(
          modifier =
            Modifier.size(300.dp)
              .background(PaperColorScheme.background)
              .onGloballyPositioned { boxBounds = it.boundsInRoot() },
        ) {
          CinematicBook3dStage(
            title = activeTitle,
            author = "Machado de Assis",
            coverUri = null,
            isFavorite = true,
            pose = activePose,
            coverWidthDp = 156.dp,
            totalPages = 600,
            modifier = Modifier.size(300.dp),
          )
        }
      }
    }
    composeTestRule.waitForIdle()
    val hostView = requireNotNull(hostViewRef)

    fun captureHiRes(title: String, pose: BookStage3dPose): Bitmap {
      composeTestRule.runOnUiThread {
        activeTitle = title
        activePose = pose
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

    val reportDir = File("build/reports/r27b32r2").apply { mkdirs() }
    val mW = 460
    val mH = 500
    val macroSheet = Bitmap.createBitmap(mW * 3, mH, Bitmap.Config.ARGB_8888)
    val cm = AndroidCanvas(macroSheet)
    cm.drawColor(AndroidColor.rgb(245, 241, 234))
    val bigLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.rgb(40, 35, 30); textSize = 18f }
    try {
      val heroItems =
        listOf(
          Triple("Terracota 600p · (67,26) vs 64849", terracottaBook, BookStage3dPose(67f, 26f)),
          Triple("Grande Sertão 600p · (67,26) vs 64867", "Grande Sertão: Veredas", BookStage3dPose(67f, 26f)),
          Triple("Terracota 600p · Perfil (90,20)", terracottaBook, BookStage3dPose(90f, 20f)),
        )
      for (i in heroItems.indices) {
        val (titleLabel, bookTitle, pose) = heroItems[i]
        val bmp = captureHiRes(bookTitle, pose)
        try {
          val cw = (bmp.width * 0.48f).roundToInt()
          val ch = (bmp.height * 0.56f).roundToInt()
          val sx = (bmp.width * 0.26f).roundToInt()
          val sy = 0
          val src = android.graphics.Rect(sx, sy, (sx + cw).coerceAtMost(bmp.width), (sy + ch).coerceAtMost(bmp.height))
          val x0 = i * mW
          cm.drawBitmap(bmp, src, android.graphics.Rect(x0, 28, x0 + mW, mH), null)
          cm.drawText(titleLabel, x0 + 10f, 21f, bigLabelPaint)
        } finally {
          bmp.recycle()
        }
      }
    } finally {
      FileOutputStream(File(reportDir, "r27b32r2_macro_67_26_comparison.png")).use {
        macroSheet.compress(Bitmap.CompressFormat.PNG, 100, it)
      }
      macroSheet.recycle()
    }
  }

  @Test
  @Config(sdk = [36], qualifiers = "xxhdpi")
  fun rendersR27b33ValidationSheets() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    Coil.setImageLoader(ImageLoader.Builder(context).build())
    val photoFile =
      File(context.cacheDir, "r27b33_photo_${System.nanoTime()}.png").also { f ->
        val b = Bitmap.createBitmap(240, 360, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(b)
        val p = Paint().apply { color = AndroidColor.rgb(38, 66, 98) }
        c.drawRect(0f, 0f, 240f, 360f, p)
        FileOutputStream(f).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        b.recycle()
        tempFiles.add(f)
      }

    val terracottaBook = findTitleForClothIndex(3)
    val greenBook = findTitleForClothIndex(2)

    var activeTitle by mutableStateOf(terracottaBook)
    var activeTheme by mutableStateOf(AppThemeMode.PAPER)
    var activePose by mutableStateOf(BookStage3dPose(0f, 26f))
    var activePages by mutableStateOf(600)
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

    fun captureHiRes(
      title: String,
      theme: AppThemeMode,
      pose: BookStage3dPose,
      pages: Int = 600,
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

    val reportDir = File("build/reports/r27b33").apply { mkdirs() }
    val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.rgb(35, 30, 26); textSize = 18f }

    // 1. Macro sheet targeting the exact 3 reported artifacts (Top view, Oblique front, Underside/Rear) + Photo #B34436
    val mW = 460
    val mH = 480
    val artifactMacros =
      listOf(
        Triple("Topo · Foto #B34436 (0,26)", Triple(greenBook, 600, true), BookStage3dPose(0f, 26f)),
        Triple("Topo · Terracota (12,26)", Triple(terracottaBook, 600, false), BookStage3dPose(12f, 26f)),
        Triple("Oblíqua · Foto #B34436 (67,26)", Triple(greenBook, 600, true), BookStage3dPose(67f, 26f)),
        Triple("Oblíqua · Terracota (67,26)", Triple(terracottaBook, 600, false), BookStage3dPose(67f, 26f)),
        Triple("Inf/Trás · Terracota (135,-24)", Triple(terracottaBook, 600, false), BookStage3dPose(135f, -24f)),
        Triple("Inf/Frente · Terracota (67,-24)", Triple(terracottaBook, 600, false), BookStage3dPose(67f, -24f)),
        Triple("Traseira · Foto #B34436 (165,24)", Triple(greenBook, 600, true), BookStage3dPose(165f, 24f)),
        Triple("Perfil · Terracota (90,22)", Triple(terracottaBook, 600, false), BookStage3dPose(90f, 22f)),
      )
    val sheetMacro = Bitmap.createBitmap(4 * mW, 2 * mH, Bitmap.Config.ARGB_8888)
    val cm = AndroidCanvas(sheetMacro)
    cm.drawColor(AndroidColor.rgb(245, 241, 234))
    try {
      for (idx in artifactMacros.indices) {
        val (label, cfg, pose) = artifactMacros[idx]
        val (title, pages, isPhoto) = cfg
        val bmp = captureHiRes(title, AppThemeMode.PAPER, pose, pages = pages, photo = isPhoto)
        try {
          val cw = (bmp.width * 0.46f).roundToInt()
          val ch = (bmp.height * 0.48f).roundToInt()
          val sx =
            when {
              pose.yawDeg in 120f..210f -> (bmp.width * 0.22f).roundToInt()
              else -> (bmp.width * 0.28f).roundToInt()
            }
          val sy =
            when {
              pose.pitchDeg < 0f -> (bmp.height * 0.04f).roundToInt()
              else -> 0
            }
          val src = android.graphics.Rect(sx, sy, (sx + cw).coerceAtMost(bmp.width), (sy + ch).coerceAtMost(bmp.height))
          val col = idx % 4
          val row = idx / 4
          val x0 = col * mW
          val y0 = row * mH
          cm.drawBitmap(bmp, src, android.graphics.Rect(x0, y0 + 26, x0 + mW, y0 + mH), null)
          cm.drawText(label, x0 + 10f, y0 + 19f, labelPaint)
        } finally {
          bmp.recycle()
        }
      }
    } finally {
      FileOutputStream(File(reportDir, "r27b33_artifact_macros_sheet.png")).use {
        sheetMacro.compress(Bitmap.CompressFormat.PNG, 100, it)
      }
      sheetMacro.recycle()
    }

    // 2. Complete 6-view + extreme angles x 3 themes sheet
    val tW = 260
    val tH = 290
    val smallLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.rgb(35, 30, 26); textSize = 14f }
    val views =
      listOf(
        "Superior (0,26)" to BookStage3dPose(0f, 26f),
        "Oblíqua (67,26)" to BookStage3dPose(67f, 26f),
        "Perfil (90,18)" to BookStage3dPose(90f, 18f),
        "Inferior (0,-26)" to BookStage3dPose(0f, -26f),
        "Traseira (180,18)" to BookStage3dPose(180f, 18f),
        "Lombada (270,22)" to BookStage3dPose(270f, 22f),
        "Extremo (-82,26)" to BookStage3dPose(-82f, 26f),
        "Extremo (115,-26)" to BookStage3dPose(115f, -26f),
      )
    val themes = listOf(AppThemeMode.PAPER, AppThemeMode.SEPIA, AppThemeMode.INK)
    val sheetAngles = Bitmap.createBitmap(views.size * tW, themes.size * tH, Bitmap.Config.ARGB_8888)
    val ca = AndroidCanvas(sheetAngles)
    ca.drawColor(AndroidColor.rgb(245, 241, 234))
    try {
      for (r in themes.indices) {
        for (c in views.indices) {
          val (label, pose) = views[c]
          val bmp = captureHiRes(terracottaBook, themes[r], pose, pages = 600, photo = false)
          try {
            val x0 = c * tW
            val y0 = r * tH
            ca.drawBitmap(bmp, null, android.graphics.Rect(x0, y0 + 22, x0 + tW, y0 + tH), null)
            ca.drawText("${themes[r]} · $label", x0 + 6f, y0 + 16f, smallLabel)
          } finally {
            bmp.recycle()
          }
        }
      }
    } finally {
      FileOutputStream(File(reportDir, "r27b33_six_views_themes_sheet.png")).use {
        sheetAngles.compress(Bitmap.CompressFormat.PNG, 100, it)
      }
      sheetAngles.recycle()
    }

    // 3. Thicknesses & Cover types matrix (60p, 420p, 950p, Photo 600p)
    val thickCases =
      listOf(
        Triple("60p (Fino)", terracottaBook, 60 to false),
        Triple("420p (Médio)", terracottaBook, 420 to false),
        Triple("950p (Grosso)", terracottaBook, 950 to false),
        Triple("Foto 600p (#B34436)", greenBook, 600 to true),
      )
    val thickPoses =
      listOf(
        "Superior (0,26)" to BookStage3dPose(0f, 26f),
        "Oblíqua (67,26)" to BookStage3dPose(67f, 26f),
        "Inferior (67,-26)" to BookStage3dPose(67f, -26f),
        "Traseira (150,24)" to BookStage3dPose(150f, 24f),
      )
    val sheetThick = Bitmap.createBitmap(thickCases.size * tW, thickPoses.size * tH, Bitmap.Config.ARGB_8888)
    val ct = AndroidCanvas(sheetThick)
    ct.drawColor(AndroidColor.rgb(245, 241, 234))
    try {
      for (r in thickPoses.indices) {
        val (pLabel, pose) = thickPoses[r]
        for (c in thickCases.indices) {
          val (cLabel, title, pair) = thickCases[c]
          val bmp = captureHiRes(title, AppThemeMode.PAPER, pose, pages = pair.first, photo = pair.second)
          try {
            val x0 = c * tW
            val y0 = r * tH
            ct.drawBitmap(bmp, null, android.graphics.Rect(x0, y0 + 22, x0 + tW, y0 + tH), null)
            ct.drawText("$cLabel · $pLabel", x0 + 6f, y0 + 16f, smallLabel)
          } finally {
            bmp.recycle()
          }
        }
      }
    } finally {
      FileOutputStream(File(reportDir, "r27b33_thickness_photo_sheet.png")).use {
        sheetThick.compress(Bitmap.CompressFormat.PNG, 100, it)
      }
      sheetThick.recycle()
    }
  }

  @Test
  fun r27b33RenderingIntegrityGuardsEliminateSliversUnifyUndersideAndSortByRealZ() {
    val density = 2.0f
    val coverW = 156f * density
    val coverH = 234f * density
    val pageCounts = listOf(60, 420, 600, 950)
    val pitches = listOf(BookStage3dPose.MIN_PITCH_DEG, -12f, 0f, 15f, BookStage3dPose.MAX_PITCH_DEG)
    val scratch = StageRibbonQuadScratch()

    // 1. Paint configuration guards: fill-only sides & butt/miter selvages prevent hairline/round-cap bloat
    assertEquals(android.graphics.Paint.Style.FILL, scratch.sidePaint.style)
    assertEquals(android.graphics.Paint.Cap.BUTT, scratch.selvagePaint.strokeCap)
    assertEquals(android.graphics.Paint.Join.MITER, scratch.selvagePaint.strokeJoin)

    var checked = 0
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
          BookStage3dRibbonGeometry.populate(proj, density, scratch)
          val ctx = "pages=$pages yaw=$yaw pitch=$pitch"
          val segLimit = scratch.stationCount - 1

          // 2. Zero degenerate or inverted visible quads (prevents razor-thin edge-on slivers)
          for (i in 0 until scratch.leadCount) {
            val seg = scratch.leadSegIdx[i]
            assertTrue("Lead segIdx out of bounds at $ctx (seg=$seg)", seg in 0 until segLimit)
            if (scratch.leadIsVisible[i]) {
              val p0x = scratch.leadP0x[i]; val p0y = scratch.leadP0y[i]
              val p1x = scratch.leadP1x[i]; val p1y = scratch.leadP1y[i]
              val p2x = scratch.leadP2x[i]; val p2y = scratch.leadP2y[i]
              val p3x = scratch.leadP3x[i]; val p3y = scratch.leadP3y[i]
              val area2 =
                (p0x * p1y - p1x * p0y) + (p1x * p2y - p2x * p1y) + (p2x * p3y - p3x * p2y) + (p3x * p0y - p0x * p3y)
              assertTrue("Visible lead quad must have positive screen area > 0.04f at $ctx (area2=$area2)", area2 > 0.04f)
            }
          }
          for (i in 0 until scratch.extCount) {
            val seg = scratch.extSegIdx[i]
            assertTrue("Ext segIdx out of bounds at $ctx (seg=$seg)", seg in 0 until segLimit)
            if (scratch.extIsVisible[i]) {
              val p0x = scratch.extP0x[i]; val p0y = scratch.extP0y[i]
              val p1x = scratch.extP1x[i]; val p1y = scratch.extP1y[i]
              val p2x = scratch.extP2x[i]; val p2y = scratch.extP2y[i]
              val p3x = scratch.extP3x[i]; val p3y = scratch.extP3y[i]
              val area2 =
                (p0x * p1y - p1x * p0y) + (p1x * p2y - p2x * p1y) + (p2x * p3y - p3x * p2y) + (p3x * p0y - p0x * p3y)
              assertTrue("Visible ext quad must have positive screen area > 0.04f at $ctx (area2=$area2)", area2 > 0.04f)
            }
          }

          // 3. Monotonic, in-bounds per-segment rib slices (prevents unsorted global rib bleed-through)
          var lastLeadEnd = 0
          var lastExtEnd = 0
          for (seg in 0 until segLimit) {
            val lStart = scratch.leadRibSegStart[seg]
            val lCount = scratch.leadRibSegCount[seg]
            if (lCount > 0) {
              assertTrue("Lead rib slice invalid at $ctx seg=$seg ($lStart, $lCount)", lStart >= lastLeadEnd && lStart + lCount <= scratch.leadRibCount)
              lastLeadEnd = lStart + lCount
            }
            val eStart = scratch.extRibSegStart[seg]
            val eCount = scratch.extRibSegCount[seg]
            if (eCount > 0) {
              assertTrue("Ext rib slice invalid at $ctx seg=$seg ($eStart, $eCount)", eStart >= lastExtEnd && eStart + eCount <= scratch.extRibCount)
              lastExtEnd = eStart + eCount
            }
          }

          // 4. Back-to-front painter's order must strictly follow real depthZ (no coarse 0.14f role override)
          for (k in 0 until scratch.leadCount - 1) {
            val z0 = scratch.leadDepthZ[scratch.leadOrder[k]]
            val z1 = scratch.leadDepthZ[scratch.leadOrder[k + 1]]
            assertTrue("Lead Z-order inverted at $ctx k=$k (z0=$z0 < z1=$z1)", z0 >= z1 - 0.011f)
          }
          for (k in 0 until scratch.extCount - 1) {
            val z0 = scratch.extDepthZ[scratch.extOrder[k]]
            val z1 = scratch.extDepthZ[scratch.extOrder[k + 1]]
            assertTrue("Ext Z-order inverted at $ctx k=$k (z0=$z0 < z1=$z1)", z0 >= z1 - 0.011f)
          }
          checked++
          yaw += 5f
        }
      }
    }
    println("R2.7-B3.3 RENDERING INTEGRITY GUARDS PASSED: $checked pose x thickness combinations")
  }

  @Test
  @Config(sdk = [36], qualifiers = "xxhdpi")
  fun reproducesHeadbandAndRibbonBugsFromUserScreenshots() {
    val density = 3.0f
    val coverW = 156f * density
    val coverH = 234f * density
    val thickness157 = calculateStageBookThicknessPx(coverW, 157, density)
    val scratch = StageRibbonQuadScratch()

    val reportPoses =
      listOf(
        BookStage3dPose(39f, 23f),
        BookStage3dPose(91f, 0f),
        BookStage3dPose(237f, 26f),
        BookStage3dPose(262f, 26f),
        BookStage3dPose(266f, 26f),
        BookStage3dPose(270f, 26f),
        BookStage3dPose(274f, 26f),
        BookStage3dPose(278f, 26f),
        BookStage3dPose(270f, 0f),
        BookStage3dPose(90f, 2f),
        BookStage3dPose(90f, -2f),
      )
    for (pose in reportPoses) {
      val proj =
        calculateBookStage3dProjection(
          widthPx = coverW,
          heightPx = coverH,
          thicknessPx = thickness157,
          pose = pose,
          centerX = coverW * 0.85f,
          centerY = coverH * 0.65f,
          boardOverhangPx = BookStage3dDefaults.BOARD_OVERHANG_DP.value * density,
          frontBoardTargetPx = BookStage3dDefaults.FRONT_BOARD_BASE_DP.value * density,
          backBoardTargetPx = BookStage3dDefaults.BACK_BOARD_BASE_DP.value * density,
          shadowGapPx = BookStage3dDefaults.SHADOW_GAP_DP.value * density,
          spineRadiusPx = 8f * density,
          foreRadiusPx = 16f * density,
        )
      val hbVis = proj.spineTopEndCap.quads.count { it.isVisible && it.partKind == BookStageSpineEndCapPartKind.WOVEN_HEADBAND }
      val hbV30 = proj.spineTopEndCap.quads.count { it.isVisible && it.partKind == BookStageSpineEndCapPartKind.WOVEN_HEADBAND && it.vStart >= 0.30f }
      val hbV00 = proj.spineTopEndCap.quads.count { it.isVisible && it.partKind == BookStageSpineEndCapPartKind.WOVEN_HEADBAND && it.vStart < 0.30f }
      val topAct = proj.spineTopEndCap.isVisible && hbVis > 0
      val extInFront = BookStage3dRibbonGeometry.exteriorDrawsAfterOuterShell(proj)
      val m = BookStage3dRibbonGeometry.inspectMetrics(proj, density, scratch)
      assertEquals(
        "exteriorDrawsAfterOuterShell must match the partition helper at yaw=${pose.yawDeg} pitch=${pose.pitchDeg}",
        extInFront,
        m.exteriorDrawsAfterOuterShell,
      )
      if (!proj.frontFace.isVisible && pose.yawDeg !in 88f..94f) {
        assertFalse(
          "Ribbon exterior must draw behind pages/headband when front cover is hidden at yaw=${pose.yawDeg} pitch=${pose.pitchDeg}",
          m.exteriorDrawsAfterOuterShell,
        )
      }
      if (pose.yawDeg in 262f..270f && pose.pitchDeg > 0f) {
        assertTrue("Headband must remain active when spine top cut is open at yaw=${pose.yawDeg}", topAct)
        assertFalse("Front drape must stay behind spine/pages at yaw=${pose.yawDeg}", m.exteriorDrawsAfterOuterShell)
      }
      if (pose.yawDeg in 90f..91f && pose.pitchDeg <= 2f) {
        assertTrue("Fore-edge grazing view must reveal the drape in profile at yaw=${pose.yawDeg}", m.exteriorDrawsAfterOuterShell)
      }
      println(
        "REPRO 157p yaw=${pose.yawDeg} pitch=${pose.pitchDeg}: " +
          "fnz=${"%.4f".format(proj.frontFace.normal3d.z)} fVis=${proj.frontFace.isVisible} " +
          "topVis=${proj.pageTopCenterFace.isVisible} topFacing=${"%.4f".format(proj.pageTopCenterFace.facingRatio)} " +
          "hbVis=$hbVis(v0=$hbV00,v30=$hbV30) topAct=$topAct " +
          "extInFront=$extInFront " +
          "leadSelf=${m.leadSelfIntersectionCount} extSelf=${m.extSelfIntersectionCount}"
      )
    }

    var activePose by mutableStateOf(BookStage3dPose(270f, 26f))
    var hostViewRef: View? = null
    var boxBounds = Rect.Zero
    composeTestRule.setContent {
      hostViewRef = LocalView.current
      DipeLibrisTheme(themeMode = AppThemeMode.PAPER, userReduceMotion = true) {
        Box(
          modifier =
            Modifier.size(320.dp)
              .background(PaperColorScheme.background)
              .onGloballyPositioned { boxBounds = it.boundsInRoot() },
        ) {
          CinematicBook3dStage(
            title = "Se Deus Me Chamar Não Vou",
            author = "Mariana Salomão Carrara",
            coverUri = null,
            isFavorite = true,
            pose = activePose,
            coverWidthDp = 156.dp,
            totalPages = 157,
            modifier = Modifier.size(320.dp),
          )
        }
      }
    }
    composeTestRule.waitForIdle()
    val hostView = requireNotNull(hostViewRef)

    fun cap(pose: BookStage3dPose): Bitmap {
      composeTestRule.runOnUiThread { activePose = pose }
      composeTestRule.mainClock.advanceTimeBy(300L)
      composeTestRule.waitForIdle()
      val full = hostView.drawToBitmap(Bitmap.Config.ARGB_8888)
      val x = boxBounds.left.roundToInt().coerceIn(0, full.width - 1)
      val y = boxBounds.top.roundToInt().coerceIn(0, full.height - 1)
      val w = boxBounds.width.roundToInt().coerceIn(1, full.width - x)
      val h = boxBounds.height.roundToInt().coerceIn(1, full.height - y)
      return Bitmap.createBitmap(full, x, y, w, h).also { full.recycle() }
    }

    val dir = File("build/reports/hb_fix").apply { mkdirs() }
    val poses =
      listOf(
        "111820 (39,23)" to BookStage3dPose(39f, 23f),
        "111828 (91,0)" to BookStage3dPose(91f, 0f),
        "90,2" to BookStage3dPose(90f, 2f),
        "90,-2" to BookStage3dPose(90f, -2f),
        "111757 (237,26)" to BookStage3dPose(237f, 26f),
        "262,26" to BookStage3dPose(262f, 26f),
        "266,26" to BookStage3dPose(266f, 26f),
        "111743 (270,26)" to BookStage3dPose(270f, 26f),
        "274,26" to BookStage3dPose(274f, 26f),
        "278,26" to BookStage3dPose(278f, 26f),
        "270,0" to BookStage3dPose(270f, 0f),
        "270,4" to BookStage3dPose(270f, 4f),
        "354,-16" to BookStage3dPose(354f, -16f),
        "0,-16" to BookStage3dPose(0f, -16f),
      )
    val tW = 360
    val tH = 390
    val cols = 4
    val rows = (poses.size + cols - 1) / cols
    val sheet = Bitmap.createBitmap(cols * tW, rows * tH, Bitmap.Config.ARGB_8888)
    val cv = AndroidCanvas(sheet)
    cv.drawColor(AndroidColor.rgb(245, 241, 234))
    val lp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.rgb(35, 30, 26); textSize = 18f }
    try {
      for (i in poses.indices) {
        val (lbl, p) = poses[i]
        val bmp = cap(p)
        try {
          val cw = (bmp.width * 0.56f).roundToInt()
          val ch = (bmp.height * 0.56f).roundToInt()
          val sx = ((bmp.width - cw) * 0.5f).roundToInt()
          val sy = (bmp.height * 0.02f).roundToInt()
          val col = i % cols
          val row = i / cols
          cv.drawBitmap(
            bmp,
            android.graphics.Rect(sx, sy, (sx + cw).coerceAtMost(bmp.width), (sy + ch).coerceAtMost(bmp.height)),
            android.graphics.Rect(col * tW, row * tH + 26, (col + 1) * tW, (row + 1) * tH),
            null,
          )
          cv.drawText(lbl, col * tW + 10f, row * tH + 19f, lp)
        } finally {
          bmp.recycle()
        }
      }
    } finally {
      FileOutputStream(File(dir, "hb_ribbon_repro_sheet.png")).use {
        sheet.compress(Bitmap.CompressFormat.PNG, 100, it)
      }
      sheet.recycle()
    }
  }

  @Test
  @Config(sdk = [36], qualifiers = "xxhdpi")
  fun rendersAbcFixComparativeSheets() {
    val phase = System.getenv("ABC_PHASE") ?: System.getProperty("abcPhase") ?: "after"
    val outDir = File("build/reports/abc_fix").apply { mkdirs() }
    val terracottaBook = findTitleForClothIndex(3)
    val book157 = "Se Deus Me Chamar Não Vou"

    var activeTitle by mutableStateOf(terracottaBook)
    var activeAuthor by mutableStateOf("Machado de Assis")
    var activeTheme by mutableStateOf(AppThemeMode.PAPER)
    var activePose by mutableStateOf(BookStage3dPose(0f, 26f))
    var activePages by mutableStateOf(420)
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
            author = activeAuthor,
            coverUri = null,
            isFavorite = true,
            pose = activePose,
            coverWidthDp = 156.dp,
            totalPages = activePages,
            modifier = Modifier.size(300.dp),
          )
        }
      }
    }
    composeTestRule.waitForIdle()
    val hostView = requireNotNull(hostViewRef)

    fun captureCrop(
      title: String,
      author: String,
      theme: AppThemeMode,
      pose: BookStage3dPose,
      pages: Int,
      cropW: Float = 0.56f,
      cropH: Float = 0.52f,
    ): Bitmap {
      composeTestRule.runOnUiThread {
        activeTitle = title
        activeAuthor = author
        activeTheme = theme
        activePose = pose
        activePages = pages
      }
      composeTestRule.mainClock.advanceTimeBy(300L)
      composeTestRule.waitForIdle()
      val full = hostView.drawToBitmap(Bitmap.Config.ARGB_8888)
      val x = boxBounds.left.roundToInt().coerceIn(0, full.width - 1)
      val y = boxBounds.top.roundToInt().coerceIn(0, full.height - 1)
      val w = boxBounds.width.roundToInt().coerceIn(1, full.width - x)
      val h = boxBounds.height.roundToInt().coerceIn(1, full.height - y)
      val stage = Bitmap.createBitmap(full, x, y, w, h)
      full.recycle()
      val cw = (stage.width * cropW).roundToInt().coerceIn(1, stage.width)
      val ch = (stage.height * cropH).roundToInt().coerceIn(1, stage.height)
      val sx = ((stage.width - cw) * 0.5f).roundToInt().coerceIn(0, stage.width - cw)
      val sy = (stage.height * 0.01f).roundToInt().coerceIn(0, stage.height - ch)
      return Bitmap.createBitmap(stage, sx, sy, cw, ch).also { stage.recycle() }
    }

    val lp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.rgb(35, 30, 26); textSize = 16f }
    val tW = 360
    val tH = 340

    // Sheet 1: Artifacts A, B, C macro views across thicknesses (60p, 157p, 420p, 950p)
    val thicks =
      listOf(
        Triple("60p", terracottaBook, "Machado de Assis" to 60),
        Triple("157p", book157, "Mariana Salomão Carrara" to 157),
        Triple("420p", terracottaBook, "Machado de Assis" to 420),
        Triple("950p", terracottaBook, "Machado de Assis" to 950),
      )
    val macroViews =
      listOf(
        "A · Frente (12,26)" to BookStage3dPose(12f, 26f),
        "A/C · Oblíqua (67,26)" to BookStage3dPose(67f, 26f),
        "B/C · Superior (0,26)" to BookStage3dPose(0f, 26f),
        "B · Traseira (165,24)" to BookStage3dPose(165f, 24f),
      )
    val sheet1 = Bitmap.createBitmap(thicks.size * tW, macroViews.size * tH, Bitmap.Config.ARGB_8888)
    val c1 = AndroidCanvas(sheet1)
    c1.drawColor(AndroidColor.rgb(245, 241, 234))
    try {
      for (r in macroViews.indices) {
        val (vLbl, pose) = macroViews[r]
        for (c in thicks.indices) {
          val (tLbl, title, pair) = thicks[c]
          val bmp = captureCrop(title, pair.first, AppThemeMode.PAPER, pose, pair.second)
          try {
            c1.drawBitmap(bmp, null, android.graphics.Rect(c * tW, r * tH + 24, (c + 1) * tW, (r + 1) * tH), null)
            c1.drawText("$phase · $tLbl · $vLbl", c * tW + 8f, r * tH + 17f, lp)
          } finally {
            bmp.recycle()
          }
        }
      }
    } finally {
      FileOutputStream(File(outDir, "${phase}_abc_thickness_macros.png")).use {
        sheet1.compress(Bitmap.CompressFormat.PNG, 100, it)
      }
      sheet1.recycle()
    }

    // Sheet 2: Continuous yaw transitions near 90°, 180°, 270° + Themes (PAPER, SEPIA, INK)
    val transViews =
      listOf(
        "86,20" to BookStage3dPose(86f, 20f),
        "90,0" to BookStage3dPose(90f, 0f),
        "94,20" to BookStage3dPose(94f, 20f),
        "172,24" to BookStage3dPose(172f, 24f),
        "180,24" to BookStage3dPose(180f, 24f),
        "188,24" to BookStage3dPose(188f, 24f),
        "262,26" to BookStage3dPose(262f, 26f),
        "270,26" to BookStage3dPose(270f, 26f),
        "278,26" to BookStage3dPose(278f, 26f),
      )
    val themes = listOf(AppThemeMode.PAPER, AppThemeMode.SEPIA, AppThemeMode.INK)
    val sW = 240
    val sH = 260
    val sheet2 = Bitmap.createBitmap(transViews.size * sW, themes.size * sH, Bitmap.Config.ARGB_8888)
    val c2 = AndroidCanvas(sheet2)
    c2.drawColor(AndroidColor.rgb(245, 241, 234))
    val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.rgb(35, 30, 26); textSize = 13f }
    try {
      for (r in themes.indices) {
        for (c in transViews.indices) {
          val (vLbl, pose) = transViews[c]
          val bmp = captureCrop(terracottaBook, "Machado de Assis", themes[r], pose, 420, cropW = 0.58f, cropH = 0.56f)
          try {
            c2.drawBitmap(bmp, null, android.graphics.Rect(c * sW, r * sH + 20, (c + 1) * sW, (r + 1) * sH), null)
            c2.drawText("$phase · ${themes[r]} · $vLbl", c * sW + 5f, r * sH + 15f, sp)
          } finally {
            bmp.recycle()
          }
        }
      }
    } finally {
      FileOutputStream(File(outDir, "${phase}_abc_transitions_themes.png")).use {
        sheet2.compress(Bitmap.CompressFormat.PNG, 100, it)
      }
      sheet2.recycle()
    }
  }

  @Test
  fun verifiesAbcArtifactsEliminatedAcrossThicknessesAndPoses() {
    val density = 3.0f
    val coverW = 156f * density
    val coverH = 234f * density
    val pageCounts = listOf(60, 157, 420, 950)
    val poses =
      listOf(
        BookStage3dPose(0f, 26f),
        BookStage3dPose(12f, 26f),
        BookStage3dPose(67f, 26f),
        BookStage3dPose(90f, 0f),
        BookStage3dPose(165f, 24f),
        BookStage3dPose(180f, 24f),
        BookStage3dPose(262f, 26f),
        BookStage3dPose(270f, 26f),
        BookStage3dPose(278f, 26f),
      )
    val scratch = StageRibbonQuadScratch()

    for (pages in pageCounts) {
      val thickness = calculateStageBookThicknessPx(coverW, pages, density)
      for (pose in poses) {
        val proj =
          calculateBookStage3dProjection(
            widthPx = coverW,
            heightPx = coverH,
            thicknessPx = thickness,
            pose = pose,
            centerX = coverW * 0.85f,
            centerY = coverH * 0.65f,
            boardOverhangPx = BookStage3dDefaults.BOARD_OVERHANG_DP.value * density,
            frontBoardTargetPx = BookStage3dDefaults.FRONT_BOARD_BASE_DP.value * density,
            backBoardTargetPx = BookStage3dDefaults.BACK_BOARD_BASE_DP.value * density,
            shadowGapPx = BookStage3dDefaults.SHADOW_GAP_DP.value * density,
            spineRadiusPx = 8f * density,
            foreRadiusPx = 16f * density,
          )
        BookStage3dRibbonGeometry.populate(proj, density, scratch)
        val ctx = "pages=$pages yaw=${pose.yawDeg} pitch=${pose.pitchDeg}"
        val halfD = proj.thicknessPx * 0.5f
        val zBackInner = halfD - proj.backBoardThicknessPx
        val halfT = scratch.ribbonThicknessPx * 0.5f
        val drapeStart = scratch.drapeStartIdx

        // Fix A: Smooth W transition into Stage 3 (no concentrated twist at cover lip) + gentle incoming Z slope
        for (i in maxOf(1, drapeStart - 3) until drapeStart) {
          val dw =
            (scratch.stWx[i - 1] * scratch.stWx[i] +
              scratch.stWy[i - 1] * scratch.stWy[i] +
              scratch.stWz[i - 1] * scratch.stWz[i])
              .coerceIn(-1f, 1f)
          val wTurn = kotlin.math.acos(dw)
          assertTrue("Fix A: Rim width twist too abrupt at $ctx i=$i (wTurn=$wTurn)", wTurn <= 0.14f)
        }
        val dzIn = kotlin.math.abs(scratch.stZ[drapeStart] - scratch.stZ[drapeStart - 1])
        val dyIn = kotlin.math.abs(scratch.stY[drapeStart] - scratch.stY[drapeStart - 1]).coerceAtLeast(1e-4f)
        assertTrue("Fix A: Incoming Z/Y slope too steep at $ctx (ratio=${dzIn / dyIn})", dzIn / dyIn <= 0.25f)

        // Fix A (independent contact shadow): strictly non-negative & no multiple stations piled at y==0
        var zeroYCount = 0
        for (i in 0 until scratch.shadowPointCount) {
          assertTrue("Fix A: shadowLeftY negative at $ctx", scratch.shadowLeftY[i] >= 0f)
          assertTrue("Fix A: shadowRightY negative at $ctx", scratch.shadowRightY[i] >= 0f)
          if (scratch.shadowLeftY[i] == 0f && scratch.shadowRightY[i] == 0f) zeroYCount++
        }
        assertTrue("Fix A: contact shadow piled multiple stations onto y=0 at $ctx ($zeroYCount)", zeroYCount <= 1)

        // Fix B: Full cross-section (center + |Wz|*hw + |Nz|*halfT) strictly inside rear page cut zBackInner
        var worstRearMarginPx = Float.MAX_VALUE
        for (i in 0 until drapeStart) {
          val hw = scratch.stHalfW[i]
          val zRear =
            scratch.stZ[i] +
              abs(scratch.stWz[i]) * hw +
              abs(scratch.stNz[i]) * halfT
          val margin = zBackInner - zRear
          if (margin < worstRearMarginPx) worstRearMarginPx = margin
          assertTrue(
            "Fix B: Ribbon cross-section exceeds zBackInner at $ctx i=$i (zRear=$zRear > zBackInner=$zBackInner)",
            zRear <= zBackInner + 0.01f,
          )
        }

        // Fix C: Exact station at headbandInnerFootX with monotonic under->over flag & feathered pShAlphaMul
        var boundaryIdx = -1
        for (i in 1 until scratch.stationCount) {
          if (scratch.stIsUnderHeadband[i - 1] && !scratch.stIsUnderHeadband[i]) {
            assertEquals("Fix C: Expected single under->over transition at $ctx", -1, boundaryIdx)
            boundaryIdx = i
          } else if (boundaryIdx >= 0) {
            assertFalse("Fix C: Station reverted under headband after boundary at $ctx i=$i", scratch.stIsUnderHeadband[i])
          }
        }
        assertTrue("Fix C: Missing headband boundary station at $ctx", boundaryIdx > 0)
        assertTrue(
          "Fix C: Boundary station must sit on headbandInnerFootX at $ctx (x=${scratch.stX[boundaryIdx]}, foot=${scratch.headbandInnerFootXLocal})",
          abs(scratch.stX[boundaryIdx] - scratch.headbandInnerFootXLocal) <= 0.02f,
        )
        assertTrue("Fix C: Expected >=8 page shadow quads at $ctx (${scratch.pageShadowCount})", scratch.pageShadowCount >= 8)
        for (k in 0 until scratch.pageShadowCount) {
          val m = scratch.pShAlphaMul[k]
          assertTrue("Fix C: Invalid pShAlphaMul=$m at $ctx k=$k", m.isFinite() && m in 0f..1.35f)
        }
        assertTrue(
          "Fix C: Page shadow must fade in softly from headband foot at $ctx (m0=${scratch.pShAlphaMul[0]}, m3=${scratch.pShAlphaMul[3]})",
          scratch.pShAlphaMul[0] < scratch.pShAlphaMul[3],
        )
        assertTrue(
          "Fix C: Page shadow must fade out softly before corner at $ctx (last=${scratch.pShAlphaMul[scratch.pageShadowCount - 1]})",
          scratch.pShAlphaMul[scratch.pageShadowCount - 1] < 0.75f,
        )

        if (pose.yawDeg == 0f && pose.pitchDeg == 26f) {
          println(
            "ABC OK ${pages}p: rearMinMargin=${"%.2f".format(worstRearMarginPx / density)}dp " +
              "inSlope=${"%.3f".format(dzIn / dyIn)} " +
              "hbIdx=$boundaryIdx xErr=${"%.4f".format(abs(scratch.stX[boundaryIdx] - scratch.headbandInnerFootXLocal))} " +
              "pSh=[${"%.2f".format(scratch.pShAlphaMul[0])}..${"%.2f".format(scratch.pShAlphaMul[scratch.pageShadowCount - 1])}]"
          )
        }
      }
    }
  }


  @Test
  fun ribbonCrossesRimOverBoardAndNeverTunnelsThroughFrontBoard() {
    // Regression for the 2026-12-22 screenshots (yaw 354 pitch -16 and yaw 262 pitch +26):
    // the old diagonal fold traveled ~24dp behind the front cover and was painted over it,
    // reading as a floating horizontal tail. The centerline must cross over the rim instead.
    val density = 3.0f
    val coverW = 156f * density
    val coverH = 234f * density
    val scratch = StageRibbonQuadScratch()
    for (pages in listOf(60, 157, 420, 950)) {
      val thickness = calculateStageBookThicknessPx(coverW, pages, density)
      for (pose in listOf(BookStage3dPose(354f, -16f), BookStage3dPose(262f, 26f))) {
        val proj =
          calculateBookStage3dProjection(
            widthPx = coverW,
            heightPx = coverH,
            thicknessPx = thickness,
            pose = pose,
            centerX = coverW * 0.85f,
            centerY = coverH * 0.65f,
            boardOverhangPx = BookStage3dDefaults.BOARD_OVERHANG_DP.value * density,
            frontBoardTargetPx = BookStage3dDefaults.FRONT_BOARD_BASE_DP.value * density,
            backBoardTargetPx = BookStage3dDefaults.BACK_BOARD_BASE_DP.value * density,
            shadowGapPx = BookStage3dDefaults.SHADOW_GAP_DP.value * density,
            spineRadiusPx = 8f * density,
            foreRadiusPx = 16f * density,
          )
        BookStage3dRibbonGeometry.populate(proj, density, scratch)
        val ctx = "pages=$pages yaw=${pose.yawDeg} pitch=${pose.pitchDeg}"
        val halfH = proj.heightPx * 0.5f
        val halfD = proj.thicknessPx * 0.5f
        val rimY = -halfH
        val zFrontOuter = -halfD
        val zFrontInner = -halfD + proj.frontBoardThicknessPx
        val eps = 0.01f * density

        for (i in 0 until scratch.stationCount) {
          val y = scratch.stY[i]
          val z = scratch.stZ[i]
          assertFalse(
            "Station $i tunnels through the front board volume at $ctx (y=$y z=$z rim=$rimY boardZ=[$zFrontOuter,$zFrontInner])",
            y > rimY + eps && z > zFrontOuter + eps && z < zFrontInner - eps,
          )
        }

        val crest = scratch.foldStartIdx
        assertTrue(
          "Crest station must sit above the rim at $ctx (y=${scratch.stY[crest]} rim=$rimY)",
          scratch.stY[crest] < rimY - 0.30f * density,
        )
        assertTrue(
          "Crest station must be over the board top edge at $ctx (z=${scratch.stZ[crest]})",
          scratch.stZ[crest] in zFrontOuter..zFrontInner,
        )
        for (i in crest until scratch.stationCount) {
          assertTrue(
            "Exterior station $i must be above the rim or in front of the cover at $ctx (y=${scratch.stY[i]} z=${scratch.stZ[i]})",
            scratch.stY[i] <= rimY + eps || scratch.stZ[i] <= zFrontOuter + eps,
          )
        }

        // Glide + flat turn stay seated on the page cut (no hovering ribbon over the pages).
        for (i in 0 until scratch.stationCount) {
          if (scratch.stS[i] in 0.14f..0.44f) {
            assertTrue(
              "Seated lead station $i floats over the pages at $ctx (h=${scratch.stPageHeight[i] / density}dp)",
              scratch.stPageHeight[i] <= 0.35f * density,
            )
          }
        }

        // Contact shadow traces only ribbon in front of the cover, never the crest/wrap.
        assertTrue("Contact shadow must exist at $ctx", scratch.shadowPointCount > 10)
        for (i in 0 until scratch.shadowPointCount) {
          assertTrue(
            "Contact shadow point $i starts above the drape at $ctx (y=${scratch.shadowLeftY[i] / density}dp)",
            scratch.shadowLeftY[i] >= 0.70f * density && scratch.shadowRightY[i] >= 0.70f * density,
          )
        }

        if (pose.yawDeg == 354f) {
          // No horizontal tail: visible exterior quads stay within the drape column
          // (ribbon width + sway), instead of stretching ~24dp left across the cover.
          var minX = Float.MAX_VALUE
          var maxX = -Float.MAX_VALUE
          for (i in 0 until scratch.extCount) {
            if (!scratch.extIsVisible[i]) continue
            for (px in floatArrayOf(scratch.extP0x[i], scratch.extP1x[i], scratch.extP2x[i], scratch.extP3x[i])) {
              if (px < minX) minX = px
              if (px > maxX) maxX = px
            }
          }
          assertTrue(
            "Exterior bbox too wide at $ctx (${(maxX - minX) / density}dp): horizontal tail over the cover is back",
            maxX - minX <= 15.0f * density,
          )
        }
      }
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
