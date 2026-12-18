package com.openspotify.app.data.lyrics

import com.openspotify.app.data.model.LyricLine
import com.openspotify.app.data.model.Track
import kotlinx.coroutines.CancellationException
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

object LrcParser {
    private val TAG = Regex("\\[(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?\\]")

    fun parseLrc(raw: String): List<LyricLine> {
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

    fun parsePlain(raw: String): List<LyricLine> =
        raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .map { LyricLine(0L, it) }
            .toList()

    fun activeLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty() || positionMs < 0L) return -1
        return lines.indexOfLast { it.timeMs <= positionMs }
    }
}

/** Fetches synced lyrics from the open LRCLIB API. No API key or login needed. */
class LyricsRepository(
    private val requestExecutor: ((Request) -> String?)? = null
) {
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

            val exact = execute(request)
            val json = exact?.let { runCatching { JSONObject(it) }.getOrNull() }
            val chosen = json?.takeIf { it.optString("syncedLyrics").isNotBlank() || it.optString("plainLyrics").isNotBlank() }
                ?: search(track)
            val data = chosen?.let(::toLyricsData) ?: LyricsData(emptyList(), false)
            if (data.lines.isNotEmpty()) cache[key] = data else missing += key
            Result.success(data)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun execute(request: Request): String? {
        requestExecutor?.let { return it(request) }
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) null else response.body?.string()
        }
    }

    /** LRCLIB get needs an exact duration match; search recovers near matches. */
    private fun search(track: Track): JSONObject? {
        val url = HttpUrl.Builder()
            .scheme("https")
            .host("lrclib.net")
            .addPathSegment("api")
            .addPathSegment("search")
            .addQueryParameter("track_name", track.displayTitle)
            .addQueryParameter("artist_name", track.displayArtist)
            .build()
        val request = Request.Builder()
            .url(url)
            .addHeader("User-Agent", "OpenSpotify/0.1")
            .get()
            .build()
        val body = execute(request) ?: return null
        val results = runCatching { org.json.JSONArray(body) }.getOrNull() ?: return null
        var best: JSONObject? = null
        var bestScore = -1.0
        for (i in 0 until results.length()) {
            val item = results.optJSONObject(i) ?: continue
            val synced = item.optString("syncedLyrics").orEmpty()
            val plain = item.optString("plainLyrics").orEmpty()
            if (synced.isBlank() && plain.isBlank()) continue
            val duration = item.optDouble("duration", -1.0)
            val durationScore = if (track.durationSeconds > 0 && duration > 0) {
                1.0 - minOf(1.0, kotlin.math.abs(duration - track.durationSeconds) / 30.0)
            } else {
                0.5
            }
            val score = similarity(track.displayTitle, item.optString("trackName")) +
                similarity(track.displayArtist, item.optString("artistName")) + durationScore
            if (score > bestScore) {
                bestScore = score
                best = item
            }
        }
        return best?.takeIf { bestScore >= 1.2 }
    }

    private fun toLyricsData(json: JSONObject): LyricsData {
        val synced = json.optString("syncedLyrics").orEmpty()
        val plain = json.optString("plainLyrics").orEmpty()
        return when {
            synced.isNotBlank() -> LyricsData(LrcParser.parseLrc(synced), true)
            plain.isNotBlank() -> LyricsData(LrcParser.parsePlain(plain), false)
            else -> LyricsData(emptyList(), false)
        }
    }

    private fun similarity(left: String, right: String): Double {
        val a = norm(left)
        val b = norm(right)
        if (a.isBlank() || b.isBlank()) return 0.0
        if (a == b) return 2.0
        val wordsA = a.split(' ').toSet()
        val wordsB = b.split(' ').toSet()
        val overlap = wordsA.intersect(wordsB).size.toDouble()
        return overlap / maxOf(1, minOf(wordsA.size, wordsB.size))
    }

    private fun norm(value: String): String = value.lowercase()
        .replace(Regex("[^a-z0-9 ]"), " ")
        .replace("\\s+".toRegex(), " ")
        .trim()
}
