package com.example.core.bibliographic.cover

import android.net.Uri
import android.util.LruCache
import com.example.core.bibliographic.domain.CoverRanker
import com.example.core.bibliographic.network.BibliographicHttpClients
import com.example.core.model.CoverCandidate
import com.example.core.model.SearchEditionCandidate
import com.example.core.model.SearchWorkGroup
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Serializable
data class CachedCoverInspection(
  val canonicalUrl: String,
  val isValid: Boolean,
  val rejectionReason: String? = null,
  val signature: CoverPerceptualSignature? = null,
  val metrics: CoverQualityMetrics? = null,
  val cachedAtEpochMs: Long,
)

@Serializable
private data class CoverInspectionDiskStore(
  val entries: List<CachedCoverInspection> = emptyList(),
)

sealed interface CoverInspectionOutcome {
  data class Valid(
    val canonicalUrl: String,
    val signature: CoverPerceptualSignature,
    val metrics: CoverQualityMetrics,
  ) : CoverInspectionOutcome

  data class ConfirmedInvalid(
    val canonicalUrl: String,
    val reason: String,
  ) : CoverInspectionOutcome

  data class TransientFailure(
    val canonicalUrl: String,
  ) : CoverInspectionOutcome
}

private data class InspectedCandidateEntry(
  val candidate: CoverCandidate,
  val outcome: CoverInspectionOutcome,
)

class CoverIntelligenceEngine(
  private val cacheDir: File,
  private val imageClient: OkHttpClient = BibliographicHttpClients.imageOkHttpClient,
  private val json: Json = BibliographicHttpClients.json,
  private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(3),
  private val cpuDispatcher: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(2),
) {

  private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
  private val memoryCache = LruCache<String, CachedCoverInspection>(MEMORY_CACHE_MAX_ENTRIES)
  private val diskLock = Mutex()
  private val diskFile: File by lazy { File(cacheDir, DISK_CACHE_FILE_NAME) }
  private val diskMap = LinkedHashMap<String, CachedCoverInspection>(64, 0.75f, true)
  @Volatile private var diskLoaded = false
  private val inFlight = ConcurrentHashMap<String, Deferred<CoverInspectionOutcome>>()

  suspend fun inspectUrl(rawUrl: String): CoverInspectionOutcome {
    val canonicalUrl = CoverRanker.normalizeCoverUrl(rawUrl) ?: return CoverInspectionOutcome.ConfirmedInvalid(rawUrl, "invalid_url")
    val now = System.currentTimeMillis()

    synchronized(memoryCache) {
      val memHit = memoryCache.get(canonicalUrl)
      if (memHit != null && !isExpired(memHit, now)) {
        return memHit.toOutcome()
      }
    }

    ensureDiskCacheLoaded()
    diskLock.withLock {
      val diskHit = diskMap[canonicalUrl]
      if (diskHit != null && !isExpired(diskHit, now)) {
        synchronized(memoryCache) { memoryCache.put(canonicalUrl, diskHit) }
        return diskHit.toOutcome()
      }
    }

    val deferred =
      synchronized(inFlight) {
        inFlight[canonicalUrl]
          ?: scope.async {
            try {
              val outcome = fetchAndProcess(canonicalUrl)
              cacheOutcomeIfPermanent(outcome)
              outcome
            } finally {
              inFlight.remove(canonicalUrl)
            }
          }.also { created ->
            inFlight[canonicalUrl] = created
          }
      }

    return deferred.await()
  }

  suspend fun inspectCandidate(candidate: CoverCandidate): CoverCandidate? {
    val result = inspectCandidateWithOutcome(candidate)
    return when (result.outcome) {
      is CoverInspectionOutcome.ConfirmedInvalid -> null
      else -> result.candidate
    }
  }

  private suspend fun inspectCandidateWithOutcome(candidate: CoverCandidate): InspectedCandidateEntry {
    val urlsToTry = (listOf(candidate.imageUrl) + candidate.fallbackImageUrls).distinct()
    var hadTransientFailure = false
    for (idx in urlsToTry.indices) {
      val url = urlsToTry[idx]
      when (val outcome = inspectUrl(url)) {
        is CoverInspectionOutcome.Valid -> {
          val remainingFallbacks = urlsToTry.filter { it != outcome.canonicalUrl }
          val upgraded =
            candidate.copy(
              imageUrl = outcome.canonicalUrl,
              fallbackImageUrls = remainingFallbacks,
              identityKey = candidate.identityKey ?: CoverRanker.coverIdentityKey(outcome.canonicalUrl),
              widthHint = outcome.metrics.nativeWidth,
              heightHint = outcome.metrics.nativeHeight,
              perceptualHashHex = outcome.signature.primaryHex,
              visualQualityScore = outcome.metrics.totalQualityScore,
            )
          val rescored = CoverRanker.rankAndDeduplicate(listOf(upgraded)).firstOrNull() ?: upgraded
          return InspectedCandidateEntry(rescored, outcome)
        }
        is CoverInspectionOutcome.TransientFailure -> {
          hadTransientFailure = true
        }
        is CoverInspectionOutcome.ConfirmedInvalid -> Unit
      }
    }
    return if (hadTransientFailure) {
      InspectedCandidateEntry(candidate, CoverInspectionOutcome.TransientFailure(candidate.imageUrl))
    } else {
      InspectedCandidateEntry(candidate, CoverInspectionOutcome.ConfirmedInvalid(candidate.imageUrl, "all_urls_invalid"))
    }
  }

  /**
   * Level 1 + Level 2 visual deduplication and quality ranking for cover picker / review galleries.
   * Rejects confirmed placeholders/corrupt files, collapses visually identical or near-duplicate covers
   * (resized, recompressed, minor-cropped, brightness-shifted), and retains distinct cover designs.
   */
  suspend fun analyzeAndDeduplicateGallery(
    candidates: List<CoverCandidate>,
    maxToInspect: Int = 8,
  ): List<CoverCandidate> {
    if (candidates.isEmpty()) return emptyList()
    val level1 = CoverRanker.consolidateForGallery(candidates)
    if (level1.isEmpty()) return emptyList()

    val head = level1.take(maxToInspect.coerceAtLeast(1))
    val tail = level1.drop(head.size)

    val inspectedHead =
      coroutineScope {
        head.map { cand -> async { inspectCandidateWithOutcome(cand) } }.awaitAll()
      }

    val survivingEntries =
      inspectedHead.filterNot { it.outcome is CoverInspectionOutcome.ConfirmedInvalid }

    val validEntries =
      survivingEntries.filter { it.outcome is CoverInspectionOutcome.Valid }
    val transientEntries =
      survivingEntries.filter { it.outcome is CoverInspectionOutcome.TransientFailure }.map { it.candidate }

    val visuallyMerged = clusterVisuallySimilarCandidates(validEntries)
    return CoverRanker.rankAndDeduplicate(visuallyMerged + transientEntries + tail)
  }

  /**
   * Refines covers across editions inside an expanded [SearchWorkGroup] gallery:
   * - Validates and upgrades placeholders via fallback URLs
   * - Runs Level 2 perceptual similarity across editions to prevent duplicate artwork tiles
   * - Promotes unique alternate covers or marks [SearchEditionCandidate.suppressDuplicateGalleryCover]
   */
  suspend fun refineWorkGroupGalleryCovers(
    group: SearchWorkGroup,
    maxEditionsToInspect: Int = 8,
  ): SearchWorkGroup {
    if (group.editions.isEmpty()) return group
    val inspectCount = minOf(group.editions.size, maxEditionsToInspect.coerceAtLeast(1))
    val headEditions = group.editions.take(inspectCount)
    val tailEditions = group.editions.drop(inspectCount)

    // For each head edition, inspect its Level-1 consolidated gallery candidates (up to 3 per edition)
    val editionAnalyses =
      coroutineScope {
        headEditions.map { edition ->
          async {
            val consolidated = CoverRanker.consolidateForGallery(edition.coverCandidates)
            val toCheck = consolidated.take(3)
            val uncheckedTail = consolidated.drop(toCheck.size)
            val inspected = toCheck.map { c -> inspectCandidateWithOutcome(c) }
            val validList = inspected.filter { it.outcome is CoverInspectionOutcome.Valid }
            val transientList =
              inspected.filter { it.outcome is CoverInspectionOutcome.TransientFailure }
            edition to (validList to (transientList.map { it.candidate } + uncheckedTail))
          }
        }.awaitAll()
      }

    val acceptedSignatures = mutableListOf<Triple<String, CoverInspectionOutcome.Valid, Boolean>>()
    val refinedHead = mutableListOf<SearchEditionCandidate>()

    for ((edition, pair) in editionAnalyses) {
      val (validList, fallbackTail) = pair
      val orderedValid =
        validList.sortedByDescending { entry ->
          val outcome = entry.outcome as CoverInspectionOutcome.Valid
          clusterSelectionPriority(entry.candidate, outcome)
        }

      if (orderedValid.isEmpty() && fallbackTail.isEmpty()) {
        // Every candidate URL was confirmed invalid/placeholder -> fall back cleanly to typographic cover
        refinedHead.add(
          edition.copy(
            coverCandidates = emptyList(),
            suppressDuplicateGalleryCover = false,
          )
        )
        continue
      }

      if (orderedValid.isEmpty()) {
        // Transient network issues only; apply Level-1 asset hygiene without dropping URLs
        val hasSpecificTail = fallbackTail.any { it.matchesIsbn || !it.isWorkFallback }
        refinedHead.add(
          edition.copy(
            coverCandidates = fallbackTail,
            suppressDuplicateGalleryCover = if (hasSpecificTail) false else edition.suppressDuplicateGalleryCover,
          )
        )
        continue
      }

      val nonCollidingEntry =
        orderedValid.firstOrNull { entry ->
          val outcome = entry.outcome as CoverInspectionOutcome.Valid
          val assetKey = entry.candidate.identityKey ?: CoverRanker.coverIdentityKey(entry.candidate.imageUrl)
          val candIsWorkFallback = entry.candidate.isWorkFallback && !entry.candidate.matchesIsbn
          !collidesWithAccepted(
            assetKey = assetKey,
            outcome = outcome,
            candidateIsWorkFallback = candIsWorkFallback,
            accepted = acceptedSignatures,
          )
        }

      if (nonCollidingEntry != null) {
        val outcome = nonCollidingEntry.outcome as CoverInspectionOutcome.Valid
        val assetKey =
          nonCollidingEntry.candidate.identityKey
            ?: CoverRanker.coverIdentityKey(nonCollidingEntry.candidate.imageUrl)
        val isFallbackOnly = nonCollidingEntry.candidate.isWorkFallback && !nonCollidingEntry.candidate.matchesIsbn
        acceptedSignatures.add(Triple(assetKey, outcome, isFallbackOnly))
        val remainingCandidates =
          (listOf(nonCollidingEntry.candidate) +
            orderedValid.filter { it.candidate.imageUrl != nonCollidingEntry.candidate.imageUrl }.map { it.candidate } +
            fallbackTail)
        refinedHead.add(
          edition.copy(
            coverCandidates = remainingCandidates,
            suppressDuplicateGalleryCover = false,
          )
        )
      } else {
        // All validated covers collide with an earlier edition:
        // Never suppress an edition that owns any edition-specific or ISBN-matched cover;
        // only suppress when all candidates are generic work-level fallbacks.
        val allKept = orderedValid.map { it.candidate } + fallbackTail
        val editionSpecific = allKept.filter { it.matchesIsbn || !it.isWorkFallback }
        val keptCandidates =
          if (editionSpecific.isNotEmpty()) {
            editionSpecific + allKept.filterNot { it.matchesIsbn || !it.isWorkFallback }
          } else {
            allKept
          }
        val hasEditionSpecific = editionSpecific.isNotEmpty()
        if (hasEditionSpecific) {
          val bestValid =
            orderedValid.firstOrNull { it.candidate.matchesIsbn || !it.candidate.isWorkFallback }
              ?: orderedValid.first()
          val bestOutcome = bestValid.outcome as CoverInspectionOutcome.Valid
          val bestKey = bestValid.candidate.identityKey ?: CoverRanker.coverIdentityKey(bestValid.candidate.imageUrl)
          acceptedSignatures.add(Triple(bestKey, bestOutcome, false))
        }
        refinedHead.add(
          edition.copy(
            coverCandidates = keptCandidates,
            suppressDuplicateGalleryCover = !hasEditionSpecific,
          )
        )
      }
    }

    val headAssetKeys =
      refinedHead
        .filterNot { it.suppressDuplicateGalleryCover }
        .mapNotNull { ed ->
          ed.bestCover?.let { it.identityKey?.takeIf { k -> k.isNotBlank() } ?: CoverRanker.coverIdentityKey(it.imageUrl) }
        }
        .filter { it.isNotBlank() }
        .toSet()
    val refinedTail =
      if (tailEditions.isEmpty()) emptyList()
      else CoverRanker.applyGalleryCoverHygieneToEditions(tailEditions, initialSeenKeys = headAssetKeys)
    return group.copy(editions = refinedHead + refinedTail)
  }

  private fun collidesWithAccepted(
    assetKey: String,
    outcome: CoverInspectionOutcome.Valid,
    candidateIsWorkFallback: Boolean,
    accepted: List<Triple<String, CoverInspectionOutcome.Valid, Boolean>>,
  ): Boolean {
    for ((acceptedKey, acceptedOutcome, acceptedIsWorkFallback) in accepted) {
      // A generic work-level fallback accepted on another edition must never suppress/demote
      // a legitimate edition-specific or ISBN-matched cover.
      if (!candidateIsWorkFallback && acceptedIsWorkFallback) continue
      if (assetKey.isNotBlank() && assetKey == acceptedKey) return true
      val sim =
        CoverImageProcessor.compareSignatures(
          a = outcome.signature,
          b = acceptedOutcome.signature,
          aspectA = outcome.metrics.aspectRatio,
          aspectB = acceptedOutcome.metrics.aspectRatio,
        )
      if (sim.isDuplicate) return true
    }
    return false
  }

  private fun clusterVisuallySimilarCandidates(
    validEntries: List<InspectedCandidateEntry>,
  ): List<CoverCandidate> {
    if (validEntries.isEmpty()) return emptyList()
    if (validEntries.size == 1) return listOf(validEntries.first().candidate)

    val clusters = mutableListOf<MutableList<InspectedCandidateEntry>>()
    for (entry in validEntries) {
      val outcome = entry.outcome as CoverInspectionOutcome.Valid
      var matchedCluster: MutableList<InspectedCandidateEntry>? = null
      for (cluster in clusters) {
        val matchesAny =
          cluster.any { member ->
            val mOutcome = member.outcome as CoverInspectionOutcome.Valid
            val keyA = entry.candidate.identityKey ?: CoverRanker.coverIdentityKey(entry.candidate.imageUrl)
            val keyB = member.candidate.identityKey ?: CoverRanker.coverIdentityKey(member.candidate.imageUrl)
            if (keyA.isNotBlank() && keyA == keyB) {
              true
            } else {
              CoverImageProcessor.compareSignatures(
                a = outcome.signature,
                b = mOutcome.signature,
                aspectA = outcome.metrics.aspectRatio,
                aspectB = mOutcome.metrics.aspectRatio,
              ).isDuplicate
            }
          }
        if (matchesAny) {
          matchedCluster = cluster
          break
        }
      }
      if (matchedCluster != null) {
        matchedCluster.add(entry)
      } else {
        clusters.add(mutableListOf(entry))
      }
    }

    return clusters.map { cluster ->
      if (cluster.size == 1) {
        cluster.first().candidate
      } else {
        val winnerEntry =
          cluster.maxByOrNull { entry ->
            val outcome = entry.outcome as CoverInspectionOutcome.Valid
            clusterSelectionPriority(entry.candidate, outcome)
          }!!
        val winner = winnerEntry.candidate
        val allFallbacks =
          cluster
            .flatMap { listOf(it.candidate.imageUrl) + it.candidate.fallbackImageUrls }
            .mapNotNull(CoverRanker::normalizeCoverUrl)
            .filter { it != winner.imageUrl }
            .distinct()
            .take(6)
        winner.copy(
          matchesIsbn = cluster.any { it.candidate.matchesIsbn },
          matchesPublisherYear = cluster.any { it.candidate.matchesPublisherYear },
          matchesLanguage = cluster.any { it.candidate.matchesLanguage },
          isWorkFallback = cluster.all { it.candidate.isWorkFallback },
          fallbackImageUrls = allFallbacks,
        )
      }
    }
  }

  private fun clusterSelectionPriority(
    candidate: CoverCandidate,
    outcome: CoverInspectionOutcome.Valid,
  ): Int {
    var score = outcome.metrics.totalQualityScore * 3
    if (candidate.matchesIsbn) score += 28
    if (candidate.matchesPublisherYear) score += 12
    if (candidate.matchesLanguage) score += 10
    if (!candidate.isWorkFallback) score += 18
    if (!candidate.isSynthetic) score += 6
    return score
  }

  private suspend fun fetchAndProcess(canonicalUrl: String): CoverInspectionOutcome {
    if (canonicalUrl.startsWith("/") || canonicalUrl.startsWith("file://", ignoreCase = true)) {
      val path =
        if (canonicalUrl.startsWith("file://", ignoreCase = true)) {
          Uri.parse(canonicalUrl).path ?: canonicalUrl.removePrefix("file://")
        } else {
          canonicalUrl
        }
      val file = File(path)
      val analysis =
        withContext(cpuDispatcher) {
          CoverImageProcessor.analyzeFile(canonicalUrl, contentType = null, file = file)
        }
      return if (analysis.isValidCover && analysis.signature != null && analysis.metrics != null) {
        CoverInspectionOutcome.Valid(canonicalUrl, analysis.signature, analysis.metrics)
      } else {
        CoverInspectionOutcome.ConfirmedInvalid(canonicalUrl, analysis.rejectionReason ?: "invalid_file")
      }
    }

    val request = Request.Builder().url(canonicalUrl).get().build()
    val payload =
      try {
        executeBytesCall(request)
      } catch (ce: CancellationException) {
        throw ce
      } catch (_: Throwable) {
        return CoverInspectionOutcome.TransientFailure(canonicalUrl)
      }

    if (payload.code in listOf(403, 404, 410)) {
      return CoverInspectionOutcome.ConfirmedInvalid(canonicalUrl, "http_${payload.code}")
    }
    if (!payload.isSuccessful || payload.bytes == null) {
      return CoverInspectionOutcome.TransientFailure(canonicalUrl)
    }

    val analysis =
      withContext(cpuDispatcher) {
        CoverImageProcessor.analyzeBytes(canonicalUrl, payload.contentType, payload.bytes)
      }
    return if (analysis.isValidCover && analysis.signature != null && analysis.metrics != null) {
      CoverInspectionOutcome.Valid(canonicalUrl, analysis.signature, analysis.metrics)
    } else {
      CoverInspectionOutcome.ConfirmedInvalid(canonicalUrl, analysis.rejectionReason ?: "invalid_image")
    }
  }

  private data class HttpBytesSnapshot(
    val code: Int,
    val isSuccessful: Boolean,
    val contentType: String?,
    val bytes: ByteArray?,
  )

  private suspend fun executeBytesCall(request: Request): HttpBytesSnapshot =
    suspendCancellableCoroutine { cont ->
      val call = imageClient.newCall(request)
      cont.invokeOnCancellation { runCatching { call.cancel() } }
      call.enqueue(
        object : Callback {
          override fun onFailure(call: Call, e: IOException) {
            if (!cont.isActive) return
            if (call.isCanceled()) {
              cont.resumeWithException(CancellationException("Cover download cancelled", e))
            } else {
              cont.resumeWithException(e)
            }
          }

          override fun onResponse(call: Call, response: Response) {
            try {
              response.use { resp ->
                val body = resp.body
                val contentLength = body?.contentLength() ?: -1L
                val contentType = body?.contentType()?.toString()
                val bytes =
                  if (resp.isSuccessful && body != null && contentLength <= MAX_IMAGE_BYTES) {
                    body.bytes()
                  } else {
                    null
                  }
                if (cont.isActive) {
                  cont.resume(
                    HttpBytesSnapshot(
                      code = resp.code,
                      isSuccessful = resp.isSuccessful,
                      contentType = contentType,
                      bytes = bytes,
                    )
                  )
                }
              }
            } catch (t: Throwable) {
              if (!cont.isActive) return
              if (t is CancellationException || call.isCanceled()) {
                cont.resumeWithException(CancellationException("Cover download cancelled", t))
              } else {
                cont.resumeWithException(t)
              }
            }
          }
        }
      )
    }

  private suspend fun cacheOutcomeIfPermanent(outcome: CoverInspectionOutcome) {
    val entry =
      when (outcome) {
        is CoverInspectionOutcome.Valid ->
          CachedCoverInspection(
            canonicalUrl = outcome.canonicalUrl,
            isValid = true,
            signature = outcome.signature,
            metrics = outcome.metrics,
            cachedAtEpochMs = System.currentTimeMillis(),
          )
        is CoverInspectionOutcome.ConfirmedInvalid ->
          CachedCoverInspection(
            canonicalUrl = outcome.canonicalUrl,
            isValid = false,
            rejectionReason = outcome.reason,
            cachedAtEpochMs = System.currentTimeMillis(),
          )
        is CoverInspectionOutcome.TransientFailure -> return
      }

    synchronized(memoryCache) { memoryCache.put(entry.canonicalUrl, entry) }
    diskLock.withLock {
      diskMap[entry.canonicalUrl] = entry
      while (diskMap.size > DISK_CACHE_MAX_ENTRIES) {
        val oldestKey = diskMap.entries.firstOrNull()?.key ?: break
        diskMap.remove(oldestKey)
      }
      persistDiskCacheLocked()
    }
  }

  private suspend fun ensureDiskCacheLoaded() {
    if (diskLoaded) return
    diskLock.withLock {
      if (diskLoaded) return
      withContext(ioDispatcher) {
        runCatching {
          if (diskFile.exists()) {
            val raw = diskFile.readText()
            val decoded = json.decodeFromString<CoverInspectionDiskStore>(raw)
            val now = System.currentTimeMillis()
            for (item in decoded.entries) {
              if (!isExpired(item, now)) {
                diskMap[item.canonicalUrl] = item
                synchronized(memoryCache) { memoryCache.put(item.canonicalUrl, item) }
              }
            }
          }
        }
      }
      diskLoaded = true
    }
  }

  private fun persistDiskCacheLocked() {
    runCatching {
      cacheDir.mkdirs()
      val store = CoverInspectionDiskStore(entries = diskMap.values.toList())
      diskFile.writeText(json.encodeToString(store))
    }
  }

  private fun isExpired(entry: CachedCoverInspection, nowEpochMs: Long): Boolean {
    val ttl = if (entry.isValid) VALID_CACHE_TTL_MS else INVALID_CACHE_TTL_MS
    return (nowEpochMs - entry.cachedAtEpochMs) > ttl
  }

  private fun CachedCoverInspection.toOutcome(): CoverInspectionOutcome =
    if (isValid && signature != null && metrics != null) {
      CoverInspectionOutcome.Valid(canonicalUrl, signature, metrics)
    } else {
      CoverInspectionOutcome.ConfirmedInvalid(canonicalUrl, rejectionReason ?: "cached_invalid")
    }

  suspend fun clearCache() {
    synchronized(memoryCache) { memoryCache.evictAll() }
    diskLock.withLock {
      diskMap.clear()
      runCatching { diskFile.delete() }
    }
  }

  companion object {
    private const val MEMORY_CACHE_MAX_ENTRIES = 160
    private const val DISK_CACHE_MAX_ENTRIES = 250
    private const val DISK_CACHE_FILE_NAME = "cover_intelligence_cache_v2.json"
    private const val MAX_IMAGE_BYTES = 8L * 1024L * 1024L
    private const val VALID_CACHE_TTL_MS = 7L * 24L * 60L * 60L * 1000L
    private const val INVALID_CACHE_TTL_MS = 12L * 60L * 60L * 1000L
  }
}
