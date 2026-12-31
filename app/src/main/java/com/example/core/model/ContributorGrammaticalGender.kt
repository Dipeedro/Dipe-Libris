package com.example.core.model

/**
 * Grammatical gender used only to render Portuguese occupation labels.
 * It comes from a declared Wikidata P21 value on the confirmed entity,
 * never from a name, photograph or biography. [OTHER] covers declared
 * non-binary and other gender values; absence is represented by null in
 * persistence/presentation, not by guessing a category.
 */
enum class ContributorGrammaticalGender {
  FEMININE,
  MASCULINE,
  OTHER;

  companion object {
    fun fromPersisted(value: String?): ContributorGrammaticalGender? =
      entries.firstOrNull { it.name == value?.trim()?.uppercase() }
  }
}
