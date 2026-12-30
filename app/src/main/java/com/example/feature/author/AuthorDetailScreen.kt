package com.example.feature.author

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
import com.example.core.designsystem.components.HairlineDivider
import com.example.core.designsystem.components.contributorRoleLabel
import com.example.core.localization.LocalAppLanguage
import com.example.core.model.ContributorWorkSummary
import com.example.feature.library.synopsisFadeStops
import com.example.feature.library.synopsisParagraphStyle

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
  topInsetPadding: Dp = 0.dp,
  modifier: Modifier = Modifier,
) {
  val horizontalPadding = DipeSpacing.horizontalMargin(widthClass)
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
        onNavigateBack = onNavigateBack,
        trailingContent = {
          if (uiState.canRefresh) {
            TextButton(
              onClick = onRefresh,
              modifier = Modifier.testTag("author_detail_refresh"),
            ) {
              Text(
                text = stringResource(R.string.author_refresh),
                style = DipeTheme.typography.uiLabel,
                color = MaterialTheme.colorScheme.secondary,
              )
            }
          }
        },
      )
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
            onOpenWork = onOpenWork,
          )
        }
      }
    }
  }
}

@Composable
private fun AuthorDetailContent(
  presentation: AuthorPresentation,
  works: List<ContributorWorkSummary>,
  widthClass: WindowWidthClass,
  onOpenWork: (Long) -> Unit,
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
  var photoVisible by remember(presentation.photoModel) { mutableStateOf(false) }
  Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
    AuthorPhoto(
      presentation = presentation,
      shape = RoundedCornerShape(8.dp),
      modifier = modifier.aspectRatio(4f / 5f),
      monogramFontSize = 56,
      testTag = "author_detail_portrait",
      onPhotoVisibilityChanged = { photoVisible = it },
    )
    val credit =
      listOfNotNull(
          presentation.photoAttribution,
          presentation.photoLicense?.takeIf {
            !it.contains("not-provided", ignoreCase = true)
          },
          authorSourceLabel(presentation.photoSourceLabel),
        )
        .distinct()
        .joinToString(" · ")
    if (credit.isNotBlank() && photoVisible) {
      Text(
        text = stringResource(R.string.author_photo_credit, credit),
        style = DipeTheme.typography.uiBodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("author_detail_photo_credit"),
      )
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
    authorSourceLabel(presentation.biographySource)?.let { source ->
      Text(
        text = stringResource(R.string.author_source, source),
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
