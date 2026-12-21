package com.openspotify.app.data.search

import android.content.SharedPreferences
import com.openspotify.app.data.db.DownloadedTrackEntity
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class DiscoveryCard(
    val id: String,
    val title: String,
    val query: String,
    val subtitle: String,
    val isPersonalized: Boolean = true
)

internal object DiscoveryPolicy {
    const val REFRESH_INTERVAL_MILLIS = 7L * 24 * 60 * 60 * 1000

    val DEFAULT_GENRES = listOf(
        "Pop",
        "Rock",
        "Hip-Hop",
        "Electronic",
        "Jazz",
        "Classical",
        "R&B",
        "Indie"
    )

    fun shouldRefresh(updatedAtMillis: Long?, nowMillis: Long): Boolean =
        updatedAtMillis == null || updatedAtMillis <= 0L || nowMillis - updatedAtMillis >= REFRESH_INTERVAL_MILLIS

    /**
     * Scores downloaded tracks by plays, likes and recency to build lightweight
     * discovery search prompts with zero network overhead.
     */
    fun buildPersonalizedCards(
        tracks: List<DownloadedTrackEntity>,
        favoriteIds: Set<String> = emptySet(),
        nowMillis: Long = System.currentTimeMillis(),
        maxCards: Int = 4
    ): List<DiscoveryCard> {
        if (tracks.isEmpty() || maxCards <= 0) return emptyList()

        val artistScores = mutableMapOf<String, Double>()
        val artistDisplay = mutableMapOf<String, String>()
        val genreScores = mutableMapOf<String, Double>()
        val genreDisplay = mutableMapOf<String, String>()

        tracks.forEach { track ->
            val recencyBoost = if (track.lastPlayedAt > 0L) {
                val ageDays = ((nowMillis - track.lastPlayedAt).coerceAtLeast(0L)) / (24.0 * 60 * 60 * 1000)
                when {
                    ageDays <= 3 -> 3.0
                    ageDays <= 14 -> 1.5
                    else -> 0.5
                }
            } else {
                0.0
            }
            val favBoost = if (track.favorite || track.id in favoriteIds) 4.0 else 0.0
            val score = 1.0 + track.playCount.coerceAtLeast(0) * 1.5 + favBoost + recencyBoost

            val cleanArtist = track.artist.trim()
            if (cleanArtist.isNotBlank() && !cleanArtist.equals("Unknown artist", ignoreCase = true)) {
                val key = cleanArtist.lowercase(Locale.ROOT)
                artistScores[key] = (artistScores[key] ?: 0.0) + score
                artistDisplay.putIfAbsent(key, cleanArtist)
            }

            val cleanGenre = track.genre.trim()
            if (cleanGenre.isNotBlank() && !cleanGenre.equals("Uncategorized", ignoreCase = true)) {
                val key = cleanGenre.lowercase(Locale.ROOT)
                genreScores[key] = (genreScores[key] ?: 0.0) + score
                genreDisplay.putIfAbsent(key, cleanGenre)
            }
        }

        val topArtists = artistScores.entries
            .sortedByDescending { it.value }
            .take(2)
            .map { (key, _) ->
                val name = artistDisplay.getValue(key)
                DiscoveryCard(
                    id = "artist:$key",
                    title = name,
                    query = "$name mix",
                    subtitle = "Because you play $name",
                    isPersonalized = true
                )
            }

        val topGenres = genreScores.entries
            .sortedByDescending { it.value }
            .take(2)
            .map { (key, _) ->
                val name = genreDisplay.getValue(key)
                DiscoveryCard(
                    id = "genre:$key",
                    title = "$name picks",
                    query = "$name discovery",
                    subtitle = "More in $name",
                    isPersonalized = true
                )
            }

        val cards = mutableListOf<DiscoveryCard>()
        val maxLen = maxOf(topArtists.size, topGenres.size)
        for (i in 0 until maxLen) {
            topArtists.getOrNull(i)?.let(cards::add)
            topGenres.getOrNull(i)?.let(cards::add)
        }
        return cards.take(maxCards)
    }

    fun resolveGenres(cachedGenres: List<String>, maxGenres: Int = 12): List<String> {
        val cleaned = cachedGenres
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.equals("All", ignoreCase = true) }
            .distinctBy { it.lowercase(Locale.ROOT) }
        return (if (cleaned.isNotEmpty()) cleaned else DEFAULT_GENRES).take(maxGenres)
    }
}

class DeezerGenreCache(private val preferences: SharedPreferences) {
    fun load(): Pair<Long, List<String>>? {
        val raw = preferences.getString(KEY, null) ?: return null
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val updatedAt = root.optLong("updatedAtMillis", 0L)
        val array = root.optJSONArray("genres") ?: JSONArray()
        val genres = buildList {
            for (i in 0 until array.length()) {
                val value = array.optString(i).trim()
                if (value.isNotBlank()) add(value)
            }
        }
        return if (genres.isNotEmpty()) updatedAt to genres else null
    }

    fun save(genres: List<String>, updatedAtMillis: Long = System.currentTimeMillis()) {
        val array = JSONArray()
        genres.forEach { array.put(it) }
        preferences.edit().putString(
            KEY,
            JSONObject()
                .put("updatedAtMillis", updatedAtMillis)
                .put("genres", array)
                .toString()
        ).apply()
    }

    private companion object {
        const val KEY = "deezer_genres_v1"
    }
}
