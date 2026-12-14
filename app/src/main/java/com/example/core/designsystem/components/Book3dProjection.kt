package com.example.core.designsystem.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.core.designsystem.BookCoverBackShape
import com.example.core.designsystem.BookCoverFrontShape
import com.example.core.designsystem.DipeRadii
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin

/**
 * Standard configuration constants and reusable default easing curves and shapes for 3D book presentations.
 */
object Book3dDefaults {
  val FORE_CORNER_RADIUS_DP: Dp = DipeRadii.coverForeEdge

  val FrontShape: RoundedCornerShape = BookCoverFrontShape

  val BackShape: RoundedCornerShape = BookCoverBackShape

  val FlipRevealEasing: CubicBezierEasing = CubicBezierEasing(0.24f, 0.0f, 0.16f, 1.0f)
  val FlipReturnEasing: CubicBezierEasing = CubicBezierEasing(0.20f, 0.0f, 0.14f, 1.0f)

  const val HOLD_TO_FLIP_MS: Long = 190L
  const val FLIP_REVEAL_DURATION_MS: Int = 420
  const val FLIP_RETURN_MAX_DURATION_MS: Int = 250

  const val THICKNESS_MIN_DP: Float = 11.5f
  const val THICKNESS_MAX_DP: Float = 24.5f
  const val THICKNESS_DEFAULT_DP: Float = 17.5f
  const val THICKNESS_MIN_PAGES: Float = 60f
  const val THICKNESS_MAX_PAGES: Float = 950f

  const val THICKNESS_MIN_WIDTH_RATIO: Float = 0.135f
  const val THICKNESS_MAX_WIDTH_RATIO: Float = 0.235f
  const val THICKNESS_BOUND_MIN_DP: Float = 10.5f
  const val THICKNESS_BOUND_MAX_DP: Float = 26.0f
}

/**
 * Normalized thickness specification derived from page count.
 */
data class BookThicknessSpec(
  val thicknessDp: Dp,
  val normalizedThickness: Float,
)

/**
 * Centralized stylized miniature book thickness mapping from edition page count.
 * Delivers an expressive, chunky hardcover silhouette bounded cohesively (11.5..24.5 dp baseline)
 * with a mid-weight stylized fallback (17.5 dp) when page count is missing or non-positive.
 */
fun calculateBookThicknessSpec(totalPages: Int?): BookThicknessSpec {
  if (totalPages == null || totalPages <= 0) {
    val defaultNorm =
      (Book3dDefaults.THICKNESS_DEFAULT_DP - Book3dDefaults.THICKNESS_MIN_DP) /
        (Book3dDefaults.THICKNESS_MAX_DP - Book3dDefaults.THICKNESS_MIN_DP)
    return BookThicknessSpec(
      thicknessDp = Book3dDefaults.THICKNESS_DEFAULT_DP.dp,
      normalizedThickness = defaultNorm.coerceIn(0f, 1f),
    )
  }
  val clampedPages =
    totalPages.toFloat().coerceIn(Book3dDefaults.THICKNESS_MIN_PAGES, Book3dDefaults.THICKNESS_MAX_PAGES)
  val scale = 140f
  val normalized =
    (ln(1f + (clampedPages - Book3dDefaults.THICKNESS_MIN_PAGES) / scale) /
      ln(1f + (Book3dDefaults.THICKNESS_MAX_PAGES - Book3dDefaults.THICKNESS_MIN_PAGES) / scale))
      .coerceIn(0f, 1f)
  val thicknessDp =
    Book3dDefaults.THICKNESS_MIN_DP +
      (Book3dDefaults.THICKNESS_MAX_DP - Book3dDefaults.THICKNESS_MIN_DP) * normalized
  return BookThicknessSpec(
    thicknessDp = thicknessDp.dp,
    normalizedThickness = normalized,
  )
}

/**
 * Computes stylized 3D book depth proportional to actual rendered cover width, while keeping
 * bounded minimum/maximum limits across compact phone grids and wider tablet layouts.
 */
fun calculateEffectiveBookThicknessPx(
  coverWidthPx: Float,
  fallbackThicknessPx: Float,
  normalizedThickness: Float,
  minThicknessPx: Float,
  maxThicknessPx: Float,
): Float {
  val safeMin = minThicknessPx.coerceAtLeast(1f)
  val safeMax = maxThicknessPx.coerceAtLeast(safeMin)
  if (coverWidthPx <= 0f) {
    return fallbackThicknessPx.coerceIn(safeMin, safeMax)
  }
  val norm = normalizedThickness.coerceIn(0f, 1f)
  val ratio =
    Book3dDefaults.THICKNESS_MIN_WIDTH_RATIO +
      (Book3dDefaults.THICKNESS_MAX_WIDTH_RATIO - Book3dDefaults.THICKNESS_MIN_WIDTH_RATIO) * norm
  return (coverWidthPx * ratio).coerceIn(safeMin, safeMax)
}

/**
 * Encapsulates the rigid-body 3D projection mathematical state for a book volume across 0°..180°.
 */
data class Book3dProjection(
  val angleDeg: Float,
  val isShowingBack: Boolean,
  val edgeTurn: Float,
  val absCos: Float,
  val combinedScale: Float,
  val liftY: Float,
  val frontRotationY: Float,
  val frontTranslationX: Float,
  val frontAlpha: Float,
  val frontShadowFactor: Float,
  val backRotationY: Float,
  val backTranslationX: Float,
  val backAlpha: Float,
  val backShadowFactor: Float,
  val isSlabVisible: Boolean,
  val slabFrontX: Float,
  val slabBackX: Float,
  val slabWidthPx: Float,
  val slabTopY: Float,
  val slabBottomY: Float,
  val projectedEdgeTopY: Float,
  val projectedEdgeBottomY: Float,
  val boardOuterTopY: Float,
  val boardOuterBotY: Float,
  val slabCornerRadiusPx: Float,
  val foreEdgeScale: Float,
  val spineEdgeScale: Float,
  val frontBoardWidthPx: Float,
  val backBoardWidthPx: Float,
  val bookLeftX: Float,
  val bookRightX: Float,
  val shadowCenterX: Float,
  val shadowSpanPx: Float,
  val shellCornerRxEffective: Float,
  val shellCornerRy: Float,
  val scaledOverhangPx: Float,
  val frontProjectedWidthPx: Float,
  val backProjectedWidthPx: Float,
)

/**
 * Computes a single unified rigid-body 3D book projection shared identically across the Front
 * cover, the Swept Rounded Cover Shell + Recessed Paper-Block Canvas, and the Back cover ("Verso").
 *
 * Coordinate & rotation convention matches Android RenderNode / Compose Matrix.rotateY:
 * - Negative rotationY swings the right fore-edge (+X) toward the camera (-Z, larger scale).
 * - Front cover turns 0° -> -180° around Y; Verso turns +180° -> 0° around Y.
 * - Fore-edge volume spans [slabFrontX, slabBackX] continuously across 0°..180° so
 *   Front right edge == slabFrontX (0°..90°) and Verso left edge == slabBackX (90°..180°).
 */
fun calculateBook3dProjection(
  widthPx: Float,
  heightPx: Float,
  thicknessPx: Float,
  flipProgress: Float,
  pressProgress: Float,
  cameraDistPx: Float,
  liftOffsetMaxPx: Float,
  foreCornerRadiusPx: Float,
  boardOverhangPx: Float,
  reduceMotion: Boolean,
  frontBoardTargetPx: Float = thicknessPx * 0.21f,
  backBoardTargetPx: Float = thicknessPx * 0.17f,
): Book3dProjection {
  val f = flipProgress.coerceIn(0f, 1f)
  val hw = (widthPx * 0.5f).coerceAtLeast(0f)
  val hh = (heightPx * 0.5f).coerceAtLeast(0f)
  val cx = hw
  val cy = hh

  if (reduceMotion) {
    val isBack = f >= 0.5f
    return Book3dProjection(
      angleDeg = 0f,
      isShowingBack = isBack,
      edgeTurn = 0f,
      absCos = 1f,
      combinedScale = 1f,
      liftY = 0f,
      frontRotationY = 0f,
      frontTranslationX = 0f,
      frontAlpha = 1f - f,
      frontShadowFactor = if (isBack) 0f else 1f,
      backRotationY = 0f,
      backTranslationX = 0f,
      backAlpha = f,
      backShadowFactor = if (isBack) 1f else 0f,
      isSlabVisible = false,
      slabFrontX = widthPx,
      slabBackX = widthPx,
      slabWidthPx = 0f,
      slabTopY = 0f,
      slabBottomY = heightPx,
      projectedEdgeTopY = 0f,
      projectedEdgeBottomY = heightPx,
      boardOuterTopY = 0f,
      boardOuterBotY = heightPx,
      slabCornerRadiusPx = 0f,
      foreEdgeScale = 1f,
      spineEdgeScale = 1f,
      frontBoardWidthPx = 0f,
      backBoardWidthPx = 0f,
      bookLeftX = 0f,
      bookRightX = widthPx,
      shadowCenterX = cx,
      shadowSpanPx = widthPx,
      shellCornerRxEffective = foreCornerRadiusPx,
      shellCornerRy = foreCornerRadiusPx,
      scaledOverhangPx = 0f,
      frontProjectedWidthPx = widthPx,
      backProjectedWidthPx = widthPx,
    )
  }

  val angleDeg = f * 180f
  val isBack = f > 0.5f
  val rad = angleDeg * (PI / 180.0)
  val cosA = cos(rad).toFloat()
  val sinA = sin(rad).toFloat().coerceIn(0f, 1f)
  val absCos = abs(cosA)
  val edgeTurn = sinA

  val pressScale = 1f - (0.024f * pressProgress.coerceIn(0f, 1f))
  val turnLiftScale = 1f + (0.015f * edgeTurn) + (0.006f * smoothstep01(0.05f, 0.90f, f))
  val combinedScale = pressScale * turnLiftScale
  val liftY = -liftOffsetMaxPx * edgeTurn

  val halfT = (thicknessPx * 0.5f).coerceAtLeast(0f)
  val frontTranslationX = -halfT * sinA * combinedScale
  val backTranslationX = +halfT * sinA * combinedScale

  val shadowVisibility = smoothstep01(0.08f, 0.36f, absCos)

  val camZ = cameraDistPx.coerceAtLeast(widthPx * 1.5f).coerceAtLeast(1f)
  val foreEdgeZ = -hw * combinedScale * sinA
  val foreEdgeScale = camZ / (camZ + foreEdgeZ).coerceAtLeast(camZ * 0.35f)
  val spineZ = +hw * combinedScale * sinA
  val spineEdgeScale = camZ / (camZ + spineZ).coerceAtLeast(camZ * 0.35f)

  val seamCenterX = cx + (hw * combinedScale * cosA) * foreEdgeScale
  val slabFrontX = seamCenterX + frontTranslationX
  val slabBackX = seamCenterX + backTranslationX
  val slabWidthPx = (slabBackX - slabFrontX).coerceAtLeast(0f)

  val frontSpineX = cx - (hw * combinedScale * cosA) * spineEdgeScale + frontTranslationX
  val backSpineX = cx - (hw * combinedScale * cosA) * spineEdgeScale + backTranslationX
  val frontProjectedWidthPx = if (!isBack) (slabFrontX - frontSpineX).coerceAtLeast(0f) else 0f
  val backProjectedWidthPx = if (isBack) (backSpineX - slabBackX).coerceAtLeast(0f) else 0f

  // Continuous rigid-body horizontal footprint across 0°..180° for unified contact shadow
  val (bookLeftX, bookRightX) =
    if (!isBack) {
      minOf(frontSpineX, slabFrontX) to maxOf(slabBackX, frontSpineX)
    } else {
      minOf(slabFrontX, backSpineX) to maxOf(backSpineX, slabBackX)
    }
  val shadowSpanPx = (bookRightX - bookLeftX).coerceAtLeast(0f)
  val shadowCenterX = (bookLeftX + bookRightX) * 0.5f

  val edgeHalfHeight = hh * combinedScale * foreEdgeScale
  val edgeTopY = cy + liftY - edgeHalfHeight
  val edgeBotY = cy + liftY + edgeHalfHeight

  val scaledCornerR = foreCornerRadiusPx * combinedScale * foreEdgeScale
  val scaledOverhang = (boardOverhangPx * combinedScale * foreEdgeScale).coerceIn(0f, edgeHalfHeight * 0.20f)

  // Swept rounded-corner profile: matches Front/Back 6dp rounded corners at oblique angles and eases into soft hardcover corners near 90°
  val near90Blend = smoothstep01(0.0f, 0.38f, absCos)
  val capsuleCornerR = minOf(scaledCornerR * 0.44f, (slabWidthPx * 0.24f).coerceAtLeast(0f))
  val shellCornerRy = (capsuleCornerR + (scaledCornerR - capsuleCornerR) * near90Blend).coerceIn(0f, edgeHalfHeight * 0.25f)
  val shellCornerRxEffective = maxOf(scaledCornerR * absCos, capsuleCornerR * (1f - near90Blend))

  // Pages sit consistently recessed inside the overhanging top/bottom cover shell (zero vertical pop near 90°)
  val slabTopY = edgeTopY + scaledOverhang
  val slabBotY = edgeBotY - scaledOverhang
  val slabCornerRadiusPx =
    minOf(
      (shellCornerRy - scaledOverhang).coerceAtLeast(0.8f),
      (slabWidthPx * 0.30f).coerceAtLeast(0f),
      ((slabBotY - slabTopY) * 0.08f).coerceAtLeast(0f),
    ).coerceAtLeast(0f)

  val isSlabVisible =
    widthPx > 0f &&
      heightPx > 0f &&
      f > 0.005f &&
      f < 0.995f &&
      slabWidthPx > 0.35f &&
      (slabBotY - slabTopY) > 1f

  // Reserve prominent outer front shell, cohesive rear shell, and >=52% visible warm paper block
  val frontBoardWidthPx =
    if (!isSlabVisible) 0f
    else minOf(frontBoardTargetPx.coerceAtLeast(0f) * combinedScale, slabWidthPx * 0.27f)
  val backBoardWidthPx =
    if (!isSlabVisible) 0f
    else minOf(backBoardTargetPx.coerceAtLeast(0f) * combinedScale, slabWidthPx * 0.21f)

  return Book3dProjection(
    angleDeg = angleDeg,
    isShowingBack = isBack,
    edgeTurn = edgeTurn,
    absCos = absCos,
    combinedScale = combinedScale,
    liftY = liftY,
    frontRotationY = -angleDeg,
    frontTranslationX = frontTranslationX,
    frontAlpha = if (isBack) 0f else 1f,
    frontShadowFactor = if (isBack) 0f else shadowVisibility,
    backRotationY = 180f - angleDeg,
    backTranslationX = backTranslationX,
    backAlpha = if (isBack) 1f else 0f,
    backShadowFactor = if (isBack) shadowVisibility else 0f,
    isSlabVisible = isSlabVisible,
    slabFrontX = slabFrontX,
    slabBackX = slabBackX,
    slabWidthPx = slabWidthPx,
    slabTopY = slabTopY,
    slabBottomY = slabBotY,
    projectedEdgeTopY = edgeTopY,
    projectedEdgeBottomY = edgeBotY,
    boardOuterTopY = edgeTopY,
    boardOuterBotY = edgeBotY,
    slabCornerRadiusPx = slabCornerRadiusPx,
    foreEdgeScale = foreEdgeScale,
    spineEdgeScale = spineEdgeScale,
    frontBoardWidthPx = frontBoardWidthPx,
    backBoardWidthPx = backBoardWidthPx,
    bookLeftX = bookLeftX,
    bookRightX = bookRightX,
    shadowCenterX = shadowCenterX,
    shadowSpanPx = shadowSpanPx,
    shellCornerRxEffective = shellCornerRxEffective,
    shellCornerRy = shellCornerRy,
    scaledOverhangPx = scaledOverhang,
    frontProjectedWidthPx = frontProjectedWidthPx,
    backProjectedWidthPx = backProjectedWidthPx,
  )
}

fun smoothstep01(edge0: Float, edge1: Float, x: Float): Float {
  if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
  val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
  return t * t * (3f - 2f * t)
}
