package com.lipsync.cam60.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.projection.MediaProjectionManager
import android.provider.Settings
import android.view.Surface
import android.view.TextureView
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.lipsync.cam60.camera.MediaAnalyzer
import com.lipsync.cam60.model.CameraMode
import com.lipsync.cam60.model.CameraUiState
import com.lipsync.cam60.model.FlashMode
import com.lipsync.cam60.model.RenderPipeline
import com.lipsync.cam60.ui.components.AudioMusicPanel
import com.lipsync.cam60.ui.components.CountdownOverlay
import com.lipsync.cam60.ui.components.FilterStrip
import com.lipsync.cam60.ui.components.FocusReticleOverlay
import com.lipsync.cam60.ui.components.HalDiagnosticsDialog
import com.lipsync.cam60.ui.components.HorizontalLevelGauge
import com.lipsync.cam60.ui.components.ModeRow
import com.lipsync.cam60.ui.components.MusicTrackStrip
import com.lipsync.cam60.ui.components.QualityPanel
import com.lipsync.cam60.ui.components.QuickSettingsPanel
import com.lipsync.cam60.ui.components.RingLightOverlay
import com.lipsync.cam60.ui.components.RuleOfThirdsGrid
import com.lipsync.cam60.ui.components.SavedToastBanner
import com.lipsync.cam60.ui.components.ShutterRow
import com.lipsync.cam60.ui.components.SolidPanel
import com.lipsync.cam60.ui.components.StatusBarChip
import com.lipsync.cam60.ui.components.TopCameraBar
import com.lipsync.cam60.ui.components.VideoPreviewDialog
import com.lipsync.cam60.ui.components.ZoomRow
import com.lipsync.cam60.ui.theme.CamColors
import com.lipsync.cam60.ui.theme.CamShapes
import com.lipsync.cam60.vm.CameraViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun CameraScreen(
    state: CameraUiState,
    viewModel: CameraViewModel
) {
    val context = LocalContext.current
    val activity = context as? Activity

    // MediaProjection launcher for AudioPlaybackCapture (internal music recording)
    val projectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            viewModel.onMediaProjectionResult(result.resultCode, result.data)
        } else {
            viewModel.onMediaProjectionResult(result.resultCode, null)
        }
    }

    val requestInternalAudio: () -> Unit = {
        val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projectionLauncher.launch(mpm.createScreenCaptureIntent())
    }

    val openNotificationListenerSettings: () -> Unit = {
        runCatching {
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    val ringLightActive = state.flashMode == FlashMode.RING || state.flashMode == FlashMode.LED_AND_RING
    DisposableEffect(ringLightActive, state.ringLightBrightness) {
        val window = activity?.window
        val prevBrightness = window?.attributes?.screenBrightness
            ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        if (window != null && ringLightActive) {
            val lp = window.attributes
            lp.screenBrightness = (0.55f + state.ringLightBrightness * 0.45f).coerceIn(0.55f, 1f)
            window.attributes = lp
        }
        onDispose {
            if (window != null && ringLightActive) {
                val lp = window.attributes
                lp.screenBrightness = prevBrightness
                window.attributes = lp
            }
        }
    }

    var latestThumb by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(state.latestMedia?.uri) {
        val item = state.latestMedia
        latestThumb = if (item != null) {
            withContext(Dispatchers.IO) {
                MediaAnalyzer.loadThumbnail(context, item.uri, item.isVideo)
            }
        } else null
    }

    var previewSize by remember { mutableStateOf(IntSize(1080, 1920)) }
    var focusVisible by remember { mutableStateOf(false) }
    var focusX by remember { mutableFloatStateOf(0f) }
    var focusY by remember { mutableFloatStateOf(0f) }
    var focusHideTick by remember { mutableStateOf(0) }

    LaunchedEffect(focusHideTick, state.aeAfLocked) {
        if (focusVisible && !state.aeAfLocked) {
            delay(3000)
            focusVisible = false
        }
    }

    val expRange = (state.exposureMax - state.exposureMin).coerceAtLeast(1)
    val exposureNorm = ((state.exposureIndex - state.exposureMin).toFloat() / expRange.toFloat()).coerceIn(0f, 1f)
    val showMusicStrip = state.mode == CameraMode.LIPSYNC || state.musicTrack.hasActivePlayer

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CamColors.AmoledBlack)
            .statusBarsPadding()
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // 1. Top Solid Symmetrical Bar (4 equal buttons, height 42.dp, 16.dp side padding)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            TopCameraBar(
                state = state,
                onQualityClick = viewModel::toggleQualityMenu,
                onDiagnosticsClick = viewModel::openDiagnostics,
                onAudioClick = viewModel::toggleAudioPanel,
                onMenuClick = viewModel::toggleQuickSettings
            )

            if (showMusicStrip) {
                MusicTrackStrip(
                    track = state.musicTrack,
                    onSeekStart = viewModel::seekMusicToStart,
                    onTogglePlay = viewModel::toggleMusicPlayPause,
                    onOpenAudioPanel = viewModel::toggleAudioPanel
                )
            }
        }

        // 2. Center Preview (clean 9:16 surface with overlaid dropdown panels & status chips)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .aspectRatio(9f / 16f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF0A0A0C))
                    .onSizeChanged { previewSize = it }
                    .pointerInput(Unit) {
                        detectTransformGestures { _, _, zoomChange, _ ->
                            if (kotlin.math.abs(zoomChange - 1f) > 0.01f) {
                                viewModel.setZoom(state.zoomRatio * zoomChange)
                            }
                        }
                    }
                    .pointerInput(state.showQualityMenu, state.showAudioPanel, state.showQuickSettings) {
                        detectTapGestures(
                            onTap = { offset ->
                                if (state.showQualityMenu || state.showAudioPanel || state.showQuickSettings) {
                                    viewModel.closeAllPanels()
                                    return@detectTapGestures
                                }
                                focusX = offset.x
                                focusY = offset.y
                                focusVisible = true
                                focusHideTick++
                                val nx = (offset.x / previewSize.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                val ny = (offset.y / previewSize.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                viewModel.focusAt(nx, ny, lock = false)
                            },
                            onLongPress = { offset ->
                                focusX = offset.x
                                focusY = offset.y
                                focusVisible = true
                                focusHideTick++
                                val nx = (offset.x / previewSize.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                val ny = (offset.y / previewSize.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                viewModel.focusAt(nx, ny, lock = true)
                            }
                        )
                    }
            ) {
                var activeSurface by remember { mutableStateOf<Surface?>(null) }

                AndroidView(
                    factory = { ctx ->
                        TextureView(ctx).apply {
                            isOpaque = false
                            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                                    val surf = Surface(st)
                                    activeSurface = surf
                                    viewModel.onPreviewSurfaceAvailable(surf, w, h)
                                }

                                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                                    val surf = activeSurface ?: Surface(st).also { activeSurface = it }
                                    viewModel.onPreviewSurfaceAvailable(surf, w, h)
                                }

                                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                    viewModel.onPreviewSurfaceAvailable(null, 0, 0)
                                    activeSurface?.release()
                                    activeSurface = null
                                    return true
                                }

                                override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                            }
                        }
                    },
                    update = { tv ->
                        val matrix = Matrix()
                        if (state.pipeline == RenderPipeline.DIRECT && state.isFrontCamera && !state.mirrorFront) {
                            matrix.setScale(-1f, 1f, tv.width / 2f, tv.height / 2f)
                        }
                        tv.setTransform(matrix)
                    },
                    modifier = Modifier.fillMaxSize()
                )

                if (state.showGrid) {
                    RuleOfThirdsGrid()
                }
                if (state.showLevel) {
                    HorizontalLevelGauge(
                        angleDeg = state.levelAngleDeg,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
                RingLightOverlay(
                    visible = ringLightActive,
                    brightness = state.ringLightBrightness,
                    warmth = state.ringLightWarmth
                )
                androidx.compose.animation.AnimatedVisibility(
                    visible = state.flashPulse,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.65f)))
                }
                FocusReticleOverlay(
                    visible = focusVisible,
                    xPx = focusX,
                    yPx = focusY,
                    locked = state.aeAfLocked,
                    exposureNorm = exposureNorm,
                    onExposureChange = { norm ->
                        focusHideTick++
                        val idx = (state.exposureMin + norm * expRange).toInt()
                        viewModel.setExposureIndex(idx)
                    }
                )
                CountdownOverlay(
                    secondsLeft = state.countdownRemaining,
                    modifier = Modifier.align(Alignment.Center)
                )

                StatusBarChip(
                    state = state,
                    onUnlockAeAf = viewModel::unlockAeAf,
                    onDiagnosticsClick = viewModel::openDiagnostics,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 10.dp)
                )

                SavedToastBanner(
                    message = state.savedToast?.message,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 10.dp)
                )

                if (state.errorBanner != null) {
                    SolidPanel(
                        shape = CamShapes.Button,
                        backgroundColor = Color(0xFF2B1D12),
                        borderColor = CamColors.FpsAmber,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .clickable {
                                viewModel.dismissError()
                                viewModel.openDiagnostics()
                            }
                    ) {
                        Text(
                            text = "${state.errorBanner} • лог",
                            color = CamColors.FpsAmber,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // Full-width symmetrical dropdown panels (always anchored cleanly with 16.dp margins)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
            ) {
                QualityPanel(
                    visible = state.showQualityMenu,
                    resolution = state.resolution,
                    targetFps = state.targetFps,
                    liveFps = state.fpsMetrics.liveFps,
                    hfpsLabel = state.diagnostics.hfpsStatus.shortLabel,
                    pipeline = state.pipeline,
                    onSelectResolution = viewModel::setResolution,
                    onSelectFps = viewModel::setTargetFps,
                    onSelectPipeline = viewModel::setPipeline,
                    onOpenDiagnostics = viewModel::openDiagnostics
                )

                AudioMusicPanel(
                    visible = state.showAudioPanel,
                    state = state,
                    onSelectAudioMode = { mode ->
                        viewModel.selectAudioMode(mode, requestInternalAudio)
                    },
                    onOpenNotificationAccess = openNotificationListenerSettings,
                    onRefreshSessions = viewModel::refreshMusicSessions,
                    onToggleAutoStart = viewModel::toggleAutoStartTrack,
                    onStartOffsetChange = viewModel::setMusicStartOffsetMs,
                    onRememberCurrent = viewModel::rememberCurrentTrackMoment,
                    onResetStart = viewModel::resetMusicStartOffset,
                    onSelectSyncPreset = viewModel::setSyncOffsetMs,
                    onAdjustSync = viewModel::adjustSyncOffsetMs,
                    onDismissSilenceWarning = viewModel::dismissSilenceWarning
                )

                QuickSettingsPanel(
                    visible = state.showQuickSettings,
                    state = state,
                    onCycleFlash = viewModel::cycleFlashMode,
                    onToggleMirror = viewModel::toggleMirrorFront,
                    onToggleGrid = viewModel::toggleGrid,
                    onToggleLevel = viewModel::toggleLevel,
                    onToggleFilters = {
                        viewModel.closeAllPanels()
                        viewModel.toggleFilterStrip()
                    },
                    onOpenDiagnostics = viewModel::openDiagnostics,
                    onCycleTimer = viewModel::cycleTimerOption,
                    onCycleAutoStop = viewModel::cycleAutoStopOption,
                    onClose = viewModel::closeAllPanels,
                    onRingBrightness = viewModel::setRingLightBrightness,
                    onRingWarmth = viewModel::setRingLightWarmth
                )
            }
        }

        // 3. Bottom Solid Symmetrical Cluster
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterStrip(
                visible = state.showFilterStrip && !state.isRecording,
                activeFilter = state.activeFilter,
                intensity = state.filterIntensity,
                isDirectMode = state.pipeline == RenderPipeline.DIRECT,
                onSelectFilter = viewModel::setFilter,
                onIntensityChange = viewModel::setFilterIntensity
            )

            ZoomRow(
                zoomRatio = state.zoomRatio,
                maxZoom = state.maxZoomRatio,
                onSelectZoom = viewModel::setZoom
            )

            ShutterRow(
                state = state,
                thumbnail = latestThumb,
                onThumbnailClick = viewModel::openPreview,
                onShutterClick = viewModel::onShutterClick,
                onFlipClick = viewModel::switchCamera
            )

            ModeRow(
                activeMode = state.mode,
                onSelectMode = viewModel::setMode
            )
        }
    }

    if (state.showDiagnostics) {
        HalDiagnosticsDialog(
            state = state.diagnostics,
            onDismiss = viewModel::closeDiagnostics
        )
    }

    val media = state.latestMedia
    if (state.showPreviewDialog && media != null) {
        VideoPreviewDialog(
            item = media,
            onDismiss = viewModel::closePreview,
            onDelete = viewModel::deleteLatestMedia
        )
    }
}
