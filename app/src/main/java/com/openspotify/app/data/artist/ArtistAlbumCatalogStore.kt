package com.openspotify.app.data.artist

import android.content.SharedPreferences
import com.openspotify.app.data.model.CollectionKind
import com.openspotify.app.data.model.SearchCollection
import com.openspotify.app.util.optNullableString
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Locale

class ArtistAlbumCatalogStore(private val preferences: SharedPreferences) {
    fun load(artistName: String): ArtistAlbumCatalogSnapshot? {
        val raw = preferences.getString(preferenceKey(artistName), null) ?: return null
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val albums = mutableListOf<SearchCollection>()
        val array = root.optJSONArray("albums") ?: JSONArray()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val id = item.optNullableString("id") ?: continue
            val title = item.optNullableString("title") ?: continue
            albums += SearchCollection(
                id = id,
                title = title,
                subtitle = item.optNullableString("subtitle").orEmpty(),
                kind = CollectionKind.ALBUM,
                thumbnailUrl = item.optNullableString("thumbnailUrl"),
                sourceUrl = item.optNullableString("sourceUrl")
            )
        }
        return ArtistAlbumCatalogSnapshot(root.optLong("updatedAtMillis"), albums)
    }

    @Synchronized
    fun save(artistName: String, snapshot: ArtistAlbumCatalogSnapshot) {
        val albums = JSONArray()
        snapshot.albums.filter { it.kind == CollectionKind.ALBUM }.forEach { album ->
            albums.put(
                JSONObject()
                    .put("id", album.id)
                    .put("title", album.title)
                    .put("subtitle", album.subtitle)
                    .put("thumbnailUrl", album.thumbnailUrl)
                    .put("sourceUrl", album.sourceUrl)
            )
        }

        val key = preferenceKey(artistName)
        val index = loadIndex()
        index[key] = snapshot.updatedAtMillis

        val referenceNow = maxOf(snapshot.updatedAtMillis, index.values.maxOrNull() ?: snapshot.updatedAtMillis)
        val keysToRemove = mutableListOf<String>()

        val iterator = index.entries.iterator()
        while (iterator.hasNext()) {
            val (entryKey, updatedAt) = iterator.next()
            if (entryKey != key && referenceNow - updatedAt >= ArtistAlbumCatalogPolicy.REFRESH_INTERVAL_MILLIS) {
                keysToRemove += entryKey
                iterator.remove()
            }
        }

        if (index.size > MAX_ENTRIES) {
            val overflow = index.entries
                .filter { it.key != key }
                .sortedBy { it.value }
                .take(index.size - MAX_ENTRIES)
            for ((entryKey, _) in overflow) {
                keysToRemove += entryKey
                index.remove(entryKey)
            }
        }

        val indexJson = JSONObject()
        index.forEach { (entryKey, updatedAt) -> indexJson.put(entryKey, updatedAt) }

        val editor = preferences.edit()
        editor.putString(
            key,
            JSONObject()
                .put("updatedAtMillis", snapshot.updatedAtMillis)
                .put("albums", albums)
                .toString()
        )
        keysToRemove.forEach { editor.remove(it) }
        editor.putString(INDEX_KEY, indexJson.toString())
        editor.apply()
    }

    fun shouldRefresh(
        snapshot: ArtistAlbumCatalogSnapshot?,
        nowMillis: Long,
        force: Boolean = false
    ): Boolean = ArtistAlbumCatalogPolicy.shouldRefresh(snapshot?.updatedAtMillis, nowMillis, force)

    private fun loadIndex(): MutableMap<String, Long> {
        val result = LinkedHashMap<String, Long>()
        val rawIndex = preferences.getString(INDEX_KEY, null)
        if (!rawIndex.isNullOrBlank()) {
            runCatching { JSONObject(rawIndex) }.getOrNull()?.let { obj ->
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val entryKey = keys.next()
                    if (entryKey.startsWith(KEY_PREFIX)) {
                        result[entryKey] = obj.optLong(entryKey, 0L)
                    }
                }
            }
        }
        val allEntries = runCatching { preferences.all }.getOrDefault(emptyMap())
        for ((entryKey, value) in allEntries) {
            if (!entryKey.startsWith(KEY_PREFIX) || entryKey in result) continue
            val updatedAt = (value as? String)
                ?.let { runCatching { JSONObject(it).optLong("updatedAtMillis", 0L) }.getOrNull() }
                ?: 0L
            result[entryKey] = updatedAt
        }
        return result
    }

    private fun preferenceKey(artistName: String): String {
        val normalized = artistName.trim().lowercase(Locale.ROOT).toByteArray(Charsets.UTF_8)
        val digest = MessageDigest.getInstance("SHA-256").digest(normalized)
            .joinToString("") { byte -> "%02x".format(Locale.ROOT, byte) }
        return "$KEY_PREFIX$digest"
    }

    internal companion object {
        const val MAX_ENTRIES = 50
        private const val KEY_PREFIX = "artist_album_catalog_v3_"
        private const val INDEX_KEY = "artist_album_catalog_index_v3"
    }
}
