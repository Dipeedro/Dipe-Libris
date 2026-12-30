package com.example.feature.library

import com.example.core.bibliographic.domain.ParsedSearchIntent
import com.example.core.bibliographic.domain.QueryIntentParser
import com.example.core.bibliographic.domain.QueryIntentType
import com.example.core.data.local.db.ContributorEntity
import com.example.core.model.BibliographicMath
import com.example.feature.author.AuthorPresentation
import com.example.feature.author.toAuthorPresentation

/**
 * High-confidence author promotion for search (Marco 4B).
 *
 * The existing pipeline offers exactly two demonstrable person-intent
 * signals: an explicit `autor:`/`author:` prefix, and the structured
 * author probe for short 2–3 word queries without title signals
 * ([ParsedSearchIntent.canProbeStructuredAuthor]). Promotion additionally
 * requires all of:
 * - exactly one local contributor whose normalized name is exactly the
 *   normalized author query (homonyms are ambiguous and never promoted);
 * - that contributor has a confirmed external identity
 *   (CONFIRMED_EXTERNAL), so the profile is a validated identity, not a
 *   textual coincidence;
 * - no known work title is exactly the query, which would make the intent
 *   ambiguous between person and title.
 *
 * Anything else keeps the normal book results and ordering untouched. No
 * external query is made and no identity is created from text.
 */
fun promotedAuthorForSearch(
  rawQuery: String,
  exactNameCandidates: List<ContributorEntity>,
  knownTitles: List<String>,
): AuthorPresentation? {
  val intent = QueryIntentParser.parse(rawQuery)
  val authorQuery = authorQueryPartForPromotion(intent) ?: return null
  val normalizedAuthorQuery = BibliographicMath.normalizeText(authorQuery)
  if (normalizedAuthorQuery.isBlank()) return null

  val exact =
    exactNameCandidates.filter { it.normalizedName == normalizedAuthorQuery }
  val single = exact.singleOrNull() ?: return null
  if (
    single.identityResolutionState != ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL
  ) {
    return null
  }
  val titleCollision =
    knownTitles.any { BibliographicMath.normalizeText(it) == normalizedAuthorQuery }
  if (titleCollision) return null
  return single.toAuthorPresentation()
}

/** The author query part only when the pipeline signal is strong enough. */
fun authorQueryPartForPromotion(intent: ParsedSearchIntent): String? =
  when {
    intent.intentType == QueryIntentType.EXPLICIT_AUTHOR -> intent.authorQueryPart
    intent.canProbeStructuredAuthor -> intent.authorQueryPart
    else -> null
  }
