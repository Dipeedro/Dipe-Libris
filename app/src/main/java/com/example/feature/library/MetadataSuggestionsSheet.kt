package com.example.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.example.core.designsystem.components.EditorialModalBottomSheet
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.LocalDipeTypography
import com.example.core.designsystem.components.EditorialSurfaceCard
import com.example.core.designsystem.components.suggestionFieldLabel
import com.example.core.designsystem.components.suggestionReasonLabel
import com.example.core.model.MetadataSuggestion

@Composable
fun MetadataSuggestionsSheet(
  suggestions: List<MetadataSuggestion>,
  onAccept: (Long) -> Unit,
  onReject: (Long) -> Unit,
  onDismiss: () -> Unit,
  isSaving: Boolean = false,
) {
  EditorialModalBottomSheet(
    onDismissRequest = onDismiss,
    dismissEnabled = !isSaving,
    scrollableContent = false,
  ) { _ ->
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .padding(horizontal = DipeSpacing.lg, vertical = DipeSpacing.sm)
          .testTag("metadata_suggestions_sheet"),
      verticalArrangement = Arrangement.spacedBy(DipeSpacing.md),
    ) {
      Text(
        text = stringResource(R.string.suggestions_sheet_title),
        style = MaterialTheme.typography.headlineLarge,
        color = MaterialTheme.colorScheme.onSurface,
      )

      LazyColumn(
        modifier = Modifier.fillMaxWidth().height(420.dp),
        verticalArrangement = Arrangement.spacedBy(DipeSpacing.md),
        contentPadding = PaddingValues(bottom = DipeSpacing.lg),
      ) {
        items(items = suggestions, key = { it.id }) { suggestion ->
          EditorialSurfaceCard(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            contentPadding = PaddingValues(DipeSpacing.md),
            modifier = Modifier.testTag("suggestion_card_${suggestion.id}"),
          ) {
            val currentDisplayValue =
              if (suggestion.fieldName == "publisherOrNote") {
                publisherDisplayName(suggestion.currentValue)
              } else {
                suggestion.currentValue?.takeIf { it.isNotBlank() }
              }
            val suggestedDisplayValue =
              if (suggestion.fieldName == "publisherOrNote") {
                publisherDisplayName(suggestion.suggestedValue) ?: suggestion.suggestedValue
              } else {
                suggestion.suggestedValue
              }
            Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = suggestionFieldLabel(suggestion.fieldName),
                  style = DipeTheme.typography.uiTitle.copy(fontSize = 15.5.sp, lineHeight = 21.sp),
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Surface(
                  shape = CircleShape,
                  color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                  Text(
                    text = stringResource(R.string.suggestions_source, suggestion.sourceName),
                    style = LocalDipeTypography.current.monoMetadata,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                  )
                }
              }

              Text(
                text = suggestionReasonLabel(suggestion.reason),
                style = DipeTheme.typography.uiBodySmall,
                color = MaterialTheme.colorScheme.secondary,
              )

              Text(
                text =
                  "${stringResource(R.string.suggestions_current_label)}: ${
                    currentDisplayValue ?: stringResource(R.string.suggestions_empty)
                  }",
                style = DipeTheme.typography.uiBodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )

              Text(
                text = "${stringResource(R.string.suggestions_found_label)}: $suggestedDisplayValue",
                style = DipeTheme.typography.uiBody,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
              )

              Spacer(modifier = Modifier.height(DipeSpacing.xs))
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
              ) {
                OutlinedButton(
                  onClick = { onReject(suggestion.id) },
                  shape = CircleShape,
                  modifier = Modifier.testTag("suggestion_reject_${suggestion.id}"),
                ) {
                  Text(
                    text = stringResource(R.string.suggestions_reject),
                    style = DipeTheme.typography.uiLabel,
                  )
                }
                Spacer(modifier = Modifier.width(DipeSpacing.sm))
                Button(
                  onClick = { onAccept(suggestion.id) },
                  shape = CircleShape,
                  colors =
                    ButtonDefaults.buttonColors(
                      containerColor = MaterialTheme.colorScheme.secondary,
                      contentColor = MaterialTheme.colorScheme.onSecondary,
                    ),
                  modifier = Modifier.testTag("suggestion_accept_${suggestion.id}"),
                ) {
                  Text(
                    text = stringResource(R.string.suggestions_accept),
                    style = DipeTheme.typography.uiLabel,
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}
