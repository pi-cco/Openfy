package com.openspotify.app.player

object PlayerRecoveryPolicy {
    private const val MAX_ONLINE_RECOVERY_ATTEMPTS = 1

    // Mirrors androidx.media3.common.PlaybackException error code values so this policy stays pure JVM.
    const val ERROR_CODE_UNSPECIFIED = 1000
    const val ERROR_CODE_REMOTE_ERROR = 1001
    const val ERROR_CODE_BEHIND_LIVE_WINDOW = 1002
    const val ERROR_CODE_TIMEOUT = 1003
    const val ERROR_CODE_FAILED_RUNTIME_CHECK = 1004

    const val ERROR_CODE_IO_UNSPECIFIED = 2000
    const val ERROR_CODE_IO_NETWORK_CONNECTION_FAILED = 2001
    const val ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT = 2002
    const val ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE = 2003
    const val ERROR_CODE_IO_BAD_HTTP_STATUS = 2004
    const val ERROR_CODE_IO_FILE_NOT_FOUND = 2005
    const val ERROR_CODE_IO_NO_PERMISSION = 2006
    const val ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED = 2007
    const val ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE = 2008

    const val ERROR_CODE_PARSING_CONTAINER_MALFORMED = 3001
    const val ERROR_CODE_PARSING_MANIFEST_MALFORMED = 3002
    const val ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED = 3003
    const val ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED = 3004

    const val ERROR_CODE_DECODER_INIT_FAILED = 4001
    const val ERROR_CODE_DECODER_QUERY_FAILED = 4002
    const val ERROR_CODE_DECODING_FAILED = 4003
    const val ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES = 4004
    const val ERROR_CODE_DECODING_FORMAT_UNSUPPORTED = 4005

    const val ERROR_CODE_AUDIO_TRACK_INIT_FAILED = 5001
    const val ERROR_CODE_AUDIO_TRACK_WRITE_FAILED = 5002
    const val ERROR_CODE_AUDIO_TRACK_OFFLOAD_WRITE_FAILED = 5003
    const val ERROR_CODE_AUDIO_TRACK_OFFLOAD_INIT_FAILED = 5004

    const val ERROR_CODE_DRM_MIN = 6000
    const val ERROR_CODE_DRM_MAX = 6999

    fun shouldAttemptOnlineRecovery(
        isLocalTrack: Boolean,
        offlineOnly: Boolean,
        attemptsForRequest: Int,
        errorCode: Int
    ): Boolean {
        if (isLocalTrack || offlineOnly || attemptsForRequest >= MAX_ONLINE_RECOVERY_ATTEMPTS) {
            return false
        }
        return when (errorCode) {
            ERROR_CODE_UNSPECIFIED,
            ERROR_CODE_REMOTE_ERROR,
            ERROR_CODE_BEHIND_LIVE_WINDOW,
            ERROR_CODE_TIMEOUT -> true
            in 2000..2999 -> true
            in 3000..3999 -> true
            in 4000..4999 -> true
            else -> false
        }
    }

    fun friendlyErrorMessage(
        errorCode: Int,
        httpStatusCode: Int?,
        detail: String?
    ): String {
        if (httpStatusCode != null) {
            return when (httpStatusCode) {
                403, 410 -> "Stream expired or access denied (HTTP $httpStatusCode). Tap play to retry."
                404 -> "Audio stream could not be found (HTTP 404)."
                429 -> "Too many requests to the audio server (HTTP 429). Try again shortly."
                in 500..599 -> "Audio server error (HTTP $httpStatusCode). Try again shortly."
                else -> "Audio stream failed (HTTP $httpStatusCode)."
            }
        }

        return when (errorCode) {
            ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ->
                "Network connection failed. Check your internet connection."
            ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            ERROR_CODE_TIMEOUT ->
                "Connection timed out while loading audio. Check your network and retry."
            ERROR_CODE_IO_BAD_HTTP_STATUS ->
                "Audio stream was rejected by the server. Tap play to retry."
            ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE ->
                "Received invalid audio stream data. Tap play to retry."
            ERROR_CODE_IO_FILE_NOT_FOUND ->
                "Audio file is missing from storage."
            ERROR_CODE_IO_NO_PERMISSION ->
                "Permission denied while opening the audio file."
            ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED ->
                "Blocked insecure audio stream. Tap play to retry."
            ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE ->
                "Audio stream ended unexpectedly. Tap play to retry."
            ERROR_CODE_IO_UNSPECIFIED ->
                "Could not load audio stream. Check your connection."
            ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            ERROR_CODE_PARSING_MANIFEST_MALFORMED ->
                "Audio stream data was corrupted or unreadable."
            ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
            ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ->
                "This audio format is not supported on this device."
            ERROR_CODE_DECODER_INIT_FAILED,
            ERROR_CODE_DECODER_QUERY_FAILED,
            ERROR_CODE_DECODING_FAILED ->
                "Audio decoder failed to play this track."
            ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
            ERROR_CODE_AUDIO_TRACK_WRITE_FAILED,
            ERROR_CODE_AUDIO_TRACK_OFFLOAD_WRITE_FAILED,
            ERROR_CODE_AUDIO_TRACK_OFFLOAD_INIT_FAILED ->
                "Could not start audio output on this device."
            in ERROR_CODE_DRM_MIN..ERROR_CODE_DRM_MAX ->
                "This audio stream is protected and cannot be played."
            else -> {
                val cleaned = detail?.trim().orEmpty()
                if (cleaned.isNotEmpty()) "Playback failed: $cleaned" else "Playback failed. Tap play to retry."
            }
        }
    }
}
