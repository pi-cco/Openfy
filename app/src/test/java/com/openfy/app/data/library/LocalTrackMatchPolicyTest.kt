package com.openfy.app.data.library

import com.openfy.app.data.db.DownloadedTrackEntity
import com.openfy.app.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalTrackMatchPolicyTest {
    private val saved = DownloadedTrackEntity(
        "video000001", "Home", "Nova", 223, null, "/music/home.m4a", album = "Night"
    )
    private val request = Track("imp:one", "Home", "Nova", 225)

    @Test
    fun explicitRecordingIdsOnlyPlayTheSameRecording() {
        val policy = LocalTrackMatchPolicy(listOf(saved))
        assertNull(policy.match(request.copy(id = "video000002")))
        assertEquals(saved, policy.match(request.copy(id = saved.id, title = "Old Title", album = "Other")))
        val kept = saved.copy(id = "${saved.id}#dup_1", title = "Home (2)")
        assertEquals(kept, LocalTrackMatchPolicy(listOf(kept)).match(request.copy(id = saved.id)))
    }

    @Test
    fun deferredMetadataNeedsOneCompatibleLocalRecording() {
        val a = saved.copy(album = "Night")
        val b = saved.copy(id = "video000002", album = "Day")
        val extended = saved.copy(id = "video000003", album = "Night", durationSeconds = 300)
        val policy = LocalTrackMatchPolicy(listOf(a, b, extended))
        assertNull(policy.match(request))
        assertNull(policy.match(request.copy(album = "Elsewhere")))
        assertNull(policy.match(request.copy(artist = "Unknown artist")))
        assertNull(LocalTrackMatchPolicy(listOf(a)).match(request.copy(durationSeconds = 0)))
        assertEquals(a, policy.match(request.copy(album = "Night")))
        assertEquals(extended, policy.match(request.copy(durationSeconds = 304)))
    }
}
