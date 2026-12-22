package com.openfy.app.data.download

import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale

/**
 * User-facing failure copy for a download attempt.
 * [reason] is the short primary message; [retryText] is the retry hint.
 */
data class DownloadFailureInfo(
    val reason: String,
    val retryText: String,
    val isRetryable: Boolean = true
)

/**
 * Pure translation from technical download exceptions/messages into short,
 * friendly failure reasons so raw provider errors never leak into primary UI copy.
 */
object DownloadFailurePolicy {
    const val REASON_OFFLINE = "No internet connection"
    const val REASON_TIMEOUT = "Connection timed out"
    const val REASON_BLOCKED = "The provider blocked the request"
    const val REASON_UNAVAILABLE = "Audio source unavailable"
    const val REASON_TOO_MANY_REQUESTS = "Too many requests — try again later"
    const val REASON_SERVER_ERROR = "Server error — try again later"
    const val REASON_RESOLUTION = "Couldn't find a playable version of this song"
    const val REASON_EMPTY_RESPONSE = "Empty response from audio source"
    const val REASON_GENERIC = "Download failed — tap retry"

    private const val RETRY_TEXT = "Tap retry to try again"
    private const val OFFLINE_RETRY_TEXT = "Connect to the internet, then tap retry"

    private val HTTP_CODE_REGEX = Regex("""(?:http|status|code)\D{0,8}(\d{3})""", RegexOption.IGNORE_CASE)
    private val FALLBACK_HTTP_CODE_REGEX = Regex("""\b(403|404|429|5\d{2})\b""")

    private val EMPTY_MARKERS = listOf(
        "empty body",
        "empty response",
        "empty file",
        "body is empty",
        "response is empty",
        "returned empty",
        "zero bytes",
        "returned no data"
    )

    private val RESOLUTION_MARKERS = listOf(
        "could not resolve playable audio source",
        "couldn't resolve playable audio source",
        "could not resolve audio",
        "couldn't resolve audio",
        "unable to resolve audio",
        "failed to resolve audio",
        "resolve playable",
        "no playable",
        "no source url",
        "missing source url",
        "non-https stream url",
        "unavailable"
    )

    private val TIMEOUT_MARKERS = listOf(
        "timeout",
        "timed out",
        "sockettimeout",
        "deadline exceeded"
    )

    private val OFFLINE_MARKERS = listOf(
        "unknownhost",
        "unknown host",
        "unable to resolve host",
        "no address associated with hostname",
        "connectexception",
        "connection refused",
        "failed to connect",
        "network is unreachable",
        "no internet",
        "offline",
        "network unavailable",
        "not connected",
        "no network"
    )

    fun classify(error: Throwable?): DownloadFailureInfo {
        if (error == null) return generic()
        val chain = generateSequence(error) { it.cause }.take(6).toList()
        if (chain.any { it is UnknownHostException || it is ConnectException || it is NoRouteToHostException }) {
            return offline()
        }
        if (chain.any { it is SocketTimeoutException }) {
            return timeout()
        }
        val text = buildString {
            chain.forEach { throwable ->
                append(throwable::class.java.simpleName)
                append(' ')
                throwable.message?.let { append(it) }
                append(' ')
            }
        }
        return classifyText(text)
    }

    fun classify(message: String?): DownloadFailureInfo = classifyText(message.orEmpty())

    fun reasonFor(error: Throwable?): String = classify(error).reason

    fun reasonForMessage(message: String?): String = classify(message).reason

    fun retryingMessage(
        attempt: Int,
        maxAttempts: Int,
        secondsUntilRetry: Long,
        reason: String
    ): String = "Retrying in ${secondsUntilRetry}s ($attempt/$maxAttempts) · ${reason.ifBlank { REASON_GENERIC }}"

    fun finalFailureMessage(attempts: Int, reason: String): String {
        val noun = if (attempts == 1) "attempt" else "attempts"
        return "Failed after $attempts $noun · ${reason.ifBlank { REASON_GENERIC }}"
    }

    private fun classifyText(raw: String): DownloadFailureInfo {
        val text = raw.trim()
        if (text.isBlank()) return generic()
        val lower = text.lowercase(Locale.ROOT)
        if (containsAny(lower, EMPTY_MARKERS)) return info(REASON_EMPTY_RESPONSE)
        val httpCode = httpCodeFrom(text)
        if (httpCode != null) return httpFailure(httpCode)
        if (lower.contains("audio source unavailable")) return info(REASON_UNAVAILABLE)
        if (containsAny(lower, RESOLUTION_MARKERS)) return info(REASON_RESOLUTION)
        if (containsAny(lower, TIMEOUT_MARKERS)) return timeout()
        if (containsAny(lower, OFFLINE_MARKERS)) return offline()
        return generic()
    }

    private fun httpCodeFrom(text: String): Int? {
        HTTP_CODE_REGEX.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
        val lower = text.lowercase(Locale.ROOT)
        if (lower.contains("error") ||
            lower.contains("failed") ||
            lower.contains("response") ||
            lower.contains("status") ||
            lower.contains("http")
        ) {
            FALLBACK_HTTP_CODE_REGEX.find(text)?.value?.toIntOrNull()?.let { return it }
        }
        return null
    }

    private fun httpFailure(code: Int): DownloadFailureInfo = when (code) {
        403 -> info(REASON_BLOCKED)
        404 -> info(REASON_UNAVAILABLE)
        429 -> info(REASON_TOO_MANY_REQUESTS)
        in 500..599 -> info(REASON_SERVER_ERROR)
        in 400..499 -> info(REASON_UNAVAILABLE)
        else -> generic()
    }

    private fun containsAny(text: String, markers: List<String>): Boolean =
        markers.any { text.contains(it) }

    private fun info(reason: String) = DownloadFailureInfo(reason = reason, retryText = RETRY_TEXT)

    private fun offline() = DownloadFailureInfo(
        reason = REASON_OFFLINE,
        retryText = OFFLINE_RETRY_TEXT,
        isRetryable = false
    )

    private fun timeout() = DownloadFailureInfo(reason = REASON_TIMEOUT, retryText = RETRY_TEXT)

    private fun generic() = DownloadFailureInfo(reason = REASON_GENERIC, retryText = RETRY_TEXT)
}
