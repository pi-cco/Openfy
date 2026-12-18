package com.openspotify.app.data.search

import android.content.SharedPreferences
import com.openspotify.app.data.model.Track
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
                val id = item.optString("id").takeIf { it.isNotBlank() && it != "null" } ?: continue
                val title = item.optString("title").takeIf { it.isNotBlank() && it != "null" } ?: continue
                add(
                    Track(
                        id = id,
                        title = title,
                        artist = item.optString("artist").takeUnless { it == "null" }.orEmpty(),
                        durationSeconds = item.optLong("durationSeconds"),
                        thumbnailUrl = item.optString("thumbnailUrl").takeUnless { it.isBlank() || it == "null" },
                        sourceUrl = item.optString("sourceUrl").takeUnless { it.isBlank() || it == "null" },
                        album = item.optString("album").takeUnless { it.isBlank() || it == "null" },
                        genre = item.optString("genre").takeUnless { it.isBlank() || it == "null" }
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

    fun save(collectionId: String, snapshot: CollectionTrackSnapshot) {
        require(collectionId.isNotBlank()) { "Collection id must not be blank" }
        preferences.edit().putString(preferenceKey(collectionId), CollectionTrackMetadataCodec.encode(snapshot)).apply()
    }

    fun shouldRefresh(
        snapshot: CollectionTrackSnapshot?,
        nowMillis: Long,
        force: Boolean = false
    ): Boolean = force ||
        snapshot == null ||
        nowMillis - snapshot.updatedAtMillis >= REFRESH_INTERVAL_MILLIS

    private fun preferenceKey(collectionId: String): String {
        val normalized = collectionId.trim().lowercase(Locale.ROOT).toByteArray(Charsets.UTF_8)
        val digest = MessageDigest.getInstance("SHA-256").digest(normalized)
            .joinToString("") { byte -> "%02x".format(byte) }
        return "online_collection_tracks_v1_$digest"
    }

    private companion object {
        const val REFRESH_INTERVAL_MILLIS = 7L * 24 * 60 * 60 * 1000
    }
}
