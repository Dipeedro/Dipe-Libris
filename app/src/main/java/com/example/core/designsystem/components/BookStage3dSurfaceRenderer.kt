package com.example.core.designsystem.components

import android.graphics.Bitmap
import android.graphics.LinearGradient as AndroidLinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.RadialGradient as AndroidRadialGradient
import android.graphics.Rect as AndroidRect
import android.graphics.RectF
import android.graphics.Shader as AndroidShader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private const val STAGE_MIN_HOMOGRAPHY_AREA_PX2 = 0.65f
private const val GRAZING_SOLID_FALLBACK_MAX_AREA_PX2 = 3.2f
private const val MAX_SPINE_GRID_ROWS = BookStage3dDefaults.CORNER_CURVE_STEPS * 2 + 1
private const val MAX_SPINE_GRID_COLS = BookStage3dDefaults.SPINE_SEGMENT_COUNT
private const val MAX_SPINE_GRID_CELLS = MAX_SPINE_GRID_ROWS * MAX_SPINE_GRID_COLS
private const val MAX_SPINE_GRID_VERTS = (MAX_SPINE_GRID_ROWS + 1) * (MAX_SPINE_GRID_COLS + 1)
private const val MAX_SPINE_BOUNDARY_EDGES = MAX_SPINE_GRID_CELLS * 4
private const val MAX_END_CAP_QUADS = 128
private const val MAX_END_CAP_EDGES = MAX_END_CAP_QUADS * 4
private const val MAX_PAGE_QUADS = 64
private const val MAX_PAGE_EDGES = MAX_PAGE_QUADS * 4
private const val MAX_GROOVE_SEGMENTS = BookStage3dDefaults.GROOVE_SEGMENT_COUNT
private const val MAX_GROOVE_EDGES = MAX_GROOVE_SEGMENTS * 4

internal class StageSortableSpinePart {
  var quad: BookStageQuad2D = BookStageQuad2D(Offset.Zero, Offset.Zero, Offset.Zero, Offset.Zero)
  var normal3d: StageVec3 = StageVec3(0f, 0f, -1f)
  var normalStart3d: StageVec3 = StageVec3(0f, 0f, -1f)
  var normalEnd3d: StageVec3 = StageVec3(0f, 0f, -1f)
  var depthZ: Float = 0f
  var shadeFactor: Float = 0f
  var shadeFactorStart: Float = 0f
  var shadeFactorEnd: Float = 0f
  var gridRow: Int = 0
  var gridCol: Int = 0
}

internal class StageSortablePagePart {
  var quad: BookStageQuad2D = BookStageQuad2D(Offset.Zero, Offset.Zero, Offset.Zero, Offset.Zero)
  var normal3d: StageVec3 = StageVec3(0f, 0f, -1f)
  var normalStart3d: StageVec3 = StageVec3(0f, 0f, -1f)
  var normalEnd3d: StageVec3 = StageVec3(0f, 0f, -1f)
  var arcZeroAtStart: Boolean = true
  var depthZ: Float = 0f
  var faceWidthPx: Float = 1f
  var faceHeightPx: Float = 1f
  var isStackHorizontal: Boolean = true
  var frontAtZero: Boolean = true
  var isCenterFace: Boolean = false
  var hasSpineOcclusion: Boolean = false
  var extendArcStart: Boolean = false
  var extendArcEnd: Boolean = false
  val stripHomographyMatrix = Matrix()
  var hasHomography: Boolean = false
}

/**
 * Reusable off-draw scratch buffers guaranteeing zero object allocations inside Canvas `onDraw`.
 */
internal class StageDrawScratch {
  val homographyMatrix = Matrix()
  val spineHomographyMatrix = Matrix()
  val srcPoints = FloatArray(8)
  val dstPoints = FloatArray(8)
  val matrixValues = FloatArray(9)

  val frontRoundedPath = AndroidPath()
  val backRoundedPath = AndroidPath()
  val localRectClipPath = AndroidPath()
  val overhangMaskPath = AndroidPath()
  val masterSpinePath = AndroidPath()
  val spineCellPath = AndroidPath()
  val masterPagePath = AndroidPath()
  val pageLineBasePath = AndroidPath()
  val pageLineSignaturePath = AndroidPath()
  val endCapContourPath = AndroidPath()
  val endCapCellPath = AndroidPath()
  val cornerRadiiScratch = FloatArray(8)
  val tempRectF = RectF()
  val pageClipRectF = RectF()

  val srcCropRect = AndroidRect()
  val dstDrawRect = RectF()
  val prevDrawableBounds = AndroidRect()

  val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { isDither = true }
  val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
  val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
  val shaderPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
    style = Paint.Style.FILL
    isDither = true
  }
  val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
    isDither = true
  }
  val shadowOvalRect = RectF()
  val shadowMatrix = Matrix()
  val shadowStopPositions = floatArrayOf(0.0f, 0.16f, 0.34f, 0.54f, 0.72f, 0.88f, 1.0f)
  val shadowStopAlphaCurves = floatArrayOf(1.00f, 0.88f, 0.64f, 0.36f, 0.16f, 0.045f, 0.0f)
  val shadowStopColors = IntArray(7)
  var ambientShadowShader: AndroidRadialGradient? = null
  var ambientCachedRgb: Int = 0
  var ambientCachedAlphaInt: Int = -1
  var contactShadowShader: AndroidRadialGradient? = null
  var contactCachedRgb: Int = 0
  var contactCachedAlphaInt: Int = -1

  val surfaceSheenMatrix = Matrix()
  val surfaceSheenStopColors = IntArray(5)
  val clothSheenStopPositions = floatArrayOf(0.0f, 0.25f, 0.52f, 0.78f, 1.0f)
  val clothSheenAlphaCurves = floatArrayOf(0.0f, 0.48f, 0.90f, 0.42f, 0.0f)
  val matteSheenStopPositions = floatArrayOf(0.0f, 0.22f, 0.46f, 0.72f, 1.0f)
  val matteSheenAlphaCurves = floatArrayOf(0.0f, 0.36f, 1.00f, 0.32f, 0.0f)
  val paperSheenStopPositions = floatArrayOf(0.0f, 0.30f, 0.55f, 0.80f, 1.0f)
  val paperSheenAlphaCurves = floatArrayOf(0.0f, 0.62f, 0.88f, 0.58f, 0.0f)
  var clothSheenShader: AndroidLinearGradient? = null
  var matteSheenShader: AndroidLinearGradient? = null
  var paperSheenShader: AndroidLinearGradient? = null
  var cachedSheenRgb: Int = -1

  val quadPath = Path()
  val accentPath = Path()

  val spinePartsPool: ArrayList<StageSortableSpinePart> = ArrayList(MAX_SPINE_GRID_CELLS)
  val pagePartsPool: ArrayList<StageSortablePagePart> = ArrayList(MAX_PAGE_QUADS)
  val cornerRimScratch: ArrayList<BookStageBoardCornerQuad3D> = ArrayList(24)

  val spineCellVisible = BooleanArray(MAX_SPINE_GRID_CELLS)
  val spineVertX = FloatArray(MAX_SPINE_GRID_VERTS)
  val spineVertY = FloatArray(MAX_SPINE_GRID_VERTS)
  val spineVertOutCount = IntArray(MAX_SPINE_GRID_VERTS)
  val spineVertOutEdge0 = IntArray(MAX_SPINE_GRID_VERTS)
  val spineVertOutEdge1 = IntArray(MAX_SPINE_GRID_VERTS)
  val spineEdgeFrom = IntArray(MAX_SPINE_BOUNDARY_EDGES)
  val spineEdgeTo = IntArray(MAX_SPINE_BOUNDARY_EDGES)
  val spineEdgeDir = IntArray(MAX_SPINE_BOUNDARY_EDGES)
  val spineEdgeUsed = BooleanArray(MAX_SPINE_BOUNDARY_EDGES)

  val endCapScratchList: ArrayList<BookStageSpineEndCapQuad3D> = ArrayList(MAX_END_CAP_QUADS)
  val capEdgeP0x = FloatArray(MAX_END_CAP_EDGES)
  val capEdgeP0y = FloatArray(MAX_END_CAP_EDGES)
  val capEdgeP1x = FloatArray(MAX_END_CAP_EDGES)
  val capEdgeP1y = FloatArray(MAX_END_CAP_EDGES)
  val capEdgeCancelled = BooleanArray(MAX_END_CAP_EDGES)
  val capEdgeVisited = BooleanArray(MAX_END_CAP_EDGES)
  val capEdgeQuadIdx = IntArray(MAX_END_CAP_EDGES)
  val capQuadOrder = IntArray(MAX_END_CAP_QUADS)

  val pageEdgeP0x = FloatArray(MAX_PAGE_EDGES)
  val pageEdgeP0y = FloatArray(MAX_PAGE_EDGES)
  val pageEdgeP1x = FloatArray(MAX_PAGE_EDGES)
  val pageEdgeP1y = FloatArray(MAX_PAGE_EDGES)
  val pageEdgeCancelled = BooleanArray(MAX_PAGE_EDGES)
  val pageEdgeVisited = BooleanArray(MAX_PAGE_EDGES)
  val pageEdgeQuadIdx = IntArray(MAX_PAGE_EDGES)
  val pageOverlayStopPositions = FloatArray(5)
  val pageOverlayStopColors = IntArray(5)
  val hingeStrokeColors = IntArray(4)
  val hingeStrokePositions = floatArrayOf(0f, 0.08f, 0.35f, 1f)

  val grooveMasterPath = AndroidPath()
  val grooveCellPath = AndroidPath()
  val grooveStripMatrix = Matrix()
  val grooveOrder = IntArray(MAX_GROOVE_SEGMENTS)
  val grooveEdgeP0x = FloatArray(MAX_GROOVE_EDGES)
  val grooveEdgeP0y = FloatArray(MAX_GROOVE_EDGES)
  val grooveEdgeP1x = FloatArray(MAX_GROOVE_EDGES)
  val grooveEdgeP1y = FloatArray(MAX_GROOVE_EDGES)
  val grooveEdgeCancelled = BooleanArray(MAX_GROOVE_EDGES)
  val grooveEdgeVisited = BooleanArray(MAX_GROOVE_EDGES)
  val grooveEdgeQuadIdx = IntArray(MAX_GROOVE_EDGES)
  val grooveVisibleMask = BooleanArray(MAX_GROOVE_SEGMENTS)
  val grooveOverlayStopColors = IntArray(3)
  val grooveOverlayStopPositions = FloatArray(3)
  val outerShellParts = IntArray(5)
  val outerShellDepths = FloatArray(5)
  val outerShellTies = IntArray(5)

  val spineTextureMatrix = Matrix()
  var spineLabelBitmap: Bitmap? = null
  val spineLabelCanvas = android.graphics.Canvas()
  val spineLabelDrawScope = CanvasDrawScope()
  var cachedSpineTitleRef: TextLayoutResult? = null
  var cachedSpineAuthorRef: TextLayoutResult? = null
  var cachedSpineArcW: Float = -1f
  var cachedSpineBodyH: Float = -1f
  var cachedSpineOnArgb: Int = 0
  var cachedSpineRuleArgb: Int = 0

  var headbandWeaveBitmap: Bitmap? = null
  var cachedHeadbandTerraArgb: Int = 0
  var cachedHeadbandCreamArgb: Int = 0
  val headbandHomographyMatrix = Matrix()

  val patinaMatrix = Matrix()
  val spinePatinaVerts = FloatArray(MAX_SPINE_GRID_CELLS * 12)
  val spinePatinaTexs = FloatArray(MAX_SPINE_GRID_CELLS * 12)
}

internal data class StageTypographicFrontLayouts(
  // Marco 3.1 canonical front artwork, shared with the 2D Biblioteca cover.
  // Null only on the photo path, where the typographic front is not drawn.
  val canonicalSpec: CanonicalTypographicCoverSpec? = null,
  val canonicalLayouts: CanonicalTypographicCoverLayouts? = null,
  val titleLayout: TextLayoutResult,
  val authorLayout: TextLayoutResult,
  val monogramLayout: TextLayoutResult?,
  val spineTitleLayout: TextLayoutResult?,
  val spineAuthorLayout: TextLayoutResult? = null,
  val spineTitleText: String = "",
  val spineAuthorText: String = "",
)

internal data class StageBackCoverPreparedData(
  val compositionSpec: BackArtworkCompositionSpec,
  val preparedGeometry: BackArtworkPreparedGeometry,
  val baseBrush: Brush,
  val upperCushionBrush: Brush?,
  val spineCreaseBrush: Brush,
  val primaryLabelLayout: TextLayoutResult?,
  val yearLayout: TextLayoutResult?,
  val pagesLayout: TextLayoutResult?,
  val showDecorativeHeader: Boolean,
  val isDecorativeBadge: Boolean,
  val ruleWidthPx: Float,
)

internal fun populateStageCoverRoundedPath(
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

internal fun populateStageOverhangMaskPath(
  coverW: Float,
  coverH: Float,
  spineRadiusPx: Float,
  foreRadiusPx: Float,
  spineInsetPx: Float,
  overhangForePx: Float,
  overhangVertPx: Float,
  pageSpineRadiusX: Float,
  pageSpineRadiusY: Float,
  pageForeRadiusX: Float,
  pageForeRadiusY: Float,
  mirrorHorizontally: Boolean,
  outPath: AndroidPath,
  outRect: RectF,
  radiiScratch: FloatArray,
) {
  populateStageCoverRoundedPath(
    widthPx = coverW,
    heightPx = coverH,
    spineRadiusPx = spineRadiusPx,
    foreRadiusPx = foreRadiusPx,
    mirrorHorizontally = mirrorHorizontally,
    outPath = outPath,
    outRect = outRect,
    radiiScratch = radiiScratch,
  )
  val holeLeft = if (mirrorHorizontally) overhangForePx else spineInsetPx
  val holeRight = if (mirrorHorizontally) coverW - spineInsetPx else coverW - overhangForePx
  val holeTop = overhangVertPx
  val holeBot = coverH - overhangVertPx
  if (holeRight > holeLeft + 0.5f && holeBot > holeTop + 0.5f) {
    val leftRx = if (mirrorHorizontally) pageForeRadiusX else pageSpineRadiusX
    val leftRy = if (mirrorHorizontally) pageForeRadiusY else pageSpineRadiusY
    val rightRx = if (mirrorHorizontally) pageSpineRadiusX else pageForeRadiusX
    val rightRy = if (mirrorHorizontally) pageSpineRadiusY else pageForeRadiusY
    radiiScratch[0] = leftRx
    radiiScratch[1] = leftRy
    radiiScratch[2] = rightRx
    radiiScratch[3] = rightRy
    radiiScratch[4] = rightRx
    radiiScratch[5] = rightRy
    radiiScratch[6] = leftRx
    radiiScratch[7] = leftRy
    outRect.set(holeLeft, holeTop, holeRight, holeBot)
    outPath.addRoundRect(outRect, radiiScratch, AndroidPath.Direction.CCW)
  }
  outPath.fillType = AndroidPath.FillType.EVEN_ODD
}

internal fun computeStageFaceHomography(
  sourceWidth: Float,
  sourceHeight: Float,
  quad: BookStageQuad2D,
  outMatrix: Matrix,
  srcScratch: FloatArray,
  dstScratch: FloatArray,
  matrixValuesScratch: FloatArray,
  minAreaPx2: Float = STAGE_MIN_HOMOGRAPHY_AREA_PX2,
  minSourceDimPx: Float = 0.5f,
): Boolean {
  if (!sourceWidth.isFinite() || !sourceHeight.isFinite()) return false
  if (sourceWidth <= minSourceDimPx || sourceHeight <= minSourceDimPx) return false
  val area = quad.signedScreenArea()
  if (!area.isFinite() || area <= minAreaPx2) return false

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

  val c0 = (tr.x - tl.x) * (br.y - tr.y) - (tr.y - tl.y) * (br.x - tr.x)
  val c1 = (br.x - tr.x) * (bl.y - br.y) - (br.y - tr.y) * (bl.x - br.x)
  val c2 = (bl.x - br.x) * (tl.y - bl.y) - (bl.y - br.y) * (tl.x - bl.x)
  val c3 = (tl.x - bl.x) * (tr.y - tl.y) - (tl.y - bl.y) * (tr.x - tl.x)
  if (c0 <= 0.01f || c1 <= 0.01f || c2 <= 0.01f || c3 <= 0.01f) return false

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
  if (!outMatrix.setPolyToPoly(srcScratch, 0, dstScratch, 0, 4)) return false
  outMatrix.getValues(matrixValuesScratch)
  for (v in matrixValuesScratch) {
    if (!v.isFinite()) return false
  }
  return true
}

/**
 * Renders the complete closed physical hardcover 3D book solid + independent ground contact shadow.
 */
internal fun DrawScope.renderCinematicBookStage(
  projection: BookStage3dProjection,
  material: BookStageMaterialPalette,
  coverW: Float,
  coverH: Float,
  spineRadiusPx: Float,
  foreRadiusPx: Float,
  loadedDrawable: Drawable?,
  isPhotoLoading: Boolean,
  loadingBackdropColor: Color,
  contentScale: ContentScale,
  coverPaletteEntry: com.example.core.designsystem.DipeCoverPaletteEntry,
  pageEdgeLight: Color,
  pageEdgeShadow: Color,
  frontLayouts: StageTypographicFrontLayouts?,
  backPrepared: StageBackCoverPreparedData,
  scratch: StageDrawScratch,
  clothPatina: CachedClothPatinaResource? = null,
  clothPatinaIntensity: Float = CLOTH_PATINA_DEFAULT_INTENSITY,
) {
  // 1. Independent grounded shadow (never HWUI shadowElevation)
  renderGroundContactShadow(
    projection = projection,
    material = material,
    scratch = scratch,
  )

  // Extract inner board quads directly from Stage 1A rim faces so rounded corners align 1:1
  val frontTopRim = projection.faceByRole(BookStageFaceRole.FRONT_BOARD_TOP_RIM)
  val frontForeRim = projection.faceByRole(BookStageFaceRole.FRONT_BOARD_FORE_RIM)
  val frontBotRim = projection.faceByRole(BookStageFaceRole.FRONT_BOARD_BOTTOM_RIM)
  val backTopRim = projection.faceByRole(BookStageFaceRole.BACK_BOARD_TOP_RIM)
  val backForeRim = projection.faceByRole(BookStageFaceRole.BACK_BOARD_FORE_RIM)
  val backBotRim = projection.faceByRole(BookStageFaceRole.BACK_BOARD_BOTTOM_RIM)

  val frontOverhangQuad =
    if (frontTopRim != null && frontBotRim != null) {
      BookStageQuad2D(
        topLeft = frontTopRim.quad.topRight,      // inner[1]: Fore-Top
        topRight = frontTopRim.quad.topLeft,      // inner[0]: Spine-Top
        bottomRight = frontBotRim.quad.bottomLeft, // inner[3]: Spine-Bottom
        bottomLeft = frontBotRim.quad.bottomRight, // inner[2]: Fore-Bottom
      )
    } else null

  val backOverhangQuad =
    if (backTopRim != null && backBotRim != null) {
      BookStageQuad2D(
        topLeft = backTopRim.quad.bottomLeft,    // inner[5]: Spine-Top
        topRight = backTopRim.quad.bottomRight,  // inner[4]: Fore-Top
        bottomRight = backBotRim.quad.topRight,  // inner[7]: Fore-Bottom
        bottomLeft = backBotRim.quad.topLeft,    // inner[6]: Spine-Bottom
      )
    } else null

  fun drawVisibleOverhangUndersides() {
    var drewFrontOverhang = false
    var drewBackOverhang = false
    for (face in projection.visibleOrderedFaces) {
      when (face.role) {
        BookStageFaceRole.BACK_OVERHANG_TOP_LIP,
        BookStageFaceRole.BACK_OVERHANG_FORE_LIP,
        BookStageFaceRole.BACK_OVERHANG_BOTTOM_LIP,
        -> {
          if (!drewBackOverhang && backOverhangQuad != null) {
            drewBackOverhang = true
            renderOverhangUnderside(
              innerQuad = backOverhangQuad,
              faceNormal = face.normal3d,
              coverW = coverW,
              coverH = coverH,
              spineRadiusPx = spineRadiusPx,
              foreRadiusPx = foreRadiusPx,
              projection = projection,
              material = material,
              mirrorHorizontally = false,
              scratch = scratch,
            )
          }
        }

        BookStageFaceRole.FRONT_OVERHANG_TOP_LIP,
        BookStageFaceRole.FRONT_OVERHANG_FORE_LIP,
        BookStageFaceRole.FRONT_OVERHANG_BOTTOM_LIP,
        -> {
          if (!drewFrontOverhang && frontOverhangQuad != null) {
            drewFrontOverhang = true
            renderOverhangUnderside(
              innerQuad = frontOverhangQuad,
              faceNormal = face.normal3d,
              coverW = coverW,
              coverH = coverH,
              spineRadiusPx = spineRadiusPx,
              foreRadiusPx = foreRadiusPx,
              projection = projection,
              material = material,
              mirrorHorizontally = true,
              scratch = scratch,
            )
          }
        }

        else -> Unit
      }
    }
  }

  fun drawBoardRimLayer(targetLayer: BookStageDepthLayer) {
    for (face in projection.visibleOrderedFaces) {
      if (face.depthLayer != targetLayer) continue
      when (face.role) {
        BookStageFaceRole.BACK_BOARD_TOP_RIM,
        BookStageFaceRole.BACK_BOARD_BOTTOM_RIM,
        BookStageFaceRole.FRONT_BOARD_TOP_RIM,
        BookStageFaceRole.FRONT_BOARD_BOTTOM_RIM,
        ->
          renderBoardHorizontalRim(
            face = face,
            projection = projection,
            material = material,
            scratch = scratch,
          )

        BookStageFaceRole.BACK_BOARD_FORE_RIM,
        BookStageFaceRole.FRONT_BOARD_FORE_RIM,
        ->
          renderBoardForeRim(
            face = face,
            projection = projection,
            material = material,
            scratch = scratch,
          )

        else -> Unit
      }
    }

    renderBoardRimCornerQuads(
      targetLayer = targetLayer,
      projection = projection,
      material = material,
      scratch = scratch,
    )

    renderSpineBoardCornerRims(
      targetLayer = targetLayer,
      projection = projection,
      material = material,
      scratch = scratch,
    )
  }

  val hasVisibleFrontGroove =
    projection.grooveWidthPx > 0.5f && projection.frontGrooveSegments.any { it.isVisible }
  val hasVisibleBackGroove =
    projection.grooveWidthPx > 0.5f && projection.backGrooveSegments.any { it.isVisible }

  val isTypographicBook = loadedDrawable == null && !isPhotoLoading && frontLayouts != null
  val safePatinaIntensity = sanitizeClothPatinaIntensity(clothPatinaIntensity)
  val activeClothPatina =
    if (isTypographicBook && safePatinaIntensity > 0.001f) clothPatina else null
  // Marco 3.2: patina lives in final-arc (finished book) unwrapped-binding
  // space at every formation progress, like the spine label. Mapping it on
  // the formed arc made the front patina window drift while the book
  // formed and never match the flat 2D cover at handoff. At formation 1
  // final == formed, so the finished book renders pixel-identically.
  val sharedSpineArcW =
    projection.spineArcLengthFinalPx
      .coerceAtLeast(projection.spineArcLengthPx)
      .coerceAtLeast(projection.thicknessPx)
      .coerceAtLeast(1f)

  fun drawOuterCoverFace(face: BookStage3dFace) {
    when (face.role) {
      BookStageFaceRole.BACK_COVER ->
        renderBackCoverFace(
          face = face,
          coverW = coverW,
          coverH = coverH,
          spineRadiusPx = spineRadiusPx,
          foreRadiusPx = foreRadiusPx,
          grooveClipWidthPx = if (hasVisibleBackGroove) projection.grooveWidthPx else 0f,
          spineArcW = sharedSpineArcW,
          material = material,
          backPrepared = backPrepared,
          isTypographicBook = isTypographicBook,
          clothPatina = activeClothPatina,
          clothPatinaIntensity = safePatinaIntensity,
          scratch = scratch,
        )

      BookStageFaceRole.FRONT_COVER ->
        renderFrontCoverFace(
          face = face,
          coverW = coverW,
          coverH = coverH,
          spineRadiusPx = spineRadiusPx,
          foreRadiusPx = foreRadiusPx,
          grooveClipWidthPx = if (hasVisibleFrontGroove) projection.grooveWidthPx else 0f,
          spineArcW = sharedSpineArcW,
          loadedDrawable = loadedDrawable,
          isPhotoLoading = isPhotoLoading,
          loadingBackdropColor = loadingBackdropColor,
          contentScale = contentScale,
          coverPaletteEntry = coverPaletteEntry,
          material = material,
          pageEdgeLight = pageEdgeLight,
          pageEdgeShadow = pageEdgeShadow,
          frontLayouts = frontLayouts,
          clothPatina = activeClothPatina,
          clothPatinaIntensity = safePatinaIntensity,
          scratch = scratch,
        )

      else -> Unit
    }
  }

  // 2. Render structural depth layers in strict back-to-front painter's order.
  // Inner overhang undersides & spine end-cap interior surfaces (cavity bridge, headband step wall,
  // and inner overhang cheeks) sit behind the recessed page block and draw before it.
  // Woven headbands rest strictly atop the open page-block seam (`y <= yPageEnd` on top, `y >= yPageEnd`
  // on bottom), so whenever a page end face is open toward the camera (`isVisible`), its headband
  // is physically in front of the page plane and behind the nearer board rims & outer spine shell.
  val topHeadbandActive =
    projection.spineTopEndCap.isVisible &&
      projection.spineTopEndCap.quads.any {
        it.isVisible && it.partKind == BookStageSpineEndCapPartKind.WOVEN_HEADBAND
      }
  val botHeadbandActive =
    projection.spineBottomEndCap.isVisible &&
      projection.spineBottomEndCap.quads.any {
        it.isVisible && it.partKind == BookStageSpineEndCapPartKind.WOVEN_HEADBAND
      }


  drawBoardRimLayer(BookStageDepthLayer.FAR_BOARD_DETAIL)
  renderEndCapInteriorClosures(
    projection = projection,
    material = material,
    scratch = scratch,
  )
  drawVisibleOverhangUndersides()

  renderCurvedRecessedPageBlock(
    projection = projection,
    material = material,
    scratch = scratch,
  )


  if (topHeadbandActive) {
    renderEndCapWovenHeadband(
      endCap = projection.spineTopEndCap,
      projection = projection,
      material = material,
      scratch = scratch,
    )
  }
  if (botHeadbandActive) {
    renderEndCapWovenHeadband(
      endCap = projection.spineBottomEndCap,
      projection = projection,
      material = material,
      scratch = scratch,
    )
  }

  drawBoardRimLayer(BookStageDepthLayer.NEAR_BOARD_DETAIL)

  // 3. Decoupled outer shell ordering across front/back covers, 3D French Grooves, and curved spine.
  // Part IDs: 0 = BackCover, 1 = FrontCover, 2 = BackGroove, 3 = FrontGroove, 4 = CurvedSpine
  var outerCount = 0
  val backCoverFace = if (projection.backFace.isVisible) projection.backFace else null
  val frontCoverFace = if (projection.frontFace.isVisible) projection.frontFace else null

  if (backCoverFace != null) {
    scratch.outerShellParts[outerCount] = 0
    scratch.outerShellDepths[outerCount] = backCoverFace.depthZ
    scratch.outerShellTies[outerCount] = 0
    outerCount++
  }
  if (frontCoverFace != null) {
    scratch.outerShellParts[outerCount] = 1
    scratch.outerShellDepths[outerCount] = frontCoverFace.depthZ
    scratch.outerShellTies[outerCount] = 0
    outerCount++
  }
  if (hasVisibleBackGroove) {
    var zSum = 0f
    var n = 0
    for (s in projection.backGrooveSegments) {
      if (s.isVisible) {
        zSum += s.depthZ
        n++
      }
    }
    scratch.outerShellParts[outerCount] = 2
    scratch.outerShellDepths[outerCount] = if (n > 0) zSum / n.toFloat() else projection.backFace.depthZ
    scratch.outerShellTies[outerCount] = 1
    outerCount++
  }
  if (hasVisibleFrontGroove) {
    var zSum = 0f
    var n = 0
    for (s in projection.frontGrooveSegments) {
      if (s.isVisible) {
        zSum += s.depthZ
        n++
      }
    }
    scratch.outerShellParts[outerCount] = 3
    scratch.outerShellDepths[outerCount] = if (n > 0) zSum / n.toFloat() else projection.frontFace.depthZ
    scratch.outerShellTies[outerCount] = 1
    outerCount++
  }
  if (projection.hasVisibleCurvedSpine) {
    scratch.outerShellParts[outerCount] = 4
    scratch.outerShellDepths[outerCount] = projection.visibleCurvedSpineDepthZ
    scratch.outerShellTies[outerCount] = 2
    outerCount++
  }

  for (i in 1 until outerCount) {
    val keyPart = scratch.outerShellParts[i]
    val keyZ = scratch.outerShellDepths[i]
    val keyTie = scratch.outerShellTies[i]
    var j = i - 1
    while (j >= 0) {
      val candZ = scratch.outerShellDepths[j]
      val candTie = scratch.outerShellTies[j]
      val shouldSwap =
        if (abs(candZ - keyZ) <= 1.25f && candTie != keyTie) {
          candTie > keyTie
        } else {
          candZ < keyZ
        }
      if (!shouldSwap) break
      scratch.outerShellParts[j + 1] = scratch.outerShellParts[j]
      scratch.outerShellDepths[j + 1] = candZ
      scratch.outerShellTies[j + 1] = candTie
      j--
    }
    scratch.outerShellParts[j + 1] = keyPart
    scratch.outerShellDepths[j + 1] = keyZ
    scratch.outerShellTies[j + 1] = keyTie
  }

  for (i in 0 until outerCount) {
    when (scratch.outerShellParts[i]) {
      0 -> if (backCoverFace != null) drawOuterCoverFace(backCoverFace)
      1 -> if (frontCoverFace != null) drawOuterCoverFace(frontCoverFace)
      2 ->
        renderFrenchGrooveBand(
          isFront = false,
          projection = projection,
          material = material,
          coverW = coverW,
          coverH = coverH,
          spineArcW = sharedSpineArcW,
          loadedDrawable = loadedDrawable,
          isPhotoLoading = isPhotoLoading,
          loadingBackdropColor = loadingBackdropColor,
          contentScale = contentScale,
          coverPaletteEntry = coverPaletteEntry,
          frontLayouts = frontLayouts,
          backPrepared = backPrepared,
          clothPatina = activeClothPatina,
          clothPatinaIntensity = safePatinaIntensity,
          scratch = scratch,
        )
      3 ->
        renderFrenchGrooveBand(
          isFront = true,
          projection = projection,
          material = material,
          coverW = coverW,
          coverH = coverH,
          spineArcW = sharedSpineArcW,
          loadedDrawable = loadedDrawable,
          isPhotoLoading = isPhotoLoading,
          loadingBackdropColor = loadingBackdropColor,
          contentScale = contentScale,
          coverPaletteEntry = coverPaletteEntry,
          frontLayouts = frontLayouts,
          backPrepared = backPrepared,
          clothPatina = activeClothPatina,
          clothPatinaIntensity = safePatinaIntensity,
          scratch = scratch,
        )
      4 ->
        renderCrownedSpine(
          projection = projection,
          material = material,
          frontLayouts = frontLayouts,
          clothPatina = activeClothPatina,
          clothPatinaIntensity = safePatinaIntensity,
          scratch = scratch,
        )
    }
  }

}

private fun BookStage3dProjection.faceByRole(role: BookStageFaceRole): BookStage3dFace? {
  for (face in faces) {
    if (face.role == role) return face
  }
  return null
}

private fun populateCachedShadowShader(
  color: Color,
  maxAlpha: Float,
  scratch: StageDrawScratch,
  isAmbient: Boolean,
): AndroidRadialGradient {
  val baseRgb = color.toArgb() and 0x00FFFFFF
  val maxAlphaInt = (maxAlpha.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
  val cachedShader =
    if (isAmbient &&
      scratch.ambientShadowShader != null &&
      scratch.ambientCachedRgb == baseRgb &&
      scratch.ambientCachedAlphaInt == maxAlphaInt
    ) {
      scratch.ambientShadowShader
    } else if (!isAmbient &&
      scratch.contactShadowShader != null &&
      scratch.contactCachedRgb == baseRgb &&
      scratch.contactCachedAlphaInt == maxAlphaInt
    ) {
      scratch.contactShadowShader
    } else {
      null
    }
  if (cachedShader != null) return cachedShader

  val curves = scratch.shadowStopAlphaCurves
  val cols = scratch.shadowStopColors
  for (i in cols.indices) {
    val a = (maxAlphaInt * curves[i]).roundToInt().coerceIn(0, 255)
    cols[i] = (a shl 24) or baseRgb
  }
  val created =
    AndroidRadialGradient(
      0f,
      0f,
      1f,
      cols,
      scratch.shadowStopPositions,
      AndroidShader.TileMode.CLAMP,
    )
  if (isAmbient) {
    scratch.ambientShadowShader = created
    scratch.ambientCachedRgb = baseRgb
    scratch.ambientCachedAlphaInt = maxAlphaInt
  } else {
    scratch.contactShadowShader = created
    scratch.contactCachedRgb = baseRgb
    scratch.contactCachedAlphaInt = maxAlphaInt
  }
  return created
}

private fun DrawScope.renderGroundContactShadow(
  projection: BookStage3dProjection,
  material: BookStageMaterialPalette,
  scratch: StageDrawScratch,
) {
  val s = projection.shadow
  if (s.spanPx <= 1f || s.opacityFactor <= 0.01f) return

  val gap = (s.groundY - s.bookBottomY).coerceAtLeast(0f)
  val lightBiasShift = s.spanPx * BookStage3dLighting.groundShadowLightOffsetFactor(projection)
  val ambientCenterX = s.centerX + s.contactBiasX * 0.45f + lightBiasShift
  val ambientCenterY = s.bookBottomY + max(2.dp.toPx(), gap + projection.heightPx * 0.008f)
  val ambientRadiusX = max(projection.thicknessPx * 0.95f, s.spanPx * 0.70f)
  val ambientRadiusY =
    max(
      8f,
      projection.thicknessPx * 0.24f + s.depthSpreadPx * 0.090f + projection.widthPx * 0.032f,
    )
  val ambientAlpha = (material.ambientShadowMaxAlpha * s.opacityFactor).coerceIn(0f, 0.46f)

  val contactCenterX = s.centerX + s.contactBiasX * 0.85f + lightBiasShift * 0.4f
  val contactCenterY = s.bookBottomY + min(gap * 0.55f, 1.8.dp.toPx())
  val contactRadiusX = max(projection.thicknessPx * 0.62f, s.spanPx * 0.50f)
  val contactRadiusY =
    max(
      5f,
      projection.thicknessPx * 0.13f + s.depthSpreadPx * 0.055f + projection.widthPx * 0.018f,
    )
  val contactAlpha = (material.contactShadowMaxAlpha * s.opacityFactor).coerceIn(0f, 0.74f)

  val ambientShader =
    populateCachedShadowShader(
      color = material.ambientShadowColor,
      maxAlpha = ambientAlpha,
      scratch = scratch,
      isAmbient = true,
    )
  val contactShader =
    populateCachedShadowShader(
      color = material.contactShadowColor,
      maxAlpha = contactAlpha,
      scratch = scratch,
      isAmbient = false,
    )

  drawIntoCanvas { canvas ->
    val native = canvas.nativeCanvas
    scratch.shadowPaint.style = Paint.Style.FILL
    scratch.shadowPaint.isAntiAlias = true
    scratch.shadowPaint.isDither = true
    scratch.shadowPaint.colorFilter = null
    scratch.shadowPaint.alpha = 255

    scratch.shadowMatrix.reset()
    scratch.shadowMatrix.setScale(ambientRadiusX, ambientRadiusY)
    scratch.shadowMatrix.postTranslate(ambientCenterX, ambientCenterY)
    ambientShader.setLocalMatrix(scratch.shadowMatrix)
    scratch.shadowPaint.shader = ambientShader
    scratch.shadowOvalRect.set(
      ambientCenterX - ambientRadiusX,
      ambientCenterY - ambientRadiusY,
      ambientCenterX + ambientRadiusX,
      ambientCenterY + ambientRadiusY,
    )
    native.drawOval(scratch.shadowOvalRect, scratch.shadowPaint)

    scratch.shadowMatrix.reset()
    scratch.shadowMatrix.setScale(contactRadiusX, contactRadiusY)
    scratch.shadowMatrix.postTranslate(contactCenterX, contactCenterY)
    contactShader.setLocalMatrix(scratch.shadowMatrix)
    scratch.shadowPaint.shader = contactShader
    scratch.shadowOvalRect.set(
      contactCenterX - contactRadiusX,
      contactCenterY - contactRadiusY,
      contactCenterX + contactRadiusX,
      contactCenterY + contactRadiusY,
    )
    native.drawOval(scratch.shadowOvalRect, scratch.shadowPaint)

    scratch.shadowPaint.shader = null
    scratch.shadowPaint.alpha = 255
  }
}

private fun DrawScope.renderOverhangUnderside(
  innerQuad: BookStageQuad2D,
  faceNormal: StageVec3,
  coverW: Float,
  coverH: Float,
  spineRadiusPx: Float,
  foreRadiusPx: Float,
  projection: BookStage3dProjection,
  material: BookStageMaterialPalette,
  mirrorHorizontally: Boolean,
  scratch: StageDrawScratch,
) {
  if (!computeStageFaceHomography(
      sourceWidth = coverW,
      sourceHeight = coverH,
      quad = innerQuad,
      outMatrix = scratch.homographyMatrix,
      srcScratch = scratch.srcPoints,
      dstScratch = scratch.dstPoints,
      matrixValuesScratch = scratch.matrixValues,
      minAreaPx2 = STAGE_MIN_HOMOGRAPHY_AREA_PX2,
    )
  ) {
    return
  }

  populateStageOverhangMaskPath(
    coverW = coverW,
    coverH = coverH,
    spineRadiusPx = spineRadiusPx,
    foreRadiusPx = foreRadiusPx,
    spineInsetPx = projection.spineInsetPx,
    overhangForePx = projection.overhangForePx,
    overhangVertPx = projection.overhangVertPx,
    pageSpineRadiusX = projection.pageSpineRadiusX,
    pageSpineRadiusY = projection.pageSpineRadiusY,
    pageForeRadiusX = projection.pageForeRadiusX,
    pageForeRadiusY = projection.pageForeRadiusY,
    mirrorHorizontally = mirrorHorizontally,
    outPath = scratch.overhangMaskPath,
    outRect = scratch.tempRectF,
    radiiScratch = scratch.cornerRadiiScratch,
  )

  val shadedColor =
    BookStage3dLighting.shadeSurfaceColor(
      baseColor = material.overhangLipColor,
      normal3d = faceNormal,
      specularColor = material.satinSpecularColor,
      lightStrength = 0.08f,
      shadowStrength = 0.35f,
      ambientDepthBias = 0.14f,
    )
  scratch.fillPaint.color = shadedColor.toArgb()

  drawIntoCanvas { canvas ->
    val native = canvas.nativeCanvas
    native.save()
    native.concat(scratch.homographyMatrix)
    native.drawPath(scratch.overhangMaskPath, scratch.fillPaint)
    native.restore()
  }
}

private fun shadeBoardRimWithCatchlight(
  baseEdgeColor: Color,
  normal3d: StageVec3,
  material: BookStageMaterialPalette,
): Color {
  val shaded =
    BookStage3dLighting.shadeSurfaceColor(
      baseColor = baseEdgeColor,
      normal3d = normal3d,
      specularColor = material.satinSpecularColor,
      lightStrength = 0.22f,
      shadowStrength = 0.28f,
    )
  if (material.rimHighlightAlpha <= 0f) return shaded
  val lum = BookStage3dLighting.directionalLuminance(normal3d)
  val rimMix = ((lum - 0.32f) / 0.68f).coerceIn(0f, 1f) * 0.16f
  return if (rimMix > 0.005f) lerp(shaded, material.rimHighlightColor, rimMix) else shaded
}

private fun DrawScope.renderBoardHorizontalRim(
  face: BookStage3dFace,
  projection: BookStage3dProjection,
  material: BookStageMaterialPalette,
  scratch: StageDrawScratch,
) {
  val q = projection.trimmedRimQuad(face.role) ?: face.quad
  val baseEdgeColor = lerp(material.boardRimOuterColor, material.boardRimInnerColor, 0.32f)
  val rimColor = shadeBoardRimWithCatchlight(baseEdgeColor, face.normal3d, material)

  val dxT = q.topRight.x - q.topLeft.x
  val dyT = q.topRight.y - q.topLeft.y
  val lenT = kotlin.math.hypot(dxT, dyT).coerceAtLeast(1f)
  val exT = (dxT / lenT) * 0.22f
  val eyT = (dyT / lenT) * 0.22f

  val dxB = q.bottomRight.x - q.bottomLeft.x
  val dyB = q.bottomRight.y - q.bottomLeft.y
  val lenB = kotlin.math.hypot(dxB, dyB).coerceAtLeast(1f)
  val exB = (dxB / lenB) * 0.22f
  val eyB = (dyB / lenB) * 0.22f

  fillScreenQuad(
    Offset(q.topLeft.x - exT, q.topLeft.y - eyT),
    Offset(q.topRight.x + exT, q.topRight.y + eyT),
    Offset(q.bottomRight.x + exB, q.bottomRight.y + eyB),
    Offset(q.bottomLeft.x - exB, q.bottomLeft.y - eyB),
    rimColor,
    scratch.quadPath,
  )
}

private fun DrawScope.renderBoardForeRim(
  face: BookStage3dFace,
  projection: BookStage3dProjection,
  material: BookStageMaterialPalette,
  scratch: StageDrawScratch,
) {
  val q = projection.trimmedRimQuad(face.role) ?: face.quad
  val baseColor = lerp(material.boardRimOuterColor, material.boardRimInnerColor, 0.28f)
  val shaded = shadeBoardRimWithCatchlight(baseColor, face.normal3d, material)

  val dxL = q.bottomLeft.x - q.topLeft.x
  val dyL = q.bottomLeft.y - q.topLeft.y
  val lenL = kotlin.math.hypot(dxL, dyL).coerceAtLeast(1f)
  val exL = (dxL / lenL) * 0.22f
  val eyL = (dyL / lenL) * 0.22f

  val dxR = q.bottomRight.x - q.topRight.x
  val dyR = q.bottomRight.y - q.topRight.y
  val lenR = kotlin.math.hypot(dxR, dyR).coerceAtLeast(1f)
  val exR = (dxR / lenR) * 0.22f
  val eyR = (dyR / lenR) * 0.22f

  fillScreenQuad(
    Offset(q.topLeft.x - exL, q.topLeft.y - eyL),
    Offset(q.topRight.x - exR, q.topRight.y - eyR),
    Offset(q.bottomRight.x + exR, q.bottomRight.y + eyR),
    Offset(q.bottomLeft.x + exL, q.bottomLeft.y + eyL),
    shaded,
    scratch.quadPath,
  )
}

private fun DrawScope.renderBoardRimCornerQuads(
  targetLayer: BookStageDepthLayer,
  projection: BookStage3dProjection,
  material: BookStageMaterialPalette,
  scratch: StageDrawScratch,
) {
  val list = scratch.cornerRimScratch
  list.clear()
  for (corner in projection.boardRimCornerQuads) {
    if (corner.depthLayer == targetLayer && corner.isVisible) {
      list.add(corner)
    }
  }
  if (list.isEmpty()) return
  list.sortByDescending { it.depthZ }

  val baseEdgeColor = lerp(material.boardRimOuterColor, material.boardRimInnerColor, 0.30f)
  for (corner in list) {
    val q = corner.quad
    val color = shadeBoardRimWithCatchlight(baseEdgeColor, corner.normal3d, material)
    // Tiny 0.25px overlap along the curved chord (tl->bl / tr->br) prevents Skia AA pinholes without poking outside
    val dxL = q.bottomLeft.x - q.topLeft.x
    val dyL = q.bottomLeft.y - q.topLeft.y
    val lenL = kotlin.math.hypot(dxL, dyL).coerceAtLeast(1f)
    val exL = (dxL / lenL) * 0.22f
    val eyL = (dyL / lenL) * 0.22f
    val dxR = q.bottomRight.x - q.topRight.x
    val dyR = q.bottomRight.y - q.topRight.y
    val lenR = kotlin.math.hypot(dxR, dyR).coerceAtLeast(1f)
    val exR = (dxR / lenR) * 0.22f
    val eyR = (dyR / lenR) * 0.22f

    fillScreenQuad(
      Offset(q.topLeft.x - exL, q.topLeft.y - eyL),
      Offset(q.topRight.x - exR, q.topRight.y - eyR),
      Offset(q.bottomRight.x + exR, q.bottomRight.y + eyR),
      Offset(q.bottomLeft.x + exL, q.bottomLeft.y + eyL),
      color,
      scratch.quadPath,
    )
  }
}

private fun ensurePagePartItem(scratch: StageDrawScratch, index: Int): StageSortablePagePart {
  while (scratch.pagePartsPool.size <= index) {
    scratch.pagePartsPool.add(StageSortablePagePart())
  }
  return scratch.pagePartsPool[index]
}

private fun prepareMasterPageBoundaryPath(
  parts: List<StageSortablePagePart>,
  partCount: Int,
  scratch: StageDrawScratch,
) {
  val count = partCount.coerceAtMost(MAX_PAGE_QUADS)
  val path = scratch.masterPagePath
  path.reset()
  path.fillType = AndroidPath.FillType.WINDING
  if (count <= 0) return

  val edgeCount = count * 4
  for (qi in 0 until count) {
    val q = parts[qi].quad
    val base = qi * 4
    scratch.pageEdgeP0x[base] = q.topLeft.x
    scratch.pageEdgeP0y[base] = q.topLeft.y
    scratch.pageEdgeP1x[base] = q.topRight.x
    scratch.pageEdgeP1y[base] = q.topRight.y
    scratch.pageEdgeQuadIdx[base] = qi
    scratch.pageEdgeCancelled[base] = false
    scratch.pageEdgeVisited[base] = false

    scratch.pageEdgeP0x[base + 1] = q.topRight.x
    scratch.pageEdgeP0y[base + 1] = q.topRight.y
    scratch.pageEdgeP1x[base + 1] = q.bottomRight.x
    scratch.pageEdgeP1y[base + 1] = q.bottomRight.y
    scratch.pageEdgeQuadIdx[base + 1] = qi
    scratch.pageEdgeCancelled[base + 1] = false
    scratch.pageEdgeVisited[base + 1] = false

    scratch.pageEdgeP0x[base + 2] = q.bottomRight.x
    scratch.pageEdgeP0y[base + 2] = q.bottomRight.y
    scratch.pageEdgeP1x[base + 2] = q.bottomLeft.x
    scratch.pageEdgeP1y[base + 2] = q.bottomLeft.y
    scratch.pageEdgeQuadIdx[base + 2] = qi
    scratch.pageEdgeCancelled[base + 2] = false
    scratch.pageEdgeVisited[base + 2] = false

    scratch.pageEdgeP0x[base + 3] = q.bottomLeft.x
    scratch.pageEdgeP0y[base + 3] = q.bottomLeft.y
    scratch.pageEdgeP1x[base + 3] = q.topLeft.x
    scratch.pageEdgeP1y[base + 3] = q.topLeft.y
    scratch.pageEdgeQuadIdx[base + 3] = qi
    scratch.pageEdgeCancelled[base + 3] = false
    scratch.pageEdgeVisited[base + 3] = false
  }

  val matchTolSq = 0.06f
  for (a in 0 until edgeCount) {
    if (scratch.pageEdgeCancelled[a]) continue
    val qa = scratch.pageEdgeQuadIdx[a]
    val a0x = scratch.pageEdgeP0x[a]
    val a0y = scratch.pageEdgeP0y[a]
    val a1x = scratch.pageEdgeP1x[a]
    val a1y = scratch.pageEdgeP1y[a]
    for (b in (a + 1) until edgeCount) {
      if (scratch.pageEdgeCancelled[b] || scratch.pageEdgeQuadIdx[b] == qa) continue
      val dx0 = a0x - scratch.pageEdgeP1x[b]
      val dy0 = a0y - scratch.pageEdgeP1y[b]
      if (dx0 * dx0 + dy0 * dy0 > matchTolSq) continue
      val dx1 = a1x - scratch.pageEdgeP0x[b]
      val dy1 = a1y - scratch.pageEdgeP0y[b]
      if (dx1 * dx1 + dy1 * dy1 <= matchTolSq) {
        scratch.pageEdgeCancelled[a] = true
        scratch.pageEdgeCancelled[b] = true
        break
      }
    }
  }

  var anyLoop = false
  for (startEdge in 0 until edgeCount) {
    if (scratch.pageEdgeCancelled[startEdge] || scratch.pageEdgeVisited[startEdge]) continue
    val startX = scratch.pageEdgeP0x[startEdge]
    val startY = scratch.pageEdgeP0y[startEdge]
    path.moveTo(startX, startY)
    anyLoop = true

    var currEdge = startEdge
    var steps = 0
    while (steps < edgeCount) {
      steps++
      scratch.pageEdgeVisited[currEdge] = true
      val endX = scratch.pageEdgeP1x[currEdge]
      val endY = scratch.pageEdgeP1y[currEdge]

      val dsx = endX - startX
      val dsy = endY - startY
      if (steps > 2 && dsx * dsx + dsy * dsy <= matchTolSq) {
        path.close()
        break
      }
      path.lineTo(endX, endY)

      var bestNext = -1
      var bestDistSq = 1.0f
      for (cand in 0 until edgeCount) {
        if (scratch.pageEdgeCancelled[cand] || scratch.pageEdgeVisited[cand]) continue
        val dx = scratch.pageEdgeP0x[cand] - endX
        val dy = scratch.pageEdgeP0y[cand] - endY
        val d2 = dx * dx + dy * dy
        if (d2 < bestDistSq) {
          bestDistSq = d2
          bestNext = cand
        }
      }
      if (bestNext < 0) {
        path.close()
        break
      }
      currEdge = bestNext
    }
  }

  if (!anyLoop) {
    for (qi in 0 until count) {
      val q = parts[qi].quad
      path.moveTo(q.topLeft.x, q.topLeft.y)
      path.lineTo(q.topRight.x, q.topRight.y)
      path.lineTo(q.bottomRight.x, q.bottomRight.y)
      path.lineTo(q.bottomLeft.x, q.bottomLeft.y)
      path.close()
    }
  }
}

private fun DrawScope.renderCurvedRecessedPageBlock(
  projection: BookStage3dProjection,
  material: BookStageMaterialPalette,
  scratch: StageDrawScratch,
) {
  var count = 0
  val pageDepth = projection.pageBlockDepthPx
  val foreStraightH = (projection.pageBlockHeightPx - 2f * projection.pageForeRadiusY).coerceAtLeast(1f)
  val horizStraightW =
    (projection.pageBlockWidthPx - projection.pageSpineRadiusX - projection.pageForeRadiusX).coerceAtLeast(1f)

  if (projection.pageForeCenterFace.isVisible) {
    val item = ensurePagePartItem(scratch, count++)
    item.quad = projection.pageForeCenterFace.quad
    item.normal3d = projection.pageForeCenterFace.normal3d
    item.normalStart3d = projection.pageForeCenterFace.normal3d
    item.normalEnd3d = projection.pageForeCenterFace.normal3d
    item.arcZeroAtStart = true
    item.depthZ = projection.pageForeCenterFace.depthZ
    item.faceWidthPx = pageDepth
    item.faceHeightPx = foreStraightH
    item.isStackHorizontal = true
    item.frontAtZero = true
    item.isCenterFace = true
    item.hasSpineOcclusion = false
    item.extendArcStart = false
    item.extendArcEnd = false
  }

  if (projection.pageTopCenterFace.isVisible) {
    val item = ensurePagePartItem(scratch, count++)
    item.quad = projection.pageTopCenterFace.quad
    item.normal3d = projection.pageTopCenterFace.normal3d
    item.normalStart3d = projection.pageTopCenterFace.normal3d
    item.normalEnd3d = projection.pageTopCenterFace.normal3d
    item.arcZeroAtStart = true
    item.depthZ = projection.pageTopCenterFace.depthZ
    item.faceWidthPx = horizStraightW
    item.faceHeightPx = pageDepth
    item.isStackHorizontal = false
    item.frontAtZero = false
    item.isCenterFace = true
    item.hasSpineOcclusion = true
    item.extendArcStart = false
    item.extendArcEnd = false
  }

  if (projection.pageBottomCenterFace.isVisible) {
    val item = ensurePagePartItem(scratch, count++)
    item.quad = projection.pageBottomCenterFace.quad
    item.normal3d = projection.pageBottomCenterFace.normal3d
    item.normalStart3d = projection.pageBottomCenterFace.normal3d
    item.normalEnd3d = projection.pageBottomCenterFace.normal3d
    item.arcZeroAtStart = true
    item.depthZ = projection.pageBottomCenterFace.depthZ
    item.faceWidthPx = horizStraightW
    item.faceHeightPx = pageDepth
    item.isStackHorizontal = false
    item.frontAtZero = true
    item.isCenterFace = true
    item.hasSpineOcclusion = true
    item.extendArcStart = false
    item.extendArcEnd = false
  }

  fun addCornerStripList(
    quads: List<BookStageCurvedQuad3D>,
    isStackHorizontal: Boolean,
    frontAtZero: Boolean,
    arcZeroAtStart: Boolean,
  ) {
    for (i in quads.indices) {
      val q3 = quads[i]
      if (!q3.isVisible) continue
      if (count >= MAX_PAGE_QUADS) break
      val item = ensurePagePartItem(scratch, count++)
      item.quad = q3.quad
      item.normal3d = q3.normal3d
      item.normalStart3d = q3.normalStart3d
      item.normalEnd3d = q3.normalEnd3d
      item.arcZeroAtStart = arcZeroAtStart
      item.depthZ = q3.depthZ
      item.faceWidthPx = if (isStackHorizontal) pageDepth else q3.arcStepLenPx.coerceAtLeast(1f)
      item.faceHeightPx = if (isStackHorizontal) q3.arcStepLenPx.coerceAtLeast(1f) else pageDepth
      item.isStackHorizontal = isStackHorizontal
      item.frontAtZero = frontAtZero
      item.isCenterFace = false
      item.hasSpineOcclusion = false
      item.extendArcStart = true
      item.extendArcEnd = true
    }
  }

  addCornerStripList(
    quads = projection.pageTopForeCornerQuads,
    isStackHorizontal = true,
    frontAtZero = true,
    arcZeroAtStart = false,
  )
  addCornerStripList(
    quads = projection.pageBottomForeCornerQuads,
    isStackHorizontal = true,
    frontAtZero = true,
    arcZeroAtStart = true,
  )
  addCornerStripList(
    quads = projection.pageTopSpineCornerQuads,
    isStackHorizontal = false,
    frontAtZero = false,
    arcZeroAtStart = true,
  )
  addCornerStripList(
    quads = projection.pageBottomSpineCornerQuads,
    isStackHorizontal = false,
    frontAtZero = true,
    arcZeroAtStart = true,
  )

  if (count == 0) return

  // In-place insertion sort descending by depthZ (small N <= 64, zero allocation)
  val pool = scratch.pagePartsPool
  for (i in 1 until count) {
    val key = pool[i]
    var j = i - 1
    while (j >= 0 && pool[j].depthZ < key.depthZ) {
      pool[j + 1] = pool[j]
      j--
    }
    pool[j + 1] = key
  }

  for (i in 0 until count) {
    val part = pool[i]
    part.hasHomography =
      computeStageFaceHomography(
        sourceWidth = part.faceWidthPx,
        sourceHeight = part.faceHeightPx,
        quad = part.quad,
        outMatrix = part.stripHomographyMatrix,
        srcScratch = scratch.srcPoints,
        dstScratch = scratch.dstPoints,
        matrixValuesScratch = scratch.matrixValues,
        minAreaPx2 = STAGE_MIN_HOMOGRAPHY_AREA_PX2,
      )
  }

  prepareMasterPageBoundaryPath(parts = pool, partCount = count, scratch = scratch)

  val undercoatPart = pool[count / 2]
  val undercoatColor =
    BookStage3dLighting.shadeSurfaceColor(
      baseColor = material.paperBaseColor,
      normal3d = undercoatPart.normal3d,
      specularColor = material.paperHighlightColor,
      lightStrength = 0.19f,
      shadowStrength = 0.26f,
    )

  drawIntoCanvas { canvas ->
    val native = canvas.nativeCanvas
    native.save()
    native.clipPath(scratch.masterPagePath)

    // 0. Solid opaque undercoat of the exact closed page boundary prevents any AA leakage at corners
    scratch.fillPaint.color = undercoatColor.toArgb()
    native.drawPath(scratch.masterPagePath, scratch.fillPaint)

    // 1. Pass 1: Opaque Z-stack paper gradient + continuous normal-interpolated arc lighting
    for (i in 0 until count) {
      renderPageStripOpaquePass(
        part = pool[i],
        material = material,
        scratch = scratch,
      )
    }

    // 2. Unified single-pass organic paper fiber grain over masterPagePath (zero seam doubling/gaps)
    StageSurfaceTextureProvider.pageFiberShader()?.let { shader ->
      scratch.shaderPaint.shader = shader
      scratch.shaderPaint.alpha = if (material.themeTone == BookStageThemeTone.INK) 190 else 230
      native.drawPath(scratch.masterPagePath, scratch.shaderPaint)
      scratch.shaderPaint.shader = null
      scratch.shaderPaint.alpha = 255
    }

    // 3. Pass 2: Z-aligned page striations and front/back overhang occlusion
    for (i in 0 until count) {
      renderPageStripOverlayPass(
        part = pool[i],
        projection = projection,
        material = material,
        scratch = scratch,
      )
    }

    native.restore()
  }
}

private fun pageOverlayColorForMix(
  mix: Float,
  specularArgb: Int,
): Int {
  val specR = (specularArgb ushr 16) and 0xFF
  val specG = (specularArgb ushr 8) and 0xFF
  val specB = specularArgb and 0xFF
  return if (mix >= 0f) {
    val a = (mix.coerceIn(0f, 1f) * 255f).roundToInt()
    android.graphics.Color.argb(a, specR, specG, specB)
  } else {
    val a = ((-mix).coerceIn(0f, 1f) * 255f).roundToInt()
    android.graphics.Color.argb(a, 0x15, 0x12, 0x0E)
  }
}

/**
 * Page striation line placement, extracted verbatim from the original per-line
 * drawLine loop so the grouped-path rendering below stays coordinate-identical.
 * Lines are split into two alpha classes (base and every-fourth signature) so
 * each strip needs only two stroke draws instead of one drawLine per line:
 * dozens of drawLine commands under the master page clip plus the per-strip
 * rectangular clip were measured on device to stall input delivery into a
 * slow regime during rotation (clips x page lines interaction).
 */
internal fun pageStriationLineCount(stackSpanPx: Float): Int =
  (stackSpanPx / 2.6f).roundToInt().coerceIn(5, 22)

internal fun pageStriationIsSignatureLine(index: Int): Boolean = index % 4 == 0

internal fun pageStriationLinePosition(
  index: Int,
  lineCount: Int,
  frontAtZero: Boolean,
  stackSpanPx: Float,
): Float {
  val frac = index.toFloat() / lineCount.toFloat()
  val jitter = (((index * 37) % 7) - 3) * 0.0028f
  val zNorm = (frac + jitter).coerceIn(0.03f, 0.97f)
  val orientedNorm = if (frontAtZero) zNorm else 1f - zNorm
  return orientedNorm * stackSpanPx
}

internal fun pageStriationLineAlpha(baseAlpha: Float, index: Int): Float {
  val signatureAccent = if (pageStriationIsSignatureLine(index)) 1.32f else 0.78f
  return (baseAlpha * signatureAccent).coerceIn(0.08f, 0.36f)
}

private fun DrawScope.renderPageStripOpaquePass(
  part: StageSortablePagePart,
  material: BookStageMaterialPalette,
  scratch: StageDrawScratch,
) {
  if (!part.hasHomography) {
    val shadedFallback =
      BookStage3dLighting.shadeSurfaceColor(
        baseColor = material.paperBaseColor,
        normal3d = part.normal3d,
        specularColor = material.paperHighlightColor,
        lightStrength = 0.19f,
        shadowStrength = 0.26f,
      )
    scratch.fillPaint.isAntiAlias = false
    scratch.fillPaint.color = shadedFallback.toArgb()
    val q = part.quad
    scratch.endCapCellPath.reset()
    scratch.endCapCellPath.moveTo(q.topLeft.x, q.topLeft.y)
    scratch.endCapCellPath.lineTo(q.topRight.x, q.topRight.y)
    scratch.endCapCellPath.lineTo(q.bottomRight.x, q.bottomRight.y)
    scratch.endCapCellPath.lineTo(q.bottomLeft.x, q.bottomLeft.y)
    scratch.endCapCellPath.close()
    drawIntoCanvas { canvas ->
      canvas.nativeCanvas.drawPath(scratch.endCapCellPath, scratch.fillPaint)
    }
    scratch.fillPaint.isAntiAlias = true
    return
  }

  val occColor = material.paperOcclusionColor
  val faceW = part.faceWidthPx
  val faceH = part.faceHeightPx
  val q = part.quad
  val screenArcLen =
    if (part.isStackHorizontal) {
      ((kotlin.math.hypot(q.bottomLeft.x - q.topLeft.x, q.bottomLeft.y - q.topLeft.y) +
        kotlin.math.hypot(q.bottomRight.x - q.topRight.x, q.bottomRight.y - q.topRight.y)) * 0.5f)
        .coerceAtLeast(0.15f)
    } else {
      ((kotlin.math.hypot(q.topRight.x - q.topLeft.x, q.topRight.y - q.topLeft.y) +
        kotlin.math.hypot(q.bottomRight.x - q.bottomLeft.x, q.bottomRight.y - q.bottomLeft.y)) * 0.5f)
        .coerceAtLeast(0.15f)
    }
  val arcPadLocal =
    if (part.isStackHorizontal) {
      (faceH * (0.45f / screenArcLen)).coerceIn(0.40f, faceH * 1.6f)
    } else {
      (faceW * (0.45f / screenArcLen)).coerceIn(0.40f, faceW * 1.6f)
    }
  val clipLeft = if (!part.isStackHorizontal && part.extendArcStart) -arcPadLocal else 0f
  val clipRight = if (!part.isStackHorizontal && part.extendArcEnd) faceW + arcPadLocal else faceW
  val clipTop = if (part.isStackHorizontal && part.extendArcStart) -arcPadLocal else 0f
  val clipBot = if (part.isStackHorizontal && part.extendArcEnd) faceH + arcPadLocal else faceH

  val frontTintUnlit = lerp(material.paperShadeColor, occColor, 0.16f).toArgb()
  val backTintUnlit = lerp(material.paperShadeColor, occColor, 0.20f).toArgb()
  val highlightArgb = material.paperHighlightColor.toArgb()
  val baseArgb = material.paperBaseColor.toArgb()
  val shadeArgb = material.paperShadeColor.toArgb()

  val nArcZero = if (part.arcZeroAtStart) part.normalStart3d else part.normalEnd3d
  val nArcOne = if (part.arcZeroAtStart) part.normalEnd3d else part.normalStart3d
  val mixZero = BookStage3dLighting.signedSurfaceShadingMix(nArcZero, lightStrength = 0.19f, shadowStrength = 0.26f)
  val mixMid = BookStage3dLighting.signedSurfaceShadingMix(part.normal3d, lightStrength = 0.19f, shadowStrength = 0.26f)
  val mixOne = BookStage3dLighting.signedSurfaceShadingMix(nArcOne, lightStrength = 0.19f, shadowStrength = 0.26f)

  drawIntoCanvas { canvas ->
    val native = canvas.nativeCanvas
    native.save()
    native.concat(part.stripHomographyMatrix)
    native.clipRect(clipLeft, clipTop, clipRight, clipBot)

    // Base Z-stack paper tonal profile oriented consistently with frontAtZero (non-AA inside masterPagePath)
    val zCols = scratch.pageOverlayStopColors
    val zPos = scratch.pageOverlayStopPositions
    if (part.frontAtZero) {
      zCols[0] = frontTintUnlit
      zCols[1] = highlightArgb
      zCols[2] = baseArgb
      zCols[3] = shadeArgb
      zCols[4] = backTintUnlit
      zPos[0] = 0.0f
      zPos[1] = 0.16f
      zPos[2] = 0.55f
      zPos[3] = 0.88f
      zPos[4] = 1.0f
    } else {
      zCols[0] = backTintUnlit
      zCols[1] = shadeArgb
      zCols[2] = baseArgb
      zCols[3] = highlightArgb
      zCols[4] = frontTintUnlit
      zPos[0] = 0.0f
      zPos[1] = 0.12f
      zPos[2] = 0.45f
      zPos[3] = 0.84f
      zPos[4] = 1.0f
    }
    scratch.fillPaint.shader =
      if (part.isStackHorizontal) {
        AndroidLinearGradient(0f, 0f, faceW, 0f, zCols, zPos, AndroidShader.TileMode.CLAMP)
      } else {
        AndroidLinearGradient(0f, 0f, 0f, faceH, zCols, zPos, AndroidShader.TileMode.CLAMP)
      }
    scratch.fillPaint.isAntiAlias = false
    native.drawRect(clipLeft, clipTop, clipRight, clipBot, scratch.fillPaint)

    // Continuous directional surface lighting along arc axis bridging normalStart3d -> normal3d -> normalEnd3d
    val maxMag = max(abs(mixZero), max(abs(mixMid), abs(mixOne)))
    if (maxMag > 0.002f) {
      var stopCount = 0
      zPos[stopCount] = 0f
      zCols[stopCount++] = pageOverlayColorForMix(mixZero, highlightArgb)
      if ((mixZero > 0f && mixMid < 0f) || (mixZero < 0f && mixMid > 0f)) {
        val frac = (abs(mixZero) / (abs(mixZero) + abs(mixMid)).coerceAtLeast(1e-5f)).coerceIn(0.01f, 0.99f)
        zPos[stopCount] = 0.5f * frac
        zCols[stopCount++] = android.graphics.Color.TRANSPARENT
      }
      zPos[stopCount] = 0.5f
      zCols[stopCount++] = pageOverlayColorForMix(mixMid, highlightArgb)
      if ((mixMid > 0f && mixOne < 0f) || (mixMid < 0f && mixOne > 0f)) {
        val frac = (abs(mixMid) / (abs(mixMid) + abs(mixOne)).coerceAtLeast(1e-5f)).coerceIn(0.01f, 0.99f)
        zPos[stopCount] = 0.5f + 0.5f * frac
        zCols[stopCount++] = android.graphics.Color.TRANSPARENT
      }
      zPos[stopCount] = 1f
      zCols[stopCount++] = pageOverlayColorForMix(mixOne, highlightArgb)

      val posArray = if (stopCount == 3) zPos.copyOf(3) else if (stopCount == 4) zPos.copyOf(4) else zPos
      val colArray = if (stopCount == 3) zCols.copyOf(3) else if (stopCount == 4) zCols.copyOf(4) else zCols
      scratch.fillPaint.shader =
        if (part.isStackHorizontal) {
          AndroidLinearGradient(0f, 0f, 0f, faceH, colArray, posArray, AndroidShader.TileMode.CLAMP)
        } else {
          AndroidLinearGradient(0f, 0f, faceW, 0f, colArray, posArray, AndroidShader.TileMode.CLAMP)
        }
      native.drawRect(clipLeft, clipTop, clipRight, clipBot, scratch.fillPaint)
    }
    scratch.fillPaint.shader = null
    scratch.fillPaint.isAntiAlias = true

    native.restore()
  }
}

private fun DrawScope.renderPageStripOverlayPass(
  part: StageSortablePagePart,
  projection: BookStage3dProjection,
  material: BookStageMaterialPalette,
  scratch: StageDrawScratch,
) {
  if (!part.hasHomography) return

  val occAlpha = BookStage3dLighting.overhangOcclusionAlpha(material.themeTone)
  val occColor = material.paperOcclusionColor
  val faceW = part.faceWidthPx
  val faceH = part.faceHeightPx
  val stackSpan = projection.pageBlockDepthPx.coerceAtLeast(1f)
  val lineCount = pageStriationLineCount(stackSpan)
  val baseLineAlpha = material.paperStriationColor.alpha

  val q = part.quad
  val screenArcLen =
    if (part.isStackHorizontal) {
      ((kotlin.math.hypot(q.bottomLeft.x - q.topLeft.x, q.bottomLeft.y - q.topLeft.y) +
        kotlin.math.hypot(q.bottomRight.x - q.topRight.x, q.bottomRight.y - q.topRight.y)) * 0.5f)
        .coerceAtLeast(0.15f)
    } else {
      ((kotlin.math.hypot(q.topRight.x - q.topLeft.x, q.topRight.y - q.topLeft.y) +
        kotlin.math.hypot(q.bottomRight.x - q.bottomLeft.x, q.bottomRight.y - q.bottomLeft.y)) * 0.5f)
        .coerceAtLeast(0.15f)
    }
  // Minimal 0.16px screen-space overlap prevents bright AA hairlines without double-darkening bands
  val padLocal =
    if (part.isStackHorizontal) {
      (faceH * (0.16f / screenArcLen)).coerceIn(0.12f, faceH * 0.55f)
    } else {
      (faceW * (0.16f / screenArcLen)).coerceIn(0.12f, faceW * 0.55f)
    }
  val clipLeft = if (!part.isStackHorizontal && part.extendArcStart) -padLocal else 0f
  val clipRight = if (!part.isStackHorizontal && part.extendArcEnd) faceW + padLocal else faceW
  val clipTop = if (part.isStackHorizontal && part.extendArcStart) -padLocal else 0f
  val clipBot = if (part.isStackHorizontal && part.extendArcEnd) faceH + padLocal else faceH
  val drawW = clipRight - clipLeft
  val drawH = clipBot - clipTop

  drawIntoCanvas { canvas ->
    val native = canvas.nativeCanvas
    native.save()
    native.concat(part.stripHomographyMatrix)
    native.clipRect(clipLeft, clipTop, clipRight, clipBot)

    // Unified Z-aligned page striations so lines flow continuously around every curved corner.
    // Grouped into two reusable stroke paths (base and signature alpha classes)
    // with coordinates identical to the original per-line drawLine loop; the
    // segments are parallel and disjoint within the strip, so drawing the base
    // class before the signature class does not change overlap.
    scratch.pageLineBasePath.reset()
    scratch.pageLineSignaturePath.reset()
    for (i in 1 until lineCount) {
      val pos = pageStriationLinePosition(i, lineCount, part.frontAtZero, stackSpan)
      val path =
        if (pageStriationIsSignatureLine(i)) scratch.pageLineSignaturePath else scratch.pageLineBasePath
      if (part.isStackHorizontal) {
        path.moveTo(pos, clipTop)
        path.lineTo(pos, clipBot)
      } else {
        path.moveTo(clipLeft, pos)
        path.lineTo(clipRight, pos)
      }
    }
    scratch.strokePaint.isAntiAlias = true
    scratch.strokePaint.style = Paint.Style.STROKE
    scratch.strokePaint.strokeWidth = 0.75f
    scratch.strokePaint.strokeCap = Paint.Cap.BUTT
    scratch.strokePaint.shader = null
    scratch.strokePaint.color =
      material.paperStriationColor.copy(alpha = pageStriationLineAlpha(baseLineAlpha, 1)).toArgb()
    native.drawPath(scratch.pageLineBasePath, scratch.strokePaint)
    scratch.strokePaint.color =
      material.paperStriationColor.copy(alpha = pageStriationLineAlpha(baseLineAlpha, 4)).toArgb()
    native.drawPath(scratch.pageLineSignaturePath, scratch.strokePaint)

    // Soft overhang contact occlusion along inner board seams (oriented with frontAtZero)
    val zeroEdgeAlpha = if (part.frontAtZero) occAlpha else occAlpha * 0.90f
    val oneEdgeAlpha = if (part.frontAtZero) occAlpha * 0.90f else occAlpha
    if (part.isStackHorizontal) {
      val bandW = min(faceW * 0.24f, projection.overhangForePx * 2.2f + 4f)
      drawRect(
        brush =
          Brush.horizontalGradient(
            0.0f to occColor.copy(alpha = zeroEdgeAlpha),
            1.0f to Color.Transparent,
            startX = 0f,
            endX = bandW,
          ),
        topLeft = Offset(0f, clipTop),
        size = Size(bandW, drawH),
      )
      drawRect(
        brush =
          Brush.horizontalGradient(
            0.0f to Color.Transparent,
            1.0f to occColor.copy(alpha = oneEdgeAlpha),
            startX = faceW - bandW,
            endX = faceW,
          ),
        topLeft = Offset(faceW - bandW, clipTop),
        size = Size(bandW, drawH),
      )
    } else {
      val bandH = min(faceH * 0.24f, projection.overhangVertPx * 2.2f + 4f)
      drawRect(
        brush =
          Brush.verticalGradient(
            0.0f to occColor.copy(alpha = zeroEdgeAlpha),
            1.0f to Color.Transparent,
            startY = 0f,
            endY = bandH,
          ),
        topLeft = Offset(clipLeft, 0f),
        size = Size(drawW, bandH),
      )
      drawRect(
        brush =
          Brush.verticalGradient(
            0.0f to Color.Transparent,
            1.0f to occColor.copy(alpha = oneEdgeAlpha),
            startY = faceH - bandH,
            endY = faceH,
          ),
        topLeft = Offset(clipLeft, faceH - bandH),
        size = Size(drawW, bandH),
      )
    }

    native.restore()
  }
}

private fun ensureSpinePartItem(scratch: StageDrawScratch, index: Int): StageSortableSpinePart {
  while (scratch.spinePartsPool.size <= index) {
    scratch.spinePartsPool.add(StageSortableSpinePart())
  }
  return scratch.spinePartsPool[index]
}

private fun isEndCapQuadOnFrontBoard(
  quad3d: BookStageSpineEndCapQuad3D,
  projection: BookStage3dProjection,
): Boolean {
  val axis = projection.frontFace.normal3d
  val frontOffset = abs((quad3d.center3d - projection.frontFace.center3d).dot(axis))
  val backOffset = abs((quad3d.center3d - projection.backFace.center3d).dot(axis))
  return frontOffset <= backOffset
}

private fun prepareEndCapBoundaryPathAndFlags(
  quads: List<BookStageSpineEndCapQuad3D>,
  scratch: StageDrawScratch,
): Int {
  val count = quads.size.coerceAtMost(MAX_END_CAP_QUADS)
  if (count == 0) {
    scratch.endCapContourPath.reset()
    return 0
  }

  val edgeCount = count * 4
  for (qi in 0 until count) {
    val q = quads[qi].quad
    val base = qi * 4
    scratch.capEdgeP0x[base] = q.topLeft.x
    scratch.capEdgeP0y[base] = q.topLeft.y
    scratch.capEdgeP1x[base] = q.topRight.x
    scratch.capEdgeP1y[base] = q.topRight.y
    scratch.capEdgeQuadIdx[base] = qi
    scratch.capEdgeCancelled[base] = false
    scratch.capEdgeVisited[base] = false

    scratch.capEdgeP0x[base + 1] = q.topRight.x
    scratch.capEdgeP0y[base + 1] = q.topRight.y
    scratch.capEdgeP1x[base + 1] = q.bottomRight.x
    scratch.capEdgeP1y[base + 1] = q.bottomRight.y
    scratch.capEdgeQuadIdx[base + 1] = qi
    scratch.capEdgeCancelled[base + 1] = false
    scratch.capEdgeVisited[base + 1] = false

    scratch.capEdgeP0x[base + 2] = q.bottomRight.x
    scratch.capEdgeP0y[base + 2] = q.bottomRight.y
    scratch.capEdgeP1x[base + 2] = q.bottomLeft.x
    scratch.capEdgeP1y[base + 2] = q.bottomLeft.y
    scratch.capEdgeQuadIdx[base + 2] = qi
    scratch.capEdgeCancelled[base + 2] = false
    scratch.capEdgeVisited[base + 2] = false

    scratch.capEdgeP0x[base + 3] = q.bottomLeft.x
    scratch.capEdgeP0y[base + 3] = q.bottomLeft.y
    scratch.capEdgeP1x[base + 3] = q.topLeft.x
    scratch.capEdgeP1y[base + 3] = q.topLeft.y
    scratch.capEdgeQuadIdx[base + 3] = qi
    scratch.capEdgeCancelled[base + 3] = false
    scratch.capEdgeVisited[base + 3] = false
  }

  // Cancel shared opposing half-edges between distinct quads (distance <= 0.2px squared)
  val matchTolSq = 0.04f
  for (a in 0 until edgeCount) {
    if (scratch.capEdgeCancelled[a]) continue
    val qa = scratch.capEdgeQuadIdx[a]
    val a0x = scratch.capEdgeP0x[a]
    val a0y = scratch.capEdgeP0y[a]
    val a1x = scratch.capEdgeP1x[a]
    val a1y = scratch.capEdgeP1y[a]
    for (b in (a + 1) until edgeCount) {
      if (scratch.capEdgeCancelled[b] || scratch.capEdgeQuadIdx[b] == qa) continue
      val dx0 = a0x - scratch.capEdgeP1x[b]
      val dy0 = a0y - scratch.capEdgeP1y[b]
      if (dx0 * dx0 + dy0 * dy0 > matchTolSq) continue
      val dx1 = a1x - scratch.capEdgeP0x[b]
      val dy1 = a1y - scratch.capEdgeP0y[b]
      if (dx1 * dx1 + dy1 * dy1 <= matchTolSq) {
        scratch.capEdgeCancelled[a] = true
        scratch.capEdgeCancelled[b] = true
        break
      }
    }
  }

  val path = scratch.endCapContourPath
  path.reset()
  path.fillType = AndroidPath.FillType.WINDING
  var anyLoop = false

  for (startEdge in 0 until edgeCount) {
    if (scratch.capEdgeCancelled[startEdge] || scratch.capEdgeVisited[startEdge]) continue
    val startX = scratch.capEdgeP0x[startEdge]
    val startY = scratch.capEdgeP0y[startEdge]
    path.moveTo(startX, startY)
    anyLoop = true

    var currEdge = startEdge
    var steps = 0
    while (steps < edgeCount) {
      steps++
      scratch.capEdgeVisited[currEdge] = true
      val endX = scratch.capEdgeP1x[currEdge]
      val endY = scratch.capEdgeP1y[currEdge]

      val dsx = endX - startX
      val dsy = endY - startY
      if (steps > 2 && dsx * dsx + dsy * dsy <= matchTolSq) {
        path.close()
        break
      }
      path.lineTo(endX, endY)

      var bestNext = -1
      var bestDistSq = 1.0f
      for (cand in 0 until edgeCount) {
        if (scratch.capEdgeCancelled[cand] || scratch.capEdgeVisited[cand]) continue
        val dx = scratch.capEdgeP0x[cand] - endX
        val dy = scratch.capEdgeP0y[cand] - endY
        val d2 = dx * dx + dy * dy
        if (d2 < bestDistSq) {
          bestDistSq = d2
          bestNext = cand
        }
      }
      if (bestNext < 0) {
        path.close()
        break
      }
      currEdge = bestNext
    }
  }

  if (!anyLoop) {
    for (qi in 0 until count) {
      val q = quads[qi].quad
      path.moveTo(q.topLeft.x, q.topLeft.y)
      path.lineTo(q.topRight.x, q.topRight.y)
      path.lineTo(q.bottomRight.x, q.bottomRight.y)
      path.lineTo(q.bottomLeft.x, q.bottomLeft.y)
      path.close()
    }
  }
  return count
}

private inline fun DrawScope.drawUnifiedEndCapQuads(
  quads: List<BookStageSpineEndCapQuad3D>,
  scratch: StageDrawScratch,
  isUniformPlanarColor: Boolean,
  crossinline colorProvider: (BookStageSpineEndCapQuad3D) -> Color,
) {
  val count = prepareEndCapBoundaryPathAndFlags(quads, scratch)
  if (count == 0) return

  drawIntoCanvas { canvas ->
    val native = canvas.nativeCanvas
    if (isUniformPlanarColor) {
      scratch.fillPaint.color = colorProvider(quads[0]).toArgb()
      native.drawPath(scratch.endCapContourPath, scratch.fillPaint)
      return@drawIntoCanvas
    }

    for (i in 0 until count) {
      scratch.capQuadOrder[i] = i
    }
    for (i in 1 until count) {
      val keyIdx = scratch.capQuadOrder[i]
      val keyZ = quads[keyIdx].depthZ
      var j = i - 1
      while (j >= 0 && quads[scratch.capQuadOrder[j]].depthZ < keyZ) {
        scratch.capQuadOrder[j + 1] = scratch.capQuadOrder[j]
        j--
      }
      scratch.capQuadOrder[j + 1] = keyIdx
    }

    native.save()
    native.clipPath(scratch.endCapContourPath)

    // Solid opaque contour undercoat prevents any Skia AA micro-bleed at 4-way quad junctions
    scratch.fillPaint.color = colorProvider(quads[scratch.capQuadOrder[0]]).toArgb()
    native.drawPath(scratch.endCapContourPath, scratch.fillPaint)
    scratch.fillPaint.isAntiAlias = false

    for (orderPos in 0 until count) {
      val qi = scratch.capQuadOrder[orderPos]
      val item = quads[qi]
      val q = item.quad
      val base = qi * 4

      // Expand only shared interior edges outward by 0.28px along their CW outward normal
      // while leaving exterior boundaries intact and clipped to endCapContourPath.
      var p0x = q.topLeft.x
      var p0y = q.topLeft.y
      var p1x = q.topRight.x
      var p1y = q.topRight.y
      var p2x = q.bottomRight.x
      var p2y = q.bottomRight.y
      var p3x = q.bottomLeft.x
      var p3y = q.bottomLeft.y

      if (scratch.capEdgeCancelled[base]) {
        val dx = p1x - p0x
        val dy = p1y - p0y
        val len = kotlin.math.hypot(dx, dy).coerceAtLeast(1f)
        val ox = (dy / len) * 0.28f
        val oy = (-dx / len) * 0.28f
        p0x += ox
        p0y += oy
        p1x += ox
        p1y += oy
      }
      if (scratch.capEdgeCancelled[base + 1]) {
        val dx = p2x - p1x
        val dy = p2y - p1y
        val len = kotlin.math.hypot(dx, dy).coerceAtLeast(1f)
        val ox = (dy / len) * 0.28f
        val oy = (-dx / len) * 0.28f
        p1x += ox
        p1y += oy
        p2x += ox
        p2y += oy
      }
      if (scratch.capEdgeCancelled[base + 2]) {
        val dx = p3x - p2x
        val dy = p3y - p2y
        val len = kotlin.math.hypot(dx, dy).coerceAtLeast(1f)
        val ox = (dy / len) * 0.28f
        val oy = (-dx / len) * 0.28f
        p2x += ox
        p2y += oy
        p3x += ox
        p3y += oy
      }
      if (scratch.capEdgeCancelled[base + 3]) {
        val dx = p0x - p3x
        val dy = p0y - p3y
        val len = kotlin.math.hypot(dx, dy).coerceAtLeast(1f)
        val ox = (dy / len) * 0.28f
        val oy = (-dx / len) * 0.28f
        p3x += ox
        p3y += oy
        p0x += ox
        p0y += oy
      }

      scratch.fillPaint.color = colorProvider(item).toArgb()
      scratch.endCapCellPath.reset()
      scratch.endCapCellPath.moveTo(p0x, p0y)
      scratch.endCapCellPath.lineTo(p1x, p1y)
      scratch.endCapCellPath.lineTo(p2x, p2y)
      scratch.endCapCellPath.lineTo(p3x, p3y)
      scratch.endCapCellPath.close()
      native.drawPath(scratch.endCapCellPath, scratch.fillPaint)
    }

    scratch.fillPaint.isAntiAlias = true
    native.restore()
  }
}

private fun DrawScope.renderSpineBoardCornerRims(
  targetLayer: BookStageDepthLayer,
  projection: BookStage3dProjection,
  material: BookStageMaterialPalette,
  scratch: StageDrawScratch,
) {
  val frontLayer =
    if (projection.frontFace.center3d.z <= projection.backFace.center3d.z) {
      BookStageDepthLayer.NEAR_BOARD_DETAIL
    } else {
      BookStageDepthLayer.FAR_BOARD_DETAIL
    }
  val targetFrontBoard = targetLayer == frontLayer
  val baseEdgeColor = lerp(material.boardRimOuterColor, material.boardRimInnerColor, 0.32f)

  fun renderCornerGroup(endCap: BookStageSpineEndCap) {
    if (!endCap.isVisible) return
    val list = scratch.endCapScratchList
    list.clear()
    for (q in endCap.quads) {
      if (q.isVisible &&
        q.partKind == BookStageSpineEndCapPartKind.SPINE_BOARD_CORNER_RIM &&
        isEndCapQuadOnFrontBoard(q, projection) == targetFrontBoard
      ) {
        list.add(q)
      }
    }
    if (list.isEmpty()) return
    drawUnifiedEndCapQuads(
      quads = list,
      scratch = scratch,
      isUniformPlanarColor = false,
    ) { q ->
      shadeBoardRimWithCatchlight(baseEdgeColor, q.normal3d, material)
    }
  }

  if (projection.spineTopEndCap.depthZ >= projection.spineBottomEndCap.depthZ) {
    renderCornerGroup(projection.spineTopEndCap)
    renderCornerGroup(projection.spineBottomEndCap)
  } else {
    renderCornerGroup(projection.spineBottomEndCap)
    renderCornerGroup(projection.spineTopEndCap)
  }
}

private fun ensureWovenHeadbandBitmap(
  terraColor: Color,
  creamColor: Color,
  scratch: StageDrawScratch,
): Bitmap {
  val terraArgb = terraColor.toArgb()
  val creamArgb = creamColor.toArgb()
  val existing = scratch.headbandWeaveBitmap
  if (existing != null &&
    !existing.isRecycled &&
    scratch.cachedHeadbandTerraArgb == terraArgb &&
    scratch.cachedHeadbandCreamArgb == creamArgb
  ) {
    return existing
  }

  val w = 256
  val h = 32
  val bmp =
    if (existing != null && !existing.isRecycled && existing.width == w && existing.height == h) {
      existing
    } else {
      existing?.recycle()
      Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    }

  val pixels = IntArray(w * h)
  // 18 woven stripe cycles (36 alternating terracotta/off-white threads) with smooth cosine feathering
  // so edges stay natural and free of staircase aliasing across zooms & oblique angles. Finer
  // cycles keep the headband reading as woven cloth instead of checker teeth at macro zoom.
  val cycleCount = 18f
  for (y in 0 until h) {
    val v = (y + 0.5f) / h.toFloat()
    // Subtle cylindrical cord shading across v (outer throat -> crest -> inner foot)
    val cordProfile = sin(v * PI).toFloat().coerceIn(0f, 1f)
    val cordShade = 0.80f + 0.24f * cordProfile
    for (x in 0 until w) {
      val u = (x + 0.5f) / w.toFloat()
      val phase = (u * cycleCount) % 1f
      // Smooth woven thread blend between terracotta [0..0.5) and off-white [0.5..1.0)
      val edgeSoft = 0.20f
      val creamWeight =
        when {
          phase < edgeSoft -> {
            val t = (phase + edgeSoft) / (2f * edgeSoft)
            1f - t * t * (3f - 2f * t)
          }
          phase < 0.5f - edgeSoft -> 0f
          phase < 0.5f + edgeSoft -> {
            val t = (phase - (0.5f - edgeSoft)) / (2f * edgeSoft)
            t * t * (3f - 2f * t)
          }
          phase < 1f - edgeSoft -> 1f
          else -> {
            val t = (phase - (1f - edgeSoft)) / (2f * edgeSoft)
            1f - t * t * (3f - 2f * t)
          }
        }
      // Fine braided diagonal thread micro-texture inside each stripe
      val twill = 0.94f + 0.06f * cos(((u * cycleCount * 2f + v * 1.35f) * 2.0 * PI)).toFloat()
      val baseCol = lerp(terraColor, creamColor, creamWeight)
      val lightMul = (cordShade * twill).coerceIn(0.68f, 1.06f)
      val lit =
        if (lightMul >= 1f) {
          lerp(baseCol, Color(0xFFFFFAF0), (lightMul - 1f) * 1.8f)
        } else {
          lerp(Color(0xFF201812), baseCol, lightMul)
        }
      pixels[y * w + x] = lit.toArgb()
    }
  }
  bmp.setPixels(pixels, 0, w, 0, 0, w, h)
  scratch.headbandWeaveBitmap = bmp
  scratch.cachedHeadbandTerraArgb = terraArgb
  scratch.cachedHeadbandCreamArgb = creamArgb
  return bmp
}

private fun computePageEndHorizonY(
  isTop: Boolean,
  projection: BookStage3dProjection,
): Float? {
  var boundY = if (isTop) Float.POSITIVE_INFINITY else Float.NEGATIVE_INFINITY
  var found = false
  fun considerQuad(q: BookStageQuad2D) {
    found = true
    if (isTop) {
      val m = minOf(q.topLeft.y, q.topRight.y, q.bottomLeft.y, q.bottomRight.y)
      if (m < boundY) boundY = m
    } else {
      val m = maxOf(q.topLeft.y, q.topRight.y, q.bottomLeft.y, q.bottomRight.y)
      if (m > boundY) boundY = m
    }
  }
  if (projection.pageForeCenterFace.isVisible) {
    considerQuad(projection.pageForeCenterFace.quad)
  }
  val foreCorners = if (isTop) projection.pageTopForeCornerQuads else projection.pageBottomForeCornerQuads
  for (i in foreCorners.indices) {
    val c = foreCorners[i]
    if (c.isVisible) considerQuad(c.quad)
  }
  val spineCorners = if (isTop) projection.pageTopSpineCornerQuads else projection.pageBottomSpineCornerQuads
  for (i in spineCorners.indices) {
    val c = spineCorners[i]
    if (c.isVisible) considerQuad(c.quad)
  }
  if (!found) {
    val endFace = if (isTop) projection.pageTopCenterFace else projection.pageBottomCenterFace
    considerQuad(endFace.quad)
  }
  return if (found) boundY else null
}

private fun DrawScope.renderEndCapWovenHeadband(
  endCap: BookStageSpineEndCap,
  projection: BookStage3dProjection,
  material: BookStageMaterialPalette,
  scratch: StageDrawScratch,
) {
  if (!endCap.isVisible) return
  val endFaceVisible =
    if (endCap.isTop) projection.pageTopCenterFace.isVisible
    else projection.pageBottomCenterFace.isVisible
  val horizonY = if (endFaceVisible) null else computePageEndHorizonY(endCap.isTop, projection)

  val list = scratch.endCapScratchList
  list.clear()
  for (q in endCap.quads) {
    if (!q.isVisible || q.partKind != BookStageSpineEndCapPartKind.WOVEN_HEADBAND) continue
    if (horizonY != null) {
      // When the flat page end face is tilted away (e.g., pitch <= 0°), only keep headband quads
      // whose geometry genuinely extends beyond the opaque page-block horizon (never through pages).
      val quadBeyondHorizon =
        if (endCap.isTop) {
          minOf(q.quad.topLeft.y, q.quad.topRight.y, q.quad.bottomLeft.y, q.quad.bottomRight.y) < horizonY - 0.15f
        } else {
          maxOf(q.quad.topLeft.y, q.quad.topRight.y, q.quad.bottomLeft.y, q.quad.bottomRight.y) > horizonY + 0.15f
        }
      if (!quadBeyondHorizon) continue
    }
    list.add(q)
  }
  if (list.isEmpty()) return

  val count = prepareEndCapBoundaryPathAndFlags(quads = list, scratch = scratch)
  if (count == 0) return

  val order = scratch.capQuadOrder
  for (i in 0 until count) order[i] = i
  for (i in 1 until count) {
    val keyIdx = order[i]
    val keyZ = list[keyIdx].depthZ
    var j = i - 1
    while (j >= 0 && list[order[j]].depthZ < keyZ) {
      order[j + 1] = order[j]
      j--
    }
    order[j + 1] = keyIdx
  }

  val weaveBmp =
    ensureWovenHeadbandBitmap(
      terraColor = material.headbandTerracottaColor,
      creamColor = material.headbandOffWhiteColor,
      scratch = scratch,
    )
  val bmpW = weaveBmp.width.toFloat()
  val bmpH = weaveBmp.height.toFloat()

  val wovenUndercoat =
    BookStage3dLighting.shadeSurfaceColor(
      baseColor = lerp(material.headbandTerracottaColor, material.headbandOffWhiteColor, 0.45f),
      normal3d = list[order[count / 2]].normal3d,
      specularColor = material.satinSpecularColor,
      lightStrength = 0.08f,
      shadowStrength = 0.40f,
      ambientDepthBias = 0.10f,
    )

  drawIntoCanvas { canvas ->
    val native = canvas.nativeCanvas
    native.save()
    if (horizonY != null) {
      // Clip strictly to the exposed side of the page-block horizon so zero headband pixels bleed
      // through the opaque front/side pages at pitch = 0° or grazing negative tilt.
      if (endCap.isTop) {
        native.clipRect(-1e6f, -1e6f, 1e6f, horizonY)
      } else {
        native.clipRect(-1e6f, horizonY, 1e6f, 1e6f)
      }
    }
    // Use the unified contour clip only when the flat page end is open; after per-quad horizon
    // culling in grazing views, individual clipped cells prevent broken contour loops from hiding strips.
    val useContourClip = endFaceVisible
    if (useContourClip) {
      native.clipPath(scratch.endCapContourPath)
      configureGrooveOverlaySolidPaint(scratch.fillPaint, wovenUndercoat.toArgb())
      scratch.fillPaint.isAntiAlias = true
      native.drawPath(scratch.endCapContourPath, scratch.fillPaint)
      scratch.fillPaint.isAntiAlias = false
    } else {
      scratch.fillPaint.isAntiAlias = true
    }
    for (oIdx in 0 until count) {
      val origIdx = order[oIdx]
      val qItem = list[origIdx]
      val q = qItem.quad
      val base = origIdx * 4

      var p0x = q.topLeft.x
      var p0y = q.topLeft.y
      var p1x = q.topRight.x
      var p1y = q.topRight.y
      var p2x = q.bottomRight.x
      var p2y = q.bottomRight.y
      var p3x = q.bottomLeft.x
      var p3y = q.bottomLeft.y
      if (scratch.capEdgeCancelled[base]) {
        val dx = p1x - p0x
        val dy = p1y - p0y
        val len = kotlin.math.hypot(dx, dy).coerceAtLeast(1f)
        val ox = (dy / len) * 0.22f
        val oy = (-dx / len) * 0.22f
        p0x += ox
        p0y += oy
        p1x += ox
        p1y += oy
      }
      if (scratch.capEdgeCancelled[base + 1]) {
        val dx = p2x - p1x
        val dy = p2y - p1y
        val len = kotlin.math.hypot(dx, dy).coerceAtLeast(1f)
        val ox = (dy / len) * 0.22f
        val oy = (-dx / len) * 0.22f
        p1x += ox
        p1y += oy
        p2x += ox
        p2y += oy
      }
      if (scratch.capEdgeCancelled[base + 2]) {
        val dx = p3x - p2x
        val dy = p3y - p2y
        val len = kotlin.math.hypot(dx, dy).coerceAtLeast(1f)
        val ox = (dy / len) * 0.22f
        val oy = (-dx / len) * 0.22f
        p2x += ox
        p2y += oy
        p3x += ox
        p3y += oy
      }
      if (scratch.capEdgeCancelled[base + 3]) {
        val dx = p0x - p3x
        val dy = p0y - p3y
        val len = kotlin.math.hypot(dx, dy).coerceAtLeast(1f)
        val ox = (dy / len) * 0.22f
        val oy = (-dx / len) * 0.22f
        p3x += ox
        p3y += oy
        p0x += ox
        p0y += oy
      }

      scratch.endCapCellPath.reset()
      scratch.endCapCellPath.moveTo(p0x, p0y)
      scratch.endCapCellPath.lineTo(p1x, p1y)
      scratch.endCapCellPath.lineTo(p2x, p2y)
      scratch.endCapCellPath.lineTo(p3x, p3y)
      scratch.endCapCellPath.close()

      // Map exact continuous UV coordinates of this D-profile cord strip to the filtered textile bitmap.
      val uSpan = (qItem.uEnd - qItem.uStart).coerceAtLeast(1e-4f)
      val vSpan = (qItem.vEnd - qItem.vStart).coerceAtLeast(1e-4f)
      val srcLeft = (qItem.uStart * bmpW).roundToInt().coerceIn(0, weaveBmp.width - 1)
      val srcRight = (qItem.uEnd * bmpW).roundToInt().coerceIn(srcLeft + 1, weaveBmp.width)
      val srcTop = (qItem.vStart * bmpH).roundToInt().coerceIn(0, weaveBmp.height - 1)
      val srcBot = (qItem.vEnd * bmpH).roundToInt().coerceIn(srcTop + 1, weaveBmp.height)
      val mapped =
        computeStageFaceHomography(
          sourceWidth = uSpan * bmpW,
          sourceHeight = vSpan * bmpH,
          quad = q,
          outMatrix = scratch.headbandHomographyMatrix,
          srcScratch = scratch.srcPoints,
          dstScratch = scratch.dstPoints,
          matrixValuesScratch = scratch.matrixValues,
          minAreaPx2 = 0.04f,
          minSourceDimPx = 0.05f,
        )
      if (mapped) {
        scratch.srcCropRect.set(srcLeft, srcTop, srcRight, srcBot)
        scratch.dstDrawRect.set(0f, 0f, uSpan * bmpW, vSpan * bmpH)
        native.save()
        native.clipPath(scratch.endCapCellPath)
        native.concat(scratch.headbandHomographyMatrix)
        scratch.bitmapPaint.alpha = 255
        native.drawBitmap(weaveBmp, scratch.srcCropRect, scratch.dstDrawRect, scratch.bitmapPaint)
        native.restore()
      } else {
        val midShade =
          BookStage3dLighting.shadeSurfaceColor(
            baseColor = lerp(material.headbandTerracottaColor, material.headbandOffWhiteColor, if ((qItem.stripeIndex and 1) == 0) 0.15f else 0.85f),
            normal3d = qItem.normal3d,
            specularColor = material.satinSpecularColor,
            lightStrength = 0.12f,
            shadowStrength = 0.28f,
            ambientDepthBias = 0.04f,
          )
        configureGrooveOverlaySolidPaint(scratch.fillPaint, midShade.toArgb())
        native.drawPath(scratch.endCapCellPath, scratch.fillPaint)
      }

      // Apply coherent directional 3D lighting tint over the mapped textile weave
      val shadeMix =
        BookStage3dLighting.signedSurfaceShadingMix(
          normal3d = qItem.normal3d,
          lightStrength = 0.10f,
          shadowStrength = 0.28f,
          ambientDepthBias = 0.05f,
        )
      if (shadeMix < -0.005f) {
        configureGrooveOverlaySolidPaint(
          scratch.fillPaint,
          Color(0xFF1A140F).copy(alpha = (-shadeMix).coerceIn(0f, 0.32f)).toArgb(),
        )
        native.drawPath(scratch.endCapCellPath, scratch.fillPaint)
      } else if (shadeMix > 0.005f) {
        configureGrooveOverlaySolidPaint(
          scratch.fillPaint,
          material.satinSpecularColor.copy(alpha = (shadeMix * 0.55f).coerceIn(0f, 0.06f)).toArgb(),
        )
        native.drawPath(scratch.endCapCellPath, scratch.fillPaint)
      }
    }
    resetGrooveOverlayPaintDefaults(scratch.fillPaint)

    native.restore()
  }
}

private fun DrawScope.renderEndCapInteriorClosures(
  projection: BookStage3dProjection,
  material: BookStageMaterialPalette,
  scratch: StageDrawScratch,
) {
  val cavityBaseColor = lerp(material.spineShadowColor, material.overhangLipShadeColor, 0.35f)
  val headbandBaseColor = lerp(material.overhangLipShadeColor, material.spineShadowColor, 0.48f)

  fun renderCapInterior(endCap: BookStageSpineEndCap) {
    if (!endCap.isVisible) return

    fun collectKind(kind: BookStageSpineEndCapPartKind): List<BookStageSpineEndCapQuad3D> {
      val list = scratch.endCapScratchList
      list.clear()
      for (q in endCap.quads) {
        if (q.isVisible && q.partKind == kind) {
          list.add(q)
        }
      }
      return list
    }

    // 1. Deepest inner spine joint bridge
    val cavityQuads = collectKind(BookStageSpineEndCapPartKind.CORNER_CAVITY_BRIDGE)
    if (cavityQuads.isNotEmpty()) {
      drawUnifiedEndCapQuads(
        quads = cavityQuads,
        scratch = scratch,
        isUniformPlanarColor = false,
      ) { q ->
        val spineLit =
          BookStage3dLighting.shadeSpineSurface(
            material = material,
            normal3d = q.normal3d,
            shadeFactor = 0.08f,
          )
        lerp(spineLit, cavityBaseColor, 0.28f)
      }
    }

    // 2. Recessed hollow spine trough step wall between outer board rim and page spine
    val headbandQuads = collectKind(BookStageSpineEndCapPartKind.HEADBAND_STEP_WALL)
    if (headbandQuads.isNotEmpty()) {
      drawUnifiedEndCapQuads(
        quads = headbandQuads,
        scratch = scratch,
        isUniformPlanarColor = true,
      ) { q ->
        BookStage3dLighting.shadeSurfaceColor(
          baseColor = headbandBaseColor,
          normal3d = q.normal3d,
          specularColor = material.satinSpecularColor,
          lightStrength = 0.06f,
          shadowStrength = 0.40f,
          ambientDepthBias = 0.18f,
        )
      }
    }

    // 2b. Curved internal rear liner behind headband/tailband connecting posterior shoulder to spine inner rim
    val linerQuads = collectKind(BookStageSpineEndCapPartKind.SPINE_INNER_LINER)
    if (linerQuads.isNotEmpty()) {
      drawUnifiedEndCapQuads(
        quads = linerQuads,
        scratch = scratch,
        isUniformPlanarColor = false,
      ) { q ->
        val baseTone =
          if (q.vStart < 0.5f) {
            lerp(material.spineShadowColor, material.overhangLipShadeColor, 0.25f)
          } else {
            lerp(material.spineShadowColor, cavityBaseColor, 0.20f)
          }
        BookStage3dLighting.shadeSurfaceColor(
          baseColor = baseTone,
          normal3d = q.normal3d,
          specularColor = material.satinSpecularColor,
          lightStrength = 0.04f,
          shadowStrength = 0.44f,
          ambientDepthBias = 0.20f,
        )
      }
    }

    // 3. Coplanar inner overhang cheeks ordered far-to-near along world Z
    val frontCheekZ = projection.frontFace.center3d.z
    val backCheekZ = projection.backFace.center3d.z
    val drawFrontCheekFirst = frontCheekZ >= backCheekZ

    fun drawCheekKind(kind: BookStageSpineEndCapPartKind) {
      val cheekQuads = collectKind(kind)
      if (cheekQuads.isNotEmpty()) {
        drawUnifiedEndCapQuads(
          quads = cheekQuads,
          scratch = scratch,
          isUniformPlanarColor = true,
        ) { q ->
          BookStage3dLighting.shadeSurfaceColor(
            baseColor = material.overhangLipColor,
            normal3d = q.normal3d,
            specularColor = material.satinSpecularColor,
            lightStrength = 0.08f,
            shadowStrength = 0.35f,
            ambientDepthBias = 0.14f,
          )
        }
      }
    }

    if (drawFrontCheekFirst) {
      drawCheekKind(BookStageSpineEndCapPartKind.FRONT_INNER_CHEEK)
      drawCheekKind(BookStageSpineEndCapPartKind.BACK_INNER_CHEEK)
    } else {
      drawCheekKind(BookStageSpineEndCapPartKind.BACK_INNER_CHEEK)
      drawCheekKind(BookStageSpineEndCapPartKind.FRONT_INNER_CHEEK)
    }
  }

  // Paint farthest end-cap closure first
  if (projection.spineTopEndCap.depthZ >= projection.spineBottomEndCap.depthZ) {
    renderCapInterior(projection.spineTopEndCap)
    renderCapInterior(projection.spineBottomEndCap)
  } else {
    renderCapInterior(projection.spineBottomEndCap)
    renderCapInterior(projection.spineTopEndCap)
  }
}

private fun buildMasterSpineContourPath(
  rows: Int,
  cols: Int,
  scratch: StageDrawScratch,
) {
  val vertCols = cols + 1
  val vertTotal = (rows + 1) * vertCols
  for (v in 0 until vertTotal) {
    scratch.spineVertOutCount[v] = 0
  }

  var edgeCount = 0
  for (r in 0 until rows) {
    val rowBase = r * cols
    for (c in 0 until cols) {
      if (!scratch.spineCellVisible[rowBase + c]) continue
      val vTL = r * vertCols + c
      val vTR = vTL + 1
      val vBR = vTR + vertCols
      val vBL = vTL + vertCols

      // Top boundary edge: RIGHT (dir = 0)
      if (r == 0 || !scratch.spineCellVisible[(r - 1) * cols + c]) {
        val e = edgeCount++
        scratch.spineEdgeFrom[e] = vTL
        scratch.spineEdgeTo[e] = vTR
        scratch.spineEdgeDir[e] = 0
        scratch.spineEdgeUsed[e] = false
        val outIdx = scratch.spineVertOutCount[vTL]++
        if (outIdx == 0) scratch.spineVertOutEdge0[vTL] = e else scratch.spineVertOutEdge1[vTL] = e
      }
      // Right boundary edge: DOWN (dir = 1)
      if (c == cols - 1 || !scratch.spineCellVisible[rowBase + (c + 1)]) {
        val e = edgeCount++
        scratch.spineEdgeFrom[e] = vTR
        scratch.spineEdgeTo[e] = vBR
        scratch.spineEdgeDir[e] = 1
        scratch.spineEdgeUsed[e] = false
        val outIdx = scratch.spineVertOutCount[vTR]++
        if (outIdx == 0) scratch.spineVertOutEdge0[vTR] = e else scratch.spineVertOutEdge1[vTR] = e
      }
      // Bottom boundary edge: LEFT (dir = 2)
      if (r == rows - 1 || !scratch.spineCellVisible[(r + 1) * cols + c]) {
        val e = edgeCount++
        scratch.spineEdgeFrom[e] = vBR
        scratch.spineEdgeTo[e] = vBL
        scratch.spineEdgeDir[e] = 2
        scratch.spineEdgeUsed[e] = false
        val outIdx = scratch.spineVertOutCount[vBR]++
        if (outIdx == 0) scratch.spineVertOutEdge0[vBR] = e else scratch.spineVertOutEdge1[vBR] = e
      }
      // Left boundary edge: UP (dir = 3)
      if (c == 0 || !scratch.spineCellVisible[rowBase + (c - 1)]) {
        val e = edgeCount++
        scratch.spineEdgeFrom[e] = vBL
        scratch.spineEdgeTo[e] = vTL
        scratch.spineEdgeDir[e] = 3
        scratch.spineEdgeUsed[e] = false
        val outIdx = scratch.spineVertOutCount[vBL]++
        if (outIdx == 0) scratch.spineVertOutEdge0[vBL] = e else scratch.spineVertOutEdge1[vBL] = e
      }
    }
  }

  val path = scratch.masterSpinePath
  path.reset()
  path.fillType = AndroidPath.FillType.WINDING

  for (startEdge in 0 until edgeCount) {
    if (scratch.spineEdgeUsed[startEdge]) continue
    val startVert = scratch.spineEdgeFrom[startEdge]
    path.moveTo(scratch.spineVertX[startVert], scratch.spineVertY[startVert])

    var currEdge = startEdge
    var guard = 0
    while (guard < edgeCount) {
      guard++
      scratch.spineEdgeUsed[currEdge] = true
      val nextVert = scratch.spineEdgeTo[currEdge]
      if (nextVert == startVert) {
        path.close()
        break
      }
      path.lineTo(scratch.spineVertX[nextVert], scratch.spineVertY[nextVert])

      val outCount = scratch.spineVertOutCount[nextVert]
      if (outCount <= 0) {
        path.close()
        break
      }
      val e0 = scratch.spineVertOutEdge0[nextVert]
      var nextEdge = -1
      if (outCount == 1) {
        if (!scratch.spineEdgeUsed[e0]) nextEdge = e0
      } else {
        val e1 = scratch.spineVertOutEdge1[nextVert]
        val preferredDir = (scratch.spineEdgeDir[currEdge] + 1) and 3
        val u0 = !scratch.spineEdgeUsed[e0]
        val u1 = !scratch.spineEdgeUsed[e1]
        nextEdge =
          when {
            u0 && u1 -> if (scratch.spineEdgeDir[e1] == preferredDir) e1 else e0
            u0 -> e0
            u1 -> e1
            else -> -1
          }
      }
      if (nextEdge < 0) {
        path.close()
        break
      }
      currEdge = nextEdge
    }
  }
}

/**
 * Rasterizes the spine label (accent rules, title, author) in the finished
 * book's spine-arc coordinate space: [spineArcW] is always the final arc,
 * never the still-forming one. During Marco 1 formation the caller maps
 * this bitmap onto the narrower formed spine, compressing the whole label
 * horizontally by formed/final arc, so the text is born compressed and
 * decompresses continuously instead of clipping against a half-formed
 * bitmap or popping through the binary fit gates below (those gates now
 * only make the production decision for genuinely thin finished spines).
 * The constant rasterization width also keeps the bitmap cache stable
 * across formation frames.
 */
private fun DrawScope.ensureSpineLabelBitmap(
  spineArcW: Float,
  straightSpineH: Float,
  material: BookStageMaterialPalette,
  frontLayouts: StageTypographicFrontLayouts,
  scratch: StageDrawScratch,
): Bitmap? {
  val titleLayout = frontLayouts.spineTitleLayout ?: return null
  val authorLayout = frontLayouts.spineAuthorLayout
  val onArgb = material.spineOnColor.toArgb()
  val ruleArgb = material.spineAccentRuleColor.toArgb()
  val existing = scratch.spineLabelBitmap
  if (existing != null &&
    !existing.isRecycled &&
    scratch.cachedSpineTitleRef === titleLayout &&
    scratch.cachedSpineAuthorRef === authorLayout &&
    abs(scratch.cachedSpineArcW - spineArcW) < 0.5f &&
    abs(scratch.cachedSpineBodyH - straightSpineH) < 0.5f &&
    scratch.cachedSpineOnArgb == onArgb &&
    scratch.cachedSpineRuleArgb == ruleArgb
  ) {
    return existing
  }

  val oversample = 2f
  val bmpW = (spineArcW * oversample).roundToInt().coerceIn(24, 512)
  val bmpH = (straightSpineH * oversample).roundToInt().coerceIn(64, 1024)
  val bmp =
    if (existing != null && !existing.isRecycled && existing.width == bmpW && existing.height == bmpH) {
      existing.eraseColor(android.graphics.Color.TRANSPARENT)
      existing
    } else {
      existing?.recycle()
      Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
    }

  scratch.spineLabelBitmap = bmp
  scratch.cachedSpineTitleRef = titleLayout
  scratch.cachedSpineAuthorRef = authorLayout
  scratch.cachedSpineArcW = spineArcW
  scratch.cachedSpineBodyH = straightSpineH
  scratch.cachedSpineOnArgb = onArgb
  scratch.cachedSpineRuleArgb = ruleArgb

  val sx = bmpW.toFloat() / spineArcW.coerceAtLeast(1f)
  val sy = bmpH.toFloat() / straightSpineH.coerceAtLeast(1f)
  scratch.spineLabelCanvas.setBitmap(bmp)
  scratch.spineLabelCanvas.save()
  scratch.spineLabelCanvas.scale(sx, sy)
  scratch.spineLabelDrawScope.draw(
    density = this,
    layoutDirection = layoutDirection,
    canvas = ComposeCanvas(scratch.spineLabelCanvas),
    size = Size(spineArcW, straightSpineH),
  ) {
    val ruleYTop = max(6.dp.toPx(), straightSpineH * 0.055f)
    val ruleYBot = (straightSpineH - ruleYTop).coerceAtLeast(ruleYTop + 8f)
    val bandMarginX = (spineArcW * 0.22f).coerceIn(2.dp.toPx(), spineArcW * 0.34f)
    val ruleStrokeW = max(1.0f, 1.15.dp.toPx())
    if (spineArcW - bandMarginX * 2f >= 2.5f) {
      drawLine(
        color = material.spineAccentRuleColor,
        start = Offset(bandMarginX, ruleYTop),
        end = Offset(spineArcW - bandMarginX, ruleYTop),
        strokeWidth = ruleStrokeW,
      )
      drawLine(
        color = material.spineAccentRuleColor,
        start = Offset(bandMarginX, ruleYBot),
        end = Offset(spineArcW - bandMarginX, ruleYBot),
        strokeWidth = ruleStrokeW,
      )
    }

    val ruleClearance = max(7.dp.toPx(), straightSpineH * 0.045f)
    val availTopY = ruleYTop + ruleClearance
    val availBotY = (ruleYBot - ruleClearance).coerceAtLeast(availTopY + 8f)
    val availSpanY = (availBotY - availTopY).coerceAtLeast(8f)
    val usableCrossW = spineArcW * 0.86f
    val centerX = spineArcW * 0.5f

    val resolvedAuthorLayout =
      authorLayout?.takeIf {
        frontLayouts.spineAuthorText.isNotBlank() && it.size.height <= usableCrossW * 1.08f
      }
    val authorLen = resolvedAuthorLayout?.size?.width?.toFloat() ?: 0f
    val authorGap = max(9.dp.toPx(), straightSpineH * 0.04f)
    val authorCenterY =
      if (resolvedAuthorLayout != null) {
        (availBotY - authorLen * 0.5f).coerceIn(availTopY + availSpanY * 0.58f, availBotY - authorLen * 0.5f)
      } else {
        availBotY
      }
    val titleMaxBotY =
      if (resolvedAuthorLayout != null) {
        (authorCenterY - authorLen * 0.5f - authorGap).coerceAtLeast(availTopY + 6f)
      } else {
        availBotY
      }

    if (titleLayout.size.height <= usableCrossW * 1.12f) {
      val titleLen = titleLayout.size.width.toFloat()
      val minCY = availTopY + titleLen * 0.5f
      val maxCY = (titleMaxBotY - titleLen * 0.5f).coerceAtLeast(minCY)
      val preferredCY =
        if (resolvedAuthorLayout != null) {
          val balanced = (availTopY + titleMaxBotY) * 0.5f
          minCY + (balanced - minCY) * 0.72f
        } else {
          straightSpineH * 0.5f
        }
      val titleCenterY = preferredCY.coerceIn(minCY, maxCY)
      // Editorial top-to-bottom spine orientation (+90deg clockwise rotation: top -> bottom, ascenders toward front hinge)
      withTransform({
        translate(left = centerX, top = titleCenterY)
        rotate(degrees = +90f, pivot = Offset.Zero)
      }) {
        drawText(
          textLayoutResult = titleLayout,
          color = material.spineOnColor,
          topLeft = Offset(-titleLayout.size.width * 0.5f, -titleLayout.size.height * 0.5f),
        )
      }
    }

    if (resolvedAuthorLayout != null) {
      val authorColor = material.spineOnColor.copy(alpha = (material.spineOnColor.alpha * 0.76f).coerceIn(0f, 1f))
      withTransform({
        translate(left = centerX, top = authorCenterY)
        rotate(degrees = +90f, pivot = Offset.Zero)
      }) {
        drawText(
          textLayoutResult = resolvedAuthorLayout,
          color = authorColor,
          topLeft = Offset(-resolvedAuthorLayout.size.width * 0.5f, -resolvedAuthorLayout.size.height * 0.5f),
        )
      }
    }
  }
  scratch.spineLabelCanvas.restore()
  scratch.spineLabelCanvas.setBitmap(null)
  return bmp
}

private fun DrawScope.renderCrownedSpine(
  projection: BookStage3dProjection,
  material: BookStageMaterialPalette,
  frontLayouts: StageTypographicFrontLayouts?,
  clothPatina: CachedClothPatinaResource?,
  clothPatinaIntensity: Float,
  scratch: StageDrawScratch,
) {
  val bodySegs = projection.curvedSpineBodySegments
  if (bodySegs.isEmpty()) return

  val cols = bodySegs.size.coerceAtMost(MAX_SPINE_GRID_COLS)
  val cornerSteps = BookStage3dDefaults.CORNER_CURVE_STEPS
  val hasCorners =
    projection.spineTopCornerQuads.size == cols * cornerSteps &&
      projection.spineBottomCornerQuads.size == cols * cornerSteps
  val rows = if (hasCorners) 2 * cornerSteps + 1 else 1
  val bodyRow = if (hasCorners) cornerSteps else 0
  val vertCols = cols + 1
  val cellTotal = rows * cols

  for (idx in 0 until cellTotal) {
    scratch.spineCellVisible[idx] = false
  }

  var count = 0

  fun registerVisibleCell(
    row: Int,
    col: Int,
    q: BookStageQuad2D,
    normal3d: StageVec3,
    normalStart3d: StageVec3,
    normalEnd3d: StageVec3,
    depthZ: Float,
    shadeFactor: Float,
    shadeFactorStart: Float,
    shadeFactorEnd: Float,
  ) {
    scratch.spineCellVisible[row * cols + col] = true
    val vTL = row * vertCols + col
    val vTR = vTL + 1
    val vBR = vTR + vertCols
    val vBL = vTL + vertCols
    scratch.spineVertX[vTL] = q.topLeft.x
    scratch.spineVertY[vTL] = q.topLeft.y
    scratch.spineVertX[vTR] = q.topRight.x
    scratch.spineVertY[vTR] = q.topRight.y
    scratch.spineVertX[vBR] = q.bottomRight.x
    scratch.spineVertY[vBR] = q.bottomRight.y
    scratch.spineVertX[vBL] = q.bottomLeft.x
    scratch.spineVertY[vBL] = q.bottomLeft.y

    val item = ensureSpinePartItem(scratch, count++)
    item.quad = q
    item.normal3d = normal3d
    item.normalStart3d = normalStart3d
    item.normalEnd3d = normalEnd3d
    item.depthZ = depthZ
    item.shadeFactor = shadeFactor
    item.shadeFactorStart = shadeFactorStart
    item.shadeFactorEnd = shadeFactorEnd
    item.gridRow = row
    item.gridCol = col
  }

  for (col in 0 until cols) {
    val seg = bodySegs[col]
    if (seg.isVisible) {
      registerVisibleCell(
        row = bodyRow,
        col = col,
        q = seg.quad,
        normal3d = seg.normal3d,
        normalStart3d = seg.normalStart3d,
        normalEnd3d = seg.normalEnd3d,
        depthZ = seg.depthZ,
        shadeFactor = seg.shadeFactor,
        shadeFactorStart = seg.shadeFactorStart,
        shadeFactorEnd = seg.shadeFactorEnd,
      )
    }
  }

  if (hasCorners) {
    for (col in 0 until cols) {
      for (k in 0 until cornerSteps) {
        val topCq = projection.spineTopCornerQuads[col * cornerSteps + k]
        if (topCq.isVisible) {
          val row = (cornerSteps - 1) - k
          registerVisibleCell(
            row = row,
            col = col,
            q = topCq.quad,
            normal3d = topCq.normal3d,
            normalStart3d = topCq.normalStart3d,
            normalEnd3d = topCq.normalEnd3d,
            depthZ = topCq.depthZ,
            shadeFactor = topCq.shadeFactor,
            shadeFactorStart = topCq.shadeFactorStart,
            shadeFactorEnd = topCq.shadeFactorEnd,
          )
        }
        val botCq = projection.spineBottomCornerQuads[col * cornerSteps + k]
        if (botCq.isVisible) {
          val row = (cornerSteps + 1) + k
          registerVisibleCell(
            row = row,
            col = col,
            q = botCq.quad,
            normal3d = botCq.normal3d,
            normalStart3d = botCq.normalStart3d,
            normalEnd3d = botCq.normalEnd3d,
            depthZ = botCq.depthZ,
            shadeFactor = botCq.shadeFactor,
            shadeFactorStart = botCq.shadeFactorStart,
            shadeFactorEnd = botCq.shadeFactorEnd,
          )
        }
      }
    }
  }

  if (count == 0) return

  // Build exact closed exterior spine silhouette directly from projected 3D vertices
  buildMasterSpineContourPath(rows = rows, cols = cols, scratch = scratch)

  // Sort visible spine patches back-to-front by world Z
  val pool = scratch.spinePartsPool
  for (i in 1 until count) {
    val key = pool[i]
    var j = i - 1
    while (j >= 0 && pool[j].depthZ < key.depthZ) {
      pool[j + 1] = pool[j]
      j--
    }
    pool[j + 1] = key
  }

  val spineWeaveShader = StageSurfaceTextureProvider.clothWeaveShader()
  val straightSpineH = (projection.heightPx - 2f * projection.spineRadiusPx).coerceAtLeast(1f)
  val spineArcW = projection.spineArcLengthPx.coerceAtLeast(projection.thicknessPx).coerceAtLeast(1f)

  // Sum true visible screen span across curved body segments (never collapses when one hinge wraps behind crown)
  var visibleBodySpanPx = 0f
  var anchorCenterX = 0f
  var anchorCenterY = 0f
  var anchorDirX = 0f
  var anchorDirY = 1f
  var anchorCount = 0
  for (i in 0 until cols) {
    val seg = bodySegs[i]
    if (!seg.isVisible) continue
    val q = seg.quad
    val topLen = hypot(q.topRight.x - q.topLeft.x, q.topRight.y - q.topLeft.y)
    val botLen = hypot(q.bottomRight.x - q.bottomLeft.x, q.bottomRight.y - q.bottomLeft.y)
    visibleBodySpanPx += 0.5f * (topLen + botLen)
    anchorCenterX += (q.topLeft.x + q.topRight.x + q.bottomRight.x + q.bottomLeft.x) * 0.25f
    anchorCenterY += (q.topLeft.y + q.topRight.y + q.bottomRight.y + q.bottomLeft.y) * 0.25f
    anchorDirX += ((q.bottomLeft.x - q.topLeft.x) + (q.bottomRight.x - q.topRight.x)) * 0.5f
    anchorDirY += ((q.bottomLeft.y - q.topLeft.y) + (q.bottomRight.y - q.topRight.y)) * 0.5f
    anchorCount++
  }

  // Label lives in final-arc space; mapping below compresses it onto the
  // formed spine. At formation 1 final == formed, ratio is exactly 1 and
  // the render is pixel-identical to production.
  val spineLabelArcW = projection.spineArcLengthFinalPx.coerceAtLeast(spineArcW)
  val spineLabelBmp =
    if (frontLayouts != null && visibleBodySpanPx >= 1.8f) {
      ensureSpineLabelBitmap(
        spineArcW = spineLabelArcW,
        straightSpineH = straightSpineH,
        material = material,
        frontLayouts = frontLayouts,
        scratch = scratch,
      )
    } else {
      null
    }

  drawIntoCanvas { canvas ->
    val native = canvas.nativeCanvas
    native.save()
    native.clipPath(scratch.masterSpinePath)

    // 0. Solid opaque undercoat of the closed masterSpinePath ensures zero page-block/bg AA bleed at internal junctions
    val basePart = pool[count / 2]
    val undercoatColor =
      BookStage3dLighting.shadeSpineSurface(
        material = material,
        normal3d = basePart.normal3d,
        shadeFactor = basePart.shadeFactor,
      )
    scratch.fillPaint.color = undercoatColor.toArgb()
    native.drawPath(scratch.masterSpinePath, scratch.fillPaint)

    // 1. Continuous opaque cylindrical shading: disable internal AA so adjacent cells tile seamlessly inside clipPath
    scratch.fillPaint.isAntiAlias = false
    for (i in 0 until count) {
      val seg = pool[i]
      val q = seg.quad
      val r = seg.gridRow
      val c = seg.gridCol
      val overlapLeft = c > 0 && scratch.spineCellVisible[r * cols + (c - 1)]
      val overlapRight = c < cols - 1 && scratch.spineCellVisible[r * cols + (c + 1)]
      val overlapArcTop = r > 0 && scratch.spineCellVisible[(r - 1) * cols + c]
      val overlapArcBot = r < rows - 1 && scratch.spineCellVisible[(r + 1) * cols + c]

      val dxTop = q.topRight.x - q.topLeft.x
      val dyTop = q.topRight.y - q.topLeft.y
      val lenTop = kotlin.math.hypot(dxTop, dyTop).coerceAtLeast(1f)
      val dxBot = q.bottomRight.x - q.bottomLeft.x
      val dyBot = q.bottomRight.y - q.bottomLeft.y
      val lenBot = kotlin.math.hypot(dxBot, dyBot).coerceAtLeast(1f)

      val extLeftTop = if (overlapLeft) 0.30f / lenTop else 0f
      val extRightTop = if (overlapRight) 0.30f / lenTop else 0f
      val extLeftBot = if (overlapLeft) 0.30f / lenBot else 0f
      val extRightBot = if (overlapRight) 0.30f / lenBot else 0f

      var tlX = q.topLeft.x - dxTop * extLeftTop
      var tlY = q.topLeft.y - dyTop * extLeftTop
      var trX = q.topRight.x + dxTop * extRightTop
      var trY = q.topRight.y + dyTop * extRightTop
      var brX = q.bottomRight.x + dxBot * extRightBot
      var brY = q.bottomRight.y + dyBot * extRightBot
      var blX = q.bottomLeft.x - dxBot * extLeftBot
      var blY = q.bottomLeft.y - dyBot * extLeftBot

      if (overlapArcTop || overlapArcBot) {
        val dxArcL = q.bottomLeft.x - q.topLeft.x
        val dyArcL = q.bottomLeft.y - q.topLeft.y
        val lenArcL = kotlin.math.hypot(dxArcL, dyArcL).coerceAtLeast(1f)
        val dxArcR = q.bottomRight.x - q.topRight.x
        val dyArcR = q.bottomRight.y - q.topRight.y
        val lenArcR = kotlin.math.hypot(dxArcR, dyArcR).coerceAtLeast(1f)
        val arcTopFracL = if (overlapArcTop) 0.30f / lenArcL else 0f
        val arcTopFracR = if (overlapArcTop) 0.30f / lenArcR else 0f
        val arcBotFracL = if (overlapArcBot) 0.30f / lenArcL else 0f
        val arcBotFracR = if (overlapArcBot) 0.30f / lenArcR else 0f
        tlX -= dxArcL * arcTopFracL
        tlY -= dyArcL * arcTopFracL
        trX -= dxArcR * arcTopFracR
        trY -= dyArcR * arcTopFracR
        brX += dxArcR * arcBotFracR
        brY += dyArcR * arcBotFracR
        blX += dxArcL * arcBotFracL
        blY += dyArcL * arcBotFracL
      }

      val segStartArgb =
        BookStage3dLighting.shadeSpineSurface(
          material = material,
          normal3d = seg.normalStart3d,
          shadeFactor = seg.shadeFactorStart,
        ).toArgb()
      val segEndArgb =
        BookStage3dLighting.shadeSpineSurface(
          material = material,
          normal3d = seg.normalEnd3d,
          shadeFactor = seg.shadeFactorEnd,
        ).toArgb()
      val midLx = (tlX + blX) * 0.5f
      val midLy = (tlY + blY) * 0.5f
      val midRx = (trX + brX) * 0.5f
      val midRy = (trY + brY) * 0.5f
      val gradSpanSq = (midRx - midLx) * (midRx - midLx) + (midRy - midLy) * (midRy - midLy)
      if (gradSpanSq > 0.04f && segStartArgb != segEndArgb) {
        configureGrooveOverlayShaderPaint(
          scratch.fillPaint,
          AndroidLinearGradient(midLx, midLy, midRx, midRy, segStartArgb, segEndArgb, AndroidShader.TileMode.CLAMP),
        )
      } else {
        val segColor =
          BookStage3dLighting.shadeSpineSurface(
            material = material,
            normal3d = seg.normal3d,
            shadeFactor = seg.shadeFactor,
          )
        configureGrooveOverlaySolidPaint(scratch.fillPaint, segColor.toArgb())
      }
      scratch.spineCellPath.reset()
      scratch.spineCellPath.moveTo(tlX, tlY)
      scratch.spineCellPath.lineTo(trX, trY)
      scratch.spineCellPath.lineTo(brX, brY)
      scratch.spineCellPath.lineTo(blX, blY)
      scratch.spineCellPath.close()
      native.drawPath(scratch.spineCellPath, scratch.fillPaint)
    }
    resetGrooveOverlayPaintDefaults(scratch.fillPaint)

    // 1.5. Organic cloth patina mapped continuously onto the curved spine & corners before B1 weave.
    // Marco 3.2: final-arc space (spineLabelArcW), so the spine patina is
    // compressed onto the forming spine exactly like the label and joins
    // the front/back windows, which also map on the final arc.
    if (clothPatina != null) {
      drawSpineClothPatina(
        native = native,
        patina = clothPatina,
        coverW = projection.widthPx,
        coverH = projection.heightPx,
        spineRadiusPx = projection.spineRadiusPx,
        spineArcW = spineLabelArcW,
        bodySegs = bodySegs,
        cols = cols,
        bodyRow = bodyRow,
        cornerSteps = cornerSteps,
        visiblePartCount = count,
        intensity = clothPatinaIntensity,
        scratch = scratch,
      )
    }

    // 2. Single-pass organic linen weave microtexture aligned to the book spine axis and center
    if (spineWeaveShader != null) {
      if (anchorCount > 0) {
        val cx = anchorCenterX / anchorCount.toFloat()
        val cy = anchorCenterY / anchorCount.toFloat()
        val dirAngleDeg = (atan2(anchorDirY.toDouble(), anchorDirX.toDouble()) * (180.0 / PI)).toFloat() - 90f
        scratch.spineTextureMatrix.reset()
        scratch.spineTextureMatrix.postScale(0.75f, 0.75f)
        scratch.spineTextureMatrix.postRotate(dirAngleDeg)
        scratch.spineTextureMatrix.postTranslate(cx, cy)
        spineWeaveShader.setLocalMatrix(scratch.spineTextureMatrix)
      }
      scratch.shaderPaint.shader = spineWeaveShader
      scratch.shaderPaint.alpha = 185
      native.drawPath(scratch.masterSpinePath, scratch.shaderPaint)
      scratch.shaderPaint.shader = null
      scratch.shaderPaint.alpha = 255
      spineWeaveShader.setLocalMatrix(null)
    }

    // 3. Curved per-strip editorial spine rules, title (top-to-bottom), and secondary author.
    // Mapping each visible curved strip individually onto its 3D quad prevents chord collapse on
    // angled 3/4 views while hiding naturally under true physical backface culling and occlusion.
    if (spineLabelBmp != null && visibleBodySpanPx >= 1.8f) {
      val grazingAlpha = ((visibleBodySpanPx - 1.8f) / 2.4f).coerceIn(0f, 1f)
      val alphaInt = (grazingAlpha * 255f).roundToInt().coerceIn(0, 255)
      if (alphaInt > 2) {
        scratch.srcCropRect.set(0, 0, spineLabelBmp.width, spineLabelBmp.height)
        // Whole final-arc label squeezed into the formed arc width: the
        // horizontal compression that keeps title/author continuous (never
        // clipped, never gated) while the spine is still forming.
        val labelCompression =
          resolveSpineLabelCompressionRatio(
            formedArcPx = spineArcW,
            finalArcPx = spineLabelArcW,
          )
        scratch.dstDrawRect.set(0f, 0f, spineLabelArcW * labelCompression, straightSpineH)
        scratch.bitmapPaint.alpha = alphaInt
        for (col in 0 until cols) {
          val seg = bodySegs[col]
          if (!seg.isVisible) continue
          val sliceStartX = seg.arcStart * spineArcW
          val sliceEndX = seg.arcEnd * spineArcW
          val sliceW = (sliceEndX - sliceStartX).coerceAtLeast(1e-3f)
          val hasStripMatrix =
            computeStageFaceHomography(
              sourceWidth = sliceW,
              sourceHeight = straightSpineH,
              quad = seg.quad,
              outMatrix = scratch.spineHomographyMatrix,
              srcScratch = scratch.srcPoints,
              dstScratch = scratch.dstPoints,
              matrixValuesScratch = scratch.matrixValues,
              minAreaPx2 = 0.015f,
              minSourceDimPx = 0.01f,
            )
          if (!hasStripMatrix) continue
          native.save()
          native.concat(scratch.spineHomographyMatrix)
          val joinL = if (col > 0 && bodySegs[col - 1].isVisible) -0.06f else 0f
          val joinR = if (col < cols - 1 && bodySegs[col + 1].isVisible) +0.06f else 0f
          scratch.localRectClipPath.reset()
          scratch.pageClipRectF.set(joinL, 0f, sliceW + joinR, straightSpineH)
          scratch.localRectClipPath.addRect(scratch.pageClipRectF, AndroidPath.Direction.CW)
          native.clipPath(scratch.localRectClipPath)
          native.translate(-sliceStartX, 0f)
          native.drawBitmap(spineLabelBmp, scratch.srcCropRect, scratch.dstDrawRect, scratch.bitmapPaint)
          native.restore()
        }
        scratch.bitmapPaint.alpha = 255
      }
    }

    native.restore()
  }
}

private fun prepareMasterGrooveBoundaryPath(
  segments: List<BookStageGrooveSegment>,
  scratch: StageDrawScratch,
): Int {
  val total = segments.size.coerceAtMost(MAX_GROOVE_SEGMENTS)
  val path = scratch.grooveMasterPath
  path.reset()
  path.fillType = AndroidPath.FillType.WINDING
  for (i in 0 until MAX_GROOVE_SEGMENTS) {
    scratch.grooveVisibleMask[i] = false
  }

  var visCount = 0
  for (i in 0 until total) {
    val seg = segments[i]
    if (!seg.isVisible) continue
    scratch.grooveVisibleMask[i] = true
    scratch.grooveOrder[visCount] = i
    val q = seg.quad
    val base = visCount * 4
    scratch.grooveEdgeP0x[base] = q.topLeft.x
    scratch.grooveEdgeP0y[base] = q.topLeft.y
    scratch.grooveEdgeP1x[base] = q.topRight.x
    scratch.grooveEdgeP1y[base] = q.topRight.y
    scratch.grooveEdgeQuadIdx[base] = visCount
    scratch.grooveEdgeCancelled[base] = false
    scratch.grooveEdgeVisited[base] = false

    scratch.grooveEdgeP0x[base + 1] = q.topRight.x
    scratch.grooveEdgeP0y[base + 1] = q.topRight.y
    scratch.grooveEdgeP1x[base + 1] = q.bottomRight.x
    scratch.grooveEdgeP1y[base + 1] = q.bottomRight.y
    scratch.grooveEdgeQuadIdx[base + 1] = visCount
    scratch.grooveEdgeCancelled[base + 1] = false
    scratch.grooveEdgeVisited[base + 1] = false

    scratch.grooveEdgeP0x[base + 2] = q.bottomRight.x
    scratch.grooveEdgeP0y[base + 2] = q.bottomRight.y
    scratch.grooveEdgeP1x[base + 2] = q.bottomLeft.x
    scratch.grooveEdgeP1y[base + 2] = q.bottomLeft.y
    scratch.grooveEdgeQuadIdx[base + 2] = visCount
    scratch.grooveEdgeCancelled[base + 2] = false
    scratch.grooveEdgeVisited[base + 2] = false

    scratch.grooveEdgeP0x[base + 3] = q.bottomLeft.x
    scratch.grooveEdgeP0y[base + 3] = q.bottomLeft.y
    scratch.grooveEdgeP1x[base + 3] = q.topLeft.x
    scratch.grooveEdgeP1y[base + 3] = q.topLeft.y
    scratch.grooveEdgeQuadIdx[base + 3] = visCount
    scratch.grooveEdgeCancelled[base + 3] = false
    scratch.grooveEdgeVisited[base + 3] = false

    visCount++
  }
  if (visCount == 0) return 0

  val edgeCount = visCount * 4
  val matchTolSq = 0.06f
  for (a in 0 until edgeCount) {
    if (scratch.grooveEdgeCancelled[a]) continue
    val qa = scratch.grooveEdgeQuadIdx[a]
    val a0x = scratch.grooveEdgeP0x[a]
    val a0y = scratch.grooveEdgeP0y[a]
    val a1x = scratch.grooveEdgeP1x[a]
    val a1y = scratch.grooveEdgeP1y[a]
    for (b in (a + 1) until edgeCount) {
      if (scratch.grooveEdgeCancelled[b] || scratch.grooveEdgeQuadIdx[b] == qa) continue
      val dx0 = a0x - scratch.grooveEdgeP1x[b]
      val dy0 = a0y - scratch.grooveEdgeP1y[b]
      if (dx0 * dx0 + dy0 * dy0 > matchTolSq) continue
      val dx1 = a1x - scratch.grooveEdgeP0x[b]
      val dy1 = a1y - scratch.grooveEdgeP0y[b]
      if (dx1 * dx1 + dy1 * dy1 <= matchTolSq) {
        scratch.grooveEdgeCancelled[a] = true
        scratch.grooveEdgeCancelled[b] = true
        break
      }
    }
  }

  var anyLoop = false
  for (startEdge in 0 until edgeCount) {
    if (scratch.grooveEdgeCancelled[startEdge] || scratch.grooveEdgeVisited[startEdge]) continue
    val startX = scratch.grooveEdgeP0x[startEdge]
    val startY = scratch.grooveEdgeP0y[startEdge]
    path.moveTo(startX, startY)
    anyLoop = true

    var currEdge = startEdge
    var steps = 0
    while (steps < edgeCount) {
      steps++
      scratch.grooveEdgeVisited[currEdge] = true
      val endX = scratch.grooveEdgeP1x[currEdge]
      val endY = scratch.grooveEdgeP1y[currEdge]

      val dsx = endX - startX
      val dsy = endY - startY
      if (steps > 2 && dsx * dsx + dsy * dsy <= matchTolSq) {
        path.close()
        break
      }
      path.lineTo(endX, endY)

      var bestNext = -1
      var bestDistSq = 1.0f
      for (cand in 0 until edgeCount) {
        if (scratch.grooveEdgeCancelled[cand] || scratch.grooveEdgeVisited[cand]) continue
        val dx = scratch.grooveEdgeP0x[cand] - endX
        val dy = scratch.grooveEdgeP0y[cand] - endY
        val d2 = dx * dx + dy * dy
        if (d2 < bestDistSq) {
          bestDistSq = d2
          bestNext = cand
        }
      }
      if (bestNext < 0) {
        path.close()
        break
      }
      currEdge = bestNext
    }
  }

  if (!anyLoop) {
    for (k in 0 until visCount) {
      val q = segments[scratch.grooveOrder[k]].quad
      path.moveTo(q.topLeft.x, q.topLeft.y)
      path.lineTo(q.topRight.x, q.topRight.y)
      path.lineTo(q.bottomRight.x, q.bottomRight.y)
      path.lineTo(q.bottomLeft.x, q.bottomLeft.y)
      path.close()
    }
  }
  return visCount
}

internal fun configureGrooveOverlayShaderPaint(
  paint: Paint,
  shader: AndroidShader,
) {
  paint.style = Paint.Style.FILL
  paint.colorFilter = null
  paint.color = android.graphics.Color.BLACK
  paint.alpha = 255
  paint.shader = shader
}

internal fun configureGrooveOverlaySolidPaint(
  paint: Paint,
  argb: Int,
) {
  paint.style = Paint.Style.FILL
  paint.colorFilter = null
  paint.shader = null
  paint.color = argb
}

internal fun resetGrooveOverlayPaintDefaults(paint: Paint) {
  paint.shader = null
  paint.colorFilter = null
  paint.style = Paint.Style.FILL
  paint.color = android.graphics.Color.BLACK
  paint.alpha = 255
  paint.isAntiAlias = true
}

private fun DrawScope.renderFrenchGrooveBand(
  isFront: Boolean,
  projection: BookStage3dProjection,
  material: BookStageMaterialPalette,
  coverW: Float,
  coverH: Float,
  spineArcW: Float,
  loadedDrawable: Drawable?,
  isPhotoLoading: Boolean,
  loadingBackdropColor: Color,
  contentScale: ContentScale,
  coverPaletteEntry: com.example.core.designsystem.DipeCoverPaletteEntry,
  frontLayouts: StageTypographicFrontLayouts?,
  backPrepared: StageBackCoverPreparedData,
  clothPatina: CachedClothPatinaResource?,
  clothPatinaIntensity: Float,
  scratch: StageDrawScratch,
) {
  val segments = if (isFront) projection.frontGrooveSegments else projection.backGrooveSegments
  if (segments.isEmpty()) return

  val visCount = prepareMasterGrooveBoundaryPath(segments = segments, scratch = scratch)
  if (visCount == 0) return

  // Sort visible groove strips back-to-front by world Z
  for (i in 1 until visCount) {
    val keySegIdx = scratch.grooveOrder[i]
    val keyZ = segments[keySegIdx].depthZ
    var j = i - 1
    while (j >= 0 && segments[scratch.grooveOrder[j]].depthZ < keyZ) {
      scratch.grooveOrder[j + 1] = scratch.grooveOrder[j]
      j--
    }
    scratch.grooveOrder[j + 1] = keySegIdx
  }

  val boardFace = if (isFront) projection.frontFace else projection.backFace
  val flatBoardNormal = boardFace.normal3d
  val grazingShadeAlpha =
    BookStage3dLighting.coverGrazingShadeAlpha(
      facingRatio = boardFace.facingRatio,
      normal3d = flatBoardNormal,
      isFrontCover = isFront,
    )
  val sheenAlpha =
    BookStage3dLighting.satinSheenAlpha(
      normal3d = flatBoardNormal,
      facingRatio = boardFace.facingRatio,
      themeTone = material.themeTone,
    )

  val isPhotoFront = isFront && loadedDrawable != null
  val isTypoFront = isFront && !isPhotoFront && !isPhotoLoading && frontLayouts != null
  val isTypoBack = !isFront && loadedDrawable == null && !isPhotoLoading && frontLayouts != null
  val backPalette = material.backRenderPalette

  val spineHingeColor =
    if (projection.curvedSpineBodySegments.isNotEmpty()) {
      val hingeSpineSeg =
        if (isFront) projection.curvedSpineBodySegments.last() else projection.curvedSpineBodySegments.first()
      BookStage3dLighting.shadeSpineSurface(
        material = material,
        normal3d = hingeSpineSeg.normal3d,
        shadeFactor = hingeSpineSeg.shadeFactor,
      )
    } else {
      BookStage3dLighting.shadeSpineSurface(
        material = material,
        normal3d = flatBoardNormal,
        shadeFactor = 0f,
      )
    }

  val frontBoardBaseShaded =
    if (isTypoFront) {
      var c = coverPaletteEntry.clothColor
      if (grazingShadeAlpha > 0.005f) {
        c = lerp(c, Color(0xFF161310), grazingShadeAlpha)
      }
      if (sheenAlpha > 0.005f) {
        c = lerp(c, material.satinSpecularColor, (sheenAlpha * 0.35f).coerceIn(0f, 0.04f))
      }
      c
    } else {
      material.frontBevelFallbackColor
    }

  val undercoatColor =
    when {
      isFront && isPhotoLoading -> loadingBackdropColor
      isFront ->
        BookStage3dLighting.shadeSurfaceColor(
          baseColor = if (isPhotoFront) material.frontBevelFallbackColor else frontBoardBaseShaded,
          normal3d = segments[scratch.grooveOrder[visCount / 2]].normal3d,
          specularColor = material.satinSpecularColor,
          lightStrength = 0.08f,
          shadowStrength = 0.28f,
        )
      else ->
        BookStage3dLighting.shadeSurfaceColor(
          baseColor = backPalette.midFieldColor,
          normal3d = segments[scratch.grooveOrder[visCount / 2]].normal3d,
          specularColor = material.satinSpecularColor,
          lightStrength = 0.08f,
          shadowStrength = 0.28f,
        )
    }

  val bmp =
    if (isPhotoFront) {
      (loadedDrawable as? BitmapDrawable)?.bitmap
    } else {
      null
    }

  fun typoColorAt(u: Float, normal: StageVec3, depthFrac: Float): Int {
    val hingeBlend = (u.coerceIn(0f, 1f) / 0.38f).coerceIn(0f, 1f)
    val smoothHinge = hingeBlend * hingeBlend * (3f - 2f * hingeBlend)
    val baseCloth = lerp(spineHingeColor, frontBoardBaseShaded, smoothHinge)
    val mix =
      BookStage3dLighting.frenchGrooveShadingMix(
        normal3d = normal,
        flatBoardNormal = flatBoardNormal,
        depthFrac = depthFrac,
        themeTone = material.themeTone,
        isPhotoCover = false,
      )
    val shaded =
      when {
        mix < 0f -> lerp(baseCloth, Color(0xFF14110D), (-mix).coerceIn(0f, 0.38f))
        mix > 0f -> lerp(baseCloth, Color(0xFFF6EFE2), (mix * 0.42f).coerceIn(0f, 0.042f))
        else -> baseCloth
      }
    return shaded.toArgb()
  }

  fun DrawScope.drawMappedCoverSlice(
    native: android.graphics.Canvas,
    clipL: Float,
    clipR: Float,
    applyTranslucentOverlays: Boolean,
    useCrispRectClip: Boolean = false,
  ) {
    if (useCrispRectClip) {
      native.clipRect(clipL, 0f, clipR, coverH)
    } else {
      scratch.localRectClipPath.reset()
      scratch.pageClipRectF.set(clipL, 0f, clipR, coverH)
      scratch.localRectClipPath.addRect(scratch.pageClipRectF, AndroidPath.Direction.CW)
      native.clipPath(scratch.localRectClipPath)
    }

    if (isFront) {
      when {
        loadedDrawable != null -> {
          val validBmp =
            bmp?.takeIf {
              !it.isRecycled &&
                (native.isHardwareAccelerated ||
                  Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
                  it.config != Bitmap.Config.HARDWARE)
            }
          if (validBmp != null) {
            if (contentScale == ContentScale.Fit) {
              drawRect(color = loadingBackdropColor, size = Size(coverW, coverH))
            }
            computeCoverImagePlacement(
              intrinsicW = validBmp.width,
              intrinsicH = validBmp.height,
              coverW = coverW,
              coverH = coverH,
              contentScale = contentScale,
              outSrcRect = scratch.srcCropRect,
              outDstRect = scratch.dstDrawRect,
            )
            native.drawBitmap(validBmp, scratch.srcCropRect, scratch.dstDrawRect, scratch.bitmapPaint)
          } else {
            if (contentScale == ContentScale.Fit) {
              drawRect(color = loadingBackdropColor, size = Size(coverW, coverH))
            }
            scratch.prevDrawableBounds.set(loadedDrawable.bounds)
            val scaleX = coverW / max(1, loadedDrawable.intrinsicWidth).toFloat()
            val scaleY = coverH / max(1, loadedDrawable.intrinsicHeight).toFloat()
            val fitScale = if (contentScale == ContentScale.Fit) min(scaleX, scaleY) else max(scaleX, scaleY)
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
            loadedDrawable.bounds = scratch.prevDrawableBounds
          }
        }

        isPhotoLoading -> {
          drawRect(color = loadingBackdropColor, size = Size(coverW, coverH))
        }

        else -> {
          drawRect(color = coverPaletteEntry.clothColor, size = Size(coverW, coverH))
        }
      }
    } else {
      drawRect(brush = backPrepared.baseBrush, size = Size(coverW, coverH))
      with(BookBackDesignRenderer) {
        renderPreparedGeometry(
          g = backPrepared.preparedGeometry,
          spec = backPrepared.compositionSpec,
          palette = backPalette,
          strokeStyle = Stroke(width = 0.75.dp.toPx()),
          thinStrokeStyle = Stroke(width = 0.55.dp.toPx()),
        )
      }
      backPrepared.upperCushionBrush?.let {
        drawRect(brush = it, size = Size(coverW, coverH))
      }
      if (applyTranslucentOverlays) {
        if (isTypoBack) {
          StageSurfaceTextureProvider.clothWeaveShader()?.let { weave ->
            val backClothAlpha =
              typographicBackClothAlpha(
                facingRatio = boardFace.facingRatio,
                normal3d = flatBoardNormal,
                finish = material.typographicBackClothFinish,
              )
            scratch.shaderPaint.shader = weave
            scratch.shaderPaint.colorFilter = null
            scratch.shaderPaint.alpha = backClothAlpha
            native.drawRect(0f, 0f, coverW, coverH, scratch.shaderPaint)
            scratch.shaderPaint.shader = null
            scratch.shaderPaint.alpha = 255
          }
        } else if (backPrepared.compositionSpec.textureOpacity > 0.02f) {
          StageSurfaceTextureProvider.editorialPaperBackShader()?.let { paperShader ->
            val backFinish = material.backPaperFinish
            val paperAlpha =
              (backFinish.microTextureAlpha * (0.72f + 0.28f * backPrepared.compositionSpec.textureOpacity.coerceIn(0f, 1f)))
                .roundToInt()
                .coerceIn(130, 235)
            scratch.shaderPaint.shader = paperShader
            scratch.shaderPaint.colorFilter = null
            scratch.shaderPaint.alpha = paperAlpha
            native.drawRect(0f, 0f, coverW, coverH, scratch.shaderPaint)
            scratch.shaderPaint.shader = null
            scratch.shaderPaint.alpha = 255
          }
        }
      }
    }

    if (applyTranslucentOverlays && grazingShadeAlpha > 0.005f) {
      drawRect(color = Color(0xFF161310).copy(alpha = grazingShadeAlpha), size = Size(coverW, coverH))
    }
  }

  drawIntoCanvas { canvas ->
    val native = canvas.nativeCanvas
    native.save()
    native.clipPath(scratch.grooveMasterPath)

    // 0. Solid opaque undercoat of the closed master contour; for photo/back covers paint ONLY the opaque
    //    artwork plane underneath (zero translucent overlays yet) as a seamless AA backstop for Pass 1.
    configureGrooveOverlaySolidPaint(scratch.fillPaint, undercoatColor.toArgb())
    scratch.fillPaint.isAntiAlias = true
    native.drawPath(scratch.grooveMasterPath, scratch.fillPaint)

    if (!isTypoFront) {
      val firstSeg = segments.first()
      val lastSeg = segments.last()
      val bandW = (lastSeg.localXEnd - firstSeg.localXStart).coerceAtLeast(1e-2f)
      val bandFullQuad =
        if (isFront) {
          BookStageQuad2D(
            topLeft = firstSeg.fullHeightQuad.topLeft,
            topRight = lastSeg.fullHeightQuad.topRight,
            bottomRight = lastSeg.fullHeightQuad.bottomRight,
            bottomLeft = firstSeg.fullHeightQuad.bottomLeft,
          )
        } else {
          BookStageQuad2D(
            topLeft = lastSeg.fullHeightQuad.topLeft,
            topRight = firstSeg.fullHeightQuad.topRight,
            bottomRight = firstSeg.fullHeightQuad.bottomRight,
            bottomLeft = lastSeg.fullHeightQuad.bottomLeft,
          )
        }
      if (computeStageFaceHomography(
          sourceWidth = bandW,
          sourceHeight = coverH,
          quad = bandFullQuad,
          outMatrix = scratch.grooveStripMatrix,
          srcScratch = scratch.srcPoints,
          dstScratch = scratch.dstPoints,
          matrixValuesScratch = scratch.matrixValues,
          minAreaPx2 = 0.05f,
          minSourceDimPx = 0.02f,
        )
      ) {
        native.save()
        native.concat(scratch.grooveStripMatrix)
        if (isFront) {
          native.translate(-firstSeg.localXStart, 0f)
          drawMappedCoverSlice(
            native = native,
            clipL = firstSeg.localXStart - 2f,
            clipR = lastSeg.localXEnd + 2f,
            applyTranslucentOverlays = false,
          )
        } else {
          val coverX0 = coverW - lastSeg.localXEnd
          val coverX1 = coverW - firstSeg.localXStart
          native.translate(-coverX0, 0f)
          drawMappedCoverSlice(
            native = native,
            clipL = coverX0 - 2f,
            clipR = coverX1 + 2f,
            applyTranslucentOverlays = false,
          )
        }
        native.restore()
      }
    }

    if (isTypoFront) {
      // Smooth C0 cloth gradient across each strip (zero vertical Mach banding)
      resetGrooveOverlayPaintDefaults(scratch.fillPaint)
      scratch.fillPaint.isAntiAlias = false
      for (orderIdx in 0 until visCount) {
        val colIdx = scratch.grooveOrder[orderIdx]
        val seg = segments[colIdx]
        val q = seg.quad

        val overlapColPrev = colIdx > 0 && scratch.grooveVisibleMask[colIdx - 1]
        val overlapColNext = colIdx < segments.lastIndex && scratch.grooveVisibleMask[colIdx + 1]

        val dxTop = q.topRight.x - q.topLeft.x
        val dyTop = q.topRight.y - q.topLeft.y
        val lenTop = kotlin.math.hypot(dxTop, dyTop).coerceAtLeast(1f)
        val dxBot = q.bottomRight.x - q.bottomLeft.x
        val dyBot = q.bottomRight.y - q.bottomLeft.y
        val lenBot = kotlin.math.hypot(dxBot, dyBot).coerceAtLeast(1f)

        val extLeftTop = if (overlapColPrev) 0.30f / lenTop else 0f
        val extRightTop = if (overlapColNext) 0.30f / lenTop else 0f
        val extLeftBot = if (overlapColPrev) 0.30f / lenBot else 0f
        val extRightBot = if (overlapColNext) 0.30f / lenBot else 0f

        val argb0 = typoColorAt(seg.uStart, seg.normalStart3d, seg.depthFracStart)
        val argb1 = typoColorAt(seg.uEnd, seg.normalEnd3d, seg.depthFracEnd)
        val midLx = (q.topLeft.x + q.bottomLeft.x) * 0.5f
        val midLy = (q.topLeft.y + q.bottomLeft.y) * 0.5f
        val midRx = (q.topRight.x + q.bottomRight.x) * 0.5f
        val midRy = (q.topRight.y + q.bottomRight.y) * 0.5f

        val gradSpanSq = (midRx - midLx) * (midRx - midLx) + (midRy - midLy) * (midRy - midLy)
        if (gradSpanSq > 0.04f && argb0 != argb1) {
          configureGrooveOverlayShaderPaint(
            scratch.fillPaint,
            AndroidLinearGradient(
              midLx,
              midLy,
              midRx,
              midRy,
              argb0,
              argb1,
              AndroidShader.TileMode.CLAMP,
            ),
          )
        } else {
          configureGrooveOverlaySolidPaint(
            scratch.fillPaint,
            typoColorAt((seg.uStart + seg.uEnd) * 0.5f, seg.normal3d, seg.depthFracMid),
          )
        }

        scratch.grooveCellPath.reset()
        scratch.grooveCellPath.moveTo(q.topLeft.x - dxTop * extLeftTop, q.topLeft.y - dyTop * extLeftTop)
        scratch.grooveCellPath.lineTo(q.topRight.x + dxTop * extRightTop, q.topRight.y + dyTop * extRightTop)
        scratch.grooveCellPath.lineTo(q.bottomRight.x + dxBot * extRightBot, q.bottomRight.y + dyBot * extRightBot)
        scratch.grooveCellPath.lineTo(q.bottomLeft.x - dxBot * extLeftBot, q.bottomLeft.y - dyBot * extLeftBot)
        scratch.grooveCellPath.close()
        native.drawPath(scratch.grooveCellPath, scratch.fillPaint)
      }
      resetGrooveOverlayPaintDefaults(scratch.fillPaint)

      // Continuous organic cloth patina along the typographic front French Groove before B1 weave
      if (clothPatina != null) {
        val firstSeg = segments.first()
        val lastSeg = segments.last()
        val bandW = (lastSeg.localXEnd - firstSeg.localXStart).coerceAtLeast(1e-2f)
        val bandFullQuad =
          BookStageQuad2D(
            topLeft = firstSeg.fullHeightQuad.topLeft,
            topRight = lastSeg.fullHeightQuad.topRight,
            bottomRight = lastSeg.fullHeightQuad.bottomRight,
            bottomLeft = firstSeg.fullHeightQuad.bottomLeft,
          )
        if (computeStageFaceHomography(
            sourceWidth = bandW,
            sourceHeight = coverH,
            quad = bandFullQuad,
            outMatrix = scratch.grooveStripMatrix,
            srcScratch = scratch.srcPoints,
            dstScratch = scratch.dstPoints,
            matrixValuesScratch = scratch.matrixValues,
            minAreaPx2 = 0.05f,
            minSourceDimPx = 0.02f,
          )
        ) {
          native.save()
          native.concat(scratch.grooveStripMatrix)
          native.translate(-firstSeg.localXStart, 0f)
          drawClothPatinaOverlay(
            native = native,
            patina = clothPatina,
            surface = ClothPatinaSurface.FRONT_GROOVE,
            coverW = coverW,
            coverH = coverH,
            spineArcW = spineArcW,
            drawLeft = firstSeg.localXStart,
            drawRight = lastSeg.localXEnd,
            intensity = clothPatinaIntensity,
            scratch = scratch,
          )
          native.restore()
        }
      }

      // Single-pass cloth weave over unified typographic groove contour (zero multi-pass seam darkening)
      StageSurfaceTextureProvider.clothWeaveShader()?.let { weave ->
        val reliefScale = clothReliefAlphaFactor(boardFace.facingRatio, flatBoardNormal, material.typographicClothFinish)
        val grooveWeaveAlpha = (material.typographicClothFinish.microTextureAlpha * reliefScale).roundToInt().coerceIn(0, 255)
        scratch.shaderPaint.shader = weave
        scratch.shaderPaint.colorFilter = null
        scratch.shaderPaint.alpha = grooveWeaveAlpha
        native.drawPath(scratch.grooveMasterPath, scratch.shaderPaint)
        scratch.shaderPaint.shader = null
        scratch.shaderPaint.alpha = 255
      }
      native.restore()
      return@drawIntoCanvas
    }

    // Pass 1 (Photo Front & Back Cover): Strictly disjoint perspective-displaced opaque slices
    // over the Pass 0b artwork undercoat (zero strip overlap, zero duplicate grain/veil double-blend).
    for (orderIdx in 0 until visCount) {
      val colIdx = scratch.grooveOrder[orderIdx]
      val seg = segments[colIdx]
      val segW = (seg.localXEnd - seg.localXStart).coerceAtLeast(1e-3f)

      val hasStripHomography =
        computeStageFaceHomography(
          sourceWidth = segW,
          sourceHeight = coverH,
          quad = seg.fullHeightQuad,
          outMatrix = scratch.grooveStripMatrix,
          srcScratch = scratch.srcPoints,
          dstScratch = scratch.dstPoints,
          matrixValuesScratch = scratch.matrixValues,
          minAreaPx2 = 0.05f,
          minSourceDimPx = 0.02f,
        )

      if (!hasStripHomography) continue

      native.save()
      native.concat(scratch.grooveStripMatrix)
      val seamPadL = if (colIdx > 0 && scratch.grooveVisibleMask[colIdx - 1]) 0.08f else 0f
      val seamPadR = if (colIdx < segments.lastIndex && scratch.grooveVisibleMask[colIdx + 1]) 0.08f else 0f
      if (isFront) {
        native.translate(-seg.localXStart, 0f)
        drawMappedCoverSlice(
          native = native,
          clipL = seg.localXStart - seamPadL,
          clipR = seg.localXEnd + seamPadR,
          applyTranslucentOverlays = false,
          useCrispRectClip = true,
        )
      } else {
        val coverX0 = coverW - seg.localXEnd
        val coverX1 = coverW - seg.localXStart
        native.translate(-coverX0, 0f)
        drawMappedCoverSlice(
          native = native,
          clipL = coverX0 - seamPadR,
          clipR = coverX1 + seamPadL,
          applyTranslucentOverlays = false,
          useCrispRectClip = true,
        )
      }
      native.restore()
    }

    // Pass 1.5: Apply woven cloth (typographic back) or editorial paper (photo back) ONCE over unified groove contour
    val backSurfaceShader =
      when {
        isFront -> null
        isTypoBack -> StageSurfaceTextureProvider.clothWeaveShader()
        else -> StageSurfaceTextureProvider.editorialPaperBackShader()
      }
    val hasBackGrainOverlay =
      backSurfaceShader != null &&
        (isTypoBack || backPrepared.compositionSpec.textureOpacity > 0.02f)
    if (hasBackGrainOverlay) {
      val firstSeg = segments.first()
      val lastSeg = segments.last()
      val bandW = (lastSeg.localXEnd - firstSeg.localXStart).coerceAtLeast(1e-2f)
      val bandFullQuad =
        BookStageQuad2D(
          topLeft = lastSeg.fullHeightQuad.topLeft,
          topRight = firstSeg.fullHeightQuad.topRight,
          bottomRight = firstSeg.fullHeightQuad.bottomRight,
          bottomLeft = lastSeg.fullHeightQuad.bottomLeft,
        )
      if (computeStageFaceHomography(
          sourceWidth = bandW,
          sourceHeight = coverH,
          quad = bandFullQuad,
          outMatrix = scratch.grooveStripMatrix,
          srcScratch = scratch.srcPoints,
          dstScratch = scratch.dstPoints,
          matrixValuesScratch = scratch.matrixValues,
          minAreaPx2 = 0.05f,
          minSourceDimPx = 0.02f,
        )
      ) {
        val coverX0 = coverW - lastSeg.localXEnd
        val backOverlayAlpha =
          if (isTypoBack) {
            typographicBackClothAlpha(
              facingRatio = boardFace.facingRatio,
              normal3d = flatBoardNormal,
              finish = material.typographicBackClothFinish,
            )
          } else {
            val backFinish = material.backPaperFinish
            (backFinish.microTextureAlpha * (0.72f + 0.28f * backPrepared.compositionSpec.textureOpacity.coerceIn(0f, 1f)))
              .roundToInt()
              .coerceIn(130, 235)
          }
        native.save()
        native.concat(scratch.grooveStripMatrix)
        native.translate(-coverX0, 0f)
        if (isTypoBack && clothPatina != null) {
          drawClothPatinaOverlay(
            native = native,
            patina = clothPatina,
            surface = ClothPatinaSurface.BACK_GROOVE,
            coverW = coverW,
            coverH = coverH,
            spineArcW = spineArcW,
            drawLeft = 0f,
            drawRight = coverW,
            originXOverride = 0f,
            intensity = clothPatinaIntensity,
            scratch = scratch,
          )
        }
        scratch.shaderPaint.shader = backSurfaceShader
        scratch.shaderPaint.colorFilter = null
        scratch.shaderPaint.alpha = backOverlayAlpha
        native.drawRect(0f, 0f, coverW, coverH, scratch.shaderPaint)
        scratch.shaderPaint.shader = null
        scratch.shaderPaint.alpha = 255
        native.restore()
      }
    }
    if (grazingShadeAlpha > 0.005f) {
      configureGrooveOverlaySolidPaint(
        scratch.fillPaint,
        Color(0xFF161310).copy(alpha = grazingShadeAlpha).toArgb(),
      )
      scratch.fillPaint.isAntiAlias = true
      native.drawPath(scratch.grooveMasterPath, scratch.fillPaint)
      resetGrooveOverlayPaintDefaults(scratch.fillPaint)
    }

    // Pass 2: C0-continuous sculptural groove shading overlay across exact shared screen quads (zero overlap double-blend, zero Mach banding)
    resetGrooveOverlayPaintDefaults(scratch.fillPaint)
    scratch.fillPaint.isAntiAlias = false
    for (orderIdx in 0 until visCount) {
      val colIdx = scratch.grooveOrder[orderIdx]
      val seg = segments[colIdx]
      val q = seg.quad

      val mixStart =
        BookStage3dLighting.frenchGrooveShadingMix(
          normal3d = seg.normalStart3d,
          flatBoardNormal = flatBoardNormal,
          depthFrac = seg.depthFracStart,
          themeTone = material.themeTone,
          isPhotoCover = isPhotoFront,
        )
      val mixEnd =
        BookStage3dLighting.frenchGrooveShadingMix(
          normal3d = seg.normalEnd3d,
          flatBoardNormal = flatBoardNormal,
          depthFrac = seg.depthFracEnd,
          themeTone = material.themeTone,
          isPhotoCover = isPhotoFront,
        )

      val overlayStart =
        BookStage3dLighting.frenchGrooveOverlayColor(
          normal3d = seg.normalStart3d,
          flatBoardNormal = flatBoardNormal,
          depthFrac = seg.depthFracStart,
          themeTone = material.themeTone,
          isPhotoCover = isPhotoFront,
        )
      val overlayEnd =
        BookStage3dLighting.frenchGrooveOverlayColor(
          normal3d = seg.normalEnd3d,
          flatBoardNormal = flatBoardNormal,
          depthFrac = seg.depthFracEnd,
          themeTone = material.themeTone,
          isPhotoCover = isPhotoFront,
        )
      if (overlayStart.alpha <= 0.002f && overlayEnd.alpha <= 0.002f) continue

      // On Front (-Z), q.topLeft/bottomLeft are uStart (0) and q.topRight/bottomRight are uEnd (1).
      // On Back (+Z), CW screen winding places uEnd (1) on left edges and uStart (0) on right edges.
      val leftArgb = if (isFront) overlayStart.toArgb() else overlayEnd.toArgb()
      val rightArgb = if (isFront) overlayEnd.toArgb() else overlayStart.toArgb()
      val mixLeft = if (isFront) mixStart else mixEnd
      val mixRight = if (isFront) mixEnd else mixStart

      val midLx = (q.topLeft.x + q.bottomLeft.x) * 0.5f
      val midLy = (q.topLeft.y + q.bottomLeft.y) * 0.5f
      val midRx = (q.topRight.x + q.bottomRight.x) * 0.5f
      val midRy = (q.topRight.y + q.bottomRight.y) * 0.5f
      val gradSpanSq = (midRx - midLx) * (midRx - midLx) + (midRy - midLy) * (midRy - midLy)

      if (gradSpanSq > 0.04f && leftArgb != rightArgb) {
        val shader =
          if ((mixLeft > 0f && mixRight < 0f) || (mixLeft < 0f && mixRight > 0f)) {
            val zeroStop = (abs(mixLeft) / (abs(mixLeft) + abs(mixRight)).coerceAtLeast(1e-5f)).coerceIn(0.02f, 0.98f)
            val cols = scratch.grooveOverlayStopColors
            val pos = scratch.grooveOverlayStopPositions
            cols[0] = leftArgb
            cols[1] = android.graphics.Color.TRANSPARENT
            cols[2] = rightArgb
            pos[0] = 0f
            pos[1] = zeroStop
            pos[2] = 1f
            AndroidLinearGradient(midLx, midLy, midRx, midRy, cols, pos, AndroidShader.TileMode.CLAMP)
          } else {
            AndroidLinearGradient(midLx, midLy, midRx, midRy, leftArgb, rightArgb, AndroidShader.TileMode.CLAMP)
          }
        configureGrooveOverlayShaderPaint(scratch.fillPaint, shader)
      } else {
        val midColor =
          BookStage3dLighting.frenchGrooveOverlayColor(
            normal3d = seg.normal3d,
            flatBoardNormal = flatBoardNormal,
            depthFrac = seg.depthFracMid,
            themeTone = material.themeTone,
            isPhotoCover = isPhotoFront,
          )
        configureGrooveOverlaySolidPaint(scratch.fillPaint, midColor.toArgb())
      }

      scratch.grooveCellPath.reset()
      scratch.grooveCellPath.moveTo(q.topLeft.x, q.topLeft.y)
      scratch.grooveCellPath.lineTo(q.topRight.x, q.topRight.y)
      scratch.grooveCellPath.lineTo(q.bottomRight.x, q.bottomRight.y)
      scratch.grooveCellPath.lineTo(q.bottomLeft.x, q.bottomLeft.y)
      scratch.grooveCellPath.close()
      native.drawPath(scratch.grooveCellPath, scratch.fillPaint)
    }
    resetGrooveOverlayPaintDefaults(scratch.fillPaint)

    native.restore()
  }
}

private fun clothReliefAlphaFactor(
  facingRatio: Float,
  normal3d: StageVec3,
  finish: BookStageSurfaceFinish,
): Float {
  val grazingWeight = (1f - ((facingRatio - 0.18f) / 0.62f).coerceIn(0f, 1f))
  val lightFactor = BookStage3dLighting.directionalLuminance(normal3d).coerceIn(0.25f, 1f)
  return (FRONTAL_CLOTH_RELIEF_ALPHA_FACTOR + grazingWeight * finish.grazingReliefGain * (0.45f + 0.55f * lightFactor)).coerceIn(0.80f, 1.26f)
}

private fun typographicBackClothAlpha(
  facingRatio: Float,
  normal3d: StageVec3,
  finish: BookStageSurfaceFinish,
): Int = (finish.microTextureAlpha * clothReliefAlphaFactor(facingRatio, normal3d, finish)).roundToInt().coerceIn(0, 255)

private fun populateCachedSurfaceSheenShader(
  specularColor: Color,
  finishKind: Int,
  scratch: StageDrawScratch,
): AndroidLinearGradient {
  val baseRgb = specularColor.toArgb() and 0x00FFFFFF
  if (scratch.cachedSheenRgb != baseRgb) {
    scratch.clothSheenShader = null
    scratch.matteSheenShader = null
    scratch.paperSheenShader = null
    scratch.cachedSheenRgb = baseRgb
  }
  val cached =
    when (finishKind) {
      0 -> scratch.clothSheenShader
      1 -> scratch.matteSheenShader
      else -> scratch.paperSheenShader
    }
  if (cached != null) return cached

  val positions =
    when (finishKind) {
      0 -> scratch.clothSheenStopPositions
      1 -> scratch.matteSheenStopPositions
      else -> scratch.paperSheenStopPositions
    }
  val curves =
    when (finishKind) {
      0 -> scratch.clothSheenAlphaCurves
      1 -> scratch.matteSheenAlphaCurves
      else -> scratch.paperSheenAlphaCurves
    }
  val colors = scratch.surfaceSheenStopColors
  for (i in colors.indices) {
    val a = (curves[i] * 255f).roundToInt().coerceIn(0, 255)
    colors[i] = (a shl 24) or baseRgb
  }
  val created = AndroidLinearGradient(0f, 0f, 1f, 1f, colors, positions, AndroidShader.TileMode.CLAMP)
  when (finishKind) {
    0 -> scratch.clothSheenShader = created
    1 -> scratch.matteSheenShader = created
    else -> scratch.paperSheenShader = created
  }
  return created
}

private fun drawCachedSurfaceSheen(
  native: android.graphics.Canvas,
  coverW: Float,
  coverH: Float,
  specularColor: Color,
  sheenAlpha: Float,
  finishKind: Int,
  scratch: StageDrawScratch,
) {
  if (sheenAlpha <= 0.002f) return
  val alphaInt = (sheenAlpha.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
  if (alphaInt <= 0) return
  val shader = populateCachedSurfaceSheenShader(specularColor, finishKind, scratch)
  scratch.surfaceSheenMatrix.reset()
  scratch.surfaceSheenMatrix.setScale(coverW.coerceAtLeast(1f), (coverH * 0.78f).coerceAtLeast(1f))
  shader.setLocalMatrix(scratch.surfaceSheenMatrix)
  scratch.shaderPaint.shader = shader
  scratch.shaderPaint.colorFilter = null
  scratch.shaderPaint.alpha = alphaInt
  native.drawRect(0f, 0f, coverW, coverH, scratch.shaderPaint)
  shader.setLocalMatrix(null)
  scratch.shaderPaint.shader = null
  scratch.shaderPaint.alpha = 255
}

private fun drawClothPatinaOverlay(
  native: android.graphics.Canvas,
  patina: CachedClothPatinaResource,
  surface: ClothPatinaSurface,
  coverW: Float,
  coverH: Float,
  spineArcW: Float,
  drawLeft: Float,
  drawRight: Float,
  intensity: Float,
  scratch: StageDrawScratch,
  originXOverride: Float? = null,
) {
  val safeIntensity = sanitizeClothPatinaIntensity(intensity)
  if (safeIntensity <= 0.001f) return
  val rawMapping =
    BookStage3dClothPatina.resolveSurfaceMapping(
      surface = surface,
      coverWidthPx = coverW,
      coverHeightPx = coverH,
      spineArcWidthPx = spineArcW,
      grooveWidthPx = 0f,
    )
  val mapping =
    if (originXOverride != null) rawMapping.copy(originX = originXOverride) else rawMapping
  val baseScale = safeIntensity.coerceAtMost(1f)
  val alphaInt = (mapping.intensityMultiplier * baseScale * 255f).roundToInt().coerceIn(0, 255)
  if (alphaInt <= 0) return

  mapping.populateShaderMatrix(
    tileSizePx = patina.bitmap.width.toFloat(),
    outMatrix = scratch.patinaMatrix,
  )
  patina.shader.setLocalMatrix(scratch.patinaMatrix)
  scratch.shaderPaint.shader = patina.shader
  scratch.shaderPaint.colorFilter = null
  scratch.shaderPaint.alpha = alphaInt
  native.drawRect(drawLeft, 0f, drawRight, coverH, scratch.shaderPaint)
  if (safeIntensity > 1.001f) {
    // Soft-capped secondary SRC_OVER pass amplifies patina up to 200% without bitmap churn or muddy blowout
    val boostFactor = (safeIntensity - 1f).coerceIn(0f, 1f) * 0.72f
    val boostAlpha = (mapping.intensityMultiplier * boostFactor * 255f).roundToInt().coerceIn(0, 255)
    if (boostAlpha > 0) {
      scratch.shaderPaint.alpha = boostAlpha
      native.drawRect(drawLeft, 0f, drawRight, coverH, scratch.shaderPaint)
    }
  }
  scratch.shaderPaint.shader = null
  scratch.shaderPaint.alpha = 255
  patina.shader.setLocalMatrix(null)
}

private fun drawSpineClothPatina(
  native: android.graphics.Canvas,
  patina: CachedClothPatinaResource,
  coverW: Float,
  coverH: Float,
  spineRadiusPx: Float,
  spineArcW: Float,
  bodySegs: List<BookStageSpineSegment>,
  cols: Int,
  bodyRow: Int,
  cornerSteps: Int,
  visiblePartCount: Int,
  intensity: Float,
  scratch: StageDrawScratch,
) {
  val safeIntensity = sanitizeClothPatinaIntensity(intensity)
  if (safeIntensity <= 0.001f || visiblePartCount <= 0 || cols <= 0) return
  val mapping =
    BookStage3dClothPatina.resolveSurfaceMapping(
      surface = ClothPatinaSurface.SPINE,
      coverWidthPx = coverW,
      coverHeightPx = coverH,
      spineArcWidthPx = spineArcW,
      grooveWidthPx = 0f,
    )
  val baseScale = safeIntensity.coerceAtMost(1f)
  val alphaInt = (mapping.intensityMultiplier * baseScale * 255f).roundToInt().coerceIn(0, 255)
  if (alphaInt <= 0) return

  val safeTile = patina.bitmap.width.coerceAtLeast(1).toFloat()
  val scaleX = max(mapping.totalBindingWidth / safeTile, 0.25f)
  val scaleY = max(mapping.totalBindingHeight / safeTile, 0.25f)
  val invScaleX = 1f / scaleX
  val invScaleY = 1f / scaleY
  val halfPi = (PI * 0.5).toFloat()
  val safeR = spineRadiusPx.coerceIn(0f, coverH * 0.49f)
  val stepsF = cornerSteps.coerceAtLeast(1).toFloat()
  val verts = scratch.spinePatinaVerts
  val texs = scratch.spinePatinaTexs
  val pool = scratch.spinePartsPool

  var floatIdx = 0
  val maxFloats = verts.size - 12
  for (i in 0 until visiblePartCount) {
    if (floatIdx > maxFloats) break
    val part = pool[i]
    val col = part.gridCol
    if (col !in 0 until cols || col >= bodySegs.size) continue
    val row = part.gridRow
    val bodySeg = bodySegs[col]
    val u0 = (mapping.originX + bodySeg.arcStart * spineArcW) * invScaleX
    val u1 = (mapping.originX + bodySeg.arcEnd * spineArcW) * invScaleX

    val yTop: Float
    val yBot: Float
    when {
      row == bodyRow -> {
        yTop = safeR
        yBot = coverH - safeR
      }
      row < bodyRow -> {
        val k = (cornerSteps - 1) - row
        val a0 = (k.toFloat() / stepsF) * halfPi
        val a1 = ((k + 1).toFloat() / stepsF) * halfPi
        yTop = safeR * (1f - sin(a1))
        yBot = safeR * (1f - sin(a0))
      }
      else -> {
        val k = row - (cornerSteps + 1)
        val a0 = (k.toFloat() / stepsF) * halfPi
        val a1 = ((k + 1).toFloat() / stepsF) * halfPi
        yTop = coverH - safeR + safeR * sin(a0)
        yBot = coverH - safeR + safeR * sin(a1)
      }
    }
    val v0 = yTop * invScaleY
    val v1 = yBot * invScaleY
    val q = part.quad

    // Triangle 1: TL -> TR -> BR
    verts[floatIdx] = q.topLeft.x
    verts[floatIdx + 1] = q.topLeft.y
    texs[floatIdx] = u0
    texs[floatIdx + 1] = v0

    verts[floatIdx + 2] = q.topRight.x
    verts[floatIdx + 3] = q.topRight.y
    texs[floatIdx + 2] = u1
    texs[floatIdx + 3] = v0

    verts[floatIdx + 4] = q.bottomRight.x
    verts[floatIdx + 5] = q.bottomRight.y
    texs[floatIdx + 4] = u1
    texs[floatIdx + 5] = v1

    // Triangle 2: TL -> BR -> BL
    verts[floatIdx + 6] = q.topLeft.x
    verts[floatIdx + 7] = q.topLeft.y
    texs[floatIdx + 6] = u0
    texs[floatIdx + 7] = v0

    verts[floatIdx + 8] = q.bottomRight.x
    verts[floatIdx + 9] = q.bottomRight.y
    texs[floatIdx + 8] = u1
    texs[floatIdx + 9] = v1

    verts[floatIdx + 10] = q.bottomLeft.x
    verts[floatIdx + 11] = q.bottomLeft.y
    texs[floatIdx + 10] = u0
    texs[floatIdx + 11] = v1

    floatIdx += 12
  }

  if (floatIdx < 6) return
  patina.shader.setLocalMatrix(null)
  scratch.shaderPaint.shader = patina.shader
  scratch.shaderPaint.colorFilter = null
  scratch.shaderPaint.alpha = alphaInt
  native.drawVertices(
    android.graphics.Canvas.VertexMode.TRIANGLES,
    floatIdx,
    verts,
    0,
    texs,
    0,
    null,
    0,
    null,
    0,
    0,
    scratch.shaderPaint,
  )
  if (safeIntensity > 1.001f) {
    val boostFactor = (safeIntensity - 1f).coerceIn(0f, 1f) * 0.72f
    val boostAlpha = (mapping.intensityMultiplier * boostFactor * 255f).roundToInt().coerceIn(0, 255)
    if (boostAlpha > 0) {
      scratch.shaderPaint.alpha = boostAlpha
      native.drawVertices(
        android.graphics.Canvas.VertexMode.TRIANGLES,
        floatIdx,
        verts,
        0,
        texs,
        0,
        null,
        0,
        null,
        0,
        0,
        scratch.shaderPaint,
      )
    }
  }
  scratch.shaderPaint.shader = null
  scratch.shaderPaint.alpha = 255
}

private fun DrawScope.renderFrontCoverFace(
  face: BookStage3dFace,
  coverW: Float,
  coverH: Float,
  spineRadiusPx: Float,
  foreRadiusPx: Float,
  grooveClipWidthPx: Float,
  spineArcW: Float,
  loadedDrawable: Drawable?,
  isPhotoLoading: Boolean,
  loadingBackdropColor: Color,
  contentScale: ContentScale,
  coverPaletteEntry: com.example.core.designsystem.DipeCoverPaletteEntry,
  material: BookStageMaterialPalette,
  pageEdgeLight: Color,
  pageEdgeShadow: Color,
  frontLayouts: StageTypographicFrontLayouts?,
  clothPatina: CachedClothPatinaResource?,
  clothPatinaIntensity: Float,
  scratch: StageDrawScratch,
) {

  val area = face.quad.signedScreenArea()
  if (!computeStageFaceHomography(
      sourceWidth = coverW,
      sourceHeight = coverH,
      quad = face.quad,
      outMatrix = scratch.homographyMatrix,
      srcScratch = scratch.srcPoints,
      dstScratch = scratch.dstPoints,
      matrixValuesScratch = scratch.matrixValues,
      minAreaPx2 = STAGE_MIN_HOMOGRAPHY_AREA_PX2,
    )
  ) {
    if (area > 0.25f && area <= GRAZING_SOLID_FALLBACK_MAX_AREA_PX2) {
      fillScreenQuad(
        face.quad.topLeft,
        face.quad.topRight,
        face.quad.bottomRight,
        face.quad.bottomLeft,
        material.frontBevelFallbackColor,
        scratch.quadPath,
      )
    }
    return
  }

  populateStageCoverRoundedPath(
    widthPx = coverW,
    heightPx = coverH,
    spineRadiusPx = spineRadiusPx,
    foreRadiusPx = foreRadiusPx,
    mirrorHorizontally = false,
    outPath = scratch.frontRoundedPath,
    outRect = scratch.tempRectF,
    radiiScratch = scratch.cornerRadiiScratch,
  )

  val grazingShadeAlpha =
    BookStage3dLighting.coverGrazingShadeAlpha(
      facingRatio = face.facingRatio,
      normal3d = face.normal3d,
      isFrontCover = true,
    )
  val sheenAlpha =
    BookStage3dLighting.satinSheenAlpha(
      normal3d = face.normal3d,
      facingRatio = face.facingRatio,
      themeTone = material.themeTone,
    )

  val screenW =
    kotlin.math.hypot(face.quad.topRight.x - face.quad.topLeft.x, face.quad.topRight.y - face.quad.topLeft.y)
      .coerceAtLeast(1f)
  val seamOverlapLocal = (coverW * (0.10f / screenW)).coerceIn(0.04f, 0.35f)
  val clipStartX =
    if (grooveClipWidthPx > 0.5f) (grooveClipWidthPx - seamOverlapLocal).coerceIn(0f, coverW - 1f) else 0f

  drawIntoCanvas { canvas ->
    val native = canvas.nativeCanvas
    native.save()
    native.concat(scratch.homographyMatrix)
    native.clipPath(scratch.frontRoundedPath)
    if (clipStartX > 0.25f) {
      scratch.localRectClipPath.reset()
      scratch.pageClipRectF.set(clipStartX, 0f, coverW, coverH)
      scratch.localRectClipPath.addRect(scratch.pageClipRectF, AndroidPath.Direction.CW)
      native.clipPath(scratch.localRectClipPath)
    }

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
            outSrcRect = scratch.srcCropRect,
            outDstRect = scratch.dstDrawRect,
          )
          native.drawBitmap(bmp, scratch.srcCropRect, scratch.dstDrawRect, scratch.bitmapPaint)
        } else {
          if (contentScale == ContentScale.Fit) {
            drawRect(color = loadingBackdropColor, size = Size(coverW, coverH))
          }
          scratch.prevDrawableBounds.set(loadedDrawable.bounds)
          val scaleX = coverW / max(1, loadedDrawable.intrinsicWidth).toFloat()
          val scaleY = coverH / max(1, loadedDrawable.intrinsicHeight).toFloat()
          val fitScale = if (contentScale == ContentScale.Fit) min(scaleX, scaleY) else max(scaleX, scaleY)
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
          loadedDrawable.bounds = scratch.prevDrawableBounds
        }
        // Subtle isotropic matte coating micro-variation (strictly zero cloth weave, zero contrast loss)
        StageSurfaceTextureProvider.mattePhotoMicroShader()?.let { matteShader ->
          scratch.shaderPaint.shader = matteShader
          scratch.shaderPaint.colorFilter = null
          scratch.shaderPaint.alpha = material.photoMatteFinish.microTextureAlpha
          native.drawRect(0f, 0f, coverW, coverH, scratch.shaderPaint)
          scratch.shaderPaint.shader = null
          scratch.shaderPaint.alpha = 255
        }
      }

      isPhotoLoading -> {
        drawRect(color = loadingBackdropColor, size = Size(coverW, coverH))
      }

      frontLayouts != null -> {
        val clothFinish = material.typographicClothFinish
        val reliefScale = clothReliefAlphaFactor(face.facingRatio, face.normal3d, clothFinish)
        val clothAlpha = (clothFinish.microTextureAlpha * reliefScale).roundToInt().coerceIn(0, 255)
        // 1. Base bookcloth field + organic patina + woven linen texture + subtle grazing-light scatter BEFORE typography
        drawRect(color = coverPaletteEntry.clothColor, size = Size(coverW, coverH))
        if (clothPatina != null) {
          drawClothPatinaOverlay(
            native = native,
            patina = clothPatina,
            surface = ClothPatinaSurface.FRONT_COVER,
            coverW = coverW,
            coverH = coverH,
            spineArcW = spineArcW,
            drawLeft = 0f,
            drawRight = coverW,
            intensity = clothPatinaIntensity,
            scratch = scratch,
          )
        }
        StageSurfaceTextureProvider.clothWeaveShader()?.let { weave ->
          scratch.shaderPaint.shader = weave
          scratch.shaderPaint.colorFilter = null
          scratch.shaderPaint.alpha = clothAlpha
          native.drawRect(0f, 0f, coverW, coverH, scratch.shaderPaint)
          scratch.shaderPaint.shader = null
          scratch.shaderPaint.alpha = 255
        }
        val grazingWeight = (1f - ((face.facingRatio - 0.18f) / 0.62f).coerceIn(0f, 1f))
        val lightFactor = BookStage3dLighting.directionalLuminance(face.normal3d).coerceIn(0.25f, 1f)
        val grazingLift = (clothFinish.grazingWeaveLiftAlpha / 255f) * grazingWeight * lightFactor * 0.30f
        val clothSheen = (sheenAlpha * clothFinish.sheenScale + grazingLift).coerceIn(0f, 0.030f)
        drawCachedSurfaceSheen(
          native = native,
          coverW = coverW,
          coverH = coverH,
          specularColor = material.satinSpecularColor,
          sheenAlpha = clothSheen,
          finishKind = 0,
          scratch = scratch,
        )
    // 2. Crisp stamped/printed editorial typography and frame strictly above the woven cloth
        drawStageTypographicFrontContent(
          coverW = coverW,
          coverH = coverH,
          palette = coverPaletteEntry,
          layouts = frontLayouts,
        )
      }
    }

    // Subtle hinge crease shadow only on steep edges/lighting without dimming photo center
    if (grazingShadeAlpha > 0.005f) {
      drawRect(color = Color(0xFF161310).copy(alpha = grazingShadeAlpha), size = Size(coverW, coverH))
    }
    if (loadedDrawable != null) {
      val matteSheen = (sheenAlpha * material.photoMatteFinish.sheenScale).coerceIn(0f, 0.026f)
      drawCachedSurfaceSheen(
        native = native,
        coverW = coverW,
        coverH = coverH,
        specularColor = material.satinSpecularColor,
        sheenAlpha = matteSheen,
        finishKind = 1,
        scratch = scratch,
      )
    }

    val fadeStartX = if (grooveClipWidthPx > 0.5f) grooveClipWidthPx else 0f
    val fadeEndX =
      (fadeStartX + max(spineRadiusPx * 1.15f, 8.dp.toPx())).coerceAtMost(coverW * 0.32f)
    val rimStrokeArgb = material.boardRimOuterColor.copy(alpha = 0.36f).toArgb()
    scratch.hingeStrokeColors[0] = android.graphics.Color.TRANSPARENT
    scratch.hingeStrokeColors[1] = android.graphics.Color.TRANSPARENT
    scratch.hingeStrokeColors[2] = rimStrokeArgb
    scratch.hingeStrokeColors[3] = rimStrokeArgb
    scratch.strokePaint.strokeWidth = 0.75.dp.toPx()
    scratch.strokePaint.shader =
      AndroidLinearGradient(
        fadeStartX,
        0f,
        fadeEndX,
        0f,
        scratch.hingeStrokeColors,
        scratch.hingeStrokePositions,
        AndroidShader.TileMode.CLAMP,
      )
    native.drawPath(scratch.frontRoundedPath, scratch.strokePaint)

    if (material.rimHighlightAlpha > 0f) {
      val catchAlpha =
        (material.rimHighlightAlpha * (0.45f + 0.55f * BookStage3dLighting.directionalLuminance(face.normal3d)))
          .coerceIn(0f, 0.24f)
      val catchArgb = material.rimHighlightColor.copy(alpha = catchAlpha).toArgb()
      scratch.hingeStrokeColors[2] = catchArgb
      scratch.hingeStrokeColors[3] = catchArgb
      scratch.strokePaint.strokeWidth = 0.85.dp.toPx()
      scratch.strokePaint.shader =
        AndroidLinearGradient(
          fadeStartX,
          0f,
          fadeEndX,
          0f,
          scratch.hingeStrokeColors,
          scratch.hingeStrokePositions,
          AndroidShader.TileMode.CLAMP,
        )
      native.drawPath(scratch.frontRoundedPath, scratch.strokePaint)
    }
    scratch.strokePaint.shader = null

    native.restore()
  }
}

private fun DrawScope.renderBackCoverFace(
  face: BookStage3dFace,
  coverW: Float,
  coverH: Float,
  spineRadiusPx: Float,
  foreRadiusPx: Float,
  grooveClipWidthPx: Float,
  spineArcW: Float,
  material: BookStageMaterialPalette,
  backPrepared: StageBackCoverPreparedData,
  isTypographicBook: Boolean,
  clothPatina: CachedClothPatinaResource?,
  clothPatinaIntensity: Float,
  scratch: StageDrawScratch,
) {

  val area = face.quad.signedScreenArea()
  val palette = material.backRenderPalette
  if (!computeStageFaceHomography(
      sourceWidth = coverW,
      sourceHeight = coverH,
      quad = face.quad,
      outMatrix = scratch.homographyMatrix,
      srcScratch = scratch.srcPoints,
      dstScratch = scratch.dstPoints,
      matrixValuesScratch = scratch.matrixValues,
      minAreaPx2 = STAGE_MIN_HOMOGRAPHY_AREA_PX2,
    )
  ) {
    if (area > 0.25f && area <= GRAZING_SOLID_FALLBACK_MAX_AREA_PX2) {
      fillScreenQuad(
        face.quad.topLeft,
        face.quad.topRight,
        face.quad.bottomRight,
        face.quad.bottomLeft,
        palette.midFieldColor,
        scratch.quadPath,
      )
    }
    return
  }

  populateStageCoverRoundedPath(
    widthPx = coverW,
    heightPx = coverH,
    spineRadiusPx = spineRadiusPx,
    foreRadiusPx = foreRadiusPx,
    mirrorHorizontally = true,
    outPath = scratch.backRoundedPath,
    outRect = scratch.tempRectF,
    radiiScratch = scratch.cornerRadiiScratch,
  )

  val grazingShadeAlpha =
    BookStage3dLighting.coverGrazingShadeAlpha(
      facingRatio = face.facingRatio,
      normal3d = face.normal3d,
      isFrontCover = false,
    )
  val sheenAlpha =
    BookStage3dLighting.satinSheenAlpha(
      normal3d = face.normal3d,
      facingRatio = face.facingRatio,
      themeTone = material.themeTone,
    )

  val screenW =
    kotlin.math.hypot(face.quad.topRight.x - face.quad.topLeft.x, face.quad.topRight.y - face.quad.topLeft.y)
      .coerceAtLeast(1f)
  val seamOverlapLocal = (coverW * (0.10f / screenW)).coerceIn(0.04f, 0.35f)
  val clipEndX =
    if (grooveClipWidthPx > 0.5f) (coverW - grooveClipWidthPx + seamOverlapLocal).coerceIn(1f, coverW) else coverW

  drawIntoCanvas { canvas ->
    val native = canvas.nativeCanvas
    native.save()
    native.concat(scratch.homographyMatrix)
    native.clipPath(scratch.backRoundedPath)
    if (clipEndX < coverW - 0.25f) {
      scratch.localRectClipPath.reset()
      scratch.pageClipRectF.set(0f, 0f, clipEndX, coverH)
      scratch.localRectClipPath.addRect(scratch.pageClipRectF, AndroidPath.Direction.CW)
      native.clipPath(scratch.localRectClipPath)
    }

    // 1. Base editorial background field
    drawRect(brush = backPrepared.baseBrush, size = Size(coverW, coverH))

    // 2. Existing BookBackDesignRenderer geometry (reused 1:1 from BookBackCoverSurface!)
    with(BookBackDesignRenderer) {
      renderPreparedGeometry(
        g = backPrepared.preparedGeometry,
        spec = backPrepared.compositionSpec,
        palette = palette,
        strokeStyle = Stroke(width = 0.75.dp.toPx()),
        thinStrokeStyle = Stroke(width = 0.55.dp.toPx()),
      )
    }

    // 3. Upper contrast cushion & continuous woven cloth (typographic) or fine cotton paper (photo back)
    backPrepared.upperCushionBrush?.let {
      drawRect(brush = it, size = Size(coverW, coverH))
    }
    if (isTypographicBook) {
      if (clothPatina != null) {
        drawClothPatinaOverlay(
          native = native,
          patina = clothPatina,
          surface = ClothPatinaSurface.BACK_COVER,
          coverW = coverW,
          coverH = coverH,
          spineArcW = spineArcW,
          drawLeft = 0f,
          drawRight = coverW,
          originXOverride = null,
          intensity = clothPatinaIntensity,
          scratch = scratch,
        )
      }
      StageSurfaceTextureProvider.clothWeaveShader()?.let { weave ->
        val backClothAlpha =
          typographicBackClothAlpha(
            facingRatio = face.facingRatio,
            normal3d = face.normal3d,
            finish = material.typographicBackClothFinish,
          )
        scratch.shaderPaint.shader = weave
        scratch.shaderPaint.colorFilter = null
        scratch.shaderPaint.alpha = backClothAlpha
        native.drawRect(0f, 0f, coverW, coverH, scratch.shaderPaint)
        scratch.shaderPaint.shader = null
        scratch.shaderPaint.alpha = 255
      }
    } else if (backPrepared.compositionSpec.textureOpacity > 0.02f) {
      StageSurfaceTextureProvider.editorialPaperBackShader()?.let { paperShader ->
        val backFinish = material.backPaperFinish
        val paperAlpha =
          (backFinish.microTextureAlpha * (0.72f + 0.28f * backPrepared.compositionSpec.textureOpacity.coerceIn(0f, 1f)))
            .roundToInt()
            .coerceIn(130, 235)
        scratch.shaderPaint.shader = paperShader
        scratch.shaderPaint.colorFilter = null
        scratch.shaderPaint.alpha = paperAlpha
        native.drawRect(0f, 0f, coverW, coverH, scratch.shaderPaint)
        scratch.shaderPaint.shader = null
        scratch.shaderPaint.alpha = 255
      }
    }

    // 4. Right-edge physical hinge transition handled by 3D Back French Groove (no flat 2D crease line)

    // 5. Colophon metadata typography matching BookBackCoverSurface
    var cursorY = 11.dp.toPx()
    val startX = 10.dp.toPx()
    if (backPrepared.showDecorativeHeader) {
      var ruleX = startX
      if (backPrepared.isDecorativeBadge) {
        val dotR = 2.dp.toPx()
        drawCircle(
          color = palette.accentColor,
          radius = dotR,
          center = Offset(startX + dotR, cursorY + dotR),
        )
        ruleX += dotR * 2f + 4.dp.toPx()
      }
      drawRoundRect(
        color = palette.textRuleColor,
        topLeft = Offset(ruleX, cursorY + 1.dp.toPx()),
        size = Size(backPrepared.ruleWidthPx, 1.dp.toPx()),
        cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
      )
      cursorY += 7.dp.toPx()
    }

    backPrepared.primaryLabelLayout?.let { label ->
      drawText(
        textLayoutResult = label,
        color = palette.textPrimaryColor,
        topLeft = Offset(startX, cursorY),
      )
      cursorY += label.size.height + 4.dp.toPx()
    }
    backPrepared.yearLayout?.let { yr ->
      val yrColor = if (backPrepared.primaryLabelLayout != null) palette.textSecondaryColor else palette.textPrimaryColor
      drawText(
        textLayoutResult = yr,
        color = yrColor,
        topLeft = Offset(startX, cursorY),
      )
      cursorY += yr.size.height + 2.5.dp.toPx()
    }
    backPrepared.pagesLayout?.let { pg ->
      val pgColor =
        if (backPrepared.primaryLabelLayout != null) {
          palette.textSecondaryColor.copy(alpha = palette.textSecondaryColor.alpha * 0.88f)
        } else if (backPrepared.yearLayout != null) {
          palette.textSecondaryColor
        } else {
          palette.textPrimaryColor
        }
      drawText(
        textLayoutResult = pg,
        color = pgColor,
        topLeft = Offset(startX, cursorY),
      )
    }

    // 6. Lighting response & hairline border (discreet cloth grazing sheen for typographic, uncoated paper for photo)
    if (grazingShadeAlpha > 0.005f) {
      drawRect(color = Color(0xFF161310).copy(alpha = grazingShadeAlpha), size = Size(coverW, coverH))
    }
    if (isTypographicBook) {
      val clothFinish = material.typographicBackClothFinish
      val grazingWeight = (1f - ((face.facingRatio - 0.18f) / 0.62f).coerceIn(0f, 1f))
      val lightFactor = BookStage3dLighting.directionalLuminance(face.normal3d).coerceIn(0.25f, 1f)
      val grazingLift = (clothFinish.grazingWeaveLiftAlpha / 255f) * grazingWeight * lightFactor * 0.30f
      val backClothSheen = (sheenAlpha * clothFinish.sheenScale + grazingLift).coerceIn(0f, 0.024f)
      drawCachedSurfaceSheen(
        native = native,
        coverW = coverW,
        coverH = coverH,
        specularColor = material.satinSpecularColor,
        sheenAlpha = backClothSheen,
        finishKind = 0,
        scratch = scratch,
      )
    } else {
      val paperSheen = (sheenAlpha * material.backPaperFinish.sheenScale).coerceIn(0f, 0.013f)
      drawCachedSurfaceSheen(
        native = native,
        coverW = coverW,
        coverH = coverH,
        specularColor = material.satinSpecularColor,
        sheenAlpha = paperSheen,
        finishKind = 2,
        scratch = scratch,
      )
    }

    val backFadeStartX = if (grooveClipWidthPx > 0.5f) coverW - grooveClipWidthPx else coverW
    val backFadeSpan = max(spineRadiusPx * 1.15f, 8.dp.toPx()).coerceAtMost(coverW * 0.28f)
    val backFadeEndX = (backFadeStartX - backFadeSpan).coerceAtLeast(coverW * 0.68f)
    val backBorderArgb = palette.borderColor.toArgb()
    scratch.hingeStrokeColors[0] = android.graphics.Color.TRANSPARENT
    scratch.hingeStrokeColors[1] = android.graphics.Color.TRANSPARENT
    scratch.hingeStrokeColors[2] = backBorderArgb
    scratch.hingeStrokeColors[3] = backBorderArgb
    scratch.strokePaint.strokeWidth = 0.65.dp.toPx()
    scratch.strokePaint.shader =
      AndroidLinearGradient(
        backFadeStartX,
        0f,
        backFadeEndX,
        0f,
        scratch.hingeStrokeColors,
        scratch.hingeStrokePositions,
        AndroidShader.TileMode.CLAMP,
      )
    native.drawPath(scratch.backRoundedPath, scratch.strokePaint)

    if (material.rimHighlightAlpha > 0f) {
      val catchAlpha =
        (material.rimHighlightAlpha * (0.40f + 0.50f * BookStage3dLighting.directionalLuminance(face.normal3d)))
          .coerceIn(0f, 0.22f)
      val catchArgb = material.rimHighlightColor.copy(alpha = catchAlpha).toArgb()
      scratch.hingeStrokeColors[2] = catchArgb
      scratch.hingeStrokeColors[3] = catchArgb
      scratch.strokePaint.strokeWidth = 0.85.dp.toPx()
      scratch.strokePaint.shader =
        AndroidLinearGradient(
          backFadeStartX,
          0f,
          backFadeEndX,
          0f,
          scratch.hingeStrokeColors,
          scratch.hingeStrokePositions,
          AndroidShader.TileMode.CLAMP,
        )
      native.drawPath(scratch.backRoundedPath, scratch.strokePaint)
    }
    scratch.strokePaint.shader = null

    native.restore()
  }
}

private fun DrawScope.drawStageTypographicFrontContent(
  coverW: Float,
  coverH: Float,
  palette: com.example.core.designsystem.DipeCoverPaletteEntry,
  layouts: StageTypographicFrontLayouts,
) {
  // Marco 3.1: the front artwork is the canonical typographic cover, the
  // exact same definition the 2D Biblioteca cover draws. The board
  // renderer already laid cloth ground/patina/weave/lighting underneath,
  // so only frame/title/rule/author are drawn here. No second composition.
  val spec = layouts.canonicalSpec ?: return
  val canonicalLayouts = layouts.canonicalLayouts ?: return
  drawCanonicalTypographicCover(
    spec = spec.copy(coverWidthPx = coverW, coverHeightPx = coverH, palette = palette),
    layouts = canonicalLayouts,
    drawGround = false,
  )
}

private fun DrawScope.fillScreenQuad(
  p0: Offset,
  p1: Offset,
  p2: Offset,
  p3: Offset,
  color: Color,
  scratchPath: Path,
) {
  scratchPath.reset()
  scratchPath.moveTo(p0.x, p0.y)
  scratchPath.lineTo(p1.x, p1.y)
  scratchPath.lineTo(p2.x, p2.y)
  scratchPath.lineTo(p3.x, p3.y)
  scratchPath.close()
  drawPath(path = scratchPath, color = color)
}

internal fun DrawScope.renderStageGeometryWireframeOverlay(
  projection: BookStage3dProjection,
  scratch: StageDrawScratch,
) {
  val strokeThin = 0.85.dp.toPx()
  val strokeAccent = 1.15.dp.toPx()
  val faceWireColor = Color(0xFF4ADE80).copy(alpha = 0.72f)
  val pageCornerWireColor = Color(0xFFA78BFA).copy(alpha = 0.78f)
  val spineWireColor = Color(0xFF22D3EE).copy(alpha = 0.85f)
  val endCapWireColor = Color(0xFFF59E0B).copy(alpha = 0.92f)
  val vertexDotColor = Color(0xFFF43F5E).copy(alpha = 0.90f)
  val quadPath = scratch.quadPath

  fun strokeQuad(quad: BookStageQuad2D, color: Color, widthPx: Float) {
    quadPath.reset()
    quadPath.moveTo(quad.topLeft.x, quad.topLeft.y)
    quadPath.lineTo(quad.topRight.x, quad.topRight.y)
    quadPath.lineTo(quad.bottomRight.x, quad.bottomRight.y)
    quadPath.lineTo(quad.bottomLeft.x, quad.bottomLeft.y)
    quadPath.close()
    drawPath(
      path = quadPath,
      color = color,
      style = Stroke(width = widthPx),
    )
  }

  for (face in projection.visibleOrderedFaces) {
    if (face.role != BookStageFaceRole.SPINE) {
      strokeQuad(face.quad, faceWireColor, strokeThin)
    }
  }
  for (q in projection.boardRimCornerQuads) {
    if (q.isVisible) strokeQuad(q.quad, faceWireColor, strokeThin)
  }
  for (q in projection.pageTopForeCornerQuads) {
    if (q.isVisible) strokeQuad(q.quad, pageCornerWireColor, strokeThin)
  }
  for (q in projection.pageBottomForeCornerQuads) {
    if (q.isVisible) strokeQuad(q.quad, pageCornerWireColor, strokeThin)
  }
  for (q in projection.pageTopSpineCornerQuads) {
    if (q.isVisible) strokeQuad(q.quad, pageCornerWireColor, strokeThin)
  }
  for (q in projection.pageBottomSpineCornerQuads) {
    if (q.isVisible) strokeQuad(q.quad, pageCornerWireColor, strokeThin)
  }

  if (projection.hasVisibleCurvedSpine) {
    for (seg in projection.curvedSpineBodySegments) {
      if (seg.isVisible) strokeQuad(seg.quad, spineWireColor, strokeThin)
    }
    for (q in projection.spineTopCornerQuads) {
      if (q.isVisible) strokeQuad(q.quad, spineWireColor, strokeThin)
    }
    for (q in projection.spineBottomCornerQuads) {
      if (q.isVisible) strokeQuad(q.quad, spineWireColor, strokeThin)
    }
  }

  val grooveWireColor = Color(0xFFFB7185).copy(alpha = 0.82f)
  for (seg in projection.frontGrooveSegments) {
    if (seg.isVisible) strokeQuad(seg.quad, grooveWireColor, strokeThin)
  }
  for (seg in projection.backGrooveSegments) {
    if (seg.isVisible) strokeQuad(seg.quad, grooveWireColor, strokeThin)
  }

  if (projection.spineTopEndCap.isVisible) {
    for (q in projection.spineTopEndCap.quads) {
      if (q.isVisible) strokeQuad(q.quad, endCapWireColor, strokeAccent)
    }
  }
  if (projection.spineBottomEndCap.isVisible) {
    for (q in projection.spineBottomEndCap.quads) {
      if (q.isVisible) strokeQuad(q.quad, endCapWireColor, strokeAccent)
    }
  }

  val dotRadius = 2.0.dp.toPx()
  for (pt in projection.outerVertices2d) {
    drawCircle(color = vertexDotColor, radius = dotRadius, center = pt)
  }
}
