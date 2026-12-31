package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.data.local.db.ContributorEntity
import com.example.core.data.local.db.DipeLibrisDatabase
import com.example.core.data.repository.RoomLibraryRepository
import com.example.core.model.BibliographicMath
import com.example.core.model.BookReviewSubmission
import com.example.core.model.CandidateContributor
import com.example.core.model.ContributorRole
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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
 * Marco 2: contributor identity. Homonyms with the same normalized name coexist as
 * distinct rows, external identifiers are the only automatic identity, nothing is
 * fused by name alone, and the Room 6 -> 7 migration preserves every contributor,
 * local id, link and externalIdsJson.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ContributorIdentityMarco2Test {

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
    repo = repositoryFor(db)
  }

  @After
  fun tearDown() {
    db.close()
  }

  private fun repositoryFor(database: DipeLibrisDatabase) =
    RoomLibraryRepository(
      bookDao = database.bookDao(),
      shelfDao = database.shelfDao(),
      editionDao = database.editionDao(),
      copyDao = database.copyDao(),
      readingJourneyDao = database.readingJourneyDao(),
      database = database,
      genreDao = database.genreDao(),
      contributorDao = database.contributorDao(),
      metadataSuggestionDao = database.metadataSuggestionDao(),
    )

  private fun submission(title: String, contributors: List<CandidateContributor>) =
    BookReviewSubmission(title = title, contributors = contributors)

  private suspend fun rowsNamed(name: String): List<ContributorEntity> =
    db.contributorDao().findAllByNormalizedName(BibliographicMath.normalizeText(name))

  private fun idsOf(row: ContributorEntity): Map<String, String> =
    row.externalIdsJson?.let { Json.decodeFromString<Map<String, String>>(it) } ?: emptyMap()

  // D + J: homonyms with distinct OLIDs coexist; a name-only candidate is never
  // fused into either of them.
  @Test
  fun homonymsWithDistinctIdsCoexistAndNameOnlyNeverFuses() = runBlocking {
    repo.saveBookFromReview(
      submission(
        "Livro Um",
        listOf(
          CandidateContributor(
            name = "João Silva",
            externalIds = mapOf(CandidateContributor.KEY_OPENLIBRARY_AUTHOR to "OL111A"),
          )
        ),
      )
    )
    repo.saveBookFromReview(
      submission(
        "Livro Dois",
        listOf(
          CandidateContributor(
            name = "João Silva",
            externalIds = mapOf(CandidateContributor.KEY_OPENLIBRARY_AUTHOR to "OL222A"),
          )
        ),
      )
    )
    var rows = rowsNamed("João Silva")
    assertEquals(2, rows.size)
    assertEquals(
      setOf("OL111A", "OL222A"),
      rows.mapNotNull { idsOf(it)[CandidateContributor.KEY_OPENLIBRARY_AUTHOR] }.toSet(),
    )
    assertTrue(rows.all { it.identityResolutionState == ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL })

    repo.saveBookFromReview(
      submission("Livro Três", listOf(CandidateContributor(name = "João Silva")))
    )
    rows = rowsNamed("João Silva")
    assertEquals(3, rows.size)
    val unresolved = rows.single { it.externalIdsJson == null }
    assertEquals(ContributorEntity.IDENTITY_UNRESOLVED, unresolved.identityResolutionState)
  }

  // E: OLID and QID coexist on the same contributor, including when the second
  // source arrives later alongside an already-known identifier.
  @Test
  fun olidAndQidCoexistOnSameContributor() = runBlocking {
    repo.saveBookFromReview(
      submission(
        "Livro Um",
        listOf(
          CandidateContributor(
            name = "Machado de Assis",
            externalIds = mapOf(CandidateContributor.KEY_OPENLIBRARY_AUTHOR to "OL123A"),
          )
        ),
      )
    )
    repo.saveBookFromReview(
      submission(
        "Livro Dois",
        listOf(
          CandidateContributor(
            name = "Machado de Assis",
            externalIds =
              mapOf(
                CandidateContributor.KEY_OPENLIBRARY_AUTHOR to "OL123A",
                CandidateContributor.KEY_WIKIDATA_AUTHOR to "Q123",
              ),
          )
        ),
      )
    )
    val row = rowsNamed("Machado de Assis").single()
    assertEquals("OL123A", idsOf(row)[CandidateContributor.KEY_OPENLIBRARY_AUTHOR])
    assertEquals("Q123", idsOf(row)[CandidateContributor.KEY_WIKIDATA_AUTHOR])
  }

  // F: an identifier already associated is never transferred to another person,
  // and split identifiers mark a conflict instead of merging rows.
  @Test
  fun associatedIdNeverTransfersAndSplitIdsMarkConflict() = runBlocking {
    repo.saveBookFromReview(
      submission(
        "Livro Um",
        listOf(
          CandidateContributor(
            name = "João Silva",
            externalIds =
              mapOf(
                CandidateContributor.KEY_OPENLIBRARY_AUTHOR to "OL111A",
                CandidateContributor.KEY_WIKIDATA_AUTHOR to "Q111",
              ),
          )
        ),
      )
    )
    // Same QID under a different name: identity follows the identifier, no new
    // row receives the QID and nothing is transferred.
    repo.saveBookFromReview(
      submission(
        "Livro Dois",
        listOf(
          CandidateContributor(
            name = "Maria Souza",
            externalIds = mapOf(CandidateContributor.KEY_WIKIDATA_AUTHOR to "Q111"),
          )
        ),
      )
    )
    assertTrue(rowsNamed("Maria Souza").isEmpty())
    assertEquals(1, rowsNamed("João Silva").size)

    // OLID of one row + QID of another: conflict, rows stay separate and marked.
    repo.saveBookFromReview(
      submission(
        "Livro Três",
        listOf(
          CandidateContributor(
            name = "Ana Lima",
            externalIds = mapOf(CandidateContributor.KEY_OPENLIBRARY_AUTHOR to "OL333A"),
          )
        ),
      )
    )
    repo.saveBookFromReview(
      submission(
        "Livro Quatro",
        listOf(
          CandidateContributor(
            name = "João Silva",
            externalIds =
              mapOf(
                CandidateContributor.KEY_OPENLIBRARY_AUTHOR to "OL111A",
                CandidateContributor.KEY_WIKIDATA_AUTHOR to "Q999",
              ),
          )
        ),
      )
    )
    // Q999 conflicts with the stored Q111 for the same source: preserved, not
    // replaced, and the row is marked for future manual resolution.
    assertEquals(
      "Q111",
      idsOf(rowsNamed("João Silva").single())[CandidateContributor.KEY_WIKIDATA_AUTHOR],
    )
    assertEquals(
      ContributorEntity.IDENTITY_CONFLICT,
      rowsNamed("João Silva").single().identityResolutionState,
    )

    repo.saveBookFromReview(
      submission(
        "Livro Cinco",
        listOf(
          CandidateContributor(
            name = "Ana Lima",
            externalIds =
              mapOf(
                CandidateContributor.KEY_OPENLIBRARY_AUTHOR to "OL333A",
                CandidateContributor.KEY_WIKIDATA_AUTHOR to "Q111",
              ),
          )
        ),
      )
    )
    val ana = rowsNamed("Ana Lima").single()
    val joao = rowsNamed("João Silva").single()
    assertEquals(ContributorEntity.IDENTITY_CONFLICT, ana.identityResolutionState)
    assertEquals(ContributorEntity.IDENTITY_CONFLICT, joao.identityResolutionState)
    assertNull(idsOf(ana)[CandidateContributor.KEY_WIKIDATA_AUTHOR])
    assertEquals("Q111", idsOf(joao)[CandidateContributor.KEY_WIKIDATA_AUTHOR])
  }

  // G + I: manual contributor works with no identifiers, and a later update
  // without identifiers never erases stored ones.
  @Test
  fun manualContributorWorksAndUpdateWithoutIdsPreservesStoredIds() = runBlocking {
    repo.saveBookFromReview(
      submission("Livro Manual", listOf(CandidateContributor(name = "Autora Manual")))
    )
    val manual = rowsNamed("Autora Manual").single()
    assertNull(manual.externalIdsJson)
    assertEquals(ContributorEntity.IDENTITY_UNRESOLVED, manual.identityResolutionState)

    repo.saveBookFromReview(
      submission(
        "Livro Um",
        listOf(
          CandidateContributor(
            name = "Machado de Assis",
            externalIds = mapOf(CandidateContributor.KEY_OPENLIBRARY_AUTHOR to "OL123A"),
          )
        ),
      )
    )
    repo.saveBookFromReview(
      submission("Livro Dois", listOf(CandidateContributor(name = "Machado de Assis")))
    )
    val identified =
      rowsNamed("Machado de Assis").single { it.externalIdsJson != null }
    assertEquals("OL123A", idsOf(identified)[CandidateContributor.KEY_OPENLIBRARY_AUTHOR])
  }

  // A + B + C + H: a realistic v6 database (exported schema fixture) migrates to
  // v7 preserving contributors, local ids, work/edition links and externalIdsJson;
  // old contributors without identifiers keep working after the migration.
  @Test
  fun migration6To7PreservesContributorsLinksAndExternalIds() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dbName = "migration_v6_v7_test.db"
    context.deleteDatabase(dbName)
    val dbFile = context.getDatabasePath(dbName)
    dbFile.parentFile?.mkdirs()

    val rawV6 = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
    try {
      createV6Schema(rawV6)
      rawV6.execSQL(
        "INSERT INTO genres (id, slug, namePt, nameEn, isCustom, createdAtEpochMillis) " +
          "VALUES (1, 'literature', 'Literatura', 'Literature', 0, 1000)"
      )
      rawV6.execSQL(
        "INSERT INTO works (id, title, author, status, isFavorite, createdAtEpochMillis, updatedAtEpochMillis) " +
          "VALUES (7, 'Dom Casmurro', 'Machado de Assis', 'READ', 1, 1000, 2000)"
      )
      rawV6.execSQL(
        "INSERT INTO works (id, title, author, status, isFavorite, createdAtEpochMillis, updatedAtEpochMillis) " +
          "VALUES (8, 'Livro Antigo', 'Autor Antigo', 'TO_READ', 0, 1000, 2000)"
      )
      rawV6.execSQL("INSERT INTO editions (id, workId, isPrimary) VALUES (70, 7, 1)")
      rawV6.execSQL(
        "INSERT INTO contributors (id, name, normalizedName, externalIdsJson) VALUES " +
          "(41, 'Machado de Assis', 'machado de assis', " +
          "'{\"openlibrary_author\":\"OL123A\",\"wikidata_author\":\"Q123\"}')"
      )
      rawV6.execSQL(
        "INSERT INTO contributors (id, name, normalizedName, externalIdsJson) VALUES " +
          "(42, 'Autor Antigo', 'autor antigo', NULL)"
      )
      rawV6.execSQL(
        "INSERT INTO contributors (id, name, normalizedName, externalIdsJson) VALUES " +
          "(43, 'Lia Wyler', 'lia wyler', '{\"openlibrary_author\":\"OL777A\"}')"
      )
      rawV6.execSQL(
        "INSERT INTO contribution_links (id, workId, editionId, contributorId, role, displayOrder) " +
          "VALUES (1, 7, NULL, 41, 'AUTHOR', 0)"
      )
      rawV6.execSQL(
        "INSERT INTO contribution_links (id, workId, editionId, contributorId, role, displayOrder) " +
          "VALUES (2, 7, 70, 43, 'TRANSLATOR', 100)"
      )
      rawV6.execSQL(
        "INSERT INTO contribution_links (id, workId, editionId, contributorId, role, displayOrder) " +
          "VALUES (3, 8, NULL, 42, 'AUTHOR', 0)"
      )
      rawV6.version = 6
    } finally {
      rawV6.close()
    }

    val migratedDb =
      Room.databaseBuilder(context, DipeLibrisDatabase::class.java, dbName)
        .addMigrations(*DipeLibrisDatabase.MIGRATIONS)
        .allowMainThreadQueries()
        .build()
    try {
      val writable = migratedDb.openHelper.writableDatabase
      assertEquals(11, writable.version) // chain continues through grammatical-gender 10->11

      val dao = migratedDb.contributorDao()
      val machado = dao.getContributorById(41)!!
      assertEquals("Machado de Assis", machado.name)
      assertEquals("OL123A", idsOf(machado)[CandidateContributor.KEY_OPENLIBRARY_AUTHOR])
      assertEquals("Q123", idsOf(machado)[CandidateContributor.KEY_WIKIDATA_AUTHOR])
      assertEquals(ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL, machado.identityResolutionState)
      assertNull(machado.biography)
      assertNull(machado.photoReference)
      assertNull(machado.lastEnrichmentAtEpochMillis)
      assertEquals(false, machado.isEditorialDataCustomized)

      val antigo = dao.getContributorById(42)!!
      assertNull(antigo.externalIdsJson)
      assertEquals(ContributorEntity.IDENTITY_UNRESOLVED, antigo.identityResolutionState)

      val links = dao.getContributorsForWork(7)
      assertEquals(listOf(41L, 43L), links.map { it.contributorId })
      assertEquals(ContributorRole.TRANSLATOR, links[1].role)
      assertEquals(70L, links[1].editionId)
      assertEquals(listOf(42L), dao.getContributorsForWork(8).map { it.contributorId })

      // H: the old contributor without identifiers still works after migration,
      // and a homonym can now be added beside an existing name.
      val migratedRepo = repositoryFor(migratedDb)
      migratedRepo.saveBookFromReview(
        submission(
          "Outro Livro Antigo",
          listOf(
            CandidateContributor(
              name = "Autor Antigo",
              externalIds = mapOf(CandidateContributor.KEY_OPENLIBRARY_AUTHOR to "OL888A"),
            )
          ),
        )
      )
      val antigos =
        dao.findAllByNormalizedName(BibliographicMath.normalizeText("Autor Antigo"))
      assertEquals(2, antigos.size)
      assertEquals(42L, antigos.first().id)
      assertNull(antigos.first().externalIdsJson)
    } finally {
      migratedDb.close()
      context.deleteDatabase(dbName)
    }
  }

  /** Builds the exact v6 schema from the exported Room schema fixture. */
  private fun createV6Schema(raw: SQLiteDatabase) {
    val schemaFile =
      listOf(
          File("schemas/com.example.core.data.local.db.DipeLibrisDatabase/6.json"),
          File("app/schemas/com.example.core.data.local.db.DipeLibrisDatabase/6.json"),
        )
        .firstOrNull { it.exists() }
        ?: error("Exported Room schema 6.json not found from ${File(".").absolutePath}")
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
