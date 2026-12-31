package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.bibliographic.network.ContributorEnrichmentSource
import com.example.core.bibliographic.network.HttpContributorEnrichmentSource
import com.example.core.bibliographic.network.OpenLibraryAuthorData
import com.example.core.bibliographic.network.WikidataAuthorData
import com.example.core.data.local.db.ContributorEntity
import com.example.core.data.local.db.DipeLibrisDatabase
import com.example.core.data.local.media.ContributorPhotoStorage
import com.example.core.data.local.media.StoredContributorPhoto
import com.example.core.data.repository.ContributorEnrichmentOutcome
import com.example.core.data.repository.ContributorEnrichmentRepository
import com.example.core.data.repository.ContributorIdentityRepository
import com.example.core.model.BibliographicMath
import com.example.feature.author.toAuthorPresentation
import java.io.File
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Marco 5B.2: freshness classification without a schema change (complete 30d,
 * partial 24h, empty 7d, total failure 1h, encoded into the existing
 * timestamp), aggregate applicable-source classification including
 * cross-reference second-source failure and licensed-photo discovery, data
 * preservation, and deterministic biography tiers that never downgrade.
 * All remote answers are controlled fakes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ContributorFreshnessBioMarco5B2Test {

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

  /** Discovery needs a storage present; downloads themselves always fail. */
  private class FakePhotoStorage : ContributorPhotoStorage {
    override suspend fun store(
      contributorId: Long,
      photoReference: String,
      downloadUrl: String,
    ): StoredContributorPhoto? = null

    override suspend fun resolveValidFile(localPath: String?): File? = null

    override suspend fun deleteManaged(localPath: String?) = Unit

    override suspend fun cleanupOrphans(
      validLocalPaths: Set<String>,
      minAgeMillis: Long,
      nowMillis: Long,
    ): Int = 0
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
        photoStorage = FakePhotoStorage(),
        clock = { now },
        identityRepository =
          ContributorIdentityRepository(
            contributorDao = db.contributorDao(),
            database = db,
          ),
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

  private suspend fun saved(id: Long): ContributorEntity =
    db.contributorDao().getContributorById(id)!!

  private fun confirmed(
    name: String = "Autora Teste",
    idsJson: String? = BOTH_IDS,
    biography: String? = null,
    biographySource: String? = null,
    biographyLanguage: String? = null,
    birthDateText: String? = null,
    deathDateText: String? = null,
    nationality: String? = null,
    occupationsJson: String? = null,
    occupationSource: String? = null,
    photoReference: String? = null,
    photoSource: String? = null,
    customized: Boolean = false,
    lastEnrichment: Long? = null,
  ) =
    ContributorEntity(
      name = name,
      normalizedName = BibliographicMath.normalizeText(name),
      externalIdsJson = idsJson,
      biography = biography,
      biographySource = biographySource,
      biographyLanguage = biographyLanguage,
      birthDateText = birthDateText,
      deathDateText = deathDateText,
      nationality = nationality,
      occupationsJson = occupationsJson,
      occupationSource = occupationSource,
      photoReference = photoReference,
      photoSource = photoSource,
      identityResolutionState = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
      lastEnrichmentAtEpochMillis = lastEnrichment,
      isEditorialDataCustomized = customized,
    )

  /** A row carrying valid data in every editorial field. */
  private fun populated(name: String = "Autora Populada") =
    confirmed(
      name = name,
      biography = "Bio existente.",
      biographySource = "openlibrary",
      biographyLanguage = null,
      birthDateText = "1839-06-21",
      deathDateText = "1908-09-29",
      nationality = "Brasil",
      occupationsJson = """["romancista"]""",
      occupationSource = "wikidata",
      photoReference = "openlibrary:1",
      photoSource = "openlibrary;license=not-provided-by-api;attribution=Open Library",
    )

  private fun assertPopulatedPreserved(row: ContributorEntity) {
    assertEquals("Bio existente.", row.biography)
    assertEquals("openlibrary", row.biographySource)
    assertNull(row.biographyLanguage)
    assertEquals("1839-06-21", row.birthDateText)
    assertEquals("1908-09-29", row.deathDateText)
    assertEquals("Brasil", row.nationality)
    assertEquals("""["romancista"]""", row.occupationsJson)
    assertEquals("wikidata", row.occupationSource)
    assertEquals("openlibrary:1", row.photoReference)
  }

  private fun stamp(retryMillis: Long): Long =
    now - ContributorEnrichmentRepository.DEFAULT_FRESHNESS_MILLIS + retryMillis

  // Complete: every applicable source answered with data; stamp is `now`
  // itself and re-entry is skipped for the full 30-day window.
  @Test
  fun completeAttemptStampsNowAndSkipsForThirtyDays() = runBlocking {
    // A licensed photo candidate is present so licensed-photo discovery does
    // not (correctly) bypass the freshness window on re-entry.
    val row =
      insert(
        confirmed(
          photoReference = "wikimedia-commons:Autora.jpg",
          photoSource = "wikimedia-commons;license=CC0;attribution=Teste",
        )
      )
    source.openLibrary =
      OpenLibraryAuthorData(olid = OLID, biography = "Brazilian novelist.")
    source.wikidata =
      WikidataAuthorData(qid = QID, description = "escritora", descriptionLanguage = "pt")

    val result = repo.enrichIfNeeded(row.id)
    assertEquals(ContributorEnrichmentOutcome.ENRICHED, result.outcome)
    assertFalse(result.isPartial)
    assertEquals(now, saved(row.id).lastEnrichmentAtEpochMillis)

    val calls = source.openLibraryCalls + source.wikidataCalls
    assertEquals(
      ContributorEnrichmentOutcome.SKIPPED_FRESH,
      repo.enrichIfNeeded(row.id).outcome,
    )
    now += ContributorEnrichmentRepository.DEFAULT_FRESHNESS_MILLIS - 1
    assertEquals(
      ContributorEnrichmentOutcome.SKIPPED_FRESH,
      repo.enrichIfNeeded(row.id).outcome,
    )
    assertEquals(calls, source.openLibraryCalls + source.wikidataCalls)

    now += 1
    repo.enrichIfNeeded(row.id)
    assertEquals(calls + 2, source.openLibraryCalls + source.wikidataCalls)
  }

  // Partial with a change: one applicable source failed, the other's data is
  // merged, everything else is preserved, retry after 24 hours.
  @Test
  fun partialAttemptMergesPreservesAndRetriesAfter24Hours() = runBlocking {
    val row = insert(populated().copy(deathDateText = null))
    source.openLibrary =
      OpenLibraryAuthorData(olid = OLID, deathDateText = "1908-09-29")
    source.wikidata = null

    val result = repo.enrichIfNeeded(row.id)
    assertEquals(ContributorEnrichmentOutcome.ENRICHED, result.outcome)
    assertTrue(result.isPartial)
    val after = saved(row.id)
    assertPopulatedPreserved(after)
    assertEquals(
      stamp(ContributorEnrichmentRepository.PARTIAL_RETRY_MILLIS),
      after.lastEnrichmentAtEpochMillis,
    )

    val calls = source.openLibraryCalls + source.wikidataCalls
    assertEquals(
      ContributorEnrichmentOutcome.SKIPPED_FRESH,
      repo.enrichIfNeeded(row.id).outcome,
    )
    now += ContributorEnrichmentRepository.PARTIAL_RETRY_MILLIS - 1
    assertEquals(
      ContributorEnrichmentOutcome.SKIPPED_FRESH,
      repo.enrichIfNeeded(row.id).outcome,
    )
    assertEquals(calls, source.openLibraryCalls + source.wikidataCalls)
    now += 1
    repo.enrichIfNeeded(row.id)
    assertTrue(source.openLibraryCalls + source.wikidataCalls > calls)
  }

  // Partial without a change is NO_DATA with isPartial, never FAILED.
  @Test
  fun partialAttemptWithoutChangeIsNoDataPartial() = runBlocking {
    val row = insert(populated())
    source.openLibrary =
      OpenLibraryAuthorData(olid = OLID, birthDateText = "1839-06-21")
    source.wikidata = null

    val result = repo.enrichIfNeeded(row.id)
    assertEquals(ContributorEnrichmentOutcome.NO_DATA, result.outcome)
    assertTrue(result.isPartial)
    val after = saved(row.id)
    assertPopulatedPreserved(after)
    assertEquals(
      stamp(ContributorEnrichmentRepository.PARTIAL_RETRY_MILLIS),
      after.lastEnrichmentAtEpochMillis,
    )
  }

  // An answered-but-empty source beside a failed applicable source is
  // partial knowledge (24h), not an empty aggregate (7d).
  @Test
  fun emptyBesideFailedApplicableSourceIsPartial() = runBlocking {
    val row = insert(populated())
    source.openLibrary = OpenLibraryAuthorData(olid = OLID)
    source.wikidata = null

    val result = repo.enrichIfNeeded(row.id)
    assertEquals(ContributorEnrichmentOutcome.NO_DATA, result.outcome)
    assertTrue(result.isPartial)
    val after = saved(row.id)
    assertPopulatedPreserved(after)
    assertEquals(
      stamp(ContributorEnrichmentRepository.PARTIAL_RETRY_MILLIS),
      after.lastEnrichmentAtEpochMillis,
    )
  }

  // Empty: every applicable source answered with nothing usable; data is
  // preserved and the retry window is 7 days.
  @Test
  fun emptyAttemptPreservesAndRetriesAfterSevenDays() = runBlocking {
    val row = insert(populated())
    source.openLibrary = OpenLibraryAuthorData(olid = OLID)
    source.wikidata = WikidataAuthorData(qid = QID)

    val result = repo.enrichIfNeeded(row.id)
    assertEquals(ContributorEnrichmentOutcome.NO_DATA, result.outcome)
    assertFalse(result.isPartial)
    val after = saved(row.id)
    assertPopulatedPreserved(after)
    assertEquals(
      stamp(ContributorEnrichmentRepository.EMPTY_RETRY_MILLIS),
      after.lastEnrichmentAtEpochMillis,
    )

    val calls = source.openLibraryCalls + source.wikidataCalls
    now += ContributorEnrichmentRepository.EMPTY_RETRY_MILLIS - 1
    assertEquals(
      ContributorEnrichmentOutcome.SKIPPED_FRESH,
      repo.enrichIfNeeded(row.id).outcome,
    )
    assertEquals(calls, source.openLibraryCalls + source.wikidataCalls)
    now += 1
    repo.enrichIfNeeded(row.id)
    assertEquals(calls + 2, source.openLibraryCalls + source.wikidataCalls)
  }

  // Total failure: FAILED, data preserved byte for byte, only the 1-hour
  // backoff base is recorded.
  @Test
  fun totalFailurePreservesAndBacksOffOneHour() = runBlocking {
    val row = insert(populated())
    source.openLibrary = null
    source.wikidata = null

    val result = repo.enrichIfNeeded(row.id)
    assertEquals(ContributorEnrichmentOutcome.FAILED, result.outcome)
    assertFalse(result.isPartial)
    val after = saved(row.id)
    assertPopulatedPreserved(after)
    assertEquals(
      stamp(ContributorEnrichmentRepository.FAILURE_RETRY_MILLIS),
      after.lastEnrichmentAtEpochMillis,
    )
    assertEquals(after.lastEnrichmentAtEpochMillis, result.contributor?.lastEnrichmentAtEpochMillis)

    val calls = source.openLibraryCalls + source.wikidataCalls
    now += ContributorEnrichmentRepository.FAILURE_RETRY_MILLIS - 1
    assertEquals(
      ContributorEnrichmentOutcome.SKIPPED_FRESH,
      repo.enrichIfNeeded(row.id).outcome,
    )
    assertEquals(calls, source.openLibraryCalls + source.wikidataCalls)
    now += 1
    repo.enrichIfNeeded(row.id)
    assertEquals(calls + 2, source.openLibraryCalls + source.wikidataCalls)
  }

  // Cross-reference completion makes the second source applicable in the
  // same attempt; its failure is partial (24h), the validated identifier and
  // the first source's data are kept. Both directions.
  @Test
  fun crossReferenceSecondSourceFailureIsPartial() = runBlocking {
    val olOnly = insert(confirmed(name = "Só OL", idsJson = OL_ONLY_IDS))
    source.openLibrary =
      OpenLibraryAuthorData(
        olid = OLID,
        biography = "Brazilian novelist.",
        wikidataQid = QID,
      )
    source.wikidata = null

    val first = repo.enrichIfNeeded(olOnly.id)
    assertEquals(ContributorEnrichmentOutcome.ENRICHED, first.outcome)
    assertTrue(first.isPartial)
    val afterFirst = saved(olOnly.id)
    assertEquals("Brazilian novelist.", afterFirst.biography)
    assertTrue(afterFirst.externalIdsJson!!.contains(QID))
    assertEquals(
      stamp(ContributorEnrichmentRepository.PARTIAL_RETRY_MILLIS),
      afterFirst.lastEnrichmentAtEpochMillis,
    )

    // Distinct identifiers: the first row now owns OLID/QID, and ownership
    // validation would (correctly) conflict a second group claiming them.
    val wdOnly =
      insert(
        confirmed(
          name = "Só WD",
          idsJson = """{"wikidata_author":"Q43"}""",
        )
      )
    source.openLibrary = null
    source.wikidata =
      WikidataAuthorData(
        qid = "Q43",
        description = "escritora brasileira",
        descriptionLanguage = "pt-br",
        openLibraryId = "OL654321A",
      )

    val second = repo.enrichIfNeeded(wdOnly.id)
    assertEquals(ContributorEnrichmentOutcome.ENRICHED, second.outcome)
    assertTrue(second.isPartial)
    val afterSecond = saved(wdOnly.id)
    assertEquals("escritora brasileira", afterSecond.biography)
    assertTrue(afterSecond.externalIdsJson!!.contains("OL654321A"))
    assertEquals(
      stamp(ContributorEnrichmentRepository.PARTIAL_RETRY_MILLIS),
      afterSecond.lastEnrichmentAtEpochMillis,
    )
  }

  // Cross-reference completion whose second source answers (even empty) is
  // a complete aggregate: the validated identifier is usable data.
  @Test
  fun crossReferenceSecondSourceAnsweringIsComplete() = runBlocking {
    val row = insert(confirmed(idsJson = OL_ONLY_IDS))
    source.openLibrary =
      OpenLibraryAuthorData(olid = OLID, wikidataQid = QID)
    source.wikidata = WikidataAuthorData(qid = QID)

    val result = repo.enrichIfNeeded(row.id)
    assertEquals(ContributorEnrichmentOutcome.ENRICHED, result.outcome)
    assertFalse(result.isPartial)
    assertEquals(now, saved(row.id).lastEnrichmentAtEpochMillis)
  }

  // Licensed-photo discovery inside the window consults Wikidata only and
  // preserves the complete window exactly (Marco 5B.2.1): data found is
  // partial, the original stamp is kept, and the attempt is not repeated
  // on the next opening.
  @Test
  fun licensedPhotoDiscoveryWithDataIsPartialAndNotRepeated() = runBlocking {
    val row =
      insert(
        confirmed(
          biography = "Bio existente.",
          lastEnrichment = now - DAY,
        )
      )
    source.openLibrary =
      OpenLibraryAuthorData(olid = OLID, biography = "Must not be fetched.")
    source.wikidata =
      WikidataAuthorData(
        qid = QID,
        imageFileName = "Autora.jpg",
        imageLicense = "CC0",
        imageArtist = "Fotógrafa",
      )

    val result = repo.enrichIfNeeded(row.id)
    assertEquals(ContributorEnrichmentOutcome.ENRICHED, result.outcome)
    assertTrue(result.isPartial)
    assertEquals(0, source.openLibraryCalls)
    assertEquals(1, source.wikidataCalls)
    val after = saved(row.id)
    assertEquals("Bio existente.", after.biography)
    assertEquals("wikimedia-commons:Autora.jpg", after.photoReference)
    // The complete stamp from one day ago is preserved exactly: discovery
    // neither shortens the remaining window nor renews it.
    assertEquals(now - DAY, after.lastEnrichmentAtEpochMillis)

    assertEquals(
      ContributorEnrichmentOutcome.SKIPPED_FRESH,
      repo.enrichIfNeeded(row.id).outcome,
    )
    assertEquals(1, source.wikidataCalls)

    // Still inside the original complete window a day later: no repeat.
    now += DAY
    assertEquals(
      ContributorEnrichmentOutcome.SKIPPED_FRESH,
      repo.enrichIfNeeded(row.id).outcome,
    )
    assertEquals(0, source.openLibraryCalls)
    assertEquals(1, source.wikidataCalls)

    // At the original complete deadline the full aggregate is consulted.
    now += 28 * DAY
    repo.enrichIfNeeded(row.id)
    assertEquals(1, source.openLibraryCalls)
    assertEquals(2, source.wikidataCalls)
  }

  // Discovery answering empty or failing preserves the original complete
  // stamp exactly (Marco 5B.2.1): neither shortens the remaining window,
  // erases data, consults Open Library, nor repeats on the next opening.
  @Test
  fun licensedPhotoDiscoveryEmptyAndFailure() = runBlocking {
    val emptyRow =
      insert(
        confirmed(
          name = "Descoberta Vazia",
          biography = "Bio existente.",
          nationality = "Brasil",
          lastEnrichment = now - DAY,
        )
      )
    source.wikidata = WikidataAuthorData(qid = QID)
    val empty = repo.enrichIfNeeded(emptyRow.id)
    assertEquals(ContributorEnrichmentOutcome.NO_DATA, empty.outcome)
    assertFalse(empty.isPartial)
    assertEquals(0, source.openLibraryCalls)
    val afterEmpty = saved(emptyRow.id)
    assertEquals("Bio existente.", afterEmpty.biography)
    assertEquals("Brasil", afterEmpty.nationality)
    assertEquals(now - DAY, afterEmpty.lastEnrichmentAtEpochMillis)
    assertEquals(
      ContributorEnrichmentOutcome.SKIPPED_FRESH,
      repo.enrichIfNeeded(emptyRow.id).outcome,
    )
    assertEquals(1, source.wikidataCalls)

    val failedRow =
      insert(
        confirmed(
          name = "Descoberta Falha",
          biography = "Bio existente.",
          nationality = "Brasil",
          lastEnrichment = now - DAY,
        )
      )
    source.wikidata = null
    val failed = repo.enrichIfNeeded(failedRow.id)
    assertEquals(ContributorEnrichmentOutcome.FAILED, failed.outcome)
    assertFalse(failed.isPartial)
    assertEquals(0, source.openLibraryCalls)
    val afterFailed = saved(failedRow.id)
    assertEquals("Bio existente.", afterFailed.biography)
    assertEquals("Brasil", afterFailed.nationality)
    assertEquals(now - DAY, afterFailed.lastEnrichmentAtEpochMillis)
    assertEquals(
      ContributorEnrichmentOutcome.SKIPPED_FRESH,
      repo.enrichIfNeeded(failedRow.id).outcome,
    )
    assertEquals(2, source.wikidataCalls)
  }

  // Biography tiers with no existing text: the best candidate wins.
  // Substantial PT > substantial unknown > short PT > short unknown, and an
  // undeclared Open Library language is never invented.
  @Test
  fun biographyBestCandidateWinsWhenExistingIsEmpty() = runBlocking {
    val ptSubstantial = "escritora brasileira de romances e contos. ".repeat(8)
    val otherSubstantial = "British author and novelist of many works. ".repeat(8)

    val a = insert(confirmed(name = "Bio A"))
    source.openLibrary = OpenLibraryAuthorData(olid = OLID, biography = otherSubstantial)
    source.wikidata =
      WikidataAuthorData(qid = QID, description = ptSubstantial, descriptionLanguage = "pt")
    repo.enrichIfNeeded(a.id)
    assertEquals(ptSubstantial, saved(a.id).biography)
    assertEquals("wikidata", saved(a.id).biographySource)
    assertEquals("pt", saved(a.id).biographyLanguage)

    val b = insert(confirmed(name = "Bio B"))
    source.wikidata =
      WikidataAuthorData(qid = QID, description = "escritora", descriptionLanguage = "pt")
    repo.enrichIfNeeded(b.id)
    assertEquals(otherSubstantial, saved(b.id).biography)
    assertEquals("openlibrary", saved(b.id).biographySource)
    assertNull(saved(b.id).biographyLanguage)

    val c = insert(confirmed(name = "Bio C"))
    source.openLibrary =
      OpenLibraryAuthorData(olid = OLID, biography = "Brazilian novelist.")
    repo.enrichIfNeeded(c.id)
    assertEquals("escritora", saved(c.id).biography)
    assertEquals("pt", saved(c.id).biographyLanguage)
  }

  // A short Wikidata description never downgrades a substantial Open Library
  // biography; other fields still merge.
  @Test
  fun shortWikidataNeverDowngradesSubstantialOpenLibrary() = runBlocking {
    val substantial = "Brazilian novelist, poet and playwright. ".repeat(8)
    val row =
      insert(
        confirmed(
          biography = substantial,
          biographySource = "openlibrary",
          biographyLanguage = null,
        )
      )
    source.openLibrary = OpenLibraryAuthorData(olid = OLID)
    source.wikidata =
      WikidataAuthorData(
        qid = QID,
        description = "escritora brasileira",
        descriptionLanguage = "pt-br",
        nationality = "Brasil",
      )

    val result = repo.enrichIfNeeded(row.id)
    assertEquals(ContributorEnrichmentOutcome.ENRICHED, result.outcome)
    val after = saved(row.id)
    assertEquals(substantial, after.biography)
    assertEquals("openlibrary", after.biographySource)
    assertNull(after.biographyLanguage)
    assertEquals("Brasil", after.nationality)
  }

  // Tier protection against the existing text in both directions, plus
  // same-tier source corrections being accepted on refresh.
  @Test
  fun biographyTierProtectionAndSameTierCorrection() = runBlocking {
    val ptSubstantial = "escritora brasileira de romances e contos. ".repeat(8)
    val otherSubstantial = "British author and novelist of many works. ".repeat(8)

    // Existing substantial PT (tier 3) survives substantial-other (2) and
    // short PT (1) candidates.
    val protected =
      insert(
        confirmed(
          name = "Bio Protegida",
          biography = ptSubstantial,
          biographySource = "wikidata",
          biographyLanguage = "pt",
        )
      )
    source.openLibrary = OpenLibraryAuthorData(olid = OLID, biography = otherSubstantial)
    source.wikidata =
      WikidataAuthorData(qid = QID, description = "escritora", descriptionLanguage = "pt")
    repo.enrichIfNeeded(protected.id, forceRefresh = true)
    assertEquals(ptSubstantial, saved(protected.id).biography)

    // Existing short PT (tier 1) is upgraded by substantial other (tier 2);
    // the undeclared language stays null.
    val upgraded =
      insert(
        confirmed(
          name = "Bio Upgrade",
          biography = "escritora",
          biographySource = "wikidata",
          biographyLanguage = "pt",
        )
      )
    source.wikidata = WikidataAuthorData(qid = QID)
    repo.enrichIfNeeded(upgraded.id, forceRefresh = true)
    assertEquals(otherSubstantial, saved(upgraded.id).biography)
    assertNull(saved(upgraded.id).biographyLanguage)

    // Same-tier correction: short PT replaced by corrected short PT.
    val correctedPt =
      insert(
        confirmed(
          name = "Bio Correção PT",
          biography = "escritora brasileira",
          biographySource = "wikidata",
          biographyLanguage = "pt",
        )
      )
    source.openLibrary = OpenLibraryAuthorData(olid = OLID)
    source.wikidata =
      WikidataAuthorData(
        qid = QID,
        description = "romancista brasileira",
        descriptionLanguage = "pt-br",
      )
    repo.enrichIfNeeded(correctedPt.id, forceRefresh = true)
    assertEquals("romancista brasileira", saved(correctedPt.id).biography)
    assertEquals("pt-br", saved(correctedPt.id).biographyLanguage)

    // Same-tier correction: substantial other replaced by corrected
    // substantial other.
    val correctedOther =
      insert(
        confirmed(
          name = "Bio Correção Outra",
          biography = otherSubstantial,
          biographySource = "openlibrary",
          biographyLanguage = null,
        )
      )
    val correctedText = "British novelist, essayist and critic. ".repeat(8)
    source.openLibrary = OpenLibraryAuthorData(olid = OLID, biography = correctedText)
    source.wikidata = WikidataAuthorData(qid = QID)
    repo.enrichIfNeeded(correctedOther.id, forceRefresh = true)
    assertEquals(correctedText, saved(correctedOther.id).biography)
  }

  // Substantial thresholds: >= 240 chars OR >= 40 words. Just below either
  // threshold a non-PT candidate is short (tier 0) and cannot replace an
  // existing short PT biography (tier 1).
  @Test
  fun biographySubstantialThresholds() = runBlocking {
    suspend fun attempt(name: String, candidate: String): String? {
      val row =
        insert(
          confirmed(
            name = name,
            biography = "escritora",
            biographySource = "wikidata",
            biographyLanguage = "pt",
          )
        )
      source.openLibrary =
        OpenLibraryAuthorData(
          olid = OLID,
          biography = candidate,
          biographyLanguage = "en",
        )
      source.wikidata = WikidataAuthorData(qid = QID)
      repo.enrichIfNeeded(row.id, forceRefresh = true)
      return saved(row.id).biography
    }

    assertEquals("x".repeat(240), attempt("Bio 240", "x".repeat(240)))
    assertEquals("escritora", attempt("Bio 239", "x".repeat(239)))
    val fortyWords = List(40) { "a" }.joinToString(" ")
    val thirtyNineWords = List(39) { "a" }.joinToString(" ")
    assertEquals(fortyWords, attempt("Bio 40 palavras", fortyWords))
    assertEquals("escritora", attempt("Bio 39 palavras", thirtyNineWords))
  }

  // A present customized biography is untouchable even by a higher tier; an
  // absent customized biography may be filled by the best candidate.
  @Test
  fun customizedBiographyUntouchableWhenPresentFillableWhenAbsent() = runBlocking {
    val ptSubstantial = "escritora brasileira de romances e contos. ".repeat(8)
    source.openLibrary = OpenLibraryAuthorData(olid = OLID)
    source.wikidata =
      WikidataAuthorData(qid = QID, description = ptSubstantial, descriptionLanguage = "pt")

    val present =
      insert(
        confirmed(
          name = "Bio Manual",
          biography = "Bio escrita pelo Pedro.",
          biographySource = "manual",
          biographyLanguage = "pt",
          customized = true,
        )
      )
    repo.enrichIfNeeded(present.id, forceRefresh = true)
    assertEquals("Bio escrita pelo Pedro.", saved(present.id).biography)
    assertEquals("manual", saved(present.id).biographySource)

    val absent =
      insert(confirmed(name = "Bio Manual Vazia", customized = true))
    repo.enrichIfNeeded(absent.id, forceRefresh = true)
    assertEquals(ptSubstantial, saved(absent.id).biography)
    assertEquals("pt", saved(absent.id).biographyLanguage)
  }

  // Presentation: partial ISO dates stay legible and uncompleted, legacy
  // free-text dates pass through intact, and the biography language is
  // carried for the screen to display.
  @Test
  fun presentationDatesAndBiographyLanguage() {
    val partial =
      confirmed(
        biography = "escritora brasileira",
        biographySource = "wikidata",
        biographyLanguage = "pt-br",
        birthDateText = "1839",
        deathDateText = "1908-09",
      ).toAuthorPresentation()
    assertEquals("1839 – 1908-09", partial.datesLine)
    assertEquals("pt-br", partial.biographyLanguage)

    val fullIso =
      confirmed(birthDateText = "1839-06-21", deathDateText = "1908-09-29")
        .toAuthorPresentation()
    assertEquals("1839-06-21 – 1908-09-29", fullIso.datesLine)

    val legacy =
      confirmed(birthDateText = "21 June 1839", deathDateText = "29 September 1908")
        .toAuthorPresentation()
    assertEquals("21 June 1839 – 29 September 1908", legacy.datesLine)

    val deathOnly = confirmed(deathDateText = "1908").toAuthorPresentation()
    assertEquals("– 1908", deathOnly.datesLine)

    val unknownLanguage =
      confirmed(biography = "Brazilian novelist.", biographyLanguage = null)
        .toAuthorPresentation()
    assertNull(unknownLanguage.biographyLanguage)
  }

  // Marco 5B.2.1: a technically failed necessary subquery (labels or
  // Commons license) makes the aggregate partial with a 24-hour retry,
  // even when both main entities answered with usable data. A legitimately
  // empty subquery answer (flag unset) keeps the attempt complete.
  @Test
  fun subqueryFailureIsPartialNotComplete() = runBlocking {
    val row = insert(confirmed(name = "Subconsulta Falha"))
    source.openLibrary =
      OpenLibraryAuthorData(olid = OLID, biography = "Brazilian novelist.")
    source.wikidata =
      WikidataAuthorData(
        qid = QID,
        description = "escritora",
        descriptionLanguage = "pt",
        imageFileName = "Autora.jpg",
        hasIncompleteSubqueries = true,
      )

    val result = repo.enrichIfNeeded(row.id)
    assertEquals(ContributorEnrichmentOutcome.ENRICHED, result.outcome)
    assertTrue(result.isPartial)
    assertEquals(
      stamp(ContributorEnrichmentRepository.PARTIAL_RETRY_MILLIS),
      saved(row.id).lastEnrichmentAtEpochMillis,
    )

    // Same answers without the subquery failure: complete, stamp is now.
    val completeRow = insert(confirmed(name = "Subconsulta OK"))
    source.wikidata =
      WikidataAuthorData(
        qid = QID,
        description = "escritora",
        descriptionLanguage = "pt",
      )
    val complete = repo.enrichIfNeeded(completeRow.id)
    assertFalse(complete.isPartial)
    assertEquals(now, saved(completeRow.id).lastEnrichmentAtEpochMillis)
  }

  // Marco 5B.2.1: partial merge never degrades dates. A full existing date
  // survives a year-only candidate, a month-precision date survives a
  // year-only candidate, and an equal-precision conflict preserves the
  // existing date. An empty field accepts valid data, and a finer
  // compatible candidate completes a coarser existing date.
  @Test
  fun partialMergeNeverDegradesDates() = runBlocking {
    // Full existing + year-only incoming (Open Library failed): preserved.
    val full = insert(confirmed(name = "Data Completa", birthDateText = "1839-06-21"))
    source.openLibrary = null
    source.wikidata = WikidataAuthorData(qid = QID, birthDateText = "1839")
    repo.enrichIfNeeded(full.id)
    assertEquals("1839-06-21", saved(full.id).birthDateText)

    // Month existing + year-only incoming: preserved.
    val month = insert(confirmed(name = "Data Mês", birthDateText = "1839-06"))
    repo.enrichIfNeeded(month.id)
    assertEquals("1839-06", saved(month.id).birthDateText)

    // Equal-precision conflict in a complete attempt: existing preserved.
    val conflict =
      insert(confirmed(name = "Data Conflito", birthDateText = "1839-06-21"))
    source.openLibrary =
      OpenLibraryAuthorData(olid = OLID, birthDateText = "1839-06-20")
    source.wikidata = WikidataAuthorData(qid = QID, birthDateText = "1839-06-20")
    repo.enrichIfNeeded(conflict.id)
    assertEquals("1839-06-21", saved(conflict.id).birthDateText)

    // Empty field accepts valid new data.
    val empty = insert(confirmed(name = "Data Vazia"))
    source.openLibrary = null
    source.wikidata = WikidataAuthorData(qid = QID, birthDateText = "1839-06-21")
    repo.enrichIfNeeded(empty.id)
    assertEquals("1839-06-21", saved(empty.id).birthDateText)

    // Coarser existing + finer compatible incoming: completed.
    val coarse = insert(confirmed(name = "Data Grossa", birthDateText = "1839"))
    repo.enrichIfNeeded(coarse.id)
    assertEquals("1839-06-21", saved(coarse.id).birthDateText)
  }

  // Marco 5B.2.2: equivalent dates in different formats are agreement,
  // not conflict. Open Library free text and Wikidata ISO representing
  // the same day fill an empty field and complete a year-only existing
  // date; a real same-precision conflict still preserves the existing
  // date, and invalid formats never fill the field.
  @Test
  fun equivalentDateFormatsAreAgreementNotConflict() = runBlocking {
    // Empty field + agreeing sources in different formats: filled.
    val empty = insert(confirmed(name = "Data Equivalente Vazia"))
    source.openLibrary =
      OpenLibraryAuthorData(olid = OLID, birthDateText = "21 June 1839")
    source.wikidata = WikidataAuthorData(qid = QID, birthDateText = "1839-06-21")
    repo.enrichIfNeeded(empty.id)
    assertEquals("1839-06-21", saved(empty.id).birthDateText)

    // Year-only existing + agreeing finer sources: completed.
    val yearOnly = insert(confirmed(name = "Data Equivalente Ano", birthDateText = "1839"))
    repo.enrichIfNeeded(yearOnly.id)
    assertEquals("1839-06-21", saved(yearOnly.id).birthDateText)

    // Existing equivalent representation is preserved as stored.
    val equivalent =
      insert(confirmed(name = "Data Equivalente Existente", birthDateText = "21 June 1839"))
    repo.enrichIfNeeded(equivalent.id)
    assertEquals("21 June 1839", saved(equivalent.id).birthDateText)

    // Real same-precision conflict: existing preserved.
    val conflict =
      insert(confirmed(name = "Data Equivalente Conflito", birthDateText = "1839-06-21"))
    source.openLibrary =
      OpenLibraryAuthorData(olid = OLID, birthDateText = "20 June 1839")
    source.wikidata = WikidataAuthorData(qid = QID, birthDateText = "1839-06-20")
    repo.enrichIfNeeded(conflict.id)
    assertEquals("1839-06-21", saved(conflict.id).birthDateText)

    // Invalid formats never fill an empty field.
    val invalid = insert(confirmed(name = "Data Inválida"))
    source.openLibrary =
      OpenLibraryAuthorData(olid = OLID, birthDateText = "31 February 1839")
    source.wikidata = WikidataAuthorData(qid = QID, birthDateText = "unknown")
    repo.enrichIfNeeded(invalid.id)
    assertNull(saved(invalid.id).birthDateText)
  }

  // Marco 5B.2.1: a partial occupation list never replaces a richer known
  // set; a superset may widen it; a complete valid attempt may update it.
  // Customized data stays untouchable in every case.
  @Test
  fun partialMergeNeverDegradesOccupations() = runBlocking {
    val richer = """["romancista","poeta"]"""
    val row =
      insert(
        confirmed(
          name = "Ocupações Ricas",
          occupationsJson = richer,
          occupationSource = "wikidata",
        )
      )
    source.openLibrary = null
    source.wikidata =
      WikidataAuthorData(qid = QID, occupations = listOf("romancista"))
    repo.enrichIfNeeded(row.id)
    assertEquals(richer, saved(row.id).occupationsJson)

    // Partial superset widens the known set.
    source.wikidata =
      WikidataAuthorData(
        qid = QID,
        occupations = listOf("romancista", "poeta", "dramaturga"),
      )
    repo.enrichIfNeeded(row.id, forceRefresh = true)
    assertEquals(
      """["romancista","poeta","dramaturga"]""",
      saved(row.id).occupationsJson,
    )

    // Complete valid attempt may replace with a smaller updated set.
    source.openLibrary =
      OpenLibraryAuthorData(olid = OLID, biography = "Brazilian novelist.")
    source.wikidata =
      WikidataAuthorData(qid = QID, occupations = listOf("romancista"))
    repo.enrichIfNeeded(row.id, forceRefresh = true)
    assertEquals("""["romancista"]""", saved(row.id).occupationsJson)

    // Customized occupations and dates are never replaced, even complete.
    val custom =
      insert(
        confirmed(
          name = "Manual Merge",
          birthDateText = "1839-06-21",
          occupationsJson = richer,
          occupationSource = "manual",
          customized = true,
        )
      )
    source.wikidata =
      WikidataAuthorData(
        qid = QID,
        birthDateText = "1840-01-01",
        occupations = listOf("outra"),
      )
    repo.enrichIfNeeded(custom.id, forceRefresh = true)
    assertEquals("1839-06-21", saved(custom.id).birthDateText)
    assertEquals(richer, saved(custom.id).occupationsJson)
  }


  // Marco 5B.2.3 integration: a malformed main payload from one source
  // beside a valid answer from the other is partial (24-hour retry) and
  // preserves/merges the valid data; malformed answers from every
  // applicable source are total failure (1-hour backoff) preserving the
  // local row. Neither case can stamp a complete 30-day success.
  @Test
  fun malformedMainPayloadClassifiesPartialOrTotalFailure() = runBlocking {
    var wikidataBody =
      """{"entities":{"Q42":{"claims":{"P18":{}}}}}"""
    var openLibraryBody =
      """{"bio":"Brazilian novelist.","birth_date":"21 June 1839"}"""
    val client =
      OkHttpClient.Builder()
        .addInterceptor { chain ->
          val url = chain.request().url.toString()
          val body =
            if ("openlibrary.org" in url) openLibraryBody else wikidataBody
          Response.Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()
        }
        .build()
    val httpRepo =
      ContributorEnrichmentRepository(
        contributorDao = db.contributorDao(),
        source = HttpContributorEnrichmentSource(client = client),
        photoStorage = FakePhotoStorage(),
        clock = { now },
        identityRepository =
          ContributorIdentityRepository(
            contributorDao = db.contributorDao(),
            database = db,
          ),
      )

    val partialRow = insert(confirmed(name = "Payload Parcial"))
    val partial = httpRepo.enrichIfNeeded(partialRow.id)
    assertEquals(ContributorEnrichmentOutcome.ENRICHED, partial.outcome)
    assertTrue(partial.isPartial)
    assertEquals("Brazilian novelist.", saved(partialRow.id).biography)
    assertEquals("21 June 1839", saved(partialRow.id).birthDateText)
    assertEquals(
      stamp(ContributorEnrichmentRepository.PARTIAL_RETRY_MILLIS),
      saved(partialRow.id).lastEnrichmentAtEpochMillis,
    )

    openLibraryBody = """{"photos":{}}"""
    val failedRow = insert(populated(name = "Payload Falha Total"))
    val failed = httpRepo.enrichIfNeeded(failedRow.id)
    assertEquals(ContributorEnrichmentOutcome.FAILED, failed.outcome)
    assertFalse(failed.isPartial)
    assertPopulatedPreserved(saved(failedRow.id))
    assertEquals(
      stamp(ContributorEnrichmentRepository.FAILURE_RETRY_MILLIS),
      saved(failedRow.id).lastEnrichmentAtEpochMillis,
    )
  }

  // Marco 5B.2.3: impossible free-text and ISO dates are rejected as a
  // whole, never kept at month precision and never stored literally.
  // The last valid day of every month, leap days and the equivalent
  // format agreement keep working.
  @Test
  fun impossibleDatesAreRejectedIntegral() = runBlocking {
    suspend fun attempt(name: String, candidate: String): String? {
      val row = insert(confirmed(name = name))
      source.openLibrary =
        OpenLibraryAuthorData(olid = OLID, birthDateText = candidate)
      source.wikidata = WikidataAuthorData(qid = QID)
      repo.enrichIfNeeded(row.id)
      return saved(row.id).birthDateText
    }

    for ((index, invalid) in
      listOf(
        "32 June 1839",
        "99 June 1839",
        "0 June 1839",
        "June 32, 1839",
        "31 February 1839",
        "29 February 1900",
        "1839-02-29",
        "0000",
        "0000-01-01",
        "21 June 0000",
        "June 0000",
        "-0000-01-01",
        "not a date",
      ).withIndex()) {
      assertNull("candidate=$invalid", attempt("Data Impossível $index", invalid))
    }

    // Last day of each month in a non-leap year is accepted as stated.
    val monthNames =
      listOf(
        "January" to 31, "February" to 28, "March" to 31, "April" to 30,
        "May" to 31, "June" to 30, "July" to 31, "August" to 31,
        "September" to 30, "October" to 31, "November" to 30,
        "December" to 31,
      )
    for ((month, lastDay) in monthNames) {
      val candidate = "$lastDay $month 1839"
      assertEquals(candidate, attempt("Último Dia $month", candidate))
    }
    assertEquals(
      "29 February 2000",
      attempt("Bissexto Válido", "29 February 2000"),
    )
    assertEquals("2000-02-29", attempt("Bissexto ISO", "2000-02-29"))

    // An impossible candidate never degrades an existing valid date.
    val existing =
      insert(confirmed(name = "Data Existente Protegida", birthDateText = "1839-06-21"))
    source.openLibrary =
      OpenLibraryAuthorData(olid = OLID, birthDateText = "32 June 1839")
    source.wikidata = WikidataAuthorData(qid = QID)
    repo.enrichIfNeeded(existing.id)
    assertEquals("1839-06-21", saved(existing.id).birthDateText)
  }

  // Marco 5B.2.3: negative years keep their sign through parsing,
  // semantic grouping and persistence; they never become the positive
  // year and never complete a positive-year row.
  @Test
  fun negativeYearSignIsPreserved() = runBlocking {
    // ISO negative year stored exactly as stated.
    val iso = insert(confirmed(name = "Ano Negativo ISO"))
    source.openLibrary =
      OpenLibraryAuthorData(olid = OLID, birthDateText = "-0044-03-15")
    source.wikidata = WikidataAuthorData(qid = QID)
    repo.enrichIfNeeded(iso.id)
    assertEquals("-0044-03-15", saved(iso.id).birthDateText)

    // Free text and ISO for the same negative date are agreement; the
    // ISO representation is kept and the sign survives.
    val agreeing = insert(confirmed(name = "Ano Negativo Concordante"))
    source.openLibrary =
      OpenLibraryAuthorData(olid = OLID, birthDateText = "15 March -0044")
    source.wikidata = WikidataAuthorData(qid = QID, birthDateText = "-0044-03-15")
    repo.enrichIfNeeded(agreeing.id)
    assertEquals("-0044-03-15", saved(agreeing.id).birthDateText)

    // A negative year-only row is completed only by the same signed year.
    val coarse =
      insert(confirmed(name = "Ano Negativo Grosso", birthDateText = "-0044"))
    repo.enrichIfNeeded(coarse.id)
    assertEquals("-0044-03-15", saved(coarse.id).birthDateText)

    // The positive year is a different date: it does not complete or
    // replace the negative one, and conflicting signed candidates on an
    // empty field are omitted rather than guessed.
    val positive =
      insert(confirmed(name = "Ano Positivo Distinto", birthDateText = "0044"))
    repo.enrichIfNeeded(positive.id)
    assertEquals("0044", saved(positive.id).birthDateText)

    val conflict = insert(confirmed(name = "Ano Sinal Conflito"))
    source.openLibrary =
      OpenLibraryAuthorData(olid = OLID, birthDateText = "0044-03-15")
    repo.enrichIfNeeded(conflict.id)
    assertNull(saved(conflict.id).birthDateText)
  }

  private companion object {
    const val OLID = "OL123456A"
    const val QID = "Q42"
    const val DAY: Long = 24L * 60 * 60 * 1000
    const val BOTH_IDS =
      """{"openlibrary_author":"OL123456A","wikidata_author":"Q42"}"""
    const val OL_ONLY_IDS = """{"openlibrary_author":"OL123456A"}"""
  }
}
