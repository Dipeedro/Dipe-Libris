package com.example.feature.devmode

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import com.example.core.data.repository.AuthorDiagnosticExport
import com.example.core.data.repository.AuthorDiagnosticExporter
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.WindowWidthClass
import com.example.core.designsystem.components.EditorialSurfaceCard

private sealed interface AuthorDiagnosticUiState {
  data object Loading : AuthorDiagnosticUiState
  data class Ready(val export: AuthorDiagnosticExport) : AuthorDiagnosticUiState
  data class Error(val message: String) : AuthorDiagnosticUiState
}

/**
 * Temporary Dev Mode entry for the Machado / Rowling investigation.
 * Loading is read-only; copying happens only from the explicit action below
 * and only after the complete diagnostic has been built successfully.
 */
@Composable
fun DevAuthorDiagnosticScreen(
  widthClass: WindowWidthClass,
  onNavigateBack: () -> Unit,
  exporter: AuthorDiagnosticExporter?,
) {
  val clipboard = LocalClipboardManager.current
  var copied by remember { mutableStateOf(false) }
  val state by produceState<AuthorDiagnosticUiState>(
    initialValue = AuthorDiagnosticUiState.Loading,
    exporter,
  ) {
    value = if (exporter == null) {
      AuthorDiagnosticUiState.Error("Exportador diagnóstico indisponível neste build.")
    } else {
      try {
        AuthorDiagnosticUiState.Ready(exporter.load())
      } catch (t: Throwable) {
        AuthorDiagnosticUiState.Error(
          "Não foi possível gerar o diagnóstico completo. Nada foi copiado.",
        )
      }
    }
  }

  DevScaffold(widthClass, "Diagnóstico de autores", onNavigateBack) {
    item(key = "dev_author_diagnostic_intro") {
      Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm)) {
        Text(
          text = "Recurso temporário e somente leitura.",
          style = DipeTheme.typography.uiTitle,
        )
        Text(
          text =
            "Consulta Machado de Assis e J. K. Rowling por nome normalizado exato " +
              "e mostra todas as correspondências, inclusive duplicatas. " +
              "Nenhum registro é selecionado automaticamente.",
          style = DipeTheme.typography.uiBodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    when (val current = state) {
      AuthorDiagnosticUiState.Loading -> {
        item(key = "dev_author_diagnostic_loading") {
          Text(
            text = "Consultando o banco local…",
            style = DipeTheme.typography.uiBodySmall,
            modifier = Modifier.testTag("dev_author_diagnostic_loading"),
          )
        }
      }
      is AuthorDiagnosticUiState.Error -> {
        item(key = "dev_author_diagnostic_error") {
          Text(
            text = current.message,
            style = DipeTheme.typography.uiBodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("dev_author_diagnostic_error"),
          )
        }
      }
      is AuthorDiagnosticUiState.Ready -> {
        current.export.previews.forEach { preview ->
          item(key = "dev_author_diagnostic_${preview.normalizedName}") {
            EditorialSurfaceCard(
              containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
              contentPadding = PaddingValues(DipeSpacing.md),
              modifier = Modifier.testTag(
                "dev_author_diagnostic_preview_${preview.normalizedName.replace(' ', '_')}",
              ),
            ) {
              Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
                Text(text = preview.requestedName, style = DipeTheme.typography.uiTitle)
                Text(
                  text = "${preview.matchCount} correspondência(s) para \"${preview.normalizedName}\"",
                  style = DipeTheme.typography.uiBodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (preview.matches.isEmpty()) {
                  Text(
                    text = "Nenhum registro encontrado.",
                    style = DipeTheme.typography.uiBodySmall,
                  )
                } else {
                  preview.matches.forEach { match ->
                    Text(
                      text =
                        "#${match.localId} · ${match.storedName} · " +
                          "${match.identityState ?: "estado ausente"} · " +
                          "${match.workLinkCount} vínculo(s) com obras",
                      style = DipeTheme.typography.uiBodySmall,
                    )
                  }
                }
              }
            }
          }
        }
        item(key = "dev_author_diagnostic_copy") {
          Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
            TextButton(
              onClick = {
                clipboard.setText(AnnotatedString(current.export.json))
                copied = true
              },
              modifier = Modifier.testTag("dev_author_diagnostic_copy"),
            ) {
              Text(text = "Copiar diagnóstico sanitizado")
            }
            if (copied) {
              Text(
                text = "Diagnóstico copiado.",
                style = DipeTheme.typography.uiBodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("dev_author_diagnostic_copied"),
              )
            }
          }
        }
      }
    }
  }
}
