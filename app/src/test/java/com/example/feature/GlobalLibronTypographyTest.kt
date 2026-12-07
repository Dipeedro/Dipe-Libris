package com.example.feature

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import com.example.R
import com.example.core.data.local.preferences.UserPreferences
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.InterFontFamily
import com.example.core.designsystem.JetBrainsMonoFontFamily
import com.example.core.designsystem.LibronFontFamily
import com.example.core.designsystem.LoraFontFamily
import com.example.core.designsystem.WindowWidthClass
import com.example.core.designsystem.bodyFontFamilyFor
import com.example.core.designsystem.components.BookBackCoverSurface
import com.example.core.designsystem.components.BookCoverAnalyzer
import com.example.core.designsystem.components.resolveBackArtworkRenderPalette
import com.example.core.designsystem.displayFontFamilyFor
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import com.example.core.model.ArchiveSnapshot
import com.example.core.model.BookCopy
import com.example.core.model.BookDetailAggregate
import com.example.core.model.CandidateContributor
import com.example.core.model.CatalogBook
import com.example.core.model.DiaryEntry
import com.example.core.model.Edition
import com.example.core.model.EditionWithBookCopies
import com.example.core.model.ReadingStatus
import com.example.core.model.SearchEditionCandidate
import com.example.core.model.SearchWorkGroup
import com.example.core.model.TypographyPreset
import com.example.core.model.Work
import com.example.feature.diary.DiaryScreen
import com.example.feature.diary.DiaryUiState
import com.example.feature.library.BookDetailScreen
import com.example.feature.library.BookDetailUiState
import com.example.feature.library.SearchLocalMatchCard
import com.example.feature.library.SearchWorkHeaderItem
import com.example.feature.profile.EditProfileSheet
import com.example.feature.profile.ProfileScreen
import com.example.feature.profile.ProfileUiState
import com.example.feature.settings.SettingsScreen
import com.example.feature.statistics.StatisticsScreen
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
class GlobalLibronTypographyTest {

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

  private fun SemanticsNodeInteraction.resolvedTextLayout(): TextLayoutResult {
    val results = mutableListOf<TextLayoutResult>()
    val node = fetchSemanticsNode()
    val action = node.config[SemanticsActions.GetTextLayoutResult]
    action.action?.invoke(results)
    assertTrue("Expected TextLayoutResult on semantics node", results.isNotEmpty())
    return results.first()
  }

  private fun SemanticsNodeInteraction.resolvedStyle(): TextStyle =
    resolvedTextLayout().layoutInput.style

  @Test
  fun bookDetailHeroAndActionsResolveLibronEditorialHierarchyAndInterControlsAcrossPresets() {
    var activePreset by mutableStateOf(TypographyPreset.CLASSIC_EDITORIAL)
    val work =
      Work(
        id = 42L,
        title = "A Paixão Segundo G.H.",
        subtitle = "Edição crítica anotada",
        author = "Clarice Lispector",
        status = ReadingStatus.READING,
        activeSynopsis = "Uma travessia interior de rigor e silêncio literário.",
      )
    val edition =
      Edition(
        id = 142L,
        workId = 42L,
        publisherOrNote = "Rocco",
        publicationYear = 2020,
        totalPages = 192,
        language = "pt",
        isPrimary = true,
      )
    val aggregate =
      BookDetailAggregate(
        work = work,
        editions = listOf(EditionWithBookCopies(edition = edition, copies = listOf(BookCopy(id = 242L, editionId = 142L, currentPage = 64)))),
        activeJourney = null,
        journeys = emptyList(),
      )

    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme(typographyPreset = activePreset, userReduceMotion = true) {
          BookDetailScreen(
            uiState = BookDetailUiState.Loaded(detail = aggregate, diaryNotes = emptyList()),
            widthClass = WindowWidthClass.COMPACT,
            onToggleFavorite = {},
            onUpdateStatus = {},
            onOpenDiary = {},
            onConfirmDelete = {},
            onNavigateBack = {},
          )
        }
      }
    }

    val context = ptContext()
    val addEditionLabel = context.getString(R.string.book_detail_add_edition)

    TypographyPreset.entries.forEach { preset ->
      activePreset = preset
      composeTestRule.waitForIdle()

      val expectedDisplay = displayFontFamilyFor(preset)
      val isClassic = preset == TypographyPreset.CLASSIC_EDITORIAL

      val titleNodes =
        composeTestRule.onAllNodesWithText("A Paixão Segundo G.H.", useUnmergedTree = true)
      val titleStyle =
        titleNodes.fetchSemanticsNodes()
          .mapIndexed { idx, _ -> titleNodes[idx].resolvedStyle() }
          .first { it.fontSize == 34.sp }
      assertEquals(expectedDisplay, titleStyle.fontFamily)
      assertEquals(FontWeight.Normal, titleStyle.fontWeight)

      val subtitleStyle =
        composeTestRule.onNodeWithText("Edição crítica anotada", useUnmergedTree = true).resolvedStyle()
      assertEquals(expectedDisplay, subtitleStyle.fontFamily)
      assertEquals(FontWeight.Normal, subtitleStyle.fontWeight)
      assertEquals(FontStyle.Italic, subtitleStyle.fontStyle)

      val authorStyle =
        composeTestRule.onNodeWithText("Clarice Lispector", useUnmergedTree = true).resolvedStyle()
      assertEquals(expectedDisplay, authorStyle.fontFamily)
      assertEquals(if (isClassic) FontWeight.Normal else FontWeight.Medium, authorStyle.fontWeight)
      assertEquals(if (isClassic) FontStyle.Italic else FontStyle.Normal, authorStyle.fontStyle)

      val addEditionStyle =
        composeTestRule.onNodeWithText(addEditionLabel, useUnmergedTree = true).resolvedStyle()
      assertEquals(InterFontFamily, addEditionStyle.fontFamily)
      assertEquals(FontWeight.Medium, addEditionStyle.fontWeight)
    }
  }

  @Test
  fun searchCardsResolveLibronTitlesAndItalicAuthorsWithInterMetadataAcrossPresets() {
    var activePreset by mutableStateOf(TypographyPreset.CLASSIC_EDITORIAL)
    val localBook =
      CatalogBook(
        work = Work(id = 1L, title = "Vidas Secas", author = "Graciliano Ramos", status = ReadingStatus.FINISHED),
        primaryEdition = Edition(id = 10L, workId = 1L, language = "pt", isPrimary = true),
        primaryCopy = null,
      )
    val workGroup =
      SearchWorkGroup(
        groupId = "grp_1",
        canonicalTitle = "São Bernardo",
        primaryAuthors = listOf(CandidateContributor(name = "Graciliano Ramos")),
        editions =
          listOf(
            SearchEditionCandidate(
              candidateId = "ed_1",
              workTitle = "São Bernardo",
              publicationYear = 1934,
            )
          ),
      )

    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme(typographyPreset = activePreset, userReduceMotion = true) {
          Column {
            SearchLocalMatchCard(
              book = localBook,
              testTag = "local_match_card",
              onClick = {},
            )
            SearchWorkHeaderItem(
              group = workGroup,
              groupIndex = 0,
              genreLabel = "Ficção",
              isExpanded = false,
              hasExpandedContentBelow = false,
              onToggleExpand = {},
            )
          }
        }
      }
    }

    val badgeLabel = ptContext().getString(R.string.search_work_in_library_badge)

    TypographyPreset.entries.forEach { preset ->
      activePreset = preset
      composeTestRule.waitForIdle()

      val expectedDisplay = displayFontFamilyFor(preset)
      val isClassic = preset == TypographyPreset.CLASSIC_EDITORIAL

      val localTitleStyle =
        composeTestRule.onNodeWithText("Vidas Secas", useUnmergedTree = true).resolvedStyle()
      assertEquals(expectedDisplay, localTitleStyle.fontFamily)
      assertEquals(FontWeight.Normal, localTitleStyle.fontWeight)

      val groupTitleNodes = composeTestRule.onAllNodesWithText("São Bernardo", useUnmergedTree = true)
      val groupTitleStyle =
        groupTitleNodes.fetchSemanticsNodes()
          .mapIndexed { idx, _ -> groupTitleNodes[idx].resolvedStyle() }
          .first { it.fontSize == 17.sp }
      assertEquals(expectedDisplay, groupTitleStyle.fontFamily)
      assertEquals(FontWeight.Normal, groupTitleStyle.fontWeight)

      val authorNodes = composeTestRule.onAllNodesWithText("Graciliano Ramos", useUnmergedTree = true)
      val authorCount = authorNodes.fetchSemanticsNodes().size
      assertTrue(authorCount >= 2)
      for (idx in 0 until authorCount) {
        val style = authorNodes[idx].resolvedStyle()
        assertEquals(expectedDisplay, style.fontFamily)
        assertEquals(if (isClassic) FontWeight.Normal else FontWeight.Medium, style.fontWeight)
        assertEquals(if (isClassic) FontStyle.Italic else FontStyle.Normal, style.fontStyle)
      }

      val badgeStyle = composeTestRule.onNodeWithText(badgeLabel, useUnmergedTree = true).resolvedStyle()
      assertEquals(InterFontFamily, badgeStyle.fontFamily)
    }
  }

  @Test
  fun statisticsScreenResolvesLibronMetricHeroNumbersAndInterDetailsAcrossAllPresets() {
    var activePreset by mutableStateOf(TypographyPreset.CLASSIC_EDITORIAL)
    val snapshot =
      ArchiveSnapshot(
        totalWorks = 12,
        editionsCount = 15,
        copiesCount = 14,
        abandonedCount = 2,
        unreadCount = 3,
        readingCount = 1,
        pausedCount = 0,
        finishedCount = 6,
        totalPagesRead = 1840,
        completedJourneysCount = 6,
        rereadsCount = 1,
        diaryEntriesCount = 9,
      )

    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme(typographyPreset = activePreset, userReduceMotion = true) {
          StatisticsScreen(
            snapshot = snapshot,
            widthClass = WindowWidthClass.COMPACT,
          )
        }
      }
    }

    val context = ptContext()
    val statsMasthead = context.getString(R.string.nav_statistics)
    val completionDetail = context.getString(R.string.statistics_completion_detail, "6", "12")

    TypographyPreset.entries.forEach { preset ->
      activePreset = preset
      composeTestRule.waitForIdle()

      val expectedDisplay = displayFontFamilyFor(preset)

      assertEquals(
        expectedDisplay,
        composeTestRule.onNodeWithText(statsMasthead).resolvedStyle().fontFamily,
      )

      val pctNodes = composeTestRule.onAllNodesWithText("50%")
      val pctStyles = pctNodes.fetchSemanticsNodes().mapIndexed { idx, _ -> pctNodes[idx].resolvedStyle() }
      val heroPctStyle = pctStyles.first { it.fontSize == 38.sp }
      assertEquals(expectedDisplay, heroPctStyle.fontFamily)
      assertEquals(FontWeight.Normal, heroPctStyle.fontWeight)
      assertEquals("tnum", heroPctStyle.fontFeatureSettings)

      val rowPctStyle = pctStyles.first { it.fontSize == 12.5.sp }
      assertEquals(JetBrainsMonoFontFamily, rowPctStyle.fontFamily)
      assertEquals("tnum", rowPctStyle.fontFeatureSettings)

      assertEquals(
        InterFontFamily,
        composeTestRule.onNodeWithText(completionDetail).resolvedStyle().fontFamily,
      )
    }
  }

  @Test
  fun profileScreenResolvesLibronFavoritesAndItalicAuthorsWithInterControls() {
    val favBook =
      CatalogBook(
        work =
          Work(
            id = 77L,
            title = "Água Viva",
            author = "Clarice Lispector",
            status = ReadingStatus.FINISHED,
            isFavorite = true,
          ),
        primaryEdition = null,
        primaryCopy = null,
      )

    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme(typographyPreset = TypographyPreset.CLASSIC_EDITORIAL, userReduceMotion = true) {
          ProfileScreen(
            uiState =
              ProfileUiState(
                preferences = UserPreferences(readerName = "Helena", readerBio = "Leitora assídua"),
                favoriteBooks = listOf(favBook),
                favoriteAuthors = listOf("Clarice Lispector"),
              ),
            widthClass = WindowWidthClass.COMPACT,
            onEditIdentity = {},
            onOpenSettings = {},
            onOpenBook = {},
          )
        }
      }
    }

    val context = ptContext()
    val favBookTitleNodes = composeTestRule.onAllNodesWithText("Água Viva", useUnmergedTree = true)
    val favCardTitleStyle =
      favBookTitleNodes.fetchSemanticsNodes()
        .mapIndexed { idx, _ -> favBookTitleNodes[idx].resolvedStyle() }
        .first { it.fontSize == 14.5.sp }
    assertEquals(LibronFontFamily, favCardTitleStyle.fontFamily)
    assertEquals(FontWeight.Normal, favCardTitleStyle.fontWeight)

    val favAuthorChipStyle =
      composeTestRule.onNodeWithText("Clarice Lispector", useUnmergedTree = true).resolvedStyle()
    assertEquals(LibronFontFamily, favAuthorChipStyle.fontFamily)
    assertEquals(FontWeight.Normal, favAuthorChipStyle.fontWeight)
    assertEquals(FontStyle.Italic, favAuthorChipStyle.fontStyle)

    val editBtnLabel = context.getString(R.string.profile_edit_identity)
    assertEquals(
      InterFontFamily,
      composeTestRule.onNodeWithText(editBtnLabel, useUnmergedTree = true).resolvedStyle().fontFamily,
    )
  }

  @Test
  fun settingsScreenDisplaysLibronClassicDescriptionAndInterControls() {
    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme(typographyPreset = TypographyPreset.CLASSIC_EDITORIAL, userReduceMotion = true) {
          SettingsScreen(
            preferences = UserPreferences(language = AppLanguage.PORTUGUESE_BR),
            widthClass = WindowWidthClass.COMPACT,
            onSelectLanguage = {},
            onSelectTheme = {},
            onSelectTypography = {},
            onSelectDefaultLibraryView = {},
            onToggleReduceMotion = {},
            onNavigateBack = {},
          )
        }
      }
    }

    val context = ptContext()
    val settingsTitle = context.getString(R.string.settings_title)
    val classicDesc = context.getString(R.string.settings_typo_classic_desc)
    val classicTitle = context.getString(R.string.settings_typo_classic)

    assertTrue(classicDesc.contains("Libron"))
    assertEquals(LibronFontFamily, composeTestRule.onNodeWithText(settingsTitle).resolvedStyle().fontFamily)
    composeTestRule.onNodeWithText(classicDesc).performScrollTo().assertIsDisplayed()
    assertEquals(InterFontFamily, composeTestRule.onNodeWithText(classicTitle).resolvedStyle().fontFamily)
    assertEquals(InterFontFamily, composeTestRule.onNodeWithText(classicDesc).resolvedStyle().fontFamily)
  }

  @Test
  fun diaryScreenResolvesLibronTitleAndProseCadenceUnderClassicEditorial() {
    val favBook =
      CatalogBook(
        work =
          Work(
            id = 77L,
            title = "Água Viva",
            author = "Clarice Lispector",
            status = ReadingStatus.FINISHED,
            isFavorite = true,
          ),
        primaryEdition = null,
        primaryCopy = null,
      )

    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme(typographyPreset = TypographyPreset.CLASSIC_EDITORIAL, userReduceMotion = true) {
          DiaryScreen(
            uiState =
              DiaryUiState.Loaded(
                book = favBook,
                entries =
                  listOf(
                    DiaryEntry(
                      id = 1L,
                      workId = 77L,
                      content = "Fragmento de leitura.",
                      createdAtEpochMillis = 10_000L,
                    )
                  ),
              ),
            widthClass = WindowWidthClass.COMPACT,
            onOpenNewEntry = {},
            onDeleteEntry = {},
            onNavigateBack = {},
          )
        }
      }
    }

    assertEquals(LibronFontFamily, composeTestRule.onNodeWithText("Água Viva").resolvedStyle().fontFamily)
    assertEquals(InterFontFamily, composeTestRule.onNodeWithText("Fragmento de leitura.").resolvedStyle().fontFamily)
  }

  @Test
  fun editProfileSheetUsesLibronTitleAndInterFormFields() {
    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme(typographyPreset = TypographyPreset.CLASSIC_EDITORIAL, userReduceMotion = true) {
          EditProfileSheet(
            initialName = "Helena",
            initialBio = "Leitora",
            onDismiss = {},
            onSave = { _, _ -> },
          )
        }
      }
    }

    val context = ptContext()
    val editSheetTitle = context.getString(R.string.profile_edit_sheet_title)
    val nameFieldLabel = context.getString(R.string.profile_field_name)
    assertEquals(LibronFontFamily, composeTestRule.onNodeWithText(editSheetTitle).resolvedStyle().fontFamily)
    assertEquals(InterFontFamily, composeTestRule.onNodeWithText(nameFieldLabel, useUnmergedTree = true).resolvedStyle().fontFamily)
  }

  @Test
  fun bookBackArtworkUnderClassicEditorialUsesLibronNormalNeverMediumAcrossAllThemes() {
    val bmp = Bitmap.createBitmap(24, 36, Bitmap.Config.ARGB_8888).apply {
      for (y in 0 until height) {
        for (x in 0 until width) {
          val color =
            if (y < height / 2) AndroidColor.rgb(34, 52, 74)
            else AndroidColor.rgb(235, 224, 200)
          setPixel(x, y, color)
        }
      }
    }
    val analysis = BookCoverAnalyzer.analyzeSoftwareBitmap(bmp)!!
    bmp.recycle()
    val renderPalette = resolveBackArtworkRenderPalette(analysis, isDarkTheme = false)
    var activeTheme by mutableStateOf(AppThemeMode.PAPER)

    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme(themeMode = activeTheme, typographyPreset = TypographyPreset.CLASSIC_EDITORIAL) {
          BookBackCoverSurface(
            analysis = analysis,
            renderPalette = renderPalette,
            publisherText = "Companhia das Letras",
            yearValue = 2022,
            pagesText = "312 p.",
            flipProgressProvider = { 1f },
            reduceMotion = true,
            shape = RoundedCornerShape(6.dp),
            editionSeedKey = "editorial-serif-seed",
            modifier = Modifier.size(width = 160.dp, height = 240.dp),
          )
        }
      }
    }

    AppThemeMode.entries.forEach { mode ->
      activeTheme = mode
      composeTestRule.waitForIdle()

      val publisherStyle = composeTestRule.onNodeWithText("Companhia das Letras").resolvedStyle()
      assertEquals(LibronFontFamily, publisherStyle.fontFamily)
      assertEquals(FontWeight.Normal, publisherStyle.fontWeight)

      val yearStyle = composeTestRule.onNodeWithText("2022").resolvedStyle()
      assertEquals(JetBrainsMonoFontFamily, yearStyle.fontFamily)
    }
  }
}
