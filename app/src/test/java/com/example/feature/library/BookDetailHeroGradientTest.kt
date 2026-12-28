package com.example.feature.library

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BookDetailHeroGradientTest {
  private val paperBg = Color(0xFFFAF8F3)
  private val tintaBg = Color(0xFF12110F)
  private val coverRed = Color(0xFFE8201A)

  @Test
  fun pendingAnalysisPaintsPlainThemeBackground() {
    val stops = bookDetailHeroGradientStops(null, paperBg, isDarkTheme = false)
    assertTrue(stops.all { it.second == paperBg })
  }

  @Test
  fun coverColorHoldsAtTopAndDissolvesIntoBackground() {
    val stops = bookDetailHeroGradientStops(coverRed, paperBg, isDarkTheme = false)
    assertEquals(coverRed, stops.first().second)
    assertEquals(paperBg, stops.last().second)
    // Fully dissolved before the title zone (last third is pure background).
    assertTrue(stops.filter { it.first >= 0.75f }.all { it.second == paperBg })
    // Monotonic dissolve: each stop is no farther from background than previous.
    fun distance(c: Color): Float =
      kotlin.math.abs(c.red - paperBg.red) +
        kotlin.math.abs(c.green - paperBg.green) +
        kotlin.math.abs(c.blue - paperBg.blue)
    val distances = stops.map { distance(it.second) }
    assertTrue(distances.zipWithNext().all { (a, b) -> b <= a + 0.001f })
  }

  @Test
  fun tintaPullsCoverColorTowardBackground() {
    val stops = bookDetailHeroGradientStops(coverRed, tintaBg, isDarkTheme = true)
    assertEquals(lerp(coverRed, tintaBg, 0.45f), stops.first().second)
    assertEquals(tintaBg, stops.last().second)
  }
}
