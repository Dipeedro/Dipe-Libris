package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.bibliographic.network.AuthorIdentityCandidateSource
import com.example.core.bibliographic.network.ContributorEnrichmentSource
import com.example.core.bibliographic.network.ExternalAuthorCandidate
import com.example.core.bibliographic.network.HttpAuthorIdentityCandidateSource
import com.example.core.bibliographic.network.HttpContributorEnrichmentSource
import com.example.core.bibliographic.network.OpenLibraryAuthorData
import com.example.core.bibliographic.network.WikidataAuthorData
import com.example.core.data.local.db.ContributionLinkEntity
import com.example.core.data.local.db.ContributorEntity
import com.example.core.data.local.db.DipeLibrisDatabase
import com.example.core.data.local.db.WorkEntity
import com.example.core.data.repository.ContributorEnrichmentOutcome
import com.example.core.data.repository.ContributorEnrichmentRepository
import com.example.core.data.repository.ContributorIdentityRepository
import com.example.core.data.repository.ContributorProfileRepository
import com.example.core.data.repository.IdentityAssociationOutcome
import com.example.core.data.repository.RoomLibraryRepository
import com.example.core.model.BookReviewSubmission
import com.example.core.model.CandidateContributor
import com.example.core.model.WorkContributor
import com.example.feature.author.primaryAuthorContributors
import com.example.feature.author.toAuthorPresentation
import com.example.feature.author.unambiguousHeroAuthor
import com.example.core.model.BibliographicMath
import com.example.core.model.ContributorRole
import com.example.feature.author.AuthorDetailViewModel
import com.example.feature.author.AuthorOperationErrorKind
import com.example.feature.author.localNameVariants
import com.example.feature.library.promotedAuthorForSearch
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.robolectric.annotation.Config

/**
 * Marco 5A: canonical contributor identity and assisted association.
 * Fixtures mirror the real device records (Machado #11/#12 unresolved,
 * Rowling #3 unresolved and #13 confirmed) without touching real data.
 *
 * Future commit must explicitly add the four new Marco 5A files:
 * schema 9.json, AuthorIdentityCandidateSource.kt,
 * ContributorIdentityRepository.kt and this test file. A tracked-only
 * commit would not compile.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ContributorCanonicalMarco5ATest {

  private lateinit var context: Context
  private lateinit var db: DipeLibrisDatabase
  private lateinit var identity: ContributorIdentityRepository
  private lateinit var profile: ContributorProfileRepository

  private class FakeCandidateSource : AuthorIdentityCandidateSource {
    var openLibrary: List<ExternalAuthorCandidate> = emptyList()
    var wikidata: List<ExternalAuthorCandidate> = emptyList()
    var failOpenLibrary = false
    var failWikidata = false
    var searchCalls = 0

    override suspend fun searchOpenLibraryAuthors(name: String): List<ExternalAuthorCandidate> {
      searchCalls++
      if (failOpenLibrary) throw IOException("offline")
      return openLibrary
    }

    override suspend fun searchWikidataAuthors(name: String): List<ExternalAuthorCandidate> {
      if (failWikidata) throw IOException("offline")
      return wikidata
    }
  }

  private class FakeEnrichmentSource : ContributorEnrichmentSource {
    var openLibrary: OpenLibraryAuthorData? = null
    var calls = 0
    var onFetch: (suspend () -> Unit)? = null

    override suspend fun fetchOpenLibraryAuthor(olid: String): OpenLibraryAuthorData? {
      calls++
      onFetch?.invoke()
      return openLibrary
    }

    override suspend fun fetchWikidataAuthor(qid: String): WikidataAuthorData? {
      calls++
      return null
    }
  }

  private val candidateSource = FakeCandidateSource()

  @Before
  fun setUp() {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    context = ApplicationProvider.getApplicationContext()
    candidateSource.openLibrary = emptyList()
    candidateSource.wikidata = emptyList()
    candidateSource.failOpenLibrary = false
    candidateSource.failWikidata = false
    candidateSource.searchCalls = 0
    db =
      Room.inMemoryDatabaseBuilder(context, DipeLibrisDatabase::class.java)
        .addCallback(DipeLibrisDatabase.SEED_CALLBACK)
        .allowMainThreadQueries()
        .build()
    identity =
      ContributorIdentityRepository(
        contributorDao = db.contributorDao(),
        database = db,
        candidateSource = candidateSource,
      )
    profile = ContributorProfileRepository(db.contributorDao())
  }

  @After
  fun tearDown() {
    db.close()
    Dispatchers.resetMain()
  }

  private suspend fun insertWork(id: Long, title: String, author: String) {
    db.bookDao().insertWork(
      WorkEntity(id = id, title = title, author = author)
    )
  }

  private suspend fun insertContributor(
    id: Long,
    name: String,
    state: String = ContributorEntity.IDENTITY_UNRESOLVED,
    externalIdsJson: String? = null,
    biography: String? = null,
    customized: Boolean = false,
    canonicalId: Long? = null,
    biographySource: String? = if (biography != null) "openlibrary" else null,
    biographyLanguage: String? = null,
    birthDateText: String? = null,
    deathDateText: String? = null,
    nationality: String? = null,
    occupationsJson: String? = null,
    occupationSource: String? = null,
    photoReference: String? = if (id == 13L) "openlibrary:5543033" else null,
    photoSource: String? =
      if (id == 13L) "openlibrary;license=not-provided-by-api;attribution=Open Library"
      else null,
    photoLocalPath: String? = null,
    photoLocalStoredAtEpochMillis: Long? = null,
  ): ContributorEntity {
    val row =
      ContributorEntity(
        id = id,
        name = name,
        normalizedName = BibliographicMath.normalizeText(name),
        canonicalContributorId = canonicalId,
        externalIdsJson = externalIdsJson,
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
        photoLocalPath = photoLocalPath,
        photoLocalStoredAtEpochMillis = photoLocalStoredAtEpochMillis,
        identityResolutionState = state,
        isEditorialDataCustomized = customized,
      )
    db.contributorDao().insertContributor(row)
    return row
  }

  private suspend fun link(workId: Long, contributorId: Long, role: ContributorRole = ContributorRole.AUTHOR) {
    db.contributorDao().insertContributionLink(
      ContributionLinkEntity(workId = workId, contributorId = contributorId, role = role)
    )
  }

  private fun libraryRepository() =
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

  /** Real device shape: Machado #11/#12, Rowling #3/#13. */
  private suspend fun seedRealRecords() {
    insertWork(9, "O Alienista", "Machado de Assis")
    insertWork(10, "Machado de Assis", "Machado de Assis")
    insertWork(3, "Harry Potter e a Pedra Filosofal", "J.K. Rowling")
    insertWork(11, "Harry Potter e a Câmara Secreta", "J. K. Rowling")
    insertContributor(11, "Machado de Assis")
    insertContributor(12, "Machado de Assis")
    insertContributor(3, "J.K. Rowling")
    insertContributor(
      13,
      "J. K. Rowling",
      state = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
      externalIdsJson = """{"openlibrary_author":"OL23919A"}""",
      biography = "Joanne Rowling bio.",
    )
    link(9, 11)
    link(10, 12)
    link(3, 3)
    link(11, 13)
  }

  // 1 + 2: schema-8 fixture migrates to 9 preserving everything and
  // associating nobody automatically.
  @Test
  fun migration8To9PreservesRowsAndAssociatesNobody() = runBlocking {
    val dbName = "migration_v8_v9_test.db"
    context.deleteDatabase(dbName)
    val dbFile = context.getDatabasePath(dbName)
    dbFile.parentFile?.mkdirs()
    val raw = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
    try {
      createSchema(raw, 8)
      raw.execSQL(
        "INSERT INTO works (id, title, author, status, isFavorite, createdAtEpochMillis, updatedAtEpochMillis) " +
          "VALUES (9, 'O Alienista', 'Machado de Assis', 'UNREAD', 0, 1000, 2000)," +
          "(10, 'Machado de Assis', 'Machado de Assis', 'UNREAD', 0, 1000, 2000)," +
          "(3, 'Harry Potter e a Pedra Filosofal', 'J.K. Rowling', 'UNREAD', 0, 1000, 2000)," +
          "(11, 'Harry Potter e a Câmara Secreta', 'J. K. Rowling', 'UNREAD', 0, 1000, 2000)"
      )
      raw.execSQL(
        "INSERT INTO contributors (id, name, normalizedName, identityResolutionState) VALUES " +
          "(11, 'Machado de Assis', 'machado de assis', 'UNRESOLVED')," +
          "(12, 'Machado de Assis', 'machado de assis', 'UNRESOLVED')," +
          "(3, 'J.K. Rowling', 'j k rowling', 'UNRESOLVED')"
      )
      raw.execSQL(
        """
        INSERT INTO contributors (
          id, name, normalizedName, externalIdsJson, biography, biographySource,
          photoReference, photoSource, identityResolutionState,
          lastEnrichmentAtEpochMillis, isEditorialDataCustomized
        ) VALUES (
          13, 'J. K. Rowling', 'j k rowling',
          '{"openlibrary_author":"OL23919A"}', 'Bio preservada', 'openlibrary',
          'openlibrary:5543033',
          'openlibrary;license=not-provided-by-api;attribution=Open Library',
          'CONFIRMED_EXTERNAL', 1798672381189, 0
        )
        """.trimIndent()
      )
      raw.execSQL(
        "INSERT INTO contribution_links (workId, editionId, contributorId, role, displayOrder) VALUES " +
          "(9, NULL, 11, 'AUTHOR', 0),(10, NULL, 12, 'AUTHOR', 0)," +
          "(3, NULL, 3, 'AUTHOR', 0),(11, NULL, 13, 'AUTHOR', 0)"
      )
      raw.version = 8
    } finally {
      raw.close()
    }

    val migrated =
      Room.databaseBuilder(context, DipeLibrisDatabase::class.java, dbName)
        .addMigrations(*DipeLibrisDatabase.MIGRATIONS)
        .allowMainThreadQueries()
        .build()
    try {
      assertEquals(11, migrated.openHelper.writableDatabase.version)
      val dao = migrated.contributorDao()
      listOf(11L, 12L, 3L, 13L).forEach { id ->
        val row = dao.getContributorById(id)!!
        assertNull("row $id must stay independent", row.canonicalContributorId)
      }
      val rowling = dao.getContributorById(13)!!
      assertEquals("""{"openlibrary_author":"OL23919A"}""", rowling.externalIdsJson)
      assertEquals("Bio preservada", rowling.biography)
      assertEquals("openlibrary:5543033", rowling.photoReference)
      assertEquals(1798672381189L, rowling.lastEnrichmentAtEpochMillis)
      assertEquals(listOf(11L), dao.getContributorsForWork(9).map { it.contributorId })
      assertEquals(listOf(12L), dao.getContributorsForWork(10).map { it.contributorId })
      assertEquals(listOf(3L), dao.getContributorsForWork(3).map { it.contributorId })
      assertEquals(listOf(13L), dao.getContributorsForWork(11).map { it.contributorId })
    } finally {
      migrated.close()
      context.deleteDatabase(dbName)
    }
  }

  // 3 + 4 + 5 + 13: associate unresolved Machado rows, resolve group, works unite.
  @Test
  fun associateUnresolvedRowsResolvesGroupAndUnitesWorks() = runBlocking {
    seedRealRecords()
    val result = identity.associateLocal(11, 12)
    assertEquals(IdentityAssociationOutcome.ASSOCIATED, result.outcome)
    assertEquals(11L, result.canonicalId)
    assertEquals(11L, identity.canonicalOf(12)?.id)
    assertEquals(listOf(12L), identity.aliasesOf(11).map { it.id })
    assertEquals(listOf(11L, 12L), identity.groupOf(12).map { it.id })
    // Both stay unresolved: local association does not invent external identity.
    assertEquals(
      ContributorEntity.IDENTITY_UNRESOLVED,
      db.contributorDao().getContributorById(11)?.identityResolutionState,
    )
    val works = profile.observeWorks(12).first()
    assertEquals(setOf(9L, 10L), works.map { it.workId }.toSet())
    // Idempotent.
    assertEquals(
      IdentityAssociationOutcome.ALREADY_SAME_GROUP,
      identity.associateLocal(12, 11).outcome,
    )
  }

  // 6 + 7 + 14: Rowling #3 aliases to confirmed #13; OLID stays only on #13.
  @Test
  fun associateRowlingKeepsOlidOnlyOnCanonicalAndProfileResolves() = runBlocking {
    seedRealRecords()
    val result = identity.associateLocal(3, 13)
    assertEquals(IdentityAssociationOutcome.ASSOCIATED, result.outcome)
    assertEquals(13L, result.canonicalId)
    assertEquals(13L, db.contributorDao().getContributorById(3)?.canonicalContributorId)
    assertNull(db.contributorDao().getContributorById(3)?.externalIdsJson)
    val owners =
      db.contributorDao().getContributorsWithExternalIds()
        .filter { it.externalIdsJson?.contains("OL23919A") == true }
    assertEquals(listOf(13L), owners.map { it.id })
    // Opening the alias shows the canonical profile with both works.
    val profileState = profile.observeProfile(3).first()!!
    assertEquals(13L, profileState.canonical.id)
    assertEquals(setOf(3L, 11L), profile.observeWorks(3).first().map { it.workId }.toSet())
    val viewModel = AuthorDetailViewModel(3, profile, null, identity)
    val state =
      withTimeout(5_000) { viewModel.uiState.first { !it.isLoading } }
    assertEquals(13L, state.presentation?.contributorId)
    assertEquals("Joanne Rowling bio.", state.presentation?.biography)
    assertTrue(state.isAlias)
  }

  // 8: incompatible external identifiers block without writes.
  @Test
  fun incompatibleExternalIdsBlockAssociation() = runBlocking {
    insertContributor(
      21, "Autor Um",
      state = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
      externalIdsJson = """{"openlibrary_author":"OL1A"}""",
    )
    insertContributor(
      22, "Autor Um",
      state = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
      externalIdsJson = """{"openlibrary_author":"OL2A"}""",
    )
    val result = identity.associateLocal(21, 22)
    assertEquals(IdentityAssociationOutcome.CONFLICT_EXTERNAL_IDS, result.outcome)
    assertNull(db.contributorDao().getContributorById(21)?.canonicalContributorId)
    assertNull(db.contributorDao().getContributorById(22)?.canonicalContributorId)
  }

  // 9: conflicting customized editorial data blocks without loss.
  @Test
  fun conflictingCustomizedDataBlocksAssociation() = runBlocking {
    insertContributor(31, "Autora", biography = "Bio minha A", customized = true)
    insertContributor(32, "Autora", biography = "Bio minha B", customized = true)
    val result = identity.associateLocal(31, 32)
    assertEquals(IdentityAssociationOutcome.CONFLICT_CUSTOMIZED, result.outcome)
    assertEquals(listOf("biography"), result.conflictingFields)
    assertEquals("Bio minha A", db.contributorDao().getContributorById(31)?.biography)
    assertEquals("Bio minha B", db.contributorDao().getContributorById(32)?.biography)
    assertNull(db.contributorDao().getContributorById(32)?.canonicalContributorId)
  }

  // 10: unassociate preserves rows and links.
  @Test
  fun unassociatePreservesRowsAndLinks() = runBlocking {
    seedRealRecords()
    identity.associateLocal(3, 13)
    val result = identity.unassociate(3)
    assertEquals(IdentityAssociationOutcome.UNASSOCIATED, result.outcome)
    assertNull(db.contributorDao().getContributorById(3)?.canonicalContributorId)
    assertEquals(listOf(3L), db.contributorDao().getContributorsForWork(3).map { it.contributorId })
    assertEquals(
      """{"openlibrary_author":"OL23919A"}""",
      db.contributorDao().getContributorById(13)?.externalIdsJson,
    )
    assertEquals(setOf(3L), profile.observeWorks(3).first().map { it.workId }.toSet())
  }

  // 11: group redirection creates no chains; corrupt cycles resolve to null.
  @Test
  fun associationRedirectsWholeGroupWithoutChainsOrCycles() = runBlocking {
    insertContributor(41, "Pessoa")
    insertContributor(42, "Pessoa")
    insertContributor(43, "Pessoa")
    identity.associateLocal(41, 42) // 42 -> 41
    identity.associateLocal(43, 42) // group {41,42} joins 43; source canonical wins
    assertEquals(43L, identity.canonicalOf(41)?.id)
    assertEquals(43L, identity.canonicalOf(42)?.id)
    assertEquals(
      43L,
      db.contributorDao().getContributorById(42)?.canonicalContributorId,
    )
    assertNull(db.contributorDao().getContributorById(43)?.canonicalContributorId)
    // Self association is idempotent, never a self-alias.
    assertEquals(
      IdentityAssociationOutcome.ALREADY_SAME_GROUP,
      identity.associateLocal(43, 43).outcome,
    )
    assertNull(db.contributorDao().getContributorById(43)?.canonicalContributorId)
    // Persistence rejects turning the canonical row into an alias of its
    // own alias (a chain/cycle), so resolution stays intact.
    db.contributorDao().updateCanonicalContributorId(43, 41)
    assertNull(db.contributorDao().getContributorById(43)?.canonicalContributorId)
    assertEquals(43L, identity.canonicalOf(41)?.id)
    // Direct inserts bypassing the repository are rejected by triggers:
    // self-alias and alias-to-alias chain alike.
    try {
      insertContributor(44, "Pessoa", canonicalId = 44)
      fail("self-alias insert must be rejected")
    } catch (expected: Exception) {
      assertNull(db.contributorDao().getContributorById(44))
    }
    try {
      insertContributor(45, "Pessoa", canonicalId = 41)
      fail("chain insert must be rejected")
    } catch (expected: Exception) {
      assertNull(db.contributorDao().getContributorById(45))
    }
  }

  // 12 + external confirmation: cancelling writes nothing; confirming adds
  // identifiers to the canonical row and preserves customized data.
  @Test
  fun cancelBeforeConfirmationWritesNothingAndConfirmPreservesCustomizedEditorialData() = runBlocking {
    seedRealRecords()
    candidateSource.openLibrary =
      listOf(
        ExternalAuthorCandidate(
          name = "Machado de Assis",
          openLibraryOlid = "OL93286A",
          wikidataQid = "Q311145",
          sources = setOf("openlibrary"),
        )
      )
    candidateSource.wikidata =
      listOf(
        ExternalAuthorCandidate(
          name = "Machado de Assis",
          wikidataQid = "Q311145",
          sources = setOf("wikidata"),
        )
      )
    val viewModel = AuthorDetailViewModel(11, profile, null, identity)
    withTimeout(5_000) { viewModel.uiState.first { !it.isLoading } }
    viewModel.openIdentify()
    val searching =
      withTimeout(5_000) {
        viewModel.uiState.first { it.identify.isOpen && !it.identify.isSearching }
      }
    // Cross-reference combines OL + Wikidata into one candidate.
    assertEquals(1, searching.identify.externalCandidates.size)
    assertEquals(
      setOf("openlibrary", "wikidata"),
      searching.identify.externalCandidates.single().sources,
    )
    // Local candidate #12 is offered separately.
    assertEquals(listOf(12L), searching.identify.localCandidates.map { it.canonical.id })
    viewModel.selectExternalCandidate(searching.identify.externalCandidates.single())
    viewModel.cancelPendingConfirmation()
    viewModel.closeIdentify()
    val untouched = db.contributorDao().getContributorById(11)!!
    assertNull(untouched.externalIdsJson)
    assertEquals(ContributorEntity.IDENTITY_UNRESOLVED, untouched.identityResolutionState)
    assertNull(untouched.canonicalContributorId)

    insertContributor(
      51,
      "Autora Personalizada",
      biography = "Bio escrita por mim",
      customized = true,
      biographySource = "manual",
      biographyLanguage = "pt-BR",
      birthDateText = "1900",
      nationality = "brasileira",
      occupationsJson = "[\"escritora\"]",
      occupationSource = "manual",
      photoReference = "manual:foto",
      photoSource = "manual;license=CC BY;attribution=Eu",
      photoLocalPath = "/tmp/foto-personalizada.jpg",
    )
    assertEquals(
      IdentityAssociationOutcome.CONFIRMED,
      identity.confirmExternalIdentity(51, "OL777A", "Q777").outcome,
    )
    val customizedSaved = db.contributorDao().getContributorById(51)!!
    assertEquals("Bio escrita por mim", customizedSaved.biography)
    assertEquals("manual", customizedSaved.biographySource)
    assertEquals("pt-BR", customizedSaved.biographyLanguage)
    assertEquals("1900", customizedSaved.birthDateText)
    assertEquals("brasileira", customizedSaved.nationality)
    assertEquals("[\"escritora\"]", customizedSaved.occupationsJson)
    assertEquals("manual", customizedSaved.occupationSource)
    assertEquals("manual:foto", customizedSaved.photoReference)
    assertEquals("manual;license=CC BY;attribution=Eu", customizedSaved.photoSource)
    assertEquals("/tmp/foto-personalizada.jpg", customizedSaved.photoLocalPath)
    assertTrue(customizedSaved.isEditorialDataCustomized)

    // Confirming writes only identifiers + state on the canonical row.
    val confirmed = identity.confirmExternalIdentity(11, "OL93286A", "Q311145")
    assertEquals(IdentityAssociationOutcome.CONFIRMED, confirmed.outcome)
    val saved = db.contributorDao().getContributorById(11)!!
    assertTrue(saved.externalIdsJson!!.contains("OL93286A"))
    assertTrue(saved.externalIdsJson!!.contains("Q311145"))
    assertEquals(
      ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
      saved.identityResolutionState,
    )
    // A different OLID is never substituted.
    assertEquals(
      IdentityAssociationOutcome.CONFLICT_EXTERNAL_IDS,
      identity.confirmExternalIdentity(11, "OL999A", null).outcome,
    )
    // An identifier owned by Rowling #13 returns its owner, never copies.
    val owned = identity.confirmExternalIdentity(12, "OL23919A", null)
    assertEquals(IdentityAssociationOutcome.CONFLICT_EXTERNAL_IDS, owned.outcome)
    assertEquals(13L, owned.existingOwnerId)
    assertNull(db.contributorDao().getContributorById(12)?.externalIdsJson)
  }

  // 15: search promotes only a single confirmed canonical group.
  @Test
  fun searchPromotesOnlySingleConfirmedGroup() = runBlocking {
    seedRealRecords()
    val candidates = profile.findByNormalizedName("j k rowling")
    // Two groups: ambiguous, never promoted.
    val ambiguousMap =
      candidates.associate { it.id to identity.canonicalOf(it.id)!! }
    assertNull(
      promotedAuthorForSearch(
        "autor: J. K. Rowling",
        candidates,
        emptyList(),
        ambiguousMap,
      )
    )
    identity.associateLocal(3, 13)
    val groupedMap =
      candidates.associate { it.id to identity.canonicalOf(it.id)!! }
    val promoted =
      promotedAuthorForSearch("autor: J. K. Rowling", candidates, emptyList(), groupedMap)
    assertEquals(13L, promoted?.contributorId)
  }

  // 16 + 17: enrichment runs only on the canonical row; unresolved never queries.
  @Test
  fun enrichmentOnlyOnCanonicalAndUnresolvedNeverQueries() = runBlocking {
    seedRealRecords()
    val source = FakeEnrichmentSource()
    source.openLibrary =
      OpenLibraryAuthorData(olid = "OL23919A", biography = "Bio nova.")
    val enrichment =
      ContributorEnrichmentRepository(db.contributorDao(), source)
    // Unresolved Machado: no query at all.
    assertEquals(
      ContributorEnrichmentOutcome.SKIPPED_IDENTITY,
      enrichment.enrichIfNeeded(11).outcome,
    )
    assertEquals(0, source.calls)
    identity.associateLocal(3, 13)
    val result = enrichment.enrichIfNeeded(3, forceRefresh = true)
    assertEquals(ContributorEnrichmentOutcome.ENRICHED, result.outcome)
    assertEquals(13L, result.contributor?.id)
    assertEquals("Bio nova.", db.contributorDao().getContributorById(13)?.biography)
    assertNull(db.contributorDao().getContributorById(3)?.biography)
    assertNull(db.contributorDao().getContributorById(3)?.externalIdsJson)
  }


  // 5A.1 blocker 1: identifiers physically on an alias are never copied,
  // substituted, or treated as canonical ownership.
  @Test
  fun aliasExternalIdsBlockConfirmationAndAssociationWithoutCopying() = runBlocking {
    insertContributor(61, "Autora Alias")
    insertContributor(
      62, "Autora Alias", canonicalId = 61,
      externalIdsJson = """{"openlibrary_author":"OL10A"}""",
    )
    assertEquals(
      IdentityAssociationOutcome.CONFLICT_EXTERNAL_IDS,
      identity.confirmExternalIdentity(61, "OL10A", null).outcome,
    )
    assertEquals(
      IdentityAssociationOutcome.CONFLICT_EXTERNAL_IDS,
      identity.confirmExternalIdentity(62, "OL11A", null).outcome,
    )
    assertNull(db.contributorDao().getContributorById(61)?.externalIdsJson)
    assertEquals(
      """{"openlibrary_author":"OL10A"}""",
      db.contributorDao().getContributorById(62)?.externalIdsJson,
    )
    insertContributor(63, "Outra Autora")
    assertEquals(
      IdentityAssociationOutcome.CONFLICT_EXTERNAL_IDS,
      identity.associateLocal(63, 61).outcome,
    )
    assertNull(db.contributorDao().getContributorById(63)?.canonicalContributorId)

    // Same identifier on canonical + alias is duplicate physical ownership
    // inside one group, distinct from duplicate groups below.
    insertContributor(
      64, "Duplicada Interna",
      state = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
      externalIdsJson = """{"openlibrary_author":"OL12A"}""",
    )
    insertContributor(
      65, "Duplicada Interna", canonicalId = 64,
      externalIdsJson = """{"openlibrary_author":"OL12A"}""",
    )
    val duplicate = identity.confirmExternalIdentity(64, "OL12A", null)
    assertEquals(IdentityAssociationOutcome.CONFLICT_EXTERNAL_IDS, duplicate.outcome)
    assertEquals(listOf(64L), duplicate.existingOwnerIds)
    // Unassociation cannot launder the duplicate into two groups.
    assertEquals(
      IdentityAssociationOutcome.CONFLICT_EXTERNAL_IDS,
      identity.unassociate(65).outcome,
    )
    assertEquals(64L, db.contributorDao().getContributorById(65)?.canonicalContributorId)
  }

  // 5A.1 blocker 2: duplicate owner groups are explicit conflicts in
  // confirmation, association, candidate annotation and new-book capture.
  @Test
  fun duplicateOwnerGroupsConflictEverywhereWithoutFirstOwnerWinning() = runBlocking {
    insertContributor(
      71, "Dona Um",
      state = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
      externalIdsJson = """{"openlibrary_author":"OL20A"}""",
    )
    insertContributor(
      72, "Dona Dois",
      state = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
      externalIdsJson = """{"openlibrary_author":"OL20A"}""",
    )
    insertContributor(73, "Sem Identidade")
    val confirm = identity.confirmExternalIdentity(73, "OL20A", null)
    assertEquals(IdentityAssociationOutcome.CONFLICT_EXTERNAL_IDS, confirm.outcome)
    assertEquals(setOf(71L, 72L), confirm.existingOwnerIds.toSet())
    assertNull(db.contributorDao().getContributorById(73)?.externalIdsJson)
    val associate = identity.associateLocal(73, 71)
    assertEquals(IdentityAssociationOutcome.CONFLICT_EXTERNAL_IDS, associate.outcome)
    assertEquals(setOf(71L, 72L), associate.existingOwnerIds.toSet())
    assertNull(db.contributorDao().getContributorById(73)?.canonicalContributorId)

    candidateSource.openLibrary =
      listOf(
        ExternalAuthorCandidate(
          name = "Dona Um",
          openLibraryOlid = "OL20A",
          sources = setOf("openlibrary"),
        )
      )
    val searched = identity.searchExternalCandidates("Dona Um")
    assertTrue(searched.failedSources.isEmpty())
    assertTrue(searched.candidates.single().existingOwnerConflict)
    assertNull(searched.candidates.single().existingOwnerId)

    libraryRepository().saveBookFromReview(
      BookReviewSubmission(
        title = "Livro Duplicado",
        contributors =
          listOf(
            CandidateContributor(
              name = "Dona Um",
              externalIds =
                mapOf(CandidateContributor.KEY_OPENLIBRARY_AUTHOR to "OL20A"),
            )
          ),
      )
    )
    assertEquals(
      ContributorEntity.IDENTITY_CONFLICT,
      db.contributorDao().getContributorById(71)?.identityResolutionState,
    )
    assertEquals(
      ContributorEntity.IDENTITY_CONFLICT,
      db.contributorDao().getContributorById(72)?.identityResolutionState,
    )
    val captured =
      db.contributorDao().findAllByNormalizedName("dona um")
        .filter { it.id !in setOf(71L, 72L) }
    assertEquals(1, captured.size)
    assertNull(captured.single().externalIdsJson)
    assertEquals(
      ContributorEntity.IDENTITY_UNRESOLVED,
      captured.single().identityResolutionState,
    )
  }

  // 5A.1 blockers 3 + 4: alias origin survives re-entry, local work name is
  // preserved, hero uses that name, and dedup remains canonical.
  @Test
  fun aliasOriginAndLocalWorkNameSurviveCanonicalResolution() = runBlocking {
    seedRealRecords()
    identity.associateLocal(3, 13)
    val rows = db.contributorDao().getContributorsForWork(3)
    assertEquals("J.K. Rowling", rows.single().name)
    assertEquals(13L, rows.single().canonicalContributorId)
    val hero = unambiguousHeroAuthor("J.K. Rowling", rows.map { row ->
      WorkContributor(
        contributorId = row.contributorId,
        name = row.name,
        role = row.role,
        editionId = row.editionId,
        displayOrder = row.displayOrder,
        canonicalContributorId = row.canonicalContributorId,
        identityResolutionState = row.identityResolutionState,
        isEditorialDataCustomized = row.isEditorialDataCustomized,
        occupations = ContributorProfileRepository.parseOccupations(row.occupationsJson),
        biography = row.biography,
        photoReference = row.photoReference,
        photoSource = row.photoSource,
        photoLocalPath = row.photoLocalPath,
        photoReferencesJson = row.photoReferencesJson,
      )
    })
    assertEquals(3L, hero?.contributorId)
    val compact = hero!!.toAuthorPresentation()
    assertEquals("J.K. Rowling", compact.name)
    assertEquals(13L, compact.contributorId)
    assertEquals(3L, compact.originContributorId)

    val bothForms =
      listOf(
        hero,
        hero.copy(contributorId = 13, name = "J. K. Rowling", displayOrder = 1),
      )
    assertEquals(listOf(3L), primaryAuthorContributors(bothForms).map { it.contributorId })

    // Leaving and re-entering through the alias origin still exposes
    // unassociation for exactly that alias; canonical origin does not.
    val aliasViewModel = AuthorDetailViewModel(3, profile, null, identity)
    val aliasState =
      withTimeout(5_000) { aliasViewModel.uiState.first { !it.isLoading } }
    assertTrue(aliasState.isAlias)
    assertEquals(3L, aliasState.openedContributorId)
    assertEquals(13L, aliasState.canonicalContributorId)
    val canonicalViewModel = AuthorDetailViewModel(13, profile, null, identity)
    val canonicalState =
      withTimeout(5_000) { canonicalViewModel.uiState.first { !it.isLoading } }
    assertTrue(!canonicalState.isAlias)

    // Search promotion also carries the exact alias as origin.
    val candidates = profile.findByNormalizedName("j k rowling")
    val promoted =
      promotedAuthorForSearch(
        "autor: J. K. Rowling",
        candidates,
        emptyList(),
        candidates.associate { it.id to identity.canonicalOf(it.id)!! },
      )
    assertEquals(13L, promoted?.contributorId)
    assertEquals(3L, promoted?.originContributorId)
  }

  // 5A.1 blocker 5: double tap / concurrent confirmation is one operation;
  // cancel during the write does not pretend to revert it.
  @Test
  fun doubleConfirmAndCancelDuringWriteRunExactlyOneOperation() = runBlocking {
    seedRealRecords()
    candidateSource.openLibrary =
      listOf(
        ExternalAuthorCandidate(
          name = "Machado de Assis",
          openLibraryOlid = "OL93286A",
          sources = setOf("openlibrary"),
        )
      )
    val viewModel = AuthorDetailViewModel(11, profile, null, identity)
    withTimeout(5_000) { viewModel.uiState.first { !it.isLoading } }
    viewModel.openIdentify()
    val ready =
      withTimeout(5_000) {
        viewModel.uiState.first { it.identify.isOpen && !it.identify.isSearching }
      }
    viewModel.selectExternalCandidate(ready.identify.externalCandidates.single())
    // Two synchronous confirm calls race the in-flight guard.
    viewModel.confirmPending()
    viewModel.confirmPending()
    viewModel.cancelPendingConfirmation()
    val done =
      withTimeout(5_000) {
        viewModel.uiState.first {
          it.identify.lastOutcome == IdentityAssociationOutcome.CONFIRMED &&
            !it.identify.isOperationInFlight
        }
      }
    assertEquals(IdentityAssociationOutcome.CONFIRMED, done.identify.lastOutcome)
    assertEquals(
      """{"openlibrary_author":"OL93286A"}""",
      db.contributorDao().getContributorById(11)?.externalIdsJson,
    )

    // Domain-level concurrent calls serialize and stay idempotent.
    insertContributor(81, "Concorrente")
    insertContributor(82, "Concorrente")
    val results =
      listOf(
          async(Dispatchers.Default) { identity.associateLocal(81, 82) },
          async(Dispatchers.Default) { identity.associateLocal(82, 81) },
        )
        .awaitAll()
    assertEquals(
      setOf(
        IdentityAssociationOutcome.ASSOCIATED,
        IdentityAssociationOutcome.ALREADY_SAME_GROUP,
      ),
      results.map { it.outcome }.toSet(),
    )
    assertEquals(81L, identity.canonicalOf(82)?.id)
  }

  // 5A.1 blocker 6: customized conflict spans provenance and the whole
  // photograph bundle; nothing is mixed or silently hidden.
  @Test
  fun customizedProvenanceAndPhotoConflictsBlockAssociation() = runBlocking {
    insertContributor(
      91, "Autora Foto",
      biography = "Bio A", customized = true,
      biographySource = "manual-a", biographyLanguage = "pt-BR",
      occupationsJson = "[\"escritora\"]", occupationSource = "manual-a",
      photoReference = "manual:a", photoSource = "manual;license=CC BY;attribution=A",
      photoLocalPath = "/tmp/a.jpg",
    )
    insertContributor(
      92, "Autora Foto",
      biography = "Bio A", customized = true,
      biographySource = "manual-b", biographyLanguage = "pt",
      occupationsJson = "[\"romancista\"]", occupationSource = "manual-b",
      photoReference = "manual:b", photoSource = "manual;license=CC0;attribution=B",
      photoLocalPath = "/tmp/b.jpg",
    )
    val result = identity.associateLocal(91, 92)
    assertEquals(IdentityAssociationOutcome.CONFLICT_CUSTOMIZED, result.outcome)
    assertTrue(
      result.conflictingFields.containsAll(
        listOf(
          "biographySource",
          "biographyLanguage",
          "occupationsJson",
          "occupationSource",
          "photoReference",
          "photoSource",
          "photoLocalPath",
        )
      )
    )
    assertNull(db.contributorDao().getContributorById(92)?.canonicalContributorId)
    assertEquals(
      "manual;license=CC BY;attribution=A",
      db.contributorDao().getContributorById(91)?.photoSource,
    )
    assertEquals(
      "manual;license=CC0;attribution=B",
      db.contributorDao().getContributorById(92)?.photoSource,
    )

    // Customized data only on the losing side would be hidden by the
    // confirmed canonical presentation, so it blocks instead of vanishing.
    insertContributor(
      93, "Autora Confirmada",
      state = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
      externalIdsJson = """{"openlibrary_author":"OL93A"}""",
      biography = "Bio externa",
    )
    insertContributor(
      94, "Autora Confirmada",
      biography = "Bio minha", customized = true, biographySource = "manual",
    )
    val hidden = identity.associateLocal(94, 93)
    assertEquals(IdentityAssociationOutcome.CONFLICT_CUSTOMIZED, hidden.outcome)
    assertTrue(hidden.conflictingFields.contains("biography"))
    assertNull(db.contributorDao().getContributorById(94)?.canonicalContributorId)
  }

  // 5A.1 minor: external search failure is an error state, not empty.
  @Test
  fun externalSearchFailureIsDistinctFromNoCandidates() = runBlocking {
    seedRealRecords()
    candidateSource.failOpenLibrary = true
    candidateSource.failWikidata = true
    val searched = identity.searchExternalCandidates("Machado de Assis")
    assertTrue(searched.candidates.isEmpty())
    assertEquals(setOf("openlibrary", "wikidata"), searched.failedSources)
    val viewModel = AuthorDetailViewModel(11, profile, null, identity)
    withTimeout(5_000) { viewModel.uiState.first { !it.isLoading } }
    viewModel.openIdentify()
    val state =
      withTimeout(5_000) {
        viewModel.uiState.first { it.identify.isOpen && !it.identify.isSearching }
      }
    assertTrue(state.identify.searchFailed)
    assertTrue(state.identify.externalCandidates.isEmpty())
  }

  // 5A.1 minor: enrichment revalidates canonical identity after network.
  @Test
  fun enrichmentRevalidatesCanonicalAfterNetworkBeforePersisting() = runBlocking {
    seedRealRecords()
    insertContributor(101, "Outra Pessoa")
    val source = FakeEnrichmentSource()
    source.openLibrary =
      OpenLibraryAuthorData(olid = "OL23919A", biography = "Bio que não entra.")
    source.onFetch = {
      // Association happens while the source is answering: #13 becomes an
      // alias, so enrichment must not persist onto it afterwards.
      db.contributorDao().updateCanonicalContributorId(13, 101)
    }
    val enrichment = ContributorEnrichmentRepository(db.contributorDao(), source)
    val result = enrichment.enrichIfNeeded(13, forceRefresh = true)
    assertEquals(ContributorEnrichmentOutcome.FAILED, result.outcome)
    assertEquals("Joanne Rowling bio.", db.contributorDao().getContributorById(13)?.biography)
    assertEquals(101L, db.contributorDao().getContributorById(13)?.canonicalContributorId)
  }

  // 5A.1 minor: continuity reuses one associated group instead of minting a
  // third row when canonical and alias are both linked to the work.
  @Test
  fun continuityReusesAssociatedGroupWithoutThirdRow() = runBlocking {
    insertWork(201, "Obra Continuidade", "Autora Continuidade")
    insertContributor(201, "Autora Continuidade")
    insertContributor(202, "Autora Continuidade", canonicalId = 201)
    link(201, 201)
    link(201, 202)
    libraryRepository().addEditionFromReview(
      201,
      BookReviewSubmission(
        title = "Obra Continuidade",
        contributors = listOf(CandidateContributor(name = "Autora Continuidade")),
      ),
    )
    val rows = db.contributorDao().findAllByNormalizedName("autora continuidade")
    assertEquals(listOf(201L, 202L), rows.map { it.id })
    val linkedIds = db.contributorDao().getContributorsForWork(201).map { it.contributorId }
    assertTrue(linkedIds.contains(201L))
  }


  // 5A.1 minor: Wikidata candidates must be declared human (P31=Q5).
  @Test
  fun wikidataCandidatesRequireHumanEntity() = runBlocking {
    val client =
      OkHttpClient.Builder()
        .addInterceptor { chain ->
          val url = chain.request().url.toString()
          val body =
            when {
              "wbsearchentities" in url ->
                """
                {"search":[
                  {"id":"Q1","label":"Machado de Assis","description":"museum"},
                  {"id":"Q2","label":"Machado de Assis","description":"writer"}
                ]}
                """.trimIndent()
              "ids=Q1" in url ->
                """
                {"entities":{"Q1":{
                  "labels":{"pt":{"value":"Machado de Assis"}},
                  "descriptions":{"pt":{"value":"museu"}},
                  "claims":{"P31":[{"mainsnak":{"datavalue":{"value":{"id":"Q33506"}}}}]}
                }}}
                """.trimIndent()
              "ids=Q2" in url ->
                """
                {"entities":{"Q2":{
                  "labels":{"pt":{"value":"Machado de Assis"}},
                  "descriptions":{"pt":{"value":"escritor"}},
                  "claims":{"P31":[{"mainsnak":{"datavalue":{"value":{"id":"Q5"}}}}]}
                }}}
                """.trimIndent()
              else -> "{}"
            }
          Response.Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()
        }
        .build()
    val source =
      HttpAuthorIdentityCandidateSource(
        client = client,
        enrichmentSource = HttpContributorEnrichmentSource(client = client),
      )
    val candidates = source.searchWikidataAuthors("Machado de Assis")
    assertEquals(listOf("Q2"), candidates.map { it.wikidataQid })
  }


  // 5A.2 correction 3: repeated Identificar taps/callbacks open one flow
  // and run one search; the guard is in the ViewModel, not only the button.
  @Test
  fun repeatedOpenIdentifyOpensOneFlowAndSearchesOnce() = runBlocking {
    seedRealRecords()
    val viewModel = AuthorDetailViewModel(11, profile, null, identity)
    withTimeout(5_000) { viewModel.uiState.first { !it.isLoading } }
    viewModel.openIdentify()
    viewModel.openIdentify()
    viewModel.openIdentify()
    val state =
      withTimeout(5_000) {
        viewModel.uiState.first { it.identify.isOpen && !it.identify.isSearching }
      }
    assertTrue(state.identify.isOpen)
    assertEquals(1, candidateSource.searchCalls)
    // Closing and reopening is a fresh flow, still exactly one search each.
    viewModel.closeIdentify()
    viewModel.openIdentify()
    withTimeout(5_000) {
      viewModel.uiState.first { it.identify.isOpen && !it.identify.isSearching }
    }
    assertEquals(2, candidateSource.searchCalls)
  }

  // 5A.2 corrections 1+2: a refused association closes the sheet and the
  // conflict stays visible on the profile; retry revalidates in the domain
  // and conflicts again without writing; dismiss clears the surface.
  @Test
  fun associationFailureSurfacesOutsideSheetAndRetryRevalidates() = runBlocking {
    insertWork(301, "Obra A", "Autora Conflito")
    insertWork(302, "Obra B", "Autora Conflito")
    insertContributor(
      301, "Autora Conflito", biography = "Bio minha A", customized = true,
      biographySource = "manual",
    )
    insertContributor(
      302, "Autora Conflito", biography = "Bio minha B", customized = true,
      biographySource = "manual",
    )
    link(301, 301)
    link(302, 302)
    val viewModel = AuthorDetailViewModel(301, profile, null, identity)
    withTimeout(5_000) { viewModel.uiState.first { !it.isLoading } }
    viewModel.openIdentify()
    val ready =
      withTimeout(5_000) {
        viewModel.uiState.first { it.identify.isOpen && !it.identify.isSearching }
      }
    viewModel.selectLocalCandidate(ready.identify.localCandidates.single())
    viewModel.confirmPending()
    val failed =
      withTimeout(5_000) {
        viewModel.uiState.first {
          it.operationError != null && !it.identify.isOperationInFlight
        }
      }
    assertEquals(AuthorOperationErrorKind.CONFLICT, failed.operationError?.kind)
    assertTrue(failed.operationError?.canRetry == true)
    assertTrue(!failed.identify.isOpen)
    assertNull(db.contributorDao().getContributorById(302)?.canonicalContributorId)

    // Retry passes through domain validation again and is refused again;
    // the in-flight lock was released after the first failure.
    viewModel.retryOperation()
    val retried =
      withTimeout(5_000) {
        viewModel.uiState.first {
          it.operationError != null && !it.identify.isOperationInFlight
        }
      }
    assertEquals(AuthorOperationErrorKind.CONFLICT, retried.operationError?.kind)
    assertNull(db.contributorDao().getContributorById(302)?.canonicalContributorId)

    viewModel.dismissOperationError()
    val dismissed =
      withTimeout(5_000) { viewModel.uiState.first { it.operationError == null } }
    assertNull(dismissed.operationError)
  }

  // 5A.2 corrections 1+2+3: an unexpected persistence exception is caught,
  // surfaced as FAILED outside the sheet, and releases the in-flight lock
  // (a retry runs and fails the same way instead of deadlocking).
  @Test
  fun persistenceExceptionSurfacesAndReleasesLock() = runBlocking {
    seedRealRecords()
    // Marco 5A.3: a closed Room database answers NOT_FOUND instead of
    // throwing, which is now (correctly) a non-retryable INVALID. A real
    // SQLite trigger aborting the identifier update exercises the true
    // persistence-exception path instead.
    db.openHelper.writableDatabase.execSQL(
      "CREATE TRIGGER fail_external_ids_update " +
        "BEFORE UPDATE OF externalIdsJson ON contributors " +
        "BEGIN SELECT RAISE(ABORT, 'disk gone'); END"
    )
    val brokenIdentity = identity
    val viewModel = AuthorDetailViewModel(11, profile, null, brokenIdentity)
    withTimeout(5_000) { viewModel.uiState.first { !it.isLoading } }
    viewModel.openIdentify()
    withTimeout(5_000) {
      viewModel.uiState.first { it.identify.isOpen && !it.identify.isSearching }
    }
    viewModel.selectExternalCandidate(
      ExternalAuthorCandidate(
        name = "Machado de Assis",
        openLibraryOlid = "OL93286A",
        sources = setOf("openlibrary"),
      )
    )
    viewModel.confirmPending()
    viewModel.openIdentify() // refused while the write is in flight / open
    val failed =
      withTimeout(5_000) {
        viewModel.uiState.first {
          it.operationError != null && !it.identify.isOperationInFlight
        }
      }
    assertEquals(AuthorOperationErrorKind.FAILED, failed.operationError?.kind)
    assertTrue(!failed.identify.isOpen)
    assertNull(db.contributorDao().getContributorById(11)?.externalIdsJson)

    viewModel.retryOperation()
    val retried =
      withTimeout(5_000) {
        viewModel.uiState.first {
          it.operationError != null && !it.identify.isOperationInFlight
        }
      }
    assertEquals(AuthorOperationErrorKind.FAILED, retried.operationError?.kind)
  }

  // 5A.2 correction 4: any single customized photograph component protects
  // the whole package from enrichment overwrite/deletion.
  @Test
  fun isolatedCustomizedPhotoComponentsAreProtectedFromEnrichment() = runBlocking {
    val source = FakeEnrichmentSource()
    source.openLibrary =
      OpenLibraryAuthorData(olid = "OL400A", biography = "Bio externa.", photoIds = listOf(999))
    val enrichment = ContributorEnrichmentRepository(db.contributorDao(), source)
    val localFile = File.createTempFile("customized-photo", ".jpg")
    localFile.writeText("minha foto")
    try {
      // reference only, provenance only, license only, attribution only,
      // local path only, timestamp only.
      val variants: List<Triple<String?, String?, String?>> =
        listOf(
          Triple("manual:ref", null, null),
          Triple(null, "manual", null),
          Triple(null, "manual;license=CC BY", null),
          Triple(null, "manual;attribution=Eu", null),
          Triple(null, null, localFile.absolutePath),
          Triple(null, null, null),
        )
      variants.forEachIndexed { index, (reference, photoSource, localPath) ->
        val id = 400L + index
        insertContributor(
          id, "Autora Foto $index",
          state = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
          externalIdsJson = """{"openlibrary_author":"OL400A"}""",
          customized = true,
          photoReference = reference,
          photoSource = photoSource,
          photoLocalPath = localPath,
          photoLocalStoredAtEpochMillis = if (index == 5) 123456L else null,
        )
        enrichment.enrichIfNeeded(id, forceRefresh = true)
        val saved = db.contributorDao().getContributorById(id)!!
        assertEquals("variant $index reference", reference, saved.photoReference)
        assertEquals("variant $index source", photoSource, saved.photoSource)
        assertEquals("variant $index path", localPath, saved.photoLocalPath)
        assertEquals(
          "variant $index timestamp",
          if (index == 5) 123456L else null,
          saved.photoLocalStoredAtEpochMillis,
        )
      }
      assertTrue(localFile.exists())
    } finally {
      localFile.delete()
    }
  }

  // 5A.2 correction 4: incompatible customized packages block association
  // without partial writes; unassociation preserves the original package.
  @Test
  fun incompatiblePhotoPackagesBlockAndUnassociatePreservesPackage() = runBlocking {
    insertContributor(
      501, "Autora Pacote", customized = true,
      photoReference = null, photoSource = "manual;license=CC BY",
    )
    insertContributor(
      502, "Autora Pacote", customized = true,
      photoReference = null, photoSource = "manual;attribution=Outra",
    )
    val blocked = identity.associateLocal(501, 502)
    assertEquals(IdentityAssociationOutcome.CONFLICT_CUSTOMIZED, blocked.outcome)
    assertNull(db.contributorDao().getContributorById(502)?.canonicalContributorId)
    assertEquals(
      "manual;license=CC BY",
      db.contributorDao().getContributorById(501)?.photoSource,
    )
    assertEquals(
      "manual;attribution=Outra",
      db.contributorDao().getContributorById(502)?.photoSource,
    )

    insertContributor(503, "Autora Pacote Dois")
    insertContributor(
      504, "Autora Pacote Dois", customized = true, canonicalId = 503,
      photoReference = null, photoSource = "manual;license=CC0;attribution=Eu",
      photoLocalPath = "/tmp/minha.jpg", photoLocalStoredAtEpochMillis = 777L,
    )
    val undone = identity.unassociate(504)
    assertEquals(IdentityAssociationOutcome.UNASSOCIATED, undone.outcome)
    val saved = db.contributorDao().getContributorById(504)!!
    assertNull(saved.canonicalContributorId)
    assertEquals("manual;license=CC0;attribution=Eu", saved.photoSource)
    assertEquals("/tmp/minha.jpg", saved.photoLocalPath)
    assertEquals(777L, saved.photoLocalStoredAtEpochMillis)
  }

  // 5A.2 presentation A+B: Book Detail keeps the local (even customized)
  // credited name while identity resolves canonically; Author Detail lists
  // distinct local variants only, never the canonical name repeated.
  @Test
  fun localCreditedNameAndAuthorDetailVariants() = runBlocking {
    val credited =
      WorkContributor(
        contributorId = 3,
        name = "J.K. Rowling",
        canonicalContributorId = 13,
        identityResolutionState = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
        isEditorialDataCustomized = true,
      )
    val compact = credited.toAuthorPresentation()
    assertEquals("J.K. Rowling", compact.name)
    assertEquals(13L, compact.contributorId)
    assertEquals(3L, compact.originContributorId)

    assertEquals(
      listOf("J.K. Rowling", "Joanne Rowling"),
      localNameVariants(
        "J. K. Rowling",
        listOf(
          "J. K. Rowling",
          "J.K. Rowling",
          "  j.k.   rowling ",
          "Joanne Rowling",
          "JOANNE ROWLING",
          "j. k. rowling",
        ),
      ),
    )
    assertEquals(
      emptyList<String>(),
      localNameVariants("Machado de Assis", listOf("Machado de Assis")),
    )

    seedRealRecords()
    identity.associateLocal(3, 13)
    val viewModel = AuthorDetailViewModel(13, profile, null, identity)
    val state = withTimeout(5_000) { viewModel.uiState.first { !it.isLoading } }
    assertEquals("J. K. Rowling", state.presentation?.name)
    assertEquals(listOf("J.K. Rowling"), state.presentation?.localNameVariants)
  }


  // 5A.3 blocker A: unassociation flips the top-level in-flight state
  // synchronously (navigation guard + progress read it even without a
  // sheet), duplicate callbacks during the write do not double-run, and
  // returning with a fresh ViewModel recognizes the concluded state from
  // the database instead of offering a blind retry.
  @Test
  fun unassociateInFlightStateAndReturnRecognizesConcludedWrite() = runBlocking {
    insertContributor(601, "Autora Retorno")
    insertContributor(602, "Autora Retorno", canonicalId = 601)
    val viewModel = AuthorDetailViewModel(602, profile, null, identity)
    val opened =
      withTimeout(5_000) { viewModel.uiState.first { !it.isLoading && it.isAlias } }
    assertTrue(opened.isAlias)
    viewModel.unassociate()
    // Synchronous: no interval where the write runs unprotected.
    assertTrue(viewModel.uiState.value.isIdentityOperationInFlight)
    viewModel.unassociate()
    viewModel.retryOperation()
    val done =
      withTimeout(5_000) {
        viewModel.uiState.first {
          !it.isIdentityOperationInFlight &&
            it.identify.lastOutcome == IdentityAssociationOutcome.UNASSOCIATED
        }
      }
    assertNull(done.operationError)
    assertNull(db.contributorDao().getContributorById(602)?.canonicalContributorId)

    // Return after success: fresh ViewModel reads the real state.
    val returned = AuthorDetailViewModel(602, profile, null, identity)
    val returnedState =
      withTimeout(5_000) { returned.uiState.first { !it.isLoading } }
    assertTrue(!returnedState.isAlias)
    assertNull(returnedState.operationError)
    assertTrue(!returnedState.isIdentityOperationInFlight)
  }

  // 5A.3 blockers A+C: after a refused association the record is still
  // unresolved on return (recovery offered from real state); once the
  // intended end state already holds in the database, retry reconciles
  // to success without repeating the write.
  @Test
  fun retryReconcilesAlreadyAppliedAssociationWithoutRepeating() = runBlocking {
    insertContributor(
      611, "Autora Reconcilia", biography = "Bio A", customized = true,
      biographySource = "manual",
    )
    insertContributor(
      612, "Autora Reconcilia", biography = "Bio B", customized = true,
      biographySource = "manual",
    )
    val viewModel = AuthorDetailViewModel(611, profile, null, identity)
    withTimeout(5_000) { viewModel.uiState.first { !it.isLoading } }
    viewModel.openIdentify()
    val ready =
      withTimeout(5_000) {
        viewModel.uiState.first { it.identify.isOpen && !it.identify.isSearching }
      }
    viewModel.selectLocalCandidate(ready.identify.localCandidates.single())
    viewModel.confirmPending()
    val failed =
      withTimeout(5_000) {
        viewModel.uiState.first {
          it.operationError != null && !it.isIdentityOperationInFlight
        }
      }
    assertEquals(AuthorOperationErrorKind.CONFLICT, failed.operationError?.kind)
    assertTrue(failed.operationError?.canRetry == true)

    // The write lands through another path before the user retries
    // (interface disappeared while it committed).
    db.contributorDao().updateCanonicalContributorId(612, 611)
    viewModel.retryOperation()
    val reconciled =
      withTimeout(5_000) {
        viewModel.uiState.first {
          !it.isIdentityOperationInFlight &&
            it.identify.lastOutcome ==
              IdentityAssociationOutcome.ALREADY_SAME_GROUP
        }
      }
    assertNull(reconciled.operationError)
    assertEquals(
      611L,
      db.contributorDao().getContributorById(612)?.canonicalContributorId,
    )
    // Lock released and nothing left to retry.
    viewModel.retryOperation()
    assertTrue(!viewModel.uiState.value.isIdentityOperationInFlight)
  }

  // 5A.3 blocker C: an invalid external confirmation is not a transient
  // failure: truthful INVALID error, no retry offered, retry is a no-op,
  // and nothing is written. Absence of candidates is likewise not a
  // persistence failure.
  @Test
  fun invalidConfirmationIsNotRetryableAndEmptySearchIsNotFailure() = runBlocking {
    seedRealRecords()
    val viewModel = AuthorDetailViewModel(11, profile, null, identity)
    withTimeout(5_000) { viewModel.uiState.first { !it.isLoading } }
    viewModel.openIdentify()
    val ready =
      withTimeout(5_000) {
        viewModel.uiState.first { it.identify.isOpen && !it.identify.isSearching }
      }
    // No external candidates configured: empty, not failed, no error.
    assertTrue(ready.identify.externalCandidates.isEmpty())
    assertTrue(!ready.identify.searchFailed)
    assertNull(ready.operationError)

    viewModel.selectExternalCandidate(
      ExternalAuthorCandidate(
        name = "Machado de Assis",
        openLibraryOlid = "not-an-olid",
        sources = setOf("openlibrary"),
      )
    )
    viewModel.confirmPending()
    val invalid =
      withTimeout(5_000) {
        viewModel.uiState.first {
          it.operationError != null && !it.isIdentityOperationInFlight
        }
      }
    assertEquals(AuthorOperationErrorKind.INVALID, invalid.operationError?.kind)
    assertTrue(invalid.operationError?.canRetry == false)
    assertNull(db.contributorDao().getContributorById(11)?.externalIdsJson)

    // Retry cannot loop: it is a no-op and the lock stays released.
    viewModel.retryOperation()
    viewModel.retryOperation()
    assertTrue(!viewModel.uiState.value.isIdentityOperationInFlight)
    assertEquals(
      AuthorOperationErrorKind.INVALID,
      viewModel.uiState.value.operationError?.kind,
    )
    assertNull(db.contributorDao().getContributorById(11)?.externalIdsJson)
  }

  private fun createSchema(raw: SQLiteDatabase, version: Int) {
    val schemaFile =
      listOf(
          File("schemas/com.example.core.data.local.db.DipeLibrisDatabase/$version.json"),
          File("app/schemas/com.example.core.data.local.db.DipeLibrisDatabase/$version.json"),
        )
        .firstOrNull { it.exists() }
        ?: error("Exported Room schema $version.json not found")
    val database =
      Json.parseToJsonElement(schemaFile.readText()).jsonObject.getValue("database").jsonObject
    database.getValue("entities").jsonArray.forEach { entityElement ->
      val entity = entityElement.jsonObject
      val tableName = entity.getValue("tableName").jsonPrimitive.content
      raw.execSQL(
        entity.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", tableName)
      )
      entity["indices"]?.jsonArray?.forEach { indexElement ->
        raw.execSQL(
          indexElement.jsonObject
            .getValue("createSql")
            .jsonPrimitive
            .content
            .replace("\${TABLE_NAME}", tableName)
        )
      }
    }
    database["setupQueries"]?.jsonArray?.forEach { query ->
      raw.execSQL(query.jsonPrimitive.content)
    }
  }
}
