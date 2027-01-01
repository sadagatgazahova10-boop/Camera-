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
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import com.lipsync.cam60.camera.MediaAnalyzer
import com.lipsync.cam60.model.AudioMode
import com.lipsync.cam60.model.CameraUiState
import com.lipsync.cam60.model.MediaItem
import com.lipsync.cam60.ui.components.CamIcons
import com.lipsync.cam60.ui.components.SolidPanel
import com.lipsync.cam60.ui.components.VideoPreviewDialog
import com.lipsync.cam60.ui.theme.CamColors
import com.lipsync.cam60.ui.theme.CamShapes
import com.lipsync.cam60.vm.CameraViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val HomeTnum = TextStyle(fontFeatureSettings = "tnum")

@Composable
fun HomeScreen(
    state: CameraUiState,
    viewModel: CameraViewModel,
    onRequestAudioPermission: () -> Unit
) {
    val context = LocalContext.current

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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CamColors.AmoledBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Compact Header (48.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "LipSync 60",
                color = CamColors.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false
            )

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(CamColors.PanelFill)
                    .border(1.dp, CamColors.PanelBorder, RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "CLA6 • 60 fps",
                    color = CamColors.FpsGreen,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    style = HomeTnum
                )
            }

            Spacer(Modifier.weight(1f))

            SolidPanel(
                shape = CamShapes.Button,
                backgroundColor = CamColors.PanelFill,
                borderColor = CamColors.PanelBorder,
                modifier = Modifier
                    .size(40.dp)
                    .clickable(onClick = viewModel::openHalSettings)
            ) {
                Icon(
                    imageVector = CamIcons.Settings,
                    contentDescription = "Настройки HAL",
                    tint = CamColors.TextPrimary,
                    modifier = Modifier.size(19.dp)
                )
            }
        }

        // 2. Main Hero Card: Открыть Липсинг
        val cfg = state.halConfig
        val presetSubtitle = buildString {
            append(if (state.isFrontCamera) "Фронт" else "Тыл")
            append(" 1080p • 60 fps")
            append(if (cfg.nr3dOff) " • 3DNR Выкл" else " • 3DNR Вкл")
            append(if (cfg.eyeDetection) " • AF глаза" else "")
        }

        SolidPanel(
            shape = CamShapes.Card,
            backgroundColor = CamColors.PanelFill,
            borderColor = CamColors.PanelBorder,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = viewModel::openLipSync)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Открыть Липсинг",
                        color = CamColors.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                    Text(
                        text = presetSubtitle,
                        color = CamColors.TextSecondary,
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        style = HomeTnum
                    )
                }

                SolidPanel(
                    shape = CamShapes.Button,
                    backgroundColor = CamColors.PanelActive,
                    borderColor = CamColors.CameraGold,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clickable(onClick = viewModel::openLipSync)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = CamIcons.Videocam,
                            contentDescription = null,
                            tint = CamColors.CameraGold,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Начать съёмку",
                            color = CamColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        // 3. Music Track Card (YouTube Music / ReVanced / RVX)
        val track = state.musicTrack
        SolidPanel(
            shape = CamShapes.Card,
            backgroundColor = CamColors.PanelFill,
            borderColor = CamColors.PanelBorder,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = CamIcons.MusicNote,
                        contentDescription = null,
                        tint = if (track.isPlaying) CamColors.CameraGold else CamColors.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Музыка и синхронизация",
                        color = CamColors.TextPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        softWrap = false
                    )
                    if (track.hasActivePlayer) {
                        Text(
                            text = track.appLabel,
                            color = CamColors.CameraGold,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                if (!track.hasNotificationAccess) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SolidPanel(
                            shape = CamShapes.Button,
                            backgroundColor = CamColors.PanelActive,
                            borderColor = CamColors.PanelBorder,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(40.dp)
                                .clickable(onClick = openNotifSettings)
                        ) {
                            Text(
                                text = "Доступ к плееру",
                                color = CamColors.CameraGold,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Text(
                            text = "Если Android запретил доступ: Настройки → Приложения → ⋮ → Разрешить ограниченные настройки",
                            color = CamColors.TextSecondary,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CamShapes.Button)
                            .background(CamColors.AmoledBlack)
                            .border(1.dp, CamColors.PanelBorder, CamShapes.Button)
                            .clickable(onClick = viewModel::refreshMusicSessions)
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (track.hasActivePlayer) track.title else "Нет активного трека",
                                color = CamColors.TextPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (track.hasActivePlayer) {
                                    val pos = MediaAnalyzer.formatDuration(track.positionMs)
                                    val dur = if (track.durationMs > 0L) MediaAnalyzer.formatDuration(track.durationMs) else "--:--"
                                    "${track.artist.ifBlank { track.appLabel }} • $pos / $dur"
                                } else {
                                    "Включите YTM / ReVanced / RVX и нажмите сюда"
                                },
                                color = CamColors.TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                style = HomeTnum
                            )
                        }
                        if (track.hasActivePlayer) {
                            SolidPanel(
                                shape = RoundedCornerShape(10.dp),
                                backgroundColor = CamColors.PanelActive,
                                borderColor = CamColors.PanelBorder,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clickable(onClick = viewModel::toggleMusicPlayPause)
                            ) {
                                Icon(
                                    imageVector = if (track.isPlaying) CamIcons.Pause else CamIcons.Play,
                                    contentDescription = if (track.isPlaying) "Пауза" else "Играть",
                                    tint = CamColors.TextPrimary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }

                // 3 equal audio source buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(AudioMode.INTERNAL, AudioMode.MIC, AudioMode.MUTE).forEach { mode ->
                        val selected = state.audioMode == mode
                        HomeSegmentButton(
                            text = mode.shortLabel,
                            selected = selected,
                            onClick = {
                                if (!state.hasAudioPermission && mode != AudioMode.MUTE) {
                                    onRequestAudioPermission()
                                } else {
                                    viewModel.selectAudioMode(mode, requestInternalAudio)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // 4 equal BT sync offset buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Сдвиг Bluetooth",
                        color = CamColors.TextSecondary,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                    Text(
                        text = "${if (state.syncOffsetMs > 0) "+" else ""}${state.syncOffsetMs} мс",
                        color = CamColors.TextPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        style = HomeTnum
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(0, -120, -180, -220).forEach { ms ->
                        HomeSegmentButton(
                            text = if (ms == 0) "0 мс" else "$ms",
                            selected = state.syncOffsetMs == ms,
                            onClick = { viewModel.setSyncOffsetMs(ms) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // 4. Symmetrical 2x2 Mode Grid
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ModeGridCard(
                    icon = CamIcons.Videocam,
                    title = "Видео 60",
                    subtitle = "1080p • 60 fps",
                    onClick = viewModel::openVideo60,
                    modifier = Modifier.weight(1f)
                )
                ModeGridCard(
                    icon = CamIcons.Speed,
                    title = "Слоумо 120",
                    subtitle = "720p • smvrMode",
                    onClick = viewModel::openSlowMo120,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ModeGridCard(
                    icon = CamIcons.CameraPhoto,
                    title = "Фото 50 Мп",
                    subtitle = "Remosaic • D0/D1",
                    onClick = viewModel::openPhoto50Mp,
                    modifier = Modifier.weight(1f)
                )
                ModeGridCard(
                    icon = CamIcons.Sliders,
                    title = "Настройки HAL",
                    subtitle = "Ключи CLA6",
                    onClick = viewModel::openHalSettings,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 5. Quick Toggles for LipSync (2x3 uniform grid)
        Text(
            text = "Быстрые переключатели для липсинга",
            color = CamColors.TextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(top = 2.dp),
            maxLines = 1,
            softWrap = false
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickToggleTile(
                    icon = CamIcons.Sharpness,
                    title = "Без мыла",
                    value = if (cfg.nr3dOff) "3DNR Off" else "3DNR On",
                    active = cfg.nr3dOff,
                    onClick = viewModel::toggleQuick3dnr,
                    modifier = Modifier.weight(1f)
                )
                QuickToggleTile(
                    icon = CamIcons.Eye,
                    title = "Фокус по глазам",
                    value = if (cfg.eyeDetection) "Вкл" else "Выкл",
                    active = cfg.eyeDetection,
                    onClick = viewModel::toggleQuickEyeFocus,
                    modifier = Modifier.weight(1f)
                )
                QuickToggleTile(
                    icon = CamIcons.RingLight,
                    title = "Свет фронталки",
                    value = "Ур. ${cfg.lightPresetLabel()}",
                    active = cfg.flashLuminanceValue > 0 || cfg.torchDutyPercent > 0,
                    onClick = viewModel::cycleQuickFrontLight,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickToggleTile(
                    icon = CamIcons.Flip,
                    title = "Зеркало",
                    value = if (state.mirrorFront) "Вкл" else "Выкл",
                    active = state.mirrorFront,
                    onClick = viewModel::toggleMirrorFront,
                    modifier = Modifier.weight(1f)
                )
                QuickToggleTile(
                    icon = CamIcons.MusicNote,
                    title = "Авто-старт YTM",
                    value = if (track.autoStartTrack) "Вкл" else "Выкл",
                    active = track.autoStartTrack,
                    onClick = viewModel::toggleAutoStartTrack,
                    modifier = Modifier.weight(1f)
                )
                QuickToggleTile(
                    icon = CamIcons.HalDiag,
                    title = "Телеметрия ISP",
                    value = if (cfg.showIspTelemetry) "Вкл" else "Выкл",
                    active = cfg.showIspTelemetry,
                    onClick = viewModel::toggleIspTelemetry,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 6. Recent Takes (DCIM/LipSyncCam/)
        if (state.recentMedia.isNotEmpty()) {
            Text(
                text = "Недавние дубли",
                color = CamColors.TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = 4.dp),
                maxLines = 1,
                softWrap = false
            )
            LazyRow(
                contentPadding = PaddingValues(end = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(state.recentMedia, key = { it.uri.toString() }) { item ->
                    RecentMediaCard(
                        item = item,
                        onClick = { viewModel.openPreview(item) }
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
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
private fun HomeSegmentButton(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    SolidPanel(
        shape = CamShapes.Button,
        backgroundColor = if (selected) CamColors.PanelActive else CamColors.AmoledBlack,
        borderColor = if (selected) CamColors.CameraGold else CamColors.PanelBorder,
        modifier = modifier
            .height(36.dp)
            .clickable(onClick = onClick)
    ) {
        Text(
            text = text,
            color = if (selected) CamColors.CameraGold else CamColors.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            style = HomeTnum
        )
    }
}

@Composable
private fun ModeGridCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    SolidPanel(
        shape = CamShapes.Card,
        backgroundColor = CamColors.PanelFill,
        borderColor = CamColors.PanelBorder,
        modifier = modifier
            .height(86.dp)
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = CamColors.TextPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Icon(
                    imageVector = CamIcons.ChevronRight,
                    contentDescription = null,
                    tint = CamColors.TextSecondary,
                    modifier = Modifier.size(14.dp)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    color = CamColors.TextPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = subtitle,
                    color = CamColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    softWrap = false,
                    style = HomeTnum
                )
            }
        }
    }
}

@Composable
private fun QuickToggleTile(
    icon: ImageVector,
    title: String,
    value: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    SolidPanel(
        shape = CamShapes.Button,
        backgroundColor = if (active) CamColors.PanelActive else CamColors.PanelFill,
        borderColor = if (active) CamColors.CameraGold else CamColors.PanelBorder,
        modifier = modifier
            .height(74.dp)
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = if (active) CamColors.CameraGold else CamColors.TextSecondary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = title,
                color = CamColors.TextPrimary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                color = if (active) CamColors.CameraGold else CamColors.TextSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                style = HomeTnum
            )
        }
    }
}

@Composable
private fun RecentMediaCard(
    item: MediaItem,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    var thumb by remember(item.uri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(item.uri) {
        thumb = withContext(Dispatchers.IO) {
            MediaAnalyzer.loadThumbnail(context, item.uri, item.isVideo)
        }
    }

    Box(
        modifier = Modifier
            .width(76.dp)
            .height(134.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(CamColors.PanelFill)
            .border(1.dp, CamColors.PanelBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        val bmp = thumb
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = item.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(Color(0xC80A0A0C))
                .padding(horizontal = 4.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            val caption = if (item.isVideo) {
                val fpsLabel = if (item.measuredFps > 1f) "${item.measuredFps.toInt()}f" else "60f"
                "$fpsLabel • ${MediaAnalyzer.formatDuration(item.durationMs)}"
            } else {
                "ФОТО"
            }
            Text(
                text = caption,
                color = CamColors.TextPrimary,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                style = HomeTnum
            )
        }
    }
}
