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

    val metrics =
      computeQualityMetrics(
        pixels = pixels,
        luma = luma,
        bw = bw,
        bh = bh,
        nativeWidth = nativeWidth,
        nativeHeight = nativeHeight,
        sampleSize = sampleSize,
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
      20 + resolutionScore + sharpnessScore - artifactPenalty - borderWhitespacePenalty - aspectPenalty - blurExtraPenalty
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
    )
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
