package com.example.feature.author

import com.example.core.bibliographic.network.ExternalAuthorCandidate
import com.example.core.data.local.db.ContributorEntity
import com.example.core.data.repository.ContributorProfileRepository
import com.example.core.data.repository.LocalAuthorCandidate
import com.example.core.model.BibliographicMath
import com.example.core.model.ContributorRole

/** Local evidence available before an unresolved author is identified. */
internal data class AuthorAutoIdentificationContext(
  val name: String,
  val workTitles: List<String> = emptyList(),
  val roles: Set<ContributorRole> = emptySet(),
  val birthDateText: String? = null,
  val deathDateText: String? = null,
  val occupations: List<String> = emptyList(),
)

internal sealed interface AuthorAutoIdentificationChoice {
  data class External(val candidate: ExternalAuthorCandidate) : AuthorAutoIdentificationChoice

  data class Local(val candidate: LocalAuthorCandidate) : AuthorAutoIdentificationChoice

  data class ExistingOwner(val candidate: ExternalAuthorCandidate) :
    AuthorAutoIdentificationChoice
}

internal data class AuthorAutoIdentificationScore(
  val choice: AuthorAutoIdentificationChoice,
  val score: Int,
  val corroborations: Int,
  val exactName: Boolean,
  /**
   * Evidence tying the local record to this person beyond the name and
   * beyond the external records agreeing with each other: a specific
   * work with exact structured title correspondence, or complete
   * compatible dates. A declared Open Library/Wikidata
   * cross-reference only proves the two external records are the same
   * person; it never proves the local record is that person. A
   * generic occupation such as "writer", a single matching year, a
   * generic title such as "Contos", or a substring inside a free-text
   * description proves almost nothing and never qualifies.
   */
  val hasIndependentEvidence: Boolean,
  /** Conflicted candidates compete for the margin but are never chosen. */
  val selectable: Boolean = true,
)

/**
 * Conservative automatic identification for a user tap on an unresolved
 * author. Name only locates candidates: automatic confirmation additionally
 * requires a high score, at least two independent corroborations beyond the
 * name, no failed source, and a clear margin over every other candidate.
 * Anything else remains in the assisted candidate sheet.
 */
internal object AuthorAutoIdentification {
  const val MINIMUM_SCORE = 72
  const val MINIMUM_MARGIN = 15

  fun choose(
    context: AuthorAutoIdentificationContext,
    localCandidates: List<LocalAuthorCandidate>,
    externalCandidates: List<ExternalAuthorCandidate>,
    searchFailed: Boolean,
  ): AuthorAutoIdentificationChoice? {
    if (searchFailed) return null
    val scored = scoreAll(context, localCandidates, externalCandidates)
    val best = scored.firstOrNull() ?: return null
    val runnerUp = scored.getOrNull(1)
    if (
      !best.selectable ||
        !best.exactName ||
        !best.hasIndependentEvidence ||
        best.corroborations < 2 ||
        best.score < MINIMUM_SCORE
    ) {
      return null
    }
    if (runnerUp != null && best.score - runnerUp.score < MINIMUM_MARGIN) return null
    return best.choice
  }

  internal fun scoreAll(
    context: AuthorAutoIdentificationContext,
    localCandidates: List<LocalAuthorCandidate>,
    externalCandidates: List<ExternalAuthorCandidate>,
  ): List<AuthorAutoIdentificationScore> {
    // Conflicted candidates stay in the ranking so a homonym whose
    // identifier ownership is disputed still blocks the margin instead
    // of being silently excluded from the competition.
    val external =
      externalCandidates
        .filter { it.hasIdentifier }
        .map { scoreExternal(context, it) }
    val representedOwners =
      externalCandidates.mapNotNull { it.existingOwnerId }.toSet()
    val local =
      localCandidates
        .filter { it.canonical.id !in representedOwners }
        .map { scoreLocal(context, it) }
    return (external + local).sortedByDescending { it.score }
  }

  private fun scoreExternal(
    context: AuthorAutoIdentificationContext,
    candidate: ExternalAuthorCandidate,
  ): AuthorAutoIdentificationScore {
    var score = 0
    var corroborations = 0
    val nameScore = nameScore(context.name, candidate.name, candidate.alternateNames)
    score += nameScore
    if (candidate.sources.size >= 2) {
      // Candidates are only combined across sources on an exact declared
      // OLID/QID cross-reference, so this is independent corroboration.
      score += 18
      corroborations++
    } else if (candidate.hasIdentifier) {
      score += 5
    }
    if (candidate.openLibraryOlid != null && candidate.wikidataQid != null) {
      score += 6
    }
    val workMatch = specificWorkMatches(context.workTitles, listOfNotNull(candidate.topWorkTitle))
    if (workMatch) {
      score += 30
      corroborations++
    }
    if (occupationMatches(context, candidate.occupations + listOfNotNull(candidate.evidence))) {
      score += 12
      corroborations++
    }
    val dateScore =
      dateScore(
        context.birthDateText,
        context.deathDateText,
        candidate.birthDateText,
        candidate.deathDateText,
      )
    score += dateScore
    val strongDates =
      hasStrongDateEvidence(
        context.birthDateText,
        context.deathDateText,
        candidate.birthDateText,
        candidate.deathDateText,
      )
    if (strongDates) corroborations++
    if (candidate.existingOwnerId != null) {
      // The identifier already belongs to a confirmed local group. That is
      // evidence for association, never permission to copy the identifier.
      score += 14
      corroborations++
    }
    return AuthorAutoIdentificationScore(
      choice =
        if (candidate.existingOwnerId != null) {
          AuthorAutoIdentificationChoice.ExistingOwner(candidate)
        } else {
          AuthorAutoIdentificationChoice.External(candidate)
        },
      score = score,
      corroborations = corroborations,
      exactName = nameScore >= 42,
      hasIndependentEvidence = workMatch || strongDates,
      selectable = !candidate.existingOwnerConflict,
    )
  }

  private fun scoreLocal(
    context: AuthorAutoIdentificationContext,
    candidate: LocalAuthorCandidate,
  ): AuthorAutoIdentificationScore {
    val nameScore = nameScore(context.name, candidate.canonical.name, emptyList())
    var score = nameScore
    var corroborations = 0
    if (
      candidate.canonical.identityResolutionState ==
        ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL
    ) {
      score += 18
      corroborations++
    }
    val workMatch = specificWorkMatches(context.workTitles, candidate.workTitles)
    if (workMatch) {
      score += 30
      corroborations++
    }
    val occupations =
      ContributorProfileRepository.parseOccupations(candidate.canonical.occupationsJson)
    if (occupationMatches(context, occupations)) {
      score += 12
      corroborations++
    }
    val dateScore =
      dateScore(
        context.birthDateText,
        context.deathDateText,
        candidate.canonical.birthDateText,
        candidate.canonical.deathDateText,
      )
    score += dateScore
    val strongDates =
      hasStrongDateEvidence(
        context.birthDateText,
        context.deathDateText,
        candidate.canonical.birthDateText,
        candidate.canonical.deathDateText,
      )
    if (strongDates) corroborations++
    return AuthorAutoIdentificationScore(
      choice = AuthorAutoIdentificationChoice.Local(candidate),
      score = score,
      corroborations = corroborations,
      exactName = nameScore >= 42,
      hasIndependentEvidence = workMatch || strongDates,
    )
  }

  private fun nameScore(
    localName: String,
    candidateName: String,
    alternateNames: List<String>,
  ): Int {
    val local = BibliographicMath.normalizeText(localName)
    if (local.isBlank()) return 0
    val candidate = BibliographicMath.normalizeText(candidateName)
    if (candidate == local) return 45
    if (alternateNames.any { BibliographicMath.normalizeText(it) == local }) return 42
    val localTokens = local.split(' ').filter { it.isNotBlank() }
    val candidateTokens = candidate.split(' ').filter { it.isNotBlank() }
    if (localTokens.sorted() == candidateTokens.sorted()) return 42
    // Initials may expand ("J K Rowling" / "Joanne K Rowling"), but that is
    // supporting evidence only and never satisfies the exact-name gate.
    val surnameMatches =
      localTokens.lastOrNull() != null && localTokens.last() == candidateTokens.lastOrNull()
    val initialMatches =
      localTokens.dropLast(1).zip(candidateTokens.dropLast(1)).all { (a, b) ->
        a == b || a.length == 1 && b.startsWith(a) || b.length == 1 && a.startsWith(b)
      }
    return if (surnameMatches && initialMatches && localTokens.size == candidateTokens.size) {
      34
    } else {
      0
    }
  }

  /**
   * Exact normalized base-title correspondence against structured
   * work titles only (Open Library top work, or the local group's own
   * work titles). Substring and token-overlap matches against
   * free-text descriptions are not evidence, and generic titles
   * ("Contos", "Poemas", "Cartas", ...) never qualify however exact.
   */
  private fun specificWorkMatches(
    localTitles: List<String>,
    structuredTitles: List<String>,
  ): Boolean {
    val candidateTitles =
      structuredTitles
        .map { BibliographicMath.normalizeBaseTitle(it) }
        .filter { isSpecificTitle(it) }
        .toSet()
    if (candidateTitles.isEmpty()) return false
    return localTitles.any { title ->
      val normalized = BibliographicMath.normalizeBaseTitle(title)
      isSpecificTitle(normalized) && normalized in candidateTitles
    }
  }

  private fun isSpecificTitle(normalizedTitle: String): Boolean {
    if (normalizedTitle.isBlank() || normalizedTitle in GENERIC_TITLES) return false
    val tokens = normalizedTitle.split(' ').filter { it.isNotBlank() }
    return tokens.size >= 2 || normalizedTitle.length >= 6
  }

  private val GENERIC_TITLES =
    setOf(
      "contos",
      "poemas",
      "poesia",
      "poesias",
      "cartas",
      "cronicas",
      "romance",
      "romances",
      "novelas",
      "teatro",
      "obras",
      "obras completas",
      "obras escolhidas",
      "ensaios",
      "memorias",
      "diario",
      "autobiografia",
      "selected works",
      "collected works",
      "complete works",
      "poems",
      "stories",
      "short stories",
      "letters",
      "tales",
      "essays",
      "plays",
      "novels",
    )

  private fun occupationMatches(
    context: AuthorAutoIdentificationContext,
    candidateOccupations: List<String>,
  ): Boolean {
    val text = BibliographicMath.normalizeText(candidateOccupations.joinToString(" "))
    if (text.isBlank()) return false
    val localOccupations = BibliographicMath.normalizeText(context.occupations.joinToString(" "))
    if (
      localOccupations.isNotBlank() &&
        localOccupations.split(' ').filter { it.length > 4 }.any { it in text }
    ) {
      return true
    }
    val keywords =
      buildSet {
        if (context.roles.any { it == ContributorRole.AUTHOR || it == ContributorRole.CO_AUTHOR }) {
          addAll(
            listOf(
              "writer",
              "author",
              "novelist",
              "poet",
              "escritor",
              "escritora",
              "autor",
              "autora",
              "romancista",
              "poeta",
              "dramaturgo",
              "dramaturga",
            )
          )
        }
        if (ContributorRole.TRANSLATOR in context.roles) {
          addAll(listOf("translator", "tradutor", "tradutora", "linguist", "linguista"))
        }
        if (ContributorRole.ILLUSTRATOR in context.roles) {
          addAll(
            listOf("illustrator", "artist", "ilustrador", "ilustradora", "artista", "cartoonist")
          )
        }
        if (ContributorRole.EDITOR_ORGANIZER in context.roles) {
          addAll(listOf("editor", "publisher", "organizador", "organizadora", "editora"))
        }
        if (ContributorRole.PREFACE_BY in context.roles) {
          addAll(listOf("writer", "author", "escritor", "escritora", "critic", "critico"))
        }
      }
    return keywords.any { keyword -> Regex("(^| )$keyword( |$)").containsMatchIn(text) }
  }

  /**
   * Scoring only: a matching year supports, a conflicting year
   * strongly opposes. A year alone is never independent evidence;
   * see [hasStrongDateEvidence].
   */
  private fun dateScore(
    localBirth: String?,
    localDeath: String?,
    candidateBirth: String?,
    candidateDeath: String?,
  ): Int {
    var score = 0
    var compared = false
    listOf(localBirth to candidateBirth, localDeath to candidateDeath).forEach { (local, candidate) ->
      val localYear = yearOf(local)
      val candidateYear = yearOf(candidate)
      if (localYear != null && candidateYear != null) {
        compared = true
        score += if (kotlin.math.abs(localYear - candidateYear) <= 1) 10 else -45
      }
    }
    return if (compared) score else 0
  }

  /**
   * Independent date evidence requires complete dates (year, month
   * and day) that match exactly for every date the local record
   * states: birth, and death when the local record has one. A
   * candidate stating only a year, or only birth when the local
   * record also states death, does not qualify.
   */
  private fun hasStrongDateEvidence(
    localBirth: String?,
    localDeath: String?,
    candidateBirth: String?,
    candidateDeath: String?,
  ): Boolean {
    val localBirthDate = completeDateOf(localBirth) ?: return false
    if (completeDateOf(candidateBirth) != localBirthDate) return false
    if (!localDeath.isNullOrBlank()) {
      val localDeathDate = completeDateOf(localDeath) ?: return false
      if (completeDateOf(candidateDeath) != localDeathDate) return false
    }
    return true
  }

  private data class CompleteDate(val year: Int, val month: Int, val day: Int)

  private fun completeDateOf(value: String?): CompleteDate? {
    val raw = value?.trim()?.takeIf { it.isNotBlank() } ?: return null
    Regex("""^\+?(\d{3,4})-(\d{2})-(\d{2})(?:T.*)?$""").matchEntire(raw)?.let { match ->
      return validDate(
        match.groupValues[1].toInt(),
        match.groupValues[2].toInt(),
        match.groupValues[3].toInt(),
      )
    }
    val normalized = BibliographicMath.normalizeText(raw)
    // "21 june 1839" / "21 de junho de 1839" (normalizeText drops
    // punctuation; the Portuguese "de" particles remain as tokens).
    Regex("""^(\d{1,2}) (?:de )?([a-z]+) (?:de )?(\d{3,4})$""")
      .matchEntire(normalized)
      ?.let { match ->
        val month = MONTHS[match.groupValues[2]] ?: return null
        return validDate(
          match.groupValues[3].toInt(),
          month,
          match.groupValues[1].toInt(),
        )
      }
    // "june 21 1839"
    Regex("""^([a-z]+) (\d{1,2}) (\d{3,4})$""").matchEntire(normalized)?.let { match ->
      val month = MONTHS[match.groupValues[1]] ?: return null
      return validDate(
        match.groupValues[3].toInt(),
        month,
        match.groupValues[2].toInt(),
      )
    }
    return null
  }

  private fun validDate(year: Int, month: Int, day: Int): CompleteDate? {
    if (year <= 0 || month !in 1..12) return null
    val leap = year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)
    val daysInMonth =
      when (month) {
        2 -> if (leap) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
      }
    return if (day in 1..daysInMonth) CompleteDate(year, month, day) else null
  }

  private val MONTHS =
    mapOf(
      "january" to 1, "janeiro" to 1,
      "february" to 2, "fevereiro" to 2,
      "march" to 3, "marco" to 3,
      "april" to 4, "abril" to 4,
      "may" to 5, "maio" to 5,
      "june" to 6, "junho" to 6,
      "july" to 7, "julho" to 7,
      "august" to 8, "agosto" to 8,
      "september" to 9, "setembro" to 9,
      "october" to 10, "outubro" to 10,
      "november" to 11, "novembro" to 11,
      "december" to 12, "dezembro" to 12,
    )

  private fun yearOf(value: String?): Int? =
    value?.let { Regex("(?<!\\d)(\\d{3,4})(?!\\d)").find(it)?.groupValues?.get(1)?.toIntOrNull() }
}
