package com.example.feature.library

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Alpha the hero layer displays. Marco 2 handoff must be synchronous: the
 * overlay leaves composition in the same recomposition that reports
 * [sharedCoverRevealed], while the effect that snaps the E animatable runs
 * after composition. Deriving alpha here means that frame already shows the
 * hero instead of one frame with no book. Other origins pass false and keep
 * the E entrance untouched.
 */
internal fun bookDetailHeroDisplayedAlpha(
  sharedCoverRevealed: Boolean,
  stageAlpha: Float,
  sharedCoverHeroHidden: Boolean = false,
): Float =
  when {
    // Marco 3: the return overlay is the single visible representation.
    sharedCoverHeroHidden -> 0f
    sharedCoverRevealed -> 1f
    else -> stageAlpha
  }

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
  // Marco 2 shared-element: when the grid transition owns the entrance, the
  // E settle-in must not run concurrently; the hero stage stays hidden until
  // handoff reveals it instantly. Other origins keep the E entrance.
  sharedCoverSuppressEntrance: Boolean = false,
  sharedCoverRevealed: Boolean = false,
  // Marco 3: hide the hero while the return overlay owns the book.
  sharedCoverHeroHidden: Boolean = false,
  // Args: bounds, cover width, stage height, edition id, params, settled
  // (C1 final materials + E layer at rest) for the Marco 3 return snapshot.
  onStageBoundsChanged: ((Rect, Dp, Dp, Long?, BookDetailStageParams, Boolean) -> Unit)? = null,
  onStagePoseProviderChanged: (((() -> com.example.core.designsystem.components.BookStage3dPose)?) -> Unit)? = null,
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
          // Marco 6D: while momentum remains, keep waking per frame and
          // integrate it by real elapsed time; when neither deltas nor
          // inertia are active the loop suspends again, as before.
          var lastFrameNanos: Long? = null
          while (
            stageCamera.hasPendingCameraUpdates ||
              stageCamera.isInertiaActive ||
              stageCamera.isAutoReturnActive
          ) {
            withFrameNanos { frameNanos ->
              stageCamera.flushPendingCameraUpdates()
              val previous = lastFrameNanos
              if (previous != null) {
                val dtSeconds = (frameNanos - previous) / 1_000_000_000f
                if (stageCamera.isInertiaActive) {
                  stageCamera.advanceInertia(dtSeconds)
                } else if (stageCamera.isAutoReturnActive) {
                  // A background gap pauses the return inside
                  // advanceAutoReturn instead of jumping the pose.
                  stageCamera.advanceAutoReturn(dtSeconds)
                }
              }
              lastFrameNanos = frameNanos
            }
          }
        }
      }
      val stageParams =
        remember(work, focusedEdition) { bookDetailStageParams(work, focusedEdition) }
      // Marco 3: register the live camera pose so a return starts from the
      // exact presented orientation. Capture flushes pending camera deltas
      // first, so a back press mid-drag does not lose the last movement.
      // Keyed only by the camera: the shell callback is stable, and a
      // dispose (hero scrolled out of the LazyColumn) invalidates the
      // return snapshot in the controller.
      val latestOnStagePoseProviderChanged by
        rememberUpdatedState(onStagePoseProviderChanged)
      val capturePoseProvider =
        remember(stageCamera) {
          {
            stageCamera.flushPendingCameraUpdates()
            // Marco 6D: back during momentum freezes the exact presented
            // pose; the hero must not keep turning behind the return
            // overlay and reappear elsewhere on a fallback.
            stageCamera.stopInertia()
            stageCamera.pose
          }
        }
      DisposableEffect(stageCamera) {
        latestOnStagePoseProviderChanged?.invoke(capturePoseProvider)
        onDispose {
          stageCamera.stopInertia()
          latestOnStagePoseProviderChanged?.invoke(null)
        }
      }
      // Latest stage bounds in a plain holder, not snapshot state: writing
      // state on every detail-scroll frame would recompose the hero.
      val stageBoundsHolder = remember { object { var bounds: Rect? = null } }

      // Stage E: cinematic edition transition on the single Stage. The book
      // recedes briefly in the direction of travel, the edition swaps while
      // the layer is invisible (so materials never mix), and the new book
      // settles in only when the C1 gate reports final materials ready.
      // No fixed delay simulates readiness; reduce-motion snaps via
      // DipeTheme.motion specs. Rapid requests coalesce: only the latest
      // target is ever selected.
      val motion = DipeTheme.motion
      // Automatic return rest wait: 5 s of foreground time only, after
      // inertia has fully ended (the camera schedules the wait). Each
      // resumed segment consumes its elapsed time into the camera, so
      // backgrounding neither fires the return unseen nor restarts or
      // jumps it on foreground. Generation checks make a wait callback
      // from a cancelled interaction inert. Reduce-motion cancels any
      // armed wait/return and never starts autonomous motion.
      val lifecycleOwner = LocalLifecycleOwner.current
      var isResumed by
        remember(lifecycleOwner) {
          mutableStateOf(
            lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
          )
        }
      DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
          isResumed =
            lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        isResumed =
          lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
      }
      LaunchedEffect(
        stageCamera,
        stageCamera.autoReturnPhase,
        stageCamera.autoReturnGeneration,
        isResumed,
        motion.reduceMotion,
      ) {
        if (motion.reduceMotion) {
          stageCamera.cancelAutoReturn()
          return@LaunchedEffect
        }
        if (
          stageCamera.autoReturnPhase !=
            com.example.core.designsystem.components.BookStage3dAutoReturnPhase.WAITING ||
            !isResumed
        ) {
          return@LaunchedEffect
        }
        val generation = stageCamera.autoReturnGeneration
        val remainingMillis = stageCamera.autoReturnWaitRemainingMillis(generation)
        if (remainingMillis <= 0L) {
          stageCamera.beginAutoReturn(generation)
          return@LaunchedEffect
        }
        val segmentStartMillis = SystemClock.elapsedRealtime()
        try {
          delay(remainingMillis)
          stageCamera.beginAutoReturn(generation)
        } finally {
          stageCamera.consumeAutoReturnWait(
            generation = generation,
            elapsedMillis = SystemClock.elapsedRealtime() - segmentStartMillis,
          )
        }
      }
      val transitionScope = rememberCoroutineScope()
      val stageAlpha = remember { Animatable(0f) }
      val stageOffsetXDp = remember { Animatable(0f) }
      val stageOffsetYDp = remember { Animatable(10f) }
      val stageScale = remember { Animatable(0.99f) }
      val editionKey = stageParams.backArtworkKey
      var readyEditionKey by remember { mutableStateOf<String?>(null) }
      var presentedEditionKey by remember { mutableStateOf<String?>(null) }
      var pendingTargetIndex by remember { mutableStateOf<Int?>(null) }
      var pendingDirection by remember { mutableStateOf(0) }
      var transitionGeneration by remember { mutableStateOf(0) }
      var transitionJob by remember { mutableStateOf<Job?>(null) }

      LaunchedEffect(focusedIndex) {
        if (pendingTargetIndex == focusedIndex) pendingTargetIndex = null
      }
      // Edition changed outside the controls (or first swap after the
      // fade-out): keep the layer hidden until readiness so the reveal
      // never pops in at full opacity.
      LaunchedEffect(editionKey) {
        if (presentedEditionKey != null && presentedEditionKey != editionKey) {
          stageAlpha.snapTo(0f)
          stageOffsetXDp.snapTo(pendingDirection * 14f)
          stageOffsetYDp.snapTo(6f)
          stageScale.snapTo(0.99f)
        }
        presentedEditionKey = editionKey
      }
      // Marco 2 handoff: reveal instantly, no second entrance animation.
      LaunchedEffect(sharedCoverRevealed) {
        if (sharedCoverRevealed) {
          stageAlpha.snapTo(1f)
          stageOffsetXDp.snapTo(0f)
          stageOffsetYDp.snapTo(0f)
          stageScale.snapTo(1f)
        }
      }
      // Reveal, synced to C1 readiness for the currently focused edition.
      LaunchedEffect(readyEditionKey, editionKey, sharedCoverSuppressEntrance, sharedCoverRevealed) {
        if (
          readyEditionKey == editionKey &&
            stageAlpha.value < 1f &&
            !(sharedCoverSuppressEntrance && !sharedCoverRevealed)
        ) {
          launch { stageAlpha.animateTo(1f, motion.standardTween(320)) }
          launch { stageOffsetXDp.animateTo(0f, motion.standardTween(320)) }
          launch { stageOffsetYDp.animateTo(0f, motion.standardTween(320)) }
          stageScale.animateTo(1f, motion.standardTween(320))
        }
      }
      // Marco 3: report the real hero presentation for the return snapshot.
      // Settled means C1 final materials for this edition and the E layer
      // fully at rest; the return overlay may only take over from there,
      // otherwise the takeover would jump from a still-settling hero.
      val heroSettled =
        readyEditionKey == editionKey &&
          stageAlpha.value == 1f &&
          stageOffsetXDp.value == 0f &&
          stageOffsetYDp.value == 0f &&
          stageScale.value == 1f
      val latestStageParams by rememberUpdatedState(stageParams)
      val latestFocusedEditionId by rememberUpdatedState(focusedEdition?.id)
      val latestHeroSettled by rememberUpdatedState(heroSettled)
      val latestOnStageBoundsChanged by rememberUpdatedState(onStageBoundsChanged)
      fun reportStageBounds(bounds: Rect) {
        latestOnStageBoundsChanged?.invoke(
          bounds,
          stageCoverWidth,
          stageHeight,
          latestFocusedEditionId,
          latestStageParams,
          latestHeroSettled,
        )
      }
      // Re-report when identity/readiness changes even if bounds did not
      // move; scroll movement reports directly from onGloballyPositioned.
      LaunchedEffect(stageParams, focusedEdition?.id, heroSettled) {
        stageBoundsHolder.bounds?.let { bounds -> reportStageBounds(bounds) }
      }

      fun requestEditionTransition(delta: Int) {
        // Marco 6D: the outgoing edition must not keep turning under the fade.
        stageCamera.stopInertia()
        val targetIndex =
          bookDetailEditionTransitionTarget(
            focusedIndex = focusedIndex,
            pendingTargetIndex = pendingTargetIndex,
            delta = delta,
            editionCount = editions.size,
          ) ?: return
        val targetId = editions.getOrNull(targetIndex)?.edition?.id ?: return
        val direction = if (delta > 0) 1 else -1
        pendingTargetIndex = targetIndex
        pendingDirection = direction
        transitionGeneration += 1
        val generation = transitionGeneration
        transitionJob?.cancel()
        transitionJob =
          transitionScope.launch {
            launch {
              stageOffsetXDp.animateTo(-direction * 14f, motion.standardTween(120))
            }
            stageAlpha.animateTo(0f, motion.standardTween(120))
            // A newer request superseded this one; latest selection wins.
            if (!isLatestEditionTransition(generation, transitionGeneration)) {
              return@launch
            }
            stageOffsetXDp.snapTo(direction * 14f)
            stageOffsetYDp.snapTo(6f)
            stageScale.snapTo(0.99f)
            if (targetId == focusedEdition?.id) {
              // Rapid requests netted back to the focused edition: no
              // edition change will retrigger readiness, so settle back in
              // directly instead of staying hidden.
              pendingTargetIndex = null
              launch { stageAlpha.animateTo(1f, motion.standardTween(320)) }
              launch { stageOffsetXDp.animateTo(0f, motion.standardTween(320)) }
              launch { stageOffsetYDp.animateTo(0f, motion.standardTween(320)) }
              stageScale.animateTo(1f, motion.standardTween(320))
            } else {
              onSelectEdition(targetId)
            }
          }
      }
      val effectiveEditionIndex = pendingTargetIndex ?: focusedIndex

      Box(
        modifier =
          Modifier.fillMaxWidth()
            .height(stageHeight)
            .onGloballyPositioned {
              val bounds = it.boundsInWindow()
              stageBoundsHolder.bounds = bounds
              reportStageBounds(bounds)
            }
            .bookDetailStageRotationGesture(stageCamera, motion.reduceMotion)
            .testTag("book_detail_edition_cover_${focusedEdition?.id ?: 0L}"),
        contentAlignment = Alignment.Center,
      ) {
        Box(
          modifier =
            Modifier.fillMaxWidth()
              .height(stageHeight)
              .graphicsLayer {
                // Synchronous handoff: when the shared-cover overlay leaves,
                // this layer is already opaque and settled in the same
                // frame. The LaunchedEffect snap only syncs the E state
                // for after the controller clears.
                alpha =
                  bookDetailHeroDisplayedAlpha(
                    sharedCoverRevealed,
                    stageAlpha.value,
                    sharedCoverHeroHidden,
                  )
                translationX = if (sharedCoverRevealed) 0f else stageOffsetXDp.value.dp.toPx()
                translationY = if (sharedCoverRevealed) 0f else stageOffsetYDp.value.dp.toPx()
                scaleX = if (sharedCoverRevealed) 1f else stageScale.value
                scaleY = if (sharedCoverRevealed) 1f else stageScale.value
              }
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
            onFirstFrameReadyChanged = { ready ->
              readyEditionKey = if (ready) editionKey else null
            },
            modifier = Modifier.fillMaxWidth().height(stageHeight).testTag("book_detail_stage"),
          )
        }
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
            onClick = { requestEditionTransition(-1) },
            enabled = effectiveEditionIndex > 0,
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
            onClick = { requestEditionTransition(1) },
            enabled = effectiveEditionIndex < editions.lastIndex,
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


/**
 * Stage E transition targeting: rapid previous/next requests accumulate
 * from the pending target instead of the still-focused edition, so
 * next-next lands two editions ahead and only the latest request selects.
 * Returns null when the accumulated target leaves the edition range.
 */
internal fun bookDetailEditionTransitionTarget(
  focusedIndex: Int,
  pendingTargetIndex: Int?,
  delta: Int,
  editionCount: Int,
): Int? {
  if (editionCount <= 0) return null
  val target = (pendingTargetIndex ?: focusedIndex) + delta
  return target.takeIf { it in 0 until editionCount }
}

internal fun isLatestEditionTransition(generation: Int, currentGeneration: Int): Boolean =
  generation == currentGeneration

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

/**
 * Marco 6D release gate for momentum. Only a normal release of a
 * rotation-locked contact starts inertia: scroll, a second finger, a
 * cancelled contact and reduce-motion never do, and a finger held still
 * before release must not resurrect old velocity samples as phantom
 * momentum.
 */
internal fun bookDetailStageInertiaReleaseAllowed(
  lock: BookDetailStageGestureLock,
  reduceMotion: Boolean,
  cancelled: Boolean,
  millisSinceLastSignificantMove: Long,
): Boolean =
  lock == BookDetailStageGestureLock.ROTATE &&
    !reduceMotion &&
    !cancelled &&
    millisSinceLastSignificantMove <= INERTIA_PHANTOM_GUARD_MILLIS

internal const val INERTIA_PHANTOM_GUARD_MILLIS: Long = 80L

// OptIn: PointerInputChange.historical (real between-event samples) is
// still experimental in this Compose version; the Lab already uses it.
@OptIn(ExperimentalComposeUiApi::class)
private fun Modifier.bookDetailStageRotationGesture(
  camera: BookStage3dCameraState,
  reduceMotion: Boolean,
): Modifier =
  pointerInput(camera, reduceMotion) {
    awaitEachGesture {
      val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
      // Marco 6D: a new touch is a physical brake. Velocity dies before the
      // direction lock is even decided (touching to scroll also brakes);
      // the pose is preserved exactly, so there is no jump and no velocity
      // accumulates between independent gestures.
      camera.stopInertia()
      var lock = BookDetailStageGestureLock.UNDECIDED
      var previousPosition = down.position
      // Marco 6D.1: release velocity goes through the consistency gate in
      // BookDetailStageReleaseVelocityTracker; historical samples are fed
      // with their real timestamps so the fit and the gate both see where
      // the finger actually was between delivered events.
      val releaseVelocityTracker = BookDetailStageReleaseVelocityTracker()
      fun feedVelocitySamples(change: PointerInputChange) {
        for (historical in change.historical) {
          releaseVelocityTracker.addSample(historical.uptimeMillis, historical.position)
        }
        releaseVelocityTracker.addSample(change.uptimeMillis, change.position)
      }
      feedVelocitySamples(down)
      var significantAnchor = down.position
      var lastSignificantMoveUptimeMillis = down.uptimeMillis
      val significantMoveThresholdPx = 4f * density
      camera.isInteracting = true
      try {
        while (true) {
          val event = awaitPointerEvent(PointerEventPass.Initial)
          val change = event.changes.firstOrNull { it.id == down.id } ?: break
          if (!change.pressed) {
            if (lock == BookDetailStageGestureLock.ROTATE) change.consume()
            // A normal rotation release arms the automatic return rest
            // behavior (unless reduce-motion): momentum runs first when
            // allowed, then the camera schedules the 5 s wait at its
            // natural end; a held-still or slow release simply waits
            // from the presented pose. Scroll, second finger and
            // cancellation never arm it.
            val normalRotationRelease =
              lock == BookDetailStageGestureLock.ROTATE &&
                event.type == PointerEventType.Release &&
                !reduceMotion
            if (
              bookDetailStageInertiaReleaseAllowed(
                lock = lock,
                reduceMotion = reduceMotion,
                // This Compose version has no public isCanceled on the
                // change; only a genuine Release event may start momentum,
                // anything else ending the contact is treated as cancel.
                cancelled = event.type != PointerEventType.Release,
                millisSinceLastSignificantMove =
                  change.uptimeMillis - lastSignificantMoveUptimeMillis,
              )
            ) {
              // Historical samples of the release event are real final
              // travel; the release position itself is only fed when it
              // moved, so ACTION_UP cannot bend the estimate (6D.1).
              for (historical in change.historical) {
                releaseVelocityTracker.addSample(historical.uptimeMillis, historical.position)
              }
              val velocity =
                releaseVelocityTracker.releaseVelocityPxPerSec(
                  releaseUptimeMillis = change.uptimeMillis,
                  releasePosition = change.position,
                  density = density,
                )
              val angular =
                camera.angularVelocityDegPerSec(
                  velocityPxPerSec = velocity,
                  density = density,
                )
              camera.startInertia(
                yawVelDegPerSec = angular.x,
                pitchVelDegPerSec = angular.y,
              )
            }
            if (normalRotationRelease) {
              camera.armAutoReturnAfterManualRelease()
            }
            break
          }
          feedVelocitySamples(change)
          if ((change.position - significantAnchor).getDistance() >= significantMoveThresholdPx) {
            significantAnchor = change.position
            lastSignificantMoveUptimeMillis = change.uptimeMillis
          }
          // A second finger is not zoom in this stage; abandon rotation and
          // leave the contact to the parent instead of inventing a gesture.
          // It also never starts inertia: the lock leaves ROTATE here.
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
        // Every exit (release, scroll, second finger, cancel) closes the
        // tracker with the gesture; no samples leak into the next contact.
        releaseVelocityTracker.reset()
        camera.isInteracting = false
      }
    }
  }
