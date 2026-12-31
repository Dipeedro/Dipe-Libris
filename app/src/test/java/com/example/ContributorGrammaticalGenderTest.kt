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
import com.example.core.data.repository.ContributorEnrichmentRepository
import com.example.core.data.repository.ContributorIdentityRepository
import com.example.core.model.BibliographicMath
import com.example.core.model.ContributorGrammaticalGender
import com.example.feature.author.OccupationGenderFormatter
import com.example.feature.author.toAuthorPresentation
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ContributorGrammaticalGenderTest {

  private lateinit var db: DipeLibrisDatabase
  private var now = 1_700_000_000_000L

  private class FakeSource : ContributorEnrichmentSource {
    var wikidata: WikidataAuthorData? = null
    var openLibraryCalls = 0
    var wikidataCalls = 0

    override suspend fun fetchOpenLibraryAuthor(olid: String): OpenLibraryAuthorData? {
      openLibraryCalls++
      return null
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
    source = FakeSource()
    repo =
      ContributorEnrichmentRepository(
        contributorDao = db.contributorDao(),
        source = source,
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

  @Test
  fun occupationFormsFollowDeclaredGenderAndNeutralFallback() {
    assertEquals(
      "produtora de cinema",
      OccupationGenderFormatter.format(
        "produtor de cinema",
        ContributorGrammaticalGender.FEMININE,
      ),
    )
    assertEquals(
      "escritora",
      OccupationGenderFormatter.format("escritor", ContributorGrammaticalGender.FEMININE),
    )
    assertEquals(
      "tradutora",
      OccupationGenderFormatter.format("tradutor", ContributorGrammaticalGender.FEMININE),
    )
    assertEquals(
      "autor",
      OccupationGenderFormatter.format("autora", ContributorGrammaticalGender.MASCULINE),
    )
    assertEquals(
      "escritor",
      OccupationGenderFormatter.format("escritor", ContributorGrammaticalGender.MASCULINE),
    )
    assertEquals("autoria", OccupationGenderFormatter.format("autor", null))
    assertEquals(
      "tradução",
      OccupationGenderFormatter.format("tradutor", ContributorGrammaticalGender.OTHER),
    )
    assertEquals(
      "linguista",
      OccupationGenderFormatter.format("linguista", ContributorGrammaticalGender.FEMININE),
    )
    assertEquals(
      "writer",
      OccupationGenderFormatter.format("writer", ContributorGrammaticalGender.FEMININE),
    )
  }

  @Test
  fun freshConfirmedAuthorBackfillsGenderWithoutMovingFreshnessStamp() = runBlocking {
    val stamp = now - 86_400_000L
    val id =
      db.contributorDao().insertContributor(
        ContributorEntity(
          name = "J.K. Rowling",
          normalizedName = BibliographicMath.normalizeText("J.K. Rowling"),
          externalIdsJson =
            """{"openlibrary_author":"OL23919A","wikidata_author":"Q34660"}""",
          biography = "Bio existente.",
          occupationsJson = """["produtor de cinema","escritor"]""",
          occupationSource = "wikidata",
          identityResolutionState = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
          lastEnrichmentAtEpochMillis = stamp,
        )
      )
    source.wikidata =
      WikidataAuthorData(
        qid = "Q34660",
        occupations = listOf("produtor de cinema", "escritor"),
        grammaticalGender = ContributorGrammaticalGender.FEMININE,
        grammaticalGenderSource = "wikidata:P21:Q6581072",
      )

    repo.enrichIfNeeded(id)

    val saved = db.contributorDao().getContributorById(id)!!
    assertEquals("FEMININE", saved.grammaticalGender)
    assertEquals("wikidata:P21:Q6581072", saved.grammaticalGenderSource)
    assertEquals(stamp, saved.lastEnrichmentAtEpochMillis)
    assertEquals("Bio existente.", saved.biography)
    assertEquals(0, source.openLibraryCalls)
    assertEquals(1, source.wikidataCalls)
    assertEquals(
      "produtora de cinema · escritora",
      saved.toAuthorPresentation().occupationLine,
    )
  }

  @Test
  fun failedGenderBackfillPreservesDataStampAndDoesNotRepeatInProcess() = runBlocking {
    val stamp = now - 86_400_000L
    val id =
      db.contributorDao().insertContributor(
        ContributorEntity(
          name = "Machado de Assis",
          normalizedName = BibliographicMath.normalizeText("Machado de Assis"),
          externalIdsJson = """{"wikidata_author":"Q123"}""",
          biography = "Bio existente.",
          occupationsJson = """["autor","escritor"]""",
          occupationSource = "wikidata",
          identityResolutionState = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
          lastEnrichmentAtEpochMillis = stamp,
        )
      )
    source.wikidata = null

    repo.enrichIfNeeded(id)
    repo.enrichIfNeeded(id)

    val saved = db.contributorDao().getContributorById(id)!!
    assertNull(saved.grammaticalGender)
    assertEquals(stamp, saved.lastEnrichmentAtEpochMillis)
    assertEquals("Bio existente.", saved.biography)
    assertEquals(1, source.wikidataCalls)
  }

  @Test
  fun migration10To11PreservesContributorAndAddsNullableGender() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dbName = "migration_v10_v11_gender_test.db"
    context.deleteDatabase(dbName)
    val dbFile = context.getDatabasePath(dbName)
    dbFile.parentFile?.mkdirs()

    val schemaFile =
      listOf(
          File("schemas/com.example.core.data.local.db.DipeLibrisDatabase/10.json"),
          File("app/schemas/com.example.core.data.local.db.DipeLibrisDatabase/10.json"),
        )
        .first { it.isFile }
    val schema = JSONObject(schemaFile.readText()).getJSONObject("database")
    val raw = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
    try {
      val entities = schema.getJSONArray("entities")
      for (i in 0 until entities.length()) {
        val entity = entities.getJSONObject(i)
        raw.execSQL(
          entity.getString("createSql").replace(
            "\${TABLE_NAME}",
            entity.getString("tableName"),
          )
        )
        val indices = entity.optJSONArray("indices")
        if (indices != null) {
          for (j in 0 until indices.length()) {
            raw.execSQL(
              indices.getJSONObject(j).getString("createSql").replace(
                "\${TABLE_NAME}",
                entity.getString("tableName"),
              )
            )
          }
        }
      }
      raw.execSQL(
        "INSERT INTO contributors (" +
          "id, name, normalizedName, externalIdsJson, biography, occupationsJson, " +
          "occupationSource, identityResolutionState, lastEnrichmentAtEpochMillis, " +
          "isEditorialDataCustomized) VALUES (" +
          "13, 'J. K. Rowling', 'j k rowling', " +
          "'{\"wikidata_author\":\"Q34660\"}', 'Bio.', '[\"escritor\"]', " +
          "'wikidata', 'CONFIRMED_EXTERNAL', 123, 0)"
      )
      raw.version = 10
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
      val row = migrated.contributorDao().getContributorById(13)!!
      assertEquals("J. K. Rowling", row.name)
      assertEquals("Bio.", row.biography)
      assertEquals("""["escritor"]""", row.occupationsJson)
      assertNull(row.grammaticalGender)
      assertNull(row.grammaticalGenderSource)
    } finally {
      migrated.close()
      context.deleteDatabase(dbName)
    }
  }
}
