package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.test.core.app.ApplicationProvider
import com.example.core.bibliographic.cover.CoverImageProcessor
import com.example.core.bibliographic.cover.CoverIntelligenceEngine
import com.example.core.bibliographic.cover.CoverInspectionOutcome
import com.example.core.bibliographic.cover.CoverSimilarityVerdict
import com.example.core.bibliographic.domain.CoverRanker
import com.example.core.model.CoverCandidate
import com.example.core.model.MetadataSource
import com.example.core.model.SearchEditionCandidate
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CoverIntelligenceEngineTest {

  private lateinit var context: Context
  private lateinit var testCacheDir: File

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    testCacheDir = File(context.cacheDir, "cover_intel_test_${System.nanoTime()}").apply { mkdirs() }
  }

  @After
  fun tearDown() {
    testCacheDir.deleteRecursively()
  }

  @Test
  fun level1UrlNormalization_consolidatesSameAssetsWhileKeepingFallbacks() {
    val candidates =
      CoverRanker.buildGoogleBooksCoverCandidates(
        rawUrls =
          listOf(
            "http://books.google.com/books/content?id=VOL_HP1&printsec=frontcover&img=1&zoom=1&edge=curl",
            "https://books.google.com/books/publisher/content/images/frontcovers/VOL_HP1?fife=w800",
          ),
        matchesIsbn = true,
        matchesPublisherYear = true,
        matchesLanguage = true,
      ) +
        CoverRanker.buildAppleBooksCoverCandidates(
          artworkUrl100 = "https://is2-ssl.mzstatic.com/image/thumb/Pub/v4/aa/bb/100x100bb.jpg?token=xyz",
          matchesIsbn = false,
          matchesPublisherYear = false,
          matchesLanguage = false,
        ) +
        listOf(
          CoverCandidate(
            imageUrl = "http://covers.openlibrary.org/b/id/551122-M.jpg",
            source = MetadataSource.OPEN_LIBRARY,
            matchesIsbn = true,
            widthHint = 180,
            heightHint = 270,
          ),
          CoverCandidate(
            imageUrl = "https://covers.openlibrary.org/b/id/551122-L.jpg",
            source = MetadataSource.OPEN_LIBRARY,
            matchesIsbn = true,
            widthHint = 400,
            heightHint = 600,
          ),
        )

    val consolidated = CoverRanker.consolidateForGallery(candidates)
    assertEquals(3, consolidated.size)
    val olEntry = consolidated.first { it.source == MetadataSource.OPEN_LIBRARY }
    assertTrue(olEntry.imageUrl.endsWith("-L.jpg"))
    assertTrue(olEntry.fallbackImageUrls.any { it.endsWith("-M.jpg") })
    val gbEntry = consolidated.first { it.source == MetadataSource.GOOGLE_BOOKS }
    assertTrue(gbEntry.fallbackImageUrls.isNotEmpty())
  }

  @Test
  fun perceptualEngine_detectsResizedRecompressedCroppedToneShiftedAndPreservesDistinctArtwork() = runBlocking {
    val crispMaster = renderScarletClassicCover(420, 630)
    val resizedSmall = scaleBitmapBytes(crispMaster, 180, 270, Bitmap.CompressFormat.JPEG, quality = 90)
    val lowJpegCompressed = encodeBitmap(crispMaster, Bitmap.CompressFormat.JPEG, quality = 15)
    val upscaledBlurry = createUpscaledBlurryCover(crispMaster, smallW = 54, smallH = 81, targetW = 720, targetH = 1080)
    val borderPadded = padWithWhiteMargin(crispMaster, marginFraction = 0.08f)
    val brightnessShifted = shiftBrightnessContrast(crispMaster, brightnessOffset = 38f, contrastScale = 0.78f)
    val distinctEmeraldCover = renderEmeraldDiagonalCover(420, 630)
    val googlePlaceholder = createGooglePlaceholderPng(400, 600)

    val urlMap =
      mapOf(
        "https://cdn.test/crisp_420.jpg" to ("image/jpeg" to encodeBitmap(crispMaster, Bitmap.CompressFormat.JPEG, 94)),
        "https://cdn.test/small_180.jpg" to ("image/jpeg" to resizedSmall),
        "https://cdn.test/compressed_q15.jpg" to ("image/jpeg" to lowJpegCompressed),
        "https://cdn.test/upscaled_blurry_720.jpg" to ("image/jpeg" to upscaledBlurry),
        "https://cdn.test/padded_border.jpg" to ("image/jpeg" to borderPadded),
        "https://cdn.test/tone_shifted.jpg" to ("image/jpeg" to brightnessShifted),
        "https://cdn.test/distinct_emerald.jpg" to ("image/jpeg" to encodeBitmap(distinctEmeraldCover, Bitmap.CompressFormat.JPEG, 94)),
        "https://books.google.com/books/publisher/content/images/frontcovers/FAKE?fife=w800" to ("image/png" to googlePlaceholder),
      )

    crispMaster.recycle()
    distinctEmeraldCover.recycle()

    val fetchCount = AtomicInteger(0)
    val fakeClient = buildFakeImageClient(urlMap, fetchCount)
    val engine = CoverIntelligenceEngine(cacheDir = testCacheDir, imageClient = fakeClient)

    val crispOutcome = engine.inspectUrl("https://cdn.test/crisp_420.jpg") as CoverInspectionOutcome.Valid
    val resizedOutcome = engine.inspectUrl("https://cdn.test/small_180.jpg") as CoverInspectionOutcome.Valid
    val paddedOutcome = engine.inspectUrl("https://cdn.test/padded_border.jpg") as CoverInspectionOutcome.Valid
    val toneOutcome = engine.inspectUrl("https://cdn.test/tone_shifted.jpg") as CoverInspectionOutcome.Valid
    val blurryOutcome = engine.inspectUrl("https://cdn.test/upscaled_blurry_720.jpg") as CoverInspectionOutcome.Valid
    val distinctOutcome = engine.inspectUrl("https://cdn.test/distinct_emerald.jpg") as CoverInspectionOutcome.Valid
    val placeholderOutcome =
      engine.inspectUrl("https://books.google.com/books/publisher/content/images/frontcovers/FAKE?fife=w800")

    assertTrue(placeholderOutcome is CoverInspectionOutcome.ConfirmedInvalid)
    assertTrue(blurryOutcome.metrics.isBlurryOrUpscaled)
    assertTrue(
      "Expected crisp 420x630 quality (${crispOutcome.metrics.totalQualityScore}) > blurry upscaled 720x1080 (${blurryOutcome.metrics.totalQualityScore})",
      crispOutcome.metrics.totalQualityScore > blurryOutcome.metrics.totalQualityScore,
    )
    assertTrue(paddedOutcome.metrics.borderWhitespacePenalty > crispOutcome.metrics.borderWhitespacePenalty)

    val resizedMatch =
      CoverImageProcessor.compareSignatures(
        crispOutcome.signature,
        resizedOutcome.signature,
        crispOutcome.metrics.aspectRatio,
        resizedOutcome.metrics.aspectRatio,
      )
    assertTrue("Expected resized duplicate to match", resizedMatch.isDuplicate)

    val paddedMatch =
      CoverImageProcessor.compareSignatures(
        crispOutcome.signature,
        paddedOutcome.signature,
        crispOutcome.metrics.aspectRatio,
        paddedOutcome.metrics.aspectRatio,
      )
    assertTrue("Expected minor border-padded duplicate to match", paddedMatch.isDuplicate)

    val toneMatch =
      CoverImageProcessor.compareSignatures(
        crispOutcome.signature,
        toneOutcome.signature,
        crispOutcome.metrics.aspectRatio,
        toneOutcome.metrics.aspectRatio,
      )
    assertTrue("Expected brightness/contrast-shifted duplicate to match", toneMatch.isDuplicate)

    val distinctMatch =
      CoverImageProcessor.compareSignatures(
        crispOutcome.signature,
        distinctOutcome.signature,
        crispOutcome.metrics.aspectRatio,
        distinctOutcome.metrics.aspectRatio,
      )
    assertEquals(CoverSimilarityVerdict.DISTINCT, distinctMatch.verdict)

    val galleryInput =
      listOf(
        CoverCandidate(imageUrl = "https://books.google.com/books/publisher/content/images/frontcovers/FAKE?fife=w800", source = MetadataSource.GOOGLE_BOOKS, widthHint = 800, heightHint = 1200),
        CoverCandidate(imageUrl = "https://cdn.test/upscaled_blurry_720.jpg", source = MetadataSource.GOOGLE_BOOKS, widthHint = 720, heightHint = 1080),
        CoverCandidate(imageUrl = "https://cdn.test/compressed_q15.jpg", source = MetadataSource.CROSSREF),
        CoverCandidate(imageUrl = "https://cdn.test/padded_border.jpg", source = MetadataSource.OPEN_LIBRARY),
        CoverCandidate(imageUrl = "https://cdn.test/tone_shifted.jpg", source = MetadataSource.WIKIDATA),
        CoverCandidate(imageUrl = "https://cdn.test/small_180.jpg", source = MetadataSource.APPLE_BOOKS, widthHint = 180, heightHint = 270),
        CoverCandidate(imageUrl = "https://cdn.test/crisp_420.jpg", source = MetadataSource.OPEN_LIBRARY, matchesIsbn = true, widthHint = 420, heightHint = 630),
        CoverCandidate(imageUrl = "https://cdn.test/distinct_emerald.jpg", source = MetadataSource.GOOGLE_BOOKS, widthHint = 420, heightHint = 630),
      )

    val dedupedGallery = engine.analyzeAndDeduplicateGallery(galleryInput, maxToInspect = 8)
    assertEquals(2, dedupedGallery.size)
    assertTrue(dedupedGallery.any { it.imageUrl == "https://cdn.test/crisp_420.jpg" })
    assertTrue(dedupedGallery.any { it.imageUrl == "https://cdn.test/distinct_emerald.jpg" })
    val winnerA = dedupedGallery.first { it.imageUrl == "https://cdn.test/crisp_420.jpg" }
    assertNotNull(winnerA.visualQualityScore)
    assertNotNull(winnerA.perceptualHashHex)
    assertTrue(winnerA.fallbackImageUrls.isNotEmpty())
  }

  @Test
  fun cachingAndInFlightDeduplication_avoidDuplicateDownloadsAcrossMemoryAndDisk() = runBlocking {
    val bmp = renderScarletClassicCover(320, 480)
    val bytes = encodeBitmap(bmp, Bitmap.CompressFormat.JPEG, 92)
    bmp.recycle()

    val fetchCount = AtomicInteger(0)
    val client = buildFakeImageClient(mapOf("https://cdn.test/cached.jpg" to ("image/jpeg" to bytes)), fetchCount)
    val engine1 = CoverIntelligenceEngine(cacheDir = testCacheDir, imageClient = client)

    val concurrentResults =
      (1..4).map { async { engine1.inspectUrl("https://cdn.test/cached.jpg") } }.awaitAll()
    assertTrue(concurrentResults.all { it is CoverInspectionOutcome.Valid })
    assertEquals(1, fetchCount.get())

    val engine2 = CoverIntelligenceEngine(cacheDir = testCacheDir, imageClient = client)
    val diskHit = engine2.inspectUrl("https://cdn.test/cached.jpg")
    assertTrue(diskHit is CoverInspectionOutcome.Valid)
    assertEquals(1, fetchCount.get())
  }

  @Test
  fun transientNetworkFailure_preservesCandidateCoverUrlWithoutRejecting() = runBlocking {
    val failingClient =
      OkHttpClient.Builder()
        .addInterceptor { chain ->
          Response.Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_1_1)
            .code(503)
            .message("Service Unavailable")
            .body(ByteArray(0).toResponseBody(null))
            .build()
        }
        .build()

    val engine = CoverIntelligenceEngine(cacheDir = testCacheDir, imageClient = failingClient)
    val input = listOf(CoverCandidate(imageUrl = "https://cdn.test/temporarily_down.jpg", source = MetadataSource.OPEN_LIBRARY, matchesIsbn = true))
    val result = engine.analyzeAndDeduplicateGallery(input)
    assertEquals(1, result.size)
    assertEquals("https://cdn.test/temporarily_down.jpg", result.first().imageUrl)
  }

  private fun buildFakeImageClient(
    responses: Map<String, Pair<String, ByteArray>>,
    counter: AtomicInteger,
  ): OkHttpClient =
    OkHttpClient.Builder()
      .addInterceptor { chain ->
        val url = chain.request().url.toString()
        counter.incrementAndGet()
        val match = responses[url]
        if (match == null) {
          Response.Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_1_1)
            .code(404)
            .message("Not Found")
            .body(ByteArray(0).toResponseBody(null))
            .build()
        } else {
          Response.Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .header("Content-Type", match.first)
            .body(match.second.toResponseBody(match.first.toMediaType()))
            .build()
        }
      }
      .build()

  private fun renderScarletClassicCover(w: Int, h: Int): Bitmap {
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(Color.rgb(122, 24, 30))
    val goldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(232, 188, 74) }
    val creamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(245, 236, 210) }
    val darkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(34, 18, 20) }

    canvas.drawRect(w * 0.10f, h * 0.08f, w * 0.90f, h * 0.24f, goldPaint)
    canvas.drawRect(w * 0.15f, h * 0.11f, w * 0.85f, h * 0.21f, darkPaint)
    val diamond =
      Path().apply {
        moveTo(w * 0.50f, h * 0.34f)
        lineTo(w * 0.78f, h * 0.54f)
        lineTo(w * 0.50f, h * 0.74f)
        lineTo(w * 0.22f, h * 0.54f)
        close()
      }
    canvas.drawPath(diamond, creamPaint)
    canvas.drawCircle(w * 0.50f, h * 0.54f, w * 0.12f, goldPaint)
    for (i in 0..7) {
      val y = h * (0.78f + i * 0.02f)
      canvas.drawRect(w * 0.18f, y, w * 0.82f, y + 3f, if (i % 2 == 0) goldPaint else creamPaint)
    }
    return bmp
  }

  private fun renderEmeraldDiagonalCover(w: Int, h: Int): Bitmap {
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(Color.rgb(18, 72, 62))
    val silver = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(218, 228, 232) }
    val teal = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(48, 152, 134) }
    val slash =
      Path().apply {
        moveTo(0f, h * 0.72f)
        lineTo(w.toFloat(), h * 0.16f)
        lineTo(w.toFloat(), h * 0.42f)
        lineTo(0f, h * 0.94f)
        close()
      }
    canvas.drawPath(slash, teal)
    canvas.drawRect(w * 0.08f, h * 0.76f, w * 0.64f, h * 0.92f, silver)
    return bmp
  }

  private fun encodeBitmap(bmp: Bitmap, format: Bitmap.CompressFormat, quality: Int): ByteArray =
    ByteArrayOutputStream().use { out ->
      bmp.compress(format, quality, out)
      out.toByteArray()
    }

  private fun scaleBitmapBytes(
    src: Bitmap,
    targetW: Int,
    targetH: Int,
    format: Bitmap.CompressFormat,
    quality: Int,
  ): ByteArray {
    val scaled = Bitmap.createScaledBitmap(src, targetW, targetH, true)
    return try {
      encodeBitmap(scaled, format, quality)
    } finally {
      scaled.recycle()
    }
  }

  private fun createUpscaledBlurryCover(
    src: Bitmap,
    smallW: Int,
    smallH: Int,
    targetW: Int,
    targetH: Int,
  ): ByteArray {
    val tiny = Bitmap.createScaledBitmap(src, smallW, smallH, true)
    val upscaled = Bitmap.createScaledBitmap(tiny, targetW, targetH, true)
    tiny.recycle()
    return try {
      encodeBitmap(upscaled, Bitmap.CompressFormat.JPEG, 92)
    } finally {
      upscaled.recycle()
    }
  }

  private fun padWithWhiteMargin(src: Bitmap, marginFraction: Float): ByteArray {
    val w = src.width
    val h = src.height
    val mx = (w * marginFraction).toInt().coerceAtLeast(1)
    val my = (h * marginFraction).toInt().coerceAtLeast(1)
    val innerW = (w - 2 * mx).coerceAtLeast(1)
    val innerH = (h - 2 * my).coerceAtLeast(1)
    val inner = Bitmap.createScaledBitmap(src, innerW, innerH, true)
    val outPixels = IntArray(w * h) { Color.WHITE }
    val innerPixels = IntArray(innerW * innerH)
    inner.getPixels(innerPixels, 0, innerW, 0, 0, innerW, innerH)
    inner.recycle()
    for (y in 0 until innerH) {
      System.arraycopy(innerPixels, y * innerW, outPixels, (y + my) * w + mx, innerW)
    }
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    out.setPixels(outPixels, 0, w, 0, 0, w, h)
    return try {
      encodeBitmap(out, Bitmap.CompressFormat.JPEG, 92)
    } finally {
      out.recycle()
    }
  }

  private fun shiftBrightnessContrast(
    src: Bitmap,
    brightnessOffset: Float,
    contrastScale: Float,
  ): ByteArray {
    val w = src.width
    val h = src.height
    val pixels = IntArray(w * h)
    src.getPixels(pixels, 0, w, 0, 0, w, h)
    for (i in pixels.indices) {
      val c = pixels[i]
      val r = ((Color.red(c) - 128) * contrastScale + 128 + brightnessOffset).toInt().coerceIn(0, 255)
      val g = ((Color.green(c) - 128) * contrastScale + 128 + brightnessOffset).toInt().coerceIn(0, 255)
      val b = ((Color.blue(c) - 128) * contrastScale + 128 + brightnessOffset).toInt().coerceIn(0, 255)
      pixels[i] = Color.rgb(r, g, b)
    }
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    out.setPixels(pixels, 0, w, 0, 0, w, h)
    return try {
      encodeBitmap(out, Bitmap.CompressFormat.JPEG, 92)
    } finally {
      out.recycle()
    }
  }

  private fun createGooglePlaceholderPng(width: Int, height: Int): ByteArray {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(Color.rgb(238, 238, 238))
    val borderPaint = Paint().apply { color = Color.rgb(190, 190, 190); style = Paint.Style.STROKE; strokeWidth = 3f }
    canvas.drawRect(width * 0.22f, height * 0.34f, width * 0.78f, height * 0.66f, borderPaint)
    val textPaint = Paint().apply { color = Color.rgb(130, 130, 130); textSize = width * 0.11f; textAlign = Paint.Align.CENTER }
    canvas.drawText("image not", width * 0.5f, height * 0.48f, textPaint)
    canvas.drawText("available", width * 0.5f, height * 0.58f, textPaint)
    val raw = encodeBitmap(bmp, Bitmap.CompressFormat.PNG, 100)
    bmp.recycle()
    return if (raw.size > 11_500) raw else raw + ByteArray(12_000 - raw.size) { 0 }
  }

  @Test
  fun stage11_testA_exactDuplicateCovers_consolidatedToSingleBestCandidate() = runBlocking {
    val master = renderScarletClassicCover(420, 630)
    val bytes = encodeBitmap(master, Bitmap.CompressFormat.JPEG, 94)
    master.recycle()

    val client =
      buildFakeImageClient(
        mapOf(
          "https://cdn.test/exact_ol.jpg" to ("image/jpeg" to bytes),
          "https://cdn.test/exact_gb.jpg" to ("image/jpeg" to bytes),
        ),
        AtomicInteger(0),
      )
    val engine = CoverIntelligenceEngine(cacheDir = testCacheDir, imageClient = client)
    val gallery =
      engine.analyzeAndDeduplicateGallery(
        listOf(
          CoverCandidate(imageUrl = "https://cdn.test/exact_gb.jpg", source = MetadataSource.CROSSREF, matchesIsbn = false),
          CoverCandidate(imageUrl = "https://cdn.test/exact_ol.jpg", source = MetadataSource.OPEN_LIBRARY, matchesIsbn = true),
        )
      )
    assertEquals(1, gallery.size)
    assertEquals("https://cdn.test/exact_ol.jpg", gallery.first().imageUrl)
    assertTrue(gallery.first().matchesIsbn)
    assertTrue(gallery.first().fallbackImageUrls.contains("https://cdn.test/exact_gb.jpg"))
  }

  @Test
  fun stage11_testB_resizedDuplicateCovers_retainsSharperHigherResolutionVersion() = runBlocking {
    val master = renderScarletClassicCover(600, 900)
    val highResBytes = encodeBitmap(master, Bitmap.CompressFormat.JPEG, 94)
    val smallBytes = scaleBitmapBytes(master, 180, 270, Bitmap.CompressFormat.JPEG, 90)
    master.recycle()

    val client =
      buildFakeImageClient(
        mapOf(
          "https://cdn.test/resized_small.jpg" to ("image/jpeg" to smallBytes),
          "https://cdn.test/resized_hd.jpg" to ("image/jpeg" to highResBytes),
        ),
        AtomicInteger(0),
      )
    val engine = CoverIntelligenceEngine(cacheDir = testCacheDir, imageClient = client)
    val gallery =
      engine.analyzeAndDeduplicateGallery(
        listOf(
          CoverCandidate(imageUrl = "https://cdn.test/resized_small.jpg", source = MetadataSource.OPEN_LIBRARY, widthHint = 180, heightHint = 270),
          CoverCandidate(imageUrl = "https://cdn.test/resized_hd.jpg", source = MetadataSource.GOOGLE_BOOKS, widthHint = 600, heightHint = 900),
        )
      )
    assertEquals(1, gallery.size)
    assertEquals("https://cdn.test/resized_hd.jpg", gallery.first().imageUrl)
  }

  @Test
  fun stage11_testC_recompressedDuplicateCovers_detectedAsDuplicateAndBestRetained() = runBlocking {
    val master = renderScarletClassicCover(420, 630)
    val crispBytes = encodeBitmap(master, Bitmap.CompressFormat.JPEG, 95)
    val recompressedBytes = encodeBitmap(master, Bitmap.CompressFormat.JPEG, 15)
    master.recycle()

    val client =
      buildFakeImageClient(
        mapOf(
          "https://cdn.test/crisp_master.jpg" to ("image/jpeg" to crispBytes),
          "https://cdn.test/recompressed_q15.jpg" to ("image/jpeg" to recompressedBytes),
        ),
        AtomicInteger(0),
      )
    val engine = CoverIntelligenceEngine(cacheDir = testCacheDir, imageClient = client)
    val sigCrisp = engine.inspectUrl("https://cdn.test/crisp_master.jpg") as CoverInspectionOutcome.Valid
    val sigRecomp = engine.inspectUrl("https://cdn.test/recompressed_q15.jpg") as CoverInspectionOutcome.Valid
    val sim = CoverImageProcessor.compareSignatures(sigCrisp.signature, sigRecomp.signature, sigCrisp.metrics.aspectRatio, sigRecomp.metrics.aspectRatio)
    assertTrue("Recompressed duplicate must still match", sim.isDuplicate)

    val gallery =
      engine.analyzeAndDeduplicateGallery(
        listOf(
          CoverCandidate(imageUrl = "https://cdn.test/recompressed_q15.jpg", source = MetadataSource.GOOGLE_BOOKS),
          CoverCandidate(imageUrl = "https://cdn.test/crisp_master.jpg", source = MetadataSource.OPEN_LIBRARY),
        )
      )
    assertEquals(1, gallery.size)
    assertEquals("https://cdn.test/crisp_master.jpg", gallery.first().imageUrl)
  }

  @Test
  fun stage11_testD_differentEditionsDifferentArtwork_bothRemainVisibleAndUnsuppressed() = runBlocking {
    val art1 = renderScarletClassicCover(360, 540)
    val art2 = renderEmeraldDiagonalCover(360, 540)
    val bytes1 = encodeBitmap(art1, Bitmap.CompressFormat.JPEG, 92)
    val bytes2 = encodeBitmap(art2, Bitmap.CompressFormat.JPEG, 92)
    art1.recycle()
    art2.recycle()

    val client =
      buildFakeImageClient(
        mapOf(
          "https://cdn.test/ed1_cover.jpg" to ("image/jpeg" to bytes1),
          "https://cdn.test/ed2_cover.jpg" to ("image/jpeg" to bytes2),
        ),
        AtomicInteger(0),
      )
    val engine = CoverIntelligenceEngine(cacheDir = testCacheDir, imageClient = client)

    val ed1 =
      SearchEditionCandidate(
        candidateId = "ed1",
        workTitle = "Senhor dos Anéis",
        isbn13 = "9781234567890",
        coverCandidates = listOf(CoverCandidate(imageUrl = "https://cdn.test/ed1_cover.jpg", source = MetadataSource.OPEN_LIBRARY, matchesIsbn = true)),
      )
    val ed2 =
      SearchEditionCandidate(
        candidateId = "ed2",
        workTitle = "Senhor dos Anéis",
        isbn13 = "9780987654321",
        coverCandidates = listOf(CoverCandidate(imageUrl = "https://cdn.test/ed2_cover.jpg", source = MetadataSource.GOOGLE_BOOKS, matchesIsbn = true)),
      )

    val level1 = CoverRanker.applyGalleryCoverHygieneToEditions(listOf(ed1, ed2))
    assertEquals(2, level1.size)
    assertTrue(level1.none { it.suppressDuplicateGalleryCover })

    val group =
      com.example.core.model.SearchWorkGroup(
        groupId = "wg_lotr",
        canonicalTitle = "Senhor dos Anéis",
        editions = level1,
      )
    val refined = engine.refineWorkGroupGalleryCovers(group)
    assertEquals(2, refined.editions.size)
    assertTrue(refined.editions.none { it.suppressDuplicateGalleryCover })
    assertEquals(2, refined.visibleGallerySlots(false).size)
    assertTrue(refined.visibleCoverlessEditions(false).isEmpty())
    assertEquals("https://cdn.test/ed1_cover.jpg", refined.editions[0].bestCover?.imageUrl)
    assertEquals("https://cdn.test/ed2_cover.jpg", refined.editions[1].bestCover?.imageUrl)
  }

  @Test
  fun stage11_testE_publisherTemplateSimilarity_classifiedDistinctAndBothVisible() = runBlocking {
    val tpl1 = renderPublisherTemplateCover(300, 450, artworkVariant = 1)
    val tpl2 = renderPublisherTemplateCover(300, 450, artworkVariant = 2)
    val bytes1 = encodeBitmap(tpl1, Bitmap.CompressFormat.JPEG, 92)
    val bytes2 = encodeBitmap(tpl2, Bitmap.CompressFormat.JPEG, 92)
    val sig1 = CoverImageProcessor.analyzeBitmapInternal(tpl1, 300, 450).signature!!
    val sig2 = CoverImageProcessor.analyzeBitmapInternal(tpl2, 300, 450).signature!!
    tpl1.recycle()
    tpl2.recycle()

    val match = CoverImageProcessor.compareSignatures(sig1, sig2, 300f / 450f, 300f / 450f)
    assertEquals(CoverSimilarityVerdict.DISTINCT, match.verdict)

    val client =
      buildFakeImageClient(
        mapOf(
          "https://cdn.test/template_vol1.jpg" to ("image/jpeg" to bytes1),
          "https://cdn.test/template_vol2.jpg" to ("image/jpeg" to bytes2),
        ),
        AtomicInteger(0),
      )
    val engine = CoverIntelligenceEngine(cacheDir = testCacheDir, imageClient = client)
    val group =
      com.example.core.model.SearchWorkGroup(
        groupId = "wg_series",
        canonicalTitle = "Edição Clássica",
        editions =
          listOf(
            SearchEditionCandidate(
              candidateId = "tpl_ed1",
              workTitle = "Edição Clássica Vol 1",
              isbn13 = "9788535900001",
              coverCandidates = listOf(CoverCandidate(imageUrl = "https://cdn.test/template_vol1.jpg", source = MetadataSource.OPEN_LIBRARY, matchesIsbn = true)),
            ),
            SearchEditionCandidate(
              candidateId = "tpl_ed2",
              workTitle = "Edição Clássica Vol 2",
              isbn13 = "9788535900002",
              coverCandidates = listOf(CoverCandidate(imageUrl = "https://cdn.test/template_vol2.jpg", source = MetadataSource.OPEN_LIBRARY, matchesIsbn = true)),
            ),
          ),
      )
    val refined = engine.refineWorkGroupGalleryCovers(group)
    assertTrue(refined.editions.none { it.suppressDuplicateGalleryCover })
    assertEquals(2, refined.editions.mapNotNull { it.bestCover?.imageUrl }.distinct().size)
    assertEquals(2, refined.visibleGallerySlots(false).size)
  }

  @Test
  fun stage11_testF_workLevelFallbackCollision_neverSuppressesEditionSpecificCover() = runBlocking {
    val sharedArt = renderScarletClassicCover(360, 540)
    val sharedBytes = encodeBitmap(sharedArt, Bitmap.CompressFormat.JPEG, 92)
    sharedArt.recycle()

    val client =
      buildFakeImageClient(
        mapOf(
          "https://cdn.test/work_fallback.jpg" to ("image/jpeg" to sharedBytes),
          "https://cdn.test/isbn_edition_cover.jpg" to ("image/jpeg" to sharedBytes),
        ),
        AtomicInteger(0),
      )
    val engine = CoverIntelligenceEngine(cacheDir = testCacheDir, imageClient = client)

    // Edition 1 has only a generic work fallback.
    // Edition 2 has an ISBN-matched edition-specific cover (even sharing artwork).
    // Edition 3 has only the same generic work fallback.
    val ed1Fallback =
      SearchEditionCandidate(
        candidateId = "ed1_fb",
        workTitle = "Livro Exemplo",
        coverCandidates = listOf(CoverCandidate(imageUrl = "https://cdn.test/work_fallback.jpg", source = MetadataSource.OPEN_LIBRARY, isWorkFallback = true)),
      )
    val ed2EditionSpecific =
      SearchEditionCandidate(
        candidateId = "ed2_specific",
        workTitle = "Livro Exemplo",
        isbn13 = "9788532530001",
        coverCandidates =
          listOf(
            CoverCandidate(imageUrl = "https://cdn.test/work_fallback.jpg", source = MetadataSource.OPEN_LIBRARY, isWorkFallback = true, widthHint = 1000, heightHint = 1500),
            CoverCandidate(imageUrl = "https://cdn.test/isbn_edition_cover.jpg", source = MetadataSource.GOOGLE_BOOKS, matchesIsbn = true, isWorkFallback = false),
          ),
      )
    val ed3Fallback =
      SearchEditionCandidate(
        candidateId = "ed3_fb",
        workTitle = "Livro Exemplo",
        isbn13 = "9788532530002",
        coverCandidates = listOf(CoverCandidate(imageUrl = "https://cdn.test/work_fallback.jpg", source = MetadataSource.OPEN_LIBRARY, isWorkFallback = true)),
      )

    val group =
      com.example.core.model.SearchWorkGroup(
        groupId = "wg_fallback",
        canonicalTitle = "Livro Exemplo",
        editions = CoverRanker.applyGalleryCoverHygieneToEditions(listOf(ed1Fallback, ed2EditionSpecific, ed3Fallback)),
      )
    val refined = engine.refineWorkGroupGalleryCovers(group)
    assertEquals(3, refined.editions.size)
    assertTrue(refined.editions.none { it.suppressDuplicateGalleryCover })
    assertEquals("https://cdn.test/isbn_edition_cover.jpg", refined.editions[1].bestCover?.imageUrl)
    val slots = refined.visibleGallerySlots(false)
    assertEquals("Visually identical fallback and ISBN artwork consolidate into 1 gallery slot", 1, slots.size)
    assertEquals("https://cdn.test/isbn_edition_cover.jpg", slots.first().representativeCover.imageUrl)
    assertEquals(setOf("ed1_fb", "ed2_specific", "ed3_fb"), slots.first().editionIds.toSet())
  }

  @Test
  fun stage11_testG_uncertainSimilarity_preservesBothCovers() = runBlocking {
    val coverA = renderUncertainAmbiguousCover(320, 480, variant = 1)
    val coverB = renderUncertainAmbiguousCover(320, 480, variant = 2)
    val bytesA = encodeBitmap(coverA, Bitmap.CompressFormat.JPEG, 92)
    val bytesB = encodeBitmap(coverB, Bitmap.CompressFormat.JPEG, 92)
    val sigA = CoverImageProcessor.analyzeBitmapInternal(coverA, 320, 480).signature!!
    val sigB = CoverImageProcessor.analyzeBitmapInternal(coverB, 320, 480).signature!!
    coverA.recycle()
    coverB.recycle()

    val sim = CoverImageProcessor.compareSignatures(sigA, sigB, 320f / 480f, 320f / 480f)
    assertEquals(CoverSimilarityVerdict.DISTINCT, sim.verdict)

    val client =
      buildFakeImageClient(
        mapOf(
          "https://cdn.test/uncertain_a.jpg" to ("image/jpeg" to bytesA),
          "https://cdn.test/uncertain_b.jpg" to ("image/jpeg" to bytesB),
        ),
        AtomicInteger(0),
      )
    val engine = CoverIntelligenceEngine(cacheDir = testCacheDir, imageClient = client)
    val gallery =
      engine.analyzeAndDeduplicateGallery(
        listOf(
          CoverCandidate(imageUrl = "https://cdn.test/uncertain_a.jpg", source = MetadataSource.OPEN_LIBRARY),
          CoverCandidate(imageUrl = "https://cdn.test/uncertain_b.jpg", source = MetadataSource.GOOGLE_BOOKS),
        )
      )
    assertEquals(2, gallery.size)
  }

  @Test
  fun stage11_testH_duplicateGalleryQuality_sharpWinsOverBlurryUpscaled() = runBlocking {
    val master = renderScarletClassicCover(360, 540)
    val sharpBytes = encodeBitmap(master, Bitmap.CompressFormat.JPEG, 94)
    val blurryBytes = createUpscaledBlurryCover(master, smallW = 48, smallH = 72, targetW = 720, targetH = 1080)
    master.recycle()

    val client =
      buildFakeImageClient(
        mapOf(
          "https://cdn.test/blurry_720.jpg" to ("image/jpeg" to blurryBytes),
          "https://cdn.test/sharp_360.jpg" to ("image/jpeg" to sharpBytes),
        ),
        AtomicInteger(0),
      )
    val engine = CoverIntelligenceEngine(cacheDir = testCacheDir, imageClient = client)
    val gallery =
      engine.analyzeAndDeduplicateGallery(
        listOf(
          CoverCandidate(imageUrl = "https://cdn.test/blurry_720.jpg", source = MetadataSource.OPEN_LIBRARY, matchesIsbn = true, widthHint = 720, heightHint = 1080),
          CoverCandidate(imageUrl = "https://cdn.test/sharp_360.jpg", source = MetadataSource.OPEN_LIBRARY, matchesIsbn = true, widthHint = 360, heightHint = 540),
        )
      )
    assertEquals(1, gallery.size)
    assertEquals("https://cdn.test/sharp_360.jpg", gallery.first().imageUrl)
  }

  @Test
  fun stage11_testI_noCoverAvailable_usesTypographicFallbackWithoutAffectingOtherEditions() = runBlocking {
    val validCover = renderEmeraldDiagonalCover(360, 540)
    val validBytes = encodeBitmap(validCover, Bitmap.CompressFormat.JPEG, 92)
    validCover.recycle()

    val client =
      buildFakeImageClient(
        mapOf(
          "https://cdn.test/valid_edition.jpg" to ("image/jpeg" to validBytes),
        ),
        AtomicInteger(0),
      )
    val engine = CoverIntelligenceEngine(cacheDir = testCacheDir, imageClient = client)
    val edNoCover =
      SearchEditionCandidate(
        candidateId = "ed_none",
        workTitle = "Obras Completas",
        isbn13 = "9788500000001",
        coverCandidates = listOf(CoverCandidate(imageUrl = "https://cdn.test/missing_404.jpg", source = MetadataSource.OPEN_LIBRARY)),
      )
    val edValidCover =
      SearchEditionCandidate(
        candidateId = "ed_valid",
        workTitle = "Obras Completas",
        isbn13 = "9788500000002",
        coverCandidates = listOf(CoverCandidate(imageUrl = "https://cdn.test/valid_edition.jpg", source = MetadataSource.OPEN_LIBRARY, matchesIsbn = true)),
      )
    val group =
      com.example.core.model.SearchWorkGroup(
        groupId = "wg_nocover",
        canonicalTitle = "Obras Completas",
        editions = listOf(edNoCover, edValidCover),
      )
    val refined = engine.refineWorkGroupGalleryCovers(group)
    assertEquals(2, refined.editions.size)
    assertTrue("No-cover edition clears invalid candidates", refined.editions[0].coverCandidates.isEmpty())
    assertTrue(!refined.editions[0].suppressDuplicateGalleryCover)
    assertTrue(!refined.editions[1].suppressDuplicateGalleryCover)
    assertEquals("https://cdn.test/valid_edition.jpg", refined.editions[1].bestCover?.imageUrl)
    assertEquals(1, refined.visibleGallerySlots(false).size)
    assertEquals("ed_valid", refined.visibleGallerySlots(false).single().primaryEditionId)
    assertEquals(listOf("ed_none"), refined.visibleCoverlessEditions(false).map { it.candidateId })
  }

  private fun renderPublisherTemplateCover(w: Int, h: Int, artworkVariant: Int): Bitmap {
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    // Shared publisher frame & palette (classic dark crimson border + top title banner + bottom series band)
    canvas.drawColor(Color.rgb(122, 24, 30))
    val goldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(232, 188, 74) }
    val creamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(245, 236, 210) }
    val darkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(34, 18, 20) }
    canvas.drawRect(w * 0.08f, h * 0.06f, w * 0.92f, h * 0.20f, goldPaint)
    canvas.drawRect(w * 0.13f, h * 0.09f, w * 0.87f, h * 0.17f, darkPaint)
    for (i in 0..4) {
      val y = h * (0.81f + i * 0.025f)
      canvas.drawRect(w * 0.16f, y, w * 0.84f, y + 4f, if (i % 2 == 0) goldPaint else creamPaint)
    }

    // Distinct central illustration inside template frame (x: 0.15..0.85, y: 0.24..0.76)
    if (artworkVariant == 1) {
      canvas.drawRect(w * 0.15f, h * 0.24f, w * 0.85f, h * 0.76f, creamPaint)
      canvas.drawCircle(w * 0.50f, h * 0.50f, w * 0.22f, goldPaint)
    } else {
      val navy = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(22, 68, 128) }
      val cyan = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(66, 178, 196) }
      canvas.drawRect(w * 0.15f, h * 0.24f, w * 0.85f, h * 0.76f, navy)
      val mountain =
        Path().apply {
          moveTo(w * 0.15f, h * 0.76f)
          lineTo(w * 0.48f, h * 0.30f)
          lineTo(w * 0.85f, h * 0.76f)
          close()
        }
      canvas.drawPath(mountain, cyan)
    }
    return bmp
  }

  private fun renderUncertainAmbiguousCover(w: Int, h: Int, variant: Int): Bitmap {
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(Color.rgb(42, 46, 62))
    val warm = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(214, 168, 92) }
    val muted = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(186, 194, 210) }
    canvas.drawRect(w * 0.12f, h * 0.08f, w * 0.88f, h * 0.22f, warm)
    if (variant == 1) {
      canvas.drawCircle(w * 0.38f, h * 0.52f, w * 0.22f, muted)
      canvas.drawRect(w * 0.56f, h * 0.36f, w * 0.82f, h * 0.74f, warm)
    } else {
      canvas.drawRect(w * 0.18f, h * 0.36f, w * 0.44f, h * 0.74f, muted)
      canvas.drawCircle(w * 0.64f, h * 0.52f, w * 0.20f, warm)
    }
    return bmp
  }
}
