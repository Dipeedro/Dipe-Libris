package com.example.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.core.data.local.preferences.UserPreferences
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.InkColorScheme
import com.example.core.designsystem.LocalDipeTypography
import com.example.core.designsystem.PaperColorScheme
import com.example.core.designsystem.SepiaColorScheme
import com.example.core.designsystem.WindowWidthClass
import com.example.core.designsystem.components.EditorialSectionHeader
import com.example.core.designsystem.components.EditorialSubscreenTopBar
import com.example.core.designsystem.components.EditorialSurfaceCard
import com.example.core.dev.DevToolsBridge
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import com.example.core.model.LibraryViewMode
import com.example.core.sensory.SensoryEvent
import com.example.core.sensory.rememberSensoryDispatcher

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
  preferences: UserPreferences,
  widthClass: WindowWidthClass,
  onSelectLanguage: (AppLanguage) -> Unit,
  onSelectTheme: (AppThemeMode) -> Unit,
  onSelectDefaultLibraryView: (LibraryViewMode) -> Unit,
  onToggleReduceMotion: (Boolean) -> Unit,
  onNavigateBack: () -> Unit,
  modifier: Modifier = Modifier,
  onToggleSoundEffects: (Boolean) -> Unit = {},
  onToggleHapticFeedback: (Boolean) -> Unit = {},
  onOpen3dLab: (() -> Unit)? = null,
  onOpenVersionHistory: (() -> Unit)? = null,
) {
  val listState = rememberLazyListState()
  val sensory = rememberSensoryDispatcher()
  val horizontalPadding = DipeSpacing.horizontalMargin(widthClass)

  val chipColors =
    FilterChipDefaults.filterChipColors(
      selectedContainerColor = MaterialTheme.colorScheme.primary,
      selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
      selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
      containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
      labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      state = listState,
      modifier = Modifier.widthIn(max = 820.dp).fillMaxSize().testTag("settings_lazy_column"),
      contentPadding =
        PaddingValues(
          start = horizontalPadding,
          end = horizontalPadding,
          top = DipeSpacing.md,
          bottom = DipeSpacing.xxl,
        ),
      verticalArrangement = Arrangement.spacedBy(DipeSpacing.xl),
    ) {
      item(key = "settings_top_bar", contentType = "top_bar") {
        EditorialSubscreenTopBar(
          title = stringResource(R.string.settings_title),
          backButtonTag = "settings_back_button",
          onNavigateBack = onNavigateBack,
        )
      }

      // Language Selection
      item(key = "settings_language", contentType = "chip_section") {
        Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.md)) {
          EditorialSectionHeader(title = stringResource(R.string.settings_section_language))
          EditorialSurfaceCard(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            contentPadding = PaddingValues(DipeSpacing.md),
          ) {
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
              verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
            ) {
              AppLanguage.entries.forEach { language ->
                val selected = preferences.language == language
                FilterChip(
                  selected = selected,
                  onClick = {
                    if (!selected) sensory(SensoryEvent.FilterChipToggled)
                    onSelectLanguage(language)
                  },
                  shape = CircleShape,
                  colors = chipColors,
                  border = null,
                  leadingIcon =
                    if (selected) {
                      {
                        Icon(
                          Icons.Outlined.Check,
                          contentDescription = null,
                          modifier = Modifier.size(16.dp),
                        )
                      }
                    } else null,
                  label = {
                    Text(
                      text =
                        when (language) {
                          AppLanguage.PORTUGUESE_BR -> stringResource(R.string.settings_lang_pt_br)
                          AppLanguage.ENGLISH -> stringResource(R.string.settings_lang_en)
                        },
                      style = DipeTheme.typography.uiLabel,
                    )
                  },
                  modifier = Modifier.testTag("settings_language_${language.name.lowercase()}"),
                )
              }
            }
          }
        }
      }

      // Theme Selection with mini-screen preview swatches
      item(key = "settings_theme", contentType = "theme_section") {
        Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.md)) {
          EditorialSectionHeader(title = stringResource(R.string.settings_section_theme))
          val themes = AppThemeMode.entries
          if (widthClass == WindowWidthClass.COMPACT) {
            Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm)) {
              themes.chunked(2).forEach { rowModes ->
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
                ) {
                  rowModes.forEach { mode ->
                    ThemeSwatchCard(
                      mode = mode,
                      label = themeModeLabel(mode),
                      selected = preferences.themeMode == mode,
                      onClick = {
                        if (preferences.themeMode != mode) sensory(SensoryEvent.FilterChipToggled)
                        onSelectTheme(mode)
                      },
                      modifier =
                        Modifier.weight(1f)
                          .testTag("settings_theme_${mode.name.lowercase()}"),
                    )
                  }
                }
              }
            }
          } else {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
            ) {
              themes.forEach { mode ->
                ThemeSwatchCard(
                  mode = mode,
                  label = themeModeLabel(mode),
                  selected = preferences.themeMode == mode,
                  onClick = {
                    if (preferences.themeMode != mode) sensory(SensoryEvent.FilterChipToggled)
                    onSelectTheme(mode)
                  },
                  modifier =
                    Modifier.weight(1f)
                      .testTag("settings_theme_${mode.name.lowercase()}"),
                )
              }
            }
          }
        }
      }

      // General Preferences
      item(key = "settings_general", contentType = "general_section") {
        Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.md)) {
          EditorialSectionHeader(title = stringResource(R.string.settings_section_general))
          EditorialSurfaceCard(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            contentPadding = PaddingValues(DipeSpacing.md),
          ) {
            Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.md)) {
              Text(
                text = stringResource(R.string.settings_default_library_view),
                style = DipeTheme.typography.uiLabel,
                color = MaterialTheme.colorScheme.onSurface,
              )
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
              ) {
                LibraryViewMode.entries.forEach { mode ->
                  val selected = preferences.defaultLibraryViewMode == mode
                  FilterChip(
                    selected = selected,
                    onClick = {
                      if (!selected) sensory(SensoryEvent.FilterChipToggled)
                      onSelectDefaultLibraryView(mode)
                    },
                    shape = CircleShape,
                    colors = chipColors,
                    border = null,
                    label = {
                      Text(
                        text =
                          when (mode) {
                            LibraryViewMode.GRID -> stringResource(R.string.library_view_grid)
                            LibraryViewMode.LIST -> stringResource(R.string.library_view_list)
                            LibraryViewMode.SHELF -> stringResource(R.string.library_view_shelf)
                            LibraryViewMode.GALLERY -> stringResource(R.string.library_view_gallery)
                          },
                        style = DipeTheme.typography.uiLabel,
                      )
                    },
                    modifier = Modifier.testTag("settings_default_view_${mode.name.lowercase()}"),
                  )
                }
              }

              Spacer(modifier = Modifier.height(DipeSpacing.xs))

              Row(
                modifier =
                  Modifier.fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .clickable {
                      sensory(SensoryEvent.FilterChipToggled)
                      onToggleReduceMotion(!preferences.reduceMotion)
                    }
                    .padding(vertical = DipeSpacing.xs)
                    .testTag("settings_reduce_motion_row"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(
                  modifier = Modifier.weight(1f).padding(end = DipeSpacing.md),
                  verticalArrangement = Arrangement.spacedBy(DipeSpacing.xxs),
                ) {
                  Text(
                    text = stringResource(R.string.settings_reduce_motion),
                    style = DipeTheme.typography.uiTitle.copy(fontSize = 15.5.sp, lineHeight = 21.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  Text(
                    text = stringResource(R.string.settings_reduce_motion_desc),
                    style = DipeTheme.typography.uiBodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Switch(
                  checked = preferences.reduceMotion,
                  onCheckedChange = { enabled ->
                    sensory(SensoryEvent.FilterChipToggled)
                    onToggleReduceMotion(enabled)
                  },
                  modifier = Modifier.testTag("settings_reduce_motion_switch"),
                )
              }

              Row(
                modifier =
                  Modifier.fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .clickable { onToggleSoundEffects(!preferences.soundEffectsEnabled) }
                    .padding(vertical = DipeSpacing.xs)
                    .testTag("settings_sound_effects_row"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(
                  modifier = Modifier.weight(1f).padding(end = DipeSpacing.md),
                  verticalArrangement = Arrangement.spacedBy(DipeSpacing.xxs),
                ) {
                  Text(
                    text = stringResource(R.string.settings_sound_effects),
                    style = DipeTheme.typography.uiTitle.copy(fontSize = 15.5.sp, lineHeight = 21.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  Text(
                    text = stringResource(R.string.settings_sound_effects_desc),
                    style = DipeTheme.typography.uiBodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Switch(
                  checked = preferences.soundEffectsEnabled,
                  onCheckedChange = onToggleSoundEffects,
                  modifier = Modifier.testTag("settings_sound_effects_switch"),
                )
              }

              Row(
                modifier =
                  Modifier.fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .clickable { onToggleHapticFeedback(!preferences.hapticFeedbackEnabled) }
                    .padding(vertical = DipeSpacing.xs)
                    .testTag("settings_haptic_feedback_row"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(
                  modifier = Modifier.weight(1f).padding(end = DipeSpacing.md),
                  verticalArrangement = Arrangement.spacedBy(DipeSpacing.xxs),
                ) {
                  Text(
                    text = stringResource(R.string.settings_haptic_feedback),
                    style = DipeTheme.typography.uiTitle.copy(fontSize = 15.5.sp, lineHeight = 21.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  Text(
                    text = stringResource(R.string.settings_haptic_feedback_desc),
                    style = DipeTheme.typography.uiBodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Switch(
                  checked = preferences.hapticFeedbackEnabled,
                  onCheckedChange = onToggleHapticFeedback,
                  modifier = Modifier.testTag("settings_haptic_feedback_switch"),
                )
              }
            }
          }
        }
      }

      // Application Info
      item(key = "settings_app_info", contentType = "app_info") {
        Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm)) {
          EditorialSectionHeader(title = stringResource(R.string.settings_section_app_info))
          EditorialSurfaceCard(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.65f),
            contentPadding = PaddingValues(DipeSpacing.md),
          ) {
            Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
              Text(
                text = stringResource(R.string.settings_about_version, BuildConfig.VERSION_NAME),
                style = LocalDipeTypography.current.monoMetadata,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("settings_app_version"),
              )
              Text(
                text = stringResource(R.string.settings_about_privacy),
                style = DipeTheme.typography.uiBodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              if (onOpenVersionHistory != null) {
                Row(
                  modifier =
                    Modifier.fillMaxWidth()
                      .defaultMinSize(minHeight = 52.dp)
                      .clickable { onOpenVersionHistory() }
                      .padding(vertical = DipeSpacing.xs)
                      .testTag("settings_open_version_history"),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Column(
                    modifier = Modifier.weight(1f).padding(end = DipeSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(DipeSpacing.xxs),
                  ) {
                    Text(
                      text = stringResource(R.string.settings_about_history),
                      style =
                        DipeTheme.typography.uiTitle.copy(fontSize = 15.5.sp, lineHeight = 21.sp),
                      color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                      text = stringResource(R.string.settings_about_history_desc),
                      style = DipeTheme.typography.uiBodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
        }
      }

      if (onOpen3dLab != null && DevToolsBridge.isLabAvailable && BuildConfig.DEBUG) {
        item(key = "settings_dev_tools", contentType = "dev_section") {
          Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.md)) {
            EditorialSectionHeader(title = DevToolsBridge.devLabSectionTitle())
            EditorialSurfaceCard(
              containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
              contentPadding = PaddingValues(DipeSpacing.md),
              onClick = {
                sensory(SensoryEvent.FilterChipToggled)
                onOpen3dLab()
              },
              modifier = Modifier.testTag("settings_open_3d_lab"),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Row(
                  modifier = Modifier.weight(1f).padding(end = DipeSpacing.md),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(DipeSpacing.md),
                ) {
                  Box(
                    modifier =
                      Modifier.size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center,
                  ) {
                    Icon(
                      imageVector = Icons.Outlined.ViewInAr,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.secondary,
                      modifier = Modifier.size(20.dp),
                    )
                  }
                  Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.xxs)) {
                    Text(
                      text = DevToolsBridge.devLabEntryTitle(),
                      style =
                        DipeTheme.typography.uiTitle.copy(fontSize = 15.5.sp, lineHeight = 21.sp),
                      color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                      text = DevToolsBridge.devLabEntryDescription(),
                      style = DipeTheme.typography.uiBodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
                Icon(
                  imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
private fun themeModeLabel(mode: AppThemeMode): String =
  when (mode) {
    AppThemeMode.SYSTEM -> stringResource(R.string.settings_theme_system)
    AppThemeMode.PAPER -> stringResource(R.string.settings_theme_paper)
    AppThemeMode.INK -> stringResource(R.string.settings_theme_ink)
    AppThemeMode.SEPIA -> stringResource(R.string.settings_theme_sepia)
  }

@Composable
private fun ThemeSwatchCard(
  mode: AppThemeMode,
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    onClick = onClick,
    shape = MaterialTheme.shapes.large,
    color =
      if (selected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
      else MaterialTheme.colorScheme.surfaceContainerLowest,
    border =
      if (selected) BorderStroke(1.25.dp, MaterialTheme.colorScheme.secondary)
      else null,
    modifier = modifier.defaultMinSize(minHeight = 72.dp),
  ) {
    Row(
      modifier = Modifier.padding(12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
    ) {
      Box(
        modifier =
          Modifier.size(36.dp)
            .clip(CircleShape)
            .border(
              width = 0.75.dp,
              color = MaterialTheme.colorScheme.outlineVariant,
              shape = CircleShape,
            ),
      ) {
        when (mode) {
          AppThemeMode.PAPER -> {
            Box(modifier = Modifier.fillMaxSize().background(PaperColorScheme.background)) {
              Box(
                modifier =
                  Modifier.align(Alignment.BottomEnd)
                    .padding(7.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(PaperColorScheme.secondary),
              )
            }
          }
          AppThemeMode.INK -> {
            Box(modifier = Modifier.fillMaxSize().background(InkColorScheme.background)) {
              Box(
                modifier =
                  Modifier.align(Alignment.BottomEnd)
                    .padding(7.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(InkColorScheme.secondary),
              )
            }
          }
          AppThemeMode.SEPIA -> {
            Box(modifier = Modifier.fillMaxSize().background(SepiaColorScheme.background)) {
              Box(
                modifier =
                  Modifier.align(Alignment.BottomEnd)
                    .padding(7.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(SepiaColorScheme.secondary),
              )
            }
          }
          AppThemeMode.SYSTEM -> {
            Row(modifier = Modifier.fillMaxSize()) {
              Box(
                modifier =
                  Modifier.weight(1f).fillMaxHeight().background(PaperColorScheme.background),
              )
              Box(
                modifier =
                  Modifier.weight(1f).fillMaxHeight().background(InkColorScheme.background),
              )
            }
          }
        }
      }

      Text(
        text = label,
        style = DipeTheme.typography.uiTitle.copy(fontSize = 13.5.sp, lineHeight = 18.sp),
        color =
          if (selected) MaterialTheme.colorScheme.secondary
          else MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
    }
  }
}
