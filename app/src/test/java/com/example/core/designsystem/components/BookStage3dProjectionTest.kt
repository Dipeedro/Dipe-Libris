package com.example.core.designsystem.components

import androidx.compose.ui.geometry.Offset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookStage3dProjectionTest {

  private fun dist2d(a: Offset, b: Offset): Float = hypot(a.x - b.x, a.y - b.y)

  private fun dist3d(a: StageVec3, b: StageVec3): Float {
    val dx = a.x - b.x
    val dy = a.y - b.y
    val dz = a.z - b.z
    return kotlin.math.sqrt(dx * dx + dy * dy + dz * dz)
  }

  private fun assertAllFinite(proj: BookStage3dProjection, context: String) {
    fun checkFloat(value: Float, label: String) {
      assertTrue("$context -> $label was not finite: $value", value.isFinite())
    }
    fun checkOffset(o: Offset, label: String) {
      checkFloat(o.x, "$label.x")
      checkFloat(o.y, "$label.y")
    }
    fun checkVec3(v: StageVec3, label: String) {
      checkFloat(v.x, "$label.x")
      checkFloat(v.y, "$label.y")
      checkFloat(v.z, "$label.z")
    }

    proj.outerVertices3d.forEachIndexed { idx, v -> checkVec3(v, "outer3d[$idx]") }
    proj.outerVertices2d.forEachIndexed { idx, o -> checkOffset(o, "outer2d[$idx]") }
    proj.pageVertices3d.forEachIndexed { idx, v -> checkVec3(v, "page3d[$idx]") }
    proj.pageVertices2d.forEachIndexed { idx, o -> checkOffset(o, "page2d[$idx]") }

    proj.faces.forEach { face ->
      face.vertices3d.forEachIndexed { i, v -> checkVec3(v, "${face.role}.v3[$i]") }
      checkVec3(face.normal3d, "${face.role}.normal")
      checkVec3(face.center3d, "${face.role}.center")
      checkFloat(face.depthZ, "${face.role}.depthZ")
      checkFloat(face.facingRatio, "${face.role}.facingRatio")
      checkOffset(face.quad.topLeft, "${face.role}.quad.tl")
      checkOffset(face.quad.topRight, "${face.role}.quad.tr")
      checkOffset(face.quad.bottomRight, "${face.role}.quad.br")
      checkOffset(face.quad.bottomLeft, "${face.role}.quad.bl")
    }

    proj.spineSegments.forEach { seg ->
      checkVec3(seg.normal3d, "spineSeg[${seg.index}].normal")
      checkFloat(seg.depthZ, "spineSeg[${seg.index}].depthZ")
      checkFloat(seg.shadeFactor, "spineSeg[${seg.index}].shadeFactor")
      checkOffset(seg.quad.topLeft, "spineSeg[${seg.index}].tl")
      checkOffset(seg.quad.topRight, "spineSeg[${seg.index}].tr")
      checkOffset(seg.quad.bottomRight, "spineSeg[${seg.index}].br")
      checkOffset(seg.quad.bottomLeft, "spineSeg[${seg.index}].bl")
    }

    proj.curvedSpineBodySegments.forEach { seg ->
      checkVec3(seg.normal3d, "curvedSpine[${seg.index}].normal")
      checkFloat(seg.depthZ, "curvedSpine[${seg.index}].depthZ")
      checkOffset(seg.quad.topLeft, "curvedSpine[${seg.index}].tl")
      checkOffset(seg.quad.bottomRight, "curvedSpine[${seg.index}].br")
    }
    (proj.spineTopCornerQuads +
      proj.spineBottomCornerQuads +
      proj.pageTopForeCornerQuads +
      proj.pageBottomForeCornerQuads +
      proj.pageTopSpineCornerQuads +
      proj.pageBottomSpineCornerQuads).forEachIndexed { idx, cq ->
      checkVec3(cq.normal3d, "curvedQuad[$idx].normal")
      checkFloat(cq.depthZ, "curvedQuad[$idx].depthZ")
      checkFloat(cq.arcStepLenPx, "curvedQuad[$idx].arcLen")
      checkOffset(cq.quad.topLeft, "curvedQuad[$idx].tl")
      checkOffset(cq.quad.bottomRight, "curvedQuad[$idx].br")
    }
    proj.boardRimCornerQuads.forEachIndexed { idx, bc ->
      checkVec3(bc.normal3d, "boardCorner[$idx].normal")
      checkFloat(bc.depthZ, "boardCorner[$idx].depthZ")
      checkOffset(bc.quad.topLeft, "boardCorner[$idx].tl")
      checkOffset(bc.quad.bottomRight, "boardCorner[$idx].br")
    }
    proj.spineProfileSamples.forEachIndexed { idx, sp ->
      checkFloat(sp.u, "profile[$idx].u")
      checkFloat(sp.localX, "profile[$idx].x")
      checkFloat(sp.localZ, "profile[$idx].z")
      checkVec3(sp.normalLocal, "profile[$idx].n")
      checkFloat(sp.curvature, "profile[$idx].k")
    }
    listOf(proj.spineTopEndCap, proj.spineBottomEndCap).forEach { cap ->
      checkFloat(cap.depthZ, "endCap(top=${cap.isTop}).depthZ")
      cap.quads.forEachIndexed { qIdx, q ->
        q.vertices3d.forEachIndexed { vIdx, v -> checkVec3(v, "endCap(top=${cap.isTop})[$qIdx].v[$vIdx]") }
        checkVec3(q.normal3d, "endCap(top=${cap.isTop})[$qIdx].n")
        checkVec3(q.center3d, "endCap(top=${cap.isTop})[$qIdx].c")
        checkFloat(q.depthZ, "endCap(top=${cap.isTop})[$qIdx].z")
        checkOffset(q.quad.topLeft, "endCap(top=${cap.isTop})[$qIdx].tl")
        checkOffset(q.quad.bottomRight, "endCap(top=${cap.isTop})[$qIdx].br")
      }
    }
    checkFloat(proj.visibleCurvedSpineDepthZ, "visibleCurvedSpineDepthZ")
    checkFloat(proj.grooveWidthPx, "grooveWidthPx")
    checkFloat(proj.frontGrooveDepthPx, "frontGrooveDepthPx")
    checkFloat(proj.backGrooveDepthPx, "backGrooveDepthPx")
    proj.grooveProfileSamples.forEachIndexed { idx, gp ->
      checkFloat(gp.u, "grooveProfile[$idx].u")
      checkFloat(gp.dxFromSpine, "grooveProfile[$idx].dx")
      checkFloat(gp.frontOffsetZ, "grooveProfile[$idx].frontOff")
      checkFloat(gp.backOffsetZ, "grooveProfile[$idx].backOff")
      checkFloat(gp.frontSlopeDzDx, "grooveProfile[$idx].frontSlope")
      checkFloat(gp.backSlopeDzDx, "grooveProfile[$idx].backSlope")
      checkVec3(gp.frontNormalLocal, "grooveProfile[$idx].frontN")
      checkVec3(gp.backNormalLocal, "grooveProfile[$idx].backN")
    }
    (proj.frontGrooveSegments + proj.backGrooveSegments).forEachIndexed { idx, gs ->
      checkFloat(gs.uStart, "grooveSeg[$idx].uStart")
      checkFloat(gs.uEnd, "grooveSeg[$idx].uEnd")
      checkFloat(gs.depthFracMid, "grooveSeg[$idx].dMid")
      checkFloat(gs.depthFracStart, "grooveSeg[$idx].dStart")
      checkFloat(gs.depthFracEnd, "grooveSeg[$idx].dEnd")
      gs.vertices3d.forEachIndexed { vIdx, v -> checkVec3(v, "grooveSeg[$idx].v[$vIdx]") }
      checkVec3(gs.normal3d, "grooveSeg[$idx].n")
      checkVec3(gs.normalStart3d, "grooveSeg[$idx].n0")
      checkVec3(gs.normalEnd3d, "grooveSeg[$idx].n1")
      checkFloat(gs.depthZ, "grooveSeg[$idx].depthZ")
      checkFloat(gs.facingRatio, "grooveSeg[$idx].facing")
      checkOffset(gs.quad.topLeft, "grooveSeg[$idx].tl")
      checkOffset(gs.quad.bottomRight, "grooveSeg[$idx].br")
    }

    checkFloat(proj.shadow.centerX, "shadow.centerX")
    checkFloat(proj.shadow.contactBiasX, "shadow.contactBiasX")
    checkFloat(proj.shadow.spanPx, "shadow.spanPx")
    checkFloat(proj.shadow.groundY, "shadow.groundY")
    checkFloat(proj.shadow.bookBottomY, "shadow.bookBottomY")
    checkFloat(proj.shadow.depthSpreadPx, "shadow.depthSpreadPx")
    checkFloat(proj.shadow.opacityFactor, "shadow.opacityFactor")
    checkFloat(proj.boundsLeft, "boundsLeft")
    checkFloat(proj.boundsTop, "boundsTop")
    checkFloat(proj.boundsRight, "boundsRight")
    checkFloat(proj.boundsBottom, "boundsBottom")
  }

  // 1. Continuidade de vértices compartilhados entre faces adjacentes
  @Test
  fun sharedVerticesAlignAcrossAdjoiningFacesWithoutSeams() {
    val poses =
      listOf(
        BookStage3dPose(-28f, 15f),
        BookStage3dPose(45f, -18f),
        BookStage3dPose(135f, 22f),
        BookStage3dPose(215f, -10f),
        BookStage3dPose(310f, 0f),
      )

    for (pose in poses) {
      val proj =
        calculateBookStage3dProjection(
          widthPx = 360f,
          heightPx = 540f,
          thicknessPx = 72f,
          pose = pose,
        )

      // Front cover spine edge == Spine front edge
      assertEquals(proj.frontFace.vertices3d[0], proj.spineFace.vertices3d[1])
      assertEquals(proj.frontFace.vertices3d[3], proj.spineFace.vertices3d[2])
      assertEquals(proj.frontFace.quad.topLeft, proj.spineFace.quad.topRight)
      assertEquals(proj.frontFace.quad.bottomLeft, proj.spineFace.quad.bottomRight)

      // Back cover spine edge == Spine back edge
      assertEquals(proj.backFace.vertices3d[1], proj.spineFace.vertices3d[0])
      assertEquals(proj.backFace.vertices3d[2], proj.spineFace.vertices3d[3])
      assertEquals(proj.backFace.quad.topRight, proj.spineFace.quad.topLeft)
      assertEquals(proj.backFace.quad.bottomRight, proj.spineFace.quad.bottomLeft)

      // Crowned spine segments chain seamlessly from Back hinge to Front hinge
      val segments = proj.spineSegments
      assertEquals(BookStage3dDefaults.SPINE_SEGMENT_COUNT, segments.size)
      assertEquals(proj.backFace.quad.topRight, segments.first().quad.topLeft)
      assertEquals(proj.backFace.quad.bottomRight, segments.first().quad.bottomLeft)
      assertEquals(proj.frontFace.quad.topLeft, segments.last().quad.topRight)
      assertEquals(proj.frontFace.quad.bottomLeft, segments.last().quad.bottomRight)
      for (i in 0 until segments.lastIndex) {
        assertEquals(segments[i].quad.topRight, segments[i + 1].quad.topLeft)
        assertEquals(segments[i].quad.bottomRight, segments[i + 1].quad.bottomLeft)
      }

      // Page block edges meet seamlessly along fore-top and fore-bottom edges
      assertEquals(proj.foreEdgePagesFace.vertices3d[0], proj.topEdgePagesFace.vertices3d[2])
      assertEquals(proj.foreEdgePagesFace.vertices3d[1], proj.topEdgePagesFace.vertices3d[1])
      assertEquals(proj.foreEdgePagesFace.vertices3d[3], proj.bottomEdgePagesFace.vertices3d[1])
      assertEquals(proj.foreEdgePagesFace.vertices3d[2], proj.bottomEdgePagesFace.vertices3d[2])

      // Board rims share outer corners with Front & Back covers
      val frontTopRim = proj.faces.first { it.role == BookStageFaceRole.FRONT_BOARD_TOP_RIM }
      val frontForeRim = proj.faces.first { it.role == BookStageFaceRole.FRONT_BOARD_FORE_RIM }
      val frontBottomRim = proj.faces.first { it.role == BookStageFaceRole.FRONT_BOARD_BOTTOM_RIM }
      assertEquals(proj.frontFace.quad.topLeft, frontTopRim.quad.bottomLeft)
      assertEquals(proj.frontFace.quad.topRight, frontTopRim.quad.bottomRight)
      assertEquals(proj.frontFace.quad.topRight, frontForeRim.quad.topLeft)
      assertEquals(proj.frontFace.quad.bottomRight, frontForeRim.quad.bottomLeft)
      assertEquals(proj.frontFace.quad.bottomLeft, frontBottomRim.quad.topLeft)
      assertEquals(proj.frontFace.quad.bottomRight, frontBottomRim.quad.topRight)

      // Overhang lips share exact fore-edge seam with front overhang top/bottom lips
      val frontTopLip = proj.faces.first { it.role == BookStageFaceRole.FRONT_OVERHANG_TOP_LIP }
      val frontForeLip = proj.faces.first { it.role == BookStageFaceRole.FRONT_OVERHANG_FORE_LIP }
      val frontBottomLip = proj.faces.first { it.role == BookStageFaceRole.FRONT_OVERHANG_BOTTOM_LIP }
      assertEquals(frontTopLip.quad.topLeft, frontForeLip.quad.topRight)
      assertEquals(frontBottomLip.quad.bottomLeft, frontForeLip.quad.bottomRight)
      assertEquals(frontTopLip.vertices3d[2], proj.topEdgePagesFace.vertices3d[3])
      assertEquals(frontTopLip.vertices3d[3], proj.topEdgePagesFace.vertices3d[2])
      assertEquals(frontBottomLip.vertices3d[0], proj.bottomEdgePagesFace.vertices3d[1])
      assertEquals(frontBottomLip.vertices3d[1], proj.bottomEdgePagesFace.vertices3d[0])
    }
  }

  // 2. Periodicidade entre 0° e 360°
  @Test
  fun yawPeriodicityMatchesAtZero360MultiplesAndNegativeEquivalents() {
    val yawPairs =
      listOf(
        0f to 360f,
        0f to 720f,
        0f to -360f,
        -28f to 332f,
        90f to 450f,
        215f to -145f,
      )
    val pitches = listOf(0f, 15f, -22f)

    for (pitch in pitches) {
      for ((yawA, yawB) in yawPairs) {
        val projA =
          calculateBookStage3dProjection(
            widthPx = 320f,
            heightPx = 480f,
            thicknessPx = 64f,
            pose = BookStage3dPose(yawA, pitch),
          )
        val projB =
          calculateBookStage3dProjection(
            widthPx = 320f,
            heightPx = 480f,
            thicknessPx = 64f,
            pose = BookStage3dPose(yawB, pitch),
          )

        assertEquals(projA.pose.normalizedYawDeg, projB.pose.normalizedYawDeg, 1e-4f)
        for (i in projA.outerVertices3d.indices) {
          assertEquals(0f, dist3d(projA.outerVertices3d[i], projB.outerVertices3d[i]), 1e-3f)
          assertEquals(0f, dist2d(projA.outerVertices2d[i], projB.outerVertices2d[i]), 1e-3f)
        }
        for (i in projA.pageVertices3d.indices) {
          assertEquals(0f, dist3d(projA.pageVertices3d[i], projB.pageVertices3d[i]), 1e-3f)
          assertEquals(0f, dist2d(projA.pageVertices2d[i], projB.pageVertices2d[i]), 1e-3f)
        }
        assertEquals(
          projA.visibleOrderedFaces.map { it.role },
          projB.visibleOrderedFaces.map { it.role },
        )
        assertEquals(projA.shadow.centerX, projB.shadow.centerX, 1e-3f)
        assertEquals(projA.shadow.groundY, projB.shadow.groundY, 1e-3f)
        assertEquals(projA.shadow.spanPx, projB.shadow.spanPx, 1e-3f)
      }
    }
  }

  // 3. Ausência de valores NaN ou Infinity
  @Test
  fun neverProducesNaNOrInfinityAcrossSweepsAndDegenerateInputs() {
    for (yaw in -720..720 step 15) {
      for (pitch in -90..90 step 15) {
        val proj =
          calculateBookStage3dProjection(
            widthPx = 360f,
            heightPx = 540f,
            thicknessPx = 68f,
            pose = BookStage3dPose(yaw.toFloat(), pitch.toFloat()),
          )
        assertAllFinite(proj, "sweep yaw=$yaw pitch=$pitch")
      }
    }

    val edgeCases =
      listOf(
        calculateBookStage3dProjection(0f, 0f, 0f, BookStage3dPose(Float.NaN, Float.POSITIVE_INFINITY)),
        calculateBookStage3dProjection(-50f, -100f, -10f, BookStage3dPose(Float.NEGATIVE_INFINITY, Float.NaN)),
        calculateBookStage3dProjection(10f, 10f, 2f, BookStage3dPose(-28f, 15f), cameraDistPx = 1f, shadowGapPx = 0f),
        calculateBookStage3dProjection(1200f, 1800f, 260f, BookStage3dPose(270f, 26f)),
      )
    edgeCases.forEachIndexed { idx, proj -> assertAllFinite(proj, "edgeCase[$idx]") }
  }

  // 4. Visibilidade correta das faces em ângulos-chave e consistência de winding
  @Test
  fun faceVisibilityMatchesKeyOrientationsAndVisibleQuadsWindClockwise() {
    // 0° front straight-on
    val frontStraight = calculateBookStage3dProjection(360f, 540f, 70f, BookStage3dPose(0f, 0f))
    assertTrue(frontStraight.frontFace.isVisible)
    assertTrue(frontStraight.frontFace.facingRatio > 0.99f)
    assertFalse(frontStraight.backFace.isVisible)
    assertFalse(frontStraight.spineFace.isVisible)
    assertFalse(frontStraight.foreEdgePagesFace.isVisible)
    assertFalse(frontStraight.topEdgePagesFace.isVisible)
    assertFalse(frontStraight.bottomEdgePagesFace.isVisible)

    // Default 3/4 view (-28°, +15°): Front + Spine + Top edge visible
    val threeQuarter = calculateBookStage3dProjection(360f, 540f, 70f, BookStage3dPose())
    assertTrue(threeQuarter.frontFace.isVisible)
    assertTrue(threeQuarter.spineFace.isVisible)
    assertTrue(threeQuarter.topEdgePagesFace.isVisible)
    assertTrue(threeQuarter.spineSegments.any { it.isVisible })
    assertFalse(threeQuarter.backFace.isVisible)
    assertFalse(threeQuarter.foreEdgePagesFace.isVisible)
    assertFalse(threeQuarter.bottomEdgePagesFace.isVisible)

    // +35°, -15°: Front + Fore-edge + Bottom edge visible
    val foreBottomView = calculateBookStage3dProjection(360f, 540f, 70f, BookStage3dPose(35f, -15f))
    assertTrue(foreBottomView.frontFace.isVisible)
    assertTrue(foreBottomView.foreEdgePagesFace.isVisible)
    assertTrue(foreBottomView.bottomEdgePagesFace.isVisible)
    assertFalse(foreBottomView.backFace.isVisible)
    assertFalse(foreBottomView.spineFace.isVisible)
    assertFalse(foreBottomView.topEdgePagesFace.isVisible)

    // +90° fore-edge straight-on
    val foreStraight = calculateBookStage3dProjection(360f, 540f, 70f, BookStage3dPose(90f, 0f))
    assertTrue(foreStraight.foreEdgePagesFace.isVisible)
    assertTrue(foreStraight.foreEdgePagesFace.facingRatio > 0.99f)
    assertFalse(foreStraight.frontFace.isVisible)
    assertFalse(foreStraight.backFace.isVisible)
    assertFalse(foreStraight.spineFace.isVisible)

    // 180° back straight-on
    val backStraight = calculateBookStage3dProjection(360f, 540f, 70f, BookStage3dPose(180f, 0f))
    assertTrue(backStraight.backFace.isVisible)
    assertTrue(backStraight.backFace.facingRatio > 0.99f)
    assertFalse(backStraight.frontFace.isVisible)
    assertFalse(backStraight.spineFace.isVisible)
    assertFalse(backStraight.foreEdgePagesFace.isVisible)

    // 270° (-90°) spine straight-on
    val spineStraight = calculateBookStage3dProjection(360f, 540f, 70f, BookStage3dPose(270f, 0f))
    assertTrue(spineStraight.spineFace.isVisible)
    assertTrue(spineStraight.spineFace.facingRatio > 0.99f)
    assertTrue(spineStraight.spineSegments.all { it.isVisible })
    assertFalse(spineStraight.frontFace.isVisible)
    assertFalse(spineStraight.backFace.isVisible)
    assertFalse(spineStraight.foreEdgePagesFace.isVisible)

    // Verify ALL 18 face roles become visible at least once and ALWAYS have clockwise screen winding when visible
    val seenVisibleRoles = mutableSetOf<BookStageFaceRole>()
    for (yaw in 0 until 360 step 15) {
      for (pitch in listOf(-26f, -15f, 0f, 15f, 26f)) {
        val proj = calculateBookStage3dProjection(360f, 540f, 72f, BookStage3dPose(yaw.toFloat(), pitch))
        for (face in proj.faces) {
          if (face.isVisible) {
            seenVisibleRoles.add(face.role)
            assertTrue(
              "${face.role} visible at yaw=$yaw pitch=$pitch must have clockwise positive screen area, was ${face.quad.signedScreenArea()}",
              face.quad.signedScreenArea() > 0f,
            )
            assertTrue(
              "${face.role} visible at yaw=$yaw pitch=$pitch must have positive facingRatio",
              face.facingRatio > 0f,
            )
          }
        }
        for (seg in proj.spineSegments) {
          if (seg.isVisible) {
            assertTrue(
              "spineSeg[${seg.index}] visible at yaw=$yaw pitch=$pitch must have positive screen area, was ${seg.quad.signedScreenArea()}",
              seg.quad.signedScreenArea() > 0f,
            )
          }
        }
      }
    }
    assertEquals(
      "Every BookStageFaceRole should be visible across the full 360° x ±26° range",
      BookStageFaceRole.entries.toSet(),
      seenVisibleRoles,
    )
  }

  // 5. Ordenação de profundidade coerente
  @Test
  fun visibleFacesFollowCoherentDepthLayerAndPaintersOrdering() {
    for (yaw in 0 until 360 step 15) {
      for (pitch in listOf(-20f, 0f, 20f)) {
        val proj =
          calculateBookStage3dProjection(
            widthPx = 360f,
            heightPx = 540f,
            thicknessPx = 72f,
            pose = BookStage3dPose(yaw.toFloat(), pitch),
          )
        val ordered = proj.visibleOrderedFaces
        assertTrue(ordered.isNotEmpty())
        assertTrue(ordered.all { it.isVisible })

        for (i in 0 until ordered.lastIndex) {
          val cur = ordered[i]
          val nxt = ordered[i + 1]
          assertTrue(
            "DepthLayer violated at yaw=$yaw pitch=$pitch: $cur before $nxt",
            cur.depthLayer.priority <= nxt.depthLayer.priority,
          )
          if (cur.depthLayer.priority == nxt.depthLayer.priority) {
            assertTrue(
              "Painter's Z order violated at yaw=$yaw pitch=$pitch: ${cur.role} (${cur.depthZ}) before ${nxt.role} (${nxt.depthZ})",
              cur.depthZ >= nxt.depthZ - 1e-4f,
            )
          }
        }
      }
    }

    // Specific 3/4 view order: TOP_EDGE_PAGES (RECESSED_PAGES) renders before FRONT_COVER / SPINE (OUTER)
    val threeQuarter = calculateBookStage3dProjection(360f, 540f, 72f, BookStage3dPose(-28f, 15f))
    val orderedRoles = threeQuarter.visibleOrderedFaces.map { it.role }
    assertTrue(
      orderedRoles.indexOf(BookStageFaceRole.TOP_EDGE_PAGES) <
        orderedRoles.indexOf(BookStageFaceRole.FRONT_COVER),
    )
    assertTrue(
      orderedRoles.indexOf(BookStageFaceRole.TOP_EDGE_PAGES) <
        orderedRoles.indexOf(BookStageFaceRole.SPINE),
    )
  }

  // 6. Espessura proporcional à quantidade de páginas (e fallback)
  @Test
  fun thicknessScalesProportionallyWithPageCountAndFallbacks() {
    val coverWidthPx = 420f
    val density = 3f
    val t60 = calculateStageBookThicknessPx(coverWidthPx, totalPages = 60, densityScale = density)
    val t250 = calculateStageBookThicknessPx(coverWidthPx, totalPages = 250, densityScale = density)
    val t600 = calculateStageBookThicknessPx(coverWidthPx, totalPages = 600, densityScale = density)
    val t950 = calculateStageBookThicknessPx(coverWidthPx, totalPages = 950, densityScale = density)

    assertTrue("Expected t60 ($t60) < t250 ($t250)", t60 < t250)
    assertTrue("Expected t250 ($t250) < t600 ($t600)", t250 < t600)
    assertTrue("Expected t600 ($t600) < t950 ($t950)", t600 < t950)

    val tNull = calculateStageBookThicknessPx(coverWidthPx, totalPages = null, densityScale = density)
    val tZero = calculateStageBookThicknessPx(coverWidthPx, totalPages = 0, densityScale = density)
    val tNegative = calculateStageBookThicknessPx(coverWidthPx, totalPages = -40, densityScale = density)
    assertEquals(tNull, tZero, 1e-4f)
    assertEquals(tNull, tNegative, 1e-4f)
    assertTrue("Fallback thickness ($tNull) must sit strictly between t60 and t950", tNull > t60 && tNull < t950)

    // Verify pageBlockDepthPx and fore-edge projected thickness grow monotonically with page thickness
    val proj60 = calculateBookStage3dProjection(coverWidthPx, 630f, t60, BookStage3dPose(40f, 12f))
    val proj950 = calculateBookStage3dProjection(coverWidthPx, 630f, t950, BookStage3dPose(40f, 12f))
    assertTrue(proj60.pageBlockDepthPx < proj950.pageBlockDepthPx)
    assertTrue(proj60.foreEdgePagesFace.quad.signedScreenArea() < proj950.foreEdgePagesFace.quad.signedScreenArea())
  }

  // 7. Recuo e contenção estrita do miolo dentro das abas da capa dura
  @Test
  fun recessedPageBlockRemainsStrictlyInsideHardcoverShell() {
    val configs =
      listOf(
        Triple(360f, 540f, 36f), // thin book
        Triple(360f, 540f, 105f), // thick book
        Triple(240f, 360f, 24f), // compact
      )

    for ((w, h, t) in configs) {
      val proj =
        calculateBookStage3dProjection(
          widthPx = w,
          heightPx = h,
          thicknessPx = t,
          pose = BookStage3dPose(0f, 0f), // unrotated local axes align with X/Y/Z
        )
      assertTrue(proj.pageBlockWidthPx > 0f && proj.pageBlockWidthPx < proj.widthPx)
      assertTrue(proj.pageBlockHeightPx > 0f && proj.pageBlockHeightPx < proj.heightPx)
      assertTrue(proj.pageBlockDepthPx > 0f && proj.pageBlockDepthPx < proj.thicknessPx)

      assertTrue(proj.frontBoardThicknessPx > 0f)
      assertTrue(proj.backBoardThicknessPx > 0f)
      assertTrue(proj.spineInsetPx > 0f)
      assertTrue(proj.overhangForePx > 0f)
      assertTrue(proj.overhangVertPx > 0f)

      val minOuterX = proj.outerVertices3d.minOf { it.x }
      val maxOuterX = proj.outerVertices3d.maxOf { it.x }
      val minOuterY = proj.outerVertices3d.minOf { it.y }
      val maxOuterY = proj.outerVertices3d.maxOf { it.y }
      val minOuterZ = proj.outerVertices3d.minOf { it.z }
      val maxOuterZ = proj.outerVertices3d.maxOf { it.z }

      for (v in proj.pageVertices3d) {
        assertTrue("Page X=${v.x} must be strictly > spine outer X=$minOuterX", v.x > minOuterX)
        assertTrue("Page X=${v.x} must be strictly < fore outer X=$maxOuterX", v.x < maxOuterX)
        assertTrue("Page Y=${v.y} must be strictly > top outer Y=$minOuterY", v.y > minOuterY)
        assertTrue("Page Y=${v.y} must be strictly < bottom outer Y=$maxOuterY", v.y < maxOuterY)
        assertTrue("Page Z=${v.z} must be strictly > front outer Z=$minOuterZ", v.z > minOuterZ)
        assertTrue("Page Z=${v.z} must be strictly < back outer Z=$maxOuterZ", v.z < maxOuterZ)
      }
    }

    // Even with huge requested board targets / overhangs, clamping protects non-degenerate inner page block
    val clampedProj =
      calculateBookStage3dProjection(
        widthPx = 300f,
        heightPx = 450f,
        thicknessPx = 40f,
        pose = BookStage3dPose(0f, 0f),
        boardOverhangPx = 200f,
        frontBoardTargetPx = 100f,
        backBoardTargetPx = 100f,
      )
    assertTrue(clampedProj.pageBlockWidthPx > 0f && clampedProj.pageBlockWidthPx < 300f)
    assertTrue(clampedProj.pageBlockHeightPx > 0f && clampedProj.pageBlockHeightPx < 450f)
    assertTrue(clampedProj.pageBlockDepthPx > 0f && clampedProj.pageBlockDepthPx < 40f)
  }

  // 8. Comportamento nos extremos de pitch e clamping em ±26°
  @Test
  fun pitchExtremesAndClampingBehaveCleanly() {
    val atMin = calculateBookStage3dProjection(360f, 540f, 70f, BookStage3dPose(0f, -26f))
    val belowMin = calculateBookStage3dProjection(360f, 540f, 70f, BookStage3dPose(0f, -65f))
    val atMax = calculateBookStage3dProjection(360f, 540f, 70f, BookStage3dPose(0f, +26f))
    val aboveMax = calculateBookStage3dProjection(360f, 540f, 70f, BookStage3dPose(0f, +90f))

    assertEquals(BookStage3dPose.MIN_PITCH_DEG, belowMin.pose.clampedPitchDeg, 1e-4f)
    assertEquals(BookStage3dPose.MAX_PITCH_DEG, aboveMax.pose.clampedPitchDeg, 1e-4f)
    assertEquals(atMin.outerVertices2d, belowMin.outerVertices2d)
    assertEquals(atMax.outerVertices2d, aboveMax.outerVertices2d)

    // Positive pitch +26° tilts top edge toward camera -> TOP_EDGE_PAGES visible, BOTTOM hidden
    assertTrue(atMax.topEdgePagesFace.isVisible)
    assertFalse(atMax.bottomEdgePagesFace.isVisible)

    // Negative pitch -26° tilts bottom edge toward camera -> BOTTOM_EDGE_PAGES visible, TOP hidden
    assertTrue(atMin.bottomEdgePagesFace.isVisible)
    assertFalse(atMin.topEdgePagesFace.isVisible)
  }

  // 9. Ausência de descontinuidades em varredura contínua de yaw (0°..360° a cada 15°)
  @Test
  fun yawSweepIn15DegreeStepsHasNoDiscontinuities() {
    val widthPx = 360f
    val heightPx = 540f
    val thicknessPx = 72f

    for (pitch in listOf(0f, 15f, -15f)) {
      val projections =
        (0..360 step 15).map { yaw ->
          calculateBookStage3dProjection(
            widthPx = widthPx,
            heightPx = heightPx,
            thicknessPx = thicknessPx,
            pose = BookStage3dPose(yaw.toFloat(), pitch),
          )
        }

      for (stepIdx in 0 until projections.lastIndex) {
        val prev = projections[stepIdx]
        val next = projections[stepIdx + 1]

        // Max 2D displacement for any outer vertex over a 15° rotation around Y (~0.2618 rad)
        val maxVertexJump2d =
          prev.outerVertices2d.indices.maxOf { vIdx ->
            dist2d(prev.outerVertices2d[vIdx], next.outerVertices2d[vIdx])
          }
        assertTrue(
          "Unexpected 2D vertex jump ($maxVertexJump2d) at step $stepIdx (pitch=$pitch)",
          maxVertexJump2d < 90f,
        )

        val maxVertexJump3d =
          prev.outerVertices3d.indices.maxOf { vIdx ->
            dist3d(prev.outerVertices3d[vIdx], next.outerVertices3d[vIdx])
          }
        assertTrue(
          "Unexpected 3D vertex jump ($maxVertexJump3d) at step $stepIdx (pitch=$pitch)",
          maxVertexJump3d < 70f,
        )

        // Shadow metrics must also vary smoothly and remain valid
        assertTrue(abs(next.shadow.spanPx - prev.shadow.spanPx) < 120f)
        assertTrue(abs(next.shadow.groundY - prev.shadow.groundY) < 40f)
        assertTrue(next.shadow.spanPx > 0f)
        assertTrue(next.shadow.groundY >= next.shadow.bookBottomY)
        assertTrue(next.shadow.opacityFactor in 0.45f..1f)
      }
    }
  }

  // 10. Continuidade curva da lombada (8dp), cantos 16dp e contenção concêntrica do miolo curvo
  @Test
  fun curvedSpineWrapAndConcentricPageCornersStayContinuouslyBounded() {
    val coverW = 468f
    val coverH = 702f
    val thickness = 110f
    val spineR = 24f // ~8dp @ 3x
    val foreR = 48f  // ~16dp @ 3x

    val zeroPoseProj =
      calculateBookStage3dProjection(
        widthPx = coverW,
        heightPx = coverH,
        thicknessPx = thickness,
        pose = BookStage3dPose(0f, 0f),
        spineRadiusPx = spineR,
        foreRadiusPx = foreR,
      )

    // At 0° straight-on, all fore-edge corner rim quads must be culled (no horns sticking out)
    assertTrue(zeroPoseProj.boardRimCornerQuads.none { it.isVisible })

    // Concentric page radii strictly smaller than outer radii minus overhang/inset
    assertTrue(zeroPoseProj.pageForeRadiusX <= foreR - zeroPoseProj.overhangForePx + 1e-3f)
    assertTrue(zeroPoseProj.pageForeRadiusY <= foreR - zeroPoseProj.overhangVertPx + 1e-3f)
    assertTrue(zeroPoseProj.pageSpineRadiusX <= spineR - zeroPoseProj.spineInsetPx + 1e-3f)

    // Verify all visible spine corners & curved page corners maintain positive CW area across sweeps
    for (yaw in listOf(-28f, 0f, 35f, 88f, 90f, 145f, 180f, 270f)) {
      for (pitch in listOf(-15f, 0f, 15f)) {
        val proj =
          calculateBookStage3dProjection(
            widthPx = coverW,
            heightPx = coverH,
            thicknessPx = thickness,
            pose = BookStage3dPose(yaw, pitch),
            spineRadiusPx = spineR,
            foreRadiusPx = foreR,
          )
        for (cq in proj.spineTopCornerQuads + proj.spineBottomCornerQuads +
          proj.pageTopForeCornerQuads + proj.pageBottomForeCornerQuads +
          proj.pageTopSpineCornerQuads + proj.pageBottomSpineCornerQuads) {
          if (cq.isVisible) {
            assertTrue(
              "Visible curved quad at yaw=$yaw pitch=$pitch must wind CW, was ${cq.quad.signedScreenArea()}",
              cq.quad.signedScreenArea() > 0f,
            )
          }
        }
        for (bc in proj.boardRimCornerQuads) {
          if (bc.isVisible) {
            assertTrue(
              "Visible board corner quad at yaw=$yaw pitch=$pitch must wind CW, was ${bc.quad.signedScreenArea()}",
              bc.quad.signedScreenArea() > 0f,
            )
          }
        }
      }
    }

    // Verify curved spine body segments meet spineTopCornerQuads & spineBottomCornerQuads smoothly at 270°
    val spineStraight =
      calculateBookStage3dProjection(
        widthPx = coverW,
        heightPx = coverH,
        thicknessPx = thickness,
        pose = BookStage3dPose(270f, 0f),
        spineRadiusPx = spineR,
        foreRadiusPx = foreR,
      )
    assertEquals(BookStage3dDefaults.SPINE_SEGMENT_COUNT, spineStraight.curvedSpineBodySegments.size)
    assertTrue(spineStraight.spineTopCornerQuads.any { it.isVisible })
    assertTrue(spineStraight.spineBottomCornerQuads.any { it.isVisible })
    assertTrue(spineStraight.boardRimCornerQuads.none { it.isVisible })
  }

  // 11. Continuidade G0, G1 e G2 da lombada contínua, subdivisão uniforme e sagitta reduzida (R2.1)
  @Test
  fun continuousSpineAchievesG0G1G2AndUniformSubdivision() {
    val coverW = 468f
    val coverH = 702f
    val thickness = 110f
    val spineR = 24f // ~8dp @ 3x
    val foreR = 48f  // ~16dp @ 3x

    val proj =
      calculateBookStage3dProjection(
        widthPx = coverW,
        heightPx = coverH,
        thicknessPx = thickness,
        pose = BookStage3dPose(-28f, 15f),
        spineRadiusPx = spineR,
        foreRadiusPx = foreR,
      )

    assertEquals(24, BookStage3dDefaults.SPINE_SEGMENT_COUNT)
    assertEquals(16, BookStage3dDefaults.CORNER_CURVE_STEPS)
    val samples = proj.spineProfileSamples
    assertEquals(BookStage3dDefaults.SPINE_SEGMENT_COUNT + 1, samples.size)
    assertEquals(BookStage3dDefaults.CORNER_CURVE_STEPS + 1, proj.spineCornerArc8dpSamples.size)

    // G1 + G2 at back hinge (u = 0): normal == (0,0,+1), curvature k(0) == 0 matching flat BackCover
    val s0 = samples.first()
    assertEquals(0f, s0.u, 1e-5f)
    assertEquals(0f, s0.normalLocal.x, 1e-4f)
    assertEquals(0f, s0.normalLocal.y, 1e-4f)
    assertEquals(1f, s0.normalLocal.z, 1e-4f)
    assertEquals(0f, s0.curvature, 1e-4f)

    // G1 + G2 across apex (u = 0.5): normal == (-1,0,0), curvature strictly positive & symmetric
    val midIdx = samples.size / 2
    val sMid = samples[midIdx]
    assertEquals(0.5f, sMid.u, 1e-5f)
    assertEquals(-1f, sMid.normalLocal.x, 1e-4f)
    assertEquals(0f, sMid.normalLocal.z, 1e-4f)
    assertTrue("Apex curvature must be positive", sMid.curvature > 0f)
    assertEquals(samples[midIdx - 1].curvature, samples[midIdx + 1].curvature, 1e-4f)

    // G1 + G2 at front hinge (u = 1): normal == (0,0,-1), curvature k(1) == 0 matching flat FrontCover
    val sLast = samples.last()
    assertEquals(1f, sLast.u, 1e-5f)
    assertEquals(0f, sLast.normalLocal.x, 1e-4f)
    assertEquals(0f, sLast.normalLocal.y, 1e-4f)
    assertEquals(-1f, sLast.normalLocal.z, 1e-4f)
    assertEquals(0f, sLast.curvature, 1e-4f)

    // Smooth tangent progression across all 16 strips (eliminating the 75.5-degree hinge kink)
    for (i in 0 until samples.lastIndex) {
      val dot = samples[i].normalLocal.dot(samples[i + 1].normalLocal).coerceIn(-1f, 1f)
      val stepDeg = Math.toDegrees(kotlin.math.acos(dot.toDouble())).toFloat()
      assertTrue("Strip $i angle jump $stepDeg deg too large", stepDeg < 25f)
    }

    // Curvature-adaptive hybrid arc-length + angle chords stay strictly positive and well-bounded
    val chordLens =
      (0 until midIdx).map { i ->
        hypot(samples[i + 1].localX - samples[i].localX, samples[i + 1].localZ - samples[i].localZ)
      }
    assertTrue("All spine strip chords must be > 0.25px, min=${chordLens.min()}", chordLens.min() > 0.25f)
    val ratio = chordLens.max() / chordLens.min().coerceAtLeast(1e-5f)
    assertTrue("Half-spine arc chord ratio must stay well-bounded, max/min=$ratio", ratio < 30f)

    // Sagitta accuracy of 12-step corner arcs
    val stepAngle = (Math.PI * 0.5 / BookStage3dDefaults.CORNER_CURVE_STEPS)
    val sagitta8dp = spineR * (1.0 - kotlin.math.cos(stepAngle * 0.5))
    val sagitta16dp = foreR * (1.0 - kotlin.math.cos(stepAngle * 0.5))
    assertTrue("8dp sagitta ($sagitta8dp) must be < 0.06 px", sagitta8dp < 0.06)
    assertTrue("16dp sagitta ($sagitta16dp) must be < 0.12 px", sagitta16dp < 0.12)

    // G0 vertex closure across all spine body, corner, end-cap, and page-corner junctions
    val body = proj.curvedSpineBodySegments
    assertEquals(BookStage3dDefaults.SPINE_SEGMENT_COUNT, body.size)
    for (i in 0 until body.lastIndex) {
      assertEquals(0f, dist3d(body[i].vertices3d[1], body[i + 1].vertices3d[0]), 1e-3f)
      assertEquals(0f, dist3d(body[i].vertices3d[2], body[i + 1].vertices3d[3]), 1e-3f)
    }
    val cSteps = BookStage3dDefaults.CORNER_CURVE_STEPS
    for (i in body.indices) {
      val topBase = proj.spineTopCornerQuads[i * cSteps]
      val botBase = proj.spineBottomCornerQuads[i * cSteps]
      // Body top (TL, TR) == top corner k=0 bottom (BL, BR)
      assertEquals(0f, dist3d(body[i].vertices3d[0], topBase.vertices3d[3]), 1e-3f)
      assertEquals(0f, dist3d(body[i].vertices3d[1], topBase.vertices3d[2]), 1e-3f)
      // Body bottom (BL, BR) == bot corner k=0 top (TL, TR)
      assertEquals(0f, dist3d(body[i].vertices3d[3], botBase.vertices3d[0]), 1e-3f)
      assertEquals(0f, dist3d(body[i].vertices3d[2], botBase.vertices3d[1]), 1e-3f)
    }

    // EndCap FRONT_INNER_CHEEK & BACK_INNER_CHEEK share exact 3D vertices with pageTopSpineCornerQuads / pageBottomSpineCornerQuads
    val topFrontCheeks = proj.spineTopEndCap.quads.filter { it.partKind == BookStageSpineEndCapPartKind.FRONT_INNER_CHEEK }
    val topBackCheeks = proj.spineTopEndCap.quads.filter { it.partKind == BookStageSpineEndCapPartKind.BACK_INNER_CHEEK }
    assertEquals(cSteps, topFrontCheeks.size)
    assertEquals(cSteps, topBackCheeks.size)
    for (k in 0 until cSteps) {
      val pq = proj.pageTopSpineCornerQuads[k] // [b0, b1, f1, f0]
      val f0 = pq.vertices3d[3]
      val f1 = pq.vertices3d[2]
      val b0 = pq.vertices3d[0]
      val b1 = pq.vertices3d[1]
      val fcVerts = topFrontCheeks[k].vertices3d
      val bcVerts = topBackCheeks[k].vertices3d
      assertTrue("Top front cheek [$k] must share page f0", fcVerts.any { dist3d(it, f0) < 1e-3f })
      assertTrue("Top front cheek [$k] must share page f1", fcVerts.any { dist3d(it, f1) < 1e-3f })
      assertTrue("Top back cheek [$k] must share page b0", bcVerts.any { dist3d(it, b0) < 1e-3f })
      assertTrue("Top back cheek [$k] must share page b1", bcVerts.any { dist3d(it, b1) < 1e-3f })
    }
  }

  // 12. Desacoplamento de culling/ordenação da lombada curva, fechamento das extremidades e poses críticas R2.0
  @Test
  fun decoupledCurvedSpineVisibilityAndEndCapsCloseCriticalPoses() {
    val coverW = 468f
    val coverH = 702f
    val thickness = 110f
    val spineR = 24f
    val foreR = 48f

    fun projectAt(yaw: Float, pitch: Float) =
      calculateBookStage3dProjection(
        widthPx = coverW,
        heightPx = coverH,
        thicknessPx = thickness,
        pose = BookStage3dPose(yaw, pitch),
        spineRadiusPx = spineR,
        foreRadiusPx = foreR,
      )

    // Grazing poses where flat SPINE face is culled yet curved spine wrap visibility & order stay physically exact
    val p0 = projectAt(0f, 0f)
    assertFalse(p0.spineFace.isVisible)
    assertFalse(p0.spineRendersAfterFrontCover)

    val p2 = projectAt(2f, 0f)
    assertFalse(p2.spineFace.isVisible)
    assertFalse(p2.spineRendersAfterFrontCover)

    val p355 = projectAt(355f, 0f)
    assertFalse(p355.spineFace.isVisible)
    assertTrue(p355.hasVisibleCurvedSpine)
    assertTrue(p355.curvedSpineBodySegments.any { it.isVisible })
    assertTrue(p355.spineRendersAfterFrontCover)

    val p180 = projectAt(180f, 0f)
    assertFalse(p180.spineFace.isVisible)
    assertFalse(p180.spineRendersAfterBackCover)

    val p178 = projectAt(178f, 0f)
    assertFalse(p178.spineFace.isVisible)
    assertFalse(p178.spineRendersAfterBackCover)

    val p185 = projectAt(185f, 0f)
    assertFalse(p185.spineFace.isVisible)
    assertTrue(p185.hasVisibleCurvedSpine)
    assertTrue(p185.curvedSpineBodySegments.any { it.isVisible })
    assertTrue(p185.spineRendersAfterBackCover)

    // Critical 3/4 views + EndCap exposure
    val pTop34 = projectAt(-28f, 15f)
    assertTrue(pTop34.hasVisibleCurvedSpine)
    assertTrue(pTop34.spineRendersAfterFrontCover)
    assertTrue(pTop34.spineTopEndCap.isVisible)
    assertTrue(pTop34.spineTopCornerQuads.count { it.isVisible } >= 100)

    val pBot34 = projectAt(-32f, -16f)
    assertTrue(pBot34.hasVisibleCurvedSpine)
    assertTrue(pBot34.spineRendersAfterFrontCover)
    assertTrue(pBot34.spineBottomEndCap.isVisible)
    assertTrue(pBot34.spineBottomCornerQuads.any { it.isVisible })

    val pForeBot = projectAt(35f, -15f)
    assertTrue(pForeBot.frontFace.isVisible)
    assertTrue(pForeBot.foreEdgePagesFace.isVisible)
    assertTrue(pForeBot.bottomEdgePagesFace.isVisible)
    assertFalse(pForeBot.spineFace.isVisible)
    assertFalse(pForeBot.spineRendersAfterFrontCover)

    val pBackBot = projectAt(215f, -15f)
    assertTrue(pBackBot.backFace.isVisible)
    assertTrue(pBackBot.spineBottomEndCap.isVisible)
    assertTrue(pBackBot.spineRendersAfterBackCover)

    val pSpine = projectAt(270f, 0f)
    assertTrue(pSpine.curvedSpineBodySegments.all { it.isVisible })
    assertTrue(pSpine.spineTopCornerQuads.any { it.isVisible })
    assertTrue(pSpine.spineBottomCornerQuads.any { it.isVisible })

    val pFore = projectAt(90f, 0f)
    assertFalse(pFore.hasVisibleCurvedSpine)
    assertFalse(
      pFore.spineTopEndCap.quads.any {
        it.isVisible && it.partKind == BookStageSpineEndCapPartKind.HEADBAND_STEP_WALL
      },
    )
    assertTrue(
      projectAt(270f, 15f).spineTopEndCap.quads.any {
        it.isVisible && it.partKind == BookStageSpineEndCapPartKind.HEADBAND_STEP_WALL
      },
    )

    // Verify ALL 5 BookStageSpineEndCapPartKind types exist, wind CW, match normal3d, and become visible across sweep
    val seenCapKinds = mutableSetOf<BookStageSpineEndCapPartKind>()
    assertEquals(
      BookStageSpineEndCapPartKind.entries.toSet(),
      pTop34.spineTopEndCap.quads.map { it.partKind }.toSet(),
    )
    assertEquals(
      BookStageSpineEndCapPartKind.entries.toSet(),
      pBot34.spineBottomEndCap.quads.map { it.partKind }.toSet(),
    )

    for (yaw in 0 until 360 step 5) {
      for (pitch in listOf(-26f, -15f, 0f, 15f, 26f)) {
        val proj = projectAt(yaw.toFloat(), pitch)
        assertAllFinite(proj, "sweep5 yaw=$yaw pitch=$pitch")
        for (seg in proj.curvedSpineBodySegments) {
          if (seg.isVisible) {
            assertTrue(seg.quad.signedScreenArea() > 0f)
            val v = seg.vertices3d
            assertTrue(((v[3] - v[0]).cross(v[1] - v[0])).dot(seg.normal3d) > 0f)
          }
        }
        for (cq in proj.spineTopCornerQuads + proj.spineBottomCornerQuads +
          proj.pageTopForeCornerQuads + proj.pageBottomForeCornerQuads +
          proj.pageTopSpineCornerQuads + proj.pageBottomSpineCornerQuads) {
          if (cq.isVisible) {
            assertTrue(cq.quad.signedScreenArea() > 0f)
            val v = cq.vertices3d
            assertTrue(((v[3] - v[0]).cross(v[1] - v[0])).dot(cq.normal3d) > 0f)
          }
        }
        for (cap in listOf(proj.spineTopEndCap, proj.spineBottomEndCap)) {
          for (q in cap.quads) {
            if (q.isVisible) {
              seenCapKinds.add(q.partKind)
              assertTrue(q.quad.signedScreenArea() > 0f)
              val v = q.vertices3d
              assertTrue(((v[3] - v[0]).cross(v[1] - v[0])).dot(q.normal3d) > 0f)
            }
          }
        }
      }
    }
    assertEquals(BookStageSpineEndCapPartKind.entries.toSet(), seenCapKinds)

    // Physical thickness preservation (60p .. 950p) with continuous spine
    val t60 = calculateStageBookThicknessPx(coverW, 60, densityScale = 3f)
    val t950 = calculateStageBookThicknessPx(coverW, 950, densityScale = 3f)
    val pThick60 = calculateBookStage3dProjection(coverW, coverH, t60, BookStage3dPose(-28f, 15f), spineR, foreR)
    val pThick950 = calculateBookStage3dProjection(coverW, coverH, t950, BookStage3dPose(-28f, 15f), spineR, foreR)
    assertTrue(pThick60.spineCrownDepthPx < pThick950.spineCrownDepthPx)
    assertTrue(pThick60.pageBlockDepthPx < pThick950.pageBlockDepthPx)
  }

  // 13. Continuidade das normais de contorno do miolo curvo e suavidade C1 da curva de iluminacao (R2.3)
  @Test
  fun pageCornerBoundaryNormalsAndLightingCurveAreContinuousR23() {
    val coverW = 468f
    val coverH = 702f
    val thickness = 110f
    val spineR = 24f
    val foreR = 48f

    for (pose in listOf(
      BookStage3dPose(35f, -15f),
      BookStage3dPose(-28f, 15f),
      BookStage3dPose(90f, 0f),
      BookStage3dPose(-32f, -16f),
    )) {
      val proj =
        calculateBookStage3dProjection(
          widthPx = coverW,
          heightPx = coverH,
          thicknessPx = thickness,
          pose = pose,
          spineRadiusPx = spineR,
          foreRadiusPx = foreR,
        )

      val cornerPatches =
        listOf(
          proj.pageTopForeCornerQuads,
          proj.pageBottomForeCornerQuads,
          proj.pageTopSpineCornerQuads,
          proj.pageBottomSpineCornerQuads,
        )
      for (patch in cornerPatches) {
        assertEquals(BookStage3dDefaults.CORNER_CURVE_STEPS, patch.size)
        for (k in patch.indices) {
          assertEquals(1f, patch[k].normalStart3d.length(), 1e-4f)
          assertEquals(1f, patch[k].normalEnd3d.length(), 1e-4f)
          if (k < patch.lastIndex) {
            assertEquals(
              0f,
              dist3d(patch[k].normalEnd3d, patch[k + 1].normalStart3d),
              1e-4f,
            )
          }
        }
      }

      // Straight-face boundaries match outer corner arc endpoint normals identically (C0 normal field)
      assertEquals(0f, dist3d(proj.pageTopForeCornerQuads.first().normalStart3d, proj.pageForeCenterFace.normal3d), 1e-4f)
      assertEquals(0f, dist3d(proj.pageTopForeCornerQuads.last().normalEnd3d, proj.pageTopCenterFace.normal3d), 1e-4f)
      assertEquals(0f, dist3d(proj.pageBottomForeCornerQuads.first().normalStart3d, proj.pageForeCenterFace.normal3d), 1e-4f)
      assertEquals(0f, dist3d(proj.pageBottomForeCornerQuads.last().normalEnd3d, proj.pageBottomCenterFace.normal3d), 1e-4f)
      assertEquals(0f, dist3d(proj.pageTopSpineCornerQuads.last().normalEnd3d, proj.pageTopCenterFace.normal3d), 1e-4f)
      assertEquals(0f, dist3d(proj.pageBottomSpineCornerQuads.last().normalEnd3d, proj.pageBottomCenterFace.normal3d), 1e-4f)
    }

    // Lighting sweep in 1-degree increments around a rounded corner must be strictly C0/C1 smooth (no plateau jump)
    var prevMix: Float? = null
    for (deg in 0..90) {
      val rad = (deg.toDouble() * PI / 180.0).toFloat()
      val n = StageVec3(cos(rad), sin(rad), -0.35f).normalized()
      val mix =
        BookStage3dLighting.signedSurfaceShadingMix(
          normal3d = n,
          lightStrength = 0.19f,
          shadowStrength = 0.26f,
        )
      prevMix?.let { prev ->
        val delta = abs(mix - prev)
        assertTrue("Unexpected lighting step $delta at deg=$deg (prev=$prev, mix=$mix)", delta < 0.025f)
      }
      prevMix = mix
    }

    // Opposite normals (-Y top vs +Y bottom) remain strictly separated across light/shadow
    val topMix = BookStage3dLighting.signedSurfaceShadingMix(StageVec3(0f, -1f, -0.25f).normalized())
    val botMix = BookStage3dLighting.signedSurfaceShadingMix(StageVec3(0f, +1f, -0.25f).normalized())
    assertTrue("Top normal ($topMix) must receive more key light than bottom ($botMix)", topMix > botMix + 0.15f)
  }

  // 14. French Groove G2: perfil analitico, compartilhamento exato de vertices, normal C0, end caps, sem auto-intersecao e sweep 360° (R2.4)
  @Test
  fun frenchGrooveG2ContinuityVertexSharingAndClosureR24() {
    val coverW = 408f
    val coverH = 612f
    val spineR = 24f
    val foreR = 48f

    val proj =
      calculateBookStage3dProjection(
        widthPx = coverW,
        heightPx = coverH,
        thicknessPx = 78f,
        pose = BookStage3dPose(-28f, 15f),
        spineRadiusPx = spineR,
        foreRadiusPx = foreR,
      )

    assertAllFinite(proj, "groove-hero")
    assertEquals(spineR, proj.grooveWidthPx, 1e-3f)
    assertEquals(BookStage3dDefaults.GROOVE_SEGMENT_COUNT + 1, proj.grooveProfileSamples.size)
    assertEquals(BookStage3dDefaults.GROOVE_SEGMENT_COUNT, proj.frontGrooveSegments.size)
    assertEquals(BookStage3dDefaults.GROOVE_SEGMENT_COUNT, proj.backGrooveSegments.size)
    assertTrue(proj.frontGrooveDepthPx > 1.5f)
    assertTrue(proj.backGrooveDepthPx > 1.2f)
    assertTrue(proj.frontGrooveDepthPx <= proj.frontBoardThicknessPx * BookStage3dDefaults.GROOVE_MAX_BOARD_DEPTH_RATIO + 1e-4f)
    assertTrue(proj.backGrooveDepthPx <= proj.backBoardThicknessPx * BookStage3dDefaults.GROOVE_MAX_BOARD_DEPTH_RATIO + 1e-4f)

    // G1/G2 boundary tangency & flush depth at groove entry (u=0) and board exit (u=1)
    val gpFirst = proj.grooveProfileSamples.first()
    val gpLast = proj.grooveProfileSamples.last()
    val gpMid = proj.grooveProfileSamples.minByOrNull { abs(it.u - 0.5f) }!!
    assertEquals(0f, gpFirst.frontOffsetZ, 1e-4f)
    assertEquals(0f, gpFirst.backOffsetZ, 1e-4f)
    assertEquals(0f, gpFirst.frontSlopeDzDx, 1e-4f)
    assertEquals(0f, gpFirst.backSlopeDzDx, 1e-4f)
    assertEquals(0f, gpLast.frontOffsetZ, 1e-4f)
    assertEquals(0f, gpLast.backOffsetZ, 1e-4f)
    assertEquals(0f, gpLast.frontSlopeDzDx, 1e-4f)
    assertEquals(0f, gpLast.backSlopeDzDx, 1e-4f)
    val uMid = gpMid.u
    val omtMid = 1f - uMid
    val analyticalWeightMid = 64f * uMid * uMid * uMid * omtMid * omtMid * omtMid
    assertEquals(proj.frontGrooveDepthPx * analyticalWeightMid, gpMid.frontOffsetZ, 1e-3f)
    assertEquals(proj.backGrooveDepthPx * analyticalWeightMid, gpMid.backOffsetZ, 1e-3f)
    assertTrue("Closest sample to u=0.5 reaches >95% max groove depth", gpMid.frontOffsetZ > proj.frontGrooveDepthPx * 0.95f)
    assertEquals(0f, dist3d(gpFirst.frontNormalLocal, StageVec3(0f, 0f, -1f)), 1e-4f)
    assertEquals(0f, dist3d(gpLast.frontNormalLocal, StageVec3(0f, 0f, -1f)), 1e-4f)
    assertEquals(0f, dist3d(gpFirst.backNormalLocal, StageVec3(0f, 0f, 1f)), 1e-4f)
    assertEquals(0f, dist3d(gpLast.backNormalLocal, StageVec3(0f, 0f, 1f)), 1e-4f)

    // Watertight 3D vertex & normal continuity across adjacent front/back strips and top/bottom corner arcs
    for (k in 0 until proj.frontGrooveSegments.lastIndex) {
      val s0 = proj.frontGrooveSegments[k]
      val s1 = proj.frontGrooveSegments[k + 1]
      assertEquals(0f, dist3d(s0.vertices3d[1], s1.vertices3d[0]), 1e-3f)
      assertEquals(0f, dist3d(s0.vertices3d[2], s1.vertices3d[3]), 1e-3f)
      assertEquals(0f, dist3d(s0.normalEnd3d, s1.normalStart3d), 1e-4f)
    }
    for (k in 0 until proj.backGrooveSegments.lastIndex) {
      val s0 = proj.backGrooveSegments[k]
      val s1 = proj.backGrooveSegments[k + 1]
      // Back winding puts uStart at indices (1,2) and uEnd at indices (0,3)
      assertEquals(0f, dist3d(s0.vertices3d[0], s1.vertices3d[1]), 1e-3f)
      assertEquals(0f, dist3d(s0.vertices3d[3], s1.vertices3d[2]), 1e-3f)
      assertEquals(0f, dist3d(s0.normalEnd3d, s1.normalStart3d), 1e-4f)
    }

    // Outer exit edges (u = 1) connect flush with top & bottom board rim trimmed quads (zero step)
    assertEquals(0f, dist2d(proj.frontGrooveSegments.last().quad.topRight, proj.frontTopRimTrimmedQuad.bottomLeft), 1e-2f)
    assertEquals(0f, dist2d(proj.frontGrooveSegments.last().quad.bottomRight, proj.frontBottomRimTrimmedQuad.topLeft), 1e-2f)

    // Top & bottom SPINE_BOARD_CORNER_RIM quads exist and match groove corner notch cleanly
    val topBoardRimCaps = proj.spineTopEndCap.quads.filter { it.partKind == BookStageSpineEndCapPartKind.SPINE_BOARD_CORNER_RIM }
    val botBoardRimCaps = proj.spineBottomEndCap.quads.filter { it.partKind == BookStageSpineEndCapPartKind.SPINE_BOARD_CORNER_RIM }
    assertTrue("Top spine-board corner rim must contain both front & back groove rims", topBoardRimCaps.size >= 2 * BookStage3dDefaults.CORNER_CURVE_STEPS)
    assertTrue("Bottom spine-board corner rim must contain both front & back groove rims", botBoardRimCaps.size >= 2 * BookStage3dDefaults.CORNER_CURVE_STEPS)

    // Front cover edge (u=1) and spine corner junction (u=0) share continuous 2D positions
    val backProj =
      calculateBookStage3dProjection(
        widthPx = coverW,
        heightPx = coverH,
        thicknessPx = 78f,
        pose = BookStage3dPose(208f, 15f),
        spineRadiusPx = spineR,
        foreRadiusPx = foreR,
      )
    assertEquals(0f, dist2d(backProj.backGrooveSegments.last().quad.topLeft, backProj.backTopRimTrimmedQuad.topLeft), 1e-2f)
    assertEquals(0f, dist2d(backProj.backGrooveSegments.last().quad.bottomLeft, backProj.backBottomRimTrimmedQuad.bottomLeft), 1e-2f)

    // Extreme book thicknesses (thin 20p / 60p through 950p) never self-intersect
    for (pages in listOf(20, 60, 180, 480, 950)) {
      val thickPx = calculateStageBookThicknessPx(coverW, pages, 3f)
      val pExt =
        calculateBookStage3dProjection(
          widthPx = coverW,
          heightPx = coverH,
          thicknessPx = thickPx,
          pose = BookStage3dPose(-28f, 15f),
          spineRadiusPx = spineR,
          foreRadiusPx = foreR,
        )
      assertAllFinite(pExt, "pages=$pages")
      assertTrue(pExt.frontGrooveDepthPx < pExt.frontBoardThicknessPx)
      assertTrue(pExt.backGrooveDepthPx < pExt.backBoardThicknessPx)
      assertTrue(pExt.frontGrooveDepthPx + pExt.backGrooveDepthPx < pExt.pageBlockDepthPx + pExt.frontBoardThicknessPx + pExt.backBoardThicknessPx)
    }

    // 360° yaw x ±24° pitch sweep: CW screen winding on every visible groove segment and all values finite
    for (yaw in listOf(0f, 35f, 90f, 135f, 180f, 208f, 215f, 270f, 315f, 332f, 355f)) {
      for (pitch in listOf(-24f, 0f, 24f)) {
        val pSweep =
          calculateBookStage3dProjection(
            widthPx = coverW,
            heightPx = coverH,
            thicknessPx = 78f,
            pose = BookStage3dPose(yaw, pitch),
            spineRadiusPx = spineR,
            foreRadiusPx = foreR,
          )
        assertAllFinite(pSweep, "sweep($yaw,$pitch)")
        for (gs in pSweep.frontGrooveSegments + pSweep.backGrooveSegments) {
          if (gs.isVisible) {
            assertTrue("Visible groove quad at ($yaw,$pitch) must have positive CW area", gs.quad.signedScreenArea() > 0f)
          }
        }
      }
    }
  }

  // 15. F2: Continuidade de culling no French Groove, oclusao luminosa no sulco, normais dos cantos 8dp e shadow centralizada
  @Test
  fun frenchGrooveCullingContinuityShadingAndUnbiasedShadowR24F2() {
    val coverW = 444f
    val coverH = 666f
    val spineR = 24f
    val foreR = 48f

    // 1. No isolated culled holes inside groove band across full 360° x ±24° sweep
    for (yaw in 0 until 360 step 5) {
      for (pitch in listOf(-24f, -15f, 0f, 15f, 24f)) {
        val proj =
          calculateBookStage3dProjection(
            widthPx = coverW,
            heightPx = coverH,
            thicknessPx = 82f,
            pose = BookStage3dPose(yaw.toFloat(), pitch),
            spineRadiusPx = spineR,
            foreRadiusPx = foreR,
          )
        fun assertNoIsolatedGap(segs: List<BookStageGrooveSegment>, label: String) {
          val firstVis = segs.indexOfFirst { it.isVisible }
          val lastVis = segs.indexOfLast { it.isVisible }
          if (firstVis >= 0 && lastVis > firstVis + 1) {
            for (i in firstVis..lastVis) {
              if (!segs[i].isVisible) {
                assertTrue(
                  "$label at yaw=$yaw pitch=$pitch has positive-area culled hole at col=$i (area=${segs[i].quad.signedScreenArea()})",
                  segs[i].quad.signedScreenArea() <= 1e-5f,
                )
              }
            }
          }
        }
        assertNoIsolatedGap(proj.frontGrooveSegments, "frontGroove")
        assertNoIsolatedGap(proj.backGrooveSegments, "backGroove")
      }
    }

    // 2. Shoulder self-occlusion keeps trough darkened even when rotated toward key or fill lights
    val tiltedBoardNormal = StageVec3(0.64f, 0f, -0.768f).normalized()
    val tiltedTroughNormal = StageVec3(0.84f, 0f, -0.542f).normalized()
    val mixPhoto =
      BookStage3dLighting.frenchGrooveShadingMix(
        normal3d = tiltedTroughNormal,
        flatBoardNormal = tiltedBoardNormal,
        depthFrac = 1.0f,
        themeTone = BookStageThemeTone.PAPER,
        isPhotoCover = true,
      )
    val mixTypo =
      BookStage3dLighting.frenchGrooveShadingMix(
        normal3d = tiltedTroughNormal,
        flatBoardNormal = tiltedBoardNormal,
        depthFrac = 1.0f,
        themeTone = BookStageThemeTone.INK,
        isPhotoCover = false,
      )
    assertTrue("Photo groove trough stays darkened under fill light (mix=$mixPhoto)", mixPhoto < -0.10f)
    assertTrue("Typo groove trough stays darkened under fill light (mix=$mixTypo)", mixTypo < -0.18f)
    assertEquals(
      0f,
      BookStage3dLighting.frenchGrooveShadingMix(
        normal3d = tiltedBoardNormal,
        flatBoardNormal = tiltedBoardNormal,
        depthFrac = 0f,
        themeTone = BookStageThemeTone.PAPER,
        isPhotoCover = true,
      ),
      1e-5f,
    )

    // 3. Spine corner normals never flip upside-down on thin (60p) or thick (950p) books
    for (pages in listOf(60, 480, 950)) {
      val tPx = calculateStageBookThicknessPx(coverW, pages, 3f)
      val proj =
        calculateBookStage3dProjection(
          widthPx = coverW,
          heightPx = coverH,
          thicknessPx = tPx,
          pose = BookStage3dPose(0f, 0f),
          spineRadiusPx = spineR,
          foreRadiusPx = foreR,
        )
      for (cq in proj.spineTopCornerQuads) {
        assertTrue("Top spine corner normal Y (${cq.normal3d.y}) must stay <= 0 at pages=$pages", cq.normal3d.y <= 1e-4f)
      }
      for (cq in proj.spineBottomCornerQuads) {
        assertTrue("Bottom spine corner normal Y (${cq.normal3d.y}) must stay >= 0 at pages=$pages", cq.normal3d.y >= -1e-4f)
      }
    }

    // 4. Straight-on contact shadow bias stays centered without vertex-density left skew, while tilted poses shift naturally
    val straightShadow =
      calculateBookStage3dProjection(
        widthPx = coverW,
        heightPx = coverH,
        thicknessPx = 82f,
        pose = BookStage3dPose(0f, 0f),
        spineRadiusPx = spineR,
        foreRadiusPx = foreR,
      ).shadow
    assertTrue(
      "Straight-on contactBiasX (${straightShadow.contactBiasX}) must stay centered within ±12px (no vertex-density skew)",
      abs(straightShadow.contactBiasX) <= 12f,
    )
    val rightCornerLowShadow =
      calculateBookStage3dProjection(
        widthPx = coverW,
        heightPx = coverH,
        thicknessPx = 82f,
        pose = BookStage3dPose(-28f, -15f),
        spineRadiusPx = spineR,
        foreRadiusPx = foreR,
      ).shadow
    val leftCornerLowShadow =
      calculateBookStage3dProjection(
        widthPx = coverW,
        heightPx = coverH,
        thicknessPx = 82f,
        pose = BookStage3dPose(35f, -15f),
        spineRadiusPx = spineR,
        foreRadiusPx = foreR,
      ).shadow
    assertTrue(
      "Poses with lower left vs lower right resting corners shift shadow oppositely (left=${leftCornerLowShadow.contactBiasX}, right=${rightCornerLowShadow.contactBiasX})",
      leftCornerLowShadow.contactBiasX < -1f &&
        rightCornerLowShadow.contactBiasX > 1f,
    )
  }

  @Test
  fun r25CurvedSpineArcLengthVisibilityAndWovenHeadbandGeometry() {
    val coverW = 440f
    val coverH = 660f
    val spineR = 24f
    val foreR = 48f

    // 1. Arc-length parameterization across curvedSpineBodySegments is exact, monotonic, and continuous
    val proj270 =
      calculateBookStage3dProjection(
        widthPx = coverW,
        heightPx = coverH,
        thicknessPx = 86f,
        pose = BookStage3dPose(270f, 0f),
        spineRadiusPx = spineR,
        foreRadiusPx = foreR,
      )
    assertTrue(
      "Curved spine arc length (${proj270.spineArcLengthPx}) should exceed straight chord thickness (${proj270.thicknessPx})",
      proj270.spineArcLengthPx > proj270.thicknessPx,
    )
    assertEquals(BookStage3dDefaults.SPINE_SEGMENT_COUNT, proj270.curvedSpineBodySegments.size)
    assertEquals(0f, proj270.curvedSpineBodySegments.first().arcStart, 1e-4f)
    assertEquals(1f, proj270.curvedSpineBodySegments.last().arcEnd, 1e-4f)
    for (i in proj270.curvedSpineBodySegments.indices) {
      val seg = proj270.curvedSpineBodySegments[i]
      assertTrue("arcEnd > arcStart at seg=$i", seg.arcEnd > seg.arcStart)
      if (i + 1 < proj270.curvedSpineBodySegments.size) {
        assertEquals(
          "Continuous arc boundary between seg $i and ${i + 1}",
          seg.arcEnd,
          proj270.curvedSpineBodySegments[i + 1].arcStart,
          1e-5f,
        )
      }
    }

    // 2. Across spine-facing 360 sweep (185°..355°) & pitches (±15°), visible curved spine strips retain real arc coverage
    // without collapsing like the old flat secant chord; fore-edge poses keep spine occluded.
    for (pitch in listOf(-15f, 0f, 15f)) {
      for (yaw in 190..350 step 10) {
        val proj =
          calculateBookStage3dProjection(
            widthPx = coverW,
            heightPx = coverH,
            thicknessPx = 86f,
            pose = BookStage3dPose(yaw.toFloat(), pitch),
            spineRadiusPx = spineR,
            foreRadiusPx = foreR,
          )
        val visSegs = proj.curvedSpineBodySegments.filter { it.isVisible }
        assertTrue("Curved spine must stay visible at yaw=$yaw pitch=$pitch", proj.hasVisibleCurvedSpine && visSegs.isNotEmpty())
        val visArcSpan = visSegs.sumOf { (it.arcEnd - it.arcStart).toDouble() }.toFloat()
        assertTrue(
          "Visible spine arc span ($visArcSpan) too small at yaw=$yaw pitch=$pitch",
          visArcSpan >= 0.10f,
        )
        if (yaw in 210..330) {
          assertTrue(
            "Primary spine-facing angles must keep majority of spine text arc visible ($visArcSpan at yaw=$yaw)",
            visArcSpan >= 0.55f,
          )
        }
      }
      val foreProj90 =
        calculateBookStage3dProjection(
          widthPx = coverW,
          heightPx = coverH,
          thicknessPx = 86f,
          pose = BookStage3dPose(90f, pitch),
          spineRadiusPx = spineR,
          foreRadiusPx = foreR,
        )
      assertTrue(
        "Direct fore-edge yaw=90.0 pitch=$pitch must occlude curved spine body segments",
        foreProj90.curvedSpineBodySegments.none { it.isVisible },
      )
      for (obliqueForeYaw in listOf(45f, 75f, 105f, 135f)) {
        val foreProj =
          calculateBookStage3dProjection(
            widthPx = coverW,
            heightPx = coverH,
            thicknessPx = 86f,
            pose = BookStage3dPose(obliqueForeYaw, pitch),
            spineRadiusPx = spineR,
            foreRadiusPx = foreR,
          )
        val hingeArc = foreProj.curvedSpineBodySegments.filter { it.isVisible }.sumOf { (it.arcEnd - it.arcStart).toDouble() }
        assertTrue(
          "Oblique fore-edge yaw=$obliqueForeYaw pitch=$pitch must not expose typography band ($hingeArc)",
          hingeArc < 0.08,
        )
      }
    }

    // 3. Woven headband (trancelim) geometry present in both top and bottom spine end caps,
    // stays recessed inside board rims, scales cleanly with page count (60p..950p), and faces camera on open tilts
    val thinProjTop =
      calculateBookStage3dProjection(
        widthPx = coverW,
        heightPx = coverH,
        thicknessPx = calculateStageBookThicknessPx(coverW, 60, 4f),
        pose = BookStage3dPose(270f, 18f),
        spineRadiusPx = spineR,
        foreRadiusPx = foreR,
      )
    val thickProjTop =
      calculateBookStage3dProjection(
        widthPx = coverW,
        heightPx = coverH,
        thicknessPx = calculateStageBookThicknessPx(coverW, 950, 4f),
        pose = BookStage3dPose(270f, 18f),
        spineRadiusPx = spineR,
        foreRadiusPx = foreR,
      )
    val thickProjBot =
      calculateBookStage3dProjection(
        widthPx = coverW,
        heightPx = coverH,
        thicknessPx = thickProjTop.thicknessPx,
        pose = BookStage3dPose(270f, -18f),
        spineRadiusPx = spineR,
        foreRadiusPx = foreR,
      )

    val topBands = thickProjTop.spineTopEndCap.quads.filter { it.partKind == BookStageSpineEndCapPartKind.WOVEN_HEADBAND }
    val botBands = thickProjBot.spineBottomEndCap.quads.filter { it.partKind == BookStageSpineEndCapPartKind.WOVEN_HEADBAND }
    val thinTopBands = thinProjTop.spineTopEndCap.quads.filter { it.partKind == BookStageSpineEndCapPartKind.WOVEN_HEADBAND }
    assertTrue("Top woven headband quads should exist", topBands.size >= 16)
    assertTrue("Bottom woven headband quads should exist", botBands.size >= 16)
    assertTrue("Thin 60p book retains woven headband geometry", thinTopBands.size >= 16)

    // Stripe alternation and physical containment inside board height (-halfH..+halfH)
    assertTrue("Headband includes alternating terracotta & off-white stripes", topBands.any { it.stripeIndex % 2 == 0 } && topBands.any { it.stripeIndex % 2 == 1 })
    val halfH = coverH * 0.5f
    for (q in topBands + botBands) {
      for (v in q.vertices3d) {
        assertTrue(
          "Headband must remain inside protective board top/bottom height (y=${v.y} vs halfH=$halfH)",
          abs(v.y) <= halfH + 0.05f,
        )
      }
    }

    // Thick 950p headband (rotated to yaw=270 -> thickness maps to world X) must span wider than thin 60p headband
    val thinMaxSpanX = thinTopBands.maxOf { q -> q.vertices3d.maxOf { it.x } } - thinTopBands.minOf { q -> q.vertices3d.minOf { it.x } }
    val thickMaxSpanX = topBands.maxOf { q -> q.vertices3d.maxOf { it.x } } - topBands.minOf { q -> q.vertices3d.minOf { it.x } }
    assertTrue("Thick 950p headband thickness span ($thickMaxSpanX) exceeds 60p span ($thinMaxSpanX)", thickMaxSpanX > thinMaxSpanX * 1.4f)

    // Open-end tilt reveals page edge & headband without false opposite-end page-face visibility
    assertTrue("Top page edge visible at pitch=+18", thickProjTop.pageTopCenterFace.isVisible)
    assertFalse("Bottom page edge occluded at pitch=+18", thickProjTop.pageBottomCenterFace.isVisible)
    assertTrue("Top headband has visible strips at 270/+18", topBands.count { it.isVisible } >= 8)

    assertTrue("Bottom page edge visible at pitch=-18", thickProjBot.pageBottomCenterFace.isVisible)
    assertFalse("Top page edge occluded at pitch=-18", thickProjBot.pageTopCenterFace.isVisible)
    assertTrue("Bottom headband has visible strips at 270/-18", botBands.count { it.isVisible } >= 8)
  }

  // 16. R2.6: Headband compacto em D, continuidade UV zFrontInner..zBackInner, zero colisao com cejas e suavidade 24x16
  @Test
  fun r26UpperSpineJunctionCompactHeadbandAndSmoothArchRegression() {
    val coverW = 468f
    val coverH = 702f
    val spineR = 24f
    val foreR = 48f

    for (pages in listOf(60, 480, 950)) {
      val thickPx = calculateStageBookThicknessPx(coverW, pages, 3f)
      val localProj =
        calculateBookStage3dProjection(
          widthPx = coverW,
          heightPx = coverH,
          thicknessPx = thickPx,
          pose = BookStage3dPose(0f, 0f),
          spineRadiusPx = spineR,
          foreRadiusPx = foreR,
        )
      assertAllFinite(localProj, "r26-local-pages-$pages")
      assertEquals(24, localProj.curvedSpineBodySegments.size)
      assertEquals(16, BookStage3dDefaults.CORNER_CURVE_STEPS)

      val topBands =
        localProj.spineTopEndCap.quads.filter { it.partKind == BookStageSpineEndCapPartKind.WOVEN_HEADBAND }
      val botBands =
        localProj.spineBottomEndCap.quads.filter { it.partKind == BookStageSpineEndCapPartKind.WOVEN_HEADBAND }
      assertEquals("24 cols x 3 D-profile rows = 72 top headband quads", 72, topBands.size)
      assertEquals("24 cols x 3 D-profile rows = 72 bottom headband quads", 72, botBands.size)

      // Continuous UV tiling [0..1] x {0..0.28, 0.28..0.76, 0.76..1.0}
      assertEquals(0f, topBands.minOf { it.uStart }, 1e-4f)
      assertEquals(1f, topBands.maxOf { it.uEnd }, 1e-4f)
      assertEquals(0f, topBands.minOf { it.vStart }, 1e-4f)
      assertEquals(1f, topBands.maxOf { it.vEnd }, 1e-4f)

      // Strict containment inside protective board height in local book coordinates (< halfH)
      val halfH = coverH * 0.5f
      for (q in topBands + botBands) {
        assertTrue(q.uEnd > q.uStart)
        assertTrue(q.vEnd > q.vStart)
        for (v in q.vertices3d) {
          assertTrue(
            "R2.6 headband must stay strictly inside outer board rims for pages=$pages (y=${v.y} vs halfH=$halfH)",
            abs(v.y) < halfH - 0.1f,
          )
        }
      }

      // 3/4 oblique sweep across both top (+15) and bottom (-15): all visible headband quads wind CW
      for (yaw in listOf(0f, 30f, 45f, 60f, 270f, 300f, 330f, 355f)) {
        for (pitch in listOf(-15f, 15f)) {
          val pOblique =
            calculateBookStage3dProjection(
              widthPx = coverW,
              heightPx = coverH,
              thicknessPx = thickPx,
              pose = BookStage3dPose(yaw, pitch),
              spineRadiusPx = spineR,
              foreRadiusPx = foreR,
            )
          assertAllFinite(pOblique, "r26-$pages-$yaw-$pitch")
          val activeBands =
            if (pitch > 0f) {
              pOblique.spineTopEndCap.quads.filter { it.partKind == BookStageSpineEndCapPartKind.WOVEN_HEADBAND && it.isVisible }
            } else {
              pOblique.spineBottomEndCap.quads.filter { it.partKind == BookStageSpineEndCapPartKind.WOVEN_HEADBAND && it.isVisible }
            }
          assertTrue("Visible headband quads expected at pages=$pages yaw=$yaw pitch=$pitch", activeBands.isNotEmpty())
          for (hb in activeBands) {
            assertTrue("Visible R2.6 headband quad must wind CW", hb.quad.signedScreenArea() > 0f)
          }
        }
      }
    }
  }

  // 17. R2.6-F1: Encaixe curvo do headband e tailband na lombada interna, normal correta da HEADBAND_STEP_WALL e zero clipping
  @Test
  fun r26f1HeadbandFollowsCurvedSpineHollowWithZeroGapOrClippingRegression() {
    val coverW = 468f
    val coverH = 702f
    val halfW = coverW * 0.5f
    val halfH = coverH * 0.5f
    val spineR = 24f
    val foreR = 48f
    val overhang = 7.2f
    val frontTarget = 7.5f
    val backTarget = 6.3f

    for (pages in listOf(60, 480, 950)) {
      val thickPx = calculateStageBookThicknessPx(coverW, pages, 3f)
      val p0 =
        calculateBookStage3dProjection(
          widthPx = coverW,
          heightPx = coverH,
          thicknessPx = thickPx,
          pose = BookStage3dPose(0f, 0f),
          boardOverhangPx = overhang,
          frontBoardTargetPx = frontTarget,
          backBoardTargetPx = backTarget,
          spineRadiusPx = spineR,
          foreRadiusPx = foreR,
        )
      assertAllFinite(p0, "r26f1-local-$pages")
      val rimEdgeX = -halfW + p0.spineRadiusPx
      val zFrontInner = p0.frontFace.vertices3d.first().z + p0.frontBoardThicknessPx
      val zBackInner = p0.backFace.vertices3d.first().z - p0.backBoardThicknessPx

      for (isTop in listOf(true, false)) {
        val label = if (isTop) "headband" else "tailband"
        val cap = if (isTop) p0.spineTopEndCap else p0.spineBottomEndCap
        val ySign = if (isTop) -1f else +1f

        // 1. HEADBAND_STEP_WALL outward normal must point into the spine hollow (-X, ySign * +Y), not inverted toward fore-edge
        val stepWalls = cap.quads.filter { it.partKind == BookStageSpineEndCapPartKind.HEADBAND_STEP_WALL }
        assertTrue("Expected HEADBAND_STEP_WALL quads for $label pages=$pages", stepWalls.isNotEmpty())
        for (sw in stepWalls) {
          assertTrue(
            "HEADBAND_STEP_WALL normal.x must point toward spine hollow (-X) for $label pages=$pages, got ${sw.normal3d}",
            sw.normal3d.x < -0.1f,
          )
          assertTrue(
            "HEADBAND_STEP_WALL normal.y must face outward end ($ySign) for $label pages=$pages, got ${sw.normal3d}",
            ySign * sw.normal3d.y > 0.1f,
          )
        }

        // 2. WOVEN_HEADBAND spans exact [zFrontInner..zBackInner] without piercing either board
        val bands = cap.quads.filter { it.partKind == BookStageSpineEndCapPartKind.WOVEN_HEADBAND }
        assertEquals(72, bands.size)
        val minZ = bands.minOf { q -> q.vertices3d.minOf { it.z } }
        val maxZ = bands.maxOf { q -> q.vertices3d.maxOf { it.z } }
        assertEquals("Exact front board inner Z match for $label pages=$pages", zFrontInner, minZ, 0.05f)
        assertEquals("Exact back board inner Z match for $label pages=$pages", zBackInner, maxZ, 0.05f)

        // 3. Outer foot (v=0) and outer shoulder (v=0.30) hug strictly inside rimEdgeX (zero exposed gap toward pages)
        val outerWall = bands.filter { it.vStart == 0f }
        assertEquals(24, outerWall.size)
        var endShoulderX = Float.NEGATIVE_INFINITY
        var midShoulderX = Float.POSITIVE_INFINITY
        var endFootX = Float.NEGATIVE_INFINITY
        var midFootX = Float.POSITIVE_INFINITY

        for (q in outerWall) {
          // Determine outer shoulder (highest |y|) and outer foot (lowest |y|) vertices in this quad
          val shoulderVerts = q.vertices3d.filter { abs(it.y) > halfH - overhang * 0.96f }
          val footVerts = q.vertices3d.filter { abs(it.y) <= halfH - overhang * 0.96f }
          assertTrue("Expected shoulder vertices for $label col=${q.stripeIndex}", shoulderVerts.isNotEmpty())
          assertTrue("Expected foot vertices for $label col=${q.stripeIndex}", footVerts.isNotEmpty())

          for (v in shoulderVerts) {
            assertTrue(
              "Shoulder must tuck inside rimEdgeX for $label pages=$pages col=${q.stripeIndex} (x=${v.x} vs rim=$rimEdgeX)",
              v.x < rimEdgeX - 0.1f,
            )
            val endOff = (halfH - abs(v.y)).coerceIn(0f, spineR)
            val sinA = (1f - endOff / spineR).coerceIn(0f, 1f)
            val cosA = kotlin.math.sqrt((1f - sinA * sinA).coerceAtLeast(0f))
            val boardInnerX = -halfW + spineR * (1f - cosA)
            assertTrue(
              "Shoulder must clear board corner rim for $label pages=$pages col=${q.stripeIndex} (x=${v.x} vs boardInner=$boardInnerX)",
              v.x > boardInnerX + 0.25f,
            )
          }
          for (v in footVerts) {
            assertTrue(
              "Foot must tuck inside rimEdgeX for $label pages=$pages col=${q.stripeIndex} (x=${v.x} vs rim=$rimEdgeX)",
              v.x < rimEdgeX - 1.0f,
            )
            assertTrue(
              "Foot must stay inside pageLeftX for $label pages=$pages col=${q.stripeIndex}",
              v.x > -halfW + p0.spineInsetPx + 0.25f,
            )
          }

          if (q.stripeIndex == 0 || q.stripeIndex == 23) {
            endShoulderX = maxOf(endShoulderX, shoulderVerts.maxOf { it.x })
            endFootX = maxOf(endFootX, footVerts.maxOf { it.x })
          }
          if (q.stripeIndex == 11 || q.stripeIndex == 12) {
            midShoulderX = minOf(midShoulderX, shoulderVerts.minOf { it.x })
            midFootX = minOf(midFootX, footVerts.minOf { it.x })
          }
        }

        // Curved hollow tracking: mid-spine tucks deeper toward -X than board ends
        assertTrue(
          "Mid-spine shoulder ($midShoulderX) must follow spine curve deeper than ends ($endShoulderX) for $label pages=$pages",
          midShoulderX < endShoulderX - 0.5f,
        )
        assertTrue(
          "Mid-spine foot ($midFootX) must follow spine curve deeper than ends ($endFootX) for $label pages=$pages",
          midFootX < endFootX - 0.5f,
        )

        // 4. Strict vertical containment inside protective board rims (cejas)
        for (q in bands) {
          for (v in q.vertices3d) {
            assertTrue(
              "Headband vertex must remain strictly inside halfH ($halfH) for $label pages=$pages (y=${v.y})",
              abs(v.y) < halfH - 0.1f,
            )
          }
        }
      }

      // 5. Full requested angle sweep (0, 30, 45, 60, 90, 150, 180, 270 x 0, +15, -15)
      for (yaw in listOf(0f, 30f, 45f, 60f, 90f, 150f, 180f, 270f)) {
        for (pitch in listOf(0f, 15f, -15f)) {
          val pSweep =
            calculateBookStage3dProjection(
              widthPx = coverW,
              heightPx = coverH,
              thicknessPx = thickPx,
              pose = BookStage3dPose(yaw, pitch),
              boardOverhangPx = overhang,
              frontBoardTargetPx = frontTarget,
              backBoardTargetPx = backTarget,
              spineRadiusPx = spineR,
              foreRadiusPx = foreR,
            )
          assertAllFinite(pSweep, "r26f1-$pages-$yaw-$pitch")
          val allVis =
            (pSweep.spineTopEndCap.quads + pSweep.spineBottomEndCap.quads)
              .filter { it.partKind == BookStageSpineEndCapPartKind.WOVEN_HEADBAND && it.isVisible }
          for (hb in allVis) {
            assertTrue("Visible R2.6-F1 headband/tailband quad must wind CW", hb.quad.signedScreenArea() > 0f)
          }
        }
      }
    }
  }

  // 18. R2.6-A: Fechamento interno curvo (SPINE_INNER_LINER), conexao sem vao ao headband/tailband e estabilidade em angulos rasantes
  @Test
  fun r26aSpineInnerLinerAndGrazingCornerContinuityRegression() {
    val coverW = 468f
    val coverH = 702f
    val halfW = coverW * 0.5f
    val halfH = coverH * 0.5f
    val spineR = 24f
    val foreR = 48f
    val overhang = 7.2f
    val frontTarget = 7.5f
    val backTarget = 6.3f
    val cornerSteps = BookStage3dDefaults.CORNER_CURVE_STEPS
    val bandCols = BookStage3dDefaults.SPINE_SEGMENT_COUNT

    for (pages in listOf(60, 480, 950)) {
      val thickPx = calculateStageBookThicknessPx(coverW, pages, 3f)
      val p0 =
        calculateBookStage3dProjection(
          widthPx = coverW,
          heightPx = coverH,
          thicknessPx = thickPx,
          pose = BookStage3dPose(0f, 0f),
          boardOverhangPx = overhang,
          frontBoardTargetPx = frontTarget,
          backBoardTargetPx = backTarget,
          spineRadiusPx = spineR,
          foreRadiusPx = foreR,
        )
      assertAllFinite(p0, "r26a-local-$pages")
      val rimEdgeX = -halfW + p0.spineRadiusPx
      val zFrontInner = p0.frontFace.vertices3d.first().z + p0.frontBoardThicknessPx
      val zBackInner = p0.backFace.vertices3d.first().z - p0.backBoardThicknessPx

      // Verify local corner patch normals never invert vertically relative to top/bottom end
      for (isTop in listOf(true, false)) {
        val ySign = if (isTop) -1f else +1f
        val corners = if (isTop) p0.spineTopCornerQuads else p0.spineBottomCornerQuads
        assertEquals(bandCols * cornerSteps, corners.size)
        for (cq in corners) {
          assertTrue(
            "Local spine corner normal.y must not flip opposite ySign=$ySign (pages=$pages, n=${cq.normal3d})",
            ySign * cq.normal3d.y >= -1e-4f,
          )
        }
      }

      for (isTop in listOf(true, false)) {
        val label = if (isTop) "headband" else "tailband"
        val ySign = if (isTop) -1f else +1f
        val cap = if (isTop) p0.spineTopEndCap else p0.spineBottomEndCap
        val liners = cap.quads.filter { it.partKind == BookStageSpineEndCapPartKind.SPINE_INNER_LINER }
        val bands = cap.quads.filter { it.partKind == BookStageSpineEndCapPartKind.WOVEN_HEADBAND }
        assertEquals("24 cols x 2 rows = 48 SPINE_INNER_LINER quads for $label pages=$pages", bandCols * 2, liners.size)

        // Exact Z closure between both boards (no end gaps at f = 0, 1)
        val minZ = liners.minOf { q -> q.vertices3d.minOf { it.z } }
        val maxZ = liners.maxOf { q -> q.vertices3d.maxOf { it.z } }
        assertEquals("SPINE_INNER_LINER front Z flush for $label pages=$pages", zFrontInner, minZ, 0.05f)
        assertEquals("SPINE_INNER_LINER back Z flush for $label pages=$pages", zBackInner, maxZ, 0.05f)

        // Strict vertical and horizontal containment inside board rims and spine rimEdgeX
        for (q in liners) {
          for (v in q.vertices3d) {
            assertTrue(
              "SPINE_INNER_LINER must stay inside halfH ($halfH) for $label pages=$pages (y=${v.y})",
              abs(v.y) < halfH - 0.05f,
            )
            assertTrue(
              "SPINE_INNER_LINER must stay inside rimEdgeX ($rimEdgeX) for $label pages=$pages (x=${v.x})",
              v.x <= rimEdgeX + 1e-3f,
            )
          }
        }

        // Exact watertight attachment between SPINE_INNER_LINER collar (vStart=0.5) and WOVEN_HEADBAND shoulder (vStart=0.30)
        val collarRow = liners.filter { it.vStart == 0.5f }.sortedBy { it.stripeIndex }
        val crestRow = bands.filter { it.vStart == 0.30f }.sortedBy { it.stripeIndex }
        assertEquals(bandCols, collarRow.size)
        assertEquals(bandCols, crestRow.size)
        var endInnerX = Float.NEGATIVE_INFINITY
        var midInnerX = Float.POSITIVE_INFINITY
        for (col in 0 until bandCols) {
          val cq = collarRow[col]
          val bq = crestRow[col]
          // Inward normal points toward cavity opening (+X, ySign * +Y)
          assertTrue(
            "SPINE_INNER_LINER collar normal.x must point into cavity (+X) for $label col=$col got ${cq.normal3d}",
            cq.normal3d.x > 0.05f,
          )
          assertTrue(
            "SPINE_INNER_LINER collar normal.y must face outward end ($ySign) for $label col=$col got ${cq.normal3d}",
            ySign * cq.normal3d.y > 0.05f,
          )
          // Shared shoulder vertices match exactly (distance <= 1e-3)
          val sharedMatches =
            bq.vertices3d.count { bv -> cq.vertices3d.any { cv -> dist3d(bv, cv) <= 1e-3f } }
          assertTrue(
            "SPINE_INNER_LINER collar must share both posterior shoulder vertices with WOVEN_HEADBAND ($label pages=$pages col=$col matches=$sharedMatches)",
            sharedMatches >= 2,
          )
          // Track spine curvature along Z using the upper inner rim vertices (higher |y| than shoulder)
          val rimVerts = cq.vertices3d.filter { v -> bq.vertices3d.none { bv -> dist3d(bv, v) <= 1e-3f } }
          assertTrue("Expected rim vertices on liner collar col=$col", rimVerts.isNotEmpty())
          if (col == 0 || col == bandCols - 1) {
            endInnerX = maxOf(endInnerX, rimVerts.maxOf { it.x })
          }
          if (col == 11 || col == 12) {
            midInnerX = minOf(midInnerX, rimVerts.minOf { it.x })
          }
        }
        assertTrue(
          "SPINE_INNER_LINER mid-spine ($midInnerX) must follow spine bulge deeper than board ends ($endInnerX) for $label pages=$pages",
          midInnerX < endInnerX - 0.25f,
        )
      }

      // Visibility discipline: culled from exterior spine (yaw=270, pitch=0), visible inside cavity (yaw=45/90/150, pitch=±15)
      val pExtSpine =
        calculateBookStage3dProjection(
          widthPx = coverW,
          heightPx = coverH,
          thicknessPx = thickPx,
          pose = BookStage3dPose(270f, 0f),
          boardOverhangPx = overhang,
          frontBoardTargetPx = frontTarget,
          backBoardTargetPx = backTarget,
          spineRadiusPx = spineR,
          foreRadiusPx = foreR,
        )
      assertFalse(
        "SPINE_INNER_LINER collar must be culled from exterior spine view (270/0) for pages=$pages",
        (pExtSpine.spineTopEndCap.quads + pExtSpine.spineBottomEndCap.quads).any {
          it.partKind == BookStageSpineEndCapPartKind.SPINE_INNER_LINER && it.vStart == 0.5f && it.isVisible
        },
      )
      for (yaw in listOf(45f, 90f, 150f)) {
        for (pitch in listOf(15f, -15f)) {
          val pCav =
            calculateBookStage3dProjection(
              widthPx = coverW,
              heightPx = coverH,
              thicknessPx = thickPx,
              pose = BookStage3dPose(yaw, pitch),
              boardOverhangPx = overhang,
              frontBoardTargetPx = frontTarget,
              backBoardTargetPx = backTarget,
              spineRadiusPx = spineR,
              foreRadiusPx = foreR,
            )
          val activeCap = if (pitch > 0f) pCav.spineTopEndCap else pCav.spineBottomEndCap
          assertTrue(
            "SPINE_INNER_LINER must be visible inside cavity at pages=$pages yaw=$yaw pitch=$pitch",
            activeCap.quads.any { it.partKind == BookStageSpineEndCapPartKind.SPINE_INNER_LINER && it.isVisible },
          )
        }
      }

      // Grazing-angle sweep: no isolated corner dropouts and strict CW winding on every visible quad
      for (yaw in listOf(0f, 30f, 45f, 60f, 90f, 150f, 180f, 270f, 355f)) {
        for (pitch in listOf(-15f, -8f, -4f, -2f, 0f, 2f, 4f, 8f, 15f)) {
          val pSweep =
            calculateBookStage3dProjection(
              widthPx = coverW,
              heightPx = coverH,
              thicknessPx = thickPx,
              pose = BookStage3dPose(yaw, pitch),
              boardOverhangPx = overhang,
              frontBoardTargetPx = frontTarget,
              backBoardTargetPx = backTarget,
              spineRadiusPx = spineR,
              foreRadiusPx = foreR,
            )
          assertAllFinite(pSweep, "r26a-sweep-$pages-$yaw-$pitch")
          for (isTop in listOf(true, false)) {
            val corners = if (isTop) pSweep.spineTopCornerQuads else pSweep.spineBottomCornerQuads
            for (cq in corners) {
              if (cq.isVisible) {
                assertTrue("Visible corner quad must wind CW", cq.quad.signedScreenArea() > 0f)
                val v = cq.vertices3d
                assertTrue(((v[3] - v[0]).cross(v[1] - v[0])).dot(cq.normal3d) > 0f)
              }
            }
            for (i in 0 until bandCols) {
              for (k in 1 until cornerSteps - 1) {
                val idx = i * cornerSteps + k
                val mid = corners[idx]
                if (!mid.isVisible &&
                  corners[idx - 1].isVisible &&
                  corners[idx + 1].isVisible &&
                  mid.quad.signedScreenArea() > 1e-4f
                ) {
                  val cameraPos = StageVec3(0f, 0f, -pSweep.cameraDistPx)
                  val dotCam = mid.normal3d.dot((cameraPos - mid.center3d).normalized())
                  assertTrue(
                    "Isolated spine corner dropout at pages=$pages yaw=$yaw pitch=$pitch isTop=$isTop col=$i k=$k (dot=$dotCam area=${mid.quad.signedScreenArea()})",
                    dotCam <= -0.04f,
                  )
                }
              }
            }
          }
          for (cap in listOf(pSweep.spineTopEndCap, pSweep.spineBottomEndCap)) {
            for (q in cap.quads) {
              if (q.isVisible && q.partKind == BookStageSpineEndCapPartKind.SPINE_INNER_LINER) {
                assertTrue("Visible SPINE_INNER_LINER quad must wind CW", q.quad.signedScreenArea() > 0f)
              }
            }
          }
        }
      }
    }
  }
}
