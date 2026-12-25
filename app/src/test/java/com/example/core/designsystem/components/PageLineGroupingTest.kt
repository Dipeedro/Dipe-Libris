package com.example.core.designsystem.components

import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Equivalence guard for the grouped page-striation rendering: the extracted
 * placement/alpha helpers must reproduce the original per-line drawLine
 * formula exactly, so grouping lines into two stroke paths (base and
 * signature alpha classes) cannot shift, drop or recolor a line.
 */
class PageLineGroupingTest {

  private fun originalLineCount(stackSpan: Float): Int =
    (stackSpan / 2.6f).roundToInt().coerceIn(5, 22)

  private fun originalPosition(
    i: Int,
    lineCount: Int,
    frontAtZero: Boolean,
    stackSpan: Float,
  ): Float {
    val frac = i.toFloat() / lineCount.toFloat()
    val jitter = (((i * 37) % 7) - 3) * 0.0028f
    val zNorm = (frac + jitter).coerceIn(0.03f, 0.97f)
    val orientedNorm = if (frontAtZero) zNorm else 1f - zNorm
    return orientedNorm * stackSpan
  }

  private fun originalAlpha(baseAlpha: Float, i: Int): Float {
    val signatureAccent = if (i % 4 == 0) 1.32f else 0.78f
    return (baseAlpha * signatureAccent).coerceIn(0.08f, 0.36f)
  }

  @Test
  fun lineCountMatchesOriginalFormula() {
    for (span in listOf(1f, 10f, 13f, 26f, 31.2f, 57.2f, 100f, 500f)) {
      assertEquals("span=$span", originalLineCount(span), pageStriationLineCount(span))
    }
    assertEquals(5, pageStriationLineCount(1f))
    assertEquals(22, pageStriationLineCount(500f))
  }

  @Test
  fun positionsMatchOriginalFormulaForBothOrientations() {
    for (lineCount in listOf(5, 12, 22)) {
      val stackSpan = lineCount * 2.6f
      for (frontAtZero in listOf(true, false)) {
        for (i in 1 until lineCount) {
          assertEquals(
            "lineCount=$lineCount frontAtZero=$frontAtZero i=$i",
            originalPosition(i, lineCount, frontAtZero, stackSpan),
            pageStriationLinePosition(i, lineCount, frontAtZero, stackSpan),
            0f,
          )
        }
      }
    }
  }

  @Test
  fun alphasMatchOriginalFormulaForThemeBases() {
    // Paper 0.24, Sepia 0.29, Tinta 0.30 striation base alphas.
    for (baseAlpha in listOf(0.24f, 0.29f, 0.30f)) {
      for (i in 1 until 22) {
        assertEquals(
          "baseAlpha=$baseAlpha i=$i",
          originalAlpha(baseAlpha, i),
          pageStriationLineAlpha(baseAlpha, i),
          0f,
        )
      }
    }
  }

  @Test
  fun alphaClampsMatchOriginal() {
    assertEquals(0.08f, pageStriationLineAlpha(0.05f, 1), 0f)
    assertEquals(0.36f, pageStriationLineAlpha(0.90f, 4), 0f)
  }

  @Test
  fun signatureClassIsEveryFourthLine() {
    for (i in 1 until 22) {
      if (i % 4 == 0) {
        assertTrue("i=$i", pageStriationIsSignatureLine(i))
      } else {
        assertFalse("i=$i", pageStriationIsSignatureLine(i))
      }
    }
    // Both classes are non-empty at the minimum line count, so both grouped
    // paths always draw.
    assertTrue((1 until 5).any { pageStriationIsSignatureLine(it) })
    assertTrue((1 until 5).any { !pageStriationIsSignatureLine(it) })
  }
}
