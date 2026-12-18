package com.openspotify.app.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadProgressSummaryTest {
    @Test
    fun completedItemsContributeToOverallProgressAndCount() {
        val summary = DownloadProgressSummary.from(
            listOf(
                item("done", DownloadState.DONE),
                item("active", DownloadState.DOWNLOADING, bytesDownloaded = 50, totalBytes = 100),
                item("queued", DownloadState.QUEUED)
            )
        )

        assertEquals(1, summary.completed)
        assertEquals(3, summary.total)
        assertEquals(0.5f, summary.progress, 0.001f)
    }

    private fun item(
        id: String,
        state: DownloadState,
        bytesDownloaded: Long = 0,
        totalBytes: Long = -1
    ) = DownloadQueueItem(
        id = id,
        trackId = id,
        title = id,
        artist = "",
        state = state,
        bytesDownloaded = bytesDownloaded,
        totalBytes = totalBytes
    )
}
