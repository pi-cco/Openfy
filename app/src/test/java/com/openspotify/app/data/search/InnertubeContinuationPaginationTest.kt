package com.openspotify.app.data.search

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test

class InnertubeContinuationPaginationTest {
    @Test
    fun artistAlbumSearchCollectsEveryPageUntilThereIsNoContinuation() = runBlocking {
        val requestedTokens = mutableListOf<String>()

        val items = InnertubeContinuationPagination.collect(
            initialItems = listOf("album-1"),
            continuationToken = "page-2",
            limit = 10
        ) { token ->
            requestedTokens += token
            when (token) {
                "page-2" -> InnertubeContinuationPage(listOf("album-2"), "page-3")
                "page-3" -> InnertubeContinuationPage(listOf("album-3"), null)
                else -> error("Unexpected continuation token $token")
            }
        }

        assertEquals(listOf("album-1", "album-2", "album-3"), items)
        assertEquals(listOf("page-2", "page-3"), requestedTokens)
    }

    @Test
    fun continuationPaginationStopsOnRepeatedTokensAndHonorsLimit() = runBlocking {
        val requestedTokens = mutableListOf<String>()
        val items = InnertubeContinuationPagination.collect(
            initialItems = listOf("album-1"),
            continuationToken = "page-2",
            limit = 2
        ) { token ->
            requestedTokens += token
            InnertubeContinuationPage(listOf("album-2", "album-3"), "page-2")
        }

        assertEquals(listOf("album-1", "album-2"), items)
        assertEquals(listOf("page-2"), requestedTokens)
    }

    @Test
    fun musicSearchParserReadsAlbumRowsAndContinuationFromDifferentResponseShapes() {
        val initial = JSONObject()
            .put(
                "contents",
                JSONObject().put(
                    "sectionListRenderer",
                    JSONObject()
                        .put(
                            "contents",
                            JSONArray().put(
                                JSONObject().put(
                                    "musicResponsiveListItemRenderer",
                                    JSONObject().put("title", JSONObject().put("text", "First album"))
                                )
                            )
                        )
                        .put(
                            "continuations",
                            JSONArray().put(
                                JSONObject().put(
                                    "nextContinuationData",
                                    JSONObject().put("continuation", "next-page")
                                )
                            )
                        )
                )
            )
        val continuation = JSONObject()
            .put(
                "onResponseReceivedCommands",
                JSONArray().put(
                    JSONObject().put(
                        "appendContinuationItemsAction",
                        JSONObject().put(
                            "continuationItems",
                            JSONArray()
                                .put(
                                    JSONObject().put(
                                        "musicResponsiveListItemRenderer",
                                        JSONObject().put("title", JSONObject().put("text", "Second album"))
                                    )
                                )
                                .put(
                                    JSONObject().put(
                                        "continuationItemRenderer",
                                        JSONObject().put(
                                            "continuationEndpoint",
                                            JSONObject().put(
                                                "continuationCommand",
                                                JSONObject().put("token", "last-page")
                                            )
                                        )
                                    )
                                )
                        )
                    )
                )
            )

        assertEquals(
            listOf("First album"),
            InnertubeMusicSearchParser.items(initial).map { it.getJSONObject("title").getString("text") }
        )
        assertEquals("next-page", InnertubeMusicSearchParser.continuationToken(initial))
        assertEquals(
            listOf("Second album"),
            InnertubeMusicSearchParser.items(continuation).map { it.getJSONObject("title").getString("text") }
        )
        assertEquals("last-page", InnertubeMusicSearchParser.continuationToken(continuation))
    }

    @Test
    fun musicArtistBrowseParserReadsAlbumShelfRowsAndTheirContinuation() {
        val artistPage = JSONObject()
            .put(
                "contents",
                JSONObject().put(
                    "musicCarouselShelfRenderer",
                    JSONObject()
                        .put(
                            "header",
                            JSONObject().put(
                                "musicCarouselShelfBasicHeaderRenderer",
                                JSONObject().put(
                                    "title",
                                    JSONObject().put("simpleText", "Albums")
                                )
                            )
                        )
                        .put(
                            "contents",
                            JSONArray()
                                .put(
                                    JSONObject().put(
                                        "musicTwoRowItemRenderer",
                                        JSONObject()
                                            .put(
                                                "title",
                                                JSONObject()
                                                    .put(
                                                        "runs",
                                                        JSONArray().put(JSONObject().put("text", "Studio album"))
                                                    )
                                                    .put(
                                                        "navigationEndpoint",
                                                        JSONObject().put(
                                                            "browseEndpoint",
                                                            JSONObject().put("browseId", "OLAKstudio")
                                                        )
                                                    )
                                            )
                                            .put(
                                                "overlay",
                                                JSONObject().put(
                                                    "musicItemThumbnailOverlayRenderer",
                                                    JSONObject().put(
                                                        "content",
                                                        JSONObject().put(
                                                            "musicPlayButtonRenderer",
                                                            JSONObject().put(
                                                                "playNavigationEndpoint",
                                                                JSONObject().put(
                                                                    "watchPlaylistEndpoint",
                                                                    JSONObject().put("playlistId", "OLAKplaylist")
                                                                )
                                                            )
                                                        )
                                                    )
                                                )
                                            )
                                            .put(
                                                "thumbnailRenderer",
                                                JSONObject().put(
                                                    "musicThumbnailRenderer",
                                                    JSONObject().put(
                                                        "thumbnail",
                                                        JSONObject().put(
                                                            "thumbnails",
                                                            JSONArray()
                                                                .put(JSONObject().put("url", "small.jpg"))
                                                                .put(JSONObject().put("url", "large.jpg"))
                                                        )
                                                    )
                                                )
                                            )
                                    )
                                )
                                .put(
                                    JSONObject().put(
                                        "musicTwoRowItemRenderer",
                                        JSONObject().put(
                                            "title",
                                            JSONObject().put("simpleText", "Live album")
                                        )
                                    )
                                )
                        )
                        .put(
                            "continuations",
                            JSONArray().put(
                                JSONObject().put(
                                    "nextContinuationData",
                                    JSONObject().put("continuation", "more-albums")
                                )
                            )
                        )
                )
            )

        assertEquals(
            listOf("Studio album", "Live album"),
            InnertubeMusicSearchParser.albumItems(artistPage).map { album ->
                val title = album.getJSONObject("title")
                title.optJSONArray("runs")
                    ?.optJSONObject(0)
                    ?.optString("text")
                    ?: title.optString("simpleText")
            }
        )
        assertEquals("more-albums", InnertubeMusicSearchParser.continuationToken(artistPage))

        val album = InnertubeMusicSearchParser.album(
            InnertubeMusicSearchParser.albumItems(artistPage).first(),
            "Example Artist"
        )
        assertEquals("OLAKplaylist", album?.id)
        assertEquals("Studio album", album?.title)
        assertEquals("Example Artist", album?.subtitle)
        assertEquals("large.jpg", album?.thumbnailUrl)
        assertEquals("https://www.youtube.com/playlist?list=OLAKplaylist", album?.sourceUrl)
    }
}
