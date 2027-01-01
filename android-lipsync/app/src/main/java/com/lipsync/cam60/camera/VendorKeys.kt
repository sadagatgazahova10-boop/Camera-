package com.lipsync.cam60.camera

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.os.Build

/**
 * Safe wrapper for MediaTek / Transsion vendor tags from stock com.transsion.camera dump
 * on TECNO Camon 30S Pro (TECNO-CLA6, Android 16 / API 36, mt6789):
 * - com.mediatek.streamingfeature.hfpsMode (0x80080002, int32[1]) = [1]
 * - com.transsion.autoFPSMode (0x900000a5, int32[1]) = [0]
 * - com.mediatek.streamingfeature.recordState (0x80080000, int32[1]) = [0] preview / [1] record
 * - com.transsion.streamVipFlip (0x90000116, int32[1]) = [0]
 */
object VendorKeys {
    const val KEY_HFPS_MODE = "com.mediatek.streamingfeature.hfpsMode"
    const val KEY_AUTO_FPS_MODE = "com.transsion.autoFPSMode"
    const val KEY_RECORD_STATE = "com.mediatek.streamingfeature.recordState"
    const val KEY_STREAM_VIP_FLIP = "com.transsion.streamVipFlip"

    const val CHAR_AVAILABLE_HFPS_MODES = "com.mediatek.streamingfeature.availableHfpsModes"
    const val CHAR_AVAILABLE_HFPS_MAX_RES = "com.mediatek.streamingfeature.availableHfpsMaxResolutions"
    const val CHAR_AVAILABLE_HFPS_EIS_MAX_RES = "com.mediatek.streamingfeature.availableHfpsEISMaxResolutions"

    enum class KeyValueType {
        INT_ARRAY_FIRST,
        SCALAR_INT_FIRST
    }

    enum class ApplyResult {
        ARRAY_OK,
        SCALAR_OK,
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
        value: Int,
        preferredType: KeyValueType = KeyValueType.INT_ARRAY_FIRST
    ): KeyWriteReport {
        val availableKey = findRequestKey(characteristics, keyName)
            ?: return KeyWriteReport(keyName, ApplyResult.UNSUPPORTED, "Нет в availableRequestKeys")

        val attempts = if (preferredType == KeyValueType.INT_ARRAY_FIRST) {
            listOf("IntArray", "Int", "RawArray", "RawInt")
        } else {
            listOf("Int", "IntArray", "RawInt", "RawArray")
        }

        var lastError = "unknown"
        for (mode in attempts) {
            val res = when (mode) {
                "IntArray" -> runCatching {
                    val key = CaptureRequest.Key(keyName, IntArray::class.java)
                    builder.set(key, intArrayOf(value))
                }
                "Int" -> runCatching {
                    val key = CaptureRequest.Key(keyName, Int::class.javaObjectType)
                    builder.set(key, value)
                }
                "RawArray" -> runCatching {
                    builder.set(availableKey as CaptureRequest.Key<IntArray>, intArrayOf(value))
                }
                else -> runCatching {
                    builder.set(availableKey as CaptureRequest.Key<Int>, value)
                }
            }
            if (res.isSuccess) {
                return if (mode == "IntArray" || mode == "RawArray") {
                    KeyWriteReport(keyName, ApplyResult.ARRAY_OK, "$mode=[$value]")
                } else {
                    KeyWriteReport(keyName, ApplyResult.SCALAR_OK, "$mode=$value")
                }
            } else {
                val ex = res.exceptionOrNull()
                lastError = "${ex?.javaClass?.simpleName}: ${ex?.message}"
            }
        }

        return KeyWriteReport(keyName, ApplyResult.FAILED, lastError)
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
