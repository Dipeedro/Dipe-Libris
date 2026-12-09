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
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.BookmarkAdded
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.InterFontFamily
import com.example.core.designsystem.LocalDipeTypography
import com.example.core.designsystem.WindowWidthClass
import com.example.core.designsystem.components.BookCoverArtwork
import com.example.core.designsystem.components.EditorialProgressBar
import com.example.core.designsystem.components.EditorialSectionHeader
import com.example.core.designsystem.components.EditorialSurfaceCard
import com.example.core.designsystem.components.HairlineDivider

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AlloComparisonTab(
  state: AlloLabSessionState,
  widthClass: WindowWidthClass,
  onSelectCompareMode: (AlloCompareViewMode) -> Unit,
) {
  val mono = LocalDipeTypography.current.monoMetadata
  val active = state.activeConfig

  Column(
    modifier = Modifier.fillMaxWidth().testTag("allo_tab_compare"),
    verticalArrangement = Arrangement.spacedBy(DipeSpacing.lg),
  ) {
    EditorialSectionHeader(
      title = "Comparação controlada · Inter (A) vs Allo (B)",
      showDivider = true,
    )

    Text(
      text =
        "Mesmo texto, mesmo tamanho nominal, mesmas cores e mesmo layout. Libron permanece nos títulos e citações; JetBrains Mono permanece nos metadados; apenas os papéis da Inter alternam para Allo.",
      fontFamily = InterFontFamily,
      fontSize = 13.5.sp,
      lineHeight = 20.sp,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
      verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
    ) {
      AlloCompareViewMode.entries.forEach { mode ->
        val selected = state.compareMode == mode
        FilterChip(
          selected = selected,
          onClick = { onSelectCompareMode(mode) },
          shape = CircleShape,
          colors = alloFilterChipColors(),
          border =
            if (selected) null
            else BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
          label = { Text(mode.label, fontFamily = InterFontFamily, fontSize = 12.5.sp) },
          modifier = Modifier.testTag("allo_compare_mode_${mode.name.lowercase()}"),
        )
      }
    }

    when (state.compareMode) {
      AlloCompareViewMode.CURRENT_INTER -> {
        ComparisonColumnSpecimen(
          useAllo = false,
          config = active,
          badge = "A · CLASSIC EDITORIAL ATUAL (LIBRON + INTER + MONO)",
          cardTestTag = "allo_compare_panel_inter",
        )
      }

      AlloCompareViewMode.EXPERIMENTAL_ALLO -> {
        ComparisonColumnSpecimen(
          useAllo = true,
          config = active,
          badge = "B · EXPERIMENTAL (LIBRON + ALLO [${active.formattedSummary()}] + MONO)",
          cardTestTag = "allo_compare_panel_allo",
        )
      }

      AlloCompareViewMode.SIDE_BY_SIDE -> {
        if (widthClass == WindowWidthClass.COMPACT) {
          ComparisonColumnSpecimen(
            useAllo = false,
            config = active,
            badge = "A · CLASSIC EDITORIAL ATUAL (INTER)",
            cardTestTag = "allo_compare_panel_inter",
          )
          ComparisonColumnSpecimen(
            useAllo = true,
            config = active,
            badge = "B · EXPERIMENTAL ALLO (${active.formattedSummary()})",
            cardTestTag = "allo_compare_panel_allo",
          )
        } else {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(DipeSpacing.md),
            verticalAlignment = Alignment.Top,
          ) {
            Box(modifier = Modifier.weight(1f)) {
              ComparisonColumnSpecimen(
                useAllo = false,
                config = active,
                badge = "A · CLASSIC (INTER)",
                cardTestTag = "allo_compare_panel_inter",
              )
            }
            Box(modifier = Modifier.weight(1f)) {
              ComparisonColumnSpecimen(
                useAllo = true,
                config = active,
                badge = "B · ALLO (${active.formattedSummary()})",
                cardTestTag = "allo_compare_panel_allo",
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ComparisonColumnSpecimen(
  useAllo: Boolean,
  config: AlloAxisConfig,
  badge: String,
  cardTestTag: String,
) {
  var noteInput by remember { mutableStateOf("Capítulo 8 · ritmo sereno") }
  val prefix = if (useAllo) "allo" else "inter"

  ProvideClassicEditorialOrAllo(useAllo = useAllo, config = config) {
    val ext = DipeTheme.typography
    EditorialSurfaceCard(
      containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
      border =
        BorderStroke(
          width = if (useAllo) 1.dp else 0.6.dp,
          color =
            if (useAllo) MaterialTheme.colorScheme.secondary
            else MaterialTheme.colorScheme.outlineVariant,
        ),
      contentPadding = PaddingValues(DipeSpacing.md),
      modifier = Modifier.testTag(cardTestTag),
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm)) {
        Text(
          text = badge,
          style = ext.monoMetadata.copy(fontSize = 10.sp, letterSpacing = 0.7.sp),
          color = MaterialTheme.colorScheme.secondary,
        )

        HairlineDivider()

        // 1. Editorial header (Libron title/author + Mono meta)
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(DipeSpacing.md),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          BookCoverArtwork(
            title = "Dom Casmurro",
            author = "Machado de Assis",
            isFavorite = true,
            coverUri = null,
            widthHintDp = 64.dp,
            modifier = Modifier.width(64.dp),
          )
          Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
          ) {
            Text(
              text = "Dom Casmurro",
              style = ext.bookListTitle,
              color = MaterialTheme.colorScheme.onBackground,
              modifier = Modifier.testTag("compare_${prefix}_libron_title"),
            )
            Text(
              text = "Machado de Assis",
              style = ext.bookAuthor,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.testTag("compare_${prefix}_libron_author"),
            )
            Text(
              text = "1899 · 256 PÁGINAS · ISBN 97885359",
              style = ext.monoMetadataCompact,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.testTag("compare_${prefix}_mono_meta"),
            )
          }
        }

        // 2. Progress bar & UI text (Inter vs Allo)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "Progresso da leitura",
              style = ext.uiTitle.copy(fontSize = 14.5.sp),
              color = MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.testTag("compare_${prefix}_ui_title"),
            )
            Text(
              text = "p. 142 de 256 · 55%",
              style = ext.metricRowValue,
              color = MaterialTheme.colorScheme.secondary,
            )
          }
          EditorialProgressBar(progressPercent = 55f)
          Text(
            text = "Última atualização hoje às 20:40 · edição brochura anotada.",
            style = ext.uiBodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("compare_${prefix}_ui_body_small"),
          )
        }

        // 3. Pills & Action Buttons (Inter vs Allo)
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondary,
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              horizontalArrangement = Arrangement.spacedBy(4.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = Icons.Outlined.AutoStories,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondary,
                modifier = Modifier.size(14.dp),
              )
              Text(
                text = "Lendo",
                style = ext.uiLabelMedium,
                color = MaterialTheme.colorScheme.onSecondary,
                modifier = Modifier.testTag("compare_${prefix}_pill_selected"),
              )
            }
          }
          Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
          ) {
            Text(
              text = "Favoritos",
              style = ext.uiLabelMedium,
              color = MaterialTheme.colorScheme.secondary,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
          }
          Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
          ) {
            Text(
              text = "Romance",
              style = ext.uiLabelMedium,
              color = MaterialTheme.colorScheme.secondary,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
        ) {
          Button(
            onClick = {},
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            colors =
              ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
              ),
          ) {
            Icon(
              imageVector = Icons.Outlined.Check,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = "Atualizar",
              style = ext.uiLabel,
              modifier = Modifier.testTag("compare_${prefix}_button_label"),
            )
          }
          OutlinedButton(
            onClick = {},
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline),
          ) {
            Icon(
              imageVector = Icons.Outlined.EditNote,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(text = "Diário", style = ext.uiLabel)
          }
        }

        // 4. Functional prose & form input
        Text(
          text =
            "Anotação rápida: observar como os caracteres de interface dialogam com o título em Libron sem perder nitidez em 14sp.",
          style = ext.uiBody,
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.testTag("compare_${prefix}_ui_body"),
        )

        OutlinedTextField(
          value = noteInput,
          onValueChange = { noteInput = it },
          label = { Text("Nota da sessão", style = ext.uiLabelMedium) },
          textStyle = ext.uiBody.copy(color = MaterialTheme.colorScheme.onSurface),
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    }
  }
}
