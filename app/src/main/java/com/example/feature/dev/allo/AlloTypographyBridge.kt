package com.example.feature.dev.allo

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.ResourceFont
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.designsystem.DipeTypographyExtensions
import com.example.core.designsystem.JetBrainsMonoFontFamily
import com.example.core.designsystem.LibronFontFamily
import com.example.core.designsystem.LocalDipeTypography
import com.example.core.designsystem.buildAlloFontFamily
import com.example.core.designsystem.buildClassicEditorialTypographyBundle

@Immutable
data class AlloAxisSupportReport(
  val apiLevel: Int,
  val supportsVariableAxes: Boolean,
  val supportedAxesDescription: String,
  val fallbackExplanation: String,
)

object AlloVariableFontCapabilities {
  fun currentReport(sdkInt: Int = Build.VERSION.SDK_INT): AlloAxisSupportReport {
    val supports = sdkInt >= Build.VERSION_CODES.O
    return AlloAxisSupportReport(
      apiLevel = sdkInt,
      supportsVariableAxes = supports,
      supportedAxesDescription =
        if (supports) {
          "API $sdkInt · Eixos ativos via FontVariation nativo (wght 100–900, opsz 9–32, ROND 0–100)"
        } else {
          "API $sdkInt (Android 7.x) · Modo fallback sem eixos variáveis dinâmicos"
        },
      fallbackExplanation =
        if (supports) {
          "Em dispositivos Android 8.0+ (API 26+), wght, opsz e ROND são interpolados diretamente no rasterizador de fonte."
        } else {
          "O minSdk do projeto é 24. No Android 24–25, FontVariation não é avaliado nativamente: Allo renderiza no master padrão (wght=400, opsz=14, ROND=50) sem falhas."
        },
    )
  }

  /** Inspects actual FontVariation settings attached to a Compose FontFamily for validation. */
  @OptIn(ExperimentalTextApi::class)
  fun inspectAxisSettings(
    fontFamily: FontFamily,
    density: Density = Density(density = 1f, fontScale = 1f),
  ): Map<String, Float> {
    val listFamily = fontFamily as? FontListFontFamily ?: return emptyMap()
    val sampleFont = listFamily.fonts.filterIsInstance<ResourceFont>().firstOrNull() ?: return emptyMap()
    val result = linkedMapOf<String, Float>()
    sampleFont.variationSettings.settings.forEach { setting ->
      result[setting.axisName] = setting.toVariationValue(density)
    }
    return result
  }
}

/**
 * Builds an exact single-weight Allo [FontFamily] using real OpenType [FontVariation] axes.
 * Ideal for inspecting continuous `wght` values such as 350, 425, 540, or 675 without snapping to 100s.
 */
@OptIn(ExperimentalTextApi::class)
fun buildExactAlloFontFamily(
  weight: Int,
  opticalSize: Float,
  roundness: Float,
  sdkInt: Int = Build.VERSION.SDK_INT,
): FontFamily {
  val clampedWght = weight.coerceIn(AlloAxisConfig.MIN_WEIGHT, AlloAxisConfig.MAX_WEIGHT)
  val clampedOpsz = opticalSize.coerceIn(AlloAxisConfig.MIN_OPSZ, AlloAxisConfig.MAX_OPSZ)
  val clampedRond = roundness.coerceIn(AlloAxisConfig.MIN_ROND, AlloAxisConfig.MAX_ROND)
  val targetWeight = FontWeight(clampedWght)

  return if (sdkInt >= Build.VERSION_CODES.O) {
    FontFamily(
      Font(
        resId = R.font.allo_variable,
        weight = targetWeight,
        style = FontStyle.Normal,
        variationSettings =
          FontVariation.Settings(
            FontVariation.weight(clampedWght),
            FontVariation.opticalSizing(clampedOpsz.sp),
            FontVariation.Setting("ROND", clampedRond),
          ),
      )
    )
  } else {
    FontFamily(
      Font(
        resId = R.font.allo_variable,
        weight = targetWeight,
        style = FontStyle.Normal,
      )
    )
  }
}

/**
 * Builds a full 9-slot Allo [FontFamily] tuned for UI component evaluation.
 *
 * When [config.weight] == 400, delegates directly to the app's [buildAlloFontFamily].
 * When the user shifts the base `wght` slider away from 400 (e.g. to 460 or 320), each semantic
 * weight slot shifts proportionally while staying clamped to 100..900 so buttons (Medium/SemiBold)
 * keep clear visual hierarchy above body text (Normal).
 */
@OptIn(ExperimentalTextApi::class)
fun buildAlloUiRoleFontFamily(
  config: AlloAxisConfig,
  sdkInt: Int = Build.VERSION.SDK_INT,
): FontFamily {
  val normalized = config.normalized()
  if (normalized.weight == 400 && sdkInt == Build.VERSION.SDK_INT) {
    return buildAlloFontFamily(
      opticalSize = normalized.opticalSize,
      roundness = normalized.roundness,
    )
  }
  val delta = normalized.weight - 400
  val slots =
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
      slots.map { (slotWeight, baseValue) ->
        val effectiveWght = (baseValue + delta).coerceIn(100, 900)
        Font(
          resId = R.font.allo_variable,
          weight = slotWeight,
          style = FontStyle.Normal,
          variationSettings =
            FontVariation.Settings(
              FontVariation.weight(effectiveWght),
              FontVariation.opticalSizing(normalized.opticalSize.sp),
              FontVariation.Setting("ROND", normalized.roundness),
            ),
        )
      }
    )
  } else {
    FontFamily(
      slots.map { (slotWeight, _) ->
        Font(
          resId = R.font.allo_variable,
          weight = slotWeight,
          style = FontStyle.Normal,
        )
      }
    )
  }
}

/**
 * Constructs an experimental typography bundle replacing ONLY Inter's UI roles with Allo.
 * Libron (editorial display/reading) and JetBrains Mono (tabular metadata) remain strictly untouched.
 */
fun buildExperimentalAlloTypographyBundle(
  config: AlloAxisConfig,
): Pair<Typography, DipeTypographyExtensions> {
  val (classicMat, classicExt) = buildClassicEditorialTypographyBundle()
  val alloUiFamily = buildAlloUiRoleFontFamily(config)

  val experimentalMat =
    classicMat.copy(
      // Preserve Libron slots untouched:
      displayLarge = classicMat.displayLarge.copy(fontFamily = LibronFontFamily),
      displayMedium = classicMat.displayMedium.copy(fontFamily = LibronFontFamily),
      headlineLarge = classicMat.headlineLarge.copy(fontFamily = LibronFontFamily),
      headlineMedium = classicMat.headlineMedium.copy(fontFamily = LibronFontFamily),
      headlineSmall = classicMat.headlineSmall.copy(fontFamily = LibronFontFamily),
      titleLarge = classicMat.titleLarge.copy(fontFamily = LibronFontFamily),
      // Replace Inter UI slots with Allo (keeping nominal size/lineHeight/tracking/weight):
      titleMedium = classicMat.titleMedium.copy(fontFamily = alloUiFamily),
      titleSmall = classicMat.titleSmall.copy(fontFamily = alloUiFamily),
      bodyLarge = classicMat.bodyLarge.copy(fontFamily = alloUiFamily),
      bodyMedium = classicMat.bodyMedium.copy(fontFamily = alloUiFamily),
      bodySmall = classicMat.bodySmall.copy(fontFamily = alloUiFamily),
      labelLarge = classicMat.labelLarge.copy(fontFamily = alloUiFamily),
      labelMedium = classicMat.labelMedium.copy(fontFamily = alloUiFamily),
      // Preserve JetBrains Mono slot untouched:
      labelSmall = classicMat.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
    )

  val experimentalExt =
    classicExt.copy(
      displayFontFamily = LibronFontFamily,
      bodyFontFamily = alloUiFamily,
      navBarLabel = classicExt.navBarLabel.copy(fontFamily = alloUiFamily),
      navBarLabelActive = classicExt.navBarLabelActive.copy(fontFamily = alloUiFamily),
      uiTitle = classicExt.uiTitle.copy(fontFamily = alloUiFamily),
      uiBody = classicExt.uiBody.copy(fontFamily = alloUiFamily),
      uiBodySmall = classicExt.uiBodySmall.copy(fontFamily = alloUiFamily),
      uiLabel = classicExt.uiLabel.copy(fontFamily = alloUiFamily),
      uiLabelMedium = classicExt.uiLabelMedium.copy(fontFamily = alloUiFamily),
      metricRowValue = classicExt.metricRowValue.copy(fontFamily = alloUiFamily),
      // All Libron and JetBrains Mono extensions stay untouched:
      editorialMasthead = classicExt.editorialMasthead,
      bookCardTitle = classicExt.bookCardTitle,
      bookListTitle = classicExt.bookListTitle,
      bookAuthor = classicExt.bookAuthor,
      monoMetadata = classicExt.monoMetadata,
      monoMetadataCompact = classicExt.monoMetadataCompact,
      progressHeroNumber = classicExt.progressHeroNumber,
      metricHeroNumber = classicExt.metricHeroNumber,
      editorialKicker = classicExt.editorialKicker,
      bookCoverTitle = classicExt.bookCoverTitle,
      bookCoverMonogram = classicExt.bookCoverMonogram,
      bookCoverAuthor = classicExt.bookCoverAuthor,
      bookSpineTitle = classicExt.bookSpineTitle,
      editorial = classicExt.editorial,
    )

  return experimentalMat to experimentalExt
}

/**
 * Provides either the production Classic Editorial bundle (Mode A) or the experimental
 * Allo-in-place-of-Inter bundle (Mode B) strictly within this Dev Lab subtree.
 */
@Composable
fun ProvideClassicEditorialOrAllo(
  useAllo: Boolean,
  config: AlloAxisConfig,
  content: @Composable () -> Unit,
) {
  val normalized = remember(config) { config.normalized() }
  val (typography, extensions) =
    remember(useAllo, normalized) {
      if (useAllo) {
        buildExperimentalAlloTypographyBundle(normalized)
      } else {
        buildClassicEditorialTypographyBundle()
      }
    }

  CompositionLocalProvider(LocalDipeTypography provides extensions) {
    MaterialTheme(
      colorScheme = MaterialTheme.colorScheme,
      typography = typography,
      shapes = MaterialTheme.shapes,
      content = content,
    )
  }
}
