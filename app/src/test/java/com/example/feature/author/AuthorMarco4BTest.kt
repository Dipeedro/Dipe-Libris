package com.example.feature.author

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.core.data.local.db.ContributorEntity
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.WindowWidthClass
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import com.example.core.model.ContributorGrammaticalGender
import com.example.core.model.ContributorRole
import com.example.core.model.ContributorWorkSummary
import com.example.core.model.WorkContributor
import com.example.feature.library.BookDetailAuthorBlockSection
import com.example.feature.library.promotedAuthorForSearch
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h915dp-port-xxhdpi")
class AuthorMarco4BTest {

  @get:Rule val composeTestRule = createComposeRule()

  private fun ptContext(): Context {
    val base = ApplicationProvider.getApplicationContext<Context>()
    return LocaleManager.createLocalizedContext(base, AppLanguage.PORTUGUESE_BR)
  }

  private fun entity(
    id: Long = 7L,
    name: String = "Machado de Assis",
    state: String = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
    customized: Boolean = false,
    photoLocalPath: String? = null,
  ) =
    ContributorEntity(
      id = id,
      name = name,
      normalizedName = "machado de assis",
      externalIdsJson = """{"openlibrary_author":"OL1A"}""",
      biography = "Escritor brasileiro, fundador da Academia Brasileira de Letras.",
      biographySource = "openlibrary",
      birthDateText = "21 de junho de 1839",
      deathDateText = "29 de setembro de 1908",
      nationality = "brasileiro",
      occupationsJson = """["escritor","jornalista","poeta"]""",
      occupationSource = "wikidata",
      grammaticalGender = "MASCULINE",
      grammaticalGenderSource = "wikidata:P21:Q6581097",
      photoReference = "openlibrary:123",
      photoSource = "openlibrary;license=not-provided-by-api;attribution=Open Library",
      photoLocalPath = photoLocalPath,
      identityResolutionState = state,
      isEditorialDataCustomized = customized,
    )

  @Test
  fun confirmedShowsEnrichmentUnresolvedAndConflictSuppressIt() {
    val confirmed = entity().toAuthorPresentation()
    assertTrue(confirmed.biography!!.contains("Escritor brasileiro"))
    assertEquals("escritor · jornalista", confirmed.occupationLine)
    assertEquals(
      "21 de junho de 1839 – 29 de setembro de 1908",
      confirmed.datesLine,
    )
    assertTrue(confirmed.photoRemoteUrl!!.contains("covers.openlibrary.org"))
    assertEquals("Open Library", confirmed.photoAttribution)

    val unresolved =
      entity(state = ContributorEntity.IDENTITY_UNRESOLVED).toAuthorPresentation()
    assertNull(unresolved.biography)
    assertTrue(unresolved.occupations.isEmpty())
    assertNull(unresolved.photoRemoteUrl)
    assertNull(unresolved.photoLocalPath)

    val localFile = File.createTempFile("author", ".jpg")
    try {
      val conflict =
        entity(
            state = ContributorEntity.IDENTITY_CONFLICT,
            photoLocalPath = localFile.absolutePath,
          )
          .toAuthorPresentation()
      assertNull(conflict.biography)
      assertTrue(conflict.occupations.isEmpty())
      assertNull(conflict.photoLocalPath)
      assertNull(conflict.photoModel)
    } finally {
      localFile.delete()
    }

    // Customized local data remains visible while unresolved.
    val customized =
      entity(state = ContributorEntity.IDENTITY_UNRESOLVED, customized = true)
        .toAuthorPresentation()
    assertTrue(customized.biography != null)
  }

  @Test
  fun primaryAuthorsDedupeAndHeroOnlyWhenUnambiguous() {
    val machado =
      WorkContributor(
        contributorId = 7L,
        name = "Machado de Assis",
        role = ContributorRole.AUTHOR,
        identityResolutionState = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
        biography = "Escritor brasileiro.",
      )
    val contributors =
      listOf(
        machado,
        machado,
        WorkContributor(8L, "Tradutor Um", ContributorRole.TRANSLATOR, 10L, 1),
      )
    assertEquals(listOf(7L), primaryAuthorContributors(contributors).map { it.contributorId })
    assertEquals(
      7L,
      unambiguousHeroAuthor("Machado de Assis", contributors)?.contributorId,
    )
    assertNull(unambiguousHeroAuthor("Outro Nome", contributors))
    // Without a biography the hero name stays plain text.
    assertNull(
      unambiguousHeroAuthor(
        "Machado de Assis",
        listOf(machado.copy(biography = null)),
      )
    )
    val twoAuthors =
      contributors +
        WorkContributor(9L, "Coautor", ContributorRole.CO_AUTHOR, null, 1)
    assertNull(unambiguousHeroAuthor("Machado de Assis", twoAuthors))
  }

  @Test
  fun searchPromotionRequiresIntentSingleConfirmedAndNoTitleCollision() {
    val confirmed = entity()
    assertEquals(
      7L,
      promotedAuthorForSearch(
          "Machado de Assis",
          listOf(confirmed),
          listOf("Dom Casmurro"),
        )
        ?.contributorId,
    )
    assertEquals(
      7L,
      promotedAuthorForSearch(
          "autor: Machado de Assis",
          listOf(confirmed),
          emptyList(),
        )
        ?.contributorId,
    )
    // Ambiguous homonyms never promote.
    assertNull(
      promotedAuthorForSearch(
        "Machado de Assis",
        listOf(confirmed, entity(id = 8L)),
        emptyList(),
      )
    )
    // Unresolved identity never promotes.
    assertNull(
      promotedAuthorForSearch(
        "Machado de Assis",
        listOf(entity(state = ContributorEntity.IDENTITY_UNRESOLVED)),
        emptyList(),
      )
    )
    // Exact title collision suppresses promotion.
    assertNull(
      promotedAuthorForSearch(
        "Machado de Assis",
        listOf(confirmed),
        listOf("Machado de Assis"),
      )
    )
    // Title intent and long title-like queries never promote.
    assertNull(
      promotedAuthorForSearch(
        "titulo: Machado de Assis",
        listOf(confirmed),
        emptyList(),
      )
    )
    assertNull(
      promotedAuthorForSearch(
        "memorias postumas de bras cubas",
        listOf(confirmed),
        emptyList(),
      )
    )
  }

  @Test
  fun authorDetailShowsIdentityBioWorksAndOpensWorkById() {
    val ctx = ptContext()
    var openedWork: Long? = null
    val presentation = entity().toAuthorPresentation()
    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides ctx,
        LocalConfiguration provides ctx.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
          AuthorDetailScreen(
            uiState =
              AuthorDetailUiState(
                isLoading = false,
                presentation = presentation,
                works =
                  listOf(
                    ContributorWorkSummary(
                      workId = 42L,
                      title = "Dom Casmurro",
                      author = "Machado de Assis",
                      roles = listOf(ContributorRole.AUTHOR),
                      publicationYear = 1899,
                    )
                  ),
              ),
            widthClass = WindowWidthClass.COMPACT,
            onNavigateBack = {},
            onOpenWork = { openedWork = it },
          )
        }
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("author_detail_name").assertIsDisplayed()
    composeTestRule
      .onNodeWithTag("author_detail_portrait_painting", useUnmergedTree = true)
      .assertIsDisplayed()
    composeTestRule.onNodeWithTag("author_detail_photo_credit").assertDoesNotExist()
    composeTestRule.onNodeWithText("Machado de Assis").assertIsDisplayed()
    composeTestRule.onNodeWithTag("author_detail_occupation").assertIsDisplayed()
    composeTestRule
      .onNodeWithText("Escritor brasileiro", substring = true)
      .performScrollTo()
      .assertIsDisplayed()
    composeTestRule.onNodeWithText("Fonte: Open Library").assertIsDisplayed()
    composeTestRule
      .onNodeWithTag("author_detail_work_42")
      .performScrollTo()
      .performClick()
    composeTestRule.waitForIdle()
    assertEquals(42L, openedWork)
  }

  @Test
  fun compactBlockAfterSynopsisContractClicksByIdWithMonogramFallback() {
    val ctx = ptContext()
    var openedAuthor: Long? = null
    val contributors =
      listOf(
        WorkContributor(
          contributorId = 7L,
          name = "Machado de Assis",
          role = ContributorRole.AUTHOR,
          identityResolutionState = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
          occupations = listOf("escritor", "jornalista"),
          grammaticalGender = ContributorGrammaticalGender.MASCULINE,
          biography = "Escritor brasileiro.",
        ),
        WorkContributor(
          contributorId = 9L,
          name = "Coautora Exemplo",
          role = ContributorRole.CO_AUTHOR,
          displayOrder = 1,
        ),
      )
    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides ctx,
        LocalConfiguration provides ctx.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.SEPIA) {
          BookDetailAuthorBlockSection(
            contributors = contributors,
            onOpenAuthor = { openedAuthor = it },
          )
        }
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("book_detail_author_block_7_photo_painting", useUnmergedTree = true).assertIsDisplayed()
    composeTestRule.onNodeWithText("escritor · jornalista").assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_author_block_9").assertIsDisplayed()
    val photoBounds =
      composeTestRule
        .onNodeWithTag("book_detail_author_block_7_photo", useUnmergedTree = true)
        .getUnclippedBoundsInRoot()
    val nameBounds =
      composeTestRule
        .onNodeWithTag("book_detail_author_block_7_name", useUnmergedTree = true)
        .getUnclippedBoundsInRoot()
    val photoCenter = (photoBounds.left + photoBounds.right) / 2
    val nameCenter = (nameBounds.left + nameBounds.right) / 2
    assertTrue(
      "author photo and name should share the centered axis: $photoCenter vs $nameCenter",
      kotlin.math.abs((photoCenter - nameCenter).value) < 2f,
    )
    assertTrue(photoBounds.bottom <= nameBounds.top)
    composeTestRule.onNodeWithTag("book_detail_author_block_7").performClick()
    composeTestRule.waitForIdle()
    assertEquals(7L, openedAuthor)
  }

  @Test
  fun tabletAndInkThemeRenderAuthorDetail() {
    val ctx = ptContext()
    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalContext provides ctx,
        LocalConfiguration provides ctx.resources.configuration,
        LocalAppLanguage provides AppLanguage.PORTUGUESE_BR,
      ) {
        DipeLibrisTheme(themeMode = AppThemeMode.INK) {
          AuthorDetailScreen(
            uiState =
              AuthorDetailUiState(
                isLoading = false,
                presentation = entity().toAuthorPresentation(),
              ),
            widthClass = WindowWidthClass.EXPANDED,
            onNavigateBack = {},
            onOpenWork = {},
          )
        }
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("author_detail_tablet_layout").assertIsDisplayed()
    composeTestRule.onNodeWithTag("author_detail_portrait").assertIsDisplayed()
  }
}
