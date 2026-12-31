package com.example

import android.content.Context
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
import com.example.core.data.repository.ContributorEnrichmentRepository
import com.example.core.model.BibliographicMath
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Marco 5B.3 P1: photograph materialization is not repeated for the same
 * reference within one process, a failure never clears the previously
 * persisted local path/provenance/metadata, an explicit manual refresh may
 * retry, a new reference is never blocked by an earlier failure, and a
 * process restart (new repository) allows one more attempt. No real API
 * or network is touched.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ContributorPhotoMaterializationMarco5B3Test {

  private lateinit var db: DipeLibrisDatabase
  private lateinit var tempRoot: File
  private var now = 1_700_000_000_000L

  private class FakeSource : ContributorEnrichmentSource {
    var wikidata: WikidataAuthorData? = null

    override suspend fun fetchOpenLibraryAuthor(olid: String): OpenLibraryAuthorData? = null

    override suspend fun fetchWikidataAuthor(qid: String): WikidataAuthorData? = wikidata
  }

  private class FakePhotoStorage(private val root: File) : ContributorPhotoStorage {
    val storeCallsByReference = mutableMapOf<String, Int>()
    val storeCallOrder = mutableListOf<String>()
    val deleteCalls = mutableListOf<String>()
    val failReferences = mutableSetOf<String>()
    var storeDelayMillis = 0L
    var onStore: (suspend (Long, String) -> Unit)? = null

    val storeCalls: Int
      get() = storeCallsByReference.values.sum()

    init {
      root.mkdirs()
    }

    override suspend fun store(
      contributorId: Long,
      photoReference: String,
      downloadUrl: String,
    ): StoredContributorPhoto? {
      storeCallsByReference[photoReference] =
        (storeCallsByReference[photoReference] ?: 0) + 1
      storeCallOrder += photoReference
      onStore?.invoke(contributorId, photoReference)
      if (storeDelayMillis > 0) delay(storeDelayMillis)
      if (photoReference in failReferences) return null
      val file =
        File(root, InternalContributorPhotoStorage.fileNameFor(contributorId, photoReference))
      val alreadyExisted = file.exists()
      if (!alreadyExisted) file.writeText("valid-photo")
      return StoredContributorPhoto(
        file.absolutePath,
        640,
        800,
        file.length(),
        alreadyExisted,
      )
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
      deleteCalls += localPath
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
  private lateinit var photoStorage: FakePhotoStorage
  private lateinit var repo: ContributorEnrichmentRepository

  @Before
  fun setUp() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    tempRoot = Files.createTempDirectory("contributor-photo-5b3-test").toFile()
    db =
      Room.inMemoryDatabaseBuilder(context, DipeLibrisDatabase::class.java)
        .addCallback(DipeLibrisDatabase.SEED_CALLBACK)
        .allowMainThreadQueries()
        .build()
    DipeLibrisDatabase.seedDefaultGenres(db.openHelper.writableDatabase)
    source = FakeSource()
    photoStorage = FakePhotoStorage(File(tempRoot, "contributor_photos"))
    repo = newRepository()
  }

  @After
  fun tearDown() {
    db.close()
    tempRoot.deleteRecursively()
  }

  private fun newRepository() =
    ContributorEnrichmentRepository(
      contributorDao = db.contributorDao(),
      source = source,
      photoStorage = photoStorage,
      clock = { now },
    )

  private fun commonsReference(
    fileName: String,
    localPath: String? = null,
    localStoredAt: Long? = null,
    preferenceOrder: Int = 0,
  ) =
    ContributorPhotoReference(
      reference = "wikimedia-commons:$fileName",
      source = "wikimedia-commons",
      externalId = fileName,
      license = "CC BY 4.0",
      licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
      artist = "Fotógrafa",
      attribution = "Fotógrafa",
      preferenceOrder = preferenceOrder,
      localPath = localPath,
      localStoredAtEpochMillis = localStoredAt,
    )

  private suspend fun insertWithPhotos(
    references: List<ContributorPhotoReference>,
    name: String = "J. K. Rowling",
  ): ContributorEntity {
    val primary = references.first()
    val row =
      ContributorEntity(
        name = name,
        normalizedName = BibliographicMath.normalizeText(name),
        externalIdsJson = """{"wikidata_author":"Q34660"}""",
        photoReference = primary.reference,
        photoSource = ContributorPhotoReferences.encodeLegacySource(primary),
        photoLocalPath = primary.localPath,
        photoLocalStoredAtEpochMillis = primary.localStoredAtEpochMillis,
        photoReferencesJson = ContributorPhotoReferences.encode(references),
        identityResolutionState = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
        // Fresh complete stamp: opening the profile must not re-query
        // sources, and materialization is the only network-shaped work.
        lastEnrichmentAtEpochMillis = now,
      )
    val id = db.contributorDao().insertContributor(row)
    return db.contributorDao().getContributorById(id)!!
  }

  private fun references(row: ContributorEntity) =
    ContributorPhotoReferences.effective(
      photoReferencesJson = row.photoReferencesJson,
      photoReference = row.photoReference,
      photoSource = row.photoSource,
      photoLocalPath = row.photoLocalPath,
      photoLocalStoredAtEpochMillis = row.photoLocalStoredAtEpochMillis,
    )

  @Test
  fun failureIsNotRepeatedInSessionAndPreservesLocalClaim() = runBlocking {
    val previousPath = "/data/contributor_photos/anterior.jpg"
    val reference =
      commonsReference("Rowling.jpg", localPath = previousPath, localStoredAt = 111L)
    val row = insertWithPhotos(listOf(reference))
    photoStorage.failReferences += reference.reference

    repeat(3) { repo.enrichIfNeeded(row.id) }

    assertEquals(1, photoStorage.storeCalls)
    val saved = db.contributorDao().getContributorById(row.id)!!
    val savedReference = references(saved).single()
    // Failure never clears the previously persisted path, timestamp,
    // provenance or metadata.
    assertEquals(previousPath, savedReference.localPath)
    assertEquals(111L, savedReference.localStoredAtEpochMillis)
    assertEquals(previousPath, saved.photoLocalPath)
    assertEquals(111L, saved.photoLocalStoredAtEpochMillis)
    assertEquals("CC BY 4.0", savedReference.license)
    assertEquals("Fotógrafa", savedReference.attribution)
    assertEquals(reference.reference, saved.photoReference)
  }

  @Test
  fun manualRefreshRetriesAndSuccessReplacesAfterValidation() = runBlocking {
    val reference =
      commonsReference(
        "Rowling.jpg",
        localPath = "/data/contributor_photos/anterior.jpg",
        localStoredAt = 111L,
      )
    val row = insertWithPhotos(listOf(reference))
    photoStorage.failReferences += reference.reference
    repo.enrichIfNeeded(row.id)
    repo.enrichIfNeeded(row.id)
    assertEquals(1, photoStorage.storeCalls)

    // Explicit manual refresh may retry the same reference.
    photoStorage.failReferences.clear()
    source.wikidata =
      WikidataAuthorData(
        qid = "Q34660",
        imageFileName = "Rowling.jpg",
        imageLicense = "CC BY 4.0",
        imageArtist = "Fotógrafa",
        imageAttribution = "Fotógrafa",
      )
    repo.enrichIfNeeded(row.id, forceRefresh = true)

    assertEquals(2, photoStorage.storeCalls)
    val saved = db.contributorDao().getContributorById(row.id)!!
    val savedReference = references(saved).single()
    assertNotNull(savedReference.localPath)
    assertTrue(
      savedReference.localPath!!.endsWith(
        InternalContributorPhotoStorage.fileNameFor(row.id, reference.reference)
      )
    )
    assertEquals(now, savedReference.localStoredAtEpochMillis)

    // Success cleared the guard: if the file later disappears, a normal
    // opening may materialize again instead of staying blocked.
    File(savedReference.localPath!!).delete()
    repo.enrichIfNeeded(row.id)
    assertEquals(3, photoStorage.storeCalls)
  }

  @Test
  fun newReferenceIsNotBlockedAndRestartAllowsRetry() = runBlocking {
    val failing = commonsReference("Falha.jpg", preferenceOrder = 0)
    val succeeding = commonsReference("Boa.jpg", preferenceOrder = 1)
    val row = insertWithPhotos(listOf(failing, succeeding))
    photoStorage.failReferences += failing.reference

    repo.enrichIfNeeded(row.id)
    // The second, different reference was attempted in the same opening.
    assertEquals(1, photoStorage.storeCallsByReference[failing.reference])
    assertEquals(1, photoStorage.storeCallsByReference[succeeding.reference])
    val saved = db.contributorDao().getContributorById(row.id)!!
    assertNotNull(
      references(saved).first { it.reference == succeeding.reference }.localPath
    )

    // Same process: no repetition. New repository (process restart):
    // one more attempt is allowed, never a permanent block.
    repo.enrichIfNeeded(row.id)
    assertEquals(1, photoStorage.storeCallsByReference[failing.reference])
    newRepository().enrichIfNeeded(row.id)
    assertEquals(2, photoStorage.storeCallsByReference[failing.reference])
  }

  @Test
  fun concurrentOpeningsDownloadSameReferenceOnce() = runBlocking {
    val reference = commonsReference("Rowling.jpg")
    val row = insertWithPhotos(listOf(reference))
    photoStorage.failReferences += reference.reference
    photoStorage.storeDelayMillis = 50

    List(4) { async { repo.enrichIfNeeded(row.id) } }.awaitAll()

    assertEquals(1, photoStorage.storeCalls)
  }

  @Test
  fun mergeFailurePreservesPathAndDoesNotDownloadTwice() = runBlocking {
    val previousPath = "/data/contributor_photos/anterior.jpg"
    val reference =
      commonsReference("Rowling.jpg", localPath = previousPath, localStoredAt = 111L)
    val row = insertWithPhotos(listOf(reference))
    photoStorage.failReferences += reference.reference
    source.wikidata =
      WikidataAuthorData(
        qid = "Q34660",
        description = "escritora britânica",
        descriptionLanguage = "pt",
        imageFileName = "Rowling.jpg",
        imageLicense = "CC BY 4.0",
        imageArtist = "Fotógrafa",
        imageAttribution = "Fotógrafa",
      )

    // Manual refresh: ensureLocalPhoto attempts once; the merge must not
    // download the same reference a second time in the same call.
    repo.enrichIfNeeded(row.id, forceRefresh = true)

    assertEquals(1, photoStorage.storeCalls)
    val saved = db.contributorDao().getContributorById(row.id)!!
    val savedReference = references(saved).single()
    assertEquals(previousPath, savedReference.localPath)
    assertEquals(111L, savedReference.localStoredAtEpochMillis)
    assertEquals("CC BY 4.0", savedReference.license)
    assertEquals("Fotógrafa", savedReference.attribution)
  }

  @Test
  fun cancellationDoesNotPoisonGuardAndRetrySucceedsInSameSession() = runBlocking {
    val reference = commonsReference("Rowling.jpg")
    val row = insertWithPhotos(listOf(reference))
    // A valid pre-existing deterministic file: cancellation must not
    // delete it either.
    val preExisting =
      File(
        photoStorageRoot(),
        InternalContributorPhotoStorage.fileNameFor(row.id, reference.reference),
      ).apply { writeText("valid-photo") }
    photoStorage.storeDelayMillis = 10_000

    val attempt = async { repo.enrichIfNeeded(row.id) }
    delay(100)
    attempt.cancelAndJoin()

    assertTrue(preExisting.isFile)
    assertEquals("valid-photo", preExisting.readText())
    assertTrue(photoStorage.deleteCalls.isEmpty())
    assertEquals(1, photoStorage.storeCalls)

    // Same session, same repository: cancellation was not recorded as a
    // blocking failure, so the retry is allowed and adopts the file.
    photoStorage.storeDelayMillis = 0
    repo.enrichIfNeeded(row.id)

    assertEquals(2, photoStorage.storeCalls)
    val saved = db.contributorDao().getContributorById(row.id)!!
    assertEquals(preExisting.absolutePath, references(saved).single().localPath)
    assertTrue(preExisting.isFile)
  }

  @Test
  fun manualRefreshReachesEveryGuardedReferenceOnceInOrder() = runBlocking {
    val first = commonsReference("Primeira.jpg", preferenceOrder = 0)
    val second = commonsReference("Segunda.jpg", preferenceOrder = 1)
    val row = insertWithPhotos(listOf(first, second))
    photoStorage.failReferences += first.reference
    photoStorage.failReferences += second.reference
    repo.enrichIfNeeded(row.id)
    assertEquals(1, photoStorage.storeCallsByReference[first.reference])
    assertEquals(1, photoStorage.storeCallsByReference[second.reference])

    // Both references are in the automatic session guard. One explicit
    // manual refresh must reach both, in fallback order, without a
    // second refresh and without duplicate downloads in the merge
    // (Wikidata returns the second reference as incoming).
    photoStorage.failReferences.clear()
    photoStorage.storeCallOrder.clear()
    source.wikidata =
      WikidataAuthorData(
        qid = "Q34660",
        imageFileName = "Segunda.jpg",
        imageLicense = "CC BY 4.0",
        imageArtist = "Fotógrafa",
        imageAttribution = "Fotógrafa",
      )
    repo.enrichIfNeeded(row.id, forceRefresh = true)

    assertEquals(listOf(first.reference, second.reference), photoStorage.storeCallOrder)
    assertEquals(2, photoStorage.storeCallsByReference[first.reference])
    assertEquals(2, photoStorage.storeCallsByReference[second.reference])
    val saved = db.contributorDao().getContributorById(row.id)!!
    references(saved).forEach { assertNotNull(it.localPath) }

    // Concurrent manual refreshes do not duplicate downloads: the second
    // observes the valid local files.
    List(2) { async { repo.enrichIfNeeded(row.id, forceRefresh = true) } }.awaitAll()
    assertEquals(2, photoStorage.storeCallsByReference[first.reference])
    assertEquals(2, photoStorage.storeCallsByReference[second.reference])
  }

  @Test
  fun snapshotChangeNeverDeletesPreExistingValidFileInEnsure() = runBlocking {
    val reference = commonsReference("Rowling.jpg")
    val row = insertWithPhotos(listOf(reference))
    val preExisting =
      File(
        photoStorageRoot(),
        InternalContributorPhotoStorage.fileNameFor(row.id, reference.reference),
      ).apply { writeText("valid-photo") }
    // Snapshot moves while storage is returning the pre-existing file.
    photoStorage.onStore = { _, _ ->
      db.contributorDao().updateContributorExternalIds(
        row.id,
        """{"wikidata_author":"Q34660","openlibrary_author":"OL23919A"}""",
      )
    }

    repo.enrichIfNeeded(row.id)

    assertTrue(preExisting.isFile)
    assertEquals("valid-photo", preExisting.readText())
    assertTrue(photoStorage.deleteCalls.isEmpty())
    // The moved snapshot won: no local path was persisted by this attempt.
    val saved = db.contributorDao().getContributorById(row.id)!!
    assertEquals(null, references(saved).single().localPath)

    // Restoring the snapshot lets a later opening adopt the same file.
    photoStorage.onStore = null
    db.contributorDao().updateContributorExternalIds(
      row.id,
      """{"wikidata_author":"Q34660"}""",
    )
    repo.enrichIfNeeded(row.id)
    val adopted = db.contributorDao().getContributorById(row.id)!!
    assertEquals(preExisting.absolutePath, references(adopted).single().localPath)
    assertTrue(preExisting.isFile)
  }

  @Test
  fun snapshotChangeNeverDeletesPreExistingValidFileInMerge() = runBlocking {
    val row = insertWithPhotos(emptyListPhotoRow())
    val reference = commonsReference("Nova.jpg")
    val preExisting =
      File(
        photoStorageRoot(),
        InternalContributorPhotoStorage.fileNameFor(row.id, reference.reference),
      ).apply { writeText("valid-photo") }
    source.wikidata =
      WikidataAuthorData(
        qid = "Q34660",
        imageFileName = "Nova.jpg",
        imageLicense = "CC BY 4.0",
        imageArtist = "Fotógrafa",
        imageAttribution = "Fotógrafa",
      )
    photoStorage.onStore = { _, _ ->
      db.contributorDao().updateContributorExternalIds(
        row.id,
        """{"wikidata_author":"Q34660","openlibrary_author":"OL23919A"}""",
      )
    }

    repo.enrichIfNeeded(row.id, forceRefresh = true)

    assertTrue(preExisting.isFile)
    assertEquals("valid-photo", preExisting.readText())
    assertFalse(photoStorage.deleteCalls.contains(preExisting.absolutePath))
  }

  @Test
  fun concurrentContributorsNeverDeleteEachOthersFiles() = runBlocking {
    val reference = commonsReference("Rowling.jpg")
    val first = insertWithPhotos(listOf(reference), name = "Autora Um")
    val second = insertWithPhotos(listOf(reference), name = "Autora Dois")
    val firstFile =
      File(
        photoStorageRoot(),
        InternalContributorPhotoStorage.fileNameFor(first.id, reference.reference),
      ).apply { writeText("valid-photo") }
    // Only the first contributor's snapshot moves during its store.
    photoStorage.onStore = { contributorId, _ ->
      if (contributorId == first.id) {
        db.contributorDao().updateContributorExternalIds(
          first.id,
          """{"wikidata_author":"Q34660","openlibrary_author":"OL23919A"}""",
        )
      }
    }
    photoStorage.storeDelayMillis = 30

    List(2) { index ->
      async { repo.enrichIfNeeded(if (index == 0) first.id else second.id) }
    }.awaitAll()

    assertTrue(firstFile.isFile)
    val secondSaved = db.contributorDao().getContributorById(second.id)!!
    val secondPath = references(secondSaved).single().localPath
    assertNotNull(secondPath)
    assertTrue(File(secondPath!!).isFile)
    assertTrue(photoStorage.deleteCalls.isEmpty())
  }

  private fun photoStorageRoot(): File =
    File(tempRoot, "contributor_photos").apply { mkdirs() }

  private fun emptyListPhotoRow(): List<ContributorPhotoReference> =
    listOf(
      ContributorPhotoReference(
        reference = "openlibrary:5543033",
        source = "openlibrary",
        externalId = "5543033",
        license = "not-provided-by-api",
        attribution = "Open Library",
      )
    )
}
