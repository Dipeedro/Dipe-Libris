package com.example.feature.author

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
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
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Marco 5B.1 presentation: a failed photograph advances to the next
 * eligible reference, credit follows the image actually displayed, and
 * total failure returns to the monogram without orphan credit.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h915dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AuthorPhotoMarco5B1Test {

  @get:Rule val composeTestRule = createComposeRule()

  @OptIn(ExperimentalCoroutinesApi::class)
  @Before
  fun installTestImageLoader() {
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

  private fun presentation(photos: List<AuthorPhotoOption>) =
    AuthorPresentation(
      contributorId = 13,
      name = "J. K. Rowling",
      identityState = "CONFIRMED_EXTERNAL",
      occupations = listOf("escritora"),
      photos = photos,
    )

  @Test
  fun compactBlockFallsBackAndCreditFollowsDisplayedPhoto() {
    val ctx = ptContext()
    val corrupt = File.createTempFile("rowling-openlibrary", ".jpg").apply {
      writeText("not-an-image")
    }
    val commons = validJpeg("rowling-commons")
    try {
      val presentation =
        presentation(
          listOf(
            AuthorPhotoOption(
              stableId = "openlibrary:5543033",
              model = corrupt,
              attribution = "Open Library",
              license = "not-provided-by-api",
              sourceLabel = "openlibrary",
            ),
            AuthorPhotoOption(
              stableId = "wikimedia-commons:J. K. Rowling 2010.jpg",
              model = commons,
              attribution = "Daniel Ogren",
              artist = "Daniel Ogren",
              license = "CC BY 2.0",
              licenseUrl = "https://creativecommons.org/licenses/by/2.0/",
              sourceLabel = "wikimedia-commons",
            ),
          )
        )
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
            )
          }
        }
      }
      composeTestRule.waitUntil(timeoutMillis = 10_000) {
        composeTestRule
          .onAllNodesWithTag("compact_author_block_photo_credit", useUnmergedTree = true)
          .fetchSemanticsNodes().isNotEmpty()
      }
      composeTestRule
        .onNodeWithTag("compact_author_block_photo_image", useUnmergedTree = true)
        .assertIsDisplayed()
      composeTestRule
        .onNodeWithText("Daniel Ogren · CC BY 2.0 · Wikimedia Commons")
        .assertIsDisplayed()
      composeTestRule.onNodeWithText("Open Library").assertDoesNotExist()
    } finally {
      corrupt.delete()
      commons.delete()
    }
  }

  @Test
  fun allPhotosFailingShowsMonogramWithoutCredit() {
    val ctx = ptContext()
    val corrupt = File.createTempFile("author-corrupt", ".jpg").apply {
      writeText("not-an-image")
    }
    try {
      val presentation =
        presentation(
          listOf(
            AuthorPhotoOption(
              stableId = "wikimedia-commons:Quebrada.jpg",
              model = corrupt,
              attribution = "Fotógrafa",
              license = "CC BY 4.0",
              sourceLabel = "wikimedia-commons",
            )
          )
        )
      composeTestRule.setContent {
        CompositionLocalProvider(
          LocalContext provides ctx,
          LocalConfiguration provides ctx.resources.configuration,
          LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
        ) {
          DipeLibrisTheme(themeMode = AppThemeMode.SEPIA) {
            CompactAuthorBlock(
              presentation = presentation,
              onClick = {},
              centered = true,
              testTag = "compact_author_block",
            )
          }
        }
      }
      composeTestRule.waitForIdle()
      composeTestRule
        .onNodeWithTag("compact_author_block_photo_painting", useUnmergedTree = true)
        .assertIsDisplayed()
      composeTestRule
        .onNodeWithTag("compact_author_block_photo_credit", useUnmergedTree = true)
        .assertDoesNotExist()
    } finally {
      corrupt.delete()
    }
  }

  @Test
  fun authorPhotoReportsOnlySuccessfullyDisplayedOption() {
    val ctx = ptContext()
    val commons = validJpeg("author-commons")
    var displayed by mutableStateOf<AuthorPhotoOption?>(null)
    try {
      val option =
        AuthorPhotoOption(
          stableId = "wikimedia-commons:J. K. Rowling 2010.jpg",
          model = commons,
          attribution = "Daniel Ogren",
          license = "CC BY 2.0",
          sourceLabel = "wikimedia-commons",
        )
      composeTestRule.setContent {
        CompositionLocalProvider(
          LocalContext provides ctx,
          LocalConfiguration provides ctx.resources.configuration,
          LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
        ) {
          DipeLibrisTheme(themeMode = AppThemeMode.INK) {
            Column {
              AuthorPhoto(
                presentation = presentation(listOf(option)),
                shape = CircleShape,
                modifier = Modifier.size(96.dp),
                testTag = "author_photo",
                onDisplayedPhotoChanged = { displayed = it },
              )
              AuthorPhotoCredit(
                option = displayed,
                testTag = "author_photo_credit",
              )
            }
          }
        }
      }
      composeTestRule.waitUntil(timeoutMillis = 10_000) { displayed != null }
      composeTestRule
        .onNodeWithText("Daniel Ogren · CC BY 2.0 · Wikimedia Commons")
        .assertIsDisplayed()
    } finally {
      commons.delete()
    }
  }
}
