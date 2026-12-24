package com.example.feature.dev

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.LocalDipeTypography
import com.example.core.designsystem.WindowWidthClass
import com.example.core.designsystem.components.BookCoverArtwork
import com.example.core.designsystem.components.CinematicBook3dStage
import com.example.core.designsystem.components.HairlineDivider
import com.example.core.model.CatalogBook
import com.example.core.model.Edition
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookStage3dLabScreen(
  uiState: BookStage3dLabUiState,
  widthClass: WindowWidthClass,
  onSelectModelType: (BookLabModelType) -> Unit,
  onSelectLibraryBook: (Long) -> Unit,
  onSelectLibraryEdition: (Long) -> Unit,
  onNavigateBack: () -> Unit,
  modifier: Modifier = Modifier,
  topInsetPadding: Dp = 0.dp,
  cameraState: BookStage3dLabCameraState = rememberBookStage3dLabCameraState(),
) {
  val density = LocalDensity.current
  val motion = DipeTheme.motion
  val reduceMotion = motion.reduceMotion
  val scope = rememberCoroutineScope()

  var controlsHidden by rememberSaveable { mutableStateOf(false) }
  var showWireframe by rememberSaveable { mutableStateOf(false) }
  var clothHueShiftDeg by rememberSaveable { mutableFloatStateOf(0f) }
  var clothPatinaIntensity by rememberSaveable { mutableFloatStateOf(1f) }
  var showLibraryPicker by remember { mutableStateOf(false) }
  var viewportSize by remember { mutableStateOf(IntSize.Zero) }
  var resetJob by remember { mutableStateOf<Job?>(null) }

  val horizontalPadding = DipeSpacing.horizontalMargin(widthClass)
  val backdropBase = MaterialTheme.colorScheme.background
  val backdropCenter = MaterialTheme.colorScheme.surfaceContainerLow

  // Frame-synchronized camera updates (rotation refinement stages 1-2): touch
  // events only accumulate deltas in the camera state; this loop wakes on the
  // conflated signal, waits for the next frame, and applies everything at once.
  // While the book is idle the loop is suspended on the channel and no frame
  // work runs. Leaving the screen cancels the effect, so no loop can leak or
  // duplicate; pending deltas stay buffered in the camera state for re-entry.
  LaunchedEffect(cameraState) {
    for (ignored in cameraState.frameWakeups) {
      withFrameNanos { cameraState.flushPendingCameraUpdates() }
    }
  }

  val poseProvider = remember(cameraState) { { cameraState.pose } }

  val onTriggerReset: () -> Unit = {
    // Land any not-yet-flushed touch delta before animating, so reset starts
    // from the pose the finger actually reached.
    cameraState.flushPendingCameraUpdates()
    resetJob?.cancel()
    resetJob =
      scope.launch {
        cameraState.reset(reduceMotion = reduceMotion)
      }
  }

  BoxWithConstraints(
    modifier =
      modifier
        .fillMaxSize()
        .background(backdropBase)
        .drawBehind {
          val radius = maxOf(size.width, size.height) * 0.62f
          drawRect(
            brush =
              Brush.radialGradient(
                0.0f to backdropCenter,
                0.68f to backdropBase,
                1.0f to backdropBase,
                center = Offset(size.width * 0.5f, size.height * 0.47f),
                radius = radius.coerceAtLeast(1f),
              )
          )
        }
        .testTag("dev_3d_lab_screen")
  ) {
    val isCompactLandscape = maxWidth > maxHeight && maxHeight < 500.dp
    val coverWidthDp =
      remember(maxWidth, maxHeight) {
        min(maxWidth * 0.46f, (maxHeight * 0.56f) / 1.5f).coerceIn(120.dp, 260.dp)
      }

    // 1. Full-bleed interactive 3D viewport (never conflicts with internal book gestures)
    Box(
      modifier =
        Modifier.fillMaxSize()
          .clipToBounds()
          .onSizeChanged { viewportSize = it }
          .testTag("lab_3d_viewport")
          .let { base ->
            if (uiState.isLibraryEmpty) {
              base
            } else {
              base.pointerInput(cameraState, density.density) {
            awaitEachGesture {
              awaitFirstDown(requireUnconsumed = false)
              resetJob?.cancel()
              cameraState.isInteracting = true
              var prevPointerCount = 1
              var prevCentroid = Offset.Zero
              var prevSpan = 0f
              try {
                while (true) {
                  val event = awaitPointerEvent()
                  val changes = event.changes
                  var pressedCount = 0
                  var firstPressedIdx = -1
                  var sumX = 0f
                  var sumY = 0f

                  for (i in changes.indices) {
                    val ch = changes[i]
                    if (ch.pressed) {
                      if (pressedCount == 0) firstPressedIdx = i
                      pressedCount++
                      sumX += ch.position.x
                      sumY += ch.position.y
                    }
                  }
                  if (pressedCount == 0) break

                  if (pressedCount == 1 && firstPressedIdx >= 0) {
                    val change = changes[firstPressedIdx]
                    if (prevPointerCount == 1) {
                      val delta = change.position - change.previousPosition
                      if (delta != Offset.Zero) {
                        cameraState.enqueueOrbitDrag(deltaPx = delta, density = density.density)
                      }
                    }
                    // When transitioning from 2->1 finger, skip one frame so lifting a finger
                    // from a pinch never introduces an orbit jump.
                    prevPointerCount = 1
                    prevCentroid = change.position
                    prevSpan = 0f
                    change.consume()
                  } else {
                    val invCount = 1f / pressedCount.toFloat()
                    val cx = sumX * invCount
                    val cy = sumY * invCount
                    var spanSum = 0f
                    for (i in changes.indices) {
                      val ch = changes[i]
                      if (ch.pressed) {
                        val dx = ch.position.x - cx
                        val dy = ch.position.y - cy
                        spanSum += sqrt(dx * dx + dy * dy)
                      }
                    }
                    val span = spanSum * invCount

                    if (prevPointerCount >= 2 && prevSpan > 4f && span > 4f) {
                      val zoomFactor = span / prevSpan
                      val panDelta = Offset(cx - prevCentroid.x, cy - prevCentroid.y)
                      cameraState.enqueuePinchPan(
                        zoomFactor = zoomFactor,
                        panDelta = panDelta,
                        centroid = Offset(cx, cy),
                        viewportSize = viewportSize,
                      )
                    }
                    prevPointerCount = pressedCount
                    prevCentroid = Offset(cx, cy)
                    prevSpan = span
                    for (i in changes.indices) {
                      val ch = changes[i]
                      if (ch.pressed) ch.consume()
                    }
                  }
                }
              } finally {
                cameraState.isInteracting = false
              }
            }
              }
            }
          },
      contentAlignment = Alignment.Center,
    ) {
      if (uiState.isLibraryEmpty) {
        EmptyLibraryLabCard(
          onSelectTypographic = { onSelectModelType(BookLabModelType.TYPOGRAPHIC) },
          onSelectPhoto = { onSelectModelType(BookLabModelType.PHOTO) },
          modifier = Modifier.padding(horizontal = horizontalPadding),
        )
      } else {
        val active = uiState.activeBook
        Box(
          modifier =
            Modifier.fillMaxSize()
              .graphicsLayer {
                scaleX = cameraState.zoom
                scaleY = cameraState.zoom
                translationX = cameraState.panX
                translationY = cameraState.panY
                transformOrigin = TransformOrigin(0.5f, 0.47f)
              },
          contentAlignment = Alignment.Center,
        ) {
          CinematicBook3dStage(
            title = active.title,
            author = active.author,
            coverUri = active.coverUri,
            fallbackCoverUris = active.fallbackCoverUris,
            publisherText = active.publisherText,
            publicationYear = active.publicationYear,
            totalPages = active.totalPages,
            poseProvider = poseProvider,
            coverWidthDp = coverWidthDp,
            backArtworkKey = active.backArtworkKey,
            testTag = "lab_cinematic_book_3d_stage",
            showWireframeOverlay = showWireframe,
            onMetricsUpdated = null,
            clothHueShiftDeg = clothHueShiftDeg,
            clothPatinaIntensity = clothPatinaIntensity,
            modifier = Modifier.fillMaxSize(),
          )
        }
      }
    }

    val enterAnim = remember(reduceMotion) {
      if (reduceMotion) EnterTransition.None else fadeIn(motion.standardTween(180))
    }
    val exitAnim = remember(reduceMotion) {
      if (reduceMotion) ExitTransition.None else fadeOut(motion.standardTween(160))
    }

    // 2. Top inspection header (hidden in book-only inspection mode)
    AnimatedVisibility(
      visible = !controlsHidden,
      enter = enterAnim,
      exit = exitAnim,
      modifier =
        Modifier.align(Alignment.TopCenter)
          .fillMaxWidth()
          .padding(
            start = horizontalPadding,
            end = horizontalPadding,
            top = topInsetPadding + DipeSpacing.sm,
          ),
    ) {
      LabTopControlsBar(
        activeBook = uiState.activeBook,
        isLibraryEmpty = uiState.isLibraryEmpty,
        isCompactLandscape = isCompactLandscape,
        showWireframe = showWireframe,
        onNavigateBack = onNavigateBack,
        onToggleWireframe = { showWireframe = !showWireframe },
        onResetCamera = onTriggerReset,
        onHideControls = { controlsHidden = true },
      )
    }

    // 3. Discrete floating restore-controls button when all HUD controls are hidden
    AnimatedVisibility(
      visible = controlsHidden,
      enter = enterAnim,
      exit = exitAnim,
      modifier =
        Modifier.align(Alignment.TopEnd)
          .padding(
            top = topInsetPadding + DipeSpacing.sm,
            end = horizontalPadding,
          ),
    ) {
      Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.88f),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
      ) {
        IconButton(
          onClick = { controlsHidden = false },
          modifier =
            Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
              .minimumInteractiveComponentSize()
              .testTag("lab_show_controls_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Visibility,
            contentDescription = stringResource(R.string.dev_lab_show_controls),
            tint = MaterialTheme.colorScheme.onSurface,
          )
        }
      }
    }

    // 4. Bottom discrete telemetry & model selector HUD
    AnimatedVisibility(
      visible = !controlsHidden,
      enter = enterAnim,
      exit = exitAnim,
      modifier =
        Modifier.align(Alignment.BottomCenter)
          .fillMaxWidth()
          .windowInsetsPadding(WindowInsets.navigationBars)
          .padding(
            start = horizontalPadding,
            end = horizontalPadding,
            bottom = DipeSpacing.sm,
          ),
    ) {
      LabBottomHud(
        uiState = uiState,
        cameraState = cameraState,
        isCompactLandscape = isCompactLandscape,
        clothHueShiftDeg = clothHueShiftDeg,
        clothPatinaIntensity = clothPatinaIntensity,
        onClothHueShiftChange = { clothHueShiftDeg = it },
        onClothPatinaIntensityChange = { clothPatinaIntensity = it },
        onResetMaterialControls = {
          clothHueShiftDeg = 0f
          clothPatinaIntensity = 1f
        },
        onSelectModelType = { type ->
          onSelectModelType(type)
          if (type == BookLabModelType.LIBRARY_BOOK && uiState.libraryBooks.isNotEmpty() && uiState.modelType == BookLabModelType.LIBRARY_BOOK) {
            showLibraryPicker = true
          }
        },
        onOpenLibraryPicker = { showLibraryPicker = true },
      )
    }
  }

  if (showLibraryPicker) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
      onDismissRequest = { showLibraryPicker = false },
      sheetState = sheetState,
      containerColor = MaterialTheme.colorScheme.surface,
      modifier = Modifier.testTag("lab_library_picker_sheet"),
    ) {
      LibraryBookPickerSheetContent(
        books = uiState.libraryBooks,
        selectedWorkId = uiState.selectedWorkId,
        selectedBookEditions = uiState.selectedBookEditions,
        selectedEditionId = uiState.selectedEditionId,
        onSelectBook = { workId -> onSelectLibraryBook(workId) },
        onSelectEdition = { editionId ->
          onSelectLibraryEdition(editionId)
          showLibraryPicker = false
        },
        onDismiss = { showLibraryPicker = false },
      )
    }
  }
}

@Composable
private fun LabTopControlsBar(
  activeBook: BookLabActiveBook,
  isLibraryEmpty: Boolean,
  isCompactLandscape: Boolean,
  showWireframe: Boolean,
  onNavigateBack: () -> Unit,
  onToggleWireframe: () -> Unit,
  onResetCamera: () -> Unit,
  onHideControls: () -> Unit,
) {
  val subtitleText =
    if (isLibraryEmpty) {
      stringResource(R.string.dev_lab_empty_library_title)
    } else {
      val pagesSuffix =
        activeBook.totalPages?.takeIf { it > 0 }?.let { " · ${pluralStringResource(R.plurals.pages_count, it, it)}" }.orEmpty()
      val editionSuffix =
        activeBook.editionLabel?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
      val coverFallbackNote =
        if (activeBook.hasMissingLibraryCover) " · ${stringResource(R.string.dev_lab_no_cover_fallback)}"
        else ""
      "${activeBook.author}$pagesSuffix$editionSuffix$coverFallbackNote"
    }

  val actionPill: @Composable () -> Unit = {
    Surface(
      shape = CircleShape,
      color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.88f),
      border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.padding(horizontal = 4.dp),
      ) {
        IconButton(
          onClick = onToggleWireframe,
          modifier =
            Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
              .minimumInteractiveComponentSize()
              .testTag("lab_wireframe_toggle"),
        ) {
          Icon(
            imageVector = Icons.Outlined.GridOn,
            contentDescription = stringResource(R.string.dev_lab_wireframe),
            tint =
              if (showWireframe) MaterialTheme.colorScheme.secondary
              else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        IconButton(
          onClick = onResetCamera,
          modifier =
            Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
              .minimumInteractiveComponentSize()
              .testTag("lab_reset_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.RestartAlt,
            contentDescription = stringResource(R.string.dev_lab_reset),
            tint = MaterialTheme.colorScheme.onSurface,
          )
        }
        IconButton(
          onClick = onHideControls,
          modifier =
            Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
              .minimumInteractiveComponentSize()
              .testTag("lab_hide_controls_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.VisibilityOff,
            contentDescription = stringResource(R.string.dev_lab_hide_controls),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }

  if (isCompactLandscape) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.88f),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = Modifier.weight(1f, fill = false).padding(end = DipeSpacing.sm),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.padding(end = DipeSpacing.md),
        ) {
          IconButton(
            onClick = onNavigateBack,
            modifier =
              Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .minimumInteractiveComponentSize()
                .testTag("lab_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
              contentDescription = stringResource(R.string.dev_lab_back_cd),
              tint = MaterialTheme.colorScheme.onSurface,
            )
          }
          Text(
            text = if (isLibraryEmpty) stringResource(R.string.dev_lab_screen_title) else activeBook.title,
            style = DipeTheme.typography.uiTitle.copy(fontSize = 14.sp),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("lab_model_title"),
          )
        }
      }
      actionPill()
    }
  } else {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(
        modifier = Modifier.weight(1f).padding(end = DipeSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
      ) {
        Surface(
          shape = CircleShape,
          color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.88f),
          border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        ) {
          IconButton(
            onClick = onNavigateBack,
            modifier =
              Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .minimumInteractiveComponentSize()
                .testTag("lab_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
              contentDescription = stringResource(R.string.dev_lab_back_cd),
              tint = MaterialTheme.colorScheme.onSurface,
            )
          }
        }
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
          Text(
            text =
              if (isLibraryEmpty) stringResource(R.string.dev_lab_screen_title)
              else activeBook.title,
            style = DipeTheme.typography.uiTitle.copy(fontSize = 16.sp, lineHeight = 20.sp),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("lab_model_title"),
          )
          Text(
            text = "${stringResource(R.string.dev_lab_screen_title)} · $subtitleText",
            style = DipeTheme.typography.uiBodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("lab_model_subtitle"),
          )
        }
      }
      actionPill()
    }
  }
}

@Composable
private fun LabBottomHud(
  uiState: BookStage3dLabUiState,
  cameraState: BookStage3dLabCameraState,
  isCompactLandscape: Boolean,
  clothHueShiftDeg: Float,
  clothPatinaIntensity: Float,
  onClothHueShiftChange: (Float) -> Unit,
  onClothPatinaIntensityChange: (Float) -> Unit,
  onResetMaterialControls: () -> Unit,
  onSelectModelType: (BookLabModelType) -> Unit,
  onOpenLibraryPicker: () -> Unit,
) {
  val chipColors =
    FilterChipDefaults.filterChipColors(
      selectedContainerColor = MaterialTheme.colorScheme.primary,
      selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
      selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
      containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
      labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )

  if (isCompactLandscape) {
    Column(
      modifier = Modifier.fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
    ) {
      Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.90f),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        LabMaterialControlsSection(
          clothHueShiftDeg = clothHueShiftDeg,
          clothPatinaIntensity = clothPatinaIntensity,
          isCompactLandscape = true,
          onClothHueShiftChange = onClothHueShiftChange,
          onClothPatinaIntensityChange = onClothPatinaIntensityChange,
          onResetMaterialControls = onResetMaterialControls,
          modifier = Modifier.padding(horizontal = DipeSpacing.sm, vertical = 2.dp),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(
          shape = CircleShape,
          color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.90f),
          border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = DipeSpacing.md, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            LabTelemetryReadout(cameraState = cameraState)
            if (uiState.modelType == BookLabModelType.LIBRARY_BOOK && uiState.libraryBooks.isNotEmpty()) {
              TextButton(
                onClick = onOpenLibraryPicker,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier =
                  Modifier.minimumInteractiveComponentSize()
                    .testTag("lab_choose_book_button"),
              ) {
                Icon(
                  imageVector = Icons.Outlined.SwapHoriz,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                  text = stringResource(R.string.dev_lab_change_book, uiState.libraryBooks.size),
                  style = DipeTheme.typography.uiLabel,
                )
              }
            }
          }
        }

        Spacer(modifier = Modifier.width(DipeSpacing.sm))

        Surface(
          shape = CircleShape,
          color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.90f),
          border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
          modifier = Modifier.weight(1f, fill = false),
        ) {
          Row(
            modifier =
              Modifier.horizontalScroll(rememberScrollState())
                .padding(horizontal = DipeSpacing.sm, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            ModelSelectorChips(
              selectedType = uiState.modelType,
              chipColors = chipColors,
              onSelectModelType = onSelectModelType,
            )
          }
        }
      }
    }
  } else {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
      Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.92f),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = Modifier.widthIn(max = 580.dp).fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(horizontal = DipeSpacing.md, vertical = DipeSpacing.sm),
          verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            LabTelemetryReadout(cameraState = cameraState)
            if (uiState.modelType == BookLabModelType.LIBRARY_BOOK && uiState.libraryBooks.isNotEmpty()) {
              TextButton(
                onClick = onOpenLibraryPicker,
                modifier =
                  Modifier.minimumInteractiveComponentSize()
                    .testTag("lab_choose_book_button"),
              ) {
                Icon(
                  imageVector = Icons.Outlined.SwapHoriz,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                  text = stringResource(R.string.dev_lab_change_book, uiState.libraryBooks.size),
                  style = DipeTheme.typography.uiLabel,
                )
              }
            }
          }

          HairlineDivider()

          LabMaterialControlsSection(
            clothHueShiftDeg = clothHueShiftDeg,
            clothPatinaIntensity = clothPatinaIntensity,
            isCompactLandscape = false,
            onClothHueShiftChange = onClothHueShiftChange,
            onClothPatinaIntensityChange = onClothPatinaIntensityChange,
            onResetMaterialControls = onResetMaterialControls,
          )

          HairlineDivider()

          @OptIn(ExperimentalLayoutApi::class)
          FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
          ) {
            ModelSelectorChips(
              selectedType = uiState.modelType,
              chipColors = chipColors,
              onSelectModelType = onSelectModelType,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun LabMaterialControlsSection(
  clothHueShiftDeg: Float,
  clothPatinaIntensity: Float,
  isCompactLandscape: Boolean,
  onClothHueShiftChange: (Float) -> Unit,
  onClothPatinaIntensityChange: (Float) -> Unit,
  onResetMaterialControls: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val typography = LocalDipeTypography.current
  val hueRounded = clothHueShiftDeg.roundToInt().coerceIn(0, 360)
  val patinaPercent = (clothPatinaIntensity * 100f).roundToInt().coerceIn(0, 200)
  val isModified = hueRounded != 0 || patinaPercent != 100
  val hueLabel = stringResource(R.string.dev_lab_cloth_hue_label)
  val patinaLabel = stringResource(R.string.dev_lab_cloth_patina_label)
  val resetLabel = stringResource(R.string.dev_lab_material_reset)

  val sliderColors =
    SliderDefaults.colors(
      thumbColor = MaterialTheme.colorScheme.secondary,
      activeTrackColor = MaterialTheme.colorScheme.secondary,
      inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
    )

  if (isCompactLandscape) {
    Row(
      modifier = modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
    ) {
      Row(
        modifier = Modifier.weight(1f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
      ) {
        Text(
          text = hueLabel,
          style = typography.monoMetadata,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
        )
        Slider(
          value = clothHueShiftDeg.coerceIn(0f, 360f),
          onValueChange = onClothHueShiftChange,
          valueRange = 0f..360f,
          colors = sliderColors,
          modifier =
            Modifier.weight(1f)
              .semantics { contentDescription = hueLabel }
              .testTag("lab_cloth_hue_slider"),
        )
        Text(
          text = stringResource(R.string.dev_lab_cloth_hue_value, hueRounded),
          style = typography.monoMetadata.copy(fontFeatureSettings = "tnum"),
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          modifier = Modifier.width(36.dp).testTag("lab_cloth_hue_value"),
        )
      }

      Row(
        modifier = Modifier.weight(1f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
      ) {
        Text(
          text = patinaLabel,
          style = typography.monoMetadata,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
        )
        Slider(
          value = clothPatinaIntensity.coerceIn(0f, 2f),
          onValueChange = onClothPatinaIntensityChange,
          valueRange = 0f..2f,
          colors = sliderColors,
          modifier =
            Modifier.weight(1f)
              .semantics { contentDescription = patinaLabel }
              .testTag("lab_cloth_patina_slider"),
        )
        Text(
          text = stringResource(R.string.dev_lab_cloth_patina_value, patinaPercent),
          style = typography.monoMetadata.copy(fontFeatureSettings = "tnum"),
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          modifier = Modifier.width(42.dp).testTag("lab_cloth_patina_value"),
        )
      }

      IconButton(
        onClick = onResetMaterialControls,
        enabled = isModified,
        modifier =
          Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .minimumInteractiveComponentSize()
            .testTag("lab_material_reset_button"),
      ) {
        Icon(
          imageVector = Icons.Outlined.RestartAlt,
          contentDescription = resetLabel,
          tint =
            if (isModified) MaterialTheme.colorScheme.secondary
            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
        )
      }
    }
  } else {
    Row(
      modifier = modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Box(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = hueLabel,
              style = typography.monoMetadata,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false),
            )
            Text(
              text = stringResource(R.string.dev_lab_cloth_hue_value, hueRounded),
              style = typography.monoMetadata.copy(fontFeatureSettings = "tnum"),
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              modifier = Modifier.padding(start = 4.dp).testTag("lab_cloth_hue_value"),
            )
          }
          Slider(
            value = clothHueShiftDeg.coerceIn(0f, 360f),
            onValueChange = onClothHueShiftChange,
            valueRange = 0f..360f,
            colors = sliderColors,
            modifier =
              Modifier.fillMaxWidth()
                .padding(top = 10.dp)
                .semantics { contentDescription = hueLabel }
                .testTag("lab_cloth_hue_slider"),
          )
        }
      }

      Column(modifier = Modifier.weight(1f)) {
        Box(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = patinaLabel,
              style = typography.monoMetadata,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false),
            )
            Text(
              text = stringResource(R.string.dev_lab_cloth_patina_value, patinaPercent),
              style = typography.monoMetadata.copy(fontFeatureSettings = "tnum"),
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              modifier = Modifier.padding(start = 4.dp).testTag("lab_cloth_patina_value"),
            )
          }
          Slider(
            value = clothPatinaIntensity.coerceIn(0f, 2f),
            onValueChange = onClothPatinaIntensityChange,
            valueRange = 0f..2f,
            colors = sliderColors,
            modifier =
              Modifier.fillMaxWidth()
                .padding(top = 10.dp)
                .semantics { contentDescription = patinaLabel }
                .testTag("lab_cloth_patina_slider"),
          )
        }
      }

      IconButton(
        onClick = onResetMaterialControls,
        enabled = isModified,
        modifier =
          Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .minimumInteractiveComponentSize()
            .testTag("lab_material_reset_button"),
      ) {
        Icon(
          imageVector = Icons.Outlined.RestartAlt,
          contentDescription = resetLabel,
          tint =
            if (isModified) MaterialTheme.colorScheme.secondary
            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
        )
      }
    }
  }
}

@Composable
private fun LabTelemetryReadout(cameraState: BookStage3dLabCameraState) {
  val typography = LocalDipeTypography.current
  val yawRounded = cameraState.yawDeg.roundToInt() % 360
  val pitchRounded = cameraState.pitchDeg.roundToInt()
  val pitchFormatted = if (pitchRounded > 0) "+$pitchRounded" else "$pitchRounded"
  val zoomPercent = (cameraState.zoom * 100f).roundToInt()

  Row(
    horizontalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = stringResource(R.string.dev_lab_telemetry_yaw, yawRounded),
      style = typography.monoMetadata.copy(fontFeatureSettings = "tnum"),
      color = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.testTag("lab_telemetry_yaw"),
    )
    Text(
      text = stringResource(R.string.dev_lab_telemetry_pitch, pitchFormatted),
      style = typography.monoMetadata.copy(fontFeatureSettings = "tnum"),
      color = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.testTag("lab_telemetry_pitch"),
    )
    Text(
      text = stringResource(R.string.dev_lab_telemetry_zoom, zoomPercent),
      style = typography.monoMetadata.copy(fontFeatureSettings = "tnum"),
      color = MaterialTheme.colorScheme.secondary,
      modifier = Modifier.testTag("lab_telemetry_zoom"),
    )
  }
}

@Composable
private fun ModelSelectorChips(
  selectedType: BookLabModelType,
  chipColors: androidx.compose.material3.SelectableChipColors,
  onSelectModelType: (BookLabModelType) -> Unit,
) {
  FilterChip(
    selected = selectedType == BookLabModelType.TYPOGRAPHIC,
    onClick = { onSelectModelType(BookLabModelType.TYPOGRAPHIC) },
    shape = CircleShape,
    colors = chipColors,
    border = null,
    leadingIcon = {
      Icon(
        imageVector = Icons.Outlined.AutoStories,
        contentDescription = null,
        modifier = Modifier.size(16.dp),
      )
    },
    label = {
      Text(
        text = stringResource(R.string.dev_lab_model_typographic),
        style = DipeTheme.typography.uiLabel,
      )
    },
    modifier = Modifier.testTag("lab_model_typographic"),
  )
  FilterChip(
    selected = selectedType == BookLabModelType.PHOTO,
    onClick = { onSelectModelType(BookLabModelType.PHOTO) },
    shape = CircleShape,
    colors = chipColors,
    border = null,
    leadingIcon = {
      Icon(
        imageVector = Icons.Outlined.PhotoLibrary,
        contentDescription = null,
        modifier = Modifier.size(16.dp),
      )
    },
    label = {
      Text(
        text = stringResource(R.string.dev_lab_model_photo),
        style = DipeTheme.typography.uiLabel,
      )
    },
    modifier = Modifier.testTag("lab_model_photo"),
  )
  FilterChip(
    selected = selectedType == BookLabModelType.LIBRARY_BOOK,
    onClick = { onSelectModelType(BookLabModelType.LIBRARY_BOOK) },
    shape = CircleShape,
    colors = chipColors,
    border = null,
    label = {
      Text(
        text = stringResource(R.string.dev_lab_model_library),
        style = DipeTheme.typography.uiLabel,
      )
    },
    modifier = Modifier.testTag("lab_model_library"),
  )
}

@Composable
private fun EmptyLibraryLabCard(
  onSelectTypographic: () -> Unit,
  onSelectPhoto: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = modifier.widthIn(max = 380.dp).testTag("lab_empty_library_card"),
  ) {
    Column(
      modifier = Modifier.padding(DipeSpacing.lg),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
    ) {
      Icon(
        imageVector = Icons.Outlined.AutoStories,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.secondary,
        modifier = Modifier.size(32.dp),
      )
      Text(
        text = stringResource(R.string.dev_lab_empty_library_title),
        style = DipeTheme.typography.uiTitle,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
      )
      Text(
        text = stringResource(R.string.dev_lab_empty_library_desc),
        style = DipeTheme.typography.uiBodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
      Row(
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
      ) {
        OutlinedButton(
          onClick = onSelectTypographic,
          modifier = Modifier.minimumInteractiveComponentSize(),
        ) {
          Text(stringResource(R.string.dev_lab_model_typographic))
        }
        OutlinedButton(
          onClick = onSelectPhoto,
          modifier = Modifier.minimumInteractiveComponentSize(),
        ) {
          Text(stringResource(R.string.dev_lab_model_photo))
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibraryBookPickerSheetContent(
  books: List<CatalogBook>,
  selectedWorkId: Long?,
  selectedBookEditions: List<Edition>,
  selectedEditionId: Long?,
  onSelectBook: (Long) -> Unit,
  onSelectEdition: (Long) -> Unit,
  onDismiss: () -> Unit,
) {
  Column(
    modifier =
      Modifier.fillMaxWidth()
        .padding(horizontal = DipeSpacing.lg)
        .padding(bottom = DipeSpacing.xl),
    verticalArrangement = Arrangement.spacedBy(DipeSpacing.md),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = stringResource(R.string.dev_lab_picker_title),
        style = DipeTheme.typography.uiTitle,
        color = MaterialTheme.colorScheme.onSurface,
      )
      IconButton(
        onClick = onDismiss,
        modifier =
          Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .minimumInteractiveComponentSize()
            .testTag("lab_picker_close_button"),
      ) {
        Icon(
          imageVector = Icons.Outlined.Close,
          contentDescription = stringResource(R.string.cd_close),
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    if (selectedBookEditions.size > 1) {
      Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
        Text(
          text = stringResource(R.string.dev_lab_editions_title),
          style = DipeTheme.typography.uiLabel,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
          verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
        ) {
          selectedBookEditions.forEachIndexed { idx, edition ->
            val labelParts =
              listOfNotNull(
                edition.editionLabel?.takeIf { it.isNotBlank() }
                  ?: edition.publisherOrNote?.takeIf { it.isNotBlank() }
                  ?: stringResource(R.string.dev_lab_edition_default, idx + 1),
                edition.publicationYear?.toString(),
                edition.totalPages?.takeIf { it > 0 }?.let { "${it}p" },
              )
            FilterChip(
              selected = edition.id == selectedEditionId,
              onClick = { onSelectEdition(edition.id) },
              label = { Text(labelParts.joinToString(" · ")) },
              modifier = Modifier.testTag("lab_picker_edition_${edition.id}"),
            )
          }
        }
      }
      HairlineDivider()
    }

    LazyColumn(
      modifier = Modifier.fillMaxWidth().height(340.dp),
      verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
    ) {
      items(books, key = { it.id }) { book ->
        val selected = book.id == selectedWorkId
        Surface(
          shape = MaterialTheme.shapes.medium,
          color =
            if (selected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
            else MaterialTheme.colorScheme.surfaceContainerLow,
          border =
            if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.secondary)
            else null,
          modifier =
            Modifier.fillMaxWidth()
              .clip(MaterialTheme.shapes.medium)
              .clickable { onSelectBook(book.id) }
              .testTag("lab_picker_book_${book.id}"),
        ) {
          Row(
            modifier = Modifier.padding(DipeSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DipeSpacing.md),
          ) {
            BookCoverArtwork(
              title = book.title,
              author = book.author,
              coverUri = book.coverUri,
              widthHintDp = 44.dp,
              modifier = Modifier.width(44.dp),
            )
            Column(
              modifier = Modifier.weight(1f),
              verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
              Text(
                text = book.title,
                style = DipeTheme.typography.uiTitle.copy(fontSize = 14.5.sp, lineHeight = 19.sp),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = book.author,
                style = DipeTheme.typography.uiBodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              val metaParts =
                listOfNotNull(
                  book.totalPages?.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.pages_count, it, it) },
                  if (!book.coverUri.isNullOrBlank()) stringResource(R.string.dev_lab_photo_cover_badge)
                  else stringResource(R.string.dev_lab_model_typographic),
                )
              Text(
                text = metaParts.joinToString(" · "),
                style = LocalDipeTypography.current.monoMetadata,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }
    }
  }
}
