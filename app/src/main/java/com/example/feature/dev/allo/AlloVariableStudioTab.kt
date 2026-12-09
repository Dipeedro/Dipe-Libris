package com.example.feature.dev.allo

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdded
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.InterFontFamily
import com.example.core.designsystem.LibronFontFamily
import com.example.core.designsystem.LocalDipeTypography
import com.example.core.designsystem.WindowWidthClass
import com.example.core.designsystem.components.EditorialSectionHeader
import com.example.core.designsystem.components.EditorialSurfaceCard
import com.example.core.designsystem.components.HairlineDivider

private enum class HeroSampleKind(val label: String) {
  SHORT("Curto"),
  LONG("Longo"),
  NUMBERS("Números e UI"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AlloVariableStudioTab(
  state: AlloLabSessionState,
  widthClass: WindowWidthClass,
  onSelectWeight: (Int) -> Unit,
  onSelectSlot: (AlloComparisonSlot) -> Unit,
) {
  val mono = LocalDipeTypography.current.monoMetadata
  val active = state.activeConfig
  var heroSampleKind by rememberSaveable { mutableStateOf(HeroSampleKind.SHORT) }
  var heroTextSizeSp by rememberSaveable { mutableStateOf(20f) }

  val exactActiveFamily =
    remember(active.weight, active.opticalSize, active.roundness) {
      buildExactAlloFontFamily(
        weight = active.weight,
        opticalSize = active.opticalSize,
        roundness = active.roundness,
      )
    }

  val report = AlloVariableFontCapabilities.currentReport()
  val appliedAxes = remember(exactActiveFamily) {
    AlloVariableFontCapabilities.inspectAxisSettings(exactActiveFamily)
  }

  Column(
    modifier = Modifier.fillMaxWidth().testTag("allo_tab_studio"),
    verticalArrangement = Arrangement.spacedBy(DipeSpacing.xl),
  ) {
    // 1. Live Hero Specimen reflecting all 3 simultaneous axes
    EditorialSurfaceCard(
      containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
      border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
      contentPadding = PaddingValues(DipeSpacing.lg),
      modifier = Modifier.testTag("allo_studio_hero_card"),
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "ESPÉCIME AO VIVO · ${state.activeSlot.label.uppercase()}",
            style = mono.copy(fontSize = 10.5.sp),
            color = MaterialTheme.colorScheme.secondary,
          )
          Text(
            text = active.formattedSummary(),
            style = mono.copy(fontSize = 11.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        // Sample mode + size toggle
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
          verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
        ) {
          HeroSampleKind.entries.forEach { kind ->
            FilterChip(
              selected = heroSampleKind == kind,
              onClick = { heroSampleKind = kind },
              shape = CircleShape,
              colors = alloFilterChipColors(),
              border = null,
              label = { Text(kind.label, fontFamily = InterFontFamily, fontSize = 12.sp) },
            )
          }
          listOf(13f, 16f, 20f, 28f).forEach { sz ->
            FilterChip(
              selected = heroTextSizeSp == sz,
              onClick = { heroTextSizeSp = sz },
              shape = CircleShape,
              colors = alloFilterChipColors(),
              border = null,
              label = { Text("${sz.toInt()}sp", fontFamily = InterFontFamily, fontSize = 12.sp) },
            )
          }
        }

        val heroText =
          when (heroSampleKind) {
            HeroSampleKind.SHORT -> "Atualizar progresso de leitura · p. 142 de 320"
            HeroSampleKind.LONG ->
              "Entre estantes silenciosas e anotações de margem, a tipografia funcional precisa orientar ações com clareza, acolhimento e ritmo natural sem competir com os títulos em Libron."
            HeroSampleKind.NUMBERS -> "0123456789 · 48% lido · 14 sessões · ISBN 978-85-359-0277-4"
          }

        Text(
          text = heroText,
          style =
            TextStyle(
              fontFamily = exactActiveFamily,
              fontWeight = FontWeight(active.weight),
              fontSize = heroTextSizeSp.sp,
              lineHeight = (heroTextSizeSp * 1.38f).sp,
            ),
          color = MaterialTheme.colorScheme.onBackground,
          modifier = Modifier.fillMaxWidth().testTag("allo_studio_hero_specimen_text"),
        )

        HairlineDivider()

        val variationSummary =
          if (report.supportsVariableAxes && appliedAxes.isNotEmpty()) {
            "Eixos aplicados em FontVariation: wght=${appliedAxes["wght"]?.toInt() ?: active.weight}, opsz=${appliedAxes["opsz"] ?: active.opticalSize}, ROND=${appliedAxes["ROND"]?.toInt() ?: active.roundness.toInt()}"
          } else {
            report.fallbackExplanation
          }
        Text(
          text = variationSummary,
          style = mono.copy(fontSize = 10.5.sp),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.testTag("allo_studio_applied_axes_diagnostic"),
        )
      }
    }

    // 2. Direct A vs B Configuration Comparator
    Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.md)) {
      EditorialSectionHeader(
        title = "Comparação direta · Config A vs Config B",
        showDivider = true,
      )
      if (widthClass == WindowWidthClass.EXPANDED) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(DipeSpacing.md),
        ) {
          Box(modifier = Modifier.weight(1f)) {
            SlotPreviewCard(
              slot = AlloComparisonSlot.A,
              config = state.configA,
              isActive = state.activeSlot == AlloComparisonSlot.A,
              onSelect = { onSelectSlot(AlloComparisonSlot.A) },
            )
          }
          Box(modifier = Modifier.weight(1f)) {
            SlotPreviewCard(
              slot = AlloComparisonSlot.B,
              config = state.configB,
              isActive = state.activeSlot == AlloComparisonSlot.B,
              onSelect = { onSelectSlot(AlloComparisonSlot.B) },
            )
          }
        }
      } else {
        SlotPreviewCard(
          slot = AlloComparisonSlot.A,
          config = state.configA,
          isActive = state.activeSlot == AlloComparisonSlot.A,
          onSelect = { onSelectSlot(AlloComparisonSlot.A) },
        )
        SlotPreviewCard(
          slot = AlloComparisonSlot.B,
          config = state.configB,
          isActive = state.activeSlot == AlloComparisonSlot.B,
          onSelect = { onSelectSlot(AlloComparisonSlot.B) },
        )
      }
    }

    // 3. Weight (wght 100..900) Deep Explorer
    Column(
      modifier = Modifier.fillMaxWidth().testTag("allo_studio_wght_section"),
      verticalArrangement = Arrangement.spacedBy(DipeSpacing.md),
    ) {
      EditorialSectionHeader(
        title = "Eixo wght (100–900) · Pesos e presença na interface",
        showDivider = true,
      )

      Text(
        text = "Toque em qualquer peso padrão para aplicar ao slot ativo ou ajuste valores contínuos no controle acima:",
        fontFamily = InterFontFamily,
        fontSize = 13.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
      ) {
        (100..900 step 100).forEach { weightVal ->
          val selected = active.weight == weightVal
          FilterChip(
            selected = selected,
            onClick = { onSelectWeight(weightVal) },
            shape = CircleShape,
            colors = alloFilterChipColors(),
            border =
              if (selected) null
              else BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
            label = { Text("$weightVal", style = mono.copy(fontSize = 12.sp)) },
            modifier = Modifier.testTag("allo_weight_chip_$weightVal"),
          )
        }
      }

      val weightsToCompare = listOf(100, 300, 400, 500, 600, 700, 900)
      EditorialSurfaceCard(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentPadding = PaddingValues(DipeSpacing.md),
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm)) {
          weightsToCompare.forEachIndexed { idx, wght ->
            val family =
              remember(wght, active.opticalSize, active.roundness) {
                buildExactAlloFontFamily(wght, active.opticalSize, active.roundness)
              }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Text(
                text = "wght $wght · opsz ${AlloAxisConfig.formatOpsz(active.opticalSize)} · ROND ${active.roundness.toInt()}",
                style = mono.copy(fontSize = 10.5.sp),
                color = MaterialTheme.colorScheme.secondary,
              )
              Text(
                text = "Salvar página 184 — Biblioteca pessoal",
                style =
                  TextStyle(
                    fontFamily = family,
                    fontWeight = FontWeight(wght),
                    fontSize = 15.5.sp,
                    lineHeight = 21.sp,
                  ),
                color = MaterialTheme.colorScheme.onBackground,
              )
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(DipeSpacing.md),
              ) {
                Text(
                  text = "12sp compacto",
                  style =
                    TextStyle(
                      fontFamily = family,
                      fontWeight = FontWeight(wght),
                      fontSize = 12.sp,
                      lineHeight = 16.sp,
                    ),
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                  text = "21sp título funcional",
                  style =
                    TextStyle(
                      fontFamily = family,
                      fontWeight = FontWeight(wght),
                      fontSize = 21.sp,
                      lineHeight = 26.sp,
                    ),
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }
            }
            if (idx < weightsToCompare.lastIndex) HairlineDivider()
          }
        }
      }
    }

    // 4. Optical Size (opsz 9..32) Deep Explorer
    Column(
      modifier = Modifier.fillMaxWidth().testTag("allo_studio_opsz_section"),
      verticalArrangement = Arrangement.spacedBy(DipeSpacing.md),
    ) {
      EditorialSectionHeader(
        title = "Eixo opsz (9–32) · Adaptação óptica à escala",
        showDivider = true,
      )
      val opszComparisonPoints =
        listOf(
          Triple(9f, "opsz 9 · Micro & Rótulos", 11.5.sp to "Em leitura · 48% · 14 páginas restantes"),
          Triple(14f, "opsz 14 · Botões & Corpo UI", 14.5.sp to "Registrar leitura de hoje e adicionar nota"),
          Triple(22f, "opsz 22 · Subtítulos funcionais", 19.sp to "Estatísticas mensais e ritmo editorial"),
          Triple(32f, "opsz 32 · Títulos maiores", 26.sp to "Biblioteca pessoal de outono"),
        )
      EditorialSurfaceCard(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentPadding = PaddingValues(DipeSpacing.md),
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm)) {
          opszComparisonPoints.forEachIndexed { idx, (opszVal, title, sizeAndText) ->
            val family =
              remember(active.weight, opszVal, active.roundness) {
                buildExactAlloFontFamily(active.weight, opszVal, active.roundness)
              }
            val (sz, sample) = sizeAndText
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Text(
                text = "$title (wght ${active.weight}, ROND ${active.roundness.toInt()})",
                style = mono.copy(fontSize = 10.5.sp),
                color = MaterialTheme.colorScheme.secondary,
              )
              Text(
                text = sample,
                style =
                  TextStyle(
                    fontFamily = family,
                    fontWeight = FontWeight(active.weight),
                    fontSize = sz,
                    lineHeight = (sz.value * 1.32f).sp,
                  ),
                color = MaterialTheme.colorScheme.onBackground,
              )
              // Show same nominal 14sp next to each opsz so structural opening difference is obvious
              Text(
                text = "Mesmo tamanho nominal (14sp): abcdefghij 0123456789 · Ação rápida",
                style =
                  TextStyle(
                    fontFamily = family,
                    fontWeight = FontWeight(active.weight),
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                  ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            if (idx < opszComparisonPoints.lastIndex) HairlineDivider()
          }
        }
      }
    }

    // 5. Roundness (ROND 0..100) Deep Explorer
    Column(
      modifier = Modifier.fillMaxWidth().testTag("allo_studio_rond_section"),
      verticalArrangement = Arrangement.spacedBy(DipeSpacing.md),
    ) {
      EditorialSectionHeader(
        title = "Eixo ROND (0–100) · Cantos retos vs terminais arredondados",
        showDivider = true,
      )
      val rondStops =
        listOf(
          0f to "ROND 0 · Reto e geométrico",
          50f to "ROND 50 · Equilíbrio padrão",
          100f to "ROND 100 · Suave e orgânico",
        )
      rondStops.forEach { (rondVal, desc) ->
        val family =
          remember(active.weight, active.opticalSize, rondVal) {
            buildExactAlloFontFamily(active.weight, active.opticalSize, rondVal)
          }
        EditorialSurfaceCard(
          containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
          border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
          contentPadding = PaddingValues(DipeSpacing.md),
        ) {
          Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm)) {
            Text(
              text = "$desc (wght ${active.weight}, opsz ${AlloAxisConfig.formatOpsz(active.opticalSize)})",
              style = mono.copy(fontSize = 10.5.sp),
              color = MaterialTheme.colorScheme.secondary,
            )
            Text(
              text = "Lendo agora · 0123456789 · Título breve & 184 páginas",
              style =
                TextStyle(
                  fontFamily = family,
                  fontWeight = FontWeight(active.weight),
                  fontSize = 17.sp,
                  lineHeight = 23.sp,
                ),
              color = MaterialTheme.colorScheme.onBackground,
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
              ) {
                Text(
                  text = "Atualizar progresso",
                  style =
                    TextStyle(
                      fontFamily = family,
                      fontWeight = FontWeight(active.weight),
                      fontSize = 13.sp,
                    ),
                  color = MaterialTheme.colorScheme.onPrimary,
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
              }
              Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
              ) {
                Text(
                  text = "42% · 128/304",
                  style =
                    TextStyle(
                      fontFamily = family,
                      fontWeight = FontWeight(active.weight),
                      fontSize = 11.5.sp,
                    ),
                  color = MaterialTheme.colorScheme.onSurface,
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun SlotPreviewCard(
  slot: AlloComparisonSlot,
  config: AlloAxisConfig,
  isActive: Boolean,
  onSelect: () -> Unit,
) {
  val mono = LocalDipeTypography.current.monoMetadata
  val exactFamily =
    remember(config.weight, config.opticalSize, config.roundness) {
      buildExactAlloFontFamily(config.weight, config.opticalSize, config.roundness)
    }

  EditorialSurfaceCard(
    containerColor =
      if (isActive) MaterialTheme.colorScheme.surfaceContainerLow
      else MaterialTheme.colorScheme.surfaceContainerLowest,
    border =
      BorderStroke(
        width = if (isActive) 1.25.dp else 0.6.dp,
        color =
          if (isActive) MaterialTheme.colorScheme.secondary
          else MaterialTheme.colorScheme.outlineVariant,
      ),
    contentPadding = PaddingValues(DipeSpacing.md),
    onClick = onSelect,
    modifier = Modifier.testTag("allo_slot_card_${slot.name.lowercase()}"),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = if (isActive) "${slot.label} · EM EDIÇÃO" else slot.label,
          style = mono.copy(fontSize = 11.sp),
          color =
            if (isActive) MaterialTheme.colorScheme.secondary
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = config.formattedSummary(),
          style = mono.copy(fontSize = 11.sp),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Text(
        text = "Os jardins secretos",
        fontFamily = LibronFontFamily,
        fontSize = 22.sp,
        lineHeight = 27.sp,
        color = MaterialTheme.colorScheme.onBackground,
      )
      Text(
        text = "Progresso atualizado para página 184 · 58% concluído",
        style =
          TextStyle(
            fontFamily = exactFamily,
            fontWeight = FontWeight(config.weight),
            fontSize = 14.5.sp,
            lineHeight = 20.sp,
          ),
        color = MaterialTheme.colorScheme.onSurface,
      )
      Row(
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Button(
          onClick = onSelect,
          shape = CircleShape,
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
          colors =
            ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.secondary,
              contentColor = MaterialTheme.colorScheme.onSecondary,
            ),
        ) {
          Icon(
            imageVector = if (isActive) Icons.Outlined.Check else Icons.Outlined.BookmarkAdded,
            contentDescription = null,
            modifier = Modifier.size(15.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = if (isActive) "Selecionado" else "Ativar ${slot.label}",
            style =
              TextStyle(
                fontFamily = exactFamily,
                fontWeight = FontWeight(config.weight),
                fontSize = 12.5.sp,
              ),
          )
        }
        Text(
          text = "2024 · 320 PÁGINAS",
          style = mono.copy(fontSize = 11.sp),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}
