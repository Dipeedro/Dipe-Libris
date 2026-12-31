package com.example.feature.author

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.WindowWidthClass
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import coil.Coil
import coil.ImageLoader
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import org.robolectric.annotation.GraphicsMode

/**
 * Marco 5B.3 P1 presentation continuity: the monogram stays stable while
 * the photograph is unavailable, the credit space is reserved before the
 * photograph displays so nothing shifts when it appears, credit belongs
 * only to the displayed photograph, and an already displayed photograph
 * does not replay the fade when the block is composed again.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h915dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AuthorPhotoContinuityMarco5B3Test {

  @get:Rule val composeTestRule = createComposeRule()

  @OptIn(ExperimentalCoroutinesApi::class)
  @Before
  fun installTestImageLoader() {
    AuthorPhotoDisplayMemory.clear()
    val context = ApplicationProvider.getApplicationContext<Context>()
    Coil.setImageLoader(
      ImageLoader.Builder(context)
        .allowHardware(false)
        .dispatcher(Dispatchers.Unconfined)
        .build()
    )
  }

  @After
  fun resetImageLoader() {
    AuthorPhotoDisplayMemory.clear()
    Coil.reset()
  }

  private fun ptContext(): Context {
    val base = ApplicationProvider.getApplicationContext<Context>()
    return LocaleManager.createLocalizedContext(base, AppLanguage.PORTUGUESE_BR)
  }

  private fun validJpeg(name: String): File {
    val file = File.createTempFile(name, ".jpg")
    val bitmap = Bitmap.createBitmap(80, 100, Bitmap.Config.ARGB_8888)
    bitmap.eraseColor(android.graphics.Color.rgb(80, 60, 40))
    file.outputStream().use { output ->
      check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output))
    }
    bitmap.recycle()
    return file
  }

  private fun presentation(model: Any) =
    AuthorPresentation(
      contributorId = 13,
      name = "J. K. Rowling",
      identityState = "CONFIRMED_EXTERNAL",
      occupations = listOf("escritora"),
      photos =
        listOf(
          AuthorPhotoOption(
            stableId = "wikimedia-commons:J. K. Rowling 2010.jpg",
            model = model,
            attribution = "Daniel Ogren",
            artist = "Daniel Ogren",
            license = "CC BY 2.0",
            licenseUrl = "https://creativecommons.org/licenses/by/2.0/",
            sourceLabel = "wikimedia-commons",
          )
        ),
    )

  private fun photoOption(
    stableId: String,
    model: Any,
    attribution: String = "Daniel Ogren",
    license: String = "CC BY 2.0",
  ) =
    AuthorPhotoOption(
      stableId = stableId,
      model = model,
      attribution = attribution,
      artist = attribution,
      license = license,
      licenseUrl = "https://creativecommons.org/licenses/by/2.0/",
      sourceLabel = "wikimedia-commons",
    )

  private fun presentationWith(
    photos: List<AuthorPhotoOption>,
    occupations: List<String> = listOf("escritora"),
  ) =
    AuthorPresentation(
      contributorId = 13,
      name = "J. K. Rowling",
      identityState = "CONFIRMED_EXTERNAL",
      occupations = occupations,
      photos = photos,
    )

  @Test
  fun creditSpaceReservedBeforePhotoDisplaysWithoutShift() {
    val ctx = ptContext()
    val corrupt = File.createTempFile("rowling-corrupt", ".jpg").apply {
      writeText("not-an-image")
    }
    val valid = validJpeg("rowling-valid")
    var current by mutableStateOf(presentation(corrupt))
    try {
      composeTestRule.setContent {
        CompositionLocalProvider(
          LocalContext provides ctx,
          LocalConfiguration provides ctx.resources.configuration,
          LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
        ) {
          DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
            CompactAuthorBlock(
              presentation = current,
              onClick = {},
              centered = true,
              testTag = "compact_author_block",
            )
          }
        }
      }
      composeTestRule.waitForIdle()
      // Photograph unavailable: monogram stable, no visible or announced
      // credit, but the credit line height is already reserved.
      composeTestRule
        .onNodeWithTag("compact_author_block_photo_monogram", useUnmergedTree = true)
        .assertIsDisplayed()
      composeTestRule
        .onNodeWithTag("compact_author_block_photo_credit", useUnmergedTree = true)
        .assertDoesNotExist()
      composeTestRule.onNodeWithText("Daniel Ogren · CC BY 2.0 · Wikimedia Commons")
        .assertDoesNotExist()
      val heightBefore =
        composeTestRule.onNodeWithTag("compact_author_block")
          .fetchSemanticsNode().boundsInRoot.height

      current = presentation(valid)
      composeTestRule.waitUntil(timeoutMillis = 10_000) {
        composeTestRule
          .onAllNodesWithTag("compact_author_block_photo_credit", useUnmergedTree = true)
          .fetchSemanticsNodes().isNotEmpty()
      }
      composeTestRule.mainClock.advanceTimeBy(500)
      composeTestRule.waitForIdle()
      composeTestRule
        .onNodeWithTag("compact_author_block_photo_image", useUnmergedTree = true)
        .assertIsDisplayed()
      composeTestRule.onNodeWithText("Daniel Ogren · CC BY 2.0 · Wikimedia Commons")
        .assertIsDisplayed()
      val heightAfter =
        composeTestRule.onNodeWithTag("compact_author_block")
          .fetchSemanticsNode().boundsInRoot.height
      assertEquals(heightBefore, heightAfter, 1f)
    } finally {
      corrupt.delete()
      valid.delete()
    }
  }

  @Test
  fun alreadyDisplayedPhotoDoesNotReplayFade() {
    val ctx = ptContext()
    val valid = validJpeg("rowling-valid")
    val corrupt = File.createTempFile("rowling-corrupt", ".jpg").apply {
      writeText("not-an-image")
    }
    var current by mutableStateOf(presentation(valid))
    try {
      composeTestRule.setContent {
        CompositionLocalProvider(
          LocalContext provides ctx,
          LocalConfiguration provides ctx.resources.configuration,
          LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
        ) {
          DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
            CompactAuthorBlock(
              presentation = current,
              onClick = {},
              centered = true,
              testTag = "compact_author_block",
            )
          }
        }
      }
      composeTestRule.waitUntil(timeoutMillis = 10_000) {
        composeTestRule
          .onAllNodesWithTag("compact_author_block_photo_image", useUnmergedTree = true)
          .fetchSemanticsNodes().isNotEmpty()
      }
      composeTestRule.mainClock.advanceTimeBy(500)
      composeTestRule.waitForIdle()

      // Leave and return to the same photograph with the clock frozen:
      // the image is composed at full opacity immediately, so the
      // monogram never reappears underneath a replayed fade.
      current = presentation(corrupt)
      composeTestRule.waitForIdle()
      composeTestRule.mainClock.autoAdvance = false
      current = presentation(valid)
      // Let the painter reach success within a few frames, well inside
      // the 180 ms fade window: a replayed fade would still be running
      // and the monogram would still be composed underneath.
      for (frame in 0 until 10) {
        composeTestRule.mainClock.advanceTimeByFrame()
        if (
          composeTestRule
            .onAllNodesWithTag("compact_author_block_photo_image", useUnmergedTree = true)
            .fetchSemanticsNodes().isNotEmpty()
        ) {
          break
        }
      }
      composeTestRule
        .onNodeWithTag("compact_author_block_photo_image", useUnmergedTree = true)
        .assertIsDisplayed()
      composeTestRule
        .onNodeWithTag("compact_author_block_photo_monogram", useUnmergedTree = true)
        .assertDoesNotExist()
      composeTestRule.mainClock.autoAdvance = true
    } finally {
      valid.delete()
      corrupt.delete()
    }
  }

  @Test
  fun reservedCreditOptionsAreEveryEligibleCreditOrEmpty() {
    val noCredit =
      AuthorPresentation(
        contributorId = 1,
        name = "Sem Foto",
        identityState = "CONFIRMED_EXTERNAL",
        photos =
          listOf(
            AuthorPhotoOption(
              stableId = "openlibrary:1",
              model = "https://example.invalid/1.jpg",
              license = "not-provided-by-api",
            )
          ),
      )
    assertTrue(noCredit.reservedCreditOptions().isEmpty())

    val withCredits =
      noCredit.copy(
        photos =
          listOf(
            AuthorPhotoOption(
              stableId = "wikimedia-commons:Curta.jpg",
              model = "https://example.invalid/curta.jpg",
              attribution = "Ana",
              license = "CC BY 4.0",
              sourceLabel = "wikimedia-commons",
            ),
            AuthorPhotoOption(
              stableId = "wikimedia-commons:Longa.jpg",
              model = "https://example.invalid/longa.jpg",
              attribution = "Fotógrafa Com Nome Bem Mais Longo",
              license = "CC BY-SA 4.0",
              sourceLabel = "wikimedia-commons",
            ),
            // Same credit as the first option (local/remote attempt of
            // another reference): deduplicated in the reservation.
            AuthorPhotoOption(
              stableId = "wikimedia-commons:Outra.jpg",
              model = "https://example.invalid/outra.jpg",
              attribution = "Ana",
              license = "CC BY 4.0",
              sourceLabel = "wikimedia-commons",
            ),
          )
      )
    assertEquals(
      listOf("wikimedia-commons:Curta.jpg", "wikimedia-commons:Longa.jpg"),
      withCredits.reservedCreditOptions().map { it.stableId },
    )
  }

  @Test
  fun remoteToLocalSamePhotoKeepsImageAndCreditWithoutMonogram() {
    val ctx = ptContext()
    val remoteModel = validJpeg("rowling-remote")
    val localModel = validJpeg("rowling-local")
    val otherValid = validJpeg("outra-valida")
    val otherCorrupt = File.createTempFile("outra-corrupt", ".jpg").apply {
      writeText("not-an-image")
    }
    val stableId = "wikimedia-commons:J. K. Rowling 2010.jpg"
    var current by
      mutableStateOf(presentationWith(listOf(photoOption(stableId, remoteModel))))
    try {
      composeTestRule.setContent {
        CompositionLocalProvider(
          LocalContext provides ctx,
          LocalConfiguration provides ctx.resources.configuration,
          LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
        ) {
          DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
            CompactAuthorBlock(
              presentation = current,
              onClick = {},
              centered = true,
              testTag = "compact_author_block",
            )
          }
        }
      }
      composeTestRule.waitUntil(timeoutMillis = 10_000) {
        composeTestRule
          .onAllNodesWithTag("compact_author_block_photo_credit", useUnmergedTree = true)
          .fetchSemanticsNodes().isNotEmpty()
      }
      composeTestRule.mainClock.advanceTimeBy(500)
      composeTestRule.waitForIdle()

      // Materialization: same stable reference, local model instead of
      // remote. With the clock frozen inside the fade window, the image
      // and credit stay up and the monogram never reappears.
      composeTestRule.mainClock.autoAdvance = false
      current = presentationWith(listOf(photoOption(stableId, localModel)))
      repeat(10) {
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule
          .onNodeWithTag("compact_author_block_photo_image", useUnmergedTree = true)
          .assertIsDisplayed()
        composeTestRule
          .onNodeWithTag("compact_author_block_photo_monogram", useUnmergedTree = true)
          .assertDoesNotExist()
        composeTestRule.onNodeWithText("Daniel Ogren · CC BY 2.0 · Wikimedia Commons")
          .assertIsDisplayed()
      }
      composeTestRule.mainClock.autoAdvance = true
      composeTestRule.waitForIdle()

      // A genuinely different photograph that fails returns to the
      // monogram with no orphan credit, and its valid replacement gets
      // its own image and credit.
      current =
        presentationWith(
          listOf(
            photoOption(
              "wikimedia-commons:Outra.jpg",
              otherCorrupt,
              attribution = "Outra Fotógrafa",
            )
          )
        )
      composeTestRule.waitForIdle()
      composeTestRule
        .onNodeWithTag("compact_author_block_photo_monogram", useUnmergedTree = true)
        .assertIsDisplayed()
      composeTestRule.onNodeWithText("Daniel Ogren · CC BY 2.0 · Wikimedia Commons")
        .assertDoesNotExist()
      composeTestRule.onNodeWithText("Outra Fotógrafa · CC BY 2.0 · Wikimedia Commons")
        .assertDoesNotExist()

      current =
        presentationWith(
          listOf(
            photoOption(
              "wikimedia-commons:Outra.jpg",
              otherValid,
              attribution = "Outra Fotógrafa",
            )
          )
        )
      composeTestRule.waitUntil(timeoutMillis = 10_000) {
        composeTestRule
          .onAllNodesWithTag("compact_author_block_photo_credit", useUnmergedTree = true)
          .fetchSemanticsNodes().isNotEmpty()
      }
      composeTestRule.mainClock.advanceTimeBy(500)
      composeTestRule.waitForIdle()
      composeTestRule
        .onNodeWithTag("compact_author_block_photo_image", useUnmergedTree = true)
        .assertIsDisplayed()
      composeTestRule.onNodeWithText("Outra Fotógrafa · CC BY 2.0 · Wikimedia Commons")
        .assertIsDisplayed()
    } finally {
      composeTestRule.mainClock.autoAdvance = true
      remoteModel.delete()
      localModel.delete()
      otherValid.delete()
      otherCorrupt.delete()
    }
  }

  @Test
  fun authorDetailRemoteToLocalSamePhotoKeepsImageAndCredit() {
    val ctx = ptContext()
    val remoteModel = validJpeg("rowling-detail-remote")
    val localModel = validJpeg("rowling-detail-local")
    val stableId = "wikimedia-commons:J. K. Rowling 2010.jpg"
    var current by
      mutableStateOf(presentationWith(listOf(photoOption(stableId, remoteModel))))
    try {
      composeTestRule.setContent {
        CompositionLocalProvider(
          LocalContext provides ctx,
          LocalConfiguration provides ctx.resources.configuration,
          LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
        ) {
          DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
            AuthorDetailScreen(
              uiState = AuthorDetailUiState(isLoading = false, presentation = current),
              widthClass = WindowWidthClass.COMPACT,
              onNavigateBack = {},
              onOpenWork = {},
            )
          }
        }
      }
      composeTestRule.waitUntil(timeoutMillis = 10_000) {
        composeTestRule
          .onAllNodesWithTag("author_detail_photo_credit", useUnmergedTree = true)
          .fetchSemanticsNodes().isNotEmpty()
      }
      composeTestRule.mainClock.advanceTimeBy(500)
      composeTestRule.waitForIdle()

      composeTestRule.mainClock.autoAdvance = false
      current = presentationWith(listOf(photoOption(stableId, localModel)))
      repeat(10) {
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule
          .onNodeWithTag("author_detail_portrait_image", useUnmergedTree = true)
          .assertIsDisplayed()
        composeTestRule
          .onNodeWithTag("author_detail_portrait_monogram", useUnmergedTree = true)
          .assertDoesNotExist()
        composeTestRule.onNodeWithText("Daniel Ogren · CC BY 2.0 · Wikimedia Commons")
          .assertIsDisplayed()
      }
      composeTestRule.mainClock.autoAdvance = true
    } finally {
      composeTestRule.mainClock.autoAdvance = true
      remoteModel.delete()
      localModel.delete()
    }
  }

  @Test
  fun metadataOnlyChangePreservesAndUpdatesCredit() {
    val ctx = ptContext()
    val valid = validJpeg("rowling-metadata")
    val stableId = "wikimedia-commons:J. K. Rowling 2010.jpg"
    var current by
      mutableStateOf(presentationWith(listOf(photoOption(stableId, valid))))
    try {
      composeTestRule.setContent {
        CompositionLocalProvider(
          LocalContext provides ctx,
          LocalConfiguration provides ctx.resources.configuration,
          LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
        ) {
          DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
            CompactAuthorBlock(
              presentation = current,
              onClick = {},
              centered = true,
              testTag = "compact_author_block",
            )
          }
        }
      }
      composeTestRule.waitUntil(timeoutMillis = 10_000) {
        composeTestRule
          .onAllNodesWithTag("compact_author_block_photo_credit", useUnmergedTree = true)
          .fetchSemanticsNodes().isNotEmpty()
      }
      composeTestRule.mainClock.advanceTimeBy(500)
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithText("Daniel Ogren · CC BY 2.0 · Wikimedia Commons")
        .assertIsDisplayed()

      // Unrelated metadata only: credit stays.
      current =
        presentationWith(
          listOf(photoOption(stableId, valid)),
          occupations = listOf("romancista"),
        )
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithText("Daniel Ogren · CC BY 2.0 · Wikimedia Commons")
        .assertIsDisplayed()

      // Attribution metadata of the same displayed photograph: credit
      // updates in place, never disappears or stays orphaned.
      current =
        presentationWith(
          listOf(photoOption(stableId, valid, attribution = "Maria Fotógrafa")),
          occupations = listOf("romancista"),
        )
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithText("Maria Fotógrafa · CC BY 2.0 · Wikimedia Commons")
        .assertIsDisplayed()
      composeTestRule.onNodeWithText("Daniel Ogren · CC BY 2.0 · Wikimedia Commons")
        .assertDoesNotExist()
      composeTestRule
        .onNodeWithTag("compact_author_block_photo_image", useUnmergedTree = true)
        .assertIsDisplayed()
    } finally {
      valid.delete()
    }
  }

  @Test
  fun multilineCreditReservationUsesActualLayoutHeight() {
    val ctx = ptContext()
    // More characters, short words: wraps to fewer lines.
    val longByCharacters =
      photoOption(
        "wikimedia-commons:Longa.jpg",
        "https://example.invalid/longa.jpg",
        attribution = "Ana Beatriz Clara Diana Elisa Fernanda Gabriela",
      )
    // Fewer characters, long unbreakable words: wraps to more lines at
    // narrow width. Character-count reservation would under-reserve it.
    val tallByLayout =
      photoOption(
        "wikimedia-commons:Alta.jpg",
        "https://example.invalid/alta.jpg",
        attribution = "Anastasiaconstantinopolitana Fotografias",
      )
    assertTrue(
      longByCharacters.creditText.length > tallByLayout.creditText.length
    )
    var displayed by mutableStateOf<AuthorPhotoOption?>(null)
    var reserved by
      mutableStateOf<List<AuthorPhotoOption>>(listOf(longByCharacters, tallByLayout))
    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides ctx,
        LocalConfiguration provides ctx.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
          Column(modifier = Modifier.width(170.dp)) {
            AuthorPhotoCredit(
              option = displayed,
              testTag = "reserved_credit",
              centered = true,
              reservedOptions = reserved,
            )
            Text("abaixo", modifier = Modifier.testTag("below_credit"))
          }
        }
      }
    }
    composeTestRule.waitForIdle()
    // Loading/absent displayed photo: no visible credit, space reserved.
    composeTestRule.onNodeWithTag("reserved_credit", useUnmergedTree = true)
      .assertDoesNotExist()
    val topBefore =
      composeTestRule.onNodeWithTag("below_credit")
        .fetchSemanticsNode().boundsInRoot.top

    displayed = tallByLayout
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("reserved_credit", useUnmergedTree = true)
      .assertIsDisplayed()
    val topAfter =
      composeTestRule.onNodeWithTag("below_credit")
        .fetchSemanticsNode().boundsInRoot.top
    assertEquals(topBefore, topAfter, 1f)

    // Short one-line credit reserves one line only, and absent credit
    // reserves nothing.
    val short =
      photoOption(
        "wikimedia-commons:Curta.jpg",
        "https://example.invalid/curta.jpg",
        attribution = "Ana",
      )
    reserved = listOf(short)
    displayed = null
    composeTestRule.waitForIdle()
    val shortTop =
      composeTestRule.onNodeWithTag("below_credit")
        .fetchSemanticsNode().boundsInRoot.top
    assertTrue(shortTop < topBefore)
    displayed = short
    composeTestRule.waitForIdle()
    assertEquals(
      shortTop,
      composeTestRule.onNodeWithTag("below_credit")
        .fetchSemanticsNode().boundsInRoot.top,
      1f,
    )

    reserved = emptyList()
    displayed = null
    composeTestRule.waitForIdle()
    assertEquals(
      0f,
      composeTestRule.onNodeWithTag("below_credit")
        .fetchSemanticsNode().boundsInRoot.top,
      1f,
    )
  }
}
