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
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.AutoFixOff
import androidx.compose.material.icons.rounded.Brightness7
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.FlipCameraAndroid
import androidx.compose.material.icons.rounded.Grid3x3
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RemoveRedEye
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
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
import com.lipsync.cam60.model.PhotoComputeMode
import com.lipsync.cam60.model.PreviewCropMode
import com.lipsync.cam60.model.RenderPipeline
import com.lipsync.cam60.ui.components.AudioMusicPanel
import com.lipsync.cam60.ui.components.CountdownOverlay
import com.lipsync.cam60.ui.components.FocusReticleOverlay
import com.lipsync.cam60.ui.components.HalDiagnosticsDialog
import com.lipsync.cam60.ui.components.HorizontalLevelGauge
import com.lipsync.cam60.ui.components.ProPhotoBar
import com.lipsync.cam60.ui.components.QualityPanel
import com.lipsync.cam60.ui.components.RingLightOverlay
import com.lipsync.cam60.ui.components.RuleOfThirdsGrid
import com.lipsync.cam60.ui.components.SolidPanel
import com.lipsync.cam60.ui.components.VideoPreviewDialog
import com.lipsync.cam60.ui.theme.CamColors
import com.lipsync.cam60.ui.theme.CamMetrics
import com.lipsync.cam60.ui.theme.CamShapes
import com.lipsync.cam60.ui.theme.ExpressiveSprings
import com.lipsync.cam60.vm.CameraViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

private val CamTnum = TextStyle(fontFeatureSettings = "tnum")

/**
 * Minimalist Leica LUX / Halide / Final Cut Camera viewfinder.
 * Strict Column layout: ZERO panels overlap the face!
 * TextureView is strictly clipped inside Box.weight(1f).clipToBounds().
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
    val fpsInt = liveFps.roundToInt()
    val fpsDotColor = when {
        liveFps >= 55f -> CamColors.FpsGreen
        liveFps >= 10f -> CamColors.FpsAmber
        else -> CamColors.TextSecondary
    }
    val lightIcon = when {
        ringLightActive -> Icons.Rounded.Brightness7
        state.halConfig.flashLuminanceValue > 0 -> Icons.Rounded.FlashOn
        else -> Icons.Rounded.FlashOff
    }
    val lightActive = ringLightActive || state.halConfig.flashLuminanceValue > 0
    val audioIcon = when (state.audioMode) {
        AudioMode.INTERNAL -> Icons.Rounded.VolumeUp
        AudioMode.MIC -> Icons.Rounded.Mic
        AudioMode.MUTE -> Icons.Rounded.VolumeOff
    }
    val isPhotoLike = state.mode == CameraMode.PHOTO || state.mode == CameraMode.PRO_PHOTO
    val isBorderless = isPhotoLike || state.previewCropMode == PreviewCropMode.CROP
    val qualityChip = when {
        isPhotoLike && state.gpuConfig.photoComputeMode != PhotoComputeMode.SINGLE -> state.gpuConfig.photoComputeMode.shortLabel
        isPhotoLike && state.proPhoto.rawDngEnabled && state.proCaps.supportsRaw -> "DNG"
        isPhotoLike && state.halConfig.remosaic50MpEnabled -> if (state.proCaps.maxJpegWidth >= 6000) "50MP" else state.proCaps.maxJpegLabel
        isPhotoLike -> "JPG"
        state.mode == CameraMode.SLOWMO_120 -> "720·120"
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
        // 1. Minimal Icon Top Bar (48.dp, 16.dp side padding)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = CamMetrics.ScreenPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TopIconCircle(
                icon = Icons.Rounded.ArrowBack,
                contentDesc = "Назад",
                tint = CamColors.TextPrimary,
                onClick = viewModel::navigateHome
            )

            // Compact quality chip (1080·60)
            Box(
                modifier = Modifier
                    .height(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(CamColors.PanelFill)
                    .border(CamMetrics.Hairline, CamColors.PanelBorder, RoundedCornerShape(10.dp))
                    .clickable {
                        if (isPhotoLike) viewModel.toggle50MpRemosaic() else viewModel.toggleQualityMenu()
                    }
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = qualityChip,
                    color = CamColors.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    style = CamTnum
                )
            }

            // Live FPS: 6.dp dot + number only
            Row(
                modifier = Modifier
                    .height(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = viewModel::openDiagnostics)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(fpsDotColor)
                )
                Text(
                    text = if (fpsInt > 0) "$fpsInt" else "—",
                    color = CamColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    style = CamTnum
                )
            }

            // Light cycle (0 -> 10 -> 100 -> screen ring -> 0)
            TopIconCircle(
                icon = lightIcon,
                contentDesc = "Свет",
                tint = if (lightActive) CamColors.CameraGold else CamColors.TextPrimary,
                onClick = viewModel::cycleQuickCameraLight
            )

            // Audio indicator (opens audio/BT sheet)
            TopIconCircle(
                icon = audioIcon,
                contentDesc = "Звук",
                tint = if (state.audioMode == AudioMode.INTERNAL) CamColors.CameraGold else CamColors.TextPrimary,
                onClick = viewModel::toggleAudioPanel
            )

            // 4x2 Quick Settings Icon Grid
            TopIconCircle(
                icon = Icons.Rounded.MoreHoriz,
                contentDesc = "Меню",
                tint = if (state.showQuickSettings) CamColors.CameraGold else CamColors.TextPrimary,
                onClick = viewModel::toggleQuickSettings
            )
        }

        // 2. Camera Window (strictly separate Box.weight(1f).clipToBounds(), ZERO frames in Photo/Full mode!)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .then(
                    if (isBorderless) {
                        Modifier
                    } else {
                        Modifier
                            .padding(horizontal = CamMetrics.ScreenPadding)
                            .clip(CamShapes.Preview)
                    }
                )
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
                val isFit916 = !isPhotoLike && state.previewCropMode == PreviewCropMode.FIT_9_16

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
                                isFitMode = !isPhotoLike && state.previewCropMode == PreviewCropMode.FIT_9_16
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
                        Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.55f)))
                    }
                }
            }

            // Tiny red REC dot + timer at top-center while recording ONLY
            if (state.isRecording) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 12.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0x99000000))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(CamColors.RecordRed)
                    )
                    Text(
                        text = MediaAnalyzer.formatDuration(state.recordingElapsedMs),
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        style = CamTnum
                    )
                }
            }

            RingLightOverlay(
                visible = ringLightActive,
                brightness = state.ringLightBrightness,
                warmth = state.ringLightWarmth,
                cornerRadius = if (isBorderless) 0.dp else 20.dp
            )
        }

        // Pro Photo Controls (strictly BELOW viewfinder, zero overlap with subject!)
        if (state.mode == CameraMode.PRO_PHOTO) {
            ProPhotoBar(
                state = state,
                onSelectTab = viewModel::setActiveProTab,
                onSelectIso = viewModel::setProIso,
                onSelectShutter = viewModel::setProShutter,
                onSelectEvIndex = viewModel::setExposureIndex,
                onSelectWbPreset = viewModel::setProWbPreset,
                onSelectKelvin = viewModel::setProKelvin,
                onSelectFocusNorm = viewModel::setProFocusDistance,
                onToggle50Mp = viewModel::toggle50MpRemosaic,
                onToggleRawDng = viewModel::toggleProRawDng,
                onToggle3dnrOff = viewModel::toggleQuick3dnr,
                onCycleYuvNr = viewModel::cycleYuvNr,
                onCycleNightKit = viewModel::cycleCamkitNight,
                onToggleBlur = viewModel::toggleSingleBlur,
                onCycleBlurLevel = viewModel::cycleSingleBlurLevel,
                onToggleHumanLight = viewModel::toggleHumanLight,
                onToggleSkinOpt = viewModel::toggleSkinOpt,
                onToggleInSensorZoom = viewModel::toggleInSensorZoom,
                onCycleOis = viewModel::cycleOisMode,
                onToggleEyeAf = viewModel::toggleQuickEyeFocus,
                onResetProAuto = viewModel::resetProPhotoToAuto,
                onOpenSettings = viewModel::openHalSettings,
                onSelectPhotoComputeMode = viewModel::setPhotoComputeMode,
                onSetCasSharpness = viewModel::setCasSharpness,
                onSetBilateralDenoise = viewModel::setBilateralDenoise,
                onSetShadowLift = viewModel::setShadowLift,
                onCycleLutPreset = viewModel::cycleLutPreset,
                onToggleDebanding = viewModel::toggleDebanding
            )
        }

        // Optional ultra-thin 10.sp HUD Telemetry line (strictly BELOW camera Box, never on face)
        if (state.halConfig.showIspTelemetry && state.mode != CameraMode.PRO_PHOTO) {
            val t = state.telemetry
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CamMetrics.ScreenPadding),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "ISO ${t.iso}   ${t.shutterLabel()}   ${t.kelvinLabel()}   ${"%.1f".format(t.fps)}",
                    color = CamColors.TextSecondary,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    softWrap = false,
                    style = CamTnum
                )
            }
        }

        // 3. Compact Track Strip (ONLY in LipSync mode when player is active, 38.dp)
        if (state.mode == CameraMode.LIPSYNC && state.musicTrack.hasActivePlayer) {
            val track = state.musicTrack
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .padding(horizontal = CamMetrics.ScreenPadding)
                    .clip(RoundedCornerShape(12.dp))
                    .background(CamColors.PanelFill)
                    .border(CamMetrics.Hairline, CamColors.PanelBorder, RoundedCornerShape(12.dp))
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = if (track.isPlaying) CamColors.CameraGold else CamColors.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = track.title.ifBlank { track.appLabel },
                    color = CamColors.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                MiniTrackIcon(
                    icon = Icons.Rounded.SkipPrevious,
                    tint = CamColors.TextPrimary,
                    onClick = viewModel::seekMusicToStart
                )
                MiniTrackIcon(
                    icon = if (track.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    tint = if (track.isPlaying) CamColors.CameraGold else CamColors.TextPrimary,
                    onClick = viewModel::toggleMusicPlayPause
                )
                MiniTrackIcon(
                    icon = Icons.Rounded.Tune,
                    tint = CamColors.TextPrimary,
                    onClick = viewModel::toggleAudioPanel
                )
            }
        }

        // 4. Minimalist Bottom Control Cluster (16.dp horizontal padding)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CamMetrics.ScreenPadding)
                .padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // Zoom Row (32.dp): 4 borderless minimal values, active = #FFD60A
            val zoomPresets = remember(state.maxZoomRatio) {
                listOf(1.0f, 1.2f, 1.5f, 2.0f).filter { it <= state.maxZoomRatio + 0.05f }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                zoomPresets.forEach { preset ->
                    val selected = abs(state.zoomRatio - preset) < 0.14f
                    val label = when (preset) {
                        1.0f -> "1×"
                        2.0f -> "2×"
                        else -> "${"%.1f".format(preset)}"
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(32.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { viewModel.setZoom(preset) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (selected) CamColors.CameraGold else CamColors.TextSecondary,
                            fontSize = 12.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            softWrap = false,
                            style = CamTnum
                        )
                    }
                }
            }

            // Shutter Row (84.dp): 46.dp thumb | 74.dp shutter | 46.dp flip
            MinimalShutterRow(
                state = state,
                thumbnail = latestThumb,
                onThumbnailClick = { viewModel.openPreview(state.latestMedia) },
                onShutterClick = viewModel::onShutterClick,
                onFlipClick = viewModel::switchCamera
            )

            // Mode Row (48.dp): 4 equal icon + 1 micro-word items, active = #FFD60A + 4.dp dot
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MinimalModeTab(
                    icon = Icons.Rounded.Videocam,
                    label = "Видео",
                    selected = state.mode == CameraMode.VIDEO,
                    onClick = { viewModel.setMode(CameraMode.VIDEO) },
                    modifier = Modifier.weight(1f)
                )
                MinimalModeTab(
                    icon = Icons.Rounded.MusicNote,
                    label = "Липсинг",
                    selected = state.mode == CameraMode.LIPSYNC,
                    onClick = { viewModel.setMode(CameraMode.LIPSYNC) },
                    modifier = Modifier.weight(1f)
                )
                MinimalModeTab(
                    icon = Icons.Rounded.SlowMotionVideo,
                    label = "120",
                    selected = state.mode == CameraMode.SLOWMO_120,
                    onClick = { viewModel.setMode(CameraMode.SLOWMO_120) },
                    modifier = Modifier.weight(1f)
                )
                MinimalModeTab(
                    icon = Icons.Rounded.PhotoCamera,
                    label = "Фото",
                    selected = state.mode == CameraMode.PHOTO,
                    onClick = { viewModel.setMode(CameraMode.PHOTO) },
                    modifier = Modifier.weight(1f)
                )
                MinimalModeTab(
                    icon = Icons.Rounded.Tune,
                    label = "Про",
                    selected = state.mode == CameraMode.PRO_PHOTO,
                    onClick = { viewModel.setMode(CameraMode.PRO_PHOTO) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    // 4×2 Icon Quick-Menu Sheet
    if (state.showQuickSettings) {
        val cfg = state.halConfig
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
                        .navigationBarsPadding()
                        .padding(horizontal = CamMetrics.ScreenPadding, vertical = 16.dp)
                        .clip(CamShapes.Hero)
                        .background(CamColors.PanelElevated)
                        .border(CamMetrics.Hairline, CamColors.PanelBorder, CamShapes.Hero)
                        .clickable(enabled = false) {}
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QuickIconCell(Icons.Rounded.AutoFixOff, "3DNR", cfg.nr3dOff, viewModel::toggleQuick3dnr, Modifier.weight(1f))
                        QuickIconCell(Icons.Rounded.RemoveRedEye, "Глаза", cfg.eyeDetection, viewModel::toggleQuickEyeFocus, Modifier.weight(1f))
                        QuickIconCell(Icons.Rounded.Flip, "Зеркало", state.mirrorFront, viewModel::toggleMirrorFront, Modifier.weight(1f))
                        QuickIconCell(Icons.Rounded.Timer, if (state.timerOption.seconds > 0) "${state.timerOption.seconds}с" else "Таймер", state.timerOption.seconds > 0, viewModel::cycleTimerOption, Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QuickIconCell(Icons.Rounded.Grid3x3, "Сетка", state.showGrid, viewModel::toggleGrid, Modifier.weight(1f))
                        QuickIconCell(Icons.Rounded.AspectRatio, if (state.previewCropMode == PreviewCropMode.FIT_9_16) "Fit" else "Full", state.previewCropMode == PreviewCropMode.CROP, viewModel::togglePreviewCropMode, Modifier.weight(1f))
                        QuickIconCell(Icons.Rounded.StopCircle, if (state.autoStopOption.seconds > 0) "${state.autoStopOption.seconds}с" else "Стоп", state.autoStopOption.seconds > 0, viewModel::cycleAutoStopOption, Modifier.weight(1f))
                        QuickIconCell(Icons.Rounded.DataObject, "HUD", cfg.showIspTelemetry, viewModel::toggleIspTelemetry, Modifier.weight(1f))
                    }
                }
            }
        }
    }

    // Quality Sheet (1080/720, 60/30, GL/Direct)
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
                        .navigationBarsPadding()
                        .padding(bottom = 16.dp)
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

    // Audio / YouTube Music / BT Sync Sheet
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
                        .navigationBarsPadding()
                        .padding(bottom = 16.dp)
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

@Composable
private fun MinimalShutterRow(
    state: CameraUiState,
    thumbnail: Bitmap?,
    onThumbnailClick: () -> Unit,
    onShutterClick: () -> Unit,
    onFlipClick: () -> Unit
) {
    val flipRotation by animateFloatAsState(
        targetValue = if (state.isFrontCamera) 0f else 180f,
        animationSpec = ExpressiveSprings.bouncy(),
        label = "flip3d"
    )
    val autoStopMs = state.autoStopOption.seconds * 1000L
    val progress = if (state.isRecording && autoStopMs > 0L) {
        (state.recordingElapsedMs.toFloat() / autoStopMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(84.dp)
    ) {
        // Left: 46.dp rounded thumbnail or PhotoLibrary icon
        SolidPanel(
            shape = RoundedCornerShape(12.dp),
            backgroundColor = CamColors.PanelFill,
            borderColor = CamColors.PanelBorder,
            modifier = Modifier
                .size(46.dp)
                .align(Alignment.CenterStart)
                .clickable(onClick = onThumbnailClick)
        ) {
            if (thumbnail != null) {
                Image(
                    bitmap = thumbnail.asImageBitmap(),
                    contentDescription = "Галерея",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.PhotoLibrary,
                    contentDescription = "Галерея",
                    tint = CamColors.TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // Center: 74.dp shutter (2.5.dp white ring + 5.dp gap + #FF3B30 circle morphing to 24.dp square)
        val isPhoto = state.mode == CameraMode.PHOTO || state.mode == CameraMode.PRO_PHOTO
        val innerSize by animateDpAsState(
            targetValue = if (state.isRecording) 24.dp else 59.dp,
            animationSpec = ExpressiveSprings.bouncy(),
            label = "shutterSize"
        )
        val innerCorner by animateDpAsState(
            targetValue = if (state.isRecording) 6.dp else 30.dp,
            animationSpec = ExpressiveSprings.bouncy(),
            label = "shutterCorner"
        )
        val innerColor = if (isPhoto) CamColors.TextPrimary else CamColors.RecordRed

        Box(
            modifier = Modifier
                .size(74.dp)
                .align(Alignment.Center)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onShutterClick
                ),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeW = 2.5.dp.toPx()
                drawArc(
                    color = CamColors.TextPrimary,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = strokeW)
                )
                if (progress > 0f) {
                    drawArc(
                        color = CamColors.CameraGold,
                        startAngle = -90f,
                        sweepAngle = 360f * progress,
                        useCenter = false,
                        style = Stroke(width = strokeW + 1.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(innerSize)
                    .clip(RoundedCornerShape(innerCorner))
                    .background(innerColor)
            )
        }

        // Right: 46.dp circular FlipCameraAndroid
        SolidPanel(
            shape = CircleShape,
            backgroundColor = CamColors.PanelFill,
            borderColor = CamColors.PanelBorder,
            modifier = Modifier
                .size(46.dp)
                .align(Alignment.CenterEnd)
                .clickable(onClick = onFlipClick)
        ) {
            Icon(
                imageVector = Icons.Rounded.FlipCameraAndroid,
                contentDescription = "Камера",
                tint = CamColors.TextPrimary,
                modifier = Modifier
                    .size(21.dp)
                    .graphicsLayer {
                        rotationY = flipRotation
                        cameraDistance = 12f * density
                    }
            )
        }
    }
}

@Composable
private fun MinimalModeTab(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tint = if (selected) CamColors.CameraGold else CamColors.TextSecondary
    Column(
        modifier = modifier
            .height(48.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = label,
            color = tint,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            style = CamTnum
        )
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .size(4.dp)
                .clip(CircleShape)
                .background(if (selected) CamColors.CameraGold else Color.Transparent)
        )
    }
}

@Composable
private fun TopIconCircle(
    icon: ImageVector,
    contentDesc: String,
    tint: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDesc,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun MiniTrackIcon(
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun QuickIconCell(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tint = if (active) CamColors.CameraGold else CamColors.TextPrimary
    SolidPanel(
        shape = CamShapes.Button,
        backgroundColor = if (active) CamColors.PanelActive else CamColors.PanelFill,
        borderColor = CamColors.PanelBorder,
        modifier = modifier
            .height(62.dp)
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 3.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                color = tint,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                style = CamTnum
            )
        }
    }
}

/**
 * Exact TextureView transformation Matrix preventing face stretching or clipping.
 * GL mode outputs upright portrait; DIRECT mode transforms landscape 1920x1080 / 1280x720.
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
    val rotW = bufferH
    val rotH = bufferW
    val scaleX = viewW / rotW
    val scaleY = viewH / rotH
    val uniformScale = if (isFitMode) minOf(scaleX, scaleY) else maxOf(scaleX, scaleY)

    matrix.postScale(bufferW / viewW, bufferH / viewH, cx, cy)
    matrix.postRotate(if (isFront) 270f else 90f, cx, cy)
    matrix.postScale(uniformScale, uniformScale, cx, cy)
    if (isFront && mirrorFront) {
        matrix.postScale(-1f, 1f, cx, cy)
    }
    return matrix
}
