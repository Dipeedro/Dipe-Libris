package com.example.feature.library

import com.example.core.model.Edition
import com.example.core.model.Work
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BookDetailStageAdapterTest {
  private val work = Work(id = 7L, title = "Dom Casmurro", author = "Machado de Assis")

  @Test
  fun mapsWorkAndEditionFields() {
    val edition =
      Edition(
        id = 11L,
        workId = 7L,
        publisherOrNote = "Editora Garnier",
        publicationYear = 1899,
        totalPages = 256,
        coverUri = "file:///covers/dom.jpg",
      )
    val params = bookDetailStageParams(work, edition)
    assertEquals("Dom Casmurro", params.title)
    assertEquals("Machado de Assis", params.author)
    assertEquals("file:///covers/dom.jpg", params.coverUri)
    assertEquals("Editora Garnier", params.publisherText)
    assertEquals(1899, params.publicationYear)
    assertEquals(256, params.totalPages)
    assertEquals("work-7-edition-11", params.backArtworkKey)
  }

  @Test
  fun missingMetadataFallsBackWithoutInventing() {
    val params = bookDetailStageParams(work, Edition(id = 3L, workId = 7L))
    assertNull(params.coverUri)
    assertNull(params.publisherText)
    assertNull(params.publicationYear)
    assertNull(params.totalPages)
    assertEquals("work-7-edition-3", params.backArtworkKey)
  }

  @Test
  fun blankAndNonPositiveValuesAreDropped() {
    val edition =
      Edition(
        id = 4L,
        workId = 7L,
        publisherOrNote = "  ",
        publicationYear = 0,
        totalPages = -5,
        coverUri = "",
      )
    val params = bookDetailStageParams(work, edition)
    assertNull(params.coverUri)
    assertNull(params.publisherText)
    assertNull(params.publicationYear)
    assertNull(params.totalPages)
  }

  @Test
  fun differentEditionsKeepSeparateStableKeys() {
    val a = bookDetailStageParams(work, Edition(id = 1L, workId = 7L, totalPages = 100))
    val b = bookDetailStageParams(work, Edition(id = 2L, workId = 7L, totalPages = 900))
    assertEquals("work-7-edition-1", a.backArtworkKey)
    assertEquals("work-7-edition-2", b.backArtworkKey)
    assertEquals(100, a.totalPages)
    assertEquals(900, b.totalPages)
    // Deterministic: same inputs, same params.
    assertEquals(a, bookDetailStageParams(work, Edition(id = 1L, workId = 7L, totalPages = 100)))
  }

  @Test
  fun noEditionStillProducesTypographicParams() {
    val params = bookDetailStageParams(work, null)
    assertEquals("Dom Casmurro", params.title)
    assertNull(params.coverUri)
    assertEquals("work-7-edition-0", params.backArtworkKey)
  }
}
