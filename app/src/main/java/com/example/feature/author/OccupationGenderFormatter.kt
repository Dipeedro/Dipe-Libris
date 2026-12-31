package com.example.feature.author

import com.example.core.model.ContributorGrammaticalGender
import com.example.core.model.ContributorRole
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
      Forms("colaborador", "colaboradora", "colaboração"),
      Forms("compilador", "compiladora", "compilação"),
      Forms("adaptador", "adaptadora", "adaptação"),
      Forms("narrador", "narradora", "narração"),
      Forms("locutor", "locutora", "locução"),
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

  /**
   * Occupations ordered by the person's role in this work. The role
   * profession always comes first (writer before film producer, translator
   * before linguist); when the source occupations do not name that role, a
   * single gendered role label is synthesized first without inventing any
   * other profession. With no work role (Author Detail, search), only core book
   * professions are promoted and the source order is otherwise preserved. Autor/escritor/coautor are
   * synonyms for display and never appear twice in the same line.
   */
  fun orderedForRole(
    occupations: List<String>,
    role: ContributorRole?,
    gender: ContributorGrammaticalGender?,
  ): List<String> {
    val clean = occupations.map { it.trim() }.filter { it.isNotEmpty() }
    val preferences = role?.let { rolePreferences[it].orEmpty() }.orEmpty()
    val roleMatch =
      preferences.firstNotNullOfOrNull { preferred ->
        clean.firstOrNull { occupationKey(it) == preferred }
      }
    val synthesized =
      if (role != null && roleMatch == null) synthesizedRoleLabel(role, clean) else null
    val rest =
      clean
        .filter { it != roleMatch }
        .withIndex()
        .sortedWith(
          compareBy<IndexedValue<String>> {
            // With a work role, the role profession was already promoted
            // above and the source order is preserved for the rest. Without
            // a role, only the core book professions are promoted ahead of
            // secondary occupations; everything else keeps source order.
            if (role == null) genericRank(occupationKey(it.value)) else 0
          }
            .thenBy { it.index }
        )
        .map { it.value }
    val orderedRaw = listOfNotNull(roleMatch ?: synthesized) + rest
    val formatted = orderedRaw.map { format(it, gender) }
    val seen = mutableSetOf<String>()
    var coreAuthorialSeen = false
    return formatted.filter { label ->
      val key = normalize(label)
      if (!seen.add(key)) return@filter false
      val first = occupationKey(label)
      if (first in coreAuthorialKeys) {
        if (coreAuthorialSeen) return@filter false
        coreAuthorialSeen = true
      }
      true
    }
  }

  private val coreAuthorialKeys =
    setOf("autor", "autora", "autoria", "coautor", "coautora", "coautoria",
      "escritor", "escritora", "escrita", "author", "coauthor", "writer")

  private val rolePreferences: Map<ContributorRole, List<String>> =
    mapOf(
      ContributorRole.AUTHOR to
        listOf("escritor", "escritora", "writer", "autor", "autora", "author",
          "coautor", "coautora", "coauthor", "romancista", "novelist",
          "novelista", "contista", "cronista", "ensaista", "poeta", "poet",
          "dramaturgo", "dramaturga", "playwright"),
      ContributorRole.CO_AUTHOR to
        listOf("coautor", "coautora", "coauthor", "escritor", "escritora",
          "writer", "autor", "autora", "author", "romancista", "novelist",
          "novelista", "contista", "cronista", "ensaista", "poeta", "poet",
          "dramaturgo", "dramaturga", "playwright"),
      ContributorRole.TRANSLATOR to listOf("tradutor", "tradutora", "translator"),
      ContributorRole.ILLUSTRATOR to
        listOf("ilustrador", "ilustradora", "illustrator", "desenhista",
          "cartunista", "quadrinista", "pintor", "pintora", "artista", "artist"),
      ContributorRole.EDITOR_ORGANIZER to
        listOf("editor", "editora", "organizador", "organizadora", "organizer",
          "compilador", "compiladora", "compiler", "curador", "curadora"),
      ContributorRole.PREFACE_BY to
        listOf("prefacio", "preface", "introducao", "introduction"),
      ContributorRole.OTHER to emptyList(),
    )

  private val genericOrder =
    listOf(
      "escritor", "escritora", "writer", "autor", "autora", "author",
      "coautor", "coautora", "coauthor", "tradutor", "tradutora", "translator",
      "ilustrador", "ilustradora", "illustrator", "editor", "editora",
      "organizador", "organizadora", "organizer", "compilador", "compiladora",
    )

  private fun genericRank(key: String): Int =
    genericOrder.indexOf(key).takeIf { it >= 0 } ?: genericOrder.size

  private fun synthesizedRoleLabel(
    role: ContributorRole,
    occupations: List<String>,
  ): String {
    val englishKeys =
      setOf("writer", "author", "coauthor", "translator", "illustrator",
        "editor", "organizer", "compiler", "photographer", "designer",
        "narrator", "screenwriter", "producer", "director", "linguist")
    val english =
      occupations.isNotEmpty() &&
        occupations.all { occupationKey(it) in englishKeys }
    return when (role) {
      ContributorRole.AUTHOR -> if (english) "writer" else "escritor"
      ContributorRole.CO_AUTHOR -> if (english) "coauthor" else "coautor"
      ContributorRole.TRANSLATOR -> if (english) "translator" else "tradutor"
      ContributorRole.ILLUSTRATOR -> if (english) "illustrator" else "ilustrador"
      ContributorRole.EDITOR_ORGANIZER ->
        when {
          occupations.any {
            occupationKey(it) in setOf("organizador", "organizadora", "organizer")
          } -> if (english) "organizer" else "organizador"
          occupations.any {
            occupationKey(it) in setOf("compilador", "compiladora", "compiler")
          } -> if (english) "compiler" else "compilador"
          else -> "editor"
        }
      ContributorRole.PREFACE_BY -> if (english) "preface" else "prefácio"
      ContributorRole.OTHER -> if (english) "contributor" else "colaborador"
    }
  }

  private fun occupationKey(occupation: String): String =
    normalize(occupation.trim().substringBefore(' ').trim(',', ';', ':'))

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
