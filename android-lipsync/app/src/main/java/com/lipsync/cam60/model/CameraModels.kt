package com.lipsync.cam60.model

import android.net.Uri
import android.util.Size

enum class AppScreen {
    HOME,
    CAMERA,
    HAL_SETTINGS
}

enum class CameraMode(val titleRu: String) {
    VIDEO("ВИДЕО"),
    LIPSYNC("ЛИПСИНГ"),
    SLOWMO_120("120 FPS"),
    PHOTO("ФОТО"),
    PRO_PHOTO("ПРО")
}

enum class PreviewCropMode(val label: String) {
    FIT_9_16("Fit"),
    CROP("Full")
}

enum class ProWbPreset(val label: String, val kelvin: Int?) {
    AUTO("A", null),
    DAYLIGHT("5500K", 5500),
    CLOUDY("6500K", 6500),
    INCANDESCENT("3000K", 3000),
    FLUORESCENT("4200K", 4200),
    MANUAL("K", 5000)
}

enum class ProControlTab(val label: String) {
    NONE(""),
    ISO("ISO"),
    SHUTTER("S"),
    EV("EV"),
    WB("WB"),
    MF("MF"),
    GPU("GPU"),
    HAL("HAL")
}

data class ProPhotoConfig(
    val isoValue: Int? = null,             // null = AUTO
    val shutterNs: Long? = null,           // null = AUTO
    val wbPreset: ProWbPreset = ProWbPreset.AUTO,
    val manualKelvin: Int = 5000,          // used when wbPreset == MANUAL
    val focusDistanceNorm: Float? = null,  // null = AF; 0f = macro, 1f = infinity
    val rawDngEnabled: Boolean = false
) {
    val hasManualExposure: Boolean
        get() = isoValue != null || shutterNs != null

    val hasAnyManual: Boolean
        get() = isoValue != null || shutterNs != null || wbPreset != ProWbPreset.AUTO || focusDistanceNorm != null
}

data class CameraCapabilitiesPro(
    val isoMin: Int = 100,
    val isoMax: Int = 3200,
    val shutterMinNs: Long = 100_000L,           // 1/10000s
    val shutterMaxNs: Long = 1_000_000_000L,     // 1s
    val minFocusDistance: Float = 0f,
    val supportsRaw: Boolean = false,
    val supportsRemosaic50Mp: Boolean = false,
    val supportsOis: Boolean = false,
    val supportsNightKit: Boolean = false,
    val supportsBlur: Boolean = false,
    val supportsInSensorZoom: Boolean = false,
    val supportsYuvNr: Boolean = false,
    val supportsDualFlash: Boolean = false,
    val supportsBeauty: Boolean = false,
    val supportsHumanLight: Boolean = false,
    val supportsSkinOpt: Boolean = false,
    val maxJpegLabel: String = "JPG",
    val maxJpegWidth: Int = 0,
    val maxJpegHeight: Int = 0
)

enum class RenderPipeline(val labelRu: String, val shortLabel: String) {
    GL("GL", "GL"),
    VULKAN("Vulkan", "Vulkan"),
    DIRECT("Direct", "Direct")
}

enum class GpuLutPreset(val id: Int, val label: String) {
    NONE(0, "Нет"),
    STUDIO_CLEAN(1, "Studio"),
    PORTRA_400(2, "Portra"),
    FUJI_CLASSIC(3, "Fuji"),
    LEICA_MONO(4, "Mono"),
    CINEMA_TEAL(5, "Cinema")
}

enum class PhotoComputeMode(val id: Int, val shortLabel: String, val labelRu: String, val burstCount: Int) {
    SINGLE(0, "1к", "Обычн", 1),
    DENOISE_BURST(1, "NR4", "Denoise", 4),
    HDR_BURST(2, "HDR", "HDR", 3),
    SUPER_RES_2X(3, "2×", "2×SR", 4)
}

data class GpuEnhanceConfig(
    val casSharpness: Float = 0.25f,          // AMD FidelityFX CAS (0..1)
    val temporalDenoise: Float = 0f,          // Ping-pong FBO temporal NR with motion mask (0..1)
    val shadowLift: Float = 0.12f,            // Shadow lift + highlight roll (0..1)
    val bilateralDenoise: Float = 0.20f,      // Photo joint-bilateral luma/chroma NR (0..1)
    val debanding: Boolean = true,            // Triangular dithering de-banding
    val gyroEis: Boolean = false,             // Vertex-matrix Gyro EIS (zero 30fps penalty)
    val lutPreset: GpuLutPreset = GpuLutPreset.NONE,
    val lutIntensity: Float = 0.85f,
    val photoComputeMode: PhotoComputeMode = PhotoComputeMode.SINGLE,
    val burstFrameCount: Int = 4
) {
    val hasLiveGpuPost: Boolean
        get() = casSharpness > 0.01f ||
            temporalDenoise > 0.01f ||
            shadowLift > 0.01f ||
            debanding ||
            lutPreset != GpuLutPreset.NONE

    val hasPhotoGpuPost: Boolean
        get() = casSharpness > 0.01f ||
            bilateralDenoise > 0.01f ||
            shadowLift > 0.01f ||
            lutPreset != GpuLutPreset.NONE
}

data class VulkanDeviceInfo(
    val available: Boolean = false,
    val deviceName: String = "—",
    val apiVersion: String = "—",
    val supportsFp16: Boolean = false,
    val supportsAhbZeroCopy: Boolean = false,
    val supportsYcbcr: Boolean = false,
    val hasComputeQueue: Boolean = false,
    val maxWorkgroupX: Int = 0
)

enum class VideoResolution(val label: String, val shortLabel: String, val portraitWidth: Int, val portraitHeight: Int) {
    HD_1080("1080p", "1080", 1080, 1920),
    HD_720("720p", "720", 720, 1280);

    fun landscapeSize(): Size = Size(portraitHeight, portraitWidth)
    fun portraitSize(): Size = Size(portraitWidth, portraitHeight)
}

enum class TimerOption(val seconds: Int, val label: String) {
    OFF(0, "Выкл"),
    S3(3, "3с"),
    S5(5, "5с"),
    S10(10, "10с")
}

enum class AutoStopOption(val seconds: Int, val label: String) {
    UNLIMITED(0, "∞"),
    S15(15, "15с"),
    S30(30, "30с"),
    S60(60, "60с")
}

enum class AudioMode(val shortLabel: String, val labelRu: String) {
    INTERNAL("Внутр", "Внутр (AudioPlaybackCapture)"),
    MIC("Микро", "Микрофон (фон)"),
    MUTE("Без зв.", "Без звука")
}

enum class FlashMode(val labelRu: String) {
    OFF("Выкл"),
    LED("LED"),
    RING("Ring"),
    LED_AND_RING("LED+Ring")
}

enum class GlFilter(val id: Int, val titleRu: String) {
    ORIGINAL(0, "Оригинал"),
    SOFT_GLOW(1, "Soft Glow"),
    CLEAN_WARM(2, "Clean Warm"),
    COOL_MOOD(3, "Cool Mood"),
    NOIR(4, "Noir"),
    FILM_GRAIN(5, "Film Grain"),
    VIVID_POP(6, "Vivid Pop"),
    SOFT_BEAUTY(7, "Beauty"),
    VIGNETTE(8, "Vignette")
}

enum class HalTagStatus(val labelRu: String, val shortLabel: String) {
    UNKNOWN("Ожидание", "…"),
    ACCEPTED("Принято HAL", "OK"),
    FALLBACK_SCALAR("Принято (Int)", "INT"),
    PARTIAL("Ограничено 30", "30"),
    REJECTED("Отклонено HAL", "ERR"),
    UNSUPPORTED("Нет ключа", "N/A")
}

enum class HfpsProfileId(val title: String, val summary: String) {
    A_INT_ARRAY_2STREAM("A", "IntArray • 2 потока"),
    B_STOCK_3STREAM_VIPFLIP("B", "Сток • 3 потока + VipFlip"),
    C_SCALAR_INT_2STREAM("C", "Scalar Int • 2 потока"),
    D_SINGLE_PREVIEW_60("D", "1 поток превью"),
    E_FALLBACK_30("E", "Fallback 30 fps")
}

/**
 * Persisted TECNO-CLA6 (Android 16 / mt6789) Camera2 vendor settings.
 * Default values match the clean 60 fps LipSync preset.
 */
data class Cla6HalConfig(
    // A. Core 60 fps & sharpness (safe for 60 fps)
    val nr3dOff: Boolean = true,              // 3dnrmode = 0 (remove ISO 2313 skin smudge)
    val forceFace3A: Boolean = true,          // forceface3a = 1 (AE/AF/AWB on face)
    val eyeDetection: Boolean = true,         // eyeDetection = 1 (eye AF)
    val humanDetection: Boolean = false,      // humanDetectionEnable = 0/1
    val hwVideoFlip: Boolean = false,         // com.transsion.videoflip = 0/1
    val hwYuvFlip: Boolean = false,           // com.transsion.yuvflip = 0/1

    // B. Front dual flash / light (Device 1)
    val torchDutyPercent: Int = 0,            // byte: 0..100 (customizedTorchDuty)
    val flashLuminanceValue: Int = 0,         // int32: 0, 10, 100
    val frontDualFlashColorTemp: Int = 0,     // int32: 0, 1, 2
    val frontDualFlashStrengthMode: Int = 0,  // int32: 0, 1, 2
    val ringFlashlightVendor: Boolean = false,// int32: 0, 1
    val screenTorchStatus: Int = 0,           // int32: 0, 1, 2

    // C. Pro / experimental modes (may lower FPS below 55!)
    val faceBeautyMode: Int = 0,              // int32: 0..11
    val faceBeautyLevel: Int = 0,             // int32: 0..6
    val skinOptimizationMode: Boolean = false,// int32: 0, 1
    val befMakeUpVideoMode: Boolean = false,  // int32: 0, 1
    val singleBlurMode: Boolean = false,      // int32: 0, 1
    val singleBlurLevel: Int = 5,             // int32: 1..10
    val humanLightMode: Boolean = false,      // int32: 0, 1
    val superNightVideoMode: Boolean = false, // int32: 0, 1
    val camkitNightMode: Int = 0,             // int32: 0, 1, 2
    val antiVideoMode: Boolean = false,       // int32 (ses+req): 0, 1
    val zoomEisMode: Boolean = false,         // int32 (ses+req): 0, 1 (30 fps only)
    val tranOisMode: Int = 0,                 // int32 (Device 0 req): 0, 1, 2
    val singleYuvNrMode: Int = 0,             // int32 (ses+req): 0, 1, 2
    val inSensorZoomMode: Boolean = false,    // int32: 0, 1
    val remosaic50MpEnabled: Boolean = false, // int32: 0, 1 (8160x6120 photo)

    // Telemetry strip visibility
    val showIspTelemetry: Boolean = false
) {
    fun hasExperimentalEnabled(): Boolean {
        return faceBeautyMode > 0 ||
            skinOptimizationMode ||
            befMakeUpVideoMode ||
            singleBlurMode ||
            humanLightMode ||
            superNightVideoMode ||
            camkitNightMode > 0 ||
            zoomEisMode
    }

    fun lightPresetLabel(): String = when {
        flashLuminanceValue >= 100 || torchDutyPercent >= 80 -> "100"
        flashLuminanceValue >= 10 || torchDutyPercent >= 10 -> "10"
        else -> "0"
    }

    companion object {
        fun clean60Preset(keepTelemetry: Boolean = false): Cla6HalConfig = Cla6HalConfig(
            nr3dOff = true,
            forceFace3A = true,
            eyeDetection = true,
            showIspTelemetry = keepTelemetry
        )
    }
}

/**
 * Live read-only ISP telemetry from CaptureResult (never written to CaptureRequest).
 */
data class IspTelemetry(
    val fps: Float = 0f,
    val iso: Int = 0,
    val exposureTimeNs: Long = 0L,
    val aeLuxIndex: Int? = null,
    val awbCctK: Int? = null,
    val colorTempK: Int? = null,
    val brightnessValue: Int? = null,
    val aeAvgBrightness: Int? = null
) {
    fun shutterLabel(): String {
        if (exposureTimeNs <= 0L) return "—"
        val denom = (1_000_000_000.0 / exposureTimeNs.toDouble()).toInt()
        return if (denom >= 1) "1/${denom}s" else "${"%.2f".format(exposureTimeNs / 1_000_000_000.0)}s"
    }

    fun kelvinLabel(): String {
        val k = awbCctK ?: colorTempK ?: return "—"
        return "${k}K"
    }
}

data class ProbeAttemptRecord(
    val profile: HfpsProfileId,
    val succeeded: Boolean,
    val detail: String,
    val keySummary: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class FpsMetrics(
    val liveFps: Float = 0f,
    val minFps: Float = 0f,
    val avgFps: Float = 0f,
    val maxFps: Float = 0f,
    val sampleCount: Int = 0,
    val reportedAeRange: String = "—"
)

data class MusicTrackState(
    val hasNotificationAccess: Boolean = false,
    val hasActivePlayer: Boolean = false,
    val packageName: String = "",
    val appLabel: String = "",
    val title: String = "",
    val artist: String = "",
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val isPlaying: Boolean = false,
    val startOffsetMs: Long = 0L,
    val autoStartTrack: Boolean = true
)

data class CameraDeviceReport(
    val cameraId: String,
    val facing: String,
    val hardwareLevel: String,
    val hasFlash: Boolean,
    val perFrameControl: Boolean,
    val aeFpsRanges: String,
    val hasHfpsModeKey: Boolean,
    val hasAutoFpsKey: Boolean,
    val hasRecordStateKey: Boolean,
    val hasVipFlipKey: Boolean,
    val hfpsModes: String,
    val hfpsMaxResolutions: String,
    val hfpsEisMaxResolutions: String,
    val inSessionKeys: List<String>
)

data class HalDiagnosticState(
    val devices: List<CameraDeviceReport> = emptyList(),
    val activeCameraId: String = "1",
    val pipeline: RenderPipeline = RenderPipeline.GL,
    val targetFps: Int = 60,
    val activeProfile: HfpsProfileId? = null,
    val hfpsStatus: HalTagStatus = HalTagStatus.UNKNOWN,
    val autoFpsStatus: HalTagStatus = HalTagStatus.UNKNOWN,
    val recordStateStatus: HalTagStatus = HalTagStatus.UNKNOWN,
    val vipFlipStatus: HalTagStatus = HalTagStatus.UNKNOWN,
    val sessionFallbackTo30: Boolean = false,
    val lastHalMessage: String = "Инициализация…",
    val probeHistory: List<ProbeAttemptRecord> = emptyList(),
    val fpsMetrics: FpsMetrics = FpsMetrics(),
    val glesVersion: String = "—",
    val glRenderer: String = "—",
    val vulkanInfo: VulkanDeviceInfo = VulkanDeviceInfo(),
    val logs: List<String> = emptyList(),
    val activeVendorKeysStatus: Map<String, String> = emptyMap(),
    val availableRequestKeyNames: Set<String> = emptySet(),
    val availableSessionKeyNames: Set<String> = emptySet()
)

data class MediaItem(
    val uri: Uri,
    val displayName: String,
    val isVideo: Boolean,
    val durationMs: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val measuredFps: Float = 0f,
    val sizeBytes: Long = 0L,
    val dateAddedSec: Long = 0L
)

data class SavedToast(
    val message: String,
    val id: Long = System.currentTimeMillis()
)

data class CameraUiState(
    val currentScreen: AppScreen = AppScreen.HOME,
    val previousScreen: AppScreen = AppScreen.HOME,
    val hasCameraPermission: Boolean = false,
    val hasAudioPermission: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val mode: CameraMode = CameraMode.LIPSYNC,
    val previewCropMode: PreviewCropMode = PreviewCropMode.CROP,
    val isFrontCamera: Boolean = true,
    val resolution: VideoResolution = VideoResolution.HD_1080,
    val targetFps: Int = 60,
    val pipeline: RenderPipeline = RenderPipeline.GL,
    val gpuConfig: GpuEnhanceConfig = GpuEnhanceConfig(),
    val vulkanInfo: VulkanDeviceInfo = VulkanDeviceInfo(),
    val halConfig: Cla6HalConfig = Cla6HalConfig(),
    val proPhoto: ProPhotoConfig = ProPhotoConfig(),
    val proCaps: CameraCapabilitiesPro = CameraCapabilitiesPro(),
    val activeProTab: ProControlTab = ProControlTab.NONE,
    val telemetry: IspTelemetry = IspTelemetry(),
    val fpsDropWarning: String? = null,
    val audioMode: AudioMode = AudioMode.MIC,
    val internalAudioReady: Boolean = false,
    val audioLevel: Float = 0f,
    val audioSilenceWarning: String? = null,
    val syncOffsetMs: Int = 0,
    val musicTrack: MusicTrackState = MusicTrackState(),
    val flashMode: FlashMode = FlashMode.OFF,
    val hasCameraFlash: Boolean = true,
    val ringLightBrightness: Float = 0.85f,
    val ringLightWarmth: Float = 0.25f,
    val mirrorFront: Boolean = true,
    val showGrid: Boolean = false,
    val showLevel: Boolean = false,
    val levelAngleDeg: Float = 0f,
    val timerOption: TimerOption = TimerOption.OFF,
    val autoStopOption: AutoStopOption = AutoStopOption.UNLIMITED,
    val activeFilter: GlFilter = GlFilter.ORIGINAL,
    val filterIntensity: Float = 0.8f,
    val zoomRatio: Float = 1.0f,
    val maxZoomRatio: Float = 4.0f,
    val exposureIndex: Int = 0,
    val exposureMin: Int = -12,
    val exposureMax: Int = 12,
    val exposureStep: Float = 0.33f,
    val aeAfLocked: Boolean = false,
    val isRecording: Boolean = false,
    val recordingElapsedMs: Long = 0L,
    val countdownRemaining: Int = 0,
    val isSwitchingCamera: Boolean = false,
    val isCapturingPhoto: Boolean = false,
    val flashPulse: Boolean = false,
    val showQualityMenu: Boolean = false,
    val showAudioPanel: Boolean = false,
    val showQuickSettings: Boolean = false,
    val showFilterStrip: Boolean = false,
    val showDiagnostics: Boolean = false,
    val latestMedia: MediaItem? = null,
    val recentMedia: List<MediaItem> = emptyList(),
    val selectedPreviewMedia: MediaItem? = null,
    val showPreviewDialog: Boolean = false,
    val savedToast: SavedToast? = null,
    val errorBanner: String? = null,
    val fpsMetrics: FpsMetrics = FpsMetrics(),
    val diagnostics: HalDiagnosticState = HalDiagnosticState(),
    val cameraReady: Boolean = false
)
