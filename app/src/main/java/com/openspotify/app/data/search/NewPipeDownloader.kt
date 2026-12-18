package com.openspotify.app.data.search

import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request as OkRequest
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Response
import java.util.concurrent.TimeUnit

class NewPipeDownloader : Downloader() {
    private val client = OkHttpClient.Builder()
        .callTimeout(30, TimeUnit.SECONDS)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    override fun execute(request: org.schabi.newpipe.extractor.downloader.Request): Response {
        val builder = OkRequest.Builder().url(request.url())
        request.headers().forEach { (name, values) ->
            values.forEach { value -> builder.addHeader(name, value) }
        }
        val contentType = request.headers()["Content-Type"]
            ?.firstOrNull()
            ?.toMediaTypeOrNull()
        val body = if (request.httpMethod().equals("POST", ignoreCase = true)) {
            (request.dataToSend() ?: ByteArray(0)).toRequestBody(contentType)
        } else {
            null
        }
        builder.method(request.httpMethod(), body)

        return client.newCall(builder.build()).execute().use { response ->
            val responseBody = response.body?.string().orEmpty()
            val headers = response.headers.toMultimap()
            Response(response.code, response.message, headers, responseBody, request.url())
        }
    }
}
