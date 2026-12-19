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
import kotlin.math.abs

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
 * generated once per process for hardcover cloth weave and page-block fiber texture.
 */
internal object StageSurfaceTextureProvider {
  private val clothWeaveShader: BitmapShader? by lazy {
    runCatching {
      val size = 96
      val pixels = IntArray(size * size)
      fun hash2d(px: Int, py: Int, seed: Int): Int {
        var h = (px * 0x27D4EB2D) xor (py * 0x165667B1) xor seed
        h = h xor (h ushr 15)
        h *= 0x85EBCA6B.toInt()
        return h xor (h ushr 13)
      }
      for (y in 0 until size) {
        val rowBand = (y / 2)
        val rowEdge = (y and 1)
        for (x in 0 until size) {
          val colBand = (x / 2)
          val colEdge = (x and 1)
          // Organic woven slub variation: warp runs smoothly vertically across ~6-10px threads,
          // weft runs horizontally across ~6-10px threads, avoiding 1px checkerboard diagonals.
          val warpSlubSeed = hash2d(colBand, rowBand / 4, 0x1357)
          val weftSlubSeed = hash2d(colBand / 4, rowBand, 0x2468)
          val fineGrain = ((hash2d(x, y, 0x9E37) ushr 24) and 0x0F) - 7
          val warpSignal = (((warpSlubSeed ushr 24) and 0x07) - 3) + (if (colEdge == 0) 2 else -2)
          val weftSignal = (((weftSlubSeed ushr 24) and 0x07) - 3) + (if (rowEdge == 0) 2 else -2)
          val isWarpOnTop = ((colBand + rowBand) and 1) == 0
          val weaveSignal = if (isWarpOnTop) warpSignal else weftSignal
          val combined = ((weaveSignal * 7 + fineGrain * 3) / 10)
          val isLight = combined >= 0
          val rgb = if (isLight) 246 else 28
          val alpha = abs(combined).coerceIn(1, 7)
          pixels[y * size + x] = AndroidColor.argb(alpha, rgb, rgb, rgb)
        }
      }
      val bmp = Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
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
