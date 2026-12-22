package com.openspotify.app.data.convert

import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Converts a downloaded progressive MP4 (video + audio) to a real MP3 on the
 * device. This is the last-resort fallback when Invidious, Cobalt and direct
 * audio extraction all fail, so the download pipeline keeps working.
 */
object OnDeviceConverter {
    suspend fun mp4ToMp3(source: File, target: File, bitrateKbps: Int = 192): File =
        transcodeToMp3(source, target, bitrateKbps)

    suspend fun transcodeToMp3(source: File, target: File, bitrateKbps: Int): File = withContext(Dispatchers.IO) {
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
        suspendCancellableCoroutine { cont ->
            val session = try {
                FFmpegKit.executeWithArgumentsAsync(command) { completedSession ->
                    if (!cont.isActive) {
                        target.delete()
                        return@executeWithArgumentsAsync
                    }
                    val code = completedSession.returnCode
                    when {
                        ReturnCode.isCancel(code) -> {
                            target.delete()
                            cont.cancel()
                        }
                        !ReturnCode.isSuccess(code) -> {
                            target.delete()
                            val log = completedSession.allLogsAsString.orEmpty().takeLast(400)
                            val trace = completedSession.failStackTrace.orEmpty().takeLast(200)
                            cont.resumeWithException(
                                ConvertException("on-device conversion failed: $code ${trace.ifBlank { log }}")
                            )
                        }
                        !target.exists() || target.length() == 0L -> {
                            target.delete()
                            cont.resumeWithException(
                                ConvertException("on-device conversion produced an empty file")
                            )
                        }
                        else -> cont.resume(target)
                    }
                }
            } catch (err: LinkageError) {
                target.delete()
                cont.resumeWithException(
                    ConvertException("On-device FFmpeg unavailable on this device").apply { initCause(err) }
                )
                return@suspendCancellableCoroutine
            }
            cont.invokeOnCancellation {
                try {
                    FFmpegKit.cancel(session.sessionId)
                } catch (_: LinkageError) {
                    // Native library unavailable; nothing to cancel.
                }
                target.delete()
            }
        }
    }
}
