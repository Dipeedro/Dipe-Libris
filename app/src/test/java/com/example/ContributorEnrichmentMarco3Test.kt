package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.bibliographic.network.ContributorEnrichmentSource
import com.example.core.bibliographic.network.OpenLibraryAuthorData
import com.example.core.bibliographic.network.WikidataAuthorData
import com.example.core.data.local.db.ContributorEntity
import com.example.core.data.local.db.DipeLibrisDatabase
import com.example.core.data.repository.ContributorEnrichmentOutcome
import com.example.core.data.repository.ContributorEnrichmentRepository
import com.example.core.model.BibliographicMath
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Marco 3: biographical enrichment. Only CONFIRMED_EXTERNAL contributors are
 * queried, always by OLID/QID and never by name; customized editorial data is
 * never overwritten; empty, partial or failed responses never erase local
 * data. All remote answers are controlled fakes, no real API is touched.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ContributorEnrichmentMarco3Test {

  private lateinit var db: DipeLibrisDatabase
  private var now = 1_700_000_000_000L

  private class FakeSource : ContributorEnrichmentSource {
    var openLibrary: OpenLibraryAuthorData? = null
    var wikidata: WikidataAuthorData? = null
    var openLibraryCalls = 0
    var wikidataCalls = 0

    override suspend fun fetchOpenLibraryAuthor(olid: String): OpenLibraryAuthorData? {
      openLibraryCalls++
      return openLibrary
    }

    override suspend fun fetchWikidataAuthor(qid: String): WikidataAuthorData? {
      wikidataCalls++
      return wikidata
    }
  }

  private lateinit var source: FakeSource
  private lateinit var repo: ContributorEnrichmentRepository

  @Before
  fun setUp() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    db =
      Room.inMemoryDatabaseBuilder(context, DipeLibrisDatabase::class.java)
        .addCallback(DipeLibrisDatabase.SEED_CALLBACK)
        .allowMainThreadQueries()
        .build()
    DipeLibrisDatabase.seedDefaultGenres(db.openHelper.writableDatabase)
    source = FakeSource()
    repo =
      ContributorEnrichmentRepository(
        contributorDao = db.contributorDao(),
        source = source,
        clock = { now },
      )
  }

  @After
  fun tearDown() {
    db.close()
  }

  private suspend fun insert(row: ContributorEntity): ContributorEntity {
    val id = db.contributorDao().insertContributor(row)
    return db.contributorDao().getContributorById(id)!!
  }

  private fun confirmed(
    name: String = "Machado de Assis",
    idsJson: String? = """{"openlibrary_author":"OL123456A"}""",
    biography: String? = null,
    biographyLanguage: String? = null,
    photoReference: String? = null,
    customized: Boolean = false,
    lastEnrichment: Long? = null,
  ) =
    ContributorEntity(
      name = name,
      normalizedName = BibliographicMath.normalizeText(name),
      externalIdsJson = idsJson,
      biography = biography,
      biographyLanguage = biographyLanguage,
      photoReference = photoReference,
      identityResolutionState = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
      lastEnrichmentAtEpochMillis = lastEnrichment,
      isEditorialDataCustomized = customized,
    )

  // A + J + K: OLID author receives biography and photo; original language
  // handling and provenance are persisted.
  @Test
  fun openLibraryAuthorReceivesBiographyAndPhoto() = runBlocking {
    val row = insert(confirmed())
    source.openLibrary =
      OpenLibraryAuthorData(
        olid = "OL123456A",
        name = "Machado de Assis",
        biography = "Brazilian novelist and poet.",
        birthDateText = "21 June 1839",
        deathDateText = "29 September 1908",
        photoIds = listOf(987654L),
      )

    val result = repo.enrichIfNeeded(row.id)
    assertEquals(ContributorEnrichmentOutcome.ENRICHED, result.outcome)
    val saved = db.contributorDao().getContributorById(row.id)!!
    assertEquals("Brazilian novelist and poet.", saved.biography)
    assertEquals("openlibrary", saved.biographySource)
    assertNull(saved.biographyLanguage)
    assertEquals("21 June 1839", saved.birthDateText)
    assertEquals("29 September 1908", saved.deathDateText)
    assertEquals("openlibrary:987654", saved.photoReference)
    assertTrue(saved.photoSource!!.contains("license=not-provided-by-api"))
    assertEquals(now, saved.lastEnrichmentAtEpochMillis)
    assertEquals(
      "https://covers.openlibrary.org/a/id/987654-L.jpg?default=false",
      ContributorEnrichmentRepository.photoDisplayUrl(saved.photoReference),
    )
  }

  // B + J + K: QID-only author receives Wikidata data, Portuguese description
  // first, with language, nationality and Commons license provenance.
  @Test
  fun wikidataOnlyAuthorReceivesPortugueseDescriptionAndPhoto() = runBlocking {
    val row = insert(confirmed(idsJson = """{"wikidata_author":"Q42"}"""))
    source.wikidata =
      WikidataAuthorData(
        qid = "Q42",
        description = "escritor brasileiro",
        descriptionLanguage = "pt-br",
        birthDateText = "1839-06-21",
        nationality = "Brasil",
        occupations = listOf("romancista"),
        imageFileName = "Machado de Assis.jpg",
        imageLicense = "Public domain",
        imageArtist = "Augusto Malta",
      )

    val result = repo.enrichIfNeeded(row.id)
    assertEquals(ContributorEnrichmentOutcome.ENRICHED, result.outcome)
    val saved = db.contributorDao().getContributorById(row.id)!!
    assertEquals("escritor brasileiro", saved.biography)
    assertEquals("wikidata", saved.biographySource)
    assertEquals("pt-br", saved.biographyLanguage)
    assertEquals("Brasil", saved.nationality)
    assertEquals("wikimedia-commons:Machado de Assis.jpg", saved.photoReference)
    assertTrue(saved.photoSource!!.contains("license=Public domain"))
    assertTrue(saved.photoSource!!.contains("artist=Augusto Malta"))
    assertEquals(0, source.openLibraryCalls)
  }

  // C: compatible OLID + QID combine on the same row, Portuguese biography
  // wins, no duplicate contributor is created.
  @Test
  fun compatibleIdsCombineWithoutDuplication() = runBlocking {
    val row =
      insert(
        confirmed(
          idsJson = """{"openlibrary_author":"OL123456A","wikidata_author":"Q42"}"""
        )
      )
    source.openLibrary =
      OpenLibraryAuthorData(
        olid = "OL123456A",
        biography = "Brazilian novelist.",
        photoIds = listOf(111L),
        wikidataQid = "Q42",
      )
    source.wikidata =
      WikidataAuthorData(
        qid = "Q42",
        description = "escritor brasileiro",
        descriptionLanguage = "pt",
        nationality = "Brasil",
        openLibraryId = "OL123456A",
      )

    val result = repo.enrichIfNeeded(row.id)
    assertEquals(ContributorEnrichmentOutcome.ENRICHED, result.outcome)
    val saved = db.contributorDao().getContributorById(row.id)!!
    assertEquals("escritor brasileiro", saved.biography)
    assertEquals("pt", saved.biographyLanguage)
    assertEquals("openlibrary:111", saved.photoReference)
    assertEquals("Brasil", saved.nationality)
    assertEquals(
      1,
      db.contributorDao().findAllByNormalizedName(saved.normalizedName).size,
    )
  }

  // Compatibility gate: cross-references pointing elsewhere mark CONFLICT
  // and merge nothing.
  @Test
  fun contradictoryCrossReferencesMarkConflictAndMergeNothing() = runBlocking {
    val row =
      insert(
        confirmed(
          idsJson = """{"openlibrary_author":"OL123456A","wikidata_author":"Q42"}"""
        )
      )
    source.openLibrary =
      OpenLibraryAuthorData(olid = "OL123456A", biography = "Wrong person.", wikidataQid = "Q999")
    source.wikidata = WikidataAuthorData(qid = "Q42", description = "escritor")

    val result = repo.enrichIfNeeded(row.id)
    assertEquals(ContributorEnrichmentOutcome.CONFLICT_DETECTED, result.outcome)
    val saved = db.contributorDao().getContributorById(row.id)!!
    assertEquals(ContributorEntity.IDENTITY_CONFLICT, saved.identityResolutionState)
    assertNull(saved.biography)
    assertNull(saved.photoReference)
  }

  // D + E: UNRESOLVED and CONFLICT rows are never queried.
  @Test
  fun unresolvedAndConflictAreNeverEnriched() = runBlocking {
    val unresolved =
      insert(
        confirmed().copy(
          identityResolutionState = ContributorEntity.IDENTITY_UNRESOLVED,
        )
      )
    val conflict =
      insert(
        confirmed(name = "Outro Autor").copy(
          identityResolutionState = ContributorEntity.IDENTITY_CONFLICT,
        )
      )
    source.openLibrary = OpenLibraryAuthorData(olid = "OL123456A", biography = "Bio.")

    assertEquals(
      ContributorEnrichmentOutcome.SKIPPED_IDENTITY,
      repo.enrichIfNeeded(unresolved.id).outcome,
    )
    assertEquals(
      ContributorEnrichmentOutcome.SKIPPED_IDENTITY,
      repo.enrichIfNeeded(conflict.id).outcome,
    )
    assertEquals(0, source.openLibraryCalls)
    assertNull(db.contributorDao().getContributorById(unresolved.id)!!.biography)
  }

  // F + G: customized biography and photo are never overwritten; absent
  // fields on a customized row may still be filled.
  @Test
  fun customizedBiographyAndPhotoAreNeverOverwritten() = runBlocking {
    val row =
      insert(
        confirmed(
          biography = "Bio escrita pelo Pedro.",
          biographyLanguage = "pt",
          photoReference = "manual:minha-foto",
          customized = true,
        )
      )
    source.openLibrary =
      OpenLibraryAuthorData(
        olid = "OL123456A",
        biography = "Remote bio.",
        birthDateText = "21 June 1839",
        photoIds = listOf(555L),
      )

    repo.enrichIfNeeded(row.id, forceRefresh = true)
    val saved = db.contributorDao().getContributorById(row.id)!!
    assertEquals("Bio escrita pelo Pedro.", saved.biography)
    assertEquals("manual:minha-foto", saved.photoReference)
    assertEquals("21 June 1839", saved.birthDateText)
  }

  // H: empty answer and network failure preserve existing data. Marco 5B.2:
  // an empty aggregate encodes a 7-day retry and a total failure a 1-hour
  // backoff into the existing timestamp (now - freshness + retry window).
  @Test
  fun emptyAndFailedResponsesPreserveExistingData() = runBlocking {
    val row =
      insert(
        confirmed(
          biography = "Bio existente.",
          photoReference = "openlibrary:1",
          lastEnrichment = now - ContributorEnrichmentRepository.DEFAULT_FRESHNESS_MILLIS - 1,
        )
      )

    source.openLibrary = OpenLibraryAuthorData(olid = "OL123456A")
    assertEquals(
      ContributorEnrichmentOutcome.NO_DATA,
      repo.enrichIfNeeded(row.id).outcome,
    )
    var saved = db.contributorDao().getContributorById(row.id)!!
    assertEquals("Bio existente.", saved.biography)
    assertEquals("openlibrary:1", saved.photoReference)
    assertEquals(
      now -
        ContributorEnrichmentRepository.DEFAULT_FRESHNESS_MILLIS +
        ContributorEnrichmentRepository.EMPTY_RETRY_MILLIS,
      saved.lastEnrichmentAtEpochMillis,
    )

    source.openLibrary = null
    assertEquals(
      ContributorEnrichmentOutcome.FAILED,
      repo.enrichIfNeeded(row.id, forceRefresh = true).outcome,
    )
    saved = db.contributorDao().getContributorById(row.id)!!
    assertEquals("Bio existente.", saved.biography)
    assertEquals("openlibrary:1", saved.photoReference)
    assertEquals(
      now -
        ContributorEnrichmentRepository.DEFAULT_FRESHNESS_MILLIS +
        ContributorEnrichmentRepository.FAILURE_RETRY_MILLIS,
      saved.lastEnrichmentAtEpochMillis,
    )
  }

  // I: a partial answer fills what it has and preserves the rest.
  @Test
  fun partialUpdatePreservesMissingFields() = runBlocking {
    val row =
      insert(
        confirmed(
          biography = "Bio existente.",
          photoReference = "openlibrary:1",
          lastEnrichment = now - ContributorEnrichmentRepository.DEFAULT_FRESHNESS_MILLIS - 1,
        )
      )
    source.openLibrary =
      OpenLibraryAuthorData(olid = "OL123456A", birthDateText = "21 June 1839")

    repo.enrichIfNeeded(row.id)
    val saved = db.contributorDao().getContributorById(row.id)!!
    assertEquals("Bio existente.", saved.biography)
    assertEquals("openlibrary:1", saved.photoReference)
    assertEquals("21 June 1839", saved.birthDateText)
  }

  // L: re-entry inside the freshness window does not query again.
  @Test
  fun reentryDoesNotQueryAgain() = runBlocking {
    val row = insert(confirmed())
    source.openLibrary =
      OpenLibraryAuthorData(olid = "OL123456A", biography = "Bio.", photoIds = listOf(1L))

    assertEquals(
      ContributorEnrichmentOutcome.ENRICHED,
      repo.enrichIfNeeded(row.id).outcome,
    )
    assertEquals(
      ContributorEnrichmentOutcome.SKIPPED_FRESH,
      repo.enrichIfNeeded(row.id).outcome,
    )
    assertEquals(1, source.openLibraryCalls)

    now += ContributorEnrichmentRepository.DEFAULT_FRESHNESS_MILLIS + 1
    repo.enrichIfNeeded(row.id)
    assertEquals(2, source.openLibraryCalls)
  }
}
