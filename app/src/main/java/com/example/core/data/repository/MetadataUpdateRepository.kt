package com.example.core.data.repository

import androidx.room.withTransaction
import com.example.core.bibliographic.domain.HybridSearchOrchestrator
import com.example.core.bibliographic.domain.MetadataDiffAnalyzer
import com.example.core.bibliographic.domain.SynopsisSelector
import com.example.core.bibliographic.domain.WorkEditMask
import com.example.core.data.local.db.BookDao
import com.example.core.data.local.db.DipeLibrisDatabase
import com.example.core.data.local.db.EditionDao
import com.example.core.data.local.db.MetadataSuggestionDao
import com.example.core.data.local.db.MetadataSuggestionEntity
import com.example.core.data.local.media.CoverStorageManager
import com.example.core.model.BibliographicMath
import com.example.core.model.MetadataSuggestionScope
import com.example.core.model.MetadataSuggestionStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class LibraryUpdateCheckSummary(
  val booksChecked: Int,
  val newSuggestionsCount: Int,
)

interface MetadataUpdateRepository {
  fun observePendingSuggestionsCount(): Flow<Int>

  suspend fun checkUpdatesForWork(workId: Long, preferredLanguage: String? = null): Int

  suspend fun checkMissingSynopsisForWork(workId: Long, preferredLanguage: String? = null): Int

  suspend fun checkUpdatesForLibrary(preferredLanguage: String? = null): LibraryUpdateCheckSummary

  suspend fun acceptSuggestion(suggestionId: Long)

  suspend fun rejectSuggestion(suggestionId: Long)
}

class DefaultMetadataUpdateRepository(
  private val libraryRepository: LibraryRepository,
  private val orchestrator: HybridSearchOrchestrator,
  private val suggestionDao: MetadataSuggestionDao,
  private val bookDao: BookDao,
  private val editionDao: EditionDao,
  private val coverStorageManager: CoverStorageManager,
  private val database: DipeLibrisDatabase,
) : MetadataUpdateRepository {

  private val missingSynopsisLock = Any()
  private val missingSynopsisInFlight = mutableSetOf<Long>()
  private val missingSynopsisAttempted = mutableSetOf<Long>()
  private val checkLocks = mutableMapOf<Long, Mutex>()
  private val checkLocksGuard = Any()

  private fun checkLockFor(workId: Long): Mutex =
    synchronized(checkLocksGuard) { checkLocks.getOrPut(workId) { Mutex() } }

  override fun observePendingSuggestionsCount(): Flow<Int> =
    suggestionDao.observeTotalPendingCount()

  override suspend fun checkUpdatesForWork(
    workId: Long,
    preferredLanguage: String?,
  ): Int =
    checkLockFor(workId).withLock {
      checkUpdatesForWorkLocked(workId, preferredLanguage)
    }

  private suspend fun checkUpdatesForWorkLocked(
    workId: Long,
    preferredLanguage: String?,
  ): Int {
    val detail = libraryRepository.observeBookDetail(workId).first() ?: return 0
    val isbns =
      detail.editions.flatMap { ed ->
        listOfNotNull(ed.edition.isbn13, ed.edition.isbn10, ed.edition.isbn)
      }.distinct()

    val candidates =
      orchestrator.fetchCandidatesForBookUpdate(
        title = detail.work.title,
        author = detail.work.author,
        isbns = isbns,
        preferredLanguage = preferredLanguage,
      )
    if (candidates.isEmpty()) return 0

    // Re-read after the fetch: a field the user filled manually while the
    // network was in flight must not receive a suggestion generated
    // against the pre-fetch snapshot. Existing suggestions are re-read
    // and inserted in one transaction; accept revalidates regardless.
    val fresh = libraryRepository.observeBookDetail(workId).first() ?: return 0
    return database.withTransaction {
      val existing = suggestionDao.getAllForWork(workId)
      val discovered =
        MetadataDiffAnalyzer.analyze(
          book = fresh,
          candidates = candidates,
          existingSuggestions = existing,
          preferredLanguage = preferredLanguage,
        )
      if (discovered.isNotEmpty()) {
        suggestionDao.insertSuggestions(discovered)
      }
      discovered.size
    }
  }

  override suspend fun checkMissingSynopsisForWork(
    workId: Long,
    preferredLanguage: String?,
  ): Int {
    synchronized(missingSynopsisLock) {
      if (workId in missingSynopsisInFlight || workId in missingSynopsisAttempted) return 0
      missingSynopsisInFlight.add(workId)
    }
    try {
      val detail = libraryRepository.observeBookDetail(workId).first() ?: return 0
      if (!canSearchMissingSynopsis(detail.work.activeSynopsis, detail.work.isSynopsisCustomized, detail.work.userEditedMask)) {
        return 0
      }
      val existing = suggestionDao.getAllForWork(workId)
      if (existing.any {
          it.fieldName == MetadataDiffAnalyzer.FIELD_SYNOPSIS &&
            it.status == MetadataSuggestionStatus.PENDING
        }
      ) {
        return 0
      }
      val isbns =
        detail.editions.flatMap { ed ->
          listOfNotNull(ed.edition.isbn13, ed.edition.isbn10, ed.edition.isbn)
        }.distinct()
      val candidates =
        orchestrator.fetchCandidatesForBookUpdate(
          title = detail.work.title,
          author = detail.work.author,
          isbns = isbns,
          preferredLanguage = preferredLanguage,
        )
      val primaryEdition =
        detail.editions.firstOrNull { it.edition.isPrimary }?.edition
          ?: detail.editions.firstOrNull()?.edition
      // Same strong-match gate as the analyzer: a synopsis from
      // another work or edition must never become a pending
      // suggestion just because this book has none yet.
      val strongCandidates =
        candidates.filter { candidate ->
          MetadataDiffAnalyzer.strongCandidateForWork(detail, candidate)
        }
      val best =
        SynopsisSelector.rankAndDeduplicate(
          candidates = strongCandidates.flatMap { it.synopsisCandidates },
          preferredLanguage = preferredLanguage,
          editionLanguage = primaryEdition?.language,
        ).firstOrNull() ?: return 0
      if (existing.any {
          it.fieldName == MetadataDiffAnalyzer.FIELD_SYNOPSIS &&
            it.suggestedValue == best.text &&
            (it.status == MetadataSuggestionStatus.PENDING ||
              it.status == MetadataSuggestionStatus.REJECTED)
        }
      ) {
        return 0
      }
      val latest = libraryRepository.observeBookDetail(workId).first() ?: return 0
      if (!canSearchMissingSynopsis(latest.work.activeSynopsis, latest.work.isSynopsisCustomized, latest.work.userEditedMask)) {
        return 0
      }
      suggestionDao.insertSuggestions(
        listOf(
          MetadataSuggestionEntity(
            workId = workId,
            editionId = null,
            scope = MetadataSuggestionScope.WORK,
            fieldName = MetadataDiffAnalyzer.FIELD_SYNOPSIS,
            currentValue = null,
            suggestedValue = best.text,
            sourceName = best.source.displayName,
            reason =
              MetadataDiffAnalyzer.strongReason(MetadataDiffAnalyzer.REASON_MISSING_FIELD),
            confidenceScore = best.score,
            status = MetadataSuggestionStatus.PENDING,
          )
        )
      )
      return 1
    } finally {
      synchronized(missingSynopsisLock) {
        missingSynopsisInFlight.remove(workId)
        missingSynopsisAttempted.add(workId)
      }
    }
  }

  private fun canSearchMissingSynopsis(
    activeSynopsis: String?,
    isSynopsisCustomized: Boolean,
    userEditedMask: Long,
  ): Boolean =
    activeSynopsis.isNullOrBlank() &&
      !isSynopsisCustomized &&
      !WorkEditMask.isLocked(userEditedMask, WorkEditMask.SYNOPSIS)

  override suspend fun checkUpdatesForLibrary(preferredLanguage: String?): LibraryUpdateCheckSummary {
    val allBooks = libraryRepository.observeAllBooks().first()
    var totalNew = 0
    var checked = 0
    for (book in allBooks.take(25)) {
      val added =
        try {
          checkUpdatesForWork(book.work.id, preferredLanguage)
        } catch (e: CancellationException) {
          throw e
        } catch (_: Exception) {
          0
        }
      totalNew += added
      checked++
    }
    return LibraryUpdateCheckSummary(booksChecked = checked, newSuggestionsCount = totalNew)
  }

  override suspend fun acceptSuggestion(suggestionId: Long) {
    val suggestion = suggestionDao.getById(suggestionId) ?: return
    if (suggestion.status != MetadataSuggestionStatus.PENDING) return

    // Legacy pending suggestions (created before strong-match
    // provenance existed) carry no proof that their value came from
    // this work/edition. Revalidate before writing: a fresh strong
    // candidate must provide the exact suggested value. When that
    // cannot be proven — weak match, another edition, offline — the
    // accept is refused and the suggestion stays pending for the
    // user to reject; nothing is written and nothing is silently
    // discarded.
    if (!MetadataDiffAnalyzer.hasStrongProvenance(suggestion.reason)) {
      if (!revalidateLegacySuggestion(suggestion)) return
    }

    val downloadedCoverPath =
      if (suggestion.fieldName == MetadataDiffAnalyzer.FIELD_COVER_URL) {
        coverStorageManager.downloadAndImportCover(suggestion.suggestedValue)
          ?: suggestion.suggestedValue
      } else {
        null
      }

    var applied = false
    database.withTransaction {
      // Claim first, inside the same transaction as the write. A second
      // accept/reject racing this one updates zero rows and does nothing.
      val claimed =
        suggestionDao.updateStatusIfPending(suggestionId, MetadataSuggestionStatus.ACCEPTED)
      if (claimed == 0) return@withTransaction
      // Re-read after claiming so validation uses the row that was claimed,
      // not a snapshot taken before a concurrent change.
      val claimedSuggestion = suggestionDao.getById(suggestionId) ?: return@withTransaction

      suspend fun dismissAsStale() {
        suggestionDao.updateStatus(suggestionId, MetadataSuggestionStatus.REJECTED)
      }

      when (claimedSuggestion.scope) {
        MetadataSuggestionScope.WORK -> {
          val work = bookDao.getWorkById(claimedSuggestion.workId)
          if (work == null) {
            dismissAsStale()
            return@withTransaction
          }
          val currentValue =
            when (claimedSuggestion.fieldName) {
              MetadataDiffAnalyzer.FIELD_SUBTITLE -> work.subtitle
              MetadataDiffAnalyzer.FIELD_SYNOPSIS -> work.activeSynopsis
              else -> {
                dismissAsStale()
                return@withTransaction
              }
            }
          val manuallyLocked =
            when (claimedSuggestion.fieldName) {
              MetadataDiffAnalyzer.FIELD_SUBTITLE ->
                WorkEditMask.isLocked(work.userEditedMask, WorkEditMask.SUBTITLE)
              MetadataDiffAnalyzer.FIELD_SYNOPSIS ->
                work.isSynopsisCustomized ||
                  WorkEditMask.isLocked(work.userEditedMask, WorkEditMask.SYNOPSIS)
              else -> true
            }
          if (manuallyLocked || !sameSuggestionValue(currentValue, claimedSuggestion.currentValue)) {
            dismissAsStale()
            return@withTransaction
          }
          val updated =
            when (claimedSuggestion.fieldName) {
              MetadataDiffAnalyzer.FIELD_SUBTITLE ->
                work.copy(
                  subtitle = claimedSuggestion.suggestedValue,
                  updatedAtEpochMillis = System.currentTimeMillis(),
                )
              MetadataDiffAnalyzer.FIELD_SYNOPSIS ->
                work.copy(
                  activeSynopsis = claimedSuggestion.suggestedValue,
                  synopsisSource = claimedSuggestion.sourceName,
                  updatedAtEpochMillis = System.currentTimeMillis(),
                )
              else -> work
            }
          bookDao.updateWork(updated)
          applied = true
        }

        MetadataSuggestionScope.EDITION -> {
          val editionId = claimedSuggestion.editionId
          val edition = editionId?.let { editionDao.getEditionById(it) }
          if (edition == null || edition.workId != claimedSuggestion.workId) {
            dismissAsStale()
            return@withTransaction
          }
          val currentValue =
            when (claimedSuggestion.fieldName) {
              MetadataDiffAnalyzer.FIELD_ISBN13 -> edition.isbn13 ?: edition.isbn
              MetadataDiffAnalyzer.FIELD_PUBLISHER -> edition.publisherOrNote
              MetadataDiffAnalyzer.FIELD_PUBLICATION_YEAR -> edition.publicationYear?.toString()
              MetadataDiffAnalyzer.FIELD_TOTAL_PAGES -> edition.totalPages?.toString()
              MetadataDiffAnalyzer.FIELD_SERIES_NAME -> edition.seriesName
              MetadataDiffAnalyzer.FIELD_TRANSLATOR -> edition.translator
              MetadataDiffAnalyzer.FIELD_COVER_URL -> edition.coverUri
              else -> {
                dismissAsStale()
                return@withTransaction
              }
            }
          val manuallyLocked =
            claimedSuggestion.fieldName == MetadataDiffAnalyzer.FIELD_COVER_URL &&
              edition.isCoverCustomized
          val invalidValue =
            claimedSuggestion.suggestedValue.isBlank() ||
              when (claimedSuggestion.fieldName) {
                MetadataDiffAnalyzer.FIELD_PUBLICATION_YEAR,
                MetadataDiffAnalyzer.FIELD_TOTAL_PAGES ->
                  (claimedSuggestion.suggestedValue.toIntOrNull() ?: 0) <= 0
                MetadataDiffAnalyzer.FIELD_ISBN13 ->
                  BibliographicMath.parseIsbn(claimedSuggestion.suggestedValue) == null
                else -> false
              }
          if (
            manuallyLocked ||
              invalidValue ||
              !sameSuggestionValue(currentValue, claimedSuggestion.currentValue)
          ) {
            dismissAsStale()
            return@withTransaction
          }
          val updated =
            when (claimedSuggestion.fieldName) {
              MetadataDiffAnalyzer.FIELD_ISBN13 -> {
                val parsed = BibliographicMath.parseIsbn(claimedSuggestion.suggestedValue)
                edition.copy(
                  isbn = parsed?.isbn13 ?: claimedSuggestion.suggestedValue,
                  isbn13 = parsed?.isbn13 ?: claimedSuggestion.suggestedValue,
                  isbn10 = edition.isbn10 ?: parsed?.isbn10,
                )
              }
              MetadataDiffAnalyzer.FIELD_PUBLISHER ->
                edition.copy(publisherOrNote = claimedSuggestion.suggestedValue)
              MetadataDiffAnalyzer.FIELD_PUBLICATION_YEAR ->
                edition.copy(publicationYear = claimedSuggestion.suggestedValue.toIntOrNull())
              MetadataDiffAnalyzer.FIELD_TOTAL_PAGES ->
                edition.copy(totalPages = claimedSuggestion.suggestedValue.toIntOrNull())
              MetadataDiffAnalyzer.FIELD_SERIES_NAME -> {
                val parts = claimedSuggestion.suggestedValue.split("#")
                val seriesName = parts.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
                val seriesVol = parts.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
                edition.copy(seriesName = seriesName, seriesVolume = seriesVol ?: edition.seriesVolume)
              }
              MetadataDiffAnalyzer.FIELD_TRANSLATOR ->
                edition.copy(translator = claimedSuggestion.suggestedValue)
              MetadataDiffAnalyzer.FIELD_COVER_URL ->
                edition.copy(
                  coverUri = downloadedCoverPath ?: claimedSuggestion.suggestedValue,
                  coverSource = claimedSuggestion.sourceName,
                )
              else -> edition
            }
          editionDao.updateEdition(updated)
          applied = true
        }
      }
      if (applied) {
        libraryRepository.syncWorkFtsIndex(suggestion.workId)
      }
    }
    if (!applied && downloadedCoverPath != null && downloadedCoverPath != suggestion.suggestedValue) {
      // The suggestion went stale after the cover download: do not leak
      // the imported file.
      coverStorageManager.deleteCoverIfManaged(downloadedCoverPath)
    }
  }

  private suspend fun revalidateLegacySuggestion(
    suggestion: MetadataSuggestionEntity
  ): Boolean {
    val detail = libraryRepository.observeBookDetail(suggestion.workId).first() ?: return false
    val isbns =
      detail.editions.flatMap { ed ->
        listOfNotNull(ed.edition.isbn13, ed.edition.isbn10, ed.edition.isbn)
      }.distinct()
    val candidates =
      try {
        orchestrator.fetchCandidatesForBookUpdate(
          title = detail.work.title,
          author = detail.work.author,
          isbns = isbns,
          preferredLanguage = null,
        )
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        emptyList()
      }
    if (candidates.isEmpty()) return false
    val targetEdition =
      suggestion.editionId?.let { editionId ->
        detail.editions.firstOrNull { it.edition.id == editionId }?.edition
      }
    if (suggestion.scope == MetadataSuggestionScope.EDITION && targetEdition == null) {
      return false
    }
    return candidates.any { candidate ->
      val strong =
        when (suggestion.scope) {
          MetadataSuggestionScope.WORK ->
            MetadataDiffAnalyzer.strongCandidateForWork(detail, candidate)
          MetadataSuggestionScope.EDITION ->
            targetEdition != null &&
              MetadataDiffAnalyzer.strongCandidateForEdition(
                detail.work,
                targetEdition,
                candidate,
              )
        }
      strong &&
        MetadataDiffAnalyzer.candidateProvidesSuggestedValue(
          candidate,
          suggestion.fieldName,
          suggestion.suggestedValue,
        )
    }
  }

  override suspend fun rejectSuggestion(suggestionId: Long) {
    // Only a pending suggestion can be rejected; an accepted one stays accepted.
    suggestionDao.updateStatusIfPending(suggestionId, MetadataSuggestionStatus.REJECTED)
  }

  private fun sameSuggestionValue(current: String?, recorded: String?): Boolean {
    val cleanCurrent = current?.trim()?.takeIf { it.isNotEmpty() }
    val cleanRecorded = recorded?.trim()?.takeIf { it.isNotEmpty() }
    if (cleanCurrent == null || cleanRecorded == null) return cleanCurrent == cleanRecorded
    return BibliographicMath.normalizeText(cleanCurrent) ==
      BibliographicMath.normalizeText(cleanRecorded)
  }

}
