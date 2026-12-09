package com.example.feature.dev.allo

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.BookmarkAdded
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.EndSquircleShape
import com.example.core.designsystem.InterFontFamily
import com.example.core.designsystem.TopSquircleShape
import com.example.core.designsystem.components.EditorialEmptyState
import com.example.core.designsystem.components.EditorialProgressBar
import com.example.core.designsystem.components.EditorialSectionHeader
import com.example.core.designsystem.components.EditorialSurfaceCard
import com.example.core.designsystem.components.HairlineDivider
import com.example.core.designsystem.components.readingStatusAccentColor
import com.example.core.designsystem.components.readingStatusLabel
import com.example.core.model.ReadingStatus
import com.example.feature.library.QuickProgressSheet
import com.example.navigation.TopLevelDestination

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AlloComponentLabTab(
  state: AlloLabSessionState,
  onSelectCategory: (AlloComponentCategory) -> Unit,
) {
  var previewUseAllo by rememberSaveable { mutableStateOf(true) }
  var showLiveQuickProgress by remember { mutableStateOf(false) }
  var showLiveConfirmDialog by remember { mutableStateOf(false) }

  Column(
    modifier = Modifier.fillMaxWidth().testTag("allo_tab_components"),
    verticalArrangement = Arrangement.spacedBy(DipeSpacing.lg),
  ) {
    EditorialSectionHeader(
      title = "Laboratório de componentes do Dipe Libris",
      showDivider = true,
    )

    // Family quick switch (Allo vs Inter) right inside component lab
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FilterChip(
        selected = previewUseAllo,
        onClick = { previewUseAllo = true },
        shape = CircleShape,
        colors = alloFilterChipColors(),
        border = null,
        label = {
          Text(
            text = "Allo (${state.activeConfig.formattedSummary()})",
            fontFamily = InterFontFamily,
            fontSize = 12.sp,
          )
        },
        modifier = Modifier.testTag("allo_comp_toggle_allo"),
      )
      FilterChip(
        selected = !previewUseAllo,
        onClick = { previewUseAllo = false },
        shape = CircleShape,
        colors = alloFilterChipColors(),
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
        label = { Text("Inter (produção)", fontFamily = InterFontFamily, fontSize = 12.sp) },
        modifier = Modifier.testTag("allo_comp_toggle_inter"),
      )
    }

    // Category filter chips
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
      verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
    ) {
      AlloComponentCategory.entries.forEach { cat ->
        val selected = state.componentCategory == cat
        FilterChip(
          selected = selected,
          onClick = { onSelectCategory(cat) },
          shape = CircleShape,
          colors = alloFilterChipColors(),
          border =
            if (selected) null
            else BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
          label = { Text(cat.label, fontFamily = InterFontFamily, fontSize = 12.sp) },
          modifier = Modifier.testTag("allo_comp_cat_${cat.name.lowercase()}"),
        )
      }
    }

    ProvideClassicEditorialOrAllo(useAllo = previewUseAllo, config = state.activeConfig) {
      Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.xl)) {
        if (state.componentCategory == AlloComponentCategory.ALL ||
          state.componentCategory == AlloComponentCategory.BUTTONS
        ) {
          ComponentSectionButtons()
        }
        if (state.componentCategory == AlloComponentCategory.ALL ||
          state.componentCategory == AlloComponentCategory.NAVIGATION
        ) {
          ComponentSectionNavigation()
        }
        if (state.componentCategory == AlloComponentCategory.ALL ||
          state.componentCategory == AlloComponentCategory.PILLS
        ) {
          ComponentSectionPillsAndFilters()
        }
        if (state.componentCategory == AlloComponentCategory.ALL ||
          state.componentCategory == AlloComponentCategory.FIELDS
        ) {
          ComponentSectionFieldsAndForms()
        }
        if (state.componentCategory == AlloComponentCategory.ALL ||
          state.componentCategory == AlloComponentCategory.DIALOGS
        ) {
          ComponentSectionDialogsAndSheets(
            onOpenLiveQuickProgress = { showLiveQuickProgress = true },
            onOpenLiveConfirmDialog = { showLiveConfirmDialog = true },
          )
        }
        if (state.componentCategory == AlloComponentCategory.ALL ||
          state.componentCategory == AlloComponentCategory.FUNCTIONAL
        ) {
          ComponentSectionFunctionalTexts()
        }
      }

      if (showLiveQuickProgress) {
        QuickProgressSheet(
          bookTitle = "Dom Casmurro",
          initialPage = 142,
          totalPages = 256,
          initialPercent = 55.4f,
          onDismiss = { showLiveQuickProgress = false },
          onSavePage = { _, _ -> showLiveQuickProgress = false },
          onSavePercent = { _, _ -> showLiveQuickProgress = false },
          onMarkFinished = { showLiveQuickProgress = false },
        )
      }

      if (showLiveConfirmDialog) {
        AlertDialog(
          onDismissRequest = { showLiveConfirmDialog = false },
          shape = MaterialTheme.shapes.large,
          containerColor = MaterialTheme.colorScheme.surface,
          title = {
            Text(
              text = "Remover obra da estante?",
              style = MaterialTheme.typography.headlineSmall,
            )
          },
          text = {
            Text(
              text = "Esta ação experimental simula o diálogo real de confirmação sem remover nenhum livro.",
              style = DipeTheme.typography.uiBody,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          },
          confirmButton = {
            TextButton(onClick = { showLiveConfirmDialog = false }) {
              Text(
                text = "Remover",
                style = DipeTheme.typography.uiLabel,
                color = MaterialTheme.colorScheme.error,
              )
            }
          },
          dismissButton = {
            TextButton(onClick = { showLiveConfirmDialog = false }) {
              Text(text = "Cancelar", style = DipeTheme.typography.uiLabel)
            }
          },
        )
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ComponentSectionButtons() {
  val ext = DipeTheme.typography
  var featuredToggle by remember { mutableStateOf(false) }

  EditorialSurfaceCard(
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    contentPadding = PaddingValues(DipeSpacing.lg),
    modifier = Modifier.testTag("allo_comp_section_buttons"),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.md)) {
      Text(
        text = "5.1 · BOTÕES E AÇÕES",
        style = ext.editorialKicker,
        color = MaterialTheme.colorScheme.secondary,
      )

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
      ) {
        Button(
          onClick = {},
          shape = CircleShape,
          colors =
            ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.primary,
              contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
        ) {
          Text("Atualizar progresso", style = ext.uiLabel, modifier = Modifier.testTag("allo_comp_primary_btn_text"))
        }

        FilledTonalButton(
          onClick = {},
          shape = CircleShape,
        ) {
          Icon(Icons.Outlined.EditNote, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text("Abrir diário", style = ext.uiLabel)
        }

        OutlinedButton(
          onClick = {},
          shape = CircleShape,
          border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline),
        ) {
          Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text("Adicionar edição", style = ext.uiLabel)
        }

        Button(
          onClick = {},
          enabled = false,
          shape = CircleShape,
        ) {
          Text("Salvar (desabilitado)", style = ext.uiLabel)
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        TextButton(onClick = {}) {
          Text("Definir total de páginas", style = ext.uiLabel)
        }

        TextButton(
          onClick = { featuredToggle = !featuredToggle },
        ) {
          Icon(
            imageVector = Icons.Outlined.StarOutline,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.secondary,
          )
          Spacer(Modifier.width(4.dp))
          Text(
            text =
              if (featuredToggle) "Remover destaque"
              else "Destacar na página inicial",
            style = ext.uiLabel,
            color = MaterialTheme.colorScheme.secondary,
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
          IconButton(onClick = {}, modifier = Modifier.minimumInteractiveComponentSize()) {
            Icon(Icons.Outlined.FavoriteBorder, contentDescription = "Favoritar")
          }
          IconButton(onClick = {}, modifier = Modifier.minimumInteractiveComponentSize()) {
            Icon(Icons.Outlined.BookmarkAdded, contentDescription = "Marcar edição")
          }
          IconButton(onClick = {}, modifier = Modifier.minimumInteractiveComponentSize()) {
            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remover", tint = MaterialTheme.colorScheme.error)
          }
        }

        Button(
          onClick = {},
          shape = CircleShape,
          colors =
            ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.secondary,
              contentColor = MaterialTheme.colorScheme.onSecondary,
            ),
        ) {
          Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text("Confirmar registro completo", style = ext.uiLabel, maxLines = 1)
        }
      }
    }
  }
}

@Composable
private fun ComponentSectionNavigation() {
  val ext = DipeTheme.typography
  var selectedBottomIndex by remember { mutableIntStateOf(0) }
  var selectedRailIndex by remember { mutableIntStateOf(1) }

  EditorialSurfaceCard(
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    contentPadding = PaddingValues(DipeSpacing.lg),
    modifier = Modifier.testTag("allo_comp_section_navigation"),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.md)) {
      Text(
        text = "5.2 · NAVEGAÇÃO (BOTTOM SOMENTE ÍCONES + RAIL COM RÓTULOS)",
        style = ext.editorialKicker,
        color = MaterialTheme.colorScheme.secondary,
      )

      // Exact Bottom Navigation replica (icons only, indicator bar, squircle top)
      Surface(
        shape = TopSquircleShape(20.dp),
        color = DipeTheme.colors.bottomNavContainer,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = DipeSpacing.md, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          TopLevelDestination.entries.forEachIndexed { idx, dest ->
            val selected = idx == selectedBottomIndex
            Column(
              modifier =
                Modifier.weight(1f)
                  .clip(MaterialTheme.shapes.medium)
                  .clickable { selectedBottomIndex = idx }
                  .padding(vertical = 6.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
              Box(modifier = Modifier.height(2.5.dp), contentAlignment = Alignment.Center) {
                if (selected) {
                  Box(
                    modifier =
                      Modifier.width(26.dp)
                        .height(2.5.dp)
                        .background(DipeTheme.colors.bottomNavContent, CircleShape)
                  )
                }
              }
              Icon(
                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                contentDescription = stringResource(dest.labelRes),
                tint =
                  if (selected) DipeTheme.colors.bottomNavContent
                  else DipeTheme.colors.bottomNavContentMuted,
                modifier = Modifier.size(23.dp),
              )
            }
          }
        }
      }

      // Side Navigation Rail + Context Menu preview with labels using Allo
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.md),
        verticalAlignment = Alignment.Top,
      ) {
        Surface(
          shape = EndSquircleShape(20.dp),
          color = DipeTheme.colors.bottomNavContainer,
          modifier = Modifier.width(104.dp),
        ) {
          Column(
            modifier = Modifier.padding(horizontal = DipeSpacing.sm, vertical = DipeSpacing.md),
            verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            TopLevelDestination.entries.forEachIndexed { idx, dest ->
              val selected = idx == selectedRailIndex
              val pillBg =
                if (selected) DipeTheme.colors.bottomNavContent.copy(alpha = 0.16f)
                else Color.Transparent
              val fg =
                if (selected) DipeTheme.colors.bottomNavContent
                else DipeTheme.colors.bottomNavContentMuted
              Column(
                modifier =
                  Modifier.fillMaxWidth()
                    .clip(CircleShape)
                    .background(pillBg)
                    .clickable { selectedRailIndex = idx }
                    .padding(vertical = 8.dp, horizontal = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
              ) {
                Icon(
                  imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                  contentDescription = null,
                  tint = fg,
                  modifier = Modifier.size(20.dp),
                )
                Text(
                  text = stringResource(dest.labelRes),
                  style = if (selected) ext.navBarLabelActive else ext.navBarLabel,
                  color = fg,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  textAlign = TextAlign.Center,
                )
              }
            }
          }
        }

        // Contextual menu preview
        EditorialSurfaceCard(
          containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
          border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
          contentPadding = PaddingValues(vertical = DipeSpacing.xs),
          modifier = Modifier.weight(1f),
        ) {
          DropdownMenuItem(
            text = { Text("Editar metadados", style = ext.uiBody) },
            leadingIcon = { Icon(Icons.Outlined.EditNote, contentDescription = null, modifier = Modifier.size(18.dp)) },
            onClick = {},
          )
          DropdownMenuItem(
            text = { Text("Destacar na página inicial", style = ext.uiBody) },
            leadingIcon = { Icon(Icons.Outlined.StarOutline, contentDescription = null, modifier = Modifier.size(18.dp)) },
            onClick = {},
          )
          DropdownMenuItem(
            text = { Text("Remover da biblioteca", style = ext.uiBody, color = MaterialTheme.colorScheme.error) },
            leadingIcon = {
              Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
            },
            onClick = {},
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ComponentSectionPillsAndFilters() {
  val ext = DipeTheme.typography
  var selectedStatus by remember { mutableStateOf(ReadingStatus.READING) }
  var favoritesOnly by remember { mutableStateOf(true) }
  var selectedTag by remember { mutableStateOf("Romance") }

  EditorialSurfaceCard(
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    contentPadding = PaddingValues(DipeSpacing.lg),
    modifier = Modifier.testTag("allo_comp_section_pills"),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.md)) {
      Text(
        text = "5.3 · PILLS, CHIPS E FILTROS",
        style = ext.editorialKicker,
        color = MaterialTheme.colorScheme.secondary,
      )

      // Production-matched Dipe Libris editorial pills (selected vs unselected)
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
      ) {
        ReadingStatus.entries.forEach { status ->
          val selected = selectedStatus == status
          val bg =
            if (selected) DipeTheme.colors.filterPillSelectedContainer
            else DipeTheme.colors.filterPillContainer
          val fg =
            if (selected) DipeTheme.colors.filterPillSelectedContent
            else DipeTheme.colors.filterPillContent
          Surface(
            onClick = { selectedStatus = status },
            shape = CircleShape,
            color = bg,
            border =
              if (selected) null
              else BorderStroke(0.6.dp, DipeTheme.colors.controlBorder),
            modifier = Modifier.defaultMinSize(minHeight = 36.dp),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
              horizontalArrangement = Arrangement.spacedBy(5.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              if (selected) {
                Icon(
                  imageVector = Icons.Outlined.AutoStories,
                  contentDescription = null,
                  tint = fg,
                  modifier = Modifier.size(14.dp),
                )
              }
              Text(
                text = readingStatusLabel(status),
                style = ext.uiLabelMedium,
                color = fg,
                maxLines = 1,
              )
            }
          }
        }
      }

      // Icon + text filter pills & category tags
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
      ) {
        Surface(
          onClick = { favoritesOnly = !favoritesOnly },
          shape = CircleShape,
          color =
            if (favoritesOnly) DipeTheme.colors.filterPillSelectedContainer
            else DipeTheme.colors.filterPillContainer,
          border =
            if (favoritesOnly) null
            else BorderStroke(0.6.dp, DipeTheme.colors.controlBorder),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = if (favoritesOnly) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
              contentDescription = null,
              tint =
                if (favoritesOnly) DipeTheme.colors.filterPillSelectedContent
                else DipeTheme.colors.filterPillContent,
              modifier = Modifier.size(14.dp),
            )
            Text(
              text = "Favoritos",
              style = ext.uiLabelMedium,
              color =
                if (favoritesOnly) DipeTheme.colors.filterPillSelectedContent
                else DipeTheme.colors.filterPillContent,
            )
          }
        }

        Surface(
          shape = CircleShape,
          color = DipeTheme.colors.filterPillContainer,
          border = BorderStroke(0.6.dp, DipeTheme.colors.controlBorder),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Outlined.FilterList,
              contentDescription = null,
              tint = DipeTheme.colors.filterPillContent,
              modifier = Modifier.size(14.dp),
            )
            Text(
              text = "Filtros (2)",
              style = ext.uiLabelMedium,
              color = DipeTheme.colors.filterPillContent,
            )
          }
        }

        listOf("Romance", "Crônica", "Ensaio", "Poesia").forEach { tag ->
          val active = selectedTag == tag
          Surface(
            onClick = { selectedTag = tag },
            shape = CircleShape,
            color =
              if (active) DipeTheme.colors.filterPillSelectedContainer
              else DipeTheme.colors.filterPillContainer,
            border =
              if (active) null
              else BorderStroke(0.6.dp, DipeTheme.colors.controlBorder),
          ) {
            Text(
              text = tag,
              style = ext.uiLabelMedium,
              color =
                if (active) DipeTheme.colors.filterPillSelectedContent
                else DipeTheme.colors.filterPillContent,
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            )
          }
        }
      }

      // Status accent indicator chip
      Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier =
            Modifier.size(8.dp)
              .clip(CircleShape)
              .background(readingStatusAccentColor(selectedStatus))
        )
        Text(
          text = "Status ativo: ${readingStatusLabel(selectedStatus)} · Tag: $selectedTag",
          style = ext.uiBodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun ComponentSectionFieldsAndForms() {
  val ext = DipeTheme.typography
  var searchText by remember { mutableStateOf("Dom Casmurro") }
  var isbnText by remember { mutableStateOf("9788535902774") }
  var pageInput by remember { mutableStateOf("142") }
  var invalidPagesInput by remember { mutableStateOf("0") }
  var notesInput by remember { mutableStateOf("Anotação de leitura com leitura confortável em 14sp.") }

  EditorialSurfaceCard(
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    contentPadding = PaddingValues(DipeSpacing.lg),
    modifier = Modifier.testTag("allo_comp_section_fields"),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.md)) {
      Text(
        text = "5.4 · CAMPOS E FORMULÁRIOS",
        style = ext.editorialKicker,
        color = MaterialTheme.colorScheme.secondary,
      )

      OutlinedTextField(
        value = searchText,
        onValueChange = { searchText = it },
        placeholder = { Text("Buscar título, autor ou ISBN", style = ext.uiBody) },
        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
        trailingIcon = {
          Row {
            IconButton(onClick = { searchText = "" }) {
              Icon(Icons.Outlined.Close, contentDescription = "Limpar")
            }
            IconButton(onClick = {}) {
              Icon(Icons.Outlined.QrCodeScanner, contentDescription = "Scanner ISBN")
            }
          }
        },
        textStyle = ext.uiBody.copy(color = MaterialTheme.colorScheme.onSurface),
        shape = CircleShape,
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
      ) {
        OutlinedTextField(
          value = isbnText,
          onValueChange = { isbnText = it },
          label = { Text("ISBN-13", style = ext.uiLabelMedium) },
          supportingText = { Text("13 dígitos sem hífen", style = ext.uiBodySmall) },
          textStyle = ext.uiBody,
          singleLine = true,
          modifier = Modifier.weight(1.3f),
        )
        OutlinedTextField(
          value = pageInput,
          onValueChange = { pageInput = it },
          label = { Text("Página", style = ext.uiLabelMedium) },
          supportingText = { Text("de 256", style = ext.uiBodySmall) },
          textStyle = ext.uiBody,
          singleLine = true,
          modifier = Modifier.weight(0.9f),
        )
      }

      OutlinedTextField(
        value = invalidPagesInput,
        onValueChange = { invalidPagesInput = it },
        isError = true,
        label = { Text("Total de páginas", style = ext.uiLabelMedium) },
        supportingText = {
          Text(
            text = "Informe um valor válido entre 1 e 50.000 páginas.",
            style = ext.uiBodySmall,
            color = MaterialTheme.colorScheme.error,
          )
        },
        textStyle = ext.uiBody,
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )

      OutlinedTextField(
        value = notesInput,
        onValueChange = { notesInput = it },
        label = { Text("Nota rápida (opcional)", style = ext.uiLabelMedium) },
        supportingText = { Text("Fica salva no histórico da sessão atual.", style = ext.uiBodySmall) },
        textStyle = ext.uiBody,
        minLines = 2,
        maxLines = 4,
        modifier = Modifier.fillMaxWidth(),
      )
    }
  }
}

@Composable
private fun ComponentSectionDialogsAndSheets(
  onOpenLiveQuickProgress: () -> Unit,
  onOpenLiveConfirmDialog: () -> Unit,
) {
  val ext = DipeTheme.typography
  EditorialSurfaceCard(
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    contentPadding = PaddingValues(DipeSpacing.lg),
    modifier = Modifier.testTag("allo_comp_section_dialogs"),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.md)) {
      Text(
        text = "5.5 · DIÁLOGOS, SHEETS E ESTADOS VAZIOS",
        style = ext.editorialKicker,
        color = MaterialTheme.colorScheme.secondary,
      )

      // Inline Quick Progress Sheet representation
      EditorialSurfaceCard(
        containerColor = DipeTheme.colors.surfaceElevated,
        shape = TopSquircleShape(20.dp),
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
        contentPadding = PaddingValues(DipeSpacing.md),
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm)) {
          Text(
            text = "ATUALIZAR PROGRESSO · QUICK SHEET",
            style = ext.editorialKicker,
            color = MaterialTheme.colorScheme.secondary,
          )
          Text(
            text = "Dom Casmurro",
            style = ext.bookListTitle,
            color = MaterialTheme.colorScheme.onBackground,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
          ) {
            Text(
              text = "p. 142 de 256",
              style = ext.uiTitle,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = "55%",
              style = ext.monoMetadata,
              color = MaterialTheme.colorScheme.secondary,
            )
          }
          EditorialProgressBar(progressPercent = 55f)
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
          ) {
            OutlinedButton(
              onClick = onOpenLiveQuickProgress,
              shape = CircleShape,
              modifier = Modifier.weight(1f),
            ) {
              Text("Abrir sheet real", style = ext.uiLabel, maxLines = 1)
            }
            Button(
              onClick = onOpenLiveConfirmDialog,
              shape = CircleShape,
              modifier = Modifier.weight(1f),
            ) {
              Text("Testar diálogo", style = ext.uiLabel, maxLines = 1)
            }
          }
        }
      }

      // Empty state using real production EditorialEmptyState
      EditorialEmptyState(
        icon = Icons.AutoMirrored.Outlined.LibraryBooks,
        title = "Nenhum volume em leitura",
        body = "Escolha um livro da sua biblioteca para iniciar uma jornada e acompanhar páginas ou porcentagem.",
        actionLabel = "Explorar biblioteca",
        onAction = {},
      )
    }
  }
}

@Composable
private fun ComponentSectionFunctionalTexts() {
  val ext = DipeTheme.typography
  EditorialSurfaceCard(
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    contentPadding = PaddingValues(DipeSpacing.lg),
    modifier = Modifier.testTag("allo_comp_section_functional"),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm)) {
      Text(
        text = "5.6 · TEXTOS FUNCIONAIS E MICROTEXTOS",
        style = ext.editorialKicker,
        color = MaterialTheme.colorScheme.secondary,
      )
      Text("Título de seção funcional (uiTitle · 16sp SemiBold)", style = ext.uiTitle)
      Text(
        text =
          "Corpo de interface padrão (bodyLarge · 15.5sp): Ao concluir uma leitura, a sessão atual é encerrada e preservada integralmente nas estatísticas.",
        style = MaterialTheme.typography.bodyLarge,
      )
      Text(
        text = "Texto de apoio (uiBody · 14sp): Última leitura registrada ontem às 21:15 (+28 páginas).",
        style = ext.uiBody,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = "Microtexto auxiliar (uiBodySmall · 12.5sp): Opcional · visível apenas nas notas da edição.",
        style = ext.uiBodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      HairlineDivider()
      Text(
        text = "Sucesso: Livro destacado na página inicial com sucesso.",
        style = ext.uiLabel,
        color = MaterialTheme.colorScheme.tertiary,
      )
      Text(
        text = "Erro: Não foi possível conectar à busca bibliográfica sem acesso à rede.",
        style = ext.uiLabel,
        color = MaterialTheme.colorScheme.error,
      )
    }
  }
}
