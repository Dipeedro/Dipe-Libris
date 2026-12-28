package com.example.core.history

import android.content.Context
import java.io.InputStream
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Lazy, offline reader for the embedded historical package. Nothing is
 * parsed at app startup: the changelog loads on the public screen, the
 * index/detail on Dev Mode entry, and a diff only when expanded.
 */
class HistoryRepository(private val context: Context) {

  private val json = Json { ignoreUnknownKeys = true }

  @Volatile private var metaCache: HistoryMeta? = null
  @Volatile private var changelogCache: ChangelogPackage? = null
  @Volatile private var indexCache: List<CommitIndexEntry>? = null
  @Volatile private var detailCache: List<CommitDetail>? = null
  @Volatile private var knownBuildsCache: KnownBuildsPackage? = null
  @Volatile private var diffIndexCache: Map<String, DiffIndexEntry>? = null

  private fun readAsset(name: String): String =
    context.assets.open("history/$name").bufferedReader(Charsets.UTF_8).use { it.readText() }

  suspend fun meta(): HistoryMeta =
    metaCache ?: withContext(Dispatchers.IO) {
      json.decodeFromString<HistoryMeta>(readAsset("meta.json")).also { metaCache = it }
    }

  suspend fun changelog(): ChangelogPackage =
    changelogCache ?: withContext(Dispatchers.IO) {
      json.decodeFromString<ChangelogPackage>(readAsset("changelog.json"))
        .also { changelogCache = it }
    }

  suspend fun commitIndex(): List<CommitIndexEntry> =
    indexCache ?: withContext(Dispatchers.IO) {
      json.decodeFromString<List<CommitIndexEntry>>(readAsset("commits-index.json"))
        .also { indexCache = it }
    }

  suspend fun commitDetails(): List<CommitDetail> =
    detailCache ?: withContext(Dispatchers.IO) {
      json.decodeFromString<List<CommitDetail>>(readAsset("commits-detail.json"))
        .also { detailCache = it }
    }

  suspend fun knownBuilds(): KnownBuildsPackage =
    knownBuildsCache ?: withContext(Dispatchers.IO) {
      json.decodeFromString<KnownBuildsPackage>(readAsset("builds-known.json"))
        .also { knownBuildsCache = it }
    }

  private suspend fun diffIndex(): Map<String, DiffIndexEntry> =
    diffIndexCache ?: withContext(Dispatchers.IO) {
      json.decodeFromString<Map<String, DiffIndexEntry>>(readAsset("diffs-index.json"))
        .also { diffIndexCache = it }
    }

  /**
   * Textual diff of one commit, streamed from the single patch archive:
   * decompresses and discards the prefix before the commit's offset,
   * then reads only its slice. Noreply e-mails are redacted for display.
   */
  suspend fun diffText(seq: Int): String {
    val entry = diffIndex()[seq.toString()] ?: return ""
    return withContext(Dispatchers.IO) {
      context.assets.open("history/diffs.patch.dat").use { raw ->
        readDiffSlice(raw, entry)
      }
    }
  }

  companion object {
    private val NOREPLY_EMAIL =
      Regex("""[A-Za-z0-9._%+\-]+@users\.noreply\.github\.com|noreply@github\.com""")

    /** Hides noreply e-mails in anything the UI renders or copies. */
    fun redactNoreplyEmails(text: String): String =
      NOREPLY_EMAIL.replace(text, "[e-mail oculto]")

    fun readDiffSlice(gzippedPatch: InputStream, entry: DiffIndexEntry): String {
      GZIPInputStream(gzippedPatch).use { gzip ->
        var remainingSkip = entry.offset
        val buffer = ByteArray(64 * 1024)
        while (remainingSkip > 0) {
          val read = gzip.read(buffer, 0, minOf(buffer.size.toLong(), remainingSkip).toInt())
          if (read < 0) return ""
          remainingSkip -= read
        }
        val out = ByteArray(entry.length.toInt())
        var filled = 0
        while (filled < out.size) {
          val read = gzip.read(out, filled, out.size - filled)
          if (read < 0) break
          filled += read
        }
        return redactNoreplyEmails(String(out, 0, filled, Charsets.UTF_8))
      }
    }
  }
}

/** Pure search/filter over the commit index (+ detail for body/analysis). */
fun filterCommits(
  index: List<CommitIndexEntry>,
  detailsBySeq: Map<Int, CommitDetail>,
  query: String,
  role: String?,
  publicVersion: String?,
  changeType: String?,
  newestFirst: Boolean = true,
): List<CommitIndexEntry> {
  val needle = query.trim().lowercase()
  val seqNeedle = needle.removePrefix("#").toIntOrNull()
  val filtered =
    index.filter { entry ->
      if (role != null && entry.role != role) return@filter false
      if (publicVersion != null && entry.publicVersion != publicVersion) return@filter false
      if (changeType != null) {
        val types = detailsBySeq[entry.seq]?.analysis?.changeTypes().orEmpty()
        if (changeType !in types) return@filter false
      }
      if (needle.isEmpty()) return@filter true
      if (seqNeedle != null && entry.seq == seqNeedle) return@filter true
      if (entry.hash.startsWith(needle)) return@filter true
      if (entry.subject.lowercase().contains(needle)) return@filter true
      if (entry.author.lowercase().contains(needle)) return@filter true
      // Body search uses the message only; e-mails are never searchable.
      val message = detailsBySeq[entry.seq]?.message.orEmpty()
      message.lowercase().contains(needle)
    }
  return if (newestFirst) filtered.sortedByDescending { it.seq } else filtered.sortedBy { it.seq }
}
