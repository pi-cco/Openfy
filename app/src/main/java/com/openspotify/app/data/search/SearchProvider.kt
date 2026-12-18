package com.openspotify.app.data.search

import com.openspotify.app.data.model.SearchCollection
import com.openspotify.app.data.model.SearchItem
import com.openspotify.app.data.model.Track

interface SearchProvider {
    suspend fun searchItems(query: String, limit: Int = 30): List<SearchItem>
    suspend fun search(query: String, limit: Int = 30): List<Track>
    suspend fun collections(query: String, limit: Int = 12): List<SearchCollection>
    suspend fun artistAlbums(artistName: String, limit: Int = 500): List<SearchCollection>
    suspend fun collectionTracks(item: SearchCollection, limit: Int = 200): List<Track>
    suspend fun resolve(track: Track): Track?
}
