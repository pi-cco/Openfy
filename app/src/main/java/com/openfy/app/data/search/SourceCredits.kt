package com.openfy.app.data.search

import com.openfy.app.data.importer.executeCancellable
import com.openfy.app.data.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Looks up structured song credits by recording ID without resolving audio. */
internal object SourceCredits {
    const val BATCH_SIZE = 40
    private val sourceId = Regex("[A-Za-z0-9_-]{11}")
    private val keptCopy = Regex("([A-Za-z0-9_-]{11})#dup_[1-9][0-9]*")
    private val client = OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build()

    fun supports(id: String) = sourceId.matches(id)

    fun sourceIdFor(storageId: String): String? =
        storageId.takeIf(::supports) ?: keptCopy.matchEntire(storageId)?.groupValues?.get(1)

    suspend fun fetch(ids: List<String>): List<Track> = withContext(Dispatchers.IO) {
        require(ids.size <= BATCH_SIZE && ids.all(::supports))
        val context = JSONObject().put("client", JSONObject()
            .put("clientName", "WEB_REMIX").put("clientVersion", "1.20240724.01.00")
            .put("hl", "en").put("gl", "US"))
        val body = JSONObject().put("context", context).put("videoIds", JSONArray(ids))
        val request = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/music/get_queue?prettyPrint=false")
            .header("User-Agent", "Mozilla/5.0")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        client.executeCancellable(request) { response ->
            if (!response.isSuccessful) throw IOException("Catalog HTTP ${response.code}")
            val root = JSONObject(response.body?.string().orEmpty())
            if (root.optJSONArray("queueDatas") == null) throw IOException("Missing catalog entries")
            InnertubeMusicSearchParser.sourceCredits(root, ids.toSet())
        }
    }

    suspend fun forCollection(tracks: List<Track>): List<Track> {
        val results = mutableListOf<Track>()
        for (ids in tracks.map { it.id }.filter(::supports).distinct().chunked(BATCH_SIZE)) {
            try {
                results += fetch(ids)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                break // Keep usable extractor results on provider failure.
            }
        }
        return merge(tracks, results)
    }

    internal fun merge(tracks: List<Track>, credits: List<Track>): List<Track> {
        val byId = credits.distinct().groupBy { it.id }
        return tracks.map { original ->
            val credit = byId[original.id]?.singleOrNull() ?: return@map original
            original.copy(
                title = credit.title,
                artist = credit.artist,
                album = original.album?.takeUnless { it.isBlank() || it.equals("Uncategorized", true) } ?: credit.album
            )
        }
    }
}
