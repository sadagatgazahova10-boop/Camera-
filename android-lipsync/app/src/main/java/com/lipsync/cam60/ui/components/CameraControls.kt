package com.lipsync.cam60.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Brightness7
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.FlipCameraAndroid
import androidx.compose.material.icons.rounded.Grid3x3
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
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
import com.lipsync.cam60.model.CameraMode
import com.lipsync.cam60.model.CameraUiState
import com.lipsync.cam60.model.FlashMode
import com.lipsync.cam60.model.GlFilter
import com.lipsync.cam60.model.MusicTrackState
import com.lipsync.cam60.model.RenderPipeline
import com.lipsync.cam60.model.VideoResolution
import com.lipsync.cam60.ui.theme.CamColors
import com.lipsync.cam60.ui.theme.CamMetrics
import com.lipsync.cam60.ui.theme.CamShapes
import com.lipsync.cam60.ui.theme.ExpressiveSprings
import kotlin.math.abs
import kotlin.math.roundToInt

private val TnumStyle = TextStyle(fontFeatureSettings = "tnum")

/**
 * Clean Solid Symmetrical Top Row:
 * Exactly 4 equal-width buttons (weight 1f, height 42.dp, 16.dp side padding, 8.dp gap):
 * 1) 1080·60  2) FPS: 60  3) Внутр/Микро/Без зв.  4) МЕНЮ
 */
@Composable
fun TopCameraBar(
    state: CameraUiState,
    onQualityClick: () -> Unit,
    onDiagnosticsClick: () -> Unit,
    onAudioClick: () -> Unit,
    onMenuClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val liveFps = state.fpsMetrics.liveFps
    val fpsInt = liveFps.roundToInt()
    val fpsColor = when {
        liveFps >= 55f -> CamColors.FpsGreen
        liveFps >= 10f -> CamColors.FpsAmber
        else -> CamColors.TextSecondary
    }
    val audioIcon = when (state.audioMode) {
        AudioMode.INTERNAL -> Icons.Rounded.MusicNote
        AudioMode.MIC -> Icons.Rounded.Mic
        AudioMode.MUTE -> Icons.Rounded.VolumeOff
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TopGridButton(
            text = if (state.mode == CameraMode.PHOTO) "ФОТО" else "${state.resolution.shortLabel}·${state.targetFps}",
            active = state.showQualityMenu,
            onClick = onQualityClick,
            modifier = Modifier.weight(1f)
        )

        TopGridButton(
            text = if (fpsInt > 0) "FPS:$fpsInt" else "FPS:—",
            textColor = if (state.showDiagnostics) CamColors.CameraGold else fpsColor,
            active = state.showDiagnostics,
            onClick = onDiagnosticsClick,
            modifier = Modifier.weight(1f)
        )

        TopGridIconButton(
            icon = audioIcon,
            text = state.audioMode.shortLabel,
            active = state.showAudioPanel || state.audioMode == AudioMode.INTERNAL,
            accentColor = if (state.audioMode == AudioMode.INTERNAL && state.internalAudioReady) {
                CamColors.FpsGreen
            } else if (state.audioMode == AudioMode.MUTE) {
                CamColors.TextSecondary
            } else {
                CamColors.CameraGold
            },
            onClick = onAudioClick,
            modifier = Modifier.weight(1f)
        )

        TopGridIconButton(
            icon = Icons.Rounded.Menu,
            text = "МЕНЮ",
            active = state.showQuickSettings,
            onClick = onMenuClick,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun TopGridButton(
    text: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    textColor: Color = if (active) CamColors.CameraGold else CamColors.TextPrimary
) {
    SolidPanel(
        shape = CamShapes.Button,
        backgroundColor = if (active) CamColors.PanelActive else CamColors.PanelFill,
        borderColor = CamColors.PanelBorder,
        modifier = modifier
            .height(42.dp)
            .clickable(onClick = onClick)
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            style = TnumStyle
        )
    }
}

@Composable
private fun TopGridIconButton(
    icon: ImageVector,
    text: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = CamColors.CameraGold
) {
    val contentColor = if (active) accentColor else CamColors.TextPrimary
    SolidPanel(
        shape = CamShapes.Button,
        backgroundColor = if (active) CamColors.PanelActive else CamColors.PanelFill,
        borderColor = CamColors.PanelBorder,
        modifier = modifier
            .height(42.dp)
            .clickable(onClick = onClick)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = text,
                tint = contentColor,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = text,
                color = contentColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                style = TnumStyle
            )
        }
    }
}

/**
 * Compact recording / AE-AF / fallback status strip (fixed height 28.dp).
 */
@Composable
fun StatusBarChip(
    state: CameraUiState,
    onUnlockAeAf: () -> Unit,
    onDiagnosticsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasWarning = !state.isRecording && state.mode != CameraMode.PHOTO &&
        (state.diagnostics.sessionFallbackTo30 || (state.targetFps >= 55 && state.fpsMetrics.sampleCount >= 20 && state.fpsMetrics.liveFps in 10f..40f))

    when {
        state.isRecording -> {
            SolidPanel(
                shape = CamShapes.Button,
                backgroundColor = CamColors.RecordRed,
                borderColor = CamColors.RecordRed,
                modifier = modifier.height(28.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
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
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        style = TnumStyle
                    )
                    if (state.audioMode != AudioMode.MUTE) {
                        AudioMiniBar(level = state.audioLevel)
                    }
                }
            }
        }
        state.aeAfLocked -> {
            SolidPanel(
                shape = CamShapes.Button,
                backgroundColor = CamColors.PanelActive,
                borderColor = CamColors.CameraGold,
                modifier = modifier
                    .height(28.dp)
                    .clickable(onClick = onUnlockAeAf)
            ) {
                Text(
                    text = "AE/AF LOCK",
                    color = CamColors.CameraGold,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
            }
        }
        hasWarning -> {
            SolidPanel(
                shape = CamShapes.Button,
                backgroundColor = CamColors.PanelFill,
                borderColor = CamColors.FpsAmber,
                modifier = modifier
                    .height(28.dp)
                    .clickable(onClick = onDiagnosticsClick)
            ) {
                Text(
                    text = "30 fps • лог HAL",
                    color = CamColors.FpsAmber,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    style = TnumStyle,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun AudioMiniBar(level: Float) {
    Box(
        modifier = Modifier
            .width(34.dp)
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(Color(0x55000000))
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(level.coerceIn(0.05f, 1f))
                .background(Color.White)
        )
    }
}

/**
 * Compact symmetrical Music Track Strip (fixed height 46.dp, 16.dp side padding).
 * Left: track title (maxLines = 1, ellipsis) + "0:14 / 2:45" (tnum).
 * Right: exactly 3 identical 36.dp × 36.dp buttons (Prev, Play/Pause, Gear).
 */
@Composable
fun MusicTrackStrip(
    track: MusicTrackState,
    onSeekStart: () -> Unit,
    onTogglePlay: () -> Unit,
    onOpenAudioPanel: () -> Unit,
    modifier: Modifier = Modifier
) {
    SolidPanel(
        shape = CamShapes.Button,
        backgroundColor = CamColors.PanelFill,
        borderColor = if (track.isPlaying) CamColors.CameraGold else CamColors.PanelBorder,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(46.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 12.dp, end = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (track.hasActivePlayer) {
                        track.title.ifBlank { track.appLabel }
                    } else if (!track.hasNotificationAccess) {
                        "Нет доступа к плееру"
                    } else {
                        "Открой YouTube Music"
                    },
                    color = CamColors.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (track.hasActivePlayer) {
                        val pos = MediaAnalyzer.formatDuration(track.positionMs)
                        val dur = if (track.durationMs > 0L) MediaAnalyzer.formatDuration(track.durationMs) else "--:--"
                        "${track.appLabel} • $pos / $dur"
                    } else {
                        "Нажми ⚙ для настройки"
                    },
                    color = CamColors.TextSecondary,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    style = TnumStyle
                )
            }

            SmallSquareAction(
                icon = Icons.Rounded.SkipPrevious,
                contentDesc = "К точке старта",
                active = false,
                onClick = onSeekStart
            )
            SmallSquareAction(
                icon = if (track.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDesc = if (track.isPlaying) "Пауза" else "Играть",
                active = track.isPlaying,
                onClick = onTogglePlay
            )
            SmallSquareAction(
                icon = Icons.Rounded.Tune,
                contentDesc = "Настройки музыки",
                active = false,
                onClick = onOpenAudioPanel
            )
        }
    }
}

@Composable
private fun SmallSquareAction(
    icon: ImageVector,
    contentDesc: String,
    active: Boolean,
    onClick: () -> Unit
) {
    SolidPanel(
        shape = RoundedCornerShape(10.dp),
        backgroundColor = if (active) CamColors.PanelActive else CamColors.AmoledBlack,
        borderColor = CamColors.PanelBorder,
        modifier = Modifier
            .size(36.dp)
            .clickable(onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDesc,
            tint = if (active) CamColors.CameraGold else CamColors.TextPrimary,
            modifier = Modifier.size(17.dp)
        )
    }
}

/**
 * Symmetrical full-width Quality Card (16.dp side padding, 18.dp radius, solid #1A1A1D).
 */
@Composable
fun QualityPanel(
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
    AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
        SolidPanel(
            shape = CamShapes.Hero,
            backgroundColor = CamColors.PanelElevated,
            borderColor = CamColors.PanelBorder,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.HighQuality, null, tint = CamColors.TextSecondary, modifier = Modifier.size(18.dp))
                    GridOptionButton("1080p", resolution == VideoResolution.HD_1080, { onSelectResolution(VideoResolution.HD_1080) }, Modifier.weight(1f))
                    GridOptionButton("720p", resolution == VideoResolution.HD_720, { onSelectResolution(VideoResolution.HD_720) }, Modifier.weight(1f))
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Speed, null, tint = CamColors.TextSecondary, modifier = Modifier.size(18.dp))
                    GridOptionButton("60", targetFps == 60, { onSelectFps(60) }, Modifier.weight(1f))
                    GridOptionButton("30", targetFps == 30, { onSelectFps(30) }, Modifier.weight(1f))
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Layers, null, tint = CamColors.TextSecondary, modifier = Modifier.size(18.dp))
                    GridOptionButton("GL", pipeline == RenderPipeline.GL, { onSelectPipeline(RenderPipeline.GL) }, Modifier.weight(1f))
                    GridOptionButton("Vulkan", pipeline == RenderPipeline.VULKAN, { onSelectPipeline(RenderPipeline.VULKAN) }, Modifier.weight(1f))
                    GridOptionButton("Direct", pipeline == RenderPipeline.DIRECT, { onSelectPipeline(RenderPipeline.DIRECT) }, Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val fpsColor = if (liveFps >= 55f) CamColors.FpsGreen else CamColors.FpsAmber
                    SolidPanel(
                        shape = CamShapes.Button,
                        backgroundColor = CamColors.AmoledBlack,
                        borderColor = CamColors.PanelBorder,
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                    ) {
                        Text(
                            text = "${"%.1f".format(liveFps)} fps · hfps:$hfpsLabel",
                            color = if (liveFps > 1f) fpsColor else CamColors.TextSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip,
                            style = TnumStyle
                        )
                    }
                    SolidPanel(
                        shape = CamShapes.Button,
                        backgroundColor = CamColors.PanelActive,
                        borderColor = CamColors.PanelBorder,
                        modifier = Modifier
                            .height(38.dp)
                            .clickable(onClick = onOpenDiagnostics)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(Icons.Rounded.BugReport, null, tint = CamColors.TextPrimary, modifier = Modifier.size(15.dp))
                            Text(
                                text = "HAL",
                                color = CamColors.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Symmetrical full-width Audio & YouTube Music Sync Panel (ReVanced / RVX / stock YTM).
 */
@Composable
fun AudioMusicPanel(
    visible: Boolean,
    state: CameraUiState,
    onSelectAudioMode: (AudioMode) -> Unit,
    onOpenNotificationAccess: () -> Unit,
    onRefreshSessions: () -> Unit,
    onToggleAutoStart: () -> Unit,
    onStartOffsetChange: (Long) -> Unit,
    onRememberCurrent: () -> Unit,
    onResetStart: () -> Unit,
    onSelectSyncPreset: (Int) -> Unit,
    onAdjustSync: (Int) -> Unit,
    onDismissSilenceWarning: () -> Unit,
    modifier: Modifier = Modifier
) {
    val track = state.musicTrack
    AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
        SolidPanel(
            shape = CamShapes.Hero,
            backgroundColor = CamColors.PanelElevated,
            borderColor = CamColors.PanelBorder,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Row 1: 3 equal audio source buttons with crisp icons
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconOptionButton(Icons.Rounded.VolumeUp, "Внутр", state.audioMode == AudioMode.INTERNAL, { onSelectAudioMode(AudioMode.INTERNAL) }, Modifier.weight(1f))
                    IconOptionButton(Icons.Rounded.Mic, "Микро", state.audioMode == AudioMode.MIC, { onSelectAudioMode(AudioMode.MIC) }, Modifier.weight(1f))
                    IconOptionButton(Icons.Rounded.VolumeOff, "Выкл", state.audioMode == AudioMode.MUTE, { onSelectAudioMode(AudioMode.MUTE) }, Modifier.weight(1f))
                }

                // Live audio signal meter bar
                if (state.audioMode != AudioMode.MUTE) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (state.audioMode == AudioMode.INTERNAL) {
                                if (state.internalAudioReady) "Готов" else "Нет захвата"
                            } else "Микро",
                            color = if (state.audioMode == AudioMode.INTERNAL && state.internalAudioReady) {
                                CamColors.FpsGreen
                            } else CamColors.TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.width(82.dp)
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(CamColors.AmoledBlack)
                                .border(CamMetrics.Hairline, CamColors.PanelBorder, RoundedCornerShape(3.dp))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(state.audioLevel.coerceIn(0f, 1f))
                                    .background(if (state.audioLevel > 0.85f) CamColors.RecordRed else CamColors.FpsGreen)
                            )
                        }
                    }
                }

                if (state.audioSilenceWarning != null) {
                    SolidPanel(
                        shape = CamShapes.Button,
                        backgroundColor = Color(0xFF211A10),
                        borderColor = CamColors.FpsAmber.copy(alpha = 0.5f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onDismissSilenceWarning)
                    ) {
                        Text(
                            text = state.audioSilenceWarning,
                            color = CamColors.FpsAmber,
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }

                // Notification listener permission / player info
                if (!track.hasNotificationAccess) {
                    SolidPanel(
                        shape = CamShapes.Button,
                        backgroundColor = CamColors.PanelActive,
                        borderColor = CamColors.PanelBorder,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .clickable(onClick = onOpenNotificationAccess)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.NotificationsActive, null, tint = CamColors.CameraGold, modifier = Modifier.size(17.dp))
                            Text(
                                text = "Доступ к плееру",
                                color = CamColors.CameraGold,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                } else {
                    SolidPanel(
                        shape = CamShapes.Button,
                        backgroundColor = CamColors.AmoledBlack,
                        borderColor = CamColors.PanelBorder,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onRefreshSessions)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = if (track.isPlaying) CamColors.CameraGold else CamColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = if (track.hasActivePlayer) track.title else "Нет трека",
                                    color = CamColors.TextPrimary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (track.hasActivePlayer) {
                                    val posText = MediaAnalyzer.formatDuration(track.positionMs)
                                    val durText = if (track.durationMs > 0L) MediaAnalyzer.formatDuration(track.durationMs) else "--:--"
                                    Text(
                                        text = "${track.appLabel} · $posText / $durText",
                                        color = CamColors.TextSecondary,
                                        fontSize = 10.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = TnumStyle
                                    )
                                }
                            }
                            Icon(Icons.Rounded.Refresh, null, tint = CamColors.TextSecondary, modifier = Modifier.size(17.dp))
                        }
                    }

                    // Start offset slider
                    if (track.hasActivePlayer && track.durationMs > 0L) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Старт", color = CamColors.TextSecondary, fontSize = 11.sp)
                                Text(
                                    text = MediaAnalyzer.formatDuration(track.startOffsetMs),
                                    color = CamColors.CameraGold,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    style = TnumStyle
                                )
                            }
                            Slider(
                                value = track.startOffsetMs.toFloat().coerceIn(0f, track.durationMs.toFloat()),
                                onValueChange = { onStartOffsetChange(it.toLong()) },
                                valueRange = 0f..track.durationMs.toFloat(),
                                modifier = Modifier.height(26.dp),
                                colors = SliderDefaults.colors(
                                    thumbColor = CamColors.CameraGold,
                                    activeTrackColor = CamColors.CameraGold,
                                    inactiveTrackColor = CamColors.PanelActive
                                )
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                IconOptionButton(Icons.Rounded.BookmarkAdd, "Метка", false, onRememberCurrent, Modifier.weight(1f), heightDp = 36)
                                IconOptionButton(Icons.Rounded.SkipPrevious, "00:00", track.startOffsetMs == 0L, onResetStart, Modifier.weight(1f), heightDp = 36)
                            }
                        }
                    }

                    // Auto-start toggle
                    IconOptionButton(
                        icon = Icons.Rounded.PlayArrow,
                        text = if (track.autoStartTrack) "Авто-старт" else "Вручную",
                        selected = track.autoStartTrack,
                        onClick = onToggleAutoStart,
                        modifier = Modifier.fillMaxWidth(),
                        heightDp = 38
                    )
                }

                // Bluetooth sync offset compensation (-350..+350 ms)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Синхра BT", color = CamColors.TextSecondary, fontSize = 11.sp)
                    Text(
                        text = "${if (state.syncOffsetMs > 0) "+" else ""}${state.syncOffsetMs} мс",
                        color = CamColors.CameraGold,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TnumStyle
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0, -120, -180, -220).forEach { preset ->
                        GridOptionButton(
                            text = preset.toString(),
                            selected = state.syncOffsetMs == preset,
                            onClick = { onSelectSyncPreset(preset) },
                            modifier = Modifier.weight(1f),
                            heightDp = 34
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GridOptionButton("-10", false, { onAdjustSync(-10) }, Modifier.weight(1f), heightDp = 34)
                    SolidPanel(
                        shape = CamShapes.Button,
                        backgroundColor = CamColors.AmoledBlack,
                        borderColor = CamColors.PanelBorder,
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                    ) {
                        Text(
                            text = "${if (state.syncOffsetMs > 0) "+" else ""}${state.syncOffsetMs}",
                            color = CamColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            style = TnumStyle
                        )
                    }
                    GridOptionButton("+10", false, { onAdjustSync(10) }, Modifier.weight(1f), heightDp = 34)
                }
            }
        }
    }
}

/**
 * Symmetrical 3×3 Menu Grid (identical tiles, height = 56.dp, 16.dp side padding).
 */
@Composable
fun QuickSettingsPanel(
    visible: Boolean,
    state: CameraUiState,
    onCycleFlash: () -> Unit,
    onToggleMirror: () -> Unit,
    onToggleGrid: () -> Unit,
    onToggleLevel: () -> Unit,
    onToggleFilters: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onCycleTimer: () -> Unit,
    onCycleAutoStop: () -> Unit,
    onClose: () -> Unit,
    onRingBrightness: (Float) -> Unit,
    onRingWarmth: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
        SolidPanel(
            shape = CamShapes.Card,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Row 1
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MenuGridTile(Icons.Rounded.Brightness7, state.flashMode.labelRu, state.flashMode != FlashMode.OFF, onCycleFlash, Modifier.weight(1f))
                    MenuGridTile(Icons.Rounded.Flip, "Зеркало", state.mirrorFront, onToggleMirror, Modifier.weight(1f))
                    MenuGridTile(Icons.Rounded.Grid3x3, "Сетка", state.showGrid, onToggleGrid, Modifier.weight(1f))
                }
                // Row 2
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MenuGridTile(Icons.Rounded.ScreenRotation, "Уровень", state.showLevel, onToggleLevel, Modifier.weight(1f))
                    MenuGridTile(Icons.Rounded.Tune, "Фильтры", state.showFilterStrip, onToggleFilters, Modifier.weight(1f))
                    MenuGridTile(Icons.Rounded.BugReport, "HAL", false, onOpenDiagnostics, Modifier.weight(1f))
                }
                // Row 3
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MenuGridTile(Icons.Rounded.Timer, state.timerOption.label, state.timerOption.seconds > 0, onCycleTimer, Modifier.weight(1f))
                    MenuGridTile(Icons.Rounded.StopCircle, state.autoStopOption.label, state.autoStopOption.seconds > 0, onCycleAutoStop, Modifier.weight(1f))
                    MenuGridTile(Icons.Rounded.Close, "Закрыть", false, onClose, Modifier.weight(1f))
                }

                if (state.flashMode == FlashMode.RING || state.flashMode == FlashMode.LED_AND_RING) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Подсветка Ring", color = CamColors.TextSecondary, fontSize = 11.sp)
                            Text("${(state.ringLightBrightness * 100).roundToInt()}%", color = CamColors.CameraGold, fontSize = 11.sp, style = TnumStyle)
                        }
                        Slider(
                            value = state.ringLightBrightness,
                            onValueChange = onRingBrightness,
                            valueRange = 0.2f..1f,
                            modifier = Modifier.height(26.dp),
                            colors = SliderDefaults.colors(
                                thumbColor = CamColors.TextPrimary,
                                activeTrackColor = CamColors.CameraGold,
                                inactiveTrackColor = CamColors.PanelActive
                            )
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Тон света", color = CamColors.TextSecondary, fontSize = 11.sp)
                            Text(if (state.ringLightWarmth > 0.5f) "Тёплый" else "Нейтральный", color = Color(0xFFFFDFB0), fontSize = 11.sp)
                        }
                        Slider(
                            value = state.ringLightWarmth,
                            onValueChange = onRingWarmth,
                            valueRange = 0f..1f,
                            modifier = Modifier.height(26.dp),
                            colors = SliderDefaults.colors(
                                thumbColor = Color(0xFFFFDFB0),
                                activeTrackColor = Color(0xFFFFDFB0),
                                inactiveTrackColor = CamColors.PanelActive
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuGridTile(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    SolidPanel(
        shape = CamShapes.Button,
        backgroundColor = if (active) CamColors.PanelActive else CamColors.PanelFill,
        borderColor = CamColors.PanelBorder,
        modifier = modifier
            .height(56.dp)
            .clickable(onClick = onClick)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) CamColors.CameraGold else CamColors.TextPrimary,
                modifier = Modifier.size(19.dp)
            )
            Text(
                text = label,
                color = if (active) CamColors.CameraGold else CamColors.TextPrimary,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                style = TnumStyle
            )
        }
    }
}

@Composable
private fun IconOptionButton(
    icon: ImageVector,
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    heightDp: Int = 40
) {
    val tint = if (selected) CamColors.CameraGold else CamColors.TextPrimary
    SolidPanel(
        shape = CamShapes.Button,
        backgroundColor = if (selected) CamColors.PanelActive else CamColors.AmoledBlack,
        borderColor = CamColors.PanelBorder,
        modifier = modifier
            .height(heightDp.dp)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
            Text(
                text = text,
                color = tint,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                style = TnumStyle
            )
        }
    }
}

@Composable
private fun GridOptionButton(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    heightDp: Int = 40
) {
    SolidPanel(
        shape = CamShapes.Button,
        backgroundColor = if (selected) CamColors.PanelActive else CamColors.AmoledBlack,
        borderColor = CamColors.PanelBorder,
        modifier = modifier
            .height(heightDp.dp)
            .clickable(onClick = onClick)
    ) {
        Text(
            text = text,
            color = if (selected) CamColors.CameraGold else CamColors.TextPrimary,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            style = TnumStyle,
            modifier = Modifier.padding(horizontal = 6.dp)
        )
    }
}

/**
 * Uniform filter strip (identical width = 88.dp, height = 36.dp buttons).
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
    AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (activeFilter != GlFilter.ORIGINAL) {
                SolidPanel(
                    shape = CamShapes.Button,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .height(38.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = if (isDirectMode) "Нужен GL" else "${(intensity * 100).roundToInt()}%",
                            color = if (isDirectMode) CamColors.FpsAmber else CamColors.CameraGold,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            style = TnumStyle
                        )
                        Slider(
                            value = intensity,
                            onValueChange = onIntensityChange,
                            modifier = Modifier.weight(1f),
                            colors = SliderDefaults.colors(
                                thumbColor = CamColors.TextPrimary,
                                activeTrackColor = CamColors.CameraGold,
                                inactiveTrackColor = CamColors.PanelActive
                            )
                        )
                    }
                }
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(GlFilter.entries) { filter ->
                    val selected = filter == activeFilter
                    SolidPanel(
                        shape = CamShapes.Button,
                        backgroundColor = if (selected) CamColors.PanelActive else CamColors.PanelFill,
                        borderColor = if (selected) CamColors.CameraGold else CamColors.PanelBorder,
                        modifier = Modifier
                            .width(84.dp)
                            .height(36.dp)
                            .clickable { onSelectFilter(filter) }
                    ) {
                        Text(
                            text = filter.titleRu,
                            color = if (selected) CamColors.CameraGold else CamColors.TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip
                        )
                    }
                }
            }
        }
    }
}

/**
 * Symmetrical Zoom Row: 4 equal buttons (weight 1f, height 36.dp, 16.dp side padding).
 */
@Composable
fun ZoomRow(
    zoomRatio: Float,
    maxZoom: Float,
    onSelectZoom: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val presets = remember(maxZoom) {
        listOf(1.0f, 1.2f, 1.5f, 2.0f).filter { it <= maxZoom + 0.05f }
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        presets.forEach { preset ->
            val selected = abs(zoomRatio - preset) < 0.14f
            val label = if (preset == 1.0f || preset == 2.0f) "${preset.toInt()}x" else "${"%.1f".format(preset)}x"
            GridOptionButton(
                text = label,
                selected = selected,
                onClick = { onSelectZoom(preset) },
                modifier = Modifier.weight(1f),
                heightDp = 36
            )
        }
    }
}

/**
 * Symmetrical Shutter Row:
 * Left: 52.dp gallery | Center: 76.dp shutter (3.dp white ring + progress + red core) | Right: 52.dp flip.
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

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(84.dp)
            .padding(horizontal = 16.dp)
    ) {
        // Left: 48.dp thumbnail
        SolidPanel(
            shape = CamShapes.Button,
            backgroundColor = CamColors.PanelFill,
            borderColor = CamColors.PanelBorder,
            modifier = Modifier
                .size(48.dp)
                .align(Alignment.CenterStart)
                .clickable(onClick = onThumbnailClick)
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
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Нет записей",
                    tint = CamColors.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Center: 70.dp shutter (clean 3.dp white ring + progress + #FF3B30 core)
        val isPhoto = state.mode == CameraMode.PHOTO
        val innerSize by animateDpAsState(
            targetValue = if (state.isRecording) 26.dp else 56.dp,
            animationSpec = ExpressiveSprings.bouncy(),
            label = "shutterSize"
        )
        val innerCorner by animateDpAsState(
            targetValue = if (state.isRecording) 7.dp else 28.dp,
            animationSpec = ExpressiveSprings.bouncy(),
            label = "shutterCorner"
        )
        val innerColor = if (isPhoto) Color.White else CamColors.RecordRed

        Box(
            modifier = Modifier
                .size(70.dp)
                .align(Alignment.Center)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onShutterClick
                ),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeW = 3.dp.toPx()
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

        // Right: 48.dp flip button
        SolidPanel(
            shape = CircleShape,
            backgroundColor = CamColors.PanelFill,
            borderColor = CamColors.PanelBorder,
            modifier = Modifier
                .size(48.dp)
                .align(Alignment.CenterEnd)
                .clickable(onClick = onFlipClick)
        ) {
            Icon(
                imageVector = Icons.Rounded.FlipCameraAndroid,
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
 * Symmetrical Mode Row: 4 equal buttons (weight 1f, height 40.dp, 16.dp side padding).
 */
@Composable
fun ModeRow(
    activeMode: CameraMode,
    onSelectMode: (CameraMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CameraMode.entries.forEach { mode ->
            val selected = mode == activeMode
            SolidPanel(
                shape = CamShapes.Button,
                backgroundColor = if (selected) CamColors.PanelActive else CamColors.PanelFill,
                borderColor = if (selected) CamColors.CameraGold else CamColors.PanelBorder,
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onSelectMode(mode) }
                    )
            ) {
                Text(
                    text = mode.titleRu,
                    color = if (selected) CamColors.CameraGold else CamColors.TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip
                )
            }
        }
    }
}
