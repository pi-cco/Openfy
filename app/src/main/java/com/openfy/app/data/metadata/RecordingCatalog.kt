package com.openfy.app.data.metadata

import com.openfy.app.BuildConfig
import com.openfy.app.data.importer.DeferredTrackResolutionPolicy
import com.openfy.app.data.importer.executeCancellable
import com.openfy.app.data.model.Track
import com.openfy.app.data.search.SourceCredits
import com.openfy.app.util.optNullableString
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.time.TimeSource

internal interface RecordingCatalog {
    suspend fun linkedRecordings(sourceIds: List<String>): Map<String, Set<String>>
    suspend fun recording(id: String): CatalogRecording?
    suspend fun search(source: Track): List<CatalogRecording>
}

internal object MusicBrainzRecordingCatalog : RecordingCatalog {
    private val base = "https://musicbrainz.org/ws/2/".toHttpUrl()
    private val client = OkHttpClient.Builder()
        .callTimeout(10, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()
    private val gate = Mutex()
    private var lastRequest: TimeSource.Monotonic.ValueTimeMark? = null
    private const val SEARCH_LIMIT = 25
    private val streamingRelations = setOf(
        "7e41ef12-a124-4324-afdb-fdbae687a89c", // Free streaming
        "b5f3058a-666c-406f-aafb-f9249fc7b122"  // Subscription streaming
    )
    private val catalogId = Regex("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")

    override suspend fun linkedRecordings(sourceIds: List<String>): Map<String, Set<String>> {
        require(sourceIds.size in 1..40)
        val sourceByUrl = sourceIds.associateBy { id ->
            if (SourceCredits.supports(id)) "https://www.youtube.com/watch?v=$id"
            else DeferredTrackResolutionPolicy.SOURCE_EXTERNAL_TRACK +
                id.removePrefix(DeferredTrackResolutionPolicy.PREFIX_EXTERNAL_TRACK)
        }
        val url = endpoint("url").addQueryParameter("inc", "recording-rels")
        sourceByUrl.keys.forEach { url.addQueryParameter("resource", it) }
        return get(url)?.let { parseLinks(it, sourceByUrl) }.orEmpty()
    }

    override suspend fun recording(id: String): CatalogRecording? {
        val url = endpoint("recording").addPathSegment(id).addQueryParameter("inc", "artist-credits+releases")
        return get(url)?.let(::parseRecording)?.takeIf { it.id == id }
    }

    override suspend fun search(source: Track): List<CatalogRecording> {
        fun phrase(value: String) = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        val query = "recording:${phrase(source.title)} AND artist:${phrase(source.artist.substringBefore(", "))}"
        val url = endpoint("recording").addQueryParameter("query", query)
            .addQueryParameter("limit", SEARCH_LIMIT.toString())
        return get(url)?.let(::parseSearch).orEmpty()
    }

    internal fun parseLinks(root: JSONObject, sourceByUrl: Map<String, String>): Map<String, Set<String>> {
        val urls = if (root.has("resource")) listOf(root) else {
            val list = root.optJSONArray("urls") ?: throw IOException("Missing catalog links")
            list.objects()
        }
        return buildMap {
            for (row in urls) {
                val sourceId = sourceByUrl[row.optNullableString("resource")] ?: continue
                val ids = row.optJSONArray("relations").objects().mapNotNull { relation ->
                    if (relation.optString("type-id") !in streamingRelations || relation.optBoolean("ended")) {
                        return@mapNotNull null
                    }
                    relation.optJSONObject("recording")?.catalogId()
                }
                put(sourceId, get(sourceId).orEmpty() + ids)
            }
        }
    }

    internal fun parseSearch(root: JSONObject): List<CatalogRecording> {
        val rows = root.optJSONArray("recordings") ?: throw IOException("Missing catalog recordings")
        val count = root.optInt("count", -1)
        if (count != rows.length() || count > SEARCH_LIMIT) return emptyList()
        return rows.objects().mapNotNull(::parseRecording).takeIf { it.size == count }.orEmpty()
    }

    internal fun parseRecording(row: JSONObject): CatalogRecording? {
        val id = row.catalogId() ?: return null
        val title = row.optNullableString("title")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val credits = row.optJSONArray("artist-credit") ?: return null
        val names = mutableListOf<String>()
        val artist = buildString {
            for (index in 0 until credits.length()) {
                val credit = credits.optJSONObject(index) ?: return null
                val name = credit.optNullableString("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
                names += name
                append(name)
                if (index < credits.length() - 1) {
                    if (!credit.has("joinphrase") || credit.isNull("joinphrase")) return null
                    append(credit.optString("joinphrase"))
                }
            }
        }.takeIf { it.isNotBlank() } ?: return null
        val albums = row.optJSONArray("releases").objects().mapNotNull { release ->
            if (release.optString("status") != "Official" || release.catalogId() == null) return@mapNotNull null
            release.optNullableString("title")?.trim()?.takeIf { it.isNotEmpty() }
        }.toSet()
        return CatalogRecording(id, title, artist, names, row.optLong("length").takeIf { it > 0 },
            row.optBoolean("video"), albums)
    }

    private fun JSONObject.catalogId() = optNullableString("id")?.takeIf(catalogId::matches)

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull(::optJSONObject)

    private fun endpoint(path: String) = base.newBuilder().addPathSegment(path).addQueryParameter("fmt", "json")

    private suspend fun get(url: HttpUrl.Builder): JSONObject? = gate.withLock {
        val remaining = 1_100L - (lastRequest?.elapsedNow()?.inWholeMilliseconds ?: 1_100L)
        if (remaining > 0) delay(remaining)
        lastRequest = TimeSource.Monotonic.markNow()
        val request = Request.Builder().url(url.build())
            .header("User-Agent", "Openfy/${BuildConfig.VERSION_NAME} (https://github.com/pi-cco/Openfy)")
            .build()
        client.executeCancellable(request) { response ->
            when {
                response.code == 404 -> null
                !response.isSuccessful -> throw IOException("Recording catalog HTTP ${response.code}")
                else -> JSONObject(response.body?.string().orEmpty())
            }
        }
    }
}
