package com.example.core.designsystem.components

import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import androidx.compose.ui.unit.Density
import kotlin.math.roundToInt

/**
 * Marco 3.2: material continuity for the canonical typographic cover.
 *
 * Marco 3.1 unified the front *composition* (frame/title/rule/author)
 * between the flat Biblioteca cover and the CinematicBook3dStage front
 * face, but the flat cover still sat on a solid cloth color while the
 * Stage face layered, in order: base cloth color, organic patina
 * (FRONT_COVER window of the unwrapped binding), woven linen weave,
 * sheen/grazing lighting, then the canonical typography. The handoff
 * therefore still revealed a material swap.
 *
 * This file resolves and draws that separable material layer for the 2D
 * cover from the exact same sources the Stage uses — same patina recipe
 * cache and composed bitmap/shader, same weave tile shader, same frontal
 * weave alpha, same unwrapped-binding window — so the flat card is the
 * Stage front face at formation 0, minus lighting. No new pattern, cache
 * or seed is introduced:
 *
 * - Identity: the caller passes the same stable key the detail adapter
 *   gives the Stage (`work-{workId}-edition-{editionId}`). Deriving a
 *   seed from title/author here would silently change the book's patina,
 *   so contexts without an identity draw no material at all.
 * - Patina window: the Stage maps patina on the finished book's
 *   unwrapped binding (back cover + spine arc + front cover) at every
 *   formation progress. The front window is fully described by the
 *   normalized ratio `s = spineArcW / coverW` (total width `2 + s`,
 *   front origin `1 + s`, in cover-width units). [spineArcRatio] is
 *   resolved at the hero reference width through the same thickness and
 *   final-arc functions the Stage uses, so dp floors/caps in the
 *   thickness formula resolve exactly as they do in the hero and the
 *   window is identical at card and hero sizes.
 * - Weave scale: the Stage draws the 192px linen tile at identity scale
 *   in cover-local coordinates, so thread pitch is a fixed fraction of
 *   the hero cover width. The 2D cover scales the tile by
 *   `coverW / referenceCoverWidthPx`, keeping that same fraction; the
 *   shared-element travel then scales card and thread together and the
 *   pitch does not jump at handoff.
 * - Alpha: frontal pose, no lighting. Patina at intensity 1 on
 *   FRONT_COVER (multiplier 1.0) and weave at
 *   [FRONTAL_CLOTH_RELIEF_ALPHA_FACTOR] of the typographic finish alpha
 *   (228 light themes / 210 Tinta, i.e. 196 / 181) — the values the
 *   Stage front face itself shows head-on. Sheen/grazing stay Stage-only
 *   physical lighting.
 */
internal class CanonicalCoverMaterial(
  val patina: CachedClothPatinaResource,
  val weaveShader: BitmapShader?,
  val weaveAlpha: Int,
  /** Normalized spine-arc ratio s = final spine arc / hero cover width. */
  val spineArcRatio: Float,
  /** Hero cover width the window ratio and weave scale are anchored to. */
  val referenceCoverWidthPx: Float,
)

/**
 * Whether the flat cover draws the material layer: only a typographic
 * (non-photo) cover with a stable identity, at full composition size.
 * Compact/monogram covers and photo covers never draw material.
 */
internal fun shouldDrawCanonicalCoverMaterial(
  materialIdentityKey: String?,
  showTypographicCloth: Boolean,
  renderMonogramOnly: Boolean,
): Boolean =
  showTypographicCloth && !renderMonogramOnly && !materialIdentityKey.isNullOrBlank()

/**
 * Resolve the canonical material for one edition, or null without a
 * stable [materialIdentityKey]. Consumes the Stage's existing patina
 * recipe/bitmap caches and weave shader singleton; recomposition never
 * generates a new pattern.
 */
internal fun resolveCanonicalCoverMaterial(
  materialIdentityKey: String?,
  title: String,
  author: String,
  themeTone: BookStageThemeTone,
  totalPages: Int?,
  density: Density,
  referenceCoverWidthPx: Float,
): CanonicalCoverMaterial? {
  val identity = materialIdentityKey?.trim().orEmpty()
  if (identity.isEmpty()) return null
  val referenceWidthPx = referenceCoverWidthPx.coerceAtLeast(1f)

  val patinaKey =
    BookStage3dClothPatina.buildStableBookKey(
      bookId = identity,
      title = title,
      author = author,
    )
  val recipe = BookStage3dClothPatina.resolveRecipe(patinaKey)
  val patina =
    BookStage3dClothPatina.getOrCreateComposedPatina(
      recipe = recipe,
      themeTone = themeTone,
      tileSizePx = BookStage3dClothPatina.DEFAULT_COMPOSED_TILE_SIZE,
      seamlessRepeat = false,
      maxOverlayAlpha = 72,
    )

  // Same thickness + final spine arc the hero Stage resolves, evaluated
  // at the hero reference width so the normalized window ratio matches
  // the hero exactly even where dp bounds would bind at card size.
  val thicknessPx =
    calculateStageBookThicknessPx(
      coverWidthPx = referenceWidthPx,
      totalPages = totalPages,
      densityScale = density.density,
    )
  val spineArcRatio =
    resolveFinalSpineArcLengthPx(
      coverWidthPx = referenceWidthPx,
      thicknessPx = thicknessPx,
    ) / referenceWidthPx

  val finish = typographicClothFinishForTheme(themeTone)
  val weaveAlpha =
    (finish.microTextureAlpha * FRONTAL_CLOTH_RELIEF_ALPHA_FACTOR)
      .roundToInt()
      .coerceIn(0, 255)

  return CanonicalCoverMaterial(
    patina = patina,
    weaveShader = StageSurfaceTextureProvider.clothWeaveShader(),
    weaveAlpha = weaveAlpha,
    spineArcRatio = spineArcRatio,
    referenceCoverWidthPx = referenceWidthPx,
  )
}

/**
 * Draw patina then weave over the base cloth color, in cover-local
 * coordinates, before the canonical typography — the Stage front face's
 * layer order without its lighting.
 *
 * The patina and weave shaders are shared singletons with mutable local
 * matrices; like the Stage renderer, this sets the matrix, draws
 * synchronously and resets it to null immediately after use.
 */
internal fun drawCanonicalCoverMaterial(
  canvas: Canvas,
  coverWidthPx: Float,
  coverHeightPx: Float,
  material: CanonicalCoverMaterial,
  paint: Paint = Paint(),
  matrix: Matrix = Matrix(),
) {
  val coverW = coverWidthPx.coerceAtLeast(1f)
  val coverH = coverHeightPx.coerceAtLeast(1f)

  // 1. Organic patina, FRONT_COVER window of the unwrapped binding:
  // total width (2 + s) cover widths, front origin (1 + s).
  val mapping =
    BookStage3dClothPatina.resolveSurfaceMapping(
      surface = ClothPatinaSurface.FRONT_COVER,
      coverWidthPx = coverW,
      coverHeightPx = coverH,
      spineArcWidthPx = material.spineArcRatio * coverW,
      grooveWidthPx = 0f,
    )
  mapping.populateShaderMatrix(
    tileSizePx = material.patina.bitmap.width.toFloat(),
    outMatrix = matrix,
  )
  material.patina.shader.setLocalMatrix(matrix)
  paint.shader = material.patina.shader
  paint.colorFilter = null
  // Intensity 1 x FRONT_COVER multiplier 1.0, as in the Stage overlay.
  paint.alpha = 255
  canvas.drawRect(0f, 0f, coverW, coverH, paint)
  material.patina.shader.setLocalMatrix(null)

  // 2. Woven linen weave at the hero-relative thread pitch, frontal alpha.
  val weave = material.weaveShader
  if (weave != null && material.weaveAlpha > 0) {
    val weaveScale = coverW / material.referenceCoverWidthPx.coerceAtLeast(1f)
    matrix.reset()
    matrix.setScale(weaveScale, weaveScale)
    weave.setLocalMatrix(matrix)
    paint.shader = weave
    paint.colorFilter = null
    paint.alpha = material.weaveAlpha
    canvas.drawRect(0f, 0f, coverW, coverH, paint)
    weave.setLocalMatrix(null)
  }

  paint.shader = null
  paint.alpha = 255
}
