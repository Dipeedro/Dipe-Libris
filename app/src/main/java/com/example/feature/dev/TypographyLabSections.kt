package com.example.feature.dev

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.designsystem.DipeSpacing
import com.example.core.designsystem.DipeTheme
import com.example.core.designsystem.InterFontFamily
import com.example.core.designsystem.JetBrainsMonoFontFamily
import com.example.core.designsystem.LibronFontFamily
import com.example.core.designsystem.LocalDipeTypography
import com.example.core.designsystem.WindowWidthClass
import com.example.core.designsystem.components.BookCoverArtwork
import com.example.core.designsystem.components.EditorialSectionHeader
import com.example.core.designsystem.components.EditorialSurfaceCard
import com.example.core.designsystem.components.HairlineDivider

private const val STYLE_REFERENCE_SENTENCE =
  "Entre páginas, memórias e pequenas descobertas, cada livro constrói um universo próprio."

private const val TITLE_SHORT = "Os jardins secretos"
private const val TITLE_MEDIUM = "A biblioteca da meia-noite"
private const val TITLE_LONG = "Uma breve história de quase tudo aquilo que esquecemos"

private const val SYNOPSIS_PRIMARY_PARAGRAPH =
  "Em uma pequena cidade cercada por montanhas, uma antiga biblioteca guarda histórias que " +
    "parecem ter sido esquecidas pelo tempo. Entre cartas, fotografias e livros de procedência " +
    "desconhecida, uma jovem começa a descobrir que algumas histórias não terminam quando a " +
    "última página é virada."

private const val SYNOPSIS_RHYTHM_PARAGRAPH =
  "Nas estantes silenciosas do segundo andar, cada lombada trazia uma anotação a lápis deixada " +
    "por leitores anteriores."

private const val QUOTE_REFERENCE =
  "Há livros que não terminamos de ler. São eles que continuam lendo alguma coisa dentro de nós."

private const val TRIPLE_TITLE = "Os jardins secretos"
private const val TRIPLE_AUTHOR = "Mariana Costa"
private const val TRIPLE_META = "ROMANCE · 2024 · 320 PÁGINAS"
private const val TRIPLE_BLURB =
  "Uma história sobre memória, pertencimento e os lugares que carregamos conosco."

private val PORTUGUESE_TEST_WORDS =
  listOf(
    "extraordinário",
    "bibliográfico",
    "contemporâneo",
    "memória",
    "edição",
    "infância",
    "coração",
    "construção",
    "publicação",
  )

@Composable
internal fun LabSectionFourStyles() {
  val mono = LocalDipeTypography.current.monoMetadata
  val samples =
    listOf(
      QuadStyleSpec(
        tag = "lab_style_regular",
        label = "Libron Regular",
        spec = "400 · Normal · libron_regular.ttf",
        weight = FontWeight.Normal,
        style = FontStyle.Normal,
      ),
      QuadStyleSpec(
        tag = "lab_style_italic",
        label = "Libron Italic",
        spec = "400 · Itálico · libron_italic.ttf",
        weight = FontWeight.Normal,
        style = FontStyle.Italic,
      ),
      QuadStyleSpec(
        tag = "lab_style_bold",
        label = "Libron Bold",
        spec = "700 · Negrito · libron_bold.ttf",
        weight = FontWeight.Bold,
        style = FontStyle.Normal,
      ),
      QuadStyleSpec(
        tag = "lab_style_bold_italic",
        label = "Libron Bold Italic",
        spec = "700 · Negrito Itálico · libron_bold_italic.ttf",
        weight = FontWeight.Bold,
        style = FontStyle.Italic,
      ),
    )

  Column(
    modifier = Modifier.fillMaxWidth().testTag("lab_section_four_styles"),
    verticalArrangement = Arrangement.spacedBy(DipeSpacing.md),
  ) {
    EditorialSectionHeader(title = "A · Os quatro estilos oficiais da Libron", showDivider = true)
    samples.forEachIndexed { index, item ->
      Column(
        modifier = Modifier.fillMaxWidth().testTag(item.tag),
        verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = item.label,
            style = MaterialTheme.typography.labelLarge,
            fontFamily = InterFontFamily,
            color = MaterialTheme.colorScheme.secondary,
          )
          Text(
            text = item.spec,
            style = mono.copy(fontSize = 11.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Text(
          text = STYLE_REFERENCE_SENTENCE,
          style =
            TextStyle(
              fontFamily = LibronFontFamily,
              fontWeight = item.weight,
              fontStyle = item.style,
              fontSize = 19.sp,
              lineHeight = 27.sp,
            ),
          color = MaterialTheme.colorScheme.onBackground,
        )
      }
      if (index < samples.lastIndex) {
        HairlineDivider()
      }
    }
  }
}

@Composable
internal fun LabSectionEditorialTitles(widthClass: WindowWidthClass) {
  val mono = LocalDipeTypography.current.monoMetadata
  val sizes =
    listOf(
      Triple("28sp / 34sp", 28.sp, 34.sp),
      Triple("32sp / 38sp", 32.sp, 38.sp),
      Triple("36sp / 43sp", 36.sp, 43.sp),
    )
  val titles =
    listOf(
      "Título curto" to TITLE_SHORT,
      "Título médio" to TITLE_MEDIUM,
      "Título longo" to TITLE_LONG,
    )

  Column(
    modifier = Modifier.fillMaxWidth().testTag("lab_section_titles"),
    verticalArrangement = Arrangement.spacedBy(DipeSpacing.md),
  ) {
    EditorialSectionHeader(title = "B · Títulos editoriais (28sp, 32sp, 36sp)", showDivider = true)

    // Referência visual de proporção capa x título
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(DipeSpacing.md),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      val coverRefWidth = if (widthClass == WindowWidthClass.COMPACT) 84.dp else 104.dp
      BookCoverArtwork(
        title = TITLE_MEDIUM,
        author = TRIPLE_AUTHOR,
        isFavorite = false,
        coverUri = null,
        widthHintDp = coverRefWidth,
        modifier = Modifier.width(coverRefWidth),
      )
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
      ) {
        Text(
          text = "PROPORÇÃO EM RELAÇÃO À CAPA",
          style = mono.copy(fontSize = 10.5.sp),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = TITLE_MEDIUM,
          style =
            TextStyle(
              fontFamily = LibronFontFamily,
              fontWeight = FontWeight.Normal,
              fontStyle = FontStyle.Normal,
              fontSize = 32.sp,
              lineHeight = 37.sp,
              letterSpacing = (-0.4).sp,
            ),
          color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
          text = "Amostra comparativa (32sp) ao lado da proporção 2:3 de capa.",
          style = MaterialTheme.typography.bodySmall,
          fontFamily = InterFontFamily,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    HairlineDivider()

    sizes.forEachIndexed { sizeIdx, (specLabel, fontSize, lineHeight) ->
      Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm)) {
        Text(
          text = "ESCALA ${specLabel.uppercase()} · LIBRON REGULAR",
          style = mono.copy(fontSize = 11.sp),
          color = MaterialTheme.colorScheme.secondary,
        )
        titles.forEach { (kindLabel, titleText) ->
          Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = kindLabel,
              style = MaterialTheme.typography.labelSmall,
              fontFamily = InterFontFamily,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = titleText,
              style =
                TextStyle(
                  fontFamily = LibronFontFamily,
                  fontWeight = FontWeight.Normal,
                  fontStyle = FontStyle.Normal,
                  fontSize = fontSize,
                  lineHeight = lineHeight,
                  letterSpacing = (-0.35).sp,
                ),
              color = MaterialTheme.colorScheme.onBackground,
            )
          }
        }
      }
      if (sizeIdx < sizes.lastIndex) {
        HairlineDivider()
      }
    }
  }
}

@Composable
internal fun LabSectionSynopses() {
  val mono = LocalDipeTypography.current.monoMetadata
  val scaleSpecs =
    listOf(
      Triple("15sp · entrelinha 23sp (1.53×)", 15.sp, 23.sp),
      Triple("16sp · entrelinha 26sp (1.63× · base A1)", 16.sp, 26.sp),
      Triple("17sp · entrelinha 27sp (1.59×)", 17.sp, 27.sp),
      Triple("18sp · entrelinha 29sp (1.61×)", 18.sp, 29.sp),
    )

  Column(
    modifier = Modifier.fillMaxWidth().testTag("lab_section_synopses"),
    verticalArrangement = Arrangement.spacedBy(DipeSpacing.md),
  ) {
    EditorialSectionHeader(title = "C · Sinopses e leitura prolongada", showDivider = true)
    Text(
      text = "Texto corrido direto sobre a superfície do tema, sem cartões ou caixas.",
      style = MaterialTheme.typography.bodySmall,
      fontFamily = InterFontFamily,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    scaleSpecs.forEachIndexed { index, (label, size, lineHeight) ->
      Column(
        modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(DipeSpacing.compact),
      ) {
        Text(
          text = label,
          style = mono.copy(fontSize = 11.sp),
          color = MaterialTheme.colorScheme.secondary,
        )
        Text(
          text = SYNOPSIS_PRIMARY_PARAGRAPH,
          style =
            TextStyle(
              fontFamily = LibronFontFamily,
              fontWeight = FontWeight.Normal,
              fontStyle = FontStyle.Normal,
              fontSize = size,
              lineHeight = lineHeight,
              letterSpacing = 0.05.sp,
            ),
          color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
          text = SYNOPSIS_RHYTHM_PARAGRAPH,
          style =
            TextStyle(
              fontFamily = LibronFontFamily,
              fontWeight = FontWeight.Normal,
              fontStyle = FontStyle.Normal,
              fontSize = size,
              lineHeight = lineHeight,
              letterSpacing = 0.05.sp,
            ),
          color = MaterialTheme.colorScheme.onBackground,
        )
      }
      if (index < scaleSpecs.lastIndex) {
        HairlineDivider()
      }
    }
  }
}

@Composable
internal fun LabSectionQuotes() {
  val mono = LocalDipeTypography.current.monoMetadata

  Column(
    modifier = Modifier.fillMaxWidth().testTag("lab_section_quotes"),
    verticalArrangement = Arrangement.spacedBy(DipeSpacing.md),
  ) {
    EditorialSectionHeader(title = "D · Citações e reflexões", showDivider = true)

    QuoteSpecimenRow(
      caption = "Alternativa 1 · Libron Regular (17sp / 27sp)",
      captionMono = mono,
      weight = FontWeight.Normal,
      style = FontStyle.Normal,
    )
    HairlineDivider()
    QuoteSpecimenRow(
      caption = "Alternativa 2 · Libron Italic (17sp / 27sp)",
      captionMono = mono,
      weight = FontWeight.Normal,
      style = FontStyle.Italic,
    )
    HairlineDivider()
    QuoteSpecimenRow(
      caption = "Alternativa 3 · Libron Bold (17sp / 27sp)",
      captionMono = mono,
      weight = FontWeight.Bold,
      style = FontStyle.Normal,
    )
    HairlineDivider()

    // Alternativa 4: Libron com detalhe editorial em Inter
    Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
      Text(
        text = "Alternativa 4 · Libron Italic + detalhe editorial em Inter",
        style = mono.copy(fontSize = 11.sp),
        color = MaterialTheme.colorScheme.secondary,
      )
      Row(modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth().height(IntrinsicSize.Min)) {
        Box(
          modifier =
            Modifier.width(2.5.dp)
              .fillMaxHeight()
              .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.72f))
        )
        Spacer(modifier = Modifier.width(DipeSpacing.md))
        Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm)) {
          Text(
            text = QUOTE_REFERENCE,
            style = DipeTheme.typography.editorial.quoteExcerpt,
            color = MaterialTheme.colorScheme.onBackground,
          )
          Text(
            text = "Reflexão de leitura · p. 142 · Edição comentada",
            style = MaterialTheme.typography.bodySmall,
            fontFamily = InterFontFamily,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
private fun QuoteSpecimenRow(
  caption: String,
  captionMono: TextStyle,
  weight: FontWeight,
  style: FontStyle,
) {
  Column(
    modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
  ) {
    Text(
      text = caption,
      style = captionMono.copy(fontSize = 11.sp),
      color = MaterialTheme.colorScheme.secondary,
    )
    Text(
      text = QUOTE_REFERENCE,
      style =
        TextStyle(
          fontFamily = LibronFontFamily,
          fontWeight = weight,
          fontStyle = style,
          fontSize = 17.sp,
          lineHeight = 27.sp,
          letterSpacing = 0.05.sp,
        ),
      color = MaterialTheme.colorScheme.onBackground,
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LabSectionPortugueseGlyphs() {
  val mono = LocalDipeTypography.current.monoMetadata
  Column(
    modifier = Modifier.fillMaxWidth().testTag("lab_section_portuguese"),
    verticalArrangement = Arrangement.spacedBy(DipeSpacing.md),
  ) {
    EditorialSectionHeader(title = "E · Caracteres e ortografia portuguesa", showDivider = true)

    Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
      Text(
        text = "CAIXA ALTA E CAIXA BAIXA ACENTUADA (LIBRON REGULAR)",
        style = mono.copy(fontSize = 11.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = "Á À Â Ã É Ê Í Ó Ô Õ Ú Ü Ç",
        style =
          TextStyle(
            fontFamily = LibronFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 21.sp,
            lineHeight = 30.sp,
          ),
        color = MaterialTheme.colorScheme.onBackground,
      )
      Text(
        text = "á à â ã é ê í ó ô õ ú ü ç",
        style =
          TextStyle(
            fontFamily = LibronFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 21.sp,
            lineHeight = 30.sp,
          ),
        color = MaterialTheme.colorScheme.onBackground,
      )
    }

    HairlineDivider()

    Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
      Text(
        text = "PONTUAÇÃO EDITORIAL E SÍMBOLOS",
        style = mono.copy(fontSize = 11.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text =
          "“aspas tipográficas”, ‘aspas simples’, travessão —, meia-risca –, reticências… e símbolos como º, ª e °.",
        style = DipeTheme.typography.editorial.synopsisBody.copy(fontSize = 17.sp, lineHeight = 27.sp),
        color = MaterialTheme.colorScheme.onBackground,
      )
    }

    HairlineDivider()

    Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm)) {
      Text(
        text = "PALAVRAS-CHAVE EM REGULAR E ITÁLICO",
        style = mono.copy(fontSize = 11.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(DipeSpacing.md),
        verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
      ) {
        PORTUGUESE_TEST_WORDS.forEach { word ->
          Row(horizontalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
            Text(
              text = word,
              style =
                TextStyle(
                  fontFamily = LibronFontFamily,
                  fontWeight = FontWeight.Normal,
                  fontStyle = FontStyle.Normal,
                  fontSize = 17.sp,
                  lineHeight = 24.sp,
                ),
              color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
              text = word,
              style =
                TextStyle(
                  fontFamily = LibronFontFamily,
                  fontWeight = FontWeight.Normal,
                  fontStyle = FontStyle.Italic,
                  fontSize = 17.sp,
                  lineHeight = 24.sp,
                ),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}

@Composable
internal fun LabSectionTripleCombinationAndMatrix(widthClass: WindowWidthClass) {
  val mono = LocalDipeTypography.current.monoMetadata
  val compact = widthClass == WindowWidthClass.COMPACT

  Column(
    modifier = Modifier.fillMaxWidth().testTag("lab_section_triple_matrix"),
    verticalArrangement = Arrangement.spacedBy(DipeSpacing.lg),
  ) {
    EditorialSectionHeader(
      title = "F · Combinação Libron + Inter + JetBrains Mono",
      showDivider = true,
    )

    // Composição completa 1: Capa + Título Libron 32sp dominando + Autor Inter + Meta Mono + Blurb Libron
    EditorialSurfaceCard(
      containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
      contentPadding = PaddingValues(DipeSpacing.lg),
    ) {
      Text(
        text = "COMPOSIÇÃO A · HIERARQUIA EDITORIAL DOMINANTE (LIBRON 32SP + INTER + MONO)",
        style = mono.copy(fontSize = 10.5.sp),
        color = MaterialTheme.colorScheme.secondary,
      )
      Spacer(modifier = Modifier.height(DipeSpacing.md))

      if (compact) {
        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(DipeSpacing.md),
        ) {
          CompositionPrimaryCoverHeader(coverWidth = 104.dp)
          CompositionPrimaryProseBlock(mono = mono)
        }
      } else {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(DipeSpacing.lg),
          verticalAlignment = Alignment.Top,
        ) {
          BookCoverArtwork(
            title = TRIPLE_TITLE,
            author = TRIPLE_AUTHOR,
            isFavorite = true,
            coverUri = null,
            elevated = true,
            widthHintDp = 124.dp,
            modifier = Modifier.width(124.dp),
          )
          Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(DipeSpacing.sm),
          ) {
            CompositionPrimaryTextBlock(mono = mono)
            CompositionPrimaryProseBlock(mono = mono)
          }
        }
      }
    }

    // Composição completa 2: Hierarquia alternativa (Libron 28sp Bold + Subtítulo Libron Italic + Seção Inter)
    EditorialSurfaceCard(
      containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
      border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
      contentPadding = PaddingValues(DipeSpacing.lg),
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.compact)) {
        Text(
          text = "COMPOSIÇÃO B · HIERARQUIA CONDENSADA (LIBRON 28SP BOLD + CABEÇALHO INTER)",
          style = mono.copy(fontSize = 10.5.sp),
          color = MaterialTheme.colorScheme.secondary,
        )
        Text(
          text = TRIPLE_META,
          style = mono.copy(fontSize = 11.sp, letterSpacing = 0.9.sp),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = TRIPLE_TITLE,
          style =
            TextStyle(
              fontFamily = LibronFontFamily,
              fontWeight = FontWeight.Bold,
              fontStyle = FontStyle.Normal,
              fontSize = 28.sp,
              lineHeight = 33.sp,
              letterSpacing = (-0.3).sp,
            ),
          color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
          text = "Edição comentada com prefácio e caderno de notas",
          style = DipeTheme.typography.editorial.workSubtitle,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = TRIPLE_AUTHOR,
          style =
            TextStyle(
              fontFamily = InterFontFamily,
              fontWeight = FontWeight.Medium,
              fontSize = 14.5.sp,
              lineHeight = 20.sp,
            ),
          color = MaterialTheme.colorScheme.onSurface,
        )
        HairlineDivider()
        Text(
          text = "SINOPSE",
          style =
            TextStyle(
              fontFamily = InterFontFamily,
              fontWeight = FontWeight.SemiBold,
              fontSize = 11.5.sp,
              lineHeight = 16.sp,
              letterSpacing = 1.1.sp,
            ),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = TRIPLE_BLURB,
          style =
            TextStyle(
              fontFamily = LibronFontFamily,
              fontWeight = FontWeight.Normal,
              fontSize = 15.5.sp,
              lineHeight = 25.sp,
            ),
          color = MaterialTheme.colorScheme.onBackground,
        )
        // Amostra visual de pílula funcional em Inter (não interativa para evitar affordance morto)
        Surface(
          shape = CircleShape,
          color = MaterialTheme.colorScheme.primary,
          modifier = Modifier.padding(top = DipeSpacing.xs),
        ) {
          Text(
            text = "Amostra visual de ação · Inter 13sp",
            style =
              TextStyle(
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                lineHeight = 18.sp,
              ),
            color = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.padding(horizontal = DipeSpacing.md, vertical = DipeSpacing.sm),
          )
        }
      }
    }

    // Matriz comparativa da Seção 7
    EditorialSectionHeader(title = "G · Matriz comparativa por papel editorial", showDivider = true)
    LabComparisonMatrix(mono = mono)
  }
}

@Composable
private fun CompositionPrimaryCoverHeader(coverWidth: Dp) {
  val mono = LocalDipeTypography.current.monoMetadata
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(DipeSpacing.md),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    BookCoverArtwork(
      title = TRIPLE_TITLE,
      author = TRIPLE_AUTHOR,
      isFavorite = true,
      coverUri = null,
      elevated = true,
      widthHintDp = coverWidth,
      modifier = Modifier.width(coverWidth),
    )
    Column(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs),
    ) {
      CompositionPrimaryTextBlock(mono = mono)
    }
  }
}

@Composable
private fun CompositionPrimaryTextBlock(mono: TextStyle) {
  Text(
    text = TRIPLE_TITLE,
    style =
      TextStyle(
        fontFamily = LibronFontFamily,
        fontWeight = FontWeight.Normal,
        fontStyle = FontStyle.Normal,
        fontSize = 32.sp,
        lineHeight = 37.sp,
        letterSpacing = (-0.4).sp,
      ),
    color = MaterialTheme.colorScheme.onBackground,
  )
  Text(
    text = TRIPLE_AUTHOR,
    style =
      TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 15.5.sp,
        lineHeight = 21.sp,
      ),
    color = MaterialTheme.colorScheme.onSurface,
  )
  Text(
    text = TRIPLE_META,
    style = mono.copy(fontSize = 11.sp, letterSpacing = 0.8.sp),
    color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
}

@Composable
private fun CompositionPrimaryProseBlock(mono: TextStyle) {
  HairlineDivider()
  Text(
    text = "SINOPSE · LIBRON 16SP",
    style = mono.copy(fontSize = 10.5.sp, letterSpacing = 0.8.sp),
    color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
  Text(
    text = TRIPLE_BLURB,
    style = DipeTheme.typography.editorial.synopsisBody,
    color = MaterialTheme.colorScheme.onBackground,
  )
}

@Composable
private fun LabComparisonMatrix(mono: TextStyle) {
  val rows =
    listOf(
      MatrixEntry(
        role = "Título principal do livro",
        candidate = "Libron",
        samplePrimary = "Os jardins secretos",
        primaryStyle = DipeTheme.typography.editorial.workTitle.copy(fontSize = 24.sp, lineHeight = 29.sp),
      ),
      MatrixEntry(
        role = "Subtítulo",
        candidate = "Libron Italic vs Inter",
        samplePrimary = "Edição comemorativa revista e ampliada (Libron Italic)",
        primaryStyle = DipeTheme.typography.editorial.workSubtitle,
        sampleSecondary = "Edição comemorativa revista e ampliada (Inter 15sp)",
        secondaryStyle =
          TextStyle(
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 15.sp,
            lineHeight = 21.sp,
          ),
      ),
      MatrixEntry(
        role = "Autor",
        candidate = "Inter",
        samplePrimary = "Mariana Costa · Organização de Carlos Drummond",
        primaryStyle =
          TextStyle(
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 15.sp,
            lineHeight = 21.sp,
          ),
      ),
      MatrixEntry(
        role = "Cabeçalho de seção",
        candidate = "Libron Bold vs Inter",
        samplePrimary = "Notas e caderno de leitura (Libron Bold 18sp)",
        primaryStyle = DipeTheme.typography.editorial.sectionHeading,
        sampleSecondary = "NOTAS E CADERNO DE LEITURA (Inter 12sp)",
        secondaryStyle =
          TextStyle(
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            letterSpacing = 0.9.sp,
          ),
      ),
      MatrixEntry(
        role = "Sinopse",
        candidate = "Libron Regular",
        samplePrimary =
          "Entre cartas antigas e capítulos sem assinatura, a memória ganha contorno no papel.",
        primaryStyle = DipeTheme.typography.editorial.synopsisBody,
      ),
      MatrixEntry(
        role = "Citação",
        candidate = "Libron Italic vs Regular",
        samplePrimary = "“Há livros que não terminamos de ler.” (Libron Italic)",
        primaryStyle = DipeTheme.typography.editorial.quoteExcerpt,
        sampleSecondary = "“Há livros que não terminamos de ler.” (Libron Regular)",
        secondaryStyle =
          DipeTheme.typography.editorial.quoteExcerpt.copy(fontStyle = FontStyle.Normal),
      ),
      MatrixEntry(
        role = "Reflexão do diário",
        candidate = "Libron Regular",
        samplePrimary =
          "Releitura lenta no fim da tarde: o ritmo dos diálogos soa mais contido agora.",
        primaryStyle = DipeTheme.typography.editorial.reflectionBody,
      ),
      MatrixEntry(
        role = "Metadados",
        candidate = "JetBrains Mono",
        samplePrimary = "ISBN 978-85-359-0277-4 · 2024 · 320 PÁGINAS",
        primaryStyle = mono,
      ),
      MatrixEntry(
        role = "Botões e navegação",
        candidate = "Inter",
        samplePrimary = "Atualizar progresso · Abrir diário · Pausar leitura",
        primaryStyle =
          TextStyle(
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 13.5.sp,
            lineHeight = 18.sp,
          ),
      ),
    )

  Column(
    modifier = Modifier.fillMaxWidth().testTag("lab_comparison_matrix"),
    verticalArrangement = Arrangement.spacedBy(DipeSpacing.md),
  ) {
    rows.forEachIndexed { idx, entry ->
      Column(verticalArrangement = Arrangement.spacedBy(DipeSpacing.xs)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = entry.role,
            style = MaterialTheme.typography.labelLarge,
            fontFamily = InterFontFamily,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = entry.candidate,
            style = mono.copy(fontSize = 11.sp),
            color = MaterialTheme.colorScheme.secondary,
          )
        }
        Text(
          text = entry.samplePrimary,
          style = entry.primaryStyle,
          color = MaterialTheme.colorScheme.onBackground,
        )
        if (entry.sampleSecondary != null && entry.secondaryStyle != null) {
          Text(
            text = entry.sampleSecondary,
            style = entry.secondaryStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      if (idx < rows.lastIndex) {
        HairlineDivider()
      }
    }
  }
}

private data class QuadStyleSpec(
  val tag: String,
  val label: String,
  val spec: String,
  val weight: FontWeight,
  val style: FontStyle,
)

private data class MatrixEntry(
  val role: String,
  val candidate: String,
  val samplePrimary: String,
  val primaryStyle: TextStyle,
  val sampleSecondary: String? = null,
  val secondaryStyle: TextStyle? = null,
)
