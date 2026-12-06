package com.example.core.designsystem

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import com.example.R
import com.example.core.designsystem.components.BookBackCoverSurface
import com.example.core.designsystem.components.BookCoverAnalyzer
import com.example.core.designsystem.components.BookCoverArtwork
import com.example.core.designsystem.components.CompactEditorialSearchPill
import com.example.core.designsystem.components.EditorialEmptyState
import com.example.core.designsystem.components.EditorialMasthead
import com.example.core.designsystem.components.EditorialMetadataStrip
import com.example.core.designsystem.components.EditorialModalBottomSheet
import com.example.core.designsystem.components.EditorialSectionHeader
import com.example.core.designsystem.components.EditorialSubscreenTopBar
import com.example.core.designsystem.components.MicroMetadataItem
import com.example.core.designsystem.components.MinimalLanguageBadge
import com.example.core.designsystem.components.resolveBackArtworkRenderPalette
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import com.example.core.model.BookDetailAggregate
import com.example.core.model.CatalogBook
import com.example.core.model.DiaryEntry
import com.example.core.model.ReadingStatus
import com.example.core.model.TypographyPreset
import com.example.core.model.Work
import com.example.feature.diary.DiaryScreen
import com.example.feature.diary.DiaryUiState
import com.example.feature.diary.NewDiaryEntrySheet
import com.example.feature.library.BookDetailActions
import com.example.feature.library.BookDetailModalHost
import com.example.feature.library.BookDetailModalState
import com.example.navigation.DipeShellSnackbar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h915dp-port-xxhdpi")
class SharedComponentsTypographyAndScopeTest {

  @get:Rule val composeTestRule = createComposeRule()

  private fun ptContext(): Context =
    LocaleManager.createLocalizedContext(
      ApplicationProvider.getApplicationContext(),
      AppLanguage.PORTUGUESE_BR,
    )

  @Composable
  private fun PtLocalizedScope(content: @Composable () -> Unit) {
    val localized = remember { ptContext() }
    CompositionLocalProvider(
      LocalContext provides localized,
      LocalConfiguration provides localized.resources.configuration,
      LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
    ) {
      content()
    }
  }

  private fun SemanticsNodeInteraction.resolvedTextStyle(): TextStyle {
    val results = mutableListOf<TextLayoutResult>()
    val node = fetchSemanticsNode()
    val action = node.config[SemanticsActions.GetTextLayoutResult]
    action.action?.invoke(results)
    assertTrue("Expected TextLayoutResult on semantics node", results.isNotEmpty())
    return results.first().layoutInput.style
  }

  private fun sampleBookDetailActions(): BookDetailActions =
    BookDetailActions(
      onToggleFavorite = {},
      onUpdateStatus = {},
      onOpenDiary = {},
      onConfirmDelete = {},
      onNavigateBack = {},
      onSelectEdition = {},
      onUpdateWorkMetadata = { _, _ -> },
      onAddEdition = {},
      onUpdateEdition = { _, _, _ -> },
      onSetPrimaryEdition = {},
      onDeleteEdition = {},
      onAddCopy = { _, _ -> },
      onUpdateCopy = { _, _ -> },
      onDeleteCopy = {},
      onStartJourney = { _, _ -> },
      onStartReread = { _, _ -> },
      onUpdateProgressByPage = { _, _, _ -> },
      onUpdateProgressByPercent = { _, _, _ -> },
      onPauseJourney = {},
      onResumeJourney = {},
      onCompleteJourney = {},
      onCompleteJourneyWithUndo = { _, _ -> },
      onProgressUpdated = {},
      onSwitchActiveCopy = { _, _ -> },
      onCheckMetadataUpdates = {},
      onAcceptSuggestion = {},
      onRejectSuggestion = {},
      onUpdateWorkDetails = {},
    )

  @Test
  fun sharedFunctionalComponentsStayOnInterWhileEditorialHeadersFollowPresetAcrossAllPresets() {
    var activePreset by mutableStateOf(TypographyPreset.CLASSIC_EDITORIAL)

    composeTestRule.setContent {
      PtLocalizedScope {
        val prefix = activePreset.name
        DipeLibrisTheme(typographyPreset = activePreset) {
          Column {
            EditorialMasthead(
              title = "${prefix}_Masthead",
              subtitle = "${prefix}_Subtitle",
            )
            EditorialSubscreenTopBar(
              title = "${prefix}_TopBar",
              backButtonTag = "${prefix}_back",
              onNavigateBack = {},
            )
            EditorialSectionHeader(
              title = "${prefix}_Section",
              actionLabel = "${prefix}_Action",
              onAction = {},
            )
            EditorialMetadataStrip(
              items = listOf("${prefix}_Label" to "${prefix}_320"),
            )
            EditorialEmptyState(
              icon = Icons.Outlined.AutoStories,
              title = "${prefix}_EmptyTitle",
              body = "${prefix}_EmptyBody",
              actionLabel = "${prefix}_EmptyAction",
              onAction = {},
            )
            CompactEditorialSearchPill(
              query = "",
              onQueryChange = {},
              placeholder = "${prefix}_SearchPlaceholder",
              clearContentDescription = "Limpar",
              inputTestTag = "${prefix}_search_input",
            )
          }
        }
      }
    }

    TypographyPreset.entries.forEach { preset ->
      activePreset = preset
      composeTestRule.waitForIdle()

      val expectedDisplay = displayFontFamilyFor(preset)
      val prefix = preset.name

      assertEquals(expectedDisplay, composeTestRule.onNodeWithText("${prefix}_Masthead").resolvedTextStyle().fontFamily)
      assertEquals(InterFontFamily, composeTestRule.onNodeWithText("${prefix}_Subtitle").resolvedTextStyle().fontFamily)
      assertEquals(expectedDisplay, composeTestRule.onNodeWithText("${prefix}_TopBar").resolvedTextStyle().fontFamily)
      assertEquals(JetBrainsMonoFontFamily, composeTestRule.onNodeWithText("${prefix}_SECTION").resolvedTextStyle().fontFamily)
      assertEquals(InterFontFamily, composeTestRule.onNodeWithText("${prefix}_Action").resolvedTextStyle().fontFamily)
      assertEquals(JetBrainsMonoFontFamily, composeTestRule.onNodeWithText("${prefix}_LABEL").resolvedTextStyle().fontFamily)

      val stripValueStyle = composeTestRule.onNodeWithText("${prefix}_320").resolvedTextStyle()
      assertEquals(InterFontFamily, stripValueStyle.fontFamily)
      assertEquals("tnum", stripValueStyle.fontFeatureSettings)

      assertEquals(expectedDisplay, composeTestRule.onNodeWithText("${prefix}_EmptyTitle").resolvedTextStyle().fontFamily)
      assertEquals(InterFontFamily, composeTestRule.onNodeWithText("${prefix}_EmptyBody").resolvedTextStyle().fontFamily)
      assertEquals(InterFontFamily, composeTestRule.onNodeWithText("${prefix}_EmptyAction").resolvedTextStyle().fontFamily)
      assertEquals(InterFontFamily, composeTestRule.onNodeWithText("${prefix}_SearchPlaceholder").resolvedTextStyle().fontFamily)
    }
  }

  @Test
  fun bibliographicMicroComponentsUseMonoMetadataCompactAndPreserveExplicitOverrides() {
    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme(typographyPreset = TypographyPreset.LITERARY_PRESS) {
          Column {
            MinimalLanguageBadge(languageTag = "en")
            MicroMetadataItem(
              icon = Icons.Outlined.Layers,
              text = "2 edições",
            )
            MicroMetadataItem(
              icon = Icons.Outlined.Layers,
              text = "Override Inter",
              textStyle = DipeTheme.typography.uiLabelMedium,
            )
            BookCoverArtwork(
              title = "O Cortiço",
              author = "Aluísio Azevedo",
              isFavorite = false,
              widthHintDp = 160.dp,
              modifier = Modifier.size(width = 160.dp, height = 240.dp),
            )
          }
        }
      }
    }

    val badgeStyle = composeTestRule.onNodeWithText("EN").resolvedTextStyle()
    assertEquals(JetBrainsMonoFontFamily, badgeStyle.fontFamily)
    assertEquals(11.sp, badgeStyle.fontSize)
    assertEquals(15.sp, badgeStyle.lineHeight)

    val defaultMicroStyle = composeTestRule.onNodeWithText("2 edições").resolvedTextStyle()
    assertEquals(JetBrainsMonoFontFamily, defaultMicroStyle.fontFamily)
    assertEquals(11.sp, defaultMicroStyle.fontSize)
    assertEquals(15.sp, defaultMicroStyle.lineHeight)

    val overriddenMicroStyle = composeTestRule.onNodeWithText("Override Inter").resolvedTextStyle()
    assertEquals(InterFontFamily, overriddenMicroStyle.fontFamily)

    assertEquals(CormorantGaramondFontFamily, composeTestRule.onNodeWithText("O Cortiço").resolvedTextStyle().fontFamily)
    assertEquals(JetBrainsMonoFontFamily, composeTestRule.onNodeWithText("ALUÍSIO AZEVEDO").resolvedTextStyle().fontFamily)
  }

  @Test
  fun modalBottomSheetAlertDialogAndDropdownMenuPropagateDipeTypographyScope() {
    var sheetUiFamily: FontFamily? = null
    var sheetBookFamily: FontFamily? = null
    var sheetEditorialFamily: FontFamily? = null
    var dialogDisplayFamily: FontFamily? = null
    var dialogUiFamily: FontFamily? = null
    var menuDisplayFamily: FontFamily? = null
    var menuUiFamily: FontFamily? = null

    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme(typographyPreset = TypographyPreset.CLASSIC_EDITORIAL) {
          DipeTypographyScope(presetOverride = TypographyPreset.LITERARY_PRESS) {
            EditorialModalBottomSheet(onDismissRequest = {}) {
              sheetUiFamily = DipeTheme.typography.uiBody.fontFamily
              sheetBookFamily = DipeTheme.typography.bookCardTitle.fontFamily
              sheetEditorialFamily = DipeTheme.typography.editorial.synopsisBody.fontFamily
              Text(text = "Conteúdo da folha", style = DipeTheme.typography.bookCardTitle)
            }

            AlertDialog(
              onDismissRequest = {},
              title = {
                dialogDisplayFamily = MaterialTheme.typography.headlineSmall.fontFamily
                Text(text = "Diálogo editorial", style = MaterialTheme.typography.headlineSmall)
              },
              text = {
                dialogUiFamily = DipeTheme.typography.uiBody.fontFamily
                Text(text = "Mensagem funcional", style = DipeTheme.typography.uiBody)
              },
              confirmButton = {},
            )

            DropdownMenu(expanded = true, onDismissRequest = {}) {
              DropdownMenuItem(
                text = {
                  menuDisplayFamily = DipeTheme.typography.displayFontFamily
                  menuUiFamily = DipeTheme.typography.uiBody.fontFamily
                  Text(text = "Ação do menu", style = DipeTheme.typography.uiBody)
                },
                onClick = {},
              )
            }
          }
        }
      }
    }

    composeTestRule.waitForIdle()
    assertEquals(InterFontFamily, sheetUiFamily)
    assertEquals(CormorantGaramondFontFamily, sheetBookFamily)
    assertEquals(LibronFontFamily, sheetEditorialFamily)
    assertEquals(CormorantGaramondFontFamily, composeTestRule.onNodeWithText("Conteúdo da folha").resolvedTextStyle().fontFamily)

    assertEquals(CormorantGaramondFontFamily, dialogDisplayFamily)
    assertEquals(InterFontFamily, dialogUiFamily)
    assertEquals(CormorantGaramondFontFamily, composeTestRule.onNodeWithText("Diálogo editorial").resolvedTextStyle().fontFamily)
    assertEquals(InterFontFamily, composeTestRule.onNodeWithText("Mensagem funcional").resolvedTextStyle().fontFamily)

    assertEquals(CormorantGaramondFontFamily, menuDisplayFamily)
    assertEquals(InterFontFamily, menuUiFamily)
    assertEquals(InterFontFamily, composeTestRule.onNodeWithText("Ação do menu").resolvedTextStyle().fontFamily)
  }

  @Test
  fun bookDetailModalHostPropagatesWorkPresetOverrideToDialogsAndSheetsWithoutOverwritingGlobalPreset() {
    val overrideWork =
      Work(
        id = 10L,
        title = "A Hora da Estrela",
        author = "Clarice Lispector",
        status = ReadingStatus.READING,
        typographyPresetOverride = TypographyPreset.LITERARY_PRESS,
      )
    val defaultWork = overrideWork.copy(id = 11L, typographyPresetOverride = null)

    var globalPreset by mutableStateOf(TypographyPreset.CLASSIC_EDITORIAL)
    var currentWork by mutableStateOf(overrideWork)
    val modalState = BookDetailModalState().apply { showDeleteConfirmation = true }

    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme(typographyPreset = globalPreset) {
          BookDetailModalHost(
            detail =
              BookDetailAggregate(
                work = currentWork,
                editions = emptyList(),
                activeJourney = null,
                journeys = emptyList(),
              ),
            focusedEdition = null,
            modalState = modalState,
            actions = sampleBookDetailActions(),
            onSelectAndScrollToEdition = {},
          )
        }
      }
    }

    val deleteBookTitle = ptContext().getString(R.string.book_delete_confirm_title)
    composeTestRule.onNodeWithTag("book_delete_confirm_dialog").assertIsDisplayed()
    assertEquals(
      CormorantGaramondFontFamily,
      composeTestRule.onNodeWithText(deleteBookTitle).resolvedTextStyle().fontFamily,
    )

    // When override is null, hosted modal preserves the global preset (MODERN_ARCHIVE -> Lora)
    globalPreset = TypographyPreset.MODERN_ARCHIVE
    currentWork = defaultWork
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("book_delete_confirm_dialog").assertIsDisplayed()
    assertEquals(
      LoraFontFamily,
      composeTestRule.onNodeWithText(deleteBookTitle).resolvedTextStyle().fontFamily,
    )
  }

  @Test
  fun newDiaryEntrySheetPropagatesBookPresetOverrideAndPreservesGlobalDefaultWhenNull() {
    var globalPreset by mutableStateOf(TypographyPreset.CLASSIC_EDITORIAL)
    var sheetOverride by mutableStateOf<TypographyPreset?>(TypographyPreset.LITERARY_PRESS)

    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme(typographyPreset = globalPreset) {
          NewDiaryEntrySheet(
            bookTitle = "Grande Sertão: Veredas",
            presetOverride = sheetOverride,
            onDismiss = {},
            onSave = {},
          )
        }
      }
    }

    val diarySheetTitle = ptContext().getString(R.string.diary_sheet_title)
    assertEquals(
      CormorantGaramondFontFamily,
      composeTestRule.onNodeWithText(diarySheetTitle).resolvedTextStyle().fontFamily,
    )

    globalPreset = TypographyPreset.MODERN_ARCHIVE
    sheetOverride = null
    composeTestRule.waitForIdle()

    assertEquals(
      LoraFontFamily,
      composeTestRule.onNodeWithText(diarySheetTitle).resolvedTextStyle().fontFamily,
    )
  }

  @Test
  fun diaryDeleteDialogPropagatesBookPresetOverride() {
    val book =
      CatalogBook(
        work =
          Work(
            id = 99L,
            title = "Grande Sertão: Veredas",
            author = "Guimarães Rosa",
            status = ReadingStatus.READING,
            typographyPresetOverride = TypographyPreset.LITERARY_PRESS,
          ),
        primaryEdition = null,
        primaryCopy = null,
      )
    val entry =
      DiaryEntry(
        id = 101L,
        workId = 99L,
        content = "Nonada.",
        createdAtEpochMillis = 10_000L,
      )

    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme(typographyPreset = TypographyPreset.CLASSIC_EDITORIAL) {
          DiaryScreen(
            uiState = DiaryUiState.Loaded(book = book, entries = listOf(entry)),
            widthClass = WindowWidthClass.COMPACT,
            onOpenNewEntry = {},
            onDeleteEntry = {},
            onNavigateBack = {},
          )
        }
      }
    }

    composeTestRule.onNodeWithTag("diary_delete_101").performClick()
    composeTestRule.onNodeWithTag("diary_delete_confirm_dialog").assertIsDisplayed()
    val deleteDiaryTitle = ptContext().getString(R.string.diary_delete_confirm_title)
    val dialogTitleStyle =
      composeTestRule.onNodeWithText(deleteDiaryTitle).resolvedTextStyle()
    assertEquals(CormorantGaramondFontFamily, dialogTitleStyle.fontFamily)
  }

  @Test
  fun allFourThemesRenderSharedComponentsAndBackArtworkPreservesColophonTypography() {
    val bmp = Bitmap.createBitmap(24, 36, Bitmap.Config.ARGB_8888).apply {
      for (y in 0 until height) {
        for (x in 0 until width) {
          setPixel(x, y, AndroidColor.rgb(34, 52, 74))
        }
      }
    }
    val analysis = BookCoverAnalyzer.analyzeSoftwareBitmap(bmp)!!
    bmp.recycle()
    val renderPalette = resolveBackArtworkRenderPalette(analysis, isDarkTheme = false)

    var activeTheme by mutableStateOf(AppThemeMode.PAPER)

    composeTestRule.setContent {
      PtLocalizedScope {
        val themeMode = activeTheme
        DipeLibrisTheme(
          themeMode = themeMode,
          typographyPreset = TypographyPreset.LITERARY_PRESS,
        ) {
          Column {
            EditorialSectionHeader(
              title = "${themeMode.name}_SEC",
              actionLabel = "${themeMode.name}_ACT",
              onAction = {},
            )
            EditorialEmptyState(
              icon = Icons.Outlined.AutoStories,
              title = "${themeMode.name}_TITLE",
              body = "${themeMode.name}_BODY",
              actionLabel = "${themeMode.name}_BTN",
              onAction = {},
            )
            BookBackCoverSurface(
              analysis = analysis,
              renderPalette = renderPalette,
              publisherText = "Editora 34",
              yearValue = 2021,
              pagesText = "288 p.",
              flipProgressProvider = { 1f },
              reduceMotion = true,
              shape = RoundedCornerShape(6.dp),
              modifier = Modifier.size(width = 160.dp, height = 240.dp),
            )
          }
        }
      }
    }

    AppThemeMode.entries.forEach { themeMode ->
      activeTheme = themeMode
      composeTestRule.waitForIdle()

      assertEquals(InterFontFamily, composeTestRule.onNodeWithText("${themeMode.name}_ACT").resolvedTextStyle().fontFamily)
      assertEquals(InterFontFamily, composeTestRule.onNodeWithText("${themeMode.name}_BODY").resolvedTextStyle().fontFamily)
      assertEquals(InterFontFamily, composeTestRule.onNodeWithText("${themeMode.name}_BTN").resolvedTextStyle().fontFamily)
      assertEquals(CormorantGaramondFontFamily, composeTestRule.onNodeWithText("${themeMode.name}_TITLE").resolvedTextStyle().fontFamily)

      composeTestRule.onNodeWithText("Editora 34").assertIsDisplayed()
      val yearStyle = composeTestRule.onNodeWithText("2021").resolvedTextStyle()
      assertEquals(JetBrainsMonoFontFamily, yearStyle.fontFamily)
      assertEquals("tnum", yearStyle.fontFeatureSettings)
    }
  }

  @Test
  fun shellSnackbarUsesInterUiBodyAndUiLabelAcrossAllPresetsWithoutAlteringOuterMaterialTypography() {
    var activePreset by mutableStateOf(TypographyPreset.CLASSIC_EDITORIAL)

    composeTestRule.setContent {
      val hostState = remember { SnackbarHostState() }
      LaunchedEffect(activePreset) {
        hostState.currentSnackbarData?.dismiss()
        hostState.showSnackbar(
          message = "Progresso salvo (${activePreset.name})",
          actionLabel = "Desfazer (${activePreset.name})",
          duration = SnackbarDuration.Indefinite,
        )
      }

      PtLocalizedScope {
        DipeLibrisTheme(typographyPreset = activePreset) {
          Column {
            Text(
              text = "Corpo externo (${activePreset.name})",
              style = MaterialTheme.typography.bodyMedium,
            )
            Text(
              text = "Rótulo externo (${activePreset.name})",
              style = MaterialTheme.typography.labelLarge,
            )
            SnackbarHost(hostState = hostState) { data ->
              DipeShellSnackbar(data = data)
            }
          }
        }
      }
    }

    TypographyPreset.entries.forEach { preset ->
      activePreset = preset
      composeTestRule.waitForIdle()

      val messageStyle =
        composeTestRule.onNodeWithText("Progresso salvo (${preset.name})").resolvedTextStyle()
      assertEquals(InterFontFamily, messageStyle.fontFamily)
      assertEquals(FontWeight.Normal, messageStyle.fontWeight)
      assertEquals(14.sp, messageStyle.fontSize)
      assertEquals(21.sp, messageStyle.lineHeight)

      val actionStyle =
        composeTestRule.onNodeWithText("Desfazer (${preset.name})").resolvedTextStyle()
      assertEquals(InterFontFamily, actionStyle.fontFamily)
      assertEquals(FontWeight.Medium, actionStyle.fontWeight)
      assertEquals(13.sp, actionStyle.fontSize)
      assertEquals(18.sp, actionStyle.lineHeight)

      val expectedOuterBodyFamily = bodyFontFamilyFor(preset)
      assertEquals(
        expectedOuterBodyFamily,
        composeTestRule.onNodeWithText("Corpo externo (${preset.name})").resolvedTextStyle().fontFamily,
      )
      assertEquals(
        expectedOuterBodyFamily,
        composeTestRule.onNodeWithText("Rótulo externo (${preset.name})").resolvedTextStyle().fontFamily,
      )
    }
  }

  @Test
  fun shellSnackbarPreservesActionBehaviorAndWorksAcrossAllFourThemes() {
    var activeTheme by mutableStateOf(AppThemeMode.PAPER)
    val performedForThemes = mutableListOf<AppThemeMode>()

    composeTestRule.setContent {
      val hostState = remember { SnackbarHostState() }
      LaunchedEffect(activeTheme) {
        val currentTheme = activeTheme
        hostState.currentSnackbarData?.dismiss()
        val result =
          hostState.showSnackbar(
            message = "Leitura concluída (${currentTheme.name})",
            actionLabel = "Desfazer (${currentTheme.name})",
            duration = SnackbarDuration.Indefinite,
          )
        if (result == SnackbarResult.ActionPerformed) {
          performedForThemes += currentTheme
        }
      }

      PtLocalizedScope {
        DipeLibrisTheme(
          themeMode = activeTheme,
          typographyPreset = TypographyPreset.LITERARY_PRESS,
        ) {
          SnackbarHost(hostState = hostState) { data ->
            DipeShellSnackbar(data = data)
          }
        }
      }
    }

    AppThemeMode.entries.forEach { themeMode ->
      activeTheme = themeMode
      composeTestRule.waitForIdle()

      assertEquals(
        InterFontFamily,
        composeTestRule.onNodeWithText("Leitura concluída (${themeMode.name})").resolvedTextStyle().fontFamily,
      )
      val actionNode = composeTestRule.onNodeWithText("Desfazer (${themeMode.name})")
      assertEquals(InterFontFamily, actionNode.resolvedTextStyle().fontFamily)

      actionNode.performClick()
      composeTestRule.waitForIdle()
      assertTrue(
        "Expected SnackbarResult.ActionPerformed for $themeMode",
        performedForThemes.contains(themeMode),
      )
    }
  }
}
