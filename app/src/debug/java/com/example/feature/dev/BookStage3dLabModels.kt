package com.example.feature.dev

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import com.example.core.designsystem.components.BookStage3dCameraState
import com.example.core.model.CatalogBook
import com.example.core.model.Edition

enum class BookLabModelType {
  TYPOGRAPHIC,
  PHOTO,
  LIBRARY_BOOK,
}

@Immutable
data class BookLabActiveBook(
  val modelType: BookLabModelType,
  val title: String,
  val author: String,
  val coverUri: String? = null,
  val fallbackCoverUris: List<String> = emptyList(),
  val publisherText: String? = null,
  val publicationYear: Int? = null,
  val totalPages: Int? = 320,
  val backArtworkKey: String? = null,
  val editionLabel: String? = null,
  val hasMissingLibraryCover: Boolean = false,
)

@Immutable
data class BookStage3dLabUiState(
  val modelType: BookLabModelType = BookLabModelType.TYPOGRAPHIC,
  val libraryBooks: List<CatalogBook> = emptyList(),
  val selectedWorkId: Long? = null,
  val selectedBookEditions: List<Edition> = emptyList(),
  val selectedEditionId: Long? = null,
  val activeBook: BookLabActiveBook,
) {
  val isLibraryEmpty: Boolean
    get() = modelType == BookLabModelType.LIBRARY_BOOK && libraryBooks.isEmpty()
}

/** Lab name for the production camera; one shared implementation, no divergence. */
typealias BookStage3dLabCameraState = BookStage3dCameraState

@Composable
fun rememberBookStage3dLabCameraState(): BookStage3dLabCameraState =
  remember { BookStage3dCameraState() }
