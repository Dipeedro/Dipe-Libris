package com.example.feature.dev.allo

import androidx.compose.runtime.Immutable
import com.example.core.model.AppThemeMode

/**
 * Axis configuration for experimental Allo variable font evaluation.
 *
 * Supported hardware axes of `allo_variable.ttf`:
 * - `wght`: 100..900 (default 400)
 * - `opsz`: 9f..32f (default 14f)
 * - `ROND`: 0f..100f (default 50f)
 */
@Immutable
data class AlloAxisConfig(
  val weight: Int = 400,
  val opticalSize: Float = 14f,
  val roundness: Float = 50f,
) {
  fun normalized(): AlloAxisConfig =
    copy(
      weight = weight.coerceIn(MIN_WEIGHT, MAX_WEIGHT),
      opticalSize = ((opticalSize.coerceIn(MIN_OPSZ, MAX_OPSZ) * 2f).toInt() / 2f),
      roundness = roundness.coerceIn(MIN_ROND, MAX_ROND).toInt().toFloat(),
    )

  fun formattedSummary(): String =
    "wght $weight · opsz ${formatOpsz(opticalSize)} · ROND ${roundness.toInt()}"

  companion object {
    const val MIN_WEIGHT = 100
    const val MAX_WEIGHT = 900
    const val MIN_OPSZ = 9f
    const val MAX_OPSZ = 32f
    const val MIN_ROND = 0f
    const val MAX_ROND = 100f

    val Default = AlloAxisConfig(weight = 400, opticalSize = 14f, roundness = 50f)

    fun formatOpsz(value: Float): String =
      if (value % 1f == 0f) value.toInt().toString() else String.format(java.util.Locale.US, "%.1f", value)
  }
}

enum class AlloComparisonSlot(val label: String) {
  A("Config A"),
  B("Config B"),
}

enum class AlloCompareViewMode(val label: String) {
  CURRENT_INTER("A · Classic (Inter)"),
  EXPERIMENTAL_ALLO("B · Classic + Allo"),
  SIDE_BY_SIDE("Lado a lado (A | B)"),
}

enum class AlloLabTab(
  val shortLabel: String,
  val title: String,
) {
  STUDIO("Estúdio", "Estúdio Variável Allo"),
  COMPARE("Inter vs Allo", "Comparação A/B · Inter vs Allo"),
  COMPONENTS("Componentes", "Laboratório de Componentes"),
  SCREENS("Telas", "Previews de Telas Completas"),
  READING("Leitura & A11y", "Legibilidade, Temas e Acessibilidade"),
  SPECIMEN("Galeria", "Galeria Tipográfica · Allo"),
}

enum class AlloComponentCategory(val label: String) {
  ALL("Todas"),
  BUTTONS("Botões e ações"),
  NAVIGATION("Navegação"),
  PILLS("Pills e filtros"),
  FIELDS("Campos e busca"),
  DIALOGS("Diálogos e sheets"),
  FUNCTIONAL("Textos funcionais"),
}

enum class AlloScreenPreviewTarget(val label: String) {
  HOME("Início"),
  LIBRARY("Biblioteca"),
  BOOK_DETAIL("Detalhes"),
  SEARCH("Busca"),
  DIARY("Diário"),
  STATISTICS("Estatísticas"),
  SETTINGS("Ajustes"),
}

@Immutable
data class AlloExperimentalPreset(
  val id: String,
  val name: String,
  val note: String,
  val config: AlloAxisConfig,
)

val AlloExperimentalPresets =
  listOf(
    AlloExperimentalPreset(
      id = "default_master",
      name = "Padrão Allo",
      note = "Master padrão da fonte (400 · 14 · 50)",
      config = AlloAxisConfig(weight = 400, opticalSize = 14f, roundness = 50f),
    ),
    AlloExperimentalPreset(
      id = "crisp_editorial",
      name = "Editorial Nítida",
      note = "Cantos retos para parear com Libron (400 · 14 · 0)",
      config = AlloAxisConfig(weight = 400, opticalSize = 14f, roundness = 0f),
    ),
    AlloExperimentalPreset(
      id = "warm_ui",
      name = "UI Acolhedora",
      note = "Leve ganho de presença e suavidade (440 · 14 · 75)",
      config = AlloAxisConfig(weight = 440, opticalSize = 14f, roundness = 75f),
    ),
    AlloExperimentalPreset(
      id = "micro_label",
      name = "Micro & Rótulo",
      note = "Otimização óptica pequena com peso médio (500 · 9 · 35)",
      config = AlloAxisConfig(weight = 500, opticalSize = 9f, roundness = 35f),
    ),
    AlloExperimentalPreset(
      id = "tactile_pill",
      name = "Pílula Tátil",
      note = "Máxima maciez em chips e botões (500 · 13 · 100)",
      config = AlloAxisConfig(weight = 500, opticalSize = 13f, roundness = 100f),
    ),
    AlloExperimentalPreset(
      id = "display_smooth",
      name = "Display Suave",
      note = "Escala óptica ampla para títulos funcionais (600 · 32 · 70)",
      config = AlloAxisConfig(weight = 600, opticalSize = 32f, roundness = 70f),
    ),
  )

@Immutable
data class AlloLabSessionState(
  val activeTab: AlloLabTab = AlloLabTab.STUDIO,
  val activeSlot: AlloComparisonSlot = AlloComparisonSlot.A,
  val configA: AlloAxisConfig = AlloAxisConfig.Default,
  val configB: AlloAxisConfig = AlloAxisConfig(weight = 460, opticalSize = 14f, roundness = 85f),
  val themeMode: AppThemeMode = AppThemeMode.PAPER,
  val compareMode: AlloCompareViewMode = AlloCompareViewMode.SIDE_BY_SIDE,
  val componentCategory: AlloComponentCategory = AlloComponentCategory.ALL,
  val screenTarget: AlloScreenPreviewTarget = AlloScreenPreviewTarget.HOME,
  val fontScaleOverride: Float = 1.0f,
  val isDockExpanded: Boolean = true,
) {
  val activeConfig: AlloAxisConfig
    get() = if (activeSlot == AlloComparisonSlot.A) configA else configB

  val inactiveConfig: AlloAxisConfig
    get() = if (activeSlot == AlloComparisonSlot.A) configB else configA
}
