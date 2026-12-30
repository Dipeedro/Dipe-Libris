package com.example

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
import com.example.core.data.local.db.DipeLibrisDatabase
import com.example.core.data.local.db.EditionEntity
import com.example.core.data.local.db.WorkEntity
import com.example.core.data.local.media.CoverStorageManager
import com.example.core.data.repository.DefaultMetadataUpdateRepository
import com.example.core.data.repository.RoomLibraryRepository
import com.example.core.model.CandidateContributor
import com.example.core.model.ContributorRole
import com.example.core.model.MetadataSource
import com.example.core.model.ProviderOutcomeState
import com.example.core.model.SearchEditionCandidate
import com.example.core.model.SourceQueryStatus
import com.example.core.model.SynopsisCandidate
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MissingSynopsisComplementTest {
  private lateinit var db: DipeLibrisDatabase
  private lateinit var libraryRepo: RoomLibraryRepository

  private class NoOpCover : CoverStorageManager {
    override suspend fun importCoverFromUri(sourceUri: Uri): String? = null
    override suspend fun downloadAndImportCover(imageUrl: String): String? = null
    override suspend fun deleteCoverIfManaged(coverUri: String?) {}
  }

  private class CountingAdapter(
    override val source: MetadataSource,
    private val candidates: List<SearchEditionCandidate> = emptyList(),
    private val outcome: ProviderOutcomeState = ProviderOutcomeState.SUCCESS,
    private val onSearch: suspend () -> Unit = {},
  ) : BibliographicSourceAdapter {
    var calls = 0
    override suspend fun searchByIsbn(isbn13: String?, isbn10: String?, rawIsbn: String): SourceAdapterResult {
      calls++; onSearch()
      return SourceAdapterResult(SourceQueryStatus(source, outcome, candidates.size), candidates)
    }
    override suspend fun searchByQuery(query: String): SourceAdapterResult {
      calls++; onSearch()
      return SourceAdapterResult(SourceQueryStatus(source, outcome, candidates.size), candidates)
    }
  }

  @Before fun setUp() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    db = Room.inMemoryDatabaseBuilder(context, DipeLibrisDatabase::class.java)
      .addCallback(DipeLibrisDatabase.SEED_CALLBACK).allowMainThreadQueries().build()
    DipeLibrisDatabase.seedDefaultGenres(db.openHelper.writableDatabase)
    libraryRepo = RoomLibraryRepository(
      bookDao = db.bookDao(), shelfDao = db.shelfDao(), editionDao = db.editionDao(),
      copyDao = db.copyDao(), readingJourneyDao = db.readingJourneyDao(), database = db,
      coverStorageManager = NoOpCover(), genreDao = db.genreDao(),
      contributorDao = db.contributorDao(), metadataSuggestionDao = db.metadataSuggestionDao(),
    )
  }

  @After fun tearDown() { db.close() }

  private fun candidate(text: String = "Uma sinopse externa suficientemente longa para passar pelo seletor existente do Libris.") =
    SearchEditionCandidate(
      candidateId = "cand", workTitle = "Livro", subtitle = "Não deve sugerir",
      contributors = listOf(CandidateContributor("Autora", ContributorRole.AUTHOR)),
      publisher = "Não deve sugerir", isbn13 = "9788535914849", language = "pt",
      synopsisCandidates = listOf(SynopsisCandidate(text, "pt", MetadataSource.OPEN_LIBRARY)),
      sources = listOf(MetadataSource.OPEN_LIBRARY),
    )

  private suspend fun work(
    synopsis: String?,
    customized: Boolean = false,
    mask: Long = 0L,
  ): Long {
    val id = db.bookDao().insertWork(
      WorkEntity(title = "Livro", author = "Autora", activeSynopsis = synopsis,
        isSynopsisCustomized = customized, userEditedMask = mask)
    )
    db.editionDao().insertEdition(
      EditionEntity(workId = id, isbn13 = "9788535914849", language = "pt", isPrimary = true)
    )
    return id
  }

  private fun repo(open: CountingAdapter): DefaultMetadataUpdateRepository {
    val orchestrator = HybridSearchOrchestrator(
      openLibraryAdapter = open,
      googleBooksAdapter = CountingAdapter(MetadataSource.GOOGLE_BOOKS, outcome = ProviderOutcomeState.ERROR),
      crossrefAdapter = CountingAdapter(MetadataSource.CROSSREF),
      wikidataAdapter = CountingAdapter(MetadataSource.WIKIDATA),
      brasilApiAdapter = CountingAdapter(MetadataSource.BRASIL_API),
      connectivityChecker = object : ConnectivityChecker { override fun isOnline() = true },
      searchCacheDao = db.searchCacheDao(), editionDao = db.editionDao(),
      bookDao = db.bookDao(), libraryRepository = libraryRepo,
    )
    return DefaultMetadataUpdateRepository(
      libraryRepository = libraryRepo, orchestrator = orchestrator,
      suggestionDao = db.metadataSuggestionDao(), bookDao = db.bookDao(),
      editionDao = db.editionDao(), coverStorageManager = NoOpCover(), database = db,
    )
  }

  @Test fun absentSynopsisCreatesOnlyPendingSynopsisSuggestion() = runBlocking {
    for (synopsis in listOf<String?>(null, "", "  \n\t ")) {
      val adapter = CountingAdapter(MetadataSource.OPEN_LIBRARY, listOf(candidate()))
      val id = work(synopsis)
      assertEquals(1, repo(adapter).checkMissingSynopsisForWork(id, "pt"))
      assertTrue(adapter.calls > 0)
      val detail = libraryRepo.observeBookDetail(id).first()!!
      assertEquals(synopsis, detail.work.activeSynopsis)
      assertEquals(1, detail.pendingSuggestions.size)
      val suggestion = detail.pendingSuggestions.single()
      assertEquals(MetadataDiffAnalyzer.FIELD_SYNOPSIS, suggestion.fieldName)
      assertEquals(MetadataSource.OPEN_LIBRARY.displayName, suggestion.sourceName)
    }
  }

  @Test fun anyExistingSynopsisOrProtectionNeverQueries() = runBlocking {
    val cases = listOf(
      Triple("Curta.", false, 0L),
      Triple("Uma sinopse normal já cadastrada na obra.", false, 0L),
      Triple(null, true, 0L),
      Triple(null, false, WorkEditMask.SYNOPSIS),
    )
    for ((synopsis, customized, mask) in cases) {
      val adapter = CountingAdapter(MetadataSource.OPEN_LIBRARY, listOf(candidate()))
      val id = work(synopsis, customized, mask)
      assertEquals(0, repo(adapter).checkMissingSynopsisForWork(id, "pt"))
      assertEquals(0, adapter.calls)
      assertTrue(libraryRepo.observeBookDetail(id).first()!!.pendingSuggestions.isEmpty())
    }
  }

  @Test fun noValidCandidateLeavesWorkUnchangedAndDoesNotRepeat() = runBlocking {
    val adapter = CountingAdapter(MetadataSource.OPEN_LIBRARY, listOf(candidate("curta")))
    val id = work(null)
    val repository = repo(adapter)
    assertEquals(0, repository.checkMissingSynopsisForWork(id, "pt"))
    val calls = adapter.calls
    assertEquals(0, repository.checkMissingSynopsisForWork(id, "pt"))
    assertEquals(calls, adapter.calls)
    val detail = libraryRepo.observeBookDetail(id).first()!!
    assertEquals(null, detail.work.activeSynopsis)
    assertTrue(detail.pendingSuggestions.isEmpty())
  }

  @Test fun synopsisFilledDuringSearchDiscardsResult() = runBlocking {
    val id = work(null)
    val adapter = CountingAdapter(MetadataSource.OPEN_LIBRARY, listOf(candidate())) {
      val current = db.bookDao().getWorkById(id)!!
      db.bookDao().updateWork(current.copy(activeSynopsis = "Preenchida durante a consulta."))
    }
    assertEquals(0, repo(adapter).checkMissingSynopsisForWork(id, "pt"))
    val detail = libraryRepo.observeBookDetail(id).first()!!
    assertEquals("Preenchida durante a consulta.", detail.work.activeSynopsis)
    assertTrue(detail.pendingSuggestions.isEmpty())
  }

  @Test fun concurrentCallsQueryOnceAndProviderFailureIsTolerated() = runBlocking {
    val adapter = CountingAdapter(MetadataSource.OPEN_LIBRARY, listOf(candidate()))
    val id = work(null)
    val repository = repo(adapter)
    val first = async { repository.checkMissingSynopsisForWork(id, "pt") }
    val second = async { repository.checkMissingSynopsisForWork(id, "pt") }
    assertEquals(1, first.await() + second.await())
    assertEquals(1, adapter.calls)
    assertFalse(libraryRepo.observeBookDetail(id).first()!!.pendingSuggestions.isEmpty())
  }
}
