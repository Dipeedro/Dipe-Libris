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
import com.example.core.designsystem.components.BackTypographyStyle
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
import com.example.core.model.Edition
import com.example.core.model.ReadingStatus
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
      onUpdateWorkMetadata = { _, _, _, onResult -> onResult(true) },
      onAddEdition = { _, onResult -> onResult(true) },
      onUpdateEdition = { _, _, _, onResult -> onResult(true) },
      onSetPrimaryEdition = {},
      onDeleteEdition = { _, onResult -> onResult(true) },
      onAddCopy = { _, _, onResult -> onResult(true) },
      onUpdateCopy = { _, _, onResult -> onResult(true) },
      onDeleteCopy = { _, onResult -> onResult(true) },
      onStartJourney = { _, _, onResult -> onResult(true) },
      onStartReread = { _, _, onResult -> onResult(true) },
      onUpdateProgressByPage = { _, _, _, onResult -> onResult(true) },
      onUpdateProgressByPercent = { _, _, _, onResult -> onResult(true) },
      onPauseJourney = {},
      onResumeJourney = {},
      onCompleteJourney = {},
      onCompleteJourneyWithUndo = { _, _, onResult -> onResult(true) },
      onProgressUpdated = {},
      onSwitchActiveCopy = { _, _ -> },
      onCheckMetadataUpdates = {},
      onAcceptSuggestion = {},
      onRejectSuggestion = {},
      onUpdateWorkDetails = { _, onResult -> onResult(true) },
    )

  @Test
  fun sharedFunctionalComponentsStayOnInterWhileEditorialHeadersUseLibron() {
    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme {
          Column {
            EditorialMasthead(
              title = "CE_Masthead",
              subtitle = "CE_Subtitle",
            )
            EditorialSubscreenTopBar(
              title = "CE_TopBar",
              backButtonTag = "CE_back",
              onNavigateBack = {},
            )
            EditorialSectionHeader(
              title = "CE_Section",
              actionLabel = "CE_Action",
              onAction = {},
            )
            EditorialMetadataStrip(
              items = listOf("CE_Label" to "CE_320"),
            )
            EditorialEmptyState(
              icon = Icons.Outlined.AutoStories,
              title = "CE_EmptyTitle",
              body = "CE_EmptyBody",
              actionLabel = "CE_EmptyAction",
              onAction = {},
            )
            CompactEditorialSearchPill(
              query = "",
              onQueryChange = {},
              placeholder = "CE_SearchPlaceholder",
              clearContentDescription = "Limpar",
              inputTestTag = "CE_search_input",
            )
          }
        }
      }
    }

    assertEquals(LibronFontFamily, composeTestRule.onNodeWithText("CE_Masthead").resolvedTextStyle().fontFamily)
    assertEquals(AlloFontFamily, composeTestRule.onNodeWithText("CE_Subtitle").resolvedTextStyle().fontFamily)
    assertEquals(LibronFontFamily, composeTestRule.onNodeWithText("CE_TopBar").resolvedTextStyle().fontFamily)
    assertEquals(AlloFontFamily, composeTestRule.onNodeWithText("CE_SECTION").resolvedTextStyle().fontFamily)
    assertEquals(AlloFontFamily, composeTestRule.onNodeWithText("CE_Action").resolvedTextStyle().fontFamily)
    assertEquals(AlloFontFamily, composeTestRule.onNodeWithText("CE_LABEL").resolvedTextStyle().fontFamily)

    val stripValueStyle = composeTestRule.onNodeWithText("CE_320").resolvedTextStyle()
    assertEquals(AlloFontFamily, stripValueStyle.fontFamily)
    assertEquals("tnum", stripValueStyle.fontFeatureSettings)

    assertEquals(LibronFontFamily, composeTestRule.onNodeWithText("CE_EmptyTitle").resolvedTextStyle().fontFamily)
    assertEquals(AlloFontFamily, composeTestRule.onNodeWithText("CE_EmptyBody").resolvedTextStyle().fontFamily)
    assertEquals(AlloFontFamily, composeTestRule.onNodeWithText("CE_EmptyAction").resolvedTextStyle().fontFamily)
    assertEquals(AlloFontFamily, composeTestRule.onNodeWithText("CE_SearchPlaceholder").resolvedTextStyle().fontFamily)
  }

  @Test
  fun bibliographicMicroComponentsUseMonoMetadataCompactAndPreserveExplicitOverrides() {
    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme {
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
              widthHintDp = 160.dp,
              modifier = Modifier.size(width = 160.dp, height = 240.dp),
            )
          }
        }
      }
    }

    val badgeStyle = composeTestRule.onNodeWithText("EN").resolvedTextStyle()
    assertEquals(AlloFontFamily, badgeStyle.fontFamily)
    assertEquals(11.sp, badgeStyle.fontSize)
    assertEquals(15.sp, badgeStyle.lineHeight)

    val defaultMicroStyle = composeTestRule.onNodeWithText("2 edições").resolvedTextStyle()
    assertEquals(AlloFontFamily, defaultMicroStyle.fontFamily)
    assertEquals(11.sp, defaultMicroStyle.fontSize)
    assertEquals(15.sp, defaultMicroStyle.lineHeight)

    val overriddenMicroStyle = composeTestRule.onNodeWithText("Override Inter").resolvedTextStyle()
    assertEquals(AlloFontFamily, overriddenMicroStyle.fontFamily)

    assertEquals(LibronFontFamily, composeTestRule.onNodeWithText("O Cortiço").resolvedTextStyle().fontFamily)
    assertEquals(AlloFontFamily, composeTestRule.onNodeWithText("ALUÍSIO AZEVEDO").resolvedTextStyle().fontFamily)
  }

  @Test
  fun modalBottomSheetAlertDialogAndDropdownMenuUseClassicEditorialTypography() {
    var sheetUiFamily: FontFamily? = null
    var sheetBookFamily: FontFamily? = null
    var sheetEditorialFamily: FontFamily? = null
    var dialogDisplayFamily: FontFamily? = null
    var dialogUiFamily: FontFamily? = null
    var menuDisplayFamily: FontFamily? = null
    var menuUiFamily: FontFamily? = null

    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme {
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

    composeTestRule.waitForIdle()
    assertEquals(AlloFontFamily, sheetUiFamily)
    assertEquals(LibronFontFamily, sheetBookFamily)
    assertEquals(LibronFontFamily, sheetEditorialFamily)
    assertEquals(LibronFontFamily, composeTestRule.onNodeWithText("Conteúdo da folha").resolvedTextStyle().fontFamily)

    assertEquals(LibronFontFamily, dialogDisplayFamily)
    assertEquals(AlloFontFamily, dialogUiFamily)
    assertEquals(LibronFontFamily, composeTestRule.onNodeWithText("Diálogo editorial").resolvedTextStyle().fontFamily)
    assertEquals(AlloFontFamily, composeTestRule.onNodeWithText("Mensagem funcional").resolvedTextStyle().fontFamily)

    assertEquals(LibronFontFamily, menuDisplayFamily)
    assertEquals(AlloFontFamily, menuUiFamily)
    assertEquals(AlloFontFamily, composeTestRule.onNodeWithText("Ação do menu").resolvedTextStyle().fontFamily)
  }

  @Test
  fun bookDetailModalHostUsesClassicEditorialTypographyInDialogs() {
    val work =
      Work(
        id = 10L,
        title = "A Hora da Estrela",
        author = "Clarice Lispector",
        status = ReadingStatus.READING,
      )
    val modalState =
      BookDetailModalState().apply {
        editionPendingDelete =
          Edition(id = 20L, workId = 10L, publisherOrNote = "Companhia das Letras", publicationYear = 2008)
      }

    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme {
          BookDetailModalHost(
            detail =
              BookDetailAggregate(
                work = work,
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

    val deleteBookTitle =
      ptContext().getString(R.string.book_detail_delete_edition_confirm_title)
    composeTestRule.onNodeWithTag("edition_delete_confirm_button").assertIsDisplayed()
    assertEquals(
      LibronFontFamily,
      composeTestRule.onNodeWithText(deleteBookTitle).resolvedTextStyle().fontFamily,
    )
  }

  @Test
  fun newDiaryEntrySheetUsesClassicEditorialTitleAndInterControls() {
    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme {
          NewDiaryEntrySheet(
            bookTitle = "Grande Sertão: Veredas",
            onDismiss = {},
            onSave = {},
          )
        }
      }
    }

    val diarySheetTitle = ptContext().getString(R.string.diary_sheet_title)
    assertEquals(
      LibronFontFamily,
      composeTestRule.onNodeWithText(diarySheetTitle).resolvedTextStyle().fontFamily,
    )
  }

  @Test
  fun diaryDeleteDialogUsesClassicEditorialTypography() {
    val book =
      CatalogBook(
        work =
          Work(
            id = 99L,
            title = "Grande Sertão: Veredas",
            author = "Guimarães Rosa",
            status = ReadingStatus.READING,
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
        DipeLibrisTheme {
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
    assertEquals(LibronFontFamily, dialogTitleStyle.fontFamily)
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
        DipeLibrisTheme(themeMode = themeMode) {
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

      assertEquals(AlloFontFamily, composeTestRule.onNodeWithText("${themeMode.name}_ACT").resolvedTextStyle().fontFamily)
      assertEquals(AlloFontFamily, composeTestRule.onNodeWithText("${themeMode.name}_BODY").resolvedTextStyle().fontFamily)
      assertEquals(AlloFontFamily, composeTestRule.onNodeWithText("${themeMode.name}_BTN").resolvedTextStyle().fontFamily)
      assertEquals(LibronFontFamily, composeTestRule.onNodeWithText("${themeMode.name}_TITLE").resolvedTextStyle().fontFamily)

      composeTestRule.onNodeWithText("Editora 34").assertIsDisplayed()
      val yearStyle = composeTestRule.onNodeWithText("2021").resolvedTextStyle()
      assertEquals(AlloFontFamily, yearStyle.fontFamily)
      assertEquals("tnum", yearStyle.fontFeatureSettings)
    }
  }

  @Test
  fun shellSnackbarUsesInterUiBodyAndUiLabelWithoutAlteringOuterMaterialTypography() {
    composeTestRule.setContent {
      val hostState = remember { SnackbarHostState() }
      LaunchedEffect(Unit) {
        hostState.showSnackbar(
          message = "Progresso salvo",
          actionLabel = "Desfazer",
          duration = SnackbarDuration.Indefinite,
        )
      }

      PtLocalizedScope {
        DipeLibrisTheme {
          Column {
            Text(
              text = "Corpo externo",
              style = MaterialTheme.typography.bodyMedium,
            )
            Text(
              text = "Rótulo externo",
              style = MaterialTheme.typography.labelLarge,
            )
            SnackbarHost(hostState = hostState) { data ->
              DipeShellSnackbar(data = data)
            }
          }
        }
      }
    }

    composeTestRule.waitForIdle()

    val messageStyle = composeTestRule.onNodeWithText("Progresso salvo").resolvedTextStyle()
    assertEquals(AlloFontFamily, messageStyle.fontFamily)
    assertEquals(FontWeight.Normal, messageStyle.fontWeight)
    assertEquals(14.sp, messageStyle.fontSize)
    assertEquals(21.sp, messageStyle.lineHeight)

    val actionStyle = composeTestRule.onNodeWithText("Desfazer").resolvedTextStyle()
    assertEquals(AlloFontFamily, actionStyle.fontFamily)
    assertEquals(FontWeight.Medium, actionStyle.fontWeight)
    assertEquals(13.sp, actionStyle.fontSize)
    assertEquals(18.sp, actionStyle.lineHeight)

    assertEquals(
      AlloFontFamily,
      composeTestRule.onNodeWithText("Corpo externo").resolvedTextStyle().fontFamily,
    )
    assertEquals(
      AlloFontFamily,
      composeTestRule.onNodeWithText("Rótulo externo").resolvedTextStyle().fontFamily,
    )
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
        DipeLibrisTheme(themeMode = activeTheme) {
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
        AlloFontFamily,
        composeTestRule.onNodeWithText("Leitura concluída (${themeMode.name})").resolvedTextStyle().fontFamily,
      )
      val actionNode = composeTestRule.onNodeWithText("Desfazer (${themeMode.name})")
      assertEquals(AlloFontFamily, actionNode.resolvedTextStyle().fontFamily)

      actionNode.performClick()
      composeTestRule.waitForIdle()
      assertTrue(
        "Expected SnackbarResult.ActionPerformed for $themeMode",
        performedForThemes.contains(themeMode),
      )
    }
  }

  @Test
  fun backArtworkGeometricSansUsesAlloMediumWhileMinimalQuietPreservesLora() {
    val bmp = Bitmap.createBitmap(24, 36, Bitmap.Config.ARGB_8888).apply {
      for (y in 0 until height) {
        for (x in 0 until width) {
          val rgb =
            if (x < 12) AndroidColor.rgb(210, 64, 48)
            else AndroidColor.rgb(28, 76, 132)
          setPixel(x, y, rgb)
        }
      }
    }
    val analysis = BookCoverAnalyzer.analyzeSoftwareBitmap(bmp)!!
    bmp.recycle()
    val renderPalette = resolveBackArtworkRenderPalette(analysis, isDarkTheme = false)

    val geometricSeed =
      (1..1000).first { idx ->
        BookCoverAnalyzer.resolveCompositionSpec(analysis, "seed-$idx").typographyStyle ==
          BackTypographyStyle.GEOMETRIC_SANS
      }

    // Also prepare a low-contrast atmospheric/monochrome analysis guaranteed to trigger MINIMAL_QUIET if two-tone doesn't.
    val twoToneMinimalIdx =
      (1..1000).firstOrNull { idx ->
        BookCoverAnalyzer.resolveCompositionSpec(analysis, "seed-$idx").typographyStyle ==
          BackTypographyStyle.MINIMAL_QUIET
      }
    val minimalAnalysis =
      if (twoToneMinimalIdx != null) {
        analysis
      } else {
        val quietBmp = Bitmap.createBitmap(24, 36, Bitmap.Config.ARGB_8888).apply {
          for (y in 0 until height) {
            for (x in 0 until width) {
              setPixel(x, y, AndroidColor.rgb(232, 226, 214))
            }
          }
        }
        BookCoverAnalyzer.analyzeSoftwareBitmap(quietBmp)!!.also { quietBmp.recycle() }
      }
    val minimalPalette = resolveBackArtworkRenderPalette(minimalAnalysis, isDarkTheme = false)
    val minimalSeedKey =
      if (twoToneMinimalIdx != null) {
        "seed-$twoToneMinimalIdx"
      } else {
        val idx =
          (1..1000).first { candidate ->
            BookCoverAnalyzer.resolveCompositionSpec(minimalAnalysis, "quiet-$candidate").typographyStyle ==
              BackTypographyStyle.MINIMAL_QUIET
          }
        "quiet-$idx"
      }
    assertEquals(
      BackTypographyStyle.MINIMAL_QUIET,
      BookCoverAnalyzer.resolveCompositionSpec(minimalAnalysis, minimalSeedKey).typographyStyle,
    )

    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme {
          Column {
            BookBackCoverSurface(
              analysis = analysis,
              renderPalette = renderPalette,
              publisherText = "Editora Perspectiva",
              yearValue = 2023,
              pagesText = "240 p.",
              flipProgressProvider = { 1f },
              reduceMotion = true,
              shape = RoundedCornerShape(6.dp),
              editionSeedKey = "seed-$geometricSeed",
              modifier = Modifier.size(width = 160.dp, height = 240.dp),
            )
            BookBackCoverSurface(
              analysis = minimalAnalysis,
              renderPalette = minimalPalette,
              publisherText = "Cosac Naify",
              yearValue = 2014,
              pagesText = "192 p.",
              flipProgressProvider = { 1f },
              reduceMotion = true,
              shape = RoundedCornerShape(6.dp),
              editionSeedKey = minimalSeedKey,
              modifier = Modifier.size(width = 160.dp, height = 240.dp),
            )
          }
        }
      }
    }

    val geometricStyle = composeTestRule.onNodeWithText("Editora Perspectiva").resolvedTextStyle()
    assertEquals(AlloFontFamily, geometricStyle.fontFamily)
    assertEquals(FontWeight.Medium, geometricStyle.fontWeight)
    assertEquals(AlloFontFamily, composeTestRule.onNodeWithText("2023").resolvedTextStyle().fontFamily)

    val minimalStyle = composeTestRule.onNodeWithText("Cosac Naify").resolvedTextStyle()
    assertEquals(LoraFontFamily, minimalStyle.fontFamily)
    assertEquals(FontWeight.Normal, minimalStyle.fontWeight)
    assertEquals(AlloFontFamily, composeTestRule.onNodeWithText("2014").resolvedTextStyle().fontFamily)
  }
}
