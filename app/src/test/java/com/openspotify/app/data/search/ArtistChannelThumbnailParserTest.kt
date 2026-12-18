package com.openspotify.app.data.search

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class ArtistChannelThumbnailParserTest {
    @Test
    fun artistChannelThumbnailObjectProvidesItsImageUrl() {
        val channelRenderer = JSONObject(
            """{"thumbnail":{"thumbnails":[{"url":"https://yt3.googleusercontent.com/artist=s88"}]}}"""
        )

        assertEquals(
            "https://yt3.googleusercontent.com/artist=s512",
            ArtistChannelThumbnailParser.thumbnailUrl(channelRenderer)
        )
    }

    @Test
    fun artistChannelThumbnailRequestsHigherResolutionWithoutDroppingCropParameters() {
        val channelRenderer = JSONObject(
            """{"thumbnail":{"thumbnails":[{"url":"https://yt3.googleusercontent.com/artist=s88-c-k-c0x00ffffff-no-rj"}]}}"""
        )

        assertEquals(
            "https://yt3.googleusercontent.com/artist=s512-c-k-c0x00ffffff-no-rj",
            ArtistChannelThumbnailParser.thumbnailUrl(channelRenderer)
        )
    }

    @Test
    fun artistChannelThumbnailRequestsHigherResolutionForWidthAndHeightUrls() {
        val channelRenderer = JSONObject(
            """{"thumbnail":{"thumbnails":[{"url":"https://lh3.googleusercontent.com/artist=w88-h88-p-k-no-nu"}]}}"""
        )

        assertEquals(
            "https://lh3.googleusercontent.com/artist=w512-h512-p-k-no-nu",
            ArtistChannelThumbnailParser.thumbnailUrl(channelRenderer)
        )
    }
}
