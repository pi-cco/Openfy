package com.openspotify.app.data.model

import com.openspotify.app.data.db.DownloadedTrackEntity

data class ExistingDownloadRecord(
    val id: String,
    val title: String,
    val removableEntity: DownloadedTrackEntity? = null
)

data class DuplicateResolutionPlan(
    val toDownload: List<Track>,
    val toRemove: List<DownloadedTrackEntity>,
    val skippedCount: Int
)

object DuplicateDownloadPolicy {
    fun normalizeTitle(value: String): String =
        value.lowercase().replace(Regex("\\s+"), " ").trim()

    fun isActiveQueueItem(
        item: DownloadQueueItem,
        isRetryPending: (String) -> Boolean = { false }
    ): Boolean = item.state == DownloadState.QUEUED ||
        item.state == DownloadState.DOWNLOADING ||
        (item.state == DownloadState.FAILED && isRetryPending(item.id))

    fun existingRecords(
        library: List<DownloadedTrackEntity>,
        queue: List<DownloadQueueItem>,
        isRetryPending: (String) -> Boolean = { false }
    ): List<ExistingDownloadRecord> {
        val fromLibrary = library.map { entity ->
            ExistingDownloadRecord(
                id = entity.id,
                title = entity.title,
                removableEntity = entity
            )
        }
        val fromQueue = queue
            .filter { isActiveQueueItem(it, isRetryPending) }
            .map { item ->
                ExistingDownloadRecord(
                    id = item.trackId,
                    title = item.title,
                    removableEntity = null
                )
            }
        return fromLibrary + fromQueue
    }

    fun findDuplicateTitles(
        tracks: List<Track>,
        existing: List<ExistingDownloadRecord>
    ): List<String> = tracks
        .filter { track -> matchesAny(track, existing).isNotEmpty() }
        .map { it.displayTitle }

    fun resolve(
        tracks: List<Track>,
        existing: List<ExistingDownloadRecord>,
        choice: DuplicateChoice?
    ): DuplicateResolutionPlan {
        val known = existing.toMutableList()
        val toDownload = mutableListOf<Track>()
        val toRemove = mutableListOf<DownloadedTrackEntity>()
        var skipped = 0

        for (track in tracks) {
            val matches = matchesAny(track, known)
            when {
                matches.isEmpty() -> {
                    toDownload += track
                    known += ExistingDownloadRecord(track.id, track.displayTitle)
                }
                choice == DuplicateChoice.REPLACE -> {
                    val removable = matches.mapNotNull { it.removableEntity }
                    toRemove += removable
                    known.removeAll(matches.filter { it.removableEntity != null }.toSet())
                    val stillCollidingId = known.any { it.id == track.id }
                    val targetTrack = if (stillCollidingId) {
                        track.copy(
                            id = uniqueStorageId(track.id, known.map { it.id }),
                            title = uniqueTitle(track.displayTitle, known.map { it.title })
                        )
                    } else {
                        track
                    }
                    toDownload += targetTrack
                    known += ExistingDownloadRecord(targetTrack.id, targetTrack.displayTitle)
                }
                choice == DuplicateChoice.KEEP -> {
                    val newTitle = uniqueTitle(track.displayTitle, known.map { it.title })
                    val newId = if (known.any { it.id == track.id }) {
                        uniqueStorageId(track.id, known.map { it.id })
                    } else {
                        track.id
                    }
                    val kept = track.copy(
                        id = newId,
                        title = newTitle
                    )
                    toDownload += kept
                    known += ExistingDownloadRecord(kept.id, kept.title)
                }
                else -> skipped++
            }
        }

        return DuplicateResolutionPlan(
            toDownload = toDownload,
            toRemove = toRemove.distinctBy { it.id },
            skippedCount = skipped
        )
    }

    fun uniqueTitle(base: String, existingTitles: Collection<String>): String {
        val normalized = existingTitles.map(::normalizeTitle).toSet()
        var n = 2
        var candidate = "$base ($n)"
        while (normalizeTitle(candidate) in normalized) {
            n++
            candidate = "$base ($n)"
        }
        return candidate
    }

    fun uniqueStorageId(baseId: String, existingIds: Collection<String>): String {
        val root = baseId.substringBefore("#dup_")
        val idSet = existingIds.toSet()
        var n = 1
        var candidate = "$root#dup_$n"
        while (candidate in idSet) {
            n++
            candidate = "$root#dup_$n"
        }
        return candidate
    }

    private fun matchesAny(
        track: Track,
        known: List<ExistingDownloadRecord>
    ): List<ExistingDownloadRecord> {
        val normalizedTitle = normalizeTitle(track.displayTitle)
        return known.filter { record ->
            record.id == track.id || normalizeTitle(record.title) == normalizedTitle
        }
    }
}
