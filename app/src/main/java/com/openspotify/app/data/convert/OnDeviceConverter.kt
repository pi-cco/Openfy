package com.openspotify.app.data.convert

import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Converts a downloaded progressive MP4 (video + audio) to a real MP3 on the
 * device. This is the last-resort fallback when Invidious, Cobalt and direct
 * audio extraction all fail, so the download pipeline keeps working.
 */
object OnDeviceConverter {
    suspend fun mp4ToMp3(source: File, target: File, bitrateKbps: Int = 192) =
        transcodeToMp3(source, target, bitrateKbps)

    suspend fun transcodeToMp3(source: File, target: File, bitrateKbps: Int) = withContext(Dispatchers.IO) {
        if (target.exists()) target.delete()
        val command = arrayOf(
            "-y",
            "-i", source.absolutePath,
            "-vn",
            "-map", "0:a:0?",
            "-acodec", "libmp3lame",
            "-ar", "44100",
            "-ac", "2",
            "-b:a", "${bitrateKbps}k",
            target.absolutePath
        )
        val session = FFmpegKit.executeWithArguments(command)
        val code = session.returnCode
        if (!ReturnCode.isSuccess(code)) {
            val log = session.allLogsAsString.orEmpty().takeLast(400)
            val trace = session.failStackTrace.orEmpty().takeLast(200)
            throw ConvertException("on-device conversion failed: $code ${trace.ifBlank { log }}")
        }
        if (!target.exists() || target.length() == 0L) {
            throw ConvertException("on-device conversion produced an empty file")
        }
        target
    }
}
