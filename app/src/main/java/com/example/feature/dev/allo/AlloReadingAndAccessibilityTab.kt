package com.example.feature.dev.allo

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.InterFontFamily
import com.example.core.designsystem.LibronFontFamily
import com.example.core.designsystem.LocalDipeTypography
import com.example.core.designsystem.components.EditorialSectionHeader
import com.example.core.designsystem.components.EditorialSurfaceCard
import com.example.core.designsystem.components.HairlineDivider
import com.example.core.designsystem.wcagContrastRatio
import java.util.Locale

private val FONT_SCALES = listOf(0.85f, 1.0f, 1.15f, 1.3f, 1.5f)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AlloReadingAndAccessibilityTab(
  state: AlloLabSessionState,
  onSelectFontScale: (Float) -> Unit,
) {
  val mono = LocalDipeTypography.current.monoMetadata
  val active = state.activeConfig
  val alloUiFamily =
    remember(active.weight, active.opticalSize, active.roundness) {
      buildAlloUiRoleFontFamily(active)
    }
  val exactAllo =
    remember(active.weight, active.opticalSize, active.roundness) {
      buildExactAlloFontFamily(active.weight, active.opticalSize, active.roundness)
    }
  var showDensityHigh by rememberSaveable { mutableStateOf(false) }

  Column(
    modifier = Modifier.fillMaxWidth().testTag("allo_tab_reading"),
    verticalArrangement = Arrangement.spacedBy(DipeSpacing.xl),
  ) {
    // Section 7: Reading & Legibility Scenarios
    EditorialSectionHeader(
      title = "7 · Cenários de leitura e legibilidade",
      showDivider = true,
    )

    // 7A: PT-BR & EN realistic reading blocks across weights & lengths
    EditorialSurfaceCard(
      containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
      contentPadding = PaddingValues(DipeSpacing.lg),
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.md)) {
        Text(
          text = "PORTUGUÊS BRASILEIRO · FRASES CURTAS E PARÁGRAFOS LONGOS",
          style = mono.copy(fontSize = 10.5.sp),
          color = MaterialTheme.colorScheme.secondary,
        )
        Text(
          text = "Anotação salva no caderno · 14 de outubro · p. 184",
          style =
            TextStyle(
              fontFamily = exactAllo,
              fontWeight = FontWeight(active.weight),
              fontSize = 14.sp,
              lineHeight = 20.sp,
            ),
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text =
            "A interface funcional de um aplicativo de leitura precisa acompanhar o leitor sem ruído. Em notas rápidas, mensagens de progresso, filtros de gênero e diálogos de confirmação, a tipografia deve manter abertura clara em letras como a, e, c e s mesmo em tamanhos menores que 14sp.",
          style =
            TextStyle(
              fontFamily = alloUiFamily,
              fontWeight = FontWeight.Normal,
              fontSize = 15.5.sp,
              lineHeight = 24.sp,
            ),
          color = MaterialTheme.colorScheme.onBackground,
          modifier = Modifier.widthIn(max = 600.dp),
        )
        HairlineDivider()
        Text(
          text = "ENGLISH · EDITORIAL & FUNCTIONAL CADENCE",
          style = mono.copy(fontSize = 10.5.sp),
          color = MaterialTheme.colorScheme.secondary,
        )
        Text(
          text =
            "Quiet shelving details, reading pace summaries, and edition provenance stay legible across compact cards and full-width sheets without fighting Libron headings.",
          style =
            TextStyle(
              fontFamily = alloUiFamily,
              fontWeight = FontWeight.Normal,
              fontSize = 14.5.sp,
              lineHeight = 22.sp,
            ),
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
    }

    // 7B: Numbers, dates, punctuation, diacritics, repeated glyphs & ambigrams
    EditorialSurfaceCard(
      containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
      border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
      contentPadding = PaddingValues(DipeSpacing.lg),
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm)) {
        Text(
          text = "NÚMEROS, DATAS, PONTUAÇÃO, ACENTOS E PARES CRÍTICOS",
          style = mono.copy(fontSize = 10.5.sp),
          color = MaterialTheme.colorScheme.secondary,
        )
        SpecimenPairRow(
          label = "Datas e contadores",
          text = "08/12/2026 · 14:35 · 1.248 páginas · +36 p. hoje · 98,5%",
          family = exactAllo,
          weight = FontWeight(active.weight),
          mono = mono,
        )
        SpecimenPairRow(
          label = "Acentuação PT-BR",
          text = "Edição, coração, infância, memória, órgãos, línguas, açúcar, último, história, bênção.",
          family = exactAllo,
          weight = FontWeight(active.weight),
          mono = mono,
        )
        SpecimenPairRow(
          label = "Pontuação e especiais",
          text = "“Aspas”, ‘simples’, travessão —, reticências…, símbolos: § 2º, 1ª ed., 24°C, R$ 49,90, & / # @.",
          family = exactAllo,
          weight = FontWeight(active.weight),
          mono = mono,
        )
        SpecimenPairRow(
          label = "Distinção de glifos e repetidas",
          text = "Il1 | 0O | rn m | vv w | mmnnww | illy | bookkeeper | escritório | paralelo | 1001100",
          family = exactAllo,
          weight = FontWeight(active.weight),
          mono = mono,
        )
      }
    }

    // 7C: Low vs High visual density toggle
    EditorialSurfaceCard(
      containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
      contentPadding = PaddingValues(DipeSpacing.lg),
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "DENSIDADE VISUAL DE CONTEÚDO",
            style = mono.copy(fontSize = 10.5.sp),
            color = MaterialTheme.colorScheme.secondary,
          )
          Row(horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
            FilterChip(
              selected = !showDensityHigh,
              onClick = { showDensityHigh = false },
              shape = CircleShape,
              colors = alloFilterChipColors(),
              border = null,
              label = { Text("Baixa", fontFamily = InterFontFamily, fontSize = 11.5.sp) },
            )
            FilterChip(
              selected = showDensityHigh,
              onClick = { showDensityHigh = true },
              shape = CircleShape,
              colors = alloFilterChipColors(),
              border = null,
              label = { Text("Alta", fontFamily = InterFontFamily, fontSize = 11.5.sp) },
            )
          }
        }

        val densitySpacing = if (showDensityHigh) 4.dp else 12.dp
        val densitySize = if (showDensityHigh) 12.5.sp else 15.sp
        val densityLine = if (showDensityHigh) 17.sp else 23.sp
        Column(verticalArrangement = Arrangement.spacedBy(densitySpacing)) {
          Text(
            text = "Memórias Póstumas de Brás Cubas",
            fontFamily = LibronFontFamily,
            fontSize = if (showDensityHigh) 18.sp else 24.sp,
            color = MaterialTheme.colorScheme.onBackground,
          )
          Text(
            text =
              "Edição anotada · Companhia das Letras · 2014 · 368 páginas · Lendo agora (p. 210 · 57%)",
            style =
              TextStyle(
                fontFamily = exactAllo,
                fontWeight = FontWeight(active.weight),
                fontSize = densitySize,
                lineHeight = densityLine,
              ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text =
              "Notas recentes: A ironia do prólogo contrasta com a brevidade dos capítulos iniciais e facilita sessões curtas antes de dormir.",
            style =
              TextStyle(
                fontFamily = exactAllo,
                fontWeight = FontWeight(active.weight),
                fontSize = densitySize,
                lineHeight = densityLine,
              ),
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
      }
    }

    // Section 8: Accessibility, System Font Scale & Contrast Audit
    EditorialSectionHeader(
      title = "8 · Escala de fonte do sistema, contraste e diagnóstico",
      showDivider = true,
    )

    EditorialSurfaceCard(
      containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
      contentPadding = PaddingValues(DipeSpacing.lg),
      modifier = Modifier.testTag("allo_a11y_scale_card"),
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.md)) {
        Text(
          text = "SIMULADOR DE ESCALA DE FONTE DO SISTEMA (${state.fontScaleOverride}×)",
          style = mono.copy(fontSize = 10.5.sp),
          color = MaterialTheme.colorScheme.secondary,
        )
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
          verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
        ) {
          FONT_SCALES.forEach { scale ->
            val selected = state.fontScaleOverride == scale
            FilterChip(
              selected = selected,
              onClick = { onSelectFontScale(scale) },
              shape = CircleShape,
              colors = alloFilterChipColors(),
              border =
                if (selected) null
                else BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
              label = { Text("${scale}×", style = mono.copy(fontSize = 11.5.sp)) },
              modifier = Modifier.testTag("allo_font_scale_${(scale * 100).toInt()}"),
            )
          }
        }

        // Render compact & larger components under simulated system fontScale
        val currentDensity = LocalDensity.current
        val scaledDensity = remember(currentDensity, state.fontScaleOverride) {
          Density(density = currentDensity.density, fontScale = state.fontScaleOverride)
        }

        CompositionLocalProvider(LocalDensity provides scaledDensity) {
          ProvideClassicEditorialOrAllo(useAllo = true, config = active) {
            val ext = DipeTheme.typography
            Surface(
              shape = MaterialTheme.shapes.medium,
              color = MaterialTheme.colorScheme.surfaceContainerLowest,
              border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
              modifier = Modifier.fillMaxWidth().testTag("allo_a11y_scaled_preview"),
            ) {
              Column(
                modifier = Modifier.padding(DipeSpacing.md),
                verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
              ) {
                Text(
                  text = "Grande Sertão: Veredas — Edição comemorativa comentada",
                  style = ext.bookListTitle,
                  color = MaterialTheme.colorScheme.onBackground,
                )
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
                ) {
                  Surface(
                    shape = CircleShape,
                    color = DipeTheme.colors.filterPillSelectedContainer,
                  ) {
                    Text(
                      text = "Em leitura (3)",
                      style = ext.uiLabelMedium,
                      color = DipeTheme.colors.filterPillSelectedContent,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                  }
                  Button(
                    onClick = {},
                    shape = CircleShape,
                    colors =
                      ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                      ),
                  ) {
                    Text(
                      text = "Atualizar página",
                      style = ext.uiLabel,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                }
                Text(
                  text =
                    "Quebra de linha e altura aparente nesta escala (${state.fontScaleOverride}×): observe se rótulos permanecem legíveis sem cortes abruptos em botões ou pílulas.",
                  style = ext.uiBodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }

        HairlineDivider()

        // Contrast & Engineering Observation Log for active theme
        val primaryContrast =
          wcagContrastRatio(
            foreground = MaterialTheme.colorScheme.onBackground,
            background = DipeTheme.colors.canvas,
          )
        val secondaryContrast =
          wcagContrastRatio(
            foreground = MaterialTheme.colorScheme.onSurfaceVariant,
            background = DipeTheme.colors.canvas,
          )
        val pillContrast =
          wcagContrastRatio(
            foreground = DipeTheme.colors.filterPillSelectedContent,
            background = DipeTheme.colors.filterPillSelectedContainer,
          )

        Text(
          text = "AUDITORIA DE CONTRASTE NO TEMA ATUAL (${alloThemeLabel(state.themeMode).uppercase()})",
          style = mono.copy(fontSize = 10.5.sp),
          color = MaterialTheme.colorScheme.secondary,
        )
        Text(
          text =
            String.format(
              Locale.US,
              "Texto principal / Canvas: %.2f:1 · Apoio / Canvas: %.2f:1 · Pílula selecionada: %.2f:1",
              primaryContrast,
              secondaryContrast,
              pillContrast,
            ),
          style = mono.copy(fontSize = 11.5.sp),
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.testTag("allo_contrast_report"),
        )
        Text(
          text =
            "Registro técnico (somente observação, sem alterar layouts de produção): em ROND > 75 e wght > 500, Allo tende a ter largura ligeiramente maior que Inter em botões compactos e pílulas com texto longo; em escala 1.5×, botões de pílula única podem requerer softWrap ou rótulos concisos.",
          fontFamily = InterFontFamily,
          fontSize = 12.5.sp,
          lineHeight = 18.sp,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun SpecimenPairRow(
  label: String,
  text: String,
  family: androidx.compose.ui.text.font.FontFamily,
  weight: FontWeight,
  mono: TextStyle,
) {
  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(
      text = label.uppercase(),
      style = mono.copy(fontSize = 10.sp),
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      text = text,
      style =
        TextStyle(
          fontFamily = family,
          fontWeight = weight,
          fontSize = 14.5.sp,
          lineHeight = 21.sp,
        ),
      color = MaterialTheme.colorScheme.onBackground,
    )
  }
}
