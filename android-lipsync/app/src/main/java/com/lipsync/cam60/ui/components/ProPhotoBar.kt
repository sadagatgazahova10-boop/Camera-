package com.lipsync.cam60.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixOff
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.FaceRetouchingNatural
import androidx.compose.material.icons.rounded.FilterVintage
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.HdrAuto
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.RemoveRedEye
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lipsync.cam60.model.CameraUiState
import com.lipsync.cam60.model.GpuLutPreset
import com.lipsync.cam60.model.PhotoComputeMode
import com.lipsync.cam60.model.ProControlTab
import com.lipsync.cam60.model.ProWbPreset
import com.lipsync.cam60.ui.theme.CamColors
import com.lipsync.cam60.ui.theme.CamMetrics
import kotlin.math.abs
import kotlin.math.roundToInt

private val ProTnum = TextStyle(fontFeatureSettings = "tnum")

private val ISO_PRESETS = listOf(50, 64, 80, 100, 125, 160, 200, 250, 320, 400, 500, 640, 800, 1000, 1250, 1600, 2000, 2500, 3200, 4000, 5000, 6400)
private val SHUTTER_DENOMS = listOf(8000, 4000, 2000, 1000, 500, 250, 125, 60, 30, 15, 8, 4, 2, 1)

fun formatShutterNs(ns: Long): String {
    if (ns <= 0L) return "A"
    val sec = ns.toDouble() / 1_000_000_000.0
    return if (sec >= 0.9) {
        if (abs(sec - sec.roundToInt()) < 0.08) "${sec.roundToInt()}s" else "${"%.1f".format(sec)}s"
    } else {
        val denom = (1.0 / sec).roundToInt().coerceAtLeast(1)
        "1/$denom"
    }
}

/**
 * Minimalist Leica LUX / Halide-inspired Pro Photo bar.
 * Placed strictly BELOW the viewfinder inside the Column — never overlaps the preview.
 */
@Composable
fun ProPhotoBar(
    state: CameraUiState,
    onSelectTab: (ProControlTab) -> Unit,
    onSelectIso: (Int?) -> Unit,
    onSelectShutter: (Long?) -> Unit,
    onSelectEvIndex: (Int) -> Unit,
    onSelectWbPreset: (ProWbPreset) -> Unit,
    onSelectKelvin: (Int) -> Unit,
    onSelectFocusNorm: (Float?) -> Unit,
    onToggle50Mp: () -> Unit,
    onToggleRawDng: () -> Unit,
    onToggle3dnrOff: () -> Unit,
    onCycleYuvNr: () -> Unit,
    onCycleNightKit: () -> Unit,
    onToggleBlur: () -> Unit,
    onCycleBlurLevel: () -> Unit,
    onToggleHumanLight: () -> Unit,
    onToggleSkinOpt: () -> Unit,
    onToggleInSensorZoom: () -> Unit,
    onCycleOis: () -> Unit,
    onToggleEyeAf: () -> Unit,
    onResetProAuto: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectPhotoComputeMode: (PhotoComputeMode) -> Unit,
    onSetCasSharpness: (Float) -> Unit,
    onSetBilateralDenoise: (Float) -> Unit,
    onSetShadowLift: (Float) -> Unit,
    onCycleLutPreset: () -> Unit,
    onToggleDebanding: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pro = state.proPhoto
    val caps = state.proCaps
    val cfg = state.halConfig
    val gpu = state.gpuConfig
    val tel = state.telemetry
    val activeTab = state.activeProTab

    val expRange = (state.exposureMax - state.exposureMin).coerceAtLeast(1)
    val evValue = state.exposureIndex * state.exposureStep
    val evLabel = when {
        state.exposureIndex == 0 -> "0.0"
        evValue > 0f -> "+${"%.1f".format(evValue)}"
        else -> "${"%.1f".format(evValue)}"
    }
    val isoLabel = pro.isoValue?.toString() ?: if (tel.iso > 0) "A ${tel.iso}" else "A"
    val shutterLabel = pro.shutterNs?.let(::formatShutterNs) ?: if (tel.exposureTimeNs > 0L) "A ${formatShutterNs(tel.exposureTimeNs).removePrefix("1/")}" else "A"
    val wbLabel = when (pro.wbPreset) {
        ProWbPreset.AUTO -> tel.kelvinLabel().takeIf { it != "—" } ?: "A"
        ProWbPreset.MANUAL -> "${pro.manualKelvin}K"
        else -> pro.wbPreset.label
    }
    val mfLabel = pro.focusDistanceNorm?.let { "${"%.2f".format(1f - it)}" } ?: "AF"
    val activeHalCount = listOf(
        cfg.remosaic50MpEnabled,
        pro.rawDngEnabled && caps.supportsRaw,
        cfg.nr3dOff,
        cfg.singleYuvNrMode > 0,
        cfg.camkitNightMode > 0,
        cfg.singleBlurMode,
        cfg.humanLightMode,
        cfg.skinOptimizationMode,
        cfg.inSensorZoomMode,
        !state.isFrontCamera && cfg.tranOisMode > 0,
        cfg.eyeDetection
    ).count { it }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(CamColors.AmoledBlack)
    ) {
        HorizontalDivider(thickness = CamMetrics.Hairline, color = CamColors.PanelBorder)

        // Expandable Value Strip (strictly above tab row, below viewfinder)
        AnimatedVisibility(
            visible = activeTab != ProControlTab.NONE,
            enter = expandVertically(expandFrom = Alignment.Bottom) + fadeIn(),
            exit = shrinkVertically(shrinkTowards = Alignment.Bottom) + fadeOut()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                when (activeTab) {
                    ProControlTab.ISO -> {
                        val values = remember(caps.isoMin, caps.isoMax) {
                            ISO_PRESETS.filter { it in caps.isoMin..caps.isoMax }
                                .ifEmpty { listOf(caps.isoMin, caps.isoMax).distinct() }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ProValueChip(
                                text = "AUTO",
                                selected = pro.isoValue == null,
                                onClick = { onSelectIso(null) }
                            )
                            values.forEach { v ->
                                ProValueChip(
                                    text = "$v",
                                    selected = pro.isoValue == v,
                                    onClick = { onSelectIso(v) }
                                )
                            }
                        }
                    }

                    ProControlTab.SHUTTER -> {
                        val presets = remember(caps.shutterMinNs, caps.shutterMaxNs) {
                            SHUTTER_DENOMS.map { denom ->
                                denom to (1_000_000_000L / denom.toLong())
                            }.filter { (_, ns) -> ns in caps.shutterMinNs..caps.shutterMaxNs }
                                .ifEmpty { listOf(60 to 16_666_666L, 30 to 33_333_333L) }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ProValueChip(
                                text = "AUTO",
                                selected = pro.shutterNs == null,
                                onClick = { onSelectShutter(null) }
                            )
                            presets.forEach { (denom, ns) ->
                                val label = if (denom == 1) "1s" else "1/$denom"
                                val selected = pro.shutterNs?.let { abs(it - ns) < (ns / 5).coerceAtLeast(1000L) } == true
                                ProValueChip(
                                    text = label,
                                    selected = selected,
                                    onClick = { onSelectShutter(ns) }
                                )
                            }
                        }
                    }

                    ProControlTab.EV -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ProValueChip(
                                text = "0.0",
                                selected = state.exposureIndex == 0 && !pro.hasManualExposure,
                                onClick = {
                                    onSelectIso(null)
                                    onSelectShutter(null)
                                    onSelectEvIndex(0)
                                }
                            )
                            if (pro.hasManualExposure) {
                                Text(
                                    text = "Ручной ISO/S",
                                    color = CamColors.TextSecondary,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                Slider(
                                    value = state.exposureIndex.toFloat(),
                                    onValueChange = { onSelectEvIndex(it.roundToInt()) },
                                    valueRange = state.exposureMin.toFloat()..state.exposureMax.toFloat(),
                                    steps = (expRange - 1).coerceAtLeast(0),
                                    modifier = Modifier.weight(1f).height(28.dp),
                                    colors = SliderDefaults.colors(
                                        thumbColor = CamColors.CameraGold,
                                        activeTrackColor = CamColors.CameraGold,
                                        inactiveTrackColor = CamColors.PanelActive
                                    )
                                )
                                Text(
                                    text = evLabel,
                                    color = CamColors.CameraGold,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                    softWrap = false,
                                    style = ProTnum
                                )
                            }
                        }
                    }

                    ProControlTab.WB -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(38.dp)
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ProWbPreset.entries.forEach { preset ->
                                    ProValueChip(
                                        text = when (preset) {
                                            ProWbPreset.AUTO -> "AUTO"
                                            ProWbPreset.DAYLIGHT -> "Солнце"
                                            ProWbPreset.CLOUDY -> "Тень"
                                            ProWbPreset.INCANDESCENT -> "Лампа"
                                            ProWbPreset.FLUORESCENT -> "Флуо"
                                            ProWbPreset.MANUAL -> "${pro.manualKelvin}K"
                                        },
                                        selected = pro.wbPreset == preset,
                                        onClick = { onSelectWbPreset(preset) }
                                    )
                                }
                            }
                            if (pro.wbPreset == ProWbPreset.MANUAL) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(30.dp)
                                        .padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("2800K", color = CamColors.TextSecondary, fontSize = 10.sp, style = ProTnum)
                                    Slider(
                                        value = pro.manualKelvin.toFloat(),
                                        onValueChange = { onSelectKelvin((it / 100f).roundToInt() * 100) },
                                        valueRange = 2800f..7500f,
                                        modifier = Modifier.weight(1f).height(24.dp),
                                        colors = SliderDefaults.colors(
                                            thumbColor = CamColors.CameraGold,
                                            activeTrackColor = CamColors.CameraGold,
                                            inactiveTrackColor = CamColors.PanelActive
                                        )
                                    )
                                    Text("7500K", color = CamColors.TextSecondary, fontSize = 10.sp, style = ProTnum)
                                }
                            }
                        }
                    }

                    ProControlTab.MF -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ProValueChip(
                                text = "AF",
                                selected = pro.focusDistanceNorm == null,
                                onClick = { onSelectFocusNorm(null) }
                            )
                            Text("∞", color = CamColors.TextSecondary, fontSize = 13.sp)
                            Slider(
                                value = pro.focusDistanceNorm ?: 0f,
                                onValueChange = { onSelectFocusNorm(it.coerceIn(0f, 1f)) },
                                valueRange = 0f..1f,
                                modifier = Modifier.weight(1f).height(28.dp),
                                colors = SliderDefaults.colors(
                                    thumbColor = CamColors.CameraGold,
                                    activeTrackColor = CamColors.CameraGold,
                                    inactiveTrackColor = CamColors.PanelActive
                                )
                            )
                            Text("Макро", color = CamColors.TextSecondary, fontSize = 10.5.sp)
                        }
                    }

                    ProControlTab.GPU -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            PhotoComputeMode.entries.forEach { mode ->
                                ProHalChip(
                                    icon = when (mode) {
                                        PhotoComputeMode.SINGLE -> Icons.Rounded.PhotoCamera
                                        PhotoComputeMode.DENOISE_BURST -> Icons.Rounded.AutoFixOff
                                        PhotoComputeMode.HDR_BURST -> Icons.Rounded.HdrAuto
                                        PhotoComputeMode.SUPER_RES_2X -> Icons.Rounded.HighQuality
                                    },
                                    text = mode.labelRu,
                                    active = gpu.photoComputeMode == mode,
                                    onClick = { onSelectPhotoComputeMode(mode) }
                                )
                            }
                            ProHalChip(
                                icon = Icons.Rounded.Contrast,
                                text = "CAS ${(gpu.casSharpness * 100).roundToInt()}",
                                active = gpu.casSharpness > 0.05f,
                                onClick = {
                                    val next = when {
                                        gpu.casSharpness < 0.05f -> 0.25f
                                        gpu.casSharpness < 0.45f -> 0.55f
                                        gpu.casSharpness < 0.75f -> 0.85f
                                        else -> 0f
                                    }
                                    onSetCasSharpness(next)
                                }
                            )
                            ProHalChip(
                                icon = Icons.Rounded.AutoAwesome,
                                text = "NR ${(gpu.bilateralDenoise * 100).roundToInt()}",
                                active = gpu.bilateralDenoise > 0.05f,
                                onClick = {
                                    val next = when {
                                        gpu.bilateralDenoise < 0.05f -> 0.25f
                                        gpu.bilateralDenoise < 0.45f -> 0.55f
                                        else -> 0f
                                    }
                                    onSetBilateralDenoise(next)
                                }
                            )
                            ProHalChip(
                                icon = Icons.Rounded.WbSunny,
                                text = "Тень ${(gpu.shadowLift * 100).roundToInt()}",
                                active = gpu.shadowLift > 0.05f,
                                onClick = {
                                    val next = when {
                                        gpu.shadowLift < 0.05f -> 0.20f
                                        gpu.shadowLift < 0.35f -> 0.45f
                                        else -> 0f
                                    }
                                    onSetShadowLift(next)
                                }
                            )
                            ProHalChip(
                                icon = Icons.Rounded.FilterVintage,
                                text = if (gpu.lutPreset == GpuLutPreset.NONE) "LUT" else gpu.lutPreset.label,
                                active = gpu.lutPreset != GpuLutPreset.NONE,
                                onClick = onCycleLutPreset
                            )
                            ProHalChip(
                                icon = Icons.Rounded.Grain,
                                text = "DeBand",
                                active = gpu.debanding,
                                onClick = onToggleDebanding
                            )
                        }
                    }

                    ProControlTab.HAL -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ProHalChip(
                                icon = Icons.Rounded.PhotoCamera,
                                text = if (caps.maxJpegWidth >= 6000) "50MP" else caps.maxJpegLabel,
                                active = cfg.remosaic50MpEnabled,
                                onClick = onToggle50Mp
                            )
                            if (caps.supportsRaw) {
                                ProHalChip(
                                    icon = Icons.Rounded.CenterFocusStrong,
                                    text = "DNG",
                                    active = pro.rawDngEnabled,
                                    onClick = onToggleRawDng
                                )
                            }
                            ProHalChip(
                                icon = Icons.Rounded.AutoFixOff,
                                text = if (cfg.nr3dOff) "3DNR 0" else "3DNR 1",
                                active = cfg.nr3dOff,
                                onClick = onToggle3dnrOff
                            )
                            if (caps.supportsYuvNr) {
                                ProHalChip(
                                    icon = Icons.Rounded.Memory,
                                    text = "NR ${cfg.singleYuvNrMode}",
                                    active = cfg.singleYuvNrMode > 0,
                                    onClick = onCycleYuvNr
                                )
                            }
                            if (caps.supportsNightKit) {
                                ProHalChip(
                                    icon = Icons.Rounded.Bedtime,
                                    text = "Ночь ${cfg.camkitNightMode}",
                                    active = cfg.camkitNightMode > 0,
                                    onClick = onCycleNightKit
                                )
                            }
                            if (caps.supportsBlur) {
                                ProHalChip(
                                    icon = Icons.Rounded.BlurOn,
                                    text = if (cfg.singleBlurMode) "Боке ${cfg.singleBlurLevel}" else "Боке",
                                    active = cfg.singleBlurMode,
                                    onClick = onToggleBlur
                                )
                                if (cfg.singleBlurMode) {
                                    ProValueChip(
                                        text = "F${(11 - cfg.singleBlurLevel).coerceIn(1, 10)}",
                                        selected = true,
                                        onClick = onCycleBlurLevel
                                    )
                                }
                            }
                            if (caps.supportsHumanLight) {
                                ProHalChip(
                                    icon = Icons.Rounded.WbSunny,
                                    text = "Студия",
                                    active = cfg.humanLightMode,
                                    onClick = onToggleHumanLight
                                )
                            }
                            if (caps.supportsSkinOpt) {
                                ProHalChip(
                                    icon = Icons.Rounded.FaceRetouchingNatural,
                                    text = "Кожа",
                                    active = cfg.skinOptimizationMode,
                                    onClick = onToggleSkinOpt
                                )
                            }
                            if (caps.supportsInSensorZoom) {
                                ProHalChip(
                                    icon = Icons.Rounded.ZoomIn,
                                    text = "ISZ",
                                    active = cfg.inSensorZoomMode,
                                    onClick = onToggleInSensorZoom
                                )
                            }
                            if (!state.isFrontCamera && caps.supportsOis) {
                                ProHalChip(
                                    icon = Icons.Rounded.Videocam,
                                    text = "OIS ${cfg.tranOisMode}",
                                    active = cfg.tranOisMode > 0,
                                    onClick = onCycleOis
                                )
                            }
                            ProHalChip(
                                icon = Icons.Rounded.RemoveRedEye,
                                text = "Глаза",
                                active = cfg.eyeDetection,
                                onClick = onToggleEyeAf
                            )
                            if (pro.hasAnyManual || state.exposureIndex != 0) {
                                ProHalChip(
                                    icon = Icons.Rounded.RestartAlt,
                                    text = "Авто",
                                    active = false,
                                    onClick = onResetProAuto
                                )
                            }
                            ProHalChip(
                                icon = Icons.Rounded.Settings,
                                text = "Ещё",
                                active = false,
                                onClick = onOpenSettings
                            )
                        }
                    }

                    ProControlTab.NONE -> Unit
                }
                HorizontalDivider(thickness = CamMetrics.Hairline, color = CamColors.PanelBorder)
            }
        }

        // Fixed 46.dp Pro Parameter Row (ISO | S | EV | WB | MF | HAL)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ProParamCell(
                label = "ISO",
                value = isoLabel,
                manualActive = pro.isoValue != null,
                selected = activeTab == ProControlTab.ISO,
                onClick = { onSelectTab(if (activeTab == ProControlTab.ISO) ProControlTab.NONE else ProControlTab.ISO) },
                modifier = Modifier.weight(1f)
            )
            ProParamCell(
                label = "S",
                value = shutterLabel,
                manualActive = pro.shutterNs != null,
                selected = activeTab == ProControlTab.SHUTTER,
                onClick = { onSelectTab(if (activeTab == ProControlTab.SHUTTER) ProControlTab.NONE else ProControlTab.SHUTTER) },
                modifier = Modifier.weight(1f)
            )
            ProParamCell(
                label = "EV",
                value = if (pro.hasManualExposure) "M" else evLabel,
                manualActive = state.exposureIndex != 0 && !pro.hasManualExposure,
                selected = activeTab == ProControlTab.EV,
                onClick = { onSelectTab(if (activeTab == ProControlTab.EV) ProControlTab.NONE else ProControlTab.EV) },
                modifier = Modifier.weight(1f)
            )
            ProParamCell(
                label = "WB",
                value = wbLabel,
                manualActive = pro.wbPreset != ProWbPreset.AUTO,
                selected = activeTab == ProControlTab.WB,
                onClick = { onSelectTab(if (activeTab == ProControlTab.WB) ProControlTab.NONE else ProControlTab.WB) },
                modifier = Modifier.weight(1f)
            )
            if (caps.minFocusDistance > 0.01f) {
                ProParamCell(
                    label = "MF",
                    value = mfLabel,
                    manualActive = pro.focusDistanceNorm != null,
                    selected = activeTab == ProControlTab.MF,
                    onClick = { onSelectTab(if (activeTab == ProControlTab.MF) ProControlTab.NONE else ProControlTab.MF) },
                    modifier = Modifier.weight(1f)
                )
            }
            ProParamCell(
                label = "GPU",
                value = if (gpu.photoComputeMode != PhotoComputeMode.SINGLE) {
                    gpu.photoComputeMode.shortLabel
                } else if (gpu.lutPreset != GpuLutPreset.NONE) {
                    gpu.lutPreset.label
                } else if (gpu.casSharpness > 0.05f) {
                    "CAS"
                } else "Off",
                manualActive = gpu.photoComputeMode != PhotoComputeMode.SINGLE || gpu.hasPhotoGpuPost,
                selected = activeTab == ProControlTab.GPU,
                onClick = { onSelectTab(if (activeTab == ProControlTab.GPU) ProControlTab.NONE else ProControlTab.GPU) },
                modifier = Modifier.weight(1f)
            )
            ProParamCell(
                label = "HAL",
                value = "$activeHalCount",
                manualActive = activeHalCount > 0,
                selected = activeTab == ProControlTab.HAL,
                onClick = { onSelectTab(if (activeTab == ProControlTab.HAL) ProControlTab.NONE else ProControlTab.HAL) },
                modifier = Modifier.weight(1f)
            )
        }

        HorizontalDivider(thickness = CamMetrics.Hairline, color = CamColors.PanelBorder)
    }
}

@Composable
private fun ProParamCell(
    label: String,
    value: String,
    manualActive: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val labelColor = when {
        selected -> CamColors.CameraGold
        manualActive -> CamColors.CameraGold
        else -> CamColors.TextSecondary
    }
    val valueColor = when {
        selected -> CamColors.CameraGold
        manualActive -> CamColors.TextPrimary
        else -> CamColors.TextPrimary.copy(alpha = 0.85f)
    }
    Column(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) CamColors.PanelActive else Color.Transparent)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = label,
            color = labelColor,
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.5.sp,
            maxLines = 1,
            softWrap = false
        )
        Text(
            text = value,
            color = valueColor,
            fontSize = 11.sp,
            fontWeight = if (selected || manualActive) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            style = ProTnum
        )
    }
}

@Composable
private fun ProValueChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .height(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) CamColors.PanelActive else CamColors.PanelFill)
            .border(
                CamMetrics.Hairline,
                if (selected) CamColors.CameraGold else CamColors.PanelBorder,
                RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (selected) CamColors.CameraGold else CamColors.TextPrimary,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            softWrap = false,
            style = ProTnum
        )
    }
}

@Composable
private fun ProHalChip(
    icon: ImageVector,
    text: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val tint = if (active) CamColors.CameraGold else CamColors.TextPrimary
    Row(
        modifier = Modifier
            .height(32.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) CamColors.PanelActive else CamColors.PanelFill)
            .border(
                CamMetrics.Hairline,
                if (active) CamColors.CameraGold else CamColors.PanelBorder,
                RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = text,
            tint = tint,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = text,
            color = tint,
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            softWrap = false,
            style = ProTnum
        )
    }
}
