package com.openspotify.app.data.update

import com.openspotify.app.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

/**
 * GitHub Releases REST API client supporting conditional `ETag`/`If-None-Match`, rate-limit
 * backoff handling, cooperative coroutine cancellation, and bounded companion `.sha256` sidecar
 * fetches.
 */
class GitHubReleaseClient(
    private val owner: String = BuildConfig.GITHUB_OWNER,
    private val repo: String = BuildConfig.GITHUB_REPO,
    private val client: OkHttpClient = defaultHttpClient()
) {

    suspend fun fetchReleases(
        installedVersion: String,
        etag: String? = null,
        cachedJson: String? = null
    ): GitHubFetchOutcome = withContext(Dispatchers.IO) {
        val url = "https://api.github.com/repos/$owner/$repo/releases?per_page=$RELEASES_PAGE_SIZE"
        val requestBuilder = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", GITHUB_API_VERSION)
            .header("User-Agent", userAgent(installedVersion))
            .get()

        if (!etag.isNullOrBlank() && !cachedJson.isNullOrBlank()) {
            requestBuilder.header("If-None-Match", etag)
        }

        val call = client.newCall(requestBuilder.build())
        try {
            call.awaitOutcome { response ->
                when (response.code) {
                    200 -> {
                        val body = readBoundedUtf8(response.body, MAX_RELEASES_JSON_BYTES)
                            ?: return@awaitOutcome GitHubFetchOutcome.Unavailable(
                                message = "GitHub release response was empty or too large.",
                                httpCode = 200
                            )
                        GitHubFetchOutcome.Success(
                            rawJson = body,
                            etag = response.header("ETag"),
                            fromCache = false
                        )
                    }
                    304 -> {
                        if (!cachedJson.isNullOrBlank()) {
                            GitHubFetchOutcome.Success(
                                rawJson = cachedJson,
                                etag = response.header("ETag") ?: etag,
                                fromCache = true
                            )
                        } else {
                            GitHubFetchOutcome.Unavailable(
                                message = "Release cache was empty after 304 Not Modified.",
                                httpCode = 304
                            )
                        }
                    }
                    403, 429 -> {
                        val remaining = response.header("X-RateLimit-Remaining")?.trim()
                        val resetHeader = response.header("X-RateLimit-Reset")?.trim()?.toLongOrNull()
                        val retryAfterSec = response.header("Retry-After")?.trim()?.toLongOrNull()
                        val isRateLimited = response.code == 429 ||
                            remaining == "0" ||
                            resetHeader != null ||
                            retryAfterSec != null
                        if (isRateLimited) {
                            val now = System.currentTimeMillis()
                            val resetAtMs = when {
                                resetHeader != null && resetHeader > 0L -> resetHeader * 1000L
                                retryAfterSec != null && retryAfterSec > 0L -> now + retryAfterSec * 1000L
                                else -> now + DEFAULT_RATE_LIMIT_BACKOFF_MS
                            }
                            GitHubFetchOutcome.RateLimited(resetAtMs = resetAtMs)
                        } else {
                            GitHubFetchOutcome.Unavailable(
                                message = "Updates are currently unavailable (HTTP ${response.code}).",
                                httpCode = response.code
                            )
                        }
                    }
                    404 -> GitHubFetchOutcome.Unavailable(
                        message = "Update repository is unavailable (HTTP 404).",
                        httpCode = 404
                    )
                    else -> GitHubFetchOutcome.Unavailable(
                        message = "Could not check for updates (HTTP ${response.code}).",
                        httpCode = response.code
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            GitHubFetchOutcome.NetworkError(
                message = "Could not reach GitHub. Check your internet connection and try again.",
                cause = e
            )
        }
    }

    /**
     * Fetches a companion `.sha256` / `SHA256SUMS` / `checksums.txt` asset from a trusted GitHub
     * HTTPS URL, capped at [MAX_CHECKSUM_BYTES] (64 KB).
     */
    suspend fun fetchChecksumText(
        url: String,
        installedVersion: String
    ): String? = withContext(Dispatchers.IO) {
        if (!GitHubReleaseParser.isTrustedGitHubHttpsUrl(url)) return@withContext null

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent(installedVersion))
            .get()
            .build()

        val call = client.newCall(request)
        try {
            call.awaitOutcome { response ->
                if (!response.isSuccessful) return@awaitOutcome null
                if (!response.request.url.isHttps) return@awaitOutcome null
                readBoundedUtf8(response.body, MAX_CHECKSUM_BYTES)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            null
        }
    }

    private suspend fun <T> Call.awaitOutcome(transform: (Response) -> T): T =
        suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { cancel() }
            enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) {
                        continuation.resumeWith(Result.failure(e))
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching {
                        response.use { res -> transform(res) }
                    }
                    if (continuation.isActive) {
                        continuation.resumeWith(result)
                    }
                }
            })
        }

    private fun readBoundedUtf8(body: ResponseBody?, maxBytes: Int): String? {
        if (body == null) return null
        val declared = body.contentLength()
        if (declared > maxBytes.toLong()) return null
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        var total = 0
        body.byteStream().use { input ->
            while (true) {
                val read = input.read(buf)
                if (read < 0) break
                total += read
                if (total > maxBytes) return null
                out.write(buf, 0, read)
            }
        }
        return out.toString(StandardCharsets.UTF_8.name())
    }

    private fun userAgent(installedVersion: String): String {
        val clean = installedVersion.trim().ifEmpty { BuildConfig.VERSION_NAME }
        return "Openfy/$clean (Android)"
    }

    companion object {
        private const val RELEASES_PAGE_SIZE = 10
        private const val GITHUB_API_VERSION = "2022-11-28"
        private const val MAX_RELEASES_JSON_BYTES = 2 * 1024 * 1024 // 2 MB
        private const val MAX_CHECKSUM_BYTES = 64 * 1024 // 64 KB
        private const val DEFAULT_RATE_LIMIT_BACKOFF_MS = 15L * 60L * 1000L // 15 min

        private fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(false)
            .addNetworkInterceptor { chain ->
                val request = chain.request()
                if (!request.url.isHttps) {
                    throw IOException("Blocked non-HTTPS request to ${request.url.host}")
                }
                chain.proceed(request)
            }
            .build()
    }
}
