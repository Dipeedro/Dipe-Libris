package com.example.feature.home

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.R
import com.example.core.data.local.db.DipeLibrisDatabase
import com.example.core.data.local.preferences.DataStorePreferencesRepository
import com.example.core.data.local.preferences.PreferencesRepository
import com.example.core.data.local.preferences.UserPreferences
import com.example.core.data.repository.RoomDiaryRepository
import com.example.core.data.repository.RoomLibraryRepository
import com.example.core.data.repository.RoomReadingJourneyRepository
import com.example.core.data.repository.RoomStatisticsRepository
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.WindowWidthClass
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import com.example.core.model.LibraryViewMode
import com.example.core.model.ReadingStatus
import com.example.feature.library.BookDetailScreen
import com.example.feature.library.BookDetailViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h915dp-port-xxhdpi")
class HomeFeaturedSelectionTest {

  @get:Rule val composeTestRule = createComposeRule()

  private class InMemoryPreferencesRepository(
    initial: UserPreferences = UserPreferences()
  ) : PreferencesRepository {
    private val state = MutableStateFlow(initial)
    override val preferences: Flow<UserPreferences> = state

    override suspend fun setLanguage(language: AppLanguage) {
      state.update { it.copy(language = language) }
    }

    override suspend fun setThemeMode(themeMode: AppThemeMode) {
      state.update { it.copy(themeMode = themeMode) }
    }

    override suspend fun setDefaultLibraryViewMode(viewMode: LibraryViewMode) {
      state.update { it.copy(defaultLibraryViewMode = viewMode) }
    }

    override suspend fun setReduceMotion(reduceMotion: Boolean) {
      state.update { it.copy(reduceMotion = reduceMotion) }
    }

    override suspend fun setReaderIdentity(name: String, bio: String) {
      state.update { it.copy(readerName = name, readerBio = bio) }
    }

    override suspend fun setFeaturedBookId(workId: Long?) {
      state.update { it.copy(featuredBookId = workId) }
    }
  }

  private fun createInMemoryDb(): DipeLibrisDatabase =
    Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(),
        DipeLibrisDatabase::class.java,
      )
      .allowMainThreadQueries()
      .build()

  @Test
  fun automaticModePicksMostRecentlyUpdatedReadingBookAndShowsEmptyWhenNone() {
    val db = createInMemoryDb()
    try {
      val libraryRepo =
        RoomLibraryRepository(
          bookDao = db.bookDao(),
          shelfDao = db.shelfDao(),
          editionDao = db.editionDao(),
          copyDao = db.copyDao(),
          readingJourneyDao = db.readingJourneyDao(),
          database = db,
        )
      val statsRepo = RoomStatisticsRepository(db.bookDao(), db.diaryDao())
      val prefsRepo = InMemoryPreferencesRepository()

      // 1) Empty / non-reading books only -> automatic featured book is null
      val wantId = runBlocking {
        libraryRepo.addBook(
          title = "Quincas Borba",
          author = "Machado de Assis",
          totalPages = 280,
          publicationYear = 2020,
          editionNote = null,
          status = ReadingStatus.UNREAD,
        )
      }
      val finishedId = runBlocking {
        libraryRepo.addBook(
          title = "Helena",
          author = "Machado de Assis",
          totalPages = 220,
          publicationYear = 2019,
          editionNote = null,
          status = ReadingStatus.FINISHED,
        )
      }

      val homeVm =
        HomeViewModel(
          libraryRepository = libraryRepo,
          statisticsRepository = statsRepo,
          preferencesRepository = prefsRepo,
        )

      composeTestRule.setContent {
        val state by homeVm.uiState.collectAsState()
        HomeScreen(
          uiState = state,
          widthClass = WindowWidthClass.COMPACT,
          onOpenBook = {},
        )
      }

      composeTestRule.waitUntil(3_000) {
        !homeVm.uiState.value.isLoading &&
          composeTestRule
            .onAllNodes(androidx.compose.ui.test.hasTestTag("home_empty_stage"))
            .fetchSemanticsNodes()
            .isNotEmpty()
      }
      assertNull(homeVm.uiState.value.featuredBook)
      assertFalse(homeVm.uiState.value.isManualFeatured)
      composeTestRule.onNodeWithTag("home_empty_stage").assertIsDisplayed()

      // 2) Add two READING books and update the older one so it becomes the most recently updated
      val readingFirstId = runBlocking {
        libraryRepo.addBook(
          title = "Dom Casmurro",
          author = "Machado de Assis",
          totalPages = 300,
          publicationYear = 2021,
          editionNote = null,
          status = ReadingStatus.READING,
        )
      }
      Thread.sleep(5L)
      val readingSecondId = runBlocking {
        libraryRepo.addBook(
          title = "Esaú e Jacó",
          author = "Machado de Assis",
          totalPages = 260,
          publicationYear = 2022,
          editionNote = null,
          status = ReadingStatus.READING,
        )
      }

      composeTestRule.waitUntil(3_000) {
        homeVm.uiState.value.featuredBook?.id == readingSecondId
      }
      assertEquals(readingSecondId, homeVm.uiState.value.featuredBook?.id)
      assertFalse(homeVm.uiState.value.isManualFeatured)

      // Update metadata of Dom Casmurro so its updatedAtEpochMillis becomes newer than Esaú e Jacó
      Thread.sleep(5L)
      runBlocking {
        libraryRepo.updateWorkMetadata(readingFirstId, "Dom Casmurro", "Machado de Assis")
      }
      composeTestRule.waitUntil(3_000) {
        homeVm.uiState.value.featuredBook?.id == readingFirstId
      }
      assertEquals(readingFirstId, homeVm.uiState.value.featuredBook?.id)
      // "Also reading" / second book plate must never appear
      composeTestRule.onNodeWithTag("home_reading_book_$readingFirstId").assertIsDisplayed()
      composeTestRule.onNodeWithTag("home_reading_book_$readingSecondId").assertDoesNotExist()
      assertTrue(wantId > 0 && finishedId > 0)
    } finally {
      db.close()
    }
  }

  @Test
  fun manualHighlightWorksForAnyStatusReplacesPreviousReturnsToAutoAndIsIndependentOfFavorite() {
    val db = createInMemoryDb()
    try {
      val libraryRepo =
        RoomLibraryRepository(
          bookDao = db.bookDao(),
          shelfDao = db.shelfDao(),
          editionDao = db.editionDao(),
          copyDao = db.copyDao(),
          readingJourneyDao = db.readingJourneyDao(),
          database = db,
        )
      val diaryRepo = RoomDiaryRepository(db.diaryDao())
      val journeyRepo =
        RoomReadingJourneyRepository(
          bookDao = db.bookDao(),
          editionDao = db.editionDao(),
          copyDao = db.copyDao(),
          journeyDao = db.readingJourneyDao(),
          database = db,
        )
      val statsRepo = RoomStatisticsRepository(db.bookDao(), db.diaryDao())
      val prefsRepo = InMemoryPreferencesRepository()

      val readingId = runBlocking {
        libraryRepo.addBook(
          title = "Livro Em Leitura",
          author = "Autor Um",
          totalPages = 200,
          publicationYear = 2020,
          editionNote = null,
          status = ReadingStatus.READING,
        )
      }
      val wantId = runBlocking {
        libraryRepo.addBook(
          title = "Livro Na Estante",
          author = "Autor Dois",
          totalPages = 350,
          publicationYear = 2021,
          editionNote = null,
          status = ReadingStatus.UNREAD,
        )
      }
      val finishedId = runBlocking {
        libraryRepo.addBook(
          title = "Livro Concluído",
          author = "Autor Três",
          totalPages = 180,
          publicationYear = 2018,
          editionNote = null,
          status = ReadingStatus.FINISHED,
        )
      }
      // Favorite status on finished book is NOT affected by highlighting another book
      runBlocking { libraryRepo.toggleFavorite(finishedId, currentFavorite = false) }

      val homeVm =
        HomeViewModel(
          libraryRepository = libraryRepo,
          statisticsRepository = statsRepo,
          readingJourneyRepository = journeyRepo,
          preferencesRepository = prefsRepo,
        )

      composeTestRule.setContent {
        val state by homeVm.uiState.collectAsState()
        HomeScreen(
          uiState = state,
          widthClass = WindowWidthClass.COMPACT,
          onOpenBook = {},
        )
      }

      // Initially automatic mode features readingId
      composeTestRule.waitUntil(3_000) {
        homeVm.uiState.value.featuredBook?.id == readingId
      }

      // Manual highlight a UNREAD book (any status)
      runBlocking { prefsRepo.setFeaturedBookId(wantId) }
      composeTestRule.waitUntil(3_000) {
        homeVm.uiState.value.featuredBook?.id == wantId && homeVm.uiState.value.isManualFeatured
      }
      composeTestRule.onNodeWithTag("home_reading_book_$wantId").assertIsDisplayed()
      composeTestRule.onNodeWithTag("home_reading_book_$readingId").assertDoesNotExist()
      // Reading status & favorites stay untouched
      runBlocking {
        assertEquals(ReadingStatus.UNREAD, libraryRepo.observeBook(wantId).first()?.work?.status)
        assertFalse(libraryRepo.observeBook(wantId).first()!!.isFavorite)
        assertTrue(libraryRepo.observeBook(finishedId).first()!!.isFavorite)
      }

      // Highlighting another book (FINISHED) replaces previous manual highlight (only one at a time)
      runBlocking { prefsRepo.setFeaturedBookId(finishedId) }
      composeTestRule.waitUntil(3_000) {
        homeVm.uiState.value.featuredBook?.id == finishedId
      }
      composeTestRule.onNodeWithTag("home_reading_book_$finishedId").assertIsDisplayed()
      composeTestRule.onNodeWithTag("home_reading_book_$wantId").assertDoesNotExist()
      assertEquals(finishedId, runBlocking { prefsRepo.preferences.first().featuredBookId })

      // Return to automatic mode -> readingId becomes featured again, favorites untouched
      runBlocking { prefsRepo.setFeaturedBookId(null) }
      composeTestRule.waitUntil(3_000) {
        homeVm.uiState.value.featuredBook?.id == readingId && !homeVm.uiState.value.isManualFeatured
      }
      assertNull(runBlocking { prefsRepo.preferences.first().featuredBookId })
      assertTrue(runBlocking { libraryRepo.observeBook(finishedId).first()!!.isFavorite })

      // Deleting a featured book cleans up featuredBookId safely
      val detailVmForWant =
        BookDetailViewModel(
          workId = wantId,
          libraryRepository = libraryRepo,
          diaryRepository = diaryRepo,
          preferencesRepository = prefsRepo,
        )
      detailVmForWant.setFeaturedOnHome(true)
      composeTestRule.waitUntil(3_000) {
        runBlocking { prefsRepo.preferences.first().featuredBookId == wantId }
      }
      val deletedCallback = java.util.concurrent.atomic.AtomicBoolean(false)
      detailVmForWant.deleteBook { deletedCallback.set(true) }
      composeTestRule.waitUntil(5_000) {
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        deletedCallback.get()
      }
      assertNull(runBlocking { prefsRepo.preferences.first().featuredBookId })
      composeTestRule.waitUntil(3_000) {
        homeVm.uiState.value.featuredBook?.id == readingId && !homeVm.uiState.value.isManualFeatured
      }
    } finally {
      db.close()
    }
  }

  @Test
  fun bookDetailToggleHighlightsOnHomeAndAllowsReturningToAutomaticMode() {
    val context: Context = ApplicationProvider.getApplicationContext()
    val ptContext = LocaleManager.createLocalizedContext(context, AppLanguage.PORTUGUESE_BR)
    val db = createInMemoryDb()
    try {
      val libraryRepo =
        RoomLibraryRepository(
          bookDao = db.bookDao(),
          shelfDao = db.shelfDao(),
          editionDao = db.editionDao(),
          copyDao = db.copyDao(),
          readingJourneyDao = db.readingJourneyDao(),
          database = db,
        )
      val diaryRepo = RoomDiaryRepository(db.diaryDao())
      val prefsRepo = InMemoryPreferencesRepository()
      val workId = runBlocking {
        libraryRepo.addBook(
          title = "Vidas Secas",
          author = "Graciliano Ramos",
          totalPages = 176,
          publicationYear = 2021,
          editionNote = null,
          status = ReadingStatus.FINISHED,
        )
      }
      val detailVm =
        BookDetailViewModel(
          workId = workId,
          libraryRepository = libraryRepo,
          diaryRepository = diaryRepo,
          preferencesRepository = prefsRepo,
        )

      composeTestRule.setContent {
        val state by detailVm.uiState.collectAsState()
        CompositionLocalProvider(
          LocalContext provides ptContext,
          LocalConfiguration provides ptContext.resources.configuration,
          LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
        ) {
          DipeLibrisTheme {
            BookDetailScreen(
              uiState = state,
              widthClass = WindowWidthClass.COMPACT,
              onToggleFavorite = detailVm::toggleFavorite,
              onUpdateStatus = detailVm::updateStatus,
              onOpenDiary = {},
              onConfirmDelete = {},
              onNavigateBack = {},
              onToggleFeaturedOnHome = detailVm::setFeaturedOnHome,
            )
          }
        }
      }

      val featureLabel = ptContext.getString(R.string.book_detail_feature_on_home)
      val removeLabel = ptContext.getString(R.string.book_detail_remove_home_feature)
      val hintLabel = ptContext.getString(R.string.book_detail_featured_on_home_hint)

      assertEquals("Destacar na página inicial", featureLabel)

      // Centralized administrative actions live in the top "Editar" bottom sheet.
      composeTestRule.waitUntil(5_000) {
        composeTestRule
          .onAllNodes(androidx.compose.ui.test.hasTestTag("book_detail_edit_button"))
          .fetchSemanticsNodes()
          .isNotEmpty()
      }
      composeTestRule.onNodeWithTag("book_detail_edit_button").performClick()
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("book_detail_edit_sheet").assertIsDisplayed()
      composeTestRule.onNodeWithTag("book_detail_feature_home_button").performScrollTo()
      composeTestRule.onNodeWithText(featureLabel).assertIsDisplayed()
      composeTestRule.onNodeWithTag("book_detail_feature_home_hint").assertDoesNotExist()

      // Tap to highlight
      composeTestRule.onNodeWithTag("book_detail_feature_home_button").performClick()
      composeTestRule.waitUntil(3_000) {
        runBlocking { prefsRepo.preferences.first().featuredBookId == workId }
      }
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithText(removeLabel).assertIsDisplayed()
      composeTestRule.onNodeWithText(hintLabel).assertIsDisplayed()

      // Tap again to remove highlight & return to automatic
      composeTestRule.onNodeWithTag("book_detail_feature_home_button").performClick()
      composeTestRule.waitUntil(3_000) {
        runBlocking { prefsRepo.preferences.first().featuredBookId == null }
      }
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithText(featureLabel).assertIsDisplayed()
      composeTestRule.onNodeWithTag("book_detail_feature_home_hint").assertDoesNotExist()
    } finally {
      db.close()
    }
  }

  @Test
  fun manualHighlightPersistsInDataStoreAcrossViewModelRecreations() = runBlocking {
    val context: Context = ApplicationProvider.getApplicationContext()
    val db = createInMemoryDb()
    try {
      val libraryRepo =
        RoomLibraryRepository(
          bookDao = db.bookDao(),
          shelfDao = db.shelfDao(),
          editionDao = db.editionDao(),
          copyDao = db.copyDao(),
          readingJourneyDao = db.readingJourneyDao(),
          database = db,
        )
      val statsRepo = RoomStatisticsRepository(db.bookDao(), db.diaryDao())

      val pausedId =
        libraryRepo.addBook(
          title = "Capitães da Areia",
          author = "Jorge Amado",
          totalPages = 280,
          publicationYear = 2009,
          editionNote = null,
          status = ReadingStatus.PAUSED,
        )
      val readingId =
        libraryRepo.addBook(
          title = "Macunaíma",
          author = "Mário de Andrade",
          totalPages = 210,
          publicationYear = 2019,
          editionNote = null,
          status = ReadingStatus.READING,
        )

      val prefsRepoFirstSession = DataStorePreferencesRepository(context)
      prefsRepoFirstSession.setFeaturedBookId(pausedId)
      assertEquals(pausedId, prefsRepoFirstSession.preferences.first().featuredBookId)

      // Recreate DataStorePreferencesRepository & HomeViewModel to simulate app restart
      val prefsRepoSecondSession = DataStorePreferencesRepository(context)
      val restartedHomeVm =
        HomeViewModel(
          libraryRepository = libraryRepo,
          statisticsRepository = statsRepo,
          preferencesRepository = prefsRepoSecondSession,
        )

      val loadedState =
        restartedHomeVm.uiState.first { !it.isLoading && it.featuredBook != null }
      assertEquals(pausedId, loadedState.featuredBook?.id)
      assertTrue(loadedState.isManualFeatured)

      // Reset cleanly to automatic and confirm persisted cleanup
      prefsRepoSecondSession.setFeaturedBookId(null)
      val autoState =
        restartedHomeVm.uiState.first { !it.isLoading && !it.isManualFeatured }
      assertEquals(readingId, autoState.featuredBook?.id)
      assertNull(prefsRepoSecondSession.preferences.first().featuredBookId)
    } finally {
      db.close()
    }
  }
}
