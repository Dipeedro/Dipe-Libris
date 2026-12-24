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
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

internal enum class RibbonQuadRole(val layerOrder: Int) {
  TOP_LEAD_SIDE(0),
  TOP_LEAD_INNER(1),
  TOP_LEAD_TOP(2),
  INNER(3),
  SIDE_LEFT(4),
  SIDE_RIGHT(5),
  TIP_END(6),
  OUTER(7),
}

/**
 * Reusable zero-allocation geometry, UV-locked grosgrain rib, and multi-zone shadow buffers
 * for the procedural 3D grosgrain bookmark ribbon. Owned by [StageDrawScratch].
 */
internal class StageRibbonQuadScratch {
  // Unified continuous 3D centerline + rotation-minimizing Bishop frame (0 = under headband, last = tip)
  var stationCount: Int = 0
  var archExitIdx: Int = 0
  var foldStartIdx: Int = 0
  var rimSeedIdx: Int = 0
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
  val stPageHeight = FloatArray(MAX_STATIONS)
  val stArcLen = FloatArray(MAX_STATIONS)
  val stS = FloatArray(MAX_STATIONS)
  val stIsUnderHeadband = BooleanArray(MAX_STATIONS)

  // Exterior quad pool (rim crest + corner wrap + front S-drape + diagonal tip)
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
  val extSegIdx = IntArray(MAX_EXT_QUADS)
  val extS = FloatArray(MAX_EXT_QUADS)
  val extIsVisible = BooleanArray(MAX_EXT_QUADS)
  val extOrder = IntArray(MAX_EXT_QUADS)

  // Interior top-of-pages quad pool (split cleanly between under-headband root & elevated over-page flow)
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
  val leadSegIdx = IntArray(MAX_LEAD_QUADS)
  val leadS = FloatArray(MAX_LEAD_QUADS)
  val leadUnderHeadband = BooleanArray(MAX_LEAD_QUADS)
  val leadIsVisible = BooleanArray(MAX_LEAD_QUADS)
  val leadOrder = IntArray(MAX_LEAD_QUADS)

  // Projected shadow quads cast onto the cream top pages (height-aware offset & width)
  var pageShadowCount: Int = 0
  val pSh0x = FloatArray(MAX_STATIONS)
  val pSh0y = FloatArray(MAX_STATIONS)
  val pSh1x = FloatArray(MAX_STATIONS)
  val pSh1y = FloatArray(MAX_STATIONS)
  val pSh2x = FloatArray(MAX_STATIONS)
  val pSh2y = FloatArray(MAX_STATIONS)
  val pSh3x = FloatArray(MAX_STATIONS)
  val pSh3y = FloatArray(MAX_STATIONS)
  val pShAlphaMul = FloatArray(MAX_STATIONS)

  // Projected grosgrain transverse ribs in exact 3D arc-length UV space (alternating crest & valley!)
  // Monotonically grouped by owning segment index so each visible quad draws ONLY its own ribs.
  var extRibCount: Int = 0
  val extRib0x = FloatArray(MAX_RIBS)
  val extRib0y = FloatArray(MAX_RIBS)
  val extRib1x = FloatArray(MAX_RIBS)
  val extRib1y = FloatArray(MAX_RIBS)
  val extRibLum = FloatArray(MAX_RIBS)
  val extRibIsOuter = BooleanArray(MAX_RIBS)
  val extRibIsCrest = BooleanArray(MAX_RIBS)
  val extRibSegStart = IntArray(MAX_STATIONS)
  val extRibSegCount = IntArray(MAX_STATIONS)

  var leadRibCount: Int = 0
  val leadRib0x = FloatArray(MAX_RIBS)
  val leadRib0y = FloatArray(MAX_RIBS)
  val leadRib1x = FloatArray(MAX_RIBS)
  val leadRib1y = FloatArray(MAX_RIBS)
  val leadRibLum = FloatArray(MAX_RIBS)
  val leadRibIsOuter = BooleanArray(MAX_RIBS)
  val leadRibUnderHeadband = BooleanArray(MAX_RIBS)
  val leadRibIsCrest = BooleanArray(MAX_RIBS)
  val leadRibSegStart = IntArray(MAX_STATIONS)
  val leadRibSegCount = IntArray(MAX_STATIONS)

  // Per-segment woven selvage edge lines for BOTH outer and inner faces (drawn strictly with owning quad)
  val segOutSelL0x = FloatArray(MAX_STATIONS)
  val segOutSelL0y = FloatArray(MAX_STATIONS)
  val segOutSelL1x = FloatArray(MAX_STATIONS)
  val segOutSelL1y = FloatArray(MAX_STATIONS)
  val segOutSelR0x = FloatArray(MAX_STATIONS)
  val segOutSelR0y = FloatArray(MAX_STATIONS)
  val segOutSelR1x = FloatArray(MAX_STATIONS)
  val segOutSelR1y = FloatArray(MAX_STATIONS)
  val segInSelL0x = FloatArray(MAX_STATIONS)
  val segInSelL0y = FloatArray(MAX_STATIONS)
  val segInSelL1x = FloatArray(MAX_STATIONS)
  val segInSelL1y = FloatArray(MAX_STATIONS)
  val segInSelR0x = FloatArray(MAX_STATIONS)
  val segInSelR0y = FloatArray(MAX_STATIONS)
  val segInSelR1x = FloatArray(MAX_STATIONS)
  val segInSelR1y = FloatArray(MAX_STATIONS)
  var extSelvageCount: Int = 0
  var leadSelvageCount: Int = 0

  // Contact shadow polyline in front cover local 2D space (traces the exact S-curve & diagonal tip)
  var shadowPointCount: Int = 0
  val shadowLeftX = FloatArray(MAX_STATIONS)
  val shadowLeftY = FloatArray(MAX_STATIONS)
  val shadowRightX = FloatArray(MAX_STATIONS)
  val shadowRightY = FloatArray(MAX_STATIONS)
  val shadowLift = FloatArray(MAX_STATIONS)

  var ribbonWidthPx: Float = 0f
  var ribbonThicknessPx: Float = 0f
  var dropLengthPx: Float = 0f
  var swaySpanPx: Float = 0f
  var biasCutPx: Float = 0f
  var anchorHandoffGapPx: Float = 0f
  var anchorRootXLocal: Float = 0f
  var headbandInnerFootXLocal: Float = 0f
  var maxExitArchHeightPx: Float = 0f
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
  var minWallClearancePx: Float = 0f

  val sidePaint =
    AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
      style = AndroidPaint.Style.FILL
    }
  val paint =
    AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
      style = AndroidPaint.Style.FILL_AND_STROKE
      strokeWidth = 0.25f
      strokeJoin = AndroidPaint.Join.ROUND
    }
  val ribPaint =
    AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
      style = AndroidPaint.Style.STROKE
      strokeCap = AndroidPaint.Cap.BUTT
    }
  val selvagePaint =
    AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
      style = AndroidPaint.Style.STROKE
      strokeCap = AndroidPaint.Cap.BUTT
      strokeJoin = AndroidPaint.Join.MITER
    }
  val microPaint =
    AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.FILTER_BITMAP_FLAG).apply {
      style = AndroidPaint.Style.FILL
      isDither = true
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
    archExitIdx = 0
    foldStartIdx = 0
    rimSeedIdx = 0
    drapeStartIdx = 0
    extCount = 0
    leadCount = 0
    pageShadowCount = 0
    extRibCount = 0
    leadRibCount = 0
    extSelvageCount = 0
    leadSelvageCount = 0
    shadowPointCount = 0
    anchorHandoffGapPx = 0f
    maxExitArchHeightPx = 0f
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
    minWallClearancePx = 0f
    leadRibSegStart.fill(-1)
    leadRibSegCount.fill(0)
    extRibSegStart.fill(-1)
    extRibSegCount.fill(0)
  }

  companion object {
    const val MAX_STATIONS = 104
    const val MAX_EXT_QUADS = 340
    const val MAX_LEAD_QUADS = 220
    const val MAX_RIBS = 640
  }
}

/**
 * Verifiable mathematical, volumetric, and silhouette-integrity diagnostics for the 3D grosgrain ribbon.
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
  val maxExitArchHeightPx: Float,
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
  val minWallClearancePx: Float,
  val ribLineCount: Int,
  val pageShadowQuadCount: Int,
  val hasNonFiniteCoordinate: Boolean,
  val exteriorDrawsAfterOuterShell: Boolean,
)

/**
 * Procedural 3D grosgrain bookmark ribbon. The centerline follows the path a physical ribbon
 * takes, so painter's-order partitions can occlude it correctly without a depth buffer:
 * 1. Anchored behind/under the woven headband, seated on the top page cut.
 * 2. A low exit arch that stays below the board rim silhouette, then settles flat on the pages.
 * 3. A seated diagonal glide across the cream top cut, then a flat quarter-turn on the pages so
 *    the ribbon approaches the front board rim perpendicular to it, width already across X.
 * 4. A rim crossing that actually passes over the board top edge: the approach climbs the
 *    overhang gap, crests above the rim, wraps the outer corner on a small radius, and only then
 *    becomes the exterior partition (drawn after the shell). Everything before the crest is the
 *    lead partition (drawn before the shell), so the front cover occludes it in front views.
 * 5. Drapes 20-25% down the upper-right front cover at full constant width with UV-locked
 *    transverse grosgrain ribs, woven selvage edges, soft contact shadow, and a subtle diagonal tip.
 */
internal object BookStage3dRibbonGeometry {
  private const val EXIT_ARCH_STEPS = 12
  private const val UNDER_HEADBAND_STEPS = 4
  private const val GLIDE_STEPS = 14
  private const val TURN_STEPS = 10
  private const val APPROACH_STEPS = 8
  private const val DRAPE_STEPS = 24
  private const val MICRO_SLUB_TILE_SIZE = 48

  // Studio key light direction from BookStage3dLighting (-X, -Y, -Z)
  private const val SHADOW_SHIFT_X_PER_LIFT = 0.62f
  private const val SHADOW_SHIFT_Y_PER_LIFT = 0.72f
  private const val PAGE_SHADOW_DX_PER_H = 0.24f
  private const val PAGE_SHADOW_DZ_PER_H = 0.16f
  private val PAGE_SHADOW_THRESHOLDS = floatArrayOf(0.0f, 0.22f, 0.48f, 0.76f)
  private val PAGE_SHADOW_WIDTH_MULS = floatArrayOf(1.24f, 1.08f, 0.92f, 0.74f)
  private val PAGE_SHADOW_EXPAND_DPS = floatArrayOf(1.55f, 0.85f, 0.35f, 0.08f)
  private val PAGE_SHADOW_ALPHA_WEIGHTS = floatArrayOf(0.20f, 0.24f, 0.26f, 0.22f)
  private val PAGE_SHADOW_COLORS = intArrayOf(0x1A120B, 0x181009, 0x150E08, 0x140D07)

  // Subtle zero-mean cotton/silk warp slub grain overlaid quietly alongside crisp 3D UV ribs
  private val subtleWarpGrainShader: BitmapShader? by lazy {
    runCatching {
      val s = MICRO_SLUB_TILE_SIZE
      val pixels = IntArray(s * s)
      for (y in 0 until s) {
        for (x in 0 until s) {
          var h = (x * 0x1B873593) xor (y * 0x85EBCA6B.toInt())
          h = h xor (h ushr 13)
          h *= 0xC2B2AE35.toInt()
          val tooth = (((h ushr 24) and 0xFF) / 127.5f - 1f)
          val warp = sin((x.toFloat() / s.toFloat()) * 2f * PI.toFloat() * 16f) * 0.35f
          val v = (warp + tooth * 0.65f).coerceIn(-1f, 1f)
          if (v >= 0f) {
            val a = (v * 11f).roundToInt().coerceIn(0, 11)
            pixels[y * s + x] = AndroidColor.argb(a, 255, 250, 240)
          } else {
            val a = (-v * 10f).roundToInt().coerceIn(0, 10)
            pixels[y * s + x] = AndroidColor.argb(a, 22, 16, 12)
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
    endInsetDp: Float = 14.5f,
  ): RibbonDimensionSpec {
    val safeDensity = densityScale.coerceAtLeast(0.5f)
    val coverW = projection.widthPx
    val coverH = projection.heightPx
    val pageBlockDepth =
      (projection.thicknessPx - projection.frontBoardThicknessPx - projection.backBoardThicknessPx)
        .coerceAtLeast(2f)
    val isTiny = coverW < 92f * safeDensity

    // Lush grosgrain presence (balanced ~31% page depth, clearly wider than R1 and clear of cover titles)
    val widthPx =
      if (isTiny) {
        (pageBlockDepth * 0.32f).coerceIn(4.8f * safeDensity, 7.0f * safeDensity).coerceAtMost(coverW * 0.10f)
      } else {
        (pageBlockDepth * 0.31f).coerceIn(7.2f * safeDensity, 10.4f * safeDensity).coerceAtMost(coverW * 0.070f)
      }

    // Perceptible but delicate woven grosgrain textile thickness (~0.5-0.6 mm physical feel)
    val thicknessPx =
      ((if (isTiny) 0.30f else 0.46f) * safeDensity)
        .coerceIn(0.26f * safeDensity, 0.56f * safeDensity)

    // Preserved editorial drape length (~22.5% of front cover height, inside 20-25% range)
    val dropHeightPx = (coverH * 0.225f).coerceIn(widthPx * 3.1f, coverH * 0.25f)
    val swayAmpPx = (if (isTiny) 1.15f else 2.55f) * safeDensity
    val biasCutPx = (if (isTiny) 1.8f else 2.9f) * safeDensity
    // Positioned cleanly before the 16.dp rounded fore-edge corner
    val endInsetPx = ((if (isTiny) 5.5f else endInsetDp) * safeDensity).coerceIn(widthPx * 0.55f, coverW * 0.24f)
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

  private fun cubicBezier(p0: Float, p1: Float, p2: Float, p3: Float, t: Float): Float {
    val u = 1f - t
    val u2 = u * u
    val t2 = t * t
    return u2 * u * p0 + 3f * u2 * t * p1 + 3f * u * t2 * p2 + t2 * t * p3
  }

  fun populate(
    projection: BookStage3dProjection,
    densityScale: Float,
    scratch: StageRibbonQuadScratch,
    endInsetDp: Float = 14.5f,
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
    val maxFrontX = halfW - halfRW - 1.5f * safeDensity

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

    // 1. Exact headband geometry matching BookStage3dProjection.kt
    val rimEdgeX = -halfW + projection.spineRadiusPx
    val pageCornerCx = pageLeftX + projection.pageSpineRadiusX
    val throatEdgeX = max(rimEdgeX, pageCornerCx)
    val cordWidthMax =
      (projection.overhangVertPx * 1.72f + projection.thicknessPx * 0.036f).coerceIn(
        2.0f,
        min(projection.overhangVertPx * 2.65f, max(3.0f, projection.pageBlockWidthPx * 0.064f)),
      )
    val headbandInnerFootX = (throatEdgeX + cordWidthMax).coerceAtMost(dropCenterX - 18f * safeDensity)
    // Root securely behind & under the woven headband pocket
    val xRoot = (throatEdgeX + cordWidthMax * 0.28f).coerceAtMost(headbandInnerFootX - 0.8f * safeDensity)
    scratch.anchorRootXLocal = xRoot
    scratch.headbandInnerFootXLocal = headbandInnerFootX

    // Safe Z corridor: the lead starts near the front inner wall behind the headband, glides
    // diagonally deeper across the cream pages, and quarter-turns flat on the page cut so it
    // approaches the front board rim perpendicular to it. The turn radius is bounded by the
    // rear corridor: the full cross-section must stay inside the rear page cut.
    val isUltraThin = pageBlockDepth < rW * 1.65f
    val wallGapAtExit =
      if (isUltraThin) max(0.25f * safeDensity, pageBlockDepth * 0.02f)
      else min(0.20f * safeDensity, pageBlockDepth * 0.015f)
    val safeHalfTopW = if (isUltraThin) min(halfRW, pageBlockDepth * 0.30f) else halfRW
    val rearMargin = (0.85f * safeDensity).coerceAtMost(pageBlockDepth * 0.10f)
    val zBackMaxSafe =
      (zBackInner - safeHalfTopW - halfT - rearMargin)
        .coerceAtLeast(zFrontInner + safeHalfTopW + halfT + 0.10f * safeDensity)
    // Centerline Z at x <= 0: clears front inner wall while leaving >=3.5dp cream margin before z=0 sample
    val zMidMaxForTest = -safeHalfTopW - 3.5f * safeDensity
    val zGlideBase =
      if (zFrontInner + wallGapAtExit + safeHalfTopW <= zMidMaxForTest) {
        zFrontInner + wallGapAtExit + safeHalfTopW
      } else {
        min(zMidMaxForTest, zBackMaxSafe).coerceAtLeast(zFrontInner + safeHalfTopW + 0.20f * safeDensity)
      }
    val zRoot = (zFrontInner + safeHalfTopW + min(0.95f * safeDensity, pageBlockDepth * 0.045f)).coerceAtMost(zBackMaxSafe)
    scratch.minWallClearancePx = (zGlideBase - safeHalfTopW) - zFrontInner

    // Seated centerline height on the page cut: underside rests on the sheets instead of
    // burying half the thickness in the block or hovering above it.
    val ySeat = pageTopY - halfT + 0.02f * safeDensity
    // Low exit arch: peaks above the pages but strictly below the board rim silhouette
    // (arch height is a fraction of the overhang, never a multiple of it).
    val archHeightMax = min(projection.overhangVertPx * 0.46f, 1.05f * safeDensity)
    val yRoot = ySeat
    val yArchPeak = ySeat - archHeightMax
    val xArchEnd = (headbandInnerFootX + min(14.0f * safeDensity, projection.widthPx * 0.095f)).coerceAtMost(dropCenterX - 24f * safeDensity)

    // Flat quarter-turn on the pages: center (xTurnCenter, zGlideBase), radius turnRadius.
    // Starts heading +X at (xTurnCenter, zGlideBase + turnRadius), ends heading -Z at
    // (dropCenterX, zGlideBase), width already across X for the rim crossing and drape.
    val turnRadiusMaxByCorridor = (zBackInner - rearMargin) - (zGlideBase + halfRW)
    val turnRadius =
      min(
        (pageBlockDepth * 0.40f).coerceIn(6.0f * safeDensity, 11.0f * safeDensity),
        turnRadiusMaxByCorridor,
      ).coerceAtLeast(0.8f * safeDensity)
    // On very thin books the turn cannot fit the full width; taper only through the turn so the
    // inner edge keeps a positive radius, then reopen to full width on the approach.
    val hwTurn = min(halfRW, max(0.9f * safeDensity, turnRadius * 0.85f))
    val zTurnStart = zGlideBase + turnRadius
    val xTurnCenter = dropCenterX - turnRadius

    // Rim crossing: crest above the board top edge, then a small-radius wrap around the outer
    // corner (centerline offset wrapRadius from the corner point), then down the front face.
    val boardTopRimAtDrop = boardTopRimYAt(dropCenterX, halfW, halfH, foreRadiusPx)
    val wrapRadius = max(0.50f * safeDensity, halfT + 0.28f * safeDensity)
    val yCrest = boardTopRimAtDrop - wrapRadius
    val zCrest = (zFrontInner + zFrontOuter) * 0.5f
    val restClear = (0.10f * safeDensity).coerceAtLeast(rT * 0.22f)
    val tipRestClear = (0.06f * safeDensity).coerceAtLeast(rT * 0.14f)
    val yDrapeStart = boardTopRimAtDrop + min(spec.dropHeightPx * 0.17f, 9.2f * safeDensity)
    val zDrapeStartCenter = zFrontOuter - restClear - halfT

    var n = 0
    fun addStation(x: Float, y: Float, z: Float, halfW: Float, s: Float, lift: Float, pageH: Float, underHeadband: Boolean) {
      if (n >= StageRibbonQuadScratch.MAX_STATIONS) return
      scratch.stX[n] = x
      scratch.stY[n] = y
      scratch.stZ[n] = z
      scratch.stHalfW[n] = halfW
      scratch.stS[n] = s
      scratch.stLift[n] = lift
      scratch.stPageHeight[n] = pageH
      scratch.stIsUnderHeadband[n] = underHeadband
      scratch.stArcLen[n] =
        if (n == 0) 0f
        else {
          val dx = x - scratch.stX[n - 1]
          val dy = y - scratch.stY[n - 1]
          val dz = z - scratch.stZ[n - 1]
          scratch.stArcLen[n - 1] + sqrt(dx * dx + dy * dy + dz * dz)
        }
      n++
    }

    var minLeadZ = Float.MAX_VALUE
    var maxLeadZ = -Float.MAX_VALUE
    var maxLeadLoft = 0f
    var maxArchH = 0f

    // Stage 1a: Tucked root -> exact headband boundary station -> airy rounded bridge arch
    // Splitting directly at headbandInnerFootX ensures seamless emergence from under the headband
    // with zero flat cut and zero bleed over the woven stripes.
    val archSpanX = (xArchEnd - xRoot).coerceAtLeast(1e-4f)
    val tBoundary = ((headbandInnerFootX - xRoot) / archSpanX).coerceIn(0.05f, 0.90f)
    fun addArchStation(t: Float, underHeadband: Boolean) {
      val x = xRoot + (xArchEnd - xRoot) * t
      val z = zRoot + (zGlideBase - zRoot) * (t * t * (3f - 2f * t))
      val archCurve = sin(t * PI.toFloat()).let { it * it }
      val y = yRoot + (yArchPeak - yRoot) * archCurve
      val hAbovePages = (pageTopY - y).coerceAtLeast(0f)
      if (hAbovePages > maxArchH) maxArchH = hAbovePages
      if (hAbovePages > maxLeadLoft) maxLeadLoft = hAbovePages
      if (z < minLeadZ) minLeadZ = z
      if (z > maxLeadZ) maxLeadZ = z
      addStation(x, y, z, safeHalfTopW, t * 0.14f, hAbovePages, hAbovePages, underHeadband)
    }
    for (k in 0 until UNDER_HEADBAND_STEPS) {
      val t = tBoundary * (k.toFloat() / UNDER_HEADBAND_STEPS.toFloat())
      addArchStation(t, underHeadband = true)
    }
    // Exact shared boundary station at headbandInnerFootX (ends last under-headband seg, starts first over-page seg)
    addArchStation(tBoundary, underHeadband = false)
    val overArchSteps = EXIT_ARCH_STEPS - 3
    for (k in 1..overArchSteps) {
      val t = tBoundary + (1f - tBoundary) * (k.toFloat() / (overArchSteps + 1).toFloat())
      addArchStation(t, underHeadband = false)
    }

    // Stage 1b: Seated diagonal glide across the cream top pages, from the front-wall corridor
    // to the turn entry depth. The diagonal begins past x = +10dp so the mid-page gradient
    // reference at x=0 stays clear, and its smoothstep ends with zero slope so the glide hands
    // off to the flat turn heading exactly +X.
    scratch.archExitIdx = n
    val glideSpanX = xTurnCenter - xArchEnd
    val seatHeight = (pageTopY - ySeat).coerceAtLeast(0f)
    for (i in 0 until GLIDE_STEPS) {
      val t = i.toFloat() / GLIDE_STEPS.toFloat()
      val x = xArchEnd + glideSpanX * t
      val diagStart = 10.0f * safeDensity
      val rawDiag = ((x - diagStart) / (xTurnCenter - diagStart).coerceAtLeast(1f)).coerceIn(0f, 1f)
      val inwardRamp = rawDiag * rawDiag * (3f - 2f * rawDiag)
      val z = zGlideBase + (zTurnStart - zGlideBase) * inwardRamp
      if (z < minLeadZ) minLeadZ = z
      if (z > maxLeadZ) maxLeadZ = z
      val hw = safeHalfTopW + (hwTurn - safeHalfTopW) * (inwardRamp * inwardRamp)
      addStation(x, ySeat, z, hw, 0.14f + t * 0.20f, seatHeight, seatHeight, false)
    }

    // Stage 1c: Flat quarter-turn on the page cut. Normal stays up, width rotates in the page
    // plane from across-Z to across-X, so there is no twist to compensate later.
    for (i in 0..TURN_STEPS) {
      val t = i.toFloat() / TURN_STEPS.toFloat()
      val theta = t * (PI.toFloat() * 0.5f)
      val x = xTurnCenter + turnRadius * sin(theta)
      val z = zGlideBase + turnRadius * cos(theta)
      if (z < minLeadZ) minLeadZ = z
      if (z > maxLeadZ) maxLeadZ = z
      addStation(x, ySeat, z, hwTurn, 0.34f + t * 0.10f, seatHeight, seatHeight, false)
    }
    scratch.topLeadBowSpanZPx = if (minLeadZ <= maxLeadZ) maxLeadZ - minLeadZ else 0f
    scratch.topLeadMaxYLoftPx = maxLeadLoft
    scratch.maxExitArchHeightPx = maxArchH

    // Stage 1d: Approach climbing the overhang gap to the rim crest. Cubic Bezier in the YZ
    // plane at x = dropCenterX, horizontal tangents at both ends, z crossing delayed so the
    // centerline is already above the rim before it enters the board's z range: it passes over
    // the board top edge instead of tunneling through the board volume.
    for (i in 1 until APPROACH_STEPS) {
      val t = i.toFloat() / APPROACH_STEPS.toFloat()
      val y = cubicBezier(ySeat, ySeat, yCrest, yCrest, t)
      val z = cubicBezier(
        zGlideBase,
        zFrontInner + 2.4f * safeDensity,
        zFrontInner + 0.7f * safeDensity,
        zCrest,
        t,
      )
      val pageH = (pageTopY - y).coerceAtLeast(0f)
      val hw = hwTurn + (halfRW - hwTurn) * (t * t * (3f - 2f * t))
      addStation(dropCenterX, y, z, hw, 0.44f + t * 0.08f, pageH, pageH, false)
    }

    // Stage 2: Rim crest + corner wrap. The crest station is the partition boundary: segments
    // before it are lead (occluded by the front cover in front views), segments from it on are
    // exterior (painted after the shell, visible over the rim and down the cover).
    scratch.foldStartIdx = n
    scratch.rimSeedIdx = n
    scratch.maxCornerCrestProtrusionPx = boardTopRimAtDrop - (yCrest - halfT)
    addStation(
      dropCenterX, yCrest, zCrest, halfRW, 0.52f,
      max(0f, zFrontOuter - (zCrest + halfT)), (pageTopY - yCrest).coerceAtLeast(0f), false,
    )
    // Horizontal run over the board top edge to the corner arc start.
    for (i in 1..2) {
      val t = i.toFloat() / 3f
      val z = zCrest + (zFrontOuter - zCrest) * t
      addStation(
        dropCenterX, yCrest, z, halfRW, 0.52f + t * 0.02f,
        max(0f, zFrontOuter - (z + halfT)), (pageTopY - yCrest).coerceAtLeast(0f), false,
      )
    }
    // Quarter arc around the outer corner point (rim, zFrontOuter) at centerline radius
    // wrapRadius: inner face clears the corner by wrapRadius - halfT everywhere.
    for (i in 0..5) {
      val t = i.toFloat() / 5f
      val theta = t * (PI.toFloat() * 0.5f)
      val y = boardTopRimAtDrop - wrapRadius * cos(theta)
      val z = zFrontOuter - wrapRadius * sin(theta)
      addStation(
        dropCenterX, y, z, halfRW, 0.54f + t * 0.03f,
        max(0f, zFrontOuter - (z + halfT)), (pageTopY - y).coerceAtLeast(0f), false,
      )
    }
    // Short vertical settle from the corner arc to the drape rest clearance.
    for (i in 1..3) {
      val t = i.toFloat() / 4f
      val y = boardTopRimAtDrop + (yDrapeStart - boardTopRimAtDrop) * t
      val z = (zFrontOuter - wrapRadius) + (zDrapeStartCenter - (zFrontOuter - wrapRadius)) * (t * t * (3f - 2f * t))
      addStation(
        dropCenterX, y, z, halfRW, 0.57f + t * 0.03f,
        max(0f, zFrontOuter - (z + halfT)), 0f, false,
      )
    }

    // Stage 3: Full-width organic S-curve tail draping softly down the front cover (20-25% cover height)
    scratch.drapeStartIdx = n
    val yTipBase = -halfH + spec.dropHeightPx - spec.biasCutPx * 0.45f
    val gentleBillow = (0.09f * safeDensity).coerceAtLeast(rT * 0.20f)
    var minDrapeX = Float.MAX_VALUE
    var maxDrapeX = -Float.MAX_VALUE
    var maxDrapeInnerLift = 0f

    for (i in 0..DRAPE_STEPS) {
      val t = i.toFloat() / DRAPE_STEPS.toFloat()
      val y = yDrapeStart + (yTipBase - yDrapeStart) * t
      val eased = t * t * (3f - 2f * t)
      // Organic gravity-fed S-sway preserving the approved front silhouette
      val swayEnvelope = sin(t * PI.toFloat() * 0.85f).coerceAtLeast(0f) * 0.55f + 0.45f * t
      val swayX = -sin(t * 1.72f * PI.toFloat()) * spec.swayAmpPx * swayEnvelope
      val x = (dropCenterX + swayX).coerceIn(-halfW + halfRW + 2f * safeDensity, maxFrontX)
      if (x < minDrapeX) minDrapeX = x
      if (x > maxDrapeX) maxDrapeX = x
      val wave = sin(t * 1.55f * PI.toFloat())
      val innerLift =
        (restClear * (1f - eased) + tipRestClear * eased) +
          wave * wave * gentleBillow * (1f - 0.52f * t)
      if (innerLift > maxDrapeInnerLift) maxDrapeInnerLift = innerLift
      val zCenter = zFrontOuter - innerLift - halfT
      addStation(x, y, zCenter, halfRW, 0.60f + t * 0.40f, innerLift, 0f, false)
    }
    scratch.stationCount = n
    scratch.swaySpanPx = if (minDrapeX <= maxDrapeX) maxDrapeX - minDrapeX else 0f
    scratch.maxDrapeLiftPx = maxDrapeInnerLift
    scratch.tipLiftPx = if (n > 0) scratch.stLift[n - 1] else 0f

    // 2. Smooth unit tangents across unified centerline
    for (i in 0 until n) {
      val prev = max(0, i - 1)
      val next = min(n - 1, i + 1)
      val tx = scratch.stX[next] - scratch.stX[prev]
      val ty = scratch.stY[next] - scratch.stY[prev]
      val tz = scratch.stZ[next] - scratch.stZ[prev]
      val tLen = sqrt(tx * tx + ty * ty + tz * tz).coerceAtLeast(1e-5f)
      scratch.stTx[i] = tx / tLen
      scratch.stTy[i] = ty / tLen
      scratch.stTz[i] = tz / tLen
    }

    // 3. Seed true rotation-minimizing parallel transport (Bishop frame) at the front drape entry:
    //    W_seed = (-1, 0, 0) locks width squarely along the front cover board, then transports backward
    //    smoothly through the rim wrap, approach, flat turn, glide, and arch to the headband root.
    val seed = scratch.drapeStartIdx.coerceIn(0, max(0, n - 1))
    run {
      val tx = scratch.stTx[seed]; val ty = scratch.stTy[seed]; val tz = scratch.stTz[seed]
      var wx = -1f; var wy = 0f; var wz = 0f
      val dWT = wx * tx + wy * ty + wz * tz
      wx -= tx * dWT; wy -= ty * dWT; wz -= tz * dWT
      val wLen = sqrt(wx * wx + wy * wy + wz * wz).coerceAtLeast(1e-5f)
      wx /= wLen; wy /= wLen; wz /= wLen
      // N = W x T -> (-1,0,0) x (0,1,0) = (0,0,-1) FORWARD on front cover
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
        var ax = t0y * t1z - t0z * t1y
        var ay = t0z * t1x - t0x * t1z
        var az = t0x * t1y - t0y * t1x
        val aLen = sqrt(ax * ax + ay * ay + az * az)
        if (aLen > 1e-6f) {
          ax /= aLen; ay /= aLen; az /= aLen
          val sinA = aLen.coerceIn(-1f, 1f)
          val oneMinusC = 1f - dotT
          val kDotN = ax * n0x + ay * n0y + az * n0z
          val cx = ay * n0z - az * n0y
          val cy = az * n0x - ax * n0z
          val cz = ax * n0y - ay * n0x
          nx = n0x * dotT + cx * sinA + ax * kDotN * oneMinusC
          ny = n0y * dotT + cy * sinA + ay * kDotN * oneMinusC
          nz = n0z * dotT + cz * sinA + az * kDotN * oneMinusC
        }
      }
      val dNT = nx * t1x + ny * t1y + nz * t1z
      nx -= t1x * dNT; ny -= t1y * dNT; nz -= t1z * dNT
      val nLen = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
      nx /= nLen; ny /= nLen; nz /= nLen
      var wx = t1y * nz - t1z * ny
      var wy = t1z * nx - t1x * nz
      var wz = t1x * ny - t1y * nx
      val wLen = sqrt(wx * wx + wy * wy + wz * wz).coerceAtLeast(1e-5f)
      wx /= wLen; wy /= wLen; wz /= wLen
      val prevDotW = wx * scratch.stWx[fromIdx] + wy * scratch.stWy[fromIdx] + wz * scratch.stWz[fromIdx]
      if (prevDotW < 0f) {
        // Flip W and N together so the frame stays right-handed (N = W x T).
        wx = -wx; wy = -wy; wz = -wz
        nx = -nx; ny = -ny; nz = -nz
      }
      scratch.stNx[toIdx] = nx; scratch.stNy[toIdx] = ny; scratch.stNz[toIdx] = nz
      scratch.stWx[toIdx] = wx; scratch.stWy[toIdx] = wy; scratch.stWz[toIdx] = wz
    }

    for (i in seed + 1 until n) transportFrame(i - 1, i)
    for (i in seed - 1 downTo 0) transportFrame(i + 1, i)

    // No holonomy compensation needed: the centerline turns flat on the pages and crosses the
    // rim in the YZ plane, so parallel transport from the drape seed already yields a ribbon
    // seated flat on the page cut (normal up) with width across X at the crest and drape.
    val foldStart = scratch.foldStartIdx.coerceIn(0, max(0, n - 1))
    val drapeStart = scratch.drapeStartIdx.coerceIn(foldStart, max(0, n - 1))

    // Post-transport full cross-section rear corridor guard (no abrupt vertex clipping):
    // If any station's full width + half-thickness extent protrudes past zBackInner - rearMargin,
    // apply a smooth C2 raised-cosine bell shift along -Z preserving width, thickness & continuity.
    val rearSafeLimit = zBackInner - rearMargin
    var maxRearExcess = 0f
    var rearPeakIdx = -1
    for (i in 0 until drapeStart) {
      val hw = scratch.stHalfW[i]
      val zRearExtent =
        scratch.stZ[i] + abs(scratch.stWz[i]) * hw + abs(scratch.stNz[i]) * halfT
      val excess = zRearExtent - rearSafeLimit
      if (excess > maxRearExcess) {
        maxRearExcess = excess
        rearPeakIdx = i
      }
    }
    if (maxRearExcess > 0.001f && rearPeakIdx in 1 until drapeStart) {
      val leftSpan = max(4, rearPeakIdx).toFloat()
      val rightSpan = max(4, drapeStart - rearPeakIdx).toFloat()
      val shiftAmp = maxRearExcess + 0.02f * safeDensity
      for (i in 1 until drapeStart) {
        val d = i - rearPeakIdx
        val u = if (d < 0) (-d).toFloat() / leftSpan else d.toFloat() / rightSpan
        if (u < 1f) {
          val w = 0.5f * (1f + cos(u * PI.toFloat()))
          scratch.stZ[i] -= shiftAmp * (w * w)
        }
      }
      // Refresh unit tangents and re-orthonormalize frames after the smooth C2 Z shift
      for (i in 0 until min(n, drapeStart + 1)) {
        val prev = max(0, i - 1)
        val next = min(n - 1, i + 1)
        val tx = scratch.stX[next] - scratch.stX[prev]
        val ty = scratch.stY[next] - scratch.stY[prev]
        val tz = scratch.stZ[next] - scratch.stZ[prev]
        val tLen = sqrt(tx * tx + ty * ty + tz * tz).coerceAtLeast(1e-5f)
        val utx = tx / tLen; val uty = ty / tLen; val utz = tz / tLen
        scratch.stTx[i] = utx; scratch.stTy[i] = uty; scratch.stTz[i] = utz
        var wx = scratch.stWx[i]; var wy = scratch.stWy[i]; var wz = scratch.stWz[i]
        val dWT = wx * utx + wy * uty + wz * utz
        wx -= utx * dWT; wy -= uty * dWT; wz -= utz * dWT
        val wLen = sqrt(wx * wx + wy * wy + wz * wz).coerceAtLeast(1e-5f)
        wx /= wLen; wy /= wLen; wz /= wLen
        var nx = wy * utz - wz * uty
        var ny = wz * utx - wx * utz
        var nz = wx * uty - wy * utx
        val nLen = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
        nx /= nLen; ny /= nLen; nz /= nLen
        scratch.stWx[i] = wx; scratch.stWy[i] = wy; scratch.stWz[i] = wz
        scratch.stNx[i] = nx; scratch.stNy[i] = ny; scratch.stNz[i] = nz
      }
    }

    // Continuity & self-intersection diagnostics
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
        if (i < scratch.foldStartIdx) leadSelfInt++ else extSelfInt++
      }
    }
    scratch.maxTangentTurnRad = maxTTurn
    scratch.maxWidthTurnRad = maxWTurn
    scratch.minNormalContinuityDot = minNDot
    scratch.leadSelfIntersectionCount = leadSelfInt
    scratch.extSelfIntersectionCount = extSelfInt
    scratch.anchorHandoffGapPx = 0f

    // 4. Record height-aware cast shadow quads strictly on the flat cream top cut starting at the
    //    exact headband inner foot (zero flat slab hidden behind the headband, zero floating corner disc).
    val pageFlatMaxX = (halfW - foreRadiusPx - 0.6f * safeDensity).coerceAtLeast(pageLeftX + 4f * safeDensity)
    var hbBoundaryIdx = 0
    for (i in 0 until n) {
      if (!scratch.stIsUnderHeadband[i]) {
        hbBoundaryIdx = i
        break
      }
    }
    var pShCount = 0
    val archSpan = max(1, scratch.archExitIdx - hbBoundaryIdx).toFloat()
    val foldEndIdx = scratch.foldStartIdx
    for (i in hbBoundaryIdx until foldEndIdx) {
      val x0 = scratch.stX[i]
      val x1 = scratch.stX[i + 1]
      if (x0 >= pageFlatMaxX) break
      val h0 = scratch.stPageHeight[i]
      val h1 = scratch.stPageHeight[i + 1]
      if (h0 < 0.04f && h1 < 0.04f) continue
      val hw0 = scratch.stHalfW[i]; val hw1 = scratch.stHalfW[i + 1]
      val sx0 = h0 * PAGE_SHADOW_DX_PER_H + 0.08f * safeDensity
      val sz0 = h0 * PAGE_SHADOW_DZ_PER_H + 0.02f * safeDensity
      val sx1 = h1 * PAGE_SHADOW_DX_PER_H + 0.08f * safeDensity
      val sz1 = h1 * PAGE_SHADOW_DZ_PER_H + 0.02f * safeDensity
      val shY = pageTopY - 0.02f * safeDensity

      val l0x = (x0 + scratch.stWx[i] * hw0 + sx0).coerceIn(pageLeftX, pageFlatMaxX)
      val l0z = (scratch.stZ[i] + scratch.stWz[i] * hw0 + sz0).coerceIn(zFrontInner, zBackInner - 0.3f * safeDensity)
      val r0x = (x0 - scratch.stWx[i] * hw0 + sx0).coerceIn(pageLeftX, pageFlatMaxX)
      val r0z = (scratch.stZ[i] - scratch.stWz[i] * hw0 + sz0).coerceIn(zFrontInner, zBackInner - 0.3f * safeDensity)
      val l1x = (x1 + scratch.stWx[i + 1] * hw1 + sx1).coerceIn(pageLeftX, pageFlatMaxX)
      val l1z = (scratch.stZ[i + 1] + scratch.stWz[i + 1] * hw1 + sz1).coerceIn(zFrontInner, zBackInner - 0.3f * safeDensity)
      val r1x = (x1 - scratch.stWx[i + 1] * hw1 + sx1).coerceIn(pageLeftX, pageFlatMaxX)
      val r1z = (scratch.stZ[i + 1] - scratch.stWz[i + 1] * hw1 + sz1).coerceIn(zFrontInner, zBackInner - 0.3f * safeDensity)

      scratch.pSh0x[pShCount] = screenX(worldX(l0x, shY, l0z), worldZ(l0x, shY, l0z))
      scratch.pSh0y[pShCount] = screenY(worldY(l0x, shY, l0z), worldZ(l0x, shY, l0z))
      scratch.pSh1x[pShCount] = screenX(worldX(r0x, shY, r0z), worldZ(r0x, shY, r0z))
      scratch.pSh1y[pShCount] = screenY(worldY(r0x, shY, r0z), worldZ(r0x, shY, r0z))
      scratch.pSh2x[pShCount] = screenX(worldX(r1x, shY, r1z), worldZ(r1x, shY, r1z))
      scratch.pSh2y[pShCount] = screenY(worldY(r1x, shY, r1z), worldZ(r1x, shY, r1z))
      scratch.pSh3x[pShCount] = screenX(worldX(l1x, shY, l1z), worldZ(l1x, shY, l1z))
      scratch.pSh3y[pShCount] = screenY(worldY(l1x, shY, l1z), worldZ(l1x, shY, l1z))
      val hAvg = (h0 + h1) * 0.5f
      val rootFade = ((i - hbBoundaryIdx + 0.35f) / 3.2f).coerceIn(0f, 1f)
      val cornerFade = ((pageFlatMaxX - x1) / (6.5f * safeDensity)).coerceIn(0f, 1f)
      val foldEndFade = ((foldEndIdx - 1 - i).toFloat() / 3.5f).coerceIn(0.08f, 1f)
      val archU = ((i - hbBoundaryIdx).toFloat() / archSpan).coerceIn(0f, 1f)
      val archBoost = 1f + sin(archU * PI.toFloat()).let { it * it } * 0.35f
      val heightFactor = (hAvg / (2.5f * safeDensity)).coerceIn(0f, 1f)
      scratch.pShAlphaMul[pShCount] =
        ((0.30f + 0.70f * heightFactor) * archBoost * rootFade * min(cornerFade, foldEndFade)).coerceIn(0f, 1.35f)
      pShCount++
    }
    scratch.pageShadowCount = pShCount

    // 5. Record front-cover contact shadow polyline in local 2D space, tracing only the part
    //    of the ribbon actually in front of the cover (vertical settle + drape). The crest and
    //    corner wrap cast no cover shadow: they are over the rim, not on the cloth.
    var shCount = 0
    for (i in scratch.foldStartIdx until n) {
      if (scratch.stY[i] < boardTopRimAtDrop + 0.8f * safeDensity) continue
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

    fun emitLeadQuad(
      ax: Float, ay: Float, az: Float,
      bx: Float, by: Float, bz: Float,
      cx: Float, cy: Float, cz: Float,
      dx: Float, dy: Float, dz: Float,
      lnx: Float, lny: Float, lnz: Float,
      role: RibbonQuadRole,
      segIdx: Int,
      sMid: Float,
      underHeadband: Boolean,
    ): Int {
      val idx = scratch.leadCount
      if (idx >= StageRibbonQuadScratch.MAX_LEAD_QUADS) return -1
      val awx = worldX(ax, ay, az); val awy = worldY(ax, ay, az); val awz = worldZ(ax, ay, az)
      val bwx = worldX(bx, by, bz); val bwy = worldY(bx, by, bz); val bwz = worldZ(bx, by, bz)
      val cwx = worldX(cx, cy, cz); val cwy = worldY(cx, cy, cz); val cwz = worldZ(cx, cy, cz)
      val dwx = worldX(dx, dy, dz); val dwy = worldY(dx, dy, dz); val dwz = worldZ(dx, dy, dz)
      val nwx = worldX(lnx, lny, lnz); val nwy = worldY(lnx, lny, lnz); val nwz = worldZ(lnx, lny, lnz)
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
      scratch.leadSegIdx[idx] = segIdx
      scratch.leadS[idx] = sMid
      scratch.leadUnderHeadband[idx] = underHeadband
      // Strict positive-winding culling eliminates degenerate/edge-on filament slivers
      scratch.leadIsVisible[idx] = facing > 0.010f && signedArea2 > 0.04f
      scratch.leadOrder[idx] = idx
      scratch.leadCount = idx + 1
      return idx
    }

    fun emitExtQuad(
      ax: Float, ay: Float, az: Float,
      bx: Float, by: Float, bz: Float,
      cx: Float, cy: Float, cz: Float,
      dx: Float, dy: Float, dz: Float,
      lnx: Float, lny: Float, lnz: Float,
      role: RibbonQuadRole,
      segIdx: Int,
      sMid: Float,
      shadeBias: Float,
    ): Int {
      val idx = scratch.extCount
      if (idx >= StageRibbonQuadScratch.MAX_EXT_QUADS) return -1
      val awx = worldX(ax, ay, az); val awy = worldY(ax, ay, az); val awz = worldZ(ax, ay, az)
      val bwx = worldX(bx, by, bz); val bwy = worldY(bx, by, bz); val bwz = worldZ(bx, by, bz)
      val cwx = worldX(cx, cy, cz); val cwy = worldY(cx, cy, cz); val cwz = worldZ(cx, cy, cz)
      val dwx = worldX(dx, dy, dz); val dwy = worldY(dx, dy, dz); val dwz = worldZ(dx, dy, dz)
      val nwx = worldX(lnx, lny, lnz); val nwy = worldY(lnx, lny, lnz); val nwz = worldZ(lnx, lny, lnz)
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
      scratch.extSegIdx[idx] = segIdx
      scratch.extS[idx] = sMid
      scratch.extShadeBias[idx] = shadeBias
      scratch.extIsVisible[idx] = facing > 0.010f && signedArea2 > 0.04f
      scratch.extOrder[idx] = idx
      scratch.extCount = idx + 1
      return idx
    }

    // 6. Emit closed solid ribbon quads + per-segment outer/inner woven selvage edge lines
    for (i in 0 until n - 1) {
      val hw0 = scratch.stHalfW[i]; val hw1 = scratch.stHalfW[i + 1]
      val sMid = (scratch.stS[i] + scratch.stS[i + 1]) * 0.5f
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
      val oR1z = scratch.stZ[i + 1] - wz1 * hw1 + nz1 * halfT + tz1 * tipShiftR
      val iL1x = scratch.stX[i + 1] + wx1 * hw1 - nx1 * halfT + tx1 * tipShiftL
      val iL1y = scratch.stY[i + 1] + wy1 * hw1 - ny1 * halfT + ty1 * tipShiftL
      val iL1z = scratch.stZ[i + 1] + wz1 * hw1 - nz1 * halfT + tz1 * tipShiftL
      val iR1x = scratch.stX[i + 1] - wx1 * hw1 - nx1 * halfT + tx1 * tipShiftR
      val iR1y = scratch.stY[i + 1] - wy1 * hw1 - ny1 * halfT + ty1 * tipShiftR
      val iR1z = scratch.stZ[i + 1] - wz1 * hw1 - nz1 * halfT + tz1 * tipShiftR

      val mnx = (nx0 + nx1) * 0.5f; val mny = (ny0 + ny1) * 0.5f; val mnz = (nz0 + nz1) * 0.5f
      val mwx = (wx0 + wx1) * 0.5f; val mwy = (wy0 + wy1) * 0.5f; val mwz = (wz0 + wz1) * 0.5f

      // Store exact screen-space selvage segments for BOTH outer & inner faces (drawn only if owning quad renders)
      val uL = 0.06f; val uR = 0.94f
      val osl0x = oL0x + (oR0x - oL0x) * uL; val osl0y = oL0y + (oR0y - oL0y) * uL; val osl0z = oL0z + (oR0z - oL0z) * uL
      val osl1x = oL1x + (oR1x - oL1x) * uL; val osl1y = oL1y + (oR1y - oL1y) * uL; val osl1z = oL1z + (oR1z - oL1z) * uL
      val osr0x = oL0x + (oR0x - oL0x) * uR; val osr0y = oL0y + (oR0y - oL0y) * uR; val osr0z = oL0z + (oR0z - oL0z) * uR
      val osr1x = oL1x + (oR1x - oL1x) * uR; val osr1y = oL1y + (oR1y - oL1y) * uR; val osr1z = oL1z + (oR1z - oL1z) * uR
      scratch.segOutSelL0x[i] = screenX(worldX(osl0x, osl0y, osl0z), worldZ(osl0x, osl0y, osl0z))
      scratch.segOutSelL0y[i] = screenY(worldY(osl0x, osl0y, osl0z), worldZ(osl0x, osl0y, osl0z))
      scratch.segOutSelL1x[i] = screenX(worldX(osl1x, osl1y, osl1z), worldZ(osl1x, osl1y, osl1z))
      scratch.segOutSelL1y[i] = screenY(worldY(osl1x, osl1y, osl1z), worldZ(osl1x, osl1y, osl1z))
      scratch.segOutSelR0x[i] = screenX(worldX(osr0x, osr0y, osr0z), worldZ(osr0x, osr0y, osr0z))
      scratch.segOutSelR0y[i] = screenY(worldY(osr0x, osr0y, osr0z), worldZ(osr0x, osr0y, osr0z))
      scratch.segOutSelR1x[i] = screenX(worldX(osr1x, osr1y, osr1z), worldZ(osr1x, osr1y, osr1z))
      scratch.segOutSelR1y[i] = screenY(worldY(osr1x, osr1y, osr1z), worldZ(osr1x, osr1y, osr1z))

      val isl0x = iL0x + (iR0x - iL0x) * uL; val isl0y = iL0y + (iR0y - iL0y) * uL; val isl0z = iL0z + (iR0z - iL0z) * uL
      val isl1x = iL1x + (iR1x - iL1x) * uL; val isl1y = iL1y + (iR1y - iL1y) * uL; val isl1z = iL1z + (iR1z - iL1z) * uL
      val isr0x = iL0x + (iR0x - iL0x) * uR; val isr0y = iL0y + (iR0y - iL0y) * uR; val isr0z = iL0z + (iR0z - iL0z) * uR
      val isr1x = iL1x + (iR1x - iL1x) * uR; val isr1y = iL1y + (iR1y - iL1y) * uR; val isr1z = iL1z + (iR1z - iL1z) * uR
      scratch.segInSelL0x[i] = screenX(worldX(isl0x, isl0y, isl0z), worldZ(isl0x, isl0y, isl0z))
      scratch.segInSelL0y[i] = screenY(worldY(isl0x, isl0y, isl0z), worldZ(isl0x, isl0y, isl0z))
      scratch.segInSelL1x[i] = screenX(worldX(isl1x, isl1y, isl1z), worldZ(isl1x, isl1y, isl1z))
      scratch.segInSelL1y[i] = screenY(worldY(isl1x, isl1y, isl1z), worldZ(isl1x, isl1y, isl1z))
      scratch.segInSelR0x[i] = screenX(worldX(isr0x, isr0y, isr0z), worldZ(isr0x, isr0y, isr0z))
      scratch.segInSelR0y[i] = screenY(worldY(isr0x, isr0y, isr0z), worldZ(isr0x, isr0y, isr0z))
      scratch.segInSelR1x[i] = screenX(worldX(isr1x, isr1y, isr1z), worldZ(isr1x, isr1y, isr1z))
      scratch.segInSelR1y[i] = screenY(worldY(isr1x, isr1y, isr1z), worldZ(isr1x, isr1y, isr1z))

      if (i < scratch.foldStartIdx) {
        val underHb = scratch.stIsUnderHeadband[i]
        val topIdx =
          emitLeadQuad(
            oL0x, oL0y, oL0z, oR0x, oR0y, oR0z, oR1x, oR1y, oR1z, oL1x, oL1y, oL1z,
            mnx, mny, mnz, RibbonQuadRole.TOP_LEAD_TOP, i, sMid, underHb,
          )
        val innerIdx =
          emitLeadQuad(
            iR0x, iR0y, iR0z, iL0x, iL0y, iL0z, iL1x, iL1y, iL1z, iR1x, iR1y, iR1z,
            -mnx, -mny, -mnz, RibbonQuadRole.TOP_LEAD_INNER, i, sMid, underHb,
          )
        if ((topIdx >= 0 && scratch.leadIsVisible[topIdx]) || (innerIdx >= 0 && scratch.leadIsVisible[innerIdx])) {
          scratch.leadSelvageCount++
        }
        emitLeadQuad(
          iL0x, iL0y, iL0z, oL0x, oL0y, oL0z, oL1x, oL1y, oL1z, iL1x, iL1y, iL1z,
          mwx, mwy, mwz, RibbonQuadRole.TOP_LEAD_SIDE, i, sMid, underHb,
        )
        emitLeadQuad(
          oR0x, oR0y, oR0z, iR0x, iR0y, iR0z, iR1x, iR1y, iR1z, oR1x, oR1y, oR1z,
          -mwx, -mwy, -mwz, RibbonQuadRole.TOP_LEAD_SIDE, i, sMid, underHb,
        )
      } else {
        val isFold = i < scratch.drapeStartIdx
        // Smooth matte-satin sheen rolling over the rim crest + subtle S-crown luster
        val crestSheen =
          if (isFold) {
            sin(((sMid - 0.52f) / 0.08f).coerceIn(0f, 1f) * PI.toFloat()) * 0.085f
          } else {
            sin(((sMid - 0.60f) / 0.40f).coerceIn(0f, 1f) * PI.toFloat()) * 0.025f
          }
        val outerIdx =
          emitExtQuad(
            oL0x, oL0y, oL0z, oR0x, oR0y, oR0z, oR1x, oR1y, oR1z, oL1x, oL1y, oL1z,
            mnx, mny, mnz, RibbonQuadRole.OUTER, i, sMid, crestSheen,
          )
        val innerIdx =
          emitExtQuad(
            iR0x, iR0y, iR0z, iL0x, iL0y, iL0z, iL1x, iL1y, iL1z, iR1x, iR1y, iR1z,
            -mnx, -mny, -mnz, RibbonQuadRole.INNER, i, sMid, 0f,
          )
        if ((outerIdx >= 0 && scratch.extIsVisible[outerIdx]) || (innerIdx >= 0 && scratch.extIsVisible[innerIdx])) {
          scratch.extSelvageCount++
        }
        emitExtQuad(
          iL0x, iL0y, iL0z, oL0x, oL0y, oL0z, oL1x, oL1y, oL1z, iL1x, iL1y, iL1z,
          mwx, mwy, mwz, RibbonQuadRole.SIDE_LEFT, i, sMid, 0f,
        )
        emitExtQuad(
          oR0x, oR0y, oR0z, iR0x, iR0y, iR0z, iR1x, iR1y, iR1z, oR1x, oR1y, oR1z,
          -mwx, -mwy, -mwz, RibbonQuadRole.SIDE_RIGHT, i, sMid, 0f,
        )
        if (isLastTip) {
          val ex = oR1x - oL1x; val ey = oR1y - oL1y; val ez = oR1z - oL1z
          val ncx = ey * nz1 - ez * ny1
          val ncy = ez * nx1 - ex * nz1
          val ncz = ex * ny1 - ey * nx1
          emitExtQuad(
            oL1x, oL1y, oL1z, oR1x, oR1y, oR1z, iR1x, iR1y, iR1z, iL1x, iL1y, iL1z,
            ncx, ncy, ncz, RibbonQuadRole.TIP_END, i, sMid, 0f,
          )
        }
      }
    }

    // 7. True 3D continuous arc-length UV grosgrain transverse ribs grouped monotonically by segment
    //    so each visible face draws ONLY its own ribs in exact back-to-front painter's order.
    val totalArcLen = if (n > 0) scratch.stArcLen[n - 1] else 0f
    val halfRibPitchPx = (if (spec.isTiny) 0.40f else 0.48f) * safeDensity
    var sCursor = halfRibPitchPx * 0.5f
    var seg = 0
    var ribIdx = 0
    while (sCursor < totalArcLen - halfRibPitchPx * 0.4f && seg < n - 1) {
      while (seg < n - 2 && scratch.stArcLen[seg + 1] < sCursor) seg++
      val s0 = scratch.stArcLen[seg]
      val s1 = scratch.stArcLen[seg + 1]
      val span = (s1 - s0).coerceAtLeast(1e-4f)
      val u = ((sCursor - s0) / span).coerceIn(0f, 1f)
      val cx = scratch.stX[seg] + (scratch.stX[seg + 1] - scratch.stX[seg]) * u
      val cy = scratch.stY[seg] + (scratch.stY[seg + 1] - scratch.stY[seg]) * u
      val cz = scratch.stZ[seg] + (scratch.stZ[seg + 1] - scratch.stZ[seg]) * u
      val wx = scratch.stWx[seg] + (scratch.stWx[seg + 1] - scratch.stWx[seg]) * u
      val wy = scratch.stWy[seg] + (scratch.stWy[seg + 1] - scratch.stWy[seg]) * u
      val wz = scratch.stWz[seg] + (scratch.stWz[seg + 1] - scratch.stWz[seg]) * u
      val nx = scratch.stNx[seg] + (scratch.stNx[seg + 1] - scratch.stNx[seg]) * u
      val ny = scratch.stNy[seg] + (scratch.stNy[seg + 1] - scratch.stNy[seg]) * u
      val nz = scratch.stNz[seg] + (scratch.stNz[seg + 1] - scratch.stNz[seg]) * u
      val hw = (scratch.stHalfW[seg] + (scratch.stHalfW[seg + 1] - scratch.stHalfW[seg]) * u) * 0.90f
      val nLen = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
      val unx = nx / nLen; val uny = ny / nLen; val unz = nz / nLen
      val wLen = sqrt(wx * wx + wy * wy + wz * wz).coerceAtLeast(1e-5f)
      val uwx = wx / wLen; val uwy = wy / wLen; val uwz = wz / wLen

      val outX = cx + unx * halfT; val outY = cy + uny * halfT; val outZ = cz + unz * halfT
      val outWx = worldX(outX, outY, outZ); val outWy = worldY(outX, outY, outZ); val outWz = worldZ(outX, outY, outZ)
      val nwx = worldX(unx, uny, unz); val nwy = worldY(unx, uny, unz); val nwz = worldZ(unx, uny, unz)
      val toCamX = -outWx; val toCamY = -outWy; val toCamZ = -safeCamZ - outWz
      val toCamLen = sqrt(toCamX * toCamX + toCamY * toCamY + toCamZ * toCamZ).coerceAtLeast(1e-5f)
      val facing = (nwx * toCamX + nwy * toCamY + nwz * toCamZ) / toCamLen
      if (abs(facing) > 0.015f) {
        val isOuterFacing = facing > 0f
        val sideSign = if (isOuterFacing) 1f else -1f
        val px = cx + unx * (halfT * sideSign); val py = cy + uny * (halfT * sideSign); val pz = cz + unz * (halfT * sideSign)
        val l0x = px + uwx * hw; val l0y = py + uwy * hw; val l0z = pz + uwz * hw
        val r0x = px - uwx * hw; val r0y = py - uwy * hw; val r0z = pz - uwz * hw
        val lum = BookStage3dLighting.directionalLuminance(StageVec3(nwx * sideSign, nwy * sideSign, nwz * sideSign))

        val sx0 = screenX(worldX(l0x, l0y, l0z), worldZ(l0x, l0y, l0z))
        val sy0 = screenY(worldY(l0x, l0y, l0z), worldZ(l0x, l0y, l0z))
        val sx1 = screenX(worldX(r0x, r0y, r0z), worldZ(r0x, r0y, r0z))
        val sy1 = screenY(worldY(r0x, r0y, r0z), worldZ(r0x, r0y, r0z))
        val isCrest = (ribIdx and 1) == 0

        if (seg < scratch.foldStartIdx) {
          if (scratch.leadRibCount < StageRibbonQuadScratch.MAX_RIBS) {
            val ri = scratch.leadRibCount
            if (scratch.leadRibSegStart[seg] < 0) scratch.leadRibSegStart[seg] = ri
            scratch.leadRibSegCount[seg]++
            scratch.leadRib0x[ri] = sx0; scratch.leadRib0y[ri] = sy0
            scratch.leadRib1x[ri] = sx1; scratch.leadRib1y[ri] = sy1
            scratch.leadRibLum[ri] = lum
            scratch.leadRibIsOuter[ri] = isOuterFacing
            scratch.leadRibUnderHeadband[ri] = scratch.stIsUnderHeadband[seg]
            scratch.leadRibIsCrest[ri] = isCrest
            scratch.leadRibCount = ri + 1
          }
        } else if (scratch.extRibCount < StageRibbonQuadScratch.MAX_RIBS) {
          val ri = scratch.extRibCount
          if (scratch.extRibSegStart[seg] < 0) scratch.extRibSegStart[seg] = ri
          scratch.extRibSegCount[seg]++
          scratch.extRib0x[ri] = sx0; scratch.extRib0y[ri] = sy0
          scratch.extRib1x[ri] = sx1; scratch.extRib1y[ri] = sy1
          scratch.extRibLum[ri] = lum
          scratch.extRibIsOuter[ri] = isOuterFacing
          scratch.extRibIsCrest[ri] = isCrest
          scratch.extRibCount = ri + 1
        }
      }
      sCursor += halfRibPitchPx
      ribIdx++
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
        // Tie-break by role ONLY for true coplanar overlaps (<= 0.01f), preserving real Z-ordering
        val swap =
          if (abs(candZ - keyZ) <= 0.01f && candRole != keyRole) {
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


  /**
   * Painter's-order partition for the exterior (crest + wrap + drape): after the outer shell
   * when the front cover faces the camera, and also in the narrow fore-edge grazing band
   * (yaw ~90°) where the drape is seen in profile at the silhouette edge and must not be
   * painted over by the page fore-edge. Spine-side grazing (yaw ~270°) stays behind.
   */
  internal fun exteriorDrawsAfterOuterShell(projection: BookStage3dProjection): Boolean {
    if (projection.frontFace.isVisible) return true
    val n = projection.frontFace.normal3d
    return n.x < -0.90f && n.z <= 0.06f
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
      maxExitArchHeightPx = scratch.maxExitArchHeightPx,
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
      minWallClearancePx = scratch.minWallClearancePx,
      ribLineCount = scratch.leadRibCount + scratch.extRibCount,
      pageShadowQuadCount = scratch.pageShadowCount,
      hasNonFiniteCoordinate = nonFinite,
      exteriorDrawsAfterOuterShell = exteriorDrawsAfterOuterShell(projection),
    )
  }

  /**
   * Soft 4-pass feathered contact shadow tracing the full-width S-drape & diagonal bias tip on the
   * front cover cloth. Stronger calibrated penumbra keeps contact readable even on dark espresso/ink cloth.
   */
  fun DrawScope.renderContactShadow(
    material: BookStageMaterialPalette,
    scratch: StageRibbonQuadScratch,
  ) {
    val count = scratch.shadowPointCount
    if (count < 2) return
    val baseAlpha =
      when (material.themeTone) {
        BookStageThemeTone.PAPER -> 0.28f
        BookStageThemeTone.SEPIA -> 0.30f
        BookStageThemeTone.INK -> 0.38f
      }
    val shadowRgb = Color(0xFF0A0705)
    // Small base shift: the drape rests ~0.1dp off the cloth, so the shadow must hug the
    // ribbon silhouette and only drift with real lift, symmetrically on both edges.
    val baseShiftX = 0.16.dp.toPx()
    val baseShiftY = 0.15.dp.toPx()

    drawIntoCanvas { canvas ->
      val native = canvas.nativeCanvas
      val expandDps = floatArrayOf(1.50f, 0.95f, 0.50f, 0.20f)
      val shiftMuls = floatArrayOf(1.45f, 1.20f, 0.95f, 0.70f)
      val alphaWeights = floatArrayOf(0.20f, 0.28f, 0.38f, 0.54f)
      for (pass in expandDps.indices) {
        val expand = expandDps[pass].dp.toPx()
        val shiftMul = shiftMuls[pass]
        val alpha = (baseAlpha * alphaWeights[pass]).coerceIn(0f, 0.30f)
        scratch.shadowPath.reset()
        for (i in 0 until count) {
          val lift = scratch.shadowLift[i]
          val sx = (baseShiftX + lift * SHADOW_SHIFT_X_PER_LIFT) * shiftMul
          val sy = (baseShiftY + lift * SHADOW_SHIFT_Y_PER_LIFT) * shiftMul
          val px = scratch.shadowLeftX[i] + sx - expand * 0.55f
          val py = scratch.shadowLeftY[i] + sy
          if (i == 0) scratch.shadowPath.moveTo(px, py) else scratch.shadowPath.lineTo(px, py)
        }
        for (i in count - 1 downTo 0) {
          val lift = scratch.shadowLift[i]
          val sx = (baseShiftX + lift * SHADOW_SHIFT_X_PER_LIFT) * shiftMul
          val sy = (baseShiftY + lift * SHADOW_SHIFT_Y_PER_LIFT) * shiftMul
          val px = scratch.shadowRightX[i] + sx + expand * 0.55f
          val py = scratch.shadowRightY[i] + sy + if (i == count - 1) expand * 0.42f else 0f
          scratch.shadowPath.lineTo(px, py)
        }
        scratch.shadowPath.close()
        scratch.shadowPaint.color = shadowRgb.copy(alpha = alpha).toArgb()
        native.drawPath(scratch.shadowPath, scratch.shadowPaint)
      }
    }
  }

  /**
   * Renders the portion of the ribbon tucked strictly beneath/behind the woven headband.
   * Called *before* `renderEndCapWovenHeadband`.
   */
  fun DrawScope.renderLeadUnderHeadband(
    ribbonColor: Color,
    material: BookStageMaterialPalette,
    scratch: StageRibbonQuadScratch,
  ) {
    renderLeadPartition(ribbonColor, material, scratch, drawUnderHeadband = true, drawPageShadows = false)
  }

  /**
   * Renders height-aware cast shadows onto the cream top pages, the elevated exit arch emerging
   * above the headband, the diagonal relaxed flow across the pages, and UV-locked grosgrain ribs.
   * Called *after* `renderEndCapWovenHeadband`.
   */
  fun DrawScope.renderLeadOverPages(
    ribbonColor: Color,
    material: BookStageMaterialPalette,
    scratch: StageRibbonQuadScratch,
  ) {
    renderLeadPartition(ribbonColor, material, scratch, drawUnderHeadband = false, drawPageShadows = true)
  }

  private fun undersidePocketDepth(sMid: Float): Float {
    // Smooth bell deepening gently under the approach/rim wrap (zero cliffs at junctions)
    val u = ((sMid - 0.44f) / 0.24f).coerceIn(0f, 1f)
    val bell = sin(u * PI.toFloat())
    return bell * bell
  }

  private fun DrawScope.renderLeadPartition(
    ribbonColor: Color,
    material: BookStageMaterialPalette,
    scratch: StageRibbonQuadScratch,
    drawUnderHeadband: Boolean,
    drawPageShadows: Boolean,
  ) {
    if (scratch.leadCount == 0) return
    val themeDim = if (material.themeTone == BookStageThemeTone.INK) 0.90f else 1.0f
    val themeShadowBase =
      when (material.themeTone) {
        BookStageThemeTone.PAPER -> 0.14f
        BookStageThemeTone.SEPIA -> 0.16f
        BookStageThemeTone.INK -> 0.20f
      }
    val ribStroke = (0.42.dp.toPx()).coerceIn(0.52f, 1.50f)
    val selStroke = (0.48.dp.toPx()).coerceIn(0.52f, 1.20f)
    val lightRib = lerp(ribbonColor, material.satinSpecularColor, 0.36f)
    val darkRib = lerp(ribbonColor, Color(0xFF140D09), 0.40f)
    val outerSelColor = lerp(ribbonColor, material.satinSpecularColor, 0.28f).copy(alpha = 0.34f * themeDim).toArgb()
    val innerSelColor = lerp(lerp(ribbonColor, Color(0xFF1A130F), 0.16f), material.satinSpecularColor, 0.22f).copy(alpha = 0.24f * themeDim).toArgb()

    drawIntoCanvas { canvas ->
      val native = canvas.nativeCanvas
      val paint = scratch.paint
      val sidePaint = scratch.sidePaint
      val path = scratch.path

      if (drawPageShadows && scratch.pageShadowCount > 1) {
        // 4-pass feathered unified page shadow driven by pShAlphaMul (zero solid grey patch or sharp edge!)
        val count = scratch.pageShadowCount
        var maxMul = 0f
        for (k in 0 until count) {
          val m = scratch.pShAlphaMul[k]
          if (m > maxMul) maxMul = m
        }
        if (maxMul > 0.02f) {
          for (pass in PAGE_SHADOW_THRESHOLDS.indices) {
            val minRatio = PAGE_SHADOW_THRESHOLDS[pass] * maxMul
            var startIdx = -1
            var endIdx = -1
            for (k in 0 until count) {
              if (scratch.pShAlphaMul[k] >= minRatio) {
                if (startIdx < 0) startIdx = k
                endIdx = k
              }
            }
            if (startIdx < 0 || endIdx <= startIdx) continue

            val expandPx = PAGE_SHADOW_EXPAND_DPS[pass].dp.toPx()
            val baseWMul = PAGE_SHADOW_WIDTH_MULS[pass]
            scratch.shadowPath.reset()
            var moved = false
            for (k in startIdx..endIdx) {
              val mNorm = (scratch.pShAlphaMul[k] / maxMul).coerceIn(0f, 1f)
              val taper =
                if (pass >= 2) {
                  val spanEnd = (endIdx - startIdx).coerceAtLeast(1).toFloat()
                  val edgeDist = min(k - startIdx, endIdx - k).toFloat() / min(2.2f, spanEnd * 0.45f).coerceAtLeast(0.5f)
                  edgeDist.coerceIn(0.18f, 1f)
                } else {
                  (0.25f + 0.75f * mNorm)
                }
              val mx = (scratch.pSh0x[k] + scratch.pSh1x[k]) * 0.5f
              val my = (scratch.pSh0y[k] + scratch.pSh1y[k]) * 0.5f
              val dx = scratch.pSh0x[k] - mx
              val dy = scratch.pSh0y[k] - my
              val halfLen = sqrt(dx * dx + dy * dy).coerceAtLeast(1e-4f)
              val extraScale = (expandPx * taper) / halfLen
              val s = baseWMul * (0.65f + 0.35f * taper) + extraScale
              val lx = mx + dx * s
              val ly = my + dy * s
              if (!moved) {
                scratch.shadowPath.moveTo(lx, ly)
                moved = true
              } else {
                scratch.shadowPath.lineTo(lx, ly)
              }
            }
            // Include final segment's closing tip (pSh3 / pSh2) when reaching the last quad
            if (endIdx == count - 1) {
              val lastM = (scratch.pShAlphaMul[endIdx] / maxMul).coerceIn(0f, 1f)
              val taper = if (pass >= 2) 0.18f else (0.25f + 0.75f * lastM)
              val mx = (scratch.pSh3x[endIdx] + scratch.pSh2x[endIdx]) * 0.5f
              val my = (scratch.pSh3y[endIdx] + scratch.pSh2y[endIdx]) * 0.5f
              val dx = scratch.pSh3x[endIdx] - mx
              val dy = scratch.pSh3y[endIdx] - my
              val halfLen = sqrt(dx * dx + dy * dy).coerceAtLeast(1e-4f)
              val s = baseWMul * (0.65f + 0.35f * taper) + (expandPx * taper) / halfLen
              scratch.shadowPath.lineTo(mx + dx * s, my + dy * s)
              scratch.shadowPath.lineTo(mx - dx * s, my - dy * s)
            }
            for (k in endIdx downTo startIdx) {
              val mNorm = (scratch.pShAlphaMul[k] / maxMul).coerceIn(0f, 1f)
              val taper =
                if (pass >= 2) {
                  val spanEnd = (endIdx - startIdx).coerceAtLeast(1).toFloat()
                  val edgeDist = min(k - startIdx, endIdx - k).toFloat() / min(2.2f, spanEnd * 0.45f).coerceAtLeast(0.5f)
                  edgeDist.coerceIn(0.18f, 1f)
                } else {
                  (0.25f + 0.75f * mNorm)
                }
              val mx = (scratch.pSh0x[k] + scratch.pSh1x[k]) * 0.5f
              val my = (scratch.pSh0y[k] + scratch.pSh1y[k]) * 0.5f
              val dx = scratch.pSh0x[k] - mx
              val dy = scratch.pSh0y[k] - my
              val halfLen = sqrt(dx * dx + dy * dy).coerceAtLeast(1e-4f)
              val extraScale = (expandPx * taper) / halfLen
              val s = baseWMul * (0.65f + 0.35f * taper) + extraScale
              scratch.shadowPath.lineTo(mx - dx * s, my - dy * s)
            }
            scratch.shadowPath.close()
            val passAlpha = (themeShadowBase * PAGE_SHADOW_ALPHA_WEIGHTS[pass] * maxMul).coerceIn(0f, 0.10f)
            val rgb = PAGE_SHADOW_COLORS[pass]
            scratch.shadowPaint.color =
              AndroidColor.argb(
                (passAlpha * 255f).roundToInt().coerceIn(0, 255),
                (rgb shr 16) and 0xFF,
                (rgb shr 8) and 0xFF,
                rgb and 0xFF,
              )
            native.drawPath(scratch.shadowPath, scratch.shadowPaint)
          }
        }
      }

      subtleWarpGrainShader?.let { shader ->
        scratch.shaderMatrix.reset()
        scratch.shaderMatrix.postScale(0.45f * density, 0.45f * density)
        shader.setLocalMatrix(scratch.shaderMatrix)
      }
      scratch.ribPaint.strokeWidth = ribStroke
      scratch.selvagePaint.strokeWidth = selStroke

      // Strict per-quad painter's order: fill -> warp grain -> owning ribs -> owning selvages
      for (orderIdx in 0 until scratch.leadCount) {
        val i = scratch.leadOrder[orderIdx]
        if (!scratch.leadIsVisible[i] || scratch.leadUnderHeadband[i] != drawUnderHeadband) continue
        val normal = StageVec3(scratch.leadNx[i], scratch.leadNy[i], scratch.leadNz[i])
        val roleOrd = scratch.leadRole[i]
        val isSide = roleOrd == RibbonQuadRole.TOP_LEAD_SIDE.ordinal
        val isInner = roleOrd == RibbonQuadRole.TOP_LEAD_INNER.ordinal
        val segIdx = scratch.leadSegIdx[i]
        val sMid = scratch.leadS[i]
        val pocket = if (isInner) undersidePocketDepth(sMid) else 0f
        val base =
          when {
            isInner -> lerp(ribbonColor, Color(0xFF1A130F), 0.12f + pocket * 0.16f)
            isSide -> lerp(ribbonColor, Color(0xFF18120E), 0.16f)
            else -> ribbonColor
          }
        val shaded =
          BookStage3dLighting.shadeSurfaceColor(
            baseColor = base,
            normal3d = normal,
            specularColor = lerp(base, material.satinSpecularColor, if (isInner) 0.22f else 0.28f * themeDim),
            lightStrength = if (isInner) 0.07f * themeDim else if (isSide) 0.08f * themeDim else 0.10f * themeDim,
            shadowStrength = if (isInner) 0.24f else if (isSide) 0.22f else 0.20f,
            ambientDepthBias = if (isSide) 0.04f else if (isInner) 0.04f + pocket * 0.09f else 0.0f,
          )
        path.reset()
        path.moveTo(scratch.leadP0x[i], scratch.leadP0y[i])
        path.lineTo(scratch.leadP1x[i], scratch.leadP1y[i])
        path.lineTo(scratch.leadP2x[i], scratch.leadP2y[i])
        path.lineTo(scratch.leadP3x[i], scratch.leadP3y[i])
        path.close()
        if (isSide) {
          sidePaint.color = shaded.toArgb()
          native.drawPath(path, sidePaint)
          continue
        }
        paint.color = shaded.toArgb()
        native.drawPath(path, paint)

        // Subtle cotton/silk warp slub grain on both top and underside faces
        subtleWarpGrainShader?.let { shader ->
          scratch.microPaint.shader = shader
          scratch.microPaint.alpha = if (isInner) 150 else 180
          native.drawPath(path, scratch.microPaint)
          scratch.microPaint.shader = null
        }

        // Only this visible quad's own UV-locked transverse grosgrain ribs
        val rStart = scratch.leadRibSegStart[segIdx]
        val rCount = scratch.leadRibSegCount[segIdx]
        val wantOuter = !isInner
        if (rStart >= 0 && rCount > 0) {
          val ribMult = if (isInner) 0.72f else 1.0f
          for (rk in 0 until rCount) {
            val ri = rStart + rk
            if (scratch.leadRibIsOuter[ri] != wantOuter) continue
            val lum = scratch.leadRibLum[ri]
            val isCrest = scratch.leadRibIsCrest[ri]
            val alpha =
              ((if (isCrest) (0.18f + lum * 0.16f) else (0.18f + (1f - lum) * 0.15f)) * ribMult * themeDim)
                .coerceIn(0.08f, 0.34f)
            scratch.ribPaint.color = (if (isCrest) lightRib else darkRib).copy(alpha = alpha).toArgb()
            native.drawLine(
              scratch.leadRib0x[ri], scratch.leadRib0y[ri],
              scratch.leadRib1x[ri], scratch.leadRib1y[ri],
              scratch.ribPaint,
            )
          }
        }

        // Only this visible quad's own woven selvage borders
        scratch.selvagePaint.color = if (isInner) innerSelColor else outerSelColor
        if (isInner) {
          native.drawLine(scratch.segInSelL0x[segIdx], scratch.segInSelL0y[segIdx], scratch.segInSelL1x[segIdx], scratch.segInSelL1y[segIdx], scratch.selvagePaint)
          native.drawLine(scratch.segInSelR0x[segIdx], scratch.segInSelR0y[segIdx], scratch.segInSelR1x[segIdx], scratch.segInSelR1y[segIdx], scratch.selvagePaint)
        } else {
          native.drawLine(scratch.segOutSelL0x[segIdx], scratch.segOutSelL0y[segIdx], scratch.segOutSelL1x[segIdx], scratch.segOutSelL1y[segIdx], scratch.selvagePaint)
          native.drawLine(scratch.segOutSelR0x[segIdx], scratch.segOutSelR0y[segIdx], scratch.segOutSelR1x[segIdx], scratch.segOutSelR1y[segIdx], scratch.selvagePaint)
        }
      }
    }
  }

  /**
   * Draws the rim crest and corner wrap, lush full-width front S-drape, woven shadowed
   * underside cavity, UV-locked transverse grosgrain ribs, woven selvages, and diagonal tip cut.
   */
  fun DrawScope.renderExterior(
    ribbonColor: Color,
    material: BookStageMaterialPalette,
    scratch: StageRibbonQuadScratch,
  ) {
    if (scratch.extCount == 0) return
    val themeDim = if (material.themeTone == BookStageThemeTone.INK) 0.90f else 1.0f
    val ribStroke = (0.42.dp.toPx()).coerceIn(0.52f, 1.55f)
    val selStroke = (0.50.dp.toPx()).coerceIn(0.54f, 1.25f)
    val lightRib = lerp(ribbonColor, material.satinSpecularColor, 0.36f)
    val darkRib = lerp(ribbonColor, Color(0xFF140D09), 0.40f)
    val outerSelColor = lerp(ribbonColor, material.satinSpecularColor, 0.28f).copy(alpha = 0.36f * themeDim).toArgb()
    val innerSelColor = lerp(lerp(ribbonColor, Color(0xFF1A130F), 0.16f), material.satinSpecularColor, 0.22f).copy(alpha = 0.24f * themeDim).toArgb()

    drawIntoCanvas { canvas ->
      val native = canvas.nativeCanvas
      val paint = scratch.paint
      val sidePaint = scratch.sidePaint
      val path = scratch.path

      subtleWarpGrainShader?.let { shader ->
        scratch.shaderMatrix.reset()
        scratch.shaderMatrix.postScale(0.45f * density, 0.45f * density)
        shader.setLocalMatrix(scratch.shaderMatrix)
      }
      scratch.ribPaint.strokeWidth = ribStroke
      scratch.selvagePaint.strokeWidth = selStroke

      // Strict per-quad painter's order: fill -> warp grain -> owning ribs -> owning selvages
      for (orderIdx in 0 until scratch.extCount) {
        val i = scratch.extOrder[orderIdx]
        if (!scratch.extIsVisible[i]) continue
        val normal = StageVec3(scratch.extNx[i], scratch.extNy[i], scratch.extNz[i])
        val roleOrd = scratch.extRole[i]
        val bias = scratch.extShadeBias[i]
        val segIdx = scratch.extSegIdx[i]
        val sMid = scratch.extS[i]
        val isInner = roleOrd == RibbonQuadRole.INNER.ordinal
        val isSideOrTip =
          roleOrd == RibbonQuadRole.SIDE_LEFT.ordinal ||
            roleOrd == RibbonQuadRole.SIDE_RIGHT.ordinal ||
            roleOrd == RibbonQuadRole.TIP_END.ordinal
        val pocket = if (isInner) undersidePocketDepth(sMid) else 0f
        val base =
          when (roleOrd) {
            RibbonQuadRole.SIDE_LEFT.ordinal,
            RibbonQuadRole.SIDE_RIGHT.ordinal,
            -> lerp(ribbonColor, Color(0xFF18120E), 0.16f)
            RibbonQuadRole.TIP_END.ordinal -> lerp(ribbonColor, Color(0xFF18120E), 0.22f)
            RibbonQuadRole.INNER.ordinal -> lerp(ribbonColor, Color(0xFF1A130F), 0.12f + pocket * 0.16f)
            else -> ribbonColor
          }
        val specColor = lerp(base, material.satinSpecularColor, (if (isInner) 0.22f else 0.30f) * themeDim)
        val shaded =
          BookStage3dLighting.shadeSurfaceColor(
            baseColor = base,
            normal3d = normal,
            specularColor = specColor,
            lightStrength =
              when {
                isInner -> 0.07f * themeDim
                isSideOrTip -> 0.08f * themeDim
                else -> (0.09f + bias.coerceAtLeast(0f)) * themeDim
              },
            shadowStrength = if (isInner) 0.24f else if (isSideOrTip) 0.22f else 0.20f,
            ambientDepthBias =
              when {
                isInner -> 0.04f + pocket * 0.09f
                isSideOrTip -> 0.04f
                else -> 0.0f
              },
          )
        path.reset()
        path.moveTo(scratch.extP0x[i], scratch.extP0y[i])
        path.lineTo(scratch.extP1x[i], scratch.extP1y[i])
        path.lineTo(scratch.extP2x[i], scratch.extP2y[i])
        path.lineTo(scratch.extP3x[i], scratch.extP3y[i])
        path.close()
        if (isSideOrTip) {
          sidePaint.color = shaded.toArgb()
          native.drawPath(path, sidePaint)
          continue
        }
        paint.color = shaded.toArgb()
        native.drawPath(path, paint)

        // Subtle cotton/silk warp grain micro-variation on BOTH outer and underside faces
        subtleWarpGrainShader?.let { shader ->
          scratch.microPaint.shader = shader
          scratch.microPaint.alpha =
            when {
              isInner -> if (material.themeTone == BookStageThemeTone.INK) 140 else 160
              material.themeTone == BookStageThemeTone.INK -> 170
              else -> 200
            }
          native.drawPath(path, scratch.microPaint)
          scratch.microPaint.shader = null
        }

        // Only this visible quad's own UV-locked transverse grosgrain ribs
        val rStart = scratch.extRibSegStart[segIdx]
        val rCount = scratch.extRibSegCount[segIdx]
        val wantOuter = !isInner
        if (rStart >= 0 && rCount > 0) {
          val ribMult = if (isInner) 0.72f else 1.0f
          for (rk in 0 until rCount) {
            val ri = rStart + rk
            if (scratch.extRibIsOuter[ri] != wantOuter) continue
            val lum = scratch.extRibLum[ri]
            val isCrest = scratch.extRibIsCrest[ri]
            val alpha =
              ((if (isCrest) (0.18f + lum * 0.16f) else (0.18f + (1f - lum) * 0.16f)) * ribMult * themeDim)
                .coerceIn(0.08f, 0.35f)
            scratch.ribPaint.color = (if (isCrest) lightRib else darkRib).copy(alpha = alpha).toArgb()
            native.drawLine(
              scratch.extRib0x[ri], scratch.extRib0y[ri],
              scratch.extRib1x[ri], scratch.extRib1y[ri],
              scratch.ribPaint,
            )
          }
        }

        // Only this visible quad's own woven selvage borders
        scratch.selvagePaint.color = if (isInner) innerSelColor else outerSelColor
        if (isInner) {
          native.drawLine(scratch.segInSelL0x[segIdx], scratch.segInSelL0y[segIdx], scratch.segInSelL1x[segIdx], scratch.segInSelL1y[segIdx], scratch.selvagePaint)
          native.drawLine(scratch.segInSelR0x[segIdx], scratch.segInSelR0y[segIdx], scratch.segInSelR1x[segIdx], scratch.segInSelR1y[segIdx], scratch.selvagePaint)
        } else {
          native.drawLine(scratch.segOutSelL0x[segIdx], scratch.segOutSelL0y[segIdx], scratch.segOutSelL1x[segIdx], scratch.segOutSelL1y[segIdx], scratch.selvagePaint)
          native.drawLine(scratch.segOutSelR0x[segIdx], scratch.segOutSelR0y[segIdx], scratch.segOutSelR1x[segIdx], scratch.segOutSelR1y[segIdx], scratch.selvagePaint)
        }
      }
    }
  }
}
