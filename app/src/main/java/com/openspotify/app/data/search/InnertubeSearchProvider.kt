package com.openspotify.app.data.search

import android.util.Log
import com.openspotify.app.data.artist.ArtistAlbumCatalogPolicy
import com.openspotify.app.data.artist.DeezerArtistAlbumSource
import com.openspotify.app.data.model.CollectionKind
import com.openspotify.app.data.model.SearchCollection
import com.openspotify.app.data.model.SearchItem
import com.openspotify.app.data.model.SearchItemKind
import com.openspotify.app.data.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.util.concurrent.TimeUnit

/**
 * YouTube's undocumented InnerTube search API. Each category is requested with
 * YouTube's own filter params, so a song, album, artist and playlist are
 * distinguished by the source rather than guessed from the title text.
 */
class InnertubeSearchProvider : SearchProvider {
    private val client = OkHttpClient.Builder().callTimeout(35, TimeUnit.SECONDS).build()
    private val fallback = YouTubeSearchProvider()
    private val discographySource = DeezerArtistAlbumSource()

    override suspend fun searchItems(query: String, limit: Int): List<SearchItem> = withContext(Dispatchers.IO) {
        suspend fun raw(label: String, block: suspend () -> List<JSONObject>): List<JSONObject> = try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("InnertubeSearch", "$label failed: ${e.message}")
            emptyList()
        }

        val (songs, albums, artists, playlists) = coroutineScope {
            val songsJob = async {
                raw("songs") { musicItems(query, SONG_FILTER, limit) }
                    .mapNotNull { parseMusicItem(it, SearchItemKind.SONG) }
            }
            val albumsJob = async {
                raw("albums") { musicItems(query, ALBUM_FILTER, limit) }
                    .mapNotNull { parseMusicItem(it, SearchItemKind.ALBUM) }
            }
            val artistsJob = async {
                raw("artists") { webItems(query, ARTIST_FILTER) }
                    .mapNotNull { parseArtist(it) }
            }
            val playlistsJob = async {
                raw("playlists") { webItems(query, PLAYLIST_FILTER) }
                    .mapNotNull { parsePlaylist(it) }
            }
            listOf(songsJob.await(), albumsJob.await(), artistsJob.await(), playlistsJob.await())
        }
        Log.d("InnertubeSearch", "counts songs=${songs.size} albums=${albums.size} artists=${artists.size} playlists=${playlists.size}")

        val all = songs + albums + artists + playlists
        if (all.isNotEmpty()) {
            all.distinctBy { it.key }.take(limit * 4)
        } else {
            try {
                fallback.searchItems(query, limit)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    private suspend fun searchSongsOnly(query: String, limit: Int): List<Track> = withContext(Dispatchers.IO) {
        try {
            musicItems(query, SONG_FILTER, limit)
                .mapNotNull { parseMusicItem(it, SearchItemKind.SONG)?.track }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("InnertubeSearch", "songs-only search failed: ${e.message}")
            emptyList()
        }
    }

    override suspend fun search(query: String, limit: Int): List<Track> {
        val songs = searchSongsOnly(query, limit)
        return songs.ifEmpty {
            try {
                fallback.search(query, limit)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    override suspend fun collections(query: String, limit: Int): List<SearchCollection> =
        searchItems(query, limit).mapNotNull { it.collection }

    override suspend fun artistAlbums(artistName: String, limit: Int): List<SearchCollection> = withContext(Dispatchers.IO) {
        var channelFailure: Exception? = null
        val channelAlbums = try {
            fallback.artistAlbums(artistName, limit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            channelFailure = e
            Log.w("InnertubeSearch", "Artist album tab failed for $artistName: ${e.message}")
            emptyList()
        }

        var searchFailure: Exception? = null
        val searchAlbums = try {
            musicItems(artistName, ALBUM_FILTER, limit)
                .mapNotNull { parseMusicItem(it, SearchItemKind.ALBUM)?.collection }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            searchFailure = e
            Log.w("InnertubeSearch", "Artist album search failed for $artistName: ${e.message}")
            emptyList()
        }
        val matchingSearchAlbums = ArtistAlbumCatalogPolicy.creditedSearchAlbums(artistName, searchAlbums)
        val referenceAlbums = try {
            discographySource.albums(artistName, limit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("InnertubeSearch", "Deezer discography failed for $artistName: ${e.message}")
            emptyList()
        }
        val deezerAlbums = referenceAlbums.map { reference ->
            SearchCollection(
                id = "deezer:${reference.id}",
                title = reference.title,
                subtitle = artistName,
                kind = CollectionKind.ALBUM,
                thumbnailUrl = reference.thumbnailUrl,
                sourceUrl = "https://api.deezer.com/album/${reference.id}"
            )
        }
        if (channelAlbums.isEmpty() && matchingSearchAlbums.isEmpty() && deezerAlbums.isEmpty()) {
            if (channelFailure != null && searchFailure != null) {
                throw IllegalStateException("Could not discover albums for $artistName", channelFailure)
            }
            if (channelFailure != null) throw channelFailure
            if (searchFailure != null) throw searchFailure
        }
        val merged = mutableListOf<SearchCollection>()
        (deezerAlbums + ArtistAlbumCatalogPolicy.forArtist(artistName, channelAlbums) + matchingSearchAlbums)
            .forEach { album ->
                if (merged.none { ArtistAlbumCatalogPolicy.sameAlbumTitle(it.title, album.title) }) {
                    merged += album
                }
            }
        merged.take(limit)
    }

    override suspend fun collectionTracks(item: SearchCollection, limit: Int): List<Track> = withContext(Dispatchers.IO) {
        val deezerAlbumId = DEEZER_ALBUM_ID.find(item.sourceUrl.orEmpty())?.groupValues?.get(1)?.toLongOrNull()
        if (deezerAlbumId != null) {
            val albumArtist = item.subtitle
            // Return Deezer track metadata immediately (1 request) instead of resolving
            // every track eagerly. Exact title+artist YouTube matching happens right
            // before playback or download via resolve().
            return@withContext discographySource.tracks(deezerAlbumId, limit).mapIndexed { index, deezerTrack ->
                val expectedArtist = deezerTrack.artistName.ifBlank { albumArtist }
                Track(
                    id = "deezer-track:$deezerAlbumId:$index",
                    title = deezerTrack.title,
                    artist = expectedArtist,
                    durationSeconds = deezerTrack.durationSeconds.coerceAtLeast(0).toLong(),
                    thumbnailUrl = item.thumbnailUrl,
                    sourceUrl = "https://api.deezer.com/album/$deezerAlbumId",
                    album = item.title
                )
            }
        }
        val service = ServiceList.YouTube
        val all = mutableListOf<StreamInfoItem>()
        when (item.kind) {
            CollectionKind.ALBUM, CollectionKind.PLAYLIST -> {
                val url = item.sourceUrl ?: "https://www.youtube.com/playlist?list=${item.id}"
                val info = PlaylistInfo.getInfo(service, url)
                all.addAll(info.relatedItems.orEmpty().filterIsInstance<StreamInfoItem>())
                var page: Page? = info.nextPage
                while (page != null && all.size < limit) {
                    val more = PlaylistInfo.getMoreItems(service, url, page)
                    all.addAll(more.items.filterIsInstance<StreamInfoItem>())
                    page = more.nextPage.takeIf { more.items.isEmpty().not() }
                }
            }
            CollectionKind.ARTIST -> {
                val extractor = service.getChannelTabExtractorFromId(item.id, ChannelTabs.VIDEOS)
                val info = ChannelTabInfo.getInfo(extractor)
                all.addAll(info.relatedItems.orEmpty().filterIsInstance<StreamInfoItem>())
                var page: Page? = info.nextPage
                val handler = extractor.linkHandler
                while (page != null && all.size < limit) {
                    val more = ChannelTabInfo.getMoreItems(service, handler, page)
                    all.addAll(more.items.filterIsInstance<StreamInfoItem>())
                    page = more.nextPage.takeIf { more.items.isNotEmpty() }
                }
            }
        }
        all.distinctBy { videoId(it.url) }.take(limit).map { it.toTrack() }
    }

    override suspend fun resolve(track: Track): Track? = withContext(Dispatchers.IO) {
        if (track.id.startsWith("deezer-track:") || track.sourceUrl?.startsWith("https://api.deezer.com/album/") == true) {
            val expectedArtist = track.artist
            val query = "$expectedArtist ${track.title}"
            fun matches(result: Track): Boolean =
                ArtistAlbumCatalogPolicy.sameAlbumTitle(result.title, track.title) &&
                    ArtistAlbumCatalogPolicy.matchesArtistChannel(expectedArtist, result.artist)
            val matched = searchSongsOnly(query, 12).firstOrNull(::matches)
                ?: fallback.search(query, 12).firstOrNull(::matches)
                ?: return@withContext null
            return@withContext matched.copy(
                album = track.album ?: matched.album,
                durationSeconds = track.durationSeconds.takeIf { it > 0L } ?: matched.durationSeconds,
                thumbnailUrl = matched.thumbnailUrl ?: track.thumbnailUrl
            )
        }
        fallback.resolve(track)
    }

    private suspend fun musicItems(query: String, params: String, limit: Int): List<JSONObject> {
        val root = searchResponse(query, "WEB_REMIX", "1.20240724.01.00", params)
        val initialItems = InnertubeMusicSearchParser.items(root)
        return InnertubeContinuationPagination.collect(
            initialItems = initialItems,
            continuationToken = InnertubeMusicSearchParser.continuationToken(root),
            limit = limit
        ) { token ->
            val page = searchContinuationResponse(token, "WEB_REMIX", "1.20240724.01.00")
            val pageItems = InnertubeMusicSearchParser.items(page)
            InnertubeContinuationPage(
                items = pageItems,
                continuationToken = InnertubeMusicSearchParser.continuationToken(page)
            )
        }
    }

    private fun webItems(query: String, params: String): List<JSONObject> {
        val root = searchResponse(query, "WEB", "2.20240726.00.00", params)
        val sections = root.optJSONObject("contents")
            ?.optJSONObject("twoColumnSearchResultsRenderer")
            ?.optJSONObject("primaryContents")
            ?.optJSONObject("sectionListRenderer")
            ?.optJSONArray("contents") ?: JSONArray()
        val items = mutableListOf<JSONObject>()
        for (i in 0 until sections.length()) {
            val contents = sections.optJSONObject(i)?.optJSONObject("itemSectionRenderer")?.optJSONArray("contents")
                ?: continue
            for (j in 0 until contents.length()) {
                contents.optJSONObject(j)?.let { items.add(it) }
            }
        }
        return items
    }

    private fun searchResponse(query: String, clientName: String, clientVersion: String, params: String): JSONObject {
        val body = JSONObject()
            .put("context", searchContext(clientName, clientVersion))
            .put("query", query)
            .put("params", params)
        return postSearch(body)
    }

    private fun searchContinuationResponse(
        continuation: String,
        clientName: String,
        clientVersion: String
    ): JSONObject = postSearch(
        JSONObject()
            .put("context", searchContext(clientName, clientVersion))
            .put("continuation", continuation)
    )

    private fun searchContext(clientName: String, clientVersion: String) = JSONObject().put(
        "client", JSONObject()
            .put("clientName", clientName)
            .put("clientVersion", clientVersion)
            .put("hl", "en")
            .put("gl", "US")
    )

    private fun postSearch(body: JSONObject): JSONObject {
        val request = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/search?key=$INNERTUBE_KEY&prettyPrint=false")
            .addHeader("User-Agent", "Mozilla/5.0")
            .addHeader("Content-Type", "application/json")
            .post(body.toString().toRequestBody())
            .build()
        return client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IllegalStateException("Innertube HTTP ${response.code}")
            JSONObject(text)
        }
    }

    internal fun parseMusicItem(item: JSONObject, kind: SearchItemKind): SearchItem? {
        val flex = item.optJSONArray("flexColumns") ?: return null
        val title = flexColumnText(flex, 0)
        if (title.isBlank()) return null
        val subtitle = flexColumnText(flex, 1)
        val artwork = item.optJSONObject("thumbnail")
            ?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
            ?.let { lastThumbnail(it) }

        if (kind == SearchItemKind.SONG) {
            val id = item.optJSONObject("playlistItemData")?.optString("videoId").takeUnless { it.isNullOrBlank() }
                ?: watchVideoId(item)
                ?: return null
            val (cleanTitle, parsedArtist) = TrackTitleParser.parse(title)
            val artist = parsedArtist.ifBlank { artistFromSubtitle(subtitle) }
            val track = Track(
                id = id,
                title = cleanTitle,
                artist = artist,
                durationSeconds = parseDuration(subtitle),
                thumbnailUrl = artwork ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg",
                sourceUrl = "https://www.youtube.com/watch?v=$id"
            )
            return SearchItem(
                id = id,
                kind = kind,
                title = cleanTitle,
                subtitle = subtitle,
                thumbnailUrl = track.thumbnailUrl,
                durationSeconds = track.durationSeconds,
                track = track,
                collection = null,
                publishedTime = publishedFromSubtitle(subtitle)
            )
        }

        val id = albumPlaylistId(item).takeIf { it.isNotBlank() }
            ?: item.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId").takeUnless { it.isNullOrBlank() }
            ?: return null
        val collection = SearchCollection(
            id = id,
            title = title,
            subtitle = subtitle,
            kind = CollectionKind.ALBUM,
            thumbnailUrl = artwork,
            sourceUrl = "https://www.youtube.com/playlist?list=$id"
        )
        return SearchItem(id, kind, title, subtitle, artwork, 0, null, collection)
    }

    private fun parseArtist(item: JSONObject): SearchItem? {
        val artist = item.optJSONObject("channelRenderer") ?: return null
        val id = artist.optString("channelId")
        if (id.isBlank()) return null
        val title = textOf(artist.optJSONObject("title"))
        val subtitle = textOf(artist.optJSONObject("videoCountText"))
        val artwork = ArtistChannelThumbnailParser.thumbnailUrl(artist)
        val collection = SearchCollection(
            id = id,
            title = title,
            subtitle = subtitle,
            kind = CollectionKind.ARTIST,
            thumbnailUrl = artwork,
            sourceUrl = "https://www.youtube.com/channel/$id"
        )
        return SearchItem(id, SearchItemKind.ARTIST, title, subtitle, artwork, 0, null, collection)
    }

    private fun parsePlaylist(item: JSONObject): SearchItem? {
        val lockup = item.optJSONObject("lockupViewModel") ?: return null
        val contentType = lockup.optString("contentType")
        if (!contentType.contains("PLAYLIST", true)) return null
        val id = lockup.optString("contentId")
        if (id.isBlank()) return null
        val metadata = lockup.optJSONObject("metadata")?.optJSONObject("lockupMetadataViewModel")
        val title = metadata?.optJSONObject("title")?.optString("content").orEmpty()
        if (title.isBlank()) return null
        val subtitle = firstMetadataLine(metadata)
        val artwork = firstLockupThumbnail(lockup)
        val collection = SearchCollection(
            id = id,
            title = title,
            subtitle = subtitle,
            kind = CollectionKind.PLAYLIST,
            thumbnailUrl = artwork,
            sourceUrl = "https://www.youtube.com/playlist?list=$id"
        )
        return SearchItem(id, SearchItemKind.PLAYLIST, title, subtitle, artwork, 0, null, collection)
    }

    private fun flexColumnText(flex: JSONArray, index: Int): String {
        if (index >= flex.length()) return ""
        return textOf(flex.optJSONObject(index)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text"))
    }

    private fun watchVideoId(item: JSONObject): String? = item
        .optJSONObject("navigationEndpoint")
        ?.optJSONObject("watchEndpoint")
        ?.optString("videoId")
        ?.takeIf { it.isNotBlank() }
        ?: item.optJSONArray("flexColumns")?.let { flex ->
            flex.optJSONObject(0)
                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                ?.optJSONObject("text")
                ?.optJSONArray("runs")
                ?.optJSONObject(0)
                ?.optJSONObject("navigationEndpoint")
                ?.optJSONObject("watchEndpoint")
                ?.optString("videoId")
                ?.takeIf { it.isNotBlank() }
        }

    private fun albumPlaylistId(item: JSONObject): String {
        val overlay = item.optJSONObject("overlay")
            ?.optJSONObject("musicItemThumbnailOverlayRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("musicPlayButtonRenderer")
            ?.optJSONObject("playNavigationEndpoint")
            ?.optJSONObject("watchPlaylistEndpoint")
            ?.optString("playlistId")
        if (!overlay.isNullOrBlank()) return overlay
        val menu = item.optJSONObject("menu")?.optJSONObject("menuRenderer")?.optJSONArray("items") ?: JSONArray()
        for (i in 0 until menu.length()) {
            val endpoint = menu.optJSONObject(i)
                ?.optJSONObject("menuNavigationItemRenderer")
                ?.optJSONObject("navigationEndpoint")
                ?.optJSONObject("watchPlaylistEndpoint")
                ?.optString("playlistId")
            if (!endpoint.isNullOrBlank() && !endpoint.startsWith("RD")) return endpoint
        }
        return ""
    }

    private fun artistFromSubtitle(subtitle: String): String {
        val parts = subtitle.split('•').map { it.trim() }.filter { it.isNotBlank() }
        return parts.firstOrNull { !it.equals("Video", true) && !it.equals("Song", true) }.orEmpty()
    }

    private fun parseDuration(subtitle: String): Long {
        val match = Regex("""(\d+):(\d{2})""").find(subtitle)
        val minutes = match?.groupValues?.get(1)?.toLongOrNull() ?: return 0
        val seconds = match.groupValues[2].toLongOrNull() ?: 0
        return minutes * 60 + seconds
    }

    private fun textOf(node: JSONObject?): String {
        if (node == null) return ""
        val runs = node.optJSONArray("runs")
        if (runs != null && runs.length() > 0) {
            return (0 until runs.length()).joinToString("") { runs.optJSONObject(it)?.optString("text").orEmpty() }
        }
        return node.optString("simpleText")
    }

    private fun firstThumbnail(thumbnails: JSONArray?): String? {
        if (thumbnails == null || thumbnails.length() == 0) return null
        return thumbnails.optJSONObject(0)?.optJSONArray("thumbnails")?.optJSONObject(0)?.optString("url")
            ?: thumbnails.optJSONObject(0)?.optString("url")?.takeIf { it.isNotBlank() }
    }

    private fun lastThumbnail(thumbnails: JSONArray): String? {
        val last = thumbnails.optJSONObject(thumbnails.length() - 1)?.optString("url")
        return last?.takeIf { it.isNotBlank() } ?: firstThumbnail(thumbnails)
    }

    private fun firstLockupThumbnail(lockup: JSONObject): String? = lockup
        .optJSONObject("contentImage")
        ?.optJSONObject("collectionThumbnailViewModel")
        ?.optJSONObject("primaryThumbnail")
        ?.optJSONObject("thumbnailViewModel")
        ?.optJSONObject("image")
        ?.optJSONArray("sources")
        ?.optJSONObject(0)
        ?.optString("url")
        ?.takeIf { it.isNotBlank() }

    private fun firstMetadataLine(metadata: JSONObject?): String {
        val rows = metadata?.optJSONObject("metadata")?.optJSONObject("contentMetadataViewModel")
            ?.optJSONArray("metadataRows") ?: return ""
        for (i in 0 until rows.length()) {
            val parts = rows.optJSONObject(i)?.optJSONArray("metadataParts") ?: continue
            for (j in 0 until parts.length()) {
                val text = parts.optJSONObject(j)?.optJSONObject("text")?.optString("content").orEmpty()
                if (text.isNotBlank() && text !in setOf("Playlist", "Artist", "Album")) return text
            }
        }
        return ""
    }

    private fun videoId(url: String): String =
        Regex("""(?:v=|youtu\.be/|/embed/|/shorts/|list=)([A-Za-z0-9_-]{11,})""")
            .find(url)?.groupValues?.get(1) ?: url

    private fun StreamInfoItem.toTrack(): Track {
        val (title, artist) = TrackTitleParser.parse(name)
        return Track(
            id = videoId(url),
            title = title,
            artist = artist.ifBlank { uploaderName.orEmpty() },
            durationSeconds = duration,
            thumbnailUrl = thumbnails.firstOrNull()?.url,
            sourceUrl = url
        )
    }

    companion object {
        private val DEEZER_ALBUM_ID = Regex("""https://api\.deezer\.com/album/(\d+)(?:$|[?#])""")
        private const val INNERTUBE_KEY = ""
        private const val SONG_FILTER = "EgIQAQ%3D%3D"
        private const val ALBUM_FILTER = "EgIQAg%3D%3D"
        private const val ARTIST_FILTER = "EgIQAg%3D%3D"
        private const val PLAYLIST_FILTER = "EgIQAw%3D%3D"

        private val RELATIVE_AGE_REGEX = Regex(
            """^(?:streamed\s+)?\d+\s+(?:second|minute|hour|day|week|month|year)s?\s+ago$""",
            RegexOption.IGNORE_CASE
        )
        private val YEAR_REGEX = Regex("""^(19|20)\d{2}$""")

        internal fun publishedFromSubtitle(subtitle: String?): String? {
            if (subtitle.isNullOrBlank()) return null
            val parts = subtitle.split("•", "·", "|").map { it.trim() }.filter { it.isNotEmpty() }
            if (parts.isEmpty()) return null
            val ageCandidates = if (parts.size > 1) parts.drop(1) else parts
            val rel = ageCandidates.firstOrNull { RELATIVE_AGE_REGEX.matches(it) }
            if (rel != null) return rel
            return parts.drop(1).firstOrNull { YEAR_REGEX.matches(it) }
        }
    }
}
