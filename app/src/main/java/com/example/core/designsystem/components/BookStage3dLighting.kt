package com.example.core.designsystem.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import kotlin.math.max
import kotlin.math.pow

/**
 * Coherent directional studio lighting model for [CinematicBook3dStage].
 *
 * Uses a primary upper-left-front key light combined with a gentle right-side fill light so the
 * spine, recessed pages, board rims, front cover, and back cover respond consistently to 360° yaw
 * and ±26° pitch without washing out or dark-crushing cover artwork.
 */
internal object BookStage3dLighting {
  // Normalized key light from upper-left-front (-X, -Y, -Z)
  private const val KEY_X = -0.44f
  private const val KEY_Y = -0.54f
  private const val KEY_Z = -0.7176f

  // Normalized soft fill light from right-front (+X, +Y, -Z)
  private const val FILL_X = 0.62f
  private const val FILL_Y = 0.14f
  private const val FILL_Z = -0.7719f

  // Key-to-camera half-vector for restrained satin surface shimmer (view dir ~ (0, 0, -1))
  private const val HALF_X = -0.2335f
  private const val HALF_Y = -0.2866f
  private const val HALF_Z = -0.9292f

  /**
   * Returns an illumination ratio in `[0f, 1f]` where `~0.68f` is neutral studio balance,
   * `> 0.72f` is key-lit (top / front-left), and `< 0.55f` is soft fill-shadowed (bottom / right-rear).
   */
  fun directionalLuminance(normal3d: StageVec3): Float {
    val keyDot = (normal3d.x * KEY_X + normal3d.y * KEY_Y + normal3d.z * KEY_Z).coerceAtLeast(0f)
    val fillDot = (normal3d.x * FILL_X + normal3d.y * FILL_Y + normal3d.z * FILL_Z).coerceAtLeast(0f)
    return (0.28f + keyDot * 0.62f + fillDot * 0.22f).coerceIn(0.22f, 1.0f)
  }

  /**
   * Computes a gentle grazing-angle darkening veil `[0f, maxVeil]` for front or back cover art.
   * Front covers facing the camera stay clean (`0f` veil) so photo colors and contrast remain faithful.
   */
  fun coverGrazingShadeAlpha(
    facingRatio: Float,
    normal3d: StageVec3,
    isFrontCover: Boolean,
  ): Float {
    val light = directionalLuminance(normal3d)
    val grazingFactor = (1f - ((facingRatio - 0.14f) / 0.52f).coerceIn(0f, 1f))
    val angleShadow = grazingFactor * 0.14f
    val directionalShadow = ((0.64f - light) * if (isFrontCover) 0.12f else 0.16f).coerceAtLeast(0f)
    return (angleShadow + directionalShadow).coerceIn(0f, if (isFrontCover) 0.17f else 0.20f)
  }

  /**
   * Computes a restrained matte/satin highlight alpha `[0f, 0.08f]` based on half-vector specular
   * alignment; avoids glossy/plastic hotspots.
   */
  fun satinSheenAlpha(
    normal3d: StageVec3,
    facingRatio: Float,
    themeTone: BookStageThemeTone,
  ): Float {
    if (facingRatio <= 0.05f) return 0f
    val ndh = (normal3d.x * HALF_X + normal3d.y * HALF_Y + normal3d.z * HALF_Z).coerceIn(0f, 1f)
    val spec = ndh.pow(4.2f)
    val themeScale = if (themeTone == BookStageThemeTone.INK) 0.72f else 1.0f
    return (spec * 0.068f * themeScale * facingRatio.coerceIn(0.15f, 1f)).coerceIn(0f, 0.075f)
  }

  /**
   * Shades a solid surface color cleanly according to [normal3d] and [ambientDepthBias].
   */
  fun shadeSurfaceColor(
    baseColor: Color,
    normal3d: StageVec3,
    specularColor: Color,
    lightStrength: Float = 0.18f,
    shadowStrength: Float = 0.24f,
    ambientDepthBias: Float = 0f,
  ): Color {
    val lum = (directionalLuminance(normal3d) - ambientDepthBias).coerceIn(0.12f, 1f)
    return when {
      lum > 0.68f -> {
        val t = ((lum - 0.68f) / 0.32f).coerceIn(0f, 1f) * lightStrength
        lerp(baseColor, specularColor, t)
      }
      lum < 0.62f -> {
        val t = ((0.62f - lum) / 0.50f).coerceIn(0f, 1f) * shadowStrength
        lerp(baseColor, Color(0xFF15120E), t)
      }
      else -> baseColor
    }
  }

  /**
   * Computes shaded color for a crowned spine strip segment combining curved profile [shadeFactor]
   * and 3D world-space normal lighting.
   */
  fun shadeSpineSegmentColor(
    material: BookStageMaterialPalette,
    segment: BookStageSpineSegment,
  ): Color = shadeSpineSurface(material = material, normal3d = segment.normal3d, shadeFactor = segment.shadeFactor)

  fun shadeSpineSurface(
    material: BookStageMaterialPalette,
    normal3d: StageVec3,
    shadeFactor: Float,
  ): Color {
    val directional = directionalLuminance(normal3d)
    val crownLift = shadeFactor * 0.36f
    val combined = (directional * 0.78f + crownLift * 0.22f).coerceIn(0.18f, 1.0f)
    return when {
      combined >= 0.64f -> {
        val t = ((combined - 0.64f) / 0.36f).coerceIn(0f, 1f) * 0.55f
        lerp(material.spineBaseColor, material.spineHighlightColor, t)
      }
      else -> {
        val t = ((0.64f - combined) / 0.46f).coerceIn(0f, 1f) * 0.68f
        lerp(material.spineBaseColor, material.spineShadowColor, t)
      }
    }
  }

  /**
   * Ambient occlusion darkness beneath hardcover overhang flaps on recessed page edges.
   */
  fun overhangOcclusionAlpha(themeTone: BookStageThemeTone): Float =
    when (themeTone) {
      BookStageThemeTone.PAPER -> 0.20f
      BookStageThemeTone.SEPIA -> 0.22f
      BookStageThemeTone.INK -> 0.30f
    }

  /**
   * Computes horizontal ground shadow offset caused by the upper-left-front studio key light.
   */
  fun groundShadowLightOffsetFactor(projection: BookStage3dProjection): Float {
    val spreadFactor = (projection.shadow.depthSpreadPx / max(1f, projection.widthPx)).coerceIn(0.15f, 1.25f)
    return 0.045f * spreadFactor
  }
}
