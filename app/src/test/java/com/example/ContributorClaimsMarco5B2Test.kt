package com.example

import com.example.core.bibliographic.network.HttpContributorEnrichmentSource
import com.example.core.bibliographic.network.OpenLibraryAuthorData
import com.example.core.bibliographic.network.WikidataAuthorData
import com.example.core.model.ContributorGrammaticalGender
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Marco 5B.2: conservative Wikidata claim reading in
 * [HttpContributorEnrichmentSource.fetchWikidataAuthor]. Every property the
 * fetcher consumes (P18, P27, P31, P106, P569, P570, P648) must honor rank
 * (deprecated never, preferred over normal), and dates must honor precision
 * and calendar, with ambiguity omitting the field instead of guessing.
 * Remote answers are an OkHttp interceptor fake, as in the Marco 5A test.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ContributorClaimsMarco5B2Test {

  private val gregorian = "http://www.wikidata.org/entity/Q1985727"
  private val julian = "http://www.wikidata.org/entity/Q1985786"

  // ---- payload builders -------------------------------------------------

  private fun statement(rank: String?, valueJson: String): String {
    val rankJson = if (rank == null) "" else ""","rank":"$rank""""
    return """{"mainsnak":{"snaktype":"value","datavalue":{"value":$valueJson}}$rankJson}"""
  }

  private fun entityStatement(rank: String?, qid: String): String =
    statement(rank, """{"entity-type":"item","numeric-id":${qid.drop(1)},"id":"$qid"}""")

  private fun stringStatement(rank: String?, value: String): String =
    statement(rank, "\"$value\"")

  private fun timeStatement(
    rank: String?,
    time: String,
    precision: Int?,
    calendarModel: String? = gregorian,
  ): String {
    val precisionJson = if (precision == null) "" else ""","precision":$precision"""
    val calendarJson =
      if (calendarModel == null) "" else ""","calendarmodel":"$calendarModel""""
    return statement(rank, """{"time":"$time"$precisionJson$calendarJson}""")
  }

  private fun day(rank: String?, date: String): String =
    timeStatement(rank, "+${date}T00:00:00Z", 11)

  /**
   * Fetches Q42 with the given claims through an interceptor fake. Label
   * lookups for P27/P106 references answer from [labels]; the Commons
   * license inspection for a P18 image answers empty.
   */
  private fun fetch(
    claims: Map<String, List<String>>,
    labels: Map<String, String> = emptyMap(),
    failLabels: Boolean = false,
    failCommons: Boolean = false,
    labelsBody: String? = null,
    commonsBody: String? = null,
  ): WikidataAuthorData {
    val claimsJson =
      claims.entries.joinToString(",") { (property, statements) ->
        "\"$property\":[${statements.joinToString(",")}]"
      }
    val entityJson =
      """{"entities":{"Q42":{"labels":{"pt":{"value":"Autor Teste"}},""" +
        """"descriptions":{"pt":{"value":"escritor"}},"claims":{$claimsJson}}}}"""
    val labelsJson =
      labels.entries.joinToString(",") { (qid, label) ->
        "\"$qid\":{\"labels\":{\"pt\":{\"value\":\"$label\"}}}"
      }
    val client =
      OkHttpClient.Builder()
        .addInterceptor { chain ->
          val url = chain.request().url.toString()
          val failed =
            (failCommons && "commons.wikimedia.org" in url) ||
              (failLabels && "props=labels" in url)
          val body =
            when {
              "commons.wikimedia.org" in url -> commonsBody ?: """{"query":{"pages":{}}}"""
              "props=labels" in url -> labelsBody ?: """{"entities":{$labelsJson}}"""
              else -> entityJson
            }
          Response.Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_1_1)
            .code(if (failed) 500 else 200)
            .message("OK")
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()
        }
        .build()
    return runBlocking { HttpContributorEnrichmentSource(client = client).fetchWikidataAuthor("Q42") }
      ?: error("fetch returned null")
  }

  private fun birthOf(vararg statements: String): String? =
    fetch(mapOf("P569" to statements.toList())).birthDateText

  private fun clientReturning(body: String): OkHttpClient =
    OkHttpClient.Builder()
      .addInterceptor { chain ->
        Response.Builder()
          .request(chain.request())
          .protocol(Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(body.toResponseBody("application/json".toMediaType()))
          .build()
      }
      .build()

  private fun fetchWikidataBody(body: String): WikidataAuthorData? =
    runBlocking {
      HttpContributorEnrichmentSource(client = clientReturning(body))
        .fetchWikidataAuthor("Q42")
    }

  private fun fetchOpenLibraryBody(body: String): OpenLibraryAuthorData? =
    runBlocking {
      HttpContributorEnrichmentSource(client = clientReturning(body))
        .fetchOpenLibraryAuthor("OL123456A")
    }

  // ---- rank rules --------------------------------------------------------

  @Test
  fun declaredGenderP21HonorsRankAndConflictRules() {
    assertEquals(
      ContributorGrammaticalGender.FEMININE,
      fetch(mapOf("P21" to listOf(entityStatement("normal", "Q6581072"))))
        .grammaticalGender,
    )
    assertEquals(
      ContributorGrammaticalGender.MASCULINE,
      fetch(mapOf("P21" to listOf(entityStatement("normal", "Q6581097"))))
        .grammaticalGender,
    )
    assertEquals(
      ContributorGrammaticalGender.OTHER,
      fetch(mapOf("P21" to listOf(entityStatement("normal", "Q48270"))))
        .grammaticalGender,
    )
    assertNull(
      fetch(
          mapOf(
            "P21" to
              listOf(
                entityStatement("normal", "Q6581072"),
                entityStatement("normal", "Q6581097"),
              )
          )
        )
        .grammaticalGender
    )
    assertNull(
      fetch(mapOf("P21" to listOf(entityStatement("deprecated", "Q6581072"))))
        .grammaticalGender
    )
    assertEquals(
      ContributorGrammaticalGender.FEMININE,
      fetch(
          mapOf(
            "P21" to
              listOf(
                entityStatement("normal", "Q6581097"),
                entityStatement("preferred", "Q6581072"),
              )
          )
        )
        .grammaticalGender,
    )
  }

  @Test
  fun deprecatedStatementsNeverContribute() {
    val data =
      fetch(
        mapOf(
          "P18" to listOf(stringStatement("deprecated", "Foto Velha.jpg")),
          "P648" to listOf(stringStatement("deprecated", "OL111A")),
          "P31" to listOf(entityStatement("deprecated", "Q5")),
          "P569" to listOf(day("deprecated", "1839-06-21")),
          "P570" to listOf(day("deprecated", "1908-09-29")),
          "P27" to listOf(entityStatement("deprecated", "Q155")),
          "P106" to listOf(entityStatement("deprecated", "Q36180")),
        ),
        labels = mapOf("Q155" to "Brasil", "Q36180" to "escritor"),
      )
    assertNull(data.imageFileName)
    assertNull(data.openLibraryId)
    assertFalse(data.isHuman)
    assertNull(data.birthDateText)
    assertNull(data.deathDateText)
    assertNull(data.nationality)
    assertEquals(emptyList<String>(), data.occupations)
  }

  @Test
  fun deprecatedDoesNotShadowNormal() {
    val data =
      fetch(
        mapOf(
          "P18" to
            listOf(
              stringStatement("deprecated", "Foto Velha.jpg"),
              stringStatement("normal", "Foto Atual.jpg"),
            ),
          "P569" to listOf(day("deprecated", "1800-01-01"), day("normal", "1839-06-21")),
        ),
      )
    assertEquals("Foto Atual.jpg", data.imageFileName)
    assertEquals("1839-06-21", data.birthDateText)
  }

  @Test
  fun preferredBeatsNormalOnEveryProperty() {
    val data =
      fetch(
        mapOf(
          "P18" to
            listOf(
              stringStatement("normal", "Foto Normal.jpg"),
              stringStatement("preferred", "Foto Preferida.jpg"),
            ),
          "P648" to
            listOf(
              stringStatement("normal", "OL111A"),
              stringStatement("preferred", "OL222A"),
            ),
          "P569" to listOf(day("normal", "1839-06-21"), day("preferred", "1839-06-20")),
          "P27" to
            listOf(entityStatement("normal", "Q30"), entityStatement("preferred", "Q155")),
          "P106" to
            listOf(
              entityStatement("normal", "Q36180"),
              entityStatement("preferred", "Q482980"),
            ),
          "P31" to
            listOf(entityStatement("normal", "Q95074"), entityStatement("preferred", "Q5")),
        ),
        labels =
          mapOf(
            "Q30" to "Estados Unidos",
            "Q155" to "Brasil",
            "Q36180" to "escritor",
            "Q482980" to "autor",
          ),
      )
    assertEquals("Foto Preferida.jpg", data.imageFileName)
    assertEquals("OL222A", data.openLibraryId)
    assertEquals("1839-06-20", data.birthDateText)
    assertEquals("Brasil", data.nationality)
    assertEquals(listOf("autor"), data.occupations)
    assertTrue(data.isHuman)
  }

  @Test
  fun preferredNonHumanSupersedesNormalHuman() {
    val data =
      fetch(
        mapOf(
          "P31" to
            listOf(entityStatement("preferred", "Q95074"), entityStatement("normal", "Q5")),
        ),
      )
    assertFalse(data.isHuman)
  }

  @Test
  fun missingRankIsReadAsNormal() {
    // Real wbgetentities payloads always carry a rank; older fixtures omit
    // it and meant an ordinary statement.
    val data =
      fetch(
        mapOf(
          "P31" to listOf(entityStatement(null, "Q5")),
          "P18" to listOf(stringStatement(null, "Foto.jpg")),
          "P569" to listOf(day(null, "1839-06-21")),
        ),
      )
    assertTrue(data.isHuman)
    assertEquals("Foto.jpg", data.imageFileName)
    assertEquals("1839-06-21", data.birthDateText)
  }

  @Test
  fun preferredSomevalueBlocksNormalFallback() {
    val somevalue = """{"mainsnak":{"snaktype":"somevalue"},"rank":"preferred"}"""
    assertNull(birthOf(somevalue, day("normal", "1839-06-21")))
  }

  // ---- multiple legitimate values vs ambiguous singles -------------------

  @Test
  fun nationalityAndOccupationsKeepMultipleNormalValues() {
    val data =
      fetch(
        mapOf(
          "P27" to
            listOf(
              entityStatement("normal", "Q155"),
              entityStatement("normal", "Q30"),
              entityStatement("normal", "Q155"),
            ),
          "P106" to
            listOf(
              entityStatement("normal", "Q36180"),
              entityStatement("normal", "Q482980"),
              entityStatement("deprecated", "Q999999"),
            ),
        ),
        labels =
          mapOf(
            "Q155" to "Brasil",
            "Q30" to "Estados Unidos",
            "Q36180" to "escritor",
            "Q482980" to "autor",
            "Q999999" to "ocupacao depreciada",
          ),
      )
    assertEquals("Brasil, Estados Unidos", data.nationality)
    assertEquals(listOf("escritor", "autor"), data.occupations)
  }

  @Test
  fun ambiguousPhotoOrCrossReferenceIsOmitted() {
    val twoPhotos =
      fetch(
        mapOf(
          "P18" to
            listOf(
              stringStatement("normal", "Foto A.jpg"),
              stringStatement("normal", "Foto B.jpg"),
            ),
        ),
      )
    assertNull(twoPhotos.imageFileName)

    val twoCrossRefs =
      fetch(
        mapOf(
          "P648" to
            listOf(stringStatement("normal", "OL111A"), stringStatement("normal", "OL222A")),
        ),
      )
    assertNull(twoCrossRefs.openLibraryId)

    // Ambiguity inside the preferred tier is not rescued by a normal value.
    val preferredAmbiguous =
      fetch(
        mapOf(
          "P18" to
            listOf(
              stringStatement("preferred", "Foto A.jpg"),
              stringStatement("preferred", "Foto B.jpg"),
              stringStatement("normal", "Foto C.jpg"),
            ),
        ),
      )
    assertNull(preferredAmbiguous.imageFileName)
  }

  @Test
  fun repeatedIdenticalSingleValuesAreNotAmbiguous() {
    val data =
      fetch(
        mapOf(
          "P18" to
            listOf(
              stringStatement("normal", "Foto.jpg"),
              stringStatement("normal", "File:Foto.jpg"),
            ),
          "P648" to
            listOf(
              stringStatement("normal", "OL111A"),
              stringStatement("normal", "/authors/OL111A"),
            ),
        ),
      )
    assertEquals("Foto.jpg", data.imageFileName)
    assertEquals("OL111A", data.openLibraryId)
  }

  // ---- date precision and calendar ----------------------------------------

  @Test
  fun datePrecisionControlsRendering() {
    assertEquals("1839-06-21", birthOf(day("normal", "1839-06-21")))
    assertEquals(
      "1839-06",
      birthOf(timeStatement("normal", "+1839-06-00T00:00:00Z", 10)),
    )
    assertEquals(
      "1839",
      birthOf(timeStatement("normal", "+1839-00-00T00:00:00Z", 9)),
    )
    // Coarser than a year, finer than a day, or unstated: omitted, not rounded.
    assertNull(birthOf(timeStatement("normal", "+1839-00-00T00:00:00Z", 8)))
    assertNull(birthOf(timeStatement("normal", "+1839-06-21T00:00:00Z", 12)))
    assertNull(birthOf(timeStatement("normal", "+1839-06-21T00:00:00Z", null)))
  }

  @Test
  fun onlyGregorianDatesAreRead() {
    // Julian is omitted without conversion.
    assertNull(
      birthOf(timeStatement("normal", "+1839-06-09T00:00:00Z", 11, calendarModel = julian)),
    )
    // Real payloads always declare calendarmodel; absent is not assumed Gregorian.
    assertNull(
      birthOf(timeStatement("normal", "+1839-06-21T00:00:00Z", 11, calendarModel = null)),
    )
    // The https form of the same Gregorian URI is the same calendar.
    assertEquals(
      "1839-06-21",
      birthOf(
        timeStatement(
          "normal",
          "+1839-06-21T00:00:00Z",
          11,
          calendarModel = "https://www.wikidata.org/entity/Q1985727",
        ),
      ),
    )
    // A preferred Julian date supersedes a normal Gregorian one: omit,
    // never fall back and never convert.
    assertNull(
      birthOf(
        timeStatement("preferred", "+1839-06-09T00:00:00Z", 11, calendarModel = julian),
        day("normal", "1839-06-21"),
      ),
    )
  }

  @Test
  fun invalidDateComponentsAreOmitted() {
    assertNull(birthOf(timeStatement("normal", "+1839-13-01T00:00:00Z", 11)))
    assertNull(birthOf(timeStatement("normal", "+1839-00-01T00:00:00Z", 10)))
    assertNull(birthOf(timeStatement("normal", "+1839-04-31T00:00:00Z", 11)))
    assertNull(birthOf(timeStatement("normal", "+1839-06-00T00:00:00Z", 11)))
    // Gregorian leap rule: 1900 was not a leap year, 2000 was.
    assertNull(birthOf(day("normal", "1900-02-29")))
    assertEquals("2000-02-29", birthOf(day("normal", "2000-02-29")))
    // Year zero and earlier never render.
    assertNull(birthOf(timeStatement("normal", "+0000-01-01T00:00:00Z", 11)))
    assertNull(birthOf(timeStatement("normal", "-0044-03-15T00:00:00Z", 11)))
  }

  // ---- date conflicts ------------------------------------------------------

  @Test
  fun conflictingDatesAtSamePrecisionAreOmitted() {
    assertNull(birthOf(day("normal", "1839-06-21"), day("normal", "1839-06-20")))
    assertNull(
      birthOf(
        timeStatement("normal", "+1839-06-00T00:00:00Z", 10),
        timeStatement("normal", "+1839-07-00T00:00:00Z", 10),
      ),
    )
    assertNull(
      birthOf(
        timeStatement("normal", "+1839-00-00T00:00:00Z", 9),
        timeStatement("normal", "+1840-00-00T00:00:00Z", 9),
      ),
    )
    // Two distinct preferred days conflict even with a normal value present.
    assertNull(
      birthOf(
        day("preferred", "1839-06-21"),
        day("preferred", "1839-06-20"),
        day("normal", "1839-06-21"),
      ),
    )
  }

  @Test
  fun uniqueFinestDateCompatibleWithCoarserOnesWins() {
    assertEquals(
      "1839-06-21",
      birthOf(
        timeStatement("normal", "+1839-00-00T00:00:00Z", 9),
        timeStatement("normal", "+1839-06-00T00:00:00Z", 10),
        day("normal", "1839-06-21"),
        day("normal", "1839-06-21"),
      ),
    )
    assertEquals(
      "1839-06",
      birthOf(
        timeStatement("normal", "+1839-00-00T00:00:00Z", 9),
        timeStatement("normal", "+1839-06-00T00:00:00Z", 10),
      ),
    )
  }

  @Test
  fun finestDateContradictingCoarserOneIsOmitted() {
    // Unique day, but the year-only statement disagrees with it.
    assertNull(
      birthOf(
        day("normal", "1839-06-21"),
        timeStatement("normal", "+1840-00-00T00:00:00Z", 9),
      ),
    )
    // Unique day compatible with one month statement but not the other:
    // the two month statements already disagree, so nothing is guessed.
    assertNull(
      birthOf(
        day("normal", "1839-06-21"),
        timeStatement("normal", "+1839-06-00T00:00:00Z", 10),
        timeStatement("normal", "+1839-07-00T00:00:00Z", 10),
      ),
    )
  }
  // ---- Marco 5B.2.1 subquery failure propagation -------------------------

  @Test
  fun labelsFailureMarksPayloadIncomplete() {
    val data =
      fetch(
        mapOf(
          "P27" to listOf(entityStatement("normal", "Q155")),
          "P106" to listOf(entityStatement("normal", "Q36180")),
        ),
        labels = mapOf("Q155" to "Brasil", "Q36180" to "escritor"),
        failLabels = true,
      )
    assertTrue(data.hasIncompleteSubqueries)
    assertNull(data.nationality)
    assertEquals(emptyList<String>(), data.occupations)
    // The entity itself still answered.
    assertEquals("escritor", data.description)
  }

  @Test
  fun commonsLicenseFailureMarksPayloadIncomplete() {
    val data =
      fetch(
        mapOf("P18" to listOf(stringStatement("normal", "Foto.jpg"))),
        failCommons = true,
      )
    assertTrue(data.hasIncompleteSubqueries)
    assertEquals("Foto.jpg", data.imageFileName)
    assertNull(data.imageLicense)
  }

  @Test
  fun legitimateEmptySubqueriesAreNotIncomplete() {
    // Labels answer well-formed with no label for the reference, and the
    // Commons answer is well-formed with no metadata page: legitimate
    // absence, not technical failure.
    val data =
      fetch(
        mapOf(
          "P18" to listOf(stringStatement("normal", "Foto.jpg")),
          "P27" to listOf(entityStatement("normal", "Q155")),
        ),
        labels = emptyMap(),
      )
    assertFalse(data.hasIncompleteSubqueries)
    assertNull(data.nationality)
    assertEquals("Foto.jpg", data.imageFileName)
    assertNull(data.imageLicense)
  }

  @Test
  fun answeringSubqueriesAreNotIncomplete() {
    val data =
      fetch(
        mapOf(
          "P18" to listOf(stringStatement("normal", "Foto.jpg")),
          "P27" to listOf(entityStatement("normal", "Q155")),
          "P106" to listOf(entityStatement("normal", "Q36180")),
        ),
        labels = mapOf("Q155" to "Brasil", "Q36180" to "escritor"),
      )
    assertFalse(data.hasIncompleteSubqueries)
    assertEquals("Brasil", data.nationality)
    assertEquals(listOf("escritor"), data.occupations)
  }

  // Marco 5B.2.2: syntactically valid JSON with an unexpected structure in
  // a necessary subquery is a technical failure that must reach the
  // aggregate classification as incomplete, never an uncaught exception
  // and never a legitimate absence. Valid data from the entity itself is
  // preserved.
  @Test
  fun malformedLabelsStructureMarksPayloadIncomplete() {
    for (body in
      listOf(
        """{"entities":[]}""",
        """{"entities":{"Q155":{"labels":[]}}}""",
        """{"entities":{"Q155":{"labels":{"pt":[]}}}}""",
        """{"entities":{"Q155":{"labels":{"pt":{"value":{"nested":true}}}}}}""",
      )) {
      val data =
        fetch(
          mapOf("P27" to listOf(entityStatement("normal", "Q155"))),
          labelsBody = body,
        )
      assertTrue("body=$body", data.hasIncompleteSubqueries)
      assertNull(data.nationality)
      assertEquals("escritor", data.description)
    }
  }

  @Test
  fun malformedCommonsStructureMarksPayloadIncomplete() {
    for (body in
      listOf(
        """{"query":{"pages":[]}}""",
        """{"query":{"pages":{"1":{"imageinfo":{}}}}}""",
        """{"query":{"pages":{"1":{"imageinfo":[{"extmetadata":[]}]}}}}""",
        """{"query":{"pages":{"1":{"imageinfo":[{"extmetadata":{"LicenseShortName":{"value":{"nested":true}}}}]}}}}""",
      )) {
      val data =
        fetch(
          mapOf("P18" to listOf(stringStatement("normal", "Foto.jpg"))),
          commonsBody = body,
        )
      assertTrue("body=$body", data.hasIncompleteSubqueries)
      assertEquals("Foto.jpg", data.imageFileName)
      assertNull(data.imageLicense)
      assertEquals("escritor", data.description)
    }
  }

  // Marco 5B.2.3: malformed main Wikidata payloads are a technical
  // failure of that source (null), so the repository can classify the
  // aggregate as partial or total failure. They never throw and never
  // masquerade as a complete answer.
  @Test
  fun malformedMainWikidataPayloadReturnsNull() {
    fun entity(claims: String, labels: String = """{"pt":{"value":"Autor"}}""") =
      """{"entities":{"Q42":{"labels":$labels,"descriptions":{"pt":{"value":"escritor"}},"claims":$claims}}}"""
    for (body in
      listOf(
        entity("[]"),
        entity("""{"P18":{}}"""),
        entity("""{"P18":["Foto.jpg"]}"""),
        entity("""{"P18":[{"rank":"normal","mainsnak":[]}]}"""),
        entity(
          """{"P18":[{"rank":"normal","mainsnak":{"snaktype":"value","datavalue":"Foto.jpg"}}]}"""
        ),
        entity(
          """{"P18":[{"rank":"normal","mainsnak":{"snaktype":"value","datavalue":{"value":123}}}]}"""
        ),
        entity(
          """{"P27":[{"rank":"normal","mainsnak":{"snaktype":"value","datavalue":{"value":"Q155"}}}]}"""
        ),
        entity(
          """{"P27":[{"rank":"normal","mainsnak":{"snaktype":"value","datavalue":{"value":{"id":155}}}}]}"""
        ),
        entity(
          """{"P569":[{"rank":"normal","mainsnak":{"snaktype":"value","datavalue":{"value":"1839-06-21"}}}]}"""
        ),
        entity(
          """{"P569":[{"rank":"normal","mainsnak":{"snaktype":"value","datavalue":{"value":{"time":"+1839-06-21T00:00:00Z","precision":"11","calendarmodel":"$gregorian"}}}}]}"""
        ),
        entity("{}", labels = "[]"),
        entity("{}", labels = """{"pt":[]}"""),
        entity("{}", labels = """{"pt":{"value":123}}"""),
      )) {
      assertNull("body=$body", fetchWikidataBody(body))
    }
  }

  // Marco 5B.2.3: the same rule for the main Open Library payload,
  // covering bio, photos and remote_ids (and the other consumed fields).
  @Test
  fun malformedMainOpenLibraryPayloadReturnsNull() {
    for (body in
      listOf(
        """{"bio":[]}""",
        """{"bio":{"value":123}}""",
        """{"bio":123}""",
        """{"photos":{}}""",
        """{"photos":["5543033"]}""",
        """{"photos":[1.5]}""",
        """{"remote_ids":[]}""",
        """{"remote_ids":{"wikidata":123}}""",
        """{"alternate_names":"Autor"}""",
        """{"alternate_names":[123]}""",
        """{"birth_date":1839}""",
      )) {
      assertNull("body=$body", fetchOpenLibraryBody(body))
    }
  }

  // Absent consumed fields are legitimate absence, not malformation:
  // both sources answer, with no invented data and no incomplete flag.
  @Test
  fun legitimateMainPayloadAbsenceIsNotFailure() {
    val wikidata = fetchWikidataBody("""{"entities":{"Q42":{}}}""")
    assertEquals("Q42", wikidata?.qid)
    assertNull(wikidata?.description)
    assertFalse(wikidata?.hasIncompleteSubqueries ?: true)

    val openLibrary = fetchOpenLibraryBody("""{}""")
    assertEquals("OL123456A", openLibrary?.olid)
    assertNull(openLibrary?.biography)
    assertEquals(emptyList<Long>(), openLibrary?.photoIds)
    assertNull(openLibrary?.wikidataQid)

    val populated =
      fetchOpenLibraryBody(
        """{"name":"Autor","bio":{"type":"/type/text","value":"Bio."},""" +
          """"alternate_names":["A."],"birth_date":"21 June 1839",""" +
          """"photos":[-1,5543033],"remote_ids":{"wikidata":"Q42"}}"""
      )
    assertEquals("Bio.", populated?.biography)
    assertEquals(listOf(5543033L), populated?.photoIds)
    assertEquals("Q42", populated?.wikidataQid)
  }
}
