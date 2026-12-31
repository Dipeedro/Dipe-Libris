package com.example.feature.author

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.components.EditorialModalBottomSheet
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Marco 5A.3 blocker B: the close/confirm race. A close animation that
 * started while dismissal was allowed must snap back open when the owner
 * locks dismissal mid-animation (identity write confirmed), never finish
 * as an invisible composed sheet whose dismissal the owner refused.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h915dp-port-xxhdpi")
class EditorialSheetDismissLockMarco5A3Test {

  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun lockingDismissalMidCloseAnimationSnapsBackOpen() {
    var dismissEnabled by mutableStateOf(true)
    var dismissCalls = 0
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.setContent {
      DipeLibrisTheme(userReduceMotion = false) {
        EditorialModalBottomSheet(
          onDismissRequest = { dismissCalls++ },
          sheetTestTag = "lock_sheet",
          dismissEnabled = dismissEnabled,
        ) { requestDismiss ->
          Text("conteúdo", modifier = Modifier.testTag("lock_sheet_content"))
          TextButton(
            onClick = requestDismiss,
            modifier = Modifier.testTag("lock_sheet_close"),
          ) {
            Text("Fechar")
          }
        }
      }
    }
    composeTestRule.mainClock.advanceTimeBy(500)
    composeTestRule.onNodeWithTag("lock_sheet_content").assertIsDisplayed()

    // Close starts animating (220ms); halfway through, the owner locks
    // dismissal because a confirmed write began.
    composeTestRule.onNodeWithTag("lock_sheet_close").performClick()
    composeTestRule.mainClock.advanceTimeBy(100)
    composeTestRule.runOnIdle { dismissEnabled = false }
    composeTestRule.mainClock.advanceTimeBy(1_000)

    // No dismissal was delivered and the sheet is visibly open again.
    assertEquals(0, dismissCalls)
    composeTestRule.onNodeWithTag("lock_sheet_content").assertIsDisplayed()

    // While locked, further close requests are refused outright.
    composeTestRule.onNodeWithTag("lock_sheet_close").performClick()
    composeTestRule.mainClock.advanceTimeBy(1_000)
    assertEquals(0, dismissCalls)
    composeTestRule.onNodeWithTag("lock_sheet_content").assertIsDisplayed()

    // Unlocking restores normal dismissal, exactly once.
    composeTestRule.runOnIdle { dismissEnabled = true }
    composeTestRule.onNodeWithTag("lock_sheet_close").performClick()
    composeTestRule.mainClock.advanceTimeBy(1_000)
    assertEquals(1, dismissCalls)
  }
}
