package com.example.feature.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.designsystem.DipeMotion.microPressScale
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.sensory.SensoryEvent
import com.example.core.sensory.rememberSensoryDispatcher

/**
 * Shared filter pill for Library filter controls. Keeps uniform icon-to-label spacing,
 * vertical centering, balanced padding with or without icons, smooth Editorial Motion transitions,
 * and semantic colors across themes while respecting reduceMotion.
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
  val motion = DipeTheme.motion
  val interactionSource = remember { MutableInteractionSource() }
  val isPressed by interactionSource.collectIsPressedAsState()

  val containerColor by
    animateColorAsState(
      targetValue = if (selected) selectedContainerColor else unselectedContainerColor,
      animationSpec = motion.standardTween(180),
      label = "filter_pill_container_color",
    )
  val contentColor by
    animateColorAsState(
      targetValue = if (selected) selectedContentColor else unselectedContentColor,
      animationSpec = motion.standardTween(180),
      label = "filter_pill_content_color",
    )
  val startPadding by
    animateDpAsState(
      targetValue = if (leadingIcon != null) 12.dp else 16.dp,
      animationSpec = motion.standardTween(160),
      label = "filter_pill_start_padding",
    )
  val endPadding by
    animateDpAsState(
      targetValue = if (trailingIcon != null) 12.dp else 16.dp,
      animationSpec = motion.standardTween(160),
      label = "filter_pill_end_padding",
    )

  var lastLeadingIcon by remember { mutableStateOf(leadingIcon) }
  if (leadingIcon != null) {
    lastLeadingIcon = leadingIcon
  }

  val iconEnter =
    if (motion.reduceMotion) {
      EnterTransition.None
    } else {
      fadeIn(animationSpec = motion.microInteractionSpec()) +
        expandHorizontally(
          animationSpec = motion.standardTween(160),
          expandFrom = Alignment.Start,
        ) +
        scaleIn(
          animationSpec = motion.microInteractionSpec(),
          initialScale = 0.8f,
        )
    }
  val iconExit =
    if (motion.reduceMotion) {
      ExitTransition.None
    } else {
      fadeOut(animationSpec = motion.microInteractionSpec()) +
        shrinkHorizontally(
          animationSpec = motion.standardTween(140),
          shrinkTowards = Alignment.Start,
        ) +
        scaleOut(
          animationSpec = motion.microInteractionSpec(),
          targetScale = 0.8f,
        )
    }

  Box(
    modifier =
      modifier
        .minimumInteractiveComponentSize()
        .microPressScale(isPressed = isPressed, scaleDown = 0.97f)
        .clip(CircleShape)
        .selectable(
          selected = selected,
          interactionSource = interactionSource,
          indication = LocalIndication.current,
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
          Modifier
            .animateContentSize(animationSpec = motion.standardTween(160))
            .padding(
              start = startPadding,
              end = endPadding,
              top = 6.dp,
              bottom = 6.dp,
            ),
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        AnimatedVisibility(
          visible = leadingIcon != null,
          enter = iconEnter,
          exit = iconExit,
        ) {
          lastLeadingIcon?.let { iconVector ->
            Icon(
              imageVector = iconVector,
              contentDescription = null,
              tint = contentColor,
              modifier =
                Modifier.size(16.dp).let { base ->
                  if (leadingIconTestTag != null) base.testTag(leadingIconTestTag) else base
                },
            )
          }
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
