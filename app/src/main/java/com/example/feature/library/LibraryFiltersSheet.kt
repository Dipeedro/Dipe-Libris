package com.example.feature.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.components.EditorialModalBottomSheet
import com.example.core.designsystem.components.EditorialSectionHeader
import com.example.core.designsystem.components.HairlineDivider
import com.example.core.localization.LocalAppLanguage
import com.example.core.model.Genre
import com.example.core.model.LibrarySortOrder

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LibraryFiltersSheet(
  filteredCount: Int,
  genreFilter: Long?,
  availableGenres: List<Genre>,
  sortOrder: LibrarySortOrder,
  onGenreFilterChange: (Long?) -> Unit,
  onSortOrderChange: (LibrarySortOrder) -> Unit,
  onClearFilters: () -> Unit,
  onDismiss: () -> Unit,
) {
  val language = LocalAppLanguage.current
  val motion = DipeTheme.motion
  val sheetChipUnselectedContainer = MaterialTheme.colorScheme.surfaceContainerLow
  val sortSectionVisibleState =
    remember(motion.reduceMotion) {
      MutableTransitionState(motion.reduceMotion).apply { targetState = true }
    }

  EditorialModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetTestTag = "library_filters_sheet",
    scrollableContent = true,
    footer = { requestDismiss ->
      Column(modifier = Modifier.fillMaxWidth()) {
        HairlineDivider()
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .padding(horizontal = DipeSpacing.lg, vertical = DipeSpacing.md),
          horizontalArrangement = Arrangement.spacedBy(DipeSpacing.compact),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          OutlinedButton(
            onClick = onClearFilters,
            shape = CircleShape,
            border = BorderStroke(1.dp, DipeTheme.colors.controlBorder),
            colors =
              ButtonDefaults.outlinedButtonColors(
                containerColor = Color.Transparent,
                contentColor = DipeTheme.colors.textPrimary,
              ),
            contentPadding = PaddingValues(horizontal = DipeSpacing.lg, vertical = DipeSpacing.compact),
            modifier =
              Modifier.heightIn(min = 48.dp).testTag("library_filters_clear_button"),
          ) {
            Text(
              text = stringResource(R.string.library_filters_clear_short),
              style = DipeTheme.typography.uiLabel,
              maxLines = 1,
            )
          }

          Button(
            onClick = requestDismiss,
            shape = CircleShape,
            colors =
              ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary,
              ),
            contentPadding = PaddingValues(horizontal = DipeSpacing.lg, vertical = DipeSpacing.compact),
            modifier =
              Modifier.weight(1f)
                .heightIn(min = 48.dp)
                .testTag("library_filters_show_button"),
          ) {
            Text(
              text =
                pluralStringResource(
                  R.plurals.library_filters_show_books,
                  if (filteredCount == 1) 1 else 2,
                  filteredCount,
                ),
              style = DipeTheme.typography.uiLabel,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    },
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .padding(horizontal = DipeSpacing.lg)
          .padding(bottom = DipeSpacing.lg),
      verticalArrangement = Arrangement.spacedBy(DipeSpacing.md),
    ) {
      Text(
        text = stringResource(R.string.library_filters_sheet_title),
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
      )

      if (availableGenres.isNotEmpty()) {
        EditorialSectionHeader(title = stringResource(R.string.library_filters_genre_section))
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
          verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
        ) {
          LibraryFilterPill(
            label = stringResource(R.string.library_filters_all_genres),
            selected = genreFilter == null,
            onClick = { onGenreFilterChange(null) },
            unselectedContainerColor = sheetChipUnselectedContainer,
            modifier = Modifier.testTag("library_genre_filter_all"),
          )
          availableGenres.forEach { genre ->
            val selected = genreFilter == genre.id
            LibraryFilterPill(
              label = genre.localizedName(language),
              selected = selected,
              onClick = { onGenreFilterChange(if (selected) null else genre.id) },
              unselectedContainerColor = sheetChipUnselectedContainer,
              modifier = Modifier.testTag("library_genre_filter_${genre.slug}"),
            )
          }
        }
        HairlineDivider()
      }

      AnimatedVisibility(
        visibleState = sortSectionVisibleState,
        enter = libraryContentEnterTransition(motion),
        exit = libraryContentExitTransition(motion),
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.md)) {
          EditorialSectionHeader(title = stringResource(R.string.library_filters_sort_section))
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
          ) {
            LibrarySortOrder.entries.forEach { order ->
              val selected = sortOrder == order
              val label =
                when (order) {
                  LibrarySortOrder.RECENTLY_ADDED -> stringResource(R.string.library_sort_recent)
                  LibrarySortOrder.TITLE_ASC -> stringResource(R.string.library_sort_title)
                  LibrarySortOrder.AUTHOR_ASC -> stringResource(R.string.library_sort_author)
                  LibrarySortOrder.PROGRESS_DESC -> stringResource(R.string.library_sort_progress)
                  LibrarySortOrder.PAGES_DESC -> stringResource(R.string.library_sort_pages)
                  LibrarySortOrder.YEAR_DESC -> stringResource(R.string.library_sort_year)
                }
              LibraryFilterPill(
                label = label,
                selected = selected,
                onClick = { onSortOrderChange(order) },
                leadingIcon = if (selected) Icons.Outlined.Check else null,
                unselectedContainerColor = sheetChipUnselectedContainer,
                modifier = Modifier.testTag("library_sort_option_${order.name.lowercase()}"),
              )
            }
          }
        }
      }
    }
  }
}
