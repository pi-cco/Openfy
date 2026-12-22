package com.openfy.app.data.search

import com.openfy.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * Supplies the public, non-secret client key used by undocumented catalog endpoints.
 * A build-time override wins; otherwise the key is read once from the public web client
 * so no key literal is bundled in the repository or APK.
 */
object CatalogClientKeyProvider {
    private const val CLIENT_PAGE_URL = "https://www.youtube.com/"
    private val KEY_REGEX = Regex(""""INNERTUBE_API_KEY"\s*:\s*"([A-Za-z0-9_-]{30,50})"""")

    @Volatile
    private var cachedKey: String? = null

    suspend fun key(client: OkHttpClient): String {
        BuildConfig.CATALOG_CLIENT_KEY.trim().takeIf { it.isNotEmpty() }?.let { return it }
        cachedKey?.takeIf { it.isNotEmpty() }?.let { return it }
        return withContext(Dispatchers.IO) {
            cachedKey?.takeIf { it.isNotEmpty() }?.let { return@withContext it }
            val request = Request.Builder()
                .url(CLIENT_PAGE_URL)
                .header("User-Agent", "Mozilla/5.0")
                .get()
                .build()
            val resolved = try {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@withContext ""
                    extractKey(response.body?.string().orEmpty())
                }
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                return@withContext ""
            }
            if (resolved.isNotEmpty()) cachedKey = resolved
            resolved
        }
    }

    internal fun extractKey(html: String): String =
        KEY_REGEX.find(html)?.groupValues?.getOrNull(1).orEmpty()
}
