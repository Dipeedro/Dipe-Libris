package com.example.core.history

import com.example.BuildConfig

/**
 * Identity of the exact compilation running now. No single field is
 * enough: re-runs of the same commit share sha, run_number and
 * versionCode, and differ by run_attempt + build timestamp.
 */
data class BuildIdentity(
  val publicVersion: String,
  val versionCode: Int,
  val ciRunNumber: String,
  val ciRunAttempt: String,
  val gitSha: String,
  val gitBranch: String,
  val buildTimeUtc: String,
  val origin: String,
  val ciEvent: String = "",
  val buildType: String = "",
  val debug: Boolean = false,
  val applicationId: String = "",
  val gitDirty: Boolean = false,
  val prHeadSha: String = "",
) {
  val isCi: Boolean get() = ciRunNumber.isNotBlank()
  val isLocal: Boolean get() = !isCi
  val hasKnownCommit: Boolean get() = gitSha.isNotBlank() && gitSha != "unknown"

  /** Tuple that distinguishes every compilation, including CI re-runs. */
  fun uniqueKey(): String =
    listOf(
      publicVersion,
      versionCode.toString(),
      ciRunNumber.ifBlank { "local" },
      ciRunAttempt.ifBlank { "-" },
      gitSha,
      gitBranch,
      buildTimeUtc.ifBlank { "-" },
      origin,
    ).joinToString("|")

  fun summary(): String {
    val buildLabel =
      if (isCi) {
        val attempt = ciRunAttempt.takeIf { it.isNotBlank() && it != "1" }
        if (attempt != null) "build CI #$ciRunNumber.$attempt" else "build CI #$ciRunNumber"
      } else {
        "build local"
      }
    val shaLabel = if (hasKnownCommit) gitSha.take(12) + "…" else "commit não registrado"
    val timeLabel = buildTimeUtc.ifBlank { "sem timestamp" }
    return "Libris $publicVersion (code $versionCode) · $buildLabel · $shaLabel · " +
      "$gitBranch · $timeLabel · $origin · $buildType"
  }

  companion object {
    fun fromBuildConfig(): BuildIdentity =
      BuildIdentity(
        publicVersion = BuildConfig.VERSION_NAME,
        versionCode = BuildConfig.VERSION_CODE,
        ciRunNumber = BuildConfig.CI_RUN_NUMBER,
        ciRunAttempt = BuildConfig.CI_RUN_ATTEMPT,
        gitSha = BuildConfig.GIT_SHA,
        gitBranch = BuildConfig.GIT_BRANCH,
        buildTimeUtc = BuildConfig.BUILD_TIME_UTC,
        origin = BuildConfig.BUILD_ORIGIN,
        ciEvent = BuildConfig.CI_EVENT,
        buildType = BuildConfig.BUILD_TYPE,
        debug = BuildConfig.DEBUG,
        applicationId = BuildConfig.APPLICATION_ID,
        gitDirty = BuildConfig.GIT_DIRTY,
        prHeadSha = BuildConfig.PR_HEAD_SHA,
      )
  }
}
