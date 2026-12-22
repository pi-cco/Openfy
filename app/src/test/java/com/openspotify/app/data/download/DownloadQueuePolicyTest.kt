package com.openspotify.app.data.download

import com.openspotify.app.data.model.DownloadQueueItem
import com.openspotify.app.data.model.DownloadState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadQueuePolicyTest {
    @Test
    fun queuedDownloadingAndRetryingItemsKeepBannerVisible() {
        val queue = listOf(
            item("q", DownloadState.QUEUED),
            item("d", DownloadState.DOWNLOADING),
            item("r", DownloadState.FAILED, retryPending = true)
        )
        assertTrue(DownloadQueuePolicy.hasActive(queue))
        assertTrue(DownloadQueuePolicy.shouldShowBanner(queue, sheetOpen = false))
    }

    @Test
    fun externalRetryPendingFlagAlsoCountsAsActive() {
        val queue = listOf(item("r", DownloadState.FAILED))
        assertFalse(DownloadQueuePolicy.hasActive(queue))
        assertTrue(DownloadQueuePolicy.hasActive(queue) { id -> id == "r" })
        assertTrue(DownloadQueuePolicy.shouldShowBanner(queue, isRetryPending = { id -> id == "r" }))
    }

    @Test
    fun doneAndCancelledOnlyQueueHidesBanner() {
        val queue = listOf(
            item("done", DownloadState.DONE),
            item("cancel", DownloadState.CANCELLED)
        )
        assertFalse(DownloadQueuePolicy.hasActive(queue))
        assertFalse(DownloadQueuePolicy.hasFailures(queue))
        assertFalse(DownloadQueuePolicy.shouldShowBanner(queue, sheetOpen = false))
    }

    @Test
    fun failedItemsKeepBannerDiscoverableUntilDismissed() {
        val queue = listOf(
            item("done", DownloadState.DONE),
            item("failed", DownloadState.FAILED)
        )
        assertTrue(DownloadQueuePolicy.hasFailures(queue))
        assertTrue(DownloadQueuePolicy.shouldShowBanner(queue, sheetOpen = false))
        assertFalse(DownloadQueuePolicy.prunableFinishedIds(queue).contains("failed"))
    }

    @Test
    fun openedSheetKeepsBannerVisibleWhileQueueNonEmpty() {
        val doneOnly = listOf(item("done", DownloadState.DONE))
        assertTrue(DownloadQueuePolicy.shouldShowBanner(doneOnly, sheetOpen = true))
        assertFalse(DownloadQueuePolicy.shouldShowBanner(emptyList(), sheetOpen = true))
    }

    @Test
    fun sheetHidesWhenQueueEmpties() {
        val doneOnly = listOf(item("done", DownloadState.DONE))
        assertTrue(DownloadQueuePolicy.shouldShowSheet(doneOnly, sheetRequested = true))
        assertFalse(DownloadQueuePolicy.shouldShowSheet(emptyList(), sheetRequested = true))
        assertFalse(DownloadQueuePolicy.shouldShowSheet(doneOnly, sheetRequested = false))
    }

    @Test
    fun sheetShowsActiveFailedAndCancelledRowsButNotCompletedOnes() {
        val queue = listOf(
            item("q", DownloadState.QUEUED),
            item("f", DownloadState.FAILED),
            item("c", DownloadState.CANCELLED),
            item("done", DownloadState.DONE)
        )
        assertEquals(listOf("q", "f", "c"), DownloadQueuePolicy.visibleSheetItems(queue).map { it.id })
    }

    @Test
    fun onlyDoneAndCancelledRowsAreAutomaticallyPrunable() {
        val queue = listOf(
            item("q", DownloadState.QUEUED),
            item("d", DownloadState.DOWNLOADING),
            item("f", DownloadState.FAILED, retryPending = true),
            item("final", DownloadState.FAILED),
            item("cancelled", DownloadState.CANCELLED),
            item("done", DownloadState.DONE)
        )
        assertEquals(setOf("cancelled", "done"), DownloadQueuePolicy.prunableFinishedIds(queue))
    }

    private fun item(
        id: String,
        state: DownloadState,
        retryPending: Boolean = false
    ) = DownloadQueueItem(
        id = id,
        trackId = id,
        title = id,
        artist = "artist",
        state = state,
        retryPending = retryPending
    )
}
