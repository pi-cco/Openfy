package com.openspotify.app.data.convert

import com.openspotify.app.util.optNullableString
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
import java.util.concurrent.TimeUnit

/**
 * Public Invidious JSON API. This is an undocumented community API that returns
 * YouTube's signed direct stream URLs, so no official key is needed.
 *
 * In addition to audio-only formats it exposes progressive MP4 streams, which
 * the app downloads and converts to MP3 locally when every online converter fails.
 */
class InvidiousAudioProvider(
    override val name: String,
    private val baseUrl: String
) : ConvertProvider {
    private val client = OkHttpClient.Builder().callTimeout(35, TimeUnit.SECONDS).build()

    override suspend fun resolveMp3(sourceUrl: String): Mp3Result = withContext(Dispatchers.IO) {
        resolveAudio(sourceUrl)
    }

    suspend fun resolveAudio(sourceUrl: String): Mp3Result = withContext(Dispatchers.IO) {
        val formats = videoFormats(sourceUrl, "adaptiveFormats")
        val best = (0 until formats.length())
            .mapNotNull { formats.optJSONObject(it) }
            .filter { format ->
                format.optNullableString("type")?.startsWith("audio/") == true &&
                    format.optNullableString("url")?.startsWith("http") == true
            }
            .maxByOrNull { it.optLong("bitrate") }
            ?: throw ConvertException("$name: no audio stream in response")

        val mime = best.optNullableString("type").orEmpty().substringBefore(';').trim()
        val extension = when {
            mime.contains("mpeg") -> "mp3"
            mime.contains("mp4") -> "m4a"
            mime.contains("webm") -> "webm"
            mime.contains("ogg") -> "ogg"
            else -> "m4a"
        }
        Mp3Result(proxy(best.optNullableString("url").orEmpty()), extension)
    }

    /**
     * Returns a proxied progressive MP4 URL. The instance signs Google video
     * URLs for its own IP, so the host is rewritten to the instance and
     * local=true makes it proxy the bytes to the app.
     */
    suspend fun resolveProgressiveMp4(sourceUrl: String): Mp3Result = withContext(Dispatchers.IO) {
        val formats = videoFormats(sourceUrl, "formatStreams")
        val candidates = (0 until formats.length())
            .mapNotNull { formats.optJSONObject(it) }
            .filter { format ->
                format.optNullableString("type")?.startsWith("video/mp4") == true &&
                    format.optNullableString("url")?.startsWith("http") == true
            }
        if (candidates.isEmpty()) throw ConvertException("$name: no progressive MP4 stream")
        // Prefer the smallest muxed file; audio quality after conversion is set by FFmpeg.
        val best = candidates.minByOrNull { it.optLong("clen", Long.MAX_VALUE) }
            ?: candidates.first()
        Mp3Result(proxy(best.optNullableString("url").orEmpty()), "mp4")
    }

    private fun videoId(sourceUrl: String): String =
        Regex("""(?:v=|youtu\.be/|/embed/|/shorts/)([A-Za-z0-9_-]{11})""")
            .find(sourceUrl)
            ?.groupValues
            ?.get(1)
            ?: sourceUrl.takeIf { it.length == 11 }
            ?: throw ConvertException("$name: invalid YouTube URL")

    private suspend fun videoFormats(sourceUrl: String, field: String): JSONArray {
        val id = videoId(sourceUrl)
        val request = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/v1/videos/$id")
            .addHeader("Accept", "application/json")
            .addHeader("User-Agent", "OpenSpotify/1.0")
            .get()
            .build()
        val call = client.newCall(request)
        val handle = currentCoroutineContext()[Job]?.invokeOnCompletion { call.cancel() }
        return try {
            call.execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) throw ConvertException("$name HTTP ${response.code}: ${text.take(160)}")
                runCatching { JSONObject(text).optJSONArray(field) }
                    .getOrDefault(JSONArray())
                    ?: JSONArray()
            }
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive()
            throw e
        } finally {
            handle?.dispose()
        }
    }

    private fun proxy(url: String): String {
        val base = baseUrl.trimEnd('/')
        val proxied = Regex("""^https?://[^/]+""").replace(url, base)
        return if (proxied.contains("local=")) {
            proxied
        } else if (proxied.contains('?')) {
            "$proxied&local=true"
        } else {
            "$proxied?local=true"
        }
    }
}
