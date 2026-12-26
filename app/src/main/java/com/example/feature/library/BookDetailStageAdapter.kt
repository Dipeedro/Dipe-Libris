package com.example.feature.library

import androidx.compose.runtime.Immutable
import com.example.core.model.Edition
import com.example.core.model.Work

/**
 * Presentation parameters for the cinematic 3D book in the Book Detail hero
 * (integration stage B). Pure mapping from existing domain data: title and
 * author come from the [Work]; cover, publisher, year and page count come
 * from the focused [Edition]. [com.example.core.model.BookCopy] never feeds
 * the stage, since a copy is ownership/progress, not appearance.
 */
@Immutable
internal data class BookDetailStageParams(
  val title: String,
  val author: String,
  val coverUri: String?,
  val publisherText: String?,
  val publicationYear: Int?,
  val totalPages: Int?,
  val backArtworkKey: String,
)

internal fun bookDetailStageParams(work: Work, edition: Edition?): BookDetailStageParams =
  BookDetailStageParams(
    title = work.title,
    author = work.author,
    coverUri = edition?.coverUri?.takeIf { it.isNotBlank() },
    publisherText = edition?.publisherOrNote?.takeIf { it.isNotBlank() },
    publicationYear = edition?.publicationYear?.takeIf { it > 0 },
    // Real page count drives thickness inside the stage, which already
    // clamps it; unknown pages stay null instead of inventing a number.
    totalPages = edition?.totalPages?.takeIf { it > 0 },
    // Stable per work+edition so back artwork and patina never change
    // between openings or recompositions.
    backArtworkKey = "work-${work.id}-edition-${edition?.id ?: 0L}",
  )
