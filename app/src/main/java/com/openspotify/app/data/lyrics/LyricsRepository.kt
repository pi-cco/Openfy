package com.openspotify.app.data.lyrics

import com.openspotify.app.data.model.LyricLine
import com.openspotify.app.data.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class LyricsData(
    val lines: List<LyricLine>,
    val timed: Boolean
)

/** Fetches synced lyrics from the open LRCLIB API. No API key or login needed. */
class LyricsRepository {
    private val client = OkHttpClient.Builder()
        .callTimeout(12, TimeUnit.SECONDS)
        .build()
    private val cache = ConcurrentHashMap<String, LyricsData>()
    private val missing = ConcurrentHashMap.newKeySet<String>()

    suspend fun fetch(track: Track): Result<LyricsData> = withContext(Dispatchers.IO) {
        val key = listOf(
            track.displayTitle.trim().lowercase(),
            track.displayArtist.trim().lowercase(),
            track.durationSeconds.toString()
        ).joinToString("|")

        cache[key]?.let { return@withContext Result.success(it) }
        if (key in missing) return@withContext Result.success(LyricsData(emptyList(), false))

        try {
            val url = HttpUrl.Builder()
                .scheme("https")
                .host("lrclib.net")
                .addPathSegment("api")
                .addPathSegment("get")
                .addQueryParameter("track_name", track.displayTitle)
                .addQueryParameter("artist_name", track.displayArtist)
                .apply {
                    if (track.durationSeconds > 0) {
                        addQueryParameter("duration", track.durationSeconds.toString())
                    }
                }
                .build()
            val request = Request.Builder()
                .url(url)
                .addHeader("User-Agent", "OpenSpotify/0.1")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("Lyrics HTTP ${response.code}")
                }
                val body = response.body?.string().orEmpty()
                val json = runCatching { JSONObject(body) }.getOrNull()
                    ?: throw IllegalStateException("Invalid lyrics response")
                val synced = json.optString("syncedLyrics").orEmpty()
                val plain = json.optString("plainLyrics").orEmpty()
                val data = when {
                    synced.isNotBlank() -> LyricsData(parseLrc(synced), true)
                    plain.isNotBlank() -> LyricsData(parsePlain(plain), false)
                    else -> LyricsData(emptyList(), false)
                }
                if (data.lines.isNotEmpty()) cache[key] = data else missing += key
                Result.success(data)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseLrc(raw: String): List<LyricLine> {
        val lines = mutableListOf<LyricLine>()
        raw.lineSequence().forEach lineLoop@{ source ->
            val tags = TAG.findAll(source).toList()
            if (tags.isEmpty()) return@lineLoop
            val text = TAG.replace(source, "").trim()
            if (text.isBlank()) return@lineLoop
            tags.forEach tagLoop@{ tag ->
                val minutes = tag.groupValues[1].toLongOrNull() ?: return@tagLoop
                val seconds = tag.groupValues[2].toLongOrNull() ?: return@tagLoop
                val fraction = tag.groupValues[3].ifBlank { "0" }.padEnd(3, '0').take(3).toLongOrNull() ?: 0
                lines += LyricLine(minutes * 60_000 + seconds * 1_000 + fraction, text)
            }
        }
        return lines.sortedBy { it.timeMs }
    }

    private fun parsePlain(raw: String): List<LyricLine> =
        raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .map { LyricLine(0L, it) }
            .toList()

    private companion object {
        val TAG = Regex("\\[(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?\\]")
    }
}
