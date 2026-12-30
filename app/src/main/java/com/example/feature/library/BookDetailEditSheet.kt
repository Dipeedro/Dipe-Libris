package com.example.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.TabletAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.components.EditorialModalBottomSheet
import com.example.core.designsystem.components.EditorialSectionHeader
import com.example.core.designsystem.components.HairlineDivider
import com.example.core.designsystem.components.copyMediaTypeLabel
import com.example.core.model.BookCopy
import com.example.core.model.CopyMediaType
import com.example.core.model.Edition
import com.example.core.model.EditionWithBookCopies

/**
 * Centralized editorial "Editar" sheet for Book Detail administrative actions.
 * Reuses the existing callbacks, modal flags, and confirmation dialogs without
 * duplicating ViewModel or persistence logic.
 */
@Composable
internal fun BookDetailEditSheet(
  editions: List<EditionWithBookCopies>,
  focusedEdition: Edition?,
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
      verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
    ) {
      Text(
        text = stringResource(R.string.book_detail_edit),
        style = MaterialTheme.typography.headlineLarge,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(bottom = DipeSpacing.sm),
      )

      // Obra
      Column(
        modifier = Modifier.fillMaxWidth().testTag("book_detail_admin_group_work"),
        verticalArrangement = Arrangement.spacedBy(DipeSpacing.xxs),
      ) {
        EditorialSectionHeader(
          title = stringResource(R.string.book_detail_edit_group_work),
          modifier = Modifier.padding(bottom = DipeSpacing.xs),
        )
        EditSheetActionRow(
          label = stringResource(R.string.book_detail_edit_work),
          icon = Icons.Outlined.Edit,
          testTag = "book_detail_edit_work_button",
          showChevron = true,
          onClick = onOpenWorkEdit,
        )
        EditSheetActionRow(
          label =
            if (isCheckingUpdates) "…"
            else stringResource(R.string.detail_check_updates),
          icon = Icons.Outlined.AutoAwesome,
          testTag = "book_detail_check_updates_button",
          enabled = !isCheckingUpdates,
          onClick = onCheckMetadataUpdates,
        )
        EditSheetActionRow(
          label =
            stringResource(
              if (isFeaturedOnHome) R.string.book_detail_remove_home_feature
              else R.string.book_detail_feature_on_home,
            ),
          supportingText =
            if (isFeaturedOnHome) stringResource(R.string.book_detail_featured_on_home_hint)
            else null,
          supportingTestTag = "book_detail_feature_home_hint",
          icon = if (isFeaturedOnHome) Icons.Filled.Home else Icons.Outlined.Home,
          accentTint =
            if (isFeaturedOnHome) MaterialTheme.colorScheme.secondary
            else MaterialTheme.colorScheme.onSurface,
          testTag = "book_detail_feature_home_button",
          onClick = { onToggleFeaturedOnHome(!isFeaturedOnHome) },
        )
      }

      Spacer(modifier = Modifier.height(DipeSpacing.sm))
      HairlineDivider()
      Spacer(modifier = Modifier.height(DipeSpacing.sm))

      // Edições
      Column(
        modifier = Modifier.fillMaxWidth().testTag("book_detail_admin_group_editions"),
        verticalArrangement = Arrangement.spacedBy(DipeSpacing.xxs),
      ) {
        EditorialSectionHeader(
          title = stringResource(R.string.book_detail_edit_group_editions),
          modifier = Modifier.padding(bottom = DipeSpacing.xs),
        )
        if (focusedEdition != null) {
          EditSheetActionRow(
            label = stringResource(R.string.book_detail_edit_edition),
            icon = Icons.AutoMirrored.Outlined.MenuBook,
            testTag = "book_detail_edit_edition_button",
            showChevron = true,
            onClick = { onOpenEditionEdit(focusedEdition) },
          )
          if (focusedEditionCopies.size == 1) {
            val singleCopy = focusedEditionCopies.single()
            val singleCopyLabel =
              singleCopy.label?.takeIf { it.isNotBlank() }
                ?: copyMediaTypeLabel(singleCopy.mediaType)
            EditSheetActionRow(
              label = stringResource(R.string.copy_edit_title),
              supportingText = singleCopyLabel,
              icon =
                if (singleCopy.mediaType == CopyMediaType.DIGITAL) Icons.Outlined.TabletAndroid
                else Icons.Outlined.AutoStories,
              testTag = "book_detail_edit_sheet_edit_copy_button",
              showChevron = true,
              onClick = { onOpenEditCopy(singleCopy) },
            )
          } else if (focusedEditionCopies.size >= 2) {
            EditSheetActionRow(
              label = stringResource(R.string.copy_edit_title),
              icon = Icons.Outlined.AutoStories,
              testTag = "book_detail_edit_sheet_edit_copy_button",
              trailingIcon =
                if (copiesExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
              onClick = { copiesExpanded = !copiesExpanded },
            )
            if (copiesExpanded) {
              val activeBadgeLabel = stringResource(R.string.copy_active_reading_badge)
              Column(
                modifier = Modifier.fillMaxWidth().padding(start = DipeSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(DipeSpacing.xxs),
              ) {
                focusedEditionCopies.forEach { copy ->
                  val isActiveCopy = activeReadingCopyId == copy.id
                  val copyTitle =
                    copy.label?.takeIf { it.isNotBlank() } ?: copyMediaTypeLabel(copy.mediaType)
                  val copyMeta =
                    listOfNotNull(
                      copyMediaTypeLabel(copy.mediaType),
                      copy.locationOrPlatform?.takeIf { it.isNotBlank() },
                      copy.physicalFormat?.takeIf { it.isNotBlank() },
                      if (isActiveCopy) activeBadgeLabel else null,
                    ).joinToString(" · ")
                  EditSheetActionRow(
                    label = copyTitle,
                    supportingText = copyMeta,
                    icon =
                      if (copy.mediaType == CopyMediaType.DIGITAL) Icons.Outlined.TabletAndroid
                      else Icons.AutoMirrored.Outlined.MenuBook,
                    accentTint = if (isActiveCopy) MaterialTheme.colorScheme.secondary else null,
                    testTag = "book_detail_edit_sheet_copy_${copy.id}",
                    showChevron = true,
                    onClick = { onOpenEditCopy(copy) },
                  )
                }
              }
            }
          }
          EditSheetActionRow(
            label = stringResource(R.string.book_detail_add_copy),
            icon = Icons.Outlined.Add,
            testTag = "book_detail_edit_sheet_add_copy_button",
            showChevron = true,
            onClick = { onOpenAddCopy(focusedEdition) },
          )
          if (!focusedEdition.isPrimary && editions.size > 1) {
            EditSheetActionRow(
              label = stringResource(R.string.book_detail_set_primary_edition),
              icon = Icons.Outlined.StarOutline,
              testTag = "book_detail_set_primary_edition_button",
              onClick = { onSetPrimaryEdition(focusedEdition.id) },
            )
          }
        }
        EditSheetActionRow(
          label = stringResource(R.string.book_detail_add_edition),
          icon = Icons.Outlined.Add,
          testTag = "book_detail_add_edition_button",
          showChevron = true,
          onClick = onOpenAddEdition,
        )
        if (editions.size >= 2) {
          EditSheetActionRow(
            label = stringResource(R.string.book_detail_compare_editions),
            icon = Icons.AutoMirrored.Outlined.CompareArrows,
            testTag = "book_detail_compare_editions_button",
            showChevron = true,
            onClick = onOpenComparison,
          )
        }
        if (focusedEdition != null && editions.size > 1) {
          EditSheetActionRow(
            label = stringResource(R.string.book_detail_delete_edition),
            icon = Icons.Outlined.DeleteOutline,
            isDestructive = true,
            testTag = "book_detail_delete_edition_button",
            onClick = { onRequestDeleteEdition(focusedEdition) },
          )
        }
      }

      Spacer(modifier = Modifier.height(DipeSpacing.md))
      HairlineDivider()
      Spacer(modifier = Modifier.height(DipeSpacing.sm))

      // Biblioteca (zona destrutiva isolada)
      Column(
        modifier = Modifier.fillMaxWidth().testTag("book_detail_admin_group_library"),
        verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
      ) {
        EditorialSectionHeader(
          title = stringResource(R.string.book_detail_edit_group_library),
        )
        EditSheetActionRow(
          label = stringResource(R.string.book_detail_delete),
          icon = Icons.Outlined.DeleteOutline,
          isDestructive = true,
          isolatedDestructive = true,
          enabled = !isDeleting,
          testTag = "book_detail_delete_button",
          onClick = onRequestDeleteBook,
        )
      }

      Spacer(modifier = Modifier.height(DipeSpacing.sm))
    }
  }
}

@Composable
private fun EditSheetActionRow(
  label: String,
  icon: ImageVector,
  testTag: String,
  onClick: () -> Unit,
  enabled: Boolean = true,
  isDestructive: Boolean = false,
  isolatedDestructive: Boolean = false,
  showChevron: Boolean = false,
  trailingIcon: ImageVector? = null,
  accentTint: Color? = null,
  supportingText: String? = null,
  supportingTestTag: String? = null,
) {
  val baseContentColor =
    when {
      isDestructive -> MaterialTheme.colorScheme.error
      accentTint != null -> accentTint
      else -> MaterialTheme.colorScheme.onSurface
    }
  val effectiveContentColor =
    if (enabled) baseContentColor else baseContentColor.copy(alpha = 0.42f)
  val effectiveIconTint =
    when {
      !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f)
      isDestructive -> MaterialTheme.colorScheme.error
      accentTint != null -> accentTint
      else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
  val containerColor =
    if (isolatedDestructive) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.36f)
    else Color.Transparent

  Surface(
    onClick = onClick,
    enabled = enabled,
    shape = MaterialTheme.shapes.medium,
    color = containerColor,
    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag(testTag),
  ) {
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .padding(horizontal = DipeSpacing.compact, vertical = DipeSpacing.compact),
      horizontalArrangement = Arrangement.spacedBy(DipeSpacing.md),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = effectiveIconTint,
        modifier = Modifier.size(20.dp),
      )
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(DipeSpacing.xxs),
      ) {
        Text(
          text = label,
          style = DipeTheme.typography.uiLabel,
          color = effectiveContentColor,
        )
        if (!supportingText.isNullOrBlank()) {
          Text(
            text = supportingText,
            style = DipeTheme.typography.uiBodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier =
              if (supportingTestTag != null) Modifier.testTag(supportingTestTag) else Modifier,
          )
        }
      }
      val resolvedTrailingIcon =
        trailingIcon ?: if (showChevron) Icons.AutoMirrored.Outlined.KeyboardArrowRight else null
      if (resolvedTrailingIcon != null) {
        Icon(
          imageVector = resolvedTrailingIcon,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
          modifier = Modifier.size(18.dp),
        )
      }
    }
  }
}
