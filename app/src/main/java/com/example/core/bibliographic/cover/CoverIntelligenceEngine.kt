package com.example.core.bibliographic.cover

import android.net.Uri
import android.util.LruCache
import com.example.core.bibliographic.domain.CoverRanker
import com.example.core.bibliographic.domain.WorkGroupingEngine
import com.example.core.bibliographic.network.BibliographicHttpClients
import com.example.core.model.CoverCandidate
import com.example.core.model.GalleryCoverClusterConfidence
import com.example.core.model.GalleryCoverPresentation
import com.example.core.model.GalleryCoverSlot
import com.example.core.model.LanguageTier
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
   * Lightweight Stage 1.3 pre-display validation for deferred work groups (`index >= 3` or collapsed drawers):
   * validates candidate cover URLs until a confirmed genuine non-mockup/non-screenshot cover is available
   * for the card preview without inspecting the group's entire edition gallery yet.
   */
  suspend fun validateMainCoverForGroup(
    group: SearchWorkGroup,
    maxCandidatesToInspect: Int = 5,
  ): SearchWorkGroup {
    if (group.editions.isEmpty()) return group
    val existingPresentation = group.galleryPresentation
    if (existingPresentation != null &&
      existingPresentation.slots.firstOrNull()?.isLevel2Refined == true
    ) {
      return group
    }

    val topUrlOrder = mutableListOf<CoverCandidate>()
    val seenUrls = HashSet<String>()
    for (ed in group.editions.take(5)) {
      for (cand in CoverRanker.consolidateForGallery(ed.coverCandidates)) {
        if (seenUrls.add(cand.imageUrl)) {
          topUrlOrder.add(cand)
          if (topUrlOrder.size >= maxCandidatesToInspect) break
        }
      }
      if (topUrlOrder.size >= maxCandidatesToInspect) break
    }
    if (topUrlOrder.isEmpty()) return group

    val outcomesByUrl =
      coroutineScope {
        topUrlOrder.map { cand ->
          async {
            cand.imageUrl to inspectCandidateWithOutcome(cand)
          }
        }.awaitAll().toMap()
      }

    var changed = false
    val cleanedEditions =
      group.editions.map { ed ->
        val consolidated = CoverRanker.consolidateForGallery(ed.coverCandidates)
        if (consolidated.isEmpty()) {
          ed
        } else {
          val filtered =
            consolidated.mapNotNull { cand ->
              val inspected = outcomesByUrl[cand.imageUrl]
              when (inspected?.outcome) {
                is CoverInspectionOutcome.ConfirmedInvalid -> {
                  changed = true
                  null
                }
                is CoverInspectionOutcome.Valid -> {
                  changed = true
                  inspected.candidate
                }
                else -> cand
              }
            }
          if (filtered == ed.coverCandidates) ed else ed.copy(coverCandidates = filtered)
        }
      }

    if (!changed && group.galleryPresentation != null) return group
    val refreshedPresentation =
      CoverRanker.buildLevel1GalleryPresentation(cleanedEditions).let { built ->
        val topSlot = built.slots.firstOrNull()
        val topValidated =
          topSlot != null && outcomesByUrl[topSlot.representativeCover.imageUrl]?.outcome is CoverInspectionOutcome.Valid
        if (topValidated && built.slots.isNotEmpty()) {
          built.copy(
            hasAnyValidatedCover = true,
            inspectedSlotCount = built.inspectedSlotCount.coerceAtLeast(1),
          )
        } else {
          built
        }
      }
    return group.copy(
      editions = cleanedEditions,
      galleryPresentation = refreshedPresentation,
    )
  }

  /**
   * Level-2 visual refinement for a [SearchWorkGroup]:
   * - Validates covers via network/cache and perceptual quality scoring
   * - Clusters visually identical/near-duplicate covers across ALL providers and cover flags
   *   (no matchesIsbn or !isWorkFallback exemptions) into shared [GalleryCoverSlot]s
   * - Preserves every [SearchEditionCandidate] intact (zero deleted or hidden editions)
   * - Moves editions whose every URL is confirmed invalid/placeholder into coverless lists
   */
  suspend fun refineWorkGroupGalleryCovers(
    group: SearchWorkGroup,
    maxEditionsToInspect: Int = 12,
    targetVisibleSlots: Int = 6,
    includeSecondaryTier: Boolean = false,
  ): SearchWorkGroup {
    if (group.editions.isEmpty()) {
      return group.copy(galleryPresentation = GalleryCoverPresentation(isFullyRefined = true))
    }

    val rawPrimary = group.editions.filter { it.languageTierRank <= LanguageTier.EN.rank }
    val primaryTierIds =
      if (rawPrimary.isEmpty()) {
        group.editions.mapTo(HashSet()) { it.candidateId }
      } else {
        rawPrimary.mapTo(HashSet()) { it.candidateId }
      }

    val inspectPool =
      if (includeSecondaryTier) {
        group.editions
      } else {
        group.primaryTierEditions
      }
    val inspectBudget = minOf(inspectPool.size, maxEditionsToInspect.coerceAtLeast(1))
    val targetSlots = targetVisibleSlots.coerceAtLeast(1)

    data class MutableGalleryCluster(
      val validEntries: MutableList<InspectedCandidateEntry> = mutableListOf(),
      val fallbackCovers: MutableList<CoverCandidate> = mutableListOf(),
      val editions: MutableList<SearchEditionCandidate> = mutableListOf(),
      val assetKeys: MutableSet<String> = LinkedHashSet(),
      val normalizedUrls: MutableSet<String> = LinkedHashSet(),
      var confidence: GalleryCoverClusterConfidence = GalleryCoverClusterConfidence.EXACT_URL,
      var isLevel2Refined: Boolean = false,
    )

    val clusters = mutableListOf<MutableGalleryCluster>()
    val urlToCluster = LinkedHashMap<String, MutableGalleryCluster>()
    val keyToCluster = LinkedHashMap<String, MutableGalleryCluster>()
    val coverlessPrimary = mutableListOf<String>()
    val coverlessSecondary = mutableListOf<String>()
    val updatedEditionById = LinkedHashMap<String, SearchEditionCandidate>()
    val inspectedIds = HashSet<String>()

    fun recordCoverless(editionId: String) {
      if (editionId in primaryTierIds) {
        if (editionId !in coverlessPrimary) coverlessPrimary.add(editionId)
      } else {
        if (editionId !in coverlessSecondary) coverlessSecondary.add(editionId)
      }
    }

    fun registerClusterLookup(cluster: MutableGalleryCluster, url: String, key: String) {
      urlToCluster.putIfAbsent(url, cluster)
      cluster.normalizedUrls.add(url)
      if (key.isNotBlank()) {
        keyToCluster.putIfAbsent(key, cluster)
        cluster.assetKeys.add(key)
      }
    }

    fun findVisualClusterMatch(
      entry: InspectedCandidateEntry,
    ): Pair<MutableGalleryCluster, GalleryCoverClusterConfidence>? {
      val url = entry.candidate.imageUrl
      val key =
        entry.candidate.identityKey?.takeIf { it.isNotBlank() } ?: CoverRanker.coverIdentityKey(url)
      urlToCluster[url]?.let { return it to GalleryCoverClusterConfidence.EXACT_URL }
      if (key.isNotBlank()) {
        keyToCluster[key]?.let { return it to GalleryCoverClusterConfidence.CANONICAL_ASSET }
      }
      val outcome = entry.outcome as? CoverInspectionOutcome.Valid ?: return null
      for (cluster in clusters) {
        val matched =
          cluster.validEntries.any { existing ->
            val mOutcome = existing.outcome as? CoverInspectionOutcome.Valid ?: return@any false
            CoverImageProcessor.compareSignatures(
              a = outcome.signature,
              b = mOutcome.signature,
              aspectA = outcome.metrics.aspectRatio,
              aspectB = mOutcome.metrics.aspectRatio,
            ).isDuplicate
          }
        if (matched) {
          return cluster to GalleryCoverClusterConfidence.PERCEPTUAL_HIGH
        }
      }
      return null
    }

    fun choosePreferredValidEntry(orderedValid: List<InspectedCandidateEntry>): InspectedCandidateEntry {
      if (orderedValid.size <= 1) return orderedValid.first()
      val best = orderedValid.first()
      val bestIsFallbackOnly = best.candidate.isWorkFallback && !best.candidate.matchesIsbn
      if (bestIsFallbackOnly && findVisualClusterMatch(best) != null) {
        val uncollidingSpecific =
          orderedValid.firstOrNull { cand ->
            (!cand.candidate.isWorkFallback || cand.candidate.matchesIsbn) &&
              findVisualClusterMatch(cand) == null
          }
        if (uncollidingSpecific != null) return uncollidingSpecific
      }
      return best
    }

    val batchSize = 4
    var inspectedCount = 0
    var index = 0
    while (index < inspectBudget) {
      val validatedSlotCount = clusters.count { it.isLevel2Refined }
      if (validatedSlotCount >= targetSlots && index > 0) {
        break
      }
      val remainingNeeded = (targetSlots - validatedSlotCount).coerceAtLeast(1)
      val end = minOf(inspectBudget, index + minOf(batchSize, remainingNeeded))
      val batch = inspectPool.subList(index, end)
      val batchAnalyses =
        coroutineScope {
          batch.map { edition ->
            async {
              val consolidated = CoverRanker.consolidateForGallery(edition.coverCandidates)
              if (consolidated.isEmpty()) {
                Triple(edition, emptyList<InspectedCandidateEntry>(), emptyList<CoverCandidate>())
              } else {
                val toCheck = consolidated.take(3)
                val uncheckedTail = consolidated.drop(toCheck.size)
                val inspected = toCheck.map { c -> inspectCandidateWithOutcome(c) }
                Triple(edition, inspected, uncheckedTail)
              }
            }
          }.awaitAll()
        }

      for ((edition, inspected, uncheckedTail) in batchAnalyses) {
        inspectedIds.add(edition.candidateId)
        inspectedCount++

        val validList =
          inspected
            .filter { it.outcome is CoverInspectionOutcome.Valid }
            .sortedByDescending { entry ->
              val outcome = entry.outcome as CoverInspectionOutcome.Valid
              clusterSelectionPriority(entry.candidate, outcome)
            }
        val transientCandidates =
          inspected
            .filter { it.outcome is CoverInspectionOutcome.TransientFailure }
            .map { it.candidate }
        val fallbackTail = transientCandidates + uncheckedTail

        if (validList.isEmpty() && fallbackTail.isEmpty()) {
          updatedEditionById[edition.candidateId] =
            edition.copy(
              coverCandidates = emptyList(),
              suppressDuplicateGalleryCover = false,
            )
          recordCoverless(edition.candidateId)
          continue
        }

        if (validList.isEmpty()) {
          updatedEditionById[edition.candidateId] =
            edition.copy(
              coverCandidates = fallbackTail,
              suppressDuplicateGalleryCover = false,
            )
          val topFallback = fallbackTail.first()
          val fKey =
            topFallback.identityKey?.takeIf { it.isNotBlank() }
              ?: CoverRanker.coverIdentityKey(topFallback.imageUrl)
          val match = urlToCluster[topFallback.imageUrl] ?: fKey.takeIf { it.isNotBlank() }?.let { keyToCluster[it] }
          if (match != null) {
            match.fallbackCovers.add(topFallback)
            if (match.editions.none { it.candidateId == edition.candidateId }) {
              match.editions.add(edition)
            }
            registerClusterLookup(match, topFallback.imageUrl, fKey)
          } else {
            val created =
              MutableGalleryCluster(
                fallbackCovers = mutableListOf(topFallback),
                editions = mutableListOf(edition),
                confidence = GalleryCoverClusterConfidence.EXACT_URL,
                isLevel2Refined = false,
              )
            clusters.add(created)
            registerClusterLookup(created, topFallback.imageUrl, fKey)
          }
          continue
        }

        val chosen = choosePreferredValidEntry(validList)
        val orderedCandidates =
          (listOf(chosen.candidate) +
            validList.filter { it.candidate.imageUrl != chosen.candidate.imageUrl }.map { it.candidate } +
            fallbackTail)
        val updatedEdition =
          edition.copy(
            coverCandidates = orderedCandidates,
            suppressDuplicateGalleryCover = false,
          )
        updatedEditionById[edition.candidateId] = updatedEdition

        val chosenUrl = chosen.candidate.imageUrl
        val chosenKey =
          chosen.candidate.identityKey?.takeIf { it.isNotBlank() }
            ?: CoverRanker.coverIdentityKey(chosenUrl)
        val clusterMatch = findVisualClusterMatch(chosen)
        if (clusterMatch != null) {
          val (targetCluster, matchConfidence) = clusterMatch
          targetCluster.validEntries.add(chosen)
          if (targetCluster.editions.none { it.candidateId == updatedEdition.candidateId }) {
            targetCluster.editions.add(updatedEdition)
          }
          targetCluster.isLevel2Refined = true
          if (matchConfidence.ordinal > targetCluster.confidence.ordinal) {
            targetCluster.confidence = matchConfidence
          }
          registerClusterLookup(targetCluster, chosenUrl, chosenKey)
        } else {
          val created =
            MutableGalleryCluster(
              validEntries = mutableListOf(chosen),
              editions = mutableListOf(updatedEdition),
              confidence = GalleryCoverClusterConfidence.EXACT_URL,
              isLevel2Refined = true,
            )
          clusters.add(created)
          registerClusterLookup(created, chosenUrl, chosenKey)
        }
      }
      index = end
    }

    // Attach remaining uninspected editions (tail beyond window/budget and secondary tier when collapsed)
    // to existing slots or unrefined Level-1 slots without dropping or duplicating assets.
    for (edition in group.editions) {
      if (edition.candidateId in inspectedIds) continue
      val consolidated = CoverRanker.consolidateForGallery(edition.coverCandidates)
      val cleanEdition =
        edition.copy(
          coverCandidates = consolidated,
          suppressDuplicateGalleryCover = false,
        )
      updatedEditionById[edition.candidateId] = cleanEdition
      if (consolidated.isEmpty()) {
        recordCoverless(edition.candidateId)
        continue
      }
      val primary = consolidated.first()
      val primaryUrl = primary.imageUrl
      val primaryKey =
        primary.identityKey?.takeIf { it.isNotBlank() } ?: CoverRanker.coverIdentityKey(primaryUrl)
      val matchedCluster =
        urlToCluster[primaryUrl] ?: primaryKey.takeIf { it.isNotBlank() }?.let { keyToCluster[it] }
      if (matchedCluster != null) {
        matchedCluster.fallbackCovers.add(primary)
        if (matchedCluster.editions.none { it.candidateId == cleanEdition.candidateId }) {
          matchedCluster.editions.add(cleanEdition)
        }
        registerClusterLookup(matchedCluster, primaryUrl, primaryKey)
      } else {
        val created =
          MutableGalleryCluster(
            fallbackCovers = mutableListOf(primary),
            editions = mutableListOf(cleanEdition),
            confidence = GalleryCoverClusterConfidence.EXACT_URL,
            isLevel2Refined = false,
          )
        clusters.add(created)
        registerClusterLookup(created, primaryUrl, primaryKey)
      }
    }

    val consolidatedStubIds = HashSet<String>()
    val slots =
      clusters.mapIndexed { slotIdx, cluster ->
        val clusterCanConsolidateStubs =
          cluster.isLevel2Refined ||
            cluster.confidence != GalleryCoverClusterConfidence.EXACT_URL ||
            cluster.assetKeys.isNotEmpty()
        val clusterConsolidation =
          if (clusterCanConsolidateStubs && cluster.editions.size > 1) {
            WorkGroupingEngine.consolidateIncompleteEditionsInVisualCluster(
              clusterEditions = cluster.editions,
              sharedValidatedCover = cluster.isLevel2Refined,
            )
          } else {
            WorkGroupingEngine.VisualClusterEditionConsolidation(
              survivingEditions = cluster.editions,
              removedStubIds = emptySet(),
            )
          }
        for (stubId in clusterConsolidation.removedStubIds) {
          consolidatedStubIds.add(stubId)
          updatedEditionById.remove(stubId)
          coverlessPrimary.remove(stubId)
          coverlessSecondary.remove(stubId)
        }
        val survivingClusterEditions =
          clusterConsolidation.survivingEditions.map { ed ->
            updatedEditionById[ed.candidateId] = ed
            ed
          }

        val winner =
          if (cluster.validEntries.isNotEmpty()) {
            val bestValid =
              cluster.validEntries.maxByOrNull { entry ->
                val outcome = entry.outcome as CoverInspectionOutcome.Valid
                clusterSelectionPriority(entry.candidate, outcome)
              }!!
            val allPool =
              cluster.validEntries.map { it.candidate } + cluster.fallbackCovers
            val mergedFallbacks =
              allPool
                .flatMap { listOf(it.imageUrl) + it.fallbackImageUrls }
                .mapNotNull(CoverRanker::normalizeCoverUrl)
                .filter { it != bestValid.candidate.imageUrl }
                .distinct()
                .take(8)
            bestValid.candidate.copy(
              matchesIsbn = allPool.any { it.matchesIsbn },
              matchesPublisherYear = allPool.any { it.matchesPublisherYear },
              matchesLanguage = allPool.any { it.matchesLanguage },
              isWorkFallback = allPool.all { it.isWorkFallback },
              fallbackImageUrls = mergedFallbacks,
              visualQualityScore = allPool.mapNotNull { it.visualQualityScore }.maxOrNull(),
            )
          } else {
            val bestFallback =
              cluster.fallbackCovers.maxByOrNull { c ->
                CoverRanker.scoreCandidateForGallery(c) + (c.visualQualityScore ?: 0)
              }!!
            val mergedFallbacks =
              cluster.fallbackCovers
                .flatMap { listOf(it.imageUrl) + it.fallbackImageUrls }
                .mapNotNull(CoverRanker::normalizeCoverUrl)
                .filter { it != bestFallback.imageUrl }
                .distinct()
                .take(8)
            bestFallback.copy(
              matchesIsbn = cluster.fallbackCovers.any { it.matchesIsbn },
              matchesPublisherYear = cluster.fallbackCovers.any { it.matchesPublisherYear },
              matchesLanguage = cluster.fallbackCovers.any { it.matchesLanguage },
              isWorkFallback = cluster.fallbackCovers.all { it.isWorkFallback },
              fallbackImageUrls = mergedFallbacks,
            )
          }

        val sortedSlotEditions =
          survivingClusterEditions.sortedWith(
            compareBy<SearchEditionCandidate> { if (it.candidateId in primaryTierIds) 0 else 1 }
              .thenBy { it.languageTierRank }
              .thenBy { if (it.hasLanguageConflict) 1 else 0 }
              .thenByDescending { it.reliabilityScore }
              .thenByDescending { if (it.bestIsbn != null) 1 else 0 }
              .thenByDescending { it.publicationYear ?: 0 }
          )
        val primaryEdition = sortedSlotEditions.first()
        val isSecondaryTier = sortedSlotEditions.none { it.candidateId in primaryTierIds }
        val baseKey = cluster.assetKeys.firstOrNull()?.takeIf { it.isNotBlank() } ?: winner.imageUrl
        GalleryCoverSlot(
          slotId = "slot_${slotIdx}_${baseKey.hashCode().toUInt().toString(16)}",
          representativeCover = winner,
          editionIds = sortedSlotEditions.map { it.candidateId }.distinct(),
          primaryEditionId = primaryEdition.candidateId,
          clusterConfidence = cluster.confidence,
          isSecondaryLanguageTier = isSecondaryTier,
          isLevel2Refined = cluster.isLevel2Refined,
        )
      }

    val refinedEditions =
      group.editions
        .filterNot { it.candidateId in consolidatedStubIds }
        .map { original ->
          updatedEditionById[original.candidateId] ?: original.copy(suppressDuplicateGalleryCover = false)
        }
    val allPoolInspected = inspectPool.all { it.candidateId in inspectedIds }
    val presentation =
      GalleryCoverPresentation(
        slots = slots,
        coverlessEditionIds = coverlessPrimary.distinct(),
        secondaryCoverlessEditionIds = coverlessSecondary.distinct(),
        hasAnyValidatedCover = slots.isNotEmpty(),
        inspectedEditionCount = inspectedCount,
        inspectedSlotCount = slots.count { it.isLevel2Refined },
        isFullyRefined = allPoolInspected && (includeSecondaryTier || group.secondaryTierEditions.isEmpty()),
      )

    return group.copy(
      editions = refinedEditions,
      galleryPresentation = presentation,
    )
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
        CoverImageProcessor.analyzeBytes(
          url = canonicalUrl,
          contentType = payload.contentType,
          bytes = payload.bytes,
          skipGooglePixelPlaceholderCheck = payload.alreadyPlaceholderChecked,
        )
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
    val alreadyPlaceholderChecked: Boolean,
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
                val alreadyPlaceholderChecked = resp.header("X-Dipe-Placeholder-Checked") == "1"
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
                      alreadyPlaceholderChecked = alreadyPlaceholderChecked,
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
    private const val DISK_CACHE_FILE_NAME = "cover_intelligence_cache_v3.json"
    private const val MAX_IMAGE_BYTES = 8L * 1024L * 1024L
    private const val VALID_CACHE_TTL_MS = 7L * 24L * 60L * 60L * 1000L
    private const val INVALID_CACHE_TTL_MS = 12L * 60L * 60L * 1000L
  }
}
