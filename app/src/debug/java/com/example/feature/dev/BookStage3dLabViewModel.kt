package com.example.feature.dev

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.data.repository.LibraryRepository
import com.example.core.model.BookDetailAggregate
import com.example.core.model.CatalogBook
import com.example.core.model.Edition
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn

@OptIn(ExperimentalCoroutinesApi::class)
class BookStage3dLabViewModel(
  private val libraryRepository: LibraryRepository,
  private val samplePhotoCoverUri: String,
) : ViewModel() {

  private val modelTypeFlow = MutableStateFlow(BookLabModelType.TYPOGRAPHIC)
  private val selectedWorkIdFlow = MutableStateFlow<Long?>(null)
  private val selectedEditionIdFlow = MutableStateFlow<Long?>(null)

  private val libraryBooksFlow = libraryRepository.observeAllBooks()

  private val effectiveWorkIdFlow =
    combine(libraryBooksFlow, selectedWorkIdFlow) { books, requestedWorkId ->
      when {
        books.isEmpty() -> null
        requestedWorkId != null && books.any { it.id == requestedWorkId } -> requestedWorkId
        else -> books.first().id
      }
    }

  private val selectedBookDetailFlow =
    effectiveWorkIdFlow.flatMapLatest { workId ->
      if (workId == null) flowOf(null) else libraryRepository.observeBookDetail(workId)
    }

  private val typographicSample =
    BookLabActiveBook(
      modelType = BookLabModelType.TYPOGRAPHIC,
      title = "Grande Sertão: Veredas",
      author = "João Guimarães Rosa",
      coverUri = null,
      publisherText = "Companhia das Letras",
      publicationYear = 1956,
      totalPages = 600,
      isFavorite = true,
      backArtworkKey = "dev_lab_typographic_sample",
    )

  private val photoSample =
    BookLabActiveBook(
      modelType = BookLabModelType.PHOTO,
      title = "O Mapa das Sombras",
      author = "Helena Vasconcelos",
      coverUri = samplePhotoCoverUri,
      publisherText = "Editora Horizonte",
      publicationYear = 2021,
      totalPages = 384,
      isFavorite = false,
      backArtworkKey = "dev_lab_photo_sample",
    )

  val uiState: StateFlow<BookStage3dLabUiState> =
    combine(
        modelTypeFlow,
        libraryBooksFlow,
        effectiveWorkIdFlow,
        selectedBookDetailFlow,
        selectedEditionIdFlow,
      ) { modelType, books, effectiveWorkId, detail, requestedEditionId ->
        val matchingDetail = detail?.takeIf { it.work.id == effectiveWorkId }
        val editions = matchingDetail?.editions?.map { it.edition }.orEmpty()
        val resolvedEdition = resolveEdition(editions = editions, requestedEditionId = requestedEditionId)
        val activeBook =
          when (modelType) {
            BookLabModelType.TYPOGRAPHIC -> typographicSample
            BookLabModelType.PHOTO -> photoSample
            BookLabModelType.LIBRARY_BOOK ->
              resolveLibraryActiveBook(
                books = books,
                effectiveWorkId = effectiveWorkId,
                detail = matchingDetail,
                edition = resolvedEdition,
              )
          }

        BookStage3dLabUiState(
          modelType = modelType,
          libraryBooks = books,
          selectedWorkId = effectiveWorkId,
          selectedBookEditions = editions,
          selectedEditionId = resolvedEdition?.id,
          activeBook = activeBook,
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = BookStage3dLabUiState(activeBook = typographicSample),
      )

  fun selectModelType(type: BookLabModelType) {
    modelTypeFlow.value = type
  }

  fun selectLibraryBook(workId: Long) {
    selectedWorkIdFlow.value = workId
    selectedEditionIdFlow.value = null
    modelTypeFlow.value = BookLabModelType.LIBRARY_BOOK
  }

  fun selectLibraryEdition(editionId: Long) {
    selectedEditionIdFlow.value = editionId
    modelTypeFlow.value = BookLabModelType.LIBRARY_BOOK
  }

  private fun resolveEdition(
    editions: List<Edition>,
    requestedEditionId: Long?,
  ): Edition? {
    if (editions.isEmpty()) return null
    return editions.firstOrNull { it.id == requestedEditionId }
      ?: editions.firstOrNull { it.isPrimary }
      ?: editions.first()
  }

  private fun resolveLibraryActiveBook(
    books: List<CatalogBook>,
    effectiveWorkId: Long?,
    detail: BookDetailAggregate?,
    edition: Edition?,
  ): BookLabActiveBook {
    val catalogMatch = books.firstOrNull { it.id == effectiveWorkId } ?: books.firstOrNull()
    val work = detail?.work ?: catalogMatch?.work
    val resolvedEdition = edition ?: catalogMatch?.primaryEdition
    if (work == null) {
      return typographicSample.copy(modelType = BookLabModelType.LIBRARY_BOOK)
    }
    val coverUri = resolvedEdition?.coverUri?.trim()?.takeIf { it.isNotEmpty() }
    val editionLabel =
      resolvedEdition?.editionLabel?.takeIf { it.isNotBlank() }
        ?: resolvedEdition?.publisherOrNote?.takeIf { it.isNotBlank() }
    return BookLabActiveBook(
      modelType = BookLabModelType.LIBRARY_BOOK,
      title = work.title,
      author = work.author,
      coverUri = coverUri,
      publisherText = resolvedEdition?.publisherOrNote,
      publicationYear = resolvedEdition?.publicationYear,
      totalPages = resolvedEdition?.totalPages ?: catalogMatch?.totalPages,
      isFavorite = work.isFavorite,
      backArtworkKey = "work_${work.id}_edition_${resolvedEdition?.id ?: 0L}",
      editionLabel = editionLabel,
      hasMissingLibraryCover = coverUri == null,
    )
  }
}
