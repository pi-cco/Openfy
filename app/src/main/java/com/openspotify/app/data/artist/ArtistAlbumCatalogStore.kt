package com.openspotify.app.data.artist

import android.content.SharedPreferences
import com.openspotify.app.data.model.CollectionKind
import com.openspotify.app.data.model.SearchCollection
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
            val id = item.optString("id").takeIf { it.isNotBlank() && it != "null" } ?: continue
            val title = item.optString("title").takeIf { it.isNotBlank() && it != "null" } ?: continue
            albums += SearchCollection(
                id = id,
                title = title,
                subtitle = item.optString("subtitle").takeUnless { it == "null" }.orEmpty(),
                kind = CollectionKind.ALBUM,
                thumbnailUrl = item.optString("thumbnailUrl").takeUnless { it.isBlank() || it == "null" },
                sourceUrl = item.optString("sourceUrl").takeUnless { it.isBlank() || it == "null" }
            )
        }
        return ArtistAlbumCatalogSnapshot(root.optLong("updatedAtMillis"), albums)
    }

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

        preferences.edit().putString(
            preferenceKey(artistName),
            JSONObject()
                .put("updatedAtMillis", snapshot.updatedAtMillis)
                .put("albums", albums)
                .toString()
        ).apply()
    }

    fun shouldRefresh(
        snapshot: ArtistAlbumCatalogSnapshot?,
        nowMillis: Long,
        force: Boolean = false
    ): Boolean = ArtistAlbumCatalogPolicy.shouldRefresh(snapshot?.updatedAtMillis, nowMillis, force)

    private fun preferenceKey(artistName: String): String {
        val normalized = artistName.trim().lowercase(Locale.ROOT).toByteArray(Charsets.UTF_8)
        val digest = MessageDigest.getInstance("SHA-256").digest(normalized)
            .joinToString("") { byte -> "%02x".format(byte) }
        return "artist_album_catalog_v3_$digest"
    }
}
