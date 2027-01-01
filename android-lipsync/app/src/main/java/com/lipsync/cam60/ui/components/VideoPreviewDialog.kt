package com.lipsync.cam60.ui.components

import android.content.Intent
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lipsync.cam60.camera.MediaAnalyzer
import com.lipsync.cam60.model.MediaItem
import com.lipsync.cam60.ui.theme.CamColors

@Composable
fun VideoPreviewDialog(
    item: MediaItem,
    onDismiss: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    var isPlaying by remember { mutableStateOf(true) }
    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CamColors.AmoledBlack)
        ) {
            if (item.isVideo) {
                AndroidView(
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            setVideoURI(item.uri)
                            setOnPreparedListener { mp ->
                                mp.isLooping = true
                                start()
                                isPlaying = true
                            }
                            videoViewRef = this
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .align(Alignment.Center)
                )
            } else {
                AndroidView(
                    factory = { ctx ->
                        android.widget.ImageView(ctx).apply {
                            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                            setImageURI(item.uri)
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 12.dp)
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                LiquidGlassSurface(shape = CircleShape, strong = true) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                        Text(item.displayName, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        if (item.width > 0) {
                            val fpsStr = if (item.measuredFps > 1f) " • ${"%.1f".format(item.measuredFps)} fps" else ""
                            val szStr = if (item.sizeBytes > 0) " • ${MediaAnalyzer.formatSizeMb(item.sizeBytes)}" else ""
                            Text("${item.width}×${item.height}$fpsStr$szStr", color = CamColors.CameraGold, fontSize = 10.sp)
                        }
                    }
                }
                LiquidGlassSurface(
                    shape = CircleShape,
                    strong = true,
                    modifier = Modifier
                        .size(40.dp)
                        .clickable(onClick = onDismiss)
                ) {
                    Icon(CamIcons.Close, "Закрыть", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }

            // Bottom action bar
            LiquidGlassSurface(
                shape = OuterGlassRadius,
                strong = true,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 18.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (item.isVideo) {
                        PreviewAction(
                            icon = if (isPlaying) CamIcons.Pause else CamIcons.Play,
                            label = if (isPlaying) "Пауза" else "Пуск",
                            onClick = {
                                val vv = videoViewRef ?: return@PreviewAction
                                if (vv.isPlaying) {
                                    vv.pause()
                                    isPlaying = false
                                } else {
                                    vv.start()
                                    isPlaying = true
                                }
                            }
                        )
                        PreviewAction(
                            icon = CamIcons.Replay,
                            label = "Сначала",
                            onClick = {
                                videoViewRef?.let {
                                    it.seekTo(0)
                                    it.start()
                                    isPlaying = true
                                }
                            }
                        )
                    }
                    PreviewAction(
                        icon = CamIcons.Share,
                        label = "Поделиться",
                        onClick = {
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = if (item.isVideo) "video/mp4" else "image/jpeg"
                                putExtra(Intent.EXTRA_STREAM, item.uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            runCatching { context.startActivity(Intent.createChooser(share, "Поделиться дублем")) }
                        }
                    )
                    PreviewAction(
                        icon = CamIcons.OpenInNew,
                        label = "Галерея",
                        onClick = {
                            val view = Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(item.uri, if (item.isVideo) "video/mp4" else "image/jpeg")
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            runCatching { context.startActivity(view) }
                        }
                    )
                    PreviewAction(
                        icon = CamIcons.Delete,
                        label = "Удалить",
                        tint = CamColors.RecordRed,
                        onClick = onDelete
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = Color.White,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(InnerGlassRadius)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(22.dp))
        Text(label, color = tint, fontSize = 10.sp)
    }
}
