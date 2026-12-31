package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.data.local.db.ContributionLinkEntity
import com.example.core.data.local.db.ContributorEntity
import com.example.core.data.local.db.DipeLibrisDatabase
import com.example.core.data.local.db.EditionEntity
import com.example.core.data.local.db.WorkEntity
import com.example.core.data.local.media.ContributorPhotoStorage
import com.example.core.data.local.media.StoredContributorPhoto
import com.example.core.data.repository.AuthorDiagnosticExporter
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.WindowWidthClass
import com.example.core.model.BibliographicMath
import com.example.core.model.ContributorRole
import com.example.feature.devmode.DevAuthorDiagnosticScreen
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AuthorDiagnosticExportTest {

  @get:Rule val composeTestRule = createComposeRule()

  private lateinit var context: Context
  private lateinit var db: DipeLibrisDatabase
  private lateinit var tempRoot: File
  private lateinit var photoRoot: File
  private lateinit var exporter: AuthorDiagnosticExporter

  private class FakePhotoStorage(private val root: File) : ContributorPhotoStorage {
    override suspend fun store(
      contributorId: Long,
      photoReference: String,
      downloadUrl: String,
    ): StoredContributorPhoto? = throw AssertionError("diagnostic must not download")

    override suspend fun resolveValidFile(localPath: String?): File? {
      if (localPath.isNullOrBlank()) return null
      val file = File(localPath)
      return file.takeIf {
        it.parentFile?.canonicalFile == root.canonicalFile &&
          it.isFile &&
          it.readText() == "valid-photo"
      }
    }

    override suspend fun deleteManaged(localPath: String?) =
      throw AssertionError("diagnostic must not delete")

    override suspend fun cleanupOrphans(
      validLocalPaths: Set<String>,
      minAgeMillis: Long,
      nowMillis: Long,
    ): Int = throw AssertionError("diagnostic must not clean up")
  }

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    tempRoot = Files.createTempDirectory("author-diagnostic-test").toFile()
    photoRoot = File(tempRoot, "contributor_photos").apply { mkdirs() }
    db = Room.inMemoryDatabaseBuilder(context, DipeLibrisDatabase::class.java)
      .addCallback(DipeLibrisDatabase.SEED_CALLBACK)
      .allowMainThreadQueries()
      .build()
    DipeLibrisDatabase.seedDefaultGenres(db.openHelper.writableDatabase)
    exporter = AuthorDiagnosticExporter(db.contributorDao(), FakePhotoStorage(photoRoot))
  }

  @After
  fun tearDown() {
    db.close()
    tempRoot.deleteRecursively()
  }

  private suspend fun insertContributor(
    name: String,
    externalIdsJson: String? = null,
    biography: String? = null,
    biographySource: String? = null,
    biographyLanguage: String? = null,
    photoReference: String? = null,
    photoSource: String? = null,
    photoLocalPath: String? = null,
    photoLocalStoredAtEpochMillis: Long? = null,
    occupationsJson: String? = null,
    occupationSource: String? = null,
    state: String = ContributorEntity.IDENTITY_UNRESOLVED,
    lastEnrichmentAtEpochMillis: Long? = null,
    customized: Boolean = false,
  ): ContributorEntity {
    val id = db.contributorDao().insertContributor(
      ContributorEntity(
        name = name,
        normalizedName = BibliographicMath.normalizeText(name),
        externalIdsJson = externalIdsJson,
        biography = biography,
        biographySource = biographySource,
        biographyLanguage = biographyLanguage,
        birthDateText = "1839",
        deathDateText = "1908",
        nationality = "brasileira",
        occupationsJson = occupationsJson,
        occupationSource = occupationSource,
        photoReference = photoReference,
        photoSource = photoSource,
        photoLocalPath = photoLocalPath,
        photoLocalStoredAtEpochMillis = photoLocalStoredAtEpochMillis,
        identityResolutionState = state,
        lastEnrichmentAtEpochMillis = lastEnrichmentAtEpochMillis,
        isEditorialDataCustomized = customized,
      ),
    )
    return db.contributorDao().getContributorById(id)!!
  }

  private suspend fun insertWorkWithLinks(
    contributorId: Long,
    title: String,
    roles: List<ContributorRole>,
  ): Long {
    val workId = db.bookDao().insertWork(WorkEntity(title = title, author = "Autor"))
    val editionId = db.bookDao().insertEdition(EditionEntity(workId = workId, isPrimary = true))
    roles.forEachIndexed { index, role ->
      db.contributorDao().insertContributionLink(
        ContributionLinkEntity(
          workId = workId,
          editionId = if (index == 0) null else editionId,
          contributorId = contributorId,
          role = role,
          displayOrder = index,
        ),
      )
    }
    return workId
  }

  private fun target(json: String, requestedName: String): JsonObject =
    Json.parseToJsonElement(json).jsonObject["targets"]!!.jsonArray
      .map { it.jsonObject }
      .single { it["requestedName"]!!.jsonPrimitive.content == requestedName }

  @Test
  fun zeroMachadoAndOneRowlingAreReportedWithoutSelectingAnything() = runBlocking {
    val rowling = insertContributor(
      name = "J. K. Rowling",
      externalIdsJson = """{"openlibrary_author":"OL23919A"}""",
      state = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
    )

    val export = exporter.load()

    assertEquals(0, export.previews[0].matchCount)
    assertEquals(1, export.previews[1].matchCount)
    assertEquals(rowling.id, export.previews[1].matches.single().localId)
    assertEquals(0, target(export.json, "Machado de Assis")["matchCount"]!!.jsonPrimitive.int)
    assertEquals(1, target(export.json, "J. K. Rowling")["matchCount"]!!.jsonPrimitive.int)
    val match = target(export.json, "J. K. Rowling")["matches"]!!.jsonArray.single().jsonObject
    assertEquals(
      "OL23919A",
      match["externalIds"]!!.jsonObject["openLibraryOlid"]!!.jsonPrimitive.content,
    )
    assertFalse(match["biography"]!!.jsonObject["present"]!!.jsonPrimitive.boolean)
  }

  @Test
  fun multipleMachadoRowsAndAccentedNormalizationReturnEveryDuplicate() = runBlocking {
    val first = insertContributor("Machado de Assis")
    val accented = insertContributor("Machado de Ássis")
    val rowlingVariant = insertContributor("J.K. Rowling")
    insertContributor("Machado de Assis Neto")

    val export = exporter.load()

    assertEquals(listOf(first.id, accented.id), export.previews[0].matches.map { it.localId })
    assertEquals(listOf(rowlingVariant.id), export.previews[1].matches.map { it.localId })
    assertEquals("machado de assis", export.previews[0].normalizedName)
    assertEquals("j k rowling", export.previews[1].normalizedName)
    assertEquals(2, target(export.json, "Machado de Assis")["matches"]!!.jsonArray.size)
  }

  @Test
  fun richDiagnosticSanitizesPhotoAndPreservesLinksWithoutWriting() = runBlocking {
    val validPhoto = File(photoRoot, "contributor_1_valid.jpg").apply {
      writeText("valid-photo")
    }
    val invalidPhoto = File(photoRoot, "contributor_2_invalid.jpg").apply {
      writeText("broken")
    }
    val missingPhotoPath = File(photoRoot, "contributor_3_missing.jpg").absolutePath
    val secretBio = "BIOGRAFIA INTEGRAL QUE NAO PODE SAIR"
    val machado = insertContributor(
      name = "Machado de Assis",
      externalIdsJson = """{"openlibrary_author":"OL93286A","wikidata_author":"Q311145"}""",
      biography = secretBio,
      biographySource = "openlibrary",
      biographyLanguage = "pt",
      photoReference = "wikimedia-commons:Machado.jpg",
      photoSource =
        "wikimedia-commons;license=CC BY-SA 4.0;attribution=Arquivo Nacional;" +
          "artist=Fotógrafo;credit=Acervo;" +
          "licenseUrl=https://example.org/license?token=segredo#fragmento;token=segredo",
      photoLocalPath = validPhoto.absolutePath,
      photoLocalStoredAtEpochMillis = 123L,
      occupationsJson = """["escritor","jornalista"]""",
      occupationSource = "wikidata",
      state = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
      lastEnrichmentAtEpochMillis = 456L,
      customized = true,
    )
    val rowling = insertContributor(
      name = "J. K. Rowling",
      externalIdsJson = """{"openlibrary_author":"OL23919A"}""",
      biography = "Bio curta",
      biographySource = "openlibrary",
      photoReference = "openlibrary:5543033",
      photoSource =
        "openlibrary;license=not-provided-by-api;attribution=Open Library;token=segredo",
      photoLocalPath = invalidPhoto.absolutePath,
      state = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
      lastEnrichmentAtEpochMillis = 789L,
    )
    val duplicate = insertContributor(
      name = "Machado de Assis",
      photoLocalPath = missingPhotoPath,
    )
    val firstWorkId = insertWorkWithLinks(
      machado.id,
      "Dom Casmurro",
      listOf(ContributorRole.AUTHOR, ContributorRole.TRANSLATOR),
    )
    val secondWorkId = insertWorkWithLinks(
      machado.id,
      "Memórias Póstumas",
      listOf(ContributorRole.ILLUSTRATOR),
    )
    insertWorkWithLinks(rowling.id, "Harry Potter", listOf(ContributorRole.AUTHOR))

    val beforeRows = listOf(machado, rowling, duplicate).map {
      db.contributorDao().getContributorById(it.id)
    }
    val beforeLinks = listOf(machado.id, rowling.id, duplicate.id).map {
      db.contributorDao().observeWorkLinksForContributor(it).first()
    }

    val export = exporter.load()
    val secondExport = exporter.load()

    assertEquals(export.json, secondExport.json)
    assertEquals(
      beforeRows,
      listOf(machado, rowling, duplicate).map { db.contributorDao().getContributorById(it.id) },
    )
    assertEquals(
      beforeLinks,
      listOf(machado.id, rowling.id, duplicate.id).map {
        db.contributorDao().observeWorkLinksForContributor(it).first()
      },
    )
    assertFalse(export.json.contains(secretBio))
    assertFalse(export.json.contains("segredo"))
    assertFalse(export.json.contains(tempRoot.absolutePath))
    assertFalse(export.json.contains("token="))

    val machadoMatches = target(export.json, "Machado de Assis")["matches"]!!.jsonArray
      .map { it.jsonObject }
    val rich = machadoMatches.single { it["localId"]!!.jsonPrimitive.long == machado.id }
    assertEquals(secretBio.length, rich["biography"]!!.jsonObject["characterCount"]!!.jsonPrimitive.int)
    assertEquals(
      "Q311145",
      rich["externalIds"]!!.jsonObject["wikidataQid"]!!.jsonPrimitive.content,
    )
    assertEquals(
      listOf("escritor", "jornalista"),
      rich["occupations"]!!.jsonArray.map { it.jsonPrimitive.content },
    )
    val richPhoto = rich["photo"]!!.jsonObject
    assertEquals("contributor_photos/contributor_1_valid.jpg", richPhoto["localRelativePath"]!!.jsonPrimitive.content)
    assertTrue(richPhoto["localFileExists"]!!.jsonPrimitive.boolean)
    assertTrue(richPhoto["localFileValid"]!!.jsonPrimitive.boolean)
    assertEquals("https://example.org/license", richPhoto["licenseUrl"]!!.jsonPrimitive.content)
    assertEquals(123L, richPhoto["localStoredAtEpochMillis"]!!.jsonPrimitive.long)
    assertEquals(456L, rich["lastEnrichmentAtEpochMillis"]!!.jsonPrimitive.long)
    assertTrue(rich["editorialDataCustomized"]!!.jsonPrimitive.boolean)

    val links = rich["workLinks"]!!.jsonArray.map { it.jsonObject }
    assertEquals(3, links.size)
    assertEquals(setOf(firstWorkId, secondWorkId), links.map { it["workId"]!!.jsonPrimitive.long }.toSet())
    assertEquals(
      setOf("AUTHOR", "TRANSLATOR", "ILLUSTRATOR"),
      links.map { it["role"]!!.jsonPrimitive.content }.toSet(),
    )

    val rowlingMatch = target(export.json, "J. K. Rowling")["matches"]!!.jsonArray
      .single().jsonObject
    val remotePhoto = rowlingMatch["photo"]!!.jsonObject
    assertEquals("openlibrary:5543033", remotePhoto["reference"]!!.jsonPrimitive.content)
    assertTrue(remotePhoto["localFileExists"]!!.jsonPrimitive.boolean)
    assertFalse(remotePhoto["localFileValid"]!!.jsonPrimitive.boolean)

    val missingMatch = machadoMatches.single {
      it["localId"]!!.jsonPrimitive.long == duplicate.id
    }
    val missingPhoto = missingMatch["photo"]!!.jsonObject
    assertFalse(missingPhoto["localFileExists"]!!.jsonPrimitive.boolean)
    assertFalse(missingPhoto["localFileValid"]!!.jsonPrimitive.boolean)
  }

  @Test
  fun diagnosticScreenPreviewsCountsAndCopiesOnlyOnExplicitAction() {
    runBlocking {
      insertContributor("Machado de Assis")
      insertContributor("Machado de Assis")
      insertContributor("J. K. Rowling")
    }
    composeTestRule.setContent {
      DipeLibrisTheme {
        DevAuthorDiagnosticScreen(
          widthClass = WindowWidthClass.COMPACT,
          onNavigateBack = {},
          exporter = exporter,
        )
      }
    }

    composeTestRule.onNodeWithText("Diagnóstico de autores").assertIsDisplayed()
    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      try {
        composeTestRule
          .onNodeWithTag("dev_author_diagnostic_preview_machado_de_assis")
          .assertExists()
        true
      } catch (t: Throwable) {
        false
      }
    }
    composeTestRule.onNodeWithText("2 correspondência(s)", substring = true).assertIsDisplayed()
    composeTestRule
      .onNodeWithTag("dev_mode_list")
      .performScrollToNode(hasTestTag("dev_author_diagnostic_preview_j_k_rowling"))
    composeTestRule.onNodeWithText("1 correspondência(s)", substring = true).assertIsDisplayed()
    composeTestRule
      .onNodeWithTag("dev_mode_list")
      .performScrollToNode(hasTestTag("dev_author_diagnostic_copy"))
    composeTestRule.onNodeWithTag("dev_author_diagnostic_copy").performClick()
    composeTestRule.onNodeWithTag("dev_author_diagnostic_copied").assertIsDisplayed()
  }
}
