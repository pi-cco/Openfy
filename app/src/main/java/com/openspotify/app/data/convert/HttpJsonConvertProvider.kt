package com.openspotify.app.data.convert

import com.openspotify.app.util.optNullableString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

private val JsonMediaType = "application/json".toMediaType()

private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

private suspend fun <T> OkHttpClient.executeCancellable(
    request: Request,
    block: (Response) -> T
): T {
    val call = newCall(request)
    val handle = currentCoroutineContext()[Job]?.invokeOnCompletion { call.cancel() }
    return try {
        call.execute().use(block)
    } catch (e: IOException) {
        currentCoroutineContext().ensureActive()
        throw e
    } finally {
        handle?.dispose()
    }
}

/** Cobalt-compatible JSON provider (POST /). */
open class JsonPostProvider(
    override val name: String,
    private val endpoint: String,
    private val apiKey: String? = null,
    private val authScheme: String = "Api-Key"
) : ConvertProvider {
    private val client = OkHttpClient.Builder().callTimeout(45, TimeUnit.SECONDS).build()

    override suspend fun resolveMp3(sourceUrl: String): Mp3Result = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("url", sourceUrl)
            put("downloadMode", "audio")
            put("audioFormat", "mp3")
            put("audioBitrate", "128")
            put("videoQuality", "360")
            put("filenameStyle", "basic")
        }.toString().toRequestBody(JsonMediaType)

        val request = Request.Builder()
            .url(endpoint)
            .addHeader("Accept", "application/json")
            .addHeader("Content-Type", "application/json")
            .apply {
                apiKey?.takeIf { it.isNotBlank() }?.let { addHeader("Authorization", "$authScheme $it") }
            }
            .post(body)
            .build()

        val text = execute(request)
        val json = runCatching { JSONObject(text) }.getOrNull()
        if (json?.optNullableString("status") == "error") {
            val code = json.optJSONObject("error")?.optNullableString("code") ?: "unknown error"
            throw ConvertException("$name error: $code")
        }
        val url = parseFirstUrl(text) ?: throw ConvertException("$name: no MP3 URL in response (${text.take(160)})")
        Mp3Result(url)
    }

    private suspend fun execute(request: Request): String = client.executeCancellable(request) { response ->
        val text = response.body?.string().orEmpty()
        if (!response.isSuccessful) throw ConvertException("$name HTTP ${response.code}: ${text.take(160)}")
        text
    }
}

/** Simple GET ?url= provider. */
class QueryGetProvider(
    override val name: String,
    private val endpoint: String
) : ConvertProvider {
    private val client = OkHttpClient.Builder().callTimeout(45, TimeUnit.SECONDS).build()

    override suspend fun resolveMp3(sourceUrl: String): Mp3Result = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("$endpoint?url=${encode(sourceUrl)}")
            .addHeader("Accept", "application/json,text/html")
            .get()
            .build()
        val text = execute(request)
        val url = parseFirstUrl(text) ?: throw ConvertException("$name: no MP3 URL in response (${text.take(160)})")
        Mp3Result(url)
    }

    private suspend fun execute(request: Request): String = client.executeCancellable(request) { response ->
        val text = response.body?.string().orEmpty()
        if (!response.isSuccessful) throw ConvertException("$name HTTP ${response.code}: ${text.take(160)}")
        text
    }
}

/** Vevioz v1 job workflow: info -> create job -> poll job until a file URL is ready. */
class VeviozJobProvider(
    override val name: String,
    private val baseUrl: String
) : ConvertProvider {
    private val client = OkHttpClient.Builder().callTimeout(45, TimeUnit.SECONDS).build()
    private val base get() = baseUrl.trimEnd('/')

    override suspend fun resolveMp3(sourceUrl: String): Mp3Result = withContext(Dispatchers.IO) {
        val infoText = get("$base/api/v1/info?url=${encode(sourceUrl)}")
        runCatching { JSONObject(infoText) }.getOrNull()?.let { info ->
            val data = info.optJSONObject("data") ?: info
            if (data.has("audio_available") && !data.optBoolean("audio_available")) {
                throw ConvertException("$name: audio is not available for this video")
            }
        }

        val createBody = JSONObject().apply {
            put("url", sourceUrl)
            put("kind", "mp3")
            put("format", "mp3")
            put("audioFormat", "mp3")
            put("quality", 128)
        }.toString().toRequestBody(JsonMediaType)
        val createdText = post("$base/api/v1/jobs", createBody)
        val created = runCatching { JSONObject(createdText) }.getOrNull()
            ?: throw ConvertException("$name: job creation failed (${createdText.take(160)})")
        val createdData = created.optJSONObject("data") ?: created

        val jobId = listOf("job_id", "jobId", "id")
            .firstNotNullOfOrNull { createdData.optNullableString(it) }
            .orEmpty()
        val token = listOf("token", "access_token", "accessToken")
            .firstNotNullOfOrNull { createdData.optNullableString(it) }
            .orEmpty()
        if (jobId.isBlank() || token.isBlank()) {
            throw ConvertException("$name: job response missing id/token (${createdText.take(160)})")
        }

        repeat(20) { attempt ->
            val pollText = get("$base/api/v1/jobs/${encode(jobId)}?token=${encode(token)}")
            val poll = runCatching { JSONObject(pollText) }.getOrNull()
            if (poll != null) {
                val pollData = poll.optJSONObject("data") ?: poll
                val status = (pollData.optNullableString("status") ?: poll.optNullableString("status"))
                    .orEmpty()
                    .lowercase(Locale.ROOT)
                if (status == "error" || status == "failed") {
                    throw ConvertException("$name job failed: $status")
                }
                val url = parseFirstUrl(pollText)
                if (!url.isNullOrBlank() && url.startsWith("http")) return@withContext Mp3Result(url)
            }
            if (attempt < 19) delay(1000)
        }
        throw ConvertException("$name: job timed out")
    }

    private suspend fun get(url: String): String =
        execute(Request.Builder().url(url).addHeader("Accept", "application/json").get().build())

    private suspend fun post(url: String, body: okhttp3.RequestBody): String = execute(
        Request.Builder().url(url).addHeader("Accept", "application/json").addHeader("Content-Type", "application/json").post(body).build()
    )

    private suspend fun execute(request: Request): String = client.executeCancellable(request) { response ->
        val text = response.body?.string().orEmpty()
        if (!response.isSuccessful) throw ConvertException("$name HTTP ${response.code}: ${text.take(160)}")
        text
    }
}

/** Converter endpoints that return an HTML page with a JavaScript redirect. */
class ScriptRedirectProvider(
    override val name: String,
    private val endpoint: String
) : ConvertProvider {
    private val client = OkHttpClient.Builder().followRedirects(true).callTimeout(45, TimeUnit.SECONDS).build()

    override suspend fun resolveMp3(sourceUrl: String): Mp3Result = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("$endpoint?url=${encode(sourceUrl)}")
            .addHeader("Accept", "text/html,application/json")
            .addHeader("User-Agent", "Mozilla/5.0")
            .get()
            .build()
        val html = client.executeCancellable(request) { response ->
            val bodyText = response.body?.string().orEmpty().replace("&amp;", "&")
            if (!response.isSuccessful) throw ConvertException("$name HTTP ${response.code}: ${bodyText.take(160)}")
            bodyText
        }

        val patterns = listOf(
            Regex("""window\.location(?:\.href)?\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE),
            Regex("""location\.href\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE),
            Regex("""https?://[^"'\s<>]+\.mp3[^"'\s<>]*""", RegexOption.IGNORE_CASE)
        )
        for (pattern in patterns) {
            val match = pattern.find(html) ?: continue
            val candidate = if (match.groupValues.size > 1) match.groupValues[1] else match.value
            val url = candidate.trim().trimEnd(';', ')', ',', '"', '\'')
            if (url.startsWith("http")) return@withContext Mp3Result(url)
        }
        throw ConvertException("$name: no MP3 URL in response (${html.take(160)})")
    }
}

/** Legacy Vevioz button endpoint: GET /api/button/mp3/{videoId}. */
class LegacyVeviozButtonProvider(
    override val name: String,
    private val endpoint: String
) : ConvertProvider {
    private val client = OkHttpClient.Builder().followRedirects(true).callTimeout(45, TimeUnit.SECONDS).build()

    override suspend fun resolveMp3(sourceUrl: String): Mp3Result = withContext(Dispatchers.IO) {
        val id = Regex("""(?:v=|youtu\.be/|/embed/|/shorts/)([A-Za-z0-9_-]{11})""")
            .find(sourceUrl)
            ?.groupValues
            ?.get(1)
            ?: sourceUrl.takeIf { it.length == 11 }
            ?: throw ConvertException("$name: invalid YouTube URL")

        val request = Request.Builder()
            .url("$endpoint/$id")
            .addHeader("Accept", "text/html,application/json")
            .addHeader("User-Agent", "Mozilla/5.0")
            .get()
            .build()
        val (text, finalUrl) = client.executeCancellable(request) { response ->
            val bodyText = response.body?.string().orEmpty().replace("&amp;", "&")
            val resolvedUrl = response.request.url.toString()
            if (!response.isSuccessful) throw ConvertException("$name HTTP ${response.code}: ${bodyText.take(160)}")
            bodyText to resolvedUrl
        }
        if (finalUrl.contains(".mp3", ignoreCase = true)) return@withContext Mp3Result(finalUrl)
        val url = parseFirstUrl(text) ?: throw ConvertException("$name: no MP3 URL in response (${text.take(160)})")
        Mp3Result(url)
    }
}

private fun parseFirstUrl(text: String): String? {
    val trimmed = text.trim()
    if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return trimmed
    return try {
        findUrl(JSONObject(trimmed))
    } catch (_: Exception) {
        Regex("""https?://[^"'\s<>]+""")
            .find(trimmed)
            ?.value
            ?.trimEnd(';', ')', ',', '"', '\'')
            ?.takeIf { it.startsWith("http") }
    }
}

private fun findUrl(value: Any?): String? {
    when (value) {
        is JSONObject -> {
            for (key in listOf("url", "download_url", "downloadUrl", "mp3", "audio", "link", "file", "direct_url", "directUrl", "tunnel")) {
                val candidate = value.opt(key) as? String
                if (!candidate.isNullOrBlank() && candidate.startsWith("http")) return candidate
            }
            value.optJSONArray("picker")?.let { picker ->
                for (i in 0 until picker.length()) {
                    findUrl(picker.opt(i))?.let { return it }
                }
            }
            for (key in listOf("data", "result", "response", "output")) {
                findUrl(value.opt(key))?.let { return it }
            }
            val names = value.names() ?: return null
            for (i in 0 until names.length()) {
                findUrl(value.opt(names.getString(i)))?.let { return it }
            }
            return null
        }
        is JSONArray -> {
            for (i in 0 until value.length()) {
                findUrl(value.opt(i))?.let { return it }
            }
            return null
        }
        is String -> return value.takeIf { it.startsWith("http") }
        else -> return null
    }
}
