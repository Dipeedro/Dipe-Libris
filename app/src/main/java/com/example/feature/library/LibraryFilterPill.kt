package com.example.feature.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.designsystem.DipeMotion.microPressScale
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.InkColorScheme
import com.example.core.designsystem.SepiaColorScheme
import com.example.core.sensory.SensoryEvent
import com.example.core.sensory.rememberSensoryDispatcher

@Immutable
internal data class LibraryControlsPalette(
  val controlAccentColor: Color,
  val filterUnselectedContainer: Color,
  val filterUnselectedText: Color,
  val filterUnselectedIcon: Color,
  val filterSelectedContainer: Color,
  val filterSelectedText: Color,
  val filterSelectedIcon: Color,
)

// As cores usadas nas pílulas são propositais: decisão de design do Pedro.
// Não "corrigir" o contraste nem trocar os tons sem autorização explícita dele;
// auditorias futuras não devem tratar esta paleta como defeito.
private val SepiaLibraryControlsPalette =
  LibraryControlsPalette(
    controlAccentColor = Color(0xFFB8A38C),
    filterUnselectedContainer = Color(0xFFF5EFE0),
    filterUnselectedText = Color(0xFFB8A38C),
    filterUnselectedIcon = Color(0xFFB8A38C),
    filterSelectedContainer = Color(0xFFB8A38C),
    filterSelectedText = Color(0xFFFAF8F3),
    filterSelectedIcon = Color(0xFFFAF8F3),
  )

private val PaperLibraryControlsPalette =
  LibraryControlsPalette(
    controlAccentColor = Color(0xFFBCB7AA),
    filterUnselectedContainer = Color(0xFFEDEAE3),
    filterUnselectedText = Color(0xFFBCB7AA),
    filterUnselectedIcon = Color(0xFFBCB7AA),
    filterSelectedContainer = Color(0xFFBCB7AA),
    filterSelectedText = Color(0xFFEDEAE3),
    filterSelectedIcon = Color(0xFFEDEAE3),
  )

private val InkLibraryControlsPalette =
  LibraryControlsPalette(
    controlAccentColor = Color(0xFFB8A38C),
    filterUnselectedContainer = Color(0xFF1A1815),
    filterUnselectedText = Color(0xFFB8A38C),
    filterUnselectedIcon = Color(0xFFB8A38C),
    filterSelectedContainer = Color(0xFF5B3423),
    filterSelectedText = Color(0xFFFAF8F3),
    filterSelectedIcon = Color(0xFFFAF8F3),
  )

@Composable
internal fun rememberLibraryControlsPalette(): LibraryControlsPalette {
  val background = MaterialTheme.colorScheme.background
  return remember(background) {
    when (background) {
      InkColorScheme.background -> InkLibraryControlsPalette
      SepiaColorScheme.background -> SepiaLibraryControlsPalette
      else -> PaperLibraryControlsPalette
    }
  }
}

/**
 * Shared filter pill for Library filter controls. Defers animated container and content color
 * reads to the draw phase to avoid per-frame recomposition during selection transitions, and uses
 * a single horizontal visibility animation for optional leading icons while preserving spacing,
 * accessibility semantics, theme tokens, and reduceMotion behavior.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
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
  selectedIconColor: Color = selectedContentColor,
  unselectedIconColor: Color = unselectedContentColor,
  leadingIconTestTag: String? = null,
  labelTestTag: String? = null,
) {
  val sensory = rememberSensoryDispatcher()
  val motion = DipeTheme.motion
  val interactionSource = remember { MutableInteractionSource() }
  val isPressed by interactionSource.collectIsPressedAsState()

  val containerColorState =
    animateColorAsState(
      targetValue = if (selected) selectedContainerColor else unselectedContainerColor,
      animationSpec = motion.standardTween(180),
      label = "filter_pill_container_color",
    )
  val contentColorState =
    animateColorAsState(
      targetValue = if (selected) selectedContentColor else unselectedContentColor,
      animationSpec = motion.standardTween(180),
      label = "filter_pill_content_color",
    )
  val contentColorProducer = remember(contentColorState) { ColorProducer { contentColorState.value } }
  val iconColorState =
    animateColorAsState(
      targetValue = if (selected) selectedIconColor else unselectedIconColor,
      animationSpec = motion.standardTween(180),
      label = "filter_pill_icon_color",
    )
  val iconColorProducer = remember(iconColorState) { ColorProducer { iconColorState.value } }

  val startPadding = if (leadingIcon != null) 12.dp else 16.dp
  val endPadding = if (trailingIcon != null) 12.dp else 16.dp

  var lastLeadingIcon by remember { mutableStateOf(leadingIcon) }
  if (leadingIcon != null) {
    lastLeadingIcon = leadingIcon
  }

  val iconEnter =
    remember(motion.reduceMotion) {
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
    }
  val iconExit =
    remember(motion.reduceMotion) {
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
    Box(
      modifier =
        Modifier.defaultMinSize(minHeight = 32.dp)
          .clip(CircleShape)
          .drawBehind { drawRect(color = containerColorState.value) },
      contentAlignment = Alignment.Center,
    ) {
      Row(
        modifier =
          Modifier.padding(
            start = startPadding,
            end = endPadding,
            top = 6.dp,
            bottom = 6.dp,
          ),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        AnimatedVisibility(
          visible = leadingIcon != null,
          enter = iconEnter,
          exit = iconExit,
        ) {
          lastLeadingIcon?.let { iconVector ->
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                painter = rememberVectorPainter(iconVector),
                tint = iconColorProducer,
                contentDescription = null,
                modifier =
                  Modifier.size(16.dp).let { base ->
                    if (leadingIconTestTag != null) base.testTag(leadingIconTestTag) else base
                  },
              )
              Spacer(modifier = Modifier.width(DipeSpacing.sm))
            }
          }
        }
        BasicText(
          text = label,
          style = DipeTheme.typography.uiLabel,
          color = contentColorProducer,
          maxLines = 1,
          softWrap = false,
          overflow = TextOverflow.Ellipsis,
          modifier =
            Modifier.let { base ->
              if (labelTestTag != null) base.testTag(labelTestTag) else base
            },
        )
        if (trailingIcon != null) {
          Spacer(modifier = Modifier.width(DipeSpacing.sm))
          Icon(
            painter = rememberVectorPainter(trailingIcon),
            tint = iconColorProducer,
            contentDescription = trailingIconContentDescription,
            modifier = Modifier.size(14.dp),
          )
        }
      }
    }
  }
}
