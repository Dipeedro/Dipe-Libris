package com.example.core.designsystem

import android.os.Build
import androidx.annotation.FontRes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R

@OptIn(ExperimentalTextApi::class)
private fun buildEditorialFontFamily(@FontRes resId: Int): FontFamily =
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
    FontFamily(
      Font(
        resId = resId,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400)),
      ),
      Font(
        resId = resId,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500)),
      ),
      Font(
        resId = resId,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600)),
      ),
    )
  } else {
    FontFamily(
      Font(resId = resId, weight = FontWeight.Normal),
      Font(resId = resId, weight = FontWeight.Medium),
      Font(resId = resId, weight = FontWeight.SemiBold),
    )
  }

// Lora stays registered solely for BookBackArtwork's MINIMAL_QUIET colophon style.
val LoraFontFamily = buildEditorialFontFamily(R.font.lora)
// Inter stays registered solely for Dev Lab A/B comparison baselines (TypographyLab & AlloTypographyLab).
val InterFontFamily = buildEditorialFontFamily(R.font.inter)
// JetBrains Mono stays registered solely for DEBUG Dev Lab comparisons (TypographyLab & AlloTypographyLab).
val JetBrainsMonoFontFamily = buildEditorialFontFamily(R.font.jetbrains_mono)

/**
 * Static font family for Libron (v0.32, SIL OFL-1.1, Reserved Font Name "Libron").
 *
 * Maps strictly the four official static TrueType files without variable axes or synthetic
 * intermediate weights:
 * - 400 / Normal -> libron_regular.ttf
 * - 400 / Italic -> libron_italic.ttf
 * - 700 / Normal -> libron_bold.ttf
 * - 700 / Italic -> libron_bold_italic.ttf
 *
 * Compose FontMatcher fallback for unmapped weights: requests for FontWeight.Medium (500)
 * resolve to Regular (400), and FontWeight.SemiBold (600) resolve to Bold (700). Callers should
 * explicitly use FontWeight.Normal or FontWeight.Bold.
 */
val LibronFontFamily =
  FontFamily(
    Font(resId = R.font.libron_regular, weight = FontWeight.Normal, style = FontStyle.Normal),
    Font(resId = R.font.libron_italic, weight = FontWeight.Normal, style = FontStyle.Italic),
    Font(resId = R.font.libron_bold, weight = FontWeight.Bold, style = FontStyle.Normal),
    Font(resId = R.font.libron_bold_italic, weight = FontWeight.Bold, style = FontStyle.Italic),
  )

const val ALLO_PRODUCTION_BASE_WEIGHT = 460
const val ALLO_PRODUCTION_OPTICAL_SIZE = 14f
const val ALLO_PRODUCTION_ROUNDNESS = 85f

/**
 * Allo variable font family (v1.2.4, SIL OFL-1.1, https://github.com/joshpuckett/allo).
 *
 * Axes supported by allo_variable.ttf:
 * - `wght`: 100..900 (production baseline 460 -> delta +60 across weight slots:
 *   body/author Normal = 460, Medium buttons/labels/nav = 560, SemiBold titles/active nav = 660)
 * - `opsz`: 9..32 (production baseline 14)
 * - `ROND`: 0..100 (production baseline 85)
 *
 * On API 24–25 (< Build.VERSION_CODES.O), Android does not evaluate OpenType variable axes so the
 * font renders using its built-in default master (wght=400, opsz=14, ROND=50) cleanly without failing.
 */
@OptIn(ExperimentalTextApi::class)
fun buildAlloFontFamily(
  baseWeight: Int = ALLO_PRODUCTION_BASE_WEIGHT,
  opticalSize: Float = ALLO_PRODUCTION_OPTICAL_SIZE,
  roundness: Float = ALLO_PRODUCTION_ROUNDNESS,
  sdkInt: Int = Build.VERSION.SDK_INT,
): FontFamily {
  val clampedBase = baseWeight.coerceIn(100, 900)
  val delta = clampedBase - 400
  val clampedOpsz = opticalSize.coerceIn(9f, 32f)
  val clampedRond = roundness.coerceIn(0f, 100f)
  val weights =
    listOf(
      FontWeight.Thin to 100,
      FontWeight.ExtraLight to 200,
      FontWeight.Light to 300,
      FontWeight.Normal to 400,
      FontWeight.Medium to 500,
      FontWeight.SemiBold to 600,
      FontWeight.Bold to 700,
      FontWeight.ExtraBold to 800,
      FontWeight.Black to 900,
    )
  return if (sdkInt >= Build.VERSION_CODES.O) {
    FontFamily(
      weights.map { (fontWeight, baseSlotWeight) ->
        val effectiveWght = (baseSlotWeight + delta).coerceIn(100, 900)
        Font(
          resId = R.font.allo_variable,
          weight = fontWeight,
          style = FontStyle.Normal,
          variationSettings =
            FontVariation.Settings(
              FontVariation.weight(effectiveWght),
              FontVariation.opticalSizing(clampedOpsz.sp),
              FontVariation.Setting("ROND", clampedRond),
            ),
        )
      }
    )
  } else {
    FontFamily(
      weights.map { (fontWeight, _) ->
        Font(
          resId = R.font.allo_variable,
          weight = fontWeight,
          style = FontStyle.Normal,
        )
      }
    )
  }
}

val AlloFontFamily: FontFamily = buildAlloFontFamily()

/**
 * Isolated editorial reading styles powered by Libron for the Book Detail and literary prose
 * surfaces, tuned for Portuguese diacritics and sustained reading cadence.
 *
 * Note: Initial typographic baseline metrics established in Block A1; visual tuning and hierarchy
 * validation will take place in Block A2.
 */
@Immutable
data class DipeEditorialReadingStyles(
  val workTitle: TextStyle,
  val workSubtitle: TextStyle,
  val sectionHeading: TextStyle,
  val synopsisBody: TextStyle,
  val quoteExcerpt: TextStyle,
  val reflectionBody: TextStyle,
)

val DefaultEditorialReadingStyles =
  DipeEditorialReadingStyles(
    workTitle =
      TextStyle(
        fontFamily = LibronFontFamily,
        fontWeight = FontWeight.Normal,
        fontStyle = FontStyle.Normal,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.35).sp,
      ),
    workSubtitle =
      TextStyle(
        fontFamily = LibronFontFamily,
        fontWeight = FontWeight.Normal,
        fontStyle = FontStyle.Italic,
        fontSize = 17.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.sp,
      ),
    sectionHeading =
      TextStyle(
        fontFamily = LibronFontFamily,
        fontWeight = FontWeight.Bold,
        fontStyle = FontStyle.Normal,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.1).sp,
      ),
    synopsisBody =
      TextStyle(
        fontFamily = LibronFontFamily,
        fontWeight = FontWeight.Normal,
        fontStyle = FontStyle.Normal,
        fontSize = 16.sp,
        lineHeight = 26.sp,
        letterSpacing = 0.05.sp,
      ),
    quoteExcerpt =
      TextStyle(
        fontFamily = LibronFontFamily,
        fontWeight = FontWeight.Normal,
        fontStyle = FontStyle.Italic,
        fontSize = 17.sp,
        lineHeight = 27.sp,
        letterSpacing = 0.05.sp,
      ),
    reflectionBody =
      TextStyle(
        fontFamily = LibronFontFamily,
        fontWeight = FontWeight.Normal,
        fontStyle = FontStyle.Normal,
        fontSize = 15.5.sp,
        lineHeight = 25.sp,
        letterSpacing = 0.05.sp,
      ),
  )

@Immutable
data class DipeTypographyExtensions(
  val displayFontFamily: FontFamily,
  val bodyFontFamily: FontFamily,
  val editorialMasthead: TextStyle,
  val navBarLabel: TextStyle,
  val navBarLabelActive: TextStyle,
  val uiTitle: TextStyle,
  val uiBody: TextStyle,
  val uiBodySmall: TextStyle,
  val uiLabel: TextStyle,
  val uiLabelMedium: TextStyle,
  val bookCardTitle: TextStyle,
  val bookListTitle: TextStyle,
  val bookAuthor: TextStyle,
  val monoMetadata: TextStyle,
  val monoMetadataCompact: TextStyle,
  val progressHeroNumber: TextStyle,
  val metricHeroNumber: TextStyle,
  val metricRowValue: TextStyle,
  val editorialKicker: TextStyle,
  val bookCoverTitle: TextStyle,
  val bookCoverMonogram: TextStyle,
  val bookCoverAuthor: TextStyle,
  val bookSpineTitle: TextStyle,
  val editorial: DipeEditorialReadingStyles = DefaultEditorialReadingStyles,
)

val LocalDipeTypography =
  staticCompositionLocalOf {
    buildClassicEditorialTypographyBundle().second
  }

/**
 * Single permanent Classic Editorial typographic identity of Dipe Libris:
 * Libron (editorial display & prose) + Allo Config B (functional UI, authors, numbers & metadata).
 */
fun buildClassicEditorialTypographyBundle(): Pair<Typography, DipeTypographyExtensions> {
  val displayFamily = LibronFontFamily
  val bodyFamily = AlloFontFamily

  val typography =
    Typography(
      displayLarge =
        TextStyle(
          fontFamily = displayFamily,
          fontWeight = FontWeight.Normal,
          fontSize = 34.sp,
          lineHeight = 40.sp,
          letterSpacing = (-0.45).sp,
        ),
      displayMedium =
        TextStyle(
          fontFamily = displayFamily,
          fontWeight = FontWeight.Normal,
          fontSize = 26.sp,
          lineHeight = 32.sp,
          letterSpacing = (-0.25).sp,
        ),
      headlineLarge =
        TextStyle(
          fontFamily = displayFamily,
          fontWeight = FontWeight.Normal,
          fontSize = 24.sp,
          lineHeight = 30.sp,
          letterSpacing = (-0.2).sp,
        ),
      headlineMedium =
        TextStyle(
          fontFamily = displayFamily,
          fontWeight = FontWeight.Normal,
          fontSize = 20.sp,
          lineHeight = 26.sp,
          letterSpacing = (-0.1).sp,
        ),
      headlineSmall =
        TextStyle(
          fontFamily = displayFamily,
          fontWeight = FontWeight.Normal,
          fontSize = 18.sp,
          lineHeight = 24.sp,
          letterSpacing = 0.sp,
        ),
      titleLarge =
        TextStyle(
          fontFamily = displayFamily,
          fontWeight = FontWeight.Normal,
          fontSize = 17.sp,
          lineHeight = 23.sp,
          letterSpacing = 0.sp,
        ),
      titleMedium =
        TextStyle(
          fontFamily = bodyFamily,
          fontWeight = FontWeight.Medium,
          fontSize = 15.5.sp,
          lineHeight = 21.sp,
          letterSpacing = 0.sp,
        ),
      titleSmall =
        TextStyle(
          fontFamily = bodyFamily,
          fontWeight = FontWeight.Medium,
          fontSize = 13.5.sp,
          lineHeight = 18.sp,
          letterSpacing = 0.05.sp,
        ),
      bodyLarge =
        TextStyle(
          fontFamily = bodyFamily,
          fontWeight = FontWeight.Normal,
          fontSize = 15.5.sp,
          lineHeight = 25.sp,
          letterSpacing = 0.1.sp,
        ),
      bodyMedium =
        TextStyle(
          fontFamily = bodyFamily,
          fontWeight = FontWeight.Normal,
          fontSize = 14.sp,
          lineHeight = 21.sp,
          letterSpacing = 0.1.sp,
        ),
      bodySmall =
        TextStyle(
          fontFamily = bodyFamily,
          fontWeight = FontWeight.Normal,
          fontSize = 12.5.sp,
          lineHeight = 18.sp,
          letterSpacing = 0.15.sp,
        ),
      labelLarge =
        TextStyle(
          fontFamily = bodyFamily,
          fontWeight = FontWeight.Medium,
          fontSize = 13.sp,
          lineHeight = 18.sp,
          letterSpacing = 0.15.sp,
        ),
      labelMedium =
        TextStyle(
          fontFamily = bodyFamily,
          fontWeight = FontWeight.Medium,
          fontSize = 11.5.sp,
          lineHeight = 16.sp,
          letterSpacing = 0.2.sp,
        ),
      labelSmall =
        TextStyle(
          fontFamily = bodyFamily,
          fontWeight = FontWeight.Normal,
          fontSize = 10.sp,
          lineHeight = 14.sp,
          letterSpacing = 0.6.sp,
          fontFeatureSettings = "tnum",
        ),
    )

  val editorialKicker =
    TextStyle(
      fontFamily = bodyFamily,
      fontWeight = FontWeight.Medium,
      fontSize = 10.5.sp,
      lineHeight = 14.sp,
      letterSpacing = 1.3.sp,
    )

  val bookCoverTitle =
    TextStyle(
      fontFamily = displayFamily,
      fontWeight = FontWeight.Normal,
      fontSize = 16.sp,
      lineHeight = 20.sp,
      letterSpacing = (-0.1).sp,
    )

  val extensions =
    DipeTypographyExtensions(
      displayFontFamily = displayFamily,
      bodyFontFamily = bodyFamily,
      editorialMasthead =
        TextStyle(
          fontFamily = displayFamily,
          fontWeight = FontWeight.Normal,
          fontSize = 34.sp,
          lineHeight = 40.sp,
          letterSpacing = (-0.45).sp,
        ),
      navBarLabel =
        TextStyle(
          fontFamily = bodyFamily,
          fontWeight = FontWeight.Medium,
          fontSize = 12.sp,
          lineHeight = 16.sp,
          letterSpacing = 0.sp,
        ),
      navBarLabelActive =
        TextStyle(
          fontFamily = bodyFamily,
          fontWeight = FontWeight.SemiBold,
          fontSize = 12.sp,
          lineHeight = 16.sp,
          letterSpacing = 0.sp,
        ),
      uiTitle =
        TextStyle(
          fontFamily = bodyFamily,
          fontWeight = FontWeight.SemiBold,
          fontSize = 16.sp,
          lineHeight = 22.sp,
          letterSpacing = 0.sp,
        ),
      uiBody =
        TextStyle(
          fontFamily = bodyFamily,
          fontWeight = FontWeight.Normal,
          fontSize = 14.sp,
          lineHeight = 21.sp,
          letterSpacing = 0.1.sp,
        ),
      uiBodySmall =
        TextStyle(
          fontFamily = bodyFamily,
          fontWeight = FontWeight.Normal,
          fontSize = 12.5.sp,
          lineHeight = 18.sp,
          letterSpacing = 0.15.sp,
        ),
      uiLabel =
        TextStyle(
          fontFamily = bodyFamily,
          fontWeight = FontWeight.Medium,
          fontSize = 13.sp,
          lineHeight = 18.sp,
          letterSpacing = 0.15.sp,
        ),
      uiLabelMedium =
        TextStyle(
          fontFamily = bodyFamily,
          fontWeight = FontWeight.Medium,
          fontSize = 11.5.sp,
          lineHeight = 16.sp,
          letterSpacing = 0.2.sp,
        ),
      bookCardTitle =
        TextStyle(
          fontFamily = displayFamily,
          fontWeight = FontWeight.Normal,
          fontSize = 16.sp,
          lineHeight = 21.sp,
          letterSpacing = (-0.05).sp,
        ),
      bookListTitle =
        TextStyle(
          fontFamily = displayFamily,
          fontWeight = FontWeight.Normal,
          fontSize = 17.sp,
          lineHeight = 22.sp,
          letterSpacing = (-0.05).sp,
        ),
      bookAuthor =
        TextStyle(
          fontFamily = bodyFamily,
          fontWeight = FontWeight.Normal,
          fontStyle = FontStyle.Normal,
          fontSize = 13.5.sp,
          lineHeight = 18.sp,
          letterSpacing = 0.1.sp,
        ),
      monoMetadata =
        TextStyle(
          fontFamily = bodyFamily,
          fontWeight = FontWeight.Normal,
          fontSize = 12.5.sp,
          lineHeight = 17.sp,
          letterSpacing = 0.2.sp,
          fontFeatureSettings = "tnum",
        ),
      monoMetadataCompact =
        TextStyle(
          fontFamily = bodyFamily,
          fontWeight = FontWeight.Normal,
          fontSize = 11.sp,
          lineHeight = 15.sp,
          letterSpacing = 0.2.sp,
          fontFeatureSettings = "tnum",
        ),
      progressHeroNumber =
        TextStyle(
          fontFamily = displayFamily,
          fontWeight = FontWeight.Normal,
          fontSize = 44.sp,
          lineHeight = 48.sp,
          letterSpacing = (-0.5).sp,
          fontFeatureSettings = "tnum",
        ),
      metricHeroNumber =
        TextStyle(
          fontFamily = displayFamily,
          fontWeight = FontWeight.Normal,
          fontSize = 36.sp,
          lineHeight = 40.sp,
          letterSpacing = (-0.4).sp,
          fontFeatureSettings = "tnum",
        ),
      metricRowValue =
        TextStyle(
          fontFamily = bodyFamily,
          fontWeight = FontWeight.Medium,
          fontSize = 14.sp,
          lineHeight = 18.sp,
          letterSpacing = 0.05.sp,
          fontFeatureSettings = "tnum",
        ),
      editorialKicker = editorialKicker,
      bookCoverTitle = bookCoverTitle,
      bookCoverMonogram =
        TextStyle(
          fontFamily = displayFamily,
          fontWeight = FontWeight.Bold,
          fontSize = 16.sp,
          lineHeight = 20.sp,
          letterSpacing = 0.5.sp,
        ),
      bookCoverAuthor = editorialKicker.copy(fontSize = 9.5.sp, letterSpacing = 1.0.sp),
      bookSpineTitle =
        TextStyle(
          fontFamily = displayFamily,
          fontWeight = FontWeight.Normal,
          fontSize = 12.sp,
          lineHeight = 15.sp,
          letterSpacing = 0.2.sp,
        ),
      editorial = DefaultEditorialReadingStyles,
    )

  return typography to extensions
}
