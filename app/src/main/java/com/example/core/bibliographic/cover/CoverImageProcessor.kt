package com.example.core.bibliographic.cover

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.example.core.data.local.media.CoverPlaceholderDetector
import java.io.File
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.serialization.Serializable

@Serializable
data class CoverPerceptualSignature(
  val dHashHorizontal: Long,
  val dHashVertical: Long,
  val aHash: Long,
  val centerDHashHorizontal: Long,
  val coarseLumaPatch: List<Int>,
  val coarseColorGrid: List<Int>,
  val centerLumaPatch: List<Int> = emptyList(),
  val centerColorGrid: List<Int> = emptyList(),
  val centerAHash: Long = 0L,
  val innerArtLumaPatch: List<Int> = emptyList(),
  val innerArtColorGrid: List<Int> = emptyList(),
) {
  val primaryHex: String
    get() = "%016x".format(dHashHorizontal)
}

@Serializable
data class CoverQualityMetrics(
  val nativeWidth: Int,
  val nativeHeight: Int,
  val aspectRatio: Float,
  val resolutionScore: Int,
  val sharpnessScore: Int,
  val artifactPenalty: Int,
  val borderWhitespacePenalty: Int,
  val aspectPenalty: Int,
  val totalQualityScore: Int,
  val isBlurryOrUpscaled: Boolean = false,
  val compositionPenalty: Int = 0,
)

enum class CoverSimilarityVerdict {
  IDENTICAL_OR_RESIZED,
  CROPPED_OR_TONE_SHIFTED,
  DISTINCT,
}

data class CoverSimilarityMatch(
  val verdict: CoverSimilarityVerdict,
  val hashDistance: Int,
  val lumaCorrelation: Float,
  val colorDelta: Float,
) {
  val isDuplicate: Boolean
    get() = verdict != CoverSimilarityVerdict.DISTINCT
}

data class ProcessedCoverAnalysis(
  val isValidCover: Boolean,
  val rejectionReason: String? = null,
  val signature: CoverPerceptualSignature? = null,
  val metrics: CoverQualityMetrics? = null,
)

object CoverImageProcessor {

  private const val MIN_VALID_DIMENSION_PX = 49
  private const val MIN_VALID_ASPECT = 0.30f
  private const val MAX_VALID_ASPECT = 1.85f
  private const val MAX_DECODE_SIDE_PX = 320

  fun analyzeBytes(
    url: String?,
    contentType: String?,
    bytes: ByteArray,
    skipGooglePixelPlaceholderCheck: Boolean = false,
  ): ProcessedCoverAnalysis {
    if (!CoverPlaceholderDetector.isValidImageContentType(contentType)) {
      return ProcessedCoverAnalysis(isValidCover = false, rejectionReason = "invalid_content_type")
    }
    if (bytes.size < CoverPlaceholderDetector.MIN_VALID_BYTES) {
      return ProcessedCoverAnalysis(isValidCover = false, rejectionReason = "tiny_payload")
    }

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth < MIN_VALID_DIMENSION_PX || bounds.outHeight < MIN_VALID_DIMENSION_PX) {
      return ProcessedCoverAnalysis(isValidCover = false, rejectionReason = "dimensions_too_small")
    }
    if (
      CoverPlaceholderDetector.isGoogleHdSmallPlaceholder(
        url = url,
        payloadBytes = bytes.size.toLong(),
        width = bounds.outWidth,
        height = bounds.outHeight,
      )
    ) {
      return ProcessedCoverAnalysis(isValidCover = false, rejectionReason = "google_placeholder")
    }
    val aspect = bounds.outWidth.toFloat() / bounds.outHeight.toFloat().coerceAtLeast(1f)
    if (aspect < MIN_VALID_ASPECT || aspect > MAX_VALID_ASPECT) {
      return ProcessedCoverAnalysis(isValidCover = false, rejectionReason = "extreme_aspect_ratio")
    }

    val sampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, MAX_DECODE_SIDE_PX)
    val opts =
      BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.ARGB_8888
      }
    val bitmap =
      BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        ?: return ProcessedCoverAnalysis(isValidCover = false, rejectionReason = "corrupt_decode")

    return try {
      if (
        !skipGooglePixelPlaceholderCheck &&
          CoverPlaceholderDetector.isGoogleBooksHost(url) &&
          CoverPlaceholderDetector.isKnownGooglePlaceholderBitmap(bitmap)
      ) {
        return ProcessedCoverAnalysis(isValidCover = false, rejectionReason = "google_placeholder")
      }
      analyzeBitmapInternal(
        bitmap = bitmap,
        nativeWidth = bounds.outWidth,
        nativeHeight = bounds.outHeight,
        sampleSize = sampleSize,
      )
    } finally {
      if (!bitmap.isRecycled) {
        bitmap.recycle()
      }
    }
  }

  fun analyzeFile(
    url: String?,
    contentType: String?,
    file: File,
    skipGooglePixelPlaceholderCheck: Boolean = false,
  ): ProcessedCoverAnalysis {
    if (!CoverPlaceholderDetector.isValidImageContentType(contentType)) {
      return ProcessedCoverAnalysis(isValidCover = false, rejectionReason = "invalid_content_type")
    }
    if (!file.exists()) {
      return ProcessedCoverAnalysis(isValidCover = false, rejectionReason = "missing_or_tiny_file")
    }
    val length = file.length()
    if (length < CoverPlaceholderDetector.MIN_VALID_BYTES) {
      return ProcessedCoverAnalysis(isValidCover = false, rejectionReason = "missing_or_tiny_file")
    }

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth < MIN_VALID_DIMENSION_PX || bounds.outHeight < MIN_VALID_DIMENSION_PX) {
      return ProcessedCoverAnalysis(isValidCover = false, rejectionReason = "dimensions_too_small")
    }
    if (
      CoverPlaceholderDetector.isGoogleHdSmallPlaceholder(
        url = url,
        payloadBytes = length,
        width = bounds.outWidth,
        height = bounds.outHeight,
      )
    ) {
      return ProcessedCoverAnalysis(isValidCover = false, rejectionReason = "google_placeholder")
    }
    val aspect = bounds.outWidth.toFloat() / bounds.outHeight.toFloat().coerceAtLeast(1f)
    if (aspect < MIN_VALID_ASPECT || aspect > MAX_VALID_ASPECT) {
      return ProcessedCoverAnalysis(isValidCover = false, rejectionReason = "extreme_aspect_ratio")
    }

    val sampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, MAX_DECODE_SIDE_PX)
    val opts =
      BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.ARGB_8888
      }
    val bitmap =
      BitmapFactory.decodeFile(file.absolutePath, opts)
        ?: return ProcessedCoverAnalysis(isValidCover = false, rejectionReason = "corrupt_decode")

    return try {
      if (
        !skipGooglePixelPlaceholderCheck &&
          CoverPlaceholderDetector.isGoogleBooksHost(url) &&
          CoverPlaceholderDetector.isKnownGooglePlaceholderBitmap(bitmap)
      ) {
        return ProcessedCoverAnalysis(isValidCover = false, rejectionReason = "google_placeholder")
      }
      analyzeBitmapInternal(
        bitmap = bitmap,
        nativeWidth = bounds.outWidth,
        nativeHeight = bounds.outHeight,
        sampleSize = sampleSize,
      )
    } finally {
      if (!bitmap.isRecycled) {
        bitmap.recycle()
      }
    }
  }

  internal fun analyzeBitmapInternal(
    bitmap: Bitmap,
    nativeWidth: Int = bitmap.width,
    nativeHeight: Int = bitmap.height,
    sampleSize: Int = 1,
  ): ProcessedCoverAnalysis {
    if (bitmap.isRecycled || bitmap.width < 16 || bitmap.height < 16) {
      return ProcessedCoverAnalysis(isValidCover = false, rejectionReason = "invalid_bitmap")
    }
    val bw = bitmap.width
    val bh = bitmap.height
    val pixels = IntArray(bw * bh)
    bitmap.getPixels(pixels, 0, bw, 0, 0, bw, bh)

    val luma = FloatArray(bw * bh)
    var chromaSum = 0.0
    var lumaSum = 0.0
    for (i in pixels.indices) {
      val px = pixels[i]
      val r = Color.red(px)
      val g = Color.green(px)
      val b = Color.blue(px)
      val lum = 0.299f * r + 0.587f * g + 0.114f * b
      luma[i] = lum
      lumaSum += lum
      chromaSum += (max(r, max(g, b)) - min(r, min(g, b)))
    }
    val meanLuma = (lumaSum / pixels.size).toFloat()
    var lumaVarSum = 0.0
    for (v in luma) {
      val d = v - meanLuma
      lumaVarSum += d * d
    }
    val lumaStdDev = sqrt((lumaVarSum / pixels.size).coerceAtLeast(0.0)).toFloat()
    val meanChroma = (chromaSum / pixels.size).toFloat()
    if (lumaStdDev < 4.5f && meanChroma < 12f) {
      return ProcessedCoverAnalysis(isValidCover = false, rejectionReason = "blank_or_uniform_image")
    }

    val compositionReport =
      detectNonCoverComposition(
        pixels = pixels,
        luma = luma,
        bw = bw,
        bh = bh,
        aspect = nativeWidth.toFloat() / nativeHeight.toFloat().coerceAtLeast(1f),
      )
    if (compositionReport.rejectionReason != null) {
      return ProcessedCoverAnalysis(
        isValidCover = false,
        rejectionReason = compositionReport.rejectionReason,
      )
    }

    val metrics =
      computeQualityMetrics(
        pixels = pixels,
        luma = luma,
        bw = bw,
        bh = bh,
        nativeWidth = nativeWidth,
        nativeHeight = nativeHeight,
        sampleSize = sampleSize,
        compositionPenalty = compositionReport.penalty,
      )
    val signature =
      computeSignature(
        pixels = pixels,
        luma = luma,
        bw = bw,
        bh = bh,
      )

    return ProcessedCoverAnalysis(
      isValidCover = true,
      rejectionReason = null,
      signature = signature,
      metrics = metrics,
    )
  }

  fun compareSignatures(
    a: CoverPerceptualSignature,
    b: CoverPerceptualSignature,
    aspectA: Float? = null,
    aspectB: Float? = null,
  ): CoverSimilarityMatch {
    val dH = java.lang.Long.bitCount(a.dHashHorizontal xor b.dHashHorizontal)
    val dV = java.lang.Long.bitCount(a.dHashVertical xor b.dHashVertical)
    val dA = java.lang.Long.bitCount(a.aHash xor b.aHash)
    val dCenter = java.lang.Long.bitCount(a.centerDHashHorizontal xor b.centerDHashHorizontal)
    val crossCenterA = java.lang.Long.bitCount(a.centerDHashHorizontal xor b.dHashHorizontal)
    val crossCenterB = java.lang.Long.bitCount(b.centerDHashHorizontal xor a.dHashHorizontal)
    val bestCenterDist = min(dCenter, min(crossCenterA, crossCenterB))

    val crossCenterAHashA =
      if (a.centerAHash != 0L || a.centerLumaPatch.isNotEmpty()) java.lang.Long.bitCount(a.centerAHash xor b.aHash) else 64
    val crossCenterAHashB =
      if (b.centerAHash != 0L || b.centerLumaPatch.isNotEmpty()) java.lang.Long.bitCount(b.centerAHash xor a.aHash) else 64
    val bestCenterAHashDist = min(dA, min(crossCenterAHashA, crossCenterAHashB))

    val lumaCorr = pearsonCorrelation(a.coarseLumaPatch, b.coarseLumaPatch)
    val crossCenterLumaA =
      if (a.centerLumaPatch.isNotEmpty()) pearsonCorrelation(a.centerLumaPatch, b.coarseLumaPatch) else lumaCorr
    val crossCenterLumaB =
      if (b.centerLumaPatch.isNotEmpty()) pearsonCorrelation(b.centerLumaPatch, a.coarseLumaPatch) else lumaCorr
    val bestCenterLumaCorr = max(lumaCorr, max(crossCenterLumaA, crossCenterLumaB))

    val colorDelta = meanColorDistance(a.coarseColorGrid, b.coarseColorGrid)
    val crossColorA =
      if (a.centerColorGrid.isNotEmpty()) meanColorDistance(a.centerColorGrid, b.coarseColorGrid) else colorDelta
    val crossColorB =
      if (b.centerColorGrid.isNotEmpty()) meanColorDistance(b.centerColorGrid, a.coarseColorGrid) else colorDelta
    val bestCenterColorDelta = min(colorDelta, min(crossColorA, crossColorB))

    val chromaDelta = meanChromaDistance(a.coarseColorGrid, b.coarseColorGrid)
    val crossChromaA =
      if (a.centerColorGrid.isNotEmpty()) meanChromaDistance(a.centerColorGrid, b.coarseColorGrid) else chromaDelta
    val crossChromaB =
      if (b.centerColorGrid.isNotEmpty()) meanChromaDistance(b.centerColorGrid, a.coarseColorGrid) else chromaDelta
    val bestCenterChromaDelta = min(chromaDelta, min(crossChromaA, crossChromaB))

    val hasInnerArt = a.innerArtLumaPatch.isNotEmpty() && b.innerArtLumaPatch.isNotEmpty()
    val innerLumaCorr = if (hasInnerArt) pearsonCorrelation(a.innerArtLumaPatch, b.innerArtLumaPatch) else lumaCorr
    val innerColorDelta =
      if (a.innerArtColorGrid.isNotEmpty() && b.innerArtColorGrid.isNotEmpty()) {
        meanColorDistance(a.innerArtColorGrid, b.innerArtColorGrid)
      } else {
        colorDelta
      }
    val innerChromaDelta =
      if (a.innerArtColorGrid.isNotEmpty() && b.innerArtColorGrid.isNotEmpty()) {
        meanChromaDistance(a.innerArtColorGrid, b.innerArtColorGrid)
      } else {
        chromaDelta
      }

    // Detect whether border-cropping cross-alignment actually drove the center match (vs identical framing)
    val bestCrossCenterDist = min(crossCenterA, crossCenterB)
    val bestCrossLumaCorr = max(crossCenterLumaA, crossCenterLumaB)
    val matchedViaCroppedMargin =
      (bestCrossCenterDist < dH && bestCrossLumaCorr >= lumaCorr) ||
        (bestCrossLumaCorr >= lumaCorr + 0.04f)

    val aspectDiff =
      if (aspectA != null && aspectB != null) abs(aspectA - aspectB) else 0f

    val innerMatchesFull =
      !hasInnerArt || (innerLumaCorr >= 0.80f && innerColorDelta <= 34f && innerChromaDelta <= 20f)
    val innerMatchesToneShift =
      !hasInnerArt || (innerLumaCorr >= 0.88f && innerChromaDelta <= 22f)
    val innerMatchesCropOrDirect =
      !hasInnerArt || matchedViaCroppedMargin || (innerLumaCorr >= 0.82f && innerChromaDelta <= 20f)

    val verdict =
      when {
        aspectDiff <= 0.16f &&
          innerMatchesFull &&
          ((dH <= 7 && dV <= 7 && dA <= 7 && lumaCorr >= 0.86f && colorDelta <= 32f && chromaDelta <= 18f) ||
            (dH <= 9 && dA <= 8 && lumaCorr >= 0.90f && colorDelta <= 28f && chromaDelta <= 16f) ||
            (min(dH, dV) <= 6 && max(dH, dV) <= 13 && dA <= 12 && lumaCorr >= 0.97f && innerLumaCorr >= 0.93f && colorDelta <= 12f && innerColorDelta <= 12f && chromaDelta <= 8f)) ->
          CoverSimilarityVerdict.IDENTICAL_OR_RESIZED

        aspectDiff <= 0.18f &&
          ((innerMatchesToneShift && lumaCorr >= 0.92f && chromaDelta <= 22f && colorDelta <= 75f &&
            ((dH <= 6 && dV <= 6 && dA <= 6) ||
              (min(dH, dV) <= 5 && max(dH, dV) <= 22 && dA <= 8 && lumaCorr >= 0.97f && innerLumaCorr >= 0.94f))) ||
            (innerMatchesCropOrDirect &&
              ((bestCenterDist <= 7 && bestCenterAHashDist <= 7 && bestCenterLumaCorr >= 0.88f && bestCenterColorDelta <= 32f && bestCenterChromaDelta <= 18f) ||
                (bestCenterAHashDist <= 5 && bestCenterDist <= 9 && bestCenterLumaCorr >= 0.91f && bestCenterColorDelta <= 30f && bestCenterChromaDelta <= 16f) ||
                (matchedViaCroppedMargin && bestCenterDist <= 13 && bestCenterAHashDist <= 10 && bestCenterLumaCorr >= 0.95f && bestCenterColorDelta <= 14f && bestCenterChromaDelta <= 10f)))) ->
          CoverSimilarityVerdict.CROPPED_OR_TONE_SHIFTED

        else -> CoverSimilarityVerdict.DISTINCT
      }

    return CoverSimilarityMatch(
      verdict = verdict,
      hashDistance = min(min(dH, bestCenterDist), bestCenterAHashDist),
      lumaCorrelation = bestCenterLumaCorr,
      colorDelta = bestCenterColorDelta,
    )
  }

  private fun computeSignature(
    pixels: IntArray,
    luma: FloatArray,
    bw: Int,
    bh: Int,
  ): CoverPerceptualSignature {
    val grid9x8 = sampleLumaGrid(luma, bw, bh, outW = 9, outH = 8, startXFrac = 0f, endXFrac = 1f, startYFrac = 0f, endYFrac = 1f)
    var dHashH = 0L
    var bit = 0
    for (y in 0 until 8) {
      for (x in 0 until 8) {
        val left = grid9x8[y * 9 + x]
        val right = grid9x8[y * 9 + x + 1]
        if (left > right) dHashH = dHashH or (1L shl bit)
        bit++
      }
    }

    val grid8x9 = sampleLumaGrid(luma, bw, bh, outW = 8, outH = 9, startXFrac = 0f, endXFrac = 1f, startYFrac = 0f, endYFrac = 1f)
    var dHashV = 0L
    bit = 0
    for (y in 0 until 8) {
      for (x in 0 until 8) {
        val top = grid8x9[y * 8 + x]
        val bottom = grid8x9[(y + 1) * 8 + x]
        if (top > bottom) dHashV = dHashV or (1L shl bit)
        bit++
      }
    }

    val grid8x8 = sampleLumaGrid(luma, bw, bh, outW = 8, outH = 8, startXFrac = 0f, endXFrac = 1f, startYFrac = 0f, endYFrac = 1f)
    val mean8x8 = grid8x8.average().toFloat()
    var aHash = 0L
    for (i in 0 until 64) {
      if (grid8x8[i] >= mean8x8) aHash = aHash or (1L shl i)
    }

    val center9x8 = sampleLumaGrid(luma, bw, bh, outW = 9, outH = 8, startXFrac = 0.08f, endXFrac = 0.92f, startYFrac = 0.08f, endYFrac = 0.92f)
    var centerHash = 0L
    bit = 0
    for (y in 0 until 8) {
      for (x in 0 until 8) {
        if (center9x8[y * 9 + x] > center9x8[y * 9 + x + 1]) centerHash = centerHash or (1L shl bit)
        bit++
      }
    }

    val normalizedPatch = normalizeLumaPatch(grid8x8)
    val center8x8 = sampleLumaGrid(luma, bw, bh, outW = 8, outH = 8, startXFrac = 0.08f, endXFrac = 0.92f, startYFrac = 0.08f, endYFrac = 0.92f)
    val centerMean8x8 = center8x8.average().toFloat()
    var centerAHash = 0L
    for (i in 0 until 64) {
      if (center8x8[i] >= centerMean8x8) centerAHash = centerAHash or (1L shl i)
    }
    val centerNormalizedPatch = normalizeLumaPatch(center8x8)

    val colorGrid = sampleColorGrid4x4(pixels, bw, bh)
    val centerColorGrid = sampleColorGrid4x4(pixels, bw, bh, startXFrac = 0.08f, endXFrac = 0.92f, startYFrac = 0.08f, endYFrac = 0.92f)
    val innerArt8x8 = sampleLumaGrid(luma, bw, bh, outW = 8, outH = 8, startXFrac = 0.18f, endXFrac = 0.82f, startYFrac = 0.24f, endYFrac = 0.78f)
    val innerArtNormalizedPatch = normalizeLumaPatch(innerArt8x8)
    val innerArtColorGrid = sampleColorGrid4x4(pixels, bw, bh, startXFrac = 0.18f, endXFrac = 0.82f, startYFrac = 0.24f, endYFrac = 0.78f)

    return CoverPerceptualSignature(
      dHashHorizontal = dHashH,
      dHashVertical = dHashV,
      aHash = aHash,
      centerDHashHorizontal = centerHash,
      coarseLumaPatch = normalizedPatch,
      coarseColorGrid = colorGrid,
      centerLumaPatch = centerNormalizedPatch,
      centerColorGrid = centerColorGrid,
      centerAHash = centerAHash,
      innerArtLumaPatch = innerArtNormalizedPatch,
      innerArtColorGrid = innerArtColorGrid,
    )
  }

  private fun normalizeLumaPatch(grid: FloatArray): List<Int> {
    if (grid.isEmpty()) return emptyList()
    val mean = grid.average().toFloat()
    var varSum = 0f
    for (v in grid) {
      val d = v - mean
      varSum += d * d
    }
    val std = sqrt((varSum / grid.size.toFloat()).coerceAtLeast(1e-4f))
    return grid.map { v ->
      (((v - mean) / std) * 40f).roundToInt().coerceIn(-127, 127)
    }
  }

  private fun computeQualityMetrics(
    pixels: IntArray,
    luma: FloatArray,
    bw: Int,
    bh: Int,
    nativeWidth: Int,
    nativeHeight: Int,
    sampleSize: Int,
    compositionPenalty: Int = 0,
  ): CoverQualityMetrics {
    val area = nativeWidth.toDouble() * nativeHeight.toDouble()
    val minSide = min(nativeWidth, nativeHeight)
    val areaLogScore =
      ((ln(area.coerceAtLeast(2400.0)) - ln(2400.0)) / (ln(1_100_000.0) - ln(2400.0)) * 38.0)
        .roundToInt()
        .coerceIn(0, 38)
    val resolutionScore =
      if (minSide < 120) min(areaLogScore, 10) else areaLogScore

    // Edge acuity & Laplacian sharpness (comparing step-1 vs coarse step-4 gradients detects upscaled blur)
    var step1GradientSum = 0.0
    var step4GradientSum = 0.0
    var laplacianSum = 0.0
    var edgeLapSum = 0.0
    var edgeSamples = 0
    var gradSamples = 0
    var step4Samples = 0

    for (y in 1 until bh - 1) {
      val row = y * bw
      for (x in 1 until bw - 1) {
        val c = luma[row + x]
        val gx = abs(luma[row + x + 1] - c)
        val gy = abs(luma[row + bw + x] - c)
        val g1 = gx + gy
        step1GradientSum += g1
        val lap = abs(4f * c - luma[row + x - 1] - luma[row + x + 1] - luma[row - bw + x] - luma[row + bw + x])
        laplacianSum += lap
        if (g1 >= 12f) {
          edgeLapSum += lap
          edgeSamples++
        }
        gradSamples++

        if (x + 4 < bw && y + 4 < bh) {
          step4GradientSum += (abs(luma[row + x + 4] - c) + abs(luma[row + 4 * bw + x] - c))
          step4Samples++
        }
      }
    }

    val meanStep1 = if (gradSamples > 0) (step1GradientSum / gradSamples).toFloat() else 0f
    val meanStep4 = if (step4Samples > 0) (step4GradientSum / step4Samples).toFloat() else 0f
    val meanLap = if (gradSamples > 0) (laplacianSum / gradSamples).toFloat() else 0f
    val meanEdgeLap = if (edgeSamples > 0) (edgeLapSum / edgeSamples).toFloat() else 0f
    val fineToCoarseRatio = if (meanStep4 > 1f) meanStep1 / meanStep4 else 1f
    val hasRazorSharpEdges = edgeSamples >= 16 && meanEdgeLap >= 30f

    val isBlurryOrUpscaled =
      nativeWidth >= 280 &&
        !hasRazorSharpEdges &&
        ((meanStep1 < 3.4f && fineToCoarseRatio < 0.42f) || meanLap < 2.2f)

    val rawSharpness =
      ((meanStep1 * 2.1f) + (meanLap * 1.4f)).roundToInt().coerceIn(0, 32)
    val sharpnessScore =
      if (isBlurryOrUpscaled) (rawSharpness / 3).coerceAtMost(8) else rawSharpness

    // 8x8 JPEG block boundary discontinuity penalty (at sampleSize=1 -> 8x8 grid; at sampleSize=2 -> 4x4 grid)
    var artifactPenalty = 0
    if ((sampleSize == 1 || sampleSize == 2) && bw >= 64 && bh >= 64) {
      val blockMask = if (sampleSize == 1) 7 else 3
      val gridMod = blockMask
      val midMod = if (sampleSize == 1) 3 else 1
      val startOffset = if (sampleSize == 1) 5 else 2
      val minCross = if (sampleSize == 1) 1.6 else 0.75
      val minExcessFloor = if (sampleSize == 1) 40.0 else 16.0
      var gridStepExcess = 0.0
      var gridSamples = 0
      var midStepExcess = 0.0
      var midSamples = 0
      for (y in 4 until bh - 4 step 2) {
        val row = y * bw
        for (x in startOffset until bw - 6) {
          val mod = x and blockMask
          if (mod == gridMod || mod == midMod) {
            val cross = abs(luma[row + x + 1] - luma[row + x]).toDouble()
            val neighborMean =
              (abs(luma[row + x] - luma[row + x - 1]) + abs(luma[row + x + 2] - luma[row + x + 1])) * 0.5
            if (cross >= minCross && cross > neighborMean * 1.45) {
              val excess = cross - neighborMean
              if (mod == gridMod) {
                gridStepExcess += excess
                gridSamples++
              } else {
                midStepExcess += excess
                midSamples++
              }
            }
          }
        }
      }
      for (x in 4 until bw - 4 step 2) {
        for (y in startOffset until bh - 6) {
          val mod = y and blockMask
          if (mod == gridMod || mod == midMod) {
            val cross = abs(luma[(y + 1) * bw + x] - luma[y * bw + x]).toDouble()
            val neighborMean =
              (abs(luma[y * bw + x] - luma[(y - 1) * bw + x]) + abs(luma[(y + 2) * bw + x] - luma[(y + 1) * bw + x])) * 0.5
            if (cross >= minCross && cross > neighborMean * 1.45) {
              val excess = cross - neighborMean
              if (mod == gridMod) {
                gridStepExcess += excess
                gridSamples++
              } else {
                midStepExcess += excess
                midSamples++
              }
            }
          }
        }
      }
      if (gridSamples >= 24 && gridStepExcess > midStepExcess * 1.35 + minExcessFloor) {
        val ratio = gridStepExcess / midStepExcess.coerceAtLeast(15.0)
        artifactPenalty = ((ratio - 1.25) * 14.0).roundToInt().coerceIn(8, 26)
      }
    }

    // Excessive uniform light scanner border / padding penalty (only for white/off-white margins)
    val cornerPx = pixels[0]
    val cr = Color.red(cornerPx)
    val cg = Color.green(cornerPx)
    val cb = Color.blue(cornerPx)
    val cornerChroma = max(cr, max(cg, cb)) - min(cr, min(cg, cb))
    val isLightScannerMargin = cr >= 210 && cg >= 210 && cb >= 210 && cornerChroma <= 24
    val borderWhitespacePenalty =
      if (isLightScannerMargin) {
        val marginX = max(2, (bw * 0.07f).toInt())
        val marginY = max(2, (bh * 0.07f).toInt())
        var borderTotal = 0
        var borderUniform = 0
        for (y in 0 until bh) {
          val isOuterY = y < marginY || y >= bh - marginY
          val row = y * bw
          for (x in 0 until bw) {
            if (isOuterY || x < marginX || x >= bw - marginX) {
              borderTotal++
              val px = pixels[row + x]
              val d = abs(Color.red(px) - cr) + abs(Color.green(px) - cg) + abs(Color.blue(px) - cb)
              if (d <= 24) borderUniform++
            }
          }
        }
        val uniformBorderRatio = if (borderTotal > 0) borderUniform.toFloat() / borderTotal.toFloat() else 0f
        when {
          uniformBorderRatio >= 0.94f -> 18
          uniformBorderRatio >= 0.86f -> 11
          else -> 0
        }
      } else {
        0
      }

    val aspect = nativeWidth.toFloat() / nativeHeight.toFloat().coerceAtLeast(1f)
    val aspectPenalty =
      when {
        aspect in 0.56f..0.78f -> 0
        aspect in 0.48f..0.88f -> 6
        else -> 18
      }

    val blurExtraPenalty = if (isBlurryOrUpscaled) 18 else 0
    val rawScore =
      20 + resolutionScore + sharpnessScore - artifactPenalty - borderWhitespacePenalty - aspectPenalty - blurExtraPenalty - compositionPenalty
    val totalQualityScore = rawScore.coerceIn(0, 100)

    return CoverQualityMetrics(
      nativeWidth = nativeWidth,
      nativeHeight = nativeHeight,
      aspectRatio = aspect,
      resolutionScore = resolutionScore,
      sharpnessScore = sharpnessScore,
      artifactPenalty = artifactPenalty,
      borderWhitespacePenalty = borderWhitespacePenalty,
      aspectPenalty = aspectPenalty,
      totalQualityScore = totalQualityScore,
      isBlurryOrUpscaled = isBlurryOrUpscaled,
      compositionPenalty = compositionPenalty,
    )
  }

  private data class NonCoverCompositionReport(
    val rejectionReason: String? = null,
    val penalty: Int = 0,
  )

  private data class LineFitMetrics(
    val count: Int,
    val slope: Float,
    val r2: Float,
    val meanCoord: Float,
  )

  private fun detectNonCoverComposition(
    pixels: IntArray,
    luma: FloatArray,
    bw: Int,
    bh: Int,
    aspect: Float,
  ): NonCoverCompositionReport {
    if (bw < 32 || bh < 32) return NonCoverCompositionReport()

    val screenshotReport = detectScreenshotOrCollage(pixels, luma, bw, bh, aspect)
    if (screenshotReport != null) {
      return NonCoverCompositionReport(rejectionReason = screenshotReport)
    }

    return detectPerspectiveMockupOrStudio(pixels, luma, bw, bh)
  }

  private fun detectScreenshotOrCollage(
    pixels: IntArray,
    luma: FloatArray,
    bw: Int,
    bh: Int,
    aspect: Float,
  ): String? {
    // 1. Check uniform top/bottom chrome strips with crisp full-width horizontal boundary dividers
    val topLimit = max(3, (bh * 0.09f).toInt())
    val bottomStart = min(bh - 3, (bh * 0.89f).toInt())

    fun rowStdDev(y: Int): Float {
      val off = y * bw
      var sum = 0.0
      for (x in 0 until bw) sum += luma[off + x]
      val mean = (sum / bw).toFloat()
      var varSum = 0.0
      for (x in 0 until bw) {
        val d = luma[off + x] - mean
        varSum += d * d
      }
      return sqrt((varSum / bw).coerceAtLeast(0.0)).toFloat()
    }

    fun horizontalDividerFraction(y: Int): Float {
      if (y <= 0 || y >= bh) return 0f
      val prev = (y - 1) * bw
      val curr = y * bw
      var pos = 0
      var neg = 0
      for (x in 0 until bw) {
        val diff = luma[curr + x] - luma[prev + x]
        if (diff >= 10f) pos++ else if (diff <= -10f) neg++
      }
      return max(pos, neg).toFloat() / bw.toFloat()
    }

    var uniformTopRows = 0
    for (y in 0 until topLimit) {
      if (rowStdDev(y) <= 16f) uniformTopRows++
    }
    var hasTopDivider = false
    for (y in max(2, topLimit - 2)..min(bh - 4, topLimit + (bh * 0.05f).toInt())) {
      if (horizontalDividerFraction(y) >= 0.78f) {
        hasTopDivider = true
        break
      }
    }
    val hasTopChrome = (uniformTopRows.toFloat() / topLimit.toFloat()) >= 0.65f && hasTopDivider

    val bottomCount = (bh - bottomStart).coerceAtLeast(1)
    var uniformBottomRows = 0
    for (y in bottomStart until bh) {
      if (rowStdDev(y) <= 18f) uniformBottomRows++
    }
    var hasBottomDivider = false
    for (y in max(3, bottomStart - (bh * 0.04f).toInt())..min(bh - 2, bottomStart + 2)) {
      if (horizontalDividerFraction(y) >= 0.78f) {
        hasBottomDivider = true
        break
      }
    }
    val hasBottomChrome = (uniformBottomRows.toFloat() / bottomCount.toFloat()) >= 0.65f && hasBottomDivider

    // 2. Count stacked full-width UI card dividers in the inner band
    var feedDividers = 0
    var lastDividerY = -bh
    val minSpacing = max(4, (bh * 0.07f).toInt())
    for (y in (bh * 0.14f).toInt() until (bh * 0.86f).toInt()) {
      if (y - lastDividerY >= minSpacing && horizontalDividerFraction(y) >= 0.80f) {
        feedDividers++
        lastDividerY = y
      }
    }

    // 3. Detect multi-cell textured photo/avatar/video grid collages (2x2, 2x3, 3x2, 3x3)
    val marginX = max(2, (bw * 0.04f).toInt())
    val marginYTop = max(2, (bh * 0.09f).toInt())
    val marginYBot = min(bh - 2, (bh * 0.91f).toInt())
    val innerW = (bw - marginX * 2).coerceAtLeast(16)
    val innerH = (marginYBot - marginYTop).coerceAtLeast(16)

    val seamRadiusX = max(6, bw / 14)
    val seamRadiusY = max(6, bh / 14)

    fun hasVerticalSeam(colX: Int): Boolean {
      var bestScore = 0f
      for (dx in -seamRadiusX..seamRadiusX) {
        val x = (colX + dx).coerceIn(2, bw - 3)
        var stepMatches = 0
        var uniformGutter = 0
        for (y in marginYTop until marginYBot) {
          val c = luma[y * bw + x]
          val l = luma[y * bw + x - 1]
          val r = luma[y * bw + x + 1]
          if (abs(r - l) >= 12f || (abs(c - l) >= 8f && abs(c - r) >= 8f)) stepMatches++
          if (abs(c - luma[max(marginYTop, y - 1) * bw + x]) <= 6f) uniformGutter++
        }
        val stepFrac = stepMatches.toFloat() / innerH.toFloat()
        val unifFrac = uniformGutter.toFloat() / innerH.toFloat()
        bestScore = max(bestScore, max(stepFrac, if (unifFrac >= 0.86f && stepFrac >= 0.58f) 0.78f else 0f))
      }
      return bestScore >= 0.68f
    }

    fun hasHorizontalSeam(rowY: Int): Boolean {
      var bestScore = 0f
      for (dy in -seamRadiusY..seamRadiusY) {
        val y = (rowY + dy).coerceIn(2, bh - 3)
        var stepMatches = 0
        var uniformGutter = 0
        for (x in marginX until bw - marginX) {
          val c = luma[y * bw + x]
          val u = luma[(y - 1) * bw + x]
          val d = luma[(y + 1) * bw + x]
          if (abs(d - u) >= 12f || (abs(c - u) >= 8f && abs(c - d) >= 8f)) stepMatches++
          if (abs(c - luma[y * bw + max(marginX, x - 1)]) <= 6f) uniformGutter++
        }
        val stepFrac = stepMatches.toFloat() / innerW.toFloat()
        val unifFrac = uniformGutter.toFloat() / innerW.toFloat()
        bestScore = max(bestScore, max(stepFrac, if (unifFrac >= 0.86f && stepFrac >= 0.58f) 0.78f else 0f))
      }
      return bestScore >= 0.68f
    }

    var hasTexturedGridCollage = false
    var hasGridLines = false
    val gridConfigs = listOf(2 to 2, 3 to 2, 2 to 3, 3 to 3)
    for ((cols, rows) in gridConfigs) {
      val vOk = (1 until cols).all { c -> hasVerticalSeam(marginX + (innerW * c) / cols) }
      val hOk = (1 until rows).all { r -> hasHorizontalSeam(marginYTop + (innerH * r) / rows) }
      if (!vOk || !hOk) continue
      hasGridLines = true

      var texturedCells = 0
      val cellMeans = mutableListOf<Float>()
      val cellColorMeans = mutableListOf<FloatArray>()
      for (r in 0 until rows) {
        val y0 = marginYTop + (innerH * r) / rows + 2
        val y1 = marginYTop + (innerH * (r + 1)) / rows - 2
        if (y1 <= y0 + 2) continue
        for (c in 0 until cols) {
          val x0 = marginX + (innerW * c) / cols + 2
          val x1 = marginX + (innerW * (c + 1)) / cols - 2
          if (x1 <= x0 + 2) continue
          var sumL = 0.0
          var sumR = 0.0
          var sumG = 0.0
          var sumB = 0.0
          var cnt = 0
          for (py in y0 until y1) {
            val rowOff = py * bw
            for (px in x0 until x1) {
              sumL += luma[rowOff + px]
              val pxVal = pixels[rowOff + px]
              sumR += Color.red(pxVal)
              sumG += Color.green(pxVal)
              sumB += Color.blue(pxVal)
              cnt++
            }
          }
          if (cnt == 0) continue
          val meanL = (sumL / cnt).toFloat()
          var varL = 0.0
          for (py in y0 until y1) {
            val rowOff = py * bw
            for (px in x0 until x1) {
              val d = luma[rowOff + px] - meanL
              varL += d * d
            }
          }
          val stdL = sqrt((varL / cnt).coerceAtLeast(0.0)).toFloat()
          if (stdL >= 13.5f) texturedCells++
          cellMeans.add(meanL)
          cellColorMeans.add(
            floatArrayOf(
              (sumR / cnt).toFloat(),
              (sumG / cnt).toFloat(),
              (sumB / cnt).toFloat(),
            )
          )
        }
      }
      val totalCells = rows * cols
      var cellDiffSum = 0.0
      var cellPairs = 0
      for (i in 0 until cellColorMeans.size) {
        for (j in i + 1 until cellColorMeans.size) {
          val a = cellColorMeans[i]
          val b = cellColorMeans[j]
          cellDiffSum += (abs(a[0] - b[0]) + abs(a[1] - b[1]) + abs(a[2] - b[2])) / 3.0
          cellPairs++
        }
      }
      val meanCellDiff = if (cellPairs > 0) (cellDiffSum / cellPairs).toFloat() else 0f
      if (texturedCells >= max(3, (totalCells * 2) / 3) && meanCellDiff >= 12f) {
        hasTexturedGridCollage = true
        break
      }
    }

    return when {
      hasTexturedGridCollage -> "screenshot_or_collage"
      hasTopChrome && hasBottomChrome && (aspect <= 0.68f || feedDividers >= 2 || hasGridLines) ->
        "screenshot_or_collage"
      (hasTopChrome || hasBottomChrome) && feedDividers >= 3 && (aspect <= 0.70f || hasGridLines) ->
        "screenshot_or_collage"
      else -> null
    }
  }

  private fun detectPerspectiveMockupOrStudio(
    pixels: IntArray,
    luma: FloatArray,
    bw: Int,
    bh: Int,
  ): NonCoverCompositionReport {
    fun patchRgb(x0: Int, y0: Int, x1: Int, y1: Int): IntArray {
      var r = 0L
      var g = 0L
      var b = 0L
      var count = 0
      for (y in y0 until y1) {
        val row = y * bw
        for (x in x0 until x1) {
          val p = pixels[row + x]
          r += Color.red(p)
          g += Color.green(p)
          b += Color.blue(p)
          count++
        }
      }
      val n = count.coerceAtLeast(1)
      return intArrayOf((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
    }

    val corners =
      listOf(
        patchRgb(0, 0, min(3, bw), min(3, bh)),
        patchRgb(max(0, bw - 3), 0, bw, min(3, bh)),
        patchRgb(0, max(0, bh - 3), min(3, bw), bh),
        patchRgb(max(0, bw - 3), max(0, bh - 3), bw, bh),
      )

    fun isStudioNeutral(rgb: IntArray): Boolean {
      val lum = 0.299f * rgb[0] + 0.587f * rgb[1] + 0.114f * rgb[2]
      val chroma = max(rgb[0], max(rgb[1], rgb[2])) - min(rgb[0], min(rgb[1], rgb[2]))
      return lum >= 165f && chroma <= 34
    }

    val studioCorners = corners.filter(::isStudioNeutral)
    if (studioCorners.size < 3) {
      return NonCoverCompositionReport()
    }
    val bgR = studioCorners.map { it[0] }.average().toInt()
    val bgG = studioCorners.map { it[1] }.average().toInt()
    val bgB = studioCorners.map { it[2] }.average().toInt()
    val bgLuma = 0.299f * bgR + 0.587f * bgG + 0.114f * bgB

    fun isBackgroundPx(x: Int, y: Int): Boolean {
      val p = pixels[y * bw + x]
      val d = abs(Color.red(p) - bgR) + abs(Color.green(p) - bgG) + abs(Color.blue(p) - bgB)
      return d <= 36
    }

    fun fitLine(points: List<Pair<Float, Float>>): LineFitMetrics {
      val n = points.size
      if (n < 5) return LineFitMetrics(n, 0f, 0f, 0f)
      var sx = 0.0
      var sy = 0.0
      for ((x, y) in points) {
        sx += x
        sy += y
      }
      val mx = sx / n
      val my = sy / n
      var num = 0.0
      var denX = 0.0
      var denY = 0.0
      for ((x, y) in points) {
        val dx = x - mx
        val dy = y - my
        num += dx * dy
        denX += dx * dx
        denY += dy * dy
      }
      if (denX < 1e-3) return LineFitMetrics(n, 0f, 0f, my.toFloat())
      val slope = (num / denX).toFloat()
      val r2 = if (denY < 1e-3) 1f else ((num * num) / (denX * denY)).toFloat().coerceIn(0f, 1f)
      return LineFitMetrics(n, slope, r2, my.toFloat())
    }

    val leftPts = mutableListOf<Pair<Float, Float>>()
    val rightPts = mutableListOf<Pair<Float, Float>>()
    val yStep = max(1, bh / 28)
    for (y in (bh * 0.18f).toInt()..(bh * 0.82f).toInt() step yStep) {
      var lx = -1
      for (x in 0 until (bw * 0.45f).toInt()) {
        if (!isBackgroundPx(x, y)) {
          lx = x
          break
        }
      }
      if (lx in 1 until (bw * 0.42f).toInt()) {
        leftPts.add(y.toFloat() to lx.toFloat())
      }
      var rx = -1
      for (x in bw - 1 downTo (bw * 0.55f).toInt()) {
        if (!isBackgroundPx(x, y)) {
          rx = x
          break
        }
      }
      if (rx > (bw * 0.58f).toInt() && rx < bw - 1) {
        rightPts.add(y.toFloat() to rx.toFloat())
      }
    }

    val topPts = mutableListOf<Pair<Float, Float>>()
    val botPts = mutableListOf<Pair<Float, Float>>()
    val xStep = max(1, bw / 24)
    for (x in (bw * 0.20f).toInt()..(bw * 0.80f).toInt() step xStep) {
      var ty = -1
      for (y in 0 until (bh * 0.45f).toInt()) {
        if (!isBackgroundPx(x, y)) {
          ty = y
          break
        }
      }
      if (ty in 1 until (bh * 0.42f).toInt()) {
        topPts.add(x.toFloat() to ty.toFloat())
      }
      var by = -1
      for (y in bh - 1 downTo (bh * 0.55f).toInt()) {
        if (!isBackgroundPx(x, y)) {
          by = y
          break
        }
      }
      if (by > (bh * 0.58f).toInt() && by < bh - 1) {
        botPts.add(x.toFloat() to by.toFloat())
      }
    }

    val leftFit = fitLine(leftPts)
    val rightFit = fitLine(rightPts)
    val topFit = fitLine(topPts)
    val botFit = fitLine(botPts)

    val hasLeftInset = leftFit.count >= 8 && leftFit.meanCoord >= bw * 0.045f
    val hasRightInset = rightFit.count >= 8 && rightFit.meanCoord <= bw * 0.955f
    val hasTopInset = topFit.count >= 7 && topFit.meanCoord >= bh * 0.035f
    val hasBotInset = botFit.count >= 7 && botFit.meanCoord <= bh * 0.965f
    val insetSidesCount =
      (if (hasLeftInset) 1 else 0) +
        (if (hasRightInset) 1 else 0) +
        (if (hasTopInset) 1 else 0) +
        (if (hasBotInset) 1 else 0)

    if (insetSidesCount < 2) {
      return NonCoverCompositionReport()
    }

    val strongTopTilt = topFit.count >= 8 && topFit.r2 >= 0.78f && abs(topFit.slope) >= 0.045f
    val strongBotTilt = botFit.count >= 8 && botFit.r2 >= 0.78f && abs(botFit.slope) >= 0.045f
    val strongLeftTilt = leftFit.count >= 8 && leftFit.r2 >= 0.78f && abs(leftFit.slope) >= 0.040f
    val strongRightTilt = rightFit.count >= 8 && rightFit.r2 >= 0.78f && abs(rightFit.slope) >= 0.040f
    val hasPerspectiveConvergence =
      (topFit.count >= 8 && botFit.count >= 8 && topFit.r2 >= 0.72f && botFit.r2 >= 0.72f &&
        abs(topFit.slope - botFit.slope) >= 0.055f) ||
        (leftFit.count >= 8 && rightFit.count >= 8 && leftFit.r2 >= 0.72f && rightFit.r2 >= 0.72f &&
          abs(leftFit.slope - rightFit.slope) >= 0.048f)

    // Detect shaded 3D spine flap + soft drop-shadow skirt beneath foreground hull
    var hasBottomShadowSkirt = false
    if (hasBotInset) {
      val maxBotY = botPts.maxOfOrNull { it.second.toInt() } ?: (bh - 1)
      val skirtStart = max(0, maxBotY - (bh * 0.06f).toInt())
      val skirtEnd = min(bh - 1, maxBotY + (bh * 0.08f).toInt())
      if (skirtEnd > skirtStart + 3) {
        var gradCount = 0
        for (y in skirtStart until skirtEnd) {
          var rowSum = 0.0
          var rowCnt = 0
          for (x in (bw * 0.25f).toInt() until (bw * 0.75f).toInt()) {
            rowSum += luma[y * bw + x]
            rowCnt++
          }
          val rowMean = (rowSum / rowCnt.coerceAtLeast(1)).toFloat()
          if (rowMean in (bgLuma - 65f)..(bgLuma - 10f)) {
            gradCount++
          }
        }
        hasBottomShadowSkirt = gradCount >= 2
      }
    }

    var hasShadedSideSpine = false
    if (hasLeftInset && leftFit.meanCoord < bw * 0.35f) {
      val spineStartX = leftFit.meanCoord.toInt().coerceIn(2, bw - 12)
      val spineEndX = (spineStartX + max(3, (bw * 0.07f).toInt())).coerceAtMost(bw - 4)
      val faceStartX = (spineEndX + max(3, (bw * 0.05f).toInt())).coerceAtMost(bw - 2)
      val faceEndX = (bw * 0.70f).toInt().coerceAtLeast(faceStartX + 2)
      var spineSum = 0.0
      var spineCnt = 0
      var faceSum = 0.0
      var faceCnt = 0
      for (y in (bh * 0.25f).toInt() until (bh * 0.75f).toInt()) {
        val row = y * bw
        for (x in spineStartX until spineEndX) {
          spineSum += luma[row + x]
          spineCnt++
        }
        for (x in faceStartX until faceEndX) {
          faceSum += luma[row + x]
          faceCnt++
        }
      }
      val spineMean = if (spineCnt > 0) (spineSum / spineCnt).toFloat() else bgLuma
      val faceMean = if (faceCnt > 0) (faceSum / faceCnt).toFloat() else bgLuma
      if (spineMean < bgLuma - 35f && faceMean - spineMean >= 24f) {
        hasShadedSideSpine = true
      }
    }

    val tiltedEdgeCount =
      (if (strongTopTilt) 1 else 0) +
        (if (strongBotTilt) 1 else 0) +
        (if (strongLeftTilt) 1 else 0) +
        (if (strongRightTilt) 1 else 0)

    return when {
      insetSidesCount >= 2 && (hasPerspectiveConvergence || tiltedEdgeCount >= 2) ->
        NonCoverCompositionReport(rejectionReason = "perspective_mockup")
      insetSidesCount >= 3 && tiltedEdgeCount >= 1 && (hasShadedSideSpine || hasBottomShadowSkirt) ->
        NonCoverCompositionReport(rejectionReason = "perspective_mockup")
      insetSidesCount >= 3 && hasShadedSideSpine && hasBottomShadowSkirt ->
        NonCoverCompositionReport(rejectionReason = "perspective_mockup")
      insetSidesCount >= 3 && (hasShadedSideSpine || hasBottomShadowSkirt) ->
        NonCoverCompositionReport(penalty = 26)
      else -> NonCoverCompositionReport()
    }
  }

  private fun sampleLumaGrid(
    luma: FloatArray,
    bw: Int,
    bh: Int,
    outW: Int,
    outH: Int,
    startXFrac: Float,
    endXFrac: Float,
    startYFrac: Float,
    endYFrac: Float,
  ): FloatArray {
    val result = FloatArray(outW * outH)
    val spanX = (endXFrac - startXFrac) * bw
    val spanY = (endYFrac - startYFrac) * bh
    val offX = startXFrac * bw
    val offY = startYFrac * bh

    for (gy in 0 until outH) {
      val y0 = (offY + (gy.toFloat() / outH) * spanY).toInt().coerceIn(0, bh - 1)
      val y1 = (offY + ((gy + 1).toFloat() / outH) * spanY).toInt().coerceIn(y0 + 1, bh)
      for (gx in 0 until outW) {
        val x0 = (offX + (gx.toFloat() / outW) * spanX).toInt().coerceIn(0, bw - 1)
        val x1 = (offX + ((gx + 1).toFloat() / outW) * spanX).toInt().coerceIn(x0 + 1, bw)
        var sum = 0.0
        var count = 0
        for (py in y0 until y1) {
          val row = py * bw
          for (px in x0 until x1) {
            sum += luma[row + px]
            count++
          }
        }
        result[gy * outW + gx] = if (count > 0) (sum / count).toFloat() else 0f
      }
    }
    return result
  }

  private fun sampleColorGrid4x4(
    pixels: IntArray,
    bw: Int,
    bh: Int,
    startXFrac: Float = 0f,
    endXFrac: Float = 1f,
    startYFrac: Float = 0f,
    endYFrac: Float = 1f,
  ): List<Int> {
    val result = ArrayList<Int>(16)
    val spanX = (endXFrac - startXFrac) * bw
    val spanY = (endYFrac - startYFrac) * bh
    val offX = startXFrac * bw
    val offY = startYFrac * bh
    for (gy in 0 until 4) {
      val y0 = (offY + (gy.toFloat() / 4f) * spanY).toInt().coerceIn(0, bh - 1)
      val y1 = (offY + ((gy + 1).toFloat() / 4f) * spanY).toInt().coerceIn(y0 + 1, bh)
      for (gx in 0 until 4) {
        val x0 = (offX + (gx.toFloat() / 4f) * spanX).toInt().coerceIn(0, bw - 1)
        val x1 = (offX + ((gx + 1).toFloat() / 4f) * spanX).toInt().coerceIn(x0 + 1, bw)
        var rSum = 0L
        var gSum = 0L
        var bSum = 0L
        var count = 0
        for (py in y0 until y1) {
          val row = py * bw
          for (px in x0 until x1) {
            val c = pixels[row + px]
            rSum += Color.red(c)
            gSum += Color.green(c)
            bSum += Color.blue(c)
            count++
          }
        }
        val safeCount = count.coerceAtLeast(1)
        val r = (rSum / safeCount).toInt().coerceIn(0, 255)
        val g = (gSum / safeCount).toInt().coerceIn(0, 255)
        val b = (bSum / safeCount).toInt().coerceIn(0, 255)
        result.add((r shl 16) or (g shl 8) or b)
      }
    }
    return result
  }

  private fun pearsonCorrelation(a: List<Int>, b: List<Int>): Float {
    val n = min(a.size, b.size)
    if (n == 0) return 0f
    var sumA = 0.0
    var sumB = 0.0
    for (i in 0 until n) {
      sumA += a[i]
      sumB += b[i]
    }
    val meanA = sumA / n
    val meanB = sumB / n
    var num = 0.0
    var denA = 0.0
    var denB = 0.0
    for (i in 0 until n) {
      val da = a[i] - meanA
      val db = b[i] - meanB
      num += da * db
      denA += da * da
      denB += db * db
    }
    val denom = sqrt(denA * denB)
    return if (denom > 1e-6) (num / denom).toFloat().coerceIn(-1f, 1f) else 0f
  }

  private fun meanColorDistance(a: List<Int>, b: List<Int>): Float {
    val n = min(a.size, b.size)
    if (n == 0) return 255f
    var total = 0.0
    for (i in 0 until n) {
      val cA = a[i]
      val cB = b[i]
      val dr = abs(((cA shr 16) and 0xFF) - ((cB shr 16) and 0xFF))
      val dg = abs(((cA shr 8) and 0xFF) - ((cB shr 8) and 0xFF))
      val db = abs((cA and 0xFF) - (cB and 0xFF))
      total += (dr + dg + db) / 3.0
    }
    return (total / n).toFloat()
  }

  private fun meanChromaDistance(a: List<Int>, b: List<Int>): Float {
    val n = min(a.size, b.size)
    if (n == 0) return 255f
    var total = 0.0
    for (i in 0 until n) {
      val cA = a[i]
      val rA = (cA shr 16) and 0xFF
      val gA = (cA shr 8) and 0xFF
      val bA = cA and 0xFF
      val lumA = 0.299f * rA + 0.587f * gA + 0.114f * bA

      val cB = b[i]
      val rB = (cB shr 16) and 0xFF
      val gB = (cB shr 8) and 0xFF
      val bB = cB and 0xFF
      val lumB = 0.299f * rB + 0.587f * gB + 0.114f * bB

      val dCr = abs((rA - lumA) - (rB - lumB))
      val dCg = abs((gA - lumA) - (gB - lumB))
      val dCb = abs((bA - lumA) - (bB - lumB))
      total += (dCr + dCg + dCb) / 3.0
    }
    return (total / n).toFloat()
  }

  private fun computeSampleSize(width: Int, height: Int, targetMaxDim: Int): Int {
    var sample = 1
    while ((width / sample) > targetMaxDim * 2 || (height / sample) > targetMaxDim * 2) {
      sample *= 2
    }
    return sample
  }
}
