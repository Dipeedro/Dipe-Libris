package com.example.core.designsystem.components

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Output of adaptive silk ribbon bookmark color resolution for caching and deterministic testing.
 */
@Immutable
internal data class RibbonPaletteResolution(
  val ribbonColor: Color,
  val adaptiveWeight: Float,
  val usedFullFallback: Boolean,
  val referenceOklch: OklchColor,
  val targetOklch: OklchColor,
  val contrastRatio: Float,
)

/**
 * Pure, testable OKLCH editorial palette resolver for the typographic cover's silk ribbon bookmark.
 *
 * Reuses [BookStage3dHeadbandPalette]'s Oklab/OKLCH conversion utilities while resolving an
 * independent split-complementary silk hue so the ribbon belongs to the same chromatic family as
 * the woven headband without duplicating its exact color.
 */
internal object BookStage3dRibbonPalette {

  internal const val MIN_RIBBON_LIGHTNESS = 0.22f
  internal const val MAX_RIBBON_LIGHTNESS = 0.78f
  internal const val MIN_RIBBON_CHROMA = 0.068f
  internal const val MAX_RIBBON_CHROMA = 0.140f
  internal const val MIN_CONTRAST_RATIO = 2.2f

  // Restrained editorial silk fallbacks used for neutral, low-confidence, or ambiguous covers.
  fun fallbackRibbon(themeTone: BookStageThemeTone): Color =
    when (themeTone) {
      BookStageThemeTone.PAPER -> Color(0xFF9E3F35)
      BookStageThemeTone.SEPIA -> Color(0xFF8F3D2F)
      BookStageThemeTone.INK -> Color(0xFFAA4E43)
    }

  private fun darkClothRibbonLightnessRange(
    themeTone: BookStageThemeTone,
  ): ClosedFloatingPointRange<Float> =
    when (themeTone) {
      BookStageThemeTone.PAPER -> 0.50f..0.62f
      BookStageThemeTone.SEPIA -> 0.48f..0.59f
      BookStageThemeTone.INK -> 0.53f..0.65f
    }

  private fun lightClothRibbonLightnessRange(
    themeTone: BookStageThemeTone,
  ): ClosedFloatingPointRange<Float> =
    when (themeTone) {
      BookStageThemeTone.PAPER -> 0.36f..0.48f
      BookStageThemeTone.SEPIA -> 0.35f..0.46f
      BookStageThemeTone.INK -> 0.40f..0.52f
    }

  fun resolve(
    referenceColor: Color,
    groundConfidence: Float,
    themeTone: BookStageThemeTone,
    enableAdaptive: Boolean = true,
  ): RibbonPaletteResolution {
    val fallback = fallbackRibbon(themeTone)
    val refOklch = BookStage3dHeadbandPalette.srgbToOklch(referenceColor)

    if (!enableAdaptive) {
      return RibbonPaletteResolution(
        ribbonColor = fallback,
        adaptiveWeight = 0f,
        usedFullFallback = true,
        referenceOklch = refOklch,
        targetOklch = BookStage3dHeadbandPalette.srgbToOklch(fallback),
        contrastRatio = wcagContrastRatio(fallback, referenceColor),
      )
    }

    val safeConfidence = groundConfidence.coerceIn(0f, 1f)
    // Dark dyed bookcloth (e.g., forest linen, deep slate) carries strong perceptual hue even at
    // low absolute OKLCH chroma, whereas warm parchment/stone creams stay low relative to lightness.
    val relChroma = if (refOklch.l > 0.12f) refOklch.c / refOklch.l else refOklch.c
    val absChromaPresence = smoothstep01(0.025f, 0.060f, refOklch.c)
    val darkClothChromaPresence =
      smoothstep01(0.042f, 0.064f, relChroma) * smoothstep01(0.012f, 0.020f, refOklch.c)
    val chromaPresence = max(absChromaPresence, darkClothChromaPresence)
    val confidenceWeight = smoothstep01(0.32f, 0.78f, safeConfidence)
    val adaptiveWeight = (confidenceWeight * chromaPresence).coerceIn(0f, 1f)

    if (adaptiveWeight <= 0.001f) {
      return RibbonPaletteResolution(
        ribbonColor = fallback,
        adaptiveWeight = 0f,
        usedFullFallback = true,
        referenceOklch = refOklch,
        targetOklch = BookStage3dHeadbandPalette.srgbToOklch(fallback),
        contrastRatio = wcagContrastRatio(fallback, referenceColor),
      )
    }

    val headbandHue =
      BookStage3dHeadbandPalette.resolve(
        groundColor = referenceColor,
        groundConfidence = safeConfidence,
        themeTone = themeTone,
      ).targetOklch.hDeg
    val silkHue = deriveSilkRibbonHue(referenceHueDeg = refOklch.hDeg, headbandHueDeg = headbandHue)
    val targetL = resolveTargetLightness(refOklch.l, themeTone)

    val hueChromaCap = editorialChromaCapForSilkHue(silkHue)
    val refScale = ((refOklch.c - 0.03f) / 0.16f).coerceIn(0f, 1f)
    val rawC = 0.078f + refScale * 0.056f
    val themeChromaScale =
      when (themeTone) {
        BookStageThemeTone.PAPER -> 1.00f
        BookStageThemeTone.SEPIA -> 0.90f
        BookStageThemeTone.INK -> 0.94f
      }
    val targetC = (rawC * themeChromaScale).coerceIn(MIN_RIBBON_CHROMA, min(MAX_RIBBON_CHROMA, hueChromaCap))
    val targetOklch = OklchColor(l = targetL, c = targetC, hDeg = silkHue)
    val pureSilk = BookStage3dHeadbandPalette.oklchToSrgb(targetOklch)

    val themeHarmonized = harmonizeForTheme(pureSilk, themeTone)
    val blended =
      if (adaptiveWeight >= 0.999f) {
        themeHarmonized
      } else {
        BookStage3dHeadbandPalette.lerpOklab(fallback, themeHarmonized, adaptiveWeight)
      }

    val ensured =
      ensureRibbonContrast(
        candidate = blended,
        referenceColor = referenceColor,
        referenceLightness = refOklch.l,
        hueDeg = silkHue,
        chroma = targetC,
        themeTone = themeTone,
      )
    val finalOklch = BookStage3dHeadbandPalette.srgbToOklch(ensured)

    return RibbonPaletteResolution(
      ribbonColor = ensured,
      adaptiveWeight = adaptiveWeight,
      usedFullFallback = false,
      referenceOklch = refOklch,
      targetOklch = finalOklch,
      contrastRatio = wcagContrastRatio(ensured, referenceColor),
    )
  }

  /**
   * Derives a split-complementary silk hue offset from the headband's softened complement so both
   * elements share an editorial family while remaining visibly distinct.
   */
  internal fun deriveSilkRibbonHue(
    referenceHueDeg: Float,
    headbandHueDeg: Float,
  ): Float {
    val normRef = BookStage3dHeadbandPalette.normalizeHue(referenceHueDeg)
    val normHeadband = BookStage3dHeadbandPalette.normalizeHue(headbandHueDeg)
    val candPlus = softenSilkHue(BookStage3dHeadbandPalette.normalizeHue(normHeadband + 26f))
    val candMinus = softenSilkHue(BookStage3dHeadbandPalette.normalizeHue(normHeadband - 26f))

    fun score(hue: Float): Float {
      val distRef = BookStage3dHeadbandPalette.hueDistanceDeg(hue, normRef)
      val distHeadband = BookStage3dHeadbandPalette.hueDistanceDeg(hue, normHeadband)
      val acidPenalty =
        when {
          hue in 104f..136f -> 35f
          hue in 318f..348f -> 28f
          hue in 190f..212f -> 18f
          else -> 0f
        }
      return distRef * 0.45f + distHeadband * 0.90f - acidPenalty
    }

    return if (score(candPlus) >= score(candMinus)) candPlus else candMinus
  }

  private fun softenSilkHue(hueDeg: Float): Float {
    val h = BookStage3dHeadbandPalette.normalizeHue(hueDeg)
    return when {
      // Shift acid yellow-green toward antique brass / old gold silk.
      h in 104f..136f -> {
        val t = (h - 104f) / 32f
        BookStage3dHeadbandPalette.normalizeHue(92f + t * 14f)
      }
      // Shift hot magenta-pink toward classic garnet / deep burgundy silk.
      h in 318f..348f -> {
        val t = (h - 318f) / 30f
        BookStage3dHeadbandPalette.normalizeHue(348f + t * 18f)
      }
      // Soften electric cyan slightly toward deep slate-teal / peacock blue.
      h in 188f..216f -> {
        val t = (h - 188f) / 28f
        BookStage3dHeadbandPalette.normalizeHue(214f + t * 14f)
      }
      else -> h
    }
  }

  private fun editorialChromaCapForSilkHue(hueDeg: Float): Float {
    val h = BookStage3dHeadbandPalette.normalizeHue(hueDeg)
    return when {
      h in 80f..145f -> 0.105f // antique brass / moss silk
      h in 180f..235f -> 0.092f // deep peacock / slate-teal silk
      h in 235f..265f -> 0.105f // muted slate-cobalt / denim silk
      h in 310f..358f || h in 0f..20f -> 0.125f // garnet / oxblood silk
      else -> MAX_RIBBON_CHROMA
    }
  }

  private fun resolveTargetLightness(
    referenceLightness: Float,
    themeTone: BookStageThemeTone,
  ): Float =
    when {
      referenceLightness < 0.44f -> {
        val range = darkClothRibbonLightnessRange(themeTone)
        val t = ((0.44f - referenceLightness) / 0.30f).coerceIn(0f, 1f)
        (range.start + (range.endInclusive - range.start) * (0.45f + 0.35f * t))
          .coerceIn(range.start, range.endInclusive)
      }
      referenceLightness > 0.68f -> {
        val range = lightClothRibbonLightnessRange(themeTone)
        val t = ((referenceLightness - 0.68f) / 0.28f).coerceIn(0f, 1f)
        (range.endInclusive - (range.endInclusive - range.start) * (0.40f + 0.40f * t))
          .coerceIn(range.start, range.endInclusive)
      }
      else -> {
        // Mid-tone cloth: lean lighter on darker half, deeper on brighter half for editorial clarity.
        if (referenceLightness < 0.56f) {
          when (themeTone) {
            BookStageThemeTone.PAPER -> 0.61f
            BookStageThemeTone.SEPIA -> 0.58f
            BookStageThemeTone.INK -> 0.62f
          }
        } else {
          when (themeTone) {
            BookStageThemeTone.PAPER -> 0.34f
            BookStageThemeTone.SEPIA -> 0.33f
            BookStageThemeTone.INK -> 0.38f
          }
        }
      }
    }

  private fun harmonizeForTheme(
    color: Color,
    themeTone: BookStageThemeTone,
  ): Color =
    when (themeTone) {
      BookStageThemeTone.PAPER -> color
      BookStageThemeTone.SEPIA -> lerp(color, Color(0xFF7A5B3E), 0.11f)
      BookStageThemeTone.INK -> lerp(color, Color(0xFFD8D0C2), 0.06f)
    }

  private fun ensureRibbonContrast(
    candidate: Color,
    referenceColor: Color,
    referenceLightness: Float,
    hueDeg: Float,
    chroma: Float,
    themeTone: BookStageThemeTone,
  ): Color {
    val initialContrast = wcagContrastRatio(candidate, referenceColor)
    if (initialContrast >= MIN_CONTRAST_RATIO) return candidate

    val candL = BookStage3dHeadbandPalette.srgbToOklch(candidate).l
    val direction = if (referenceLightness < 0.56f) 1f else -1f
    val altDirection = -direction

    var bestColor = candidate
    var bestContrast = initialContrast

    fun search(dir: Float) {
      for (step in 1..10) {
        val nextL = (candL + dir * step * 0.038f).coerceIn(MIN_RIBBON_LIGHTNESS, MAX_RIBBON_LIGHTNESS)
        val probe =
          harmonizeForTheme(
            BookStage3dHeadbandPalette.oklchToSrgb(
              OklchColor(l = nextL, c = min(chroma, editorialChromaCapForSilkHue(hueDeg)), hDeg = hueDeg),
            ),
            themeTone,
          )
        val cr = wcagContrastRatio(probe, referenceColor)
        if (cr > bestContrast) {
          bestContrast = cr
          bestColor = probe
        }
        if (cr >= MIN_CONTRAST_RATIO) return
      }
    }

    search(direction)
    if (bestContrast < MIN_CONTRAST_RATIO) {
      search(altDirection)
    }
    return bestColor
  }

  internal fun wcagContrastRatio(a: Color, b: Color): Float {
    val la = a.luminance().coerceIn(0f, 1f)
    val lb = b.luminance().coerceIn(0f, 1f)
    val lighter = max(la, lb)
    val darker = min(la, lb)
    return (lighter + 0.05f) / (darker + 0.05f)
  }

  private fun smoothstep01(edge0: Float, edge1: Float, x: Float): Float {
    val span = max(edge1 - edge0, 1e-5f)
    val t = ((x - edge0) / span).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
  }
}
