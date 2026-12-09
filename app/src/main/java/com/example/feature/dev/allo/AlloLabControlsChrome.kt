package com.example.feature.dev.allo

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.InterFontFamily
import com.example.core.designsystem.LibronFontFamily
import com.example.core.designsystem.LocalDipeTypography
import com.example.core.designsystem.WindowWidthClass
import com.example.core.designsystem.components.EditorialSubscreenTopBar
import com.example.core.designsystem.components.EditorialSurfaceCard
import com.example.core.designsystem.components.HairlineDivider
import com.example.core.model.AppThemeMode
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AlloLabHeaderAndTabs(
  state: AlloLabSessionState,
  availableWidth: Dp,
  widthClass: WindowWidthClass,
  onSelectTab: (AlloLabTab) -> Unit,
  onSelectTheme: (AppThemeMode) -> Unit,
  onNavigateBack: () -> Unit,
) {
  val mono = LocalDipeTypography.current.monoMetadata
  val isSystemDark = isSystemInDarkTheme()
  val systemResolvedLabel =
    if (state.themeMode == AppThemeMode.SYSTEM) {
      if (isSystemDark) " · Sistema → Tinta" else " · Sistema → Papel"
    } else {
      ""
    }

  Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.md)) {
    EditorialSubscreenTopBar(
      title = null,
      backButtonTag = "allo_lab_back_button",
      onNavigateBack = onNavigateBack,
      showBottomDivider = false,
      trailingContent = {
        Surface(
          shape = CircleShape,
          color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
          Text(
            text = "DEV · EXPERIMENTAL",
            style = mono.copy(fontSize = 10.sp, letterSpacing = 0.8.sp),
            color = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
          )
        }
      },
    )

    Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
      Text(
        text = "STAGE 2 · ALLO TYPE STUDIO (NÃO APLICADO À PRODUÇÃO)",
        style = mono.copy(fontSize = 10.5.sp, letterSpacing = 0.9.sp),
        color = MaterialTheme.colorScheme.secondary,
      )
      Text(
        text = "Allo Typography Lab",
        fontFamily = LibronFontFamily,
        fontSize = 30.sp,
        lineHeight = 35.sp,
        color = MaterialTheme.colorScheme.onBackground,
      )
      Text(
        text =
          "Ambiente experimental para avaliar se Allo pode assumir o papel funcional da Inter, mantendo Libron nos títulos e JetBrains Mono nos metadados.",
        style = MaterialTheme.typography.bodyMedium,
        fontFamily = InterFontFamily,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text =
          "Viewport: ${availableWidth.value.toInt()}dp · ${widthClass.name} · Tema: ${alloThemeLabel(state.themeMode)}$systemResolvedLabel",
        style = mono.copy(fontSize = 11.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("allo_lab_metrics"),
      )
    }

    // Theme switcher across all 4 existing themes
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
      verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
    ) {
      listOf(AppThemeMode.PAPER, AppThemeMode.SEPIA, AppThemeMode.INK, AppThemeMode.SYSTEM).forEach {
        mode ->
        val selected = state.themeMode == mode
        FilterChip(
          selected = selected,
          onClick = { onSelectTheme(mode) },
          shape = CircleShape,
          border =
            if (selected) null
            else BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
          colors = alloFilterChipColors(),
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
          label = { Text(text = alloThemeLabel(mode), fontFamily = InterFontFamily) },
          modifier = Modifier.testTag("allo_lab_theme_${mode.name.lowercase()}"),
        )
      }
    }

    // Internal tab navigation
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      AlloLabTab.entries.forEach { tab ->
        val selected = state.activeTab == tab
        Surface(
          onClick = { onSelectTab(tab) },
          shape = CircleShape,
          color =
            if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.surfaceContainerLow,
          border =
            if (selected) null
            else BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.minimumInteractiveComponentSize().testTag("allo_lab_tab_${tab.name.lowercase()}"),
        ) {
          Text(
            text = tab.shortLabel,
            fontFamily = InterFontFamily,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            fontSize = 13.sp,
            color =
              if (selected) MaterialTheme.colorScheme.onPrimary
              else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AlloPersistentVariableDock(
  state: AlloLabSessionState,
  onSelectSlot: (AlloComparisonSlot) -> Unit,
  onUpdateWeight: (Int) -> Unit,
  onUpdateOpsz: (Float) -> Unit,
  onUpdateRoundness: (Float) -> Unit,
  onApplyPreset: (AlloAxisConfig) -> Unit,
  onResetActiveConfig: () -> Unit,
  onCopySlotToOther: () -> Unit,
  onToggleExpanded: () -> Unit,
) {
  val mono = LocalDipeTypography.current.monoMetadata
  val active = state.activeConfig
  val report = AlloVariableFontCapabilities.currentReport()

  EditorialSurfaceCard(
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
    contentPadding = PaddingValues(DipeSpacing.md),
    modifier = Modifier.testTag("allo_variable_dock"),
  ) {
    // Compact header bar always visible
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(
        modifier = Modifier.weight(1f),
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = Icons.Outlined.Tune,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.secondary,
          modifier = Modifier.size(18.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = "${state.activeSlot.label} · Allo Variável",
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.5.sp,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = active.formattedSummary(),
            style = mono.copy(fontSize = 11.5.sp),
            color = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.testTag("allo_dock_summary"),
          )
        }
      }

      Row(
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        AlloComparisonSlot.entries.forEach { slot ->
          val selected = state.activeSlot == slot
          Surface(
            onClick = { onSelectSlot(slot) },
            shape = CircleShape,
            color =
              if (selected) MaterialTheme.colorScheme.secondary
              else MaterialTheme.colorScheme.surfaceContainerLowest,
            border =
              if (selected) null
              else BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier =
              Modifier.minimumInteractiveComponentSize()
                .testTag("allo_slot_toggle_${slot.name.lowercase()}"),
          ) {
            Text(
              text = slot.name,
              fontFamily = InterFontFamily,
              fontWeight = FontWeight.SemiBold,
              fontSize = 12.sp,
              color =
                if (selected) MaterialTheme.colorScheme.onSecondary
                else MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
          }
        }

        Surface(
          onClick = onToggleExpanded,
          shape = CircleShape,
          color = MaterialTheme.colorScheme.surfaceContainerLowest,
          modifier =
            Modifier.minimumInteractiveComponentSize().testTag("allo_dock_expand_toggle"),
        ) {
          Icon(
            imageVector =
              if (state.isDockExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
            contentDescription = if (state.isDockExpanded) "Recolher controles" else "Expandir controles",
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(8.dp).size(18.dp),
          )
        }
      }
    }

    AnimatedVisibility(visible = state.isDockExpanded) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(top = DipeSpacing.md),
        verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
      ) {
        HairlineDivider()

        // Android API capability / API 24-25 fallback indicator
        Surface(
          shape = MaterialTheme.shapes.small,
          color = MaterialTheme.colorScheme.surfaceContainerLowest,
          border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.fillMaxWidth().testTag("allo_capability_banner"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = DipeSpacing.sm, vertical = DipeSpacing.xs),
            horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Outlined.Info,
              contentDescription = null,
              tint =
                if (report.supportsVariableAxes) MaterialTheme.colorScheme.secondary
                else MaterialTheme.colorScheme.error,
              modifier = Modifier.size(16.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = report.supportedAxesDescription,
                style = mono.copy(fontSize = 10.5.sp),
                color = MaterialTheme.colorScheme.onSurface,
              )
              if (!report.supportsVariableAxes) {
                Text(
                  text = report.fallbackExplanation,
                  fontFamily = InterFontFamily,
                  fontSize = 11.5.sp,
                  lineHeight = 16.sp,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }

        // wght slider (100..900)
        AxisSliderRow(
          label = "Peso (wght)",
          valueText = "${active.weight}",
          value = active.weight.toFloat(),
          valueRange = AlloAxisConfig.MIN_WEIGHT.toFloat()..AlloAxisConfig.MAX_WEIGHT.toFloat(),
          onValueChange = { onUpdateWeight(it.roundToInt()) },
          sliderTestTag = "allo_slider_wght",
          valueTestTag = "allo_value_wght",
          hint = "100 Thin — 400 Regular — 700 Bold — 900 Black",
        )

        // opsz slider (9..32)
        AxisSliderRow(
          label = "Tamanho óptico (opsz)",
          valueText = "${AlloAxisConfig.formatOpsz(active.opticalSize)} pt",
          value = active.opticalSize,
          valueRange = AlloAxisConfig.MIN_OPSZ..AlloAxisConfig.MAX_OPSZ,
          onValueChange = { raw -> onUpdateOpsz(((raw * 2f).roundToInt() / 2f)) },
          sliderTestTag = "allo_slider_opsz",
          valueTestTag = "allo_value_opsz",
          hint = "9 Micro — 14 UI Padrão — 32 Display",
        )

        // ROND slider (0..100)
        AxisSliderRow(
          label = "Arredondamento (ROND)",
          valueText = "${active.roundness.toInt()}",
          value = active.roundness,
          valueRange = AlloAxisConfig.MIN_ROND..AlloAxisConfig.MAX_ROND,
          onValueChange = { raw -> onUpdateRoundness(raw.roundToInt().toFloat()) },
          sliderTestTag = "allo_slider_rond",
          valueTestTag = "allo_value_rond",
          hint = "0 Reto/Nítido — 50 Master — 100 Orgânico",
        )

        // Experimental combination presets
        Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
          Text(
            text = "ATALHOS EXPERIMENTAIS DE EIXOS (APENAS NESTE ESTÚDIO)",
            style = mono.copy(fontSize = 10.sp, letterSpacing = 0.7.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
          ) {
            AlloExperimentalPresets.forEach { preset ->
              val isMatch = active == preset.config
              FilterChip(
                selected = isMatch,
                onClick = { onApplyPreset(preset.config) },
                shape = CircleShape,
                colors = alloFilterChipColors(),
                border =
                  if (isMatch) null
                  else BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
                label = {
                  Text(
                    text = preset.name,
                    fontFamily = InterFontFamily,
                    fontSize = 12.sp,
                  )
                },
                modifier = Modifier.testTag("allo_preset_${preset.id}"),
              )
            }
          }
        }

        // Actions: Copy A<->B and Restore Default
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          OutlinedButton(
            onClick = onCopySlotToOther,
            shape = CircleShape,
            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            modifier = Modifier.minimumInteractiveComponentSize().testTag("allo_copy_slot_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.CompareArrows,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text =
                if (state.activeSlot == AlloComparisonSlot.A) "Copiar A → B" else "Copiar B → A",
              fontFamily = InterFontFamily,
              fontSize = 12.sp,
            )
          }

          TextButton(
            onClick = onResetActiveConfig,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("allo_reset_defaults_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.RestartAlt,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = "Restaurar padrão",
              fontFamily = InterFontFamily,
              fontSize = 12.sp,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun AxisSliderRow(
  label: String,
  valueText: String,
  value: Float,
  valueRange: ClosedFloatingPointRange<Float>,
  onValueChange: (Float) -> Unit,
  sliderTestTag: String,
  valueTestTag: String,
  hint: String,
) {
  val mono = LocalDipeTypography.current.monoMetadata
  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = label,
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
      ) {
        Text(
          text = valueText,
          style = mono.copy(fontSize = 11.5.sp),
          color = MaterialTheme.colorScheme.secondary,
          modifier =
            Modifier.padding(horizontal = 8.dp, vertical = 2.dp).testTag(valueTestTag),
        )
      }
    }
    Slider(
      value = value,
      onValueChange = onValueChange,
      valueRange = valueRange,
      colors =
        SliderDefaults.colors(
          thumbColor = MaterialTheme.colorScheme.secondary,
          activeTrackColor = MaterialTheme.colorScheme.secondary,
          inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        ),
      modifier = Modifier.fillMaxWidth().height(32.dp).testTag(sliderTestTag),
    )
    Text(
      text = hint,
      style = mono.copy(fontSize = 10.sp),
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
internal fun alloFilterChipColors() =
  FilterChipDefaults.filterChipColors(
    selectedContainerColor = MaterialTheme.colorScheme.primary,
    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
  )

@Composable
internal fun alloThemeLabel(mode: AppThemeMode): String =
  when (mode) {
    AppThemeMode.PAPER -> stringResource(R.string.settings_theme_paper)
    AppThemeMode.INK -> stringResource(R.string.settings_theme_ink)
    AppThemeMode.SEPIA -> stringResource(R.string.settings_theme_sepia)
    AppThemeMode.SYSTEM -> stringResource(R.string.settings_theme_system)
  }
