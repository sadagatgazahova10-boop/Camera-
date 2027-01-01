package com.lipsync.cam60.camera

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.projection.MediaProjection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import android.view.Surface
import com.lipsync.cam60.model.AudioMode
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Hardware H.264 (video/avc) 8-bit SDR BT.709 MP4 recorder targeting Instagram Reels & Snapchat.
 * Writes atomically to cacheDir, runs MediaExtractor analysis, then exports into DCIM/LipSyncCam/.
 * Supports AudioMode.INTERNAL (AudioPlaybackCapture), AudioMode.MIC, and AudioMode.MUTE with
 * unified monotonic PTS normalization and Bluetooth sync offset compensation.
 */
class MediaCodecVideoRecorder(private val context: Context) {

    data class RecordingResult(
        val uri: Uri,
        val displayName: String,
        val analysis: VideoAnalysis
    )

    private var videoCodec: MediaCodec? = null
    private var inputSurface: Surface? = null
    private var muxer: MediaMuxer? = null
    private var audioRecorder: AudioTrackRecorder? = null
    private var outputFile: File? = null

    private val muxerLock = Any()
    private var videoTrackIndex = -1
    private var audioTrackIndex = -1
    private var muxerStarted = false
    private var expectAudio = false
    private var videoFormatReady = false
    private var audioFormatReady = false
    private var firstVideoPtsUs = -1L
    private var firstAudioPtsUs = -1L
    private var lastVideoPtsUs = -1L
    private var lastAudioPtsUs = -1L

    private var drainThread: Thread? = null
    private val recording = AtomicBoolean(false)

    val isRecording: Boolean get() = recording.get()

    fun start(
        width: Int,
        height: Int,
        fps: Int,
        bitrateBps: Int,
        orientationHintDeg: Int,
        audioMode: AudioMode,
        mediaProjection: MediaProjection?,
        syncOffsetMs: Int,
        onAudioLevel: (Float) -> Unit = {},
        onSilenceDetected: () -> Unit = {}
    ): Surface {
        check(!recording.get()) { "Recorder already active" }

        val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val tempFile = File(context.cacheDir, "LIPSYNC_${timeStamp}.mp4")
        if (tempFile.exists()) tempFile.delete()
        outputFile = tempFile

        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
            // Explicit 8-bit SDR BT.709 colorimetry for Instagram Reels & Snapchat compatibility
            setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
            setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
            setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
            runCatching {
                setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileHigh)
                setInteger(
                    MediaFormat.KEY_LEVEL,
                    if (fps >= 55 && maxOf(width, height) >= 1920) {
                        MediaCodecInfo.CodecProfileLevel.AVCLevel42
                    } else {
                        MediaCodecInfo.CodecProfileLevel.AVCLevel4
                    }
                )
            }
        }

        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        } catch (_: Throwable) {
            format.removeKeyCompat(MediaFormat.KEY_PROFILE)
            format.removeKeyCompat(MediaFormat.KEY_LEVEL)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        }

        val surface = codec.createInputSurface()
        codec.start()

        val mediaMuxer = MediaMuxer(tempFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        mediaMuxer.setOrientationHint(orientationHintDeg)

        val wantAudio = audioMode != AudioMode.MUTE
        val sessionStartBootNs = SystemClock.elapsedRealtimeNanos()

        synchronized(muxerLock) {
            videoTrackIndex = -1
            audioTrackIndex = -1
            muxerStarted = false
            videoFormatReady = false
            audioFormatReady = false
            firstVideoPtsUs = -1L
            firstAudioPtsUs = -1L
            lastVideoPtsUs = -1L
            lastAudioPtsUs = -1L
            expectAudio = wantAudio
        }

        videoCodec = codec
        inputSurface = surface
        muxer = mediaMuxer
        recording.set(true)

        drainThread = Thread({ videoDrainLoop(codec) }, "LipSyncVideoDrain").apply {
            priority = Thread.MAX_PRIORITY - 1
            start()
        }

        if (wantAudio) {
            val ar = AudioTrackRecorder(
                audioMode = audioMode,
                mediaProjection = mediaProjection,
                syncOffsetMs = syncOffsetMs,
                sampleRate = 48_000,
                bitRate = 192_000,
                sessionStartRealtimeNs = sessionStartBootNs,
                onFormatChanged = { aFmt -> onTrackFormatReady(isVideo = false, aFmt) },
                onEncodedSample = { buf, info -> writeSample(isVideo = false, buf, info) },
                onAudioLevel = onAudioLevel,
                onSilenceDetected = onSilenceDetected
            )
            if (ar.start()) {
                audioRecorder = ar
            } else {
                // Gracefully degrade to video-only if audio initialization failed
                synchronized(muxerLock) {
                    expectAudio = false
                    tryStartMuxerLocked()
                }
            }
        }

        return surface
    }

    private fun MediaFormat.removeKeyCompat(key: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            removeKey(key)
        }
    }

    private fun videoDrainLoop(codec: MediaCodec) {
        val info = MediaCodec.BufferInfo()
        while (recording.get()) {
            val outIdx = runCatching { codec.dequeueOutputBuffer(info, 10_000) }.getOrDefault(MediaCodec.INFO_TRY_AGAIN_LATER)
            when {
                outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    onTrackFormatReady(isVideo = true, codec.outputFormat)
                }
                outIdx >= 0 -> {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        writeSample(isVideo = true, outBuf, info)
                    }
                    runCatching { codec.releaseOutputBuffer(outIdx, false) }
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
            }
        }
    }

    private fun onTrackFormatReady(isVideo: Boolean, format: MediaFormat) {
        synchronized(muxerLock) {
            val m = muxer ?: return
            if (muxerStarted) return
            if (isVideo && !videoFormatReady) {
                videoTrackIndex = m.addTrack(format)
                videoFormatReady = true
            } else if (!isVideo && !audioFormatReady) {
                audioTrackIndex = m.addTrack(format)
                audioFormatReady = true
            }
            tryStartMuxerLocked()
        }
    }

    private fun tryStartMuxerLocked() {
        val m = muxer ?: return
        if (muxerStarted) return
        val audioReady = !expectAudio || audioFormatReady
        if (videoFormatReady && audioReady) {
            m.start()
            muxerStarted = true
        }
    }

    private fun writeSample(isVideo: Boolean, data: java.nio.ByteBuffer, origInfo: MediaCodec.BufferInfo) {
        synchronized(muxerLock) {
            val m = muxer ?: return
            if (!muxerStarted) return
            val trackIdx = if (isVideo) videoTrackIndex else audioTrackIndex
            if (trackIdx < 0) return

            val info = MediaCodec.BufferInfo()
            val normalizedPts: Long
            if (isVideo) {
                if (firstVideoPtsUs < 0L) firstVideoPtsUs = origInfo.presentationTimeUs
                var pts = (origInfo.presentationTimeUs - firstVideoPtsUs).coerceAtLeast(0L)
                if (lastVideoPtsUs >= 0L && pts <= lastVideoPtsUs) {
                    pts = lastVideoPtsUs + 1_000L
                }
                lastVideoPtsUs = pts
                normalizedPts = pts
            } else {
                if (firstAudioPtsUs < 0L) firstAudioPtsUs = origInfo.presentationTimeUs
                var pts = (origInfo.presentationTimeUs - firstAudioPtsUs).coerceAtLeast(0L)
                if (lastAudioPtsUs >= 0L && pts <= lastAudioPtsUs) {
                    pts = lastAudioPtsUs + 1_000L
                }
                lastAudioPtsUs = pts
                normalizedPts = pts
            }

            info.set(origInfo.offset, origInfo.size, normalizedPts, origInfo.flags)
            runCatching { m.writeSampleData(trackIdx, data, info) }
        }
    }

    fun stopAndSaveToGallery(): RecordingResult? {
        if (!recording.getAndSet(false)) return null

        // Stop & release audio first so AudioRecord is NEVER held open between takes
        audioRecorder?.stop()
        audioRecorder = null

        val codec = videoCodec
        if (codec != null) {
            runCatching { codec.signalEndOfInputStream() }
        }
        runCatching { drainThread?.join(2000) }
        drainThread = null

        if (codec != null) {
            val info = MediaCodec.BufferInfo()
            var tries = 0
            while (tries < 25) {
                tries++
                val idx = runCatching { codec.dequeueOutputBuffer(info, 15_000) }.getOrDefault(-1)
                if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    onTrackFormatReady(isVideo = true, codec.outputFormat)
                } else if (idx >= 0) {
                    val buf = codec.getOutputBuffer(idx)
                    if (buf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        writeSample(isVideo = true, buf, info)
                    }
                    runCatching { codec.releaseOutputBuffer(idx, false) }
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                } else if (idx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (tries > 5) break
                }
            }
            runCatching { codec.stop() }
            runCatching { codec.release() }
        }
        videoCodec = null

        runCatching { inputSurface?.release() }
        inputSurface = null

        var didStart = false
        synchronized(muxerLock) {
            didStart = muxerStarted
            runCatching {
                if (muxerStarted) muxer?.stop()
            }
            runCatching { muxer?.release() }
            muxer = null
            muxerStarted = false
        }

        val temp = outputFile ?: return null
        outputFile = null
        if (!didStart || !temp.exists() || temp.length() < 4096L) {
            temp.delete()
            return null
        }

        val analysis = MediaAnalyzer.analyzeFile(temp)
        val displayName = temp.name
        val savedUri = publishVideoToMediaStore(temp, displayName, analysis.durationMs)
        temp.delete()
        return savedUri?.let { RecordingResult(it, displayName, analysis) }
    }

    private fun publishVideoToMediaStore(file: File, displayName: String, durationMs: Long): Uri? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/LipSyncCam")
            if (durationMs > 0L) put(MediaStore.Video.Media.DURATION, durationMs)
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        return try {
            resolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
            }
            val completeValues = ContentValues().apply {
                put(MediaStore.Video.Media.IS_PENDING, 0)
            }
            resolver.update(uri, completeValues, null, null)
            uri
        } catch (_: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            null
        }
    }

    fun abort() {
        recording.set(false)
        audioRecorder?.stop()
        audioRecorder = null
        runCatching { drainThread?.join(800) }
        drainThread = null
        runCatching { videoCodec?.stop() }
        runCatching { videoCodec?.release() }
        videoCodec = null
        runCatching { inputSurface?.release() }
        inputSurface = null
        synchronized(muxerLock) {
            runCatching { if (muxerStarted) muxer?.stop() }
            runCatching { muxer?.release() }
            muxer = null
            muxerStarted = false
        }
        outputFile?.delete()
        outputFile = null
    }
}
