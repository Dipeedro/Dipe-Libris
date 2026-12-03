package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.os.Looper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.bibliographic.cover.CoverImageProcessor
import com.example.core.bibliographic.cover.CoverIntelligenceEngine
import com.example.core.bibliographic.domain.CoverRanker
import com.example.core.bibliographic.domain.EditionIdentityEngine
import com.example.core.bibliographic.domain.HybridSearchOrchestrator
import com.example.core.bibliographic.network.AdapterSearchRequest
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
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class Stage13StableSearchAndQualityTest {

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
    testCacheDir = File(context.cacheDir, "stage13_test_${System.nanoTime()}").apply { mkdirs() }
  }

  @After
  fun tearDown() {
    db.close()
    testCacheDir.deleteRecursively()
  }

  // --- Scenarios A–G: Pre-Display Curation, Search Completeness, Deferred Refinement & Cache Sync ---

  @Test
  fun scenarioAB_orchestratorAndViewModel_holdPartialFlashAndCurateTopThreeBeforeDisplay(): Unit = runBlocking {
    val hpArt = encodeJpeg(renderDetailedCoverArt(280, 420, Color.rgb(34, 48, 92), Color.rgb(218, 174, 72), seed = 11))
    val hpDistinct = encodeJpeg(renderDetailedCoverArt(280, 420, Color.rgb(112, 28, 36), Color.rgb(236, 206, 128), seed = 22))
    val mockupBytes = encodeJpeg(renderPerspectiveBookMockup(360, 420))
    val urlMap =
      mapOf(
        "https://cdn.test/hp_gb_shared.jpg" to ("image/jpeg" to hpArt),
        "https://cdn.test/hp_ol_shared.jpg" to ("image/jpeg" to hpArt),
        "https://cdn.test/hp_mockup.jpg" to ("image/jpeg" to mockupBytes),
        "https://cdn.test/hp_distinct.jpg" to ("image/jpeg" to hpDistinct),
      )
    val coverEngine = CoverIntelligenceEngine(cacheDir = testCacheDir, imageClient = buildClient(urlMap))

    val gbAdapter =
      fakeAdapter(MetadataSource.GOOGLE_BOOKS) {
        SourceAdapterResult(
          SourceQueryStatus(MetadataSource.GOOGLE_BOOKS, ProviderOutcomeState.SUCCESS, 2),
          listOf(
            edition(
              id = "hp_gb_rocco",
              isbn13 = "9788532530783",
              publisher = "Editora Rocco",
              year = 2017,
              workTitle = "Harry Potter e a Pedra Filosofal",
              covers = listOf(CoverCandidate("https://cdn.test/hp_gb_shared.jpg", MetadataSource.GOOGLE_BOOKS, matchesIsbn = true)),
              source = MetadataSource.GOOGLE_BOOKS,
            ),
            edition(
              id = "hp_gb_mockup_ed",
              isbn13 = "9788532530790",
              publisher = "Editora Rocco Luxo",
              year = 2020,
              workTitle = "Harry Potter e a Pedra Filosofal",
              covers =
                listOf(
                  CoverCandidate("https://cdn.test/hp_mockup.jpg", MetadataSource.GOOGLE_BOOKS, matchesIsbn = true),
                  CoverCandidate("https://cdn.test/hp_distinct.jpg", MetadataSource.GOOGLE_BOOKS, matchesIsbn = true),
                ),
              source = MetadataSource.GOOGLE_BOOKS,
            ),
          ),
        )
      }
    val slowOlAdapter =
      fakeAdapter(MetadataSource.OPEN_LIBRARY) {
        delay(220L)
        SourceAdapterResult(
          SourceQueryStatus(MetadataSource.OPEN_LIBRARY, ProviderOutcomeState.SUCCESS, 1),
          listOf(
            edition(
              id = "hp_ol_blo",
              isbn13 = "9780747532699",
              publisher = "Bloomsbury",
              year = 1997,
              workTitle = "Harry Potter e a Pedra Filosofal",
              covers = listOf(CoverCandidate("https://cdn.test/hp_ol_shared.jpg", MetadataSource.OPEN_LIBRARY, matchesIsbn = true)),
              source = MetadataSource.OPEN_LIBRARY,
            )
          ),
        )
      }

    val orchestrator =
      buildOrchestrator(
        olAdapter = slowOlAdapter,
        gbAdapter = gbAdapter,
        coverIntelligenceEngine = coverEngine,
      )

    // 1. Verify orchestrator holds uncurated intermediate work groups and emits single finalized curated result
    val emissions = orchestrator.searchProgressive("Harry Potter e a Pedra Filosofal", "pt-BR").toList()
    assertEquals(2, emissions.size)
    assertTrue(emissions.first().isPartialResult && emissions.first().workGroups.isEmpty())
    val finalized = emissions.last()
    assertFalse(finalized.isPartialResult)

    val topGroup = finalized.workGroups.single()
    val curatedSlots = topGroup.galleryPresentation?.slots.orEmpty()
    assertEquals("Shared art across GB/OL consolidated to 1 slot + distinct fallback slot = 2 slots", 2, curatedSlots.size)
    assertTrue("Top work group must be Level-2 refined before display", curatedSlots.all { it.isLevel2Refined })
    assertTrue("Mockup URL must be stripped before display", curatedSlots.none { it.representativeCover.imageUrl.contains("hp_mockup") })
    assertTrue("Distinct cover promoted as replacement for mockup", curatedSlots.any { it.representativeCover.imageUrl.contains("hp_distinct") })

    // 2. Verify ViewModel exposes curated response atomically with zero flash of partial/uncurated slots
    val vmStates = mutableListOf<BookSearchUiState>()
    Dispatchers.setMain(testDispatcher)
    val vmStore = androidx.lifecycle.ViewModelStore()
    val vm =
      BookSearchViewModel(
        initialQuery = "",
        orchestrator = orchestrator,
        libraryRepository = buildLibraryRepo(),
        preferencesRepository = ptBrPreferences(),
        draftStore = BibliographicDraftStore(),
        coverIntelligenceEngine = coverEngine,
      )
    val job = launch(testDispatcher) { vm.uiState.collect { vmStates.add(it) } }
    try {
      vm.setQuery("Harry Potter e a Pedra Filosofal")
      vm.submitSearch()
      waitUntil { !vm.uiState.value.isSearching && vm.uiState.value.response != null }

      val exposedResponses = vmStates.mapNotNull { it.response }
      assertTrue(exposedResponses.isNotEmpty())
      assertTrue(
        "Every ViewModel emission containing workGroups must already be Level-2 curated",
        exposedResponses.all { resp ->
          resp.workGroups.firstOrNull()?.galleryPresentation?.slots?.all { it.isLevel2Refined } == true
        },
      )
    } finally {
      job.cancel()
      vmStore.clear()
      shadowOf(Looper.getMainLooper()).idle()
      Dispatchers.resetMain()
    }
  }

  @Test
  fun scenarioCD_deferredGroupsValidateMainCoverInitiallyAndRefineGalleryBeforeOpening(): Unit = runBlocking {
    val validArts =
      listOf(
        Color.rgb(28, 52, 108) to Color.rgb(232, 192, 82),
        Color.rgb(122, 30, 44) to Color.rgb(240, 224, 176),
        Color.rgb(24, 92, 64) to Color.rgb(235, 198, 96),
        Color.rgb(88, 38, 112) to Color.rgb(214, 232, 244),
        Color.rgb(176, 86, 32) to Color.rgb(245, 228, 178),
        Color.rgb(18, 86, 128) to Color.rgb(242, 112, 84),
      ).mapIndexed { idx, (bg, fg) ->
        encodeJpeg(renderDetailedCoverArt(260, 390, bg, fg, seed = 100 + idx))
      }
    val badBlank = encodeJpeg(renderBlankPlaceholder(240, 360))
    val dupCover = validArts[4]
    val urlMap =
      buildMap<String, Pair<String, ByteArray>> {
        (0..4).forEach { i -> put("https://cdn.test/w_${i}_main.jpg", "image/jpeg" to validArts[i]) }
        put("https://cdn.test/w_3_bad_first.jpg", "image/jpeg" to badBlank)
        put("https://cdn.test/w_3_dup_ed1.jpg", "image/jpeg" to dupCover)
        put("https://cdn.test/w_3_dup_ed2.jpg", "image/jpeg" to dupCover)
        put("https://cdn.test/w_3_distinct.jpg", "image/jpeg" to validArts[5])
      }

    val gateDelayMs = 120L
    val coverEngine =
      CoverIntelligenceEngine(
        cacheDir = testCacheDir,
        imageClient = buildClient(urlMap, perRequestDelayMs = gateDelayMs),
      )

    val titles =
      listOf(
        "Crônica da Espada",
        "Crônica do Fogo",
        "Crônica dos Ventos",
        "Crônica da Pedra",
        "Crônica das Sombras",
      )
    val candidates =
      mutableListOf<SearchEditionCandidate>().apply {
        val topIsbns =
          listOf(
            listOf("9788500000102", "9788500000119", "9788500000126", "9788500000133"),
            listOf("9788500000140", "9788500000157", "9788500000164", "9788500000171"),
            listOf("9788500000188", "9788500000195", "9788500000201", "9788500000218"),
          )
        for (i in 0..2) {
          topIsbns[i].forEachIndexed { eIdx, isbn ->
            add(
              edition(
                id = "top_ed_${i}_$eIdx",
                isbn13 = isbn,
                publisher = "Editora Top ${i}_$eIdx",
                workTitle = titles[i],
                author = "Autor Geral",
                covers = listOf(CoverCandidate("https://cdn.test/w_${i}_main.jpg", MetadataSource.OPEN_LIBRARY, matchesIsbn = true)),
              )
            )
          }
        }
        add(
          edition(
            id = "def3_ed1",
            isbn13 = "9788500000317",
            publisher = "Editora Alfa",
            workTitle = titles[3],
            author = "Autor Geral",
            covers =
              listOf(
                CoverCandidate("https://cdn.test/w_3_bad_first.jpg", MetadataSource.OPEN_LIBRARY, matchesIsbn = true),
                CoverCandidate("https://cdn.test/w_3_dup_ed1.jpg", MetadataSource.OPEN_LIBRARY, matchesIsbn = true),
              ),
          )
        )
        add(
          edition(
            id = "def3_ed2",
            isbn13 = "9788500000324",
            publisher = "Editora Beta",
            workTitle = titles[3],
            author = "Autor Geral",
            covers = listOf(CoverCandidate("https://cdn.test/w_3_dup_ed2.jpg", MetadataSource.GOOGLE_BOOKS, matchesIsbn = true)),
          )
        )
        add(
          edition(
            id = "def3_ed3",
            isbn13 = "9788500000331",
            publisher = "Editora Gama",
            workTitle = titles[3],
            author = "Autor Geral",
            covers = listOf(CoverCandidate("https://cdn.test/w_3_distinct.jpg", MetadataSource.GOOGLE_BOOKS, matchesIsbn = true)),
          )
        )
        add(
          edition(
            id = "def4_ed1",
            isbn13 = "9788500000409",
            publisher = "Editora Cinco",
            workTitle = titles[4],
            author = "Autor Geral",
            covers = listOf(CoverCandidate("https://cdn.test/w_4_main.jpg", MetadataSource.OPEN_LIBRARY, matchesIsbn = true)),
          )
        )
      }

    val orchestrator =
      buildOrchestrator(
        olAdapter =
          fakeAdapter(MetadataSource.OPEN_LIBRARY) {
            SourceAdapterResult(SourceQueryStatus(MetadataSource.OPEN_LIBRARY, ProviderOutcomeState.SUCCESS, candidates.size), candidates)
          },
        coverIntelligenceEngine = coverEngine,
      )

    Dispatchers.setMain(testDispatcher)
    val vmStore = androidx.lifecycle.ViewModelStore()
    val vm =
      BookSearchViewModel(
        initialQuery = "",
        orchestrator = orchestrator,
        libraryRepository = buildLibraryRepo(),
        preferencesRepository = ptBrPreferences(),
        draftStore = BibliographicDraftStore(),
        coverIntelligenceEngine = coverEngine,
      )
    val observedSnapshots = mutableListOf<BookSearchUiState>()
    val job = launch(testDispatcher) { vm.uiState.collect { observedSnapshots.add(it) } }
    try {
      vm.setQuery("Crônica")
      vm.submitSearch()
      waitUntil(maxAttempts = 180) {
        !vm.uiState.value.isSearching && vm.uiState.value.response != null
      }

      val groups = vm.uiState.value.response!!.workGroups
      assertEquals(5, groups.size)
      for (i in 0..2) {
        assertTrue("Top group $i must already be Level-2 refined", groups[i].galleryPresentation?.slots?.all { it.isLevel2Refined } == true)
      }

      val defGroup = groups[3]
      assertEquals("Crônica da Pedra", defGroup.canonicalTitle)
      assertFalse(
        "Deferred group's blank bad_first URL must already be stripped for clean card main cover",
        defGroup.previewCoverUrl.orEmpty().contains("bad_first"),
      )
      assertTrue(
        "Deferred group starts with validated main cover without full multi-edition Level-2 refinement yet",
        defGroup.galleryPresentation?.slots?.none { it.isLevel2Refined } == true,
      )

      val siblingId = groups[0].groupId
      vm.toggleGroupExpanded(siblingId)
      assertTrue(siblingId in vm.uiState.value.expandedGroupIds)

      vm.toggleGroupExpanded(defGroup.groupId)
      assertTrue("Deferred group must enter refiningGroupIds immediately", defGroup.groupId in vm.uiState.value.refiningGroupIds)
      assertFalse("Deferred group must NOT expand before Level-2 curation completes", defGroup.groupId in vm.uiState.value.expandedGroupIds)

      waitUntil(maxAttempts = 180) {
        defGroup.groupId in vm.uiState.value.expandedGroupIds && defGroup.groupId !in vm.uiState.value.refiningGroupIds
      }

      val refinedDeferred = vm.uiState.value.response!!.workGroups.first { it.groupId == defGroup.groupId }
      val defSlots = refinedDeferred.galleryPresentation?.slots.orEmpty()
      assertEquals(
        "Expanded deferred group must deduplicate identical dup_ed1/dup_ed2 artwork into 2 visual slots, got slots=${defSlots.map { it.representativeCover.imageUrl to it.editionIds }} editions=${refinedDeferred.editions.map { it.candidateId to it.coverCandidates.map { c -> c.imageUrl } }}",
        2,
        defSlots.size,
      )
      assertTrue(refinedDeferred.galleryPresentation!!.slots.all { it.isLevel2Refined })
      assertTrue("Sibling expanded group stays open and undisturbed", siblingId in vm.uiState.value.expandedGroupIds)
      assertFalse(
        "No snapshot ever held both refining=true and expanded=true simultaneously",
        observedSnapshots.any { defGroup.groupId in it.refiningGroupIds && defGroup.groupId in it.expandedGroupIds },
      )
    } finally {
      job.cancel()
      vmStore.clear()
      shadowOf(Looper.getMainLooper()).idle()
      Dispatchers.resetMain()
    }
  }

  @Test
  fun scenarioEF_roomAndMemoryCacheSyncsExpandedCurationAndUpgradesLegacyUncuratedCache(): Unit = runBlocking {
    val coverA = encodeJpeg(renderDetailedCoverArt(280, 420, Color.rgb(24, 92, 62), Color.rgb(230, 198, 96), seed = 31))
    val coverB = encodeJpeg(renderDetailedCoverArt(280, 420, Color.rgb(98, 42, 24), Color.rgb(218, 224, 240), seed = 41))
    val urlMap =
      mapOf(
        "https://cdn.test/sda_a.jpg" to ("image/jpeg" to coverA),
        "https://cdn.test/sda_dup_a.jpg" to ("image/jpeg" to coverA),
        "https://cdn.test/sda_b.jpg" to ("image/jpeg" to coverB),
      )
    val coverEngine = CoverIntelligenceEngine(cacheDir = testCacheDir, imageClient = buildClient(urlMap))

    val olCalls = AtomicInteger(0)
    val olAdapter =
      fakeAdapter(MetadataSource.OPEN_LIBRARY) {
        olCalls.incrementAndGet()
        val items =
          (0..2).map { i ->
            edition(
              id = "other_$i",
              isbn13 = "978850000800$i",
              publisher = "Editora $i",
              workTitle = "Senhor dos Anéis: Guia $i",
              covers = listOf(CoverCandidate("https://cdn.test/sda_b.jpg", MetadataSource.OPEN_LIBRARY, matchesIsbn = true)),
            )
          } + listOf(
            edition(
              id = "sda_ed1",
              isbn13 = "9788533613379",
              publisher = "Martins Fontes",
              year = 2001,
              workTitle = "O Senhor dos Anéis",
              covers = listOf(CoverCandidate("https://cdn.test/sda_a.jpg", MetadataSource.OPEN_LIBRARY, matchesIsbn = true)),
            ),
            edition(
              id = "sda_ed2",
              isbn13 = "9788595084742",
              publisher = "HarperCollins Brasil",
              year = 2019,
              workTitle = "O Senhor dos Anéis",
              covers = listOf(CoverCandidate("https://cdn.test/sda_dup_a.jpg", MetadataSource.GOOGLE_BOOKS, matchesIsbn = true)),
            ),
            edition(
              id = "sda_ed3",
              isbn13 = "9788595084759",
              publisher = "HarperCollins Edição Ilustrada",
              year = 2022,
              workTitle = "O Senhor dos Anéis",
              covers = listOf(CoverCandidate("https://cdn.test/sda_b.jpg", MetadataSource.GOOGLE_BOOKS, matchesIsbn = true)),
            ),
          )
        SourceAdapterResult(SourceQueryStatus(MetadataSource.OPEN_LIBRARY, ProviderOutcomeState.SUCCESS, items.size), items)
      }

    val orch1 = buildOrchestrator(olAdapter = olAdapter, coverIntelligenceEngine = coverEngine)
    val initial = orch1.searchProgressive("O Senhor dos Anéis", "pt-BR").toList().last()
    assertFalse(initial.isFromCache)
    val callsBeforeCache = olCalls.get()

    val sdaGroup = initial.workGroups.first { it.canonicalTitle == "O Senhor dos Anéis" }
    val refinedSda = coverEngine.refineWorkGroupGalleryCovers(sdaGroup, maxEditionsToInspect = 12, targetVisibleSlots = 6)
    assertEquals(2, refinedSda.galleryPresentation?.slots?.size)
    orch1.persistUpdatedGroupPresentation(refinedSda)

    // Scenario E: Fresh orchestrator instance reads curated presentation from Room cache without network calls
    val orch2 = buildOrchestrator(olAdapter = olAdapter, coverIntelligenceEngine = coverEngine)
    val roomCached = orch2.searchProgressive("O Senhor dos Anéis", "pt-BR").toList().last()
    assertTrue("Must hit persisted Room cache", roomCached.isFromCache)
    assertEquals("Must not hit external network on cache hit", callsBeforeCache, olCalls.get())
    val cachedSda = roomCached.workGroups.first { it.canonicalTitle == "O Senhor dos Anéis" }
    assertEquals(2, cachedSda.galleryPresentation?.slots?.size)
    assertTrue(cachedSda.galleryPresentation!!.slots.all { it.isLevel2Refined })

    // Scenario F: Legacy Room cache entry with isPreparedForDisplay = false gets curated before display
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    val rawLegacyGroup =
      SearchWorkGroup(
        groupId = "legacy_wg",
        canonicalTitle = "Legado Não Curado",
        editions =
          listOf(
            edition(
              id = "leg_1",
              isbn13 = "9788500009901",
              publisher = "Editora Um",
              workTitle = "Legado Não Curado",
              covers = listOf(CoverCandidate("https://cdn.test/sda_a.jpg", MetadataSource.OPEN_LIBRARY, matchesIsbn = true)),
            ),
            edition(
              id = "leg_2",
              isbn13 = "9788500009902",
              publisher = "Editora Dois",
              workTitle = "Legado Não Curado",
              covers = listOf(CoverCandidate("https://cdn.test/sda_dup_a.jpg", MetadataSource.GOOGLE_BOOKS, matchesIsbn = true)),
            ),
          ),
        galleryPresentation = null,
      )
    val now = System.currentTimeMillis()
    val legacyCacheKey = "v8:q:legado nao curado:exl=:pref=pt:exp=false"
    val legacyPayloadJson =
      """{"primaryGroups":${json.encodeToString(listOf(rawLegacyGroup))},"isPreparedForDisplay":false,"hasMoreResults":false}"""
    db.searchCacheDao().upsertEntry(
      SearchCacheEntity(
        cacheKey = legacyCacheKey,
        queryNormalized = "legado nao curado",
        queryType = "TITLE",
        payloadJson = legacyPayloadJson,
        sourcesUsed = "OPEN_LIBRARY",
        fetchedAtEpochMillis = now,
        expiresAtEpochMillis = now + 600_000L,
        lastAccessedEpochMillis = now,
      )
    )

    val orchLegacy = buildOrchestrator(olAdapter = olAdapter, coverIntelligenceEngine = coverEngine)
    val upgraded = orchLegacy.searchProgressive("Legado Não Curado", "pt-BR").toList().last()
    assertTrue(upgraded.isFromCache)
    val upgradedSlots = upgraded.workGroups.single().galleryPresentation?.slots.orEmpty()
    assertEquals("Legacy uncurated cache must be deduplicated cleanly to 1 curated slot before display", 1, upgradedSlots.size)
    assertTrue(upgradedSlots.single().isLevel2Refined)
  }

  @Test
  fun scenarioG_rapidSuccessiveSearches_cancelPreviousQueryWithoutStaleOverwrite(): Unit = runBlocking {
    val artSlow = encodeJpeg(renderDetailedCoverArt(260, 390, Color.rgb(90, 40, 120), Color.rgb(240, 200, 110), seed = 7))
    val artFast = encodeJpeg(renderDetailedCoverArt(260, 390, Color.rgb(20, 88, 92), Color.rgb(245, 225, 160), seed = 8))
    val coverEngine =
      CoverIntelligenceEngine(
        cacheDir = testCacheDir,
        imageClient =
          buildClient(
            mapOf(
              "https://cdn.test/slow_cat.jpg" to ("image/jpeg" to artSlow),
              "https://cdn.test/fast_lotr.jpg" to ("image/jpeg" to artFast),
            )
          ),
      )

    val adapter =
      fakeAdapter(MetadataSource.OPEN_LIBRARY) { req ->
        if (req.rawQuery.contains("gato", ignoreCase = true)) {
          delay(450L)
          SourceAdapterResult(
            SourceQueryStatus(MetadataSource.OPEN_LIBRARY, ProviderOutcomeState.SUCCESS, 1),
            listOf(
              edition(
                id = "cat_1",
                isbn13 = "9786555320010",
                publisher = "Editora Gato",
                workTitle = "Vou Te Receitar Um Gato",
                covers = listOf(CoverCandidate("https://cdn.test/slow_cat.jpg", MetadataSource.OPEN_LIBRARY, matchesIsbn = true)),
              )
            ),
          )
        } else {
          SourceAdapterResult(
            SourceQueryStatus(MetadataSource.OPEN_LIBRARY, ProviderOutcomeState.SUCCESS, 1),
            listOf(
              edition(
                id = "lotr_1",
                isbn13 = "9788595084759",
                publisher = "HarperCollins",
                workTitle = "Senhor dos Anéis",
                covers = listOf(CoverCandidate("https://cdn.test/fast_lotr.jpg", MetadataSource.OPEN_LIBRARY, matchesIsbn = true)),
              )
            ),
          )
        }
      }

    val orchestrator = buildOrchestrator(olAdapter = adapter, coverIntelligenceEngine = coverEngine)
    Dispatchers.setMain(testDispatcher)
    val vmStore = androidx.lifecycle.ViewModelStore()
    val vm =
      BookSearchViewModel(
        initialQuery = "",
        orchestrator = orchestrator,
        libraryRepository = buildLibraryRepo(),
        preferencesRepository = ptBrPreferences(),
        draftStore = BibliographicDraftStore(),
        coverIntelligenceEngine = coverEngine,
      )
    val job = launch(testDispatcher) { vm.uiState.collect {} }
    try {
      vm.setQuery("Você te receitar um gato")
      vm.submitSearch()
      delay(40L)
      vm.setQuery("Senhor dos Anéis")
      vm.submitSearch()
      waitUntil { !vm.uiState.value.isSearching && vm.uiState.value.response != null }
      delay(500L)
      shadowOf(Looper.getMainLooper()).idle()

      assertEquals("Senhor dos Anéis", vm.uiState.value.response!!.workGroups.single().canonicalTitle)
      assertEquals("Senhor dos Anéis", vm.uiState.value.response!!.query)
    } finally {
      job.cancel()
      vmStore.clear()
      shadowOf(Looper.getMainLooper()).idle()
      Dispatchers.resetMain()
    }
  }

  // --- Scenarios H–M: Offline Image Validation (Mockups, Screenshots, Collages, Unusual Aspects, Transient Errors) ---

  @Test
  fun scenarioHIJKL_offlineImageValidation_rejectsMockupsScreenshotsCollagesPreservesFlatWhiteAndUnusualAspects() {
    // H1: 3D tilted perspective book mockup -> rejected as "perspective_mockup"
    val mockupRes =
      CoverImageProcessor.analyzeBytes(
        url = "https://cdn.test/mockup.jpg",
        contentType = "image/jpeg",
        bytes = encodeJpeg(renderPerspectiveBookMockup(360, 440)),
      )
    assertFalse("3D perspective book mockup must be rejected", mockupRes.isValidCover)
    assertEquals("perspective_mockup", mockupRes.rejectionReason)

    // H2: Genuine flat book cover on white/off-white background -> preserved valid
    val flatRes =
      CoverImageProcessor.analyzeBytes(
        url = "https://cdn.test/flat_white.jpg",
        contentType = "image/jpeg",
        bytes = encodeJpeg(renderFlatWhiteBackgroundCover(340, 480)),
      )
    assertTrue("Flat white-background cover must stay valid (was ${flatRes.rejectionReason})", flatRes.isValidCover)

    // I: Social/app feed screenshot -> rejected
    val screenshotRes =
      CoverImageProcessor.analyzeBytes(
        url = "https://cdn.test/screen.jpg",
        contentType = "image/jpeg",
        bytes = encodeJpeg(renderAppFeedScreenshot(270, 560)),
      )
    assertFalse("App/social screenshot must be rejected", screenshotRes.isValidCover)
    assertEquals("screenshot_or_collage", screenshotRes.rejectionReason)

    // J: Multi-cell 2x2 photo collage grid -> rejected
    val collageRes =
      CoverImageProcessor.analyzeBytes(
        url = "https://cdn.test/collage.jpg",
        contentType = "image/jpeg",
        bytes = encodeJpeg(renderTexturedCollageGrid(360, 360)),
      )
    assertFalse("Textured multi-panel grid collage must be rejected", collageRes.isValidCover)
    assertEquals("screenshot_or_collage", collageRes.rejectionReason)

    // K: Borderline studio photo with drop-shadow skirt vs clean flat digital cover -> heavy quality penalty
    val studioRes =
      CoverImageProcessor.analyzeBytes(
        url = "https://cdn.test/studio.jpg",
        contentType = "image/jpeg",
        bytes = encodeJpeg(renderFlatStudioPhotoWithShadow(360, 440)),
      )
    val cleanRes =
      CoverImageProcessor.analyzeBytes(
        url = "https://cdn.test/clean.jpg",
        contentType = "image/jpeg",
        bytes = encodeJpeg(renderDetailedCoverArt(360, 440, Color.rgb(28, 72, 118), Color.rgb(232, 188, 78), seed = 91)),
      )
    assertTrue("Clean flat digital cover valid", cleanRes.isValidCover)
    assertTrue(
      "Borderline framed studio photo either rejected or heavily penalized (valid=${studioRes.isValidCover}, penalty=${studioRes.metrics?.compositionPenalty})",
      !studioRes.isValidCover || (studioRes.metrics!!.compositionPenalty >= 20 && studioRes.metrics!!.totalQualityScore < cleanRes.metrics!!.totalQualityScore),
    )

    // L: Legitimate square (1:1) & tall narrow pocket/manga covers preserved valid
    val squareRes =
      CoverImageProcessor.analyzeBytes(
        url = "https://cdn.test/square.jpg",
        contentType = "image/jpeg",
        bytes = encodeJpeg(renderDetailedCoverArt(360, 360, Color.rgb(64, 34, 88), Color.rgb(240, 210, 120), seed = 55)),
      )
    assertTrue("Square hardcover edition must remain valid", squareRes.isValidCover)

    val narrowRes =
      CoverImageProcessor.analyzeBytes(
        url = "https://cdn.test/manga.jpg",
        contentType = "image/jpeg",
        bytes = encodeJpeg(renderDetailedCoverArt(300, 520, Color.rgb(122, 24, 42), Color.rgb(245, 232, 210), seed = 66)),
      )
    assertTrue("Tall pocket/manga edition must remain valid", narrowRes.isValidCover)
  }

  @Test
  fun scenarioM_transientHttpFailure_keepsCandidateAsTransientFallbackWithoutPermanentInvalidation(): Unit = runBlocking {
    val cleanArt = encodeJpeg(renderDetailedCoverArt(280, 420, Color.rgb(32, 82, 112), Color.rgb(230, 186, 86), seed = 77))
    val badBlank = encodeJpeg(renderBlankPlaceholder(240, 360))
    val failFirstCounter = AtomicInteger(0)

    val client =
      OkHttpClient.Builder()
        .addInterceptor { chain ->
          val url = chain.request().url.toString()
          when {
            url.contains("flaky_500") && failFirstCounter.incrementAndGet() == 1 ->
              Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(500)
                .message("Server Error")
                .body("error".toResponseBody("text/plain".toMediaType()))
                .build()
            url.contains("flaky_500") ->
              Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(cleanArt.toResponseBody("image/jpeg".toMediaType()))
                .build()
            url.contains("confirmed_blank") ->
              Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(badBlank.toResponseBody("image/jpeg".toMediaType()))
                .build()
            else ->
              Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(404)
                .message("Not Found")
                .body("".toResponseBody("text/plain".toMediaType()))
                .build()
          }
        }
        .build()

    val coverEngine = CoverIntelligenceEngine(cacheDir = testCacheDir, imageClient = client)
    val group =
      SearchWorkGroup(
        groupId = "wg_transient",
        canonicalTitle = "Livro Resiliente",
        editions =
          listOf(
            edition(
              id = "ed_flaky",
              isbn13 = "9788500007701",
              publisher = "Editora A",
              workTitle = "Livro Resiliente",
              covers = listOf(CoverCandidate("https://cdn.test/flaky_500.jpg", MetadataSource.OPEN_LIBRARY, matchesIsbn = true)),
            ),
            edition(
              id = "ed_blank",
              isbn13 = "9788500007702",
              publisher = "Editora B",
              workTitle = "Livro Resiliente",
              covers = listOf(CoverCandidate("https://cdn.test/confirmed_blank.jpg", MetadataSource.GOOGLE_BOOKS, matchesIsbn = true)),
            ),
          ),
      )

    val validated1 = coverEngine.validateMainCoverForGroup(group)
    val edFlaky1 = validated1.editions.first { it.candidateId == "ed_flaky" }
    val edBlank1 = validated1.editions.first { it.candidateId == "ed_blank" }
    assertEquals(1, edFlaky1.coverCandidates.size)
    assertTrue(edBlank1.coverCandidates.isEmpty())

    val refined2 = coverEngine.refineWorkGroupGalleryCovers(validated1)
    assertEquals(1, refined2.galleryPresentation?.slots?.size)
    assertTrue(refined2.galleryPresentation!!.slots.single().isLevel2Refined)
    assertEquals("https://cdn.test/flaky_500.jpg", refined2.galleryPresentation!!.slots.single().representativeCover.imageUrl)
  }

  // --- Scenarios N–Q: Edition Identity Consolidation & Complex Query Integrity ---

  @Test
  fun scenarioNOPQ_visualClusterConsolidatesIncompleteStubsPreservesRichFieldsAndDistinctIsbns(): Unit = runBlocking {
    val hpArt = encodeJpeg(renderDetailedCoverArt(280, 420, Color.rgb(38, 52, 98), Color.rgb(222, 184, 78), seed = 15))
    val mockup = encodeJpeg(renderPerspectiveBookMockup(360, 420))
    val catArtA = encodeJpeg(renderDetailedCoverArt(280, 420, Color.rgb(220, 146, 62), Color.rgb(38, 42, 58), seed = 81))
    val catArtB = encodeJpeg(renderDetailedCoverArt(280, 420, Color.rgb(46, 98, 86), Color.rgb(238, 224, 186), seed = 82))
    val urlMap =
      mapOf(
        "https://cdn.test/rocco_rich.jpg" to ("image/jpeg" to hpArt),
        "https://cdn.test/rocco_stub.jpg" to ("image/jpeg" to hpArt),
        "https://cdn.test/distinct_uk.jpg" to ("image/jpeg" to hpArt),
        "https://cdn.test/cat_a_gb.jpg" to ("image/jpeg" to catArtA),
        "https://cdn.test/cat_a_ol.jpg" to ("image/jpeg" to catArtA),
        "https://cdn.test/cat_b.jpg" to ("image/jpeg" to catArtB),
        "https://cdn.test/cat_mockup.jpg" to ("image/jpeg" to mockup),
      )
    val coverEngine = CoverIntelligenceEngine(cacheDir = testCacheDir, imageClient = buildClient(urlMap))

    val richRocco =
      edition(
        id = "ed_rich_rocco",
        isbn13 = "9788532530783",
        publisher = "Editora Rocco",
        year = 2017,
        totalPages = 264,
        workTitle = "Harry Potter e a Pedra Filosofal",
        covers = listOf(CoverCandidate("https://cdn.test/rocco_rich.jpg", MetadataSource.GOOGLE_BOOKS, matchesIsbn = true)),
        source = MetadataSource.GOOGLE_BOOKS,
      ).copy(reliabilityScore = 92)
    val incompleteStub =
      edition(
        id = "ed_stub_2017",
        isbn13 = null,
        publisher = "",
        year = 2017,
        totalPages = null,
        workTitle = "Harry Potter e a Pedra Filosofal",
        covers = listOf(CoverCandidate("https://cdn.test/rocco_stub.jpg", MetadataSource.OPEN_LIBRARY, matchesIsbn = false)),
        source = MetadataSource.OPEN_LIBRARY,
      ).copy(reliabilityScore = 44)
    val distinctBloomsbury =
      edition(
        id = "ed_bloomsbury_uk",
        isbn13 = "9780747532699",
        publisher = "Bloomsbury",
        year = 1997,
        totalPages = 223,
        workTitle = "Harry Potter e a Pedra Filosofal",
        covers = listOf(CoverCandidate("https://cdn.test/distinct_uk.jpg", MetadataSource.OPEN_LIBRARY, matchesIsbn = true)),
        source = MetadataSource.OPEN_LIBRARY,
      ).copy(reliabilityScore = 88)

    assertTrue(EditionIdentityEngine.canConsolidateIncompleteDuplicate(richRocco, incompleteStub, sharedValidatedCover = true))
    assertFalse(EditionIdentityEngine.canConsolidateIncompleteDuplicate(richRocco, distinctBloomsbury, sharedValidatedCover = true))

    val hpGroup =
      SearchWorkGroup(
        groupId = "wg_hp_cluster",
        canonicalTitle = "Harry Potter e a Pedra Filosofal",
        editions = listOf(richRocco, incompleteStub, distinctBloomsbury),
      )
    val refinedHp = coverEngine.refineWorkGroupGalleryCovers(hpGroup)
    assertEquals(2, refinedHp.editions.size)
    assertFalse("Incomplete stub must be consolidated cleanly", refinedHp.editions.any { it.candidateId == "ed_stub_2017" })
    val mergedRocco = refinedHp.editions.first { it.candidateId == "ed_rich_rocco" }
    assertEquals("Editora Rocco", mergedRocco.publisher)
    assertEquals("9788532530783", mergedRocco.bestIsbn)
    assertEquals(264, mergedRocco.totalPages)
    assertTrue("Merged edition keeps source provenance from both providers", MetadataSource.OPEN_LIBRARY in mergedRocco.sources)
    assertEquals(1, refinedHp.galleryPresentation?.slots?.size)
    assertEquals(2, refinedHp.galleryPresentation!!.slots.single().editionIds.size)

    // Q: "Você te receitar um gato" end-to-end query with duplicates + mockup + stub
    val catAdapterGb =
      fakeAdapter(MetadataSource.GOOGLE_BOOKS) {
        SourceAdapterResult(
          SourceQueryStatus(MetadataSource.GOOGLE_BOOKS, ProviderOutcomeState.SUCCESS, 2),
          listOf(
            edition(
              id = "cat_rocco",
              isbn13 = "9786555320015",
              publisher = "Editora Planeta",
              year = 2024,
              workTitle = "Vou Te Receitar Um Gato",
              author = "Syou Ishida",
              covers = listOf(CoverCandidate("https://cdn.test/cat_a_gb.jpg", MetadataSource.GOOGLE_BOOKS, matchesIsbn = true)),
              source = MetadataSource.GOOGLE_BOOKS,
            ),
            edition(
              id = "cat_mockup",
              isbn13 = "9786555320022",
              publisher = "Editora Planeta Especial",
              year = 2024,
              workTitle = "Vou Te Receitar Um Gato",
              author = "Syou Ishida",
              covers =
                listOf(
                  CoverCandidate("https://cdn.test/cat_mockup.jpg", MetadataSource.GOOGLE_BOOKS, matchesIsbn = true),
                  CoverCandidate("https://cdn.test/cat_b.jpg", MetadataSource.GOOGLE_BOOKS, matchesIsbn = true),
                ),
              source = MetadataSource.GOOGLE_BOOKS,
            ),
          ),
        )
      }
    val catAdapterOl =
      fakeAdapter(MetadataSource.OPEN_LIBRARY) {
        SourceAdapterResult(
          SourceQueryStatus(MetadataSource.OPEN_LIBRARY, ProviderOutcomeState.SUCCESS, 1),
          listOf(
            edition(
              id = "cat_stub",
              isbn13 = null,
              publisher = "",
              year = 2024,
              workTitle = "Vou Te Receitar Um Gato",
              author = "Syou Ishida",
              covers = listOf(CoverCandidate("https://cdn.test/cat_a_ol.jpg", MetadataSource.OPEN_LIBRARY, matchesIsbn = false)),
              source = MetadataSource.OPEN_LIBRARY,
            )
          ),
        )
      }
    val orch = buildOrchestrator(olAdapter = catAdapterOl, gbAdapter = catAdapterGb, coverIntelligenceEngine = coverEngine)
    val catFinal = orch.searchProgressive("Você te receitar um gato", "pt-BR").toList().last()
    val catGroup = catFinal.workGroups.single()
    val catSlots = catGroup.galleryPresentation?.slots.orEmpty()
    val slotUrls = catSlots.map { it.representativeCover.imageUrl }
    val edSummaries = catGroup.editions.map { "${it.candidateId}:${it.publisher}:${it.coverCandidates.map { c -> c.imageUrl }}" }
    assertEquals("Duplicate cat_a + stub deduplicated & mockup replaced by cat_b => 2 clean slots, got slots=$slotUrls editions=$edSummaries", 2, catSlots.size)
    assertTrue(catSlots.none { it.representativeCover.imageUrl.contains("cat_mockup") })
    assertEquals(2, catGroup.editions.size)
  }

  // --- Scenarios R–T: Compose UI Vertical Alignment, Loading Guard & Per-Card Refinement Spinner ---

  @Test
  fun scenarioRST_composeUi_verticallyCentersCoversAndShowsLoadingOrRefiningSpinners(): Unit = runBlocking {
    val portraitEd =
      edition(
        id = "align_portrait",
        isbn13 = "9788500001001",
        publisher = "Editora Alta",
        year = 2020,
        workTitle = "O Grande Romance Clássico Com Título Muito Longo Que Quebra Em Três Linhas Visíveis",
        author = "Autor Principal Renomado, Segundo Autor Colaborador",
        totalPages = 620,
        covers = listOf(CoverCandidate("https://cdn.test/portrait.jpg", MetadataSource.OPEN_LIBRARY, matchesIsbn = true)),
      )
    val squareEd =
      edition(
        id = "align_square",
        isbn13 = "9788500001002",
        publisher = "Editora Quadrada",
        year = 2021,
        workTitle = portraitEd.workTitle,
        author = portraitEd.primaryAuthorsText,
        totalPages = 140,
        covers = listOf(CoverCandidate("https://cdn.test/square.jpg", MetadataSource.GOOGLE_BOOKS, matchesIsbn = true)),
      )
    val shortEd =
      edition(
        id = "align_short",
        isbn13 = "9788500001003",
        publisher = "Editora Média",
        year = 2022,
        workTitle = portraitEd.workTitle,
        author = portraitEd.primaryAuthorsText,
        totalPages = 280,
        covers = listOf(CoverCandidate("https://cdn.test/short.jpg", MetadataSource.OPEN_LIBRARY, matchesIsbn = true)),
      )

    val mainGroup =
      SearchWorkGroup(
        groupId = "wg_align_main",
        canonicalTitle = portraitEd.workTitle,
        editions = listOf(portraitEd, squareEd, shortEd),
        galleryPresentation = CoverRanker.buildLevel1GalleryPresentation(listOf(portraitEd, squareEd, shortEd)),
      )
    val refiningDeferredGroup =
      SearchWorkGroup(
        groupId = "wg_align_deferred",
        canonicalTitle = "Segunda Obra Pendente",
        editions = listOf(squareEd.copy(candidateId = "def_ed", workTitle = "Segunda Obra Pendente")),
      )

    var screenState by androidx.compose.runtime.mutableStateOf(
      BookSearchUiState(
        query = "Romance",
        isSearching = true,
        hasSearched = false,
        response = null,
      )
    )

    // T1: Loading state stays visible cleanly with zero cards while initial curated response is pending
    composeTestRule.setContent {
      CompositionLocalProvider(LocalAppLanguage provides AppLanguage.PORTUGUESE_BR) {
        DipeLibrisTheme {
          BookSearchScreen(
            uiState = screenState,
            widthClass = WindowWidthClass.COMPACT,
            onQueryChange = {},
            onSubmitSearch = {},
            onExpandSecondarySources = {},
            onOpenScanner = {},
            onManualCatalog = {},
            onToggleGroupExpanded = {},
            onLoadMoreEditions = {},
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
    composeTestRule.onNodeWithTag("search_loading_indicator").assertIsDisplayed()
    assertEquals(0, composeTestRule.onAllNodesWithTag("search_work_card_0").fetchSemanticsNodes().size)

    // R + S + T2: Vertical center alignment inside Work Card and Gallery Row + per-card refining spinner
    screenState =
      BookSearchUiState(
        query = "Romance",
        isSearching = false,
        hasSearched = true,
        expandedGroupIds = setOf("wg_align_main"),
        refiningGroupIds = setOf("wg_align_deferred"),
        response =
          HybridSearchResponse(
            query = "Romance",
            isIsbnQuery = false,
            isFromCache = false,
            isOffline = false,
            workGroups = listOf(mainGroup, refiningDeferredGroup),
          ),
      )
    composeTestRule.waitForIdle()

    val cardBounds = composeTestRule.onNodeWithTag("search_work_card_0", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val coverBounds = composeTestRule.onNodeWithTag("search_work_cover_0", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val cardCenterY = (cardBounds.top + cardBounds.bottom) / 2f
    val coverCenterY = (coverBounds.top + coverBounds.bottom) / 2f
    assertTrue(
      "Work header cover must be vertically centered in row (cardCenter=$cardCenterY vs coverCenter=$coverCenterY)",
      abs(coverCenterY - cardCenterY) <= 18f,
    )

    val tile0Bounds = composeTestRule.onNodeWithTag("search_edition_select_0_0", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val tile1Bounds = composeTestRule.onNodeWithTag("search_edition_select_0_1", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val tile2Bounds = composeTestRule.onNodeWithTag("search_edition_select_0_2", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val cy0 = (tile0Bounds.top + tile0Bounds.bottom) / 2f
    val cy1 = (tile1Bounds.top + tile1Bounds.bottom) / 2f
    val cy2 = (tile2Bounds.top + tile2Bounds.bottom) / 2f
    assertTrue("Gallery tiles must align on horizontal center Y ($cy0, $cy1, $cy2)", abs(cy0 - cy1) <= 4f && abs(cy1 - cy2) <= 4f)

    composeTestRule.onNodeWithTag("book_search_screen")
      .performScrollToNode(androidx.compose.ui.test.hasTestTag("search_work_card_1"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("search_work_refining_1", useUnmergedTree = true).assertIsDisplayed()
    assertEquals(0, composeTestRule.onAllNodesWithTag("search_edition_select_1_0", useUnmergedTree = true).fetchSemanticsNodes().size)
  }

  // --- Helpers & Realistic Synthetic Bitmap / Pipeline Fixtures ---

  private suspend fun waitUntil(maxAttempts: Int = 100, condition: () -> Boolean) {
    repeat(maxAttempts) {
      shadowOf(Looper.getMainLooper()).idle()
      if (condition()) return
      delay(35L)
    }
    shadowOf(Looper.getMainLooper()).idle()
    assertTrue("Timed out waiting for Stage 1.3 async condition", condition())
  }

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

  private fun ptBrPreferences(): PreferencesRepository =
    object : PreferencesRepository {
      override val preferences: Flow<UserPreferences> = flowOf(UserPreferences(language = AppLanguage.PORTUGUESE_BR))
      override suspend fun setLanguage(language: AppLanguage) {}
      override suspend fun setThemeMode(themeMode: com.example.core.model.AppThemeMode) {}
      override suspend fun setTypographyPreset(preset: com.example.core.model.TypographyPreset) {}
      override suspend fun setDefaultLibraryViewMode(viewMode: com.example.core.model.LibraryViewMode) {}
      override suspend fun setReduceMotion(reduceMotion: Boolean) {}
      override suspend fun setReaderIdentity(name: String, bio: String) {}
    }

  private fun buildOrchestrator(
    olAdapter: BibliographicSourceAdapter = emptyAdapter(MetadataSource.OPEN_LIBRARY),
    gbAdapter: BibliographicSourceAdapter = emptyAdapter(MetadataSource.GOOGLE_BOOKS),
    coverIntelligenceEngine: CoverIntelligenceEngine? = null,
  ): HybridSearchOrchestrator =
    HybridSearchOrchestrator(
      openLibraryAdapter = olAdapter,
      googleBooksAdapter = gbAdapter,
      crossrefAdapter = emptyAdapter(MetadataSource.CROSSREF),
      wikidataAdapter = emptyAdapter(MetadataSource.WIKIDATA),
      brasilApiAdapter = emptyAdapter(MetadataSource.BRASIL_API),
      appleBooksAdapter = emptyAdapter(MetadataSource.APPLE_BOOKS),
      connectivityChecker = object : ConnectivityChecker { override fun isOnline(): Boolean = true },
      searchCacheDao = db.searchCacheDao(),
      editionDao = db.editionDao(),
      bookDao = db.bookDao(),
      libraryRepository = buildLibraryRepo(),
      coverIntelligenceEngine = coverIntelligenceEngine,
    )

  private fun emptyAdapter(src: MetadataSource): BibliographicSourceAdapter =
    fakeAdapter(src) { SourceAdapterResult(SourceQueryStatus(src, ProviderOutcomeState.EMPTY)) }

  private fun fakeAdapter(
    src: MetadataSource,
    block: suspend (AdapterSearchRequest) -> SourceAdapterResult,
  ): BibliographicSourceAdapter =
    object : BibliographicSourceAdapter {
      override val source: MetadataSource = src
      override suspend fun searchByIsbn(isbn13: String?, isbn10: String?, rawIsbn: String) =
        SourceAdapterResult(SourceQueryStatus(src, ProviderOutcomeState.EMPTY))
      override suspend fun searchByQuery(query: String) =
        block(
          AdapterSearchRequest(
            rawQuery = query,
            parsedIntent = com.example.core.bibliographic.domain.QueryIntentParser.parse(query),
            page = 1,
          )
        )
      override suspend fun searchPaginated(request: AdapterSearchRequest) =
        if (request.page == 1) block(request)
        else SourceAdapterResult(SourceQueryStatus(src, ProviderOutcomeState.EMPTY))
    }

  private fun edition(
    id: String,
    isbn13: String?,
    publisher: String,
    year: Int? = 2017,
    totalPages: Int? = 250,
    workTitle: String,
    author: String = "J. K. Rowling",
    covers: List<CoverCandidate> = emptyList(),
    source: MetadataSource = MetadataSource.OPEN_LIBRARY,
  ): SearchEditionCandidate =
    SearchEditionCandidate(
      candidateId = id,
      workTitle = workTitle,
      contributors = listOf(CandidateContributor(author, ContributorRole.AUTHOR)),
      publisher = publisher.ifBlank { null },
      publicationYear = year,
      totalPages = totalPages,
      isbn13 = isbn13,
      language = "pt",
      canonicalLanguageTag = "pt-br",
      languageTierRank = LanguageTier.PT_BR.rank,
      languageConfidenceName = LanguageConfidence.CONFIRMED.name,
      coverCandidates = covers,
      sources = listOf(source),
    )

  private fun buildClient(
    urlMap: Map<String, Pair<String, ByteArray>>,
    perRequestDelayMs: Long = 0L,
  ): OkHttpClient =
    OkHttpClient.Builder()
      .addInterceptor { chain ->
        if (perRequestDelayMs > 0L) Thread.sleep(perRequestDelayMs)
        val url = chain.request().url.toString()
        val entry = urlMap[url]
        if (entry != null) {
          Response.Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .header("Content-Type", entry.first)
            .body(entry.second.toResponseBody(entry.first.toMediaType()))
            .build()
        } else {
          Response.Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_1_1)
            .code(404)
            .message("Not Found")
            .body("".toResponseBody("text/plain".toMediaType()))
            .build()
        }
      }
      .build()

  private fun encodeJpeg(bmp: Bitmap): ByteArray {
    val baos = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.JPEG, 92, baos)
    bmp.recycle()
    return baos.toByteArray()
  }

  private fun renderDetailedCoverArt(
    w: Int,
    h: Int,
    primaryColor: Int,
    accentColor: Int,
    seed: Int,
  ): Bitmap {
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), primaryColor, Color.DKGRAY, Shader.TileMode.CLAMP)
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
    p.shader = null
    p.color = accentColor
    c.drawCircle(w * (0.35f + (seed % 3) * 0.14f), h * 0.54f, w * 0.24f, p)
    p.color = Color.WHITE
    p.textSize = w * 0.11f
    c.drawText("DIPE $seed", w * 0.14f, h * 0.22f, p)
    p.textSize = w * 0.065f
    c.drawText("EDIÇÃO ESPECIAL", w * 0.14f, h * 0.86f, p)
    return bmp
  }

  private fun renderBlankPlaceholder(w: Int, h: Int): Bitmap {
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(Color.rgb(244, 244, 240))
    val p = Paint().apply { color = Color.rgb(220, 220, 215); style = Paint.Style.STROKE; strokeWidth = 3f }
    c.drawRect(12f, 12f, w - 12f, h - 12f, p)
    return bmp
  }

  private fun renderPerspectiveBookMockup(w: Int, h: Int): Bitmap {
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(Color.rgb(245, 245, 243))
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val spine =
      Path().apply {
        moveTo(w * 0.16f, h * 0.16f)
        lineTo(w * 0.25f, h * 0.12f)
        lineTo(w * 0.25f, h * 0.84f)
        lineTo(w * 0.16f, h * 0.78f)
        close()
      }
    p.color = Color.rgb(28, 34, 48)
    c.drawPath(spine, p)

    val face =
      Path().apply {
        moveTo(w * 0.25f, h * 0.12f)
        lineTo(w * 0.84f, h * 0.20f)
        lineTo(w * 0.84f, h * 0.76f)
        lineTo(w * 0.25f, h * 0.84f)
        close()
      }
    p.color = Color.rgb(52, 92, 146)
    c.drawPath(face, p)
    p.color = Color.rgb(230, 186, 82)
    c.drawCircle(w * 0.54f, h * 0.48f, w * 0.12f, p)
    p.color = Color.rgb(210, 210, 206)
    c.drawRect(w * 0.22f, h * 0.85f, w * 0.82f, h * 0.90f, p)
    return bmp
  }

  private fun renderFlatStudioPhotoWithShadow(w: Int, h: Int): Bitmap {
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(Color.rgb(246, 246, 246))
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.color = Color.rgb(40, 82, 124)
    c.drawRect(w * 0.16f, h * 0.12f, w * 0.84f, h * 0.82f, p)
    p.color = Color.rgb(235, 198, 92)
    c.drawCircle(w * 0.50f, h * 0.46f, w * 0.18f, p)
    p.color = Color.rgb(200, 200, 200)
    c.drawRect(w * 0.18f, h * 0.82f, w * 0.82f, h * 0.87f, p)
    return bmp
  }

  private fun renderFlatWhiteBackgroundCover(w: Int, h: Int): Bitmap {
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(Color.WHITE)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.color = Color.rgb(186, 46, 52)
    c.drawCircle(w * 0.50f, h * 0.50f, w * 0.28f, p)
    p.color = Color.rgb(22, 24, 30)
    p.textSize = w * 0.11f
    c.drawText("A ILHA", w * 0.18f, h * 0.20f, p)
    c.drawText("ROMANCE", w * 0.20f, h * 0.88f, p)
    return bmp
  }

  private fun renderAppFeedScreenshot(w: Int, h: Int): Bitmap {
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(Color.rgb(252, 252, 252))
    val p = Paint()
    p.color = Color.rgb(245, 245, 247)
    c.drawRect(0f, 0f, w.toFloat(), h * 0.12f, p)
    p.color = Color.rgb(185, 185, 190)
    c.drawRect(0f, h * 0.12f, w.toFloat(), h * 0.12f + 2f, p)
    val divYs = listOf(0.28f, 0.45f, 0.62f, 0.78f)
    for (frac in divYs) {
      c.drawRect(0f, h * frac, w.toFloat(), h * frac + 2f, p)
    }
    p.color = Color.rgb(40, 96, 178)
    c.drawCircle(w * 0.22f, h * 0.36f, w * 0.08f, p)
    p.color = Color.rgb(192, 68, 52)
    c.drawCircle(w * 0.22f, h * 0.53f, w * 0.08f, p)
    p.color = Color.rgb(244, 244, 246)
    c.drawRect(0f, h * 0.89f, w.toFloat(), h.toFloat(), p)
    p.color = Color.rgb(180, 180, 185)
    c.drawRect(0f, h * 0.89f - 2f, w.toFloat(), h * 0.89f, p)
    return bmp
  }

  private fun renderTexturedCollageGrid(w: Int, h: Int): Bitmap {
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(Color.WHITE)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val cellColors = listOf(Color.rgb(212, 62, 54), Color.rgb(42, 118, 176), Color.rgb(48, 138, 86), Color.rgb(168, 84, 152))
    val rects =
      listOf(
        listOf(10f, 10f, w * 0.47f, h * 0.47f),
        listOf(w * 0.53f, 10f, w - 10f, h * 0.47f),
        listOf(10f, h * 0.53f, w * 0.47f, h - 10f),
        listOf(w * 0.53f, h * 0.53f, w - 10f, h - 10f),
      )
    rects.forEachIndexed { idx, r ->
      p.color = cellColors[idx]
      c.drawRect(r[0], r[1], r[2], r[3], p)
      p.color = Color.WHITE
      c.drawCircle((r[0] + r[2]) / 2f, (r[1] + r[3]) / 2f, w * 0.09f, p)
      p.color = Color.DKGRAY
      c.drawRect(r[0] + 12f, r[3] - 26f, r[2] - 12f, r[3] - 10f, p)
    }
    return bmp
  }
}
