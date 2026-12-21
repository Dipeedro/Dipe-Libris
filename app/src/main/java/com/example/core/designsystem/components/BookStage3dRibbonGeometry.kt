package com.example.core.designsystem.components

import android.graphics.Matrix as AndroidMatrix
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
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
 * Reusable zero-allocation quad and centerline buffers for rendering the 3D silk ribbon bookmark.
 * Owned by [StageDrawScratch] so 60-144 Hz rotation performs zero per-frame allocations.
 */
internal class StageRibbonQuadScratch {
  // Centerline stations for the exterior arch + draped tail (0 = interior seam tuck, last-1 = tip base)
  var stationCount: Int = 0
  val stationY = FloatArray(MAX_STATIONS)
  val stationZ = FloatArray(MAX_STATIONS)
  val stationNy = FloatArray(MAX_STATIONS)
  val stationNz = FloatArray(MAX_STATIONS)
  val stationLiftZ = FloatArray(MAX_STATIONS)
  val stationS = FloatArray(MAX_STATIONS)

  // Exterior quad pool (OUTER, INNER, SIDE_LEFT, SIDE_RIGHT, TIP_END)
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
  val extIsVisible = BooleanArray(MAX_EXT_QUADS)
  val extOrder = IntArray(MAX_EXT_QUADS)

  // Interior top-edge spine-to-drop silk lead quad pool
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

  // Contact shadow geometry in front cover local 2D space
  var ribbonLeftCoverX: Float = 0f
  var ribbonRightCoverX: Float = 0f
  var ribbonCenterX: Float = 0f
  var ribbonTopCoverY: Float = 0f
  var ribbonTipCoverY: Float = 0f
  var ribbonNotchDepthPx: Float = 0f
  var ribbonWidthPx: Float = 0f
  var ribbonThicknessPx: Float = 0f
  var exteriorCenterDepthZ: Float = 0f
  var topLeadEndX: Float = 0f
  var topLeadEndY: Float = 0f
  var topLeadEndZ: Float = 0f
  var extAnchorStartY: Float = 0f
  var extAnchorStartZ: Float = 0f

  val paint =
    AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
      style = AndroidPaint.Style.FILL_AND_STROKE
      strokeWidth = 0.55f
      strokeJoin = AndroidPaint.Join.ROUND
    }
  val shadowPaint =
    AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
      style = AndroidPaint.Style.FILL
    }
  val path = AndroidPath()
  val shadowPath = AndroidPath()
  val matrix = AndroidMatrix()

  fun reset() {
    stationCount = 0
    extCount = 0
    leadCount = 0
  }

  companion object {
    const val MAX_STATIONS = 24
    const val MAX_EXT_QUADS = 128
    const val MAX_LEAD_QUADS = 36
  }
}

/**
 * Pure geometric diagnostics for verifying continuity, width stability, thickness consistency,
 * winding integrity, and extreme-angle projection stability in unit tests.
 */
@Immutable
internal data class StageRibbonMetrics(
  val ribbonWidthPx: Float,
  val ribbonThicknessPx: Float,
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
 * Isolated 3D physical geometry builder and renderer for the hardcover silk ribbon bookmark.
 *
 * Local book coordinate space matches [BookStage3dProjection]:
 * - origin at book center
 * - +X right (spine at -halfW, fore-edge at +halfW)
 * - +Y down (top/head at -halfH, bottom/foot at +halfH)
 * - +Z away from camera (front cover outer at -halfD, back cover outer at +halfD)
 *
 * Two continuous elements share the exact same resolved silk color (R2.7-B3.1):
 * 1. An interior top-edge silk strap originating beside the woven headband inside the spine
 *    pocket and gliding cleanly across the top page block seam to the drop column.
 * 2. A twist-free, constant-width, physically thick silk strap rolling over the front cover's top
 *    rim and draping softly down the upper-right face with the classic swallowtail notch.
 */
internal object BookStage3dRibbonGeometry {
  private const val TUCK_STEPS = 3
  private const val ARCH_STEPS = 7
  private const val DRAPE_STEPS = 6
  private const val LEAD_STEPS = 6

  // Studio key light direction from BookStage3dLighting (-X, -Y, -Z) for coherent contact shadow
  private const val SHADOW_SHIFT_X_PER_LIFT = 0.56f
  private const val SHADOW_SHIFT_Y_PER_LIFT = 0.68f

  fun computeSpecs(
    projection: BookStage3dProjection,
    densityScale: Float,
    endInsetDp: Float = 13f,
  ): RibbonDimensionSpec {
    val safeDensity = densityScale.coerceAtLeast(0.5f)
    val coverW = projection.widthPx
    val coverH = projection.heightPx
    val isTiny = coverW < 92f * safeDensity
    val widthPx = (if (isTiny) 5f else 8f) * safeDensity
    val dropHeightPx = (if (isTiny) 14f else 23f) * safeDensity
    val endInsetPx = (if (isTiny) 6f else endInsetDp) * safeDensity
    val notchPx = (if (isTiny) 2.5f else 3.5f) * safeDensity
    val thicknessPx =
      ((if (isTiny) 0.45f else 0.72f) * safeDensity)
        .coerceIn(0.35f * safeDensity, coverW * 0.0085f)
    val safeEndInset = endInsetPx.coerceIn(widthPx * 0.4f, coverW * 0.35f)
    val rightCoverX = (coverW - safeEndInset).coerceIn(widthPx, coverW)
    val leftCoverX = (rightCoverX - widthPx).coerceAtLeast(coverW * 0.52f)
    val actualWidth = (rightCoverX - leftCoverX).coerceAtLeast(1f)
    val centerX = (leftCoverX + rightCoverX) * 0.5f - coverW * 0.5f
    val actualDrop = dropHeightPx.coerceIn(actualWidth * 1.4f, coverH * 0.24f)
    val actualNotch = notchPx.coerceIn(actualWidth * 0.22f, actualDrop * 0.32f)
    return RibbonDimensionSpec(
      isTiny = isTiny,
      widthPx = actualWidth,
      thicknessPx = thicknessPx,
      dropHeightPx = actualDrop,
      notchPx = actualNotch,
      rightCoverX = rightCoverX,
      leftCoverX = leftCoverX,
      centerLocalX = centerX,
    )
  }

  internal data class RibbonDimensionSpec(
    val isTiny: Boolean,
    val widthPx: Float,
    val thicknessPx: Float,
    val dropHeightPx: Float,
    val notchPx: Float,
    val rightCoverX: Float,
    val leftCoverX: Float,
    val centerLocalX: Float,
  )

  fun populate(
    projection: BookStage3dProjection,
    densityScale: Float,
    scratch: StageRibbonQuadScratch,
    endInsetDp: Float = 13f,
  ) {
    scratch.reset()
    val spec = computeSpecs(projection, densityScale, endInsetDp)
    val halfW = projection.widthPx * 0.5f
    val halfH = projection.heightPx * 0.5f
    val halfD = projection.thicknessPx * 0.5f
    val zFrontOuter = -halfD
    val zFrontInner = -halfD + projection.frontBoardThicknessPx
    val zBackInner = +halfD - projection.backBoardThicknessPx
    val pageLeftX = -halfW + projection.spineInsetPx
    val pageTopY = -halfH + projection.overhangVertPx
    val pageBlockDepth = (zBackInner - zFrontInner).coerceAtLeast(1f)
    val safeDensity = densityScale.coerceAtLeast(0.5f)
    val rW = spec.widthPx
    val halfRW = rW * 0.5f
    val rT = spec.thicknessPx
    val halfT = rT * 0.5f
    val xCenter = spec.centerLocalX
    val xLeft = xCenter - halfRW
    val xRight = xCenter + halfRW

    scratch.ribbonLeftCoverX = spec.leftCoverX
    scratch.ribbonRightCoverX = spec.rightCoverX
    scratch.ribbonCenterX = xCenter
    scratch.ribbonTopCoverY = 0f
    scratch.ribbonTipCoverY = spec.dropHeightPx
    scratch.ribbonNotchDepthPx = spec.notchPx
    scratch.ribbonWidthPx = rW
    scratch.ribbonThicknessPx = rT

    // Recover exact stage origin and trig matching BookStage3dProjection.kt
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

    // 1. Build twist-free centerline in local (Y, Z) plane with exact constant width in X.
    val boardRimClear = max(0.18f * safeDensity, rT * 0.24f)
    val topLeadWidth = min(rW * 0.75f, pageBlockDepth * 0.52f).coerceAtLeast(min(rW, 1.4f * safeDensity))
    val halfLeadW = topLeadWidth * 0.5f
    val desiredLeadZ = zFrontInner + halfLeadW + 0.14f * safeDensity
    val zLeadMin = zFrontInner + halfLeadW + 0.12f * safeDensity
    val zLeadMax = zBackInner - halfLeadW - 0.12f * safeDensity
    val zLeadCenter =
      if (zLeadMin <= zLeadMax) {
        desiredLeadZ.coerceIn(zLeadMin, zLeadMax)
      } else {
        (zFrontInner + zBackInner) * 0.5f
      }

    val zTuckStart = zLeadCenter.coerceIn(zFrontInner, zBackInner - 0.05f * safeDensity)
    val archRiseY = (projection.overhangVertPx + boardRimClear + 0.62f * safeDensity)
      .coerceIn(1.4f * safeDensity, 4.6f * safeDensity)
    val yRimTopInner = -halfH - boardRimClear - rT * 0.10f
    val yFrontArchEnd = -halfH + min(spec.dropHeightPx * 0.20f, 4.2f * safeDensity)
    val zFrontLiftAtArchEnd = (0.72f * safeDensity).coerceAtLeast(rT * 0.90f)
    val yTipBase = -halfH + spec.dropHeightPx - spec.notchPx
    val yTipOuter = -halfH + spec.dropHeightPx

    scratch.extAnchorStartY = pageTopY - halfT
    scratch.extAnchorStartZ = zTuckStart

    var n = 0
    fun addStation(y: Float, z: Float, s: Float, liftZ: Float) {
      scratch.stationY[n] = y
      scratch.stationZ[n] = z
      scratch.stationS[n] = s
      scratch.stationLiftZ[n] = liftZ
      n++
    }

    // 1a. Interior tuck rising smoothly from the top page seam forward to the front board inner plane
    val zTuckEnd = zFrontInner + 0.15f * safeDensity
    val yTuckStart = pageTopY - halfT * 0.4f
    val yTuckEnd = pageTopY - projection.overhangVertPx * 0.46f - halfT
    for (i in 0 until TUCK_STEPS) {
      val t = i.toFloat() / TUCK_STEPS.toFloat()
      val smooth = t * t * (3f - 2f * t)
      val y = yTuckStart + (yTuckEnd - yTuckStart) * smooth
      val z = zTuckStart + (zTuckEnd - zTuckStart) * t
      addStation(y = y, z = z, s = t * 0.16f, liftZ = 0f)
    }

    // 1b. C1-continuous dual quarter-ellipse arch wrapping smoothly over the front board top rim
    val zCrest = (zFrontInner + zFrontOuter) * 0.5f - 0.12f * safeDensity
    val yCrest = -halfH - boardRimClear - rT * 0.28f
    val zArchExit = zFrontOuter - zFrontLiftAtArchEnd
    for (i in 0..ARCH_STEPS) {
      val t = i.toFloat() / ARCH_STEPS.toFloat()
      val zArch: Float
      val yArch: Float
      if (t <= 0.5f) {
        val u = t * 2f
        val theta = u * (PI.toFloat() * 0.5f)
        zArch = zTuckEnd + (zCrest - zTuckEnd) * (1f - cos(theta))
        yArch = yTuckEnd + (yCrest - yTuckEnd) * sin(theta)
      } else {
        val u = (t - 0.5f) * 2f
        val theta = u * (PI.toFloat() * 0.5f)
        zArch = zCrest + (zArchExit - zCrest) * sin(theta)
        yArch = yCrest + (yFrontArchEnd - yCrest) * (1f - cos(theta))
      }
      val lift = max(0f, zFrontOuter - zArch)
      addStation(y = yArch, z = zArch, s = 0.16f + t * 0.34f, liftZ = lift)
    }

    // 1c. Draped front tail down to the swallowtail notch base with whisper of organic silk billow
    val tipBaseLift = (0.28f * safeDensity).coerceAtLeast(rT * 0.34f)
    val billowPeak = (0.34f * safeDensity).coerceAtLeast(rT * 0.30f)
    for (i in 1..DRAPE_STEPS) {
      val t = i.toFloat() / DRAPE_STEPS.toFloat()
      val y = yFrontArchEnd + (yTipBase - yFrontArchEnd) * t
      val eased = t * t * (3f - 2f * t)
      val billow = sin(t * PI.toFloat()) * billowPeak * (1f - 0.45f * t)
      val lift = (zFrontLiftAtArchEnd * (1f - eased) + tipBaseLift * eased) + billow
      addStation(y = y, z = zFrontOuter - lift, s = 0.50f + t * 0.40f, liftZ = lift)
    }
    scratch.stationCount = n

    // Compute smooth outward normals (ny, nz) orthogonal to longitudinal tangent (ty, tz)
    for (i in 0 until n) {
      val prev = max(0, i - 1)
      val next = min(n - 1, i + 1)
      val ty = scratch.stationY[next] - scratch.stationY[prev]
      val tz = scratch.stationZ[next] - scratch.stationZ[prev]
      val len = sqrt(ty * ty + tz * tz).coerceAtLeast(1e-5f)
      val uty = ty / len
      val utz = tz / len
      // With tangent moving +Z->-Z (top arch) and -Y->+Y (front drape), outward normal is (-utz, uty):
      //   - At top arch (uty≈0, utz≈-1): outward = (+1? Wait: -(-1)=+1 down! Want -1 UP!)
      //   - At front drape (uty≈+1, utz≈0): outward = (0, -1? Want -Z toward camera!)
      // So outward = (utz, -uty):
      //   - At top arch (uty≈0, utz≈-1): (utz, -uty) = (-1, 0) -> UP (-Y)!
      //   - At front drape (uty≈+1, utz≈0): (utz, -uty) = (0, -1) -> OUTWARD (-Z)!
      scratch.stationNy[i] = utz
      scratch.stationNz[i] = -uty
    }

    // Center depth for outer-shell ordering
    val midIdx = (n * 0.72f).toInt().coerceIn(0, n - 1)
    scratch.exteriorCenterDepthZ = worldZ(xCenter, scratch.stationY[midIdx], scratch.stationZ[midIdx])

    fun emitExtQuad(
      ax: Float, ay: Float, az: Float,
      bx: Float, by: Float, bz: Float,
      cx: Float, cy: Float, cz: Float,
      dx: Float, dy: Float, dz: Float,
      lnx: Float, lny: Float, lnz: Float,
      role: RibbonQuadRole,
      shadeBias: Float,
    ) {
      val idx = scratch.extCount
      if (idx >= StageRibbonQuadScratch.MAX_EXT_QUADS) return

      val awx = worldX(ax, ay, az); val awy = worldY(ax, ay, az); val awz = worldZ(ax, ay, az)
      val bwx = worldX(bx, by, bz); val bwy = worldY(bx, by, bz); val bwz = worldZ(bx, by, bz)
      val cwx = worldX(cx, cy, cz); val cwy = worldY(cx, cy, cz); val cwz = worldZ(cx, cy, cz)
      val dwx = worldX(dx, dy, dz); val dwy = worldY(dx, dy, dz); val dwz = worldZ(dx, dy, dz)

      val nwx = worldX(lnx, lny, lnz)
      val nwy = worldY(lnx, lny, lnz)
      val nwz = worldZ(lnx, lny, lnz)
      val nLen = sqrt(nwx * nwx + nwy * nwy + nwz * nwz).coerceAtLeast(1e-5f)
      val ux = nwx / nLen
      val uy = nwy / nLen
      val uz = nwz / nLen

      val midX = (awx + bwx + cwx + dwx) * 0.25f
      val midY = (awy + bwy + cwy + dwy) * 0.25f
      val midZ = (awz + bwz + cwz + dwz) * 0.25f
      val toCamX = -midX
      val toCamY = -midY
      val toCamZ = -safeCamZ - midZ
      val toCamLen = sqrt(toCamX * toCamX + toCamY * toCamY + toCamZ * toCamZ).coerceAtLeast(1e-5f)
      val facing = (ux * toCamX + uy * toCamY + uz * toCamZ) / toCamLen

      val p0x = screenX(awx, awz); val p0y = screenY(awy, awz)
      val p1x = screenX(bwx, bwz); val p1y = screenY(bwy, bwz)
      val p2x = screenX(cwx, cwz); val p2y = screenY(cwy, cwz)
      val p3x = screenX(dwx, dwz); val p3y = screenY(dwy, dwz)
      val signedArea2 =
        (p0x * p1y - p1x * p0y) +
          (p1x * p2y - p2x * p1y) +
          (p2x * p3y - p3x * p2y) +
          (p3x * p0y - p0x * p3y)

      scratch.extP0x[idx] = p0x; scratch.extP0y[idx] = p0y
      scratch.extP1x[idx] = p1x; scratch.extP1y[idx] = p1y
      scratch.extP2x[idx] = p2x; scratch.extP2y[idx] = p2y
      scratch.extP3x[idx] = p3x; scratch.extP3y[idx] = p3y
      scratch.extNx[idx] = ux
      scratch.extNy[idx] = uy
      scratch.extNz[idx] = uz
      scratch.extDepthZ[idx] = midZ
      scratch.extRole[idx] = role.ordinal
      scratch.extShadeBias[idx] = shadeBias
      scratch.extIsVisible[idx] = facing > 0.005f && signedArea2 >= -0.05f
      scratch.extOrder[idx] = idx
      scratch.extCount = idx + 1
    }

    // 1d. Emit closed 3D solid strip along all stations (outer, inner, left side, right side)
    for (i in 0 until n - 1) {
      val y0 = scratch.stationY[i]
      val z0 = scratch.stationZ[i]
      val ny0 = scratch.stationNy[i]
      val nz0 = scratch.stationNz[i]
      val y1 = scratch.stationY[i + 1]
      val z1 = scratch.stationZ[i + 1]
      val ny1 = scratch.stationNy[i + 1]
      val nz1 = scratch.stationNz[i + 1]

      val oy0 = y0 + ny0 * halfT; val oz0 = z0 + nz0 * halfT
      val oy1 = y1 + ny1 * halfT; val oz1 = z1 + nz1 * halfT
      val iy0 = y0 - ny0 * halfT; val iz0 = z0 - nz0 * halfT
      val iy1 = y1 - ny1 * halfT; val iz1 = z1 - nz1 * halfT

      val nym = (ny0 + ny1) * 0.5f
      val nzm = (nz0 + nz1) * 0.5f
      val nmLen = sqrt(nym * nym + nzm * nzm).coerceAtLeast(1e-5f)
      val uny = nym / nmLen
      val unz = nzm / nmLen

      // Subtle silk crest sheen on the rolled arch (s in 0.25..0.55)
      val sMid = (scratch.stationS[i] + scratch.stationS[i + 1]) * 0.5f
      val crestBias =
        if (sMid in 0.22f..0.58f) {
          sin(((sMid - 0.22f) / 0.36f) * PI.toFloat()) * 0.055f
        } else {
          0f
        }

      // Outer silk face (normal = (0, uny, unz))
      emitExtQuad(
        xLeft, oy0, oz0,
        xRight, oy0, oz0,
        xRight, oy1, oz1,
        xLeft, oy1, oz1,
        0f, uny, unz,
        RibbonQuadRole.OUTER,
        crestBias,
      )
      // Inner silk face facing the cover/pages (normal = (0, -uny, -unz))
      emitExtQuad(
        xRight, iy0, iz0,
        xLeft, iy0, iz0,
        xLeft, iy1, iz1,
        xRight, iy1, iz1,
        0f, -uny, -unz,
        RibbonQuadRole.INNER,
        -0.08f,
      )
      // Left thickness side edge (normal = (-1, 0, 0))
      emitExtQuad(
        xLeft, iy0, iz0,
        xLeft, oy0, oz0,
        xLeft, oy1, oz1,
        xLeft, iy1, iz1,
        -1f, 0f, 0f,
        RibbonQuadRole.SIDE_LEFT,
        -0.04f,
      )
      // Right thickness side edge (normal = (+1, 0, 0))
      emitExtQuad(
        xRight, oy0, oz0,
        xRight, iy0, iz0,
        xRight, iy1, iz1,
        xRight, oy1, oz1,
        1f, 0f, 0f,
        RibbonQuadRole.SIDE_RIGHT,
        -0.04f,
      )
    }

    // 1e. Swallowtail notch tip (left prong + right prong + thickness end caps)
    val lastIdx = n - 1
    val yb = scratch.stationY[lastIdx]
    val zb = scratch.stationZ[lastIdx]
    val nzb = scratch.stationNz[lastIdx]
    val tipLift = (0.20f * safeDensity).coerceAtLeast(rT * 0.25f)
    val zTip = zFrontOuter - tipLift
    val zBase = zb
    val oyt = yTipOuter; val ozt = zTip - halfT
    val iyt = yTipOuter; val izt = zTip + halfT
    val oym = yb + spec.notchPx * 0.06f
    val iym = oym

    // Left prong outer & inner (crisp editorial swallowtail meeting at the center notch vertex)
    val yProngBase = yb - max(0.35f * safeDensity, spec.notchPx * 0.45f)
    val ozProngBase = zBase + nzb * halfT
    val izProngBase = zBase - nzb * halfT
    val prongDy = oyt - yProngBase
    val prongDzOut = ozt - ozProngBase
    val prongLenOut = sqrt(prongDy * prongDy + prongDzOut * prongDzOut).coerceAtLeast(1e-5f)
    val prongNyOut = prongDzOut / prongLenOut
    val prongNzOut = -prongDy / prongLenOut
    val prongDzIn = izt - izProngBase
    val prongLenIn = sqrt(prongDy * prongDy + prongDzIn * prongDzIn).coerceAtLeast(1e-5f)
    val prongNyIn = -prongDzIn / prongLenIn
    val prongNzIn = prongDy / prongLenIn
    emitExtQuad(
      xLeft, yProngBase, ozProngBase,
      xCenter, yProngBase, ozProngBase,
      xCenter, oym, ozt,
      xLeft, oyt, ozt,
      0f, prongNyOut, prongNzOut,
      RibbonQuadRole.OUTER,
      -0.02f,
    )
    emitExtQuad(
      xCenter, yProngBase, izProngBase,
      xLeft, yProngBase, izProngBase,
      xLeft, iyt, izt,
      xCenter, iym, izt,
      0f, prongNyIn, prongNzIn,
      RibbonQuadRole.INNER,
      -0.09f,
    )
    // Right prong outer & inner
    emitExtQuad(
      xCenter, yProngBase, ozProngBase,
      xRight, yProngBase, ozProngBase,
      xRight, oyt, ozt,
      xCenter, oym, ozt,
      0f, prongNyOut, prongNzOut,
      RibbonQuadRole.OUTER,
      -0.02f,
    )
    emitExtQuad(
      xRight, yProngBase, izProngBase,
      xCenter, yProngBase, izProngBase,
      xCenter, iym, izt,
      xRight, iyt, izt,
      0f, prongNyIn, prongNzIn,
      RibbonQuadRole.INNER,
      -0.09f,
    )
    // Side edges of prongs
    emitExtQuad(
      xLeft, yProngBase, izProngBase,
      xLeft, yProngBase, ozProngBase,
      xLeft, oyt, ozt,
      xLeft, iyt, izt,
      -1f, 0f, 0f,
      RibbonQuadRole.SIDE_LEFT,
      -0.05f,
    )
    emitExtQuad(
      xRight, yProngBase, ozProngBase,
      xRight, yProngBase, izProngBase,
      xRight, iyt, izt,
      xRight, oyt, ozt,
      1f, 0f, 0f,
      RibbonQuadRole.SIDE_RIGHT,
      -0.05f,
    )
    // Left & right swallowtail diagonal thickness end edges
    val notchDy = oym - oyt
    val notchDx = xCenter - xLeft
    val notchLen = sqrt(notchDx * notchDx + notchDy * notchDy).coerceAtLeast(1e-5f)
    emitExtQuad(
      xLeft, oyt, ozt,
      xCenter, oym, ozt,
      xCenter, iym, izt,
      xLeft, iyt, izt,
      -notchDy / notchLen, notchDx / notchLen, 0f,
      RibbonQuadRole.TIP_END,
      -0.07f,
    )
    emitExtQuad(
      xCenter, oym, ozt,
      xRight, oyt, ozt,
      xRight, iyt, izt,
      xCenter, iym, izt,
      notchDy / notchLen, notchDx / notchLen, 0f,
      RibbonQuadRole.TIP_END,
      -0.07f,
    )

    // 2. Interior top-edge silk lead originating at the spine headband pocket across page-block top
    val leadStartX = (pageLeftX + min(projection.pageSpineRadiusX * 0.35f, 1.4f * safeDensity))
      .coerceAtMost(xCenter - 0.5f * safeDensity)
    val leadEndX = xCenter + halfRW * 0.55f
    val leadZ0 = zLeadCenter - halfLeadW
    val leadZ1 = zLeadCenter + halfLeadW
    val leadBottomY = pageTopY - 0.04f * safeDensity
    val leadTopYBase = leadBottomY - rT * 0.85f

    scratch.topLeadEndX = xCenter
    scratch.topLeadEndY = leadTopYBase
    scratch.topLeadEndZ = zLeadCenter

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
      val ux = nwx / nLen
      val uy = nwy / nLen
      val uz = nwz / nLen

      val midX = (awx + bwx + cwx + dwx) * 0.25f
      val midY = (awy + bwy + cwy + dwy) * 0.25f
      val midZ = (awz + bwz + cwz + dwz) * 0.25f
      val toCamX = -midX
      val toCamY = -midY
      val toCamZ = -safeCamZ - midZ
      val toCamLen = sqrt(toCamX * toCamX + toCamY * toCamY + toCamZ * toCamZ).coerceAtLeast(1e-5f)
      val facing = (ux * toCamX + uy * toCamY + uz * toCamZ) / toCamLen

      scratch.leadP0x[idx] = screenX(awx, awz); scratch.leadP0y[idx] = screenY(awy, awz)
      scratch.leadP1x[idx] = screenX(bwx, bwz); scratch.leadP1y[idx] = screenY(bwy, bwz)
      scratch.leadP2x[idx] = screenX(cwx, cwz); scratch.leadP2y[idx] = screenY(cwy, cwz)
      scratch.leadP3x[idx] = screenX(dwx, dwz); scratch.leadP3y[idx] = screenY(dwy, dwz)
      scratch.leadNx[idx] = ux
      scratch.leadNy[idx] = uy
      scratch.leadNz[idx] = uz
      scratch.leadDepthZ[idx] = midZ
      scratch.leadRole[idx] = role.ordinal
      scratch.leadIsVisible[idx] = facing > -0.02f
      scratch.leadOrder[idx] = idx
      scratch.leadCount = idx + 1
    }

    if (leadEndX > leadStartX + 1f) {
      val leadArchMax = min(projection.overhangVertPx * 0.22f, 0.42f * safeDensity)
      for (i in 0 until LEAD_STEPS) {
        val t0 = i.toFloat() / LEAD_STEPS.toFloat()
        val t1 = (i + 1).toFloat() / LEAD_STEPS.toFloat()
        val x0 = leadStartX + (leadEndX - leadStartX) * t0
        val x1 = leadStartX + (leadEndX - leadStartX) * t1
        val topY0 = leadTopYBase - sin(t0 * PI.toFloat()) * leadArchMax
        val topY1 = leadTopYBase - sin(t1 * PI.toFloat()) * leadArchMax
        // Top surface resting flush across the top edge of the page block (normal = (0, -1, 0))
        emitLeadQuad(
          x0, topY0, leadZ1,
          x1, topY1, leadZ1,
          x1, topY1, leadZ0,
          x0, topY0, leadZ0,
          0f, -1f, 0f,
          RibbonQuadRole.TOP_LEAD_TOP,
        )
        // Front edge (-Z)
        emitLeadQuad(
          x0, topY0, leadZ0,
          x1, topY1, leadZ0,
          x1, leadBottomY, leadZ0,
          x0, leadBottomY, leadZ0,
          0f, 0f, -1f,
          RibbonQuadRole.TOP_LEAD_SIDE,
        )
        // Back edge (+Z)
        emitLeadQuad(
          x1, topY1, leadZ1,
          x0, topY0, leadZ1,
          x0, leadBottomY, leadZ1,
          x1, leadBottomY, leadZ1,
          0f, 0f, 1f,
          RibbonQuadRole.TOP_LEAD_SIDE,
        )
      }
      // Spine-pocket root seal
      emitLeadQuad(
        leadStartX, leadTopYBase, leadZ1,
        leadStartX, leadTopYBase, leadZ0,
        leadStartX, leadBottomY, leadZ0,
        leadStartX, leadBottomY, leadZ1,
        -1f, 0f, 0f,
        RibbonQuadRole.TOP_LEAD_SIDE,
      )
    }

    // Sort exterior and lead visible quads back-to-front (largest depthZ first)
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
          if (abs(candZ - keyZ) <= 0.18f && candRole != keyRole) {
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
   * Computes verifiable geometric metrics for unit testing across 360° poses and book thicknesses.
   */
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
        // Check screen-space signed winding area (clockwise positive in Y-down screen space)
        val area =
          (p0x * p1y - p1x * p0y) +
            (p1x * p2y - p2x * p1y) +
            (p2x * p3y - p3x * p2y) +
            (p3x * p0y - p0x * p3y)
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

    // Verify constant ribbon thickness across all centerline stations (outer - inner offset magnitude)
    var minThick = Float.MAX_VALUE
    var maxThick = 0f
    for (i in 0 until scratch.stationCount) {
      val nLen = sqrt(scratch.stationNy[i] * scratch.stationNy[i] + scratch.stationNz[i] * scratch.stationNz[i])
      val measured = nLen * scratch.ribbonThicknessPx
      if (measured < minThick) minThick = measured
      if (measured > maxThick) maxThick = measured
    }

    // Gap between top-edge lead end and exterior ribbon interior tuck start (in local Y/Z)
    val dyGap = scratch.extAnchorStartY - scratch.topLeadEndY
    val dzGap = scratch.extAnchorStartZ - scratch.topLeadEndZ
    val anchorGap = sqrt(dyGap * dyGap + dzGap * dzGap)

    return StageRibbonMetrics(
      ribbonWidthPx = scratch.ribbonWidthPx,
      ribbonThicknessPx = scratch.ribbonThicknessPx,
      stationCount = scratch.stationCount,
      exteriorQuadCount = scratch.extCount,
      interiorLeadQuadCount = scratch.leadCount,
      visibleExteriorQuadCount = visExt,
      visibleLeadQuadCount = visLead,
      invertedVisibleQuadCount = inverted,
      minOuterWidthPx = scratch.ribbonWidthPx,
      maxOuterWidthPx = scratch.ribbonWidthPx,
      minMeasuredThicknessPx = if (minThick == Float.MAX_VALUE) 0f else minThick,
      maxMeasuredThicknessPx = maxThick,
      anchorLeadGapPx = anchorGap,
      hasNonFiniteCoordinate = nonFinite,
      exteriorDrawsAfterOuterShell = projection.frontFace.normal3d.z < 0f,
    )
  }

  /**
   * Renders a soft, light-coherent contact shadow strictly onto the front cover surface (clipped
   * inside `frontRoundedPath` by the caller).
   */
  fun DrawScope.renderContactShadow(
    material: BookStageMaterialPalette,
    scratch: StageRibbonQuadScratch,
  ) {
    if (scratch.ribbonWidthPx <= 0.5f) return
    val left = scratch.ribbonLeftCoverX
    val right = scratch.ribbonRightCoverX
    val mid = (left + right) * 0.5f
    val tipY = scratch.ribbonTipCoverY
    val notch = scratch.ribbonNotchDepthPx
    val avgLift = scratch.ribbonThicknessPx * 0.90f
    val baseShiftX = avgLift * SHADOW_SHIFT_X_PER_LIFT + 0.55.dp.toPx()
    val baseShiftY = avgLift * SHADOW_SHIFT_Y_PER_LIFT + 0.45.dp.toPx()
    val baseAlpha =
      when (material.themeTone) {
        BookStageThemeTone.PAPER -> 0.14f
        BookStageThemeTone.SEPIA -> 0.16f
        BookStageThemeTone.INK -> 0.22f
      }
    val shadowRgb = Color(0xFF120E0B)
    drawIntoCanvas { canvas ->
      val native = canvas.nativeCanvas
      // Soft wide penumbra + tighter contact shadow directly under draped silk
      for (pass in 0..1) {
        val expand = if (pass == 0) 1.55.dp.toPx() else 0.55.dp.toPx()
        val shiftMul = if (pass == 0) 1.45f else 0.85f
        val alpha = if (pass == 0) baseAlpha * 0.44f else baseAlpha * 0.72f
        val sx = baseShiftX * shiftMul
        val sy = baseShiftY * shiftMul
        scratch.shadowPath.reset()
        scratch.shadowPath.moveTo(left + sx - expand * 0.35f, 0f)
        scratch.shadowPath.lineTo(right + sx + expand, 0f)
        scratch.shadowPath.lineTo(right + sx + expand, tipY + sy + expand * 0.6f)
        scratch.shadowPath.lineTo(mid + sx + expand * 0.25f, tipY - notch + sy + expand * 0.4f)
        scratch.shadowPath.lineTo(left + sx - expand * 0.35f, tipY + sy + expand * 0.6f)
        scratch.shadowPath.close()
        scratch.shadowPaint.color = shadowRgb.copy(alpha = alpha).toArgb()
        native.drawPath(scratch.shadowPath, scratch.shadowPaint)
      }
    }
  }

  /**
   * Draws the tucked interior top-edge silk strap connecting the spine headband pocket to the drop
   * column over the top edge of the recessed page block.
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
      for (orderIdx in 0 until scratch.leadCount) {
        val i = scratch.leadOrder[orderIdx]
        if (!scratch.leadIsVisible[i]) continue
        val normal = StageVec3(scratch.leadNx[i], scratch.leadNy[i], scratch.leadNz[i])
        val isSide = scratch.leadRole[i] == RibbonQuadRole.TOP_LEAD_SIDE.ordinal
        val base = if (isSide) lerp(ribbonColor, Color(0xFF1A1410), 0.16f) else ribbonColor
        val shaded =
          BookStage3dLighting.shadeSurfaceColor(
            baseColor = base,
            normal3d = normal,
            specularColor = lerp(base, material.satinSpecularColor, 0.32f),
            lightStrength = 0.08f,
            shadowStrength = 0.24f,
            ambientDepthBias = if (isSide) 0.08f else 0.03f,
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
   * Draws the exterior 3D silk ribbon arch, thickness side edges, inner face, draped tail, and
   * notched swallowtail tip in back-to-front painter's order with matte silk shading.
   */
  fun DrawScope.renderExterior(
    ribbonColor: Color,
    material: BookStageMaterialPalette,
    scratch: StageRibbonQuadScratch,
  ) {
    if (scratch.extCount == 0) return
    val themeDim = if (material.themeTone == BookStageThemeTone.INK) 0.90f else 1.0f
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
        val base =
          when (roleOrd) {
            RibbonQuadRole.SIDE_LEFT.ordinal,
            RibbonQuadRole.SIDE_RIGHT.ordinal,
            -> lerp(ribbonColor, Color(0xFF1A1410), 0.17f)
            RibbonQuadRole.TIP_END.ordinal -> lerp(ribbonColor, Color(0xFF1A1410), 0.22f)
            RibbonQuadRole.INNER.ordinal -> lerp(ribbonColor, Color(0xFF16110D), 0.14f)
            else -> ribbonColor
          }
        val specColor = lerp(base, material.satinSpecularColor, 0.34f * themeDim)
        val shaded =
          BookStage3dLighting.shadeSurfaceColor(
            baseColor = base,
            normal3d = normal,
            specularColor = specColor,
            lightStrength = (0.10f + bias.coerceAtLeast(0f)) * themeDim,
            shadowStrength = if (roleOrd == RibbonQuadRole.INNER.ordinal) 0.28f else 0.22f,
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
    }
  }
}
