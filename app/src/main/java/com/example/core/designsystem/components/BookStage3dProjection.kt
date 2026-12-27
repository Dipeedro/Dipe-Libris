package com.example.core.designsystem.components

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Orientation state for the 360° two-axis cinematic 3D book stage.
 *
 * Conventions:
 * - [yawDeg] is normalized into [0f, 360f):
 *   - 0°: Front cover faces camera (spine on -X left, fore-edge on +X right).
 *   - +90°: Fore-edge (+X) faces camera.
 *   - 180°: Back cover (+Z) faces camera (fore-edge on screen-left, spine on screen-right).
 *   - 270° (-90°): Spine (-X) faces camera.
 *   - Negative / ~332° (-28°) yields a 3/4 view showing Front + Spine.
 * - [pitchDeg] is clamped to [MIN_PITCH_DEG, MAX_PITCH_DEG] (~±26°):
 *   - Positive pitch tilts the top (-Y) edge toward the camera, revealing the top page edge.
 *   - Negative pitch tilts the bottom (+Y) edge toward the camera, revealing the bottom page edge.
 */
@Immutable
data class BookStage3dPose(
  val yawDeg: Float = DEFAULT_YAW_DEG,
  val pitchDeg: Float = DEFAULT_PITCH_DEG,
) {
  val normalizedYawDeg: Float
    get() = normalizeStageAngleDeg(yawDeg)

  val clampedPitchDeg: Float
    get() = clampStagePitchDeg(pitchDeg)

  companion object {
    const val DEFAULT_YAW_DEG: Float = -28f
    const val DEFAULT_PITCH_DEG: Float = 15f
    const val MIN_PITCH_DEG: Float = -26f
    const val MAX_PITCH_DEG: Float = 26f
  }
}

@Immutable
data class StageVec3(
  val x: Float,
  val y: Float,
  val z: Float,
) {
  operator fun plus(other: StageVec3): StageVec3 =
    StageVec3(x + other.x, y + other.y, z + other.z)

  operator fun minus(other: StageVec3): StageVec3 =
    StageVec3(x - other.x, y - other.y, z - other.z)

  fun dot(other: StageVec3): Float = x * other.x + y * other.y + z * other.z

  fun cross(other: StageVec3): StageVec3 =
    StageVec3(
      x = y * other.z - z * other.y,
      y = z * other.x - x * other.z,
      z = x * other.y - y * other.x,
    )

  fun length(): Float = sqrt(x * x + y * y + z * z)

  fun normalized(): StageVec3 {
    val len = length()
    return if (len > 1e-6f) StageVec3(x / len, y / len, z / len) else StageVec3(0f, 0f, 0f)
  }
}

@Immutable
data class BookStageQuad2D(
  val topLeft: Offset,
  val topRight: Offset,
  val bottomRight: Offset,
  val bottomLeft: Offset,
) {
  /**
   * 2D shoelace signed area in screen space (X right, Y down).
   * Positive when vertices wind clockwise on screen (front-facing).
   */
  fun signedScreenArea(): Float {
    val pts = arrayOf(topLeft, topRight, bottomRight, bottomLeft)
    var sum = 0f
    for (i in 0 until 4) {
      val a = pts[i]
      val b = pts[(i + 1) and 3]
      sum += (a.x * b.y - b.x * a.y)
    }
    return sum * 0.5f
  }
}

enum class BookStageFaceRole {
  FRONT_COVER,
  BACK_COVER,
  SPINE,
  FORE_EDGE_PAGES,
  TOP_EDGE_PAGES,
  BOTTOM_EDGE_PAGES,
  FRONT_BOARD_TOP_RIM,
  FRONT_BOARD_FORE_RIM,
  FRONT_BOARD_BOTTOM_RIM,
  BACK_BOARD_TOP_RIM,
  BACK_BOARD_FORE_RIM,
  BACK_BOARD_BOTTOM_RIM,
  FRONT_OVERHANG_TOP_LIP,
  FRONT_OVERHANG_FORE_LIP,
  FRONT_OVERHANG_BOTTOM_LIP,
  BACK_OVERHANG_TOP_LIP,
  BACK_OVERHANG_FORE_LIP,
  BACK_OVERHANG_BOTTOM_LIP,
}

enum class BookStageDepthLayer(val priority: Int) {
  FAR_BOARD_DETAIL(0),
  RECESSED_PAGES(1),
  NEAR_BOARD_DETAIL(2),
  OUTER_COVER_OR_SPINE(3),
}

/**
 * Projected planar face or sub-surface of the closed 3D book solid.
 *
 * All vertices are transformed from a single shared rigid-body skeleton so adjoining faces meet
 * with zero seams at any yaw or pitch angle.
 */
@Immutable
data class BookStage3dFace(
  val role: BookStageFaceRole,
  val depthLayer: BookStageDepthLayer,
  val quad: BookStageQuad2D,
  val vertices3d: List<StageVec3>,
  val normal3d: StageVec3,
  val center3d: StageVec3,
  val depthZ: Float,
  val isVisible: Boolean,
  val facingRatio: Float,
)

/**
 * Curved strip segment across the spine from back hinge (u = 0) to front hinge (u = 1).
 */
@Immutable
data class BookStageSpineSegment(
  val index: Int,
  val uStart: Float,
  val uEnd: Float,
  val quad: BookStageQuad2D,
  val depthZ: Float,
  val normal3d: StageVec3,
  val shadeFactor: Float,
  val isVisible: Boolean,
  val vertices3d: List<StageVec3> = emptyList(),
  val normalStart3d: StageVec3 = normal3d,
  val normalEnd3d: StageVec3 = normal3d,
  val shadeFactorStart: Float = shadeFactor,
  val shadeFactorEnd: Float = shadeFactor,
  val arcStart: Float = uStart,
  val arcEnd: Float = uEnd,
)

/**
 * Geometric metrics for rendering an independent ground contact shadow beneath the 3D book solid,
 * without using HWUI [shadowElevation].
 */
@Immutable
data class BookStageShadowMetrics(
  val centerX: Float,
  val contactBiasX: Float,
  val spanPx: Float,
  val groundY: Float,
  val bookBottomY: Float,
  val depthSpreadPx: Float,
  val opacityFactor: Float,
)

@Immutable
data class BookStageCurvedQuad3D(
  val quad: BookStageQuad2D,
  val normal3d: StageVec3,
  val center3d: StageVec3,
  val depthZ: Float,
  val shadeFactor: Float,
  val isVisible: Boolean,
  val arcStepLenPx: Float,
  val vertices3d: List<StageVec3> = emptyList(),
  val normalStart3d: StageVec3 = normal3d,
  val normalEnd3d: StageVec3 = normal3d,
  val shadeFactorStart: Float = shadeFactor,
  val shadeFactorEnd: Float = shadeFactor,
)

@Immutable
data class BookStageBoardCornerQuad3D(
  val isFrontBoard: Boolean,
  val isSpineSide: Boolean,
  val isTop: Boolean,
  val depthLayer: BookStageDepthLayer,
  val quad: BookStageQuad2D,
  val normal3d: StageVec3,
  val depthZ: Float,
  val isVisible: Boolean,
)

/**
 * Analytic sample along the G2-continuous symmetric quintic spine profile (u in [0, 1] from back
 * hinge to front hinge) in local book coordinates.
 */
@Immutable
data class BookStageSpineProfilePoint(
  val u: Float,
  val localX: Float,
  val localZ: Float,
  val tangentX: Float,
  val tangentZ: Float,
  val normalLocal: StageVec3,
  val curvature: Float,
)

/**
 * Shared geometric sample for the rounded corner arcs (8.dp spine and 16.dp fore-edge).
 */
@Immutable
data class BookStageCornerArcSample(
  val fraction: Float,
  val angleRad: Float,
  val offsetFromSideEdge: Float,
  val offsetFromEndEdge: Float,
  val tangentX: Float,
  val tangentY: Float,
)

enum class BookStageSpineEndCapPartKind {
  HEADBAND_STEP_WALL,
  WOVEN_HEADBAND,
  SPINE_INNER_LINER,
  CORNER_CAVITY_BRIDGE,
  FRONT_INNER_CHEEK,
  BACK_INNER_CHEEK,
  SPINE_BOARD_CORNER_RIM,
}

@Immutable
data class BookStageSpineEndCapQuad3D(
  val isTop: Boolean,
  val partKind: BookStageSpineEndCapPartKind,
  val vertices3d: List<StageVec3>,
  val quad: BookStageQuad2D,
  val normal3d: StageVec3,
  val center3d: StageVec3,
  val depthZ: Float,
  val isVisible: Boolean,
  val stripeIndex: Int = 0,
  val uStart: Float = 0f,
  val uEnd: Float = 1f,
  val vStart: Float = 0f,
  val vEnd: Float = 1f,
)

/**
 * Analytic sample along the G2-continuous symmetric French Groove cross-section
 * (`u in [0, 1]` from spine hinge `-halfW` to cover board edge `-halfW + grooveWidthPx`).
 */
@Immutable
data class BookStageGrooveProfilePoint(
  val u: Float,
  val dxFromSpine: Float,
  val frontOffsetZ: Float,
  val backOffsetZ: Float,
  val frontSlopeDzDx: Float,
  val backSlopeDzDx: Float,
  val frontNormalLocal: StageVec3,
  val backNormalLocal: StageVec3,
)

/**
 * Single vertical 3D strip segment forming the continuous French Groove hinge depression on either
 * the front board (`isFront = true`) or back board (`isFront = false`).
 */
@Immutable
data class BookStageGrooveSegment(
  val isFront: Boolean,
  val colIndex: Int,
  val uStart: Float,
  val uEnd: Float,
  val localXStart: Float,
  val localXEnd: Float,
  val depthFracMid: Float,
  val depthFracStart: Float = depthFracMid,
  val depthFracEnd: Float = depthFracMid,
  val quad: BookStageQuad2D,
  val fullHeightQuad: BookStageQuad2D,
  val vertices3d: List<StageVec3>,
  val normal3d: StageVec3,
  val normalStart3d: StageVec3,
  val normalEnd3d: StageVec3,
  val depthZ: Float,
  val isVisible: Boolean,
  val facingRatio: Float,
)

/**
 * Explicit geometric end-cap closure bridging outer spine shell, board thickness, overhang cheeks,
 * and recessed page-block corners at the top (-Y) or bottom (+Y) of the spine.
 */
@Immutable
data class BookStageSpineEndCap(
  val isTop: Boolean,
  val quads: List<BookStageSpineEndCapQuad3D>,
  val isVisible: Boolean,
  val depthZ: Float,
)

/**
 * Complete rigid-body 3D projection for the Book Detail cinematic book stage.
 */
@Immutable
data class BookStage3dProjection(
  val pose: BookStage3dPose,
  val widthPx: Float,
  val heightPx: Float,
  val thicknessPx: Float,
  val frontBoardThicknessPx: Float,
  val backBoardThicknessPx: Float,
  val spineInsetPx: Float,
  val overhangForePx: Float,
  val overhangVertPx: Float,
  val spineCrownDepthPx: Float,
  val spineRadiusPx: Float,
  val foreRadiusPx: Float,
  val pageSpineRadiusX: Float,
  val pageSpineRadiusY: Float,
  val pageForeRadiusX: Float,
  val pageForeRadiusY: Float,
  val cameraDistPx: Float,
  val pageBlockWidthPx: Float,
  val pageBlockHeightPx: Float,
  val pageBlockDepthPx: Float,
  val outerVertices3d: List<StageVec3>,
  val outerVertices2d: List<Offset>,
  val pageVertices3d: List<StageVec3>,
  val pageVertices2d: List<Offset>,
  val faces: List<BookStage3dFace>,
  val visibleOrderedFaces: List<BookStage3dFace>,
  val spineSegments: List<BookStageSpineSegment>,
  val curvedSpineBodySegments: List<BookStageSpineSegment>,
  val spineTopCornerQuads: List<BookStageCurvedQuad3D>,
  val spineBottomCornerQuads: List<BookStageCurvedQuad3D>,
  val boardRimCornerQuads: List<BookStageBoardCornerQuad3D>,
  val pageForeCenterFace: BookStage3dFace,
  val pageTopCenterFace: BookStage3dFace,
  val pageBottomCenterFace: BookStage3dFace,
  val pageTopForeCornerQuads: List<BookStageCurvedQuad3D>,
  val pageBottomForeCornerQuads: List<BookStageCurvedQuad3D>,
  val pageTopSpineCornerQuads: List<BookStageCurvedQuad3D>,
  val pageBottomSpineCornerQuads: List<BookStageCurvedQuad3D>,
  val frontTopRimTrimmedQuad: BookStageQuad2D,
  val frontForeRimTrimmedQuad: BookStageQuad2D,
  val frontBottomRimTrimmedQuad: BookStageQuad2D,
  val backTopRimTrimmedQuad: BookStageQuad2D,
  val backForeRimTrimmedQuad: BookStageQuad2D,
  val backBottomRimTrimmedQuad: BookStageQuad2D,
  val frontFace: BookStage3dFace,
  val backFace: BookStage3dFace,
  val spineFace: BookStage3dFace,
  val foreEdgePagesFace: BookStage3dFace,
  val topEdgePagesFace: BookStage3dFace,
  val bottomEdgePagesFace: BookStage3dFace,
  val shadow: BookStageShadowMetrics,
  val boundsLeft: Float,
  val boundsTop: Float,
  val boundsRight: Float,
  val boundsBottom: Float,
  val spineProfileSamples: List<BookStageSpineProfilePoint> = emptyList(),
  val spineCornerArc8dpSamples: List<BookStageCornerArcSample> = emptyList(),
  val spineTopEndCap: BookStageSpineEndCap = BookStageSpineEndCap(isTop = true, quads = emptyList(), isVisible = false, depthZ = 0f),
  val spineBottomEndCap: BookStageSpineEndCap = BookStageSpineEndCap(isTop = false, quads = emptyList(), isVisible = false, depthZ = 0f),
  val hasVisibleCurvedSpine: Boolean = false,
  val visibleCurvedSpineDepthZ: Float = 0f,
  val spineRendersAfterFrontCover: Boolean = false,
  val spineRendersAfterBackCover: Boolean = false,
  val grooveWidthPx: Float = 0f,
  val frontGrooveDepthPx: Float = 0f,
  val backGrooveDepthPx: Float = 0f,
  val grooveProfileSamples: List<BookStageGrooveProfilePoint> = emptyList(),
  val frontGrooveSegments: List<BookStageGrooveSegment> = emptyList(),
  val backGrooveSegments: List<BookStageGrooveSegment> = emptyList(),
  val frontGrooveRendersAfterFrontCover: Boolean = false,
  val backGrooveRendersAfterBackCover: Boolean = false,
  val spineArcLengthPx: Float = thicknessPx,
  /**
   * Spine arc length of the finished book (formation progress 1) for the
   * same inputs. Constant across formation, so the spine label can be laid
   * out once in final-arc space and compressed onto the forming spine by
   * spineArcLengthPx / spineArcLengthFinalPx. Equals [spineArcLengthPx]
   * exactly at progress 1.
   */
  val spineArcLengthFinalPx: Float = spineArcLengthPx,
  /** Marco 1 formation progress this projection was resolved at (1 = complete book). */
  val formationProgress: Float = 1f,
) {
  fun trimmedRimQuad(role: BookStageFaceRole): BookStageQuad2D? =
    when (role) {
      BookStageFaceRole.FRONT_BOARD_TOP_RIM -> frontTopRimTrimmedQuad
      BookStageFaceRole.FRONT_BOARD_FORE_RIM -> frontForeRimTrimmedQuad
      BookStageFaceRole.FRONT_BOARD_BOTTOM_RIM -> frontBottomRimTrimmedQuad
      BookStageFaceRole.BACK_BOARD_TOP_RIM -> backTopRimTrimmedQuad
      BookStageFaceRole.BACK_BOARD_FORE_RIM -> backForeRimTrimmedQuad
      BookStageFaceRole.BACK_BOARD_BOTTOM_RIM -> backBottomRimTrimmedQuad
      else -> null
    }
}

object BookStage3dDefaults {
  const val SPINE_SEGMENT_COUNT: Int = 24
  const val CORNER_CURVE_STEPS: Int = 16
  const val GROOVE_SEGMENT_COUNT: Int = CORNER_CURVE_STEPS
  const val GROOVE_MAX_BOARD_DEPTH_RATIO: Float = 0.54f
  val BOARD_OVERHANG_DP: Dp = 2.4.dp
  val FRONT_BOARD_BASE_DP: Dp = 2.5.dp
  val BACK_BOARD_BASE_DP: Dp = 2.1.dp
  val SHADOW_GAP_DP: Dp = 2.5.dp
  const val MIN_CAMERA_HEIGHT_MULTIPLIER: Float = 2.8f
  const val SPINE_CROWN_RATIO: Float = 0.085f
  const val MAX_THICKNESS_STAGE_WIDTH_RATIO: Float = 0.25f
}

fun normalizeStageAngleDeg(angleDeg: Float): Float {
  if (!angleDeg.isFinite()) return 0f
  val mod = angleDeg % 360f
  return if (mod < 0f) mod + 360f else mod
}

fun clampStagePitchDeg(pitchDeg: Float): Float {
  if (!pitchDeg.isFinite()) return 0f
  return pitchDeg.coerceIn(BookStage3dPose.MIN_PITCH_DEG, BookStage3dPose.MAX_PITCH_DEG)
}

/**
 * Computes effective thickness in pixels for the Book Detail stage using the shared logarithmic
 * [calculateBookThicknessSpec] and [calculateEffectiveBookThicknessPx] functions without modifying
 * search-gallery constants.
 */
fun calculateStageBookThicknessPx(
  coverWidthPx: Float,
  totalPages: Int?,
  densityScale: Float,
): Float {
  val safeDensity = densityScale.coerceAtLeast(0.5f)
  val spec = calculateBookThicknessSpec(totalPages)
  val fallbackPx = spec.thicknessDp.value * safeDensity
  val minPx = Book3dDefaults.THICKNESS_BOUND_MIN_DP * safeDensity
  val scaledMaxPx =
    maxOf(
      Book3dDefaults.THICKNESS_BOUND_MAX_DP * safeDensity,
      coverWidthPx.coerceAtLeast(0f) * BookStage3dDefaults.MAX_THICKNESS_STAGE_WIDTH_RATIO,
    )
  return calculateEffectiveBookThicknessPx(
    coverWidthPx = coverWidthPx,
    fallbackThicknessPx = fallbackPx,
    normalizedThickness = spec.normalizedThickness,
    minThicknessPx = minPx,
    maxThicknessPx = scaledMaxPx,
  )
}

/**
 * Spine arc length of the finished book (formation progress 1) for a cover
 * of [coverWidthPx] and full [thicknessPx]: the same quintic half-spine
 * profile and 128-step arc-length sum [calculateBookStage3dProjection]
 * evaluates for `spineArcLengthFinalPx`, extracted so the flat 2D cover
 * (Marco 3.2) can resolve the identical unwrapped-binding patina window
 * without running a whole projection. At full formation the projection's
 * formed arc equals this value exactly (same crown, same control points).
 */
internal fun resolveFinalSpineArcLengthPx(
  coverWidthPx: Float,
  thicknessPx: Float,
): Float {
  val safeW = if (coverWidthPx.isFinite()) coverWidthPx.coerceAtLeast(1f) else 1f
  val fullD = if (thicknessPx.isFinite()) thicknessPx.coerceAtLeast(0f) else 0f
  val maxCrown = safeW * 0.06f
  val halfD = fullD * 0.5f
  val minCrown = min(0.5f, maxCrown * 0.5f)
  val crownDepth = (fullD * BookStage3dDefaults.SPINE_CROWN_RATIO).coerceIn(minCrown, maxCrown)
  val t0 = crownDepth * 0.28f
  val a3 = crownDepth * 0.24f
  val t1 = halfD * 0.30f
  val bxCtrl = floatArrayOf(0f, -t0, -2f * t0, -crownDepth + a3, -crownDepth, -crownDepth)
  val bzCtrl = floatArrayOf(halfD, halfD, halfD, 2f * t1, t1, 0f)
  fun evalQuintic1D(ctrl: FloatArray, s: Float): Float {
    val t = s.coerceIn(0f, 1f)
    val omt = 1f - t
    val omt2 = omt * omt
    val t2 = t * t
    return omt2 * omt2 * omt * ctrl[0] +
      5f * omt2 * omt2 * t * ctrl[1] +
      10f * omt2 * omt * t2 * ctrl[2] +
      10f * omt2 * t2 * t * ctrl[3] +
      5f * omt * t2 * t2 * ctrl[4] +
      t2 * t2 * t * ctrl[5]
  }
  val halfLutSteps = 128
  var halfLen = 0f
  var prevX = evalQuintic1D(bxCtrl, 0f)
  var prevZ = evalQuintic1D(bzCtrl, 0f)
  for (step in 1..halfLutSteps) {
    val s = step.toFloat() / halfLutSteps.toFloat()
    val cx = evalQuintic1D(bxCtrl, s)
    val cz = evalQuintic1D(bzCtrl, s)
    halfLen += sqrt((cx - prevX) * (cx - prevX) + (cz - prevZ) * (cz - prevZ))
    prevX = cx
    prevZ = cz
  }
  return max(fullD, halfLen * 2f)
}

/**
 * Computes the complete unified 3D solid projection for a closed hardcover book at arbitrary
 * [pose] (`yaw` 0°..360°, `pitch` ~±26°).
 *
 * Vertex layout in local space (centered at origin, +X right, +Y down, +Z away):
 * Outer shell vertices [0..7]:
 * - 0: FTL (-halfW, -halfH, -halfD)
 * - 1: FTR (+halfW, -halfH, -halfD)
 * - 2: FBR (+halfW, +halfH, -halfD)
 * - 3: FBL (-halfW, +halfH, -halfD)
 * - 4: BTL (+halfW, -halfH, +halfD)  (fore-edge top on back)
 * - 5: BTR (-halfW, -halfH, +halfD)  (spine top on back)
 * - 6: BBR (-halfW, +halfH, +halfD)  (spine bottom on back)
 * - 7: BBL (+halfW, +halfH, +halfD)  (fore-edge bottom on back)
 */
fun calculateBookStage3dProjection(
  widthPx: Float,
  heightPx: Float,
  thicknessPx: Float,
  pose: BookStage3dPose = BookStage3dPose(),
  centerX: Float = widthPx * 0.5f,
  centerY: Float = heightPx * 0.5f,
  cameraDistPx: Float = maxOf(widthPx * 3.2f, heightPx * BookStage3dDefaults.MIN_CAMERA_HEIGHT_MULTIPLIER),
  boardOverhangPx: Float = widthPx * 0.015f,
  frontBoardTargetPx: Float = thicknessPx * 0.16f,
  backBoardTargetPx: Float = thicknessPx * 0.14f,
  shadowGapPx: Float = heightPx * 0.010f,
  spineRadiusPx: Float = widthPx * 0.052f,
  foreRadiusPx: Float = widthPx * 0.105f,
  formationProgress: Float = 1f,
): BookStage3dProjection {
  // Marco 1: formation scales the finished book's own geometry. At progress 1
  // every factor is exactly 1 and this function is byte-for-byte the previous
  // projection; at 0 thickness, boards, overhang, crown, groove and shadow
  // are all zero and the pose is exactly frontal, so the solid itself is the
  // flat cover, not a complete book with hidden parts.
  val formation = resolveBookStage3dFormationFactors(formationProgress)
  val safeW = if (widthPx.isFinite()) widthPx.coerceAtLeast(1f) else 1f
  val safeH = if (heightPx.isFinite()) heightPx.coerceAtLeast(1f) else 1f
  val fullD = if (thicknessPx.isFinite()) thicknessPx.coerceAtLeast(2f) else 2f
  val safeD = fullD * formation.thicknessFactor
  val safeCenterX = if (centerX.isFinite()) centerX else safeW * 0.5f
  val safeCenterY = if (centerY.isFinite()) centerY else safeH * 0.5f
  val safeShadowGap =
    (if (shadowGapPx.isFinite()) shadowGapPx.coerceAtLeast(0f) else 0f) *
      formation.shadowFactor

  val formedPose = resolveBookStageFormationPose(pose, formation.poseFactor)
  val normalizedYaw = normalizeStageAngleDeg(formedPose.yawDeg)
  val clampedPitch = clampStagePitchDeg(formedPose.pitchDeg)
  val resolvedPose = BookStage3dPose(yawDeg = normalizedYaw, pitchDeg = clampedPitch)

  val halfW = safeW * 0.5f
  val halfH = safeH * 0.5f
  val halfD = safeD * 0.5f

  // Board thickness & protective overhang bounded strictly so paper block always stays enclosed
  val maxTotalBoards = safeD * 0.42f
  val maxFrontBoard = safeD * 0.22f
  val minFrontBoard = min(0.8f, maxFrontBoard * 0.5f)
  val safeFrontTarget =
    (if (frontBoardTargetPx.isFinite()) frontBoardTargetPx else fullD * 0.16f) *
      formation.boardFactor
  val rawFrontBoard = safeFrontTarget.coerceIn(minFrontBoard, maxFrontBoard)

  val maxBackBoard = safeD * 0.20f
  val minBackBoard = min(0.8f, maxBackBoard * 0.5f)
  val safeBackTarget =
    (if (backBoardTargetPx.isFinite()) backBoardTargetPx else fullD * 0.14f) *
      formation.boardFactor
  val rawBackBoard = safeBackTarget.coerceIn(minBackBoard, maxBackBoard)

  val boardScale =
    if (rawFrontBoard + rawBackBoard > maxTotalBoards && (rawFrontBoard + rawBackBoard) > 0f) {
      maxTotalBoards / (rawFrontBoard + rawBackBoard)
    } else {
      1f
    }
  val frontBoardThickness = rawFrontBoard * boardScale
  val backBoardThickness = rawBackBoard * boardScale
  val spineInset = maxOf(frontBoardThickness, backBoardThickness).coerceAtMost(safeW * 0.20f)

  val safeOverhangTarget =
    (if (boardOverhangPx.isFinite()) boardOverhangPx else safeW * 0.015f) *
      formation.overhangFactor
  val maxOverhangFore = safeW * 0.06f
  val minOverhangFore = min(0.5f * formation.overhangFactor, maxOverhangFore * 0.5f)
  val overhangFore = safeOverhangTarget.coerceIn(minOverhangFore, maxOverhangFore)

  val maxOverhangVert = safeH * 0.05f
  val minOverhangVert = min(0.5f * formation.overhangFactor, maxOverhangVert * 0.5f)
  val overhangVert = safeOverhangTarget.coerceIn(minOverhangVert, maxOverhangVert)

  val safeSpineR =
    (if (spineRadiusPx.isFinite()) spineRadiusPx else safeW * 0.052f)
      .coerceIn(0f, min(safeW * 0.20f, safeH * 0.16f))
  val safeForeR =
    (if (foreRadiusPx.isFinite()) foreRadiusPx else safeW * 0.105f)
      .coerceIn(0f, min(safeW * 0.35f, safeH * 0.25f))

  val maxCrown = safeW * 0.06f
  val minCrown = min(0.5f * formation.thicknessFactor, maxCrown * 0.5f)
  val spineCrownDepth = (safeD * BookStage3dDefaults.SPINE_CROWN_RATIO).coerceIn(minCrown, maxCrown)

  val zFrontOuter = -halfD
  val zFrontInner = -halfD + frontBoardThickness
  val zBackInner = +halfD - backBoardThickness
  val zBackOuter = +halfD

  val pageLeftX = -halfW + spineInset
  val pageRightX = +halfW - overhangFore
  val pageTopY = -halfH + overhangVert
  val pageBotY = +halfH - overhangVert

  val pageBlockWidth = (pageRightX - pageLeftX).coerceAtLeast(0f)
  val pageBlockHeight = (pageBotY - pageTopY).coerceAtLeast(0f)
  val pageBlockDepth = (zBackInner - zFrontInner).coerceAtLeast(0f)

  // Concentric rounded page-block corner radii strictly nested inside the outer 8dp / 16dp boards
  val pageForeRadiusX =
    (safeForeR - overhangFore).coerceIn(0f, min(pageBlockWidth * 0.45f, pageBlockHeight * 0.35f))
  val pageForeRadiusY =
    (safeForeR - overhangVert).coerceIn(0f, min(pageBlockWidth * 0.45f, pageBlockHeight * 0.35f))
  val pageSpineRadiusX =
    (safeSpineR - spineInset).coerceIn(0f, min(pageBlockWidth * 0.35f, pageBlockHeight * 0.30f))
  val pageSpineRadiusY =
    (safeSpineR - overhangVert).coerceIn(0f, min(pageBlockWidth * 0.35f, pageBlockHeight * 0.30f))

  val rawCamZ =
    if (cameraDistPx.isFinite()) {
      cameraDistPx
    } else {
      maxOf(safeW * 3.2f, safeH * BookStage3dDefaults.MIN_CAMERA_HEIGHT_MULTIPLIER)
    }
  val safeCamZ =
    rawCamZ
      .coerceAtLeast(safeW * 1.8f)
      .coerceAtLeast(safeH * BookStage3dDefaults.MIN_CAMERA_HEIGHT_MULTIPLIER)
      .coerceAtLeast(safeD * 2.5f)
  val cameraPos = StageVec3(0f, 0f, -safeCamZ)

  val yawRad = normalizedYaw * (PI / 180.0)
  val pitchRad = clampedPitch * (PI / 180.0)
  val cosY = cos(yawRad).toFloat()
  val sinY = sin(yawRad).toFloat()
  val cosP = cos(pitchRad).toFloat()
  val sinP = sin(pitchRad).toFloat()

  fun transformVec(v: StageVec3): StageVec3 {
    // Rotate around Y (yaw) first
    val x1 = v.x * cosY + v.z * sinY
    val y1 = v.y
    val z1 = -v.x * sinY + v.z * cosY
    // Rotate around X (pitch) second
    val x2 = x1
    val y2 = y1 * cosP - z1 * sinP
    val z2 = y1 * sinP + z1 * cosP
    return StageVec3(x2, y2, z2)
  }

  fun projectVec(v3: StageVec3): Offset {
    val denom = (safeCamZ + v3.z).coerceAtLeast(safeCamZ * 0.25f)
    val scale = safeCamZ / denom
    return Offset(
      x = safeCenterX + v3.x * scale,
      y = safeCenterY + v3.y * scale,
    )
  }

  // Outer shell corners [0..7]
  val outerLocal =
    listOf(
      StageVec3(-halfW, -halfH, zFrontOuter), // 0: FTL
      StageVec3(+halfW, -halfH, zFrontOuter), // 1: FTR
      StageVec3(+halfW, +halfH, zFrontOuter), // 2: FBR
      StageVec3(-halfW, +halfH, zFrontOuter), // 3: FBL
      StageVec3(+halfW, -halfH, zBackOuter), // 4: BTL (fore-top)
      StageVec3(-halfW, -halfH, zBackOuter), // 5: BTR (spine-top)
      StageVec3(-halfW, +halfH, zBackOuter), // 6: BBR (spine-bottom)
      StageVec3(+halfW, +halfH, zBackOuter), // 7: BBL (fore-bottom)
    )
  // Front inner board plane [0..3], Back inner board plane [4..7]
  val boardInnerLocal =
    listOf(
      StageVec3(-halfW, -halfH, zFrontInner), // 0: FITL
      StageVec3(+halfW, -halfH, zFrontInner), // 1: FITR
      StageVec3(+halfW, +halfH, zFrontInner), // 2: FIBR
      StageVec3(-halfW, +halfH, zFrontInner), // 3: FIBL
      StageVec3(+halfW, -halfH, zBackInner), // 4: BITL (fore-top)
      StageVec3(-halfW, -halfH, zBackInner), // 5: BITR (spine-top)
      StageVec3(-halfW, +halfH, zBackInner), // 6: BIBR (spine-bottom)
      StageVec3(+halfW, +halfH, zBackInner), // 7: BIBL (fore-bottom)
    )
  // Recessed paper block [0..7]
  val pageLocal =
    listOf(
      StageVec3(pageLeftX, pageTopY, zFrontInner), // 0: P_FTL (spine-top-front)
      StageVec3(pageRightX, pageTopY, zFrontInner), // 1: P_FTR (fore-top-front)
      StageVec3(pageRightX, pageBotY, zFrontInner), // 2: P_FBR (fore-bottom-front)
      StageVec3(pageLeftX, pageBotY, zFrontInner), // 3: P_FBL (spine-bottom-front)
      StageVec3(pageRightX, pageTopY, zBackInner), // 4: P_BTL (fore-top-back)
      StageVec3(pageLeftX, pageTopY, zBackInner), // 5: P_BTR (spine-top-back)
      StageVec3(pageLeftX, pageBotY, zBackInner), // 6: P_BBR (spine-bottom-back)
      StageVec3(pageRightX, pageBotY, zBackInner), // 7: P_BBL (fore-bottom-back)
    )
  // Overhang lip vertices along the inner board planes matching page perimeter
  val frontLipEdgeLocal =
    listOf(
      StageVec3(pageRightX, -halfH, zFrontInner), // 0: top-fore overhang junction
      StageVec3(pageRightX, pageTopY, zFrontInner), // 1: P_FTR
      StageVec3(pageRightX, pageBotY, zFrontInner), // 2: P_FBR
      StageVec3(pageRightX, +halfH, zFrontInner), // 3: bottom-fore overhang junction
      StageVec3(pageLeftX, pageTopY, zFrontInner), // 4: P_FTL
      StageVec3(pageLeftX, pageBotY, zFrontInner), // 5: P_FBL
    )
  val backLipEdgeLocal =
    listOf(
      StageVec3(pageRightX, -halfH, zBackInner), // 0
      StageVec3(pageRightX, pageTopY, zBackInner), // 1: P_BTL
      StageVec3(pageRightX, pageBotY, zBackInner), // 2: P_BBL
      StageVec3(pageRightX, +halfH, zBackInner), // 3
      StageVec3(pageLeftX, pageTopY, zBackInner), // 4: P_BTR
      StageVec3(pageLeftX, pageBotY, zBackInner), // 5: P_BBR
    )

  val outer3d = outerLocal.map(::transformVec)
  val outer2d = outer3d.map(::projectVec)
  val inner3d = boardInnerLocal.map(::transformVec)
  val inner2d = inner3d.map(::projectVec)
  val page3d = pageLocal.map(::transformVec)
  val page2d = page3d.map(::projectVec)
  val frontLip3d = frontLipEdgeLocal.map(::transformVec)
  val frontLip2d = frontLip3d.map(::projectVec)
  val backLip3d = backLipEdgeLocal.map(::transformVec)
  val backLip2d = backLip3d.map(::projectVec)

  fun buildFace(
    role: BookStageFaceRole,
    depthLayer: BookStageDepthLayer,
    v3: List<StageVec3>,
    v2: List<Offset>,
    localNormal: StageVec3,
  ): BookStage3dFace {
    val n3 = transformVec(localNormal).normalized()
    val cx3 = (v3[0].x + v3[1].x + v3[2].x + v3[3].x) * 0.25f
    val cy3 = (v3[0].y + v3[1].y + v3[2].y + v3[3].y) * 0.25f
    val cz3 = (v3[0].z + v3[1].z + v3[2].z + v3[3].z) * 0.25f
    val center3 = StageVec3(cx3, cy3, cz3)
    val toCam = (cameraPos - center3).normalized()
    val facingRatio = n3.dot(toCam)
    val quad = BookStageQuad2D(v2[0], v2[1], v2[2], v2[3])
    // Require positive perspective dot product AND positive projected clockwise area (prevents zero/inverted faces)
    val isVisible = facingRatio > 1e-4f && quad.signedScreenArea() > 0.25f
    return BookStage3dFace(
      role = role,
      depthLayer = depthLayer,
      quad = quad,
      vertices3d = v3,
      normal3d = n3,
      center3d = center3,
      depthZ = cz3,
      isVisible = isVisible,
      facingRatio = facingRatio,
    )
  }

  // Primary faces
  val frontFace =
    buildFace(
      role = BookStageFaceRole.FRONT_COVER,
      depthLayer = BookStageDepthLayer.OUTER_COVER_OR_SPINE,
      v3 = listOf(outer3d[0], outer3d[1], outer3d[2], outer3d[3]),
      v2 = listOf(outer2d[0], outer2d[1], outer2d[2], outer2d[3]),
      localNormal = StageVec3(0f, 0f, -1f),
    )

  val backFace =
    buildFace(
      role = BookStageFaceRole.BACK_COVER,
      depthLayer = BookStageDepthLayer.OUTER_COVER_OR_SPINE,
      v3 = listOf(outer3d[4], outer3d[5], outer3d[6], outer3d[7]),
      v2 = listOf(outer2d[4], outer2d[5], outer2d[6], outer2d[7]),
      localNormal = StageVec3(0f, 0f, +1f),
    )

  val spineFace =
    buildFace(
      role = BookStageFaceRole.SPINE,
      depthLayer = BookStageDepthLayer.OUTER_COVER_OR_SPINE,
      v3 = listOf(outer3d[5], outer3d[0], outer3d[3], outer3d[6]),
      v2 = listOf(outer2d[5], outer2d[0], outer2d[3], outer2d[6]),
      localNormal = StageVec3(-1f, 0f, 0f),
    )

  // G2-continuous symmetric quintic Bezier spine profile (u = 0 at back hinge -> u = 1 at front hinge).
  // Half-spine control points P0..P5 connect (-halfW, +halfD) to (-halfW - crown, 0) with:
  // - z'(0) = 0, z''(0) = 0 -> exact G0, G1, G2 (k=0) match with flat Back/Front covers;
  // - x'(1) = 0, z''(1) = 0 -> exact C2/G2 match across spine apex (u = 0.5).
  val segCount = BookStage3dDefaults.SPINE_SEGMENT_COUNT
  val halfSpineT0 = spineCrownDepth * 0.28f
  val halfSpineA3 = spineCrownDepth * 0.24f
  val halfSpineT1 = halfD * 0.30f
  val bxCtrl = floatArrayOf(0f, -halfSpineT0, -2f * halfSpineT0, -spineCrownDepth + halfSpineA3, -spineCrownDepth, -spineCrownDepth)
  val bzCtrl = floatArrayOf(zBackOuter, zBackOuter, zBackOuter, 2f * halfSpineT1, halfSpineT1, 0f)

  fun evalQuintic1D(ctrl: FloatArray, s: Float): Float {
    val t = s.coerceIn(0f, 1f)
    val omt = 1f - t
    val omt2 = omt * omt
    val t2 = t * t
    return omt2 * omt2 * omt * ctrl[0] +
      5f * omt2 * omt2 * t * ctrl[1] +
      10f * omt2 * omt * t2 * ctrl[2] +
      10f * omt2 * t2 * t * ctrl[3] +
      5f * omt * t2 * t2 * ctrl[4] +
      t2 * t2 * t * ctrl[5]
  }

  fun evalQuinticDeriv1D(ctrl: FloatArray, s: Float): Float {
    val t = s.coerceIn(0f, 1f)
    val omt = 1f - t
    val omt2 = omt * omt
    val t2 = t * t
    val d0 = ctrl[1] - ctrl[0]
    val d1 = ctrl[2] - ctrl[1]
    val d2 = ctrl[3] - ctrl[2]
    val d3 = ctrl[4] - ctrl[3]
    val d4 = ctrl[5] - ctrl[4]
    return 5f * (
      omt2 * omt2 * d0 +
        4f * omt2 * omt * t * d1 +
        6f * omt2 * t2 * d2 +
        4f * omt * t2 * t * d3 +
        t2 * t2 * d4
      )
  }

  fun evalQuinticSecondDeriv1D(ctrl: FloatArray, s: Float): Float {
    val t = s.coerceIn(0f, 1f)
    val omt = 1f - t
    val omt2 = omt * omt
    val t2 = t * t
    val dd0 = ctrl[2] - 2f * ctrl[1] + ctrl[0]
    val dd1 = ctrl[3] - 2f * ctrl[2] + ctrl[1]
    val dd2 = ctrl[4] - 2f * ctrl[3] + ctrl[2]
    val dd3 = ctrl[5] - 2f * ctrl[4] + ctrl[3]
    return 20f * (omt2 * omt * dd0 + 3f * omt2 * t * dd1 + 3f * omt * t2 * dd2 + t2 * t * dd3)
  }

  fun evalSpineProfile(uRaw: Float): BookStageSpineProfilePoint {
    val u = uRaw.coerceIn(0f, 1f)
    val isBackHalf = u <= 0.5f
    val s = if (isBackHalf) u * 2f else (1f - u) * 2f
    val relX = evalQuintic1D(bxCtrl, s)
    val z = if (isBackHalf) evalQuintic1D(bzCtrl, s) else -evalQuintic1D(bzCtrl, s)
    val dxDs = evalQuinticDeriv1D(bxCtrl, s)
    val dzDs = evalQuinticDeriv1D(bzCtrl, s)
    val ddxDs2 = evalQuinticSecondDeriv1D(bxCtrl, s)
    val ddzDs2 = evalQuinticSecondDeriv1D(bzCtrl, s)
    val dxDu = if (isBackHalf) 2f * dxDs else -2f * dxDs
    val dzDu = 2f * dzDs
    val ddxDu2 = 4f * ddxDs2
    val ddzDu2 = if (isBackHalf) 4f * ddzDs2 else -4f * ddzDs2
    val speedSq = dxDu * dxDu + dzDu * dzDu
    val speed = sqrt(speedSq).coerceAtLeast(1e-6f)
    val curv = (dxDu * ddzDu2 - dzDu * ddxDu2) / (speed * speedSq).coerceAtLeast(1e-6f)
    val normalLocal = StageVec3(dzDu, 0f, -dxDu).normalized()
    return BookStageSpineProfilePoint(
      u = u,
      localX = -halfW + relX,
      localZ = z,
      tangentX = dxDu,
      tangentZ = dzDu,
      normalLocal = normalLocal,
      curvature = curv,
    )
  }

  // Hybrid arc-length + tangent-turn LUT on the symmetric half-spine so strips stay dense on curved shoulders
  val halfLutSteps = 128
  val halfCumLen = FloatArray(halfLutSteps + 1)
  val halfAngle = FloatArray(halfLutSteps + 1)
  var prevX = evalQuintic1D(bxCtrl, 0f)
  var prevZ = evalQuintic1D(bzCtrl, 0f)
  for (step in 1..halfLutSteps) {
    val s = step.toFloat() / halfLutSteps.toFloat()
    val cx = evalQuintic1D(bxCtrl, s)
    val cz = evalQuintic1D(bzCtrl, s)
    halfCumLen[step] = halfCumLen[step - 1] + sqrt((cx - prevX) * (cx - prevX) + (cz - prevZ) * (cz - prevZ))
    val dxDs = -evalQuinticDeriv1D(bxCtrl, s)
    val dzDs = -evalQuinticDeriv1D(bzCtrl, s)
    halfAngle[step] = kotlin.math.atan2(dzDs.coerceAtLeast(0f), dxDs.coerceAtLeast(1e-6f))
    prevX = cx
    prevZ = cz
  }
  val totalHalfLen = halfCumLen[halfLutSteps].coerceAtLeast(1e-4f)
  val halfWeight =
    FloatArray(halfLutSteps + 1) { step ->
      val arcFrac = halfCumLen[step] / totalHalfLen
      val angleFrac = (halfAngle[step] / (PI * 0.5).toFloat()).coerceIn(0f, 1f)
      0.38f * arcFrac + 0.62f * angleFrac
    }

  fun halfParameterAtArcFraction(frac: Float): Float {
    val target = frac.coerceIn(0f, 1f) * halfWeight[halfLutSteps].coerceAtLeast(1e-4f)
    for (step in 0 until halfLutSteps) {
      val l0 = halfWeight[step]
      val l1 = halfWeight[step + 1]
      if (target <= l1 || step == halfLutSteps - 1) {
        val span = (l1 - l0).coerceAtLeast(1e-6f)
        val localFrac = ((target - l0) / span).coerceIn(0f, 1f)
        return (step + localFrac) / halfLutSteps.toFloat()
      }
    }
    return 1f
  }

  fun halfArcFractionAtS(s: Float): Float {
    val scaled = s.coerceIn(0f, 1f) * halfLutSteps.toFloat()
    val idx = scaled.toInt().coerceIn(0, halfLutSteps - 1)
    val frac = scaled - idx.toFloat()
    val len = halfCumLen[idx] + (halfCumLen[idx + 1] - halfCumLen[idx]) * frac
    return (len / totalHalfLen).coerceIn(0f, 1f)
  }

  fun fullArcFractionAtU(u: Float): Float {
    val uc = u.coerceIn(0f, 1f)
    return if (uc <= 0.5f) {
      0.5f * halfArcFractionAtS(uc * 2f)
    } else {
      1f - 0.5f * halfArcFractionAtS((1f - uc) * 2f)
    }
  }

  val halfSegCount = (segCount / 2).coerceAtLeast(1)
  val totalUniformCount = halfSegCount * 2
  val spineBoundaryUs =
    FloatArray(totalUniformCount + 1) { i ->
      when {
        i == 0 -> 0f
        i < halfSegCount -> 0.5f * halfParameterAtArcFraction(i.toFloat() / halfSegCount.toFloat())
        i == halfSegCount -> 0.5f
        i < totalUniformCount -> 1f - 0.5f * halfParameterAtArcFraction((totalUniformCount - i).toFloat() / halfSegCount.toFloat())
        else -> 1f
      }
    }
  val spineBoundaryArcFracs =
    FloatArray(totalUniformCount + 1) { i ->
      when {
        i == 0 -> 0f
        i == halfSegCount -> 0.5f
        i == totalUniformCount -> 1f
        else -> fullArcFractionAtU(spineBoundaryUs[i])
      }
    }

  val spineProfileSamples = List(totalUniformCount + 1) { i -> evalSpineProfile(spineBoundaryUs[i]) }
  val spineMidSamples =
    List(totalUniformCount) { i ->
      evalSpineProfile((spineBoundaryUs[i] + spineBoundaryUs[i + 1]) * 0.5f)
    }

  val spineCrownPointsTop3d = ArrayList<StageVec3>(totalUniformCount + 1)
  val spineCrownPointsBot3d = ArrayList<StageVec3>(totalUniformCount + 1)
  val spineCrownPointsTop2d = ArrayList<Offset>(totalUniformCount + 1)
  val spineCrownPointsBot2d = ArrayList<Offset>(totalUniformCount + 1)
  for (i in 0..totalUniformCount) {
    if (i == 0) {
      spineCrownPointsTop3d.add(outer3d[5])
      spineCrownPointsBot3d.add(outer3d[6])
      spineCrownPointsTop2d.add(outer2d[5])
      spineCrownPointsBot2d.add(outer2d[6])
    } else if (i == totalUniformCount) {
      spineCrownPointsTop3d.add(outer3d[0])
      spineCrownPointsBot3d.add(outer3d[3])
      spineCrownPointsTop2d.add(outer2d[0])
      spineCrownPointsBot2d.add(outer2d[3])
    } else {
      val pt = spineProfileSamples[i]
      val topV3 = transformVec(StageVec3(pt.localX, -halfH, pt.localZ))
      val botV3 = transformVec(StageVec3(pt.localX, +halfH, pt.localZ))
      spineCrownPointsTop3d.add(topV3)
      spineCrownPointsBot3d.add(botV3)
      spineCrownPointsTop2d.add(projectVec(topV3))
      spineCrownPointsBot2d.add(projectVec(botV3))
    }
  }

  val spineSegments =
    List(totalUniformCount) { i ->
      val uStart = spineBoundaryUs[i]
      val uEnd = spineBoundaryUs[i + 1]
      val mid = spineMidSamples[i]
      val tl3 = spineCrownPointsTop3d[i]
      val tr3 = spineCrownPointsTop3d[i + 1]
      val br3 = spineCrownPointsBot3d[i + 1]
      val bl3 = spineCrownPointsBot3d[i]
      val quad =
        BookStageQuad2D(
          topLeft = spineCrownPointsTop2d[i],
          topRight = spineCrownPointsTop2d[i + 1],
          bottomRight = spineCrownPointsBot2d[i + 1],
          bottomLeft = spineCrownPointsBot2d[i],
        )
      val c3 =
        StageVec3(
          (tl3.x + tr3.x + br3.x + bl3.x) * 0.25f,
          (tl3.y + tr3.y + br3.y + bl3.y) * 0.25f,
          (tl3.z + tr3.z + br3.z + bl3.z) * 0.25f,
        )
      val worldSegNormal = transformVec(mid.normalLocal).normalized()
      val n0 = transformVec(spineProfileSamples[i].normalLocal).normalized()
      val n1 = transformVec(spineProfileSamples[i + 1].normalLocal).normalized()
      val toCam0 = (cameraPos - tl3).normalized()
      val toCam1 = (cameraPos - tr3).normalized()
      val toCam = (cameraPos - c3).normalized()
      val anyEdgeFacing = worldSegNormal.dot(toCam) > 1e-4f || n0.dot(toCam0) > 1e-4f || n1.dot(toCam1) > 1e-4f
      val segVisible = anyEdgeFacing && quad.signedScreenArea() > 0.01f
      val shade = ((-halfW - mid.localX) / spineCrownDepth.coerceAtLeast(1e-4f)).coerceIn(0f, 1f)
      BookStageSpineSegment(
        index = i,
        uStart = uStart,
        uEnd = uEnd,
        quad = quad,
        depthZ = c3.z,
        normal3d = worldSegNormal,
        shadeFactor = shade,
        isVisible = segVisible,
        vertices3d = listOf(tl3, tr3, br3, bl3),
      )
    }

  // Straight spine body segments constrained to [-halfH + safeSpineR .. +halfH - safeSpineR]
  val spineBodyTopY = -halfH + safeSpineR
  val spineBodyBotY = +halfH - safeSpineR
  val curvedSpineBodySegments =
    List(totalUniformCount) { i ->
      val p0 = spineProfileSamples[i]
      val p1 = spineProfileSamples[i + 1]
      val mid = spineMidSamples[i]
      val tl3 = transformVec(StageVec3(p0.localX, spineBodyTopY, p0.localZ))
      val tr3 = transformVec(StageVec3(p1.localX, spineBodyTopY, p1.localZ))
      val br3 = transformVec(StageVec3(p1.localX, spineBodyBotY, p1.localZ))
      val bl3 = transformVec(StageVec3(p0.localX, spineBodyBotY, p0.localZ))
      val quad = BookStageQuad2D(projectVec(tl3), projectVec(tr3), projectVec(br3), projectVec(bl3))
      val c3 =
        StageVec3(
          (tl3.x + tr3.x + br3.x + bl3.x) * 0.25f,
          (tl3.y + tr3.y + br3.y + bl3.y) * 0.25f,
          (tl3.z + tr3.z + br3.z + bl3.z) * 0.25f,
        )
      val worldSegNormal = transformVec(mid.normalLocal).normalized()
      val n0 = transformVec(p0.normalLocal).normalized()
      val n1 = transformVec(p1.normalLocal).normalized()
      val toCam0 = (cameraPos - tl3).normalized()
      val toCam1 = (cameraPos - tr3).normalized()
      val toCam = (cameraPos - c3).normalized()
      val anyEdgeFacing = worldSegNormal.dot(toCam) > 1e-4f || n0.dot(toCam0) > 1e-4f || n1.dot(toCam1) > 1e-4f
      val segVisible = anyEdgeFacing && quad.signedScreenArea() > 0.01f
      val invCrown = spineCrownDepth.coerceAtLeast(1e-4f)
      val shade = ((-halfW - mid.localX) / invCrown).coerceIn(0f, 1f)
      val shadeStart = ((-halfW - p0.localX) / invCrown).coerceIn(0f, 1f)
      val shadeEnd = ((-halfW - p1.localX) / invCrown).coerceIn(0f, 1f)
      BookStageSpineSegment(
        index = i,
        uStart = p0.u,
        uEnd = p1.u,
        quad = quad,
        depthZ = c3.z,
        normal3d = worldSegNormal,
        shadeFactor = shade,
        isVisible = segVisible,
        vertices3d = listOf(tl3, tr3, br3, bl3),
        normalStart3d = n0,
        normalEnd3d = n1,
        shadeFactorStart = shadeStart,
        shadeFactorEnd = shadeEnd,
        arcStart = spineBoundaryArcFracs[i],
        arcEnd = spineBoundaryArcFracs[i + 1],
      )
    }

  // French Groove geometry: G2-continuous physical binding depression along spine <-> board hinges
  // Shares exact x-stations with the 8.dp corner arc when rounded so top/bottom caps stay watertight.
  val cornerSteps = BookStage3dDefaults.CORNER_CURVE_STEPS
  val spineCornerArc8dpSamples =
    List(cornerSteps + 1) { k ->
      val frac = k.toFloat() / cornerSteps.toFloat()
      val angle = frac * (PI * 0.5).toFloat()
      val c = cos(angle)
      val s = sin(angle)
      BookStageCornerArcSample(
        fraction = frac,
        angleRad = angle,
        offsetFromSideEdge = safeSpineR * (1f - c),
        offsetFromEndEdge = safeSpineR * (1f - s),
        tangentX = s,
        tangentY = -c,
      )
    }

  val hasRoundedSpineCorner = safeSpineR > 1.5f
  val grooveWidthPx =
    if (hasRoundedSpineCorner) {
      safeSpineR
    } else {
      min(safeW * 0.052f, pageBlockWidth * 0.25f).coerceAtLeast(0f)
    }
  val frontGrooveDepthPx =
    if (grooveWidthPx > 0.5f) {
      (safeW * 0.0045f + safeD * 0.022f).coerceIn(
        0f,
        (frontBoardThickness * BookStage3dDefaults.GROOVE_MAX_BOARD_DEPTH_RATIO).coerceAtLeast(0f),
      ) * formation.grooveFactor
    } else {
      0f
    }
  val backGrooveDepthPx =
    if (grooveWidthPx > 0.5f) {
      (safeW * 0.0040f + safeD * 0.019f).coerceIn(
        0f,
        (backBoardThickness * BookStage3dDefaults.GROOVE_MAX_BOARD_DEPTH_RATIO).coerceAtLeast(0f),
      ) * formation.grooveFactor
    } else {
      0f
    }

  fun evalGrooveWeight01(tRaw: Float): Float {
    if (tRaw <= 0f || tRaw >= 1f) return 0f
    val t = tRaw.coerceIn(0f, 1f)
    val omt = 1f - t
    return 64f * t * t * t * omt * omt * omt
  }

  fun evalGrooveWeightDeriv01(tRaw: Float): Float {
    if (tRaw <= 0f || tRaw >= 1f) return 0f
    val t = tRaw.coerceIn(0f, 1f)
    val omt = 1f - t
    return 192f * t * t * omt * omt * (1f - 2f * t)
  }

  fun evalFrontGrooveOffset(dx: Float): Float =
    if (grooveWidthPx > 1e-4f) frontGrooveDepthPx * evalGrooveWeight01(dx / grooveWidthPx) else 0f

  fun evalBackGrooveOffset(dx: Float): Float =
    if (grooveWidthPx > 1e-4f) backGrooveDepthPx * evalGrooveWeight01(dx / grooveWidthPx) else 0f

  fun evalFrontGrooveSlope(dx: Float): Float =
    if (grooveWidthPx > 1e-4f) (frontGrooveDepthPx / grooveWidthPx) * evalGrooveWeightDeriv01(dx / grooveWidthPx) else 0f

  fun evalBackGrooveSlope(dx: Float): Float =
    if (grooveWidthPx > 1e-4f) (backGrooveDepthPx / grooveWidthPx) * evalGrooveWeightDeriv01(dx / grooveWidthPx) else 0f

  fun evalGrooveProfilePoint(dxRaw: Float): BookStageGrooveProfilePoint {
    val dx = dxRaw.coerceIn(0f, grooveWidthPx.coerceAtLeast(1e-4f))
    val u = if (grooveWidthPx > 1e-4f) (dx / grooveWidthPx).coerceIn(0f, 1f) else 0f
    val fOff = evalFrontGrooveOffset(dx)
    val bOff = evalBackGrooveOffset(dx)
    val fSlope = evalFrontGrooveSlope(dx)
    val bSlope = evalBackGrooveSlope(dx)
    return BookStageGrooveProfilePoint(
      u = u,
      dxFromSpine = dx,
      frontOffsetZ = fOff,
      backOffsetZ = bOff,
      frontSlopeDzDx = fSlope,
      backSlopeDzDx = -bSlope,
      frontNormalLocal = StageVec3(fSlope, 0f, -1f).normalized(),
      backNormalLocal = StageVec3(bSlope, 0f, +1f).normalized(),
    )
  }

  val grooveStepCount =
    if (hasRoundedSpineCorner) cornerSteps else BookStage3dDefaults.GROOVE_SEGMENT_COUNT
  val grooveStationDxs =
    FloatArray(grooveStepCount + 1) { k ->
      if (hasRoundedSpineCorner) {
        spineCornerArc8dpSamples[k].offsetFromSideEdge
      } else {
        (k.toFloat() / grooveStepCount.toFloat()) * grooveWidthPx
      }
    }
  val grooveProfileSamples =
    if (grooveWidthPx > 0.5f) {
      List(grooveStepCount + 1) { k -> evalGrooveProfilePoint(grooveStationDxs[k]) }
    } else {
      emptyList()
    }

  fun buildGrooveSegments(isFront: Boolean): List<BookStageGrooveSegment> {
    if (grooveWidthPx <= 0.5f || grooveProfileSamples.size != grooveStepCount + 1) return emptyList()
    val result = ArrayList<BookStageGrooveSegment>(grooveStepCount)
    val zOuter = if (isFront) zFrontOuter else zBackOuter
    for (k in 0 until grooveStepCount) {
      val s0 = grooveProfileSamples[k]
      val s1 = grooveProfileSamples[k + 1]
      val dx0 = s0.dxFromSpine
      val dx1 = s1.dxFromSpine
      val dxMid = (dx0 + dx1) * 0.5f
      val sMid = evalGrooveProfilePoint(dxMid)

      val x0 = -halfW + dx0
      val x1 = -halfW + dx1
      val z0 = if (isFront) zOuter + s0.frontOffsetZ else zOuter - s0.backOffsetZ
      val z1 = if (isFront) zOuter + s1.frontOffsetZ else zOuter - s1.backOffsetZ
      val endOff0 = if (hasRoundedSpineCorner) spineCornerArc8dpSamples[k].offsetFromEndEdge else 0f
      val endOff1 = if (hasRoundedSpineCorner) spineCornerArc8dpSamples[k + 1].offsetFromEndEdge else 0f
      val yTop0 = -halfH + endOff0
      val yTop1 = -halfH + endOff1
      val yBot0 = +halfH - endOff0
      val yBot1 = +halfH - endOff1

      val vTop0 = transformVec(StageVec3(x0, yTop0, z0))
      val vTop1 = transformVec(StageVec3(x1, yTop1, z1))
      val vBot1 = transformVec(StageVec3(x1, yBot1, z1))
      val vBot0 = transformVec(StageVec3(x0, yBot0, z0))

      val vFullTop0 = transformVec(StageVec3(x0, -halfH, z0))
      val vFullTop1 = transformVec(StageVec3(x1, -halfH, z1))
      val vFullBot1 = transformVec(StageVec3(x1, +halfH, z1))
      val vFullBot0 = transformVec(StageVec3(x0, +halfH, z0))

      // CW screen winding from outside: Front (-Z) has x0 left -> x1 right; Back (+Z) has x1 left -> x0 right
      val v3List = if (isFront) listOf(vTop0, vTop1, vBot1, vBot0) else listOf(vTop1, vTop0, vBot0, vBot1)
      val fullV3List = if (isFront) listOf(vFullTop0, vFullTop1, vFullBot1, vFullBot0) else listOf(vFullTop1, vFullTop0, vFullBot0, vFullBot1)

      val quad =
        BookStageQuad2D(
          projectVec(v3List[0]),
          projectVec(v3List[1]),
          projectVec(v3List[2]),
          projectVec(v3List[3]),
        )
      val fullQuad =
        BookStageQuad2D(
          projectVec(fullV3List[0]),
          projectVec(fullV3List[1]),
          projectVec(fullV3List[2]),
          projectVec(fullV3List[3]),
        )
      val c3 =
        StageVec3(
          (v3List[0].x + v3List[1].x + v3List[2].x + v3List[3].x) * 0.25f,
          (v3List[0].y + v3List[1].y + v3List[2].y + v3List[3].y) * 0.25f,
          (v3List[0].z + v3List[1].z + v3List[2].z + v3List[3].z) * 0.25f,
        )
      val nMidLocal = if (isFront) sMid.frontNormalLocal else sMid.backNormalLocal
      val n0Local = if (isFront) s0.frontNormalLocal else s0.backNormalLocal
      val n1Local = if (isFront) s1.frontNormalLocal else s1.backNormalLocal
      val worldN = transformVec(nMidLocal).normalized()
      val worldN0 = transformVec(n0Local).normalized()
      val worldN1 = transformVec(n1Local).normalized()

      val facingRatio = worldN.dot((cameraPos - c3).normalized())
      val boardHalfSpaceVisible =
        if (isFront) frontFace.facingRatio > 1e-4f else backFace.facingRatio > 1e-4f
      val quadArea = quad.signedScreenArea()
      val anyVertexFacing =
        facingRatio > 1e-4f ||
          worldN0.dot((cameraPos - vTop0).normalized()) > 1e-4f ||
          worldN1.dot((cameraPos - vTop1).normalized()) > 1e-4f ||
          worldN0.dot((cameraPos - vBot0).normalized()) > 1e-4f ||
          worldN1.dot((cameraPos - vBot1).normalized()) > 1e-4f
      // Keep any CW-wound groove segment on a visible board intact (never split the groove into
      // isolated screen-space patches at grazing poses where cover clip already removes [0..grooveW]).
      val visible =
        formation.grooveFactor > 0f &&
          boardHalfSpaceVisible &&
          quadArea > 1e-5f &&
          (anyVertexFacing || facingRatio > -0.45f)

      val depthMax = if (isFront) frontGrooveDepthPx else backGrooveDepthPx
      val depthStart = if (isFront) s0.frontOffsetZ else s0.backOffsetZ
      val depthMid = if (isFront) sMid.frontOffsetZ else sMid.backOffsetZ
      val depthEnd = if (isFront) s1.frontOffsetZ else s1.backOffsetZ
      val depthFracStart =
        if (depthMax > 1e-4f) {
          (depthStart / depthMax).coerceIn(0f, 1f) * formation.grooveFactor
        } else {
          0f
        }
      val depthFrac =
        if (depthMax > 1e-4f) {
          (depthMid / depthMax).coerceIn(0f, 1f) * formation.grooveFactor
        } else {
          0f
        }
      val depthFracEnd =
        if (depthMax > 1e-4f) {
          (depthEnd / depthMax).coerceIn(0f, 1f) * formation.grooveFactor
        } else {
          0f
        }

      result.add(
        BookStageGrooveSegment(
          isFront = isFront,
          colIndex = k,
          uStart = s0.u,
          uEnd = s1.u,
          localXStart = dx0,
          localXEnd = dx1,
          depthFracMid = depthFrac,
          depthFracStart = depthFracStart,
          depthFracEnd = depthFracEnd,
          quad = quad,
          fullHeightQuad = fullQuad,
          vertices3d = v3List,
          normal3d = worldN,
          normalStart3d = worldN0,
          normalEnd3d = worldN1,
          depthZ = c3.z,
          isVisible = visible,
          facingRatio = facingRatio,
        ),
      )
    }
    return result
  }

  val frontGrooveSegments = buildGrooveSegments(isFront = true)
  val backGrooveSegments = buildGrooveSegments(isFront = false)

  fun smoothstep01(edge0: Float, edge1: Float, x: Float): Float {
    val span = edge1 - edge0
    if (abs(span) < 1e-6f) return if (x >= edge1) 1f else 0f
    val t = ((x - edge0) / span).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
  }

  fun smoothstepDeriv(edge0: Float, edge1: Float, x: Float): Float {
    val span = edge1 - edge0
    if (abs(span) < 1e-6f) return 0f
    val t = (x - edge0) / span
    if (t <= 0f || t >= 1f) return 0f
    return (6f * t * (1f - t)) / span
  }

  // Preserve exact 8.dp rounded corners over spine corners so 0°/180° silhouettes stay pixel-clean.
  fun evalSpineCornerPointLocal(
    u: Float,
    sp: BookStageSpineProfilePoint,
    bulge: Float,
    arcSample: BookStageCornerArcSample,
    ySign: Float,
  ): StageVec3 {
    val cosA = cos(arcSample.angleRad)
    val x = -halfW + arcSample.offsetFromSideEdge - bulge * cosA
    val y = if (ySign < 0f) -halfH + arcSample.offsetFromEndEdge else +halfH - arcSample.offsetFromEndEdge
    val dx = (x + halfW).coerceAtLeast(0f)
    val grooveDz =
      if (u >= 0.5f) {
        smoothstep01(0.50f, 0.78f, u) * evalFrontGrooveOffset(dx)
      } else {
        -smoothstep01(0.50f, 0.22f, u) * evalBackGrooveOffset(dx)
      }
    return StageVec3(x, y, sp.localZ + grooveDz)
  }

  fun evalSpineCornerNormalLocal(
    u: Float,
    tangentX: Float,
    tangentZ: Float,
    bulge: Float,
    angleRad: Float,
    ySign: Float,
  ): StageVec3 {
    val cosA = cos(angleRad)
    val sinA = sin(angleRad)
    val x = -halfW + safeSpineR * (1f - cosA) - bulge * cosA
    val dx = (x + halfW).coerceAtLeast(0f)
    val dxDu = tangentX * cosA
    val dxDa = (safeSpineR + bulge) * sinA
    val dyDa = ySign * safeSpineR * cosA

    var dzDu: Float
    val dzDa: Float
    if (u >= 0.5f) {
      val blend = smoothstep01(0.50f, 0.78f, u)
      val blendD = smoothstepDeriv(0.50f, 0.78f, u)
      val fSlope = evalFrontGrooveSlope(dx)
      val fOff = evalFrontGrooveOffset(dx)
      dzDu = tangentZ + blend * fSlope * dxDu + blendD * fOff
      dzDa = blend * fSlope * dxDa
    } else {
      val blend = smoothstep01(0.50f, 0.22f, u)
      val blendD = smoothstepDeriv(0.50f, 0.22f, u)
      val bSlope = evalBackGrooveSlope(dx)
      val bOff = evalBackGrooveOffset(dx)
      dzDu = tangentZ - blend * bSlope * dxDu - blendD * bOff
      dzDa = -blend * bSlope * dxDa
    }
    // Keep dzDu monotonic toward -Z along spine progression u so the groove blend derivative never
    // flips top/bottom corner normals upside-down on thin books near the 8dp wrap boundary.
    if (tangentZ < -1e-5f && dzDu > tangentZ * 0.25f) {
      dzDu = tangentZ * 0.25f
    }

    // Exact analytical surface partial cross product (-ySign) * (dr/du x dr/da)
    val flip = -ySign
    val nx = flip * (-dzDu * dyDa)
    val rawNy = flip * (dzDu * dxDa - dxDu * dzDa)
    // Never allow groove blend derivatives near angleRad -> pi/2 to invert end-facing normal ny.
    val ny = if (ySign * rawNy < 0f) 0f else rawNy
    val nz = flip * (dxDu * dyDa)
    val raw = StageVec3(nx, ny, nz)
    return if (raw.length() > 1e-6f) {
      raw.normalized()
    } else {
      StageVec3(0f, ySign, 0f)
    }
  }

  // Curved 8dp top & bottom spine wrap patches seamlessly connecting curvedSpineBodySegments,
  // French Grooves, covers, and end-cap board rims.
  fun buildSpineCornerPatch(isTop: Boolean): List<BookStageCurvedQuad3D> {
    if (safeSpineR <= 0.25f) return emptyList()
    val result = ArrayList<BookStageCurvedQuad3D>(totalUniformCount * cornerSteps)
    val ySign = if (isTop) -1f else +1f
    val stepArc = (safeSpineR * (PI * 0.5f / cornerSteps)).toFloat()
    for (i in 0 until totalUniformCount) {
      val sp0 = spineProfileSamples[i]
      val sp1 = spineProfileSamples[i + 1]
      val spMid = spineMidSamples[i]
      val b0 = (-halfW - sp0.localX).coerceAtLeast(0f)
      val b1 = (-halfW - sp1.localX).coerceAtLeast(0f)
      val bMid = (-halfW - spMid.localX).coerceAtLeast(0f)

      for (k in 0 until cornerSteps) {
        val c0 = spineCornerArc8dpSamples[k]
        val c1 = spineCornerArc8dpSamples[k + 1]
        val aMid = (c0.angleRad + c1.angleRad) * 0.5f

        val p00 = transformVec(evalSpineCornerPointLocal(sp0.u, sp0, b0, c0, ySign))
        val p10 = transformVec(evalSpineCornerPointLocal(sp1.u, sp1, b1, c0, ySign))
        val p01 = transformVec(evalSpineCornerPointLocal(sp0.u, sp0, b0, c1, ySign))
        val p11 = transformVec(evalSpineCornerPointLocal(sp1.u, sp1, b1, c1, ySign))

        // Clockwise winding when viewed from outside
        val v3List = if (isTop) listOf(p01, p11, p10, p00) else listOf(p00, p10, p11, p01)
        val quad =
          BookStageQuad2D(
            projectVec(v3List[0]),
            projectVec(v3List[1]),
            projectVec(v3List[2]),
            projectVec(v3List[3]),
          )
        val c3 =
          StageVec3(
            (v3List[0].x + v3List[1].x + v3List[2].x + v3List[3].x) * 0.25f,
            (v3List[0].y + v3List[1].y + v3List[2].y + v3List[3].y) * 0.25f,
            (v3List[0].z + v3List[1].z + v3List[2].z + v3List[3].z) * 0.25f,
          )
        val worldN =
          transformVec(
            evalSpineCornerNormalLocal(spMid.u, spMid.tangentX, spMid.tangentZ, bMid, aMid, ySign),
          ).normalized()
        val n00 = transformVec(evalSpineCornerNormalLocal(sp0.u, sp0.tangentX, sp0.tangentZ, b0, c0.angleRad, ySign)).normalized()
        val n10 = transformVec(evalSpineCornerNormalLocal(sp1.u, sp1.tangentX, sp1.tangentZ, b1, c0.angleRad, ySign)).normalized()
        val n01 = transformVec(evalSpineCornerNormalLocal(sp0.u, sp0.tangentX, sp0.tangentZ, b0, c1.angleRad, ySign)).normalized()
        val n11 = transformVec(evalSpineCornerNormalLocal(sp1.u, sp1.tangentX, sp1.tangentZ, b1, c1.angleRad, ySign)).normalized()
        val spineSideVisible = transformVec(StageVec3(-1f, 0f, 0f)).normalized().dot((cameraPos - c3).normalized()) > 1e-4f
        val endSideVisible = transformVec(StageVec3(0f, ySign, 0f)).normalized().dot((cameraPos - c3).normalized()) > 1e-4f
        val boardSideVisible = if (spMid.u >= 0.5f) frontFace.facingRatio > 1e-4f else backFace.facingRatio > 1e-4f
        val centerDot = worldN.dot((cameraPos - c3).normalized())
        val anyCornerFacing =
          (spineSideVisible || endSideVisible || boardSideVisible) &&
            (centerDot > 1e-4f ||
              n00.dot((cameraPos - p00).normalized()) > 1e-4f ||
              n10.dot((cameraPos - p10).normalized()) > 1e-4f ||
              n01.dot((cameraPos - p01).normalized()) > 1e-4f ||
              n11.dot((cameraPos - p11).normalized()) > 1e-4f)
        // Lower sub-pixel threshold for thin 16-step 8dp strips at grazing pitch while preserving CW back-face culling.
        val visible = anyCornerFacing && quad.signedScreenArea() > 1e-4f
        val invCrown = spineCrownDepth.coerceAtLeast(1e-4f)
        val cosAMid = cos(aMid)
        val bulgeShade = (bMid / invCrown).coerceIn(0f, 1f)
        val bulgeShadeStart = (b0 / invCrown).coerceIn(0f, 1f)
        val bulgeShadeEnd = (b1 / invCrown).coerceIn(0f, 1f)
        val nStartMid =
          transformVec(evalSpineCornerNormalLocal(sp0.u, sp0.tangentX, sp0.tangentZ, b0, aMid, ySign)).normalized()
        val nEndMid =
          transformVec(evalSpineCornerNormalLocal(sp1.u, sp1.tangentX, sp1.tangentZ, b1, aMid, ySign)).normalized()
        result.add(
          BookStageCurvedQuad3D(
            quad = quad,
            normal3d = worldN,
            center3d = c3,
            depthZ = c3.z,
            shadeFactor = (bulgeShade * cosAMid).coerceIn(0f, 1f),
            isVisible = visible,
            arcStepLenPx = stepArc,
            vertices3d = v3List,
            normalStart3d = nStartMid,
            normalEnd3d = nEndMid,
            shadeFactorStart = (bulgeShadeStart * cosAMid).coerceIn(0f, 1f),
            shadeFactorEnd = (bulgeShadeEnd * cosAMid).coerceIn(0f, 1f),
          ),
        )
      }
    }
    // Bridge isolated 1-cell grazing dropouts (positive CW area, nearly edge-on) between visible neighbors
    // so masterSpinePath never develops notches or disconnects at the top/bottom rim.
    if (result.size == totalUniformCount * cornerSteps) {
      val toPromote = BooleanArray(result.size)
      for (i in 0 until totalUniformCount) {
        for (k in 0 until cornerSteps) {
          val idx = i * cornerSteps + k
          val qItem = result[idx]
          if (qItem.isVisible) continue
          if (qItem.quad.signedScreenArea() <= 1e-5f) continue
          val dotCam = qItem.normal3d.dot((cameraPos - qItem.center3d).normalized())
          if (dotCam <= -0.04f) continue
          val hasArcNeighbors =
            k > 0 && k < cornerSteps - 1 && result[idx - 1].isVisible && result[idx + 1].isVisible
          val hasColNeighbors =
            i > 0 && i < totalUniformCount - 1 &&
              result[(i - 1) * cornerSteps + k].isVisible &&
              result[(i + 1) * cornerSteps + k].isVisible
          if (hasArcNeighbors || hasColNeighbors) {
            toPromote[idx] = true
          }
        }
      }
      for (idx in result.indices) {
        if (toPromote[idx]) {
          result[idx] = result[idx].copy(isVisible = true)
        }
      }
    }
    return result
  }

  val spineTopCornerQuads = buildSpineCornerPatch(isTop = true)
  val spineBottomCornerQuads = buildSpineCornerPatch(isTop = false)

  // Canonical recessed page block faces (3 exposed bounding faces preserved for projection invariants)
  val foreEdgePagesFace =
    buildFace(
      role = BookStageFaceRole.FORE_EDGE_PAGES,
      depthLayer = BookStageDepthLayer.RECESSED_PAGES,
      v3 = listOf(page3d[1], page3d[4], page3d[7], page3d[2]),
      v2 = listOf(page2d[1], page2d[4], page2d[7], page2d[2]),
      localNormal = StageVec3(+1f, 0f, 0f),
    )

  val topEdgePagesFace =
    buildFace(
      role = BookStageFaceRole.TOP_EDGE_PAGES,
      depthLayer = BookStageDepthLayer.RECESSED_PAGES,
      v3 = listOf(page3d[5], page3d[4], page3d[1], page3d[0]),
      v2 = listOf(page2d[5], page2d[4], page2d[1], page2d[0]),
      localNormal = StageVec3(0f, -1f, 0f),
    )

  val bottomEdgePagesFace =
    buildFace(
      role = BookStageFaceRole.BOTTOM_EDGE_PAGES,
      depthLayer = BookStageDepthLayer.RECESSED_PAGES,
      v3 = listOf(page3d[3], page3d[2], page3d[7], page3d[6]),
      v2 = listOf(page2d[3], page2d[2], page2d[7], page2d[6]),
      localNormal = StageVec3(0f, +1f, 0f),
    )

  // Trimmed straight page faces stopping tangentially at concentric corner curves
  fun buildLocalPageQuad(p0: StageVec3, p1: StageVec3, p2: StageVec3, p3: StageVec3, role: BookStageFaceRole, localNormal: StageVec3): BookStage3dFace {
    val t = listOf(transformVec(p0), transformVec(p1), transformVec(p2), transformVec(p3))
    val p = t.map(::projectVec)
    return buildFace(role = role, depthLayer = BookStageDepthLayer.RECESSED_PAGES, v3 = t, v2 = p, localNormal = localNormal)
  }

  val pageForeCenterFace =
    buildLocalPageQuad(
      p0 = StageVec3(pageRightX, pageTopY + pageForeRadiusY, zFrontInner),
      p1 = StageVec3(pageRightX, pageTopY + pageForeRadiusY, zBackInner),
      p2 = StageVec3(pageRightX, pageBotY - pageForeRadiusY, zBackInner),
      p3 = StageVec3(pageRightX, pageBotY - pageForeRadiusY, zFrontInner),
      role = BookStageFaceRole.FORE_EDGE_PAGES,
      localNormal = StageVec3(+1f, 0f, 0f),
    )
  val pageTopCenterFace =
    buildLocalPageQuad(
      p0 = StageVec3(pageLeftX + pageSpineRadiusX, pageTopY, zBackInner),
      p1 = StageVec3(pageRightX - pageForeRadiusX, pageTopY, zBackInner),
      p2 = StageVec3(pageRightX - pageForeRadiusX, pageTopY, zFrontInner),
      p3 = StageVec3(pageLeftX + pageSpineRadiusX, pageTopY, zFrontInner),
      role = BookStageFaceRole.TOP_EDGE_PAGES,
      localNormal = StageVec3(0f, -1f, 0f),
    )
  val pageBottomCenterFace =
    buildLocalPageQuad(
      p0 = StageVec3(pageLeftX + pageSpineRadiusX, pageBotY, zFrontInner),
      p1 = StageVec3(pageRightX - pageForeRadiusX, pageBotY, zFrontInner),
      p2 = StageVec3(pageRightX - pageForeRadiusX, pageBotY, zBackInner),
      p3 = StageVec3(pageLeftX + pageSpineRadiusX, pageBotY, zBackInner),
      role = BookStageFaceRole.BOTTOM_EDGE_PAGES,
      localNormal = StageVec3(0f, +1f, 0f),
    )

  fun buildPageForeCornerPatch(isTop: Boolean): List<BookStageCurvedQuad3D> {
    if (pageForeRadiusX <= 0.25f || pageForeRadiusY <= 0.25f) return emptyList()
    val result = ArrayList<BookStageCurvedQuad3D>(cornerSteps)
    val cx = pageRightX - pageForeRadiusX
    val cy = if (isTop) pageTopY + pageForeRadiusY else pageBotY - pageForeRadiusY
    val ySign = if (isTop) -1f else +1f
    for (k in 0 until cornerSteps) {
      val a0 = (k.toFloat() / cornerSteps.toFloat()) * (PI * 0.5).toFloat()
      val a1 = ((k + 1).toFloat() / cornerSteps.toFloat()) * (PI * 0.5).toFloat()
      val aMid = (a0 + a1) * 0.5f

      val x0 = cx + pageForeRadiusX * cos(a0)
      val y0 = cy + ySign * pageForeRadiusY * sin(a0)
      val x1 = cx + pageForeRadiusX * cos(a1)
      val y1 = cy + ySign * pageForeRadiusY * sin(a1)

      val f0 = transformVec(StageVec3(x0, y0, zFrontInner))
      val b0 = transformVec(StageVec3(x0, y0, zBackInner))
      val f1 = transformVec(StageVec3(x1, y1, zFrontInner))
      val b1 = transformVec(StageVec3(x1, y1, zBackInner))

      // Clockwise winding when viewed from outside (+X, -Y for top; +X, +Y for bottom):
      // Top corner: a0 (fore) -> a1 (top): TL=f1, TR=b1, BR=b0, BL=f0 (so X goes front->back left->right, Y goes a1->a0 top->bot)
      // Bottom corner: a0 (fore) -> a1 (bottom): TL=f0, TR=b0, BR=b1, BL=f1
      val v3List = if (isTop) listOf(f1, b1, b0, f0) else listOf(f0, b0, b1, f1)
      val quad = BookStageQuad2D(projectVec(v3List[0]), projectVec(v3List[1]), projectVec(v3List[2]), projectVec(v3List[3]))
      val c3 =
        StageVec3(
          (v3List[0].x + v3List[1].x + v3List[2].x + v3List[3].x) * 0.25f,
          (v3List[0].y + v3List[1].y + v3List[2].y + v3List[3].y) * 0.25f,
          (v3List[0].z + v3List[1].z + v3List[2].z + v3List[3].z) * 0.25f,
        )
      // Outward normals perpendicular to ellipse tangent at a0, aMid, and a1 for continuous C0 shading
      val localN0 = StageVec3(pageForeRadiusY * cos(a0), ySign * pageForeRadiusX * sin(a0), 0f).normalized()
      val localN = StageVec3(pageForeRadiusY * cos(aMid), ySign * pageForeRadiusX * sin(aMid), 0f).normalized()
      val localN1 = StageVec3(pageForeRadiusY * cos(a1), ySign * pageForeRadiusX * sin(a1), 0f).normalized()
      val worldN0 = transformVec(localN0).normalized()
      val worldN = transformVec(localN).normalized()
      val worldN1 = transformVec(localN1).normalized()
      val anyFacing =
        worldN.dot((cameraPos - c3).normalized()) > 1e-4f ||
          worldN0.dot((cameraPos - f0).normalized()) > 1e-4f ||
          worldN1.dot((cameraPos - f1).normalized()) > 1e-4f
      val visible = anyFacing && quad.signedScreenArea() > 0.05f
      val stepLen = sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0))
      result.add(
        BookStageCurvedQuad3D(
          quad = quad,
          normal3d = worldN,
          center3d = c3,
          depthZ = c3.z,
          shadeFactor = 1f,
          isVisible = visible,
          arcStepLenPx = stepLen.coerceAtLeast(1f),
          vertices3d = v3List,
          normalStart3d = worldN0,
          normalEnd3d = worldN1,
        ),
      )
    }
    return result
  }

  fun buildPageSpineCornerPatch(isTop: Boolean): List<BookStageCurvedQuad3D> {
    if (pageSpineRadiusX <= 0.25f || pageSpineRadiusY <= 0.25f) return emptyList()
    val result = ArrayList<BookStageCurvedQuad3D>(cornerSteps)
    val cx = pageLeftX + pageSpineRadiusX
    val cy = if (isTop) pageTopY + pageSpineRadiusY else pageBotY - pageSpineRadiusY
    val ySign = if (isTop) -1f else +1f
    for (k in 0 until cornerSteps) {
      val a0 = spineCornerArc8dpSamples[k].angleRad
      val a1 = spineCornerArc8dpSamples[k + 1].angleRad
      val aMid = (a0 + a1) * 0.5f

      val x0 = cx - pageSpineRadiusX * cos(a0)
      val y0 = cy + ySign * pageSpineRadiusY * sin(a0)
      val x1 = cx - pageSpineRadiusX * cos(a1)
      val y1 = cy + ySign * pageSpineRadiusY * sin(a1)

      val f0 = transformVec(StageVec3(x0, y0, zFrontInner))
      val b0 = transformVec(StageVec3(x0, y0, zBackInner))
      val f1 = transformVec(StageVec3(x1, y1, zFrontInner))
      val b1 = transformVec(StageVec3(x1, y1, zBackInner))

      // Top-left spine corner: viewing from top (-Y): b0->b1 left->right on back, f1->f0 on front: TL=b0, TR=b1, BR=f1, BL=f0
      // Bottom-left spine corner: viewing from bottom (+Y): f0->f1 on front, b1->b0 on back: TL=f0, TR=f1, BR=b1, BL=b0
      val v3List = if (isTop) listOf(b0, b1, f1, f0) else listOf(f0, f1, b1, b0)
      val quad = BookStageQuad2D(projectVec(v3List[0]), projectVec(v3List[1]), projectVec(v3List[2]), projectVec(v3List[3]))
      val c3 =
        StageVec3(
          (v3List[0].x + v3List[1].x + v3List[2].x + v3List[3].x) * 0.25f,
          (v3List[0].y + v3List[1].y + v3List[2].y + v3List[3].y) * 0.25f,
          (v3List[0].z + v3List[1].z + v3List[2].z + v3List[3].z) * 0.25f,
        )
      val localN = StageVec3(-pageSpineRadiusY * cos(aMid), ySign * pageSpineRadiusX * sin(aMid), 0f).normalized()
      val n0Local = StageVec3(-pageSpineRadiusY * cos(a0), ySign * pageSpineRadiusX * sin(a0), 0f).normalized()
      val n1Local = StageVec3(-pageSpineRadiusY * cos(a1), ySign * pageSpineRadiusX * sin(a1), 0f).normalized()
      val worldN = transformVec(localN).normalized()
      val worldN0 = transformVec(n0Local).normalized()
      val worldN1 = transformVec(n1Local).normalized()
      val anyFacing =
        worldN.dot((cameraPos - c3).normalized()) > 1e-4f ||
          worldN0.dot((cameraPos - f0).normalized()) > 1e-4f ||
          worldN1.dot((cameraPos - f1).normalized()) > 1e-4f
      val visible = anyFacing && quad.signedScreenArea() > 0.01f
      val stepLen = sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0))
      result.add(
        BookStageCurvedQuad3D(
          quad = quad,
          normal3d = worldN,
          center3d = c3,
          depthZ = c3.z,
          shadeFactor = 1f,
          isVisible = visible,
          arcStepLenPx = stepLen.coerceAtLeast(1f),
          vertices3d = v3List,
          normalStart3d = worldN0,
          normalEnd3d = worldN1,
        ),
      )
    }
    return result
  }

  val pageTopForeCornerQuads = buildPageForeCornerPatch(isTop = true)
  val pageBottomForeCornerQuads = buildPageForeCornerPatch(isTop = false)
  val pageTopSpineCornerQuads = buildPageSpineCornerPatch(isTop = true)
  val pageBottomSpineCornerQuads = buildPageSpineCornerPatch(isTop = false)

  // Determine which hardcover board is nearer the camera to assign structural depth layer cleanly
  val frontIsNearer = frontFace.center3d.z <= backFace.center3d.z
  val frontBoardLayer =
    if (frontIsNearer) BookStageDepthLayer.NEAR_BOARD_DETAIL else BookStageDepthLayer.FAR_BOARD_DETAIL
  val backBoardLayer =
    if (!frontIsNearer) BookStageDepthLayer.NEAR_BOARD_DETAIL else BookStageDepthLayer.FAR_BOARD_DETAIL

  // Curved 3D board-edge corner strips (both 16dp fore-edge corners AND 8dp spine-edge corners)
  val boardRimCornerQuads = buildList {
    fun appendBoardCorner(isFrontBoard: Boolean, isSpineSide: Boolean, isTop: Boolean) {
      val r = if (isSpineSide) safeSpineR else safeForeR
      if (r <= 0.25f) return
      val zOut = if (isFrontBoard) zFrontOuter else zBackOuter
      val zIn = if (isFrontBoard) zFrontInner else zBackInner
      val cx = if (isSpineSide) -halfW + r else +halfW - r
      val cy = if (isTop) -halfH + r else +halfH - r
      val xSign = if (isSpineSide) -1f else +1f
      val ySign = if (isTop) -1f else +1f
      val layer = if (isFrontBoard) frontBoardLayer else backBoardLayer

      for (k in 0 until cornerSteps) {
        val a0 = (k.toFloat() / cornerSteps.toFloat()) * (PI * 0.5).toFloat()
        val a1 = ((k + 1).toFloat() / cornerSteps.toFloat()) * (PI * 0.5).toFloat()
        val aMid = (a0 + a1) * 0.5f

        val x0 = cx + xSign * r * cos(a0)
        val y0 = cy + ySign * r * sin(a0)
        val x1 = cx + xSign * r * cos(a1)
        val y1 = cy + ySign * r * sin(a1)

        val o0 = transformVec(StageVec3(x0, y0, zOut))
        val i0 = transformVec(StageVec3(x0, y0, zIn))
        val o1 = transformVec(StageVec3(x1, y1, zOut))
        val i1 = transformVec(StageVec3(x1, y1, zIn))

        // Winding: outward normal points (xSign*cos, ySign*sin, 0)
        // Front board (zOut < zIn):
        //   Fore-top: o1, i1, i0, o0; Fore-bot: o0, i0, i1, o1
        //   Spine-top: i0, o0, o1, i1; Spine-bot: i1, o1, o0, i0
        // Back board (zIn < zOut): reversed zIn/zOut!
        val v3List =
          when {
            isFrontBoard && !isSpineSide && isTop -> listOf(o1, i1, i0, o0)
            isFrontBoard && !isSpineSide && !isTop -> listOf(o0, i0, i1, o1)
            isFrontBoard && isSpineSide && isTop -> listOf(i0, o0, o1, i1)
            isFrontBoard && isSpineSide && !isTop -> listOf(i1, o1, o0, i0)
            !isFrontBoard && !isSpineSide && isTop -> listOf(i1, o1, o0, i0)
            !isFrontBoard && !isSpineSide && !isTop -> listOf(i0, o0, o1, i1)
            !isFrontBoard && isSpineSide && isTop -> listOf(o0, i0, i1, o1)
            else -> listOf(o1, i1, i0, o0)
          }
        val quad = BookStageQuad2D(projectVec(v3List[0]), projectVec(v3List[1]), projectVec(v3List[2]), projectVec(v3List[3]))
        val c3 =
          StageVec3(
            (v3List[0].x + v3List[1].x + v3List[2].x + v3List[3].x) * 0.25f,
            (v3List[0].y + v3List[1].y + v3List[2].y + v3List[3].y) * 0.25f,
            (v3List[0].z + v3List[1].z + v3List[2].z + v3List[3].z) * 0.25f,
          )
        val localN = StageVec3(xSign * cos(aMid), ySign * sin(aMid), 0f).normalized()
        val worldN = transformVec(localN).normalized()
        val worldN0 = transformVec(StageVec3(xSign * cos(a0), ySign * sin(a0), 0f).normalized()).normalized()
        val worldN1 = transformVec(StageVec3(xSign * cos(a1), ySign * sin(a1), 0f).normalized()).normalized()
        val toCam = (cameraPos - c3).normalized()
        val anyEdgeFacing =
          worldN.dot(toCam) > 1e-4f ||
            worldN0.dot((cameraPos - o0).normalized()) > 1e-4f ||
            worldN1.dot((cameraPos - o1).normalized()) > 1e-4f
        val visible = anyEdgeFacing && quad.signedScreenArea() > 0.005f
        add(
          BookStageBoardCornerQuad3D(
            isFrontBoard = isFrontBoard,
            isSpineSide = isSpineSide,
            isTop = isTop,
            depthLayer = layer,
            quad = quad,
            normal3d = worldN,
            depthZ = c3.z,
            isVisible = visible,
          ),
        )
      }
    }
    for (isFront in listOf(true, false)) {
      for (isTop in listOf(true, false)) {
        appendBoardCorner(isFrontBoard = isFront, isSpineSide = false, isTop = isTop)
      }
    }
  }

  // Outer cardboard edge rims for Front and Back boards
  val frontTopRim =
    buildFace(
      role = BookStageFaceRole.FRONT_BOARD_TOP_RIM,
      depthLayer = frontBoardLayer,
      v3 = listOf(inner3d[0], inner3d[1], outer3d[1], outer3d[0]),
      v2 = listOf(inner2d[0], inner2d[1], outer2d[1], outer2d[0]),
      localNormal = StageVec3(0f, -1f, 0f),
    )
  val frontForeRim =
    buildFace(
      role = BookStageFaceRole.FRONT_BOARD_FORE_RIM,
      depthLayer = frontBoardLayer,
      v3 = listOf(outer3d[1], inner3d[1], inner3d[2], outer3d[2]),
      v2 = listOf(outer2d[1], inner2d[1], inner2d[2], outer2d[2]),
      localNormal = StageVec3(+1f, 0f, 0f),
    )
  val frontBottomRim =
    buildFace(
      role = BookStageFaceRole.FRONT_BOARD_BOTTOM_RIM,
      depthLayer = frontBoardLayer,
      v3 = listOf(outer3d[3], outer3d[2], inner3d[2], inner3d[3]),
      v2 = listOf(outer2d[3], outer2d[2], inner2d[2], inner2d[3]),
      localNormal = StageVec3(0f, +1f, 0f),
    )

  val backTopRim =
    buildFace(
      role = BookStageFaceRole.BACK_BOARD_TOP_RIM,
      depthLayer = backBoardLayer,
      v3 = listOf(outer3d[5], outer3d[4], inner3d[4], inner3d[5]),
      v2 = listOf(outer2d[5], outer2d[4], inner2d[4], inner2d[5]),
      localNormal = StageVec3(0f, -1f, 0f),
    )
  val backForeRim =
    buildFace(
      role = BookStageFaceRole.BACK_BOARD_FORE_RIM,
      depthLayer = backBoardLayer,
      v3 = listOf(inner3d[4], outer3d[4], outer3d[7], inner3d[7]),
      v2 = listOf(inner2d[4], outer2d[4], outer2d[7], inner2d[7]),
      localNormal = StageVec3(+1f, 0f, 0f),
    )
  val backBottomRim =
    buildFace(
      role = BookStageFaceRole.BACK_BOARD_BOTTOM_RIM,
      depthLayer = backBoardLayer,
      v3 = listOf(inner3d[6], inner3d[7], outer3d[7], outer3d[6]),
      v2 = listOf(inner2d[6], inner2d[7], outer2d[7], outer2d[6]),
      localNormal = StageVec3(0f, +1f, 0f),
    )

  // Exact 3D-projected trimmed board rims sharing identical tangent endpoints with corner curves
  fun projectRimQuad(p0: StageVec3, p1: StageVec3, p2: StageVec3, p3: StageVec3): BookStageQuad2D =
    BookStageQuad2D(
      topLeft = projectVec(transformVec(p0)),
      topRight = projectVec(transformVec(p1)),
      bottomRight = projectVec(transformVec(p2)),
      bottomLeft = projectVec(transformVec(p3)),
    )

  val rimTrimLeftX = -halfW + safeSpineR
  val rimTrimRightX = (+halfW - safeForeR).coerceAtLeast(rimTrimLeftX)
  val rimTrimTopY = -halfH + safeForeR
  val rimTrimBotY = (+halfH - safeForeR).coerceAtLeast(rimTrimTopY)

  val frontTopRimTrimmedQuad =
    projectRimQuad(
      StageVec3(rimTrimLeftX, -halfH, zFrontInner),
      StageVec3(rimTrimRightX, -halfH, zFrontInner),
      StageVec3(rimTrimRightX, -halfH, zFrontOuter),
      StageVec3(rimTrimLeftX, -halfH, zFrontOuter),
    )
  val frontForeRimTrimmedQuad =
    projectRimQuad(
      StageVec3(+halfW, rimTrimTopY, zFrontOuter),
      StageVec3(+halfW, rimTrimTopY, zFrontInner),
      StageVec3(+halfW, rimTrimBotY, zFrontInner),
      StageVec3(+halfW, rimTrimBotY, zFrontOuter),
    )
  val frontBottomRimTrimmedQuad =
    projectRimQuad(
      StageVec3(rimTrimLeftX, +halfH, zFrontOuter),
      StageVec3(rimTrimRightX, +halfH, zFrontOuter),
      StageVec3(rimTrimRightX, +halfH, zFrontInner),
      StageVec3(rimTrimLeftX, +halfH, zFrontInner),
    )
  val backTopRimTrimmedQuad =
    projectRimQuad(
      StageVec3(rimTrimLeftX, -halfH, zBackOuter),
      StageVec3(rimTrimRightX, -halfH, zBackOuter),
      StageVec3(rimTrimRightX, -halfH, zBackInner),
      StageVec3(rimTrimLeftX, -halfH, zBackInner),
    )
  val backForeRimTrimmedQuad =
    projectRimQuad(
      StageVec3(+halfW, rimTrimTopY, zBackInner),
      StageVec3(+halfW, rimTrimTopY, zBackOuter),
      StageVec3(+halfW, rimTrimBotY, zBackOuter),
      StageVec3(+halfW, rimTrimBotY, zBackInner),
    )
  val backBottomRimTrimmedQuad =
    projectRimQuad(
      StageVec3(rimTrimLeftX, +halfH, zBackInner),
      StageVec3(rimTrimRightX, +halfH, zBackInner),
      StageVec3(rimTrimRightX, +halfH, zBackOuter),
      StageVec3(rimTrimLeftX, +halfH, zBackOuter),
    )

  // Inner overhang flaps (underside of protective boards visible around recessed page block)
  val frontOverhangTopLip =
    buildFace(
      role = BookStageFaceRole.FRONT_OVERHANG_TOP_LIP,
      depthLayer = frontBoardLayer,
      v3 = listOf(frontLip3d[0], inner3d[0], frontLip3d[4], frontLip3d[1]),
      v2 = listOf(frontLip2d[0], inner2d[0], frontLip2d[4], frontLip2d[1]),
      localNormal = StageVec3(0f, 0f, +1f),
    )
  val frontOverhangForeLip =
    buildFace(
      role = BookStageFaceRole.FRONT_OVERHANG_FORE_LIP,
      depthLayer = frontBoardLayer,
      v3 = listOf(inner3d[1], frontLip3d[0], frontLip3d[3], inner3d[2]),
      v2 = listOf(inner2d[1], frontLip2d[0], frontLip2d[3], inner2d[2]),
      localNormal = StageVec3(0f, 0f, +1f),
    )
  val frontOverhangBottomLip =
    buildFace(
      role = BookStageFaceRole.FRONT_OVERHANG_BOTTOM_LIP,
      depthLayer = frontBoardLayer,
      v3 = listOf(frontLip3d[2], frontLip3d[5], inner3d[3], frontLip3d[3]),
      v2 = listOf(frontLip2d[2], frontLip2d[5], inner2d[3], frontLip2d[3]),
      localNormal = StageVec3(0f, 0f, +1f),
    )

  val backOverhangTopLip =
    buildFace(
      role = BookStageFaceRole.BACK_OVERHANG_TOP_LIP,
      depthLayer = backBoardLayer,
      v3 = listOf(inner3d[5], backLip3d[0], backLip3d[1], backLip3d[4]),
      v2 = listOf(inner2d[5], backLip2d[0], backLip2d[1], backLip2d[4]),
      localNormal = StageVec3(0f, 0f, -1f),
    )
  val backOverhangForeLip =
    buildFace(
      role = BookStageFaceRole.BACK_OVERHANG_FORE_LIP,
      depthLayer = backBoardLayer,
      v3 = listOf(backLip3d[0], inner3d[4], inner3d[7], backLip3d[3]),
      v2 = listOf(backLip2d[0], inner2d[4], inner2d[7], backLip2d[3]),
      localNormal = StageVec3(0f, 0f, -1f),
    )
  val backOverhangBottomLip =
    buildFace(
      role = BookStageFaceRole.BACK_OVERHANG_BOTTOM_LIP,
      depthLayer = backBoardLayer,
      v3 = listOf(backLip3d[5], backLip3d[2], backLip3d[3], inner3d[6]),
      v2 = listOf(backLip2d[5], backLip2d[2], backLip2d[3], inner2d[6]),
      localNormal = StageVec3(0f, 0f, -1f),
    )

  // Explicit top (-Y) and bottom (+Y) spine end-cap closures sealing outer spine shell,
  // 8.dp board corner thickness, front/back inner cheeks, headband step, and cavity bridge
  fun buildSpineEndCap(isTop: Boolean): BookStageSpineEndCap {
    val ySign = if (isTop) -1f else +1f
    val yOuter = if (isTop) -halfH else +halfH
    val yPageEnd = if (isTop) pageTopY else pageBotY
    val pageCornerCx = pageLeftX + pageSpineRadiusX
    val pageCornerCy = if (isTop) pageTopY + pageSpineRadiusY else pageBotY - pageSpineRadiusY
    val quads = ArrayList<BookStageSpineEndCapQuad3D>(cornerSteps * 4 + 8)

    fun appendEndCapQuad(
      partKind: BookStageSpineEndCapPartKind,
      rawLocalPts: List<StageVec3>,
      localNormal: StageVec3,
      stripeIndex: Int = 0,
      uStart: Float = 0f,
      uEnd: Float = 1f,
      vStart: Float = 0f,
      vEnd: Float = 1f,
    ) {
      val ln = localNormal.normalized()
      // Enforce consistent outward clockwise winding: ((v3 - v0) x (v1 - v0)) . ln > 0
      val e1 = rawLocalPts[1] - rawLocalPts[0]
      val e2 = rawLocalPts[3] - rawLocalPts[0]
      val alignedLocalPts =
        if (e2.cross(e1).dot(ln) >= 0f) {
          rawLocalPts
        } else {
          listOf(rawLocalPts[0], rawLocalPts[3], rawLocalPts[2], rawLocalPts[1])
        }
      val v3List = alignedLocalPts.map(::transformVec)
      val quad = BookStageQuad2D(projectVec(v3List[0]), projectVec(v3List[1]), projectVec(v3List[2]), projectVec(v3List[3]))
      val c3 =
        StageVec3(
          (v3List[0].x + v3List[1].x + v3List[2].x + v3List[3].x) * 0.25f,
          (v3List[0].y + v3List[1].y + v3List[2].y + v3List[3].y) * 0.25f,
          (v3List[0].z + v3List[1].z + v3List[2].z + v3List[3].z) * 0.25f,
        )
      val worldN = transformVec(ln).normalized()
      val anyFacing =
        worldN.dot((cameraPos - c3).normalized()) > 1e-4f ||
          v3List.any { worldN.dot((cameraPos - it).normalized()) > 1e-4f }
      val visible = anyFacing && quad.signedScreenArea() > 0.005f
      quads.add(
        BookStageSpineEndCapQuad3D(
          isTop = isTop,
          partKind = partKind,
          vertices3d = v3List,
          quad = quad,
          normal3d = worldN,
          center3d = c3,
          depthZ = c3.z,
          isVisible = visible,
          stripeIndex = stripeIndex,
          uStart = uStart,
          uEnd = uEnd,
          vStart = vStart,
          vEnd = vEnd,
        ),
      )
    }

    // 1. 8.dp spine-side board corner thickness strips (front + back boards) following French Groove outer contour
    if (safeSpineR > 0.25f) {
      for (k in 0 until cornerSteps) {
        val c0 = spineCornerArc8dpSamples[k]
        val c1 = spineCornerArc8dpSamples[k + 1]
        val aMid = (c0.angleRad + c1.angleRad) * 0.5f
        val x0 = -halfW + c0.offsetFromSideEdge
        val x1 = -halfW + c1.offsetFromSideEdge
        val y0 = if (isTop) -halfH + c0.offsetFromEndEdge else +halfH - c0.offsetFromEndEdge
        val y1 = if (isTop) -halfH + c1.offsetFromEndEdge else +halfH - c1.offsetFromEndEdge
        val zFrontOut0 = zFrontOuter + evalFrontGrooveOffset(c0.offsetFromSideEdge)
        val zFrontOut1 = zFrontOuter + evalFrontGrooveOffset(c1.offsetFromSideEdge)
        val zBackOut0 = zBackOuter - evalBackGrooveOffset(c0.offsetFromSideEdge)
        val zBackOut1 = zBackOuter - evalBackGrooveOffset(c1.offsetFromSideEdge)
        val rimN = StageVec3(-cos(aMid), ySign * sin(aMid), 0f)

        appendEndCapQuad(
          partKind = BookStageSpineEndCapPartKind.SPINE_BOARD_CORNER_RIM,
          rawLocalPts =
            listOf(
              StageVec3(x0, y0, zFrontOut0),
              StageVec3(x0, y0, zFrontInner),
              StageVec3(x1, y1, zFrontInner),
              StageVec3(x1, y1, zFrontOut1),
            ),
          localNormal = rimN,
        )
        appendEndCapQuad(
          partKind = BookStageSpineEndCapPartKind.SPINE_BOARD_CORNER_RIM,
          rawLocalPts =
            listOf(
              StageVec3(x0, y0, zBackInner),
              StageVec3(x0, y0, zBackOut0),
              StageVec3(x1, y1, zBackOut1),
              StageVec3(x1, y1, zBackInner),
            ),
          localNormal = rimN,
        )
      }
    }

    // 2. Front & Back inner overhang cheeks bridging 8.dp board corner to recessed page corner
    for (k in 0 until cornerSteps) {
      val c0 = spineCornerArc8dpSamples[k]
      val c1 = spineCornerArc8dpSamples[k + 1]
      val ox0 = -halfW + c0.offsetFromSideEdge
      val oy0 = if (isTop) -halfH + c0.offsetFromEndEdge else +halfH - c0.offsetFromEndEdge
      val ox1 = -halfW + c1.offsetFromSideEdge
      val oy1 = if (isTop) -halfH + c1.offsetFromEndEdge else +halfH - c1.offsetFromEndEdge
      val px0 = pageCornerCx - pageSpineRadiusX * cos(c0.angleRad)
      val py0 = pageCornerCy + ySign * pageSpineRadiusY * sin(c0.angleRad)
      val px1 = pageCornerCx - pageSpineRadiusX * cos(c1.angleRad)
      val py1 = pageCornerCy + ySign * pageSpineRadiusY * sin(c1.angleRad)

      appendEndCapQuad(
        partKind = BookStageSpineEndCapPartKind.FRONT_INNER_CHEEK,
        rawLocalPts =
          listOf(
            StageVec3(ox0, oy0, zFrontInner),
            StageVec3(px0, py0, zFrontInner),
            StageVec3(px1, py1, zFrontInner),
            StageVec3(ox1, oy1, zFrontInner),
          ),
        localNormal = StageVec3(0f, 0f, +1f),
      )
      appendEndCapQuad(
        partKind = BookStageSpineEndCapPartKind.BACK_INNER_CHEEK,
        rawLocalPts =
          listOf(
            StageVec3(ox0, oy0, zBackInner),
            StageVec3(ox1, oy1, zBackInner),
            StageVec3(px1, py1, zBackInner),
            StageVec3(px0, py0, zBackInner),
          ),
        localNormal = StageVec3(0f, 0f, -1f),
      )
    }

    // 3. Recessed hollow spine trough + curved 3D woven headband nestled along the paper-block spine throat
    val rimEdgeX = -halfW + safeSpineR
    val bandCols = BookStage3dDefaults.SPINE_SEGMENT_COUNT
    val bandBaseX = pageLeftX
    val stepDx = max(0.5f, rimEdgeX - bandBaseX)
    val stepDyAbs = abs(yPageEnd - yOuter).coerceAtLeast(1e-4f)
    // Slope runs from (rimEdgeX, yOuter) down/up-left to (bandBaseX, yPageEnd),
    // so outward normal into the hollow cavity points (-stepDyAbs, ySign * stepDx, 0).
    val stepWallN = StageVec3(-stepDyAbs, ySign * stepDx, 0f)
    for (col in 0 until bandCols) {
      val f0 = col.toFloat() / bandCols.toFloat()
      val f1 = (col + 1).toFloat() / bandCols.toFloat()
      val z0 = zFrontInner + f0 * (zBackInner - zFrontInner)
      val z1 = zFrontInner + f1 * (zBackInner - zFrontInner)
      appendEndCapQuad(
        partKind = BookStageSpineEndCapPartKind.HEADBAND_STEP_WALL,
        rawLocalPts =
          listOf(
            StageVec3(rimEdgeX, yOuter, z0),
            StageVec3(rimEdgeX, yOuter, z1),
            StageVec3(bandBaseX, yPageEnd, z1),
            StageVec3(bandBaseX, yPageEnd, z0),
          ),
        localNormal = stepWallN,
      )
    }

    // Exact spine crown bulge lookup along Z (reuses spineProfileSamples; zero extra allocations)
    fun spineBulgeAtLocalZ(zTarget: Float): Float {
      // spineProfileSamples run from u=0 (+Z back) to u=1 (-Z front)
      for (i in 0 until spineProfileSamples.size - 1) {
        val s0 = spineProfileSamples[i]
        val s1 = spineProfileSamples[i + 1]
        val z0 = s0.localZ
        val z1 = s1.localZ
        val lo = min(z0, z1)
        val hi = max(z0, z1)
        if (zTarget in lo..hi || i == spineProfileSamples.size - 2) {
          val span = z1 - z0
          val t = if (abs(span) > 1e-5f) ((zTarget - z0) / span).coerceIn(0f, 1f) else 0.5f
          val sx = s0.localX + (s1.localX - s0.localX) * t
          return (-halfW - sx).coerceAtLeast(0f)
        }
      }
      return 0f
    }

    // Refined woven headband (trancelim / cabeceado): softly rounded compact textile bead seated
    // tightly against the curved inner spine contour from zFrontInner to zBackInner, eliminating
    // the exposed cream/step-wall channel while remaining strictly below board rims (cejas).
    if (overhangVert > 0.35f && pageBlockDepth > 0.6f) {
      val throatEdgeX = max(rimEdgeX, pageCornerCx)
      val cordHeightMax =
        (overhangVert * 0.935f).coerceIn(
          min(0.65f, overhangVert * 0.945f),
          overhangVert * 0.945f,
        )
      val cordWidthUpper =
        min(overhangVert * 2.65f, max(3.0f, pageBlockWidth * 0.064f))
      val cordWidthMax =
        (overhangVert * 1.72f + safeD * 0.036f).coerceIn(
          min(2.0f, cordWidthUpper),
          cordWidthUpper,
        )
      // Minimal clearance keeping board corner rims (SPINE_BOARD_CORNER_RIM) and spine shell cleanly separated
      val innerWallClearance = min(0.55f, overhangVert * 0.12f)
      // Shoulder height fraction (0.96 of cordHeightMax => ~0.90 of overhangVert, strictly below board rims)
      val crestShoulderFrac = 0.96f
      val crestEndOff = (overhangVert - cordHeightMax * crestShoulderFrac).coerceIn(0f, safeSpineR)
      val crestSinA = if (safeSpineR > 1e-4f) (1f - crestEndOff / safeSpineR).coerceIn(0f, 1f) else 1f
      val crestCosA = sqrt((1f - crestSinA * crestSinA).coerceAtLeast(0f))
      val boardInnerAtCrestX = -halfW + safeSpineR * (1f - crestCosA)
      // Outer upper shoulder tucks cleanly right inside the spine overhang pocket without crossing boardInnerAtCrestX
      val outerShoulderEndX =
        max(
          boardInnerAtCrestX + innerWallClearance * 2.2f,
          throatEdgeX - min(safeSpineR * 0.06f, overhangVert * 0.14f),
        )
      val footEndX =
        max(
          pageLeftX + innerWallClearance,
          min(
            throatEdgeX - min(pageSpineRadiusX * 0.38f, overhangVert * 0.80f),
            outerShoulderEndX - min(cordWidthMax * 0.16f, pageSpineRadiusX * 0.18f),
          ),
        )

      fun endSafeArch(f: Float): Float = sin(PI * f).toFloat().coerceIn(0f, 1f)
      fun bandEndTaper(f: Float): Float = 0.94f + 0.06f * sin(PI * f).toFloat()
      fun spineTuckForZ(z: Float, f: Float, cosScale: Float): Float {
        val localBulge = spineBulgeAtLocalZ(z)
        return (localBulge * cosScale * endSafeArch(f)).coerceAtLeast(0f)
      }
      fun footYOnPageCorner(x: Float): Float {
        if (pageSpineRadiusX <= 0.25f || pageSpineRadiusY <= 0.25f || x >= pageCornerCx) {
          return yPageEnd
        }
        val dxNorm = ((pageCornerCx - x) / pageSpineRadiusX).coerceIn(0f, 1f)
        val drop = pageSpineRadiusY * (1f - sqrt((1f - dxNorm * dxNorm).coerceAtLeast(0f)))
        return pageCornerCy + ySign * (pageSpineRadiusY - drop)
      }

      fun bandPointLocal(f: Float, vFrac: Float): StageVec3 {
        val taper = bandEndTaper(f)
        val w = cordWidthMax * taper
        val h = cordHeightMax * taper
        val z = zFrontInner + f * (zBackInner - zFrontInner)
        // Outer spine-side tuck follows the real curved spine bulge (clamped strictly inside spine wall)
        val footArch = min(spineTuckForZ(z, f, 0.36f), (footEndX - (pageLeftX + innerWallClearance)).coerceAtLeast(0f))
        val maxShoulderArch = (outerShoulderEndX - (boardInnerAtCrestX + innerWallClearance)).coerceAtLeast(0f)
        val shoulderArch = min(spineTuckForZ(z, f, crestCosA * 0.72f), maxShoulderArch)

        val xFoot = footEndX - footArch
        val xShoulder = outerShoulderEndX - shoulderArch
        // Inner crest extends cleanly over the page block (~0.76..1.00 * w past throatEdgeX) so the
        // woven bead stays visible over the spine rim from spine-over views (yaw 240°-330°) while
        // keeping its spine-side foot/shoulder flush inside the curved hollow.
        val xCrestInner = throatEdgeX + w * 0.78f
        val xInnerFoot = throatEdgeX + w * 1.00f

        return when {
          vFrac <= 0.001f -> StageVec3(xFoot, footYOnPageCorner(xFoot), z)
          vFrac <= 0.30f -> StageVec3(xShoulder, yPageEnd + ySign * (h * crestShoulderFrac), z)
          vFrac <= 0.70f -> StageVec3(xCrestInner, yPageEnd + ySign * (h * 0.95f), z)
          else -> StageVec3(xInnerFoot, yPageEnd, z)
        }
      }

      // Curved internal rear liner (spineInnerLiner) sealing the hollow behind headband/tailband
      // along spineBulgeAtLocalZ(z) from zFrontInner to zBackInner.
      // Normals face inward toward the cavity opening (+X, ySign * +Y), closing the rear gap from
      // front/fore-edge/oblique views while staying back-face culled from outside the spine.
      val rimTopEndOffUpper = min(0.45f, safeSpineR * 0.25f)
      val rimTopEndOff =
        (overhangVert * 0.03f).coerceIn(min(0.14f, rimTopEndOffUpper), rimTopEndOffUpper)
      val rimTopSinA = if (safeSpineR > 1e-4f) (1f - rimTopEndOff / safeSpineR).coerceIn(0f, 1f) else 1f
      val rimTopCosA = sqrt((1f - rimTopSinA * rimTopSinA).coerceAtLeast(0f))
      val boardInnerAtRimTopX = -halfW + safeSpineR * (1f - rimTopCosA)
      val yRimTop = yOuter - ySign * rimTopEndOff
      val yRimLip = yOuter - ySign * (rimTopEndOff * 0.55f)

      fun linerInnerRimPt(f: Float): StageVec3 {
        val z = zFrontInner + f * (zBackInner - zFrontInner)
        val shoulderPt = bandPointLocal(f, 0.30f)
        val rimArch = spineTuckForZ(z, f, rimTopCosA * 0.72f)
        val rawX = boardInnerAtRimTopX - rimArch + innerWallClearance * 0.35f
        val minSafeX = -halfW + innerWallClearance * 0.35f
        val maxSafeX = shoulderPt.x - 0.15f
        val x = rawX.coerceIn(min(minSafeX, maxSafeX), max(minSafeX, maxSafeX))
        return StageVec3(x, yRimTop, z)
      }

      fun linerOuterRimLipPt(f: Float): StageVec3 {
        val z = zFrontInner + f * (zBackInner - zFrontInner)
        val innerPt = linerInnerRimPt(f)
        val x = max(innerPt.x + 0.15f, rimEdgeX - 0.15f).coerceAtMost(rimEdgeX)
        return StageVec3(x, yRimLip, z)
      }

      for (col in 0 until bandCols) {
        val f0 = col.toFloat() / bandCols.toFloat()
        val f1 = (col + 1).toFloat() / bandCols.toFloat()
        val fMid = (f0 + f1) * 0.5f
        val zMid = zFrontInner + fMid * (zBackInner - zFrontInner)
        val midBulge = spineBulgeAtLocalZ(zMid)
        val dxdZSlope =
          (-midBulge * crestCosA * 0.50f * PI.toFloat() * cos(PI * fMid).toFloat()) /
            pageBlockDepth.coerceAtLeast(1f)

        val p00 = bandPointLocal(f0, 0f)
        val p10 = bandPointLocal(f1, 0f)
        val p01 = bandPointLocal(f0, 0.30f)
        val p11 = bandPointLocal(f1, 0.30f)
        val p02 = bandPointLocal(f0, 0.70f)
        val p12 = bandPointLocal(f1, 0.70f)
        val p03 = bandPointLocal(f0, 1.0f)
        val p13 = bandPointLocal(f1, 1.0f)

        // Outer spine-facing rounded bead wall hugging the hollow curve
        appendEndCapQuad(
          partKind = BookStageSpineEndCapPartKind.WOVEN_HEADBAND,
          rawLocalPts = listOf(p01, p11, p10, p00),
          localNormal = StageVec3(-0.80f, ySign * 0.60f, dxdZSlope).normalized(),
          stripeIndex = col,
          uStart = f0,
          uEnd = f1,
          vStart = 0f,
          vEnd = 0.30f,
        )
        // Softly rounded woven cord crest
        appendEndCapQuad(
          partKind = BookStageSpineEndCapPartKind.WOVEN_HEADBAND,
          rawLocalPts = listOf(p02, p12, p11, p01),
          localNormal = StageVec3(-0.04f, ySign * 0.999f, 0.18f * dxdZSlope).normalized(),
          stripeIndex = col,
          uStart = f0,
          uEnd = f1,
          vStart = 0.30f,
          vEnd = 0.70f,
        )
        // Soft inner edge seating onto the page-block top/bottom face
        appendEndCapQuad(
          partKind = BookStageSpineEndCapPartKind.WOVEN_HEADBAND,
          rawLocalPts = listOf(p03, p13, p12, p02),
          localNormal = StageVec3(0.56f, ySign * 0.83f, 0.14f * dxdZSlope).normalized(),
          stripeIndex = col,
          uStart = f0,
          uEnd = f1,
          vStart = 0.70f,
          vEnd = 1.0f,
        )

        // Internal rear liner: Row 0 bridges spine rim lip to curved inner wall; Row 1 connects
        // curved inner wall down/forward to headband posterior shoulder (p01/p11).
        val lr0 = linerInnerRimPt(f0)
        val lr1 = linerInnerRimPt(f1)
        val ll0 = linerOuterRimLipPt(f0)
        val ll1 = linerOuterRimLipPt(f1)

        val collarDx = ((p01.x - lr0.x) + (p11.x - lr1.x)) * 0.5f
        val collarDy = abs(((p01.y - lr0.y) + (p11.y - lr1.y)) * 0.5f).coerceAtLeast(0.05f)
        val collarN =
          StageVec3(
            collarDy.coerceAtLeast(0.05f),
            ySign * collarDx.coerceAtLeast(0.10f),
            -0.35f * dxdZSlope,
          ).normalized()
        val lipN = StageVec3(0.12f, ySign * 0.993f, -0.15f * dxdZSlope).normalized()

        appendEndCapQuad(
          partKind = BookStageSpineEndCapPartKind.SPINE_INNER_LINER,
          rawLocalPts = listOf(lr0, lr1, ll1, ll0),
          localNormal = lipN,
          stripeIndex = col,
          uStart = f0,
          uEnd = f1,
          vStart = 0f,
          vEnd = 0.5f,
        )
        appendEndCapQuad(
          partKind = BookStageSpineEndCapPartKind.SPINE_INNER_LINER,
          rawLocalPts = listOf(lr0, lr1, p11, p01),
          localNormal = collarN,
          stripeIndex = col,
          uStart = f0,
          uEnd = f1,
          vStart = 0.5f,
          vEnd = 1.0f,
        )
      }
    }

    // 4. Corner cavity bridge closing the spine-corner inner strip across zFrontInner..zBackInner and floor at yBodyEnd
    if (safeSpineR > 0.25f) {
      for (k in 0 until cornerSteps) {
        val c0 = spineCornerArc8dpSamples[k]
        val c1 = spineCornerArc8dpSamples[k + 1]
        val aMid = (c0.angleRad + c1.angleRad) * 0.5f
        val ox0 = -halfW + c0.offsetFromSideEdge
        val oy0 = if (isTop) -halfH + c0.offsetFromEndEdge else +halfH - c0.offsetFromEndEdge
        val ox1 = -halfW + c1.offsetFromSideEdge
        val oy1 = if (isTop) -halfH + c1.offsetFromEndEdge else +halfH - c1.offsetFromEndEdge
        appendEndCapQuad(
          partKind = BookStageSpineEndCapPartKind.CORNER_CAVITY_BRIDGE,
          rawLocalPts =
            listOf(
              StageVec3(ox0, oy0, zFrontInner),
              StageVec3(ox0, oy0, zBackInner),
              StageVec3(ox1, oy1, zBackInner),
              StageVec3(ox1, oy1, zFrontInner),
            ),
          localNormal = StageVec3(-cos(aMid), ySign * sin(aMid), 0f),
        )
      }
    }
    // End-cap seal across spineInset at the inner spine-body junction (a = 0: -halfW..pageLeftX)
    val yJunction = if (isTop) spineBodyTopY else spineBodyBotY
    appendEndCapQuad(
      partKind = BookStageSpineEndCapPartKind.CORNER_CAVITY_BRIDGE,
      rawLocalPts =
        listOf(
          StageVec3(-halfW, yJunction, zFrontInner),
          StageVec3(pageLeftX, pageCornerCy, zFrontInner),
          StageVec3(pageLeftX, pageCornerCy, zBackInner),
          StageVec3(-halfW, yJunction, zBackInner),
        ),
      localNormal = StageVec3(0f, ySign, 0f),
    )

    val visibleQuads = quads.filter { it.isVisible }
    val depthZ =
      if (visibleQuads.isNotEmpty()) {
        visibleQuads.sumOf { it.depthZ.toDouble() }.toFloat() / visibleQuads.size.toFloat()
      } else if (quads.isNotEmpty()) {
        quads.sumOf { it.depthZ.toDouble() }.toFloat() / quads.size.toFloat()
      } else {
        spineFace.depthZ
      }
    return BookStageSpineEndCap(
      isTop = isTop,
      quads = quads,
      isVisible = visibleQuads.isNotEmpty(),
      depthZ = depthZ,
    )
  }

  val spineTopEndCap = buildSpineEndCap(isTop = true)
  val spineBottomEndCap = buildSpineEndCap(isTop = false)

  val visibleSpineBodySegs = curvedSpineBodySegments.filter { it.isVisible }
  val visibleSpineCornerQuads = (spineTopCornerQuads + spineBottomCornerQuads).filter { it.isVisible }
  val hasVisibleCurvedSpine =
    visibleSpineBodySegs.isNotEmpty() || visibleSpineCornerQuads.isNotEmpty()
  val visibleCurvedSpineDepthZ =
    when {
      visibleSpineBodySegs.isNotEmpty() -> visibleSpineBodySegs.minOf { it.depthZ }
      visibleSpineCornerQuads.isNotEmpty() -> visibleSpineCornerQuads.minOf { it.depthZ }
      spineTopEndCap.isVisible -> spineTopEndCap.depthZ
      spineBottomEndCap.isVisible -> spineBottomEndCap.depthZ
      else -> spineFace.depthZ
    }
  val spineRendersAfterFrontCover =
    frontFace.isVisible &&
      visibleSpineBodySegs.isNotEmpty() &&
      visibleSpineBodySegs.minOf { it.depthZ } < frontFace.depthZ
  val spineRendersAfterBackCover =
    backFace.isVisible &&
      visibleSpineBodySegs.isNotEmpty() &&
      visibleSpineBodySegs.minOf { it.depthZ } < backFace.depthZ
  val visibleFrontGrooveSegs = frontGrooveSegments.filter { it.isVisible }
  val visibleBackGrooveSegs = backGrooveSegments.filter { it.isVisible }
  val frontGrooveRendersAfterFrontCover =
    frontFace.isVisible &&
      visibleFrontGrooveSegs.isNotEmpty() &&
      visibleFrontGrooveSegs.minOf { it.depthZ } <= frontFace.depthZ
  val backGrooveRendersAfterBackCover =
    backFace.isVisible &&
      visibleBackGrooveSegs.isNotEmpty() &&
      visibleBackGrooveSegs.minOf { it.depthZ } <= backFace.depthZ

  val allFaces =
    listOf(
      frontFace,
      backFace,
      spineFace,
      foreEdgePagesFace,
      topEdgePagesFace,
      bottomEdgePagesFace,
      frontTopRim,
      frontForeRim,
      frontBottomRim,
      backTopRim,
      backForeRim,
      backBottomRim,
      frontOverhangTopLip,
      frontOverhangForeLip,
      frontOverhangBottomLip,
      backOverhangTopLip,
      backOverhangForeLip,
      backOverhangBottomLip,
    )

  // Painter's algorithm: structural layer priority, then farthest centroid Z first
  val visibleOrderedFaces =
    allFaces
      .filter { it.isVisible }
      .sortedWith(
        compareBy<BookStage3dFace> { it.depthLayer.priority }
          .thenByDescending { it.depthZ }
      )

  // Silhouette bounds from true rounded 3D book shell (never unrounded phantom rectangle tips)
  var minX = Float.POSITIVE_INFINITY
  var maxX = Float.NEGATIVE_INFINITY
  var minY = Float.POSITIVE_INFINITY
  var maxY = Float.NEGATIVE_INFINITY
  val silhouettePts2d = ArrayList<Offset>(64)

  if (safeForeR <= 0.25f || safeSpineR <= 0.25f) {
    for (pt in outer2d) {
      silhouettePts2d.add(pt)
    }
  } else {
    for (seg in curvedSpineBodySegments) {
      val q = seg.quad
      silhouettePts2d.add(q.topLeft)
      silhouettePts2d.add(q.topRight)
      silhouettePts2d.add(q.bottomRight)
      silhouettePts2d.add(q.bottomLeft)
    }
    for (cq in spineTopCornerQuads) {
      val q = cq.quad
      silhouettePts2d.add(q.topLeft)
      silhouettePts2d.add(q.topRight)
      silhouettePts2d.add(q.bottomRight)
      silhouettePts2d.add(q.bottomLeft)
    }
    for (cq in spineBottomCornerQuads) {
      val q = cq.quad
      silhouettePts2d.add(q.topLeft)
      silhouettePts2d.add(q.topRight)
      silhouettePts2d.add(q.bottomRight)
      silhouettePts2d.add(q.bottomLeft)
    }
    for (bc in boardRimCornerQuads) {
      val q = bc.quad
      silhouettePts2d.add(q.topLeft)
      silhouettePts2d.add(q.topRight)
      silhouettePts2d.add(q.bottomRight)
      silhouettePts2d.add(q.bottomLeft)
    }
  }
  for (pt in silhouettePts2d) {
    if (pt.x < minX) minX = pt.x
    if (pt.x > maxX) maxX = pt.x
    if (pt.y < minY) minY = pt.y
    if (pt.y > maxY) maxY = pt.y
  }

  val spanPx = (maxX - minX).coerceAtLeast(0f)
  val shadowCenterX = (minX + maxX) * 0.5f

  // Compute contact shadow bias uniformly across horizontal X bins so high vertex density
  // on spine corners cannot skew the resting shadow left on straight-on or balanced poses.
  val heightSpan = (maxY - minY).coerceAtLeast(1f)
  val binCount = 32
  val binMaxY = FloatArray(binCount) { Float.NEGATIVE_INFINITY }
  val binHasPt = BooleanArray(binCount)
  if (spanPx > 1e-3f) {
    val invSpan = 1f / spanPx
    fun recordShadowPt(px: Float, py: Float) {
      val b = (((px - minX) * invSpan) * binCount).toInt().coerceIn(0, binCount - 1)
      if (!binHasPt[b] || py > binMaxY[b]) {
        binMaxY[b] = py
        binHasPt[b] = true
      }
    }
    for (p2 in silhouettePts2d) {
      recordShadowPt(p2.x, p2.y)
    }
    // Include straight bottom/top rim spans so uniform bins do not skip the flat bottom edge between rounded corners.
    val edgeSamples = 16
    for (rim in listOf(
      frontBottomRimTrimmedQuad,
      backBottomRimTrimmedQuad,
      frontTopRimTrimmedQuad,
      backTopRimTrimmedQuad,
    )) {
      for (s in 0..edgeSamples) {
        val t = s.toFloat() / edgeSamples.toFloat()
        recordShadowPt(
          rim.topLeft.x + (rim.topRight.x - rim.topLeft.x) * t,
          rim.topLeft.y + (rim.topRight.y - rim.topLeft.y) * t,
        )
        recordShadowPt(
          rim.bottomLeft.x + (rim.bottomRight.x - rim.bottomLeft.x) * t,
          rim.bottomLeft.y + (rim.bottomRight.y - rim.bottomLeft.y) * t,
        )
      }
    }
  }
  var lowestYWeightedX = 0f
  var lowestWeightSum = 0f
  for (b in 0 until binCount) {
    if (!binHasPt[b]) continue
    val binCenterX = minX + ((b + 0.5f) / binCount.toFloat()) * spanPx
    val proximityToBottom = 1f - ((maxY - binMaxY[b]) / heightSpan).coerceIn(0f, 1f)
    val w = proximityToBottom * proximityToBottom * proximityToBottom
    lowestYWeightedX += binCenterX * w
    lowestWeightSum += w
  }

  var minOuterZ = Float.POSITIVE_INFINITY
  var maxOuterZ = Float.NEGATIVE_INFINITY
  for (p3 in outer3d) {
    if (p3.z < minOuterZ) minOuterZ = p3.z
    if (p3.z > maxOuterZ) maxOuterZ = p3.z
  }
  val weightedContactX =
    if (lowestWeightSum > 1e-4f) lowestYWeightedX / lowestWeightSum else shadowCenterX
  val contactBiasX = weightedContactX - shadowCenterX
  val depthSpreadPx = (maxOuterZ - minOuterZ).coerceAtLeast(0f)
  val widthNorm = (spanPx / safeW).coerceIn(0.22f, 1.35f)
  val depthContribution = (depthSpreadPx / safeW).coerceIn(0f, 1f) * 0.22f
  val opacityFactor =
    (0.58f + 0.34f * min(widthNorm, 1f) + depthContribution).coerceIn(0.55f, 1f) *
      formation.shadowFactor

  val shadowMetrics =
    BookStageShadowMetrics(
      centerX = shadowCenterX,
      contactBiasX = contactBiasX,
      spanPx = spanPx,
      groundY = maxY + safeShadowGap,
      bookBottomY = maxY,
      depthSpreadPx = depthSpreadPx,
      opacityFactor = opacityFactor,
    )

  // Finished-book spine arc, for compressing the spine label onto the
  // forming spine (see resolveSpineLabelCompressionRatio). At full formation
  // it is the formed arc itself, exactly; while forming, the same quintic
  // half-spine profile is re-evaluated at the final thickness/crown with the
  // same 128-step arc-length sum, so the ratio tends continuously to 1.
  val formedSpineArcLengthPx = max(safeD, totalHalfLen * 2f)
  val finalSpineArcLengthPx =
    if (formation.thicknessFactor >= 1f) {
      formedSpineArcLengthPx
    } else {
      resolveFinalSpineArcLengthPx(coverWidthPx = safeW, thicknessPx = fullD)
    }

  return BookStage3dProjection(
    pose = resolvedPose,
    widthPx = safeW,
    heightPx = safeH,
    thicknessPx = safeD,
    frontBoardThicknessPx = frontBoardThickness,
    backBoardThicknessPx = backBoardThickness,
    spineInsetPx = spineInset,
    overhangForePx = overhangFore,
    overhangVertPx = overhangVert,
    spineCrownDepthPx = spineCrownDepth,
    spineRadiusPx = safeSpineR,
    foreRadiusPx = safeForeR,
    pageSpineRadiusX = pageSpineRadiusX,
    pageSpineRadiusY = pageSpineRadiusY,
    pageForeRadiusX = pageForeRadiusX,
    pageForeRadiusY = pageForeRadiusY,
    cameraDistPx = safeCamZ,
    pageBlockWidthPx = pageBlockWidth,
    pageBlockHeightPx = pageBlockHeight,
    pageBlockDepthPx = pageBlockDepth,
    outerVertices3d = outer3d,
    outerVertices2d = outer2d,
    pageVertices3d = page3d,
    pageVertices2d = page2d,
    faces = allFaces,
    visibleOrderedFaces = visibleOrderedFaces,
    spineSegments = spineSegments,
    curvedSpineBodySegments = curvedSpineBodySegments,
    spineTopCornerQuads = spineTopCornerQuads,
    spineBottomCornerQuads = spineBottomCornerQuads,
    boardRimCornerQuads = boardRimCornerQuads,
    pageForeCenterFace = pageForeCenterFace,
    pageTopCenterFace = pageTopCenterFace,
    pageBottomCenterFace = pageBottomCenterFace,
    pageTopForeCornerQuads = pageTopForeCornerQuads,
    pageBottomForeCornerQuads = pageBottomForeCornerQuads,
    pageTopSpineCornerQuads = pageTopSpineCornerQuads,
    pageBottomSpineCornerQuads = pageBottomSpineCornerQuads,
    frontTopRimTrimmedQuad = frontTopRimTrimmedQuad,
    frontForeRimTrimmedQuad = frontForeRimTrimmedQuad,
    frontBottomRimTrimmedQuad = frontBottomRimTrimmedQuad,
    backTopRimTrimmedQuad = backTopRimTrimmedQuad,
    backForeRimTrimmedQuad = backForeRimTrimmedQuad,
    backBottomRimTrimmedQuad = backBottomRimTrimmedQuad,
    frontFace = frontFace,
    backFace = backFace,
    spineFace = spineFace,
    foreEdgePagesFace = foreEdgePagesFace,
    topEdgePagesFace = topEdgePagesFace,
    bottomEdgePagesFace = bottomEdgePagesFace,
    shadow = shadowMetrics,
    boundsLeft = minX,
    boundsTop = minY,
    boundsRight = maxX,
    boundsBottom = maxY,
    spineProfileSamples = spineProfileSamples,
    spineCornerArc8dpSamples = spineCornerArc8dpSamples,
    spineTopEndCap = spineTopEndCap,
    spineBottomEndCap = spineBottomEndCap,
    hasVisibleCurvedSpine = hasVisibleCurvedSpine,
    visibleCurvedSpineDepthZ = visibleCurvedSpineDepthZ,
    spineRendersAfterFrontCover = spineRendersAfterFrontCover,
    spineRendersAfterBackCover = spineRendersAfterBackCover,
    grooveWidthPx = grooveWidthPx,
    frontGrooveDepthPx = frontGrooveDepthPx,
    backGrooveDepthPx = backGrooveDepthPx,
    grooveProfileSamples = grooveProfileSamples,
    frontGrooveSegments = frontGrooveSegments,
    backGrooveSegments = backGrooveSegments,
    frontGrooveRendersAfterFrontCover = frontGrooveRendersAfterFrontCover,
    backGrooveRendersAfterBackCover = backGrooveRendersAfterBackCover,
    spineArcLengthPx = formedSpineArcLengthPx,
    spineArcLengthFinalPx = finalSpineArcLengthPx,
    formationProgress = formation.progress,
  )
}
