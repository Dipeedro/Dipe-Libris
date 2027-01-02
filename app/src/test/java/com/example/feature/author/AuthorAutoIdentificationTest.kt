package com.example.feature.author

import com.example.core.bibliographic.network.ExternalAuthorCandidate
import com.example.core.data.local.db.ContributorEntity
import com.example.core.data.repository.LocalAuthorCandidate
import com.example.core.model.ContributorRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthorAutoIdentificationTest {
  private val context =
    AuthorAutoIdentificationContext(
      name = "Machado de Assis",
      workTitles = listOf("Dom Casmurro", "O Alienista"),
      roles = setOf(ContributorRole.AUTHOR),
      birthDateText = "1839-06-21",
      deathDateText = "1908-09-29",
    )

  private fun candidate(
    name: String = "Machado de Assis",
    olid: String? = "OL123A",
    qid: String? = "Q123",
    evidence: String? = "Dom Casmurro",
    topWorkTitle: String? = "Dom Casmurro",
    occupations: List<String> = listOf("escritor"),
    sources: Set<String> = setOf("openlibrary", "wikidata"),
    birth: String? = "21 June 1839",
    death: String? = "29 September 1908",
    ownerId: Long? = null,
    ownerConflict: Boolean = false,
  ) =
    ExternalAuthorCandidate(
      name = name,
      openLibraryOlid = olid,
      wikidataQid = qid,
      birthDateText = birth,
      deathDateText = death,
      evidence = evidence,
      topWorkTitle = topWorkTitle,
      occupations = occupations,
      sources = sources,
      existingOwnerId = ownerId,
      existingOwnerName = ownerId?.let { name },
      existingOwnerConflict = ownerConflict,
    )

  @Test
  fun exactNameWorkCrossReferenceOccupationAndDatesAutoSelect() {
    val choice =
      AuthorAutoIdentification.choose(
        context,
        localCandidates = emptyList(),
        externalCandidates = listOf(candidate()),
        searchFailed = false,
      )
    assertTrue(choice is AuthorAutoIdentificationChoice.External)
    assertEquals(
      "OL123A",
      (choice as AuthorAutoIdentificationChoice.External).candidate.openLibraryOlid,
    )
  }

  @Test
  fun exactNameAloneNeverAutoSelects() {
    val choice =
      AuthorAutoIdentification.choose(
        context.copy(workTitles = emptyList(), birthDateText = null, deathDateText = null),
        localCandidates = emptyList(),
        externalCandidates =
          listOf(
            candidate(
              qid = null,
              evidence = null,
              topWorkTitle = null,
              occupations = emptyList(),
              sources = setOf("openlibrary"),
              birth = null,
              death = null,
            )
          ),
        searchFailed = false,
      )
    assertNull(choice)
  }

  @Test
  fun ambiguousHomonymsStayForManualChoice() {
    val first = candidate(olid = "OL123A", qid = "Q123")
    val second = candidate(olid = "OL456A", qid = "Q456")
    assertNull(
      AuthorAutoIdentification.choose(
        context,
        localCandidates = emptyList(),
        externalCandidates = listOf(first, second),
        searchFailed = false,
      )
    )
  }

  @Test
  fun failedSourceNeverAutoSelects() {
    assertNull(
      AuthorAutoIdentification.choose(
        context,
        localCandidates = emptyList(),
        externalCandidates = listOf(candidate()),
        searchFailed = true,
      )
    )
  }

  @Test
  fun conflictingDatesBlockAutoSelect() {
    assertNull(
      AuthorAutoIdentification.choose(
        context,
        localCandidates = emptyList(),
        externalCandidates =
          listOf(candidate(birth = "1 January 1950", death = null, evidence = null, topWorkTitle = null)),
        searchFailed = false,
      )
    )
  }

  @Test
  fun existingOwnerIsAssociationChoiceNotCopiedIdentifier() {
    val choice =
      AuthorAutoIdentification.choose(
        context,
        localCandidates = emptyList(),
        externalCandidates = listOf(candidate(ownerId = 99L)),
        searchFailed = false,
      )
    assertTrue(choice is AuthorAutoIdentificationChoice.ExistingOwner)
  }

  @Test
  fun unresolvedLocalDuplicateByNameAloneNeverAutoMerges() {
    val local =
      LocalAuthorCandidate(
        canonical =
          ContributorEntity(
            id = 12L,
            name = "Machado de Assis",
            normalizedName = "machado de assis",
            identityResolutionState = ContributorEntity.IDENTITY_UNRESOLVED,
          ),
        memberIds = listOf(12L),
        workTitles = listOf("Memórias Póstumas de Brás Cubas"),
      )
    assertNull(
      AuthorAutoIdentification.choose(
        context.copy(birthDateText = null, deathDateText = null),
        localCandidates = listOf(local),
        externalCandidates = emptyList(),
        searchFailed = false,
      )
    )
  }

  @Test
  fun genericEvidenceWithoutWorkOrDatesNeverAutoSelects() {
    // Exact name + declared cross-reference + generic "escritor" used
    // to reach 81 points. The cross-reference only proves the two
    // external records agree with each other, not that the local
    // record is that person.
    val choice =
      AuthorAutoIdentification.choose(
        context.copy(
          workTitles = listOf("Obra Desconhecida"),
          birthDateText = null,
          deathDateText = null,
        ),
        localCandidates = emptyList(),
        externalCandidates =
          listOf(candidate(evidence = null, topWorkTitle = null, birth = null, death = null, ownerId = 99L)),
        searchFailed = false,
      )
    assertNull(choice)
  }

  @Test
  fun conflictedHomonymBlocksMargin() {
    val strong = candidate()
    val conflicted =
      candidate(olid = "OL456A", qid = "Q456", ownerConflict = true)
    assertNull(
      AuthorAutoIdentification.choose(
        context,
        localCandidates = emptyList(),
        externalCandidates = listOf(strong, conflicted),
        searchFailed = false,
      )
    )
  }

  @Test
  fun confirmedLocalWithSameWorkCanAutoAssociate() {
    val local =
      LocalAuthorCandidate(
        canonical =
          ContributorEntity(
            id = 12L,
            name = "Machado de Assis",
            normalizedName = "machado de assis",
            externalIdsJson = """{"openlibrary_author":"OL123A"}""",
            occupationsJson = """["escritor"]""",
            birthDateText = "1839-06-21",
            identityResolutionState = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
          ),
        memberIds = listOf(12L),
        workTitles = listOf("Dom Casmurro"),
      )
    val choice =
      AuthorAutoIdentification.choose(
        context,
        localCandidates = listOf(local),
        externalCandidates = emptyList(),
        searchFailed = false,
      )
    assertTrue(choice is AuthorAutoIdentificationChoice.Local)
  }

  @Test
  fun singleMatchingYearNeverAutoSelects() {
    // Exact name + cross-reference + generic occupation + one
    // matching birth year used to reach the threshold. A year alone
    // is not independent evidence.
    val choice =
      AuthorAutoIdentification.choose(
        context.copy(workTitles = listOf("Obra Desconhecida"), deathDateText = null),
        localCandidates = emptyList(),
        externalCandidates =
          listOf(
            candidate(
              evidence = "escritor brasileiro",
              topWorkTitle = null,
              birth = "1839",
              death = null,
            )
          ),
        searchFailed = false,
      )
    assertNull(choice)
  }

  @Test
  fun genericTitleSubstringNeverAutoSelects() {
    // A local book called "Contos" matching a free-text description
    // ("autor de contos e romances") is not work evidence, and even
    // a structured top work with a generic title does not qualify.
    val genericContext =
      context.copy(
        workTitles = listOf("Contos"),
        birthDateText = null,
        deathDateText = null,
      )
    assertNull(
      AuthorAutoIdentification.choose(
        genericContext,
        localCandidates = emptyList(),
        externalCandidates =
          listOf(
            candidate(
              evidence = "autor de contos e romances",
              topWorkTitle = null,
              birth = null,
              death = null,
            )
          ),
        searchFailed = false,
      )
    )
    assertNull(
      AuthorAutoIdentification.choose(
        genericContext,
        localCandidates = emptyList(),
        externalCandidates =
          listOf(
            candidate(
              evidence = "Contos",
              topWorkTitle = "Contos",
              birth = null,
              death = null,
            )
          ),
        searchFailed = false,
      )
    )
  }

  @Test
  fun completeDatesWithoutWorkCanAutoSelect() {
    val choice =
      AuthorAutoIdentification.choose(
        context.copy(workTitles = listOf("Obra Desconhecida")),
        localCandidates = emptyList(),
        externalCandidates =
          listOf(candidate(evidence = null, topWorkTitle = null)),
        searchFailed = false,
      )
    assertTrue(choice is AuthorAutoIdentificationChoice.External)
  }

  @Test
  fun incompleteCandidateDatesNeverAutoSelect() {
    // Local record states birth and death; candidate stating only
    // the birth year does not carry complete-date evidence.
    val choice =
      AuthorAutoIdentification.choose(
        context.copy(workTitles = listOf("Obra Desconhecida")),
        localCandidates = emptyList(),
        externalCandidates =
          listOf(
            candidate(
              evidence = null,
              topWorkTitle = null,
              birth = "1839",
              death = null,
            )
          ),
        searchFailed = false,
      )
    assertNull(choice)
  }
}
