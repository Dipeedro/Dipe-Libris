package com.example.feature.library

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.core.designsystem.components.editionFormatLabel
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.BibliographicMath
import com.example.core.model.BookCopy
import com.example.core.model.Edition
import com.example.core.model.ReadingStatus
import com.example.core.model.Work

@Immutable
internal data class BookDetailActions(
  val onToggleFavorite: (Boolean) -> Unit,
  val onUpdateStatus: (ReadingStatus) -> Unit,
  val onOpenDiary: () -> Unit,
  val onConfirmDelete: () -> Unit,
  val onNavigateBack: () -> Unit,
  val onSelectEdition: (Long) -> Unit,
  val onUpdateWorkMetadata: (title: String, author: String) -> Unit,
  val onAddEdition: (EditionEditorSubmission) -> Unit,
  val onUpdateEdition: (edition: Edition, pickedCoverUri: Uri?, removeCover: Boolean) -> Unit,
  val onSetPrimaryEdition: (Long) -> Unit,
  val onDeleteEdition: (Long) -> Unit,
  val onAddCopy: (editionId: Long, CopyEditorSubmission) -> Unit,
  val onUpdateCopy: (BookCopy, setAsActiveReadingCopy: Boolean) -> Unit,
  val onDeleteCopy: (Long) -> Unit,
  val onStartJourney: (copyId: Long?, note: String?) -> Unit,
  val onStartReread: (copyId: Long?, note: String?) -> Unit,
  val onUpdateProgressByPage: (sessionId: Long, page: Int, note: String?) -> Unit,
  val onUpdateProgressByPercent: (sessionId: Long, percent: Float, note: String?) -> Unit,
  val onPauseJourney: (Long) -> Unit,
  val onResumeJourney: (Long) -> Unit,
  val onCompleteJourney: (Long) -> Unit,
  val onCompleteJourneyWithUndo: (sessionId: Long, note: String?) -> Unit,
  val onProgressUpdated: () -> Unit,
  val onSwitchActiveCopy: (sessionId: Long, copyId: Long) -> Unit,
  val onCheckMetadataUpdates: () -> Unit,
  val onAcceptSuggestion: (Long) -> Unit,
  val onRejectSuggestion: (Long) -> Unit,
  val onUpdateWorkDetails: (Work) -> Unit,
  val onToggleFeaturedOnHome: (Boolean) -> Unit = {},
)

@Stable
internal class BookDetailModalState {
  var showDeleteConfirmation by mutableStateOf(false)
  var editionPendingDelete by mutableStateOf<Edition?>(null)
  var showWorkEditSheet by mutableStateOf(false)
  var showAddEditionSheet by mutableStateOf(false)
  var editingEdition by mutableStateOf<Edition?>(null)
  var addingCopyForEditionId by mutableStateOf<Long?>(null)
  var editingCopy by mutableStateOf<BookCopy?>(null)
  var showQuickProgressSheet by mutableStateOf(false)
  var startJourneyModeIsReread by mutableStateOf<Boolean?>(null)
  var showComparisonSheet by mutableStateOf(false)
  var showEditActionsSheet by mutableStateOf(false)
  var showSuggestionsSheet by mutableStateOf(false)
}

@Composable
internal fun rememberBookDetailModalState(): BookDetailModalState =
  remember { BookDetailModalState() }

@Immutable
internal data class BookDetailHeroMetadata(
  val pagesDisplay: String,
  val yearDisplay: String,
  val editionDisplay: String,
  val secondaryMetaLine: String,
  val distinctOriginalTitle: String?,
)

@Composable
internal fun rememberBookDetailHeroMetadata(
  work: Work,
  focusedEdition: Edition?,
  language: AppLanguage,
  unspecifiedLabel: String,
): BookDetailHeroMetadata {
  val pagesDisplay =
    remember(focusedEdition?.totalPages, language, unspecifiedLabel) {
      focusedEdition?.totalPages?.let { LocaleManager.formatInteger(it, language) } ?: unspecifiedLabel
    }
  val yearDisplay =
    remember(focusedEdition?.publicationYear, unspecifiedLabel) {
      focusedEdition?.publicationYear?.toString() ?: unspecifiedLabel
    }
  val editionDisplay =
    remember(focusedEdition?.publisherOrNote, unspecifiedLabel) {
      focusedEdition?.publisherOrNote?.takeIf { it.isNotBlank() } ?: unspecifiedLabel
    }
  val seriesDisplay =
    remember(focusedEdition?.seriesName, focusedEdition?.seriesVolume) {
      focusedEdition?.seriesName?.takeIf { it.isNotBlank() }?.let { series ->
        val vol = focusedEdition.seriesVolume?.takeIf { it.isNotBlank() }
        if (vol != null) "$series #$vol" else series
      }
    }
  val formatLabel = focusedEdition?.format?.let { editionFormatLabel(it) }
  val secondaryMetaLine =
    remember(focusedEdition, formatLabel, seriesDisplay) {
      listOfNotNull(
          focusedEdition?.editionLabel?.takeIf { it.isNotBlank() },
          formatLabel,
          focusedEdition?.language?.takeIf { it.isNotBlank() },
          focusedEdition?.translator?.takeIf { it.isNotBlank() },
          seriesDisplay,
          (focusedEdition?.isbn13 ?: focusedEdition?.isbn)?.takeIf { it.isNotBlank() }?.let { "ISBN $it" },
        )
        .joinToString(" · ")
    }
  val distinctOriginalTitle =
    remember(work.title, work.originalTitle) {
      work.originalTitle?.trim()?.takeIf { orig ->
        orig.isNotEmpty() &&
          BibliographicMath.normalizeBaseTitle(orig) !=
            BibliographicMath.normalizeBaseTitle(work.title)
      }
    }
  return BookDetailHeroMetadata(
    pagesDisplay = pagesDisplay,
    yearDisplay = yearDisplay,
    editionDisplay = editionDisplay,
    secondaryMetaLine = secondaryMetaLine,
    distinctOriginalTitle = distinctOriginalTitle,
  )
}
