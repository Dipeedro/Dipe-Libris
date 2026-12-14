package com.example.core.designsystem.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.LocalDipeCoverTokens
import com.example.core.sensory.SensoryEvent
import com.example.core.sensory.rememberSensoryDispatcher
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

/**
 * Reusable 3D interactive book component for Dipe Libris.
 *
 * Encapsulates the rigid-body 3D projection, page slab rendering, cover artwork,
 * tactile hold-to-flip gesture mechanics, haptic feedback, accessibility actions,
 * and reduce-motion adaptations.
 */
@Composable
fun InteractiveBook3dCover(
  title: String,
  author: String?,
  coverUrls: List<String>,
  modifier: Modifier = Modifier,
  editionKey: Any? = null,
  publisherText: String? = null,
  publicationYear: Int? = null,
  totalPages: Int? = null,
  isSelected: Boolean = false,
  testTag: String? = null,
  onClick: () -> Unit = {},
  isPriorityTile: Boolean = false,
  lazyAnalysisStaggerMs: Long = 0L,
  onFlipProgressChanged: ((Float) -> Unit)? = null,
  frontOverlay: (@Composable BoxScope.(isShowingBack: Boolean) -> Unit)? = null,
) {
  val motion = DipeTheme.motion
  val reduceMotion = motion.reduceMotion
  val density = LocalDensity.current
  val coverTokens = LocalDipeCoverTokens.current
  val sensory = rememberSensoryDispatcher()
  val viewConfiguration = LocalViewConfiguration.current
  val windowInfo = LocalWindowInfo.current
  val key = editionKey ?: title
  val interactionSource = remember(key) { MutableInteractionSource() }
  val currentOnClick by rememberUpdatedState(onClick)

  var isPressed by remember(key) { mutableStateOf(false) }
  var isHoldingFlip by remember(key) { mutableStateOf(false) }
  var accessibilityInspected by remember(key) { mutableStateOf(false) }
  var hasFiredForwardSensory by remember(key) { mutableStateOf(false) }
  var hasCrossedFlipMidpoint by remember(key) { mutableStateOf(false) }
  var measuredCoverSize by remember(key) { mutableStateOf(IntSize.Zero) }
  val flipProgress = remember(key) { Animatable(0f) }

  DisposableEffect(key) {
    onDispose {
      isPressed = false
      isHoldingFlip = false
      accessibilityInspected = false
      hasFiredForwardSensory = false
      hasCrossedFlipMidpoint = false
    }
  }

  LaunchedEffect(windowInfo.isWindowFocused) {
    if (!windowInfo.isWindowFocused) {
      isPressed = false
      isHoldingFlip = false
    }
  }

  val targetFlipped = isHoldingFlip || accessibilityInspected
  val currentTargetFlipped by rememberUpdatedState(targetFlipped)
  LaunchedEffect(key) {
    snapshotFlow { flipProgress.value }.collect { progress ->
      if (progress >= 0.45f) {
        hasCrossedFlipMidpoint = true
      }
      if (currentTargetFlipped && !hasFiredForwardSensory && progress >= 0.90f) {
        hasFiredForwardSensory = true
        sensory(SensoryEvent.CoverFlippedForward)
      }
      if (!currentTargetFlipped && hasCrossedFlipMidpoint && progress <= 0.12f) {
        hasCrossedFlipMidpoint = false
        hasFiredForwardSensory = false
        sensory(SensoryEvent.CoverReturned)
      }
    }
  }

  LaunchedEffect(targetFlipped, reduceMotion, key) {
    if (targetFlipped) {
      flipProgress.animateTo(
        targetValue = 1f,
        animationSpec =
          tween(
            durationMillis =
              if (reduceMotion) 140 else Book3dDefaults.FLIP_REVEAL_DURATION_MS,
            easing = Book3dDefaults.FlipRevealEasing,
          ),
      )
    } else {
      hasFiredForwardSensory = false
      if (flipProgress.value > 0f) {
        val returnMs =
          if (reduceMotion) {
            120
          } else {
            (Book3dDefaults.FLIP_RETURN_MAX_DURATION_MS * flipProgress.value)
              .roundToInt()
              .coerceIn(115, Book3dDefaults.FLIP_RETURN_MAX_DURATION_MS)
          }
        flipProgress.animateTo(
          targetValue = 0f,
          animationSpec =
            tween(durationMillis = returnMs, easing = Book3dDefaults.FlipReturnEasing),
        )
      }
    }
  }

  if (onFlipProgressChanged != null) {
    val currentOnFlipProgressChanged by rememberUpdatedState(onFlipProgressChanged)
    LaunchedEffect(key) {
      snapshotFlow { flipProgress.value }.collect { progress ->
        currentOnFlipProgressChanged(progress)
      }
    }
  }

  val thicknessSpec =
    remember(totalPages) { calculateBookThicknessSpec(totalPages) }
  val minThicknessPx =
    remember(density) { with(density) { Book3dDefaults.THICKNESS_BOUND_MIN_DP.dp.toPx() } }
  val maxThicknessPx =
    remember(density) { with(density) { Book3dDefaults.THICKNESS_BOUND_MAX_DP.dp.toPx() } }
  val fallbackThicknessPx =
    remember(thicknessSpec, density) { with(density) { thicknessSpec.thicknessDp.toPx() } }
  val effectiveThicknessPx =
    remember(
      measuredCoverSize.width,
      fallbackThicknessPx,
      thicknessSpec.normalizedThickness,
      minThicknessPx,
      maxThicknessPx,
    ) {
      calculateEffectiveBookThicknessPx(
        coverWidthPx = measuredCoverSize.width.toFloat(),
        fallbackThicknessPx = fallbackThicknessPx,
        normalizedThickness = thicknessSpec.normalizedThickness,
        minThicknessPx = minThicknessPx,
        maxThicknessPx = maxThicknessPx,
      )
    }

  val rawAuthor = author ?: ""
  val coverPalette =
    remember(title, rawAuthor, coverTokens) {
      coverTokens.paletteFor(title = title, author = rawAuthor)
    }

  val resolvedPublisherText =
    remember(publisherText) { publisherText?.trim()?.takeIf { it.isNotEmpty() } }
  val resolvedAuthorText =
    remember(author) { author?.trim()?.takeIf { it.isNotEmpty() } }
  val editionSeedKey =
    remember(key, title) {
      "$key|$title"
    }
  val yearValue =
    remember(publicationYear) { publicationYear?.takeIf { it in 1400..2100 } }
  val pagesValue = remember(totalPages) { totalPages?.takeIf { it > 0 } }
  val pagesText = pagesValue?.let { stringResource(R.string.search_edition_pages_value, it) }

  val selectLabel = stringResource(R.string.search_edition_select_action)
  val inspectDetailsLabel = stringResource(R.string.cd_inspect_edition_details)
  val hideDetailsLabel = stringResource(R.string.cd_hide_edition_details)
  val coverCd = stringResource(R.string.cd_book_cover, title)
  val versoSummaryParts =
    remember(resolvedPublisherText, yearValue, pagesText) {
      listOfNotNull(resolvedPublisherText, yearValue?.toString(), pagesText)
    }
  val versoCd =
    if (versoSummaryParts.isNotEmpty()) {
      stringResource(R.string.cd_edition_verso_details, versoSummaryParts.joinToString(", "))
    } else {
      stringResource(R.string.cd_edition_verso_no_details)
    }

  // Only recompose on crossing threshold or interaction start/stop; per-frame motion runs in graphicsLayer/Canvas
  val isShowingBack by remember(reduceMotion, key) {
    derivedStateOf {
      val f = flipProgress.value.coerceIn(0f, 1f)
      if (reduceMotion) f >= 0.5f else f > 0.5f
    }
  }
  val isActivelyTurning by remember(key) {
    derivedStateOf { flipProgress.value > 0.001f }
  }
  val shouldMountBackFace =
    isShowingBack ||
      (!reduceMotion &&
        (isPressed || isHoldingFlip || isActivelyTurning || accessibilityInspected))

  val pressProgress by
    animateFloatAsState(
      targetValue = if (!reduceMotion && isPressed && !isHoldingFlip) 1f else 0f,
      animationSpec = tween(durationMillis = 75, easing = FastOutSlowInEasing),
      label = "interactive_book_press_progress",
    )

  val cameraDist = remember(density) { 12f * density.density }
  val cameraDistPx = remember(cameraDist) { cameraDist * 72f }
  val selectedBorderColor by
    animateColorAsState(
      targetValue =
        if (isSelected) MaterialTheme.colorScheme.secondary
        else Color.Transparent,
      animationSpec = motion.standardTween(150),
      label = "interactive_book_selected_ring",
    )
  val isDarkTheme = MaterialTheme.colorScheme.background.luminance() < 0.25f
  val pageEdgeToneLight =
    if (isDarkTheme) Color(0xFFDED6C6)
    else Color(0xFFF6F1E6)
  val pageEdgeToneMid =
    if (isDarkTheme) Color(0xFFCBC1B0)
    else Color(0xFFEBE2D1)
  val pageEdgeToneShadow =
    if (isDarkTheme) Color(0xFFAEA391)
    else Color(0xFFD6CBB7)
  val internalSeamInk = Color(0xFF211A14)

  val fallbackVisualAnalysis =
    remember(coverPalette, title, rawAuthor) {
      BookCoverAnalyzer.analyzeTypographicCover(
        paletteEntry = coverPalette,
        title = title,
        author = rawAuthor,
      )
    }
  var coverVisualAnalysis by remember(key) {
    mutableStateOf<BookCoverVisualAnalysis?>(null)
  }
  val resolvedVisualAnalysis = coverVisualAnalysis ?: fallbackVisualAnalysis
  val backRenderPalette =
    remember(resolvedVisualAnalysis, isDarkTheme) {
      resolveBackArtworkRenderPalette(
        analysis = resolvedVisualAnalysis,
        isDarkTheme = isDarkTheme,
      )
    }

  val resolvedEdgePalette =
    remember(resolvedVisualAnalysis, isDarkTheme) {
      val base = resolvedVisualAnalysis.palette.edgePalette
      if (isDarkTheme) {
        fun liftIfTooDark(c: Color): Color =
          if (c.luminance() < 0.08f) lerp(c, Color(0xFF564E44), 0.36f) else c
        BookCoverEdgePalette(
          top = liftIfTooDark(base.top),
          mid = liftIfTooDark(base.mid),
          bottom = liftIfTooDark(base.bottom),
        )
      } else {
        base
      }
    }
  val frontBoardBrush =
    remember(resolvedEdgePalette) {
      Brush.verticalGradient(
        0.0f to lerp(resolvedEdgePalette.top, Color.White, 0.08f),
        0.48f to resolvedEdgePalette.mid,
        1.0f to lerp(resolvedEdgePalette.bottom, Color(0xFF1A1510), 0.14f),
      )
    }
  val backBoardTone = backRenderPalette.boardEdgeColor
  val prioritizeAnalysis =
    isPriorityTile || isPressed || isHoldingFlip || accessibilityInspected || isSelected

  val liftOffsetMaxPx = remember(density) { with(density) { 1.6.dp.toPx() } }
  val foreCornerRadiusPx = remember(density) { with(density) { Book3dDefaults.FORE_CORNER_RADIUS_DP.toPx() } }
  val boardOverhangPx = remember(density) { with(density) { 2.2.dp.toPx() } }
  val frontBoardTargetPx =
    remember(density, thicknessSpec) {
      with(density) { (2.4f + 1.2f * thicknessSpec.normalizedThickness).dp.toPx() }
    }
  val backBoardTargetPx =
    remember(density, thicknessSpec) {
      with(density) { (2.0f + 1.0f * thicknessSpec.normalizedThickness).dp.toPx() }
    }
  val shellLipHighlightStroke =
    remember(density) { Stroke(width = with(density) { 0.55.dp.toPx() }) }
  val frontShellPath = remember { Path() }
  val backShellPath = remember { Path() }
  val slabPath = remember { Path() }

  val projectionProvider: () -> Book3dProjection = {
    calculateBook3dProjection(
      widthPx = measuredCoverSize.width.toFloat(),
      heightPx = measuredCoverSize.height.toFloat(),
      thicknessPx = effectiveThicknessPx,
      flipProgress = flipProgress.value,
      pressProgress = pressProgress,
      cameraDistPx = cameraDistPx,
      liftOffsetMaxPx = liftOffsetMaxPx,
      foreCornerRadiusPx = foreCornerRadiusPx,
      boardOverhangPx = boardOverhangPx,
      reduceMotion = reduceMotion,
      frontBoardTargetPx = frontBoardTargetPx,
      backBoardTargetPx = backBoardTargetPx,
    )
  }

  val isElevatedTile = isPressed || isHoldingFlip || isActivelyTurning || accessibilityInspected

  Box(
    modifier =
      modifier
        .zIndex(if (isElevatedTile) 1f else 0f)
        .fillMaxWidth()
        .aspectRatio(2f / 3f)
        .minimumInteractiveComponentSize()
        .semantics {
          role = Role.Button
          contentDescription = if (isShowingBack) versoCd else coverCd
          onClick(label = selectLabel) {
            if (accessibilityInspected) {
              accessibilityInspected = false
            } else {
              currentOnClick()
            }
            true
          }
          customActions =
            listOf(
              CustomAccessibilityAction(
                label = if (accessibilityInspected) hideDetailsLabel else inspectDetailsLabel,
              ) {
                accessibilityInspected = !accessibilityInspected
                true
              }
            )
        }
        .pointerInput(key) {
          val touchSlop = viewConfiguration.touchSlop
          awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val pointerId = down.id
            val downPos = down.position
            val pressInteraction = PressInteraction.Press(downPos)
            interactionSource.tryEmit(pressInteraction)
            isPressed = true

            var phase1Cancelled = false
            var releasedBeforeHold = false
            withTimeoutOrNull(Book3dDefaults.HOLD_TO_FLIP_MS) {
              while (true) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                val change = event.changes.firstOrNull { it.id == pointerId }
                if (change == null || change.isConsumed) {
                  phase1Cancelled = true
                  break
                }
                if (!change.pressed) {
                  releasedBeforeHold = true
                  break
                }
                if ((change.position - downPos).getDistance() > touchSlop) {
                  phase1Cancelled = true
                  break
                }
              }
            }

            if (releasedBeforeHold) {
              isPressed = false
              interactionSource.tryEmit(PressInteraction.Release(pressInteraction))
              if (accessibilityInspected) {
                accessibilityInspected = false
              } else {
                currentOnClick()
              }
              return@awaitEachGesture
            }

            if (phase1Cancelled) {
              isPressed = false
              interactionSource.tryEmit(PressInteraction.Cancel(pressInteraction))
              return@awaitEachGesture
            }

            interactionSource.tryEmit(PressInteraction.Cancel(pressInteraction))
            accessibilityInspected = false
            isHoldingFlip = true
            try {
              while (true) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                val change = event.changes.firstOrNull { it.id == pointerId }
                if (change == null || !change.pressed || change.isConsumed) {
                  break
                }
                if ((change.position - downPos).getDistance() > touchSlop * 2f) {
                  break
                }
              }
            } finally {
              isHoldingFlip = false
              isPressed = false
            }
          }
        }
        .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
    contentAlignment = Alignment.Center,
  ) {
    // Internal 3D Volume (Swept Hardcover Shells + Recessed Pages — zero external cast shadow artifacts)
    if (!reduceMotion && isActivelyTurning && measuredCoverSize.width > 0 && measuredCoverSize.height > 0) {
      val slabWidthDp = with(density) { measuredCoverSize.width.toDp() }
      val slabHeightDp = with(density) { measuredCoverSize.height.toDp() }
      Canvas(modifier = Modifier.width(slabWidthDp).height(slabHeightDp)) {
        val p = projectionProvider()
        if (!p.isSlabVisible) return@Canvas

        val topOuterY = p.projectedEdgeTopY
        val botOuterY = p.projectedEdgeBottomY
        val topPageY = p.slabTopY
        val botPageY = p.slabBottomY
        val pageH = (botPageY - topPageY).coerceAtLeast(0f)
        val frontBoardW = p.frontBoardWidthPx
        val backBoardW = p.backBoardWidthPx
        val paperStartX = p.slabFrontX + frontBoardW
        val paperEndX = (p.slabBackX - backBoardW).coerceAtLeast(paperStartX)
        val paperSpan = (paperEndX - paperStartX).coerceAtLeast(0f)
        val shellRadius = CornerRadius(p.shellCornerRxEffective, p.shellCornerRy)
        val pageCornerRx =
          minOf(
            p.shellCornerRxEffective * 0.68f,
            (paperSpan * 0.42f).coerceAtLeast(0.8f),
          ).coerceAtLeast(0.6f)
        val pageCornerRy = p.slabCornerRadiusPx.coerceAtLeast(0.8f)
        val pageRadius = CornerRadius(pageCornerRx, pageCornerRy)
        val paperBase = lerp(pageEdgeToneLight, pageEdgeToneMid, 0.36f)

        fun drawPagesBlock(roundLeftSide: Boolean, roundRightSide: Boolean) {
          if (paperSpan <= 0.25f || pageH <= 0.5f) return
          slabPath.rewind()
          slabPath.addRoundRect(
            RoundRect(
              left = paperStartX - 1.2f,
              top = topPageY,
              right = paperEndX + 1.2f,
              bottom = botPageY,
              topLeftCornerRadius = if (roundLeftSide) pageRadius else CornerRadius.Zero,
              bottomLeftCornerRadius = if (roundLeftSide) pageRadius else CornerRadius.Zero,
              topRightCornerRadius = if (roundRightSide) pageRadius else CornerRadius.Zero,
              bottomRightCornerRadius = if (roundRightSide) pageRadius else CornerRadius.Zero,
            )
          )
          drawPath(path = slabPath, color = paperBase)

          val safeTop = topPageY + pageCornerRy
          val safeH = (pageH - pageCornerRy * 2f).coerceAtLeast(0f)
          if (paperSpan > 1.0f && safeH > 0.5f) {
            val highlightW = (paperSpan * 0.38f).coerceAtLeast(0.6f)
            val shadowW = (paperSpan * 0.28f).coerceAtLeast(0.6f)
            drawRect(
              color = pageEdgeToneLight.copy(alpha = 0.70f * p.edgeTurn),
              topLeft = Offset(paperStartX, safeTop),
              size = Size(highlightW, safeH),
            )
            drawRect(
              color = pageEdgeToneShadow.copy(alpha = 0.42f * p.edgeTurn),
              topLeft = Offset((paperEndX - shadowW).coerceAtLeast(paperStartX), safeTop),
              size = Size(shadowW, safeH),
            )
          }

          // Subtle stacked-page texture hairlines (restrained, crisp, never noisy)
          val grainMinPx = 2.4.dp.toPx()
          if (paperSpan > grainMinPx) {
            val grainAlpha =
              (0.085f * p.edgeTurn * smoothstep01(grainMinPx, grainMinPx * 2.0f, paperSpan))
                .coerceIn(0f, 0.09f)
            if (grainAlpha > 0.01f && safeH > 2.dp.toPx()) {
              val lineColor = pageEdgeToneShadow.copy(alpha = grainAlpha)
              val lineStroke = 0.35.dp.toPx()
              val lineTop = safeTop + 1.dp.toPx()
              val lineBot = (botPageY - pageCornerRy) - 1.dp.toPx()
              if (lineBot > lineTop) {
                val count =
                  if (paperSpan > 6.dp.toPx()) 4 else if (paperSpan > 3.5.dp.toPx()) 3 else 2
                for (i in 1..count) {
                  val t = i.toFloat() / (count + 1).toFloat()
                  val lx = paperStartX + paperSpan * t
                  drawLine(
                    color = lineColor,
                    start = Offset(lx, lineTop),
                    end = Offset(lx, lineBot),
                    strokeWidth = lineStroke,
                  )
                }
              }
            }
          }

          // Intentional overhang shading nestled directly under the protruding top & bottom hardcover shells
          val overhangShadowH = 1.0.dp.toPx().coerceAtMost(pageH * 0.07f)
          if (overhangShadowH > 0.3f) {
            val overhangShade =
              internalSeamInk.copy(alpha = (if (isDarkTheme) 0.18f else 0.085f) * p.edgeTurn)
            val insetX = pageCornerRx * 0.65f
            val spanInner = (paperSpan - insetX).coerceAtLeast(0f)
            val startInner = if (roundLeftSide) paperStartX + insetX else paperStartX
            if (spanInner > 0.5f) {
              drawRect(
                color = overhangShade,
                topLeft = Offset(startInner, topPageY),
                size = Size(spanInner, overhangShadowH),
              )
              drawRect(
                color = overhangShade,
                topLeft = Offset(startInner, botPageY - overhangShadowH),
                size = Size(spanInner, overhangShadowH),
              )
            }
          }
        }

        if (!p.isShowingBack) {
          // Far-side Back Cover Shell wrapping cleanly behind pages with matching outer corners
          if (backBoardW > 0.25f) {
            val backAnchorLeft =
              maxOf(p.bookLeftX + 0.5f, p.slabBackX - p.shellCornerRxEffective - backBoardW - 2f)
            backShellPath.rewind()
            backShellPath.addRoundRect(
              RoundRect(
                left = backAnchorLeft,
                top = topOuterY,
                right = p.slabBackX,
                bottom = botOuterY,
                topRightCornerRadius = shellRadius,
                bottomRightCornerRadius = shellRadius,
              )
            )
            drawPath(path = backShellPath, color = backBoardTone)
          }

          drawPagesBlock(roundLeftSide = false, roundRightSide = true)

          // Soft inner crease where pages tuck inside rear hardcover shell
          if (backBoardW > 0.25f && pageH > 2f) {
            drawLine(
              color =
                internalSeamInk.copy(alpha = (if (isDarkTheme) 0.16f else 0.08f) * p.edgeTurn),
              start = Offset(paperEndX, topPageY + pageCornerRy * 0.5f),
              end = Offset(paperEndX, botPageY - pageCornerRy * 0.5f),
              strokeWidth = 0.45.dp.toPx(),
            )
          }

          // Prominent Colored Front Cover Shell sweeping seamlessly behind Front's right rounded edge
          if (frontBoardW > 0.25f) {
            val tuckPx =
              minOf(p.shellCornerRxEffective + 1.5f, (p.frontProjectedWidthPx * 0.78f).coerceAtLeast(0f))
            frontShellPath.rewind()
            frontShellPath.addRoundRect(
              RoundRect(
                left = p.slabFrontX - tuckPx,
                top = topOuterY,
                right = p.slabFrontX + frontBoardW,
                bottom = botOuterY,
                topRightCornerRadius = shellRadius,
                bottomRightCornerRadius = shellRadius,
              )
            )
            drawPath(path = frontShellPath, brush = frontBoardBrush)
            drawPath(
              path = frontShellPath,
              color = Color.White.copy(alpha = (if (isDarkTheme) 0.10f else 0.15f) * p.edgeTurn),
              style = shellLipHighlightStroke,
            )
            if (pageH > 2f) {
              drawLine(
                color =
                  internalSeamInk.copy(alpha = (if (isDarkTheme) 0.18f else 0.10f) * p.edgeTurn),
                start = Offset(paperStartX, topOuterY + p.shellCornerRy * 0.35f),
                end = Offset(paperStartX, botOuterY - p.shellCornerRy * 0.35f),
                strokeWidth = 0.45.dp.toPx(),
              )
            }
          }
        } else {
          // Mirror geometry past 90°: Front cover shell on far left, recessed pages in center, Back cover shell meeting Verso
          if (frontBoardW > 0.25f) {
            val frontAnchorRight =
              minOf(p.bookRightX - 0.5f, p.slabFrontX + p.shellCornerRxEffective + frontBoardW + 2f)
            frontShellPath.rewind()
            frontShellPath.addRoundRect(
              RoundRect(
                left = p.slabFrontX,
                top = topOuterY,
                right = frontAnchorRight,
                bottom = botOuterY,
                topLeftCornerRadius = shellRadius,
                bottomLeftCornerRadius = shellRadius,
              )
            )
            drawPath(path = frontShellPath, brush = frontBoardBrush)
            drawPath(
              path = frontShellPath,
              color = Color.White.copy(alpha = (if (isDarkTheme) 0.10f else 0.15f) * p.edgeTurn),
              style = shellLipHighlightStroke,
            )
          }

          drawPagesBlock(roundLeftSide = true, roundRightSide = false)

          if (frontBoardW > 0.25f && pageH > 2f) {
            drawLine(
              color =
                internalSeamInk.copy(alpha = (if (isDarkTheme) 0.18f else 0.10f) * p.edgeTurn),
              start = Offset(paperStartX, topPageY + pageCornerRy * 0.5f),
              end = Offset(paperStartX, botPageY - pageCornerRy * 0.5f),
              strokeWidth = 0.45.dp.toPx(),
            )
          }

          if (backBoardW > 0.25f) {
            val tuckPx =
              minOf(p.shellCornerRxEffective + 1.5f, (p.backProjectedWidthPx * 0.78f).coerceAtLeast(0f))
            backShellPath.rewind()
            backShellPath.addRoundRect(
              RoundRect(
                left = p.slabBackX - backBoardW,
                top = topOuterY,
                right = p.slabBackX + tuckPx,
                bottom = botOuterY,
                topLeftCornerRadius = shellRadius,
                bottomLeftCornerRadius = shellRadius,
              )
            )
            drawPath(path = backShellPath, color = backBoardTone)
            drawPath(
              path = backShellPath,
              color = Color.White.copy(alpha = (if (isDarkTheme) 0.08f else 0.12f) * p.edgeTurn),
              style = shellLipHighlightStroke,
            )
            if (pageH > 2f) {
              drawLine(
                color =
                  internalSeamInk.copy(alpha = (if (isDarkTheme) 0.16f else 0.09f) * p.edgeTurn),
                start = Offset(paperEndX, topOuterY + p.shellCornerRy * 0.35f),
                end = Offset(paperEndX, botOuterY - p.shellCornerRy * 0.35f),
                strokeWidth = 0.45.dp.toPx(),
              )
            }
          }
        }
      }
    }

    // Front Cover Face (shadowElevation = 0f avoids HWUI RenderNode 3D dark artifacts)
    Box(
      modifier =
        Modifier.graphicsLayer {
          val p = projectionProvider()
          scaleX = p.combinedScale
          scaleY = p.combinedScale
          rotationY = p.frontRotationY
          cameraDistance = cameraDist
          translationX = p.frontTranslationX
          translationY = p.liftY
          shadowElevation = 0f
          shape = Book3dDefaults.FrontShape
          clip = false
          alpha = p.frontAlpha
        },
      contentAlignment = Alignment.Center,
    ) {
      Box(
        modifier =
          Modifier.onSizeChanged { measuredCoverSize = it }
            .clip(Book3dDefaults.FrontShape)
            .indication(interactionSource, ripple(bounded = true))
            .then(
              if (isSelected) {
                Modifier.border(1.5.dp, selectedBorderColor, Book3dDefaults.FrontShape)
              } else {
                Modifier
              }
            ),
      ) {
        BookCoverArtwork(
          title = title,
          author = author ?: "",
          isFavorite = false,
          coverUri = coverUrls.firstOrNull(),
          fallbackCoverUris = coverUrls.drop(1),
          compact = true,
          elevated = false,
          widthHintDp = 120.dp,
          contentScale = ContentScale.Fit,
          shape = Book3dDefaults.FrontShape,
          onCoverVisualAnalysisChanged = { coverVisualAnalysis = it },
          prioritizeAnalysis = prioritizeAnalysis,
          lazyAnalysisStaggerMs = lazyAnalysisStaggerMs,
          showPhotoSpineShade = true,
        )

        frontOverlay?.invoke(this, isShowingBack)
      }
    }

    // Back Face ("Verso") — unmounted at rest; cover-inspired miniature artwork with tactile paper tooth
    if (shouldMountBackFace) {
      val backWidthDp =
        if (measuredCoverSize.width > 0) with(density) { measuredCoverSize.width.toDp() }
        else Dp.Unspecified
      val backHeightDp =
        if (measuredCoverSize.height > 0) with(density) { measuredCoverSize.height.toDp() }
        else Dp.Unspecified
      val backSizeModifier =
        if (backWidthDp != Dp.Unspecified && backHeightDp != Dp.Unspecified) {
          Modifier.width(backWidthDp).height(backHeightDp)
        } else {
          Modifier.fillMaxSize()
        }

      BookBackCoverSurface(
        analysis = resolvedVisualAnalysis,
        renderPalette = backRenderPalette,
        publisherText = resolvedPublisherText,
        yearValue = yearValue,
        pagesText = pagesText,
        flipProgressProvider = { flipProgress.value },
        reduceMotion = reduceMotion,
        shape = Book3dDefaults.BackShape,
        authorText = resolvedAuthorText,
        editionSeedKey = editionSeedKey,
        modifier =
          backSizeModifier
            .graphicsLayer {
              val p = projectionProvider()
              scaleX = p.combinedScale
              scaleY = p.combinedScale
              rotationY = p.backRotationY
              cameraDistance = cameraDist
              translationX = p.backTranslationX
              translationY = p.liftY
              shadowElevation = 0f
              shape = Book3dDefaults.BackShape
              clip = true
              alpha = p.backAlpha
            }
            .then(if (testTag != null) Modifier.testTag("${testTag}_back_face") else Modifier),
      )
    }
  }
}
