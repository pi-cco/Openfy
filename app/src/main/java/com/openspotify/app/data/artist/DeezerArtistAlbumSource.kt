package com.openspotify.app.data.artist

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.TimeUnit

internal class DeezerArtistAlbumSource(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .callTimeout(20, TimeUnit.SECONDS)
        .build()
) {
    suspend fun albums(artistName: String, limit: Int): List<DeezerArtistAlbum> = withContext(Dispatchers.IO) {
        require(limit > 0) { "Album limit must be positive" }
        val query = URLEncoder.encode(artistName, StandardCharsets.UTF_8.name())
        val artistId = getJson("$API_BASE/search/artist?q=$query&limit=25")
            .let { DeezerArtistAlbumParser.exactArtistId(it, artistName) }
            ?: return@withContext emptyList()

        val albums = mutableListOf<DeezerArtistAlbum>()
        var index = 0
        var hasNextPage = true
        while (albums.size < limit && hasNextPage) {
            val page = getJson("$API_BASE/artist/$artistId/albums?limit=$PAGE_SIZE&index=$index")
            val data = page.optJSONArray("data")
            val pageItems = DeezerArtistAlbumParser.albums(page)
            albums += pageItems
            val pageSize = data?.length() ?: 0
            hasNextPage = page.optString("next").isNotBlank() && pageSize > 0
            index += pageSize
        }
        albums.distinctBy { it.title.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT) }.take(limit)
    }

    suspend fun tracks(albumId: Long, limit: Int): List<DeezerTrack> = withContext(Dispatchers.IO) {
        require(albumId > 0) { "Album id must be positive" }
        require(limit > 0) { "Track limit must be positive" }
        val tracks = mutableListOf<DeezerTrack>()
        var index = 0
        var hasNextPage = true
        while (tracks.size < limit && hasNextPage) {
            val page = getJson("$API_BASE/album/$albumId/tracks?limit=$PAGE_SIZE&index=$index")
            val data = page.optJSONArray("data")
            tracks += DeezerArtistAlbumParser.tracks(page)
            val pageSize = data?.length() ?: 0
            hasNextPage = page.optString("next").isNotBlank() && pageSize > 0
            index += pageSize
        }
        tracks.take(limit)
    }

    suspend fun genres(limit: Int = 16): List<String> = withContext(Dispatchers.IO) {
        val data = getJson("$API_BASE/genre").optJSONArray("data") ?: return@withContext emptyList()
        buildList {
            for (i in 0 until data.length()) {
                val item = data.optJSONObject(i) ?: continue
                if (item.optLong("id", 0L) == 0L) continue
                val name = item.optString("name").trim()
                if (name.isNotBlank()) add(name)
            }
        }.distinctBy { it.lowercase(Locale.ROOT) }.take(limit)
    }

    private fun getJson(url: String): JSONObject {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Openfy/1.0 (Android)")
            .get()
            .build()
        return client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("Deezer request failed with HTTP ${response.code}")
            }
            JSONObject(body)
        }
    }

    private companion object {
        const val API_BASE = "https://api.deezer.com"
        const val PAGE_SIZE = 100
    }
}
