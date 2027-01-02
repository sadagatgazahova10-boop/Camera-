package com.lipsync.cam60.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixOff
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Brightness7
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FaceRetouchingNatural
import androidx.compose.material.icons.rounded.FilterVintage
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.Grid3x3
import androidx.compose.material.icons.rounded.HdrAuto
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RemoveRedEye
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lipsync.cam60.camera.Cla6VendorKeys
import com.lipsync.cam60.model.AudioMode
import com.lipsync.cam60.model.AutoStopOption
import com.lipsync.cam60.model.CameraUiState
import com.lipsync.cam60.model.FlashMode
import com.lipsync.cam60.model.GpuLutPreset
import com.lipsync.cam60.model.PhotoComputeMode
import com.lipsync.cam60.model.PreviewCropMode
import com.lipsync.cam60.model.RenderPipeline
import com.lipsync.cam60.model.TimerOption
import com.lipsync.cam60.ui.components.HalDiagnosticsDialog
import com.lipsync.cam60.ui.components.SolidPanel
import com.lipsync.cam60.ui.theme.CamColors
import com.lipsync.cam60.ui.theme.CamMetrics
import com.lipsync.cam60.ui.theme.CamShapes
import com.lipsync.cam60.vm.CameraViewModel
import kotlin.math.roundToInt

private val SettingsTnum = TextStyle(fontFeatureSettings = "tnum")

/**
 * Clean iOS-style grouped settings list (Icon · Short Name · Switch/Segmented).
 * Sections: Липсинг, Свет, Звук, HAL (CLA6).
 */
@Composable
fun HalSettingsScreen(
    state: CameraUiState,
    viewModel: CameraViewModel
) {
    val context = LocalContext.current
    val cfg = state.halConfig
    val diag = state.diagnostics
    val track = state.musicTrack
    val reqKeys = diag.availableRequestKeyNames
    val sesKeys = diag.availableSessionKeyNames
    val isBackCam = !state.isFrontCamera && diag.activeCameraId == "0"
    val ringActive = state.flashMode == FlashMode.RING || state.flashMode == FlashMode.LED_AND_RING

    var showMoreHal by remember { mutableStateOf(false) }
    var diagExpanded by remember { mutableStateOf(false) }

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

    val openNotifSettings: () -> Unit = {
        runCatching {
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    val openAppInfo: () -> Unit = {
        runCatching {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = android.net.Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CamColors.AmoledBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = CamMetrics.ScreenPadding)
    ) {
        // Minimal Header (52.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SolidPanel(
                shape = CircleShape,
                backgroundColor = CamColors.PanelFill,
                borderColor = CamColors.PanelBorder,
                modifier = Modifier
                    .size(40.dp)
                    .clickable(onClick = viewModel::navigateBackFromHalSettings)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ArrowBack,
                    contentDescription = "Назад",
                    tint = CamColors.TextPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Настройки",
                    color = CamColors.TextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = "Device ${diag.activeCameraId} · ${"%.1f".format(state.fpsMetrics.liveFps)} fps",
                    color = CamColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    softWrap = false,
                    style = SettingsTnum
                )
            }

            SolidPanel(
                shape = CircleShape,
                backgroundColor = CamColors.PanelFill,
                borderColor = CamColors.PanelBorder,
                modifier = Modifier
                    .size(40.dp)
                    .clickable(onClick = viewModel::openDiagnostics)
            ) {
                Icon(
                    imageVector = Icons.Rounded.BugReport,
                    contentDescription = "Лог HAL",
                    tint = CamColors.TextPrimary,
                    modifier = Modifier.size(19.dp)
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(top = 6.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Optional FPS drop warning
            if (state.fpsDropWarning != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CamShapes.Card)
                        .background(Color(0xFF211A10))
                        .border(CamMetrics.Hairline, CamColors.FpsAmber.copy(alpha = 0.5f), CamShapes.Card)
                        .clickable(onClick = viewModel::dismissFpsDropWarning)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = CamColors.FpsAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = state.fpsDropWarning,
                        color = CamColors.FpsAmber,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // 1. ЛИПСИНГ
            SettingsSection(title = "Липсинг") {
                SettingsSwitchRow(
                    icon = Icons.Rounded.AutoFixOff,
                    title = "3DNR выкл",
                    checked = cfg.nr3dOff,
                    onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(nr3dOff = v) } }
                )
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.RemoveRedEye,
                    title = "Фокус по глазам",
                    checked = cfg.eyeDetection,
                    onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(eyeDetection = v) } }
                )
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.Flip,
                    title = "Зеркало",
                    checked = state.mirrorFront,
                    onCheckedChange = { viewModel.toggleMirrorFront() }
                )
                SettingsDivider()
                SettingsSegmentedRow(
                    icon = Icons.Rounded.Timer,
                    title = "Таймер",
                    options = listOf(
                        TimerOption.OFF to "0",
                        TimerOption.S3 to "3с",
                        TimerOption.S5 to "5с",
                        TimerOption.S10 to "10с"
                    ),
                    selected = state.timerOption,
                    onSelect = viewModel::setTimerOption
                )
                SettingsDivider()
                SettingsSegmentedRow(
                    icon = Icons.Rounded.StopCircle,
                    title = "Авто-стоп",
                    options = listOf(
                        AutoStopOption.UNLIMITED to "Выкл",
                        AutoStopOption.S15 to "15с",
                        AutoStopOption.S30 to "30с",
                        AutoStopOption.S60 to "60с"
                    ),
                    selected = state.autoStopOption,
                    onSelect = viewModel::setAutoStopOption
                )
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.Grid3x3,
                    title = "Сетка",
                    checked = state.showGrid,
                    onCheckedChange = { viewModel.toggleGrid() }
                )
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.DataObject,
                    title = "HUD",
                    checked = cfg.showIspTelemetry,
                    onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(showIspTelemetry = v) } }
                )
                SettingsDivider()
                SettingsSegmentedRow(
                    icon = Icons.Rounded.AspectRatio,
                    title = "Кадр",
                    options = listOf(
                        PreviewCropMode.FIT_9_16 to "Fit",
                        PreviewCropMode.CROP to "Full"
                    ),
                    selected = state.previewCropMode,
                    onSelect = { target ->
                        if (target != state.previewCropMode) viewModel.togglePreviewCropMode()
                    }
                )
            }

            // 2. СВЕТ
            SettingsSection(title = "Свет") {
                SettingsSegmentedRow(
                    icon = Icons.Rounded.FlashOn,
                    title = "Свет фронталки",
                    options = listOf(0 to "0", 10 to "10", 100 to "100"),
                    selected = when {
                        cfg.flashLuminanceValue >= 100 -> 100
                        cfg.flashLuminanceValue >= 10 -> 10
                        else -> 0
                    },
                    onSelect = { v ->
                        viewModel.updateHalConfig { it.copy(flashLuminanceValue = v, torchDutyPercent = v) }
                    }
                )
                SettingsDivider()
                SettingsSegmentedRow(
                    icon = Icons.Rounded.WbSunny,
                    title = "Тон вспышки",
                    options = listOf(0 to "Авто", 1 to "Тёпл", 2 to "Хол"),
                    selected = cfg.frontDualFlashColorTemp,
                    onSelect = { v -> viewModel.updateHalConfig { it.copy(frontDualFlashColorTemp = v) } }
                )
                SettingsDivider()
                SettingsSliderRow(
                    icon = Icons.Rounded.Brightness6,
                    title = "Яркость диода",
                    valueText = "${cfg.torchDutyPercent}%",
                    value = cfg.torchDutyPercent.toFloat(),
                    range = 0f..100f,
                    onValueChange = { v -> viewModel.updateHalConfig { it.copy(torchDutyPercent = v.toInt()) } }
                )
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.Brightness7,
                    title = "Рамка экрана",
                    checked = ringActive,
                    onCheckedChange = { on ->
                        viewModel.setFlashMode(if (on) FlashMode.RING else FlashMode.OFF)
                    }
                )
                if (ringActive) {
                    SettingsDivider()
                    SettingsSliderRow(
                        icon = Icons.Rounded.LightMode,
                        title = "Яркость рамки",
                        valueText = "${(state.ringLightBrightness * 100).roundToInt()}%",
                        value = state.ringLightBrightness,
                        range = 0.2f..1f,
                        onValueChange = viewModel::setRingLightBrightness
                    )
                }
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.LightMode,
                    title = "Ring HAL",
                    checked = cfg.ringFlashlightVendor,
                    available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_RING_FLASHLIGHT),
                    onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(ringFlashlightVendor = v) } }
                )
            }

            // 3. ЗВУК
            SettingsSection(title = "Звук") {
                SettingsSegmentedRow(
                    icon = Icons.Rounded.VolumeUp,
                    title = "Источник",
                    options = listOf(
                        AudioMode.INTERNAL to "Внутр",
                        AudioMode.MIC to "Микро",
                        AudioMode.MUTE to "Выкл"
                    ),
                    selected = state.audioMode,
                    onSelect = { mode -> viewModel.selectAudioMode(mode, requestInternalAudio) }
                )
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.PlayArrow,
                    title = "Авто-старт трека",
                    checked = track.autoStartTrack,
                    onCheckedChange = { viewModel.toggleAutoStartTrack() }
                )
                SettingsDivider()
                SettingsSliderRow(
                    icon = Icons.Rounded.Sync,
                    title = "Синхра BT",
                    valueText = "${if (state.syncOffsetMs > 0) "+" else ""}${state.syncOffsetMs} мс",
                    value = state.syncOffsetMs.toFloat(),
                    range = -350f..350f,
                    onValueChange = { v -> viewModel.setSyncOffsetMs((v / 5f).roundToInt() * 5) }
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 48.dp, end = 14.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(0, -120, -180, -220).forEach { preset ->
                        val active = state.syncOffsetMs == preset
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) CamColors.PanelActive else CamColors.AmoledBlack)
                                .border(CamMetrics.Hairline, CamColors.PanelBorder, RoundedCornerShape(8.dp))
                                .clickable { viewModel.setSyncOffsetMs(preset) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "$preset",
                                color = if (active) CamColors.CameraGold else CamColors.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                softWrap = false,
                                style = SettingsTnum
                            )
                        }
                    }
                }
                SettingsDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = openNotifSettings)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsActive,
                        contentDescription = null,
                        tint = if (track.hasNotificationAccess) CamColors.FpsGreen else CamColors.CameraGold,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Доступ к плееру",
                            color = CamColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false
                        )
                        Text(
                            text = if (track.hasNotificationAccess) {
                                if (track.hasActivePlayer) track.appLabel else "Готово"
                            } else {
                                "Ограниченные настройки → Разрешить"
                            },
                            color = CamColors.TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = if (track.hasNotificationAccess) Icons.Rounded.CheckCircle else Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = if (track.hasNotificationAccess) CamColors.FpsGreen else CamColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                if (!track.hasNotificationAccess) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = openAppInfo)
                            .padding(start = 46.dp, end = 14.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Открыть инфо приложения",
                            color = CamColors.CameraGold,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = CamColors.CameraGold,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // 3.5 GPU / VULKAN
            val gpu = state.gpuConfig
            val vk = state.vulkanInfo
            SettingsSection(title = "GPU / Vulkan") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Layers,
                        contentDescription = null,
                        tint = if (vk.available) CamColors.FpsGreen else CamColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (vk.available) "Vulkan ${vk.apiVersion} · ${vk.deviceName}" else "OpenGL ES 3.2 (fallback)",
                            color = CamColors.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                append("FP16: ${if (vk.supportsFp16) "да" else "нет"}")
                                append(" · AHB: ${if (vk.supportsAhbZeroCopy) "да" else "нет"}")
                                append(" · YCbCr: ${if (vk.supportsYcbcr) "да" else "нет"}")
                            },
                            color = CamColors.TextSecondary,
                            fontSize = 10.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = SettingsTnum
                        )
                    }
                }
                SettingsDivider()
                SettingsSegmentedRow(
                    icon = Icons.Rounded.Layers,
                    title = "Конвейер",
                    options = listOf(
                        RenderPipeline.GL to "GL",
                        RenderPipeline.VULKAN to "Vulkan",
                        RenderPipeline.DIRECT to "Direct"
                    ),
                    selected = state.pipeline,
                    onSelect = viewModel::setPipeline
                )
                SettingsDivider()
                SettingsSegmentedRow(
                    icon = Icons.Rounded.HdrAuto,
                    title = "Стек фото",
                    options = listOf(
                        PhotoComputeMode.SINGLE to "1к",
                        PhotoComputeMode.DENOISE_BURST to "NR4",
                        PhotoComputeMode.HDR_BURST to "HDR",
                        PhotoComputeMode.SUPER_RES_2X to "2×SR"
                    ),
                    selected = gpu.photoComputeMode,
                    onSelect = viewModel::setPhotoComputeMode
                )
                SettingsDivider()
                SettingsSliderRow(
                    icon = Icons.Rounded.Contrast,
                    title = "Резкость CAS",
                    valueText = "${(gpu.casSharpness * 100).roundToInt()}%",
                    value = gpu.casSharpness,
                    range = 0f..1f,
                    onValueChange = viewModel::setCasSharpness
                )
                SettingsDivider()
                SettingsSliderRow(
                    icon = Icons.Rounded.AutoAwesome,
                    title = "Temporal NR (видео)",
                    valueText = "${(gpu.temporalDenoise * 100).roundToInt()}%",
                    value = gpu.temporalDenoise,
                    range = 0f..1f,
                    onValueChange = viewModel::setTemporalDenoise
                )
                SettingsDivider()
                SettingsSliderRow(
                    icon = Icons.Rounded.WbSunny,
                    title = "Тени / HDR roll",
                    valueText = "${(gpu.shadowLift * 100).roundToInt()}%",
                    value = gpu.shadowLift,
                    range = 0f..1f,
                    onValueChange = viewModel::setShadowLift
                )
                SettingsDivider()
                SettingsSliderRow(
                    icon = Icons.Rounded.AutoFixOff,
                    title = "Bilateral NR (фото)",
                    valueText = "${(gpu.bilateralDenoise * 100).roundToInt()}%",
                    value = gpu.bilateralDenoise,
                    range = 0f..1f,
                    onValueChange = viewModel::setBilateralDenoise
                )
                SettingsDivider()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FilterVintage,
                            contentDescription = null,
                            tint = CamColors.TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "3D LUT",
                            color = CamColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    GpuLutPreset.entries.chunked(3).forEach { rowItems ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 32.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            rowItems.forEach { preset ->
                                val active = gpu.lutPreset == preset
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(30.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (active) CamColors.PanelActive else CamColors.AmoledBlack)
                                        .border(
                                            CamMetrics.Hairline,
                                            if (active) CamColors.CameraGold else CamColors.PanelBorder,
                                            RoundedCornerShape(8.dp)
                                        )
                                        .clickable { viewModel.setLutPreset(preset) }
                                        .padding(horizontal = 4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = preset.label,
                                        color = if (active) CamColors.CameraGold else CamColors.TextSecondary,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                        style = SettingsTnum
                                    )
                                }
                            }
                        }
                    }
                }
                if (gpu.lutPreset != GpuLutPreset.NONE) {
                    SettingsDivider()
                    SettingsSliderRow(
                        icon = Icons.Rounded.Tune,
                        title = "Сила LUT",
                        valueText = "${(gpu.lutIntensity * 100).roundToInt()}%",
                        value = gpu.lutIntensity,
                        range = 0f..1f,
                        onValueChange = viewModel::setLutIntensity
                    )
                }
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.Grain,
                    title = "De-banding (дизеринг)",
                    checked = gpu.debanding,
                    onCheckedChange = { viewModel.toggleDebanding() }
                )
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.ScreenRotation,
                    title = "Gyro-EIS (60 fps)",
                    checked = gpu.gyroEis,
                    onCheckedChange = { viewModel.toggleGyroEis() }
                )
            }

            // 4. HAL (CLA6)
            SettingsSection(title = "HAL (CLA6)") {
                // Primary profiles
                SettingsSwitchRow(
                    icon = Icons.Rounded.FaceRetouchingNatural,
                    title = "Бьюти",
                    checked = cfg.faceBeautyMode > 0,
                    available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_FACE_BEAUTY_MODE),
                    onCheckedChange = { on ->
                        viewModel.updateHalConfig {
                            it.copy(faceBeautyMode = if (on) 1 else 0, faceBeautyLevel = if (on && it.faceBeautyLevel == 0) 2 else it.faceBeautyLevel)
                        }
                    }
                )
                if (cfg.faceBeautyMode > 0) {
                    SettingsDivider()
                    SettingsSliderRow(
                        icon = Icons.Rounded.Tune,
                        title = "Уровень бьюти",
                        valueText = "${cfg.faceBeautyLevel}",
                        value = cfg.faceBeautyLevel.toFloat(),
                        range = 0f..6f,
                        onValueChange = { v -> viewModel.updateHalConfig { it.copy(faceBeautyLevel = v.toInt()) } }
                    )
                }
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.BlurOn,
                    title = "Боке",
                    checked = cfg.singleBlurMode,
                    available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_SINGLE_BLUR_MODE),
                    onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(singleBlurMode = v) } }
                )
                if (cfg.singleBlurMode) {
                    SettingsDivider()
                    SettingsSliderRow(
                        icon = Icons.Rounded.Tune,
                        title = "Сила боке",
                        valueText = "${cfg.singleBlurLevel}",
                        value = cfg.singleBlurLevel.toFloat(),
                        range = 1f..10f,
                        onValueChange = { v -> viewModel.updateHalConfig { it.copy(singleBlurLevel = v.toInt()) } }
                    )
                }
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.Bedtime,
                    title = "Ночь",
                    checked = cfg.superNightVideoMode,
                    available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_SUPER_NIGHT_VIDEO),
                    onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(superNightVideoMode = v) } }
                )
                SettingsDivider()
                SettingsSegmentedRow(
                    icon = Icons.Rounded.Videocam,
                    title = if (isBackCam) "OIS" else "OIS (тыл)",
                    options = listOf(0 to "0", 1 to "1", 2 to "2"),
                    selected = cfg.tranOisMode,
                    onSelect = { v -> viewModel.updateHalConfig { it.copy(tranOisMode = v) } }
                )
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.PhotoCamera,
                    title = "50 Мп",
                    checked = cfg.remosaic50MpEnabled,
                    available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_REMOSAIC_ENABLE),
                    onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(remosaic50MpEnabled = v) } }
                )

                // Expandable extra vendor flags
                SettingsDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showMoreHal = !showMoreHal }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = CamColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Ещё ключи",
                        color = CamColors.TextSecondary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = if (showMoreHal) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = CamColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                if (showMoreHal) {
                    SettingsDivider()
                    SettingsSwitchRow(
                        icon = Icons.Rounded.CenterFocusStrong,
                        title = "AE/AF лицо",
                        checked = cfg.forceFace3A,
                        available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_FORCE_FACE_3A),
                        onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(forceFace3A = v) } }
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        icon = Icons.Rounded.AccessibilityNew,
                        title = "Силуэт",
                        checked = cfg.humanDetection,
                        available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_HUMAN_DETECTION),
                        onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(humanDetection = v) } }
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        icon = Icons.Rounded.FaceRetouchingNatural,
                        title = "Кожа",
                        checked = cfg.skinOptimizationMode,
                        available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_SKIN_OPT_MODE),
                        onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(skinOptimizationMode = v) } }
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        icon = Icons.Rounded.FaceRetouchingNatural,
                        title = "MakeUp",
                        checked = cfg.befMakeUpVideoMode,
                        available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_BEF_MAKEUP_VIDEO),
                        onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(befMakeUpVideoMode = v) } }
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        icon = Icons.Rounded.WbSunny,
                        title = "Студия",
                        checked = cfg.humanLightMode,
                        available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_HUMAN_LIGHT_MODE),
                        onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(humanLightMode = v) } }
                    )
                    SettingsDivider()
                    SettingsSegmentedRow(
                        icon = Icons.Rounded.Bedtime,
                        title = "Night Kit",
                        options = listOf(0 to "0", 1 to "1", 2 to "2"),
                        selected = cfg.camkitNightMode,
                        onSelect = { v -> viewModel.updateHalConfig { it.copy(camkitNightMode = v) } }
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        icon = Icons.Rounded.Speed,
                        title = "AntiVideo",
                        checked = cfg.antiVideoMode,
                        available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_ANTI_VIDEO_MODE) || sesKeys.contains(Cla6VendorKeys.KEY_ANTI_VIDEO_MODE),
                        onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(antiVideoMode = v) } }
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        icon = Icons.Rounded.ZoomIn,
                        title = "ZoomEIS",
                        checked = cfg.zoomEisMode,
                        available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_ZOOM_EIS_MODE) || sesKeys.contains(Cla6VendorKeys.KEY_ZOOM_EIS_MODE),
                        onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(zoomEisMode = v) } }
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        icon = Icons.Rounded.ZoomIn,
                        title = "InSensor",
                        checked = cfg.inSensorZoomMode,
                        available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_IN_SENSOR_ZOOM_MODE),
                        onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(inSensorZoomMode = v) } }
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        icon = Icons.Rounded.Flip,
                        title = "VideoFlip",
                        checked = cfg.hwVideoFlip,
                        available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_VIDEO_FLIP),
                        onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(hwVideoFlip = v) } }
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        icon = Icons.Rounded.Flip,
                        title = "YuvFlip",
                        checked = cfg.hwYuvFlip,
                        available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_YUV_FLIP),
                        onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(hwYuvFlip = v) } }
                    )
                    SettingsDivider()
                    SettingsSegmentedRow(
                        icon = Icons.Rounded.Memory,
                        title = "YuvNR",
                        options = listOf(0 to "0", 1 to "1", 2 to "2"),
                        selected = cfg.singleYuvNrMode,
                        onSelect = { v -> viewModel.updateHalConfig { it.copy(singleYuvNrMode = v) } }
                    )
                }

                // Reset to 60 fps button inside clean matte card
                SettingsDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = viewModel::resetHalToClean60)
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        tint = CamColors.CameraGold,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Сброс к 60 fps",
                        color = CamColors.CameraGold,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "hfps=1",
                        color = CamColors.TextSecondary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        style = SettingsTnum
                    )
                }

                // Expandable Diagnostics Log (hex keys & accepted/rejected)
                SettingsDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { diagExpanded = !diagExpanded }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BugReport,
                        contentDescription = null,
                        tint = CamColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Лог диагностики",
                        color = CamColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = if (diagExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = CamColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                if (diagExpanded) {
                    val tel = state.telemetry
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF101013))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DiagHexRow("0x80080002 hfpsMode", diag.hfpsStatus.shortLabel, diag.hfpsStatus.shortLabel == "OK")
                        DiagHexRow("0x900000a5 autoFPSMode", diag.autoFpsStatus.shortLabel, diag.autoFpsStatus.shortLabel == "OK")
                        DiagHexRow("ISP", "ISO ${tel.iso} · ${tel.shutterLabel()} · ${tel.kelvinLabel()}", true)
                        diag.activeVendorKeysStatus.forEach { (k, v) ->
                            DiagHexRow(k, v, v.startsWith("OK"))
                        }
                        Spacer(Modifier.height(2.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(CamColors.PanelFill)
                                .border(CamMetrics.Hairline, CamColors.PanelBorder, RoundedCornerShape(10.dp))
                                .clickable(onClick = viewModel::openDiagnostics)
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = "Полный отчёт HAL",
                                color = CamColors.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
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
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title.uppercase(),
            color = CamColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.6.sp,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(start = 6.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CamShapes.Card)
                .background(CamColors.PanelFill)
                .border(CamMetrics.Hairline, CamColors.PanelBorder, CamShapes.Card),
            content = content
        )
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 46.dp),
        thickness = CamMetrics.Hairline,
        color = CamColors.PanelBorder
    )
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    checked: Boolean,
    available: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (checked) CamColors.CameraGold else CamColors.TextSecondary,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = title,
            color = if (available) CamColors.TextPrimary else CamColors.TextSecondary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (!available) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = "N/A",
                tint = CamColors.TextSecondary,
                modifier = Modifier.size(16.dp)
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.scale(0.84f),
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black,
                checkedTrackColor = CamColors.CameraGold,
                uncheckedThumbColor = CamColors.TextSecondary,
                uncheckedTrackColor = CamColors.AmoledBlack,
                uncheckedBorderColor = CamColors.PanelBorder
            )
        )
    }
}

@Composable
private fun <T> SettingsSegmentedRow(
    icon: ImageVector,
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit
) {
    if (options.size <= 2) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = CamColors.TextSecondary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = title,
                color = CamColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(CamColors.AmoledBlack)
                    .border(CamMetrics.Hairline, CamColors.PanelBorder, RoundedCornerShape(10.dp))
                    .padding(2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                options.forEach { (value, label) ->
                    val active = value == selected
                    Box(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) CamColors.PanelActive else Color.Transparent)
                            .clickable { onSelect(value) }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (active) CamColors.CameraGold else CamColors.TextSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            style = SettingsTnum
                        )
                    }
                }
            }
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = CamColors.TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = title,
                    color = CamColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 32.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(CamColors.AmoledBlack)
                    .border(CamMetrics.Hairline, CamColors.PanelBorder, RoundedCornerShape(10.dp))
                    .padding(2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                options.forEach { (value, label) ->
                    val active = value == selected
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) CamColors.PanelActive else Color.Transparent)
                            .clickable { onSelect(value) }
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (active) CamColors.CameraGold else CamColors.TextSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            style = SettingsTnum
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSliderRow(
    icon: ImageVector,
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = CamColors.TextSecondary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = title,
                color = CamColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = valueText,
                color = CamColors.CameraGold,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                style = SettingsTnum
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier
                .padding(start = 32.dp)
                .height(26.dp),
            colors = SliderDefaults.colors(
                thumbColor = CamColors.CameraGold,
                activeTrackColor = CamColors.CameraGold,
                inactiveTrackColor = CamColors.PanelActive
            )
        )
    }
}

@Composable
private fun DiagHexRow(label: String, value: String, ok: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = CamColors.TextSecondary,
            fontSize = 10.5.sp,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(0.58f)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = value,
            color = if (ok) CamColors.FpsGreen else CamColors.FpsAmber,
            fontSize = 10.5.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            style = SettingsTnum,
            modifier = Modifier.weight(0.42f)
        )
    }
}
