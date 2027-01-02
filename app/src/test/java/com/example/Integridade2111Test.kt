package com.example

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.bibliographic.domain.HybridSearchOrchestrator
import com.example.core.bibliographic.domain.MetadataDiffAnalyzer
import com.example.core.bibliographic.network.BibliographicSourceAdapter
import com.example.core.bibliographic.network.ConnectivityChecker
import com.example.core.bibliographic.network.SourceAdapterResult
import com.example.core.data.local.db.ContributorEntity
import com.example.core.data.local.db.DipeLibrisDatabase
import com.example.core.data.local.db.EditionEntity
import com.example.core.data.local.db.MetadataSuggestionEntity
import com.example.core.data.local.db.WorkEntity
import com.example.core.data.local.media.CoverStorageManager
import com.example.core.data.local.media.CoverUpgradeCoordinator
import com.example.core.data.local.preferences.DataStorePreferencesRepository
import com.example.core.data.repository.ContributorIdentityRepository
import com.example.core.data.repository.DefaultMetadataUpdateRepository
import com.example.core.data.repository.IdentityAssociationOutcome
import com.example.core.data.repository.RoomLibraryRepository
import com.example.core.model.CandidateContributor
import com.example.core.model.ContributorRole
import com.example.core.model.CoverCandidate
import com.example.core.model.MetadataSource
import com.example.core.model.MetadataSuggestionScope
import com.example.core.model.MetadataSuggestionStatus
import com.example.core.model.ProviderOutcomeState
import com.example.core.model.ReadingStatus
import com.example.core.model.SearchEditionCandidate
import com.example.core.model.SourceQueryStatus
import com.example.core.model.SynopsisCandidate
import com.example.feature.author.toAuthorPresentation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Auditoria 2 integrity (2.11.1): lateral paths respect the strong
 * match, name/evidence guards are strict, split OLID/QID identity has
 * an explicit resolution, confirming never hides pre-existing
 * duplication, and malformed stored identifiers are never laundered.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Integridade2111Test {

  private lateinit var db: DipeLibrisDatabase
  private lateinit var libraryRepo: RoomLibraryRepository
  private lateinit var identityRepo: ContributorIdentityRepository
  private lateinit var context: Context

  private class RecordingCover : CoverStorageManager {
    val downloads = mutableListOf<List<String>>()
    val deleted = mutableListOf<String?>()

    override suspend fun importCoverFromUri(sourceUri: Uri): String? = null

    override suspend fun downloadAndImportCover(imageUrl: String): String? = null

    override suspend fun downloadBestAvailableCover(
      imageUrls: List<String>,
      minPreferredWidth: Int,
    ): String? {
      downloads += imageUrls
      return "/tmp/upgraded.jpg"
    }

    override suspend fun getLocalCoverDimensions(coverUri: String?): Pair<Int, Int>? =
      when (coverUri) {
        "/tmp/upgraded.jpg" -> 800 to 1200
        else -> 100 to 150
      }

    override suspend fun deleteCoverIfManaged(coverUri: String?) {
      deleted += coverUri
    }
  }

  private class FakeAdapter(
    override val source: MetadataSource,
    private val candidates: List<SearchEditionCandidate> = emptyList(),
  ) : BibliographicSourceAdapter {
    override suspend fun searchByIsbn(
      isbn13: String?,
      isbn10: String?,
      rawIsbn: String,
    ): SourceAdapterResult =
      SourceAdapterResult(SourceQueryStatus(source, ProviderOutcomeState.SUCCESS, candidates.size), candidates)

    override suspend fun searchByQuery(query: String): SourceAdapterResult =
      SourceAdapterResult(SourceQueryStatus(source, ProviderOutcomeState.SUCCESS, candidates.size), candidates)
  }

  @Before
  fun setUp() {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    context = ApplicationProvider.getApplicationContext()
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
        coverStorageManager = RecordingCover(),
        genreDao = db.genreDao(),
        contributorDao = db.contributorDao(),
        metadataSuggestionDao = db.metadataSuggestionDao(),
      )
    identityRepo = ContributorIdentityRepository(db.contributorDao(), db)
    context.getSharedPreferences("dipe_cover_upgrade_prefs", Context.MODE_PRIVATE)
      .edit().clear().commit()
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
    db.close()
  }

  private fun orchestrator(candidates: List<SearchEditionCandidate>): HybridSearchOrchestrator =
    HybridSearchOrchestrator(
      openLibraryAdapter = FakeAdapter(MetadataSource.OPEN_LIBRARY, candidates),
      googleBooksAdapter = FakeAdapter(MetadataSource.GOOGLE_BOOKS),
      crossrefAdapter = FakeAdapter(MetadataSource.CROSSREF),
      wikidataAdapter = FakeAdapter(MetadataSource.WIKIDATA),
      brasilApiAdapter = FakeAdapter(MetadataSource.BRASIL_API),
      connectivityChecker = object : ConnectivityChecker {
        override fun isOnline() = true
      },
      searchCacheDao = db.searchCacheDao(),
      editionDao = db.editionDao(),
      bookDao = db.bookDao(),
      libraryRepository = libraryRepo,
    )

  private fun metadataRepo(candidates: List<SearchEditionCandidate>) =
    DefaultMetadataUpdateRepository(
      libraryRepository = libraryRepo,
      orchestrator = orchestrator(candidates),
      suggestionDao = db.metadataSuggestionDao(),
      bookDao = db.bookDao(),
      editionDao = db.editionDao(),
      coverStorageManager = RecordingCover(),
      database = db,
    )

  private fun candidate(
    title: String = "Dom Casmurro",
    author: String = "Machado de Assis",
    isbn13: String? = null,
    publisher: String? = "Editora Sugerida",
    synopsis: String? = null,
    coverUrl: String? = null,
  ) =
    SearchEditionCandidate(
      candidateId = title + author + (isbn13 ?: ""),
      workTitle = title,
      contributors = listOf(CandidateContributor(author, ContributorRole.AUTHOR)),
      publisher = publisher,
      publicationYear = 2001,
      totalPages = 300,
      isbn13 = isbn13,
      language = "pt",
      coverCandidates =
        coverUrl?.let {
          listOf(CoverCandidate(it, MetadataSource.OPEN_LIBRARY, matchesIsbn = false))
        } ?: emptyList(),
      synopsisCandidates =
        synopsis?.let {
          listOf(SynopsisCandidate(it, "pt", MetadataSource.OPEN_LIBRARY))
        } ?: emptyList(),
      sources = listOf(MetadataSource.OPEN_LIBRARY),
      reliabilityScore = 90,
    )

  @Test
  fun coverUpgradeWithoutStrongMatchNeverWritesOrDeletes() = runBlocking {
    // Edition without ISBN + wrong-author candidate, and edition with
    // ISBN + different-ISBN candidate: neither may feed the upgrade.
    val noIsbnWork =
      db.bookDao().insertWork(WorkEntity(title = "Dom Casmurro", author = "Machado de Assis"))
    val noIsbnEdition =
      db.editionDao().insertEdition(
        EditionEntity(workId = noIsbnWork, coverUri = "/tmp/low-a.jpg", language = "pt", isPrimary = true)
      )
    val isbnWork =
      db.bookDao().insertWork(WorkEntity(title = "Dom Casmurro", author = "Machado de Assis"))
    val isbnEdition =
      db.editionDao().insertEdition(
        EditionEntity(
          workId = isbnWork,
          isbn13 = "9788535914849",
          coverUri = "/tmp/low-b.jpg",
          language = "pt",
          isPrimary = true,
        )
      )
    val weak =
      candidate(
        author = "Outra Pessoa",
        isbn13 = "9788508044818",
        coverUrl = "https://example.com/other-edition.jpg",
      )
    val cover = RecordingCover()
    val coordinator =
      CoverUpgradeCoordinator(
        context = context,
        bookDao = db.bookDao(),
        editionDao = db.editionDao(),
        coverStorageManager = cover,
        orchestrator = orchestrator(listOf(weak)),
        preferencesRepository = DataStorePreferencesRepository(context),
        connectivityChecker = object : ConnectivityChecker {
          override fun isOnline() = true
        },
      )

    coordinator.upgradeLowResCoversIfNeeded()

    assertTrue("weak candidate must not even download", cover.downloads.isEmpty())
    assertTrue("nothing may be deleted", cover.deleted.isEmpty())
    assertEquals("/tmp/low-a.jpg", db.editionDao().getEditionById(noIsbnEdition)!!.coverUri)
    assertEquals("/tmp/low-b.jpg", db.editionDao().getEditionById(isbnEdition)!!.coverUri)
  }

  @Test
  fun automaticSynopsisRequiresStrongMatch() = runBlocking {
    val workId =
      db.bookDao().insertWork(WorkEntity(title = "Dom Casmurro", author = "Machado de Assis"))
    db.editionDao().insertEdition(
      EditionEntity(workId = workId, language = "pt", isPrimary = true)
    )
    val synopsis =
      "Uma sinopse externa suficientemente longa para passar pelo seletor existente do Libris."

    val weakRepo =
      metadataRepo(listOf(candidate(author = "Outra Pessoa", synopsis = synopsis)))
    assertEquals(0, weakRepo.checkMissingSynopsisForWork(workId, "pt"))
    assertTrue(libraryRepo.observeBookDetail(workId).first()!!.pendingSuggestions.isEmpty())

    val strongRepo = metadataRepo(listOf(candidate(synopsis = synopsis)))
    assertEquals(1, strongRepo.checkMissingSynopsisForWork(workId, "pt"))
    val pending = libraryRepo.observeBookDetail(workId).first()!!.pendingSuggestions
    assertEquals(1, pending.size)
    assertTrue(MetadataDiffAnalyzer.hasStrongProvenance(pending.single().reason))
  }

  @Test
  fun legacyPendingSuggestionIsRevalidatedBeforeAccept() = runBlocking {
    val workId =
      libraryRepo.addBook(
        title = "Dom Casmurro",
        author = "Machado de Assis",
        totalPages = 256,
        publicationYear = 1899,
        editionNote = "Editora",
        status = ReadingStatus.UNREAD,
      )
    val editionId = db.editionDao().getEditionsForWork(workId).single().id
    // Pre-2.11 pending row: no strong-match provenance in the reason.
    db.metadataSuggestionDao().insertSuggestions(
      listOf(
        MetadataSuggestionEntity(
          workId = workId,
          editionId = editionId,
          scope = MetadataSuggestionScope.EDITION,
          fieldName = MetadataDiffAnalyzer.FIELD_PUBLISHER,
          currentValue = "Editora",
          suggestedValue = "Editora Sugerida",
          sourceName = "Teste",
          reason = MetadataDiffAnalyzer.REASON_MISSING_FIELD,
        )
      )
    )
    val suggestionId = db.metadataSuggestionDao().getAllForWork(workId).single().id

    // A weak candidate providing the value proves nothing.
    val weakRepo = metadataRepo(listOf(candidate(author = "Outra Pessoa")))
    weakRepo.acceptSuggestion(suggestionId)
    assertEquals("Editora", db.editionDao().getEditionById(editionId)!!.publisherOrNote)
    assertEquals(
      MetadataSuggestionStatus.PENDING,
      db.metadataSuggestionDao().getById(suggestionId)!!.status,
    )

    // A fresh strong candidate providing the exact value revalidates it.
    val strongRepo = metadataRepo(listOf(candidate()))
    strongRepo.acceptSuggestion(suggestionId)
    assertEquals(
      "Editora Sugerida",
      db.editionDao().getEditionById(editionId)!!.publisherOrNote,
    )
    assertEquals(
      MetadataSuggestionStatus.ACCEPTED,
      db.metadataSuggestionDao().getById(suggestionId)!!.status,
    )
  }

  @Test
  fun similarNamesNeverCarryConfirmedIdentity() = runBlocking {
    val cases =
      listOf(
        "Paulo Coelho" to "Paula Coelho",
        "Ana Costa" to "Ana Costa Lima",
        "J. Silva" to "João Silva",
        "Machado de Assiz" to "Machado de Assis",
      )
    for ((originalName, newName) in cases) {
      val workId =
        libraryRepo.addBook(
          title = "Livro $originalName",
          author = originalName,
          totalPages = 100,
          publicationYear = 2000,
          editionNote = "Editora",
          status = ReadingStatus.UNREAD,
        )
      val original = db.contributorDao().getContributorsForWork(workId).single()
      db.contributorDao().updateContributorExternalIds(
        original.contributorId,
        """{"openlibrary_author":"OL123A","wikidata_author":"Q123"}""",
      )
      db.contributorDao().updateContributorIdentityState(
        original.contributorId,
        ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
      )

      libraryRepo.updateWorkMetadata(workId, "Livro $originalName", newName)

      val linked = db.contributorDao().getContributorsForWork(workId).single()
      assertEquals(newName, linked.name)
      assertNotEquals(
        "$originalName -> $newName must mint a new row",
        original.contributorId,
        linked.contributorId,
      )
      val newRow = db.contributorDao().getContributorById(linked.contributorId)!!
      assertEquals(ContributorEntity.IDENTITY_UNRESOLVED, newRow.identityResolutionState)
      assertTrue(newRow.externalIdsJson.isNullOrBlank())
      val oldRow = db.contributorDao().getContributorById(original.contributorId)!!
      assertEquals(originalName, oldRow.name)
      assertEquals(
        ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
        oldRow.identityResolutionState,
      )
    }
  }

  @Test
  fun complementaryOlidQidGroupsUniteOnlyByExplicitAssociation() = runBlocking {
    val olidId =
      db.contributorDao().insertContributor(
        ContributorEntity(
          name = "Machado de Assis",
          normalizedName = "machado de assis",
          externalIdsJson = """{"openlibrary_author":"OL123A"}""",
          identityResolutionState = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
        )
      )
    val qidId =
      db.contributorDao().insertContributor(
        ContributorEntity(
          name = "Machado de Assis",
          normalizedName = "machado de assis",
          externalIdsJson = """{"wikidata_author":"Q123"}""",
          identityResolutionState = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
        )
      )

    // Offered as an explicit candidate, never united by name alone.
    // The OLID-only profile is confirmed but incomplete, which is
    // what keeps the identify action reachable for this resolution.
    assertTrue(
      !db.contributorDao().getContributorById(olidId)!!
        .toAuthorPresentation().hasCompleteExternalIdentity
    )
    assertTrue(identityRepo.localCandidatesFor(olidId).any { it.canonical.id == qidId })
    assertNull(db.contributorDao().getContributorById(qidId)!!.canonicalContributorId)

    val result = identityRepo.associateLocal(olidId, qidId)
    assertEquals(IdentityAssociationOutcome.ASSOCIATED, result.outcome)
    assertEquals(olidId, identityRepo.canonicalIdOf(qidId))
    val canonical = db.contributorDao().getContributorById(olidId)!!
    assertTrue(canonical.externalIdsJson!!.contains("OL123A"))
    assertTrue(canonical.externalIdsJson!!.contains("Q123"))
    assertEquals(
      ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
      canonical.identityResolutionState,
    )
    assertNull(db.contributorDao().getContributorById(qidId)!!.externalIdsJson)
  }

  @Test
  fun invertedNameIsOfferedForExplicitAssociation() = runBlocking {
    val first =
      db.contributorDao().insertContributor(
        ContributorEntity(
          name = "J. K. Rowling",
          normalizedName = "j k rowling",
          externalIdsJson = """{"openlibrary_author":"OL23919A"}""",
          identityResolutionState = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
        )
      )
    val second =
      db.contributorDao().insertContributor(
        ContributorEntity(
          name = "Rowling, J. K.",
          normalizedName = "rowling j k",
          externalIdsJson = """{"wikidata_author":"Q34660"}""",
          identityResolutionState = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
        )
      )
    assertTrue(identityRepo.localCandidatesFor(first).any { it.canonical.id == second })
    val result = identityRepo.associateLocal(first, second)
    assertEquals(IdentityAssociationOutcome.ASSOCIATED, result.outcome)
    assertEquals(first, identityRepo.canonicalIdOf(second))
  }

  @Test
  fun sameSourceConflictStillRefusesAssociation() = runBlocking {
    val first =
      db.contributorDao().insertContributor(
        ContributorEntity(
          name = "Autora",
          normalizedName = "autora",
          externalIdsJson = """{"openlibrary_author":"OL1A","wikidata_author":"Q1"}""",
          identityResolutionState = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
        )
      )
    val second =
      db.contributorDao().insertContributor(
        ContributorEntity(
          name = "Autora",
          normalizedName = "autora",
          externalIdsJson = """{"openlibrary_author":"OL2A"}""",
          identityResolutionState = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
        )
      )
    val result = identityRepo.associateLocal(first, second)
    assertEquals(IdentityAssociationOutcome.CONFLICT_EXTERNAL_IDS, result.outcome)
    assertNull(db.contributorDao().getContributorById(first)!!.canonicalContributorId)
    assertNull(db.contributorDao().getContributorById(second)!!.canonicalContributorId)
    assertTrue(
      db.contributorDao().getContributorById(second)!!.externalIdsJson!!.contains("OL2A")
    )
  }

  @Test
  fun confirmingNeverHidesPreExistingDuplication() = runBlocking {
    val duplicatedOlid = """{"openlibrary_author":"OL123A"}"""
    val conflictedId =
      db.contributorDao().insertContributor(
        ContributorEntity(
          name = "Machado de Assis",
          normalizedName = "machado de assis",
          externalIdsJson = duplicatedOlid,
          identityResolutionState = ContributorEntity.IDENTITY_CONFLICT,
        )
      )
    val otherOwnerId =
      db.contributorDao().insertContributor(
        ContributorEntity(
          name = "Outro Machado",
          normalizedName = "outro machado",
          externalIdsJson = duplicatedOlid,
          identityResolutionState = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
        )
      )

    // A free QID must not clear the conflict while OL123A is duplicated.
    val result = identityRepo.confirmExternalIdentity(conflictedId, null, "Q999")
    assertEquals(IdentityAssociationOutcome.CONFLICT_EXTERNAL_IDS, result.outcome)
    assertEquals(setOf(conflictedId, otherOwnerId), result.existingOwnerIds.toSet())
    val row = db.contributorDao().getContributorById(conflictedId)!!
    assertEquals(ContributorEntity.IDENTITY_CONFLICT, row.identityResolutionState)
    assertEquals(duplicatedOlid, row.externalIdsJson)
  }

  @Test
  fun malformedStoredIdIsCleanedNeverLaundered() = runBlocking {
    val malformedId =
      db.contributorDao().insertContributor(
        ContributorEntity(
          name = "Autora Antiga",
          normalizedName = "autora antiga",
          externalIdsJson = """{"openlibrary_author":"not-an-olid"}""",
          identityResolutionState = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
        )
      )
    // Presented as unresolved, so identification is offered again.
    val presentation = db.contributorDao().getContributorById(malformedId)!!.toAuthorPresentation()
    assertEquals(ContributorEntity.IDENTITY_UNRESOLVED, presentation.identityState)

    // Explicit confirmation with a valid id cleans the malformed entry.
    val result = identityRepo.confirmExternalIdentity(malformedId, null, "Q123")
    assertEquals(IdentityAssociationOutcome.CONFIRMED, result.outcome)
    val row = db.contributorDao().getContributorById(malformedId)!!
    assertEquals(ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL, row.identityResolutionState)
    assertTrue(row.externalIdsJson!!.contains("Q123"))
    assertTrue(!row.externalIdsJson!!.contains("not-an-olid"))

    // Association also cleans instead of promoting the malformed entry.
    val malformedOnlyId =
      db.contributorDao().insertContributor(
        ContributorEntity(
          name = "Outra Antiga",
          normalizedName = "outra antiga",
          externalIdsJson = """{"wikidata_author":"banana"}""",
          identityResolutionState = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
        )
      )
    val unresolvedId =
      db.contributorDao().insertContributor(
        ContributorEntity(name = "Outra Antiga", normalizedName = "outra antiga")
      )
    val associated = identityRepo.associateLocal(unresolvedId, malformedOnlyId)
    assertEquals(IdentityAssociationOutcome.ASSOCIATED, associated.outcome)
    val canonical = db.contributorDao().getContributorById(unresolvedId)!!
    assertEquals(ContributorEntity.IDENTITY_UNRESOLVED, canonical.identityResolutionState)
    assertTrue(canonical.externalIdsJson.isNullOrBlank())
    assertNull(db.contributorDao().getContributorById(malformedOnlyId)!!.externalIdsJson)
  }
}
