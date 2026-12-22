package com.openspotify.app.data.download

import com.openspotify.app.data.model.DownloadQueueItem
import com.openspotify.app.data.model.DownloadState

/**
 * Pure rules for the download status banner/sheet and automatic queue cleanup.
 */
object DownloadQueuePolicy {
    fun isActiveItem(
        item: DownloadQueueItem,
        isRetryPending: (String) -> Boolean = { false }
    ): Boolean = item.state == DownloadState.QUEUED ||
        item.state == DownloadState.DOWNLOADING ||
        (item.state == DownloadState.FAILED && (item.retryPending || isRetryPending(item.id)))

    fun hasActive(
        queue: List<DownloadQueueItem>,
        isRetryPending: (String) -> Boolean = { false }
    ): Boolean = queue.any { isActiveItem(it, isRetryPending) }

    fun hasFailures(queue: List<DownloadQueueItem>): Boolean =
        queue.any { it.state == DownloadState.FAILED }

    fun activeItems(
        queue: List<DownloadQueueItem>,
        isRetryPending: (String) -> Boolean = { false }
    ): List<DownloadQueueItem> = queue.filter { isActiveItem(it, isRetryPending) }

    fun failedItems(queue: List<DownloadQueueItem>): List<DownloadQueueItem> =
        queue.filter { it.state == DownloadState.FAILED }

    /** Items shown inside the sheet; completed rows are summarized by the header instead. */
    fun visibleSheetItems(queue: List<DownloadQueueItem>): List<DownloadQueueItem> =
        queue.filterNot { it.state == DownloadState.DONE }

    /**
     * The header pill stays visible while work is active, while a failure still
     * needs attention, or while the sheet the user opened is on screen.
     */
    fun shouldShowBanner(
        queue: List<DownloadQueueItem>,
        sheetOpen: Boolean = false,
        isRetryPending: (String) -> Boolean = { false }
    ): Boolean = hasActive(queue, isRetryPending) ||
        hasFailures(queue) ||
        (sheetOpen && queue.isNotEmpty())

    fun shouldShowSheet(queue: List<DownloadQueueItem>, sheetRequested: Boolean): Boolean =
        sheetRequested && queue.isNotEmpty()

    /** DONE and CANCELLED rows may be pruned automatically; FAILED stays until dismissed. */
    fun prunableFinishedIds(queue: List<DownloadQueueItem>): Set<String> =
        queue.asSequence()
            .filter { it.state == DownloadState.DONE || it.state == DownloadState.CANCELLED }
            .mapTo(linkedSetOf()) { it.id }
}
