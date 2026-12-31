package com.example.feature.author

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.bibliographic.network.ContributorEnrichmentSource
import com.example.core.bibliographic.network.OpenLibraryAuthorData
import com.example.core.bibliographic.network.WikidataAuthorData
import com.example.core.data.local.db.ContributorEntity
import com.example.core.data.local.db.DipeLibrisDatabase
import com.example.core.data.repository.ContributorEnrichmentRepository
import com.example.core.data.repository.RoomLibraryRepository
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import com.example.core.model.BookReviewSubmission
import com.example.core.model.CandidateContributor
import com.example.core.model.ContributorGrammaticalGender
import com.example.core.model.ContributorRole
import com.example.core.model.WorkContributor
import com.example.feature.library.BookDetailAuthorBlockSection
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Quickfix: pulling a book also pulls contributor information in the
 * background (identity only by the identifier that arrived with the book),
 * the Book Detail block shows only photo, name and occupation with no
 * photo credit, and an author is only clickable once a biography exists.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h915dp-port-xxhdpi")
class AuthorAutoEnrichmentQuickfixTest {

  @get:Rule val composeTestRule = createComposeRule()

  private lateinit var db: DipeLibrisDatabase
  private lateinit var backgroundScope: CoroutineScope

  private class FakeSource(
    var fail: Boolean = false,
  ) : ContributorEnrichmentSource {
    val openLibraryCalls = AtomicInteger(0)

    override suspend fun fetchOpenLibraryAuthor(olid: String): OpenLibraryAuthorData? {
      openLibraryCalls.incrementAndGet()
      if (fail) error("network down")
      return OpenLibraryAuthorData(
        olid = olid,
        name = "J. K. Rowling",
        biography = "British author of Harry Potter.",
        photoIds = listOf(5543033L),
      )
    }

    override suspend fun fetchWikidataAuthor(qid: String): WikidataAuthorData? = null
  }

  @Before
  fun setUp() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    db =
      Room.inMemoryDatabaseBuilder(context, DipeLibrisDatabase::class.java)
        .addCallback(DipeLibrisDatabase.SEED_CALLBACK)
        .allowMainThreadQueries()
        .build()
    DipeLibrisDatabase.seedDefaultGenres(db.openHelper.writableDatabase)
    backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  }

  @After
  fun tearDown() {
    backgroundScope.cancel()
    db.close()
  }

  private fun libraryRepository(source: FakeSource) =
    RoomLibraryRepository(
      bookDao = db.bookDao(),
      shelfDao = db.shelfDao(),
      editionDao = db.editionDao(),
      copyDao = db.copyDao(),
      database = db,
      contributorDao = db.contributorDao(),
      contributorEnrichmentRepository =
        ContributorEnrichmentRepository(
          contributorDao = db.contributorDao(),
          source = source,
        ),
      backgroundScope = backgroundScope,
    )

  private fun submission(contributor: CandidateContributor) =
    BookReviewSubmission(
      title = "Harry Potter e a Pedra Filosofal",
      contributors = listOf(contributor),
      activeSynopsis = "Sinopse puxada da fonte.",
    )

  private suspend fun awaitContributor(workId: Long): ContributorEntity {
    val link = db.contributorDao().getContributorsForWork(workId).single()
    return db.contributorDao().getContributorById(link.contributorId)!!
  }

  @Test
  fun savingBookWithAuthorIdEnrichesInBackground() = runBlocking {
    val source = FakeSource()
    val workId =
      libraryRepository(source)
        .saveBookFromReview(
          submission(
            CandidateContributor(
              name = "J. K. Rowling",
              role = ContributorRole.AUTHOR,
              externalIds =
                mapOf(CandidateContributor.KEY_OPENLIBRARY_AUTHOR to "OL23919A"),
            )
          )
        )
    val enriched =
      withTimeout(10_000) {
        var row = awaitContributor(workId)
        while (row.biography.isNullOrBlank()) {
          delay(25)
          row = awaitContributor(workId)
        }
        row
      }
    assertEquals("British author of Harry Potter.", enriched.biography)
    assertEquals(1, source.openLibraryCalls.get())
  }

  @Test
  fun savingBookWithoutAuthorIdNeverConfirmsByName() = runBlocking {
    val source = FakeSource()
    val workId =
      libraryRepository(source)
        .saveBookFromReview(
          submission(CandidateContributor(name = "J. K. Rowling"))
        )
    // Give the background attempt its chance; it must not query by name.
    delay(300)
    val row = awaitContributor(workId)
    assertEquals(ContributorEntity.IDENTITY_UNRESOLVED, row.identityResolutionState)
    assertNull(row.biography)
    assertEquals(0, source.openLibraryCalls.get())
  }

  @Test
  fun enrichmentFailureNeverBlocksSaving() = runBlocking {
    val source = FakeSource(fail = true)
    val workId =
      libraryRepository(source)
        .saveBookFromReview(
          submission(
            CandidateContributor(
              name = "J. K. Rowling",
              externalIds =
                mapOf(CandidateContributor.KEY_OPENLIBRARY_AUTHOR to "OL23919A"),
            )
          )
        )
    assertTrue(workId > 0)
    delay(300)
    // Book and contributor link survive the failed background enrichment.
    val row = awaitContributor(workId)
    assertEquals("J. K. Rowling", row.name)
  }

  @Test
  fun bookDetailBlockShowsNameAndOccupationWithoutCreditAndClicksOnlyWithBiography() {
    val base = ApplicationProvider.getApplicationContext<Context>()
    val ctx = LocaleManager.createLocalizedContext(base, AppLanguage.PORTUGUESE_BR)
    var openedAuthor: Long? = null
    val contributors =
      listOf(
        WorkContributor(
          contributorId = 7L,
          name = "J. K. Rowling",
          role = ContributorRole.AUTHOR,
          identityResolutionState = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
          occupations = listOf("produtor de cinema", "escritor"),
          grammaticalGender = ContributorGrammaticalGender.FEMININE,
          biography = "British author of Harry Potter.",
          photoReference = "openlibrary:5543033",
          photoSource = "openlibrary;license=not-provided-by-api;attribution=Open Library",
        ),
        WorkContributor(
          contributorId = 9L,
          name = "Lia Wyler",
          role = ContributorRole.TRANSLATOR,
          displayOrder = 1,
          identityResolutionState = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
          occupations = listOf("linguista", "tradutor"),
          grammaticalGender = ContributorGrammaticalGender.FEMININE,
        ),
      )
    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides ctx,
        LocalConfiguration provides ctx.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.SEPIA) {
          BookDetailAuthorBlockSection(
            contributors = contributors,
            onOpenAuthor = { openedAuthor = it },
          )
        }
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("J. K. Rowling").assertIsDisplayed()
    composeTestRule.onNodeWithText("escritora · produtora de cinema").assertIsDisplayed()
    composeTestRule.onNodeWithText("Lia Wyler").assertIsDisplayed()
    composeTestRule.onNodeWithText("tradutora · linguista").assertIsDisplayed()
    // No photo credit (and no reserved credit space) on the book page.
    composeTestRule
      .onAllNodesWithTag("book_detail_author_block_7_photo_credit", useUnmergedTree = true)
      .fetchSemanticsNodes()
      .also { assertTrue(it.isEmpty()) }
    // Biography releases the click; without one there is no button at all.
    composeTestRule.onNodeWithTag("book_detail_author_block_7").assertHasClickAction()
    composeTestRule.onNodeWithTag("book_detail_contributor_block_9").assertHasNoClickAction()
    composeTestRule.onNodeWithTag("book_detail_author_block_7").performClick()
    composeTestRule.waitForIdle()
    assertEquals(7L, openedAuthor)
  }
}
