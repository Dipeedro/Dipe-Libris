package com.example

import android.content.Context
import android.content.res.XmlResourceParser
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.core.data.local.preferences.UserPreferences
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.WindowWidthClass
import com.example.core.di.DefaultAppContainer
import com.example.core.localization.LocalAppLanguage
import com.example.core.model.AppLanguage
import com.example.core.model.CatalogBook
import com.example.core.model.Edition
import com.example.core.model.ReadingStatus
import com.example.core.model.Work
import com.example.feature.profile.ProfileScreen
import com.example.feature.profile.ProfileUiState
import com.example.navigation.DipeNavigationShell
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Block1IntegrityFixesTest {

  @get:Rule val composeTestRule = createComposeRule()

  @Test
  @Config(qualifiers = "w411dp-h891dp")
  fun profileScreenPassesCoverUriToFavoriteBookArtwork() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val coverFile = File.createTempFile("profile_fav_cover_", ".jpg", context.cacheDir)
    try {
      val bitmap = Bitmap.createBitmap(240, 360, Bitmap.Config.ARGB_8888)
      Canvas(bitmap).drawColor(Color.rgb(164, 74, 52))
      FileOutputStream(coverFile).use { out ->
        bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
      }
      bitmap.recycle()

      val favoriteWithCover =
        CatalogBook(
          work =
            Work(
              id = 1L,
              title = "Dom Casmurro",
              author = "Machado de Assis",
              status = ReadingStatus.FINISHED,
              isFavorite = true,
            ),
          primaryEdition =
            Edition(
              id = 10L,
              workId = 1L,
              coverUri = coverFile.absolutePath,
              isPrimary = true,
            ),
          primaryCopy = null,
        )

      val favoriteWithoutCover =
        CatalogBook(
          work =
            Work(
              id = 2L,
              title = "Vidas Secas",
              author = "Graciliano Ramos",
              status = ReadingStatus.FINISHED,
              isFavorite = true,
            ),
          primaryEdition = Edition(id = 11L, workId = 2L, coverUri = null, isPrimary = true),
          primaryCopy = null,
        )

      composeTestRule.setContent {
        CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ENGLISH) {
          DipeLibrisTheme {
            ProfileScreen(
              uiState =
                ProfileUiState(
                  preferences = UserPreferences(readerName = "Capitu"),
                  favoriteBooks = listOf(favoriteWithCover, favoriteWithoutCover),
                  favoriteAuthors = listOf("Machado de Assis", "Graciliano Ramos"),
                ),
              widthClass = WindowWidthClass.COMPACT,
              onEditIdentity = {},
              onOpenSettings = {},
              onOpenBook = {},
            )
          }
        }
      }

      composeTestRule
        .onNodeWithTag("profile_lazy_column")
        .performScrollToNode(hasText("Dom Casmurro"))
      composeTestRule.waitForIdle()

      // Book without coverUri renders its typographic cloth author text inside the cover
      composeTestRule
        .onNodeWithText("GRACILIANO RAMOS", useUnmergedTree = true)
        .assertIsDisplayed()

      // Wait for Coil to load the local file image so the first cover switches off typographic cloth
      composeTestRule.waitUntil(timeoutMillis = 5_000) {
        composeTestRule
          .onAllNodesWithText("MACHADO DE ASSIS", useUnmergedTree = true)
          .fetchSemanticsNodes()
          .isEmpty()
      }

      composeTestRule.onNodeWithText("Dom Casmurro").assertIsDisplayed()
      composeTestRule.onNodeWithText("Vidas Secas").assertIsDisplayed()
    } finally {
      coverFile.delete()
    }
  }

  @Test
  fun bookSearchRouteChecksScannedIsbnOnResumeFromIsbnScanner() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val container = DefaultAppContainer(context)

    composeTestRule.setContent {
      CompositionLocalProvider(LocalAppLanguage provides AppLanguage.ENGLISH) {
        DipeLibrisTheme {
          DipeNavigationShell(container = container)
        }
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodes(hasTestTag("nav_tab_library")).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("nav_tab_library").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("library_add_book_button").performClick()
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodes(hasTestTag("search_scan_isbn_button")).fetchSemanticsNodes().isNotEmpty()
    }

    composeTestRule.onNodeWithTag("search_scan_isbn_button").performClick()
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodes(hasTestTag("isbn_scanner_screen")).fetchSemanticsNodes().isNotEmpty()
    }

    composeTestRule
      .onNodeWithTag("scanner_manual_isbn_input")
      .performScrollTo()
      .performTextInput("978-85-359-1484-9")
    composeTestRule.onNodeWithTag("scanner_manual_isbn_submit").performScrollTo().performClick()

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodes(hasTestTag("book_search_screen")).fetchSemanticsNodes().isNotEmpty() &&
        composeTestRule.onAllNodes(hasText("9788535914849")).fetchSemanticsNodes().isNotEmpty()
    }

    composeTestRule.onNodeWithTag("book_search_screen").assertIsDisplayed()
    composeTestRule.onNodeWithText("9788535914849").assertIsDisplayed()
    assertNull(container.bibliographicDraftStore.consumeScannedIsbn())
  }

  @Test
  fun backupXmlRulesIncludeDatabaseDirectoryDataStoreAndCovers() {
    val context = ApplicationProvider.getApplicationContext<Context>()

    val legacyIncludes = parseIncludeRules(context.resources.getXml(R.xml.backup_rules))
    assertEquals(
      listOf(
        "database" to ".",
        "file" to "datastore/dipe_libris_preferences.preferences_pb",
        "file" to "covers",
      ),
      legacyIncludes,
    )
    assertFalse(legacyIncludes.any { it.first == "sharedpref" })

    val extractionIncludesBySection =
      parseDataExtractionIncludes(context.resources.getXml(R.xml.data_extraction_rules))
    val expected =
      listOf(
        "database" to ".",
        "file" to "datastore/dipe_libris_preferences.preferences_pb",
        "file" to "covers",
      )
    assertTrue(extractionIncludesBySection.containsKey("cloud-backup"))
    assertTrue(extractionIncludesBySection.containsKey("device-transfer"))
    assertEquals(expected, extractionIncludesBySection["cloud-backup"])
    assertEquals(expected, extractionIncludesBySection["device-transfer"])
  }

  private fun parseIncludeRules(parser: XmlResourceParser): List<Pair<String, String>> {
    val rules = mutableListOf<Pair<String, String>>()
    parser.use { xml ->
      var eventType = xml.eventType
      while (eventType != XmlPullParser.END_DOCUMENT) {
        if (eventType == XmlPullParser.START_TAG && xml.name == "include") {
          val domain = xml.getAttributeValue(null, "domain").orEmpty()
          val path = xml.getAttributeValue(null, "path").orEmpty()
          rules += domain to path
        }
        eventType = xml.next()
      }
    }
    return rules
  }

  private fun parseDataExtractionIncludes(
    parser: XmlResourceParser,
  ): Map<String, List<Pair<String, String>>> {
    val sections = mutableMapOf<String, MutableList<Pair<String, String>>>()
    var currentSection: String? = null
    parser.use { xml ->
      var eventType = xml.eventType
      while (eventType != XmlPullParser.END_DOCUMENT) {
        when (eventType) {
          XmlPullParser.START_TAG -> {
            when (xml.name) {
              "cloud-backup", "device-transfer" -> {
                currentSection = xml.name
                sections.getOrPut(xml.name) { mutableListOf() }
              }
              "include" -> {
                val section = currentSection
                if (section != null) {
                  val domain = xml.getAttributeValue(null, "domain").orEmpty()
                  val path = xml.getAttributeValue(null, "path").orEmpty()
                  sections.getOrPut(section) { mutableListOf() } += domain to path
                }
              }
            }
          }
          XmlPullParser.END_TAG -> {
            if (xml.name == "cloud-backup" || xml.name == "device-transfer") {
              currentSection = null
            }
          }
        }
        eventType = xml.next()
      }
    }
    return sections
  }
}
