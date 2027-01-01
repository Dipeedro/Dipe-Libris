package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.WindowWidthClass
import com.example.core.history.BuildIdentity
import com.example.core.history.CommitIndexEntry
import com.example.core.history.DiffIndexEntry
import com.example.core.history.HistoryRepository
import com.example.core.history.filterCommits
import com.example.feature.devmode.DevModeHubScreen
import com.example.feature.version.TapCounter
import com.example.feature.version.VersionInfoScreen
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DevModeHistoryTest {

  @get:Rule val composeTestRule = createComposeRule()

  // Etapa 0 — identidade de build
  @Test
  fun buildIdentityDistinguishesCiRerunsOfSameCommit() {
    val first =
      BuildIdentity(
        publicVersion = "2.6.0",
        versionCode = 1146,
        ciRunNumber = "146",
        ciRunAttempt = "1",
        gitSha = "899099b48089a936ffda4a70326048e92a407ba0",
        gitBranch = "main",
        buildTimeUtc = "2026-12-28T05:00:00Z",
        origin = "ci-push",
        buildType = "debug",
      )
    val rerun = first.copy(ciRunAttempt = "2", buildTimeUtc = "2026-12-28T06:00:00Z")
    assertNotEquals(first.uniqueKey(), rerun.uniqueKey())
    assertTrue(first.summary().contains("build CI #146"))
    assertTrue(rerun.summary().contains("build CI #146.2"))
    assertTrue(first.summary().contains("899099b48089"))
  }

  @Test
  fun localBuildIdentityIsHonestFallback() {
    val identity = BuildIdentity.fromBuildConfig()
    // Local/test builds have no CI injection: no invented provenance.
    assertEquals("2.9.1", identity.publicVersion)
    if (identity.ciRunNumber.isBlank()) {
      assertTrue(identity.isLocal)
      assertTrue(identity.summary().contains("build local"))
    }
  }

  // Etapa 1 — pacote de dados embutido
  @Test
  fun embeddedPackagePreserves145CuratedCommitsAndCurrentChangelog() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repository = HistoryRepository(context)
    val meta = repository.meta()
    assertEquals(31, meta.totalPublicVersions)
    assertEquals(185, meta.totalPublicItems)
    assertEquals("2.9.1", meta.currentVersion)
    assertEquals(145, meta.totalCuratedCommits)
    assertTrue(meta.totalCommits >= 145)

    val changelog = repository.changelog()
    assertEquals(31, changelog.versions.size)
    assertEquals(185, changelog.versions.sumOf { it.items.size })
    assertEquals("2.9.1", changelog.currentVersion)
    assertEquals("2.9.1", changelog.versions.last().number)
    assertEquals(
      listOf("1.0.0", "1.1.0", "1.2.0", "1.3.0", "1.4.0", "1.5.0", "1.6.0", "1.7.0", "1.8.0", "1.8.1", "2.0.0", "2.1.0", "2.2.0", "2.3.0", "2.4.0", "2.5.0", "2.6.0", "2.6.1", "2.6.2", "2.6.3", "2.6.4", "2.6.5", "2.7.0", "2.7.1", "2.7.2", "2.7.3", "2.7.4", "2.7.5", "2.8.0", "2.9.0", "2.9.1"),
      changelog.versions.map { it.number },
    )

    changelog.versions.drop(11).forEach { version ->
      assertTrue(version.summary.length >= 60)
      assertTrue(version.highlights.size >= 2)
      assertTrue(version.items.all { it.detail.length >= 60 })
    }

    val index = repository.commitIndex()
    assertEquals(meta.totalCommits, index.size)
    assertEquals((1..index.size).toList(), index.map { it.seq })
    // All 145 curated commits remain, in original order, with analysis.
    val curated = index.take(145)
    assertTrue(curated.all { it.hasAnalysis })
    assertEquals("899099b48089a936ffda4a70326048e92a407ba0", curated.last().hash)
    assertEquals(98, curated.count { it.role == "contribui para a versão" })

    val details = repository.commitDetails()
    assertEquals(index.size, details.size)
    val hashes = index.map { it.hash }.toSet()
    changelog.versions.forEach { version ->
      version.items.forEach { item ->
        item.originCommits.forEach { origin -> assertTrue(origin.hash in hashes) }
      }
    }
  }

  @Test
  fun diffSliceRedactsNoreplyEmails() {
    val patch =
      "commit abc\nAuthor: Dipê <123+Dipe@users.noreply.github.com>\n" +
        "diff --git a/x b/x\n+hello\n" +
        "diff --git a/y b/y\n+world noreply@github.com\n"
    val bytes = ByteArrayOutputStream()
    GZIPOutputStream(bytes).use { it.write(patch.toByteArray(Charsets.UTF_8)) }
    val secondOffset = patch.indexOf("diff --git a/y")
    val slice =
      HistoryRepository.readDiffSlice(
        ByteArrayInputStream(bytes.toByteArray()),
        DiffIndexEntry(secondOffset.toLong(), (patch.length - secondOffset).toLong()),
      )
    assertTrue(slice.contains("+world"))
    assertFalse(slice.contains("noreply@github.com"))
    assertTrue(slice.contains("[e-mail oculto]"))
    assertEquals(
      "[e-mail oculto]",
      HistoryRepository.redactNoreplyEmails("1+user@users.noreply.github.com"),
    )
  }

  @Test
  fun embeddedDiffForFirstCommitIsReadable() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repository = HistoryRepository(context)
    val diff = repository.diffText(1)
    assertTrue(diff.contains("README.md"))
    assertFalse(diff.contains("users.noreply.github.com"))
  }

  // Etapa 3 — gesto de sete toques
  @Test
  fun tapCounterUnlocksOnlyOnSeventhConsecutiveTap() {
    var now = 0L
    val counter = TapCounter(clock = { now })
    repeat(6) {
      assertFalse(counter.onTap())
      now += 200
    }
    assertTrue(counter.onTap())
    // After unlocking it resets: leaving requires seven fresh taps.
    assertEquals(0, counter.currentCount)
    repeat(6) {
      now += 200
      assertFalse(counter.onTap())
    }
  }

  @Test
  fun tapCounterWindowResetsSlowTaps() {
    var now = 0L
    val counter = TapCounter(clock = { now })
    repeat(6) {
      assertFalse(counter.onTap())
      now += 200
    }
    now += 5_000 // beyond the 1.5s window: sequence restarts
    assertFalse(counter.onTap())
    assertEquals(1, counter.currentCount)
  }

  // Etapas 2+3 — tela pública e desbloqueio sem feedback
  @Test
  fun versionInfoShowsChangelogAndSevenTapsUnlock() {
    var unlocks = 0
    composeTestRule.setContent {
      DipeLibrisTheme {
        VersionInfoScreen(
          widthClass = WindowWidthClass.COMPACT,
          onNavigateBack = {},
          onUnlockDevMode = { unlocks++ },
        )
      }
    }
    composeTestRule.onNodeWithTag("version_info_current_version").assertIsDisplayed()
    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      try {
        composeTestRule.onNodeWithTag("version_info_2.9.1").assertExists()
        composeTestRule.onNodeWithTag("version_info_current_badge").assertExists()
        true
      } catch (t: Throwable) {
        false
      }
    }
    repeat(6) {
      composeTestRule.onNodeWithTag("version_info_current_version").performClick()
    }
    assertEquals(0, unlocks)
    composeTestRule.onNodeWithTag("version_info_current_version").performClick()
    assertEquals(1, unlocks)
  }

  // Etapa 4 — busca/filtros e hub
  @Test
  fun commitFilterSearchesHashSeqAndFilters() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repository = HistoryRepository(context)
    val changelog = repository.changelog()
    changelog.versions.drop(11).forEach { version ->
      assertTrue(version.summary.length >= 60)
      assertTrue(version.highlights.size >= 2)
      assertTrue(version.items.all { it.detail.length >= 60 })
    }

    val index = repository.commitIndex()
    val details = repository.commitDetails().associateBy { it.seq }

    val byHash = filterCommits(index, details, "899099b", null, null, null)
    assertEquals(listOf(145), byHash.map { it.seq })
    val bySeq = filterCommits(index, details, "#141", null, null, null)
    assertEquals(listOf(141), bySeq.map { it.seq })
    val lab = filterCommits(index, details, "", "desenvolvimento interno (Lab debug)", null, null)
    assertEquals(24, lab.size)
    val v200 = filterCommits(index, details, "", null, "2.0.0", null)
    assertTrue(v200.isNotEmpty() && v200.all { it.publicVersion == "2.0.0" })
    // E-mails are never searchable.
    val byEmail = filterCommits(index, details, "users.noreply", null, null, null)
    assertTrue(byEmail.isEmpty())
  }

  @Test
  fun devHubShowsIdentityAndCounts() {
    composeTestRule.setContent {
      DipeLibrisTheme {
        DevModeHubScreen(
          widthClass = WindowWidthClass.COMPACT,
          onNavigateBack = {},
          onOpenCommits = {},
          onOpenBuilds = {},
          onOpenCommit = {},
        )
      }
    }
    composeTestRule.onNodeWithTag("dev_mode_identity").assertIsDisplayed()
    composeTestRule.onNodeWithText("Versão pública").assertIsDisplayed()
    composeTestRule.onNodeWithText("Hash completo do commit").assertIsDisplayed()
    composeTestRule
      .onNodeWithTag("dev_mode_list")
      .performScrollToNode(hasTestTag("dev_mode_open_commits"))
    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      try {
        composeTestRule.onNodeWithText("contribuintes ao", substring = true).assertExists()
        true
      } catch (t: Throwable) {
        false
      }
    }
  }

  // Etapa 6 — builds conhecidos sem invenção
  @Test
  fun knownBuildsAreLabeledAndNoLocalRegistry() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val known = HistoryRepository(context).knownBuilds()
    assertTrue(known.records.any { it.id == "push-146-indisponivel" && it.state == "indisponivel" })
    assertTrue(known.records.none { it.state == "confirmado" && it.id.contains("local") })
  }
}
