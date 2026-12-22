package com.openspotify.app.data.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class DownloadFailurePolicyTest {
    @Test
    fun unknownHostMapsToNoInternetConnection() {
        val info = DownloadFailurePolicy.classify(UnknownHostException("music.example.com"))
        assertEquals(DownloadFailurePolicy.REASON_OFFLINE, info.reason)
        assertFalse(info.isRetryable)
        assertTrue(info.retryText.isNotBlank())
    }

    @Test
    fun connectExceptionMapsToNoInternetConnection() {
        val info = DownloadFailurePolicy.classify(ConnectException("Connection refused"))
        assertEquals(DownloadFailurePolicy.REASON_OFFLINE, info.reason)
        assertFalse(info.isRetryable)
    }

    @Test
    fun nestedOfflineCauseIsDetected() {
        val error = IllegalStateException("wrapper", UnknownHostException("api.test"))
        assertEquals(DownloadFailurePolicy.REASON_OFFLINE, DownloadFailurePolicy.reasonFor(error))
    }

    @Test
    fun socketTimeoutMapsToConnectionTimedOut() {
        val info = DownloadFailurePolicy.classify(SocketTimeoutException("read timed out"))
        assertEquals(DownloadFailurePolicy.REASON_TIMEOUT, info.reason)
        assertTrue(info.isRetryable)
    }

    @Test
    fun messageTimeoutMapsToConnectionTimedOut() {
        assertEquals(
            DownloadFailurePolicy.REASON_TIMEOUT,
            DownloadFailurePolicy.reasonForMessage("Request timed out while fetching audio")
        )
    }

    @Test
    fun http403MapsToBlockedRequest() {
        assertEquals(
            DownloadFailurePolicy.REASON_BLOCKED,
            DownloadFailurePolicy.reasonForMessage("Audio download failed: HTTP 403")
        )
    }

    @Test
    fun http404MapsToAudioSourceUnavailable() {
        assertEquals(
            DownloadFailurePolicy.REASON_UNAVAILABLE,
            DownloadFailurePolicy.reasonForMessage("HTTP 404")
        )
    }

    @Test
    fun http429MapsToTooManyRequests() {
        assertEquals(
            DownloadFailurePolicy.REASON_TOO_MANY_REQUESTS,
            DownloadFailurePolicy.reasonForMessage("Response code: 429")
        )
    }

    @Test
    fun http5xxMapsToServerError() {
        assertEquals(
            DownloadFailurePolicy.REASON_SERVER_ERROR,
            DownloadFailurePolicy.reasonForMessage("Audio download failed: HTTP 503")
        )
        assertEquals(
            DownloadFailurePolicy.REASON_SERVER_ERROR,
            DownloadFailurePolicy.reasonForMessage("Server error 500")
        )
    }

    @Test
    fun resolutionFailureMapsToPlayableVersionMessage() {
        assertEquals(
            DownloadFailurePolicy.REASON_RESOLUTION,
            DownloadFailurePolicy.reasonForMessage("Could not resolve playable audio source")
        )
        assertEquals(
            DownloadFailurePolicy.REASON_RESOLUTION,
            DownloadFailurePolicy.reasonForMessage("Provider: No source URL for Song")
        )
    }

    @Test
    fun emptyBodyAndEmptyFileMapToEmptyResponse() {
        assertEquals(
            DownloadFailurePolicy.REASON_EMPTY_RESPONSE,
            DownloadFailurePolicy.reasonForMessage("Audio download failed: empty body")
        )
        assertEquals(
            DownloadFailurePolicy.REASON_EMPTY_RESPONSE,
            DownloadFailurePolicy.reasonForMessage("Audio download failed: empty file")
        )
    }

    @Test
    fun unknownTechnicalMessageFallsBackToGenericRetryCopy() {
        val info = DownloadFailurePolicy.classify(IllegalStateException("weird codec bug #42"))
        assertEquals(DownloadFailurePolicy.REASON_GENERIC, info.reason)
        assertTrue(info.reason.contains("tap retry"))
        assertTrue(info.isRetryable)
    }

    @Test
    fun blankMessageFallsBackToGenericCopy() {
        assertEquals(DownloadFailurePolicy.REASON_GENERIC, DownloadFailurePolicy.reasonForMessage(""))
        assertEquals(DownloadFailurePolicy.REASON_GENERIC, DownloadFailurePolicy.reasonFor(null))
        assertEquals(DownloadFailurePolicy.REASON_GENERIC, DownloadFailurePolicy.classify("").reason)
    }

    @Test
    fun retryingAndFinalMessagesUseFriendlyReason() {
        assertEquals(
            "Retrying in 30s (1/3) · No internet connection",
            DownloadFailurePolicy.retryingMessage(
                attempt = 1,
                maxAttempts = 3,
                secondsUntilRetry = 30,
                reason = DownloadFailurePolicy.REASON_OFFLINE
            )
        )
        assertEquals(
            "Failed after 3 attempts · Connection timed out",
            DownloadFailurePolicy.finalFailureMessage(3, DownloadFailurePolicy.REASON_TIMEOUT)
        )
        assertEquals(
            "Failed after 1 attempt · No internet connection",
            DownloadFailurePolicy.finalFailureMessage(1, DownloadFailurePolicy.REASON_OFFLINE)
        )
    }
}
