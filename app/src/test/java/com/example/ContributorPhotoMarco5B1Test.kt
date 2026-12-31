package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.bibliographic.network.ContributorEnrichmentSource
import com.example.core.bibliographic.network.OpenLibraryAuthorData
import com.example.core.bibliographic.network.WikidataAuthorData
import com.example.core.data.local.db.ContributorEntity
import com.example.core.data.local.db.DipeLibrisDatabase
import com.example.core.data.local.media.ContributorPhotoReference
import com.example.core.data.local.media.ContributorPhotoReferences
import com.example.core.data.local.media.ContributorPhotoStorage
import com.example.core.data.local.media.InternalContributorPhotoStorage
import com.example.core.data.local.media.StoredContributorPhoto
import com.example.core.data.repository.ContributorEnrichmentOutcome
import com.example.core.data.repository.ContributorEnrichmentRepository
import com.example.core.data.repository.ContributorIdentityRepository
import com.example.core.model.BibliographicMath
import com.example.feature.author.toAuthorPresentation
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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

/**
 * Marco 5B.1: declared cross-reference completion, multiple independently
 * provenanced photographs, fallback eligibility and exact attribution.
 * Remote answers are controlled fakes; the Rowling identifiers and Commons
 * photograph metadata mirror the real declared records.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ContributorPhotoMarco5B1Test {

  private lateinit var context: Context
  private lateinit var db: DipeLibrisDatabase
  private lateinit var tempRoot: File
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

  private class FakePhotoStorage(private val root: File) : ContributorPhotoStorage {
    val failReferences = mutableSetOf<String>()
    var storeCalls = 0

    init {
      root.mkdirs()
    }

    override suspend fun store(
      contributorId: Long,
      photoReference: String,
      downloadUrl: String,
    ): StoredContributorPhoto? {
      storeCalls++
      if (photoReference in failReferences) return null
      val file =
        File(root, InternalContributorPhotoStorage.fileNameFor(contributorId, photoReference))
      if (!file.exists()) file.writeText("valid-photo")
      return StoredContributorPhoto(file.absolutePath, 640, 800, file.length(), false)
    }

    override suspend fun resolveValidFile(localPath: String?): File? {
      if (localPath.isNullOrBlank()) return null
      val file = File(localPath)
      return file.takeIf {
        it.parentFile?.canonicalFile == root.canonicalFile &&
          it.isFile &&
          it.readText() == "valid-photo"
      }
    }

    override suspend fun deleteManaged(localPath: String?) {
      if (localPath.isNullOrBlank()) return
      val file = File(localPath)
      if (file.parentFile?.canonicalFile == root.canonicalFile) file.delete()
    }

    override suspend fun cleanupOrphans(
      validLocalPaths: Set<String>,
      minAgeMillis: Long,
      nowMillis: Long,
    ): Int = 0
  }

  private lateinit var source: FakeSource
  private lateinit var storage: FakePhotoStorage
  private lateinit var identity: ContributorIdentityRepository
  private lateinit var repo: ContributorEnrichmentRepository

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    tempRoot = Files.createTempDirectory("contributor-photo-5b1").toFile()
    db =
      Room.inMemoryDatabaseBuilder(context, DipeLibrisDatabase::class.java)
        .addCallback(DipeLibrisDatabase.SEED_CALLBACK)
        .allowMainThreadQueries()
        .build()
    source = FakeSource()
    storage = FakePhotoStorage(File(tempRoot, "contributor_photos"))
    identity =
      ContributorIdentityRepository(
        contributorDao = db.contributorDao(),
        database = db,
      )
    repo =
      ContributorEnrichmentRepository(
        contributorDao = db.contributorDao(),
        source = source,
        photoStorage = storage,
        clock = { now },
        identityRepository = identity,
      )
  }

  @After
  fun tearDown() {
    db.close()
    tempRoot.deleteRecursively()
  }

  private suspend fun insert(row: ContributorEntity): ContributorEntity {
    val id = db.contributorDao().insertContributor(row)
    return db.contributorDao().getContributorById(id)!!
  }

  private fun confirmed(
    id: Long = 0,
    name: String = "J. K. Rowling",
    idsJson: String? = """{"openlibrary_author":"OL23919A"}""",
    photoReference: String? = "openlibrary:5543033",
    photoSource: String? =
      "openlibrary;license=not-provided-by-api;attribution=Open Library",
    canonicalId: Long? = null,
    state: String = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
  ) =
    ContributorEntity(
      id = id,
      name = name,
      normalizedName = BibliographicMath.normalizeText(name),
      canonicalContributorId = canonicalId,
      externalIdsJson = idsJson,
      photoReference = photoReference,
      photoSource = photoSource,
      identityResolutionState = state,
    )

  private fun references(row: ContributorEntity) =
    ContributorPhotoReferences.effective(
      photoReferencesJson = row.photoReferencesJson,
      photoReference = row.photoReference,
      photoSource = row.photoSource,
      photoLocalPath = row.photoLocalPath,
      photoLocalStoredAtEpochMillis = row.photoLocalStoredAtEpochMillis,
    )

  @Test
  fun rowlingCrossReferenceUnlocksWikidataAndCommonsFallback() = runBlocking {
    val machado11 = insert(confirmed(id = 11, name = "Machado de Assis", idsJson = null,
      photoReference = null, photoSource = null,
      state = ContributorEntity.IDENTITY_UNRESOLVED))
    val machado12 = insert(confirmed(id = 12, name = "Machado de Assis", idsJson = null,
      photoReference = null, photoSource = null,
      state = ContributorEntity.IDENTITY_UNRESOLVED))
    val rowlingAlias = insert(confirmed(id = 3, name = "J.K. Rowling", idsJson = null,
      photoReference = null, photoSource = null,
      state = ContributorEntity.IDENTITY_UNRESOLVED))
    val rowling = insert(confirmed(id = 13))
    source.openLibrary =
      OpenLibraryAuthorData(
        olid = "OL23919A",
        biography = "British author.",
        photoIds = listOf(5543033L),
        wikidataQid = "Q34660",
      )
    source.wikidata =
      WikidataAuthorData(
        qid = "Q34660",
        description = "escritora britânica",
        descriptionLanguage = "pt",
        nationality = "Reino Unido",
        occupations = listOf("escritora"),
        imageFileName = "J. K. Rowling 2010.jpg",
        imageLicense = "CC BY 2.0",
        imageArtist = "Daniel Ogren",
        imageAttribution = "Daniel Ogren",
        openLibraryId = "OL23919A",
      )

    val result = repo.enrichIfNeeded(rowling.id, forceRefresh = true)

    assertEquals(ContributorEnrichmentOutcome.ENRICHED, result.outcome)
    assertEquals(1, source.openLibraryCalls)
    assertEquals(1, source.wikidataCalls)
    val saved = db.contributorDao().getContributorById(13)!!
    assertTrue(saved.externalIdsJson!!.contains("OL23919A"))
    assertTrue(saved.externalIdsJson!!.contains("Q34660"))
    val photos = references(saved)
    assertEquals(
      listOf(
        "wikimedia-commons:J. K. Rowling 2010.jpg",
        "openlibrary:5543033",
      ),
      photos.map { it.reference },
    )
    assertEquals("CC BY 2.0", photos[0].license)
    assertEquals("Daniel Ogren", photos[0].attribution)
    assertNotNull(photos[0].localPath)
    assertEquals("not-provided-by-api", photos[1].license)
    assertEquals("Open Library", photos[1].attribution)
    assertNull(photos[1].localPath)
    assertEquals(photos[0].reference, saved.photoReference)

    val presentation = saved.toAuthorPresentation()
    // Two persisted photographs become three display attempts: Commons
    // local, the same Commons reference remotely if that file is corrupt,
    // then the independent Open Library fallback.
    assertEquals(3, presentation.photos.size)
    assertEquals(
      listOf(photos[0].reference, photos[0].reference, photos[1].reference),
      presentation.photos.map { it.stableId },
    )
    assertTrue(presentation.photos[0].creditText.contains("Daniel Ogren"))
    assertTrue(presentation.photos[0].creditText.contains("CC BY 2.0"))
    assertEquals(
      presentation.photos[0].creditText,
      presentation.photos[1].creditText,
    )
    assertTrue(presentation.photos[2].creditText.contains("Open Library"))

    // Nobody was associated automatically and the alias received no IDs.
    assertNull(db.contributorDao().getContributorById(machado11.id)!!.canonicalContributorId)
    assertNull(db.contributorDao().getContributorById(machado12.id)!!.canonicalContributorId)
    assertNull(db.contributorDao().getContributorById(rowlingAlias.id)!!.canonicalContributorId)
    assertNull(db.contributorDao().getContributorById(rowlingAlias.id)!!.externalIdsJson)
  }

  @Test
  fun wikidataCrossReferencePersistsOlidAndAllOpenLibraryPhotos() = runBlocking {
    val row =
      insert(
        confirmed(
          name = "Autor Wikidata",
          idsJson = """{"wikidata_author":"Q42"}""",
          photoReference = null,
          photoSource = null,
        )
      )
    source.wikidata =
      WikidataAuthorData(
        qid = "Q42",
        description = "autor",
        descriptionLanguage = "pt",
        openLibraryId = "OL123456A",
      )
    source.openLibrary =
      OpenLibraryAuthorData(
        olid = "OL123456A",
        biography = "Author biography.",
        photoIds = listOf(111L, 222L),
        wikidataQid = "Q42",
      )

    assertEquals(
      ContributorEnrichmentOutcome.ENRICHED,
      repo.enrichIfNeeded(row.id, forceRefresh = true).outcome,
    )
    val saved = db.contributorDao().getContributorById(row.id)!!
    assertTrue(saved.externalIdsJson!!.contains("OL123456A"))
    assertTrue(saved.externalIdsJson!!.contains("Q42"))
    assertEquals(
      listOf("openlibrary:111", "openlibrary:222"),
      references(saved).map { it.reference },
    )
  }

  @Test
  fun emptyCrossReferencePreservesExistingIdentifier() = runBlocking {
    val row = insert(confirmed())
    source.openLibrary =
      OpenLibraryAuthorData(
        olid = "OL23919A",
        biography = "British author.",
        photoIds = listOf(5543033L),
        wikidataQid = null,
      )

    repo.enrichIfNeeded(row.id, forceRefresh = true)

    val saved = db.contributorDao().getContributorById(row.id)!!
    assertEquals("""{"openlibrary_author":"OL23919A"}""", saved.externalIdsJson)
    assertEquals(0, source.wikidataCalls)
    assertEquals(
      ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
      saved.identityResolutionState,
    )
  }

  @Test
  fun crossReferenceOwnedByAnotherGroupConflictsWithoutCopyOrMerge() = runBlocking {
    val owner =
      insert(
        confirmed(
          name = "Outra Pessoa",
          idsJson = """{"wikidata_author":"Q34660"}""",
          photoReference = null,
          photoSource = null,
        )
      )
    val rowling = insert(confirmed())
    source.openLibrary =
      OpenLibraryAuthorData(
        olid = "OL23919A",
        biography = "Must not merge.",
        photoIds = listOf(5543033L),
        wikidataQid = "Q34660",
      )

    val result = repo.enrichIfNeeded(rowling.id, forceRefresh = true)

    assertEquals(ContributorEnrichmentOutcome.CONFLICT_DETECTED, result.outcome)
    val saved = db.contributorDao().getContributorById(rowling.id)!!
    assertEquals(ContributorEntity.IDENTITY_CONFLICT, saved.identityResolutionState)
    assertEquals("""{"openlibrary_author":"OL23919A"}""", saved.externalIdsJson)
    assertNull(saved.biography)
    assertNull(saved.canonicalContributorId)
    assertEquals(
      """{"wikidata_author":"Q34660"}""",
      db.contributorDao().getContributorById(owner.id)!!.externalIdsJson,
    )
    assertEquals(0, source.wikidataCalls)
  }

  @Test
  fun aliasEnrichmentWritesCrossReferenceOnlyOnCanonical() = runBlocking {
    val canonical = insert(confirmed(id = 13))
    val alias =
      insert(
        confirmed(
          id = 3,
          name = "J.K. Rowling",
          idsJson = null,
          photoReference = null,
          photoSource = null,
          canonicalId = canonical.id,
          state = ContributorEntity.IDENTITY_UNRESOLVED,
        )
      )
    source.openLibrary =
      OpenLibraryAuthorData(
        olid = "OL23919A",
        photoIds = listOf(5543033L),
        wikidataQid = "Q34660",
      )
    source.wikidata = WikidataAuthorData(qid = "Q34660", openLibraryId = "OL23919A")

    repo.enrichIfNeeded(alias.id, forceRefresh = true)

    assertNull(db.contributorDao().getContributorById(alias.id)!!.externalIdsJson)
    assertTrue(
      db.contributorDao().getContributorById(canonical.id)!!
        .externalIdsJson!!.contains("Q34660")
    )
  }

  @Test
  fun failedCommonsDownloadRetainsReferenceAndOpenLibraryFallback() = runBlocking {
    val row = insert(confirmed())
    val commonsReference = "wikimedia-commons:J. K. Rowling 2010.jpg"
    storage.failReferences += commonsReference
    source.openLibrary =
      OpenLibraryAuthorData(
        olid = "OL23919A",
        photoIds = listOf(5543033L),
        wikidataQid = "Q34660",
      )
    source.wikidata =
      WikidataAuthorData(
        qid = "Q34660",
        imageFileName = "J. K. Rowling 2010.jpg",
        imageLicense = "CC BY 2.0",
        imageArtist = "Daniel Ogren",
        imageAttribution = "Daniel Ogren",
        openLibraryId = "OL23919A",
      )

    repo.enrichIfNeeded(row.id, forceRefresh = true)

    val saved = db.contributorDao().getContributorById(row.id)!!
    val photos = references(saved)
    assertEquals(
      listOf("openlibrary:5543033", commonsReference),
      photos.map { it.reference },
    )
    assertNull(photos[1].localPath)
    assertEquals("Daniel Ogren", photos[1].attribution)
    assertEquals("openlibrary:5543033", saved.photoReference)
  }

  @Test
  fun attributionIncompleteCommonsPhotoIsRetainedButNotDisplayed() = runBlocking {
    val row =
      insert(
        confirmed(
          name = "Autor Sem Crédito",
          idsJson = """{"wikidata_author":"Q42"}""",
          photoReference = null,
          photoSource = null,
        )
      )
    source.wikidata =
      WikidataAuthorData(
        qid = "Q42",
        imageFileName = "Sem Credito.jpg",
        imageLicense = "CC BY 4.0",
        imageArtist = null,
        imageAttribution = null,
      )

    repo.enrichIfNeeded(row.id, forceRefresh = true)

    val saved = db.contributorDao().getContributorById(row.id)!!
    assertEquals(1, references(saved).size)
    assertFalse(ContributorPhotoReferences.isDisplayEligible(references(saved).single()))
    assertTrue(saved.toAuthorPresentation().photos.isEmpty())
    assertNull(saved.toAuthorPresentation().photoModel)
    assertEquals(0, storage.storeCalls)
  }

  @Test
  fun unresolvedAndConflictNeverEnrichCrossReference() = runBlocking {
    val unresolved =
      insert(confirmed(state = ContributorEntity.IDENTITY_UNRESOLVED))
    val conflict =
      insert(
        confirmed(
          name = "Outra Rowling",
          state = ContributorEntity.IDENTITY_CONFLICT,
        )
      )
    source.openLibrary =
      OpenLibraryAuthorData(olid = "OL23919A", wikidataQid = "Q34660")

    assertEquals(
      ContributorEnrichmentOutcome.SKIPPED_IDENTITY,
      repo.enrichIfNeeded(unresolved.id, forceRefresh = true).outcome,
    )
    assertEquals(
      ContributorEnrichmentOutcome.SKIPPED_IDENTITY,
      repo.enrichIfNeeded(conflict.id, forceRefresh = true).outcome,
    )
    assertEquals(0, source.openLibraryCalls)
    assertFalse(
      db.contributorDao().getContributorById(unresolved.id)!!
        .externalIdsJson!!.contains("Q34660")
    )
  }

  @Test
  fun migration9To10ConvertsLegacyPhotoAndAssociatesNobody() = runBlocking {
    val dbName = "migration_v9_v10_test.db"
    context.deleteDatabase(dbName)
    val dbFile = context.getDatabasePath(dbName)
    dbFile.parentFile?.mkdirs()
    val raw = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
    try {
      createSchema(raw, 9)
      raw.execSQL(
        "INSERT INTO contributors (" +
          "id, name, normalizedName, canonicalContributorId, externalIdsJson, " +
          "photoReference, photoSource, photoLocalPath, " +
          "photoLocalStoredAtEpochMillis, identityResolutionState, " +
          "isEditorialDataCustomized) VALUES (" +
          "13, 'J. K. Rowling', 'j k rowling', NULL, " +
          "'{\"openlibrary_author\":\"OL23919A\"}', 'openlibrary:5543033', " +
          "'openlibrary;license=not-provided-by-api;attribution=Open Library', " +
          "NULL, NULL, 'CONFIRMED_EXTERNAL', 0)"
      )
      raw.execSQL(
        "INSERT INTO contributors (" +
          "id, name, normalizedName, canonicalContributorId, photoReference, " +
          "photoSource, photoLocalPath, photoLocalStoredAtEpochMillis, " +
          "identityResolutionState, isEditorialDataCustomized) VALUES (" +
          "14, 'Autor Commons', 'autor commons', NULL, " +
          "'wikimedia-commons:Foto.jpg', " +
          "'wikimedia-commons;license=CC BY 4.0;artist=Fotógrafa;" +
          "attribution=Fotógrafa;credit=Arquivo;" +
          "licenseUrl=https://creativecommons.org/licenses/by/4.0/', " +
          "'/data/contributor_photos/foto.jpg', 123456, " +
          "'CONFIRMED_EXTERNAL', 0)"
      )
      raw.execSQL(
        "INSERT INTO contributors (id, name, normalizedName, identityResolutionState) " +
          "VALUES (11, 'Machado de Assis', 'machado de assis', 'UNRESOLVED')"
      )
      raw.version = 9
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
      val rowling = dao.getContributorById(13)!!
      assertNull(rowling.canonicalContributorId)
      assertEquals("openlibrary:5543033", rowling.photoReference)
      val rowlingPhotos = references(rowling)
      assertEquals(1, rowlingPhotos.size)
      assertEquals("5543033", rowlingPhotos.single().externalId)
      assertEquals("not-provided-by-api", rowlingPhotos.single().license)
      assertEquals("Open Library", rowlingPhotos.single().attribution)

      val commons = dao.getContributorById(14)!!
      val commonsPhoto = references(commons).single()
      assertEquals("CC BY 4.0", commonsPhoto.license)
      assertEquals("https://creativecommons.org/licenses/by/4.0/", commonsPhoto.licenseUrl)
      assertEquals("Fotógrafa", commonsPhoto.artist)
      assertEquals("Arquivo", commonsPhoto.credit)
      assertEquals("/data/contributor_photos/foto.jpg", commonsPhoto.localPath)
      assertEquals(123456L, commonsPhoto.localStoredAtEpochMillis)
      assertNull(dao.getContributorById(11)!!.canonicalContributorId)
      assertNull(dao.getContributorById(11)!!.photoReferencesJson)
    } finally {
      migrated.close()
      context.deleteDatabase(dbName)
    }
  }

  @Test
  fun independentMetadataAndEligibilityStayPerReference() {
    val references =
      listOf(
        ContributorPhotoReference(
          reference = "wikimedia-commons:Sem Credito.jpg",
          source = "wikimedia-commons",
          license = "CC BY 4.0",
          preferenceOrder = 0,
        ),
        ContributorPhotoReference(
          reference = "openlibrary:5543033",
          source = "openlibrary",
          license = "not-provided-by-api",
          attribution = "Open Library",
          preferenceOrder = 1,
        ),
        ContributorPhotoReference(
          reference = "wikimedia-commons:Publica.jpg",
          source = "wikimedia-commons",
          license = "Public domain",
          preferenceOrder = 2,
        ),
      )
    val decoded = ContributorPhotoReferences.parse(
      ContributorPhotoReferences.encode(references)
    )
    assertEquals(references.map { it.reference }, decoded.map { it.reference })
    assertFalse(ContributorPhotoReferences.isDisplayEligible(decoded[0]))
    assertTrue(ContributorPhotoReferences.isDisplayEligible(decoded[1]))
    assertTrue(ContributorPhotoReferences.isDisplayEligible(decoded[2]))
    assertNull(decoded[1].artist)
    assertEquals("Open Library", decoded[1].attribution)
  }

  // Marco 5B.1.1 A: a divergent legacy mirror (reference/source of one
  // photograph, JSON primary another) must never receive the downloaded
  // file of the JSON photograph. The mirror write is complete: reference,
  // source, path and timestamp move together to the primary photograph,
  // while the divergent legacy reference keeps its own file claim.
  @Test
  fun divergentLegacyMirrorDownloadWritesCompleteMirror() = runBlocking {
    val commons = ContributorPhotoReference(
      reference = "wikimedia-commons:Primaria.jpg",
      source = "wikimedia-commons",
      externalId = "Primaria.jpg",
      license = "CC BY 4.0",
      artist = "Fotógrafa Primária",
      attribution = "Fotógrafa Primária",
      preferenceOrder = 0,
    )
    val row = insert(
      confirmed(
        name = "Autor Divergente",
        idsJson = """{"wikidata_author":"Q42"}""",
        photoReference = "openlibrary:999",
        photoSource = "openlibrary;license=not-provided-by-api;attribution=Open Library",
      ).copy(
        photoReferencesJson = ContributorPhotoReferences.encode(listOf(commons)),
        photoLocalPath = "/data/contributor_photos/legado-openlibrary.jpg",
        photoLocalStoredAtEpochMillis = 111L,
      )
    )

    val result = repo.enrichIfNeeded(row.id)

    assertEquals(ContributorEnrichmentOutcome.ENRICHED, result.outcome)
    val saved = db.contributorDao().getContributorById(row.id)!!
    val photos = references(saved)
    val commonsSaved = photos.first { it.reference == commons.reference }
    val legacySaved = photos.first { it.reference == "openlibrary:999" }
    assertNotNull(commonsSaved.localPath)
    assertTrue(commonsSaved.localPath!!.endsWith(
      InternalContributorPhotoStorage.fileNameFor(row.id, commons.reference)))
    // The legacy photograph keeps its own file; it was not overwritten by
    // the Commons download, and the mirror now describes the Commons
    // photograph completely instead of pairing its file with Open Library
    // identity/provenance.
    assertEquals("/data/contributor_photos/legado-openlibrary.jpg", legacySaved.localPath)
    assertEquals(commons.reference, saved.photoReference)
    assertEquals(commonsSaved.localPath, saved.photoLocalPath)
    assertEquals(now, saved.photoLocalStoredAtEpochMillis)
    assertTrue(saved.photoSource!!.startsWith("wikimedia-commons"))
    assertTrue(saved.photoSource!!.contains("license=CC BY 4.0"))
    assertTrue(saved.photoSource!!.contains("Fotógrafa Primária"))
  }

  // Marco 5B.1.1 B: rich JSON metadata wins over the sanitized legacy
  // mirror, attribution with ';' and significant internal spaces survives
  // read -> write -> read literally, and no reference borrows metadata
  // from another.
  @Test
  fun jsonMetadataWinsOverSanitizedLegacyMirror() {
    val attribution = "Fotógrafa  Áurea; arquivo = pessoal"
    val rich = ContributorPhotoReference(
      reference = "wikimedia-commons:Rica.jpg",
      source = "wikimedia-commons",
      externalId = "Rica.jpg",
      license = "CC BY 4.0",
      licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
      artist = "Áurea; Silva",
      attribution = attribution,
      credit = "Arquivo; Áurea",
      preferenceOrder = 0,
      localPath = "/data/contributor_photos/rica.jpg",
      localStoredAtEpochMillis = 222L,
    )
    val other = ContributorPhotoReference(
      reference = "openlibrary:5543033",
      source = "openlibrary",
      license = "not-provided-by-api",
      attribution = "Open Library",
      preferenceOrder = 1,
    )
    val legacySource =
      "wikimedia-commons;license=CC BY;artist=Áurea, Silva;" +
        "attribution=Fotógrafa Áurea, arquivo pessoal;credit=Arquivo, Áurea"
    val effective = ContributorPhotoReferences.effective(
      photoReferencesJson = ContributorPhotoReferences.encode(listOf(rich, other)),
      photoReference = rich.reference,
      photoSource = legacySource,
      photoLocalPath = null,
      photoLocalStoredAtEpochMillis = null,
    )
    val merged = effective.first { it.reference == rich.reference }
    assertEquals("CC BY 4.0", merged.license)
    assertEquals(rich.licenseUrl, merged.licenseUrl)
    assertEquals("Áurea; Silva", merged.artist)
    assertEquals(attribution, merged.attribution)
    assertEquals("Arquivo; Áurea", merged.credit)
    // A null legacy path never erases the JSON file state.
    assertEquals(rich.localPath, merged.localPath)
    assertEquals(222L, merged.localStoredAtEpochMillis)
    // The other reference received nothing from the rich one or the mirror.
    val untouched = effective.first { it.reference == other.reference }
    assertEquals("Open Library", untouched.attribution)
    assertNull(untouched.artist)
    assertNull(untouched.localPath)

    // Read -> write -> read is lossless, through JSON and through the
    // escaped legacy mirror encoding alike.
    val reread = ContributorPhotoReferences.parse(
      ContributorPhotoReferences.encode(effective)
    ).first { it.reference == rich.reference }
    assertEquals(attribution, reread.attribution)
    val fromMirror = ContributorPhotoReferences.fromLegacy(
      photoReference = rich.reference,
      photoSource = ContributorPhotoReferences.encodeLegacySource(merged),
      photoLocalPath = merged.localPath,
      photoLocalStoredAtEpochMillis = merged.localStoredAtEpochMillis,
    ).single()
    assertEquals(attribution, fromMirror.attribution)
    assertEquals("Áurea; Silva", fromMirror.artist)
    assertEquals("Arquivo; Áurea", fromMirror.credit)
  }

  // Marco 5B.1.1 C: the synthesized legacy attribution "Wikimedia Commons"
  // never satisfies CC BY, is retained verbatim, and refresh/fallback do
  // not bypass it; a specific artist/attribution stays eligible and a
  // no-attribution license is unaffected.
  @Test
  fun genericLegacyAttributionNeverSatisfiesCcBy() = runBlocking {
    val generic = ContributorPhotoReference(
      reference = "wikimedia-commons:Generica.jpg",
      source = "wikimedia-commons",
      externalId = "Generica.jpg",
      license = "CC BY 4.0",
      attribution = "Wikimedia Commons",
      preferenceOrder = 0,
    )
    assertFalse(ContributorPhotoReferences.isDisplayEligible(generic))
    assertFalse(generic.downloadAllowed)
    // Retained verbatim in persistence; only eligibility treats it absent.
    val decoded = ContributorPhotoReferences.parse(
      ContributorPhotoReferences.encode(listOf(generic))
    ).single()
    assertEquals("Wikimedia Commons", decoded.attribution)

    val specific = generic.copy(
      reference = "wikimedia-commons:Especifica.jpg",
      externalId = "Especifica.jpg",
      artist = "Daniel Ogren",
      attribution = "Daniel Ogren",
    )
    assertTrue(ContributorPhotoReferences.isDisplayEligible(specific))
    assertTrue(specific.downloadAllowed)
    val publicDomain = generic.copy(license = "Public domain")
    assertTrue(ContributorPhotoReferences.isDisplayEligible(publicDomain))

    // Fallback: generic first, Open Library second -> only Open Library is
    // offered, with its own credit; generic alone -> monogram, no credit.
    val fallbackRow = insert(
      confirmed(name = "Autor Fallback").copy(
        photoReferencesJson = ContributorPhotoReferences.encode(
          listOf(
            generic,
            ContributorPhotoReference(
              reference = "openlibrary:5543033",
              source = "openlibrary",
              license = "not-provided-by-api",
              attribution = "Open Library",
              preferenceOrder = 1,
            ),
          )
        )
      )
    )
    val fallbackPhotos = fallbackRow.toAuthorPresentation().photos
    assertEquals(listOf("openlibrary:5543033"), fallbackPhotos.map { it.stableId })
    assertTrue(fallbackPhotos.single().creditText.contains("Open Library"))
    assertFalse(fallbackPhotos.single().creditText.contains("CC BY"))
    val genericOnly = insert(
      confirmed(name = "Autor Só Genérica", photoReference = null, photoSource = null)
        .copy(
          photoReferencesJson =
            ContributorPhotoReferences.encode(listOf(generic))
        )
    )
    assertTrue(genericOnly.toAuthorPresentation().photos.isEmpty())
    assertNull(genericOnly.toAuthorPresentation().photoModel)

    // Refresh does not bypass: the source still offers no artist or
    // attribution, so nothing downloads and nothing displays, while the
    // stored generic provenance remains preserved.
    val legacyRow = insert(
      confirmed(
        name = "Autor Legado Genérico",
        idsJson = """{"wikidata_author":"Q42"}""",
        photoReference = generic.reference,
        photoSource =
          "wikimedia-commons;license=CC BY 4.0;attribution=Wikimedia Commons",
      )
    )
    source.wikidata = WikidataAuthorData(
      qid = "Q42",
      imageFileName = "Generica.jpg",
      imageLicense = "CC BY 4.0",
      imageArtist = null,
      imageAttribution = null,
    )
    repo.enrichIfNeeded(legacyRow.id, forceRefresh = true)
    val saved = db.contributorDao().getContributorById(legacyRow.id)!!
    assertEquals(0, storage.storeCalls)
    assertTrue(saved.toAuthorPresentation().photos.isEmpty())
    assertEquals("Wikimedia Commons", references(saved).single().attribution)
    assertFalse(
      ContributorPhotoReferences.isDisplayEligible(references(saved).single())
    )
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
