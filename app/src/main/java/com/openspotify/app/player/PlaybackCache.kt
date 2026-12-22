package com.openspotify.app.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

@OptIn(UnstableApi::class)
internal object PlaybackCache {
    private const val MAX_CACHE_BYTES = 64L * 1024 * 1024
    private const val MOBILE_CHROME_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    @Volatile
    private var cache: SimpleCache? = null

    fun dataSourceFactory(context: Context): DataSource.Factory {
        val appCtx = context.applicationContext
        val cacheFactory = httpCacheDataSourceFactory(appCtx)
        return DefaultDataSource.Factory(appCtx, cacheFactory)
    }

    suspend fun prefetch(context: Context, url: String, byteCount: Long) = withContext(Dispatchers.IO) {
        if (byteCount <= 0L || !PlaybackUrlPolicy.canByteRangePrefetch(url)) return@withContext
        val dataSpec = DataSpec.Builder()
            .setUri(url)
            .setLength(byteCount)
            .build()
        val writer = CacheWriter(
            httpCacheDataSourceFactory(context).createDataSource(),
            dataSpec,
            null,
            null
        )
        val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
            if (cause != null) {
                writer.cancel()
            }
        }
        try {
            writer.cache()
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive()
            throw e
        } finally {
            cancelHandle?.dispose()
        }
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

    private fun httpCacheDataSourceFactory(context: Context): CacheDataSource.Factory {
        val appCtx = context.applicationContext
        return CacheDataSource.Factory()
            .setCache(cache(appCtx))
            .setUpstreamDataSourceFactory(httpDataSourceFactory())
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    private fun httpDataSourceFactory(): DefaultHttpDataSource.Factory =
        DefaultHttpDataSource.Factory()
            .setUserAgent(MOBILE_CHROME_USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(30_000)
            .setDefaultRequestProperties(mapOf("Accept" to "*/*"))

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
}
