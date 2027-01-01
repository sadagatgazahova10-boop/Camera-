package com.lipsync.cam60.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lipsync.cam60.camera.Cla6VendorKeys
import com.lipsync.cam60.model.CameraUiState
import com.lipsync.cam60.ui.components.CamIcons
import com.lipsync.cam60.ui.components.HalDiagnosticsDialog
import com.lipsync.cam60.ui.components.SolidPanel
import com.lipsync.cam60.ui.theme.CamColors
import com.lipsync.cam60.ui.theme.CamShapes
import com.lipsync.cam60.vm.CameraViewModel

private val HalTnum = TextStyle(fontFeatureSettings = "tnum")

@Composable
fun HalSettingsScreen(
    state: CameraUiState,
    viewModel: CameraViewModel
) {
    val cfg = state.halConfig
    val diag = state.diagnostics
    val reqKeys = diag.availableRequestKeyNames
    val sesKeys = diag.availableSessionKeyNames
    val isBackCam = !state.isFrontCamera && diag.activeCameraId == "0"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CamColors.AmoledBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        // Header (48.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SolidPanel(
                shape = CamShapes.Button,
                backgroundColor = CamColors.PanelFill,
                borderColor = CamColors.PanelBorder,
                modifier = Modifier
                    .size(40.dp)
                    .clickable(onClick = viewModel::navigateBackFromHalSettings)
            ) {
                Icon(
                    imageVector = CamIcons.ArrowBack,
                    contentDescription = "Назад",
                    tint = CamColors.TextPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Настройки HAL (CLA6)",
                    color = CamColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = "Device ${diag.activeCameraId} • ${if (state.isFrontCamera) "FRONT" else "BACK"} • ${"%.1f".format(state.fpsMetrics.liveFps)} fps",
                    color = CamColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    softWrap = false,
                    style = HalTnum
                )
            }

            SolidPanel(
                shape = CamShapes.Button,
                backgroundColor = CamColors.PanelFill,
                borderColor = CamColors.PanelBorder,
                modifier = Modifier
                    .height(40.dp)
                    .clickable(onClick = viewModel::openDiagnostics)
            ) {
                Text(
                    text = "Лог HAL",
                    color = CamColors.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Reset to clean 60 fps button ALWAYS at top
            SolidPanel(
                shape = CamShapes.Button,
                backgroundColor = CamColors.PanelActive,
                borderColor = CamColors.CameraGold,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clickable(onClick = viewModel::resetHalToClean60)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = CamIcons.Reset,
                        contentDescription = null,
                        tint = CamColors.CameraGold,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Сбросить к чистым 60 fps",
                        color = CamColors.CameraGold,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            // FPS drop warning banner
            if (state.fpsDropWarning != null) {
                SolidPanel(
                    shape = CamShapes.Button,
                    backgroundColor = Color(0xFF2B1D12),
                    borderColor = CamColors.FpsAmber,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = viewModel::dismissFpsDropWarning)
                ) {
                    Text(
                        text = state.fpsDropWarning,
                        color = CamColors.FpsAmber,
                        fontSize = 11.5.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 9.dp)
                    )
                }
            }

            // Section D: Live read-only ISP telemetry
            val tel = state.telemetry
            HalSectionCard(title = "D. Живая телеметрия ISP (только чтение)") {
                HalToggleRow(
                    label = "Полоска телеметрии в камере",
                    subtitle = "22.dp над нижней панелью (tnum)",
                    checked = cfg.showIspTelemetry,
                    onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(showIspTelemetry = v) } }
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TelBox("FPS", if (tel.fps > 0f) "${"%.1f".format(tel.fps)}" else "—", if (tel.fps >= 55f) CamColors.FpsGreen else CamColors.FpsAmber, Modifier.weight(1f))
                    TelBox("ISO", if (tel.iso > 0) "${tel.iso}" else "—", CamColors.TextPrimary, Modifier.weight(1f))
                    TelBox("Выд.", tel.shutterLabel(), CamColors.TextPrimary, Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TelBox("K (CCT)", tel.kelvinLabel(), CamColors.TextPrimary, Modifier.weight(1f))
                    TelBox("Lux", tel.aeLuxIndex?.toString() ?: "—", CamColors.TextPrimary, Modifier.weight(1f))
                    TelBox("Bright", tel.brightnessValue?.toString() ?: tel.aeAvgBrightness?.toString() ?: "—", CamColors.TextPrimary, Modifier.weight(1f))
                }
            }

            // Section A: Core 60 fps & sharpness
            HalSectionCard(title = "A. Ядро 60 fps и чёткость") {
                HalReadonlyStatus("hfpsMode (0x80080002)", "ses+req • ${diag.hfpsStatus.shortLabel}", diag.hfpsStatus.shortLabel == "OK")
                HalReadonlyStatus("autoFPSMode (0x900000a5)", "Фикс 0 • ${diag.autoFpsStatus.shortLabel}", diag.autoFpsStatus.shortLabel == "OK")
                HalToggleRow(
                    label = "3DNR Выкл (Без мыла)",
                    subtitle = "3dnrmode = 0 • убирает замыливание кожи",
                    checked = cfg.nr3dOff,
                    available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_3DNR_MODE),
                    onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(nr3dOff = v) } }
                )
                HalToggleRow(
                    label = "AE/AF/AWB по лицу",
                    subtitle = "forceface3a = 1 (0x80000009)",
                    checked = cfg.forceFace3A,
                    available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_FORCE_FACE_3A),
                    onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(forceFace3A = v) } }
                )
                HalToggleRow(
                    label = "Фокус по глазам",
                    subtitle = "eyeDetection = 1 (0x900000a2)",
                    checked = cfg.eyeDetection,
                    available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_EYE_DETECTION),
                    onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(eyeDetection = v) } }
                )
                HalToggleRow(
                    label = "Детект человека",
                    subtitle = "humanDetectionEnable (0x900000d6)",
                    checked = cfg.humanDetection,
                    available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_HUMAN_DETECTION),
                    onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(humanDetection = v) } }
                )
                HalToggleRow(
                    label = "Аппаратное зеркало видео",
                    subtitle = "videoflip (0x900000e5)",
                    checked = cfg.hwVideoFlip,
                    available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_VIDEO_FLIP),
                    onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(hwVideoFlip = v) } }
                )
                HalToggleRow(
                    label = "Аппаратное зеркало YUV",
                    subtitle = "yuvflip (0x90000082)",
                    checked = cfg.hwYuvFlip,
                    available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_YUV_FLIP),
                    onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(hwYuvFlip = v) } }
                )
            }

            // Section B: Light & dual front flash (Device 1)
            HalSectionCard(title = "B. Свет и двойная фронтальная вспышка") {
                HalSliderRow(
                    label = "customizedTorchDuty (byte)",
                    valueLabel = "${cfg.torchDutyPercent}%",
                    value = cfg.torchDutyPercent.toFloat(),
                    range = 0f..100f,
                    onValueChange = { v -> viewModel.updateHalConfig { it.copy(torchDutyPercent = v.toInt()) } }
                )
                HalChoiceRow(
                    label = "flashLuminanceValue",
                    options = listOf(0 to "0", 10 to "10", 100 to "100"),
                    selected = cfg.flashLuminanceValue,
                    onSelect = { v -> viewModel.updateHalConfig { it.copy(flashLuminanceValue = v) } }
                )
                HalChoiceRow(
                    label = "frontDualFlashColorTemp",
                    options = listOf(0 to "Авто", 1 to "Тёпл.", 2 to "Хол."),
                    selected = cfg.frontDualFlashColorTemp,
                    onSelect = { v -> viewModel.updateHalConfig { it.copy(frontDualFlashColorTemp = v) } }
                )
                HalChoiceRow(
                    label = "frontDualFlashStrengthMode",
                    options = listOf(0 to "0", 1 to "1", 2 to "2"),
                    selected = cfg.frontDualFlashStrengthMode,
                    onSelect = { v -> viewModel.updateHalConfig { it.copy(frontDualFlashStrengthMode = v) } }
                )
                HalToggleRow(
                    label = "Ring Flashlight (HAL)",
                    subtitle = "ringflashlight (0x900000f4)",
                    checked = cfg.ringFlashlightVendor,
                    available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_RING_FLASHLIGHT),
                    onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(ringFlashlightVendor = v) } }
                )
                HalChoiceRow(
                    label = "screentorchstatus",
                    options = listOf(0 to "0", 1 to "1", 2 to "2"),
                    selected = cfg.screenTorchStatus,
                    onSelect = { v -> viewModel.updateHalConfig { it.copy(screenTorchStatus = v) } }
                )
            }

            // Section C: Pro / experimental modes
            HalSectionCard(title = "C. Про-режимы (экспериментальные)", showFpsBadge = true) {
                HalSliderRow(
                    label = "faceBeautyMode (0..11)",
                    valueLabel = if (cfg.faceBeautyMode == 0) "Выкл" else "${cfg.faceBeautyMode}",
                    value = cfg.faceBeautyMode.toFloat(),
                    range = 0f..11f,
                    onValueChange = { v -> viewModel.updateHalConfig { it.copy(faceBeautyMode = v.toInt()) } }
                )
                if (cfg.faceBeautyMode > 0) {
                    HalSliderRow(
                        label = "faceBeautyLevel (0..6)",
                        valueLabel = "${cfg.faceBeautyLevel}",
                        value = cfg.faceBeautyLevel.toFloat(),
                        range = 0f..6f,
                        onValueChange = { v -> viewModel.updateHalConfig { it.copy(faceBeautyLevel = v.toInt()) } }
                    )
                }
                HalToggleRow(
                    label = "skinOptimizationMode",
                    subtitle = "0x9000012a • может снизить fps",
                    checked = cfg.skinOptimizationMode,
                    available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_SKIN_OPT_MODE),
                    onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(skinOptimizationMode = v) } }
                )
                HalToggleRow(
                    label = "BefMakeUpVideoMode",
                    subtitle = "0x9000008e • может снизить fps",
                    checked = cfg.befMakeUpVideoMode,
                    available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_BEF_MAKEUP_VIDEO),
                    onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(befMakeUpVideoMode = v) } }
                )
                HalToggleRow(
                    label = "Портретное боке (singleblurMode)",
                    subtitle = "0x90000069 • может снизить fps",
                    checked = cfg.singleBlurMode,
                    available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_SINGLE_BLUR_MODE),
                    onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(singleBlurMode = v) } }
                )
                if (cfg.singleBlurMode) {
                    HalSliderRow(
                        label = "singleblurlevel (1..10)",
                        valueLabel = "${cfg.singleBlurLevel}",
                        value = cfg.singleBlurLevel.toFloat(),
                        range = 1f..10f,
                        onValueChange = { v -> viewModel.updateHalConfig { it.copy(singleBlurLevel = v.toInt()) } }
                    )
                }
                HalToggleRow(
                    label = "Студийный свет (humanlightMode)",
                    subtitle = "0x9000007d • может снизить fps",
                    checked = cfg.humanLightMode,
                    available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_HUMAN_LIGHT_MODE),
                    onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(humanLightMode = v) } }
                )
                HalToggleRow(
                    label = "Ночное видео (SuperNight)",
                    subtitle = "videoTranYUVSuperNightMode",
                    checked = cfg.superNightVideoMode,
                    available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_SUPER_NIGHT_VIDEO),
                    onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(superNightVideoMode = v) } }
                )
                HalChoiceRow(
                    label = "camkitNightMode",
                    options = listOf(0 to "0", 1 to "1", 2 to "2"),
                    selected = cfg.camkitNightMode,
                    onSelect = { v -> viewModel.updateHalConfig { it.copy(camkitNightMode = v) } }
                )
                HalToggleRow(
                    label = "antivideoMode (ses+req)",
                    subtitle = "0x900000dd",
                    checked = cfg.antiVideoMode,
                    available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_ANTI_VIDEO_MODE) || sesKeys.contains(Cla6VendorKeys.KEY_ANTI_VIDEO_MODE),
                    onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(antiVideoMode = v) } }
                )
                HalToggleRow(
                    label = "zoomEisMode (только 30 fps)",
                    subtitle = "0x900000de • ses+req",
                    checked = cfg.zoomEisMode,
                    available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_ZOOM_EIS_MODE) || sesKeys.contains(Cla6VendorKeys.KEY_ZOOM_EIS_MODE),
                    onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(zoomEisMode = v) } }
                )
                HalChoiceRow(
                    label = if (isBackCam) "tranOisMode (Device 0)" else "tranOisMode (только тыл D0)",
                    options = listOf(0 to "0", 1 to "1", 2 to "2"),
                    selected = cfg.tranOisMode,
                    onSelect = { v -> viewModel.updateHalConfig { it.copy(tranOisMode = v) } }
                )
                HalChoiceRow(
                    label = "singleYuvNr.mode (фото, ses+req)",
                    options = listOf(0 to "0", 1 to "1", 2 to "2"),
                    selected = cfg.singleYuvNrMode,
                    onSelect = { v -> viewModel.updateHalConfig { it.copy(singleYuvNrMode = v) } }
                )
                HalToggleRow(
                    label = "inSensorZoom.mode",
                    subtitle = "0x800b001f • кроп сенсора",
                    checked = cfg.inSensorZoomMode,
                    available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_IN_SENSOR_ZOOM_MODE),
                    onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(inSensorZoomMode = v) } }
                )
                HalToggleRow(
                    label = "Фото 50 Мп (remosaicenable)",
                    subtitle = "8160×6120 в режиме ФОТО",
                    checked = cfg.remosaic50MpEnabled,
                    available = reqKeys.isEmpty() || reqKeys.contains(Cla6VendorKeys.KEY_REMOSAIC_ENABLE),
                    onCheckedChange = { v -> viewModel.updateHalConfig { it.copy(remosaic50MpEnabled = v) } }
                )
            }

            // Live applied keys report
            if (diag.activeVendorKeysStatus.isNotEmpty()) {
                HalSectionCard(title = "Статус применённых ключей (Device ${diag.activeCameraId})") {
                    diag.activeVendorKeysStatus.forEach { (k, v) ->
                        HalReadonlyStatus(k, v, v.startsWith("OK"))
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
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
private fun HalSectionCard(
    title: String,
    showFpsBadge: Boolean = false,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CamShapes.Card)
            .background(CamColors.PanelFill)
            .border(1.dp, CamColors.PanelBorder, CamShapes.Card)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                color = CamColors.TextPrimary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (showFpsBadge) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF2B1D12))
                        .border(1.dp, CamColors.FpsAmber, RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "может снизить fps",
                        color = CamColors.FpsAmber,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
        content()
    }
}

@Composable
private fun HalToggleRow(
    label: String,
    subtitle: String,
    checked: Boolean,
    available: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = label,
                    color = CamColors.TextPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!available) {
                    Text(
                        text = "N/A",
                        color = CamColors.FpsAmber,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Text(
                text = subtitle,
                color = CamColors.TextSecondary,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = HalTnum
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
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
private fun HalChoiceRow(
    label: String,
    options: List<Pair<Int, String>>,
    selected: Int,
    onSelect: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            text = label,
            color = CamColors.TextSecondary,
            fontSize = 11.sp,
            maxLines = 1,
            softWrap = false,
            style = HalTnum
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { (value, text) ->
                val active = selected == value
                SolidPanel(
                    shape = CamShapes.Button,
                    backgroundColor = if (active) CamColors.PanelActive else CamColors.AmoledBlack,
                    borderColor = if (active) CamColors.CameraGold else CamColors.PanelBorder,
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clickable { onSelect(value) }
                ) {
                    Text(
                        text = text,
                        color = if (active) CamColors.CameraGold else CamColors.TextPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        style = HalTnum
                    )
                }
            }
        }
    }
}

@Composable
private fun HalSliderRow(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = CamColors.TextSecondary, fontSize = 11.sp, maxLines = 1, softWrap = false)
            Text(valueLabel, color = CamColors.CameraGold, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, style = HalTnum)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.height(26.dp),
            colors = SliderDefaults.colors(
                thumbColor = CamColors.CameraGold,
                activeTrackColor = CamColors.CameraGold,
                inactiveTrackColor = CamColors.PanelActive
            )
        )
    }
}

@Composable
private fun HalReadonlyStatus(label: String, value: String, ok: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = CamColors.TextSecondary,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(0.55f)
        )
        Text(
            text = value,
            color = if (ok) CamColors.FpsGreen else CamColors.TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            style = HalTnum
        )
    }
}

@Composable
private fun TelBox(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(CamColors.AmoledBlack)
            .border(1.dp, CamColors.PanelBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, color = CamColors.TextSecondary, fontSize = 9.5.sp, maxLines = 1, softWrap = false)
        Text(value, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, style = HalTnum)
    }
}
