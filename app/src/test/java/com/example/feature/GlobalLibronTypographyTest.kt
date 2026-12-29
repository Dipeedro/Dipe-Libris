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
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import com.example.R
import com.example.core.data.local.preferences.UserPreferences
import com.example.core.designsystem.AlloFontFamily
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.JetBrainsMonoFontFamily
import com.example.core.designsystem.LibronFontFamily
import com.example.core.designsystem.LoraFontFamily
import com.example.core.designsystem.WindowWidthClass
import com.example.core.designsystem.components.BookBackCoverSurface
import com.example.core.designsystem.components.BookCoverAnalyzer
import com.example.core.designsystem.components.resolveBackArtworkRenderPalette
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import com.example.core.model.ArchiveSnapshot
import com.example.core.model.BookCopy
import com.example.core.model.BookDetailAggregate
import com.example.core.model.CandidateContributor
import com.example.core.model.CatalogBook
import com.example.core.model.ContributorRole
import com.example.core.model.DiaryEntry
import com.example.core.model.Edition
import com.example.core.model.EditionWithBookCopies
import com.example.core.model.Genre
import com.example.core.model.HybridSearchResponse
import com.example.core.model.LanguageTier
import com.example.core.model.MatchTier
import com.example.core.model.MetadataSource
import com.example.core.model.ProviderOutcomeState
import com.example.core.model.CoverCandidate
import com.example.core.model.ReadingStatus
import com.example.core.model.SearchEditionCandidate
import com.example.core.model.SearchWorkGroup
import com.example.core.model.SourceQueryStatus
import com.example.core.model.Work
import com.example.feature.diary.DiaryScreen
import com.example.feature.diary.DiaryUiState
import com.example.feature.library.BookDetailScreen
import com.example.feature.library.BookDetailUiState
import com.example.feature.library.BookSearchScreen
import com.example.feature.library.BookSearchUiState
import com.example.feature.library.SearchLocalMatchCard
import com.example.feature.library.SearchWorkHeaderItem
import com.example.feature.profile.EditProfileSheet
import com.example.feature.profile.ProfileScreen
import com.example.feature.profile.ProfileUiState
import com.example.feature.settings.SettingsScreen
import com.example.feature.statistics.StatisticsScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
  fun bookDetailHeroAndActionsResolveLibronEditorialHierarchyAndInterControls() {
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
        DipeLibrisTheme(userReduceMotion = true) {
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

    val titleNodes =
      composeTestRule.onAllNodesWithText("A Paixão Segundo G.H.", useUnmergedTree = true)
    val titleStyle =
      titleNodes.fetchSemanticsNodes()
        .mapIndexed { idx, _ -> titleNodes[idx].resolvedStyle() }
        .first { it.fontSize == 34.sp }
    assertEquals(LibronFontFamily, titleStyle.fontFamily)
    assertEquals(FontWeight.Normal, titleStyle.fontWeight)

    val subtitleStyle =
      composeTestRule.onNodeWithText("Edição crítica anotada", useUnmergedTree = true).resolvedStyle()
    assertEquals(LibronFontFamily, subtitleStyle.fontFamily)
    assertEquals(FontWeight.Normal, subtitleStyle.fontWeight)
    assertEquals(FontStyle.Italic, subtitleStyle.fontStyle)

    val authorStyle =
      composeTestRule.onNodeWithText("Clarice Lispector", useUnmergedTree = true).resolvedStyle()
    assertEquals(AlloFontFamily, authorStyle.fontFamily)
    assertEquals(FontWeight.Normal, authorStyle.fontWeight)
    assertEquals(FontStyle.Normal, authorStyle.fontStyle)

    // Centralized administrative actions live inside the top "Editar" bottom sheet.
    composeTestRule.onNodeWithTag("book_detail_edit_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("book_detail_edit_sheet").assertIsDisplayed()
    val addEditionStyle =
      composeTestRule.onNodeWithText(addEditionLabel, useUnmergedTree = true).resolvedStyle()
    assertEquals(AlloFontFamily, addEditionStyle.fontFamily)
    assertEquals(FontWeight.Medium, addEditionStyle.fontWeight)
  }

  @Test
  fun searchCardsResolveLibronTitlesAndAlloAuthorsWithAlloMetadata() {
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
        DipeLibrisTheme(userReduceMotion = true) {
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

    val localTitleStyle =
      composeTestRule.onNodeWithText("Vidas Secas", useUnmergedTree = true).resolvedStyle()
    assertEquals(LibronFontFamily, localTitleStyle.fontFamily)
    assertEquals(FontWeight.Normal, localTitleStyle.fontWeight)

    val groupTitleNodes = composeTestRule.onAllNodesWithText("São Bernardo", useUnmergedTree = true)
    val groupTitleStyle =
      groupTitleNodes.fetchSemanticsNodes()
        .mapIndexed { idx, _ -> groupTitleNodes[idx].resolvedStyle() }
        .first { it.fontSize == 17.sp }
    assertEquals(LibronFontFamily, groupTitleStyle.fontFamily)
    assertEquals(FontWeight.Normal, groupTitleStyle.fontWeight)

    val authorNodes = composeTestRule.onAllNodesWithText("Graciliano Ramos", useUnmergedTree = true)
    val authorCount = authorNodes.fetchSemanticsNodes().size
    assertTrue(authorCount >= 2)
    for (idx in 0 until authorCount) {
      val style = authorNodes[idx].resolvedStyle()
      assertEquals(AlloFontFamily, style.fontFamily)
      assertEquals(FontWeight.Normal, style.fontWeight)
      assertEquals(FontStyle.Normal, style.fontStyle)
    }

    val badgeStyle = composeTestRule.onNodeWithText(badgeLabel, useUnmergedTree = true).resolvedStyle()
    assertEquals(AlloFontFamily, badgeStyle.fontFamily)
  }

  @Test
  fun statisticsScreenResolvesLibronMetricHeroNumbersAndAlloDetails() {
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
        DipeLibrisTheme(userReduceMotion = true) {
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

    assertEquals(
      LibronFontFamily,
      composeTestRule.onNodeWithText(statsMasthead).resolvedStyle().fontFamily,
    )

    val pctNodes = composeTestRule.onAllNodesWithText("50%")
    val pctStyles = pctNodes.fetchSemanticsNodes().mapIndexed { idx, _ -> pctNodes[idx].resolvedStyle() }
    val heroPctStyle = pctStyles.first { it.fontSize == 38.sp }
    assertEquals(LibronFontFamily, heroPctStyle.fontFamily)
    assertEquals(FontWeight.Normal, heroPctStyle.fontWeight)
    assertEquals("tnum", heroPctStyle.fontFeatureSettings)

    val rowPctStyle = pctStyles.first { it.fontSize == 12.5.sp }
    assertEquals(AlloFontFamily, rowPctStyle.fontFamily)
    assertEquals("tnum", rowPctStyle.fontFeatureSettings)

    assertEquals(
      AlloFontFamily,
      composeTestRule.onNodeWithText(completionDetail).resolvedStyle().fontFamily,
    )
  }

  @Test
  fun profileScreenResolvesLibronFavoritesAndAlloAuthorsWithAlloControls() {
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
        DipeLibrisTheme(userReduceMotion = true) {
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
    assertEquals(AlloFontFamily, favAuthorChipStyle.fontFamily)
    assertEquals(FontWeight.Normal, favAuthorChipStyle.fontWeight)
    assertEquals(FontStyle.Normal, favAuthorChipStyle.fontStyle)

    val editBtnLabel = context.getString(R.string.profile_edit_identity)
    assertEquals(
      AlloFontFamily,
      composeTestRule.onNodeWithText(editBtnLabel, useUnmergedTree = true).resolvedStyle().fontFamily,
    )
  }

  @Test
  fun settingsScreenOmitsTypographyPresetSelectorAndUsesClassicEditorialTypography() {
    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme(userReduceMotion = true) {
          SettingsScreen(
            preferences = UserPreferences(language = AppLanguage.PORTUGUESE_BR),
            widthClass = WindowWidthClass.COMPACT,
            onSelectLanguage = {},
            onSelectTheme = {},
            onSelectDefaultLibraryView = {},
            onToggleReduceMotion = {},
            onNavigateBack = {},
          )
        }
      }
    }

    val context = ptContext()
    val settingsTitle = context.getString(R.string.settings_title)
    val themeSection = context.getString(R.string.settings_section_theme).uppercase()
    val generalSection = context.getString(R.string.settings_section_general).uppercase()

    assertEquals(LibronFontFamily, composeTestRule.onNodeWithText(settingsTitle).resolvedStyle().fontFamily)
    assertEquals(AlloFontFamily, composeTestRule.onNodeWithText(themeSection).resolvedStyle().fontFamily)
    composeTestRule.onNodeWithText(generalSection).performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("Tipografia", substring = true, ignoreCase = true).assertDoesNotExist()
    composeTestRule.onNodeWithText("Imprensa Literária", substring = true, ignoreCase = true).assertDoesNotExist()
    composeTestRule.onNodeWithText("Moderno", substring = true, ignoreCase = true).assertDoesNotExist()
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
        DipeLibrisTheme(userReduceMotion = true) {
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
    assertEquals(AlloFontFamily, composeTestRule.onNodeWithText("Fragmento de leitura.").resolvedStyle().fontFamily)
  }

  @Test
  fun editProfileSheetUsesLibronTitleAndAlloFormFields() {
    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme(userReduceMotion = true) {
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
    assertEquals(AlloFontFamily, composeTestRule.onNodeWithText(nameFieldLabel, useUnmergedTree = true).resolvedStyle().fontFamily)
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
        DipeLibrisTheme(themeMode = activeTheme) {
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
      assertEquals(AlloFontFamily, yearStyle.fontFamily)
    }
  }

  @Test
  fun searchWorksAndEditionsSectionUsesOfficialTypographyWithoutLora() {
    val sharedCover =
      CoverCandidate(
        imageUrl = "https://covers.example.com/hora-rocco.jpg",
        source = MetadataSource.GOOGLE_BOOKS,
      )
    val primaryGroup =
      SearchWorkGroup(
        groupId = "work_obras_1",
        canonicalTitle = "A Hora da Estrela",
        primaryAuthors = listOf(CandidateContributor("Clarice Lispector", ContributorRole.AUTHOR)),
        suggestedGenreSlug = "ficcao",
        editions =
          listOf(
            SearchEditionCandidate(
              candidateId = "ed_1",
              workTitle = "A Hora da Estrela",
              contributors = listOf(CandidateContributor("Clarice Lispector", ContributorRole.AUTHOR)),
              publisher = "Rocco",
              publicationYear = 1977,
              totalPages = 88,
              language = "pt",
              canonicalLanguageTag = "pt-br",
              languageTierRank = LanguageTier.PT_BR.rank,
              coverCandidates = listOf(sharedCover),
              sources = listOf(MetadataSource.GOOGLE_BOOKS),
            ),
            SearchEditionCandidate(
              candidateId = "ed_2",
              workTitle = "A Hora da Estrela",
              contributors = listOf(CandidateContributor("Clarice Lispector", ContributorRole.AUTHOR)),
              publisher = "José Olympio",
              publicationYear = 1984,
              totalPages = 96,
              language = "pt",
              canonicalLanguageTag = "pt-br",
              languageTierRank = LanguageTier.PT_BR.rank,
              coverCandidates = listOf(sharedCover),
              sources = listOf(MetadataSource.OPEN_LIBRARY),
            ),
            SearchEditionCandidate(
              candidateId = "ed_3",
              workTitle = "A Hora da Estrela",
              contributors = listOf(CandidateContributor("Clarice Lispector", ContributorRole.AUTHOR)),
              publisher = "Rocco Bolso",
              publicationYear = 2012,
              totalPages = 88,
              language = "pt",
              canonicalLanguageTag = "pt-br",
              languageTierRank = LanguageTier.PT_BR.rank,
              coverCandidates = emptyList(),
              sources = listOf(MetadataSource.GOOGLE_BOOKS),
            ),
          ),
        sources = listOf(MetadataSource.GOOGLE_BOOKS, MetadataSource.OPEN_LIBRARY),
        primaryLanguageTierRank = LanguageTier.PT_BR.rank,
        matchTierName = MatchTier.EXACT_WORK.name,
      )
    val secondaryGroup =
      SearchWorkGroup(
        groupId = "work_obras_sec",
        canonicalTitle = "The Hour of the Star",
        primaryAuthors = listOf(CandidateContributor("Clarice Lispector", ContributorRole.AUTHOR)),
        editions =
          listOf(
            SearchEditionCandidate(
              candidateId = "ed_sec_1",
              workTitle = "The Hour of the Star",
              contributors = listOf(CandidateContributor("Clarice Lispector", ContributorRole.AUTHOR)),
              publisher = "New Directions",
              publicationYear = 2011,
              totalPages = 96,
              language = "en",
              canonicalLanguageTag = "en",
              languageTierRank = LanguageTier.EN.rank,
              sources = listOf(MetadataSource.OPEN_LIBRARY),
            ),
          ),
        sources = listOf(MetadataSource.OPEN_LIBRARY),
        primaryLanguageTierRank = LanguageTier.EN.rank,
        matchTierName = MatchTier.EXACT_WORK.name,
      )

    composeTestRule.setContent {
      PtLocalizedScope {
        DipeLibrisTheme(userReduceMotion = true) {
          BookSearchScreen(
            uiState =
              BookSearchUiState(
                query = "A Hora da Estrela",
                hasSearched = true,
                expandedGroupIds = setOf("work_obras_1"),
                selectedEditionId = "ed_1",
                genresBySlug = mapOf("ficcao" to Genre(1L, "ficcao", "Ficção", "Fiction")),
                response =
                  HybridSearchResponse(
                    query = "A Hora da Estrela",
                    isIsbnQuery = false,
                    isFromCache = false,
                    isOffline = false,
                    workGroups = listOf(primaryGroup),
                    secondaryWorkGroups = listOf(secondaryGroup),
                    sourceStatuses =
                      listOf(
                        SourceQueryStatus(MetadataSource.GOOGLE_BOOKS, ProviderOutcomeState.SUCCESS, 2),
                        SourceQueryStatus(MetadataSource.OPEN_LIBRARY, ProviderOutcomeState.SUCCESS, 2),
                      ),
                  ),
              ),
            widthClass = WindowWidthClass.COMPACT,
            onQueryChange = {},
            onSubmitSearch = {},
            onExpandSecondarySources = {},
            onOpenScanner = {},
            onManualCatalog = {},
            onToggleGroupExpanded = {},
            onLoadMoreEditions = {},
            onToggleEditionSelection = {},
            onSelectEdition = {},
            onOpenExistingBook = {},
            onDismissDuplicate = {},
            onDuplicateAddCopy = { _, _, _ -> },
            onDuplicateAddEdition = { _, _ -> },
            onDuplicateSaveSeparately = {},
            onNavigateBack = {},
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    val context = ptContext()
    val worksSectionHeader = context.getString(R.string.search_results_works_section).uppercase()
    val worksCountSummary = context.resources.getQuantityString(R.plurals.search_results_count_summary, 1, 1)
    val confirmActionLabel = context.getString(R.string.search_edition_select_action)
    val sharedHeaderLabel = context.getString(R.string.search_slot_shared_editions_label, 2)
    val secondaryDrawerTitle = context.getString(R.string.search_secondary_languages_section_title)

    // 0. Search input field -> Allo, never Lora
    val queryInputStyle =
      composeTestRule.onNodeWithTag("search_query_input", useUnmergedTree = true).resolvedStyle()
    assertEquals(AlloFontFamily, queryInputStyle.fontFamily)
    assertNotEquals(LoraFontFamily, queryInputStyle.fontFamily)

    // 1. "OBRAS E EDIÇÕES" editorial kicker header -> Allo, never Lora
    val worksHeaderStyle = composeTestRule.onNodeWithText(worksSectionHeader, useUnmergedTree = true).resolvedStyle()
    assertEquals(AlloFontFamily, worksHeaderStyle.fontFamily)
    assertNotEquals(LoraFontFamily, worksHeaderStyle.fontFamily)

    // 2. Results count summary ("1 obra") -> Allo
    val countStyle = composeTestRule.onNodeWithText(worksCountSummary, useUnmergedTree = true).resolvedStyle()
    assertEquals(AlloFontFamily, countStyle.fontFamily)
    assertNotEquals(LoraFontFamily, countStyle.fontFamily)

    // 3. Work card title -> Libron Normal
    val titleStyle =
      composeTestRule
        .onNode(
          hasAnyAncestor(hasTestTag("search_work_card_0")) and hasText("A Hora da Estrela"),
          useUnmergedTree = true,
        )
        .resolvedStyle()
    assertEquals(LibronFontFamily, titleStyle.fontFamily)
    assertEquals(FontWeight.Normal, titleStyle.fontWeight)
    assertNotEquals(LoraFontFamily, titleStyle.fontFamily)

    // 4. Author name -> Allo Normal, non-italic
    val authorStyle =
      composeTestRule
        .onNode(
          hasAnyAncestor(hasTestTag("search_work_card_0")) and hasText("Clarice Lispector"),
          useUnmergedTree = true,
        )
        .resolvedStyle()
    assertEquals(AlloFontFamily, authorStyle.fontFamily)
    assertEquals(FontWeight.Normal, authorStyle.fontWeight)
    assertEquals(FontStyle.Normal, authorStyle.fontStyle)
    assertNotEquals(LoraFontFamily, authorStyle.fontFamily)

    // 5. Year & genre metadata line -> Allo
    val yearMetaStyle =
      composeTestRule
        .onNode(
          hasAnyAncestor(hasTestTag("search_work_card_0")) and hasText("1977", substring = true),
          useUnmergedTree = true,
        )
        .resolvedStyle()
    assertEquals(AlloFontFamily, yearMetaStyle.fontFamily)
    assertNotEquals(LoraFontFamily, yearMetaStyle.fontFamily)

    // 6. Expanded gallery shared editions label, pills, and confirm button -> Allo
    composeTestRule.onNodeWithTag("search_slot_shared_editions_header_0", useUnmergedTree = true).performScrollTo()
    composeTestRule.onNodeWithText(sharedHeaderLabel, useUnmergedTree = true).assertExists()
    val sharedHeaderStyle =
      composeTestRule.onNodeWithTag("search_slot_shared_editions_header_0", useUnmergedTree = true).resolvedStyle()
    assertEquals(AlloFontFamily, sharedHeaderStyle.fontFamily)
    assertNotEquals(LoraFontFamily, sharedHeaderStyle.fontFamily)

    composeTestRule.onNodeWithTag("search_slot_edition_option_0_0").performScrollTo()
    val variantPillStyle =
      composeTestRule.onNodeWithTag("search_slot_edition_option_0_0").resolvedStyle()
    assertEquals(AlloFontFamily, variantPillStyle.fontFamily)
    assertEquals(FontWeight.Medium, variantPillStyle.fontWeight)
    assertNotEquals(LoraFontFamily, variantPillStyle.fontFamily)

    composeTestRule.onNodeWithTag("search_confirm_edition_button").performScrollTo()
    composeTestRule.onNodeWithText(confirmActionLabel, useUnmergedTree = true).assertExists()
    val confirmButtonTextStyle =
      composeTestRule.onNodeWithTag("search_confirm_edition_button").resolvedStyle()
    assertEquals(AlloFontFamily, confirmButtonTextStyle.fontFamily)
    assertEquals(FontWeight.Medium, confirmButtonTextStyle.fontWeight)
    assertNotEquals(LoraFontFamily, confirmButtonTextStyle.fontFamily)

    // 7. Contextual drawer ("Obras em outros idiomas") -> Allo
    composeTestRule.onNodeWithTag("search_secondary_languages_toggle", useUnmergedTree = true).performScrollTo()
    val secondaryTitleStyle =
      composeTestRule.onNodeWithText(secondaryDrawerTitle, useUnmergedTree = true).resolvedStyle()
    assertEquals(AlloFontFamily, secondaryTitleStyle.fontFamily)
    assertNotEquals(LoraFontFamily, secondaryTitleStyle.fontFamily)

    // 8. Bottom source status bar details -> Allo
    composeTestRule.onNodeWithTag("search_sources_status_toggle", useUnmergedTree = true).performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("search_sources_status_details", useUnmergedTree = true).performScrollTo()
    val sourcesBarStyle =
      composeTestRule
        .onNode(
          hasAnyAncestor(hasTestTag("search_sources_status_details")) and hasText("Google", substring = true),
          useUnmergedTree = true,
        )
        .resolvedStyle()
    assertEquals(AlloFontFamily, sourcesBarStyle.fontFamily)
    assertNotEquals(LoraFontFamily, sourcesBarStyle.fontFamily)
  }
}
