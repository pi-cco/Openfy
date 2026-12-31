package com.openfy.app.data.download

import android.content.Context
import android.content.SharedPreferences
import android.media.MediaScannerConnection
import androidx.room.withTransaction
import com.openfy.app.OpenfyApp
import com.openfy.app.data.convert.FallbackConvertProvider
import com.openfy.app.data.convert.InvidiousAudioProvider
import com.openfy.app.data.convert.Mp3Result
import com.openfy.app.data.convert.OnDeviceConverter
import com.openfy.app.data.convert.ProviderConfig
import com.openfy.app.data.db.DownloadedTrackEntity
import com.openfy.app.data.metadata.MetadataEnricher
import com.openfy.app.data.model.DownloadQuality
import com.openfy.app.data.model.Track
import com.openfy.app.data.search.RemoteAudioResolver
import com.openfy.app.data.search.SourceCredits
import com.openfy.app.player.PlaybackCache
import com.openfy.app.player.StreamPreloadPolicy
import com.openfy.app.util.FileNames
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

class DownloadManager(context: Context) {
    private val context: Context = context.applicationContext
    data class ResolvedAudio(
        val url: String,
        val extension: String,
        val headers: Map<String, String> = emptyMap(),
        val bitrateKbps: Int? = null,
        val mimeType: String? = null,
        val isHls: Boolean = false
    )

    private class RefCountedMutex {
        val mutex = Mutex()
        var waiters = 0
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.MINUTES)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
    private val fallback = FallbackConvertProvider(ProviderConfig.providers)
    private val nonInvidiousFallback = FallbackConvertProvider(
        ProviderConfig.providers.filterNot { it is InvidiousAudioProvider }
    )
    private val metadata = MetadataEnricher()
    private val audioResolver = RemoteAudioResolver()
    private val invidious = ProviderConfig.providers.filterIsInstance<InvidiousAudioProvider>().firstOrNull()
    private val dao = OpenfyApp.instance.database.downloadedTrackDao()
    private val playlistDao = OpenfyApp.instance.database.playlistDao()
    private val prefs: SharedPreferences = context.applicationContext
        .getSharedPreferences("player_prefs", Context.MODE_PRIVATE)
    private val streamUrlCache = object : LinkedHashMap<String, Pair<Long, ResolvedAudio>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, ResolvedAudio>>?): Boolean = size > 48
    }
    private val streamResolveLocks = HashMap<String, RefCountedMutex>()

    private fun currentQuality(): DownloadQuality = runCatching {
        DownloadQuality.valueOf(
            prefs.getString(KEY_DOWNLOAD_QUALITY, DownloadQuality.HIGH.name) ?: DownloadQuality.HIGH.name
        )
    }.getOrDefault(DownloadQuality.HIGH)

    private fun currentStreamingMaxKbps(): Int? = runCatching {
        com.openfy.app.data.model.StreamingQuality.valueOf(
            prefs.getString(KEY_STREAMING_QUALITY, com.openfy.app.data.model.StreamingQuality.HIGH.name)
                ?: com.openfy.app.data.model.StreamingQuality.HIGH.name
        ).maxBitrateKbps
    }.getOrDefault(null)

    var onStorageWarning: ((String) -> Unit)? = null

    fun resolveDownloadDirectory(): ResolvedDownloadDir {
        val options = DownloadStoragePolicy.availableOptions(context)
        return DownloadStoragePolicy.resolveTarget(
            options = options,
            preferredId = DownloadStoragePolicy.preferredId(prefs),
            preferredKind = DownloadStoragePolicy.preferredKind(prefs)
        )
    }

    suspend fun moveAllDownloadsTo(
        targetDir: File,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): StorageMoveResult = withContext(Dispatchers.IO) {
        if (!targetDir.exists()) targetDir.mkdirs()
        val targetCanonical = runCatching { targetDir.canonicalPath }.getOrElse { targetDir.absolutePath }
        val allTracks = dao.allOnce()
        val total = allTracks.size
        var moved = 0
        var skipped = 0
        var failed = 0
        allTracks.forEachIndexed { index, entity ->
            val src = File(entity.localPath)
            if (!src.exists()) {
                skipped++
                onProgress(index + 1, total)
                return@forEachIndexed
            }
            val srcParent = runCatching { src.parentFile?.canonicalPath }.getOrNull()
            if (srcParent == targetCanonical) {
                skipped++
                onProgress(index + 1, total)
                return@forEachIndexed
            }
            val dst = File(targetDir, src.name)
            val tmp = File(targetDir, ".${src.name}.moving")
            try {
                if (tmp.exists()) tmp.delete()
                src.copyTo(tmp, overwrite = true)
                if (tmp.length() != src.length()) {
                    tmp.delete()
                    failed++
                } else {
                    if (dst.exists()) dst.delete()
                    if (!tmp.renameTo(dst)) {
                        try {
                            tmp.copyTo(dst, overwrite = true)
                        } catch (t: Throwable) {
                            if (dst.exists()) dst.delete()
                            throw t
                        } finally {
                            tmp.delete()
                        }
                    }
                    dao.setLocalPath(entity.id, dst.absolutePath)
                    playlistDao.updateLocalPath(entity.id, dst.absolutePath)
                    src.delete()
                    MediaScannerConnection.scanFile(context, arrayOf(dst.absolutePath), null, null)
                    moved++
                }
            } catch (e: CancellationException) {
                tmp.delete()
                throw e
            } catch (_: Exception) {
                tmp.delete()
                failed++
            }
            onProgress(index + 1, total)
        }
        StorageMoveResult(movedCount = moved, skippedCount = skipped, failedCount = failed)
    }

    suspend fun download(
        track: Track,
        onProgress: ((bytesDownloaded: Long, totalBytes: Long, bytesPerSecond: Long) -> Unit)? = null
    ) = withContext(Dispatchers.IO) {
        val existing = dao.find(track.id)
        if (existing != null && File(existing.localPath).exists()) return@withContext existing
        val resolvedDir = resolveDownloadDirectory()
        resolvedDir.warningMessage?.let { warning -> onStorageWarning?.invoke(warning) }
        val dir = resolvedDir.directory
        if (!dir.exists()) dir.mkdirs()
        val credited = if (track.artist.isBlank() || track.artist.equals("Unknown artist", true) || track.album.isNullOrBlank()) {
            SourceCredits.forCollection(listOf(track)).single()
        } else track
        val enriched = metadata.enrich(credited)
        val stem = FileNames.trackStem(enriched.displayArtist, enriched.displayTitle, enriched.id)
        val attemptStem = "${stem}_${System.nanoTime()}"
        val obtained = obtainAudio(enriched, dir, stem, attemptStem, onProgress)
        val file = try {
            val bitrate = currentQuality().bitrateKbps
            if (bitrate == null) {
                obtained
            } else {
                val mp3 = File(dir, "$stem.$bitrate.mp3")
                val tempMp3 = File(dir, ".$attemptStem.$bitrate.mp3")
                try {
                    OnDeviceConverter.transcodeToMp3(obtained, tempMp3, bitrate)
                    currentCoroutineContext().ensureActive()
                    if (mp3.exists()) mp3.delete()
                    if (!tempMp3.renameTo(mp3)) {
                        try {
                            tempMp3.copyTo(mp3, overwrite = true)
                        } catch (t: Throwable) {
                            if (mp3.exists()) mp3.delete()
                            throw t
                        } finally {
                            tempMp3.delete()
                        }
                    }
                    if (obtained.absolutePath != mp3.absolutePath) obtained.delete()
                    mp3
                } catch (e: CancellationException) {
                    tempMp3.delete()
                    obtained.delete()
                    throw e
                } catch (_: Exception) {
                    tempMp3.delete()
                    obtained
                } finally {
                    if (tempMp3.exists()) tempMp3.delete()
                }
            }
        } catch (e: CancellationException) {
            obtained.delete()
            throw e
        }
        try {
            currentCoroutineContext().ensureActive()
            val entity = DownloadedTrackEntity(
                id = enriched.id,
                title = enriched.displayTitle,
                artist = enriched.displayArtist,
                durationSeconds = enriched.durationSeconds.takeIf { it > 0L }
                    ?: existing?.durationSeconds?.takeIf { it > 0L }
                    ?: 0L,
                thumbnailUrl = enriched.thumbnailUrl?.takeIf { it.isNotBlank() }
                    ?: track.thumbnailUrl?.takeIf { it.isNotBlank() }
                    ?: existing?.thumbnailUrl,
                localPath = file.absolutePath,
                album = existing?.album?.takeUnless { it == "Uncategorized" }
                    ?: enriched.album?.takeUnless { it.isNullOrBlank() } ?: "Uncategorized",
                genre = existing?.genre?.takeUnless { it == "Uncategorized" }
                    ?: enriched.genre?.takeUnless { it.isNullOrBlank() } ?: "Uncategorized",
                favorite = existing?.favorite ?: false,
                playCount = existing?.playCount ?: 0,
                lastPlayedAt = existing?.lastPlayedAt ?: 0
            )
            val db = OpenfyApp.instance.database
            db.withTransaction {
                dao.upsert(entity)
                playlistDao.updateLocalPath(entity.id, entity.localPath)
                if (entity.album != "Uncategorized") {
                    db.libraryMetadataDao().fillPlaylistAlbum(entity.id, entity.album)
                    db.libraryMetadataDao().fillFavoriteAlbum(entity.id, entity.album)
                }
            }
            scanFinalAudioFile(dir, file)
            entity
        } catch (e: CancellationException) {
            file.delete()
            throw e
        }
    }

    fun invalidateStreamCache(trackId: String) {
        synchronized(streamUrlCache) {
            streamUrlCache.remove(trackId)
        }
    }

    suspend fun resolveStream(
        track: Track,
        forceRefresh: Boolean = false,
        preferFallback: Boolean = false
    ): ResolvedAudio = withContext(Dispatchers.IO) {
        withTrackResolveLock(track.id) {
            resolveStreamUnserialized(track, forceRefresh = forceRefresh, preferFallback = preferFallback)
        }
    }

    private suspend fun <T> withTrackResolveLock(trackId: String, block: suspend () -> T): T {
        val entry = synchronized(streamResolveLocks) {
            streamResolveLocks.getOrPut(trackId) { RefCountedMutex() }.also { it.waiters++ }
        }
        return try {
            entry.mutex.withLock { block() }
        } finally {
            synchronized(streamResolveLocks) {
                entry.waiters--
                if (entry.waiters <= 0 && streamResolveLocks[trackId] === entry) {
                    streamResolveLocks.remove(trackId)
                }
            }
        }
    }

    private suspend fun resolveStreamUnserialized(
        track: Track,
        forceRefresh: Boolean,
        preferFallback: Boolean
    ): ResolvedAudio = withContext(Dispatchers.IO) {
        val local = dao.find(track.id)?.localPath?.let { File(it) }?.takeIf { it.exists() }
        if (local != null) return@withContext ResolvedAudio(local.absolutePath, local.extension.ifBlank { "m4a" })

        if (!forceRefresh) {
            synchronized(streamUrlCache) {
                val cached = streamUrlCache[track.id]
                if (cached != null && System.currentTimeMillis() - cached.first < STREAM_URL_TTL_MS) {
                    return@withContext cached.second
                }
            }
        } else {
            invalidateStreamCache(track.id)
        }

        val failures = mutableListOf<String>()
        val sourceUrl = track.sourceUrl?.takeIf { it.isNotBlank() }

        // Fast path (or HLS fallback first when preferFallback == true).
        try {
            val source = sourceUrl ?: throw IllegalStateException("missing source URL")
            val maxKbps = currentStreamingMaxKbps()
            val stream = audioResolver.resolveStream(
                sourceUrl = source,
                maxBitrateKbps = maxKbps,
                allowHls = true,
                skipDirectProgressive = preferFallback
            )
            val httpsUrl = requireHttpsStreamUrl(stream.url, if (preferFallback) "HLS" else "Direct")
            val isHls = stream.isHls || httpsUrl.contains(".m3u8", ignoreCase = true)
            val resolved = ResolvedAudio(
                url = httpsUrl,
                extension = if (isHls) "m3u8" else extensionFromUrl(httpsUrl, stream.mimeType, "m4a"),
                bitrateKbps = stream.bitrateKbps,
                mimeType = stream.mimeType,
                isHls = isHls
            )
            rememberResolved(track.id, resolved)
            return@withContext resolved
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failures += "${if (preferFallback) "HLS" else "Direct"}: ${message(e)}"
        }

        // Invidious proxied audio (reliable when direct URL is IP-bound/blocked).
        try {
            if (invidious == null || sourceUrl == null) throw IllegalStateException("unavailable")
            val audio = invidious.resolveAudio(sourceUrl)
            val httpsUrl = requireHttpsStreamUrl(audio.url, "Invidious")
            val isHls = httpsUrl.contains(".m3u8", ignoreCase = true)
            val resolved = ResolvedAudio(
                url = httpsUrl,
                extension = if (isHls) "m3u8" else audio.extension.ifBlank { "m4a" },
                isHls = isHls
            )
            rememberResolved(track.id, resolved)
            return@withContext resolved
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failures += "Invidious: ${message(e)}"
        }

        // Last resort: non-Invidious conversion providers (avoids repeating Invidious).
        try {
            val source = sourceUrl ?: throw IllegalStateException("missing source URL")
            val result = nonInvidiousFallback.resolveMp3(source).first
            val httpsUrl = requireHttpsStreamUrl(result.url, "Providers")
            val isHls = httpsUrl.contains(".m3u8", ignoreCase = true)
            val resolved = ResolvedAudio(
                url = httpsUrl,
                extension = if (isHls) "m3u8" else result.extension.ifBlank { "mp3" },
                isHls = isHls
            )
            rememberResolved(track.id, resolved)
            return@withContext resolved
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failures += "Providers: ${message(e)}"
        }

        throw IllegalStateException(failures.joinToString("; "))
    }

    suspend fun prefetchStream(track: Track) = withContext(Dispatchers.IO) {
        val local = dao.find(track.id)?.localPath
            ?.takeIf { it.isNotBlank() }
            ?.let(::File)
            ?.takeIf { it.exists() }
        if (local != null) return@withContext
        if (!isVideoSourceUrl(track.sourceUrl)) return@withContext
        val audio = resolveStream(track)
        if (audio.isHls || audio.url.contains(".m3u8", ignoreCase = true) || !audio.url.startsWith("https://", ignoreCase = true)) {
            return@withContext
        }
        val bitrateKbps = audio.bitrateKbps ?: currentStreamingMaxKbps() ?: 96
        PlaybackCache.prefetch(
            context.applicationContext,
            audio.url,
            StreamPreloadPolicy.bytesForFiveSeconds(bitrateKbps)
        )
    }

    private fun isVideoSourceUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.lowercase(Locale.ROOT)
        return lower.contains("youtube.com/") ||
            lower.contains("youtu.be/") ||
            lower.contains("music.youtube.com/")
    }

    private fun requireHttpsStreamUrl(url: String, providerLabel: String): String {
        if (!url.startsWith("https://", ignoreCase = true)) {
            throw IllegalStateException("$providerLabel returned non-HTTPS stream URL")
        }
        return url
    }

    private fun rememberResolved(trackId: String, audio: ResolvedAudio) {
        synchronized(streamUrlCache) { streamUrlCache[trackId] = System.currentTimeMillis() to audio }
    }

    private fun extensionFromUrl(url: String, mimeType: String?, fallback: String): String {
        val lowerMime = mimeType?.lowercase(Locale.ROOT).orEmpty()
        when {
            lowerMime.contains("webm") -> return "webm"
            lowerMime.contains("mp4") || lowerMime.contains("aac") -> return "m4a"
            lowerMime.contains("mpeg") -> return "mp3"
            lowerMime.contains("ogg") -> return "ogg"
        }
        val lower = url.lowercase(Locale.ROOT)
        return when {
            lower.contains("mime=audio%2fwebm") || lower.contains(".webm") -> "webm"
            lower.contains("mime=audio%2fmp4") || lower.contains(".m4a") -> "m4a"
            lower.contains("mime=audio%2fmpeg") || lower.contains(".mp3") -> "mp3"
            lower.contains("mime=audio%2fogg") || lower.contains(".ogg") -> "ogg"
            else -> fallback
        }
    }

    suspend fun remove(entity: DownloadedTrackEntity) = withContext(Dispatchers.IO) {
        dao.delete(entity)
        playlistDao.updateLocalPath(entity.id, null)
        File(entity.localPath).delete()
    }

    suspend fun providerStatuses() = fallback.statuses()

    /**
     * Resolution order: online converters (Invidious first), direct video
     * audio extraction, then a progressive MP4 downloaded from Invidious and
     * converted to MP3 locally with FFmpeg. Every failure is reported so the
     * final error explains all three attempts.
     */
    private suspend fun obtainAudio(
        track: Track,
        dir: File,
        stem: String,
        attemptStem: String,
        onProgress: ((Long, Long, Long) -> Unit)? = null
    ): File {
        val failures = mutableListOf<String>()

        try {
            val audio = resolveAudio(track)
            return saveRemote(audio, dir, stem, attemptStem, onProgress)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failures += "Provider: ${message(e)}"
        }

        try {
            val source = track.sourceUrl ?: throw IllegalStateException("missing source URL")
            val audio = Mp3Result(audioResolver.resolve(source, allowHls = false), "m4a")
            return saveRemote(audio, dir, stem, attemptStem, onProgress)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failures += "Direct audio: ${message(e)}"
        }

        val sourceUrl = track.sourceUrl?.takeIf { it.isNotBlank() }
        if (invidious != null && sourceUrl != null) {
            val raw = File(dir, ".$attemptStem.source.mp4")
            val tempMp3 = File(dir, ".$attemptStem.mp3")
            val mp3 = File(dir, "$stem.mp3")
            try {
                val mp4 = invidious.resolveProgressiveMp4(sourceUrl)
                downloadToFile(requireHttpsStreamUrl(mp4.url, "Invidious"), raw, onProgress)
                OnDeviceConverter.mp4ToMp3(raw, tempMp3, currentQuality().bitrateKbps ?: 192)
                currentCoroutineContext().ensureActive()
                if (mp3.exists()) mp3.delete()
                if (!tempMp3.renameTo(mp3)) {
                    try {
                        tempMp3.copyTo(mp3, overwrite = true)
                    } catch (t: Throwable) {
                        if (mp3.exists()) mp3.delete()
                        throw t
                    } finally {
                        tempMp3.delete()
                    }
                }
                return mp3
            } catch (e: CancellationException) {
                tempMp3.delete()
                throw e
            } catch (e: Exception) {
                tempMp3.delete()
                failures += "On-device conversion: ${message(e)}"
            } finally {
                if (tempMp3.exists()) tempMp3.delete()
                raw.delete()
            }
        } else {
            failures += "On-device conversion: unavailable"
        }

        throw IllegalStateException(failures.joinToString("; "))
    }

    private suspend fun resolveAudio(track: Track): Mp3Result {
        val url = track.sourceUrl ?: throw IllegalStateException("No source URL for ${track.displayTitle}")
        return fallback.resolveMp3(url).first
    }

    private suspend fun saveRemote(
        audio: Mp3Result,
        dir: File,
        stem: String,
        attemptStem: String,
        onProgress: ((Long, Long, Long) -> Unit)? = null
    ): File {
        val httpsUrl = requireHttpsStreamUrl(audio.url, "Download")
        val extension = audio.extension.ifBlank { "mp3" }
        val file = File(dir, "$stem.$extension")
        val part = File(dir, ".$attemptStem.$extension.part")
        try {
            downloadToFile(httpsUrl, part, onProgress)
            currentCoroutineContext().ensureActive()
            if (file.exists()) file.delete()
            if (!part.renameTo(file)) {
                try {
                    part.copyTo(file, overwrite = true)
                } catch (t: Throwable) {
                    if (file.exists()) file.delete()
                    throw t
                } finally {
                    part.delete()
                }
            }
        } finally {
            if (part.exists()) part.delete()
        }
        return file
    }

    private fun scanFinalAudioFile(dir: File, file: File) {
        if (dir == context.cacheDir) return
        val mime = when (file.extension.lowercase(Locale.ROOT)) {
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "webm" -> "audio/webm"
            "ogg" -> "audio/ogg"
            else -> "audio/*"
        }
        MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf(mime), null)
    }

    private suspend fun downloadToFile(url: String, target: File, onProgress: ((Long, Long, Long) -> Unit)? = null) {
        val call = client.newCall(
            Request.Builder()
                .url(url)
                .addHeader("User-Agent", "Mozilla/5.0")
                .addHeader("Referer", "https://www.youtube.com/")
                .get()
                .build()
        )
        val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion {
            call.cancel()
        }
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) throw IllegalStateException("Audio download failed: HTTP ${response.code}")
                val body = response.body ?: throw IllegalStateException("Audio download failed: empty body")
                val total = body.contentLength()
                body.byteStream().use { input ->
                    target.outputStream().use { output ->
                        val buf = ByteArray(16 * 1024)
                        var bytes = 0L
                        var lastTime = System.currentTimeMillis()
                        var lastBytes = 0L
                        var speed = 0L
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buf)
                            if (read == -1) break
                            output.write(buf, 0, read)
                            bytes += read
                            val now = System.currentTimeMillis()
                            val dt = now - lastTime
                            if (dt >= 500) {
                                speed = ((bytes - lastBytes) * 1000 / dt)
                                lastBytes = bytes
                                lastTime = now
                                onProgress?.invoke(bytes, total, speed)
                            }
                        }
                        currentCoroutineContext().ensureActive()
                        onProgress?.invoke(bytes, total, speed)
                    }
                }
                if (target.length() == 0L) throw IllegalStateException("Audio download failed: empty file")
            }
        } catch (t: Throwable) {
            target.delete()
            currentCoroutineContext().ensureActive()
            throw t
        } finally {
            cancelHandle?.dispose()
        }
    }

    private fun message(e: Exception): String = e.message?.take(180) ?: e::class.java.simpleName

    private companion object {
        const val KEY_DOWNLOAD_QUALITY = "download_quality"
        const val KEY_STREAMING_QUALITY = "streaming_quality"
        const val STREAM_URL_TTL_MS = 10 * 60 * 1000L
    }
}
