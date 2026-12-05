package com.example.feature.dev

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.InterFontFamily
import com.example.core.designsystem.LibronFontFamily
import com.example.core.designsystem.LocalDipeTypography
import com.example.core.designsystem.WindowWidthClass
import com.example.core.designsystem.components.EditorialSubscreenTopBar
import com.example.core.designsystem.components.HairlineDivider
import com.example.core.model.AppThemeMode
import com.example.core.model.TypographyPreset

/**
 * Larguras de coluna editorial testáveis dentro do laboratório em telas amplas (sem alterar
 * o layout de produção). Em telas estreitas, a largura se ajusta naturalmente ao container.
 */
enum class LabMeasureSimulation(val label: String, val maxWidthDp: Dp?) {
  DEVICE_NATURAL("Natural do dispositivo", null),
  COMPACT_PHONE("360dp (comp.)", 360.dp),
  LARGE_PHONE("412dp (amplo)", 412.dp),
  TABLET_PORTRAIT("680dp (tablet)", 680.dp),
}

@Composable
fun TypographyLabScreen(
  initialThemeMode: AppThemeMode = AppThemeMode.PAPER,
  activePreset: TypographyPreset = TypographyPreset.CLASSIC_EDITORIAL,
  onNavigateBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var selectedThemeMode by rememberSaveable { mutableStateOf(initialThemeMode) }
  var selectedMeasure by rememberSaveable { mutableStateOf(LabMeasureSimulation.DEVICE_NATURAL) }
  val isSystemDark = isSystemInDarkTheme()

  // Usa o sistema real de temas do Dipe Libris isolado nesta tela de validação
  DipeLibrisTheme(
    themeMode = selectedThemeMode,
    typographyPreset = activePreset,
  ) {
    Surface(
      modifier = modifier.fillMaxSize().testTag("typography_lab_root"),
      color = DipeTheme.colors.canvas,
    ) {
      BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val availableWidth = maxWidth
        val effectiveWidth =
          selectedMeasure.maxWidthDp?.let { minOf(availableWidth, it) } ?: availableWidth
        val widthClass = WindowWidthClass.fromWidth(effectiveWidth)
        val horizontalPadding = DipeSpacing.horizontalMargin(widthClass)
        val listState = rememberLazyListState()
        val columnCap =
          when (selectedMeasure) {
            LabMeasureSimulation.DEVICE_NATURAL ->
              if (widthClass == WindowWidthClass.EXPANDED) 980.dp else 820.dp
            else -> selectedMeasure.maxWidthDp ?: 820.dp
          }

        LazyColumn(
          state = listState,
          modifier =
            Modifier.widthIn(max = columnCap).fillMaxSize().testTag("typography_lab_list"),
          contentPadding =
            PaddingValues(
              start = horizontalPadding,
              end = horizontalPadding,
              top = DipeSpacing.md,
              bottom = DipeSpacing.xxl,
            ),
          verticalArrangement = Arrangement.spacedBy(DipeSpacing.xl),
        ) {
          item(key = "lab_header", contentType = "header") {
            LabHeaderAndControls(
              selectedThemeMode = selectedThemeMode,
              isSystemDark = isSystemDark,
              selectedMeasure = selectedMeasure,
              availableWidth = availableWidth,
              effectiveWidthClass = widthClass,
              onSelectTheme = { selectedThemeMode = it },
              onSelectMeasure = { selectedThemeModeMeasure ->
                selectedMeasure = selectedThemeModeMeasure
              },
              onNavigateBack = onNavigateBack,
            )
          }

          if (widthClass == WindowWidthClass.EXPANDED) {
            item(key = "lab_expanded_pair_ab", contentType = "expanded_pair") {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xl),
                verticalAlignment = Alignment.Top,
              ) {
                Box(modifier = Modifier.weight(1f)) { LabSectionFourStyles() }
                Box(modifier = Modifier.weight(1f)) {
                  LabSectionEditorialTitles(widthClass = widthClass)
                }
              }
            }
          } else {
            item(key = "lab_section_a", contentType = "section_a") { LabSectionFourStyles() }
            item(key = "lab_section_b", contentType = "section_b") {
              LabSectionEditorialTitles(widthClass = widthClass)
            }
          }

          item(key = "lab_section_c", contentType = "section_c") { LabSectionSynopses() }

          if (widthClass == WindowWidthClass.EXPANDED) {
            item(key = "lab_expanded_pair_de", contentType = "expanded_pair") {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xl),
                verticalAlignment = Alignment.Top,
              ) {
                Box(modifier = Modifier.weight(1f)) { LabSectionQuotes() }
                Box(modifier = Modifier.weight(1f)) { LabSectionPortugueseGlyphs() }
              }
            }
          } else {
            item(key = "lab_section_d", contentType = "section_d") { LabSectionQuotes() }
            item(key = "lab_section_e", contentType = "section_e") {
              LabSectionPortugueseGlyphs()
            }
          }

          item(key = "lab_section_fg", contentType = "section_fg") {
            LabSectionTripleCombinationAndMatrix(widthClass = widthClass)
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LabHeaderAndControls(
  selectedThemeMode: AppThemeMode,
  isSystemDark: Boolean,
  selectedMeasure: LabMeasureSimulation,
  availableWidth: Dp,
  effectiveWidthClass: WindowWidthClass,
  onSelectTheme: (AppThemeMode) -> Unit,
  onSelectMeasure: (LabMeasureSimulation) -> Unit,
  onNavigateBack: () -> Unit,
) {
  val mono = LocalDipeTypography.current.monoMetadata
  val chipColors =
    FilterChipDefaults.filterChipColors(
      selectedContainerColor = MaterialTheme.colorScheme.primary,
      selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
      selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
      containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
      labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )

  Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.md)) {
    EditorialSubscreenTopBar(
      title = null,
      backButtonTag = "typography_lab_back_button",
      onNavigateBack = onNavigateBack,
      showBottomDivider = false,
    )

    Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
      Text(
        text = "BLOCO A2 · LABORATÓRIO TIPOGRÁFICO (DEV)",
        style = mono.copy(fontSize = 11.sp, letterSpacing = 1.0.sp),
        color = MaterialTheme.colorScheme.secondary,
      )
      Text(
        text = stringResource(R.string.typography_lab_title),
        fontFamily = LibronFontFamily,
        fontSize = 30.sp,
        lineHeight = 35.sp,
        color = MaterialTheme.colorScheme.onBackground,
      )
      Text(
        text = stringResource(R.string.typography_lab_subtitle),
        style = MaterialTheme.typography.bodyMedium,
        fontFamily = InterFontFamily,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      val systemResolvedLabel =
        if (selectedThemeMode == AppThemeMode.SYSTEM) {
          if (isSystemDark) " · Sistema → Tinta" else " · Sistema → Papel"
        } else {
          ""
        }
      Text(
        text =
          "Container: ${availableWidth.value.toInt()}dp · Classe: ${effectiveWidthClass.name} · Tema: ${themeDisplayLabel(selectedThemeMode)}$systemResolvedLabel",
        style = mono.copy(fontSize = 11.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("typography_lab_metrics"),
      )
    }

    HairlineDivider()

    Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
      Text(
        text = "TEMA EM AVALIAÇÃO",
        style = mono.copy(fontSize = 10.5.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
      ) {
        listOf(
            AppThemeMode.PAPER,
            AppThemeMode.INK,
            AppThemeMode.SEPIA,
            AppThemeMode.SYSTEM,
          )
          .forEach { mode ->
            val selected = selectedThemeMode == mode
            FilterChip(
              selected = selected,
              onClick = { onSelectTheme(mode) },
              shape = CircleShape,
              colors = chipColors,
              border = null,
              leadingIcon =
                if (selected) {
                  {
                    Icon(
                      imageVector = Icons.Outlined.Check,
                      contentDescription = null,
                      modifier = Modifier.size(16.dp),
                    )
                  }
                } else null,
              label = { Text(text = themeDisplayLabel(mode), fontFamily = InterFontFamily) },
              modifier = Modifier.testTag("lab_theme_${mode.name.lowercase()}"),
            )
          }
      }
    }

    Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
      Text(
        text = "MEDIDA DE COLUNA / TELA",
        style = mono.copy(fontSize = 10.5.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
      ) {
        LabMeasureSimulation.entries.forEach { measure ->
          val selected = selectedMeasure == measure
          FilterChip(
            selected = selected,
            onClick = { onSelectMeasure(measure) },
            shape = CircleShape,
            colors = chipColors,
            border = null,
            label = { Text(text = measure.label, fontFamily = InterFontFamily) },
            modifier = Modifier.testTag("lab_measure_${measure.name.lowercase()}"),
          )
        }
      }
    }

    HairlineDivider()
  }
}

@Composable
private fun themeDisplayLabel(mode: AppThemeMode): String =
  when (mode) {
    AppThemeMode.PAPER -> stringResource(R.string.settings_theme_paper)
    AppThemeMode.INK -> stringResource(R.string.settings_theme_ink)
    AppThemeMode.SEPIA -> stringResource(R.string.settings_theme_sepia)
    AppThemeMode.SYSTEM -> stringResource(R.string.settings_theme_system)
  }
