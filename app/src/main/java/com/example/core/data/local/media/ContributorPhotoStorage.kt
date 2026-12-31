package com.example.core.data.local.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.os.Build
import com.example.core.bibliographic.network.BibliographicHttpClients
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * License gate for permanent local storage of contributor photographs.
 *
 * A photograph may be displayed online with provenance when its license is
 * unknown, but it is only downloaded into app-private persistent storage when
 * the source declares a known license compatible with storage and in-app use.
 * In particular, Open Library author photos carry
 * `license=not-provided-by-api` and are never downloaded permanently.
 */
object ContributorPhotoLicensePolicy {
  fun isDownloadAllowed(photoReference: String?, photoSource: String?): Boolean {
    val reference = photoReference?.trim().orEmpty()
    if (!reference.startsWith("wikimedia-commons:")) return false
    val license = parsePhotoSource(photoSource)["license"] ?: return false
    return isCompatibleLicense(license)
  }

  fun isCompatibleLicense(rawLicense: String?): Boolean {
    val license =
      rawLicense
        ?.trim()
        ?.lowercase()
        ?.replace('_', ' ')
        ?.replace(Regex("\\s+"), " ")
        .orEmpty()
    if (license.isBlank()) return false
    if (
      license.contains("not-provided") ||
        license.contains("unknown") ||
        license.contains("fair use") ||
        license.contains("copyright") ||
        license.contains("gfdl") ||
        license.contains("gnu free documentation") ||
        license.contains("-nc") ||
        license.contains("noncommercial") ||
        license.contains("non-commercial") ||
        license.contains("-nd") ||
        license.contains("no derivatives") ||
        license.contains("noderivs")
    ) {
      return false
    }
    return license == "public domain" ||
      license.startsWith("public domain ") ||
      license == "pd" ||
      license.startsWith("pd-") ||
      license == "cc0" ||
      license.startsWith("cc0 ") ||
      license.startsWith("creative commons zero") ||
      license == "cc by" ||
      license.startsWith("cc by ") ||
      license == "cc by-sa" ||
      license.startsWith("cc by-sa ") ||
      license.startsWith("creative commons attribution")
  }

  /**
   * Parses the structured `key=value;key=value` provenance written by
   * Marco 3/4A. Marco 5B.1.1 writers percent-escape free-text values so
   * attribution containing `;` or `=` round-trips literally; decoding here
   * is the exact inverse and leaves unescaped legacy values untouched
   * (only the escape sequences the writer can produce are decoded).
   */
  fun parsePhotoSource(photoSource: String?): Map<String, String> {
    if (photoSource.isNullOrBlank()) return emptyMap()
    return buildMap {
      photoSource.split(';').forEach { part ->
        val separator = part.indexOf('=')
        if (separator > 0) {
          val key = part.substring(0, separator).trim().lowercase()
          val value = decodeLegacyValue(part.substring(separator + 1).trim())
          if (key.isNotBlank() && value.isNotBlank()) put(key, value)
        } else {
          val source = decodeLegacyValue(part.trim())
          if (source.isNotBlank() && !containsKey("source")) put("source", source)
        }
      }
    }
  }

  private fun decodeLegacyValue(value: String): String =
    value
      .replace("%3B", ";", ignoreCase = true)
      .replace("%3D", "=", ignoreCase = true)
      .replace("%0A", "\n", ignoreCase = true)
      .replace("%0D", "\r", ignoreCase = true)
      .replace("%25", "%", ignoreCase = true)
}

data class StoredContributorPhoto(
  val path: String,
  val width: Int,
  val height: Int,
  val byteCount: Long,
  val alreadyExisted: Boolean,
)

/**
 * Dedicated persistent storage for contributor photographs. This is separate
 * from book covers and from Coil's disposable disk cache: files live in
 * app-private `filesDir/contributor_photos`, keyed by the stable local
 * contributor id plus a hash of the remote reference, never by author name.
 */
interface ContributorPhotoStorage {
  suspend fun store(
    contributorId: Long,
    photoReference: String,
    downloadUrl: String,
  ): StoredContributorPhoto?

  suspend fun resolveValidFile(localPath: String?): File?

  suspend fun deleteManaged(localPath: String?)

  suspend fun cleanupOrphans(
    validLocalPaths: Set<String>,
    minAgeMillis: Long = DEFAULT_ORPHAN_MIN_AGE_MILLIS,
    nowMillis: Long = System.currentTimeMillis(),
  ): Int

  companion object {
    const val DEFAULT_ORPHAN_MIN_AGE_MILLIS: Long = 24L * 60 * 60 * 1000
  }
}

class InternalContributorPhotoStorage(
  private val photosDir: File,
  private val okHttpClient: OkHttpClient = BibliographicHttpClients.imageOkHttpClient,
  private val maxDimensionPx: Int = MAX_DIMENSION_PX,
  private val maxStoredBytes: Long = MAX_STORED_BYTES,
  private val maxTotalBytes: Long = MAX_TOTAL_BYTES,
  private val maxDownloadBytes: Long = MAX_DOWNLOAD_BYTES,
) : ContributorPhotoStorage {

  constructor(
    context: Context,
    okHttpClient: OkHttpClient = BibliographicHttpClients.imageOkHttpClient,
  ) : this(
    photosDir = File(context.applicationContext.filesDir, DIRECTORY_NAME),
    okHttpClient = okHttpClient,
  )

  private val mutex = Mutex()

  override suspend fun store(
    contributorId: Long,
    photoReference: String,
    downloadUrl: String,
  ): StoredContributorPhoto? =
    mutex.withLock {
      withContext(Dispatchers.IO) {
        storeLocked(contributorId, photoReference, downloadUrl)
      }
    }

  private fun storeLocked(
    contributorId: Long,
    photoReference: String,
    downloadUrl: String,
  ): StoredContributorPhoto? {
    if (contributorId <= 0 || photoReference.isBlank()) return null
    val url = downloadUrl.trim()
    if (!url.startsWith("https://")) return null
    val dir = photosDir.apply { mkdirs() }
    if (!dir.isDirectory) return null

    val target = File(dir, fileNameFor(contributorId, photoReference))
    validImageInfo(target)?.let { (width, height) ->
      return StoredContributorPhoto(
        path = target.absolutePath,
        width = width,
        height = height,
        byteCount = target.length(),
        alreadyExisted = true,
      )
    }

    if (totalManagedBytes(dir) >= maxTotalBytes) return null

    var downloadTemp: File? = null
    var encodedTemp: File? = null
    try {
      downloadTemp = File.createTempFile("contributor_${contributorId}_dl_", ".tmp", dir)
      if (!downloadToFile(url, downloadTemp)) return null

      val bitmap = decodeScaledBitmap(downloadTemp) ?: return null
      try {
        if (bitmap.width < MIN_DIMENSION_PX || bitmap.height < MIN_DIMENSION_PX) return null
        encodedTemp = File.createTempFile("contributor_${contributorId}_new_", ".tmp", dir)
        if (!encodeJpegWithinLimit(bitmap, encodedTemp)) return null
        val info = validImageInfo(encodedTemp) ?: return null

        // The new file is complete and validated before it replaces anything.
        // A valid previous photograph for another reference is untouched here;
        // the repository deletes it only after the database points at this file.
        if (target.exists() && validImageInfo(target) == null) {
          target.delete()
        }
        if (!encodedTemp.renameTo(target)) {
          encodedTemp.copyTo(target, overwrite = false)
          encodedTemp.delete()
        }
        encodedTemp = null
        if (validImageInfo(target) == null) {
          target.delete()
          return null
        }
        return StoredContributorPhoto(
          path = target.absolutePath,
          width = info.first,
          height = info.second,
          byteCount = target.length(),
          alreadyExisted = false,
        )
      } finally {
        bitmap.recycle()
      }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Throwable) {
      return null
    } finally {
      downloadTemp?.delete()
      encodedTemp?.delete()
    }
  }

  override suspend fun resolveValidFile(localPath: String?): File? =
    withContext(Dispatchers.IO) {
      val file = managedFile(localPath) ?: return@withContext null
      if (validImageInfo(file) == null) null else file
    }

  override suspend fun deleteManaged(localPath: String?) {
    mutex.withLock {
      withContext(Dispatchers.IO) {
        managedFile(localPath)?.delete()
      }
    }
  }

  override suspend fun cleanupOrphans(
    validLocalPaths: Set<String>,
    minAgeMillis: Long,
    nowMillis: Long,
  ): Int =
    mutex.withLock {
      withContext(Dispatchers.IO) {
        val dir = photosDir
        if (!dir.isDirectory) return@withContext 0
        val valid =
          validLocalPaths.mapNotNull { path ->
            runCatching { File(path).canonicalPath }.getOrNull()
          }.toSet()
        var deleted = 0
        dir.listFiles()?.forEach { file ->
          if (!file.isFile) return@forEach
          val managedName =
            file.name.startsWith("contributor_") &&
              (file.name.endsWith(".jpg") || file.name.endsWith(".tmp"))
          if (!managedName) return@forEach
          val canonical = runCatching { file.canonicalPath }.getOrNull() ?: return@forEach
          if (canonical in valid) return@forEach
          if (nowMillis - file.lastModified() < minAgeMillis) return@forEach
          if (file.delete()) deleted++
        }
        deleted
      }
    }

  private fun managedFile(localPath: String?): File? {
    if (localPath.isNullOrBlank()) return null
    return runCatching {
        val dir = photosDir.canonicalFile
        val candidate = File(localPath).canonicalFile
        candidate.takeIf { it.parentFile == dir && it.isFile }
      }
      .getOrNull()
  }

  private fun validImageInfo(file: File): Pair<Int, Int>? {
    if (!file.isFile || file.length() <= 3L || file.length() > maxStoredBytes) return null
    // Stored photographs are always JPEG; reject corrupt/truncated files even
    // if a decoder is lenient about their header.
    val magic =
      runCatching {
          file.inputStream().use { input ->
            val bytes = ByteArray(3)
            var offset = 0
            while (offset < bytes.size) {
              val read = input.read(bytes, offset, bytes.size - offset)
              if (read < 0) break
              offset += read
            }
            if (offset == bytes.size) bytes else ByteArray(0)
          }
        }
        .getOrNull() ?: return null
    if (
      magic.size != 3 ||
        magic[0] != 0xFF.toByte() ||
        magic[1] != 0xD8.toByte() ||
        magic[2] != 0xFF.toByte()
    ) {
      return null
    }
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth > 0 && bounds.outHeight > 0) {
          bounds.outWidth to bounds.outHeight
        } else {
          null
        }
      }
      .getOrNull()
  }

  private fun totalManagedBytes(dir: File): Long =
    dir.listFiles()
      ?.filter { it.isFile && it.name.startsWith("contributor_") && it.name.endsWith(".jpg") }
      ?.sumOf { it.length() }
      ?: 0L

  private fun downloadToFile(url: String, destination: File): Boolean {
    val request =
      Request.Builder()
        .url(url)
        .header("Accept", "image/*")
        .get()
        .build()
    okHttpClient.newCall(request).execute().use { response ->
      if (!response.isSuccessful) return false
      val body = response.body ?: return false
      val contentType =
        (response.header("Content-Type") ?: body.contentType()?.toString())
          ?.lowercase()
          .orEmpty()
      if (!contentType.startsWith("image/")) return false
      if (body.contentLength() > maxDownloadBytes) return false
      var copied = 0L
      body.byteStream().use { input ->
        FileOutputStream(destination).use { output ->
          val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
          while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            copied += read
            if (copied > maxDownloadBytes) return false
            output.write(buffer, 0, read)
          }
          output.flush()
          output.fd.sync()
        }
      }
      return copied > 0L
    }
  }

  private fun decodeScaledBitmap(sourceFile: File): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(sourceFile.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val pixels = bounds.outWidth.toLong() * bounds.outHeight.toLong()
    if (pixels > MAX_PIXELS) return null

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      val decoded =
        runCatching {
            val source = ImageDecoder.createSource(sourceFile)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
              decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
              val width = info.size.width
              val height = info.size.height
              val maxSide = maxOf(width, height)
              if (maxSide > maxDimensionPx && width > 0 && height > 0) {
                val ratio = maxDimensionPx.toFloat() / maxSide.toFloat()
                decoder.setTargetSize(
                  (width * ratio).toInt().coerceAtLeast(1),
                  (height * ratio).toInt().coerceAtLeast(1),
                )
              }
            }
          }
          .getOrNull()
      if (decoded != null) return downscaleIfNeeded(decoded)
    }

    val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx)
    val decoded =
      BitmapFactory.decodeFile(
        sourceFile.absolutePath,
        BitmapFactory.Options().apply { inSampleSize = sampleSize },
      ) ?: return null
    return downscaleIfNeeded(decoded)
  }

  private fun downscaleIfNeeded(bitmap: Bitmap): Bitmap {
    val maxSide = maxOf(bitmap.width, bitmap.height)
    if (maxSide <= maxDimensionPx) return bitmap
    val ratio = maxDimensionPx.toFloat() / maxSide.toFloat()
    val scaled =
      Bitmap.createScaledBitmap(
        bitmap,
        (bitmap.width * ratio).toInt().coerceAtLeast(1),
        (bitmap.height * ratio).toInt().coerceAtLeast(1),
        true,
      )
    if (scaled !== bitmap) bitmap.recycle()
    return scaled
  }

  private fun encodeJpegWithinLimit(bitmap: Bitmap, destination: File): Boolean {
    val flattened =
      if (bitmap.hasAlpha()) {
        Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888).also {
          Canvas(it).apply {
            drawColor(Color.WHITE)
            drawBitmap(bitmap, 0f, 0f, null)
          }
        }
      } else {
        bitmap
      }
    try {
      var quality = JPEG_QUALITY
      while (quality >= MIN_JPEG_QUALITY) {
        FileOutputStream(destination).use { output ->
          if (!flattened.compress(Bitmap.CompressFormat.JPEG, quality, output)) return false
          output.flush()
          output.fd.sync()
        }
        if (destination.length() in 1..maxStoredBytes) return true
        quality -= 12
      }
      return false
    } finally {
      if (flattened !== bitmap) flattened.recycle()
    }
  }

  private fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
    var sampleSize = 1
    while ((width / sampleSize) > maxDim * 2 || (height / sampleSize) > maxDim * 2) {
      sampleSize *= 2
    }
    return sampleSize
  }

  companion object {
    const val DIRECTORY_NAME = "contributor_photos"
    const val MAX_DIMENSION_PX = 800
    const val MAX_STORED_BYTES: Long = 2L * 1024 * 1024
    const val MAX_TOTAL_BYTES: Long = 100L * 1024 * 1024
    const val MAX_DOWNLOAD_BYTES: Long = 12L * 1024 * 1024
    private const val MAX_PIXELS: Long = 40_000_000L
    private const val MIN_DIMENSION_PX = 50
    private const val JPEG_QUALITY = 88
    private const val MIN_JPEG_QUALITY = 52

    fun fileNameFor(contributorId: Long, photoReference: String): String {
      val digest =
        MessageDigest.getInstance("SHA-256")
          .digest(photoReference.trim().toByteArray(Charsets.UTF_8))
          .joinToString("") { "%02x".format(it) }
          .take(24)
      return "contributor_${contributorId}_$digest.jpg"
    }
  }
}
