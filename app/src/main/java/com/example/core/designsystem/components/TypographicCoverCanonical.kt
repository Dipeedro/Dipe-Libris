package com.example.core.designsystem.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.designsystem.DipeCoverPaletteEntry
import com.example.core.designsystem.DipeTypographyExtensions
import kotlin.math.roundToInt

/**
 * Marco 3.1: the single canonical definition of a typographic cover's front
 * artwork.
 *
 * Before this, the Biblioteca 2D cover ([BookCoverArtwork]) and the
 * CinematicBook3dStage front face were two independent compositions that
 * merely shared palette and fonts: the 2D cover used fixed dp paddings, a
 * spine-shade gradient, crease lines and an outline border, while the Stage
 * used proportional fractions and none of those extras. The shared-element
 * transition therefore revealed a layout jump (title/author/frame moving)
 * instead of the same cover gaining volume.
 *
 * Now both contexts resolve, measure and draw through this file:
 * - geometry is proportional (fractions of cover width/height), so the same
 *   design scales from a grid card to the hero without re-layout;
 * - text styles, breakpoints, frame, rule and margins exist exactly once;
 * - colors come from the caller's theme-resolved [DipeCoverPaletteEntry]
 *   (same `paletteFor(title, author)` in both contexts), so Paper, Sepia
 *   and Tinta resolve identically;
 * - the 3D Stage adds only physical elements (thickness, spine, pages,
 *   headband, groove, lighting) around this artwork; it never re-composes
 *   the front design.
 *
 * The design itself is the approved Stage front composition: cloth ground,
 * thin inner frame offset from the spine edge, serif title in the upper
 * region, short rule and uppercase sans author in the lower region.
 */
internal data class CanonicalTypographicCoverSpec(
  val coverWidthPx: Float,
  val coverHeightPx: Float,
  val palette: DipeCoverPaletteEntry,
  val titleStyle: TextStyle,
  val authorStyle: TextStyle,
  val padStartPx: Float,
  val padEndPx: Float,
  val padTopPx: Float,
  val padBottomPx: Float,
  val spineXPx: Float,
  val frameInsetPx: Float,
  val frameStrokePx: Float,
  val ruleWidthPx: Float,
  val ruleGapPx: Float,
  val ruleStrokePx: Float,
  val authorMinGapPx: Float,
) {
  val textMaxWidthPx: Int
    get() = (coverWidthPx - padStartPx - padEndPx).roundToInt().coerceAtLeast(1)

  /** Frame rectangle in cover-local coordinates; null when too small. */
  val frameLeftPx: Float get() = spineXPx + frameInsetPx
  val frameRightPx: Float get() = coverWidthPx - frameInsetPx
  val frameTopPx: Float get() = frameInsetPx
  val frameBottomPx: Float get() = coverHeightPx - frameInsetPx
}

internal data class CanonicalTypographicCoverLayouts(
  val titleLayout: TextLayoutResult,
  val authorLayout: TextLayoutResult,
)

/**
 * Resolve the canonical spec for a cover of [coverWidthPx] x [coverHeightPx].
 * Breakpoints key off the actual rendered width (not a caller's width hint),
 * so a grid card and the hero agree on which style tier a given size uses.
 */
internal fun resolveCanonicalTypographicCoverSpec(
  coverWidthPx: Float,
  coverHeightPx: Float,
  palette: DipeCoverPaletteEntry,
  typography: DipeTypographyExtensions,
  density: Density,
): CanonicalTypographicCoverSpec {
  val mediumThresholdPx = with(density) { 140.dp.toPx() }
  val tinyThresholdPx = with(density) { 92.dp.toPx() }
  val isMedium = coverWidthPx < mediumThresholdPx
  return CanonicalTypographicCoverSpec(
    coverWidthPx = coverWidthPx,
    coverHeightPx = coverHeightPx,
    palette = palette,
    titleStyle =
      if (isMedium) {
        typography.bookCoverTitle.copy(fontSize = 13.5.sp, lineHeight = 17.sp)
      } else {
        typography.bookCoverTitle
      },
    authorStyle =
      if (isMedium) {
        typography.bookCoverAuthor.copy(fontSize = 8.5.sp, letterSpacing = 0.9.sp)
      } else {
        typography.bookCoverAuthor
      },
    padStartPx = coverWidthPx * 0.14f,
    padEndPx = coverWidthPx * 0.11f,
    padTopPx = coverHeightPx * 0.095f,
    padBottomPx = coverHeightPx * 0.095f,
    spineXPx = coverWidthPx * 0.085f,
    frameInsetPx = if (coverWidthPx < tinyThresholdPx) 0f else with(density) { 7.dp.toPx() },
    frameStrokePx = with(density) { 0.75.dp.toPx() },
    ruleWidthPx = with(density) { if (isMedium) 18.dp.toPx() else 24.dp.toPx() },
    ruleGapPx = with(density) { 6.dp.toPx() },
    ruleStrokePx = with(density) { 0.75.dp.toPx() },
    authorMinGapPx = with(density) { 8.dp.toPx() },
  )
}

/** Measure title/author exactly once, the same way, for 2D and Stage. */
internal fun measureCanonicalTypographicCover(
  spec: CanonicalTypographicCoverSpec,
  title: String,
  author: String,
  textMeasurer: TextMeasurer,
): CanonicalTypographicCoverLayouts =
  CanonicalTypographicCoverLayouts(
    titleLayout =
      textMeasurer.measure(
        text = AnnotatedString(title),
        style = spec.titleStyle,
        overflow = TextOverflow.Ellipsis,
        maxLines = 4,
        constraints = Constraints(maxWidth = spec.textMaxWidthPx),
      ),
    authorLayout =
      textMeasurer.measure(
        text = AnnotatedString(author.uppercase()),
        style = spec.authorStyle,
        overflow = TextOverflow.Ellipsis,
        maxLines = 2,
        constraints = Constraints(maxWidth = spec.textMaxWidthPx),
      ),
  )

/** Author block top in cover-local coordinates, shared by draw and tests. */
internal fun canonicalAuthorTopPx(
  spec: CanonicalTypographicCoverSpec,
  layouts: CanonicalTypographicCoverLayouts,
): Float =
  (spec.coverHeightPx - spec.padBottomPx - layouts.authorLayout.size.height)
    .coerceAtLeast(spec.padTopPx + layouts.titleLayout.size.height + spec.authorMinGapPx)

/**
 * Draw the canonical front artwork in cover-local coordinates
 * (origin at the cover's top-left, size = spec cover size).
 *
 * [drawGround] paints the cloth ground first; the Stage passes false
 * because its board renderer already lays the material (cloth finish,
 * patina, lighting) under the artwork. Everything else — frame, title,
 * rule, author — is identical in both contexts.
 */
internal fun DrawScope.drawCanonicalTypographicCover(
  spec: CanonicalTypographicCoverSpec,
  layouts: CanonicalTypographicCoverLayouts,
  drawGround: Boolean,
) {
  val palette = spec.palette
  if (drawGround) {
    drawRect(color = palette.clothColor, size = Size(spec.coverWidthPx, spec.coverHeightPx))
  }

  if (spec.frameInsetPx > 0f) {
    val frameW = (spec.frameRightPx - spec.frameLeftPx).coerceAtLeast(0f)
    val frameH = (spec.frameBottomPx - spec.frameTopPx).coerceAtLeast(0f)
    if (frameW > 0f && frameH > 0f) {
      drawRect(
        color = palette.frameBorderColor,
        topLeft = Offset(spec.frameLeftPx, spec.frameTopPx),
        size = Size(frameW, frameH),
        style = Stroke(width = spec.frameStrokePx),
      )
    }
  }

  drawText(
    textLayoutResult = layouts.titleLayout,
    color = palette.onCloth,
    topLeft = Offset(spec.padStartPx, spec.padTopPx),
  )

  val authorTop = canonicalAuthorTopPx(spec, layouts)
  val ruleY =
    (authorTop - spec.ruleGapPx)
      .coerceAtLeast(spec.padTopPx + layouts.titleLayout.size.height + with(density) { 2.dp.toPx() })
  drawRect(
    color = palette.ruleColor,
    topLeft = Offset(spec.padStartPx, ruleY),
    size = Size(spec.ruleWidthPx, spec.ruleStrokePx),
  )
  drawText(
    textLayoutResult = layouts.authorLayout,
    color = palette.authorColor,
    topLeft = Offset(spec.padStartPx, authorTop),
  )
}
