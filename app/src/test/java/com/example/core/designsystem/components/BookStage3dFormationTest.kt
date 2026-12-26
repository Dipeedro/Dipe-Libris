package com.example.core.designsystem.components

import android.content.Context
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
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import com.example.R
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Before
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.model.AppThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/**
 * Marco 1 formation prototype: one normalized progress forms the flat cover
 * into the complete production book. These tests pin the contract: exact
 * flat state at 0, exact production equivalence at 1 (and by default),
 * monotonic per-property curves, determinism and finite geometry at every
 * inspected intermediate point, for thin and thick books alike.
 */
class BookStage3dFormationTest {

  private fun projection(
    progress: Float,
    thicknessPx: Float = 72f,
    pose: BookStage3dPose = BookStage3dPose(),
  ): BookStage3dProjection =
    calculateBookStage3dProjection(
      widthPx = 600f,
      heightPx = 900f,
      thicknessPx = thicknessPx,
      pose = pose,
      centerX = 450f,
      centerY = 470f,
      boardOverhangPx = 7.2f,
      frontBoardTargetPx = 7.5f,
      backBoardTargetPx = 6.3f,
      shadowGapPx = 7.5f,
      spineRadiusPx = 24f,
      foreRadiusPx = 48f,
      formationProgress = progress,
    )

  private fun assertFinite(proj: BookStage3dProjection, context: String) {
    val values =
      listOf(
        proj.thicknessPx,
        proj.frontBoardThicknessPx,
        proj.backBoardThicknessPx,
        proj.overhangForePx,
        proj.overhangVertPx,
        proj.spineCrownDepthPx,
        proj.pageBlockDepthPx,
        proj.grooveWidthPx,
        proj.frontGrooveDepthPx,
        proj.backGrooveDepthPx,
        proj.shadow.opacityFactor,
        proj.shadow.spanPx,
        proj.shadow.groundY,
        proj.boundsLeft,
        proj.boundsTop,
        proj.boundsRight,
        proj.boundsBottom,
        proj.spineArcLengthPx,
      )
    values.forEach { assertTrue("$context: $it not finite", it.isFinite()) }
    proj.outerVertices2d.forEach {
      assertTrue("$context outer x", it.x.isFinite())
      assertTrue("$context outer y", it.y.isFinite())
    }
    proj.faces.forEach { face ->
      assertTrue("$context ${face.role} area", face.quad.signedScreenArea().isFinite())
    }
    listOf(proj.spineTopEndCap, proj.spineBottomEndCap).forEach { cap ->
      cap.quads.forEach { quad ->
        quad.vertices3d.forEach { v ->
          assertTrue("$context endcap x", v.x.isFinite())
          assertTrue("$context endcap y", v.y.isFinite())
          assertTrue("$context endcap z", v.z.isFinite())
        }
      }
    }
  }

  @Test
  fun sanitizeClampsAndInvalidValuesAreDeterministic() {
    assertEquals(0f, sanitizeBookStageFormationProgress(-0.5f), 0f)
    assertEquals(0f, sanitizeBookStageFormationProgress(Float.NEGATIVE_INFINITY), 0f)
    assertEquals(1f, sanitizeBookStageFormationProgress(1.5f), 0f)
    assertEquals(1f, sanitizeBookStageFormationProgress(Float.POSITIVE_INFINITY), 0f)
    // NaN falls back to the finished book, never flattening a consumer.
    assertEquals(1f, sanitizeBookStageFormationProgress(Float.NaN), 0f)
    assertEquals(0.42f, sanitizeBookStageFormationProgress(0.42f), 0f)

    assertEquals(projection(1f), projection(Float.NaN))
    assertEquals(projection(0f), projection(-3f))
    assertEquals(projection(1f), projection(7f))
  }

  @Test
  fun factorCurvesHaveExactEndpointsAndAreMonotonic() {
    val atZero = resolveBookStage3dFormationFactors(0f)
    assertEquals(0f, atZero.poseFactor, 0f)
    assertEquals(0f, atZero.thicknessFactor, 0f)
    assertEquals(0f, atZero.boardFactor, 0f)
    assertEquals(0f, atZero.overhangFactor, 0f)
    assertEquals(0f, atZero.grooveFactor, 0f)
    assertEquals(0f, atZero.shadowFactor, 0f)

    val atOne = resolveBookStage3dFormationFactors(1f)
    assertEquals(1f, atOne.poseFactor, 0f)
    assertEquals(1f, atOne.thicknessFactor, 0f)
    assertEquals(1f, atOne.boardFactor, 0f)
    assertEquals(1f, atOne.overhangFactor, 0f)
    assertEquals(1f, atOne.grooveFactor, 0f)
    assertEquals(1f, atOne.shadowFactor, 0f)

    var previous = atZero
    for (step in 1..100) {
      val current = resolveBookStage3dFormationFactors(step / 100f)
      assertTrue("pose monotonic $step", current.poseFactor >= previous.poseFactor)
      assertTrue("thickness monotonic $step", current.thicknessFactor >= previous.thicknessFactor)
      assertTrue("board monotonic $step", current.boardFactor >= previous.boardFactor)
      assertTrue("overhang monotonic $step", current.overhangFactor >= previous.overhangFactor)
      assertTrue("groove monotonic $step", current.grooveFactor >= previous.grooveFactor)
      assertTrue("shadow monotonic $step", current.shadowFactor >= previous.shadowFactor)
      previous = current
    }

    // Staggering: volume exists before the camera leaves frontal, the groove
    // and shadow are finishing details, not present in the first instants.
    val early = resolveBookStage3dFormationFactors(0.05f)
    assertTrue(early.thicknessFactor > 0f)
    assertEquals(0f, early.poseFactor, 0f)
    assertEquals(0f, early.grooveFactor, 0f)
    assertEquals(0f, early.shadowFactor, 0f)
  }

  @Test
  fun poseInterpolatesFrontalToTargetByShortestYawPath() {
    val target = BookStage3dPose(yawDeg = -28f, pitchDeg = 15f)
    assertEquals(BookStage3dPose(0f, 0f), resolveBookStageFormationPose(target, 0f))
    assertEquals(target, resolveBookStageFormationPose(target, 1f))

    val mid = resolveBookStageFormationPose(target, 0.5f)
    assertEquals(-14f, mid.yawDeg, 1e-4f)
    assertEquals(7.5f, mid.pitchDeg, 1e-4f)

    // 350 degrees is -10, not +350 of travel.
    val wrapped = resolveBookStageFormationPose(BookStage3dPose(350f, -20f), 0.5f)
    assertEquals(-5f, wrapped.yawDeg, 1e-4f)
    assertEquals(-10f, wrapped.pitchDeg, 1e-4f)

    // Pitch stays inside the camera clamp at every factor.
    val clamped = resolveBookStageFormationPose(BookStage3dPose(40f, 90f), 0.5f)
    assertEquals(13f, clamped.pitchDeg, 1e-4f)
  }

  @Test
  fun zeroProgressIsGeometricallyFlatCover() {
    val flat = projection(0f)
    assertEquals(0f, flat.formationProgress, 0f)
    assertEquals(0f, flat.pose.normalizedYawDeg, 0f)
    assertEquals(0f, flat.pose.pitchDeg, 0f)
    assertEquals(0f, flat.thicknessPx, 0f)
    assertEquals(0f, flat.frontBoardThicknessPx, 0f)
    assertEquals(0f, flat.backBoardThicknessPx, 0f)
    assertEquals(0f, flat.overhangForePx, 0f)
    assertEquals(0f, flat.overhangVertPx, 0f)
    assertEquals(0f, flat.spineCrownDepthPx, 0f)
    assertEquals(0f, flat.pageBlockDepthPx, 0f)
    assertEquals(0f, flat.frontGrooveDepthPx, 0f)
    assertEquals(0f, flat.backGrooveDepthPx, 0f)
    assertEquals(0f, flat.shadow.opacityFactor, 0f)
    assertEquals(0f, flat.shadow.depthSpreadPx, 1e-4f)

    assertTrue(flat.frontFace.isVisible)
    assertFalse(flat.backFace.isVisible)
    assertFalse(flat.spineFace.isVisible)
    assertFalse(flat.foreEdgePagesFace.isVisible)
    assertFalse(flat.topEdgePagesFace.isVisible)
    assertFalse(flat.bottomEdgePagesFace.isVisible)
    assertFalse(flat.hasVisibleCurvedSpine)
    assertTrue(flat.frontGrooveSegments.none { it.isVisible })
    assertTrue(flat.backGrooveSegments.none { it.isVisible })
    listOf(flat.spineTopEndCap, flat.spineBottomEndCap).forEach { cap ->
      assertTrue(
        "no woven headband in flat state",
        cap.quads.none {
          it.isVisible && it.partKind == BookStageSpineEndCapPartKind.WOVEN_HEADBAND
        },
      )
    }

    // Silhouette is the cover rectangle itself, centered on the stage center.
    assertEquals(600f, flat.boundsRight - flat.boundsLeft, 1.5f)
    assertEquals(900f, flat.boundsBottom - flat.boundsTop, 1.5f)
    assertFinite(flat, "flat")
  }

  @Test
  fun fullProgressEqualsDefaultProductionProjectionExactly() {
    val byDefault =
      calculateBookStage3dProjection(
        widthPx = 600f,
        heightPx = 900f,
        thicknessPx = 72f,
        pose = BookStage3dPose(),
        centerX = 450f,
        centerY = 470f,
        boardOverhangPx = 7.2f,
        frontBoardTargetPx = 7.5f,
        backBoardTargetPx = 6.3f,
        shadowGapPx = 7.5f,
        spineRadiusPx = 24f,
        foreRadiusPx = 48f,
      )
    assertEquals(byDefault, projection(1f))
    assertEquals(1f, byDefault.formationProgress, 0f)
  }

  @Test
  fun intermediatePointsAreFiniteDeterministicAndMonotonic() {
    val points =
      listOf(0.01f, 0.05f, 0.10f, 0.20f, 0.35f, 0.50f, 0.65f, 0.80f, 0.95f, 0.99f)
    var previous: BookStage3dProjection? = null
    for (point in points) {
      val proj = projection(point)
      assertFinite(proj, "p=$point")
      assertEquals("deterministic p=$point", proj, projection(point))
      assertTrue("front visible p=$point", proj.frontFace.isVisible)
      val prev = previous
      if (prev != null) {
        assertTrue("thickness grows p=$point", proj.thicknessPx >= prev.thicknessPx)
        assertTrue("page depth grows p=$point", proj.pageBlockDepthPx >= prev.pageBlockDepthPx)
        assertTrue("overhang grows p=$point", proj.overhangForePx >= prev.overhangForePx)
        assertTrue("crown grows p=$point", proj.spineCrownDepthPx >= prev.spineCrownDepthPx)
        assertTrue(
          "groove deepens p=$point",
          proj.frontGrooveDepthPx >= prev.frontGrooveDepthPx,
        )
        assertTrue(
          "shadow arrives p=$point",
          proj.shadow.opacityFactor >= prev.shadow.opacityFactor,
        )
        // Yaw travels from frontal toward -28 (normalized 332): the signed
        // shortest delta magnitude grows monotonically.
        val yawDelta = ((proj.pose.normalizedYawDeg + 540f) % 360f) - 180f
        val prevYawDelta = ((prev.pose.normalizedYawDeg + 540f) % 360f) - 180f
        assertTrue("yaw travels p=$point", yawDelta <= prevYawDelta + 1e-4f)
        assertTrue("pitch travels p=$point", proj.pose.pitchDeg >= prev.pose.pitchDeg)
      }
      previous = proj
    }

    // Spine and pages are already born together at the first inspected
    // intermediate points, connected by the same projection.
    val early = projection(0.20f)
    assertTrue(early.thicknessPx > 0f)
    assertTrue(early.pageBlockDepthPx > 0f)
    assertTrue(early.spineCrownDepthPx > 0f)
  }

  @Test
  fun thinAndThickBooksFormWithoutDegenerateGeometry() {
    for (thickness in listOf(14f, 36f, 72f, 150f)) {
      var previousThickness = -1f
      for (step in 0..20) {
        val proj = projection(step / 20f, thicknessPx = thickness)
        assertFinite(proj, "thickness=$thickness step=$step")
        assertTrue(proj.thicknessPx >= previousThickness)
        previousThickness = proj.thicknessPx
      }
      assertEquals(thickness, projection(1f, thicknessPx = thickness).thicknessPx, 1e-4f)
      assertEquals(0f, projection(0f, thicknessPx = thickness).thicknessPx, 0f)
    }
  }

  @Test
  fun spineLabelCompressionRatioIsExactMonotonicAndSafe() {
    assertEquals(0f, resolveSpineLabelCompressionRatio(0f, 80f), 0f)
    assertEquals(0.5f, resolveSpineLabelCompressionRatio(40f, 80f), 1e-6f)
    // Finished book: exactly 1, the production label, uncompressed.
    assertEquals(1f, resolveSpineLabelCompressionRatio(80f, 80f), 0f)
    assertEquals(1f, resolveSpineLabelCompressionRatio(96f, 80f), 0f)
    // Invalid input never hides or distorts the production label.
    assertEquals(1f, resolveSpineLabelCompressionRatio(Float.NaN, 80f), 0f)
    assertEquals(1f, resolveSpineLabelCompressionRatio(40f, Float.NaN), 0f)
    assertEquals(1f, resolveSpineLabelCompressionRatio(40f, 0f), 0f)
    assertEquals(1f, resolveSpineLabelCompressionRatio(40f, -8f), 0f)

    var previous = -1f
    for (step in 0..100) {
      val ratio = resolveSpineLabelCompressionRatio(step * 0.8f, 80f)
      assertTrue("ratio monotonic step=$step", ratio >= previous)
      assertTrue("ratio bounded step=$step", ratio in 0f..1f)
      previous = ratio
    }
  }

  @Test
  fun finalSpineArcIsConstantAndCompressionDecompressesToOne() {
    // Thin, regular and thick finished spines alike: the label's final-arc
    // space never moves during formation (stable bitmap cache, no churn),
    // the formed arc never exceeds it, and compression rises monotonically
    // to exactly 1, in both directions of travel.
    for (thickness in listOf(14f, 36f, 72f, 150f, 300f)) {
      val full = projection(1f, thicknessPx = thickness)
      assertEquals(
        "final arc equals formed arc at 1, thickness=$thickness",
        full.spineArcLengthPx,
        full.spineArcLengthFinalPx,
        0f,
      )
      assertTrue(full.spineArcLengthFinalPx > 0f)

      var previousRatio = -1f
      for (step in 0..100) {
        val proj = projection(step / 100f, thicknessPx = thickness)
        assertEquals(
          "final arc constant thickness=$thickness step=$step",
          full.spineArcLengthFinalPx,
          proj.spineArcLengthFinalPx,
          1e-3f,
        )
        assertTrue(
          "formed arc within final thickness=$thickness step=$step",
          proj.spineArcLengthPx <= proj.spineArcLengthFinalPx + 1e-3f,
        )
        val ratio =
          resolveSpineLabelCompressionRatio(proj.spineArcLengthPx, proj.spineArcLengthFinalPx)
        assertTrue("compression monotonic thickness=$thickness step=$step", ratio >= previousRatio)
        previousRatio = ratio
      }
      assertEquals(
        "compression exactly 1 at full formation, thickness=$thickness",
        1f,
        previousRatio,
        0f,
      )

      // Mid-formation the label is genuinely compressed, not absent and not
      // already final: the text rides the young spine at roughly half width.
      val mid = projection(0.5f, thicknessPx = thickness)
      val midRatio =
        resolveSpineLabelCompressionRatio(mid.spineArcLengthPx, mid.spineArcLengthFinalPx)
      assertTrue("mid ratio compressed thickness=$thickness ratio=$midRatio", midRatio in 0.3f..0.75f)
    }
  }

  @Test
  fun orbitingTargetPoseIsScaledByFormation() {
    val target = BookStage3dPose(yawDeg = 90f, pitchDeg = -20f)
    val flat = projection(0f, pose = target)
    assertEquals(0f, flat.pose.normalizedYawDeg, 0f)
    assertEquals(0f, flat.pose.pitchDeg, 0f)

    val mid = projection(0.5f, pose = target)
    val poseFactor = resolveBookStage3dFormationFactors(0.5f).poseFactor
    assertEquals(90f * poseFactor, mid.pose.normalizedYawDeg, 1e-3f)
    assertEquals(-20f * poseFactor, mid.pose.pitchDeg, 1e-3f)

    val full = projection(1f, pose = target)
    assertEquals(90f, full.pose.normalizedYawDeg, 1e-4f)
    assertEquals(-20f, full.pose.pitchDeg, 1e-4f)
  }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class BookStage3dFormationRenderTest {

  @get:Rule val composeTestRule = createComposeRule()

  private lateinit var context: Context

  @Before
  fun setup() {
    context = ApplicationProvider.getApplicationContext()
    Coil.setImageLoader(
      ImageLoader.Builder(context)
        .allowHardware(false)
        .dispatcher(Dispatchers.Unconfined)
        .build()
    )
  }

  @After
  fun tearDown() {
    Coil.reset()
  }

  private fun capture(view: View, bounds: Rect): Bitmap {
    lateinit var cropped: Bitmap
    composeTestRule.runOnIdle {
      val w = view.width.coerceAtLeast(1)
      val h = view.height.coerceAtLeast(1)
      val full = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
      val canvas = android.graphics.Canvas(full)
      view.draw(canvas)
      val left = bounds.left.toInt().coerceIn(0, w - 1)
      val top = bounds.top.toInt().coerceIn(0, h - 1)
      val cropW = bounds.width.toInt().coerceIn(1, w - left)
      val cropH = bounds.height.toInt().coerceIn(1, h - top)
      cropped = Bitmap.createBitmap(full, left, top, cropW, cropH)
      full.recycle()
    }
    return cropped
  }

  private fun diffPixels(a: Bitmap, b: Bitmap): Int {
    assertEquals(a.width, b.width)
    assertEquals(a.height, b.height)
    var diff = 0
    for (y in 0 until a.height) {
      for (x in 0 until a.width) {
        if (a.getPixel(x, y) != b.getPixel(x, y)) diff++
      }
    }
    return diff
  }

  @Test
  fun renderedFormationStatesDifferAndFullEqualsDefault() {
    var formation by mutableStateOf(0f)
    var useDefault by mutableStateOf(false)
    var theme by mutableStateOf(AppThemeMode.PAPER)
    lateinit var hostView: View
    var stageBounds = Rect.Zero
    val coverUri = "android.resource://${context.packageName}/${R.drawable.img_dev_lab_photo_cover}"

    composeTestRule.setContent {
      hostView = LocalView.current
      DipeLibrisTheme(themeMode = theme, userReduceMotion = true) {
        Box(
          modifier =
            Modifier.size(420.dp)
              .background(MaterialTheme.colorScheme.background)
              .onGloballyPositioned { stageBounds = it.boundsInRoot() }
        ) {
          if (useDefault) {
            CinematicBook3dStage(
              title = "O Mapa das Sombras",
              author = "Helena Vasconcelos",
              coverUri = coverUri,
              publisherText = "Editora Horizonte",
              publicationYear = 2021,
              totalPages = 384,
              coverWidthDp = 200.dp,
              backArtworkKey = "dev_lab_photo_sample",
              modifier = Modifier.fillMaxSize(),
            )
          } else {
            CinematicBook3dStage(
              title = "O Mapa das Sombras",
              author = "Helena Vasconcelos",
              coverUri = coverUri,
              publisherText = "Editora Horizonte",
              publicationYear = 2021,
              totalPages = 384,
              coverWidthDp = 200.dp,
              backArtworkKey = "dev_lab_photo_sample",
              formationProgress = formation,
              modifier = Modifier.fillMaxSize(),
            )
          }
        }
      }
    }
    composeTestRule.waitForIdle()

    val flat = capture(hostView, stageBounds)
    formation = 0.5f
    composeTestRule.waitForIdle()
    val mid = capture(hostView, stageBounds)
    formation = 1f
    composeTestRule.waitForIdle()
    val full = capture(hostView, stageBounds)
    useDefault = true
    composeTestRule.waitForIdle()
    val byDefault = capture(hostView, stageBounds)

    assertTrue("flat vs mid must differ", diffPixels(flat, mid) > 1_000)
    assertTrue("mid vs full must differ", diffPixels(mid, full) > 1_000)
    assertTrue("flat vs full must differ", diffPixels(flat, full) > 1_000)
    assertEquals("formation 1 must render exactly like the default Stage", 0, diffPixels(full, byDefault))

    // Same formation in the other themes renders and differs from Paper
    // (backdrop/materials), without crashing the renderer.
    useDefault = false
    formation = 0.5f
    theme = AppThemeMode.SEPIA
    composeTestRule.waitForIdle()
    val sepiaMid = capture(hostView, stageBounds)
    theme = AppThemeMode.INK
    composeTestRule.waitForIdle()
    val inkMid = capture(hostView, stageBounds)
    assertTrue(diffPixels(mid, sepiaMid) > 100)
    assertTrue(diffPixels(sepiaMid, inkMid) > 100)

    listOf(flat, mid, full, byDefault, sepiaMid, inkMid).forEach { it.recycle() }
  }

  @Test
  fun spineTextIsPresentCompressedThroughIntermediateFormation() {
    // Regression for the fragmented spine: title/author used to be measured
    // at final thickness, clipped by the half-formed label bitmap and gated
    // out entirely around 50%. Now the label is rasterized in final-arc
    // space and compressed onto the forming spine, so its ink must be
    // present at every intermediate state, in every theme, thin or thick.
    var formation by mutableStateOf(0.5f)
    var theme by mutableStateOf(AppThemeMode.PAPER)
    var pages by mutableStateOf(384)
    var withText by mutableStateOf(true)
    lateinit var hostView: View
    var stageBounds = Rect.Zero
    val coverUri = "android.resource://${context.packageName}/${R.drawable.img_dev_lab_photo_cover}"

    composeTestRule.setContent {
      hostView = LocalView.current
      DipeLibrisTheme(themeMode = theme, userReduceMotion = true) {
        Box(
          modifier =
            Modifier.size(420.dp)
              .background(MaterialTheme.colorScheme.background)
              .onGloballyPositioned { stageBounds = it.boundsInRoot() }
        ) {
          CinematicBook3dStage(
            title =
              if (withText) {
                "O Mapa das Sombras e das Marés Perdidas do Atlântico Sul"
              } else {
                ""
              },
            author = if (withText) "Helena Vasconcelos Albuquerque" else "",
            coverUri = coverUri,
            publisherText = "Editora Horizonte",
            publicationYear = 2021,
            totalPages = pages,
            coverWidthDp = 200.dp,
            backArtworkKey = "dev_lab_photo_sample",
            formationProgress = formation,
            modifier = Modifier.fillMaxSize(),
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    fun spineInkDiff(contextLabel: String): Int {
      withText = true
      composeTestRule.waitForIdle()
      val text = capture(hostView, stageBounds)
      withText = false
      composeTestRule.waitForIdle()
      val blank = capture(hostView, stageBounds)
      val diff = diffPixels(text, blank)
      text.recycle()
      blank.recycle()
      assertTrue(
        "spine title/author ink must be present (compressed, not clipped/gated) at $contextLabel, diff=$diff",
        diff > 30,
      )
      return diff
    }

    for (progress in listOf(0.5f, 0.65f, 0.8f, 1f)) {
      formation = progress
      spineInkDiff("progress=$progress PAPER pages=384")
    }
    // Inverse travel passes through the same states with the same ink.
    formation = 0.65f
    spineInkDiff("inverse progress=0.65 PAPER pages=384")

    formation = 0.65f
    theme = AppThemeMode.SEPIA
    spineInkDiff("progress=0.65 SEPIA pages=384")
    theme = AppThemeMode.INK
    spineInkDiff("progress=0.65 INK pages=384")

    theme = AppThemeMode.PAPER
    pages = 96
    spineInkDiff("progress=0.65 PAPER thin pages=96")
    pages = 1100
    spineInkDiff("progress=0.65 PAPER thick pages=1100")
  }
}
