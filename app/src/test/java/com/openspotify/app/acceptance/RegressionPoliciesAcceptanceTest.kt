package com.openspotify.app.acceptance

import com.openspotify.app.data.db.DownloadedTrackEntity
import com.openspotify.app.data.download.DownloadQueueCodec
import com.openspotify.app.data.library.LibrarySortOrder
import com.openspotify.app.data.library.LibrarySortPolicy
import com.openspotify.app.data.lyrics.LrcParser
import com.openspotify.app.data.lyrics.LyricsRepository
import com.openspotify.app.data.model.DownloadQueueItem
import com.openspotify.app.data.model.DownloadState
import com.openspotify.app.data.model.DuplicateChoice
import com.openspotify.app.data.model.DuplicateDownloadPolicy
import com.openspotify.app.data.model.LyricLine
import com.openspotify.app.data.model.SearchItemKind
import com.openspotify.app.data.model.Track
import com.openspotify.app.data.search.InnertubeSearchProvider
import com.openspotify.app.data.search.UploadAgeFilterPolicy
import com.openspotify.app.player.PlaybackModePolicy
import com.openspotify.app.player.PlaybackSpeedPolicy
import com.openspotify.app.player.QueueReorderPolicy
import com.openspotify.app.player.TrackFade
import com.openspotify.app.ui.AppViewModel
import com.openspotify.app.ui.HomeFeedKind
import com.openspotify.app.ui.HomeFeedPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/**
 * Black-box acceptance and regression checks for all key R3 bug fixes and R2 policies.
 */
class RegressionPoliciesAcceptanceTest {

    // ---- B01 & B03: QueueReorderPolicy move-down, index tracking, and duplicate-ID retention ----

    @Test
    fun queueReorderMoveDownAndUpMatchesFinalTargetSemantics() {
        val initial = listOf("t0", "t1", "t2", "t3")

        // B01 regression: moving index 1 -> 2 must actually swap t1 and t2 (not no-op)
        val afterMoveDown = QueueReorderPolicy.move(initial, from = 1, to = 2)
        assertEquals(listOf("t0", "t2", "t1", "t3"), afterMoveDown)

        // Moving index 2 -> 1 restores initial order
        assertEquals(initial, QueueReorderPolicy.move(afterMoveDown, from = 2, to = 1))

        // Moving head to tail and tail to head
        assertEquals(listOf("t1", "t2", "t3", "t0"), QueueReorderPolicy.move(initial, from = 0, to = 3))
        assertEquals(listOf("t3", "t0", "t1", "t2"), QueueReorderPolicy.move(initial, from = 3, to = 0))
    }

    @Test
    fun queueReorderIndexTrackingAndDuplicateIdRemoval() {
        // Current track is 1 ("b"). Move "a" (0) down past current (to 2) -> current becomes 0.
        assertEquals(0, QueueReorderPolicy.moveIndex(currentIndex = 1, from = 0, to = 2))
        // Move "d" (3) up onto current (to 1) -> current shifts right to 2.
        assertEquals(2, QueueReorderPolicy.moveIndex(currentIndex = 1, from = 3, to = 1))
        // Move current item (1) down to 3 -> current follows to 3.
        assertEquals(3, QueueReorderPolicy.moveIndex(currentIndex = 1, from = 1, to = 3))

        // B03 regression: removing one copy of "dup" must keep URI while another copy remains.
        val afterRemoveCopy = listOf("a", "dup", "b")
        assertTrue(QueueReorderPolicy.retainUriOnRemove(afterRemoveCopy, removedId = "dup"))
        assertFalse(QueueReorderPolicy.retainUriOnRemove(listOf("a", "b"), removedId = "dup"))

        // User-queued retention only cares about copies strictly after currentIndex.
        assertTrue(QueueReorderPolicy.retainUserQueuedOnRemove(listOf("a", "dup", "dup"), currentIndex = 0, removedId = "dup"))
        assertFalse(QueueReorderPolicy.retainUserQueuedOnRemove(listOf("dup", "a", "b"), currentIndex = 1, removedId = "dup"))
        assertFalse(QueueReorderPolicy.retainUserQueuedOnRemove(listOf("a", "dup"), currentIndex = 1, removedId = "dup"))
    }

    // ---- B04: TrackFade backward-seek and transition safety ----

    @Test
    fun trackFadeBackwardSeekAndTransitionSafety() {
        // B04 regression: if outgoing position leaked into fadeStartPositionMs (180_000ms)
        // or user seeks backward below fadeStartPositionMs, gain must remain 1f (never muted).
        assertEquals(1f, TrackFade.fadeInGain(positionMs = 0L, fadeStartPositionMs = 180_000L, fadeMs = 3_000L), 0.001f)
        assertEquals(1f, TrackFade.fadeInGain(positionMs = 1_500L, fadeStartPositionMs = 2_000L, fadeMs = 3_000L), 0.001f)

        // Normal fade-in from 0ms over 4000ms
        assertEquals(0f, TrackFade.fadeInGain(0L, 0L, 4_000L), 0.001f)
        assertEquals(0.5f, TrackFade.fadeInGain(2_000L, 0L, 4_000L), 0.001f)
        assertEquals(1f, TrackFade.fadeInGain(5_000L, 0L, 4_000L), 0.001f)

        // Short track clamps fade-out window to duration / 2
        assertEquals(1f, TrackFade.fadeOutGain(positionMs = 3_000L, durationMs = 6_000L, fadeMs = 10_000L, hasNextTrack = true), 0.001f)
        assertEquals(0.5f, TrackFade.fadeOutGain(positionMs = 4_500L, durationMs = 6_000L, fadeMs = 10_000L, hasNextTrack = true), 0.001f)
        assertEquals(0f, TrackFade.fadeOutGain(positionMs = 6_000L, durationMs = 6_000L, fadeMs = 10_000L, hasNextTrack = true), 0.001f)

        // Without next track, fadeOut stays 1f
        assertEquals(1f, TrackFade.fadeOutGain(positionMs = 5_900L, durationMs = 6_000L, fadeMs = 2_000L, hasNextTrack = false), 0.001f)
    }

    // ---- B09: DownloadQueueCodec metadata round-trip & legacy compatibility ----

    @Test
    fun downloadQueueCodecRoundTripsRichMetadataAndLegacyPayloads() {
        val items = listOf(
            DownloadQueueItem(
                id = "q_1",
                trackId = "vid_1",
                title = "Resonance",
                artist = "HOME",
                state = DownloadState.DOWNLOADING,
                sourceUrl = "https://www.youtube.com/watch?v=vid_1",
                durationSeconds = 212L,
                thumbnailUrl = "https://i.ytimg.com/vi/vid_1/hqdefault.jpg",
                album = "Odyssey",
                genre = "Synthwave"
            )
        )
        val encoded = DownloadQueueCodec.encode(items)
        val decoded = DownloadQueueCodec.decode(encoded)

        assertEquals(1, decoded.size)
        val restored = decoded.single()
        assertEquals("q_1", restored.id)
        assertEquals("vid_1", restored.trackId)
        assertEquals(DownloadState.QUEUED, restored.state)
        assertEquals(212L, restored.durationSeconds)
        assertEquals("https://i.ytimg.com/vi/vid_1/hqdefault.jpg", restored.thumbnailUrl)
        assertEquals("Odyssey", restored.album)
        assertEquals("Synthwave", restored.genre)

        // Legacy JSON missing new metadata fields decodes safely with defaults
        val legacyJson = """[{"id":"q_old","trackId":"vid_old","title":"Legacy","artist":"Artist","sourceUrl":""}]"""
        val legacyDecoded = DownloadQueueCodec.decode(legacyJson)
        assertEquals(1, legacyDecoded.size)
        assertEquals(0L, legacyDecoded[0].durationSeconds)
        assertNull(legacyDecoded[0].sourceUrl)
        assertNull(legacyDecoded[0].thumbnailUrl)
        assertNull(legacyDecoded[0].album)
        assertNull(legacyDecoded[0].genre)
    }

    // ---- B10: DuplicateDownloadPolicy Keep-Both + Active-Queue collision ----

    @Test
    fun duplicateDownloadPolicyKeepBothAndActiveQueueCollisions() {
        val libTrack = entity("vid_1", title = "Nightcall", album = "OutRun")
        val retryId = "q_retry"
        val queue = listOf(
            DownloadQueueItem("q_1", "vid_2", "Tech Noir", "GUNSHIP", DownloadState.QUEUED),
            DownloadQueueItem("q_2", "vid_3", "Sunset", "The Midnight", DownloadState.DOWNLOADING),
            DownloadQueueItem(retryId, "vid_4", "Days of Thunder", "The Midnight", DownloadState.FAILED),
            DownloadQueueItem("q_done", "vid_5", "Finished", "Artist", DownloadState.DONE),
            DownloadQueueItem("q_cancel", "vid_6", "Cancelled", "Artist", DownloadState.CANCELLED)
        )

        val existing = DuplicateDownloadPolicy.existingRecords(
            library = listOf(libTrack),
            queue = queue,
            isRetryPending = { it == retryId }
        )

        val incoming = listOf(
            Track(id = "vid_1", title = "Nightcall", artist = "Kavinsky", sourceUrl = "https://yt/vid_1"),
            Track(id = "vid_2", title = "Tech Noir", artist = "GUNSHIP", sourceUrl = "https://yt/vid_2"),
            Track(id = "vid_3", title = "Sunset", artist = "The Midnight", sourceUrl = "https://yt/vid_3"),
            Track(id = "vid_4", title = "Days of Thunder", artist = "The Midnight", sourceUrl = "https://yt/vid_4"),
            Track(id = "vid_5", title = "Finished", artist = "Artist", sourceUrl = "https://yt/vid_5"),
            Track(id = "vid_6", title = "Cancelled", artist = "Artist", sourceUrl = "https://yt/vid_6")
        )

        // Library + QUEUED + DOWNLOADING + retry-pending must collide; DONE and CANCELLED must not.
        assertEquals(
            listOf("Nightcall", "Tech Noir", "Sunset", "Days of Thunder"),
            DuplicateDownloadPolicy.findDuplicateTitles(incoming, existing)
        )

        // KEEP assigns distinct storage IDs while preserving original sourceUrl and unique titles
        val keepPlan = DuplicateDownloadPolicy.resolve(incoming.take(2), existing, DuplicateChoice.KEEP)
        assertEquals(2, keepPlan.toDownload.size)
        assertTrue(keepPlan.toRemove.isEmpty())
        assertEquals("vid_1#dup_1", keepPlan.toDownload[0].id)
        assertEquals("Nightcall (2)", keepPlan.toDownload[0].title)
        assertEquals("https://yt/vid_1", keepPlan.toDownload[0].sourceUrl)
        assertEquals("vid_2#dup_1", keepPlan.toDownload[1].id)
        assertEquals("Tech Noir (2)", keepPlan.toDownload[1].title)
        assertEquals("https://yt/vid_2", keepPlan.toDownload[1].sourceUrl)

        // REPLACE removes library entity, and if active queue still holds ID it avoids colliding ID
        val replaceLib = DuplicateDownloadPolicy.resolve(listOf(incoming[0]), existing, DuplicateChoice.REPLACE)
        assertEquals(listOf(libTrack), replaceLib.toRemove)
        assertEquals("vid_1", replaceLib.toDownload.single().id)
    }

    // ---- B18: UploadAgeFilterPolicy + InnertubeSearchProvider subtitle parsing ----

    @Test
    fun innertubeSongSubtitleParsingAndUploadAgeFilterPolicy() {
        val provider = InnertubeSearchProvider()
        val testCases = listOf(
            // (subtitle, expectedPublished, minYears, expectedMatch)
            Triple("Kavinsky • 12M views • 6 years ago • 4:18", "6 years ago", 5) to true,
            Triple("Artist · 2018 · 3:40", "2018", 5) to true,
            Triple("Artist | 2024 | 3:12", "2024", 5) to false,
            Triple("Artist • 4 months ago • 2:50", "4 months ago", 1) to false,
            Triple("Artist • 4 months ago • 2:50", "4 months ago", 0) to true,
            Triple("Artist • Album • 3:05", null, 1) to false,
            Triple("Artist • Album • 3:05", null, null) to true
        )

        testCases.forEachIndexed { idx, (spec, expectedMatch) ->
            val (subtitle, expectedPublished, minYears) = spec
            val songJson = JSONObject()
                .put("playlistItemData", JSONObject().put("videoId", "vid_$idx"))
                .put(
                    "flexColumns",
                    JSONArray()
                        .put(flexColumn("Track $idx"))
                        .put(flexColumn(subtitle))
                )
            val parsed = provider.parseMusicItem(songJson, SearchItemKind.SONG)
            assertEquals("Published time mismatch for case $idx", expectedPublished, parsed?.publishedTime)
            assertEquals(
                "Age filter mismatch for case $idx",
                expectedMatch,
                UploadAgeFilterPolicy.matchesMinUploadYears(
                    publishedTime = parsed?.publishedTime,
                    minYears = minYears,
                    currentYear = 2026
                )
            )
        }
    }

    // ---- B14 & R2: LrcParser timed seek + plain fallback + CancellationException ----

    @Test
    fun lrcParserAndLyricsRepositoryTimedPlainFallbackAndCancellation() = runBlocking {
        val lrc = """
            [ti:Test Song]
            [00:12.50]Verse one
            [00:04.100][00:30.00]Chorus line
            [00:08.00]
        """.trimIndent()
        val parsed = LrcParser.parseLrc(lrc)
        assertEquals(
            listOf(
                LyricLine(4_100L, "Chorus line"),
                LyricLine(12_500L, "Verse one"),
                LyricLine(30_000L, "Chorus line")
            ),
            parsed
        )
        assertEquals(-1, LrcParser.activeLineIndex(parsed, 4_099L))
        assertEquals(0, LrcParser.activeLineIndex(parsed, 4_100L))
        assertEquals(1, LrcParser.activeLineIndex(parsed, 29_999L))
        assertEquals(2, LrcParser.activeLineIndex(parsed, 45_000L))

        // Plain fallback when /api/get returns null and /api/search returns plainLyrics
        val calls = AtomicInteger(0)
        val repo = LyricsRepository { request ->
            calls.incrementAndGet()
            when (request.url.encodedPath) {
                "/api/get" -> null
                "/api/search" -> JSONArray()
                    .put(
                        JSONObject()
                            .put("trackName", "Midnight City")
                            .put("artistName", "M83")
                            .put("duration", 243.0)
                            .put("syncedLyrics", "")
                            .put("plainLyrics", "Waiting in a car\n\nWaiting for a ride in the dark")
                    )
                    .toString()
                else -> null
            }
        }
        val track = Track(id = "t1", title = "Midnight City", artist = "M83", durationSeconds = 243L)
        val firstResult = repo.fetch(track).getOrThrow()
        assertFalse(firstResult.timed)
        assertEquals(listOf("Waiting in a car", "Waiting for a ride in the dark"), firstResult.lines.map { it.text })

        // Cached on subsequent fetch (no additional network calls)
        val secondResult = repo.fetch(track).getOrThrow()
        assertEquals(firstResult, secondResult)
        assertEquals(2, calls.get())

        // CancellationException must propagate rather than turning into Result.failure
        val cancellingRepo = LyricsRepository { throw CancellationException("aborted") }
        try {
            cancellingRepo.fetch(Track(id = "t2", title = "Other", artist = "Artist", durationSeconds = 120L))
            fail("Expected CancellationException to propagate")
        } catch (_: CancellationException) {
            // expected
        }
    }

    // ---- B19 & R2: HomeFeedPolicy ----

    @Test
    fun homeFeedPolicyExcludesUncategorizedRanksTopPlayedAndValidatesTargets() {
        val groups = listOf(
            AppViewModel.LibraryGroup("Uncategorized", null, listOf(entity("1"))),
            AppViewModel.LibraryGroup("Unknown album", null, listOf(entity("2"))),
            AppViewModel.LibraryGroup("  ", null, listOf(entity("3"))),
            AppViewModel.LibraryGroup("Random Access Memories", "art1", listOf(entity("4"))),
            AppViewModel.LibraryGroup("Discovery", "art2", listOf(entity("5")))
        )
        assertEquals(
            listOf("Random Access Memories", "Discovery"),
            HomeFeedPolicy.filterNamedGroups(groups).map { it.name }
        )

        // When only placeholders exist, they are preserved rather than returning empty
        val onlyPlaceholders = groups.take(2)
        assertEquals(2, HomeFeedPolicy.filterNamedGroups(onlyPlaceholders).size)

        // Top played excludes 0-play tracks and respects playCount -> lastPlayedAt -> addedAt -> title -> id
        val tracks = listOf(
            entity("z", title = "Unplayed", playCount = 0),
            entity("a", title = "Zulu", playCount = 4, lastPlayedAt = 500L),
            entity("b", title = "Alpha", playCount = 4, lastPlayedAt = 500L),
            entity("c", title = "Newer", playCount = 4, lastPlayedAt = 900L),
            entity("d", title = "Leader", playCount = 10, lastPlayedAt = 100L)
        )
        assertEquals(listOf("d", "c", "b"), HomeFeedPolicy.topPlayed(tracks, limit = 3).map { it.id })
        assertTrue(HomeFeedPolicy.topPlayed(tracks, limit = 0).isEmpty())

        // Playlist & Liked cards are playable even when downloaded tracks list is empty
        assertTrue(HomeFeedPolicy.hasPlayableTarget(HomeFeedKind.PLAYLIST, emptyList(), playlistId = "pl_1"))
        assertFalse(HomeFeedPolicy.hasPlayableTarget(HomeFeedKind.PLAYLIST, emptyList(), playlistId = null))
        assertTrue(HomeFeedPolicy.hasPlayableTarget(HomeFeedKind.LIKED, emptyList()))
        assertFalse(HomeFeedPolicy.hasPlayableTarget(HomeFeedKind.ALBUM, emptyList()))
        assertFalse(HomeFeedPolicy.hasPlayableTarget(HomeFeedKind.GENRE, emptyList()))
    }

    // ---- R2: LibrarySortPolicy ----

    @Test
    fun librarySortPolicyOrdersDeterministicallyAcrossAllSortModes() {
        val tracks = listOf(
            entity("1", title = "beta", artist = "Zed", durationSeconds = 120L, playCount = 2, lastPlayedAt = 100L, addedAt = 300L),
            entity("2", title = "Alpha", artist = "amy", durationSeconds = 300L, playCount = 5, lastPlayedAt = 50L, addedAt = 100L),
            entity("3", title = "alpha", artist = "Bob", durationSeconds = 300L, playCount = 5, lastPlayedAt = 200L, addedAt = 200L),
            entity("4", title = "Gamma", artist = "amy", durationSeconds = 240L, playCount = 1, lastPlayedAt = 400L, addedAt = 400L)
        )

        assertEquals(listOf("4", "1", "3", "2"), LibrarySortPolicy.sort(tracks, LibrarySortOrder.RECENTLY_ADDED).map { it.id })
        assertEquals(listOf("2", "3", "1", "4"), LibrarySortPolicy.sort(tracks, LibrarySortOrder.TITLE_ASC).map { it.id })
        assertEquals(listOf("2", "4", "3", "1"), LibrarySortPolicy.sort(tracks, LibrarySortOrder.ARTIST_ASC).map { it.id })
        assertEquals(listOf("3", "2", "1", "4"), LibrarySortPolicy.sort(tracks, LibrarySortOrder.MOST_PLAYED).map { it.id })
        assertEquals(listOf("2", "3", "4", "1"), LibrarySortPolicy.sort(tracks, LibrarySortOrder.DURATION_DESC).map { it.id })
    }

    // ---- R2: PlaybackSpeedPolicy ----

    @Test
    fun playbackSpeedPolicyClampingPresetsAndFormatting() {
        assertEquals(0.5f, PlaybackSpeedPolicy.clamp(0.1f), 0.0001f)
        assertEquals(2.0f, PlaybackSpeedPolicy.clamp(3.5f), 0.0001f)
        assertEquals(1.0f, PlaybackSpeedPolicy.clamp(Float.NaN), 0.0001f)

        assertEquals("0.75x", PlaybackSpeedPolicy.formatLabel(0.75f))
        assertEquals("1.0x", PlaybackSpeedPolicy.formatLabel(1.0f))
        assertEquals("1.25x", PlaybackSpeedPolicy.formatLabel(1.25f))
        assertEquals("1.5x", PlaybackSpeedPolicy.formatLabel(1.5f))
        assertEquals("2.0x", PlaybackSpeedPolicy.formatLabel(2.0f))

        // Preset cycling wraps from 2.0x back to 0.75x
        assertEquals(1.0f, PlaybackSpeedPolicy.nextPreset(0.75f), 0.001f)
        assertEquals(1.25f, PlaybackSpeedPolicy.nextPreset(1.0f), 0.001f)
        assertEquals(0.75f, PlaybackSpeedPolicy.nextPreset(2.0f), 0.001f)
    }

    // ---- B15: PlaybackModePolicy bounded concurrency + CancellationException ----

    @Test
    fun playbackModePolicyResolvesWithBoundedConcurrencyAndPropagatesCancellation() = runBlocking(Dispatchers.Default) {
        val tracks = (1..8).map { Track(id = "t$it", title = "Song $it") } +
            Track(id = "t1", title = "Song 1 duplicate") // duplicate ID should resolve once
        val local = mapOf("t2" to "/music/t2.mp3")
        val resolvedIds = AtomicInteger(0)
        val active = AtomicInteger(0)
        val maxActive = AtomicInteger(0)

        val uris = PlaybackModePolicy.resolveUris(
            tracks = tracks,
            localUris = local,
            offlineOnly = false,
            maxConcurrency = 2
        ) { track ->
            val current = active.incrementAndGet()
            maxActive.updateAndGet { prev -> maxOf(prev, current) }
            try {
                delay(25)
                resolvedIds.incrementAndGet()
                "https://stream.test/${track.id}"
            } finally {
                active.decrementAndGet()
            }
        }

        assertTrue("Expected maxActive <= 2, was ${maxActive.get()}", maxActive.get() in 1..2)
        assertEquals(7, resolvedIds.get()) // 8 distinct minus 1 local
        assertEquals("/music/t2.mp3", uris?.get("t2"))
        assertEquals("https://stream.test/t8", uris?.get("t8"))

        // Offline mode rejects incomplete collections without calling remote resolver
        assertNull(
            PlaybackModePolicy.resolveUris(tracks, local, offlineOnly = true) {
                error("Remote resolver must not be invoked in offlineOnly mode")
            }
        )

        // CancellationException propagates immediately
        try {
            PlaybackModePolicy.resolveUris(tracks, emptyMap(), offlineOnly = false, maxConcurrency = 2) { track ->
                if (track.id == "t3") throw CancellationException("stopped")
                "https://stream.test/${track.id}"
            }
            fail("Expected CancellationException")
        } catch (_: CancellationException) {
            // expected
        }
    }

    private fun entity(
        id: String,
        title: String = "Track $id",
        artist: String = "Artist",
        album: String = "Album",
        genre: String = "Electronic",
        durationSeconds: Long = 180L,
        playCount: Int = 0,
        lastPlayedAt: Long = 0L,
        addedAt: Long = 100L
    ) = DownloadedTrackEntity(
        id = id,
        title = title,
        artist = artist,
        durationSeconds = durationSeconds,
        thumbnailUrl = "https://img.test/$id.jpg",
        localPath = "/tmp/$id.mp3",
        album = album,
        genre = genre,
        playCount = playCount,
        lastPlayedAt = lastPlayedAt,
        addedAt = addedAt
    )

    private fun flexColumn(text: String): JSONObject = JSONObject().put(
        "musicResponsiveListItemFlexColumnRenderer",
        JSONObject().put("text", JSONObject().put("simpleText", text))
    )
}
