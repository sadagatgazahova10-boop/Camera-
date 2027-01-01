package com.lipsync.cam60.camera

import android.hardware.camera2.CameraCharacteristics
import android.util.Log
import com.lipsync.cam60.model.HfpsProfileId
import com.lipsync.cam60.model.ProbeAttemptRecord
import com.lipsync.cam60.model.RenderPipeline
import java.util.concurrent.ConcurrentHashMap

/**
 * Automatic Camera2 HFPS session strategy prober for TECNO Camon 30S Pro (Device 1 / mt6789).
 * Tries profiles A -> B -> C -> D -> E in order until onConfigured succeeds,
 * caches the working profile per (cameraId, pipeline, resolution), and keeps a complete
 * diagnostic record of every attempt and failure reason.
 */
object HfpsSessionProbe {
    const val TAG = "LipSync60"

    data class ProfileSpec(
        val id: HfpsProfileId,
        val targetFps: Int,
        val includeEncoderSurface: Boolean,
        val includeYuvStream: Boolean,
        val includeVipFlip: Boolean,
        val keyValueType: VendorKeys.KeyValueType
    )

    private val winningProfiles = ConcurrentHashMap<String, HfpsProfileId>()

    private fun cacheKey(cameraId: String, pipeline: RenderPipeline, width: Int, height: Int): String {
        return "$cameraId|${pipeline.name}|${width}x$height"
    }

    fun getCachedProfile(cameraId: String, pipeline: RenderPipeline, width: Int, height: Int): HfpsProfileId? {
        return winningProfiles[cacheKey(cameraId, pipeline, width, height)]
    }

    fun rememberWinningProfile(
        cameraId: String,
        pipeline: RenderPipeline,
        width: Int,
        height: Int,
        profileId: HfpsProfileId
    ) {
        if (profileId != HfpsProfileId.E_FALLBACK_30) {
            winningProfiles[cacheKey(cameraId, pipeline, width, height)] = profileId
        }
    }

    fun clearCache() {
        winningProfiles.clear()
    }

    fun buildProbePlan(
        cameraId: String,
        pipeline: RenderPipeline,
        width: Int,
        height: Int,
        wants60: Boolean,
        characteristics: CameraCharacteristics,
        hasEncoderSurface: Boolean
    ): List<ProfileSpec> {
        if (!wants60) {
            return listOf(
                ProfileSpec(
                    id = HfpsProfileId.E_FALLBACK_30,
                    targetFps = 30,
                    includeEncoderSurface = hasEncoderSurface && pipeline == RenderPipeline.DIRECT,
                    includeYuvStream = false,
                    includeVipFlip = false,
                    keyValueType = VendorKeys.KeyValueType.INT_ARRAY_FIRST
                )
            )
        }

        val hasVipFlip = VendorKeys.hasRequestKey(characteristics, VendorKeys.KEY_STREAM_VIP_FLIP)

        val candidates = mutableListOf(
            // Profile A: IntArray, 2 streams (SurfaceTexture 1920x1080 + MediaCodec persistent surface 1920x1080)
            ProfileSpec(
                id = HfpsProfileId.A_INT_ARRAY_2STREAM,
                targetFps = 60,
                includeEncoderSurface = hasEncoderSurface,
                includeYuvStream = false,
                includeVipFlip = false,
                keyValueType = VendorKeys.KeyValueType.INT_ARRAY_FIRST
            ),
            // Profile B: Exact stock com.transsion.camera replica (3 streams + streamVipFlip=0)
            ProfileSpec(
                id = HfpsProfileId.B_STOCK_3STREAM_VIPFLIP,
                targetFps = 60,
                includeEncoderSurface = hasEncoderSurface,
                includeYuvStream = true,
                includeVipFlip = hasVipFlip,
                keyValueType = VendorKeys.KeyValueType.INT_ARRAY_FIRST
            ),
            // Profile C: Scalar Int instead of IntArray, 2 streams
            ProfileSpec(
                id = HfpsProfileId.C_SCALAR_INT_2STREAM,
                targetFps = 60,
                includeEncoderSurface = hasEncoderSurface,
                includeYuvStream = false,
                includeVipFlip = false,
                keyValueType = VendorKeys.KeyValueType.SCALAR_INT_FIRST
            ),
            // Profile D: Single preview stream 1920x1080 + hfpsMode=1 (lightest GL mode stream graph)
            ProfileSpec(
                id = HfpsProfileId.D_SINGLE_PREVIEW_60,
                targetFps = 60,
                includeEncoderSurface = false,
                includeYuvStream = false,
                includeVipFlip = hasVipFlip,
                keyValueType = VendorKeys.KeyValueType.INT_ARRAY_FIRST
            ),
            // Profile E: Safe 30 fps fallback
            ProfileSpec(
                id = HfpsProfileId.E_FALLBACK_30,
                targetFps = 30,
                includeEncoderSurface = hasEncoderSurface && pipeline == RenderPipeline.DIRECT,
                includeYuvStream = false,
                includeVipFlip = false,
                keyValueType = VendorKeys.KeyValueType.INT_ARRAY_FIRST
            )
        )

        // If we already know which 60fps profile succeeded on this device, try it first!
        val cached = getCachedProfile(cameraId, pipeline, width, height)
        if (cached != null) {
            val idx = candidates.indexOfFirst { it.id == cached }
            if (idx > 0) {
                val winner = candidates.removeAt(idx)
                candidates.add(0, winner)
            }
        }

        // Remove duplicate 2-stream attempts if no encoder surface exists (e.g. direct idle preview without persistent surface)
        return if (!hasEncoderSurface) {
            candidates.filterNot {
                it.id == HfpsProfileId.A_INT_ARRAY_2STREAM || it.id == HfpsProfileId.C_SCALAR_INT_2STREAM
            }.distinctBy { it.id }
        } else {
            candidates
        }
    }

    fun recordAttempt(
        history: MutableList<ProbeAttemptRecord>,
        profile: HfpsProfileId,
        succeeded: Boolean,
        detail: String,
        keySummary: String
    ): ProbeAttemptRecord {
        val rec = ProbeAttemptRecord(
            profile = profile,
            succeeded = succeeded,
            detail = detail,
            keySummary = keySummary
        )
        synchronized(history) {
            if (history.size >= 30) history.removeAt(0)
            history.add(rec)
        }
        val msg = "[Probe ${profile.title}] ok=$succeeded | $detail | keys: $keySummary"
        if (succeeded) Log.i(TAG, msg) else Log.w(TAG, msg)
        return rec
    }
}
