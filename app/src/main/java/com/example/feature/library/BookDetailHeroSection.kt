package com.example.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.LocalDipeTypography
import com.example.core.designsystem.WindowWidthClass
import com.example.core.designsystem.components.CinematicBook3dStage
import com.example.core.designsystem.components.BookStage3dCameraState
import com.example.core.designsystem.components.EditorialMetadataStrip
import com.example.core.designsystem.components.EditorialSubscreenTopBar
import com.example.core.model.AppLanguage
import com.example.core.model.Edition
import com.example.core.model.EditionWithBookCopies
import com.example.core.model.Work

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BookDetailHeroSection(
  work: Work,
  editions: List<EditionWithBookCopies>,
  focusedEdition: Edition?,
  heroMetadata: BookDetailHeroMetadata,
  focusedIndex: Int,
  onSelectEdition: (Long) -> Unit,
  widthClass: WindowWidthClass,
  language: AppLanguage,
  horizontalPadding: Dp,
  isCheckingUpdates: Boolean,
  isFeaturedOnHome: Boolean = false,
  onNavigateBack: () -> Unit,
  onOpenWorkEdit: () -> Unit,
  onToggleFavorite: (Boolean) -> Unit,
  onOpenEditionEdit: (Edition) -> Unit,
  onSetPrimaryEdition: (Long) -> Unit,
  onOpenAddEdition: () -> Unit,
  onOpenComparison: () -> Unit,
  onRequestDeleteEdition: (Edition) -> Unit,
  onCheckMetadataUpdates: () -> Unit,
  onToggleFeaturedOnHome: (Boolean) -> Unit = {},
  topInsetPadding: Dp = 0.dp,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier =
      modifier
        .fillMaxWidth()
        .background(MaterialTheme.colorScheme.surfaceContainerLow),
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .padding(
            top = topInsetPadding + DipeSpacing.md,
            bottom = DipeSpacing.lg,
          ),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      EditorialSubscreenTopBar(
        title = null,
        backButtonTag = "book_detail_back_button",
        onNavigateBack = onNavigateBack,
        floatingButtonChrome = true,
        modifier = Modifier.padding(horizontal = horizontalPadding),
        trailingContent = {
          Surface(
            onClick = onOpenWorkEdit,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.92f),
            modifier =
              Modifier.size(44.dp)
                .minimumInteractiveComponentSize()
                .testTag("book_detail_edit_work_button"),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = Icons.Outlined.Edit,
                contentDescription = stringResource(R.string.book_detail_edit_work),
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp),
              )
            }
          }
          Surface(
            onClick = { onToggleFavorite(work.isFavorite) },
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.92f),
            modifier =
              Modifier.size(44.dp)
                .minimumInteractiveComponentSize()
                .testTag("book_detail_favorite_button"),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector =
                  if (work.isFavorite) Icons.Filled.Bookmark
                  else Icons.Outlined.BookmarkBorder,
                contentDescription = stringResource(R.string.cd_toggle_favorite),
                tint =
                  if (work.isFavorite) MaterialTheme.colorScheme.secondary
                  else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp),
              )
            }
          }
        },
      )

      Spacer(modifier = Modifier.height(DipeSpacing.md))

      // Stage D: one persistent cinematic book for the focused edition.
      // Horizontal drags rotate it through the decoupled Lab camera;
      // vertical drags are left unconsumed for the detail scroll. Edition
      // changes are explicit controls below, never a swipe on the book.
      val stageCoverWidth = if (widthClass == WindowWidthClass.COMPACT) 200.dp else 220.dp
      val stageHeight = if (widthClass == WindowWidthClass.COMPACT) 360.dp else 400.dp
      // Keying the camera by work+edition makes the initial pose
      // deterministic on every edition change, in the first composition.
      val stageCamera =
        remember(work.id, focusedEdition?.id) { BookStage3dCameraState() }
      val stagePoseProvider = remember(stageCamera) { { stageCamera.pose } }
      LaunchedEffect(stageCamera) {
        for (ignored in stageCamera.frameWakeups) {
          withFrameNanos { stageCamera.flushPendingCameraUpdates() }
        }
      }
      val stageParams =
        remember(work, focusedEdition) { bookDetailStageParams(work, focusedEdition) }
      Box(
        modifier =
          Modifier.fillMaxWidth()
            .height(stageHeight)
            .bookDetailStageRotationGesture(stageCamera)
            .testTag("book_detail_edition_cover_${focusedEdition?.id ?: 0L}"),
        contentAlignment = Alignment.Center,
      ) {
        CinematicBook3dStage(
          title = stageParams.title,
          author = stageParams.author,
          coverUri = stageParams.coverUri,
          publisherText = stageParams.publisherText,
          publicationYear = stageParams.publicationYear,
          totalPages = stageParams.totalPages,
          poseProvider = stagePoseProvider,
          coverWidthDp = stageCoverWidth,
          backArtworkKey = stageParams.backArtworkKey,
          modifier = Modifier.fillMaxWidth().height(stageHeight).testTag("book_detail_stage"),
        )
      }

      Spacer(modifier = Modifier.height(DipeSpacing.md))

      // Quiet edition selector & actions bar
      FlowRow(
        modifier = Modifier.padding(horizontal = horizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
        verticalArrangement = Arrangement.Center,
      ) {
        if (editions.size > 1) {
          IconButton(
            onClick = {
              editions.getOrNull(focusedIndex - 1)?.edition?.id?.let(onSelectEdition)
            },
            enabled = focusedIndex > 0,
            modifier =
              Modifier.size(40.dp)
                .minimumInteractiveComponentSize()
                .testTag("book_detail_previous_edition_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
              contentDescription = stringResource(R.string.book_detail_previous_edition),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(20.dp),
            )
          }
          Text(
            text =
              stringResource(
                R.string.book_detail_editions_pager_indicator,
                focusedIndex + 1,
                editions.size,
              ),
            style = LocalDipeTypography.current.monoMetadata,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier =
              Modifier.align(Alignment.CenterVertically)
                .testTag("book_detail_edition_indicator"),
          )
          IconButton(
            onClick = {
              editions.getOrNull(focusedIndex + 1)?.edition?.id?.let(onSelectEdition)
            },
            enabled = focusedIndex < editions.lastIndex,
            modifier =
              Modifier.size(40.dp)
                .minimumInteractiveComponentSize()
                .testTag("book_detail_next_edition_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
              contentDescription = stringResource(R.string.book_detail_next_edition),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(20.dp),
            )
          }
        }
        if (focusedEdition?.isPrimary == true && editions.size > 1) {
          Text(
            text = "· ${stringResource(R.string.book_detail_primary_edition_badge)}",
            style = LocalDipeTypography.current.monoMetadata,
            color = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.align(Alignment.CenterVertically),
          )
        }
      }

      FlowRow(
        modifier = Modifier.padding(horizontal = horizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
        verticalArrangement = Arrangement.Center,
      ) {
        if (focusedEdition != null) {
          TextButton(
            onClick = { onOpenEditionEdit(focusedEdition) },
            modifier =
              Modifier.minimumInteractiveComponentSize()
                .testTag("book_detail_edit_edition_button"),
          ) {
            Text(
              text = stringResource(R.string.book_detail_edit_edition),
              style = DipeTheme.typography.uiLabel,
            )
          }
          if (!focusedEdition.isPrimary && editions.size > 1) {
            TextButton(
              onClick = { onSetPrimaryEdition(focusedEdition.id) },
              modifier =
                Modifier.minimumInteractiveComponentSize()
                  .testTag("book_detail_set_primary_edition_button"),
            ) {
              Text(
                text = stringResource(R.string.book_detail_set_primary_edition),
                style = DipeTheme.typography.uiLabel,
              )
            }
          }
        }
        TextButton(
          onClick = onOpenAddEdition,
          modifier =
            Modifier.minimumInteractiveComponentSize()
              .testTag("book_detail_add_edition_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Add,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text(
            text = stringResource(R.string.book_detail_add_edition),
            style = DipeTheme.typography.uiLabel,
          )
        }
        if (editions.size >= 2) {
          TextButton(
            onClick = onOpenComparison,
            modifier =
              Modifier.minimumInteractiveComponentSize()
                .testTag("book_detail_compare_editions_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.CompareArrows,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = stringResource(R.string.book_detail_compare_editions),
              style = DipeTheme.typography.uiLabel,
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(DipeSpacing.sm))

      Text(
        text = work.title,
        style = LocalDipeTypography.current.editorialMasthead,
        color = MaterialTheme.colorScheme.onBackground,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(horizontal = horizontalPadding),
      )
      work.subtitle?.takeIf { it.isNotBlank() }?.let { sub ->
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = sub,
          style =
            DipeTheme.typography.bookListTitle.copy(
              fontStyle = FontStyle.Italic,
              fontSize = 16.sp,
              lineHeight = 22.sp,
            ),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
          modifier = Modifier.padding(horizontal = horizontalPadding),
        )
      }
      heroMetadata.distinctOriginalTitle?.let { orig ->
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = stringResource(R.string.book_detail_original_title, orig),
          style = DipeTheme.typography.uiBodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
          modifier =
            Modifier.padding(horizontal = horizontalPadding)
              .testTag("book_detail_original_title"),
        )
      }
      Spacer(modifier = Modifier.height(DipeSpacing.xs))
      Text(
        text = work.author,
        style = DipeTheme.typography.bookAuthor.copy(fontSize = 15.sp, lineHeight = 20.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(horizontal = horizontalPadding),
      )
      work.primaryGenre?.let { genre ->
        Spacer(modifier = Modifier.height(DipeSpacing.sm))
        Surface(
          shape = CircleShape,
          color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
          Text(
            text = genre.localizedName(language),
            style = LocalDipeTypography.current.monoMetadata,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
          )
        }
      }

      Spacer(modifier = Modifier.height(DipeSpacing.lg))

      EditorialMetadataStrip(
        items =
          listOf(
            stringResource(R.string.book_detail_pages_label) to heroMetadata.pagesDisplay,
            stringResource(R.string.book_detail_year_label) to heroMetadata.yearDisplay,
            stringResource(R.string.book_detail_edition_label) to heroMetadata.editionDisplay,
          ),
        modifier = Modifier.padding(horizontal = horizontalPadding).widthIn(max = 540.dp),
      )

      if (heroMetadata.secondaryMetaLine.isNotEmpty()) {
        Spacer(modifier = Modifier.height(DipeSpacing.sm))
        Text(
          text = heroMetadata.secondaryMetaLine,
          style = LocalDipeTypography.current.monoMetadata,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
          modifier =
            Modifier.padding(horizontal = horizontalPadding)
              .testTag("book_detail_edition_secondary_meta"),
        )
      }

      if (focusedEdition != null && editions.size > 1) {
        Spacer(modifier = Modifier.height(DipeSpacing.xs))
        TextButton(
          onClick = { onRequestDeleteEdition(focusedEdition) },
          modifier =
            Modifier.minimumInteractiveComponentSize()
              .testTag("book_detail_delete_edition_button"),
        ) {
          Text(
            text = stringResource(R.string.book_detail_delete_edition),
            style = DipeTheme.typography.uiLabelMedium,
            color = MaterialTheme.colorScheme.error,
          )
        }
      }

      Spacer(modifier = Modifier.height(DipeSpacing.xs))
      TextButton(
        onClick = onCheckMetadataUpdates,
        enabled = !isCheckingUpdates,
        modifier =
          Modifier.minimumInteractiveComponentSize()
            .testTag("book_detail_check_updates_button"),
      ) {
        Icon(
          imageVector = Icons.Outlined.AutoAwesome,
          contentDescription = null,
          modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
          text =
            if (isCheckingUpdates) "…"
            else stringResource(R.string.detail_check_updates),
          style = DipeTheme.typography.uiLabel,
        )
      }

      TextButton(
        onClick = { onToggleFeaturedOnHome(!isFeaturedOnHome) },
        modifier =
          Modifier.minimumInteractiveComponentSize()
            .testTag("book_detail_feature_home_button"),
      ) {
        Icon(
          imageVector =
            if (isFeaturedOnHome) Icons.Filled.Home
            else Icons.Outlined.Home,
          contentDescription = null,
          tint =
            if (isFeaturedOnHome) MaterialTheme.colorScheme.secondary
            else MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text =
            stringResource(
              if (isFeaturedOnHome) R.string.book_detail_remove_home_feature
              else R.string.book_detail_feature_on_home,
            ),
          style = DipeTheme.typography.uiLabel,
          color =
            if (isFeaturedOnHome) MaterialTheme.colorScheme.secondary
            else MaterialTheme.colorScheme.primary,
        )
      }
      if (isFeaturedOnHome) {
        Text(
          text = stringResource(R.string.book_detail_featured_on_home_hint),
          style = DipeTheme.typography.uiBodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
          modifier =
            Modifier.padding(horizontal = horizontalPadding)
              .testTag("book_detail_feature_home_hint"),
        )
      }
    }
  }
}


internal enum class BookDetailStageGestureLock {
  UNDECIDED,
  ROTATE,
  SCROLL,
}

/**
 * Direction lock for the hero book: once cumulative movement reaches touch
 * slop, the dominant axis wins for the whole contact. Ties go to scroll so
 * a touch starting on the book never traps the page.
 */
internal fun bookDetailStageGestureLock(
  cumulativeDelta: Offset,
  touchSlopPx: Float,
): BookDetailStageGestureLock {
  val absX = kotlin.math.abs(cumulativeDelta.x)
  val absY = kotlin.math.abs(cumulativeDelta.y)
  if (maxOf(absX, absY) < touchSlopPx) return BookDetailStageGestureLock.UNDECIDED
  return if (absX > absY) {
    BookDetailStageGestureLock.ROTATE
  } else {
    BookDetailStageGestureLock.SCROLL
  }
}

private fun Modifier.bookDetailStageRotationGesture(
  camera: BookStage3dCameraState
): Modifier =
  pointerInput(camera) {
    awaitEachGesture {
      val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
      var lock = BookDetailStageGestureLock.UNDECIDED
      var previousPosition = down.position
      camera.isInteracting = true
      try {
        while (true) {
          val event = awaitPointerEvent(PointerEventPass.Initial)
          val change = event.changes.firstOrNull { it.id == down.id } ?: break
          if (!change.pressed) {
            if (lock == BookDetailStageGestureLock.ROTATE) change.consume()
            break
          }
          // A second finger is not zoom in this stage; abandon rotation and
          // leave the contact to the parent instead of inventing a gesture.
          if (event.changes.count { it.pressed } > 1) {
            lock = BookDetailStageGestureLock.SCROLL
            break
          }
          when (lock) {
            BookDetailStageGestureLock.UNDECIDED -> {
              if (change.isConsumed) {
                lock = BookDetailStageGestureLock.SCROLL
                break
              }
              val cumulative = change.position - down.position
              lock = bookDetailStageGestureLock(cumulative, viewConfiguration.touchSlop)
              if (lock == BookDetailStageGestureLock.ROTATE) {
                // Apply the whole displacement since touch-down, including
                // the slop distance, so rotation stays proportional to the
                // finger with no lost travel or jump. The vertical part is
                // the camera's existing pitch mapping, clamped as in Lab.
                camera.enqueueOrbitDrag(deltaPx = cumulative, density = density)
                change.consume()
              } else if (lock == BookDetailStageGestureLock.SCROLL) {
                break
              }
            }
            BookDetailStageGestureLock.ROTATE -> {
              val delta = change.position - previousPosition
              if (delta != Offset.Zero) {
                camera.enqueueOrbitDrag(deltaPx = delta, density = density)
              }
              change.consume()
            }
            BookDetailStageGestureLock.SCROLL -> break
          }
          previousPosition = change.position
        }
      } finally {
        camera.isInteracting = false
      }
    }
  }
