package com.openspotify.app.data.artist

import android.content.SharedPreferences
import com.openspotify.app.data.model.CollectionKind
import com.openspotify.app.data.model.SearchCollection
import com.openspotify.app.data.model.Track
import com.openspotify.app.data.search.CollectionTrackMetadataStore
import com.openspotify.app.data.search.CollectionTrackSnapshot
import com.openspotify.app.data.search.InnertubeSearchProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistAlbumOrderAndStoreTest {
    @Test
    fun mergeArtistAlbumsPrefersYoutubeCollectionsAndBorrowsDeezerArtwork() {
        val youtubeAlbum = SearchCollection(
            id = "OLAK5uy_youtube1",
            title = "Discovery",
            subtitle = "Daft Punk",
            kind = CollectionKind.ALBUM,
            thumbnailUrl = null,
            sourceUrl = "https://www.youtube.com/playlist?list=OLAK5uy_youtube1"
        )
        val searchAlbum = SearchCollection(
            id = "OLAK5uy_search2",
            title = "Homework",
            subtitle = "Album • Daft Punk • 1997",
            kind = CollectionKind.ALBUM,
            thumbnailUrl = "https://yt.example/homework.jpg",
            sourceUrl = "https://www.youtube.com/playlist?list=OLAK5uy_search2"
        )
        val deezerDuplicate = SearchCollection(
            id = "deezer:100",
            title = " discovery ",
            subtitle = "Daft Punk",
            kind = CollectionKind.ALBUM,
            thumbnailUrl = "https://deezer.example/discovery_xl.jpg",
            sourceUrl = "https://api.deezer.com/album/100"
        )
        val deezerOnly = SearchCollection(
            id = "deezer:101",
            title = "Human After All",
            subtitle = "Daft Punk",
            kind = CollectionKind.ALBUM,
            thumbnailUrl = "https://deezer.example/haa_xl.jpg",
            sourceUrl = "https://api.deezer.com/album/101"
        )

        val merged = InnertubeSearchProvider.mergeArtistAlbums(
            artistName = "Daft Punk",
            channelAlbums = listOf(youtubeAlbum),
            matchingSearchAlbums = listOf(searchAlbum),
            deezerAlbums = listOf(deezerDuplicate, deezerOnly),
            limit = 10
        )

        assertEquals(listOf("OLAK5uy_youtube1", "OLAK5uy_search2", "deezer:101"), merged.map { it.id })
        assertEquals("https://deezer.example/discovery_xl.jpg", merged[0].thumbnailUrl)
        assertEquals("https://www.youtube.com/playlist?list=OLAK5uy_youtube1", merged[0].sourceUrl)
    }

    @Test
    fun artistAlbumCatalogStoreBoundsEntryCountAndEvictsExpiredEntries() {
        val prefs = FakeSharedPreferences()
        val store = ArtistAlbumCatalogStore(prefs)
        val baseTime = 1_000_000L

        for (i in 1..60) {
            store.save(
                "Artist $i",
                ArtistAlbumCatalogSnapshot(
                    updatedAtMillis = baseTime + i * 1_000L,
                    albums = listOf(album("alb_$i", "Album $i"))
                )
            )
        }

        // Oldest 10 artists evicted, newest 50 retained
        for (i in 1..10) {
            assertNull("Expected Artist $i to be evicted", store.load("Artist $i"))
        }
        for (i in 11..60) {
            assertNotNull("Expected Artist $i to remain cached", store.load("Artist $i"))
        }

        // Saving a snapshot > 7 days newer evicts all expired older entries
        val eightDaysLater = baseTime + 60_000L + ArtistAlbumCatalogPolicy.REFRESH_INTERVAL_MILLIS + 1L
        store.save(
            "Fresh Artist",
            ArtistAlbumCatalogSnapshot(
                updatedAtMillis = eightDaysLater,
                albums = listOf(album("fresh_1", "Fresh Album"))
            )
        )
        assertNotNull(store.load("Fresh Artist"))
        assertNull(store.load("Artist 60"))
        assertTrue(prefs.all.size <= 2) // fresh entry + index
    }

    @Test
    fun collectionTrackMetadataStoreBoundsEntryCountAndEvictsExpiredEntries() {
        val prefs = FakeSharedPreferences()
        val store = CollectionTrackMetadataStore(prefs)
        val baseTime = 2_000_000L

        for (i in 1..60) {
            store.save(
                "col_$i",
                CollectionTrackSnapshot(
                    updatedAtMillis = baseTime + i * 1_000L,
                    tracks = listOf(Track(id = "t_$i", title = "Song $i", artist = "Artist"))
                )
            )
        }

        for (i in 1..10) {
            assertNull("Expected col_$i to be evicted", store.load("col_$i"))
        }
        for (i in 11..60) {
            assertNotNull("Expected col_$i to remain cached", store.load("col_$i"))
        }

        val eightDaysLater = baseTime + 60_000L + CollectionTrackMetadataStore.REFRESH_INTERVAL_MILLIS + 1L
        store.save(
            "fresh_col",
            CollectionTrackSnapshot(
                updatedAtMillis = eightDaysLater,
                tracks = listOf(Track(id = "t_fresh", title = "Fresh", artist = "Artist"))
            )
        )
        assertNotNull(store.load("fresh_col"))
        assertNull(store.load("col_60"))
        assertTrue(prefs.all.size <= 2)
    }

    private fun album(id: String, title: String) = SearchCollection(
        id = id,
        title = title,
        subtitle = "Artist",
        kind = CollectionKind.ALBUM
    )

    private class FakeSharedPreferences : SharedPreferences {
        private val map = LinkedHashMap<String, Any?>()

        override fun getAll(): MutableMap<String, *> = LinkedHashMap(map)
        override fun getString(key: String?, defValue: String?): String? = (map[key] as? String) ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (map[key] as? Set<String>)?.toMutableSet() ?: defValues

        override fun getInt(key: String?, defValue: Int): Int = (map[key] as? Int) ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = (map[key] as? Long) ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = (map[key] as? Float) ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = (map[key] as? Boolean) ?: defValue
        override fun contains(key: String?): Boolean = map.containsKey(key)
        override fun edit(): SharedPreferences.Editor = FakeEditor()
        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit

        private inner class FakeEditor : SharedPreferences.Editor {
            private val pending = LinkedHashMap<String, Any?>()
            private val removals = LinkedHashSet<String>()
            private var clearAll = false

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
                if (key != null) {
                    removals.remove(key)
                    pending[key] = value
                }
            }

            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = apply {
                if (key != null) {
                    removals.remove(key)
                    pending[key] = values?.toSet()
                }
            }

            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
                if (key != null) {
                    removals.remove(key)
                    pending[key] = value
                }
            }

            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
                if (key != null) {
                    removals.remove(key)
                    pending[key] = value
                }
            }

            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
                if (key != null) {
                    removals.remove(key)
                    pending[key] = value
                }
            }

            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply {
                if (key != null) {
                    removals.remove(key)
                    pending[key] = value
                }
            }

            override fun remove(key: String?): SharedPreferences.Editor = apply {
                if (key != null) {
                    pending.remove(key)
                    removals.add(key)
                }
            }

            override fun clear(): SharedPreferences.Editor = apply {
                clearAll = true
                pending.clear()
                removals.clear()
            }

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                if (clearAll) map.clear()
                removals.forEach { map.remove(it) }
                pending.forEach { (k, v) ->
                    if (v == null) map.remove(k) else map[k] = v
                }
            }
        }
    }
}
