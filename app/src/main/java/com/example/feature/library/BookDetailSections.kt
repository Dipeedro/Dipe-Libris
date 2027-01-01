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
import androidx.compose.foundation.background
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.designsystem.DipeMotion.microPressScale
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.LocalDipeTypography
import com.example.core.sensory.SensoryEvent
import com.example.core.sensory.rememberSensoryDispatcher
import com.example.core.designsystem.components.EditorialProgressBar
import com.example.core.designsystem.components.EditorialSurfaceCard
import com.example.core.designsystem.components.copyMediaTypeLabel
import com.example.core.designsystem.components.readingStatusAccentColor
import com.example.core.designsystem.components.readingStatusLabel
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.BookCopy
import com.example.core.model.CopyMediaType
import com.example.core.model.DiaryEntry
import com.example.core.model.ReadingJourneySummary
import com.example.core.model.ReadingProgressMath
import com.example.core.model.ReadingStatus
import com.example.core.model.WorkContributor
import com.example.feature.author.CompactAuthorBlock
import com.example.feature.author.SecondaryContributorBlock
import com.example.feature.author.bookContributorHierarchy
import com.example.feature.author.toAuthorPresentation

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
  onStartReading: (StartJourneyMode) -> Unit,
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
    val pausedJourney = activeJourney?.takeIf { it.session.status == ReadingStatus.PAUSED }
    if (activeJourney != null && pausedJourney == null) {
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
                    publisherDisplayName(readingEdition.publisherOrNote)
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
      // One normal primary button, named by the book's state instead of
      // everything reading as a fresh start or a reread. A paused journey
      // resumes its own session and page; an abandoned book invites the
      // reader back into a new journey; only a finished (or previously
      // read) book offers a reread.
      val mode =
        when {
          pausedJourney != null -> StartJourneyMode.RESUME
          workStatus == ReadingStatus.ABANDONED -> StartJourneyMode.RETURN
          workStatus == ReadingStatus.PAUSED -> StartJourneyMode.RESUME
          workStatus == ReadingStatus.READING -> StartJourneyMode.CONTINUE
          workStatus == ReadingStatus.FINISHED || hasPastJourneys -> StartJourneyMode.REREAD
          else -> StartJourneyMode.START
        }
      Box(
        modifier = Modifier.fillMaxWidth().height(BookDetailReadingAreaHeight),
        contentAlignment = Alignment.Center,
      ) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
        ) {
          if (pausedJourney != null) {
            val session = pausedJourney.session
            val totalPages =
              ReadingProgressMath.effectiveTotalPages(
                pausedJourney.edition?.totalPages,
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
            Text(
              text =
                stringResource(
                  R.string.journey_paused_at,
                  progressText,
                  LocaleManager.formatPercent(session.progressPercent, language),
                ),
              style = LocalDipeTypography.current.monoMetadata,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.testTag("book_detail_paused_caption"),
            )
          }
          Button(
            onClick = {
              when {
                mode == StartJourneyMode.REREAD -> onStartReread()
                mode == StartJourneyMode.RESUME && pausedJourney != null -> onResume()
                else -> onStartReading(mode)
              }
            },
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
                  when (mode) {
                    StartJourneyMode.START -> "book_detail_start_reading_button"
                    StartJourneyMode.CONTINUE -> "book_detail_continue_reading_button"
                    StartJourneyMode.RESUME -> "book_detail_resume_button"
                    StartJourneyMode.REREAD -> "book_detail_start_reread_button"
                    StartJourneyMode.RETURN -> "book_detail_return_reading_button"
                  }
                ),
          ) {
            Text(
              text =
                stringResource(
                  when (mode) {
                    StartJourneyMode.START -> R.string.journey_start_reading
                    StartJourneyMode.CONTINUE -> R.string.journey_continue_reading
                    StartJourneyMode.RESUME -> R.string.journey_resume_reading
                    StartJourneyMode.REREAD -> R.string.journey_start_reread
                    StartJourneyMode.RETURN -> R.string.journey_return_reading
                  }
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

@Composable
internal fun ReadingStatusSection(
  currentStatus: ReadingStatus,
  onUpdateStatus: (ReadingStatus) -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = rememberLibraryControlsPalette()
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
          .background(palette.filterUnselectedContainer)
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
            palette = palette,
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
  palette: LibraryControlsPalette,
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
      targetValue = if (selected) palette.filterSelectedContainer else Color.Transparent,
      animationSpec = motion.standardTween(200),
      label = "status_rail_container_${status.name}",
    )
  val contentColorState =
    animateColorAsState(
      targetValue = if (selected) palette.filterSelectedText else palette.filterUnselectedText,
      animationSpec = motion.standardTween(200),
      label = "status_rail_content_${status.name}",
    )
  val iconColorState =
    animateColorAsState(
      targetValue = if (selected) palette.filterSelectedIcon else palette.filterUnselectedIcon,
      animationSpec = motion.standardTween(200),
      label = "status_rail_icon_${status.name}",
    )
  val iconColorProducer = remember(iconColorState) { ColorProducer { iconColorState.value } }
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
          indication = null,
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
  // Extra space above the title, beyond the LazyColumn's DipeSpacing.lg,
  // so the status pills are equidistant from the reading card and from
  // this section. Computed by the caller from the real bottom inset.
  topSpacing: Dp = 0.dp,
) {
  // No card: the text sits directly on the page in Allo. The title is
  // centered in the theme accent with a larger hierarchy than the old
  // gray left-aligned kicker. Each paragraph opens with a first-line
  // indent of DipeSpacing.lg, like a printed page.
  var expanded by remember(synopsis) { mutableStateOf(false) }
  val collapsible = synopsis.length > SYNOPSIS_COLLAPSE_THRESHOLD_CHARS
  val bodyStyle = MaterialTheme.typography.bodyLarge
  val density = LocalDensity.current
  val paragraphStyle =
    synopsisParagraphStyle(
      base = bodyStyle,
      firstLineIndent = with(density) { DipeSpacing.lg.toSp() },
      languageTag = LocalAppLanguage.current.tag,
    )
  val lineHeight = with(density) { bodyStyle.lineHeight.toDp() }
  Column(
    modifier = modifier.padding(top = topSpacing).testTag("book_detail_synopsis_section"),
  ) {
    Text(
      text = stringResource(R.string.detail_about_work_section),
      style = DipeTheme.typography.uiTitle.copy(fontSize = 20.sp, lineHeight = 26.sp),
      color = MaterialTheme.colorScheme.secondary,
      textAlign = TextAlign.Center,
      modifier =
        Modifier.fillMaxWidth()
          .padding(bottom = DipeSpacing.md)
          .testTag("book_detail_synopsis_title"),
    )
    if (collapsible && !expanded) {
      // Collapsed: the same paragraph column clipped to six lines, with
      // the last two lines dissolving through an alpha mask on the text
      // itself (smoothstep stops, no background-colored veil, no band,
      // no ellipsis). The expand control sits below the dissolved area
      // on clean page background, never over legible text.
      Box(
        modifier =
          Modifier.fillMaxWidth()
            .height(lineHeight * SYNOPSIS_COLLAPSED_MAX_LINES)
            .clip(androidx.compose.ui.graphics.RectangleShape)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
              drawContent()
              drawRect(
                brush =
                  Brush.verticalGradient(
                    colorStops = synopsisFadeStops(),
                    startY = size.height * (1f - SYNOPSIS_FADE_LINES.toFloat() / SYNOPSIS_COLLAPSED_MAX_LINES),
                    endY = size.height,
                  ),
                blendMode = BlendMode.DstIn,
              )
            }
            .testTag("book_detail_synopsis_fade"),
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm)) {
          synopsis.split("\n\n").forEach { paragraph ->
            Text(
              text = paragraph,
              style = paragraphStyle,
              color = MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.testTag("book_detail_synopsis_text"),
            )
          }
        }
      }
      TextButton(
        onClick = { expanded = true },
        contentPadding = PaddingValues(horizontal = DipeSpacing.md, vertical = DipeSpacing.xs),
        modifier =
          Modifier.align(Alignment.CenterHorizontally)
            .padding(top = DipeSpacing.xs)
            .minimumInteractiveComponentSize()
            .testTag("book_detail_synopsis_toggle"),
      ) {
        Text(
          text = stringResource(R.string.detail_synopsis_expand) + " \u2193",
          style = DipeTheme.typography.uiLabel,
          color = MaterialTheme.colorScheme.secondary,
        )
      }
    } else {
      Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm)) {
        synopsis.split("\n\n").forEach { paragraph ->
          Text(
            text = paragraph,
            style = paragraphStyle,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag("book_detail_synopsis_text"),
          )
        }
      }
      if (collapsible) {
        TextButton(
          onClick = { expanded = false },
          contentPadding = PaddingValues(horizontal = DipeSpacing.md, vertical = DipeSpacing.xs),
          modifier =
            Modifier.align(Alignment.CenterHorizontally)
              .minimumInteractiveComponentSize()
              .testTag("book_detail_synopsis_toggle"),
        ) {
          Text(
            text = stringResource(R.string.detail_synopsis_collapse) + " \u2191",
            style = DipeTheme.typography.uiLabel,
            color = MaterialTheme.colorScheme.secondary,
          )
        }
      }
    }
  }
}

private const val SYNOPSIS_COLLAPSE_THRESHOLD_CHARS = 420
private const val SYNOPSIS_COLLAPSED_MAX_LINES = 6
private const val SYNOPSIS_FADE_LINES = 2

/**
 * Synopsis body: justified Allo with automatic syllable hyphenation in
 * the app language, paragraph line breaking, and the first-line indent.
 * Justification without hyphenation opens ugly word gaps in Portuguese;
 * Hyphens.Auto + LineBreak.Paragraph is the printed-page pairing.
 */
internal fun synopsisParagraphStyle(
  base: TextStyle,
  firstLineIndent: androidx.compose.ui.unit.TextUnit,
  languageTag: String,
): TextStyle =
  base.copy(
    textAlign = TextAlign.Justify,
    hyphens = Hyphens.Auto,
    lineBreak = LineBreak.Paragraph,
    localeList = LocaleList(languageTag),
    textIndent = TextIndent(firstLine = firstLineIndent),
  )

/** Smoothstep alpha stops across the fade region: 1 -> 0, no hard edge. */
internal fun synopsisFadeStops(): Array<Pair<Float, Color>> {
  val steps = 8
  return Array(steps + 1) { i ->
    val t = i.toFloat() / steps
    val smooth = t * t * (3f - 2f * t)
    t to Color.Black.copy(alpha = 1f - smooth)
  }
}

/**
 * Contributor hierarchy immediately after the synopsis. Authors and
 * co-authors carry the full block: circular photo/painting above the
 * centered name and one short occupation line whose first profession
 * matches their role in this work. Every other contributor is secondary:
 * a smaller name under a same-color role icon, with no photo, painting or
 * monogram. No card, section title, divider or photo credit (the full
 * credit lives on Author Detail). A real biography opens the profile; an
 * unresolved contributor opens automatic identification instead of being
 * a dead click. People are never merged or duplicated by name alone.
 */
@Composable
internal fun BookDetailAuthorBlockSection(
  contributors: List<WorkContributor>,
  onOpenAuthor: (Long) -> Unit,
  onIdentifyAuthor: (Long) -> Unit = onOpenAuthor,
  modifier: Modifier = Modifier,
) {
  val hierarchy = bookContributorHierarchy(contributors)
  if (hierarchy.isEmpty) return
  Column(
    modifier = modifier.fillMaxWidth().testTag("book_detail_author_block_section"),
    verticalArrangement = Arrangement.spacedBy(DipeSpacing.md),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    hierarchy.fullAuthors.forEach { author ->
      val presentation = author.toAuthorPresentation()
      CompactAuthorBlock(
        presentation = presentation,
        onClick =
          when {
            presentation.hasBiography -> ({ onOpenAuthor(author.contributorId) })
            presentation.isUnresolved -> ({ onIdentifyAuthor(author.contributorId) })
            else -> null
          },
        centered = true,
        testTag = "book_detail_author_block_${author.contributorId}",
        showPhotoCredit = false,
      )
    }
    if (hierarchy.secondary.isNotEmpty()) {
      Column(
        verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        hierarchy.secondary.forEach { contributor ->
          val presentation = contributor.toAuthorPresentation()
          SecondaryContributorBlock(
            presentation = presentation,
            onClick =
              when {
                presentation.hasBiography -> ({ onOpenAuthor(contributor.contributorId) })
                presentation.isUnresolved ->
                  ({ onIdentifyAuthor(contributor.contributorId) })
                else -> null
              },
            testTag = "book_detail_contributor_block_${contributor.contributorId}",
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
      val ed = publisherDisplayName(journey.edition?.publisherOrNote)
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
