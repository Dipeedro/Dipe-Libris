package com.example.feature.dev.allo

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.data.local.preferences.UserPreferences
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.InterFontFamily
import com.example.core.designsystem.LocalDipeTypography
import com.example.core.designsystem.WindowWidthClass
import com.example.core.designsystem.components.BookCoverArtwork
import com.example.core.designsystem.components.EditorialSectionHeader
import com.example.core.designsystem.components.EditorialSurfaceCard
import com.example.core.designsystem.components.HairlineDivider
import com.example.core.model.ArchiveSnapshot
import com.example.core.model.BookCopy
import com.example.core.model.BookDetailAggregate
import com.example.core.model.CatalogBook
import com.example.core.model.CopyMediaType
import com.example.core.model.DiaryEntry
import com.example.core.model.Edition
import com.example.core.model.EditionFormat
import com.example.core.model.EditionWithBookCopies
import com.example.core.model.Genre
import com.example.core.model.LibraryViewMode
import com.example.core.model.ReadingJourneySummary
import com.example.core.model.ReadingProgressLog
import com.example.core.model.ReadingSession
import com.example.core.model.ReadingStatus
import com.example.core.model.Work
import com.example.feature.diary.DiaryScreen
import com.example.feature.diary.DiaryUiState
import com.example.feature.home.HomeScreen
import com.example.feature.home.HomeUiState
import com.example.feature.library.BookDetailScreen
import com.example.feature.library.BookDetailUiState
import com.example.feature.library.LibraryScreen
import com.example.feature.library.LibraryUiState
import com.example.feature.settings.SettingsScreen
import com.example.feature.statistics.StatisticsScreen

@Composable
internal fun AlloFullScreenPreviewsTab(
  state: AlloLabSessionState,
  widthClass: WindowWidthClass,
  onSelectScreenTarget: (AlloScreenPreviewTarget) -> Unit,
) {
  var useAllo by rememberSaveable { mutableStateOf(true) }
  var previewLibraryMode by rememberSaveable { mutableStateOf(LibraryViewMode.GRID) }

  val sampleData = remember { createSamplePreviewFixtures() }

  Column(
    modifier = Modifier.fillMaxWidth().testTag("allo_tab_screens"),
    verticalArrangement = Arrangement.spacedBy(DipeSpacing.md),
  ) {
    EditorialSectionHeader(
      title = "Previews de telas completas (Libron + Allo + JetBrains Mono)",
      showDivider = true,
    )

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FilterChip(
        selected = useAllo,
        onClick = { useAllo = true },
        shape = CircleShape,
        colors = alloFilterChipColors(),
        border = null,
        label = {
          Text(
            "Allo experimental (${state.activeConfig.formattedSummary()})",
            fontFamily = InterFontFamily,
            fontSize = 12.sp,
          )
        },
        modifier = Modifier.testTag("allo_screen_toggle_allo"),
      )
      FilterChip(
        selected = !useAllo,
        onClick = { useAllo = false },
        shape = CircleShape,
        colors = alloFilterChipColors(),
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
        label = { Text("Inter atual", fontFamily = InterFontFamily, fontSize = 12.sp) },
        modifier = Modifier.testTag("allo_screen_toggle_inter"),
      )
    }

    // Screen selector bar
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
    ) {
      AlloScreenPreviewTarget.entries.forEach { target ->
        val selected = state.screenTarget == target
        FilterChip(
          selected = selected,
          onClick = { onSelectScreenTarget(target) },
          shape = CircleShape,
          colors = alloFilterChipColors(),
          border =
            if (selected) null
            else BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
          label = { Text(target.label, fontFamily = InterFontFamily, fontSize = 12.sp) },
          modifier = Modifier.testTag("allo_screen_target_${target.name.lowercase()}"),
        )
      }
    }

    // Framed viewport rendering production composables (or isolated Search faithful preview)
    val previewHeight = if (widthClass == WindowWidthClass.EXPANDED) 680.dp else 600.dp
    Surface(
      shape = MaterialTheme.shapes.large,
      color = DipeTheme.colors.canvas,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      modifier = Modifier.fillMaxWidth().height(previewHeight).testTag("allo_screen_preview_frame"),
    ) {
      ProvideClassicEditorialOrAllo(useAllo = useAllo, config = state.activeConfig) {
        when (state.screenTarget) {
          AlloScreenPreviewTarget.HOME -> {
            HomeScreen(
              uiState = sampleData.homeState,
              widthClass = WindowWidthClass.COMPACT,
              onOpenBook = {},
            )
          }

          AlloScreenPreviewTarget.LIBRARY -> {
            LibraryScreen(
              uiState = sampleData.libraryState.copy(viewMode = previewLibraryMode),
              widthClass = WindowWidthClass.COMPACT,
              onSearchChange = {},
              onStatusFilterChange = {},
              onSortOrderChange = {},
              onViewModeChange = { previewLibraryMode = it },
              onOpenAddBook = {},
              onOpenBook = {},
            )
          }

          AlloScreenPreviewTarget.BOOK_DETAIL -> {
            BookDetailScreen(
              uiState = sampleData.bookDetailState,
              widthClass = WindowWidthClass.COMPACT,
              onToggleFavorite = {},
              onUpdateStatus = {},
              onOpenDiary = {},
              onConfirmDelete = {},
              onNavigateBack = {},
            )
          }

          AlloScreenPreviewTarget.SEARCH -> {
            FaithfulSearchPreview(useAllo = useAllo)
          }

          AlloScreenPreviewTarget.DIARY -> {
            DiaryScreen(
              uiState = sampleData.diaryState,
              widthClass = WindowWidthClass.COMPACT,
              onOpenNewEntry = {},
              onDeleteEntry = {},
              onNavigateBack = {},
            )
          }

          AlloScreenPreviewTarget.STATISTICS -> {
            StatisticsScreen(
              snapshot = sampleData.snapshot,
              widthClass = WindowWidthClass.COMPACT,
            )
          }

          AlloScreenPreviewTarget.SETTINGS -> {
            SettingsScreen(
              preferences = sampleData.preferences,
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
    }
  }
}

@Composable
private fun FaithfulSearchPreview(useAllo: Boolean) {
  val ext = DipeTheme.typography
  var query by remember { mutableStateOf("Dom Casmurro") }

  Column(
    modifier = Modifier.fillMaxSize().padding(DipeSpacing.md).testTag("allo_preview_search_root"),
    verticalArrangement = Arrangement.spacedBy(DipeSpacing.md),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
    ) {
      Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = null)
      Text(
        text = "Buscar e catalogar",
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
      )
    }

    OutlinedTextField(
      value = query,
      onValueChange = { query = it },
      placeholder = { Text("Título, autor ou ISBN", style = ext.uiBody) },
      leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
      trailingIcon = { Icon(Icons.Outlined.QrCodeScanner, contentDescription = null) },
      textStyle = ext.uiBody,
      shape = CircleShape,
      singleLine = true,
      modifier = Modifier.fillMaxWidth(),
    )

    Text(
      text =
        if (useAllo) "RESULTADOS DA PESQUISA · ALLO NA INTERFACE"
        else "RESULTADOS DA PESQUISA · INTER NA INTERFACE",
      style = ext.editorialKicker,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    EditorialSurfaceCard(
      containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
      contentPadding = PaddingValues(DipeSpacing.md),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        BookCoverArtwork(
          title = "Dom Casmurro",
          author = "Machado de Assis",
          isFavorite = false,
          coverUri = null,
          widthHintDp = 64.dp,
          modifier = Modifier.width(64.dp),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text("Dom Casmurro", style = ext.bookListTitle, color = MaterialTheme.colorScheme.onBackground)
          Text("Machado de Assis", style = ext.bookAuthor, color = MaterialTheme.colorScheme.onSurfaceVariant)
          Text(
            text = "Penguin-Companhia · 2016 · 400 páginas · ISBN 9788582850350",
            style = ext.monoMetadataCompact,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          OutlinedButton(onClick = {}, shape = CircleShape, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
            Text("Catalogar edição", style = ext.uiLabel)
          }
        }
      }
    }

    HairlineDivider()

    EditorialSurfaceCard(
      containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
      border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
      contentPadding = PaddingValues(DipeSpacing.md),
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Não encontrou a edição exata?", style = ext.uiTitle)
        Text(
          text = "Cadastre manualmente informando título, autor, número de páginas e editora.",
          style = ext.uiBodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

private data class SamplePreviewFixtures(
  val homeState: HomeUiState,
  val libraryState: LibraryUiState,
  val bookDetailState: BookDetailUiState.Loaded,
  val diaryState: DiaryUiState.Loaded,
  val snapshot: ArchiveSnapshot,
  val preferences: UserPreferences,
)

private fun createSamplePreviewFixtures(): SamplePreviewFixtures {
  val romance = Genre(id = 1L, slug = "romance", namePt = "Romance", nameEn = "Novel")
  val ensaio = Genre(id = 2L, slug = "essay", namePt = "Ensaio", nameEn = "Essay")

  val work1 =
    Work(
      id = 101L,
      title = "Dom Casmurro",
      author = "Machado de Assis",
      subtitle = "Edição comentada e anotada",
      primaryGenreId = 1L,
      primaryGenre = romance,
      activeSynopsis =
        "Bentinho revisita a juventude no Rio de Janeiro oitocentista e as dúvidas que marcaram sua relação com Capitu.",
      status = ReadingStatus.READING,
      isFavorite = true,
      createdAtEpochMillis = 1_700_000_000_000L,
      updatedAtEpochMillis = 1_700_200_000_000L,
    )
  val edition1 =
    Edition(
      id = 201L,
      workId = 101L,
      publisherOrNote = "Penguin-Companhia",
      publicationYear = 2016,
      totalPages = 392,
      isbn13 = "9788582850350",
      format = EditionFormat.PAPERBACK,
      isPrimary = true,
    )
  val copy1 =
    BookCopy(
      id = 301L,
      editionId = 201L,
      currentPage = 184,
      physicalFormat = "Brochura",
      label = "Exemplar anotado",
      mediaType = CopyMediaType.PHYSICAL,
    )
  val session1 =
    ReadingSession(
      id = 401L,
      workId = 101L,
      copyId = 301L,
      rereadNumber = 1,
      status = ReadingStatus.READING,
      currentPage = 184,
      totalPagesSnapshot = 392,
      progressPercent = 46.9f,
      startEpochMillis = 1_700_100_000_000L,
    )
  val logs1 =
    listOf(
      ReadingProgressLog(
        id = 1L,
        sessionId = 401L,
        recordedAtEpochMillis = 1_700_180_000_000L,
        pageNumber = 184,
        progressPercent = 46.9f,
        deltaPages = 24,
        note = "Capítulos curtos à noite.",
      )
    )

  val book1 =
    CatalogBook(
      work = work1,
      primaryEdition = edition1,
      primaryCopy = copy1,
      activeSessionId = 401L,
      activeProgressPercent = 46.9f,
      activeCurrentPage = 184,
      activeTotalPages = 392,
      activeCopyMediaType = CopyMediaType.PHYSICAL,
      primaryGenre = romance,
    )
  val book2 =
    CatalogBook(
      work =
        Work(
          id = 102L,
          title = "A Hora da Estrela",
          author = "Clarice Lispector",
          primaryGenreId = 1L,
          primaryGenre = romance,
          status = ReadingStatus.FINISHED,
          isFavorite = true,
          createdAtEpochMillis = 1_699_000_000_000L,
          updatedAtEpochMillis = 1_699_500_000_000L,
        ),
      primaryEdition = Edition(id = 202L, workId = 102L, publisherOrNote = "Rocco", publicationYear = 1998, totalPages = 88, isPrimary = true),
      primaryCopy = BookCopy(id = 302L, editionId = 202L, currentPage = 88),
      primaryGenre = romance,
    )
  val book3 =
    CatalogBook(
      work =
        Work(
          id = 103L,
          title = "Ideias para adiar o fim do mundo",
          author = "Ailton Krenak",
          primaryGenreId = 2L,
          primaryGenre = ensaio,
          status = ReadingStatus.UNREAD,
          isFavorite = false,
          createdAtEpochMillis = 1_698_000_000_000L,
          updatedAtEpochMillis = 1_698_200_000_000L,
        ),
      primaryEdition = Edition(id = 203L, workId = 103L, publisherOrNote = "Companhia das Letras", publicationYear = 2019, totalPages = 104, isPrimary = true),
      primaryCopy = BookCopy(id = 303L, editionId = 203L, currentPage = 0),
      primaryGenre = ensaio,
    )

  val snapshot =
    ArchiveSnapshot(
      totalWorks = 18,
      readingCount = 2,
      finishedCount = 11,
      unreadCount = 4,
      pausedCount = 1,
      abandonedCount = 0,
      diaryEntriesCount = 24,
      editionsCount = 21,
      copiesCount = 22,
      completedJourneysCount = 12,
      rereadsCount = 2,
      totalPagesRead = 4_380,
    )

  val journeySummary =
    ReadingJourneySummary(
      session = session1,
      copy = copy1,
      edition = edition1,
      logs = logs1,
    )

  val diaryEntries =
    listOf(
      DiaryEntry(
        id = 1L,
        workId = 101L,
        linkedBookTitle = work1.title,
        linkedBookAuthor = work1.author,
        content = "A ironia do narrador fica ainda mais evidente quando lida em voz baixa.",
        createdAtEpochMillis = 1_700_180_000_000L,
      ),
      DiaryEntry(
        id = 2L,
        workId = 101L,
        linkedBookTitle = work1.title,
        linkedBookAuthor = work1.author,
        content = "Pequenas pausas entre capítulos curtos mantêm o ritmo envolvente.",
        createdAtEpochMillis = 1_700_120_000_000L,
      ),
    )

  return SamplePreviewFixtures(
    homeState =
      HomeUiState(
        currentlyReading = listOf(book1),
        featuredBook = book1,
        isManualFeatured = false,
        snapshot = snapshot,
      ),
    libraryState =
      LibraryUiState(
        books = listOf(book1, book2, book3),
        totalCatalogCount = 3,
        readingCount = 1,
        availableGenres = listOf(romance, ensaio),
      ),
    bookDetailState =
      BookDetailUiState.Loaded(
        detail =
          BookDetailAggregate(
            work = work1,
            editions = listOf(EditionWithBookCopies(edition = edition1, copies = listOf(copy1))),
            activeJourney = journeySummary,
            journeys = listOf(journeySummary),
          ),
        diaryNotes = diaryEntries,
        focusedEditionId = edition1.id,
        isFeaturedOnHome = true,
      ),
    diaryState = DiaryUiState.Loaded(book = book1, entries = diaryEntries),
    snapshot = snapshot,
    preferences = UserPreferences(readerName = "Ana Clara", readerBio = "Leitora de romances e ensaios"),
  )
}
