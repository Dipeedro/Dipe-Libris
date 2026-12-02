package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.bibliographic.cover.CoverIntelligenceEngine
import com.example.core.bibliographic.domain.CoverRanker
import com.example.core.bibliographic.domain.HybridSearchOrchestrator
import com.example.core.bibliographic.network.BibliographicSourceAdapter
import com.example.core.bibliographic.network.ConnectivityChecker
import com.example.core.bibliographic.network.SourceAdapterResult
import com.example.core.data.local.db.DipeLibrisDatabase
import com.example.core.data.local.media.InternalCoverStorageManager
import com.example.core.data.local.preferences.DataStorePreferencesRepository
import com.example.core.data.repository.RoomLibraryRepository
import com.example.core.di.BibliographicDraftStore
import com.example.core.di.BookReviewMode
import com.example.core.di.ReviewDraftPayload
import com.example.core.model.CandidateContributor
import com.example.core.model.ContributorRole
import com.example.core.model.CoverCandidate
import com.example.core.model.LanguageConfidence
import com.example.core.model.LanguageTier
import com.example.core.model.MetadataSource
import com.example.core.model.ProviderOutcomeState
import com.example.core.model.SearchEditionCandidate
import com.example.core.model.SourceQueryStatus
import com.example.feature.library.BookReviewViewModel
import com.example.feature.library.BookSearchViewModel
import java.io.ByteArrayOutputStream
import java.io.File
import android.os.Looper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SearchAndGalleryDeduplicationIntegrationTest {

  private val testDispatcher = UnconfinedTestDispatcher()
  private lateinit var context: Context
  private lateinit var db: DipeLibrisDatabase
  private lateinit var testCacheDir: File

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
    context = ApplicationProvider.getApplicationContext()
    db =
      Room.inMemoryDatabaseBuilder(context, DipeLibrisDatabase::class.java)
        .addCallback(DipeLibrisDatabase.SEED_CALLBACK)
        .allowMainThreadQueries()
        .build()
    DipeLibrisDatabase.seedDefaultGenres(db.openHelper.writableDatabase)
    testCacheDir = File(context.cacheDir, "search_gallery_int_${System.nanoTime()}").apply { mkdirs() }
  }

  @After
  fun tearDown() {
    db.close()
    testCacheDir.deleteRecursively()
    Dispatchers.resetMain()
  }

  @Test
  fun harryPotterNoisySearch_deduplicatesEditionsAndCoversAcrossSearchAndReviewGalleries() = runBlocking {
    val coverPrimaryClassic = renderCoverArt(Color.rgb(138, 26, 32), Color.rgb(230, 185, 70), diamondCenter = true)
    val coverPrimaryRecompressed = encodeJpeg(coverPrimaryClassic, 16)
    val coverIllustratedUnique = renderCoverArt(Color.rgb(22, 68, 92), Color.rgb(218, 228, 232), diamondCenter = false)

    val imageResponses =
      mapOf(
        "https://covers.openlibrary.org/b/id/1001-L.jpg" to coverPrimaryClassic,
        "https://books.google.com/books/publisher/content/images/frontcovers/GB_HP1?fife=w800" to coverPrimaryRecompressed,
        "https://books.google.com/books/content?id=GB_HP1&printsec=frontcover&img=1&zoom=1" to coverPrimaryRecompressed,
        "https://is1-ssl.mzstatic.com/image/thumb/Pub/HP1/1200x1800bb.jpg" to coverPrimaryClassic,
        "https://is1-ssl.mzstatic.com/image/thumb/Pub/HP1/100x100bb.jpg" to coverPrimaryRecompressed,
        "https://covers.openlibrary.org/b/id/2002-L.jpg" to coverIllustratedUnique,
      )

    val fakeImageClient =
      OkHttpClient.Builder()
        .addInterceptor { chain ->
          val u = chain.request().url.toString()
          val bytes = imageResponses[u]
          if (bytes == null) {
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(404).message("Not Found").body(ByteArray(0).toResponseBody(null)).build()
          } else {
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK").header("Content-Type", "image/jpeg").body(bytes.toResponseBody("image/jpeg".toMediaType())).build()
          }
        }
        .build()

    val coverIntelligence = CoverIntelligenceEngine(cacheDir = testCacheDir, imageClient = fakeImageClient)

    // Source 1: Open Library returns standard Bloomsbury 1997 (ISBN-10 + OL edition cover),
    // PLUS a second distinct pocket edition reusing the exact same work fallback cover_i=1001,
    // PLUS an Illustrated Edition with its own distinct cover 2002.
    val olAdapter =
      object : BibliographicSourceAdapter {
        override val source: MetadataSource = MetadataSource.OPEN_LIBRARY
        override suspend fun searchByIsbn(isbn13: String?, isbn10: String?, rawIsbn: String) =
          SourceAdapterResult(SourceQueryStatus(source, ProviderOutcomeState.EMPTY))

        override suspend fun searchByQuery(query: String) =
          SourceAdapterResult(
            SourceQueryStatus(source, ProviderOutcomeState.SUCCESS, 3),
            listOf(
              SearchEditionCandidate(
                candidateId = "ol_std",
                workTitle = "Harry Potter and the Philosopher’s Stone",
                contributors = listOf(CandidateContributor("Rowling, J. K.", ContributorRole.AUTHOR)),
                publisher = "Bloomsbury",
                publicationYear = 1997,
                totalPages = 223,
                isbn10 = "0747532699",
                language = "en",
                canonicalLanguageTag = "en",
                languageTierRank = LanguageTier.EN.rank,
                languageConfidenceName = LanguageConfidence.CONFIRMED.name,
                externalWorkKey = "OL82563W",
                externalIds = mapOf("openlibrary_edition" to "OL7353617M"),
                coverCandidates = listOf(CoverCandidate("https://covers.openlibrary.org/b/id/1001-L.jpg", MetadataSource.OPEN_LIBRARY, matchesIsbn = true, widthHint = 400, heightHint = 600)),
                sources = listOf(MetadataSource.OPEN_LIBRARY),
              ),
              SearchEditionCandidate(
                candidateId = "ol_illus",
                workTitle = "Harry Potter and the Philosopher's Stone",
                editionLabel = "Illustrated Edition",
                contributors = listOf(CandidateContributor("J. K. Rowling", ContributorRole.AUTHOR)),
                publisher = "Bloomsbury",
                publicationYear = 2015,
                totalPages = 246,
                isbn13 = "9781408845646",
                language = "en",
                canonicalLanguageTag = "en",
                languageTierRank = LanguageTier.EN.rank,
                languageConfidenceName = LanguageConfidence.CONFIRMED.name,
                externalWorkKey = "OL82563W",
                coverCandidates = listOf(CoverCandidate("https://covers.openlibrary.org/b/id/2002-L.jpg", MetadataSource.OPEN_LIBRARY, matchesIsbn = true, widthHint = 400, heightHint = 600)),
                sources = listOf(MetadataSource.OPEN_LIBRARY),
              ),
              SearchEditionCandidate(
                candidateId = "ol_reprint_with_work_fallback",
                workTitle = "Harry Potter and the Philosopher's Stone",
                contributors = listOf(CandidateContributor("J. K. Rowling", ContributorRole.AUTHOR)),
                publisher = "Scholastic",
                publicationYear = 2001,
                totalPages = 309,
                isbn13 = "9780439708180",
                language = "en",
                canonicalLanguageTag = "en",
                languageTierRank = LanguageTier.EN.rank,
                languageConfidenceName = LanguageConfidence.CONFIRMED.name,
                externalWorkKey = "OL82563W",
                // Shares same cover 1001 as work fallback — should be suppressed visually in expanded gallery!
                coverCandidates = listOf(CoverCandidate("https://covers.openlibrary.org/b/id/1001-L.jpg", MetadataSource.OPEN_LIBRARY, isWorkFallback = true, widthHint = 400, heightHint = 600)),
                sources = listOf(MetadataSource.OPEN_LIBRARY),
              ),
            ),
          )
      }

    // Source 2: Google Books returns the SAME Bloomsbury 1997 edition with ISBN-13 + multiple cover size variants
    val gbAdapter =
      object : BibliographicSourceAdapter {
        override val source: MetadataSource = MetadataSource.GOOGLE_BOOKS
        override suspend fun searchByIsbn(isbn13: String?, isbn10: String?, rawIsbn: String) =
          SourceAdapterResult(SourceQueryStatus(source, ProviderOutcomeState.EMPTY))

        override suspend fun searchByQuery(query: String) =
          SourceAdapterResult(
            SourceQueryStatus(source, ProviderOutcomeState.SUCCESS, 1),
            listOf(
              SearchEditionCandidate(
                candidateId = "gb_std",
                workTitle = "Harry Potter and the Philosopher's Stone",
                contributors = listOf(CandidateContributor("J. K. Rowling", ContributorRole.AUTHOR)),
                publisher = "Bloomsbury Publishing Ltd.",
                publicationYear = 1997,
                totalPages = 223,
                isbn13 = "9780747532699",
                language = "en",
                canonicalLanguageTag = "en",
                languageTierRank = LanguageTier.EN.rank,
                languageConfidenceName = LanguageConfidence.CONFIRMED.name,
                externalIds = mapOf("google_books_id" to "GB_HP1"),
                coverCandidates =
                  CoverRanker.buildGoogleBooksCoverCandidates(
                    rawUrl = "http://books.google.com/books/content?id=GB_HP1&printsec=frontcover&img=1&zoom=1",
                    matchesIsbn = true,
                    matchesPublisherYear = true,
                    matchesLanguage = true,
                  ),
                sources = listOf(MetadataSource.GOOGLE_BOOKS),
              )
            ),
          )
      }

    // Source 3: Apple Books returns non-ISBN Bloomsbury 1997 record whose cover size variants belong to the consolidated edition
    val abAdapter =
      object : BibliographicSourceAdapter {
        override val source: MetadataSource = MetadataSource.APPLE_BOOKS
        override suspend fun searchByIsbn(isbn13: String?, isbn10: String?, rawIsbn: String) =
          SourceAdapterResult(SourceQueryStatus(source, ProviderOutcomeState.EMPTY))

        override suspend fun searchByQuery(query: String) =
          SourceAdapterResult(
            SourceQueryStatus(source, ProviderOutcomeState.SUCCESS, 1),
            listOf(
              SearchEditionCandidate(
                candidateId = "ab_bloomsbury_1997",
                workTitle = "Harry Potter and the Philosopher's Stone",
                contributors = listOf(CandidateContributor("J. K. Rowling", ContributorRole.AUTHOR)),
                publisher = "Bloomsbury",
                publicationYear = 1997,
                totalPages = 223,
                language = "en",
                canonicalLanguageTag = "en",
                languageTierRank = LanguageTier.EN.rank,
                languageConfidenceName = LanguageConfidence.CONFIRMED.name,
                coverCandidates =
                  CoverRanker.buildAppleBooksCoverCandidates(
                    artworkUrl100 = "https://is1-ssl.mzstatic.com/image/thumb/Pub/HP1/100x100bb.jpg",
                    matchesIsbn = false,
                    matchesPublisherYear = true,
                    matchesLanguage = true,
                  ),
                sources = listOf(MetadataSource.APPLE_BOOKS),
              )
            ),
          )
      }

    val emptyAdapter = { src: MetadataSource ->
      object : BibliographicSourceAdapter {
        override val source: MetadataSource = src
        override suspend fun searchByIsbn(isbn13: String?, isbn10: String?, rawIsbn: String) =
          SourceAdapterResult(SourceQueryStatus(src, ProviderOutcomeState.EMPTY))
        override suspend fun searchByQuery(query: String) =
          SourceAdapterResult(SourceQueryStatus(src, ProviderOutcomeState.EMPTY))
      }
    }

    val libraryRepo =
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
    val orchestrator =
      HybridSearchOrchestrator(
        openLibraryAdapter = olAdapter,
        googleBooksAdapter = gbAdapter,
        crossrefAdapter = emptyAdapter(MetadataSource.CROSSREF),
        wikidataAdapter = emptyAdapter(MetadataSource.WIKIDATA),
        brasilApiAdapter = emptyAdapter(MetadataSource.BRASIL_API),
        appleBooksAdapter = abAdapter,
        connectivityChecker = object : ConnectivityChecker { override fun isOnline(): Boolean = true },
        searchCacheDao = db.searchCacheDao(),
        editionDao = db.editionDao(),
        bookDao = db.bookDao(),
        libraryRepository = libraryRepo,
      )
    val prefs = DataStorePreferencesRepository(context)
    val draftStore = BibliographicDraftStore()

    val searchVm =
      BookSearchViewModel(
        initialQuery = "Harry Potter and the Philosopher's Stone",
        orchestrator = orchestrator,
        libraryRepository = libraryRepo,
        preferencesRepository = prefs,
        draftStore = draftStore,
        coverIntelligenceEngine = coverIntelligence,
      )

    val searchCollector = launch(testDispatcher) { searchVm.uiState.collect {} }
    try {
      // Wait for progressive search + auto-expanded gallery cover intelligence refinement to settle
      var finalGroupEditions: List<SearchEditionCandidate> = emptyList()
      for (attempt in 0 until 60) {
        shadowOf(Looper.getMainLooper()).idle()
        val state = searchVm.uiState.value
        val group = state.response?.workGroups?.firstOrNull()
        if (!state.isSearching && group != null && group.editions.any { it.bestCover?.visualQualityScore != null }) {
          finalGroupEditions = group.editions
          break
        }
        delay(50L)
      }

      val finalResp = searchVm.uiState.value.response
      assertNotNull(finalResp)
      // Expect 1 WorkGroup ("Harry Potter and the Philosopher's Stone"), with genuinely distinct editions:
      // (1) Bloomsbury 1997 (merged OL+GB), (2) Illustrated 2015, (3) Scholastic 2001 reprint, etc.
      assertEquals(1, finalResp!!.workGroups.size)
      assertTrue(finalGroupEditions.isNotEmpty())
      val mergedStandard = finalGroupEditions.first { it.isbn13 == "9780747532699" }
      assertEquals("0747532699", mergedStandard.isbn10)
      assertTrue(mergedStandard.sources.containsAll(listOf(MetadataSource.OPEN_LIBRARY, MetadataSource.GOOGLE_BOOKS)))

      val finalGroup = finalResp!!.workGroups.single()
      val slots = finalGroup.visibleGallerySlots(includeSecondaryTier = false)
      val visibleGalleryCoverUrls = slots.map { it.representativeCover.imageUrl }
      assertEquals(visibleGalleryCoverUrls.distinct().size, visibleGalleryCoverUrls.size)
      val schEdition = finalGroupEditions.first { it.isbn13 == "9780439708180" }
      val sharedScarletSlot = slots.firstOrNull { mergedStandard.candidateId in it.editionIds }
      assertNotNull("Bloomsbury standard edition must have a gallery cover slot", sharedScarletSlot)
      assertTrue(
        "Scholastic edition sharing same cover artwork should share the consolidated gallery slot without deleting the edition",
        schEdition.candidateId in sharedScarletSlot!!.editionIds,
      )

      // Pass merged standard edition into BookReviewViewModel -> verify gallery collapses all variants & visually identical covers!
      draftStore.setReviewDraft(ReviewDraftPayload(mode = BookReviewMode.IMPORTED, candidate = mergedStandard))
      val reviewVm =
        BookReviewViewModel(
          modeArg = "imported",
          targetWorkIdArg = null,
          prefillArg = null,
          libraryRepository = libraryRepo,
          coverStorageManager = InternalCoverStorageManager(context, fakeImageClient),
          preferencesRepository = prefs,
          draftStore = draftStore,
          coverIntelligenceEngine = coverIntelligence,
        )

      val reviewCollector = launch(testDispatcher) { reviewVm.uiState.collect {} }
      try {
        for (attempt in 0 until 60) {
          shadowOf(Looper.getMainLooper()).idle()
          if (reviewVm.uiState.value.coverCandidates.any { it.visualQualityScore != null }) break
          delay(40L)
        }

        val reviewCovers = reviewVm.uiState.value.coverCandidates
        // OL 1001 + GB fife=w800/zoom=0/zoom=1 variants are ALL visually the exact same scarlet cover -> collapsed to 1 clean gallery tile!
        assertEquals(1, reviewCovers.size)
        assertFalse(reviewCovers.first().imageUrl.isBlank())
        assertTrue(reviewCovers.first().fallbackImageUrls.isNotEmpty())
      } finally {
        reviewCollector.cancel()
        shadowOf(Looper.getMainLooper()).idle()
      }
    } finally {
      searchCollector.cancel()
      shadowOf(Looper.getMainLooper()).idle()
    }
  }

  private fun renderCoverArt(bgColor: Int, accentColor: Int, diamondCenter: Boolean): ByteArray {
    val w = 320
    val h = 480
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(bgColor)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor }
    if (diamondCenter) {
      canvas.drawRect(w * 0.12f, h * 0.08f, w * 0.88f, h * 0.24f, paint)
      val path =
        Path().apply {
          moveTo(w * 0.50f, h * 0.34f)
          lineTo(w * 0.80f, h * 0.56f)
          lineTo(w * 0.50f, h * 0.78f)
          lineTo(w * 0.20f, h * 0.56f)
          close()
        }
      canvas.drawPath(path, paint)
    } else {
      canvas.drawCircle(w * 0.5f, h * 0.35f, w * 0.25f, paint)
      canvas.drawRect(w * 0.15f, h * 0.72f, w * 0.85f, h * 0.90f, paint)
    }
    return try {
      encodeJpeg(bmp, 94)
    } finally {
      bmp.recycle()
    }
  }

  private fun encodeJpeg(bytesSource: ByteArray, quality: Int): ByteArray {
    val bmp = android.graphics.BitmapFactory.decodeByteArray(bytesSource, 0, bytesSource.size)
    return try {
      encodeJpeg(bmp, quality)
    } finally {
      bmp.recycle()
    }
  }

  private fun encodeJpeg(bmp: Bitmap, quality: Int): ByteArray =
    ByteArrayOutputStream().use { out ->
      bmp.compress(Bitmap.CompressFormat.JPEG, quality, out)
      out.toByteArray()
    }
}
