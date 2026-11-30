package com.example

import com.example.core.bibliographic.domain.EditionIdentityEngine
import com.example.core.bibliographic.domain.EditionIdentityVerdict
import com.example.core.bibliographic.domain.WorkGroupingEngine
import com.example.core.model.CandidateContributor
import com.example.core.model.ContributorRole
import com.example.core.model.CoverCandidate
import com.example.core.model.EditionFormat
import com.example.core.model.LanguageConfidence
import com.example.core.model.LanguageTier
import com.example.core.model.MetadataSource
import com.example.core.model.SearchEditionCandidate
import com.example.core.model.SynopsisCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditionIdentityEngineTest {

  private fun baseEdition(
    id: String,
    title: String = "Harry Potter and the Philosopher's Stone",
    subtitle: String? = null,
    editionTitle: String? = null,
    authors: List<CandidateContributor> = listOf(CandidateContributor("J. K. Rowling", ContributorRole.AUTHOR)),
    publisher: String? = "Bloomsbury",
    year: Int? = 1997,
    pages: Int? = 223,
    isbn13: String? = null,
    isbn10: String? = null,
    language: String? = "en",
    canonicalLanguageTag: String? = language,
    format: EditionFormat? = null,
    editionLabel: String? = null,
    externalWorkKey: String? = "OL82563W",
    externalIds: Map<String, String> = emptyMap(),
    coverUrl: String? = null,
    source: MetadataSource = MetadataSource.OPEN_LIBRARY,
    reliability: Int = 60,
  ): SearchEditionCandidate =
    SearchEditionCandidate(
      candidateId = id,
      workTitle = title,
      subtitle = subtitle,
      editionTitle = editionTitle,
      contributors = authors,
      publisher = publisher,
      publicationYear = year,
      totalPages = pages,
      isbn13 = isbn13,
      isbn10 = isbn10,
      language = language,
      canonicalLanguageTag = canonicalLanguageTag,
      languageTierRank =
        when (language) {
          "pt" -> LanguageTier.PT_BR.rank
          "en" -> LanguageTier.EN.rank
          else -> LanguageTier.PT_PT_OR_OTHER.rank
        },
      languageConfidenceName = LanguageConfidence.CONFIRMED.name,
      format = format,
      editionLabel = editionLabel,
      externalWorkKey = externalWorkKey,
      externalIds = externalIds,
      coverCandidates =
        if (coverUrl != null) listOf(CoverCandidate(imageUrl = coverUrl, source = source, matchesIsbn = isbn13 != null || isbn10 != null))
        else emptyList(),
      synopsisCandidates =
        listOf(SynopsisCandidate(text = "Synopsis from $id with plenty of bibliographic detail for ranking.", language = language, source = source)),
      sources = listOf(source),
      reliabilityScore = reliability,
    )

  @Test
  fun isbn10AndIsbn13Equivalence_mergesCrossSourceRecordsLosslessly() {
    val ol =
      baseEdition(
        id = "ol_hp1",
        title = "Harry Potter and the Philosopher’s Stone",
        authors = listOf(CandidateContributor("Rowling, J. K.", ContributorRole.AUTHOR)),
        isbn10 = "0747532699",
        isbn13 = null,
        publisher = null,
        year = 1997,
        pages = null,
        coverUrl = "https://covers.openlibrary.org/b/id/8264101-L.jpg",
        source = MetadataSource.OPEN_LIBRARY,
        reliability = 72,
      )
    val gb =
      baseEdition(
        id = "gb_hp1",
        title = "Harry Potter and the Philosopher's Stone",
        authors = listOf(CandidateContributor("J. K. Rowling", ContributorRole.AUTHOR)),
        isbn13 = "9780747532699",
        isbn10 = null,
        publisher = "Bloomsbury Publishing",
        year = 1997,
        pages = 223,
        coverUrl = "https://books.google.com/books/content?id=wrOQLV6xB-wC&printsec=frontcover&img=1&zoom=1",
        source = MetadataSource.GOOGLE_BOOKS,
        reliability = 78,
      )

    val assessment = EditionIdentityEngine.assessMatch(ol, gb)
    assertEquals(EditionIdentityVerdict.CONFIRMED_DUPLICATE, assessment.verdict)
    assertTrue(assessment.shouldMerge)

    val groups = WorkGroupingEngine.groupCandidates(listOf(ol, gb), preferredLanguage = "pt")
    assertEquals(1, groups.size)
    assertEquals(1, groups.first().editions.size)

    val merged = groups.first().editions.first()
    assertEquals("9780747532699", merged.isbn13)
    assertEquals("0747532699", merged.isbn10)
    assertEquals(223, merged.totalPages)
    assertNotNull(merged.publisher)
    assertEquals(2, merged.coverCandidates.size)
    assertTrue(merged.sources.containsAll(listOf(MetadataSource.OPEN_LIBRARY, MetadataSource.GOOGLE_BOOKS)))
    assertTrue(merged.workTitle.contains("Philosopher"))
  }

  @Test
  fun dirtyIsbnAssignedToUnrelatedBook_failsSanityCheckAndDoesNotMerge() {
    val hp =
      baseEdition(
        id = "hp1",
        title = "Harry Potter and the Philosopher's Stone",
        isbn13 = "9780747532699",
      )
    val unrelated =
      baseEdition(
        id = "calc",
        title = "Multivariable Calculus and Linear Algebra",
        authors = listOf(CandidateContributor("James Stewart", ContributorRole.AUTHOR)),
        isbn13 = "9780747532699",
        externalWorkKey = "OL999999W",
      )

    val assessment = EditionIdentityEngine.assessMatch(hp, unrelated)
    assertEquals(EditionIdentityVerdict.DISTINCT_EDITION, assessment.verdict)
    assertFalse(assessment.shouldMerge)
    assertTrue("author_mismatch" in assessment.conflicts || "isbn_title_sanity_failed" in assessment.conflicts)
  }

  @Test
  fun distinctEditionsIllustratedRevisedFormatHousesLanguagesVolumes_neverMerge() {
    val standard =
      baseEdition(
        id = "std",
        title = "Harry Potter and the Philosopher's Stone",
        format = EditionFormat.PAPERBACK,
        pages = 223,
      )
    val illustrated =
      baseEdition(
        id = "illus",
        title = "Harry Potter and the Philosopher's Stone",
        subtitle = "Illustrated Edition (Jim Kay)",
        editionLabel = "Illustrated Edition",
        pages = 246,
      )
    val revised =
      baseEdition(
        id = "rev",
        title = "Harry Potter and the Philosopher's Stone",
        editionLabel = "Revised Edition",
      )
    val hardcover =
      baseEdition(
        id = "hc",
        title = "Harry Potter and the Philosopher's Stone",
        format = EditionFormat.HARDCOVER,
      )
    val gryffindor =
      baseEdition(
        id = "gryf",
        title = "Harry Potter and the Philosopher's Stone: Gryffindor Edition",
      )
    val slytherin =
      baseEdition(
        id = "slyth",
        title = "Harry Potter and the Philosopher's Stone: Slytherin Edition",
      )
    val portuguese =
      baseEdition(
        id = "pt",
        title = "Harry Potter e a Pedra Filosofal",
        language = "pt",
        canonicalLanguageTag = "pt-br",
        publisher = "Rocco",
      )
    val spanish =
      baseEdition(
        id = "es",
        title = "Harry Potter y la piedra filosofal",
        language = "es",
        canonicalLanguageTag = "es",
        publisher = "Salamandra",
      )
    val vol2 = baseEdition(id = "vol2", title = "Harry Potter, Book 2")
    val vol1 = baseEdition(id = "vol1", title = "Harry Potter, Book 1")
    val divergentPages = baseEdition(id = "pages420", title = "Harry Potter and the Philosopher's Stone", pages = 420)

    assertFalse(EditionIdentityEngine.assessMatch(standard, illustrated).shouldMerge)
    assertFalse(EditionIdentityEngine.assessMatch(standard, revised).shouldMerge)
    assertFalse(EditionIdentityEngine.assessMatch(standard, hardcover).shouldMerge)
    assertFalse(EditionIdentityEngine.assessMatch(gryffindor, slytherin).shouldMerge)
    assertFalse(EditionIdentityEngine.assessMatch(standard, portuguese).shouldMerge)
    assertFalse(EditionIdentityEngine.assessMatch(portuguese, spanish).shouldMerge)
    assertFalse(EditionIdentityEngine.assessMatch(vol1, vol2).shouldMerge)
    assertFalse(EditionIdentityEngine.assessMatch(standard, divergentPages).shouldMerge)
  }

  @Test
  fun nonIsbnRecords_mergeOnlyWhenCorroboratedAndRefuseWeakSimilarity() {
    val apple =
      baseEdition(
        id = "ab_1",
        title = "Harry Potter e a Pedra Filosofal",
        authors = listOf(CandidateContributor("Rowling, J. K.", ContributorRole.AUTHOR)),
        publisher = "Editora Rocco Ltda.",
        year = 2000,
        language = "pt",
        canonicalLanguageTag = "pt-br",
        format = null,
        source = MetadataSource.APPLE_BOOKS,
      )
    val googleMatchingEbook =
      baseEdition(
        id = "gb_1",
        title = "Harry Potter e a Pedra Filosofal",
        authors = listOf(CandidateContributor("J. K. Rowling", ContributorRole.AUTHOR)),
        publisher = "Rocco",
        year = 2000,
        language = "pt",
        canonicalLanguageTag = "pt-br",
        format = EditionFormat.EBOOK,
        source = MetadataSource.GOOGLE_BOOKS,
      )
    val matched = EditionIdentityEngine.assessMatch(apple, googleMatchingEbook)
    assertTrue(matched.shouldMerge)

    val weakA = baseEdition(id = "weakA", publisher = null, year = null, pages = null, coverUrl = null)
    val weakB = baseEdition(id = "weakB", publisher = null, year = null, pages = null, coverUrl = null, source = MetadataSource.GOOGLE_BOOKS)
    val weakResult = EditionIdentityEngine.assessMatch(weakA, weakB)
    assertFalse(weakResult.shouldMerge)
    assertEquals(EditionIdentityVerdict.DISTINCT_EDITION, weakResult.verdict)

    val diffPubA = baseEdition(id = "dpA", publisher = "Bloomsbury", year = 2014)
    val diffPubB = baseEdition(id = "dpB", publisher = "Scholastic", year = 2014, source = MetadataSource.GOOGLE_BOOKS)
    val diffPubResult = EditionIdentityEngine.assessMatch(diffPubA, diffPubB)
    assertFalse(diffPubResult.shouldMerge)
    assertTrue("publisher_mismatch" in diffPubResult.conflicts)
  }
}
