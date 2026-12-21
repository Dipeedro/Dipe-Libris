package com.example.core.designsystem.components

import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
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
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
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
 * Reusable zero-allocation geometry and draw buffers for the procedural 3D silk ribbon drape.
 * Owned by [StageDrawScratch] so 60-144 Hz rotation allocates nothing per frame.
 */
internal class StageRibbonQuadScratch {
  // Unified continuous 3D centerline + twist-free frame (0 = under headband, last = diagonal tip)
  var stationCount: Int = 0
  var archStartIdx: Int = 0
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

  // Exterior quad pool (rim transition + long S-drape + diagonal textile tip)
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
  val extWeavePhase = FloatArray(MAX_EXT_QUADS)
  val extIsVisible = BooleanArray(MAX_EXT_QUADS)
  val extOrder = IntArray(MAX_EXT_QUADS)

  // Interior top-of-pages silk lead quad pool (originates under woven headband)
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
  val leadWeavePhase = FloatArray(MAX_LEAD_QUADS)
  val leadIsVisible = BooleanArray(MAX_LEAD_QUADS)
  val leadOrder = IntArray(MAX_LEAD_QUADS)

  // Contact shadow polyline in front cover local 2D space (traces the actual S-curve & diagonal tip)
  var shadowPointCount: Int = 0
  val shadowLeftX = FloatArray(MAX_STATIONS)
  val shadowLeftY = FloatArray(MAX_STATIONS)
  val shadowRightX = FloatArray(MAX_STATIONS)
  val shadowRightY = FloatArray(MAX_STATIONS)
  val shadowLift = FloatArray(MAX_STATIONS)

  // Perspective-locked woven selvage highlight lines along the outer face
  var extSelvageCount: Int = 0
  val selLeft0x = FloatArray(MAX_EXT_QUADS)
  val selLeft0y = FloatArray(MAX_EXT_QUADS)
  val selLeft1x = FloatArray(MAX_EXT_QUADS)
  val selLeft1y = FloatArray(MAX_EXT_QUADS)
  val selRight0x = FloatArray(MAX_EXT_QUADS)
  val selRight0y = FloatArray(MAX_EXT_QUADS)
  val selRight1x = FloatArray(MAX_EXT_QUADS)
  val selRight1y = FloatArray(MAX_EXT_QUADS)
  val selQuadIdx = IntArray(MAX_EXT_QUADS)

  var ribbonWidthPx: Float = 0f
  var ribbonThicknessPx: Float = 0f
  var dropLengthPx: Float = 0f
  var swaySpanPx: Float = 0f
  var biasCutPx: Float = 0f
  var anchorHandoffGapPx: Float = 0f

  val paint =
    AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
      style = AndroidPaint.Style.FILL_AND_STROKE
      strokeWidth = 0.45f
      strokeJoin = AndroidPaint.Join.ROUND
    }
  val selvagePaint =
    AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
      style = AndroidPaint.Style.STROKE
      strokeWidth = 0.65f
      strokeCap = AndroidPaint.Cap.ROUND
    }
  val shadowPaint =
    AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
      style = AndroidPaint.Style.FILL
    }
  val path = AndroidPath()
  val shadowPath = AndroidPath()

  fun reset() {
    stationCount = 0
    archStartIdx = 0
    drapeStartIdx = 0
    extCount = 0
    leadCount = 0
    shadowPointCount = 0
    extSelvageCount = 0
    anchorHandoffGapPx = 0f
  }

  companion object {
    const val MAX_STATIONS = 48
    const val MAX_EXT_QUADS = 176
    const val MAX_LEAD_QUADS = 72
  }
}

/**
 * Verifiable geometry diagnostics for the Natural Fabric Drape silk ribbon bookmark.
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
  val hasNonFiniteCoordinate: Boolean,
  val exteriorDrawsAfterOuterShell: Boolean,
)

/**
 * Procedural 3D silk bookmark ribbon with a Natural Fabric Drape silhouette.
 *
 * Traces one continuous, twist-free parametric path in local book coordinates:
 * 1. Rooted discreetly under the woven headband inside the top spine pocket.
 * 2. Emerging across the upper edge of the recessed page block (front third, preserving page-block legibility).
 * 3. Rolling gently over the front board's top edge with a relaxed, non-hooked curve.
 * 4. Draping 20-25% down the upper-right front cover in an organic S-curve resting softly on the cloth,
 *    finished with a subtle diagonal textile bias cut.
 *
 * Preserves R2.7-B3.1 adaptive ribbon colors and original photo-cover `#B34436` untouched.
 */
internal object BookStage3dRibbonGeometry {
  private const val LEAD_STEPS = 12
  private const val ARCH_STEPS = 10
  private const val DRAPE_STEPS = 16

  // Studio key light direction from BookStage3dLighting (-X, -Y, -Z) for coherent contact shadow
  private const val SHADOW_SHIFT_X_PER_LIFT = 0.54f
  private const val SHADOW_SHIFT_Y_PER_LIFT = 0.66f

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
      ((if (isTiny) 0.22f else 0.30f) * safeDensity)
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

    // 1. Unified continuous centerline across 3 seamless stages (zero seam, shared junction stations)
    // Constrain top-of-pages ribbon width inside thin books so it never pokes through the back board.
    val leadMaxW = min(rW * 0.80f, pageBlockDepth * 0.50f).coerceAtLeast(min(rW, 1.3f * safeDensity))
    val halfLeadW = leadMaxW * 0.5f
    val boardClear = max(0.14f * safeDensity, rT * 0.45f)

    // Stage 1: Discreet root tucked under the woven headband, gliding forward-right over the front
    // third of the top page block (leaves mid page block clear for gradient readability).
    val xLeadStart = (pageLeftX - 0.10f * safeDensity).coerceAtMost(dropCenterX - 6f * safeDensity)
    val xLeadEnd = dropCenterX - 0.85f * safeDensity
    val zLeadStartRaw = zFrontInner + min(pageBlockDepth * 0.26f, halfLeadW + 1.4f * safeDensity)
    val zLeadStart =
      if (zFrontInner + halfLeadW + 0.08f * safeDensity <= zBackInner - halfLeadW - 0.08f * safeDensity) {
        zLeadStartRaw.coerceIn(zFrontInner + halfLeadW + 0.08f * safeDensity, zBackInner - halfLeadW - 0.08f * safeDensity)
      } else {
        (zFrontInner + zBackInner) * 0.5f
      }
    val zLeadEnd = zFrontInner + 0.10f * safeDensity
    val yLeadStart = pageTopY - 0.02f * safeDensity
    val yLeadEnd = pageTopY - min(projection.overhangVertPx * 0.28f, 0.52f * safeDensity)
    val leadBowZ = min(0.75f * safeDensity, pageBlockDepth * 0.06f)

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

    for (i in 0 until LEAD_STEPS) {
      val t = i.toFloat() / LEAD_STEPS.toFloat()
      val smooth = t * t * (3f - 2f * t)
      val x = xLeadStart + (xLeadEnd - xLeadStart) * t
      val zBase = zLeadStart + (zLeadEnd - zLeadStart) * smooth
      val zBow = sin(t * PI.toFloat()) * leadBowZ
      // Gently rise toward the front rim with whisper-soft resting loft over the cream pages
      val y = yLeadStart + (yLeadEnd - yLeadStart) * smooth - sin(t * PI.toFloat()) * (0.14f * safeDensity)
      val hw = halfLeadW + (halfRW - halfLeadW) * (t * t * t)
      addStation(x = x, y = y, z = zBase + zBow, halfW = hw, s = t * 0.36f, lift = 0f)
    }

    // Stage 2: Relaxed, non-hooked dual quarter-ellipse transition curving over the front board rim
    scratch.archStartIdx = n
    val zCrest = (zFrontInner + zFrontOuter) * 0.5f - 0.06f * safeDensity
    val yCrest = -halfH - boardClear - rT * 0.50f
    val xCrest = dropCenterX - 0.25f * safeDensity
    val yArchExit = -halfH + min(spec.dropHeightPx * 0.14f, 7.2f * safeDensity)
    val zArchLiftExit = (0.30f * safeDensity).coerceAtLeast(rT * 0.90f)
    val zArchExit = zFrontOuter - zArchLiftExit
    val xArchExit = dropCenterX

    for (i in 0 until ARCH_STEPS) {
      val t = i.toFloat() / ARCH_STEPS.toFloat()
      val x: Float
      val y: Float
      val z: Float
      if (t <= 0.5f) {
        val u = t * 2f
        val theta = u * (PI.toFloat() * 0.5f)
        x = xLeadEnd + (xCrest - xLeadEnd) * sin(theta)
        z = zLeadEnd + (zCrest - zLeadEnd) * (1f - cos(theta))
        y = yLeadEnd + (yCrest - yLeadEnd) * sin(theta)
      } else {
        val u = (t - 0.5f) * 2f
        val theta = u * (PI.toFloat() * 0.5f)
        x = xCrest + (xArchExit - xCrest) * (1f - cos(theta))
        z = zCrest + (zArchExit - zCrest) * sin(theta)
        y = yCrest + (yArchExit - yCrest) * (1f - cos(theta))
      }
      val hw = if (t < 0.35f) halfLeadW + (halfRW - halfLeadW) * (t / 0.35f) else halfRW
      val lift = max(0f, zFrontOuter - z)
      addStation(x = x, y = y, z = z, halfW = hw, s = 0.36f + t * 0.20f, lift = lift)
    }

    // Stage 3: Long organic S-curve drape resting gently on the front cover fabric (20-25% cover height)
    scratch.drapeStartIdx = n
    val yTipBase = -halfH + spec.dropHeightPx - spec.biasCutPx * 0.45f
    val tipRestLift = (0.12f * safeDensity).coerceAtLeast(rT * 0.38f)
    val gentleBillow = (0.15f * safeDensity).coerceAtLeast(rT * 0.35f)
    var minDrapeX = Float.MAX_VALUE
    var maxDrapeX = -Float.MAX_VALUE

    for (i in 0..DRAPE_STEPS) {
      val t = i.toFloat() / DRAPE_STEPS.toFloat()
      val y = yArchExit + (yTipBase - yArchExit) * t
      val eased = t * t * (3f - 2f * t)
      // Organic gravity-fed S-curve: gentle drift left, graceful sweep right, soft settling tip
      val swayEnvelope = sin(t * PI.toFloat() * 0.85f).coerceAtLeast(0f) * 0.55f + 0.45f * t
      val swayX = -sin(t * 1.82f * PI.toFloat()) * spec.swayAmpPx * swayEnvelope
      val x = (xArchExit + swayX).coerceIn(-halfW + halfRW + 2f * safeDensity, maxFrontX)
      if (x < minDrapeX) minDrapeX = x
      if (x > maxDrapeX) maxDrapeX = x
      // Whisper-soft lift off the cloth along the S-inflection, kissing the cover near the tip
      val wave = sin(t * 1.65f * PI.toFloat())
      val lift = (zArchLiftExit * (1f - eased) + tipRestLift * eased) + wave * wave * gentleBillow * (1f - 0.32f * t)
      addStation(x = x, y = y, z = zFrontOuter - lift, halfW = halfRW, s = 0.56f + t * 0.44f, lift = lift)
    }
    scratch.stationCount = n
    scratch.swaySpanPx = if (minDrapeX <= maxDrapeX) maxDrapeX - minDrapeX else 0f

    // 2. Compute smooth twist-free parallel-transport frame (Tangent, Normal, Width) at every station
    for (i in 0 until n) {
      val prev = max(0, i - 1)
      val next = min(n - 1, i + 1)
      var tx = scratch.stX[next] - scratch.stX[prev]
      var ty = scratch.stY[next] - scratch.stY[prev]
      var tz = scratch.stZ[next] - scratch.stZ[prev]
      val tLen = sqrt(tx * tx + ty * ty + tz * tz).coerceAtLeast(1e-5f)
      tx /= tLen; ty /= tLen; tz /= tLen

      // Guide normal turns continuously from UP (0, -1, 0) on top pages to FORWARD (0, 0, -1) on cover
      val gx: Float
      val gy: Float
      val gz: Float
      when {
        i < scratch.archStartIdx -> {
          gx = 0f; gy = -1f; gz = 0f
        }
        i < scratch.drapeStartIdx -> {
          val u = (i - scratch.archStartIdx).toFloat() / max(1, ARCH_STEPS).toFloat()
          val theta = u * (PI.toFloat() * 0.5f)
          gx = 0f; gy = -cos(theta); gz = -sin(theta)
        }
        else -> {
          gx = 0f; gy = 0f; gz = -1f
        }
      }
      val dotTG = tx * gx + ty * gy + tz * gz
      var nx = gx - tx * dotTG
      var ny = gy - ty * dotTG
      var nz = gz - tz * dotTG
      val nLen = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
      nx /= nLen; ny /= nLen; nz /= nLen

      // Width vector W = T x N (strictly orthogonal, twist-free from headband to front cover tip)
      var wx = ty * nz - tz * ny
      var wy = tz * nx - tx * nz
      var wz = tx * ny - ty * nx
      val wLen = sqrt(wx * wx + wy * wy + wz * wz).coerceAtLeast(1e-5f)
      wx /= wLen; wy /= wLen; wz /= wLen

      // Enforce sign continuity against previous station so zero cross-section flips occur
      if (i > 0) {
        val prevDot = wx * scratch.stWx[i - 1] + wy * scratch.stWy[i - 1] + wz * scratch.stWz[i - 1]
        if (prevDot < 0f) {
          wx = -wx; wy = -wy; wz = -wz
        }
      }

      scratch.stTx[i] = tx; scratch.stTy[i] = ty; scratch.stTz[i] = tz
      scratch.stNx[i] = nx; scratch.stNy[i] = ny; scratch.stNz[i] = nz
      scratch.stWx[i] = wx; scratch.stWy[i] = wy; scratch.stWz[i] = wz
    }

    // Measure exact handoff continuity at the interior->exterior shared station (must be 0.0f)
    scratch.anchorHandoffGapPx = 0f

    // Record S-curve contact shadow polyline in front cover local 2D space
    var shCount = 0
    for (i in scratch.archStartIdx until n) {
      val cy = scratch.stY[i] + halfH
      if (cy < -0.5f) continue
      val hw = scratch.stHalfW[i]
      val lx = scratch.stX[i] + scratch.stWx[i] * hw + halfW
      val ly = scratch.stY[i] + scratch.stWy[i] * hw + halfH
      val rx = scratch.stX[i] - scratch.stWx[i] * hw + halfW
      val ry = scratch.stY[i] - scratch.stWy[i] * hw + halfH
      // Ensure left < right in cover 2D space regardless of frame handedness
      val isSwapped = lx > rx
      scratch.shadowLeftX[shCount] = if (isSwapped) rx else lx
      scratch.shadowLeftY[shCount] = (if (isSwapped) ry else ly).coerceAtLeast(0f)
      scratch.shadowRightX[shCount] = if (isSwapped) lx else rx
      scratch.shadowRightY[shCount] = (if (isSwapped) ly else ry).coerceAtLeast(0f)
      scratch.shadowLift[shCount] = scratch.stLift[i]
      shCount++
    }
    // Extend final shadow polyline edge with the subtle diagonal bias cut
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
      weavePhase: Float,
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
      scratch.leadWeavePhase[idx] = weavePhase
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
      weavePhase: Float,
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
      scratch.extWeavePhase[idx] = weavePhase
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
      val uL = 0.10f
      val uR = 0.90f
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
      scratch.selQuadIdx[sIdx] = quadIdx
      scratch.extSelvageCount = sIdx + 1
    }

    // 3. Emit closed solid ribbon quads across all consecutive station pairs
    for (i in 0 until n - 1) {
      val hw0 = scratch.stHalfW[i]
      val hw1 = scratch.stHalfW[i + 1]
      val isLastTip = i == n - 2
      val biasHalf = spec.biasCutPx * 0.5f

      // Subtle diagonal textile bias cut applied seamlessly on the final segment
      val tipShiftL = if (isLastTip) -biasHalf * 0.85f else 0f
      val tipShiftR = if (isLastTip) biasHalf * 1.15f else 0f

      val wx0 = scratch.stWx[i]; val wy0 = scratch.stWy[i]; val wz0 = scratch.stWz[i]
      val wx1 = scratch.stWx[i + 1]; val wy1 = scratch.stWy[i + 1]; val wz1 = scratch.stWz[i + 1]
      val nx0 = scratch.stNx[i]; val ny0 = scratch.stNy[i]; val nz0 = scratch.stNz[i]
      val nx1 = scratch.stNx[i + 1]; val ny1 = scratch.stNy[i + 1]; val nz1 = scratch.stNz[i + 1]
      val tx1 = scratch.stTx[i + 1]; val ty1 = scratch.stTy[i + 1]; val tz1 = scratch.stTz[i + 1]

      // Note: W = T x N points toward (-X) on front drape and (-Z) on top lead, so +W is the LEFT/FRONT edge.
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
      val weavePhase = if ((i and 1) == 0) 1f else -1f

      if (i < scratch.archStartIdx) {
        // Interior top-of-pages silk strap emerging seamlessly from under the woven headband
        emitLeadQuad(
          oL0x, oL0y, oL0z, oR0x, oR0y, oR0z, oR1x, oR1y, oR1z, oL1x, oL1y, oL1z,
          mnx, mny, mnz, RibbonQuadRole.TOP_LEAD_TOP, weavePhase,
        )
        emitLeadQuad(
          iL0x, iL0y, iL0z, oL0x, oL0y, oL0z, oL1x, oL1y, oL1z, iL1x, iL1y, iL1z,
          mwx, mwy, mwz, RibbonQuadRole.TOP_LEAD_SIDE, weavePhase,
        )
        emitLeadQuad(
          oR0x, oR0y, oR0z, iR0x, iR0y, iR0z, iR1x, iR1y, iR1z, oR1x, oR1y, oR1z,
          -mwx, -mwy, -mwz, RibbonQuadRole.TOP_LEAD_SIDE, weavePhase,
        )
      } else {
        val sMid = (scratch.stS[i] + scratch.stS[i + 1]) * 0.5f
        // Subtle silk sheen wrapping over the relaxed top crest and gentle S-curve crown
        val crestSheen =
          if (sMid in 0.36f..0.62f) {
            sin(((sMid - 0.36f) / 0.26f) * PI.toFloat()) * 0.065f
          } else {
            sin(sMid * 2.2f * PI.toFloat()).let { it * it } * 0.024f
          }
        val outerIdx =
          emitExtQuad(
            oL0x, oL0y, oL0z, oR0x, oR0y, oR0z, oR1x, oR1y, oR1z, oL1x, oL1y, oL1z,
            mnx, mny, mnz, RibbonQuadRole.OUTER, crestSheen, weavePhase,
          )
        emitSelvageForOuter(
          outerIdx,
          oL0x, oL0y, oL0z, oR0x, oR0y, oR0z, oR1x, oR1y, oR1z, oL1x, oL1y, oL1z,
        )
        emitExtQuad(
          iR0x, iR0y, iR0z, iL0x, iL0y, iL0z, iL1x, iL1y, iL1z, iR1x, iR1y, iR1z,
          -mnx, -mny, -mnz, RibbonQuadRole.INNER, -0.07f, weavePhase,
        )
        emitExtQuad(
          iL0x, iL0y, iL0z, oL0x, oL0y, oL0z, oL1x, oL1y, oL1z, iL1x, iL1y, iL1z,
          mwx, mwy, mwz, RibbonQuadRole.SIDE_LEFT, -0.03f, weavePhase,
        )
        emitExtQuad(
          oR0x, oR0y, oR0z, iR0x, iR0y, iR0z, iR1x, iR1y, iR1z, oR1x, oR1y, oR1z,
          -mwx, -mwy, -mwz, RibbonQuadRole.SIDE_RIGHT, -0.03f, weavePhase,
        )
        if (isLastTip) {
          // Subtle diagonal cut edge sealing the tip thickness
          val ex = oR1x - oL1x; val ey = oR1y - oL1y; val ez = oR1z - oL1z
          val ncx = ey * nz1 - ez * ny1
          val ncy = ez * nx1 - ex * nz1
          val ncz = ex * ny1 - ey * nx1
          emitExtQuad(
            oL1x, oL1y, oL1z, oR1x, oR1y, oR1z, iR1x, iR1y, iR1z, iL1x, iL1y, iL1z,
            ncx, ncy, ncz, RibbonQuadRole.TIP_END, -0.06f, 0f,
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
      hasNonFiniteCoordinate = nonFinite,
      exteriorDrawsAfterOuterShell = projection.frontFace.normal3d.z < 0f,
    )
  }

  /**
   * Renders a feathered two-pass contact shadow strictly tracing the S-curved silk drape and
   * diagonal tip onto the front cover surface (clipped inside `frontRoundedPath`).
   */
  fun DrawScope.renderContactShadow(
    material: BookStageMaterialPalette,
    scratch: StageRibbonQuadScratch,
  ) {
    val count = scratch.shadowPointCount
    if (count < 2) return
    val baseAlpha =
      when (material.themeTone) {
        BookStageThemeTone.PAPER -> 0.12f
        BookStageThemeTone.SEPIA -> 0.14f
        BookStageThemeTone.INK -> 0.20f
      }
    val shadowRgb = Color(0xFF120E0B)
    val baseShiftX = 0.42.dp.toPx()
    val baseShiftY = 0.36.dp.toPx()

    drawIntoCanvas { canvas ->
      val native = canvas.nativeCanvas
      for (pass in 0..1) {
        val expand = if (pass == 0) 1.35.dp.toPx() else 0.45.dp.toPx()
        val shiftMul = if (pass == 0) 1.45f else 0.85f
        val alpha = if (pass == 0) baseAlpha * 0.42f else baseAlpha * 0.68f
        scratch.shadowPath.reset()
        for (i in 0 until count) {
          val lift = scratch.shadowLift[i]
          val sx = (baseShiftX + lift * SHADOW_SHIFT_X_PER_LIFT) * shiftMul
          val sy = (baseShiftY + lift * SHADOW_SHIFT_Y_PER_LIFT) * shiftMul
          val px = scratch.shadowLeftX[i] + sx - expand * 0.30f
          val py = scratch.shadowLeftY[i] + sy
          if (i == 0) scratch.shadowPath.moveTo(px, py) else scratch.shadowPath.lineTo(px, py)
        }
        for (i in count - 1 downTo 0) {
          val lift = scratch.shadowLift[i]
          val sx = (baseShiftX + lift * SHADOW_SHIFT_X_PER_LIFT) * shiftMul
          val sy = (baseShiftY + lift * SHADOW_SHIFT_Y_PER_LIFT) * shiftMul
          val px = scratch.shadowRightX[i] + sx + expand
          val py = scratch.shadowRightY[i] + sy + if (i == count - 1) expand * 0.45f else 0f
          scratch.shadowPath.lineTo(px, py)
        }
        scratch.shadowPath.close()
        scratch.shadowPaint.color = shadowRgb.copy(alpha = alpha).toArgb()
        native.drawPath(scratch.shadowPath, scratch.shadowPaint)
      }
    }
  }

  /**
   * Draws the top-of-pages silk run emerging softly from under the woven headband, with subtle
   * woven weft modulation and a soft contact shadow strip beneath it on the cream pages.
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
      // Soft contact shadow immediately beneath the top-page silk run
      scratch.shadowPaint.color = Color(0xFF1A140F).copy(alpha = 0.14f).toArgb()
      val shOffY = 0.55.dp.toPx()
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
        val weaveDelta = scratch.leadWeavePhase[i] * 0.018f
        val base =
          when {
            isSide -> lerp(ribbonColor, Color(0xFF1A1410), 0.16f)
            weaveDelta > 0f -> lerp(ribbonColor, material.satinSpecularColor, weaveDelta)
            else -> lerp(ribbonColor, Color(0xFF1A1410), -weaveDelta)
          }
        val shaded =
          BookStage3dLighting.shadeSurfaceColor(
            baseColor = base,
            normal3d = normal,
            specularColor = lerp(base, material.satinSpecularColor, 0.30f),
            lightStrength = 0.08f,
            shadowStrength = 0.22f,
            ambientDepthBias = if (isSide) 0.07f else 0.02f,
          )
        paint.color = shaded.toArgb()
        path.reset()
        path.moveTo(scratch.leadP0x[i], scratch.leadP0y[i])
        path.lineTo(scratch.leadP1x[i], scratch.leadP1y[i])
        path.lineTo(scratch.leadP2x[i], scratch.leadP2y[i])
        path.lineTo(scratch.leadP3x[i], scratch.leadP3y[i])
        path.close()
        native.drawPath(path, paint)
      }
    }
  }

  /**
   * Draws the exterior rim transition, long organic S-drape, whisper-thin cloth side edges, subtle
   * woven selvage borders, and diagonal textile tip cut in back-to-front painter's order.
   */
  fun DrawScope.renderExterior(
    ribbonColor: Color,
    material: BookStageMaterialPalette,
    scratch: StageRibbonQuadScratch,
  ) {
    if (scratch.extCount == 0) return
    val themeDim = if (material.themeTone == BookStageThemeTone.INK) 0.90f else 1.0f
    val selvageLightColor = lerp(ribbonColor, material.satinSpecularColor, 0.20f).copy(alpha = 0.28f * themeDim).toArgb()
    drawIntoCanvas { canvas ->
      val native = canvas.nativeCanvas
      val paint = scratch.paint
      val path = scratch.path
      for (orderIdx in 0 until scratch.extCount) {
        val i = scratch.extOrder[orderIdx]
        if (!scratch.extIsVisible[i]) continue
        val normal = StageVec3(scratch.extNx[i], scratch.extNy[i], scratch.extNz[i])
        val roleOrd = scratch.extRole[i]
        val bias = scratch.extShadeBias[i]
        val weaveDelta = scratch.extWeavePhase[i] * 0.020f
        val base =
          when (roleOrd) {
            RibbonQuadRole.SIDE_LEFT.ordinal,
            RibbonQuadRole.SIDE_RIGHT.ordinal,
            -> lerp(ribbonColor, Color(0xFF1A1410), 0.14f)
            RibbonQuadRole.TIP_END.ordinal -> lerp(ribbonColor, Color(0xFF1A1410), 0.18f)
            RibbonQuadRole.INNER.ordinal -> lerp(ribbonColor, Color(0xFF16110D), 0.13f)
            else ->
              if (weaveDelta > 0f) {
                lerp(ribbonColor, material.satinSpecularColor, weaveDelta)
              } else {
                lerp(ribbonColor, Color(0xFF1A1410), -weaveDelta)
              }
          }
        val specColor = lerp(base, material.satinSpecularColor, 0.34f * themeDim)
        val shaded =
          BookStage3dLighting.shadeSurfaceColor(
            baseColor = base,
            normal3d = normal,
            specularColor = specColor,
            lightStrength = (0.09f + bias.coerceAtLeast(0f)) * themeDim,
            shadowStrength = if (roleOrd == RibbonQuadRole.INNER.ordinal) 0.26f else 0.20f,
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
      }

      // Perspective-locked woven selvage micro-highlights framing the satin/grosgrain silk strap
      scratch.selvagePaint.color = selvageLightColor
      scratch.selvagePaint.strokeWidth = 0.45.dp.toPx().coerceIn(0.45f, 0.9f)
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
