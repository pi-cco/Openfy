package com.openspotify.app.data.search

import com.openspotify.app.data.model.CollectionKind
import com.openspotify.app.data.model.SearchCollection
import com.openspotify.app.data.model.SearchItem
import com.openspotify.app.data.model.SearchItemKind
import com.openspotify.app.data.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem

class YouTubeSearchProvider : SearchProvider {
    init {
        NewPipe.init(NewPipeDownloader())
    }

    override suspend fun searchItems(query: String, limit: Int): List<SearchItem> {
        val tracks = runCatching { search(query, limit) }.getOrDefault(emptyList())
        val collections = runCatching { collections(query, limit) }.getOrDefault(emptyList())
        return tracks.map { track ->
            SearchItem(
                id = track.id,
                kind = SearchItemKind.SONG,
                title = track.displayTitle,
                subtitle = track.displayArtist,
                thumbnailUrl = track.thumbnailUrl,
                durationSeconds = track.durationSeconds,
                track = track,
                publishedTime = null
            )
        } + collections.map { collection ->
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
    }

    override suspend fun search(query: String, limit: Int): List<Track> = withContext(Dispatchers.IO) {
        val service = ServiceList.YouTube
        val handler = service.getSearchQHFactory().fromQuery(query, listOf("all"), "")
        val info = SearchInfo.getInfo(service, handler)
        val items = info.relatedItems.orEmpty()
        items.filterIsInstance<StreamInfoItem>().take(limit).map { it.toTrack() }
    }

    override suspend fun collections(query: String, limit: Int): List<SearchCollection> = withContext(Dispatchers.IO) {
        val service = ServiceList.YouTube
        val handler = service.getSearchQHFactory().fromQuery(query, listOf("all"), "")
        val items = SearchInfo.getInfo(service, handler).relatedItems.orEmpty()
        val result = mutableListOf<SearchCollection>()
        for (item in items) {
            when (item) {
                is org.schabi.newpipe.extractor.playlist.PlaylistInfoItem -> {
                    val title = item.name
                    result.add(
                        SearchCollection(
                            id = item.url.substringAfter("list=", item.url).substringBefore("&"),
                            title = title,
                            subtitle = item.uploaderName.orEmpty(),
                            kind = if (title.contains("album", true)) CollectionKind.ALBUM else CollectionKind.PLAYLIST,
                            thumbnailUrl = item.thumbnails.firstOrNull()?.url,
                            sourceUrl = item.url
                        )
                    )
                }
                is org.schabi.newpipe.extractor.channel.ChannelInfoItem -> {
                    result.add(
                        SearchCollection(
                            id = item.url.substringAfter("/channel/").substringAfter("/@").substringBefore("/"),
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

    override suspend fun collectionTracks(item: SearchCollection, limit: Int): List<Track> = withContext(Dispatchers.IO) {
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
                    page = more.nextPage.takeIf { more.items.isNotEmpty() }
                }
            }
            CollectionKind.ARTIST -> {
                val extractor = service.getChannelTabExtractorFromId(item.id, ChannelTabs.VIDEOS)
                val info = ChannelTabInfo.getInfo(extractor)
                all.addAll(info.relatedItems.orEmpty().filterIsInstance<StreamInfoItem>())
                var page: Page? = info.nextPage
                val handler = extractor.linkHandler as ListLinkHandler
                while (page != null && all.size < limit) {
                    val more = ChannelTabInfo.getMoreItems(service, handler, page)
                    all.addAll(more.items.filterIsInstance<StreamInfoItem>())
                    page = more.nextPage.takeIf { more.items.isNotEmpty() }
                }
            }
        }
        all.distinctBy { it.url }.take(limit).map { it.toTrack() }
    }

    override suspend fun resolve(track: Track): Track? = withContext(Dispatchers.IO) {
        val url = track.sourceUrl ?: return@withContext null
        val info = StreamInfo.getInfo(ServiceList.YouTube, url)
        val (title, artist) = TrackTitleParser.parse(info.name)
        track.copy(
            title = title,
            artist = artist.ifBlank { info.uploaderName.orEmpty() },
            durationSeconds = info.duration,
            thumbnailUrl = info.thumbnails.firstOrNull()?.url
        )
    }

    private fun StreamInfoItem.toTrack(): Track {
        val (title, artist) = TrackTitleParser.parse(name)
        return Track(
            id = url.substringAfter("v=", url).substringBefore("&"),
            title = title,
            artist = artist.ifBlank { uploaderName.orEmpty() },
            durationSeconds = duration,
            thumbnailUrl = thumbnails.firstOrNull()?.url,
            sourceUrl = url
        )
    }
}
