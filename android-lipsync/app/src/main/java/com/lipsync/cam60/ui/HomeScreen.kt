package com.lipsync.cam60.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.projection.MediaProjectionManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Camera
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lipsync.cam60.camera.MediaAnalyzer
import com.lipsync.cam60.model.AudioMode
import com.lipsync.cam60.model.CameraUiState
import com.lipsync.cam60.model.MediaItem
import com.lipsync.cam60.ui.components.AudioMusicPanel
import com.lipsync.cam60.ui.components.SolidPanel
import com.lipsync.cam60.ui.components.VideoPreviewDialog
import com.lipsync.cam60.ui.theme.CamColors
import com.lipsync.cam60.ui.theme.CamMetrics
import com.lipsync.cam60.ui.theme.CamShapes
import com.lipsync.cam60.vm.CameraViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val HomeTnum = TextStyle(fontFeatureSettings = "tnum")

/**
 * Minimalist Leica LUX / Halide inspired Home hub.
 * High whitespace, clear Material Rounded icons, zero cluttered text walls.
 */
@Composable
fun HomeScreen(
    state: CameraUiState,
    viewModel: CameraViewModel,
    onRequestAudioPermission: () -> Unit
) {
    val context = LocalContext.current
    var showAudioSheet by remember { mutableStateOf(false) }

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

    val track = state.musicTrack

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CamColors.AmoledBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = CamMetrics.ScreenPadding, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Minimal Header (52.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Camera,
                contentDescription = null,
                tint = CamColors.TextPrimary,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = "Cam 60",
                color = CamColors.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                style = HomeTnum
            )

            Spacer(Modifier.weight(1f))

            HeaderCircleIconButton(
                icon = Icons.Rounded.MusicNote,
                contentDesc = "Звук",
                tint = if (track.isPlaying || state.audioMode == AudioMode.INTERNAL) CamColors.CameraGold else CamColors.TextPrimary,
                onClick = {
                    viewModel.refreshMusicSessions()
                    showAudioSheet = true
                }
            )
            HeaderCircleIconButton(
                icon = Icons.Rounded.Tune,
                contentDesc = "Настройки",
                tint = CamColors.TextPrimary,
                onClick = viewModel::openHalSettings
            )
        }

        // 2. Single Clean Hero Card (112.dp, radius 20.dp)
        SolidPanel(
            shape = CamShapes.Hero,
            backgroundColor = CamColors.PanelFill,
            borderColor = CamColors.PanelBorder,
            modifier = Modifier
                .fillMaxWidth()
                .height(108.dp)
                .clickable(onClick = viewModel::openLipSync)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(CamColors.AmoledBlack)
                        .border(CamMetrics.Hairline, CamColors.PanelBorder, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Videocam,
                        contentDescription = null,
                        tint = CamColors.TextPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "Липсинг",
                        color = CamColors.TextPrimary,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                    Text(
                        text = if (track.hasActivePlayer && track.title.isNotBlank()) {
                            track.title
                        } else {
                            "1080p · 60"
                        },
                        color = CamColors.TextSecondary,
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        style = HomeTnum
                    )
                }

                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(CamColors.TextPrimary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowForward,
                        contentDescription = "Открыть",
                        tint = Color.Black,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        // 3. Clean 2x2 Mode Grid (height 96.dp, radius 16.dp)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MinimalModeCard(
                    icon = Icons.Rounded.Videocam,
                    title = "Видео",
                    value = "1080 · 60",
                    onClick = viewModel::openVideo60,
                    modifier = Modifier.weight(1f)
                )
                MinimalModeCard(
                    icon = Icons.Rounded.SlowMotionVideo,
                    title = "Слоумо",
                    value = "720 · 120",
                    onClick = viewModel::openSlowMo120,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MinimalModeCard(
                    icon = Icons.Rounded.PhotoCamera,
                    title = "Фото",
                    value = "50 MP",
                    onClick = viewModel::openPhoto50Mp,
                    modifier = Modifier.weight(1f)
                )
                MinimalModeCard(
                    icon = Icons.Rounded.Tune,
                    title = "Про Фото",
                    value = "ISO · 50MP",
                    onClick = viewModel::openProPhoto,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 4. Compact YouTube Music Strip (or quiet 1-line connect button)
        if (track.hasActivePlayer) {
            SolidPanel(
                shape = CamShapes.Card,
                backgroundColor = CamColors.PanelFill,
                borderColor = CamColors.PanelBorder,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 14.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = if (track.isPlaying) CamColors.CameraGold else CamColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = track.title.ifBlank { track.appLabel },
                        color = CamColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    StripIconBtn(
                        icon = Icons.Rounded.SkipPrevious,
                        contentDesc = "Старт",
                        tint = CamColors.TextPrimary,
                        onClick = viewModel::seekMusicToStart
                    )
                    StripIconBtn(
                        icon = if (track.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDesc = if (track.isPlaying) "Пауза" else "Играть",
                        tint = if (track.isPlaying) CamColors.CameraGold else CamColors.TextPrimary,
                        onClick = viewModel::toggleMusicPlayPause
                    )
                    StripIconBtn(
                        icon = Icons.Rounded.GraphicEq,
                        contentDesc = "Звук",
                        tint = if (state.audioMode == AudioMode.INTERNAL) CamColors.CameraGold else CamColors.TextPrimary,
                        onClick = {
                            viewModel.refreshMusicSessions()
                            showAudioSheet = true
                        }
                    )
                }
            }
        } else {
            SolidPanel(
                shape = CamShapes.Card,
                backgroundColor = CamColors.PanelFill,
                borderColor = CamColors.PanelBorder,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clickable {
                        if (!track.hasNotificationAccess) openNotifSettings() else showAudioSheet = true
                    }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LibraryMusic,
                        contentDescription = null,
                        tint = CamColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Подключить плеер",
                        color = CamColors.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = CamColors.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // 5. Recent Takes (3 clean 9:16 thumbnails in a row, tiny badge bottom-left only)
        val recentTop3 = state.recentMedia.take(3)
        if (recentTop3.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                for (i in 0 until 3) {
                    val item = recentTop3.getOrNull(i)
                    if (item != null) {
                        MinimalRecentThumb(
                            item = item,
                            onClick = { viewModel.openPreview(item) },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
    }

    // Compact modal Audio / YouTube Music / BT offset sheet
    if (showAudioSheet) {
        Dialog(
            onDismissRequest = { showAudioSheet = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99000000))
                    .clickable { showAudioSheet = false },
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
                            if (!state.hasAudioPermission && mode != AudioMode.MUTE) {
                                onRequestAudioPermission()
                            } else {
                                viewModel.selectAudioMode(mode, requestInternalAudio)
                            }
                        },
                        onOpenNotificationAccess = openNotifSettings,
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

    val previewItem = state.selectedPreviewMedia
    if (state.showPreviewDialog && previewItem != null) {
        VideoPreviewDialog(
            item = previewItem,
            onDismiss = viewModel::closePreview,
            onDelete = viewModel::deleteSelectedMedia
        )
    }
}

@Composable
private fun HeaderCircleIconButton(
    icon: ImageVector,
    contentDesc: String,
    tint: Color,
    onClick: () -> Unit
) {
    SolidPanel(
        shape = CircleShape,
        backgroundColor = CamColors.PanelFill,
        borderColor = CamColors.PanelBorder,
        modifier = Modifier
            .size(40.dp)
            .clickable(onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDesc,
            tint = tint,
            modifier = Modifier.size(19.dp)
        )
    }
}

@Composable
private fun MinimalModeCard(
    icon: ImageVector,
    title: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    SolidPanel(
        shape = CamShapes.Card,
        backgroundColor = CamColors.PanelFill,
        borderColor = CamColors.PanelBorder,
        modifier = modifier
            .height(92.dp)
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = CamColors.TextPrimary,
                modifier = Modifier.size(25.dp)
            )
            Text(
                text = title,
                color = CamColors.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                color = CamColors.TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                style = HomeTnum
            )
        }
    }
}

@Composable
private fun StripIconBtn(
    icon: ImageVector,
    contentDesc: String,
    tint: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(CamColors.AmoledBlack)
            .border(CamMetrics.Hairline, CamColors.PanelBorder, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDesc,
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun MinimalRecentThumb(
    item: MediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var thumb by remember(item.uri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(item.uri) {
        thumb = withContext(Dispatchers.IO) {
            MediaAnalyzer.loadThumbnail(context, item.uri, item.isVideo)
        }
    }

    Box(
        modifier = modifier
            .aspectRatio(9f / 16f)
            .clip(RoundedCornerShape(12.dp))
            .background(CamColors.PanelFill)
            .border(CamMetrics.Hairline, CamColors.PanelBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        val bmp = thumb
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        val badgeText = when {
            !item.isVideo -> "RAW"
            item.measuredFps >= 50f -> "${item.measuredFps.toInt()}"
            item.durationMs > 0L -> MediaAnalyzer.formatDuration(item.durationMs)
            else -> "60"
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(6.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xB8000000))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Text(
                text = badgeText,
                color = CamColors.TextPrimary,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                style = HomeTnum
            )
        }
    }
}
