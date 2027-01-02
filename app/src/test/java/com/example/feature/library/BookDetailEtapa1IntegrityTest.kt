package com.example.feature.library

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.bibliographic.domain.HybridSearchOrchestrator
import com.example.core.bibliographic.domain.MetadataDiffAnalyzer
import com.example.core.bibliographic.domain.WorkEditMask
import com.example.core.bibliographic.network.BibliographicSourceAdapter
import com.example.core.bibliographic.network.ConnectivityChecker
import com.example.core.bibliographic.network.SourceAdapterResult
import com.example.core.data.local.db.ContributionLinkEntity
import com.example.core.data.local.db.ContributorEntity
import com.example.core.data.local.db.DipeLibrisDatabase
import com.example.core.data.local.db.MetadataSuggestionEntity
import com.example.core.data.local.media.CoverStorageManager
import com.example.core.data.repository.DefaultMetadataUpdateRepository
import com.example.core.data.repository.DiaryRepository
import com.example.core.data.repository.LibraryRepository
import com.example.core.data.repository.RoomDiaryRepository
import com.example.core.data.repository.RoomLibraryRepository
import com.example.core.data.repository.RoomReadingJourneyRepository
import com.example.core.model.BookDetailAggregate
import com.example.core.model.ContributorRole
import com.example.core.model.Edition
import com.example.core.model.EditionWithBookCopies
import com.example.core.model.MetadataSource
import com.example.core.model.MetadataSuggestionScope
import com.example.core.model.MetadataSuggestionStatus
import com.example.core.model.ProviderOutcomeState
import com.example.core.model.ReadingStatus
import com.example.core.model.SourceQueryStatus
import com.example.core.model.Work
import com.example.feature.diary.DiaryUiState
import com.example.feature.diary.DiaryViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BookDetailEtapa1IntegrityTest {
  private lateinit var db: DipeLibrisDatabase
  private lateinit var libraryRepo: RoomLibraryRepository
  private lateinit var journeyRepo: RoomReadingJourneyRepository
  private lateinit var diaryRepo: RoomDiaryRepository

  private class NoOpCover : CoverStorageManager {
    override suspend fun importCoverFromUri(sourceUri: Uri): String? = null
    override suspend fun downloadAndImportCover(imageUrl: String): String? = null
    override suspend fun deleteCoverIfManaged(coverUri: String?) {}
  }

  private class EmptyAdapter(override val source: MetadataSource) : BibliographicSourceAdapter {
    override suspend fun searchByIsbn(
      isbn13: String?,
      isbn10: String?,
      rawIsbn: String,
    ): SourceAdapterResult =
      SourceAdapterResult(SourceQueryStatus(source, ProviderOutcomeState.SUCCESS, 0), emptyList())

    override suspend fun searchByQuery(query: String): SourceAdapterResult =
      SourceAdapterResult(SourceQueryStatus(source, ProviderOutcomeState.SUCCESS, 0), emptyList())
  }

  @Before
  fun setUp() {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    val context = ApplicationProvider.getApplicationContext<Context>()
    db =
      Room.inMemoryDatabaseBuilder(context, DipeLibrisDatabase::class.java)
        .addCallback(DipeLibrisDatabase.SEED_CALLBACK)
        .allowMainThreadQueries()
        .build()
    DipeLibrisDatabase.seedDefaultGenres(db.openHelper.writableDatabase)
    libraryRepo =
      RoomLibraryRepository(
        bookDao = db.bookDao(),
        shelfDao = db.shelfDao(),
        editionDao = db.editionDao(),
        copyDao = db.copyDao(),
        readingJourneyDao = db.readingJourneyDao(),
        database = db,
        coverStorageManager = NoOpCover(),
        genreDao = db.genreDao(),
        contributorDao = db.contributorDao(),
        metadataSuggestionDao = db.metadataSuggestionDao(),
      )
    journeyRepo =
      RoomReadingJourneyRepository(
        bookDao = db.bookDao(),
        editionDao = db.editionDao(),
        copyDao = db.copyDao(),
        journeyDao = db.readingJourneyDao(),
        database = db,
      )
    diaryRepo = RoomDiaryRepository(db.diaryDao())
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
    db.close()
  }

  private suspend fun addBook(
    title: String = "Livro",
    author: String = "Autora",
    status: ReadingStatus = ReadingStatus.UNREAD,
  ): Long =
    libraryRepo.addBook(
      title = title,
      author = author,
      totalPages = 100,
      publicationYear = 2020,
      editionNote = "Editora",
      status = status,
    )

  private fun metadataRepo(): DefaultMetadataUpdateRepository {
    val orchestrator =
      HybridSearchOrchestrator(
        openLibraryAdapter = EmptyAdapter(MetadataSource.OPEN_LIBRARY),
        googleBooksAdapter = EmptyAdapter(MetadataSource.GOOGLE_BOOKS),
        crossrefAdapter = EmptyAdapter(MetadataSource.CROSSREF),
        wikidataAdapter = EmptyAdapter(MetadataSource.WIKIDATA),
        brasilApiAdapter = EmptyAdapter(MetadataSource.BRASIL_API),
        connectivityChecker = object : ConnectivityChecker {
          override fun isOnline() = true
        },
        searchCacheDao = db.searchCacheDao(),
        editionDao = db.editionDao(),
        bookDao = db.bookDao(),
        libraryRepository = libraryRepo,
      )
    return DefaultMetadataUpdateRepository(
      libraryRepository = libraryRepo,
      orchestrator = orchestrator,
      suggestionDao = db.metadataSuggestionDao(),
      bookDao = db.bookDao(),
      editionDao = db.editionDao(),
      coverStorageManager = NoOpCover(),
      database = db,
    )
  }

  private suspend fun insertSuggestion(
    workId: Long,
    editionId: Long?,
    scope: MetadataSuggestionScope,
    field: String,
    current: String?,
    suggested: String,
  ): Long {
    db.metadataSuggestionDao().insertSuggestions(
      listOf(
        MetadataSuggestionEntity(
          workId = workId,
          editionId = editionId,
          scope = scope,
          fieldName = field,
          currentValue = current,
          suggestedValue = suggested,
          sourceName = "Teste",
          // Suggestions generated since 2.11.1 carry strong-match
          // provenance; legacy rows without it are revalidated.
          reason = MetadataDiffAnalyzer.strongReason("teste"),
        )
      )
    )
    return db.metadataSuggestionDao().getAllForWork(workId).maxOf { it.id }
  }

  @Test
  fun staleManualUnknownAndForeignSuggestionsNeverOverwrite() = runBlocking {
    val workId = addBook()
    val otherWorkId = addBook(title = "Outro")
    val detail = libraryRepo.observeBookDetail(workId).first()!!
    val editionId = detail.editions.single().edition.id
    val otherEditionId =
      libraryRepo.observeBookDetail(otherWorkId).first()!!.editions.single().edition.id
    val repo = metadataRepo()

    // Publisher changed manually after the suggestion was generated.
    val staleId =
      insertSuggestion(
        workId,
        editionId,
        MetadataSuggestionScope.EDITION,
        MetadataDiffAnalyzer.FIELD_PUBLISHER,
        current = "Editora",
        suggested = "Sugerida",
      )
    val edition = db.editionDao().getEditionById(editionId)!!
    db.editionDao().updateEdition(edition.copy(publisherOrNote = "Manual"))
    repo.acceptSuggestion(staleId)
    assertEquals("Manual", db.editionDao().getEditionById(editionId)!!.publisherOrNote)
    assertEquals(
      MetadataSuggestionStatus.REJECTED,
      db.metadataSuggestionDao().getById(staleId)!!.status,
    )

    // Manual-edit mask protects the subtitle even when the value still matches.
    val work = db.bookDao().getWorkById(workId)!!
    db.bookDao().updateWork(
      work.copy(subtitle = "Meu subtítulo", userEditedMask = WorkEditMask.SUBTITLE)
    )
    val maskedId =
      insertSuggestion(
        workId,
        null,
        MetadataSuggestionScope.WORK,
        MetadataDiffAnalyzer.FIELD_SUBTITLE,
        current = "Meu subtítulo",
        suggested = "Externo",
      )
    repo.acceptSuggestion(maskedId)
    assertEquals("Meu subtítulo", db.bookDao().getWorkById(workId)!!.subtitle)

    // Edition from another work and unknown fields are dismissed, not applied.
    val foreignId =
      insertSuggestion(
        workId,
        otherEditionId,
        MetadataSuggestionScope.EDITION,
        MetadataDiffAnalyzer.FIELD_PUBLISHER,
        current = "Editora",
        suggested = "Invasora",
      )
    repo.acceptSuggestion(foreignId)
    assertEquals("Editora", db.editionDao().getEditionById(otherEditionId)!!.publisherOrNote)

    val unknownId =
      insertSuggestion(
        workId,
        null,
        MetadataSuggestionScope.WORK,
        "campoInventado",
        current = null,
        suggested = "x",
      )
    repo.acceptSuggestion(unknownId)
    assertEquals(
      MetadataSuggestionStatus.REJECTED,
      db.metadataSuggestionDao().getById(unknownId)!!.status,
    )

    // A non-numeric year never erases the stored year.
    val yearBefore = db.editionDao().getEditionById(editionId)!!.publicationYear
    val invalidYearId =
      insertSuggestion(
        workId,
        editionId,
        MetadataSuggestionScope.EDITION,
        MetadataDiffAnalyzer.FIELD_PUBLICATION_YEAR,
        current = yearBefore?.toString(),
        suggested = "ano desconhecido",
      )
    repo.acceptSuggestion(invalidYearId)
    assertEquals(yearBefore, db.editionDao().getEditionById(editionId)!!.publicationYear)
  }

  @Test
  fun suggestionAcceptAndRejectAreIdempotent() = runBlocking {
    val workId = addBook()
    val editionId = libraryRepo.observeBookDetail(workId).first()!!.editions.single().edition.id
    val repo = metadataRepo()
    val id =
      insertSuggestion(
        workId,
        editionId,
        MetadataSuggestionScope.EDITION,
        MetadataDiffAnalyzer.FIELD_PUBLISHER,
        current = "Editora",
        suggested = "Nova Editora",
      )
    repo.acceptSuggestion(id)
    repo.acceptSuggestion(id)
    repo.rejectSuggestion(id)
    assertEquals("Nova Editora", db.editionDao().getEditionById(editionId)!!.publisherOrNote)
    assertEquals(
      MetadataSuggestionStatus.ACCEPTED,
      db.metadataSuggestionDao().getById(id)!!.status,
    )
  }

  @Test
  fun editingAuthorAndOriginalTitlePreservesOtherContributorsAndIdentity() = runBlocking {
    val workId = addBook(author = "Machado de Assis")
    val before = libraryRepo.observeBookDetail(workId).first()!!
    val authorId =
      before.contributors.single { it.role == ContributorRole.AUTHOR }.contributorId
    val organizerId =
      db.contributorDao().insertContributor(
        ContributorEntity(name = "Organizadora", normalizedName = "organizadora")
      )
    db.contributorDao().insertContributionLink(
      ContributionLinkEntity(
        workId = workId,
        editionId = null,
        contributorId = organizerId,
        role = ContributorRole.EDITOR_ORGANIZER,
        displayOrder = 50,
      )
    )

    libraryRepo.updateWorkMetadataWithOriginalTitle(
      workId = workId,
      title = "Dom Casmurro",
      author = "Joaquim Maria Machado de Assis",
      originalTitle = "Dom Casmurro (original)",
    )

    val after = libraryRepo.observeBookDetail(workId).first()!!
    assertEquals("Dom Casmurro (original)", after.work.originalTitle)
    assertTrue(after.contributors.any { it.contributorId == organizerId })
    val author = after.contributors.single { it.role == ContributorRole.AUTHOR }
    assertEquals(authorId, author.contributorId)
    assertEquals("Joaquim Maria Machado de Assis", author.name)
  }

  @Test
  fun primaryEditionAlwaysExistsAndBelongingIsChecked() = runBlocking {
    val workId = addBook()
    val otherWorkId = addBook(title = "Outro")
    val primaryId = libraryRepo.observeBookDetail(workId).first()!!.editions.single().edition.id
    val secondId =
      libraryRepo.addEdition(
        workId = workId,
        publisherOrNote = "Segunda",
        publicationYear = 2021,
        totalPages = 120,
        isbn = null,
        coverUri = null,
        language = null,
        format = null,
        translator = null,
        setAsPrimary = false,
      )
    val foreignId =
      libraryRepo.observeBookDetail(otherWorkId).first()!!.editions.single().edition.id

    assertFalse(libraryRepo.deleteEdition(workId, foreignId))
    var failure: Throwable? = null
    try {
      libraryRepo.setPrimaryEdition(workId, foreignId)
    } catch (e: IllegalArgumentException) {
      failure = e
    }
    assertNotNull(failure)

    // Deleting the primary promotes the remaining edition.
    assertTrue(libraryRepo.deleteEdition(workId, primaryId))
    var editions = libraryRepo.observeBookDetail(workId).first()!!.editions
    assertEquals(listOf(secondId), editions.map { it.edition.id })
    assertTrue(editions.single().edition.isPrimary)

    // Unmarking the only edition keeps exactly one primary.
    val only = editions.single().edition
    libraryRepo.updateEdition(only.copy(isPrimary = false))
    editions = libraryRepo.observeBookDetail(workId).first()!!.editions
    assertTrue(editions.single().edition.isPrimary)
  }

  @Test
  fun journeyStateMachineAndStatusAreIdempotent() = runBlocking {
    val workId = addBook()
    val copyId =
      libraryRepo.observeBookDetail(workId).first()!!.editions.single().copies.single().id
    val sessionId = journeyRepo.startJourney(workId, copyId)
    journeyRepo.updateProgressByPage(sessionId, page = 40)
    val snapshot = journeyRepo.completeJourneyWithUndoSnapshot(sessionId)
    assertNotNull(snapshot)
    // Second completion, progress and abandon on a closed journey do nothing.
    assertNull(journeyRepo.completeJourneyWithUndoSnapshot(sessionId))
    journeyRepo.updateProgressByPage(sessionId, page = 10)
    journeyRepo.abandonJourney(sessionId)
    var detail = libraryRepo.observeBookDetail(workId).first()!!
    assertEquals(ReadingStatus.FINISHED, detail.work.status)
    assertEquals(1, detail.journeys.size)
    assertEquals(100, detail.journeys.single().session.currentPage)
    assertEquals(2, detail.journeys.single().logs.size)

    // Tapping the already-selected FINISHED status creates no synthetic journey.
    libraryRepo.updateReadingStatus(workId, ReadingStatus.FINISHED)
    libraryRepo.updateReadingStatus(workId, ReadingStatus.FINISHED)
    detail = libraryRepo.observeBookDetail(workId).first()!!
    assertEquals(1, detail.journeys.size)

    // Double reread keeps the reread that was just started.
    val rereadId = journeyRepo.startReread(workId, copyId)
    assertEquals(rereadId, journeyRepo.startReread(workId, copyId))
    detail = libraryRepo.observeBookDetail(workId).first()!!
    assertEquals(2, detail.journeys.size)
    assertEquals(ReadingStatus.READING, detail.activeJourney!!.session.status)

    // A stale undo snapshot cannot overwrite the current state.
    journeyRepo.restoreJourneyCompletion(snapshot!!)
    detail = libraryRepo.observeBookDetail(workId).first()!!
    assertEquals(ReadingStatus.READING, detail.work.status)
    assertEquals(rereadId, detail.activeJourney!!.session.id)
    assertEquals(
      ReadingStatus.FINISHED,
      detail.journeys.first { it.session.id == sessionId }.session.status,
    )

    // Finish -> unread -> finish relabels instead of duplicating the
    // same finished journey.
    val cycleWorkId = addBook(title = "Ciclo")
    libraryRepo.updateReadingStatus(cycleWorkId, ReadingStatus.FINISHED)
    libraryRepo.updateReadingStatus(cycleWorkId, ReadingStatus.UNREAD)
    libraryRepo.updateReadingStatus(cycleWorkId, ReadingStatus.FINISHED)
    val cycleDetail = libraryRepo.observeBookDetail(cycleWorkId).first()!!
    assertEquals(ReadingStatus.FINISHED, cycleDetail.work.status)
    assertEquals(1, cycleDetail.journeys.size)
  }

  @Test
  fun viewModelWriteFailureKeepsLoadedAndReportsError() = runBlocking {
    val workId = addBook()
    val failing =
      object : LibraryRepository by libraryRepo {
        override suspend fun updateWorkMetadataWithOriginalTitle(
          workId: Long,
          title: String,
          author: String,
          originalTitle: String?,
        ) {
          throw IllegalStateException("boom")
        }
      }
    val vm =
      BookDetailViewModel(
        workId = workId,
        libraryRepository = failing,
        diaryRepository = diaryRepo,
        readingJourneyRepository = journeyRepo,
      )
    val loaded =
      async {
        withTimeout(5_000) {
          vm.uiState.first { it is BookDetailUiState.Loaded } as BookDetailUiState.Loaded
        }
      }
    assertNotNull(loaded.await())
    val result = CompletableDeferred<Boolean>()
    vm.updateWorkMetadata("Novo", "Autora", null) { result.complete(it) }
    assertFalse(withTimeout(5_000) { result.await() })
    val state =
      withTimeout(5_000) {
        vm.uiState.first {
          it is BookDetailUiState.Loaded &&
            it.operationError == BookDetailOperation.WORK_EDIT &&
            it.pendingOperations.isEmpty()
        } as BookDetailUiState.Loaded
      }
    assertEquals(workId, state.detail.work.id)
  }

  @Test
  fun viewModelDeleteFailureDoesNotSignalNavigation() = runBlocking {
    val workId = addBook()
    val failing =
      object : LibraryRepository by libraryRepo {
        override suspend fun deleteBook(workId: Long) {
          throw IllegalStateException("boom")
        }
      }
    val vm =
      BookDetailViewModel(
        workId = workId,
        libraryRepository = failing,
        diaryRepository = diaryRepo,
        readingJourneyRepository = journeyRepo,
      )
    val collecting = async { vm.uiState.first { it is BookDetailUiState.Loaded } }
    assertNotNull(withTimeout(5_000) { collecting.await() })
    val result = CompletableDeferred<Boolean>()
    vm.deleteBook { result.complete(it) }
    assertFalse(withTimeout(5_000) { result.await() })
    assertNotNull(libraryRepo.observeBookDetail(workId).first())
  }

  @Test
  fun modalReconcileClearsStaleFlagsButKeepsPendingSheet() {
    val modal = BookDetailModalState()
    modal.openSuggestions()
    modal.showComparisonSheet = true
    modal.showQuickProgressSheet = true
    val detail =
      BookDetailAggregate(
        work = Work(id = 1, title = "Livro", author = "Autora"),
        editions =
          listOf(
            EditionWithBookCopies(
              edition = Edition(id = 10, workId = 1, isPrimary = true),
              copies = emptyList(),
            )
          ),
        activeJourney = null,
        journeys = emptyList(),
      )
    modal.reconcile(detail)
    assertFalse(modal.showSuggestionsSheet)
    assertFalse(modal.showComparisonSheet)
    assertFalse(modal.showQuickProgressSheet)

    modal.openSuggestions()
    modal.reconcile(detail, pendingOperations = setOf(BookDetailOperation.SUGGESTION))
    assertTrue(modal.showSuggestionsSheet)
  }

  @Test
  fun diaryEntryCanBeCreatedAndFailureKeepsDraftState() = runBlocking {
    val workId = addBook()
    val vm = DiaryViewModel(workId, diaryRepo, libraryRepo)
    val collecting = async { vm.uiState.first { it is DiaryUiState.Loaded } }
    assertNotNull(withTimeout(5_000) { collecting.await() })
    val result = CompletableDeferred<Boolean>()
    vm.addEntry("Uma reflexão") { result.complete(it) }
    assertTrue(withTimeout(5_000) { result.await() })
    val entries = diaryRepo.observeEntriesForWork(workId).first()
    assertEquals(listOf("Uma reflexão"), entries.map { it.content })

    val failingDiary =
      object : DiaryRepository by diaryRepo {
        override suspend fun addEntry(content: String, workId: Long): Long {
          throw IllegalStateException("boom")
        }
      }
    val failingVm = DiaryViewModel(workId, failingDiary, libraryRepo)
    val collectingFailure = async { failingVm.uiState.first { it is DiaryUiState.Loaded } }
    assertNotNull(withTimeout(5_000) { collectingFailure.await() })
    val failure = CompletableDeferred<Boolean>()
    failingVm.addEntry("Não perder") { failure.complete(it) }
    assertFalse(withTimeout(5_000) { failure.await() })
    val failedState =
      withTimeout(5_000) {
        failingVm.uiState.first {
          it is DiaryUiState.Loaded && it.saveFailed && !it.isSaving
        } as DiaryUiState.Loaded
      }
    assertTrue(failedState.saveFailed)
  }
}
