package com.example.feature.library

import android.content.res.Resources
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.TabletAndroid
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.LocalDipeTypography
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
  Column(
    modifier = modifier.fillMaxWidth(),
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
        modifier = Modifier.testTag("book_detail_active_journey_card"),
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm)) {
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
      Row(horizontalArrangement = Arrangement.spacedBy(DipeSpacing.sm)) {
        Button(
          onClick = if (showReread) onStartReread else onStartReading,
          shape = CircleShape,
          colors =
            ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.secondary,
              contentColor = MaterialTheme.colorScheme.onSecondary,
            ),
          contentPadding = PaddingValues(horizontal = DipeSpacing.lg, vertical = 10.dp),
          modifier =
            Modifier.minimumInteractiveComponentSize()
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReadingStatusSection(
  currentStatus: ReadingStatus,
  onUpdateStatus: (ReadingStatus) -> Unit,
  modifier: Modifier = Modifier,
) {
  val chipColors =
    FilterChipDefaults.filterChipColors(
      selectedContainerColor = MaterialTheme.colorScheme.primary,
      selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
      containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
      labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )

  Column(
    modifier = modifier,
  ) {
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
      verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
    ) {
      ReadingStatus.entries.forEach { status ->
        val selected = currentStatus == status
        FilterChip(
          selected = selected,
          onClick = { onUpdateStatus(status) },
          label = {
            Text(
              text = readingStatusLabel(status),
              style = DipeTheme.typography.uiLabel,
            )
          },
          shape = CircleShape,
          colors = chipColors,
          border = null,
          modifier = Modifier.testTag("book_detail_status_${status.name.lowercase()}"),
        )
      }
    }
  }
}

@Composable
internal fun EditionCopiesSection(
  copies: List<BookCopy>,
  activeJourney: ReadingJourneySummary?,
  onAddCopy: () -> Unit,
  onEditCopy: (BookCopy) -> Unit,
  onSwitchToCopy: (sessionId: Long, copyId: Long) -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier,
    verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
  ) {
    if (copies.isEmpty()) {
      Text(
        text = stringResource(R.string.book_detail_no_copies),
        style = DipeTheme.typography.uiBody,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    } else {
      Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm)) {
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

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.End,
    ) {
      TextButton(
        onClick = onAddCopy,
        contentPadding = PaddingValues(horizontal = DipeSpacing.sm, vertical = DipeSpacing.xs),
        modifier =
          Modifier.minimumInteractiveComponentSize()
            .testTag("book_detail_add_copy_button"),
      ) {
        Text(
          text = stringResource(R.string.book_detail_add_copy),
          style = DipeTheme.typography.uiLabel,
          color = MaterialTheme.colorScheme.secondary,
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
internal fun OpenDiaryActionButton(
  onOpenDiary: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(modifier = modifier) {
    Button(
      onClick = onOpenDiary,
      shape = CircleShape,
      colors =
        ButtonDefaults.buttonColors(
          containerColor = MaterialTheme.colorScheme.secondaryContainer,
          contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
      contentPadding = PaddingValues(horizontal = DipeSpacing.lg, vertical = 10.dp),
      modifier =
        Modifier.minimumInteractiveComponentSize()
          .testTag("book_detail_open_diary_button"),
    ) {
      Icon(
        imageVector = Icons.Outlined.EditNote,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.secondary,
        modifier = Modifier.size(18.dp),
      )
      Spacer(modifier = Modifier.width(DipeSpacing.sm))
      Text(
        text = stringResource(R.string.book_detail_open_diary),
        style = DipeTheme.typography.uiLabel,
      )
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
