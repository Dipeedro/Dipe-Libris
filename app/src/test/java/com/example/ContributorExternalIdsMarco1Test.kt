package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.data.local.db.DipeLibrisDatabase
import com.example.core.data.repository.RoomLibraryRepository
import com.example.core.di.BookReviewMode
import com.example.core.di.ReviewDraftPayload
import com.example.core.model.BibliographicMath
import com.example.core.model.BookReviewSubmission
import com.example.core.model.CandidateContributor
import com.example.core.model.ContributorRole
import com.example.core.model.SearchEditionCandidate
import com.example.feature.library.buildInitialReviewState
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Marco 1: external author identifiers (Open Library OLID, Wikidata QID) must survive
 * candidate -> review -> persistence and land in contributors.externalIdsJson without
 * being erased, replaced, or transferred to another contributor.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ContributorExternalIdsMarco1Test {

  private lateinit var db: DipeLibrisDatabase
  private lateinit var repo: RoomLibraryRepository

  @Before
  fun setUp() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    db =
      Room.inMemoryDatabaseBuilder(context, DipeLibrisDatabase::class.java)
        .addCallback(DipeLibrisDatabase.SEED_CALLBACK)
        .allowMainThreadQueries()
        .build()
    DipeLibrisDatabase.seedDefaultGenres(db.openHelper.writableDatabase)
    repo =
      RoomLibraryRepository(
        bookDao = db.bookDao(),
        shelfDao = db.shelfDao(),
        editionDao = db.editionDao(),
        copyDao = db.copyDao(),
        readingJourneyDao = db.readingJourneyDao(),
        database = db,
        genreDao = db.genreDao(),
        contributorDao = db.contributorDao(),
        metadataSuggestionDao = db.metadataSuggestionDao(),
      )
  }

  @After
  fun tearDown() {
    db.close()
  }

  private suspend fun storedIds(name: String): Map<String, String> {
    val row =
      db.contributorDao().findByNormalizedName(BibliographicMath.normalizeText(name))
        ?: return emptyMap()
    val raw = row.externalIdsJson ?: return emptyMap()
    return Json.decodeFromString<Map<String, String>>(raw)
  }

  private fun submission(title: String, contributors: List<CandidateContributor>) =
    BookReviewSubmission(title = title, contributors = contributors)

  @Test
  fun openLibraryAndWikidataIdsSurviveReviewAndPersistence() = runBlocking {
    // A + B: both identifiers arrive on the candidate, cross the review state and
    // are persisted on the contributor row.
    val candidate =
      SearchEditionCandidate(
        candidateId = "cand_ids",
        workTitle = "Dom Casmurro",
        contributors =
          listOf(
            CandidateContributor(
              name = "Machado de Assis",
              role = ContributorRole.AUTHOR,
              externalId = "/authors/OL123456A",
              externalIds =
                mapOf(
                  CandidateContributor.KEY_OPENLIBRARY_AUTHOR to "OL123456A",
                  CandidateContributor.KEY_WIKIDATA_AUTHOR to "Q123456",
                ),
            )
          ),
      )
    val reviewState =
      buildInitialReviewState(
        ReviewDraftPayload(mode = BookReviewMode.IMPORTED, candidate = candidate)
      )
    val row = reviewState.contributors.single()
    assertEquals("OL123456A", row.externalIds[CandidateContributor.KEY_OPENLIBRARY_AUTHOR])
    assertEquals("Q123456", row.externalIds[CandidateContributor.KEY_WIKIDATA_AUTHOR])

    repo.saveBookFromReview(
      submission(
        "Dom Casmurro",
        listOf(
          CandidateContributor(
            name = row.name,
            role = row.role,
            externalIds = row.externalIds,
          )
        ),
      )
    )

    // C: both sources coexist on the same person.
    val stored = storedIds("Machado de Assis")
    assertEquals("OL123456A", stored[CandidateContributor.KEY_OPENLIBRARY_AUTHOR])
    assertEquals("Q123456", stored[CandidateContributor.KEY_WIKIDATA_AUTHOR])
  }

  @Test
  fun updateWithoutIdsNeverErasesAndConflictNeverReplaces() = runBlocking {
    repo.saveBookFromReview(
      submission(
        "Memórias Póstumas",
        listOf(
          CandidateContributor(
            name = "Machado de Assis",
            externalIds = mapOf(CandidateContributor.KEY_OPENLIBRARY_AUTHOR to "OL123456A"),
          )
        ),
      )
    )

    // D: a later book by the same author without identifiers keeps the stored id,
    // and a new source is added alongside it.
    repo.saveBookFromReview(
      submission(
        "Quincas Borba",
        listOf(
          CandidateContributor(
            name = "Machado de Assis",
            externalIds = mapOf(CandidateContributor.KEY_WIKIDATA_AUTHOR to "Q123456"),
          )
        ),
      )
    )
    repo.saveBookFromReview(
      submission(
        "Helena",
        listOf(CandidateContributor(name = "Machado de Assis")),
      )
    )
    var stored = storedIds("Machado de Assis")
    assertEquals("OL123456A", stored[CandidateContributor.KEY_OPENLIBRARY_AUTHOR])
    assertEquals("Q123456", stored[CandidateContributor.KEY_WIKIDATA_AUTHOR])

    // A conflicting id for the same source does not replace the stored one.
    repo.saveBookFromReview(
      submission(
        "Iaiá Garcia",
        listOf(
          CandidateContributor(
            name = "Machado de Assis",
            externalIds = mapOf(CandidateContributor.KEY_OPENLIBRARY_AUTHOR to "OL999999A"),
          )
        ),
      )
    )
    stored = storedIds("Machado de Assis")
    assertEquals("OL123456A", stored[CandidateContributor.KEY_OPENLIBRARY_AUTHOR])
  }

  @Test
  fun manualContributorHasNoInventedIdsAndIdsDoNotTransfer() = runBlocking {
    // E: manual contributor keeps working with no external identifiers.
    repo.saveBookFromReview(
      submission(
        "Livro Manual",
        listOf(CandidateContributor(name = "Autora Manual")),
      )
    )
    assertEquals(emptyMap<String, String>(), storedIds("Autora Manual"))
    assertNull(
      db.contributorDao()
        .findByNormalizedName(BibliographicMath.normalizeText("Autora Manual"))
        ?.externalIdsJson
    )

    // F: identifiers stay on their own contributor, even with similar names.
    repo.saveBookFromReview(
      submission(
        "Outro Livro",
        listOf(
          CandidateContributor(
            name = "Ana Silva",
            externalIds = mapOf(CandidateContributor.KEY_WIKIDATA_AUTHOR to "Q111"),
          ),
          CandidateContributor(name = "Ana Silveira", role = ContributorRole.CO_AUTHOR),
        ),
      )
    )
    assertEquals("Q111", storedIds("Ana Silva")[CandidateContributor.KEY_WIKIDATA_AUTHOR])
    assertEquals(emptyMap<String, String>(), storedIds("Ana Silveira"))
  }
}
