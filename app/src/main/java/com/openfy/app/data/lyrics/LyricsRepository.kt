package com.openfy.app.data.lyrics

import com.openfy.app.data.model.LyricLine
import com.openfy.app.data.model.Track
import com.openfy.app.util.optNullableString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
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
    private val cacheStore: LyricsStore? = null,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val requestExecutor: ((Request) -> String?)? = null
) {
    private val client = OkHttpClient.Builder()
        .callTimeout(12, TimeUnit.SECONDS)
        .build()
    private val cache = ConcurrentHashMap<String, LyricsData>()
    private val missing = ConcurrentHashMap.newKeySet<String>()

    suspend fun fetch(
        track: Track,
        forceRefresh: Boolean = false,
        allowNetwork: Boolean = true
    ): Result<LyricsData> = withContext(Dispatchers.IO) {
        val key = cacheKey(track)

        if (!forceRefresh) {
            cache[key]?.let { return@withContext Result.success(it) }
            if (key in missing) return@withContext Result.success(LyricsData(emptyList(), false))
            val persisted = cacheStore?.load(key)
            if (persisted != null && cacheStore?.shouldRefresh(persisted, nowMillis(), force = false) == false) {
                if (persisted.missing || persisted.data.lines.isEmpty()) {
                    missing += key
                    return@withContext Result.success(LyricsData(emptyList(), false))
                }
                cache[key] = persisted.data
                return@withContext Result.success(persisted.data)
            }
        }

        if (!allowNetwork) {
            val persisted = cacheStore?.load(key)
            if (persisted != null && persisted.data.lines.isNotEmpty()) {
                cache[key] = persisted.data
                return@withContext Result.success(persisted.data)
            }
            if (persisted != null) {
                missing += key
                return@withContext Result.success(LyricsData(emptyList(), false))
            }
            return@withContext Result.failure(IllegalStateException("Lyrics not saved for offline yet"))
        }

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
                .addHeader("User-Agent", "Openfy/0.1")
                .get()
                .build()

            val exact = execute(request)
            val json = exact?.let { runCatching { JSONObject(it) }.getOrNull() }
            val chosen = json?.takeIf {
                it.optNullableString("syncedLyrics") != null || it.optNullableString("plainLyrics") != null
            } ?: search(track)
            val data = chosen?.let(::toLyricsData) ?: LyricsData(emptyList(), false)
            if (data.lines.isNotEmpty()) {
                cache[key] = data
                missing -= key
                cacheStore?.save(key, LyricsCacheSnapshot(updatedAtMillis = nowMillis(), data = data, missing = false))
            } else {
                missing += key
                cacheStore?.save(key, LyricsCacheSnapshot(updatedAtMillis = nowMillis(), data = LyricsData(emptyList(), false), missing = true))
            }
            Result.success(data)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            val persisted = cacheStore?.load(key)
            if (persisted != null && persisted.data.lines.isNotEmpty()) {
                cache[key] = persisted.data
                missing -= key
                return@withContext Result.success(persisted.data)
            }
            Result.failure(e)
        }
    }

    private fun cacheKey(track: Track): String = listOf(
        track.displayTitle.trim().lowercase(Locale.ROOT),
        track.displayArtist.trim().lowercase(Locale.ROOT),
        track.durationSeconds.toString()
    ).joinToString("|")

    private suspend fun execute(request: Request): String? {
        requestExecutor?.let { return it(request) }
        val call = client.newCall(request)
        val handle = currentCoroutineContext()[Job]?.invokeOnCompletion { call.cancel() }
        return try {
            call.execute().use { response ->
                if (!response.isSuccessful) null else response.body?.string()
            }
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive()
            throw e
        } finally {
            handle?.dispose()
        }
    }

    /** LRCLIB get needs an exact duration match; search recovers near matches. */
    private suspend fun search(track: Track): JSONObject? {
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
            .addHeader("User-Agent", "Openfy/0.1")
            .get()
            .build()
        val body = execute(request) ?: return null
        val results = runCatching { org.json.JSONArray(body) }.getOrNull() ?: return null
        var best: JSONObject? = null
        var bestScore = -1.0
        for (i in 0 until results.length()) {
            val item = results.optJSONObject(i) ?: continue
            val synced = item.optNullableString("syncedLyrics")
            val plain = item.optNullableString("plainLyrics")
            if (synced == null && plain == null) continue
            val duration = item.optDouble("duration", -1.0)
            val durationScore = if (track.durationSeconds > 0 && duration > 0) {
                1.0 - minOf(1.0, kotlin.math.abs(duration - track.durationSeconds) / 30.0)
            } else {
                0.5
            }
            val score = similarity(track.displayTitle, item.optNullableString("trackName").orEmpty()) +
                similarity(track.displayArtist, item.optNullableString("artistName").orEmpty()) + durationScore
            if (score > bestScore) {
                bestScore = score
                best = item
            }
        }
        return best?.takeIf { bestScore >= 1.2 }
    }

    private fun toLyricsData(json: JSONObject): LyricsData {
        val synced = json.optNullableString("syncedLyrics")
        val plain = json.optNullableString("plainLyrics")
        return when {
            synced != null -> {
                val parsed = LrcParser.parseLrc(synced)
                when {
                    parsed.isNotEmpty() -> LyricsData(parsed, true)
                    plain != null -> LyricsData(LrcParser.parsePlain(plain), false)
                    else -> LyricsData(emptyList(), false)
                }
            }
            plain != null -> LyricsData(LrcParser.parsePlain(plain), false)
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

    private fun norm(value: String): String = value.lowercase(Locale.ROOT)
        .replace(Regex("[^a-z0-9 ]"), " ")
        .replace("\\s+".toRegex(), " ")
        .trim()
}







