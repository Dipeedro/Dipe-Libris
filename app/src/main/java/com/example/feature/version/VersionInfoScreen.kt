package com.example.feature.version

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.LocalDipeTypography
import com.example.core.designsystem.WindowWidthClass
import com.example.core.designsystem.components.EditorialSectionHeader
import com.example.core.designsystem.components.EditorialSubscreenTopBar
import com.example.core.designsystem.components.EditorialSurfaceCard
import com.example.core.history.ChangelogPackage
import com.example.core.history.HistoryRepository

private sealed interface VersionInfoState {
  data object Loading : VersionInfoState
  data object Error : VersionInfoState
  data class Loaded(val changelog: ChangelogPackage) : VersionInfoState
}

/**
 * Public version history: the approved retrospective changelog
 * (11 versions, 113 items), editorial language only — no hashes or
 * technical jargon. The current-version block at the top is also the
 * hidden seven-tap target; it gives no visual or haptic feedback while
 * counting and looks exactly like a plain version label.
 */
@Composable
fun VersionInfoScreen(
  widthClass: WindowWidthClass,
  onNavigateBack: () -> Unit,
  onUnlockDevMode: () -> Unit,
  modifier: Modifier = Modifier,
  repository: HistoryRepository? = null,
) {
  val context = LocalContext.current
  val historyRepository = remember(repository) { repository ?: HistoryRepository(context) }
  val state by
    produceState<VersionInfoState>(VersionInfoState.Loading, historyRepository) {
      value =
        try {
          VersionInfoState.Loaded(historyRepository.changelog())
        } catch (t: Throwable) {
          VersionInfoState.Error
        }
    }
  val tapCounter = remember { TapCounter(clock = { System.currentTimeMillis() }) }
  DisposableEffect(tapCounter) { onDispose { tapCounter.reset() } }
  var expandedVersion by remember { mutableStateOf<String?>(BuildConfig.VERSION_NAME) }
  var detailedVersions by remember { mutableStateOf<Set<String>>(emptySet()) }
  val horizontalPadding = DipeSpacing.horizontalMargin(widthClass)

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.widthIn(max = 820.dp).fillMaxSize().testTag("version_info_list"),
      contentPadding =
        PaddingValues(
          start = horizontalPadding,
          end = horizontalPadding,
          top = DipeSpacing.md,
          bottom = DipeSpacing.xxl,
        ),
      verticalArrangement = Arrangement.spacedBy(DipeSpacing.lg),
    ) {
      item(key = "version_top_bar") {
        EditorialSubscreenTopBar(
          title = stringResource(R.string.version_history_title),
          backButtonTag = "version_info_back_button",
          onNavigateBack = onNavigateBack,
        )
      }
      item(key = "version_current") {
        Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
          Text(
            text =
              stringResource(R.string.version_history_current, BuildConfig.VERSION_NAME),
            style = LocalDipeTypography.current.monoMetadata,
            color = MaterialTheme.colorScheme.onSurface,
            modifier =
              Modifier.testTag("version_info_current_version")
                .clickable(
                  interactionSource = remember { MutableInteractionSource() },
                  indication = null,
                ) {
                  if (tapCounter.onTap()) onUnlockDevMode()
                }
                .padding(vertical = DipeSpacing.xs),
          )
          Text(
            text = stringResource(R.string.version_history_intro),
            style = DipeTheme.typography.uiBodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      when (val current = state) {
        VersionInfoState.Loading ->
          item(key = "version_loading") {
            Text(
              text = stringResource(R.string.version_history_loading),
              style = DipeTheme.typography.uiBodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        VersionInfoState.Error ->
          item(key = "version_error") {
            Text(
              text = stringResource(R.string.version_history_error),
              style = DipeTheme.typography.uiBodySmall,
              color = MaterialTheme.colorScheme.error,
            )
          }
        is VersionInfoState.Loaded ->
          items(current.changelog.versions.asReversed(), key = { it.number }) { version ->
            val expanded = expandedVersion == version.number
            val isCurrent = version.number == BuildConfig.VERSION_NAME
            EditorialSurfaceCard(
              containerColor =
                if (isCurrent) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerLow,
              contentPadding = PaddingValues(DipeSpacing.md),
              modifier = Modifier.testTag("version_info_${version.number}"),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = "${version.number} — ${version.title}",
                    style = DipeTheme.typography.uiTitle,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  if (isCurrent) {
                    Text(
                      text = stringResource(R.string.version_history_current_badge),
                      style = DipeTheme.typography.uiLabel,
                      color = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.testTag("version_info_current_badge"),
                    )
                  }
                  if (version.period.isNotBlank()) {
                    Text(
                      text = version.period,
                      style = DipeTheme.typography.uiBodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
                TextButton(
                  onClick = { expandedVersion = if (expanded) null else version.number },
                  modifier = Modifier.testTag("version_info_toggle_${version.number}"),
                ) {
                  Text(text = if (expanded) "−" else "+")
                }
              }
              if (expanded) {
                if (version.summary.isNotBlank()) {
                  Text(
                    text = version.summary,
                    style = DipeTheme.typography.uiBodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = DipeSpacing.sm),
                  )
                }
                version.highlights.forEach { highlight ->
                  Text(
                    text = "✦  $highlight",
                    style = DipeTheme.typography.uiBodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = DipeSpacing.xs),
                  )
                }
                if (version.items.any { it.detail.isNotBlank() }) {
                  val detailed = version.number in detailedVersions
                  TextButton(
                    onClick = {
                      detailedVersions =
                        if (detailed) detailedVersions - version.number
                        else detailedVersions + version.number
                    },
                    modifier = Modifier.testTag("version_info_details_toggle_${version.number}"),
                  ) {
                    Text(
                      text =
                        stringResource(
                          if (detailed) R.string.version_history_hide_details
                          else R.string.version_history_show_details
                        )
                    )
                  }
                }
                val grouped = version.items.groupBy { it.type }
                listOf("novidade", "melhoria", "correcao", "remocao").forEach { type ->
                  val groupItems = grouped[type].orEmpty()
                  if (groupItems.isNotEmpty()) {
                    EditorialSectionHeader(
                      title =
                        stringResource(
                          when (type) {
                            "novidade" -> R.string.version_item_new
                            "melhoria" -> R.string.version_item_improvement
                            "correcao" -> R.string.version_item_fix
                            else -> R.string.version_item_removal
                          }
                        ),
                      modifier = Modifier.padding(top = DipeSpacing.md),
                    )
                    groupItems.forEach { item ->
                      Text(
                        text = "•  ${item.text}",
                        style = DipeTheme.typography.uiBodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = DipeSpacing.xs),
                      )
                      if (version.number in detailedVersions && item.detail.isNotBlank()) {
                        Text(
                          text = item.detail,
                          style = DipeTheme.typography.uiBodySmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                          modifier = Modifier.padding(start = DipeSpacing.md, top = DipeSpacing.xs),
                        )
                      }
                    }
                  }
                }
              }
            }
          }
      }
    }
  }
}
