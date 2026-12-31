package com.example.feature.author

import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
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
import java.util.concurrent.ConcurrentHashMap

/**
 * Marco 5B.3 P1: photographs already displayed in this process. Moving
 * between Author Detail and Book Detail must not replay the monogram fade
 * for an image that is already loaded and available; only the first real
 * display of a given attempt fades in. Process restart clears this, which
 * is bounded and harmless.
 */
internal object AuthorPhotoDisplayMemory {
  private val displayed = ConcurrentHashMap.newKeySet<String>()

  fun wasDisplayed(key: String): Boolean = key in displayed

  fun markDisplayed(key: String) {
    displayed += key
  }

  fun clear() {
    displayed.clear()
  }
}

/**
 * Author photograph with an editorial Libron monogram fallback.
 *
 * Marco 5B.1: eligible references are attempted in deterministic order.
 * A local file is tried before its own remote reference, then the next
 * photograph. Each attempt advances at most once, so there is no retry
 * loop; failure never deletes the persisted reference. The displayed
 * option is reported so credit always matches the image actually shown.
 *
 * Marco 5B.3 P1.1: visual identity is contributor + stable reference,
 * never the remote URL or local path. When materialization replaces the
 * remote model of the same photograph with its local file (or the
 * reverse), the already displayed painter is retained while the new model
 * loads, so there is no monogram flash and no repeated fade. A genuinely
 * different reference still gets the short fade from the monogram.
 */
private data class RetainedAuthorPhoto(
  val identity: String,
  val option: AuthorPhotoOption,
  val painter: AsyncImagePainter,
)

@Composable
fun AuthorPhoto(
  presentation: AuthorPresentation,
  shape: Shape,
  modifier: Modifier = Modifier,
  monogramFontSize: Int = 28,
  testTag: String = "author_photo",
  onPhotoVisibilityChanged: ((Boolean) -> Unit)? = null,
  onDisplayedPhotoChanged: ((AuthorPhotoOption?) -> Unit)? = null,
  usePaintingFallback: Boolean = false,
  onPhotoExhaustedChanged: ((Boolean) -> Unit)? = null,
) {
  val context = LocalContext.current
  val options = presentation.photos
  val optionsKey =
    options.joinToString("|") { "${it.stableId}:${it.model}" }
  var attemptIndex by remember(optionsKey) { mutableIntStateOf(0) }
  val option = options.getOrNull(attemptIndex)
  val identity = option?.let { "${presentation.contributorId}:${it.stableId}" }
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
  var retained by
    remember(presentation.contributorId) {
      mutableStateOf<RetainedAuthorPhoto?>(null)
    }
  val retainedForCurrent = retained?.takeIf { it.identity == identity }
  val nextIdentity =
    options.getOrNull(attemptIndex + 1)?.let {
      "${presentation.contributorId}:${it.stableId}"
    }
  // Retain the same photograph while its replacement model loads, and
  // while a failed local attempt advances to the remote model of that
  // same reference. A final failure with no same-reference fallback
  // returns honestly to the monogram instead of showing a stale image.
  val showRetained =
    retainedForCurrent != null &&
      (!failed || nextIdentity == identity)
  // Marco 5B.3 P1: short fade from the monogram, only on the first real
  // display of this photograph in the process. The monogram stays composed
  // underneath until the fade completes, so there is no pop, no partially
  // loaded image and no layout change. Reduce-motion snaps via the theme
  // motion config.
  val alreadyDisplayed =
    remember(identity, option?.model) {
      identity != null && AuthorPhotoDisplayMemory.wasDisplayed(identity)
    }
  val fadeAlpha by
    animateFloatAsState(
      targetValue = if (loaded) 1f else 0f,
      animationSpec = DipeTheme.motion.standardTween(180),
      label = "author_photo_fade",
    )
  val photoAlpha = if (alreadyDisplayed && loaded) 1f else fadeAlpha
  val exhausted =
    options.isEmpty() ||
      (failed && attemptIndex >= options.lastIndex && !showRetained)
  LaunchedEffect(
    optionsKey,
    attemptIndex,
    loaded,
    failed,
    option,
    retained?.identity,
    exhausted,
  ) {
    onPhotoExhaustedChanged?.invoke(exhausted)
    if (loaded && painter != null && option != null && identity != null) {
      retained = RetainedAuthorPhoto(identity, option, painter)
      AuthorPhotoDisplayMemory.markDisplayed(identity)
      onPhotoVisibilityChanged?.invoke(true)
      onDisplayedPhotoChanged?.invoke(option)
    } else if (showRetained && retainedForCurrent != null) {
      // The same photograph is still effectively displayed through the
      // retained painter. Report the current option so metadata-only
      // changes update its credit without a transient null/orphan state.
      onPhotoVisibilityChanged?.invoke(true)
      onDisplayedPhotoChanged?.invoke(option ?: retainedForCurrent.option)
      if (failed && attemptIndex < options.lastIndex) {
        attemptIndex++
      }
    } else {
      if (failed && retainedForCurrent != null) retained = null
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
    if (
      usePaintingFallback &&
        !showRetained &&
        (painter == null || !loaded || photoAlpha < 1f)
    ) {
      // Decorative embedded landscape: stable per canonical author and
      // available offline. It never pretends to be the author's portrait,
      // so it carries no content description and no photo credit.
      androidx.compose.foundation.Image(
        painter =
          painterResource(AuthorFallbackPaintings.resourceFor(presentation)),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize().testTag("${testTag}_painting"),
      )
    } else if (!showRetained && (painter == null || !loaded || photoAlpha < 1f)) {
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
    if (showRetained && retainedForCurrent != null) {
      androidx.compose.foundation.Image(
        painter = retainedForCurrent.painter,
        contentDescription = presentation.name,
        contentScale = ContentScale.Crop,
        modifier =
          Modifier.fillMaxSize()
            .testTag(
              if (loaded) "${testTag}_retained_image" else "${testTag}_image"
            ),
      )
    }
    if (painter != null && loaded) {
      androidx.compose.foundation.Image(
        painter = painter,
        contentDescription = presentation.name,
        contentScale = ContentScale.Crop,
        modifier =
          Modifier.fillMaxSize().alpha(photoAlpha).testTag("${testTag}_image"),
      )
    }
  }
}

/**
 * Every eligible option with a legitimate credit, deduplicated by credit
 * text. Marco 5B.3 P1.1 reserves the real laid-out height of all of them
 * (see [AuthorPhotoCredit]) instead of guessing from character count, so
 * a shorter credit with long words wrapping to more lines in a narrow
 * width cannot shift the content below when fallback displays it. Empty
 * when no eligible photograph carries a credit, in which case no empty
 * space is reserved at all.
 */
internal fun AuthorPresentation.reservedCreditOptions(): List<AuthorPhotoOption> =
  photos
    .filter { it.creditText.isNotBlank() }
    .distinctBy { it.creditText }

/**
 * Discreet credit for the photograph actually displayed. When a license
 * URL is known, the license portion opens it; the rest stays plain text.
 *
 * Marco 5B.3 P1/P1.1: every expected credit in [reservedOptions] is laid
 * out invisibly (transparent and removed from semantics, so no false
 * credit is shown or announced) at the real width and typography of this
 * slot. The slot height is therefore the maximum actual wrapped height,
 * not a character-count estimate, and the credit appearing or changing
 * on fallback never shifts the content below. The visible credit still
 * belongs only to the image actually shown; if that image has no
 * legitimate credit, the reserved space simply stays empty. A one-line
 * credit reserves exactly one line.
 */
@Composable
fun AuthorPhotoCredit(
  option: AuthorPhotoOption?,
  modifier: Modifier = Modifier,
  testTag: String = "author_photo_credit",
  centered: Boolean = false,
  reservedOptions: List<AuthorPhotoOption> = emptyList(),
) {
  val reservedCredits =
    reservedOptions.map { it.creditText }.filter { it.isNotBlank() }.distinct()
  if (reservedCredits.isNotEmpty()) {
    Box(
      modifier = modifier,
      contentAlignment = if (centered) Alignment.TopCenter else Alignment.TopStart,
    ) {
      reservedCredits.forEach { reservedCredit ->
        Text(
          text = reservedCredit,
          style =
            DipeTheme.typography.uiBodySmall.copy(
              fontSize = 11.sp,
              lineHeight = 15.sp,
              textAlign = if (centered) TextAlign.Center else TextAlign.Start,
            ),
          color = Color.Transparent,
          modifier = Modifier.clearAndSetSemantics {},
        )
      }
      AuthorPhotoCreditText(option, testTag, centered)
    }
    return
  }
  AuthorPhotoCreditText(option, testTag, centered, modifier)
}

@Composable
private fun AuthorPhotoCreditText(
  option: AuthorPhotoOption?,
  testTag: String,
  centered: Boolean,
  modifier: Modifier = Modifier,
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
 * hierarchy and one short occupation line when available. A null [onClick]
 * renders plain editorial text: no ripple and no button semantics. The
 * centered variant stacks the photo above centered text for Book Detail,
 * where only photo, name and occupation show — the full photo credit lives
 * on Author Detail; the default horizontal variant is the promoted author
 * search result and keeps its credit.
 */
@Composable
fun CompactAuthorBlock(
  presentation: AuthorPresentation,
  onClick: (() -> Unit)?,
  modifier: Modifier = Modifier,
  photoSize: Dp = 56.dp,
  centered: Boolean = false,
  testTag: String = "compact_author_block",
  showPhotoCredit: Boolean = true,
) {
  // Reset only when the photograph identities change. A metadata-only
  // change (attribution/license) must not erase the displayed credit;
  // AuthorPhoto re-reports the current option for the same photograph.
  val photoIdentityKey = presentation.photos.joinToString("|") { it.stableId }
  var displayedPhoto by
    remember(presentation.contributorId, photoIdentityKey) {
      mutableStateOf<AuthorPhotoOption?>(null)
    }
  var photoExhausted by
    remember(presentation.contributorId, photoIdentityKey) {
      mutableStateOf(presentation.photos.isEmpty())
    }
  if (centered) {
    Column(
      modifier =
        modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .then(
            if (onClick != null) {
              Modifier.clickable(role = Role.Button, onClick = onClick)
            } else {
              Modifier
            }
          )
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
        usePaintingFallback = true,
        onPhotoExhaustedChanged = { photoExhausted = it },
      )
      CompactAuthorTexts(presentation, testTag, centered = true)
      if (showPhotoCredit) {
        AuthorPhotoCredit(
          option = displayedPhoto,
          testTag = "${testTag}_photo_credit",
          centered = true,
          reservedOptions =
            if (photoExhausted) emptyList()
            else presentation.reservedCreditOptions(),
        )
      }
    }
  } else {
    Row(
      modifier =
        modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .then(
            if (onClick != null) {
              Modifier.clickable(role = Role.Button, onClick = onClick)
            } else {
              Modifier
            }
          )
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
        if (showPhotoCredit) {
          AuthorPhotoCredit(
            option = displayedPhoto,
            testTag = "${testTag}_photo_credit",
          )
        }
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

/**
 * Secondary Book Detail contributor (translator, illustrator, editor,
 * preface, other): deliberately much lighter than the author block. No
 * photo, painting or monogram — a small, softened same-color role icon
 * with no background, a regular-weight name and a muted occupation line
 * whose first item is the profession matching the role in this work. The
 * 48dp minimum keeps a comfortable click/accessibility target when a
 * biography makes the block clickable. A null [onClick] renders plain
 * editorial text: no ripple and no button semantics, preserving the
 * biography-gated click.
 */
@Composable
fun SecondaryContributorBlock(
  presentation: AuthorPresentation,
  onClick: (() -> Unit)?,
  modifier: Modifier = Modifier,
  testTag: String = "secondary_contributor_block",
) {
  val iconKind = contributorIconKind(presentation.role, presentation.occupations)
  Column(
    modifier =
      modifier
        .fillMaxWidth()
        .heightIn(min = 48.dp)
        .then(
          if (onClick != null) {
            Modifier.clickable(role = Role.Button, onClick = onClick)
          } else {
            Modifier
          }
        )
        .padding(vertical = DipeSpacing.xxs)
        .testTag(testTag),
    verticalArrangement = Arrangement.spacedBy(DipeSpacing.xxs),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Icon(
      painter = painterResource(iconKind.drawableRes),
      contentDescription = iconKind.labelPt,
      tint = MaterialTheme.colorScheme.secondary.copy(alpha = 0.72f),
      modifier = Modifier.size(18.dp).testTag("${testTag}_icon"),
    )
    Column(
      verticalArrangement = Arrangement.spacedBy(0.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(
        text = presentation.name,
        style =
          DipeTheme.typography.uiBody.copy(
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            lineHeight = 18.sp,
          ),
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.84f),
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.testTag("${testTag}_name"),
      )
      presentation.occupationLine?.let { occupation ->
        Text(
          text = occupation,
          style =
            DipeTheme.typography.uiBodySmall.copy(
              fontSize = 12.sp,
              lineHeight = 16.sp,
            ),
          color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.88f),
          textAlign = TextAlign.Center,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.testTag("${testTag}_occupation"),
        )
      }
    }
  }
}
