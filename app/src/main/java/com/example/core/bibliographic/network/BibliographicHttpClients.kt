package com.example.core.bibliographic.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.core.data.local.media.CoverPlaceholderDetector
import com.example.core.model.MetadataSource
import com.example.core.model.ProviderOutcomeState
import com.example.core.model.SearchEditionCandidate
import com.example.core.model.SourceQueryStatus
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

data class HttpTextSnapshot(
  val code: Int,
  val isSuccessful: Boolean,
  val body: String?,
)

suspend fun OkHttpClient.executeTextCall(request: Request): HttpTextSnapshot =
  suspendCancellableCoroutine { cont ->
    val call = newCall(request)
    cont.invokeOnCancellation {
      runCatching { call.cancel() }
    }
    call.enqueue(
      object : Callback {
        override fun onFailure(call: Call, e: IOException) {
          if (!cont.isActive) return
          if (call.isCanceled()) {
            cont.resumeWithException(CancellationException("HTTP call cancelled", e))
          } else {
            cont.resumeWithException(e)
          }
        }

        override fun onResponse(call: Call, response: Response) {
          try {
            response.use { resp ->
              val bodyStr = resp.body?.string()
              if (cont.isActive) {
                cont.resume(
                  HttpTextSnapshot(
                    code = resp.code,
                    isSuccessful = resp.isSuccessful,
                    body = bodyStr,
                  )
                )
              }
            }
          } catch (t: Throwable) {
            if (!cont.isActive) return
            if (t is CancellationException || call.isCanceled()) {
              cont.resumeWithException(CancellationException("HTTP call cancelled", t))
            } else {
              cont.resumeWithException(t)
            }
          }
        }
      }
    )
  }

interface ConnectivityChecker {
  fun isOnline(): Boolean
}

class AndroidConnectivityChecker(private val context: Context) : ConnectivityChecker {
  override fun isOnline(): Boolean {
    return runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
          ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
      }
      .getOrDefault(true)
  }
}

data class SourceAdapterResult(
  val status: SourceQueryStatus,
  val candidates: List<SearchEditionCandidate> = emptyList(),
)

data class AdapterSearchRequest(
  val rawQuery: String,
  val parsedIntent: com.example.core.bibliographic.domain.ParsedSearchIntent,
  val page: Int = 1,
  val pageSize: Int = 30,
  val expandSecondary: Boolean = false,
)

interface BibliographicSourceAdapter {
  val source: MetadataSource

  suspend fun searchByIsbn(isbn13: String?, isbn10: String?, rawIsbn: String): SourceAdapterResult

  suspend fun searchByQuery(query: String): SourceAdapterResult

  suspend fun searchPaginated(request: AdapterSearchRequest): SourceAdapterResult {
    val isbn = request.parsedIntent.parsedIsbn
    return if (isbn != null) {
      if (request.page > 1) {
        SourceAdapterResult(SourceQueryStatus(source = source, state = ProviderOutcomeState.EMPTY))
      } else {
        searchByIsbn(isbn.isbn13, isbn.isbn10, isbn.cleaned)
      }
    } else {
      if (request.page > 1) {
        SourceAdapterResult(SourceQueryStatus(source = source, state = ProviderOutcomeState.EMPTY))
      } else {
        searchByQuery(request.rawQuery)
      }
    }
  }

  suspend fun fetchEditionsForWork(externalWorkKey: String): SourceAdapterResult =
    SourceAdapterResult(
      status = SourceQueryStatus(source = source, state = ProviderOutcomeState.EMPTY),
      candidates = emptyList(),
    )

  suspend fun fetchEditionsForWorkPage(
    externalWorkKey: String,
    offset: Int = 0,
    limit: Int = 100,
  ): SourceAdapterResult =
    if (offset == 0) fetchEditionsForWork(externalWorkKey)
    else SourceAdapterResult(
      status = SourceQueryStatus(source = source, state = ProviderOutcomeState.EMPTY),
      candidates = emptyList(),
    )
}

object BibliographicHttpClients {
  const val USER_AGENT = "DipeLibris/1.3 (Android; personal-library-catalog; mailto:support@dipelibris.app)"
  const val CONTACT_EMAIL = "support@dipelibris.app"

  val json: Json =
    Json {
      ignoreUnknownKeys = true
      isLenient = true
      coerceInputValues = true
      explicitNulls = false
    }

  val okHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(5, TimeUnit.SECONDS)
      .readTimeout(8, TimeUnit.SECONDS)
      .writeTimeout(5, TimeUnit.SECONDS)
      .connectionPool(okhttp3.ConnectionPool(8, 3, TimeUnit.MINUTES))
      .addInterceptor { chain ->
        val original: Request = chain.request()
        val request =
          original
            .newBuilder()
            .header("User-Agent", USER_AGENT)
            .apply {
              if (original.header("Accept") == null) {
                header("Accept", "application/json")
              }
            }
            .build()
        chain.proceed(request)
      }
      .build()
  }

  val imageOkHttpClient: OkHttpClient by lazy {
    val imageDispatcher =
      Dispatcher().apply {
        maxRequests = 48
        maxRequestsPerHost = 12
      }
    OkHttpClient.Builder()
      .dispatcher(imageDispatcher)
      .connectTimeout(5, TimeUnit.SECONDS)
      .readTimeout(8, TimeUnit.SECONDS)
      .writeTimeout(5, TimeUnit.SECONDS)
      .connectionPool(okhttp3.ConnectionPool(12, 3, TimeUnit.MINUTES))
      .addInterceptor { chain ->
        val original: Request = chain.request()
        val request =
          original
            .newBuilder()
            .header("User-Agent", USER_AGENT)
            .apply {
              if (original.header("Accept") == null) {
                header("Accept", "image/avif,image/webp,image/png,image/jpeg,*/*;q=0.8")
              }
            }
            .build()
        val response = chain.proceed(request)
        val reqUrl = request.url.toString()
        if (!response.isSuccessful || !CoverPlaceholderDetector.isGoogleBooksHost(reqUrl)) {
          return@addInterceptor response
        }
        val body = response.body ?: return@addInterceptor response
        val contentLength = body.contentLength()
        if (contentLength > 8L * 1024L * 1024L) {
          return@addInterceptor response
        }
        val mediaType = body.contentType()
        val bytes = body.bytes()
        if (CoverPlaceholderDetector.isGooglePlaceholderBytes(reqUrl, mediaType?.toString(), bytes)) {
          return@addInterceptor response
            .newBuilder()
            .code(404)
            .message("Google Books placeholder rejected")
            .body(ByteArray(0).toResponseBody(null))
            .build()
        }
        response
          .newBuilder()
          .header("X-Dipe-Placeholder-Checked", "1")
          .body(bytes.toResponseBody(mediaType))
          .build()
      }
      .build()
  }
}

private val YEAR_REGEX = Regex("(1[4-9]\\d{2}|20\\d{2}|2100)")

internal fun extractYear(raw: String?): Int? {
  if (raw.isNullOrBlank()) return null
  val match = YEAR_REGEX.find(raw) ?: return null
  return match.value.toIntOrNull()?.takeIf { it in 1400..2100 }
}
