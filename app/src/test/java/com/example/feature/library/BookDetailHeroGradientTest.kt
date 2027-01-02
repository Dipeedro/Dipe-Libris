package com.example.feature.library

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookDetailHeroGradientTest {
  private val paperBg = Color(0xFFFAF8F3)
  private val sepiaBg = Color(0xFFF1E9D6)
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
    assertEquals(BOOK_DETAIL_HERO_GRADIENT_STOP_COUNT, stops.size)
    assertEquals(coverRed, stops.first().second)
    assertEquals(paperBg, stops.last().second)
    // Geometry is unchanged: full color through the hold and pure
    // background before the title zone.
    assertTrue(stops.filter { it.first <= 0.16f }.all { it.second == coverRed })
    assertTrue(stops.filter { it.first >= 0.66f }.all { it.second == paperBg })
    // Monotonic dissolve in OKLab: each stop is no farther from the
    // background than the previous one.
    val distances = stops.map { it.second.toOklab().distanceTo(paperBg.toOklab()) }
    assertTrue(distances.zipWithNext().all { (a, b) -> b <= a + 0.001f })
  }

  @Test
  fun denseSmootherstepHasNoVisibleSlopeKinks() {
    val stops = bookDetailHeroGradientStops(coverRed, paperBg, isDarkTheme = false)
    val dissolves = stops.map { bookDetailHeroGradientDissolve(it.first) }
    val slopes =
      dissolves.zipWithNext().mapIndexed { index, (start, end) ->
        (end - start) / (stops[index + 1].first - stops[index].first)
      }

    // The old nine-stop curve multiplied its slope by about 3.6 at the
    // quarter-height stop. Dense smootherstep sampling changes slope only
    // gradually between neighbouring shader segments.
    val maxAdjacentSlopeChange =
      slopes.zipWithNext().maxOf { (a, b) -> abs(b - a) }
    assertTrue(
      "adjacent slope change was $maxAdjacentSlopeChange",
      maxAdjacentSlopeChange <= 0.40f,
    )
    val quarterIndex = stops.indexOfFirst { it.first >= 0.25f }
    assertTrue(slopes[quarterIndex] / slopes[quarterIndex - 1] <= 1.35f)

    // Quintic ends: the dissolve leaves the hold and reaches the
    // background with nearly zero slope instead of switching on or off.
    assertTrue(slopes.first { it > 0f } <= 0.01f)
    assertTrue(slopes.last { it > 0f } <= 0.04f)
  }

  @Test
  fun oklabPathKeepsChromaInAllThreeThemes() {
    val cases =
      listOf(
        Triple("Paper", Color(0xFFAE4440), paperBg),
        // The indigo from the reported screenshot over Sepia.
        Triple("Sepia", Color(0xFF5B5D8D), sepiaBg),
        Triple("Tinta", Color(0xFF066A73), tintaBg),
      )

    cases.forEach { (theme, top, background) ->
      val topOklab = top.toOklab()
      val backgroundOklab = background.toOklab()
      listOf(0.25f, 0.3125f, 0.375f, 0.4375f).forEach { fraction ->
        val dissolve = bookDetailHeroGradientDissolve(fraction)
        val expected = topOklab.mix(backgroundOklab, dissolve)
        val actual =
          bookDetailHeroGradientColorAt(top, background, fraction).toOklab()

        // The displayed color must stay on the straight OKLab path: no
        // sRGB chroma collapse or hue detour through gray in the middle.
        assertTrue(
          "$theme chroma collapsed at $fraction: ${actual.chroma} vs ${expected.chroma}",
          actual.chroma >= expected.chroma - 0.004f,
        )
        assertTrue(
          "$theme left the OKLab path at $fraction",
          actual.distanceTo(expected) <= 0.004f,
        )
      }

      // Presence is still obvious approaching the midpoint, rather than
      // the color dying early. (A cool top dissolving into warm Sepia
      // legitimately passes near neutral late in the path; what must not
      // happen is the extra sRGB collapse on top of that.)
      val approachingMidpoint =
        bookDetailHeroGradientColorAt(top, background, 0.375f).toOklab()
      assertTrue(
        "$theme lost presence approaching midpoint: ${approachingMidpoint.chroma}",
        approachingMidpoint.chroma >= topOklab.chroma * 0.45f,
      )
    }
  }

  @Test
  fun statusPolarityOnlyUpdatesOnActualFlip() {
    val darkTop = Color(0xFF123B4F)
    val atTop = Rect(left = 0f, top = 0f, right = 100f, bottom = 1000f)
    // Dark gradient behind the bar: light icons, so no dark-icon update
    // when that is already the current polarity (scroll writes nothing).
    assertNull(
      bookDetailHeroStatusPolarityUpdate(
        current = false,
        coverColor = darkTop,
        background = paperBg,
        bounds = atTop,
      )
    )
    // Scrolled past the dissolve, the light Paper background is behind
    // the bar: polarity flips to dark icons exactly once.
    val pastDissolve = Rect(left = 0f, top = -1000f, right = 100f, bottom = 0f)
    assertEquals(
      true,
      bookDetailHeroStatusPolarityUpdate(
        current = false,
        coverColor = darkTop,
        background = paperBg,
        bounds = pastDissolve,
      ),
    )
    assertNull(
      bookDetailHeroStatusPolarityUpdate(
        current = true,
        coverColor = darkTop,
        background = paperBg,
        bounds = pastDissolve,
      )
    )
  }

  @Test
  fun tintaUsesResolverColorWithoutDrainingItAgain() {
    val stops = bookDetailHeroGradientStops(coverRed, tintaBg, isDarkTheme = true)
    assertEquals(coverRed, stops.first().second)
    assertEquals(tintaBg, stops.last().second)
  }
}
