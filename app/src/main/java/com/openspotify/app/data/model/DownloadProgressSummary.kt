package com.openspotify.app.data.model

data class DownloadProgressSummary(
    val completed: Int,
    val total: Int,
    val progress: Float
) {
    companion object {
        fun from(queue: List<DownloadQueueItem>): DownloadProgressSummary {
            val total = queue.size
            if (total == 0) return DownloadProgressSummary(0, 0, 0f)

            val completed = queue.count { it.state == DownloadState.DONE }
            val progress = queue.sumOf { item ->
                when {
                    item.state == DownloadState.DONE -> 100L
                    item.totalBytes > 0 ->
                        ((item.bytesDownloaded * 100) / item.totalBytes).coerceIn(0, 100)
                    item.state == DownloadState.DOWNLOADING -> 2L
                    else -> 0L
                }
            }.toFloat() / (total * 100f)

            return DownloadProgressSummary(completed, total, progress.coerceIn(0f, 1f))
        }
    }
}
