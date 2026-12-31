package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.bibliographic.network.ContributorEnrichmentSource
import com.example.core.bibliographic.network.OpenLibraryAuthorData
import com.example.core.bibliographic.network.WikidataAuthorData
import com.example.core.data.local.db.ContributionLinkEntity
import com.example.core.data.local.db.ContributorEntity
import com.example.core.data.local.db.DipeLibrisDatabase
import com.example.core.data.local.db.EditionEntity
import com.example.core.data.local.db.WorkEntity
import com.example.core.data.local.media.ContributorPhotoLicensePolicy
import com.example.core.data.local.media.ContributorPhotoStorage
import com.example.core.data.local.media.InternalContributorPhotoStorage
import com.example.core.data.local.media.StoredContributorPhoto
import com.example.core.data.repository.ContributorEnrichmentOutcome
import com.example.core.data.repository.ContributorEnrichmentRepository
import com.example.core.data.repository.ContributorProfileRepository
import com.example.core.model.BibliographicMath
import com.example.core.model.ContributorRole
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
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
import org.robolectric.annotation.GraphicsMode

/**
 * Marco 4A: offline Author Detail foundation. Licensed Commons photographs
 * are stored in app-private persistent storage; Open Library photographs
 * without a declared license remain remote-only. Identity, customization and
 * homonym rules from Marcos 1-3 remain intact. No real API is touched.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ContributorOfflineMarco4ATest {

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

  private class FakePhotoStorage(
    private val root: File,
  ) : ContributorPhotoStorage {
    var storeCalls = 0
    var failAll = false
    val failReferences = mutableSetOf<String>()

    init {
      root.mkdirs()
    }

    override suspend fun store(
      contributorId: Long,
      photoReference: String,
      downloadUrl: String,
    ): StoredContributorPhoto? {
      storeCalls++
      if (failAll || photoReference in failReferences) return null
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

    fun writeValid(contributorId: Long, photoReference: String): File =
      File(root, InternalContributorPhotoStorage.fileNameFor(contributorId, photoReference))
        .apply { writeText("valid-photo") }
  }

  private lateinit var source: FakeSource
  private lateinit var photoStorage: FakePhotoStorage
  private lateinit var repo: ContributorEnrichmentRepository
  private lateinit var profileRepo: ContributorProfileRepository

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    tempRoot = Files.createTempDirectory("contributor-photo-test").toFile()
    db =
      Room.inMemoryDatabaseBuilder(context, DipeLibrisDatabase::class.java)
        .addCallback(DipeLibrisDatabase.SEED_CALLBACK)
        .allowMainThreadQueries()
        .build()
    DipeLibrisDatabase.seedDefaultGenres(db.openHelper.writableDatabase)
    source = FakeSource()
    photoStorage = FakePhotoStorage(File(tempRoot, "contributor_photos"))
    repo =
      ContributorEnrichmentRepository(
        contributorDao = db.contributorDao(),
        source = source,
        photoStorage = photoStorage,
        clock = { now },
      )
    profileRepo = ContributorProfileRepository(db.contributorDao())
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
    name: String = "Machado de Assis",
    idsJson: String? = """{"wikidata_author":"Q42"}""",
    biography: String? = null,
    photoReference: String? = null,
    photoSource: String? = null,
    photoLocalPath: String? = null,
    occupationsJson: String? = null,
    occupationSource: String? = null,
    customized: Boolean = false,
    lastEnrichment: Long? = null,
    state: String = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
  ) =
    ContributorEntity(
      name = name,
      normalizedName = BibliographicMath.normalizeText(name),
      externalIdsJson = idsJson,
      biography = biography,
      occupationsJson = occupationsJson,
      occupationSource = occupationSource,
      photoReference = photoReference,
      photoSource = photoSource,
      photoLocalPath = photoLocalPath,
      identityResolutionState = state,
      lastEnrichmentAtEpochMillis = lastEnrichment,
      isEditorialDataCustomized = customized,
    )

  // A: realistic schema-7 fixture migrates to 8 preserving every row/link.
  @Test
  fun migration7To8PreservesContributorsLinksAndEditorialData() = runBlocking {
    val dbName = "migration_v7_v8_test.db"
    context.deleteDatabase(dbName)
    val dbFile = context.getDatabasePath(dbName)
    dbFile.parentFile?.mkdirs()
    val rawV7 = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
    try {
      createSchema(rawV7, 7)
      rawV7.execSQL(
        "INSERT INTO genres (id, slug, namePt, nameEn, isCustom, createdAtEpochMillis) " +
          "VALUES (1, 'literature', 'Literatura', 'Literature', 0, 1000)"
      )
      rawV7.execSQL(
        "INSERT INTO works (id, title, author, status, isFavorite, createdAtEpochMillis, updatedAtEpochMillis) " +
          "VALUES (7, 'Dom Casmurro', 'Machado de Assis', 'READ', 1, 1000, 2000)"
      )
      rawV7.execSQL("INSERT INTO editions (id, workId, isPrimary) VALUES (70, 7, 1)")
      rawV7.execSQL(
        """
        INSERT INTO contributors (
          id, name, normalizedName, externalIdsJson, biography, biographySource,
          biographyLanguage, birthDateText, nationality, photoReference, photoSource,
          identityResolutionState, lastEnrichmentAtEpochMillis, isEditorialDataCustomized
        ) VALUES (
          41, 'Machado de Assis', 'machado de assis',
          '{"openlibrary_author":"OL123A","wikidata_author":"Q123"}',
          'Bio preservada', 'wikidata', 'pt', '1839', 'Brasil',
          'wikimedia-commons:Machado.jpg',
          'wikimedia-commons;license=Public domain;attribution=Augusto Malta',
          'CONFIRMED_EXTERNAL', 123456, 1
        )
        """.trimIndent()
      )
      rawV7.execSQL(
        "INSERT INTO contributors (id, name, normalizedName, externalIdsJson) " +
          "VALUES (42, 'Autor Antigo', 'autor antigo', NULL)"
      )
      rawV7.execSQL(
        "INSERT INTO contribution_links (id, workId, editionId, contributorId, role, displayOrder) " +
          "VALUES (1, 7, NULL, 41, 'AUTHOR', 0)"
      )
      rawV7.execSQL(
        "INSERT INTO contribution_links (id, workId, editionId, contributorId, role, displayOrder) " +
          "VALUES (2, 7, 70, 42, 'TRANSLATOR', 100)"
      )
      rawV7.version = 7
    } finally {
      rawV7.close()
    }

    val migratedDb =
      Room.databaseBuilder(context, DipeLibrisDatabase::class.java, dbName)
        .addMigrations(*DipeLibrisDatabase.MIGRATIONS)
        .allowMainThreadQueries()
        .build()
    try {
      assertEquals(11, migratedDb.openHelper.writableDatabase.version) // chain continues through grammatical-gender 10->11
      val machado = migratedDb.contributorDao().getContributorById(41)!!
      assertEquals("Bio preservada", machado.biography)
      assertEquals("wikimedia-commons:Machado.jpg", machado.photoReference)
      assertTrue(machado.photoSource!!.contains("license=Public domain"))
      assertEquals(123456L, machado.lastEnrichmentAtEpochMillis)
      assertTrue(machado.isEditorialDataCustomized)
      assertNull(machado.occupationsJson)
      assertNull(machado.occupationSource)
      assertNull(machado.photoLocalPath)
      assertNull(machado.photoLocalStoredAtEpochMillis)
      assertEquals(
        listOf(41L, 42L),
        migratedDb.contributorDao().getContributorsForWork(7).map { it.contributorId },
      )
    } finally {
      migratedDb.close()
      context.deleteDatabase(dbName)
    }
  }

  // B: occupation labels/provenance and licensed local photo fields persist.
  @Test
  fun occupationAndLicensedPhotoArePersistedWithProvenance() = runBlocking {
    val row = insert(confirmed())
    source.wikidata =
      WikidataAuthorData(
        qid = "Q42",
        description = "escritor brasileiro",
        descriptionLanguage = "pt-br",
        occupations = listOf("romancista", "poeta", "romancista"),
        imageFileName = "Machado de Assis.jpg",
        imageLicense = "Public domain",
        imageArtist = "Augusto Malta",
        imageAttribution = "Augusto Malta",
        imageLicenseUrl = "https://creativecommons.org/publicdomain/mark/1.0/",
      )

    assertEquals(ContributorEnrichmentOutcome.ENRICHED, repo.enrichIfNeeded(row.id).outcome)
    val saved = db.contributorDao().getContributorById(row.id)!!
    assertEquals(
      listOf("romancista", "poeta"),
      ContributorProfileRepository.parseOccupations(saved.occupationsJson),
    )
    assertEquals("wikidata", saved.occupationSource)
    assertEquals("wikimedia-commons:Machado de Assis.jpg", saved.photoReference)
    assertTrue(saved.photoSource!!.contains("license=Public domain"))
    assertTrue(saved.photoSource!!.contains("artist=Augusto Malta"))
    assertTrue(saved.photoSource!!.contains("attribution=Augusto Malta"))
    assertTrue(saved.photoSource!!.contains("licenseUrl=https://"))
    assertNotNull(saved.photoLocalPath)
    assertEquals(now, saved.photoLocalStoredAtEpochMillis)
    assertEquals(1, photoStorage.storeCalls)
  }

  // C + G + H: real storage resizes, dedupes, survives a new instance and
  // Coil cache cleanup because it lives outside cacheDir.
  @Test
  fun authorizedPhotoIsStoredOnceAndSurvivesRestartAndCoilCacheCleanup() = runBlocking {
    var networkCalls = 0
    val jpeg = jpegBytes(width = 1600, height = 1200)
    val client =
      OkHttpClient.Builder()
        .addInterceptor(
          Interceptor { chain ->
            networkCalls++
            Response.Builder()
              .request(chain.request())
              .protocol(Protocol.HTTP_1_1)
              .code(200)
              .message("OK")
              .body(jpeg.toResponseBody("image/jpeg".toMediaType()))
              .build()
          }
        )
        .build()
    val photosDir = File(tempRoot, "files/contributor_photos")
    val storage = InternalContributorPhotoStorage(photosDir, client)
    val reference = "wikimedia-commons:Machado de Assis.jpg"
    val url = ContributorEnrichmentRepository.photoDisplayUrl(reference)!!

    val first = storage.store(41, reference, url)!!
    val second = storage.store(41, reference, url)!!
    assertFalse(first.alreadyExisted)
    assertTrue(second.alreadyExisted)
    assertEquals(1, networkCalls)
    assertTrue(maxOf(first.width, first.height) <= 800)
    assertTrue(File(first.path).name.startsWith("contributor_41_"))
    assertFalse(File(first.path).name.contains("Machado"))

    val coilCache = File(tempRoot, "cache/cover_image_cache_v2").apply { mkdirs() }
    File(coilCache, "cover-entry").writeText("cache")
    coilCache.deleteRecursively()

    val restartedStorage = InternalContributorPhotoStorage(photosDir, client)
    assertEquals(first.path, restartedStorage.resolveValidFile(first.path)?.absolutePath)
    assertEquals(1, networkCalls)
  }

  // D: Open Library without declared license and Commons NC never download.
  @Test
  fun unlicensedAndIncompatiblePhotosRemainRemoteOnly() = runBlocking {
    val openLibraryRow =
      insert(confirmed(idsJson = """{"openlibrary_author":"OL123456A"}"""))
    source.openLibrary =
      OpenLibraryAuthorData(olid = "OL123456A", biography = "Bio.", photoIds = listOf(987654L))
    repo.enrichIfNeeded(openLibraryRow.id)
    var saved = db.contributorDao().getContributorById(openLibraryRow.id)!!
    assertEquals("openlibrary:987654", saved.photoReference)
    assertNull(saved.photoLocalPath)
    assertEquals(0, photoStorage.storeCalls)
    assertFalse(
      ContributorPhotoLicensePolicy.isDownloadAllowed(saved.photoReference, saved.photoSource)
    )

    val commonsRow = insert(confirmed(name = "Outra Pessoa"))
    source.wikidata =
      WikidataAuthorData(
        qid = "Q42",
        imageFileName = "Restrita.jpg",
        imageLicense = "CC BY-NC-SA 4.0",
        imageArtist = "Fotógrafa",
      )
    repo.enrichIfNeeded(commonsRow.id)
    saved = db.contributorDao().getContributorById(commonsRow.id)!!
    assertEquals("wikimedia-commons:Restrita.jpg", saved.photoReference)
    assertNull(saved.photoLocalPath)
    assertEquals(0, photoStorage.storeCalls)
  }

  // E: a failed replacement download preserves the previous valid photograph.
  @Test
  fun failedReplacementDownloadPreservesPreviousPhoto() = runBlocking {
    val oldReference = "wikimedia-commons:Antiga.jpg"
    val inserted = insert(confirmed())
    val oldFile = photoStorage.writeValid(inserted.id, oldReference)
    val row =
      insert(
        confirmed(
          name = "Pessoa Substituição",
          photoReference = oldReference,
          photoSource = "wikimedia-commons;license=Public domain;attribution=Antiga",
          photoLocalPath = oldFile.absolutePath,
          lastEnrichment = now - ContributorEnrichmentRepository.DEFAULT_FRESHNESS_MILLIS - 1,
        )
      )
    // The deterministic filename belongs to the inserted row id; rewrite the
    // local path through the DAO using that row's own expected file.
    val ownOldFile = photoStorage.writeValid(row.id, oldReference)
    db.contributorDao().updateContributorLocalPhoto(
      row.id, row.photoReference, row.photoSource, ownOldFile.absolutePath, now - 1000)
    val newReference = "wikimedia-commons:Nova.jpg"
    photoStorage.failReferences += newReference
    source.wikidata =
      WikidataAuthorData(
        qid = "Q42",
        description = "descrição nova",
        descriptionLanguage = "pt",
        imageFileName = "Nova.jpg",
        imageLicense = "CC BY 4.0",
        imageArtist = "Nova Fotógrafa",
      )

    repo.enrichIfNeeded(row.id, forceRefresh = true)
    val saved = db.contributorDao().getContributorById(row.id)!!
    assertEquals("descrição nova", saved.biography)
    assertEquals(oldReference, saved.photoReference)
    assertTrue(saved.photoSource!!.contains("attribution=Antiga"))
    assertEquals(ownOldFile.absolutePath, saved.photoLocalPath)
    assertTrue(ownOldFile.exists())
  }

  // F: missing/corrupt files and corrupt downloads fail safely.
  @Test
  fun missingOrCorruptPhotoIsHandledWithoutCrash() = runBlocking {
    val photosDir = File(tempRoot, "corrupt/contributor_photos").apply { mkdirs() }
    val corrupt = File(photosDir, "contributor_9_deadbeef.jpg").apply { writeText("not-jpeg") }
    val storage = InternalContributorPhotoStorage(photosDir, OkHttpClient())
    assertNull(storage.resolveValidFile(corrupt.absolutePath))
    assertNull(storage.resolveValidFile(File(photosDir, "missing.jpg").absolutePath))
    assertNull(storage.resolveValidFile("/etc/passwd"))

    val reference = "wikimedia-commons:Corrompida.jpg"
    val row =
      insert(
        confirmed(
          photoReference = reference,
          photoSource = "wikimedia-commons;license=CC0;attribution=Teste",
          photoLocalPath = corrupt.absolutePath,
          lastEnrichment = now,
        )
      )
    photoStorage.failAll = true
    val result = repo.enrichIfNeeded(row.id)
    assertEquals(ContributorEnrichmentOutcome.SKIPPED_FRESH, result.outcome)
    val saved = db.contributorDao().getContributorById(row.id)!!
    assertEquals(reference, saved.photoReference)
    // Marco 5B.3 P1 supersedes the old clearing behavior: a failed
    // materialization never clears the previously persisted local path,
    // provenance or metadata. Presentation falls back from the corrupt
    // file to the remote reference, and a manual refresh may replace it
    // after a validated download.
    assertEquals(corrupt.absolutePath, saved.photoLocalPath)
    assertEquals(0, source.wikidataCalls)
  }

  // Fresh rows enriched before 4A materialize an already licensed reference
  // locally without querying bibliographic sources again.
  @Test
  fun freshLicensedReferenceDownloadsWithoutSourceQuery() = runBlocking {
    val row =
      insert(
        confirmed(
          photoReference = "wikimedia-commons:Machado.jpg",
          photoSource = "wikimedia-commons;license=CC BY-SA 4.0;attribution=Teste",
          lastEnrichment = now,
        )
      )
    val result = repo.enrichIfNeeded(row.id)
    assertEquals(ContributorEnrichmentOutcome.ENRICHED, result.outcome)
    assertEquals(0, source.wikidataCalls)
    assertEquals(1, photoStorage.storeCalls)
    assertNotNull(db.contributorDao().getContributorById(row.id)!!.photoLocalPath)

    val second = repo.enrichIfNeeded(row.id)
    assertEquals(ContributorEnrichmentOutcome.SKIPPED_FRESH, second.outcome)
    assertEquals(1, photoStorage.storeCalls)
  }

  // I: observation by local id emits enrichment updates.
  @Test
  fun reactiveObservationByIdReflectsUpdates() = runBlocking {
    val row = insert(confirmed())
    val firstEmission = CompletableDeferred<Unit>()
    val emissions =
      async {
        withTimeout(5_000) {
          profileRepo.observeContributor(row.id)
            .onEach { if (!firstEmission.isCompleted) firstEmission.complete(Unit) }
            .take(2)
            .toList()
        }
      }
    withTimeout(5_000) { firstEmission.await() }
    db.contributorDao().updateContributorLocalPhoto(
      row.id, row.photoReference, row.photoSource, "/tmp/photo.jpg", now)
    val values = emissions.await()
    assertEquals(row.id, values[0]!!.id)
    assertNull(values[0]!!.photoLocalPath)
    assertEquals("/tmp/photo.jpg", values[1]!!.photoLocalPath)
  }

  // J + K + L: works group editions, preserve roles and separate homonyms.
  @Test
  fun worksGroupEditionsPreserveRolesAndSeparateHomonyms() = runBlocking {
    val author = insert(confirmed(name = "João Silva", idsJson = """{"wikidata_author":"Q1"}"""))
    val homonym =
      insert(confirmed(name = "João Silva", idsJson = """{"wikidata_author":"Q2"}"""))
    val workId =
      db.bookDao().insertWork(WorkEntity(title = "Obra Partilhada", author = "João Silva"))
    val edition1 =
      db.bookDao().insertEdition(
        EditionEntity(workId = workId, coverUri = "cover-1", publicationYear = 2001, isPrimary = true)
      )
    val edition2 =
      db.bookDao().insertEdition(
        EditionEntity(workId = workId, coverUri = "cover-2", publicationYear = 2002)
      )
    val otherWorkId =
      db.bookDao().insertWork(WorkEntity(title = "Outra Obra", author = "João Silva"))
    val otherEdition =
      db.bookDao().insertEdition(EditionEntity(workId = otherWorkId, isPrimary = true))

    suspend fun link(work: Long, edition: Long?, contributor: Long, role: ContributorRole) {
      db.contributorDao().insertContributionLink(
        ContributionLinkEntity(
          workId = work,
          editionId = edition,
          contributorId = contributor,
          role = role,
        )
      )
    }
    link(workId, null, author.id, ContributorRole.AUTHOR)
    link(workId, edition1, author.id, ContributorRole.TRANSLATOR)
    link(workId, edition2, author.id, ContributorRole.ILLUSTRATOR)
    link(otherWorkId, otherEdition, homonym.id, ContributorRole.AUTHOR)

    val works = profileRepo.observeWorks(author.id).first()
    assertEquals(1, works.size)
    assertEquals(workId, works.single().workId)
    assertEquals(listOf(edition1, edition2), works.single().editionIds)
    assertEquals(
      listOf(ContributorRole.AUTHOR, ContributorRole.TRANSLATOR, ContributorRole.ILLUSTRATOR),
      works.single().roles,
    )
    assertEquals(edition1, works.single().representativeEditionId)
    assertEquals("cover-1", works.single().coverUri)

    val homonymWorks = profileRepo.observeWorks(homonym.id).first()
    assertEquals(listOf(otherWorkId), homonymWorks.map { it.workId })
  }

  // M: unresolved/conflict identities never query or download.
  @Test
  fun unresolvedAndConflictNeverEnrichOrDownload() = runBlocking {
    val unresolved =
      insert(
        confirmed(
          photoReference = "wikimedia-commons:Teste.jpg",
          photoSource = "wikimedia-commons;license=CC0;attribution=Teste",
          state = ContributorEntity.IDENTITY_UNRESOLVED,
        )
      )
    val conflict =
      insert(
        confirmed(
          name = "Pessoa Conflito",
          photoReference = "wikimedia-commons:Teste.jpg",
          photoSource = "wikimedia-commons;license=CC0;attribution=Teste",
          state = ContributorEntity.IDENTITY_CONFLICT,
        )
      )
    source.wikidata = WikidataAuthorData(qid = "Q42", description = "não deve entrar")

    assertEquals(
      ContributorEnrichmentOutcome.SKIPPED_IDENTITY,
      repo.enrichIfNeeded(unresolved.id).outcome,
    )
    assertEquals(
      ContributorEnrichmentOutcome.SKIPPED_IDENTITY,
      repo.enrichIfNeeded(conflict.id).outcome,
    )
    assertEquals(0, source.wikidataCalls)
    assertEquals(0, photoStorage.storeCalls)
  }

  // N: customized biography, occupation and photo remain intact.
  @Test
  fun customizedEditorialDataRemainsIntact() = runBlocking {
    val row =
      insert(
        confirmed(
          biography = "Bio do Pedro.",
          occupationsJson = """["escritor"]""",
          occupationSource = "manual",
          photoReference = "manual:minha-foto",
          photoSource = "manual",
          customized = true,
        )
      )
    source.wikidata =
      WikidataAuthorData(
        qid = "Q42",
        description = "bio externa",
        descriptionLanguage = "pt",
        occupations = listOf("poeta"),
        imageFileName = "Externa.jpg",
        imageLicense = "Public domain",
      )

    repo.enrichIfNeeded(row.id, forceRefresh = true)
    val saved = db.contributorDao().getContributorById(row.id)!!
    assertEquals("Bio do Pedro.", saved.biography)
    assertEquals(listOf("escritor"), ContributorProfileRepository.parseOccupations(saved.occupationsJson))
    assertEquals("manual", saved.occupationSource)
    assertEquals("manual:minha-foto", saved.photoReference)
    assertNull(saved.photoLocalPath)
    assertEquals(0, photoStorage.storeCalls)
  }

  // Licensed Commons wins over remote-only Open Library when both identify
  // the same confirmed person, enabling offline display.
  @Test
  fun licensedCommonsPhotoWinsOverOpenLibraryRemotePhoto() = runBlocking {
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
        imageFileName = "Machado.jpg",
        imageLicense = "CC BY 4.0",
        imageArtist = "Fotógrafa",
        openLibraryId = "OL123456A",
      )

    repo.enrichIfNeeded(row.id)
    val saved = db.contributorDao().getContributorById(row.id)!!
    assertEquals("wikimedia-commons:Machado.jpg", saved.photoReference)
    assertNotNull(saved.photoLocalPath)
    assertEquals(1, photoStorage.storeCalls)
  }

  private fun jpegBytes(width: Int, height: Int): ByteArray {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    bitmap.eraseColor(android.graphics.Color.rgb(80, 60, 40))
    return ByteArrayOutputStream().use { output ->
      assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output))
      bitmap.recycle()
      output.toByteArray()
    }
  }

  private fun createSchema(raw: SQLiteDatabase, version: Int) {
    val schemaFile =
      listOf(
          File("schemas/com.example.core.data.local.db.DipeLibrisDatabase/$version.json"),
          File("app/schemas/com.example.core.data.local.db.DipeLibrisDatabase/$version.json"),
        )
        .firstOrNull { it.exists() }
        ?: error("Exported Room schema $version.json not found from ${File(".").absolutePath}")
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
