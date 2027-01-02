package com.lipsync.cam60.vm

import android.app.Application
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.MediaStore
import android.view.Surface
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lipsync.cam60.audio.InternalAudioCaptureService
import com.lipsync.cam60.camera.Camera2Engine
import com.lipsync.cam60.camera.Cla6HalPrefs
import com.lipsync.cam60.camera.MediaAnalyzer
import com.lipsync.cam60.model.AppScreen
import com.lipsync.cam60.model.AudioMode
import com.lipsync.cam60.model.AutoStopOption
import com.lipsync.cam60.model.CameraMode
import com.lipsync.cam60.model.CameraUiState
import com.lipsync.cam60.model.Cla6HalConfig
import com.lipsync.cam60.model.FlashMode
import com.lipsync.cam60.model.GlFilter
import com.lipsync.cam60.model.GpuEnhanceConfig
import com.lipsync.cam60.model.GpuLutPreset
import com.lipsync.cam60.model.MediaItem
import com.lipsync.cam60.model.PhotoComputeMode
import com.lipsync.cam60.model.PreviewCropMode
import com.lipsync.cam60.model.ProControlTab
import com.lipsync.cam60.model.ProPhotoConfig
import com.lipsync.cam60.model.ProWbPreset
import com.lipsync.cam60.model.RenderPipeline
import com.lipsync.cam60.model.SavedToast
import com.lipsync.cam60.model.TimerOption
import com.lipsync.cam60.model.VideoResolution
import com.lipsync.cam60.music.MusicSyncManager
import com.lipsync.cam60.sensors.GyroEisSensor
import com.lipsync.cam60.sensors.LevelSensor
import com.lipsync.cam60.vulkan.GpuEnhancePrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CameraViewModel(application: Application) : AndroidViewModel(application) {

    private val initialHalConfig = Cla6HalPrefs.load(application.applicationContext)
    private val initialGpuConfig = GpuEnhancePrefs.load(application.applicationContext)
    private val _state = MutableStateFlow(
        CameraUiState(halConfig = initialHalConfig, gpuConfig = initialGpuConfig)
    )
    val state: StateFlow<CameraUiState> = _state.asStateFlow()

    private val musicSync = MusicSyncManager(application.applicationContext)

    private val engine = Camera2Engine(
        context = application.applicationContext,
        onFpsUpdate = { metrics ->
            _state.update { it.copy(fpsMetrics = metrics) }
        },
        onTelemetryUpdate = { tel ->
            _state.update { it.copy(telemetry = tel) }
        },
        onFpsDropWarning = { warn ->
            _state.update { it.copy(fpsDropWarning = warn) }
        },
        onHalUpdate = { diag ->
            _state.update { it.copy(diagnostics = diag, vulkanInfo = diag.vulkanInfo) }
        },
        onCameraCapabilities = { hasFlash, maxZoom, expMin, expMax, expStep ->
            _state.update {
                it.copy(
                    hasCameraFlash = hasFlash,
                    maxZoomRatio = maxZoom.coerceAtLeast(1f),
                    exposureMin = expMin,
                    exposureMax = expMax,
                    exposureStep = expStep,
                    exposureIndex = it.exposureIndex.coerceIn(expMin, expMax)
                )
            }
        },
        onProCapabilities = { caps ->
            _state.update { s ->
                s.copy(
                    proCaps = caps,
                    proPhoto = if (!caps.supportsRaw && s.proPhoto.rawDngEnabled) {
                        s.proPhoto.copy(rawDngEnabled = false)
                    } else s.proPhoto
                )
            }
        },
        onError = { msg ->
            _state.update { it.copy(errorBanner = msg) }
        },
        onReadyChanged = { ready ->
            _state.update { it.copy(cameraReady = ready) }
        }
    )

    private val levelSensor = LevelSensor(application.applicationContext) { angle ->
        _state.update { it.copy(levelAngleDeg = angle) }
    }

    private val gyroEisSensor = GyroEisSensor(application.applicationContext) { ox, oy, roll ->
        engine.updateGyroEis(ox, oy, roll)
    }

    private var timerJob: Job? = null
    private var recordingTickerJob: Job? = null
    private var toastJob: Job? = null
    private var startedTrackWithRecording = false

    init {
        engine.updateHalConfig(initialHalConfig)
        engine.updateGpuConfig(initialGpuConfig)
        engine.startThreadAndInspect()
        refreshRecentMedia()

        viewModelScope.launch {
            musicSync.trackState.collect { track ->
                _state.update { it.copy(musicTrack = track) }
            }
        }
        viewModelScope.launch {
            musicSync.syncOffsetMs.collect { offset ->
                _state.update { it.copy(syncOffsetMs = offset) }
            }
        }
        viewModelScope.launch {
            InternalAudioCaptureService.isReady.collect { ready ->
                _state.update { s ->
                    s.copy(internalAudioReady = ready)
                }
            }
        }
    }

    // ---- Navigation (App ALWAYS launches on HomeScreen!) ----

    fun openLipSync() {
        val safeCfg = _state.value.halConfig.copy(
            nr3dOff = true,
            forceFace3A = true,
            eyeDetection = true
        )
        saveHalConfig(safeCfg)
        _state.update {
            it.copy(
                mode = CameraMode.LIPSYNC,
                isFrontCamera = true,
                resolution = VideoResolution.HD_1080,
                targetFps = 60,
                showFilterStrip = false,
                currentScreen = AppScreen.CAMERA,
                previousScreen = AppScreen.HOME,
                errorBanner = null
            )
        }
        openEngineForCurrentState()
        hapticTick()
    }

    fun openVideo60() {
        _state.update {
            it.copy(
                mode = CameraMode.VIDEO,
                resolution = VideoResolution.HD_1080,
                targetFps = 60,
                showFilterStrip = false,
                currentScreen = AppScreen.CAMERA,
                previousScreen = AppScreen.HOME,
                errorBanner = null
            )
        }
        openEngineForCurrentState()
        hapticTick()
    }

    fun openSlowMo120() {
        _state.update {
            it.copy(
                mode = CameraMode.SLOWMO_120,
                resolution = VideoResolution.HD_720,
                targetFps = 120,
                showFilterStrip = false,
                currentScreen = AppScreen.CAMERA,
                previousScreen = AppScreen.HOME,
                errorBanner = null
            )
        }
        openEngineForCurrentState()
        hapticTick()
    }

    fun openPhoto50Mp() {
        val updated = _state.value.halConfig.copy(remosaic50MpEnabled = true)
        saveHalConfig(updated)
        _state.update {
            it.copy(
                mode = CameraMode.PHOTO,
                activeProTab = ProControlTab.NONE,
                showFilterStrip = false,
                currentScreen = AppScreen.CAMERA,
                previousScreen = AppScreen.HOME,
                errorBanner = null
            )
        }
        openEngineForCurrentState()
        hapticTick()
    }

    fun openProPhoto() {
        val updated = _state.value.halConfig.copy(
            remosaic50MpEnabled = true,
            nr3dOff = true,
            eyeDetection = true,
            forceFace3A = true
        )
        saveHalConfig(updated)
        _state.update {
            it.copy(
                mode = CameraMode.PRO_PHOTO,
                activeProTab = ProControlTab.HAL,
                showFilterStrip = false,
                currentScreen = AppScreen.CAMERA,
                previousScreen = AppScreen.HOME,
                errorBanner = null
            )
        }
        openEngineForCurrentState()
        hapticTick()
    }

    fun openHalSettings() {
        _state.update {
            it.copy(
                previousScreen = if (it.currentScreen == AppScreen.HAL_SETTINGS) it.previousScreen else it.currentScreen,
                currentScreen = AppScreen.HAL_SETTINGS,
                diagnostics = engine.getCurrentDiagnostics()
            )
        }
        hapticTick()
    }

    fun navigateBackFromHalSettings() {
        val back = _state.value.previousScreen
        _state.update { it.copy(currentScreen = back) }
        if (back == AppScreen.CAMERA && _state.value.hasCameraPermission) {
            openEngineForCurrentState()
        }
        hapticTick()
    }

    fun navigateHome() {
        cancelCountdown()
        if (_state.value.isRecording) {
            stopRecordingInternal()
        }
        levelSensor.stop()
        gyroEisSensor.stop()
        engine.pauseAndClose()
        _state.update {
            it.copy(
                currentScreen = AppScreen.HOME,
                showQualityMenu = false,
                showAudioPanel = false,
                showQuickSettings = false,
                showFilterStrip = false,
                errorBanner = null
            )
        }
        refreshRecentMedia()
        hapticTick()
    }

    private fun openEngineForCurrentState() {
        val s = _state.value
        if (!s.hasCameraPermission) return
        val isPhoto = s.mode == CameraMode.PHOTO || s.mode == CameraMode.PRO_PHOTO
        engine.updateHalConfig(s.halConfig)
        engine.updateGpuConfig(s.gpuConfig)
        engine.updateProPhotoConfig(s.proPhoto)
        engine.updateVideoConfig(
            newResolution = s.resolution,
            newFps = s.targetFps,
            newPipeline = s.pipeline,
            isPhotoMode = isPhoto,
            isLipSyncMode = s.mode == CameraMode.LIPSYNC,
            isSlowMo120 = s.mode == CameraMode.SLOWMO_120
        )
        if (s.gpuConfig.gyroEis && !isPhoto) gyroEisSensor.start() else gyroEisSensor.stop()
        engine.openCamera(s.isFrontCamera)
    }

    // ---- GPU / Vulkan Enhancement Controls ----

    fun updateGpuConfig(transform: (GpuEnhanceConfig) -> GpuEnhanceConfig) {
        val next = transform(_state.value.gpuConfig)
        GpuEnhancePrefs.save(getApplication(), next)
        _state.update { it.copy(gpuConfig = next) }
        engine.updateGpuConfig(next)
        val s = _state.value
        val isPhoto = s.mode == CameraMode.PHOTO || s.mode == CameraMode.PRO_PHOTO
        if (next.gyroEis && s.currentScreen == AppScreen.CAMERA && !isPhoto) {
            gyroEisSensor.start()
        } else {
            gyroEisSensor.stop()
        }
        hapticTick()
    }

    fun setCasSharpness(value: Float) = updateGpuConfig { it.copy(casSharpness = value.coerceIn(0f, 1f)) }
    fun setTemporalDenoise(value: Float) = updateGpuConfig { it.copy(temporalDenoise = value.coerceIn(0f, 1f)) }
    fun setShadowLift(value: Float) = updateGpuConfig { it.copy(shadowLift = value.coerceIn(0f, 1f)) }
    fun setBilateralDenoise(value: Float) = updateGpuConfig { it.copy(bilateralDenoise = value.coerceIn(0f, 1f)) }
    fun toggleDebanding() = updateGpuConfig { it.copy(debanding = !it.debanding) }
    fun toggleGyroEis() = updateGpuConfig { it.copy(gyroEis = !it.gyroEis) }
    fun setLutPreset(preset: GpuLutPreset) = updateGpuConfig { it.copy(lutPreset = preset) }
    fun setLutIntensity(value: Float) = updateGpuConfig { it.copy(lutIntensity = value.coerceIn(0f, 1f)) }
    fun cycleLutPreset() {
        val entries = GpuLutPreset.entries
        val next = entries[(entries.indexOf(_state.value.gpuConfig.lutPreset) + 1) % entries.size]
        setLutPreset(next)
    }
    fun setPhotoComputeMode(mode: PhotoComputeMode) = updateGpuConfig { it.copy(photoComputeMode = mode) }
    fun cyclePhotoComputeMode() {
        val entries = PhotoComputeMode.entries
        val next = entries[(entries.indexOf(_state.value.gpuConfig.photoComputeMode) + 1) % entries.size]
        setPhotoComputeMode(next)
    }

    // ---- CLA6 Vendor HAL Config ----

    fun updateHalConfig(transform: (Cla6HalConfig) -> Cla6HalConfig) {
        val next = transform(_state.value.halConfig)
        saveHalConfig(next)
        engine.updateHalConfig(next)
        hapticTick()
    }

    fun resetHalToClean60() {
        val clean = Cla6HalConfig.clean60Preset(keepTelemetry = _state.value.halConfig.showIspTelemetry)
        saveHalConfig(clean)
        engine.updateHalConfig(clean)
        engine.setTorch(false)
        _state.update {
            it.copy(
                flashMode = FlashMode.OFF,
                fpsDropWarning = null,
                resolution = VideoResolution.HD_1080,
                targetFps = 60,
                mode = if (it.mode == CameraMode.SLOWMO_120) CameraMode.LIPSYNC else it.mode
            )
        }
        if (_state.value.currentScreen == AppScreen.CAMERA && _state.value.hasCameraPermission) {
            openEngineForCurrentState()
        }
        showToast("Сброшено к чистым 60 fps")
        hapticStrong()
    }

    fun toggleQuick3dnr() = updateHalConfig { it.copy(nr3dOff = !it.nr3dOff) }
    fun toggleQuickEyeFocus() = updateHalConfig { it.copy(eyeDetection = !it.eyeDetection, forceFace3A = true) }
    fun toggleIspTelemetry() = updateHalConfig { it.copy(showIspTelemetry = !it.showIspTelemetry) }

    // ---- Pro Photo Controls ----

    fun setActiveProTab(tab: ProControlTab) {
        _state.update { it.copy(activeProTab = tab) }
        hapticTick()
    }

    private fun updateProPhoto(transform: (ProPhotoConfig) -> ProPhotoConfig) {
        val next = transform(_state.value.proPhoto)
        _state.update { it.copy(proPhoto = next) }
        engine.updateProPhotoConfig(next)
        hapticTick()
    }

    fun setProIso(iso: Int?) = updateProPhoto { it.copy(isoValue = iso) }
    fun setProShutter(shutterNs: Long?) = updateProPhoto { it.copy(shutterNs = shutterNs) }
    fun setProWbPreset(preset: ProWbPreset) = updateProPhoto { it.copy(wbPreset = preset) }
    fun setProKelvin(kelvin: Int) = updateProPhoto {
        it.copy(wbPreset = ProWbPreset.MANUAL, manualKelvin = kelvin.coerceIn(2800, 7500))
    }
    fun setProFocusDistance(norm: Float?) = updateProPhoto {
        it.copy(focusDistanceNorm = norm?.coerceIn(0f, 1f))
    }
    fun toggleProRawDng() {
        if (!_state.value.proCaps.supportsRaw) {
            showToast("RAW DNG не поддерживается этой камерой")
            return
        }
        updateProPhoto { it.copy(rawDngEnabled = !it.rawDngEnabled) }
    }
    fun resetProPhotoToAuto() {
        updateProPhoto { it.copy(isoValue = null, shutterNs = null, wbPreset = ProWbPreset.AUTO, focusDistanceNorm = null) }
        setExposureIndex(0)
        showToast("Про: авто-экспозиция и ББ")
    }

    fun toggle50MpRemosaic() = updateHalConfig { it.copy(remosaic50MpEnabled = !it.remosaic50MpEnabled) }
    fun cycleYuvNr() = updateHalConfig { it.copy(singleYuvNrMode = (it.singleYuvNrMode + 1) % 3) }
    fun cycleCamkitNight() = updateHalConfig { it.copy(camkitNightMode = (it.camkitNightMode + 1) % 3) }
    fun toggleSingleBlur() = updateHalConfig { it.copy(singleBlurMode = !it.singleBlurMode) }
    fun cycleSingleBlurLevel() = updateHalConfig {
        val next = if (it.singleBlurLevel >= 10) 2 else it.singleBlurLevel + 2
        it.copy(singleBlurLevel = next.coerceIn(1, 10))
    }
    fun toggleHumanLight() = updateHalConfig { it.copy(humanLightMode = !it.humanLightMode) }
    fun toggleSkinOpt() = updateHalConfig { it.copy(skinOptimizationMode = !it.skinOptimizationMode) }
    fun toggleInSensorZoom() = updateHalConfig { it.copy(inSensorZoomMode = !it.inSensorZoomMode) }
    fun cycleOisMode() = updateHalConfig { it.copy(tranOisMode = (it.tranOisMode + 1) % 3) }

    fun cycleQuickFrontLight() {
        val cur = _state.value.halConfig.flashLuminanceValue
        val nextLum = when {
            cur <= 0 -> 10
            cur <= 10 -> 100
            else -> 0
        }
        updateHalConfig {
            it.copy(
                flashLuminanceValue = nextLum,
                torchDutyPercent = nextLum
            )
        }
        engine.setTorch(nextLum > 0)
        _state.update {
            it.copy(flashMode = if (nextLum > 0) FlashMode.LED else FlashMode.OFF)
        }
    }

    /**
     * Cycles camera top-bar light button: 0 -> 10 -> 100 -> screen Ring Light -> 0
     */
    fun cycleQuickCameraLight() {
        val s = _state.value
        val curLum = s.halConfig.flashLuminanceValue
        val isScreenRing = s.flashMode == FlashMode.RING || s.flashMode == FlashMode.LED_AND_RING
        when {
            curLum == 0 && !isScreenRing -> {
                updateHalConfig { it.copy(flashLuminanceValue = 10, torchDutyPercent = 10) }
                engine.setTorch(true)
                _state.update { it.copy(flashMode = FlashMode.LED) }
            }
            curLum == 10 && !isScreenRing -> {
                updateHalConfig { it.copy(flashLuminanceValue = 100, torchDutyPercent = 100) }
                engine.setTorch(true)
                _state.update { it.copy(flashMode = FlashMode.LED) }
            }
            curLum >= 100 && !isScreenRing -> {
                updateHalConfig { it.copy(flashLuminanceValue = 0, torchDutyPercent = 0) }
                engine.setTorch(false)
                _state.update { it.copy(flashMode = FlashMode.RING) }
            }
            else -> {
                updateHalConfig { it.copy(flashLuminanceValue = 0, torchDutyPercent = 0) }
                engine.setTorch(false)
                _state.update { it.copy(flashMode = FlashMode.OFF) }
            }
        }
    }

    fun togglePreviewCropMode() {
        _state.update {
            it.copy(
                previewCropMode = if (it.previewCropMode == PreviewCropMode.FIT_9_16) {
                    PreviewCropMode.CROP
                } else {
                    PreviewCropMode.FIT_9_16
                }
            )
        }
        hapticTick()
    }

    fun dismissFpsDropWarning() {
        _state.update { it.copy(fpsDropWarning = null) }
    }

    private fun saveHalConfig(cfg: Cla6HalConfig) {
        Cla6HalPrefs.save(getApplication(), cfg)
        _state.update { it.copy(halConfig = cfg) }
    }

    // ---- Permissions & Lifecycle ----

    fun onPermissionsUpdated(cameraGranted: Boolean, audioGranted: Boolean, notifGranted: Boolean = true) {
        _state.update { s ->
            s.copy(
                hasCameraPermission = cameraGranted,
                hasAudioPermission = audioGranted,
                hasNotificationPermission = notifGranted,
                audioMode = if (!audioGranted && s.audioMode != AudioMode.MUTE) AudioMode.MUTE else s.audioMode
            )
        }
        if (cameraGranted && _state.value.currentScreen == AppScreen.CAMERA) {
            openEngineForCurrentState()
        }
        musicSync.startListening()
    }

    fun onMediaProjectionResult(resultCode: Int, data: Intent?) {
        val app = getApplication<Application>()
        if (data != null) {
            InternalAudioCaptureService.start(app, resultCode, data)
            _state.update { it.copy(audioMode = AudioMode.INTERNAL, audioSilenceWarning = null) }
            showToast("Внутренний звук активирован")
        } else {
            showToast("Захват звука не разрешён")
            _state.update { s ->
                if (s.audioMode == AudioMode.INTERNAL && !s.internalAudioReady) {
                    s.copy(audioMode = if (s.hasAudioPermission) AudioMode.MIC else AudioMode.MUTE)
                } else s
            }
        }
    }

    fun onResume() {
        val s = _state.value
        val isPhoto = s.mode == CameraMode.PHOTO || s.mode == CameraMode.PRO_PHOTO
        if (s.showLevel && s.currentScreen == AppScreen.CAMERA) levelSensor.start()
        if (s.gpuConfig.gyroEis && s.currentScreen == AppScreen.CAMERA && !isPhoto) gyroEisSensor.start()
        if (s.hasCameraPermission && s.currentScreen == AppScreen.CAMERA) {
            openEngineForCurrentState()
        }
        musicSync.startListening()
        refreshRecentMedia()
    }

    fun onPause() {
        cancelCountdown()
        if (_state.value.isRecording) {
            stopRecordingInternal()
        }
        levelSensor.stop()
        gyroEisSensor.stop()
        engine.pauseAndClose()
    }

    fun onPreviewSurfaceAvailable(surface: Surface?, width: Int, height: Int) {
        engine.setPreviewSurface(surface, width, height)
    }

    fun setMode(mode: CameraMode) {
        if (_state.value.isRecording) return
        val newRes = when (mode) {
            CameraMode.SLOWMO_120 -> VideoResolution.HD_720
            else -> VideoResolution.HD_1080
        }
        val newFps = when (mode) {
            CameraMode.SLOWMO_120 -> 120
            else -> 60
        }
        val isPhoto = mode == CameraMode.PHOTO || mode == CameraMode.PRO_PHOTO
        _state.update {
            it.copy(
                mode = mode,
                resolution = newRes,
                targetFps = newFps,
                activeProTab = if (mode == CameraMode.PRO_PHOTO) {
                    if (it.activeProTab == ProControlTab.NONE) ProControlTab.HAL else it.activeProTab
                } else ProControlTab.NONE,
                showQualityMenu = false,
                showAudioPanel = false,
                showQuickSettings = false
            )
        }
        val s = _state.value
        if (mode == CameraMode.LIPSYNC) {
            val safe = s.halConfig.copy(nr3dOff = true, forceFace3A = true, eyeDetection = true)
            saveHalConfig(safe)
            engine.updateHalConfig(safe)
        }
        engine.updateProPhotoConfig(s.proPhoto)
        if (s.gpuConfig.gyroEis && s.currentScreen == AppScreen.CAMERA && !isPhoto) {
            gyroEisSensor.start()
        } else {
            gyroEisSensor.stop()
        }
        engine.updateVideoConfig(
            newResolution = s.resolution,
            newFps = s.targetFps,
            newPipeline = s.pipeline,
            isPhotoMode = isPhoto,
            isLipSyncMode = mode == CameraMode.LIPSYNC,
            isSlowMo120 = mode == CameraMode.SLOWMO_120
        )
        hapticTick()
    }

    fun setResolution(res: VideoResolution) {
        if (_state.value.isRecording) return
        _state.update { s ->
            val leavingSlowMo = s.mode == CameraMode.SLOWMO_120 && res != VideoResolution.HD_720
            s.copy(
                resolution = res,
                mode = if (leavingSlowMo) CameraMode.VIDEO else s.mode,
                targetFps = if (leavingSlowMo) 60 else s.targetFps
            )
        }
        val s = _state.value
        engine.updateVideoConfig(
            res,
            s.targetFps,
            s.pipeline,
            s.mode == CameraMode.PHOTO || s.mode == CameraMode.PRO_PHOTO,
            s.mode == CameraMode.LIPSYNC,
            s.mode == CameraMode.SLOWMO_120
        )
        hapticTick()
    }

    fun setTargetFps(fps: Int) {
        if (_state.value.isRecording) return
        _state.update { s ->
            val leavingSlowMo = s.mode == CameraMode.SLOWMO_120 && fps < 100
            s.copy(
                targetFps = fps,
                mode = if (leavingSlowMo) CameraMode.VIDEO else s.mode
            )
        }
        val s = _state.value
        engine.updateVideoConfig(
            s.resolution,
            fps,
            s.pipeline,
            s.mode == CameraMode.PHOTO || s.mode == CameraMode.PRO_PHOTO,
            s.mode == CameraMode.LIPSYNC,
            s.mode == CameraMode.SLOWMO_120
        )
        hapticTick()
    }

    fun setPipeline(pipeline: RenderPipeline) {
        if (_state.value.isRecording) return
        _state.update { it.copy(pipeline = pipeline) }
        val s = _state.value
        engine.updateVideoConfig(
            s.resolution,
            s.targetFps,
            pipeline,
            s.mode == CameraMode.PHOTO || s.mode == CameraMode.PRO_PHOTO,
            s.mode == CameraMode.LIPSYNC,
            s.mode == CameraMode.SLOWMO_120
        )
        val msg = when (pipeline) {
            RenderPipeline.DIRECT -> "Режим Direct (без шейдеров)"
            RenderPipeline.VULKAN -> if (s.vulkanInfo.available) {
                "Vulkan ${s.vulkanInfo.apiVersion} · ${s.vulkanInfo.deviceName}"
            } else {
                "Vulkan недоступен — используется GL"
            }
            RenderPipeline.GL -> "Режим GL (OpenGL ES 3.2)"
        }
        showToast(msg)
        hapticTick()
    }

    fun switchCamera() {
        if (_state.value.isRecording) return
        val nextFront = !_state.value.isFrontCamera
        _state.update { it.copy(isFrontCamera = nextFront, isSwitchingCamera = true, aeAfLocked = false) }
        engine.setTorch(false)
        engine.openCamera(nextFront)
        viewModelScope.launch {
            delay(360)
            _state.update { it.copy(isSwitchingCamera = false) }
        }
        hapticTick()
    }

    fun cycleFlashMode() {
        val current = _state.value.flashMode
        val hasHw = _state.value.hasCameraFlash
        val next = when (current) {
            FlashMode.OFF -> if (hasHw) FlashMode.LED else FlashMode.RING
            FlashMode.LED -> FlashMode.RING
            FlashMode.RING -> if (hasHw) FlashMode.LED_AND_RING else FlashMode.OFF
            FlashMode.LED_AND_RING -> FlashMode.OFF
        }
        setFlashMode(next)
    }

    fun setFlashMode(mode: FlashMode) {
        _state.update { it.copy(flashMode = mode) }
        engine.setTorch(mode == FlashMode.LED || mode == FlashMode.LED_AND_RING)
        hapticTick()
    }

    fun setRingLightBrightness(value: Float) {
        _state.update { it.copy(ringLightBrightness = value.coerceIn(0.2f, 1f)) }
    }

    fun setRingLightWarmth(value: Float) {
        _state.update { it.copy(ringLightWarmth = value.coerceIn(0f, 1f)) }
    }

    fun toggleMirrorFront() {
        val next = !_state.value.mirrorFront
        _state.update { it.copy(mirrorFront = next) }
        engine.setMirrorFront(next)
        hapticTick()
    }

    fun toggleGrid() {
        _state.update { it.copy(showGrid = !it.showGrid) }
        hapticTick()
    }

    fun toggleLevel() {
        val next = !_state.value.showLevel
        _state.update { it.copy(showLevel = next) }
        if (next && _state.value.currentScreen == AppScreen.CAMERA) levelSensor.start() else levelSensor.stop()
        hapticTick()
    }

    fun cycleTimerOption() {
        val entries = TimerOption.entries
        val next = entries[(entries.indexOf(_state.value.timerOption) + 1) % entries.size]
        setTimerOption(next)
    }

    fun setTimerOption(opt: TimerOption) {
        _state.update { it.copy(timerOption = opt) }
        hapticTick()
    }

    fun cycleAutoStopOption() {
        val entries = AutoStopOption.entries
        val next = entries[(entries.indexOf(_state.value.autoStopOption) + 1) % entries.size]
        setAutoStopOption(next)
    }

    fun setAutoStopOption(opt: AutoStopOption) {
        _state.update { it.copy(autoStopOption = opt) }
        hapticTick()
    }

    // ---- Audio & Music Sync ----

    fun selectAudioMode(mode: AudioMode, requestInternalProjection: () -> Unit) {
        val s = _state.value
        if (mode == AudioMode.INTERNAL) {
            if (!s.hasAudioPermission) {
                showToast("Нужно разрешение на аудио для захвата")
                return
            }
            if (InternalAudioCaptureService.activeProjection == null) {
                requestInternalProjection()
                return
            }
            _state.update { it.copy(audioMode = AudioMode.INTERNAL, audioSilenceWarning = null) }
        } else if (mode == AudioMode.MIC) {
            if (!s.hasAudioPermission) {
                showToast("Нет разрешения на микрофон")
                return
            }
            _state.update { it.copy(audioMode = AudioMode.MIC, audioSilenceWarning = null) }
        } else {
            _state.update { it.copy(audioMode = AudioMode.MUTE, audioSilenceWarning = null) }
        }
        hapticTick()
    }

    fun setSyncOffsetMs(ms: Int) {
        musicSync.setSyncOffsetMs(ms)
        hapticTick()
    }

    fun adjustSyncOffsetMs(delta: Int) {
        musicSync.adjustSyncOffsetMs(delta)
        hapticTick()
    }

    fun toggleAutoStartTrack() {
        musicSync.setAutoStartTrack(!_state.value.musicTrack.autoStartTrack)
        hapticTick()
    }

    fun toggleMusicPlayPause() {
        musicSync.togglePlayPause()
        hapticTick()
    }

    fun seekMusicToStart() {
        musicSync.seekToStartOffset()
        hapticTick()
    }

    fun setMusicStartOffsetMs(ms: Long) {
        musicSync.setStartOffsetMs(ms)
    }

    fun rememberCurrentTrackMoment() {
        musicSync.rememberCurrentPositionAsStart()
        val label = MediaAnalyzer.formatDuration(_state.value.musicTrack.startOffsetMs)
        showToast("Точка старта: $label")
        hapticTick()
    }

    fun resetMusicStartOffset() {
        musicSync.setStartOffsetMs(0L)
        showToast("Точка старта: 00:00")
        hapticTick()
    }

    fun refreshMusicSessions() {
        musicSync.refreshSessions()
    }

    fun dismissSilenceWarning() {
        _state.update { it.copy(audioSilenceWarning = null) }
    }

    // ---- Filters / Zoom / Exposure / Focus ----

    fun setFilter(filter: GlFilter) {
        _state.update { it.copy(activeFilter = filter) }
        engine.setFilter(filter, _state.value.filterIntensity)
        if (filter != GlFilter.ORIGINAL && _state.value.pipeline == RenderPipeline.DIRECT) {
            showToast("Включите GL-режим для применения фильтра")
        }
        hapticTick()
    }

    fun setFilterIntensity(value: Float) {
        val v = value.coerceIn(0f, 1f)
        _state.update { it.copy(filterIntensity = v) }
        engine.setFilter(_state.value.activeFilter, v)
    }

    fun setZoom(ratio: Float) {
        val clamped = ratio.coerceIn(1f, _state.value.maxZoomRatio)
        _state.update { it.copy(zoomRatio = clamped) }
        engine.setZoom(clamped)
    }

    fun setExposureIndex(index: Int) {
        val s = _state.value
        val clamped = index.coerceIn(s.exposureMin, s.exposureMax)
        _state.update { it.copy(exposureIndex = clamped) }
        engine.setExposureIndex(clamped)
    }

    fun focusAt(normX: Float, normY: Float, lock: Boolean) {
        _state.update { it.copy(aeAfLocked = lock) }
        engine.focusAt(normX, normY, lock)
        if (lock) hapticStrong()
    }

    fun unlockAeAf() {
        _state.update { it.copy(aeAfLocked = false) }
        engine.unlockAeAf()
        hapticTick()
    }

    // ---- Panels ----

    fun toggleQualityMenu() = _state.update {
        it.copy(showQualityMenu = !it.showQualityMenu, showAudioPanel = false, showQuickSettings = false)
    }

    fun toggleAudioPanel() = _state.update {
        val opening = !it.showAudioPanel
        if (opening) musicSync.refreshSessions()
        it.copy(showAudioPanel = opening, showQualityMenu = false, showQuickSettings = false)
    }

    fun toggleQuickSettings() = _state.update {
        it.copy(showQuickSettings = !it.showQuickSettings, showQualityMenu = false, showAudioPanel = false)
    }

    fun closeAllPanels() = _state.update {
        it.copy(showQualityMenu = false, showAudioPanel = false, showQuickSettings = false)
    }

    fun toggleFilterStrip() = _state.update { it.copy(showFilterStrip = !it.showFilterStrip) }

    fun openDiagnostics() = _state.update {
        it.copy(
            showDiagnostics = true,
            showQualityMenu = false,
            showAudioPanel = false,
            showQuickSettings = false,
            diagnostics = engine.getCurrentDiagnostics()
        )
    }

    fun closeDiagnostics() = _state.update { it.copy(showDiagnostics = false) }

    fun openPreview(item: MediaItem? = _state.value.latestMedia) {
        if (item != null) {
            _state.update { it.copy(selectedPreviewMedia = item, showPreviewDialog = true) }
        }
    }

    fun closePreview() = _state.update { it.copy(showPreviewDialog = false, selectedPreviewMedia = null) }
    fun dismissError() = _state.update { it.copy(errorBanner = null) }

    // ---- Shutter / Sync Recording ----

    fun onShutterClick() {
        val s = _state.value
        if (s.countdownRemaining > 0) {
            cancelCountdown()
            return
        }
        if (s.isRecording) {
            stopRecordingInternal()
            return
        }
        if (s.mode == CameraMode.PHOTO || s.mode == CameraMode.PRO_PHOTO) {
            val sec = s.timerOption.seconds
            if (sec > 0) startCountdown(sec) { capturePhotoInternal() } else capturePhotoInternal()
            return
        }

        val shouldSyncTrack = s.mode == CameraMode.LIPSYNC &&
            s.musicTrack.hasActivePlayer &&
            s.musicTrack.autoStartTrack

        if (shouldSyncTrack) {
            musicSync.seekToStartAndPause()
        }

        val sec = s.timerOption.seconds
        if (sec > 0) {
            startCountdown(sec) { startRecordingInternal(syncPlayTrack = shouldSyncTrack) }
        } else {
            startRecordingInternal(syncPlayTrack = shouldSyncTrack)
        }
    }

    private fun startCountdown(seconds: Int, onDone: () -> Unit) {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            for (r in seconds downTo 1) {
                _state.update { it.copy(countdownRemaining = r) }
                if (r <= 3) hapticTick()
                delay(1000)
            }
            _state.update { it.copy(countdownRemaining = 0) }
            onDone()
        }
    }

    private fun cancelCountdown() {
        timerJob?.cancel()
        timerJob = null
        _state.update { it.copy(countdownRemaining = 0) }
    }

    private fun startRecordingInternal(syncPlayTrack: Boolean) {
        val s = _state.value
        val effectiveAudioMode = when (s.audioMode) {
            AudioMode.INTERNAL -> {
                if (s.hasAudioPermission && InternalAudioCaptureService.activeProjection != null) {
                    AudioMode.INTERNAL
                } else if (s.hasAudioPermission) {
                    showToast("Захват не запущен — пишу через Микро")
                    AudioMode.MIC
                } else {
                    AudioMode.MUTE
                }
            }
            AudioMode.MIC -> if (s.hasAudioPermission) AudioMode.MIC else AudioMode.MUTE
            AudioMode.MUTE -> AudioMode.MUTE
        }

        val ok = engine.startRecording(
            audioMode = effectiveAudioMode,
            mediaProjection = InternalAudioCaptureService.activeProjection,
            syncOffsetMs = s.syncOffsetMs,
            onAudioLevel = { level ->
                _state.update { it.copy(audioLevel = level) }
            },
            onSilenceDetected = {
                _state.update {
                    it.copy(
                        audioSilenceWarning = "Нет сигнала от плеера — переключись на Микро или сними ограничение в ReVanced"
                    )
                }
            }
        )
        if (!ok) return

        startedTrackWithRecording = syncPlayTrack
        if (syncPlayTrack) {
            musicSync.play()
        }

        hapticStrong()
        _state.update {
            it.copy(
                isRecording = true,
                recordingElapsedMs = 0L,
                audioLevel = 0f,
                audioSilenceWarning = null,
                showQualityMenu = false,
                showAudioPanel = false,
                showQuickSettings = false
            )
        }

        val startedAt = System.currentTimeMillis()
        val limitMs = s.autoStopOption.seconds * 1000L
        val trackDur = s.musicTrack.durationMs
        val trackStart = s.musicTrack.startOffsetMs
        recordingTickerJob?.cancel()
        recordingTickerJob = viewModelScope.launch {
            while (_state.value.isRecording) {
                val elapsed = System.currentTimeMillis() - startedAt
                _state.update { it.copy(recordingElapsedMs = elapsed) }
                val hitTimerLimit = limitMs > 0L && elapsed >= limitMs
                val hitTrackEnd = syncPlayTrack && trackDur > 0L && trackStart + elapsed >= trackDur
                if (hitTimerLimit || hitTrackEnd) {
                    stopRecordingInternal()
                    break
                }
                delay(50)
            }
        }
    }

    private fun stopRecordingInternal() {
        recordingTickerJob?.cancel()
        recordingTickerJob = null
        if (startedTrackWithRecording) {
            musicSync.pause()
            startedTrackWithRecording = false
        }
        hapticStrong()
        _state.update { it.copy(isRecording = false, recordingElapsedMs = 0L, audioLevel = 0f) }

        viewModelScope.launch(Dispatchers.IO) {
            val saved = engine.stopRecording()
            if (saved != null) {
                val a = saved.analysis
                val item = MediaItem(
                    uri = saved.uri,
                    displayName = saved.displayName,
                    isVideo = true,
                    durationMs = a.durationMs,
                    width = a.width,
                    height = a.height,
                    measuredFps = a.measuredFps,
                    sizeBytes = a.sizeBytes,
                    dateAddedSec = System.currentTimeMillis() / 1000L
                )
                val summary = "Сохранено • ${a.width}×${a.height} • ${"%.1f".format(a.measuredFps)} fps • ${MediaAnalyzer.formatSizeMb(a.sizeBytes)}"
                withContext(Dispatchers.Main) {
                    _state.update {
                        it.copy(
                            latestMedia = item,
                            recentMedia = (listOf(item) + it.recentMedia.filterNot { m -> m.uri == item.uri }).take(12)
                        )
                    }
                    showToast(summary)
                }
            } else {
                withContext(Dispatchers.Main) {
                    showToast("Не удалось сохранить видео")
                }
            }
        }
    }

    private fun capturePhotoInternal() {
        hapticStrong()
        _state.update { it.copy(isCapturingPhoto = true, flashPulse = true) }
        viewModelScope.launch {
            delay(130)
            _state.update { it.copy(flashPulse = false) }
        }
        engine.takePhoto { uri, w, h, sizeBytes, dngSaved, err ->
            viewModelScope.launch {
                _state.update { it.copy(isCapturingPhoto = false) }
                if (uri != null) {
                    val item = MediaItem(
                        uri = uri,
                        displayName = if (w >= 6000) "Фото 50MP" else "Фото",
                        isVideo = false,
                        width = w,
                        height = h,
                        sizeBytes = sizeBytes,
                        dateAddedSec = System.currentTimeMillis() / 1000L
                    )
                    _state.update {
                        it.copy(
                            latestMedia = item,
                            recentMedia = (listOf(item) + it.recentMedia).take(12)
                        )
                    }
                    val mp = if (w > 0 && h > 0) "${"%.1f".format((w.toLong() * h.toLong()) / 1_000_000.0)} МП" else "Фото"
                    val res = if (w > 0 && h > 0) " • ${w}×${h}" else ""
                    val dng = if (dngSaved) " + DNG" else ""
                    val gpuTag = when (_state.value.gpuConfig.photoComputeMode) {
                        PhotoComputeMode.SINGLE -> ""
                        PhotoComputeMode.DENOISE_BURST -> " • NR4"
                        PhotoComputeMode.HDR_BURST -> " • HDR"
                        PhotoComputeMode.SUPER_RES_2X -> " • 2×SR"
                    }
                    showToast("$mp$res$gpuTag$dng")
                } else {
                    showToast("Ошибка фото: ${err ?: "неизвестно"}")
                }
            }
        }
    }

    fun deleteSelectedMedia() {
        val item = _state.value.selectedPreviewMedia ?: _state.value.latestMedia ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { getApplication<Application>().contentResolver.delete(item.uri, null, null) }
            withContext(Dispatchers.Main) {
                _state.update { it.copy(showPreviewDialog = false, selectedPreviewMedia = null) }
                showToast("Дубль удалён")
                refreshRecentMedia()
            }
        }
    }

    fun refreshRecentMedia() {
        viewModelScope.launch(Dispatchers.IO) {
            val resolver = getApplication<Application>().contentResolver
            val items = mutableListOf<MediaItem>()

            // Videos
            runCatching {
                val projection = arrayOf(
                    MediaStore.Video.Media._ID,
                    MediaStore.Video.Media.DISPLAY_NAME,
                    MediaStore.Video.Media.DURATION,
                    MediaStore.Video.Media.WIDTH,
                    MediaStore.Video.Media.HEIGHT,
                    MediaStore.Video.Media.SIZE,
                    MediaStore.Video.Media.DATE_ADDED
                )
                val sort = "${MediaStore.Video.Media.DATE_ADDED} DESC"
                val sel = "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ?"
                val args = arrayOf("%LipSyncCam%")
                resolver.query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, projection, sel, args, sort)?.use { c ->
                    while (c.moveToNext() && items.size < 12) {
                        val id = c.getLong(0)
                        val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                        items += MediaItem(
                            uri = uri,
                            displayName = c.getString(1) ?: "video.mp4",
                            isVideo = true,
                            durationMs = c.getLong(2),
                            width = c.getInt(3),
                            height = c.getInt(4),
                            sizeBytes = c.getLong(5),
                            dateAddedSec = c.getLong(6)
                        )
                    }
                }
            }

            // Photos
            runCatching {
                val projection = arrayOf(
                    MediaStore.Images.Media._ID,
                    MediaStore.Images.Media.DISPLAY_NAME,
                    MediaStore.Images.Media.WIDTH,
                    MediaStore.Images.Media.HEIGHT,
                    MediaStore.Images.Media.SIZE,
                    MediaStore.Images.Media.DATE_ADDED
                )
                val sort = "${MediaStore.Images.Media.DATE_ADDED} DESC"
                val sel = "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?"
                val args = arrayOf("%LipSyncCam%")
                resolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, projection, sel, args, sort)?.use { c ->
                    while (c.moveToNext() && items.size < 20) {
                        val id = c.getLong(0)
                        val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                        items += MediaItem(
                            uri = uri,
                            displayName = c.getString(1) ?: "photo.jpg",
                            isVideo = false,
                            width = c.getInt(2),
                            height = c.getInt(3),
                            sizeBytes = c.getLong(4),
                            dateAddedSec = c.getLong(5)
                        )
                    }
                }
            }

            val sorted = items.sortedByDescending { it.dateAddedSec }.take(12)
            withContext(Dispatchers.Main) {
                _state.update {
                    it.copy(
                        recentMedia = sorted,
                        latestMedia = sorted.firstOrNull()
                    )
                }
            }
        }
    }

    private fun showToast(text: String) {
        toastJob?.cancel()
        val toast = SavedToast(text)
        _state.update { it.copy(savedToast = toast) }
        toastJob = viewModelScope.launch {
            delay(3400)
            _state.update { if (it.savedToast?.id == toast.id) it.copy(savedToast = null) else it }
        }
    }

    private fun hapticTick() {
        runCatching {
            val vib = getVibrator()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                vib?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
            } else {
                @Suppress("DEPRECATION")
                vib?.vibrate(14)
            }
        }
    }

    private fun hapticStrong() {
        runCatching {
            val vib = getVibrator()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                vib?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
            } else {
                @Suppress("DEPRECATION")
                vib?.vibrate(28)
            }
        }
    }

    private fun getVibrator(): Vibrator? {
        val app = getApplication<Application>()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (app.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            app.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    override fun onCleared() {
        musicSync.release()
        levelSensor.stop()
        gyroEisSensor.stop()
        engine.release()
        super.onCleared()
    }
}
