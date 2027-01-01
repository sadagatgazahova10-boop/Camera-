package com.lipsync.cam60.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.shape.CircleShape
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
import com.lipsync.cam60.ui.components.CountdownOverlay
import com.lipsync.cam60.ui.components.FilterStrip
import com.lipsync.cam60.ui.components.FocusReticleOverlay
import com.lipsync.cam60.ui.components.HalDiagnosticsDialog
import com.lipsync.cam60.ui.components.HorizontalLevelGauge
import com.lipsync.cam60.ui.components.LiquidGlassSurface
import com.lipsync.cam60.ui.components.ModeSwitcherPill
import com.lipsync.cam60.ui.components.QualityPopover
import com.lipsync.cam60.ui.components.QuickSettingsPanel
import com.lipsync.cam60.ui.components.RingLightOverlay
import com.lipsync.cam60.ui.components.RuleOfThirdsGrid
import com.lipsync.cam60.ui.components.SavedToastCapsule
import com.lipsync.cam60.ui.components.ShutterRow
import com.lipsync.cam60.ui.components.TopCameraBar
import com.lipsync.cam60.ui.components.VideoPreviewDialog
import com.lipsync.cam60.ui.components.ZoomPill
import com.lipsync.cam60.ui.theme.CamColors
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

    // Boost screen brightness when Ring Light is active; restore cleanly on disable/dispose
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

    // Load thumbnail of latest recorded clip/photo
    var latestThumb by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(state.latestMedia?.uri) {
        val item = state.latestMedia
        latestThumb = if (item != null) {
            withContext(Dispatchers.IO) {
                MediaAnalyzer.loadThumbnail(context, item.uri, item.isVideo)
            }
        } else null
    }

    // Focus reticle state
    var previewSize by remember { mutableStateOf(IntSize(1080, 1920)) }
    var focusVisible by remember { mutableStateOf(false) }
    var focusX by remember { mutableFloatStateOf(0f) }
    var focusY by remember { mutableFloatStateOf(0f) }
    var focusHideTick by remember { mutableStateOf(0) }

    LaunchedEffect(focusHideTick, state.aeAfLocked) {
        if (focusVisible && !state.aeAfLocked) {
            delay(3200)
            focusVisible = false
        }
    }

    val expRange = (state.exposureMax - state.exposureMin).coerceAtLeast(1)
    val exposureNorm = ((state.exposureIndex - state.exposureMin).toFloat() / expRange.toFloat()).coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CamColors.AmoledBlack)
    ) {
        // 1. Center 9:16 Camera Preview Frame (AMOLED black margins around curved edges / top / bottom)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .aspectRatio(9f / 16f)
                    .clip(RoundedCornerShape(30.dp))
                    .background(Color(0xFF0A0A0C))
                    .onSizeChanged { previewSize = it }
                    .pointerInput(Unit) {
                        detectTransformGestures { _, _, zoomChange, _ ->
                            if (kotlin.math.abs(zoomChange - 1f) > 0.01f) {
                                viewModel.setZoom(state.zoomRatio * zoomChange)
                            }
                        }
                    }
                    .pointerInput(state.showQualityMenu, state.showQuickSettings) {
                        detectTapGestures(
                            onTap = { offset ->
                                if (state.showQualityMenu || state.showQuickSettings) {
                                    viewModel.closeQualityMenu()
                                    viewModel.closeQuickSettings()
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
                    .pointerInput(state.mode) {
                        detectVerticalDragGestures { _, dragAmount ->
                            if (dragAmount < -28f) {
                                viewModel.setFilterStripVisible(true)
                            } else if (dragAmount > 28f && state.mode != CameraMode.EFFECTS) {
                                viewModel.setFilterStripVisible(false)
                            }
                        }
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

                // Grid 3x3
                if (state.showGrid) {
                    RuleOfThirdsGrid()
                }

                // Horizontal level gauge
                if (state.showLevel) {
                    HorizontalLevelGauge(
                        angleDeg = state.levelAngleDeg,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                // Ring Light screen frame
                RingLightOverlay(
                    visible = ringLightActive,
                    brightness = state.ringLightBrightness,
                    warmth = state.ringLightWarmth
                )

                // Photo shutter white pulse
                AnimatedVisibility(
                    visible = state.flashPulse,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.White.copy(alpha = 0.68f))
                    )
                }

                // Focus & Exposure slider overlay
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

                // Countdown 3/5/10s overlay
                CountdownOverlay(
                    secondsLeft = state.countdownRemaining,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }

        // 2. Top Floating Liquid Glass Bar & Popovers
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 10.dp)
                .align(Alignment.TopCenter),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            TopCameraBar(
                state = state,
                onQualityClick = viewModel::toggleQualityMenu,
                onFlashClick = viewModel::cycleFlashMode,
                onMenuClick = viewModel::toggleQuickSettings,
                onUnlockAeAf = viewModel::unlockAeAf
            )

            Spacer(Modifier.height(10.dp))

            SavedToastCapsule(message = state.savedToast?.message)

            if (state.errorBanner != null) {
                Spacer(Modifier.height(8.dp))
                LiquidGlassSurface(
                    shape = CircleShape,
                    strong = true,
                    borderColor = CamColors.RecordRed.copy(alpha = 0.7f),
                    modifier = Modifier
                        .padding(horizontal = 18.dp)
                        .clickable { viewModel.dismissError() }
                ) {
                    Text(
                        text = state.errorBanner,
                        color = CamColors.RecordRed,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            QualityPopover(
                visible = state.showQualityMenu,
                resolution = state.resolution,
                targetFps = state.targetFps,
                liveFps = state.fpsMetrics.liveFps,
                pipeline = state.pipeline,
                onSelectResolution = viewModel::setResolution,
                onSelectFps = viewModel::setTargetFps,
                onSelectPipeline = viewModel::setPipeline
            )

            QuickSettingsPanel(
                visible = state.showQuickSettings,
                state = state,
                onTimer = viewModel::setTimerOption,
                onAutoStop = viewModel::setAutoStopOption,
                onToggleFilters = {
                    viewModel.closeQuickSettings()
                    viewModel.toggleFilterStrip()
                },
                onToggleMirror = viewModel::toggleMirrorFront,
                onToggleGrid = viewModel::toggleGrid,
                onToggleLevel = viewModel::toggleLevel,
                onToggleAudio = viewModel::toggleAudioMode,
                onCycleFlash = viewModel::cycleFlashMode,
                onRingBrightness = viewModel::setRingLightBrightness,
                onRingWarmth = viewModel::setRingLightWarmth,
                onTogglePipeline = {
                    val next = if (state.pipeline == RenderPipeline.GL) RenderPipeline.DIRECT else RenderPipeline.GL
                    viewModel.setPipeline(next)
                },
                onOpenDiagnostics = viewModel::openDiagnostics
            )
        }

        // 3. Bottom Liquid Glass Control Cluster
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 14.dp)
                .align(Alignment.BottomCenter),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FilterStrip(
                visible = state.showFilterStrip && !state.isRecording,
                activeFilter = state.activeFilter,
                intensity = state.filterIntensity,
                isDirectMode = state.pipeline == RenderPipeline.DIRECT,
                onSelectFilter = viewModel::setFilter,
                onIntensityChange = viewModel::setFilterIntensity
            )

            ZoomPill(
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

            // Swipe up on bottom mode pill opens quick settings (iOS 26 gesture)
            ModeSwitcherPill(
                activeMode = state.mode,
                onSelectMode = viewModel::setMode,
                modifier = Modifier.pointerInput(Unit) {
                    detectVerticalDragGestures { _, drag ->
                        if (drag < -24f) viewModel.toggleQuickSettings()
                    }
                }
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
