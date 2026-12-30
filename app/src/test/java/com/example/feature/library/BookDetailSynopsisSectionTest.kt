package com.example.feature.library

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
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
            WorkSynopsisSection(synopsis = longSynopsis)
          }
        }
      }
    }
    composeTestRule.waitForIdle()

    // EditorialSectionHeader renders the section title in its kicker voice.
    composeTestRule.onNodeWithText("SOBRE A OBRA").assertIsDisplayed()
    composeTestRule.onNodeWithText("SINOPSE").assertDoesNotExist()
    composeTestRule.onNodeWithTag("book_detail_synopsis_section").assertIsDisplayed()

    // Long synopsis starts collapsed, expands to the tail, collapses back.
    composeTestRule.onNodeWithText("Ler mais").assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_synopsis_toggle").performClick()
    composeTestRule.waitForIdle()
    composeTestRule
      .onNodeWithText(tail, substring = true)
      .performScrollTo()
      .assertIsDisplayed()
    composeTestRule.onNodeWithText("Ler menos").assertIsDisplayed()

    composeTestRule.onNodeWithTag("book_detail_synopsis_toggle").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Ler mais").assertIsDisplayed()
  }
}
