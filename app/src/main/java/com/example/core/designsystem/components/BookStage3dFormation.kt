package com.example.core.designsystem.components

import androidx.compose.runtime.Immutable
import kotlin.math.abs

/**
 * Marco 1 formation prototype: one normalized progress (0 = flat 2D cover,
 * 1 = the complete production book) drives every geometric property of the
 * Stage through its own monotonic curve. The progress itself carries no
 * duration: hosts may scrub it, animate it over any interval, or hold it at
 * an intermediate value and always get the same deterministic geometry.
 *
 * Curves are deliberately staggered so the object reads as forming instead of
 * inflating uniformly:
 * - thickness/board grow first, so spine and page block are born together;
 * - pose leaves the frontal view only once some volume exists, and settles
 *   into the target pose last;
 * - overhang lips emerge after the page block they protect;
 * - the French groove deepens late, once the boards are real;
 * - the ground shadow arrives last, with the object's weight.
 *
 * In-plane cover corner radii are intentionally not scaled: they are the 2D
 * cover's own identity (BookCoverFrontShape) and stay identical from the flat
 * state to the finished book. Spine crown, page-block radii and groove depth
 * still evolve because they derive from thickness, overhang and board depth.
 */
@Immutable
data class BookStage3dFormationFactors(
  val progress: Float,
  val poseFactor: Float,
  val thicknessFactor: Float,
  val boardFactor: Float,
  val overhangFactor: Float,
  val grooveFactor: Float,
  val shadowFactor: Float,
)

/**
 * Sanitizes a formation progress. Finite values clamp into [0, 1]; NaN falls
 * back to 1 (the finished book) so a broken host value can never flatten a
 * production consumer that did not opt into formation.
 */
fun sanitizeBookStageFormationProgress(progress: Float): Float =
  when {
    progress.isNaN() -> 1f
    progress <= 0f -> 0f
    progress >= 1f -> 1f
    else -> progress
  }

private fun formationSmoothstep(edge0: Float, edge1: Float, x: Float): Float {
  val span = edge1 - edge0
  if (abs(span) < 1e-6f) return if (x >= edge1) 1f else 0f
  val t = ((x - edge0) / span).coerceIn(0f, 1f)
  return t * t * (3f - 2f * t)
}

/** Per-property formation curves for [progress]; every factor is monotonic. */
fun resolveBookStage3dFormationFactors(progress: Float): BookStage3dFormationFactors {
  val p = sanitizeBookStageFormationProgress(progress)
  if (p >= 1f) {
    return BookStage3dFormationFactors(
      progress = 1f,
      poseFactor = 1f,
      thicknessFactor = 1f,
      boardFactor = 1f,
      overhangFactor = 1f,
      grooveFactor = 1f,
      shadowFactor = 1f,
    )
  }
  if (p <= 0f) {
    return BookStage3dFormationFactors(
      progress = 0f,
      poseFactor = 0f,
      thicknessFactor = 0f,
      boardFactor = 0f,
      overhangFactor = 0f,
      grooveFactor = 0f,
      shadowFactor = 0f,
    )
  }
  return BookStage3dFormationFactors(
    progress = p,
    // Volume first, camera second: the cover stays frontal while the first
    // thickness appears, then travels to the target pose and settles.
    poseFactor = formationSmoothstep(0.08f, 0.94f, p),
    // Spine + page block are born from the same thickness, early and steady.
    thicknessFactor = formationSmoothstep(0f, 0.96f, p),
    // Boards reach full depth slightly before total thickness so the page
    // block never pokes through a still-thin cover board.
    boardFactor = formationSmoothstep(0f, 0.82f, p),
    // Overhang lips protect an already-formed page block.
    overhangFactor = formationSmoothstep(0.10f, 0.90f, p),
    // The binding groove is a finishing detail of formed boards.
    grooveFactor = formationSmoothstep(0.30f, 1f, p),
    // Weight and ground contact arrive with the formed object.
    shadowFactor = formationSmoothstep(0.22f, 1f, p),
  )
}

/**
 * Horizontal compression applied to the spine label while the book forms.
 *
 * The label (accent rules, title, author) is always laid out and rasterized
 * in the finished book's spine-arc coordinate space, then mapped onto the
 * still-forming spine. The mapping therefore squeezes the whole label by
 * formedArc / finalArc: the text is born compressed with the young spine and
 * decompresses continuously to exactly 1 at the finished book, instead of
 * being measured at final size, clipped by a half-formed bitmap and gated
 * in and out by a binary fit check. Because the rasterization width is the
 * constant final arc, the label bitmap cache also stops churning on every
 * formation frame.
 *
 * Deterministic and monotonic in the formed arc; invalid input falls back
 * to 1 (the production, uncompressed label).
 */
fun resolveSpineLabelCompressionRatio(formedArcPx: Float, finalArcPx: Float): Float {
  if (!formedArcPx.isFinite() || !finalArcPx.isFinite() || finalArcPx <= 0f) return 1f
  if (formedArcPx <= 0f) return 0f
  return (formedArcPx / finalArcPx).coerceIn(0f, 1f)
}

/**
 * Interpolates from the exact frontal pose (yaw 0, pitch 0) to [targetPose]
 * by [poseFactor], taking the shortest yaw path so a target of -28 degrees
 * travels -28 degrees, never +332.
 */
fun resolveBookStageFormationPose(
  targetPose: BookStage3dPose,
  poseFactor: Float,
): BookStage3dPose {
  val factor =
    when {
      poseFactor.isNaN() -> 1f
      poseFactor <= 0f -> 0f
      poseFactor >= 1f -> 1f
      else -> poseFactor
    }
  if (factor >= 1f) return targetPose
  if (factor <= 0f) return BookStage3dPose(yawDeg = 0f, pitchDeg = 0f)
  val targetYaw = normalizeStageAngleDeg(targetPose.yawDeg)
  val shortestYawDelta = ((targetYaw + 540f) % 360f) - 180f
  return BookStage3dPose(
    yawDeg = shortestYawDelta * factor,
    pitchDeg = clampStagePitchDeg(targetPose.pitchDeg) * factor,
  )
}
