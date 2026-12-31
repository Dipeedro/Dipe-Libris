package com.example

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.example.core.data.local.db.DiaryEntryEntity
import com.example.core.data.local.db.DipeLibrisDatabase
import com.example.core.data.local.db.EditionEntity
import com.example.core.data.local.db.WorkEntity
import com.example.core.data.repository.RoomDiaryRepository
import com.example.core.data.repository.RoomLibraryRepository
import com.example.core.model.ReadingStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DipeLibrisDatabaseIntegrityTest {

  private lateinit var db: DipeLibrisDatabase
  private lateinit var libraryRepo: RoomLibraryRepository
  private lateinit var diaryRepo: RoomDiaryRepository

  @Before
  fun setUp() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    db =
      Room.inMemoryDatabaseBuilder(context, DipeLibrisDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    libraryRepo = RoomLibraryRepository(db.bookDao(), db.shelfDao())
    diaryRepo = RoomDiaryRepository(db.diaryDao())
  }

  @After
  fun tearDown() {
    db.close()
  }

  @Test
  fun addBookPersistsWorkEditionAndCopyAtomically() = runBlocking {
    val workId =
      libraryRepo.addBook(
        title = "Memórias Póstumas de Brás Cubas",
        author = "Machado de Assis",
        totalPages = 320,
        publicationYear = 1881,
        editionNote = "Editora 34",
        status = ReadingStatus.FINISHED,
      )

    val book = libraryRepo.observeBook(workId).first()
    assertNotNull(book)
    assertEquals("Memórias Póstumas de Brás Cubas", book!!.title)
    assertNotNull(book.primaryEdition)
    assertEquals(320, book.primaryEdition!!.totalPages)
    assertEquals(1881, book.primaryEdition!!.publicationYear)
    assertNotNull(book.primaryCopy)
    assertEquals(book.primaryEdition!!.id, book.primaryCopy!!.editionId)

    assertEquals(1, countRows("works"))
    assertEquals(1, countRows("editions"))
    assertEquals(1, countRows("book_copies"))
  }

  @Test
  fun transactionRollsBackWorkWhenEditionInsertionFails() = runBlocking {
    try {
      db.withTransaction {
        db.bookDao()
          .insertWork(
            WorkEntity(
              title = "Obra Incompleta",
              author = "Autor Teste",
              status = ReadingStatus.UNREAD,
            )
          )
        // Violates foreign key constraint on works(id)
        db.bookDao().insertEdition(EditionEntity(workId = 999_999L, totalPages = 120))
      }
      fail("Expected SQLiteConstraintException due to invalid foreign key")
    } catch (_: SQLiteConstraintException) {
      // Expected rollback
    }

    assertEquals(0, countRows("works"))
    assertEquals(0, countRows("editions"))
    assertEquals(0, countRows("book_copies"))
  }

  @Test
  fun duplicatePrimaryKeyAbortsInsteadOfReplacing() = runBlocking {
    val id =
      db.bookDao()
        .insertWork(
          WorkEntity(
            id = 42L,
            title = "Original Title",
            author = "Original Author",
          )
        )
    assertEquals(42L, id)

    try {
      db.bookDao()
        .insertWork(
          WorkEntity(
            id = 42L,
            title = "Overwrite Attempt",
            author = "Another Author",
          )
        )
      fail("Expected SQLiteConstraintException on duplicate primary key with ABORT")
    } catch (_: SQLiteConstraintException) {
      // Expected
    }

    val stored = libraryRepo.observeBook(42L).first()
    assertEquals("Original Title", stored?.title)
  }

  @Test
  fun deletingBookCascadesEditionsCopiesAndDiaryNotes() = runBlocking {
    val workId =
      libraryRepo.addBook(
        title = "A Paixão Segundo G.H.",
        author = "Clarice Lispector",
        totalPages = 192,
        publicationYear = 1964,
        editionNote = null,
        status = ReadingStatus.READING,
      )
    diaryRepo.addEntry("Anotação essencial de leitura.", workId)

    assertEquals(1, countRows("works"))
    assertEquals(1, countRows("editions"))
    assertEquals(1, countRows("book_copies"))
    assertEquals(1, countRows("diary_entries"))

    libraryRepo.deleteBook(workId)

    assertEquals(0, countRows("works"))
    assertEquals(0, countRows("editions"))
    assertEquals(0, countRows("book_copies"))
    assertEquals(0, countRows("diary_entries"))
    assertTrue(diaryRepo.observeAllEntries().first().isEmpty())
  }

  @Test
  fun insertingDiaryEntryWithInvalidWorkIdFailsForeignKeyConstraint() = runBlocking {
    try {
      db.diaryDao().insertEntry(DiaryEntryEntity(workId = 999_999L, content = "Nota sem livro"))
      fail("Expected SQLiteConstraintException when inserting diary entry without existing work")
    } catch (_: SQLiteConstraintException) {
      // Expected constraint enforcement
    }
    assertEquals(0, countRows("diary_entries"))
  }

  @Test
  fun migration1To2RemovesOrphanNotesAndPreservesBookLinkedNotes() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dbName = "migration_v1_v2_test.db"
    context.deleteDatabase(dbName)

    val dbFile = context.getDatabasePath(dbName)
    dbFile.parentFile?.mkdirs()
    val rawV1 = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
    try {
      rawV1.execSQL(
        """
        CREATE TABLE works (
          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          title TEXT NOT NULL,
          author TEXT NOT NULL,
          status TEXT NOT NULL,
          isFavorite INTEGER NOT NULL,
          typographyPresetOverride TEXT,
          createdAtEpochMillis INTEGER NOT NULL,
          updatedAtEpochMillis INTEGER NOT NULL
        )
        """.trimIndent()
      )
      rawV1.execSQL(
        """
        CREATE TABLE editions (
          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          workId INTEGER NOT NULL,
          publisherOrNote TEXT,
          publicationYear INTEGER,
          totalPages INTEGER,
          isbn TEXT,
          coverUri TEXT,
          FOREIGN KEY(workId) REFERENCES works(id) ON UPDATE NO ACTION ON DELETE CASCADE
        )
        """.trimIndent()
      )
      rawV1.execSQL("CREATE INDEX index_editions_workId ON editions (workId)")
      rawV1.execSQL(
        """
        CREATE TABLE book_copies (
          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          editionId INTEGER NOT NULL,
          currentPage INTEGER NOT NULL,
          physicalFormat TEXT,
          personalNote TEXT,
          FOREIGN KEY(editionId) REFERENCES editions(id) ON UPDATE NO ACTION ON DELETE CASCADE
        )
        """.trimIndent()
      )
      rawV1.execSQL("CREATE INDEX index_book_copies_editionId ON book_copies (editionId)")
      rawV1.execSQL(
        """
        CREATE TABLE shelves (
          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          name TEXT NOT NULL,
          description TEXT,
          type TEXT NOT NULL,
          isFeatured INTEGER NOT NULL,
          createdAtEpochMillis INTEGER NOT NULL
        )
        """.trimIndent()
      )
      rawV1.execSQL(
        """
        CREATE TABLE book_shelf_cross_ref (
          workId INTEGER NOT NULL,
          shelfId INTEGER NOT NULL,
          PRIMARY KEY(workId, shelfId),
          FOREIGN KEY(workId) REFERENCES works(id) ON UPDATE NO ACTION ON DELETE CASCADE,
          FOREIGN KEY(shelfId) REFERENCES shelves(id) ON UPDATE NO ACTION ON DELETE CASCADE
        )
        """.trimIndent()
      )
      rawV1.execSQL("CREATE INDEX index_book_shelf_cross_ref_shelfId ON book_shelf_cross_ref (shelfId)")
      rawV1.execSQL(
        """
        CREATE TABLE diary_entries (
          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          workId INTEGER,
          content TEXT NOT NULL,
          createdAtEpochMillis INTEGER NOT NULL,
          FOREIGN KEY(workId) REFERENCES works(id) ON UPDATE NO ACTION ON DELETE SET NULL
        )
        """.trimIndent()
      )
      rawV1.execSQL("CREATE INDEX index_diary_entries_workId ON diary_entries (workId)")
      rawV1.execSQL(
        """
        CREATE TABLE reading_sessions (
          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          workId INTEGER NOT NULL,
          startEpochMillis INTEGER NOT NULL,
          endEpochMillis INTEGER,
          rereadNumber INTEGER NOT NULL,
          FOREIGN KEY(workId) REFERENCES works(id) ON UPDATE NO ACTION ON DELETE CASCADE
        )
        """.trimIndent()
      )
      rawV1.execSQL("CREATE INDEX index_reading_sessions_workId ON reading_sessions (workId)")

      rawV1.execSQL(
        "INSERT INTO works (id, title, author, status, isFavorite, createdAtEpochMillis, updatedAtEpochMillis) VALUES (1, 'Macunaíma', 'Mário de Andrade', 'READING', 0, 1000, 1000)"
      )
      rawV1.execSQL(
        "INSERT INTO diary_entries (id, workId, content, createdAtEpochMillis) VALUES (10, 1, 'Nota vinculada válida.', 2000)"
      )
      rawV1.execSQL(
        "INSERT INTO diary_entries (id, workId, content, createdAtEpochMillis) VALUES (11, NULL, 'Nota sem livro.', 3000)"
      )
      rawV1.execSQL(
        "INSERT INTO diary_entries (id, workId, content, createdAtEpochMillis) VALUES (12, 999, 'Nota órfã.', 4000)"
      )
      rawV1.version = 1
    } finally {
      rawV1.close()
    }

    val migratedDb =
      Room.databaseBuilder(context, DipeLibrisDatabase::class.java, dbName)
        .addMigrations(*DipeLibrisDatabase.MIGRATIONS)
        .allowMainThreadQueries()
        .build()
    try {
      val repo = RoomDiaryRepository(migratedDb.diaryDao())
      val surviving = repo.observeAllEntries().first()
      assertEquals(1, surviving.size)
      assertEquals(1L, surviving.first().workId)
      assertEquals("Nota vinculada válida.", surviving.first().content)

      migratedDb.bookDao().deleteWorkById(1L)
      assertTrue(repo.observeAllEntries().first().isEmpty())
    } finally {
      migratedDb.close()
      context.deleteDatabase(dbName)
    }
  }

  @Test
  fun migration2To3PreservesCatalogSeedsJourneysAndSetsPrimaryEdition() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dbName = "migration_v2_v3_test.db"
    context.deleteDatabase(dbName)

    val dbFile = context.getDatabasePath(dbName)
    dbFile.parentFile?.mkdirs()
    val rawV2 = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
    try {
      rawV2.execSQL(
        """
        CREATE TABLE works (
          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          title TEXT NOT NULL,
          author TEXT NOT NULL,
          status TEXT NOT NULL,
          isFavorite INTEGER NOT NULL,
          typographyPresetOverride TEXT,
          createdAtEpochMillis INTEGER NOT NULL,
          updatedAtEpochMillis INTEGER NOT NULL
        )
        """.trimIndent()
      )
      rawV2.execSQL(
        """
        CREATE TABLE editions (
          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          workId INTEGER NOT NULL,
          publisherOrNote TEXT,
          publicationYear INTEGER,
          totalPages INTEGER,
          isbn TEXT,
          coverUri TEXT,
          FOREIGN KEY(workId) REFERENCES works(id) ON UPDATE NO ACTION ON DELETE CASCADE
        )
        """.trimIndent()
      )
      rawV2.execSQL("CREATE INDEX index_editions_workId ON editions (workId)")
      rawV2.execSQL(
        """
        CREATE TABLE book_copies (
          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          editionId INTEGER NOT NULL,
          currentPage INTEGER NOT NULL,
          physicalFormat TEXT,
          personalNote TEXT,
          FOREIGN KEY(editionId) REFERENCES editions(id) ON UPDATE NO ACTION ON DELETE CASCADE
        )
        """.trimIndent()
      )
      rawV2.execSQL("CREATE INDEX index_book_copies_editionId ON book_copies (editionId)")
      rawV2.execSQL(
        """
        CREATE TABLE shelves (
          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          name TEXT NOT NULL,
          description TEXT,
          type TEXT NOT NULL,
          isFeatured INTEGER NOT NULL,
          createdAtEpochMillis INTEGER NOT NULL
        )
        """.trimIndent()
      )
      rawV2.execSQL(
        """
        CREATE TABLE book_shelf_cross_ref (
          workId INTEGER NOT NULL,
          shelfId INTEGER NOT NULL,
          PRIMARY KEY(workId, shelfId),
          FOREIGN KEY(workId) REFERENCES works(id) ON UPDATE NO ACTION ON DELETE CASCADE,
          FOREIGN KEY(shelfId) REFERENCES shelves(id) ON UPDATE NO ACTION ON DELETE CASCADE
        )
        """.trimIndent()
      )
      rawV2.execSQL("CREATE INDEX index_book_shelf_cross_ref_shelfId ON book_shelf_cross_ref (shelfId)")
      rawV2.execSQL(
        """
        CREATE TABLE diary_entries (
          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          workId INTEGER NOT NULL,
          content TEXT NOT NULL,
          createdAtEpochMillis INTEGER NOT NULL,
          FOREIGN KEY(workId) REFERENCES works(id) ON UPDATE NO ACTION ON DELETE CASCADE
        )
        """.trimIndent()
      )
      rawV2.execSQL("CREATE INDEX index_diary_entries_workId ON diary_entries (workId)")
      rawV2.execSQL(
        """
        CREATE TABLE reading_sessions (
          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          workId INTEGER NOT NULL,
          startEpochMillis INTEGER NOT NULL,
          endEpochMillis INTEGER,
          rereadNumber INTEGER NOT NULL,
          FOREIGN KEY(workId) REFERENCES works(id) ON UPDATE NO ACTION ON DELETE CASCADE
        )
        """.trimIndent()
      )
      rawV2.execSQL("CREATE INDEX index_reading_sessions_workId ON reading_sessions (workId)")

      rawV2.execSQL(
        "INSERT INTO works (id, title, author, status, isFavorite, createdAtEpochMillis, updatedAtEpochMillis) VALUES (1, 'A Hora da Estrela', 'Clarice Lispector', 'READING', 1, 1000, 2000)"
      )
      rawV2.execSQL(
        "INSERT INTO editions (id, workId, publisherOrNote, publicationYear, totalPages, isbn, coverUri) VALUES (10, 1, 'Rocco', 1998, 100, NULL, NULL)"
      )
      rawV2.execSQL(
        "INSERT INTO editions (id, workId, publisherOrNote, publicationYear, totalPages, isbn, coverUri) VALUES (11, 1, 'Edição Bolso', 2010, 120, NULL, NULL)"
      )
      rawV2.execSQL(
        "INSERT INTO book_copies (id, editionId, currentPage, physicalFormat, personalNote) VALUES (20, 10, 45, 'Brochura', 'Exemplar antigo')"
      )
      rawV2.version = 2
    } finally {
      rawV2.close()
    }

    val migratedDb =
      Room.databaseBuilder(context, DipeLibrisDatabase::class.java, dbName)
        .addMigrations(*DipeLibrisDatabase.MIGRATIONS)
        .allowMainThreadQueries()
        .build()
    try {
      val repo =
        RoomLibraryRepository(
          bookDao = migratedDb.bookDao(),
          shelfDao = migratedDb.shelfDao(),
          editionDao = migratedDb.editionDao(),
          copyDao = migratedDb.copyDao(),
          readingJourneyDao = migratedDb.readingJourneyDao(),
          database = migratedDb,
        )
      val detail = repo.observeBookDetail(1L).first()!!
      assertEquals("A Hora da Estrela", detail.work.title)
      assertEquals(2, detail.editions.size)
      assertTrue(detail.editions.first { it.edition.id == 10L }.edition.isPrimary)
      assertNotNull(detail.activeJourney)
      assertEquals(45, detail.activeJourney!!.session.currentPage)
      assertEquals(45f, detail.activeJourney!!.session.progressPercent, 0.5f)
      assertEquals(20L, detail.activeJourney!!.session.copyId)

      // Deleting last edition is blocked, deleting second succeeds
      assertTrue(repo.deleteEdition(1L, 11L))
      assertEquals(false, repo.deleteEdition(1L, 10L))
    } finally {
      migratedDb.close()
      context.deleteDatabase(dbName)
    }
  }

  @Test
  fun migration3To4BackfillsContributorsSeedsGenresAndBuildsFts() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dbName = "migration_v3_v4_test.db"
    context.deleteDatabase(dbName)

    val dbFile = context.getDatabasePath(dbName)
    dbFile.parentFile?.mkdirs()
    val rawV3 = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
    try {
      rawV3.execSQL(
        """
        CREATE TABLE works (
          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          title TEXT NOT NULL,
          author TEXT NOT NULL,
          status TEXT NOT NULL,
          isFavorite INTEGER NOT NULL,
          typographyPresetOverride TEXT,
          createdAtEpochMillis INTEGER NOT NULL,
          updatedAtEpochMillis INTEGER NOT NULL
        )
        """.trimIndent()
      )
      rawV3.execSQL(
        """
        CREATE TABLE editions (
          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          workId INTEGER NOT NULL,
          publisherOrNote TEXT,
          publicationYear INTEGER,
          totalPages INTEGER,
          isbn TEXT,
          coverUri TEXT,
          language TEXT,
          format TEXT,
          translator TEXT,
          isPrimary INTEGER NOT NULL DEFAULT 0,
          createdAtEpochMillis INTEGER NOT NULL DEFAULT 0,
          FOREIGN KEY(workId) REFERENCES works(id) ON UPDATE NO ACTION ON DELETE CASCADE
        )
        """.trimIndent()
      )
      rawV3.execSQL("CREATE INDEX index_editions_workId ON editions (workId)")
      rawV3.execSQL(
        """
        CREATE TABLE book_copies (
          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          editionId INTEGER NOT NULL,
          currentPage INTEGER NOT NULL,
          physicalFormat TEXT,
          personalNote TEXT,
          label TEXT,
          mediaType TEXT NOT NULL DEFAULT 'PHYSICAL',
          locationOrPlatform TEXT,
          acquisitionEpochMillis INTEGER,
          createdAtEpochMillis INTEGER NOT NULL DEFAULT 0,
          FOREIGN KEY(editionId) REFERENCES editions(id) ON UPDATE NO ACTION ON DELETE CASCADE
        )
        """.trimIndent()
      )
      rawV3.execSQL("CREATE INDEX index_book_copies_editionId ON book_copies (editionId)")
      rawV3.execSQL(
        """
        CREATE TABLE shelves (
          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          name TEXT NOT NULL,
          description TEXT,
          type TEXT NOT NULL,
          isFeatured INTEGER NOT NULL,
          createdAtEpochMillis INTEGER NOT NULL
        )
        """.trimIndent()
      )
      rawV3.execSQL(
        """
        CREATE TABLE book_shelf_cross_ref (
          workId INTEGER NOT NULL,
          shelfId INTEGER NOT NULL,
          PRIMARY KEY(workId, shelfId),
          FOREIGN KEY(workId) REFERENCES works(id) ON UPDATE NO ACTION ON DELETE CASCADE,
          FOREIGN KEY(shelfId) REFERENCES shelves(id) ON UPDATE NO ACTION ON DELETE CASCADE
        )
        """.trimIndent()
      )
      rawV3.execSQL("CREATE INDEX index_book_shelf_cross_ref_shelfId ON book_shelf_cross_ref (shelfId)")
      rawV3.execSQL(
        """
        CREATE TABLE diary_entries (
          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          workId INTEGER NOT NULL,
          content TEXT NOT NULL,
          createdAtEpochMillis INTEGER NOT NULL,
          FOREIGN KEY(workId) REFERENCES works(id) ON UPDATE NO ACTION ON DELETE CASCADE
        )
        """.trimIndent()
      )
      rawV3.execSQL("CREATE INDEX index_diary_entries_workId ON diary_entries (workId)")
      rawV3.execSQL(
        """
        CREATE TABLE reading_sessions (
          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          workId INTEGER NOT NULL,
          copyId INTEGER,
          status TEXT NOT NULL,
          rereadNumber INTEGER NOT NULL,
          currentPage INTEGER NOT NULL,
          totalPagesSnapshot INTEGER,
          progressPercent REAL NOT NULL,
          startEpochMillis INTEGER NOT NULL,
          endEpochMillis INTEGER,
          pausedAtEpochMillis INTEGER,
          accumulatedPausedMillis INTEGER NOT NULL,
          notes TEXT,
          FOREIGN KEY(workId) REFERENCES works(id) ON UPDATE NO ACTION ON DELETE CASCADE,
          FOREIGN KEY(copyId) REFERENCES book_copies(id) ON UPDATE NO ACTION ON DELETE SET NULL
        )
        """.trimIndent()
      )
      rawV3.execSQL("CREATE INDEX index_reading_sessions_workId ON reading_sessions (workId)")
      rawV3.execSQL("CREATE INDEX index_reading_sessions_copyId ON reading_sessions (copyId)")
      rawV3.execSQL(
        """
        CREATE TABLE reading_progress_logs (
          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          sessionId INTEGER NOT NULL,
          recordedAtEpochMillis INTEGER NOT NULL,
          pageNumber INTEGER,
          progressPercent REAL NOT NULL,
          deltaPages INTEGER NOT NULL,
          note TEXT,
          FOREIGN KEY(sessionId) REFERENCES reading_sessions(id) ON UPDATE NO ACTION ON DELETE CASCADE
        )
        """.trimIndent()
      )
      rawV3.execSQL("CREATE INDEX index_reading_progress_logs_sessionId ON reading_progress_logs (sessionId)")
      rawV3.execSQL(
        "CREATE INDEX index_reading_progress_logs_recordedAtEpochMillis ON reading_progress_logs (recordedAtEpochMillis)"
      )

      rawV3.execSQL(
        "INSERT INTO works (id, title, author, status, isFavorite, createdAtEpochMillis, updatedAtEpochMillis) VALUES (1, 'Dom Casmurro', 'Machado de Assis, Outro Autor', 'READING', 1, 1000, 2000)"
      )
      rawV3.execSQL(
        "INSERT INTO editions (id, workId, publisherOrNote, publicationYear, totalPages, isbn, coverUri, language, format, translator, isPrimary, createdAtEpochMillis) VALUES (10, 1, 'Penguin', 2020, 280, '978-85-359-1484-9', NULL, 'en', 'PAPERBACK', 'Flora Thomson-DeVeaux', 1, 1000)"
      )
      rawV3.execSQL(
        "INSERT INTO book_copies (id, editionId, currentPage, physicalFormat, personalNote, label, mediaType, locationOrPlatform, acquisitionEpochMillis, createdAtEpochMillis) VALUES (20, 10, 50, 'Brochura', 'Original v3 copy', 'Estante A', 'PHYSICAL', 'Sala', NULL, 1000)"
      )
      rawV3.version = 3
    } finally {
      rawV3.close()
    }

    val migratedDb =
      Room.databaseBuilder(context, DipeLibrisDatabase::class.java, dbName)
        .addMigrations(*DipeLibrisDatabase.MIGRATIONS)
        .allowMainThreadQueries()
        .build()
    try {
      val genres = migratedDb.genreDao().observeAllGenres().first()
      assertEquals(17, genres.size)

      val repo =
        RoomLibraryRepository(
          bookDao = migratedDb.bookDao(),
          shelfDao = migratedDb.shelfDao(),
          editionDao = migratedDb.editionDao(),
          copyDao = migratedDb.copyDao(),
          readingJourneyDao = migratedDb.readingJourneyDao(),
          genreDao = migratedDb.genreDao(),
          contributorDao = migratedDb.contributorDao(),
          database = migratedDb,
        )
      val detail = repo.observeBookDetail(1L).first()!!
      assertEquals("Dom Casmurro", detail.work.title)
      assertEquals("9788535914849", detail.editions.first().edition.isbn13)
      assertEquals("8535914846", detail.editions.first().edition.isbn10)
      assertEquals(1, detail.editions.first().copies.size)
      assertTrue(detail.contributors.any { it.name == "Machado de Assis" })
      assertTrue(detail.contributors.any { it.name == "Outro Autor" })
      assertTrue(detail.editions.first().contributors.any { it.name == "Flora Thomson-DeVeaux" })

      val ftsHits = migratedDb.bookDao().searchWorkIdsFts("Machado*")
      assertTrue(1L in ftsHits)

      val indexNames = mutableSetOf<String>()
      migratedDb.openHelper.writableDatabase
        .query("SELECT name FROM sqlite_master WHERE type = 'index'")
        .use { cursor ->
          while (cursor.moveToNext()) {
            indexNames.add(cursor.getString(0))
          }
        }
      assertTrue("index_works_status" in indexNames)
      assertTrue("index_works_isFavorite" in indexNames)
      assertTrue("index_works_externalWorkKey" in indexNames)
      assertTrue("index_works_createdAtEpochMillis" in indexNames)
      assertTrue("index_works_updatedAtEpochMillis" in indexNames)
      assertTrue("index_editions_workId_isPrimary" in indexNames)
      assertTrue("index_metadata_update_suggestions_workId_status" in indexNames)
      assertTrue("index_reading_sessions_workId_status_rereadNumber" in indexNames)
    } finally {
      migratedDb.close()
      context.deleteDatabase(dbName)
    }
  }

  @Test
  fun migration5To6DropsTypographyOverrideAndPreservesWorksEditionsSessionsAndNotes() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dbName = "migration_v5_v6_test.db"
    context.deleteDatabase(dbName)

    val dbFile = context.getDatabasePath(dbName)
    dbFile.parentFile?.mkdirs()
    val rawV5 = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
    try {
      rawV5.execSQL(
        """
        CREATE TABLE genres (
          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          slug TEXT NOT NULL,
          namePt TEXT NOT NULL,
          nameEn TEXT NOT NULL,
          isCustom INTEGER NOT NULL DEFAULT 0,
          createdAtEpochMillis INTEGER NOT NULL DEFAULT 0
        )
        """.trimIndent()
      )
      rawV5.execSQL("CREATE UNIQUE INDEX index_genres_slug ON genres (slug)")
      rawV5.execSQL(
        "INSERT INTO genres (id, slug, namePt, nameEn, isCustom, createdAtEpochMillis) VALUES (1, 'literature', 'Literatura', 'Literature', 0, 1000)"
      )

      rawV5.execSQL(
        """
        CREATE TABLE works (
          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          title TEXT NOT NULL,
          author TEXT NOT NULL,
          subtitle TEXT,
          originalTitle TEXT,
          primaryGenreId INTEGER,
          activeSynopsis TEXT,
          synopsisLanguage TEXT,
          synopsisSource TEXT,
          isSynopsisCustomized INTEGER NOT NULL DEFAULT 0,
          externalWorkKey TEXT,
          userEditedMask INTEGER NOT NULL DEFAULT 0,
          status TEXT NOT NULL,
          isFavorite INTEGER NOT NULL,
          typographyPresetOverride TEXT,
          createdAtEpochMillis INTEGER NOT NULL,
          updatedAtEpochMillis INTEGER NOT NULL,
          FOREIGN KEY(primaryGenreId) REFERENCES genres(id) ON UPDATE NO ACTION ON DELETE SET NULL
        )
        """.trimIndent()
      )
      rawV5.execSQL("CREATE INDEX index_works_primaryGenreId ON works (primaryGenreId)")
      rawV5.execSQL("CREATE INDEX index_works_status ON works (status)")
      rawV5.execSQL("CREATE INDEX index_works_isFavorite ON works (isFavorite)")
      rawV5.execSQL("CREATE INDEX index_works_externalWorkKey ON works (externalWorkKey)")
      rawV5.execSQL("CREATE INDEX index_works_createdAtEpochMillis ON works (createdAtEpochMillis)")
      rawV5.execSQL("CREATE INDEX index_works_updatedAtEpochMillis ON works (updatedAtEpochMillis)")

      rawV5.execSQL(
        """
        CREATE TABLE editions (
          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          workId INTEGER NOT NULL,
          publisherOrNote TEXT,
          publicationYear INTEGER,
          totalPages INTEGER,
          isbn TEXT,
          isbn10 TEXT,
          isbn13 TEXT,
          coverUri TEXT,
          coverSource TEXT,
          isCoverCustomized INTEGER NOT NULL DEFAULT 0,
          language TEXT,
          format TEXT,
          translator TEXT,
          editionLabel TEXT,
          seriesName TEXT,
          seriesVolume TEXT,
          synopsis TEXT,
          synopsisSource TEXT,
          categoriesJson TEXT,
          externalIdsJson TEXT,
          isPrimary INTEGER NOT NULL DEFAULT 0,
          createdAtEpochMillis INTEGER NOT NULL DEFAULT 0,
          FOREIGN KEY(workId) REFERENCES works(id) ON UPDATE NO ACTION ON DELETE CASCADE
        )
        """.trimIndent()
      )
      rawV5.execSQL("CREATE INDEX index_editions_workId ON editions (workId)")
      rawV5.execSQL("CREATE INDEX index_editions_isbn13 ON editions (isbn13)")
      rawV5.execSQL("CREATE INDEX index_editions_isbn10 ON editions (isbn10)")
      rawV5.execSQL("CREATE INDEX index_editions_workId_isPrimary ON editions (workId, isPrimary)")

      rawV5.execSQL(
        """
        CREATE TABLE book_copies (
          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          editionId INTEGER NOT NULL,
          currentPage INTEGER NOT NULL,
          physicalFormat TEXT,
          personalNote TEXT,
          label TEXT,
          mediaType TEXT NOT NULL DEFAULT 'PHYSICAL',
          locationOrPlatform TEXT,
          acquisitionEpochMillis INTEGER,
          condition TEXT,
          acquisitionOrigin TEXT,
          pricePaidMinorUnits INTEGER,
          currencyCode TEXT,
          customCopyCode TEXT,
          customAttributesJson TEXT,
          createdAtEpochMillis INTEGER NOT NULL DEFAULT 0,
          FOREIGN KEY(editionId) REFERENCES editions(id) ON UPDATE NO ACTION ON DELETE CASCADE
        )
        """.trimIndent()
      )
      rawV5.execSQL("CREATE INDEX index_book_copies_editionId ON book_copies (editionId)")

      rawV5.execSQL(
        """
        CREATE TABLE contributors (
          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          name TEXT NOT NULL,
          normalizedName TEXT NOT NULL,
          externalIdsJson TEXT
        )
        """.trimIndent()
      )
      rawV5.execSQL("CREATE UNIQUE INDEX index_contributors_normalizedName ON contributors (normalizedName)")

      rawV5.execSQL(
        """
        CREATE TABLE contribution_links (
          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          workId INTEGER NOT NULL,
          editionId INTEGER,
          contributorId INTEGER NOT NULL,
          role TEXT NOT NULL,
          displayOrder INTEGER NOT NULL,
          FOREIGN KEY(workId) REFERENCES works(id) ON UPDATE NO ACTION ON DELETE CASCADE,
          FOREIGN KEY(editionId) REFERENCES editions(id) ON UPDATE NO ACTION ON DELETE CASCADE,
          FOREIGN KEY(contributorId) REFERENCES contributors(id) ON UPDATE NO ACTION ON DELETE CASCADE
        )
        """.trimIndent()
      )
      rawV5.execSQL("CREATE INDEX index_contribution_links_workId ON contribution_links (workId)")
      rawV5.execSQL("CREATE INDEX index_contribution_links_editionId ON contribution_links (editionId)")
      rawV5.execSQL("CREATE INDEX index_contribution_links_contributorId ON contribution_links (contributorId)")

      rawV5.execSQL(
        """
        CREATE TABLE search_cache_entries (
          cacheKey TEXT NOT NULL PRIMARY KEY,
          queryNormalized TEXT NOT NULL,
          queryType TEXT NOT NULL,
          payloadJson TEXT NOT NULL,
          sourcesUsed TEXT NOT NULL,
          fetchedAtEpochMillis INTEGER NOT NULL,
          expiresAtEpochMillis INTEGER NOT NULL,
          lastAccessedEpochMillis INTEGER NOT NULL
        )
        """.trimIndent()
      )
      rawV5.execSQL("CREATE INDEX index_search_cache_entries_expiresAtEpochMillis ON search_cache_entries (expiresAtEpochMillis)")

      rawV5.execSQL(
        """
        CREATE TABLE metadata_update_suggestions (
          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          workId INTEGER NOT NULL,
          editionId INTEGER,
          scope TEXT NOT NULL,
          fieldName TEXT NOT NULL,
          currentValue TEXT,
          suggestedValue TEXT NOT NULL,
          sourceName TEXT NOT NULL,
          reason TEXT NOT NULL,
          confidenceScore INTEGER NOT NULL,
          status TEXT NOT NULL,
          createdAtEpochMillis INTEGER NOT NULL,
          FOREIGN KEY(workId) REFERENCES works(id) ON UPDATE NO ACTION ON DELETE CASCADE,
          FOREIGN KEY(editionId) REFERENCES editions(id) ON UPDATE NO ACTION ON DELETE CASCADE
        )
        """.trimIndent()
      )
      rawV5.execSQL("CREATE INDEX index_metadata_update_suggestions_workId ON metadata_update_suggestions (workId)")
      rawV5.execSQL("CREATE INDEX index_metadata_update_suggestions_editionId ON metadata_update_suggestions (editionId)")
      rawV5.execSQL("CREATE INDEX index_metadata_update_suggestions_status ON metadata_update_suggestions (status)")
      rawV5.execSQL("CREATE INDEX index_metadata_update_suggestions_workId_status ON metadata_update_suggestions (workId, status)")

      rawV5.execSQL(
        """
        CREATE VIRTUAL TABLE library_fts USING FTS4(
          title TEXT NOT NULL,
          subtitle TEXT NOT NULL,
          authorsText TEXT NOT NULL,
          translatorsText TEXT NOT NULL,
          publisherText TEXT NOT NULL,
          isbnsText TEXT NOT NULL,
          genreText TEXT NOT NULL,
          notesText TEXT NOT NULL
        )
        """.trimIndent()
      )

      rawV5.execSQL(
        """
        CREATE TABLE shelves (
          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          name TEXT NOT NULL,
          description TEXT,
          type TEXT NOT NULL,
          isFeatured INTEGER NOT NULL,
          createdAtEpochMillis INTEGER NOT NULL
        )
        """.trimIndent()
      )

      rawV5.execSQL(
        """
        CREATE TABLE book_shelf_cross_ref (
          workId INTEGER NOT NULL,
          shelfId INTEGER NOT NULL,
          PRIMARY KEY(workId, shelfId),
          FOREIGN KEY(workId) REFERENCES works(id) ON UPDATE NO ACTION ON DELETE CASCADE,
          FOREIGN KEY(shelfId) REFERENCES shelves(id) ON UPDATE NO ACTION ON DELETE CASCADE
        )
        """.trimIndent()
      )
      rawV5.execSQL("CREATE INDEX index_book_shelf_cross_ref_shelfId ON book_shelf_cross_ref (shelfId)")

      rawV5.execSQL(
        """
        CREATE TABLE diary_entries (
          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          workId INTEGER NOT NULL,
          content TEXT NOT NULL,
          createdAtEpochMillis INTEGER NOT NULL,
          FOREIGN KEY(workId) REFERENCES works(id) ON UPDATE NO ACTION ON DELETE CASCADE
        )
        """.trimIndent()
      )
      rawV5.execSQL("CREATE INDEX index_diary_entries_workId ON diary_entries (workId)")

      rawV5.execSQL(
        """
        CREATE TABLE reading_sessions (
          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          workId INTEGER NOT NULL,
          copyId INTEGER,
          status TEXT NOT NULL,
          rereadNumber INTEGER NOT NULL,
          currentPage INTEGER NOT NULL,
          totalPagesSnapshot INTEGER,
          progressPercent REAL NOT NULL,
          startEpochMillis INTEGER NOT NULL,
          endEpochMillis INTEGER,
          pausedAtEpochMillis INTEGER,
          accumulatedPausedMillis INTEGER NOT NULL,
          notes TEXT,
          FOREIGN KEY(workId) REFERENCES works(id) ON UPDATE NO ACTION ON DELETE CASCADE,
          FOREIGN KEY(copyId) REFERENCES book_copies(id) ON UPDATE NO ACTION ON DELETE SET NULL
        )
        """.trimIndent()
      )
      rawV5.execSQL("CREATE INDEX index_reading_sessions_workId ON reading_sessions (workId)")
      rawV5.execSQL("CREATE INDEX index_reading_sessions_copyId ON reading_sessions (copyId)")
      rawV5.execSQL("CREATE INDEX index_reading_sessions_workId_status_rereadNumber ON reading_sessions (workId, status, rereadNumber)")

      rawV5.execSQL(
        """
        CREATE TABLE reading_progress_logs (
          id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
          sessionId INTEGER NOT NULL,
          recordedAtEpochMillis INTEGER NOT NULL,
          pageNumber INTEGER,
          progressPercent REAL NOT NULL,
          deltaPages INTEGER NOT NULL,
          note TEXT,
          FOREIGN KEY(sessionId) REFERENCES reading_sessions(id) ON UPDATE NO ACTION ON DELETE CASCADE
        )
        """.trimIndent()
      )
      rawV5.execSQL("CREATE INDEX index_reading_progress_logs_sessionId ON reading_progress_logs (sessionId)")
      rawV5.execSQL("CREATE INDEX index_reading_progress_logs_recordedAtEpochMillis ON reading_progress_logs (recordedAtEpochMillis)")

      rawV5.execSQL(
        """
        INSERT INTO works (
          id, title, author, subtitle, primaryGenreId, activeSynopsis, isSynopsisCustomized,
          userEditedMask, status, isFavorite, typographyPresetOverride, createdAtEpochMillis, updatedAtEpochMillis
        ) VALUES (
          7, 'O Cortiço', 'Aluísio Azevedo', 'Edição anotada', 1, 'Sinopse preservada', 1,
          3, 'READING', 1, 'LITERARY_PRESS', 1000, 5000
        )
        """.trimIndent()
      )
      rawV5.execSQL(
        "INSERT INTO editions (id, workId, publisherOrNote, publicationYear, totalPages, isbn13, isPrimary, createdAtEpochMillis) VALUES (70, 7, 'Companhia das Letras', 2016, 260, '9788582850350', 1, 1000)"
      )
      rawV5.execSQL(
        "INSERT INTO book_copies (id, editionId, currentPage, physicalFormat, personalNote, mediaType, createdAtEpochMillis) VALUES (700, 70, 120, 'Capa comum', 'Minha edição favorita', 'PHYSICAL', 1000)"
      )
      rawV5.execSQL(
        "INSERT INTO reading_sessions (id, workId, copyId, status, rereadNumber, currentPage, totalPagesSnapshot, progressPercent, startEpochMillis, accumulatedPausedMillis) VALUES (7000, 7, 700, 'READING', 1, 120, 260, 46.15, 2000, 0)"
      )
      rawV5.execSQL(
        "INSERT INTO diary_entries (id, workId, content, createdAtEpochMillis) VALUES (70000, 7, 'Passagem marcante sobre o cortiço.', 3000)"
      )
      rawV5.execSQL(
        "INSERT INTO library_fts (rowid, title, subtitle, authorsText, translatorsText, publisherText, isbnsText, genreText, notesText) VALUES (7, 'O Cortiço', 'Edição anotada', 'Aluísio Azevedo', '', 'Companhia das Letras', '9788582850350', '', '')"
      )
      rawV5.version = 5
    } finally {
      rawV5.close()
    }

    val migratedDb =
      Room.databaseBuilder(context, DipeLibrisDatabase::class.java, dbName)
        .addMigrations(*DipeLibrisDatabase.MIGRATIONS)
        .allowMainThreadQueries()
        .build()
    try {
      val writable = migratedDb.openHelper.writableDatabase
      assertEquals(11, writable.version)

      val workColumns = mutableSetOf<String>()
      writable.query("PRAGMA table_info(`works`)").use { cursor ->
        val nameIdx = cursor.getColumnIndexOrThrow("name")
        while (cursor.moveToNext()) {
          workColumns.add(cursor.getString(nameIdx))
        }
      }
      assertTrue("typographyPresetOverride must be removed from works", "typographyPresetOverride" !in workColumns)

      val repo =
        RoomLibraryRepository(
          bookDao = migratedDb.bookDao(),
          shelfDao = migratedDb.shelfDao(),
          editionDao = migratedDb.editionDao(),
          copyDao = migratedDb.copyDao(),
          readingJourneyDao = migratedDb.readingJourneyDao(),
          genreDao = migratedDb.genreDao(),
          contributorDao = migratedDb.contributorDao(),
          database = migratedDb,
        )
      val detail = repo.observeBookDetail(7L).first()!!
      assertEquals("O Cortiço", detail.work.title)
      assertEquals("Aluísio Azevedo", detail.work.author)
      assertEquals("Sinopse preservada", detail.work.activeSynopsis)
      assertEquals(ReadingStatus.READING, detail.work.status)
      assertTrue(detail.work.isFavorite)
      assertEquals(1, detail.editions.size)
      assertEquals(120, detail.activeJourney?.session?.currentPage)

      val diaryNotes = RoomDiaryRepository(migratedDb.diaryDao()).observeAllEntries().first()
      assertEquals(1, diaryNotes.size)
      assertEquals("Passagem marcante sobre o cortiço.", diaryNotes.first().content)

      val ftsHits = migratedDb.bookDao().searchWorkIdsFts("Azevedo*")
      assertTrue(7L in ftsHits)
    } finally {
      migratedDb.close()
      context.deleteDatabase(dbName)
    }
  }

  @Test
  fun productionDatabaseBuilderOpensWithoutDestructiveMigration() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val builtDb = DipeLibrisDatabase.build(context)
    try {
      val writable = builtDb.openHelper.writableDatabase
      assertTrue(writable.isOpen)
      assertEquals(11, writable.version)
    } finally {
      builtDb.close()
      context.deleteDatabase(DipeLibrisDatabase.DATABASE_NAME)
    }
  }

  private fun countRows(table: String): Int {
    db.openHelper.writableDatabase.query("SELECT COUNT(*) FROM $table").use { cursor ->
      assertTrue(cursor.moveToFirst())
      return cursor.getInt(0)
    }
  }
}
