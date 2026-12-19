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

  private const val NEUTRAL_SURFACE_LUMINANCE = 0.65f
  private const val MIN_SURFACE_LUMINANCE = 0.12f

  private fun smoothHermite01(t: Float): Float {
    val c = t.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
  }

  /**
   * Computes a signed mix factor in `[-shadowStrength, +lightStrength]` using the C1-continuous
   * Hermite curve centered at [NEUTRAL_SURFACE_LUMINANCE] (`0.65f`).
   * Positive values interpolate toward the highlight/specular color; negative values interpolate
   * toward deep ambient shadow (`Color(0xFF15120E)`).
   */
  fun signedSurfaceShadingMix(
    normal3d: StageVec3,
    lightStrength: Float = 0.18f,
    shadowStrength: Float = 0.24f,
    ambientDepthBias: Float = 0f,
  ): Float {
    val lum = (directionalLuminance(normal3d) - ambientDepthBias).coerceIn(MIN_SURFACE_LUMINANCE, 1f)
    return if (lum >= NEUTRAL_SURFACE_LUMINANCE) {
      val u = (lum - NEUTRAL_SURFACE_LUMINANCE) / (1f - NEUTRAL_SURFACE_LUMINANCE)
      smoothHermite01(u) * lightStrength
    } else {
      val u = (NEUTRAL_SURFACE_LUMINANCE - lum) / (NEUTRAL_SURFACE_LUMINANCE - MIN_SURFACE_LUMINANCE)
      -(smoothHermite01(u) * shadowStrength)
    }
  }

  /**
   * Shades a solid surface color smoothly according to [normal3d] and [ambientDepthBias].
   *
   * Uses a C1-continuous Hermite transition centered at [NEUTRAL_SURFACE_LUMINANCE] (`0.65f`),
   * eliminating the previous flat plateau (`0.62f..0.68f`) and derivative jumps across curved
   * corners while preserving material contrast across Paper, Sepia, and Ink.
   */
  fun shadeSurfaceColor(
    baseColor: Color,
    normal3d: StageVec3,
    specularColor: Color,
    lightStrength: Float = 0.18f,
    shadowStrength: Float = 0.24f,
    ambientDepthBias: Float = 0f,
  ): Color {
    val mix =
      signedSurfaceShadingMix(
        normal3d = normal3d,
        lightStrength = lightStrength,
        shadowStrength = shadowStrength,
        ambientDepthBias = ambientDepthBias,
      )
    return if (mix >= 0f) {
      lerp(baseColor, specularColor, mix)
    } else {
      lerp(baseColor, Color(0xFF15120E), -mix)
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
    // Preserve exact hinge tone when shadeFactor == 0f so French Groove transition remains C0-continuous.
    val crownProfile = shadeFactor.coerceIn(0f, 1f)
    val crownLift = crownProfile * 0.44f
    val shoulderRoll = (1f - crownProfile) * crownProfile * 4f * 0.04f
    val ndh = (normal3d.x * HALF_X + normal3d.y * HALF_Y + normal3d.z * HALF_Z).coerceIn(0f, 1f)
    val satinCrest = ndh.pow(2.8f) * crownProfile * 0.14f
    val combined = (directional * 0.78f + crownLift * 0.22f + shoulderRoll + satinCrest).coerceIn(0.16f, 1.0f)
    val isDarkSpine = material.spineBaseColor == material.spineShadowColor || material.themeTone == BookStageThemeTone.INK
    val maxHiMix = if (isDarkSpine) 0.56f else 0.66f
    val maxShMix = if (isDarkSpine) 0.70f else 0.76f
    return when {
      combined >= 0.64f -> {
        val u = ((combined - 0.64f) / 0.36f).coerceIn(0f, 1f)
        lerp(material.spineBaseColor, material.spineHighlightColor, smoothHermite01(u) * maxHiMix)
      }
      else -> {
        val u = ((0.64f - combined) / 0.48f).coerceIn(0f, 1f)
        lerp(material.spineBaseColor, material.spineShadowColor, smoothHermite01(u) * maxShMix)
      }
    }
  }

  /**
   * Computes signed differential shading for a French Groove strip relative to its adjacent cover
   * board normal (`flatBoardNormal`), ensuring zero tonal discontinuity at groove entry/exit
   * (`depthFrac = 0`, `normal3d == flatBoardNormal`) while sculpting authentic directional shadow on
   * the receding wall, subtle ambient cavity occlusion in the trough, and satin lift on the
   * raised board shoulder.
   *
   * Negative return values darken toward studio shadow (`[-maxShadow, 0]`); positive values lift
   * toward satin specular (`[0, +maxHighlight]`).
   */
  fun frenchGrooveShadingMix(
    normal3d: StageVec3,
    flatBoardNormal: StageVec3,
    depthFrac: Float,
    themeTone: BookStageThemeTone,
    isPhotoCover: Boolean,
  ): Float {
    val flatLum = directionalLuminance(flatBoardNormal)
    val stripLum = directionalLuminance(normal3d)
    val deltaLum = stripLum - flatLum

    val cavityDarken =
      when {
        isPhotoCover -> 0.16f
        themeTone == BookStageThemeTone.INK -> 0.26f
        else -> 0.22f
      }
    val slopeShadowGain = if (isPhotoCover) 0.54f else 0.68f
    val slopeLightGain =
      when {
        isPhotoCover -> 0.085f
        themeTone == BookStageThemeTone.INK -> 0.10f
        else -> 0.13f
      }

    val clampedDepth = depthFrac.coerceIn(0f, 1f)
    // Gentle shoulder highlight only near outer curve entry, never forming a bleached stripe on dark covers.
    val shoulderExposure =
      (1f - clampedDepth) * (1f - clampedDepth) * (0.25f + 0.75f * smoothHermite01((clampedDepth * 3.2f).coerceIn(0f, 1f)))
    val shadowPull = clampedDepth * cavityDarken + (-deltaLum).coerceAtLeast(0f) * slopeShadowGain
    val lightLift = deltaLum.coerceAtLeast(0f) * slopeLightGain * shoulderExposure
    val net = lightLift - shadowPull
    val maxDark = if (isPhotoCover) 0.26f else 0.34f
    val maxLight = if (isPhotoCover) 0.022f else 0.036f
    return net.coerceIn(-maxDark, maxLight)
  }

  /**
   * Converts [frenchGrooveShadingMix] into a translucent overlay color for photo/graphic covers,
   * preserving original artwork colors cleanly when `abs(mix)` is near zero.
   */
  fun frenchGrooveOverlayColor(
    normal3d: StageVec3,
    flatBoardNormal: StageVec3,
    depthFrac: Float,
    themeTone: BookStageThemeTone,
    isPhotoCover: Boolean,
  ): Color {
    val mix =
      frenchGrooveShadingMix(
        normal3d = normal3d,
        flatBoardNormal = flatBoardNormal,
        depthFrac = depthFrac,
        themeTone = themeTone,
        isPhotoCover = isPhotoCover,
      )
    return when {
      mix < -0.002f -> Color(0xFF14110D).copy(alpha = (-mix).coerceIn(0f, 0.36f))
      mix > 0.002f -> Color(0xFFF6EFE2).copy(alpha = mix.coerceIn(0f, 0.036f))
      else -> Color.Transparent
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
