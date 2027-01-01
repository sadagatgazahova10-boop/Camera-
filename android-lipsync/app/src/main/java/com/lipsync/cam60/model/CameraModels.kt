package com.lipsync.cam60.model

import android.net.Uri
import android.util.Size

enum class CameraMode(val titleRu: String) {
    VIDEO("ВИДЕО"),
    LIPSYNC("ЛИПСИНГ"),
    EFFECTS("ЭФФЕКТЫ"),
    PHOTO("ФОТО")
}

enum class RenderPipeline(val labelRu: String, val shortLabel: String) {
    GL("GL", "GL"),
    DIRECT("Direct", "Direct")
}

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
    val logs: List<String> = emptyList()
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
    val hasCameraPermission: Boolean = false,
    val hasAudioPermission: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val mode: CameraMode = CameraMode.LIPSYNC,
    val isFrontCamera: Boolean = true,
    val resolution: VideoResolution = VideoResolution.HD_1080,
    val targetFps: Int = 60,
    val pipeline: RenderPipeline = RenderPipeline.GL,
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
    val showPreviewDialog: Boolean = false,
    val savedToast: SavedToast? = null,
    val errorBanner: String? = null,
    val fpsMetrics: FpsMetrics = FpsMetrics(),
    val diagnostics: HalDiagnosticState = HalDiagnosticState(),
    val cameraReady: Boolean = false
)
