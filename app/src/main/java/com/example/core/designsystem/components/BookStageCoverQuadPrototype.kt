package com.example.core.designsystem.components

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.Rect as AndroidRect
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.memory.MemoryCache
import coil.request.ImageRequest
import coil.size.Precision
import com.example.R
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.DipeRadii
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.LocalDipeCoverTokens
import com.example.core.designsystem.LocalDipeTypography
import com.example.core.model.AppThemeMode
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val MIN_QUAD_CONVEXITY_CROSS_PX2 = 0.05f
private const val MIN_QUAD_SIGNED_AREA_PX2 = 2.0f
private val PrototypeRecentCoverKeys = LruCache<String, MemoryCache.Key>(64)

@Immutable
data class BookStageCoverQuadPrototypeMetrics(
  val targetFaceRole: BookStageFaceRole,
  val isFaceVisible: Boolean,
  val hasValidHomography: Boolean,
  val quadSignedAreaPx2: Float,
  val facingRatio: Float,
  val renderedPhotoDrawable: Boolean,
  val renderedTypographicFallback: Boolean,
)

/**
 * Validates that [quad] is non-degenerate, clockwise in screen space (`X` right, `Y` down), and
 * strictly convex, then populates [outMatrix] via [Matrix.setPolyToPoly] mapping local cover bounds
 * `[0..sourceWidth, 0..sourceHeight]` onto `[topLeft, topRight, bottomRight, bottomLeft]`.
 *
 * Returns `false` for edge-on (`90°`/`270°`), back-facing (`180°` for front cover), collapsed, or
 * numerically singular quads so invalid matrices are never passed to `Canvas`.
 */
internal fun computeCoverQuadHomography(
  sourceWidth: Float,
  sourceHeight: Float,
  quad: BookStageQuad2D,
  outMatrix: Matrix,
  srcScratch: FloatArray,
  dstScratch: FloatArray,
  matrixValuesScratch: FloatArray,
): Boolean {
  if (!sourceWidth.isFinite() || !sourceHeight.isFinite()) return false
  if (sourceWidth <= 1f || sourceHeight <= 1f) return false

  val area = quad.signedScreenArea()
  if (!area.isFinite() || area <= MIN_QUAD_SIGNED_AREA_PX2) return false

  val tl = quad.topLeft
  val tr = quad.topRight
  val br = quad.bottomRight
  val bl = quad.bottomLeft
  if (!tl.x.isFinite() || !tl.y.isFinite() ||
    !tr.x.isFinite() || !tr.y.isFinite() ||
    !br.x.isFinite() || !br.y.isFinite() ||
    !bl.x.isFinite() || !bl.y.isFinite()
  ) {
    return false
  }

  // Strictly convex clockwise check in screen coordinates (X right, Y down)
  val c0 = (tr.x - tl.x) * (br.y - tr.y) - (tr.y - tl.y) * (br.x - tr.x)
  val c1 = (br.x - tr.x) * (bl.y - br.y) - (br.y - tr.y) * (bl.x - br.x)
  val c2 = (bl.x - br.x) * (tl.y - bl.y) - (bl.y - br.y) * (tl.x - bl.x)
  val c3 = (tl.x - bl.x) * (tr.y - tl.y) - (tl.y - bl.y) * (tr.x - tl.x)
  if (c0 <= MIN_QUAD_CONVEXITY_CROSS_PX2 ||
    c1 <= MIN_QUAD_CONVEXITY_CROSS_PX2 ||
    c2 <= MIN_QUAD_CONVEXITY_CROSS_PX2 ||
    c3 <= MIN_QUAD_CONVEXITY_CROSS_PX2
  ) {
    return false
  }

  srcScratch[0] = 0f
  srcScratch[1] = 0f
  srcScratch[2] = sourceWidth
  srcScratch[3] = 0f
  srcScratch[4] = sourceWidth
  srcScratch[5] = sourceHeight
  srcScratch[6] = 0f
  srcScratch[7] = sourceHeight

  dstScratch[0] = tl.x
  dstScratch[1] = tl.y
  dstScratch[2] = tr.x
  dstScratch[3] = tr.y
  dstScratch[4] = br.x
  dstScratch[5] = br.y
  dstScratch[6] = bl.x
  dstScratch[7] = bl.y

  outMatrix.reset()
  if (!outMatrix.setPolyToPoly(srcScratch, 0, dstScratch, 0, 4)) {
    return false
  }
  outMatrix.getValues(matrixValuesScratch)
  for (v in matrixValuesScratch) {
    if (!v.isFinite()) return false
  }
  return true
}

/**
 * Populates [outSrcRect] and [outDstRect] preserving the intrinsic aspect ratio of an image of
 * size [intrinsicW] x [intrinsicH] inside a cover surface of [coverW] x [coverH].
 */
internal fun computeCoverImagePlacement(
  intrinsicW: Int,
  intrinsicH: Int,
  coverW: Float,
  coverH: Float,
  contentScale: ContentScale,
  outSrcRect: AndroidRect,
  outDstRect: RectF,
) {
  if (intrinsicW <= 0 || intrinsicH <= 0 || coverW <= 0f || coverH <= 0f) {
    outSrcRect.set(0, 0, max(1, intrinsicW), max(1, intrinsicH))
    outDstRect.set(0f, 0f, max(1f, coverW), max(1f, coverH))
    return
  }
  if (contentScale == ContentScale.Fit) {
    val scale = min(coverW / intrinsicW.toFloat(), coverH / intrinsicH.toFloat())
    val drawW = intrinsicW * scale
    val drawH = intrinsicH * scale
    val left = (coverW - drawW) * 0.5f
    val top = (coverH - drawH) * 0.5f
    outSrcRect.set(0, 0, intrinsicW, intrinsicH)
    outDstRect.set(left, top, left + drawW, top + drawH)
  } else {
    // Default Crop: fill cover plane while preserving original photo aspect ratio via center-crop
    val scale = max(coverW / intrinsicW.toFloat(), coverH / intrinsicH.toFloat())
    val visibleSrcW = (coverW / scale).coerceAtMost(intrinsicW.toFloat())
    val visibleSrcH = (coverH / scale).coerceAtMost(intrinsicH.toFloat())
    val srcLeft = ((intrinsicW - visibleSrcW) * 0.5f).roundToInt().coerceIn(0, intrinsicW - 1)
    val srcTop = ((intrinsicH - visibleSrcH) * 0.5f).roundToInt().coerceIn(0, intrinsicH - 1)
    val srcRight = (srcLeft + visibleSrcW.roundToInt()).coerceIn(srcLeft + 1, intrinsicW)
    val srcBottom = (srcTop + visibleSrcH.roundToInt()).coerceIn(srcTop + 1, intrinsicH)
    outSrcRect.set(srcLeft, srcTop, srcRight, srcBottom)
    outDstRect.set(0f, 0f, coverW, coverH)
  }
}

private fun populateBookCoverAndroidRoundedPath(
  widthPx: Float,
  heightPx: Float,
  spineRadiusPx: Float,
  foreRadiusPx: Float,
  mirrorHorizontally: Boolean,
  outPath: AndroidPath,
  outRect: RectF,
  radiiScratch: FloatArray,
) {
  val leftR = if (mirrorHorizontally) foreRadiusPx else spineRadiusPx
  val rightR = if (mirrorHorizontally) spineRadiusPx else foreRadiusPx
  radiiScratch[0] = leftR
  radiiScratch[1] = leftR
  radiiScratch[2] = rightR
  radiiScratch[3] = rightR
  radiiScratch[4] = rightR
  radiiScratch[5] = rightR
  radiiScratch[6] = leftR
  radiiScratch[7] = leftR
  outPath.reset()
  outRect.set(0f, 0f, widthPx, heightPx)
  outPath.addRoundRect(outRect, radiiScratch, AndroidPath.Direction.CW)
}

/**
 * Isolated Stage 1B.1 technical prototype validating 2D Libris cover rendering (Coil real photo
 * artwork or typographic cloth fallback) onto a single perspective-projected quad from Stage 1A
 * ([BookStage3dProjection]).
 *
 * Uses a direct [Matrix.setPolyToPoly] homography on `nativeCanvas` combined with local rounded-path
 * clipping and zero nested `RenderNode`s so perspective projection and aspect ratio remain
 * faithful across API 24+ and hardware acceleration.
 *
 * Do NOT integrate into Book Detail yet.
 */
@Composable
fun BookStageCoverQuadPrototype(
  title: String,
  author: String,
  modifier: Modifier = Modifier,
  coverUri: String? = null,
  fallbackCoverUris: List<String> = emptyList(),
  isFavorite: Boolean = false,
  totalPages: Int? = 320,
  pose: BookStage3dPose = BookStage3dPose(),
  targetFaceRole: BookStageFaceRole = BookStageFaceRole.FRONT_COVER,
  coverWidthDp: Dp = 156.dp,
  contentScale: ContentScale = ContentScale.Crop,
  showQuadDebugOverlay: Boolean = false,
  testTag: String? = null,
  onMetricsUpdated: ((BookStageCoverQuadPrototypeMetrics) -> Unit)? = null,
) {
  val context = LocalContext.current
  val density = LocalDensity.current
  val coverTokens = LocalDipeCoverTokens.current
  val typography = LocalDipeTypography.current
  val textMeasurer = rememberTextMeasurer()
  val outlineBorderColor = MaterialTheme.colorScheme.outlineVariant
  val loadingBackdropColor = MaterialTheme.colorScheme.surfaceContainerLow
  val coverCd = stringResource(R.string.cd_book_cover, title)

  val palette = remember(title, author, coverTokens) {
    coverTokens.paletteFor(title = title, author = author)
  }

  val candidateUris = remember(coverUri, fallbackCoverUris) {
    (listOfNotNull(coverUri?.takeIf { it.isNotBlank() }) + fallbackCoverUris.filter { it.isNotBlank() })
      .distinct()
  }
  var rejectedUris by remember(candidateUris.firstOrNull()) { mutableStateOf(emptySet<String>()) }
  val activeUri = candidateUris.firstOrNull { it !in rejectedUris }

  val targetWidthPx = remember(coverWidthDp, density) {
    with(density) { coverWidthDp.roundToPx() }.coerceIn(120, 1600)
  }
  val targetHeightPx = (targetWidthPx * 3) / 2

  val imageRequest = remember(activeUri, context, targetWidthPx, targetHeightPx) {
    activeUri?.let { raw ->
      val data: Any = when {
        raw.startsWith("http://") || raw.startsWith("https://") -> raw
        raw.startsWith("content://") || raw.startsWith("file://") -> android.net.Uri.parse(raw)
        raw.startsWith("/") -> File(raw)
        else -> raw
      }
      val cacheKey = "${raw}#${targetWidthPx}x${targetHeightPx}"
      val fallbackCachedKey = PrototypeRecentCoverKeys.get(raw)
      ImageRequest.Builder(context)
        .data(data)
        .size(targetWidthPx, targetHeightPx)
        .precision(Precision.INEXACT)
        .memoryCacheKey(cacheKey)
        .apply {
          if (fallbackCachedKey != null && fallbackCachedKey.key != cacheKey) {
            placeholderMemoryCacheKey(fallbackCachedKey)
          }
        }
        .crossfade(false)
        .build()
    }
  }
  val painter = imageRequest?.let { rememberAsyncImagePainter(model = it) }
  val painterState = painter?.state
  val isInvalidRemotePlaceholder =
    if (painterState is AsyncImagePainter.State.Success && activeUri?.startsWith("http") == true) {
      val drawable = painterState.result.drawable
      val w = drawable.intrinsicWidth
      val h = drawable.intrinsicHeight
      (w in 1..48) || (h in 1..48)
    } else {
      false
    }

  LaunchedEffect(activeUri, painterState, isInvalidRemotePlaceholder) {
    if (activeUri != null && painterState is AsyncImagePainter.State.Success && !isInvalidRemotePlaceholder) {
      painterState.result.memoryCacheKey?.let { key ->
        PrototypeRecentCoverKeys.put(activeUri, key)
      }
    } else if (activeUri != null && (painterState is AsyncImagePainter.State.Error || isInvalidRemotePlaceholder)) {
      if (activeUri !in rejectedUris) {
        rejectedUris = rejectedUris + activeUri
      }
    }
  }

  val loadedDrawable: Drawable? =
    if (painterState is AsyncImagePainter.State.Success && !isInvalidRemotePlaceholder) {
      painterState.result.drawable
    } else {
      null
    }
  val isPhotoLoading =
    activeUri != null &&
      (painterState is AsyncImagePainter.State.Empty || painterState is AsyncImagePainter.State.Loading)
  val showTypographicFallback = activeUri == null || (!isPhotoLoading && loadedDrawable == null)

  val coverAspectRatio = remember(loadedDrawable, contentScale) {
    if (contentScale == ContentScale.Fit && loadedDrawable != null) {
      val w = loadedDrawable.intrinsicWidth
      val h = loadedDrawable.intrinsicHeight
      if (w > 0 && h > 0) (w.toFloat() / h.toFloat()).coerceIn(0.35f, 2.0f) else 2f / 3f
    } else {
      2f / 3f
    }
  }

  // Reusable scratch objects (zero allocations during onDraw)
  val homographyMatrix = remember { Matrix() }
  val srcPointsScratch = remember { FloatArray(8) }
  val dstPointsScratch = remember { FloatArray(8) }
  val matrixValuesScratch = remember { FloatArray(9) }
  val localRoundedPath = remember { AndroidPath() }
  val localRectF = remember { RectF() }
  val cornerRadiiScratch = remember { FloatArray(8) }
  val srcCropRect = remember { AndroidRect() }
  val dstDrawRect = remember { RectF() }
  val prevDrawableBounds = remember { AndroidRect() }
  val bitmapPaint = remember {
    Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
      isDither = true
    }
  }
  val borderPaint = remember(outlineBorderColor, density) {
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = with(density) { 0.75.dp.toPx() }
      color = outlineBorderColor.toArgb()
    }
  }
  val debugOutlinePath = remember { Path() }

  val spineRadiusPx = remember(density) { with(density) { DipeRadii.coverSpine.toPx() } }
  val foreRadiusPx = remember(density) { with(density) { DipeRadii.coverForeEdge.toPx() } }

  BoxWithConstraints(
    modifier =
      modifier
        .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
        .semantics { contentDescription = coverCd },
    contentAlignment = Alignment.Center,
  ) {
    val coverW = with(density) { coverWidthDp.toPx() }.coerceAtLeast(1f)
    val coverH = (coverW / coverAspectRatio).coerceAtLeast(1f)
    val thicknessPx = remember(coverW, totalPages, density) {
      calculateStageBookThicknessPx(
        coverWidthPx = coverW,
        totalPages = totalPages,
        densityScale = density.density,
      )
    }
    val stageW =
      if (constraints.hasBoundedWidth && constraints.maxWidth > 0) {
        constraints.maxWidth.toFloat()
      } else {
        coverW * 1.5f
      }
    val stageH =
      if (constraints.hasBoundedHeight && constraints.maxHeight > 0) {
        constraints.maxHeight.toFloat()
      } else {
        coverH * 1.35f
      }

    val projection =
      remember(coverW, coverH, thicknessPx, pose, stageW, stageH) {
        calculateBookStage3dProjection(
          widthPx = coverW,
          heightPx = coverH,
          thicknessPx = thicknessPx,
          pose = pose,
          centerX = stageW * 0.5f,
          centerY = stageH * 0.5f,
        )
      }
    val targetFace =
      remember(projection, targetFaceRole) {
        projection.faces.firstOrNull { it.role == targetFaceRole } ?: projection.frontFace
      }

    val mirrorRoundedCorners = targetFace.role == BookStageFaceRole.BACK_COVER
    remember(coverW, coverH, spineRadiusPx, foreRadiusPx, mirrorRoundedCorners) {
      populateBookCoverAndroidRoundedPath(
        widthPx = coverW,
        heightPx = coverH,
        spineRadiusPx = spineRadiusPx,
        foreRadiusPx = foreRadiusPx,
        mirrorHorizontally = mirrorRoundedCorners,
        outPath = localRoundedPath,
        outRect = localRectF,
        radiiScratch = cornerRadiiScratch,
      )
    }

    val isHomographyValid =
      remember(coverW, coverH, targetFace) {
        targetFace.isVisible &&
          computeCoverQuadHomography(
            sourceWidth = coverW,
            sourceHeight = coverH,
            quad = targetFace.quad,
            outMatrix = homographyMatrix,
            srcScratch = srcPointsScratch,
            dstScratch = dstPointsScratch,
            matrixValuesScratch = matrixValuesScratch,
          )
      }

    // Measure typographic text layouts only when typographic fallback is active
    val typographicLayouts =
      remember(
        showTypographicFallback,
        title,
        author,
        coverW,
        coverH,
        typography,
        density,
      ) {
        if (!showTypographicFallback) {
          null
        } else {
          val padStart = coverW * 0.14f
          val padEnd = coverW * 0.11f
          val textMaxW = (coverW - padStart - padEnd).roundToInt().coerceAtLeast(1)
          val titleStyle =
            if (coverW < with(density) { 140.dp.toPx() }) {
              typography.bookCoverTitle.copy(fontSize = 13.5.sp, lineHeight = 17.sp)
            } else {
              typography.bookCoverTitle
            }
          val authorStyle =
            if (coverW < with(density) { 140.dp.toPx() }) {
              typography.bookCoverAuthor.copy(fontSize = 8.5.sp, letterSpacing = 0.9.sp)
            } else {
              typography.bookCoverAuthor
            }
          val titleLayout =
            textMeasurer.measure(
              text = AnnotatedString(title),
              style = titleStyle,
              overflow = TextOverflow.Ellipsis,
              maxLines = 4,
              constraints = Constraints(maxWidth = textMaxW),
            )
          val authorLayout =
            textMeasurer.measure(
              text = AnnotatedString(author.uppercase()),
              style = authorStyle,
              overflow = TextOverflow.Ellipsis,
              maxLines = 2,
              constraints = Constraints(maxWidth = textMaxW),
            )
          titleLayout to authorLayout
        }
      }

    LaunchedEffect(
      targetFace,
      isHomographyValid,
      loadedDrawable,
      showTypographicFallback,
    ) {
      onMetricsUpdated?.invoke(
        BookStageCoverQuadPrototypeMetrics(
          targetFaceRole = targetFace.role,
          isFaceVisible = targetFace.isVisible,
          hasValidHomography = isHomographyValid,
          quadSignedAreaPx2 = targetFace.quad.signedScreenArea(),
          facingRatio = targetFace.facingRatio,
          renderedPhotoDrawable = targetFace.isVisible && isHomographyValid && loadedDrawable != null,
          renderedTypographicFallback =
            targetFace.isVisible && isHomographyValid && loadedDrawable == null && showTypographicFallback,
        ),
      )
    }

    Canvas(
      modifier =
        with(density) {
          Modifier.width(stageW.toDp()).height(stageH.toDp())
        },
    ) {
      if (isHomographyValid) {
        drawIntoCanvas { canvas ->
          val native = canvas.nativeCanvas
          native.save()
          native.concat(homographyMatrix)
          native.clipPath(localRoundedPath)

          when {
            loadedDrawable != null -> {
              val bmp =
                (loadedDrawable as? BitmapDrawable)?.bitmap?.takeIf {
                  !it.isRecycled &&
                    (native.isHardwareAccelerated ||
                      Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
                      it.config != Bitmap.Config.HARDWARE)
                }

              if (bmp != null) {
                if (contentScale == ContentScale.Fit) {
                  drawRect(color = loadingBackdropColor, size = Size(coverW, coverH))
                }
                computeCoverImagePlacement(
                  intrinsicW = bmp.width,
                  intrinsicH = bmp.height,
                  coverW = coverW,
                  coverH = coverH,
                  contentScale = contentScale,
                  outSrcRect = srcCropRect,
                  outDstRect = dstDrawRect,
                )
                native.drawBitmap(bmp, srcCropRect, dstDrawRect, bitmapPaint)
              } else {
                if (contentScale == ContentScale.Fit) {
                  drawRect(color = loadingBackdropColor, size = Size(coverW, coverH))
                }
                computeCoverImagePlacement(
                  intrinsicW = loadedDrawable.intrinsicWidth,
                  intrinsicH = loadedDrawable.intrinsicHeight,
                  coverW = coverW,
                  coverH = coverH,
                  contentScale = contentScale,
                  outSrcRect = srcCropRect,
                  outDstRect = dstDrawRect,
                )
                prevDrawableBounds.set(loadedDrawable.bounds)
                // Draw generic Drawable (e.g. VectorDrawable / ColorDrawable) scaled to preserve aspect ratio
                val scaleX = coverW / max(1, loadedDrawable.intrinsicWidth).toFloat()
                val scaleY = coverH / max(1, loadedDrawable.intrinsicHeight).toFloat()
                val fitScale =
                  if (contentScale == ContentScale.Fit) min(scaleX, scaleY) else max(scaleX, scaleY)
                val targetDrawW =
                  if (loadedDrawable.intrinsicWidth > 0) loadedDrawable.intrinsicWidth * fitScale else coverW
                val targetDrawH =
                  if (loadedDrawable.intrinsicHeight > 0) loadedDrawable.intrinsicHeight * fitScale else coverH
                val drawLeft = ((coverW - targetDrawW) * 0.5f).roundToInt()
                val drawTop = ((coverH - targetDrawH) * 0.5f).roundToInt()
                loadedDrawable.setBounds(
                  drawLeft,
                  drawTop,
                  drawLeft + targetDrawW.roundToInt().coerceAtLeast(1),
                  drawTop + targetDrawH.roundToInt().coerceAtLeast(1),
                )
                loadedDrawable.draw(native)
                loadedDrawable.bounds = prevDrawableBounds
              }
            }
            isPhotoLoading -> {
              drawRect(color = loadingBackdropColor, size = Size(coverW, coverH))
            }
            typographicLayouts != null -> {
              drawTypographicCoverSurface(
                coverW = coverW,
                coverH = coverH,
                palette = palette,
                isFavorite = isFavorite,
                favoriteRibbonColor = coverTokens.favoriteRibbon,
                pageEdgeLight = coverTokens.pageEdgeLight,
                pageEdgeShadow = coverTokens.pageEdgeShadow,
                titleLayout = typographicLayouts.first,
                authorLayout = typographicLayouts.second,
              )
            }
          }

          if (isFavorite && loadedDrawable != null) {
            drawFavoriteRibbon(
              coverW = coverW,
              ribbonColor = coverTokens.favoriteRibbon,
            )
          }

          if (showTypographicFallback || loadedDrawable == null) {
            native.drawPath(localRoundedPath, borderPaint)
          }

          native.restore()
        }
      }

      if (showQuadDebugOverlay) {
        val q = targetFace.quad
        debugOutlinePath.reset()
        debugOutlinePath.moveTo(q.topLeft.x, q.topLeft.y)
        debugOutlinePath.lineTo(q.topRight.x, q.topRight.y)
        debugOutlinePath.lineTo(q.bottomRight.x, q.bottomRight.y)
        debugOutlinePath.lineTo(q.bottomLeft.x, q.bottomLeft.y)
        debugOutlinePath.close()

        val wireframeColor = if (isHomographyValid) Color(0xFF2E7D32) else Color(0xFFC62828)
        drawPath(
          path = debugOutlinePath,
          color = wireframeColor,
          style = Stroke(width = 1.5.dp.toPx()),
        )
        val dotRadius = 3.5.dp.toPx()
        drawCircle(color = Color(0xFFE53935), radius = dotRadius, center = q.topLeft)
        drawCircle(color = Color(0xFF1E88E5), radius = dotRadius, center = q.topRight)
        drawCircle(color = Color(0xFF43A047), radius = dotRadius, center = q.bottomRight)
        drawCircle(color = Color(0xFFFB8C00), radius = dotRadius, center = q.bottomLeft)
      }
    }
  }
}

private fun DrawScope.drawFavoriteRibbon(
  coverW: Float,
  ribbonColor: Color,
  endInsetPx: Float = 13.dp.toPx(),
) {
  val isTiny = coverW < 92.dp.toPx()
  val rWidth = (if (isTiny) 5.dp else 8.dp).toPx()
  val rHeight = (if (isTiny) 14.dp else 23.dp).toPx()
  val rEnd = if (isTiny) 6.dp.toPx() else endInsetPx
  val rRight = coverW - rEnd
  val rLeft = rRight - rWidth
  val rMid = (rLeft + rRight) * 0.5f
  val notch = (if (isTiny) 2.5.dp else 3.5.dp).toPx()
  val ribbon = Path().apply {
    moveTo(rLeft, 0f)
    lineTo(rRight, 0f)
    lineTo(rRight, rHeight)
    lineTo(rMid, rHeight - notch)
    lineTo(rLeft, rHeight)
    close()
  }
  drawPath(path = ribbon, color = ribbonColor)
}

private fun DrawScope.drawTypographicCoverSurface(
  coverW: Float,
  coverH: Float,
  palette: com.example.core.designsystem.DipeCoverPaletteEntry,
  isFavorite: Boolean,
  favoriteRibbonColor: Color,
  pageEdgeLight: Color,
  pageEdgeShadow: Color,
  titleLayout: androidx.compose.ui.text.TextLayoutResult,
  authorLayout: androidx.compose.ui.text.TextLayoutResult,
) {
  val coverSize = Size(coverW, coverH)
  drawRect(color = palette.clothColor, size = coverSize)

  val spineShade =
    Brush.horizontalGradient(
      0.0f to palette.clothShade,
      0.07f to palette.clothHighlight,
      0.11f to Color.Transparent,
      startX = 0f,
      endX = coverW,
    )
  drawRect(brush = spineShade, size = coverSize)

  val isTiny = coverW < 92.dp.toPx()
  val pageEdgeWidth = if (isTiny) 0f else 3.dp.toPx()
  val pageEdgeLeft = coverW - pageEdgeWidth
  if (pageEdgeWidth > 0f) {
    drawRect(
      color = pageEdgeLight,
      topLeft = Offset(pageEdgeLeft, 2.dp.toPx()),
      size = Size(pageEdgeWidth, (coverH - 4.dp.toPx()).coerceAtLeast(0f)),
    )
    drawLine(
      color = pageEdgeShadow,
      start = Offset(pageEdgeLeft, 1.dp.toPx()),
      end = Offset(pageEdgeLeft, coverH - 1.dp.toPx()),
      strokeWidth = 0.75.dp.toPx(),
    )
  }

  val spineX = coverW * 0.085f
  drawLine(
    color = palette.spineCreasePrimary,
    start = Offset(spineX, 0f),
    end = Offset(spineX, coverH),
    strokeWidth = 1.dp.toPx(),
  )
  drawLine(
    color = palette.spineCreaseSecondary,
    start = Offset(spineX + 2.5.dp.toPx(), 0f),
    end = Offset(spineX + 2.5.dp.toPx(), coverH),
    strokeWidth = 0.75.dp.toPx(),
  )

  val frameInset = if (isTiny) 0f else 7.dp.toPx()
  if (frameInset > 0f) {
    val frameLeft = spineX + frameInset
    val frameRight = pageEdgeLeft - frameInset
    val frameW = (frameRight - frameLeft).coerceAtLeast(0f)
    val frameH = (coverH - frameInset * 2f).coerceAtLeast(0f)
    if (frameW > 0f && frameH > 0f) {
      drawRect(
        color = palette.frameBorderColor,
        topLeft = Offset(frameLeft, frameInset),
        size = Size(frameW, frameH),
        style = Stroke(width = 0.75.dp.toPx()),
      )
    }
  }

  if (isFavorite) {
    drawFavoriteRibbon(
      coverW = coverW,
      ribbonColor = favoriteRibbonColor,
      endInsetPx = pageEdgeWidth + 13.dp.toPx(),
    )
  }

  val padStart = coverW * 0.14f
  val padTop = coverH * 0.095f
  val padBottom = coverH * 0.095f
  drawText(
    textLayoutResult = titleLayout,
    color = palette.onCloth,
    topLeft = Offset(padStart, padTop),
  )

  val authorTop = (coverH - padBottom - authorLayout.size.height).coerceAtLeast(padTop + titleLayout.size.height + 8.dp.toPx())
  val ruleY = (authorTop - 6.dp.toPx()).coerceAtLeast(padTop + titleLayout.size.height + 2.dp.toPx())
  val ruleW = if (coverW < 140.dp.toPx()) 18.dp.toPx() else 24.dp.toPx()
  drawRect(
    color = palette.ruleColor,
    topLeft = Offset(padStart, ruleY),
    size = Size(ruleW, 0.75.dp.toPx()),
  )
  drawText(
    textLayoutResult = authorLayout,
    color = palette.authorColor,
    topLeft = Offset(padStart, authorTop),
  )
}

/**
 * Standalone interactive-by-preset validation harness for Stage 1B.1 visual inspection.
 * Not wired into navigation or Book Detail.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BookStageCoverQuadPrototypeHarness(
  title: String = "Grande Sertão: Veredas",
  author: String = "João Guimarães Rosa",
  coverUri: String? = null,
  modifier: Modifier = Modifier,
) {
  val presets = remember {
    listOf(
      "0° / 0°" to BookStage3dPose(0f, 0f),
      "-28° / +15°" to BookStage3dPose(-28f, 15f),
      "+35° / -15°" to BookStage3dPose(35f, -15f),
      "90° / 0°" to BookStage3dPose(90f, 0f),
      "180° / 0°" to BookStage3dPose(180f, 0f),
      "270° / 0°" to BookStage3dPose(270f, 0f),
    )
  }
  var selectedPresetIndex by remember { mutableStateOf(1) }
  var showDebugOverlay by remember { mutableStateOf(true) }
  var metrics by remember { mutableStateOf<BookStageCoverQuadPrototypeMetrics?>(null) }

  val activePose = presets[selectedPresetIndex].second

  Column(
    modifier =
      modifier
        .fillMaxWidth()
        .background(MaterialTheme.colorScheme.surface)
        .padding(DipeSpacing.md),
    verticalArrangement = Arrangement.spacedBy(DipeSpacing.compact),
  ) {
    Surface(
      tonalElevation = 1.dp,
      modifier = Modifier.fillMaxWidth().height(290.dp),
    ) {
      Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
      ) {
        BookStageCoverQuadPrototype(
          title = title,
          author = author,
          coverUri = coverUri,
          isFavorite = true,
          pose = activePose,
          showQuadDebugOverlay = showDebugOverlay,
          coverWidthDp = 152.dp,
          modifier = Modifier.fillMaxSize(),
          testTag = "prototype_cover_quad",
          onMetricsUpdated = { metrics = it },
        )
      }
    }

    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
      verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
    ) {
      presets.forEachIndexed { index, (label, _) ->
        FilterChip(
          selected = index == selectedPresetIndex,
          onClick = { selectedPresetIndex = index },
          label = { Text(label) },
        )
      }
      FilterChip(
        selected = showDebugOverlay,
        onClick = { showDebugOverlay = !showDebugOverlay },
        label = { Text("Wireframe") },
      )
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      val m = metrics
      Text(
        text =
          if (m == null) "Aguardando projeção..."
          else "Face=${m.targetFaceRole.name} | visível=${m.isFaceVisible} | homografia=${m.hasValidHomography} | área=${m.quadSignedAreaPx2.roundToInt()}px²",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Preview(showBackground = true)
@Composable
private fun BookStageCoverQuadPrototype3QuarterPreview() {
  DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
    Box(modifier = Modifier.width(320.dp).height(320.dp)) {
      BookStageCoverQuadPrototype(
        title = "Dom Casmurro",
        author = "Machado de Assis",
        isFavorite = true,
        pose = BookStage3dPose(-28f, 15f),
        showQuadDebugOverlay = true,
        modifier = Modifier.fillMaxSize(),
      )
    }
  }
}

@Preview(showBackground = true)
@Composable
private fun BookStageCoverQuadPrototypeHarnessPreview() {
  DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
    BookStageCoverQuadPrototypeHarness()
  }
}
