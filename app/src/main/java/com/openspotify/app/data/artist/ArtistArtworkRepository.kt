package com.openspotify.app.data.artist

import com.openspotify.app.data.search.SearchProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

class ArtistArtworkRepository(
    private val filesDir: File,
    private val searchProvider: SearchProvider,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .callTimeout(20, TimeUnit.SECONDS)
        .build()
) {
    fun cachedArtwork(artistName: String): String? =
        artworkFile(artistName).takeIf { it.isFile && it.length() > 0L }?.absolutePath

    suspend fun fetchAndCache(artistName: String): String? = withContext(Dispatchers.IO) {
        cachedArtwork(artistName)?.let { return@withContext it }

        val collections = searchProvider.collections(artistName, limit = 8)
        val imageUrl = ArtistArtworkPolicy.selectImageUrl(artistName, collections)
            ?.toHttpUrlOrNull()
            ?.takeIf { it.isHttps }
            ?.toString()
            ?: return@withContext null

        val request = Request.Builder().url(imageUrl).build()
        val call = httpClient.newCall(request)
        val handle = currentCoroutineContext()[Job]?.invokeOnCompletion { call.cancel() }
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val body = response.body ?: return@withContext null
                if (body.contentType()?.type?.let { it != "image" } == true) return@withContext null
                if (body.contentLength() > MAX_IMAGE_BYTES) return@withContext null
                val imageBytes = body.byteStream().use { input ->
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    var totalBytes = 0
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        totalBytes += count
                        if (totalBytes > MAX_IMAGE_BYTES) return@withContext null
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                }
                if (imageBytes.isEmpty()) return@withContext null

                val target = artworkFile(artistName)
                target.parentFile?.mkdirs()
                val temporary = File(target.parentFile, "${target.name}.${System.nanoTime()}.tmp")
                try {
                    temporary.writeBytes(imageBytes)
                    if (!temporary.renameTo(target)) {
                        temporary.delete()
                        return@withContext target.takeIf { it.isFile && it.length() > 0L }?.absolutePath
                    }
                    target.absolutePath
                } catch (e: Exception) {
                    temporary.delete()
                    throw e
                }
            }
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive()
            throw e
        } finally {
            handle?.dispose()
        }
    }

    private fun artworkFile(artistName: String): File {
        val key = artistName.trim().lowercase(Locale.ROOT).toByteArray(Charsets.UTF_8)
        val digest = MessageDigest.getInstance("SHA-256").digest(key)
            .joinToString("") { byte -> "%02x".format(Locale.ROOT, byte) }
        return File(File(filesDir, DIRECTORY_NAME), "$digest.image")
    }

    private companion object {
        const val DIRECTORY_NAME = "artist-artwork-512"
        const val MAX_IMAGE_BYTES = 8 * 1024 * 1024
    }
}
