package com.example.feature.library

import androidx.compose.ui.graphics.Color
import com.example.core.designsystem.components.BookCoverVisualAnalysis
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

internal enum class BackdropTheme {
  PAPER,
  SEPIA,
  TINTA,
}

internal data class BackdropResolution(
  val color: Color,
  val mergeRisk: Float,
  val complementaryWeight: Float,
  val useDarkStatusIcons: Boolean,
)

/**
 * Resolves the Book Detail backdrop from the whole settled cover analysis.
 *
 * The dominant color remains in charge when it is an accent over a different
 * ground (white cover, red type -> red backdrop). When the dominant color is
 * the cover ground itself (red cover, white type), the backdrop rotates to
 * the complementary hue so the physical book does not merge into its stage.
 * The transition is continuous, and chromatic results deliberately keep a
 * generous OKLCH chroma floor: editorial and vivid, never washed pastel and
 * never neon.
 */
internal object BackdropColorResolver {
  fun resolve(
    analysis: BookCoverVisualAnalysis,
    theme: BackdropTheme,
    background: Color,
    previousUseDarkStatusIcons: Boolean? = null,
  ): BackdropResolution {
    val dominant = analysis.palette.dominant.toOklab()
    val ground = analysis.groundColor.toOklab()
    val topBand = analysis.spatial.topBand.toOklab()
    val deltaDominantGround = dominant.distanceTo(ground)
    // Lorentzian similarity: a heavier tail than a Gaussian, so the
    // accent-to-ground classification crossfades instead of snapping.
    val similarity = 1f / (1f + (deltaDominantGround / 0.16f).pow(2))
    val topSimilarity = 1f / (1f + (dominant.distanceTo(topBand) / 0.16f).pow(2))
    val groundChromaGate = smoothstep(0.035f, 0.10f, ground.chroma)
    val mergeRisk =
      (analysis.groundConfidence.coerceIn(0f, 1f) *
          similarity *
          groundChromaGate *
          (0.65f + 0.35f * topSimilarity))
        .coerceIn(0f, 1f)

    val dominantCandidate = vividDominantCandidate(dominant, theme, background)
    val complementaryCandidate =
      vividComplementaryCandidate(
        analysis = analysis,
        ground = ground,
        theme = theme,
        background = background,
      )
    val complementaryWeight = smoothstep(0.12f, 0.92f, mergeRisk)

    val lowConfidence = analysis.groundConfidence < 0.38f
    val base =
      when {
        lowConfidence && complementaryWeight < 0.5f -> {
          // Busy or divided covers do not earn an invented complement. A
          // restrained OKLab blend of the two strongest real colors keeps
          // presence without pretending one half is the whole cover.
          val secondary = analysis.palette.secondary.toOklab()
          val secondaryWeight =
            if (dominant.distanceTo(secondary) > 0.18f) 0.32f else 0.12f
          vividify(
            color = dominant.mix(secondary, secondaryWeight),
            theme = theme,
            background = background,
            complementary = false,
          )
        }
        ground.chroma < 0.035f && deltaDominantGround < 0.14f -> {
          neutralCandidate(ground, dominant, theme, background)
        }
        else -> dominantCandidate.mix(complementaryCandidate, complementaryWeight)
      }

    // Mixing dominant and complement can cancel chroma on boundary covers
    // (pastel ground, partial weight). Re-assert the vivid floor on the
    // mixed hue so the stage never lands washed out.
    val vividBase =
      if (!lowConfidence && ground.chroma >= 0.035f && base.chroma >= 0.04f) {
        ensureChromaFloor(
          base,
          limits(theme, complementary = true),
          maxLightnessShift = 0.05f,
        )
      } else {
        base
      }
    val separated = ensureSilhouetteSeparation(vividBase, ground, theme, background)
    val color = separated.toColor()
    return BackdropResolution(
      color = color,
      mergeRisk = mergeRisk,
      complementaryWeight = complementaryWeight,
      useDarkStatusIcons =
        resolveUseDarkStatusIcons(
          topColor = color,
          previousUseDarkStatusIcons = previousUseDarkStatusIcons,
        ),
    )
  }

  fun resolveUseDarkStatusIcons(
    topColor: Color,
    previousUseDarkStatusIcons: Boolean? = null,
  ): Boolean {
    val darkIconContrast = contrastRatio(Color(0xFF111111), topColor)
    val lightIconContrast = contrastRatio(Color.White, topColor)
    val bestUsesDark = darkIconContrast >= lightIconContrast
    val previous = previousUseDarkStatusIcons ?: return bestUsesDark
    val previousContrast = if (previous) darkIconContrast else lightIconContrast
    val bestContrast = max(darkIconContrast, lightIconContrast)
    // Hysteresis: keep the current icon polarity while it remains safely
    // legible and nearly as good as the alternative, avoiding a flicker
    // during the 420 ms edition crossfade.
    return if (previousContrast >= 3.5f && bestContrast - previousContrast <= 0.35f) {
      previous
    } else {
      bestUsesDark
    }
  }

  fun contrastRatio(first: Color, second: Color): Float {
    val firstLuminance = relativeLuminance(first)
    val secondLuminance = relativeLuminance(second)
    val lighter = max(firstLuminance, secondLuminance)
    val darker = min(firstLuminance, secondLuminance)
    return (lighter + 0.05f) / (darker + 0.05f)
  }

  /**
   * Accent icon color derived from the resolved backdrop top color, for
   * glyphs sitting on the opaque theme circle (update suggestions and the
   * filled favorite heart). The backdrop color itself is returned whenever
   * it already reads on the circle; otherwise only OKLCH lightness moves,
   * in the smallest steps that reach a legible contrast, so hue and
   * vividness survive: a light teal deepens instead of turning gray, and
   * a dark glow on Tinta lifts instead of draining.
   */
  fun resolveAccentIconColor(backdropColor: Color, circleBackground: Color): Color {
    if (contrastRatio(backdropColor, circleBackground) >= ACCENT_ICON_MIN_CONTRAST) {
      return backdropColor
    }
    val source = backdropColor.toOklab()
    val darken = relativeLuminance(circleBackground) > relativeLuminance(backdropColor)
    var lightness = source.l
    repeat(ACCENT_ICON_LIGHTNESS_STEPS) {
      lightness =
        if (darken) {
          (lightness - ACCENT_ICON_LIGHTNESS_STEP).coerceAtLeast(0.05f)
        } else {
          (lightness + ACCENT_ICON_LIGHTNESS_STEP).coerceAtMost(0.97f)
        }
      val candidate =
        Oklab.fromOklch(
          lightness = lightness,
          chroma = source.chroma,
          hueDegrees = source.hueDegrees,
        ).toColor()
      if (contrastRatio(candidate, circleBackground) >= ACCENT_ICON_MIN_CONTRAST) {
        return candidate
      }
    }
    return Oklab.fromOklch(
      lightness = lightness,
      chroma = source.chroma,
      hueDegrees = source.hueDegrees,
    ).toColor()
  }

  private const val ACCENT_ICON_MIN_CONTRAST = 3.5f
  private const val ACCENT_ICON_LIGHTNESS_STEP = 0.01f
  private const val ACCENT_ICON_LIGHTNESS_STEPS = 92

  private fun vividDominantCandidate(
    dominant: Oklab,
    theme: BackdropTheme,
    background: Color,
  ): Oklab = vividify(dominant, theme, background, complementary = false)

  private fun vividComplementaryCandidate(
    analysis: BookCoverVisualAnalysis,
    ground: Oklab,
    theme: BackdropTheme,
    background: Color,
  ): Oklab {
    val limits = limits(theme, complementary = true)
    val targetLightness =
      when (theme) {
        BackdropTheme.PAPER -> (0.82f - 0.22f * ground.l).coerceIn(0.56f, 0.70f)
        BackdropTheme.SEPIA -> (0.80f - 0.22f * ground.l).coerceIn(0.54f, 0.68f)
        BackdropTheme.TINTA -> (0.58f - 0.16f * ground.l).coerceIn(0.40f, 0.54f)
      }
    val targetChroma =
      (0.88f * ground.chroma).coerceIn(limits.chromaFloor, limits.chromaCeiling)
    var candidate =
      Oklab.fromOklch(
        lightness = targetLightness,
        chroma = targetChroma,
        hueDegrees = ground.hueDegrees + 180f,
      )

    // If the cover already contains a real chromatic accent far from the
    // ground hue, borrow a little of it. The complement then feels born
    // from the cover rather than imposed on it, without losing separation.
    val accent = analysis.palette.accent.toOklab()
    if (
      accent.chroma >= 0.055f &&
        hueDistance(accent.hueDegrees, ground.hueDegrees) >= 60f
    ) {
      candidate = candidate.mix(accent, 0.22f)
      candidate = vividify(candidate, theme, background, complementary = true)
    }
    return ensureChromaFloor(candidate, limits)
  }

  /**
   * Gamut mapping alone can drain a vivid complement below its chroma floor
   * at high lightness (a light teal simply does not exist in sRGB). Trade a
   * little lightness for chroma instead of accepting a washed result.
   */
  private fun ensureChromaFloor(
    color: Oklab,
    limits: VividLimits,
    maxLightnessShift: Float = Float.MAX_VALUE,
  ): Oklab {
    val mapped = color.gamutMapped()
    if (mapped.chroma >= limits.chromaFloor) return mapped
    // The sRGB chroma ceiling moves with lightness in a hue-dependent
    // direction (teal gains chroma as it lightens, red as it darkens), so
    // scan the allowed lightness range and keep the closest lightness that
    // can actually hold the floor. If no lightness can, keep the most
    // chromatic result instead of the starting one.
    var best = mapped
    var lightness = max(limits.lightnessMin, color.l - maxLightnessShift)
    val lightnessEnd = min(limits.lightnessMax, color.l + maxLightnessShift)
    while (lightness <= lightnessEnd + 0.001f) {
      val candidate =
        Oklab.fromOklch(
          lightness = lightness,
          chroma = max(color.chroma, limits.chromaFloor),
          hueDegrees = color.hueDegrees,
        ).gamutMapped()
      val candidateMeetsFloor = candidate.chroma >= limits.chromaFloor
      val bestMeetsFloor = best.chroma >= limits.chromaFloor
      if (
        (candidateMeetsFloor && !bestMeetsFloor) ||
          (candidateMeetsFloor && bestMeetsFloor &&
            abs(candidate.l - color.l) < abs(best.l - color.l)) ||
          (!candidateMeetsFloor && !bestMeetsFloor && candidate.chroma > best.chroma)
      ) {
        best = candidate
      }
      lightness += 0.01f
    }
    return best
  }

  private fun neutralCandidate(
    ground: Oklab,
    dominant: Oklab,
    theme: BackdropTheme,
    background: Color,
  ): Oklab {
    // Black/white/gray covers have no meaningful complementary hue. Shift
    // lightness away from the cover and retain only a whisper of its
    // warm/cool undertone.
    val source = if (ground.l < 0.5f) ground else dominant
    val targetLightness =
      when {
        theme == BackdropTheme.TINTA && source.l < 0.35f -> 0.38f
        theme == BackdropTheme.TINTA -> 0.48f
        source.l < 0.35f -> 0.39f
        source.l > 0.82f -> 0.76f
        source.l > 0.62f -> 0.52f
        else -> 0.74f
      }
    val undertoneScale = if (source.chroma < 0.012f) 1.8f else 0.65f
    return Oklab(
      l = targetLightness,
      a = source.a * undertoneScale + 0.006f,
      b = source.b * undertoneScale + 0.010f,
    ).gamutMapped()
  }

  private fun vividify(
    color: Oklab,
    theme: BackdropTheme,
    background: Color,
    complementary: Boolean,
  ): Oklab {
    val limits = limits(theme, complementary)
    val sourceChroma = color.chroma
    val targetChroma =
      when {
        sourceChroma < 0.035f -> sourceChroma
        sourceChroma < 0.07f ->
          max(sourceChroma, limits.chromaFloor * 0.72f)
            .coerceAtMost(limits.chromaCeiling)
        else -> sourceChroma.coerceIn(limits.chromaFloor, limits.chromaCeiling)
      }
    var result =
      Oklab.fromOklch(
        lightness = color.l.coerceIn(limits.lightnessMin, limits.lightnessMax),
        chroma = targetChroma,
        hueDegrees = color.hueDegrees,
      )
    if (theme == BackdropTheme.SEPIA) {
      // Only a breath of the warm paper. The previous 10% idea washed cool
      // complements toward gray; 3% keeps Sepia coherent and still vivid.
      result = result.mix(background.toOklab(), 0.03f)
      result =
        Oklab.fromOklch(
          lightness = result.l.coerceIn(limits.lightnessMin, limits.lightnessMax),
          chroma =
            if (sourceChroma >= 0.07f) {
              result.chroma.coerceIn(limits.chromaFloor, limits.chromaCeiling)
            } else {
              result.chroma.coerceAtMost(limits.chromaCeiling)
            },
          hueDegrees = result.hueDegrees,
        )
    }
    return if (sourceChroma >= 0.07f) {
      ensureChromaFloor(result, limits)
    } else {
      result.gamutMapped()
    }
  }

  private fun ensureSilhouetteSeparation(
    candidate: Oklab,
    ground: Oklab,
    theme: BackdropTheme,
    background: Color,
  ): Oklab {
    var result = candidate.gamutMapped()
    if (result.distanceTo(ground) >= 0.16f || abs(result.l - ground.l) >= 0.14f) {
      return result
    }
    val limits = limits(theme, complementary = true)
    val direction = if (ground.l < 0.58f) 1f else -1f
    repeat(8) {
      result =
        Oklab.fromOklch(
          lightness =
            (result.l + direction * 0.035f)
              .coerceIn(limits.lightnessMin, limits.lightnessMax),
          chroma = result.chroma.coerceAtLeast(limits.chromaFloor * 0.9f),
          hueDegrees = result.hueDegrees,
        ).gamutMapped()
      if (result.distanceTo(ground) >= 0.16f || abs(result.l - ground.l) >= 0.14f) {
        return result
      }
    }
    // Last resort for a boundary cover: a small hue nudge preserves chroma
    // better than draining the color toward the theme background.
    return Oklab.fromOklch(
      lightness = result.l,
      chroma = result.chroma,
      hueDegrees = result.hueDegrees + 24f,
    ).gamutMapped()
  }

  private data class VividLimits(
    val lightnessMin: Float,
    val lightnessMax: Float,
    val chromaFloor: Float,
    val chromaCeiling: Float,
  )

  private fun limits(theme: BackdropTheme, complementary: Boolean): VividLimits =
    when (theme) {
      BackdropTheme.PAPER ->
        if (complementary) {
          VividLimits(0.52f, 0.72f, chromaFloor = 0.115f, chromaCeiling = 0.165f)
        } else {
          VividLimits(0.40f, 0.74f, chromaFloor = 0.120f, chromaCeiling = 0.190f)
        }
      BackdropTheme.SEPIA ->
        if (complementary) {
          VividLimits(0.50f, 0.70f, chromaFloor = 0.105f, chromaCeiling = 0.155f)
        } else {
          VividLimits(0.42f, 0.72f, chromaFloor = 0.110f, chromaCeiling = 0.175f)
        }
      BackdropTheme.TINTA ->
        if (complementary) {
          VividLimits(0.38f, 0.56f, chromaFloor = 0.100f, chromaCeiling = 0.150f)
        } else {
          VividLimits(0.34f, 0.58f, chromaFloor = 0.095f, chromaCeiling = 0.160f)
        }
    }

  private fun smoothstep(edge0: Float, edge1: Float, value: Float): Float {
    val t = ((value - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
  }

  private fun hueDistance(first: Float, second: Float): Float {
    val raw = abs((first - second) % 360f)
    return min(raw, 360f - raw)
  }

  private fun relativeLuminance(color: Color): Float {
    fun linear(channel: Float): Float =
      if (channel <= 0.04045f) channel / 12.92f
      else ((channel + 0.055f) / 1.055f).pow(2.4f)
    return 0.2126f * linear(color.red) +
      0.7152f * linear(color.green) +
      0.0722f * linear(color.blue)
  }
}

internal data class Oklab(
  val l: Float,
  val a: Float,
  val b: Float,
) {
  val chroma: Float get() = hypot(a, b)
  val hueDegrees: Float
    get() {
      val degrees = atan2(b, a) * 180f / PI.toFloat()
      return if (degrees < 0f) degrees + 360f else degrees
    }

  fun distanceTo(other: Oklab): Float =
    sqrt((l - other.l).pow(2) + (a - other.a).pow(2) + (b - other.b).pow(2))

  fun mix(other: Oklab, fraction: Float): Oklab {
    val t = fraction.coerceIn(0f, 1f)
    return Oklab(
      l = l + (other.l - l) * t,
      a = a + (other.a - a) * t,
      b = b + (other.b - b) * t,
    )
  }

  fun gamutMapped(): Oklab {
    if (isInSrgbGamut()) return this
    var low = 0f
    var high = chroma
    repeat(18) {
      val mid = (low + high) / 2f
      val candidate = fromOklch(l, mid, hueDegrees)
      if (candidate.isInSrgbGamut()) low = mid else high = mid
    }
    return fromOklch(l, low, hueDegrees)
  }

  fun toColor(): Color {
    val mapped = gamutMapped()
    val lRoot = mapped.l + 0.3963377774f * mapped.a + 0.2158037573f * mapped.b
    val mRoot = mapped.l - 0.1055613458f * mapped.a - 0.0638541728f * mapped.b
    val sRoot = mapped.l - 0.0894841775f * mapped.a - 1.2914855480f * mapped.b
    val l = lRoot.pow(3)
    val m = mRoot.pow(3)
    val s = sRoot.pow(3)
    val red = 4.0767416621f * l - 3.3077115913f * m + 0.2309699292f * s
    val green = -1.2684380046f * l + 2.6097574011f * m - 0.3413193965f * s
    val blue = -0.0041960863f * l - 0.7034186147f * m + 1.7076147010f * s
    return Color(
      red = linearToSrgb(red).coerceIn(0f, 1f),
      green = linearToSrgb(green).coerceIn(0f, 1f),
      blue = linearToSrgb(blue).coerceIn(0f, 1f),
      alpha = 1f,
    )
  }

  private fun isInSrgbGamut(): Boolean {
    val lRoot = l + 0.3963377774f * a + 0.2158037573f * b
    val mRoot = l - 0.1055613458f * a - 0.0638541728f * b
    val sRoot = l - 0.0894841775f * a - 1.2914855480f * b
    val lCube = lRoot.pow(3)
    val mCube = mRoot.pow(3)
    val sCube = sRoot.pow(3)
    val channels =
      floatArrayOf(
        4.0767416621f * lCube - 3.3077115913f * mCube + 0.2309699292f * sCube,
        -1.2684380046f * lCube + 2.6097574011f * mCube - 0.3413193965f * sCube,
        -0.0041960863f * lCube - 0.7034186147f * mCube + 1.7076147010f * sCube,
      )
    return channels.all { it in -0.0005f..1.0005f }
  }

  companion object {
    fun fromOklch(lightness: Float, chroma: Float, hueDegrees: Float): Oklab {
      val radians = hueDegrees * PI.toFloat() / 180f
      return Oklab(
        l = lightness,
        a = chroma * cos(radians),
        b = chroma * sin(radians),
      )
    }
  }
}

internal fun Color.toOklab(): Oklab {
  fun linear(channel: Float): Float =
    if (channel <= 0.04045f) channel / 12.92f
    else ((channel + 0.055f) / 1.055f).pow(2.4f)
  val red = linear(this.red)
  val green = linear(this.green)
  val blue = linear(this.blue)
  val l = 0.4122214708f * red + 0.5363325363f * green + 0.0514459929f * blue
  val m = 0.2119034982f * red + 0.6806995451f * green + 0.1073969566f * blue
  val s = 0.0883024619f * red + 0.2817188376f * green + 0.6299787005f * blue
  val lRoot = cubeRoot(l)
  val mRoot = cubeRoot(m)
  val sRoot = cubeRoot(s)
  return Oklab(
    l = 0.2104542553f * lRoot + 0.7936177850f * mRoot - 0.0040720468f * sRoot,
    a = 1.9779984951f * lRoot - 2.4285922050f * mRoot + 0.4505937099f * sRoot,
    b = 0.0259040371f * lRoot + 0.7827717662f * mRoot - 0.8086757660f * sRoot,
  )
}

private fun cubeRoot(value: Float): Float =
  if (value >= 0f) value.pow(1f / 3f) else -((-value).pow(1f / 3f))

private fun linearToSrgb(channel: Float): Float =
  if (channel <= 0.0031308f) 12.92f * channel
  else 1.055f * channel.coerceAtLeast(0f).pow(1f / 2.4f) - 0.055f
