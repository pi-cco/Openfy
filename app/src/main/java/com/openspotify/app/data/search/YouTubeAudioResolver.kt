package com.openspotify.app.data.search

import com.openspotify.app.player.PlaybackUrlPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Resolves a YouTube watch URL to a verified progressive or HLS audio stream URL. */
class YouTubeAudioResolver {
    data class ResolvedStream(
        val url: String,
        val bitrateKbps: Int,
        val mimeType: String? = null,
        val isHls: Boolean = false
    )

    init {
        NewPipeDownloader.ensureInitialized()
    }

    suspend fun resolve(
        sourceUrl: String,
        maxBitrateKbps: Int? = null,
        allowHls: Boolean = false
    ): String = resolveStream(sourceUrl, maxBitrateKbps, allowHls = allowHls).url

    suspend fun resolveStream(
        sourceUrl: String,
        maxBitrateKbps: Int? = null,
        allowHls: Boolean = true,
        skipDirectProgressive: Boolean = false
    ): ResolvedStream = withContext(Dispatchers.IO) {
        val info = StreamInfo.getInfo(ServiceList.YouTube, sourceUrl)
        val failures = mutableListOf<String>()

        val candidates = info.audioStreams.orEmpty().mapNotNull { stream ->
            val content = stream.content.trim()
            if (!stream.isUrl || content.isBlank()) return@mapNotNull null
            if (stream.deliveryMethod != DeliveryMethod.PROGRESSIVE_HTTP) return@mapNotNull null
            if (!PlaybackUrlPolicy.isAllowedRemoteStreamUrl(content)) return@mapNotNull null
            YouTubeAudioSelectionPolicy.AudioCandidate(
                url = content,
                averageBitrateKbps = stream.averageBitrate,
                bitrateBps = stream.bitrate,
                isOriginalTrack = stream.audioTrackType == null ||
                    stream.audioTrackType == AudioTrackType.ORIGINAL,
                mimeType = stream.format?.mimeType
            )
        }

        val selected = YouTubeAudioSelectionPolicy.selectDirectCandidate(candidates, maxBitrateKbps)
        if (!skipDirectProgressive) {
            if (selected != null) {
                val probe = probeDirectUrl(selected.url)
                if (probe.isPlayable) {
                    val effectiveKbps = YouTubeAudioSelectionPolicy.effectiveBitrateKbps(
                        selected.averageBitrateKbps,
                        selected.bitrateBps
                    )
                    return@withContext ResolvedStream(
                        url = selected.url,
                        bitrateKbps = effectiveKbps.coerceAtLeast(MIN_BITRATE_KBPS),
                        mimeType = selected.mimeType,
                        isHls = false
                    )
                }
                failures += "Direct progressive probe failed (${probe.reason})"
            } else {
                failures += "No progressive audio stream available"
            }
        } else {
            failures += "Direct progressive skipped"
        }

        if (allowHls) {
            val hlsUrl = info.hlsUrl?.trim()?.takeIf { PlaybackUrlPolicy.isAllowedRemoteStreamUrl(it) }
            if (hlsUrl != null) {
                try {
                    val manifest = fetchManifest(hlsUrl)
                    val hlsTracks = YouTubeAudioSelectionPolicy.parseHlsAudioTracks(manifest, hlsUrl)
                    val selectedHls = YouTubeAudioSelectionPolicy.selectHlsAudioTrack(hlsTracks, maxBitrateKbps)
                    if (selectedHls != null && PlaybackUrlPolicy.isAllowedRemoteStreamUrl(selectedHls.uri)) {
                        return@withContext ResolvedStream(
                            url = selectedHls.uri,
                            bitrateKbps = selectedHls.estimatedBitrateKbps.coerceAtLeast(MIN_BITRATE_KBPS),
                            mimeType = PlaybackUrlPolicy.MIME_TYPE_HLS,
                            isHls = true
                        )
                    }
                    if (isMediaPlaylist(manifest)) {
                        return@withContext ResolvedStream(
                            url = hlsUrl,
                            bitrateKbps = (maxBitrateKbps ?: DEFAULT_HLS_BITRATE_KBPS)
                                .coerceIn(MIN_BITRATE_KBPS, 160),
                            mimeType = PlaybackUrlPolicy.MIME_TYPE_HLS,
                            isHls = true
                        )
                    }
                    failures += "HLS manifest contained no audio-only HLS track"
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failures += "HLS fallback failed (${e.message ?: e::class.java.simpleName})"
                }
            } else {
                failures += "No HTTPS HLS manifest available"
            }
        }

        throw IllegalStateException(
            failures.joinToString("; ").ifBlank { "No playable YouTube audio stream available" }
        )
    }

    private data class ProbeResult(val isPlayable: Boolean, val reason: String)

    private suspend fun probeDirectUrl(url: String): ProbeResult {
        val request = Request.Builder()
            .url(url)
            .head()
            .header("User-Agent", BROWSER_USER_AGENT)
            .header("Accept", "*/*")
            .build()
        return try {
            probeClient.executeCancellable(request) { response ->
                val finalUrl = response.request.url.toString()
                when {
                    !PlaybackUrlPolicy.isAllowedRemoteStreamUrl(finalUrl) ->
                        ProbeResult(false, "redirected to non-HTTPS URL")
                    response.code == 200 || response.code == 206 ->
                        ProbeResult(true, "HTTP ${response.code}")
                    else ->
                        ProbeResult(false, "HTTP ${response.code}")
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ProbeResult(false, e.message ?: e::class.java.simpleName)
        }
    }

    private suspend fun fetchManifest(url: String): String {
        val request = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", BROWSER_USER_AGENT)
            .header("Accept", "*/*")
            .build()
        return manifestClient.executeCancellable(request) { response ->
            val finalUrl = response.request.url.toString()
            if (!PlaybackUrlPolicy.isAllowedRemoteStreamUrl(finalUrl)) {
                throw IOException("HLS manifest redirected to non-HTTPS URL")
            }
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}")
            }
            response.body?.string().orEmpty()
        }
    }

    private fun isMediaPlaylist(manifest: String): Boolean {
        val trimmed = manifest.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        if (!trimmed.startsWith("#EXTM3U")) return false
        val hasStreamInf = trimmed.contains("#EXT-X-STREAM-INF:", ignoreCase = true)
        val hasMediaSegments = trimmed.contains("#EXTINF:", ignoreCase = true) ||
            trimmed.contains("#EXT-X-TARGETDURATION:", ignoreCase = true)
        return hasMediaSegments && !hasStreamInf
    }

    private suspend fun <T> OkHttpClient.executeCancellable(
        request: Request,
        onResponse: (Response) -> T
    ): T = suspendCancellableCoroutine { cont ->
        val call = newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) {
                    cont.resumeWithException(e)
                }
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    val result = response.use(onResponse)
                    if (cont.isActive) {
                        cont.resume(result)
                    }
                } catch (t: Throwable) {
                    if (cont.isActive) {
                        cont.resumeWithException(t)
                    }
                }
            }
        })
    }

    private companion object {
        const val MIN_BITRATE_KBPS = 32
        const val DEFAULT_HLS_BITRATE_KBPS = 128
        const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"

        val baseClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .followRedirects(true)
                .build()
        }

        val probeClient: OkHttpClient by lazy {
            baseClient.newBuilder()
                .callTimeout(8, TimeUnit.SECONDS)
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .build()
        }

        val manifestClient: OkHttpClient by lazy {
            baseClient.newBuilder()
                .callTimeout(10, TimeUnit.SECONDS)
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .build()
        }
    }
}
