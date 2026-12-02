package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Looper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.bibliographic.cover.CoverImageProcessor
import com.example.core.bibliographic.cover.CoverIntelligenceEngine
import com.example.core.bibliographic.domain.CoverRanker
import com.example.core.bibliographic.domain.HybridSearchOrchestrator
import com.example.core.bibliographic.domain.WorkGroupingEngine
import com.example.core.bibliographic.network.AdapterSearchRequest
import com.example.core.bibliographic.network.BibliographicHttpClients
import com.example.core.bibliographic.network.BibliographicSourceAdapter
import com.example.core.bibliographic.network.ConnectivityChecker
import com.example.core.bibliographic.network.SourceAdapterResult
import com.example.core.data.local.db.DipeLibrisDatabase
import com.example.core.data.local.db.SearchCacheEntity
import com.example.core.data.local.preferences.PreferencesRepository
import com.example.core.data.local.preferences.UserPreferences
import com.example.core.data.repository.RoomLibraryRepository
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.WindowWidthClass
import com.example.core.di.BibliographicDraftStore
import com.example.core.localization.LocalAppLanguage
import com.example.core.model.AppLanguage
import com.example.core.model.CandidateContributor
import com.example.core.model.ContributorRole
import com.example.core.model.CoverCandidate
import com.example.core.model.GalleryCoverClusterConfidence
import com.example.core.model.HybridSearchResponse
import com.example.core.model.LanguageConfidence
import com.example.core.model.LanguageTier
import com.example.core.model.MetadataSource
import com.example.core.model.ProviderOutcomeState
import com.example.core.model.SearchEditionCandidate
import com.example.core.model.SearchWorkGroup
import com.example.core.model.SourceQueryStatus
import com.example.feature.library.BookSearchScreen
import com.example.feature.library.BookSearchUiState
import com.example.feature.library.BookSearchViewModel
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.Executors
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Stage12StructuralGalleryAndGroupingTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val testDispatcher = UnconfinedTestDispatcher()
  private lateinit var context: Context
  private lateinit var db: DipeLibrisDatabase
  private lateinit var testCacheDir: File

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    db =
      Room.inMemoryDatabaseBuilder(context, DipeLibrisDatabase::class.java)
        .addCallback(DipeLibrisDatabase.SEED_CALLBACK)
        .allowMainThreadQueries()
        .build()
    DipeLibrisDatabase.seedDefaultGenres(db.openHelper.writableDatabase)
    testCacheDir = File(context.cacheDir, "stage12_test_${System.nanoTime()}").apply { mkdirs() }
  }

  @After
  fun tearDown() {
    db.close()
    testCacheDir.deleteRecursively()
  }

  // --- Scenario A–D: Level 1 & Level 2 Structural Gallery Clustering + Zero Loss ---

  @Test
  fun scenarioA_level1SameAssetDifferentQueryParams_consolidatesSlotPreservingAllEditions() {
    val ed1 =
      edition(
        id = "ed_gb_zoom0",
        isbn13 = "9780747532699",
        publisher = "Bloomsbury",
        year = 1997,
        covers = CoverRanker.buildGoogleBooksCoverCandidates(
          rawUrls = listOf("http://books.google.com/books/content?id=HP_ASSET_1&printsec=frontcover&img=1&zoom=0&edge=curl"),
          matchesIsbn = true,
          matchesPublisherYear = true,
          matchesLanguage = true,
        ),
        source = MetadataSource.GOOGLE_BOOKS,
      )
    val ed2 =
      edition(
        id = "ed_gb_fife",
        isbn13 = "9780747532705",
        publisher = "Bloomsbury Paperback",
        year = 1998,
        covers = CoverRanker.buildGoogleBooksCoverCandidates(
          rawUrls = listOf("https://books.google.com/books/publisher/content/images/frontcovers/HP_ASSET_1?fife=w800"),
          matchesIsbn = true,
          matchesPublisherYear = true,
          matchesLanguage = true,
        ),
        source = MetadataSource.GOOGLE_BOOKS,
      )

    val presentation = CoverRanker.buildLevel1GalleryPresentation(listOf(ed1, ed2))
    assertEquals(1, presentation.slots.size)
    assertEquals(setOf("ed_gb_zoom0", "ed_gb_fife"), presentation.slots.single().editionIds.toSet())
    assertTrue(presentation.coverlessEditionIds.isEmpty())
    assertFalse(ed1.suppressDuplicateGalleryCover)
    assertFalse(ed2.suppressDuplicateGalleryCover)
  }

  @Test
  fun scenarioB_level2PerceptualMatchAcrossIsbnExemptionsAndFormats_clustersWithoutExemptionBypass() = runBlocking {
    val master = renderDistinctArt(600, 900, Color.rgb(142, 24, 34), Color.rgb(228, 188, 72), diamond = true)
    val resizedPng = Bitmap.createScaledBitmap(master, 160, 240, true)
    val recompressedThumb = Bitmap.createScaledBitmap(master, 200, 300, true)
    val bytesJpegHq = encodeBitmap(master, Bitmap.CompressFormat.JPEG, 94)
    val bytesPngResized = encodeBitmap(resizedPng, Bitmap.CompressFormat.PNG, 100)
    val bytesJpegLowQ = encodeBitmap(recompressedThumb, Bitmap.CompressFormat.JPEG, 20)
    master.recycle()
    resizedPng.recycle()
    recompressedThumb.recycle()

    val client =
      buildClient(
        mapOf(
          "https://cdn.test/hp_ol.jpg" to ("image/jpeg" to bytesJpegHq),
          "https://cdn.test/hp_ab.png" to ("image/png" to bytesPngResized),
          "https://cdn.test/hp_gb.jpg" to ("image/jpeg" to bytesJpegLowQ),
        )
      )
    val engine = CoverIntelligenceEngine(cacheDir = testCacheDir, imageClient = client)

    // Crucial Stage 1.2 invariant: matchesIsbn=true & isWorkFallback=false must NOT prevent visual consolidation
    val ed1 =
      edition(
        id = "ed_ol",
        isbn13 = "9780747532699",
        publisher = "Bloomsbury",
        covers = listOf(CoverCandidate("https://cdn.test/hp_ol.jpg", MetadataSource.OPEN_LIBRARY, matchesIsbn = true, isWorkFallback = false)),
      )
    val ed2 =
      edition(
        id = "ed_ab",
        isbn13 = "9780747532705",
        publisher = "Bloomsbury Digital",
        covers = listOf(CoverCandidate("https://cdn.test/hp_ab.png", MetadataSource.APPLE_BOOKS, matchesIsbn = true, isWorkFallback = false)),
      )
    val ed3 =
      edition(
        id = "ed_gb",
        isbn13 = "9780439708180",
        publisher = "Scholastic",
        covers = listOf(CoverCandidate("https://cdn.test/hp_gb.jpg", MetadataSource.GOOGLE_BOOKS, matchesIsbn = true, isWorkFallback = false)),
      )

    val group = SearchWorkGroup(groupId = "g_hp", canonicalTitle = "Harry Potter", editions = listOf(ed1, ed2, ed3))
    val refined = engine.refineWorkGroupGalleryCovers(group)

    assertEquals("All 3 editions must remain preserved", 3, refined.editions.size)
    val slots = refined.visibleGallerySlots(false)
    assertEquals("Perceptually identical covers across ISBN-matched editions must yield 1 slot", 1, slots.size)
    assertEquals(setOf("ed_ol", "ed_ab", "ed_gb"), slots.single().editionIds.toSet())
    assertTrue(slots.single().isLevel2Refined)
    assertEquals(GalleryCoverClusterConfidence.PERCEPTUAL_HIGH, slots.single().clusterConfidence)
    assertEquals("https://cdn.test/hp_ol.jpg", slots.single().representativeCover.imageUrl)
    assertTrue(slots.single().representativeCover.fallbackImageUrls.containsAll(listOf("https://cdn.test/hp_ab.png", "https://cdn.test/hp_gb.jpg")))
  }

  @Test
  fun scenarioC_mixedValidAnd404OrPlaceholderEditions_neverShowTypographicTilesInRealCoverGallery() = runBlocking {
    val validArt = renderDistinctArt(300, 450, Color.rgb(24, 72, 108), Color.rgb(230, 210, 140), diamond = false)
    val validBytes = encodeBitmap(validArt, Bitmap.CompressFormat.JPEG, 92)
    validArt.recycle()

    val blankPlaceholder = Bitmap.createBitmap(260, 390, Bitmap.Config.ARGB_8888).apply {
      eraseColor(Color.rgb(245, 245, 245))
    }
    val blankBytes = encodeBitmap(blankPlaceholder, Bitmap.CompressFormat.PNG, 100)
    blankPlaceholder.recycle()

    val client =
      buildClient(
        mapOf(
          "https://cdn.test/real_cover.jpg" to ("image/jpeg" to validBytes),
          "https://cdn.test/google_blank.png" to ("image/png" to blankBytes),
        )
      )
    val engine = CoverIntelligenceEngine(cacheDir = testCacheDir, imageClient = client)

    val edReal = edition("ed_real", "9788532530783", "Rocco", covers = listOf(CoverCandidate("https://cdn.test/real_cover.jpg", MetadataSource.OPEN_LIBRARY, matchesIsbn = true)))
    val ed404 = edition("ed_404", "9788532530790", "Rocco 404", covers = listOf(CoverCandidate("https://cdn.test/missing_404.jpg", MetadataSource.GOOGLE_BOOKS)))
    val edBlank = edition("ed_blank", "9788532530806", "Rocco Blank", covers = listOf(CoverCandidate("https://cdn.test/google_blank.png", MetadataSource.GOOGLE_BOOKS)))
    val edEmpty = edition("ed_empty", "9788532530813", "Rocco Empty", covers = emptyList())

    val refined =
      engine.refineWorkGroupGalleryCovers(
        SearchWorkGroup(groupId = "g_mixed", canonicalTitle = "Harry Potter", editions = listOf(edReal, ed404, edBlank, edEmpty))
      )

    assertEquals(4, refined.editions.size)
    val slots = refined.visibleGallerySlots(false)
    assertEquals(1, slots.size)
    assertEquals("ed_real", slots.single().primaryEditionId)
    val coverless = refined.visibleCoverlessEditions(false)
    assertEquals(setOf("ed_404", "ed_blank", "ed_empty"), coverless.map { it.candidateId }.toSet())
  }

  @Test
  fun scenarioD_zeroValidCoversOverall_leavesSlotsEmptyForPureTypographicFallback() = runBlocking {
    val engine = CoverIntelligenceEngine(cacheDir = testCacheDir, imageClient = buildClient(emptyMap()))
    val ed1 = edition("ed_1", "9788500000011", "Editora A", covers = listOf(CoverCandidate("https://cdn.test/404_a.jpg", MetadataSource.OPEN_LIBRARY)))
    val ed2 = edition("ed_2", "9788500000028", "Editora B", covers = emptyList())
    val refined =
      engine.refineWorkGroupGalleryCovers(
        SearchWorkGroup(groupId = "g_zero", canonicalTitle = "Sem Capa", editions = listOf(ed1, ed2))
      )
    assertTrue(refined.visibleGallerySlots(false).isEmpty())
    assertEquals(setOf("ed_1", "ed_2"), refined.visibleCoverlessEditions(false).map { it.candidateId }.toSet())
  }

  @Test
  fun scenarioE_distinctCoversNeverDroppedAndRespectTargetSlots() = runBlocking {
    val art1 = renderDistinctArt(300, 450, Color.rgb(138, 22, 28), Color.rgb(230, 190, 70), diamond = true)
    val art2 = renderDistinctArt(300, 450, Color.rgb(18, 92, 54), Color.rgb(228, 240, 210), diamond = false)
    val bytes1 = encodeBitmap(art1, Bitmap.CompressFormat.JPEG, 92)
    val bytes2 = encodeBitmap(art2, Bitmap.CompressFormat.JPEG, 92)
    art1.recycle()
    art2.recycle()

    val client = buildClient(mapOf("https://cdn.test/a.jpg" to ("image/jpeg" to bytes1), "https://cdn.test/b.jpg" to ("image/jpeg" to bytes2)))
    val engine = CoverIntelligenceEngine(cacheDir = testCacheDir, imageClient = client)
    val group =
      SearchWorkGroup(
        groupId = "g_distinct",
        canonicalTitle = "Obras",
        editions = listOf(
          edition("e1", "9788500000101", "Rocco", covers = listOf(CoverCandidate("https://cdn.test/a.jpg", MetadataSource.OPEN_LIBRARY, matchesIsbn = true))),
          edition("e2", "9788500000102", "Bloomsbury", covers = listOf(CoverCandidate("https://cdn.test/b.jpg", MetadataSource.GOOGLE_BOOKS, matchesIsbn = true))),
        ),
      )
    val refined = engine.refineWorkGroupGalleryCovers(group)
    assertEquals(2, refined.visibleGallerySlots(false).size)
    assertTrue(refined.visibleCoverlessEditions(false).isEmpty())
  }

  // --- Scenario F–H: Single-Pass Decode, HTTP Placeholder Header & In-Flight Coalescing ---

  @Test
  fun scenarioF_singlePassAnalyzeBytes_skipGoogleCheckAvoidsReCheckAndDetectsValidImage() {
    val bmp = renderDistinctArt(320, 480, Color.rgb(35, 70, 120), Color.rgb(240, 200, 90), diamond = true)
    val bytes = encodeBitmap(bmp, Bitmap.CompressFormat.JPEG, 90)
    bmp.recycle()

    val withCheck = CoverImageProcessor.analyzeBytes(url = "https://cdn.test/a.jpg", contentType = "image/jpeg", bytes = bytes, skipGooglePixelPlaceholderCheck = false)
    val skipCheck = CoverImageProcessor.analyzeBytes(url = "https://cdn.test/a.jpg", contentType = "image/jpeg", bytes = bytes, skipGooglePixelPlaceholderCheck = true)
    assertNotNull(withCheck.signature)
    assertNotNull(skipCheck.signature)
    assertEquals(withCheck.metrics!!.sharpnessScore, skipCheck.metrics!!.sharpnessScore)
  }

  @Test
  fun scenarioG_imageClient_coalescesConcurrentFetchesAndAttachesPlaceholderCheckedHeader() = runBlocking {
    val requestCount = AtomicInteger(0)
    val seenPlaceholderCheckedHeader = AtomicInteger(0)
    val bmp = renderDistinctArt(320, 480, Color.rgb(120, 30, 40), Color.rgb(240, 210, 110), diamond = true)
    val bytes = encodeBitmap(bmp, Bitmap.CompressFormat.JPEG, 92)
    bmp.recycle()

    val coverUrl = "https://books.google.com/books/content?id=TEST123&printsec=frontcover&img=1&zoom=1"
    val client =
      BibliographicHttpClients.imageOkHttpClient
        .newBuilder()
        .addInterceptor { chain ->
          requestCount.incrementAndGet()
          Response.Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .header("Content-Type", "image/jpeg")
            .body(bytes.toResponseBody("image/jpeg".toMediaType()))
            .build()
        }
        .build()

    // Direct call proves BibliographicHttpClients.imageOkHttpClient runs Google placeholder check & marks header once
    client.newCall(okhttp3.Request.Builder().url(coverUrl).build()).execute().use { resp ->
      assertTrue(resp.isSuccessful)
      if (resp.header("X-Dipe-Placeholder-Checked") == "1") {
        seenPlaceholderCheckedHeader.incrementAndGet()
      }
    }
    assertEquals(1, seenPlaceholderCheckedHeader.get())
    requestCount.set(0)

    val engine = CoverIntelligenceEngine(cacheDir = testCacheDir, imageClient = client)
    val group =
      SearchWorkGroup(
        groupId = "g_net",
        canonicalTitle = "Teste Rede",
        editions = listOf(
          edition("n1", "9788500001001", "Ed 1", covers = listOf(CoverCandidate(coverUrl, MetadataSource.GOOGLE_BOOKS))),
          edition("n2", "9788500001002", "Ed 2", covers = listOf(CoverCandidate(coverUrl, MetadataSource.GOOGLE_BOOKS))),
        ),
      )
    val refined = engine.refineWorkGroupGalleryCovers(group)
    assertEquals(1, requestCount.get())
    assertEquals(1, refined.visibleGallerySlots(false).size)
    assertEquals(setOf("n1", "n2"), refined.visibleGallerySlots(false).single().editionIds.toSet())
  }

  // --- Scenario I–L: Work Grouping Subtitle/Tagline Consolidation vs Safety Barriers ---

  @Test
  fun scenarioI_descriptiveTaglineSubtitle_consolidatesSameWorkAcrossProvidersWithoutWorkKey() {
    val candGb =
      SearchEditionCandidate(
        candidateId = "gb_cat",
        workTitle = "Vou te receitar outro gato",
        subtitle = "Um romance acolhedor sobre segunda chance e afeto",
        contributors = listOf(CandidateContributor("Syou Ishida", ContributorRole.AUTHOR)),
        publisher = "Planeta",
        publicationYear = 2024,
        language = "pt",
        canonicalLanguageTag = "pt-br",
        languageTierRank = LanguageTier.PT_BR.rank,
        sources = listOf(MetadataSource.GOOGLE_BOOKS),
      )
    val candAb =
      SearchEditionCandidate(
        candidateId = "ab_cat",
        workTitle = "Vou te receitar outro gato",
        subtitle = null,
        contributors = listOf(CandidateContributor("Syou Ishida", ContributorRole.AUTHOR)),
        publisher = "Planeta",
        publicationYear = 2024,
        language = "pt",
        canonicalLanguageTag = "pt-br",
        languageTierRank = LanguageTier.PT_BR.rank,
        sources = listOf(MetadataSource.APPLE_BOOKS),
      )

    val decision = WorkGroupingEngine.assessWorkPairDiagnostic(candGb, candAb)
    assertTrue("Descriptive tagline subtitle must consolidate into same work: ${decision.reason}", decision.sameWork)

    val groups = WorkGroupingEngine.groupCandidates(listOf(candGb, candAb), preferredLanguage = "pt-BR")
    assertEquals(1, groups.size)
    assertEquals(2, groups.single().editions.size)
    assertTrue(groups.single().sources.containsAll(listOf(MetadataSource.GOOGLE_BOOKS, MetadataSource.APPLE_BOOKS)))
  }

  @Test
  fun scenarioJ_explanatoryCompanionAndAcademicSubtitles_stillRejectedFromPrimaryWork() {
    val main =
      SearchEditionCandidate(
        candidateId = "ed_main",
        workTitle = "Dom Casmurro",
        contributors = listOf(CandidateContributor("Machado de Assis", ContributorRole.AUTHOR)),
        sources = listOf(MetadataSource.OPEN_LIBRARY),
      )
    val companion =
      SearchEditionCandidate(
        candidateId = "ed_guide",
        workTitle = "Dom Casmurro",
        subtitle = "Guia de estudo e resumos comentados",
        contributors = listOf(CandidateContributor("Machado de Assis", ContributorRole.AUTHOR)),
        sources = listOf(MetadataSource.GOOGLE_BOOKS),
      )
    val decision = WorkGroupingEngine.assessWorkPairDiagnostic(main, companion)
    assertFalse("Companion/study guide subtitle must NOT merge with original work", decision.sameWork)
  }

  @Test
  fun scenarioK_distinctVolumesAndBoxedCollections_neverMergeIntoSingleWork() {
    val vol1 = edition("v1", "9788500002001", "Martins Fontes", workTitle = "O Senhor dos Anéis: A Sociedade do Anel", author = "J. R. R. Tolkien")
    val vol2 = edition("v2", "9788500002002", "Martins Fontes", workTitle = "O Senhor dos Anéis: As Duas Torres", author = "J. R. R. Tolkien")
    val box = edition("box", "9788500002003", "HarperCollins", workTitle = "Box O Senhor dos Anéis", author = "J. R. R. Tolkien")

    val v1vsV2 = WorkGroupingEngine.assessWorkPairDiagnostic(vol1, vol2)
    val v1vsBox = WorkGroupingEngine.assessWorkPairDiagnostic(vol1, box)
    assertFalse("Vol 1 and Vol 2 must remain separate", v1vsV2.sameWork)
    assertFalse("Single volume and Box must remain separate", v1vsBox.sameWork)
  }

  // --- Scenario M–O: HybridSearchOrchestrator v8 Cache Isolation & ViewModel Refinement Lifecycle ---

  @Test
  fun scenarioM_v7LegacyCacheIgnored_and_v8PopulatesGalleryPresentation() = runBlocking {
    val now = System.currentTimeMillis()
    db.searchCacheDao().upsertEntry(
      SearchCacheEntity(
        cacheKey = "v7:q:teste cache:exl=:pref=pt:exp=false",
        queryNormalized = "teste cache",
        queryType = "QUERY",
        payloadJson = """{"candidates":[],"statuses":[]}""",
        sourcesUsed = "OPEN_LIBRARY",
        fetchedAtEpochMillis = now,
        expiresAtEpochMillis = now + 1_000_000L,
        lastAccessedEpochMillis = now,
      )
    )

    val liveCalls = AtomicInteger(0)
    val olAdapter =
      fakeAdapter(MetadataSource.OPEN_LIBRARY) {
        liveCalls.incrementAndGet()
        SourceAdapterResult(
          SourceQueryStatus(MetadataSource.OPEN_LIBRARY, ProviderOutcomeState.SUCCESS, 2),
          listOf(
            edition("c1", "9788500003001", "Ed A", workTitle = "Teste Cache", covers = listOf(CoverCandidate("https://covers.openlibrary.org/b/id/9001-L.jpg", MetadataSource.OPEN_LIBRARY))),
            edition("c2", "9788500003002", "Ed B", workTitle = "Teste Cache", covers = listOf(CoverCandidate("https://covers.openlibrary.org/b/id/9001-M.jpg", MetadataSource.OPEN_LIBRARY))),
          ),
        )
      }

    val orchestrator = buildOrchestrator(olAdapter = olAdapter)
    val resp = orchestrator.searchProgressive("Teste Cache", "pt-BR").last()

    assertEquals("Stale v7 cache must be bypassed cleanly", 1, liveCalls.get())
    assertFalse(resp.isFromCache)
    assertEquals(1, resp.workGroups.single().visibleGallerySlots(false).size)

    val v8Entry = db.searchCacheDao().getValidEntry("v8:q:teste cache:exl=:pref=pt:exp=false", System.currentTimeMillis())
    assertNotNull("v8 cache row must be written", v8Entry)
  }

  @Test
  fun scenarioN_viewModelLifecycle_expandsLocalWindowAndSecondaryTierAndSyncsCache() = runBlocking {
    val bgPalette =
      listOf(
        Color.rgb(160, 24, 34),
        Color.rgb(18, 62, 138),
        Color.rgb(20, 118, 64),
        Color.rgb(186, 128, 22),
        Color.rgb(104, 32, 140),
        Color.rgb(18, 128, 138),
        Color.rgb(232, 226, 206),
        Color.rgb(34, 36, 44),
        Color.rgb(198, 72, 24),
      )
    val accentPalette =
      listOf(
        Color.rgb(245, 225, 110),
        Color.rgb(255, 255, 255),
        Color.rgb(240, 175, 45),
        Color.rgb(28, 24, 52),
        Color.rgb(120, 235, 190),
        Color.rgb(250, 96, 122),
        Color.rgb(22, 48, 112),
        Color.rgb(92, 214, 108),
        Color.rgb(24, 24, 24),
      )
    val arts =
      (0 until 9).map { idx ->
        val bmp = renderIndexedVariantArt(240, 360, bgPalette[idx], accentPalette[idx], variant = idx)
        encodeBitmap(bmp, Bitmap.CompressFormat.JPEG, 92).also { bmp.recycle() }
      }
    val urlMap = arts.mapIndexed { idx, bytes -> "https://cdn.test/slot_$idx.jpg" to ("image/jpeg" to bytes) }.toMap()
    val coverEngine = CoverIntelligenceEngine(cacheDir = testCacheDir, imageClient = buildClient(urlMap))

    val primaryEds =
      (0 until 8).map { idx ->
        edition(
          id = "prim_$idx",
          isbn13 = "978850000400$idx",
          publisher = "Editora $idx",
          workTitle = "Obra Paginada",
          covers = listOf(CoverCandidate("https://cdn.test/slot_$idx.jpg", MetadataSource.OPEN_LIBRARY, matchesIsbn = true)),
        )
      }
    val secondaryEd =
      edition(
        id = "sec_fr",
        isbn13 = "9782070004008",
        publisher = "Gallimard",
        workTitle = "Obra Paginada",
        language = "fr",
        canonicalLanguageTag = "fr",
        languageTierRank = LanguageTier.PT_PT_OR_OTHER.rank,
        covers = listOf(CoverCandidate("https://cdn.test/slot_8.jpg", MetadataSource.OPEN_LIBRARY, matchesIsbn = true)),
      )

    val orchestrator =
      buildOrchestrator(
        olAdapter = fakeAdapter(MetadataSource.OPEN_LIBRARY) {
          SourceAdapterResult(SourceQueryStatus(MetadataSource.OPEN_LIBRARY, ProviderOutcomeState.SUCCESS, 9), primaryEds + secondaryEd)
        }
      )
    val libraryRepo = buildLibraryRepo()
    Dispatchers.setMain(testDispatcher)
    val vmStore = androidx.lifecycle.ViewModelStore()
    val ptBrPrefs =
      object : PreferencesRepository {
        override val preferences: Flow<UserPreferences> = flowOf(UserPreferences(language = AppLanguage.PORTUGUESE_BR))
        override suspend fun setLanguage(language: AppLanguage) {}
        override suspend fun setThemeMode(themeMode: com.example.core.model.AppThemeMode) {}
        override suspend fun setTypographyPreset(preset: com.example.core.model.TypographyPreset) {}
        override suspend fun setDefaultLibraryViewMode(viewMode: com.example.core.model.LibraryViewMode) {}
        override suspend fun setReduceMotion(reduceMotion: Boolean) {}
        override suspend fun setReaderIdentity(name: String, bio: String) {}
      }
    val vm =
      BookSearchViewModel(
        initialQuery = "Obra Paginada",
        orchestrator = orchestrator,
        libraryRepository = libraryRepo,
        preferencesRepository = ptBrPrefs,
        draftStore = BibliographicDraftStore(),
        coverIntelligenceEngine = coverEngine,
      )
    val collector = launch(testDispatcher) { vm.uiState.collect {} }
    try {
      // Wait for initial auto-expanded group Level-2 refinement (first 6 slots)
      waitUntil {
        val grp = vm.uiState.value.response?.workGroups?.firstOrNull()
        !vm.uiState.value.isSearching && grp?.galleryPresentation?.slots?.count { it.isLevel2Refined } == 6
      }

      // Click "+ Mais" local editions window -> must refine slots beyond index 6
      val groupId = vm.uiState.value.response!!.workGroups.single().groupId
      vm.expandLocalEditionsWindow(groupId)
      waitUntil {
        val grp = vm.uiState.value.response?.workGroups?.firstOrNull()
        grp?.galleryPresentation?.slots?.count { it.isLevel2Refined } == 8
      }

      // Expand secondary language tier -> must also refine the French edition slot
      vm.toggleGroupSecondaryEditionsExpanded(groupId)
      waitUntil {
        val grp = vm.uiState.value.response?.workGroups?.firstOrNull()
        val slots = grp?.visibleGallerySlots(includeSecondaryTier = true).orEmpty()
        slots.size == 9 && slots.all { it.isLevel2Refined }
      }

      // Verify warm memory cache inside orchestrator received the updated Level-2 presentation
      val cachedAfterUpdate = orchestrator.searchProgressive("Obra Paginada", "pt-BR").last()
      assertTrue(cachedAfterUpdate.isFromCache)
      assertEquals(9, cachedAfterUpdate.workGroups.single().visibleGallerySlots(includeSecondaryTier = true).size)
    } finally {
      collector.cancel()
      vmStore.clear()
      shadowOf(Looper.getMainLooper()).idle()
      Dispatchers.resetMain()
    }
  }

  // --- Scenario P–R: Jetpack Compose UI Presentation & Selection Flows ---

  @Test
  fun scenarioP_composeUi_deduplicatedSlotShowsCountBadgeAndAllowsSwitchingEdition() {
    val sharedCoverUrl = "https://cdn.test/shared_hp.jpg"
    val edBloomsbury =
      edition(
        id = "ed_bloomsbury",
        isbn13 = "9780747532699",
        publisher = "Bloomsbury",
        year = 1997,
        workTitle = "Harry Potter",
        covers = listOf(CoverCandidate(sharedCoverUrl, MetadataSource.OPEN_LIBRARY, matchesIsbn = true)),
      )
    val edScholastic =
      edition(
        id = "ed_scholastic",
        isbn13 = "9780439708180",
        publisher = "Scholastic",
        year = 2001,
        workTitle = "Harry Potter",
        covers = listOf(CoverCandidate(sharedCoverUrl, MetadataSource.GOOGLE_BOOKS, matchesIsbn = true)),
      )
    val group =
      SearchWorkGroup(
        groupId = "wg_hp_ui",
        canonicalTitle = "Harry Potter",
        editions = listOf(edBloomsbury, edScholastic),
        galleryPresentation = CoverRanker.buildLevel1GalleryPresentation(listOf(edBloomsbury, edScholastic)),
      )

    var selectedId by mutableStateOf<String?>(null)
    var confirmedEditionId by mutableStateOf<String?>(null)

    composeTestRule.setContent {
      CompositionLocalProvider(LocalAppLanguage provides AppLanguage.PORTUGUESE_BR) {
        DipeLibrisTheme {
          BookSearchScreen(
            uiState =
              BookSearchUiState(
                query = "Harry Potter",
                hasSearched = true,
                expandedGroupIds = setOf("wg_hp_ui"),
                selectedEditionId = selectedId,
                response = HybridSearchResponse("Harry Potter", isIsbnQuery = false, isFromCache = false, isOffline = false, workGroups = listOf(group)),
              ),
            widthClass = WindowWidthClass.COMPACT,
            onQueryChange = {},
            onSubmitSearch = {},
            onExpandSecondarySources = {},
            onOpenScanner = {},
            onManualCatalog = {},
            onToggleGroupExpanded = {},
            onLoadMoreEditions = {},
            onToggleEditionSelection = { cand ->
              selectedId = if (selectedId == cand.candidateId) null else cand.candidateId
            },
            onSelectEdition = { cand -> confirmedEditionId = cand.candidateId },
            onOpenExistingBook = {},
            onDismissDuplicate = {},
            onDuplicateAddCopy = { _, _, _ -> },
            onDuplicateAddEdition = { _, _ -> },
            onDuplicateSaveSeparately = {},
            onNavigateBack = {},
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    // Only 1 visual cover tile rendered (no duplicate second tile) + count badge "2"
    composeTestRule.onNodeWithTag("search_edition_select_0_0").assertIsDisplayed()
    composeTestRule.onAllNodesWithTag("search_edition_select_0_1").assertCountEquals(0)
    composeTestRule.onNodeWithTag("search_edition_select_0_0_edition_count_badge", useUnmergedTree = true).assertIsDisplayed()

    // Tap the tile -> selects primary edition (Scholastic 2001 sorts first by year) and displays shared edition variant pills in footer
    composeTestRule.onNodeWithTag("search_edition_select_0_0").performClick()
    composeTestRule.waitForIdle()
    assertEquals("ed_scholastic", selectedId)

    composeTestRule.onNodeWithTag("book_search_screen").performScrollToNode(hasTestTag("search_slot_edition_option_0_1"))
    composeTestRule.onNodeWithTag("search_slot_edition_option_0_1").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    assertEquals("ed_bloomsbury", selectedId)

    composeTestRule.onNodeWithTag("book_search_screen").performScrollToNode(hasTestTag("search_confirm_edition_button"))
    composeTestRule.onNodeWithTag("search_confirm_edition_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals("ed_bloomsbury", confirmedEditionId)
  }

  @Test
  fun scenarioQ_composeUi_mixedValidAndCoverless_hidesTypographicTileFromGalleryAndExposesCoverlessDrawer() {
    val edValid =
      edition(
        id = "ed_valid",
        isbn13 = "9788532530783",
        publisher = "Rocco",
        year = 2000,
        workTitle = "Harry Potter",
        covers = listOf(CoverCandidate("https://cdn.test/rocco.jpg", MetadataSource.OPEN_LIBRARY, matchesIsbn = true)),
      )
    val edNoCover =
      edition(
        id = "ed_nocover",
        isbn13 = "9788532530790",
        publisher = "Edição Econômica",
        year = 2004,
        workTitle = "Harry Potter",
        covers = emptyList(),
      )
    val group =
      SearchWorkGroup(
        groupId = "wg_mixed_ui",
        canonicalTitle = "Harry Potter",
        editions = listOf(edValid, edNoCover),
        galleryPresentation = CoverRanker.buildLevel1GalleryPresentation(listOf(edValid, edNoCover)),
      )

    var selectedId by mutableStateOf<String?>(null)
    var confirmedId by mutableStateOf<String?>(null)

    composeTestRule.setContent {
      CompositionLocalProvider(LocalAppLanguage provides AppLanguage.PORTUGUESE_BR) {
        DipeLibrisTheme {
          BookSearchScreen(
            uiState =
              BookSearchUiState(
                query = "Harry Potter",
                hasSearched = true,
                expandedGroupIds = setOf("wg_mixed_ui"),
                selectedEditionId = selectedId,
                response = HybridSearchResponse("Harry Potter", isIsbnQuery = false, isFromCache = false, isOffline = false, workGroups = listOf(group)),
              ),
            widthClass = WindowWidthClass.COMPACT,
            onQueryChange = {},
            onSubmitSearch = {},
            onExpandSecondarySources = {},
            onOpenScanner = {},
            onManualCatalog = {},
            onToggleGroupExpanded = {},
            onLoadMoreEditions = {},
            onToggleEditionSelection = { cand ->
              selectedId = if (selectedId == cand.candidateId) null else cand.candidateId
            },
            onSelectEdition = { cand -> confirmedId = cand.candidateId },
            onOpenExistingBook = {},
            onDismissDuplicate = {},
            onDuplicateAddCopy = { _, _, _ -> },
            onDuplicateAddEdition = { _, _ -> },
            onDuplicateSaveSeparately = {},
            onNavigateBack = {},
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("search_edition_select_0_0").assertIsDisplayed()
    composeTestRule.onAllNodesWithTag("search_edition_select_0_1").assertCountEquals(0)

    composeTestRule.onNodeWithTag("search_coverless_editions_toggle_0").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("search_coverless_edition_0_0").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    assertEquals("ed_nocover", selectedId)

    composeTestRule.onNodeWithTag("book_search_screen").performScrollToNode(hasTestTag("search_confirm_edition_button"))
    composeTestRule.onNodeWithTag("search_confirm_edition_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals("ed_nocover", confirmedId)
  }

  @Test
  fun scenarioR_composeUi_zeroCoversOverall_rendersTypographicFallbackTilesSafely() {
    val ed1 = edition("z1", "9788500009011", "Editora Um", 1995, workTitle = "Obra Rara", covers = emptyList())
    val ed2 = edition("z2", "9788500009028", "Editora Dois", 2002, workTitle = "Obra Rara", covers = emptyList())
    val group =
      SearchWorkGroup(
        groupId = "wg_zero_ui",
        canonicalTitle = "Obra Rara",
        editions = listOf(ed1, ed2),
        galleryPresentation = CoverRanker.buildLevel1GalleryPresentation(listOf(ed1, ed2)),
      )

    composeTestRule.setContent {
      CompositionLocalProvider(LocalAppLanguage provides AppLanguage.PORTUGUESE_BR) {
        DipeLibrisTheme {
          BookSearchScreen(
            uiState =
              BookSearchUiState(
                query = "Obra Rara",
                hasSearched = true,
                expandedGroupIds = setOf("wg_zero_ui"),
                response = HybridSearchResponse("Obra Rara", isIsbnQuery = false, isFromCache = false, isOffline = false, workGroups = listOf(group)),
              ),
            widthClass = WindowWidthClass.COMPACT,
            onQueryChange = {},
            onSubmitSearch = {},
            onExpandSecondarySources = {},
            onOpenScanner = {},
            onManualCatalog = {},
            onToggleGroupExpanded = {},
            onLoadMoreEditions = {},
            onToggleEditionSelection = {},
            onSelectEdition = {},
            onOpenExistingBook = {},
            onDismissDuplicate = {},
            onDuplicateAddCopy = { _, _, _ -> },
            onDuplicateAddEdition = { _, _ -> },
            onDuplicateSaveSeparately = {},
            onNavigateBack = {},
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("search_edition_select_0_0").assertIsDisplayed()
    composeTestRule.onNodeWithTag("search_edition_select_0_1").assertIsDisplayed()
    composeTestRule.onAllNodesWithTag("search_coverless_editions_toggle_0").assertCountEquals(0)
  }

  // --- Helpers ---

  private suspend fun waitUntil(maxAttempts: Int = 80, condition: () -> Boolean) {
    repeat(maxAttempts) {
      shadowOf(Looper.getMainLooper()).idle()
      if (condition()) return
      delay(40L)
    }
    shadowOf(Looper.getMainLooper()).idle()
    assertTrue("Timed out waiting for async ViewModel condition", condition())
  }

  private fun edition(
    id: String,
    isbn13: String?,
    publisher: String,
    year: Int? = 2001,
    workTitle: String = "Harry Potter",
    author: String = "J. K. Rowling",
    language: String = "pt",
    canonicalLanguageTag: String = "pt-br",
    languageTierRank: Int = LanguageTier.PT_BR.rank,
    covers: List<CoverCandidate> = emptyList(),
    source: MetadataSource = MetadataSource.OPEN_LIBRARY,
  ) = SearchEditionCandidate(
    candidateId = id,
    workTitle = workTitle,
    contributors = listOf(CandidateContributor(author, ContributorRole.AUTHOR)),
    publisher = publisher,
    publicationYear = year,
    isbn13 = isbn13,
    language = language,
    canonicalLanguageTag = canonicalLanguageTag,
    languageTierRank = languageTierRank,
    languageConfidenceName = LanguageConfidence.CONFIRMED.name,
    coverCandidates = covers,
    sources = listOf(source),
  )

  private fun buildLibraryRepo() =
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

  private fun fakeAdapter(
    src: MetadataSource,
    block: suspend () -> SourceAdapterResult,
  ): BibliographicSourceAdapter =
    object : BibliographicSourceAdapter {
      override val source: MetadataSource = src
      override suspend fun searchByIsbn(isbn13: String?, isbn10: String?, rawIsbn: String) =
        SourceAdapterResult(SourceQueryStatus(src, ProviderOutcomeState.EMPTY))
      override suspend fun searchByQuery(query: String) = block()
      override suspend fun searchPaginated(request: AdapterSearchRequest) =
        if (request.page == 1) block()
        else SourceAdapterResult(SourceQueryStatus(src, ProviderOutcomeState.EMPTY))
    }

  private fun buildOrchestrator(olAdapter: BibliographicSourceAdapter): HybridSearchOrchestrator {
    val empty = { s: MetadataSource ->
      fakeAdapter(s) { SourceAdapterResult(SourceQueryStatus(s, ProviderOutcomeState.EMPTY)) }
    }
    return HybridSearchOrchestrator(
      openLibraryAdapter = olAdapter,
      googleBooksAdapter = empty(MetadataSource.GOOGLE_BOOKS),
      crossrefAdapter = empty(MetadataSource.CROSSREF),
      wikidataAdapter = empty(MetadataSource.WIKIDATA),
      brasilApiAdapter = empty(MetadataSource.BRASIL_API),
      appleBooksAdapter = empty(MetadataSource.APPLE_BOOKS),
      connectivityChecker = object : ConnectivityChecker { override fun isOnline(): Boolean = true },
      searchCacheDao = db.searchCacheDao(),
      editionDao = db.editionDao(),
      bookDao = db.bookDao(),
      libraryRepository = buildLibraryRepo(),
    )
  }

  private fun buildClient(responses: Map<String, Pair<String, ByteArray>>): OkHttpClient =
    OkHttpClient.Builder()
      .addInterceptor { chain ->
        val req = chain.request()
        val match = responses[req.url.toString()]
        if (match == null) {
          Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(404).message("Not Found").body(ByteArray(0).toResponseBody(null)).build()
        } else {
          Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .header("Content-Type", match.first)
            .body(match.second.toResponseBody(match.first.toMediaType()))
            .build()
        }
      }
      .build()

  private fun renderDistinctArt(w: Int, h: Int, bg: Int, accent: Int, diamond: Boolean): Bitmap {
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(bg)
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
    val detailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = accent
      strokeWidth = maxOf(1.5f, w * 0.006f)
      style = Paint.Style.STROKE
    }
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = accent
      textSize = w * 0.085f
      textAlign = Paint.Align.CENTER
    }
    if (diamond) {
      canvas.drawRect(w * 0.14f, h * 0.08f, w * 0.86f, h * 0.22f, p)
      val path = Path().apply {
        moveTo(w * 0.50f, h * 0.30f)
        lineTo(w * 0.80f, h * 0.54f)
        lineTo(w * 0.50f, h * 0.78f)
        lineTo(w * 0.20f, h * 0.54f)
        close()
      }
      canvas.drawPath(path, p)
      canvas.drawRect(w * 0.07f, h * 0.04f, w * 0.93f, h * 0.96f, detailPaint)
      canvas.drawText("DIPE LIBRIS EDITION", w * 0.5f, h * 0.88f, textPaint)
    } else {
      canvas.drawCircle(w * 0.5f, h * 0.36f, w * 0.24f, p)
      canvas.drawRect(w * 0.16f, h * 0.72f, w * 0.84f, h * 0.88f, p)
      canvas.drawText("CLASSIC VOLUME", w * 0.5f, h * 0.94f, textPaint)
    }
    return bmp
  }

  private fun renderIndexedVariantArt(w: Int, h: Int, bg: Int, accent: Int, variant: Int): Bitmap {
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(bg)
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
    when (variant) {
      0 -> canvas.drawRect(w * 0.12f, h * 0.08f, w * 0.88f, h * 0.40f, p)
      1 -> canvas.drawCircle(w * 0.50f, h * 0.72f, w * 0.28f, p)
      2 -> {
        canvas.drawRect(0f, 0f, w * 0.34f, h.toFloat(), p)
        canvas.drawRect(w * 0.66f, 0f, w.toFloat(), h.toFloat(), p)
      }
      3 -> {
        val tri = Path().apply {
          moveTo(w * 0.15f, h * 0.85f)
          lineTo(w * 0.85f, h * 0.15f)
          lineTo(w * 0.85f, h * 0.85f)
          close()
        }
        canvas.drawPath(tri, p)
      }
      4 -> {
        canvas.drawRect(w * 0.10f, h * 0.42f, w * 0.90f, h * 0.58f, p)
        canvas.drawCircle(w * 0.26f, h * 0.22f, w * 0.14f, p)
      }
      5 -> canvas.drawCircle(w * 0.50f, h * 0.28f, w * 0.28f, p)
      6 -> {
        canvas.drawRect(w * 0.25f, h * 0.10f, w * 0.75f, h * 0.90f, p)
      }
      7 -> {
        val diamond = Path().apply {
          moveTo(w * 0.50f, h * 0.15f)
          lineTo(w * 0.88f, h * 0.50f)
          lineTo(w * 0.50f, h * 0.85f)
          lineTo(w * 0.12f, h * 0.50f)
          close()
        }
        canvas.drawPath(diamond, p)
      }
      else -> {
        canvas.drawRect(0f, h * 0.68f, w.toFloat(), h.toFloat(), p)
        canvas.drawRect(w * 0.12f, h * 0.12f, w * 0.48f, h * 0.48f, p)
      }
    }
    return bmp
  }

  private fun encodeBitmap(bmp: Bitmap, fmt: Bitmap.CompressFormat, q: Int): ByteArray =
    ByteArrayOutputStream().use { out ->
      bmp.compress(fmt, q, out)
      out.toByteArray()
    }
}
