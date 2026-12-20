package com.example.core.designsystem.components

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BookStage3dClothPatinaTest {

  @Before
  fun setUp() {
    BookStage3dClothPatina.clearCaches()
  }

  @After
  fun tearDown() {
    BookStage3dClothPatina.clearCaches()
  }

  @Test
  fun determinismAndStableKeyNormalization() {
    val keyA = BookStage3dClothPatina.buildStableBookKey(bookId = null, title = "  Dom Casmurro ", author = "MACHADO DE ASSIS")
    val keyB = BookStage3dClothPatina.buildStableBookKey(bookId = null, title = "dom casmurro", author = "machado de assis")
    assertEquals(keyA, keyB)

    val idKey = BookStage3dClothPatina.buildStableBookKey(bookId = " 42 ", title = "Title A", author = "Author A")
    assertEquals("id:42", idKey)

    val recipe1 = BookStage3dClothPatina.resolveRecipe(keyA)
    BookStage3dClothPatina.clearCaches()
    val recipe2 = BookStage3dClothPatina.resolveRecipe(keyB)

    assertEquals(recipe1, recipe2)
    assertEquals(recipe1.seed, recipe2.seed)
    assertEquals(recipe1.layers, recipe2.layers)

    val field1 = BookStage3dClothPatina.composePatinaField(recipe1, tileSizePx = 128, seamlessRepeat = true)
    val field2 = BookStage3dClothPatina.composePatinaField(recipe2, tileSizePx = 128, seamlessRepeat = true)
    assertTrue("Composed patina field must be bit-identical across runs", field1.contentEquals(field2))
  }

  @Test
  fun combinatorialVarietyAndCollisionResistance() {
    val keys =
      (1..180).map { "book:obra $it|autor ${(it % 23) + 1}" } +
        listOf(
          "book:dom casmurro|machado de assis",
          "book:dom casmurro ii|machado de assis",
          "book:memórias póstumas|machado de assis",
          "book:quincas borba|machado de assis",
          "book:o alienista|machado de assis",
          "book:grande sertão: veredas|joão guimarães rosa",
          "book:primeiras estórias|joão guimarães rosa",
          "book:a hora da estrela|clarice lispector",
          "book:perto do coração selvagem|clarice lispector",
          "book:água viva|clarice lispector",
          "book:vidas secas|graciliano ramos",
          "book:os sertões|euclides da cunha",
          "book:o cortiço|aluísio azevedo",
          "book:macunaíma|mário de andrade",
          "book:laços de família|clarice lispector",
          "book:capitães da areia|jorge amado",
          "book:gabriela, cravo e canela|jorge amado",
          "book:quarto de despejo|carolina maria de jesus",
          "book:campo geral|joão guimarães rosa",
          "book:sagarana|joão guimarães rosa",
        )

    val recipes = keys.map { BookStage3dClothPatina.resolveRecipe(it) }
    val uniqueSeeds = recipes.map { it.seed }.toSet()
    assertEquals("Expected zero seed collisions across ${keys.size} books", keys.size, uniqueSeeds.size)

    val seenPatterns = mutableSetOf<ClothPatinaPatternKind>()
    val distinctMirrorCombos = mutableSetOf<Pair<Boolean, Boolean>>()
    val distinctSignatures = mutableSetOf<String>()
    var minRot = 360f
    var maxRot = 0f

    for (recipe in recipes) {
      assertTrue("Recipe must contain 2..3 layers, got ${recipe.layers.size}", recipe.layers.size in 2..3)
      val layerPatterns = recipe.layers.map { it.pattern }.toSet()
      assertEquals("Layers within a single book must use distinct base patterns", recipe.layers.size, layerPatterns.size)
      seenPatterns.addAll(layerPatterns)
      distinctSignatures.add(
        recipe.layers.joinToString("|") {
          "${it.pattern.name}:${it.rotationDeg.toInt() / 15}:${it.mirrorX}:${it.mirrorY}:${(it.scaleX * 10).toInt()}"
        },
      )
      for (layer in recipe.layers) {
        distinctMirrorCombos.add(layer.mirrorX to layer.mirrorY)
        if (layer.rotationDeg < minRot) minRot = layer.rotationDeg
        if (layer.rotationDeg > maxRot) maxRot = layer.rotationDeg
        assertTrue(layer.scaleX in 0.72f..1.65f)
        assertTrue(layer.scaleY in 0.72f..1.65f)
        assertTrue(layer.intensity in 0.10f..0.60f)
      }
      assertTrue(recipe.overallIntensity in 0.55f..0.96f)
    }

    assertEquals("All 5 base patterns should appear across the library", ClothPatinaPatternKind.entries.toSet(), seenPatterns)
    assertEquals("All 4 mirror combinations should appear", 4, distinctMirrorCombos.size)
    assertTrue("Rotations should span broadly across 0..360° (got $minRot..$maxRot)", minRot < 20f && maxRot > 340f)
    assertTrue("Expected rich distinct layer combinations (${distinctSignatures.size}/${keys.size})", distinctSignatures.size >= keys.size - 2)
  }

  @Test
  fun zeroMeanBaseTonePreservationAndSeamlessEdges() {
    // Base patterns
    for (kind in ClothPatinaPatternKind.entries) {
      val field = BookStage3dClothPatina.copyBasePatternField(kind)
      assertEquals(BookStage3dClothPatina.BASE_PATTERN_SIZE * BookStage3dClothPatina.BASE_PATTERN_SIZE, field.size)
      val mean = field.average().toFloat()
      assertTrue("Base pattern $kind must be centered near zero-mean (mean=$mean)", abs(mean) < 0.01f)
      assertTrue("Base pattern $kind must stay within [-1, 1]", field.all { it in -1f..1f })

      // Verify toroidal wrap smoothness (edge delta comparable to average interior delta across all columns/rows)
      val n = BookStage3dClothPatina.BASE_PATTERN_SIZE
      var hSeam = 0.0
      var vSeam = 0.0
      var hInterior = 0.0
      var vInterior = 0.0
      for (i in 0 until n) {
        hSeam += abs(field[i * n] - field[i * n + (n - 1)])
        vSeam += abs(field[i] - field[(n - 1) * n + i])
        for (j in 1 until n) {
          hInterior += abs(field[i * n + j] - field[i * n + (j - 1)])
          vInterior += abs(field[j * n + i] - field[(j - 1) * n + i])
        }
      }
      val hAvg = hSeam / n
      val vAvg = vSeam / n
      val hIntAvg = (hInterior / (n * (n - 1))).coerceAtLeast(0.01)
      val vIntAvg = (vInterior / (n * (n - 1))).coerceAtLeast(0.01)
      assertTrue("Base pattern $kind horizontal seam too harsh ($hAvg vs interior $hIntAvg)", hAvg < hIntAvg * 2.2)
      assertTrue("Base pattern $kind vertical seam too harsh ($vAvg vs interior $vIntAvg)", vAvg < vIntAvg * 2.2)
    }

    // Composed patina preserves cloth base color across all 3 themes
    val recipe = BookStage3dClothPatina.resolveRecipe("book:memórias póstumas|machado de assis")
    val field = BookStage3dClothPatina.composePatinaField(recipe, tileSizePx = 128, seamlessRepeat = true)
    assertTrue("Composed patina mean must be near zero (mean=${field.average()})", abs(field.average()) < 0.005)

    // Seam check on seamless composed output
    val s = 128
    var seamDiff = 0.0
    var midDiff = 0.0
    for (i in 0 until s) {
      seamDiff += abs(field[i * s] - field[i * s + (s - 1)])
      midDiff += abs(field[i * s + 64] - field[i * s + 63])
    }
    assertTrue("Seamless repeat edge must remain continuous", (seamDiff / s) < (midDiff / s) * 2.2 + 0.02)

    val clothSwatches = listOf(Color(0xFF283A32), Color(0xFF5D2A2E), Color(0xFF243447), Color(0xFF8C6B43), Color(0xFF262422))
    for (tone in BookStageThemeTone.entries) {
      for (base in clothSwatches) {
        var lumSum = 0.0
        for (v in field) {
          val blended = BookStage3dClothPatina.applyPatinaDeltaToColor(base, v, tone)
          lumSum += blended.luminance()
        }
        val meanLum = (lumSum / field.size).toFloat()
        val delta = abs(meanLum - base.luminance())
        assertTrue(
          "Patina must preserve cloth base luminance on $tone for $base (delta=$delta)",
          delta < 0.015f,
        )
      }
    }
  }

  @Test
  fun crossSurfaceMappingIsContinuousAndNonOverlapping() {
    val coverW = 160f
    val coverH = 240f
    val spineW = 36f
    val grooveW = 8f
    val expectedTotal = coverW + grooveW + spineW + grooveW + coverW

    val ordered = listOf(
      ClothPatinaSurface.BACK_COVER,
      ClothPatinaSurface.BACK_GROOVE,
      ClothPatinaSurface.SPINE,
      ClothPatinaSurface.FRONT_GROOVE,
      ClothPatinaSurface.FRONT_COVER,
    )
    val widths = listOf(coverW, grooveW, spineW, grooveW, coverW)

    var expectedX = 0f
    val matrix = Matrix()
    for (i in ordered.indices) {
      val mapping =
        BookStage3dClothPatina.resolveSurfaceMapping(
          surface = ordered[i],
          coverWidthPx = coverW,
          coverHeightPx = coverH,
          spineArcWidthPx = spineW,
          grooveWidthPx = grooveW,
        )
      assertEquals(expectedTotal, mapping.totalBindingWidth, 1e-3f)
      assertEquals(expectedX, mapping.originX, 1e-3f)
      assertEquals(0f, mapping.originY, 1e-3f)
      mapping.populateShaderMatrix(tileSizePx = 128f, outMatrix = matrix)
      val values = FloatArray(9)
      matrix.getValues(values)
      assertTrue("Shader matrix must remain finite", values.all { it.isFinite() })
      expectedX += widths[i]
    }
  }

  @Test
  fun boundedLruCacheReusesEntriesAndEvictsUnderPressure() {
    val hitsBefore = BookStage3dClothPatina.cacheStats().bitmapHitCount
    val recipe = BookStage3dClothPatina.resolveRecipe("book:cache probe|test author")
    val first = BookStage3dClothPatina.getOrCreateComposedPatina(recipe, BookStageThemeTone.PAPER, tileSizePx = 128)
    val second = BookStage3dClothPatina.getOrCreateComposedPatina(recipe, BookStageThemeTone.PAPER, tileSizePx = 128)
    assertSame("Repeated lookups must reuse cached Bitmap/Shader instance", first, second)

    val sepia = BookStage3dClothPatina.getOrCreateComposedPatina(recipe, BookStageThemeTone.SEPIA, tileSizePx = 128)
    assertNotEquals("Different themes must keep distinct encoded entries", first.key, sepia.key)
    assertEquals(1, BookStage3dClothPatina.cacheStats().bitmapHitCount - hitsBefore)

    // Flood cache beyond 2 MB cap (60 books * 64 KB = ~3.84 MB)
    for (i in 1..60) {
      val r = BookStage3dClothPatina.resolveRecipe("book:evict-$i|author-$i")
      BookStage3dClothPatina.getOrCreateComposedPatina(r, BookStageThemeTone.PAPER, tileSizePx = 128)
    }
    val stats = BookStage3dClothPatina.cacheStats()
    assertTrue(
      "Bitmap cache must respect hard 2 MB cap (used=${stats.bitmapBytesUsed}, max=${stats.bitmapMaxBytes})",
      stats.bitmapBytesUsed <= BookStage3dClothPatina.MAX_BITMAP_CACHE_BYTES,
    )
    assertTrue("LRU cache must evict older entries under pressure (evictions=${stats.bitmapEvictionCount})", stats.bitmapEvictionCount > 0)
  }

  @Test
  fun generateIsolatedPatinaDiagnosticSheet() {
    val reportDir = File("build/reports/r27b21").apply { mkdirs() }
    val tile = 160
    val cols = 6
    val rows = 4
    val sheet = Bitmap.createBitmap(tile * cols, tile * rows, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(sheet)
    canvas.drawColor(AndroidColor.rgb(245, 242, 236))

    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = AndroidColor.rgb(42, 36, 30)
      textSize = 11f
    }
    val dst = Rect()
    val weaveShader = StageSurfaceTextureProvider.clothWeaveShader()

    // Helper: draw scalar field in [-1, 1] as crisp neutral grayscale tile
    fun drawScalarFieldTile(field: FloatArray, fieldSize: Int, col: Int, row: Int, label: String, repeat2x2: Boolean = false) {
      val pixels = IntArray(field.size) { i ->
        val g = (128f + field[i] * 92f).roundToInt().coerceIn(0, 255)
        AndroidColor.rgb(g, g, g)
      }
      val bmp = Bitmap.createBitmap(pixels, fieldSize, fieldSize, Bitmap.Config.ARGB_8888)
      val left = col * tile + 8
      val top = row * tile + 20
      val drawSize = tile - 16
      if (repeat2x2) {
        val shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        val m = Matrix().apply {
          postScale(0.5f * drawSize / fieldSize.toFloat(), 0.5f * drawSize / fieldSize.toFloat())
          postTranslate(left.toFloat(), top.toFloat())
        }
        shader.setLocalMatrix(m)
        paint.shader = shader
        canvas.drawRect(left.toFloat(), top.toFloat(), (left + drawSize).toFloat(), (top + drawSize).toFloat(), paint)
        paint.shader = null
      } else {
        dst.set(left, top, left + drawSize, top + drawSize)
        canvas.drawBitmap(bmp, null, dst, paint)
      }
      bmp.recycle()
      canvas.drawText(label, left.toFloat(), (row * tile + 14).toFloat(), labelPaint)
    }

    // Row 0: All 5 base patterns + 2x2 tiled wrap proof of ORGANIC_STAINS
    val patterns = ClothPatinaPatternKind.entries
    val shortNames = listOf("DIFFUSE", "STAINS", "FADING", "WEAR", "FIBER")
    for (i in patterns.indices) {
      drawScalarFieldTile(
        field = BookStage3dClothPatina.copyBasePatternField(patterns[i]),
        fieldSize = BookStage3dClothPatina.BASE_PATTERN_SIZE,
        col = i,
        row = 0,
        label = shortNames[i],
      )
    }
    drawScalarFieldTile(
      field = BookStage3dClothPatina.copyBasePatternField(ClothPatinaPatternKind.ORGANIC_STAINS),
      fieldSize = BookStage3dClothPatina.BASE_PATTERN_SIZE,
      col = 5,
      row = 0,
      label = "STAINS 2x2 TILE",
      repeat2x2 = true,
    )

    // Helper: draw cloth swatch = Base Color -> Patina Overlay -> R2.7-B1 Weave Overlay
    fun drawClothSwatch(
      baseColor: Color,
      recipe: ClothPatinaRecipe,
      themeTone: BookStageThemeTone,
      col: Int,
      row: Int,
      label: String,
      intensityScale: Float = 1f,
      tileSize: Int = 128,
      weaveEnabled: Boolean = true,
      patinaOffsetX: Float = 0f,
      patinaScale: Float = 1f,
    ) {
      val left = (col * tile + 8).toFloat()
      val top = (row * tile + 20).toFloat()
      val w = (tile - 16).toFloat()
      val h = (tile - 16).toFloat()
      val res = BookStage3dClothPatina.getOrCreateComposedPatina(recipe, themeTone, tileSizePx = tileSize, seamlessRepeat = true)

      canvas.save()
      canvas.clipRect(left, top, left + w, top + h)
      paint.shader = null
      paint.alpha = 255
      paint.color = baseColor.toArgb()
      canvas.drawRect(left, top, left + w, top + h, paint)

      // Patina layer (independent of B1 weave)
      val m = Matrix().apply {
        postScale((w / res.bitmap.width.toFloat()) * patinaScale, (h / res.bitmap.height.toFloat()) * patinaScale)
        postTranslate(left - patinaOffsetX, top)
      }
      res.shader.setLocalMatrix(m)
      paint.shader = res.shader
      paint.alpha = (255f * intensityScale).roundToInt().coerceIn(0, 255)
      canvas.drawRect(left, top, left + w, top + h, paint)
      res.shader.setLocalMatrix(null)

      // Existing B1 cloth weave preserved cleanly on top
      if (weaveEnabled && weaveShader != null) {
        paint.shader = weaveShader
        paint.alpha = 205
        canvas.drawRect(left, top, left + w, top + h, paint)
      }
      paint.shader = null
      paint.alpha = 255
      canvas.restore()
      canvas.drawText(label, left, (row * tile + 14).toFloat(), labelPaint)
    }

    // Row 1: 6 distinct books with different seeds over realistic bookcloth colors + B1 weave
    val samples = listOf(
      Triple("book:memórias póstumas|machado de assis", Color(0xFF2B3E35), "SEED A · FOREST"),
      Triple("book:dom casmurro|machado de assis", Color(0xFF5D2D31), "SEED B · BURGUNDY"),
      Triple("book:os sertões|euclides da cunha", Color(0xFF27394D), "SEED C · NAVY"),
      Triple("book:vidas secas|graciliano ramos", Color(0xFF8C6C44), "SEED D · OCHRE"),
      Triple("book:a hora da estrela|clarice lispector", Color(0xFF475763), "SEED E · SLATE"),
      Triple("book:grande sertão: veredas|joão guimarães rosa", Color(0xFF2C2926), "SEED F · CHARCOAL"),
    )
    samples.forEachIndexed { idx, (key, color, label) ->
      drawClothSwatch(
        baseColor = color,
        recipe = BookStage3dClothPatina.resolveRecipe(key),
        themeTone = BookStageThemeTone.PAPER,
        col = idx,
        row = 1,
        label = label,
      )
    }

    // Row 2: Same book across Paper / Sepia / Ink + 3 intensity levels (0.35x, 0.70x, 1.00x)
    val heroRecipe = BookStage3dClothPatina.resolveRecipe("book:memórias póstumas|machado de assis")
    val heroColor = Color(0xFF2B3E35)
    drawClothSwatch(heroColor, heroRecipe, BookStageThemeTone.PAPER, 0, 2, "SAME · PAPER")
    drawClothSwatch(heroColor, heroRecipe, BookStageThemeTone.SEPIA, 1, 2, "SAME · SEPIA")
    drawClothSwatch(heroColor, heroRecipe, BookStageThemeTone.INK, 2, 2, "SAME · INK")
    drawClothSwatch(heroColor, heroRecipe, BookStageThemeTone.PAPER, 3, 2, "INTENSITY 0.35x", intensityScale = 0.35f)
    drawClothSwatch(heroColor, heroRecipe, BookStageThemeTone.PAPER, 4, 2, "INTENSITY 0.70x", intensityScale = 0.70f)
    drawClothSwatch(heroColor, heroRecipe, BookStageThemeTone.PAPER, 5, 2, "INTENSITY 1.00x", intensityScale = 1.00f)

    // Row 3: Scale variation + clean unwrapped continuous binding wrap (BACK | GROOVE | SPINE | GROOVE | FRONT)
    drawClothSwatch(heroColor, heroRecipe, BookStageThemeTone.PAPER, 0, 3, "SCALE 0.80x", patinaScale = 0.80f)
    drawClothSwatch(heroColor, heroRecipe, BookStageThemeTone.PAPER, 1, 3, "SCALE 1.35x", patinaScale = 1.35f)

    // Unwrapped continuous binding wrap across columns 2..5
    val wrapLeft = (2 * tile + 8).toFloat()
    val wrapTop = (3 * tile + 20).toFloat()
    val wrapW = (4 * tile - 16).toFloat()
    val wrapH = (tile - 16).toFloat()
    val wrapRes = BookStage3dClothPatina.getOrCreateComposedPatina(heroRecipe, BookStageThemeTone.PAPER, tileSizePx = 192, seamlessRepeat = false)
    val coverSlice = wrapW * 0.40f
    val grooveSlice = wrapW * 0.03f
    val spineSlice = wrapW - 2f * (coverSlice + grooveSlice)

    canvas.save()
    canvas.clipRect(wrapLeft, wrapTop, wrapLeft + wrapW, wrapTop + wrapH)
    paint.shader = null
    paint.color = heroColor.toArgb()
    canvas.drawRect(wrapLeft, wrapTop, wrapLeft + wrapW, wrapTop + wrapH, paint)

    val wrapMatrix = Matrix().apply {
      postScale(wrapW / wrapRes.bitmap.width.toFloat(), wrapH / wrapRes.bitmap.height.toFloat())
      postTranslate(wrapLeft, wrapTop)
    }
    wrapRes.shader.setLocalMatrix(wrapMatrix)
    paint.shader = wrapRes.shader
    paint.alpha = 255
    canvas.drawRect(wrapLeft, wrapTop, wrapLeft + wrapW, wrapTop + wrapH, paint)
    wrapRes.shader.setLocalMatrix(null)

    if (weaveShader != null) {
      paint.shader = weaveShader
      paint.alpha = 205
      canvas.drawRect(wrapLeft, wrapTop, wrapLeft + wrapW, wrapTop + wrapH, paint)
    }
    paint.shader = null
    paint.alpha = 255

    // Subtle hairline guides indicating unwrapped surface boundaries
    val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = AndroidColor.argb(115, 240, 232, 218)
      strokeWidth = 1f
    }
    val x1 = wrapLeft + coverSlice
    val x2 = x1 + grooveSlice
    val x3 = x2 + spineSlice
    val x4 = x3 + grooveSlice
    for (gx in floatArrayOf(x1, x2, x3, x4)) {
      canvas.drawLine(gx, wrapTop, gx, wrapTop + wrapH, guidePaint)
    }
    canvas.restore()
    canvas.drawText("UNWRAPPED CONTINUOUS BINDING:  BACK  |  G  |  SPINE  |  G  |  FRONT", wrapLeft, (3 * tile + 14).toFloat(), labelPaint)

    val outFile = File(reportDir, "r27b21_patina_sheet.png")
    FileOutputStream(outFile).use { out ->
      sheet.compress(Bitmap.CompressFormat.PNG, 100, out)
    }
    sheet.recycle()
    assertTrue("Diagnostic sheet must be written and non-empty", outFile.exists() && outFile.length() > 10_000L)
  }
}
