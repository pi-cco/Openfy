package com.openspotify.app.data.search

import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request as OkRequest
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class NewPipeDownloader : Downloader() {
    override fun execute(request: org.schabi.newpipe.extractor.downloader.Request): Response {
        val headers = request.headers()
        val hasUserAgent = headers.entries.any { (name, values) ->
            name.equals("User-Agent", ignoreCase = true) && values.any { it.isNotBlank() }
        }
        val contentType = headers.entries
            .firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
            ?.value
            ?.firstOrNull()
            ?.toMediaTypeOrNull()

        val method = request.httpMethod()
        val dataToSend = request.dataToSend()
        val body = when {
            dataToSend != null -> dataToSend.toRequestBody(contentType)
            method.equals("POST", ignoreCase = true) ||
                method.equals("PUT", ignoreCase = true) ||
                method.equals("PATCH", ignoreCase = true) -> ByteArray(0).toRequestBody(contentType)
            else -> null
        }

        val builder = OkRequest.Builder().url(request.url())
        if (!hasUserAgent) {
            builder.header("User-Agent", DEFAULT_USER_AGENT)
        }
        headers.forEach { (name, values) ->
            if (body != null && name.equals("Content-Type", ignoreCase = true)) {
                return@forEach
            }
            if (!hasUserAgent && name.equals("User-Agent", ignoreCase = true)) {
                return@forEach
            }
            values.forEach { value -> builder.addHeader(name, value) }
        }
        builder.method(method, body)

        return sharedClient.newCall(builder.build()).execute().use { response ->
            if (response.code == 429) {
                throw ReCaptchaException("reCaptcha Challenge requested", request.url())
            }
            val responseBody = response.body?.string().orEmpty()
            val responseHeaders = response.headers.toMultimap()
            val latestUrl = response.request.url.toString()
            Response(response.code, response.message, responseHeaders, responseBody, latestUrl)
        }
    }

    companion object {
        private const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"

        private val initialized = AtomicBoolean(false)
        private val initLock = Any()

        private val sharedClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .callTimeout(30, TimeUnit.SECONDS)
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .followRedirects(true)
                .build()
        }

        private val sharedInstance: NewPipeDownloader by lazy { NewPipeDownloader() }

        fun ensureInitialized() {
            if (initialized.get()) return
            synchronized(initLock) {
                if (!initialized.get()) {
                    NewPipe.init(sharedInstance)
                    initialized.set(true)
                }
            }
        }
    }
}
