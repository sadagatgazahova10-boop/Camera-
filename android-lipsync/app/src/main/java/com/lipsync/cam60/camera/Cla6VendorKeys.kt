package com.lipsync.cam60.camera

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.os.Build
import com.lipsync.cam60.model.Cla6HalConfig

/**
 * Verified vendor keys table for TECNO Camon 30S Pro (TECNO-CLA6, Android 16 / API 36, mt6789)
 * sourced from live `cla6_camera_full.txt` camera dump.
 *
 * Rules:
 * - Always check availability in availableCaptureRequestKeys / availableSessionKeys per device.
 * - `customizedTorchDuty` (0x800e0006) is strictly BYTE (ByteArray first, java.lang.Byte fallback).
 * - Read-only telemetry keys (Section D) must ONLY be read from CaptureResult.
 * - Dead keys (HDR/trackingAF/mfb/ais/streamVipFlip) are never written blindly.
 */
object Cla6VendorKeys {

    // ---- A. Core 60 fps & sharpness ----
    const val KEY_HFPS_MODE = "com.mediatek.streamingfeature.hfpsMode"               // 0x80080002 int32 (ses+req)
    const val KEY_AUTO_FPS_MODE = "com.transsion.autoFPSMode"                        // 0x900000a5 int32 (req)
    const val KEY_RECORD_STATE = "com.mediatek.streamingfeature.recordState"         // 0x80080000 int32 (req/res)
    const val KEY_3DNR_MODE = "com.mediatek.nrfeature.3dnrmode"                      // 0x80010000 int32 (req/res)
    const val KEY_FORCE_FACE_3A = "com.mediatek.facefeature.forceface3a"             // 0x80000009 int32 (req/res)
    const val KEY_EYE_DETECTION = "com.transsion.eyeDetection"                       // 0x900000a2 int32 (req)
    const val KEY_HUMAN_DETECTION = "com.transsion.humanDetectionEnable"             // 0x900000d6 int32 (req)
    const val KEY_VIDEO_FLIP = "com.transsion.videoflip"                             // 0x900000e5 int32 (req)
    const val KEY_YUV_FLIP = "com.transsion.yuvflip"                                 // 0x90000082 int32 (req)

    // ---- B. Light & dual front flash (Device 1) ----
    const val KEY_CUSTOMIZED_TORCH_DUTY = "com.mediatek.flashfeature.customizedTorchDuty" // 0x800e0006 BYTE (req) 0..100
    const val KEY_FLASH_LUMINANCE = "com.transsion.flashLuminanceValue"              // 0x900000f2 int32 (req) 0,10,100
    const val KEY_FRONT_DUAL_FLASH_TEMP = "com.transsion.frontDualFlashColorTemp"    // 0x900000f6 int32 (req)
    const val KEY_FRONT_DUAL_FLASH_STRENGTH = "com.transsion.frontDualFlashStrengthMode" // 0x900000f7 int32 (req)
    const val KEY_RING_FLASHLIGHT = "com.transsion.ringflashlight"                   // 0x900000f4 int32 (req) 0,1
    const val KEY_SCREEN_TORCH_STATUS = "com.transsion.screentorchstatus"            // 0x90000057 int32 (req) 0,1,2

    // ---- C. Pro / experimental modes ----
    const val KEY_SMVR_MODE = "com.mediatek.smvrfeature.smvrMode"                    // 0x800f0000 int32 (ses+req) 720p 120fps
    const val KEY_FACE_BEAUTY_MODE = "com.transsion.faceBeautyMode"                  // 0x90000000 int32 (req) 0..11
    const val KEY_FACE_BEAUTY_LEVEL = "com.transsion.faceBeautyLevel"                // 0x90000002 int32 (req) 0..6
    const val KEY_SKIN_OPT_MODE = "com.transsion.skinOptimizationMode"               // 0x9000012a int32 (req) 0,1
    const val KEY_BEF_MAKEUP_VIDEO = "com.transsion.BefMakeUpVideoMode"              // 0x9000008e int32 (req) 0,1
    const val KEY_SINGLE_BLUR_MODE = "com.transsion.singleblurMode"                  // 0x90000069 int32 (req) 0,1
    const val KEY_SINGLE_BLUR_LEVEL = "com.transsion.singleblurlevel"                // 0x9000006b int32 (req) 1..10
    const val KEY_HUMAN_LIGHT_MODE = "com.transsion.humanlightMode"                  // 0x9000007d int32 (req) 0,1
    const val KEY_SUPER_NIGHT_VIDEO = "com.transsion.videoTranYUVSuperNightMode"     // 0x90000086 int32 (req) 0,1
    const val KEY_CAMKIT_NIGHT_MODE = "com.transsion.camkitNightMode"                // 0x9000011b int32 (req) 0,1,2
    const val KEY_ANTI_VIDEO_MODE = "com.transsion.antivideoMode"                    // 0x900000dd int32 (ses+req) 0,1
    const val KEY_ZOOM_EIS_MODE = "com.transsion.zoomEisMode"                        // 0x900000de int32 (ses+req) 0,1 (30fps)
    const val KEY_TRAN_OIS_MODE = "com.transsion.tranOisMode"                        // 0x900000d2 int32 (Device 0 req) 0,1,2
    const val KEY_SINGLE_YUV_NR_MODE = "com.mediatek.control.capture.singleYuvNr.mode" // 0x800b001e int32 (ses+req)
    const val KEY_IN_SENSOR_ZOOM_MODE = "com.mediatek.control.capture.inSensorZoom.mode" // 0x800b001f int32 (req)
    const val KEY_REMOSAIC_ENABLE = "com.mediatek.control.capture.remosaicenable"    // 0x800b0006 int32 (req)

    // ---- D. Read-only ISP telemetry (CaptureResult.Key ONLY!) ----
    const val RES_AE_LUX_INDEX = "com.mediatek.3afeature.aeLuxIndex"                 // 0x80060011 int32 (res-only)
    const val RES_AWB_CCT = "com.mediatek.3afeature.awbCct"                          // 0x8006000d int32 (res-only)
    const val RES_COLOR_TEMP_VALUE = "com.transsion.colorTemperatureValue"           // 0x900000bc int32 (res-only)
    const val RES_BRIGHTNESS_VALUE = "com.transsion.brightnessValue"                 // 0x900000bb int32 (res)
    const val RES_AE_AVG_BRIGHTNESS = "com.mediatek.3afeature.aeAverageBrightness"   // 0x80060006 int32 (res-only)

    fun availableRequestKeyNames(chars: CameraCharacteristics): Set<String> {
        return runCatching {
            chars.availableCaptureRequestKeys.map { it.name }.toSet()
        }.getOrDefault(emptySet())
    }

    fun availableSessionKeyNames(chars: CameraCharacteristics): Set<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                chars.availableSessionKeys.map { it.name }.toSet()
            }.getOrDefault(emptySet())
        } else {
            emptySet()
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun setIntKeySafe(
        builder: CaptureRequest.Builder,
        chars: CameraCharacteristics,
        keyName: String,
        value: Int
    ): String {
        val avail = VendorKeys.findRequestKey(chars, keyName) ?: return "нет ключа"
        val attempts = listOf(
            { builder.set(CaptureRequest.Key(keyName, IntArray::class.java), intArrayOf(value)) },
            { builder.set(CaptureRequest.Key(keyName, Int::class.javaObjectType), value) },
            { builder.set(avail as CaptureRequest.Key<IntArray>, intArrayOf(value)) },
            { builder.set(avail as CaptureRequest.Key<Int>, value) }
        )
        val labels = listOf("IntArray", "Int", "RawArray", "RawInt")
        for (i in attempts.indices) {
            val r = runCatching { attempts[i]() }
            if (r.isSuccess) return "OK ${labels[i]}=$value"
        }
        return "ERR"
    }

    @Suppress("UNCHECKED_CAST")
    fun setByteKeySafe(
        builder: CaptureRequest.Builder,
        chars: CameraCharacteristics,
        keyName: String,
        value: Int
    ): String {
        val avail = VendorKeys.findRequestKey(chars, keyName) ?: return "нет ключа"
        val byteVal = value.coerceIn(0, 127).toByte()
        val attempts = listOf(
            { builder.set(CaptureRequest.Key(keyName, ByteArray::class.java), byteArrayOf(byteVal)) },
            { builder.set(CaptureRequest.Key(keyName, Byte::class.javaObjectType), byteVal) },
            { builder.set(avail as CaptureRequest.Key<ByteArray>, byteArrayOf(byteVal)) },
            { builder.set(avail as CaptureRequest.Key<Byte>, byteVal) }
        )
        val labels = listOf("ByteArray", "Byte", "RawByteArray", "RawByte")
        for (i in attempts.indices) {
            val r = runCatching { attempts[i]() }
            if (r.isSuccess) return "OK ${labels[i]}=${byteVal.toInt()}"
        }
        return "ERR"
    }

    fun readIntResultSafe(result: CaptureResult, chars: CameraCharacteristics, keyName: String): Int? {
        return VendorKeys.readIntResult(result, chars, keyName)
    }

    /**
     * Applies all enabled CLA6 vendor keys for sessionParameters or repeating CaptureRequest.
     * Returns a map of short key label -> status string for HAL diagnostics.
     */
    fun applyConfig(
        builder: CaptureRequest.Builder,
        chars: CameraCharacteristics,
        cameraId: String,
        config: Cla6HalConfig,
        isFront: Boolean,
        isLipSyncMode: Boolean,
        isSlowMo120: Boolean,
        isPhotoMode: Boolean,
        isSessionParams: Boolean
    ): Map<String, String> {
        val reports = LinkedHashMap<String, String>()
        val reqNames = availableRequestKeyNames(chars)
        val sesNames = availableSessionKeyNames(chars)

        fun canWrite(name: String): Boolean {
            return if (isSessionParams) {
                sesNames.contains(name) || reqNames.contains(name)
            } else {
                reqNames.contains(name)
            }
        }

        // Standard face detection when eye/face AF is active
        if (config.forceFace3A || config.eyeDetection || isLipSyncMode) {
            runCatching {
                val modes = chars.get(CameraCharacteristics.STATISTICS_INFO_AVAILABLE_FACE_DETECT_MODES)
                if (modes != null && modes.contains(CaptureRequest.STATISTICS_FACE_DETECT_MODE_SIMPLE)) {
                    builder.set(
                        CaptureRequest.STATISTICS_FACE_DETECT_MODE,
                        CaptureRequest.STATISTICS_FACE_DETECT_MODE_SIMPLE
                    )
                }
            }
        }

        // A. Core sharpness & face/eye AF
        if (canWrite(KEY_3DNR_MODE)) {
            val v = if (config.nr3dOff) 0 else 1
            reports["3dnrmode"] = setIntKeySafe(builder, chars, KEY_3DNR_MODE, v)
        }
        if (canWrite(KEY_FORCE_FACE_3A)) {
            val v = if (config.forceFace3A) 1 else 0
            reports["forceface3a"] = setIntKeySafe(builder, chars, KEY_FORCE_FACE_3A, v)
        }
        if (canWrite(KEY_EYE_DETECTION)) {
            val v = if (config.eyeDetection) 1 else 0
            reports["eyeDetection"] = setIntKeySafe(builder, chars, KEY_EYE_DETECTION, v)
        }
        if (canWrite(KEY_HUMAN_DETECTION)) {
            reports["humanDetection"] = setIntKeySafe(builder, chars, KEY_HUMAN_DETECTION, if (config.humanDetection) 1 else 0)
        }
        if (canWrite(KEY_VIDEO_FLIP)) {
            reports["videoflip"] = setIntKeySafe(builder, chars, KEY_VIDEO_FLIP, if (config.hwVideoFlip) 1 else 0)
        }
        if (canWrite(KEY_YUV_FLIP)) {
            reports["yuvflip"] = setIntKeySafe(builder, chars, KEY_YUV_FLIP, if (config.hwYuvFlip) 1 else 0)
        }

        // B. Light & dual front flash (Device 1 focus, safely checked on both cameras)
        if (!isSessionParams) {
            if (canWrite(KEY_CUSTOMIZED_TORCH_DUTY) && config.torchDutyPercent > 0) {
                reports["torchDuty"] = setByteKeySafe(builder, chars, KEY_CUSTOMIZED_TORCH_DUTY, config.torchDutyPercent)
            }
            if (canWrite(KEY_FLASH_LUMINANCE)) {
                reports["flashLum"] = setIntKeySafe(builder, chars, KEY_FLASH_LUMINANCE, config.flashLuminanceValue)
            }
            if (isFront && canWrite(KEY_FRONT_DUAL_FLASH_TEMP) && config.frontDualFlashColorTemp > 0) {
                reports["dualFlashTemp"] = setIntKeySafe(builder, chars, KEY_FRONT_DUAL_FLASH_TEMP, config.frontDualFlashColorTemp)
            }
            if (isFront && canWrite(KEY_FRONT_DUAL_FLASH_STRENGTH) && config.frontDualFlashStrengthMode > 0) {
                reports["dualFlashStr"] = setIntKeySafe(builder, chars, KEY_FRONT_DUAL_FLASH_STRENGTH, config.frontDualFlashStrengthMode)
            }
            if (canWrite(KEY_RING_FLASHLIGHT)) {
                reports["ringFlash"] = setIntKeySafe(builder, chars, KEY_RING_FLASHLIGHT, if (config.ringFlashlightVendor) 1 else 0)
            }
            if (canWrite(KEY_SCREEN_TORCH_STATUS)) {
                reports["screenTorch"] = setIntKeySafe(builder, chars, KEY_SCREEN_TORCH_STATUS, config.screenTorchStatus)
            }
        }

        // C. SMVR 120 fps (MUST go into both sessionParameters and repeating request!)
        if (canWrite(KEY_SMVR_MODE) && (isSlowMo120 || isSessionParams)) {
            val smvrVal = if (isSlowMo120 && !isPhotoMode) 1 else 0
            reports["smvrMode"] = setIntKeySafe(builder, chars, KEY_SMVR_MODE, smvrVal)
        }

        // C. Session-level experimental keys
        if (canWrite(KEY_ANTI_VIDEO_MODE) && config.antiVideoMode) {
            reports["antivideoMode"] = setIntKeySafe(builder, chars, KEY_ANTI_VIDEO_MODE, 1)
        }
        if (canWrite(KEY_ZOOM_EIS_MODE) && config.zoomEisMode && !isSlowMo120) {
            reports["zoomEisMode"] = setIntKeySafe(builder, chars, KEY_ZOOM_EIS_MODE, 1)
        }
        if (canWrite(KEY_SINGLE_YUV_NR_MODE) && (isPhotoMode || config.singleYuvNrMode > 0)) {
            reports["singleYuvNr"] = setIntKeySafe(builder, chars, KEY_SINGLE_YUV_NR_MODE, config.singleYuvNrMode)
        }

        // C. Request-level pro/experimental keys
        if (!isSessionParams) {
            if (canWrite(KEY_FACE_BEAUTY_MODE) && config.faceBeautyMode > 0) {
                reports["faceBeautyMode"] = setIntKeySafe(builder, chars, KEY_FACE_BEAUTY_MODE, config.faceBeautyMode)
                if (canWrite(KEY_FACE_BEAUTY_LEVEL)) {
                    reports["faceBeautyLevel"] = setIntKeySafe(builder, chars, KEY_FACE_BEAUTY_LEVEL, config.faceBeautyLevel)
                }
            }
            if (canWrite(KEY_SKIN_OPT_MODE) && config.skinOptimizationMode) {
                reports["skinOpt"] = setIntKeySafe(builder, chars, KEY_SKIN_OPT_MODE, 1)
            }
            if (canWrite(KEY_BEF_MAKEUP_VIDEO) && config.befMakeUpVideoMode) {
                reports["befMakeUp"] = setIntKeySafe(builder, chars, KEY_BEF_MAKEUP_VIDEO, 1)
            }
            if (canWrite(KEY_SINGLE_BLUR_MODE) && config.singleBlurMode) {
                reports["singleBlur"] = setIntKeySafe(builder, chars, KEY_SINGLE_BLUR_MODE, 1)
                if (canWrite(KEY_SINGLE_BLUR_LEVEL)) {
                    reports["singleBlurLvl"] = setIntKeySafe(builder, chars, KEY_SINGLE_BLUR_LEVEL, config.singleBlurLevel.coerceIn(1, 10))
                }
            }
            if (canWrite(KEY_HUMAN_LIGHT_MODE) && config.humanLightMode) {
                reports["humanLight"] = setIntKeySafe(builder, chars, KEY_HUMAN_LIGHT_MODE, 1)
            }
            if (canWrite(KEY_SUPER_NIGHT_VIDEO) && config.superNightVideoMode) {
                reports["superNight"] = setIntKeySafe(builder, chars, KEY_SUPER_NIGHT_VIDEO, 1)
            }
            if (canWrite(KEY_CAMKIT_NIGHT_MODE) && config.camkitNightMode > 0) {
                reports["camkitNight"] = setIntKeySafe(builder, chars, KEY_CAMKIT_NIGHT_MODE, config.camkitNightMode)
            }
            // tranOisMode is strictly Device 0 only!
            if (cameraId == "0" && !isFront && canWrite(KEY_TRAN_OIS_MODE)) {
                reports["tranOisMode"] = setIntKeySafe(builder, chars, KEY_TRAN_OIS_MODE, config.tranOisMode)
            }
            if (canWrite(KEY_IN_SENSOR_ZOOM_MODE) && config.inSensorZoomMode) {
                reports["inSensorZoom"] = setIntKeySafe(builder, chars, KEY_IN_SENSOR_ZOOM_MODE, 1)
            }
            if (isPhotoMode && canWrite(KEY_REMOSAIC_ENABLE) && config.remosaic50MpEnabled) {
                reports["remosaic50Mp"] = setIntKeySafe(builder, chars, KEY_REMOSAIC_ENABLE, 1)
            }
        }

        return reports
    }
}

/**
 * SharedPreferences persistence for Cla6HalConfig.
 */
object Cla6HalPrefs {
    private const val PREFS_NAME = "cla6_hal_config"

    fun load(context: Context): Cla6HalConfig {
        val p = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return Cla6HalConfig(
            nr3dOff = p.getBoolean("nr3dOff", true),
            forceFace3A = p.getBoolean("forceFace3A", true),
            eyeDetection = p.getBoolean("eyeDetection", true),
            humanDetection = p.getBoolean("humanDetection", false),
            hwVideoFlip = p.getBoolean("hwVideoFlip", false),
            hwYuvFlip = p.getBoolean("hwYuvFlip", false),
            torchDutyPercent = p.getInt("torchDutyPercent", 0).coerceIn(0, 100),
            flashLuminanceValue = p.getInt("flashLuminanceValue", 0),
            frontDualFlashColorTemp = p.getInt("frontDualFlashColorTemp", 0).coerceIn(0, 2),
            frontDualFlashStrengthMode = p.getInt("frontDualFlashStrengthMode", 0).coerceIn(0, 2),
            ringFlashlightVendor = p.getBoolean("ringFlashlightVendor", false),
            screenTorchStatus = p.getInt("screenTorchStatus", 0).coerceIn(0, 2),
            faceBeautyMode = p.getInt("faceBeautyMode", 0).coerceIn(0, 11),
            faceBeautyLevel = p.getInt("faceBeautyLevel", 0).coerceIn(0, 6),
            skinOptimizationMode = p.getBoolean("skinOptimizationMode", false),
            befMakeUpVideoMode = p.getBoolean("befMakeUpVideoMode", false),
            singleBlurMode = p.getBoolean("singleBlurMode", false),
            singleBlurLevel = p.getInt("singleBlurLevel", 5).coerceIn(1, 10),
            humanLightMode = p.getBoolean("humanLightMode", false),
            superNightVideoMode = p.getBoolean("superNightVideoMode", false),
            camkitNightMode = p.getInt("camkitNightMode", 0).coerceIn(0, 2),
            antiVideoMode = p.getBoolean("antiVideoMode", false),
            zoomEisMode = p.getBoolean("zoomEisMode", false),
            tranOisMode = p.getInt("tranOisMode", 0).coerceIn(0, 2),
            singleYuvNrMode = p.getInt("singleYuvNrMode", 0).coerceIn(0, 2),
            inSensorZoomMode = p.getBoolean("inSensorZoomMode", false),
            remosaic50MpEnabled = p.getBoolean("remosaic50MpEnabled", false),
            showIspTelemetry = p.getBoolean("showIspTelemetry", false)
        )
    }

    fun save(context: Context, c: Cla6HalConfig) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean("nr3dOff", c.nr3dOff)
            .putBoolean("forceFace3A", c.forceFace3A)
            .putBoolean("eyeDetection", c.eyeDetection)
            .putBoolean("humanDetection", c.humanDetection)
            .putBoolean("hwVideoFlip", c.hwVideoFlip)
            .putBoolean("hwYuvFlip", c.hwYuvFlip)
            .putInt("torchDutyPercent", c.torchDutyPercent)
            .putInt("flashLuminanceValue", c.flashLuminanceValue)
            .putInt("frontDualFlashColorTemp", c.frontDualFlashColorTemp)
            .putInt("frontDualFlashStrengthMode", c.frontDualFlashStrengthMode)
            .putBoolean("ringFlashlightVendor", c.ringFlashlightVendor)
            .putInt("screenTorchStatus", c.screenTorchStatus)
            .putInt("faceBeautyMode", c.faceBeautyMode)
            .putInt("faceBeautyLevel", c.faceBeautyLevel)
            .putBoolean("skinOptimizationMode", c.skinOptimizationMode)
            .putBoolean("befMakeUpVideoMode", c.befMakeUpVideoMode)
            .putBoolean("singleBlurMode", c.singleBlurMode)
            .putInt("singleBlurLevel", c.singleBlurLevel)
            .putBoolean("humanLightMode", c.humanLightMode)
            .putBoolean("superNightVideoMode", c.superNightVideoMode)
            .putInt("camkitNightMode", c.camkitNightMode)
            .putBoolean("antiVideoMode", c.antiVideoMode)
            .putBoolean("zoomEisMode", c.zoomEisMode)
            .putInt("tranOisMode", c.tranOisMode)
            .putInt("singleYuvNrMode", c.singleYuvNrMode)
            .putBoolean("inSensorZoomMode", c.inSensorZoomMode)
            .putBoolean("remosaic50MpEnabled", c.remosaic50MpEnabled)
            .putBoolean("showIspTelemetry", c.showIspTelemetry)
            .apply()
    }
}
