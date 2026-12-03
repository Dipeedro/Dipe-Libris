package com.example.core.bibliographic.domain

import com.example.core.model.BibliographicMath
import com.example.core.model.EditionFormat
import com.example.core.model.LanguageConfidence
import com.example.core.model.LanguageTier
import com.example.core.model.MatchTier
import com.example.core.model.MetadataSource
import com.example.core.model.SearchEditionCandidate
import com.example.core.model.SearchWorkGroup
import com.example.core.model.TitleBundleKind
import com.example.core.model.TitleStructure
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.ln

data class GroupedSearchOutcome(
  val primaryGroups: List<SearchWorkGroup>,
  val secondaryGroups: List<SearchWorkGroup>,
  val derivativeGroups: List<SearchWorkGroup> = emptyList(),
)

object WorkGroupingEngine {

  private val audioIntentRegex =
    Regex("\\b(audio|audiobook|audiolivro|audivel|cd)\\b", RegexOption.IGNORE_CASE)
  private val portugueseTitleCuesRegex =
    Regex("\\b(jogos|vorazes|senhor|aneis|principe|pequeno|memorias|casmurro)\\b", RegexOption.IGNORE_CASE)

  private data class EvaluatedCandidate(
    val candidate: SearchEditionCandidate,
    val evaluation: CandidateMatchEvaluation,
    val titleStructure: TitleStructure,
  )

  private data class RankedGroupKey(
    val group: SearchWorkGroup,
    val matchTierRank: Int,
    val identityMatchBucket: Int,
    val hasCanonicalAuthorConsensus: Boolean,
    val independentSourcesCount: Int,
    val bundleRankOrder: Int,
    val volumeNumber: Int,
    val languageTierRank: Int,
    val workPopularityBucket: Int,
    val maxAuthorScore: Int,
    val bestEditionQualityScore: Int,
  )

  fun groupCandidates(
    rawCandidates: List<SearchEditionCandidate>,
    preferredLanguage: String? = null,
    parsedIntent: ParsedSearchIntent? = null,
  ): List<SearchWorkGroup> {
    val separated = groupSeparated(rawCandidates, preferredLanguage, parsedIntent)
    return separated.primaryGroups + separated.secondaryGroups + separated.derivativeGroups
  }

  fun groupSeparated(
    rawCandidates: List<SearchEditionCandidate>,
    preferredLanguage: String? = null,
    parsedIntent: ParsedSearchIntent? = null,
  ): GroupedSearchOutcome {
    if (rawCandidates.isEmpty()) return GroupedSearchOutcome(emptyList(), emptyList(), emptyList())

    val explicitRequestedLang = parsedIntent?.explicitLanguageRequest
    val sanitizedCandidates = mutableListOf<SearchEditionCandidate>()

    for (raw in rawCandidates) {
      val cleanTitle = BibliographicMath.sanitizeDisplayText(raw.workTitle) ?: continue
      val parsed13 = BibliographicMath.parseIsbn(raw.isbn13)
      val parsed10 = BibliographicMath.parseIsbn(raw.isbn10)
      val isbn13 = parsed13?.isbn13 ?: parsed10?.isbn13
      val isbn10 = parsed10?.isbn10 ?: parsed13?.isbn10

      val langAssessment =
        if (raw.languageConfidenceName == null || explicitRequestedLang != null) {
          BibliographicMath.assessLanguage(
            explicitLanguageRaw = raw.canonicalLanguageTag ?: raw.language,
            isbn13Or10 = isbn13 ?: isbn10,
            publisher = raw.publisher,
            editionTitle = raw.editionTitle ?: cleanTitle,
            explicitRequestedLanguage = explicitRequestedLang,
          )
        } else {
          null
        }

      val normLang = langAssessment?.normalizedCode ?: BibliographicMath.normalizeLanguageCode(raw.language)
      val canonicalLang = langAssessment?.canonicalTag ?: raw.canonicalLanguageTag ?: normLang
      val tierRank = langAssessment?.tier?.rank ?: raw.languageTierRank
      val confName = langAssessment?.confidence?.name ?: raw.languageConfidenceName ?: LanguageConfidence.UNCERTAIN.name
      val hasConflict = langAssessment?.hasConflict ?: raw.hasLanguageConflict

      val covers = CoverRanker.rankAndDeduplicate(raw.coverCandidates)
      val synopses = SynopsisSelector.rankAndDeduplicate(raw.synopsisCandidates, preferredLanguage, normLang)

      val cleaned =
        raw.copy(
          workTitle = cleanTitle,
          subtitle = BibliographicMath.sanitizeDisplayText(raw.subtitle),
          originalTitle = BibliographicMath.sanitizeDisplayText(raw.originalTitle),
          editionTitle = BibliographicMath.sanitizeDisplayText(raw.editionTitle),
          publisher = BibliographicMath.sanitizeDisplayText(raw.publisher),
          isbn13 = isbn13,
          isbn10 = isbn10,
          language = normLang,
          canonicalLanguageTag = canonicalLang,
          languageTierRank = tierRank,
          languageConfidenceName = confName,
          hasLanguageConflict = hasConflict,
          coverCandidates = covers,
          synopsisCandidates = synopses,
        )
      sanitizedCandidates.add(cleaned)
    }

    if (sanitizedCandidates.isEmpty()) return GroupedSearchOutcome(emptyList(), emptyList(), emptyList())

    // Etapas C & D: Avaliação em lote com consenso de autor canônico e ponte bilíngue
    val classified = RelevanceAndDerivativeFilter.classifyBatch(sanitizedCandidates, parsedIntent)
    val acceptedItems =
      classified.mapNotNull { (cand, eval) ->
        if (!eval.accepted) return@mapNotNull null
        val enriched =
          cand.copy(
            queryMatchScore = maxOf(cand.queryMatchScore, eval.queryMatchScore),
            reliabilityScore = computeEditionReliability(cand, preferredLanguage),
          )
        val primaryDisplayForStruct =
          enriched.editionTitle?.takeIf {
            eval.matchedField == MatchedTitleField.EDITION_TITLE &&
              enriched.languageTierRank <= LanguageTier.PT_UNCERTAIN.rank
          } ?: enriched.workTitle
        val struct = BibliographicMath.extractTitleStructure(primaryDisplayForStruct, enriched.subtitle)
        EvaluatedCandidate(enriched, eval, struct)
      }

    if (acceptedItems.isEmpty()) return GroupedSearchOutcome(emptyList(), emptyList(), emptyList())

    val isPredominantlyAuthor =
      RelevanceAndDerivativeFilter.isPredominantlyAuthorQuery(
        evaluations = acceptedItems.map { it.evaluation },
        intent = parsedIntent,
      )

    // Passo E1: Deduplicação de Editions (isolando literárias vs derivadas)
    val literaryMerged = deduplicateEditions(acceptedItems.filter { !it.evaluation.isAcademicOrDerivative && it.evaluation.matchTier != MatchTier.DERIVATIVE_OR_ACADEMIC }, preferredLanguage)
    val derivativeMerged = deduplicateEditions(acceptedItems.filter { it.evaluation.isAcademicOrDerivative || it.evaluation.matchTier == MatchTier.DERIVATIVE_OR_ACADEMIC }, preferredLanguage)

    // Passo E2 & F: Consolidação em Works com barreiras estruturais e ordenação lexicográfica
    val literaryRanked =
      buildAndRankWorkBuckets(
        items = literaryMerged,
        preferredLanguage = preferredLanguage,
        parsedIntent = parsedIntent,
        isPredominantlyAuthor = isPredominantlyAuthor,
        isDerivativeClass = false,
      )
    val derivativeRanked =
      buildAndRankWorkBuckets(
        items = derivativeMerged,
        preferredLanguage = preferredLanguage,
        parsedIntent = parsedIntent,
        isPredominantlyAuthor = isPredominantlyAuthor,
        isDerivativeClass = true,
      )

    val primaryCutoffRank = LanguageTier.EN.rank
    val primaryGroups = literaryRanked.filter { it.primaryLanguageTierRank <= primaryCutoffRank }
    val secondaryGroups = literaryRanked.filter { it.primaryLanguageTierRank > primaryCutoffRank }

    return ensureUniqueGroupIds(
      primaryGroups = primaryGroups,
      secondaryGroups = secondaryGroups,
      derivativeGroups = derivativeRanked,
    )
  }

  private fun deduplicateEditions(
    items: List<EvaluatedCandidate>,
    preferredLanguage: String?,
  ): List<EvaluatedCandidate> {
    if (items.isEmpty()) return emptyList()
    val (bridgeItems, realItems) = items.partition { it.candidate.candidateId.startsWith("wd_bridge_") }
    if (realItems.isEmpty()) return bridgeItems

    val mergedEditions = mutableListOf<EvaluatedCandidate>()
    val isbn13Index = HashMap<String, MutableList<Int>>()
    val isbn10Index = HashMap<String, MutableList<Int>>()
    val extIdIndex = HashMap<String, MutableList<Int>>()
    val titleIndex = HashMap<String, MutableList<Int>>()
    val sourceEditionKeys = listOf("openlibrary_edition", "google_books_id", "apple_books_track_id")

    fun indexCandidate(idx: Int, cand: SearchEditionCandidate, struct: TitleStructure) {
      val canonicalIsbn = EditionIdentityEngine.resolveCanonicalIsbnPair(cand)
      canonicalIsbn.isbn13?.let { isbn13Index.getOrPut(it) { mutableListOf() }.addDistinct(idx) }
      canonicalIsbn.isbn10?.let { isbn10Index.getOrPut(it) { mutableListOf() }.addDistinct(idx) }
      for (idKey in sourceEditionKeys) {
        val extVal = cand.externalIds[idKey]?.takeIf { it.isNotBlank() } ?: continue
        extIdIndex.getOrPut("$idKey:$extVal") { mutableListOf() }.addDistinct(idx)
      }
      extractComparisonTitleKeys(cand, struct).forEach { tk ->
        titleIndex.getOrPut(tk) { mutableListOf() }.addDistinct(idx)
      }
    }

    for (item in realItems) {
      val cand = item.candidate
      val candidateIndices = linkedSetOf<Int>()
      val canonicalIsbn = EditionIdentityEngine.resolveCanonicalIsbnPair(cand)
      canonicalIsbn.isbn13?.let { isbn13Index[it]?.let(candidateIndices::addAll) }
      canonicalIsbn.isbn10?.let { isbn10Index[it]?.let(candidateIndices::addAll) }
      for (idKey in sourceEditionKeys) {
        val extVal = cand.externalIds[idKey]?.takeIf { it.isNotBlank() } ?: continue
        extIdIndex["$idKey:$extVal"]?.let(candidateIndices::addAll)
      }
      extractComparisonTitleKeys(cand, item.titleStructure).forEach { tk ->
        titleIndex[tk]?.let(candidateIndices::addAll)
      }

      var bestIdx = -1
      var bestScore = -1
      for (idx in candidateIndices) {
        val existing = mergedEditions[idx]
        val assessment =
          EditionIdentityEngine.assessMatch(
            a = existing.candidate,
            b = cand,
            structA = existing.titleStructure,
            structB = item.titleStructure,
          )
        if (assessment.shouldMerge && assessment.confidenceScore > bestScore) {
          bestScore = assessment.confidenceScore
          bestIdx = idx
        }
      }

      if (bestIdx >= 0) {
        val prev = mergedEditions[bestIdx]
        val mergedCand =
          EditionIdentityEngine.consolidateEditions(
            a = prev.candidate,
            b = cand,
            preferredLanguage = preferredLanguage,
            reliabilityScorer = ::computeEditionReliability,
            languageResolver = { p, s, pref ->
              val d = resolveMergedLanguage(p, s, pref)
              EditionIdentityEngine.ConsolidatedLanguage(
                language = d.language,
                canonicalTag = d.canonicalTag,
                tierRank = d.tierRank,
                confidenceName = d.confidenceName,
                hasConflict = d.hasConflict,
              )
            },
            localizedTitleChecker = ::looksPortugueseLike,
          )
        val mergedEval = combineEvaluations(prev.evaluation, item.evaluation)
        val mergedStruct =
          if (prev.evaluation.matchTier.rank <= item.evaluation.matchTier.rank) prev.titleStructure else item.titleStructure
        mergedEditions[bestIdx] = EvaluatedCandidate(mergedCand, mergedEval, mergedStruct)
        indexCandidate(bestIdx, mergedCand, mergedStruct)
      } else {
        val newIdx = mergedEditions.size
        mergedEditions.add(item)
        indexCandidate(newIdx, cand, item.titleStructure)
      }
    }
    return mergedEditions + bridgeItems
  }

  private fun extractComparisonTitleKeys(cand: SearchEditionCandidate, struct: TitleStructure): Set<String> =
    buildSet {
      EditionIdentityEngine.normalizeComparisonText(struct.coreNormalized).takeIf { it.isNotBlank() }?.let(::add)
      EditionIdentityEngine.normalizeComparisonText(struct.baseNormalizedWithArticle).takeIf { it.isNotBlank() }?.let(::add)
      cand.editionTitle?.let {
        EditionIdentityEngine.normalizeComparisonText(it.substringBefore(':').substringBefore('('))
      }?.takeIf { it.isNotBlank() }?.let(::add)
      cand.originalTitle?.let {
        EditionIdentityEngine.normalizeComparisonText(it.substringBefore(':').substringBefore('('))
      }?.takeIf { it.isNotBlank() }?.let(::add)
      EditionIdentityEngine.normalizeComparisonText(
        cand.workTitle.substringBefore(':').substringBefore('(')
      ).takeIf { it.isNotBlank() }?.let(::add)
    }

  private fun buildAndRankWorkBuckets(
    items: List<EvaluatedCandidate>,
    preferredLanguage: String?,
    parsedIntent: ParsedSearchIntent?,
    isPredominantlyAuthor: Boolean,
    isDerivativeClass: Boolean,
  ): List<SearchWorkGroup> {
    if (items.isEmpty()) return emptyList()

    val workBuckets = mutableListOf<MutableList<EvaluatedCandidate>>()
    val workKeyToBucket = HashMap<String, MutableList<Int>>()
    val wikidataToBucket = HashMap<String, MutableList<Int>>()
    val coreTitleToBuckets = HashMap<String, MutableList<Int>>()
    val surnameToBuckets = HashMap<String, MutableList<Int>>()

    for (item in items) {
      val cand = item.candidate
      var matchedBucket = -1
      val checked = HashSet<Int>()
      val cachedSurname = BibliographicMath.normalizeAuthorSurname(cand.primaryAuthorsText)

      val wKey = cand.externalWorkKey
      if (wKey != null) {
        val buckets = workKeyToBucket[wKey].orEmpty()
        matchedBucket =
          buckets.firstOrNull { bIdx ->
            checked.add(bIdx)
            bucketMatchesCandidate(workBuckets[bIdx], item)
          } ?: -1
      }

      val wdKey = cand.externalIds["wikidata_work"]
      if (matchedBucket < 0 && wdKey != null) {
        val buckets = wikidataToBucket[wdKey].orEmpty()
        matchedBucket =
          buckets.firstOrNull { bIdx ->
            if (!checked.add(bIdx)) false
            else bucketMatchesCandidate(workBuckets[bIdx], item)
          } ?: -1
      }

      if (matchedBucket < 0) {
        val candidateIndices = linkedSetOf<Int>()
        extractTitleLookupKeys(cand, item.titleStructure).forEach { key ->
          coreTitleToBuckets[key]?.let { candidateIndices.addAll(it) }
        }
        if (cachedSurname.isNotEmpty()) {
          surnameToBuckets[cachedSurname]?.let { candidateIndices.addAll(it) }
        }
        matchedBucket =
          candidateIndices.firstOrNull { bIdx ->
            if (!checked.add(bIdx)) false
            else bucketMatchesCandidate(workBuckets[bIdx], item)
          } ?: -1
      }

      val targetIdx =
        if (matchedBucket >= 0) {
          workBuckets[matchedBucket].add(item)
          matchedBucket
        } else {
          val newIdx = workBuckets.size
          workBuckets.add(mutableListOf(item))
          newIdx
        }

      if (wKey != null) workKeyToBucket.getOrPut(wKey) { mutableListOf() }.addDistinct(targetIdx)
      if (wdKey != null) wikidataToBucket.getOrPut(wdKey) { mutableListOf() }.addDistinct(targetIdx)
      extractTitleLookupKeys(cand, item.titleStructure).forEach { key ->
        coreTitleToBuckets.getOrPut(key) { mutableListOf() }.addDistinct(targetIdx)
      }
      if (cachedSurname.isNotEmpty()) {
        surnameToBuckets.getOrPut(cachedSurname) { mutableListOf() }.addDistinct(targetIdx)
      }
    }

    val rankedKeys =
      workBuckets.mapNotNull { bucketItems ->
        val visibleItems = bucketItems.filterNot { it.candidate.candidateId.startsWith("wd_bridge_") }
        if (visibleItems.isEmpty()) return@mapNotNull null

        val sortedItems =
          visibleItems.sortedWith(
            compareBy<EvaluatedCandidate> { it.candidate.languageTierRank }
              .thenByDescending { editionSelectionScore(it.candidate, it.evaluation) }
          )
        val sortedEditions = sortedItems.map { it.candidate }
        val allBucketEditions = bucketItems.map { it.candidate }
        val primary = sortedEditions.first()
        val bestTier =
          sortedItems.minByOrNull { it.evaluation.matchTier.rank }?.evaluation?.matchTier
            ?: MatchTier.EXACT_WORK
        val bestBundleKind =
          sortedItems
            .groupingBy { it.titleStructure.bundleKind }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key ?: TitleBundleKind.SINGLE

        val canonicalTitle = pickCanonicalTitle(sortedEditions, preferredLanguage)
        val canonicalNorm = BibliographicMath.normalizeBaseTitle(canonicalTitle)
        val subtitle =
          sortedEditions.firstNotNullOfOrNull { ed ->
            ed.subtitle?.takeIf { s -> s.isNotBlank() && BibliographicMath.normalizeBaseTitle(s) != canonicalNorm }
          }
        val originalTitle = pickOriginalTitle(allBucketEditions, canonicalTitle)
        val enrichedEditions =
          CoverRanker.applyGalleryCoverHygieneToEditions(
            if (originalTitle != null) {
              val origNorm = BibliographicMath.normalizeBaseTitle(originalTitle)
              sortedEditions.map { ed ->
                val edTitleNorm =
                  BibliographicMath.normalizeBaseTitle(ed.editionTitle?.takeIf { it.isNotBlank() } ?: ed.workTitle)
                if (ed.originalTitle.isNullOrBlank() && origNorm != edTitleNorm) {
                  ed.copy(originalTitle = originalTitle)
                } else {
                  ed
                }
              }
            } else {
              sortedEditions
            }
          )
        val externalWorkKey =
          enrichedEditions.firstNotNullOfOrNull { it.externalWorkKey }
            ?: allBucketEditions.firstNotNullOfOrNull { it.externalWorkKey }
        val primaryAuthors =
          enrichedEditions
            .flatMap { it.contributors }
            .filter { it.role.isPrimaryWorkRole }
            .distinctBy { BibliographicMath.normalizeText(it.name) }
            .ifEmpty {
              enrichedEditions
                .flatMap { it.contributors }
                .distinctBy { BibliographicMath.normalizeText(it.name) }
                .take(2)
            }
        val allCategories = enrichedEditions.flatMap { it.categories }.distinct()
        val suggestedGenreSlug = GenreSuggester.suggestSlug(allCategories, canonicalTitle)
        val allSources = enrichedEditions.flatMap { it.sources }.distinct()
        val workPopScore = computeWorkPopularityScore(allBucketEditions, allSources)
        val bestEval = sortedItems.maxByOrNull { it.evaluation.queryMatchScore }?.evaluation
        val queryRelevance =
          if (isPredominantlyAuthor) {
            bestEval?.authorMatchScore ?: 0
          } else {
            bestEval?.queryMatchScore ?: 0
          }
        val bestTierRank = enrichedEditions.minOfOrNull { it.languageTierRank } ?: LanguageTier.UNKNOWN.rank
        val totalHints =
          allBucketEditions.maxOfOrNull { it.workEditionCount }?.takeIf { it > enrichedEditions.size }
        val repStruct = sortedItems.first().titleStructure
        val subtitleForGroupId = subtitle ?: repStruct.subtitleNormalized.takeIf { it.isNotBlank() }

        val deterministicGroupId =
          buildDeterministicGroupId(
            externalWorkKey = externalWorkKey,
            canonicalTitle = canonicalTitle,
            subtitle = subtitleForGroupId,
            authorName = primaryAuthors.firstOrNull()?.name,
            volumeNumber = repStruct.volumeNumber,
            bundleKind = bestBundleKind,
            isDerivative = isDerivativeClass,
          )

        val presentation = CoverRanker.buildLevel1GalleryPresentation(enrichedEditions)
        val group =
          SearchWorkGroup(
            groupId = deterministicGroupId,
            canonicalTitle = canonicalTitle,
            subtitle = subtitle,
            originalTitle = originalTitle,
            primaryAuthors = primaryAuthors,
            externalWorkKey = externalWorkKey,
            suggestedGenreSlug = suggestedGenreSlug,
            editions = enrichedEditions,
            sources = allSources,
            localMatchedWorkId = primary.localExistingWorkId,
            workPopularityScore = workPopScore,
            queryRelevanceScore = queryRelevance,
            primaryLanguageTierRank = bestTierRank,
            totalAvailableEditionsHint = totalHints,
            matchTierName = bestTier.name,
            bundleKindName = bestBundleKind.name,
            galleryPresentation = presentation,
          )

        val bundleOrder =
          if (parsedIntent?.wantsBoxOrCollection == true) {
            when (bestBundleKind) {
              TitleBundleKind.COLLECTION_OR_BOX -> 0
              TitleBundleKind.OMNIBUS_SINGLE_VOLUME -> 1
              TitleBundleKind.SINGLE -> 2
              TitleBundleKind.SERIES_VOLUME -> 3
            }
          } else {
            when (bestBundleKind) {
              TitleBundleKind.SINGLE -> 0
              TitleBundleKind.OMNIBUS_SINGLE_VOLUME -> 1
              TitleBundleKind.SERIES_VOLUME -> 2
              TitleBundleKind.COLLECTION_OR_BOX -> 3
            }
          }
        val popBucket = computePopularityBucket(workPopScore)
        val bestEditionQuality = sortedItems.maxOfOrNull { editionSelectionScore(it.candidate, it.evaluation) } ?: 0

        RankedGroupKey(
          group = group,
          matchTierRank = bestTier.rank,
          identityMatchBucket = sortedItems.maxOfOrNull { it.evaluation.identityMatchBucket } ?: 0,
          hasCanonicalAuthorConsensus = sortedItems.any { it.evaluation.hasCanonicalAuthorConsensus },
          independentSourcesCount = allSources.distinct().size.coerceAtMost(3),
          bundleRankOrder = bundleOrder,
          volumeNumber = repStruct.volumeNumber ?: 0,
          languageTierRank = bestTierRank,
          workPopularityBucket = popBucket,
          maxAuthorScore = sortedItems.maxOfOrNull { it.evaluation.authorMatchScore } ?: 0,
          bestEditionQualityScore = bestEditionQuality,
        )
      }

    // Passo F: Comparador Lexicográfico Hierárquico (Identidade e Autor Canônico > Popularidade/Completude)
    val comparator =
      if (isPredominantlyAuthor) {
        Comparator<RankedGroupKey> { a, b ->
          compareValues(a.matchTierRank, b.matchTierRank).takeIf { it != 0 }?.let { return@Comparator it }
          compareValues(b.maxAuthorScore / 15, a.maxAuthorScore / 15).takeIf { it != 0 }?.let { return@Comparator it }
          compareValues(b.workPopularityBucket, a.workPopularityBucket).takeIf { it != 0 }?.let { return@Comparator it }
          compareValues(a.languageTierRank, b.languageTierRank).takeIf { it != 0 }?.let { return@Comparator it }
          compareValues(b.bestEditionQualityScore, a.bestEditionQualityScore)
        }
      } else {
        Comparator<RankedGroupKey> { a, b ->
          compareValues(a.matchTierRank, b.matchTierRank).takeIf { it != 0 }?.let { return@Comparator it }
          compareValues(b.identityMatchBucket, a.identityMatchBucket).takeIf { it != 0 }?.let { return@Comparator it }
          compareValues(b.hasCanonicalAuthorConsensus, a.hasCanonicalAuthorConsensus).takeIf { it != 0 }?.let { return@Comparator it }
          compareValues(b.independentSourcesCount, a.independentSourcesCount).takeIf { it != 0 }?.let { return@Comparator it }
          compareValues(a.bundleRankOrder, b.bundleRankOrder).takeIf { it != 0 }?.let { return@Comparator it }
          compareValues(a.volumeNumber, b.volumeNumber).takeIf { it != 0 }?.let { return@Comparator it }
          compareValues(a.languageTierRank, b.languageTierRank).takeIf { it != 0 }?.let { return@Comparator it }
          compareValues(b.workPopularityBucket, a.workPopularityBucket).takeIf { it != 0 }?.let { return@Comparator it }
          compareValues(b.bestEditionQualityScore, a.bestEditionQualityScore)
        }
      }

    return rankedKeys.sortedWith(comparator).map { it.group }
  }

  private fun bucketMatchesCandidate(
    bucket: List<EvaluatedCandidate>,
    incoming: EvaluatedCandidate,
  ): Boolean {
    if (hasExplicitVolumeConflict(bucket, incoming)) return false
    return bucket.asSequence().take(6).any { member -> belongsToSameWork(member, incoming) }
  }

  private fun MutableList<Int>.addDistinct(value: Int) {
    if (value !in this) add(value)
  }

  private fun extractTitleLookupKeys(cand: SearchEditionCandidate, struct: TitleStructure): Set<String> =
    buildSet {
      if (struct.coreNormalized.isNotEmpty()) add(struct.coreNormalized)
      cand.editionTitle?.let { BibliographicMath.normalizeTitleCore(it) }?.takeIf { it.isNotEmpty() }?.let { add(it) }
      cand.originalTitle?.let { BibliographicMath.normalizeTitleCore(it) }?.takeIf { it.isNotEmpty() }?.let { add(it) }
      BibliographicMath.normalizeTitleCore(cand.workTitle).takeIf { it.isNotEmpty() }?.let { add(it) }
    }

  private fun combineEvaluations(a: CandidateMatchEvaluation, b: CandidateMatchEvaluation): CandidateMatchEvaluation {
    val bestTier = if (a.matchTier.rank <= b.matchTier.rank) a.matchTier else b.matchTier
    return a.copy(
      queryMatchScore = maxOf(a.queryMatchScore, b.queryMatchScore),
      titleMatchScore = maxOf(a.titleMatchScore, b.titleMatchScore),
      authorMatchScore = maxOf(a.authorMatchScore, b.authorMatchScore),
      significantTokenCoverage = maxOf(a.significantTokenCoverage, b.significantTokenCoverage),
      matchTier = bestTier,
      identityMatchBucket = maxOf(a.identityMatchBucket, b.identityMatchBucket),
      isAcademicOrDerivative = a.isAcademicOrDerivative || b.isAcademicOrDerivative,
      hasCanonicalAuthorConsensus = a.hasCanonicalAuthorConsensus || b.hasCanonicalAuthorConsensus,
    )
  }

  private fun ensureUniqueGroupIds(
    primaryGroups: List<SearchWorkGroup>,
    secondaryGroups: List<SearchWorkGroup>,
    derivativeGroups: List<SearchWorkGroup>,
  ): GroupedSearchOutcome {
    val usedIds = HashSet<String>(primaryGroups.size + secondaryGroups.size + derivativeGroups.size)

    fun dedupList(list: List<SearchWorkGroup>): List<SearchWorkGroup> =
      list.map { group ->
        if (usedIds.add(group.groupId)) {
          group
        } else {
          var suffix = 2
          var candidateId = "${group.groupId}_$suffix"
          while (!usedIds.add(candidateId)) {
            suffix++
            candidateId = "${group.groupId}_$suffix"
          }
          group.copy(groupId = candidateId)
        }
      }

    return GroupedSearchOutcome(
      primaryGroups = dedupList(primaryGroups),
      secondaryGroups = dedupList(secondaryGroups),
      derivativeGroups = dedupList(derivativeGroups),
    )
  }

  private fun buildDeterministicGroupId(
    externalWorkKey: String?,
    canonicalTitle: String,
    subtitle: String?,
    authorName: String?,
    volumeNumber: Int?,
    bundleKind: TitleBundleKind,
    isDerivative: Boolean,
  ): String {
    val rawKey =
      buildString {
        append(externalWorkKey ?: BibliographicMath.normalizeBaseTitle(canonicalTitle))
        append('|')
        append(BibliographicMath.normalizeText(subtitle))
        append('|')
        append(BibliographicMath.normalizeAuthorSurname(authorName))
        append('|')
        append(volumeNumber ?: 0)
        append('|')
        append(bundleKind.name)
        append('|')
        append(if (isDerivative) "T7" else "W")
      }
    val digest = MessageDigest.getInstance("SHA-1").digest(rawKey.toByteArray(Charsets.UTF_8))
    val shortHex = digest.take(8).joinToString("") { "%02x".format(it) }
    val cleanSlug = BibliographicMath.normalizeTitleCore(canonicalTitle).replace(' ', '_').take(24)
    return "wg_${cleanSlug}_$shortHex"
  }

  private data class MergedLanguageDecision(
    val language: String?,
    val canonicalTag: String?,
    val tierRank: Int,
    val confidenceName: String,
    val hasConflict: Boolean,
  )

  private fun languageTrustRank(cand: SearchEditionCandidate): Int {
    val hasLang = !cand.canonicalLanguageTag.isNullOrBlank() || !cand.language.isNullOrBlank()
    if (!hasLang) return 0
    return when (cand.languageConfidenceName) {
      LanguageConfidence.CONFIRMED.name -> if (!cand.hasLanguageConflict) 4 else 3
      LanguageConfidence.INFERRED_WITH_CONFLICT.name -> 2
      else -> 1
    }
  }

  private fun areCompatiblePortugueseVariants(tagA: String, tagB: String): Boolean {
    if (tagA == tagB) return true
    return (tagA == "pt" && (tagB == "pt-br" || tagB == "pt-pt")) ||
      (tagB == "pt" && (tagA == "pt-br" || tagA == "pt-pt"))
  }

  private fun resolveMergedLanguage(
    primary: SearchEditionCandidate,
    secondary: SearchEditionCandidate,
    preferredLanguage: String?,
  ): MergedLanguageDecision {
    val tagA = (primary.canonicalLanguageTag ?: BibliographicMath.normalizeLanguageCode(primary.language))?.lowercase(Locale.ROOT)
    val tagB = (secondary.canonicalLanguageTag ?: BibliographicMath.normalizeLanguageCode(secondary.language))?.lowercase(Locale.ROOT)

    val languagesConflict =
      tagA != null &&
        tagB != null &&
        tagA != tagB &&
        !areCompatiblePortugueseVariants(tagA, tagB)

    val trustA = languageTrustRank(primary)
    val trustB = languageTrustRank(secondary)

    val donor =
      when {
        trustA > trustB -> primary
        trustB > trustA -> secondary
        tagA != null && tagB != null && areCompatiblePortugueseVariants(tagA, tagB) && tagA != tagB ->
          if (tagA == "pt-br" || tagA == "pt-pt") primary else secondary
        else -> {
          val normPref = BibliographicMath.normalizeLanguageCode(preferredLanguage)
          when {
            normPref != null && primary.language == normPref && secondary.language != normPref && trustA >= 3 -> primary
            normPref != null && secondary.language == normPref && primary.language != normPref && trustB >= 3 -> secondary
            else -> primary
          }
        }
      }
    val other = if (donor === primary) secondary else primary
    val donorCanonical = donor.canonicalLanguageTag ?: donor.language
    val donorNorm =
      BibliographicMath.normalizeLanguageCode(donor.language ?: donorCanonical)
        ?: other.language

    return MergedLanguageDecision(
      language = donorNorm,
      canonicalTag = donorCanonical ?: other.canonicalLanguageTag,
      tierRank = donor.languageTierRank,
      confidenceName = donor.languageConfidenceName ?: LanguageConfidence.UNCERTAIN.name,
      hasConflict = donor.hasLanguageConflict || other.hasLanguageConflict || languagesConflict,
    )
  }

  private fun hasExplicitVolumeConflict(
    bucket: List<EvaluatedCandidate>,
    incoming: EvaluatedCandidate,
  ): Boolean {
    val inVol = incoming.titleStructure.volumeNumber ?: return false
    return bucket.any { member ->
      val mVol = member.titleStructure.volumeNumber
      mVol != null && mVol != inVol
    }
  }

  fun mergeExpandedEditionsIntoGroup(
    workGroup: SearchWorkGroup,
    extraCandidates: List<SearchEditionCandidate>,
    preferredLanguage: String? = null,
    parsedIntent: ParsedSearchIntent? = null,
    reportedTotalEditions: Int? = null,
  ): SearchWorkGroup {
    if (extraCandidates.isEmpty()) {
      val updatedHint =
        listOfNotNull(workGroup.totalAvailableEditionsHint, reportedTotalEditions)
          .maxOrNull()
          ?.takeIf { it > workGroup.editions.size }
      return if (updatedHint != workGroup.totalAvailableEditionsHint) {
        workGroup.copy(totalAvailableEditionsHint = updatedHint)
      } else {
        workGroup
      }
    }

    val explicitRequestedLang = parsedIntent?.explicitLanguageRequest
    val audioRequested =
      parsedIntent?.normalizedQuery?.let {
        audioIntentRegex.containsMatchIn(it)
      } == true
    val allowGuides = parsedIntent?.allowGuidesOrAnalyses == true
    val groupBundleKind = workGroup.effectiveBundleKind
    val groupAuthorSurname = BibliographicMath.normalizeAuthorSurname(workGroup.displayAuthors)
    val groupTitleForms =
      listOfNotNull(
          BibliographicMath.normalizeBaseTitle(workGroup.canonicalTitle).takeIf { it.isNotBlank() },
          BibliographicMath.normalizeTitleCore(workGroup.canonicalTitle).takeIf { it.isNotBlank() },
          workGroup.originalTitle?.let { BibliographicMath.normalizeBaseTitle(it) }?.takeIf { it.isNotBlank() },
          workGroup.originalTitle?.let { BibliographicMath.normalizeTitleCore(it) }?.takeIf { it.isNotBlank() },
        )
        .distinct()

    val normalizedIncoming =
      extraCandidates.mapNotNull { raw ->
        if (raw.candidateId.startsWith("wd_bridge_")) return@mapNotNull null
        val cleanTitle = BibliographicMath.sanitizeDisplayText(raw.workTitle) ?: return@mapNotNull null
        if (!audioRequested &&
          BibliographicMath.isAudiobookCandidate(
            workTitle = cleanTitle,
            editionTitle = raw.editionTitle,
            subtitle = raw.subtitle,
            editionLabel = raw.editionLabel,
            categories = raw.categories,
          )
        ) {
          return@mapNotNull null
        }

        val parsed13 = BibliographicMath.parseIsbn(raw.isbn13)
        val parsed10 = BibliographicMath.parseIsbn(raw.isbn10)
        val isbn13 = parsed13?.isbn13 ?: parsed10?.isbn13
        val isbn10 = parsed10?.isbn10 ?: parsed13?.isbn10

        val langAssessment =
          if (raw.languageConfidenceName == null || explicitRequestedLang != null) {
            BibliographicMath.assessLanguage(
              explicitLanguageRaw = raw.canonicalLanguageTag ?: raw.language,
              isbn13Or10 = isbn13 ?: isbn10,
              publisher = raw.publisher,
              editionTitle = raw.editionTitle ?: cleanTitle,
              explicitRequestedLanguage = explicitRequestedLang,
            )
          } else {
            null
          }

        val normLang = langAssessment?.normalizedCode ?: BibliographicMath.normalizeLanguageCode(raw.language)
        val canonicalLang = langAssessment?.canonicalTag ?: raw.canonicalLanguageTag ?: normLang
        val tierRank = langAssessment?.tier?.rank ?: raw.languageTierRank
        val confName = langAssessment?.confidence?.name ?: raw.languageConfidenceName ?: LanguageConfidence.UNCERTAIN.name
        val hasConflict = langAssessment?.hasConflict ?: raw.hasLanguageConflict

        val cleaned =
          raw.copy(
            workTitle = cleanTitle,
            subtitle = BibliographicMath.sanitizeDisplayText(raw.subtitle),
            originalTitle = BibliographicMath.sanitizeDisplayText(raw.originalTitle),
            editionTitle = BibliographicMath.sanitizeDisplayText(raw.editionTitle),
            publisher = BibliographicMath.sanitizeDisplayText(raw.publisher),
            contributors = raw.contributors.ifEmpty { workGroup.primaryAuthors },
            isbn13 = isbn13,
            isbn10 = isbn10,
            language = normLang,
            canonicalLanguageTag = canonicalLang,
            languageTierRank = tierRank,
            languageConfidenceName = confName,
            hasLanguageConflict = hasConflict,
            coverCandidates = CoverRanker.rankAndDeduplicate(raw.coverCandidates),
            synopsisCandidates = SynopsisSelector.rankAndDeduplicate(raw.synopsisCandidates, preferredLanguage, normLang),
            externalWorkKey = raw.externalWorkKey ?: workGroup.externalWorkKey,
          )

        val struct = BibliographicMath.extractTitleStructure(cleaned.editionTitle ?: cleanTitle, cleaned.subtitle)
        if (!allowGuides && RelevanceAndDerivativeFilter.hasExplanatoryCompanionOrAcademicCue(struct.subtitleNormalized) &&
          !RelevanceAndDerivativeFilter.isEditionOrVolumeSubtitle(struct.subtitleNormalized)
        ) {
          return@mapNotNull null
        }
        val candBundle = struct.bundleKind
        if (candBundle != groupBundleKind &&
          (candBundle == TitleBundleKind.COLLECTION_OR_BOX ||
            candBundle == TitleBundleKind.OMNIBUS_SINGLE_VOLUME ||
            groupBundleKind == TitleBundleKind.COLLECTION_OR_BOX ||
            groupBundleKind == TitleBundleKind.OMNIBUS_SINGLE_VOLUME)
        ) {
          return@mapNotNull null
        }

        val candSurname = BibliographicMath.normalizeAuthorSurname(cleaned.primaryAuthorsText)
        val authorOk =
          groupAuthorSurname.isEmpty() ||
            candSurname.isEmpty() ||
            BibliographicMath.tokenSimilarity(groupAuthorSurname, candSurname) >= 0.70f
        if (!authorOk) return@mapNotNull null

        val sharesWorkKey =
          workGroup.externalWorkKey != null &&
            cleaned.externalWorkKey != null &&
            cleaned.externalWorkKey == workGroup.externalWorkKey
        val candForms =
          listOfNotNull(
              struct.baseNormalizedWithArticle.takeIf { it.isNotBlank() },
              struct.coreNormalized.takeIf { it.isNotBlank() },
              cleaned.editionTitle?.let { BibliographicMath.normalizeBaseTitle(it) }?.takeIf { it.isNotBlank() },
              cleaned.originalTitle?.let { BibliographicMath.normalizeBaseTitle(it) }?.takeIf { it.isNotBlank() },
            )
            .distinct()
        val maxTitleSim =
          groupTitleForms.maxOfOrNull { gf ->
            candForms.maxOfOrNull { cf -> BibliographicMath.tokenSimilarity(gf, cf) } ?: 0f
          } ?: 0f

        val groupSubNorm = BibliographicMath.normalizeText(workGroup.subtitle)
        val candSubNorm = struct.subtitleNormalized
        val groupEd = RelevanceAndDerivativeFilter.isEditionOrVolumeSubtitle(groupSubNorm)
        val candEd = RelevanceAndDerivativeFilter.isEditionOrVolumeSubtitle(candSubNorm)
        val subOk =
          areSubtitlesCompatibleForSameWork(
            subA = groupSubNorm,
            subB = candSubNorm,
            edA = groupEd,
            edB = candEd,
            sharesSameWorkKey = sharesWorkKey,
            authorBothPresent = groupAuthorSurname.isNotEmpty() && candSurname.isNotEmpty(),
          )

        val acceptsIntoWork =
          sharesWorkKey || (maxTitleSim >= 0.85f && subOk)
        if (!acceptsIntoWork) return@mapNotNull null

        val eval =
          CandidateMatchEvaluation(
            accepted = true,
            queryMatchScore = if (sharesWorkKey) 105 else 95,
            titleMatchScore = (maxTitleSim * 100).toInt().coerceAtLeast(85),
            authorMatchScore = if (authorOk) 95 else 0,
            significantTokenCoverage = 1f,
            matchTier = workGroup.effectiveMatchTier,
            matchedField = MatchedTitleField.WORK_TITLE,
            identityMatchBucket = if (sharesWorkKey) 95 else 85,
            isAcademicOrDerivative = workGroup.effectiveMatchTier == MatchTier.DERIVATIVE_OR_ACADEMIC,
            hasCanonicalAuthorConsensus = true,
          )
        val enriched =
          cleaned.copy(
            queryMatchScore = maxOf(cleaned.queryMatchScore, eval.queryMatchScore),
            reliabilityScore = computeEditionReliability(cleaned, preferredLanguage),
          )
        EvaluatedCandidate(enriched, eval, struct)
      }

    if (normalizedIncoming.isEmpty()) {
      val updatedHint =
        listOfNotNull(workGroup.totalAvailableEditionsHint, reportedTotalEditions)
          .maxOrNull()
          ?.takeIf { it > workGroup.editions.size }
      return if (updatedHint != workGroup.totalAvailableEditionsHint) {
        workGroup.copy(totalAvailableEditionsHint = updatedHint)
      } else {
        workGroup
      }
    }

    val existingEvaluated =
      workGroup.editions.map { existing ->
        val struct = BibliographicMath.extractTitleStructure(existing.editionTitle ?: existing.workTitle, existing.subtitle)
        val eval =
          CandidateMatchEvaluation(
            accepted = true,
            queryMatchScore = existing.queryMatchScore.coerceAtLeast(100),
            titleMatchScore = 100,
            authorMatchScore = 95,
            significantTokenCoverage = 1f,
            matchTier = workGroup.effectiveMatchTier,
            matchedField = MatchedTitleField.WORK_TITLE,
            identityMatchBucket = 95,
            isAcademicOrDerivative = workGroup.effectiveMatchTier == MatchTier.DERIVATIVE_OR_ACADEMIC,
            hasCanonicalAuthorConsensus = true,
          )
        EvaluatedCandidate(existing, eval, struct)
      }

    val deduplicated = deduplicateEditions(existingEvaluated + normalizedIncoming, preferredLanguage)
    val sortedEditions =
      CoverRanker.applyGalleryCoverHygieneToEditions(
        deduplicated
          .sortedWith(
            compareBy<EvaluatedCandidate> { it.candidate.languageTierRank }
              .thenByDescending { editionSelectionScore(it.candidate, it.evaluation) }
          )
          .map { it.candidate }
      )

    val mergedSources = (workGroup.sources + sortedEditions.flatMap { it.sources }).distinct()
    val updatedHint =
      listOfNotNull(
          workGroup.totalAvailableEditionsHint,
          reportedTotalEditions,
          sortedEditions.maxOfOrNull { it.workEditionCount },
        )
        .maxOrNull()
        ?.takeIf { it > sortedEditions.size }

    return workGroup.copy(
      editions = sortedEditions,
      sources = mergedSources,
      primaryLanguageTierRank = sortedEditions.minOfOrNull { it.languageTierRank } ?: workGroup.primaryLanguageTierRank,
      totalAvailableEditionsHint = updatedHint,
      galleryPresentation = CoverRanker.buildLevel1GalleryPresentation(sortedEditions),
    )
  }

  private val descriptiveTaglineSubtitleRegex =
    Regex(
      "^(?:(?:um|uma|a|an|the|o|os|as)\\s+)?" +
        "(?:romance|novela|ficcao|fiction|thriller|suspense|misterio|mystery|terror|horror|fantasia|fantasy|" +
        "conto|contos|short\\s+stories|novel|story|stories|tale|memoir|biography|biografia|" +
        "bestseller|best[- ]seller|international\\s+bestseller|" +
        "edicao|edition|classic|classico|drama|aventura|adventure|" +
        "(?:a\\s+)?serie\\s+.*|series\\b.*|(?:livro|book|vol(?:ume)?\\.?)[\\s\\-:#]*[0-9ivx]+\\b.*)\\b.*",
      RegexOption.IGNORE_CASE,
    )

  private fun isDescriptiveTaglineOrSeriesSubtitle(subNorm: String): Boolean {
    if (subNorm.isBlank()) return true
    if (RelevanceAndDerivativeFilter.isEditionOrVolumeSubtitle(subNorm)) return true
    if (RelevanceAndDerivativeFilter.hasExplanatoryCompanionOrAcademicCue(subNorm)) return false
    return descriptiveTaglineSubtitleRegex.matches(subNorm)
  }

  private fun areSubtitlesCompatibleForSameWork(
    subA: String,
    subB: String,
    edA: Boolean,
    edB: Boolean,
    sharesSameWorkKey: Boolean,
    authorBothPresent: Boolean,
  ): Boolean {
    if (subA.isEmpty() && subB.isEmpty()) return true
    if (edA && edB) return true

    if (subA.isNotEmpty() && subB.isNotEmpty()) {
      if (!edA && !edB) {
        val cueA = RelevanceAndDerivativeFilter.hasExplanatoryCompanionOrAcademicCue(subA)
        val cueB = RelevanceAndDerivativeFilter.hasExplanatoryCompanionOrAcademicCue(subB)
        if (cueA != cueB) return false
        return BibliographicMath.tokenSimilarity(subA, subB) >= 0.70f
      }
      val nonEdSub = if (!edA) subA else subB
      if (RelevanceAndDerivativeFilter.hasExplanatoryCompanionOrAcademicCue(nonEdSub)) return false
      if (sharesSameWorkKey) return true
      return authorBothPresent && isDescriptiveTaglineOrSeriesSubtitle(nonEdSub)
    }

    val nonEmptySub = if (subA.isNotEmpty()) subA else subB
    if (RelevanceAndDerivativeFilter.hasExplanatoryCompanionOrAcademicCue(nonEmptySub)) return false
    if (sharesSameWorkKey) return authorBothPresent
    if (isDescriptiveTaglineOrSeriesSubtitle(nonEmptySub)) {
      return authorBothPresent
    }
    return false
  }

  internal data class WorkGroupingDecision(
    val sameWork: Boolean,
    val reason: String,
  )

  internal fun assessWorkPairDiagnostic(
    candA: SearchEditionCandidate,
    candB: SearchEditionCandidate,
    isAcademicA: Boolean = false,
    isAcademicB: Boolean = false,
  ): WorkGroupingDecision {
    val itemA =
      EvaluatedCandidate(
        candidate = candA,
        evaluation = CandidateMatchEvaluation(accepted = true, queryMatchScore = 100, titleMatchScore = 100, authorMatchScore = 100, significantTokenCoverage = 1f, isAcademicOrDerivative = isAcademicA),
        titleStructure = BibliographicMath.extractTitleStructure(candA.editionTitle ?: candA.workTitle, candA.subtitle),
      )
    val itemB =
      EvaluatedCandidate(
        candidate = candB,
        evaluation = CandidateMatchEvaluation(accepted = true, queryMatchScore = 100, titleMatchScore = 100, authorMatchScore = 100, significantTokenCoverage = 1f, isAcademicOrDerivative = isAcademicB),
        titleStructure = BibliographicMath.extractTitleStructure(candB.editionTitle ?: candB.workTitle, candB.subtitle),
      )
    return evaluateSameWorkDecision(itemA, itemB)
  }

  private fun belongsToSameWork(itemA: EvaluatedCandidate, itemB: EvaluatedCandidate): Boolean =
    evaluateSameWorkDecision(itemA, itemB).sameWork

  private fun evaluateSameWorkDecision(
    itemA: EvaluatedCandidate,
    itemB: EvaluatedCandidate,
  ): WorkGroupingDecision {
    val structA = itemA.titleStructure
    val structB = itemB.titleStructure

    // Barreira #1: Derivado/Acadêmico jamais se funde à obra literária
    if (itemA.evaluation.isAcademicOrDerivative != itemB.evaluation.isAcademicOrDerivative) {
      return WorkGroupingDecision(false, "academic_or_derivative_barrier")
    }

    val a = itemA.candidate
    val b = itemB.candidate
    val surnameA = BibliographicMath.normalizeAuthorSurname(a.primaryAuthorsText)
    val surnameB = BibliographicMath.normalizeAuthorSurname(b.primaryAuthorsText)
    val sharesSameWorkKey =
      (a.externalWorkKey != null && b.externalWorkKey != null && a.externalWorkKey == b.externalWorkKey) ||
        (a.externalIds["wikidata_work"] != null && a.externalIds["wikidata_work"] == b.externalIds["wikidata_work"])

    val subA = structA.subtitleNormalized
    val subB = structB.subtitleNormalized
    val edA = RelevanceAndDerivativeFilter.isEditionOrVolumeSubtitle(subA)
    val edB = RelevanceAndDerivativeFilter.isEditionOrVolumeSubtitle(subB)
    val authorBothPresent = surnameA.isNotEmpty() && surnameB.isNotEmpty()

    // Barreira #2: Pacote estrutural (COLLECTION_OR_BOX e OMNIBUS jamais se misturam;
    // SINGLE <-> SERIES_VOLUME conecta quando compartilha título-núcleo exato e subtítulos compatíveis sem volume conflitante)
    if (structA.bundleKind != structB.bundleKind) {
      val singleVsSeries =
        (structA.bundleKind == TitleBundleKind.SINGLE && structB.bundleKind == TitleBundleKind.SERIES_VOLUME) ||
          (structA.bundleKind == TitleBundleKind.SERIES_VOLUME && structB.bundleKind == TitleBundleKind.SINGLE)
      val subsBridgeOk =
        areSubtitlesCompatibleForSameWork(
          subA = subA,
          subB = subB,
          edA = edA,
          edB = edB,
          sharesSameWorkKey = sharesSameWorkKey,
          authorBothPresent = authorBothPresent,
        )
      val singleVolumeBridgeAllowed =
        singleVsSeries &&
          structA.coreNormalized.isNotEmpty() &&
          structA.coreNormalized == structB.coreNormalized &&
          subsBridgeOk &&
          (sharesSameWorkKey || authorBothPresent)
      if (!singleVolumeBridgeAllowed) {
        return WorkGroupingDecision(false, "bundle_kind_conflict")
      }
    }

    // Barreira #3: Volume numérico e Subtítulo temático distinto em séries
    if (structA.volumeNumber != null && structB.volumeNumber != null && structA.volumeNumber != structB.volumeNumber) {
      return WorkGroupingDecision(false, "explicit_volume_conflict")
    }
    if ((structA.volumeNumber ?: 1) > 1 && structB.volumeNumber == null && structA.coreNormalized != structB.coreNormalized) {
      return WorkGroupingDecision(false, "series_volume_core_mismatch")
    }
    if ((structB.volumeNumber ?: 1) > 1 && structA.volumeNumber == null && structA.coreNormalized != structB.coreNormalized) {
      return WorkGroupingDecision(false, "series_volume_core_mismatch")
    }

    // Barreira #4: Autor principal (impede fusão de homônimos como "Coraline" de autores distintos)
    val authorCompat =
      if (authorBothPresent) {
        BibliographicMath.tokenSimilarity(surnameA, surnameB) >= 0.70f
      } else {
        true
      }
    if (!authorCompat) {
      return WorkGroupingDecision(false, "author_mismatch")
    }

    // Barreira #3b: Compatibilidade simétrica/assimétrica de subtítulos sem impedir taglines editoriais entre fontes
    if (
      !areSubtitlesCompatibleForSameWork(
        subA = subA,
        subB = subB,
        edA = edA,
        edB = edB,
        sharesSameWorkKey = sharesSameWorkKey,
        authorBothPresent = authorBothPresent,
      )
    ) {
      return WorkGroupingDecision(false, "subtitle_conflict")
    }

    // Evidência forte por chave de obra / Wikidata (após passar nas 4 barreiras!)
    if (sharesSameWorkKey) {
      return WorkGroupingDecision(true, "shared_work_key")
    }

    // Comparação cruzada considerando título da obra, título traduzido da edição e título original
    val formsA =
      listOfNotNull(
          structA.baseNormalizedWithArticle.takeIf { it.isNotBlank() },
          structA.coreNormalized.takeIf { it.isNotBlank() },
          EditionIdentityEngine.normalizeComparisonText(structA.baseNormalizedWithArticle).takeIf { it.isNotBlank() },
          a.editionTitle?.let { BibliographicMath.normalizeBaseTitle(it) }?.takeIf { it.isNotBlank() },
          a.editionTitle?.let { EditionIdentityEngine.normalizeComparisonText(it.substringBefore(':').substringBefore('(')) }?.takeIf { it.isNotBlank() },
          a.originalTitle?.let { BibliographicMath.normalizeBaseTitle(it) }?.takeIf { it.isNotBlank() },
          EditionIdentityEngine.normalizeComparisonText(a.workTitle.substringBefore(':').substringBefore('(')).takeIf { it.isNotBlank() },
        )
        .distinct()
    val formsB =
      listOfNotNull(
          structB.baseNormalizedWithArticle.takeIf { it.isNotBlank() },
          structB.coreNormalized.takeIf { it.isNotBlank() },
          EditionIdentityEngine.normalizeComparisonText(structB.baseNormalizedWithArticle).takeIf { it.isNotBlank() },
          b.editionTitle?.let { BibliographicMath.normalizeBaseTitle(it) }?.takeIf { it.isNotBlank() },
          b.editionTitle?.let { EditionIdentityEngine.normalizeComparisonText(it.substringBefore(':').substringBefore('(')) }?.takeIf { it.isNotBlank() },
          b.originalTitle?.let { BibliographicMath.normalizeBaseTitle(it) }?.takeIf { it.isNotBlank() },
          EditionIdentityEngine.normalizeComparisonText(b.workTitle.substringBefore(':').substringBefore('(')).takeIf { it.isNotBlank() },
        )
        .distinct()

    val maxFormSim =
      formsA.maxOfOrNull { fa ->
        formsB.maxOfOrNull { fb -> BibliographicMath.tokenSimilarity(fa, fb) } ?: 0f
      } ?: 0f

    if (!authorBothPresent) {
      return if (maxFormSim >= 0.94f && (subA.isEmpty() && subB.isEmpty())) {
        WorkGroupingDecision(true, "missing_author_exact_title")
      } else {
        WorkGroupingDecision(false, "missing_author_insufficient_title_match")
      }
    }
    return if (maxFormSim >= 0.86f) {
      WorkGroupingDecision(true, "title_and_author_match")
    } else {
      WorkGroupingDecision(false, "title_similarity_below_threshold")
    }
  }

  private fun pickCanonicalTitle(
    editions: List<SearchEditionCandidate>,
    preferredLanguage: String?,
  ): String {
    val wantsPt = BibliographicMath.normalizeLanguageCode(preferredLanguage) != "en"
    val ptEditions =
      editions.filter { it.languageTierRank <= LanguageTier.PT_UNCERTAIN.rank }
    if (wantsPt && ptEditions.isNotEmpty()) {
      // Se alguma edição PT já traz um título localizado em editionTitle (ex: workTitle="The Hunger Games", editionTitle="Jogos Vorazes")
      val ptDisplayCandidates =
        ptEditions.flatMap { ed ->
          val edT = ed.editionTitle?.takeIf { it.isNotBlank() }
          val wT = ed.workTitle
          val orig = ed.originalTitle
          when {
            edT != null && orig != null && BibliographicMath.normalizeBaseTitle(wT) == BibliographicMath.normalizeBaseTitle(orig) ->
              listOf(edT)
            edT != null && BibliographicMath.normalizeBaseTitle(edT) != BibliographicMath.normalizeBaseTitle(wT) &&
              looksPortugueseLike(edT) && !looksPortugueseLike(wT) ->
              listOf(edT)
            else -> listOfNotNull(wT, edT)
          }
        }
      ptDisplayCandidates
        .maxByOrNull { scoreDisplayTitle(it) }
        ?.let { return it }
    }

    val primaryTier =
      ptEditions
        .ifEmpty { editions.filter { it.languageTierRank <= LanguageTier.EN.rank } }
        .ifEmpty { editions }
    return primaryTier
      .map { it.workTitle }
      .maxByOrNull { scoreDisplayTitle(it) }
      ?: editions.first().workTitle
  }

  private fun pickOriginalTitle(
    editions: List<SearchEditionCandidate>,
    canonicalTitle: String,
  ): String? {
    val canonicalNorm = BibliographicMath.normalizeBaseTitle(canonicalTitle)
    editions
      .firstNotNullOfOrNull { it.originalTitle?.takeIf { o -> o.isNotBlank() && BibliographicMath.normalizeBaseTitle(o) != canonicalNorm } }
      ?.let { return it }

    return editions
      .firstOrNull { ed ->
        val wNorm = BibliographicMath.normalizeBaseTitle(ed.workTitle)
        wNorm.isNotBlank() && wNorm != canonicalNorm &&
          (ed.language == "en" || ed.language == "fr" || ed.language == "es" || !looksPortugueseLike(ed.workTitle))
      }
      ?.workTitle
  }

  private fun scoreDisplayTitle(title: String): Int {
    var score = 0
    if (title != title.uppercase(Locale.ROOT)) score += 10
    if (':' !in title) score += 3
    if (looksPortugueseLike(title)) score += 6
    score -= (title.length / 45)
    return score
  }

  private fun looksPortugueseLike(title: String): Boolean =
    BibliographicMath.looksPortugueseEditionTitle(title) ||
      portugueseTitleCuesRegex.containsMatchIn(BibliographicMath.normalizeText(title))

  private fun editionSelectionScore(
    cand: SearchEditionCandidate,
    eval: CandidateMatchEvaluation,
  ): Int {
    var score = cand.reliabilityScore
    score += eval.queryMatchScore
    val isbn = cand.isbn13 ?: cand.isbn10
    if (BibliographicMath.isBrazilianIsbn(isbn)) score += 24
    if (BibliographicMath.isKnownBrazilianPublisher(cand.publisher)) score += 18
    if (cand.bestCover != null) {
      score += 10
      if (cand.bestCover!!.matchesIsbn) score += 8
    }
    if (cand.hasLanguageConflict) score -= 18
    return score
  }

  private fun computeWorkPopularityScore(
    editions: List<SearchEditionCandidate>,
    allSources: List<MetadataSource>,
  ): Int {
    val maxEdCount = editions.maxOfOrNull { it.workEditionCount } ?: 0
    val maxReadingLog = editions.maxOfOrNull { it.workReadingLogCount } ?: 0
    val maxRatings = editions.maxOfOrNull { it.workRatingsCount } ?: 0
    val editionSignals = (ln((maxEdCount + 1).toDouble()) * 8.0).toInt().coerceIn(0, 42)
    val readingLogSignals = (ln((maxReadingLog + 1).toDouble()) * 7.5).toInt().coerceIn(0, 48)
    val ratingSignals = (ln((maxRatings + 1).toDouble()) * 4.0).toInt().coerceIn(0, 18)
    val groupedBonus = (editions.size.coerceAtMost(8) * 3) + ((allSources.size - 1).coerceAtLeast(0) * 14)
    return editionSignals + readingLogSignals + ratingSignals + groupedBonus
  }

  private fun computePopularityBucket(workPopularityScore: Int): Int =
    when {
      workPopularityScore >= 85 -> 6
      workPopularityScore >= 60 -> 5
      workPopularityScore >= 40 -> 4
      workPopularityScore >= 24 -> 3
      workPopularityScore >= 12 -> 2
      workPopularityScore >= 4 -> 1
      else -> 0
    }

  fun computeEditionReliability(
    candidate: SearchEditionCandidate,
    preferredLanguage: String?,
  ): Int {
    var score = 0
    if (candidate.isbn13 != null) score += 25
    else if (candidate.isbn10 != null) score += 18
    if (!candidate.publisher.isNullOrBlank()) score += 10
    if (candidate.publicationYear != null) score += 8
    if (candidate.totalPages != null) score += 8
    if (candidate.contributors.isNotEmpty()) score += 12
    if (candidate.coverCandidates.isNotEmpty()) score += 14
    if (candidate.synopsisCandidates.isNotEmpty()) score += 12
    if (!candidate.editionLabel.isNullOrBlank()) score += 5
    if (candidate.format != null && candidate.format != EditionFormat.OTHER) score += 4

    val normPref = BibliographicMath.normalizeLanguageCode(preferredLanguage)
    if (normPref != null && candidate.language == normPref && !candidate.hasLanguageConflict) {
      score += if (candidate.languageConfidenceName == LanguageConfidence.CONFIRMED.name) 18 else 4
    }

    score += (candidate.sources.size - 1).coerceAtLeast(0) * 14
    if (MetadataSource.OPEN_LIBRARY in candidate.sources) score += 5
    if (MetadataSource.GOOGLE_BOOKS in candidate.sources) score += 5
    if (MetadataSource.BRASIL_API in candidate.sources) score += 6
    if (MetadataSource.APPLE_BOOKS in candidate.sources) score += 4
    return score
  }

  data class VisualClusterEditionConsolidation(
    val survivingEditions: List<SearchEditionCandidate>,
    val removedStubIds: Set<String>,
  )

  fun consolidateIncompleteEditionsInVisualCluster(
    clusterEditions: List<SearchEditionCandidate>,
    preferredLanguage: String? = null,
    sharedValidatedCover: Boolean = true,
  ): VisualClusterEditionConsolidation {
    if (clusterEditions.size <= 1) {
      return VisualClusterEditionConsolidation(
        survivingEditions = clusterEditions,
        removedStubIds = emptySet(),
      )
    }
    val ordered =
      clusterEditions.sortedWith(
        compareByDescending<SearchEditionCandidate> { EditionIdentityEngine.metadataCompletenessScore(it) }
          .thenByDescending { it.reliabilityScore }
          .thenByDescending { if (it.bestIsbn != null) 1 else 0 }
          .thenByDescending { it.publicationYear ?: 0 }
      )
    val survivors = mutableListOf<SearchEditionCandidate>()
    val removedStubIds = LinkedHashSet<String>()

    for (candidate in ordered) {
      val matchIdx =
        survivors.indexOfFirst { existing ->
          EditionIdentityEngine.canConsolidateIncompleteDuplicate(
            rich = existing,
            stub = candidate,
            sharedValidatedCover = sharedValidatedCover,
          )
        }
      if (matchIdx >= 0) {
        val merged =
          EditionIdentityEngine.consolidateEditions(
            a = survivors[matchIdx],
            b = candidate,
            preferredLanguage = preferredLanguage,
            reliabilityScorer = ::computeEditionReliability,
            languageResolver = { p, s, pref ->
              val d = resolveMergedLanguage(p, s, pref)
              EditionIdentityEngine.ConsolidatedLanguage(
                language = d.language,
                canonicalTag = d.canonicalTag,
                tierRank = d.tierRank,
                confidenceName = d.confidenceName,
                hasConflict = d.hasConflict,
              )
            },
            localizedTitleChecker = ::looksPortugueseLike,
          )
        survivors[matchIdx] = merged
        removedStubIds.add(candidate.candidateId)
      } else {
        survivors.add(candidate)
      }
    }

    return VisualClusterEditionConsolidation(
      survivingEditions = survivors,
      removedStubIds = removedStubIds,
    )
  }
}
