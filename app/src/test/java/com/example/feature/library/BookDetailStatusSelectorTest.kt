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
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import com.example.R
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import com.example.core.model.ReadingStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
  fun onlySelectedStatusExpandsInsideCenteredSingleRailWithUniformTouchTargets() {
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

    // Single continuous rail centered horizontally inside 364dp.
    val initialRailBounds =
      composeTestRule.onNodeWithTag("book_detail_status_rail").assertIsDisplayed().getUnclippedBoundsInRoot()
    val railHeight = initialRailBounds.bottom - initialRailBounds.top
    assertEquals(48.dp, railHeight)
    assertTrue(
      "Expected rail centered within 364dp, got left=${initialRailBounds.left}, right=${initialRailBounds.right}",
      initialRailBounds.left > 0.dp && initialRailBounds.right < 364.dp,
    )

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
      "Expected selected segment ($readingWidth, label=$labelWidth) wider than inactive slots ($unselectedWidths)",
      readingWidth > 48.dp + 8.dp && labelWidth > 0.dp,
    )
    assertTrue(
      "Expected all 4 inactive items to reserve 48dp touch width, got $unselectedWidths",
      unselectedWidths.all { it in 47.5.dp..48.5.dp },
    )

    // Only selected label exists in the tree.
    composeTestRule.onNodeWithText("Em leitura").assertIsDisplayed()
    composeTestRule.onNodeWithText("Para ler").assertDoesNotExist()
    composeTestRule.onNodeWithText("Pausado").assertDoesNotExist()
    composeTestRule.onNodeWithText("Concluído").assertDoesNotExist()
    composeTestRule.onNodeWithText("Interrompido").assertDoesNotExist()

    // Switching to another status preserves vertical band and expands the new one exclusively.
    composeTestRule.onNodeWithTag("book_detail_status_abandoned").performClick()
    composeTestRule.waitForIdle()
    assertEquals(ReadingStatus.ABANDONED, currentStatus)
    val abandonedRailBounds =
      composeTestRule.onNodeWithTag("book_detail_status_rail").getUnclippedBoundsInRoot()
    assertEquals(initialRailBounds.top, abandonedRailBounds.top)
    assertEquals(initialRailBounds.bottom, abandonedRailBounds.bottom)
    composeTestRule.onNodeWithTag("book_detail_status_abandoned").assertIsSelected()
    composeTestRule.onNodeWithTag("book_detail_status_reading").assertIsNotSelected()
    composeTestRule.onNodeWithText("Interrompido").assertIsDisplayed()
    composeTestRule.onNodeWithText("Em leitura").assertDoesNotExist()

    // Switching to Concluído shows full text without vertical shift.
    composeTestRule.onNodeWithTag("book_detail_status_finished").performClick()
    composeTestRule.waitForIdle()
    assertEquals(ReadingStatus.FINISHED, currentStatus)
    val finishedRailBounds =
      composeTestRule.onNodeWithTag("book_detail_status_rail").getUnclippedBoundsInRoot()
    assertEquals(initialRailBounds.top, finishedRailBounds.top)
    assertEquals(initialRailBounds.bottom, finishedRailBounds.bottom)
    composeTestRule.onNodeWithText("Concluído").assertIsDisplayed()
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
    val railBounds = composeTestRule.onNodeWithTag("book_detail_status_rail").getUnclippedBoundsInRoot()
    assertTrue(
      "Expected no horizontal overflow past 272dp, got railRight=${railBounds.right}",
      railBounds.right <= 272.5.dp,
    )
    composeTestRule.onNodeWithText("Interrompido").assertIsDisplayed()
  }

  @Test
  fun mapsAllFiveStatesToOfficialMaterialSymbolsDrawablesThatInflateCleanly() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val expected =
      mapOf(
        ReadingStatus.UNREAD to R.drawable.ic_status_bookmark,
        ReadingStatus.READING to R.drawable.ic_status_auto_stories,
        ReadingStatus.PAUSED to R.drawable.ic_status_hourglass_empty,
        ReadingStatus.FINISHED to R.drawable.ic_status_check,
        ReadingStatus.ABANDONED to R.drawable.ic_status_close,
      )

    expected.forEach { (status, resId) ->
      assertEquals("Unexpected icon drawable for $status", resId, readingStatusSelectorIconRes(status))
      val drawable = ContextCompat.getDrawable(ctx, resId)
      assertNotNull("Drawable failed to inflate for $status", drawable)
      assertTrue("Expected positive intrinsic width for $status", drawable!!.intrinsicWidth > 0)
      assertTrue("Expected positive intrinsic height for $status", drawable.intrinsicHeight > 0)
    }
  }

  @Test
  fun statusRailReusesLibraryControlsPaletteAcrossAllThemes() {
    // ReadingStatusSection obtains its colors from rememberLibraryControlsPalette():
    // track = filterUnselectedContainer, inactive icon = filterUnselectedIcon,
    // selected segment = filterSelectedContainer/Text/Icon. There is no
    // status-specific palette left to diverge from the Library filter pills.
    val expected =
      listOf(
        LibraryControlsPalette(
          controlAccentColor = Color(0xFFBCB7AA),
          filterUnselectedContainer = Color(0xFFEDEAE3),
          filterUnselectedText = Color(0xFFBCB7AA),
          filterUnselectedIcon = Color(0xFFBCB7AA),
          filterSelectedContainer = Color(0xFFBCB7AA),
          filterSelectedText = Color(0xFFEDEAE3),
          filterSelectedIcon = Color(0xFFEDEAE3),
        ),
        LibraryControlsPalette(
          controlAccentColor = Color(0xFFB8A38C),
          filterUnselectedContainer = Color(0xFFF5EFE0),
          filterUnselectedText = Color(0xFFB8A38C),
          filterUnselectedIcon = Color(0xFFB8A38C),
          filterSelectedContainer = Color(0xFFB8A38C),
          filterSelectedText = Color(0xFFFAF8F3),
          filterSelectedIcon = Color(0xFFFAF8F3),
        ),
        LibraryControlsPalette(
          controlAccentColor = Color(0xFFB8A38C),
          filterUnselectedContainer = Color(0xFF1A1815),
          filterUnselectedText = Color(0xFFB8A38C),
          filterUnselectedIcon = Color(0xFFB8A38C),
          filterSelectedContainer = Color(0xFF5B3423),
          filterSelectedText = Color(0xFFFAF8F3),
          filterSelectedIcon = Color(0xFFFAF8F3),
        ),
      )
    val captured = mutableListOf<LibraryControlsPalette>()
    composeTestRule.setContent {
      listOf(AppThemeMode.PAPER, AppThemeMode.SEPIA, AppThemeMode.INK).forEach { mode ->
        DipeLibrisTheme(themeMode = mode) {
          captured += rememberLibraryControlsPalette()
          ReadingStatusSection(
            currentStatus = ReadingStatus.FINISHED,
            onUpdateStatus = {},
          )
        }
      }
    }
    composeTestRule.waitForIdle()
    assertEquals(expected, captured)
  }
}
