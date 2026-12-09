package com.example.feature.dev.allo

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.WindowWidthClass
import com.example.core.model.AppThemeMode

@Composable
fun AlloTypographyLabScreen(
  initialThemeMode: AppThemeMode = AppThemeMode.PAPER,
  onNavigateBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var sessionState by remember(initialThemeMode) {
    mutableStateOf(AlloLabSessionState(themeMode = initialThemeMode))
  }

  val updateActiveConfig: (AlloAxisConfig.() -> AlloAxisConfig) -> Unit = { transform ->
    sessionState =
      if (sessionState.activeSlot == AlloComparisonSlot.A) {
        sessionState.copy(configA = sessionState.configA.transform().normalized())
      } else {
        sessionState.copy(configB = sessionState.configB.transform().normalized())
      }
  }

  // Strictly isolated DipeLibrisTheme subtree — zero changes to global production preferences
  DipeLibrisTheme(themeMode = sessionState.themeMode) {
    Surface(
      modifier = modifier.fillMaxSize().testTag("allo_typography_lab_root"),
      color = DipeTheme.colors.canvas,
    ) {
      BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val availableWidth = maxWidth
        val widthClass = WindowWidthClass.fromWidth(availableWidth)
        val horizontalPadding = DipeSpacing.horizontalMargin(widthClass)
        val columnCap = if (widthClass == WindowWidthClass.EXPANDED) 1040.dp else 820.dp
        val listState = rememberLazyListState()

        LazyColumn(
          state = listState,
          modifier = Modifier.widthIn(max = columnCap).fillMaxSize().testTag("allo_lab_list"),
          contentPadding =
            PaddingValues(
              start = horizontalPadding,
              end = horizontalPadding,
              top = DipeSpacing.md,
              bottom = DipeSpacing.xxl,
            ),
          verticalArrangement = Arrangement.spacedBy(DipeSpacing.lg),
        ) {
          item(key = "allo_header", contentType = "header") {
            AlloLabHeaderAndTabs(
              state = sessionState,
              availableWidth = availableWidth,
              widthClass = widthClass,
              onSelectTab = { tab -> sessionState = sessionState.copy(activeTab = tab) },
              onSelectTheme = { mode -> sessionState = sessionState.copy(themeMode = mode) },
              onNavigateBack = onNavigateBack,
            )
          }

          item(key = "allo_persistent_dock", contentType = "dock") {
            AlloPersistentVariableDock(
              state = sessionState,
              onSelectSlot = { slot -> sessionState = sessionState.copy(activeSlot = slot) },
              onUpdateWeight = { w -> updateActiveConfig { copy(weight = w) } },
              onUpdateOpsz = { o -> updateActiveConfig { copy(opticalSize = o) } },
              onUpdateRoundness = { r -> updateActiveConfig { copy(roundness = r) } },
              onApplyPreset = { presetConfig -> updateActiveConfig { presetConfig } },
              onResetActiveConfig = { updateActiveConfig { AlloAxisConfig.Default } },
              onCopySlotToOther = {
                sessionState =
                  if (sessionState.activeSlot == AlloComparisonSlot.A) {
                    sessionState.copy(configB = sessionState.configA)
                  } else {
                    sessionState.copy(configA = sessionState.configB)
                  }
              },
              onToggleExpanded = {
                sessionState = sessionState.copy(isDockExpanded = !sessionState.isDockExpanded)
              },
            )
          }

          item(key = "allo_tab_content_${sessionState.activeTab.name}", contentType = "tab_body") {
            when (sessionState.activeTab) {
              AlloLabTab.STUDIO -> {
                AlloVariableStudioTab(
                  state = sessionState,
                  widthClass = widthClass,
                  onSelectWeight = { w -> updateActiveConfig { copy(weight = w) } },
                  onSelectSlot = { slot -> sessionState = sessionState.copy(activeSlot = slot) },
                )
              }

              AlloLabTab.COMPARE -> {
                AlloComparisonTab(
                  state = sessionState,
                  widthClass = widthClass,
                  onSelectCompareMode = { mode ->
                    sessionState = sessionState.copy(compareMode = mode)
                  },
                )
              }

              AlloLabTab.COMPONENTS -> {
                AlloComponentLabTab(
                  state = sessionState,
                  onSelectCategory = { cat ->
                    sessionState = sessionState.copy(componentCategory = cat)
                  },
                )
              }

              AlloLabTab.SCREENS -> {
                AlloFullScreenPreviewsTab(
                  state = sessionState,
                  widthClass = widthClass,
                  onSelectScreenTarget = { target ->
                    sessionState = sessionState.copy(screenTarget = target)
                  },
                )
              }

              AlloLabTab.READING -> {
                AlloReadingAndAccessibilityTab(
                  state = sessionState,
                  onSelectFontScale = { scale ->
                    sessionState = sessionState.copy(fontScaleOverride = scale)
                  },
                )
              }

              AlloLabTab.SPECIMEN -> {
                AlloSpecimenGalleryTab(state = sessionState)
              }
            }
          }
        }
      }
    }
  }
}
