package com.example.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.sensory.SensoryEvent
import com.example.core.sensory.rememberSensoryDispatcher

/**
 * Shared filter pill for Library filter controls. Keeps uniform icon-to-label spacing,
 * vertical centering, balanced padding with or without icons, and semantic colors across themes.
 */
@Composable
internal fun LibraryFilterPill(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  leadingIcon: ImageVector? = null,
  trailingIcon: ImageVector? = null,
  trailingIconContentDescription: String? = null,
  selectedContainerColor: Color = DipeTheme.colors.filterPillSelectedContainer,
  selectedContentColor: Color = DipeTheme.colors.filterPillSelectedContent,
  unselectedContainerColor: Color = DipeTheme.colors.filterPillContainer,
  unselectedContentColor: Color = DipeTheme.colors.filterPillContent,
  leadingIconTestTag: String? = null,
  labelTestTag: String? = null,
) {
  val sensory = rememberSensoryDispatcher()
  val containerColor = if (selected) selectedContainerColor else unselectedContainerColor
  val contentColor = if (selected) selectedContentColor else unselectedContentColor
  val startPadding = if (leadingIcon != null) 12.dp else 16.dp
  val endPadding = if (trailingIcon != null) 12.dp else 16.dp

  Box(
    modifier =
      modifier
        .minimumInteractiveComponentSize()
        .clip(CircleShape)
        .selectable(
          selected = selected,
          onClick = {
            sensory(SensoryEvent.FilterChipToggled)
            onClick()
          },
          role = Role.Checkbox,
        ),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      shape = CircleShape,
      color = containerColor,
      contentColor = contentColor,
      modifier = Modifier.defaultMinSize(minHeight = 32.dp),
    ) {
      Row(
        modifier =
          Modifier.padding(
            start = startPadding,
            end = endPadding,
            top = 6.dp,
            bottom = 6.dp,
          ),
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (leadingIcon != null) {
          Icon(
            imageVector = leadingIcon,
            contentDescription = null,
            tint = contentColor,
            modifier =
              Modifier.size(16.dp).let { base ->
                if (leadingIconTestTag != null) base.testTag(leadingIconTestTag) else base
              },
          )
        }
        Text(
          text = label,
          style = DipeTheme.typography.uiLabel,
          color = contentColor,
          maxLines = 1,
          softWrap = false,
          overflow = TextOverflow.Ellipsis,
          modifier =
            Modifier.let { base ->
              if (labelTestTag != null) base.testTag(labelTestTag) else base
            },
        )
        if (trailingIcon != null) {
          Icon(
            imageVector = trailingIcon,
            contentDescription = trailingIconContentDescription,
            tint = contentColor,
            modifier = Modifier.size(14.dp),
          )
        }
      }
    }
  }
}
