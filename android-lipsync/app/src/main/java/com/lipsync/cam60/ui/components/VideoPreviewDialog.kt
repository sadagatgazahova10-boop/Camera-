package com.lipsync.cam60.ui.components

import android.content.Intent
import android.widget.ImageView
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lipsync.cam60.camera.MediaAnalyzer
import com.lipsync.cam60.model.MediaItem
import com.lipsync.cam60.ui.theme.CamColors
import com.lipsync.cam60.ui.theme.CamShapes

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
                .background(CamColors.PureBlack)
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
                        ImageView(ctx).apply {
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            setImageURI(item.uri)
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SolidPanel(
                    shape = CamShapes.Card,
                    backgroundColor = CamColors.PanelFill.copy(alpha = 0.92f),
                    borderColor = CamColors.PanelBorder,
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = item.displayName,
                            color = CamColors.TextPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (item.width > 0) {
                            val fpsStr = if (item.measuredFps > 1f) " · ${"%.1f".format(item.measuredFps)} fps" else ""
                            val szStr = if (item.sizeBytes > 0) " · ${MediaAnalyzer.formatSizeMb(item.sizeBytes)}" else ""
                            Text(
                                text = "${item.width}×${item.height}$fpsStr$szStr",
                                color = CamColors.TextSecondary,
                                fontSize = 11.sp,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                    }
                }
                SolidPanel(
                    shape = CircleShape,
                    backgroundColor = CamColors.PanelFill.copy(alpha = 0.92f),
                    borderColor = CamColors.PanelBorder,
                    modifier = Modifier
                        .size(40.dp)
                        .clickable(onClick = onDismiss)
                ) {
                    Icon(Icons.Rounded.Close, "Закрыть", tint = CamColors.TextPrimary, modifier = Modifier.size(19.dp))
                }
            }

            SolidPanel(
                shape = CamShapes.Hero,
                backgroundColor = CamColors.PanelFill.copy(alpha = 0.95f),
                borderColor = CamColors.PanelBorder,
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 16.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (item.isVideo) {
                        PreviewAction(
                            icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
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
                            },
                            modifier = Modifier.weight(1f)
                        )
                        PreviewAction(
                            icon = Icons.Rounded.Replay,
                            label = "Сначала",
                            onClick = {
                                videoViewRef?.let {
                                    it.seekTo(0)
                                    it.start()
                                    isPlaying = true
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    PreviewAction(
                        icon = Icons.Rounded.Share,
                        label = "Отпр.",
                        onClick = {
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = if (item.isVideo) "video/mp4" else "image/jpeg"
                                putExtra(Intent.EXTRA_STREAM, item.uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            runCatching { context.startActivity(Intent.createChooser(share, "Поделиться")) }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    PreviewAction(
                        icon = Icons.Rounded.OpenInNew,
                        label = "Файлы",
                        onClick = {
                            val view = Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(item.uri, if (item.isVideo) "video/mp4" else "image/jpeg")
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            runCatching { context.startActivity(view) }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    PreviewAction(
                        icon = Icons.Rounded.Delete,
                        label = "Удалить",
                        tint = CamColors.RecordRed,
                        onClick = onDelete,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = CamColors.TextPrimary
) {
    SolidPanel(
        shape = CamShapes.Button,
        backgroundColor = CamColors.AmoledBlack,
        borderColor = CamColors.PanelBorder,
        modifier = modifier
            .height(52.dp)
            .clickable(onClick = onClick)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(icon, label, tint = tint, modifier = Modifier.size(19.dp))
            Text(label, color = tint, fontSize = 10.sp, maxLines = 1, softWrap = false)
        }
    }
}
