package com.example.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.DipeSpacing
import com.example.core.model.AppThemeMode
import kotlin.math.roundToInt

/**
 * Isolated Stage 1B.2 validation harness for inspecting [CinematicBook3dStage] across camera
 * angles, page thicknesses, cover styles, back artwork families, and reading themes.
 *
 * Uses explicit buttons/chips instead of gesture drag or animations; not wired into Book Detail
 * or navigation.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CinematicBook3dStageHarness(
  modifier: Modifier = Modifier,
  samplePhotoCoverUri: String? = null,
) {
  val posePresets = remember {
    listOf(
      "0° / 0°" to BookStage3dPose(0f, 0f),
      "-28° / +15°" to BookStage3dPose(-28f, 15f),
      "+35° / -15°" to BookStage3dPose(35f, -15f),
      "88° / +8°" to BookStage3dPose(88f, 8f),
      "90° / 0°" to BookStage3dPose(90f, 0f),
      "92° / +8°" to BookStage3dPose(92f, 8f),
      "180° / 0°" to BookStage3dPose(180f, 0f),
      "270° / 0°" to BookStage3dPose(270f, 0f),
      "360° / 0°" to BookStage3dPose(360f, 0f),
    )
  }
  val pagePresets = remember {
    listOf(
      "60p" to 60,
      "250p" to 250,
      "600p" to 600,
      "950p" to 950,
      "null" to null,
    )
  }
  val editionSeeds = remember {
    listOf(
      "Edição A" to "seed_geometric_classic",
      "Edição B" to "seed_celestial_nocturne",
      "Edição C" to "seed_botanical_press",
    )
  }
  val themeOptions = remember {
    listOf(
      "Paper" to AppThemeMode.PAPER,
      "Sepia" to AppThemeMode.SEPIA,
      "Ink" to AppThemeMode.INK,
    )
  }

  var poseIndex by remember { mutableStateOf(1) }
  var pageIndex by remember { mutableStateOf(2) }
  var usePhotoCover by remember { mutableStateOf(samplePhotoCoverUri != null) }
  var editionIndex by remember { mutableStateOf(0) }
  var themeIndex by remember { mutableStateOf(0) }
  var metrics by remember { mutableStateOf<BookStage3dMetrics?>(null) }

  val activePose = posePresets[poseIndex].second
  val activePages = pagePresets[pageIndex].second
  val activeSeed = editionSeeds[editionIndex].second
  val activeTheme = themeOptions[themeIndex].second

  DipeLibrisTheme(themeMode = activeTheme) {
    Column(
      modifier =
        modifier
          .fillMaxWidth()
          .background(MaterialTheme.colorScheme.background)
          .verticalScroll(rememberScrollState())
          .padding(DipeSpacing.md),
      verticalArrangement = Arrangement.spacedBy(DipeSpacing.compact),
    ) {
      Surface(
        tonalElevation = 0.dp,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().height(320.dp),
      ) {
        Box(
          modifier = Modifier.fillMaxSize(),
          contentAlignment = Alignment.Center,
        ) {
          CinematicBook3dStage(
            title = "Grande Sertão: Veredas",
            author = "João Guimarães Rosa",
            coverUri = if (usePhotoCover) samplePhotoCoverUri else null,
            publisherText = "Companhia das Letras",
            publicationYear = 1956,
            totalPages = activePages,
            isFavorite = true,
            pose = activePose,
            coverWidthDp = 152.dp,
            backArtworkKey = activeSeed,
            modifier = Modifier.fillMaxSize(),
            testTag = "cinematic_book_3d_stage",
            onMetricsUpdated = { metrics = it },
          )
        }
      }

      val m = metrics
      Text(
        text =
          if (m == null) {
            "Calculando projeção 3D…"
          } else {
            "yaw=${m.pose.normalizedYawDeg.roundToInt()}° | pitch=${m.pose.clampedPitchDeg.roundToInt()}° | " +
              "espessura=${m.thicknessPx.roundToInt()}px | faces=${m.visibleFaceRoles.size} | " +
              "contracapa=${m.backArtworkFamily.name}"
          },
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("harness_metrics_summary"),
      )

      Text(
        text = "Ângulos (yaw / pitch)",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
      ) {
        posePresets.forEachIndexed { idx, (label, _) ->
          FilterChip(
            selected = idx == poseIndex,
            onClick = { poseIndex = idx },
            label = { Text(label) },
            modifier = Modifier.testTag("harness_pose_$idx"),
          )
        }
      }

      Text(
        text = "Páginas & Espessura",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
      ) {
        pagePresets.forEachIndexed { idx, (label, _) ->
          FilterChip(
            selected = idx == pageIndex,
            onClick = { pageIndex = idx },
            label = { Text(label) },
            modifier = Modifier.testTag("harness_pages_$label"),
          )
        }
      }

      Text(
        text = "Aparência, Contracapa & Tema",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
      ) {
        FilterChip(
          selected = !usePhotoCover,
          onClick = { usePhotoCover = false },
          label = { Text("Tipográfica") },
          modifier = Modifier.testTag("harness_cover_typographic"),
        )
        if (samplePhotoCoverUri != null) {
          FilterChip(
            selected = usePhotoCover,
            onClick = { usePhotoCover = true },
            label = { Text("Foto") },
            modifier = Modifier.testTag("harness_cover_photo"),
          )
        }
        editionSeeds.forEachIndexed { idx, (label, _) ->
          FilterChip(
            selected = idx == editionIndex,
            onClick = { editionIndex = idx },
            label = { Text(label) },
            modifier = Modifier.testTag("harness_edition_$idx"),
          )
        }
        themeOptions.forEachIndexed { idx, (label, _) ->
          FilterChip(
            selected = idx == themeIndex,
            onClick = { themeIndex = idx },
            label = { Text(label) },
            modifier = Modifier.testTag("harness_theme_${label.lowercase()}"),
          )
        }
      }
    }
  }
}

@Preview(showBackground = true)
@Composable
private fun CinematicBook3dStagePaperFrontSpinePreview() {
  DipeLibrisTheme(themeMode = AppThemeMode.PAPER) {
    Box(modifier = Modifier.fillMaxWidth().height(320.dp)) {
      CinematicBook3dStage(
        title = "Dom Casmurro",
        author = "Machado de Assis",
        publisherText = "Principis",
        publicationYear = 1899,
        totalPages = 380,
        isFavorite = true,
        pose = BookStage3dPose(-28f, 15f),
        modifier = Modifier.fillMaxSize(),
      )
    }
  }
}

@Preview(showBackground = true)
@Composable
private fun CinematicBook3dStageSepiaForeEdgePreview() {
  DipeLibrisTheme(themeMode = AppThemeMode.SEPIA) {
    Box(modifier = Modifier.fillMaxWidth().height(320.dp)) {
      CinematicBook3dStage(
        title = "Memórias Póstumas de Brás Cubas",
        author = "Machado de Assis",
        publisherText = "Antofágica",
        publicationYear = 1881,
        totalPages = 620,
        isFavorite = false,
        pose = BookStage3dPose(35f, -15f),
        modifier = Modifier.fillMaxSize(),
      )
    }
  }
}

@Preview(showBackground = true)
@Composable
private fun CinematicBook3dStageInkBackPreview() {
  DipeLibrisTheme(themeMode = AppThemeMode.INK) {
    Box(modifier = Modifier.fillMaxWidth().height(320.dp)) {
      CinematicBook3dStage(
        title = "A Hora da Estrela",
        author = "Clarice Lispector",
        publisherText = "Rocco",
        publicationYear = 1977,
        totalPages = 96,
        isFavorite = true,
        pose = BookStage3dPose(180f, 0f),
        modifier = Modifier.fillMaxSize(),
      )
    }
  }
}

@Preview(showBackground = true)
@Composable
private fun CinematicBook3dStageHarnessPreview() {
  CinematicBook3dStageHarness()
}
