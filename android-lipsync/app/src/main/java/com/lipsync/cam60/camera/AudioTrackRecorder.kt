package com.lipsync.cam60.camera

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaRecorder
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Records AAC 48 kHz / 192 kbps audio directly from MIC via AudioRecord + MediaCodec.
 * IMPORTANT: Intentionally NEVER calls AudioManager.requestAudioFocus(), so background music
 * apps (Spotify, Yandex Music, local players) keep playing without interruption during lip-sync!
 */
class AudioTrackRecorder(
    private val sampleRate: Int = 48_000,
    private val bitRate: Int = 192_000,
    private val onFormatChanged: (MediaFormat) -> Unit,
    private val onEncodedSample: (ByteBuffer, MediaCodec.BufferInfo) -> Unit
) {
    private var audioRecord: AudioRecord? = null
    private var audioCodec: MediaCodec? = null
    private var workerThread: Thread? = null
    private val running = AtomicBoolean(false)

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        return runCatching {
            val channelConfig = AudioFormat.CHANNEL_IN_MONO
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                channelConfig,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) return false
            val readBufSize = (minBuf * 2).coerceAtLeast(4096)

            val record = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                channelConfig,
                AudioFormat.ENCODING_PCM_16BIT,
                readBufSize
            )
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                record.release()
                return false
            }

            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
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
        var totalSamples = 0L
        val startNs = System.nanoTime()

        while (running.get()) {
            val bytesRead = record.read(pcmBuffer, 0, pcmBuffer.size)
            if (bytesRead > 0) {
                val inIdx = codec.dequeueInputBuffer(10_000)
                if (inIdx >= 0) {
                    val inBuf = codec.getInputBuffer(inIdx)
                    inBuf?.clear()
                    inBuf?.put(pcmBuffer, 0, bytesRead)
                    val ptsUs = (totalSamples * 1_000_000L) / sampleRate
                    val samplesRead = bytesRead / 2L
                    totalSamples += samplesRead
                    codec.queueInputBuffer(inIdx, 0, bytesRead, ptsUs.coerceAtLeast((System.nanoTime() - startNs) / 1000L - 40_000L), 0)
                }
            }
            drainCodec(codec, bufferInfo, endOfStream = false)
        }

        // Send EOS cleanly
        runCatching {
            val inIdx = codec.dequeueInputBuffer(10_000)
            if (inIdx >= 0) {
                codec.queueInputBuffer(inIdx, 0, 0, (totalSamples * 1_000_000L) / sampleRate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            }
            drainCodec(codec, bufferInfo, endOfStream = true)
        }
    }

    private fun drainCodec(codec: MediaCodec, info: MediaCodec.BufferInfo, endOfStream: Boolean) {
        var loops = 0
        while (loops < 32) {
            loops++
            val outIdx = codec.dequeueOutputBuffer(info, if (endOfStream) 10_000 else 0)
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
                    codec.releaseOutputBuffer(outIdx, false)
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
