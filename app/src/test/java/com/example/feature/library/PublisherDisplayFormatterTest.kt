package com.example.feature.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PublisherDisplayFormatterTest {

  @Test
  fun removesPortugueseAndEnglishGenericWordsInAnyPosition() {
    val cases =
      mapOf(
        "Editora Caju" to "Caju",
        "Caju Editora" to "Caju",
        "Editoras Caju" to "Caju",
        "Caju Editorial" to "Caju",
        "Editorial Caju" to "Caju",
        "Edições Caju" to "Caju",
        "Publicações Caju" to "Caju",
        "Caju Publishing" to "Caju",
        "Caju Publishers" to "Caju",
        "Publisher Caju" to "Caju",
        "Caju Publications" to "Caju",
        "Grupo Editorial Record" to "Record",
        "Record Grupo Editorial" to "Record",
        "Editora Companhia das Letras" to "Companhia das Letras",
      )
    cases.forEach { (raw, expected) -> assertEquals(raw, expected, publisherDisplayName(raw)) }
  }

  @Test
  fun ignoresCaseDiacriticsAndOrphanPunctuationOrConnectors() {
    val cases =
      mapOf(
        "EDITORA CAJU" to "CAJU",
        "Edítora Caju" to "Caju",
        "Editora: Caju" to "Caju",
        "Caju - Editora" to "Caju",
        "Caju, Editora" to "Caju",
        "Caju (Editora)" to "Caju",
        "Editora de Caju" to "Caju",
        "Caju & Editora" to "Caju",
        "Editora & Caju" to "Caju",
        "Verlag C.H.Beck" to "C.H.Beck",
      )
    cases.forEach { (raw, expected) -> assertEquals(raw, expected, publisherDisplayName(raw)) }
  }

  @Test
  fun removesGenericPublisherWordsAcrossLanguagesAndScripts() {
    val cases =
      mapOf(
        "Editorial Planeta" to "Planeta",
        "Éditions Gallimard" to "Gallimard",
        "Maison d'édition Gallimard" to "Gallimard",
        "Casa Editrice Einaudi" to "Einaudi",
        "Suhrkamp Verlag" to "Suhrkamp",
        "De Bezige Bij Uitgeverij" to "De Bezige Bij",
        "Издательство АСТ" to "АСТ",
        "Видавництво Старого Лева" to "Старого Лева",
        "Wydawnictwo Literackie" to "Literackie",
        "Nakladatelství Odeon" to "Odeon",
        "人民出版社" to "人民",
        "岩波出版社" to "岩波",
        "민음출판사" to "민음",
        "دار نشر الشروق" to "الشروق",
        "הוצאה לאור כנרת" to "כנרת",
        "Εκδόσεις Πατάκη" to "Πατάκη",
        "Can Yayınları" to "Can",
        "Norstedts Förlag" to "Norstedts",
        "Aschehoug Forlag" to "Aschehoug",
        "Tammi Kustannus" to "Tammi",
        "Magvető Kiadó" to "Magvető",
        "Editura Humanitas" to "Humanitas",
        "Издателство Хермес" to "Хермес",
        "Naklada Ljevak" to "Ljevak",
        "राजकमल प्रकाशन" to "राजकमल",
        "Nhà xuất bản Trẻ" to "Trẻ",
        "สำนักพิมพ์มติชน" to "มติชน",
      )
    cases.forEach { (raw, expected) -> assertEquals(raw, expected, publisherDisplayName(raw)) }
  }

  @Test
  fun preservesLegitimateNamesAndWholeWordBoundaries() {
    val cases =
      listOf(
        "Companhia das Letras",
        "Penguin Books",
        "Oxford University Press",
        "Simon & Schuster",
        "Editorialista Caju",
        "Caju Publishington",
        "Verlagshaus Caju",
      )
    cases.forEach { raw -> assertEquals(raw, raw, publisherDisplayName(raw)) }
  }

  @Test
  fun emptyResultKeepsOriginalAndBlankBecomesNull() {
    assertEquals("Editora", publisherDisplayName("Editora"))
    assertEquals("Publishing", publisherDisplayName("Publishing"))
    assertEquals("出版社", publisherDisplayName("出版社"))
    assertNull(publisherDisplayName(null))
    assertNull(publisherDisplayName("   "))
  }
}
