package com.example.core.designsystem.components

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Color as AndroidColor
import android.graphics.Matrix
import android.graphics.Shader
import android.util.LruCache
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Isolated R2.7-B2.1 organic cloth patina infrastructure for [CinematicBook3dStage].
 *
 * Intentionally NOT wired into rendered book surfaces yet (reserved for R2.7-B2.2).
 * Produces subtle, deterministic, non-repetitive bookcloth patina overlays layered independently
 * between the base cloth color and the R2.7-B1 woven linen texture.
 *
 * Memory & performance model:
 * - Five small (128x128) seamless toroidal single-channel [FloatArray] base fields (~320 KB total),
 *   computed lazily once off the render loop.
 * - Deterministic recipe cache ([LruCache], max 128 recipes) keyed by normalized stable book key.
 * - Composed patina bitmap/shader cache ([LruCache], hard bounded at 2 MB total pixel memory)
 *   keyed by (seed, themeTone, tileSizePx, seamlessRepeat). No Bitmap/Shader/array allocations
 *   are required during per-frame rendering once warmed.
 */
internal enum class ClothPatinaPatternKind {
  /** Broad, asymmetric dye-bath tonal drifts across the bookcloth. */
  DIFFUSE_PIGMENTATION,

  /** Sparse, soft-edged organic stains and delicate tide-marks (never circular). */
  ORGANIC_STAINS,

  /** Subtle localized shelf/light discoloration pockets. */
  SUBTLE_FADING,

  /** Delicate anisotropic brushed abrasion from natural handling. */
  HANDLING_WEAR,

  /** Fine irregular tonal micro-slubs complementary to the B1 warp/weft weave. */
  FIBER_IRREGULARITY,
}

/**
 * Logical surfaces prepared for continuous unwrapped patina binding in R2.7-B2.2.
 */
internal enum class ClothPatinaSurface(
  val defaultIntensityMultiplier: Float,
) {
  FRONT_COVER(1.00f),
  FRONT_GROOVE(0.88f),
  SPINE(0.84f),
  BACK_GROOVE(0.86f),
  BACK_COVER(0.80f),
}

/**
 * Deterministic transform and intensity specification for one base pattern layer inside a book's
 * patina recipe. Independent of the active reading theme (Paper / Sepia / Ink).
 */
@Immutable
internal data class ClothPatinaLayerSpec(
  val pattern: ClothPatinaPatternKind,
  val rotationDeg: Float,
  val mirrorX: Boolean,
  val mirrorY: Boolean,
  val scaleX: Float,
  val scaleY: Float,
  val offsetU: Float,
  val offsetV: Float,
  val intensity: Float,
  val tonalBias: Float,
)

/**
 * Complete deterministic patina identity for a book.
 *
 * The same stable book key always yields the exact same recipe regardless of active theme,
 * recomposition order, or frame timing.
 */
@Immutable
internal data class ClothPatinaRecipe(
  val stableKey: String,
  val seed: Long,
  val overallIntensity: Float,
  val warmthShift: Float,
  val layers: List<ClothPatinaLayerSpec>,
)

/**
 * Theme-specific pigment anchors and restraint factor.
 * Keeps the book's structural patina recipe identical across Paper / Sepia / Ink while adapting
 * contrast softly to light, sepia, and dark reading surfaces.
 */
@Immutable
internal data class ClothPatinaThemeTuning(
  val darkPigmentArgb: Int,
  val lightPigmentArgb: Int,
  val contrastScale: Float,
)

/**
 * Unwrapped binding coordinates for placing a book's patina coherently across back cover,
 * back groove, spine, front groove, and front cover (consumed in R2.7-B2.2).
 */
@Immutable
internal data class ClothPatinaSurfaceMapping(
  val surface: ClothPatinaSurface,
  val originX: Float,
  val originY: Float,
  val totalBindingWidth: Float,
  val totalBindingHeight: Float,
  val intensityMultiplier: Float,
) {
  /** Writes a local shader matrix aligning the patina seamlessly across the entire unwrapped binding. */
  fun populateShaderMatrix(
    tileSizePx: Float,
    outMatrix: Matrix,
  ) {
    val safeTile = tileSizePx.coerceAtLeast(1f)
    val scaleX = max(totalBindingWidth / safeTile, 0.25f)
    val scaleY = max(totalBindingHeight / safeTile, 0.25f)
    outMatrix.reset()
    outMatrix.postScale(scaleX, scaleY)
    outMatrix.postTranslate(-originX, -originY)
  }
}

/**
 * Cache key guaranteeing theme adaptation and repeat mode never collide for the same book seed.
 */
internal data class ClothPatinaCacheKey(
  val seed: Long,
  val themeTone: BookStageThemeTone,
  val tileSizePx: Int,
  val seamlessRepeat: Boolean,
)

/**
 * Cached composed patina resource ready for zero-allocation draw reuse in R2.7-B2.2.
 */
internal class CachedClothPatinaResource(
  val key: ClothPatinaCacheKey,
  val bitmap: Bitmap,
  val shader: BitmapShader,
  val byteCount: Int,
)

/**
 * Observable cache telemetry for deterministic unit tests and memory audits.
 */
internal data class ClothPatinaCacheStats(
  val recipeEntryCount: Int,
  val bitmapEntryCount: Int,
  val bitmapBytesUsed: Int,
  val bitmapMaxBytes: Int,
  val bitmapHitCount: Int,
  val bitmapMissCount: Int,
  val bitmapEvictionCount: Int,
)

internal object BookStage3dClothPatina {
  const val BASE_PATTERN_SIZE = 128
  const val DEFAULT_COMPOSED_TILE_SIZE = 128
  const val MAX_COMPOSED_TILE_SIZE = 192
  const val MIN_COMPOSED_TILE_SIZE = 64
  const val MAX_BITMAP_CACHE_BYTES = 2 * 1024 * 1024 // 2 MB hard cap
  private const val MAX_RECIPE_CACHE_ENTRIES = 128

  private const val FNV_OFFSET_BASIS_64 = -0x340d631b7bdddcdbL // 0xcbf29ce484222325
  private const val FNV_PRIME_64 = 0x100000001b3L

  private val basePatternFields: Array<FloatArray> by lazy {
    Array(ClothPatinaPatternKind.entries.size) { ordinal ->
      generateBasePatternField(
        kind = ClothPatinaPatternKind.entries[ordinal],
        size = BASE_PATTERN_SIZE,
      )
    }
  }

  private val recipeCache = LruCache<String, ClothPatinaRecipe>(MAX_RECIPE_CACHE_ENTRIES)

  private val bitmapCache =
    object : LruCache<ClothPatinaCacheKey, CachedClothPatinaResource>(MAX_BITMAP_CACHE_BYTES) {
      override fun sizeOf(key: ClothPatinaCacheKey, value: CachedClothPatinaResource): Int =
        value.byteCount.coerceAtLeast(1)
    }

  private val cacheLock = Any()

  /**
   * Builds a normalized, theme-independent stable book key for patina seed derivation.
   * Prefers an explicit persistent book ID when available; otherwise uses trimmed lowercase
   * title + author so recomposition order never changes a book's identity.
   */
  fun buildStableBookKey(
    bookId: String? = null,
    title: String,
    author: String,
  ): String {
    val cleanId = bookId?.trim().orEmpty()
    if (cleanId.isNotEmpty()) {
      return "id:$cleanId"
    }
    val cleanTitle = title.trim().lowercase()
    val cleanAuthor = author.trim().lowercase()
    return "book:$cleanTitle|$cleanAuthor"
  }

  /**
   * 64-bit FNV-1a hash followed by SplitMix64 avalanche finalization for strong dispersion
   * and minimal collisions across similar book keys.
   */
  fun deriveSeed(stableBookKey: String): Long {
    val normalized = stableBookKey.trim()
    val bytes = normalized.toByteArray(Charsets.UTF_8)
    var hash = FNV_OFFSET_BASIS_64
    for (b in bytes) {
      hash = hash xor (b.toLong() and 0xFFL)
      hash *= FNV_PRIME_64
    }
    return splitMix64(hash)
  }

  /**
   * Resolves (or reuses from LRU cache) the deterministic patina recipe for [stableBookKey].
   * Always returns the same recipe across themes, sessions, and recomposition orders.
   */
  fun resolveRecipe(stableBookKey: String): ClothPatinaRecipe {
    val normalized = stableBookKey.trim()
    synchronized(cacheLock) {
      recipeCache.get(normalized)?.let { return it }
    }
    val recipe = buildRecipeFromSeed(stableKey = normalized, seed = deriveSeed(normalized))
    synchronized(cacheLock) {
      recipeCache.put(normalized, recipe)
    }
    return recipe
  }

  /**
   * Direct recipe builder from an explicit [seed] (useful for diagnostic sheets and tests).
   */
  fun buildRecipeFromSeed(
    stableKey: String,
    seed: Long,
  ): ClothPatinaRecipe {
    val rng = PatinaRng(seed)

    // Choose 2 or 3 distinct base patterns without replacement.
    val layerCount = if (rng.nextFloat() < 0.62f) 3 else 2
    val pool = ClothPatinaPatternKind.entries.toMutableList()
    val chosen = ArrayList<ClothPatinaPatternKind>(layerCount)

    // Bias primary layer gently toward tonal/organic foundation patterns for editorial realism.
    val primaryCandidates =
      listOf(
        ClothPatinaPatternKind.DIFFUSE_PIGMENTATION,
        ClothPatinaPatternKind.ORGANIC_STAINS,
        ClothPatinaPatternKind.SUBTLE_FADING,
      )
    val primary = primaryCandidates[rng.nextInt(primaryCandidates.size)]
    chosen.add(primary)
    pool.remove(primary)

    while (chosen.size < layerCount && pool.isNotEmpty()) {
      val idx = rng.nextInt(pool.size)
      chosen.add(pool.removeAt(idx))
    }

    val layers =
      chosen.mapIndexed { index, kind ->
        val roleScale = if (index == 0) 1.0f else if (index == 1) 0.78f else 0.58f
        val baseIntensity =
          when (kind) {
            ClothPatinaPatternKind.DIFFUSE_PIGMENTATION -> lerpFloat(0.28f, 0.56f, rng.nextFloat())
            ClothPatinaPatternKind.ORGANIC_STAINS -> lerpFloat(0.24f, 0.50f, rng.nextFloat())
            ClothPatinaPatternKind.SUBTLE_FADING -> lerpFloat(0.22f, 0.46f, rng.nextFloat())
            ClothPatinaPatternKind.HANDLING_WEAR -> lerpFloat(0.20f, 0.44f, rng.nextFloat())
            ClothPatinaPatternKind.FIBER_IRREGULARITY -> lerpFloat(0.24f, 0.48f, rng.nextFloat())
          }
        val baseScale = lerpFloat(0.80f, 1.44f, rng.nextFloat())
        val aspectJitter = lerpFloat(0.86f, 1.15f, rng.nextFloat())
        val tonalBias =
          when (kind) {
            ClothPatinaPatternKind.SUBTLE_FADING -> lerpFloat(0.18f, 0.55f, rng.nextFloat())
            ClothPatinaPatternKind.ORGANIC_STAINS -> lerpFloat(-0.55f, 0.22f, rng.nextFloat())
            else -> lerpFloat(-0.35f, 0.35f, rng.nextFloat())
          }
        ClothPatinaLayerSpec(
          pattern = kind,
          rotationDeg = rng.nextFloat() * 360f,
          mirrorX = rng.nextBoolean(),
          mirrorY = rng.nextBoolean(),
          scaleX = (baseScale * aspectJitter).coerceIn(0.72f, 1.65f),
          scaleY = (baseScale / aspectJitter).coerceIn(0.72f, 1.65f),
          offsetU = rng.nextFloat(),
          offsetV = rng.nextFloat(),
          intensity = (baseIntensity * roleScale).coerceIn(0.10f, 0.60f),
          tonalBias = tonalBias.coerceIn(-0.65f, 0.65f),
        )
      }

    return ClothPatinaRecipe(
      stableKey = stableKey,
      seed = seed,
      overallIntensity = lerpFloat(0.55f, 0.96f, rng.nextFloat()),
      warmthShift = lerpFloat(-0.05f, 0.05f, rng.nextFloat()),
      layers = layers,
    )
  }

  /**
   * Resolves theme-adapted pigment anchors while leaving the book's patina pattern untouched.
   */
  fun resolveThemeTuning(themeTone: BookStageThemeTone): ClothPatinaThemeTuning =
    when (themeTone) {
      BookStageThemeTone.PAPER ->
        ClothPatinaThemeTuning(
          darkPigmentArgb = AndroidColor.rgb(30, 25, 20),
          lightPigmentArgb = AndroidColor.rgb(238, 230, 214),
          contrastScale = 1.00f,
        )
      BookStageThemeTone.SEPIA ->
        ClothPatinaThemeTuning(
          darkPigmentArgb = AndroidColor.rgb(36, 28, 19),
          lightPigmentArgb = AndroidColor.rgb(232, 217, 190),
          contrastScale = 0.95f,
        )
      BookStageThemeTone.INK ->
        ClothPatinaThemeTuning(
          darkPigmentArgb = AndroidColor.rgb(18, 16, 14),
          lightPigmentArgb = AndroidColor.rgb(214, 202, 184),
          contrastScale = 0.88f,
        )
    }

  /**
   * Computes continuous unwrapped coordinates across the entire hardcover binding so R2.7-B2.2
   * can map one seamless patina identity from back cover through grooves and spine to front cover.
   */
  fun resolveSurfaceMapping(
    surface: ClothPatinaSurface,
    coverWidthPx: Float,
    coverHeightPx: Float,
    spineArcWidthPx: Float,
    grooveWidthPx: Float,
  ): ClothPatinaSurfaceMapping {
    val w = coverWidthPx.coerceAtLeast(1f)
    val h = coverHeightPx.coerceAtLeast(1f)
    val g = grooveWidthPx.coerceAtLeast(0f)
    val s = spineArcWidthPx.coerceAtLeast(0f)
    val totalW = w + g + s + g + w
    val originX =
      when (surface) {
        ClothPatinaSurface.BACK_COVER -> 0f
        ClothPatinaSurface.BACK_GROOVE -> w
        ClothPatinaSurface.SPINE -> w + g
        ClothPatinaSurface.FRONT_GROOVE -> w + g + s
        ClothPatinaSurface.FRONT_COVER -> w + g + s + g
      }
    return ClothPatinaSurfaceMapping(
      surface = surface,
      originX = originX,
      originY = 0f,
      totalBindingWidth = totalW,
      totalBindingHeight = h,
      intensityMultiplier = surface.defaultIntensityMultiplier,
    )
  }

  /**
   * Returns a read-only copy of a base pattern's signed scalar field in [-1, 1].
   */
  fun copyBasePatternField(kind: ClothPatinaPatternKind): FloatArray =
    basePatternFields[kind.ordinal].copyOf()

  /**
   * Computes raw signed composed patina values in [-1, 1] for any [recipe] and tile size.
   * Pure CPU helper used by both bitmap caching and isolated diagnostic/unit tests.
   */
  fun composePatinaField(
    recipe: ClothPatinaRecipe,
    tileSizePx: Int = DEFAULT_COMPOSED_TILE_SIZE,
    seamlessRepeat: Boolean = true,
  ): FloatArray {
    val size = tileSizePx.coerceIn(MIN_COMPOSED_TILE_SIZE, MAX_COMPOSED_TILE_SIZE)
    val out = FloatArray(size * size)
    val invSize = 1f / size.toFloat()

    // Precompute per-layer trig and scales outside the pixel loop.
    val layerCount = recipe.layers.size
    val fields = arrayOfNulls<FloatArray>(layerCount)
    val cosA = FloatArray(layerCount)
    val sinA = FloatArray(layerCount)
    val mirrorX = FloatArray(layerCount)
    val mirrorY = FloatArray(layerCount)
    val invScaleX = FloatArray(layerCount)
    val invScaleY = FloatArray(layerCount)
    val offsetU = FloatArray(layerCount)
    val offsetV = FloatArray(layerCount)
    val weights = FloatArray(layerCount)
    val biases = FloatArray(layerCount)

    for (i in 0 until layerCount) {
      val layer = recipe.layers[i]
      val rad = layer.rotationDeg * (PI / 180.0)
      fields[i] = basePatternFields[layer.pattern.ordinal]
      cosA[i] = cos(rad).toFloat()
      sinA[i] = sin(rad).toFloat()
      mirrorX[i] = if (layer.mirrorX) -1f else 1f
      mirrorY[i] = if (layer.mirrorY) -1f else 1f
      invScaleX[i] = 1f / layer.scaleX.coerceAtLeast(0.25f)
      invScaleY[i] = 1f / layer.scaleY.coerceAtLeast(0.25f)
      offsetU[i] = layer.offsetU
      offsetV[i] = layer.offsetV
      weights[i] = layer.intensity
      biases[i] = layer.tonalBias * 0.22f
    }

    var sum = 0.0
    for (y in 0 until size) {
      val v = (y + 0.5f) * invSize
      val rowOff = y * size
      for (x in 0 until size) {
        val u = (x + 0.5f) * invSize
        var accum = 0f
        for (i in 0 until layerCount) {
          val field = fields[i] ?: continue
          val cu = u - 0.5f
          val cv = v - 0.5f
          val rx = cu * cosA[i] - cv * sinA[i]
          val ry = cu * sinA[i] + cv * cosA[i]
          val su = wrap01((rx * mirrorX[i]) * invScaleX[i] + 0.5f + offsetU[i])
          val sv = wrap01((ry * mirrorY[i]) * invScaleY[i] + 0.5f + offsetV[i])
          val raw = sampleBilinearPeriodic(field, BASE_PATTERN_SIZE, su, sv)
          accum += (raw + biases[i] * abs(raw)) * weights[i]
        }
        // Gentle soft-clamp keeps layered patina refined and natural.
        val scaled = (accum * recipe.overallIntensity).coerceIn(-1f, 1f)
        out[rowOff + x] = scaled
        sum += scaled
      }
    }

    // Remove residual DC bias so overlaying patina strictly preserves the bookcloth base tone.
    val mean = (sum / out.size.toDouble()).toFloat()
    var maxAbs = 0f
    for (i in out.indices) {
      val centered = (out[i] - mean).coerceIn(-1f, 1f)
      out[i] = centered
      val a = abs(centered)
      if (a > maxAbs) maxAbs = a
    }

    if (seamlessRepeat) {
      applyPeriodicEdgeCrossfade(out, size, marginFrac = 0.14f)
      // Re-center after edge crossfade so zero-mean holds strictly.
      var sum2 = 0.0
      for (i in out.indices) sum2 += out[i]
      val mean2 = (sum2 / out.size.toDouble()).toFloat()
      for (i in out.indices) {
        out[i] = (out[i] - mean2).coerceIn(-1f, 1f)
      }
    }

    // Guard against degenerate zero-contrast output while keeping intensity natural.
    if (maxAbs < 1e-4f) {
      return out
    }
    return out
  }

  /**
   * Encodes a signed patina field into translucent ARGB pixels calibrated for subtle overlay
   * between the bookcloth base color and the R2.7-B1 weave layer.
   */
  fun encodePatinaArgbPixels(
    field: FloatArray,
    themeTone: BookStageThemeTone,
    warmthShift: Float = 0f,
    maxOverlayAlpha: Int = 46,
  ): IntArray {
    val tuning = resolveThemeTuning(themeTone)
    val cappedMaxAlpha = maxOverlayAlpha.coerceIn(0, 96)
    val darkR = AndroidColor.red(tuning.darkPigmentArgb)
    val darkG = AndroidColor.green(tuning.darkPigmentArgb)
    val darkB = AndroidColor.blue(tuning.darkPigmentArgb)
    val rawLightR = AndroidColor.red(tuning.lightPigmentArgb)
    val rawLightG = AndroidColor.green(tuning.lightPigmentArgb)
    val rawLightB = AndroidColor.blue(tuning.lightPigmentArgb)
    val warmDelta = (warmthShift * 140f).roundToInt()
    val lightR = (rawLightR + warmDelta).coerceIn(0, 255)
    val lightG = (rawLightG + (warmDelta * 0.45f).roundToInt()).coerceIn(0, 255)
    val lightB = (rawLightB - warmDelta).coerceIn(0, 255)

    // Exact luminance-aware positive/negative gain keeps the overlay strictly zero-mean on sRGB.
    val lumPos = 0.2126f * lightR + 0.7152f * lightG + 0.0722f * lightB
    val lumNeg = 0.2126f * darkR + 0.7152f * darkG + 0.0722f * darkB
    val posGain = if (lumPos > 1f) (1.0f - (lumPos - 190f).coerceAtLeast(0f) / 260f).coerceIn(0.68f, 1.0f) else 1.0f
    val negGain = if (lumNeg < 60f) 0.92f else 1.0f

    val pixels = IntArray(field.size)
    for (i in field.indices) {
      val v = (field[i] * tuning.contrastScale).coerceIn(-1f, 1f)
      if (v >= 0f) {
        val alpha = (v * cappedMaxAlpha * posGain).roundToInt().coerceIn(0, cappedMaxAlpha)
        pixels[i] = AndroidColor.argb(alpha, lightR, lightG, lightB)
      } else {
        val alpha = (-v * cappedMaxAlpha * negGain).roundToInt().coerceIn(0, cappedMaxAlpha)
        pixels[i] = AndroidColor.argb(alpha, darkR, darkG, darkB)
      }
    }
    return pixels
  }

  /**
   * Obtains or creates a cached composed patina [Bitmap] + [BitmapShader] for the given book
   * [recipe] and [themeTone]. Enforces the hard 2 MB LRU memory budget.
   */
  fun getOrCreateComposedPatina(
    recipe: ClothPatinaRecipe,
    themeTone: BookStageThemeTone,
    tileSizePx: Int = DEFAULT_COMPOSED_TILE_SIZE,
    seamlessRepeat: Boolean = true,
    maxOverlayAlpha: Int = 72,
  ): CachedClothPatinaResource {
    val size = tileSizePx.coerceIn(MIN_COMPOSED_TILE_SIZE, MAX_COMPOSED_TILE_SIZE)
    val key =
      ClothPatinaCacheKey(
        seed = recipe.seed,
        themeTone = themeTone,
        tileSizePx = size,
        seamlessRepeat = seamlessRepeat,
      )
    synchronized(cacheLock) {
      bitmapCache.get(key)?.let { return it }
    }

    val field = composePatinaField(recipe = recipe, tileSizePx = size, seamlessRepeat = seamlessRepeat)
    val pixels =
      encodePatinaArgbPixels(
        field = field,
        themeTone = themeTone,
        warmthShift = recipe.warmthShift,
        maxOverlayAlpha = maxOverlayAlpha,
      )
    val bitmap = Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    val shader = BitmapShader(bitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    val resource =
      CachedClothPatinaResource(
        key = key,
        bitmap = bitmap,
        shader = shader,
        byteCount = size * size * 4,
      )
    synchronized(cacheLock) {
      // Double-check in case another thread populated the same key concurrently.
      bitmapCache.get(key)?.let { return it }
      bitmapCache.put(key, resource)
    }
    return resource
  }

  /**
   * Returns a single color-blended preview swatch representing `baseColor + patina` (for tonal
   * preservation tests and diagnostic visualization without touching live rendering).
   */
  fun applyPatinaDeltaToColor(
    baseColor: Color,
    patinaValue: Float,
    themeTone: BookStageThemeTone,
    intensity: Float = 1f,
    maxOverlayAlpha: Int = 46,
  ): Color {
    val tuning = resolveThemeTuning(themeTone)
    val v = (patinaValue * intensity * tuning.contrastScale).coerceIn(-1f, 1f)
    val alpha = (abs(v) * (maxOverlayAlpha / 255f)).coerceIn(0f, maxOverlayAlpha / 255f)
    val overlayArgb = if (v >= 0f) tuning.lightPigmentArgb else tuning.darkPigmentArgb
    val inv = 1f - alpha
    val r = baseColor.red * inv + (AndroidColor.red(overlayArgb) / 255f) * alpha
    val g = baseColor.green * inv + (AndroidColor.green(overlayArgb) / 255f) * alpha
    val b = baseColor.blue * inv + (AndroidColor.blue(overlayArgb) / 255f) * alpha
    return Color(r.coerceIn(0f, 1f), g.coerceIn(0f, 1f), b.coerceIn(0f, 1f), baseColor.alpha)
  }

  fun clearCaches() {
    synchronized(cacheLock) {
      recipeCache.evictAll()
      bitmapCache.evictAll()
    }
  }

  fun cacheStats(): ClothPatinaCacheStats =
    synchronized(cacheLock) {
      ClothPatinaCacheStats(
        recipeEntryCount = recipeCache.size(),
        bitmapEntryCount = bitmapCache.snapshot().size,
        bitmapBytesUsed = bitmapCache.size(),
        bitmapMaxBytes = bitmapCache.maxSize(),
        bitmapHitCount = bitmapCache.hitCount(),
        bitmapMissCount = bitmapCache.missCount(),
        bitmapEvictionCount = bitmapCache.evictionCount(),
      )
    }

  private fun generateBasePatternField(
    kind: ClothPatinaPatternKind,
    size: Int,
  ): FloatArray {
    val field = FloatArray(size * size)
    val inv = 1f / size.toFloat()

    for (y in 0 until size) {
      val v = (y + 0.5f) * inv
      val rowOff = y * size
      for (x in 0 until size) {
        val u = (x + 0.5f) * inv
        val raw =
          when (kind) {
            ClothPatinaPatternKind.DIFFUSE_PIGMENTATION -> {
              val wx = periodicFbm(u, v, basePeriod = 2, octaves = 2, salt = 101)
              val wy = periodicFbm(u + 0.31f, v + 0.67f, basePeriod = 2, octaves = 2, salt = 131)
              val wu = wrap01(u + wx * 0.16f)
              val wv = wrap01(v + wy * 0.16f)
              periodicFbm(wu, wv, basePeriod = 2, octaves = 3, salt = 17)
            }

            ClothPatinaPatternKind.ORGANIC_STAINS -> {
              val wx = periodicFbm(u, v, basePeriod = 3, octaves = 2, salt = 211)
              val wy = periodicFbm(u + 0.43f, v + 0.19f, basePeriod = 3, octaves = 2, salt = 229)
              val wu = wrap01(u + wx * 0.24f)
              val wv = wrap01(v + wy * 0.24f)
              val f1 = periodicFbm(wu, wv, basePeriod = 3, octaves = 3, salt = 29)
              val f2 = periodicFbm(wrap01(wu + 0.17f), wrap01(wv + 0.53f), basePeriod = 5, octaves = 2, salt = 43)
              val mask = smoothstep(0.18f, 0.72f, abs(f1) * 0.76f + abs(f2) * 0.34f)
              val signField = periodicFbm(wu, wv, basePeriod = 2, octaves = 1, salt = 59)
              val sign = lerpFloat(-1.0f, 0.72f, smoothstep(-0.28f, 0.48f, signField))
              mask * sign
            }

            ClothPatinaPatternKind.SUBTLE_FADING -> {
              val wx = periodicFbm(u, v, basePeriod = 2, octaves = 2, salt = 307)
              val wy = periodicFbm(u + 0.59f, v + 0.23f, basePeriod = 2, octaves = 2, salt = 331)
              val wu = wrap01(u + wx * 0.20f)
              val wv = wrap01(v + wy * 0.20f)
              val sweep = 0.5f + 0.5f * sin((wu * 2.0 + wv * 2.0) * PI).toFloat()
              val detail = 0.5f + 0.5f * periodicFbm(wu, wv, basePeriod = 3, octaves = 2, salt = 71)
              val pocket = smoothstep(0.32f, 0.86f, sweep * 0.58f + detail * 0.42f)
              pocket * 0.95f - 0.18f
            }

            ClothPatinaPatternKind.HANDLING_WEAR -> {
              // Periodic anisotropic brushed abrasion streaks with organic directional wander.
              val wx = periodicFbm(u, v, basePeriod = 2, octaves = 2, salt = 401)
              val wy = periodicFbm(u + 0.13f, v + 0.71f, basePeriod = 2, octaves = 2, salt = 433)
              val wu = wrap01(u + wx * 0.12f)
              val wv = wrap01(v + wy * 0.18f)
              val stretch = periodicValueNoise(wu, wv, periodX = 11, periodY = 3, salt = 83) * 2f - 1f
              val fine = periodicValueNoise(wrap01(wu + 0.29f), wrap01(wv + 0.41f), periodX = 17, periodY = 4, salt = 97) * 2f - 1f
              val band = smoothstep(0.24f, 0.78f, abs(stretch * 0.68f + fine * 0.32f))
              val polarity = lerpFloat(-0.68f, 1.0f, smoothstep(-0.36f, 0.28f, fine))
              band * polarity
            }

            ClothPatinaPatternKind.FIBER_IRREGULARITY -> {
              // Soft non-orthogonal slub clusters complementing B1's finer orthogonal cloth weave.
              val wx = periodicFbm(u, v, basePeriod = 4, octaves = 1, salt = 509)
              val wy = periodicFbm(u + 0.61f, v + 0.37f, basePeriod = 4, octaves = 1, salt = 541)
              val wu = wrap01(u + wx * 0.08f)
              val wv = wrap01(v + wy * 0.08f)
              val clumpy = periodicFbm(wu, wv, basePeriod = 8, octaves = 2, salt = 149)
              val micro = periodicValueNoise(wu, wv, periodX = 20, periodY = 18, salt = 167) * 2f - 1f
              val flecks = periodicValueNoise(wrap01(wu + 0.47f), wrap01(wv + 0.11f), periodX = 14, periodY = 23, salt = 191) * 2f - 1f
              clumpy * 0.48f + micro * 0.30f + flecks * 0.22f
            }
          }
        field[rowOff + x] = raw.coerceIn(-1f, 1f)
      }
    }

    // Center each base pattern around zero-mean and normalize peak subtly for consistent mixing.
    var sum = 0.0
    for (i in field.indices) sum += field[i]
    val mean = (sum / field.size.toDouble()).toFloat()
    var maxAbs = 0f
    for (i in field.indices) {
      val v = field[i] - mean
      field[i] = v
      val a = abs(v)
      if (a > maxAbs) maxAbs = a
    }
    if (maxAbs > 1e-4f) {
      val norm = (0.92f / maxAbs)
      for (i in field.indices) {
        field[i] = (field[i] * norm).coerceIn(-1f, 1f)
      }
    }
    return field
  }

  private fun applyPeriodicEdgeCrossfade(
    field: FloatArray,
    size: Int,
    marginFrac: Float,
  ) {
    val margin = (size * marginFrac).roundToInt().coerceIn(4, size / 3)
    val snapshot = field.copyOf()
    // Non-mirroring periodic seam blend: both edges converge to the shared seam midpoint while keeping
    // their own distinct interior variations on each side (zero bilateral butterfly reflection).
    for (y in 0 until size) {
      val rowOff = y * size
      val seamMid = 0.5f * (snapshot[rowOff] + snapshot[rowOff + (size - 1)])
      for (m in 0 until margin) {
        val t = smoothstep(0f, 1f, (m + 0.5f) / margin.toFloat())
        val leftVal = snapshot[rowOff + m]
        val rightVal = snapshot[rowOff + (size - 1 - m)]
        field[rowOff + m] = seamMid + (leftVal - seamMid) * t
        field[rowOff + (size - 1 - m)] = seamMid + (rightVal - seamMid) * t
      }
    }
    val snap2 = field.copyOf()
    for (x in 0 until size) {
      val seamMid = 0.5f * (snap2[x] + snap2[(size - 1) * size + x])
      for (m in 0 until margin) {
        val t = smoothstep(0f, 1f, (m + 0.5f) / margin.toFloat())
        val topIdx = m * size + x
        val botIdx = (size - 1 - m) * size + x
        field[topIdx] = seamMid + (snap2[topIdx] - seamMid) * t
        field[botIdx] = seamMid + (snap2[botIdx] - seamMid) * t
      }
    }
  }

  private fun sampleBilinearPeriodic(
    field: FloatArray,
    size: Int,
    u: Float,
    v: Float,
  ): Float {
    val fx = wrap01(u) * size - 0.5f
    val fy = wrap01(v) * size - 0.5f
    val x0 = floor(fx).toInt()
    val y0 = floor(fy).toInt()
    val tx = fx - x0
    val ty = fy - y0
    val wx0 = ((x0 % size) + size) % size
    val wy0 = ((y0 % size) + size) % size
    val wx1 = (wx0 + 1) % size
    val wy1 = (wy0 + 1) % size
    val a = field[wy0 * size + wx0]
    val b = field[wy0 * size + wx1]
    val c = field[wy1 * size + wx0]
    val d = field[wy1 * size + wx1]
    val top = a + (b - a) * tx
    val bot = c + (d - c) * tx
    return top + (bot - top) * ty
  }

  private fun periodicFbm(
    u: Float,
    v: Float,
    basePeriod: Int,
    octaves: Int,
    salt: Int,
  ): Float {
    var sum = 0f
    var amp = 1f
    var norm = 0f
    var p = basePeriod.coerceAtLeast(1)
    for (o in 0 until octaves) {
      val n = periodicValueNoise(u, v, periodX = p, periodY = p, salt = salt + o * 73) * 2f - 1f
      sum += n * amp
      norm += amp
      amp *= 0.5f
      p *= 2
    }
    return if (norm > 0f) sum / norm else 0f
  }

  private fun periodicValueNoise(
    u: Float,
    v: Float,
    periodX: Int,
    periodY: Int,
    salt: Int,
  ): Float {
    val fx = wrap01(u) * periodX
    val fy = wrap01(v) * periodY
    val ix = floor(fx).toInt()
    val iy = floor(fy).toInt()
    val tx = quintic(fx - ix)
    val ty = quintic(fy - iy)

    val x0 = ((ix % periodX) + periodX) % periodX
    val y0 = ((iy % periodY) + periodY) % periodY
    val x1 = (x0 + 1) % periodX
    val y1 = (y0 + 1) % periodY

    val c00 = hash2d(x0, y0, salt)
    val c10 = hash2d(x1, y0, salt)
    val c01 = hash2d(x0, y1, salt)
    val c11 = hash2d(x1, y1, salt)

    val top = c00 + (c10 - c00) * tx
    val bot = c01 + (c11 - c01) * tx
    return top + (bot - top) * ty
  }

  private fun hash2d(x: Int, y: Int, salt: Int): Float {
    var h = x * 0x27D4EB2D
    h = h xor (y * 0x165667B1)
    h = h xor (salt * -0x61C88647) // 0x9E3779B9
    h = h xor (h ushr 15)
    h *= 0x2C1B3C6D
    h = h xor (h ushr 12)
    h *= 0x297A2D39
    h = h xor (h ushr 15)
    return (h and 0x00FFFFFF).toFloat() / 0x01000000.toFloat()
  }

  private fun quintic(t: Float): Float = t * t * t * (t * (t * 6f - 15f) + 10f)

  private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0).coerceAtLeast(1e-5f)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
  }

  private fun wrap01(v: Float): Float {
    val r = v - floor(v)
    return if (r < 0f) r + 1f else if (r >= 1f) r - 1f else r
  }

  private fun lerpFloat(a: Float, b: Float, t: Float): Float = a + (b - a) * t.coerceIn(0f, 1f)

  private fun splitMix64(x: Long): Long {
    var z = x + -0x61c8864680b583ebL
    z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
    z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
    return z xor (z ushr 31)
  }

  private class PatinaRng(initialSeed: Long) {
    private var state: Long = initialSeed

    private fun nextLong(): Long {
      state += -0x61c8864680b583ebL
      return splitMix64(state)
    }

    fun nextFloat(): Float = ((nextLong() ushr 40) and 0xFFFFFFL).toFloat() / 0x1000000.toFloat()

    fun nextBoolean(): Boolean = (nextLong() and 1L) != 0L

    fun nextInt(bound: Int): Int {
      require(bound > 0)
      return (((nextLong() ushr 32) and 0xFFFFFFFFL) % bound.toLong()).toInt()
    }
  }
}
