package com.example.feature.library

import androidx.compose.ui.graphics.Color
import com.example.core.designsystem.components.BackArtworkMotif
import com.example.core.designsystem.components.BookCoverEdgePalette
import com.example.core.designsystem.components.BookCoverMood
import com.example.core.designsystem.components.BookCoverPalette
import com.example.core.designsystem.components.BookCoverSpatialProfile
import com.example.core.designsystem.components.BookCoverVisualAnalysis
import com.example.core.designsystem.components.SpatialQuadrant
import kotlin.math.abs
import kotlin.math.min
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackdropColorResolverTest {
  private val paper = Color(0xFFFAF8F3)
  private val sepia = Color(0xFFF1E9D6)
  private val tinta = Color(0xFF12110F)

  private data class Case(
    val name: String,
    val dominant: Color,
    val ground: Color,
    val secondary: Color = ground,
    val accent: Color = dominant,
    val confidence: Float = 0.92f,
    val expectedHue: Float? = null,
    val minimumChroma: Float = 0.105f,
  )

  @Test
  fun twelveContactSheetCasesStayVividInPaper() {
    val cases =
      listOf(
        Case("white cover red type", Color(0xFFC1272D), Color(0xFFF8F4EC), Color.White, Color(0xFFC1272D), expectedHue = 25f),
        Case("red cover white type", Color(0xFFB3232A), Color(0xFFB3232A), Color.White, Color.White, expectedHue = 205f),
        Case("blue cover", Color(0xFF1D4E9E), Color(0xFF1D4E9E), Color.White, Color.White, expectedHue = 80f),
        Case("yellow cover", Color(0xFFF2C230), Color(0xFFF2C230), Color.Black, Color.Black, expectedHue = 269f),
        Case("green cover", Color(0xFF1E7A4F), Color(0xFF1E7A4F), Color(0xFFFFF4D6), Color(0xFFFFF4D6), expectedHue = 338f),
        Case("purple cover", Color(0xFF5B2A86), Color(0xFF5B2A86), Color.White, Color.White, expectedHue = 125f),
        Case("black cover gold type", Color(0xFFC9A227), Color(0xFF171512), Color(0xFF171512), Color(0xFFC9A227), expectedHue = 88f),
        Case("black cover white type", Color(0xFF171512), Color(0xFF171512), Color.White, Color.White, minimumChroma = 0f),
        Case("white cover black type", Color(0xFFF6F1E7), Color(0xFFF6F1E7), Color.Black, Color.Black, minimumChroma = 0f),
        Case("pastel pink cover", Color(0xFFE8A7B8), Color(0xFFE8A7B8), Color.White, Color.White, expectedHue = 182f),
        Case(
          "busy photo",
          Color(0xFFD96C2C),
          Color(0xFF7A4A2B),
          Color(0xFF4E7A4A),
          Color(0xFFF2C230),
          confidence = 0.25f,
          minimumChroma = 0.09f,
        ),
        Case(
          "divided blue yellow",
          Color(0xFF2456A6),
          Color(0xFF2456A6),
          Color(0xFFF2C230),
          Color(0xFFF2C230),
          confidence = 0.25f,
          minimumChroma = 0.09f,
        ),
      )

    cases.forEach { case ->
      val result =
        BackdropColorResolver.resolve(
          analysis(case),
          BackdropTheme.PAPER,
          paper,
        )
      val oklab = result.color.toOklab()
      assertTrue(
        "${case.name} washed out: L=${oklab.l} C=${oklab.chroma} H=${oklab.hueDegrees}",
        oklab.chroma >= case.minimumChroma,
      )
      assertTrue("${case.name} neon chroma ${oklab.chroma}", oklab.chroma <= 0.195f)
      case.expectedHue?.let { expected ->
        assertTrue(
          "${case.name} hue ${oklab.hueDegrees}, expected near $expected",
          hueDistance(oklab.hueDegrees, expected) <= 28f,
        )
      }
      val ground = case.ground.toOklab()
      assertTrue(
        "${case.name} merges with cover",
        oklab.distanceTo(ground) >= 0.15f || abs(oklab.l - ground.l) >= 0.13f,
      )
    }
  }

  @Test
  fun dominantAccentIsNotDrainedAndGroundDominantTurnsComplementary() {
    val accent =
      BackdropColorResolver.resolve(
        analysis(Case("accent", Color(0xFFC1272D), Color.White)),
        BackdropTheme.PAPER,
        paper,
      )
    val ground =
      BackdropColorResolver.resolve(
        analysis(Case("ground", Color(0xFFB3232A), Color(0xFFB3232A), Color.White, Color.White)),
        BackdropTheme.PAPER,
        paper,
      )
    assertEquals(0f, accent.complementaryWeight, 0.001f)
    assertTrue(accent.color.toOklab().chroma >= 0.16f)
    assertEquals(1f, ground.complementaryWeight, 0.001f)
    assertTrue(ground.color.toOklab().chroma >= 0.115f)
    assertTrue(hueDistance(ground.color.toOklab().hueDegrees, 205f) <= 20f)
  }

  @Test
  fun sepiaAndTintaKeepChromaticPresence() {
    val redGround = Case("red", Color(0xFFB3232A), Color(0xFFB3232A), Color.White, Color.White)
    val sepiaResult =
      BackdropColorResolver.resolve(analysis(redGround), BackdropTheme.SEPIA, sepia)
    val tintaResult =
      BackdropColorResolver.resolve(analysis(redGround), BackdropTheme.TINTA, tinta)
    assertTrue(sepiaResult.color.toOklab().chroma >= 0.10f)
    assertTrue(tintaResult.color.toOklab().chroma >= 0.095f)
    assertTrue(tintaResult.color.toOklab().l in 0.36f..0.58f)

    val blueGround = Case("blue", Color(0xFF1D4E9E), Color(0xFF1D4E9E), Color.White, Color.White)
    assertTrue(
      BackdropColorResolver.resolve(analysis(blueGround), BackdropTheme.SEPIA, sepia)
        .color.toOklab().chroma >= 0.10f
    )
    assertTrue(
      BackdropColorResolver.resolve(analysis(blueGround), BackdropTheme.TINTA, tinta)
        .color.toOklab().chroma >= 0.095f
    )
  }

  @Test
  fun boundaryClassificationTransitionsWithoutColorJump() {
    val ground = Color(0xFFB3232A)
    val colors =
      listOf(0f, 0.25f, 0.5f, 0.75f, 1f).map { fraction ->
        val dominant =
          Color(
            red = ground.red + (1f - ground.red) * fraction,
            green = ground.green + (1f - ground.green) * fraction,
            blue = ground.blue + (1f - ground.blue) * fraction,
          )
        BackdropColorResolver.resolve(
          analysis(Case("boundary", dominant, ground, Color.White, Color.White)),
          BackdropTheme.PAPER,
          paper,
        ).color.toOklab()
      }
    colors.zipWithNext().forEach { (first, second) ->
      assertTrue("boundary jump ${first.distanceTo(second)}", first.distanceTo(second) <= 0.22f)
    }
  }

  @Test
  fun statusIconsChooseContrastWithHysteresis() {
    assertFalse(BackdropColorResolver.resolveUseDarkStatusIcons(Color.Black))
    assertTrue(BackdropColorResolver.resolveUseDarkStatusIcons(Color.White))
    val mid = Color(0xFF777777)
    val darkContrast = BackdropColorResolver.contrastRatio(Color(0xFF111111), mid)
    val lightContrast = BackdropColorResolver.contrastRatio(Color.White, mid)
    assertTrue(maxOf(darkContrast, lightContrast) >= 3.5f)
    // A previous polarity that is still legible is retained near the
    // crossover instead of flickering during a crossfade.
    val retained =
      BackdropColorResolver.resolveUseDarkStatusIcons(
        topColor = Color(0xFF777777),
        previousUseDarkStatusIcons = false,
      )
    assertFalse(retained)
  }

  @Test
  fun accentIconColorFollowsBackdropWithLegibleContrastOnCircle() {
    // Light vivid backdrop colors deepen just enough to read on the light
    // Paper/Sepia circles, keeping hue and chroma instead of going gray.
    val lightTeal = Color(0xFF49AFBA)
    val onPaper = BackdropColorResolver.resolveAccentIconColor(lightTeal, paper)
    assertTrue(BackdropColorResolver.contrastRatio(onPaper, paper) >= 3.5f)
    assertTrue(hueDistance(onPaper.toOklab().hueDegrees, lightTeal.toOklab().hueDegrees) <= 6f)
    assertTrue(onPaper.toOklab().chroma >= 0.09f)
    assertTrue(onPaper.toOklab().l < lightTeal.toOklab().l)

    val amber = Color(0xFFC09B5D)
    val onSepia = BackdropColorResolver.resolveAccentIconColor(amber, sepia)
    assertTrue(BackdropColorResolver.contrastRatio(onSepia, sepia) >= 3.5f)
    assertTrue(hueDistance(onSepia.toOklab().hueDegrees, amber.toOklab().hueDegrees) <= 6f)

    // A dark Tinta glow lifts toward the dark circle instead of draining.
    val darkTeal = Color(0xFF066A73)
    val onTinta = BackdropColorResolver.resolveAccentIconColor(darkTeal, tinta)
    assertTrue(BackdropColorResolver.contrastRatio(onTinta, tinta) >= 3.5f)
    assertTrue(hueDistance(onTinta.toOklab().hueDegrees, darkTeal.toOklab().hueDegrees) <= 6f)
    assertTrue(onTinta.toOklab().l > darkTeal.toOklab().l)

    // A backdrop color that already reads on the circle is untouched.
    val red = Color(0xFFAE4440)
    assertEquals(red, BackdropColorResolver.resolveAccentIconColor(red, paper))
  }

  private fun analysis(case: Case): BookCoverVisualAnalysis =
    BookCoverVisualAnalysis(
      palette =
        BookCoverPalette(
          dominant = case.dominant,
          secondary = case.secondary,
          accent = case.accent,
          supportingNeutral = Color(0xFF8A8178),
          edgePalette =
            BookCoverEdgePalette(case.ground, case.ground, case.ground),
          lightSupport = Color(0xFFF4EBDD),
          darkContrast = Color(0xFF221D18),
        ),
      spatial =
        BookCoverSpatialProfile(
          topBand = case.ground,
          midBand = case.ground,
          bottomBand = case.ground,
          leftColor = case.ground,
          rightColor = case.ground,
          centerColor = case.dominant,
          outerColor = case.ground,
          topVsBottomContrast = 0f,
          leftVsRightContrast = 0f,
          centerProminence = 0.5f,
          heaviestQuadrant = SpatialQuadrant.CENTER,
        ),
      mood =
        BookCoverMood(
          isDark = false,
          isLight = true,
          warmth = 0.5f,
          saturationLevel = 0.5f,
          contrastLevel = 0.5f,
        ),
      motif = BackArtworkMotif.EDITORIAL_FRAME,
      compositionSeed = 1,
      groundColor = case.ground,
      groundConfidence = case.confidence,
    )

  private fun hueDistance(first: Float, second: Float): Float {
    val raw = abs((first - second) % 360f)
    return min(raw, 360f - raw)
  }
}
