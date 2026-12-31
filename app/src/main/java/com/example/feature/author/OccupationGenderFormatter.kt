package com.example.feature.author

import com.example.core.model.ContributorGrammaticalGender
import java.text.Normalizer

/**
 * Renders a persisted occupation label in the contributor's declared
 * grammatical gender. The raw source label is never rewritten in Room.
 * Unknown/non-binary/other gender uses a neutral activity noun when one is
 * mapped; an unmapped label is returned exactly as received rather than
 * inventing a form. English labels are not in the Portuguese dictionary and
 * therefore pass through unchanged.
 */
object OccupationGenderFormatter {

  private data class Forms(
    val masculine: String,
    val feminine: String,
    val neutral: String,
  )

  private val forms =
    listOf(
      Forms("autor", "autora", "autoria"),
      Forms("escritor", "escritora", "escrita"),
      Forms("diretor", "diretora", "direção"),
      Forms("produtor", "produtora", "produção"),
      Forms("tradutor", "tradutora", "tradução"),
      Forms("ilustrador", "ilustradora", "ilustração"),
      Forms("editor", "editora", "edição"),
      Forms("professor", "professora", "docência"),
      Forms("historiador", "historiadora", "história"),
      Forms("filósofo", "filósofa", "filosofia"),
      Forms("dramaturgo", "dramaturga", "dramaturgia"),
      Forms("poeta", "poeta", "poesia"),
      Forms("biógrafo", "biógrafa", "biografia"),
      Forms("crítico", "crítica", "crítica"),
      Forms("pintor", "pintora", "pintura"),
      Forms("escultor", "escultora", "escultura"),
      Forms("fotógrafo", "fotógrafa", "fotografia"),
      Forms("ator", "atriz", "atuação"),
      Forms("cantor", "cantora", "canto"),
      Forms("compositor", "compositora", "composição"),
      Forms("músico", "música", "música"),
      Forms("arquiteto", "arquiteta", "arquitetura"),
      Forms("pesquisador", "pesquisadora", "pesquisa"),
      Forms("antropólogo", "antropóloga", "antropologia"),
      Forms("sociólogo", "socióloga", "sociologia"),
      Forms("psicólogo", "psicóloga", "psicologia"),
      Forms("teólogo", "teóloga", "teologia"),
      Forms("filólogo", "filóloga", "filologia"),
      Forms("lexicógrafo", "lexicógrafa", "lexicografia"),
      Forms("bibliotecário", "bibliotecária", "biblioteconomia"),
      Forms("curador", "curadora", "curadoria"),
      Forms("animador", "animadora", "animação"),
      Forms("programador", "programadora", "programação"),
      Forms("engenheiro", "engenheira", "engenharia"),
      Forms("médico", "médica", "medicina"),
      Forms("advogado", "advogada", "advocacia"),
      Forms("juiz", "juíza", "magistratura"),
      Forms("político", "política", "política"),
      Forms("educador", "educadora", "educação"),
      Forms("pedagogo", "pedagoga", "pedagogia"),
      Forms("revisor", "revisora", "revisão"),
      Forms("organizador", "organizadora", "organização"),
      Forms("coautor", "coautora", "coautoria"),
      Forms("roteirista", "roteirista", "roteirista"),
      Forms("linguista", "linguista", "linguista"),
      Forms("jornalista", "jornalista", "jornalista"),
      Forms("romancista", "romancista", "romancista"),
      Forms("ensaísta", "ensaísta", "ensaísta"),
      Forms("cronista", "cronista", "cronista"),
      Forms("contista", "contista", "contista"),
      Forms("novelista", "novelista", "novelista"),
      Forms("artista", "artista", "artista"),
      Forms("cineasta", "cineasta", "cineasta"),
      Forms("cientista", "cientista", "cientista"),
      Forms("arquivista", "arquivista", "arquivista"),
      Forms("designer", "designer", "designer"),
      Forms("desenhista", "desenhista", "desenhista"),
      Forms("cartunista", "cartunista", "cartunista"),
      Forms("quadrinista", "quadrinista", "quadrinista"),
      Forms("ativista", "ativista", "ativista"),
    )

  private val byAnyForm: Map<String, Forms> =
    buildMap {
      forms.forEach { form ->
        put(normalize(form.masculine), form)
        put(normalize(form.feminine), form)
        // Neutral activity nouns are outputs, not occupation inputs; do not
        // let a source label such as "história" be treated as a person.
      }
    }

  fun format(
    occupation: String,
    gender: ContributorGrammaticalGender?,
  ): String {
    val clean = occupation.trim()
    if (clean.isEmpty()) return clean
    val firstWord = clean.substringBefore(' ')
    val suffix = clean.removePrefix(firstWord)
    val form = byAnyForm[normalize(firstWord)] ?: return clean
    val rendered =
      when (gender) {
        ContributorGrammaticalGender.FEMININE -> form.feminine
        ContributorGrammaticalGender.MASCULINE -> form.masculine
        ContributorGrammaticalGender.OTHER, null -> form.neutral
      }
    return preserveInitialCapital(firstWord, rendered) + suffix
  }

  fun formatAll(
    occupations: List<String>,
    gender: ContributorGrammaticalGender?,
  ): List<String> = occupations.map { format(it, gender) }

  private fun preserveInitialCapital(original: String, rendered: String): String =
    if (original.firstOrNull()?.isUpperCase() == true) {
      rendered.replaceFirstChar { it.uppercaseChar() }
    } else {
      rendered
    }

  private fun normalize(value: String): String =
    Normalizer.normalize(value.trim().lowercase(), Normalizer.Form.NFD)
      .replace(Regex("\\p{Mn}+"), "")
}
