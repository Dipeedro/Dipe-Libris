package com.example.core.designsystem.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Matrix
import android.graphics.Paint
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.DipeRadii
import com.example.core.model.AppThemeMode
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
class BookStageCoverQuadPrototypeTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val tempFiles = mutableListOf<File>()

  @After
  fun cleanup() {
    tempFiles.forEach { runCatching { it.delete() } }
    tempFiles.clear()
    Coil.reset()
  }

  private fun createQuadrantCoverPng(
    context: Context,
    width: Int = 360,
    height: Int = 540,
  ): File {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    val paint = Paint()
    val halfW = width / 2f
    val halfH = height / 2f
    // Top-left: Red, Top-right: Blue, Bottom-right: Green, Bottom-left: Yellow
    paint.color = AndroidColor.rgb(220, 30, 30)
    canvas.drawRect(0f, 0f, halfW, halfH, paint)
    paint.color = AndroidColor.rgb(30, 70, 230)
    canvas.drawRect(halfW, 0f, width.toFloat(), halfH, paint)
    paint.color = AndroidColor.rgb(30, 190, 60)
    canvas.drawRect(halfW, halfH, width.toFloat(), height.toFloat(), paint)
    paint.color = AndroidColor.rgb(235, 200, 20)
    canvas.drawRect(0f, halfH, halfW, height.toFloat(), paint)

    val file = File(context.cacheDir, "stage1b1_quadrant_${width}x${height}_${System.nanoTime()}.png")
    FileOutputStream(file).use { out ->
      bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
    }
    bitmap.recycle()
    tempFiles.add(file)
    return file
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  private fun installTestImageLoader(context: Context) {
    val loader =
      ImageLoader.Builder(context)
        .allowHardware(false)
        .dispatcher(Dispatchers.Unconfined)
        .build()
    Coil.setImageLoader(loader)
  }

  private fun captureHostRegionBitmap(
    hostView: View,
    boundsInRoot: Rect,
  ): Bitmap {
    lateinit var cropped: Bitmap
    composeTestRule.runOnUiThread {
      val w = hostView.width.coerceAtLeast(1)
      val h = hostView.height.coerceAtLeast(1)
      val full = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
      val canvas = AndroidCanvas(full)
      hostView.draw(canvas)
      val left = boundsInRoot.left.roundToInt().coerceIn(0, w - 1)
      val top = boundsInRoot.top.roundToInt().coerceIn(0, h - 1)
      val cropW = boundsInRoot.width.roundToInt().coerceIn(1, w - left)
      val cropH = boundsInRoot.height.roundToInt().coerceIn(1, h - top)
      cropped = Bitmap.createBitmap(full, left, top, cropW, cropH)
      full.recycle()
    }
    return cropped
  }

  private fun mapLocalPoint(
    matrix: Matrix,
    x: Float,
    y: Float,
  ): Offset {
    val pts = floatArrayOf(x, y)
    matrix.mapPoints(pts)
    return Offset(pts[0], pts[1])
  }

  private fun samplePixel(bitmap: Bitmap, pt: Offset): Int {
    val px = pt.x.roundToInt().coerceIn(0, bitmap.width - 1)
    val py = pt.y.roundToInt().coerceIn(0, bitmap.height - 1)
    return bitmap.getPixel(px, py)
  }

  @Test
  fun coilPhotoCoverProjectsAccuratelyAcrossPerspectiveAnglesWithClippingAndNoBleed() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    installTestImageLoader(context)
    val coverFile = createQuadrantCoverPng(context, width = 360, height = 540)
    val bgColor = Color(0xFFF6F1E7)
    val bgArgb = AndroidColor.rgb(0xF6, 0xF1, 0xE7)

    var activePose by mutableStateOf(BookStage3dPose(0f, 0f))
    var latestMetrics: BookStageCoverQuadPrototypeMetrics? = null
    var capturedCoverWPx = 0f
    var capturedCoverHPx = 0f
    var capturedStageWPx = 0f
    var capturedStageHPx = 0f
    var foreRadiusPx = 0f
    var hostViewRef: View? = null
    var boxBoundsInRoot = Rect.Zero

    composeTestRule.setContent {
      val density = LocalDensity.current
      hostViewRef = LocalView.current
      val stageSizeDp = 300.dp
      val coverWidthDp = 156.dp
      capturedCoverWPx = with(density) { coverWidthDp.toPx() }
      capturedCoverHPx = capturedCoverWPx * 1.5f
      capturedStageWPx = with(density) { stageSizeDp.toPx() }
      capturedStageHPx = capturedStageWPx
      foreRadiusPx = with(density) { DipeRadii.coverForeEdge.toPx() }

      DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
        Box(
          modifier =
            Modifier.size(stageSizeDp)
              .background(bgColor)
              .onGloballyPositioned { boxBoundsInRoot = it.boundsInRoot() }
              .testTag("stage_capture_box"),
        ) {
          BookStageCoverQuadPrototype(
            title = "Dom Casmurro",
            author = "Machado de Assis",
            coverUri = coverFile.absolutePath,
            pose = activePose,
            coverWidthDp = coverWidthDp,
            showQuadDebugOverlay = false,
            modifier = Modifier.size(stageSizeDp),
            testTag = "proto_coil",
            onMetricsUpdated = { latestMetrics = it },
          )
        }
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.waitForIdle()
      latestMetrics?.renderedPhotoDrawable == true
    }

    val hostView = requireNotNull(hostViewRef)

    // Visible front-cover perspective scenarios: 0°/0°, -28°/+15° (3/4), +35°/-15°
    val visibleScenarios =
      listOf(
        BookStage3dPose(0f, 0f),
        BookStage3dPose(-28f, 15f),
        BookStage3dPose(35f, -15f),
      )

    for (pose in visibleScenarios) {
      composeTestRule.runOnUiThread { activePose = pose }
      composeTestRule.waitForIdle()

      val m = latestMetrics
      assertNotNull(m)
      assertTrue("Expected visible face for $pose", m!!.isFaceVisible)
      assertTrue("Expected valid homography for $pose", m.hasValidHomography)
      assertTrue("Expected Coil photo rendered for $pose", m.renderedPhotoDrawable)

      val proj =
        calculateBookStage3dProjection(
          widthPx = capturedCoverWPx,
          heightPx = capturedCoverHPx,
          thicknessPx = calculateStageBookThicknessPx(capturedCoverWPx, 320, 1f),
          pose = pose,
          centerX = capturedStageWPx * 0.5f,
          centerY = capturedStageHPx * 0.5f,
        )
      val matrix = Matrix()
      val ok =
        computeCoverQuadHomography(
          sourceWidth = capturedCoverWPx,
          sourceHeight = capturedCoverHPx,
          quad = proj.frontFace.quad,
          outMatrix = matrix,
          srcScratch = FloatArray(8),
          dstScratch = FloatArray(8),
          matrixValuesScratch = FloatArray(9),
        )
      assertTrue(ok)

      val rendered = captureHostRegionBitmap(hostView, boxBoundsInRoot)
      try {
        // Sample 4 interior quadrants mapped through the exact Stage 1A homography
        val tlSample = samplePixel(rendered, mapLocalPoint(matrix, capturedCoverWPx * 0.18f, capturedCoverHPx * 0.18f))
        val trSample = samplePixel(rendered, mapLocalPoint(matrix, capturedCoverWPx * 0.82f, capturedCoverHPx * 0.18f))
        val brSample = samplePixel(rendered, mapLocalPoint(matrix, capturedCoverWPx * 0.82f, capturedCoverHPx * 0.82f))
        val blSample = samplePixel(rendered, mapLocalPoint(matrix, capturedCoverWPx * 0.18f, capturedCoverHPx * 0.82f))

        assertTrue(
          "TL should be Red-dominant for $pose, got=${Integer.toHexString(tlSample)}",
          AndroidColor.red(tlSample) > 160 && AndroidColor.blue(tlSample) < 80,
        )
        assertTrue(
          "TR should be Blue-dominant for $pose, got=${Integer.toHexString(trSample)}",
          AndroidColor.blue(trSample) > 160 && AndroidColor.red(trSample) < 80,
        )
        assertTrue(
          "BR should be Green-dominant for $pose, got=${Integer.toHexString(brSample)}",
          AndroidColor.green(brSample) > 140 && AndroidColor.red(brSample) < 80,
        )
        assertTrue(
          "BL should be Yellow-dominant (R&G high, B low) for $pose, got=${Integer.toHexString(blSample)}",
          AndroidColor.red(blSample) > 160 && AndroidColor.green(blSample) > 140 && AndroidColor.blue(blSample) < 80,
        )

        // Rounded corner clipping check: just inside sharp bounding corner outside 16dp TR arc must stay background
        if (foreRadiusPx >= 8f) {
          val clippedTopRightCorner = samplePixel(rendered, mapLocalPoint(matrix, capturedCoverWPx - 1.5f, 1.5f))
          assertTrue(
            "Top-right 16dp rounded corner should be clipped to background for $pose, got=${Integer.toHexString(clippedTopRightCorner)}",
            abs(AndroidColor.red(clippedTopRightCorner) - AndroidColor.red(bgArgb)) <= 20 &&
              abs(AndroidColor.blue(clippedTopRightCorner) - AndroidColor.blue(bgArgb)) <= 20,
          )
        }

        // No pixel bleed outside quad edges (10px outside mid-edges)
        val outsideLeft = samplePixel(rendered, mapLocalPoint(matrix, -10f, capturedCoverHPx * 0.5f))
        val outsideRight = samplePixel(rendered, mapLocalPoint(matrix, capturedCoverWPx + 10f, capturedCoverHPx * 0.5f))
        val outsideTop = samplePixel(rendered, mapLocalPoint(matrix, capturedCoverWPx * 0.5f, -10f))
        val outsideBottom = samplePixel(rendered, mapLocalPoint(matrix, capturedCoverWPx * 0.5f, capturedCoverHPx + 10f))
        for ((label, argb) in listOf("left" to outsideLeft, "right" to outsideRight, "top" to outsideTop, "bottom" to outsideBottom)) {
          assertTrue(
            "Unexpected bleed outside $label edge at $pose: ${Integer.toHexString(argb)}",
            abs(AndroidColor.red(argb) - AndroidColor.red(bgArgb)) <= 12 &&
              abs(AndroidColor.green(argb) - AndroidColor.green(bgArgb)) <= 12 &&
              abs(AndroidColor.blue(argb) - AndroidColor.blue(bgArgb)) <= 12,
          )
        }
      } finally {
        rendered.recycle()
      }
    }

    // Edge-on & Back-facing angles for FRONT_COVER: 90°, 180°, 270° must cull cleanly with blank background
    val culledScenarios =
      listOf(
        BookStage3dPose(90f, 0f),
        BookStage3dPose(180f, 0f),
        BookStage3dPose(270f, 0f),
      )
    for (pose in culledScenarios) {
      composeTestRule.runOnUiThread { activePose = pose }
      composeTestRule.waitForIdle()

      val m = latestMetrics
      assertNotNull(m)
      assertFalse("Front cover must be culled at $pose", m!!.isFaceVisible)
      assertFalse("Homography must be disabled when culled at $pose", m.hasValidHomography)
      assertFalse("Must not render photo when culled at $pose", m.renderedPhotoDrawable)

      val rendered = captureHostRegionBitmap(hostView, boxBoundsInRoot)
      try {
        val centerPixel = rendered.getPixel(rendered.width / 2, rendered.height / 2)
        assertTrue(
          "Center pixel must remain clean background at culled angle $pose, got=${Integer.toHexString(centerPixel)}",
          abs(AndroidColor.red(centerPixel) - AndroidColor.red(bgArgb)) <= 10 &&
            abs(AndroidColor.green(centerPixel) - AndroidColor.green(bgArgb)) <= 10 &&
            abs(AndroidColor.blue(centerPixel) - AndroidColor.blue(bgArgb)) <= 10,
        )
      } finally {
        rendered.recycle()
      }
    }
  }

  @Test
  fun wideImageRespectsOriginalAspectRatioViaCenterCropWithoutStretching() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    installTestImageLoader(context)
    // 400x400 square image on a 2:3 cover -> left & right outer margins cropped under ContentScale.Crop
    val squareBitmap = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)
    val c = AndroidCanvas(squareBitmap)
    val p = Paint()
    p.color = AndroidColor.rgb(240, 20, 220)
    c.drawRect(0f, 0f, 400f, 400f, p)
    p.color = AndroidColor.rgb(20, 200, 220)
    c.drawRect(70f, 0f, 330f, 400f, p)
    val squareFile = File(context.cacheDir, "stage1b1_square_${System.nanoTime()}.png")
    FileOutputStream(squareFile).use { out -> squareBitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
    squareBitmap.recycle()
    tempFiles.add(squareFile)

    var latestMetrics: BookStageCoverQuadPrototypeMetrics? = null
    var hostViewRef: View? = null
    var boxBoundsInRoot = Rect.Zero

    composeTestRule.setContent {
      hostViewRef = LocalView.current
      DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
        Box(
          modifier =
            Modifier.size(300.dp)
              .onGloballyPositioned { boxBoundsInRoot = it.boundsInRoot() }
              .testTag("crop_stage"),
        ) {
          BookStageCoverQuadPrototype(
            title = "Square Photo Test",
            author = "Autor",
            coverUri = squareFile.absolutePath,
            pose = BookStage3dPose(-28f, 15f),
            coverWidthDp = 150.dp,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(300.dp),
            onMetricsUpdated = { latestMetrics = it },
          )
        }
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.waitForIdle()
      latestMetrics?.renderedPhotoDrawable == true
    }

    val rendered = captureHostRegionBitmap(requireNotNull(hostViewRef), boxBoundsInRoot)
    try {
      val center = rendered.getPixel(rendered.width / 2, rendered.height / 2)
      assertTrue(
        "Expected Cyan center pixel after aspect-preserving crop, got=${Integer.toHexString(center)}",
        AndroidColor.green(center) > 150 && AndroidColor.blue(center) > 150 && AndroidColor.red(center) < 80,
      )
    } finally {
      rendered.recycle()
    }
  }

  @Test
  fun typographicFallbackAndHarnessPresetsOperateCleanlyAcrossAllAngles() {
    var hostViewRef: View? = null
    var stageBounds = Rect.Zero

    composeTestRule.setContent {
      hostViewRef = LocalView.current
      DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
        Box(modifier = Modifier.onGloballyPositioned { stageBounds = it.boundsInRoot() }) {
          BookStageCoverQuadPrototypeHarness(
            title = "Grande Sertão: Veredas",
            author = "João Guimarães Rosa",
            coverUri = null,
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("prototype_cover_quad").assertIsDisplayed()

    // Cycle through all required presets and confirm UI updates cleanly without crashes
    listOf("0° / 0°", "+35° / -15°", "90° / 0°", "180° / 0°", "270° / 0°", "-28° / +15°").forEach { label ->
      composeTestRule.onNodeWithText(label).performClick()
      composeTestRule.waitForIdle()
    }
    composeTestRule.onNodeWithText("visível=true", substring = true).assertIsDisplayed()
    composeTestRule.onNodeWithText("homografia=true", substring = true).assertIsDisplayed()

    val rendered = captureHostRegionBitmap(requireNotNull(hostViewRef), stageBounds)
    try {
      assertTrue(rendered.width > 100 && rendered.height > 100)
    } finally {
      rendered.recycle()
    }
  }

  @Test
  fun homographyGuardRejectsDegenerateInvertedAndNonFiniteQuads() {
    val matrix = Matrix()
    val src = FloatArray(8)
    val dst = FloatArray(8)
    val vals = FloatArray(9)

    // Collinear (edge-on 90°)
    val collinear = BookStageQuad2D(Offset(100f, 50f), Offset(100f, 50f), Offset(100f, 350f), Offset(100f, 350f))
    assertFalse(computeCoverQuadHomography(200f, 300f, collinear, matrix, src, dst, vals))

    // Back-facing inverted winding (180°)
    val counterClockwise = BookStageQuad2D(Offset(200f, 50f), Offset(50f, 50f), Offset(50f, 350f), Offset(200f, 350f))
    assertFalse(computeCoverQuadHomography(200f, 300f, counterClockwise, matrix, src, dst, vals))

    // Non-finite
    val nonFinite = BookStageQuad2D(Offset(Float.NaN, 50f), Offset(200f, 50f), Offset(200f, 350f), Offset(50f, 350f))
    assertFalse(computeCoverQuadHomography(200f, 300f, nonFinite, matrix, src, dst, vals))

    // Concave / self-intersecting bow-tie
    val bowTie = BookStageQuad2D(Offset(50f, 50f), Offset(200f, 350f), Offset(200f, 50f), Offset(50f, 350f))
    assertFalse(computeCoverQuadHomography(200f, 300f, bowTie, matrix, src, dst, vals))

    // Valid perspective trapezoid
    val trapezoid = BookStageQuad2D(Offset(60f, 40f), Offset(210f, 65f), Offset(210f, 335f), Offset(60f, 360f))
    assertTrue(computeCoverQuadHomography(200f, 300f, trapezoid, matrix, src, dst, vals))
  }
}
