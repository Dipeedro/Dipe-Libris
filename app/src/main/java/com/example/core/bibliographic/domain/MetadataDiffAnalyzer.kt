package com.example.core.bibliographic.domain

import com.example.core.data.local.db.MetadataSuggestionEntity
import com.example.core.model.BibliographicMath
import com.example.core.model.BookDetailAggregate
import com.example.core.model.ContributorRole
import com.example.core.model.Edition
import com.example.core.model.Work
import com.example.core.model.MetadataSuggestionScope
import com.example.core.model.MetadataSuggestionStatus
import com.example.core.model.SearchEditionCandidate

object WorkEditMask {
  const val TITLE = 1L shl 0
  const val AUTHOR = 1L shl 1
  const val SUBTITLE = 1L shl 2
  const val ORIGINAL_TITLE = 1L shl 3
  const val GENRE = 1L shl 4
  const val SYNOPSIS = 1L shl 5

  fun isLocked(mask: Long, flag: Long): Boolean = (mask and flag) != 0L
}

object MetadataDiffAnalyzer {

  fun analyze(
    book: BookDetailAggregate,
    candidates: List<SearchEditionCandidate>,
    existingSuggestions: List<MetadataSuggestionEntity>,
    preferredLanguage: String? = null,
  ): List<MetadataSuggestionEntity> {
    if (candidates.isEmpty()) return emptyList()
    val work = book.work
    val primaryEdition =
      book.editions.firstOrNull { it.edition.isPrimary }?.edition ?: book.editions.firstOrNull()?.edition
    val rejectedKeys =
      existingSuggestions
        .filter { it.status == MetadataSuggestionStatus.REJECTED || it.status == MetadataSuggestionStatus.PENDING }
        .map { "${it.scope.name}|${it.editionId ?: 0L}|${it.fieldName}|${it.suggestedValue}" }
        .toSet()

    val suggestions = mutableListOf<MetadataSuggestionEntity>()
    val now = System.currentTimeMillis()

    fun tryAdd(
      scope: MetadataSuggestionScope,
      editionId: Long?,
      fieldName: String,
      currentValue: String?,
      suggestedValue: String?,
      sourceName: String,
      reason: String,
      confidenceScore: Int,
    ) {
      val cleanSuggested = suggestedValue?.trim()?.takeIf { it.isNotEmpty() } ?: return
      val cleanCurrent = currentValue?.trim()?.takeIf { it.isNotEmpty() }
      if (cleanCurrent != null && BibliographicMath.normalizeText(cleanCurrent) == BibliographicMath.normalizeText(cleanSuggested)) {
        return
      }
      val dedupeKey = "${scope.name}|${editionId ?: 0L}|$fieldName|$cleanSuggested"
      if (dedupeKey in rejectedKeys) return
      val alreadyAdded = suggestions.any { it.scope == scope && it.editionId == editionId && it.fieldName == fieldName }
      if (alreadyAdded) return

      suggestions.add(
        MetadataSuggestionEntity(
          workId = work.id,
          editionId = editionId,
          scope = scope,
          fieldName = fieldName,
          currentValue = cleanCurrent,
          suggestedValue = cleanSuggested,
          sourceName = sourceName,
          // Every suggestion this analyzer emits already passed the
          // strong-match gate; the marker is the provenance accept
          // revalidation checks. Legacy pending rows without it are
          // revalidated against fresh candidates before writing.
          reason = strongReason(reason),
          confidenceScore = confidenceScore,
          status = MetadataSuggestionStatus.PENDING,
          createdAtEpochMillis = now,
        )
      )
    }

    // Match best candidate per existing edition (by ISBN first, else top candidate for work)
    for (edWithCopies in book.editions) {
      val edition = edWithCopies.edition
      val matchingCandidate =
        findBestCandidateForEdition(book.work, edition, candidates) ?: continue
      val sourceLabel = matchingCandidate.sources.joinToString(" + ") { it.displayName }

      if (edition.isbn13.isNullOrBlank() && !matchingCandidate.isbn13.isNullOrBlank()) {
        tryAdd(
          scope = MetadataSuggestionScope.EDITION,
          editionId = edition.id,
          fieldName = FIELD_ISBN13,
          currentValue = edition.isbn13 ?: edition.isbn,
          suggestedValue = matchingCandidate.isbn13,
          sourceName = sourceLabel,
          reason = REASON_MISSING_FIELD,
          confidenceScore = matchingCandidate.reliabilityScore,
        )
      }

      if (edition.publisherOrNote.isNullOrBlank() && !matchingCandidate.publisher.isNullOrBlank()) {
        tryAdd(
          scope = MetadataSuggestionScope.EDITION,
          editionId = edition.id,
          fieldName = FIELD_PUBLISHER,
          currentValue = edition.publisherOrNote,
          suggestedValue = matchingCandidate.publisher,
          sourceName = sourceLabel,
          reason = REASON_MISSING_FIELD,
          confidenceScore = matchingCandidate.reliabilityScore,
        )
      }

      if (edition.publicationYear == null && matchingCandidate.publicationYear != null) {
        tryAdd(
          scope = MetadataSuggestionScope.EDITION,
          editionId = edition.id,
          fieldName = FIELD_PUBLICATION_YEAR,
          currentValue = edition.publicationYear?.toString(),
          suggestedValue = matchingCandidate.publicationYear.toString(),
          sourceName = sourceLabel,
          reason = REASON_MISSING_FIELD,
          confidenceScore = matchingCandidate.reliabilityScore,
        )
      }

      if (edition.totalPages == null && matchingCandidate.totalPages != null) {
        tryAdd(
          scope = MetadataSuggestionScope.EDITION,
          editionId = edition.id,
          fieldName = FIELD_TOTAL_PAGES,
          currentValue = edition.totalPages?.toString(),
          suggestedValue = matchingCandidate.totalPages.toString(),
          sourceName = sourceLabel,
          reason = REASON_MISSING_FIELD,
          confidenceScore = matchingCandidate.reliabilityScore,
        )
      }

      if (edition.seriesName.isNullOrBlank() && !matchingCandidate.seriesName.isNullOrBlank()) {
        val seriesDisplay =
          listOfNotNull(matchingCandidate.seriesName, matchingCandidate.seriesVolume?.let { "#$it" })
            .joinToString(" ")
        tryAdd(
          scope = MetadataSuggestionScope.EDITION,
          editionId = edition.id,
          fieldName = FIELD_SERIES_NAME,
          currentValue = edition.seriesName,
          suggestedValue = seriesDisplay,
          sourceName = sourceLabel,
          reason = REASON_SERIES_IDENTIFIED,
          confidenceScore = matchingCandidate.reliabilityScore,
        )
      }

      if (edition.translator.isNullOrBlank() && !matchingCandidate.translatorsText.isNullOrBlank()) {
        tryAdd(
          scope = MetadataSuggestionScope.EDITION,
          editionId = edition.id,
          fieldName = FIELD_TRANSLATOR,
          currentValue = edition.translator,
          suggestedValue = matchingCandidate.translatorsText,
          sourceName = sourceLabel,
          reason = REASON_MISSING_FIELD,
          confidenceScore = matchingCandidate.reliabilityScore,
        )
      }

      if (!edition.isCoverCustomized && edition.coverUri.isNullOrBlank()) {
        val bestCover = matchingCandidate.bestCover
        if (bestCover != null) {
          tryAdd(
            scope = MetadataSuggestionScope.EDITION,
            editionId = edition.id,
            fieldName = FIELD_COVER_URL,
            currentValue = edition.coverUri,
            suggestedValue = bestCover.imageUrl,
            sourceName = bestCover.source.displayName,
            reason = REASON_COVER_FOUND,
            confidenceScore = bestCover.score,
          )
        }
      }
    }

    // Work-level suggestions only from a candidate that strongly
    // matches this work (exact ISBN of an edition, or exact base title
    // plus matching author). Reliability alone never qualifies a
    // candidate: a similar title from another work or edition must not
    // feed subtitle or synopsis suggestions.
    val strongCandidates =
      candidates.filter { candidate -> strongCandidateForWork(book, candidate) }
    val topCandidate =
      strongCandidates.firstOrNull { cand ->
        primaryEdition?.isbn13 != null && cand.isbn13 == primaryEdition.isbn13
      } ?: strongCandidates.maxByOrNull { it.reliabilityScore }

    if (topCandidate != null) {
      val sourceLabel = topCandidate.sources.joinToString(" + ") { it.displayName }

      if (!WorkEditMask.isLocked(work.userEditedMask, WorkEditMask.SUBTITLE) &&
        work.subtitle.isNullOrBlank() &&
        !topCandidate.subtitle.isNullOrBlank()
      ) {
        tryAdd(
          scope = MetadataSuggestionScope.WORK,
          editionId = null,
          fieldName = FIELD_SUBTITLE,
          currentValue = work.subtitle,
          suggestedValue = topCandidate.subtitle,
          sourceName = sourceLabel,
          reason = REASON_MISSING_FIELD,
          confidenceScore = topCandidate.reliabilityScore,
        )
      }

      if (!work.isSynopsisCustomized && !WorkEditMask.isLocked(work.userEditedMask, WorkEditMask.SYNOPSIS)) {
        val rankedSynopses =
          SynopsisSelector.rankAndDeduplicate(
            candidates = strongCandidates.flatMap { it.synopsisCandidates },
            preferredLanguage = preferredLanguage,
            editionLanguage = primaryEdition?.language,
          )
        val bestSynopsis = rankedSynopses.firstOrNull()
        if (bestSynopsis != null) {
          val currentLen = work.activeSynopsis?.length ?: 0
          val isSignificantlyBetter = work.activeSynopsis.isNullOrBlank() || (bestSynopsis.text.length > currentLen + 120 && currentLen < 120)
          if (isSignificantlyBetter) {
            tryAdd(
              scope = MetadataSuggestionScope.WORK,
              editionId = null,
              fieldName = FIELD_SYNOPSIS,
              currentValue = work.activeSynopsis,
              suggestedValue = bestSynopsis.text,
              sourceName = bestSynopsis.source.displayName,
              reason = if (work.activeSynopsis.isNullOrBlank()) REASON_MISSING_FIELD else REASON_RICHER_SYNOPSIS,
              confidenceScore = bestSynopsis.score,
            )
          }
        }
      }
    }

    return suggestions
  }

  /** Provenance marker appended to the reason of strong-match suggestions. */
  const val STRONG_MATCH_MARKER = "|strong_match"

  fun strongReason(reason: String): String =
    if (reason.endsWith(STRONG_MATCH_MARKER)) reason else reason + STRONG_MATCH_MARKER

  fun hasStrongProvenance(reason: String): Boolean = reason.endsWith(STRONG_MATCH_MARKER)

  fun baseReason(reason: String): String = reason.removeSuffix(STRONG_MATCH_MARKER)

  /**
   * A candidate may feed work-level data (subtitle, synopsis) only when
   * it carries the exact ISBN of one of the work's editions or matches
   * exact base title plus author. Reliability alone never qualifies.
   */
  internal fun strongCandidateForWork(
    book: BookDetailAggregate,
    candidate: SearchEditionCandidate,
  ): Boolean =
    book.editions.any { edWithCopies -> isbnMatches(edWithCopies.edition, candidate) } ||
      strongWorkMatch(book.work, candidate)

  /**
   * A candidate may feed one edition's data (publisher, year, pages,
   * cover, translator, series) only on exact ISBN, or, when the local
   * edition has no ISBN, on exact base title plus matching author in a
   * compatible language. An edition with an ISBN never takes another
   * edition's data.
   */
  internal fun strongCandidateForEdition(
    work: Work,
    edition: Edition,
    candidate: SearchEditionCandidate,
  ): Boolean {
    if (isbnMatches(edition, candidate)) return true
    val hasIsbn =
      edition.isbn13 != null ||
        edition.isbn10 != null ||
        BibliographicMath.parseIsbn(edition.isbn) != null
    if (hasIsbn) return false
    val edLang = BibliographicMath.normalizeLanguageCode(edition.language)
    val languageCompatible =
      edLang == null || candidate.language == null || candidate.language == edLang
    return languageCompatible && strongWorkMatch(work, candidate)
  }

  /**
   * True when [candidate] actually carries [suggestedValue] for
   * [fieldName]. Accept revalidation of legacy pending suggestions
   * (created before strong-match provenance existed) requires a fresh
   * strong candidate providing the exact suggested value; a strong
   * candidate for the work that says something else proves nothing
   * about this suggestion.
   */
  internal fun candidateProvidesSuggestedValue(
    candidate: SearchEditionCandidate,
    fieldName: String,
    suggestedValue: String,
  ): Boolean {
    fun sameText(a: String?, b: String): Boolean =
      a != null &&
        BibliographicMath.normalizeText(a) == BibliographicMath.normalizeText(b)
    return when (fieldName) {
      FIELD_SUBTITLE -> sameText(candidate.subtitle, suggestedValue)
      FIELD_SYNOPSIS ->
        candidate.synopsisCandidates.any { sameText(it.text, suggestedValue) }
      FIELD_ISBN13 -> sameText(candidate.isbn13, suggestedValue)
      FIELD_PUBLISHER -> sameText(candidate.publisher, suggestedValue)
      FIELD_PUBLICATION_YEAR ->
        candidate.publicationYear?.toString() == suggestedValue.trim()
      FIELD_TOTAL_PAGES -> candidate.totalPages?.toString() == suggestedValue.trim()
      FIELD_SERIES_NAME -> {
        val seriesDisplay =
          listOfNotNull(
              candidate.seriesName,
              candidate.seriesVolume?.let { "#$it" },
            )
            .joinToString(" ")
        sameText(seriesDisplay, suggestedValue) ||
          sameText(candidate.seriesName, suggestedValue)
      }
      FIELD_TRANSLATOR -> sameText(candidate.translatorsText, suggestedValue)
      FIELD_COVER_URL ->
        candidate.coverCandidates.any { cover ->
          cover.imageUrl == suggestedValue ||
            suggestedValue in cover.fallbackImageUrls
        }
      else -> false
    }
  }

  internal fun isbnMatches(edition: Edition, candidate: SearchEditionCandidate): Boolean {
    val ed13 = edition.isbn13 ?: BibliographicMath.parseIsbn(edition.isbn)?.isbn13
    val ed10 = edition.isbn10 ?: BibliographicMath.parseIsbn(edition.isbn)?.isbn10
    return (ed13 != null && candidate.isbn13 == ed13) ||
      (ed10 != null && candidate.isbn10 == ed10)
  }

  /**
   * Edition fields (publisher, year, pages, cover, translator, series)
   * describe one physical edition. They may only come from the exact
   * ISBN match, or, when the local edition has no ISBN, from a
   * candidate with exact base title and matching author in a
   * compatible language. If the edition has an ISBN and no candidate
   * carries it, there is no suggestion: another edition's data is not
   * a suggestion, it is an error waiting for one tap.
   */
  private fun findBestCandidateForEdition(
    work: Work,
    edition: Edition,
    candidates: List<SearchEditionCandidate>,
  ): SearchEditionCandidate? {
    candidates.firstOrNull { isbnMatches(edition, it) }?.let { return it }
    return candidates
      .filter { cand -> strongCandidateForEdition(work, edition, cand) }
      .maxByOrNull { it.reliabilityScore }
  }

  /**
   * Exact normalized base title (work title or original title against
   * the candidate's work/edition/original title) plus a matching
   * author or co-author. Both halves are required.
   */
  internal fun strongWorkMatch(work: Work, candidate: SearchEditionCandidate): Boolean {
    val localTitles =
      listOfNotNull(work.title, work.originalTitle)
        .map { BibliographicMath.normalizeBaseTitle(it) }
        .filter { it.length >= 4 }
        .toSet()
    if (localTitles.isEmpty()) return false
    val candidateTitles =
      listOfNotNull(candidate.workTitle, candidate.editionTitle, candidate.originalTitle)
        .map { BibliographicMath.normalizeBaseTitle(it) }
        .toSet()
    if (localTitles.intersect(candidateTitles).isEmpty()) return false
    val localAuthors =
      work.author.split(",", ";").map { BibliographicMath.normalizeText(it) }
        .filter { it.isNotBlank() }
    if (localAuthors.isEmpty()) return false
    val candidateAuthors =
      candidate.contributors
        .filter {
          it.role == ContributorRole.AUTHOR || it.role == ContributorRole.CO_AUTHOR
        }
        .map { BibliographicMath.normalizeText(it.name) }
        .filter { it.isNotBlank() }
    if (candidateAuthors.isEmpty()) return false
    return localAuthors.any { local ->
      candidateAuthors.any { candidateAuthor ->
        local == candidateAuthor || authorSurnameInitialMatch(local, candidateAuthor)
      }
    }
  }

  private fun authorSurnameInitialMatch(first: String, second: String): Boolean {
    val tokensA = first.split(' ').filter { it.isNotBlank() }
    val tokensB = second.split(' ').filter { it.isNotBlank() }
    if (tokensA.isEmpty() || tokensB.isEmpty()) return false
    if (tokensA.last() != tokensB.last()) return false
    // "Rowling, J. K." normalizes surname-first; accept when the token
    // sets match after expanding single-letter initials.
    val setA = tokensA.toSet()
    val setB = tokensB.toSet()
    if (setA == setB) return true
    return tokensA.dropLast(1).zip(tokensB.dropLast(1)).all { (x, y) ->
      x == y || x.length == 1 && y.startsWith(x) || y.length == 1 && x.startsWith(y)
    } && tokensA.size == tokensB.size
  }

  const val FIELD_SUBTITLE = "subtitle"
  const val FIELD_SYNOPSIS = "activeSynopsis"
  const val FIELD_ISBN13 = "isbn13"
  const val FIELD_PUBLISHER = "publisherOrNote"
  const val FIELD_PUBLICATION_YEAR = "publicationYear"
  const val FIELD_TOTAL_PAGES = "totalPages"
  const val FIELD_SERIES_NAME = "seriesName"
  const val FIELD_TRANSLATOR = "translator"
  const val FIELD_COVER_URL = "coverUrl"

  const val REASON_MISSING_FIELD = "missing_field"
  const val REASON_RICHER_SYNOPSIS = "richer_synopsis"
  const val REASON_COVER_FOUND = "cover_found"
  const val REASON_SERIES_IDENTIFIED = "series_identified"
}
