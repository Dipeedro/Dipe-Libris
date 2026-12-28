package com.example.feature.home

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.WindowWidthClass
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.ArchiveSnapshot
import com.example.core.model.BookCopy
import com.example.core.model.CatalogBook
import com.example.core.model.Edition
import com.example.core.model.ReadingStatus
import com.example.core.model.Work
import com.example.feature.library.SharedCoverGridRestore
import com.example.feature.library.SharedCoverOrigin
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Marco 4C: the Home featured highlight validates a HOME return restore
 * (identity + retained primary edition), reports it applied, then
 * reports the real artwork bounds re-measured where the highlight is.
 * A changed/absent featured book, a switched edition or a Fit artwork
 * outside the 2:3 Crop contract reports unavailable instead, so the
 * overlay falls back cleanly and never flies to another book. The
 * entrance cascade is suppressed at the landing and does not replay
 * when the restore clears.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h915dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeSharedCoverReturnTest {

  @get:Rule val composeTestRule = createComposeRule()

  private fun ptContext(): Context =
    LocaleManager.createLocalizedContext(
      ApplicationProvider.getApplicationContext(),
      AppLanguage.PORTUGUESE_BR,
    )

  private fun featuredBook(
    workId: Long = 1L,
    editionId: Long = 10L,
    coverUri: String? = null,
  ): CatalogBook =
    CatalogBook(
      work =
        Work(
          id = workId,
          title = "Dom Casmurro",
          author = "Machado de Assis",
          status = ReadingStatus.READING,
        ),
      primaryEdition =
        Edition(
          id = editionId,
          workId = workId,
          totalPages = 320,
          publicationYear = 2021,
          isPrimary = true,
          coverUri = coverUri,
        ),
      primaryCopy = BookCopy(id = 20L, editionId = editionId, currentPage = 144),
      activeSessionId = 100L,
      activeProgressPercent = 45f,
      activeCurrentPage = 144,
      activeTotalPages = 320,
    )

  private fun homeRestore(
    generation: Long = 42L,
    workId: Long = 1L,
    editionId: Long? = 10L,
  ): SharedCoverGridRestore =
    SharedCoverGridRestore(
      generation = generation,
      workId = workId,
      editionId = editionId,
      itemIndex = 0,
      firstVisibleItemIndex = 0,
      firstVisibleItemScrollOffset = 0,
      origin = SharedCoverOrigin.HOME,
    )

  private class Recorder {
    val events = mutableListOf<String>()
    val bounds = mutableListOf<Triple<Long, Long?, Rect>>()
    val restored = mutableListOf<Long>()
    val unavailable = mutableListOf<Long>()
  }

  private fun setHome(
    uiState: HomeUiState,
    restore: SharedCoverGridRestore?,
    recorder: Recorder,
    widthClass: WindowWidthClass = WindowWidthClass.COMPACT,
    onOpenBook: (Long) -> Unit = {},
    onOpenFeaturedBook: (CatalogBook, Rect) -> Unit = { _, _ -> },
  ) {
    composeTestRule.setContent {
      val localized = remember { ptContext() }
      CompositionLocalProvider(
        LocalContext provides localized,
        LocalConfiguration provides localized.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(userReduceMotion = false) {
          HomeScreen(
            uiState = uiState,
            widthClass = widthClass,
            onOpenBook = onOpenBook,
            onOpenFeaturedBook = onOpenFeaturedBook,
            sharedCoverHiddenWorkId = restore?.workId,
            sharedCoverReturnRestore = restore,
            onSharedCoverReturnCardBounds = { workId, editionId, bounds ->
              recorder.events.add("bounds")
              recorder.bounds.add(Triple(workId, editionId, bounds))
            },
            onSharedCoverReturnRestored = { generation ->
              recorder.events.add("restored")
              recorder.restored.add(generation)
            },
            onSharedCoverReturnUnavailable = { generation ->
              recorder.events.add("unavailable")
              recorder.unavailable.add(generation)
            },
          )
        }
      }
    }
  }

  private fun loadedState(book: CatalogBook?): HomeUiState =
    HomeUiState(
      currentlyReading = listOfNotNull(book),
      featuredBook = book,
      snapshot = ArchiveSnapshot(readingCount = if (book == null) 0 else 1),
      isLoading = false,
    )

  @Test
  fun matchingFeaturedReportsRestoredThenRealArtworkBounds() {
    val recorder = Recorder()
    setHome(loadedState(featuredBook()), homeRestore(), recorder)
    composeTestRule.runOnIdle {
      assertEquals(listOf(42L), recorder.restored)
      assertTrue(recorder.unavailable.isEmpty())
      assertTrue("expected artwork bounds, got none", recorder.bounds.isNotEmpty())
      // Restored is reported before any bounds: the controller rejects
      // bounds measured before the restore is applied.
      assertEquals("restored", recorder.events.first())
      val (workId, editionId, bounds) = recorder.bounds.last()
      assertEquals(1L, workId)
      assertEquals(10L, editionId)
      assertTrue(bounds.width > 0f && bounds.height > 0f)
      // Artwork only, 2:3 Crop contract, not the whole showcase block.
      assertEquals(2f / 3f, bounds.width / bounds.height, 0.01f)
    }
    val blockWidth =
      composeTestRule.onNodeWithTag("home_featured_book_area").getBoundsInRoot().let { it.right - it.left }
    composeTestRule.runOnIdle {
      val bounds = recorder.bounds.last().third
      // xxhdpi: bounds are px, the block width is dp.
      assertTrue(
        "artwork ${bounds.width / 3f}dp must be narrower than the block $blockWidth",
        bounds.width / 3f < blockWidth.value,
      )
    }
  }

  @Test
  fun cascadeIsSuppressedAtLandingAndDoesNotReplayWhenRestoreClears() {
    val recorder = Recorder()
    var normalOpens = 0
    var sharedOpens = 0
    var restore by mutableStateOf<SharedCoverGridRestore?>(homeRestore())
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      val localized = remember { ptContext() }
      CompositionLocalProvider(
        LocalContext provides localized,
        LocalConfiguration provides localized.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(userReduceMotion = false) {
          HomeScreen(
            uiState = loadedState(featuredBook()),
            widthClass = WindowWidthClass.COMPACT,
            onOpenBook = { normalOpens++ },
            onOpenFeaturedBook = { _, _ -> sharedOpens++ },
            sharedCoverHiddenWorkId = restore?.workId,
            sharedCoverReturnRestore = restore,
            onSharedCoverReturnCardBounds = { _, _, _ -> },
            onSharedCoverReturnRestored = { recorder.restored.add(it) },
            onSharedCoverReturnUnavailable = { recorder.unavailable.add(it) },
          )
        }
      }
    }
    // No clock advance: a replaying cascade would still be running and
    // the settled gate would route this tap to the normal opening. The
    // suppressed cascade is settled from the first frame.
    composeTestRule.onNodeWithTag("home_featured_book_area").performClick()
    composeTestRule.runOnIdle {
      assertEquals(listOf(42L), recorder.restored)
      assertEquals(0, normalOpens)
      assertEquals(1, sharedOpens)
    }
    // Landing clears the restore; the cascade must not replay then.
    composeTestRule.runOnIdle { restore = null }
    composeTestRule.onNodeWithTag("home_featured_book_area").performClick()
    composeTestRule.runOnIdle {
      assertEquals(0, normalOpens)
      assertEquals(2, sharedOpens)
    }
  }

  @Test
  fun changedFeaturedReportsUnavailableAndNeverBounds() {
    val recorder = Recorder()
    // The featured book changed while in the detail (e.g. it was
    // finished there): never fly to the different highlight.
    setHome(loadedState(featuredBook(workId = 2L, editionId = 20L)), homeRestore(), recorder)
    composeTestRule.runOnIdle {
      assertEquals(listOf(42L), recorder.unavailable)
      assertTrue(recorder.restored.isEmpty())
      assertTrue(recorder.bounds.isEmpty())
    }
  }

  @Test
  fun absentFeaturedReportsUnavailable() {
    val recorder = Recorder()
    setHome(loadedState(null), homeRestore(), recorder)
    composeTestRule.runOnIdle {
      assertEquals(listOf(42L), recorder.unavailable)
      assertTrue(recorder.restored.isEmpty())
      assertTrue(recorder.bounds.isEmpty())
    }
  }

  @Test
  fun switchedPrimaryEditionReportsUnavailableAndNeverBounds() {
    val recorder = Recorder()
    setHome(loadedState(featuredBook(editionId = 99L)), homeRestore(), recorder)
    composeTestRule.runOnIdle {
      assertEquals(listOf(42L), recorder.unavailable)
      assertTrue(recorder.restored.isEmpty())
      assertTrue(recorder.bounds.isEmpty())
    }
  }

  @Test
  fun loadingWaitsInsteadOfReportingUnavailable() {
    val recorder = Recorder()
    var uiState by
      mutableStateOf(HomeUiState(currentlyReading = emptyList(), isLoading = true))
    composeTestRule.setContent {
      val localized = remember { ptContext() }
      CompositionLocalProvider(
        LocalContext provides localized,
        LocalConfiguration provides localized.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(userReduceMotion = false) {
          HomeScreen(
            uiState = uiState,
            widthClass = WindowWidthClass.COMPACT,
            onOpenBook = {},
            sharedCoverHiddenWorkId = 1L,
            sharedCoverReturnRestore = homeRestore(),
            onSharedCoverReturnCardBounds = { workId, editionId, bounds ->
              recorder.bounds.add(Triple(workId, editionId, bounds))
            },
            onSharedCoverReturnRestored = { recorder.restored.add(it) },
            onSharedCoverReturnUnavailable = { recorder.unavailable.add(it) },
          )
        }
      }
    }
    composeTestRule.runOnIdle {
      // Still loading is not proof the highlight is gone.
      assertTrue(recorder.unavailable.isEmpty())
      assertTrue(recorder.restored.isEmpty())
    }
    composeTestRule.runOnIdle { uiState = loadedState(featuredBook()) }
    composeTestRule.runOnIdle {
      assertTrue(recorder.unavailable.isEmpty())
      assertEquals(listOf(42L), recorder.restored)
      assertTrue(recorder.bounds.isNotEmpty())
    }
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w915dp-h412dp-land-xxhdpi")
  fun sideBySideFitArtworkOutsideTwoThreeReportsUnavailable() {
    // A square photographic cover in the side-by-side Fit layout: the
    // artwork box leaves the 2:3 Crop contract, so the return must fall
    // back instead of landing re-cropped.
    val context = ApplicationProvider.getApplicationContext<Context>()
    val file = File(context.cacheDir, "marco4c-square-cover.png")
    val bitmap = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888)
    bitmap.eraseColor(android.graphics.Color.rgb(120, 40, 40))
    FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    bitmap.recycle()

    val recorder = Recorder()
    setHome(
      loadedState(featuredBook(coverUri = file.absolutePath)),
      homeRestore(),
      recorder,
      widthClass = WindowWidthClass.EXPANDED,
    )
    try {
      composeTestRule.waitUntil(timeoutMillis = 30_000) { recorder.unavailable.isNotEmpty() }
    } catch (timeout: androidx.compose.ui.test.ComposeTimeoutException) {
      // Fall through to the assertion below, which dumps the recorder.
    }
    composeTestRule.runOnIdle {
      assertEquals("bounds=${recorder.bounds} restored=${recorder.restored}", listOf(42L), recorder.unavailable)
      // The placeholder artwork may report compatible bounds before the
      // photo loads; bounds outside the 2:3 contract never may.
      assertTrue(
        "Fit bounds outside 2:3 must never be reported, got ${recorder.bounds}",
        recorder.bounds.all { (_, _, bounds) ->
          kotlin.math.abs(bounds.width / bounds.height - 2f / 3f) < 0.03f
        },
      )
    }
  }
}
