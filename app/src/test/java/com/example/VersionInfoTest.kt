package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.WindowWidthClass
import com.example.feature.version.VersionInfoScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VersionInfoTest {

  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun versionInfoShowsOnlyInstalledVersion() {
    assertEquals("2.10.2", BuildConfig.VERSION_NAME)

    composeTestRule.setContent {
      DipeLibrisTheme {
        VersionInfoScreen(
          widthClass = WindowWidthClass.COMPACT,
          onNavigateBack = {},
        )
      }
    }

    composeTestRule.onNodeWithTag("version_info_current_version").assertIsDisplayed()
    composeTestRule.onNodeWithText("Version 2.10.2").assertIsDisplayed()
    composeTestRule.onNodeWithTag("version_info_2.10.2").assertDoesNotExist()
  }
}
