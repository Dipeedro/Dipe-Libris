package com.example.core.designsystem.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.LightingColorFilter
import android.graphics.LinearGradient as AndroidLinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader as AndroidShader
import android.graphics.drawable.BitmapDrawable
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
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
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import com.example.core.designsystem.DefaultCoverTokens
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.DipeRadii
import com.example.core.designsystem.DipeTypographyExtensions
import com.example.core.designsystem.InkColorScheme
import com.example.core.designsystem.LocalDipeTypography
import com.example.core.designsystem.PaperColorScheme
import com.example.core.designsystem.SepiaColorScheme
import com.example.core.model.AppThemeMode
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.After
import org.junit.Assert.assertEquals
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
class CinematicBook3dStageTest {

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
    paint.color = AndroidColor.rgb(215, 42, 42)
    canvas.drawRect(0f, 0f, halfW, halfH, paint)
    paint.color = AndroidColor.rgb(32, 82, 224)
    canvas.drawRect(halfW, 0f, width.toFloat(), halfH, paint)
    paint.color = AndroidColor.rgb(36, 178, 72)
    canvas.drawRect(halfW, halfH, width.toFloat(), height.toFloat(), paint)
    paint.color = AndroidColor.rgb(228, 192, 34)
    canvas.drawRect(0f, halfH, halfW, height.toFloat(), paint)

    val file = File(context.cacheDir, "stage1b2_cover_${width}x${height}_${System.nanoTime()}.png")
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

  private fun argbLuminance(argb: Int): Float {
    val r = AndroidColor.red(argb) / 255f
    val g = AndroidColor.green(argb) / 255f
    val b = AndroidColor.blue(argb) / 255f
    return 0.2126f * r + 0.7152f * g + 0.0722f * b
  }

  @Test
  fun materialsAndDirectionalLightingRespectAllThemesAndFrontCoverFidelity() {
    val entry = DefaultCoverTokens.paletteFor("Dom Casmurro", "Machado de Assis")
    val analysis = BookCoverAnalyzer.analyzeTypographicCover(entry, "Dom Casmurro", "Machado de Assis")

    assertEquals(BookStageThemeTone.PAPER, resolveBookStageThemeTone(PaperColorScheme))
    assertEquals(BookStageThemeTone.SEPIA, resolveBookStageThemeTone(SepiaColorScheme))
    assertEquals(BookStageThemeTone.INK, resolveBookStageThemeTone(InkColorScheme))

    val paperMat = resolveBookStageMaterialPalette(analysis, entry, BookStageThemeTone.PAPER)
    val sepiaMat = resolveBookStageMaterialPalette(analysis, entry, BookStageThemeTone.SEPIA)
    val inkMat = resolveBookStageMaterialPalette(analysis, entry, BookStageThemeTone.INK)

    assertTrue("Ink paper tone must stay calmer than bright Paper", inkMat.paperBaseColor.luminance() < paperMat.paperBaseColor.luminance())
    assertTrue("Paper theme page block must stay lighter/neutral than Sepia", paperMat.paperBaseColor.luminance() > sepiaMat.paperBaseColor.luminance())
    assertTrue(
      "Sepia paper must carry distinctly warmer aged tone than Paper",
      (sepiaMat.paperBaseColor.red - sepiaMat.paperBaseColor.blue) >
        (paperMat.paperBaseColor.red - paperMat.paperBaseColor.blue),
    )
    assertTrue("Ink theme must expose subtle ambient rim highlight", inkMat.rimHighlightAlpha > 0f)
    assertEquals("Light themes must keep zero Ink rim highlight", 0f, paperMat.rimHighlightAlpha, 1e-4f)
    assertTrue("Sepia paper must carry warm hue", sepiaMat.paperBaseColor.red > sepiaMat.paperBaseColor.blue)
    assertTrue("Ink contact shadow needs strong contrast", inkMat.contactShadowMaxAlpha > paperMat.contactShadowMaxAlpha)

    val frontLight = BookStage3dLighting.directionalLuminance(StageVec3(0f, 0f, -1f))
    val topLight = BookStage3dLighting.directionalLuminance(StageVec3(0f, -1f, 0f))
    val bottomLight = BookStage3dLighting.directionalLuminance(StageVec3(0f, +1f, 0f))
    assertTrue("Top edge must receive stronger key illumination than bottom edge", topLight > bottomLight)
    assertTrue("Front face luminance must be well lit", frontLight > 0.65f)

    val directFrontVeil =
      BookStage3dLighting.coverGrazingShadeAlpha(
        facingRatio = 0.99f,
        normal3d = StageVec3(0f, 0f, -1f),
        isFrontCover = true,
      )
    val steepFrontVeil =
      BookStage3dLighting.coverGrazingShadeAlpha(
        facingRatio = 0.12f,
        normal3d = StageVec3(+0.98f, 0f, -0.18f),
        isFrontCover = true,
      )
    assertEquals("Direct front cover should have zero darkening veil", 0f, directFrontVeil, 0.01f)
    assertTrue("Steep angle must remain subtle (<0.18)", steepFrontVeil in 0.05f..0.18f)
  }

  @Test
  fun full360RotationWithPhotoCoverRendersAllFacesContinuouslyIncluding90TransitionAndShadow() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    installTestImageLoader(context)
    val coverFile = createQuadrantCoverPng(context, 360, 540)
    val bgColor = Color(0xFFFAF8F3)
    val bgArgb = AndroidColor.rgb(0xFA, 0xF8, 0xF3)

    var activePose by mutableStateOf(BookStage3dPose(0f, 0f))
    var activePages by mutableStateOf<Int?>(480)
    var latestMetrics: BookStage3dMetrics? = null
    var capturedCoverWPx = 0f
    var capturedCoverHPx = 0f
    var capturedStageWPx = 0f
    var capturedStageHPx = 0f
    var hostViewRef: View? = null
    var boxBounds = Rect.Zero

    composeTestRule.setContent {
      val density = LocalDensity.current
      hostViewRef = LocalView.current
      val stageSizeDp = 320.dp
      val coverWidthDp = 152.dp
      capturedCoverWPx = with(density) { coverWidthDp.toPx() }
      capturedCoverHPx = capturedCoverWPx * 1.5f
      capturedStageWPx = with(density) { stageSizeDp.toPx() }
      capturedStageHPx = capturedStageWPx

      DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
        Box(
          modifier =
            Modifier.size(stageSizeDp)
              .background(bgColor)
              .onGloballyPositioned { boxBounds = it.boundsInRoot() },
        ) {
          CinematicBook3dStage(
            title = "Grande Sertão: Veredas",
            author = "João Guimarães Rosa",
            coverUri = coverFile.absolutePath,
            publisherText = "Companhia das Letras",
            publicationYear = 1956,
            totalPages = activePages,
            isFavorite = true,
            pose = activePose,
            coverWidthDp = coverWidthDp,
            modifier = Modifier.size(stageSizeDp),
            testTag = "stage_photo_test",
            onMetricsUpdated = { latestMetrics = it },
          )
        }
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.waitForIdle()
      latestMetrics?.renderedPhotoFrontCover == true
    }

    val hostView = requireNotNull(hostViewRef)

    // 1. 0° / 0° & 360° / 0°: faithful front cover quadrants + contact shadow
    for (pose in listOf(BookStage3dPose(0f, 0f), BookStage3dPose(360f, 0f))) {
      composeTestRule.runOnUiThread { activePose = pose }
      composeTestRule.waitForIdle()

      val m = requireNotNull(latestMetrics)
      assertTrue(m.isFrontHomographyValid)
      assertFalse(m.isBackHomographyValid)
      assertTrue(BookStageFaceRole.FRONT_COVER in m.visibleFaceRoles)

      val proj =
        calculateBookStage3dProjection(
          widthPx = capturedCoverWPx,
          heightPx = capturedCoverHPx,
          thicknessPx = m.thicknessPx,
          pose = pose,
          centerX = capturedStageWPx * 0.5f,
          centerY = capturedStageHPx * 0.47f,
        )
      val matrix = Matrix()
      assertTrue(
        computeStageFaceHomography(
          sourceWidth = capturedCoverWPx,
          sourceHeight = capturedCoverHPx,
          quad = proj.frontFace.quad,
          outMatrix = matrix,
          srcScratch = FloatArray(8),
          dstScratch = FloatArray(8),
          matrixValuesScratch = FloatArray(9),
        ),
      )

      val rendered = captureHostRegionBitmap(hostView, boxBounds)
      try {
        val tl = samplePixel(rendered, mapLocalPoint(matrix, capturedCoverWPx * 0.20f, capturedCoverHPx * 0.20f))
        val tr = samplePixel(rendered, mapLocalPoint(matrix, capturedCoverWPx * 0.80f, capturedCoverHPx * 0.20f))
        assertTrue("Front TL must remain clean Red", AndroidColor.red(tl) > 170 && AndroidColor.blue(tl) < 80)
        assertTrue("Front TR must remain clean Blue", AndroidColor.blue(tr) > 170 && AndroidColor.red(tr) < 80)

        // Verify NO sharp triangular spine-corner ears stick outside the 8dp rounded spine corners at 0°
        val outsideSpineTopLeft = samplePixel(rendered, mapLocalPoint(matrix, 1f, 1f))
        val outsideSpineBotLeft = samplePixel(rendered, mapLocalPoint(matrix, 1f, capturedCoverHPx - 1f))
        assertTrue(
          "Spine top-left outer corner at 0° must stay clean background (no triangular ear), got=${Integer.toHexString(outsideSpineTopLeft)}",
          abs(AndroidColor.red(outsideSpineTopLeft) - AndroidColor.red(bgArgb)) <= 16 &&
            abs(AndroidColor.blue(outsideSpineTopLeft) - AndroidColor.blue(bgArgb)) <= 16,
        )
        val botR = AndroidColor.red(outsideSpineBotLeft)
        val botG = AndroidColor.green(outsideSpineBotLeft)
        val botB = AndroidColor.blue(outsideSpineBotLeft)
        assertTrue(
          "Spine bottom-left outer corner at 0° must stay neutral bg/shadow (no triangular ear or yellow bleed), got=${Integer.toHexString(outsideSpineBotLeft)}",
          botR > 180 && botG > 180 && botB > 180 && abs(botR - botB) <= 18,
        )

        // Contact shadow sits below book bottom and dims paper background slightly
        val shadowY = proj.shadow.groundY.roundToInt().coerceIn(0, rendered.height - 1)
        val shadowX = (proj.shadow.centerX + proj.shadow.contactBiasX).roundToInt().coerceIn(0, rendered.width - 1)
        val shadowSample = rendered.getPixel(shadowX, shadowY)
        assertTrue(
          "Contact shadow pixel must be noticeably darker than Paper bg",
          argbLuminance(shadowSample) < argbLuminance(bgArgb) - 0.03f,
        )
      } finally {
        rendered.recycle()
      }
    }

    // 2. -28° / +15°: Front + Crowned Spine + Top Edge Pages
    composeTestRule.runOnUiThread { activePose = BookStage3dPose(-28f, 15f) }
    composeTestRule.waitForIdle()
    val threeQuarterLeft = requireNotNull(latestMetrics)
    assertTrue(threeQuarterLeft.isFrontHomographyValid)
    assertTrue(BookStageFaceRole.SPINE in threeQuarterLeft.visibleFaceRoles)
    assertTrue(BookStageFaceRole.TOP_EDGE_PAGES in threeQuarterLeft.visibleFaceRoles)
    assertTrue(threeQuarterLeft.visibleSpineSegmentCount >= 4)

    // Verify rounded 16dp top-right corner of front cover does NOT have a protruding square rim horn
    val projLeft34 =
      calculateBookStage3dProjection(
        widthPx = capturedCoverWPx,
        heightPx = capturedCoverHPx,
        thicknessPx = threeQuarterLeft.thicknessPx,
        pose = BookStage3dPose(-28f, 15f),
        centerX = capturedStageWPx * 0.5f,
        centerY = capturedStageHPx * 0.47f,
      )
    val leftMatrix = Matrix()
    assertTrue(
      computeStageFaceHomography(
        capturedCoverWPx,
        capturedCoverHPx,
        projLeft34.frontFace.quad,
        leftMatrix,
        FloatArray(8),
        FloatArray(8),
        FloatArray(9),
      ),
    )
    val renderedLeft34 = captureHostRegionBitmap(hostView, boxBounds)
    try {
      // Sample right at the unrounded bounding corner (outside the 16dp corner arc)
      val outsideRoundedCorner =
        samplePixel(renderedLeft34, mapLocalPoint(leftMatrix, capturedCoverWPx - 1f, 1f))
      assertTrue(
        "Unrounded fore-edge corner tip must stay clean background (rounded shell continuity), got=${Integer.toHexString(outsideRoundedCorner)}",
        abs(AndroidColor.red(outsideRoundedCorner) - AndroidColor.red(bgArgb)) <= 22 &&
          abs(AndroidColor.blue(outsideRoundedCorner) - AndroidColor.blue(bgArgb)) <= 22,
      )
    } finally {
      renderedLeft34.recycle()
    }

    // 3. +35° / -15°: Fore-Edge Pages + Bottom Edge Pages + Front Cover + Contact bias right
    composeTestRule.runOnUiThread { activePose = BookStage3dPose(35f, -15f) }
    composeTestRule.waitForIdle()
    val threeQuarterRight = requireNotNull(latestMetrics)
    assertTrue(BookStageFaceRole.FORE_EDGE_PAGES in threeQuarterRight.visibleFaceRoles)
    assertTrue(BookStageFaceRole.BOTTOM_EDGE_PAGES in threeQuarterRight.visibleFaceRoles)
    assertTrue(threeQuarterRight.isFrontHomographyValid)
    assertTrue(
      "Shadow contactBiasX should differ across -28° vs +35°",
      abs(threeQuarterRight.shadowMetrics.contactBiasX - threeQuarterLeft.shadowMetrics.contactBiasX) > 2f ||
        threeQuarterRight.shadowMetrics.centerX != threeQuarterLeft.shadowMetrics.centerX,
    )

    // Verify NO sharp fore-edge board horns stick past 16dp cover corners in +35° / -15°
    val projRight34 =
      calculateBookStage3dProjection(
        widthPx = capturedCoverWPx,
        heightPx = capturedCoverHPx,
        thicknessPx = threeQuarterRight.thicknessPx,
        pose = BookStage3dPose(35f, -15f),
        centerX = capturedStageWPx * 0.5f,
        centerY = capturedStageHPx * 0.47f,
      )
    val rightMatrix = Matrix()
    assertTrue(
      computeStageFaceHomography(
        capturedCoverWPx,
        capturedCoverHPx,
        projRight34.frontFace.quad,
        rightMatrix,
        FloatArray(8),
        FloatArray(8),
        FloatArray(9),
      ),
    )
    val renderedRight34 = captureHostRegionBitmap(hostView, boxBounds)
    try {
      val outsideTopFore = samplePixel(renderedRight34, mapLocalPoint(rightMatrix, capturedCoverWPx - 1f, 1f))
      val outsideBotFore = samplePixel(renderedRight34, mapLocalPoint(rightMatrix, capturedCoverWPx - 1f, capturedCoverHPx - 1f))
      assertTrue(
        "Top fore-edge corner outside 16dp arc must stay background (no sharp rim horn), got=${Integer.toHexString(outsideTopFore)}",
        abs(AndroidColor.red(outsideTopFore) - AndroidColor.red(bgArgb)) <= 22 &&
          abs(AndroidColor.blue(outsideTopFore) - AndroidColor.blue(bgArgb)) <= 22,
      )
      val botR = AndroidColor.red(outsideBotFore)
      val botG = AndroidColor.green(outsideBotFore)
      val botB = AndroidColor.blue(outsideBotFore)
      assertTrue(
        "Bottom fore-edge corner outside 16dp arc must stay neutral bg/shadow (no sharp rim horn), got=${Integer.toHexString(outsideBotFore)}",
        botR > 180 && botG > 180 && botB > 180 && abs(botR - botB) <= 18,
      )
    } finally {
      renderedRight34.recycle()
    }

    // 4. Smooth transition around 90° (88° -> 90° -> 92°): Fore-edge pages & board rims always intact
    for (yaw in listOf(88f, 89.5f, 90f, 90.5f, 92f)) {
      composeTestRule.runOnUiThread { activePose = BookStage3dPose(yaw, 4f) }
      composeTestRule.waitForIdle()
      val m = requireNotNull(latestMetrics)
      assertTrue("Fore-edge pages must stay visible at yaw=$yaw", BookStageFaceRole.FORE_EDGE_PAGES in m.visibleFaceRoles)
      assertTrue("Front board fore rim must stay visible at yaw=$yaw", BookStageFaceRole.FRONT_BOARD_FORE_RIM in m.visibleFaceRoles)
      assertTrue("Back board fore rim must stay visible at yaw=$yaw", BookStageFaceRole.BACK_BOARD_FORE_RIM in m.visibleFaceRoles)

      val rendered90 = captureHostRegionBitmap(hostView, boxBounds)
      try {
        val midPixel = rendered90.getPixel(rendered90.width / 2, (rendered90.height * 0.47f).roundToInt())
        assertTrue(
          "Book edge at yaw=$yaw must render visible non-background pixels at center",
          abs(AndroidColor.red(midPixel) - AndroidColor.red(bgArgb)) > 6 ||
            abs(AndroidColor.blue(midPixel) - AndroidColor.blue(bgArgb)) > 6,
        )
      } finally {
        rendered90.recycle()
      }
    }

    // 5. 180° / 0°: Back cover active with BookBackDesignRenderer + Front culled
    composeTestRule.runOnUiThread { activePose = BookStage3dPose(180f, 0f) }
    composeTestRule.waitForIdle()
    val backMetrics = requireNotNull(latestMetrics)
    assertFalse(backMetrics.isFrontHomographyValid)
    assertTrue(backMetrics.isBackHomographyValid)
    assertTrue(BookStageFaceRole.BACK_COVER in backMetrics.visibleFaceRoles)

    val rendered180 = captureHostRegionBitmap(hostView, boxBounds)
    try {
      val backCenter = rendered180.getPixel(rendered180.width / 2, (rendered180.height * 0.47f).roundToInt())
      assertTrue(
        "Back cover center must paint distinct book surface rather than Paper bg",
        abs(AndroidColor.red(backCenter) - AndroidColor.red(bgArgb)) > 12 ||
          abs(AndroidColor.green(backCenter) - AndroidColor.green(bgArgb)) > 12 ||
          abs(AndroidColor.blue(backCenter) - AndroidColor.blue(bgArgb)) > 12,
      )
    } finally {
      rendered180.recycle()
    }

    // 6. 270° / 0°: Spine faces camera cleanly; front & back culled; ground shadow stays tightly seated
    composeTestRule.runOnUiThread { activePose = BookStage3dPose(270f, 0f) }
    composeTestRule.waitForIdle()
    val spineMetrics = requireNotNull(latestMetrics)
    assertFalse(spineMetrics.isFrontHomographyValid)
    assertFalse(spineMetrics.isBackHomographyValid)
    assertTrue(BookStageFaceRole.SPINE in spineMetrics.visibleFaceRoles)
    assertTrue(spineMetrics.visibleSpineSegmentCount >= 4)

    val rendered270 = captureHostRegionBitmap(hostView, boxBounds)
    try {
      val contactX = (spineMetrics.shadowMetrics.centerX + spineMetrics.shadowMetrics.contactBiasX).roundToInt().coerceIn(0, rendered270.width - 1)
      val contactY = (spineMetrics.shadowMetrics.bookBottomY + 2f).roundToInt().coerceIn(0, rendered270.height - 1)
      val contactSample = rendered270.getPixel(contactX, contactY)
      assertTrue(
        "Contact shadow at 270° must engage immediately below book bottom without a floating gap",
        argbLuminance(contactSample) < argbLuminance(bgArgb) - 0.02f,
      )
    } finally {
      rendered270.recycle()
    }
  }

  @Test
  fun pageCountsProduceMonotonicVisualThicknessFrom60To950AndValidFallbackForNull() {
    var activePages by mutableStateOf<Int?>(60)
    var latestMetrics: BookStage3dMetrics? = null

    composeTestRule.setContent {
      DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
        CinematicBook3dStage(
          title = "Os Sertões",
          author = "Euclides da Cunha",
          totalPages = activePages,
          pose = BookStage3dPose(90f, 0f),
          coverWidthDp = 152.dp,
          modifier = Modifier.size(300.dp),
          onMetricsUpdated = { latestMetrics = it },
        )
      }
    }

    val recordedThickness = mutableMapOf<Int?, Float>()
    for (pages in listOf(60, 250, 600, 950, null)) {
      composeTestRule.runOnUiThread { activePages = pages }
      composeTestRule.waitForIdle()
      val m = requireNotNull(latestMetrics)
      assertTrue(m.thicknessPx.isFinite() && m.thicknessPx > 4f)
      recordedThickness[pages] = m.thicknessPx
    }

    assertTrue("60p < 250p", recordedThickness[60]!! < recordedThickness[250]!!)
    assertTrue("250p < 600p", recordedThickness[250]!! < recordedThickness[600]!!)
    assertTrue("600p < 950p", recordedThickness[600]!! < recordedThickness[950]!!)
    val nullThickness = recordedThickness[null]!!
    assertTrue(
      "null pages fallback should sit safely within catalog bounds",
      nullThickness in recordedThickness[60]!!..recordedThickness[950]!!,
    )
  }

  @Test
  fun typographicCoverThemesAndHarnessControlsSwitchStatesWithoutArtifacts() {
    var hostViewRef: View? = null
    var stageBounds = Rect.Zero

    composeTestRule.setContent {
      hostViewRef = LocalView.current
      Box(modifier = Modifier.onGloballyPositioned { stageBounds = it.boundsInRoot() }) {
        CinematicBook3dStageHarness()
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("cinematic_book_3d_stage").assertIsDisplayed()

    // Test interactive theme switches: Sepia -> Ink -> Paper
    composeTestRule.onNodeWithText("Sepia").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Ink").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Paper").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    // Test page count controls: 60p -> 950p -> null -> 600p
    composeTestRule.onNodeWithText("60p").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("950p").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("null").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    // Test back-cover edition seed variation switches back artwork families deterministically
    composeTestRule.onNodeWithText("180° / 0°").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Edição B").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Edição C").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("yaw=180°", substring = true).performScrollTo().assertIsDisplayed()

    // Test angle sweep including 90° and 270°
    listOf("0° / 0°", "+35° / -15°", "90° / 0°", "270° / 0°", "-28° / +15°").forEach { label ->
      composeTestRule.onNodeWithText(label).performScrollTo().performClick()
      composeTestRule.waitForIdle()
    }
    composeTestRule.onNodeWithTag("harness_metrics_summary").performScrollTo().assertIsDisplayed()

    val rendered = captureHostRegionBitmap(requireNotNull(hostViewRef), stageBounds)
    try {
      assertTrue(rendered.width > 120 && rendered.height > 120)
    } finally {
      rendered.recycle()
    }
  }

  @Test
  fun continuousSpineR22HasNoDoubleTextureSeamsSilhouetteFrayingOrEndCapHolesAcrossAnglesAndThemes() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    installTestImageLoader(context)
    val coverFile = createQuadrantCoverPng(context, 360, 540)

    var activeTheme by mutableStateOf(AppThemeMode.PAPER)
    var activePose by mutableStateOf(BookStage3dPose(270f, 0f))
    var activeCoverUri by mutableStateOf<String?>(null)
    var activePages by mutableStateOf<Int?>(600)
    var capturedCoverWPx = 0f
    var capturedCoverHPx = 0f
    var capturedStageWPx = 0f
    var capturedStageHPx = 0f
    var hostViewRef: View? = null
    var boxBounds = Rect.Zero
    var latestMetrics: BookStage3dMetrics? = null

    composeTestRule.setContent {
      val density = LocalDensity.current
      hostViewRef = LocalView.current
      val stageSizeDp = 320.dp
      val coverWidthDp = 152.dp
      capturedCoverWPx = with(density) { coverWidthDp.toPx() }
      capturedCoverHPx = capturedCoverWPx * 1.5f
      capturedStageWPx = with(density) { stageSizeDp.toPx() }
      capturedStageHPx = capturedStageWPx

      val bg =
        when (activeTheme) {
          AppThemeMode.PAPER, AppThemeMode.SYSTEM -> PaperColorScheme.background
          AppThemeMode.SEPIA -> SepiaColorScheme.background
          AppThemeMode.INK -> InkColorScheme.background
        }

      DipeLibrisTheme(themeMode = activeTheme) {
        Box(
          modifier =
            Modifier.size(stageSizeDp)
              .background(bg)
              .onGloballyPositioned { boxBounds = it.boundsInRoot() },
        ) {
          CinematicBook3dStage(
            title = "Grande Sertão: Veredas",
            author = "João Guimarães Rosa",
            coverUri = activeCoverUri,
            publisherText = "Companhia das Letras",
            publicationYear = 1956,
            totalPages = activePages,
            isFavorite = true,
            pose = activePose,
            coverWidthDp = coverWidthDp,
            modifier = Modifier.size(stageSizeDp),
            onMetricsUpdated = { latestMetrics = it },
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    val hostView = requireNotNull(hostViewRef)

    fun colorDistToBg(argb: Int, bgArgb: Int): Int {
      return abs(AndroidColor.red(argb) - AndroidColor.red(bgArgb)) +
        abs(AndroidColor.green(argb) - AndroidColor.green(bgArgb)) +
        abs(AndroidColor.blue(argb) - AndroidColor.blue(bgArgb))
    }

    fun bgArgbFor(theme: AppThemeMode): Int =
      when (theme) {
        AppThemeMode.PAPER, AppThemeMode.SYSTEM -> AndroidColor.rgb(0xFA, 0xF8, 0xF3)
        AppThemeMode.SEPIA -> AndroidColor.rgb(0xF4, 0xEC, 0xDC)
        AppThemeMode.INK -> AndroidColor.rgb(0x14, 0x13, 0x11)
      }

    // 1. 270°/0° spine face-on: verify no dark double-textured horizontal seam at body<->corner junction & clean 8dp corner silhouette
    val paperBgArgb = bgArgbFor(AppThemeMode.PAPER)
    composeTestRule.runOnUiThread {
      activeTheme = AppThemeMode.PAPER
      activeCoverUri = null
      activePose = BookStage3dPose(270f, 0f)
    }
    composeTestRule.waitForIdle()
    val m270 = requireNotNull(latestMetrics)
    val proj270 =
      calculateBookStage3dProjection(
        widthPx = capturedCoverWPx,
        heightPx = capturedCoverHPx,
        thicknessPx = m270.thicknessPx,
        pose = BookStage3dPose(270f, 0f),
        centerX = capturedStageWPx * 0.5f,
        centerY = capturedStageHPx * 0.47f,
      )
    val bmp270 = captureHostRegionBitmap(hostView, boxBounds)
    try {
      // Sample spine body<->corner seam at top and bottom (above/below decorative rule): should stay smooth with no dark band
      val bodyTopSeamSeg = proj270.curvedSpineBodySegments[8]
      val cornerTopAdjacent = proj270.spineTopCornerQuads[8 * BookStage3dDefaults.CORNER_CURVE_STEPS]
      val seamY = ((bodyTopSeamSeg.quad.topLeft.y + bodyTopSeamSeg.quad.topRight.y) * 0.5f).roundToInt()
      val bodyInsideY = seamY + 5
      val cornerInsideY = ((cornerTopAdjacent.quad.topLeft.y + cornerTopAdjacent.quad.topRight.y) * 0.5f).roundToInt()
      val centerX270 = ((bodyTopSeamSeg.quad.topLeft.x + bodyTopSeamSeg.quad.topRight.x) * 0.5f).roundToInt()

      val lumSeam = argbLuminance(bmp270.getPixel(centerX270, seamY))
      val lumBody = argbLuminance(bmp270.getPixel(centerX270, bodyInsideY))
      val lumCorner = argbLuminance(bmp270.getPixel(centerX270, cornerInsideY))
      assertTrue(
        "Spine body/corner seam ($lumSeam) must not show a dark double-texture stripe compared to neighbors ($lumBody, $lumCorner)",
        abs(lumSeam - (lumBody + lumCorner) * 0.5f) < 0.045f,
      )

      // Outer background left & right of 270° spine must have ZERO protruding 'fiapos'
      val leftOuterX = (proj270.boundsLeft - 3f).roundToInt().coerceIn(0, bmp270.width - 1)
      val rightOuterX = (proj270.boundsRight + 3f).roundToInt().coerceIn(0, bmp270.width - 1)
      for (yFrac in listOf(0.20f, 0.35f, 0.50f, 0.70f, 0.85f)) {
        val py = (proj270.boundsTop + (proj270.boundsBottom - proj270.boundsTop) * yFrac).roundToInt().coerceIn(0, bmp270.height - 1)
        assertTrue(
          "270° left outer silhouette must stay clean background (no fiapos) at yFrac=$yFrac",
          colorDistToBg(bmp270.getPixel(leftOuterX, py), paperBgArgb) <= 24,
        )
        assertTrue(
          "270° right outer silhouette must stay clean background (no fiapos) at yFrac=$yFrac",
          colorDistToBg(bmp270.getPixel(rightOuterX, py), paperBgArgb) <= 24,
        )
      }
    } finally {
      bmp270.recycle()
    }

    // 2. Bottom & Top spine-to-board/page junctions: verify zero background hole inside end-cap closures
    val endCapAngles =
      listOf(
        BookStage3dPose(-32f, -16f),
        BookStage3dPose(-28f, 15f),
        BookStage3dPose(35f, -15f),
        BookStage3dPose(215f, -15f),
      )
    for (pose in endCapAngles) {
      composeTestRule.runOnUiThread { activePose = pose }
      composeTestRule.waitForIdle()
      val m = requireNotNull(latestMetrics)
      val proj =
        calculateBookStage3dProjection(
          widthPx = capturedCoverWPx,
          heightPx = capturedCoverHPx,
          thicknessPx = m.thicknessPx,
          pose = pose,
          centerX = capturedStageWPx * 0.5f,
          centerY = capturedStageHPx * 0.47f,
        )
      val bmp = captureHostRegionBitmap(hostView, boxBounds)
      try {
        for (endCap in listOf(proj.spineTopEndCap, proj.spineBottomEndCap)) {
          if (!endCap.isVisible) continue
          for (q3 in endCap.quads) {
            if (!q3.isVisible || q3.quad.signedScreenArea() < 2.0f) continue
            val cx = ((q3.quad.topLeft.x + q3.quad.topRight.x + q3.quad.bottomRight.x + q3.quad.bottomLeft.x) * 0.25f)
              .roundToInt().coerceIn(0, bmp.width - 1)
            val cy = ((q3.quad.topLeft.y + q3.quad.topRight.y + q3.quad.bottomRight.y + q3.quad.bottomLeft.y) * 0.25f)
              .roundToInt().coerceIn(0, bmp.height - 1)
            val px = bmp.getPixel(cx, cy)
            assertTrue(
              "EndCap ${q3.partKind} (isTop=${q3.isTop}) at pose=$pose must fill solidly without leaking Paper bg at ($cx,$cy), color=${Integer.toHexString(px)}",
              colorDistToBg(px, paperBgArgb) > 18,
            )
          }
        }
      } finally {
        bmp.recycle()
      }
    }

    // 3. Grazing angle ordering & decoupled curved spine continuity: 355° -> 0° -> 2° and 178° -> 180° -> 185°
    for (pose in listOf(
      BookStage3dPose(355f, 0f),
      BookStage3dPose(0f, 0f),
      BookStage3dPose(2f, 0f),
      BookStage3dPose(178f, 0f),
      BookStage3dPose(180f, 0f),
      BookStage3dPose(185f, 0f),
    )) {
      composeTestRule.runOnUiThread { activePose = pose }
      composeTestRule.waitForIdle()
      val m = requireNotNull(latestMetrics)
      val proj =
        calculateBookStage3dProjection(
          widthPx = capturedCoverWPx,
          heightPx = capturedCoverHPx,
          thicknessPx = m.thicknessPx,
          pose = pose,
          centerX = capturedStageWPx * 0.5f,
          centerY = capturedStageHPx * 0.47f,
        )
      assertTrue("Curved spine mesh remains continuously defined at grazing pose=$pose", proj.hasVisibleCurvedSpine)
      if (pose.normalizedYawDeg == 355f) {
        assertTrue("355° spine must render after front cover", proj.spineRendersAfterFrontCover)
      }
      if (pose.normalizedYawDeg == 185f) {
        assertTrue("185° spine must render after back cover", proj.spineRendersAfterBackCover)
      }
      val bmp = captureHostRegionBitmap(hostView, boxBounds)
      try {
        val midPx = bmp.getPixel((capturedStageWPx * 0.5f).roundToInt(), (capturedStageHPx * 0.47f).roundToInt())
        assertTrue("Book center remains solid at grazing pose=$pose", colorDistToBg(midPx, paperBgArgb) > 20)
      } finally {
        bmp.recycle()
      }
    }

    // 4. All 3 themes (Paper, Sepia, Ink) with Coil photo cover + back cover
    composeTestRule.runOnUiThread {
      activePose = BookStage3dPose(-28f, 15f)
      activeCoverUri = coverFile.absolutePath
    }
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.waitForIdle()
      latestMetrics?.renderedPhotoFrontCover == true
    }
    for (theme in listOf(AppThemeMode.PAPER, AppThemeMode.SEPIA, AppThemeMode.INK)) {
      for (pose in listOf(BookStage3dPose(-28f, 15f), BookStage3dPose(215f, -15f))) {
        composeTestRule.runOnUiThread {
          activeTheme = theme
          activePose = pose
        }
        composeTestRule.waitForIdle()
        val bmp = captureHostRegionBitmap(hostView, boxBounds)
        try {
          val bgArgb = bgArgbFor(theme)
          val topCornerBg = bmp.getPixel(4, 4)
          assertTrue(
            "Top-left stage padding stays true $theme background",
            colorDistToBg(topCornerBg, bgArgb) <= 12,
          )
        } finally {
          bmp.recycle()
        }
      }
    }
  }

  @Test
  fun pageBlockGradientPolaritySmoothCornersAndSpineJunctionContinuityR23() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    installTestImageLoader(context)
    val coverFile = createQuadrantCoverPng(context, 360, 540)

    var activeTheme by mutableStateOf(AppThemeMode.PAPER)
    var activePose by mutableStateOf(BookStage3dPose(35f, 24f))
    var activeCoverUri by mutableStateOf<String?>(null)
    var capturedCoverWPx = 0f
    var capturedCoverHPx = 0f
    var capturedStageWPx = 0f
    var capturedStageHPx = 0f
    var hostViewRef: View? = null
    var boxBounds = Rect.Zero
    var latestMetrics: BookStage3dMetrics? = null

    var capturedSpineR = 0f
    var capturedForeR = 0f
    var capturedOverhang = 0f
    var capturedFrontTarget = 0f
    var capturedBackTarget = 0f
    var capturedShadowGap = 0f

    composeTestRule.setContent {
      val density = LocalDensity.current
      hostViewRef = LocalView.current
      val stageSizeDp = 320.dp
      val coverWidthDp = 152.dp
      capturedCoverWPx = with(density) { coverWidthDp.toPx() }
      capturedCoverHPx = capturedCoverWPx * 1.5f
      capturedStageWPx = with(density) { stageSizeDp.toPx() }
      capturedStageHPx = capturedStageWPx
      capturedSpineR = with(density) { DipeRadii.coverSpine.toPx() }
      capturedForeR = with(density) { DipeRadii.coverForeEdge.toPx() }
      capturedOverhang = with(density) { BookStage3dDefaults.BOARD_OVERHANG_DP.toPx() }
      capturedFrontTarget = with(density) { BookStage3dDefaults.FRONT_BOARD_BASE_DP.toPx() }
      capturedBackTarget = with(density) { BookStage3dDefaults.BACK_BOARD_BASE_DP.toPx() }
      capturedShadowGap = with(density) { BookStage3dDefaults.SHADOW_GAP_DP.toPx() }

      val bg =
        when (activeTheme) {
          AppThemeMode.PAPER, AppThemeMode.SYSTEM -> PaperColorScheme.background
          AppThemeMode.SEPIA -> SepiaColorScheme.background
          AppThemeMode.INK -> InkColorScheme.background
        }

      DipeLibrisTheme(themeMode = activeTheme) {
        Box(
          modifier =
            Modifier.size(stageSizeDp)
              .background(bg)
              .onGloballyPositioned { boxBounds = it.boundsInRoot() },
        ) {
          CinematicBook3dStage(
            title = "Grande Sertão: Veredas",
            author = "João Guimarães Rosa",
            coverUri = activeCoverUri,
            publisherText = "Companhia das Letras",
            publicationYear = 1956,
            totalPages = 600,
            isFavorite = true,
            pose = activePose,
            coverWidthDp = coverWidthDp,
            modifier = Modifier.size(stageSizeDp),
            onMetricsUpdated = { latestMetrics = it },
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    val hostView = requireNotNull(hostViewRef)

    fun exactProj(pose: BookStage3dPose, thicknessPx: Float) =
      calculateBookStage3dProjection(
        widthPx = capturedCoverWPx,
        heightPx = capturedCoverHPx,
        thicknessPx = thicknessPx,
        pose = pose,
        centerX = boxBounds.width * 0.5f,
        centerY = boxBounds.height * 0.47f,
        boardOverhangPx = capturedOverhang,
        frontBoardTargetPx = capturedFrontTarget,
        backBoardTargetPx = capturedBackTarget,
        shadowGapPx = capturedShadowGap,
        spineRadiusPx = capturedSpineR,
        foreRadiusPx = capturedForeR,
      )

    fun quadPoint(quad: BookStageQuad2D, u: Float, v: Float): Offset {
      val topX = quad.topLeft.x + (quad.topRight.x - quad.topLeft.x) * u
      val topY = quad.topLeft.y + (quad.topRight.y - quad.topLeft.y) * u
      val botX = quad.bottomLeft.x + (quad.bottomRight.x - quad.bottomLeft.x) * u
      val botY = quad.bottomLeft.y + (quad.bottomRight.y - quad.bottomLeft.y) * u
      return Offset(topX + (botX - topX) * v, topY + (botY - topY) * v)
    }

    // 1. Top center vs top fore-corner gradient polarity (+35°/+24°): front-side highlight must stay brighter than back-side shade
    composeTestRule.runOnUiThread {
      activeTheme = AppThemeMode.PAPER
      activeCoverUri = null
      activePose = BookStage3dPose(35f, 24f)
    }
    composeTestRule.waitForIdle()
    val mTop = requireNotNull(latestMetrics)
    val projTop = exactProj(BookStage3dPose(35f, 24f), mTop.thicknessPx)
    val bmpTop = captureHostRegionBitmap(hostView, boxBounds)
    try {
      // pageTopCenterFace: Y=0 is BACK (v=0.15), Y=faceH is FRONT (v=0.50 stays clear of 2.4dp front board overhang at +24° pitch)
      val topCenterBackLum = argbLuminance(samplePixel(bmpTop, quadPoint(projTop.pageTopCenterFace.quad, 0.5f, 0.15f)))
      val topCenterFrontLum = argbLuminance(samplePixel(bmpTop, quadPoint(projTop.pageTopCenterFace.quad, 0.5f, 0.50f)))
      assertTrue(
        "pageTopCenterFace front-side highlight ($topCenterFrontLum) must exceed back-side shade ($topCenterBackLum)",
        topCenterFrontLum > topCenterBackLum + 0.015f,
      )

      // pageTopForeCornerQuads: X=0 is FRONT (u=0.36 clear of front board rim), X=faceW is BACK (u=0.84)
      val topCornerQ = projTop.pageTopForeCornerQuads[5]
      val topCornerFrontLum = argbLuminance(samplePixel(bmpTop, quadPoint(topCornerQ.quad, 0.36f, 0.5f)))
      val topCornerBackLum = argbLuminance(samplePixel(bmpTop, quadPoint(topCornerQ.quad, 0.84f, 0.5f)))
      assertTrue(
        "pageTopForeCornerQuads front-side highlight ($topCornerFrontLum) must match top center polarity over back ($topCornerBackLum)",
        topCornerFrontLum > topCornerBackLum + 0.015f,
      )
    } finally {
      bmpTop.recycle()
    }

    // 2. Bottom center polarity (+35°/-24°) and smooth bottom corner arc shading (+35°/-15°)
    composeTestRule.runOnUiThread { activePose = BookStage3dPose(35f, -24f) }
    composeTestRule.waitForIdle()
    val mBotPol = requireNotNull(latestMetrics)
    val projBotPol = exactProj(BookStage3dPose(35f, -24f), mBotPol.thicknessPx)
    val bmpBotPol = captureHostRegionBitmap(hostView, boxBounds)
    try {
      // Y=0 is FRONT (v=0.50 stays clear of 2.4dp front bottom rim overhang), Y=faceH is BACK (v=0.85)
      val botCenterFrontLum = argbLuminance(samplePixel(bmpBotPol, quadPoint(projBotPol.pageBottomCenterFace.quad, 0.5f, 0.50f)))
      val botCenterBackLum = argbLuminance(samplePixel(bmpBotPol, quadPoint(projBotPol.pageBottomCenterFace.quad, 0.5f, 0.85f)))
      assertTrue(
        "pageBottomCenterFace front-side highlight ($botCenterFrontLum) must exceed back-side shade ($botCenterBackLum)",
        botCenterFrontLum > botCenterBackLum + 0.015f,
      )
    } finally {
      bmpBotPol.recycle()
    }

    composeTestRule.runOnUiThread { activePose = BookStage3dPose(35f, -15f) }
    composeTestRule.waitForIdle()
    val mBot = requireNotNull(latestMetrics)
    val projBot = exactProj(BookStage3dPose(35f, -15f), mBot.thicknessPx)
    val bmpBot = captureHostRegionBitmap(hostView, boxBounds)
    try {
      val cornerArcLums =
        projBot.pageBottomForeCornerQuads.filter { it.isVisible }.map { cq ->
          val s0 = argbLuminance(samplePixel(bmpBot, quadPoint(cq.quad, 0.45f, 0.5f)))
          val s1 = argbLuminance(samplePixel(bmpBot, quadPoint(cq.quad, 0.55f, 0.5f)))
          val s2 = argbLuminance(samplePixel(bmpBot, quadPoint(cq.quad, 0.65f, 0.5f)))
          (s0 + s1 + s2) / 3f
        }
      assertTrue("Expected >= 8 visible corner quads in +35°/-15°", cornerArcLums.size >= 8)
      for (i in 0 until cornerArcLums.lastIndex) {
        val stepDiff = abs(cornerArcLums[i + 1] - cornerArcLums[i])
        assertTrue(
          "Abrupt corner shading step ($stepDiff) detected between step $i (${cornerArcLums[i]}) and ${i + 1} (${cornerArcLums[i + 1]})",
          stepDiff < 0.045f,
        )
      }
    } finally {
      bmpBot.recycle()
    }

    // 3. Spine-cover left hinge (-28°/+15°): verify no bright vertical border stripe along front hinge x=0
    composeTestRule.runOnUiThread { activePose = BookStage3dPose(-28f, 15f) }
    composeTestRule.waitForIdle()
    val mLeft = requireNotNull(latestMetrics)
    val projLeft = exactProj(BookStage3dPose(-28f, 15f), mLeft.thicknessPx)
    val leftMatrix = Matrix()
    assertTrue(
      computeStageFaceHomography(
        capturedCoverWPx,
        capturedCoverHPx,
        projLeft.frontFace.quad,
        leftMatrix,
        FloatArray(8),
        FloatArray(8),
        FloatArray(9),
      ),
    )
    val bmpLeft = captureHostRegionBitmap(hostView, boxBounds)
    try {
      // Sample across hinge edge and gutter (0.5..9.0px, ahead of spineCreasePrimary at ~12.9px): must not spike bright white
      val samples =
        listOf(0.5f, 1.5f, 2.5f, 4f, 6f, 9f).map { localX ->
          localX to argbLuminance(samplePixel(bmpLeft, mapLocalPoint(leftMatrix, localX, capturedCoverHPx * 0.55f)))
        }
      val maxHingeLum = samples.maxOf { it.second }
      assertTrue(
        "Cover hinge region must transition softly without bright stroke highlight spike ($samples)",
        maxHingeLum < 0.25f,
      )
    } finally {
      bmpLeft.recycle()
    }

    // 4. Photo cover color fidelity at 0°/0° preserved
    composeTestRule.runOnUiThread {
      activePose = BookStage3dPose(0f, 0f)
      activeCoverUri = coverFile.absolutePath
    }
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.waitForIdle()
      latestMetrics?.renderedPhotoFrontCover == true
    }
    val bmpPhoto = captureHostRegionBitmap(hostView, boxBounds)
    try {
      val topLeftSample = bmpPhoto.getPixel((bmpPhoto.width * 0.42f).roundToInt(), (bmpPhoto.height * 0.34f).roundToInt())
      val topRightSample = bmpPhoto.getPixel((bmpPhoto.width * 0.58f).roundToInt(), (bmpPhoto.height * 0.34f).roundToInt())
      assertTrue(
        "Photo cover top-left red quadrant fidelity preserved, got=${Integer.toHexString(topLeftSample)}",
        AndroidColor.red(topLeftSample) > 150 && AndroidColor.blue(topLeftSample) < 100,
      )
      assertTrue(
        "Photo cover top-right blue quadrant fidelity preserved, got=${Integer.toHexString(topRightSample)}",
        AndroidColor.blue(topRightSample) > 150 && AndroidColor.red(topRightSample) < 100,
      )
    } finally {
      bmpPhoto.recycle()
    }
  }

  @Test
  fun frenchGroovePhysicalReliefPhotoFidelityAndThemesR24() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    installTestImageLoader(context)
    val coverFile = createQuadrantCoverPng(context)

    var activeTheme by mutableStateOf(AppThemeMode.PAPER)
    var activePose by mutableStateOf(BookStage3dPose(-28f, 15f))
    var activeCoverUri by mutableStateOf<String?>(null)
    var activePages by mutableStateOf<Int?>(480)
    var latestMetrics: BookStage3dMetrics? = null
    var hostViewRef: View? = null
    var boxBounds = Rect.Zero
    var capturedCoverWPx = 0f
    var capturedCoverHPx = 0f
    var capturedOverhang = 0f
    var capturedFrontTarget = 0f
    var capturedBackTarget = 0f
    var capturedShadowGap = 0f
    var capturedSpineR = 0f
    var capturedForeR = 0f

    composeTestRule.setContent {
      hostViewRef = LocalView.current
      val density = LocalDensity.current
      capturedCoverWPx = with(density) { 136.dp.toPx() }
      capturedCoverHPx = capturedCoverWPx * 1.5f
      capturedOverhang = with(density) { BookStage3dDefaults.BOARD_OVERHANG_DP.toPx() }
      capturedFrontTarget = with(density) { BookStage3dDefaults.FRONT_BOARD_BASE_DP.toPx() }
      capturedBackTarget = with(density) { BookStage3dDefaults.BACK_BOARD_BASE_DP.toPx() }
      capturedShadowGap = with(density) { BookStage3dDefaults.SHADOW_GAP_DP.toPx() }
      capturedSpineR = with(density) { DipeRadii.coverSpine.toPx() }
      capturedForeR = with(density) { DipeRadii.coverForeEdge.toPx() }

      val bg =
        when (activeTheme) {
          AppThemeMode.PAPER, AppThemeMode.SYSTEM -> PaperColorScheme.background
          AppThemeMode.SEPIA -> SepiaColorScheme.background
          AppThemeMode.INK -> InkColorScheme.background
        }
      DipeLibrisTheme(themeMode = activeTheme) {
        Box(
          modifier =
            Modifier.size(280.dp)
              .background(bg)
              .onGloballyPositioned { boxBounds = it.boundsInRoot() },
        ) {
          CinematicBook3dStage(
            title = "Grande Sertão: Veredas",
            author = "João Guimarães Rosa",
            coverUri = activeCoverUri,
            publisherText = "Companhia das Letras",
            publicationYear = 1956,
            totalPages = activePages,
            pose = activePose,
            coverWidthDp = 136.dp,
            modifier = Modifier.size(280.dp),
            onMetricsUpdated = { latestMetrics = it },
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    val hostView = requireNotNull(hostViewRef)

    fun exactProj(pose: BookStage3dPose, thicknessPx: Float) =
      calculateBookStage3dProjection(
        widthPx = capturedCoverWPx,
        heightPx = capturedCoverHPx,
        thicknessPx = thicknessPx,
        pose = pose,
        centerX = boxBounds.width * 0.5f,
        centerY = boxBounds.height * 0.47f,
        boardOverhangPx = capturedOverhang,
        frontBoardTargetPx = capturedFrontTarget,
        backBoardTargetPx = capturedBackTarget,
        shadowGapPx = capturedShadowGap,
        spineRadiusPx = capturedSpineR,
        foreRadiusPx = capturedForeR,
      )

    fun samplePixel(bitmap: Bitmap, pt: Offset): Int {
      val x = pt.x.roundToInt().coerceIn(0, bitmap.width - 1)
      val y = pt.y.roundToInt().coerceIn(0, bitmap.height - 1)
      return bitmap.getPixel(x, y)
    }

    fun argbLuminance(pixel: Int): Float = Color(pixel).luminance()

    fun grooveMidPoint(seg: BookStageGrooveSegment): Offset =
      Offset(
        (seg.quad.topLeft.x + seg.quad.topRight.x + seg.quad.bottomLeft.x + seg.quad.bottomRight.x) * 0.25f,
        (seg.quad.topLeft.y + seg.quad.topRight.y + seg.quad.bottomLeft.y + seg.quad.bottomRight.y) * 0.25f,
      )

    // 1. Typographic front groove creates genuine tonal relief (trough darker than cover exit / spine edge)
    composeTestRule.waitForIdle()
    val projFront = exactProj(BookStage3dPose(-28f, 15f), requireNotNull(latestMetrics).thicknessPx)
    val bmpFront = captureHostRegionBitmap(hostView, boxBounds)
    try {
      val troughSeg = projFront.frontGrooveSegments.maxByOrNull { it.depthFracMid }!!
      val exitSeg = projFront.frontGrooveSegments.last()
      val troughLum = argbLuminance(samplePixel(bmpFront, grooveMidPoint(troughSeg)))
      val exitLum = argbLuminance(samplePixel(bmpFront, grooveMidPoint(exitSeg)))
      assertTrue(
        "Front French Groove trough ($troughLum) should read subtly darker than shoulder exit ($exitLum)",
        troughLum < exitLum,
      )
      assertTrue("Exit luminance remains subtle editorial cloth ($exitLum)", exitLum < 0.20f)
    } finally {
      bmpFront.recycle()
    }

    // 2. Back groove at 208°/+15° renders coherent shadow modulation without leak holes
    composeTestRule.runOnUiThread { activePose = BookStage3dPose(208f, 15f) }
    composeTestRule.waitForIdle()
    val projBack = exactProj(BookStage3dPose(208f, 15f), requireNotNull(latestMetrics).thicknessPx)
    val bmpBack = captureHostRegionBitmap(hostView, boxBounds)
    try {
      val lums = projBack.backGrooveSegments.filter { it.isVisible }.map { argbLuminance(samplePixel(bmpBack, grooveMidPoint(it))) }
      assertEquals(BookStage3dDefaults.GROOVE_SEGMENT_COUNT, lums.size)
      assertTrue(
        "Back groove must modulate luminance smoothly across cross-section (range=${lums.max() - lums.min()})",
        lums.max() - lums.min() > 0.01f,
      )
      // Background Paper color (#FCFBF8) has lum > 0.94; none of the back groove interior pixels should leak paper white
      assertTrue("No background white leak inside back groove (${lums.max()})", lums.max() < 0.85f)
    } finally {
      bmpBack.recycle()
    }

    // 3. Photo cover keeps original quadrant colors intact inside both cover field and front French Groove
    composeTestRule.runOnUiThread {
      activePose = BookStage3dPose(-28f, 15f)
      activeCoverUri = coverFile.absolutePath
    }
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.waitForIdle()
      latestMetrics?.renderedPhotoFrontCover == true
    }
    val projPhoto = exactProj(BookStage3dPose(-28f, 15f), requireNotNull(latestMetrics).thicknessPx)
    val bmpPhoto = captureHostRegionBitmap(hostView, boxBounds)
    try {
      val grooveRedSample = samplePixel(bmpPhoto, grooveMidPoint(projPhoto.frontGrooveSegments.last()))
      assertTrue(
        "Photo cover red quadrant flows cleanly through French Groove without cloth overwrite, got=${Integer.toHexString(grooveRedSample)}",
        AndroidColor.red(grooveRedSample) > 130 && AndroidColor.blue(grooveRedSample) < 100,
      )
    } finally {
      bmpPhoto.recycle()
    }

    // 4. Themes (Sepia, Ink) and extreme page counts (60p, 950p) render cleanly with distinct groove bounds
    for ((theme, pages) in listOf(
      AppThemeMode.SEPIA to 480,
      AppThemeMode.INK to 480,
      AppThemeMode.PAPER to 60,
      AppThemeMode.PAPER to 950,
    )) {
      composeTestRule.runOnUiThread {
        activeTheme = theme
        activePages = pages
        activeCoverUri = null
        activePose = BookStage3dPose(-28f, 15f)
      }
      composeTestRule.waitForIdle()
      val m = requireNotNull(latestMetrics)
      val projCase = exactProj(BookStage3dPose(-28f, 15f), m.thicknessPx)
      assertTrue(
        "Stage bounds finite for $theme/$pages",
        m.thicknessPx > 0f && projCase.boundsRight > projCase.boundsLeft && projCase.boundsBottom > projCase.boundsTop,
      )
      val bmp = captureHostRegionBitmap(hostView, boxBounds)
      try {
        val centerPixel = samplePixel(bmp, grooveMidPoint(projCase.frontGrooveSegments[6]))
        assertTrue("Non-zero alpha at groove pixel", AndroidColor.alpha(centerPixel) == 255)
      } finally {
        bmp.recycle()
      }
    }
  }

  @Test
  fun frenchGroovePaintAlphaIsolationAndPoseStabilityR24F1() {
    // 1. Direct Paint state & Bitmap pixel isolation across Shader / NoShader / alternating sequences
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      colorFilter = LightingColorFilter(0xFFFFFF, 0x111111)
      alpha = 17
    }

    fun renderStripSequenceToBitmap(modes: List<Boolean>): Bitmap {
      val bmp = Bitmap.createBitmap(120, 40, Bitmap.Config.ARGB_8888)
      val canvas = AndroidCanvas(bmp)
      canvas.drawColor(AndroidColor.rgb(224, 212, 192))

      // Simulate alternating segments (low-alpha solid vs dark linear gradient shader)
      resetGrooveOverlayPaintDefaults(paint)
      paint.isAntiAlias = false
      modes.forEachIndexed { idx, useShader ->
        val x0 = idx * 30f
        val x1 = x0 + 30f
        if (useShader) {
          val shader =
            AndroidLinearGradient(
              x0,
              20f,
              x1,
              20f,
              AndroidColor.argb(140, 20, 17, 13),
              AndroidColor.argb(140, 20, 17, 13),
              AndroidShader.TileMode.CLAMP,
            )
          configureGrooveOverlayShaderPaint(paint, shader)
          assertEquals("paint.alpha must be 255 before shader draw", 255, paint.alpha)
          assertEquals(Paint.Style.FILL, paint.style)
          assertEquals(null, paint.colorFilter)
          assertNotNull(paint.shader)
        } else {
          // Very low alpha solid strip (alpha = 2/255) that previously poisoned fillPaint.alpha
          configureGrooveOverlaySolidPaint(paint, AndroidColor.argb(2, 20, 17, 13))
          assertEquals(2, paint.alpha)
          assertEquals(null, paint.shader)
        }
        canvas.drawRect(x0, 0f, x1, 40f, paint)
      }
      resetGrooveOverlayPaintDefaults(paint)
      assertEquals(null, paint.shader)
      assertEquals(null, paint.colorFilter)
      assertEquals(Paint.Style.FILL, paint.style)
      assertEquals(255, paint.alpha)
      assertTrue(paint.isAntiAlias)
      return bmp
    }

    val seqShaderOnly = renderStripSequenceToBitmap(listOf(true, true, true, true))
    val seqNoShaderFirst = renderStripSequenceToBitmap(listOf(false, true, true, true))
    val seqAlternating = renderStripSequenceToBitmap(listOf(true, false, true, false))
    val seqReversedAlt = renderStripSequenceToBitmap(listOf(false, true, false, true))

    try {
      // Strip 1 (index 1, center x=45) is a Shader strip after a NoShader (alpha=2) strip in seqNoShaderFirst & seqReversedAlt
      // Strip 2 (index 2, center x=75) is a Shader strip after a NoShader strip in seqAlternating
      val refStrip1Px = seqShaderOnly.getPixel(45, 20)
      val afterNoShaderPx = seqNoShaderFirst.getPixel(45, 20)
      val altStrip2Px = seqAlternating.getPixel(75, 20)
      val revStrip1Px = seqReversedAlt.getPixel(45, 20)

      assertEquals(
        "NoShader -> Shader must match Shader -> Shader pixel exactly",
        refStrip1Px,
        afterNoShaderPx,
      )
      assertEquals(
        "Shader -> NoShader -> Shader must match pure Shader pixel exactly",
        refStrip1Px,
        altStrip2Px,
      )
      assertEquals(
        "Reversed alternating strip order must produce identical Shader opacity",
        refStrip1Px,
        revStrip1Px,
      )
    } finally {
      seqShaderOnly.recycle()
      seqNoShaderFirst.recycle()
      seqAlternating.recycle()
      seqReversedAlt.recycle()
    }

    // 2. Full CinematicBook3dStage render across all target poses (photo & typographic) verifying continuous groove shadow
    val context = ApplicationProvider.getApplicationContext<Context>()
    installTestImageLoader(context)
    val coverFile = File(context.cacheDir, "f1_test_editorial_cover_${System.nanoTime()}.png").also { f ->
      val b = Bitmap.createBitmap(360, 540, Bitmap.Config.ARGB_8888)
      val c = AndroidCanvas(b)
      val p = Paint()
      p.color = AndroidColor.rgb(224, 212, 192)
      c.drawRect(0f, 0f, 360f, 540f, p)
      FileOutputStream(f).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
      b.recycle()
      tempFiles.add(f)
    }

    var activePose by mutableStateOf(BookStage3dPose(40f, -15f))
    var activeCoverUri by mutableStateOf<String?>(coverFile.absolutePath)
    var hostViewRef: View? = null
    var boxBounds = Rect.Zero
    var latestMetrics: BookStage3dMetrics? = null
    var capturedCoverWPx = 0f
    var capturedCoverHPx = 0f
    var capturedOverhang = 0f
    var capturedFrontTarget = 0f
    var capturedBackTarget = 0f
    var capturedShadowGap = 0f
    var capturedSpineR = 0f
    var capturedForeR = 0f

    composeTestRule.setContent {
      hostViewRef = LocalView.current
      val density = LocalDensity.current
      capturedCoverWPx = with(density) { 148.dp.toPx() }
      capturedCoverHPx = capturedCoverWPx * 1.5f
      capturedOverhang = with(density) { BookStage3dDefaults.BOARD_OVERHANG_DP.toPx() }
      capturedFrontTarget = with(density) { BookStage3dDefaults.FRONT_BOARD_BASE_DP.toPx() }
      capturedBackTarget = with(density) { BookStage3dDefaults.BACK_BOARD_BASE_DP.toPx() }
      capturedShadowGap = with(density) { BookStage3dDefaults.SHADOW_GAP_DP.toPx() }
      capturedSpineR = with(density) { DipeRadii.coverSpine.toPx() }
      capturedForeR = with(density) { DipeRadii.coverForeEdge.toPx() }

      DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
        Box(
          modifier =
            Modifier.size(320.dp)
              .background(PaperColorScheme.background)
              .onGloballyPositioned { boxBounds = it.boundsInRoot() },
        ) {
          CinematicBook3dStage(
            title = "Grande Sertão: Veredas",
            author = "João Guimarães Rosa",
            coverUri = activeCoverUri,
            publisherText = "Companhia das Letras",
            publicationYear = 1956,
            totalPages = 480,
            pose = activePose,
            coverWidthDp = 148.dp,
            modifier = Modifier.size(320.dp),
            onMetricsUpdated = { latestMetrics = it },
          )
        }
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.waitForIdle()
      latestMetrics?.renderedPhotoFrontCover == true
    }
    val hostView = requireNotNull(hostViewRef)

    fun exactProj(pose: BookStage3dPose, thicknessPx: Float) =
      calculateBookStage3dProjection(
        widthPx = capturedCoverWPx,
        heightPx = capturedCoverHPx,
        thicknessPx = thicknessPx,
        pose = pose,
        centerX = boxBounds.width * 0.5f,
        centerY = boxBounds.height * 0.47f,
        boardOverhangPx = capturedOverhang,
        frontBoardTargetPx = capturedFrontTarget,
        backBoardTargetPx = capturedBackTarget,
        shadowGapPx = capturedShadowGap,
        spineRadiusPx = capturedSpineR,
        foreRadiusPx = capturedForeR,
      )

    fun grooveMidPoint(seg: BookStageGrooveSegment): Offset =
      Offset(
        (seg.quad.topLeft.x + seg.quad.topRight.x + seg.quad.bottomLeft.x + seg.quad.bottomRight.x) * 0.25f,
        (seg.quad.topLeft.y + seg.quad.topRight.y + seg.quad.bottomLeft.y + seg.quad.bottomRight.y) * 0.25f,
      )

    fun sampleLum(bmp: Bitmap, pt: Offset): Float {
      val x = pt.x.roundToInt().coerceIn(0, bmp.width - 1)
      val y = pt.y.roundToInt().coerceIn(0, bmp.height - 1)
      return Color(bmp.getPixel(x, y)).luminance()
    }

    // Previously affected front photo poses: 15/0, 40/-15, 50/+15, 355/0 must keep a darker groove trough than exit shoulder
    for (pose in listOf(
      BookStage3dPose(15f, 0f),
      BookStage3dPose(40f, -15f),
      BookStage3dPose(50f, 15f),
      BookStage3dPose(355f, 0f),
    )) {
      composeTestRule.runOnUiThread { activePose = pose }
      composeTestRule.waitForIdle()
      val proj = exactProj(pose, requireNotNull(latestMetrics).thicknessPx)
      val bmp = captureHostRegionBitmap(hostView, boxBounds)
      try {
        val visSegs = proj.frontGrooveSegments.filter { it.isVisible }
        assertTrue("Front groove visible at $pose", visSegs.isNotEmpty())
        val troughSeg = visSegs.maxByOrNull { it.depthFracMid }!!
        val troughLum = sampleLum(bmp, grooveMidPoint(troughSeg))
        val flatCoverPt = Offset(
          (proj.frontFace.quad.topLeft.x + proj.frontFace.quad.topRight.x) * 0.5f,
          (proj.frontFace.quad.topLeft.y + proj.frontFace.quad.bottomLeft.y) * 0.5f,
        )
        val flatLum = sampleLum(bmp, flatCoverPt)
        assertTrue(
          "Photo front French Groove trough ($troughLum) at $pose must remain clearly darker than flat cover ($flatLum)",
          troughLum < flatLum - 0.03f,
        )
      } finally {
        bmp.recycle()
      }
    }

    // Grazing/back poses (70/0, 150/+15, 180/0): groove remains coherent and never crashes or leaks bg
    for (pose in listOf(
      BookStage3dPose(70f, 0f),
      BookStage3dPose(150f, 15f),
      BookStage3dPose(180f, 0f),
    )) {
      composeTestRule.runOnUiThread { activePose = pose }
      composeTestRule.waitForIdle()
      val proj = exactProj(pose, requireNotNull(latestMetrics).thicknessPx)
      val bmp = captureHostRegionBitmap(hostView, boxBounds)
      try {
        val segs = (if (pose.yawDeg > 90f) proj.backGrooveSegments else proj.frontGrooveSegments).filter { it.isVisible }
        if (segs.isNotEmpty()) {
          val minLum = segs.minOf { sampleLum(bmp, grooveMidPoint(it)) }
          val maxLum = segs.maxOf { sampleLum(bmp, grooveMidPoint(it)) }
          assertTrue("No paper white leak in groove at $pose (maxLum=$maxLum)", maxLum < 0.92f)
          assertTrue("Groove retains tonal contrast at $pose (minLum=$minLum, maxLum=$maxLum)", maxLum - minLum > 0.04f)
        }
      } finally {
        bmp.recycle()
      }
    }
  }

  @Test
  fun frenchGrooveShadowSmoothnessAndContinuityR24F2() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    installTestImageLoader(context)
    val coverFile = createQuadrantCoverPng(context, 360, 540)

    var activeTheme by mutableStateOf(AppThemeMode.PAPER)
    var activePose by mutableStateOf(BookStage3dPose(0f, 0f))
    var activeCoverUri by mutableStateOf<String?>(coverFile.absolutePath)
    var activePages by mutableStateOf<Int?>(480)
    var hostViewRef: View? = null
    var boxBounds = Rect.Zero
    var latestMetrics: BookStage3dMetrics? = null
    var capturedCoverWPx = 0f
    var capturedCoverHPx = 0f
    var capturedOverhang = 0f
    var capturedFrontTarget = 0f
    var capturedBackTarget = 0f
    var capturedShadowGap = 0f
    var capturedSpineR = 0f
    var capturedForeR = 0f

    composeTestRule.setContent {
      hostViewRef = LocalView.current
      val density = LocalDensity.current
      capturedCoverWPx = with(density) { 148.dp.toPx() }
      capturedCoverHPx = capturedCoverWPx * 1.5f
      capturedOverhang = with(density) { BookStage3dDefaults.BOARD_OVERHANG_DP.toPx() }
      capturedFrontTarget = with(density) { BookStage3dDefaults.FRONT_BOARD_BASE_DP.toPx() }
      capturedBackTarget = with(density) { BookStage3dDefaults.BACK_BOARD_BASE_DP.toPx() }
      capturedShadowGap = with(density) { BookStage3dDefaults.SHADOW_GAP_DP.toPx() }
      capturedSpineR = with(density) { DipeRadii.coverSpine.toPx() }
      capturedForeR = with(density) { DipeRadii.coverForeEdge.toPx() }

      val bg =
        when (activeTheme) {
          AppThemeMode.PAPER, AppThemeMode.SYSTEM -> PaperColorScheme.background
          AppThemeMode.SEPIA -> SepiaColorScheme.background
          AppThemeMode.INK -> InkColorScheme.background
        }
      DipeLibrisTheme(themeMode = activeTheme) {
        Box(
          modifier =
            Modifier.size(320.dp)
              .background(bg)
              .onGloballyPositioned { boxBounds = it.boundsInRoot() },
        ) {
          CinematicBook3dStage(
            title = "Grande Sertão: Veredas",
            author = "João Guimarães Rosa",
            coverUri = activeCoverUri,
            publisherText = "Companhia das Letras",
            publicationYear = 1956,
            totalPages = activePages,
            pose = activePose,
            coverWidthDp = 148.dp,
            modifier = Modifier.size(320.dp),
            onMetricsUpdated = { latestMetrics = it },
          )
        }
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.waitForIdle()
      latestMetrics?.renderedPhotoFrontCover == true
    }
    val hostView = requireNotNull(hostViewRef)

    fun exactProj(pose: BookStage3dPose, thicknessPx: Float) =
      calculateBookStage3dProjection(
        widthPx = capturedCoverWPx,
        heightPx = capturedCoverHPx,
        thicknessPx = thicknessPx,
        pose = pose,
        centerX = boxBounds.width * 0.5f,
        centerY = boxBounds.height * 0.47f,
        boardOverhangPx = capturedOverhang,
        frontBoardTargetPx = capturedFrontTarget,
        backBoardTargetPx = capturedBackTarget,
        shadowGapPx = capturedShadowGap,
        spineRadiusPx = capturedSpineR,
        foreRadiusPx = capturedForeR,
      )

    fun sampleLum(bmp: Bitmap, x: Int, y: Int): Float {
      val cx = x.coerceIn(0, bmp.width - 1)
      val cy = y.coerceIn(0, bmp.height - 1)
      return Color(bmp.getPixel(cx, cy)).luminance()
    }

    // 1. Straight-on 0°/0° contact shadow sits centered underneath BOTH left & right bottom quarters and decays smoothly
    val proj0 = exactProj(BookStage3dPose(0f, 0f), requireNotNull(latestMetrics).thicknessPx)
    val bmp0 = captureHostRegionBitmap(hostView, boxBounds)
    try {
      val bgLum = sampleLum(bmp0, 6, 6)
      val shadowY = (proj0.shadow.bookBottomY + 4f).roundToInt().coerceIn(0, bmp0.height - 1)
      val leftQuarterX = (proj0.boundsLeft + proj0.shadow.spanPx * 0.25f).roundToInt()
      val centerX = proj0.shadow.centerX.roundToInt()
      val rightQuarterX = (proj0.boundsLeft + proj0.shadow.spanPx * 0.75f).roundToInt()

      val leftLum = sampleLum(bmp0, leftQuarterX, shadowY)
      val midLum = sampleLum(bmp0, centerX, shadowY)
      val rightLum = sampleLum(bmp0, rightQuarterX, shadowY)

      assertTrue("Center shadow must ground book bottom ($midLum vs bg=$bgLum)", midLum < bgLum - 0.04f)
      assertTrue("Left bottom quarter must remain grounded ($leftLum vs bg=$bgLum)", leftLum < bgLum - 0.025f)
      assertTrue("Right bottom quarter must remain grounded without left skew ($rightLum vs bg=$bgLum)", rightLum < bgLum - 0.025f)

      // Downward vertical luminance ramp below contact shadow must be smooth (no staircase rings / reversals)
      var prevLum = midLum
      for (dy in 5..34) {
        val y = (proj0.shadow.bookBottomY + dy).roundToInt().coerceAtMost(bmp0.height - 1)
        val curLum = sampleLum(bmp0, centerX, y)
        val delta = curLum - prevLum
        assertTrue(
          "Contact shadow vertical ramp must stay monotonic/smooth (dy=$dy prev=$prevLum cur=$curLum)",
          delta >= -0.008f && delta <= 0.085f,
        )
        prevLum = curLum
      }
    } finally {
      bmp0.recycle()
    }

    // 2. Grazing front (70°/0°, 355°/0°) & back (150°/+15°, 177°/0°) grooves keep clean tonal relief with zero gaps
    for (pose in listOf(
      BookStage3dPose(70f, 0f),
      BookStage3dPose(355f, 0f),
      BookStage3dPose(150f, 15f),
      BookStage3dPose(177f, 0f),
    )) {
      composeTestRule.runOnUiThread { activePose = pose }
      composeTestRule.waitForIdle()
      val proj = exactProj(pose, requireNotNull(latestMetrics).thicknessPx)
      val bmp = captureHostRegionBitmap(hostView, boxBounds)
      try {
        val segs = (if (pose.yawDeg in 91f..269f) proj.backGrooveSegments else proj.frontGrooveSegments).filter { it.isVisible }
        assertTrue("Expected visible groove segments at $pose", segs.isNotEmpty())
        val minLum = segs.minOf { seg ->
          val mx = ((seg.quad.topLeft.x + seg.quad.topRight.x + seg.quad.bottomLeft.x + seg.quad.bottomRight.x) * 0.25f).roundToInt()
          val my = ((seg.quad.topLeft.y + seg.quad.topRight.y + seg.quad.bottomLeft.y + seg.quad.bottomRight.y) * 0.25f).roundToInt()
          sampleLum(bmp, mx, my)
        }
        val maxLum = segs.maxOf { seg ->
          val mx = ((seg.quad.topLeft.x + seg.quad.topRight.x + seg.quad.bottomLeft.x + seg.quad.bottomRight.x) * 0.25f).roundToInt()
          val my = ((seg.quad.topLeft.y + seg.quad.topRight.y + seg.quad.bottomLeft.y + seg.quad.bottomRight.y) * 0.25f).roundToInt()
          sampleLum(bmp, mx, my)
        }
        assertTrue("No paper white gap in groove at $pose (maxLum=$maxLum)", maxLum < 0.88f)
        assertTrue("Groove maintains sculpted contrast at $pose (min=$minLum, max=$maxLum)", maxLum - minLum > 0.015f)
      } finally {
        bmp.recycle()
      }
    }

    // 3. Themes (Sepia, Ink) & Typographic / Thickness variants render cleanly
    for ((theme, pages, uri) in listOf(
      Triple(AppThemeMode.SEPIA, 60, null),
      Triple(AppThemeMode.INK, 950, null),
      Triple(AppThemeMode.PAPER, 480, coverFile.absolutePath),
    )) {
      composeTestRule.runOnUiThread {
        activeTheme = theme
        activePages = pages
        activeCoverUri = uri
        activePose = BookStage3dPose(40f, -15f)
      }
      composeTestRule.waitForIdle()
      val bmp = captureHostRegionBitmap(hostView, boxBounds)
      try {
        assertTrue("Valid non-empty stage bitmap for $theme/$pages", bmp.width > 120 && bmp.height > 120)
      } finally {
        bmp.recycle()
      }
    }
  }

  @Test
  fun spineEditorialFinishTypographyAndWovenHeadbandR25() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    installTestImageLoader(context)
    val photoCoverFile = createQuadrantCoverPng(context, 360, 540)

    var activeTheme by mutableStateOf(AppThemeMode.PAPER)
    var activePose by mutableStateOf(BookStage3dPose(270f, 0f))
    var activeCoverUri by mutableStateOf<String?>(null)
    var activeTitle by mutableStateOf("Dom Casmurro")
    var activeAuthor by mutableStateOf("Machado de Assis")
    var activePages by mutableStateOf<Int?>(480)
    var hostViewRef: View? = null
    var boxBounds = Rect.Zero
    var latestMetrics: BookStage3dMetrics? = null
    var capturedCoverWPx = 0f
    var capturedCoverHPx = 0f
    var capturedOverhang = 0f
    var capturedFrontTarget = 0f
    var capturedBackTarget = 0f
    var capturedShadowGap = 0f
    var capturedSpineR = 0f
    var capturedForeR = 0f

    composeTestRule.setContent {
      hostViewRef = LocalView.current
      val density = LocalDensity.current
      capturedCoverWPx = with(density) { 148.dp.toPx() }
      capturedCoverHPx = capturedCoverWPx * 1.5f
      capturedOverhang = with(density) { BookStage3dDefaults.BOARD_OVERHANG_DP.toPx() }
      capturedFrontTarget = with(density) { BookStage3dDefaults.FRONT_BOARD_BASE_DP.toPx() }
      capturedBackTarget = with(density) { BookStage3dDefaults.BACK_BOARD_BASE_DP.toPx() }
      capturedShadowGap = with(density) { BookStage3dDefaults.SHADOW_GAP_DP.toPx() }
      capturedSpineR = with(density) { DipeRadii.coverSpine.toPx() }
      capturedForeR = with(density) { DipeRadii.coverForeEdge.toPx() }

      val bg =
        when (activeTheme) {
          AppThemeMode.PAPER, AppThemeMode.SYSTEM -> PaperColorScheme.background
          AppThemeMode.SEPIA -> SepiaColorScheme.background
          AppThemeMode.INK -> InkColorScheme.background
        }
      DipeLibrisTheme(themeMode = activeTheme) {
        Box(
          modifier =
            Modifier.size(320.dp)
              .background(bg)
              .onGloballyPositioned { boxBounds = it.boundsInRoot() },
        ) {
          CinematicBook3dStage(
            title = activeTitle,
            author = activeAuthor,
            coverUri = activeCoverUri,
            publisherText = "Garnier",
            publicationYear = 1899,
            totalPages = activePages,
            pose = activePose,
            coverWidthDp = 148.dp,
            modifier = Modifier.size(320.dp),
            onMetricsUpdated = { latestMetrics = it },
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    val hostView = requireNotNull(hostViewRef)

    fun exactProj(pose: BookStage3dPose, thicknessPx: Float) =
      calculateBookStage3dProjection(
        widthPx = capturedCoverWPx,
        heightPx = capturedCoverHPx,
        thicknessPx = thicknessPx,
        pose = pose,
        centerX = boxBounds.width * 0.5f,
        centerY = boxBounds.height * 0.47f,
        boardOverhangPx = capturedOverhang,
        frontBoardTargetPx = capturedFrontTarget,
        backBoardTargetPx = capturedBackTarget,
        shadowGapPx = capturedShadowGap,
        spineRadiusPx = capturedSpineR,
        foreRadiusPx = capturedForeR,
      )

    fun quadPoint(quad: BookStageQuad2D, u: Float, v: Float): Offset {
      val top = Offset(quad.topLeft.x + (quad.topRight.x - quad.topLeft.x) * u, quad.topLeft.y + (quad.topRight.y - quad.topLeft.y) * u)
      val bot = Offset(quad.bottomLeft.x + (quad.bottomRight.x - quad.bottomLeft.x) * u, quad.bottomLeft.y + (quad.bottomRight.y - quad.bottomLeft.y) * u)
      return Offset(top.x + (bot.x - top.x) * v, top.y + (bot.y - top.y) * v)
    }

    fun sampleLum(bmp: Bitmap, x: Int, y: Int): Float =
      Color(bmp.getPixel(x.coerceIn(0, bmp.width - 1), y.coerceIn(0, bmp.height - 1))).luminance()

    fun spineInkRangeAcrossBand(
      bmp: Bitmap,
      proj: BookStage3dProjection,
      vStart: Float,
      vEnd: Float,
      centralArcOnly: Boolean = false,
    ): Pair<Float, Float> {
      val visSegs =
        proj.curvedSpineBodySegments.filter { seg ->
          seg.isVisible &&
            (!centralArcOnly || (seg.arcStart >= 0.20f && seg.arcEnd <= 0.80f))
        }
      var minL = 1f
      var maxL = 0f
      for (seg in visSegs) {
        val segWidthApprox =
          abs(seg.quad.topRight.x - seg.quad.topLeft.x) + abs(seg.quad.bottomRight.x - seg.quad.bottomLeft.x)
        if (segWidthApprox < (if (centralArcOnly) 1.0f else 0.15f)) continue
        val uSteps = listOf(0.35f, 0.5f, 0.65f)
        val vSteps = 44
        for (vs in 0..vSteps) {
          val v = vStart + (vEnd - vStart) * (vs / vSteps.toFloat())
          for (u in uSteps) {
            val pt = quadPoint(seg.quad, u, v)
            val l = sampleLum(bmp, pt.x.roundToInt(), pt.y.roundToInt())
            if (l < minL) minL = l
            if (l > maxL) maxL = l
          }
        }
      }
      return minL to maxL
    }

    // 1. Spine title ink remains visible across full spine-facing yaw/pitch range (no disappearance at 205°..335° / ±15°)
    for (pose in listOf(
      BookStage3dPose(205f, 0f),
      BookStage3dPose(210f, 15f),
      BookStage3dPose(240f, 15f),
      BookStage3dPose(270f, 0f),
      BookStage3dPose(270f, 15f),
      BookStage3dPose(270f, -15f),
      BookStage3dPose(300f, 0f),
      BookStage3dPose(330f, -15f),
      BookStage3dPose(335f, 0f),
    )) {
      composeTestRule.runOnUiThread { activePose = pose }
      composeTestRule.waitForIdle()
      val proj = exactProj(pose, requireNotNull(latestMetrics).thicknessPx)
      val bmp = captureHostRegionBitmap(hostView, boxBounds)
      try {
        val (minL, maxL) = spineInkRangeAcrossBand(bmp, proj, vStart = 0.14f, vEnd = 0.86f, centralArcOnly = true)
        val contrast = maxL - minL
        assertTrue(
          "Spine typography ink disappeared or lacked contrast at $pose (minL=$minL, maxL=$maxL, contrast=$contrast)",
          contrast > 0.08f,
        )
      } finally {
        bmp.recycle()
      }
    }

    // Fore-edge pose (90/0) hides curved spine cleanly
    composeTestRule.runOnUiThread { activePose = BookStage3dPose(90f, 0f) }
    composeTestRule.waitForIdle()
    val foreProj = exactProj(BookStage3dPose(90f, 0f), requireNotNull(latestMetrics).thicknessPx)
    assertFalse("Spine must be occluded at fore-edge 90°", foreProj.hasVisibleCurvedSpine)

    // 2. Editorial Author placement: lower band (0.72..0.85) contains distinct ink when author is non-blank,
    // and reverts cleanly to bare cloth when author is blank (title shifts to center)
    composeTestRule.runOnUiThread {
      activePose = BookStage3dPose(270f, 0f)
      activeAuthor = "Machado de Assis"
    }
    composeTestRule.waitForIdle()
    val projWithAuthor = exactProj(BookStage3dPose(270f, 0f), requireNotNull(latestMetrics).thicknessPx)
    val bmpWithAuthor = captureHostRegionBitmap(hostView, boxBounds)
    val authorContrastWithText: Float
    try {
      val (minL, maxL) = spineInkRangeAcrossBand(bmpWithAuthor, projWithAuthor, vStart = 0.72f, vEnd = 0.85f, centralArcOnly = true)
      authorContrastWithText = maxL - minL
      assertTrue(
        "Lower editorial author band should render crisp ink when author is present (contrast=$authorContrastWithText)",
        authorContrastWithText > 0.10f,
      )
    } finally {
      bmpWithAuthor.recycle()
    }

    composeTestRule.runOnUiThread { activeAuthor = "   " }
    composeTestRule.waitForIdle()
    val projBlankAuthor = exactProj(BookStage3dPose(270f, 0f), requireNotNull(latestMetrics).thicknessPx)
    val bmpBlankAuthor = captureHostRegionBitmap(hostView, boxBounds)
    try {
      val (minBlankL, maxBlankL) = spineInkRangeAcrossBand(bmpBlankAuthor, projBlankAuthor, vStart = 0.74f, vEnd = 0.85f, centralArcOnly = true)
      val blankContrast = maxBlankL - minBlankL
      assertTrue(
        "Blank author should leave bottom band clear so title centers cleanly (blank=$blankContrast vs withAuthor=$authorContrastWithText)",
        blankContrast < authorContrastWithText * 0.55f,
      )
    } finally {
      bmpBlankAuthor.recycle()
    }

    // 3. Top and bottom woven headbands (terracotta + off-white) render visibly on open-end tilts with zero far-end corner bleed
    composeTestRule.runOnUiThread {
      activeTitle = "Quarto de Despejo: Diário de uma Favelada"
      activeAuthor = "Carolina Maria de Jesus"
      activePages = 950
      activeTheme = AppThemeMode.PAPER
      activePose = BookStage3dPose(270f, 18f)
    }
    composeTestRule.waitForIdle()
    val projTopOpen = exactProj(BookStage3dPose(270f, 18f), requireNotNull(latestMetrics).thicknessPx)
    val bmpTopOpen = captureHostRegionBitmap(hostView, boxBounds)
    try {
      val bands =
        projTopOpen.spineTopEndCap.quads.filter {
          it.partKind == BookStageSpineEndCapPartKind.WOVEN_HEADBAND && it.isVisible
        }
      assertTrue("Top woven headband quads visible at 270/+18", bands.size >= 8)
      var foundWarmTerracotta = false
      var foundCreamStripe = false
      for (q in bands) {
        val center = quadPoint(q.quad, 0.5f, 0.5f)
        for (dx in -1..1) {
          for (dy in -1..1) {
            val px = bmpTopOpen.getPixel(
              (center.x.roundToInt() + dx).coerceIn(0, bmpTopOpen.width - 1),
              (center.y.roundToInt() + dy).coerceIn(0, bmpTopOpen.height - 1),
            )
            val r = AndroidColor.red(px) / 255f
            val g = AndroidColor.green(px) / 255f
            val b = AndroidColor.blue(px) / 255f
            val lum = Color(px).luminance()
            if (r - b > 0.14f && r > g + 0.04f) foundWarmTerracotta = true
            if (lum > 0.55f && r > 0.65f && g > 0.60f) foundCreamStripe = true
          }
        }
      }
      assertTrue("Top headband should render terracotta weave", foundWarmTerracotta)
      assertTrue("Top headband should render off-white cream weave", foundCreamStripe)

      // Zero far-end bottom corner bleed when top is tilted toward camera (+18°)
      val farBotBandQuad = projTopOpen.spineBottomEndCap.quads.firstOrNull { it.partKind == BookStageSpineEndCapPartKind.WOVEN_HEADBAND }
      if (farBotBandQuad != null) {
        val farPt = quadPoint(farBotBandQuad.quad, 0.5f, 0.5f)
        val farPx = bmpTopOpen.getPixel(
          farPt.x.roundToInt().coerceIn(0, bmpTopOpen.width - 1),
          farPt.y.roundToInt().coerceIn(0, bmpTopOpen.height - 1),
        )
        val farR = AndroidColor.red(farPx) / 255f
        val farB = AndroidColor.blue(farPx) / 255f
        assertFalse("Opposite bottom headband must not bleed terracotta at +18° pitch", farR - farB > 0.16f)
      }
    } finally {
      bmpTopOpen.recycle()
    }

    // Bottom headband at 270°/-18°
    composeTestRule.runOnUiThread { activePose = BookStage3dPose(270f, -18f) }
    composeTestRule.waitForIdle()
    val projBotOpen = exactProj(BookStage3dPose(270f, -18f), requireNotNull(latestMetrics).thicknessPx)
    val bmpBotOpen = captureHostRegionBitmap(hostView, boxBounds)
    try {
      val botBands =
        projBotOpen.spineBottomEndCap.quads.filter {
          it.partKind == BookStageSpineEndCapPartKind.WOVEN_HEADBAND && it.isVisible
        }
      assertTrue("Bottom woven headband quads visible at 270/-18", botBands.size >= 8)
      var foundBotTerra = false
      for (q in botBands) {
        val center = quadPoint(q.quad, 0.5f, 0.5f)
        val px = bmpBotOpen.getPixel(
          center.x.roundToInt().coerceIn(0, bmpBotOpen.width - 1),
          center.y.roundToInt().coerceIn(0, bmpBotOpen.height - 1),
        )
        val r = AndroidColor.red(px) / 255f
        val g = AndroidColor.green(px) / 255f
        val b = AndroidColor.blue(px) / 255f
        if (r - b > 0.12f && r > g + 0.03f) foundBotTerra = true
      }
      assertTrue("Bottom headband should render warm terracotta weave at 270/-18", foundBotTerra)
    } finally {
      bmpBotOpen.recycle()
    }

    // 4. Thin 60p book + Sepia/Ink + Photo cover with R2.4 groove preserved
    data class VariantCase(val theme: AppThemeMode, val pages: Int, val uri: String?, val pose: BookStage3dPose)
    for (vc in listOf(
      VariantCase(AppThemeMode.SEPIA, 60, null, BookStage3dPose(285f, 15f)),
      VariantCase(AppThemeMode.INK, 480, null, BookStage3dPose(285f, -15f)),
      VariantCase(AppThemeMode.PAPER, 480, photoCoverFile.absolutePath, BookStage3dPose(-28f, 15f)),
    )) {
      composeTestRule.runOnUiThread {
        activeTheme = vc.theme
        activePages = vc.pages
        activeCoverUri = vc.uri
        activePose = vc.pose
      }
      composeTestRule.waitForIdle()
      val proj = exactProj(vc.pose, requireNotNull(latestMetrics).thicknessPx)
      val bmp = captureHostRegionBitmap(hostView, boxBounds)
      try {
        assertTrue("Valid stage frame rendered for ${vc.theme}/${vc.pages}/${vc.pose}", bmp.width > 120 && bmp.height > 120)
        if (vc.pose.yawDeg < 0f) {
          val visGrooves = proj.frontGrooveSegments.filter { it.isVisible }
          assertTrue("R2.4 Front French Groove remains intact", visGrooves.isNotEmpty())
        } else {
          val (minL, maxL) = spineInkRangeAcrossBand(bmp, proj, 0.16f, 0.84f)
          assertTrue("Spine text legible on ${vc.theme}/${vc.pages} (contrast=${maxL - minL})", maxL - minL > 0.05f)
        }
      } finally {
        bmp.recycle()
      }
    }
  }

  @Test
  fun r26WarmCejasCleanGrooveAndTuckedHeadbandRegression() {
    // 1. Dynamic warm millboard/kraft cejas across Paper, Sepia, and Ink for cool/slate covers
    val coolEntry = DefaultCoverTokens.paletteFor("A Hora da Estrela", "Clarice Lispector")
    val coolTypoAnalysis = BookCoverAnalyzer.analyzeTypographicCover(coolEntry, "A Hora da Estrela", "Clarice Lispector")
    val slateEdge =
      BookCoverEdgePalette(
        top = Color(0xFFD0D8E0),
        mid = Color(0xFF56697A),
        bottom = Color(0xFF1F2A33),
      )

    for (theme in listOf(BookStageThemeTone.PAPER, BookStageThemeTone.SEPIA, BookStageThemeTone.INK)) {
      for (isPhoto in listOf(false, true)) {
        val mat =
          resolveBookStageMaterialPalette(
            analysis = coolTypoAnalysis,
            coverPaletteEntry = coolEntry.copy(clothColor = Color(0xFF475C6E)),
            themeTone = theme,
            edgePaletteOverride = if (isPhoto) slateEdge else null,
            hasPhotoFrontCover = isPhoto,
          )
        // Warm kraft/millboard balance: never drift into cold slate-blue (blue excess must stay eliminated)
        val outerBlueExcess = mat.boardRimOuterColor.blue - mat.boardRimOuterColor.red
        val innerBlueExcess = mat.boardRimInnerColor.blue - mat.boardRimInnerColor.red
        val lipBlueExcess = mat.overhangLipColor.blue - mat.overhangLipColor.red
        assertTrue(
          "Outer ceja must not look cold slate-blue on $theme/$isPhoto (excess=$outerBlueExcess)",
          outerBlueExcess <= 0.01f,
        )
        assertTrue(
          "Inner ceja must not look cold slate-blue on $theme/$isPhoto (excess=$innerBlueExcess)",
          innerBlueExcess <= 0.01f,
        )
        assertTrue(
          "Overhang lip must not look cold slate-blue on $theme/$isPhoto (excess=$lipBlueExcess)",
          lipBlueExcess <= 0.01f,
        )
      }
    }

    // 2. Dark Ink typographic cover French Groove stays free of milky vertical bleaching on shoulder
    val tiltedBoardNormal = StageVec3(0.55f, 0f, -0.835f).normalized()
    val litShoulderNormal = StageVec3(0.18f, 0f, -0.984f).normalized()
    val darkTypoShoulderMix =
      BookStage3dLighting.frenchGrooveShadingMix(
        normal3d = litShoulderNormal,
        flatBoardNormal = tiltedBoardNormal,
        depthFrac = 0.65f,
        themeTone = BookStageThemeTone.INK,
        isPhotoCover = false,
      )
    assertTrue(
      "Ink French Groove shoulder lift must remain restrained without milky white stripe ($darkTypoShoulderMix)",
      darkTypoShoulderMix <= 0.04f,
    )
    val photoShoulderMix =
      BookStage3dLighting.frenchGrooveShadingMix(
        normal3d = litShoulderNormal,
        flatBoardNormal = tiltedBoardNormal,
        depthFrac = 0.65f,
        themeTone = BookStageThemeTone.PAPER,
        isPhotoCover = true,
      )
    assertTrue(
      "Photo French Groove shoulder lift must remain restrained ($photoShoulderMix)",
      photoShoulderMix <= 0.025f,
    )

    // 3. Render 45/+15 oblique stage & verify headband sits tucked strictly inside outer board bounds with clean weave
    val context = ApplicationProvider.getApplicationContext<Context>()
    installTestImageLoader(context)
    val coverFile = createQuadrantCoverPng(context, 360, 540)
    val bgColor = Color(0xFFFAF8F3)
    val bgArgb = AndroidColor.rgb(0xFA, 0xF8, 0xF3)

    var activePose by mutableStateOf(BookStage3dPose(45f, 15f))
    var activeTheme by mutableStateOf(AppThemeMode.PAPER)
    var activeCoverUri by mutableStateOf<String?>(coverFile.absolutePath)
    var latestMetrics: BookStage3dMetrics? = null
    var capturedCoverWPx = 0f
    var capturedCoverHPx = 0f
    var capturedStageWPx = 0f
    var capturedStageHPx = 0f
    var hostViewRef: View? = null
    var boxBounds = Rect.Zero

    composeTestRule.setContent {
      val density = LocalDensity.current
      hostViewRef = LocalView.current
      val stageSizeDp = 320.dp
      val coverWidthDp = 152.dp
      capturedCoverWPx = with(density) { coverWidthDp.toPx() }
      capturedCoverHPx = capturedCoverWPx * 1.5f
      capturedStageWPx = with(density) { stageSizeDp.toPx() }
      capturedStageHPx = capturedStageWPx

      DipeLibrisTheme(themeMode = activeTheme) {
        Box(
          modifier =
            Modifier.size(stageSizeDp)
              .background(bgColor)
              .onGloballyPositioned { boxBounds = it.boundsInRoot() },
        ) {
          CinematicBook3dStage(
            title = "Grande Sertão: Veredas",
            author = "João Guimarães Rosa",
            coverUri = activeCoverUri,
            totalPages = 950,
            pose = activePose,
            coverWidthDp = coverWidthDp,
            modifier = Modifier.size(stageSizeDp),
            onMetricsUpdated = { latestMetrics = it },
          )
        }
      }
    }
    composeTestRule.waitForIdle()
    val hostView = requireNotNull(hostViewRef)

    fun exactProj(pose: BookStage3dPose, thicknessPx: Float): BookStage3dProjection {
      val densityScale = capturedCoverWPx / 152f
      return calculateBookStage3dProjection(
        widthPx = capturedCoverWPx,
        heightPx = capturedCoverHPx,
        thicknessPx = thicknessPx,
        pose = pose,
        centerX = capturedStageWPx * 0.5f,
        centerY = capturedStageHPx * 0.47f,
        boardOverhangPx = BookStage3dDefaults.BOARD_OVERHANG_DP.value * densityScale,
        frontBoardTargetPx = BookStage3dDefaults.FRONT_BOARD_BASE_DP.value * densityScale,
        backBoardTargetPx = BookStage3dDefaults.BACK_BOARD_BASE_DP.value * densityScale,
        shadowGapPx = BookStage3dDefaults.SHADOW_GAP_DP.value * densityScale,
        spineRadiusPx = DipeRadii.coverSpine.value * densityScale,
        foreRadiusPx = DipeRadii.coverForeEdge.value * densityScale,
      )
    }

    val proj45 = exactProj(BookStage3dPose(45f, 15f), requireNotNull(latestMetrics).thicknessPx)
    val bmp45 = captureHostRegionBitmap(hostView, boxBounds)
    try {
      // Background well above top book bounds must stay completely untouched by headband protrusion
      val checkY = (proj45.boundsTop - 6f).roundToInt().coerceIn(0, bmp45.height - 1)
      for (xFrac in listOf(0.25f, 0.40f, 0.55f, 0.70f)) {
        val checkX =
          (proj45.boundsLeft + (proj45.boundsRight - proj45.boundsLeft) * xFrac)
            .roundToInt()
            .coerceIn(0, bmp45.width - 1)
        val px = bmp45.getPixel(checkX, checkY)
        assertEquals("Zero headband protrusion outside top book silhouette", bgArgb, px)
      }

      // Visible woven headband inside top spine hollow renders warm terracotta weave without milky spikes
      val visBands =
        proj45.spineTopEndCap.quads.filter { it.partKind == BookStageSpineEndCapPartKind.WOVEN_HEADBAND && it.isVisible }
      assertTrue(visBands.isNotEmpty())
      var foundTerra = false
      for (hb in visBands) {
        val pt =
          Offset(
            (hb.quad.topLeft.x + hb.quad.topRight.x + hb.quad.bottomRight.x + hb.quad.bottomLeft.x) * 0.25f,
            (hb.quad.topLeft.y + hb.quad.topRight.y + hb.quad.bottomRight.y + hb.quad.bottomLeft.y) * 0.25f,
          )
        for (dy in -1..1) {
          val px = bmp45.getPixel(pt.x.roundToInt().coerceIn(0, bmp45.width - 1), (pt.y.roundToInt() + dy).coerceIn(0, bmp45.height - 1))
          val r = AndroidColor.red(px) / 255f
          val b = AndroidColor.blue(px) / 255f
          if (r - b > 0.14f) foundTerra = true
        }
      }
      assertTrue("Headband weave visible inside 45/+15 opening", foundTerra)
    } finally {
      bmp45.recycle()
    }

    // 4. Ink dark typographic groove at -28/+15 preserves low luminance without bright vertical stripe
    composeTestRule.runOnUiThread {
      activeTheme = AppThemeMode.INK
      activeCoverUri = null
      activePose = BookStage3dPose(-28f, 15f)
    }
    composeTestRule.waitForIdle()
    val projInk = exactProj(BookStage3dPose(-28f, 15f), requireNotNull(latestMetrics).thicknessPx)
    val bmpInk = captureHostRegionBitmap(hostView, boxBounds)
    try {
      val flatMidQuad = projInk.frontFace.quad
      val flatSampleX =
        ((flatMidQuad.topLeft.x * 0.85f + flatMidQuad.topRight.x * 0.15f))
          .roundToInt()
          .coerceIn(0, bmpInk.width - 1)
      val flatSampleY =
        ((flatMidQuad.topLeft.y + flatMidQuad.bottomLeft.y) * 0.5f)
          .roundToInt()
          .coerceIn(0, bmpInk.height - 1)
      val flatCoverLum = argbLuminance(bmpInk.getPixel(flatSampleX, flatSampleY))
      var maxGrooveLum = 0f
      var minGrooveLum = 1f
      for (gs in projInk.frontGrooveSegments) {
        if (!gs.isVisible) continue
        val cx = ((gs.quad.topLeft.x + gs.quad.topRight.x + gs.quad.bottomRight.x + gs.quad.bottomLeft.x) * 0.25f).roundToInt().coerceIn(0, bmpInk.width - 1)
        val cy = ((gs.quad.topLeft.y + gs.quad.topRight.y + gs.quad.bottomRight.y + gs.quad.bottomLeft.y) * 0.25f).roundToInt().coerceIn(0, bmpInk.height - 1)
        val lum = argbLuminance(bmpInk.getPixel(cx, cy))
        if (lum > maxGrooveLum) maxGrooveLum = lum
        if (lum < minGrooveLum) minGrooveLum = lum
      }
      assertTrue(
        "Ink French Groove must stay below milky over-lift relative to flat cover (maxGroove=$maxGrooveLum vs flat=$flatCoverLum)",
        maxGrooveLum <= flatCoverLum + 0.055f,
      )
      assertTrue(
        "Ink French Groove trough must stay darker than flat cover (minGroove=$minGrooveLum vs flat=$flatCoverLum)",
        minGrooveLum <= flatCoverLum + 0.005f,
      )
    } finally {
      bmpInk.recycle()
    }
  }

  @Test
  fun r26f1HeadbandMeetsSpineInnerEdgeWithoutGapAndPreservesAntiClipping() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    installTestImageLoader(context)
    val coverFile = createQuadrantCoverPng(context)

    val stageSizeDp = 300.dp
    val coverWidthDp = 152.dp
    val bgColor = Color(0xFFF6F2EA)
    val bgArgb = AndroidColor.rgb(0xF6, 0xF2, 0xEA)

    var activePose by mutableStateOf(BookStage3dPose(45f, 15f))
    var activeUri by mutableStateOf<String?>(coverFile.absolutePath)
    var hostViewRef: View? = null
    var boxBounds = Rect.Zero
    var latestMetrics: BookStage3dMetrics? = null
    var capturedCoverWPx = 1f
    var capturedCoverHPx = 1f
    var capturedStageWPx = 1f
    var capturedStageHPx = 1f

    composeTestRule.setContent {
      val density = LocalDensity.current
      capturedCoverWPx = with(density) { coverWidthDp.toPx() }
      capturedCoverHPx = capturedCoverWPx * 1.5f
      capturedStageWPx = with(density) { stageSizeDp.toPx() }
      capturedStageHPx = with(density) { stageSizeDp.toPx() }
      DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
        hostViewRef = LocalView.current
        Box(
          modifier =
            Modifier
              .size(stageSizeDp)
              .background(bgColor)
              .onGloballyPositioned { boxBounds = it.boundsInRoot() },
        ) {
          CinematicBook3dStage(
            title = "Grande Sertão: Veredas",
            author = "João Guimarães Rosa",
            coverUri = activeUri,
            totalPages = 950,
            pose = activePose,
            coverWidthDp = coverWidthDp,
            modifier = Modifier.size(stageSizeDp),
            onMetricsUpdated = { latestMetrics = it },
          )
        }
      }
    }
    composeTestRule.waitForIdle()
    val hostView = requireNotNull(hostViewRef)

    fun exactProj(pose: BookStage3dPose, thicknessPx: Float): BookStage3dProjection {
      val densityScale = capturedCoverWPx / 152f
      return calculateBookStage3dProjection(
        widthPx = capturedCoverWPx,
        heightPx = capturedCoverHPx,
        thicknessPx = thicknessPx,
        pose = pose,
        centerX = capturedStageWPx * 0.5f,
        centerY = capturedStageHPx * 0.47f,
        boardOverhangPx = BookStage3dDefaults.BOARD_OVERHANG_DP.value * densityScale,
        frontBoardTargetPx = BookStage3dDefaults.FRONT_BOARD_BASE_DP.value * densityScale,
        backBoardTargetPx = BookStage3dDefaults.BACK_BOARD_BASE_DP.value * densityScale,
        shadowGapPx = BookStage3dDefaults.SHADOW_GAP_DP.value * densityScale,
        spineRadiusPx = DipeRadii.coverSpine.value * densityScale,
        foreRadiusPx = DipeRadii.coverForeEdge.value * densityScale,
      )
    }

    // 1. Anti-clipping preserved at 45/+15: background above boundsTop remains pure
    val proj45 = exactProj(BookStage3dPose(45f, 15f), requireNotNull(latestMetrics).thicknessPx)
    val bmp45 = captureHostRegionBitmap(hostView, boxBounds)
    try {
      val checkY = (proj45.boundsTop - 6f).roundToInt().coerceIn(0, bmp45.height - 1)
      for (xFrac in listOf(0.25f, 0.40f, 0.55f, 0.70f)) {
        val checkX =
          (proj45.boundsLeft + (proj45.boundsRight - proj45.boundsLeft) * xFrac)
            .roundToInt()
            .coerceIn(0, bmp45.width - 1)
        assertEquals("Zero headband protrusion outside top silhouette", bgArgb, bmp45.getPixel(checkX, checkY))
      }
    } finally {
      bmp45.recycle()
    }

    // 2. Oblique 45/+24: woven headband crest sits flush over the spine edge with visible terracotta weave
    composeTestRule.runOnUiThread { activePose = BookStage3dPose(45f, 24f) }
    composeTestRule.waitForIdle()
    val proj45Steep = exactProj(BookStage3dPose(45f, 24f), requireNotNull(latestMetrics).thicknessPx)
    val bmp45Steep = captureHostRegionBitmap(hostView, boxBounds)
    try {
      val crestSegs =
        proj45Steep.spineTopEndCap.quads.filter {
          it.partKind == BookStageSpineEndCapPartKind.WOVEN_HEADBAND && it.isVisible && it.vStart == 0.30f
        }
      assertTrue("Expected visible headband crest segments at 45/+24", crestSegs.isNotEmpty())
      var warmNearSpineCount = 0
      for (q in crestSegs) {
        val cx =
          ((q.quad.topLeft.x + q.quad.topRight.x + q.quad.bottomRight.x + q.quad.bottomLeft.x) * 0.25f)
            .roundToInt()
            .coerceIn(0, bmp45Steep.width - 1)
        val cy =
          ((q.quad.topLeft.y + q.quad.topRight.y + q.quad.bottomRight.y + q.quad.bottomLeft.y) * 0.25f)
            .roundToInt()
            .coerceIn(0, bmp45Steep.height - 1)
        val px = bmp45Steep.getPixel(cx, cy)
        val r = AndroidColor.red(px) / 255f
        val b = AndroidColor.blue(px) / 255f
        if (r - b > 0.12f) warmNearSpineCount++
      }
      assertTrue("Woven terracotta must appear across the headband crest at 45/+24", warmNearSpineCount >= 2)
    } finally {
      bmp45Steep.recycle()
    }

    // 3. Spine-over top (270/+24 headband) and bottom (270/-24 tailband) both show continuous woven weave
    for (pitch in listOf(24f, -24f)) {
      composeTestRule.runOnUiThread {
        activeUri = null
        activePose = BookStage3dPose(270f, pitch)
      }
      composeTestRule.waitForIdle()
      val proj = exactProj(BookStage3dPose(270f, pitch), requireNotNull(latestMetrics).thicknessPx)
      val bmp = captureHostRegionBitmap(hostView, boxBounds)
      try {
        val cap = if (pitch > 0f) proj.spineTopEndCap else proj.spineBottomEndCap
        val bands =
          cap.quads.filter { it.partKind == BookStageSpineEndCapPartKind.WOVEN_HEADBAND && it.isVisible }
        assertTrue("Expected visible weave quads at 270/$pitch", bands.isNotEmpty())
        var terraHits = 0
        for (hb in bands) {
          val cx =
            ((hb.quad.topLeft.x + hb.quad.topRight.x + hb.quad.bottomRight.x + hb.quad.bottomLeft.x) * 0.25f)
              .roundToInt()
              .coerceIn(0, bmp.width - 1)
          val cy =
            ((hb.quad.topLeft.y + hb.quad.topRight.y + hb.quad.bottomRight.y + hb.quad.bottomLeft.y) * 0.25f)
              .roundToInt()
              .coerceIn(0, bmp.height - 1)
          for (dy in -2..2) {
            val px = bmp.getPixel(cx, (cy + dy).coerceIn(0, bmp.height - 1))
            val r = AndroidColor.red(px) / 255f
            val b = AndroidColor.blue(px) / 255f
            if (r - b > 0.14f) {
              terraHits++
              break
            }
          }
        }
        assertTrue("Expected continuous woven terracotta weave along 270/$pitch (hits=$terraHits)", terraHits >= 3)
      } finally {
        bmp.recycle()
      }
    }
  }

  @Test
  fun r26aInnerLinerSealsRearGapAcrossThemesAndGrazingPoses() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    installTestImageLoader(context)
    val coverFile = createQuadrantCoverPng(context)

    val stageSizeDp = 300.dp
    val coverWidthDp = 152.dp

    var activeTheme by mutableStateOf(AppThemeMode.PAPER)
    var activePose by mutableStateOf(BookStage3dPose(45f, 15f))
    var activePages by mutableStateOf<Int?>(950)
    var activeUri by mutableStateOf<String?>(coverFile.absolutePath)
    var hostViewRef: View? = null
    var boxBounds = Rect.Zero
    var latestMetrics: BookStage3dMetrics? = null
    var capturedCoverWPx = 1f
    var capturedCoverHPx = 1f
    var capturedStageWPx = 1f
    var capturedStageHPx = 1f

    composeTestRule.setContent {
      val density = LocalDensity.current
      capturedCoverWPx = with(density) { coverWidthDp.toPx() }
      capturedCoverHPx = capturedCoverWPx * 1.5f
      capturedStageWPx = with(density) { stageSizeDp.toPx() }
      capturedStageHPx = with(density) { stageSizeDp.toPx() }
      val bg = Color(0xFF00D0A0)
      DipeLibrisTheme(themeMode = activeTheme) {
        hostViewRef = LocalView.current
        Box(
          modifier =
            Modifier
              .size(stageSizeDp)
              .background(bg)
              .onGloballyPositioned { boxBounds = it.boundsInRoot() },
        ) {
          CinematicBook3dStage(
            title = "Grande Sertão: Veredas",
            author = "João Guimarães Rosa",
            coverUri = activeUri,
            totalPages = activePages,
            pose = activePose,
            coverWidthDp = coverWidthDp,
            modifier = Modifier.size(stageSizeDp),
            onMetricsUpdated = { latestMetrics = it },
          )
        }
      }
    }
    composeTestRule.waitForIdle()
    val hostView = requireNotNull(hostViewRef)

    fun exactProj(pose: BookStage3dPose, thicknessPx: Float): BookStage3dProjection {
      val densityScale = capturedCoverWPx / 152f
      return calculateBookStage3dProjection(
        widthPx = capturedCoverWPx,
        heightPx = capturedCoverHPx,
        thicknessPx = thicknessPx,
        pose = pose,
        centerX = capturedStageWPx * 0.5f,
        centerY = capturedStageHPx * 0.47f,
        boardOverhangPx = BookStage3dDefaults.BOARD_OVERHANG_DP.value * densityScale,
        frontBoardTargetPx = BookStage3dDefaults.FRONT_BOARD_BASE_DP.value * densityScale,
        backBoardTargetPx = BookStage3dDefaults.BACK_BOARD_BASE_DP.value * densityScale,
        shadowGapPx = BookStage3dDefaults.SHADOW_GAP_DP.value * densityScale,
        spineRadiusPx = DipeRadii.coverSpine.value * densityScale,
        foreRadiusPx = DipeRadii.coverForeEdge.value * densityScale,
      )
    }

    fun bgArgbFor(theme: AppThemeMode): Int =
      when (theme) {
        AppThemeMode.PAPER, AppThemeMode.SYSTEM -> AndroidColor.rgb(0xFC, 0xFB, 0xF8)
        AppThemeMode.SEPIA -> AndroidColor.rgb(0xF3, 0xEC, 0xDC)
        AppThemeMode.INK -> AndroidColor.rgb(0x16, 0x15, 0x14)
      }

    // 1. Paper, Sepia, Ink themes: zero background leak inside SPINE_INNER_LINER + anti-clipping preserved
    for (theme in listOf(AppThemeMode.PAPER, AppThemeMode.SEPIA, AppThemeMode.INK)) {
      val bgRef = bgArgbFor(theme)
      for ((pages, pose) in listOf(
        950 to BookStage3dPose(45f, 15f),
        950 to BookStage3dPose(90f, 15f),
        950 to BookStage3dPose(45f, 24f),
        950 to BookStage3dPose(45f, -15f),
        60 to BookStage3dPose(45f, 15f),
      )) {
        composeTestRule.runOnUiThread {
          activeTheme = theme
          activePages = pages
          activeUri = if (theme == AppThemeMode.PAPER) coverFile.absolutePath else null
          activePose = pose
        }
        composeTestRule.waitForIdle()
        val proj = exactProj(pose, requireNotNull(latestMetrics).thicknessPx)
        val bmp = captureHostRegionBitmap(hostView, boxBounds)
        try {
          val bgPx = bmp.getPixel(4, 4)
          val activeCap = if (pose.pitchDeg >= 0f) proj.spineTopEndCap else proj.spineBottomEndCap
          val linerQuads =
            activeCap.quads.filter { it.partKind == BookStageSpineEndCapPartKind.SPINE_INNER_LINER && it.isVisible }
          assertTrue("Expected visible SPINE_INNER_LINER for $theme ${pages}p $pose", linerQuads.isNotEmpty())
          for (lq in linerQuads) {
            val cx =
              ((lq.quad.topLeft.x + lq.quad.topRight.x + lq.quad.bottomRight.x + lq.quad.bottomLeft.x) * 0.25f)
                .roundToInt()
                .coerceIn(0, bmp.width - 1)
            val cy =
              ((lq.quad.topLeft.y + lq.quad.topRight.y + lq.quad.bottomRight.y + lq.quad.bottomLeft.y) * 0.25f)
                .roundToInt()
                .coerceIn(0, bmp.height - 1)
            val px = bmp.getPixel(cx, cy)
            assertEquals("Opaque liner pixel at $theme ${pages}p $pose", 255, AndroidColor.alpha(px))
            assertTrue(
              "SPINE_INNER_LINER must seal rear hollow with no background leak ($theme ${pages}p $pose px=${Integer.toHexString(px)} bg=${Integer.toHexString(bgPx)})",
              px != bgPx && (theme == AppThemeMode.INK || px != bgRef),
            )
          }

          // Anti-clipping check above top or below bottom outer bounds
          val outY =
            if (pose.pitchDeg >= 0f) {
              (proj.boundsTop - 6f).roundToInt().coerceIn(0, bmp.height - 1)
            } else {
              (proj.boundsBottom + 6f).roundToInt().coerceIn(0, bmp.height - 1)
            }
          val outX = ((proj.boundsLeft + proj.boundsRight) * 0.5f).roundToInt().coerceIn(0, bmp.width - 1)
          if (pose.pitchDeg >= 0f) {
            assertEquals("Zero protrusion above top silhouette ($theme ${pages}p $pose)", bgPx, bmp.getPixel(outX, outY))
          }
        } finally {
          bmp.recycle()
        }
      }
    }

    // 2. Grazing angle renders stay finite, opaque, and clean for both 60p and 950p
    for (pose in listOf(
      BookStage3dPose(45f, 0f),
      BookStage3dPose(45f, 4f),
      BookStage3dPose(45f, -4f),
      BookStage3dPose(270f, 4f),
    )) {
      composeTestRule.runOnUiThread {
        activeTheme = AppThemeMode.PAPER
        activePages = 950
        activeUri = coverFile.absolutePath
        activePose = pose
      }
      composeTestRule.waitForIdle()
      val proj = exactProj(pose, requireNotNull(latestMetrics).thicknessPx)
      val bmp = captureHostRegionBitmap(hostView, boxBounds)
      try {
        assertTrue(proj.boundsRight > proj.boundsLeft && proj.boundsBottom > proj.boundsTop)
        val cx = ((proj.boundsLeft + proj.boundsRight) * 0.5f).roundToInt().coerceIn(0, bmp.width - 1)
        val cy = ((proj.boundsTop + proj.boundsBottom) * 0.5f).roundToInt().coerceIn(0, bmp.height - 1)
        assertEquals(255, AndroidColor.alpha(bmp.getPixel(cx, cy)))
      } finally {
        bmp.recycle()
      }
    }
  }

  @Test
  @Config(sdk = [36], qualifiers = "w480dp-h900dp-xxhdpi")
  fun r26bAdaptiveHeadbandAndTailbandReactToCoverGroundPreservingFallbackAndLiner() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    installTestImageLoader(context)

    fun saveSolidWithSeal(name: String, bgRgb: Int, sealRgb: Int): File {
      val bmp = Bitmap.createBitmap(240, 360, Bitmap.Config.ARGB_8888)
      val c = AndroidCanvas(bmp)
      val p = Paint()
      p.color = bgRgb
      c.drawRect(0f, 0f, 240f, 360f, p)
      p.color = sealRgb
      c.drawCircle(120f, 180f, 70f, p)
      val file = File(context.cacheDir, "r26b_test_${name}_${System.nanoTime()}.png")
      FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
      bmp.recycle()
      tempFiles.add(file)
      return file
    }

    val blueFile = saveSolidWithSeal("blue", AndroidColor.rgb(0x1E, 0x4D, 0x7A), AndroidColor.rgb(0xEE, 0xB8, 0x22))
    val greenFile = saveSolidWithSeal("green", AndroidColor.rgb(0x2D, 0x6A, 0x4F), AndroidColor.rgb(0xEE, 0x9B, 0x22))
    val complexFile = createQuadrantCoverPng(context, 240, 360)

    var activeTheme by mutableStateOf(AppThemeMode.PAPER)
    var activePose by mutableStateOf(BookStage3dPose(90f, 18f))
    var activeUri by mutableStateOf<String?>(blueFile.absolutePath)
    var latestMetrics: BookStage3dMetrics? = null
    var hostViewRef: View? = null
    var boxBounds = Rect.Zero
    var capturedCoverWPx = 1f
    var capturedCoverHPx = 1f
    var capturedStageWPx = 1f
    var capturedStageHPx = 1f

    val stageSizeDp = 300.dp
    val coverWidthDp = 152.dp

    composeTestRule.setContent {
      val density = LocalDensity.current
      hostViewRef = LocalView.current
      capturedCoverWPx = with(density) { coverWidthDp.toPx() }
      capturedCoverHPx = capturedCoverWPx * 1.5f
      capturedStageWPx = with(density) { stageSizeDp.toPx() }
      capturedStageHPx = capturedStageWPx

      DipeLibrisTheme(themeMode = activeTheme) {
        Box(
          modifier =
            Modifier.size(stageSizeDp)
              .background(Color(0xFF00D0A0))
              .onGloballyPositioned { boxBounds = it.boundsInRoot() },
        ) {
          CinematicBook3dStage(
            title = "Grande Sertão: Veredas",
            author = "João Guimarães Rosa",
            coverUri = activeUri,
            totalPages = 950,
            pose = activePose,
            coverWidthDp = coverWidthDp,
            modifier = Modifier.size(stageSizeDp),
            onMetricsUpdated = { latestMetrics = it },
          )
        }
      }
    }

    val hostView = requireNotNull(hostViewRef)

    fun exactProj(pose: BookStage3dPose, thicknessPx: Float): BookStage3dProjection {
      val densityScale = capturedCoverWPx / 152f
      return calculateBookStage3dProjection(
        widthPx = capturedCoverWPx,
        heightPx = capturedCoverHPx,
        thicknessPx = thicknessPx,
        pose = pose,
        centerX = capturedStageWPx * 0.5f,
        centerY = capturedStageHPx * 0.47f,
        boardOverhangPx = BookStage3dDefaults.BOARD_OVERHANG_DP.value * densityScale,
        frontBoardTargetPx = BookStage3dDefaults.FRONT_BOARD_BASE_DP.value * densityScale,
        backBoardTargetPx = BookStage3dDefaults.BACK_BOARD_BASE_DP.value * densityScale,
        shadowGapPx = BookStage3dDefaults.SHADOW_GAP_DP.value * densityScale,
        spineRadiusPx = DipeRadii.coverSpine.value * densityScale,
        foreRadiusPx = DipeRadii.coverForeEdge.value * densityScale,
      )
    }

    fun sampleHeadbandAccentRgb(uri: String, theme: AppThemeMode, pose: BookStage3dPose): FloatArray {
      composeTestRule.runOnUiThread {
        activeTheme = theme
        activePose = pose
        activeUri = uri
      }
      composeTestRule.waitForIdle()
      // Pump frames so rememberAsyncImagePainter switches away from previous book and LaunchedEffect resolves.
      composeTestRule.mainClock.advanceTimeBy(32)
      composeTestRule.waitForIdle()
      val deadline = System.currentTimeMillis() + 8_000L
      while (BookCoverAnalyzer.getCached(uri) == null && System.currentTimeMillis() < deadline) {
        composeTestRule.mainClock.advanceTimeBy(16)
        composeTestRule.waitForIdle()
        Thread.sleep(20)
      }
      composeTestRule.mainClock.advanceTimeBy(32)
      composeTestRule.waitForIdle()
      composeTestRule.mainClock.advanceTimeBy(400)
      composeTestRule.waitForIdle()
      composeTestRule.mainClock.advanceTimeBy(50)
      composeTestRule.waitForIdle()

      val proj = exactProj(pose, requireNotNull(latestMetrics).thicknessPx)
      val cap = if (pose.pitchDeg >= 0f) proj.spineTopEndCap else proj.spineBottomEndCap
      val linerQuads = cap.quads.filter { it.partKind == BookStageSpineEndCapPartKind.SPINE_INNER_LINER && it.isVisible }
      val bandQuads = cap.quads.filter { it.partKind == BookStageSpineEndCapPartKind.WOVEN_HEADBAND && it.isVisible }
      assertTrue("Expected visible SPINE_INNER_LINER for $theme $pose", linerQuads.isNotEmpty())
      assertTrue("Expected visible WOVEN_HEADBAND for $theme $pose", bandQuads.isNotEmpty())

      val bmp = captureHostRegionBitmap(hostView, boxBounds)
      try {
        val bgPx = bmp.getPixel(4, 4)
        for (lq in linerQuads) {
          val lx = ((lq.quad.topLeft.x + lq.quad.topRight.x + lq.quad.bottomRight.x + lq.quad.bottomLeft.x) * 0.25f)
            .roundToInt().coerceIn(0, bmp.width - 1)
          val ly = ((lq.quad.topLeft.y + lq.quad.topRight.y + lq.quad.bottomRight.y + lq.quad.bottomLeft.y) * 0.25f)
            .roundToInt().coerceIn(0, bmp.height - 1)
          assertTrue("R2.6-A SPINE_INNER_LINER must remain sealed", bmp.getPixel(lx, ly) != bgPx)
        }

        // Find the most chromatic stripe pixels inside the woven headband bounds.
        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (bq in bandQuads) {
          for (pt in listOf(bq.quad.topLeft, bq.quad.topRight, bq.quad.bottomRight, bq.quad.bottomLeft)) {
            if (pt.x < minX) minX = pt.x
            if (pt.x > maxX) maxX = pt.x
            if (pt.y < minY) minY = pt.y
            if (pt.y > maxY) maxY = pt.y
          }
        }
        val pixels = mutableListOf<Pair<Float, Int>>()
        val bgR = AndroidColor.red(bgPx)
        val bgG = AndroidColor.green(bgPx)
        val bgB = AndroidColor.blue(bgPx)
        for (bq in bandQuads) {
          for (u in listOf(0.25f, 0.50f, 0.75f)) {
            val topX = bq.quad.topLeft.x + (bq.quad.topRight.x - bq.quad.topLeft.x) * u
            val topY = bq.quad.topLeft.y + (bq.quad.topRight.y - bq.quad.topLeft.y) * u
            val botX = bq.quad.bottomLeft.x + (bq.quad.bottomRight.x - bq.quad.bottomLeft.x) * u
            val botY = bq.quad.bottomLeft.y + (bq.quad.bottomRight.y - bq.quad.bottomLeft.y) * u
            for (v in listOf(0.35f, 0.50f, 0.65f)) {
              val x = (topX + (botX - topX) * v).roundToInt().coerceIn(0, bmp.width - 1)
              val y = (topY + (botY - topY) * v).roundToInt().coerceIn(0, bmp.height - 1)
              val px = bmp.getPixel(x, y)
              val distToBg = abs(AndroidColor.red(px) - bgR) + abs(AndroidColor.green(px) - bgG) + abs(AndroidColor.blue(px) - bgB)
              if (distToBg < 120) continue
              val r = AndroidColor.red(px) / 255f
              val g = AndroidColor.green(px) / 255f
              val b = AndroidColor.blue(px) / 255f
              val lum = 0.2126f * r + 0.7152f * g + 0.0722f * b
              if (lum > 0.58f) continue
              val maxC = maxOf(r, g, b)
              val minC = minOf(r, g, b)
              pixels.add((maxC - minC) to px)
            }
          }
        }
        assertTrue("Expected non-background woven headband pixels for $theme $pose", pixels.isNotEmpty())
        val topChromatic = pixels.sortedByDescending { it.first }.take(12)
        var rSum = 0f
        var gSum = 0f
        var bSum = 0f
        for ((_, px) in topChromatic) {
          rSum += AndroidColor.red(px) / 255f
          gSum += AndroidColor.green(px) / 255f
          bSum += AndroidColor.blue(px) / 255f
        }
        val n = topChromatic.size.coerceAtLeast(1).toFloat()
        return floatArrayOf(rSum / n, gSum / n, bSum / n)
      } finally {
        bmp.recycle()
      }
    }

    // Blue cover yields warm ochre/bronze complement (R > B); Green yields dusty burgundy/oxblood (R > G > ~B);
    // Complex 4-quadrant cover falls back to classic warm terracotta (R distinctly above G and B).
    for (theme in listOf(AppThemeMode.PAPER, AppThemeMode.SEPIA, AppThemeMode.INK)) {
      val blueTop = sampleHeadbandAccentRgb(blueFile.absolutePath, theme, BookStage3dPose(90f, 18f))
      val greenTop = sampleHeadbandAccentRgb(greenFile.absolutePath, theme, BookStage3dPose(90f, 18f))
      val complexTop = sampleHeadbandAccentRgb(complexFile.absolutePath, theme, BookStage3dPose(90f, 18f))

      assertTrue(
        "Blue/$theme headband must shift warm ochre (R>B): r=${blueTop[0]} g=${blueTop[1]} b=${blueTop[2]}",
        blueTop[0] > blueTop[2] + 0.08f,
      )
      assertTrue(
        "Green/$theme headband must shift dusty burgundy/oxblood (R>G): r=${greenTop[0]} g=${greenTop[1]} b=${greenTop[2]}",
        greenTop[0] > greenTop[1] + 0.06f,
      )
      // Distinct chromatic signatures between Blue (ochre) and Green (burgundy)
      val bgDiff = abs(blueTop[1] - greenTop[1]) + abs(blueTop[2] - greenTop[2])
      assertTrue("Blue vs Green headbands must differ visibly ($bgDiff) for $theme", bgDiff > 0.06f)
      // Complex 4-quadrant cover stays warm terracotta fallback (R clearly exceeds B)
      assertTrue(
        "Complex/$theme headband must keep terracotta fallback: r=${complexTop[0]} g=${complexTop[1]} b=${complexTop[2]}",
        complexTop[0] > complexTop[2] + 0.14f,
      )
    }

    // Bottom tailband reacts identically to cover ground.
    val blueBot = sampleHeadbandAccentRgb(blueFile.absolutePath, AppThemeMode.PAPER, BookStage3dPose(90f, -18f))
    assertTrue("Blue tailband must also render warm ochre (R>B): r=${blueBot[0]} b=${blueBot[2]}", blueBot[0] > blueBot[2] + 0.06f)
  }

  @Test
  fun r27b1PhysicalMaterialDifferentiationAcrossCoversAndThemes() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    installTestImageLoader(context)

    // 1. Validate procedural textures are tile-seamless, zero-mean, and physically distinct.
    fun analyzeTexture(pixels: IntArray, size: Int): Triple<Float, Int, Float> {
      var signedLumSum = 0.0
      var maxAlpha = 0
      var edgeDiffSum = 0.0
      for (y in 0 until size) {
        val row = y * size
        for (x in 0 until size) {
          val argb = pixels[row + x]
          val a = AndroidColor.alpha(argb)
          if (a > maxAlpha) maxAlpha = a
          val r = AndroidColor.red(argb)
          val g = AndroidColor.green(argb)
          val b = AndroidColor.blue(argb)
          val lum = 0.2126 * r + 0.7152 * g + 0.0722 * b
          // Signed contribution relative to mid-gray (128)
          signedLumSum += (lum - 128.0) * (a / 255.0)
        }
        val left = pixels[row]
        val right = pixels[row + size - 1]
        val dl = (AndroidColor.alpha(left) * (AndroidColor.red(left) - 128)) / 255.0
        val dr = (AndroidColor.alpha(right) * (AndroidColor.red(right) - 128)) / 255.0
        edgeDiffSum += abs(dl - dr)
      }
      val meanSigned = (signedLumSum / pixels.size).toFloat()
      val wrapEdgeDiff = (edgeDiffSum / size).toFloat()
      return Triple(meanSigned, maxAlpha, wrapEdgeDiff)
    }

    val clothPixels = StageSurfaceTextureProvider.generateClothWeavePixels()
    val mattePixels = StageSurfaceTextureProvider.generateMattePhotoMicroPixels()
    val paperPixels = StageSurfaceTextureProvider.generateEditorialPaperBackPixels()

    val (clothMean, clothMaxA, clothWrapDiff) = analyzeTexture(clothPixels, StageSurfaceTextureProvider.CLOTH_TILE_SIZE)
    val (matteMean, matteMaxA, matteWrapDiff) = analyzeTexture(mattePixels, StageSurfaceTextureProvider.MATTE_PHOTO_TILE_SIZE)
    val (paperMean, paperMaxA, paperWrapDiff) = analyzeTexture(paperPixels, StageSurfaceTextureProvider.EDITORIAL_PAPER_TILE_SIZE)

    assertTrue("Cloth weave must stay near zero-mean luminance shift (got $clothMean)", abs(clothMean) < 1.2f)
    assertTrue("Matte photo finish must stay near zero-mean (got $matteMean)", abs(matteMean) < 0.6f)
    assertTrue("Editorial paper must stay near zero-mean (got $paperMean)", abs(paperMean) < 0.8f)

    assertTrue("Cloth peak relief ($clothMaxA) must exceed editorial paper ($paperMaxA)", clothMaxA > paperMaxA)
    assertTrue("Editorial paper ($paperMaxA) must exceed ultra-discreet matte photo ($matteMaxA)", paperMaxA > matteMaxA)
    assertTrue("Matte photo peak alpha must stay ultra-discreet (<=5, got $matteMaxA)", matteMaxA <= 5)

    assertTrue("Cloth tile wrap edge must stay continuous (got $clothWrapDiff)", clothWrapDiff < 6.5f)
    assertTrue("Matte photo tile wrap edge must stay seamless (got $matteWrapDiff)", matteWrapDiff < 1.5f)
    assertTrue("Editorial paper tile wrap edge must stay seamless (got $paperWrapDiff)", paperWrapDiff < 2.5f)

    // Measure orthogonal woven periodicity (warp/weft 6px pitch vs 3px half-pitch shift) on cloth vs paper & matte
    fun wovenContrastScore(pixels: IntArray, size: Int): Float {
      var sameSum = 0.0
      var halfSum = 0.0
      var count = 0
      fun signedVal(px: Int): Double {
        val a = AndroidColor.alpha(px) / 255.0
        return (AndroidColor.red(px) - 128.0) * a
      }
      for (y in 0 until size) {
        val row = y * size
        for (x in 0 until size) {
          val v = signedVal(pixels[row + x])
          sameSum += v * signedVal(pixels[row + ((x + 6) % size)])
          halfSum += v * signedVal(pixels[row + ((x + 3) % size)])
          count++
        }
      }
      return ((sameSum - halfSum) / count.coerceAtLeast(1)).toFloat()
    }

    val clothWovenScore = wovenContrastScore(clothPixels, StageSurfaceTextureProvider.CLOTH_TILE_SIZE)
    val paperWovenScore = wovenContrastScore(paperPixels, StageSurfaceTextureProvider.EDITORIAL_PAPER_TILE_SIZE)
    val matteWovenScore = wovenContrastScore(mattePixels, StageSurfaceTextureProvider.MATTE_PHOTO_TILE_SIZE)
    assertTrue(
      "Cloth ($clothWovenScore) must carry strong woven thread signature unlike paper ($paperWovenScore) and matte ($matteWovenScore)",
      clothWovenScore > 4f && clothWovenScore > abs(paperWovenScore) * 4f && clothWovenScore > abs(matteWovenScore) * 8f,
    )

    // 2. Validate distinct physical finish parameters across Paper, Sepia, and Ink.
    val entry = DefaultCoverTokens.paletteFor("Memórias Póstumas", "Machado de Assis")
    val analysis = BookCoverAnalyzer.analyzeTypographicCover(entry, "Memórias Póstumas", "Machado de Assis")
    for (tone in listOf(BookStageThemeTone.PAPER, BookStageThemeTone.SEPIA, BookStageThemeTone.INK)) {
      val mat = resolveBookStageMaterialPalette(analysis, entry, tone)
      assertTrue(
        "Photo matte sheenScale must restrain glossy glare on $tone (got ${mat.photoMatteFinish.sheenScale})",
        mat.photoMatteFinish.sheenScale in 0.20f..0.38f,
      )
      assertTrue(
        "Back uncoated paper must be more diffuse than matte photo and cloth on $tone",
        mat.backPaperFinish.sheenScale < mat.typographicClothFinish.sheenScale &&
          mat.typographicClothFinish.sheenScale < mat.photoMatteFinish.sheenScale,
      )
      assertTrue("Heavy cloth must enable grazing-light weave reveal on $tone", mat.typographicClothFinish.grazingReliefGain > 0.2f)
      assertEquals("Photo matte must not use cloth grazing relief", 0f, mat.photoMatteFinish.grazingReliefGain, 1e-4f)
      assertEquals("Back paper must not use cloth grazing relief", 0f, mat.backPaperFinish.grazingReliefGain, 1e-4f)
    }

    // 3. Render typographic cloth, solid matte photo, and editorial paper back cover at identical pose/scale
    //    across all three themes (Paper, Sepia, Ink) and assert visual differentiation + color fidelity.
    val solidPhotoFile = File(context.cacheDir, "r27b1_solid_matte_photo.png")
    val solidRgb = AndroidColor.rgb(46, 98, 128) // Clean deep petrol/teal photo cover
    val solidBmp = Bitmap.createBitmap(360, 540, Bitmap.Config.ARGB_8888)
    solidBmp.eraseColor(solidRgb)
    FileOutputStream(solidPhotoFile).use { out -> solidBmp.compress(Bitmap.CompressFormat.PNG, 100, out) }
    solidBmp.recycle()

    var activeTheme by mutableStateOf(AppThemeMode.PAPER)
    var activePose by mutableStateOf(BookStage3dPose(0f, 0f))
    var activeUri by mutableStateOf<String?>(null)
    var latestMetrics: BookStage3dMetrics? = null
    var hostViewRef: View? = null
    var boxBounds = Rect.Zero
    var coverWpx = 0f
    var coverHpx = 0f
    var stageWpx = 0f
    var stageHpx = 0f

    val stageSizeDp = 320.dp
    val coverWidthDp = 188.dp

    composeTestRule.setContent {
      val density = LocalDensity.current
      hostViewRef = LocalView.current
      coverWpx = with(density) { coverWidthDp.toPx() }
      coverHpx = coverWpx * 1.5f
      stageWpx = with(density) { stageSizeDp.toPx() }
      stageHpx = stageWpx

      DipeLibrisTheme(themeMode = activeTheme) {
        Box(
          modifier =
            Modifier
              .size(stageSizeDp)
              .background(
                when (activeTheme) {
                  AppThemeMode.PAPER -> PaperColorScheme.background
                  AppThemeMode.SEPIA -> SepiaColorScheme.background
                  AppThemeMode.INK -> InkColorScheme.background
                  AppThemeMode.SYSTEM -> PaperColorScheme.background
                },
              )
              .onGloballyPositioned { boxBounds = it.boundsInRoot() },
        ) {
          CinematicBook3dStage(
            title = "Memórias Póstumas",
            author = "Machado de Assis",
            coverUri = activeUri,
            totalPages = 320,
            pose = activePose,
            coverWidthDp = coverWidthDp,
            modifier = Modifier.size(stageSizeDp),
            onMetricsUpdated = { latestMetrics = it },
          )
        }
      }
    }

    val hostView = requireNotNull(hostViewRef)
    fun regionStdDev(bmp: Bitmap, left: Int, top: Int, w: Int, h: Int): Float {
      val l0 = left.coerceIn(0, bmp.width - 1)
      val t0 = top.coerceIn(0, bmp.height - 1)
      val r0 = (l0 + w).coerceIn(l0 + 1, bmp.width)
      val b0 = (t0 + h).coerceIn(t0 + 1, bmp.height)
      var sum = 0.0
      var sumSq = 0.0
      var n = 0
      for (y in t0 until b0) {
        for (x in l0 until r0) {
          val lum = argbLuminance(bmp.getPixel(x, y)).toDouble()
          sum += lum
          sumSq += lum * lum
          n++
        }
      }
      val mean = sum / n.coerceAtLeast(1)
      val variance = (sumSq / n.coerceAtLeast(1) - mean * mean).coerceAtLeast(0.0)
      return kotlin.math.sqrt(variance).toFloat()
    }

    // Measures pixel-to-pixel high-frequency surface texture energy (robust to smooth background gradients)
    fun highFreqRoughness(bmp: Bitmap, left: Int, top: Int, w: Int, h: Int): Float {
      val l0 = left.coerceIn(0, bmp.width - 2)
      val t0 = top.coerceIn(0, bmp.height - 2)
      val r0 = (l0 + w).coerceIn(l0 + 1, bmp.width - 1)
      val b0 = (t0 + h).coerceIn(t0 + 1, bmp.height - 1)
      var diffSum = 0.0
      var n = 0
      for (y in t0 until b0) {
        for (x in l0 until r0) {
          val c = argbLuminance(bmp.getPixel(x, y))
          val rx = argbLuminance(bmp.getPixel(x + 1, y))
          val dy = argbLuminance(bmp.getPixel(x, y + 1))
          diffSum += (abs(c - rx) + abs(c - dy)) * 0.5
          n++
        }
      }
      return (diffSum / n.coerceAtLeast(1)).toFloat()
    }

    fun meanRgb(bmp: Bitmap, left: Int, top: Int, w: Int, h: Int): FloatArray {
      val l0 = left.coerceIn(0, bmp.width - 1)
      val t0 = top.coerceIn(0, bmp.height - 1)
      val r0 = (l0 + w).coerceIn(l0 + 1, bmp.width)
      val b0 = (t0 + h).coerceIn(t0 + 1, bmp.height)
      var rs = 0.0
      var gs = 0.0
      var bs = 0.0
      var n = 0
      for (y in t0 until b0) {
        for (x in l0 until r0) {
          val p = bmp.getPixel(x, y)
          rs += AndroidColor.red(p)
          gs += AndroidColor.green(p)
          bs += AndroidColor.blue(p)
          n++
        }
      }
      val d = n.coerceAtLeast(1).toDouble()
      return floatArrayOf((rs / d).toFloat(), (gs / d).toFloat(), (bs / d).toFloat())
    }

    val reportDir = File("build/reports/r27b1").apply { mkdirs() }
    val themes = listOf(AppThemeMode.PAPER, AppThemeMode.SEPIA, AppThemeMode.INK)
    val sheetTileW = 320
    val sheetTileH = 320
    val sheet = Bitmap.createBitmap(sheetTileW * 4, sheetTileH * themes.size, Bitmap.Config.ARGB_8888)
    val sheetCanvas = android.graphics.Canvas(sheet)
    sheetCanvas.drawColor(AndroidColor.rgb(28, 28, 30))
    val tileDst = android.graphics.Rect()
    val copyPaint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)

    try {
      for ((rowIdx, theme) in themes.withIndex()) {
        composeTestRule.runOnUiThread {
          activeTheme = theme
          activeUri = null
          activePose = BookStage3dPose(0f, 0f)
        }
        composeTestRule.waitForIdle()
        val cx = (stageWpx * 0.5f).roundToInt()
        val cy = (stageHpx * 0.47f).roundToInt()
        val patchLeft = cx - (coverWpx * 0.18f).roundToInt()
        val patchTop = cy - (coverHpx * 0.06f).roundToInt()
        val patchW = (coverWpx * 0.36f).roundToInt()
        val patchH = (coverHpx * 0.16f).roundToInt()

        val typoBmp = captureHostRegionBitmap(hostView, boxBounds)
        val typoStd: Float
        val typoRough: Float
        try {
          tileDst.set(0, rowIdx * sheetTileH, sheetTileW, (rowIdx + 1) * sheetTileH)
          sheetCanvas.drawBitmap(typoBmp, null, tileDst, copyPaint)
          typoStd = regionStdDev(typoBmp, patchLeft, patchTop, patchW, patchH)
          typoRough = highFreqRoughness(typoBmp, patchLeft, patchTop, patchW, patchH)
          val densityScale = coverWpx / 188f
          val frontProj =
            calculateBookStage3dProjection(
              widthPx = coverWpx,
              heightPx = coverHpx,
              thicknessPx = requireNotNull(latestMetrics).thicknessPx,
              pose = BookStage3dPose(0f, 0f),
              centerX = stageWpx * 0.5f,
              centerY = stageHpx * 0.47f,
              boardOverhangPx = BookStage3dDefaults.BOARD_OVERHANG_DP.value * densityScale,
              frontBoardTargetPx = BookStage3dDefaults.FRONT_BOARD_BASE_DP.value * densityScale,
              backBoardTargetPx = BookStage3dDefaults.BACK_BOARD_BASE_DP.value * densityScale,
              shadowGapPx = BookStage3dDefaults.SHADOW_GAP_DP.value * densityScale,
              spineRadiusPx = DipeRadii.coverSpine.value * densityScale,
              foreRadiusPx = DipeRadii.coverForeEdge.value * densityScale,
            )
          val rightEdgeX = frontProj.frontFace.quad.topRight.x.roundToInt()
          val stripMean = meanRgb(typoBmp, rightEdgeX - 3, cy - 20, 2, 40)
          val clothMean = meanRgb(typoBmp, rightEdgeX - 18, cy - 20, 6, 40)
          val edgeDelta =
            abs(stripMean[0] - clothMean[0]) +
              abs(stripMean[1] - clothMean[1]) +
              abs(stripMean[2] - clothMean[2])
          assertTrue(
            "Typographic cover right edge must carry continuous cloth with no fake 3.dp strip on $theme (strip=${stripMean.contentToString()}, cloth=${clothMean.contentToString()}, delta=$edgeDelta)",
            edgeDelta < 28f,
          )
        } finally {
          typoBmp.recycle()
        }

        // 3/4 grazing angle for heavy bookcloth
        composeTestRule.runOnUiThread {
          activePose = BookStage3dPose(34f, 10f)
        }
        composeTestRule.waitForIdle()
        val typoAngledBmp = captureHostRegionBitmap(hostView, boxBounds)
        try {
          tileDst.set(sheetTileW, rowIdx * sheetTileH, sheetTileW * 2, (rowIdx + 1) * sheetTileH)
          sheetCanvas.drawBitmap(typoAngledBmp, null, tileDst, copyPaint)
        } finally {
          typoAngledBmp.recycle()
        }

        // Now switch to matte photo cover at identical pose/scale/theme
        composeTestRule.runOnUiThread {
          activeUri = solidPhotoFile.absolutePath
          activePose = BookStage3dPose(0f, 0f)
        }
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(400)
        composeTestRule.waitForIdle()
        val deadline = System.currentTimeMillis() + 5_000L
        while (latestMetrics?.renderedPhotoFrontCover != true && System.currentTimeMillis() < deadline) {
          composeTestRule.mainClock.advanceTimeBy(32)
          composeTestRule.waitForIdle()
          Thread.sleep(20)
        }
        composeTestRule.waitForIdle()
        val photoBmp = captureHostRegionBitmap(hostView, boxBounds)
        val photoStd: Float
        val photoRough: Float
        val photoMean: FloatArray
        try {
          tileDst.set(sheetTileW * 2, rowIdx * sheetTileH, sheetTileW * 3, (rowIdx + 1) * sheetTileH)
          sheetCanvas.drawBitmap(photoBmp, null, tileDst, copyPaint)
          photoStd = regionStdDev(photoBmp, patchLeft, patchTop, patchW, patchH)
          photoRough = highFreqRoughness(photoBmp, patchLeft, patchTop, patchW, patchH)
          photoMean = meanRgb(photoBmp, patchLeft, patchTop, patchW, patchH)
        } finally {
          photoBmp.recycle()
        }

        // Check back editorial paper cover at yaw = 180°
        composeTestRule.runOnUiThread {
          activePose = BookStage3dPose(180f, 0f)
        }
        composeTestRule.waitForIdle()
        val backBmp = captureHostRegionBitmap(hostView, boxBounds)
        val backRough: Float
        val backStd: Float
        try {
          tileDst.set(sheetTileW * 3, rowIdx * sheetTileH, sheetTileW * 4, (rowIdx + 1) * sheetTileH)
          sheetCanvas.drawBitmap(backBmp, null, tileDst, copyPaint)
          backStd = regionStdDev(backBmp, patchLeft, patchTop, patchW, patchH)
          backRough = highFreqRoughness(backBmp, patchLeft, patchTop, patchW, patchH)
        } finally {
          backBmp.recycle()
        }

        assertTrue(
          "Heavy bookcloth ($typoStd / rough=$typoRough) must show clearly richer tactile variation than matte photo ($photoStd / rough=$photoRough) on $theme",
          typoStd > photoStd * 1.8f && typoRough > photoRough * 2.0f,
        )
        assertTrue(
          "Matte photo cover must remain calm and free of cloth texture (std=$photoStd, rough=$photoRough) on $theme",
          photoStd < 0.012f && photoRough < 0.008f,
        )
        // Original photo color fidelity preserved cleanly without washout or plastic bleaching
        assertTrue(
          "Matte photo RGB must faithfully match source (46,98,128), got=${photoMean.contentToString()} on $theme",
          abs(photoMean[0] - 46f) < 10f && abs(photoMean[1] - 98f) < 10f && abs(photoMean[2] - 128f) < 10f,
        )
        assertTrue(
          "Back editorial paper must remain finer and smoother than woven cloth (backRough=$backRough, clothRough=$typoRough, backStd=$backStd) on $theme",
          backRough < typoRough && backStd < 0.045f,
        )
      }
    } finally {
      FileOutputStream(File(reportDir, "r27b1_materials_sheet.png")).use { out ->
        sheet.compress(Bitmap.CompressFormat.PNG, 100, out)
      }
      sheet.recycle()
    }
  }

  @Test
  fun spineTitlePriorityAndAuthorFallbackHierarchy() {
    assertEquals("Machado de Assis", extractPrimarySpineAuthor("Machado de Assis, José de Alencar"))
    assertEquals("Machado de Assis", extractPrimarySpineAuthor("Machado de Assis; José de Alencar"))
    assertEquals("Clarice Lispector", extractPrimarySpineAuthor("Clarice Lispector e Guimarães Rosa"))
    assertEquals("Neil Gaiman", extractPrimarySpineAuthor("Neil Gaiman & Terry Pratchett"))
    assertEquals("Neil Gaiman", extractPrimarySpineAuthor("Neil Gaiman and Terry Pratchett"))
    assertEquals("João Guimarães Rosa", extractPrimarySpineAuthor("João Guimarães Rosa"))
    assertEquals("Eça de Queirós", extractPrimarySpineAuthor("Eça de Queirós"))
    assertEquals("", extractPrimarySpineAuthor("   "))

    var capturedTypography: DipeTypographyExtensions? = null
    var capturedDensity: Density? = null
    var capturedMeasurer: androidx.compose.ui.text.TextMeasurer? = null
    var capturedSpineR = 0f

    composeTestRule.setContent {
      DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
        capturedTypography = LocalDipeTypography.current
        capturedDensity = LocalDensity.current
        capturedMeasurer = rememberTextMeasurer()
        capturedSpineR = with(LocalDensity.current) { DipeRadii.coverSpine.toPx() }
      }
    }
    composeTestRule.waitForIdle()

    val typography = requireNotNull(capturedTypography)
    val density = requireNotNull(capturedDensity)
    val measurer = requireNotNull(capturedMeasurer)
    val coverH = with(density) { 234.dp.toPx() }
    val thicknessPx = with(density) { 30.dp.toPx() }

    fun assertNoTitleEllipsis(res: SpineTypographyResolution, expectedTitle: String) {
      assertEquals(expectedTitle, res.titleText)
      assertEquals(expectedTitle, res.titleLayout.layoutInput.text.text)
      for (line in 0 until res.titleLayout.lineCount) {
        assertFalse(
          "Spine title line $line must never be ellipsized for '$expectedTitle'",
          res.titleLayout.isLineEllipsized(line),
        )
      }
    }

    fun resolve(title: String, author: String, h: Float = coverH, t: Float = thicknessPx): SpineTypographyResolution =
      resolveSpineTypography(
        title = title,
        author = author,
        coverH = h,
        thicknessPx = t,
        spineRadiusPx = capturedSpineR,
        typography = typography,
        density = density,
        textMeasurer = measurer,
      )

    fun spineAvailSpanPx(h: Float = coverH): Float {
      val straightSpineH = (h - 2f * capturedSpineR).coerceAtLeast(1f)
      val ruleYTop = kotlin.math.max(with(density) { 6.dp.toPx() }, straightSpineH * 0.055f)
      val ruleClearance = kotlin.math.max(with(density) { 7.dp.toPx() }, straightSpineH * 0.045f)
      return (straightSpineH - 2f * (ruleYTop + ruleClearance)).coerceAtLeast(24f)
    }

    // 1. Short title + two authors -> keep title + all authors integrally
    val shortTitle = "O Sol"
    val twoAuthors = "Ana Lima, Rui Costa"
    val resShortTwo = resolve(shortTitle, twoAuthors)
    assertEquals(SpineAuthorDisplayMode.ALL_AUTHORS, resShortTwo.authorDisplayMode)
    assertEquals(twoAuthors, resShortTwo.authorText)
    assertNotNull(resShortTwo.authorLayout)
    assertNoTitleEllipsis(resShortTwo, shortTitle)
    assertFalse(resShortTwo.authorLayout!!.didOverflowWidth)

    // Measure baseline title font invariance against blank author
    val resShortNoAuthor = resolve(shortTitle, "")
    assertEquals(resShortNoAuthor.titleLayout.layoutInput.style.fontSize, resShortTwo.titleLayout.layoutInput.style.fontSize)
    assertEquals(resShortNoAuthor.titleLayout.layoutInput.style.fontWeight, resShortTwo.titleLayout.layoutInput.style.fontWeight)
    assertEquals(resShortNoAuthor.titleLayout.layoutInput.style.fontFamily, resShortTwo.titleLayout.layoutInput.style.fontFamily)
    assertEquals(resShortNoAuthor.titleLayout.layoutInput.style.letterSpacing, resShortTwo.titleLayout.layoutInput.style.letterSpacing)

    // 2. Long title + two authors -> drop secondary author, keep primary author only
    val twoLongAuthors = "Machado de Assis, José de Alencar"
    val singlePrimary = "Machado de Assis"
    val mediumLongTitle = "O Alienista da Casa Verde"
    val resLongTitlePrimaryOnly =
      run {
        // Pick a realistic cover height where title + primary author fits but title + both authors does not
        var found: SpineTypographyResolution? = null
        var candidateH = with(density) { 120.dp.toPx() }
        val maxH = with(density) { 360.dp.toPx() }
        while (candidateH <= maxH) {
          val candidate = resolve(mediumLongTitle, twoLongAuthors, h = candidateH)
          if (candidate.authorDisplayMode == SpineAuthorDisplayMode.PRIMARY_AUTHOR) {
            found = candidate
            break
          }
          candidateH += with(density) { 8.dp.toPx() }
        }
        requireNotNull(found) { "Expected a spine height where '$mediumLongTitle' keeps only primary author" }
      }
    assertEquals(SpineAuthorDisplayMode.PRIMARY_AUTHOR, resLongTitlePrimaryOnly.authorDisplayMode)
    assertEquals(singlePrimary, resLongTitlePrimaryOnly.authorText)
    assertNotNull(resLongTitlePrimaryOnly.authorLayout)
    assertNoTitleEllipsis(resLongTitlePrimaryOnly, mediumLongTitle)
    assertFalse(resLongTitlePrimaryOnly.titleLayout.didOverflowWidth)
    assertFalse(resLongTitlePrimaryOnly.authorLayout!!.didOverflowWidth)

    // 3. Long title + primary author (no room for both) -> drop author completely
    val longTitle = "Memórias Póstumas de Brás Cubas"
    val resLongWithPrimary =
      run {
        var found: SpineTypographyResolution? = null
        var candidateH = with(density) { 120.dp.toPx() }
        val maxH = with(density) { 360.dp.toPx() }
        while (candidateH <= maxH) {
          val candidate = resolve(longTitle, singlePrimary, h = candidateH)
          if (candidate.authorDisplayMode == SpineAuthorDisplayMode.TITLE_ONLY &&
            !candidate.titleLayout.didOverflowWidth &&
            !candidate.titleLayout.hasVisualOverflow
          ) {
            found = candidate
            break
          }
          candidateH += with(density) { 8.dp.toPx() }
        }
        requireNotNull(found) { "Expected a spine height where '$longTitle' fits only without author" }
      }
    assertEquals(SpineAuthorDisplayMode.TITLE_ONLY, resLongWithPrimary.authorDisplayMode)
    assertEquals("", resLongWithPrimary.authorText)
    assertEquals(null, resLongWithPrimary.authorLayout)
    assertNoTitleEllipsis(resLongWithPrimary, longTitle)

    // 4. Title that strictly fits ONLY without authorship (verified directly via measured gap)
    val tightH = with(density) { 180.dp.toPx() }
    val tightAvail = spineAvailSpanPx(tightH)
    val tightPrimaryAuthor = "Carolina Maria de Jesus"
    val resTightOnly =
      run {
        var candidate = "Dom Casmurro"
        var found: Pair<Float, SpineTypographyResolution>? = null
        val words = listOf("no", "Reino", "das", "Letras", "Antigas", "e", "Raras", "do", "Tempo", "Perdido")
        for (w in words) {
          val r = resolve(candidate, tightPrimaryAuthor, h = tightH, t = with(density) { 20.dp.toPx() })
          if (r.authorDisplayMode == SpineAuthorDisplayMode.TITLE_ONLY &&
            !r.titleLayout.didOverflowWidth &&
            !r.titleLayout.hasVisualOverflow &&
            r.titleLayout.size.width <= tightAvail
          ) {
            found = tightAvail to r
            break
          }
          candidate = "$candidate $w"
        }
        requireNotNull(found) { "Expected a title that fits tight spine only without author" }
      }
    assertEquals(SpineAuthorDisplayMode.TITLE_ONLY, resTightOnly.second.authorDisplayMode)
    assertEquals(null, resTightOnly.second.authorLayout)
    assertNoTitleEllipsis(resTightOnly.second, resTightOnly.second.titleText)
    assertTrue(resTightOnly.second.titleLayout.size.width <= resTightOnly.first)

    // 5. Very long title -> author completely removed and title NEVER receives ellipsis
    val veryLongTitle =
      "A Extraordinária e Interminável Crônica das Terras Perdidas Além do Horizonte Dourado e dos Mares de Papel"
    val resVeryLong = resolve(veryLongTitle, twoLongAuthors, h = with(density) { 220.dp.toPx() })
    assertEquals(SpineAuthorDisplayMode.TITLE_ONLY, resVeryLong.authorDisplayMode)
    assertEquals("", resVeryLong.authorText)
    assertEquals(null, resVeryLong.authorLayout)
    assertNoTitleEllipsis(resVeryLong, veryLongTitle)
  }

  @Test
  fun r27b2ContinuousClothOnTypographicBackCover() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    installTestImageLoader(context)

    // 1. Verify material profile hierarchy across all 3 themes
    val entry = DefaultCoverTokens.paletteFor("Memórias Póstumas", "Machado de Assis")
    val analysis = BookCoverAnalyzer.analyzeTypographicCover(entry, "Memórias Póstumas", "Machado de Assis")
    for (tone in listOf(BookStageThemeTone.PAPER, BookStageThemeTone.SEPIA, BookStageThemeTone.INK)) {
      val mat = resolveBookStageMaterialPalette(analysis, entry, tone)
      assertTrue(
        "Typographic back cloth microTextureAlpha must be slightly more discreet than front on $tone",
        mat.typographicBackClothFinish.microTextureAlpha < mat.typographicClothFinish.microTextureAlpha &&
          mat.typographicBackClothFinish.microTextureAlpha >= 160,
      )
      assertTrue(
        "Typographic back cloth sheenScale must sit between editorial paper and front cloth on $tone",
        mat.backPaperFinish.sheenScale < mat.typographicBackClothFinish.sheenScale &&
          mat.typographicBackClothFinish.sheenScale < mat.typographicClothFinish.sheenScale,
      )
      assertTrue(
        "Typographic back cloth must preserve grazing-light reveal on $tone",
        mat.typographicBackClothFinish.grazingReliefGain > 0.2f &&
          mat.typographicBackClothFinish.grazingWeaveLiftAlpha > 0,
      )
      assertEquals(
        "Editorial back paper for photo books must remain free of cloth grazing relief on $tone",
        0f,
        mat.backPaperFinish.grazingReliefGain,
        1e-4f,
      )
    }

    // 2. Render 5-column comparison sheet across Paper, Sepia, and Ink:
    //    Col 0: Typographic front (0°, 0°)
    //    Col 1: Typographic 3/4 back + spine (218°, 8°)
    //    Col 2: Typographic back (180°, 0°)
    //    Col 3: Back <-> Spine transition close oblique (242°, 4°)
    //    Col 4: Photo back cover (180°, 0°) confirming editorial paper (no cloth)
    val solidPhotoFile = File(context.cacheDir, "r27b2_solid_photo.png")
    val solidBmp = Bitmap.createBitmap(360, 540, Bitmap.Config.ARGB_8888)
    solidBmp.eraseColor(AndroidColor.rgb(46, 98, 128))
    FileOutputStream(solidPhotoFile).use { out -> solidBmp.compress(Bitmap.CompressFormat.PNG, 100, out) }
    solidBmp.recycle()

    var activeTheme by mutableStateOf(AppThemeMode.PAPER)
    var activePose by mutableStateOf(BookStage3dPose(0f, 0f))
    var activeUri by mutableStateOf<String?>(null)
    var latestMetrics: BookStage3dMetrics? = null
    var hostViewRef: View? = null
    var boxBounds = Rect.Zero
    var coverWpx = 0f
    var coverHpx = 0f
    var stageWpx = 0f
    var stageHpx = 0f

    val stageSizeDp = 320.dp
    val coverWidthDp = 164.dp

    composeTestRule.setContent {
      val density = LocalDensity.current
      hostViewRef = LocalView.current
      coverWpx = with(density) { coverWidthDp.toPx() }
      coverHpx = coverWpx * 1.5f
      stageWpx = with(density) { stageSizeDp.toPx() }
      stageHpx = stageWpx

      DipeLibrisTheme(themeMode = activeTheme) {
        Box(
          modifier =
            Modifier
              .size(stageSizeDp)
              .background(
                when (activeTheme) {
                  AppThemeMode.PAPER, AppThemeMode.SYSTEM -> PaperColorScheme.background
                  AppThemeMode.SEPIA -> SepiaColorScheme.background
                  AppThemeMode.INK -> InkColorScheme.background
                },
              )
              .onGloballyPositioned { boxBounds = it.boundsInRoot() },
        ) {
          CinematicBook3dStage(
            title = "Memórias Póstumas",
            author = "Machado de Assis",
            coverUri = activeUri,
            publisherText = "Garnier",
            publicationYear = 1881,
            totalPages = 380,
            pose = activePose,
            coverWidthDp = coverWidthDp,
            modifier = Modifier.size(stageSizeDp),
            onMetricsUpdated = { latestMetrics = it },
          )
        }
      }
    }

    val hostView = requireNotNull(hostViewRef)

    fun highFreqRoughness(bmp: Bitmap, left: Int, top: Int, w: Int, h: Int): Float {
      val l0 = left.coerceIn(0, bmp.width - 2)
      val t0 = top.coerceIn(0, bmp.height - 2)
      val r0 = (l0 + w).coerceIn(l0 + 1, bmp.width - 1)
      val b0 = (t0 + h).coerceIn(t0 + 1, bmp.height - 1)
      var diffSum = 0.0
      var count = 0
      for (y in t0 until b0) {
        for (x in l0 until r0) {
          val c = argbLuminance(bmp.getPixel(x, y))
          val rx = argbLuminance(bmp.getPixel(x + 1, y))
          val dy = argbLuminance(bmp.getPixel(x, y + 1))
          diffSum += (abs(c - rx) + abs(c - dy)) * 0.5
          count++
        }
      }
      return (diffSum / count.coerceAtLeast(1)).toFloat()
    }

    fun captureInto(
      sheetCanvas: AndroidCanvas,
      col: Int,
      row: Int,
      tileW: Int,
      tileH: Int,
      copyPaint: Paint,
      tileDst: android.graphics.Rect,
    ): Bitmap {
      val bmp = captureHostRegionBitmap(hostView, boxBounds)
      tileDst.set(col * tileW, row * tileH, (col + 1) * tileW, (row + 1) * tileH)
      sheetCanvas.drawBitmap(bmp, null, tileDst, copyPaint)
      return bmp
    }

    val reportDir = File("build/reports/r27b2").apply { mkdirs() }
    val tileW = 280
    val tileH = 280
    val sheet = Bitmap.createBitmap(tileW * 5, tileH * 3, Bitmap.Config.ARGB_8888)
    val sheetCanvas = AndroidCanvas(sheet)
    val copyPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    val tileDst = android.graphics.Rect()

    // Uniform upper-right cloth/paper patch clear of top-left colophon text, center dot, and lower decorative arch
    val centerX = (stageWpx * 0.5f).roundToInt()
    val centerY = (stageHpx * 0.47f).roundToInt()
    val patchLeft = centerX + (coverWpx * 0.04f).roundToInt()
    val patchTop = centerY - (coverHpx * 0.30f).roundToInt()
    val patchW = (coverWpx * 0.28f).roundToInt()
    val patchH = (coverHpx * 0.16f).roundToInt()

    try {
      for ((rowIdx, theme) in listOf(AppThemeMode.PAPER, AppThemeMode.SEPIA, AppThemeMode.INK).withIndex()) {
        // Col 0: Typographic front (0°, 0°)
        composeTestRule.runOnUiThread {
          activeTheme = theme
          activeUri = null
          activePose = BookStage3dPose(0f, 0f)
        }
        composeTestRule.waitForIdle()
        val frontBmp = captureInto(sheetCanvas, 0, rowIdx, tileW, tileH, copyPaint, tileDst)
        val frontRough = try { highFreqRoughness(frontBmp, patchLeft, patchTop, patchW, patchH) } finally { frontBmp.recycle() }

        // Col 1: Typographic 3/4 back + curved spine (218°, 8°)
        composeTestRule.runOnUiThread { activePose = BookStage3dPose(218f, 8f) }
        composeTestRule.waitForIdle()
        captureInto(sheetCanvas, 1, rowIdx, tileW, tileH, copyPaint, tileDst).recycle()

        // Col 2: Typographic back (180°, 0°)
        composeTestRule.runOnUiThread { activePose = BookStage3dPose(180f, 0f) }
        composeTestRule.waitForIdle()
        val typoBackBmp = captureInto(sheetCanvas, 2, rowIdx, tileW, tileH, copyPaint, tileDst)
        val typoBackRough = try { highFreqRoughness(typoBackBmp, patchLeft, patchTop, patchW, patchH) } finally { typoBackBmp.recycle() }

        // Col 3: Back <-> Spine transition (242°, 4°)
        composeTestRule.runOnUiThread { activePose = BookStage3dPose(242f, 4f) }
        composeTestRule.waitForIdle()
        captureInto(sheetCanvas, 3, rowIdx, tileW, tileH, copyPaint, tileDst).recycle()

        // Col 4: Photo book back (180°, 0°) -> editorial paper preserved
        composeTestRule.runOnUiThread {
          activeUri = solidPhotoFile.absolutePath
          activePose = BookStage3dPose(180f, 0f)
        }
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(400)
        composeTestRule.waitForIdle()
        val deadline = System.currentTimeMillis() + 5_000L
        while (latestMetrics?.renderedPhotoFrontCover != true && !latestMetrics?.visibleFaceRoles.orEmpty().contains(BookStageFaceRole.BACK_COVER) && System.currentTimeMillis() < deadline) {
          composeTestRule.mainClock.advanceTimeBy(32)
          composeTestRule.waitForIdle()
          Thread.sleep(20)
        }
        // Wait briefly for Coil bitmap load while viewing back cover so isPhotoFront/isTypographicBook resolves
        var waitMs = 0L
        while (waitMs < 1500L) {
          composeTestRule.mainClock.advanceTimeBy(32)
          composeTestRule.waitForIdle()
          Thread.sleep(20)
          waitMs += 50L
        }
        val photoBackBmp = captureInto(sheetCanvas, 4, rowIdx, tileW, tileH, copyPaint, tileDst)
        val photoBackRough = try { highFreqRoughness(photoBackBmp, patchLeft, patchTop, patchW, patchH) } finally { photoBackBmp.recycle() }

        assertTrue(
          "Typographic back cloth ($typoBackRough) must show richer woven relief than editorial paper photo back ($photoBackRough) on $theme",
          typoBackRough > photoBackRough * 1.30f,
        )
        assertTrue(
          "Typographic back cloth ($typoBackRough) must stay slightly more discreet than front cloth ($frontRough) on $theme",
          typoBackRough < frontRough * 1.05f,
        )
        assertTrue(
          "Editorial paper photo back must remain discreet on $theme (rough=$photoBackRough)",
          photoBackRough < 0.012f,
        )
      }
    } finally {
      FileOutputStream(File(reportDir, "r27b2_back_cloth_sheet.png")).use { out ->
        sheet.compress(Bitmap.CompressFormat.PNG, 100, out)
      }
      sheet.recycle()
    }
  }

  @Test
  fun r27b22OrganicPatinaIntegrationAcrossClothSurfacesAndThemes() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    BookStage3dClothPatina.clearCaches()

    // Photo drawable used to prove ZERO patina leaks onto photo covers, grooves, spine, or editorial paper back
    val photoBmp = Bitmap.createBitmap(360, 540, Bitmap.Config.ARGB_8888)
    photoBmp.eraseColor(AndroidColor.rgb(48, 98, 130))
    val photoDrawable = BitmapDrawable(context.resources, photoBmp)

    data class TestBook(val title: String, val author: String, val id: String, val publisher: String, val year: Int, val pages: Int)
    val bookA = TestBook("Memórias Póstumas", "Machado de Assis", "book-r27b22-a", "Garnier", 1881, 380)
    val bookB = TestBook("A Hora da Estrela", "Clarice Lispector", "book-r27b22-b", "José Olympio", 1977, 168)

    var activeBook by mutableStateOf(bookA)
    var activeTheme by mutableStateOf(AppThemeMode.PAPER)
    var activePose by mutableStateOf(BookStage3dPose(0f, 0f))
    var activeUsePatina by mutableStateOf(false)
    var activePhotoMode by mutableStateOf(false)
    var activeLoadingMode by mutableStateOf(false)
    var hostViewRef: View? = null
    var boxBounds = Rect.Zero
    var coverWpx = 0f
    var coverHpx = 0f
    var stageWpx = 0f
    var stageHpx = 0f
    var capturedDensity = 1f

    val stageSizeDp = 320.dp
    val coverWidthDp = 164.dp

    composeTestRule.setContent {
      val density = LocalDensity.current
      val typography = LocalDipeTypography.current
      val measurer = rememberTextMeasurer()
      val scratch = remember { StageDrawScratch() }
      hostViewRef = LocalView.current
      capturedDensity = density.density
      coverWpx = with(density) { coverWidthDp.toPx() }
      coverHpx = coverWpx * 1.5f
      stageWpx = with(density) { stageSizeDp.toPx() }
      stageHpx = stageWpx

      val bg =
        when (activeTheme) {
          AppThemeMode.PAPER, AppThemeMode.SYSTEM -> PaperColorScheme.background
          AppThemeMode.SEPIA -> SepiaColorScheme.background
          AppThemeMode.INK -> InkColorScheme.background
        }
      val tone =
        when (activeTheme) {
          AppThemeMode.PAPER, AppThemeMode.SYSTEM -> BookStageThemeTone.PAPER
          AppThemeMode.SEPIA -> BookStageThemeTone.SEPIA
          AppThemeMode.INK -> BookStageThemeTone.INK
        }

      DipeLibrisTheme(themeMode = activeTheme) {
        val entry = DefaultCoverTokens.paletteFor(activeBook.title, activeBook.author)
        val analysis = BookCoverAnalyzer.analyzeTypographicCover(entry, activeBook.title, activeBook.author)
        val material =
          resolveBookStageMaterialPalette(
            analysis = analysis,
            coverPaletteEntry = entry,
            themeTone = tone,
            hasPhotoFrontCover = activePhotoMode,
          )
        val spineR = with(density) { DipeRadii.coverSpine.toPx() }
        val foreR = with(density) { DipeRadii.coverForeEdge.toPx() }
        val thicknessPx = calculateStageBookThicknessPx(coverWpx, activeBook.pages, density.density)
        val projection =
          calculateBookStage3dProjection(
            widthPx = coverWpx,
            heightPx = coverHpx,
            thicknessPx = thicknessPx,
            pose = activePose,
            centerX = stageWpx * 0.5f,
            centerY = stageHpx * 0.47f,
            boardOverhangPx = with(density) { BookStage3dDefaults.BOARD_OVERHANG_DP.toPx() },
            frontBoardTargetPx = with(density) { BookStage3dDefaults.FRONT_BOARD_BASE_DP.toPx() },
            backBoardTargetPx = with(density) { BookStage3dDefaults.BACK_BOARD_BASE_DP.toPx() },
            shadowGapPx = with(density) { BookStage3dDefaults.SHADOW_GAP_DP.toPx() },
            spineRadiusPx = spineR,
            foreRadiusPx = foreR,
          )
        val spineRes =
          resolveSpineTypography(
            title = activeBook.title,
            author = activeBook.author,
            coverH = coverHpx,
            thicknessPx = thicknessPx,
            spineRadiusPx = spineR,
            typography = typography,
            density = density,
            textMeasurer = measurer,
          )
        val padStart = coverWpx * 0.14f
        val padEnd = coverWpx * 0.11f
        val textMaxW = (coverWpx - padStart - padEnd).roundToInt().coerceAtLeast(1)
        val frontLayouts =
          StageTypographicFrontLayouts(
            titleLayout =
              measurer.measure(
                text = AnnotatedString(activeBook.title),
                style = typography.bookCoverTitle,
                overflow = TextOverflow.Ellipsis,
                maxLines = 4,
                constraints = Constraints(maxWidth = textMaxW),
              ),
            authorLayout =
              measurer.measure(
                text = AnnotatedString(activeBook.author.uppercase()),
                style = typography.bookCoverAuthor,
                overflow = TextOverflow.Ellipsis,
                maxLines = 2,
                constraints = Constraints(maxWidth = textMaxW),
              ),
            monogramLayout = null,
            spineTitleLayout = spineRes.titleLayout,
            spineAuthorLayout = spineRes.authorLayout,
            spineTitleText = spineRes.titleText,
            spineAuthorText = spineRes.authorText,
          )
        val backPalette = material.backRenderPalette
        val compSpec = BookCoverAnalyzer.resolveCompositionSpec(analysis, activeBook.id)
        val dpPx = { dpVal: Float -> dpVal * density.density }
        val backPrepared =
          StageBackCoverPreparedData(
            compositionSpec = compSpec,
            preparedGeometry =
              BookBackDesignRenderer.prepareGeometry(coverWpx, coverHpx, dpPx, analysis, compSpec, backPalette),
            baseBrush =
              Brush.verticalGradient(
                0f to backPalette.topFieldColor,
                0.52f to backPalette.midFieldColor,
                1f to backPalette.bottomFieldColor,
                startY = 0f,
                endY = coverHpx,
              ),
            upperCushionBrush = null,
            spineCreaseBrush = Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Transparent),
            primaryLabelLayout = null,
            yearLayout = null,
            pagesLayout = null,
            showDecorativeHeader = false,
            isDecorativeBadge = false,
            ruleWidthPx = dpPx(14f),
          )
        val patinaKey = BookStage3dClothPatina.buildStableBookKey(activeBook.id, activeBook.title, activeBook.author)
        val patinaRes =
          if (activeUsePatina) {
            BookStage3dClothPatina.getOrCreateComposedPatina(
              recipe = BookStage3dClothPatina.resolveRecipe(patinaKey),
              themeTone = tone,
              tileSizePx = BookStage3dClothPatina.DEFAULT_COMPOSED_TILE_SIZE,
              seamlessRepeat = false,
              maxOverlayAlpha = 72,
            )
          } else {
            null
          }

        Box(
          modifier =
            Modifier.size(stageSizeDp)
              .background(bg)
              .onGloballyPositioned { boxBounds = it.boundsInRoot() },
        ) {
          Canvas(modifier = Modifier.size(stageSizeDp)) {
            renderCinematicBookStage(
              projection = projection,
              material = material,
              coverW = coverWpx,
              coverH = coverHpx,
              spineRadiusPx = spineR,
              foreRadiusPx = foreR,
              loadedDrawable = if (activePhotoMode) photoDrawable else null,
              isPhotoLoading = activeLoadingMode,
              loadingBackdropColor = bg,
              contentScale = ContentScale.Crop,
              coverPaletteEntry = entry,
              favoriteRibbonColor = DefaultCoverTokens.favoriteRibbon,
              isFavorite = false,
              pageEdgeLight = DefaultCoverTokens.pageEdgeLight,
              pageEdgeShadow = DefaultCoverTokens.pageEdgeShadow,
              frontLayouts = frontLayouts,
              backPrepared = backPrepared,
              scratch = scratch,
              clothPatina = patinaRes,
            )
          }
        }
      }
    }

    val hostView = requireNotNull(hostViewRef)

    fun capture(
      book: TestBook,
      theme: AppThemeMode,
      pose: BookStage3dPose,
      usePatina: Boolean,
      photo: Boolean = false,
      loading: Boolean = false,
    ): Bitmap {
      composeTestRule.runOnUiThread {
        activeBook = book
        activeTheme = theme
        activePose = pose
        activeUsePatina = usePatina
        activePhotoMode = photo
        activeLoadingMode = loading
      }
      composeTestRule.waitForIdle()
      return captureHostRegionBitmap(hostView, boxBounds)
    }

    fun diffMetrics(a: Bitmap, b: Bitmap): Triple<Int, Float, Bitmap> {
      val w = a.width
      val h = a.height
      val amp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
      var changed = 0
      var lumSumA = 0.0
      var lumSumB = 0.0
      for (y in 0 until h) {
        for (x in 0 until w) {
          val pa = a.getPixel(x, y)
          val pb = b.getPixel(x, y)
          val dr = abs(AndroidColor.red(pa) - AndroidColor.red(pb))
          val dg = abs(AndroidColor.green(pa) - AndroidColor.green(pb))
          val db = abs(AndroidColor.blue(pa) - AndroidColor.blue(pb))
          val maxD = maxOf(dr, dg, db)
          if (maxD > 0) changed++
          lumSumA += argbLuminance(pa)
          lumSumB += argbLuminance(pb)
          val gain = 6
          amp.setPixel(
            x,
            y,
            AndroidColor.rgb(
              (dr * gain).coerceIn(0, 255),
              (dg * gain).coerceIn(0, 255),
              (db * gain).coerceIn(0, 255),
            ),
          )
        }
      }
      val meanLumDelta = abs((lumSumB - lumSumA) / (w * h).coerceAtLeast(1)).toFloat()
      return Triple(changed, meanLumDelta, amp)
    }

    fun meanRegionLumDelta(a: Bitmap, b: Bitmap, left: Int, top: Int, right: Int, bottom: Int): Pair<Float, Float> {
      val l0 = left.coerceIn(0, a.width - 1)
      val t0 = top.coerceIn(0, a.height - 1)
      val r0 = right.coerceIn(l0 + 1, a.width)
      val b0 = bottom.coerceIn(t0 + 1, a.height)
      var sumA = 0.0
      var sumB = 0.0
      var absDiffSum = 0.0
      var count = 0
      for (y in t0 until b0) {
        for (x in l0 until r0) {
          val la = argbLuminance(a.getPixel(x, y))
          val lb = argbLuminance(b.getPixel(x, y))
          sumA += la
          sumB += lb
          absDiffSum += abs(lb - la)
          count++
        }
      }
      val n = count.coerceAtLeast(1).toFloat()
      return abs((sumB - sumA) / n).toFloat() to (absDiffSum / n).toFloat()
    }

    val poses =
      listOf(
        BookStage3dPose(0f, 0f),     // Front
        BookStage3dPose(34f, 10f),   // 3/4 Front + Spine + Front Groove
        BookStage3dPose(270f, 0f),   // Spine straight-on
        BookStage3dPose(218f, 8f),   // 3/4 Back + Spine + Back Groove
        BookStage3dPose(180f, 0f),   // Back
      )

    val reportDir = File("build/reports/r27b22").apply { mkdirs() }
    val tileW = 280
    val tileH = 280
    val sheet = Bitmap.createBitmap(tileW * 5, tileH * 6, Bitmap.Config.ARGB_8888)
    val sheetCanvas = AndroidCanvas(sheet)
    val copyPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    val dst = android.graphics.Rect()

    fun drawTile(bmp: Bitmap, col: Int, row: Int) {
      dst.set(col * tileW, row * tileH, (col + 1) * tileW, (row + 1) * tileH)
      sheetCanvas.drawBitmap(bmp, null, dst, copyPaint)
    }

    try {
      val cx = (stageWpx * 0.5f).roundToInt()
      val cy = (stageHpx * 0.47f).roundToInt()

      // Rows 0..2: Paper Before / After / 6x Amplified Diff across all 5 views
      for ((col, pose) in poses.withIndex()) {
        val before = capture(bookA, AppThemeMode.PAPER, pose, usePatina = false)
        val after = capture(bookA, AppThemeMode.PAPER, pose, usePatina = true)
        val (changedPx, meanLumDelta, amp) = diffMetrics(before, after)
        drawTile(before, col, 0)
        drawTile(after, col, 1)
        drawTile(amp, col, 2)
        try {
          assertTrue("Patina must visibly modulate cloth pixels at $pose (changedPx=$changedPx)", changedPx > 400)
          assertTrue("Patina must preserve overall luminance neutrality at $pose (delta=$meanLumDelta)", meanLumDelta < 0.015f)
          if (pose.yawDeg == 0f || pose.yawDeg == 180f) {
            val (patchMeanDelta, patchAbsDiff) =
              meanRegionLumDelta(
                before,
                after,
                cx + (coverWpx * 0.06f).roundToInt(),
                cy - (coverHpx * 0.30f).roundToInt(),
                cx + (coverWpx * 0.34f).roundToInt(),
                cy - (coverHpx * 0.14f).roundToInt(),
              )
            assertTrue("Flat cloth patch mean luminance drift must stay tiny at $pose ($patchMeanDelta)", patchMeanDelta < 0.025f)
            assertTrue("Flat cloth patch must show subtle local patina variation at $pose ($patchAbsDiff)", patchAbsDiff > 0.0015f)
          }
          // Determinism check on front view
          if (col == 0) {
            val afterRepeat = capture(bookA, AppThemeMode.PAPER, pose, usePatina = true)
            val (repeatDiff, _, repeatAmp) = diffMetrics(after, afterRepeat)
            repeatAmp.recycle()
            afterRepeat.recycle()
            assertEquals("Same book + theme + pose must render identically with patina", 0, repeatDiff)
          }
        } finally {
          before.recycle()
          after.recycle()
          amp.recycle()
        }
      }

      // Row 3 (Sepia with patina) & Row 4 (Ink with patina)
      for ((col, pose) in poses.withIndex()) {
        val sepiaBefore = capture(bookA, AppThemeMode.SEPIA, pose, usePatina = false)
        val sepiaAfter = capture(bookA, AppThemeMode.SEPIA, pose, usePatina = true)
        val (sChanged, sDelta, sAmp) = diffMetrics(sepiaBefore, sepiaAfter)
        drawTile(sepiaAfter, col, 3)
        sepiaBefore.recycle()
        sepiaAfter.recycle()
        sAmp.recycle()
        assertTrue("Sepia cloth must receive patina at $pose (changed=$sChanged)", sChanged > 300)
        assertTrue("Sepia patina must preserve luminance neutrality ($sDelta)", sDelta < 0.015f)

        val inkBefore = capture(bookA, AppThemeMode.INK, pose, usePatina = false)
        val inkAfter = capture(bookA, AppThemeMode.INK, pose, usePatina = true)
        val (iChanged, iDelta, iAmp) = diffMetrics(inkBefore, inkAfter)
        drawTile(inkAfter, col, 4)
        inkBefore.recycle()
        inkAfter.recycle()
        iAmp.recycle()
        assertTrue("Ink cloth must receive patina at $pose (changed=$iChanged)", iChanged > 300)
        assertTrue("Ink patina must preserve luminance neutrality ($iDelta)", iDelta < 0.015f)
      }

      // Row 5: Different seed (bookB) across 4 views + Photo book 3/4 back verifying 0 patina leak
      for ((col, pose) in listOf(
        BookStage3dPose(0f, 0f),
        BookStage3dPose(34f, 10f),
        BookStage3dPose(270f, 0f),
        BookStage3dPose(180f, 0f),
      ).withIndex()) {
        val bAfter = capture(bookB, AppThemeMode.PAPER, pose, usePatina = true)
        drawTile(bAfter, col, 5)
        bAfter.recycle()
      }

      // Non-cloth exclusions: photo front, photo 3/4 front + groove + spine, photo 3/4 back, photo back, loading state
      for (pose in listOf(
        BookStage3dPose(0f, 0f),
        BookStage3dPose(34f, 10f),
        BookStage3dPose(270f, 0f),
        BookStage3dPose(218f, 8f),
        BookStage3dPose(180f, 0f),
      )) {
        val photoWithout = capture(bookA, AppThemeMode.PAPER, pose, usePatina = false, photo = true)
        val photoWith = capture(bookA, AppThemeMode.PAPER, pose, usePatina = true, photo = true)
        val (photoChanged, _, photoAmp) = diffMetrics(photoWithout, photoWith)
        if (pose.yawDeg == 218f) {
          drawTile(photoWith, 4, 5)
        }
        photoWithout.recycle()
        photoWith.recycle()
        photoAmp.recycle()
        assertEquals("Photo book (front, groove, spine, editorial paper back) must have 0 patina pixels at $pose", 0, photoChanged)
      }

      val loadingWithout = capture(bookA, AppThemeMode.PAPER, BookStage3dPose(34f, 10f), usePatina = false, loading = true)
      val loadingWith = capture(bookA, AppThemeMode.PAPER, BookStage3dPose(34f, 10f), usePatina = true, loading = true)
      val (loadingChanged, _, loadingAmp) = diffMetrics(loadingWithout, loadingWith)
      loadingWithout.recycle()
      loadingWith.recycle()
      loadingAmp.recycle()
      assertEquals("Loading state must have 0 patina pixels", 0, loadingChanged)

      // Fore-edge page block exclusion check: straight-on 90°/0° must have ZERO patina pixels on the page block
      val foreBefore = capture(bookA, AppThemeMode.PAPER, BookStage3dPose(90f, 0f), usePatina = false)
      val foreAfter = capture(bookA, AppThemeMode.PAPER, BookStage3dPose(90f, 0f), usePatina = true)
      val (foreChanged, _, foreAmp) = diffMetrics(foreBefore, foreAfter)
      foreBefore.recycle()
      foreAfter.recycle()
      foreAmp.recycle()
      assertEquals("Fore-edge page block at 90°/0° must have 0 patina pixels", 0, foreChanged)

      // Open-end headband exclusion check: thick 950p volume at 270/+34° exposes woven headband clearly inside hollow
      val thickBook = bookA.copy(pages = 950)
      val openPose = BookStage3dPose(270f, 34f)
      val openBefore = capture(thickBook, AppThemeMode.PAPER, openPose, usePatina = false)
      val openAfter = capture(thickBook, AppThemeMode.PAPER, openPose, usePatina = true)
      try {
        val projOpen =
          calculateBookStage3dProjection(
            widthPx = coverWpx,
            heightPx = coverHpx,
            thicknessPx = calculateStageBookThicknessPx(coverWpx, thickBook.pages, capturedDensity),
            pose = openPose,
            centerX = stageWpx * 0.5f,
            centerY = stageHpx * 0.47f,
            boardOverhangPx = BookStage3dDefaults.BOARD_OVERHANG_DP.value * capturedDensity,
            frontBoardTargetPx = BookStage3dDefaults.FRONT_BOARD_BASE_DP.value * capturedDensity,
            backBoardTargetPx = BookStage3dDefaults.BACK_BOARD_BASE_DP.value * capturedDensity,
            shadowGapPx = BookStage3dDefaults.SHADOW_GAP_DP.value * capturedDensity,
            spineRadiusPx = DipeRadii.coverSpine.value * capturedDensity,
            foreRadiusPx = DipeRadii.coverForeEdge.value * capturedDensity,
          )
        val hbQuads =
          projOpen.spineTopEndCap.quads.filter {
            it.partKind == BookStageSpineEndCapPartKind.WOVEN_HEADBAND && it.isVisible
          }
        assertTrue("Expected visible headband quads at 270/+34°", hbQuads.isNotEmpty())
        var checkedUnoccluded = 0
        for (hb in hbQuads) {
          val hx =
            ((hb.quad.topLeft.x + hb.quad.topRight.x + hb.quad.bottomRight.x + hb.quad.bottomLeft.x) * 0.25f)
              .roundToInt()
              .coerceIn(0, openBefore.width - 1)
          val hy =
            ((hb.quad.topLeft.y + hb.quad.topRight.y + hb.quad.bottomRight.y + hb.quad.bottomLeft.y) * 0.25f)
              .roundToInt()
              .coerceIn(0, openBefore.height - 1)
          val pxBefore = openBefore.getPixel(hx, hy)
          val r = AndroidColor.red(pxBefore)
          val g = AndroidColor.green(pxBefore)
          val b = AndroidColor.blue(pxBefore)
          val isGreenCloth = g > r + 4 && g > b
          if (!isGreenCloth) {
            checkedUnoccluded++
            assertEquals("Woven headband pixel must remain untouched by patina", pxBefore, openAfter.getPixel(hx, hy))
          }
        }
        assertTrue("Expected unoccluded woven headband pixels verified 0-diff (checked=$checkedUnoccluded)", checkedUnoccluded >= 2)
      } finally {
        openBefore.recycle()
        openAfter.recycle()
      }

      // Bounded cache verification
      val stats = BookStage3dClothPatina.cacheStats()
      assertTrue("Patina cache must stay within 2 MB budget (${stats.bitmapBytesUsed})", stats.bitmapBytesUsed <= BookStage3dClothPatina.MAX_BITMAP_CACHE_BYTES)
      assertTrue("Patina cache must reuse entries across frames (hits=${stats.bitmapHitCount})", stats.bitmapHitCount > 0)
    } finally {
      photoBmp.recycle()
      FileOutputStream(File(reportDir, "r27b22_patina_integration_sheet.png")).use { out ->
        sheet.compress(Bitmap.CompressFormat.PNG, 100, out)
      }
      sheet.recycle()
    }
  }

  @Test
  fun clothHueShiftPreservesLuminanceAndIdentityBounds() {
    assertFalse(isClothHueShiftActive(0f))
    assertFalse(isClothHueShiftActive(360f))
    assertFalse(isClothHueShiftActive(-360f))
    assertFalse(isClothHueShiftActive(Float.NaN))
    assertTrue(isClothHueShiftActive(120f))
    assertTrue(isClothHueShiftActive(240f))
    assertEquals(0f, normalizeClothHueShiftDeg(360f), 0.001f)
    assertEquals(240f, normalizeClothHueShiftDeg(-120f), 0.001f)
    assertEquals(0f, sanitizeClothPatinaIntensity(-0.5f), 0.001f)
    assertEquals(1f, sanitizeClothPatinaIntensity(Float.NaN), 0.001f)
    assertEquals(2f, sanitizeClothPatinaIntensity(3.5f), 0.001f)

    val angles = listOf(60f, 120f, 180f, 240f, 300f)
    for (entry in DefaultCoverTokens.entries) {
      val orig = entry.clothColor
      assertEquals(orig, shiftClothHuePreservingLuminance(orig, 0f))
      assertEquals(orig, shiftClothHuePreservingLuminance(orig, 360f))
      assertEquals(entry, shiftCoverPaletteEntryClothHue(entry, 0f))
      assertEquals(entry, shiftCoverPaletteEntryClothHue(entry, 360f))
      val origLum = orig.luminance()
      for (deg in angles) {
        val shifted = shiftClothHuePreservingLuminance(orig, deg)
        assertEquals(orig.alpha, shifted.alpha, 0.001f)
        assertTrue(
          "Luminance must stay preserved for $orig at +${deg}° (orig=$origLum, shifted=${shifted.luminance()})",
          abs(shifted.luminance() - origLum) < 0.012f,
        )
        val shiftedEntry = shiftCoverPaletteEntryClothHue(entry, deg)
        assertEquals(entry.onCloth, shiftedEntry.onCloth)
        assertEquals(entry.authorColor, shiftedEntry.authorColor)
        assertEquals(entry.ruleColor, shiftedEntry.ruleColor)
        assertEquals(entry.frameBorderColor, shiftedEntry.frameBorderColor)
      }
    }
  }

  @Test
  fun labMaterialControlsHueAndPatinaRenderDeterministicallyAndStayClothOnly() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    installTestImageLoader(context)
    val coverFile = createQuadrantCoverPng(context, 360, 540)
    BookStage3dClothPatina.clearCaches()

    val bookTitle = "Grande Sertão: Veredas"
    val bookAuthor = "João Guimarães Rosa"

    var activeTheme by mutableStateOf(AppThemeMode.PAPER)
    var activePose by mutableStateOf(BookStage3dPose(34f, 10f))
    var activeCoverUri by mutableStateOf<String?>(null)
    var activePages by mutableStateOf<Int?>(480)
    var activeHue by mutableStateOf(0f)
    var activePatina by mutableStateOf(1f)
    var hostViewRef: View? = null
    var boxBounds = Rect.Zero
    var latestMetrics: BookStage3dMetrics? = null
    var capturedDensity = 2f
    var coverWpx = 0f
    var coverHpx = 0f
    var stageWpx = 0f
    var stageHpx = 0f

    composeTestRule.setContent {
      hostViewRef = LocalView.current
      val density = LocalDensity.current
      capturedDensity = density.density
      coverWpx = with(density) { 156.dp.toPx() }
      coverHpx = coverWpx * 1.5f
      stageWpx = with(density) { 300.dp.toPx() }
      stageHpx = with(density) { 300.dp.toPx() }
      val bg =
        when (activeTheme) {
          AppThemeMode.PAPER, AppThemeMode.SYSTEM -> PaperColorScheme.background
          AppThemeMode.SEPIA -> SepiaColorScheme.background
          AppThemeMode.INK -> InkColorScheme.background
        }
      DipeLibrisTheme(themeMode = activeTheme) {
        Box(
          modifier =
            Modifier.size(300.dp)
              .background(bg)
              .onGloballyPositioned { boxBounds = it.boundsInRoot() },
        ) {
          CinematicBook3dStage(
            title = bookTitle,
            author = bookAuthor,
            coverUri = activeCoverUri,
            publisherText = "Nova Fronteira",
            publicationYear = 1956,
            totalPages = activePages,
            pose = activePose,
            coverWidthDp = 156.dp,
            backArtworkKey = "lab_material_test_book",
            clothHueShiftDeg = activeHue,
            clothPatinaIntensity = activePatina,
            modifier = Modifier.size(300.dp),
            onMetricsUpdated = { latestMetrics = it },
          )
        }
      }
    }
    composeTestRule.waitForIdle()
    val hostView = requireNotNull(hostViewRef)

    fun captureState(
      theme: AppThemeMode,
      pose: BookStage3dPose,
      hue: Float,
      patina: Float,
      photo: Boolean = false,
      pages: Int = 480,
    ): Bitmap {
      val targetUri = if (photo) coverFile.absolutePath else null
      composeTestRule.runOnUiThread {
        activeTheme = theme
        activePose = pose
        activeCoverUri = targetUri
        activePages = pages
        activeHue = hue
        activePatina = patina
      }
      if (photo) {
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
          composeTestRule.waitForIdle()
          latestMetrics?.renderedPhotoFrontCover == true
        }
      } else {
        composeTestRule.waitForIdle()
      }
      return captureHostRegionBitmap(hostView, boxBounds)
    }

    fun diffStats(a: Bitmap, b: Bitmap): Pair<Int, Float> {
      var changed = 0
      var lumSumA = 0.0
      var lumSumB = 0.0
      val count = a.width * a.height
      for (y in 0 until a.height) {
        for (x in 0 until a.width) {
          val pa = a.getPixel(x, y)
          val pb = b.getPixel(x, y)
          if (pa != pb) changed++
          lumSumA += Color(pa).luminance()
          lumSumB += Color(pb).luminance()
        }
      }
      return changed to abs((lumSumB - lumSumA) / count).toFloat()
    }

    val reportDir = File("build/reports/lab_materials").apply { mkdirs() }
    val tileW = 240
    val tileH = 240
    val cols = 5
    val rows = 3
    val sheet = Bitmap.createBitmap(cols * tileW, rows * tileH, Bitmap.Config.ARGB_8888)
    val sheetCanvas = AndroidCanvas(sheet)
    sheetCanvas.drawColor(AndroidColor.rgb(246, 243, 236))
    val labelPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.rgb(45, 38, 32)
        textSize = 14f
      }
    fun drawTile(bmp: Bitmap, col: Int, row: Int, label: String) {
      val dst = android.graphics.Rect(col * tileW, row * tileH + 18, (col + 1) * tileW, (row + 1) * tileH)
      sheetCanvas.drawBitmap(bmp, null, dst, null)
      sheetCanvas.drawText(label, col * tileW + 8f, row * tileH + 14f, labelPaint)
    }

    try {
      // 1. Row 0: Patina intensity sweep (0%, 50%, 100%, 150%, 200%) at default Hue = 0°
      val p0 = captureState(AppThemeMode.PAPER, BookStage3dPose(34f, 10f), hue = 0f, patina = 0f)
      val p50 = captureState(AppThemeMode.PAPER, BookStage3dPose(34f, 10f), hue = 0f, patina = 0.5f)
      val p100 = captureState(AppThemeMode.PAPER, BookStage3dPose(34f, 10f), hue = 0f, patina = 1f)
      val p150 = captureState(AppThemeMode.PAPER, BookStage3dPose(34f, 10f), hue = 0f, patina = 1.5f)
      val p200 = captureState(AppThemeMode.PAPER, BookStage3dPose(34f, 10f), hue = 0f, patina = 2f)
      try {
        drawTile(p0, 0, 0, "Patina 0% (B1 pure)")
        drawTile(p50, 1, 0, "Patina 50%")
        drawTile(p100, 2, 0, "Patina 100% (default)")
        drawTile(p150, 3, 0, "Patina 150%")
        drawTile(p200, 4, 0, "Patina 200%")

        val (c50, _) = diffStats(p0, p50)
        val (c100, d100) = diffStats(p0, p100)
        val (c150, _) = diffStats(p0, p150)
        val (c200, d200) = diffStats(p0, p200)
        val (c100vs200, _) = diffStats(p100, p200)
        assertTrue("Patina 50% must differ from 0% (c50=$c50)", c50 > 200)
        assertTrue("Patina 100% must exceed 50% delta (c100=$c100, c50=$c50)", c100 >= c50)
        assertTrue("Patina 150% must differ from 100% and 0% (c150=$c150)", c150 > 300)
        assertTrue("Patina 200% must amplify above 100% safely (c100vs200=$c100vs200)", c100vs200 > 300)
        assertTrue("Patina 100% stays luminance-neutral (d100=$d100)", d100 < 0.015f)
        assertTrue("Patina 200% stays safely bounded without muddy blowout (d200=$d200)", d200 < 0.025f)
      } finally {
        listOf(p0, p50, p100, p150, p200).forEach { it.recycle() }
      }

      // 2. Row 1: Hue sweep (0°, 120°, 240°, 360°) + Combined (Hue 120° + Patina 200%)
      val h0 = captureState(AppThemeMode.PAPER, BookStage3dPose(34f, 10f), hue = 0f, patina = 1f)
      val h120 = captureState(AppThemeMode.PAPER, BookStage3dPose(34f, 10f), hue = 120f, patina = 1f)
      val h240 = captureState(AppThemeMode.PAPER, BookStage3dPose(34f, 10f), hue = 240f, patina = 1f)
      val h360 = captureState(AppThemeMode.PAPER, BookStage3dPose(34f, 10f), hue = 360f, patina = 1f)
      val combined = captureState(AppThemeMode.PAPER, BookStage3dPose(34f, 10f), hue = 120f, patina = 2f)
      try {
        drawTile(h0, 0, 1, "Hue 0°")
        drawTile(h120, 1, 1, "Hue +120°")
        drawTile(h240, 2, 1, "Hue +240°")
        drawTile(h360, 3, 1, "Hue 360° (==0°)")
        drawTile(combined, 4, 1, "Hue +120° / Pat 200%")

        val (c360, _) = diffStats(h0, h360)
        val (c120, d120) = diffStats(h0, h120)
        val (c240, d240) = diffStats(h0, h240)
        val (cComb, _) = diffStats(h120, combined)
        assertEquals("Hue 360° must match Hue 0° identically", 0, c360)
        assertTrue("Hue +120° must visibly shift typographic cloth (c120=$c120)", c120 > 1_000)
        assertTrue("Hue +240° must visibly shift typographic cloth (c240=$c240)", c240 > 1_000)
        assertTrue("Hue +120° must preserve overall luminance (d120=$d120)", d120 < 0.02f)
        assertTrue("Hue +240° must preserve overall luminance (d240=$d240)", d240 < 0.02f)
        assertTrue("Combined Hue + Patina 200% must amplify patina on shifted cloth (cComb=$cComb)", cComb > 200)
      } finally {
        listOf(h0, h120, h240, h360, combined).forEach { it.recycle() }
      }

      // 3. Row 2: Themes (Sepia + Ink with Hue+Patina), Back cover, Photo exclusion, Spine/Headband
      val sepia = captureState(AppThemeMode.SEPIA, BookStage3dPose(34f, 10f), hue = 120f, patina = 1.5f)
      val ink = captureState(AppThemeMode.INK, BookStage3dPose(34f, 10f), hue = 240f, patina = 1.5f)
      val back = captureState(AppThemeMode.PAPER, BookStage3dPose(215f, 8f), hue = 120f, patina = 1.5f)
      val photoWarmup = captureState(AppThemeMode.PAPER, BookStage3dPose(34f, 10f), hue = 0f, patina = 1f, photo = true)
      photoWarmup.recycle()
      composeTestRule.mainClock.advanceTimeBy(300L)
      composeTestRule.waitForIdle()
      val photoBase = captureState(AppThemeMode.PAPER, BookStage3dPose(34f, 10f), hue = 0f, patina = 1f, photo = true)
      val photoMod = captureState(AppThemeMode.PAPER, BookStage3dPose(34f, 10f), hue = 120f, patina = 2f, photo = true)
      try {
        drawTile(sepia, 0, 2, "Sepia +120°/150%")
        drawTile(ink, 1, 2, "Ink +240°/150%")
        drawTile(back, 2, 2, "Back +120°/150%")
        drawTile(photoBase, 3, 2, "Photo 0°/100%")
        drawTile(photoMod, 4, 2, "Photo +120°/200%")

        val (photoDiff, _) = diffStats(photoBase, photoMod)
        var firstDiffInfo = "none"
        if (photoDiff > 0) {
          outer@ for (y in 0 until photoBase.height) {
            for (x in 0 until photoBase.width) {
              val pa = photoBase.getPixel(x, y)
              val pb = photoMod.getPixel(x, y)
              if (pa != pb) {
                firstDiffInfo = "($x,$y) ${Integer.toHexString(pa)} -> ${Integer.toHexString(pb)}"
                break@outer
              }
            }
          }
        }
        assertEquals(
          "Photo book must have 0-pixel diff under Hue+Patina sliders (first=$firstDiffInfo)",
          0,
          photoDiff,
        )
      } finally {
        listOf(sepia, ink, back, photoBase, photoMod).forEach { it.recycle() }
      }

      // 4. Page-block fore-edge exclusion (90°/0°):
      //    - Patina-only (hue=0, patina=2f) must have 0-pixel diff across the entire frame (including board rims)
      //    - Combined Hue+Patina must have 0-pixel diff across the recessed paper page-block interior
      val foreBase = captureState(AppThemeMode.PAPER, BookStage3dPose(90f, 0f), hue = 0f, patina = 1f)
      val forePatinaOnly = captureState(AppThemeMode.PAPER, BookStage3dPose(90f, 0f), hue = 0f, patina = 2f)
      val foreMod = captureState(AppThemeMode.PAPER, BookStage3dPose(90f, 0f), hue = 120f, patina = 2f)
      try {
        val (patOnlyDiff, _) = diffStats(foreBase, forePatinaOnly)
        assertEquals("Fore-edge 90°/0° must have 0-pixel diff under Patina 200%", 0, patOnlyDiff)

        val thickPx = calculateStageBookThicknessPx(coverWpx, 480, capturedDensity)
        val projFore =
          calculateBookStage3dProjection(
            widthPx = coverWpx,
            heightPx = coverHpx,
            thicknessPx = thickPx,
            pose = BookStage3dPose(90f, 0f),
            centerX = stageWpx * 0.5f,
            centerY = stageHpx * 0.47f,
            boardOverhangPx = BookStage3dDefaults.BOARD_OVERHANG_DP.value * capturedDensity,
            frontBoardTargetPx = BookStage3dDefaults.FRONT_BOARD_BASE_DP.value * capturedDensity,
            backBoardTargetPx = BookStage3dDefaults.BACK_BOARD_BASE_DP.value * capturedDensity,
            shadowGapPx = BookStage3dDefaults.SHADOW_GAP_DP.value * capturedDensity,
            spineRadiusPx = DipeRadii.coverSpine.value * capturedDensity,
            foreRadiusPx = DipeRadii.coverForeEdge.value * capturedDensity,
          )
        val pageQuad = projFore.pageForeCenterFace.quad
        val xMin = (minOf(pageQuad.topLeft.x, pageQuad.bottomLeft.x) + thickPx * 0.22f).roundToInt().coerceIn(0, foreBase.width - 1)
        val xMax = (maxOf(pageQuad.topRight.x, pageQuad.bottomRight.x) - thickPx * 0.22f).roundToInt().coerceIn(xMin, foreBase.width - 1)
        val yMin = (minOf(pageQuad.topLeft.y, pageQuad.topRight.y) + coverHpx * 0.10f).roundToInt().coerceIn(0, foreBase.height - 1)
        val yMax = (maxOf(pageQuad.bottomLeft.y, pageQuad.bottomRight.y) - coverHpx * 0.10f).roundToInt().coerceIn(yMin, foreBase.height - 1)
        var paperInteriorDiff = 0
        for (y in yMin..yMax) {
          for (x in xMin..xMax) {
            if (foreBase.getPixel(x, y) != foreMod.getPixel(x, y)) paperInteriorDiff++
          }
        }
        assertEquals("Recessed paper page-block interior must have 0-pixel diff under Hue+Patina", 0, paperInteriorDiff)
      } finally {
        foreBase.recycle()
        forePatinaOnly.recycle()
        foreMod.recycle()
      }

      // 5. Cache reuse check: dragging Hue and Patina MUST NOT allocate new patina bitmaps
      val statsBeforeDrag = BookStage3dClothPatina.cacheStats()
      for (step in listOf(0f, 0.35f, 0.85f, 1.25f, 1.75f, 2.0f)) {
        val bmp = captureState(AppThemeMode.PAPER, BookStage3dPose(34f, 10f), hue = step * 90f, patina = step)
        bmp.recycle()
      }
      val statsAfterDrag = BookStage3dClothPatina.cacheStats()
      assertEquals(
        "Dragging Hue & Patina sliders must never regenerate/evict cached patina bitmaps",
        statsBeforeDrag.bitmapBytesUsed,
        statsAfterDrag.bitmapBytesUsed,
      )
      assertEquals(
        "Dragging Hue & Patina sliders must keep exact same patina entry count",
        statsBeforeDrag.bitmapEntryCount,
        statsAfterDrag.bitmapEntryCount,
      )

      // 6. Open-end woven headband exclusion (thick 950p at 270°/+34°)
      val hbBase = captureState(AppThemeMode.PAPER, BookStage3dPose(270f, 34f), hue = 0f, patina = 1f, pages = 950)
      val hbMod = captureState(AppThemeMode.PAPER, BookStage3dPose(270f, 34f), hue = 120f, patina = 2f, pages = 950)
      try {
        val projOpen =
          calculateBookStage3dProjection(
            widthPx = coverWpx,
            heightPx = coverHpx,
            thicknessPx = calculateStageBookThicknessPx(coverWpx, 950, capturedDensity),
            pose = BookStage3dPose(270f, 34f),
            centerX = stageWpx * 0.5f,
            centerY = stageHpx * 0.47f,
            boardOverhangPx = BookStage3dDefaults.BOARD_OVERHANG_DP.value * capturedDensity,
            frontBoardTargetPx = BookStage3dDefaults.FRONT_BOARD_BASE_DP.value * capturedDensity,
            backBoardTargetPx = BookStage3dDefaults.BACK_BOARD_BASE_DP.value * capturedDensity,
            shadowGapPx = BookStage3dDefaults.SHADOW_GAP_DP.value * capturedDensity,
            spineRadiusPx = DipeRadii.coverSpine.value * capturedDensity,
            foreRadiusPx = DipeRadii.coverForeEdge.value * capturedDensity,
          )
        val hbQuads =
          projOpen.spineTopEndCap.quads.filter {
            it.partKind == BookStageSpineEndCapPartKind.WOVEN_HEADBAND && it.isVisible
          }
        var checkedUnoccluded = 0
        for (hb in hbQuads) {
          val hx = ((hb.quad.topLeft.x + hb.quad.topRight.x + hb.quad.bottomRight.x + hb.quad.bottomLeft.x) * 0.25f)
            .roundToInt().coerceIn(0, hbBase.width - 1)
          val hy = ((hb.quad.topLeft.y + hb.quad.topRight.y + hb.quad.bottomRight.y + hb.quad.bottomLeft.y) * 0.25f)
            .roundToInt().coerceIn(0, hbBase.height - 1)
          val pxBefore = hbBase.getPixel(hx, hy)
          val pxAfter = hbMod.getPixel(hx, hy)
          val rA = AndroidColor.red(pxAfter)
          val gA = AndroidColor.green(pxAfter)
          val bA = AndroidColor.blue(pxAfter)
          val isOccludedCloth = (gA > rA && gA > bA) || (pxBefore == pxAfter && hb.vStart < 0.30f)
          if (!isOccludedCloth && hb.vStart >= 0.30f) {
            checkedUnoccluded++
            val maxChannelDiff =
              maxOf(
                abs(AndroidColor.red(pxBefore) - rA),
                abs(AndroidColor.green(pxBefore) - gA),
                abs(AndroidColor.blue(pxBefore) - bA),
              )
            assertTrue(
              "Headband pixel at ($hx,$hy) must remain pinned to stored book palette (${Integer.toHexString(pxBefore)} -> ${Integer.toHexString(pxAfter)}, maxDiff=$maxChannelDiff)",
              maxChannelDiff <= 2,
            )
          }
        }
        assertTrue("Expected unoccluded woven headband pixels verified unchanged (checked=$checkedUnoccluded)", checkedUnoccluded >= 2)
      } finally {
        hbBase.recycle()
        hbMod.recycle()
      }
    } finally {
      FileOutputStream(File(reportDir, "lab_material_controls_sheet.png")).use { out ->
        sheet.compress(Bitmap.CompressFormat.PNG, 100, out)
      }
      sheet.recycle()
    }
  }
}



