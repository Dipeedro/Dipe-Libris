package com.example.feature.author

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.core.data.local.db.ContributorEntity
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.localization.LocalAppLanguage
import com.example.core.localization.LocaleManager
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import com.example.core.model.ContributorGrammaticalGender
import com.example.core.model.ContributorRole
import com.example.core.model.WorkContributor
import com.example.feature.library.BookDetailAuthorBlockSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Contributor hierarchy: the profession matching the role in this work
 * comes first, only authors/co-authors carry the full photographic block,
 * and secondary contributors render smaller with a role icon.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w412dp-h915dp-port-xxhdpi")
class ContributorHierarchyTest {

  @get:Rule val composeTestRule = createComposeRule()

  private fun contributor(
    id: Long,
    name: String,
    role: ContributorRole,
    occupations: List<String> = emptyList(),
    gender: ContributorGrammaticalGender? = null,
    biography: String? = null,
    displayOrder: Int = 0,
    editionId: Long? = null,
    canonicalId: Long? = null,
  ) =
    WorkContributor(
      contributorId = id,
      name = name,
      role = role,
      editionId = editionId,
      displayOrder = displayOrder,
      canonicalContributorId = canonicalId,
      identityResolutionState = ContributorEntity.IDENTITY_CONFIRMED_EXTERNAL,
      occupations = occupations,
      grammaticalGender = gender,
      biography = biography,
    )

  @Test
  fun roleProfessionComesFirstForRowlingAndLia() {
    val rowling =
      contributor(
        7L,
        "J.K. Rowling",
        ContributorRole.AUTHOR,
        occupations = listOf("produtor de cinema", "escritor"),
        gender = ContributorGrammaticalGender.FEMININE,
      )
    assertEquals(
      "escritora · produtora de cinema",
      rowling.toAuthorPresentation().occupationLine,
    )
    val lia =
      contributor(
        9L,
        "Lia Wyler",
        ContributorRole.TRANSLATOR,
        occupations = listOf("linguista", "tradutor"),
        gender = ContributorGrammaticalGender.FEMININE,
      )
    assertEquals("tradutora · linguista", lia.toAuthorPresentation().occupationLine)
  }

  @Test
  fun missingRoleOccupationIsSynthesizedFirstWithoutSynonymDuplicates() {
    val lia =
      contributor(
        9L,
        "Lia Wyler",
        ContributorRole.TRANSLATOR,
        occupations = listOf("linguista"),
        gender = ContributorGrammaticalGender.FEMININE,
      )
    assertEquals("tradutora · linguista", lia.toAuthorPresentation().occupationLine)

    val author =
      contributor(
        7L,
        "Autora Exemplo",
        ContributorRole.AUTHOR,
        occupations = listOf("autor", "escritor", "jornalista"),
        gender = ContributorGrammaticalGender.FEMININE,
      )
    // Autor/escritor are display synonyms: only one survives, role first.
    assertEquals("escritora · jornalista", author.toAuthorPresentation().occupationLine)

    val unknownGender =
      contributor(11L, "Pessoa Exemplo", ContributorRole.ILLUSTRATOR)
    assertEquals("ilustração", unknownGender.toAuthorPresentation().occupationLine)
  }

  @Test
  fun hierarchyKeepsOnlyAuthorsFullAndOrdersSecondaryByRole() {
    val contributors =
      listOf(
        contributor(9L, "Tradutora", ContributorRole.TRANSLATOR, displayOrder = 0),
        contributor(7L, "Autora", ContributorRole.AUTHOR, displayOrder = 1),
        contributor(8L, "Coautor", ContributorRole.CO_AUTHOR, displayOrder = 2),
        contributor(10L, "Ilustrador", ContributorRole.ILLUSTRATOR, displayOrder = 0),
        contributor(11L, "Organizadora", ContributorRole.EDITOR_ORGANIZER, displayOrder = 0),
        // Same person as the author, also credited as translator on an
        // edition: never duplicated, the full author block wins.
        contributor(
          12L,
          "Autora",
          ContributorRole.TRANSLATOR,
          editionId = 3L,
          canonicalId = 7L,
        ),
      )
    val hierarchy = bookContributorHierarchy(contributors)
    assertEquals(listOf(7L, 8L), hierarchy.fullAuthors.map { it.contributorId })
    assertEquals(
      listOf(9L, 10L, 11L),
      hierarchy.secondary.map { it.contributorId },
    )
  }

  @Test
  fun everyIconKindMapsFromRoleOrOccupation() {
    assertEquals(
      ContributorIconKind.TRANSLATION,
      contributorIconKind(ContributorRole.TRANSLATOR, emptyList()),
    )
    assertEquals(
      ContributorIconKind.ILLUSTRATION,
      contributorIconKind(ContributorRole.ILLUSTRATOR, emptyList()),
    )
    assertEquals(
      ContributorIconKind.EDITING,
      contributorIconKind(ContributorRole.EDITOR_ORGANIZER, listOf("editor")),
    )
    assertEquals(
      ContributorIconKind.ORGANIZATION,
      contributorIconKind(ContributorRole.EDITOR_ORGANIZER, listOf("organizador")),
    )
    assertEquals(
      ContributorIconKind.PREFACE,
      contributorIconKind(ContributorRole.PREFACE_BY, emptyList()),
    )
    val byOccupation =
      mapOf(
        "fotógrafo" to ContributorIconKind.PHOTOGRAPHY,
        "designer" to ContributorIconKind.COVER_DESIGN,
        "narrador" to ContributorIconKind.NARRATION,
        "pesquisador" to ContributorIconKind.RESEARCH,
        "revisor" to ContributorIconKind.REVISION,
        "adaptador" to ContributorIconKind.ADAPTATION,
        "roteirista" to ContributorIconKind.SCREENPLAY,
        "quadrinista" to ContributorIconKind.COMICS,
        "compositor" to ContributorIconKind.MUSIC,
        "historiador" to ContributorIconKind.COLLABORATOR,
      )
    byOccupation.forEach { (occupation, kind) ->
      assertEquals(kind, contributorIconKind(ContributorRole.OTHER, listOf(occupation)))
    }
    // The contact sheet set is complete and every kind has its own drawable.
    assertEquals(15, ContributorIconKind.entries.size)
    assertEquals(
      15,
      ContributorIconKind.entries.map { it.drawableRes }.distinct().size,
    )
  }

  @Test
  fun bookDetailShowsFullAuthorAndSmallerSecondaryWithIcon() {
    val base = ApplicationProvider.getApplicationContext<Context>()
    val ctx = LocaleManager.createLocalizedContext(base, AppLanguage.PORTUGUESE_BR)
    var opened: Long? = null
    val contributors =
      listOf(
        contributor(
          7L,
          "J.K. Rowling",
          ContributorRole.AUTHOR,
          occupations = listOf("produtor de cinema", "escritor"),
          gender = ContributorGrammaticalGender.FEMININE,
          biography = "British author of Harry Potter.",
        ),
        contributor(
          9L,
          "Lia Wyler",
          ContributorRole.TRANSLATOR,
          occupations = listOf("linguista", "tradutor"),
          gender = ContributorGrammaticalGender.FEMININE,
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
            onOpenAuthor = { opened = it },
          )
        }
      }
    }
    composeTestRule.waitForIdle()
    // Full author: painting fallback, role profession first, clickable.
    composeTestRule
      .onNodeWithTag("book_detail_author_block_7_photo_painting", useUnmergedTree = true)
      .assertIsDisplayed()
    composeTestRule.onNodeWithText("escritora · produtora de cinema").assertIsDisplayed()
    composeTestRule.onNodeWithTag("book_detail_author_block_7").assertHasClickAction()
    // Secondary translator: icon instead of photo/painting, smaller name,
    // role profession first, no click without biography.
    composeTestRule
      .onNodeWithTag("book_detail_contributor_block_9_icon", useUnmergedTree = true)
      .assertIsDisplayed()
    composeTestRule.onNodeWithContentDescription("Tradução").assertIsDisplayed()
    composeTestRule
      .onAllNodesWithTag("book_detail_contributor_block_9_photo", useUnmergedTree = true)
      .fetchSemanticsNodes()
      .also { assertTrue(it.isEmpty()) }
    composeTestRule.onNodeWithText("tradutora · linguista").assertIsDisplayed()
    composeTestRule
      .onNodeWithTag("book_detail_contributor_block_9")
      .assertHasNoClickAction()
    fun textStyle(testTag: String) =
      run {
        val results = mutableListOf<TextLayoutResult>()
        val node =
          composeTestRule
            .onNodeWithTag(testTag, useUnmergedTree = true)
            .fetchSemanticsNode()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        assertTrue("expected text layout for $testTag", results.isNotEmpty())
        results.first().layoutInput.style
      }
    val authorNameStyle = textStyle("book_detail_author_block_7_name")
    val secondaryNameStyle = textStyle("book_detail_contributor_block_9_name")
    val secondaryOccupationStyle =
      textStyle("book_detail_contributor_block_9_occupation")
    assertEquals(17f, authorNameStyle.fontSize.value, 0.01f)
    assertEquals(14f, secondaryNameStyle.fontSize.value, 0.01f)
    assertEquals(FontWeight.Medium, secondaryNameStyle.fontWeight)
    assertTrue(
      "secondary name should be lighter than the author name",
      (secondaryNameStyle.fontWeight?.weight ?: 0) <
        (authorNameStyle.fontWeight?.weight ?: 0),
    )
    assertEquals(12f, secondaryOccupationStyle.fontSize.value, 0.01f)
    val secondaryIconBounds =
      composeTestRule
        .onNodeWithTag("book_detail_contributor_block_9_icon", useUnmergedTree = true)
        .fetchSemanticsNode()
        .boundsInRoot
    val density = ctx.resources.displayMetrics.density
    assertEquals(18f, secondaryIconBounds.width / density, 0.5f)
    assertEquals(18f, secondaryIconBounds.height / density, 0.5f)
    composeTestRule.onNodeWithTag("book_detail_author_block_7").performClick()
    composeTestRule.waitForIdle()
    assertEquals(7L, opened)
  }
}
