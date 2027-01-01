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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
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
import kotlin.math.abs
import kotlin.math.roundToInt

private val TnumStyle = TextStyle(fontFeatureSettings = "tnum", letterSpacing = 0.2.sp)

/**
 * Clean single-line 36.dp top bar (iOS 26 Camera aesthetic).
 * Left: compact "1080·60" pill with tiny live fps dot + rounded fps integer (NO yellow border!).
 * Center: recording pill while recording, EMPTY when idle (or tiny "30 fps • лог" chip on fallback).
 * Right: three 34.dp circular glass buttons — Mic, Flash, 6-dots menu.
 */
@Composable
fun TopCameraBar(
    state: CameraUiState,
    onQualityClick: () -> Unit,
    onMicClick: () -> Unit,
    onFlashClick: () -> Unit,
    onMenuClick: () -> Unit,
    onDiagnosticsClick: () -> Unit,
    onUnlockAeAf: () -> Unit,
    modifier: Modifier = Modifier
) {
    val liveFps = state.fpsMetrics.liveFps
    val fpsDotColor by animateColorAsState(
        targetValue = when {
            liveFps >= 55f -> CamColors.FpsGreen
            liveFps >= 10f -> CamColors.FpsAmber
            else -> Color(0x66FFFFFF)
        },
        label = "fpsDot"
    )
    val fpsInt = liveFps.roundToInt()
    val hasWarning = !state.isRecording && state.mode != CameraMode.PHOTO &&
        (state.diagnostics.sessionFallbackTo30 || (state.targetFps >= 55 && state.fpsMetrics.sampleCount >= 20 && liveFps in 10f..40f))

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left: compact 32.dp quality pill "1080·60 • 60"
        LiquidGlassSurface(
            shape = CircleShape,
            borderColor = CamColors.GlassBorder,
            modifier = Modifier
                .height(32.dp)
                .clickable(onClick = onQualityClick)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (state.mode == CameraMode.PHOTO) "ФОТО" else "${state.resolution.shortLabel}·${state.targetFps}",
                    color = CamColors.TextPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    style = TnumStyle
                )
                if (state.mode != CameraMode.PHOTO) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(fpsDotColor)
                    )
                    if (fpsInt > 0) {
                        Text(
                            text = fpsInt.toString(),
                            color = CamColors.TextPrimary.copy(alpha = 0.85f),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            style = TnumStyle
                        )
                    }
                }
            }
        }

        // Center: Recording timer OR empty (tiny fallback/lock chip only when needed)
        AnimatedContent(
            targetState = Triple(state.isRecording, state.aeAfLocked, hasWarning),
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "centerStatus"
        ) { (recording, locked, warning) ->
            when {
                recording -> {
                    LiquidGlassSurface(
                        shape = CircleShape,
                        tint = CamColors.RecordRed,
                        borderColor = Color(0x33FFFFFF),
                        blurRadiusPx = 0f,
                        modifier = Modifier.height(28.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(Color.White)
                            )
                            Text(
                                text = MediaAnalyzer.formatDuration(state.recordingElapsedMs),
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                style = TnumStyle
                            )
                        }
                    }
                }
                locked -> {
                    LiquidGlassSurface(
                        shape = CircleShape,
                        tint = CamColors.GlassActivePill,
                        borderColor = CamColors.GlassBorder,
                        modifier = Modifier
                            .height(26.dp)
                            .clickable(onClick = onUnlockAeAf)
                    ) {
                        Text(
                            text = "AE/AF",
                            color = CamColors.CameraGold,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 10.dp)
                        )
                    }
                }
                warning -> {
                    LiquidGlassSurface(
                        shape = CircleShape,
                        tint = CamColors.GlassFill,
                        borderColor = CamColors.GlassBorderSoft,
                        modifier = Modifier
                            .height(26.dp)
                            .clickable(onClick = onDiagnosticsClick)
                    ) {
                        Text(
                            text = "30 fps • лог",
                            color = CamColors.FpsAmber,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            style = TnumStyle,
                            modifier = Modifier.padding(horizontal = 10.dp)
                        )
                    }
                }
                else -> {
                    Box(Modifier.size(1.dp))
                }
            }
        }

        // Right: 3 airy 34.dp circular glass buttons — Mic, Flash, 6-dots menu
        Row(
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val micOn = state.audioMode == AudioMode.MIC_NO_FOCUS && state.hasAudioPermission
            LiquidGlassSurface(
                shape = CircleShape,
                tint = if (micOn) CamColors.GlassFill else Color(0x55221818),
                borderColor = CamColors.GlassBorder,
                modifier = Modifier
                    .size(34.dp)
                    .clickable(onClick = onMicClick)
            ) {
                Icon(
                    imageVector = if (micOn) CamIcons.Mic else CamIcons.MicOff,
                    contentDescription = "Микрофон",
                    tint = if (micOn) CamColors.TextPrimary else CamColors.TextInactive,
                    modifier = Modifier.size(16.dp)
                )
            }

            val flashActive = state.flashMode != FlashMode.OFF
            val flashIcon = when (state.flashMode) {
                FlashMode.OFF -> CamIcons.FlashOff
                FlashMode.LED -> CamIcons.FlashOn
                FlashMode.RING -> CamIcons.RingLight
                FlashMode.LED_AND_RING -> CamIcons.FlashAuto
            }
            LiquidGlassSurface(
                shape = CircleShape,
                tint = if (flashActive) CamColors.GlassActivePill else CamColors.GlassFill,
                borderColor = CamColors.GlassBorder,
                modifier = Modifier
                    .size(34.dp)
                    .clickable(onClick = onFlashClick)
            ) {
                Icon(
                    imageVector = flashIcon,
                    contentDescription = "Вспышка",
                    tint = if (flashActive) CamColors.CameraGold else CamColors.TextPrimary,
                    modifier = Modifier.size(16.dp)
                )
            }

            LiquidGlassSurface(
                shape = CircleShape,
                tint = if (state.showQuickSettings) CamColors.GlassActivePill else CamColors.GlassFill,
                borderColor = CamColors.GlassBorder,
                modifier = Modifier
                    .size(34.dp)
                    .clickable(onClick = onMenuClick)
            ) {
                SixDotsIcon(tint = if (state.showQuickSettings) CamColors.CameraGold else CamColors.TextPrimary)
            }
        }
    }
}

@Composable
private fun SixDotsIcon(tint: Color) {
    Canvas(modifier = Modifier.size(16.dp)) {
        val r = 1.6.dp.toPx()
        val gapX = 5.0.dp.toPx()
        val gapY = 4.6.dp.toPx()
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

/**
 * Compact 236.dp top-left Liquid Glass popover under "1080·60".
 * Short crisp segmented labels (1080p | 720p, 60 fps | 30 fps, GL | Direct) — zero truncation!
 */
@Composable
fun QualityPopover(
    visible: Boolean,
    resolution: VideoResolution,
    targetFps: Int,
    liveFps: Float,
    hfpsLabel: String,
    pipeline: RenderPipeline,
    onSelectResolution: (VideoResolution) -> Unit,
    onSelectFps: (Int) -> Unit,
    onSelectPipeline: (RenderPipeline) -> Unit,
    onOpenDiagnostics: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically(initialOffsetY = { -10 }, animationSpec = ExpressiveSprings.offset()),
        exit = fadeOut() + slideOutVertically(targetOffsetY = { -10 }),
        modifier = modifier
    ) {
        LiquidGlassSurface(
            shape = PopoverRadius,
            isMenu = true,
            modifier = Modifier
                .padding(start = 18.dp)
                .width(236.dp)
        ) {
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SegmentedPair(
                    left = "1080p",
                    right = "720p",
                    leftSelected = resolution == VideoResolution.HD_1080,
                    onSelectLeft = { onSelectResolution(VideoResolution.HD_1080) },
                    onSelectRight = { onSelectResolution(VideoResolution.HD_720) }
                )

                SegmentedPair(
                    left = "60 fps",
                    right = "30 fps",
                    leftSelected = targetFps == 60,
                    onSelectLeft = { onSelectFps(60) },
                    onSelectRight = { onSelectFps(30) }
                )

                SegmentedPair(
                    left = "GL",
                    right = "Direct",
                    leftSelected = pipeline == RenderPipeline.GL,
                    onSelectLeft = { onSelectPipeline(RenderPipeline.GL) },
                    onSelectRight = { onSelectPipeline(RenderPipeline.DIRECT) }
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val fpsColor = if (liveFps >= 55f) CamColors.FpsGreen else CamColors.FpsAmber
                    Text(
                        text = if (liveFps > 1f) "Факт: ${"%.1f".format(liveFps)} fps • hfps: $hfpsLabel" else "hfps: $hfpsLabel",
                        color = if (liveFps > 1f) fpsColor else CamColors.TextInactive,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        style = TnumStyle
                    )
                    Text(
                        text = "Лог HAL ›",
                        color = CamColors.TextPrimary.copy(alpha = 0.85f),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        modifier = Modifier.clickable(onClick = onOpenDiagnostics)
                    )
                }
            }
        }
    }
}

@Composable
private fun SegmentedPair(
    left: String,
    right: String,
    leftSelected: Boolean,
    onSelectLeft: () -> Unit,
    onSelectRight: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(32.dp)
            .clip(CircleShape)
            .background(Color(0x18FFFFFF))
            .border(0.5.dp, CamColors.GlassBorderSoft, CircleShape)
            .padding(2.dp)
    ) {
        SegmentCell(left, leftSelected, onSelectLeft, Modifier.weight(1f))
        SegmentCell(right, !leftSelected, onSelectRight, Modifier.weight(1f))
    }
}

@Composable
private fun SegmentCell(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg by animateColorAsState(
        targetValue = if (selected) CamColors.GlassActivePill else Color.Transparent,
        animationSpec = ExpressiveSprings.crisp(),
        label = "segBg"
    )
    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(CircleShape)
            .background(bg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (selected) CamColors.CameraGold else CamColors.TextInactive,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            style = TnumStyle
        )
    }
}

/**
 * Refined airy Quick Settings panel (zero solid yellow blocks, hairline glass tiles).
 */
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
    onCycleFlash: () -> Unit,
    onRingBrightness: (Float) -> Unit,
    onRingWarmth: (Float) -> Unit,
    onOpenDiagnostics: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically(initialOffsetY = { -12 }, animationSpec = ExpressiveSprings.offset()),
        exit = fadeOut() + slideOutVertically(targetOffsetY = { -12 }),
        modifier = modifier
    ) {
        LiquidGlassSurface(
            shape = PopoverRadius,
            isMenu = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    QuickTile(CamIcons.Sparkle, "Фильтры", state.showFilterStrip || state.activeFilter != GlFilter.ORIGINAL, onToggleFilters, Modifier.weight(1f))
                    QuickTile(CamIcons.Flip, "Зеркало", state.mirrorFront, onToggleMirror, Modifier.weight(1f))
                    QuickTile(CamIcons.Grid, "Сетка", state.showGrid, onToggleGrid, Modifier.weight(1f))
                    QuickTile(CamIcons.Level, "Уровень", state.showLevel, onToggleLevel, Modifier.weight(1f))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    QuickTile(CamIcons.RingLight, state.flashMode.labelRu, state.flashMode != FlashMode.OFF, onCycleFlash, Modifier.weight(1f))
                    QuickTile(CamIcons.HalDiag, "HAL лог", false, onOpenDiagnostics, Modifier.weight(1f))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Таймер", color = CamColors.TextInactive, fontSize = 11.5.sp, modifier = Modifier.width(64.dp), maxLines = 1)
                    TimerOption.entries.forEach { opt ->
                        GlassOptionChip(opt.label, state.timerOption == opt, { onTimer(opt) }, Modifier.weight(1f))
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Авто-стоп", color = CamColors.TextInactive, fontSize = 11.5.sp, modifier = Modifier.width(64.dp), maxLines = 1)
                    AutoStopOption.entries.forEach { opt ->
                        GlassOptionChip(opt.label, state.autoStopOption == opt, { onAutoStop(opt) }, Modifier.weight(1f))
                    }
                }

                if (state.flashMode == FlashMode.RING || state.flashMode == FlashMode.LED_AND_RING) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Подсветка", color = CamColors.TextInactive, fontSize = 11.sp)
                            Text("${(state.ringLightBrightness * 100).roundToInt()}%", color = CamColors.CameraGold, fontSize = 11.sp, style = TnumStyle)
                        }
                        Slider(
                            value = state.ringLightBrightness,
                            onValueChange = onRingBrightness,
                            valueRange = 0.2f..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = CamColors.TextPrimary,
                                activeTrackColor = CamColors.CameraGold,
                                inactiveTrackColor = Color(0x33FFFFFF)
                            )
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Тон света", color = CamColors.TextInactive, fontSize = 11.sp)
                            Text(if (state.ringLightWarmth > 0.5f) "Тёплый" else "Нейтральный", color = Color(0xFFFFDFB0), fontSize = 11.sp)
                        }
                        Slider(
                            value = state.ringLightWarmth,
                            onValueChange = onRingWarmth,
                            valueRange = 0f..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = Color(0xFFFFDFB0),
                                activeTrackColor = Color(0xFFFFDFB0),
                                inactiveTrackColor = Color(0x33FFFFFF)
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
            .clip(InnerControlRadius)
            .background(if (active) CamColors.GlassActivePill else Color(0x14FFFFFF))
            .border(0.5.dp, CamColors.GlassBorderSoft, InnerControlRadius)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) CamColors.CameraGold else CamColors.TextPrimary,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            color = if (active) CamColors.CameraGold else CamColors.TextPrimary,
            fontSize = 10.5.sp,
            maxLines = 1,
            fontWeight = FontWeight.Medium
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
            .height(28.dp)
            .clip(CircleShape)
            .background(if (selected) CamColors.GlassActivePill else Color(0x14FFFFFF))
            .border(0.5.dp, if (selected) Color(0x40FFFFFF) else CamColors.GlassBorderSoft, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (selected) CamColors.CameraGold else CamColors.TextInactive,
            fontSize = 11.sp,
            maxLines = 1,
            fontWeight = FontWeight.Medium,
            style = TnumStyle
        )
    }
}

/**
 * Slim filter chips with smooth horizontal edge fade (hidden by default!).
 */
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
        enter = fadeIn() + slideInVertically(initialOffsetY = { 16 }, animationSpec = ExpressiveSprings.offset()),
        exit = fadeOut() + slideOutVertically(targetOffsetY = { 16 }),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (activeFilter != GlFilter.ORIGINAL) {
                LiquidGlassSurface(
                    shape = CircleShape,
                    isMenu = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = if (isDirectMode) "Нужен GL" else "${(intensity * 100).roundToInt()}%",
                            color = if (isDirectMode) CamColors.FpsAmber else CamColors.CameraGold,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            style = TnumStyle
                        )
                        Slider(
                            value = intensity,
                            onValueChange = onIntensityChange,
                            modifier = Modifier.weight(1f),
                            colors = SliderDefaults.colors(
                                thumbColor = CamColors.TextPrimary,
                                activeTrackColor = CamColors.CameraGold,
                                inactiveTrackColor = Color(0x33FFFFFF)
                            )
                        )
                    }
                }
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 22.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.horizontalGradient(
                                0.0f to Color.Transparent,
                                0.06f to Color.Black,
                                0.94f to Color.Black,
                                1.0f to Color.Transparent
                            ),
                            blendMode = BlendMode.DstIn
                        )
                    }
            ) {
                items(GlFilter.entries) { filter ->
                    val selected = filter == activeFilter
                    LiquidGlassSurface(
                        shape = CircleShape,
                        tint = if (selected) Color(0x30FFFFFF) else CamColors.GlassFill,
                        borderColor = if (selected) Color(0x55FFFFFF) else CamColors.GlassBorderSoft,
                        blurRadiusPx = 8f,
                        modifier = Modifier
                            .height(30.dp)
                            .clickable { onSelectFilter(filter) }
                    ) {
                        Text(
                            text = filter.titleRu,
                            color = if (selected) CamColors.CameraGold else CamColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Miniature 28.dp zoom capsule ("1x  1.2  1.5  2x").
 */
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
        borderColor = CamColors.GlassBorderSoft,
        modifier = modifier.height(28.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            presets.forEach { preset ->
                val isClose = abs(zoomRatio - preset) < 0.14f
                Box(
                    modifier = Modifier
                        .size(width = 32.dp, height = 22.dp)
                        .clip(CircleShape)
                        .background(if (isClose) CamColors.GlassActivePill else Color.Transparent)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelectZoom(preset) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    val text = if (preset == 1.0f || preset == 2.0f) "${preset.toInt()}x" else "${"%.1f".format(preset)}"
                    Text(
                        text = text,
                        color = if (isClose) CamColors.CameraGold else CamColors.TextInactive,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        style = TnumStyle
                    )
                }
            }
        }
    }
}

/**
 * Classic refined iPhone shutter row:
 * 44.dp thumbnail | 74.dp shutter (2.5.dp ring, 4.dp gap, 60.dp red core -> 26.dp stop) | 44.dp flip
 */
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
        // Left: 44.dp thumbnail (12.dp radius, 0.5.dp hairline)
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(ThumbnailRadius)
                .background(Color(0xFF141416))
                .border(0.5.dp, CamColors.GlassBorder, ThumbnailRadius)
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
            } else {
                Icon(
                    imageVector = CamIcons.Play,
                    contentDescription = "Нет записей",
                    tint = Color(0x44FFFFFF),
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Center: 74.dp shutter (2.5.dp outer ring, 4.dp air gap, 60.dp circle -> 26.dp/7.dp square)
        val isPhoto = state.mode == CameraMode.PHOTO
        val innerSize by animateDpAsState(
            targetValue = if (state.isRecording) 26.dp else 60.dp,
            animationSpec = ExpressiveSprings.bouncy(),
            label = "shutterSize"
        )
        val innerCorner by animateDpAsState(
            targetValue = if (state.isRecording) 7.dp else 30.dp,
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
                .size(74.dp)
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
                    color = Color(0xE6FFFFFF),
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

        // Right: 44.dp flip button (20.dp thin icon)
        LiquidGlassSurface(
            shape = CircleShape,
            borderColor = CamColors.GlassBorder,
            modifier = Modifier
                .size(44.dp)
                .clickable(onClick = onFlipClick)
        ) {
            Icon(
                imageVector = CamIcons.CameraSwitch,
                contentDescription = "Переключить камеру",
                tint = CamColors.TextPrimary,
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer {
                        rotationY = flipRotation
                        cameraDistance = 12f * density
                    }
            )
        }
    }
}

/**
 * Feather-light 32.dp mode switcher strip (pure #FFD60A text + subtle 0x1FFFFFFF oval).
 */
@Composable
fun ModeSwitcherPill(
    activeMode: CameraMode,
    onSelectMode: (CameraMode) -> Unit,
    modifier: Modifier = Modifier
) {
    LiquidGlassSurface(
        shape = CircleShape,
        tint = CamColors.GlassFillSubtle,
        borderColor = CamColors.GlassBorderSoft,
        modifier = modifier.height(32.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 3.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CameraMode.entries.forEach { mode ->
                val selected = mode == activeMode
                val bgColor by animateColorAsState(
                    targetValue = if (selected) CamColors.GlassModePill else Color.Transparent,
                    animationSpec = ExpressiveSprings.crisp(),
                    label = "modeBg"
                )
                val textColor by animateColorAsState(
                    targetValue = if (selected) CamColors.CameraGold else CamColors.TextInactive,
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
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = mode.titleRu,
                        color = textColor,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.6.sp,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
