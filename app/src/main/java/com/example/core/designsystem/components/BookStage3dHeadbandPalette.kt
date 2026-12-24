package com.example.core.designsystem.components

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Perceptual OKLCH color representation (Bjorn Ottosson Oklab cylindrical coordinates).
 *
 * @property l Perceived lightness in [0, 1].
 * @property c Chroma >= 0 (typically 0..0.37 for sRGB).
 * @property hDeg Hue angle in degrees [0, 360).
 */
@Immutable
internal data class OklchColor(
  val l: Float,
  val c: Float,
  val hDeg: Float,
)

/**
 * Output of adaptive headband/tailband color resolution for caching and deterministic testing.
 */
@Immutable
internal data class HeadbandPaletteResolution(
  val accentColor: Color,
  val companionColor: Color,
  val adaptiveWeight: Float,
  val usedFullFallback: Boolean,
  val groundOklch: OklchColor,
  val targetOklch: OklchColor,
)

/**
 * Pure, testable OKLCH conversion and editorial complementary headband palette resolver.
 *
 * Converts the estimated cover [groundColor] into a restrained, bookcloth-harmonized complementary
 * accent hue while smoothly blending with each theme's classic terracotta/cream fallback whenever
 * [groundConfidence] is low/intermediate or the cover ground is achromatic/neutral.
 */
internal object BookStage3dHeadbandPalette {

  // Classic Libris fallback threads preserved identically for ambiguous, neutral, or loading states.
  fun fallbackThreads(themeTone: BookStageThemeTone): Pair<Color, Color> =
    when (themeTone) {
      BookStageThemeTone.PAPER -> Color(0xFFA9533E) to Color(0xFFEDE4D4)
      BookStageThemeTone.SEPIA -> Color(0xFF9F4D37) to Color(0xFFE4D5BA)
      BookStageThemeTone.INK -> Color(0xFF944836) to Color(0xFFD0C5B2)
    }

  private fun themeLightnessRange(themeTone: BookStageThemeTone): ClosedFloatingPointRange<Float> =
    when (themeTone) {
      BookStageThemeTone.PAPER -> 0.40f..0.52f
      BookStageThemeTone.SEPIA -> 0.38f..0.49f
      BookStageThemeTone.INK -> 0.44f..0.56f
    }

  fun resolve(
    groundColor: Color,
    groundConfidence: Float,
    themeTone: BookStageThemeTone,
    enableAdaptive: Boolean = true,
  ): HeadbandPaletteResolution {
    val (fallbackAccent, fallbackCream) = fallbackThreads(themeTone)
    val groundOklch = srgbToOklch(groundColor)

    if (!enableAdaptive) {
      return HeadbandPaletteResolution(
        accentColor = fallbackAccent,
        companionColor = fallbackCream,
        adaptiveWeight = 0f,
        usedFullFallback = true,
        groundOklch = groundOklch,
        targetOklch = srgbToOklch(fallbackAccent),
      )
    }

    val safeConfidence = groundConfidence.coerceIn(0f, 1f)
    // Smooth neutral gate: achromatic white/cream/gray/black covers stay on editorial fallback.
    val chromaPresence = smoothstep01(0.025f, 0.060f, groundOklch.c)
    val confidenceWeight = smoothstep01(0.32f, 0.78f, safeConfidence)
    val adaptiveWeight = (confidenceWeight * chromaPresence).coerceIn(0f, 1f)

    if (adaptiveWeight <= 0.001f) {
      return HeadbandPaletteResolution(
        accentColor = fallbackAccent,
        companionColor = fallbackCream,
        adaptiveWeight = 0f,
        usedFullFallback = true,
        groundOklch = groundOklch,
        targetOklch = srgbToOklch(fallbackAccent),
      )
    }

    val compHue = softenComplementaryHue(groundOklch.hDeg)
    val lRange = themeLightnessRange(themeTone)
    // Subtle counter-balance: darker covers lift accent slightly, bright covers ground it softly.
    val baseL = (lRange.start + lRange.endInclusive) * 0.5f
    val lShift = ((0.55f - groundOklch.l) * 0.14f).coerceIn(-0.045f, 0.045f)
    val targetL = (baseL + lShift).coerceIn(lRange.start, lRange.endInclusive)

    // Controlled editorial chroma in [0.06, 0.13] with hue-sensitive textile restraint.
    val hueChromaCap = editorialChromaCapForHue(compHue)
    val groundScale = ((groundOklch.c - 0.03f) / 0.16f).coerceIn(0f, 1f)
    val rawC = 0.064f + groundScale * 0.056f
    val themeChromaScale =
      when (themeTone) {
        BookStageThemeTone.PAPER -> 1.00f
        BookStageThemeTone.SEPIA -> 0.90f
        BookStageThemeTone.INK -> 0.94f
      }
    val targetC = (rawC * themeChromaScale).coerceIn(0.06f, min(0.13f, hueChromaCap))
    val targetOklch = OklchColor(l = targetL, c = targetC, hDeg = compHue)
    val pureComplement = oklchToSrgb(targetOklch)

    // Gently warm SEPIA accents toward aged cloth for cohesive theme harmony without muddying hue.
    val themeHarmonized =
      when (themeTone) {
        BookStageThemeTone.PAPER -> pureComplement
        BookStageThemeTone.SEPIA -> lerp(pureComplement, Color(0xFF7E5F41), 0.10f)
        BookStageThemeTone.INK -> lerp(pureComplement, Color(0xFFD6CEC0), 0.06f)
      }

    // Blend smoothly between theme fallback and harmonized complement in Oklab space (no gray dips).
    val blendedAccent =
      if (adaptiveWeight >= 0.999f) {
        themeHarmonized
      } else {
        lerpOklab(fallbackAccent, themeHarmonized, adaptiveWeight)
      }

    // Whisper-tinted companion warp thread so cream stripes look woven with the same dyed linen family.
    val companionTarget = lerp(fallbackCream, blendedAccent, 0.10f)
    val companion = lerp(fallbackCream, companionTarget, adaptiveWeight)

    return HeadbandPaletteResolution(
      accentColor = blendedAccent,
      companionColor = companion,
      adaptiveWeight = adaptiveWeight,
      usedFullFallback = false,
      groundOklch = groundOklch,
      targetOklch = targetOklch,
    )
  }

  /**
   * Computes a ~180° complementary hue softened away from neon/clashing acid regions toward
   * classic bookbinding textile hues (antique olive/ochre, deep slate petrol, dusty oxblood/wine).
   */
  internal fun softenComplementaryHue(groundHueDeg: Float): Float {
    val normalizedGround = normalizeHue(groundHueDeg)
    val rawComp = normalizeHue(normalizedGround + 180f)
    return when {
      // Opposite of purple/violet lands in acid yellow-green (~105°..138°): bend softly toward antique ochre or sage olive.
      rawComp in 105f..138f -> {
        val t = (rawComp - 105f) / 33f
        val target = if (rawComp < 121.5f) 94f + t * 8f else 132f + (t - 0.5f) * 20f
        normalizeHue(rawComp + (target - rawComp) * 0.72f)
      }
      // Opposite of red/terracotta lands in electric cyan (~195°..225°): soften gently toward slate-teal/petrol blue.
      rawComp in 195f..225f -> {
        val delta = 12f * sin(((rawComp - 195f) / 30f) * PI).toFloat()
        normalizeHue(rawComp + 6f + delta * 0.6f)
      }
      // Opposite of green lands in neon magenta (~315°..352°): soften toward muted dusty burgundy / brick-wine.
      rawComp in 315f..352f -> {
        val t = (rawComp - 315f) / 37f
        val shift = 16f + t * 14f
        normalizeHue(rawComp + shift)
      }
      else -> rawComp
    }
  }

  private fun editorialChromaCapForHue(hueDeg: Float): Float {
    val h = normalizeHue(hueDeg)
    return when {
      h in 85f..145f -> 0.095f // olive / ochre / moss stays rich & muted
      h in 185f..235f -> 0.082f // slate teal / petrol stays velvety and well inside sRGB gamut
      h in 315f..358f || h in 0f..18f -> 0.102f // oxblood / dusty wine stays classic
      else -> 0.125f
    }
  }

  internal fun srgbToOklch(color: Color): OklchColor {
    val lab = srgbToOklab(color)
    val c = hypot(lab[1], lab[2])
    val h =
      if (c < 1e-5f) {
        0f
      } else {
        normalizeHue((atan2(lab[2].toDouble(), lab[1].toDouble()) * 180.0 / PI).toFloat())
      }
    return OklchColor(l = lab[0].coerceIn(0f, 1f), c = c.coerceAtLeast(0f), hDeg = h)
  }

  /**
   * Converts [OklchColor] back to sRGB with binary-search chroma reduction when out of gamut,
   * preserving exact perceptual lightness [OklchColor.l] and hue [OklchColor.hDeg].
   */
  internal fun oklchToSrgb(oklch: OklchColor): Color {
    val l = oklch.l.coerceIn(0f, 1f)
    val cMax = oklch.c.coerceAtLeast(0f)
    val rad = normalizeHue(oklch.hDeg).toDouble() * PI / 180.0
    val cosH = cos(rad).toFloat()
    val sinH = sin(rad).toFloat()

    if (isInSrgbGamut(l, cMax * cosH, cMax * sinH)) {
      return oklabToSrgbClamped(l, cMax * cosH, cMax * sinH)
    }

    var lo = 0f
    var hi = cMax
    repeat(14) {
      val mid = (lo + hi) * 0.5f
      if (isInSrgbGamut(l, mid * cosH, mid * sinH)) {
        lo = mid
      } else {
        hi = mid
      }
    }
    return oklabToSrgbClamped(l, lo * cosH, lo * sinH)
  }

  internal fun lerpOklab(start: Color, stop: Color, fraction: Float): Color {
    val t = fraction.coerceIn(0f, 1f)
    val a = srgbToOklab(start)
    val b = srgbToOklab(stop)
    val l = a[0] + (b[0] - a[0]) * t
    val oa = a[1] + (b[1] - a[1]) * t
    val ob = a[2] + (b[2] - a[2]) * t
    return oklabToSrgbClamped(l, oa, ob)
  }

  private fun srgbToOklab(color: Color): FloatArray {
    val r = srgbToLinear(color.red.coerceIn(0f, 1f))
    val g = srgbToLinear(color.green.coerceIn(0f, 1f))
    val b = srgbToLinear(color.blue.coerceIn(0f, 1f))

    val l = 0.41222147f * r + 0.53633254f * g + 0.05144599f * b
    val m = 0.21190350f * r + 0.68069955f * g + 0.10739696f * b
    val s = 0.08830246f * r + 0.28171884f * g + 0.62997870f * b

    val l_ = cbrt(l)
    val m_ = cbrt(m)
    val s_ = cbrt(s)

    return floatArrayOf(
      0.21045426f * l_ + 0.79361779f * m_ - 0.00407205f * s_,
      1.97799850f * l_ - 2.42859221f * m_ + 0.45059371f * s_,
      0.02590404f * l_ + 0.78277177f * m_ - 0.80867577f * s_,
    )
  }

  private fun oklabToLinearRgb(l: Float, a: Float, b: Float): FloatArray {
    val l_ = l + 0.39633778f * a + 0.21580376f * b
    val m_ = l - 0.10556135f * a - 0.06385417f * b
    val s_ = l - 0.08948418f * a - 1.29148555f * b

    val ll = l_ * l_ * l_
    val mm = m_ * m_ * m_
    val ss = s_ * s_ * s_

    return floatArrayOf(
      +4.07674166f * ll - 3.30771159f * mm + 0.23096993f * ss,
      -1.26843800f * ll + 2.60975740f * mm - 0.34131940f * ss,
      -0.00419609f * ll - 0.70341861f * mm + 1.70761470f * ss,
    )
  }

  private fun isInSrgbGamut(l: Float, a: Float, b: Float): Boolean {
    val lin = oklabToLinearRgb(l, a, b)
    return lin[0] in -1e-4f..1.0001f && lin[1] in -1e-4f..1.0001f && lin[2] in -1e-4f..1.0001f
  }

  private fun oklabToSrgbClamped(l: Float, a: Float, b: Float): Color {
    val lin = oklabToLinearRgb(l, a, b)
    return Color(
      red = linearToSrgb(lin[0].coerceIn(0f, 1f)).coerceIn(0f, 1f),
      green = linearToSrgb(lin[1].coerceIn(0f, 1f)).coerceIn(0f, 1f),
      blue = linearToSrgb(lin[2].coerceIn(0f, 1f)).coerceIn(0f, 1f),
      alpha = 1f,
    )
  }

  private fun srgbToLinear(c: Float): Float =
    if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)

  private fun linearToSrgb(c: Float): Float =
    if (c <= 0.0031308f) c * 12.92f else 1.055f * c.pow(1f / 2.4f) - 0.055f

  internal fun normalizeHue(hueDeg: Float): Float {
    var h = hueDeg % 360f
    if (h < 0f) h += 360f
    return h
  }

  internal fun hueDistanceDeg(a: Float, b: Float): Float {
    val d = abs(normalizeHue(a) - normalizeHue(b))
    return min(d, 360f - d)
  }

  private fun smoothstep01(edge0: Float, edge1: Float, x: Float): Float {
    val span = max(edge1 - edge0, 1e-5f)
    val t = ((x - edge0) / span).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
  }
}
