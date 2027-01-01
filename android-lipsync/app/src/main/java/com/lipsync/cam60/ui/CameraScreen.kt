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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lipsync.cam60.camera.MediaAnalyzer
import com.lipsync.cam60.model.AudioMode
import com.lipsync.cam60.model.CameraMode
import com.lipsync.cam60.model.CameraUiState
import com.lipsync.cam60.model.FlashMode
import com.lipsync.cam60.model.PreviewCropMode
import com.lipsync.cam60.model.RenderPipeline
import com.lipsync.cam60.ui.components.AudioMusicPanel
import com.lipsync.cam60.ui.components.CamIcons
import com.lipsync.cam60.ui.components.CountdownOverlay
import com.lipsync.cam60.ui.components.FilterStrip
import com.lipsync.cam60.ui.components.FocusReticleOverlay
import com.lipsync.cam60.ui.components.HalDiagnosticsDialog
import com.lipsync.cam60.ui.components.HorizontalLevelGauge
import com.lipsync.cam60.ui.components.ModeRow
import com.lipsync.cam60.ui.components.QualityPanel
import com.lipsync.cam60.ui.components.RingLightOverlay
import com.lipsync.cam60.ui.components.RuleOfThirdsGrid
import com.lipsync.cam60.ui.components.ShutterRow
import com.lipsync.cam60.ui.components.SolidPanel
import com.lipsync.cam60.ui.components.VideoPreviewDialog
import com.lipsync.cam60.ui.components.ZoomRow
import com.lipsync.cam60.ui.theme.CamColors
import com.lipsync.cam60.ui.theme.CamShapes
import com.lipsync.cam60.vm.CameraViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs

private val CamTnum = TextStyle(fontFeatureSettings = "tnum")

/**
 * Strict 4-slot Column CameraScreen for TECNO Camon 30S Pro (TECNO-CLA6, Android 16 / API 36).
 * ZERO buttons ever overlap the face! TextureView is strictly clipped inside Box.weight(1f).clipToBounds().
 */
@Composable
fun CameraScreen(
    state: CameraUiState,
    viewModel: CameraViewModel
) {
    val context = LocalContext.current
    val activity = context as? Activity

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
    val liveFps = state.fpsMetrics.liveFps
    val fpsColor = when {
        liveFps >= 55f -> CamColors.FpsGreen
        liveFps >= 10f -> CamColors.FpsAmber
        else -> CamColors.TextSecondary
    }
    val qualityLabel = when (state.mode) {
        CameraMode.PHOTO -> if (state.halConfig.remosaic50MpEnabled) "50MP" else "ФОТО"
        CameraMode.SLOWMO_120 -> "720·120"
        else -> "${state.resolution.shortLabel}·${state.targetFps}"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CamColors.PureBlack)
            .statusBarsPadding()
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // SLOT 1 — Top Bar (fixed 48.dp, 16.dp side padding, 4 equal weight(1f) buttons, gap 8.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TopSlotButton(
                text = "Назад",
                icon = CamIcons.ArrowBack,
                active = false,
                onClick = viewModel::navigateHome,
                modifier = Modifier.weight(1f)
            )
            TopSlotButton(
                text = qualityLabel,
                active = state.showQualityMenu,
                onClick = viewModel::toggleQualityMenu,
                modifier = Modifier.weight(1f)
            )
            TopSlotButton(
                text = if (liveFps > 0.5f) "${"%.1f".format(liveFps)}" else "—",
                textColor = fpsColor,
                active = false,
                onClick = viewModel::openDiagnostics,
                modifier = Modifier.weight(1f)
            )
            TopSlotButton(
                text = "HAL",
                icon = CamIcons.Sliders,
                active = false,
                onClick = viewModel::openHalSettings,
                modifier = Modifier.weight(1f)
            )
        }

        // SLOT 2 — Track Strip (ONLY in LIPSYNC mode, fixed 42.dp, strictly OUTSIDE camera window)
        if (state.mode == CameraMode.LIPSYNC) {
            val track = state.musicTrack
            SolidPanel(
                shape = CamShapes.Button,
                backgroundColor = CamColors.PanelFill,
                borderColor = if (track.isPlaying) CamColors.CameraGold else CamColors.PanelBorder,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(42.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 10.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                track.hasActivePlayer -> track.title.ifBlank { track.appLabel }
                                !track.hasNotificationAccess -> "Нет доступа к плееру"
                                else -> "Открой YouTube Music"
                            },
                            color = CamColors.TextPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        val pos = MediaAnalyzer.formatDuration(track.positionMs)
                        val dur = if (track.durationMs > 0L) MediaAnalyzer.formatDuration(track.durationMs) else "--:--"
                        Text(
                            text = if (track.hasActivePlayer) "$pos / $dur" else "Нажми ±мс для настройки",
                            color = CamColors.TextSecondary,
                            fontSize = 10.sp,
                            maxLines = 1,
                            softWrap = false,
                            style = CamTnum
                        )
                    }
                    StripSquareBtn(
                        icon = CamIcons.SkipPrev,
                        contentDesc = "К старту",
                        active = false,
                        onClick = viewModel::seekMusicToStart
                    )
                    StripSquareBtn(
                        icon = if (track.isPlaying) CamIcons.Pause else CamIcons.Play,
                        contentDesc = if (track.isPlaying) "Пауза" else "Пуск",
                        active = track.isPlaying,
                        onClick = viewModel::toggleMusicPlayPause
                    )
                    SolidPanel(
                        shape = RoundedCornerShape(9.dp),
                        backgroundColor = if (state.showAudioPanel) CamColors.PanelActive else CamColors.AmoledBlack,
                        borderColor = if (state.showAudioPanel) CamColors.CameraGold else CamColors.PanelBorder,
                        modifier = Modifier
                            .size(34.dp)
                            .clickable(onClick = viewModel::toggleAudioPanel)
                    ) {
                        Text(
                            text = "±мс",
                            color = if (state.showAudioPanel) CamColors.CameraGold else CamColors.TextPrimary,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            style = CamTnum
                        )
                    }
                }
            }
        }

        // SLOT 3 — STRICTLY SEPARATE CAMERA WINDOW (NO buttons over the face!)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 2.dp)
                .clip(RoundedCornerShape(18.dp))
                .clipToBounds()
                .background(CamColors.PureBlack),
            contentAlignment = Alignment.Center
        ) {
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                val maxW = maxWidth
                val maxH = maxHeight
                val isFit916 = state.previewCropMode == PreviewCropMode.FIT_9_16

                // Exact 9:16 portrait container in Fit mode (1:1 match with recorded MP4, ZERO stretching!)
                val targetModifier = if (isFit916) {
                    val ratio = 9f / 16f
                    val widthFromHeight = maxH * ratio
                    if (widthFromHeight <= maxW) {
                        Modifier.width(widthFromHeight).height(maxH)
                    } else {
                        Modifier.width(maxW).height(maxW / ratio)
                    }
                } else {
                    Modifier.fillMaxSize()
                }

                Box(
                    modifier = targetModifier
                        .clipToBounds()
                        .background(CamColors.PureBlack)
                        .onSizeChanged { previewSize = it }
                        .pointerInput(Unit) {
                            detectTransformGestures { _, _, zoomChange, _ ->
                                if (abs(zoomChange - 1f) > 0.01f) {
                                    viewModel.setZoom(state.zoomRatio * zoomChange)
                                }
                            }
                        }
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = { offset ->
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

                    // ONLY TextureView (NOT SurfaceView!) for exact clipping & Matrix transforms
                    AndroidView(
                        factory = { ctx ->
                            TextureView(ctx).apply {
                                isOpaque = true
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
                            val matrix = computeTextureMatrix(
                                viewW = tv.width.toFloat(),
                                viewH = tv.height.toFloat(),
                                bufferW = state.resolution.landscapeSize().width.toFloat(),
                                bufferH = state.resolution.landscapeSize().height.toFloat(),
                                isFront = state.isFrontCamera,
                                mirrorFront = state.mirrorFront,
                                isDirectMode = state.pipeline == RenderPipeline.DIRECT,
                                isFitMode = state.previewCropMode == PreviewCropMode.FIT_9_16
                            )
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
                    androidx.compose.animation.AnimatedVisibility(
                        visible = state.flashPulse,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.6f)))
                    }
                }
            }

            // Thin glowing Ring Light border strictly on inner edge of Box (never covers face!)
            RingLightOverlay(
                visible = ringLightActive,
                brightness = state.ringLightBrightness,
                warmth = state.ringLightWarmth
            )
        }

        // Compact 1-line Telemetry / Status Strip (24.dp, strictly BELOW camera window, ABOVE bottom panel)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when {
                state.isRecording -> {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(CamColors.RecordRed)
                        )
                        Text(
                            text = "REC ${MediaAnalyzer.formatDuration(state.recordingElapsedMs)}",
                            color = CamColors.RecordRed,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            style = CamTnum
                        )
                        if (state.audioMode != AudioMode.MUTE) {
                            Box(
                                modifier = Modifier
                                    .width(42.dp)
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(CamColors.PanelActive)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(state.audioLevel.coerceIn(0.05f, 1f))
                                        .background(if (state.audioLevel > 0.85f) CamColors.RecordRed else CamColors.FpsGreen)
                                )
                            }
                        }
                    }
                }
                state.fpsDropWarning != null -> {
                    Text(
                        text = state.fpsDropWarning,
                        color = CamColors.FpsAmber,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClick = viewModel::openHalSettings),
                        style = CamTnum
                    )
                }
                state.errorBanner != null -> {
                    Text(
                        text = "${state.errorBanner} • лог",
                        color = CamColors.FpsAmber,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                viewModel.dismissError()
                                viewModel.openDiagnostics()
                            }
                    )
                }
                state.savedToast != null -> {
                    Text(
                        text = state.savedToast.message,
                        color = CamColors.FpsGreen,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                        style = CamTnum
                    )
                }
                state.aeAfLocked -> {
                    Text(
                        text = "AE/AF LOCK • сброс",
                        color = CamColors.CameraGold,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClick = viewModel::unlockAeAf)
                    )
                }
                state.halConfig.showIspTelemetry -> {
                    val t = state.telemetry
                    val luxStr = t.aeLuxIndex?.let { " • Lux $it" } ?: ""
                    Text(
                        text = "${"%.1f".format(t.fps)} fps • ISO ${t.iso} • ${t.shutterLabel()} • ${t.kelvinLabel()}$luxStr",
                        color = CamColors.TextSecondary,
                        fontSize = 10.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                        style = CamTnum
                    )
                }
                else -> {
                    Spacer(Modifier.weight(1f))
                }
            }

            // Fit / Crop toggle strictly outside camera window
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(CamColors.PanelFill)
                    .border(1.dp, CamColors.PanelBorder, RoundedCornerShape(6.dp))
                    .clickable(onClick = viewModel::togglePreviewCropMode)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = state.previewCropMode.label,
                    color = CamColors.TextPrimary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    style = CamTnum
                )
            }

            // Optional Effects filter strip toggle strictly outside camera window
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (state.showFilterStrip) CamColors.PanelActive else CamColors.PanelFill)
                    .border(
                        1.dp,
                        if (state.showFilterStrip) CamColors.CameraGold else CamColors.PanelBorder,
                        RoundedCornerShape(6.dp)
                    )
                    .clickable(onClick = viewModel::toggleFilterStrip)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "Эффекты",
                    color = if (state.showFilterStrip) CamColors.CameraGold else CamColors.TextSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        // SLOT 4 — Bottom Panel (strictly BELOW camera window, padding 16.dp, vertical spacing 8.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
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
                onThumbnailClick = { viewModel.openPreview(state.latestMedia) },
                onShutterClick = viewModel::onShutterClick,
                onFlipClick = viewModel::switchCamera
            )

            ModeRow(
                activeMode = state.mode,
                onSelectMode = viewModel::setMode
            )
        }
    }

    // Modal sheets (strictly separate Dialogs so NO panel clutters the face permanently)
    if (state.showQualityMenu) {
        Dialog(
            onDismissRequest = viewModel::closeAllPanels,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99000000))
                    .clickable(onClick = viewModel::closeAllPanels),
                contentAlignment = Alignment.BottomCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 24.dp)
                        .clickable(enabled = false) {}
                ) {
                    QualityPanel(
                        visible = true,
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
                }
            }
        }
    }

    if (state.showAudioPanel) {
        Dialog(
            onDismissRequest = viewModel::closeAllPanels,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99000000))
                    .clickable(onClick = viewModel::closeAllPanels),
                contentAlignment = Alignment.BottomCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 24.dp)
                        .clickable(enabled = false) {}
                ) {
                    AudioMusicPanel(
                        visible = true,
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
                }
            }
        }
    }

    if (state.showDiagnostics) {
        HalDiagnosticsDialog(
            state = state.diagnostics,
            onDismiss = viewModel::closeDiagnostics
        )
    }

    val media = state.selectedPreviewMedia ?: state.latestMedia
    if (state.showPreviewDialog && media != null) {
        VideoPreviewDialog(
            item = media,
            onDismiss = viewModel::closePreview,
            onDelete = viewModel::deleteSelectedMedia
        )
    }
}

/**
 * Computes exact TextureView transformation Matrix to prevent face stretching or clipping.
 * - GL mode: GlCameraRenderer already outputs upright portrait with exact aspect ratio; keep identity.
 * - DIRECT mode: Buffer is strictly landscape (1920x1080 or 1280x720), Device 1 orient=270°, Device 0 orient=90°.
 */
private fun computeTextureMatrix(
    viewW: Float,
    viewH: Float,
    bufferW: Float,
    bufferH: Float,
    isFront: Boolean,
    mirrorFront: Boolean,
    isDirectMode: Boolean,
    isFitMode: Boolean
): Matrix {
    val matrix = Matrix()
    if (!isDirectMode || viewW <= 0f || viewH <= 0f || bufferW <= 0f || bufferH <= 0f) {
        return matrix
    }

    val cx = viewW / 2f
    val cy = viewH / 2f

    // Portrait effective dimensions after 90°/270° rotation
    val rotW = bufferH
    val rotH = bufferW

    val scaleX = viewW / rotW
    val scaleY = viewH / rotH
    val uniformScale = if (isFitMode) minOf(scaleX, scaleY) else maxOf(scaleX, scaleY)

    // 1. Undo TextureView's default stretch from landscape buffer into portrait view
    matrix.postScale(bufferW / viewW, bufferH / viewH, cx, cy)
    // 2. Rotate upright (front Device 1 = 270°, back Device 0 = 90°)
    val deg = if (isFront) 270f else 90f
    matrix.postRotate(deg, cx, cy)
    // 3. Apply uniform aspect-preserving Fit or Crop scale
    matrix.postScale(uniformScale, uniformScale, cx, cy)
    // 4. Mirror horizontally if front camera mirror is toggled
    if (isFront && mirrorFront) {
        matrix.postScale(-1f, 1f, cx, cy)
    }
    return matrix
}

@Composable
private fun TopSlotButton(
    text: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    textColor: Color = if (active) CamColors.CameraGold else CamColors.TextPrimary
) {
    SolidPanel(
        shape = CamShapes.Button,
        backgroundColor = if (active) CamColors.PanelActive else CamColors.PanelFill,
        borderColor = if (active) CamColors.CameraGold else CamColors.PanelBorder,
        modifier = modifier
            .height(40.dp)
            .clickable(onClick = onClick)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 4.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = text,
                    tint = textColor,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = text,
                color = textColor,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                style = CamTnum
            )
        }
    }
}

@Composable
private fun StripSquareBtn(
    icon: ImageVector,
    contentDesc: String,
    active: Boolean,
    onClick: () -> Unit
) {
    SolidPanel(
        shape = RoundedCornerShape(9.dp),
        backgroundColor = if (active) CamColors.PanelActive else CamColors.AmoledBlack,
        borderColor = if (active) CamColors.CameraGold else CamColors.PanelBorder,
        modifier = Modifier
            .size(34.dp)
            .clickable(onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDesc,
            tint = if (active) CamColors.CameraGold else CamColors.TextPrimary,
            modifier = Modifier.size(15.dp)
        )
    }
}
