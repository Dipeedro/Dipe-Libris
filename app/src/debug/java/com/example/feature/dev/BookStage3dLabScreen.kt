package com.example.feature.dev

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Stop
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import android.content.Intent
import android.os.SystemClock
import androidx.core.content.FileProvider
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
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Marco 1 Lab formation animation timing. The Stage progress itself stays a
 * plain normalized value the slider scrubs directly; only the play/reverse
 * frame loop eases time, with the standard CSS ease-in-out cubic bezier
 * (zero velocity at both ends, no speed jump on start or settle), on top of
 * the Stage's per-property formation curves. Duration options are short on
 * purpose: 1/2.5/3s for the full flat-to-book travel (2.5s is the default
 * sweet spot), scaled proportionally for partial travel. Durations are kept
 * in milliseconds so the half second is exact; legacy saved values in whole
 * seconds migrate to the nearest current option.
 */
internal val LabFormationDurationOptionsMs = listOf(1_000, 2_500, 3_000)

internal const val LabFormationDefaultDurationMs = 2_500

internal fun normalizeLabFormationDurationMs(durationMs: Int): Int =
  when (durationMs) {
    in LabFormationDurationOptionsMs -> durationMs
    // Values saved by older Labs were whole seconds: 1s and 3s keep their
    // meaning, the old 2s middle option becomes the 2.5s sweet spot, and
    // retired 4/5/6s (or anything invalid) falls back to the default.
    1 -> 1_000
    2 -> LabFormationDefaultDurationMs
    3 -> 3_000
    else -> LabFormationDefaultDurationMs
  }

/** Localized chip label, e.g. "1s", "2.5s" (en) / "2,5s" (pt), "3s". */
internal fun labFormationDurationLabel(
  durationMs: Int,
  locale: Locale = Locale.getDefault(),
): String {
  val normalizedMs = normalizeLabFormationDurationMs(durationMs)
  return if (normalizedMs % 1_000 == 0) {
    String.format(locale, "%ds", normalizedMs / 1_000)
  } else {
    String.format(locale, "%.1fs", normalizedMs / 1_000.0)
  }
}

private val LabFormationAnimationEasing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

/** Eased animation fraction for linear time [t]; exact 0/1 at the ends. */
internal fun labFormationEasedFraction(t: Float): Float =
  when {
    t.isNaN() -> 0f
    t <= 0f -> 0f
    t >= 1f -> 1f
    else -> LabFormationAnimationEasing.transform(t)
  }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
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
  // Temporary temporal diagnostics (debug only, off unless a session is started
  // explicitly). The recorder is a plain object: recording checks are boolean
  // reads outside composition, so the gesture path never recomposes for it.
  val diagnostics = remember { LabMotionDiagnostics() }
  var showDiagnosticsSheet by remember { mutableStateOf(false) }
  var diagnosticsRecordingUi by remember { mutableStateOf(false) }
  var diagnosticsSummaryText by remember { mutableStateOf<String?>(null) }
  var diagnosticsStatusText by remember { mutableStateOf<String?>(null) }
  var viewportSize by remember { mutableStateOf(IntSize.Zero) }
  var resetJob by remember { mutableStateOf<Job?>(null) }

  // Marco 1 formation prototype. Progress is plain snapshot state read by the
  // HUD and, through a stable provider, inside the Stage draw block, so
  // scrubbing/animating formation never recomposes the Stage. Animation is a
  // frame loop over the same progress the slider scrubs, with ease-in-out on
  // time (labFormationEasedFraction) over the Stage formation curves.
  var formationProgress by rememberSaveable { mutableFloatStateOf(1f) }
  var formationDurationMs by rememberSaveable { mutableIntStateOf(LabFormationDefaultDurationMs) }
  // Collapsed by default so the top panel stays a slim header over the
  // book. Play/reverse/stop stay visible; expanding reveals slider,
  // shortcuts and duration.
  var formationExpanded by rememberSaveable { mutableStateOf(false) }
  var formationAnimating by remember { mutableStateOf(false) }
  var formationJob by remember { mutableStateOf<Job?>(null) }
  var formationGeneration by remember { mutableIntStateOf(0) }
  // C1: formation animation only starts once the Stage reports final
  // materials, so volume is never revealed in provisional colors.
  var stageFirstFrameReady by remember { mutableStateOf(false) }
  val formationProgressProvider = remember { { formationProgress } }

  fun stopFormationAnimation() {
    formationGeneration++
    formationJob?.cancel()
    formationJob = null
    formationAnimating = false
  }

  fun setFormationProgress(value: Float) {
    stopFormationAnimation()
    formationProgress = value.coerceIn(0f, 1f)
  }

  fun animateFormationTo(target: Float) {
    if (!stageFirstFrameReady) return
    stopFormationAnimation()
    val generation = formationGeneration
    val from =
      when {
        target >= 1f && formationProgress >= 0.999f -> 0f
        target <= 0f && formationProgress <= 0.001f -> 1f
        else -> formationProgress
      }
    formationProgress = from
    val distance = abs(target - from).coerceAtLeast(0.001f)
    // Normalize so a duration saved by an older Lab cannot linger.
    val totalNanos =
      (normalizeLabFormationDurationMs(formationDurationMs) * 1_000_000.0 * distance).toLong()
    formationAnimating = true
    formationJob =
      scope.launch {
        var startFrameNanos = -1L
        try {
          while (true) {
            var finished = false
            withFrameNanos { frameNanos ->
              if (startFrameNanos < 0L) startFrameNanos = frameNanos
              val elapsed = frameNanos - startFrameNanos
              val t = (elapsed.toDouble() / totalNanos.toDouble()).coerceIn(0.0, 1.0)
              // Ease-in-out on time only: endpoints stay exact, partial
              // travel and reverse get the same gentle start and settle.
              val eased = labFormationEasedFraction(t.toFloat())
              formationProgress = (from + (target - from) * eased).coerceIn(0f, 1f)
              finished = t >= 1.0
            }
            if (finished) break
          }
        } finally {
          if (formationGeneration == generation) {
            formationAnimating = false
            formationJob = null
          }
        }
      }
  }

  // Switching to a book whose materials are not ready yet stops any running
  // formation instead of revealing volume in provisional colors.
  LaunchedEffect(stageFirstFrameReady) {
    if (!stageFirstFrameReady && formationAnimating) {
      stopFormationAnimation()
    }
  }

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
      withFrameNanos { frameTimeNanos ->
        if (diagnostics.isRecording) {
          val opsBefore = cameraState.pendingCameraUpdateCount
          val yawBefore = cameraState.yawDeg
          val pitchBefore = cameraState.pitchDeg
          val flushStartNanos = System.nanoTime()
          cameraState.flushPendingCameraUpdates()
          val flushDurationNanos = System.nanoTime() - flushStartNanos
          diagnostics.recordFrame(
            frameTimeNanos = frameTimeNanos,
            flushStartNanos = flushStartNanos,
            flushDurationNanos = flushDurationNanos,
            opsProcessed = opsBefore,
            deltaYawDeg = angularDeltaDeg(yawBefore, cameraState.yawDeg),
            deltaPitchDeg = cameraState.pitchDeg - pitchBefore,
            interacting = cameraState.isInteracting,
          )
          if (!diagnostics.isRecording) diagnosticsRecordingUi = false
        } else {
          cameraState.flushPendingCameraUpdates()
        }
      }
    }
  }

  val poseProvider = remember(cameraState) { { cameraState.pose } }

  val onTriggerReset: () -> Unit = {
    // Land any not-yet-flushed touch delta before animating, so reset starts
    // from the pose the finger actually reached.
    cameraState.flushPendingCameraUpdates()
    diagnostics.noteExternalFlush()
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
              val firstDown = awaitFirstDown(requireUnconsumed = false)
              resetJob?.cancel()
              cameraState.isInteracting = true
              if (diagnostics.isRecording) {
                val receiveNanos = System.nanoTime()
                diagnostics.onGestureStart(receiveNanos)
                for (h in firstDown.historical) {
                  diagnostics.recordHistoricalSample(h.uptimeMillis)
                }
                diagnostics.recordPointerEvent(
                  receiveNanos = receiveNanos,
                  eventUptimeMsValue = firstDown.uptimeMillis,
                  previousUptimeMs = firstDown.previousUptimeMillis,
                  pressedCount = 1,
                  changeCount = 1,
                  historicalCountValue = firstDown.historical.size,
                  historicalFirstUptimeMs =
                    firstDown.historical.firstOrNull()?.uptimeMillis
                      ?: LabMotionDiagnostics.NO_TIME,
                  historicalLastUptimeMs =
                    firstDown.historical.lastOrNull()?.uptimeMillis
                      ?: LabMotionDiagnostics.NO_TIME,
                  deltaXPx = 0f,
                  deltaYPx = 0f,
                )
              }
              var prevPointerCount = 1
              var prevCentroid = Offset.Zero
              var prevSpan = 0f
              try {
                while (true) {
                  val event = awaitPointerEvent()
                  val eventReceiveNanos = if (diagnostics.isRecording) System.nanoTime() else 0L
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
                  if (diagnostics.isRecording) {
                    var historicalTotal = 0
                    var historicalFirst = LabMotionDiagnostics.NO_TIME
                    var historicalLast = LabMotionDiagnostics.NO_TIME
                    var eventUptime = LabMotionDiagnostics.NO_TIME
                    var previousUptime = LabMotionDiagnostics.NO_TIME
                    var orbitDeltaX = 0f
                    var orbitDeltaY = 0f
                    for (i in changes.indices) {
                      val ch = changes[i]
                      if (ch.historical.isNotEmpty()) {
                        historicalTotal += ch.historical.size
                        for (h in ch.historical) {
                          diagnostics.recordHistoricalSample(h.uptimeMillis)
                          if (historicalFirst == LabMotionDiagnostics.NO_TIME || h.uptimeMillis < historicalFirst) {
                            historicalFirst = h.uptimeMillis
                          }
                          if (historicalLast == LabMotionDiagnostics.NO_TIME || h.uptimeMillis > historicalLast) {
                            historicalLast = h.uptimeMillis
                          }
                        }
                      }
                      if (eventUptime == LabMotionDiagnostics.NO_TIME) {
                        eventUptime = ch.uptimeMillis
                        previousUptime = ch.previousUptimeMillis
                        if (ch.pressed) {
                          val d = ch.position - ch.previousPosition
                          orbitDeltaX = d.x
                          orbitDeltaY = d.y
                        }
                      }
                    }
                    diagnostics.recordPointerEvent(
                      receiveNanos = eventReceiveNanos,
                      eventUptimeMsValue = eventUptime,
                      previousUptimeMs = previousUptime,
                      pressedCount = pressedCount,
                      changeCount = changes.size,
                      historicalCountValue = historicalTotal,
                      historicalFirstUptimeMs = historicalFirst,
                      historicalLastUptimeMs = historicalLast,
                      deltaXPx = if (pressedCount == 1) orbitDeltaX else 0f,
                      deltaYPx = if (pressedCount == 1) orbitDeltaY else 0f,
                    )
                    if (!diagnostics.isRecording) diagnosticsRecordingUi = false
                  }
                  if (pressedCount == 0) break

                  if (pressedCount == 1 && firstPressedIdx >= 0) {
                    val change = changes[firstPressedIdx]
                    if (prevPointerCount == 1) {
                      val delta = change.position - change.previousPosition
                      if (delta != Offset.Zero) {
                        cameraState.enqueueOrbitDrag(deltaPx = delta, density = density.density)
                        if (diagnostics.isRecording) {
                          diagnostics.recordEnqueue(
                            enqueueNanos = System.nanoTime(),
                            type = LabMotionDiagnostics.OP_ORBIT,
                            deltaXPx = delta.x,
                            deltaYPx = delta.y,
                            newestSampleUptimeMs = change.uptimeMillis,
                            oldestSampleUptimeMs =
                              change.historical.firstOrNull()?.uptimeMillis
                                ?: change.previousUptimeMillis,
                          )
                        }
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
                      if (diagnostics.isRecording) {
                        var newestSample = LabMotionDiagnostics.NO_TIME
                        var oldestSample = LabMotionDiagnostics.NO_TIME
                        for (i in changes.indices) {
                          val ch = changes[i]
                          if (ch.pressed) {
                            if (newestSample == LabMotionDiagnostics.NO_TIME || ch.uptimeMillis > newestSample) {
                              newestSample = ch.uptimeMillis
                            }
                            val oldest =
                              ch.historical.firstOrNull()?.uptimeMillis ?: ch.previousUptimeMillis
                            if (oldestSample == LabMotionDiagnostics.NO_TIME || oldest < oldestSample) {
                              oldestSample = oldest
                            }
                          }
                        }
                        diagnostics.recordEnqueue(
                          enqueueNanos = System.nanoTime(),
                          type = LabMotionDiagnostics.OP_PINCH,
                          deltaXPx = panDelta.x,
                          deltaYPx = panDelta.y,
                          newestSampleUptimeMs = newestSample,
                          oldestSampleUptimeMs = oldestSample,
                        )
                      }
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
                if (diagnostics.isRecording) {
                  diagnostics.onGestureEnd(System.nanoTime())
                }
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
            formationProgressProvider = formationProgressProvider,
            onFirstFrameReadyChanged = { ready -> stageFirstFrameReady = ready },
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

    // Marco 1 formation panel: top-start in every configuration, clear of
    // the centered book and of the bottom HUD. Growing the bottom HUD by a
    // formation section would cover the viewport center on short screens
    // and steal the orbit gesture, so formation never lives in the HUD.
    AnimatedVisibility(
      visible = !controlsHidden,
      enter = enterAnim,
      exit = exitAnim,
      modifier =
        Modifier.align(Alignment.TopStart)
          .padding(
            start = horizontalPadding,
            end = horizontalPadding,
            top = topInsetPadding + 76.dp,
          )
          .then(if (isCompactLandscape) Modifier.width(264.dp) else Modifier.fillMaxWidth()),
    ) {
      Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.92f),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        LabFormationControlsSection(
          formationProgress = formationProgress,
          formationAnimating = formationAnimating,
          formationDurationMs = normalizeLabFormationDurationMs(formationDurationMs),
          formationExpanded = formationExpanded,
          formationReady = stageFirstFrameReady,
          onFormationProgressChange = { setFormationProgress(it) },
          onFormationPlay = { animateFormationTo(1f) },
          onFormationReverse = { animateFormationTo(0f) },
          onFormationStop = { stopFormationAnimation() },
          onFormationDurationChange = { formationDurationMs = it },
          onFormationExpandedChange = { formationExpanded = it },
          modifier = Modifier.padding(horizontal = DipeSpacing.sm, vertical = DipeSpacing.xs),
        )
      }
    }

    // Temporary diagnostics entry: floating at the right edge so the top bar
    // and bottom HUD keep their baseline layout in every configuration.
    AnimatedVisibility(
      visible = !controlsHidden,
      enter = enterAnim,
      exit = exitAnim,
      modifier =
        Modifier.align(Alignment.CenterEnd).padding(end = horizontalPadding),
    ) {
      Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.88f),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
      ) {
        IconButton(
          onClick = { showDiagnosticsSheet = true },
          modifier =
            Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
              .minimumInteractiveComponentSize()
              .testTag("lab_diagnostics_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Speed,
            contentDescription = stringResource(R.string.dev_lab_diagnostics),
            tint =
              if (diagnosticsRecordingUi) MaterialTheme.colorScheme.error
              else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }

  if (diagnosticsRecordingUi) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    Surface(
      shape = CircleShape,
      color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.92f),
      modifier =
        Modifier.padding(top = topInsetPadding + 76.dp)
          .clickable { showDiagnosticsSheet = true }
          .testTag("lab_diagnostics_recording_indicator"),
    ) {
      Text(
        text = stringResource(R.string.dev_lab_diagnostics_recording),
        style = DipeTheme.typography.uiLabel,
        color = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.padding(horizontal = DipeSpacing.sm, vertical = 4.dp),
      )
    }
    }
  }

  if (showDiagnosticsSheet) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
      onDismissRequest = { showDiagnosticsSheet = false },
      sheetState = sheetState,
      containerColor = MaterialTheme.colorScheme.surface,
      modifier = Modifier.testTag("lab_diagnostics_sheet"),
    ) {
      LabDiagnosticsSheetContent(
        diagnostics = diagnostics,
        recordingUi = diagnosticsRecordingUi,
        summaryText = diagnosticsSummaryText,
        statusText = diagnosticsStatusText,
        cameraState = cameraState,
        onRecordingUiChange = { diagnosticsRecordingUi = it },
        onSummaryTextChange = { diagnosticsSummaryText = it },
        onStatusTextChange = { diagnosticsStatusText = it },
        onClose = { showDiagnosticsSheet = false },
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
private fun LabFormationControlsSection(
  formationProgress: Float,
  formationAnimating: Boolean,
  formationDurationMs: Int,
  formationExpanded: Boolean,
  formationReady: Boolean,
  onFormationProgressChange: (Float) -> Unit,
  onFormationPlay: () -> Unit,
  onFormationReverse: () -> Unit,
  onFormationStop: () -> Unit,
  onFormationDurationChange: (Int) -> Unit,
  onFormationExpandedChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  val typography = LocalDipeTypography.current
  val percent = (formationProgress.coerceIn(0f, 1f) * 100f).roundToInt()
  val label = stringResource(R.string.dev_lab_formation_label)
  val sliderColors =
    SliderDefaults.colors(
      thumbColor = MaterialTheme.colorScheme.secondary,
      activeTrackColor = MaterialTheme.colorScheme.secondary,
      inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
    )
  val chipColors =
    FilterChipDefaults.filterChipColors(
      selectedContainerColor = MaterialTheme.colorScheme.primary,
      selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
      containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
      labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )

  Column(modifier = modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = label,
        style = typography.monoMetadata,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
      )
      Spacer(modifier = Modifier.width(DipeSpacing.xs))
      Text(
        text = stringResource(R.string.dev_lab_formation_value, percent),
        style = typography.monoMetadata.copy(fontFeatureSettings = "tnum"),
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        modifier = Modifier.testTag("lab_formation_value"),
      )
      Spacer(modifier = Modifier.weight(1f))
      FormationIconButton(
        onClick = onFormationPlay,
        enabled = formationReady && !formationAnimating,
        icon = Icons.Outlined.PlayArrow,
        contentDescription = stringResource(R.string.dev_lab_formation_play),
        testTag = "lab_formation_play",
      )
      FormationIconButton(
        onClick = onFormationReverse,
        enabled = formationReady && !formationAnimating,
        icon = Icons.Outlined.Replay,
        contentDescription = stringResource(R.string.dev_lab_formation_reverse),
        testTag = "lab_formation_reverse",
      )
      FormationIconButton(
        onClick = onFormationStop,
        enabled = formationAnimating,
        icon = Icons.Outlined.Stop,
        contentDescription = stringResource(R.string.dev_lab_formation_stop),
        testTag = "lab_formation_stop",
      )
      FormationIconButton(
        onClick = { onFormationExpandedChange(!formationExpanded) },
        enabled = true,
        icon = if (formationExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
        contentDescription =
          stringResource(
            if (formationExpanded) R.string.dev_lab_formation_collapse
            else R.string.dev_lab_formation_expand
          ),
        testTag = "lab_formation_expand_toggle",
      )
    }

    if (formationExpanded) {
      // Compact two-row layout: the expanded HUD must never grow over the
      // viewport center, or it would steal the orbit gesture from the book.
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
      ) {
        Slider(
          value = formationProgress.coerceIn(0f, 1f),
          onValueChange = onFormationProgressChange,
          valueRange = 0f..1f,
          colors = sliderColors,
          modifier =
            Modifier.weight(1f)
              .semantics { contentDescription = label }
              .testTag("lab_formation_slider"),
        )
        LabFormationDurationOptionsMs.forEach { durationMs ->
          FilterChip(
            selected = formationDurationMs == durationMs,
            onClick = { onFormationDurationChange(durationMs) },
            label = {
              Text(
                text = labFormationDurationLabel(durationMs),
                style = DipeTheme.typography.uiLabel,
              )
            },
            colors = chipColors,
            modifier = Modifier.testTag("lab_formation_duration_$durationMs"),
          )
        }
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        listOf(0, 25, 50, 75, 100).forEach { shortcut ->
          FilterChip(
            selected = percent == shortcut,
            onClick = { onFormationProgressChange(shortcut / 100f) },
            label = {
              Text(
                text = stringResource(R.string.dev_lab_formation_shortcut, shortcut),
                style = DipeTheme.typography.uiLabel,
              )
            },
            colors = chipColors,
            modifier = Modifier.weight(1f).testTag("lab_formation_shortcut_$shortcut"),
          )
        }
      }
    }
  }
}

/**
 * Compact 44dp formation header button. Four standard 48dp targets plus the
 * label and value overflow narrow phones, so the Lab header uses 44dp boxes
 * with full button semantics (role, enabled state, content description).
 */
@Composable
private fun FormationIconButton(
  onClick: () -> Unit,
  enabled: Boolean,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  contentDescription: String,
  testTag: String,
) {
  Box(
    modifier =
      Modifier.size(44.dp)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .semantics { this.contentDescription = contentDescription }
        .testTag(testTag),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint =
        if (enabled) MaterialTheme.colorScheme.secondary
        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
    )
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

/**
 * Temporary temporal-diagnostics sheet (debug only). Starting a session only
 * enables recording in [LabMotionDiagnostics]; it does not change gesture,
 * camera or rendering behavior. Export writes one text file (summary plus raw
 * CSV sections) to the app-specific external files directory and shares it via
 * the debug-only FileProvider, so it can be attached straight from the phone.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LabDiagnosticsSheetContent(
  diagnostics: LabMotionDiagnostics,
  recordingUi: Boolean,
  summaryText: String?,
  statusText: String?,
  cameraState: BookStage3dLabCameraState,
  onRecordingUiChange: (Boolean) -> Unit,
  onSummaryTextChange: (String?) -> Unit,
  onStatusTextChange: (String?) -> Unit,
  onClose: () -> Unit,
) {
  val context = LocalContext.current
  val clipboard = LocalClipboardManager.current
  val scrollState = rememberScrollState()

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
        text = stringResource(R.string.dev_lab_diagnostics_title),
        style = DipeTheme.typography.uiTitle,
        color = MaterialTheme.colorScheme.onSurface,
      )
      IconButton(
        onClick = onClose,
        modifier =
          Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .minimumInteractiveComponentSize()
            .testTag("lab_diagnostics_close_button"),
      ) {
        Icon(
          imageVector = Icons.Outlined.Close,
          contentDescription = stringResource(R.string.cd_close),
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    Text(
      text = stringResource(R.string.dev_lab_diagnostics_desc),
      style = DipeTheme.typography.uiBodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    FlowRow(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
      verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
    ) {
      OutlinedButton(
        onClick = {
          if (diagnostics.isRecording) {
            diagnostics.stop(System.nanoTime())
            onRecordingUiChange(false)
            onSummaryTextChange(diagnostics.summary(System.nanoTime()).toText())
            onStatusTextChange(
              context.getString(
                R.string.dev_lab_diagnostics_stopped,
                diagnostics.recordedEventCount,
                diagnostics.recordedFrameCount,
              )
            )
          } else {
            diagnostics.start(
              nowNanos = System.nanoTime(),
              nowUptimeMs = SystemClock.uptimeMillis(),
              gestureAlreadyActive = cameraState.isInteracting,
            )
            onRecordingUiChange(true)
            onSummaryTextChange(null)
            onStatusTextChange(context.getString(R.string.dev_lab_diagnostics_started))
            onClose()
          }
        },
        modifier =
          Modifier.minimumInteractiveComponentSize().testTag("lab_diagnostics_toggle_button"),
      ) {
        Text(
          text =
            stringResource(
              if (recordingUi) R.string.dev_lab_diagnostics_stop
              else R.string.dev_lab_diagnostics_start
            )
        )
      }
      OutlinedButton(
        onClick = {
          diagnostics.clear()
          onRecordingUiChange(false)
          onSummaryTextChange(null)
          onStatusTextChange(context.getString(R.string.dev_lab_diagnostics_cleared))
        },
        enabled = !recordingUi,
        modifier =
          Modifier.minimumInteractiveComponentSize().testTag("lab_diagnostics_clear_button"),
      ) {
        Text(text = stringResource(R.string.dev_lab_diagnostics_clear))
      }
      OutlinedButton(
        onClick = {
          onSummaryTextChange(diagnostics.summary(System.nanoTime()).toText())
        },
        enabled = diagnostics.hasData,
        modifier =
          Modifier.minimumInteractiveComponentSize().testTag("lab_diagnostics_summary_button"),
      ) {
        Text(text = stringResource(R.string.dev_lab_diagnostics_summary))
      }
      OutlinedButton(
        onClick = {
          val text = diagnostics.summary(System.nanoTime()).toText()
          onSummaryTextChange(text)
          clipboard.setText(AnnotatedString(text))
          onStatusTextChange(context.getString(R.string.dev_lab_diagnostics_copied))
        },
        enabled = diagnostics.hasData,
        modifier =
          Modifier.minimumInteractiveComponentSize().testTag("lab_diagnostics_copy_button"),
      ) {
        Text(text = stringResource(R.string.dev_lab_diagnostics_copy_summary))
      }
      OutlinedButton(
        onClick = {
          runCatching {
            val dir = File(context.getExternalFilesDir(null), "lab-diagnostics")
            dir.mkdirs()
            val file = File(dir, "lab-motion-diagnostics-${System.currentTimeMillis()}.txt")
            file.writeText(diagnostics.exportText(System.nanoTime()))
            val uri =
              FileProvider.getUriForFile(
                context,
                "${context.packageName}.labdiagnostics.fileprovider",
                file,
              )
            val send =
              Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(
                  Intent.EXTRA_SUBJECT,
                  context.getString(R.string.dev_lab_diagnostics_export_subject),
                )
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
              }
            context.startActivity(
              Intent.createChooser(
                send,
                context.getString(R.string.dev_lab_diagnostics_export),
              )
            )
            file.absolutePath
          }
            .onSuccess { path ->
              onStatusTextChange(context.getString(R.string.dev_lab_diagnostics_exported, path))
            }
            .onFailure { error ->
              onStatusTextChange(
                context.getString(
                  R.string.dev_lab_diagnostics_export_failed,
                  error.message ?: error.javaClass.simpleName,
                )
              )
            }
        },
        enabled = diagnostics.hasData && !recordingUi,
        modifier =
          Modifier.minimumInteractiveComponentSize().testTag("lab_diagnostics_export_button"),
      ) {
        Text(text = stringResource(R.string.dev_lab_diagnostics_export))
      }
    }

    if (statusText != null) {
      Text(
        text = statusText,
        style = DipeTheme.typography.uiBodySmall,
        color = MaterialTheme.colorScheme.secondary,
        modifier = Modifier.testTag("lab_diagnostics_status"),
      )
    }
    if (diagnostics.overflowed) {
      Text(
        text = stringResource(R.string.dev_lab_diagnostics_overflow),
        style = DipeTheme.typography.uiBodySmall,
        color = MaterialTheme.colorScheme.error,
      )
    }

    if (summaryText != null) {
      Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().height(300.dp),
      ) {
        Column(
          modifier =
            Modifier.fillMaxSize()
              .verticalScroll(scrollState)
              .padding(DipeSpacing.sm)
        ) {
          Text(
            text = summaryText,
            style =
              DipeTheme.typography.uiBodySmall.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                lineHeight = 14.sp,
              ),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag("lab_diagnostics_summary_text"),
          )
        }
      }
    }
  }
}
