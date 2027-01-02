package com.example.core.data.repository

import android.net.Uri
import androidx.room.withTransaction
import com.example.core.bibliographic.domain.DuplicateDetector
import com.example.core.bibliographic.domain.GenreSuggester
import com.example.core.bibliographic.domain.WorkEditMask
import com.example.core.data.local.db.BookCopyEntity
import com.example.core.data.local.db.BookDao
import com.example.core.data.local.db.ContributionLinkEntity
import com.example.core.data.local.db.ContributorDao
import com.example.core.data.local.db.ContributorEntity
import com.example.core.data.local.db.ContributorLinkWithNameRow
import com.example.core.data.local.db.CopyDao
import com.example.core.data.local.db.DefaultGenres
import com.example.core.data.local.db.DipeLibrisDatabase
import com.example.core.data.local.db.EditionDao
import com.example.core.data.local.db.EditionEntity
import com.example.core.data.local.db.GenreDao
import com.example.core.data.local.db.GenreEntity
import com.example.core.data.local.db.LibraryBookSummaryRow
import com.example.core.data.local.db.LibraryFtsEntity
import com.example.core.data.local.db.MetadataSuggestionDao
import com.example.core.data.local.db.MetadataSuggestionEntity
import com.example.core.data.local.db.ReadingJourneyDao
import com.example.core.data.local.db.ReadingProgressLogEntity
import com.example.core.data.local.db.ReadingSessionEntity
import com.example.core.data.local.db.ShelfDao
import com.example.core.data.local.db.WorkEntity
import com.example.core.data.local.media.CoverStorageManager
import com.example.core.model.BibliographicMath
import com.example.core.model.BookCopy
import com.example.core.model.BookDetailAggregate
import com.example.core.model.BookReviewSubmission
import com.example.core.model.CandidateContributor
import com.example.core.model.CatalogBook
import com.example.core.model.ContributorRole
import com.example.core.model.CopyMediaType
import com.example.core.model.DuplicateAssessment
import com.example.core.model.Edition
import com.example.core.model.EditionFormat
import com.example.core.model.EditionWithBookCopies
import com.example.core.model.Genre
import com.example.core.model.MetadataSuggestion
import com.example.core.model.ReadingJourneySummary
import com.example.core.model.ReadingProgressLog
import com.example.core.model.ReadingProgressMath
import com.example.core.model.ReadingSession
import com.example.core.model.ReadingStatus
import com.example.core.model.Shelf
import com.example.core.model.Work
import com.example.core.model.WorkContributor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

interface LibraryRepository {
  fun observeAllBooks(): Flow<List<CatalogBook>>

  fun observeCurrentlyReading(): Flow<List<CatalogBook>>

  fun observeFavoriteBooks(): Flow<List<CatalogBook>>

  fun observeBook(workId: Long): Flow<CatalogBook?>

  fun observeBookDetail(workId: Long): Flow<BookDetailAggregate?>

  fun observeShelves(): Flow<List<Shelf>>

  fun observeGenres(): Flow<List<Genre>> = flowOf(emptyList())

  suspend fun createCustomGenre(name: String): Genre =
    throw UnsupportedOperationException("GenreDao not configured")

  suspend fun searchLocalLibrary(query: String): List<CatalogBook> = emptyList()

  suspend fun assessDuplicates(
    isbn13: String?,
    isbn10: String?,
    externalWorkKey: String?,
    title: String,
    author: String,
    alternateTitle: String? = null,
  ): DuplicateAssessment = DuplicateAssessment.NoMatch

  suspend fun saveBookFromReview(submission: BookReviewSubmission): Long =
    throw UnsupportedOperationException("Full review save not configured")

  suspend fun addEditionFromReview(workId: Long, submission: BookReviewSubmission): Long =
    throw UnsupportedOperationException("Full edition save not configured")

  suspend fun addCopyFromReview(editionId: Long, submission: BookReviewSubmission): Long =
    throw UnsupportedOperationException("Full copy save not configured")

  suspend fun addBook(
    title: String,
    author: String,
    totalPages: Int?,
    publicationYear: Int?,
    editionNote: String?,
    status: ReadingStatus,
    isbn: String? = null,
    coverUri: String? = null,
    language: String? = null,
    format: EditionFormat? = null,
    translator: String? = null,
    copyMediaType: CopyMediaType = CopyMediaType.PHYSICAL,
    copyLabel: String? = null,
    copyLocation: String? = null,
  ): Long

  suspend fun updateWorkMetadata(workId: Long, title: String, author: String)

  suspend fun updateWorkMetadataWithOriginalTitle(
    workId: Long,
    title: String,
    author: String,
    originalTitle: String?,
  ) {
    updateWorkMetadata(workId, title, author)
  }

  suspend fun updateWorkDetails(
    work: Work,
    contributors: List<WorkContributor> = emptyList(),
    editedMaskDelta: Long = 0L,
  ) {
    updateWorkMetadata(work.id, work.title, work.author)
  }

  suspend fun updateReadingStatus(workId: Long, status: ReadingStatus)

  suspend fun toggleFavorite(workId: Long, currentFavorite: Boolean)

  suspend fun deleteBook(workId: Long)

  suspend fun addEdition(
    workId: Long,
    publisherOrNote: String?,
    publicationYear: Int?,
    totalPages: Int?,
    isbn: String?,
    coverUri: String?,
    language: String?,
    format: EditionFormat?,
    translator: String?,
    setAsPrimary: Boolean = false,
    alsoCreateCopy: Boolean = true,
    copyMediaType: CopyMediaType = CopyMediaType.PHYSICAL,
    copyLabel: String? = null,
  ): Long

  suspend fun updateEdition(edition: Edition)

  suspend fun setPrimaryEdition(workId: Long, editionId: Long)

  suspend fun deleteEdition(workId: Long, editionId: Long): Boolean

  suspend fun addCopy(
    editionId: Long,
    mediaType: CopyMediaType,
    label: String?,
    physicalFormat: String?,
    locationOrPlatform: String?,
    personalNote: String?,
    setAsActiveReadingCopy: Boolean = false,
  ): Long

  suspend fun updateCopy(copy: BookCopy)

  suspend fun deleteCopy(copyId: Long)

  suspend fun syncWorkFtsIndex(workId: Long) {}
}

class RoomLibraryRepository(
  private val bookDao: BookDao,
  private val shelfDao: ShelfDao,
  private val editionDao: EditionDao? = null,
  private val copyDao: CopyDao? = null,
  private val readingJourneyDao: ReadingJourneyDao? = null,
  private val database: DipeLibrisDatabase? = null,
  private val coverStorageManager: CoverStorageManager? = null,
  private val genreDao: GenreDao? = null,
  private val contributorDao: ContributorDao? = null,
  private val metadataSuggestionDao: MetadataSuggestionDao? = null,
  private val contributorEnrichmentRepository: ContributorEnrichmentRepository? = null,
  private val backgroundScope: CoroutineScope =
    CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : LibraryRepository {

  private val json = com.example.core.bibliographic.network.BibliographicHttpClients.json

  private suspend fun <T> runInTransaction(block: suspend () -> T): T =
    if (database != null) database.withTransaction { block() } else block()

  /**
   * Pulling a book (title, cover, synopsis) also pulls its contributors'
   * information: after the save transaction commits, every contributor
   * linked to the work is enriched in the background. Identity is only
   * ever confirmed by the OLID/QID that arrived with the book source —
   * enrichIfNeeded itself refuses UNRESOLVED/CONFLICT rows and never
   * looks anyone up by name, so a contributor without an identifier
   * simply stays pending identification. Freshness and the materialization
   * guard (5B.2/5B.3) prevent duplicate work, canonical ids are
   * deduplicated here, and any failure is swallowed: enrichment never
   * blocks or undoes saving the book.
   */
  private fun enrichContributorsInBackground(workId: Long) {
    val enrichment = contributorEnrichmentRepository ?: return
    val cDao = contributorDao ?: return
    backgroundScope.launch {
      try {
        val contributorIds =
          cDao.getContributorsForWork(workId)
            .map { it.canonicalContributorId ?: it.contributorId }
            .distinct()
        contributorIds.forEach { contributorId ->
          try {
            enrichment.enrichIfNeeded(contributorId)
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            // One contributor failing never stops the others or the save.
          }
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        // Background enrichment is best-effort only.
      }
    }
  }

  private suspend fun ensureDefaultGenresSeeded() {
    val gDao = genreDao ?: return
    if (gDao.getAllGenres().isEmpty()) {
      val now = System.currentTimeMillis()
      DefaultGenres.seeds.forEach { seed ->
        gDao.insertGenre(
          GenreEntity(
            slug = seed.slug,
            namePt = seed.namePt,
            nameEn = seed.nameEn,
            isCustom = false,
            createdAtEpochMillis = now,
          )
        )
      }
    }
  }

  override fun observeAllBooks(): Flow<List<CatalogBook>> =
    bookDao
      .observeAllCatalogBookSummaries()
      .distinctUntilChanged()
      .map { list -> list.map { it.toDomain() } }
      .flowOn(Dispatchers.Default)

  override fun observeCurrentlyReading(): Flow<List<CatalogBook>> =
    bookDao
      .observeBookSummariesByStatus(ReadingStatus.READING)
      .distinctUntilChanged()
      .map { list -> list.map { it.toDomain() } }
      .flowOn(Dispatchers.Default)

  override fun observeFavoriteBooks(): Flow<List<CatalogBook>> =
    bookDao
      .observeFavoriteBookSummaries()
      .distinctUntilChanged()
      .map { list -> list.map { it.toDomain() } }
      .flowOn(Dispatchers.Default)

  override fun observeBook(workId: Long): Flow<CatalogBook?> =
    bookDao
      .observeCatalogBookSummary(workId)
      .distinctUntilChanged()
      .map { it?.toDomain() }
      .flowOn(Dispatchers.Default)

  override fun observeBookDetail(workId: Long): Flow<BookDetailAggregate?> {
    val edDao = editionDao
    val cDao = copyDao
    val jDao = readingJourneyDao
    if (edDao == null || cDao == null || jDao == null) {
      return observeBook(workId).map { summary ->
        summary?.let {
          BookDetailAggregate(
            work = it.work,
            editions =
              listOfNotNull(
                it.primaryEdition?.let { ed ->
                  EditionWithBookCopies(
                    edition = ed,
                    copies = listOfNotNull(it.primaryCopy),
                  )
                }
              ),
            activeJourney = null,
            journeys = emptyList(),
          )
        }
      }
    }

    val contributorsFlow: Flow<List<ContributorLinkWithNameRow>> =
      contributorDao?.observeContributorsForWork(workId) ?: flowOf(emptyList())
    val genresFlow: Flow<List<GenreEntity>> =
      genreDao?.observeAllGenres() ?: flowOf(emptyList())
    val suggestionsFlow: Flow<List<MetadataSuggestionEntity>> =
      metadataSuggestionDao?.observePendingForWork(workId) ?: flowOf(emptyList())

    val coreFlow =
      combine(
        bookDao.observeWork(workId),
        edDao.observeEditionsForWork(workId),
        cDao.observeCopiesForWork(workId),
        jDao.observeSessionsForWork(workId),
        jDao.observeProgressLogsForWork(workId),
      ) { workEntity, editionEntities, copyEntities, sessionEntities, logEntities ->
        CoreDetailTuple(workEntity, editionEntities, copyEntities, sessionEntities, logEntities)
      }

    return combine(
        coreFlow,
        contributorsFlow,
        genresFlow,
        suggestionsFlow,
      ) { core, contributorRows, genreEntities, suggestionRows ->
        val workEntity = core.workEntity ?: return@combine null
        val genre =
          workEntity.primaryGenreId?.let { gid ->
            genreEntities.firstOrNull { it.id == gid }?.toDomain()
          }

        val copiesByEditionId = core.copyEntities.groupBy { it.editionId }
        val editionDomainList = core.editionEntities.map { it.toDomain() }
        val editionById = editionDomainList.associateBy { it.id }
        val copyDomainList = core.copyEntities.map { it.toDomain() }
        val copyById = copyDomainList.associateBy { it.id }
        val logsBySessionId = core.logEntities.groupBy { it.sessionId }

        val workLevelContributors =
          contributorRows
            .filter { it.editionId == null }
            .map { it.toDomain() }
        val editionContribMap =
          contributorRows
            .filter { it.editionId != null }
            .groupBy { it.editionId!! }

        val editionsWithCopies =
          editionDomainList.map { edition ->
            EditionWithBookCopies(
              edition = edition,
              copies = copiesByEditionId[edition.id].orEmpty().map { it.toDomain() },
              contributors = editionContribMap[edition.id].orEmpty().map { it.toDomain() },
            )
          }

        val journeys =
          core.sessionEntities.map { sessionEntity ->
            val copy = sessionEntity.copyId?.let { copyById[it] }
            val edition = copy?.let { editionById[it.editionId] }
            val logs = logsBySessionId[sessionEntity.id].orEmpty().map { it.toDomain() }
            ReadingJourneySummary(
              session = sessionEntity.toDomain(),
              copy = copy,
              edition = edition,
              logs = logs,
            )
          }

        val activeJourney = journeys.firstOrNull { it.session.isActive }

        BookDetailAggregate(
          work = workEntity.toDomain(primaryGenre = genre),
          editions = editionsWithCopies,
          activeJourney = activeJourney,
          journeys = journeys,
          contributors = contributorRows.map { it.toDomain() },
          pendingSuggestions = suggestionRows.map { it.toDomain() },
        )
      }
      .distinctUntilChanged()
      .flowOn(Dispatchers.Default)
  }

  private data class CoreDetailTuple(
    val workEntity: WorkEntity?,
    val editionEntities: List<EditionEntity>,
    val copyEntities: List<BookCopyEntity>,
    val sessionEntities: List<ReadingSessionEntity>,
    val logEntities: List<ReadingProgressLogEntity>,
  )

  override fun observeShelves(): Flow<List<Shelf>> =
    shelfDao
      .observeAllShelves()
      .distinctUntilChanged()
      .map { list ->
        list.map { entity ->
          Shelf(
            id = entity.id,
            name = entity.name,
            description = entity.description,
            type = entity.type,
            isFeatured = entity.isFeatured,
          )
        }
      }
      .flowOn(Dispatchers.Default)

  override fun observeGenres(): Flow<List<Genre>> {
    val gDao = genreDao ?: return flowOf(emptyList())
    return gDao
      .observeAllGenres()
      .onStart { ensureDefaultGenresSeeded() }
      .distinctUntilChanged()
      .map { list -> list.map { it.toDomain() } }
      .flowOn(Dispatchers.Default)
  }

  override suspend fun createCustomGenre(name: String): Genre {
    val gDao = genreDao ?: error("GenreDao required")
    val trimmed = name.trim()
    require(trimmed.isNotEmpty()) { "Genre name cannot be blank" }
    ensureDefaultGenresSeeded()
    val slugBase =
      BibliographicMath.normalizeText(trimmed)
        .replace(' ', '-')
        .ifEmpty { "custom-${System.currentTimeMillis()}" }
    val existing = gDao.getGenreBySlug(slugBase)
    if (existing != null) return existing.toDomain()

    val slug = "custom-$slugBase"
    gDao.getGenreBySlug(slug)?.let { return it.toDomain() }

    val entity =
      GenreEntity(
        slug = slug,
        namePt = trimmed,
        nameEn = trimmed,
        isCustom = true,
        createdAtEpochMillis = System.currentTimeMillis(),
      )
    val id = gDao.insertGenre(entity)
    return if (id > 0L) entity.copy(id = id).toDomain()
    else gDao.getGenreBySlug(slug)?.toDomain() ?: entity.toDomain()
  }

  override suspend fun searchLocalLibrary(query: String): List<CatalogBook> =
    withContext(Dispatchers.Default) {
      val trimmed = query.trim()
      if (trimmed.isEmpty()) return@withContext emptyList()

      val cleanedIsbnQuery = BibliographicMath.cleanIsbn(trimmed)
      val isbnWorkIds =
        if (cleanedIsbnQuery.length >= 6 && editionDao != null) {
          withContext(Dispatchers.IO) {
            val parsed = BibliographicMath.parseIsbn(cleanedIsbnQuery)
            editionDao.findEditionsByIsbn(parsed?.isbn13, parsed?.isbn10, cleanedIsbnQuery).map { it.workId }.distinct()
          }
        } else {
          emptyList()
        }

      // Exact/clean ISBN match already identifies the exact target work(s) without scanning the whole catalog
      if (cleanedIsbnQuery.length >= 10 && BibliographicMath.looksLikeIsbnQuery(trimmed) && isbnWorkIds.isNotEmpty()) {
        val isbnBooks =
          withContext(Dispatchers.IO) {
            bookDao.getCatalogBookSummariesByIds(isbnWorkIds).map { it.toDomain() }
          }
        if (isbnBooks.isNotEmpty()) return@withContext isbnBooks
      }

      val ftsWorkIds =
        runCatching {
          val tokens =
            BibliographicMath.normalizeText(trimmed)
              .split(' ')
              .filter { it.length >= 2 }
          if (tokens.isEmpty()) emptyList()
          else {
            val matchQuery = tokens.joinToString(" ") { "$it*" }
            withContext(Dispatchers.IO) { bookDao.searchWorkIdsFts(matchQuery) }
          }
        }.getOrDefault(emptyList())

      val allSummaries =
        withContext(Dispatchers.IO) {
          bookDao.getAllCatalogBookSummariesSnapshot().map { it.toDomain() }
        }
      val normalizedQuery = BibliographicMath.normalizeText(trimmed)

      val ftsSet = ftsWorkIds.toSet()
      val ftsResults = allSummaries.filter { it.work.id in ftsSet }

      val isbnSet = isbnWorkIds.toSet()
      val isbnResults =
        if (isbnSet.isNotEmpty()) allSummaries.filter { it.work.id in isbnSet } else emptyList()

      val fallbackResults =
        if (normalizedQuery.isNotEmpty()) {
          allSummaries.filter { book ->
            val haystack =
              BibliographicMath.normalizeText(
                listOfNotNull(
                  book.title,
                  book.work.subtitle,
                  book.work.originalTitle,
                  book.author,
                  book.primaryEdition?.publisherOrNote,
                  book.primaryEdition?.translator,
                  book.primaryEdition?.seriesName,
                  book.primaryEdition?.isbn13,
                  book.primaryEdition?.isbn10,
                  book.primaryEdition?.isbn,
                  book.primaryGenre?.namePt,
                  book.primaryGenre?.nameEn,
                ).joinToString(" ")
              )
            normalizedQuery in haystack
          }
        } else {
          emptyList()
        }

      (isbnResults + ftsResults + fallbackResults).distinctBy { it.work.id }
    }

  override suspend fun assessDuplicates(
    isbn13: String?,
    isbn10: String?,
    externalWorkKey: String?,
    title: String,
    author: String,
    alternateTitle: String?,
  ): DuplicateAssessment =
    withContext(Dispatchers.Default) {
      val parsed = BibliographicMath.parseIsbn(isbn13 ?: isbn10)
      val effective13 = parsed?.isbn13 ?: isbn13
      val effective10 = parsed?.isbn10 ?: isbn10
      val edDao = editionDao
      val matchedEditions =
        if (edDao != null && (effective13 != null || effective10 != null)) {
          withContext(Dispatchers.IO) {
            edDao.findEditionsByIsbn(effective13, effective10, effective13 ?: effective10)
          }
        } else {
          emptyList()
        }
      val copyCounts =
        if (edDao != null && matchedEditions.isNotEmpty()) {
          withContext(Dispatchers.IO) {
            matchedEditions.associate { it.id to edDao.countCopiesForEdition(it.id) }
          }
        } else {
          emptyMap()
        }
      val localBooks =
        withContext(Dispatchers.IO) {
          if (matchedEditions.isNotEmpty()) {
            val targetIds = matchedEditions.map { it.workId }.distinct()
            bookDao.getCatalogBookSummariesByIds(targetIds).map { it.toDomain() }
          } else {
            bookDao.getAllCatalogBookSummariesSnapshot().map { it.toDomain() }
          }
        }
      DuplicateDetector.assessRaw(
        isbn13 = effective13,
        isbn10 = effective10,
        externalWorkKey = externalWorkKey,
        title = title,
        author = author,
        localCatalog = localBooks,
        matchedIsbnEditions = matchedEditions,
        copyCountsByEditionId = copyCounts,
        alternateTitle = alternateTitle,
      )
    }

  override suspend fun saveBookFromReview(submission: BookReviewSubmission): Long {
    ensureDefaultGenresSeeded()
    val resolvedCoverUri = resolveCoverUri(submission.selectedLocalCoverUri, submission.selectedRemoteCoverUrl, submission.fallbackRemoteCoverUrls)
    val parsedIsbn = BibliographicMath.parseIsbn(submission.isbn13 ?: submission.isbn10)
    val isbn13 = parsedIsbn?.isbn13 ?: submission.isbn13?.trim()?.takeIf { it.isNotEmpty() }
    val isbn10 = parsedIsbn?.isbn10 ?: submission.isbn10?.trim()?.takeIf { it.isNotEmpty() }
    val primaryAuthorSummary = formatPrimaryAuthors(submission.contributors)
    val translatorSummary = formatTranslators(submission.contributors)
    val resolvedGenreId =
      submission.primaryGenreId
        ?: genreDao?.let { dao ->
          val allGenres = dao.getAllGenres().map { it.toDomain() }
          GenreSuggester.matchGenre(submission.categories, allGenres, submission.title)?.id
        }
    val now = System.currentTimeMillis()
    val categoriesJson =
      submission.categories.takeIf { it.isNotEmpty() }?.let { json.encodeToString(it) }

    val workId =
      runInTransaction {
        val insertedWorkId =
          bookDao.insertBookAggregate(
            work =
              WorkEntity(
                title = submission.title.trim(),
                author = primaryAuthorSummary,
                subtitle = submission.subtitle?.trim()?.takeIf { it.isNotEmpty() },
                originalTitle = submission.originalTitle?.trim()?.takeIf { it.isNotEmpty() },
                primaryGenreId = resolvedGenreId,
                activeSynopsis = submission.activeSynopsis?.trim()?.takeIf { it.isNotEmpty() },
                synopsisLanguage = submission.synopsisLanguage,
                synopsisSource = submission.synopsisSource,
                isSynopsisCustomized = submission.isSynopsisCustomized,
                externalWorkKey = submission.externalWorkKey,
                status = submission.status,
                createdAtEpochMillis = now,
                updatedAtEpochMillis = now,
              ),
            publisherOrNote = submission.publisherOrNote?.trim()?.takeIf { it.isNotEmpty() },
            publicationYear = submission.publicationYear,
            totalPages = submission.totalPages,
            isbn = isbn13 ?: isbn10,
            isbn10 = isbn10,
            isbn13 = isbn13,
            coverUri = resolvedCoverUri,
            coverSource = submission.coverSource,
            isCoverCustomized = submission.isCoverCustomized,
            language = BibliographicMath.normalizeLanguageCode(submission.language) ?: submission.language,
            format = submission.format,
            translator = translatorSummary,
            editionLabel = submission.editionLabel?.trim()?.takeIf { it.isNotEmpty() },
            seriesName = submission.seriesName?.trim()?.takeIf { it.isNotEmpty() },
            seriesVolume = submission.seriesVolume?.trim()?.takeIf { it.isNotEmpty() },
            editionSynopsis = submission.activeSynopsis?.trim()?.takeIf { it.isNotEmpty() },
            editionSynopsisSource = submission.synopsisSource,
            categoriesJson = categoriesJson,
            externalIdsJson = submission.externalIdsJson,
            initialCopyMediaType = submission.copyMediaType,
            initialCopyLabel = submission.copyLabel?.trim()?.takeIf { it.isNotEmpty() },
            initialCopyPhysicalFormat = submission.copyPhysicalFormat?.trim()?.takeIf { it.isNotEmpty() },
            initialCopyLocation = submission.copyLocationOrPlatform?.trim()?.takeIf { it.isNotEmpty() },
            initialCopyCondition = submission.copyCondition,
            initialCopyOrigin = submission.copyOrigin,
            initialCopyAcquisitionMillis = submission.copyAcquisitionEpochMillis,
            initialCopyPriceMinorUnits = submission.copyPriceMinorUnits,
            initialCopyCurrencyCode = submission.copyCurrencyCode?.trim()?.takeIf { it.isNotEmpty() },
            initialCopyCustomCode = submission.copyCustomCode?.trim()?.takeIf { it.isNotEmpty() },
            initialCopyPersonalNote = submission.copyPersonalNote?.trim()?.takeIf { it.isNotEmpty() },
          )

        val primaryEditionId =
          editionDao?.getEditionsForWork(insertedWorkId)?.firstOrNull()?.id
        persistContributors(insertedWorkId, primaryEditionId, submission.contributors)
        syncWorkFtsIndexInternal(insertedWorkId)
        insertedWorkId
      }
    enrichContributorsInBackground(workId)
    return workId
  }

  override suspend fun addEditionFromReview(
    workId: Long,
    submission: BookReviewSubmission,
  ): Long {
    val edDao = editionDao ?: error("EditionDao required")
    val cDao = copyDao ?: error("CopyDao required")
    val resolvedCoverUri = resolveCoverUri(submission.selectedLocalCoverUri, submission.selectedRemoteCoverUrl, submission.fallbackRemoteCoverUrls)
    val parsedIsbn = BibliographicMath.parseIsbn(submission.isbn13 ?: submission.isbn10)
    val isbn13 = parsedIsbn?.isbn13 ?: submission.isbn13?.trim()?.takeIf { it.isNotEmpty() }
    val isbn10 = parsedIsbn?.isbn10 ?: submission.isbn10?.trim()?.takeIf { it.isNotEmpty() }
    val translatorSummary = formatTranslators(submission.contributors)
    val now = System.currentTimeMillis()
    val categoriesJson =
      submission.categories.takeIf { it.isNotEmpty() }?.let { json.encodeToString(it) }

    val newEditionId = runInTransaction {
      val existingCount = edDao.countEditionsForWork(workId)
      val editionId =
        edDao.insertEdition(
          EditionEntity(
            workId = workId,
            publisherOrNote = submission.publisherOrNote?.trim()?.takeIf { it.isNotEmpty() },
            publicationYear = submission.publicationYear,
            totalPages = submission.totalPages,
            isbn = isbn13 ?: isbn10,
            isbn10 = isbn10,
            isbn13 = isbn13,
            coverUri = resolvedCoverUri,
            coverSource = submission.coverSource,
            isCoverCustomized = submission.isCoverCustomized,
            language = BibliographicMath.normalizeLanguageCode(submission.language) ?: submission.language,
            format = submission.format,
            translator = translatorSummary,
            editionLabel = submission.editionLabel?.trim()?.takeIf { it.isNotEmpty() },
            seriesName = submission.seriesName?.trim()?.takeIf { it.isNotEmpty() },
            seriesVolume = submission.seriesVolume?.trim()?.takeIf { it.isNotEmpty() },
            synopsis = submission.activeSynopsis?.trim()?.takeIf { it.isNotEmpty() },
            synopsisSource = submission.synopsisSource,
            categoriesJson = categoriesJson,
            externalIdsJson = submission.externalIdsJson,
            isPrimary = existingCount == 0,
            createdAtEpochMillis = now,
          )
        )
      cDao.insertCopy(
        BookCopyEntity(
          editionId = editionId,
          mediaType = submission.copyMediaType,
          label = submission.copyLabel?.trim()?.takeIf { it.isNotEmpty() },
          physicalFormat = submission.copyPhysicalFormat?.trim()?.takeIf { it.isNotEmpty() },
          locationOrPlatform = submission.copyLocationOrPlatform?.trim()?.takeIf { it.isNotEmpty() },
          acquisitionEpochMillis = submission.copyAcquisitionEpochMillis,
          condition = submission.copyCondition,
          acquisitionOrigin = submission.copyOrigin,
          pricePaidMinorUnits = submission.copyPriceMinorUnits,
          currencyCode = submission.copyCurrencyCode?.trim()?.takeIf { it.isNotEmpty() },
          customCopyCode = submission.copyCustomCode?.trim()?.takeIf { it.isNotEmpty() },
          personalNote = submission.copyPersonalNote?.trim()?.takeIf { it.isNotEmpty() },
          createdAtEpochMillis = now,
        )
      )
      persistEditionContributors(
        workId = workId,
        editionId = editionId,
        contributors = submission.contributors.filter { it.role.isEditionSpecificByDefault },
      )
      // Work-level contributors keep their existing links, but identifiers captured
      // with this edition still land on the contributor rows that already exist.
      mergeExternalIdsIntoExistingContributors(workId, submission.contributors)
      syncWorkFtsIndexInternal(workId)
      editionId
    }
    enrichContributorsInBackground(workId)
    return newEditionId
  }

  override suspend fun addCopyFromReview(
    editionId: Long,
    submission: BookReviewSubmission,
  ): Long {
    val cDao = copyDao ?: error("CopyDao required")
    val edDao = editionDao ?: error("EditionDao required")
    val now = System.currentTimeMillis()
    return runInTransaction {
      val copyId =
        cDao.insertCopy(
          BookCopyEntity(
            editionId = editionId,
            mediaType = submission.copyMediaType,
            label = submission.copyLabel?.trim()?.takeIf { it.isNotEmpty() },
            physicalFormat = submission.copyPhysicalFormat?.trim()?.takeIf { it.isNotEmpty() },
            locationOrPlatform = submission.copyLocationOrPlatform?.trim()?.takeIf { it.isNotEmpty() },
            acquisitionEpochMillis = submission.copyAcquisitionEpochMillis,
            condition = submission.copyCondition,
            acquisitionOrigin = submission.copyOrigin,
            pricePaidMinorUnits = submission.copyPriceMinorUnits,
            currencyCode = submission.copyCurrencyCode?.trim()?.takeIf { it.isNotEmpty() },
            customCopyCode = submission.copyCustomCode?.trim()?.takeIf { it.isNotEmpty() },
            personalNote = submission.copyPersonalNote?.trim()?.takeIf { it.isNotEmpty() },
            createdAtEpochMillis = now,
          )
        )
      edDao.getEditionById(editionId)?.let { ed -> syncWorkFtsIndexInternal(ed.workId) }
      copyId
    }
  }

  override suspend fun addBook(
    title: String,
    author: String,
    totalPages: Int?,
    publicationYear: Int?,
    editionNote: String?,
    status: ReadingStatus,
    isbn: String?,
    coverUri: String?,
    language: String?,
    format: EditionFormat?,
    translator: String?,
    copyMediaType: CopyMediaType,
    copyLabel: String?,
    copyLocation: String?,
  ): Long {
    ensureDefaultGenresSeeded()
    val now = System.currentTimeMillis()
    val parsedIsbn = BibliographicMath.parseIsbn(isbn)
    val normalizedLegacyIsbn = ReadingProgressMath.normalizeIsbn(isbn)
    val workId = runInTransaction {
      val workId =
        bookDao.insertBookAggregate(
          work =
            WorkEntity(
              title = title.trim(),
              author = author.trim(),
              status = status,
              createdAtEpochMillis = now,
              updatedAtEpochMillis = now,
            ),
          publisherOrNote = editionNote?.trim()?.takeIf { it.isNotEmpty() },
          publicationYear = publicationYear,
          totalPages = totalPages,
          isbn = normalizedLegacyIsbn,
          isbn10 = parsedIsbn?.isbn10,
          isbn13 = parsedIsbn?.isbn13,
          coverUri = coverUri?.takeIf { it.isNotBlank() },
          language = language?.trim()?.takeIf { it.isNotEmpty() },
          format = format,
          translator = translator?.trim()?.takeIf { it.isNotEmpty() },
          initialCopyMediaType = copyMediaType,
          initialCopyLabel = copyLabel?.trim()?.takeIf { it.isNotEmpty() },
          initialCopyLocation = copyLocation?.trim()?.takeIf { it.isNotEmpty() },
        )

      val contributors =
        buildList {
          author.split(",", ";").map { it.trim() }.filter { it.isNotEmpty() }.forEachIndexed { idx, name ->
            add(
              CandidateContributor(
                name = name,
                role = if (idx == 0) ContributorRole.AUTHOR else ContributorRole.CO_AUTHOR,
              )
            )
          }
          translator?.split(",", ";")?.map { it.trim() }?.filter { it.isNotEmpty() }?.forEach { name ->
            add(CandidateContributor(name = name, role = ContributorRole.TRANSLATOR))
          }
        }
      val primaryEditionId = editionDao?.getEditionsForWork(workId)?.firstOrNull()?.id
      persistContributors(workId, primaryEditionId, contributors)
      syncWorkFtsIndexInternal(workId)
      workId
    }
    enrichContributorsInBackground(workId)
    return workId
  }

  override suspend fun updateWorkMetadata(workId: Long, title: String, author: String) {
    updateWorkMetadataInternal(workId, title, author, originalTitle = null, updateOriginalTitle = false)
  }

  override suspend fun updateWorkMetadataWithOriginalTitle(
    workId: Long,
    title: String,
    author: String,
    originalTitle: String?,
  ) {
    updateWorkMetadataInternal(
      workId,
      title,
      author,
      originalTitle = originalTitle,
      updateOriginalTitle = true,
    )
  }

  private suspend fun updateWorkMetadataInternal(
    workId: Long,
    title: String,
    author: String,
    originalTitle: String?,
    updateOriginalTitle: Boolean,
  ) {
    require(title.isNotBlank() && author.isNotBlank()) { "Title and author are required" }
    runInTransaction {
      val existing = bookDao.getWorkById(workId)
      if (existing != null) {
        val now = System.currentTimeMillis()
        val nextOriginalTitle =
          if (updateOriginalTitle) originalTitle?.trim()?.takeIf { it.isNotEmpty() }
          else existing.originalTitle
        var mask = existing.userEditedMask or WorkEditMask.TITLE or WorkEditMask.AUTHOR
        if (updateOriginalTitle && nextOriginalTitle != existing.originalTitle) {
          mask = mask or WorkEditMask.ORIGINAL_TITLE
        }
        bookDao.updateWork(
          existing.copy(
            title = title.trim(),
            author = author.trim(),
            originalTitle = nextOriginalTitle,
            userEditedMask = mask,
            updatedAtEpochMillis = now,
          )
        )
        val authors =
          author.split(",", ";").map { it.trim() }.filter { it.isNotEmpty() }
            .distinctBy { BibliographicMath.normalizeText(it) }
            .mapIndexed { idx, n ->
              CandidateContributor(n, if (idx == 0) ContributorRole.AUTHOR else ContributorRole.CO_AUTHOR)
            }
        persistWorkContributorsOnly(workId, authors)
      } else {
        bookDao.updateWorkMetadata(
          workId = workId,
          title = title.trim(),
          author = author.trim(),
          updatedAt = System.currentTimeMillis(),
        )
      }
      syncWorkFtsIndexInternal(workId)
    }
  }

  override suspend fun updateWorkDetails(
    work: Work,
    contributors: List<WorkContributor>,
    editedMaskDelta: Long,
  ) {
    require(work.title.isNotBlank() && work.author.isNotBlank()) {
      "Title and author are required"
    }
    runInTransaction {
      val existing = bookDao.getWorkById(work.id) ?: return@runInTransaction
      val now = System.currentTimeMillis()
      val updatedAuthorString =
        if (contributors.isNotEmpty()) {
          contributors
            .filter { it.role.isPrimaryWorkRole }
            .joinToString(", ") { it.name }
            .ifBlank { work.author.trim() }
        } else {
          work.author.trim()
        }
      bookDao.updateWork(
        existing.copy(
          title = work.title.trim(),
          author = updatedAuthorString,
          subtitle = work.subtitle?.trim()?.takeIf { it.isNotEmpty() },
          originalTitle = work.originalTitle?.trim()?.takeIf { it.isNotEmpty() },
          primaryGenreId = work.primaryGenreId,
          activeSynopsis = work.activeSynopsis?.trim()?.takeIf { it.isNotEmpty() },
          synopsisLanguage = work.synopsisLanguage,
          synopsisSource = work.synopsisSource,
          isSynopsisCustomized = work.isSynopsisCustomized,
          externalWorkKey = work.externalWorkKey,
          userEditedMask = existing.userEditedMask or work.userEditedMask or editedMaskDelta,
          updatedAtEpochMillis = now,
        )
      )
      if (contributorDao != null) {
        val suppliedWorkLevel =
          contributors
            .filter { it.editionId == null }
            .map { CandidateContributor(it.name, it.role) }
        when {
          suppliedWorkLevel.isNotEmpty() ->
            persistWorkContributorsOnly(workId = work.id, contributors = suppliedWorkLevel)
          contributors.isEmpty() -> {
            // No contributor list supplied: derive authors from the author
            // string so the links cannot stay stale behind a rename.
            val derived =
              work.author.split(",", ";").map { it.trim() }.filter { it.isNotEmpty() }
                .distinctBy { BibliographicMath.normalizeText(it) }
                .mapIndexed { idx, name ->
                  CandidateContributor(
                    name,
                    if (idx == 0) ContributorRole.AUTHOR else ContributorRole.CO_AUTHOR,
                  )
                }
            if (derived.isNotEmpty()) {
              persistWorkContributorsOnly(workId = work.id, contributors = derived)
            }
          }
          // Only edition-level contributors supplied: work-level links stay
          // exactly as they are instead of being rebuilt from the string.
          else -> Unit
        }
        // Edition-level contributors replace that edition's links, but only
        // for editions that belong to this work.
        contributors
          .filter { it.editionId != null }
          .groupBy { it.editionId!! }
          .forEach { (editionId, editionContributors) ->
            val edition = editionDao?.getEditionById(editionId)
            if (edition != null && edition.workId == work.id) {
              persistEditionContributors(
                workId = work.id,
                editionId = editionId,
                contributors =
                  editionContributors.map { CandidateContributor(it.name, it.role) },
              )
            }
          }
      }
      syncWorkFtsIndexInternal(work.id)
    }
  }

  override suspend fun updateReadingStatus(workId: Long, status: ReadingStatus) {
    val now = System.currentTimeMillis()
    val jDao = readingJourneyDao
    val cDao = copyDao
    val edDao = editionDao

    runInTransaction {
      val currentWork = bookDao.getWorkById(workId) ?: return@runInTransaction
      if (jDao != null && cDao != null && edDao != null) {
        val activeSession = jDao.getActiveSessionForWork(workId)
        val alreadyThere =
          currentWork.status == status &&
            when (status) {
              ReadingStatus.READING -> activeSession?.status == ReadingStatus.READING
              ReadingStatus.PAUSED -> activeSession?.status == ReadingStatus.PAUSED
              ReadingStatus.FINISHED,
              ReadingStatus.ABANDONED,
              ReadingStatus.UNREAD -> activeSession == null
            }
        if (alreadyThere) return@runInTransaction
        when (status) {
          ReadingStatus.READING -> {
            if (activeSession == null) {
              val defaultCopy = cDao.getDefaultCopyForWork(workId)
              val edition = defaultCopy?.let { edDao.getEditionById(it.editionId) }
              val maxReread = jDao.getMaxRereadNumber(workId)
              val calc =
                ReadingProgressMath.calculateFromPage(
                  page = defaultCopy?.currentPage ?: 0,
                  totalPages = edition?.totalPages,
                )
              jDao.insertSession(
                ReadingSessionEntity(
                  workId = workId,
                  copyId = defaultCopy?.id,
                  status = ReadingStatus.READING,
                  rereadNumber = maxReread + 1,
                  currentPage = calc.currentPage,
                  totalPagesSnapshot = edition?.totalPages,
                  progressPercent = calc.progressPercent,
                  startEpochMillis = now,
                )
              )
            } else if (activeSession.status == ReadingStatus.PAUSED) {
              val pauseDelta =
                activeSession.pausedAtEpochMillis?.let { (now - it).coerceAtLeast(0L) } ?: 0L
              jDao.updateSession(
                activeSession.copy(
                  status = ReadingStatus.READING,
                  pausedAtEpochMillis = null,
                  accumulatedPausedMillis = activeSession.accumulatedPausedMillis + pauseDelta,
                )
              )
            }
          }

          ReadingStatus.PAUSED -> {
            if (activeSession != null && activeSession.status == ReadingStatus.READING) {
              jDao.updateSession(
                activeSession.copy(
                  status = ReadingStatus.PAUSED,
                  pausedAtEpochMillis = now,
                )
              )
            } else if (activeSession == null) {
              val defaultCopy = cDao.getDefaultCopyForWork(workId)
              val edition = defaultCopy?.let { edDao.getEditionById(it.editionId) }
              val maxReread = jDao.getMaxRereadNumber(workId)
              jDao.insertSession(
                ReadingSessionEntity(
                  workId = workId,
                  copyId = defaultCopy?.id,
                  status = ReadingStatus.PAUSED,
                  rereadNumber = maxReread + 1,
                  currentPage = defaultCopy?.currentPage ?: 0,
                  totalPagesSnapshot = edition?.totalPages,
                  progressPercent = 0f,
                  startEpochMillis = now,
                  pausedAtEpochMillis = now,
                )
              )
            }
          }

          ReadingStatus.FINISHED -> {
            if (activeSession != null) {
              val copy = activeSession.copyId?.let { cDao.getCopyById(it) }
              val edition = copy?.let { edDao.getEditionById(it.editionId) }
              val totalPages =
                ReadingProgressMath.effectiveTotalPages(
                  edition?.totalPages,
                  activeSession.totalPagesSnapshot,
                )
              val pauseDelta =
                activeSession.pausedAtEpochMillis?.let { (now - it).coerceAtLeast(0L) } ?: 0L
              val finalPage = totalPages ?: activeSession.currentPage
              jDao.updateSession(
                activeSession.copy(
                  status = ReadingStatus.FINISHED,
                  currentPage = finalPage,
                  totalPagesSnapshot = totalPages,
                  progressPercent = 100f,
                  endEpochMillis = now,
                  pausedAtEpochMillis = null,
                  accumulatedPausedMillis = activeSession.accumulatedPausedMillis + pauseDelta,
                )
              )
              if (copy != null && totalPages != null && edition?.workId == workId) {
                cDao.updateCopyCurrentPage(copy.id, totalPages)
              }
            } else if (jDao.getLatestSessionForWork(workId)?.status != ReadingStatus.FINISHED) {
              // No active journey and the latest journey is not already a
              // finished one: synthesize the finished journey once. The
              // finish -> unread -> finish cycle relabels the work instead
              // of duplicating the same finished reading.
              val defaultCopy = cDao.getDefaultCopyForWork(workId)
              val edition = defaultCopy?.let { edDao.getEditionById(it.editionId) }
              val maxReread = jDao.getMaxRereadNumber(workId)
              jDao.insertSession(
                ReadingSessionEntity(
                  workId = workId,
                  copyId = defaultCopy?.id,
                  status = ReadingStatus.FINISHED,
                  rereadNumber = maxReread + 1,
                  currentPage = edition?.totalPages ?: 0,
                  totalPagesSnapshot = edition?.totalPages,
                  progressPercent = 100f,
                  startEpochMillis = now,
                  endEpochMillis = now,
                )
              )
            }
          }

          ReadingStatus.ABANDONED, ReadingStatus.UNREAD -> {
            if (activeSession != null) {
              val pauseDelta =
                activeSession.pausedAtEpochMillis?.let { (now - it).coerceAtLeast(0L) } ?: 0L
              jDao.updateSession(
                activeSession.copy(
                  status = ReadingStatus.ABANDONED,
                  endEpochMillis = now,
                  pausedAtEpochMillis = null,
                  accumulatedPausedMillis = activeSession.accumulatedPausedMillis + pauseDelta,
                )
              )
            }
          }
        }
      }
      bookDao.updateWorkStatus(workId, status, now)
    }
  }

  override suspend fun toggleFavorite(workId: Long, currentFavorite: Boolean) {
    bookDao.updateWorkFavorite(workId, !currentFavorite, System.currentTimeMillis())
  }

  override suspend fun deleteBook(workId: Long) {
    val covers = editionDao?.getCoverUrisForWork(workId).orEmpty()
    runInTransaction {
      bookDao.deleteFtsByWorkId(workId)
      bookDao.deleteWorkById(workId)
    }
    covers.forEach { coverStorageManager?.deleteCoverIfManaged(it) }
  }

  override suspend fun addEdition(
    workId: Long,
    publisherOrNote: String?,
    publicationYear: Int?,
    totalPages: Int?,
    isbn: String?,
    coverUri: String?,
    language: String?,
    format: EditionFormat?,
    translator: String?,
    setAsPrimary: Boolean,
    alsoCreateCopy: Boolean,
    copyMediaType: CopyMediaType,
    copyLabel: String?,
  ): Long {
    val edDao = editionDao ?: error("EditionDao required")
    val cDao = copyDao ?: error("CopyDao required")
    val now = System.currentTimeMillis()
    val parsedIsbn = BibliographicMath.parseIsbn(isbn)
    return runInTransaction {
      val existingCount = edDao.countEditionsForWork(workId)
      val shouldBePrimary = setAsPrimary || existingCount == 0
      val editionId =
        edDao.insertEdition(
          EditionEntity(
            workId = workId,
            publisherOrNote = publisherOrNote?.trim()?.takeIf { it.isNotEmpty() },
            publicationYear = publicationYear,
            totalPages = totalPages,
            isbn = ReadingProgressMath.normalizeIsbn(isbn),
            isbn10 = parsedIsbn?.isbn10,
            isbn13 = parsedIsbn?.isbn13,
            coverUri = coverUri?.takeIf { it.isNotBlank() },
            language = language?.trim()?.takeIf { it.isNotEmpty() },
            format = format,
            translator = translator?.trim()?.takeIf { it.isNotEmpty() },
            isPrimary = shouldBePrimary,
            createdAtEpochMillis = now,
          )
        )
      if (shouldBePrimary && existingCount > 0) {
        edDao.setPrimaryEdition(workId, editionId)
      }
      if (alsoCreateCopy) {
        cDao.insertCopy(
          BookCopyEntity(
            editionId = editionId,
            mediaType = copyMediaType,
            label = copyLabel?.trim()?.takeIf { it.isNotEmpty() },
            createdAtEpochMillis = now,
          )
        )
      }
      syncWorkFtsIndexInternal(workId)
      editionId
    }
  }

  override suspend fun updateEdition(edition: Edition) {
    val edDao = editionDao ?: error("EditionDao required")
    val existingEdition = edDao.getEditionById(edition.id)
    require(existingEdition != null && existingEdition.workId == edition.workId) {
      "Edition does not belong to this work"
    }
    val previousCover = existingEdition.coverUri
    // The submitted isbn field is authoritative: editing or clearing it
    // must not resurrect the previous isbn10/isbn13. The split fields
    // are only a fallback for programmatic callers that never set isbn.
    val parsedIsbn =
      BibliographicMath.parseIsbn(
        edition.isbn?.takeIf { it.isNotBlank() } ?: edition.isbn13 ?: edition.isbn10
      )
    val categoriesJson =
      edition.categories.takeIf { it.isNotEmpty() }?.let { json.encodeToString(it) }
    runInTransaction {
      edDao.updateEdition(
        EditionEntity(
          id = edition.id,
          workId = edition.workId,
          publisherOrNote = edition.publisherOrNote?.trim()?.takeIf { it.isNotEmpty() },
          publicationYear = edition.publicationYear,
          totalPages = edition.totalPages,
          isbn =
            ReadingProgressMath.normalizeIsbn(
              edition.isbn?.takeIf { it.isNotBlank() } ?: edition.isbn13 ?: edition.isbn10
            ),
          isbn10 = parsedIsbn?.isbn10,
          isbn13 = parsedIsbn?.isbn13,
          coverUri = edition.coverUri?.takeIf { it.isNotBlank() },
          coverSource = edition.coverSource,
          isCoverCustomized = edition.isCoverCustomized,
          language = edition.language?.trim()?.takeIf { it.isNotEmpty() },
          format = edition.format,
          translator = edition.translator?.trim()?.takeIf { it.isNotEmpty() },
          editionLabel = edition.editionLabel?.trim()?.takeIf { it.isNotEmpty() },
          seriesName = edition.seriesName?.trim()?.takeIf { it.isNotEmpty() },
          seriesVolume = edition.seriesVolume?.trim()?.takeIf { it.isNotEmpty() },
          synopsis = edition.synopsis,
          synopsisSource = edition.synopsisSource,
          categoriesJson = categoriesJson,
          externalIdsJson = edition.externalIdsJson,
          // Exactly one primary while editions exist: unmarking the only
          // edition keeps it primary; unmarking one of several promotes
          // another below instead of leaving the work without a primary.
          isPrimary = edition.isPrimary,
          createdAtEpochMillis = existingEdition.createdAtEpochMillis,
        )
      )
      val editionsAfter = edDao.getEditionsForWork(edition.workId)
      when {
        edition.isPrimary -> edDao.setPrimaryEdition(edition.workId, edition.id)
        editionsAfter.none { it.isPrimary } ->
          editionsAfter.firstOrNull { it.id != edition.id }
            ?.let { edDao.setPrimaryEdition(edition.workId, it.id) }
            ?: edDao.setPrimaryEdition(edition.workId, edition.id)
      }
      syncWorkFtsIndexInternal(edition.workId)
    }
    if (previousCover != null && previousCover != edition.coverUri) {
      coverStorageManager?.deleteCoverIfManaged(previousCover)
    }
  }

  override suspend fun setPrimaryEdition(workId: Long, editionId: Long) {
    val edDao = editionDao ?: error("EditionDao required")
    val edition = edDao.getEditionById(editionId)
    require(edition != null && edition.workId == workId) {
      "Edition does not belong to this work"
    }
    edDao.setPrimaryEdition(workId, editionId)
  }

  override suspend fun deleteEdition(workId: Long, editionId: Long): Boolean {
    val edDao = editionDao ?: error("EditionDao required")
    val existing = edDao.getEditionById(editionId) ?: return false
    if (existing.workId != workId) return false
    var deleted = false
    runInTransaction {
      val editions = edDao.getEditionsForWork(workId)
      if (editions.size <= 1) {
        deleted = false
        return@runInTransaction
      }
      deleted = edDao.deleteEditionByIdForWork(workId, editionId) == 1
      if (deleted) {
        val remaining = edDao.getEditionsForWork(workId)
        if (remaining.isNotEmpty() && remaining.none { it.isPrimary }) {
          edDao.setPrimaryEdition(workId, remaining.first().id)
        }
        syncWorkFtsIndexInternal(workId)
      }
    }
    if (deleted) {
      coverStorageManager?.deleteCoverIfManaged(existing.coverUri)
    }
    return deleted
  }

  override suspend fun addCopy(
    editionId: Long,
    mediaType: CopyMediaType,
    label: String?,
    physicalFormat: String?,
    locationOrPlatform: String?,
    personalNote: String?,
    setAsActiveReadingCopy: Boolean,
  ): Long {
    val cDao = copyDao ?: error("CopyDao required")
    val edDao = editionDao ?: error("EditionDao required")
    val jDao = readingJourneyDao
    val now = System.currentTimeMillis()
    return runInTransaction {
      val copyId =
        cDao.insertCopy(
          BookCopyEntity(
            editionId = editionId,
            mediaType = mediaType,
            label = label?.trim()?.takeIf { it.isNotEmpty() },
            physicalFormat = physicalFormat?.trim()?.takeIf { it.isNotEmpty() },
            locationOrPlatform = locationOrPlatform?.trim()?.takeIf { it.isNotEmpty() },
            personalNote = personalNote?.trim()?.takeIf { it.isNotEmpty() },
            createdAtEpochMillis = now,
          )
        )
      val edition = edDao.getEditionById(editionId)
      if (setAsActiveReadingCopy && jDao != null && edition != null) {
        val activeSession = jDao.getActiveSessionForWork(edition.workId)
        if (activeSession != null) {
          val totalPages =
            ReadingProgressMath.effectiveTotalPages(
              edition.totalPages,
              activeSession.totalPagesSnapshot,
            )
          val calc =
            ReadingProgressMath.calculateFromPage(
              page = activeSession.currentPage,
              totalPages = totalPages,
              fallbackPercent = activeSession.progressPercent,
            )
          jDao.updateSession(
            activeSession.copy(
              copyId = copyId,
              totalPagesSnapshot = totalPages,
              currentPage = calc.currentPage,
              progressPercent = calc.progressPercent,
            )
          )
        }
      }
      edition?.let { syncWorkFtsIndexInternal(it.workId) }
      copyId
    }
  }

  override suspend fun updateCopy(copy: BookCopy) {
    val cDao = copyDao ?: error("CopyDao required")
    runInTransaction {
      cDao.updateCopy(
        BookCopyEntity(
          id = copy.id,
          editionId = copy.editionId,
          currentPage = copy.currentPage,
          physicalFormat = copy.physicalFormat?.trim()?.takeIf { it.isNotEmpty() },
          personalNote = copy.personalNote?.trim()?.takeIf { it.isNotEmpty() },
          label = copy.label?.trim()?.takeIf { it.isNotEmpty() },
          mediaType = copy.mediaType,
          locationOrPlatform = copy.locationOrPlatform?.trim()?.takeIf { it.isNotEmpty() },
          acquisitionEpochMillis = copy.acquisitionEpochMillis,
          condition = copy.condition,
          acquisitionOrigin = copy.acquisitionOrigin,
          pricePaidMinorUnits = copy.pricePaidMinorUnits,
          currencyCode = copy.currencyCode?.trim()?.takeIf { it.isNotEmpty() },
          customCopyCode = copy.customCopyCode?.trim()?.takeIf { it.isNotEmpty() },
          customAttributesJson = copy.customAttributesJson,
          createdAtEpochMillis = copy.createdAtEpochMillis,
        )
      )
      editionDao?.getEditionById(copy.editionId)?.let { syncWorkFtsIndexInternal(it.workId) }
    }
  }

  override suspend fun deleteCopy(copyId: Long) {
    val cDao = copyDao ?: error("CopyDao required")
    cDao.deleteCopyById(copyId)
  }

  override suspend fun syncWorkFtsIndex(workId: Long) {
    syncWorkFtsIndexInternal(workId)
  }

  private suspend fun syncWorkFtsIndexInternal(workId: Long) {
    val work = bookDao.getWorkById(workId) ?: return
    val editions = editionDao?.getEditionsForWork(workId).orEmpty()
    val copies = copyDao?.getCopiesForWork(workId).orEmpty()
    val contribRows = contributorDao?.getContributorsForWork(workId).orEmpty()
    val genre = work.primaryGenreId?.let { genreDao?.getGenreById(it) }

    val authors =
      (listOf(work.author) + contribRows.filter { it.role.isPrimaryWorkRole }.map { it.name })
        .distinct()
        .joinToString(" ")
    val translators =
      (editions.mapNotNull { it.translator } + contribRows.filter { !it.role.isPrimaryWorkRole }.map { it.name })
        .distinct()
        .joinToString(" ")
    val publishers =
      editions.mapNotNull { listOfNotNull(it.publisherOrNote, it.seriesName, it.editionLabel).joinToString(" ") }
        .joinToString(" ")
    val isbns =
      editions.flatMap { listOfNotNull(it.isbn, it.isbn10, it.isbn13) }
        .distinct()
        .joinToString(" ")
    val genreText = listOfNotNull(genre?.namePt, genre?.nameEn).joinToString(" ")
    val notesText = copies.mapNotNull { listOfNotNull(it.label, it.locationOrPlatform, it.personalNote, it.customCopyCode).joinToString(" ") }
      .joinToString(" ")

    runCatching {
      bookDao.deleteFtsByWorkId(workId)
      bookDao.upsertFts(
        LibraryFtsEntity(
          rowId = workId,
          title = work.title,
          subtitle = work.subtitle.orEmpty() + " " + work.originalTitle.orEmpty(),
          authorsText = authors,
          translatorsText = translators,
          publisherText = publishers,
          isbnsText = isbns,
          genreText = genreText,
          notesText = notesText,
        )
      )
    }
  }

  private suspend fun resolveCoverUri(
    localCoverUri: String?,
    remoteCoverUrl: String?,
    fallbackRemoteCoverUrls: List<String> = emptyList(),
  ): String? {
    if (!localCoverUri.isNullOrBlank()) {
      return if (localCoverUri.startsWith("content://") && coverStorageManager != null) {
        coverStorageManager.importCoverFromUri(Uri.parse(localCoverUri)) ?: localCoverUri
      } else {
        localCoverUri
      }
    }
    if (!remoteCoverUrl.isNullOrBlank()) {
      val ordered = (listOf(remoteCoverUrl) + fallbackRemoteCoverUrls).distinct()
      return coverStorageManager?.downloadBestAvailableCover(ordered) ?: remoteCoverUrl
    }
    return null
  }

  private suspend fun persistContributors(
    workId: Long,
    editionId: Long?,
    contributors: List<CandidateContributor>,
  ) {
    val cDao = contributorDao ?: return
    val workLevel = contributors.filter { !it.role.isEditionSpecificByDefault }
    val editionLevel = contributors.filter { it.role.isEditionSpecificByDefault }
    persistWorkContributorsOnly(workId, workLevel)
    if (editionId != null) {
      persistEditionContributors(workId, editionId, editionLevel)
    }
    // Fallback if only edition-level roles existed and we missed saving them to links
    if (editionId == null && editionLevel.isNotEmpty()) {
      val continuityIds = linkedContributorIds(cDao, workId)
      editionLevel.forEachIndexed { idx, cand ->
        val cid = resolveContributorId(cDao, cand, continuityIds) ?: return@forEachIndexed
        cDao.insertContributionLink(
          ContributionLinkEntity(
            workId = workId,
            editionId = null,
            contributorId = cid,
            role = cand.role,
            displayOrder = 100 + idx,
          )
        )
      }
    }
  }

  /**
   * Replaces the work-level contributor links. Rows already linked to this work are
   * captured before deletion so editing a work keeps the same contributor rows
   * (identity continuity of this work), instead of minting a new person per edit.
   */
  private suspend fun persistWorkContributorsOnly(
    workId: Long,
    contributors: List<CandidateContributor>,
  ) {
    val cDao = contributorDao ?: return
    if (contributors.isEmpty()) return
    val existingLinks =
      cDao.getContributorsForWork(workId).filter { it.editionId == null }
    val continuityIds = existingLinks.map { it.contributorId }.toSet()
    // AUTHOR and CO_AUTHOR are one managed family: supplying the author
    // list replaces both roles, so removing the last co-author actually
    // deletes the stale CO_AUTHOR link instead of leaving it behind.
    // Roles the editor never showed (organizer, translator, ...) are not
    // in the supplied list and survive untouched.
    val suppliedRoles = contributors.map { it.role }.distinct()
    val rolesToReplace =
      if (
        suppliedRoles.any {
          it == ContributorRole.AUTHOR || it == ContributorRole.CO_AUTHOR
        }
      ) {
        (suppliedRoles + ContributorRole.AUTHOR + ContributorRole.CO_AUTHOR).distinct()
      } else {
        suppliedRoles
      }
    // Capture sole-work author rows before deleting their links: correcting
    // the spelling of the same author in the same position keeps the same
    // contributor row (identity, photo, biography) instead of minting a new
    // unresolved person and orphaning the confirmed one.
    val existingAuthors =
      existingLinks
        .filter { it.role == ContributorRole.AUTHOR || it.role == ContributorRole.CO_AUTHOR }
        .sortedBy { it.displayOrder }
    val incomingAuthors =
      contributors.filter {
        it.role == ContributorRole.AUTHOR || it.role == ContributorRole.CO_AUTHOR
      }
    val positionalReuse = mutableMapOf<Int, Long>()
    if (existingAuthors.size == incomingAuthors.size) {
      existingAuthors.forEachIndexed { index, link ->
        val row = cDao.getContributorById(link.contributorId) ?: return@forEachIndexed
        val soleWorkRow =
          cDao.countContributionLinksForContributor(link.contributorId) ==
            existingLinks.count { it.contributorId == link.contributorId }
        val noAliases = cDao.getContributorAliases(link.contributorId).isEmpty()
        // Positional reuse is a spelling correction, never an identity
        // transfer: a row carrying external identity, biography, photo or
        // other editorial data is only reused when the new name is
        // strongly similar to the old one. Renaming a confirmed author
        // to a different person mints a new unresolved contributor and
        // leaves the confirmed row (and its identity) untouched.
        val identitySafe =
          !row.hasIdentityAssets() ||
            authorNamesStronglySimilar(row.name, incomingAuthors[index].name)
        if (
          soleWorkRow &&
            noAliases &&
            row.canonicalContributorId == null &&
            incomingAuthors[index].resolvedExternalIds.isEmpty() &&
            identitySafe
        ) {
          positionalReuse[index] = link.contributorId
        }
      }
    }
    // Only the roles being supplied are replaced. An organizer, translator
    // or other work-level contributor the editor never showed survives an
    // author/title edit untouched.
    cDao.deleteWorkLevelLinksByRoles(workId, rolesToReplace)
    var authorIndex = -1
    contributors.forEachIndexed { index, cand ->
      val isAuthorRole =
        cand.role == ContributorRole.AUTHOR || cand.role == ContributorRole.CO_AUTHOR
      if (isAuthorRole) authorIndex++
      val reusedId = if (isAuthorRole) positionalReuse[authorIndex] else null
      val cid =
        if (reusedId != null) {
          val trimmed = cand.name.trim()
          cDao.updateContributorName(
            reusedId,
            trimmed,
            BibliographicMath.normalizeText(trimmed),
          )
          reusedId
        } else {
          resolveContributorId(cDao, cand, continuityIds) ?: return@forEachIndexed
        }
      cDao.insertContributionLink(
        ContributionLinkEntity(
          workId = workId,
          editionId = null,
          contributorId = cid,
          role = cand.role,
          displayOrder = index,
        )
      )
    }
  }

  private suspend fun persistEditionContributors(
    workId: Long,
    editionId: Long,
    contributors: List<CandidateContributor>,
  ) {
    val cDao = contributorDao ?: return
    // Replace, never accumulate: re-persisting the same edition must not
    // duplicate its contributor links.
    cDao.deleteEditionLevelLinks(editionId)
    // A translator/illustrator already linked to this work (another edition) is the
    // same row by continuity of the work itself, not by a global name match.
    val continuityIds = linkedContributorIds(cDao, workId)
    contributors.forEachIndexed { index, cand ->
      val cid = resolveContributorId(cDao, cand, continuityIds) ?: return@forEachIndexed
      cDao.insertContributionLink(
        ContributionLinkEntity(
          workId = workId,
          editionId = editionId,
          contributorId = cid,
          role = cand.role,
          displayOrder = 100 + index,
        )
      )
    }
  }

  private suspend fun linkedContributorIds(
    cDao: ContributorDao,
    workId: Long,
    workLevelOnly: Boolean = false,
  ): Set<Long> =
    cDao
      .getContributorsForWork(workId)
      .filter { !workLevelOnly || it.editionId == null }
      .map { it.contributorId }
      .toSet()

  /**
   * Marco 2 identity resolution. A name is never an identity:
   *
   * - Candidate with external identifiers: the row that already owns one of those
   *   exact source/id pairs is the same person and is reused; new sources are added
   *   alongside (OLID and QID coexist). If the identifiers point to more than one
   *   row, nothing is merged or transferred, every involved row is marked
   *   [ContributorEntity.IDENTITY_CONFLICT] for future manual resolution, and the
   *   link goes to the deterministic priority owner. If no row owns them, a new
   *   contributor is created even when homonyms with the same name already exist.
   * - Candidate without identifiers: never fused into an existing person by name.
   *   The only reuse is continuity: exactly one row already linked to this same
   *   work with the same normalized name (editing this work, another edition of
   *   this work). Otherwise a new unresolved contributor is created.
   */
  private suspend fun resolveContributorId(
    cDao: ContributorDao,
    candidate: CandidateContributor,
    continuityIds: Set<Long> = emptySet(),
  ): Long? {
    val trimmed = candidate.name.trim()
    val norm = BibliographicMath.normalizeText(trimmed)
    if (trimmed.isEmpty() || norm.isEmpty()) return null
    val incomingIds = cleanExternalIds(candidate.resolvedExternalIds)

    if (incomingIds.isNotEmpty()) {
      val ownership = findExternalIdOwners(cDao, incomingIds)
      val owners = ownership.occurrencesBySource
      val distinctOwners =
        owners.values.flatten().map { it.canonical }.distinctBy { it.id }
      val duplicateOwnership =
        ownership.hasUnparseableIds ||
          owners.values.any { occurrences -> occurrences.size > 1 }
      when {
        duplicateOwnership -> {
          // The same identifier is already owned by multiple physical rows
          // or groups (or ownership cannot be proven because stored JSON is
          // unreadable). Mark every known owner group conflict and link an
          // unresolved row without copying the identifier: no first owner
          // silently wins and no new owner is minted.
          distinctOwners.forEach { owner ->
            cDao.updateContributorIdentityState(
              owner.id,
              ContributorEntity.IDENTITY_CONFLICT,
            )
          }
          return cDao.insertContributor(
            ContributorEntity(name = trimmed, normalizedName = norm)
          )
        }
        distinctOwners.size == 1 -> {
          val owner = distinctOwners.single()
          val conflict = mergeContributorExternalIds(cDao, owner, incomingIds, ownership)
          cDao.updateContributorIdentityState(
            owner.id,
            if (conflict) {
              ContributorEntity.IDENTITY_CONFLICT
            } else {
              ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL
            },
          )
          return owner.id
        }
        distinctOwners.size > 1 -> {
          distinctOwners.forEach { owner ->
            cDao.updateContributorIdentityState(owner.id, ContributorEntity.IDENTITY_CONFLICT)
          }
          val prioritySource =
            listOf(
                CandidateContributor.KEY_OPENLIBRARY_AUTHOR,
                CandidateContributor.KEY_WIKIDATA_AUTHOR,
              )
              .firstOrNull { it in owners }
              ?: owners.keys.sorted().first()
          return owners.getValue(prioritySource).single().canonical.id
        }
        else -> {
          return cDao.insertContributor(
            ContributorEntity(
              name = trimmed,
              normalizedName = norm,
              externalIdsJson = json.encodeToString(incomingIds),
              identityResolutionState = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
            )
          )
        }
      }
    }

    val continuityMatches =
      continuityIds.mapNotNull { cDao.getContributorById(it) }.filter { it.normalizedName == norm }
    if (continuityMatches.size == 1) return continuityMatches.single().id
    if (continuityMatches.size > 1) {
      // Canonical + alias (or several aliases) of one explicitly associated
      // group linked to this work are one continuity identity, not a reason
      // to mint a third unresolved row. Different groups stay ambiguous.
      val canonicals =
        continuityMatches.mapNotNull { cDao.resolveCanonicalRow(it.id) }
          .distinctBy { it.id }
      if (canonicals.size == 1) return canonicals.single().id
    }

    return cDao.insertContributor(
      ContributorEntity(name = trimmed, normalizedName = norm)
    )
  }

  /**
   * Only well-formed identifiers may confirm an identity. A malformed
   * OLID/QID is dropped here instead of being persisted as
   * CONFIRMED_EXTERNAL and then rejected forever by enrichment, which
   * left the author with no correction path. Unknown sources are also
   * dropped: the only identifier sources the app understands are Open
   * Library and Wikidata.
   */
  private fun cleanExternalIds(incoming: Map<String, String>): Map<String, String> =
    buildMap {
      incoming.forEach { (source, rawId) ->
        val cleanSource = source.trim()
        val cleanId = rawId.trim().removePrefix("/authors/")
        val valid =
          when (cleanSource) {
            CandidateContributor.KEY_OPENLIBRARY_AUTHOR ->
              cleanId.matches(Regex("OL[0-9]+A"))
            CandidateContributor.KEY_WIKIDATA_AUTHOR ->
              cleanId.matches(Regex("Q[0-9]+"))
            else -> false
          }
        if (valid) put(cleanSource, cleanId)
      }
    }

  private fun parseExternalIds(raw: String?): Map<String, String>? {
    val clean = raw?.trim().orEmpty()
    if (clean.isEmpty()) return emptyMap()
    return runCatching { json.decodeFromString<Map<String, String>>(clean) }.getOrNull()
  }

  private data class ExternalIdOwnerOccurrence(
    val row: ContributorEntity,
    val canonical: ContributorEntity,
  )

  private data class ExternalIdOwnershipLookup(
    val occurrencesBySource: Map<String, List<ExternalIdOwnerOccurrence>>,
    val hasUnparseableIds: Boolean,
  )

  /**
   * Every physical occurrence of the incoming exact source/id pairs.
   * Callers must not pick the first: multiple occurrences are duplicate
   * ownership, whether inside one canonical group or across groups.
   */
  private suspend fun findExternalIdOwners(
    cDao: ContributorDao,
    incomingIds: Map<String, String>,
  ): ExternalIdOwnershipLookup {
    if (incomingIds.isEmpty()) {
      return ExternalIdOwnershipLookup(emptyMap(), hasUnparseableIds = false)
    }
    val occurrences =
      mutableMapOf<String, MutableList<ExternalIdOwnerOccurrence>>()
    var hasUnparseableIds = false
    cDao.getContributorsWithExternalIds().forEach { row ->
      val stored = parseExternalIds(row.externalIdsJson)
      if (stored == null) {
        hasUnparseableIds = true
        return@forEach
      }
      val canonical = cDao.resolveCanonicalRow(row.id) ?: row
      incomingIds.forEach { (source, id) ->
        if (stored[source] == id) {
          occurrences.getOrPut(source) { mutableListOf() } +=
            ExternalIdOwnerOccurrence(row, canonical)
        }
      }
    }
    return ExternalIdOwnershipLookup(occurrences, hasUnparseableIds)
  }

  /**
   * Merges structured external identifiers into an existing contributor. Identifiers
   * already stored always win: an update carrying no id, a blank id, or a conflicting
   * id for the same source never erases or replaces a valid stored identifier, while
   * identifiers from new sources are added alongside the existing ones. An identifier
   * already owned by another contributor is never transferred. Returns true when a
   * conflict was detected and preserved for future manual resolution.
   */
  private suspend fun mergeContributorExternalIds(
    cDao: ContributorDao,
    existing: ContributorEntity,
    incoming: Map<String, String>,
    ownership: ExternalIdOwnershipLookup =
      ExternalIdOwnershipLookup(emptyMap(), hasUnparseableIds = false),
  ): Boolean {
    val cleanIncoming = cleanExternalIds(incoming)
    if (cleanIncoming.isEmpty()) return false
    val stored = parseExternalIds(existing.externalIdsJson) ?: return true
    if (ownership.hasUnparseableIds) return true
    // Identifiers physically stored on an alias of the target group make
    // ownership ambiguous; never add/copy identifiers around them.
    val group = cDao.getContributorGroup(existing.id)
    val aliasCarriesIds =
      group.any { row ->
        row.id != existing.id &&
          parseExternalIds(row.externalIdsJson)?.isNotEmpty() != false
      }
    if (aliasCarriesIds) return true
    if (ownership.occurrencesBySource.values.any { it.size > 1 }) return true
    var conflict = false
    val merged = stored.toMutableMap()
    cleanIncoming.forEach { (source, id) ->
      val storedId = stored[source]
      val owner = ownership.occurrencesBySource[source]?.singleOrNull()?.canonical
      when {
        storedId == id -> Unit
        storedId != null -> conflict = true
        owner != null && owner.id != existing.id -> conflict = true
        else -> merged[source] = id
      }
    }
    if (merged != stored) {
      cDao.updateContributorExternalIds(existing.id, json.encodeToString(merged))
    }
    return conflict
  }

  /**
   * Adds identifiers captured with a new edition to the contributors already linked
   * to this work, without creating rows or links. Matching is by continuity of this
   * work plus identifier compatibility, never by a global name search: ambiguous
   * same-name rows, conflicting identifiers, and identifiers owned by another
   * contributor are left untouched and marked as conflict where a row is involved.
   */
  private suspend fun mergeExternalIdsIntoExistingContributors(
    workId: Long,
    contributors: List<CandidateContributor>,
  ) {
    val cDao = contributorDao ?: return
    val linkedIds = linkedContributorIds(cDao, workId)
    if (linkedIds.isEmpty()) return
    val linkedRows = linkedIds.mapNotNull { cDao.getContributorById(it) }
    contributors.forEach { candidate ->
      val incomingIds = cleanExternalIds(candidate.resolvedExternalIds)
      if (incomingIds.isEmpty()) return@forEach
      val norm = BibliographicMath.normalizeText(candidate.name.trim())
      if (norm.isEmpty()) return@forEach
      val matches = linkedRows.filter { it.normalizedName == norm }
      if (matches.isEmpty()) return@forEach
      val canonicals =
        matches.mapNotNull { cDao.resolveCanonicalRow(it.id) }.distinctBy { it.id }
      // Several linked rows of one associated group are one target;
      // several groups remain ambiguous and untouched.
      if (canonicals.size != 1) return@forEach
      val target = canonicals.single()
      val ownership = findExternalIdOwners(cDao, incomingIds)
      val duplicateOwners =
        ownership.occurrencesBySource.values.flatten()
          .map { it.canonical }.distinctBy { it.id }
      if (
        ownership.hasUnparseableIds ||
          ownership.occurrencesBySource.values.any { it.size > 1 }
      ) {
        duplicateOwners.forEach { owner ->
          cDao.updateContributorIdentityState(
            owner.id,
            ContributorEntity.IDENTITY_CONFLICT,
          )
        }
        cDao.updateContributorIdentityState(
          target.id,
          ContributorEntity.IDENTITY_CONFLICT,
        )
        return@forEach
      }
      val conflict = mergeContributorExternalIds(cDao, target, incomingIds, ownership)
      cDao.updateContributorIdentityState(
        target.id,
        if (conflict) {
          ContributorEntity.IDENTITY_CONFLICT
        } else {
          ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL
        },
      )
    }
  }

  private fun formatPrimaryAuthors(contributors: List<CandidateContributor>): String =
    contributors
      .filter { it.role.isPrimaryWorkRole }
      .joinToString(", ") { it.name.trim() }
      .ifBlank { contributors.firstOrNull()?.name?.trim().orEmpty() }

  private fun formatTranslators(contributors: List<CandidateContributor>): String? =
    contributors
      .filter { it.role == ContributorRole.TRANSLATOR }
      .joinToString(", ") { it.name.trim() }
      .takeIf { it.isNotEmpty() }

  private fun LibraryBookSummaryRow.toDomain(): CatalogBook {
    val domainGenre = primaryGenre?.toDomain()
    return CatalogBook(
      work = work.toDomain(primaryGenre = domainGenre),
      primaryEdition = primaryEdition?.toDomain(),
      primaryCopy = primaryCopy?.toDomain(),
      editionCount = editionCount.coerceAtLeast(if (primaryEdition != null) 1 else 0),
      copyCount = copyCount,
      activeSessionId = activeSessionId,
      activeProgressPercent = activeProgressPercent,
      activeCurrentPage = activeCurrentPage,
      activeTotalPages = activeTotalPages,
      activeRereadNumber = activeRereadNumber,
      activeCopyMediaType = activeCopyMediaType,
      activeCopyLabel = activeCopyLabel,
      primaryGenre = domainGenre,
      pendingSuggestionsCount = pendingSuggestionsCount,
    )
  }

  private fun GenreEntity.toDomain(): Genre =
    Genre(
      id = id,
      slug = slug,
      namePt = namePt,
      nameEn = nameEn,
      isCustom = isCustom,
    )

  private fun WorkEntity.toDomain(primaryGenre: Genre? = null): Work =
    Work(
      id = id,
      title = title,
      author = author,
      subtitle = subtitle,
      originalTitle = originalTitle,
      primaryGenreId = primaryGenreId,
      primaryGenre = primaryGenre,
      activeSynopsis = activeSynopsis,
      synopsisLanguage = synopsisLanguage,
      synopsisSource = synopsisSource,
      isSynopsisCustomized = isSynopsisCustomized,
      externalWorkKey = externalWorkKey,
      userEditedMask = userEditedMask,
      status = status,
      isFavorite = isFavorite,
      createdAtEpochMillis = createdAtEpochMillis,
      updatedAtEpochMillis = updatedAtEpochMillis,
    )

  private fun EditionEntity.toDomain(): Edition {
    val decodedCategories =
      categoriesJson?.let { raw ->
        runCatching { json.decodeFromString<List<String>>(raw) }.getOrNull()
      }.orEmpty()
    return Edition(
      id = id,
      workId = workId,
      publisherOrNote = publisherOrNote,
      publicationYear = publicationYear,
      totalPages = totalPages,
      isbn = isbn,
      isbn10 = isbn10,
      isbn13 = isbn13,
      coverUri = coverUri,
      coverSource = coverSource,
      isCoverCustomized = isCoverCustomized,
      language = language,
      format = format,
      translator = translator,
      editionLabel = editionLabel,
      seriesName = seriesName,
      seriesVolume = seriesVolume,
      synopsis = synopsis,
      synopsisSource = synopsisSource,
      categories = decodedCategories,
      externalIdsJson = externalIdsJson,
      isPrimary = isPrimary,
      createdAtEpochMillis = createdAtEpochMillis,
    )
  }

  private fun BookCopyEntity.toDomain(): BookCopy =
    BookCopy(
      id = id,
      editionId = editionId,
      currentPage = currentPage,
      physicalFormat = physicalFormat,
      personalNote = personalNote,
      label = label,
      mediaType = mediaType,
      locationOrPlatform = locationOrPlatform,
      acquisitionEpochMillis = acquisitionEpochMillis,
      condition = condition,
      acquisitionOrigin = acquisitionOrigin,
      pricePaidMinorUnits = pricePaidMinorUnits,
      currencyCode = currencyCode,
      customCopyCode = customCopyCode,
      customAttributesJson = customAttributesJson,
      createdAtEpochMillis = createdAtEpochMillis,
    )

  private fun ContributorLinkWithNameRow.toDomain(): WorkContributor =
    WorkContributor(
      contributorId = contributorId,
      name = name,
      role = role,
      editionId = editionId,
      displayOrder = displayOrder,
      canonicalContributorId = canonicalContributorId,
      identityResolutionState = identityResolutionState,
      isEditorialDataCustomized = isEditorialDataCustomized,
      occupations = ContributorProfileRepository.parseOccupations(occupationsJson),
      grammaticalGender =
        com.example.core.model.ContributorGrammaticalGender.fromPersisted(
          grammaticalGender
        ),
      biography = biography,
      photoReference = photoReference,
      photoSource = photoSource,
      photoLocalPath = photoLocalPath,
      photoReferencesJson = photoReferencesJson,
    )

  private fun MetadataSuggestionEntity.toDomain(): MetadataSuggestion =
    MetadataSuggestion(
      id = id,
      workId = workId,
      editionId = editionId,
      scope = scope,
      fieldName = fieldName,
      currentValue = currentValue,
      suggestedValue = suggestedValue,
      sourceName = sourceName,
      reason = reason,
      confidenceScore = confidenceScore,
      status = status,
      createdAtEpochMillis = createdAtEpochMillis,
    )

  private fun ReadingSessionEntity.toDomain(): ReadingSession =
    ReadingSession(
      id = id,
      workId = workId,
      copyId = copyId,
      rereadNumber = rereadNumber,
      status = status,
      currentPage = currentPage,
      totalPagesSnapshot = totalPagesSnapshot,
      progressPercent = progressPercent,
      startEpochMillis = startEpochMillis,
      endEpochMillis = endEpochMillis,
      pausedAtEpochMillis = pausedAtEpochMillis,
      accumulatedPausedMillis = accumulatedPausedMillis,
      notes = notes,
    )

  private fun ReadingProgressLogEntity.toDomain(): ReadingProgressLog =
    ReadingProgressLog(
      id = id,
      sessionId = sessionId,
      recordedAtEpochMillis = recordedAtEpochMillis,
      pageNumber = pageNumber,
      progressPercent = progressPercent,
      deltaPages = deltaPages,
      note = note,
    )
}

/** True when the row carries identity/editorial data worth protecting. */
private fun ContributorEntity.hasIdentityAssets(): Boolean =
  identityResolutionState != ContributorEntity.IDENTITY_UNRESOLVED ||
    !externalIdsJson.isNullOrBlank() && externalIdsJson.trim() != "{}" ||
    !biography.isNullOrBlank() ||
    !photoReference.isNullOrBlank() ||
    !photoLocalPath.isNullOrBlank() ||
    !photoReferencesJson.isNullOrBlank() && photoReferencesJson.trim() != "[]" ||
    !occupationsJson.isNullOrBlank() && occupationsJson.trim() != "[]" ||
    !birthDateText.isNullOrBlank() ||
    !deathDateText.isNullOrBlank() ||
    !nationality.isNullOrBlank()

/**
 * Strong name similarity for spelling corrections of the same person:
 * exact normalized match, token containment ("Machado de Assis" inside
 * "Joaquim Maria Machado de Assis"), surname plus compatible given names
 * or initials, or a small edit distance relative to length. A different
 * person sharing only a surname or a given name is not similar.
 */
internal fun authorNamesStronglySimilar(first: String, second: String): Boolean {
  val a = BibliographicMath.normalizeText(first)
  val b = BibliographicMath.normalizeText(second)
  if (a.isBlank() || b.isBlank()) return false
  if (a == b) return true
  val tokensA = a.split(' ').filter { it.isNotBlank() }
  val tokensB = b.split(' ').filter { it.isNotBlank() }
  if (tokensA.isEmpty() || tokensB.isEmpty()) return false
  val setA = tokensA.toSet()
  val setB = tokensB.toSet()
  if ((setA.containsAll(setB) || setB.containsAll(setA)) && minOf(setA.size, setB.size) >= 2) {
    return true
  }
  val surnameMatches = tokensA.last() == tokensB.last()
  val givenCompatible =
    tokensA.dropLast(1).zip(tokensB.dropLast(1)).all { (x, y) ->
      x == y || x.length == 1 && y.startsWith(x) || y.length == 1 && x.startsWith(y)
    }
  if (surnameMatches && givenCompatible && tokensA.size == tokensB.size) return true
  val maxLength = maxOf(a.length, b.length)
  if (maxLength == 0) return false
  val distance = levenshtein(a, b)
  return distance <= 2 && distance.toDouble() / maxLength <= 0.2
}

private fun levenshtein(first: String, second: String): Int {
  if (first == second) return 0
  if (first.isEmpty()) return second.length
  if (second.isEmpty()) return first.length
  var previous = IntArray(second.length + 1) { it }
  var current = IntArray(second.length + 1)
  for (i in 1..first.length) {
    current[0] = i
    for (j in 1..second.length) {
      val cost = if (first[i - 1] == second[j - 1]) 0 else 1
      current[j] =
        minOf(
          previous[j] + 1,
          current[j - 1] + 1,
          previous[j - 1] + cost,
        )
    }
    val swap = previous
    previous = current
    current = swap
  }
  return previous[second.length]
}
