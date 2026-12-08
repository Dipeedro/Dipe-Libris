package com.example.core.sensory

import android.content.Context
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.core.data.local.preferences.DataStorePreferencesRepository
import com.example.core.data.local.preferences.PreferencesRepository
import com.example.core.data.local.preferences.UserPreferences
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.WindowWidthClass
import com.example.core.localization.LocalAppLanguage
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import com.example.core.model.LibraryViewMode
import com.example.core.model.TypographyPreset
import com.example.feature.library.LibraryFilterPill
import com.example.feature.library.QuickProgressSheet
import com.example.feature.settings.SettingsScreen
import com.example.feature.settings.SettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private class TestSensoryPreferencesRepository(
  initial: UserPreferences = UserPreferences(),
) : PreferencesRepository {
  private val state = MutableStateFlow(initial)
  override val preferences: Flow<UserPreferences> = state

  override suspend fun setLanguage(language: AppLanguage) {
    state.update { it.copy(language = language) }
  }

  override suspend fun setThemeMode(themeMode: AppThemeMode) {
    state.update { it.copy(themeMode = themeMode) }
  }

  override suspend fun setTypographyPreset(preset: TypographyPreset) {
    state.update { it.copy(typographyPreset = preset) }
  }

  override suspend fun setDefaultLibraryViewMode(viewMode: LibraryViewMode) {
    state.update { it.copy(defaultLibraryViewMode = viewMode) }
  }

  override suspend fun setReduceMotion(reduceMotion: Boolean) {
    state.update { it.copy(reduceMotion = reduceMotion) }
  }

  override suspend fun setSoundEffectsEnabled(enabled: Boolean) {
    state.update { it.copy(soundEffectsEnabled = enabled) }
  }

  override suspend fun setHapticFeedbackEnabled(enabled: Boolean) {
    state.update { it.copy(hapticFeedbackEnabled = enabled) }
  }

  override suspend fun setReaderIdentity(name: String, bio: String) {
    state.update { it.copy(readerName = name, readerBio = bio) }
  }
}

private class RecordingSoundEngine : SoundEngine {
  var preloadCount = 0
  val playedAssets = mutableListOf<SoundAsset>()
  var released = false

  override fun preload() {
    preloadCount++
  }

  override fun play(asset: SoundAsset): Boolean {
    playedAssets.add(asset)
    return true
  }

  override fun release() {
    released = true
  }
}

private class RecordingHapticPerformer : HapticPerformer {
  data class Call(val cue: HapticCue, val view: View?)

  val performed = mutableListOf<Call>()

  override fun perform(cue: HapticCue, anchorView: View?): Boolean {
    performed.add(Call(cue, anchorView))
    return anchorView != null
  }
}

private class RecordingSensoryController : SensoryFeedbackController {
  val events = mutableListOf<SensoryEvent>()

  override fun preload() = Unit

  override fun attachHostView(view: View) = Unit

  override fun detachHostView(view: View) = Unit

  override fun dispatch(event: SensoryEvent, anchorView: View?) {
    events.add(event)
  }

  override fun release() = Unit
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SensoryIdentityTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val testDispatcher = UnconfinedTestDispatcher()
  private lateinit var context: Context

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
    context = ApplicationProvider.getApplicationContext()
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun defaultUserPreferencesEnableSoundAndHapticsAndDataStorePersistsToggles() = runTest {
    val defaults = UserPreferences()
    assertTrue(defaults.soundEffectsEnabled)
    assertTrue(defaults.hapticFeedbackEnabled)

    val repo = DataStorePreferencesRepository(context)
    val viewModel = SettingsViewModel(repo)
    val collector = backgroundScope.launch(testDispatcher) { viewModel.preferences.collect {} }

    val initial = viewModel.preferences.first()
    assertTrue(initial.soundEffectsEnabled)
    assertTrue(initial.hapticFeedbackEnabled)

    viewModel.setSoundEffectsEnabled(false)
    val soundDisabled = viewModel.preferences.first { !it.soundEffectsEnabled }
    assertFalse(soundDisabled.soundEffectsEnabled)
    assertTrue(soundDisabled.hapticFeedbackEnabled)

    viewModel.setHapticFeedbackEnabled(false)
    val bothDisabled = viewModel.preferences.first { !it.hapticFeedbackEnabled }
    assertFalse(bothDisabled.soundEffectsEnabled)
    assertFalse(bothDisabled.hapticFeedbackEnabled)

    // Re-enable cleanly
    viewModel.setSoundEffectsEnabled(true)
    viewModel.setHapticFeedbackEnabled(true)
    val reEnabled =
      viewModel.preferences.first { it.soundEffectsEnabled && it.hapticFeedbackEnabled }
    assertTrue(reEnabled.soundEffectsEnabled)
    assertTrue(reEnabled.hapticFeedbackEnabled)

    collector.cancel()
  }

  @Test
  fun controllerMapsDistinctEventsHonorsCooldownAndGatesSoundAndHapticIndependently() = runTest {
    val prefs = TestSensoryPreferencesRepository()
    val sound = RecordingSoundEngine()
    val haptic = RecordingHapticPerformer()
    var nowMs = 1_000L
    val controller =
      AndroidSensoryFeedbackController(
        preferencesRepository = prefs,
        soundEngine = sound,
        hapticPerformer = haptic,
        uptimeMillisProvider = { nowMs },
      )
    val hostView = View(context)
    controller.attachHostView(hostView)

    // Nav vs Filter vs BookOpened vs ProgressSaved vs Error vs Completion produce distinct assets/cues
    controller.dispatch(SensoryEvent.NavTabSelected)
    nowMs += 200L
    controller.dispatch(SensoryEvent.FilterChipToggled)
    nowMs += 250L
    controller.dispatch(SensoryEvent.BookOpened)
    nowMs += 250L
    controller.dispatch(SensoryEvent.ProgressSaved)
    nowMs += 250L
    controller.dispatch(SensoryEvent.ValidationRejected)
    nowMs += 250L
    controller.dispatch(SensoryEvent.FavoriteToggled(isFavorite = true))
    nowMs += 250L
    controller.dispatch(SensoryEvent.FavoriteToggled(isFavorite = false))
    nowMs += 250L
    controller.dispatch(SensoryEvent.ReadingCompleted)

    assertEquals(
      listOf(
        SoundAsset.NAV_TICK,
        SoundAsset.FILTER_TAP,
        SoundAsset.BOOK_OPEN,
        SoundAsset.PROGRESS_SAVE,
        SoundAsset.GENTLE_ERROR,
        SoundAsset.FAVORITE_ON,
        SoundAsset.FAVORITE_OFF,
        SoundAsset.READING_COMPLETE,
      ),
      sound.playedAssets,
    )
    assertEquals(
      listOf(
        HapticCue.LIGHT_TICK,
        HapticCue.LIGHT_TICK,
        HapticCue.CONTEXT_TAP,
        HapticCue.CONFIRM,
        HapticCue.REJECT,
        HapticCue.CONTEXT_TAP,
        HapticCue.LIGHT_TICK,
        HapticCue.CONFIRM,
      ),
      haptic.performed.map { it.cue },
    )
    assertTrue(haptic.performed.all { it.view === hostView })

    // Cooldown suppression for rapid repeated NavTabSelected (< 80ms)
    sound.playedAssets.clear()
    haptic.performed.clear()
    nowMs += 300L
    controller.dispatch(SensoryEvent.NavTabSelected)
    nowMs += 20L
    controller.dispatch(SensoryEvent.NavTabSelected)
    assertEquals(1, sound.playedAssets.size)
    assertEquals(1, haptic.performed.size)

    // Independent gating: sound OFF, haptics ON
    prefs.setSoundEffectsEnabled(false)
    sound.playedAssets.clear()
    haptic.performed.clear()
    nowMs += 300L
    controller.dispatch(SensoryEvent.ProgressSaved)
    assertTrue(sound.playedAssets.isEmpty())
    assertEquals(listOf(HapticCue.CONFIRM), haptic.performed.map { it.cue })

    // Independent gating: sound ON, haptics OFF
    prefs.setSoundEffectsEnabled(true)
    prefs.setHapticFeedbackEnabled(false)
    sound.playedAssets.clear()
    haptic.performed.clear()
    nowMs += 300L
    controller.dispatch(SensoryEvent.ProgressSaved)
    assertEquals(listOf(SoundAsset.PROGRESS_SAVE), sound.playedAssets)
    assertTrue(haptic.performed.isEmpty())

    // Explicit anchorView overrides attached hostView (important for modal dialogs/sheets)
    prefs.setHapticFeedbackEnabled(true)
    val sheetView = View(context)
    nowMs += 300L
    controller.dispatch(SensoryEvent.ProgressStepped, anchorView = sheetView)
    assertTrue(haptic.performed.single().view === sheetView)

    controller.release()
    assertTrue(sound.released)
  }

  @Test
  fun hapticPerformerResolvesApi24AndApi30ConstantsProperly() {
    assertEquals(
      HapticFeedbackConstants.CLOCK_TICK,
      AndroidHapticPerformer.resolveHapticConstant(HapticCue.LIGHT_TICK, Build.VERSION_CODES.O),
    )
    assertEquals(
      HapticFeedbackConstants.VIRTUAL_KEY,
      AndroidHapticPerformer.resolveHapticConstant(HapticCue.CONFIRM, Build.VERSION_CODES.P),
    )
    assertEquals(
      HapticFeedbackConstants.CONFIRM,
      AndroidHapticPerformer.resolveHapticConstant(HapticCue.CONFIRM, Build.VERSION_CODES.R),
    )
    assertEquals(
      HapticFeedbackConstants.REJECT,
      AndroidHapticPerformer.resolveHapticConstant(HapticCue.REJECT, Build.VERSION_CODES.R),
    )
    assertEquals(
      HapticFeedbackConstants.GESTURE_END,
      AndroidHapticPerformer.resolveHapticConstant(HapticCue.GESTURE_END, Build.VERSION_CODES.R),
    )
  }

  @Test
  fun libraryFilterPillDispatchesFilterChipToggledOnClick() {
    val recording = RecordingSensoryController()
    var clicks = 0

    composeTestRule.setContent {
      CompositionLocalProvider(LocalAppLanguage provides AppLanguage.PORTUGUESE_BR) {
        DipeLibrisTheme(themeMode = AppThemeMode.PAPER, sensoryFeedbackController = recording) {
          LibraryFilterPill(
            label = "Favorito",
            selected = false,
            onClick = { clicks++ },
            modifier = Modifier.testTag("test_filter_pill"),
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    assertTrue(recording.events.isEmpty())

    composeTestRule.onNodeWithTag("test_filter_pill").performClick()
    composeTestRule.waitForIdle()

    assertEquals(1, clicks)
    assertEquals(listOf(SensoryEvent.FilterChipToggled), recording.events)
  }

  @Test
  fun quickProgressSheetEmitsSensoryEventsAcrossNormalAndReduceMotionFlows() {
    val recording = RecordingSensoryController()
    var savedPage: Int? = null
    var savedTotal: Int? = null
    var finishedCount = 0

    composeTestRule.setContent {
      CompositionLocalProvider(LocalAppLanguage provides AppLanguage.PORTUGUESE_BR) {
        DipeLibrisTheme(
          themeMode = AppThemeMode.PAPER,
          userReduceMotion = true,
          sensoryFeedbackController = recording,
        ) {
          QuickProgressSheet(
            bookTitle = "Memórias Póstumas de Brás Cubas",
            initialPage = 40,
            totalPages = null,
            initialPercent = 18f,
            requireTotalPagesIfMissing = true,
            onDismiss = {},
            onSavePage = { page, _ -> savedPage = page },
            onSavePageWithTotal = { page, _, total ->
              savedPage = page
              savedTotal = total
            },
            onMarkFinished = { finishedCount++ },
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    assertEquals(listOf(SensoryEvent.SheetOpened), recording.events)

    composeTestRule.onNodeWithTag("progress_step_plus_10").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertTrue(recording.events.contains(SensoryEvent.ProgressStepped))

    // Force validation error: missing required totalPages
    composeTestRule.onNodeWithTag("progress_save_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertTrue(recording.events.contains(SensoryEvent.ValidationRejected))

    // Valid save after providing totalPages
    composeTestRule.onNodeWithTag("progress_total_pages_input").performScrollTo().performTextReplacement("220")
    composeTestRule.onNodeWithTag("progress_save_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertEquals(50, savedPage)
    assertEquals(220, savedTotal)
    assertTrue(recording.events.contains(SensoryEvent.ProgressSaved))

    // Complete reading confirmation
    composeTestRule.onNodeWithTag("progress_complete_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("progress_complete_confirm_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals(1, finishedCount)
    assertTrue(recording.events.contains(SensoryEvent.ReadingCompleted))
  }

  @Test
  fun settingsScreenTogglesSoundAndHapticsIndependently() {
    var prefs by mutableStateOf(UserPreferences(soundEffectsEnabled = true, hapticFeedbackEnabled = true))

    composeTestRule.setContent {
      CompositionLocalProvider(LocalAppLanguage provides AppLanguage.PORTUGUESE_BR) {
        DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
          SettingsScreen(
            preferences = prefs,
            widthClass = WindowWidthClass.COMPACT,
            onSelectLanguage = {},
            onSelectTheme = {},
            onSelectTypography = {},
            onSelectDefaultLibraryView = {},
            onToggleReduceMotion = {},
            onToggleSoundEffects = { prefs = prefs.copy(soundEffectsEnabled = it) },
            onToggleHapticFeedback = { prefs = prefs.copy(hapticFeedbackEnabled = it) },
            onNavigateBack = {},
          )
        }
      }
    }

    composeTestRule
      .onNodeWithTag("settings_lazy_column")
      .performScrollToNode(hasTestTag("settings_haptic_feedback_switch"))

    composeTestRule.onNodeWithTag("settings_sound_effects_switch").assertIsOn()
    composeTestRule.onNodeWithTag("settings_haptic_feedback_switch").assertIsOn()

    composeTestRule.onNodeWithTag("settings_sound_effects_switch").performClick()
    composeTestRule.waitForIdle()
    assertFalse(prefs.soundEffectsEnabled)
    assertTrue(prefs.hapticFeedbackEnabled)
    composeTestRule.onNodeWithTag("settings_sound_effects_switch").assertIsOff()
    composeTestRule.onNodeWithTag("settings_haptic_feedback_switch").assertIsOn()

    composeTestRule.onNodeWithTag("settings_haptic_feedback_switch").performClick()
    composeTestRule.waitForIdle()
    assertFalse(prefs.soundEffectsEnabled)
    assertFalse(prefs.hapticFeedbackEnabled)
    composeTestRule.onNodeWithTag("settings_haptic_feedback_switch").assertIsOff()
  }
}
