package com.openspotify.app.data.artist

import com.openspotify.app.data.model.CollectionKind
import com.openspotify.app.data.model.SearchCollection
import java.util.Locale

object ArtistArtworkPolicy {
    fun selectImageUrl(artistName: String, collections: List<SearchCollection>): String? {
        val artistCollections = collections.filter {
            it.kind == CollectionKind.ARTIST && !it.thumbnailUrl.isNullOrBlank()
        }
        val normalizedName = normalize(artistName)
        return artistCollections.firstOrNull { normalize(it.title) == normalizedName }?.thumbnailUrl
            ?: artistCollections.singleOrNull()?.thumbnailUrl
    }

    private fun normalize(name: String): String =
        name.trim()
            .replace(Regex("""\s*-\s*topic$""", RegexOption.IGNORE_CASE), "")
            .lowercase(Locale.ROOT)
}
