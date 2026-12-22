package com.openspotify.app.data.model

enum class DownloadState { QUEUED, DOWNLOADING, DONE, FAILED, CANCELLED }

data class DownloadQueueItem(
    val id: String,
    val trackId: String,
    val title: String,
    val artist: String,
    val state: DownloadState,
    val sourceUrl: String? = null,
    val message: String = "",
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = -1L,
    val bytesPerSecond: Long = 0L,
    val durationSeconds: Long = 0L,
    val thumbnailUrl: String? = null,
    val album: String? = null,
    val genre: String? = null,
    val retryPending: Boolean = false
)
