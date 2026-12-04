package com.example.core.designsystem.components

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import com.example.R
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.localization.LocalAppLanguage
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EditorialIllustrationTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val context: Context
    get() = ApplicationProvider.getApplicationContext()

  @Test
  fun catalogEntries_resolveValidDrawablesWithExpectedDimensionsAndDefaultScale() {
    assertEquals(3, DipeEditorialIllustration.entries.size)

    assertEquals(R.drawable.ill_empty_library, DipeEditorialIllustration.EMPTY_LIBRARY.drawableRes)
    assertEquals(R.drawable.ill_catalogue_book, DipeEditorialIllustration.CATALOGUE_BOOK.drawableRes)
    assertEquals(R.drawable.ill_book_search, DipeEditorialIllustration.BOOK_SEARCH.drawableRes)

    DipeEditorialIllustration.entries.forEach { entry ->
      assertTrue("Expected available drawable for ${entry.name}", isDrawableResourceAvailable(context, entry.drawableRes))
      assertEquals(ContentScale.Fit, entry.defaultContentScale)
      assertEquals(entry, DipeEditorialIllustration.fromDrawableRes(entry.drawableRes))

      val opts = BitmapFactory.Options().apply { inScaled = false }
      val bmp = BitmapFactory.decodeResource(context.resources, entry.drawableRes, opts)
      try {
        assertEquals(entry.intrinsicWidthPx, bmp.width)
        assertEquals(entry.intrinsicHeightPx, bmp.height)
      } finally {
        bmp.recycle()
      }
    }

    assertNull(DipeEditorialIllustration.fromDrawableRes(null))
    assertNull(DipeEditorialIllustration.fromDrawableRes(0))
    assertNull(DipeEditorialIllustration.fromDrawableRes(-42))
    assertFalse(isDrawableResourceAvailable(context, null))
    assertFalse(isDrawableResourceAvailable(context, 0))
    assertFalse(isDrawableResourceAvailable(context, -42))
    assertFalse(isDrawableResourceAvailable(context, R.string.app_name))
  }

  @Test
  fun editorialIllustration_preserveAspectRatioMaintainsIntrinsicProportions() {
    composeTestRule.setContent {
      DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
        EditorialIllustration(
          illustration = DipeEditorialIllustration.CATALOGUE_BOOK,
          modifier = Modifier.width(160.dp),
          preserveAspectRatio = true,
          testTag = "aspect_illustration",
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("aspect_illustration").assertIsDisplayed()
    val bounds = composeTestRule.onNodeWithTag("aspect_illustration").getUnclippedBoundsInRoot()
    val expectedHeightDp = 160f / DipeEditorialIllustration.CATALOGUE_BOOK.aspectRatio
    assertEquals(160f, bounds.width.value, 1.0f)
    assertTrue(
      "Expected height ~${expectedHeightDp}dp, got ${bounds.height.value}dp",
      abs(bounds.height.value - expectedHeightDp) <= 1.5f,
    )
  }

  @Test
  fun editorialIllustration_accessibilitySupportsDecorativeDefaultLocalizedAndExplicitModes() {
    val localizedPt = context.getString(R.string.cd_illustration_book_search)
    composeTestRule.setContent {
      CompositionLocalProvider(LocalAppLanguage provides AppLanguage.PORTUGUESE_BR) {
        DipeLibrisTheme(themeMode = AppThemeMode.SEPIA) {
          EditorialIllustration(
            illustration = DipeEditorialIllustration.EMPTY_LIBRARY,
            modifier = Modifier.size(96.dp),
            testTag = "ill_decorative",
          )
          EditorialIllustration(
            illustration = DipeEditorialIllustration.BOOK_SEARCH,
            decorative = false,
            modifier = Modifier.size(96.dp),
            testTag = "ill_localized_cd",
          )
          EditorialIllustration(
            illustration = DipeEditorialIllustration.CATALOGUE_BOOK,
            contentDescription = "Custom book illustration",
            modifier = Modifier.size(96.dp),
            testTag = "ill_explicit_cd",
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    val decorativeConfig = composeTestRule.onNodeWithTag("ill_decorative").fetchSemanticsNode().config
    assertFalse(SemanticsProperties.ContentDescription in decorativeConfig)

    composeTestRule.onNodeWithTag("ill_localized_cd").assertContentDescriptionEquals(localizedPt)
    composeTestRule.onNodeWithTag("ill_explicit_cd").assertContentDescriptionEquals("Custom book illustration")
  }

  @Test
  fun editorialIllustration_handlesMissingOrInvalidResourcesGracefully() {
    composeTestRule.setContent {
      DipeLibrisTheme(themeMode = AppThemeMode.INK) {
        EditorialIllustration(
          drawableRes = 0,
          contentDescription = "Unavailable illustration",
          modifier = Modifier.size(100.dp),
          testTag = "missing_zero_res",
        )
        EditorialIllustration(
          drawableRes = -999999,
          modifier = Modifier.size(100.dp),
          testTag = "missing_invalid_res",
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("missing_zero_res").assertIsDisplayed()
    composeTestRule.onNodeWithTag("missing_zero_res").assertContentDescriptionEquals("Unavailable illustration")
    composeTestRule.onNodeWithTag("missing_invalid_res").assertIsDisplayed()
  }

  @Test
  fun editorialIllustration_rendersAcrossAllFourThemesAndLegacyEmptyStateWrapper() {
    val themes =
      listOf(
        AppThemeMode.PAPER,
        AppThemeMode.INK,
        AppThemeMode.SEPIA,
        AppThemeMode.SYSTEM,
      )

    composeTestRule.setContent {
      themes.forEach { mode ->
        DipeLibrisTheme(themeMode = mode) {
          EditorialIllustration(
            illustration = DipeEditorialIllustration.EMPTY_LIBRARY,
            modifier = Modifier.size(88.dp),
            testTag = "theme_typed_${mode.name}",
          )
          EditorialEmptyState(
            icon = Icons.Outlined.AutoStories,
            title = "Empty",
            body = "Body",
            illustrationRes = R.drawable.ill_catalogue_book,
            illustrationTestTag = "theme_legacy_res_${mode.name}",
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    themes.forEach { mode ->
      composeTestRule.onNodeWithTag("theme_typed_${mode.name}").assertIsDisplayed()
      composeTestRule.onNodeWithTag("theme_legacy_res_${mode.name}").assertIsDisplayed()
    }
  }
}
