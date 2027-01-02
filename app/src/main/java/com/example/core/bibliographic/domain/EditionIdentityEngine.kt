package com.example.core.bibliographic.domain

import com.example.core.model.BibliographicMath
import com.example.core.model.CandidateContributor
import com.example.core.model.EditionFormat
import com.example.core.model.LanguageConfidence
import com.example.core.model.MetadataSource
import com.example.core.model.SearchEditionCandidate
import com.example.core.model.TitleBundleKind
import com.example.core.model.TitleStructure
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

enum class EditionIdentityVerdict {
  CONFIRMED_DUPLICATE,
  PROBABLE_DUPLICATE,
  DISTINCT_EDITION,
}

data class EditionMatchAssessment(
  val verdict: EditionIdentityVerdict,
  val confidenceScore: Int,
  val matchedSignals: List<String>,
  val conflicts: List<String>,
  val shouldMerge: Boolean,
)

/**
 * Deterministic multi-signal bibliographic identity and deduplication engine.
 *
 * Evaluates whether two [SearchEditionCandidate] records represent the same actual edition
 * (not merely the same literary work), preserving distinct volumes, translations, formats,
 * revised/illustrated/anniversary editions, and avoiding false merges.
 */
object EditionIdentityEngine {

  private const val CONFIRMED_MERGE_THRESHOLD = 80
  private const val PROBABLE_CORROBORATED_MERGE_THRESHOLD = 72
  private const val MIN_ISBN_TITLE_SANITY_SIMILARITY = 0.34f
  private const val MIN_NON_ISBN_TITLE_SIMILARITY = 0.88f

  private val controlCharsRegex = Regex("[\\u0000-\\u001F\\u007F-\\u009F]")
  private val combiningDiacriticsRegex = Regex("\\p{InCombiningDiacriticalMarks}+")
  private val typographicApostropheRegex = Regex("[’‘ʼ`´]")
  private val intraWordApostropheRegex = Regex("(?<=[\\p{L}\\p{N}])'(?=[\\p{L}\\p{N}])")
  private val trailingPossessiveApostropheRegex = Regex("(?<=s)'(?=\\s|$)", RegexOption.IGNORE_CASE)
  private val nonAlphaNumSpaceRegex = Regex("[^\\p{L}\\p{N}\\s]")
  private val whitespaceRegex = Regex("\\s+")

  private val publisherNoiseRegex =
    Regex(
      "\\b(editora|edicoes|edicao|livraria|grupo|editorial|publishing|publishers|publisher|books|press|imprint|ltda|sa|s\\s+a|inc|llc|co|corp|ltd|limited)\\b",
      RegexOption.IGNORE_CASE,
    )

  private val editionOrdinalRegex =
    Regex(
      "\\b(\\d{1,2})(?:st|nd|rd|th|a|o)?\\s+(?:ed(?:ition|icao)?|anniversary|anos)\\b|" +
        "\\b(?:ed(?:ition|icao)?\\s+(?:no\\s+|n\\s+)?)(\\d{1,2})\\b",
      RegexOption.IGNORE_CASE,
    )

  private val illustratedCueRegex =
    Regex("\\b(illustrated|ilustrada|ilustrado|minalima|jim\\s+kay|graphic\\s+novel)\\b", RegexOption.IGNORE_CASE)
  private val revisedCueRegex =
    Regex("\\b(revised|revista|revisada|updated|atualizada|ampliada|expanded|definitiva)\\b", RegexOption.IGNORE_CASE)
  private val annotatedCueRegex =
    Regex("\\b(annotated|anotada|comentada|critica|critical)\\b", RegexOption.IGNORE_CASE)
  private val collectorOrSpecialCueRegex =
    Regex("\\b(anniversary|comemorativa|deluxe|luxo|collector|colecionador|limited|limitada|special|especial)\\b", RegexOption.IGNORE_CASE)
  private val houseCueRegex =
    Regex("\\b(gryffindor|grifinoria|slytherin|sonserina|ravenclaw|corvinal|hufflepuff|lufa)\\b", RegexOption.IGNORE_CASE)
  private val abridgedCueRegex = Regex("\\b(abridged|resumida|condensada)\\b", RegexOption.IGNORE_CASE)
  private val unabridgedCueRegex = Regex("\\b(unabridged|texto\\s+integral|integral)\\b", RegexOption.IGNORE_CASE)

  private val reliableSourceEditionKeys =
    listOf("openlibrary_edition", "google_books_id", "apple_books_track_id")

  fun assessMatch(
    a: SearchEditionCandidate,
    b: SearchEditionCandidate,
    structA: TitleStructure = BibliographicMath.extractTitleStructure(a.editionTitle ?: a.workTitle, a.subtitle),
    structB: TitleStructure = BibliographicMath.extractTitleStructure(b.editionTitle ?: b.workTitle, b.subtitle),
  ): EditionMatchAssessment {
    val signals = mutableListOf<String>()
    val conflicts = mutableListOf<String>()

    val isbnA = resolveCanonicalIsbnPair(a)
    val isbnB = resolveCanonicalIsbnPair(b)
    val sharedIsbn13 = isbnA.isbn13 != null && isbnA.isbn13 == isbnB.isbn13
    val sharedIsbn10 = !sharedIsbn13 && isbnA.isbn10 != null && isbnA.isbn10 == isbnB.isbn10
    val hasSharedValidIsbn = sharedIsbn13 || sharedIsbn10

    if (isbnA.isbn13 != null && isbnB.isbn13 != null && isbnA.isbn13 != isbnB.isbn13) {
      conflicts += "isbn13_mismatch"
    } else if (isbnA.isbn10 != null && isbnB.isbn10 != null && isbnA.isbn10 != isbnB.isbn10) {
      conflicts += "isbn10_mismatch"
    }

    val sharedSourceIds =
      reliableSourceEditionKeys.filter { key ->
        val va = a.externalIds[key]
        val vb = b.externalIds[key]
        !va.isNullOrBlank() && va == vb
      }

    // Hard structural barriers
    val langCompat = assessLanguageCompatibility(a, b)
    if (!langCompat.compatible) {
      conflicts += "language_mismatch"
    }

    if (hasVolumeOrBundleConflict(structA, structB)) {
      conflicts += "volume_or_bundle_mismatch"
    }

    val fmtA = inferFormatSignal(a, structA)
    val fmtB = inferFormatSignal(b, structB)
    if (fmtA != null && fmtB != null && fmtA != fmtB && fmtA != EditionFormat.OTHER && fmtB != EditionFormat.OTHER) {
      conflicts += "format_mismatch"
    }

    val qualifiersA = extractEditionQualifiers(a, structA)
    val qualifiersB = extractEditionQualifiers(b, structB)
    if (hasConflictingEditionQualifiers(qualifiersA, qualifiersB)) {
      conflicts += "edition_qualifier_mismatch"
    }

    if (a.totalPages != null && b.totalPages != null) {
      val maxPages = maxOf(a.totalPages, b.totalPages)
      val diffPages = abs(a.totalPages - b.totalPages)
      if (diffPages > 20 && maxPages > 0 && (diffPages.toFloat() / maxPages.toFloat()) > 0.18f) {
        conflicts += "page_count_divergent"
      }
    }

    val authorResult = matchAuthors(a.contributors, b.contributors)
    if (authorResult.hasConflict) {
      conflicts += "author_mismatch"
    }

    val titleResult = compareTitlesAndSubtitles(a, b, structA, structB)

    // Any hard conflict (unless pure soft-title vs localized cross-title with confirmed valid ISBN) blocks merge
    if ("isbn13_mismatch" in conflicts || "isbn10_mismatch" in conflicts) {
      return EditionMatchAssessment(
        verdict = EditionIdentityVerdict.DISTINCT_EDITION,
        confidenceScore = 0,
        matchedSignals = emptyList(),
        conflicts = conflicts,
        shouldMerge = false,
      )
    }

    if ("volume_or_bundle_mismatch" in conflicts || "author_mismatch" in conflicts) {
      return EditionMatchAssessment(
        verdict = EditionIdentityVerdict.DISTINCT_EDITION,
        confidenceScore = 0,
        matchedSignals = emptyList(),
        conflicts = conflicts,
        shouldMerge = false,
      )
    }

    // 1. Valid ISBN match with metadata sanity checks
    if (hasSharedValidIsbn) {
      val titlePlausible =
        titleResult.bestFormSimilarity >= MIN_ISBN_TITLE_SANITY_SIMILARITY ||
          (titleResult.sharedSignificantTokens >= 1 && titleResult.bestFormSimilarity >= 0.25f) ||
          a.workTitle.isBlank() ||
          b.workTitle.isBlank()
      if (!titlePlausible) {
        conflicts += "isbn_title_sanity_failed"
        return EditionMatchAssessment(
          verdict = EditionIdentityVerdict.DISTINCT_EDITION,
          confidenceScore = 10,
          matchedSignals = listOf("shared_isbn_dirty"),
          conflicts = conflicts,
          shouldMerge = false,
        )
      }
      var score = 88
      signals += if (sharedIsbn13) "isbn13_exact" else "isbn10_exact_or_cross13"
      if (sharedSourceIds.isNotEmpty()) {
        score += 8
        signals += "source_id:${sharedSourceIds.first()}"
      }
      if (titleResult.bestFormSimilarity >= 0.85f) {
        score += 6
        signals += "title_coherent"
      }
      if (authorResult.strongMatch) {
        score += 6
        signals += "author_coherent"
      }
      if ("language_mismatch" in conflicts) {
        // Same physical ISBN with divergent provider language tags consolidates and flags conflict downstream
        score -= 4
      }
      if ("format_mismatch" in conflicts || "edition_qualifier_mismatch" in conflicts) {
        // Explicit conflicting format/edition tags on same ISBN -> keep distinct only if formats starkly contradict
        if ("format_mismatch" in conflicts) {
          return EditionMatchAssessment(
            verdict = EditionIdentityVerdict.DISTINCT_EDITION,
            confidenceScore = 40,
            matchedSignals = signals,
            conflicts = conflicts,
            shouldMerge = false,
          )
        }
        score -= 10
      }
      return EditionMatchAssessment(
        verdict = EditionIdentityVerdict.CONFIRMED_DUPLICATE,
        confidenceScore = score.coerceAtMost(100),
        matchedSignals = signals,
        conflicts = conflicts,
        shouldMerge = true,
      )
    }

    // Hard language separation for all records without a matching valid ISBN
    if ("language_mismatch" in conflicts) {
      return EditionMatchAssessment(
        verdict = EditionIdentityVerdict.DISTINCT_EDITION,
        confidenceScore = 0,
        matchedSignals = emptyList(),
        conflicts = conflicts,
        shouldMerge = false,
      )
    }

    // 2. Reliable source-specific edition ID match
    if (sharedSourceIds.isNotEmpty()) {
      val titlePlausible = titleResult.bestFormSimilarity >= MIN_ISBN_TITLE_SANITY_SIMILARITY
      if (!titlePlausible) {
        conflicts += "source_id_title_sanity_failed"
        return EditionMatchAssessment(
          verdict = EditionIdentityVerdict.DISTINCT_EDITION,
          confidenceScore = 15,
          matchedSignals = emptyList(),
          conflicts = conflicts,
          shouldMerge = false,
        )
      }
      signals += "source_edition_id:${sharedSourceIds.joinToString(",")}"
      if ("format_mismatch" in conflicts || "edition_qualifier_mismatch" in conflicts) {
        return EditionMatchAssessment(
          verdict = EditionIdentityVerdict.DISTINCT_EDITION,
          confidenceScore = 35,
          matchedSignals = signals,
          conflicts = conflicts,
          shouldMerge = false,
        )
      }
      return EditionMatchAssessment(
        verdict = EditionIdentityVerdict.CONFIRMED_DUPLICATE,
        confidenceScore = 92,
        matchedSignals = signals,
        conflicts = conflicts,
        shouldMerge = true,
      )
    }

    // Remaining hard barriers for non-ISBN candidates
    if ("format_mismatch" in conflicts || "edition_qualifier_mismatch" in conflicts || "page_count_divergent" in conflicts) {
      return EditionMatchAssessment(
        verdict = EditionIdentityVerdict.DISTINCT_EDITION,
        confidenceScore = 0,
        matchedSignals = emptyList(),
        conflicts = conflicts,
        shouldMerge = false,
      )
    }

    // Publication year proximity check when both have years
    val yearDiff =
      if (a.publicationYear != null && b.publicationYear != null) abs(a.publicationYear - b.publicationYear) else null
    if (yearDiff != null && yearDiff > 2) {
      conflicts += "publication_year_divergent"
      return EditionMatchAssessment(
        verdict = EditionIdentityVerdict.DISTINCT_EDITION,
        confidenceScore = 20,
        matchedSignals = emptyList(),
        conflicts = conflicts,
        shouldMerge = false,
      )
    }

    val isStubPair = isIncompleteMetadataStubVsRich(a, b) || isIncompleteMetadataStubVsRich(b, a)
    val stubRecord = if (metadataCompletenessScore(a) <= metadataCompletenessScore(b)) a else b
    val allowIncompleteStubSubtitleBridge =
      isStubPair &&
        stubRecord.subtitle.isNullOrBlank() &&
        yearDiff == 0 &&
        titleResult.bestFormSimilarity >= 0.90f &&
        hasSharedCanonicalCoverAsset(a, b)

    if (!allowIncompleteStubSubtitleBridge &&
      (titleResult.hasSubtitleConflict || titleResult.bestFormSimilarity < MIN_NON_ISBN_TITLE_SIMILARITY)
    ) {
      if (titleResult.hasSubtitleConflict) conflicts += "subtitle_mismatch"
      return EditionMatchAssessment(
        verdict = EditionIdentityVerdict.DISTINCT_EDITION,
        confidenceScore = 12,
        matchedSignals = emptyList(),
        conflicts = conflicts,
        shouldMerge = false,
      )
    }

    // Check publisher equivalence conservatively
    val pubResult = comparePublishers(a.publisher, b.publisher)
    if (pubResult.explicitMismatch) {
      conflicts += "publisher_mismatch"
      return EditionMatchAssessment(
        verdict = EditionIdentityVerdict.DISTINCT_EDITION,
        confidenceScore = 18,
        matchedSignals = emptyList(),
        conflicts = conflicts,
        shouldMerge = false,
      )
    }

    // Supporting weighted signal convergence (no-ISBN or one-sided-ISBN)
    var score = 0
    if (titleResult.bestFormSimilarity >= 0.96f) {
      score += 32
      signals += "title_exact"
    } else {
      score += 24
      signals += "title_strong"
    }

    if (authorResult.strongMatch) {
      score += 20
      signals += "author_match"
    } else if (authorResult.compatibleWithoutFullNames) {
      score += 10
      signals += "author_compatible"
    } else if (authorResult.bothMissing) {
      // Slightly less certainty when both lack authors
      score += 4
    }

    var corroboratingEditionSignals = 0
    if (pubResult.strongMatch) {
      score += 20
      corroboratingEditionSignals++
      signals += "publisher_match"
    }
    when (yearDiff) {
      0 -> {
        score += 14
        corroboratingEditionSignals++
        signals += "year_exact"
      }
      1 -> {
        score += 7
        signals += "year_close"
      }
      2 -> score += 2
    }

    if (a.totalPages != null && b.totalPages != null) {
      val maxP = maxOf(a.totalPages, b.totalPages).coerceAtLeast(1)
      val ratioDiff = abs(a.totalPages - b.totalPages).toFloat() / maxP.toFloat()
      if (ratioDiff <= 0.05f || abs(a.totalPages - b.totalPages) <= 6) {
        score += 10
        corroboratingEditionSignals++
        signals += "pages_close"
      }
    }

    if (langCompat.exactOrRegionalMatch) {
      score += 6
      signals += "language_exact"
    }

    val sharedCoverIdentity = hasSharedCanonicalCoverAsset(a, b)
    if (sharedCoverIdentity) {
      score += 16
      corroboratingEditionSignals++
      signals += "cover_asset_match"
    }

    // Require strong edition corroboration when no ISBN/edition-ID matched
    val hasEnoughCorroboration =
      corroboratingEditionSignals >= 2 ||
        (pubResult.strongMatch && yearDiff == 0) ||
        (pubResult.strongMatch && sharedCoverIdentity) ||
        (yearDiff == 0 && sharedCoverIdentity)

    // Never merge two records with DIFFERENT valid ISBNs, and if one has an ISBN while the other does not,
    // require very high corroboration (e.g. publisher+year or publisher+cover or same-cover+exact-year incomplete stub).
    val oneHasIsbnOnly = (isbnA.best != null) != (isbnB.best != null)
    val incompleteStubMatched =
      isStubPair &&
        sharedCoverIdentity &&
        yearDiff == 0 &&
        score >= 74 &&
        (authorResult.strongMatch || authorResult.compatibleWithoutFullNames || a.contributors.isEmpty() || b.contributors.isEmpty())
    val passesCrossIsbnThreshold =
      incompleteStubMatched ||
        if (oneHasIsbnOnly) score >= CONFIRMED_MERGE_THRESHOLD && corroboratingEditionSignals >= 2
        else score >= PROBABLE_CORROBORATED_MERGE_THRESHOLD && hasEnoughCorroboration

    val verdict =
      when {
        passesCrossIsbnThreshold && score >= CONFIRMED_MERGE_THRESHOLD -> EditionIdentityVerdict.CONFIRMED_DUPLICATE
        passesCrossIsbnThreshold -> EditionIdentityVerdict.PROBABLE_DUPLICATE
        else -> EditionIdentityVerdict.DISTINCT_EDITION
      }

    return EditionMatchAssessment(
      verdict = verdict,
      confidenceScore = score.coerceIn(0, 100),
      matchedSignals = signals,
      conflicts = conflicts,
      shouldMerge = passesCrossIsbnThreshold,
    )
  }

  fun metadataCompletenessScore(cand: SearchEditionCandidate): Int {
    var score = 0
    if (resolveCanonicalIsbnPair(cand).best != null) score += 3
    if (!cand.publisher.isNullOrBlank()) score += 2
    if (cand.publicationYear != null) score += 1
    if ((cand.totalPages ?: 0) > 0) score += 1
    if (!cand.editionLabel.isNullOrBlank()) score += 1
    if (!cand.editionTitle.isNullOrBlank()) score += 1
    if (cand.format != null) score += 1
    if (cand.synopsisCandidates.isNotEmpty()) score += 1
    if (cand.contributors.any { it.role.isPrimaryWorkRole }) score += 1
    if (cand.languageConfidenceName == LanguageConfidence.CONFIRMED.name && !cand.hasLanguageConflict) {
      score += 1
    }
    return score
  }

  private fun isIncompleteMetadataStubVsRich(
    stub: SearchEditionCandidate,
    rich: SearchEditionCandidate,
  ): Boolean {
    val stubIsbn = resolveCanonicalIsbnPair(stub).best
    val richIsbn = resolveCanonicalIsbnPair(rich).best
    if (stubIsbn != null || !stub.publisher.isNullOrBlank()) return false
    if (richIsbn == null && rich.publisher.isNullOrBlank()) return false
    val stubScore = metadataCompletenessScore(stub)
    val richScore = metadataCompletenessScore(rich)
    return stubScore <= 3 && richScore >= stubScore + 3
  }

  /**
   * Evaluates whether [stub] is a substantially incomplete duplicate record of [rich] when both share
   * a validated visual cover and exact publication year (or missing stub year) with zero bibliographic conflicts.
   */
  fun canConsolidateIncompleteDuplicate(
    rich: SearchEditionCandidate,
    stub: SearchEditionCandidate,
    sharedValidatedCover: Boolean,
  ): Boolean {
    if (rich.candidateId == stub.candidateId) return false
    if (!isIncompleteMetadataStubVsRich(stub, rich)) return false
    if (!sharedValidatedCover && !hasSharedCanonicalCoverAsset(rich, stub)) return false

    val isbnA = resolveCanonicalIsbnPair(rich)
    val isbnB = resolveCanonicalIsbnPair(stub)
    if (isbnA.isbn13 != null && isbnB.isbn13 != null && isbnA.isbn13 != isbnB.isbn13) return false
    if (isbnA.isbn10 != null && isbnB.isbn10 != null && isbnA.isbn10 != isbnB.isbn10) return false

    if (!assessLanguageCompatibility(rich, stub).compatible) return false

    val structA = BibliographicMath.extractTitleStructure(rich.editionTitle ?: rich.workTitle, rich.subtitle)
    val structB = BibliographicMath.extractTitleStructure(stub.editionTitle ?: stub.workTitle, stub.subtitle)
    if (hasVolumeOrBundleConflict(structA, structB)) return false

    val fmtA = inferFormatSignal(rich, structA)
    val fmtB = inferFormatSignal(stub, structB)
    if (fmtA != null && fmtB != null && fmtA != fmtB && fmtA != EditionFormat.OTHER && fmtB != EditionFormat.OTHER) {
      return false
    }

    val qualifiersA = extractEditionQualifiers(rich, structA)
    val qualifiersB = extractEditionQualifiers(stub, structB)
    if (hasConflictingEditionQualifiers(qualifiersA, qualifiersB)) return false

    if (rich.totalPages != null && stub.totalPages != null) {
      val maxPages = maxOf(rich.totalPages, stub.totalPages)
      val diffPages = abs(rich.totalPages - stub.totalPages)
      if (diffPages > 20 && maxPages > 0 && (diffPages.toFloat() / maxPages.toFloat()) > 0.18f) {
        return false
      }
    }

    if (comparePublishers(rich.publisher, stub.publisher).explicitMismatch) return false

    if (stub.publicationYear != null && rich.publicationYear != null && stub.publicationYear != rich.publicationYear) {
      return false
    }
    if (stub.publicationYear == null) {
      // Without a matching publication year, require stronger metadata silence on stub (only title/author/cover)
      if (!stub.editionLabel.isNullOrBlank()) return false
    }

    val authorResult = matchAuthors(rich.contributors, stub.contributors)
    if (authorResult.hasConflict) return false
    if (!authorResult.strongMatch && !authorResult.compatibleWithoutFullNames && stub.contributors.isNotEmpty()) {
      return false
    }

    val titleResult = compareTitlesAndSubtitles(rich, stub, structA, structB)
    val subtitleOk = !titleResult.hasSubtitleConflict || stub.subtitle.isNullOrBlank()
    return subtitleOk && titleResult.bestFormSimilarity >= 0.88f
  }

  /**
   * Losslessly consolidates two matching [SearchEditionCandidate] records into one richer record.
   */
  fun consolidateEditions(
    a: SearchEditionCandidate,
    b: SearchEditionCandidate,
    preferredLanguage: String?,
    reliabilityScorer: (SearchEditionCandidate, String?) -> Int,
    languageResolver: (SearchEditionCandidate, SearchEditionCandidate, String?) -> ConsolidatedLanguage,
    localizedTitleChecker: (String) -> Boolean,
  ): SearchEditionCandidate {
    val rankA = a.reliabilityScore * 32 + metadataCompletenessScore(a)
    val rankB = b.reliabilityScore * 32 + metadataCompletenessScore(b)
    val primary = if (rankA >= rankB) a else b
    val secondary = if (primary === a) b else a

    val isbnPair = consolidateIsbns(primary, secondary)
    val mergedContributors = mergeContributors(primary.contributors, secondary.contributors)
    val mergedCovers = CoverRanker.rankAndDeduplicate(primary.coverCandidates + secondary.coverCandidates)
    val langDecision = languageResolver(primary, secondary, preferredLanguage)
    val mergedLanguage = langDecision.language
    val mergedSynopses =
      SynopsisSelector.rankAndDeduplicate(
        primary.synopsisCandidates + secondary.synopsisCandidates,
        preferredLanguage,
        mergedLanguage,
      )
    val mergedSources = (primary.sources + secondary.sources).distinct()
    val mergedExternalIds = secondary.externalIds + primary.externalIds
    val mergedCategories = (primary.categories + secondary.categories).distinct()
    val mergedWorkLangs = (primary.availableWorkLanguages + secondary.availableWorkLanguages).distinct()

    val primaryEdTitle = primary.editionTitle?.takeIf { it.isNotBlank() }
    val secondaryEdTitle = secondary.editionTitle?.takeIf { it.isNotBlank() } ?: secondary.workTitle
    val primaryLooksLocalized =
      mergedLanguage == "pt" &&
        (localizedTitleChecker(primaryEdTitle ?: primary.workTitle) || primary.language == "pt")
    val secondaryLooksLocalized =
      mergedLanguage == "pt" &&
        (localizedTitleChecker(secondaryEdTitle) || secondary.language == "pt")
    val resolvedEditionTitle =
      when {
        primaryEdTitle != null && (!secondaryLooksLocalized || primaryLooksLocalized) -> primaryEdTitle
        secondaryLooksLocalized && !primaryLooksLocalized -> secondaryEdTitle
        else -> primaryEdTitle ?: secondary.editionTitle
      }
    val resolvedEditionNorm = resolvedEditionTitle?.let { normalizeComparisonText(it) }
    val resolvedOriginalTitle =
      primary.originalTitle?.takeIf {
        resolvedEditionNorm == null || normalizeComparisonText(it) != resolvedEditionNorm
      }
        ?: secondary.originalTitle?.takeIf {
          resolvedEditionNorm == null || normalizeComparisonText(it) != resolvedEditionNorm
        }
        ?: primary.workTitle.takeIf { w ->
          resolvedEditionNorm != null && normalizeComparisonText(w) != resolvedEditionNorm
        }
        ?: secondary.workTitle.takeIf { w ->
          resolvedEditionNorm != null && normalizeComparisonText(w) != resolvedEditionNorm
        }

    val merged =
      primary.copy(
        subtitle = pickRicherText(primary.subtitle, secondary.subtitle),
        originalTitle = resolvedOriginalTitle,
        editionTitle = resolvedEditionTitle,
        contributors = mergedContributors,
        publisher = pickRicherText(primary.publisher, secondary.publisher),
        publicationYear = primary.publicationYear ?: secondary.publicationYear,
        totalPages = primary.totalPages ?: secondary.totalPages,
        isbn10 = isbnPair.isbn10,
        isbn13 = isbnPair.isbn13,
        language = mergedLanguage,
        canonicalLanguageTag = langDecision.canonicalTag,
        languageTierRank = langDecision.tierRank,
        languageConfidenceName = langDecision.confidenceName,
        hasLanguageConflict = langDecision.hasConflict,
        format = primary.format ?: secondary.format,
        editionLabel = pickRicherText(primary.editionLabel, secondary.editionLabel),
        seriesName = pickRicherText(primary.seriesName, secondary.seriesName),
        seriesVolume = primary.seriesVolume ?: secondary.seriesVolume,
        categories = mergedCategories,
        coverCandidates = mergedCovers,
        synopsisCandidates = mergedSynopses,
        externalWorkKey = primary.externalWorkKey ?: secondary.externalWorkKey,
        externalIds = mergedExternalIds,
        sources = mergedSources,
        queryMatchScore = maxOf(primary.queryMatchScore, secondary.queryMatchScore),
        workEditionCount = maxOf(primary.workEditionCount, secondary.workEditionCount),
        workReadingLogCount = maxOf(primary.workReadingLogCount, secondary.workReadingLogCount),
        workRatingsCount = maxOf(primary.workRatingsCount, secondary.workRatingsCount),
        availableWorkLanguages = mergedWorkLangs,
      )
    return merged.copy(reliabilityScore = reliabilityScorer(merged, preferredLanguage))
  }

  data class ConsolidatedLanguage(
    val language: String?,
    val canonicalTag: String?,
    val tierRank: Int,
    val confidenceName: String,
    val hasConflict: Boolean,
  )

  fun normalizeComparisonText(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    val nfkc = Normalizer.normalize(raw, Normalizer.Form.NFKC)
      .replace(controlCharsRegex, " ")
      .replace(typographicApostropheRegex, "'")
      .replace(intraWordApostropheRegex, "")
      .replace(trailingPossessiveApostropheRegex, "")
    val decomposed = Normalizer.normalize(nfkc.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
    return decomposed
      .replace(combiningDiacriticsRegex, "")
      .replace(nonAlphaNumSpaceRegex, " ")
      .replace(whitespaceRegex, " ")
      .trim()
  }

  fun normalizePublisherForComparison(raw: String?): String {
    val norm = normalizeComparisonText(raw)
    if (norm.isEmpty()) return ""
    val stripped = publisherNoiseRegex.replace(norm, " ").replace(whitespaceRegex, " ").trim()
    return stripped.ifBlank { norm }
  }

  data class CanonicalIsbnPair(val isbn13: String?, val isbn10: String?) {
    val best: String? get() = isbn13 ?: isbn10
  }

  fun resolveCanonicalIsbnPair(cand: SearchEditionCandidate): CanonicalIsbnPair {
    val p13 = cand.isbn13?.let { BibliographicMath.parseIsbn(it) }
    val p10 = cand.isbn10?.let { BibliographicMath.parseIsbn(it) }
    val final13 = p13?.isbn13 ?: p10?.isbn13
    val final10 = p10?.isbn10 ?: p13?.isbn10
    return CanonicalIsbnPair(isbn13 = final13, isbn10 = final10)
  }

  private fun consolidateIsbns(primary: SearchEditionCandidate, secondary: SearchEditionCandidate): CanonicalIsbnPair {
    val p = resolveCanonicalIsbnPair(primary)
    val s = resolveCanonicalIsbnPair(secondary)
    val raw13 = p.isbn13 ?: s.isbn13
    val raw10 = p.isbn10 ?: s.isbn10
    val converted13 = raw13 ?: raw10?.let { BibliographicMath.convertIsbn10To13(it) }
    val converted10 = raw10 ?: raw13?.let { BibliographicMath.convertIsbn13To10(it) }
    return CanonicalIsbnPair(isbn13 = converted13, isbn10 = converted10)
  }

  private fun pickRicherText(a: String?, b: String?): String? {
    val cleanA = a?.trim()?.takeIf { it.isNotEmpty() }
    val cleanB = b?.trim()?.takeIf { it.isNotEmpty() }
    return when {
      cleanA == null -> cleanB
      cleanB == null -> cleanA
      cleanB.length > cleanA.length + 6 && normalizeComparisonText(cleanA) in normalizeComparisonText(cleanB) -> cleanB
      else -> cleanA
    }
  }

  private data class AuthorMatchResult(
    val strongMatch: Boolean,
    val compatibleWithoutFullNames: Boolean,
    val hasConflict: Boolean,
    val bothMissing: Boolean,
  )

  private data class NormalizedAuthor(
    val tokens: List<String>,
    val surname: String,
    val givenTokens: List<String>,
  )

  private fun parseNormalizedAuthors(contributors: List<CandidateContributor>): List<NormalizedAuthor> {
    val primaries =
      contributors.filter { it.role.isPrimaryWorkRole }.ifEmpty { contributors }
    return primaries.mapNotNull { c ->
      val raw = c.name.trim()
      if (raw.isEmpty()) return@mapNotNull null
      val reordered =
        if (',' in raw && raw.count { it == ',' } == 1) {
          val parts = raw.split(',', limit = 2)
          val last = parts[0].trim()
          val first = parts[1].trim()
          if (last.isNotEmpty() && first.isNotEmpty() && !first.contains('&')) "$first $last" else raw
        } else {
          raw
        }
      val normalized = normalizeComparisonText(reordered)
      val tokens = normalized.split(' ').filter { it.isNotBlank() }
      if (tokens.isEmpty()) return@mapNotNull null
      NormalizedAuthor(
        tokens = tokens,
        surname = tokens.last(),
        givenTokens = tokens.dropLast(1),
      )
    }
  }

  private fun singleAuthorSimilarity(a: NormalizedAuthor, b: NormalizedAuthor): Float {
    if (a.tokens == b.tokens) return 1.0f
    val surnameMatch =
      a.surname == b.surname ||
        BibliographicMath.tokenSimilarity(a.surname, b.surname) >= 0.90f
    if (!surnameMatch) {
      // Handle multi-part surnames where last two tokens match reversed or compound
      val overlap = a.tokens.intersect(b.tokens.toSet()).size
      val minSize = minOf(a.tokens.size, b.tokens.size).coerceAtLeast(1)
      return if (overlap == minSize && overlap >= 2) 0.85f else 0.0f
    }
    if (a.givenTokens.isEmpty() || b.givenTokens.isEmpty()) return 0.72f
    val firstA = a.givenTokens.first()
    val firstB = b.givenTokens.first()
    val firstCompatible =
      firstA == firstB ||
        (firstA.length == 1 && firstB.startsWith(firstA)) ||
        (firstB.length == 1 && firstA.startsWith(firstB)) ||
        BibliographicMath.tokenSimilarity(firstA, firstB) >= 0.85f
    if (!firstCompatible) return 0.15f

    // Compare any middle initial/name if both exist
    val midA = a.givenTokens.getOrNull(1)
    val midB = b.givenTokens.getOrNull(1)
    if (midA != null && midB != null) {
      val midCompat =
        midA == midB ||
          (midA.length == 1 && midB.startsWith(midA)) ||
          (midB.length == 1 && midA.startsWith(midB))
      if (!midCompat) return 0.55f
    }
    return 0.94f
  }

  private fun matchAuthors(
    contribsA: List<CandidateContributor>,
    contribsB: List<CandidateContributor>,
  ): AuthorMatchResult {
    val authA = parseNormalizedAuthors(contribsA)
    val authB = parseNormalizedAuthors(contribsB)
    if (authA.isEmpty() && authB.isEmpty()) {
      return AuthorMatchResult(strongMatch = false, compatibleWithoutFullNames = false, hasConflict = false, bothMissing = true)
    }
    if (authA.isEmpty() || authB.isEmpty()) {
      return AuthorMatchResult(strongMatch = false, compatibleWithoutFullNames = true, hasConflict = false, bothMissing = false)
    }
    var matchedPairs = 0
    var bestSim = 0f
    for (a in authA) {
      val pairSim = authB.maxOfOrNull { b -> singleAuthorSimilarity(a, b) } ?: 0f
      if (pairSim > bestSim) bestSim = pairSim
      if (pairSim >= 0.70f) matchedPairs++
    }
    if (matchedPairs == 0 || bestSim < 0.70f) {
      return AuthorMatchResult(strongMatch = false, compatibleWithoutFullNames = false, hasConflict = true, bothMissing = false)
    }
    // Guard against one-author vs clearly distinct multi-author anthology mismatch when counts diverge sharply
    val allCovered = matchedPairs == minOf(authA.size, authB.size)
    return AuthorMatchResult(
      strongMatch = bestSim >= 0.85f && allCovered,
      compatibleWithoutFullNames = allCovered,
      hasConflict = !allCovered && abs(authA.size - authB.size) >= 2,
      bothMissing = false,
    )
  }

  private fun mergeContributors(
    primary: List<CandidateContributor>,
    secondary: List<CandidateContributor>,
  ): List<CandidateContributor> {
    val result = primary.toMutableList()
    for (cand in secondary) {
      val candAuthors = parseNormalizedAuthors(listOf(cand))
      val existingIdx =
        result.indexOfFirst { existing ->
          if (existing.role != cand.role) return@indexOfFirst false
          val normA = normalizeComparisonText(existing.name)
          val normB = normalizeComparisonText(cand.name)
          if (normA == normB) return@indexOfFirst true
          val exAuthors = parseNormalizedAuthors(listOf(existing))
          exAuthors.isNotEmpty() && candAuthors.isNotEmpty() && singleAuthorSimilarity(exAuthors.first(), candAuthors.first()) >= 0.88f
        }
      val existingForIds = if (existingIdx >= 0) result[existingIdx] else null
      // Two same-name contributors carrying disjoint identifier sets
      // (for example an OLID on one side and a QID on the other, with
      // no shared exact pair) may be homonyms. Unioning their ids by
      // name would mint a Franken-identity mixing two people, so both
      // entries are kept separate for later explicit resolution.
      val disjointIdentifierSets =
        existingForIds != null &&
          existingForIds.resolvedExternalIds.isNotEmpty() &&
          cand.resolvedExternalIds.isNotEmpty() &&
          existingForIds.resolvedExternalIds.none { (source, id) ->
            cand.resolvedExternalIds[source] == id
          }
      if (existingIdx >= 0 && !disjointIdentifierSets) {
        val existing = result[existingIdx]
        // Prefer longer/fuller display name (e.g. "J. K. Rowling" or "Joanne K. Rowling" over "Rowling, J.")
        val candCleaner = ',' !in cand.name && (',' in existing.name || cand.name.length > existing.name.length + 2)
        // External identifiers only merge on an exact normalized-name match, never on
        // similarity alone, so an id cannot move to a merely similar contributor.
        val exactNameMatch =
          normalizeComparisonText(existing.name) == normalizeComparisonText(cand.name)
        val mergedIds =
          if (exactNameMatch) {
            cand.resolvedExternalIds + existing.resolvedExternalIds
          } else {
            existing.resolvedExternalIds
          }
        result[existingIdx] =
          existing.copy(
            name = if (candCleaner) cand.name else existing.name,
            externalId = existing.externalId ?: cand.externalId?.takeIf { exactNameMatch },
            externalIds = mergedIds,
          )
      } else {
        result.add(cand)
      }
    }
    return result
  }

  private data class LanguageCompatibility(val compatible: Boolean, val exactOrRegionalMatch: Boolean)

  private fun assessLanguageCompatibility(
    a: SearchEditionCandidate,
    b: SearchEditionCandidate,
  ): LanguageCompatibility {
    val tagA = (a.canonicalLanguageTag ?: BibliographicMath.normalizeLanguageCode(a.language))?.lowercase(Locale.ROOT)
    val tagB = (b.canonicalLanguageTag ?: BibliographicMath.normalizeLanguageCode(b.language))?.lowercase(Locale.ROOT)
    if (tagA == null || tagB == null) {
      return LanguageCompatibility(compatible = true, exactOrRegionalMatch = false)
    }
    if (tagA == tagB) {
      return LanguageCompatibility(compatible = true, exactOrRegionalMatch = true)
    }
    val ptWildcardCompat =
      (tagA == "pt" && (tagB == "pt-br" || tagB == "pt-pt")) ||
        (tagB == "pt" && (tagA == "pt-br" || tagA == "pt-pt"))
    if (ptWildcardCompat) {
      return LanguageCompatibility(compatible = true, exactOrRegionalMatch = true)
    }
    // pt-br vs pt-pt or en vs pt/es/fr -> never merge!
    val confA = a.languageConfidenceName == LanguageConfidence.CONFIRMED.name
    val confB = b.languageConfidenceName == LanguageConfidence.CONFIRMED.name
    val distinctPtRegions = (tagA == "pt-br" && tagB == "pt-pt") || (tagA == "pt-pt" && tagB == "pt-br")
    if (distinctPtRegions) {
      return LanguageCompatibility(compatible = false, exactOrRegionalMatch = false)
    }
    val baseA = tagA.substringBefore('-')
    val baseB = tagB.substringBefore('-')
    if (baseA != baseB && (confA || confB || tagA != "pt" || tagB != "pt")) {
      return LanguageCompatibility(compatible = false, exactOrRegionalMatch = false)
    }
    return LanguageCompatibility(compatible = true, exactOrRegionalMatch = false)
  }

  private fun hasVolumeOrBundleConflict(a: TitleStructure, b: TitleStructure): Boolean {
    if (a.bundleKind != b.bundleKind) {
      val singleSeriesBridge =
        ((a.bundleKind == TitleBundleKind.SINGLE && b.bundleKind == TitleBundleKind.SERIES_VOLUME) ||
          (a.bundleKind == TitleBundleKind.SERIES_VOLUME && b.bundleKind == TitleBundleKind.SINGLE)) &&
          (a.volumeNumber ?: 1) <= 1 &&
          (b.volumeNumber ?: 1) <= 1
      if (!singleSeriesBridge) return true
    }
    if (a.volumeNumber != null && b.volumeNumber != null && a.volumeNumber != b.volumeNumber) return true
    if ((a.volumeNumber ?: 1) > 1 && b.volumeNumber == null) return true
    if ((b.volumeNumber ?: 1) > 1 && a.volumeNumber == null) return true
    return false
  }

  private fun inferFormatSignal(cand: SearchEditionCandidate, struct: TitleStructure): EditionFormat? {
    cand.format?.takeIf { it != EditionFormat.OTHER }?.let { return it }
    val cuesText = normalizeComparisonText(
      listOfNotNull(cand.editionLabel, cand.subtitle, struct.subtitleNormalized).joinToString(" ")
    )
    return when {
      "capa dura" in cuesText || "hardcover" in cuesText -> EditionFormat.HARDCOVER
      "brochura" in cuesText || "paperback" in cuesText || "capa comum" in cuesText -> EditionFormat.PAPERBACK
      "pocket" in cuesText || "bolso" in cuesText || "mass market" in cuesText -> EditionFormat.POCKET
      "ebook" in cuesText || "kindle" in cuesText || "epub" in cuesText -> EditionFormat.EBOOK
      MetadataSource.APPLE_BOOKS in cand.sources && cand.sources.size == 1 -> EditionFormat.EBOOK
      else -> null
    }
  }

  private fun extractEditionQualifiers(cand: SearchEditionCandidate, struct: TitleStructure): Set<String> {
    val combined = normalizeComparisonText(
      listOfNotNull(cand.editionLabel, cand.subtitle, struct.subtitleNormalized, cand.editionTitle, cand.workTitle)
        .joinToString(" ")
    )
    if (combined.isEmpty()) return emptySet()
    val tags = mutableSetOf<String>()
    if (illustratedCueRegex.containsMatchIn(combined)) tags += "ILLUSTRATED"
    if (revisedCueRegex.containsMatchIn(combined)) tags += "REVISED"
    if (annotatedCueRegex.containsMatchIn(combined)) tags += "ANNOTATED"
    if (collectorOrSpecialCueRegex.containsMatchIn(combined)) tags += "SPECIAL"
    if (abridgedCueRegex.containsMatchIn(combined)) tags += "ABRIDGED"
    else if (unabridgedCueRegex.containsMatchIn(combined)) tags += "UNABRIDGED"
    houseCueRegex.find(combined)?.value?.let { house ->
      val normHouse =
        when (house.lowercase(Locale.ROOT)) {
          "grifinoria", "gryffindor" -> "GRYFFINDOR"
          "sonserina", "slytherin" -> "SLYTHERIN"
          "corvinal", "ravenclaw" -> "RAVENCLAW"
          else -> "HUFFLEPUFF"
        }
      tags += "HOUSE:$normHouse"
    }
    editionOrdinalRegex.find(combined)?.let { match ->
      val num = match.groupValues.drop(1).firstOrNull { it.isNotBlank() }
      if (!num.isNullOrBlank()) tags += "ORD:$num"
    }
    return tags
  }

  private fun hasConflictingEditionQualifiers(a: Set<String>, b: Set<String>): Boolean {
    if (a.isEmpty() && b.isEmpty()) return false
    if ("ILLUSTRATED" in a != "ILLUSTRATED" in b) return true
    if ("REVISED" in a != "REVISED" in b) return true
    if ("ANNOTATED" in a != "ANNOTATED" in b) return true
    if ("ABRIDGED" in a && "UNABRIDGED" in b) return true
    if ("UNABRIDGED" in a && "ABRIDGED" in b) return true
    val housesA = a.filter { it.startsWith("HOUSE:") }
    val housesB = b.filter { it.startsWith("HOUSE:") }
    if (housesA.isNotEmpty() || housesB.isNotEmpty()) {
      if (housesA != housesB) return true
    }
    val ordsA = a.filter { it.startsWith("ORD:") }
    val ordsB = b.filter { it.startsWith("ORD:") }
    if (ordsA.isNotEmpty() && ordsB.isNotEmpty() && ordsA != ordsB) return true
    if ("SPECIAL" in a != "SPECIAL" in b) return true
    return false
  }

  private data class TitleComparisonResult(
    val bestFormSimilarity: Float,
    val sharedSignificantTokens: Int,
    val hasSubtitleConflict: Boolean,
  )

  private fun compareTitlesAndSubtitles(
    a: SearchEditionCandidate,
    b: SearchEditionCandidate,
    structA: TitleStructure,
    structB: TitleStructure,
  ): TitleComparisonResult {
    val formsA =
      listOfNotNull(
          a.editionTitle,
          a.workTitle,
          a.originalTitle,
          structA.baseNormalizedWithArticle,
        )
        .map { normalizeComparisonText(baseTitleSegment(it)) }
        .filter { it.isNotBlank() }
        .distinct()
    val formsB =
      listOfNotNull(
          b.editionTitle,
          b.workTitle,
          b.originalTitle,
          structB.baseNormalizedWithArticle,
        )
        .map { normalizeComparisonText(baseTitleSegment(it)) }
        .filter { it.isNotBlank() }
        .distinct()

    var maxSim = 0f
    var maxShared = 0
    for (fa in formsA) {
      val tokA = fa.split(' ').filter { it.length >= 2 }.toSet()
      for (fb in formsB) {
        val sim =
          if (fa == fb) 1.0f
          else tokenJaccardDice(fa, fb)
        if (sim > maxSim) maxSim = sim
        val tokB = fb.split(' ').filter { it.length >= 2 }.toSet()
        val shared = tokA.intersect(tokB).size
        if (shared > maxShared) maxShared = shared
      }
    }

    val subA = normalizeComparisonText(structA.subtitleNormalized)
    val subB = normalizeComparisonText(structB.subtitleNormalized)
    val edOnlyA = RelevanceAndDerivativeFilter.isEditionOrVolumeSubtitle(subA)
    val edOnlyB = RelevanceAndDerivativeFilter.isEditionOrVolumeSubtitle(subB)
    val subtitleConflict =
      when {
        subA.isNotEmpty() && subB.isNotEmpty() && !edOnlyA && !edOnlyB ->
          tokenJaccardDice(subA, subB) < 0.72f
        (subA.isNotEmpty() && !edOnlyA && subB.isEmpty()) ||
          (subB.isNotEmpty() && !edOnlyB && subA.isEmpty()) -> true
        else -> false
      }

    return TitleComparisonResult(
      bestFormSimilarity = maxSim,
      sharedSignificantTokens = maxShared,
      hasSubtitleConflict = subtitleConflict,
    )
  }

  private fun baseTitleSegment(raw: String): String =
    raw.substringBefore(':')
      .substringBefore('(')
      .substringBefore(" - ")
      .substringBefore(" — ")
      .substringBefore(" – ")
      .trim()

  private fun tokenJaccardDice(normA: String, normB: String): Float {
    if (normA.isEmpty() || normB.isEmpty()) return 0f
    if (normA == normB) return 1f
    val setA = normA.split(' ').filter { it.isNotBlank() }.toSet()
    val setB = normB.split(' ').filter { it.isNotBlank() }.toSet()
    if (setA.isEmpty() || setB.isEmpty()) return 0f
    val inter = setA.intersect(setB).size.toFloat()
    return (2f * inter) / (setA.size + setB.size).toFloat()
  }

  private data class PublisherCompareResult(val strongMatch: Boolean, val explicitMismatch: Boolean)

  private fun comparePublishers(pubA: String?, pubB: String?): PublisherCompareResult {
    val normA = normalizePublisherForComparison(pubA)
    val normB = normalizePublisherForComparison(pubB)
    if (normA.isEmpty() || normB.isEmpty()) {
      return PublisherCompareResult(strongMatch = false, explicitMismatch = false)
    }
    if (normA == normB) return PublisherCompareResult(strongMatch = true, explicitMismatch = false)
    val sim = tokenJaccardDice(normA, normB)
    if (sim >= 0.80f || normA in normB || normB in normA) {
      return PublisherCompareResult(strongMatch = true, explicitMismatch = false)
    }
    return PublisherCompareResult(strongMatch = false, explicitMismatch = true)
  }

  private fun hasSharedCanonicalCoverAsset(
    a: SearchEditionCandidate,
    b: SearchEditionCandidate,
  ): Boolean {
    val keysA =
      a.coverCandidates
        .filterNot { it.isWorkFallback }
        .map { CoverRanker.coverIdentityKey(it.imageUrl) }
        .filter { it.isNotBlank() }
        .toSet()
    val keysB =
      b.coverCandidates
        .filterNot { it.isWorkFallback }
        .map { CoverRanker.coverIdentityKey(it.imageUrl) }
        .filter { it.isNotBlank() }
        .toSet()
    if (keysA.isNotEmpty() && keysA.any { it in keysB }) return true

    val hashesA =
      a.coverCandidates
        .filterNot { it.isSynthetic }
        .mapNotNull { it.perceptualHashHex?.takeIf(String::isNotBlank) }
        .toSet()
    if (hashesA.isEmpty()) return false
    val hashesB =
      b.coverCandidates
        .filterNot { it.isSynthetic }
        .mapNotNull { it.perceptualHashHex?.takeIf(String::isNotBlank) }
        .toSet()
    return hashesA.any { it in hashesB }
  }
}
