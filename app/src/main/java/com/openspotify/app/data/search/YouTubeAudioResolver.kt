package com.openspotify.app.data.search

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfo

/** Resolves a YouTube watch URL to a direct audio stream URL without saving a file. */
class YouTubeAudioResolver {
    data class ResolvedStream(val url: String, val bitrateKbps: Int)

    init {
        NewPipe.init(NewPipeDownloader())
    }

    suspend fun resolve(sourceUrl: String, maxBitrateKbps: Int? = null): String =
        resolveStream(sourceUrl, maxBitrateKbps).url

    suspend fun resolveStream(sourceUrl: String, maxBitrateKbps: Int? = null): ResolvedStream =
        withContext(Dispatchers.IO) {
            val info = StreamInfo.getInfo(ServiceList.YouTube, sourceUrl)
            val streams = info.audioStreams.orEmpty()
            val eligible = if (maxBitrateKbps == null) {
                streams
            } else {
                streams.filter { it.averageBitrate in 1..maxBitrateKbps * 1000 }
            }
            val selected = (eligible.ifEmpty { streams }).maxByOrNull { it.averageBitrate }
                ?: throw IllegalStateException("No audio stream available")
            val url = selected.url?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("No direct audio URL")
            ResolvedStream(url, (selected.averageBitrate / 1000).coerceAtLeast(1))
        }
}
