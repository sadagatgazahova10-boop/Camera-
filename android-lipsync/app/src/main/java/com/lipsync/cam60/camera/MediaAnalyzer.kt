package com.lipsync.cam60.camera

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.Size
import java.io.File

data class VideoAnalysis(
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val measuredFps: Float,
    val sizeBytes: Long,
    val frameCount: Int
)

object MediaAnalyzer {

    fun analyzeFile(file: File): VideoAnalysis {
        var width = 0
        var height = 0
        var durationUs = 0L
        var frameCount = 0
        var firstPtsUs = -1L
        var lastPtsUs = 0L
        var nominalFps = 0f

        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            var videoTrack = -1
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/")) {
                    videoTrack = i
                    width = fmt.getIntegerOrDefault(MediaFormat.KEY_WIDTH, 0)
                    height = fmt.getIntegerOrDefault(MediaFormat.KEY_HEIGHT, 0)
                    val rot = fmt.getIntegerOrDefault(MediaFormat.KEY_ROTATION, 0)
                    if (rot == 90 || rot == 270) {
                        val tmp = width
                        width = height
                        height = tmp
                    }
                    if (fmt.containsKey(MediaFormat.KEY_DURATION)) {
                        durationUs = fmt.getLong(MediaFormat.KEY_DURATION)
                    }
                    if (fmt.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                        nominalFps = runCatching { fmt.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat() }
                            .getOrElse { runCatching { fmt.getFloat(MediaFormat.KEY_FRAME_RATE) }.getOrDefault(0f) }
                    }
                    break
                }
            }
            if (videoTrack >= 0) {
                extractor.selectTrack(videoTrack)
                while (true) {
                    val sampleTime = extractor.sampleTime
                    if (sampleTime < 0) break
                    if (firstPtsUs < 0) firstPtsUs = sampleTime
                    lastPtsUs = sampleTime
                    frameCount++
                    if (!extractor.advance()) break
                }
            }
        } catch (_: Throwable) {
        } finally {
            runCatching { extractor.release() }
        }

        val spanSec = when {
            frameCount >= 2 && lastPtsUs > firstPtsUs -> (lastPtsUs - firstPtsUs) / 1_000_000.0
            durationUs > 0 -> durationUs / 1_000_000.0
            else -> 0.0
        }
        val measuredFps = when {
            frameCount >= 2 && spanSec > 0.05 -> ((frameCount - 1) / spanSec).toFloat()
            nominalFps > 0f -> nominalFps
            else -> 0f
        }
        val durationMs = if (durationUs > 0L) durationUs / 1000L else (spanSec * 1000.0).toLong()

        return VideoAnalysis(
            width = width,
            height = height,
            durationMs = durationMs.coerceAtLeast(0L),
            measuredFps = measuredFps,
            sizeBytes = file.length(),
            frameCount = frameCount
        )
    }

    fun loadThumbnail(context: Context, uri: Uri, isVideo: Boolean): Bitmap? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                context.contentResolver.loadThumbnail(uri, Size(240, 240), null)
            } else if (isVideo) {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, uri)
                    retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                } finally {
                    retriever.release()
                }
            } else {
                null
            }
        }.getOrNull()
    }

    fun formatSizeMb(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 10.0) "${mb.toInt()} МБ" else "${"%.1f".format(mb)} МБ"
    }

    fun formatDuration(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val m = totalSec / 60L
        val s = totalSec % 60L
        return "%02d:%02d".format(m, s)
    }

    private fun MediaFormat.getIntegerOrDefault(key: String, default: Int): Int {
        return if (containsKey(key)) runCatching { getInteger(key) }.getOrDefault(default) else default
    }
}
