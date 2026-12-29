package com.example.feature.library

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import com.example.core.model.ReadingStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h915dp-port-xxhdpi")
class BookDetailStatusSelectorTest {

  @get:Rule val composeTestRule = createComposeRule()

  private fun ptContext(): Context {
    val base = ApplicationProvider.getApplicationContext<Context>()
    return LocaleManager.createLocalizedContext(base, AppLanguage.PORTUGUESE_BR)
  }

  @Test
  fun onlySelectedStatusExpandsAndUnselectedStayEqualCirclesOnSingleLine() {
    val ctx = ptContext()
    var currentStatus by mutableStateOf(ReadingStatus.READING)

    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides ctx,
        LocalConfiguration provides ctx.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
          Box(modifier = Modifier.width(364.dp)) {
            ReadingStatusSection(
              currentStatus = currentStatus,
              onUpdateStatus = { currentStatus = it },
            )
          }
        }
      }
    }
    composeTestRule.waitForIdle()

    // All 5 statuses rendered on one line, with only READING selected and expanded.
    val rowBounds =
      ReadingStatus.entries.map { status ->
        val node =
          composeTestRule.onNodeWithTag("book_detail_status_${status.name.lowercase()}").assertIsDisplayed()
        if (status == ReadingStatus.READING) node.assertIsSelected() else node.assertIsNotSelected()
        status to node.getUnclippedBoundsInRoot()
      }

    // Exact same vertical band -> single line, never wraps.
    val tops = rowBounds.map { it.second.top }
    val bottoms = rowBounds.map { it.second.bottom }
    assertTrue("Expected single line tops, got $tops", tops.all { it == tops.first() })
    assertTrue("Expected single line bottoms, got $bottoms", bottoms.all { it == bottoms.first() })
    assertEquals(48.dp, bottoms.first() - tops.first())

    val readingWidth =
      rowBounds.first { it.first == ReadingStatus.READING }.second.let { it.right - it.left }
    val unselectedWidths =
      rowBounds.filter { it.first != ReadingStatus.READING }.map { it.second.right - it.second.left }
    val labelBounds =
      composeTestRule.onNodeWithTag("book_detail_status_label_reading", useUnmergedTree = true)
        .getUnclippedBoundsInRoot()
    val labelWidth = labelBounds.right - labelBounds.left
    assertTrue(
      "Expected selected pill ($readingWidth, label=$labelWidth) wider than unselected circles ($unselectedWidths)",
      readingWidth > 44.dp + 8.dp && labelWidth > 0.dp,
    )
    assertTrue(
      "Expected all 4 unselected items to be equal circles (44dp), got $unselectedWidths",
      unselectedWidths.all { it in 43.5.dp..44.5.dp },
    )

    // Only selected label exists in the tree.
    composeTestRule.onNodeWithText("Em leitura").assertIsDisplayed()
    composeTestRule.onNodeWithText("Para ler").assertDoesNotExist()
    composeTestRule.onNodeWithText("Pausado").assertDoesNotExist()
    composeTestRule.onNodeWithText("Concluído").assertDoesNotExist()
    composeTestRule.onNodeWithText("Interrompido").assertDoesNotExist()

    // Switching to another status collapses previous and expands the new one exclusively.
    composeTestRule.onNodeWithTag("book_detail_status_abandoned").performClick()
    composeTestRule.waitForIdle()
    assertEquals(ReadingStatus.ABANDONED, currentStatus)
    composeTestRule.onNodeWithTag("book_detail_status_abandoned").assertIsSelected()
    composeTestRule.onNodeWithTag("book_detail_status_reading").assertIsNotSelected()
    composeTestRule.onNodeWithText("Interrompido").assertIsDisplayed()
    composeTestRule.onNodeWithText("Em leitura").assertDoesNotExist()
  }

  @Test
  fun staysOnSingleLineWithinCompactWidthsWithoutOverflow() {
    val ctx = ptContext()
    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides ctx,
        LocalConfiguration provides ctx.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.SEPIA) {
          // 320dp phone minus 48dp horizontal padding = 272dp container width.
          Box(modifier = Modifier.width(272.dp)) {
            ReadingStatusSection(
              currentStatus = ReadingStatus.ABANDONED,
              onUpdateStatus = {},
            )
          }
        }
      }
    }
    composeTestRule.waitForIdle()

    val bounds =
      ReadingStatus.entries.map { status ->
        composeTestRule
          .onNodeWithTag("book_detail_status_${status.name.lowercase()}")
          .assertIsDisplayed()
          .getUnclippedBoundsInRoot()
      }

    val tops = bounds.map { it.top }
    assertTrue("Expected single line on 272dp width, got tops=$tops", tops.all { it == tops.first() })
    val maxRight = bounds.maxOf { it.right }
    assertTrue("Expected no horizontal overflow past 272dp, got maxRight=$maxRight", maxRight <= 272.5.dp)
    composeTestRule.onNodeWithText("Interrompido").assertIsDisplayed()
  }

  @Test
  fun reusesExactLibraryControlsPaletteAcrossAllThreeThemes() {
    val themeExpectations =
      listOf(
        Triple(AppThemeMode.PAPER, Color(0xFFBCB7AA), Color(0xFFEDEAE3)),
        Triple(AppThemeMode.SEPIA, Color(0xFFB8A38C), Color(0xFFF5EFE0)),
        Triple(AppThemeMode.INK, Color(0xFF5B3423), Color(0xFF1A1815)),
      )
    val captured = mutableListOf<LibraryControlsPalette>()

    composeTestRule.setContent {
      themeExpectations.forEach { (mode, _, _) ->
        DipeLibrisTheme(themeMode = mode) {
          captured += rememberLibraryControlsPalette()
        }
      }
    }
    composeTestRule.waitForIdle()

    themeExpectations.forEachIndexed { index, (mode, expectedSelected, expectedUnselected) ->
      assertEquals("Selected color mismatch for $mode", expectedSelected, captured[index].filterSelectedContainer)
      assertEquals("Unselected color mismatch for $mode", expectedUnselected, captured[index].filterUnselectedContainer)
    }
  }
}
