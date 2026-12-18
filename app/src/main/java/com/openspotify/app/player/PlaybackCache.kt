package com.openspotify.app.player

import android.content.Context
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.database.StandaloneDatabaseProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal object PlaybackCache {
    private const val MAX_CACHE_BYTES = 64L * 1024 * 1024

    @Volatile
    private var cache: SimpleCache? = null

    fun dataSourceFactory(context: Context): CacheDataSource.Factory =
        CacheDataSource.Factory()
            .setCache(cache(context))
            .setUpstreamDataSourceFactory(upstreamFactory(context))
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    suspend fun prefetch(context: Context, url: String, byteCount: Long) = withContext(Dispatchers.IO) {
        val dataSpec = DataSpec.Builder()
            .setUri(url)
            .setLength(byteCount)
            .build()
        CacheWriter(dataSourceFactory(context).createDataSource(), dataSpec, null, null).cache()
    }

    fun cacheSizeBytes(context: Context): Long {
        val activeCache = cache
        if (activeCache != null) {
            return activeCache.cacheSpace.coerceAtLeast(0L)
        }
        val dir = cacheDir(context)
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }.coerceAtLeast(0L)
    }

    suspend fun clearCache(context: Context) {
        withContext(Dispatchers.IO) {
            val activeCache = cache
            if (activeCache != null) {
                activeCache.keys.toList().forEach { key ->
                    runCatching { activeCache.removeResource(key) }
                }
            } else {
                cacheDir(context).deleteRecursively()
            }
        }
    }

    private fun cacheDir(context: Context): File =
        File(context.applicationContext.cacheDir, "playback-audio")

    private fun cache(context: Context): SimpleCache {
        cache?.let { return it }
        return synchronized(this) {
            cache ?: SimpleCache(
                cacheDir(context),
                LeastRecentlyUsedCacheEvictor(MAX_CACHE_BYTES),
                StandaloneDatabaseProvider(context.applicationContext)
            ).also { cache = it }
        }
    }

    private fun upstreamFactory(context: Context): DataSource.Factory {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Android) Openfy/1.0")
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(30_000)
            .setDefaultRequestProperties(
                mapOf(
                    "Referer" to "https://www.youtube.com/",
                    "Accept" to "*/*"
                )
            )
        return DefaultDataSource.Factory(context.applicationContext, httpFactory)
    }
}
