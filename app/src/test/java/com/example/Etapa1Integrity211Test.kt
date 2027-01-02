package com.example

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.bibliographic.domain.EditionIdentityEngine
import com.example.core.bibliographic.domain.MetadataDiffAnalyzer
import com.example.core.data.local.db.ContributionLinkEntity
import com.example.core.data.local.db.ContributorEntity
import com.example.core.data.local.db.DipeLibrisDatabase
import com.example.core.data.local.media.CoverStorageManager
import com.example.core.data.repository.ContributorIdentityRepository
import com.example.core.data.repository.IdentityAssociationOutcome
import com.example.core.data.repository.RoomLibraryRepository
import com.example.core.model.BookDetailAggregate
import com.example.core.model.BookReviewSubmission
import com.example.core.model.CandidateContributor
import com.example.core.model.ContributorRole
import com.example.core.model.Edition
import com.example.core.model.EditionWithBookCopies
import com.example.core.model.MetadataSource
import com.example.core.model.ReadingStatus
import com.example.core.model.SearchEditionCandidate
import com.example.core.model.Work
import kotlinx.coroutines.Dispatchers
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
 * Etapa 1 integrity (2.11.0): identity never transfers by position or
 * name, suggestions require a strong match, ISBN edits stick, malformed
 * identifiers never confirm, and CONFLICT has an explicit exit.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Etapa1Integrity211Test {

  private lateinit var db: DipeLibrisDatabase
  private lateinit var libraryRepo: RoomLibraryRepository
  private lateinit var identityRepo: ContributorIdentityRepository

  private class NoOpCover : CoverStorageManager {
    override suspend fun importCoverFromUri(sourceUri: Uri): String? = null
    override suspend fun downloadAndImportCover(imageUrl: String): String? = null
    override suspend fun deleteCoverIfManaged(coverUri: String?) {}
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
    identityRepo = ContributorIdentityRepository(db.contributorDao(), db)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
    db.close()
  }

  private suspend fun addBook(title: String = "Dom Casmurro", author: String): Long =
    libraryRepo.addBook(
      title = title,
      author = author,
      totalPages = 256,
      publicationYear = 1899,
      editionNote = "Garnier",
      status = ReadingStatus.UNREAD,
    )

  @Test
  fun renamingConfirmedAuthorToAnotherPersonDoesNotTransferIdentity() = runBlocking {
    val workId = addBook(author = "Machado de Assis")
    val original = db.contributorDao().getContributorsForWork(workId).single()
    db.contributorDao().updateContributorExternalIds(
      original.contributorId,
      """{"openlibrary_author":"OL123A","wikidata_author":"Q123"}""",
    )
    db.contributorDao().updateContributorIdentityState(
      original.contributorId,
      ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
    )

    libraryRepo.updateWorkMetadata(workId, "Dom Casmurro", "Clarice Lispector")

    val linked = db.contributorDao().getContributorsForWork(workId).single()
    assertEquals("Clarice Lispector", linked.name)
    assertNotEquals(original.contributorId, linked.contributorId)
    val newRow = db.contributorDao().getContributorById(linked.contributorId)!!
    assertEquals(ContributorEntity.IDENTITY_UNRESOLVED, newRow.identityResolutionState)
    assertTrue(newRow.externalIdsJson.isNullOrBlank())
    val oldRow = db.contributorDao().getContributorById(original.contributorId)!!
    assertEquals("Machado de Assis", oldRow.name)
    assertEquals(ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL, oldRow.identityResolutionState)
  }

  @Test
  fun spellingCorrectionKeepsConfirmedAuthorRow() = runBlocking {
    // Since 2.11.1 only case/accent/punctuation corrections keep an
    // asset-carrying row; a different spelling is a different name.
    val workId = addBook(author = "Machado de Assis")
    val original = db.contributorDao().getContributorsForWork(workId).single()
    db.contributorDao().updateContributorExternalIds(
      original.contributorId,
      """{"openlibrary_author":"OL123A"}""",
    )
    db.contributorDao().updateContributorIdentityState(
      original.contributorId,
      ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
    )

    libraryRepo.updateWorkMetadata(workId, "Dom Casmurro", "MACHADO DE ASSÍS")

    val linked = db.contributorDao().getContributorsForWork(workId).single()
    assertEquals(original.contributorId, linked.contributorId)
    assertEquals("MACHADO DE ASSÍS", linked.name)
  }

  @Test
  fun removingLastCoAuthorDeletesLinkAndPreservesOrganizer() = runBlocking {
    val workId = addBook(author = "Autor Um, Autor Dois")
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

    libraryRepo.updateWorkMetadata(workId, "Dom Casmurro", "Autor Um")

    val links = db.contributorDao().getContributorsForWork(workId)
    assertTrue(links.none { it.role == ContributorRole.CO_AUTHOR })
    assertTrue(links.any { it.name == "Autor Um" && it.role == ContributorRole.AUTHOR })
    assertTrue(links.any { it.contributorId == organizerId })
  }

  @Test
  fun malformedExternalIdsNeverConfirmIdentity() = runBlocking {
    val workId =
      libraryRepo.saveBookFromReview(
        BookReviewSubmission(
          title = "Livro",
          contributors =
            listOf(
              CandidateContributor(
                name = "Autora",
                role = ContributorRole.AUTHOR,
                externalIds =
                  mapOf(
                    CandidateContributor.KEY_OPENLIBRARY_AUTHOR to "not-an-olid",
                    CandidateContributor.KEY_WIKIDATA_AUTHOR to "banana",
                  ),
              )
            ),
        )
      )
    val linked = db.contributorDao().getContributorsForWork(workId).single()
    val row = db.contributorDao().getContributorById(linked.contributorId)!!
    assertEquals(ContributorEntity.IDENTITY_UNRESOLVED, row.identityResolutionState)
    assertTrue(row.externalIdsJson.isNullOrBlank())
  }

  @Test
  fun editingAndClearingIsbnSticks() = runBlocking {
    val workId = addBook(author = "Machado de Assis")
    val editionEntity = db.editionDao().getEditionsForWork(workId).single()
    val edition =
      Edition(
        id = editionEntity.id,
        workId = workId,
        publisherOrNote = editionEntity.publisherOrNote,
        isbn = "9788535914849",
        isbn10 = null,
        isbn13 = null,
        isPrimary = true,
      )
    libraryRepo.updateEdition(edition)
    var stored = db.editionDao().getEditionById(editionEntity.id)!!
    assertEquals("9788535914849", stored.isbn13)

    libraryRepo.updateEdition(edition.copy(isbn = "9788508044818"))
    stored = db.editionDao().getEditionById(editionEntity.id)!!
    assertEquals("9788508044818", stored.isbn13)
    assertEquals("9788508044818", stored.isbn)

    libraryRepo.updateEdition(edition.copy(isbn = null, isbn10 = null, isbn13 = null))
    stored = db.editionDao().getEditionById(editionEntity.id)!!
    assertNull(stored.isbn)
    assertNull(stored.isbn10)
    assertNull(stored.isbn13)
  }

  private fun candidate(
    title: String,
    author: String,
    isbn13: String? = null,
    publisher: String? = "Editora Sugerida",
  ) =
    SearchEditionCandidate(
      candidateId = title + author,
      workTitle = title,
      contributors = listOf(CandidateContributor(author, ContributorRole.AUTHOR)),
      publisher = publisher,
      publicationYear = 2001,
      totalPages = 300,
      isbn13 = isbn13,
      language = "pt",
      sources = listOf(MetadataSource.OPEN_LIBRARY),
      reliabilityScore = 90,
    )

  private fun aggregate(editionIsbn13: String?): BookDetailAggregate =
    BookDetailAggregate(
      work = Work(id = 1L, title = "Dom Casmurro", author = "Machado de Assis"),
      editions =
        listOf(
          EditionWithBookCopies(
            edition =
              Edition(
                id = 10L,
                workId = 1L,
                publisherOrNote = null,
                isbn13 = editionIsbn13,
                language = "pt",
                isPrimary = true,
              ),
            copies = emptyList(),
          )
        ),
      activeJourney = null,
      journeys = emptyList(),
    )

  @Test
  fun suggestionsRequireStrongMatch() {
    // Edition has an ISBN and the candidate carries a different one:
    // another edition's data is never suggested.
    val differentIsbn =
      MetadataDiffAnalyzer.analyze(
        aggregate(editionIsbn13 = "9788535914849"),
        listOf(candidate("Dom Casmurro", "Machado de Assis", isbn13 = "9788508044818")),
        emptyList(),
      )
    assertTrue(differentIsbn.isEmpty())

    // Similar title, wrong author: no suggestion.
    val wrongAuthor =
      MetadataDiffAnalyzer.analyze(
        aggregate(editionIsbn13 = null),
        listOf(candidate("Dom Casmurro", "Outra Pessoa")),
        emptyList(),
      )
    assertTrue(wrongAuthor.isEmpty())

    // Exact title and author without ISBN: suggestion flows.
    val strong =
      MetadataDiffAnalyzer.analyze(
        aggregate(editionIsbn13 = null),
        listOf(candidate("Dom Casmurro", "Machado de Assis")),
        emptyList(),
      )
    assertTrue(strong.any { it.fieldName == MetadataDiffAnalyzer.FIELD_PUBLISHER })
  }

  @Test
  fun disjointContributorIdsAreNotMergedByName() {
    val withOlid =
      candidate("Dom Casmurro", "Machado de Assis").copy(
        contributors =
          listOf(
            CandidateContributor(
              name = "Machado de Assis",
              role = ContributorRole.AUTHOR,
              externalIds = mapOf(CandidateContributor.KEY_OPENLIBRARY_AUTHOR to "OL123A"),
            )
          )
      )
    val withQid =
      candidate("Dom Casmurro", "Machado de Assis").copy(
        contributors =
          listOf(
            CandidateContributor(
              name = "Machado de Assis",
              role = ContributorRole.AUTHOR,
              externalIds = mapOf(CandidateContributor.KEY_WIKIDATA_AUTHOR to "Q123"),
            )
          )
      )
    val merged =
      EditionIdentityEngine.consolidateEditions(
        withOlid,
        withQid,
        preferredLanguage = "pt",
        reliabilityScorer = { candidate, _ -> candidate.reliabilityScore },
        languageResolver = { _, _, _ ->
          EditionIdentityEngine.ConsolidatedLanguage(
            language = "pt",
            canonicalTag = "pt",
            tierRank = 0,
            confidenceName = "CONFIRMED",
            hasConflict = false,
          )
        },
        localizedTitleChecker = { false },
      )
    assertEquals(2, merged.contributors.size)
    assertTrue(
      merged.contributors.none {
        it.resolvedExternalIds.size > 1
      }
    )
  }

  @Test
  fun conflictHasExplicitExitThroughConfirmation() = runBlocking {
    val contributorId =
      db.contributorDao().insertContributor(
        ContributorEntity(
          name = "Machado de Assis",
          normalizedName = "machado de assis",
          externalIdsJson = """{"openlibrary_author":"OL123A"}""",
          identityResolutionState = ContributorEntity.IDENTITY_CONFLICT,
        )
      )
    val result =
      identityRepo.confirmExternalIdentity(contributorId, "OL123A", "Q123")
    assertEquals(IdentityAssociationOutcome.CONFIRMED, result.outcome)
    val row = db.contributorDao().getContributorById(contributorId)!!
    assertEquals(ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL, row.identityResolutionState)
  }

  @Test
  fun conflictedRowCanAssociateWithConfirmedGroup() = runBlocking {
    val confirmedId =
      db.contributorDao().insertContributor(
        ContributorEntity(
          name = "Machado de Assis",
          normalizedName = "machado de assis",
          externalIdsJson = """{"openlibrary_author":"OL123A"}""",
          identityResolutionState = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
        )
      )
    val conflictedId =
      db.contributorDao().insertContributor(
        ContributorEntity(
          name = "Machado de Assis",
          normalizedName = "machado de assis",
          identityResolutionState = ContributorEntity.IDENTITY_CONFLICT,
        )
      )
    val result = identityRepo.associateLocal(conflictedId, confirmedId)
    assertEquals(IdentityAssociationOutcome.ASSOCIATED, result.outcome)
    assertEquals(confirmedId, identityRepo.canonicalIdOf(conflictedId))
  }
}
