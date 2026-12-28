package com.example.core.designsystem.components

import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.imageLoader
import coil.memory.MemoryCache
import coil.request.ImageRequest
import coil.size.Precision
import com.example.R
import com.example.core.designsystem.DipeRadii
import com.example.core.designsystem.DipeTypographyExtensions
import com.example.core.designsystem.LibronFontFamily
import com.example.core.designsystem.LocalDipeCoverTokens
import com.example.core.designsystem.LocalDipeTypography
import com.example.core.designsystem.LoraFontFamily
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * C1 first-frame readiness: the book is only presented once its appearance is
 * final. While a photo cover is still loading or its visual analysis (the
 * source of spine, back-cover and headband colors) has not settled, the stage
 * draws nothing instead of showing provisional typographic-palette materials
 * that swap to the photo palette a few frames later.
 */
internal enum class StagePhotoAnalysisState {
  /** Analysis not settled yet; materials would still be provisional. */
  PENDING,

  /** Photo analysis resolved (cache or fresh); materials are final. */
  RESOLVED,

  /** No photo analysis will come (load failed / extraction failed); the
   * typographic appearance is the final one. */
  UNAVAILABLE,
}

/**
 * Whether the analysis outcome is final for the active URI. [UNAVAILABLE]
 * only counts once the load has actually settled (error / rejected
 * placeholder / extraction failure on the final drawable); an unavailable
 * flag raised mid-load must never open the gate with provisional materials.
 */
internal fun isStageFirstFrameReady(
  hasActiveCoverUri: Boolean,
  hasPresentableCover: Boolean,
  isPhotoLoading: Boolean,
  analysisState: StagePhotoAnalysisState,
  isAnalysisSettled: Boolean,
): Boolean =
  when {
    !hasActiveCoverUri -> true
    // Presentable cover (cached bitmap or stage decode): final only with
    // the resolved photo palette, or with a settled extraction failure
    // whose typographic-derived materials are the final ones. A transient
    // UNAVAILABLE raised while the stage decode is still loading does not
    // open the gate.
    hasPresentableCover ->
      analysisState == StagePhotoAnalysisState.RESOLVED ||
        (analysisState == StagePhotoAnalysisState.UNAVAILABLE && isAnalysisSettled)
    // No cover to present: only the settled typographic fallback is final.
    !isPhotoLoading ->
      analysisState == StagePhotoAnalysisState.UNAVAILABLE && isAnalysisSettled
    else -> false
  }

/** Next step of the photo-analysis state machine for the active URI. */
internal enum class StagePhotoAnalysisAction {
  /** Keep the current settled outcome; never re-analyze a new drawable
   * identity for the same URI, so materials cannot swap after presenting. */
  KEEP_SETTLED,

  /** Analyze the presentable drawable now. With a warm cached bitmap and a
   * cold analysis this runs on the cached bitmap instead of waiting for
   * the stage-size decode, so the gate opens already at the final colors. */
  ANALYZE_PRESENTABLE,

  /** Load settled without a cover: typographic appearance is final. */
  SETTLE_UNAVAILABLE,

  /** Still loading with nothing presentable: stay pending, gate closed. */
  WAIT_PENDING,
}

internal fun stagePhotoAnalysisAction(
  hasActiveCoverUri: Boolean,
  analysisState: StagePhotoAnalysisState,
  isAnalysisSettled: Boolean,
  hasPresentableCover: Boolean,
  isPhotoLoading: Boolean,
  hasResolvedPhotoAnalysis: Boolean,
): StagePhotoAnalysisAction =
  when {
    !hasActiveCoverUri -> StagePhotoAnalysisAction.SETTLE_UNAVAILABLE
    analysisState == StagePhotoAnalysisState.RESOLVED && hasResolvedPhotoAnalysis ->
      StagePhotoAnalysisAction.KEEP_SETTLED
    analysisState == StagePhotoAnalysisState.UNAVAILABLE && isAnalysisSettled ->
      StagePhotoAnalysisAction.KEEP_SETTLED
    // Presentable is not settled: a cached bitmap during Loading is
    // analyzed, never treated as "load settled without a cover".
    hasPresentableCover -> StagePhotoAnalysisAction.ANALYZE_PRESENTABLE
    !isPhotoLoading -> StagePhotoAnalysisAction.SETTLE_UNAVAILABLE
    else -> StagePhotoAnalysisAction.WAIT_PENDING
  }

/** Outcome of one analysis attempt, as (state, settled). */
internal fun stagePhotoAnalysisAfterAttempt(
  analysisResolved: Boolean,
  isPhotoLoading: Boolean,
): Pair<StagePhotoAnalysisState, Boolean> =
  when {
    analysisResolved -> StagePhotoAnalysisState.RESOLVED to true
    // Extraction failed on a cached bitmap while the stage decode is still
    // loading: not final yet, the stage drawable gets its attempt and the
    // gate stays closed meanwhile.
    isPhotoLoading -> StagePhotoAnalysisState.PENDING to false
    else -> StagePhotoAnalysisState.UNAVAILABLE to true
  }

@Immutable
data class BookStage3dMetrics(
  val pose: BookStage3dPose,
  val thicknessPx: Float,
  val visibleFaceRoles: Set<BookStageFaceRole>,
  val isFrontHomographyValid: Boolean,
  val isBackHomographyValid: Boolean,
  val visibleSpineSegmentCount: Int,
  val shadowMetrics: BookStageShadowMetrics,
  val renderedPhotoFrontCover: Boolean,
  val renderedTypographicFrontCover: Boolean,
  val backArtworkFamily: BackArtworkDesignFamily,
  val formationProgress: Float = 1f,
)

/**
 * Reusable projection holder for the draw phase (rotation refinement stages 1-2).
 *
 * The pose is read inside the Canvas draw block, so camera state changes invalidate
 * only drawing, never composition. This holder recomputes the projection at most
 * once per draw and only when an input actually changed; identical inputs (idle
 * redraws, unrelated recompositions) reuse the previous projection instance.
 */
private class StageProjectionCache {
  private var cached: BookStage3dProjection? = null
  private var coverW: Float = Float.NaN
  private var coverH: Float = Float.NaN
  private var thicknessPx: Float = Float.NaN
  private var pose: BookStage3dPose? = null
  private var stageW: Float = Float.NaN
  private var stageH: Float = Float.NaN
  private var boardOverhangPx: Float = Float.NaN
  private var frontBoardTargetPx: Float = Float.NaN
  private var backBoardTargetPx: Float = Float.NaN
  private var shadowGapPx: Float = Float.NaN
  private var spineRadiusPx: Float = Float.NaN
  private var foreRadiusPx: Float = Float.NaN
  private var formationProgress: Float = Float.NaN

  fun projection(
    coverW: Float,
    coverH: Float,
    thicknessPx: Float,
    pose: BookStage3dPose,
    stageW: Float,
    stageH: Float,
    boardOverhangPx: Float,
    frontBoardTargetPx: Float,
    backBoardTargetPx: Float,
    shadowGapPx: Float,
    spineRadiusPx: Float,
    foreRadiusPx: Float,
    formationProgress: Float,
  ): BookStage3dProjection {
    val current = cached
    if (
      current != null &&
        this.coverW == coverW &&
        this.coverH == coverH &&
        this.thicknessPx == thicknessPx &&
        this.pose == pose &&
        this.stageW == stageW &&
        this.stageH == stageH &&
        this.boardOverhangPx == boardOverhangPx &&
        this.frontBoardTargetPx == frontBoardTargetPx &&
        this.backBoardTargetPx == backBoardTargetPx &&
        this.shadowGapPx == shadowGapPx &&
        this.spineRadiusPx == spineRadiusPx &&
        this.foreRadiusPx == foreRadiusPx &&
        this.formationProgress == formationProgress
    ) {
      return current
    }
    val computed =
      calculateBookStage3dProjection(
        widthPx = coverW,
        heightPx = coverH,
        thicknessPx = thicknessPx,
        pose = pose,
        centerX = stageW * 0.5f,
        centerY = stageH * 0.47f,
        boardOverhangPx = boardOverhangPx,
        frontBoardTargetPx = frontBoardTargetPx,
        backBoardTargetPx = backBoardTargetPx,
        shadowGapPx = shadowGapPx,
        spineRadiusPx = spineRadiusPx,
        foreRadiusPx = foreRadiusPx,
        formationProgress = formationProgress,
      )
    cached = computed
    this.coverW = coverW
    this.coverH = coverH
    this.thicknessPx = thicknessPx
    this.pose = pose
    this.stageW = stageW
    this.stageH = stageH
    this.boardOverhangPx = boardOverhangPx
    this.frontBoardTargetPx = frontBoardTargetPx
    this.backBoardTargetPx = backBoardTargetPx
    this.shadowGapPx = shadowGapPx
    this.spineRadiusPx = spineRadiusPx
    this.foreRadiusPx = foreRadiusPx
    this.formationProgress = formationProgress
    return computed
  }
}

/**
 * Isolated Stage 1B.2 cinematic closed-hardcover 3D book renderer.
 *
 * Reuses Stage 1A rigid-body projection ([BookStage3dProjection]), Stage 1B.1 homography mapping,
 * Libris cover artwork/analysis, and Libris back-cover design synthesis while maintaining full
 * independence from the Search 3D cover engine (`InteractiveBook3dCover` / `Book3dProjection`).
 *
 * Integrated into the Book Detail hero (stages A+B+C, fixed pose); rotation
 * gestures arrive in stage D. First-frame readiness (C1) gates presentation
 * until cover and visual analysis have settled at their final appearance.
 */
@Composable
fun CinematicBook3dStage(
  title: String,
  author: String,
  modifier: Modifier = Modifier,
  coverUri: String? = null,
  fallbackCoverUris: List<String> = emptyList(),
  publisherText: String? = null,
  publicationYear: Int? = null,
  totalPages: Int? = 320,
  pose: BookStage3dPose = BookStage3dPose(),
  // When provided, the pose is read inside the Canvas draw block instead of during
  // composition, so interactive camera updates invalidate only drawing. The lambda
  // must be stable across recompositions (remember it at the call site).
  poseProvider: (() -> BookStage3dPose)? = null,
  coverWidthDp: Dp = 156.dp,
  contentScale: ContentScale = ContentScale.Crop,
  backArtworkKey: String? = null,
  testTag: String? = null,
  showWireframeOverlay: Boolean = false,
  onMetricsUpdated: ((BookStage3dMetrics) -> Unit)? = null,
  // Observes the C1 first-frame gate without changing it: invoked with the
  // settled readiness whenever it changes or the presented edition identity
  // (backArtworkKey/coverUri) changes, so hosts can sync a reveal transition
  // to final materials instead of a fixed delay. Null by default (Lab).
  onFirstFrameReadyChanged: ((Boolean) -> Unit)? = null,
  // Etapa 1 hero editorial: exposes the already-resolved cover analysis so
  // the host can paint its backdrop from the same colors that drive the
  // spine/back/headband. Null while a photo analysis is still pending, so
  // hosts never paint provisional colors that would swap on settle. This
  // observes the analysis only; rendering and readiness are unchanged.
  onCoverVisualAnalysisChanged: ((BookCoverVisualAnalysis?) -> Unit)? = null,
  clothHueShiftDeg: Float = 0f,
  clothPatinaIntensity: Float = CLOTH_PATINA_DEFAULT_INTENSITY,
  // Marco 1 formation prototype: 0 = flat 2D cover, 1 = complete book.
  // Default 1 preserves every existing consumer exactly. The provider form
  // is read inside the Canvas draw block, like poseProvider, so scrubbing or
  // animating formation invalidates only drawing, never composition. The
  // lambda must be stable across recompositions (remember it at call site).
  formationProgress: Float = 1f,
  formationProgressProvider: (() -> Float)? = null,
) {
  val context = LocalContext.current
  val density = LocalDensity.current
  val colorScheme = MaterialTheme.colorScheme
  val coverTokens = LocalDipeCoverTokens.current
  val typography = LocalDipeTypography.current
  val textMeasurer = rememberTextMeasurer()
  val coverCd = stringResource(R.string.cd_book_cover, title)
  val pagesLabel = totalPages?.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.pages_count, it, it) }

  val themeTone = remember(colorScheme) { resolveBookStageThemeTone(colorScheme) }
  val loadingBackdropColor = colorScheme.surfaceContainerLow
  val baseCoverPaletteEntry =
    remember(title, author, coverTokens) {
      coverTokens.paletteFor(title = title, author = author)
    }

  val candidateUris =
    remember(coverUri, fallbackCoverUris) {
      (listOfNotNull(coverUri?.takeIf { it.isNotBlank() }) + fallbackCoverUris.filter { it.isNotBlank() })
        .distinct()
    }
  var rejectedUris by remember(candidateUris.firstOrNull()) { mutableStateOf(emptySet<String>()) }
  val activeUri = candidateUris.firstOrNull { it !in rejectedUris }

  val targetWidthPx =
    remember(coverWidthDp, density) {
      with(density) { coverWidthDp.roundToPx() }.coerceIn(120, 1600)
    }
  val targetHeightPx = (targetWidthPx * 3) / 2

  val imageRequest =
    remember(activeUri, context, targetWidthPx, targetHeightPx) {
      activeUri?.let { raw ->
        val data: Any =
          when {
            raw.startsWith("http://") || raw.startsWith("https://") -> raw
            raw.startsWith("content://") ||
              raw.startsWith("file://") ||
              raw.startsWith("android.resource://") -> android.net.Uri.parse(raw)
            raw.startsWith("/") -> File(raw)
            else -> raw
          }
        val cacheKey = "${raw}#${targetWidthPx}x${targetHeightPx}"
        val fallbackCachedKey = RecentCoverMemoryKeys.get(raw)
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
  val painterMatchesActiveRequest =
    painterState is AsyncImagePainter.State.Success &&
      imageRequest != null &&
      painterState.result.request.data == imageRequest.data
  val isInvalidRemotePlaceholder =
    if (painterMatchesActiveRequest && activeUri?.startsWith("http") == true) {
      val drawable = painterState.result.drawable
      val w = drawable.intrinsicWidth
      val h = drawable.intrinsicHeight
      (w in 1..48) || (h in 1..48)
    } else {
      false
    }

  val loadedDrawable: Drawable? =
    if (painterMatchesActiveRequest && !isInvalidRemotePlaceholder) {
      painterState.result.drawable
    } else {
      null
    }
  val isPhotoLoading =
    activeUri != null &&
      (painterState is AsyncImagePainter.State.Empty ||
        painterState is AsyncImagePainter.State.Loading ||
        (painterState is AsyncImagePainter.State.Success && !painterMatchesActiveRequest))

  // C1: a cover bitmap already decoded elsewhere (library/home artwork, or a
  // previous stage at another size) is presentable on the first frame; the
  // stage-size decode then swaps in the same image at higher resolution,
  // which does not change colors or materials.
  val cachedCoverDrawable =
    remember(activeUri, context, targetWidthPx, targetHeightPx) {
      if (activeUri == null) {
        null
      } else {
        val memoryCache = context.imageLoader.memoryCache
        val candidateKeys =
          listOfNotNull(
            MemoryCache.Key("${activeUri}#${targetWidthPx}x${targetHeightPx}"),
            RecentCoverMemoryKeys.get(activeUri),
          ).distinct()
        candidateKeys.firstNotNullOfOrNull { key ->
          memoryCache
            ?.get(key)
            ?.bitmap
            ?.takeIf { bitmap ->
              !bitmap.isRecycled &&
                (!activeUri.startsWith("http") ||
                  (bitmap.width > 48 && bitmap.height > 48))
            }
            ?.let { bitmap -> BitmapDrawable(context.resources, bitmap) }
        }
      }
    }
  val presentableDrawable = loadedDrawable ?: cachedCoverDrawable
  // Presentable is not settled: this only says something can be drawn, not
  // that the stage-size load finished. The analysis state machine and the
  // readiness gate use the raw isPhotoLoading plus an explicit settled
  // flag; conflating the two marked the analysis UNAVAILABLE mid-load and
  // presented provisional typographic materials (spine color swap).
  val effectivePhotoLoading = isPhotoLoading && presentableDrawable == null

  LaunchedEffect(
    activeUri,
    painterState,
    painterMatchesActiveRequest,
    isInvalidRemotePlaceholder,
    cachedCoverDrawable,
  ) {
    if (activeUri != null && painterMatchesActiveRequest && !isInvalidRemotePlaceholder) {
      painterState.result.memoryCacheKey?.let { key ->
        RecentCoverMemoryKeys.put(activeUri, key)
      }
    } else if (
      activeUri != null &&
        cachedCoverDrawable == null &&
        (painterState is AsyncImagePainter.State.Error || isInvalidRemotePlaceholder)
    ) {
      // Reject only with nothing presentable. A stage-decode error or a
      // rejected placeholder must not discard a valid cached cover for the
      // same URI and swap the presented book to a fallback/typographic one.
      if (activeUri !in rejectedUris) {
        rejectedUris = rejectedUris + activeUri
      }
    }
  }
  val showTypographicFront =
    activeUri == null || (!effectivePhotoLoading && presentableDrawable == null)

  val hueShiftActive =
    showTypographicFront &&
      presentableDrawable == null &&
      !effectivePhotoLoading &&
      isClothHueShiftActive(clothHueShiftDeg)
  val coverPaletteEntry =
    remember(baseCoverPaletteEntry, clothHueShiftDeg, hueShiftActive) {
      if (hueShiftActive) {
        shiftCoverPaletteEntryClothHue(baseCoverPaletteEntry, clothHueShiftDeg)
      } else {
        baseCoverPaletteEntry
      }
    }

  val baseTypographicAnalysis =
    remember(baseCoverPaletteEntry, title, author) {
      BookCoverAnalyzer.analyzeTypographicCover(
        paletteEntry = baseCoverPaletteEntry,
        title = title,
        author = author,
      )
    }
  val typographicAnalysis =
    remember(coverPaletteEntry, baseTypographicAnalysis, title, author, hueShiftActive) {
      if (hueShiftActive) {
        BookCoverAnalyzer.analyzeTypographicCover(
          paletteEntry = coverPaletteEntry,
          title = title,
          author = author,
        )
      } else {
        baseTypographicAnalysis
      }
    }

  // C1: seed the analysis synchronously from the per-URI cache during the
  // first composition. The cache key is the cover URI (the edition's stable
  // image identity; imported covers get UUID paths), so a cover already
  // analyzed for the library/home gives final spine/back/headband colors on
  // frame one. The previous code started from the typographic palette and
  // swapped in the photo analysis from a LaunchedEffect, which is exactly
  // the visible spine-color change on opening the detail. The bitmap
  // identity signature is not consulted here: a fresh decode of the same
  // cover is a different bitmap instance with the same colors.
  var photoAnalysisState by
    remember(activeUri) {
      mutableStateOf(
        when {
          activeUri == null -> StagePhotoAnalysisState.UNAVAILABLE
          BookCoverAnalyzer.getCached(activeUri) != null ->
            StagePhotoAnalysisState.RESOLVED
          else -> StagePhotoAnalysisState.PENDING
        }
      )
    }
  var resolvedPhotoAnalysis by
    remember(activeUri) {
      mutableStateOf(activeUri?.let { BookCoverAnalyzer.getCached(it) })
    }
  var isPhotoAnalysisSettled by
    remember(activeUri) {
      mutableStateOf(
        activeUri == null || BookCoverAnalyzer.getCached(activeUri) != null
      )
    }
  val hasResolvedPhotoAnalysis =
    photoAnalysisState == StagePhotoAnalysisState.RESOLVED &&
      resolvedPhotoAnalysis != null
  val resolvedAnalysis =
    if (hasResolvedPhotoAnalysis) resolvedPhotoAnalysis!! else typographicAnalysis

  LaunchedEffect(activeUri, presentableDrawable, isPhotoLoading) {
    when (
      stagePhotoAnalysisAction(
        hasActiveCoverUri = activeUri != null,
        analysisState = photoAnalysisState,
        isAnalysisSettled = isPhotoAnalysisSettled,
        hasPresentableCover = presentableDrawable != null,
        isPhotoLoading = isPhotoLoading,
        hasResolvedPhotoAnalysis = resolvedPhotoAnalysis != null,
      )
    ) {
      StagePhotoAnalysisAction.KEEP_SETTLED -> Unit
      StagePhotoAnalysisAction.WAIT_PENDING -> {
        photoAnalysisState = StagePhotoAnalysisState.PENDING
        isPhotoAnalysisSettled = false
      }
      StagePhotoAnalysisAction.SETTLE_UNAVAILABLE -> {
        resolvedPhotoAnalysis = null
        photoAnalysisState = StagePhotoAnalysisState.UNAVAILABLE
        isPhotoAnalysisSettled = true
      }
      StagePhotoAnalysisAction.ANALYZE_PRESENTABLE -> {
        // Analyze the presentable drawable: the warm cached bitmap when the
        // stage decode is still loading, the stage drawable otherwise. The
        // gate stays closed until this resolves, so the first visible frame
        // already carries the final spine/back/headband colors.
        val photoAnalysis =
          BookCoverAnalyzer.getCached(activeUri)
            ?: BookCoverAnalyzer.analyzeDrawableBounded(
              cacheKey = activeUri,
              drawable = presentableDrawable,
              prioritize = true,
              lazyStaggerMs = 0L,
            )
        val (nextState, settled) =
          stagePhotoAnalysisAfterAttempt(
            analysisResolved = photoAnalysis != null,
            isPhotoLoading = isPhotoLoading,
          )
        resolvedPhotoAnalysis = photoAnalysis
        photoAnalysisState = nextState
        isPhotoAnalysisSettled = settled
      }
    }
  }

  val isFirstFrameReady =
    isStageFirstFrameReady(
      hasActiveCoverUri = activeUri != null,
      hasPresentableCover = presentableDrawable != null,
      isPhotoLoading = isPhotoLoading,
      analysisState = photoAnalysisState,
      isAnalysisSettled = isPhotoAnalysisSettled,
    )

  LaunchedEffect(isFirstFrameReady, backArtworkKey, coverUri) {
    onFirstFrameReadyChanged?.invoke(isFirstFrameReady)
  }

  val settledCoverAnalysis =
    when {
      hasResolvedPhotoAnalysis -> resolvedPhotoAnalysis
      activeUri == null -> typographicAnalysis
      photoAnalysisState == StagePhotoAnalysisState.UNAVAILABLE &&
        isPhotoAnalysisSettled -> typographicAnalysis
      else -> null
    }
  LaunchedEffect(settledCoverAnalysis, backArtworkKey, coverUri) {
    onCoverVisualAnalysisChanged?.invoke(settledCoverAnalysis)
  }

  val enableAdaptiveHeadband = showTypographicFront || hasResolvedPhotoAnalysis
  val headbandAnchorPalette =
    remember(baseTypographicAnalysis, baseCoverPaletteEntry, themeTone, enableAdaptiveHeadband, hueShiftActive) {
      if (hueShiftActive) {
        BookStage3dHeadbandPalette.resolve(
          groundColor = baseTypographicAnalysis.groundColor,
          groundConfidence = baseTypographicAnalysis.groundConfidence,
          themeTone = themeTone,
          enableAdaptive = enableAdaptiveHeadband,
        )
      } else {
        null
      }
    }
  val materialPalette =
    remember(
      resolvedAnalysis,
      coverPaletteEntry,
      themeTone,
      presentableDrawable,
      enableAdaptiveHeadband,
      headbandAnchorPalette,
    ) {
      val resolved =
        resolveBookStageMaterialPalette(
          analysis = resolvedAnalysis,
          coverPaletteEntry = coverPaletteEntry,
          themeTone = themeTone,
          hasPhotoFrontCover = presentableDrawable != null,
          enableAdaptiveHeadband = enableAdaptiveHeadband,
        )
      if (headbandAnchorPalette != null) {
        // Keep headband pinned to the book's original stored cover palette while previewing cloth hue.
        resolved.copy(
          headbandTerracottaColor = headbandAnchorPalette.accentColor,
          headbandOffWhiteColor = headbandAnchorPalette.companionColor,
        )
      } else {
        resolved
      }
    }
  // C1: no headband color tween. The 220ms animateColorAsState made the
  // headband visibly drift from the provisional palette to the final one
  // after the book appeared; materials now present at their final colors,
  // like every other surface of the book.
  val renderMaterialPalette = materialPalette


  val coverAspectRatio =
    remember(presentableDrawable, contentScale) {
      if (contentScale == ContentScale.Fit && presentableDrawable != null) {
        val w = presentableDrawable.intrinsicWidth
        val h = presentableDrawable.intrinsicHeight
        if (w > 0 && h > 0) (w.toFloat() / h.toFloat()).coerceIn(0.35f, 2.0f) else 2f / 3f
      } else {
        2f / 3f
      }
    }

  val scratch = remember { StageDrawScratch() }
  val spineRadiusPx = remember(density) { with(density) { DipeRadii.coverSpine.toPx() } }
  val foreRadiusPx = remember(density) { with(density) { DipeRadii.coverForeEdge.toPx() } }
  val effectiveBackSeedKey = backArtworkKey ?: "${title.trim()}|${author.trim()}"
  val patinaKey =
    remember(backArtworkKey, title, author) {
      BookStage3dClothPatina.buildStableBookKey(
        bookId = backArtworkKey,
        title = title,
        author = author,
      )
    }
  val patinaRecipe =
    remember(patinaKey) {
      BookStage3dClothPatina.resolveRecipe(patinaKey)
    }
  val clothPatina =
    remember(patinaRecipe, themeTone, showTypographicFront, presentableDrawable, effectivePhotoLoading) {
      if (showTypographicFront && presentableDrawable == null && !effectivePhotoLoading) {
        BookStage3dClothPatina.getOrCreateComposedPatina(
          recipe = patinaRecipe,
          themeTone = themeTone,
          tileSizePx = BookStage3dClothPatina.DEFAULT_COMPOSED_TILE_SIZE,
          seamlessRepeat = false,
          maxOverlayAlpha = 72,
        )
      } else {
        null
      }
    }

  BoxWithConstraints(
    modifier =
      modifier
        .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
        .semantics { contentDescription = coverCd },
    contentAlignment = Alignment.Center,
  ) {
    val coverW = with(density) { coverWidthDp.toPx() }.coerceAtLeast(1f)
    val coverH = (coverW / coverAspectRatio).coerceAtLeast(1f)
    val thicknessPx =
      remember(coverW, totalPages, density) {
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
        coverW * 1.55f
      }
    val stageH =
      if (constraints.hasBoundedHeight && constraints.maxHeight > 0) {
        constraints.maxHeight.toFloat()
      } else {
        coverH * 1.38f
      }

    val boardOverhangPx = remember(density) { with(density) { BookStage3dDefaults.BOARD_OVERHANG_DP.toPx() } }
    val frontBoardTargetPx = remember(density) { with(density) { BookStage3dDefaults.FRONT_BOARD_BASE_DP.toPx() } }
    val backBoardTargetPx = remember(density) { with(density) { BookStage3dDefaults.BACK_BOARD_BASE_DP.toPx() } }
    val shadowGapPx = remember(density) { with(density) { BookStage3dDefaults.SHADOW_GAP_DP.toPx() } }

    val projectionCache = remember { StageProjectionCache() }

    // Metrics telemetry (harness/tests only; the Lab passes null) keeps the
    // original composition-side projection so reporting never depends on a
    // draw pass having run. Interactive use without metrics stays draw-phase.
    val metricsProjection =
      if (onMetricsUpdated != null) {
        remember(
          coverW,
          coverH,
          thicknessPx,
          pose,
          poseProvider,
          stageW,
          stageH,
          boardOverhangPx,
          frontBoardTargetPx,
          backBoardTargetPx,
          shadowGapPx,
          spineRadiusPx,
          foreRadiusPx,
          formationProgress,
          formationProgressProvider,
        ) {
          calculateBookStage3dProjection(
            widthPx = coverW,
            heightPx = coverH,
            thicknessPx = thicknessPx,
            pose = poseProvider?.invoke() ?: pose,
            centerX = stageW * 0.5f,
            centerY = stageH * 0.47f,
            boardOverhangPx = boardOverhangPx,
            frontBoardTargetPx = frontBoardTargetPx,
            backBoardTargetPx = backBoardTargetPx,
            shadowGapPx = shadowGapPx,
            spineRadiusPx = spineRadiusPx,
            foreRadiusPx = foreRadiusPx,
            formationProgress =
              sanitizeBookStageFormationProgress(
                formationProgressProvider?.invoke() ?: formationProgress
              ),
          )
        }
      } else {
        null
      }

    val frontLayouts =
      remember(
        showTypographicFront,
        title,
        author,
        coverW,
        coverH,
        thicknessPx,
        spineRadiusPx,
        typography,
        density,
        coverPaletteEntry,
      ) {
        val spineResolution =
          resolveSpineTypography(
            title = title,
            author = author,
            coverH = coverH,
            thicknessPx = thicknessPx,
            spineRadiusPx = spineRadiusPx,
            typography = typography,
            density = density,
            textMeasurer = textMeasurer,
          )

        if (!showTypographicFront) {
          StageTypographicFrontLayouts(
            titleLayout = spineResolution.titleLayout,
            authorLayout = spineResolution.titleLayout,
            monogramLayout = null,
            spineTitleLayout = spineResolution.titleLayout,
            spineAuthorLayout = spineResolution.authorLayout,
            spineTitleText = spineResolution.titleText,
            spineAuthorText = spineResolution.authorText,
          )
        } else {
          // Marco 3.1: canonical typographic front, shared verbatim with
          // the 2D Biblioteca cover. Same spec, same measurement, same
          // draw; the Stage adds only the physical book around it.
          val canonicalSpec =
            resolveCanonicalTypographicCoverSpec(
              coverWidthPx = coverW,
              coverHeightPx = coverH,
              palette = coverPaletteEntry,
              typography = typography,
              density = density,
            )
          val canonicalLayouts =
            measureCanonicalTypographicCover(
              spec = canonicalSpec,
              title = title,
              author = author,
              textMeasurer = textMeasurer,
            )
          StageTypographicFrontLayouts(
            canonicalSpec = canonicalSpec,
            canonicalLayouts = canonicalLayouts,
            titleLayout = canonicalLayouts.titleLayout,
            authorLayout = canonicalLayouts.authorLayout,
            monogramLayout = null,
            spineTitleLayout = spineResolution.titleLayout,
            spineAuthorLayout = spineResolution.authorLayout,
            spineTitleText = spineResolution.titleText,
            spineAuthorText = spineResolution.authorText,
          )
        }
      }

    val backPrepared =
      remember(
        resolvedAnalysis,
        materialPalette,
        effectiveBackSeedKey,
        publisherText,
        publicationYear,
        pagesLabel,
        author,
        coverW,
        coverH,
        typography,
        density,
      ) {
        val backPalette = materialPalette.backRenderPalette
        val compSpec =
          BookCoverAnalyzer.resolveCompositionSpec(
            analysis = resolvedAnalysis,
            stableBookKey = effectiveBackSeedKey,
          )
        val dpPx = { dpVal: Float -> dpVal * density.density }
        val baseBrush =
          when {
            compSpec.family == BackArtworkDesignFamily.MONOCHROMATIC ->
              Brush.verticalGradient(
                0.0f to lerp(backPalette.midFieldColor, backPalette.lightSupportColor, 0.12f),
                0.58f to backPalette.midFieldColor,
                1.0f to lerp(backPalette.midFieldColor, backPalette.darkContrastColor, 0.10f),
                startY = 0f,
                endY = coverH,
              )
            resolvedAnalysis.spatial.leftVsRightContrast > resolvedAnalysis.spatial.topVsBottomContrast * 1.18f -> {
              val leftTone = lerp(backPalette.topFieldColor, resolvedAnalysis.spatial.leftColor, 0.35f)
              val rightTone = lerp(backPalette.bottomFieldColor, resolvedAnalysis.spatial.rightColor, 0.35f)
              Brush.linearGradient(
                0.0f to leftTone,
                0.55f to backPalette.midFieldColor,
                1.0f to rightTone,
                start = Offset(0f, 0f),
                end = Offset(coverW, coverH),
              )
            }
            else ->
              Brush.verticalGradient(
                0.0f to backPalette.topFieldColor,
                0.52f to backPalette.midFieldColor,
                1.0f to backPalette.bottomFieldColor,
                startY = 0f,
                endY = coverH,
              )
          }
        val preparedGeom =
          BookBackDesignRenderer.prepareGeometry(
            w = coverW,
            h = coverH,
            dpToPx = dpPx,
            analysis = resolvedAnalysis,
            spec = compSpec,
            palette = backPalette,
          )
        val upperCushionBrush =
          if (backPalette.textCushionAlpha > 0.01f) {
            Brush.verticalGradient(
              0.0f to backPalette.textCushionColor.copy(alpha = backPalette.textCushionAlpha),
              0.28f to backPalette.textCushionColor.copy(alpha = backPalette.textCushionAlpha * 0.45f),
              0.38f to Color.Transparent,
              startY = 0f,
              endY = coverH,
            )
          } else null
        val isDarkSurface = materialPalette.isDarkBackSurface
        val spineCreaseBrush =
          Brush.horizontalGradient(
            0.955f to Color.Transparent,
            0.980f to backPalette.darkContrastColor.copy(alpha = if (isDarkSurface) 0.16f else 0.08f),
            1.0f to backPalette.darkContrastColor.copy(alpha = if (isDarkSurface) 0.22f else 0.12f),
            startX = 0f,
            endX = coverW,
          )

        val primaryFont =
          when (compSpec.typographyStyle) {
            BackTypographyStyle.EDITORIAL_SERIF,
            BackTypographyStyle.DECORATIVE_BADGE,
            -> typography.displayFontFamily
            BackTypographyStyle.GEOMETRIC_SANS -> typography.bodyFontFamily
            BackTypographyStyle.MINIMAL_QUIET -> LoraFontFamily
          }
        val primaryLabelText = publisherText ?: author.trim().takeIf { it.isNotEmpty() }
        val isMinimalText = compSpec.typographyStyle == BackTypographyStyle.MINIMAL_QUIET
        val showHeader =
          publisherText != null &&
            (compSpec.typographyStyle == BackTypographyStyle.EDITORIAL_SERIF ||
              compSpec.typographyStyle == BackTypographyStyle.DECORATIVE_BADGE)
        val textMaxW = max(1, (coverW - dpPx(22f)).roundToInt())

        val primaryLayout =
          primaryLabelText?.let { txt ->
            textMeasurer.measure(
              text = AnnotatedString(txt),
              style =
                TextStyle(
                  fontFamily = primaryFont,
                  fontWeight =
                    if (isMinimalText || primaryFont == LibronFontFamily) FontWeight.Normal
                    else FontWeight.Medium,
                  fontSize = if (isMinimalText) 10.5.sp else 11.5.sp,
                  lineHeight = if (isMinimalText) 12.5.sp else 13.5.sp,
                  letterSpacing =
                    when (compSpec.typographyStyle) {
                      BackTypographyStyle.GEOMETRIC_SANS -> 0.1.sp
                      BackTypographyStyle.MINIMAL_QUIET -> 0.25.sp
                      else -> (-0.1).sp
                    },
                ),
              overflow = TextOverflow.Ellipsis,
              maxLines = 2,
              constraints = Constraints(maxWidth = textMaxW),
            )
          }
        val yearLayout =
          publicationYear?.let { yr ->
            val useLargeYear = primaryLayout == null
            textMeasurer.measure(
              text = AnnotatedString(yr.toString()),
              style =
                TextStyle(
                  fontFamily = if (useLargeYear) primaryFont else typography.bodyFontFamily,
                  fontWeight =
                    if (useLargeYear && primaryFont == LibronFontFamily) FontWeight.Normal
                    else FontWeight.Medium,
                  fontSize =
                    when {
                      useLargeYear -> 12.sp
                      isMinimalText -> 9.5.sp
                      else -> 10.sp
                    },
                  lineHeight = if (useLargeYear) 14.sp else 12.sp,
                  fontFeatureSettings = "tnum",
                ),
              overflow = TextOverflow.Ellipsis,
              maxLines = 1,
              constraints = Constraints(maxWidth = textMaxW),
            )
          }
        val pagesLayout =
          pagesLabel?.let { pg ->
            val standalone = primaryLayout == null && yearLayout == null
            textMeasurer.measure(
              text = AnnotatedString(pg),
              style =
                TextStyle(
                  fontFamily = typography.bodyFontFamily,
                  fontWeight = if (standalone) FontWeight.Medium else FontWeight.Normal,
                  fontSize =
                    when {
                      standalone -> 10.5.sp
                      isMinimalText -> 9.sp
                      else -> 9.5.sp
                    },
                  lineHeight = if (standalone) 13.sp else 11.5.sp,
                  fontFeatureSettings = "tnum",
                ),
              overflow = TextOverflow.Ellipsis,
              maxLines = 1,
              constraints = Constraints(maxWidth = textMaxW),
            )
          }

        StageBackCoverPreparedData(
          compositionSpec = compSpec,
          preparedGeometry = preparedGeom,
          baseBrush = baseBrush,
          upperCushionBrush = upperCushionBrush,
          spineCreaseBrush = spineCreaseBrush,
          primaryLabelLayout = primaryLayout,
          yearLayout = yearLayout,
          pagesLayout = pagesLayout,
          showDecorativeHeader = showHeader,
          isDecorativeBadge = compSpec.typographyStyle == BackTypographyStyle.DECORATIVE_BADGE,
          ruleWidthPx = dpPx(if (isMinimalText) 12f else 16f),
        )
      }

    // Metrics telemetry for verification/harness without allocating per draw
    LaunchedEffect(
      metricsProjection,
      presentableDrawable,
      showTypographicFront,
      backPrepared,
      isFirstFrameReady,
    ) {
      val projection = metricsProjection
      if (onMetricsUpdated != null && projection != null && isFirstFrameReady) {
        val scratchSrc = FloatArray(8)
        val scratchDst = FloatArray(8)
        val scratchMatVals = FloatArray(9)
        val scratchMatrix = android.graphics.Matrix()
        val frontOk =
          projection.frontFace.isVisible &&
            computeStageFaceHomography(
              sourceWidth = coverW,
              sourceHeight = coverH,
              quad = projection.frontFace.quad,
              outMatrix = scratchMatrix,
              srcScratch = scratchSrc,
              dstScratch = scratchDst,
              matrixValuesScratch = scratchMatVals,
            )
        val backOk =
          projection.backFace.isVisible &&
            computeStageFaceHomography(
              sourceWidth = coverW,
              sourceHeight = coverH,
              quad = projection.backFace.quad,
              outMatrix = scratchMatrix,
              srcScratch = scratchSrc,
              dstScratch = scratchDst,
              matrixValuesScratch = scratchMatVals,
            )
        onMetricsUpdated.invoke(
          BookStage3dMetrics(
            pose = projection.pose,
            thicknessPx = projection.thicknessPx,
            visibleFaceRoles = projection.visibleOrderedFaces.map { it.role }.toSet(),
            isFrontHomographyValid = frontOk,
            isBackHomographyValid = backOk,
            visibleSpineSegmentCount = projection.spineSegments.count { it.isVisible },
            shadowMetrics = projection.shadow,
            renderedPhotoFrontCover = frontOk && presentableDrawable != null,
            renderedTypographicFrontCover =
              frontOk && presentableDrawable == null && showTypographicFront,
            backArtworkFamily = backPrepared.compositionSpec.family,
            formationProgress = projection.formationProgress,
          ),
        )
      }
    }

    Canvas(
      modifier =
        with(density) {
          Modifier.width(stageW.toDp()).height(stageH.toDp())
        },
    ) {
      // C1 readiness gate: until cover + analysis have settled, present
      // nothing rather than a book in provisional colors. Layout space is
      // already reserved by the fixed stage size, so nothing shifts when
      // the final book appears. No artificial delay: the gate opens in the
      // same recomposition that settles the last indispensable resource,
      // and on the warm-cache path it is open on the first frame.
      if (!isFirstFrameReady) return@Canvas
      // Reading the pose here (draw phase) is the core of stage 1: snapshot reads
      // of yaw/pitch invalidate only this Canvas, not composition.
      val projection =
        metricsProjection
          ?: projectionCache.projection(
            coverW = coverW,
            coverH = coverH,
            thicknessPx = thicknessPx,
            pose = poseProvider?.invoke() ?: pose,
            stageW = stageW,
            stageH = stageH,
            boardOverhangPx = boardOverhangPx,
            frontBoardTargetPx = frontBoardTargetPx,
            backBoardTargetPx = backBoardTargetPx,
            shadowGapPx = shadowGapPx,
            spineRadiusPx = spineRadiusPx,
            foreRadiusPx = foreRadiusPx,
            formationProgress =
              sanitizeBookStageFormationProgress(
                formationProgressProvider?.invoke() ?: formationProgress
              ),
          )
      renderCinematicBookStage(
        projection = projection,
        material = renderMaterialPalette,
        coverW = coverW,
        coverH = coverH,
        spineRadiusPx = spineRadiusPx,
        foreRadiusPx = foreRadiusPx,
        loadedDrawable = presentableDrawable,
        isPhotoLoading = effectivePhotoLoading,
        loadingBackdropColor = loadingBackdropColor,
        contentScale = contentScale,
        coverPaletteEntry = coverPaletteEntry,
        pageEdgeLight = coverTokens.pageEdgeLight,
        pageEdgeShadow = coverTokens.pageEdgeShadow,
        frontLayouts = frontLayouts,
        backPrepared = backPrepared,
        scratch = scratch,
        clothPatina = clothPatina,
        clothPatinaIntensity = clothPatinaIntensity,
      )
      if (showWireframeOverlay) {
        renderStageGeometryWireframeOverlay(
          projection = projection,
          scratch = scratch,
        )
      }
    }
  }
}

internal enum class SpineAuthorDisplayMode {
  ALL_AUTHORS,
  PRIMARY_AUTHOR,
  TITLE_ONLY,
}

internal data class SpineTypographyResolution(
  val titleLayout: TextLayoutResult,
  val authorLayout: TextLayoutResult?,
  val titleText: String,
  val authorText: String,
  val authorDisplayMode: SpineAuthorDisplayMode,
)

private val SPINE_AUTHOR_SEPARATOR_REGEX =
  Regex("""\s*(?:,|;|/|&)\s*|\s+(?:e|and)\s+""", RegexOption.IGNORE_CASE)

internal fun extractPrimarySpineAuthor(author: String): String {
  val trimmed = author.trim()
  if (trimmed.isEmpty()) return ""
  return trimmed
    .split(SPINE_AUTHOR_SEPARATOR_REGEX)
    .map { it.trim() }
    .firstOrNull { it.isNotEmpty() }
    ?: trimmed
}

internal fun resolveSpineTypography(
  title: String,
  author: String,
  coverH: Float,
  thicknessPx: Float,
  spineRadiusPx: Float,
  typography: DipeTypographyExtensions,
  density: Density,
  textMeasurer: TextMeasurer,
): SpineTypographyResolution {
  val straightSpineH = (coverH - 2f * spineRadiusPx).coerceAtLeast(1f)
  val ruleYTop = max(with(density) { 6.dp.toPx() }, straightSpineH * 0.055f)
  val ruleClearance = max(with(density) { 7.dp.toPx() }, straightSpineH * 0.045f)
  val availSpanPx = (straightSpineH - 2f * (ruleYTop + ruleClearance)).coerceAtLeast(24f)
  val usableCrossPx = (thicknessPx * 0.78f).coerceAtLeast(8f)
  val thicknessDp = thicknessPx / density.density.coerceAtLeast(0.5f)
  val cleanTitle = title.trim()
  val cleanAuthor = author.trim()

  val titleMaxSpanPx = availSpanPx.roundToInt().coerceAtLeast(16)
  var titleSp =
    when {
      thicknessDp >= 36f -> if (cleanTitle.length > 34) 10.0f else 11.6f
      thicknessDp >= 24f -> if (cleanTitle.length > 30) 9.2f else 10.6f
      else -> (thicknessDp * 0.43f).coerceIn(6.8f, 9.2f)
    }
  val allowTwoLines =
    thicknessDp >= 28f &&
      cleanTitle.length > 26 &&
      usableCrossPx >= with(density) { 21.dp.toPx() }
  var measuredTitle: TextLayoutResult
  var candidateLines = if (allowTwoLines) 2 else 1
  while (true) {
    val spineTitleStyle =
      typography.bookSpineTitle.copy(
        fontSize = titleSp.sp,
        lineHeight = (titleSp * 1.16f).sp,
        letterSpacing = if (titleSp <= 8.5f) 0.1.sp else 0.2.sp,
      )
    measuredTitle =
      textMeasurer.measure(
        text = AnnotatedString(cleanTitle),
        style = spineTitleStyle,
        overflow = TextOverflow.Clip,
        maxLines = candidateLines,
        constraints = Constraints(maxWidth = titleMaxSpanPx),
      )
    val fitsCross = measuredTitle.size.height <= usableCrossPx
    val fitsSpan = !measuredTitle.didOverflowWidth && !measuredTitle.hasVisualOverflow
    if (fitsCross && (fitsSpan || titleSp <= 7.2f)) {
      break
    }
    if (!fitsCross && candidateLines > 1) {
      candidateLines = 1
      continue
    }
    if (titleSp <= 6.8f) {
      break
    }
    titleSp = (titleSp - 0.6f).coerceAtLeast(6.8f)
  }

  val titleFitsFully = !measuredTitle.didOverflowWidth && !measuredTitle.hasVisualOverflow
  if (!titleFitsFully || cleanAuthor.isEmpty() || thicknessDp < 9.5f) {
    return SpineTypographyResolution(
      titleLayout = measuredTitle,
      authorLayout = null,
      titleText = cleanTitle,
      authorText = "",
      authorDisplayMode = SpineAuthorDisplayMode.TITLE_ONLY,
    )
  }

  val authorGapPx = max(with(density) { 10.dp.toPx() }, straightSpineH * 0.045f)
  val titleSpanPx = measuredTitle.size.width.toFloat()
  val remainingForAuthorPx = availSpanPx - titleSpanPx - authorGapPx
  val authorMaxW = minOf(availSpanPx * 0.80f, remainingForAuthorPx).roundToInt()
  if (authorMaxW < 1) {
    return SpineTypographyResolution(
      titleLayout = measuredTitle,
      authorLayout = null,
      titleText = cleanTitle,
      authorText = "",
      authorDisplayMode = SpineAuthorDisplayMode.TITLE_ONLY,
    )
  }

  fun tryMeasureAuthor(candidateText: String): TextLayoutResult? {
    var authorSp =
      when {
        thicknessDp >= 34f -> 8.6f
        thicknessDp >= 22f -> 7.6f
        else -> (thicknessDp * 0.34f).coerceIn(5.4f, 6.8f)
      }
    var measuredAuthor: TextLayoutResult
    while (true) {
      val authorStyle =
        typography.editorialKicker.copy(
          fontSize = authorSp.sp,
          lineHeight = (authorSp * 1.15f).sp,
          letterSpacing = if (thicknessDp >= 22f) 0.22.sp else 0.10.sp,
        )
      measuredAuthor =
        textMeasurer.measure(
          text = AnnotatedString(candidateText),
          style = authorStyle,
          overflow = TextOverflow.Clip,
          maxLines = 1,
          constraints = Constraints(maxWidth = authorMaxW),
        )
      val fitsCross = measuredAuthor.size.height <= usableCrossPx
      val fitsSpan = !measuredAuthor.didOverflowWidth && !measuredAuthor.hasVisualOverflow
      if (fitsCross && (fitsSpan || authorSp <= 5.0f)) {
        break
      }
      if (authorSp <= 5.0f) {
        break
      }
      authorSp = (authorSp - 0.5f).coerceAtLeast(5.0f)
    }
    val fitsCrossFinal = measuredAuthor.size.height <= usableCrossPx * 1.15f
    val fitsSpanFinal = !measuredAuthor.didOverflowWidth && !measuredAuthor.hasVisualOverflow
    return if (fitsCrossFinal && fitsSpanFinal && measuredAuthor.size.width <= authorMaxW) {
      measuredAuthor
    } else {
      null
    }
  }

  val allAuthorsLayout = tryMeasureAuthor(cleanAuthor)
  if (allAuthorsLayout != null) {
    return SpineTypographyResolution(
      titleLayout = measuredTitle,
      authorLayout = allAuthorsLayout,
      titleText = cleanTitle,
      authorText = cleanAuthor,
      authorDisplayMode = SpineAuthorDisplayMode.ALL_AUTHORS,
    )
  }

  val primaryAuthor = extractPrimarySpineAuthor(cleanAuthor)
  if (primaryAuthor.isNotEmpty() && primaryAuthor != cleanAuthor) {
    val primaryAuthorLayout = tryMeasureAuthor(primaryAuthor)
    if (primaryAuthorLayout != null) {
      return SpineTypographyResolution(
        titleLayout = measuredTitle,
        authorLayout = primaryAuthorLayout,
        titleText = cleanTitle,
        authorText = primaryAuthor,
        authorDisplayMode = SpineAuthorDisplayMode.PRIMARY_AUTHOR,
      )
    }
  }

  return SpineTypographyResolution(
    titleLayout = measuredTitle,
    authorLayout = null,
    titleText = cleanTitle,
    authorText = "",
    authorDisplayMode = SpineAuthorDisplayMode.TITLE_ONLY,
  )
}

