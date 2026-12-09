package com.example.feature.dev.allo

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.LibronFontFamily
import com.example.core.designsystem.LocalDipeTypography
import com.example.core.designsystem.components.EditorialSectionHeader
import com.example.core.designsystem.components.EditorialSurfaceCard
import com.example.core.designsystem.components.HairlineDivider

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AlloSpecimenGalleryTab(
  state: AlloLabSessionState,
) {
  val mono = LocalDipeTypography.current.monoMetadata
  val active = state.activeConfig
  val exactAllo =
    remember(active.weight, active.opticalSize, active.roundness) {
      buildExactAlloFontFamily(active.weight, active.opticalSize, active.roundness)
    }

  Column(
    modifier = Modifier.fillMaxWidth().testTag("allo_tab_specimen"),
    verticalArrangement = Arrangement.spacedBy(DipeSpacing.xl),
  ) {
    // Editorial Specimen Opening Plate
    EditorialSurfaceCard(
      containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
      border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant),
      contentPadding = PaddingValues(DipeSpacing.lg),
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "ESPÉCIME EDITORIAL · ALLO VARIABLE v1.2.4",
            style = mono.copy(fontSize = 10.5.sp, letterSpacing = 0.8.sp),
            color = MaterialTheme.colorScheme.secondary,
          )
          Text(
            text = "SIL OFL-1.1",
            style = mono.copy(fontSize = 10.5.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Text(
          text = "Aa Bb Cc",
          style =
            TextStyle(
              fontFamily = exactAllo,
              fontWeight = FontWeight(active.weight),
              fontSize = 48.sp,
              lineHeight = 54.sp,
              letterSpacing = (-0.8).sp,
            ),
          color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
          text = "Pareamento com Libron Display: clareza estrutural para a biblioteca digital.",
          fontFamily = LibronFontFamily,
          fontSize = 17.sp,
          lineHeight = 24.sp,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = "Eixos ativos: ${active.formattedSummary()}",
          style = mono.copy(fontSize = 11.sp),
          color = MaterialTheme.colorScheme.secondary,
        )
      }
    }

    // Complete Glyph Inventory
    EditorialSectionHeader(
      title = "Inventário completo · Alfabeto, números, acentos e símbolos",
      showDivider = true,
    )

    EditorialSurfaceCard(
      containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
      border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
      contentPadding = PaddingValues(DipeSpacing.lg),
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.md)) {
        GalleryGlyphBlock(
          title = "CAIXA ALTA",
          content = "A B C D E F G H I J K L M N O P Q R S T U V W X Y Z",
          family = exactAllo,
          weight = FontWeight(active.weight),
          mono = mono,
        )
        HairlineDivider()
        GalleryGlyphBlock(
          title = "CAIXA BAIXA",
          content = "a b c d e f g h i j k l m n o p q r s t u v w x y z",
          family = exactAllo,
          weight = FontWeight(active.weight),
          mono = mono,
        )
        HairlineDivider()
        GalleryGlyphBlock(
          title = "ACENTUAÇÃO DO PORTUGUÊS",
          content = "Á À Â Ã É Ê Í Ó Ô Õ Ú Ü Ç · á à â ã é ê í ó ô õ ú ü ç",
          family = exactAllo,
          weight = FontWeight(active.weight),
          mono = mono,
        )
        HairlineDivider()
        GalleryGlyphBlock(
          title = "ALGARISMOS E PONTUAÇÃO",
          content = "0 1 2 3 4 5 6 7 8 9 · . , ; : ! ? — – … “ ” ‘ ’ ( ) [ ] { } / @ # % & * + - = ° º ª",
          family = exactAllo,
          weight = FontWeight(active.weight),
          mono = mono,
        )
      }
    }

    // Weight Cascade 100..900
    EditorialSectionHeader(
      title = "Cascata completa de pesos (wght 100–900)",
      showDivider = true,
    )

    EditorialSurfaceCard(
      containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
      contentPadding = PaddingValues(DipeSpacing.lg),
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm)) {
        (100..900 step 100).forEachIndexed { idx, wght ->
          val weightFamily =
            remember(wght, active.opticalSize, active.roundness) {
              buildExactAlloFontFamily(wght, active.opticalSize, active.roundness)
            }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(DipeSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "$wght",
              style = mono.copy(fontSize = 11.5.sp),
              color = MaterialTheme.colorScheme.secondary,
            )
            Text(
              text = "Biblioteca · Coleção · P. 184",
              style =
                TextStyle(
                  fontFamily = weightFamily,
                  fontWeight = FontWeight(wght),
                  fontSize = 17.sp,
                  lineHeight = 22.sp,
                ),
              color = MaterialTheme.colorScheme.onBackground,
            )
          }
          if (idx < 8) HairlineDivider()
        }
      }
    }

    // Short & long words across sizes
    EditorialSectionHeader(
      title = "Palavras curtas e longas em diferentes escalas",
      showDivider = true,
    )

    val wordScaleSpecs =
      listOf(
        11.5f to "11.5sp · Chip / Rótulo",
        14f to "14sp · UI Padrão",
        18f to "18sp · Subtítulo funcional",
        26f to "26sp · Cabeçalho",
        34f to "34sp · Display",
      )
    val galleryWords = listOf("ler", "capa", "nota", "edição", "biblioteca", "catalogação", "bibliográfico", "extraordinário")

    wordScaleSpecs.forEach { (sizeVal, caption) ->
      EditorialSurfaceCard(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        contentPadding = PaddingValues(DipeSpacing.md),
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
          Text(
            text = caption,
            style = mono.copy(fontSize = 10.5.sp),
            color = MaterialTheme.colorScheme.secondary,
          )
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
          ) {
            galleryWords.forEach { word ->
              Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
              ) {
                Text(
                  text = word,
                  style =
                    TextStyle(
                      fontFamily = exactAllo,
                      fontWeight = FontWeight(active.weight),
                      fontSize = sizeVal.sp,
                      lineHeight = (sizeVal * 1.25f).sp,
                    ),
                  color = MaterialTheme.colorScheme.onBackground,
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun GalleryGlyphBlock(
  title: String,
  content: String,
  family: androidx.compose.ui.text.font.FontFamily,
  weight: FontWeight,
  mono: TextStyle,
) {
  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(
      text = title,
      style = mono.copy(fontSize = 10.5.sp),
      color = MaterialTheme.colorScheme.secondary,
    )
    Text(
      text = content,
      style =
        TextStyle(
          fontFamily = family,
          fontWeight = weight,
          fontSize = 19.sp,
          lineHeight = 28.sp,
        ),
      color = MaterialTheme.colorScheme.onBackground,
    )
  }
}
