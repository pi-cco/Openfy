package com.openfy.app.data.search

import com.openfy.app.data.artist.ArtistAlbumCatalogPolicy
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
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.IOException
import java.util.concurrent.TimeUnit

class VideoCatalogSearchProvider : SearchProvider {
    private val httpClient = OkHttpClient.Builder().callTimeout(35, TimeUnit.SECONDS).build()

    init {
        NewPipeDownloader.ensureInitialized()
    }

    override suspend fun searchItems(query: String, limit: Int): List<SearchItem> {
        val streamOutcome: SearchResultPolicy.Outcome<SearchItem> = try {
            SearchResultPolicy.Outcome(
                items = searchStreamItems(query, limit).map { streamItem ->
                    val track = streamItem.toTrack()
                    SearchItem(
                        id = track.id,
                        kind = SearchItemKind.SONG,
                        title = track.displayTitle,
                        subtitle = track.displayArtist,
                        thumbnailUrl = track.thumbnailUrl,
                        durationSeconds = track.durationSeconds,
                        track = track,
                        publishedTime = streamItem.textualUploadDate?.takeIf { it.isNotBlank() }
                    )
                }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("VideoCatalogSearch", "Stream search failed: ${e.message}")
            SearchResultPolicy.Outcome<SearchItem>(error = e)
        }
        val collectionOutcome: SearchResultPolicy.Outcome<SearchItem> = try {
            SearchResultPolicy.Outcome(
                items = collections(query, limit).map { collection ->
                    SearchItem(
                        id = collection.id,
                        kind = when (collection.kind) {
                            CollectionKind.ALBUM -> SearchItemKind.ALBUM
                            CollectionKind.ARTIST -> SearchItemKind.ARTIST
                            CollectionKind.PLAYLIST -> SearchItemKind.PLAYLIST
                        },
                        title = collection.title,
                        subtitle = collection.subtitle,
                        thumbnailUrl = collection.thumbnailUrl,
                        collection = collection
                    )
                }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("VideoCatalogSearch", "Collection search failed: ${e.message}")
            SearchResultPolicy.Outcome<SearchItem>(error = e)
        }
        return SearchResultPolicy.unwrap(
            SearchResultPolicy.merge(listOf(streamOutcome, collectionOutcome), "Search failed")
        )
    }

    override suspend fun search(query: String, limit: Int): List<Track> = try {
        searchStreamItems(query, limit).map { it.toTrack() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        throw SearchResultPolicy.meaningfulFailure(listOf(e), "Search failed")
    }

    private suspend fun searchStreamItems(query: String, limit: Int): List<StreamInfoItem> = withContext(Dispatchers.IO) {
        val service = ServiceList.YouTube
        val handler = service.getSearchQHFactory().fromQuery(query, listOf("all"), "")
        val info = SearchInfo.getInfo(service, handler)
        val items = info.relatedItems.orEmpty()
        items.filterIsInstance<StreamInfoItem>().take(limit)
    }

    override suspend fun collections(query: String, limit: Int): List<SearchCollection> = withContext(Dispatchers.IO) {
        val service = ServiceList.YouTube
        val handler = service.getSearchQHFactory().fromQuery(query, listOf("all"), "")
        val items = SearchInfo.getInfo(service, handler).relatedItems.orEmpty()
        val result = mutableListOf<SearchCollection>()
        for (item in items) {
            when (item) {
                is org.schabi.newpipe.extractor.playlist.PlaylistInfoItem -> {
                    val playlistId = item.url.substringAfter("list=", item.url).substringBefore("&")
                    result.add(
                        SearchCollection(
                            id = playlistId,
                            title = item.name,
                            subtitle = item.uploaderName.orEmpty(),
                            kind = if (playlistId.startsWith("OLAK")) CollectionKind.ALBUM else CollectionKind.PLAYLIST,
                            thumbnailUrl = item.thumbnails.firstOrNull()?.url,
                            sourceUrl = item.url
                        )
                    )
                }
                is org.schabi.newpipe.extractor.channel.ChannelInfoItem -> {
                    result.add(
                        SearchCollection(
                            id = extractChannelId(item.url),
                            title = item.name,
                            subtitle = "${item.streamCount} videos",
                            kind = CollectionKind.ARTIST,
                            thumbnailUrl = item.thumbnails.firstOrNull()?.url,
                            sourceUrl = item.url
                        )
                    )
                }
            }
            if (result.size >= limit) break
        }
        result.distinctBy { it.id }
    }

    override suspend fun artistAlbums(artistName: String, limit: Int): List<SearchCollection> = withContext(Dispatchers.IO) {
        require(limit > 0) { "Album limit must be positive" }
        val service = ServiceList.YouTube
        val handler = service.getSearchQHFactory().fromQuery(
            artistName,
            listOf(YoutubeSearchQueryHandlerFactory.CHANNELS),
            ""
        )
        val searchInfo = SearchInfo.getInfo(service, handler)
        val channelCandidates = searchInfo.relatedItems.orEmpty()
            .filterIsInstance<org.schabi.newpipe.extractor.channel.ChannelInfoItem>()
            .toMutableList()
        var searchPage: Page? = searchInfo.nextPage
        val seenSearchPages = mutableSetOf<String>()
        var searchPages = 0
        while (searchPage != null && searchPages < MAX_CHANNEL_SEARCH_PAGES && seenSearchPages.add(searchPage.key())) {
            val page = SearchInfo.getMoreItems(service, handler, searchPage)
            channelCandidates += page.items
                .filterIsInstance<org.schabi.newpipe.extractor.channel.ChannelInfoItem>()
            searchPage = page.nextPage.takeIf { page.items.isNotEmpty() }
            searchPages++
        }

        val matchingChannels = ArtistAlbumCatalogPolicy.matchingArtistChannels(
            artistName,
            channelCandidates.distinctBy { it.url }
        ) { it.name }
        if (matchingChannels.isEmpty()) throw IllegalStateException("No exact video channel found for artist $artistName")

        val albums = mutableListOf<SearchCollection>()
        for (channel in matchingChannels) {
            val channelId = Regex("""/channel/(UC[A-Za-z0-9_-]+)""")
                .find(channel.url)?.groupValues?.get(1)
                ?: continue
            try {
                albums += musicArtistAlbums(channelId, channel.name, limit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("VideoCatalogSearch", "Could not read Music albums for ${channel.name}", e)
            }

            val extractor = service.getChannelTabExtractorFromId(channelId, ChannelTabs.ALBUMS)
            try {
                val tab = ChannelTabInfo.getInfo(extractor)
                albums += tab.relatedItems.orEmpty().filterIsInstance<PlaylistInfoItem>().mapNotNull { it.toArtistAlbum() }
                var page: Page? = tab.nextPage
                val seenAlbumPages = mutableSetOf<String>()
                var albumPages = 0
                while (page != null && albums.size < limit && albumPages < MAX_COLLECTION_PAGES && seenAlbumPages.add(page.key())) {
                    val more = ChannelTabInfo.getMoreItems(service, extractor.linkHandler, page)
                    albums += more.items.filterIsInstance<PlaylistInfoItem>().mapNotNull { it.toArtistAlbum() }
                    page = more.nextPage.takeIf { more.items.isNotEmpty() }
                    albumPages++
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("VideoCatalogSearch", "Could not read album tab for ${channel.name}", e)
            }
        }
        ArtistAlbumCatalogPolicy.forArtist(artistName, albums).take(limit)
    }

    override suspend fun collectionTracks(item: SearchCollection, limit: Int): List<Track> = withContext(Dispatchers.IO) {
        val service = ServiceList.YouTube
        val all = mutableListOf<StreamInfoItem>()
        when (item.kind) {
            CollectionKind.ALBUM, CollectionKind.PLAYLIST -> {
                val url = item.sourceUrl ?: "https://www.youtube.com/playlist?list=${item.id}"
                val info = PlaylistInfo.getInfo(service, url)
                all.addAll(info.relatedItems.orEmpty().filterIsInstance<StreamInfoItem>())
                var page: Page? = info.nextPage
                val seenPages = mutableSetOf<String>()
                var pageCount = 0
                while (page != null && all.size < limit && pageCount < MAX_COLLECTION_PAGES && seenPages.add(page.key())) {
                    val more = PlaylistInfo.getMoreItems(service, url, page)
                    all.addAll(more.items.filterIsInstance<StreamInfoItem>())
                    page = more.nextPage.takeIf { more.items.isNotEmpty() }
                    pageCount++
                }
            }
            CollectionKind.ARTIST -> {
                val extractor = service.getChannelTabExtractorFromId(item.id, ChannelTabs.VIDEOS)
                val info = ChannelTabInfo.getInfo(extractor)
                all.addAll(info.relatedItems.orEmpty().filterIsInstance<StreamInfoItem>())
                var page: Page? = info.nextPage
                val seenPages = mutableSetOf<String>()
                var pageCount = 0
                val handler = extractor.linkHandler
                while (page != null && all.size < limit && pageCount < MAX_COLLECTION_PAGES && seenPages.add(page.key())) {
                    val more = ChannelTabInfo.getMoreItems(service, handler, page)
                    all.addAll(more.items.filterIsInstance<StreamInfoItem>())
                    page = more.nextPage.takeIf { more.items.isNotEmpty() }
                    pageCount++
                }
            }
        }
        SourceCredits.forCollection(all.distinctBy { it.url }.take(limit).map { it.toTrack().inCollection(item) })
    }

    override suspend fun resolve(track: Track): Track? = withContext(Dispatchers.IO) {
        val url = track.sourceUrl ?: return@withContext null
        val info = StreamInfo.getInfo(ServiceList.YouTube, url)
        val (title, artist) = TrackTitleParser.parseVideo(info.name, info.uploaderName.orEmpty())
        track.copy(
            title = title,
            artist = artist,
            durationSeconds = info.duration,
            thumbnailUrl = info.thumbnails.firstOrNull()?.url
        )
    }

    private fun StreamInfoItem.toTrack(): Track {
        val (title, artist) = TrackTitleParser.parseVideo(name, uploaderName.orEmpty())
        return Track(
            id = url.substringAfter("v=", url).substringBefore("&"),
            title = title,
            artist = artist,
            durationSeconds = duration,
            thumbnailUrl = thumbnails.firstOrNull()?.url,
            sourceUrl = url
        )
    }

    private suspend fun musicArtistAlbums(channelId: String, artistName: String, limit: Int): List<SearchCollection> {
        val artistPage = browseResponse(channelId)
        val shelf = findAlbumShelf(artistPage) ?: return emptyList()
        val shelfTitle = shelf.optJSONObject("header")
            ?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")
            ?.optJSONObject("title")
        val shelfEndpoint = shelfTitle?.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")
        val albumsBrowseId = shelfEndpoint?.optNullableString("browseId")
        val albumsParams = shelfEndpoint?.optNullableString("params")
        val albumsPage = if (albumsBrowseId != null && albumsParams != null) {
            browseResponse(albumsBrowseId, albumsParams)
        } else {
            artistPage
        }
        val initialItems = InnertubeMusicSearchParser.albumItems(albumsPage)
            .ifEmpty { InnertubeMusicSearchParser.albumItems(shelf) }
            .mapNotNull { InnertubeMusicSearchParser.album(it, artistName) }
        val browseId = albumsBrowseId ?: channelId
        val params = albumsParams
        return InnertubeContinuationPagination.collect(
            initialItems = initialItems,
            continuationToken = InnertubeMusicSearchParser.continuationToken(albumsPage),
            limit = limit
        ) { token ->
            val nextPage = browseResponse(browseId, params, token)
            InnertubeContinuationPage(
                items = InnertubeMusicSearchParser.albumItems(nextPage)
                    .mapNotNull { InnertubeMusicSearchParser.album(it, artistName) },
                continuationToken = InnertubeMusicSearchParser.continuationToken(nextPage)
            )
        }
    }

    private suspend fun browseResponse(
        browseId: String,
        params: String? = null,
        continuation: String? = null
    ): JSONObject {
        val body = JSONObject()
            .put(
                "context",
                JSONObject().put(
                    "client",
                    JSONObject()
                        .put("clientName", "WEB_REMIX")
                        .put("clientVersion", "1.20240724.01.00")
                        .put("hl", "en")
                        .put("gl", "US")
                )
            )
            .put("browseId", browseId)
        if (params != null) body.put("params", params)
        if (continuation != null) body.put("continuation", continuation)
        val clientKey = CatalogClientKeyProvider.key(httpClient)
        if (clientKey.isBlank()) throw IllegalStateException("Video catalog client key unavailable")
        val request = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/browse?key=$clientKey&prettyPrint=false")
            .addHeader("User-Agent", "Mozilla/5.0")
            .addHeader("Content-Type", "application/json")
            .post(body.toString().toRequestBody())
            .build()
        val call = httpClient.newCall(request)
        val handle = currentCoroutineContext()[Job]?.invokeOnCompletion { call.cancel() }
        return try {
            call.execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) throw IllegalStateException("Video catalog browse HTTP ${response.code}")
                JSONObject(text)
            }
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive()
            throw e
        } finally {
            handle?.dispose()
        }
    }

    private fun findAlbumShelf(root: JSONObject): JSONObject? {
        val shelf = root.optJSONObject("musicCarouselShelfRenderer")
        if (shelf != null) {
            val title = shelf.optJSONObject("header")
                ?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")
                ?.optJSONObject("title")
            if (jsonText(title).equals("Albums", ignoreCase = true)) return shelf
        }
        val keys = root.keys()
        while (keys.hasNext()) {
            when (val value = root.opt(keys.next())) {
                is JSONObject -> findAlbumShelf(value)?.let { return it }
                is JSONArray -> {
                    for (index in 0 until value.length()) {
                        findAlbumShelf(value.optJSONObject(index) ?: continue)?.let { return it }
                    }
                }
            }
        }
        return null
    }

    private fun jsonText(node: JSONObject?): String {
        if (node == null) return ""
        val runs = node.optJSONArray("runs")
        if (runs != null) {
            return (0 until runs.length()).joinToString("") { runs.optJSONObject(it)?.optString("text").orEmpty() }
        }
        return node.optString("simpleText")
    }

    private fun PlaylistInfoItem.toArtistAlbum(): SearchCollection? {
        val id = Regex("""[?&]list=([^&]+)""").find(url)?.groupValues?.get(1)
            ?.takeIf { it.isNotBlank() } ?: return null
        return SearchCollection(
            id = id,
            title = name,
            subtitle = uploaderName.orEmpty(),
            kind = CollectionKind.ALBUM,
            thumbnailUrl = thumbnails.firstOrNull()?.url,
            sourceUrl = url
        )
    }

    private fun Page.key(): String = listOf(url.orEmpty(), id.orEmpty(), ids.orEmpty().joinToString(",")).joinToString("|")

    companion object {
        private const val MAX_CHANNEL_SEARCH_PAGES = 4
        private const val MAX_COLLECTION_PAGES = 20

        internal fun extractChannelId(url: String): String {
            val clean = url.substringBefore("?").substringBefore("#").trimEnd('/')
            return when {
                "/channel/" in clean -> clean.substringAfter("/channel/").substringBefore("/")
                "/@" in clean -> "@" + clean.substringAfter("/@").substringBefore("/")
                "/c/" in clean -> "c/" + clean.substringAfter("/c/").substringBefore("/")
                "/user/" in clean -> "user/" + clean.substringAfter("/user/").substringBefore("/")
                else -> clean.substringAfterLast("/")
            }
        }
    }
}
