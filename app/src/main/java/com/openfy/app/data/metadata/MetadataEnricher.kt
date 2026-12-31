package com.openfy.app.data.metadata

import com.openfy.app.data.model.Track
import com.openfy.app.util.optNullableString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class TrackMetadata(
    val artist: String? = null,
    val album: String? = null,
    val genre: String? = null,
    val artwork: String? = null,
    val durationSeconds: Long? = null
)

/**
 * Fills missing album/artist/genre/artwork from open metadata APIs.
 * iTunes is used first because it exposes a genre without an API key; Deezer is
 * the fallback. Existing values are never overwritten, only blanks and the
 * "Uncategorized"/"Unknown artist" placeholders.
 */
class MetadataEnricher {
    private val client = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .build()
    private val cache = ConcurrentHashMap<String, TrackMetadata>()
    private val artworkCache = ConcurrentHashMap<String, String>()

    /** Returns a large square artwork URL for the player, or null when unavailable. */
    suspend fun highResArtwork(track: Track): String? = withContext(Dispatchers.IO) {
        val key = "${norm(track.displayArtist)}|${norm(track.displayTitle)}"
        artworkCache[key]?.let { return@withContext it }
        cache[key]?.artwork?.takeIf { it.isNotBlank() }?.let {
            artworkCache[key] = it
            return@withContext it
        }
        val query = listOf(track.displayArtist, track.displayTitle)
            .filter { !isPlaceholder(it) }
            .joinToString(" ")
            .ifBlank { track.displayTitle }
        val artwork = safeCall { fromItunes(query, track).artwork }
            ?: safeCall { fromDeezer(query, track).artwork }
            ?: track.thumbnailUrl?.takeIf { it.isNotBlank() }
        if (!artwork.isNullOrBlank()) artworkCache[key] = artwork
        artwork?.takeIf { it.isNotBlank() }
    }

    suspend fun enrich(track: Track): Track = withContext(Dispatchers.IO) {
        if (!needsWork(track)) {
            return@withContext track
        }
        val meta = lookup(track)
        applyMetadata(track, meta)
    }

    internal fun applyMetadata(track: Track, meta: TrackMetadata): Track = track.copy(
        artist = keepOrFill(track.artist, meta.artist, "Unknown artist"),
        album = keepOrFill(track.album, meta.album, "Uncategorized"),
        genre = keepOrFill(track.genre, meta.genre, "Uncategorized"),
        thumbnailUrl = if (track.thumbnailUrl.isNullOrBlank()) meta.artwork else track.thumbnailUrl,
        durationSeconds = if (track.durationSeconds > 0) {
            track.durationSeconds
        } else {
            meta.durationSeconds ?: track.durationSeconds
        }
    )

    private suspend fun lookup(track: Track): TrackMetadata {
        val key = "${norm(track.displayArtist)}|${norm(track.displayTitle)}"
        cache[key]?.let { return it }
        val query = listOf(track.displayArtist, track.displayTitle)
            .filter { !isPlaceholder(it) }
            .joinToString(" ")
            .ifBlank { track.displayTitle }
        val result = safeCall { fromItunes(query, track) }
            ?.takeIf { it.hasUsefulData() }
            ?: safeCall { fromDeezer(query, track) }
            ?: TrackMetadata()
        cache[key] = result
        return result
    }

    private suspend fun fromItunes(query: String, track: Track): TrackMetadata {
        val url = "https://itunes.apple.com/search?term=${encoded(query)}&entity=song&limit=5&country=US"
        return parseItunesMetadata(get(url), track.displayTitle, track.displayArtist)
    }

    internal fun parseItunesMetadata(json: String, sourceTitle: String, sourceArtist: String): TrackMetadata {
        val root = parseRoot(json) ?: return TrackMetadata()
        val results = root.optJSONArray("results") ?: return TrackMetadata()
        val item = matchingItem(results, sourceTitle, sourceArtist, "trackName") {
            it.optNullableString("artistName")
        } ?: return TrackMetadata()
        val artwork = item.optNullableString("artworkUrl100")
            ?.replace("100x100bb", "600x600bb")
        val durationMs = item.optPositiveLong("trackTimeMillis")
        return TrackMetadata(
            artist = item.optNullableString("artistName"),
            album = item.optNullableString("collectionName"),
            genre = item.optNullableString("primaryGenreName"),
            artwork = artwork,
            durationSeconds = durationMs?.let { (it / 1000L).takeIf { seconds -> seconds > 0L } }
        )
    }

    private suspend fun fromDeezer(query: String, track: Track): TrackMetadata {
        val url = "https://api.deezer.com/search?q=${encoded(query)}&limit=5"
        val root = parseRoot(get(url)) ?: return TrackMetadata()
        val item = selectBestDeezerItem(root, track.displayTitle, track.displayArtist)
            ?: return TrackMetadata()
        val metadata = deezerMetadataFromItem(item)
        if (!metadata.genre.isNullOrBlank()) return metadata
        val albumId = item.optJSONObject("album")?.optNullableString("id") ?: return metadata
        val genre = safeCall {
            val albumRoot = parseRoot(get("https://api.deezer.com/album/$albumId"))
            albumRoot?.optJSONObject("genres")?.optJSONArray("data")
                ?.optJSONObject(0)?.optNullableString("name")
        }
        return if (genre.isNullOrBlank()) metadata else metadata.copy(genre = genre)
    }

    internal fun parseDeezerMetadata(json: String, sourceTitle: String, sourceArtist: String): TrackMetadata {
        val root = parseRoot(json) ?: return TrackMetadata()
        val item = selectBestDeezerItem(root, sourceTitle, sourceArtist) ?: return TrackMetadata()
        return deezerMetadataFromItem(item)
    }

    private fun selectBestDeezerItem(root: JSONObject, sourceTitle: String, sourceArtist: String): JSONObject? {
        val data = root.optJSONArray("data") ?: return null
        return matchingItem(data, sourceTitle, sourceArtist, "title") {
            it.optJSONObject("artist")?.optNullableString("name")
        }
    }

    private fun deezerMetadataFromItem(item: JSONObject): TrackMetadata {
        val album = item.optJSONObject("album")
        val genre = album?.optJSONObject("genres")?.optJSONArray("data")
            ?.optJSONObject(0)?.optNullableString("name")
        return TrackMetadata(
            artist = item.optJSONObject("artist")?.optNullableString("name"),
            album = album?.optNullableString("title"),
            genre = genre,
            artwork = album?.optNullableString("cover_xl")
                ?: album?.optNullableString("cover_big"),
            durationSeconds = item.optPositiveLong("duration")
        )
    }

    private fun parseRoot(json: String): JSONObject? {
        if (json.isBlank()) return null
        return try {
            JSONObject(json)
        } catch (_: Exception) {
            null
        }
    }

    private fun JSONObject.optPositiveLong(key: String): Long? {
        if (!has(key) || isNull(key)) return null
        val value = when (val raw = opt(key)) {
            is Number -> raw.toLong()
            is String -> raw.trim().toLongOrNull()
            else -> null
        } ?: return null
        return value.takeIf { it > 0L }
    }

    private suspend fun get(url: String): String {
        val request = Request.Builder().url(url).header("User-Agent", "Openfy/1.0").build()
        val call = client.newCall(request)
        val handle = currentCoroutineContext()[Job]?.invokeOnCompletion { call.cancel() }
        return try {
            call.execute().use { response ->
                if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
                response.body?.string().orEmpty()
            }
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive()
            throw e
        } finally {
            handle?.dispose()
        }
    }

    private inline fun <T> safeCall(block: () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private fun matchingItem(
        items: JSONArray,
        sourceTitle: String,
        sourceArtist: String,
        titleField: String,
        artistOf: (JSONObject) -> String?
    ): JSONObject? {
        val title = norm(sourceTitle)
        if (title.isEmpty()) return null
        val artist = sourceArtist.takeUnless(::isPlaceholder)?.let(::norm)
        var match: JSONObject? = null
        var matchedArtist: String? = null
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            if (norm(item.optNullableString(titleField).orEmpty()) != title) continue
            val credit = artistOf(item)?.takeUnless(::isPlaceholder)?.let(::norm) ?: continue
            if (credit.isEmpty() || (artist != null && credit != artist)) continue
            // Without a known artist, a shared song title is ambiguous.
            if (matchedArtist != null && credit != matchedArtist) return null
            matchedArtist = credit
            if (match == null) match = item
        }
        return match
    }

    private fun norm(value: String): String = value.lowercase(Locale.ROOT)
        .replace(Regex("""[^\p{L}\p{M}\p{N}]+"""), " ")
        .trim()

    private fun encoded(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun needsWork(track: Track): Boolean =
        isPlaceholder(track.artist) || isPlaceholder(track.album) || isPlaceholder(track.genre) ||
            track.thumbnailUrl.isNullOrBlank() || track.durationSeconds <= 0L

    private fun isPlaceholder(value: String?): Boolean {
        if (value.isNullOrBlank()) return true
        return value.equals("Unknown artist", true) || value.equals("Uncategorized", true)
    }

    private fun keepOrFill(current: String?, candidate: String?, placeholder: String): String {
        if (!isPlaceholder(current)) return current!!
        return candidate?.takeIf { it.isNotBlank() } ?: placeholder
    }

    private fun TrackMetadata.hasUsefulData(): Boolean =
        !artist.isNullOrBlank() || !album.isNullOrBlank() || !genre.isNullOrBlank() ||
            !artwork.isNullOrBlank() || (durationSeconds != null && durationSeconds > 0L)
}
