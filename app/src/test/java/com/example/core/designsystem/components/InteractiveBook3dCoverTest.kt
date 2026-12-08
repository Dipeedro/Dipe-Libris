package com.example.core.designsystem.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import android.view.View
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.localization.LocalAppLanguage
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import com.example.core.sensory.SensoryEvent
import com.example.core.sensory.SensoryFeedbackController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class InteractiveBook3dCoverTest {

  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun quickTapInvokesOnClickWithoutMountingBackFace() {
    var clickCount = 0
    composeTestRule.setContent {
      CompositionLocalProvider(LocalAppLanguage provides AppLanguage.PORTUGUESE_BR) {
        DipeLibrisTheme(themeMode = AppThemeMode.PAPER, userReduceMotion = false) {
          Box(modifier = Modifier.width(120.dp)) {
            InteractiveBook3dCover(
              title = "Grande Sertão: Veredas",
              author = "João Guimarães Rosa",
              coverUrls = emptyList(),
              editionKey = "ed_1",
              publisherText = "Companhia das Letras",
              publicationYear = 2019,
              totalPages = 560,
              testTag = "book_cover_tile",
              onClick = { clickCount++ },
            )
          }
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("book_cover_tile_back_face").assertDoesNotExist()

    composeTestRule.onNodeWithTag("book_cover_tile").performClick()
    composeTestRule.waitForIdle()

    assertEquals(1, clickCount)
    composeTestRule.onNodeWithTag("book_cover_tile_back_face").assertDoesNotExist()
  }

  @Test
  fun holdFlipsToVersoFiresHapticOnceAndReturnsOnReleaseWithoutSelection() {
    var clickCount = 0
    val sensoryCalls = mutableListOf<SensoryEvent>()
    val recordingSensory =
      object : SensoryFeedbackController {
        override fun preload() = Unit

        override fun attachHostView(view: View) = Unit

        override fun detachHostView(view: View) = Unit

        override fun dispatch(event: SensoryEvent, anchorView: View?) {
          sensoryCalls.add(event)
        }

        override fun release() = Unit
      }
    val progressSamples = mutableListOf<Float>()

    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(
          themeMode = AppThemeMode.PAPER,
          userReduceMotion = false,
          sensoryFeedbackController = recordingSensory,
        ) {
          Box(modifier = Modifier.width(120.dp)) {
            InteractiveBook3dCover(
              title = "Dom Casmurro",
              author = "Machado de Assis",
              coverUrls = emptyList(),
              editionKey = "ed_hold",
              publisherText = "Rocco",
              publicationYear = 2020,
              totalPages = 256,
              testTag = "book_hold_tile",
              onClick = { clickCount++ },
              onFlipProgressChanged = { progressSamples.add(it) },
            )
          }
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("book_hold_tile_back_face").assertDoesNotExist()
    assertTrue("No sensory event should fire on initial idle mount", sensoryCalls.isEmpty())

    composeTestRule.onNodeWithTag("book_hold_tile").performTouchInput { down(center) }
    composeTestRule.mainClock.advanceTimeBy(700)
    composeTestRule.waitForIdle()

    composeTestRule
      .onNodeWithTag("book_hold_tile_back_face", useUnmergedTree = true)
      .assertIsDisplayed()
    composeTestRule
      .onNode(
        hasText("Rocco") and hasAnyAncestor(hasTestTag("book_hold_tile")),
        useUnmergedTree = true,
      )
      .assertIsDisplayed()
    composeTestRule
      .onNode(
        hasText("2020") and hasAnyAncestor(hasTestTag("book_hold_tile")),
        useUnmergedTree = true,
      )
      .assertIsDisplayed()
    assertEquals(listOf(SensoryEvent.CoverFlippedForward), sensoryCalls)
    assertTrue("Expected flip progress updates toward 1f", progressSamples.any { it >= 0.96f })

    composeTestRule.onNodeWithTag("book_hold_tile").performTouchInput { up() }
    composeTestRule.mainClock.advanceTimeBy(400)
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("book_hold_tile_back_face").assertDoesNotExist()
    assertEquals(listOf(SensoryEvent.CoverFlippedForward, SensoryEvent.CoverReturned), sensoryCalls)
    assertEquals(0, clickCount)
  }

  @Test
  fun verticalDragPastTouchSlopCancelsGestureWithoutFlipOrClick() {
    var clickCount = 0
    composeTestRule.setContent {
      CompositionLocalProvider(LocalAppLanguage provides AppLanguage.PORTUGUESE_BR) {
        DipeLibrisTheme(themeMode = AppThemeMode.PAPER, userReduceMotion = false) {
          Box(modifier = Modifier.width(120.dp)) {
            InteractiveBook3dCover(
              title = "Vidas Secas",
              author = "Graciliano Ramos",
              coverUrls = emptyList(),
              editionKey = "ed_drag",
              publisherText = "Record",
              publicationYear = 2018,
              totalPages = 176,
              testTag = "book_drag_tile",
              onClick = { clickCount++ },
            )
          }
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("book_drag_tile").performTouchInput {
      down(center)
      moveBy(Offset(0f, -150f))
      up()
    }
    composeTestRule.mainClock.advanceTimeBy(400)
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("book_drag_tile_back_face").assertDoesNotExist()
    assertEquals(0, clickCount)
  }

  @Test
  fun accessibilityCustomActionInspectsVersoAndClickDismissesWithoutSelection() {
    var clickCount = 0
    composeTestRule.setContent {
      CompositionLocalProvider(LocalAppLanguage provides AppLanguage.PORTUGUESE_BR) {
        DipeLibrisTheme(themeMode = AppThemeMode.SEPIA, userReduceMotion = false) {
          Box(modifier = Modifier.width(120.dp)) {
            InteractiveBook3dCover(
              title = "Memórias Póstumas",
              author = "Machado de Assis",
              coverUrls = emptyList(),
              editionKey = "ed_a11y",
              publisherText = "Penguin",
              publicationYear = 2014,
              totalPages = 320,
              testTag = "book_a11y_tile",
              onClick = { clickCount++ },
            )
          }
        }
      }
    }

    composeTestRule.waitForIdle()
    val semanticsNode = composeTestRule.onNodeWithTag("book_a11y_tile").fetchSemanticsNode()
    val customActions = semanticsNode.config[SemanticsActions.CustomActions]
    assertTrue(customActions.isNotEmpty())

    assertTrue(composeTestRule.runOnIdle { customActions.first().action.invoke() })
    composeTestRule.mainClock.advanceTimeBy(550)
    composeTestRule.waitForIdle()

    composeTestRule
      .onNodeWithTag("book_a11y_tile_back_face", useUnmergedTree = true)
      .assertIsDisplayed()
    val backDesc =
      composeTestRule
        .onNodeWithTag("book_a11y_tile")
        .fetchSemanticsNode()
        .config[SemanticsProperties.ContentDescription]
        .joinToString()
    assertTrue("Expected verso content description to mention publisher", backDesc.contains("Penguin"))

    composeTestRule.onNodeWithTag("book_a11y_tile").performClick()
    composeTestRule.mainClock.advanceTimeBy(400)
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("book_a11y_tile_back_face").assertDoesNotExist()
    assertEquals(0, clickCount)
  }

  @Test
  fun reduceMotionCrossfadesToVersoAndHidesFrontOverlay() {
    var clickCount = 0
    composeTestRule.setContent {
      CompositionLocalProvider(LocalAppLanguage provides AppLanguage.PORTUGUESE_BR) {
        DipeLibrisTheme(themeMode = AppThemeMode.INK, userReduceMotion = true) {
          Box(modifier = Modifier.width(120.dp)) {
            InteractiveBook3dCover(
              title = "A Hora da Estrela",
              author = "Clarice Lispector",
              coverUrls = emptyList(),
              editionKey = "ed_rm",
              publisherText = "Rocco",
              publicationYear = 1998,
              totalPages = 88,
              isSelected = true,
              testTag = "book_rm_tile",
              onClick = { clickCount++ },
              frontOverlay = { isShowingBack ->
                if (!isShowingBack) {
                  Text(
                    text = "BADGE",
                    modifier = Modifier.align(Alignment.TopStart).padding(4.dp).testTag("overlay_badge"),
                  )
                }
              },
            )
          }
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("overlay_badge", useUnmergedTree = true).assertIsDisplayed()

    composeTestRule.onNodeWithTag("book_rm_tile").performTouchInput { down(center) }
    composeTestRule.mainClock.advanceTimeBy(450)
    composeTestRule.waitForIdle()

    composeTestRule
      .onNodeWithTag("book_rm_tile_back_face", useUnmergedTree = true)
      .assertIsDisplayed()
    composeTestRule.onNodeWithTag("overlay_badge").assertDoesNotExist()

    composeTestRule.onNodeWithTag("book_rm_tile").performTouchInput { up() }
    composeTestRule.mainClock.advanceTimeBy(250)
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("book_rm_tile_back_face").assertDoesNotExist()
    composeTestRule.onNodeWithTag("overlay_badge", useUnmergedTree = true).assertIsDisplayed()
    assertEquals(0, clickCount)
  }

  @Test
  fun losingWindowFocusCancelsActiveFlipCleanly() {
    var windowFocused by mutableStateOf(true)
    val fakeWindowInfo =
      object : WindowInfo {
        override val isWindowFocused: Boolean
          get() = windowFocused
      }

    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
        LocalWindowInfo provides fakeWindowInfo,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.PAPER, userReduceMotion = false) {
          Box(modifier = Modifier.width(120.dp)) {
            InteractiveBook3dCover(
              title = "Capitães da Areia",
              author = "Jorge Amado",
              coverUrls = emptyList(),
              editionKey = "ed_focus",
              publisherText = "Companhia das Letras",
              publicationYear = 2008,
              totalPages = 280,
              testTag = "book_focus_tile",
            )
          }
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("book_focus_tile").performTouchInput { down(center) }
    composeTestRule.mainClock.advanceTimeBy(700)
    composeTestRule.waitForIdle()
    composeTestRule
      .onNodeWithTag("book_focus_tile_back_face", useUnmergedTree = true)
      .assertIsDisplayed()

    composeTestRule.runOnUiThread { windowFocused = false }
    composeTestRule.mainClock.advanceTimeBy(400)
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("book_focus_tile_back_face").assertDoesNotExist()
  }
}
