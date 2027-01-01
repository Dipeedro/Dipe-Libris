package com.example.feature.library

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.components.BookCoverArtwork
import com.example.core.designsystem.components.EditorialModalBottomSheet
import com.example.core.designsystem.components.HairlineDivider
import com.example.core.designsystem.components.copyMediaTypeLabel
import com.example.core.model.BookCopy
import com.example.core.model.CopyMediaType
import com.example.core.model.Edition
import com.example.core.model.EditionWithBookCopies

/**
 * Editorial "Editar" sheet for Book Detail administrative actions.
 *
 * One grid governs every row: a 36dp leading slot, a 16dp gutter, the label
 * column, and a trailing slot right-aligned to the same edge. Dividers start
 * at the label column. Groups are separated by space and hairlines only —
 * no group titles, no supporting legends, no box backgrounds.
 */
private val EditSheetLeadingSlot = 36.dp
private val EditSheetGutter = 16.dp
private val EditSheetRowMinHeight = 56.dp

@Composable
internal fun BookDetailEditSheet(
  editions: List<EditionWithBookCopies>,
  focusedEdition: Edition?,
  workTitle: String = "",
  workAuthor: String = "",
  focusedEditionCopies: List<BookCopy> = emptyList(),
  activeReadingCopyId: Long? = null,
  isCheckingUpdates: Boolean,
  isFeaturedOnHome: Boolean,
  isDeleting: Boolean,
  onDismiss: () -> Unit,
  onOpenWorkEdit: () -> Unit,
  onCheckMetadataUpdates: () -> Unit,
  onToggleFeaturedOnHome: (Boolean) -> Unit,
  onOpenEditionEdit: (Edition) -> Unit,
  onOpenEditCopy: (BookCopy) -> Unit = {},
  onOpenAddCopy: (Edition) -> Unit = {},
  onSetPrimaryEdition: (Long) -> Unit,
  onOpenAddEdition: () -> Unit,
  onOpenComparison: () -> Unit,
  onRequestDeleteEdition: (Edition) -> Unit,
  onRequestDeleteBook: () -> Unit,
) {
  var copiesExpanded by remember(focusedEdition?.id) { mutableStateOf(false) }
  EditorialModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetTestTag = "book_detail_edit_sheet",
    scrollableContent = true,
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .padding(horizontal = DipeSpacing.lg, vertical = DipeSpacing.sm),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.book_detail_edit),
          style = MaterialTheme.typography.headlineLarge,
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.weight(1f),
        )
        IconButton(
          onClick = onDismiss,
          modifier = Modifier.size(48.dp).testTag("book_detail_edit_sheet_close_button"),
        ) {
          Icon(
            painter = painterResource(R.drawable.ic_edit_sheet_close),
            contentDescription = stringResource(R.string.cd_close),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
          )
        }
      }

      Spacer(modifier = Modifier.height(DipeSpacing.sm))

      // Obra
      Column(
        modifier = Modifier.fillMaxWidth().testTag("book_detail_admin_group_work"),
      ) {
        EditSheetActionRow(
          label = stringResource(R.string.book_detail_edit_work),
          iconRes = R.drawable.ic_contributor_editing,
          testTag = "book_detail_edit_work_button",
          showChevron = true,
          onClick = onOpenWorkEdit,
        )
        EditSheetActionRow(
          label =
            if (isCheckingUpdates) stringResource(R.string.detail_checking_updates)
            else stringResource(R.string.detail_check_updates),
          iconRes = R.drawable.ic_detail_update_suggestions,
          testTag = "book_detail_check_updates_button",
          enabled = !isCheckingUpdates,
          showProgress = isCheckingUpdates,
          onClick = onCheckMetadataUpdates,
        )
        EditSheetFeatureRow(
          label = stringResource(R.string.book_detail_feature_on_home),
          checked = isFeaturedOnHome,
          onCheckedChange = onToggleFeaturedOnHome,
        )
      }

      Spacer(modifier = Modifier.height(DipeSpacing.sm))
      HairlineDivider()
      Spacer(modifier = Modifier.height(DipeSpacing.sm))

      // Edição em foco e exemplares
      Column(
        modifier = Modifier.fillMaxWidth().testTag("book_detail_admin_group_editions"),
      ) {
        if (focusedEdition != null) {
          EditSheetEditionIdentityRow(
            edition = focusedEdition,
            workTitle = workTitle,
            workAuthor = workAuthor,
            onClick = { onOpenEditionEdit(focusedEdition) },
          )
          if (focusedEditionCopies.isNotEmpty()) {
            EditSheetDivider()
            if (focusedEditionCopies.size == 1) {
              val singleCopy = focusedEditionCopies.single()
              EditSheetActionRow(
                label = stringResource(R.string.copy_edit_title),
                iconRes =
                  if (singleCopy.mediaType == CopyMediaType.DIGITAL)
                    R.drawable.ic_edit_sheet_tablet_android
                  else R.drawable.ic_edit_sheet_book_2,
                testTag = "book_detail_edit_sheet_edit_copy_button",
                showChevron = true,
                onClick = { onOpenEditCopy(singleCopy) },
              )
            } else {
              EditSheetActionRow(
                label = stringResource(R.string.copy_edit_title),
                iconRes = R.drawable.ic_edit_sheet_book_2,
                testTag = "book_detail_edit_sheet_edit_copy_button",
                trailingIconRes =
                  if (copiesExpanded) R.drawable.ic_edit_sheet_expand_less
                  else R.drawable.ic_edit_sheet_expand_more,
                expanded = copiesExpanded,
                onClick = { copiesExpanded = !copiesExpanded },
              )
              if (copiesExpanded) {
                val activeBadgeLabel = stringResource(R.string.copy_active_reading_badge)
                focusedEditionCopies.forEach { copy ->
                  EditSheetDivider()
                  val isActiveCopy = activeReadingCopyId == copy.id
                  val copyTitle =
                    copy.label?.takeIf { it.isNotBlank() }
                      ?: copyMediaTypeLabel(copy.mediaType)
                  EditSheetActionRow(
                    label = copyTitle,
                    iconRes =
                      if (copy.mediaType == CopyMediaType.DIGITAL)
                        R.drawable.ic_edit_sheet_tablet_android
                      else R.drawable.ic_edit_sheet_book_2,
                    testTag = "book_detail_edit_sheet_copy_${copy.id}",
                    showChevron = true,
                    trailingBadge = if (isActiveCopy) activeBadgeLabel else null,
                    onClick = { onOpenEditCopy(copy) },
                  )
                }
              }
            }
          }
          if (!focusedEdition.isPrimary && editions.size > 1) {
            EditSheetDivider()
            EditSheetActionRow(
              label = stringResource(R.string.book_detail_set_primary_edition),
              iconRes = R.drawable.ic_edit_sheet_star,
              testTag = "book_detail_set_primary_edition_button",
              onClick = { onSetPrimaryEdition(focusedEdition.id) },
            )
          }
          if (editions.size >= 2) {
            EditSheetDivider()
            EditSheetActionRow(
              label = stringResource(R.string.book_detail_compare_editions),
              iconRes = R.drawable.ic_contributor_adaptation,
              testTag = "book_detail_compare_editions_button",
              showChevron = true,
              onClick = onOpenComparison,
            )
          }
        }

        Spacer(modifier = Modifier.height(DipeSpacing.compact))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(DipeSpacing.compact),
        ) {
          if (focusedEdition != null) {
            EditSheetCreatePill(
              label = stringResource(R.string.book_detail_add_copy),
              testTag = "book_detail_edit_sheet_add_copy_button",
              modifier = Modifier.weight(1f),
              onClick = { onOpenAddCopy(focusedEdition) },
            )
          }
          EditSheetCreatePill(
            label = stringResource(R.string.book_detail_add_edition),
            testTag = "book_detail_add_edition_button",
            modifier = Modifier.weight(1f),
            onClick = onOpenAddEdition,
          )
        }

        if (focusedEdition != null && editions.size > 1) {
          Spacer(modifier = Modifier.height(DipeSpacing.compact))
          EditSheetActionRow(
            label =
              stringResource(
                R.string.book_detail_delete_edition_named,
                editionIdentityLabel(focusedEdition),
              ),
            iconRes = R.drawable.ic_edit_sheet_delete,
            isDestructive = true,
            testTag = "book_detail_delete_edition_button",
            onClick = { onRequestDeleteEdition(focusedEdition) },
          )
        }
      }

      Spacer(modifier = Modifier.height(DipeSpacing.compact))

      // Biblioteca (zona destrutiva isolada, sem slab)
      Column(
        modifier = Modifier.fillMaxWidth().testTag("book_detail_admin_group_library"),
      ) {
        EditSheetActionRow(
          label = stringResource(R.string.book_detail_delete),
          iconRes = R.drawable.ic_edit_sheet_delete,
          isDestructive = true,
          usePastelTone = true,
          enabled = !isDeleting,
          testTag = "book_detail_delete_button",
          onClick = onRequestDeleteBook,
        )
      }

      Spacer(modifier = Modifier.height(DipeSpacing.sm))
    }
  }
}

/** "Harlequin · 2022" — publisher through the display formatter, year when present. */
internal fun editionIdentityLabel(edition: Edition): String {
  val publisher = publisherDisplayName(edition.publisherOrNote)
  val parts =
    listOfNotNull(
      publisher?.takeIf { it.isNotBlank() },
      edition.publicationYear?.toString(),
    )
  return parts.joinToString(" · ").ifBlank {
    edition.editionLabel?.takeIf { it.isNotBlank() } ?: ""
  }
}

@Composable
private fun EditSheetDivider() {
  HairlineDivider(
    modifier = Modifier.padding(start = EditSheetLeadingSlot + EditSheetGutter)
  )
}

@Composable
private fun EditSheetLeadingIcon(
  @DrawableRes iconRes: Int,
  tint: Color,
  containerColor: Color,
) {
  Box(
    modifier =
      Modifier.size(EditSheetLeadingSlot)
        .clip(CircleShape)
        .background(containerColor),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      painter = painterResource(iconRes),
      contentDescription = null,
      tint = tint,
      modifier = Modifier.size(20.dp),
    )
  }
}

@Composable
private fun EditSheetTrailingChevron() {
  Box(
    modifier = Modifier.width(EditSheetLeadingSlot),
    contentAlignment = Alignment.CenterEnd,
  ) {
    Icon(
      painter = painterResource(R.drawable.ic_edit_sheet_chevron_right),
      contentDescription = null,
      tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
      modifier = Modifier.size(18.dp),
    )
  }
}

@Composable
private fun EditSheetActionRow(
  label: String,
  @DrawableRes iconRes: Int,
  testTag: String,
  onClick: () -> Unit,
  enabled: Boolean = true,
  isDestructive: Boolean = false,
  usePastelTone: Boolean = false,
  showChevron: Boolean = false,
  showProgress: Boolean = false,
  @DrawableRes trailingIconRes: Int? = null,
  trailingBadge: String? = null,
  expanded: Boolean? = null,
) {
  val contentColor =
    when {
      !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f)
      isDestructive && !usePastelTone -> MaterialTheme.colorScheme.error
      else -> MaterialTheme.colorScheme.onSurface
    }
  val iconTint =
    when {
      !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f)
      isDestructive && !usePastelTone -> MaterialTheme.colorScheme.error
      else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
  val iconContainer =
    if (isDestructive && !usePastelTone)
      MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
    else MaterialTheme.colorScheme.surfaceContainerLow
  val expandedState = expanded?.let {
    stringResource(if (it) R.string.cd_expanded else R.string.cd_collapsed)
  }

  Row(
    modifier =
      Modifier.fillMaxWidth()
        .heightIn(min = EditSheetRowMinHeight)
        .clickable(enabled = enabled, onClick = onClick)
        .semantics(mergeDescendants = true) {
          role = Role.Button
          if (expandedState != null) stateDescription = expandedState
        }
        .testTag(testTag),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    EditSheetLeadingIcon(iconRes = iconRes, tint = iconTint, containerColor = iconContainer)
    Spacer(modifier = Modifier.width(EditSheetGutter))
    Text(
      text = label,
      style = DipeTheme.typography.uiLabel.copy(fontSize = 15.sp, lineHeight = 20.sp),
      color = contentColor,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    if (trailingBadge != null) {
      EditSheetBadge(text = trailingBadge)
      Spacer(modifier = Modifier.width(DipeSpacing.sm))
    }
    when {
      showProgress ->
        Box(
          modifier = Modifier.width(EditSheetLeadingSlot),
          contentAlignment = Alignment.CenterEnd,
        ) {
          CircularProgressIndicator(
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            strokeWidth = 2.dp,
            modifier = Modifier.size(18.dp),
          )
        }
      trailingIconRes != null ->
        Box(
          modifier = Modifier.width(EditSheetLeadingSlot),
          contentAlignment = Alignment.CenterEnd,
        ) {
          Icon(
            painter = painterResource(trailingIconRes),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.size(18.dp),
          )
        }
      showChevron -> EditSheetTrailingChevron()
    }
  }
}

@Composable
private fun EditSheetFeatureRow(
  label: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .heightIn(min = EditSheetRowMinHeight)
        .toggleable(
          value = checked,
          role = Role.Switch,
          onValueChange = onCheckedChange,
        )
        .testTag("book_detail_feature_home_button"),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    EditSheetLeadingIcon(
      iconRes = R.drawable.ic_edit_sheet_home,
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
      containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    )
    Spacer(modifier = Modifier.width(EditSheetGutter))
    Text(
      text = label,
      style = DipeTheme.typography.uiLabel.copy(fontSize = 15.sp, lineHeight = 20.sp),
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    Switch(
      checked = checked,
      onCheckedChange = null,
      colors =
        SwitchDefaults.colors(
          checkedTrackColor = MaterialTheme.colorScheme.secondary,
          checkedThumbColor = MaterialTheme.colorScheme.onSecondary,
          checkedBorderColor = Color.Transparent,
          uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
          uncheckedThumbColor = MaterialTheme.colorScheme.surface,
          uncheckedBorderColor = Color.Transparent,
        ),
      modifier = Modifier.testTag("book_detail_feature_home_switch"),
    )
  }
}

@Composable
private fun EditSheetEditionIdentityRow(
  edition: Edition,
  workTitle: String,
  workAuthor: String,
  onClick: () -> Unit,
) {
  val identity = editionIdentityLabel(edition)
  val label = identity.ifBlank { stringResource(R.string.book_detail_edit_edition) }
  val primaryBadge = stringResource(R.string.book_detail_primary_edition_badge)
  val description =
    stringResource(
      R.string.book_detail_edit_edition_accessibility,
      label,
      if (edition.isPrimary) primaryBadge else "",
    ).trim().trimEnd(',', ' ')

  Row(
    modifier =
      Modifier.fillMaxWidth()
        .heightIn(min = EditSheetRowMinHeight)
        .clickable(onClick = onClick)
        .clearAndSetSemantics {
          role = Role.Button
          contentDescription = description
          testTag = "book_detail_edit_edition_button"
        },
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = Modifier.width(EditSheetLeadingSlot),
      contentAlignment = Alignment.Center,
    ) {
      BookCoverArtwork(
        title = workTitle,
        author = workAuthor,
        coverUri = edition.coverUri,
        compact = true,
        elevated = false,
        shadowElevation = 0.dp,
        modifier = Modifier.width(32.dp),
      )
    }
    Spacer(modifier = Modifier.width(EditSheetGutter))
    Text(
      text = label,
      style =
        DipeTheme.typography.uiLabel.copy(
          fontSize = 15.sp,
          lineHeight = 20.sp,
          fontWeight = FontWeight.Medium,
        ),
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    if (edition.isPrimary) {
      EditSheetBadge(text = primaryBadge)
      Spacer(modifier = Modifier.width(DipeSpacing.xs))
    }
    EditSheetTrailingChevron()
  }
}

@Composable
private fun EditSheetBadge(text: String) {
  Surface(
    shape = RoundedCornerShape(percent = 50),
    color = MaterialTheme.colorScheme.secondaryContainer,
  ) {
    Text(
      text = text,
      style = DipeTheme.typography.uiLabelMedium,
      color = MaterialTheme.colorScheme.onSecondaryContainer,
      maxLines = 1,
      modifier = Modifier.padding(horizontal = DipeSpacing.compact, vertical = 4.dp),
    )
  }
}

@Composable
private fun EditSheetCreatePill(
  label: String,
  testTag: String,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(percent = 50),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    modifier = modifier.heightIn(min = 48.dp).testTag(testTag),
  ) {
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .padding(horizontal = DipeSpacing.md, vertical = DipeSpacing.compact),
      horizontalArrangement = Arrangement.Center,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        painter = painterResource(R.drawable.ic_edit_sheet_add),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(16.dp),
      )
      Spacer(modifier = Modifier.width(DipeSpacing.xs))
      Text(
        text = label,
        style = DipeTheme.typography.uiLabel.copy(fontSize = 14.sp, lineHeight = 19.sp),
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}
