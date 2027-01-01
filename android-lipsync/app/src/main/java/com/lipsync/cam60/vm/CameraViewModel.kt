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
import com.lipsync.cam60.camera.MediaAnalyzer
import com.lipsync.cam60.model.AudioMode
import com.lipsync.cam60.model.AutoStopOption
import com.lipsync.cam60.model.CameraMode
import com.lipsync.cam60.model.CameraUiState
import com.lipsync.cam60.model.FlashMode
import com.lipsync.cam60.model.GlFilter
import com.lipsync.cam60.model.MediaItem
import com.lipsync.cam60.model.RenderPipeline
import com.lipsync.cam60.model.SavedToast
import com.lipsync.cam60.model.TimerOption
import com.lipsync.cam60.model.VideoResolution
import com.lipsync.cam60.music.MusicSyncManager
import com.lipsync.cam60.sensors.LevelSensor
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

    private val _state = MutableStateFlow(CameraUiState())
    val state: StateFlow<CameraUiState> = _state.asStateFlow()

    private val musicSync = MusicSyncManager(application.applicationContext)

    private val engine = Camera2Engine(
        context = application.applicationContext,
        onFpsUpdate = { metrics ->
            _state.update { it.copy(fpsMetrics = metrics) }
        },
        onHalUpdate = { diag ->
            _state.update { it.copy(diagnostics = diag) }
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

    private var timerJob: Job? = null
    private var recordingTickerJob: Job? = null
    private var toastJob: Job? = null
    private var startedTrackWithRecording = false

    init {
        engine.startThreadAndInspect()
        refreshLatestMedia()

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
                    s.copy(
                        internalAudioReady = ready,
                        audioMode = if (!ready && s.audioMode == AudioMode.INTERNAL && !s.isRecording) {
                            s.audioMode
                        } else s.audioMode
                    )
                }
            }
        }
    }

    fun onPermissionsUpdated(cameraGranted: Boolean, audioGranted: Boolean, notifGranted: Boolean = true) {
        _state.update { s ->
            s.copy(
                hasCameraPermission = cameraGranted,
                hasAudioPermission = audioGranted,
                hasNotificationPermission = notifGranted,
                audioMode = if (!audioGranted && s.audioMode != AudioMode.MUTE) AudioMode.MUTE else s.audioMode
            )
        }
        if (cameraGranted) {
            engine.openCamera(_state.value.isFrontCamera)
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
        if (s.showLevel) levelSensor.start()
        if (s.hasCameraPermission) {
            engine.openCamera(s.isFrontCamera)
        }
        musicSync.startListening()
        refreshLatestMedia()
    }

    fun onPause() {
        cancelCountdown()
        if (_state.value.isRecording) {
            stopRecordingInternal()
        }
        levelSensor.stop()
        engine.pauseAndClose()
    }

    fun onPreviewSurfaceAvailable(surface: Surface?, width: Int, height: Int) {
        engine.setPreviewSurface(surface, width, height)
    }

    fun setMode(mode: CameraMode) {
        if (_state.value.isRecording) return
        _state.update {
            it.copy(
                mode = mode,
                showFilterStrip = if (mode == CameraMode.EFFECTS) true else false,
                showQualityMenu = false,
                showAudioPanel = false,
                showQuickSettings = false
            )
        }
        val s = _state.value
        engine.updateVideoConfig(
            newResolution = s.resolution,
            newFps = s.targetFps,
            newPipeline = s.pipeline,
            isPhotoMode = mode == CameraMode.PHOTO
        )
        hapticTick()
    }

    fun setResolution(res: VideoResolution) {
        if (_state.value.isRecording) return
        _state.update { it.copy(resolution = res) }
        val s = _state.value
        engine.updateVideoConfig(res, s.targetFps, s.pipeline, s.mode == CameraMode.PHOTO)
        hapticTick()
    }

    fun setTargetFps(fps: Int) {
        if (_state.value.isRecording) return
        _state.update { it.copy(targetFps = fps) }
        val s = _state.value
        engine.updateVideoConfig(s.resolution, fps, s.pipeline, s.mode == CameraMode.PHOTO)
        hapticTick()
    }

    fun setPipeline(pipeline: RenderPipeline) {
        if (_state.value.isRecording) return
        _state.update { it.copy(pipeline = pipeline) }
        val s = _state.value
        engine.updateVideoConfig(s.resolution, s.targetFps, pipeline, s.mode == CameraMode.PHOTO)
        showToast(if (pipeline == RenderPipeline.DIRECT) "Режим Direct (без шейдеров)" else "Режим GL (OpenGL ES 3.2)")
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
        if (_state.value.pipeline == RenderPipeline.DIRECT && _state.value.isFrontCamera) {
            showToast("В Direct зеркало видно в превью; для MP4 выберите GL")
        }
        hapticTick()
    }

    fun toggleGrid() {
        _state.update { it.copy(showGrid = !it.showGrid) }
        hapticTick()
    }

    fun toggleLevel() {
        val next = !_state.value.showLevel
        _state.update { it.copy(showLevel = next) }
        if (next) levelSensor.start() else levelSensor.stop()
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

    // ---- Panels (strictly mutually exclusive!) ----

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
    fun openPreview() {
        if (_state.value.latestMedia != null) _state.update { it.copy(showPreviewDialog = true) }
    }
    fun closePreview() = _state.update { it.copy(showPreviewDialog = false) }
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
        if (s.mode == CameraMode.PHOTO) {
            val sec = s.timerOption.seconds
            if (sec > 0) {
                startCountdown(sec) { capturePhotoInternal() }
            } else {
                capturePhotoInternal()
            }
            return
        }

        val shouldSyncTrack = s.mode == CameraMode.LIPSYNC &&
            s.musicTrack.hasActivePlayer &&
            s.musicTrack.autoStartTrack

        if (shouldSyncTrack) {
            // 1. Pause & rewind immediately to chosen start offset while app stays in foreground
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
                        audioSilenceWarning = "Нет сигнала от плеера — переключись на Микро или сними ограничение захвата в ReVanced"
                    )
                }
            }
        )
        if (!ok) return

        // 2. Trigger YouTube Music play() at the exact moment 60 fps recording begins (foreground!)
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
                    _state.update { it.copy(latestMedia = item) }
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
        engine.takePhoto { uri, err ->
            viewModelScope.launch {
                _state.update { it.copy(isCapturingPhoto = false) }
                if (uri != null) {
                    _state.update {
                        it.copy(
                            latestMedia = MediaItem(
                                uri = uri,
                                displayName = "Фото",
                                isVideo = false,
                                dateAddedSec = System.currentTimeMillis() / 1000L
                            )
                        )
                    }
                    showToast("Фото сохранено в DCIM/LipSyncCam")
                } else {
                    showToast("Ошибка фото: ${err ?: "неизвестно"}")
                }
            }
        }
    }

    fun deleteLatestMedia() {
        val item = _state.value.latestMedia ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { getApplication<Application>().contentResolver.delete(item.uri, null, null) }
            withContext(Dispatchers.Main) {
                _state.update { it.copy(showPreviewDialog = false) }
                showToast("Дубль удалён")
                refreshLatestMedia()
            }
        }
    }

    fun refreshLatestMedia() {
        viewModelScope.launch(Dispatchers.IO) {
            val resolver = getApplication<Application>().contentResolver
            val found = runCatching {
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
                    if (c.moveToFirst()) {
                        val id = c.getLong(0)
                        val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                        MediaItem(
                            uri = uri,
                            displayName = c.getString(1) ?: "video.mp4",
                            isVideo = true,
                            durationMs = c.getLong(2),
                            width = c.getInt(3),
                            height = c.getInt(4),
                            sizeBytes = c.getLong(5),
                            dateAddedSec = c.getLong(6)
                        )
                    } else null
                }
            }.getOrNull()
            withContext(Dispatchers.Main) {
                _state.update { it.copy(latestMedia = found) }
            }
        }
    }

    private fun showToast(text: String) {
        toastJob?.cancel()
        val toast = SavedToast(text)
        _state.update { it.copy(savedToast = toast) }
        toastJob = viewModelScope.launch {
            delay(3600)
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
        engine.release()
        super.onCleared()
    }
}
