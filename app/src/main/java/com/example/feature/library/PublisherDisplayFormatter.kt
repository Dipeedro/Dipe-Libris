package com.example.feature.library

import java.text.Normalizer
import java.util.Locale

/**
 * Presentation-only cleanup for publisher names.
 *
 * The stored/API value is never changed. Generic words meaning publisher,
 * publishing house, editions or publications are removed only when they are
 * whole tokens (or a known multi-word phrase), across the scripts and
 * languages in the dictionaries below. If removing them would leave nothing,
 * the original value is kept.
 */
internal object PublisherDisplayFormatter {

  fun format(raw: String?): String? {
    val original = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val tokens = tokenize(original)
    if (tokens.isEmpty()) return original

    markKnownPhrases(tokens)
    markGenericTokens(tokens)
    markAttachedGenericTerms(tokens)
    markOrphanConnectors(tokens)

    val kept = tokens.filterNot { it.removed }
    if (kept.isEmpty()) return original
    if (kept.size == tokens.size && kept.all { it.displayText == it.text }) return original

    val joined = buildString {
      kept.forEachIndexed { index, token ->
        if (index > 0) {
          append(separatorBetween(original, tokens, kept[index - 1], token))
        }
        append(token.displayText)
      }
    }
    val cleaned = cleanPunctuation(joined)
    return cleaned.takeIf { candidate -> candidate.any { it.isLetterOrDigit() } } ?: original
  }

  private data class Token(
    val text: String,
    val start: Int,
    val end: Int,
    val normalized: String,
    var displayText: String = text,
    var removed: Boolean = false,
  )

  private val tokenRegex = Regex("[\\p{L}\\p{M}\\p{N}\\u200C\\u200D]+")

  private fun tokenize(value: String): List<Token> =
    tokenRegex.findAll(value).map { match ->
      Token(
        text = match.value,
        start = match.range.first,
        end = match.range.last + 1,
        normalized = normalize(match.value),
      )
    }.toList()

  private fun markKnownPhrases(tokens: List<Token>) {
    var index = 0
    while (index < tokens.size) {
      val phrase =
        genericPhrases.firstOrNull { candidate ->
          index + candidate.size <= tokens.size &&
            candidate.indices.all { offset ->
              tokens[index + offset].normalized == candidate[offset]
            }
        }
      if (phrase == null) {
        index++
      } else {
        repeat(phrase.size) { offset -> tokens[index + offset].removed = true }
        index += phrase.size
      }
    }
  }

  private fun markGenericTokens(tokens: List<Token>) {
    tokens.forEach { token ->
      if (token.normalized in genericTerms) token.removed = true
    }
  }

  /**
   * Scripts that commonly attach the generic word to the proper name without
   * a space. Only the generic substring is removed, and only when a proper
   * remainder survives.
   */
  private fun markAttachedGenericTerms(tokens: List<Token>) {
    tokens.forEach { token ->
      if (token.removed) return@forEach
      var remainder = token.text
      attachedGenericTerms.forEach { term ->
        if (term in remainder) {
          val candidate = remainder.replace(term, "")
          if (candidate.any { it.isLetterOrDigit() }) remainder = candidate
        }
      }
      if (remainder != token.text) {
        token.displayText = cleanPunctuation(remainder)
        if (token.displayText.isBlank()) token.removed = true
      }
    }
  }

  private fun markOrphanConnectors(tokens: List<Token>) {
    var changed = true
    while (changed) {
      changed = false
      tokens.forEachIndexed { index, token ->
        if (token.removed || token.normalized !in connectors) return@forEachIndexed
        val previousRemoved = tokens.getOrNull(index - 1)?.removed == true
        val nextRemoved = tokens.getOrNull(index + 1)?.removed == true
        val atEdge = index == 0 || index == tokens.lastIndex
        if ((previousRemoved || nextRemoved) && (atEdge || previousRemoved || nextRemoved)) {
          // A connector is orphaned only when the generic term it linked is
          // gone. Proper-name connectors elsewhere (Companhia das Letras)
          // have no removed neighbour and are preserved.
          if (tokens.any { it.removed }) {
            token.removed = true
            changed = true
          }
        }
      }
    }
  }

  private fun separatorBetween(
    original: String,
    tokens: List<Token>,
    previousKept: Token,
    nextKept: Token,
  ): String {
    val previousIndex = tokens.indexOf(previousKept)
    val nextIndex = tokens.indexOf(nextKept)
    if (nextIndex == previousIndex + 1) {
      val separator = original.substring(previousKept.end, nextKept.start)
      return when {
        separator.isBlank() -> " "
        separator.trim() in setOf("'", "’", "-") && !separator.contains(' ') -> separator
        else -> cleanSeparator(separator)
      }
    }

    val gap = original.substring(previousKept.end, nextKept.start)
    return when {
      gap.contains(',') || gap.contains(';') -> ", "
      gap.contains('—') -> " — "
      gap.contains('–') -> " – "
      gap.contains('-') -> " - "
      gap.contains('/') -> " / "
      gap.contains('&') -> " & "
      gap.contains('+') -> " + "
      gap.contains('|') -> " | "
      else -> " "
    }
  }

  private fun cleanSeparator(separator: String): String {
    val trimmed = separator.trim()
    return when {
      trimmed.isEmpty() -> " "
      trimmed.all { it == ' ' } -> " "
      trimmed in setOf(",", ";", ":", ".") -> "$trimmed "
      trimmed in setOf("-", "–", "—", "/", "&", "+", "|") -> " $trimmed "
      trimmed.startsWith("(") || trimmed.startsWith("[") || trimmed.startsWith("{") -> " $trimmed"
      trimmed.endsWith(")") || trimmed.endsWith("]") || trimmed.endsWith("}") -> "$trimmed "
      else -> " "
    }
  }

  private fun cleanPunctuation(value: String): String =
    value
      .replace(Regex("\\s+"), " ")
      .replace(Regex("\\s+([,.;:!?%)\\]}])"), "$1")
      .replace(Regex("(\\b\\p{Lu}\\.)\\s+(?=\\p{Lu})"), "$1")
      .replace(Regex("([(\\[{])\\s+"), "$1")
      .replace(Regex("([,;:])\\s*([,;:])"), "$1")
      .replace(Regex("\\(\\s*\\)|\\[\\s*\\]|\\{\\s*\\}"), "")
      .trim()
      .trim(',', ';', ':', '|', '/', '&', '+', '-', '–', '—', '(', ')', '[', ']', '{', '}')
      .replace(Regex("\\s+"), " ")
      .trim()

  private fun normalize(value: String): String {
    val compatibility = Normalizer.normalize(value, Normalizer.Form.NFKC)
    val lowered =
      compatibility
        .lowercase(Locale.ROOT)
        .replace("ß", "ss")
        .replace("æ", "ae")
        .replace("œ", "oe")
        .replace("ø", "o")
        .replace("đ", "d")
        .replace("ð", "d")
        .replace("þ", "th")
        .replace("ł", "l")
        .replace("ı", "i")
        .replace("ŋ", "n")
        .replace("ħ", "h")
        .replace("ς", "σ")
        .replace("إ", "ا")
        .replace("أ", "ا")
        .replace("آ", "ا")
        .replace("ة", "ه")
        .replace("ى", "ي")
        .replace("ؤ", "و")
        .replace("ئ", "ي")
        .replace("ی", "ي")
        .replace("ک", "ك")
        .replace("ך", "כ")
        .replace("ם", "מ")
        .replace("ן", "נ")
        .replace("ף", "פ")
        .replace("ץ", "צ")
        .replace("\u0640", "")
        .replace("\u200C", "")
        .replace("\u200D", "")
    val decomposed = Normalizer.normalize(lowered, Normalizer.Form.NFD)
    val result = StringBuilder()
    var lastBaseScript: Character.UnicodeScript? = null
    decomposed.forEach { char ->
      val type = Character.getType(char)
      val isMark =
        type == Character.NON_SPACING_MARK.toInt() ||
          type == Character.ENCLOSING_MARK.toInt()
      if (isMark) {
        // Strip accents only where they are optional decoration. Indic and
        // other abugida marks carry the word itself and must survive.
        if (lastBaseScript !in accentStrippingScripts) result.append(char)
      } else {
        result.append(char)
        if (char.isLetter()) {
          lastBaseScript = Character.UnicodeScript.of(char.code)
        }
      }
    }
    return Normalizer.normalize(result.toString(), Normalizer.Form.NFC)
  }

  private val accentStrippingScripts =
    setOf(
      Character.UnicodeScript.LATIN,
      Character.UnicodeScript.GREEK,
      Character.UnicodeScript.CYRILLIC,
      Character.UnicodeScript.HEBREW,
      Character.UnicodeScript.ARABIC,
      Character.UnicodeScript.ARMENIAN,
    )

  private val connectors: Set<String> =
    setOf(
      "a", "à", "ao", "aos", "as", "o", "os", "um", "uma", "e", "de", "da", "do", "das",
      "dos", "del", "della", "delle", "di", "du", "des", "la", "le", "les", "el", "los",
      "las", "y", "i", "et", "and", "the", "of", "for", "und", "von", "van", "der", "den",
      "het", "en", "og", "och", "ja", "com", "con", "avec", "mit", "met", "para", "por",
      "d", "l", "ve", "va", "wa", "و", "και", "и", "і", "та", "a", "u",
    ).map(::normalize).toSet()

  private val genericPhrases: List<List<String>> =
    listOf(
        // Portuguese / Spanish / Catalan / Galician
        "grupo editorial", "casa editora", "casa editorial", "casa de edição",
        "casa de edições", "casa de ediciones", "grupo de edição",
        // English
        "publishing house", "publishing company", "publishing group", "publishing co",
        "publisher group", "book publisher", "book publishers", "book publishing",
        // French
        "maison d'édition", "maison d'éditions", "maison edition", "maison editions",
        // Italian
        "casa editrice", "gruppo editoriale",
        // German / Dutch
        "verlags gruppe", "uitgevers groep",
        // Russian / Ukrainian / Serbian / Croatian
        "издательский дом", "издательская группа", "видавничий дім",
        "издавачка кућа", "izdavačka kuća", "nakladnička kuća",
        // Arabic / Hebrew / Persian
        "دار نشر", "دار النشر", "הוצאה לאור", "הוצאת ספרים",
        // Turkish / Vietnamese / Mongolian
        "yayın evi", "nhà xuất bản", "xuất bản", "хэвлэлийн газар",
        // Hindi
        "प्रकाशन गृह",
        // Albanian / Greek
        "shtëpia botuese", "εκδοτικός οίκος",
      )
      .map { phrase -> tokenize(phrase).map { it.normalized } }
      .sortedByDescending { it.size }

  private val genericTerms: Set<String> =
    listOf(
        // Portuguese
        "editora", "editoras", "editorial", "editoriais", "edição", "edições", "editor",
        "editores", "publicação", "publicações",
        // Spanish, Catalan, Galician
        "ediciones", "edición", "editorial", "editoriales", "publicaciones", "publicación",
        "edicions", "edició", "edicións", "publicacións",
        // French
        "éditions", "édition", "éditeur", "éditeurs", "éditrice", "éditrices",
        "publications", "publication",
        // Italian
        "editore", "editori", "editrice", "edizioni", "edizione", "pubblicazioni",
        "pubblicazione",
        // English and common romanizations
        "publisher", "publishers", "publishing", "publications", "publication",
        "izdatelstvo", "vydavnytstvo", "shuppansha", "chubanshe", "chulpansa",
        "nakladatelstvi", "yayinevi", "ekdoseis",
        // German
        "verlag", "verlage", "verlagsgruppe", "verlagsgesellschaft", "herausgeber",
        // Dutch
        "uitgeverij", "uitgeverijen", "uitgever", "uitgevers",
        // Russian, Ukrainian, Belarusian, Bulgarian
        "издательство", "издательства", "издатель", "издатели",
        "видавництво", "видавництва", "видавець", "видавці",
        "выдавецтва", "выдавец", "издателство", "издателства", "издател",
        // Polish, Czech, Slovak, Slovenian, Serbian, Croatian, Macedonian
        "wydawnictwo", "wydawnictwa", "wydawca", "wydawcy",
        "nakladatelství", "nakladatel", "nakladatelé",
        "vydavateľstvo", "vydavateľ", "založba", "založnik",
        "издавач", "издавачи", "izdavač", "izdavači", "naklada", "nakladnik",
        // Romanian, Hungarian, Albanian, Baltic languages
        "editură", "editura", "edituri", "kiadó", "könyvkiadó", "botime", "botues",
        "leidykla", "leidėjas", "izdevniecība", "izdevējs", "kirjastus", "kirjastaja",
        // Greek, Turkish
        "εκδόσεις", "εκδότης", "εκδότες", "yayınevi", "yayınevleri", "yayınları",
        "yayıncılık", "yayıncı",
        // Swedish, Norwegian, Danish, Icelandic, Finnish
        "förlag", "förlagsgrupp", "forlag", "forlagsgruppe", "útgáfa", "bókaútgáfa",
        "kustannus", "kustantamo", "kustannusyhtiö", "kustantaja",
        // Japanese, Chinese, Korean
        "出版社", "出版", "出版集团", "출판사", "출판", "출판그룹",
        // Arabic, Hebrew, Persian, Urdu
        "نشر", "منشورات", "הוצאה", "انتشارات", "ناشر", "اشاعت",
        // Hindi, Marathi, Nepali, Bengali, Tamil, Telugu, Malayalam, Kannada,
        // Gujarati, Punjabi, Sinhala
        "प्रकाशन", "प्रकाशक", "প্রকাশনী", "প্রকাশক", "பதிப்பகம்", "வெளியீடு",
        "ప్రచురణలు", "ప్రచురణకర్త", "പ്രസിദ്ധീകരണം", "ಪ್ರಕಾಶನ", "પ્રકાશન",
        "ਪ੍ਰਕਾਸ਼ਨ", "ප්‍රකාශන",
        // Thai, Vietnamese, Indonesian, Malay, Filipino
        "สำนักพิมพ์", "การพิมพ์", "penerbit", "penerbitan",
        "tagapaglathala", "palimbagan",
        // Georgian, Armenian, Azerbaijani, Kazakh, Uzbek, Mongolian
        "გამომცემლობა", "հրատարակչություն", "հրատարակիչ",
        "nəşriyyat", "nəşriyyatı", "баспа", "баспасы", "nashriyot", "nashriyoti",
        "хэвлэл",
        // Khmer, Lao, Burmese
        "រោងពុម្ព", "ສຳນັກພິມ", "စာအုပ်တိုက်",
      )
      .flatMap { term -> tokenize(term).map { it.normalized } }
      .toSet()

  private val attachedGenericTerms: List<String> =
    listOf("出版社", "出版集团", "出版", "출판사", "출판그룹", "출판", "สำนักพิมพ์")
      .sortedByDescending { it.length }
}

internal fun publisherDisplayName(raw: String?): String? = PublisherDisplayFormatter.format(raw)
