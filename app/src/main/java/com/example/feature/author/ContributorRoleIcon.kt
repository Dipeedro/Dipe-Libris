package com.example.feature.author

import androidx.annotation.DrawableRes
import com.example.R
import com.example.core.model.ContributorRole
import java.text.Normalizer

/**
 * Official Google Material Symbols Rounded glyphs (wght 300, opsz 24,
 * GRAD 0, FILL 0, Apache License 2.0) for secondary Book Detail
 * contributors, matching the symbol language already used in the Libris.
 * Authors and co-authors keep the photographic block; everyone else is
 * represented by one of these same-color glyphs instead of a photo,
 * painting or monogram. Every kind is shown on the contact sheet.
 */
enum class ContributorIconKind(
  val labelPt: String,
  val materialSymbolName: String,
  @DrawableRes val drawableRes: Int,
) {
  TRANSLATION("Tradução", "translate", R.drawable.ic_contributor_translation),
  ILLUSTRATION("Ilustração", "brush", R.drawable.ic_contributor_illustration),
  EDITING("Edição", "edit_note", R.drawable.ic_contributor_editing),
  PHOTOGRAPHY("Fotografia", "photo_camera", R.drawable.ic_contributor_photography),
  COVER_DESIGN("Design / capa", "design_services", R.drawable.ic_contributor_cover_design),
  NARRATION("Narração", "record_voice_over", R.drawable.ic_contributor_narration),
  RESEARCH("Pesquisa", "manage_search", R.drawable.ic_contributor_research),
  REVISION("Revisão", "spellcheck", R.drawable.ic_contributor_revision),
  PREFACE("Prefácio / introdução", "format_quote", R.drawable.ic_contributor_preface),
  ORGANIZATION("Organização / compilação", "library_books", R.drawable.ic_contributor_organization),
  ADAPTATION("Adaptação", "compare_arrows", R.drawable.ic_contributor_adaptation),
  SCREENPLAY("Roteiro", "theaters", R.drawable.ic_contributor_screenplay),
  COMICS("Quadrinhos / arte", "comic_bubble", R.drawable.ic_contributor_comics),
  MUSIC("Música", "music_note", R.drawable.ic_contributor_music),
  COLLABORATOR("Colaborador", "person", R.drawable.ic_contributor_collaborator),
}

/**
 * Icon for a secondary contributor: the persisted work role decides first;
 * only the generic OTHER role (and editor/organizer, which covers two
 * crafts) consults the declared occupations. Nothing is inferred from the
 * person's name.
 */
fun contributorIconKind(
  role: ContributorRole?,
  occupations: List<String>,
): ContributorIconKind {
  val keys = occupations.map { occupationIconKey(it) }
  fun has(vararg wanted: String): Boolean = keys.any { it in wanted }
  return when (role) {
    ContributorRole.TRANSLATOR -> ContributorIconKind.TRANSLATION
    ContributorRole.ILLUSTRATOR -> ContributorIconKind.ILLUSTRATION
    ContributorRole.PREFACE_BY -> ContributorIconKind.PREFACE
    ContributorRole.EDITOR_ORGANIZER ->
      if (
        has(
          "organizador", "organizadora", "organizer", "compilador",
          "compiladora", "compiler", "curador", "curadora",
        )
      ) {
        ContributorIconKind.ORGANIZATION
      } else {
        ContributorIconKind.EDITING
      }
    ContributorRole.AUTHOR, ContributorRole.CO_AUTHOR, ContributorRole.OTHER, null ->
      when {
        has("tradutor", "tradutora", "translator") -> ContributorIconKind.TRANSLATION
        has("ilustrador", "ilustradora", "illustrator") ->
          ContributorIconKind.ILLUSTRATION
        has("fotografo", "fotografa", "photographer") ->
          ContributorIconKind.PHOTOGRAPHY
        has("designer", "capista") -> ContributorIconKind.COVER_DESIGN
        has("narrador", "narradora", "locutor", "locutora", "narrator") ->
          ContributorIconKind.NARRATION
        has("pesquisador", "pesquisadora", "researcher") ->
          ContributorIconKind.RESEARCH
        has("revisor", "revisora", "proofreader") -> ContributorIconKind.REVISION
        has("prefacio", "preface") -> ContributorIconKind.PREFACE
        has(
          "organizador", "organizadora", "organizer", "compilador",
          "compiladora", "compiler",
        ) -> ContributorIconKind.ORGANIZATION
        has("editor", "editora") -> ContributorIconKind.EDITING
        has("adaptador", "adaptadora", "adapter") -> ContributorIconKind.ADAPTATION
        has("roteirista", "screenwriter") -> ContributorIconKind.SCREENPLAY
        has("quadrinista", "cartunista", "desenhista", "cartoonist") ->
          ContributorIconKind.COMICS
        has(
          "musico", "musica", "compositor", "compositora", "cantor", "cantora",
          "musician", "composer", "singer",
        ) -> ContributorIconKind.MUSIC
        else -> ContributorIconKind.COLLABORATOR
      }
  }
}

private fun occupationIconKey(occupation: String): String =
  Normalizer.normalize(
      occupation.trim().lowercase().substringBefore(' ').trim(',', ';', ':'),
      Normalizer.Form.NFD,
    )
    .replace(Regex("\\p{Mn}+"), "")
