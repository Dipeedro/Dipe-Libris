package com.example.core.designsystem.components

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Color as AndroidColor
import android.graphics.Shader
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.example.core.designsystem.DipeCoverPaletteEntry
import com.example.core.designsystem.InkColorScheme
import com.example.core.designsystem.SepiaColorScheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Reading theme tone supported by Libris without adding new global design tokens.
 */
enum class BookStageThemeTone {
  PAPER,
  SEPIA,
  INK,
}

internal fun resolveBookStageThemeTone(colorScheme: ColorScheme): BookStageThemeTone =
  when {
    colorScheme.background == InkColorScheme.background ||
      colorScheme.background.luminance() < 0.25f -> BookStageThemeTone.INK
    colorScheme.background == SepiaColorScheme.background -> BookStageThemeTone.SEPIA
    else -> BookStageThemeTone.PAPER
  }

/**
 * Physical surface finish profile differentiating heavy bookcloth, matte printed covers,
 * and uncoated editorial back-cover paper without altering global theme tokens or cover colors.
 */
@Immutable
internal data class BookStageSurfaceFinish(
  val sheenScale: Float,
  val microTextureAlpha: Int,
  val grazingReliefGain: Float,
  val grazingWeaveLiftAlpha: Int,
)

/**
 * Cloth relief alpha factor at a frontal pose (grazing weight 0): the base
 * term of the Stage renderer's `clothReliefAlphaFactor`. The flat 2D cover
 * (Marco 3.2) has no lighting, so it draws the weave at exactly this
 * frontal factor — the same alpha the Stage front face shows head-on.
 */
internal const val FRONTAL_CLOTH_RELIEF_ALPHA_FACTOR: Float = 0.86f

/** Typographic front cloth finish per theme; single source for Stage + 2D. */
internal fun typographicClothFinishForTheme(themeTone: BookStageThemeTone): BookStageSurfaceFinish {
  val isDarkTheme = themeTone == BookStageThemeTone.INK
  return BookStageSurfaceFinish(
    sheenScale = if (isDarkTheme) 0.20f else 0.25f,
    microTextureAlpha = if (isDarkTheme) 210 else 228,
    grazingReliefGain = 0.42f,
    grazingWeaveLiftAlpha = if (isDarkTheme) 11 else 14,
  )
}

/**
 * Cohesive physical materials derived from the cover identity, [BookCoverVisualAnalysis],
 * [DipeCoverPaletteEntry], and active Libris reading theme.
 */
@Immutable
internal data class BookStageMaterialPalette(
  val themeTone: BookStageThemeTone,
  val isDarkBackSurface: Boolean,
  val spineBaseColor: Color,
  val spineHighlightColor: Color,
  val spineShadowColor: Color,
  val spineHingeCreaseColor: Color,
  val spineAccentRuleColor: Color,
  val spineOnColor: Color,
  val boardRimOuterColor: Color,
  val boardRimInnerColor: Color,
  val overhangLipColor: Color,
  val overhangLipShadeColor: Color,
  val paperBaseColor: Color,
  val paperHighlightColor: Color,
  val paperShadeColor: Color,
  val paperStriationColor: Color,
  val paperOcclusionColor: Color,
  val frontBevelFallbackColor: Color,
  val contactShadowColor: Color,
  val ambientShadowColor: Color,
  val contactShadowMaxAlpha: Float,
  val ambientShadowMaxAlpha: Float,
  val satinSpecularColor: Color,
  val rimHighlightColor: Color,
  val rimHighlightAlpha: Float,
  val headbandTerracottaColor: Color,
  val headbandOffWhiteColor: Color,
  val typographicClothFinish: BookStageSurfaceFinish,
  val typographicBackClothFinish: BookStageSurfaceFinish,
  val photoMatteFinish: BookStageSurfaceFinish,
  val backPaperFinish: BookStageSurfaceFinish,
  val backRenderPalette: BackArtworkRenderPalette,
)

/**
 * Resolves physical book materials honoring theme harmony (Paper / Sepia / Ink) and the book's
 * visual analysis without altering original front-cover photo colors.
 */
internal fun resolveBookStageMaterialPalette(
  analysis: BookCoverVisualAnalysis,
  coverPaletteEntry: DipeCoverPaletteEntry,
  themeTone: BookStageThemeTone,
  edgePaletteOverride: BookCoverEdgePalette? = null,
  hasPhotoFrontCover: Boolean = false,
  enableAdaptiveHeadband: Boolean = true,
): BookStageMaterialPalette {
  val isDarkTheme = themeTone == BookStageThemeTone.INK
  val backPalette = resolveBackArtworkRenderPalette(analysis = analysis, isDarkTheme = isDarkTheme)
  val isDarkBack = backPalette.midFieldColor.luminance() < 0.40f
  val effectiveEdge = edgePaletteOverride ?: analysis.palette.edgePalette

  // Spine derives coherently from front cover identity (cloth palette if typographic, or cover left/mid anchor)
  val rawSpineColor =
    if (hasPhotoFrontCover) {
      lerp(analysis.spatial.leftColor, analysis.palette.dominant, 0.36f)
    } else {
      coverPaletteEntry.clothColor
    }
  val spineBase =
    when {
      rawSpineColor.luminance() > 0.88f -> lerp(rawSpineColor, Color(0xFFDAD1C2), 0.32f)
      rawSpineColor.luminance() < 0.04f -> lerp(rawSpineColor, Color(0xFF28231E), 0.45f)
      else -> rawSpineColor
    }
  val isDarkSpine = spineBase.luminance() < 0.40f
  val spineHighlight =
    if (isDarkSpine) lerp(spineBase, analysis.palette.lightSupport, 0.24f)
    else lerp(spineBase, Color(0xFFFFFBF4), 0.30f)
  val spineShadow =
    if (isDarkSpine) lerp(spineBase, Color(0xFF0A0908), 0.42f)
    else lerp(spineBase, analysis.palette.darkContrast, 0.28f)
  val spineCrease =
    if (isDarkSpine) Color(0xFF0B0A09).copy(alpha = 0.42f)
    else analysis.palette.darkContrast.copy(alpha = 0.26f)
  val spineOn =
    if (isDarkSpine) Color(0xFFF3EEE3).copy(alpha = 0.90f)
    else Color(0xFF1F1A15).copy(alpha = 0.86f)
  val spineRule =
    lerp(analysis.palette.accent, spineOn, 0.44f).copy(alpha = if (isDarkSpine) 0.72f else 0.56f)

  // Hardcover board outer rim and turned-in cardboard thickness edge: warm editorial millboard/bookcloth
  // derived dynamically from each cover's spine/edge/back identity without cold slate-gray drift.
  val warmBoardBase =
    when (themeTone) {
      BookStageThemeTone.PAPER -> Color(0xFF8C765D)
      BookStageThemeTone.SEPIA -> Color(0xFF82694D)
      BookStageThemeTone.INK -> Color(0xFF5E4F40)
    }
  val warmRawKraft =
    when (themeTone) {
      BookStageThemeTone.PAPER -> Color(0xFF705C47)
      BookStageThemeTone.SEPIA -> Color(0xFF67523C)
      BookStageThemeTone.INK -> Color(0xFF4B3E31)
    }
  val bookBoardAnchor = lerp(lerp(effectiveEdge.mid, backPalette.boardEdgeColor, 0.42f), spineBase, 0.28f)
  val coolCastBias = (bookBoardAnchor.blue - bookBoardAnchor.red).coerceAtLeast(0f)
  val lowWarmthNeutral = ((0.06f - abs(bookBoardAnchor.red - bookBoardAnchor.blue)).coerceAtLeast(0f) / 0.06f)
  val warmthMix = (0.34f + coolCastBias * 1.45f + lowWarmthNeutral * 0.22f).coerceIn(0.34f, 0.72f)
  val boardOuter =
    lerp(bookBoardAnchor, warmBoardBase, warmthMix).let { base ->
      when {
        base.luminance() > 0.78f -> lerp(base, Color(0xFFCBBBA4), 0.40f)
        isDarkTheme && base.luminance() < 0.085f -> lerp(base, Color(0xFF564738), 0.44f)
        base.luminance() < 0.055f -> lerp(base, Color(0xFF42362B), 0.38f)
        else -> base
      }
    }
  val boardInner =
    lerp(boardOuter, warmRawKraft, if (boardOuter.luminance() > 0.42f) 0.42f else 0.32f)
  val overhangLip =
    lerp(
      boardInner,
      lerp(analysis.palette.darkContrast, warmRawKraft, 0.52f),
      0.38f,
    )
  val overhangLipShade = lerp(overhangLip, Color(0xFF1A140E), 0.46f)

  // Paper block: clean neutral ivory for Paper, distinctly warmer aged archival tone for Sepia, calm parchment for Ink
  val (paperBase, paperHighlight, paperShade, paperStriation) =
    when (themeTone) {
      BookStageThemeTone.PAPER ->
        PaperToneTuple(
          base = Color(0xFFF3EFE6),
          highlight = Color(0xFFFAF8F2),
          shade = Color(0xFFD9D1C3),
          striation = Color(0xFFA89E8D).copy(alpha = 0.24f),
        )
      BookStageThemeTone.SEPIA ->
        PaperToneTuple(
          base = Color(0xFFE2CFAD),
          highlight = Color(0xFFEEE0C5),
          shade = Color(0xFFBFA67F),
          striation = Color(0xFF8C6F47).copy(alpha = 0.29f),
        )
      BookStageThemeTone.INK ->
        PaperToneTuple(
          base = Color(0xFFD3C9B6),
          highlight = Color(0xFFE2DACB),
          shade = Color(0xFFA89C87),
          striation = Color(0xFF6B6050).copy(alpha = 0.30f),
        )
    }

  val paperOcclusion =
    when (themeTone) {
      BookStageThemeTone.PAPER -> Color(0xFF2B2219)
      BookStageThemeTone.SEPIA -> Color(0xFF281E14)
      BookStageThemeTone.INK -> Color(0xFF0E0C0A)
    }

  val (contactColor, ambientColor, contactAlpha, ambientAlpha) =
    when (themeTone) {
      BookStageThemeTone.PAPER ->
        ShadowToneTuple(
          contact = Color(0xFF231B13),
          ambient = Color(0xFF30261D),
          contactAlpha = 0.32f,
          ambientAlpha = 0.14f,
        )
      BookStageThemeTone.SEPIA ->
        ShadowToneTuple(
          contact = Color(0xFF24190F),
          ambient = Color(0xFF332517),
          contactAlpha = 0.36f,
          ambientAlpha = 0.16f,
        )
      BookStageThemeTone.INK ->
        ShadowToneTuple(
          contact = Color(0xFF040303),
          ambient = Color(0xFF090807),
          contactAlpha = 0.56f,
          ambientAlpha = 0.28f,
        )
    }

  val headbandResolution =
    BookStage3dHeadbandPalette.resolve(
      groundColor = analysis.groundColor,
      groundConfidence = analysis.groundConfidence,
      themeTone = themeTone,
      enableAdaptive = enableAdaptiveHeadband,
    )
  val headbandTerra = headbandResolution.accentColor
  val headbandCream = headbandResolution.companionColor

  val typographicClothFinish = typographicClothFinishForTheme(themeTone)
  val typographicBackClothFinish =
    BookStageSurfaceFinish(
      sheenScale = if (isDarkTheme) 0.17f else 0.21f,
      microTextureAlpha = if (isDarkTheme) 168 else 182,
      grazingReliefGain = 0.34f,
      grazingWeaveLiftAlpha = if (isDarkTheme) 8 else 11,
    )
  val photoMatteFinish =
    BookStageSurfaceFinish(
      sheenScale = if (isDarkTheme) 0.26f else 0.34f,
      microTextureAlpha = 155,
      grazingReliefGain = 0f,
      grazingWeaveLiftAlpha = 0,
    )
  val backPaperFinish =
    BookStageSurfaceFinish(
      sheenScale = if (isDarkTheme) 0.12f else 0.15f,
      microTextureAlpha = if (isDarkTheme) 195 else 218,
      grazingReliefGain = 0f,
      grazingWeaveLiftAlpha = 0,
    )

  return BookStageMaterialPalette(
    themeTone = themeTone,
    isDarkBackSurface = isDarkBack,
    spineBaseColor = spineBase,
    spineHighlightColor = spineHighlight,
    spineShadowColor = spineShadow,
    spineHingeCreaseColor = spineCrease,
    spineAccentRuleColor = spineRule,
    spineOnColor = spineOn,
    boardRimOuterColor = boardOuter,
    boardRimInnerColor = boardInner,
    overhangLipColor = overhangLip,
    overhangLipShadeColor = overhangLipShade,
    paperBaseColor = paperBase,
    paperHighlightColor = paperHighlight,
    paperShadeColor = paperShade,
    paperStriationColor = paperStriation,
    paperOcclusionColor = paperOcclusion,
    frontBevelFallbackColor =
      if (hasPhotoFrontCover) effectiveEdge.mid else coverPaletteEntry.clothColor,
    contactShadowColor = contactColor,
    ambientShadowColor = ambientColor,
    contactShadowMaxAlpha = contactAlpha,
    ambientShadowMaxAlpha = ambientAlpha,
    satinSpecularColor = Color(0xFFFFFAF0),
    rimHighlightColor = if (isDarkTheme) Color(0xFFE0D2BE) else Color.Transparent,
    rimHighlightAlpha = if (isDarkTheme) 0.20f else 0f,
    headbandTerracottaColor = headbandTerra,
    headbandOffWhiteColor = headbandCream,
    typographicClothFinish = typographicClothFinish,
    typographicBackClothFinish = typographicBackClothFinish,
    photoMatteFinish = photoMatteFinish,
    backPaperFinish = backPaperFinish,
    backRenderPalette = backPalette,
  )
}

private data class PaperToneTuple(
  val base: Color,
  val highlight: Color,
  val shade: Color,
  val striation: Color,
)

private data class ShadowToneTuple(
  val contact: Color,
  val ambient: Color,
  val contactAlpha: Float,
  val ambientAlpha: Float,
)

/**
 * Provides cached lightweight tileable grain shaders (`Shader` + `Paint`-friendly bitmaps)
 * generated once per process with physically distinct microstructures:
 * - [clothWeaveShader]: heavy organic linen/bookcloth (warp/weft slubbed fibers, zero-mean).
 * - [mattePhotoMicroShader]: ultra-discreet isotropic matte finish (zero cloth grid, zero washout).
 * - [editorialPaperBackShader]: fine uncoated cotton paper with short random non-orthogonal fibers.
 * - [pageFiberShader]: micro paper-block edge grain.
 */
internal object StageSurfaceTextureProvider {
  internal const val CLOTH_TILE_SIZE = 192
  internal const val MATTE_PHOTO_TILE_SIZE = 128
  internal const val EDITORIAL_PAPER_TILE_SIZE = 160

  private fun hash2d(px: Int, py: Int, seed: Int): Int {
    var h = (px * 0x27D4EB2D) xor (py * 0x165667B1) xor seed
    h = h xor (h ushr 15)
    h *= 0x85EBCA6B.toInt()
    h = h xor (h ushr 13)
    return h
  }

  private fun hashUnitSigned(px: Int, py: Int, seed: Int): Float =
    (((hash2d(px, py, seed) ushr 8) and 0xFFFF) / 32767.5f) - 1f

  private fun wrapCoord(v: Float, period: Int): Float {
    val m = v % period.toFloat()
    return if (m < 0f) m + period.toFloat() else m
  }

  private fun periodicValueNoise1d(pos: Float, nodeCount: Int, lineIdx: Int, seed: Int): Float {
    val scaled = wrapCoord(pos, nodeCount)
    val i0 = floor(scaled).toInt() % nodeCount
    val i1 = (i0 + 1) % nodeCount
    val t = scaled - floor(scaled)
    val smoothT = t * t * (3f - 2f * t)
    val v0 = hashUnitSigned(lineIdx, i0, seed)
    val v1 = hashUnitSigned(lineIdx, i1, seed)
    return v0 + (v1 - v0) * smoothT
  }

  /**
   * Generates a tile-seamless 192x192 heavy organic linen/bookcloth relief texture.
   * Mean luminance delta is explicitly centered at zero so base cover hues are never muddied or bleached.
   */
  internal fun generateClothWeavePixels(size: Int = CLOTH_TILE_SIZE): IntArray {
    val threadPitch = 3f
    val threadCount = (size / threadPitch).roundToInt().coerceAtLeast(8)
    val slubNodes = 24
    val twoPiOverSize = (2.0 * PI) / size.toDouble()
    val raw = FloatArray(size * size)

    var sumPos = 0.0
    var sumNeg = 0.0
    for (y in 0 until size) {
      val yf = y.toFloat()
      val yAngle2 = (y * 2) * twoPiOverSize
      val yAngle5 = (y * 5) * twoPiOverSize
      val macroY = sin(y * twoPiOverSize).toFloat()
      for (x in 0 until size) {
        val xf = x.toFloat()
        val xAngle2 = (x * 2) * twoPiOverSize
        val xAngle5 = (x * 5) * twoPiOverSize
        val macroX = cos(x * twoPiOverSize).toFloat()

        // First locate approximate thread index to apply gentle per-thread organic drift (no rigid CAD grid)
        val roughCol = ((x / threadPitch).toInt()) % threadCount
        val roughRow = ((y / threadPitch).toInt()) % threadCount
        val warpPhase = hashUnitSigned(roughCol, 11, 0x31A7) * PI.toFloat()
        val weftPhase = hashUnitSigned(roughRow, 29, 0x7B53) * PI.toFloat()
        val warpDrift =
          0.22f * sin(yAngle2.toFloat() + warpPhase) +
            0.12f * cos(yAngle5.toFloat() + warpPhase * 0.7f)
        val weftDrift =
          0.22f * sin(xAngle2.toFloat() + weftPhase) +
            0.12f * cos(xAngle5.toFloat() + weftPhase * 0.7f)

        val uWrapped = wrapCoord(xf + warpDrift, size) / threadPitch
        val vWrapped = wrapCoord(yf + weftDrift, size) / threadPitch
        val colIdx = floor(uWrapped).toInt() % threadCount
        val rowIdx = floor(vWrapped).toInt() % threadCount
        val colFrac = uWrapped - floor(uWrapped)
        val rowFrac = vWrapped - floor(vWrapped)

        // Occasional subtle thread thickness/slub modulation along natural flax yarn
        val warpSlub = periodicValueNoise1d((yf / size.toFloat()) * slubNodes, slubNodes, colIdx, 0x1357)
        val weftSlub = periodicValueNoise1d((xf / size.toFloat()) * slubNodes, slubNodes, rowIdx, 0x2468)
        val warpBaseGain = 0.90f + 0.14f * hashUnitSigned(colIdx, 3, 0x4C19)
        val weftBaseGain = 0.90f + 0.14f * hashUnitSigned(rowIdx, 7, 0x6D2B)

        val isWarpOnTop = ((colIdx + rowIdx) and 1) == 0
        val across = if (isWarpOnTop) colFrac else rowFrac
        val along = if (isWarpOnTop) rowFrac else colFrac
        val slub = if (isWarpOnTop) warpSlub else weftSlub
        val threadGain = if (isWarpOnTop) warpBaseGain else weftBaseGain
        val twistPhase = hashUnitSigned(colIdx, rowIdx, 0x55AA) * 0.8f

        // Rounded woven crown + crevice valley between threads + gentle under-over tuck
        val edgeProfile = sin(across * PI.toFloat()).coerceIn(0f, 1f).pow(0.72f)
        val tuckProfile = 0.74f + 0.26f * sin(along * PI.toFloat()).coerceIn(0f, 1f)
        val spunTwist = 0.90f + 0.10f * sin(((along * 1.4f + across * 0.8f + twistPhase) * 2f * PI.toFloat()))
        val microFiber = hashUnitSigned(x, y, 0x9E37) * 0.08f
        val macroWave = (macroX * 0.55f + macroY * 0.45f) * 0.055f

        val height = edgeProfile * tuckProfile * spunTwist * (threadGain + 0.16f * slub) + microFiber + macroWave
        // Center relief around neutral yarn mid-height so valleys absorb light while crowns catch grazing light
        val relief = ((height - 0.56f) * 2.05f).coerceIn(-1f, 1f)
        raw[y * size + x] = relief
        if (relief >= 0f) sumPos += relief else sumNeg -= relief
      }
    }

    // Enforce true zero-mean luminance balance weighted by highlight/shadow delta so cloth
    // adds tactile relief without darkening or bleaching base cover colors.
    val lumPosDelta = 0.2126 * 248 + 0.7152 * 243 + 0.0722 * 234 - 128.0
    val lumNegDelta = 128.0 - (0.2126 * 22 + 0.7152 * 19 + 0.0722 * 16)
    val negWeight = 23.0f
    val posGain =
      if (sumPos > 1e-3) {
        ((sumNeg * negWeight * lumNegDelta) / (sumPos * lumPosDelta)).toFloat().coerceIn(14f, 26f)
      } else {
        negWeight
      }
    val pixels = IntArray(size * size)
    for (i in raw.indices) {
      val r = raw[i]
      if (r >= 0f) {
        val a = (r * posGain).roundToInt().coerceIn(0, 22)
        pixels[i] = AndroidColor.argb(a, 248, 243, 234)
      } else {
        val a = (-r * negWeight).roundToInt().coerceIn(0, 24)
        pixels[i] = AndroidColor.argb(a, 22, 19, 16)
      }
    }
    return pixels
  }

  /**
   * Generates a tile-seamless 128x128 isotropic ultra-discreet matte finish for photographic covers.
   * Zero warp/weft grid, zero fibers, and minimal zero-mean variance to protect original image fidelity.
   */
  internal fun generateMattePhotoMicroPixels(size: Int = MATTE_PHOTO_TILE_SIZE): IntArray {
    var field = FloatArray(size * size) { idx ->
      hashUnitSigned(idx % size, idx / size, 0x2F6E)
    }
    var next = FloatArray(size * size)
    val mask = size - 1
    // Two wrapped 3x3 smoothing passes yield soft isotropic matte coating with zero pixel grit
    repeat(2) {
      for (y in 0 until size) {
        val y0 = (y - 1) and mask
        val y2 = (y + 1) and mask
        for (x in 0 until size) {
          val x0 = (x - 1) and mask
          val x2 = (x + 1) and mask
          val avg =
            (field[y0 * size + x0] + field[y0 * size + x] + field[y0 * size + x2] +
              field[y * size + x0] + field[y * size + x] * 2f + field[y * size + x2] +
              field[y2 * size + x0] + field[y2 * size + x] + field[y2 * size + x2]) / 10f
          next[y * size + x] = avg
        }
      }
      val tmp = field
      field = next
      next = tmp
    }

    var mean = 0.0
    var maxAbs = 0.001f
    for (v in field) mean += v
    val meanF = (mean / field.size).toFloat()
    for (i in field.indices) {
      val c = field[i] - meanF
      field[i] = c
      if (abs(c) > maxAbs) maxAbs = abs(c)
    }

    val pixels = IntArray(size * size)
    for (i in field.indices) {
      val norm = (field[i] / maxAbs).coerceIn(-1f, 1f)
      if (norm >= 0f) {
        val a = (norm * 5.2f).roundToInt().coerceIn(0, 5)
        pixels[i] = AndroidColor.argb(a, 250, 249, 246)
      } else {
        val a = (-norm * 5.2f).roundToInt().coerceIn(0, 5)
        pixels[i] = AndroidColor.argb(a, 26, 24, 22)
      }
    }
    return pixels
  }

  /**
   * Generates a tile-seamless 160x160 fine uncoated editorial cotton paper texture with short
   * randomly oriented fibers (explicitly non-woven and distinct from hardcover cloth).
   */
  internal fun generateEditorialPaperBackPixels(size: Int = EDITORIAL_PAPER_TILE_SIZE): IntArray {
    val rawNoise = FloatArray(size * size) { idx ->
      hashUnitSigned(idx % size, idx / size, 0x7A31)
    }
    val field = FloatArray(size * size)
    // Gentle wrapped 3x3 smoothing produces uniform velvety paper tooth
    for (y in 0 until size) {
      val ym = (y - 1 + size) % size
      val yp = (y + 1) % size
      for (x in 0 until size) {
        val xm = (x - 1 + size) % size
        val xp = (x + 1) % size
        val smooth =
          (rawNoise[ym * size + xm] + rawNoise[ym * size + x] + rawNoise[ym * size + xp] +
            rawNoise[y * size + xm] + rawNoise[y * size + x] * 2f + rawNoise[y * size + xp] +
            rawNoise[yp * size + xm] + rawNoise[yp * size + x] + rawNoise[yp * size + xp]) / 10f
        field[y * size + x] = smooth * 0.95f
      }
    }

    // Add 136 short, curved, randomly oriented cotton/rag fibers wrapped toroidally
    val fiberCount = 136
    for (f in 0 until fiberCount) {
      val cx = (hashUnitSigned(f, 1, 0x51C3) * 0.5f + 0.5f) * size
      val cy = (hashUnitSigned(f, 2, 0x62D9) * 0.5f + 0.5f) * size
      val angle = (hashUnitSigned(f, 3, 0x73E1) * 0.5f + 0.5f) * PI.toFloat()
      val length = 5.5f + (hashUnitSigned(f, 4, 0x84F7) * 0.5f + 0.5f) * 6.5f
      val bow = hashUnitSigned(f, 5, 0x95A5) * 0.85f
      val sign = if ((f and 1) == 0) 1f else -1f
      val strength = (0.36f + (hashUnitSigned(f, 6, 0xA6B7) * 0.5f + 0.5f) * 0.34f) * sign

      val dirX = cos(angle)
      val dirY = sin(angle)
      val perpX = -dirY
      val perpY = dirX
      val steps = (length * 1.8f).roundToInt().coerceAtLeast(8)
      for (s in 0..steps) {
        val t = s.toFloat() / steps.toFloat()
        val u = (t - 0.5f) * length
        val curve = bow * sin(t * PI.toFloat())
        val taper = sin(t * PI.toFloat()).coerceIn(0f, 1f)
        val px = wrapCoord(cx + dirX * u + perpX * curve, size)
        val py = wrapCoord(cy + dirY * u + perpY * curve, size)
        val ix = floor(px).toInt() % size
        val iy = floor(py).toInt() % size
        val fx = px - floor(px)
        val fy = py - floor(py)
        val ix1 = (ix + 1) % size
        val iy1 = (iy + 1) % size
        val delta = strength * taper
        field[iy * size + ix] += delta * (1f - fx) * (1f - fy)
        field[iy * size + ix1] += delta * fx * (1f - fy)
        field[iy1 * size + ix] += delta * (1f - fx) * fy
        field[iy1 * size + ix1] += delta * fx * fy
      }
    }

    var mean = 0.0
    var maxAbs = 0.001f
    for (v in field) mean += v
    val meanF = (mean / field.size).toFloat()
    for (i in field.indices) {
      val c = field[i] - meanF
      field[i] = c
      if (abs(c) > maxAbs) maxAbs = abs(c)
    }

    val pixels = IntArray(size * size)
    for (i in field.indices) {
      val norm = (field[i] / maxAbs).coerceIn(-1f, 1f)
      val shaped = if (norm >= 0f) norm.pow(0.88f) else -((-norm).pow(0.88f))
      if (shaped >= 0f) {
        val a = (shaped * 12.5f).roundToInt().coerceIn(0, 13)
        pixels[i] = AndroidColor.argb(a, 252, 248, 238)
      } else {
        val a = (-shaped * 11.5f).roundToInt().coerceIn(0, 12)
        pixels[i] = AndroidColor.argb(a, 124, 112, 98)
      }
    }
    return pixels
  }

  private val clothWeaveShader: BitmapShader? by lazy {
    runCatching {
      val pixels = generateClothWeavePixels(CLOTH_TILE_SIZE)
      val bmp = Bitmap.createBitmap(pixels, CLOTH_TILE_SIZE, CLOTH_TILE_SIZE, Bitmap.Config.ARGB_8888)
      BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }.getOrNull()
  }

  private val mattePhotoMicroShader: BitmapShader? by lazy {
    runCatching {
      val pixels = generateMattePhotoMicroPixels(MATTE_PHOTO_TILE_SIZE)
      val bmp = Bitmap.createBitmap(pixels, MATTE_PHOTO_TILE_SIZE, MATTE_PHOTO_TILE_SIZE, Bitmap.Config.ARGB_8888)
      BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }.getOrNull()
  }

  private val editorialPaperBackShader: BitmapShader? by lazy {
    runCatching {
      val pixels = generateEditorialPaperBackPixels(EDITORIAL_PAPER_TILE_SIZE)
      val bmp = Bitmap.createBitmap(pixels, EDITORIAL_PAPER_TILE_SIZE, EDITORIAL_PAPER_TILE_SIZE, Bitmap.Config.ARGB_8888)
      BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }.getOrNull()
  }

  private val pageFiberShader: BitmapShader? by lazy {
    runCatching {
      val w = 48
      val h = 48
      val pixels = IntArray(w * h)
      for (y in 0 until h) {
        for (x in 0 until w) {
          var hash = (x * 0x1B873593) xor (y * 0x85EBCA6B.toInt())
          hash = hash xor (hash ushr 13)
          hash *= 0xC2B2AE35.toInt()
          val tooth = ((hash ushr 24) and 0xFF) - 128
          // Subtle micro paper-fiber grain overlaid cleanly onto signature lines
          val isLight = tooth >= 0
          val rgb = if (isLight) 252 else 135
          val alpha = ((abs(tooth) / 128f) * 14f).toInt().coerceIn(2, 14)
          pixels[y * w + x] = AndroidColor.argb(alpha, rgb, rgb, rgb)
        }
      }
      val bmp = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
      BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }.getOrNull()
  }

  fun clothWeaveShader(): BitmapShader? = clothWeaveShader

  fun mattePhotoMicroShader(): BitmapShader? = mattePhotoMicroShader

  fun editorialPaperBackShader(): BitmapShader? = editorialPaperBackShader

  fun pageFiberShader(): BitmapShader? = pageFiberShader
}

internal fun tintTowardWhiteOrBlack(
  color: Color,
  lightFactor: Float,
  shadowFactor: Float,
  specular: Color,
): Color {
  return when {
    lightFactor > 0.001f -> lerp(color, specular, lightFactor.coerceIn(0f, 0.45f))
    shadowFactor > 0.001f -> lerp(color, Color(0xFF14110E), shadowFactor.coerceIn(0f, 0.55f))
    else -> color
  }
}

internal fun Color.withMultipliedAlpha(factor: Float): Color =
  copy(alpha = (alpha * factor).coerceIn(0f, 1f))

internal fun Color.toPremulArgbWithAlpha(alphaScale: Float): Int =
  copy(alpha = (alpha * alphaScale).coerceIn(0f, 1f)).toArgb()

internal const val CLOTH_HUE_SHIFT_EPSILON_DEG = 0.5f
internal const val CLOTH_PATINA_MIN_INTENSITY = 0f
internal const val CLOTH_PATINA_DEFAULT_INTENSITY = 1f
internal const val CLOTH_PATINA_MAX_INTENSITY = 2f

internal fun normalizeClothHueShiftDeg(hueShiftDeg: Float): Float {
  if (!hueShiftDeg.isFinite()) return 0f
  val wrapped = hueShiftDeg % 360f
  return if (wrapped < 0f) wrapped + 360f else wrapped
}

internal fun isClothHueShiftActive(hueShiftDeg: Float): Boolean {
  val normalized = normalizeClothHueShiftDeg(hueShiftDeg)
  return normalized >= CLOTH_HUE_SHIFT_EPSILON_DEG &&
    normalized <= (360f - CLOTH_HUE_SHIFT_EPSILON_DEG)
}

internal fun sanitizeClothPatinaIntensity(intensity: Float): Float =
  if (intensity.isFinite()) {
    intensity.coerceIn(CLOTH_PATINA_MIN_INTENSITY, CLOTH_PATINA_MAX_INTENSITY)
  } else {
    CLOTH_PATINA_DEFAULT_INTENSITY
  }

/**
 * Rotates a cloth color's hue while preserving perceived WCAG relative luminance via HSL
 * lightness search so typography contrast and editorial tonal balance remain intact.
 */
internal fun shiftClothHuePreservingLuminance(
  color: Color,
  hueShiftDeg: Float,
): Color {
  if (!isClothHueShiftActive(hueShiftDeg)) return color
  val shift = normalizeClothHueShiftDeg(hueShiftDeg)

  val r = color.red.coerceIn(0f, 1f)
  val g = color.green.coerceIn(0f, 1f)
  val b = color.blue.coerceIn(0f, 1f)
  val maxC = max(r, max(g, b))
  val minC = min(r, min(g, b))
  val delta = maxC - minC

  if (delta < 0.002f) return color

  val baseHue =
    when (maxC) {
      r -> 60f * (((g - b) / delta) % 6f)
      g -> 60f * (((b - r) / delta) + 2f)
      else -> 60f * (((r - g) / delta) + 4f)
    }.let { if (it < 0f) it + 360f else it }

  val baseLightness = (maxC + minC) * 0.5f
  val denom = 1f - abs(2f * baseLightness - 1f)
  val saturation = if (denom > 1e-4f) (delta / denom).coerceIn(0f, 1f) else 0f
  val targetHue = (baseHue + shift) % 360f
  val targetLum = color.luminance()

  var lo = 0f
  var hi = 1f
  var best = hslToColor(targetHue, saturation, baseLightness, color.alpha)
  var bestErr = abs(best.luminance() - targetLum)

  repeat(14) {
    val mid = (lo + hi) * 0.5f
    val candidate = hslToColor(targetHue, saturation, mid, color.alpha)
    val candLum = candidate.luminance()
    val err = abs(candLum - targetLum)
    if (err < bestErr) {
      bestErr = err
      best = candidate
    }
    if (candLum < targetLum) lo = mid else hi = mid
  }
  return best
}

private fun hslToColor(
  hueDeg: Float,
  saturation: Float,
  lightness: Float,
  alpha: Float,
): Color {
  val c = (1f - abs(2f * lightness - 1f)) * saturation
  val hPrime = ((hueDeg % 360f + 360f) % 360f) / 60f
  val x = c * (1f - abs((hPrime % 2f) - 1f))
  val m = lightness - c * 0.5f
  val (rp, gp, bp) =
    when {
      hPrime < 1f -> Triple(c, x, 0f)
      hPrime < 2f -> Triple(x, c, 0f)
      hPrime < 3f -> Triple(0f, c, x)
      hPrime < 4f -> Triple(0f, x, c)
      hPrime < 5f -> Triple(x, 0f, c)
      else -> Triple(c, 0f, x)
    }
  return Color(
    red = (rp + m).coerceIn(0f, 1f),
    green = (gp + m).coerceIn(0f, 1f),
    blue = (bp + m).coerceIn(0f, 1f),
    alpha = alpha.coerceIn(0f, 1f),
  )
}

internal fun shiftCoverPaletteEntryClothHue(
  entry: DipeCoverPaletteEntry,
  hueShiftDeg: Float,
): DipeCoverPaletteEntry {
  if (!isClothHueShiftActive(hueShiftDeg)) return entry
  return entry.copy(
    clothColor = shiftClothHuePreservingLuminance(entry.clothColor, hueShiftDeg),
  )
}

