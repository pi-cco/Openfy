package com.openfy.app.data.lyrics

import com.openfy.app.data.model.LyricLine
import com.openfy.app.data.model.Track
import com.openfy.app.data.testing.InMemorySharedPreferences
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsCacheStoreTest {
    private class FakeLyricsStore : LyricsStore {
        val saved = linkedMapOf<String, LyricsCacheSnapshot>()
        override fun load(key: String): LyricsCacheSnapshot? = saved[key]
        override fun save(key: String, snapshot: LyricsCacheSnapshot) { saved[key] = snapshot }
        override fun shouldRefresh(snapshot: LyricsCacheSnapshot?, nowMillis: Long, force: Boolean): Boolean {
            if (force || snapshot == null) return true
            val age = nowMillis - snapshot.updatedAtMillis
            if (age >= LyricsCacheStore.MAX_AGE_MILLIS) return true
            return snapshot.missing && age >= LyricsCacheStore.MISSING_REFRESH_INTERVAL_MILLIS
        }
    }

    @Test
    fun codecRoundTripsTimedLyrics() {
        val encoded = LyricsCacheCodec.encode(
            LyricsCacheSnapshot(
                updatedAtMillis = 123L,
                data = LyricsData(listOf(LyricLine(1000L, "Hi"), LyricLine(2000L, "There")), timed = true),
                missing = false
            )
        )
        val decoded = LyricsCacheCodec.decode(encoded)
        requireNotNull(decoded)
        assertEquals(123L, decoded.updatedAtMillis)
        assertTrue(decoded.data.timed)
        assertEquals(listOf("Hi", "There"), decoded.data.lines.map { it.text })
        assertEquals(listOf(1000L, 2000L), decoded.data.lines.map { it.timeMs })
    }

    @Test
    fun codecRoundTripsMissingMarker() {
        val decoded = LyricsCacheCodec.decode(
            JSONObject()
                .put("updatedAtMillis", 10L)
                .put("timed", false)
                .put("missing", true)
                .put("lines", org.json.JSONArray())
                .toString()
        )
        requireNotNull(decoded)
        assertTrue(decoded.missing)
        assertTrue(decoded.data.lines.isEmpty())
    }

    @Test
    fun repositoryKeepsPersistedLyricsSeparateForEachSong() = runBlocking {
        val preferences = InMemorySharedPreferences()
        val firstTrack = Track(id = "first", title = "First Song", artist = "Artist", durationSeconds = 120)
        val secondTrack = Track(id = "second", title = "Second Song", artist = "Artist", durationSeconds = 120)
        val online = LyricsRepository(cacheStore = LyricsCacheStore(preferences)) { request ->
            val title = request.url.queryParameter("track_name")
            JSONObject().put("plainLyrics", "Lyrics for $title").toString()
        }

        assertEquals("Lyrics for First Song", online.fetch(firstTrack).getOrThrow().lines.single().text)
        assertEquals("Lyrics for Second Song", online.fetch(secondTrack).getOrThrow().lines.single().text)

        val offline = LyricsRepository(cacheStore = LyricsCacheStore(preferences)) {
            error("network should not be used")
        }
        assertEquals(
            "Lyrics for First Song",
            offline.fetch(firstTrack, allowNetwork = false).getOrThrow().lines.single().text
        )
        assertEquals(
            "Lyrics for Second Song",
            offline.fetch(secondTrack, allowNetwork = false).getOrThrow().lines.single().text
        )
    }

    @Test
    fun storeDiscardsLegacySharedEntry() {
        val preferences = InMemorySharedPreferences()
        val legacy = LyricsCacheSnapshot(100L, LyricsData(listOf(LyricLine(0L, "Unknown song")), false), false)
        preferences.edit().putString("", LyricsCacheCodec.encode(legacy)).apply()
        val store = LyricsCacheStore(preferences)
        val key = "first song|artist|120"
        val snapshot = LyricsCacheSnapshot(200L, LyricsData(listOf(LyricLine(0L, "First song")), false), false)

        assertNull(store.load(key))
        store.save(key, snapshot)

        assertEquals(snapshot, store.load(key))
        assertNull(preferences.getString("", null))
    }

    @Test
    fun repositoryUsesPersistedLyricsWithoutNetwork() = runBlocking {
        val store = FakeLyricsStore()
        val key = "sunset|the midnight|275"
        store.save(
            key,
            LyricsCacheSnapshot(
                updatedAtMillis = 1_000L,
                data = LyricsData(listOf(LyricLine(0L, "Saved line")), timed = false),
                missing = false
            )
        )
        var calls = 0
        val repo = LyricsRepository(
            requestExecutor = { calls++; null },
            cacheStore = store,
            nowMillis = { 2_000L }
        )

        val result = repo.fetch(Track(id = "t1", title = "Sunset", artist = "The Midnight", durationSeconds = 275)).getOrThrow()

        assertEquals(listOf("Saved line"), result.lines.map { it.text })
        assertEquals(0, calls)
    }

    @Test
    fun repositoryStoresFetchedLyricsForLaterOfflineUse() = runBlocking {
        val store = FakeLyricsStore()
        var calls = 0
        val repo = LyricsRepository(
            requestExecutor = { request ->
                calls++
                if (request.url.encodedPath == "/api/get") {
                    JSONObject().put("syncedLyrics", "[00:01.00]Hello").put("plainLyrics", JSONObject.NULL).toString()
                } else null
            },
            cacheStore = store,
            nowMillis = { 5_000L }
        )
        val track = Track(id = "t2", title = "Hello", artist = "Artist", durationSeconds = 120)

        val first = repo.fetch(track).getOrThrow()
        val second = LyricsRepository(requestExecutor = { error("network should not be used") }, cacheStore = store, nowMillis = { 6_000L })
            .fetch(track).getOrThrow()

        assertEquals(listOf("Hello"), first.lines.map { it.text })
        assertEquals(first, second)
        assertEquals(1, calls)
        assertTrue(store.saved.isNotEmpty())
    }

    @Test
    fun repositoryReturnsStoredLyricsWhenOffline() = runBlocking {
        val store = FakeLyricsStore()
        store.save(
            "offline|artist|10",
            LyricsCacheSnapshot(100L, LyricsData(listOf(LyricLine(0L, "Cached")), timed = false), missing = false)
        )
        val repo = LyricsRepository(requestExecutor = { error("should not fetch") }, cacheStore = store, nowMillis = { 200L })

        val result = repo.fetch(Track(id = "t3", title = "Offline", artist = "Artist", durationSeconds = 10), allowNetwork = false).getOrThrow()

        assertEquals(listOf("Cached"), result.lines.map { it.text })
    }

    @Test
    fun repositoryFailsOfflineWhenNothingStored() = runBlocking {
        val repo = LyricsRepository(requestExecutor = { error("should not fetch") }, cacheStore = FakeLyricsStore(), nowMillis = { 0L })
        val error = repo.fetch(Track(id = "t4", title = "None", artist = "Artist", durationSeconds = 10), allowNetwork = false).exceptionOrNull()
        assertTrue(error is IllegalStateException)
        assertEquals("Lyrics not saved for offline yet", error?.message)
    }

    @Test
    fun missingResultIsPersisted() = runBlocking {
        val store = FakeLyricsStore()
        var calls = 0
        val repo = LyricsRepository(requestExecutor = { calls++; null }, cacheStore = store, nowMillis = { 1L })
        val track = Track(id = "t5", title = "Missing", artist = "Artist", durationSeconds = 10)

        val result = repo.fetch(track).getOrThrow()
        assertTrue(result.lines.isEmpty())
        assertEquals(2, calls) // get + search

        val cached = LyricsRepository(requestExecutor = { error("should not fetch") }, cacheStore = store, nowMillis = { 2L }).fetch(track).getOrThrow()
        assertTrue(cached.lines.isEmpty())
    }
}

