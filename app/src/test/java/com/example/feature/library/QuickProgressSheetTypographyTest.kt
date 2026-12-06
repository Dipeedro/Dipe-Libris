package com.example.feature.library

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import com.example.R
import com.example.core.designsystem.CormorantGaramondFontFamily
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.DipeTypographyScope
import com.example.core.designsystem.InterFontFamily
import com.example.core.designsystem.JetBrainsMonoFontFamily
import com.example.core.designsystem.displayFontFamilyFor
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import com.example.core.model.TypographyPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h915dp-port-xxhdpi")
class QuickProgressSheetTypographyTest {

  @get:Rule val composeTestRule = createComposeRule()

  private fun ptContext(): Context =
    LocaleManager.createLocalizedContext(
      ApplicationProvider.getApplicationContext(),
      AppLanguage.PORTUGUESE_BR,
    )

  private fun SemanticsNodeInteraction.resolvedTextLayout(): TextLayoutResult {
    val results = mutableListOf<TextLayoutResult>()
    val node = fetchSemanticsNode()
    val action = node.config[SemanticsActions.GetTextLayoutResult]
    action.action?.invoke(results)
    assertTrue("Expected TextLayoutResult on semantics node", results.isNotEmpty())
    return results.first()
  }

  @Test
  fun quickProgressSheetResolvesBibliographicAndFunctionalTokensAcrossAllThreePresets() {
    var activePreset by mutableStateOf(TypographyPreset.CLASSIC_EDITORIAL)

    composeTestRule.setContent {
      val localized = remember { ptContext() }
      CompositionLocalProvider(
        LocalContext provides localized,
        LocalConfiguration provides localized.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(typographyPreset = activePreset, userReduceMotion = true) {
          QuickProgressSheet(
            bookTitle = "Grande Sertão: Veredas",
            initialPage = 40,
            totalPages = null,
            initialPercent = 0f,
            requireTotalPagesIfMissing = true,
            onDismiss = {},
            onSavePage = { _, _ -> },
            onSavePageWithTotal = { _, _, _ -> },
            onMarkFinished = {},
          )
        }
      }
    }

    val context = ptContext()
    val sheetTitle = context.getString(R.string.progress_sheet_title)
    val totalPagesLabel = context.getString(R.string.progress_field_total_pages)
    val noteLabel = context.getString(R.string.progress_field_note)
    val completeLabel = context.getString(R.string.progress_complete_short)
    val saveLabel = context.getString(R.string.book_save_action)
    val unknownHint = context.getString(R.string.progress_total_unknown_hint)

    // Trigger validation error once to verify error text typography too
    composeTestRule.onNodeWithTag("progress_save_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("progress_validation_error").assertIsDisplayed()

    TypographyPreset.entries.forEach { preset ->
      activePreset = preset
      composeTestRule.waitForIdle()

      val expectedDisplay = displayFontFamilyFor(preset)

      val mastheadLayout = composeTestRule.onNodeWithText(sheetTitle).resolvedTextLayout()
      assertEquals(expectedDisplay, mastheadLayout.layoutInput.style.fontFamily)
      assertFalse(mastheadLayout.didOverflowHeight)

      val bookTitleLayout = composeTestRule.onNodeWithText("Grande Sertão: Veredas").resolvedTextLayout()
      assertEquals(expectedDisplay, bookTitleLayout.layoutInput.style.fontFamily)
      assertEquals(16.sp, bookTitleLayout.layoutInput.style.fontSize)
      assertEquals(21.sp, bookTitleLayout.layoutInput.style.lineHeight)
      assertFalse(bookTitleLayout.didOverflowHeight)

      assertEquals(
        JetBrainsMonoFontFamily,
        composeTestRule.onNodeWithText(unknownHint).resolvedTextLayout().layoutInput.style.fontFamily,
      )

      assertEquals(
        InterFontFamily,
        composeTestRule.onNodeWithText(totalPagesLabel, useUnmergedTree = true).resolvedTextLayout().layoutInput.style.fontFamily,
      )
      assertEquals(
        InterFontFamily,
        composeTestRule.onNodeWithText(noteLabel, useUnmergedTree = true).resolvedTextLayout().layoutInput.style.fontFamily,
      )

      val plusOneStyle = composeTestRule.onNodeWithText("+1", useUnmergedTree = true).resolvedTextLayout().layoutInput.style
      assertEquals(InterFontFamily, plusOneStyle.fontFamily)
      assertEquals(FontWeight.SemiBold, plusOneStyle.fontWeight)

      val plusTenStyle = composeTestRule.onNodeWithText("+10", useUnmergedTree = true).resolvedTextLayout().layoutInput.style
      assertEquals(InterFontFamily, plusTenStyle.fontFamily)
      assertEquals(FontWeight.Medium, plusTenStyle.fontWeight)

      val errorStyle = composeTestRule.onNodeWithTag("progress_validation_error").resolvedTextLayout().layoutInput.style
      assertEquals(InterFontFamily, errorStyle.fontFamily)
      assertEquals(12.5.sp, errorStyle.fontSize)

      assertEquals(
        InterFontFamily,
        composeTestRule.onNodeWithText(completeLabel, useUnmergedTree = true).resolvedTextLayout().layoutInput.style.fontFamily,
      )
      assertEquals(
        InterFontFamily,
        composeTestRule.onNodeWithText(saveLabel, useUnmergedTree = true).resolvedTextLayout().layoutInput.style.fontFamily,
      )
    }
  }

  @Test
  fun quickProgressSheetAlertDialogPreservesOverrideAndFunctionalInterTypography() {
    val context = ptContext()
    val confirmTitle = context.getString(R.string.progress_complete_confirm_title)
    val confirmMessage = context.getString(R.string.progress_complete_confirm_message, "Dom Casmurro")
    val confirmAction = context.getString(R.string.progress_complete_confirm_action)
    val cancelAction = context.getString(R.string.book_cancel_action)

    var markFinishedNote: String? = "UNSET"

    composeTestRule.setContent {
      val localized = remember { ptContext() }
      CompositionLocalProvider(
        LocalContext provides localized,
        LocalConfiguration provides localized.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(typographyPreset = TypographyPreset.CLASSIC_EDITORIAL, userReduceMotion = true) {
          DipeTypographyScope(presetOverride = TypographyPreset.LITERARY_PRESS) {
            QuickProgressSheet(
              bookTitle = "Dom Casmurro",
              initialPage = 100,
              totalPages = 250,
              initialPercent = 40f,
              onDismiss = {},
              onSavePage = { _, _ -> },
              onMarkFinished = { note -> markFinishedNote = note },
            )
          }
        }
      }
    }

    composeTestRule.onNodeWithTag("progress_note_input").performScrollTo().performTextInput("Capítulo final")
    composeTestRule.onNodeWithTag("progress_complete_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("progress_complete_confirm_dialog").assertIsDisplayed()
    assertEquals(
      CormorantGaramondFontFamily,
      composeTestRule.onNodeWithText(confirmTitle).resolvedTextLayout().layoutInput.style.fontFamily,
    )
    assertEquals(
      InterFontFamily,
      composeTestRule.onNodeWithText(confirmMessage).resolvedTextLayout().layoutInput.style.fontFamily,
    )
    assertEquals(
      InterFontFamily,
      composeTestRule.onNodeWithText(confirmAction, useUnmergedTree = true).resolvedTextLayout().layoutInput.style.fontFamily,
    )
    assertEquals(
      InterFontFamily,
      composeTestRule.onNodeWithText(cancelAction, useUnmergedTree = true).resolvedTextLayout().layoutInput.style.fontFamily,
    )

    composeTestRule.onNodeWithTag("progress_complete_confirm_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals("Capítulo final", markFinishedNote)
  }

  @Test
  fun quickProgressSheetWorksAcrossAllFourThemesAndPreservesStepperAndSaveBehavior() {
    var activeTheme by mutableStateOf(AppThemeMode.PAPER)
    var savedPage: Int? = null
    var savedTotal: Int? = null

    composeTestRule.setContent {
      val localized = remember { ptContext() }
      CompositionLocalProvider(
        LocalContext provides localized,
        LocalConfiguration provides localized.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(
          themeMode = activeTheme,
          typographyPreset = TypographyPreset.LITERARY_PRESS,
          userReduceMotion = true,
        ) {
          QuickProgressSheet(
            bookTitle = "Memórias Póstumas",
            initialPage = 50,
            totalPages = null,
            initialPercent = 0f,
            onDismiss = {},
            onSavePage = { _, _ -> },
            onSavePageWithTotal = { page, _, total ->
              savedPage = page
              savedTotal = total
            },
            onMarkFinished = {},
          )
        }
      }
    }

    val saveLabel = ptContext().getString(R.string.book_save_action)
    AppThemeMode.entries.forEach { themeMode ->
      activeTheme = themeMode
      composeTestRule.waitForIdle()

      assertEquals(
        CormorantGaramondFontFamily,
        composeTestRule.onNodeWithText("Memórias Póstumas").resolvedTextLayout().layoutInput.style.fontFamily,
      )
      assertEquals(
        InterFontFamily,
        composeTestRule.onNodeWithText(saveLabel, useUnmergedTree = true).resolvedTextLayout().layoutInput.style.fontFamily,
      )
    }

    composeTestRule.onNodeWithTag("progress_total_pages_input").performScrollTo().performTextInput("200")
    composeTestRule.onNodeWithTag("progress_step_plus_10").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("progress_step_minus_1").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("progress_save_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    assertEquals(59, savedPage)
    assertEquals(200, savedTotal)
  }
}
