package com.example.feature.library

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h915dp-port-xxhdpi")
class BookDetailSynopsisSectionTest {

  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun aboutTheWorkTitleAndLongSynopsisExpandsAndCollapses() {
    val base = ApplicationProvider.getApplicationContext<Context>()
    val ctx = LocaleManager.createLocalizedContext(base, AppLanguage.PORTUGUESE_BR)
    val tail = "Frase final da sinopse longa."
    val longSynopsis =
      ("Uma abertura extensa sobre a obra e seus temas centrais. ".repeat(12)) +
        "\n\nSegundo parágrafo com o desfecho. " +
        tail
    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides ctx,
        LocalConfiguration provides ctx.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme {
          Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            WorkSynopsisSection(synopsis = longSynopsis, topSpacing = 64.dp)
          }
        }
      }
    }
    composeTestRule.waitForIdle()

    // Centered accent title, offset by exactly the top compensation.
    composeTestRule.onNodeWithText("Sobre a obra").assertIsDisplayed()
    composeTestRule.onNodeWithText("SINOPSE").assertDoesNotExist()
    val sectionBounds =
      composeTestRule.onNodeWithTag("book_detail_synopsis_section").fetchSemanticsNode().boundsInRoot
    val titleBounds =
      composeTestRule.onNodeWithTag("book_detail_synopsis_title").fetchSemanticsNode().boundsInRoot
    val density = composeTestRule.density.density
    // Section semantics bounds start after its top padding, so measure
    // the title against the root top of the test column.
    assertEquals(64f * density, titleBounds.top, 1f)
    assertTrue(
      abs(
        (titleBounds.left + titleBounds.right) / 2f -
          (sectionBounds.left + sectionBounds.right) / 2f
      ) <= 1f
    )

    // Equidistance: card->pills = bottomInset + md + lg; pills->synopsis
    // = lg + compensation. They must match, including fold overflow.
    val lg = 24.dp
    val md = 16.dp
    for ((inset, excess) in listOf(48.dp to 0.dp, 48.dp to 20.dp, 48.dp to 90.dp, 0.dp to 0.dp)) {
      val cardToPills = inset + md + lg - excess.coerceAtMost(inset)
      val pillsToSynopsis =
        lg + synopsisTopCompensation(inset, excess, anchoredFirstFold = true)
      assertEquals(cardToPills, pillsToSynopsis)
    }
    assertEquals(md, synopsisTopCompensation(48.dp, anchoredFirstFold = false))

    // Long synopsis starts collapsed behind the two-line fade, with no
    // ellipsis, expands to the tail, collapses back.
    composeTestRule.onNodeWithTag("book_detail_synopsis_fade").assertIsDisplayed()
    composeTestRule.onNodeWithText("\u2026", substring = true).assertDoesNotExist()
    composeTestRule.onNodeWithText("Leia mais \u2193").assertIsDisplayed()

    // Justified body with automatic syllable hyphenation in pt-BR and
    // the first-line indent preserved.
    val style = synopsisParagraphStyle(TextStyle.Default, 24.sp, "pt-BR")
    assertEquals(TextAlign.Justify, style.textAlign)
    assertEquals(Hyphens.Auto, style.hyphens)
    assertEquals(LineBreak.Paragraph, style.lineBreak)
    assertEquals(24.sp, style.textIndent?.firstLine)

    // Fade stops dissolve fully with no hard edge.
    val stops = synopsisFadeStops()
    assertEquals(1f, stops.first().second.alpha, 0.001f)
    assertEquals(0f, stops.last().second.alpha, 0.001f)
    assertTrue(stops.toList().zipWithNext().all { it.second.second.alpha <= it.first.second.alpha })

    // The expand control sits below the fade area, never over text.
    val fadeBounds =
      composeTestRule.onNodeWithTag("book_detail_synopsis_fade").fetchSemanticsNode().boundsInRoot
    val toggleBounds =
      composeTestRule.onNodeWithTag("book_detail_synopsis_toggle").fetchSemanticsNode().boundsInRoot
    assertTrue(toggleBounds.top >= fadeBounds.bottom - 1f)
    composeTestRule.onNodeWithTag("book_detail_synopsis_toggle").performClick()
    composeTestRule.waitForIdle()
    composeTestRule
      .onNodeWithText(tail, substring = true)
      .performScrollTo()
      .assertIsDisplayed()
    composeTestRule.onNodeWithText("Leia menos \u2191").assertIsDisplayed()

    composeTestRule.onNodeWithTag("book_detail_synopsis_toggle").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Leia mais \u2193").assertIsDisplayed()
  }
}
