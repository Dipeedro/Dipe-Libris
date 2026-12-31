package com.example.feature.author

import androidx.annotation.DrawableRes
import com.example.R
import java.text.Normalizer

/**
 * Thirty public-domain/CC0 impressionist and post-impressionist landscapes
 * embedded in the APK as the decorative fallback for authors without an
 * eligible photograph. Provenance for every resource is recorded in
 * `assets/author_fallback_paintings.json`.
 *
 * Selection is apparently random per author but stable: the canonical
 * contributor id decides, so aliases, Book Detail, Author Detail and
 * reopening the app all show the same painting, fully offline. The
 * normalized name is only a fallback for presentations without a local id.
 */
internal object AuthorFallbackPaintings {
  @DrawableRes
  val resources: List<Int> =
    listOf(
      R.drawable.author_fallback_01,
      R.drawable.author_fallback_02,
      R.drawable.author_fallback_03,
      R.drawable.author_fallback_04,
      R.drawable.author_fallback_05,
      R.drawable.author_fallback_06,
      R.drawable.author_fallback_07,
      R.drawable.author_fallback_08,
      R.drawable.author_fallback_09,
      R.drawable.author_fallback_10,
      R.drawable.author_fallback_11,
      R.drawable.author_fallback_12,
      R.drawable.author_fallback_13,
      R.drawable.author_fallback_14,
      R.drawable.author_fallback_15,
      R.drawable.author_fallback_16,
      R.drawable.author_fallback_17,
      R.drawable.author_fallback_18,
      R.drawable.author_fallback_19,
      R.drawable.author_fallback_20,
      R.drawable.author_fallback_21,
      R.drawable.author_fallback_22,
      R.drawable.author_fallback_23,
      R.drawable.author_fallback_24,
      R.drawable.author_fallback_25,
      R.drawable.author_fallback_26,
      R.drawable.author_fallback_27,
      R.drawable.author_fallback_28,
      R.drawable.author_fallback_29,
      R.drawable.author_fallback_30,
    )

  fun indexFor(contributorId: Long, name: String): Int {
    val key =
      if (contributorId > 0) {
        "contributor:$contributorId"
      } else {
        "name:${normalizeName(name)}"
      }
    // FNV-1a 32-bit: tiny, deterministic across processes and versions.
    var hash = -375076303 // 0x811c9dc5 as signed Int
    for (byte in key.toByteArray(Charsets.UTF_8)) {
      hash = hash xor (byte.toInt() and 0xff)
      hash *= 16777619
    }
    return (hash.toLong() and 0xffffffffL).rem(resources.size).toInt()
  }

  @DrawableRes
  fun resourceFor(presentation: AuthorPresentation): Int =
    resources[indexFor(presentation.contributorId, presentation.name)]

  private fun normalizeName(name: String): String =
    Normalizer.normalize(name.trim().lowercase(), Normalizer.Form.NFD)
      .replace(Regex("\\p{Mn}+"), "")
      .replace(Regex("\\s+"), " ")
}
