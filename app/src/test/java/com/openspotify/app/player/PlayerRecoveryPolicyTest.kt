package com.openspotify.app.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerRecoveryPolicyTest {
    @Test
    fun onlineRecoverableErrorsAllowSingleRetryWhenOnline() {
        val recoverableCodes = listOf(
            PlayerRecoveryPolicy.ERROR_CODE_UNSPECIFIED,
            PlayerRecoveryPolicy.ERROR_CODE_TIMEOUT,
            PlayerRecoveryPolicy.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlayerRecoveryPolicy.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlayerRecoveryPolicy.ERROR_CODE_IO_BAD_HTTP_STATUS,
            PlayerRecoveryPolicy.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED,
            PlayerRecoveryPolicy.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlayerRecoveryPolicy.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
            PlayerRecoveryPolicy.ERROR_CODE_DECODING_FAILED
        )

        recoverableCodes.forEach { code ->
            assertTrue(
                "Expected error code $code to allow recovery",
                PlayerRecoveryPolicy.shouldAttemptOnlineRecovery(
                    isLocalTrack = false,
                    offlineOnly = false,
                    attemptsForRequest = 0,
                    errorCode = code
                )
            )
        }
    }

    @Test
    fun recoveryIsBlockedForLocalTracksOfflineModeRepeatedAttemptsAndDrmOrHardwareErrors() {
        assertFalse(
            PlayerRecoveryPolicy.shouldAttemptOnlineRecovery(
                isLocalTrack = true,
                offlineOnly = false,
                attemptsForRequest = 0,
                errorCode = PlayerRecoveryPolicy.ERROR_CODE_IO_FILE_NOT_FOUND
            )
        )
        assertFalse(
            PlayerRecoveryPolicy.shouldAttemptOnlineRecovery(
                isLocalTrack = false,
                offlineOnly = true,
                attemptsForRequest = 0,
                errorCode = PlayerRecoveryPolicy.ERROR_CODE_IO_BAD_HTTP_STATUS
            )
        )
        assertFalse(
            PlayerRecoveryPolicy.shouldAttemptOnlineRecovery(
                isLocalTrack = false,
                offlineOnly = false,
                attemptsForRequest = 1,
                errorCode = PlayerRecoveryPolicy.ERROR_CODE_IO_BAD_HTTP_STATUS
            )
        )
        assertFalse(
            PlayerRecoveryPolicy.shouldAttemptOnlineRecovery(
                isLocalTrack = false,
                offlineOnly = false,
                attemptsForRequest = 0,
                errorCode = PlayerRecoveryPolicy.ERROR_CODE_DRM_MIN
            )
        )
        assertFalse(
            PlayerRecoveryPolicy.shouldAttemptOnlineRecovery(
                isLocalTrack = false,
                offlineOnly = false,
                attemptsForRequest = 0,
                errorCode = PlayerRecoveryPolicy.ERROR_CODE_AUDIO_TRACK_INIT_FAILED
            )
        )
        assertFalse(
            PlayerRecoveryPolicy.shouldAttemptOnlineRecovery(
                isLocalTrack = false,
                offlineOnly = false,
                attemptsForRequest = 0,
                errorCode = PlayerRecoveryPolicy.ERROR_CODE_FAILED_RUNTIME_CHECK
            )
        )
    }

    @Test
    fun friendlyErrorMessageFormatsHttpAndPlaybackErrorCategoriesClearly() {
        val expired403 = PlayerRecoveryPolicy.friendlyErrorMessage(
            errorCode = PlayerRecoveryPolicy.ERROR_CODE_IO_BAD_HTTP_STATUS,
            httpStatusCode = 403,
            detail = "Response code: 403"
        )
        assertTrue(expired403.contains("403"))
        assertTrue(expired403.contains("expired", ignoreCase = true))

        val expired410 = PlayerRecoveryPolicy.friendlyErrorMessage(
            errorCode = PlayerRecoveryPolicy.ERROR_CODE_IO_BAD_HTTP_STATUS,
            httpStatusCode = 410,
            detail = null
        )
        assertTrue(expired410.contains("410"))

        val network = PlayerRecoveryPolicy.friendlyErrorMessage(
            errorCode = PlayerRecoveryPolicy.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            httpStatusCode = null,
            detail = null
        )
        assertTrue(network.contains("network", ignoreCase = true))

        val timeout = PlayerRecoveryPolicy.friendlyErrorMessage(
            errorCode = PlayerRecoveryPolicy.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            httpStatusCode = null,
            detail = null
        )
        assertTrue(timeout.contains("timed out", ignoreCase = true))

        val missingFile = PlayerRecoveryPolicy.friendlyErrorMessage(
            errorCode = PlayerRecoveryPolicy.ERROR_CODE_IO_FILE_NOT_FOUND,
            httpStatusCode = null,
            detail = null
        )
        assertTrue(missingFile.contains("missing", ignoreCase = true))

        val unsupported = PlayerRecoveryPolicy.friendlyErrorMessage(
            errorCode = PlayerRecoveryPolicy.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            httpStatusCode = null,
            detail = null
        )
        assertTrue(unsupported.contains("not supported", ignoreCase = true))

        val customDetail = PlayerRecoveryPolicy.friendlyErrorMessage(
            errorCode = 9999,
            httpStatusCode = null,
            detail = "unexpected source failure"
        )
        assertTrue(customDetail.contains("unexpected source failure"))

        val genericFallback = PlayerRecoveryPolicy.friendlyErrorMessage(
            errorCode = 9999,
            httpStatusCode = null,
            detail = "   "
        )
        assertTrue(genericFallback.contains("retry", ignoreCase = true))
    }
}
