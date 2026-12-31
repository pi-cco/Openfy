package com.openfy.app.data.search

import android.util.Log
import com.openfy.app.data.artist.ArtistAlbumCatalogPolicy
import com.openfy.app.data.artist.DeezerArtistAlbumSource
import com.openfy.app.data.importer.DeferredTrackResolutionPolicy
import com.openfy.app.data.importer.ImportedTrackMatchPolicy
import com.openfy.app.data.model.CollectionKind
import com.openfy.app.data.model.SearchCollection
import com.openfy.app.data.model.SearchItem
import com.openfy.app.data.model.SearchItemKind
import com.openfy.app.data.model.Track
import com.openfy.app.data.model.inCollection
import com.openfy.app.util.optNullableString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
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
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * The undocumented InnerTube search API. Each category is requested with
 * the catalog filter params, so a song, album, artist and playlist are
 * distinguished by the source rather than guessed from the title text.
 */
class InnertubeSearchProvider : SearchProvider {
    private val client = OkHttpClient.Builder().callTimeout(35, TimeUnit.SECONDS).build()
    private val fallback = VideoCatalogSearchProvider()
    private val discographySource = DeezerArtistAlbumSource()

    override suspend fun searchItems(query: String, limit: Int): List<SearchItem> = withContext(Dispatchers.IO) {
        suspend fun category(
            label: String,
            block: suspend () -> List<SearchItem>
        ): SearchResultPolicy.Outcome<SearchItem> = try {
            SearchResultPolicy.Outcome(items = block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("InnertubeSearch", "$label failed: ${e.message}")
            SearchResultPolicy.Outcome<SearchItem>(error = e)
        }

        val outcomes = coroutineScope {
            val songsJob = async {
                category("songs") {
                    musicItems(query, SONG_FILTER, limit)
                        .mapNotNull { parseMusicItem(it, SearchItemKind.SONG) }
                }
            }
            val albumsJob = async {
                category("albums") {
                    musicItems(query, ALBUM_FILTER, limit)
                        .mapNotNull { parseMusicItem(it, SearchItemKind.ALBUM) }
                }
            }
            val artistsJob = async {
                category("artists") {
                    webItems(query, ARTIST_FILTER)
                        .mapNotNull { parseArtist(it) }
                }
            }
            val playlistsJob = async {
                category("playlists") {
                    webItems(query, PLAYLIST_FILTER)
                        .mapNotNull { parsePlaylist(it) }
                }
            }
            listOf(songsJob.await(), albumsJob.await(), artistsJob.await(), playlistsJob.await())
        }
        val merged = SearchResultPolicy.merge(outcomes, "Search failed")
        SearchResultPolicy.failureOrNull(merged)?.let { throw it }
        val mergedItems = SearchResultPolicy.resultsOrNull(merged)
        if (mergedItems != null) {
            val results = mergedItems.distinctBy { it.key }.take(limit * 4)
            Log.d(
                "InnertubeSearch",
                "counts songs=${results.count { it.kind == SearchItemKind.SONG }} " +
                    "albums=${results.count { it.kind == SearchItemKind.ALBUM }} " +
                    "artists=${results.count { it.kind == SearchItemKind.ARTIST }} " +
                    "playlists=${results.count { it.kind == SearchItemKind.PLAYLIST }}"
            )
            return@withContext results
        }
        val fallbackOutcome: SearchResultPolicy.Outcome<SearchItem> = try {
            SearchResultPolicy.Outcome(items = fallback.searchItems(query, limit))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("InnertubeSearch", "fallback search failed: ${e.message}")
            SearchResultPolicy.Outcome<SearchItem>(error = e)
        }
        SearchResultPolicy.unwrap(
            SearchResultPolicy.resolveWithFallback(
                primary = SearchResultPolicy.Outcome<SearchItem>(emptyList()),
                fallback = fallbackOutcome,
                fallbackMessage = "Search failed"
            )
        )
    }

    private suspend fun searchSongsOnlyOutcome(
        query: String,
        limit: Int
    ): SearchResultPolicy.Outcome<Track> = withContext(Dispatchers.IO) {
        try {
            SearchResultPolicy.Outcome(
                items = musicItems(query, SONG_FILTER, limit)
                    .mapNotNull { parseMusicItem(it, SearchItemKind.SONG)?.track }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("InnertubeSearch", "songs-only search failed: ${e.message}")
            SearchResultPolicy.Outcome<Track>(error = e)
        }
    }

    private suspend fun fallbackTracksOutcome(
        query: String,
        limit: Int
    ): SearchResultPolicy.Outcome<Track> = try {
        SearchResultPolicy.Outcome(items = fallback.search(query, limit))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("InnertubeSearch", "fallback songs search failed: ${e.message}")
        SearchResultPolicy.Outcome<Track>(error = e)
    }

    override suspend fun search(query: String, limit: Int): List<Track> {
        val primary = searchSongsOnlyOutcome(query, limit)
        if (primary.items.isNotEmpty()) return primary.items
        val fallbackOutcome = fallbackTracksOutcome(query, limit)
        return SearchResultPolicy.unwrap(
            SearchResultPolicy.resolveWithFallback(
                primary = primary,
                fallback = fallbackOutcome,
                fallbackMessage = "Search failed"
            )
        )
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
        var deezerFailure: Exception? = null
        val referenceAlbums = try {
            discographySource.albums(artistName, limit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            deezerFailure = e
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
        val merged = SearchResultPolicy.merge(
            listOf(
                SearchResultPolicy.Outcome(items = channelAlbums, error = channelFailure),
                SearchResultPolicy.Outcome(items = matchingSearchAlbums, error = searchFailure),
                SearchResultPolicy.Outcome(items = deezerAlbums, error = deezerFailure)
            ),
            "Could not discover albums for $artistName"
        )
        SearchResultPolicy.failureOrNull(merged)?.let { throw it }
        mergeArtistAlbums(
            artistName = artistName,
            channelAlbums = channelAlbums,
            matchingSearchAlbums = matchingSearchAlbums,
            deezerAlbums = deezerAlbums,
            limit = limit
        )
    }

    override suspend fun collectionTracks(item: SearchCollection, limit: Int): List<Track> = withContext(Dispatchers.IO) {
        try {
            loadCollectionTracks(item, limit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw SearchResultPolicy.meaningfulFailure(
                listOf(e),
                "Could not load tracks for ${item.title}"
            )
        }
    }

    private suspend fun loadCollectionTracks(item: SearchCollection, limit: Int): List<Track> {
        val deezerAlbumId = DEEZER_ALBUM_ID.find(item.sourceUrl.orEmpty())?.groupValues?.get(1)?.toLongOrNull()
        if (deezerAlbumId != null) {
            val albumArtist = item.subtitle
            // Return Deezer track metadata immediately (1 request) instead of resolving
            // every track eagerly. Exact title+artist video matching happens right
            // before playback or download via resolve().
            return discographySource.tracks(deezerAlbumId, limit).mapIndexed { index, deezerTrack ->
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
                val seenPages = mutableSetOf<String>()
                var pages = 0
                while (page != null && all.size < limit && pages < MAX_COLLECTION_PAGES && seenPages.add(page.key())) {
                    val more = PlaylistInfo.getMoreItems(service, url, page)
                    all.addAll(more.items.filterIsInstance<StreamInfoItem>())
                    page = more.nextPage.takeIf { more.items.isNotEmpty() }
                    pages++
                }
            }
            CollectionKind.ARTIST -> {
                val extractor = service.getChannelTabExtractorFromId(item.id, ChannelTabs.VIDEOS)
                val info = ChannelTabInfo.getInfo(extractor)
                all.addAll(info.relatedItems.orEmpty().filterIsInstance<StreamInfoItem>())
                var page: Page? = info.nextPage
                val seenPages = mutableSetOf<String>()
                var pages = 0
                val handler = extractor.linkHandler
                while (page != null && all.size < limit && pages < MAX_COLLECTION_PAGES && seenPages.add(page.key())) {
                    val more = ChannelTabInfo.getMoreItems(service, handler, page)
                    all.addAll(more.items.filterIsInstance<StreamInfoItem>())
                    page = more.nextPage.takeIf { more.items.isNotEmpty() }
                    pages++
                }
            }
        }
        val tracks = all.distinctBy { videoId(it.url) }.take(limit).map { it.toTrack().inCollection(item) }
        return SourceCredits.forCollection(tracks)
    }

    override suspend fun resolve(track: Track): Track? = withContext(Dispatchers.IO) {
        if (track.id.startsWith("deezer-track:") || track.sourceUrl?.startsWith("https://api.deezer.com/album/") == true) {
            val expectedArtist = track.artist
            val query = "$expectedArtist ${track.title}"
            fun matches(result: Track): Boolean =
                ArtistAlbumCatalogPolicy.sameAlbumTitle(result.title, track.title) &&
                    ArtistAlbumCatalogPolicy.matchesArtistChannel(expectedArtist, result.artist)
            val matched = resolveFirstMatch(query, 12, ::matches) ?: return@withContext null
            return@withContext matched.copy(
                album = track.album ?: matched.album,
                durationSeconds = track.durationSeconds.takeIf { it > 0L } ?: matched.durationSeconds,
                thumbnailUrl = matched.thumbnailUrl ?: track.thumbnailUrl
            )
        }
        if (DeferredTrackResolutionPolicy.isImportedTrack(track)) {
            val query = ImportedTrackMatchPolicy.cleanSearchQuery(track)
            if (query.isBlank()) return@withContext null
            val matched = resolveImportedMatch(track, query) ?: return@withContext null
            return@withContext matched.copy(
                title = track.title.ifBlank { matched.title },
                artist = track.artist.takeUnless { it.isBlank() || it.equals("Unknown artist", true) }
                    ?: matched.artist,
                album = track.album ?: matched.album,
                durationSeconds = track.durationSeconds.takeIf { it > 0L } ?: matched.durationSeconds,
                thumbnailUrl = track.thumbnailUrl ?: matched.thumbnailUrl
            )
        }
        fallback.resolve(track)
    }

    private suspend fun resolveFirstMatch(query: String, limit: Int, matches: (Track) -> Boolean): Track? {
        val primary = searchSongsOnlyOutcome(query, limit)
        primary.items.firstOrNull(matches)?.let { return it }
        val fallbackOutcome = fallbackTracksOutcome(query, limit)
        fallbackOutcome.items.firstOrNull(matches)?.let { return it }
        return SearchResultPolicy.unwrap(
            SearchResultPolicy.resolveWithFallback(
                primary = primary,
                fallback = fallbackOutcome,
                fallbackMessage = "Could not resolve track"
            )
        ).firstOrNull(matches)
    }

    private suspend fun resolveImportedMatch(track: Track, query: String): Track? {
        val primary = searchSongsOnlyOutcome(query, 12)
        ImportedTrackMatchPolicy.selectBestMatch(track, primary.items)?.let { return it }
        // A single fallback result cannot disambiguate conflicting catalog credits.
        if (primary.items.isNotEmpty() && (track.artist.isBlank() || track.artist.equals("Unknown artist", true))) {
            return null
        }
        val fallbackOutcome = fallbackTracksOutcome(query, 12)
        ImportedTrackMatchPolicy.selectBestMatch(track, fallbackOutcome.items)?.let { return it }
        SearchResultPolicy.unwrap(
            SearchResultPolicy.resolveWithFallback(
                primary = primary,
                fallback = fallbackOutcome,
                fallbackMessage = "Could not resolve track"
            )
        )
        return null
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

    private suspend fun webItems(query: String, params: String): List<JSONObject> {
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

    private suspend fun searchResponse(query: String, clientName: String, clientVersion: String, params: String): JSONObject {
        val body = JSONObject()
            .put("context", searchContext(clientName, clientVersion))
            .put("query", query)
            .put("params", params)
        return postSearch(body)
    }

    private suspend fun searchContinuationResponse(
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

    private suspend fun postSearch(body: JSONObject): JSONObject {
        val clientKey = CatalogClientKeyProvider.key(client)
        if (clientKey.isBlank()) throw IllegalStateException("Catalog client key unavailable")
        val request = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/search?key=$clientKey&prettyPrint=false")
            .addHeader("User-Agent", "Mozilla/5.0")
            .addHeader("Content-Type", "application/json")
            .post(body.toString().toRequestBody())
            .build()
        val call = client.newCall(request)
        val handle = currentCoroutineContext()[Job]?.invokeOnCompletion { call.cancel() }
        return try {
            call.execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) throw IllegalStateException("Innertube HTTP ${response.code}")
                JSONObject(text)
            }
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive()
            throw e
        } finally {
            handle?.dispose()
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
            val id = item.optJSONObject("playlistItemData")?.optNullableString("videoId")
                ?: watchVideoId(item)
                ?: return null
            val (creditedArtist, album) = InnertubeMusicSearchParser.songCredits(flex)
            val (cleanTitle, artist) = TrackTitleParser.parse(title, creditedArtist)
            val track = Track(
                id = id,
                title = cleanTitle,
                artist = artist,
                album = album,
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

        val browseId = item.optJSONObject("navigationEndpoint")
            ?.optJSONObject("browseEndpoint")
            ?.optNullableString("browseId")
        val id = albumPlaylistId(item).takeIf { it.isNotBlank() && isValidPlaylistId(it) }
            ?: browseId?.removePrefix("VL")?.takeIf(::isValidPlaylistId)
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

    internal fun parseArtist(item: JSONObject): SearchItem? {
        val artist = item.optJSONObject("channelRenderer") ?: return null
        val id = artist.optNullableString("channelId") ?: return null
        val title = textOf(artist.optJSONObject("title")).trim()
        if (title.isBlank()) return null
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
        val contentType = lockup.optNullableString("contentType").orEmpty()
        if (!contentType.contains("PLAYLIST", true)) return null
        val id = lockup.optNullableString("contentId") ?: return null
        val metadata = lockup.optJSONObject("metadata")?.optJSONObject("lockupMetadataViewModel")
        val title = metadata?.optJSONObject("title")?.optNullableString("content") ?: return null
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
        ?.optNullableString("videoId")
        ?: item.optJSONArray("flexColumns")?.let { flex ->
            flex.optJSONObject(0)
                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                ?.optJSONObject("text")
                ?.optJSONArray("runs")
                ?.optJSONObject(0)
                ?.optJSONObject("navigationEndpoint")
                ?.optJSONObject("watchEndpoint")
                ?.optNullableString("videoId")
        }

    private fun albumPlaylistId(item: JSONObject): String {
        val overlay = item.optJSONObject("overlay")
            ?.optJSONObject("musicItemThumbnailOverlayRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("musicPlayButtonRenderer")
            ?.optJSONObject("playNavigationEndpoint")
            ?.optJSONObject("watchPlaylistEndpoint")
            ?.optNullableString("playlistId")
        if (overlay != null && isValidPlaylistId(overlay)) return overlay
        val menu = item.optJSONObject("menu")?.optJSONObject("menuRenderer")?.optJSONArray("items") ?: JSONArray()
        for (i in 0 until menu.length()) {
            val endpoint = menu.optJSONObject(i)
                ?.optJSONObject("menuNavigationItemRenderer")
                ?.optJSONObject("navigationEndpoint")
                ?.optJSONObject("watchPlaylistEndpoint")
                ?.optNullableString("playlistId")
            if (endpoint != null && isValidPlaylistId(endpoint)) return endpoint
        }
        return ""
    }

    private fun isValidPlaylistId(id: String): Boolean =
        id.startsWith("OLAK") || id.startsWith("PL") || id.startsWith("RDCLAK")

    internal fun parseDuration(subtitle: String): Long {
        val match = DURATION_REGEX.find(subtitle) ?: return 0L
        val hours = match.groupValues[1].toLongOrNull() ?: 0L
        val minutes = match.groupValues[2].toLongOrNull() ?: return 0L
        val seconds = match.groupValues[3].toLongOrNull() ?: 0L
        return hours * 3600L + minutes * 60L + seconds
    }

    private fun textOf(node: JSONObject?): String {
        if (node == null) return ""
        val runs = node.optJSONArray("runs")
        if (runs != null && runs.length() > 0) {
            return (0 until runs.length()).joinToString("") { runs.optJSONObject(it)?.optString("text").orEmpty() }
        }
        return node.optNullableString("simpleText").orEmpty()
    }

    private fun normalizeThumbnailUrl(url: String?): String? {
        val trimmed = url?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) } ?: return null
        return if (trimmed.startsWith("//")) "https:$trimmed" else trimmed
    }

    private fun firstThumbnail(thumbnails: JSONArray?): String? {
        if (thumbnails == null || thumbnails.length() == 0) return null
        val raw = thumbnails.optJSONObject(0)?.optJSONArray("thumbnails")?.optJSONObject(0)?.optNullableString("url")
            ?: thumbnails.optJSONObject(0)?.optNullableString("url")
        return normalizeThumbnailUrl(raw)
    }

    private fun lastThumbnail(thumbnails: JSONArray): String? {
        val last = normalizeThumbnailUrl(thumbnails.optJSONObject(thumbnails.length() - 1)?.optNullableString("url"))
        return last ?: firstThumbnail(thumbnails)
    }

    private fun firstLockupThumbnail(lockup: JSONObject): String? = normalizeThumbnailUrl(
        lockup
            .optJSONObject("contentImage")
            ?.optJSONObject("collectionThumbnailViewModel")
            ?.optJSONObject("primaryThumbnail")
            ?.optJSONObject("thumbnailViewModel")
            ?.optJSONObject("image")
            ?.optJSONArray("sources")
            ?.optJSONObject(0)
            ?.optNullableString("url")
    )

    private fun firstMetadataLine(metadata: JSONObject?): String {
        val rows = metadata?.optJSONObject("metadata")?.optJSONObject("contentMetadataViewModel")
            ?.optJSONArray("metadataRows") ?: return ""
        for (i in 0 until rows.length()) {
            val parts = rows.optJSONObject(i)?.optJSONArray("metadataParts") ?: continue
            for (j in 0 until parts.length()) {
                val text = parts.optJSONObject(j)?.optJSONObject("text")?.optNullableString("content").orEmpty()
                if (text.isNotBlank() && text !in setOf("Playlist", "Artist", "Album")) return text
            }
        }
        return ""
    }

    private fun videoId(url: String): String =
        Regex("""(?:v=|youtu\.be/|/embed/|/shorts/|list=)([A-Za-z0-9_-]{11,})""")
            .find(url)?.groupValues?.get(1) ?: url

    private fun StreamInfoItem.toTrack(): Track {
        val (title, artist) = TrackTitleParser.parseVideo(name, uploaderName.orEmpty())
        return Track(
            id = videoId(url),
            title = title,
            artist = artist,
            durationSeconds = duration,
            thumbnailUrl = thumbnails.firstOrNull()?.url,
            sourceUrl = url
        )
    }

    private fun Page.key(): String = listOf(url.orEmpty(), id.orEmpty(), ids.orEmpty().joinToString(",")).joinToString("|")

    companion object {
        private val DEEZER_ALBUM_ID = Regex("""https://api\.deezer\.com/album/(\d+)(?:$|[?#])""")
        private val DURATION_REGEX = Regex("""\b(?:(\d+):)?(\d{1,2}):(\d{2})\b""")
        private const val SONG_FILTER = "EgIQAQ%3D%3D"
        private const val ALBUM_FILTER = "EgIQAg%3D%3D"
        private const val ARTIST_FILTER = "EgIQAg%3D%3D"
        private const val PLAYLIST_FILTER = "EgIQAw%3D%3D"
        private const val MAX_COLLECTION_PAGES = 20

        private val RELATIVE_AGE_REGEX = Regex(
            """^(?:streamed\s+)?\d+\s+(?:second|minute|hour|day|week|month|year)s?\s+ago$""",
            RegexOption.IGNORE_CASE
        )
        private val YEAR_REGEX = Regex("""^(19|20)\d{2}$""")

        internal fun mergeArtistAlbums(
            artistName: String,
            channelAlbums: List<SearchCollection>,
            matchingSearchAlbums: List<SearchCollection>,
            deezerAlbums: List<SearchCollection>,
            limit: Int
        ): List<SearchCollection> {
            val merged = mutableListOf<SearchCollection>()
            val ordered = ArtistAlbumCatalogPolicy.forArtist(artistName, channelAlbums) +
                matchingSearchAlbums +
                deezerAlbums
            for (album in ordered) {
                val existingIndex = merged.indexOfFirst {
                    ArtistAlbumCatalogPolicy.sameAlbumTitle(it.title, album.title)
                }
                if (existingIndex < 0) {
                    merged += album
                } else if (merged[existingIndex].thumbnailUrl.isNullOrBlank() && !album.thumbnailUrl.isNullOrBlank()) {
                    merged[existingIndex] = merged[existingIndex].copy(thumbnailUrl = album.thumbnailUrl)
                }
            }
            return merged.take(limit)
        }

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

/**
 * Pure policy deciding how search failures and partial results are surfaced.
 * Keeps network failures visible instead of silently returning an empty result list.
 */
internal object SearchResultPolicy {
    data class Outcome<out T>(
        val items: List<T> = emptyList(),
        val error: Throwable? = null
    )

    sealed class Resolution<out T> {
        data class Results<T>(val items: List<T>) : Resolution<T>()
        object Empty : Resolution<Nothing>()
        data class Failed(val error: Throwable) : Resolution<Nothing>()
    }

    fun <T> merge(
        outcomes: List<Outcome<T>>,
        fallbackMessage: String = "Search failed. Check your connection and try again."
    ): Resolution<T> {
        outcomes.forEach { outcome ->
            (outcome.error as? CancellationException)?.let { throw it }
        }
        val items = outcomes.flatMap { it.items }
        if (items.isNotEmpty()) return Resolution.Results(items)
        val failures = outcomes.mapNotNull { it.error }
        if (failures.isNotEmpty()) {
            return Resolution.Failed(meaningfulFailure(failures, fallbackMessage))
        }
        return Resolution.Empty
    }

    fun <T> resolveWithFallback(
        primary: Outcome<T>,
        fallback: Outcome<T>,
        fallbackMessage: String = "Search failed. Check your connection and try again."
    ): Resolution<T> {
        val primaryError = primary.error
        val fallbackError = fallback.error
        (primaryError as? CancellationException)?.let { throw it }
        (fallbackError as? CancellationException)?.let { throw it }
        if (primary.items.isNotEmpty()) return Resolution.Results(primary.items)
        if (primaryError == null) {
            if (fallbackError != null) {
                return Resolution.Failed(meaningfulFailure(listOf(fallbackError), fallbackMessage))
            }
            return if (fallback.items.isNotEmpty()) Resolution.Results(fallback.items) else Resolution.Empty
        }
        if (fallbackError != null) {
            return Resolution.Failed(
                meaningfulFailure(listOf(primaryError, fallbackError), fallbackMessage)
            )
        }
        return if (fallback.items.isNotEmpty()) Resolution.Results(fallback.items) else Resolution.Empty
    }

    fun <T> unwrap(resolution: Resolution<T>): List<T> {
        failureOrNull(resolution)?.let { throw it }
        return resultsOrNull(resolution) ?: emptyList()
    }

    @Suppress("UNCHECKED_CAST")
    fun <T> resultsOrNull(resolution: Resolution<T>): List<T>? =
        if (resolution is Resolution.Results<*>) resolution.items as List<T> else null

    fun failureOrNull(resolution: Resolution<*>): Throwable? =
        (resolution as? Resolution.Failed)?.error

    fun meaningfulFailure(
        causes: List<Throwable>,
        fallbackMessage: String = "Search failed. Check your connection and try again."
    ): Throwable {
        causes.forEach { cause ->
            if (cause is CancellationException) throw cause
        }
        val networkCause = causes.firstOrNull { isNetworkFailure(it) }
        if (networkCause != null) {
            return IOException("No internet connection. Check your connection and try again.", networkCause)
        }
        val first = causes.firstOrNull() ?: return IllegalStateException(fallbackMessage)
        return if (first.message.isNullOrBlank()) IllegalStateException(fallbackMessage, first) else first
    }

    fun isNetworkFailure(error: Throwable): Boolean {
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 8) {
            val typeName = current::class.java.simpleName
            val message = current.message.orEmpty().lowercase()
            if (current is IOException ||
                typeName.contains("UnknownHost", ignoreCase = true) ||
                typeName.contains("ConnectException", ignoreCase = true) ||
                typeName.contains("SocketTimeout", ignoreCase = true) ||
                typeName.contains("Network", ignoreCase = true) ||
                message.contains("unable to resolve host") ||
                message.contains("failed to connect") ||
                message.contains("network is unreachable") ||
                message.contains("no internet") ||
                message.contains("timed out") ||
                message.contains("timeout")
            ) {
                return true
            }
            current = current.cause
            depth++
        }
        return false
    }
}
