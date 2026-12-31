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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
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
 * Author photograph with an editorial Libron monogram fallback.
 *
 * Marco 5B.1: eligible references are attempted in deterministic order.
 * A local file is tried before its own remote reference, then the next
 * photograph. Each attempt advances at most once, so there is no retry
 * loop; failure never deletes the persisted reference. The displayed
 * option is reported so credit always matches the image actually shown.
 */
@Composable
fun AuthorPhoto(
  presentation: AuthorPresentation,
  shape: Shape,
  modifier: Modifier = Modifier,
  monogramFontSize: Int = 28,
  testTag: String = "author_photo",
  onPhotoVisibilityChanged: ((Boolean) -> Unit)? = null,
  onDisplayedPhotoChanged: ((AuthorPhotoOption?) -> Unit)? = null,
) {
  val context = LocalContext.current
  val options = presentation.photos
  val optionsKey =
    options.joinToString("|") { "${it.stableId}:${it.model}" }
  var attemptIndex by remember(optionsKey) { mutableIntStateOf(0) }
  val option = options.getOrNull(attemptIndex)
  val painter =
    option?.let {
      rememberAsyncImagePainter(
        model =
          ImageRequest.Builder(context)
            .data(it.model)
            // The painter is only attached after success, so it cannot
            // learn its draw size from the Image. Give Coil an explicit
            // bounded portrait target instead of leaving the request
            // waiting for a size that would never arrive.
            .size(800, 1000)
            .crossfade(false)
            .build()
      )
    }
  val loaded = painter?.state is AsyncImagePainter.State.Success
  val failed = painter?.state is AsyncImagePainter.State.Error
  LaunchedEffect(optionsKey, attemptIndex, loaded, failed) {
    if (loaded) {
      onPhotoVisibilityChanged?.invoke(true)
      onDisplayedPhotoChanged?.invoke(option)
    } else {
      onPhotoVisibilityChanged?.invoke(false)
      onDisplayedPhotoChanged?.invoke(null)
      if (failed && attemptIndex < options.lastIndex) {
        attemptIndex++
      }
    }
  }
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
 * Discreet credit for the photograph actually displayed. When a license
 * URL is known, the license portion opens it; the rest stays plain text.
 */
@Composable
fun AuthorPhotoCredit(
  option: AuthorPhotoOption?,
  modifier: Modifier = Modifier,
  testTag: String = "author_photo_credit",
  centered: Boolean = false,
) {
  val credit = option?.creditText?.takeIf { it.isNotBlank() } ?: return
  val license = option.license?.takeIf {
    !it.contains("not-provided", ignoreCase = true)
  }
  val licenseUrl = option.licenseUrl?.takeIf { it.startsWith("https://") }
  val style =
    DipeTheme.typography.uiBodySmall.copy(
      fontSize = 11.sp,
      lineHeight = 15.sp,
      textAlign = if (centered) TextAlign.Center else TextAlign.Start,
    )
  val color = MaterialTheme.colorScheme.onSurfaceVariant
  if (license == null || licenseUrl == null || !credit.contains(license)) {
    Text(
      text = credit,
      style = style,
      color = color,
      textAlign = if (centered) TextAlign.Center else TextAlign.Start,
      modifier = modifier.testTag(testTag),
    )
    return
  }
  val annotated =
    buildAnnotatedString {
      val licenseStart = credit.indexOf(license)
      append(credit.substring(0, licenseStart))
      withLink(
        LinkAnnotation.Url(
          url = licenseUrl,
          styles =
            TextLinkStyles(
              style =
                SpanStyle(
                  color = color,
                  textDecoration = TextDecoration.Underline,
                )
            ),
        )
      ) {
        append(license)
      }
      append(credit.substring(licenseStart + license.length))
    }
  Text(
    text = annotated,
    style = style,
    color = color,
    textAlign = if (centered) TextAlign.Center else TextAlign.Start,
    modifier = modifier.testTag(testTag),
  )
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
  var displayedPhoto by remember(presentation.photos) {
    mutableStateOf<AuthorPhotoOption?>(null)
  }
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
        onDisplayedPhotoChanged = { displayedPhoto = it },
      )
      CompactAuthorTexts(presentation, testTag, centered = true)
      AuthorPhotoCredit(
        option = displayedPhoto,
        testTag = "${testTag}_photo_credit",
        centered = true,
      )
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
        onDisplayedPhotoChanged = { displayedPhoto = it },
      )
      Column(modifier = Modifier.weight(1f)) {
        CompactAuthorTexts(presentation, testTag, centered = false)
        AuthorPhotoCredit(
          option = displayedPhoto,
          testTag = "${testTag}_photo_credit",
        )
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
