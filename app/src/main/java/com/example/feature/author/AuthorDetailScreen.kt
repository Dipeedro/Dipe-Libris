package com.example.feature.author

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.LocalDipeTypography
import com.example.core.designsystem.WindowWidthClass
import com.example.core.designsystem.components.BookCoverArtwork
import com.example.core.designsystem.components.EditorialSectionHeader
import com.example.core.designsystem.components.EditorialSubscreenTopBar
import com.example.core.bibliographic.network.ExternalAuthorCandidate
import com.example.core.data.repository.IdentityAssociationOutcome
import com.example.core.data.repository.LocalAuthorCandidate
import com.example.core.designsystem.components.EditorialModalBottomSheet
import com.example.core.designsystem.components.HairlineDivider
import com.example.core.designsystem.components.contributorRoleLabel
import com.example.core.localization.LocalAppLanguage
import com.example.core.model.ContributorWorkSummary
import com.example.feature.library.synopsisFadeStops
import com.example.feature.library.synopsisParagraphStyle
import java.util.Locale

private const val BIO_COLLAPSE_THRESHOLD_CHARS = 900
private const val BIO_COLLAPSED_MAX_LINES = 9
private const val BIO_FADE_LINES = 2

@Composable
fun AuthorDetailScreen(
  uiState: AuthorDetailUiState,
  widthClass: WindowWidthClass,
  onNavigateBack: () -> Unit,
  onOpenWork: (Long) -> Unit,
  onRefresh: () -> Unit = {},
  onIdentify: () -> Unit = {},
  onCloseIdentify: () -> Unit = {},
  onSelectLocalCandidate: (LocalAuthorCandidate) -> Unit = {},
  onSelectExternalCandidate: (ExternalAuthorCandidate) -> Unit = {},
  onCancelPendingConfirmation: () -> Unit = {},
  onConfirmPending: () -> Unit = {},
  onUnassociate: () -> Unit = {},
  onRetryOperation: () -> Unit = {},
  onDismissOperationError: () -> Unit = {},
  onDismissRefreshFeedback: () -> Unit = {},
  onDismissAutoIdentifyFeedback: () -> Unit = {},
  topInsetPadding: Dp = 0.dp,
  modifier: Modifier = Modifier,
) {
  val horizontalPadding = DipeSpacing.horizontalMargin(widthClass)
  // Marco 5A.3: while an identity write runs (association, confirmation,
  // unassociation or retry, with or without the sheet), navigation away
  // is refused so the result can never be orphaned. The write itself is
  // also non-cancellable in the ViewModel as a second barrier.
  val operationInFlight = uiState.isIdentityOperationInFlight
  BackHandler(enabled = operationInFlight) {}
  val guardedNavigateBack: () -> Unit = {
    if (!operationInFlight) onNavigateBack()
  }
  val guardedOpenWork: (Long) -> Unit = { workId ->
    if (!operationInFlight) onOpenWork(workId)
  }
  Box(
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier =
        Modifier.widthIn(max = 820.dp)
          .fillMaxSize()
          .padding(horizontal = horizontalPadding)
          .padding(top = topInsetPadding + DipeSpacing.md)
          .testTag("author_detail_screen")
    ) {
      EditorialSubscreenTopBar(
        title = null,
        backButtonTag = "author_detail_back_button",
        onNavigateBack = guardedNavigateBack,
        trailingContent = {
          if (uiState.canIdentify) {
            TextButton(
              onClick = onIdentify,
              enabled =
                !uiState.identify.isOperationInFlight && !uiState.identify.isOpen,
              modifier = Modifier.testTag("author_detail_identify"),
            ) {
              Text(
                text = stringResource(R.string.author_identify),
                style = DipeTheme.typography.uiLabel,
                color = MaterialTheme.colorScheme.secondary,
              )
            }
          }
          if (uiState.isRefreshVisible) {
            // Marco 5B.2: while refreshing, the action stays visible but
            // disabled and says so, instead of disappearing.
            TextButton(
              onClick = onRefresh,
              enabled = uiState.canRefresh,
              modifier = Modifier.testTag("author_detail_refresh"),
            ) {
              Text(
                text =
                  stringResource(
                    if (uiState.isRefreshing) R.string.author_refreshing
                    else R.string.author_refresh
                  ),
                style = DipeTheme.typography.uiLabel,
                color = MaterialTheme.colorScheme.secondary,
              )
            }
          }
        },
      )
      uiState.operationError?.let { operationError ->
        // Marco 5A.2: write failures live on the profile, outside the
        // sheet, in the existing editorial pattern. Retry revalidates in
        // the domain; dismissing never repeats the write.
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .padding(vertical = DipeSpacing.sm)
              .testTag("author_operation_error"),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text =
              stringResource(
                when (operationError.kind) {
                  AuthorOperationErrorKind.CONFLICT ->
                    R.string.author_operation_conflict
                  AuthorOperationErrorKind.FAILED ->
                    R.string.author_operation_failed
                  AuthorOperationErrorKind.INVALID ->
                    R.string.author_operation_invalid
                }
              ),
            style = DipeTheme.typography.uiBodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f),
          )
          if (operationError.canRetry) {
            TextButton(
              onClick = onRetryOperation,
              enabled = !uiState.identify.isOperationInFlight,
              modifier = Modifier.testTag("author_operation_retry"),
            ) {
              Text(
                text = stringResource(R.string.author_operation_retry),
                style = DipeTheme.typography.uiLabel,
                color = MaterialTheme.colorScheme.secondary,
              )
            }
          }
          TextButton(
            onClick = onDismissOperationError,
            enabled = !uiState.identify.isOperationInFlight,
            modifier = Modifier.testTag("author_operation_dismiss"),
          ) {
            Text(
              text = stringResource(R.string.author_operation_dismiss),
              style = DipeTheme.typography.uiLabel,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        HairlineDivider()
      }
      if (!uiState.identify.isOpen) {
        uiState.identify.autoSelectedName?.let { selectedName ->
          Row(
            modifier =
              Modifier.fillMaxWidth()
                .padding(vertical = DipeSpacing.sm)
                .testTag("author_auto_identify_feedback"),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = stringResource(R.string.author_auto_identify_done, selectedName),
              style = DipeTheme.typography.uiBodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.weight(1f),
            )
            TextButton(
              onClick = onDismissAutoIdentifyFeedback,
              modifier = Modifier.testTag("author_auto_identify_feedback_dismiss"),
            ) {
              Text(
                text = stringResource(R.string.author_operation_dismiss),
                style = DipeTheme.typography.uiLabel,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
          HairlineDivider()
        }
      }
      uiState.refreshFeedback?.let { feedback ->
        // Marco 5B.2: manual-refresh outcome as one discreet editorial
        // line, same pattern as the operation error above. No dialog,
        // card or notification; dismissing only hides the line.
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .padding(vertical = DipeSpacing.sm)
              .testTag("author_refresh_feedback"),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text =
              stringResource(
                when (feedback) {
                  AuthorRefreshFeedback.UPDATED -> R.string.author_refresh_updated
                  AuthorRefreshFeedback.UNCHANGED ->
                    R.string.author_refresh_unchanged
                  AuthorRefreshFeedback.PARTIAL -> R.string.author_refresh_partial
                  AuthorRefreshFeedback.NO_DATA -> R.string.author_refresh_no_data
                  AuthorRefreshFeedback.FAILED -> R.string.author_refresh_failed
                }
              ),
            style = DipeTheme.typography.uiBodySmall,
            color =
              if (feedback == AuthorRefreshFeedback.FAILED) {
                MaterialTheme.colorScheme.error
              } else {
                MaterialTheme.colorScheme.onSurfaceVariant
              },
            modifier = Modifier.weight(1f),
          )
          TextButton(
            onClick = onDismissRefreshFeedback,
            modifier = Modifier.testTag("author_refresh_feedback_dismiss"),
          ) {
            Text(
              text = stringResource(R.string.author_operation_dismiss),
              style = DipeTheme.typography.uiLabel,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        HairlineDivider()
      }
      if (operationInFlight && !uiState.identify.isOpen) {
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .padding(vertical = DipeSpacing.sm)
              .testTag("author_operation_in_progress"),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(DipeSpacing.md),
        ) {
          LinearProgressIndicator(modifier = Modifier.weight(1f))
          Text(
            text = stringResource(R.string.author_operation_in_progress),
            style = DipeTheme.typography.uiBodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        HairlineDivider()
      }
      when {
        uiState.isLoading -> {
          Box(
            modifier = Modifier.fillMaxSize().testTag("author_detail_loading"),
            contentAlignment = Alignment.Center,
          ) {
            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(DipeSpacing.md),
            ) {
              CircularProgressIndicator(strokeWidth = 2.dp)
              Text(
                text = stringResource(R.string.author_loading),
                style = DipeTheme.typography.uiBody,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
        uiState.presentation == null -> {
          Box(
            modifier = Modifier.fillMaxSize().testTag("author_detail_not_found"),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = stringResource(R.string.author_not_found),
              style = DipeTheme.typography.uiBody,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        else -> {
          AuthorDetailContent(
            presentation = uiState.presentation,
            works = uiState.works,
            widthClass = widthClass,
            onOpenWork = guardedOpenWork,
            isAlias = uiState.isAlias,
            unassociateEnabled = !uiState.identify.isOperationInFlight,
            onUnassociate = onUnassociate,
          )
        }
      }
    }
    if (uiState.identify.isOpen) {
      AuthorIdentifySheet(
        uiState = uiState,
        onClose = onCloseIdentify,
        onSelectLocalCandidate = onSelectLocalCandidate,
        onSelectExternalCandidate = onSelectExternalCandidate,
        onCancelPendingConfirmation = onCancelPendingConfirmation,
        onConfirmPending = onConfirmPending,
      )
    }
  }
}

@Composable
private fun AuthorDetailContent(
  presentation: AuthorPresentation,
  works: List<ContributorWorkSummary>,
  widthClass: WindowWidthClass,
  onOpenWork: (Long) -> Unit,
  isAlias: Boolean = false,
  unassociateEnabled: Boolean = true,
  onUnassociate: () -> Unit = {},
  onRetryOperation: () -> Unit = {},
  onDismissOperationError: () -> Unit = {},
) {
  val expanded = widthClass == WindowWidthClass.EXPANDED
  LazyColumn(
    modifier = Modifier.fillMaxSize().testTag("author_detail_lazy_column"),
    contentPadding = PaddingValues(bottom = DipeSpacing.xxl),
    verticalArrangement = Arrangement.spacedBy(DipeSpacing.lg),
  ) {
    item(key = "author_identity", contentType = "author_identity") {
      if (expanded) {
        Row(
          modifier = Modifier.fillMaxWidth().testTag("author_detail_tablet_layout"),
          horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xxl),
          verticalAlignment = Alignment.Top,
        ) {
          AuthorPortrait(
            presentation = presentation,
            modifier = Modifier.width(260.dp),
          )
          Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(DipeSpacing.md),
          ) {
            AuthorIdentityText(presentation)
            AuthorBiography(presentation)
          }
        }
      } else {
        Column(
          modifier = Modifier.fillMaxWidth().testTag("author_detail_phone_layout"),
          verticalArrangement = Arrangement.spacedBy(DipeSpacing.md),
        ) {
          AuthorPortrait(
            presentation = presentation,
            modifier = Modifier.width(200.dp),
          )
          AuthorIdentityText(presentation)
          AuthorBiography(presentation)
        }
      }
    }

    if (isAlias) {
      item(key = "author_unassociate", contentType = "author_unassociate") {
        TextButton(
          onClick = onUnassociate,
          enabled = unassociateEnabled,
          modifier = Modifier.testTag("author_detail_unassociate"),
        ) {
          Text(
            text = stringResource(R.string.author_unassociate),
            style = DipeTheme.typography.uiLabel,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    if (works.isNotEmpty()) {
      item(key = "author_works_header", contentType = "section_header") {
        EditorialSectionHeader(
          title = stringResource(R.string.author_in_your_library),
          modifier = Modifier.testTag("author_detail_works_header"),
        )
      }
      val columns = if (expanded) 2 else 1
      val rows = works.chunked(columns)
      items(rows.size, key = { "author_work_row_$it" }) { rowIndex ->
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(DipeSpacing.lg),
        ) {
          rows[rowIndex].forEach { work ->
            AuthorWorkRow(
              work = work,
              onClick = { onOpenWork(work.workId) },
              modifier = Modifier.weight(1f),
            )
          }
          if (rows[rowIndex].size < columns) {
            Spacer(modifier = Modifier.weight(1f))
          }
        }
      }
    }
  }
}

@Composable
private fun AuthorPortrait(
  presentation: AuthorPresentation,
  modifier: Modifier = Modifier,
) {
  // Reset only when photograph identities change, never on a
  // metadata-only update of the photograph already displayed.
  val photoIdentityKey = presentation.photos.joinToString("|") { it.stableId }
  var displayedPhoto by
    remember(presentation.contributorId, photoIdentityKey) {
      mutableStateOf<AuthorPhotoOption?>(null)
    }
  var photoExhausted by
    remember(presentation.contributorId, photoIdentityKey) {
      mutableStateOf(presentation.photos.isEmpty())
    }
  Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
    AuthorPhoto(
      presentation = presentation,
      shape = RoundedCornerShape(8.dp),
      modifier = modifier.aspectRatio(4f / 5f),
      monogramFontSize = 56,
      testTag = "author_detail_portrait",
      onDisplayedPhotoChanged = { displayedPhoto = it },
      usePaintingFallback = true,
      onPhotoExhaustedChanged = { photoExhausted = it },
    )
    // Marco 5B.3 P1: reserve the credit line height whenever an eligible
    // photograph carries an expected credit, so its appearance never
    // shifts the content below. Prefix and credit stay invisible (and out
    // of semantics) until the photograph is effectively displayed.
    val reservedCredits =
      if (photoExhausted) emptyList() else presentation.reservedCreditOptions()
    if (reservedCredits.isNotEmpty()) {
      val creditVisible = displayedPhoto?.creditText?.isNotBlank() == true
      Row(
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
        verticalAlignment = Alignment.Top,
      ) {
        Text(
          text = stringResource(R.string.author_photo_credit_prefix),
          style = DipeTheme.typography.uiBodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier =
            if (creditVisible) Modifier
            else Modifier.alpha(0f).clearAndSetSemantics {},
        )
        AuthorPhotoCredit(
          option = displayedPhoto,
          modifier = Modifier.weight(1f, fill = false),
          testTag = "author_detail_photo_credit",
          reservedOptions = reservedCredits,
        )
      }
    }
  }
}

@Composable
private fun AuthorIdentityText(presentation: AuthorPresentation) {
  Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
    Text(
      text = presentation.name,
      style = LocalDipeTypography.current.editorialMasthead,
      color = MaterialTheme.colorScheme.onBackground,
      modifier = Modifier.testTag("author_detail_name"),
    )
    if (presentation.localNameVariants.isNotEmpty()) {
      Text(
        text =
          stringResource(
            R.string.author_also_as,
            presentation.localNameVariants.joinToString(" · "),
          ),
        style = DipeTheme.typography.uiBodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("author_detail_name_variants"),
      )
    }
    val contextLine =
      listOfNotNull(presentation.datesLine, presentation.nationality)
        .joinToString(" · ")
    if (contextLine.isNotBlank()) {
      Text(
        text = contextLine,
        style = DipeTheme.typography.uiBody,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("author_detail_context"),
      )
    }
    presentation.occupationLine?.let { occupation ->
      Text(
        text = occupation,
        style = DipeTheme.typography.uiBody,
        color = MaterialTheme.colorScheme.secondary,
        modifier = Modifier.testTag("author_detail_occupation"),
      )
    }
  }
}

@Composable
private fun AuthorBiography(presentation: AuthorPresentation) {
  val biography = presentation.biography ?: return
  var expanded by remember(biography) { mutableStateOf(false) }
  val collapsible = biography.length > BIO_COLLAPSE_THRESHOLD_CHARS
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
    modifier = Modifier.widthIn(max = 640.dp).testTag("author_detail_biography"),
    verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
  ) {
    HairlineDivider()
    if (collapsible && !expanded) {
      Box(
        modifier =
          Modifier.fillMaxWidth()
            .height(lineHeight * BIO_COLLAPSED_MAX_LINES)
            .clip(androidx.compose.ui.graphics.RectangleShape)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
              drawContent()
              drawRect(
                brush =
                  Brush.verticalGradient(
                    colorStops = synopsisFadeStops(),
                    startY =
                      size.height *
                        (1f - BIO_FADE_LINES.toFloat() / BIO_COLLAPSED_MAX_LINES),
                    endY = size.height,
                  ),
                blendMode = BlendMode.DstIn,
              )
            }
            .testTag("author_detail_biography_fade")
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm)) {
          biography.split("\n\n").forEach { paragraph ->
            Text(
              text = paragraph,
              style = paragraphStyle,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
        }
      }
      TextButton(
        onClick = { expanded = true },
        modifier = Modifier.testTag("author_detail_biography_toggle"),
      ) {
        Text(
          text = stringResource(R.string.detail_synopsis_expand) + " ↓",
          style = DipeTheme.typography.uiLabel,
          color = MaterialTheme.colorScheme.secondary,
        )
      }
    } else {
      biography.split("\n\n").forEach { paragraph ->
        Text(
          text = paragraph,
          style = paragraphStyle,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
      if (collapsible) {
        TextButton(
          onClick = { expanded = false },
          modifier = Modifier.testTag("author_detail_biography_toggle"),
        ) {
          Text(
            text = stringResource(R.string.detail_synopsis_collapse) + " ↑",
            style = DipeTheme.typography.uiLabel,
            color = MaterialTheme.colorScheme.secondary,
          )
        }
      }
    }
    // Marco 5B.2: provenance line shows the biography language next to
    // its source whenever the language is actually known; an unknown
    // language is never guessed from the source.
    val biographySource = authorSourceLabel(presentation.biographySource)
    val biographyLanguage =
      biographyLanguageDisplayName(
        presentation.biographyLanguage,
        LocalAppLanguage.current.toLocale(),
      )
    val provenance =
      when {
        biographySource != null && biographyLanguage != null ->
          stringResource(
            R.string.author_biography_source_language,
            biographySource,
            biographyLanguage,
          )
        biographySource != null ->
          stringResource(R.string.author_source, biographySource)
        biographyLanguage != null ->
          stringResource(R.string.author_biography_language, biographyLanguage)
        else -> null
      }
    provenance?.let { text ->
      Text(
        text = text,
        style = DipeTheme.typography.uiBodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("author_detail_biography_source"),
      )
    }
  }
}

@Composable
private fun AuthorWorkRow(
  work: ContributorWorkSummary,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier =
      modifier
        .clickable(role = Role.Button, onClick = onClick)
        .padding(vertical = DipeSpacing.xs)
        .testTag("author_detail_work_${work.workId}"),
    horizontalArrangement = Arrangement.spacedBy(DipeSpacing.compact),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    BookCoverArtwork(
      title = work.title,
      author = work.author,
      coverUri = work.coverUri,
      compact = true,
      elevated = false,
      shadowElevation = 0.dp,
      widthHintDp = 52.dp,
      modifier = Modifier.size(width = 52.dp, height = 78.dp),
    )
    Column(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
        text = work.title,
        style = DipeTheme.typography.bookListTitle,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      val roleLabels = work.roles.map { role -> contributorRoleLabel(role) }
      val roles = roleLabels.joinToString(" · ")
      val meta =
        listOfNotNull(
            roles.takeIf { it.isNotBlank() },
            work.publicationYear?.toString(),
          )
          .joinToString(" · ")
      if (meta.isNotBlank()) {
        Text(
          text = meta,
          style = DipeTheme.typography.uiBodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

/**
 * Marco 5A assisted identification. Two separate decisions are presented:
 * declaring another local record the same person, and confirming an
 * external identity. Searching by name only locates candidates; selecting
 * one asks for explicit confirmation, and cancelling writes nothing.
 */
@Composable
private fun AuthorIdentifySheet(
  uiState: AuthorDetailUiState,
  onClose: () -> Unit,
  onSelectLocalCandidate: (LocalAuthorCandidate) -> Unit,
  onSelectExternalCandidate: (ExternalAuthorCandidate) -> Unit,
  onCancelPendingConfirmation: () -> Unit,
  onConfirmPending: () -> Unit,
) {
  val identify = uiState.identify
  EditorialModalBottomSheet(
    onDismissRequest = onClose,
    sheetTestTag = "author_identify_sheet",
    // Marco 5A.3: back and scrim stay routed to the sheet at all times;
    // dismissEnabled is the single lock. While a confirmed write runs no
    // dismissal path may animate the sheet away or fall through to
    // navigation; success closes it, failure surfaces on the profile.
    dismissOnBackPress = true,
    dismissOnScrimClick = true,
    dismissEnabled = !identify.isOperationInFlight,
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = DipeSpacing.lg),
      verticalArrangement = Arrangement.spacedBy(DipeSpacing.md),
    ) {
      Text(
        text =
          stringResource(
            R.string.author_identify_title,
            uiState.presentation?.name.orEmpty(),
          ),
        style = DipeTheme.typography.uiTitle,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.testTag("author_identify_title"),
      )
      Text(
        text =
          stringResource(
            R.string.author_identify_local_record,
            uiState.canonicalContributorId,
          ) +
            " · " +
            uiState.works.joinToString(", ") { it.title },
        style = DipeTheme.typography.uiBodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = stringResource(R.string.author_identify_note),
        style = DipeTheme.typography.uiBodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      when {
        identify.isSearching ->
          Text(
            text = stringResource(R.string.author_identify_searching),
            style = DipeTheme.typography.uiBody,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("author_identify_searching"),
          )
        identify.searchFailed &&
          identify.localCandidates.isEmpty() && identify.externalCandidates.isEmpty() ->
          Text(
            text = stringResource(R.string.author_identify_search_error),
            style = DipeTheme.typography.uiBody,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("author_identify_search_error"),
          )
        identify.localCandidates.isEmpty() && identify.externalCandidates.isEmpty() ->
          Text(
            text = stringResource(R.string.author_identify_no_candidates),
            style = DipeTheme.typography.uiBody,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("author_identify_empty"),
          )
      }
      if (
        identify.searchFailed &&
          (identify.localCandidates.isNotEmpty() || identify.externalCandidates.isNotEmpty())
      ) {
        Text(
          text = stringResource(R.string.author_identify_search_error),
          style = DipeTheme.typography.uiBody,
          color = MaterialTheme.colorScheme.error,
          modifier = Modifier.testTag("author_identify_search_error"),
        )
      }
      if (identify.localCandidates.isNotEmpty()) {
        EditorialSectionHeader(
          title = stringResource(R.string.author_identify_same_person_local)
        )
        identify.localCandidates.forEach { candidate ->
          IdentifyCandidateRow(
            title = candidate.canonical.name,
            detail =
              listOfNotNull(
                  stringResource(
                    R.string.author_identify_local_record,
                    candidate.canonical.id,
                  ),
                  candidate.canonical.identityResolutionState,
                  candidate.workTitles.joinToString(", ").takeIf { it.isNotBlank() },
                )
                .joinToString(" · "),
            testTag = "author_identify_local_${candidate.canonical.id}",
            onClick = { onSelectLocalCandidate(candidate) },
          )
        }
      }
      if (identify.externalCandidates.isNotEmpty()) {
        EditorialSectionHeader(
          title = stringResource(R.string.author_identify_external)
        )
        identify.externalCandidates.forEach { candidate ->
          IdentifyCandidateRow(
            title = candidate.name,
            detail =
              listOfNotNull(
                  candidate.openLibraryOlid?.let { "OLID $it" },
                  candidate.wikidataQid?.let { "QID $it" },
                  listOfNotNull(candidate.birthDateText, candidate.deathDateText)
                    .joinToString(" – ")
                    .takeIf { it.isNotBlank() },
                  OccupationGenderFormatter.formatAll(
                      candidate.occupations,
                      candidate.grammaticalGender,
                    )
                    .joinToString(", ")
                    .takeIf { it.isNotBlank() },
                  candidate.evidence,
                  candidate.sources.joinToString(" + ") {
                    authorSourceLabel(it) ?: it
                  },
                  candidate.existingOwnerId?.let { ownerId ->
                    stringResource(
                      R.string.author_identify_owned_by,
                      ownerId,
                      candidate.existingOwnerName.orEmpty(),
                    )
                  },
                  if (candidate.existingOwnerConflict) {
                    stringResource(R.string.author_identify_owner_conflict)
                  } else {
                    null
                  },
                )
                .joinToString(" · "),
            testTag =
              "author_identify_external_" +
                (candidate.openLibraryOlid ?: candidate.wikidataQid ?: candidate.name),
            onClick = { onSelectExternalCandidate(candidate) },
          )
        }
      }
      if (
        identify.lastOutcome != null &&
          identify.lastOutcome != IdentityAssociationOutcome.ASSOCIATED &&
          identify.lastOutcome != IdentityAssociationOutcome.CONFIRMED
      ) {
        Text(
          text = stringResource(R.string.author_identify_conflict),
          style = DipeTheme.typography.uiBody,
          color = MaterialTheme.colorScheme.error,
          modifier = Modifier.testTag("author_identify_conflict"),
        )
      }
      Spacer(modifier = Modifier.height(DipeSpacing.lg))
    }
  }

  val pendingText =
    when {
      identify.pendingLocal != null ->
        stringResource(R.string.author_identify_confirm_local) +
          "\n" +
          identify.pendingLocal.canonical.name +
          " · " +
          identify.pendingLocal.workTitles.joinToString(", ")
      identify.pendingOwnerAssociation != null ->
        stringResource(R.string.author_identify_confirm_local) +
          "\n" +
          (identify.pendingOwnerAssociation.existingOwnerName ?: "") +
          " (#" +
          identify.pendingOwnerAssociation.existingOwnerId +
          ")"
      identify.pendingExternal != null ->
        stringResource(R.string.author_identify_confirm_external) +
          "\n" +
          identify.pendingExternal.name +
          " · " +
          listOfNotNull(
              identify.pendingExternal.openLibraryOlid,
              identify.pendingExternal.wikidataQid,
            )
            .joinToString(" · ")
      else -> null
    }
  if (pendingText != null) {
    androidx.compose.material3.AlertDialog(
      onDismissRequest = onCancelPendingConfirmation,
      properties =
        androidx.compose.ui.window.DialogProperties(
          dismissOnBackPress = !identify.isOperationInFlight,
          dismissOnClickOutside = !identify.isOperationInFlight,
        ),
      text = { Text(pendingText) },
      confirmButton = {
        TextButton(
          onClick = onConfirmPending,
          enabled = !identify.isOperationInFlight,
          modifier = Modifier.testTag("author_identify_confirm"),
        ) {
          Text(stringResource(R.string.author_identify_confirm))
        }
      },
      dismissButton = {
        TextButton(
          onClick = onCancelPendingConfirmation,
          enabled = !identify.isOperationInFlight,
          modifier = Modifier.testTag("author_identify_cancel"),
        ) {
          Text(stringResource(R.string.author_identify_cancel))
        }
      },
      modifier = Modifier.testTag("author_identify_confirmation"),
    )
  }
}

@Composable
private fun IdentifyCandidateRow(
  title: String,
  detail: String,
  testTag: String,
  onClick: () -> Unit,
) {
  Column(
    modifier =
      Modifier.fillMaxWidth()
        .clickable(role = Role.Button, onClick = onClick)
        .padding(vertical = DipeSpacing.sm)
        .testTag(testTag),
    verticalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    Text(
      text = title,
      style = DipeTheme.typography.bookListTitle,
      color = MaterialTheme.colorScheme.onSurface,
    )
    if (detail.isNotBlank()) {
      Text(
        text = detail,
        style = DipeTheme.typography.uiBodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    HairlineDivider()
  }
}

/**
 * Marco 5B.2: localized display name for a stored biography language tag
 * (for example "pt-br", "pt", "en"), or null when the tag is absent or
 * not a plausible language tag. Nothing is inferred: an unrecognized but
 * well-formed tag is shown as itself rather than dressed up as a guess.
 */
internal fun biographyLanguageDisplayName(
  languageTag: String?,
  displayLocale: Locale,
): String? {
  val tag = languageTag?.trim()?.takeIf { it.isNotEmpty() } ?: return null
  val locale = Locale.forLanguageTag(tag)
  val language = locale.language
  if (language.length !in 2..3 || !language.all { it.isLetter() }) return null
  return locale.getDisplayName(displayLocale).takeIf { it.isNotBlank() }
    ?: language
}
