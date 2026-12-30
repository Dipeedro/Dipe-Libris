package com.example.feature.library

import android.content.res.Resources
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.TabletAndroid
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.designsystem.DipeMotion.microPressScale
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.InkColorScheme
import com.example.core.designsystem.LocalDipeTypography
import com.example.core.designsystem.SepiaColorScheme
import com.example.core.sensory.SensoryEvent
import com.example.core.sensory.rememberSensoryDispatcher
import com.example.core.designsystem.components.EditorialProgressBar
import com.example.core.designsystem.components.EditorialSurfaceCard
import com.example.core.designsystem.components.contributorRoleLabel
import com.example.core.designsystem.components.copyMediaTypeLabel
import com.example.core.designsystem.components.readingStatusAccentColor
import com.example.core.designsystem.components.readingStatusLabel
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.BookCopy
import com.example.core.model.CopyMediaType
import com.example.core.model.DiaryEntry
import com.example.core.model.ReadingJourneySummary
import com.example.core.model.ReadingProgressMath
import com.example.core.model.ReadingStatus
import com.example.core.model.WorkContributor

@Composable
internal fun PendingSuggestionsBanner(
  suggestionsCount: Int,
  onReviewSuggestions: () -> Unit,
  modifier: Modifier = Modifier,
) {
  EditorialSurfaceCard(
    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
    contentPadding = PaddingValues(DipeSpacing.md),
    modifier = modifier.testTag("book_detail_suggestions_banner"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = stringResource(R.string.detail_suggestions_banner, suggestionsCount),
        style = DipeTheme.typography.uiTitle.copy(fontSize = 13.5.sp, lineHeight = 18.sp),
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.weight(1f),
      )
      Button(
        onClick = onReviewSuggestions,
        shape = CircleShape,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.secondary,
            contentColor = MaterialTheme.colorScheme.onSecondary,
          ),
        modifier = Modifier.testTag("book_detail_review_suggestions_button"),
      ) {
        Text(
          text = stringResource(R.string.detail_review_suggestions),
          style = DipeTheme.typography.uiLabel,
        )
      }
    }
  }
}

private val BookDetailReadingAreaHeight: Dp = 152.dp
private val BookDetailStartReadingButtonHeight: Dp = 56.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CurrentReadingJourneySection(
  activeJourney: ReadingJourneySummary?,
  hasPastJourneys: Boolean,
  workStatus: ReadingStatus,
  focusedEditionId: Long?,
  language: AppLanguage,
  onOpenProgress: () -> Unit,
  onStartReading: () -> Unit,
  onStartReread: () -> Unit,
  onPause: () -> Unit,
  onResume: () -> Unit,
  onFinish: () -> Unit,
  onJumpToReadingEdition: (Long) -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier =
      modifier
        .fillMaxWidth()
        .heightIn(min = BookDetailReadingAreaHeight)
        .testTag("book_detail_reading_area"),
    contentAlignment = Alignment.Center,
  ) {
    if (activeJourney != null) {
      val session = activeJourney.session
      val totalPages =
        ReadingProgressMath.effectiveTotalPages(
          activeJourney.edition?.totalPages,
          session.totalPagesSnapshot,
        )
      val progressText =
        if (totalPages != null) {
          stringResource(
            R.string.journey_page_of_total,
            LocaleManager.formatInteger(session.currentPage, language),
            LocaleManager.formatInteger(totalPages, language),
          )
        } else {
          stringResource(
            R.string.journey_page_only,
            LocaleManager.formatInteger(session.currentPage, language),
          )
        }

      EditorialSurfaceCard(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        contentPadding = PaddingValues(DipeSpacing.md),
        modifier =
          Modifier.fillMaxWidth()
            .heightIn(min = BookDetailReadingAreaHeight)
            .testTag("book_detail_active_journey_card"),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm, Alignment.CenterVertically),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(
              horizontalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = readingStatusLabel(session.status),
                style = DipeTheme.typography.uiTitle.copy(fontSize = 13.5.sp, lineHeight = 18.sp),
                color = readingStatusAccentColor(session.status),
              )
              if (session.rereadNumber > 1) {
                Text(
                  text =
                    "· ${stringResource(R.string.journey_reread_label, session.rereadNumber)}",
                  style = LocalDipeTypography.current.monoMetadata,
                  color = MaterialTheme.colorScheme.secondary,
                )
              }
            }
            Text(
              text = LocaleManager.formatPercent(session.progressPercent, language),
              style = DipeTheme.typography.metricRowValue.copy(fontSize = 15.5.sp, lineHeight = 21.sp),
              color = MaterialTheme.colorScheme.secondary,
            )
          }

          EditorialProgressBar(progressPercent = session.progressPercent, height = 4.dp)

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = progressText,
              style = LocalDipeTypography.current.monoMetadata,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            activeJourney.copy?.let { copy ->
              val copyLabel =
                copy.label?.takeIf { it.isNotBlank() } ?: copyMediaTypeLabel(copy.mediaType)
              Text(
                text = copyLabel,
                style = LocalDipeTypography.current.monoMetadata,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }

          val readingEdition = activeJourney.edition
          if (readingEdition != null && focusedEditionId != null && readingEdition.id != focusedEditionId) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text =
                  stringResource(
                    R.string.journey_other_edition_notice,
                    readingEdition.publisherOrNote?.takeIf { it.isNotBlank() }
                      ?: readingEdition.publicationYear?.toString()
                      ?: stringResource(R.string.book_detail_edition_label),
                  ),
                style = DipeTheme.typography.uiBodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
              )
              TextButton(
                onClick = { onJumpToReadingEdition(readingEdition.id) },
                modifier =
                  Modifier.minimumInteractiveComponentSize()
                    .testTag("book_detail_jump_reading_edition_button"),
              ) {
                Text(
                  text = stringResource(R.string.book_detail_jump_to_reading_edition),
                  style = DipeTheme.typography.uiLabel,
                )
              }
            }
          }

          if (session.status == ReadingStatus.READING) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Button(
                onClick = onOpenProgress,
                shape = CircleShape,
                colors =
                  ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary,
                  ),
                contentPadding = PaddingValues(horizontal = DipeSpacing.md, vertical = DipeSpacing.xs),
                modifier =
                  Modifier.weight(1f)
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 44.dp)
                    .testTag("book_detail_update_progress_button"),
              ) {
                Text(
                  text = stringResource(R.string.journey_update_progress),
                  style = DipeTheme.typography.uiLabel,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }

              JourneyCircleIconButton(
                onClick = onPause,
                icon = Icons.Rounded.Pause,
                contentDescription = stringResource(R.string.cd_pause_reading),
                testTag = "book_detail_pause_button",
              )

              JourneyCircleIconButton(
                onClick = onFinish,
                icon = Icons.Rounded.Check,
                contentDescription = stringResource(R.string.cd_finish_reading),
                testTag = "book_detail_finish_button",
              )
            }
          } else {
            FlowRow(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
              verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
            ) {
              Button(
                onClick = onOpenProgress,
                shape = CircleShape,
                colors =
                  ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary,
                  ),
                contentPadding = PaddingValues(horizontal = DipeSpacing.md, vertical = DipeSpacing.xs),
                modifier =
                  Modifier.minimumInteractiveComponentSize()
                    .heightIn(min = 44.dp)
                    .testTag("book_detail_update_progress_button"),
              ) {
                Text(
                  text = stringResource(R.string.journey_update_progress),
                  style = DipeTheme.typography.uiLabel,
                )
              }

              if (session.status == ReadingStatus.PAUSED) {
                OutlinedButton(
                  onClick = onResume,
                  shape = CircleShape,
                  contentPadding = PaddingValues(horizontal = DipeSpacing.md, vertical = DipeSpacing.xs),
                  modifier =
                    Modifier.minimumInteractiveComponentSize()
                      .heightIn(min = 44.dp)
                      .testTag("book_detail_resume_button"),
                ) {
                  Text(
                    text = stringResource(R.string.journey_resume),
                    style = DipeTheme.typography.uiLabel,
                  )
                }
              }

              JourneyCircleIconButton(
                onClick = onFinish,
                icon = Icons.Rounded.Check,
                contentDescription = stringResource(R.string.cd_finish_reading),
                testTag = "book_detail_finish_button",
              )
            }
          }
        }
      }
    } else {
      val showReread = hasPastJourneys || workStatus == ReadingStatus.FINISHED
      Box(
        modifier = Modifier.fillMaxWidth().height(BookDetailReadingAreaHeight),
        contentAlignment = Alignment.Center,
      ) {
        Button(
          onClick = if (showReread) onStartReread else onStartReading,
          shape = CircleShape,
          colors =
            ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.secondary,
              contentColor = MaterialTheme.colorScheme.onSecondary,
            ),
          contentPadding = PaddingValues(horizontal = DipeSpacing.xl),
          modifier =
            Modifier.widthIn(min = 220.dp, max = 320.dp)
              .height(BookDetailStartReadingButtonHeight)
              .testTag(
                if (showReread) "book_detail_start_reread_button"
                else "book_detail_start_reading_button"
              ),
        ) {
          Text(
            text =
              stringResource(
                if (showReread) R.string.journey_start_reread else R.string.journey_start_reading
              ),
            style = DipeTheme.typography.uiLabel,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

@Composable
private fun JourneyCircleIconButton(
  onClick: () -> Unit,
  icon: ImageVector,
  contentDescription: String,
  testTag: String,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier =
      modifier
        .size(48.dp)
        .clip(CircleShape)
        .clickable(role = Role.Button, onClick = onClick)
        .testTag(testTag),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      modifier = Modifier.size(44.dp),
      shape = CircleShape,
      color = MaterialTheme.colorScheme.surfaceContainer,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
      tonalElevation = 0.dp,
      shadowElevation = 0.dp,
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = icon,
          contentDescription = contentDescription,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(20.dp),
        )
      }
    }
  }
}

@Immutable
internal data class StatusSegmentColors(
  val container: Color,
  val content: Color,
  val border: Color,
)

@Immutable
internal data class StatusRailPalette(
  val trackContainer: Color,
  val trackBorder: Color,
  val inactiveContent: Color,
  val unread: StatusSegmentColors,
  val reading: StatusSegmentColors,
  val paused: StatusSegmentColors,
  val finished: StatusSegmentColors,
  val abandoned: StatusSegmentColors,
) {
  fun selectedColorsFor(status: ReadingStatus): StatusSegmentColors =
    when (status) {
      ReadingStatus.UNREAD -> unread
      ReadingStatus.READING -> reading
      ReadingStatus.PAUSED -> paused
      ReadingStatus.FINISHED -> finished
      ReadingStatus.ABANDONED -> abandoned
    }
}

internal fun resolveStatusRailPalette(colorScheme: ColorScheme): StatusRailPalette =
  when (colorScheme.background) {
    InkColorScheme.background ->
      StatusRailPalette(
        trackContainer = Color(0xFF1C1A17),
        trackBorder = colorScheme.outlineVariant,
        inactiveContent = Color(0xFFAEA69A),
        unread =
          StatusSegmentColors(
            container = Color(0xFF302C27),
            content = Color(0xFFEEE8DC),
            border = Color(0xFFEEE8DC).copy(alpha = 0.22f),
          ),
        reading =
          StatusSegmentColors(
            container = Color(0xFF243227),
            content = Color(0xFFCAE2CC),
            border = Color(0xFFCAE2CC).copy(alpha = 0.22f),
          ),
        paused =
          StatusSegmentColors(
            container = Color(0xFF382D1C),
            content = Color(0xFFEDD2A4),
            border = Color(0xFFEDD2A4).copy(alpha = 0.22f),
          ),
        finished =
          StatusSegmentColors(
            container = Color(0xFF3E271E),
            content = Color(0xFFF2C0AC),
            border = Color(0xFFF2C0AC).copy(alpha = 0.24f),
          ),
        abandoned =
          StatusSegmentColors(
            container = Color(0xFF362524),
            content = Color(0xFFE6B9B2),
            border = Color(0xFFE6B9B2).copy(alpha = 0.22f),
          ),
      )
    SepiaColorScheme.background ->
      StatusRailPalette(
        trackContainer = colorScheme.surfaceVariant,
        trackBorder = colorScheme.outlineVariant,
        inactiveContent = Color(0xFF584A3B),
        unread =
          StatusSegmentColors(
            container = Color(0xFFD3C7AE),
            content = Color(0xFF2A2117),
            border = Color(0xFF2A2117).copy(alpha = 0.14f),
          ),
        reading =
          StatusSegmentColors(
            container = Color(0xFFCCD4BF),
            content = Color(0xFF273520),
            border = Color(0xFF273520).copy(alpha = 0.14f),
          ),
        paused =
          StatusSegmentColors(
            container = Color(0xFFE0CCA2),
            content = Color(0xFF4F360E),
            border = Color(0xFF4F360E).copy(alpha = 0.14f),
          ),
        finished =
          StatusSegmentColors(
            container = Color(0xFFEBCFC0),
            content = Color(0xFF6F2A16),
            border = Color(0xFF6F2A16).copy(alpha = 0.16f),
          ),
        abandoned =
          StatusSegmentColors(
            container = Color(0xFFDAC6BC),
            content = Color(0xFF4E2B23),
            border = Color(0xFF4E2B23).copy(alpha = 0.14f),
          ),
      )
    else ->
      StatusRailPalette(
        trackContainer = colorScheme.surfaceVariant,
        trackBorder = colorScheme.outlineVariant,
        inactiveContent = Color(0xFF59534C),
        unread =
          StatusSegmentColors(
            container = Color(0xFFDDD8CE),
            content = Color(0xFF2A2722),
            border = Color(0xFF2A2722).copy(alpha = 0.14f),
          ),
        reading =
          StatusSegmentColors(
            container = Color(0xFFD6E0D3),
            content = Color(0xFF24392B),
            border = Color(0xFF24392B).copy(alpha = 0.14f),
          ),
        paused =
          StatusSegmentColors(
            container = Color(0xFFEBDCBA),
            content = Color(0xFF563B10),
            border = Color(0xFF563B10).copy(alpha = 0.14f),
          ),
        finished =
          StatusSegmentColors(
            container = Color(0xFFF3DDD4),
            content = Color(0xFF7C2C1A),
            border = Color(0xFF7C2C1A).copy(alpha = 0.16f),
          ),
        abandoned =
          StatusSegmentColors(
            container = Color(0xFFE5D7D3),
            content = Color(0xFF562F2A),
            border = Color(0xFF562F2A).copy(alpha = 0.14f),
          ),
      )
  }

@Composable
internal fun ReadingStatusSection(
  currentStatus: ReadingStatus,
  onUpdateStatus: (ReadingStatus) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colorScheme = MaterialTheme.colorScheme
  val palette = remember(colorScheme) { resolveStatusRailPalette(colorScheme) }
  val sensory = rememberSensoryDispatcher()

  BoxWithConstraints(
    modifier = modifier.fillMaxWidth().height(48.dp),
    contentAlignment = Alignment.Center,
  ) {
    val railHorizontalPadding = if (maxWidth >= 300.dp) 4.dp else 3.dp
    val inactiveSlotWidth =
      when {
        maxWidth >= 340.dp -> 48.dp
        maxWidth >= 300.dp -> 42.dp
        else -> 36.dp
      }
    val iconSize = if (maxWidth >= 340.dp) 21.dp else 20.dp
    val itemGap = 2.dp
    val expandedStartPadding =
      when {
        maxWidth >= 340.dp -> 14.dp
        maxWidth >= 300.dp -> 11.dp
        else -> 9.dp
      }
    val expandedEndPadding =
      when {
        maxWidth >= 340.dp -> 16.dp
        maxWidth >= 300.dp -> 12.dp
        else -> 10.dp
      }
    val labelStartGap =
      when {
        maxWidth >= 340.dp -> 6.dp
        maxWidth >= 300.dp -> 5.dp
        else -> 4.dp
      }
    val unselectedCount = (ReadingStatus.entries.size - 1).coerceAtLeast(1)
    val maxSelectedWidth =
      (maxWidth - railHorizontalPadding * 2 - inactiveSlotWidth * unselectedCount - itemGap * unselectedCount)
        .coerceAtLeast(inactiveSlotWidth)

    Box(
      modifier =
        Modifier.height(48.dp)
          .clip(CircleShape)
          .background(palette.trackContainer)
          .border(width = 0.75.dp, color = palette.trackBorder, shape = CircleShape)
          .padding(horizontal = railHorizontalPadding)
          .testTag("book_detail_status_rail"),
      contentAlignment = Alignment.Center,
    ) {
      Row(
        modifier = Modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(itemGap),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        ReadingStatus.entries.forEach { status ->
          val selected = currentStatus == status
          SegmentedStatusRailItem(
            status = status,
            label = readingStatusLabel(status),
            iconRes = readingStatusSelectorIconRes(status),
            selected = selected,
            selectedColors = palette.selectedColorsFor(status),
            inactiveContentColor = palette.inactiveContent,
            inactiveSlotWidth = inactiveSlotWidth,
            iconSize = iconSize,
            expandedStartPadding = expandedStartPadding,
            expandedEndPadding = expandedEndPadding,
            labelStartGap = labelStartGap,
            maxSelectedWidth = maxSelectedWidth,
            onClick = {
              sensory(SensoryEvent.FilterChipToggled)
              onUpdateStatus(status)
            },
            modifier = Modifier.testTag("book_detail_status_${status.name.lowercase()}"),
          )
        }
      }
    }
  }
}

@DrawableRes
internal fun readingStatusSelectorIconRes(status: ReadingStatus): Int =
  when (status) {
    ReadingStatus.UNREAD -> R.drawable.ic_status_bookmark
    ReadingStatus.READING -> R.drawable.ic_status_auto_stories
    ReadingStatus.PAUSED -> R.drawable.ic_status_hourglass_empty
    ReadingStatus.FINISHED -> R.drawable.ic_status_check
    ReadingStatus.ABANDONED -> R.drawable.ic_status_close
  }

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun SegmentedStatusRailItem(
  status: ReadingStatus,
  label: String,
  @DrawableRes iconRes: Int,
  selected: Boolean,
  selectedColors: StatusSegmentColors,
  inactiveContentColor: Color,
  inactiveSlotWidth: Dp,
  iconSize: Dp,
  expandedStartPadding: Dp,
  expandedEndPadding: Dp,
  labelStartGap: Dp,
  maxSelectedWidth: Dp,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val motion = DipeTheme.motion
  val interactionSource = remember { MutableInteractionSource() }
  val isPressed by interactionSource.collectIsPressedAsState()

  val containerColorState =
    animateColorAsState(
      targetValue = if (selected) selectedColors.container else Color.Transparent,
      animationSpec = motion.standardTween(200),
      label = "status_rail_container_${status.name}",
    )
  val borderColorState =
    animateColorAsState(
      targetValue = if (selected) selectedColors.border else Color.Transparent,
      animationSpec = motion.standardTween(200),
      label = "status_rail_border_${status.name}",
    )
  val contentColorState =
    animateColorAsState(
      targetValue = if (selected) selectedColors.content else inactiveContentColor,
      animationSpec = motion.standardTween(200),
      label = "status_rail_content_${status.name}",
    )
  val iconColorProducer = remember(contentColorState) { ColorProducer { contentColorState.value } }
  val textColorProducer = remember(contentColorState) { ColorProducer { contentColorState.value } }

  val centeredPad = ((inactiveSlotWidth - iconSize) / 2).coerceAtLeast(0.dp)
  val startPadding by
    animateDpAsState(
      targetValue = if (selected) expandedStartPadding else centeredPad,
      animationSpec = motion.standardTween(220),
      label = "status_rail_start_pad_${status.name}",
    )
  val endPadding by
    animateDpAsState(
      targetValue = if (selected) expandedEndPadding else centeredPad,
      animationSpec = motion.standardTween(220),
      label = "status_rail_end_pad_${status.name}",
    )

  val labelEnter =
    remember(motion.reduceMotion) {
      if (motion.reduceMotion) {
        EnterTransition.None
      } else {
        fadeIn(animationSpec = motion.standardTween(160)) +
          expandHorizontally(
            animationSpec = motion.standardTween(220),
            expandFrom = Alignment.Start,
          )
      }
    }
  val labelExit =
    remember(motion.reduceMotion) {
      if (motion.reduceMotion) {
        ExitTransition.None
      } else {
        fadeOut(animationSpec = motion.standardTween(130)) +
          shrinkHorizontally(
            animationSpec = motion.standardTween(200),
            shrinkTowards = Alignment.Start,
          )
      }
    }

  val key = status.name.lowercase()
  Box(
    modifier =
      modifier
        .height(48.dp)
        .widthIn(min = inactiveSlotWidth, max = maxSelectedWidth)
        .microPressScale(isPressed = isPressed, scaleDown = 0.96f)
        .clip(CircleShape)
        .selectable(
          selected = selected,
          interactionSource = interactionSource,
          indication = LocalIndication.current,
          role = Role.RadioButton,
          onClick = onClick,
        )
        .let { base ->
          if (selected) base else base.semantics { contentDescription = label }
        },
    contentAlignment = Alignment.Center,
  ) {
    Box(
      modifier =
        Modifier.height(40.dp)
          .widthIn(min = inactiveSlotWidth, max = maxSelectedWidth)
          .clip(CircleShape)
          .drawBehind {
            val fill = containerColorState.value
            if (fill.alpha > 0f) {
              drawRect(color = fill)
            }
            val strokeColor = borderColorState.value
            if (strokeColor.alpha > 0f) {
              val strokeWidth = 0.75.dp.toPx()
              val corner = size.height / 2f
              drawRoundRect(
                color = strokeColor,
                cornerRadius = CornerRadius(corner, corner),
                style = Stroke(width = strokeWidth),
              )
            }
          },
      contentAlignment = Alignment.Center,
    ) {
      Row(
        modifier = Modifier.padding(start = startPadding, end = endPadding),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          painter = painterResource(iconRes),
          tint = iconColorProducer,
          contentDescription = null,
          modifier = Modifier.size(iconSize).testTag("book_detail_status_icon_$key"),
        )
        AnimatedVisibility(
          visible = selected,
          enter = labelEnter,
          exit = labelExit,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(modifier = Modifier.width(labelStartGap))
            BasicText(
              text = label,
              style = DipeTheme.typography.uiLabel,
              color = textColorProducer,
              maxLines = 1,
              softWrap = false,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.testTag("book_detail_status_label_$key"),
            )
          }
        }
      }
    }
  }
}

@Composable
internal fun EditionCopiesSection(
  copies: List<BookCopy>,
  activeJourney: ReadingJourneySummary?,
  onEditCopy: (BookCopy) -> Unit,
  onSwitchToCopy: (sessionId: Long, copyId: Long) -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier,
    verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
  ) {
    if (copies.isEmpty()) {
      Text(
        text = stringResource(R.string.book_detail_no_copies),
        style = DipeTheme.typography.uiBody,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    } else {
      copies.forEach { copy ->
        val isActiveCopy = activeJourney?.copy?.id == copy.id
        CopySummaryCard(
          copy = copy,
          isActiveReadingCopy = isActiveCopy,
          canSwitchActiveCopy = activeJourney != null && !isActiveCopy,
          onClick = { onEditCopy(copy) },
          onSwitchToCopy = {
            activeJourney?.let { onSwitchToCopy(it.session.id, copy.id) }
          },
        )
      }
    }
  }
}

@Composable
internal fun CopySummaryCard(
  copy: BookCopy,
  isActiveReadingCopy: Boolean,
  canSwitchActiveCopy: Boolean,
  onClick: () -> Unit,
  onSwitchToCopy: () -> Unit,
) {
  val title = copy.label?.takeIf { it.isNotBlank() } ?: copyMediaTypeLabel(copy.mediaType)
  val metaParts =
    listOfNotNull(
      copyMediaTypeLabel(copy.mediaType),
      copy.locationOrPlatform?.takeIf { it.isNotBlank() },
      copy.physicalFormat?.takeIf { it.isNotBlank() },
    )
  EditorialSurfaceCard(
    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    shape = MaterialTheme.shapes.medium,
    contentPadding = PaddingValues(horizontal = DipeSpacing.md, vertical = 12.dp),
    onClick = onClick,
    modifier = Modifier.testTag("book_detail_copy_${copy.id}"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(DipeSpacing.md),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector =
          if (copy.mediaType == CopyMediaType.DIGITAL) Icons.Outlined.TabletAndroid
          else Icons.AutoMirrored.Outlined.MenuBook,
        contentDescription = null,
        tint =
          if (isActiveReadingCopy) MaterialTheme.colorScheme.secondary
          else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(20.dp),
      )
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(DipeSpacing.xxs),
      ) {
        Text(
          text = title,
          style = DipeTheme.typography.uiTitle.copy(fontSize = 13.5.sp, lineHeight = 18.sp),
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = metaParts.joinToString(" · "),
          style = LocalDipeTypography.current.monoMetadata,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        copy.personalNote?.takeIf { it.isNotBlank() }?.let { note ->
          Text(
            text = note,
            style = DipeTheme.typography.uiBodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      if (isActiveReadingCopy) {
        Text(
          text = stringResource(R.string.copy_active_reading_badge),
          style = DipeTheme.typography.uiLabelMedium,
          color = MaterialTheme.colorScheme.secondary,
          modifier = Modifier.testTag("book_detail_active_copy_badge_${copy.id}"),
        )
      } else if (canSwitchActiveCopy) {
        TextButton(
          onClick = onSwitchToCopy,
          modifier =
            Modifier.minimumInteractiveComponentSize()
              .testTag("book_detail_read_copy_${copy.id}"),
        ) {
          Text(
            text = stringResource(R.string.copy_set_active_reading),
            style = DipeTheme.typography.uiLabel,
          )
        }
      }
    }
  }
}

@Composable
internal fun WorkSynopsisSection(
  synopsis: String,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier.testTag("book_detail_synopsis_section"),
  ) {
    EditorialSurfaceCard(
      containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
      contentPadding = PaddingValues(DipeSpacing.md),
    ) {
      Text(
        text = synopsis,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WorkContributorsSection(
  contributors: List<WorkContributor>,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier.testTag("book_detail_contributors_section"),
  ) {
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
      verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
    ) {
      contributors.forEach { contrib ->
        Surface(
          shape = CircleShape,
          color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
          Text(
            text = "${contrib.name} · ${contributorRoleLabel(contrib.role)}",
            style = DipeTheme.typography.uiBodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
          )
        }
      }
    }
  }
}

@Composable
internal fun DiaryNotePreviewCard(
  note: DiaryEntry,
  language: AppLanguage,
  modifier: Modifier = Modifier,
) {
  val formattedDate =
    remember(note.createdAtEpochMillis, language) {
      LocaleManager.formatShortDate(note.createdAtEpochMillis, language)
    }
  EditorialSurfaceCard(
    modifier = modifier,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    shape = MaterialTheme.shapes.medium,
    contentPadding = PaddingValues(DipeSpacing.md),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
      horizontalArrangement = Arrangement.spacedBy(DipeSpacing.md),
    ) {
      Box(
        modifier =
          Modifier.width(3.dp)
            .fillMaxHeight()
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f)),
      )
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
      ) {
        Text(
          text = formattedDate,
          style = LocalDipeTypography.current.monoMetadata,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = note.content,
          style = MaterialTheme.typography.bodyLarge,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 3,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
internal fun ReadingHistorySection(
  journeys: List<ReadingJourneySummary>,
  language: AppLanguage,
  resources: Resources,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier,
  ) {
    if (journeys.isEmpty()) {
      Text(
        text = stringResource(R.string.journey_no_history),
        style = DipeTheme.typography.uiBody,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    } else {
      Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm)) {
        journeys.forEach { journey ->
          JourneyHistoryCard(
            journey = journey,
            language = language,
            durationText =
              LocaleManager.formatDuration(
                ReadingProgressMath.effectiveDurationMillis(
                  startEpochMillis = journey.session.startEpochMillis,
                  endEpochMillis = journey.session.endEpochMillis,
                  pausedAtEpochMillis = journey.session.pausedAtEpochMillis,
                  accumulatedPausedMillis = journey.session.accumulatedPausedMillis,
                ),
                resources,
              ),
          )
        }
      }
    }
  }
}

@Composable
internal fun JourneyHistoryCard(
  journey: ReadingJourneySummary,
  language: AppLanguage,
  durationText: String,
) {
  val session = journey.session
  val startStr = remember(session.startEpochMillis, language) {
    LocaleManager.formatShortDate(session.startEpochMillis, language)
  }
  val endStr = remember(session.endEpochMillis, language) {
    session.endEpochMillis?.let { LocaleManager.formatShortDate(it, language) }
  }
  val dateSpan =
    if (endStr != null) stringResource(R.string.journey_finished_span, startStr, endStr)
    else stringResource(R.string.journey_started_on, startStr)

  val copyDesc =
    journey.copy?.let { copy ->
      val label = copy.label?.takeIf { it.isNotBlank() } ?: copyMediaTypeLabel(copy.mediaType)
      val ed = journey.edition?.publisherOrNote?.takeIf { it.isNotBlank() }
      if (ed != null) "$label · $ed" else label
    } ?: stringResource(R.string.copy_archived_fallback)

  EditorialSurfaceCard(
    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    shape = MaterialTheme.shapes.medium,
    contentPadding = PaddingValues(DipeSpacing.md),
    modifier = Modifier.testTag("book_detail_journey_${session.id}"),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text =
            "${stringResource(R.string.journey_reread_label, session.rereadNumber)} · ${readingStatusLabel(session.status)}",
          style = DipeTheme.typography.uiTitle.copy(fontSize = 13.5.sp, lineHeight = 18.sp),
          color = readingStatusAccentColor(session.status),
        )
        Text(
          text = LocaleManager.formatPercent(session.progressPercent, language),
          style = LocalDipeTypography.current.monoMetadata,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Text(
        text = "$dateSpan · $durationText",
        style = LocalDipeTypography.current.monoMetadata,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      Text(
        text = copyDesc,
        style = DipeTheme.typography.uiBodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      if (journey.logs.isNotEmpty()) {
        Spacer(modifier = Modifier.height(DipeSpacing.xxs))
        val updatesLabel =
          pluralStringResource(
            R.plurals.progress_updates_count,
            journey.logs.size,
            journey.logs.size,
          )
        Text(
          text = updatesLabel,
          style = LocalDipeTypography.current.monoMetadata,
          color = MaterialTheme.colorScheme.secondary,
        )
        journey.logs.take(3).forEach { log ->
          val logDate = LocaleManager.formatShortDate(log.recordedAtEpochMillis, language)
          val logPage = log.pageNumber?.let { "p. ${LocaleManager.formatInteger(it, language)}" }
          val logPct = LocaleManager.formatPercent(log.progressPercent, language)
          val line =
            listOfNotNull(logDate, logPage, logPct, log.note?.takeIf { it.isNotBlank() })
              .joinToString(" · ")
          Text(
            text = line,
            style = DipeTheme.typography.uiBodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}
