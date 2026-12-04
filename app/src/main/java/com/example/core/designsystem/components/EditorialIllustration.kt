package com.example.core.designsystem.components

import android.content.Context
import android.util.TypedValue
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.ImageNotSupported
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.R

/**
 * Typed catalog of Dipe Libris hand-painted editorial illustrations.
 *
 * Centralizes drawable resource IDs, intrinsic pixel dimensions, aspect ratios, default scaling,
 * localized accessibility copy, and theme-compatible fallback iconography without altering any
 * underlying artwork asset or palette.
 */
@Immutable
enum class DipeEditorialIllustration(
  @get:DrawableRes val drawableRes: Int,
  val intrinsicWidthPx: Int,
  val intrinsicHeightPx: Int,
  val defaultContentScale: ContentScale,
  @get:StringRes val descriptionRes: Int,
  val fallbackIcon: ImageVector,
) {
  EMPTY_LIBRARY(
    drawableRes = R.drawable.ill_empty_library,
    intrinsicWidthPx = 844,
    intrinsicHeightPx = 906,
    defaultContentScale = ContentScale.Fit,
    descriptionRes = R.string.cd_illustration_empty_library,
    fallbackIcon = Icons.Outlined.AutoStories,
  ),
  CATALOGUE_BOOK(
    drawableRes = R.drawable.ill_catalogue_book,
    intrinsicWidthPx = 910,
    intrinsicHeightPx = 852,
    defaultContentScale = ContentScale.Fit,
    descriptionRes = R.string.cd_illustration_catalogue_book,
    fallbackIcon = Icons.AutoMirrored.Outlined.LibraryBooks,
  ),
  BOOK_SEARCH(
    drawableRes = R.drawable.ill_book_search,
    intrinsicWidthPx = 816,
    intrinsicHeightPx = 874,
    defaultContentScale = ContentScale.Fit,
    descriptionRes = R.string.cd_illustration_book_search,
    fallbackIcon = Icons.Outlined.Search,
  );

  val aspectRatio: Float
    get() =
      if (intrinsicWidthPx > 0 && intrinsicHeightPx > 0) {
        intrinsicWidthPx.toFloat() / intrinsicHeightPx.toFloat()
      } else {
        1f
      }

  companion object {
    fun fromDrawableRes(@DrawableRes resId: Int?): DipeEditorialIllustration? =
      if (resId == null || resId == 0) null else entries.firstOrNull { it.drawableRes == resId }
  }
}

/**
 * Verifies whether [resId] resolves to a readable Android drawable/mipmap resource without
 * decoding its bitmap. Allows graceful fallback when an invalid or missing ID is provided.
 */
internal fun isDrawableResourceAvailable(context: Context, @DrawableRes resId: Int?): Boolean {
  if (resId == null || resId == 0) return false
  return runCatching {
    val typeName = context.resources.getResourceTypeName(resId)
    if (typeName != "drawable" && typeName != "mipmap") return@runCatching false
    val typedValue = TypedValue()
    context.resources.getValue(resId, typedValue, true)
    true
  }.getOrDefault(false)
}

/**
 * Resolves the accessibility description for an editorial illustration:
 * - Explicit [contentDescription] always wins.
 * - When [decorative] is true (default when [contentDescription] is null), returns `null` so
 *   adjacent empty-state headings convey meaning without redundant TalkBack announcements.
 * - When [decorative] is false and [contentDescription] is null, resolves the localized catalog
 *   description for [illustration].
 */
@Composable
fun resolveEditorialIllustrationContentDescription(
  illustration: DipeEditorialIllustration,
  contentDescription: String? = null,
  decorative: Boolean = contentDescription == null,
): String? =
  when {
    contentDescription != null -> contentDescription
    decorative -> null
    else -> stringResource(illustration.descriptionRes)
  }

/**
 * Centralized Compose presenter for typed Dipe Libris editorial illustrations.
 *
 * Preserves the original hand-painted watercolor/gouache artwork and alpha transparency across all
 * four themes (Paper, Ink, Sepia, System) with zero artificial tinting, enforces [contentScale]
 * and optional intrinsic aspect ratio, supports accessibility descriptions, and falls back safely
 * to a theme-harmonized icon badge if the drawable cannot be resolved.
 */
@Composable
fun EditorialIllustration(
  illustration: DipeEditorialIllustration,
  modifier: Modifier = Modifier,
  contentDescription: String? = null,
  decorative: Boolean = contentDescription == null,
  contentScale: ContentScale = illustration.defaultContentScale,
  preserveAspectRatio: Boolean = false,
  alignment: Alignment = Alignment.Center,
  alpha: Float = 1f,
  testTag: String? = null,
) {
  val resolvedDescription =
    resolveEditorialIllustrationContentDescription(
      illustration = illustration,
      contentDescription = contentDescription,
      decorative = decorative,
    )
  EditorialIllustrationContent(
    drawableRes = illustration.drawableRes,
    aspectRatio = illustration.aspectRatio,
    contentDescription = resolvedDescription,
    modifier = modifier,
    contentScale = contentScale,
    preserveAspectRatio = preserveAspectRatio,
    alignment = alignment,
    alpha = alpha,
    testTag = testTag,
    fallbackIcon = illustration.fallbackIcon,
  )
}

/**
 * Safe `@DrawableRes` overload for callers passing raw drawable IDs. Automatically resolves known
 * entries to [DipeEditorialIllustration] metadata and renders a theme-aware fallback icon badge if
 * [drawableRes] is null, zero, or nonexistent.
 */
@Composable
fun EditorialIllustration(
  @DrawableRes drawableRes: Int?,
  modifier: Modifier = Modifier,
  contentDescription: String? = null,
  decorative: Boolean = contentDescription == null,
  contentScale: ContentScale = ContentScale.Fit,
  preserveAspectRatio: Boolean = false,
  alignment: Alignment = Alignment.Center,
  alpha: Float = 1f,
  testTag: String? = null,
  fallbackIcon: ImageVector = Icons.Outlined.ImageNotSupported,
) {
  val catalogEntry = remember(drawableRes) { DipeEditorialIllustration.fromDrawableRes(drawableRes) }
  if (catalogEntry != null) {
    EditorialIllustration(
      illustration = catalogEntry,
      modifier = modifier,
      contentDescription = contentDescription,
      decorative = decorative,
      contentScale = contentScale,
      preserveAspectRatio = preserveAspectRatio,
      alignment = alignment,
      alpha = alpha,
      testTag = testTag,
    )
  } else {
    EditorialIllustrationContent(
      drawableRes = drawableRes,
      aspectRatio = null,
      contentDescription = contentDescription,
      modifier = modifier,
      contentScale = contentScale,
      preserveAspectRatio = preserveAspectRatio,
      alignment = alignment,
      alpha = alpha,
      testTag = testTag,
      fallbackIcon = fallbackIcon,
    )
  }
}

@Composable
private fun EditorialIllustrationContent(
  @DrawableRes drawableRes: Int?,
  aspectRatio: Float?,
  contentDescription: String?,
  modifier: Modifier,
  contentScale: ContentScale,
  preserveAspectRatio: Boolean,
  alignment: Alignment,
  alpha: Float,
  testTag: String?,
  fallbackIcon: ImageVector,
) {
  val context = LocalContext.current
  val isDrawableAvailable =
    remember(context, drawableRes) { isDrawableResourceAvailable(context, drawableRes) }

  val sizedModifier =
    if (preserveAspectRatio && aspectRatio != null && aspectRatio > 0f) {
      modifier.aspectRatio(aspectRatio)
    } else {
      modifier
    }
  val finalModifier =
    if (testTag != null) sizedModifier.testTag(testTag) else sizedModifier

  if (isDrawableAvailable && drawableRes != null) {
    Image(
      painter = painterResource(id = drawableRes),
      contentDescription = contentDescription,
      alignment = alignment,
      contentScale = contentScale,
      alpha = alpha,
      modifier = finalModifier,
    )
  } else {
    val fallbackSemanticsModifier =
      if (contentDescription != null) {
        Modifier.semantics {
          this.contentDescription = contentDescription
          this.role = Role.Image
        }
      } else {
        Modifier
      }
    Box(
      modifier = finalModifier.then(fallbackSemanticsModifier),
      contentAlignment = alignment,
    ) {
      Box(
        modifier =
          Modifier.size(40.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = fallbackIcon,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.secondary,
          modifier = Modifier.size(20.dp),
        )
      }
    }
  }
}
