package com.lipsync.cam60.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lipsync.cam60.camera.MediaAnalyzer
import com.lipsync.cam60.model.AudioMode
import com.lipsync.cam60.model.AutoStopOption
import com.lipsync.cam60.model.CameraMode
import com.lipsync.cam60.model.CameraUiState
import com.lipsync.cam60.model.FlashMode
import com.lipsync.cam60.model.GlFilter
import com.lipsync.cam60.model.RenderPipeline
import com.lipsync.cam60.model.TimerOption
import com.lipsync.cam60.model.VideoResolution
import com.lipsync.cam60.ui.theme.CamColors
import com.lipsync.cam60.ui.theme.ExpressiveSprings

@Composable
fun TopCameraBar(
    state: CameraUiState,
    onQualityClick: () -> Unit,
    onFlashClick: () -> Unit,
    onMenuClick: () -> Unit,
    onUnlockAeAf: () -> Unit,
    modifier: Modifier = Modifier
) {
    val liveFps = state.fpsMetrics.liveFps
    val fpsDotColor by animateColorAsState(
        targetValue = when {
            liveFps >= 54f -> CamColors.FpsGreen
            liveFps >= 10f -> CamColors.FpsAmber
            else -> Color(0x88FFFFFF)
        },
        label = "fpsDot"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left: Quality pill "1080p • 60" + live FPS dot/readout
        LiquidGlassSurface(
            shape = CircleShape,
            borderColor = if (state.showQualityMenu) CamColors.CameraGold.copy(alpha = 0.65f) else CamColors.GlassBorder,
            modifier = Modifier.clickable(onClick = onQualityClick)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Text(
                    text = if (state.mode == CameraMode.PHOTO) "ФОТО" else "${state.resolution.label} • ${state.targetFps}",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(fpsDotColor)
                )
                if (liveFps > 1f) {
                    Text(
                        text = "%.1f".format(liveFps),
                        color = fpsDotColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }
            }
        }

        // Center: Recording timer OR quiet status chip
        AnimatedContent(
            targetState = state.isRecording,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "centerStatus"
        ) { recording ->
            if (recording) {
                LiquidGlassSurface(
                    shape = CircleShape,
                    tint = CamColors.RecordRed,
                    borderColor = Color(0x55FFFFFF),
                    blurRadiusPx = 0f
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                        )
                        Text(
                            text = MediaAnalyzer.formatDuration(state.recordingElapsedMs),
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                }
            } else {
                val chipText = when {
                    state.aeAfLocked -> "AE/AF LOCK"
                    state.pipeline == RenderPipeline.DIRECT -> "DIRECT"
                    state.audioMode == AudioMode.MUTE -> "БЕЗ ЗВУКА"
                    else -> "♪ фон • GL"
                }
                val isGold = state.aeAfLocked
                LiquidGlassSurface(
                    shape = CircleShape,
                    borderColor = if (isGold) CamColors.CameraGold.copy(alpha = 0.7f) else CamColors.GlassBorder,
                    tint = if (isGold) Color(0x44FFD60A) else CamColors.GlassFill,
                    modifier = if (state.aeAfLocked) Modifier.clickable(onClick = onUnlockAeAf) else Modifier
                ) {
                    Text(
                        text = chipText,
                        color = if (isGold) CamColors.CameraGold else CamColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = if (isGold) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Right: Flash + iOS 26 6-dot quick menu
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            val flashActive = state.flashMode != FlashMode.OFF
            val flashIcon = when (state.flashMode) {
                FlashMode.OFF -> CamIcons.FlashOff
                FlashMode.LED -> CamIcons.FlashOn
                FlashMode.RING -> CamIcons.RingLight
                FlashMode.LED_AND_RING -> CamIcons.FlashAuto
            }
            LiquidGlassSurface(
                shape = CircleShape,
                tint = if (flashActive) Color(0x55FFD60A) else CamColors.GlassFill,
                borderColor = if (flashActive) CamColors.CameraGold.copy(alpha = 0.75f) else CamColors.GlassBorder,
                modifier = Modifier
                    .size(40.dp)
                    .clickable(onClick = onFlashClick)
            ) {
                Icon(
                    imageVector = flashIcon,
                    contentDescription = "Вспышка",
                    tint = if (flashActive) CamColors.CameraGold else Color.White,
                    modifier = Modifier.size(19.dp)
                )
            }

            // 6-dots button inspired by iOS 26 Camera menu
            LiquidGlassSurface(
                shape = CircleShape,
                tint = if (state.showQuickSettings) Color(0x55FFFFFF) else CamColors.GlassFill,
                borderColor = if (state.showQuickSettings) Color(0x88FFFFFF) else CamColors.GlassBorder,
                modifier = Modifier
                    .size(40.dp)
                    .clickable(onClick = onMenuClick)
            ) {
                SixDotsIcon(tint = Color.White)
            }
        }
    }
}

@Composable
private fun SixDotsIcon(tint: Color) {
    Canvas(modifier = Modifier.size(18.dp)) {
        val r = 2.0.dp.toPx()
        val gapX = 5.4.dp.toPx()
        val gapY = 5.0.dp.toPx()
        val cx = size.width / 2f
        val cy = size.height / 2f
        for (row in -1..1) {
            for (col in listOf(-1, 1)) {
                drawCircle(
                    color = tint,
                    radius = r,
                    center = androidx.compose.ui.geometry.Offset(
                        cx + col * (gapX * 0.55f),
                        cy + row * gapY
                    )
                )
            }
        }
    }
}

@Composable
fun QualityPopover(
    visible: Boolean,
    resolution: VideoResolution,
    targetFps: Int,
    liveFps: Float,
    pipeline: RenderPipeline,
    onSelectResolution: (VideoResolution) -> Unit,
    onSelectFps: (Int) -> Unit,
    onSelectPipeline: (RenderPipeline) -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically(initialOffsetY = { -16 }, animationSpec = ExpressiveSprings.offset()),
        exit = fadeOut() + slideOutVertically(targetOffsetY = { -16 }),
        modifier = modifier
    ) {
        LiquidGlassSurface(
            shape = OuterGlassRadius,
            strong = true,
            modifier = Modifier.padding(horizontal = 18.dp)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Качество и FPS", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    val color = if (liveFps >= 54f) CamColors.FpsGreen else CamColors.FpsAmber
                    Text(
                        text = if (liveFps > 1f) "Факт: ${"%.1f".format(liveFps)} fps" else "SENSOR_TIMESTAMP…",
                        color = color,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VideoResolution.entries.forEach { res ->
                        GlassOptionChip(
                            text = res.label,
                            selected = resolution == res,
                            onClick = { onSelectResolution(res) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    GlassOptionChip(
                        text = "60 fps",
                        selected = targetFps == 60,
                        onClick = { onSelectFps(60) },
                        modifier = Modifier.weight(1f)
                    )
                    GlassOptionChip(
                        text = "30 fps",
                        selected = targetFps == 30,
                        onClick = { onSelectFps(30) },
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RenderPipeline.entries.forEach { pipe ->
                        GlassOptionChip(
                            text = pipe.labelRu,
                            selected = pipeline == pipe,
                            onClick = { onSelectPipeline(pipe) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun QuickSettingsPanel(
    visible: Boolean,
    state: CameraUiState,
    onTimer: (TimerOption) -> Unit,
    onAutoStop: (AutoStopOption) -> Unit,
    onToggleFilters: () -> Unit,
    onToggleMirror: () -> Unit,
    onToggleGrid: () -> Unit,
    onToggleLevel: () -> Unit,
    onToggleAudio: () -> Unit,
    onCycleFlash: () -> Unit,
    onRingBrightness: (Float) -> Unit,
    onRingWarmth: (Float) -> Unit,
    onTogglePipeline: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically(initialOffsetY = { -20 }, animationSpec = ExpressiveSprings.offset()),
        exit = fadeOut() + slideOutVertically(targetOffsetY = { -20 }),
        modifier = modifier
    ) {
        LiquidGlassSurface(
            shape = OuterGlassRadius,
            strong = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Quick toggles row 1
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickTile(CamIcons.Sparkle, "Фильтры", state.showFilterStrip || state.activeFilter != GlFilter.ORIGINAL, onToggleFilters, Modifier.weight(1f))
                    QuickTile(CamIcons.Flip, "Зеркало", state.mirrorFront, onToggleMirror, Modifier.weight(1f))
                    QuickTile(CamIcons.Grid, "Сетка", state.showGrid, onToggleGrid, Modifier.weight(1f))
                    QuickTile(CamIcons.Level, "Уровень", state.showLevel, onToggleLevel, Modifier.weight(1f))
                }

                // Quick toggles row 2
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickTile(
                        if (state.audioMode == AudioMode.MIC_NO_FOCUS) CamIcons.Mic else CamIcons.MicOff,
                        if (state.audioMode == AudioMode.MIC_NO_FOCUS) "Фон звук" else "Без звука",
                        state.audioMode == AudioMode.MIC_NO_FOCUS,
                        onToggleAudio,
                        Modifier.weight(1f)
                    )
                    QuickTile(
                        CamIcons.RingLight,
                        state.flashMode.labelRu,
                        state.flashMode != FlashMode.OFF,
                        onCycleFlash,
                        Modifier.weight(1f)
                    )
                    QuickTile(
                        CamIcons.Speed,
                        state.pipeline.shortLabel,
                        state.pipeline == RenderPipeline.DIRECT,
                        onTogglePipeline,
                        Modifier.weight(1f)
                    )
                    QuickTile(
                        CamIcons.HalDiag,
                        "HAL лог",
                        false,
                        onOpenDiagnostics,
                        Modifier.weight(1f)
                    )
                }

                // Timer row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(CamIcons.Timer, null, tint = CamColors.TextSecondary, modifier = Modifier.size(16.dp))
                    Text("Таймер", color = CamColors.TextSecondary, fontSize = 11.sp, modifier = Modifier.width(56.dp))
                    TimerOption.entries.forEach { opt ->
                        GlassOptionChip(
                            text = opt.label,
                            selected = state.timerOption == opt,
                            onClick = { onTimer(opt) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Auto-stop row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(CamIcons.AutoStop, null, tint = CamColors.TextSecondary, modifier = Modifier.size(16.dp))
                    Text("Авто-стоп", color = CamColors.TextSecondary, fontSize = 11.sp, modifier = Modifier.width(56.dp))
                    AutoStopOption.entries.forEach { opt ->
                        GlassOptionChip(
                            text = opt.label,
                            selected = state.autoStopOption == opt,
                            onClick = { onAutoStop(opt) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Ring Light fine tuning when Ring mode is active
                if (state.flashMode == FlashMode.RING || state.flashMode == FlashMode.LED_AND_RING) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Ring Light яркость", color = CamColors.TextSecondary, fontSize = 11.sp)
                            Text("${(state.ringLightBrightness * 100).toInt()}%", color = CamColors.CameraGold, fontSize = 11.sp)
                        }
                        Slider(
                            value = state.ringLightBrightness,
                            onValueChange = onRingBrightness,
                            valueRange = 0.2f..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = CamColors.CameraGold,
                                activeTrackColor = CamColors.CameraGold,
                                inactiveTrackColor = Color(0x44FFFFFF)
                            )
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Тон света (холодный ↔ тёплый)", color = CamColors.TextSecondary, fontSize = 11.sp)
                            Text("${(state.ringLightWarmth * 100).toInt()}%", color = Color(0xFFFFDFB0), fontSize = 11.sp)
                        }
                        Slider(
                            value = state.ringLightWarmth,
                            onValueChange = onRingWarmth,
                            valueRange = 0f..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = Color(0xFFFFDFB0),
                                activeTrackColor = Color(0xFFFFDFB0),
                                inactiveTrackColor = Color(0x44FFFFFF)
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickTile(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(InnerGlassRadius)
            .background(if (active) Color(0x44FFD60A) else Color(0x28FFFFFF))
            .border(
                width = 1.dp,
                color = if (active) CamColors.CameraGold.copy(alpha = 0.7f) else Color(0x22FFFFFF),
                shape = InnerGlassRadius
            )
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) CamColors.CameraGold else Color.White,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            color = if (active) CamColors.CameraGold else Color.White,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

@Composable
private fun GlassOptionChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(if (selected) CamColors.CameraGold else Color(0x26FFFFFF))
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp, horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (selected) Color(0xFF141100) else Color.White,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
fun FilterStrip(
    visible: Boolean,
    activeFilter: GlFilter,
    intensity: Float,
    isDirectMode: Boolean,
    onSelectFilter: (GlFilter) -> Unit,
    onIntensityChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically(initialOffsetY = { 24 }, animationSpec = ExpressiveSprings.offset()),
        exit = fadeOut() + slideOutVertically(targetOffsetY = { 24 }),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (activeFilter != GlFilter.ORIGINAL) {
                LiquidGlassSurface(
                    shape = CircleShape,
                    strong = true,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = if (isDirectMode) "Нужен GL" else "${(intensity * 100).toInt()}%",
                            color = if (isDirectMode) CamColors.FpsAmber else CamColors.CameraGold,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.width(56.dp),
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                        Slider(
                            value = intensity,
                            onValueChange = onIntensityChange,
                            modifier = Modifier.weight(1f),
                            colors = SliderDefaults.colors(
                                thumbColor = CamColors.CameraGold,
                                activeTrackColor = CamColors.CameraGold,
                                inactiveTrackColor = Color(0x44FFFFFF)
                            )
                        )
                    }
                }
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(GlFilter.entries) { filter ->
                    val selected = filter == activeFilter
                    LiquidGlassSurface(
                        shape = CircleShape,
                        tint = if (selected) Color(0x55FFD60A) else CamColors.GlassFillStrong,
                        borderColor = if (selected) CamColors.CameraGold else CamColors.GlassBorder,
                        modifier = Modifier.clickable { onSelectFilter(filter) }
                    ) {
                        Text(
                            text = filter.titleRu,
                            color = if (selected) CamColors.CameraGold else Color.White,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ZoomPill(
    zoomRatio: Float,
    maxZoom: Float,
    onSelectZoom: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val presets = remember(maxZoom) {
        listOf(1.0f, 1.2f, 1.5f, 2.0f).filter { it <= maxZoom + 0.05f }
    }
    LiquidGlassSurface(
        shape = CircleShape,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            presets.forEach { preset ->
                val isClose = kotlin.math.abs(zoomRatio - preset) < 0.14f
                Box(
                    modifier = Modifier
                        .size(width = 36.dp, height = 28.dp)
                        .clip(CircleShape)
                        .background(if (isClose) Color(0x40FFFFFF) else Color.Transparent)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelectZoom(preset) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    val text = if (preset == 1.0f || preset == 2.0f) "${preset.toInt()}x" else "${"%.1f".format(preset)}x"
                    Text(
                        text = text,
                        color = if (isClose) CamColors.CameraGold else Color.White,
                        fontSize = 11.sp,
                        fontWeight = if (isClose) FontWeight.Bold else FontWeight.Medium,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }
            }
        }
    }
}

@Composable
fun ShutterRow(
    state: CameraUiState,
    thumbnail: Bitmap?,
    onThumbnailClick: () -> Unit,
    onShutterClick: () -> Unit,
    onFlipClick: () -> Unit,
    modifier: Modifier = Modifier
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

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left: Latest take thumbnail (52.dp, 14.dp radius)
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(ThumbnailRadius)
                .background(Color(0xFF1A1A1E))
                .border(1.dp, CamColors.GlassBorder, ThumbnailRadius)
                .clickable(onClick = onThumbnailClick),
            contentAlignment = Alignment.Center
        ) {
            if (thumbnail != null) {
                Image(
                    bitmap = thumbnail.asImageBitmap(),
                    contentDescription = "Последний дубль",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                if (state.latestMedia?.isVideo == true) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(Color(0x88000000)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = CamIcons.Play,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            } else {
                Icon(
                    imageVector = CamIcons.Play,
                    contentDescription = "Нет записей",
                    tint = Color(0x55FFFFFF),
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // Center: Iconic 80.dp Shutter with auto-stop ring progress + morphing inner shape
        val isPhoto = state.mode == CameraMode.PHOTO
        val innerSize by animateDpAsState(
            targetValue = if (state.isRecording) 30.dp else 62.dp,
            animationSpec = ExpressiveSprings.bouncy(),
            label = "shutterSize"
        )
        val innerCorner by animateDpAsState(
            targetValue = if (state.isRecording) 8.dp else 31.dp,
            animationSpec = ExpressiveSprings.bouncy(),
            label = "shutterCorner"
        )
        val innerColor by animateColorAsState(
            targetValue = if (isPhoto) Color.White else CamColors.RecordRed,
            animationSpec = ExpressiveSprings.crisp(),
            label = "shutterColor"
        )

        Box(
            modifier = Modifier
                .size(80.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onShutterClick
                ),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeW = 4.dp.toPx()
                drawArc(
                    color = Color.White,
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
                        style = Stroke(width = strokeW + 1.5.dp.toPx(), cap = StrokeCap.Round)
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

        // Right: Flip camera (52.dp circle with 3D rotationY)
        LiquidGlassSurface(
            shape = CircleShape,
            modifier = Modifier
                .size(52.dp)
                .clickable(onClick = onFlipClick)
        ) {
            Icon(
                imageVector = CamIcons.CameraSwitch,
                contentDescription = "Переключить камеру",
                tint = Color.White,
                modifier = Modifier
                    .size(24.dp)
                    .graphicsLayer {
                        rotationY = flipRotation
                        cameraDistance = 12f * density
                    }
            )
        }
    }
}

@Composable
fun ModeSwitcherPill(
    activeMode: CameraMode,
    onSelectMode: (CameraMode) -> Unit,
    modifier: Modifier = Modifier
) {
    LiquidGlassSurface(
        shape = CircleShape,
        strong = true,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CameraMode.entries.forEach { mode ->
                val selected = mode == activeMode
                val bgColor by animateColorAsState(
                    targetValue = if (selected) Color(0x33FFD60A) else Color.Transparent,
                    animationSpec = ExpressiveSprings.crisp(),
                    label = "modeBg"
                )
                val textColor by animateColorAsState(
                    targetValue = if (selected) CamColors.CameraGold else CamColors.TextSecondary,
                    animationSpec = ExpressiveSprings.crisp(),
                    label = "modeText"
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(bgColor)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelectMode(mode) }
                        )
                        .padding(horizontal = 13.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = mode.titleRu,
                        color = textColor,
                        fontSize = 11.5.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        letterSpacing = 0.4.sp
                    )
                }
            }
        }
    }
}
