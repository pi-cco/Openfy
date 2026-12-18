package com.openspotify.app.acceptance

import com.openspotify.app.data.db.DownloadedTrackEntity
import com.openspotify.app.data.download.DownloadQueueCodec
import com.openspotify.app.data.library.LibrarySortOrder
import com.openspotify.app.data.library.LibrarySortPolicy
import com.openspotify.app.data.lyrics.LrcParser
import com.openspotify.app.data.lyrics.LyricsRepository
import com.openspotify.app.data.model.DownloadProgressSummary
import com.openspotify.app.data.model.DownloadQueueItem
import com.openspotify.app.data.model.DownloadState
import com.openspotify.app.data.model.DuplicateChoice
import com.openspotify.app.data.model.DuplicateDownloadPolicy
import com.openspotify.app.data.model.SearchItemKind
import com.openspotify.app.data.model.Track
import com.openspotify.app.data.search.InnertubeSearchProvider
import com.openspotify.app.data.search.UploadAgeFilterPolicy
import com.openspotify.app.player.OnlineCollectionPlaybackPolicy
import com.openspotify.app.player.PlaybackModePolicy
import com.openspotify.app.player.PlaybackRequestGate
import com.openspotify.app.player.PlaybackResumePolicy
import com.openspotify.app.player.PlaybackSpeedPolicy
import com.openspotify.app.player.QueueReorderPolicy
import com.openspotify.app.player.TrackFade
import com.openspotify.app.ui.AppViewModel
import com.openspotify.app.ui.HomeFeedKind
import com.openspotify.app.ui.HomeFeedPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Reproducible end-to-end acceptance journeys chaining Openfy's search, download,
 * duplicate resolution, library sorting, home feed ranking, playback gating,
 * queue reordering, lyrics tap-to-seek, playback speed, crossfade, and resume policies.
 */
class UserJourneyAcceptanceTest {

    @Test
    fun journeySearchAgeFilterToDownloadKeepBothToLibrarySortAndHomeFeed() {
        val searchProvider = InnertubeSearchProvider()

        // 1. User searches songs; Innertube parser extracts duration, artwork, and upload age
        val oldSongJson = songJson(
            videoId = "yt_old_1",
            title = "HOME - Resonance",
            subtitle = "HOME • 45M views • 8 years ago • 3:32",
            thumb = "https://i.ytimg.com/vi/yt_old_1/hqdefault.jpg"
        )
        val recentSongJson = songJson(
            videoId = "yt_new_2",
            title = "Fresh Drop",
            subtitle = "New Artist • 10K views • 3 months ago • 2:45",
            thumb = "https://i.ytimg.com/vi/yt_new_2/hqdefault.jpg"
        )

        val searchResults = listOfNotNull(
            searchProvider.parseMusicItem(oldSongJson, SearchItemKind.SONG),
            searchProvider.parseMusicItem(recentSongJson, SearchItemKind.SONG)
        )
        assertEquals(2, searchResults.size)

        // Apply "Older than 5y" upload date filter
        val filtered = searchResults.filter {
            UploadAgeFilterPolicy.matchesMinUploadYears(it.publishedTime, minYears = 5, currentYear = 2026)
        }
        assertEquals(listOf("yt_old_1"), filtered.map { it.id })

        val chosenTrack = filtered.single().track!!.copy(album = "Odyssey", genre = "Synthwave")
        assertEquals(212L, chosenTrack.durationSeconds)

        // 2. Enqueue download and persist/restore queue across process restart via DownloadQueueCodec
        val queuedItem = DownloadQueueItem(
            id = "dl_1",
            trackId = chosenTrack.id,
            title = chosenTrack.displayTitle,
            artist = chosenTrack.displayArtist,
            state = DownloadState.DOWNLOADING,
            sourceUrl = chosenTrack.sourceUrl,
            bytesDownloaded = 1_500_000L,
            totalBytes = 3_000_000L,
            durationSeconds = chosenTrack.durationSeconds,
            thumbnailUrl = chosenTrack.thumbnailUrl,
            album = chosenTrack.album,
            genre = chosenTrack.genre
        )
        val summary = DownloadProgressSummary.from(listOf(queuedItem))
        assertEquals(0, summary.completed)
        assertEquals(0.5f, summary.progress, 0.001f)

        val restoredQueue = DownloadQueueCodec.decode(DownloadQueueCodec.encode(listOf(queuedItem)))
        assertEquals(1, restoredQueue.size)
        assertEquals("Odyssey", restoredQueue.single().album)
        assertEquals("Synthwave", restoredQueue.single().genre)
        assertEquals(212L, restoredQueue.single().durationSeconds)

        // 3. While item is active in queue, user requests downloading the same track again -> Keep Both
        val existingRecords = DuplicateDownloadPolicy.existingRecords(
            library = emptyList(),
            queue = restoredQueue
        )
        assertEquals(listOf("Resonance"), DuplicateDownloadPolicy.findDuplicateTitles(listOf(chosenTrack), existingRecords))

        val keepPlan = DuplicateDownloadPolicy.resolve(listOf(chosenTrack), existingRecords, DuplicateChoice.KEEP)
        val keptCopy = keepPlan.toDownload.single()
        assertNotEquals(chosenTrack.id, keptCopy.id)
        assertEquals("Resonance (2)", keptCopy.title)
        assertEquals(chosenTrack.sourceUrl, keptCopy.sourceUrl)

        // 4. Both tracks complete and land in Room library alongside an uncategorized track
        val libraryEntities = listOf(
            DownloadedTrackEntity(
                id = chosenTrack.id,
                title = chosenTrack.title,
                artist = chosenTrack.artist,
                durationSeconds = chosenTrack.durationSeconds,
                thumbnailUrl = chosenTrack.thumbnailUrl,
                localPath = "/music/resonance.mp3",
                album = chosenTrack.album ?: "Uncategorized",
                genre = chosenTrack.genre ?: "Uncategorized",
                playCount = 14,
                lastPlayedAt = 2_000L,
                addedAt = 1_000L
            ),
            DownloadedTrackEntity(
                id = keptCopy.id,
                title = keptCopy.title,
                artist = keptCopy.artist,
                durationSeconds = keptCopy.durationSeconds,
                thumbnailUrl = keptCopy.thumbnailUrl,
                localPath = "/music/resonance_2.mp3",
                album = keptCopy.album ?: "Uncategorized",
                genre = keptCopy.genre ?: "Uncategorized",
                playCount = 1,
                lastPlayedAt = 500L,
                addedAt = 2_000L
            ),
            DownloadedTrackEntity(
                id = "uncat_1",
                title = "Voice Memo",
                artist = "Unknown",
                durationSeconds = 90L,
                thumbnailUrl = null,
                localPath = "/music/memo.mp3",
                album = "Uncategorized",
                genre = "Uncategorized",
                playCount = 0,
                lastPlayedAt = 0L,
                addedAt = 3_000L
            )
        )

        assertEquals(
            listOf("uncat_1", keptCopy.id, chosenTrack.id),
            LibrarySortPolicy.sort(libraryEntities, LibrarySortOrder.RECENTLY_ADDED).map { it.id }
        )
        assertEquals(
            listOf(chosenTrack.id, keptCopy.id, "uncat_1"),
            LibrarySortPolicy.sort(libraryEntities, LibrarySortOrder.MOST_PLAYED).map { it.id }
        )

        // 5. Home feed excludes Uncategorized album groups, surfaces Top Played, and enables Playlist/Liked targets
        val albumGroups = listOf(
            AppViewModel.LibraryGroup("Uncategorized", null, listOf(libraryEntities[2])),
            AppViewModel.LibraryGroup("Odyssey", chosenTrack.thumbnailUrl, libraryEntities.take(2))
        )
        val homeAlbums = HomeFeedPolicy.filterNamedGroups(albumGroups)
        assertEquals(listOf("Odyssey"), homeAlbums.map { it.name })
        assertEquals(listOf(chosenTrack.id, keptCopy.id), HomeFeedPolicy.topPlayed(libraryEntities).map { it.id })
        assertTrue(HomeFeedPolicy.hasPlayableTarget(HomeFeedKind.PLAYLIST, emptyList(), playlistId = "fav_pl"))
        assertTrue(HomeFeedPolicy.hasPlayableTarget(HomeFeedKind.LIKED, emptyList()))
    }

    @Test
    fun journeyPlaybackGateQueueReorderLyricsSeekSpeedFadeAndResume() = runBlocking(Dispatchers.Default) {
        // 1. User taps Collection A, then immediately taps Collection B -> PlaybackRequestGate drops stale A
        val gate = PlaybackRequestGate()
        val reqA = gate.begin()
        val reqB = gate.begin()
        var activeCollection: String? = null
        assertFalse(gate.runIfLatest(reqA) { activeCollection = "CollectionA" })
        assertTrue(gate.runIfLatest(reqB) { activeCollection = "CollectionB" })
        assertEquals("CollectionB", activeCollection)

        // 2. Resolve mixed local + remote queue with bounded concurrency
        val queueTracks = listOf(
            Track(id = "t1", title = "Intro", artist = "Band", durationSeconds = 120L),
            Track(id = "t2", title = "Main Theme", artist = "Band", durationSeconds = 210L),
            Track(id = "t3", title = "Interlude", artist = "Band", durationSeconds = 95L),
            Track(id = "t1", title = "Intro", artist = "Band", durationSeconds = 120L) // duplicate in queue
        )
        val resolvedUris = PlaybackModePolicy.resolveUris(
            tracks = queueTracks,
            localUris = mapOf("t1" to "/local/t1.mp3"),
            offlineOnly = false,
            maxConcurrency = 3
        ) { track ->
            delay(15)
            "https://audio.test/${track.id}"
        }
        assertNotNull(resolvedUris)
        assertEquals("/local/t1.mp3", resolvedUris?.get("t1"))
        assertEquals("https://audio.test/t2", resolvedUris?.get("t2"))

        // 3. User plays index 0 ("t1"), moves index 1 ("t2") down to index 2, then removes duplicate at index 3
        var currentIndex = 0
        var reordered = QueueReorderPolicy.move(queueTracks, from = 1, to = 2)
        currentIndex = QueueReorderPolicy.moveIndex(currentIndex, from = 1, to = 2)
        assertEquals(listOf("t1", "t3", "t2", "t1"), reordered.map { it.id })
        assertEquals(0, currentIndex)

        reordered = reordered.toMutableList().apply { removeAt(3) }
        val remainingIds = reordered.map { it.id }
        // First copy of "t1" is still at index 0, so URI is retained; no upcoming copy remains so userQueued clears
        assertTrue(QueueReorderPolicy.retainUriOnRemove(remainingIds, removedId = "t1"))
        assertFalse(QueueReorderPolicy.retainUserQueuedOnRemove(remainingIds, currentIndex = currentIndex, removedId = "t1"))

        // Verify online sequential policy advances cleanly from t3 -> t2
        assertEquals("t2", OnlineCollectionPlaybackPolicy.nextSequentialTrack(reordered, "t3", repeatEnabled = false)?.id)

        // 4. Fetch synced lyrics and simulate tap-to-seek at line 2
        val lyricsRepo = LyricsRepository {
            JSONObject()
                .put("syncedLyrics", "[00:05.00]First line\n[00:18.25]Tap target line\n[00:42.00]Closing line")
                .toString()
        }
        val lyrics = lyricsRepo.fetch(reordered[2]).getOrThrow()
        assertTrue(lyrics.timed)
        val tappedSeekMs = lyrics.lines[1].timeMs
        assertEquals(18_250L, tappedSeekMs)
        assertEquals(1, LrcParser.activeLineIndex(lyrics.lines, tappedSeekMs))

        // 5. Adjust playback speed to 1.25x and verify fade-in remains unmuted after backward scrub
        val nextSpeed = PlaybackSpeedPolicy.nextPreset(PlaybackSpeedPolicy.DEFAULT_SPEED)
        assertEquals(1.25f, nextSpeed, 0.001f)
        assertEquals("1.25x", PlaybackSpeedPolicy.formatLabel(nextSpeed))

        // Backward scrub from 18_250ms to 4_000ms while fadeStartPositionMs was 18_250ms must not mute
        assertEquals(1f, TrackFade.fadeInGain(positionMs = 4_000L, fadeStartPositionMs = tappedSeekMs, fadeMs = 3_000L), 0.001f)

        // 6. Persist and restore playback resume position safely clamped to track duration
        assertEquals(
            18_250L,
            PlaybackResumePolicy.positionToRestore(
                savedTrackId = "t2",
                trackId = "t2",
                savedPositionMs = tappedSeekMs,
                durationMs = 210_000L
            )
        )
        assertEquals(
            0L,
            PlaybackResumePolicy.positionToRestore(
                savedTrackId = "t2",
                trackId = "t3",
                savedPositionMs = tappedSeekMs,
                durationMs = 95_000L
            )
        )
    }

    private fun songJson(videoId: String, title: String, subtitle: String, thumb: String): JSONObject =
        JSONObject()
            .put("playlistItemData", JSONObject().put("videoId", videoId))
            .put(
                "thumbnail",
                JSONObject().put(
                    "musicThumbnailRenderer",
                    JSONObject().put(
                        "thumbnail",
                        JSONObject().put("thumbnails", JSONArray().put(JSONObject().put("url", thumb)))
                    )
                )
            )
            .put(
                "flexColumns",
                JSONArray()
                    .put(flexColumn(title))
                    .put(flexColumn(subtitle))
            )

    private fun flexColumn(text: String): JSONObject = JSONObject().put(
        "musicResponsiveListItemFlexColumnRenderer",
        JSONObject().put("text", JSONObject().put("simpleText", text))
    )
}
