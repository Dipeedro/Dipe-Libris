package com.example.feature.author

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.LocalDipeTypography

/**
 * Author photograph with an editorial Libron monogram fallback. The local
 * licensed file is preferred (offline); a remote reference is online display
 * only. A missing/corrupt file or a failed remote load falls back to the
 * monogram, never to a broken-image placeholder.
 */
@Composable
fun AuthorPhoto(
  presentation: AuthorPresentation,
  shape: Shape,
  modifier: Modifier = Modifier,
  monogramFontSize: Int = 28,
  testTag: String = "author_photo",
  onPhotoVisibilityChanged: ((Boolean) -> Unit)? = null,
) {
  val context = LocalContext.current
  val model = presentation.photoModel
  val painter =
    model?.let {
      rememberAsyncImagePainter(
        model = ImageRequest.Builder(context).data(it).crossfade(false).build()
      )
    }
  val loaded = painter?.state is AsyncImagePainter.State.Success
  LaunchedEffect(loaded) { onPhotoVisibilityChanged?.invoke(loaded) }
  Box(
    modifier =
      modifier
        .clip(shape)
        .background(MaterialTheme.colorScheme.surfaceContainerLow)
        .testTag(testTag),
    contentAlignment = Alignment.Center,
  ) {
    if (painter != null && loaded) {
      androidx.compose.foundation.Image(
        painter = painter,
        contentDescription = presentation.name,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize().testTag("${testTag}_image"),
      )
    } else {
      Text(
        text = authorMonogram(presentation.name),
        style =
          LocalDipeTypography.current.editorialMasthead.copy(
            fontSize = monogramFontSize.sp,
            lineHeight = (monogramFontSize + 6).sp,
          ),
        color = MaterialTheme.colorScheme.secondary,
        modifier = Modifier.testTag("${testTag}_monogram"),
      )
    }
  }
}

/**
 * Compact author presentation: circular photo/monogram, name with superior
 * hierarchy and one short occupation line when available. The whole block
 * is clickable by local contributor id. The centered variant stacks the
 * photo above centered text for Book Detail; the default horizontal variant
 * is the promoted author search result.
 */
@Composable
fun CompactAuthorBlock(
  presentation: AuthorPresentation,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  photoSize: Dp = 56.dp,
  centered: Boolean = false,
  testTag: String = "compact_author_block",
) {
  if (centered) {
    Column(
      modifier =
        modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .clickable(role = Role.Button, onClick = onClick)
          .padding(vertical = DipeSpacing.xs)
          .testTag(testTag),
      verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      AuthorPhoto(
        presentation = presentation,
        shape = CircleShape,
        modifier = Modifier.size(photoSize),
        monogramFontSize = 20,
        testTag = "${testTag}_photo",
      )
      CompactAuthorTexts(presentation, testTag, centered = true)
    }
  } else {
    Row(
      modifier =
        modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .clickable(role = Role.Button, onClick = onClick)
          .padding(vertical = DipeSpacing.xs)
          .testTag(testTag),
      horizontalArrangement = Arrangement.spacedBy(DipeSpacing.compact),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      AuthorPhoto(
        presentation = presentation,
        shape = CircleShape,
        modifier = Modifier.size(photoSize),
        monogramFontSize = 20,
        testTag = "${testTag}_photo",
      )
      Column(modifier = Modifier.weight(1f)) {
        CompactAuthorTexts(presentation, testTag, centered = false)
      }
    }
  }
}

@Composable
private fun CompactAuthorTexts(
  presentation: AuthorPresentation,
  testTag: String,
  centered: Boolean,
) {
  Column(
    verticalArrangement = Arrangement.spacedBy(2.dp),
    horizontalAlignment =
      if (centered) Alignment.CenterHorizontally else Alignment.Start,
  ) {
    Text(
      text = presentation.name,
      style = DipeTheme.typography.uiTitle.copy(fontSize = 17.sp, lineHeight = 22.sp),
      color = MaterialTheme.colorScheme.onSurface,
      textAlign = if (centered) TextAlign.Center else TextAlign.Start,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.testTag("${testTag}_name"),
    )
    presentation.occupationLine?.let { occupation ->
      Text(
        text = occupation,
        style = DipeTheme.typography.uiBodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = if (centered) TextAlign.Center else TextAlign.Start,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.testTag("${testTag}_occupation"),
      )
    }
  }
}
