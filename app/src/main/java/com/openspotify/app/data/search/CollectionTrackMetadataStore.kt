package com.openspotify.app.data.search

import android.content.SharedPreferences
import com.openspotify.app.data.model.Track
import com.openspotify.app.util.optNullableString
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Locale

data class CollectionTrackSnapshot(
    val updatedAtMillis: Long,
    val tracks: List<Track>
)

internal object CollectionTrackMetadataCodec {
    fun encode(snapshot: CollectionTrackSnapshot): String {
        val tracks = JSONArray()
        snapshot.tracks.forEach { track ->
            tracks.put(
                JSONObject()
                    .put("id", track.id)
                    .put("title", track.title)
                    .put("artist", track.artist)
                    .put("durationSeconds", track.durationSeconds)
                    .put("thumbnailUrl", track.thumbnailUrl)
                    .put("sourceUrl", track.sourceUrl)
                    .put("album", track.album)
                    .put("genre", track.genre)
            )
        }
        return JSONObject()
            .put("updatedAtMillis", snapshot.updatedAtMillis)
            .put("tracks", tracks)
            .toString()
    }

    fun decode(encoded: String): CollectionTrackSnapshot? {
        val root = runCatching { JSONObject(encoded) }.getOrNull() ?: return null
        val array = root.optJSONArray("tracks") ?: return null
        val tracks = buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val id = item.optNullableString("id") ?: continue
                val title = item.optNullableString("title") ?: continue
                add(
                    Track(
                        id = id,
                        title = title,
                        artist = item.optNullableString("artist").orEmpty(),
                        durationSeconds = item.optLong("durationSeconds"),
                        thumbnailUrl = item.optNullableString("thumbnailUrl"),
                        sourceUrl = item.optNullableString("sourceUrl"),
                        album = item.optNullableString("album"),
                        genre = item.optNullableString("genre")
                    )
                )
            }
        }
        if (tracks.isEmpty()) return null
        return CollectionTrackSnapshot(root.optLong("updatedAtMillis"), tracks)
    }
}

class CollectionTrackMetadataStore(private val preferences: SharedPreferences) {
    fun load(collectionId: String): CollectionTrackSnapshot? {
        if (collectionId.isBlank()) return null
        val encoded = preferences.getString(preferenceKey(collectionId), null) ?: return null
        return CollectionTrackMetadataCodec.decode(encoded)
    }

    @Synchronized
    fun save(collectionId: String, snapshot: CollectionTrackSnapshot) {
        require(collectionId.isNotBlank()) { "Collection id must not be blank" }
        val key = preferenceKey(collectionId)
        val index = loadIndex()
        index[key] = snapshot.updatedAtMillis

        val referenceNow = maxOf(snapshot.updatedAtMillis, index.values.maxOrNull() ?: snapshot.updatedAtMillis)
        val keysToRemove = mutableListOf<String>()

        val iterator = index.entries.iterator()
        while (iterator.hasNext()) {
            val (entryKey, updatedAt) = iterator.next()
            if (entryKey != key && referenceNow - updatedAt >= REFRESH_INTERVAL_MILLIS) {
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
        editor.putString(key, CollectionTrackMetadataCodec.encode(snapshot))
        keysToRemove.forEach { editor.remove(it) }
        editor.putString(INDEX_KEY, indexJson.toString())
        editor.apply()
    }

    fun shouldRefresh(
        snapshot: CollectionTrackSnapshot?,
        nowMillis: Long,
        force: Boolean = false
    ): Boolean = force ||
        snapshot == null ||
        nowMillis - snapshot.updatedAtMillis >= REFRESH_INTERVAL_MILLIS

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

    private fun preferenceKey(collectionId: String): String {
        val normalized = collectionId.trim().lowercase(Locale.ROOT).toByteArray(Charsets.UTF_8)
        val digest = MessageDigest.getInstance("SHA-256").digest(normalized)
            .joinToString("") { byte -> "%02x".format(Locale.ROOT, byte) }
        return "$KEY_PREFIX$digest"
    }

    internal companion object {
        const val REFRESH_INTERVAL_MILLIS = 7L * 24 * 60 * 60 * 1000
        const val MAX_ENTRIES = 50
        private const val KEY_PREFIX = "online_collection_tracks_v1_"
        private const val INDEX_KEY = "online_collection_tracks_index_v1"
    }
}
