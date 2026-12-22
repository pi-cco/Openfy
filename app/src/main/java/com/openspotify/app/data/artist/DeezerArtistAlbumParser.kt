package com.openspotify.app.data.artist

import com.openspotify.app.util.optNullableString
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

internal data class DeezerArtistAlbum(
    val id: Long,
    val title: String,
    val thumbnailUrl: String?,
    val releaseDate: String
)

internal data class DeezerTrack(
    val title: String,
    val artistName: String,
    val durationSeconds: Int
)

internal object DeezerArtistAlbumParser {
    fun exactArtistId(root: JSONObject, artistName: String): Long? {
        val expected = normalize(artistName)
        if (expected.isBlank()) return null
        val artists = root.optJSONArray("data") ?: JSONArray()
        for (index in 0 until artists.length()) {
            val artist = artists.optJSONObject(index) ?: continue
            if (normalize(artist.optNullableString("name").orEmpty()) == expected) {
                return artist.optLong("id").takeIf { it > 0 }
            }
        }
        return null
    }

    fun albums(root: JSONObject): List<DeezerArtistAlbum> {
        val entries = root.optJSONArray("data") ?: return emptyList()
        return buildList {
            for (index in 0 until entries.length()) {
                val album = entries.optJSONObject(index) ?: continue
                if (!album.optNullableString("record_type").equals("album", ignoreCase = true)) continue
                val id = album.optLong("id").takeIf { it > 0 } ?: continue
                val title = album.optNullableString("title") ?: continue
                add(
                    DeezerArtistAlbum(
                        id = id,
                        title = title,
                        thumbnailUrl = album.optNullableString("cover_xl")
                            ?: album.optNullableString("cover_big"),
                        releaseDate = album.optNullableString("release_date").orEmpty()
                    )
                )
            }
        }.distinctBy { normalize(it.title) }
    }

    fun tracks(root: JSONObject): List<DeezerTrack> {
        val entries = root.optJSONArray("data") ?: return emptyList()
        return buildList {
            for (index in 0 until entries.length()) {
                val track = entries.optJSONObject(index) ?: continue
                val title = track.optNullableString("title") ?: continue
                add(
                    DeezerTrack(
                        title = title,
                        artistName = track.optJSONObject("artist")?.optNullableString("name").orEmpty(),
                        durationSeconds = track.optInt("duration")
                    )
                )
            }
        }
    }

    private fun normalize(value: String): String =
        value.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)
}
