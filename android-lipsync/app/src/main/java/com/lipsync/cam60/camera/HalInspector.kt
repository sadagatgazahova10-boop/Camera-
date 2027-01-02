package com.lipsync.cam60.camera

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import com.lipsync.cam60.model.CameraDeviceReport
import com.lipsync.cam60.model.HalDiagnosticState

object HalInspector {

    fun inspectAllCameras(cameraManager: CameraManager): List<CameraDeviceReport> {
        val reports = mutableListOf<CameraDeviceReport>()
        val ids = runCatching { cameraManager.cameraIdList }.getOrDefault(emptyArray())

        for (id in ids) {
            val c = runCatching { cameraManager.getCameraCharacteristics(id) }.getOrNull() ?: continue
            val facing = when (c.get(CameraCharacteristics.LENS_FACING)) {
                CameraCharacteristics.LENS_FACING_FRONT -> "FRONT"
                CameraCharacteristics.LENS_FACING_BACK -> "BACK"
                CameraCharacteristics.LENS_FACING_EXTERNAL -> "EXTERNAL"
                else -> "UNKNOWN"
            }
            val level = when (c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "EXTERNAL"
                else -> "UNKNOWN"
            }
            val hasFlash = c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            val caps = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
            val perFrame = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR) ||
                c.get(CameraCharacteristics.SYNC_MAX_LATENCY) == CameraCharacteristics.SYNC_MAX_LATENCY_PER_FRAME_CONTROL

            val aeRanges = c.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                ?.joinToString(", ") { "[${it.lower},${it.upper}]" } ?: "—"

            val sessionKeyNames = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                runCatching { c.availableSessionKeys.map { it.name } }.getOrDefault(emptyList())
            } else {
                emptyList()
            }

            val relevantSessionKeys = sessionKeyNames.filter {
                it.contains("hfps", ignoreCase = true) ||
                    it.contains("autoFPS", ignoreCase = true) ||
                    it.contains("recordState", ignoreCase = true) ||
                    it.contains("vipFlip", ignoreCase = true) ||
                    it.contains("aeTargetFpsRange", ignoreCase = true)
            }

            reports += CameraDeviceReport(
                cameraId = id,
                facing = facing,
                hardwareLevel = level,
                hasFlash = hasFlash,
                perFrameControl = perFrame,
                aeFpsRanges = aeRanges,
                hasHfpsModeKey = VendorKeys.hasRequestKey(c, VendorKeys.KEY_HFPS_MODE),
                hasAutoFpsKey = VendorKeys.hasRequestKey(c, VendorKeys.KEY_AUTO_FPS_MODE),
                hasRecordStateKey = VendorKeys.hasRequestKey(c, VendorKeys.KEY_RECORD_STATE),
                hasVipFlipKey = VendorKeys.hasRequestKey(c, VendorKeys.KEY_STREAM_VIP_FLIP),
                hfpsModes = VendorKeys.readIntCharacteristic(c, VendorKeys.CHAR_AVAILABLE_HFPS_MODES),
                hfpsMaxResolutions = VendorKeys.readIntCharacteristic(c, VendorKeys.CHAR_AVAILABLE_HFPS_MAX_RES),
                hfpsEisMaxResolutions = VendorKeys.readIntCharacteristic(c, VendorKeys.CHAR_AVAILABLE_HFPS_EIS_MAX_RES),
                inSessionKeys = relevantSessionKeys
            )
        }

        return reports
    }

    fun formatShareableReport(state: HalDiagnosticState): String {
        return buildString {
            appendLine("=== LipSync Cam 60 — HAL Diagnostics ===")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
            appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}), Build: ${Build.DISPLAY}")
            appendLine("ABI: ${Build.SUPPORTED_ABIS.joinToString()}")
            appendLine()
            appendLine("--- Active Session ---")
            appendLine("Camera ID: ${state.activeCameraId}")
            appendLine("Pipeline: ${state.pipeline.name}")
            appendLine("Target FPS: ${state.targetFps}")
            appendLine("Winning Profile: ${state.activeProfile?.let { "${it.title} (${it.summary})" } ?: "none"}")
            appendLine("hfpsMode: ${state.hfpsStatus.labelRu}")
            appendLine("autoFPSMode: ${state.autoFpsStatus.labelRu}")
            appendLine("recordState: ${state.recordStateStatus.labelRu}")
            appendLine("streamVipFlip: ${state.vipFlipStatus.labelRu}")
            appendLine("Fallback to 30fps: ${state.sessionFallbackTo30}")
            appendLine("HAL note: ${state.lastHalMessage}")
            appendLine()
            appendLine("--- SENSOR_TIMESTAMP FPS ---")
            appendLine("Live: ${"%.1f".format(state.fpsMetrics.liveFps)} fps")
            appendLine("Min/Avg/Max: ${"%.1f".format(state.fpsMetrics.minFps)} / ${"%.1f".format(state.fpsMetrics.avgFps)} / ${"%.1f".format(state.fpsMetrics.maxFps)} fps (${state.fpsMetrics.sampleCount} samples)")
            appendLine("Reported AE Range: ${state.fpsMetrics.reportedAeRange}")
            appendLine()
            appendLine("--- OpenGL ES ---")
            appendLine("Version: ${state.glesVersion}")
            appendLine("Renderer: ${state.glRenderer}")
            appendLine()
            val vk = state.vulkanInfo
            appendLine("--- Vulkan ---")
            appendLine("Available: ${vk.available} (${vk.deviceName}, API ${vk.apiVersion})")
            appendLine("FP16: ${vk.supportsFp16}, AHB Zero-Copy: ${vk.supportsAhbZeroCopy}, YCbCr: ${vk.supportsYcbcr}, Compute: ${vk.hasComputeQueue} (maxWG=${vk.maxWorkgroupX})")
            appendLine()
            appendLine("--- HfpsSessionProbe History (${state.probeHistory.size}) ---")
            for (p in state.probeHistory) {
                appendLine("${if (p.succeeded) "OK " else "ERR"} [${p.profile.title} ${p.profile.summary}] ${p.detail}")
                appendLine("    keys: ${p.keySummary}")
            }
            appendLine()
            appendLine("--- Cameras (${state.devices.size}) ---")
            for (d in state.devices) {
                appendLine("Device ${d.cameraId} [${d.facing}] level=${d.hardwareLevel} flash=${d.hasFlash} perFrame=${d.perFrameControl}")
                appendLine("  AE ranges: ${d.aeFpsRanges}")
                appendLine("  Keys: hfps=${d.hasHfpsModeKey}, autoFPS=${d.hasAutoFpsKey}, rec=${d.hasRecordStateKey}, vipFlip=${d.hasVipFlipKey}")
                appendLine("  availableHfpsModes: ${d.hfpsModes}")
                appendLine("  availableHfpsMaxResolutions: ${d.hfpsMaxResolutions}")
                appendLine("  availableHfpsEISMaxResolutions: ${d.hfpsEisMaxResolutions}")
                if (d.inSessionKeys.isNotEmpty()) {
                    appendLine("  SessionKeys: ${d.inSessionKeys.joinToString()}")
                }
            }
            if (state.logs.isNotEmpty()) {
                appendLine()
                appendLine("--- Event Log ---")
                state.logs.takeLast(35).forEach { appendLine(it) }
            }
        }
    }
}
