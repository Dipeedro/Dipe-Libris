package com.example.feature.devmode

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.WindowWidthClass
import com.example.core.designsystem.components.EditorialSectionHeader
import com.example.core.designsystem.components.EditorialSubscreenTopBar
import com.example.core.designsystem.components.EditorialSurfaceCard
import com.example.core.history.BuildIdentity
import com.example.core.history.CommitDetail
import com.example.core.history.CommitIndexEntry
import com.example.core.history.HistoryMeta
import com.example.core.history.HistoryRepository
import com.example.core.history.KnownBuildsPackage
import com.example.core.history.filterCommits

/**
 * Hidden Dev Mode (main source set, present in production builds).
 * Access is temporary: the shell keeps the unlock only in memory and
 * resets it when leaving these routes, so re-entry always needs the
 * seven taps again. Noreply e-mails are metadata only and are never
 * rendered, searched or copied here.
 */

@Composable
fun DevModeLockedScreen(widthClass: WindowWidthClass, onNavigateBack: () -> Unit) {
  DevScaffold(widthClass, "Dev Mode", onNavigateBack) {
    item {
      Text(
        text = "Acesso temporário encerrado. Volte e repita o gesto de entrada.",
        style = DipeTheme.typography.uiBodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("dev_mode_locked"),
      )
    }
  }
}

@Composable
internal fun DevScaffold(
  widthClass: WindowWidthClass,
  title: String,
  onNavigateBack: () -> Unit,
  content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
  val horizontalPadding = DipeSpacing.horizontalMargin(widthClass)
  Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.widthIn(max = 820.dp).fillMaxSize().testTag("dev_mode_list"),
      contentPadding =
        PaddingValues(
          start = horizontalPadding,
          end = horizontalPadding,
          top = DipeSpacing.md,
          bottom = DipeSpacing.xxl,
        ),
      verticalArrangement = Arrangement.spacedBy(DipeSpacing.lg),
    ) {
      item(key = "dev_top_bar") {
        EditorialSubscreenTopBar(
          title = title,
          backButtonTag = "dev_mode_back_button",
          onNavigateBack = onNavigateBack,
        )
      }
      content()
    }
  }
}

@Composable
private fun IdentityRows(identity: BuildIdentity) {
  val clipboard = LocalClipboardManager.current
  val rows =
    listOf(
      "Versão pública" to identity.publicVersion,
      "versionCode" to identity.versionCode.toString(),
      "Execução do CI" to identity.ciRunNumber.ifBlank { "— (build local)" },
      "Tentativa da execução" to identity.ciRunAttempt.ifBlank { "—" },
      "Hash completo do commit" to identity.gitSha,
      "Branch" to identity.gitBranch,
      "Timestamp UTC" to identity.buildTimeUtc.ifBlank { "não registrado" },
      "Origem do build" to identity.origin,
      "Evento" to identity.ciEvent.ifBlank { "—" },
      "Build type" to "${identity.buildType} (debug=${identity.debug})",
      "applicationId" to identity.applicationId,
      "Árvore suja" to if (identity.gitDirty) "sim" else "não",
    ) +
      if (identity.prHeadSha.isNotBlank()) {
        listOf("Hash do head do PR" to identity.prHeadSha)
      } else {
        emptyList()
      }
  SelectionContainer {
    Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
      rows.forEach { (label, value) ->
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          Text(
            text = label,
            style = DipeTheme.typography.uiBodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
          )
          Text(
            text = value,
            style = DipeTheme.typography.uiBodySmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1.4f),
          )
        }
      }
    }
  }
  TextButton(
    onClick = { clipboard.setText(AnnotatedString(identity.summary())) },
    modifier = Modifier.testTag("dev_mode_copy_identity"),
  ) {
    Text(text = "Copiar resumo do build")
  }
}

private data class HubData(
  val meta: HistoryMeta,
  val index: List<CommitIndexEntry>,
)

@Composable
fun DevModeHubScreen(
  widthClass: WindowWidthClass,
  onNavigateBack: () -> Unit,
  onOpenCommits: () -> Unit,
  onOpenBuilds: () -> Unit,
  onOpenCommit: (Int) -> Unit,
  onOpenAuthorDiagnostic: () -> Unit = {},
  repository: HistoryRepository? = null,
  identity: BuildIdentity = BuildIdentity.fromBuildConfig(),
) {
  val context = LocalContext.current
  val historyRepository = remember(repository) { repository ?: HistoryRepository(context) }
  val data by
    produceState<HubData?>(null, historyRepository) {
      value =
        try {
          HubData(historyRepository.meta(), historyRepository.commitIndex())
        } catch (t: Throwable) {
          null
        }
    }
  DevScaffold(widthClass, "Dev Mode", onNavigateBack) {
    item(key = "dev_identity") {
      Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm)) {
        EditorialSectionHeader(title = "Este build")
        EditorialSurfaceCard(
          containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
          contentPadding = PaddingValues(DipeSpacing.md),
          modifier = Modifier.testTag("dev_mode_identity"),
        ) {
          IdentityRows(identity)
          val hub = data
          if (hub != null) {
            val cataloged = hub.index.firstOrNull { it.hash == identity.gitSha }
            if (cataloged != null) {
              TextButton(
                onClick = { onOpenCommit(cataloged.seq) },
                modifier = Modifier.testTag("dev_mode_open_current_commit"),
              ) {
                Text(text = "Abrir commit deste build (#${cataloged.seq})")
              }
            } else if (identity.hasKnownCommit) {
              Text(
                text = "Commit atual ainda não catalogado no histórico embutido.",
                style = DipeTheme.typography.uiBodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
    }
    item(key = "dev_history_entry") {
      val hub = data
      val contributors = hub?.index?.count { it.role == "contribui para a versão" } ?: 0
      EditorialSurfaceCard(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        contentPadding = PaddingValues(DipeSpacing.md),
        onClick = onOpenCommits,
        modifier = Modifier.testTag("dev_mode_open_commits"),
      ) {
        Text(text = "Histórico técnico", style = DipeTheme.typography.uiTitle)
        Text(
          text =
            if (hub == null) {
              "Carregando…"
            } else {
              "${hub.meta.totalCommits} commits · $contributors contribuintes ao " +
                "changelog público · ${hub.meta.totalCommits - contributors} internos/experimentais"
            },
          style = DipeTheme.typography.uiBodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    item(key = "dev_builds_entry") {
      EditorialSurfaceCard(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        contentPadding = PaddingValues(DipeSpacing.md),
        onClick = onOpenBuilds,
        modifier = Modifier.testTag("dev_mode_open_builds"),
      ) {
        Text(text = "Builds", style = DipeTheme.typography.uiTitle)
        Text(
          text = "Build atual, registros históricos conhecidos e reconstruções rotuladas.",
          style = DipeTheme.typography.uiBodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    item(key = "dev_author_diagnostic_entry") {
      EditorialSurfaceCard(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        contentPadding = PaddingValues(DipeSpacing.md),
        onClick = onOpenAuthorDiagnostic,
        modifier = Modifier.testTag("dev_mode_open_author_diagnostic"),
      ) {
        Text(text = "Diagnóstico de autores", style = DipeTheme.typography.uiTitle)
        Text(
          text =
            "Temporário e somente leitura: Machado de Assis e J. K. Rowling, " +
              "com todas as correspondências locais.",
          style = DipeTheme.typography.uiBodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    item(key = "dev_integrity") {
      val hub = data
      Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm)) {
        EditorialSectionHeader(title = "Integridade dos dados")
        EditorialSurfaceCard(
          containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
          contentPadding = PaddingValues(DipeSpacing.md),
          modifier = Modifier.testTag("dev_mode_integrity"),
        ) {
          if (hub == null) {
            Text(text = "Carregando…", style = DipeTheme.typography.uiBodySmall)
          } else {
            val meta = hub.meta
            Text(
              text =
                "Pacote gerado em ${meta.generatedAt} a partir de ${meta.sourceCommit}. " +
                  "${meta.totalCommits} commits (${meta.totalCuratedCommits} com análise curada), " +
                  "${meta.totalPublicVersions} versões públicas, ${meta.totalPublicItems} itens. " +
                  "Pushes: ${meta.pushes.reconstructedHigh} reconstruídos com alta confiança, " +
                  "${meta.pushes.reconstructedMedium} com média, " +
                  "${meta.pushes.notReconstructed} não reconstruídos, " +
                  "${meta.pushes.confirmedByEvents} confirmados por eventos, " +
                  "${meta.pushes.unavailable} evento indisponível. " +
                  "Reconstrução nunca é apresentada como fato.",
              style = DipeTheme.typography.uiBodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}

private data class CommitListData(
  val index: List<CommitIndexEntry>,
  val detailsBySeq: Map<Int, CommitDetail>,
)

@Composable
fun DevCommitListScreen(
  widthClass: WindowWidthClass,
  onNavigateBack: () -> Unit,
  onOpenCommit: (Int) -> Unit,
  repository: HistoryRepository? = null,
) {
  val context = LocalContext.current
  val historyRepository = remember(repository) { repository ?: HistoryRepository(context) }
  val data by
    produceState<CommitListData?>(null, historyRepository) {
      value =
        try {
          CommitListData(
            historyRepository.commitIndex(),
            historyRepository.commitDetails().associateBy { it.seq },
          )
        } catch (t: Throwable) {
          null
        }
    }
  var query by remember { mutableStateOf("") }
  var role by remember { mutableStateOf<String?>(null) }
  var version by remember { mutableStateOf<String?>(null) }
  var changeType by remember { mutableStateOf<String?>(null) }
  var newestFirst by remember { mutableStateOf(true) }

  DevScaffold(widthClass, "Commits", onNavigateBack) {
    item(key = "dev_commit_search") {
      Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm)) {
        OutlinedTextField(
          value = query,
          onValueChange = { query = it },
          label = { Text("Buscar mensagem, hash ou #seq") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("dev_commit_search"),
        )
        val loaded = data
        if (loaded != null) {
          val roles = loaded.index.map { it.role }.distinct().sorted()
          LazyRow(horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
            item {
              FilterChip(
                selected = role == null,
                onClick = { role = null },
                label = { Text("Todos os papéis") },
              )
            }
            items(roles) { value ->
              FilterChip(
                selected = role == value,
                onClick = { role = if (role == value) null else value },
                label = { Text(value) },
              )
            }
          }
          val versions = loaded.index.mapNotNull { it.publicVersion }.distinct().sorted()
          LazyRow(horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
            item {
              FilterChip(
                selected = version == null,
                onClick = { version = null },
                label = { Text("Todas as versões") },
              )
            }
            items(versions) { value ->
              FilterChip(
                selected = version == value,
                onClick = { version = if (version == value) null else value },
                label = { Text(value) },
              )
            }
          }
          LazyRow(horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
            item {
              FilterChip(
                selected = changeType == null,
                onClick = { changeType = null },
                label = { Text("Todos os tipos") },
              )
            }
            items(
              listOf("novidade", "correcao", "visual", "remocao", "infra", "desempenho")
            ) { value ->
              FilterChip(
                selected = changeType == value,
                onClick = { changeType = if (changeType == value) null else value },
                label = { Text(value) },
              )
            }
          }
          TextButton(onClick = { newestFirst = !newestFirst }) {
            Text(text = if (newestFirst) "Mais recentes primeiro" else "Mais antigos primeiro")
          }
        }
      }
    }
    val loaded = data
    if (loaded == null) {
      item(key = "dev_commit_loading") {
        Text(text = "Carregando…", style = DipeTheme.typography.uiBodySmall)
      }
    } else {
      val filtered =
        filterCommits(loaded.index, loaded.detailsBySeq, query, role, version, changeType, newestFirst)
      item(key = "dev_commit_count") {
        Text(
          text = "${filtered.size} commits",
          style = DipeTheme.typography.uiBodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.testTag("dev_commit_count"),
        )
      }
      items(filtered, key = { it.seq }) { entry ->
        EditorialSurfaceCard(
          containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
          contentPadding = PaddingValues(DipeSpacing.md),
          onClick = { onOpenCommit(entry.seq) },
          modifier = Modifier.testTag("dev_commit_${entry.seq}"),
        ) {
          Text(
            text = "#${entry.seq} ${entry.short} · ${entry.subject}",
            style = DipeTheme.typography.uiBodySmall,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text =
              "${entry.date.take(10)} · ${entry.author} · +${entry.additions}/−${entry.deletions} · " +
                entry.role +
                (entry.publicVersion?.let { " · v$it" } ?: " · sem associação"),
            style = DipeTheme.typography.uiBodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
fun DevCommitDetailScreen(
  seq: Int,
  widthClass: WindowWidthClass,
  onNavigateBack: () -> Unit,
  repository: HistoryRepository? = null,
) {
  val context = LocalContext.current
  val historyRepository = remember(repository) { repository ?: HistoryRepository(context) }
  val detail by
    produceState<CommitDetail?>(null, historyRepository, seq) {
      value =
        try {
          historyRepository.commitDetails().firstOrNull { it.seq == seq }
        } catch (t: Throwable) {
          null
        }
    }
  var diffExpanded by remember(seq) { mutableStateOf(false) }
  val diffText by
    produceState<String?>(null, historyRepository, seq, diffExpanded) {
      value =
        if (!diffExpanded) {
          null
        } else {
          try {
            historyRepository.diffText(seq)
          } catch (t: Throwable) {
            ""
          }
        }
    }
  val clipboard = LocalClipboardManager.current

  DevScaffold(widthClass, "Commit #$seq", onNavigateBack) {
    val commit = detail
    if (commit == null) {
      item(key = "dev_detail_loading") {
        Text(text = "Carregando…", style = DipeTheme.typography.uiBodySmall)
      }
    } else {
      item(key = "dev_detail_header") {
        Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
          SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
              Text(
                text = commit.hash,
                style =
                  DipeTheme.typography.uiBodySmall.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier.testTag("dev_commit_detail_hash"),
              )
              Text(
                text = "Pais: ${commit.parents.joinToString(", ").ifBlank { "—" }}",
                style = DipeTheme.typography.uiBodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              // Names and dates only; noreply e-mails stay hidden.
              Text(
                text = "Autor: ${commit.author.name} · ${commit.author.date}",
                style = DipeTheme.typography.uiBodySmall,
              )
              Text(
                text = "Committer: ${commit.committer.name} · ${commit.committer.date}",
                style = DipeTheme.typography.uiBodySmall,
              )
              Text(
                text =
                  "Papel: ${commit.role} · Versão pública: " +
                    (commit.publicVersion ?: "sem associação retrospectiva"),
                style = DipeTheme.typography.uiBodySmall,
              )
              Text(
                text = commit.message,
                style = DipeTheme.typography.uiBodySmall,
                modifier = Modifier.padding(top = DipeSpacing.sm),
              )
            }
          }
          TextButton(onClick = { clipboard.setText(AnnotatedString(commit.hash)) }) {
            Text(text = "Copiar hash completo")
          }
        }
      }
      item(key = "dev_detail_files") {
        Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
          EditorialSectionHeader(
            title = "Arquivos (${commit.files.size}) +${commit.additions}/−${commit.deletions}"
          )
          commit.files.forEach { file ->
            Text(
              text =
                "${file.status} ${file.path}" +
                  (file.oldPath?.let { " (de $it)" } ?: "") +
                  " +${file.additions}/−${file.deletions}" +
                  if (file.binary) " · binário, conteúdo não embutido" else "",
              style =
                DipeTheme.typography.uiBodySmall.copy(
                  fontFamily = FontFamily.Monospace,
                  fontSize = 11.sp,
                ),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
      val analysis = commit.analysis
      item(key = "dev_detail_analysis") {
        Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
          EditorialSectionHeader(title = "Análise registrada")
          if (analysis == null) {
            Text(
              text = "Sem análise curada para este commit (posterior à curadoria dos 145).",
              style = DipeTheme.typography.uiBodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          } else {
            Text(text = analysis.technicalSummary, style = DipeTheme.typography.uiBodySmall)
            if (analysis.functionalResult.isNotBlank()) {
              Text(
                text = "Resultado: ${analysis.functionalResult}",
                style = DipeTheme.typography.uiBodySmall,
              )
            }
            val groups =
              listOf(
                "Novidades" to analysis.newFeatures,
                "Modificações" to analysis.modifiedFeatures,
                "Correções" to analysis.fixes,
                "Visual" to analysis.visualImprovements,
                "Desempenho" to analysis.performance,
                "Arquitetura" to analysis.architecture,
                "Removidos" to analysis.removed,
                "Infraestrutura" to analysis.infrastructure,
                "Evidências" to analysis.evidence,
              )
            groups.forEach { (label, entries) ->
              if (entries.isNotEmpty()) {
                Text(
                  text = label,
                  style = DipeTheme.typography.uiLabel,
                  modifier = Modifier.padding(top = DipeSpacing.sm),
                )
                entries.forEach { entry ->
                  Text(text = "•  $entry", style = DipeTheme.typography.uiBodySmall)
                }
              }
            }
            analysis.messageDiffDivergence?.let {
              Text(
                text = "Divergência mensagem × diff: $it",
                style = DipeTheme.typography.uiBodySmall,
                color = MaterialTheme.colorScheme.error,
              )
            }
            analysis.sampling?.let {
              Text(
                text = "Amostragem declarada: $it",
                style = DipeTheme.typography.uiBodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Text(
              text = "Certeza da análise: ${analysis.certainty}",
              style = DipeTheme.typography.uiBodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
      item(key = "dev_detail_push") {
        Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
          EditorialSectionHeader(title = "Push associado")
          val push = commit.push
          Text(
            text =
              if (push == null) {
                "Não reconstruído (commit posterior à curadoria)."
              } else {
                "Reconstrução (${push.certainty}), nunca evento confirmado." +
                  (push.estimatedDateBrt?.let { " Data estimada: $it." } ?: "") +
                  (push.base?.let { " Base: $it" } ?: "")
              },
            style = DipeTheme.typography.uiBodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      item(key = "dev_detail_diff_toggle") {
        TextButton(
          onClick = { diffExpanded = !diffExpanded },
          modifier = Modifier.testTag("dev_commit_diff_toggle"),
        ) {
          Text(text = if (diffExpanded) "Ocultar diff" else "Mostrar diff completo")
        }
      }
      if (diffExpanded) {
        val text = diffText
        if (text == null) {
          item(key = "dev_detail_diff_loading") {
            Text(text = "Carregando diff…", style = DipeTheme.typography.uiBodySmall)
          }
        } else if (text.isEmpty()) {
          item(key = "dev_detail_diff_empty") {
            Text(
              text = "Diff textual vazio (ex.: só binários ou merge sem mudança).",
              style = DipeTheme.typography.uiBodySmall,
            )
          }
        } else {
          val lines = text.lines()
          items(lines.indices.toList(), key = { "diff_$it" }) { lineIndex ->
            val line = lines[lineIndex]
            Text(
              text = line.ifEmpty { " " },
              style =
                DipeTheme.typography.uiBodySmall.copy(
                  fontFamily = FontFamily.Monospace,
                  fontSize = 11.sp,
                  lineHeight = 14.sp,
                ),
              color =
                when {
                  line.startsWith("+") && !line.startsWith("+++") ->
                    MaterialTheme.colorScheme.primary
                  line.startsWith("-") && !line.startsWith("---") ->
                    MaterialTheme.colorScheme.error
                  line.startsWith("diff --git") || line.startsWith("@@") ->
                    MaterialTheme.colorScheme.secondary
                  else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
              modifier =
                Modifier.fillMaxWidth()
                  .horizontalScroll(rememberScrollState())
                  .testTag(if (lineIndex == 0) "dev_commit_diff" else "dev_commit_diff_line"),
            )
          }
        }
      }
    }
  }
}

@Composable
fun DevBuildsScreen(
  widthClass: WindowWidthClass,
  onNavigateBack: () -> Unit,
  repository: HistoryRepository? = null,
  identity: BuildIdentity = BuildIdentity.fromBuildConfig(),
) {
  val context = LocalContext.current
  val historyRepository = remember(repository) { repository ?: HistoryRepository(context) }
  val known by
    produceState<KnownBuildsPackage?>(null, historyRepository) {
      value =
        try {
          historyRepository.knownBuilds()
        } catch (t: Throwable) {
          null
        }
    }
  DevScaffold(widthClass, "Builds", onNavigateBack) {
    item(key = "dev_builds_current") {
      Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm)) {
        EditorialSectionHeader(title = "Este build")
        EditorialSurfaceCard(
          containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
          contentPadding = PaddingValues(DipeSpacing.md),
          modifier = Modifier.testTag("dev_builds_current"),
        ) {
          IdentityRows(identity)
          if (identity.isLocal) {
            Text(
              text =
                "Build local: sem execução de CI registrada. Nenhum registro " +
                  "fictício de build local é criado ou exibido.",
              style = DipeTheme.typography.uiBodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
    item(key = "dev_builds_known_header") {
      EditorialSectionHeader(title = "Registros históricos")
    }
    val records = known?.records.orEmpty()
    if (known == null) {
      item(key = "dev_builds_loading") {
        Text(text = "Carregando…", style = DipeTheme.typography.uiBodySmall)
      }
    } else {
      items(records, key = { it.id }) { record ->
        EditorialSurfaceCard(
          containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
          contentPadding = PaddingValues(DipeSpacing.md),
          modifier = Modifier.testTag("dev_build_record_${record.id}"),
        ) {
          Text(text = record.label, style = DipeTheme.typography.uiTitle)
          Text(
            text = "Estado: ${record.state}",
            style = DipeTheme.typography.uiBodySmall,
            color = MaterialTheme.colorScheme.secondary,
          )
          Text(text = record.description, style = DipeTheme.typography.uiBodySmall)
          if (record.source.isNotBlank()) {
            Text(
              text = "Fonte: ${record.source}",
              style = DipeTheme.typography.uiBodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
    item(key = "dev_builds_note") {
      Text(
        text =
          "O registro local de builds instalados neste aparelho foi adiado " +
            "para uma etapa futura e não é coletado nesta versão.",
        style = DipeTheme.typography.uiBodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
