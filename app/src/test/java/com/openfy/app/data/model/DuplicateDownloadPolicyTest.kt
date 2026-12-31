package com.openfy.app.data.model

import com.openfy.app.data.db.DownloadedTrackEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DuplicateDownloadPolicyTest {
    @Test
    fun replaceCannotRemoveNamesakesByOtherArtistsOrOnOtherAlbums() {
        val saved = entity("old", "Home").copy(artist = "Nova", album = "Night")
        val queued = DownloadQueueItem("queued", "other", "Home", "River", DownloadState.QUEUED)
        val existing = DuplicateDownloadPolicy.existingRecords(listOf(saved), listOf(queued))
        val candidates = listOf(
            Track("next", "Home", "Sol"),
            Track("day", "Home", "Nova", album = "Day"),
            Track("missing", "Home", "Unknown artist")
        )
        val plan = DuplicateDownloadPolicy.resolve(candidates, existing, DuplicateChoice.REPLACE)
        assertTrue(plan.toRemove.isEmpty())
        assertEquals(candidates, plan.toDownload)
        assertTrue(DuplicateDownloadPolicy.findDuplicateTitles(candidates, existing).isEmpty())
        assertEquals(listOf("Home"), DuplicateDownloadPolicy.findDuplicateTitles(
            listOf(Track("matching", "Home", " nova ", album = "Night")), existing
        ))
    }

    @Test
    fun keepBothGeneratesDistinctStorageIdPreservingSourceUrlAndUniqueTitle() {
        val existingEntity = entity(id = "vid1", title = "Midnight City")
        val existing = DuplicateDownloadPolicy.existingRecords(
            library = listOf(existingEntity),
            queue = emptyList()
        )
        val incoming = Track(
            id = "vid1",
            title = "Midnight City",
            artist = "M83",
            durationSeconds = 243,
            thumbnailUrl = "https://img.example/1.jpg",
            sourceUrl = "https://www.youtube.com/watch?v=vid1"
        )

        val plan = DuplicateDownloadPolicy.resolve(
            tracks = listOf(incoming, incoming),
            existing = existing,
            choice = DuplicateChoice.KEEP
        )

        assertEquals(2, plan.toDownload.size)
        assertTrue(plan.toRemove.isEmpty())
        assertEquals(0, plan.skippedCount)

        val first = plan.toDownload[0]
        val second = plan.toDownload[1]
        assertNotEquals("vid1", first.id)
        assertNotEquals(first.id, second.id)
        assertEquals("Midnight City (2)", first.title)
        assertEquals("Midnight City (3)", second.title)
        assertEquals("https://www.youtube.com/watch?v=vid1", first.sourceUrl)
        assertEquals("https://www.youtube.com/watch?v=vid1", second.sourceUrl)
    }

    @Test
    fun replaceMarksLibraryDuplicateForRemovalAndPreservesTrackId() {
        val existingEntity = entity(id = "vid1", title = "Midnight City")
        val existing = DuplicateDownloadPolicy.existingRecords(
            library = listOf(existingEntity),
            queue = emptyList()
        )
        val incoming = Track(
            id = "vid1",
            title = "Midnight City",
            artist = "M83",
            sourceUrl = "https://www.youtube.com/watch?v=vid1"
        )

        val plan = DuplicateDownloadPolicy.resolve(
            tracks = listOf(incoming),
            existing = existing,
            choice = DuplicateChoice.REPLACE
        )

        assertEquals(listOf(existingEntity), plan.toRemove)
        assertEquals(1, plan.toDownload.size)
        assertEquals("vid1", plan.toDownload[0].id)
        assertEquals(0, plan.skippedCount)
    }

    @Test
    fun skipOmitsDuplicatesAndCountsSkipped() {
        val existing = DuplicateDownloadPolicy.existingRecords(
            library = listOf(entity(id = "vid1", title = "  Midnight   City ")),
            queue = emptyList()
        )
        val dup = Track(id = "vid1", title = "Midnight City", artist = "M83")
        val fresh = Track(id = "vid2", title = "Outro", artist = "M83")

        val plan = DuplicateDownloadPolicy.resolve(
            tracks = listOf(dup, fresh),
            existing = existing,
            choice = DuplicateChoice.SKIP
        )

        assertEquals(listOf(fresh), plan.toDownload)
        assertTrue(plan.toRemove.isEmpty())
        assertEquals(1, plan.skippedCount)
    }

    @Test
    fun activeQueueCollisionsAreDetectedForQueuedDownloadingAndRetryPending() {
        val retryItemId = "q3_retry"
        val queue = listOf(
            DownloadQueueItem(id = "q1", trackId = "t1", title = "Queued Song", artist = "A", state = DownloadState.QUEUED),
            DownloadQueueItem(id = "q2", trackId = "t2", title = "Active Song", artist = "B", state = DownloadState.DOWNLOADING),
            DownloadQueueItem(id = retryItemId, trackId = "t3", title = "Retry Song", artist = "C", state = DownloadState.FAILED),
            DownloadQueueItem(id = "q4", trackId = "t4", title = "Done Song", artist = "D", state = DownloadState.DONE),
            DownloadQueueItem(id = "q5", trackId = "t5", title = "Cancelled Song", artist = "E", state = DownloadState.CANCELLED)
        )
        val existing = DuplicateDownloadPolicy.existingRecords(
            library = emptyList(),
            queue = queue,
            isRetryPending = { it == retryItemId }
        )

        val candidates = listOf(
            Track(id = "t1", title = "Queued Song"),
            Track(id = "t2", title = "Active Song"),
            Track(id = "t3", title = "Retry Song"),
            Track(id = "t4", title = "Done Song"),
            Track(id = "t5", title = "Cancelled Song")
        )

        val duplicates = DuplicateDownloadPolicy.findDuplicateTitles(candidates, existing)
        assertEquals(listOf("Queued Song", "Active Song", "Retry Song"), duplicates)

        val skipPlan = DuplicateDownloadPolicy.resolve(candidates, existing, DuplicateChoice.SKIP)
        assertEquals(3, skipPlan.skippedCount)
        assertEquals(listOf("t4", "t5"), skipPlan.toDownload.map { it.id })

        val keepPlan = DuplicateDownloadPolicy.resolve(listOf(candidates[0]), existing, DuplicateChoice.KEEP)
        assertEquals(1, keepPlan.toDownload.size)
        assertNotEquals("t1", keepPlan.toDownload[0].id)
        assertEquals("Queued Song (2)", keepPlan.toDownload[0].title)
    }

    private fun entity(id: String, title: String) = DownloadedTrackEntity(
        id = id,
        title = title,
        artist = "Artist",
        durationSeconds = 180,
        thumbnailUrl = null,
        localPath = "/tmp/$id.mp3"
    )
}
