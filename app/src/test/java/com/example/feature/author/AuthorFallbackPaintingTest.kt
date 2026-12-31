package com.example.feature.author

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import coil.Coil
import coil.ImageLoader
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h915dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AuthorFallbackPaintingTest {

  @get:Rule val composeTestRule = createComposeRule()

  private var blockState: ((AuthorPresentation) -> Unit)? = null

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

  private fun presentation(
    contributorId: Long = 42,
    name: String = "Lia Wyler",
    photos: List<AuthorPhotoOption> = emptyList(),
  ) =
    AuthorPresentation(
      contributorId = contributorId,
      name = name,
      identityState = "CONFIRMED_EXTERNAL",
      biography = "Biografia real.",
      occupations = listOf("tradutora"),
      photos = photos,
    )

  private fun setBlock(initial: AuthorPresentation) {
    var presentation by mutableStateOf(initial)
    blockState = { presentation = it }
    val base = ApplicationProvider.getApplicationContext<Context>()
    val ctx = LocaleManager.createLocalizedContext(base, AppLanguage.PORTUGUESE_BR)
    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides ctx,
        LocalConfiguration provides ctx.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
          CompactAuthorBlock(
            presentation = presentation,
            onClick = {},
            centered = true,
            testTag = "compact_author_block",
            showPhotoCredit = true,
          )
        }
      }
    }
    composeTestRule.waitForIdle()
  }

  @Test
  fun selectionIsStableByCanonicalIdAndNormalizedName() {
    // Aliases share the canonical contributorId even when the credited
    // local name differs, so both screens keep the same painting.
    assertEquals(
      AuthorFallbackPaintings.indexFor(42, "Lia Wyler"),
      AuthorFallbackPaintings.indexFor(42, "L. Wyler"),
    )
    assertEquals(
      AuthorFallbackPaintings.indexFor(0, "  José   Saramago "),
      AuthorFallbackPaintings.indexFor(0, "jose saramago"),
    )
    val used = (1L..300L).map { AuthorFallbackPaintings.indexFor(it, "Autor") }.toSet()
    assertTrue(used.size >= 25)
    assertTrue(used.all { it in 0 until 30 })
  }

  @Test
  fun thirtyEmbeddedPaintingsMatchManifestAndDecode() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val manifest =
      JSONArray(
        context.assets
          .open("author_fallback_paintings.json")
          .bufferedReader()
          .readText()
      )
    assertEquals(30, manifest.length())
    assertEquals(30, AuthorFallbackPaintings.resources.distinct().size)
    val names = mutableSetOf<String>()
    for (index in 0 until manifest.length()) {
      val item = manifest.getJSONObject(index)
      names += item.getString("resource")
      assertTrue(item.getString("title").isNotBlank())
      assertTrue(item.getString("artist").isNotBlank())
      assertTrue(item.getString("year").isNotBlank())
      assertTrue(item.getString("source").startsWith("https://"))
      assertTrue(item.getString("license") in setOf("CC0", "Public domain"))
      val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeResource(
        context.resources,
        AuthorFallbackPaintings.resources[index],
        options,
      )
      assertEquals(640, options.outWidth)
      assertEquals(800, options.outHeight)
    }
    assertEquals(30, names.size)
  }

  @Test
  fun authorWithoutPhotoShowsPaintingWithoutCredit() {
    setBlock(presentation())
    composeTestRule
      .onNodeWithTag("compact_author_block_photo_painting", useUnmergedTree = true)
      .assertIsDisplayed()
    composeTestRule
      .onNodeWithTag("compact_author_block_photo_monogram", useUnmergedTree = true)
      .assertDoesNotExist()
    composeTestRule
      .onNodeWithTag("compact_author_block_photo_credit", useUnmergedTree = true)
      .assertDoesNotExist()
  }

  @Test
  fun realPhotoWinsAndTotalFailureReturnsToPaintingWithoutCredit() {
    val valid = File.createTempFile("author-valid", ".jpg")
    val corrupt = File.createTempFile("author-corrupt", ".jpg").apply {
      writeText("not-an-image")
    }
    try {
      val bitmap = Bitmap.createBitmap(80, 100, Bitmap.Config.ARGB_8888)
      bitmap.eraseColor(android.graphics.Color.rgb(70, 90, 60))
      valid.outputStream().use { output ->
        check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output))
      }
      bitmap.recycle()
      val option =
        AuthorPhotoOption(
          stableId = "wikimedia-commons:Foto.jpg",
          model = valid,
          attribution = "Fotógrafa",
          license = "CC BY 4.0",
          sourceLabel = "wikimedia-commons",
        )
      setBlock(presentation(photos = listOf(option)))
      composeTestRule.waitUntil(timeoutMillis = 10_000) {
        composeTestRule
          .onAllNodesWithTag(
            "compact_author_block_photo_image",
            useUnmergedTree = true,
          )
          .fetchSemanticsNodes()
          .isNotEmpty()
      }
      composeTestRule.mainClock.advanceTimeBy(500)
      composeTestRule.waitForIdle()
      composeTestRule
        .onNodeWithTag("compact_author_block_photo_image", useUnmergedTree = true)
        .assertIsDisplayed()
      composeTestRule
        .onNodeWithTag("compact_author_block_photo_painting", useUnmergedTree = true)
        .assertDoesNotExist()

      blockState?.invoke(presentation(photos = listOf(option.copy(model = corrupt))))
      composeTestRule.waitForIdle()
      composeTestRule
        .onNodeWithTag("compact_author_block_photo_painting", useUnmergedTree = true)
        .assertIsDisplayed()
      composeTestRule
        .onNodeWithTag("compact_author_block_photo_credit", useUnmergedTree = true)
        .assertDoesNotExist()
    } finally {
      valid.delete()
      corrupt.delete()
    }
  }
}
