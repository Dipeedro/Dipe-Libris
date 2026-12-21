package com.example.core.designsystem.components

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Color as AndroidColor
import android.graphics.Matrix
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import android.graphics.Shader
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

internal enum class RibbonQuadRole(val layerOrder: Int) {
  TOP_LEAD_SIDE(0),
  TOP_LEAD_TOP(1),
  INNER(2),
  SIDE_LEFT(3),
  SIDE_RIGHT(4),
  TIP_END(5),
  OUTER(6),
}

/**
 * Reusable zero-allocation geometry and draw buffers for the procedural 3D silk/grosgrain ribbon.
 * Owned by [StageDrawScratch] so 60-144 Hz rotation allocates nothing per frame.
 */
internal class StageRibbonQuadScratch {
  // Unified continuous 3D centerline + rotation-minimizing Bishop frame (0 = under headband, last = tip)
  var stationCount: Int = 0
  var turnStartIdx: Int = 0
  var archStartIdx: Int = 0
  var rimMidIdx: Int = 0
  var drapeStartIdx: Int = 0
  val stX = FloatArray(MAX_STATIONS)
  val stY = FloatArray(MAX_STATIONS)
  val stZ = FloatArray(MAX_STATIONS)
  val stTx = FloatArray(MAX_STATIONS)
  val stTy = FloatArray(MAX_STATIONS)
  val stTz = FloatArray(MAX_STATIONS)
  val stNx = FloatArray(MAX_STATIONS)
  val stNy = FloatArray(MAX_STATIONS)
  val stNz = FloatArray(MAX_STATIONS)
  val stWx = FloatArray(MAX_STATIONS)
  val stWy = FloatArray(MAX_STATIONS)
  val stWz = FloatArray(MAX_STATIONS)
  val stHalfW = FloatArray(MAX_STATIONS)
  val stLift = FloatArray(MAX_STATIONS)
  val stS = FloatArray(MAX_STATIONS)

  // Exterior quad pool (board rim wrap + long S-drape + diagonal textile tip)
  var extCount: Int = 0
  val extP0x = FloatArray(MAX_EXT_QUADS)
  val extP0y = FloatArray(MAX_EXT_QUADS)
  val extP1x = FloatArray(MAX_EXT_QUADS)
  val extP1y = FloatArray(MAX_EXT_QUADS)
  val extP2x = FloatArray(MAX_EXT_QUADS)
  val extP2y = FloatArray(MAX_EXT_QUADS)
  val extP3x = FloatArray(MAX_EXT_QUADS)
  val extP3y = FloatArray(MAX_EXT_QUADS)
  val extNx = FloatArray(MAX_EXT_QUADS)
  val extNy = FloatArray(MAX_EXT_QUADS)
  val extNz = FloatArray(MAX_EXT_QUADS)
  val extDepthZ = FloatArray(MAX_EXT_QUADS)
  val extRole = IntArray(MAX_EXT_QUADS)
  val extShadeBias = FloatArray(MAX_EXT_QUADS)
  val extS = FloatArray(MAX_EXT_QUADS)
  val extIsVisible = BooleanArray(MAX_EXT_QUADS)
  val extOrder = IntArray(MAX_EXT_QUADS)

  // Interior top-of-pages silk lead quad pool (originates tucked behind/under woven headband)
  var leadCount: Int = 0
  val leadP0x = FloatArray(MAX_LEAD_QUADS)
  val leadP0y = FloatArray(MAX_LEAD_QUADS)
  val leadP1x = FloatArray(MAX_LEAD_QUADS)
  val leadP1y = FloatArray(MAX_LEAD_QUADS)
  val leadP2x = FloatArray(MAX_LEAD_QUADS)
  val leadP2y = FloatArray(MAX_LEAD_QUADS)
  val leadP3x = FloatArray(MAX_LEAD_QUADS)
  val leadP3y = FloatArray(MAX_LEAD_QUADS)
  val leadNx = FloatArray(MAX_LEAD_QUADS)
  val leadNy = FloatArray(MAX_LEAD_QUADS)
  val leadNz = FloatArray(MAX_LEAD_QUADS)
  val leadDepthZ = FloatArray(MAX_LEAD_QUADS)
  val leadRole = IntArray(MAX_LEAD_QUADS)
  val leadIsVisible = BooleanArray(MAX_LEAD_QUADS)
  val leadOrder = IntArray(MAX_LEAD_QUADS)

  // Contact shadow polyline in front cover local 2D space (traces the exact S-curve & diagonal tip)
  var shadowPointCount: Int = 0
  val shadowLeftX = FloatArray(MAX_STATIONS)
  val shadowLeftY = FloatArray(MAX_STATIONS)
  val shadowRightX = FloatArray(MAX_STATIONS)
  val shadowRightY = FloatArray(MAX_STATIONS)
  val shadowLift = FloatArray(MAX_STATIONS)

  // Continuous perspective-locked selvage lines along outer face
  var extSelvageCount: Int = 0
  val selLeft0x = FloatArray(MAX_EXT_QUADS)
  val selLeft0y = FloatArray(MAX_EXT_QUADS)
  val selLeft1x = FloatArray(MAX_EXT_QUADS)
  val selLeft1y = FloatArray(MAX_EXT_QUADS)
  val selRight0x = FloatArray(MAX_EXT_QUADS)
  val selRight0y = FloatArray(MAX_EXT_QUADS)
  val selRight1x = FloatArray(MAX_EXT_QUADS)
  val selRight1y = FloatArray(MAX_EXT_QUADS)

  var ribbonWidthPx: Float = 0f
  var ribbonThicknessPx: Float = 0f
  var dropLengthPx: Float = 0f
  var swaySpanPx: Float = 0f
  var biasCutPx: Float = 0f
  var anchorHandoffGapPx: Float = 0f
  var anchorRootXLocal: Float = 0f
  var headbandInnerFootXLocal: Float = 0f
  var maxCornerCrestProtrusionPx: Float = 0f
  var maxDrapeLiftPx: Float = 0f
  var tipLiftPx: Float = 0f
  var maxTangentTurnRad: Float = 0f
  var maxWidthTurnRad: Float = 0f
  var minNormalContinuityDot: Float = 1f
  var leadSelfIntersectionCount: Int = 0
  var extSelfIntersectionCount: Int = 0
  var topLeadBowSpanZPx: Float = 0f
  var topLeadMaxYLoftPx: Float = 0f
  var rimAngleDegForShader: Float = 0f
  var anchorOriginX: Float = 0f
  var anchorOriginY: Float = 0f
  var leadAngleDegForShader: Float = 0f
  var leadOriginX: Float = 0f
  var leadOriginY: Float = 0f

  val paint =
    AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
      style = AndroidPaint.Style.FILL_AND_STROKE
      strokeWidth = 0.20f
      strokeJoin = AndroidPaint.Join.ROUND
    }
  val texturePaint =
    AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.FILTER_BITMAP_FLAG).apply {
      style = AndroidPaint.Style.FILL
      isDither = true
    }
  val selvagePaint =
    AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
      style = AndroidPaint.Style.STROKE
      strokeWidth = 0.50f
      strokeCap = AndroidPaint.Cap.ROUND
      strokeJoin = AndroidPaint.Join.ROUND
    }
  val shadowPaint =
    AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
      style = AndroidPaint.Style.FILL
    }
  val path = AndroidPath()
  val overlayPath = AndroidPath()
  val shadowPath = AndroidPath()
  val shaderMatrix = Matrix()

  fun reset() {
    stationCount = 0
    turnStartIdx = 0
    archStartIdx = 0
    rimMidIdx = 0
    drapeStartIdx = 0
    extCount = 0
    leadCount = 0
    shadowPointCount = 0
    extSelvageCount = 0
    anchorHandoffGapPx = 0f
    maxCornerCrestProtrusionPx = 0f
    maxDrapeLiftPx = 0f
    tipLiftPx = 0f
    maxTangentTurnRad = 0f
    maxWidthTurnRad = 0f
    minNormalContinuityDot = 1f
    leadSelfIntersectionCount = 0
    extSelfIntersectionCount = 0
    topLeadBowSpanZPx = 0f
    topLeadMaxYLoftPx = 0f
  }

  companion object {
    const val MAX_STATIONS = 96
    const val MAX_EXT_QUADS = 300
    const val MAX_LEAD_QUADS = 140
  }
}

/**
 * Verifiable mathematical continuity and physical-bounds metrics for the 3D silk/grosgrain ribbon.
 */
@Immutable
internal data class StageRibbonMetrics(
  val ribbonWidthPx: Float,
  val ribbonThicknessPx: Float,
  val dropLengthPx: Float,
  val dropToCoverHeightRatio: Float,
  val swaySpanPx: Float,
  val biasCutPx: Float,
  val stationCount: Int,
  val exteriorQuadCount: Int,
  val interiorLeadQuadCount: Int,
  val visibleExteriorQuadCount: Int,
  val visibleLeadQuadCount: Int,
  val invertedVisibleQuadCount: Int,
  val minOuterWidthPx: Float,
  val maxOuterWidthPx: Float,
  val minMeasuredThicknessPx: Float,
  val maxMeasuredThicknessPx: Float,
  val anchorLeadGapPx: Float,
  val anchorTuckedBehindHeadband: Boolean,
  val maxCornerCrestProtrusionPx: Float,
  val maxDrapeLiftPx: Float,
  val tipLiftPx: Float,
  val maxTangentTurnRad: Float,
  val maxWidthTurnRad: Float,
  val minNormalContinuityDot: Float,
  val leadSelfIntersectionCount: Int,
  val extSelfIntersectionCount: Int,
  val topLeadBowSpanZPx: Float,
  val topLeadMaxYLoftPx: Float,
  val hasNonFiniteCoordinate: Boolean,
  val exteriorDrawsAfterOuterShell: Boolean,
)

/**
 * Procedural 3D silk/grosgrain bookmark ribbon with a Natural Fabric Drape silhouette and
 * continuous rotation-minimizing (Bishop) framing.
 *
 * Traces one continuous parametric centerline in local book coordinates:
 * 1. Rooted discreetly behind and below the woven headband inside the binding pocket.
 * 2. Emerging gently across the front third of the top page cut with subtle organic bow & loft
 *    (keeping the mid page block clear for gradient readability).
 * 3. Executing a pinch-free elliptical turn on the open top pages (`R_min > halfLeadW`) so width
 *    aligns with the X-axis *before* reaching the front board lip.
 * 4. Wrapping smoothly and tightly over the real front board thickness & rounded corner edge with
 *    zero twist (`W = (-1, 0, 0)` identically across the rim wrap).
 * 5. Draping 20-25% down the upper-right front cover in an organic S-curve kissing the cloth
 *    (minimal anti-z-fighting separation), finished with a subtle diagonal textile bias cut.
 *
 * Preserves R2.7-B3.1 adaptive ribbon colors and original photo-cover `#B34436` untouched.
 */
internal object BookStage3dRibbonGeometry {
  private const val LEAD_GLIDE_STEPS = 14
  private const val LEAD_TURN_STEPS = 14
  private const val ARCH_STEPS = 20
  private const val DRAPE_STEPS = 24
  private const val GROSGRAIN_TILE_SIZE = 64

  // Studio key light direction from BookStage3dLighting (-X, -Y, -Z)
  private const val SHADOW_SHIFT_X_PER_LIFT = 0.56f
  private const val SHADOW_SHIFT_Y_PER_LIFT = 0.68f

  // Zero-mean cached fine grosgrain/silk weave texture (transverse ribs + delicate satin warp)
  private val grosgrainWeaveShader: BitmapShader? by lazy {
    runCatching {
      val s = GROSGRAIN_TILE_SIZE
      val pixels = IntArray(s * s)
      for (y in 0 until s) {
        val ribPhase = (y.toFloat() / s.toFloat()) * 2f * PI.toFloat() * 16f
        val rib = sin(ribPhase) * 0.62f + sin(ribPhase * 2f) * 0.08f
        for (x in 0 until s) {
          val warpPhase = (x.toFloat() / s.toFloat()) * 2f * PI.toFloat() * 32f
          val warp = sin(warpPhase + (y and 1) * 1.15f) * 0.24f
          var h = (x * 0x1B873593) xor (y * 0x85EBCA6B.toInt())
          h = h xor (h ushr 13)
          h *= 0xC2B2AE35.toInt()
          val grain = (((h ushr 24) and 0xFF) / 127.5f - 1f) * 0.22f
          val v = (rib + warp + grain).coerceIn(-1f, 1f)
          if (v >= 0f) {
            val a = (v * 20f).roundToInt().coerceIn(0, 20)
            pixels[y * s + x] = AndroidColor.argb(a, 255, 251, 243)
          } else {
            val a = (-v * 18f).roundToInt().coerceIn(0, 18)
            pixels[y * s + x] = AndroidColor.argb(a, 24, 18, 14)
          }
        }
      }
      val bmp = Bitmap.createBitmap(pixels, s, s, Bitmap.Config.ARGB_8888)
      BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }.getOrNull()
  }

  internal data class RibbonDimensionSpec(
    val isTiny: Boolean,
    val widthPx: Float,
    val thicknessPx: Float,
    val dropHeightPx: Float,
    val swayAmpPx: Float,
    val biasCutPx: Float,
    val dropCenterLocalX: Float,
  )

  fun computeSpecs(
    projection: BookStage3dProjection,
    densityScale: Float,
    endInsetDp: Float = 13.5f,
  ): RibbonDimensionSpec {
    val safeDensity = densityScale.coerceAtLeast(0.5f)
    val coverW = projection.widthPx
    val coverH = projection.heightPx
    val isTiny = coverW < 92f * safeDensity

    val widthPx = ((if (isTiny) 4.6f else 7.4f) * safeDensity).coerceAtMost(coverW * 0.062f)
    // Ultra-thin textile profile (~0.4 mm physical silk ribbon at hardcover scale)
    val thicknessPx =
      ((if (isTiny) 0.22f else 0.28f) * safeDensity)
        .coerceIn(0.18f * safeDensity, 0.38f * safeDensity)
    // Long editorial drape reaching ~22.5% of the front cover height (inside 20-25% range)
    val dropHeightPx = (coverH * 0.225f).coerceIn(widthPx * 3.8f, coverH * 0.25f)
    val swayAmpPx = (if (isTiny) 1.0f else 2.0f) * safeDensity
    val biasCutPx = (if (isTiny) 1.5f else 2.5f) * safeDensity
    val endInsetPx = ((if (isTiny) 5.5f else endInsetDp) * safeDensity).coerceIn(widthPx * 0.55f, coverW * 0.25f)
    val rightCoverX = coverW - endInsetPx
    val dropCenterLocalX = (rightCoverX - widthPx * 0.5f) - coverW * 0.5f

    return RibbonDimensionSpec(
      isTiny = isTiny,
      widthPx = widthPx,
      thicknessPx = thicknessPx,
      dropHeightPx = dropHeightPx,
      swayAmpPx = swayAmpPx,
      biasCutPx = biasCutPx,
      dropCenterLocalX = dropCenterLocalX,
    )
  }

  private fun boardTopRimYAt(localX: Float, halfW: Float, halfH: Float, foreRadiusPx: Float): Float {
    val curveStartX = halfW - foreRadiusPx
    if (foreRadiusPx <= 0.25f || localX <= curveStartX) return -halfH
    val dx = (localX - curveStartX).coerceIn(0f, foreRadiusPx)
    return -halfH + foreRadiusPx - sqrt((foreRadiusPx * foreRadiusPx - dx * dx).coerceAtLeast(0f))
  }

  fun populate(
    projection: BookStage3dProjection,
    densityScale: Float,
    scratch: StageRibbonQuadScratch,
    endInsetDp: Float = 13.5f,
  ) {
    scratch.reset()
    val spec = computeSpecs(projection, densityScale, endInsetDp)
    val safeDensity = densityScale.coerceAtLeast(0.5f)
    val halfW = projection.widthPx * 0.5f
    val halfH = projection.heightPx * 0.5f
    val halfD = projection.thicknessPx * 0.5f
    val zFrontOuter = -halfD
    val zFrontInner = -halfD + projection.frontBoardThicknessPx
    val zBackInner = +halfD - projection.backBoardThicknessPx
    val pageLeftX = -halfW + projection.spineInsetPx
    val pageTopY = -halfH + projection.overhangVertPx
    val pageBlockDepth = (zBackInner - zFrontInner).coerceAtLeast(1f)
    val foreRadiusPx = projection.foreRadiusPx

    val rW = spec.widthPx
    val halfRW = rW * 0.5f
    val rT = spec.thicknessPx
    val halfT = rT * 0.5f
    val dropCenterX = spec.dropCenterLocalX
    val maxFrontX = halfW - halfRW - 1.2f * safeDensity

    scratch.ribbonWidthPx = rW
    scratch.ribbonThicknessPx = rT
    scratch.dropLengthPx = spec.dropHeightPx
    scratch.biasCutPx = spec.biasCutPx

    // Exact projection origin & trig matching BookStage3dProjection.kt
    val yawRad = projection.pose.normalizedYawDeg * (PI / 180.0)
    val pitchRad = projection.pose.clampedPitchDeg * (PI / 180.0)
    val cosY = cos(yawRad).toFloat()
    val sinY = sin(yawRad).toFloat()
    val cosP = cos(pitchRad).toFloat()
    val sinP = sin(pitchRad).toFloat()
    val safeCamZ = projection.cameraDistPx.coerceAtLeast(1f)

    val v0w = projection.outerVertices3d[0]
    val v0s = projection.outerVertices2d[0]
    val denom0 = (safeCamZ + v0w.z).coerceAtLeast(safeCamZ * 0.25f)
    val scale0 = safeCamZ / denom0
    val stageCenterX = v0s.x - v0w.x * scale0
    val stageCenterY = v0s.y - v0w.y * scale0

    fun worldX(lx: Float, ly: Float, lz: Float): Float = lx * cosY + lz * sinY
    fun worldY(lx: Float, ly: Float, lz: Float): Float {
      val z1 = -lx * sinY + lz * cosY
      return ly * cosP - z1 * sinP
    }
    fun worldZ(lx: Float, ly: Float, lz: Float): Float {
      val z1 = -lx * sinY + lz * cosY
      return ly * sinP + z1 * cosP
    }
    fun screenX(wx: Float, wz: Float): Float {
      val denom = (safeCamZ + wz).coerceAtLeast(safeCamZ * 0.25f)
      return stageCenterX + wx * (safeCamZ / denom)
    }
    fun screenY(wy: Float, wz: Float): Float {
      val denom = (safeCamZ + wz).coerceAtLeast(safeCamZ * 0.25f)
      return stageCenterY + wy * (safeCamZ / denom)
    }

    // 1. Exact woven headband inner foot coordinates matching BookStage3dProjection.kt
    val rimEdgeX = -halfW + projection.spineRadiusPx
    val pageCornerCx = pageLeftX + projection.pageSpineRadiusX
    val throatEdgeX = max(rimEdgeX, pageCornerCx)
    val cordWidthMax =
      (projection.overhangVertPx * 1.72f + projection.thicknessPx * 0.036f).coerceIn(
        2.0f,
        min(projection.overhangVertPx * 2.65f, max(3.0f, projection.pageBlockWidthPx * 0.064f)),
      )
    val headbandInnerFootX = (throatEdgeX + cordWidthMax).coerceAtMost(dropCenterX - 8f * safeDensity)
    // Root tucked deeply behind/under the woven headband inside the binding pocket
    val xLeadRoot = (throatEdgeX + cordWidthMax * 0.42f).coerceAtMost(headbandInnerFootX - 0.5f * safeDensity)
    scratch.anchorRootXLocal = xLeadRoot
    scratch.headbandInnerFootXLocal = headbandInnerFootX

    // Constrain top-of-pages lead width cleanly on thin books so inner turn radius stays strictly positive
    val leadMaxW = min(rW * 0.86f, pageBlockDepth * 0.34f).coerceAtLeast(min(rW, 1.3f * safeDensity))
    val halfLeadW = leadMaxW * 0.5f

    // Tight physical clearances: silk hugs the board rim and rests directly on the cover cloth
    val restClear = (0.055f * safeDensity).coerceAtLeast(rT * 0.18f)
    val rimClear = (0.050f * safeDensity).coerceAtLeast(rT * 0.17f)
    val tipRestClear = (0.040f * safeDensity).coerceAtLeast(rT * 0.14f)
    val boardTopRimAtDrop = boardTopRimYAt(dropCenterX, halfW, halfH, foreRadiusPx)
    val yRimPlane = boardTopRimAtDrop - rimClear - halfT

    // Smooth pinch-free top turn arc on open top pages (R_min = rx^2/rz > halfLeadW)
    val zRimEntry = zFrontInner + (0.20f * safeDensity)
    val maxSafeZForCenterTest = -halfLeadW - 0.85f * safeDensity
    val zTurnDesired =
      if (zRimEntry < maxSafeZForCenterTest) {
        val room = (maxSafeZForCenterTest - zRimEntry).coerceAtLeast(0.5f)
        zRimEntry + min(pageBlockDepth * 0.34f, min(room, max(halfLeadW * 1.48f, 5.4f * safeDensity)))
      } else {
        zRimEntry + min(pageBlockDepth * 0.36f, halfLeadW * 1.45f)
      }
    val rzTurn = (zTurnDesired - zRimEntry).coerceAtLeast(halfLeadW * 1.18f)
    val maxBackAllowed = zBackInner - halfLeadW - 0.16f * safeDensity
    val actualRzTurn =
      if (zRimEntry + rzTurn > maxBackAllowed) {
        (maxBackAllowed - zRimEntry).coerceAtLeast(0.6f * safeDensity)
      } else {
        rzTurn
      }
    // Slight ellipse with rx <= actualRzTurn keeps minimum curvature radius rx^2 / actualRzTurn > halfLeadW
    val rxTurn = min(actualRzTurn * 0.96f, (dropCenterX - headbandInnerFootX - 3.0f * safeDensity).coerceAtLeast(0.8f * safeDensity))
    val xTurnStart = dropCenterX - rxTurn
    val zTurnStart = zRimEntry + actualRzTurn

    // Stage 1a: Relaxed silk glide across top cut of pages (emerges beneath headband, organic bow & loft)
    val leadBowAmpZ = min(0.52f * safeDensity, (maxBackAllowed - zTurnStart).coerceAtLeast(0f) * 0.65f)
    val leadLoftAmpY = min(0.22f * safeDensity, projection.overhangVertPx * 0.14f)
    val yRoot = pageTopY + 0.04f * safeDensity
    val yGlideEnd = pageTopY - (0.08f * safeDensity)

    var n = 0
    fun addStation(x: Float, y: Float, z: Float, halfW: Float, s: Float, lift: Float) {
      if (n >= StageRibbonQuadScratch.MAX_STATIONS) return
      scratch.stX[n] = x
      scratch.stY[n] = y
      scratch.stZ[n] = z
      scratch.stHalfW[n] = halfW
      scratch.stS[n] = s
      scratch.stLift[n] = lift
      n++
    }

    var minLeadZ = Float.MAX_VALUE
    var maxLeadZ = -Float.MAX_VALUE
    var maxLeadLoft = 0f

    for (i in 0 until LEAD_GLIDE_STEPS) {
      val t = i.toFloat() / LEAD_GLIDE_STEPS.toFloat()
      val x = xLeadRoot + (xTurnStart - xLeadRoot) * t
      // Soft S-curve breathing bow away from zFrontInner so it looks relaxed rather than a stiff rail
      val bow = sin(t * PI.toFloat()) * leadBowAmpZ * 0.72f - sin(t * 2f * PI.toFloat()) * leadBowAmpZ * 0.28f
      val z = zTurnStart + bow
      if (z < minLeadZ) minLeadZ = z
      if (z > maxLeadZ) maxLeadZ = z
      // Subtle emergence from underneath the headband rising gently onto relaxed wave along the cream cut
      val emerge = (t / 0.18f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
      val loft = sin(t * 1.15f * PI.toFloat()).coerceAtLeast(0f) * leadLoftAmpY * emerge
      if (loft > maxLeadLoft) maxLeadLoft = loft
      val y = (yRoot * (1f - emerge) + yGlideEnd * emerge) - loft
      addStation(x = x, y = y, z = z, halfW = halfLeadW, s = t * 0.28f, lift = loft)
    }
    scratch.topLeadBowSpanZPx = if (minLeadZ <= maxLeadZ) maxLeadZ - minLeadZ else 0f
    scratch.topLeadMaxYLoftPx = maxLeadLoft

    // Stage 1b: Smooth pinch-free quarter-ellipse turn on the open top page block (width aligns to -X)
    scratch.turnStartIdx = n
    val turnStartY = yGlideEnd
    for (i in 0 until LEAD_TURN_STEPS) {
      val t = i.toFloat() / LEAD_TURN_STEPS.toFloat()
      val alpha = t * (PI.toFloat() * 0.5f)
      val x = xTurnStart + rxTurn * sin(alpha)
      val z = zRimEntry + actualRzTurn * cos(alpha)
      // Gently rise from the recessed page block up to meet the top board rim cleanly above zFrontInner
      val rise = t * t * (3f - 2f * t)
      val y = turnStartY + (yRimPlane - turnStartY) * rise
      val hw = halfLeadW + (halfRW - halfLeadW) * (t * t)
      addStation(x = x, y = y, z = z, halfW = hw, s = 0.28f + t * 0.14f, lift = 0f)
    }

    // Stage 2: Smooth tight rounded wrap strictly in the YZ plane over the real front board thickness
    // W remains identically (-1, 0, 0) throughout — mathematically zero twist and zero corner pinch.
    scratch.archStartIdx = n
    val zFrontContact = zFrontOuter - restClear - halfT
    val yRimExit = boardTopRimAtDrop + min(spec.dropHeightPx * 0.05f, 2.2f * safeDensity)
    val boardSpanZ = (zRimEntry - zFrontContact).coerceAtLeast(rT * 2.5f)
    val outerFilletR = min(boardSpanZ * 0.42f, (yRimExit - yRimPlane).coerceAtLeast(rT * 1.4f))
    val flatEndZ = zFrontContact + outerFilletR
    val flatStartZ = zRimEntry
    val flatLen = (flatStartZ - flatEndZ).coerceAtLeast(0.05f)
    val arcLen = (PI.toFloat() * 0.5f) * outerFilletR
    val totalWrapLen = flatLen + arcLen

    for (i in 0 until ARCH_STEPS) {
      val t = i.toFloat() / ARCH_STEPS.toFloat()
      val d = t * totalWrapLen
      val y: Float
      val z: Float
      if (d <= flatLen) {
        val u = d / flatLen
        z = flatStartZ - u * flatLen
        // Micro-soft silk arch across the flat millboard rim (never spiking above board + rimClear + rT)
        val microCrown = sin(u * PI.toFloat()) * min(0.04f * safeDensity, rimClear * 0.7f)
        y = yRimPlane - microCrown
      } else {
        val u = ((d - flatLen) / arcLen).coerceIn(0f, 1f)
        val theta = u * (PI.toFloat() * 0.5f)
        z = flatEndZ - outerFilletR * sin(theta)
        y = yRimPlane + outerFilletR * (1f - cos(theta))
      }
      val innerLift = max(0f, zFrontOuter - (z + halfT))
      addStation(x = dropCenterX, y = y, z = z, halfW = halfRW, s = 0.42f + t * 0.14f, lift = innerLift)
      if (i == ARCH_STEPS / 2) scratch.rimMidIdx = n - 1
    }

    // Stage 3: Long organic S-curve drape resting closely on the front cover cloth (20-25% cover height)
    scratch.drapeStartIdx = n
    val yDrapeStart = yRimPlane + outerFilletR
    val yTipBase = -halfH + spec.dropHeightPx - spec.biasCutPx * 0.45f
    val gentleBillow = (0.055f * safeDensity).coerceAtLeast(rT * 0.16f)
    var minDrapeX = Float.MAX_VALUE
    var maxDrapeX = -Float.MAX_VALUE
    var maxDrapeInnerLift = 0f

    for (i in 0..DRAPE_STEPS) {
      val t = i.toFloat() / DRAPE_STEPS.toFloat()
      val y = yDrapeStart + (yTipBase - yDrapeStart) * t
      val eased = t * t * (3f - 2f * t)
      // Preserved approved S-curve silhouette: gentle drift left, graceful sweep right, soft settling tip
      val swayEnvelope = sin(t * PI.toFloat() * 0.85f).coerceAtLeast(0f) * 0.55f + 0.45f * t
      val swayX = -sin(t * 1.82f * PI.toFloat()) * spec.swayAmpPx * swayEnvelope
      val x = (dropCenterX + swayX).coerceIn(-halfW + halfRW + 2f * safeDensity, maxFrontX)
      if (x < minDrapeX) minDrapeX = x
      if (x > maxDrapeX) maxDrapeX = x
      // Ribbon rests right against the cloth (minimal anti-z-fighting separation, zero floating dark slot)
      val wave = sin(t * 1.65f * PI.toFloat())
      val innerLift =
        (restClear * (1f - eased) + tipRestClear * eased) +
          wave * wave * gentleBillow * (1f - 0.55f * t)
      if (innerLift > maxDrapeInnerLift) maxDrapeInnerLift = innerLift
      val zCenter = zFrontOuter - innerLift - halfT
      addStation(x = x, y = y, z = zCenter, halfW = halfRW, s = 0.56f + t * 0.44f, lift = innerLift)
    }
    scratch.stationCount = n
    scratch.swaySpanPx = if (minDrapeX <= maxDrapeX) maxDrapeX - minDrapeX else 0f
    scratch.maxDrapeLiftPx = maxDrapeInnerLift
    scratch.tipLiftPx = if (n > 0) scratch.stLift[n - 1] else 0f

    // Track crest protrusion above the real top rim at dropCenterX
    var maxProtrusion = 0f
    for (i in scratch.archStartIdx until min(n, scratch.drapeStartIdx + 1)) {
      val topOuterY = scratch.stY[i] - halfT
      val protrusion = boardTopRimAtDrop - topOuterY
      if (protrusion > maxProtrusion) maxProtrusion = protrusion
    }
    scratch.maxCornerCrestProtrusionPx = maxProtrusion

    // 2. Compute smooth unit tangents along the entire unified centerline
    for (i in 0 until n) {
      val prev = max(0, i - 1)
      val next = min(n - 1, i + 1)
      var tx = scratch.stX[next] - scratch.stX[prev]
      var ty = scratch.stY[next] - scratch.stY[prev]
      var tz = scratch.stZ[next] - scratch.stZ[prev]
      val tLen = sqrt(tx * tx + ty * ty + tz * tz).coerceAtLeast(1e-5f)
      scratch.stTx[i] = tx / tLen
      scratch.stTy[i] = ty / tLen
      scratch.stTz[i] = tz / tLen
    }

    // 3. Seed true rotation-minimizing parallel transport (Bishop frame) at the rim crest:
    //    W_seed = (-1, 0, 0) locks ribbon width strictly parallel to the front cover board.
    val seed = scratch.rimMidIdx.coerceIn(0, max(0, n - 1))
    run {
      val tx = scratch.stTx[seed]; val ty = scratch.stTy[seed]; val tz = scratch.stTz[seed]
      var wx = -1f; var wy = 0f; var wz = 0f
      val dWT = wx * tx + wy * ty + wz * tz
      wx -= tx * dWT; wy -= ty * dWT; wz -= tz * dWT
      val wLen = sqrt(wx * wx + wy * wy + wz * wz).coerceAtLeast(1e-5f)
      wx /= wLen; wy /= wLen; wz /= wLen
      // N = W x T -> (-1,0,0) x (0,0,-1) = (0,-1,0) UP; (-1,0,0) x (0,1,0) = (0,0,-1) FORWARD
      var nx = wy * tz - wz * ty
      var ny = wz * tx - wx * tz
      var nz = wx * ty - wy * tx
      val nLen = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
      nx /= nLen; ny /= nLen; nz /= nLen
      scratch.stWx[seed] = wx; scratch.stWy[seed] = wy; scratch.stWz[seed] = wz
      scratch.stNx[seed] = nx; scratch.stNy[seed] = ny; scratch.stNz[seed] = nz
    }

    fun transportFrame(fromIdx: Int, toIdx: Int) {
      val t0x = scratch.stTx[fromIdx]; val t0y = scratch.stTy[fromIdx]; val t0z = scratch.stTz[fromIdx]
      val t1x = scratch.stTx[toIdx]; val t1y = scratch.stTy[toIdx]; val t1z = scratch.stTz[toIdx]
      val n0x = scratch.stNx[fromIdx]; val n0y = scratch.stNy[fromIdx]; val n0z = scratch.stNz[fromIdx]
      val dotT = (t0x * t1x + t0y * t1y + t0z * t1z).coerceIn(-1f, 1f)
      var nx = n0x; var ny = n0y; var nz = n0z
      if (dotT < 0.999999f) {
        // Minimal-rotation Rodrigues transport carrying T0 -> T1
        var ax = t0y * t1z - t0z * t1y
        var ay = t0z * t1x - t0x * t1z
        var az = t0x * t1y - t0y * t1x
        val aLen = sqrt(ax * ax + ay * ay + az * az)
        if (aLen > 1e-6f) {
          ax /= aLen; ay /= aLen; az /= aLen
          val sinA = aLen.coerceIn(-1f, 1f)
          val cosA = dotT
          val oneMinusC = 1f - cosA
          val kDotN = ax * n0x + ay * n0y + az * n0z
          val cx = ay * n0z - az * n0y
          val cy = az * n0x - ax * n0z
          val cz = ax * n0y - ay * n0x
          nx = n0x * cosA + cx * sinA + ax * kDotN * oneMinusC
          ny = n0y * cosA + cy * sinA + ay * kDotN * oneMinusC
          nz = n0z * cosA + cz * sinA + az * kDotN * oneMinusC
        }
      }
      // Re-orthogonalize against T1
      val dNT = nx * t1x + ny * t1y + nz * t1z
      nx -= t1x * dNT; ny -= t1y * dNT; nz -= t1z * dNT
      val nLen = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
      nx /= nLen; ny /= nLen; nz /= nLen
      // W = T1 x N
      var wx = t1y * nz - t1z * ny
      var wy = t1z * nx - t1x * nz
      var wz = t1x * ny - t1y * nx
      val wLen = sqrt(wx * wx + wy * wy + wz * wz).coerceAtLeast(1e-5f)
      wx /= wLen; wy /= wLen; wz /= wLen
      // Guarantee continuous handedness
      val prevDotW = wx * scratch.stWx[fromIdx] + wy * scratch.stWy[fromIdx] + wz * scratch.stWz[fromIdx]
      if (prevDotW < 0f) {
        wx = -wx; wy = -wy; wz = -wz
      }
      scratch.stNx[toIdx] = nx; scratch.stNy[toIdx] = ny; scratch.stNz[toIdx] = nz
      scratch.stWx[toIdx] = wx; scratch.stWy[toIdx] = wy; scratch.stWz[toIdx] = wz
    }

    for (i in seed + 1 until n) transportFrame(i - 1, i)
    for (i in seed - 1 downTo 0) transportFrame(i + 1, i)

    // Mathematical continuity diagnostics across all consecutive stations
    var maxTTurn = 0f
    var maxWTurn = 0f
    var minNDot = 1f
    var leadSelfInt = 0
    var extSelfInt = 0
    for (i in 0 until n - 1) {
      val dt = (scratch.stTx[i] * scratch.stTx[i + 1] + scratch.stTy[i] * scratch.stTy[i + 1] + scratch.stTz[i] * scratch.stTz[i + 1]).coerceIn(-1f, 1f)
      val dw = (scratch.stWx[i] * scratch.stWx[i + 1] + scratch.stWy[i] * scratch.stWy[i + 1] + scratch.stWz[i] * scratch.stWz[i + 1]).coerceIn(-1f, 1f)
      val dn = (scratch.stNx[i] * scratch.stNx[i + 1] + scratch.stNy[i] * scratch.stNy[i + 1] + scratch.stNz[i] * scratch.stNz[i + 1]).coerceIn(-1f, 1f)
      val tAng = acos(dt)
      val wAng = acos(dw)
      if (tAng > maxTTurn) maxTTurn = tAng
      if (wAng > maxWTurn) maxWTurn = wAng
      if (dn < minNDot) minNDot = dn

      val hw0 = scratch.stHalfW[i]; val hw1 = scratch.stHalfW[i + 1]
      val lDx = (scratch.stX[i + 1] + scratch.stWx[i + 1] * hw1) - (scratch.stX[i] + scratch.stWx[i] * hw0)
      val lDy = (scratch.stY[i + 1] + scratch.stWy[i + 1] * hw1) - (scratch.stY[i] + scratch.stWy[i] * hw0)
      val lDz = (scratch.stZ[i + 1] + scratch.stWz[i + 1] * hw1) - (scratch.stZ[i] + scratch.stWz[i] * hw0)
      val rDx = (scratch.stX[i + 1] - scratch.stWx[i + 1] * hw1) - (scratch.stX[i] - scratch.stWx[i] * hw0)
      val rDy = (scratch.stY[i + 1] - scratch.stWy[i + 1] * hw1) - (scratch.stY[i] - scratch.stWy[i] * hw0)
      val rDz = (scratch.stZ[i + 1] - scratch.stWz[i + 1] * hw1) - (scratch.stZ[i] - scratch.stWz[i] * hw0)
      val lAdv = lDx * scratch.stTx[i] + lDy * scratch.stTy[i] + lDz * scratch.stTz[i]
      val rAdv = rDx * scratch.stTx[i] + rDy * scratch.stTy[i] + rDz * scratch.stTz[i]
      if (lAdv <= 0f || rAdv <= 0f) {
        if (i < scratch.archStartIdx) leadSelfInt++ else extSelfInt++
      }
    }
    scratch.maxTangentTurnRad = maxTTurn
    scratch.maxWidthTurnRad = maxWTurn
    scratch.minNormalContinuityDot = minNDot
    scratch.leadSelfIntersectionCount = leadSelfInt
    scratch.extSelfIntersectionCount = extSelfInt
    scratch.anchorHandoffGapPx = 0f

    // Record exact S-curve contact shadow polyline in front cover local 2D space
    var shCount = 0
    for (i in scratch.archStartIdx until n) {
      val cy = scratch.stY[i] + halfH
      if (cy < -0.5f) continue
      val hw = scratch.stHalfW[i]
      val lx = scratch.stX[i] + scratch.stWx[i] * hw + halfW
      val ly = scratch.stY[i] + scratch.stWy[i] * hw + halfH
      val rx = scratch.stX[i] - scratch.stWx[i] * hw + halfW
      val ry = scratch.stY[i] - scratch.stWy[i] * hw + halfH
      val isSwapped = lx > rx
      scratch.shadowLeftX[shCount] = if (isSwapped) rx else lx
      scratch.shadowLeftY[shCount] = (if (isSwapped) ry else ly).coerceAtLeast(0f)
      scratch.shadowRightX[shCount] = if (isSwapped) lx else rx
      scratch.shadowRightY[shCount] = (if (isSwapped) ly else ry).coerceAtLeast(0f)
      scratch.shadowLift[shCount] = scratch.stLift[i]
      shCount++
    }
    if (shCount > 0) {
      val last = shCount - 1
      scratch.shadowLeftY[last] = scratch.shadowLeftY[last] - spec.biasCutPx * 0.42f
      scratch.shadowRightY[last] = scratch.shadowRightY[last] + spec.biasCutPx * 0.58f
    }
    scratch.shadowPointCount = shCount

    // Compute screen-space anchor/orientation for coherent grosgrain textile texture overlay
    val midDrape = ((scratch.drapeStartIdx + n - 1) / 2).coerceIn(0, max(0, n - 1))
    run {
      val p0x = scratch.stX[midDrape]; val p0y = scratch.stY[midDrape]; val p0z = scratch.stZ[midDrape]
      val p1x = p0x + scratch.stTx[midDrape] * 10f
      val p1y = p0y + scratch.stTy[midDrape] * 10f
      val p1z = p0z + scratch.stTz[midDrape] * 10f
      val s0x = screenX(worldX(p0x, p0y, p0z), worldZ(p0x, p0y, p0z))
      val s0y = screenY(worldY(p0x, p0y, p0z), worldZ(p0x, p0y, p0z))
      val s1x = screenX(worldX(p1x, p1y, p1z), worldZ(p1x, p1y, p1z))
      val s1y = screenY(worldY(p1x, p1y, p1z), worldZ(p1x, p1y, p1z))
      scratch.anchorOriginX = s0x
      scratch.anchorOriginY = s0y
      scratch.rimAngleDegForShader = (atan2(s1y - s0y, s1x - s0x) * (180.0 / PI)).toFloat() - 90f
    }
    val midLead = (LEAD_GLIDE_STEPS / 2).coerceIn(0, max(0, n - 1))
    run {
      val p0x = scratch.stX[midLead]; val p0y = scratch.stY[midLead]; val p0z = scratch.stZ[midLead]
      val p1x = p0x + scratch.stTx[midLead] * 10f
      val p1y = p0y + scratch.stTy[midLead] * 10f
      val p1z = p0z + scratch.stTz[midLead] * 10f
      val s0x = screenX(worldX(p0x, p0y, p0z), worldZ(p0x, p0y, p0z))
      val s0y = screenY(worldY(p0x, p0y, p0z), worldZ(p0x, p0y, p0z))
      val s1x = screenX(worldX(p1x, p1y, p1z), worldZ(p1x, p1y, p1z))
      val s1y = screenY(worldY(p1x, p1y, p1z), worldZ(p1x, p1y, p1z))
      scratch.leadOriginX = s0x
      scratch.leadOriginY = s0y
      scratch.leadAngleDegForShader = (atan2(s1y - s0y, s1x - s0x) * (180.0 / PI)).toFloat() - 90f
    }

    fun emitLeadQuad(
      ax: Float, ay: Float, az: Float,
      bx: Float, by: Float, bz: Float,
      cx: Float, cy: Float, cz: Float,
      dx: Float, dy: Float, dz: Float,
      lnx: Float, lny: Float, lnz: Float,
      role: RibbonQuadRole,
    ) {
      val idx = scratch.leadCount
      if (idx >= StageRibbonQuadScratch.MAX_LEAD_QUADS) return
      val awx = worldX(ax, ay, az); val awy = worldY(ax, ay, az); val awz = worldZ(ax, ay, az)
      val bwx = worldX(bx, by, bz); val bwy = worldY(bx, by, bz); val bwz = worldZ(bx, by, bz)
      val cwx = worldX(cx, cy, cz); val cwy = worldY(cx, cy, cz); val cwz = worldZ(cx, cy, cz)
      val dwx = worldX(dx, dy, dz); val dwy = worldY(dx, dy, dz); val dwz = worldZ(dx, dy, dz)

      val nwx = worldX(lnx, lny, lnz)
      val nwy = worldY(lnx, lny, lnz)
      val nwz = worldZ(lnx, lny, lnz)
      val nLen = sqrt(nwx * nwx + nwy * nwy + nwz * nwz).coerceAtLeast(1e-5f)
      val ux = nwx / nLen; val uy = nwy / nLen; val uz = nwz / nLen

      val midX = (awx + bwx + cwx + dwx) * 0.25f
      val midY = (awy + bwy + cwy + dwy) * 0.25f
      val midZ = (awz + bwz + cwz + dwz) * 0.25f
      val toCamX = -midX; val toCamY = -midY; val toCamZ = -safeCamZ - midZ
      val toCamLen = sqrt(toCamX * toCamX + toCamY * toCamY + toCamZ * toCamZ).coerceAtLeast(1e-5f)
      val facing = (ux * toCamX + uy * toCamY + uz * toCamZ) / toCamLen

      val p0x = screenX(awx, awz); val p0y = screenY(awy, awz)
      val p1x = screenX(bwx, bwz); val p1y = screenY(bwy, bwz)
      val p2x = screenX(cwx, cwz); val p2y = screenY(cwy, cwz)
      val p3x = screenX(dwx, dwz); val p3y = screenY(dwy, dwz)
      val signedArea2 =
        (p0x * p1y - p1x * p0y) + (p1x * p2y - p2x * p1y) + (p2x * p3y - p3x * p2y) + (p3x * p0y - p0x * p3y)

      scratch.leadP0x[idx] = p0x; scratch.leadP0y[idx] = p0y
      scratch.leadP1x[idx] = p1x; scratch.leadP1y[idx] = p1y
      scratch.leadP2x[idx] = p2x; scratch.leadP2y[idx] = p2y
      scratch.leadP3x[idx] = p3x; scratch.leadP3y[idx] = p3y
      scratch.leadNx[idx] = ux; scratch.leadNy[idx] = uy; scratch.leadNz[idx] = uz
      scratch.leadDepthZ[idx] = midZ
      scratch.leadRole[idx] = role.ordinal
      scratch.leadIsVisible[idx] = facing > 0.005f && signedArea2 >= -0.05f
      scratch.leadOrder[idx] = idx
      scratch.leadCount = idx + 1
    }

    fun emitExtQuad(
      ax: Float, ay: Float, az: Float,
      bx: Float, by: Float, bz: Float,
      cx: Float, cy: Float, cz: Float,
      dx: Float, dy: Float, dz: Float,
      lnx: Float, lny: Float, lnz: Float,
      role: RibbonQuadRole,
      shadeBias: Float,
      sMid: Float,
    ): Int {
      val idx = scratch.extCount
      if (idx >= StageRibbonQuadScratch.MAX_EXT_QUADS) return -1
      val awx = worldX(ax, ay, az); val awy = worldY(ax, ay, az); val awz = worldZ(ax, ay, az)
      val bwx = worldX(bx, by, bz); val bwy = worldY(bx, by, bz); val bwz = worldZ(bx, by, bz)
      val cwx = worldX(cx, cy, cz); val cwy = worldY(cx, cy, cz); val cwz = worldZ(cx, cy, cz)
      val dwx = worldX(dx, dy, dz); val dwy = worldY(dx, dy, dz); val dwz = worldZ(dx, dy, dz)

      val nwx = worldX(lnx, lny, lnz)
      val nwy = worldY(lnx, lny, lnz)
      val nwz = worldZ(lnx, lny, lnz)
      val nLen = sqrt(nwx * nwx + nwy * nwy + nwz * nwz).coerceAtLeast(1e-5f)
      val ux = nwx / nLen; val uy = nwy / nLen; val uz = nwz / nLen

      val midX = (awx + bwx + cwx + dwx) * 0.25f
      val midY = (awy + bwy + cwy + dwy) * 0.25f
      val midZ = (awz + bwz + cwz + dwz) * 0.25f
      val toCamX = -midX; val toCamY = -midY; val toCamZ = -safeCamZ - midZ
      val toCamLen = sqrt(toCamX * toCamX + toCamY * toCamY + toCamZ * toCamZ).coerceAtLeast(1e-5f)
      val facing = (ux * toCamX + uy * toCamY + uz * toCamZ) / toCamLen

      val p0x = screenX(awx, awz); val p0y = screenY(awy, awz)
      val p1x = screenX(bwx, bwz); val p1y = screenY(bwy, bwz)
      val p2x = screenX(cwx, cwz); val p2y = screenY(cwy, cwz)
      val p3x = screenX(dwx, dwz); val p3y = screenY(dwy, dwz)
      val signedArea2 =
        (p0x * p1y - p1x * p0y) + (p1x * p2y - p2x * p1y) + (p2x * p3y - p3x * p2y) + (p3x * p0y - p0x * p3y)

      scratch.extP0x[idx] = p0x; scratch.extP0y[idx] = p0y
      scratch.extP1x[idx] = p1x; scratch.extP1y[idx] = p1y
      scratch.extP2x[idx] = p2x; scratch.extP2y[idx] = p2y
      scratch.extP3x[idx] = p3x; scratch.extP3y[idx] = p3y
      scratch.extNx[idx] = ux; scratch.extNy[idx] = uy; scratch.extNz[idx] = uz
      scratch.extDepthZ[idx] = midZ
      scratch.extRole[idx] = role.ordinal
      scratch.extShadeBias[idx] = shadeBias
      scratch.extS[idx] = sMid
      scratch.extIsVisible[idx] = facing > 0.005f && signedArea2 >= -0.05f
      scratch.extOrder[idx] = idx
      scratch.extCount = idx + 1
      return idx
    }

    fun emitSelvageForOuter(
      quadIdx: Int,
      ax: Float, ay: Float, az: Float,
      bx: Float, by: Float, bz: Float,
      cx: Float, cy: Float, cz: Float,
      dx: Float, dy: Float, dz: Float,
    ) {
      if (quadIdx < 0 || !scratch.extIsVisible[quadIdx]) return
      val sIdx = scratch.extSelvageCount
      if (sIdx >= StageRibbonQuadScratch.MAX_EXT_QUADS) return
      val uL = 0.09f
      val uR = 0.91f
      val l0x = ax + (bx - ax) * uL; val l0y = ay + (by - ay) * uL; val l0z = az + (bz - az) * uL
      val l1x = dx + (cx - dx) * uL; val l1y = dy + (cy - dy) * uL; val l1z = dz + (cz - dz) * uL
      val r0x = ax + (bx - ax) * uR; val r0y = ay + (by - ay) * uR; val r0z = az + (bz - az) * uR
      val r1x = dx + (cx - dx) * uR; val r1y = dy + (cy - dy) * uR; val r1z = dz + (cz - dz) * uR
      val lw0z = worldZ(l0x, l0y, l0z); val lw1z = worldZ(l1x, l1y, l1z)
      val rw0z = worldZ(r0x, r0y, r0z); val rw1z = worldZ(r1x, r1y, r1z)
      scratch.selLeft0x[sIdx] = screenX(worldX(l0x, l0y, l0z), lw0z)
      scratch.selLeft0y[sIdx] = screenY(worldY(l0x, l0y, l0z), lw0z)
      scratch.selLeft1x[sIdx] = screenX(worldX(l1x, l1y, l1z), lw1z)
      scratch.selLeft1y[sIdx] = screenY(worldY(l1x, l1y, l1z), lw1z)
      scratch.selRight0x[sIdx] = screenX(worldX(r0x, r0y, r0z), rw0z)
      scratch.selRight0y[sIdx] = screenY(worldY(r0x, r0y, r0z), rw0z)
      scratch.selRight1x[sIdx] = screenX(worldX(r1x, r1y, r1z), rw1z)
      scratch.selRight1y[sIdx] = screenY(worldY(r1x, r1y, r1z), rw1z)
      scratch.extSelvageCount = sIdx + 1
    }

    // 4. Emit closed solid ribbon quads across all consecutive station pairs (zero alternating banding)
    for (i in 0 until n - 1) {
      val hw0 = scratch.stHalfW[i]
      val hw1 = scratch.stHalfW[i + 1]
      val isLastTip = i == n - 2
      val biasHalf = spec.biasCutPx * 0.5f

      val tipShiftL = if (isLastTip) -biasHalf * 0.85f else 0f
      val tipShiftR = if (isLastTip) biasHalf * 1.15f else 0f

      val wx0 = scratch.stWx[i]; val wy0 = scratch.stWy[i]; val wz0 = scratch.stWz[i]
      val wx1 = scratch.stWx[i + 1]; val wy1 = scratch.stWy[i + 1]; val wz1 = scratch.stWz[i + 1]
      val nx0 = scratch.stNx[i]; val ny0 = scratch.stNy[i]; val nz0 = scratch.stNz[i]
      val nx1 = scratch.stNx[i + 1]; val ny1 = scratch.stNy[i + 1]; val nz1 = scratch.stNz[i + 1]
      val tx1 = scratch.stTx[i + 1]; val ty1 = scratch.stTy[i + 1]; val tz1 = scratch.stTz[i + 1]

      val oL0x = scratch.stX[i] + wx0 * hw0 + nx0 * halfT
      val oL0y = scratch.stY[i] + wy0 * hw0 + ny0 * halfT
      val oL0z = scratch.stZ[i] + wz0 * hw0 + nz0 * halfT
      val oR0x = scratch.stX[i] - wx0 * hw0 + nx0 * halfT
      val oR0y = scratch.stY[i] - wy0 * hw0 + ny0 * halfT
      val oR0z = scratch.stZ[i] - wz0 * hw0 + nz0 * halfT

      val iL0x = scratch.stX[i] + wx0 * hw0 - nx0 * halfT
      val iL0y = scratch.stY[i] + wy0 * hw0 - ny0 * halfT
      val iL0z = scratch.stZ[i] + wz0 * hw0 - nz0 * halfT
      val iR0x = scratch.stX[i] - wx0 * hw0 - nx0 * halfT
      val iR0y = scratch.stY[i] - wy0 * hw0 - ny0 * halfT
      val iR0z = scratch.stZ[i] - wz0 * hw0 - nz0 * halfT

      val oL1x = scratch.stX[i + 1] + wx1 * hw1 + nx1 * halfT + tx1 * tipShiftL
      val oL1y = scratch.stY[i + 1] + wy1 * hw1 + ny1 * halfT + ty1 * tipShiftL
      val oL1z = scratch.stZ[i + 1] + wz1 * hw1 + nz1 * halfT + tz1 * tipShiftL
      val oR1x = scratch.stX[i + 1] - wx1 * hw1 + nx1 * halfT + tx1 * tipShiftR
      val oR1y = scratch.stY[i + 1] - wy1 * hw1 + ny1 * halfT + ty1 * tipShiftR
      val oR1z = scratch.stZ[i + 1] - wz1 * hw1 + nz1 * tipShiftR

      val iL1x = scratch.stX[i + 1] + wx1 * hw1 - nx1 * halfT + tx1 * tipShiftL
      val iL1y = scratch.stY[i + 1] + wy1 * hw1 - ny1 * halfT + ty1 * tipShiftL
      val iL1z = scratch.stZ[i + 1] + wz1 * hw1 - nz1 * halfT + tz1 * tipShiftL
      val iR1x = scratch.stX[i + 1] - wx1 * hw1 - nx1 * halfT + tx1 * tipShiftR
      val iR1y = scratch.stY[i + 1] - wy1 * hw1 - ny1 * halfT + ty1 * tipShiftR
      val iR1z = scratch.stZ[i + 1] - wz1 * hw1 - nz1 * halfT + tz1 * tipShiftR

      val mnx = (nx0 + nx1) * 0.5f; val mny = (ny0 + ny1) * 0.5f; val mnz = (nz0 + nz1) * 0.5f
      val mwx = (wx0 + wx1) * 0.5f; val mwy = (wy0 + wy1) * 0.5f; val mwz = (wz0 + wz1) * 0.5f

      if (i < scratch.archStartIdx) {
        emitLeadQuad(
          oL0x, oL0y, oL0z, oR0x, oR0y, oR0z, oR1x, oR1y, oR1z, oL1x, oL1y, oL1z,
          mnx, mny, mnz, RibbonQuadRole.TOP_LEAD_TOP,
        )
        emitLeadQuad(
          iL0x, iL0y, iL0z, oL0x, oL0y, oL0z, oL1x, oL1y, oL1z, iL1x, iL1y, iL1z,
          mwx, mwy, mwz, RibbonQuadRole.TOP_LEAD_SIDE,
        )
        emitLeadQuad(
          oR0x, oR0y, oR0z, iR0x, iR0y, iR0z, iR1x, iR1y, iR1z, oR1x, oR1y, oR1z,
          -mwx, -mwy, -mwz, RibbonQuadRole.TOP_LEAD_SIDE,
        )
      } else {
        val sMid = (scratch.stS[i] + scratch.stS[i + 1]) * 0.5f
        // Smooth continuous matte-satin sheen across the rim roll and gentle S-crown (no banding)
        val crestSheen =
          if (sMid in 0.42f..0.60f) {
            sin(((sMid - 0.42f) / 0.18f) * PI.toFloat()) * 0.055f
          } else {
            sin(((sMid - 0.56f) / 0.44f).coerceIn(0f, 1f) * PI.toFloat()) * 0.022f
          }
        val outerIdx =
          emitExtQuad(
            oL0x, oL0y, oL0z, oR0x, oR0y, oR0z, oR1x, oR1y, oR1z, oL1x, oL1y, oL1z,
            mnx, mny, mnz, RibbonQuadRole.OUTER, crestSheen, sMid,
          )
        emitSelvageForOuter(
          outerIdx,
          oL0x, oL0y, oL0z, oR0x, oR0y, oR0z, oR1x, oR1y, oR1z, oL1x, oL1y, oL1z,
        )
        emitExtQuad(
          iR0x, iR0y, iR0z, iL0x, iL0y, iL0z, iL1x, iL1y, iL1z, iR1x, iR1y, iR1z,
          -mnx, -mny, -mnz, RibbonQuadRole.INNER, -0.06f, sMid,
        )
        emitExtQuad(
          iL0x, iL0y, iL0z, oL0x, oL0y, oL0z, oL1x, oL1y, oL1z, iL1x, iL1y, iL1z,
          mwx, mwy, mwz, RibbonQuadRole.SIDE_LEFT, -0.03f, sMid,
        )
        emitExtQuad(
          oR0x, oR0y, oR0z, iR0x, iR0y, iR0z, iR1x, iR1y, iR1z, oR1x, oR1y, oR1z,
          -mwx, -mwy, -mwz, RibbonQuadRole.SIDE_RIGHT, -0.03f, sMid,
        )
        if (isLastTip) {
          val ex = oR1x - oL1x; val ey = oR1y - oL1y; val ez = oR1z - oL1z
          val ncx = ey * nz1 - ez * ny1
          val ncy = ez * nx1 - ex * nz1
          val ncz = ex * ny1 - ey * nx1
          emitExtQuad(
            oL1x, oL1y, oL1z, oR1x, oR1y, oR1z, iR1x, iR1y, iR1z, iL1x, iL1y, iL1z,
            ncx, ncy, ncz, RibbonQuadRole.TIP_END, -0.05f, sMid,
          )
        }
      }
    }

    sortIndicesBackToFront(scratch.extOrder, scratch.extDepthZ, scratch.extRole, scratch.extCount)
    sortIndicesBackToFront(scratch.leadOrder, scratch.leadDepthZ, scratch.leadRole, scratch.leadCount)
  }

  private fun sortIndicesBackToFront(
    order: IntArray,
    depths: FloatArray,
    roles: IntArray,
    count: Int,
  ) {
    for (i in 1 until count) {
      val keyIdx = order[i]
      val keyZ = depths[keyIdx]
      val keyRole = roles[keyIdx]
      var j = i - 1
      while (j >= 0) {
        val candIdx = order[j]
        val candZ = depths[candIdx]
        val candRole = roles[candIdx]
        val swap =
          if (abs(candZ - keyZ) <= 0.14f && candRole != keyRole) {
            candRole > keyRole
          } else {
            candZ < keyZ
          }
        if (!swap) break
        order[j + 1] = candIdx
        j--
      }
      order[j + 1] = keyIdx
    }
  }

  fun inspectMetrics(
    projection: BookStage3dProjection,
    densityScale: Float,
    scratch: StageRibbonQuadScratch = StageRibbonQuadScratch(),
  ): StageRibbonMetrics {
    populate(projection = projection, densityScale = densityScale, scratch = scratch)
    var visExt = 0
    var visLead = 0
    var inverted = 0
    var nonFinite = false
    for (i in 0 until scratch.extCount) {
      val p0x = scratch.extP0x[i]; val p0y = scratch.extP0y[i]
      val p1x = scratch.extP1x[i]; val p1y = scratch.extP1y[i]
      val p2x = scratch.extP2x[i]; val p2y = scratch.extP2y[i]
      val p3x = scratch.extP3x[i]; val p3y = scratch.extP3y[i]
      if (
        !p0x.isFinite() || !p0y.isFinite() || !p1x.isFinite() || !p1y.isFinite() ||
        !p2x.isFinite() || !p2y.isFinite() || !p3x.isFinite() || !p3y.isFinite()
      ) {
        nonFinite = true
      }
      if (scratch.extIsVisible[i]) {
        visExt++
        val area =
          (p0x * p1y - p1x * p0y) + (p1x * p2y - p2x * p1y) + (p2x * p3y - p3x * p2y) + (p3x * p0y - p0x * p3y)
        if (area < -2.5f) inverted++
      }
    }
    for (i in 0 until scratch.leadCount) {
      if (
        !scratch.leadP0x[i].isFinite() || !scratch.leadP0y[i].isFinite() ||
        !scratch.leadP1x[i].isFinite() || !scratch.leadP1y[i].isFinite() ||
        !scratch.leadP2x[i].isFinite() || !scratch.leadP2y[i].isFinite() ||
        !scratch.leadP3x[i].isFinite() || !scratch.leadP3y[i].isFinite()
      ) {
        nonFinite = true
      }
      if (scratch.leadIsVisible[i]) visLead++
    }

    var minThick = Float.MAX_VALUE
    var maxThick = 0f
    var minDrapeW = Float.MAX_VALUE
    var maxDrapeW = 0f
    for (i in scratch.drapeStartIdx until scratch.stationCount) {
      val nLen = sqrt(
        scratch.stNx[i] * scratch.stNx[i] +
          scratch.stNy[i] * scratch.stNy[i] +
          scratch.stNz[i] * scratch.stNz[i],
      )
      val measuredT = nLen * scratch.ribbonThicknessPx
      if (measuredT < minThick) minThick = measuredT
      if (measuredT > maxThick) maxThick = measuredT
      val wLen = sqrt(
        scratch.stWx[i] * scratch.stWx[i] +
          scratch.stWy[i] * scratch.stWy[i] +
          scratch.stWz[i] * scratch.stWz[i],
      )
      val measuredW = wLen * scratch.stHalfW[i] * 2f
      if (measuredW < minDrapeW) minDrapeW = measuredW
      if (measuredW > maxDrapeW) maxDrapeW = measuredW
    }

    return StageRibbonMetrics(
      ribbonWidthPx = scratch.ribbonWidthPx,
      ribbonThicknessPx = scratch.ribbonThicknessPx,
      dropLengthPx = scratch.dropLengthPx,
      dropToCoverHeightRatio = scratch.dropLengthPx / projection.heightPx.coerceAtLeast(1f),
      swaySpanPx = scratch.swaySpanPx,
      biasCutPx = scratch.biasCutPx,
      stationCount = scratch.stationCount,
      exteriorQuadCount = scratch.extCount,
      interiorLeadQuadCount = scratch.leadCount,
      visibleExteriorQuadCount = visExt,
      visibleLeadQuadCount = visLead,
      invertedVisibleQuadCount = inverted,
      minOuterWidthPx = if (minDrapeW == Float.MAX_VALUE) scratch.ribbonWidthPx else minDrapeW,
      maxOuterWidthPx = maxDrapeW,
      minMeasuredThicknessPx = if (minThick == Float.MAX_VALUE) scratch.ribbonThicknessPx else minThick,
      maxMeasuredThicknessPx = maxThick,
      anchorLeadGapPx = scratch.anchorHandoffGapPx,
      anchorTuckedBehindHeadband = scratch.anchorRootXLocal < scratch.headbandInnerFootXLocal,
      maxCornerCrestProtrusionPx = scratch.maxCornerCrestProtrusionPx,
      maxDrapeLiftPx = scratch.maxDrapeLiftPx,
      tipLiftPx = scratch.tipLiftPx,
      maxTangentTurnRad = scratch.maxTangentTurnRad,
      maxWidthTurnRad = scratch.maxWidthTurnRad,
      minNormalContinuityDot = scratch.minNormalContinuityDot,
      leadSelfIntersectionCount = scratch.leadSelfIntersectionCount,
      extSelfIntersectionCount = scratch.extSelfIntersectionCount,
      topLeadBowSpanZPx = scratch.topLeadBowSpanZPx,
      topLeadMaxYLoftPx = scratch.topLeadMaxYLoftPx,
      hasNonFiniteCoordinate = nonFinite,
      exteriorDrawsAfterOuterShell = projection.frontFace.normal3d.z < 0f,
    )
  }

  /**
   * Renders a soft 4-pass feathered contact shadow closely tracing the S-drape & diagonal tip
   * onto the front cover cloth (clipped inside `frontRoundedPath`). Because the ribbon now rests
   * right on the cover (`0.04..0.11 dp`), the shadow hugs the edge softly with zero floating gap.
   */
  fun DrawScope.renderContactShadow(
    material: BookStageMaterialPalette,
    scratch: StageRibbonQuadScratch,
  ) {
    val count = scratch.shadowPointCount
    if (count < 2) return
    val baseAlpha =
      when (material.themeTone) {
        BookStageThemeTone.PAPER -> 0.13f
        BookStageThemeTone.SEPIA -> 0.15f
        BookStageThemeTone.INK -> 0.22f
      }
    val shadowRgb = Color(0xFF140F0B)
    val baseShiftX = 0.26.dp.toPx()
    val baseShiftY = 0.24.dp.toPx()

    drawIntoCanvas { canvas ->
      val native = canvas.nativeCanvas
      // Outer penumbra -> core umbra for smooth feathered falloff (no hard dark band)
      val expandDps = floatArrayOf(1.55f, 0.95f, 0.48f, 0.16f)
      val shiftMuls = floatArrayOf(1.65f, 1.25f, 0.90f, 0.60f)
      val alphaWeights = floatArrayOf(0.16f, 0.24f, 0.34f, 0.46f)
      for (pass in expandDps.indices) {
        val expand = expandDps[pass].dp.toPx()
        val shiftMul = shiftMuls[pass]
        val alpha = (baseAlpha * alphaWeights[pass]).coerceIn(0f, 0.16f)
        scratch.shadowPath.reset()
        for (i in 0 until count) {
          val lift = scratch.shadowLift[i]
          val sx = (baseShiftX + lift * SHADOW_SHIFT_X_PER_LIFT) * shiftMul
          val sy = (baseShiftY + lift * SHADOW_SHIFT_Y_PER_LIFT) * shiftMul
          val px = scratch.shadowLeftX[i] + sx - expand * 0.28f
          val py = scratch.shadowLeftY[i] + sy
          if (i == 0) scratch.shadowPath.moveTo(px, py) else scratch.shadowPath.lineTo(px, py)
        }
        for (i in count - 1 downTo 0) {
          val lift = scratch.shadowLift[i]
          val sx = (baseShiftX + lift * SHADOW_SHIFT_X_PER_LIFT) * shiftMul
          val sy = (baseShiftY + lift * SHADOW_SHIFT_Y_PER_LIFT) * shiftMul
          val px = scratch.shadowRightX[i] + sx + expand
          val py = scratch.shadowRightY[i] + sy + if (i == count - 1) expand * 0.38f else 0f
          scratch.shadowPath.lineTo(px, py)
        }
        scratch.shadowPath.close()
        scratch.shadowPaint.color = shadowRgb.copy(alpha = alpha).toArgb()
        native.drawPath(scratch.shadowPath, scratch.shadowPaint)
      }
    }
  }

  /**
   * Draws the top-of-pages silk run (invoked *before* `renderEndCapWovenHeadband` so the headband
   * cleanly overlaps the tucked ribbon root with zero flattening or striping collision).
   */
  fun DrawScope.renderInteriorLead(
    ribbonColor: Color,
    material: BookStageMaterialPalette,
    scratch: StageRibbonQuadScratch,
  ) {
    if (scratch.leadCount == 0) return
    drawIntoCanvas { canvas ->
      val native = canvas.nativeCanvas
      val paint = scratch.paint
      val path = scratch.path
      val overlayPath = scratch.overlayPath
      overlayPath.reset()
      overlayPath.fillType = AndroidPath.FillType.WINDING

      // Soft feather contact shadow immediately beneath the relaxed top-page silk run
      val shOffY = 0.42.dp.toPx()
      scratch.shadowPaint.color = Color(0xFF1A140F).copy(alpha = 0.11f).toArgb()
      for (orderIdx in 0 until scratch.leadCount) {
        val i = scratch.leadOrder[orderIdx]
        if (!scratch.leadIsVisible[i] || scratch.leadRole[i] != RibbonQuadRole.TOP_LEAD_TOP.ordinal) continue
        path.reset()
        path.moveTo(scratch.leadP0x[i], scratch.leadP0y[i] + shOffY)
        path.lineTo(scratch.leadP1x[i], scratch.leadP1y[i] + shOffY)
        path.lineTo(scratch.leadP2x[i], scratch.leadP2y[i] + shOffY)
        path.lineTo(scratch.leadP3x[i], scratch.leadP3y[i] + shOffY)
        path.close()
        native.drawPath(path, scratch.shadowPaint)
      }

      for (orderIdx in 0 until scratch.leadCount) {
        val i = scratch.leadOrder[orderIdx]
        if (!scratch.leadIsVisible[i]) continue
        val normal = StageVec3(scratch.leadNx[i], scratch.leadNy[i], scratch.leadNz[i])
        val isSide = scratch.leadRole[i] == RibbonQuadRole.TOP_LEAD_SIDE.ordinal
        val base = if (isSide) lerp(ribbonColor, Color(0xFF1A1410), 0.14f) else ribbonColor
        val shaded =
          BookStage3dLighting.shadeSurfaceColor(
            baseColor = base,
            normal3d = normal,
            specularColor = lerp(base, material.satinSpecularColor, 0.24f),
            lightStrength = 0.08f,
            shadowStrength = 0.20f,
            ambientDepthBias = if (isSide) 0.06f else 0.02f,
          )
        paint.color = shaded.toArgb()
        path.reset()
        path.moveTo(scratch.leadP0x[i], scratch.leadP0y[i])
        path.lineTo(scratch.leadP1x[i], scratch.leadP1y[i])
        path.lineTo(scratch.leadP2x[i], scratch.leadP2y[i])
        path.lineTo(scratch.leadP3x[i], scratch.leadP3y[i])
        path.close()
        native.drawPath(path, paint)

        if (!isSide) {
          overlayPath.moveTo(scratch.leadP0x[i], scratch.leadP0y[i])
          overlayPath.lineTo(scratch.leadP1x[i], scratch.leadP1y[i])
          overlayPath.lineTo(scratch.leadP2x[i], scratch.leadP2y[i])
          overlayPath.lineTo(scratch.leadP3x[i], scratch.leadP3y[i])
          overlayPath.close()
        }
      }

      // Fine grosgrain/silk weave texture overlay (zero-mean, aligned with top ribbon direction)
      grosgrainWeaveShader?.let { shader ->
        val scale = (0.34f * density).coerceIn(0.45f, 1.35f)
        scratch.shaderMatrix.reset()
        scratch.shaderMatrix.postScale(scale, scale)
        scratch.shaderMatrix.postRotate(scratch.leadAngleDegForShader)
        scratch.shaderMatrix.postTranslate(scratch.leadOriginX, scratch.leadOriginY)
        shader.setLocalMatrix(scratch.shaderMatrix)
        scratch.texturePaint.shader = shader
        scratch.texturePaint.alpha = if (material.themeTone == BookStageThemeTone.INK) 185 else 210
        native.drawPath(overlayPath, scratch.texturePaint)
        scratch.texturePaint.shader = null
      }
    }
  }

  /**
   * Draws the exterior rim wrap, long organic S-drape, whisper-thin cloth side edges, fine
   * grosgrain/silk texture overlay, soft woven selvage lines, and diagonal textile tip cut.
   */
  fun DrawScope.renderExterior(
    ribbonColor: Color,
    material: BookStageMaterialPalette,
    scratch: StageRibbonQuadScratch,
  ) {
    if (scratch.extCount == 0) return
    val themeDim = if (material.themeTone == BookStageThemeTone.INK) 0.90f else 1.0f
    val selvageLightColor = lerp(ribbonColor, material.satinSpecularColor, 0.18f).copy(alpha = 0.20f * themeDim).toArgb()
    drawIntoCanvas { canvas ->
      val native = canvas.nativeCanvas
      val paint = scratch.paint
      val path = scratch.path
      val overlayPath = scratch.overlayPath
      overlayPath.reset()
      overlayPath.fillType = AndroidPath.FillType.WINDING

      for (orderIdx in 0 until scratch.extCount) {
        val i = scratch.extOrder[orderIdx]
        if (!scratch.extIsVisible[i]) continue
        val normal = StageVec3(scratch.extNx[i], scratch.extNy[i], scratch.extNz[i])
        val roleOrd = scratch.extRole[i]
        val bias = scratch.extShadeBias[i]
        val base =
          when (roleOrd) {
            RibbonQuadRole.SIDE_LEFT.ordinal,
            RibbonQuadRole.SIDE_RIGHT.ordinal,
            -> lerp(ribbonColor, Color(0xFF1A1410), 0.12f)
            RibbonQuadRole.TIP_END.ordinal -> lerp(ribbonColor, Color(0xFF1A1410), 0.16f)
            RibbonQuadRole.INNER.ordinal -> lerp(ribbonColor, Color(0xFF16110D), 0.12f)
            else -> ribbonColor
          }
        val specColor = lerp(base, material.satinSpecularColor, 0.26f * themeDim)
        val shaded =
          BookStage3dLighting.shadeSurfaceColor(
            baseColor = base,
            normal3d = normal,
            specularColor = specColor,
            lightStrength = (0.08f + bias.coerceAtLeast(0f)) * themeDim,
            shadowStrength = if (roleOrd == RibbonQuadRole.INNER.ordinal) 0.24f else 0.18f,
            ambientDepthBias = if (bias < 0f) -bias else 0f,
          )
        paint.color = shaded.toArgb()
        path.reset()
        path.moveTo(scratch.extP0x[i], scratch.extP0y[i])
        path.lineTo(scratch.extP1x[i], scratch.extP1y[i])
        path.lineTo(scratch.extP2x[i], scratch.extP2y[i])
        path.lineTo(scratch.extP3x[i], scratch.extP3y[i])
        path.close()
        native.drawPath(path, paint)

        if (roleOrd == RibbonQuadRole.OUTER.ordinal) {
          overlayPath.moveTo(scratch.extP0x[i], scratch.extP0y[i])
          overlayPath.lineTo(scratch.extP1x[i], scratch.extP1y[i])
          overlayPath.lineTo(scratch.extP2x[i], scratch.extP2y[i])
          overlayPath.lineTo(scratch.extP3x[i], scratch.extP3y[i])
          overlayPath.close()
        }
      }

      // Fine grosgrain/silk weave overlay aligned smoothly with the drape direction (zero banding)
      grosgrainWeaveShader?.let { shader ->
        val scale = (0.36f * density).coerceIn(0.45f, 1.45f)
        scratch.shaderMatrix.reset()
        scratch.shaderMatrix.postScale(scale, scale)
        scratch.shaderMatrix.postRotate(scratch.rimAngleDegForShader)
        scratch.shaderMatrix.postTranslate(scratch.anchorOriginX, scratch.anchorOriginY)
        shader.setLocalMatrix(scratch.shaderMatrix)
        scratch.texturePaint.shader = shader
        scratch.texturePaint.alpha = if (material.themeTone == BookStageThemeTone.INK) 195 else 225
        native.drawPath(overlayPath, scratch.texturePaint)
        scratch.texturePaint.shader = null
      }

      // Soft woven selvage highlights framing the silk/grosgrain ribbon edges
      scratch.selvagePaint.color = selvageLightColor
      scratch.selvagePaint.strokeWidth = 0.42.dp.toPx().coerceIn(0.40f, 0.85f)
      for (sIdx in 0 until scratch.extSelvageCount) {
        native.drawLine(
          scratch.selLeft0x[sIdx], scratch.selLeft0y[sIdx],
          scratch.selLeft1x[sIdx], scratch.selLeft1y[sIdx],
          scratch.selvagePaint,
        )
        native.drawLine(
          scratch.selRight0x[sIdx], scratch.selRight0y[sIdx],
          scratch.selRight1x[sIdx], scratch.selRight1y[sIdx],
          scratch.selvagePaint,
        )
      }
    }
  }
}
