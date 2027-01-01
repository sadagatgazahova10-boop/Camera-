package com.lipsync.cam60.camera

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.os.Build

/**
 * Safe wrapper for MediaTek / Transsion vendor tags verified on TECNO Camon 30S Pro (CLA6-RU):
 * - com.mediatek.streamingfeature.hfpsMode (0x80080002, int32[1]) = [1]
 * - com.transsion.autoFPSMode (0x900000a5, int32[1]) = [0]
 * - com.mediatek.streamingfeature.recordState (0x80080000, int32[1]) = [0] preview / [1] recording
 */
object VendorKeys {
    const val KEY_HFPS_MODE = "com.mediatek.streamingfeature.hfpsMode"
    const val KEY_AUTO_FPS_MODE = "com.transsion.autoFPSMode"
    const val KEY_RECORD_STATE = "com.mediatek.streamingfeature.recordState"

    const val CHAR_AVAILABLE_HFPS_MODES = "com.mediatek.streamingfeature.availableHfpsModes"
    const val CHAR_AVAILABLE_HFPS_MAX_RES = "com.mediatek.streamingfeature.availableHfpsMaxResolutions"
    const val CHAR_AVAILABLE_HFPS_EIS_MAX_RES = "com.mediatek.streamingfeature.availableHfpsEISMaxResolutions"

    enum class ApplyResult {
        ARRAY_OK,
        SCALAR_FALLBACK_OK,
        UNSUPPORTED,
        FAILED
    }

    data class KeyWriteReport(
        val keyName: String,
        val result: ApplyResult,
        val detail: String
    )

    fun hasRequestKey(characteristics: CameraCharacteristics, name: String): Boolean {
        return runCatching {
            characteristics.availableCaptureRequestKeys.any { it.name == name }
        }.getOrDefault(false)
    }

    fun hasSessionKey(characteristics: CameraCharacteristics, name: String): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                characteristics.availableSessionKeys.any { it.name == name }
            }.getOrDefault(false)
        } else {
            false
        }
    }

    fun findRequestKey(characteristics: CameraCharacteristics, name: String): CaptureRequest.Key<*>? {
        return runCatching {
            characteristics.availableCaptureRequestKeys.firstOrNull { it.name == name }
        }.getOrNull()
    }

    fun findResultKey(characteristics: CameraCharacteristics, name: String): CaptureResult.Key<*>? {
        return runCatching {
            characteristics.availableCaptureResultKeys.firstOrNull { it.name == name }
        }.getOrNull()
    }

    @Suppress("UNCHECKED_CAST")
    fun setIntVendorKey(
        builder: CaptureRequest.Builder,
        characteristics: CameraCharacteristics,
        keyName: String,
        value: Int
    ): KeyWriteReport {
        val availableKey = findRequestKey(characteristics, keyName)
        if (availableKey == null) {
            return KeyWriteReport(keyName, ApplyResult.UNSUPPORTED, "Отсутствует в availableRequestKeys")
        }

        // First try matching exact declared key if possible via IntArray
        val arrayAttempt = runCatching {
            val typedKey = CaptureRequest.Key(keyName, IntArray::class.java)
            builder.set(typedKey, intArrayOf(value))
        }
        if (arrayAttempt.isSuccess) {
            return KeyWriteReport(keyName, ApplyResult.ARRAY_OK, "int32[1]=[$value]")
        }

        // Fallback to Integer scalar if CameraMetadataNative rejects IntArray type
        val scalarAttempt = runCatching {
            val typedKey = CaptureRequest.Key(keyName, Integer::class.java)
            builder.set(typedKey, Integer.valueOf(value))
        }
        if (scalarAttempt.isSuccess) {
            return KeyWriteReport(
                keyName,
                ApplyResult.SCALAR_FALLBACK_OK,
                "Integer($value) fallback after ${arrayAttempt.exceptionOrNull()?.javaClass?.simpleName}"
            )
        }

        // Final fallback: try raw discovered key directly with intArray or Integer
        val rawArrayAttempt = runCatching {
            builder.set(availableKey as CaptureRequest.Key<IntArray>, intArrayOf(value))
        }
        if (rawArrayAttempt.isSuccess) {
            return KeyWriteReport(keyName, ApplyResult.ARRAY_OK, "raw key int32[1]=[$value]")
        }

        val err = scalarAttempt.exceptionOrNull()?.message
            ?: arrayAttempt.exceptionOrNull()?.message
            ?: "unknown"
        return KeyWriteReport(keyName, ApplyResult.FAILED, err)
    }

    fun readIntCharacteristic(characteristics: CameraCharacteristics, name: String): String {
        return runCatching {
            val key = characteristics.keys.firstOrNull { it.name == name } ?: return "нет"
            val value = characteristics.get(key) ?: return "null"
            formatAnyValue(value)
        }.getOrElse { "err: ${it.javaClass.simpleName}" }
    }

    fun readIntResult(result: CaptureResult, characteristics: CameraCharacteristics, name: String): Int? {
        return runCatching {
            val key = findResultKey(characteristics, name) ?: return null
            val v = result.get(key) ?: return null
            when (v) {
                is IntArray -> v.firstOrNull()
                is Int -> v
                is Number -> v.toInt()
                else -> null
            }
        }.getOrNull()
    }

    private fun formatAnyValue(value: Any): String {
        return when (value) {
            is IntArray -> value.joinToString(prefix = "[", postfix = "]")
            is LongArray -> value.joinToString(prefix = "[", postfix = "]")
            is FloatArray -> value.joinToString(prefix = "[", postfix = "]")
            is Array<*> -> value.joinToString(prefix = "[", postfix = "]") { it?.let(::formatAnyValue) ?: "null" }
            else -> value.toString()
        }
    }
}
