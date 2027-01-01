package com.lipsync.cam60.camera

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.os.Build
import android.os.SystemClock
import com.lipsync.cam60.model.AudioMode
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Records AAC 48 kHz / 192 kbps audio directly into MediaMuxer without EVER calling requestAudioFocus():
 * - AudioMode.INTERNAL: AudioPlaybackCapture (stereo, USAGE_MEDIA + USAGE_UNKNOWN, NO addMatchingUid
 *   to avoid Android 16 per-app AudioRecord uninitialized bug). Fresh AudioRecord created per take!
 * - AudioMode.MIC: standard MIC capture (mono).
 *
 * Sync offset compensation (syncOffsetMs in -350..+350):
 * - syncOffsetMs < 0: drops first |syncOffsetMs| ms of PCM (never emits negative PTS).
 * - syncOffsetMs > 0: prepends syncOffsetMs ms of zero-filled silence PCM.
 *
 * Silence guard: computes RMS/peak PCM level in real time and invokes onSilenceDetected() if
 * INTERNAL capture delivers absolute digital silence for 1.5s straight.
 */
class AudioTrackRecorder(
    private val audioMode: AudioMode,
    private val mediaProjection: MediaProjection?,
    private val syncOffsetMs: Int = 0,
    private val sampleRate: Int = 48_000,
    private val bitRate: Int = 192_000,
    private val sessionStartRealtimeNs: Long = SystemClock.elapsedRealtimeNanos(),
    private val onFormatChanged: (MediaFormat) -> Unit,
    private val onEncodedSample: (ByteBuffer, MediaCodec.BufferInfo) -> Unit,
    private val onAudioLevel: (Float) -> Unit = {},
    private val onSilenceDetected: () -> Unit = {}
) {
    private var audioRecord: AudioRecord? = null
    private var audioCodec: MediaCodec? = null
    private var workerThread: Thread? = null
    private val running = AtomicBoolean(false)

    private val isStereo = audioMode == AudioMode.INTERNAL
    private val channelCount = if (isStereo) 2 else 1
    private val bytesPerFrame = channelCount * 2 // 16-bit PCM

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (audioMode == AudioMode.MUTE) return false
        return runCatching {
            val channelConfig = if (isStereo) AudioFormat.CHANNEL_IN_STEREO else AudioFormat.CHANNEL_IN_MONO
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                channelConfig,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) return false
            val readBufSize = (minBuf * 2).coerceAtLeast(4096)

            // Always create a brand-new AudioRecord for every take (Android 16 pause/resume fix!)
            val record = if (audioMode == AudioMode.INTERNAL) {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || mediaProjection == null) {
                    return false
                }
                val captureConfig = AudioPlaybackCaptureConfiguration.Builder(mediaProjection)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                    .build()
                val audioFormat = AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(channelConfig)
                    .build()
                AudioRecord.Builder()
                    .setAudioPlaybackCaptureConfig(captureConfig)
                    .setAudioFormat(audioFormat)
                    .setBufferSizeInBytes(readBufSize)
                    .build()
            } else {
                AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    sampleRate,
                    channelConfig,
                    AudioFormat.ENCODING_PCM_16BIT,
                    readBufSize
                )
            }

            if (record.state != AudioRecord.STATE_INITIALIZED) {
                record.release()
                return false
            }

            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channelCount).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, readBufSize * 2)
            }
            val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()

            audioRecord = record
            audioCodec = codec
            running.set(true)
            record.startRecording()

            workerThread = Thread({ encodeLoop(record, codec, readBufSize) }, "LipSyncAudioThread").apply {
                priority = Thread.MAX_PRIORITY - 2
                start()
            }
            true
        }.getOrDefault(false)
    }

    private fun encodeLoop(record: AudioRecord, codec: MediaCodec, bufSize: Int) {
        val pcmBuffer = ByteArray(bufSize)
        val bufferInfo = MediaCodec.BufferInfo()

        val clampedOffsetMs = syncOffsetMs.coerceIn(-350, 350)
        var bytesToSkip: Long = if (clampedOffsetMs < 0) {
            (abs(clampedOffsetMs).toLong() * sampleRate / 1000L) * bytesPerFrame
        } else 0L
        var silenceBytesRemaining: Long = if (clampedOffsetMs > 0) {
            (clampedOffsetMs.toLong() * sampleRate / 1000L) * bytesPerFrame
        } else 0L

        var totalFramesQueued = 0L
        var lastLevelEmitMs = 0L
        val captureStartMs = SystemClock.elapsedRealtime()
        var lastNonZeroSignalMs = captureStartMs
        var silenceWarningSent = false

        // Feed leading silence first if positive syncOffsetMs
        if (silenceBytesRemaining > 0L && running.get()) {
            val zeroChunk = ByteArray(minOf(bufSize, 4096))
            while (silenceBytesRemaining > 0L && running.get()) {
                val chunkLen = minOf(zeroChunk.size.toLong(), silenceBytesRemaining).toInt()
                val alignedLen = (chunkLen / bytesPerFrame) * bytesPerFrame
                if (alignedLen <= 0) break
                queuePcmChunk(codec, zeroChunk, 0, alignedLen, totalFramesQueued)
                totalFramesQueued += alignedLen / bytesPerFrame
                silenceBytesRemaining -= alignedLen
                drainCodec(codec, bufferInfo, endOfStream = false)
            }
        }

        while (running.get()) {
            val bytesRead = record.read(pcmBuffer, 0, pcmBuffer.size)
            if (bytesRead > 0) {
                val alignedRead = (bytesRead / bytesPerFrame) * bytesPerFrame
                if (alignedRead <= 0) continue

                // Compute RMS & peak level for UI meter + silence detection
                val (rmsNorm, peakAbs) = measurePcm(pcmBuffer, alignedRead)
                val nowMs = SystemClock.elapsedRealtime()
                if (peakAbs > 2) {
                    lastNonZeroSignalMs = nowMs
                }
                if (nowMs - lastLevelEmitMs >= 80L) {
                    lastLevelEmitMs = nowMs
                    onAudioLevel(rmsNorm)
                }
                if (audioMode == AudioMode.INTERNAL &&
                    !silenceWarningSent &&
                    nowMs - captureStartMs >= 1500L &&
                    nowMs - lastNonZeroSignalMs >= 1500L
                ) {
                    silenceWarningSent = true
                    onSilenceDetected()
                }

                // Apply negative syncOffsetMs by skipping leading PCM bytes (no negative PTS!)
                var startOff = 0
                var lenToQueue = alignedRead
                if (bytesToSkip > 0L) {
                    val skipped = minOf(bytesToSkip, lenToQueue.toLong()).toInt()
                    bytesToSkip -= skipped
                    startOff += skipped
                    lenToQueue -= skipped
                }

                if (lenToQueue > 0) {
                    queuePcmChunk(codec, pcmBuffer, startOff, lenToQueue, totalFramesQueued)
                    totalFramesQueued += lenToQueue / bytesPerFrame
                }
            }
            drainCodec(codec, bufferInfo, endOfStream = false)
        }

        onAudioLevel(0f)

        // Flush EOS cleanly
        runCatching {
            val eosPtsUs = (totalFramesQueued * 1_000_000L) / sampleRate
            val inIdx = codec.dequeueInputBuffer(10_000)
            if (inIdx >= 0) {
                codec.queueInputBuffer(inIdx, 0, 0, eosPtsUs.coerceAtLeast(0L), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            }
            drainCodec(codec, bufferInfo, endOfStream = true)
        }
    }

    private fun queuePcmChunk(
        codec: MediaCodec,
        src: ByteArray,
        offset: Int,
        length: Int,
        framesQueuedSoFar: Long
    ) {
        val inIdx = codec.dequeueInputBuffer(10_000)
        if (inIdx < 0) return
        val inBuf = codec.getInputBuffer(inIdx) ?: return
        inBuf.clear()
        val copyLen = minOf(length, inBuf.remaining())
        inBuf.put(src, offset, copyLen)
        val ptsUs = ((framesQueuedSoFar * 1_000_000L) / sampleRate).coerceAtLeast(0L)
        // Guard against any rare clock anomaly while keeping strictly monotonic sample timing
        val maxReasonableWallUs = ((SystemClock.elapsedRealtimeNanos() - sessionStartRealtimeNs) / 1000L)
            .coerceAtLeast(ptsUs)
        val finalPtsUs = if (ptsUs <= maxReasonableWallUs + 500_000L) ptsUs else maxReasonableWallUs
        codec.queueInputBuffer(inIdx, 0, copyLen, finalPtsUs, 0)
    }

    private fun measurePcm(buf: ByteArray, byteCount: Int): Pair<Float, Int> {
        val sampleCount = byteCount / 2
        if (sampleCount <= 0) return 0f to 0
        val bb = ByteBuffer.wrap(buf, 0, byteCount).order(ByteOrder.LITTLE_ENDIAN)
        var sumSq = 0.0
        var peak = 0
        for (i in 0 until sampleCount) {
            val s = bb.short.toInt()
            val a = abs(s)
            if (a > peak) peak = a
            sumSq += s.toDouble() * s.toDouble()
        }
        val rms = sqrt(sumSq / sampleCount) / 32768.0
        val normalized = (rms * 3.2).toFloat().coerceIn(0f, 1f)
        return normalized to peak
    }

    private fun drainCodec(codec: MediaCodec, info: MediaCodec.BufferInfo, endOfStream: Boolean) {
        var loops = 0
        while (loops < 32) {
            loops++
            val outIdx = runCatching {
                codec.dequeueOutputBuffer(info, if (endOfStream) 10_000 else 0)
            }.getOrDefault(MediaCodec.INFO_TRY_AGAIN_LATER)
            when {
                outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) return
                }
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    onFormatChanged(codec.outputFormat)
                }
                outIdx >= 0 -> {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        onEncodedSample(outBuf, info)
                    }
                    runCatching { codec.releaseOutputBuffer(outIdx, false) }
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return
                }
            }
        }
    }

    fun stop() {
        running.set(false)
        runCatching { workerThread?.join(1500) }
        workerThread = null
        runCatching { audioRecord?.stop() }
        runCatching { audioRecord?.release() }
        audioRecord = null
        runCatching { audioCodec?.stop() }
        runCatching { audioCodec?.release() }
        audioCodec = null
    }
}
