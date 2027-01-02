package com.lipsync.cam60.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lipsync.cam60.camera.HalInspector
import com.lipsync.cam60.model.HalDiagnosticState
import com.lipsync.cam60.model.HalTagStatus
import com.lipsync.cam60.ui.theme.CamColors
import com.lipsync.cam60.ui.theme.CamMetrics
import com.lipsync.cam60.ui.theme.CamShapes

@Composable
fun HalDiagnosticsDialog(
    state: HalDiagnosticState,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(CamColors.AmoledBlack)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Диагностика HAL", color = CamColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${Build.MANUFACTURER} ${Build.MODEL} · API ${Build.VERSION.SDK_INT}",
                        color = CamColors.TextSecondary,
                        fontSize = 11.5.sp
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SolidPanel(
                        shape = CamShapes.Button,
                        backgroundColor = CamColors.PanelFill,
                        borderColor = CamColors.PanelBorder,
                        modifier = Modifier
                            .height(38.dp)
                            .clickable {
                                val report = HalInspector.formatShareableReport(state)
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("LipSync HAL Report", report))
                                Toast.makeText(context, "Лог скопирован", Toast.LENGTH_SHORT).show()
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, null, tint = CamColors.CameraGold, modifier = Modifier.size(15.dp))
                            Text("Копировать", color = CamColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                        }
                    }

                    SolidPanel(
                        shape = CircleShape,
                        backgroundColor = CamColors.PanelFill,
                        borderColor = CamColors.PanelBorder,
                        modifier = Modifier
                            .size(38.dp)
                            .clickable(onClick = onDismiss)
                    ) {
                        Icon(Icons.Rounded.Close, "Закрыть", tint = CamColors.TextPrimary, modifier = Modifier.size(18.dp))
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DiagCard("Активная сессия") {
                    DiagLine("Камера / режим", "Device ${state.activeCameraId} · ${state.pipeline.shortLabel}")
                    DiagLine("Цель FPS", "${state.targetFps} fps" + if (state.sessionFallbackTo30) " → fallback 30" else "")
                    DiagLine("Профиль A–E", state.activeProfile?.let { "${it.title} · ${it.summary}" } ?: "—", CamColors.CameraGold)
                    DiagLine("hfpsMode", state.hfpsStatus.labelRu, statusColor(state.hfpsStatus))
                    DiagLine("autoFPSMode", state.autoFpsStatus.labelRu, statusColor(state.autoFpsStatus))
                    DiagLine("recordState", state.recordStateStatus.labelRu, statusColor(state.recordStateStatus))
                    DiagLine("streamVipFlip", state.vipFlipStatus.labelRu, statusColor(state.vipFlipStatus))
                    DiagLine("Ответ HAL", state.lastHalMessage)
                }

                val m = state.fpsMetrics
                val fpsColor = if (m.liveFps >= 55f) CamColors.FpsGreen else CamColors.FpsAmber
                DiagCard("SENSOR_TIMESTAMP FPS") {
                    DiagLine("Текущий", "${"%.1f".format(m.liveFps)} fps", fpsColor)
                    DiagLine("Min / Avg / Max", "${"%.1f".format(m.minFps)} / ${"%.1f".format(m.avgFps)} / ${"%.1f".format(m.maxFps)} fps")
                    DiagLine("Кадров / AE", "${m.sampleCount} · ${m.reportedAeRange}")
                    DiagLine("OpenGL", "${state.glRenderer} (${state.glesVersion})")
                }

                val vk = state.vulkanInfo
                DiagCard("Vulkan 1.3 / GPU") {
                    DiagLine("Статус", if (vk.available) "Активен" else "Недоступен (GL)", if (vk.available) CamColors.FpsGreen else CamColors.FpsAmber)
                    DiagLine("GPU / API", "${vk.deviceName} (${vk.apiVersion})")
                    DiagLine("FP16 / YCbCr", "${yn(vk.supportsFp16)} / ${yn(vk.supportsYcbcr)}")
                    DiagLine("AHB Zero-Copy", yn(vk.supportsAhbZeroCopy))
                    DiagLine("Compute Queue", "${yn(vk.hasComputeQueue)} · maxWG=${vk.maxWorkgroupX}")
                }

                DiagCard("История HfpsSessionProbe (adb: LipSync60)") {
                    if (state.probeHistory.isEmpty()) {
                        Text("Попыток пока нет", color = CamColors.TextSecondary, fontSize = 11.sp)
                    } else {
                        state.probeHistory.takeLast(12).forEach { p ->
                            val c = if (p.succeeded) CamColors.FpsGreen else CamColors.RecordRed
                            Text(
                                text = "${if (p.succeeded) "OK" else "ERR"} [${p.profile.title}] ${p.detail}",
                                color = c,
                                fontSize = 10.5.sp,
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                text = p.keySummary,
                                color = CamColors.TextSecondary,
                                fontSize = 9.5.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }

                state.devices.forEach { d ->
                    DiagCard("Device ${d.cameraId} — ${d.facing}") {
                        DiagLine("Hardware level", d.hardwareLevel, if (d.hardwareLevel == "FULL" || d.hardwareLevel == "LEVEL_3") CamColors.FpsGreen else CamColors.FpsAmber)
                        DiagLine("Вспышка / Per-frame", "${yn(d.hasFlash)} / ${yn(d.perFrameControl)}")
                        DiagLine("AE ranges", d.aeFpsRanges)
                        DiagLine("Vendor", "hfps=${yn(d.hasHfpsModeKey)} auto=${yn(d.hasAutoFpsKey)} rec=${yn(d.hasRecordStateKey)} vip=${yn(d.hasVipFlipKey)}")
                        DiagLine("hfpsModes", d.hfpsModes)
                        DiagLine("hfpsMaxRes", d.hfpsMaxResolutions)
                        DiagLine("hfpsEISMaxRes", d.hfpsEisMaxResolutions)
                    }
                }

                DiagCard("События Camera2") {
                    state.logs.takeLast(20).forEach { line ->
                        Text(
                            text = line,
                            color = CamColors.TextPrimary,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            lineHeight = 14.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CamShapes.Card)
            .background(CamColors.PanelFill)
            .border(CamMetrics.Hairline, CamColors.PanelBorder, CamShapes.Card)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(title, color = CamColors.TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
        content()
    }
}

@Composable
private fun DiagLine(label: String, value: String, valueColor: Color = CamColors.TextPrimary) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(label, color = CamColors.TextSecondary, fontSize = 11.sp, modifier = Modifier.weight(0.42f))
        Text(
            text = value,
            color = valueColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            style = TextStyle(fontFeatureSettings = "tnum"),
            modifier = Modifier.weight(0.58f)
        )
    }
}

private fun statusColor(status: HalTagStatus): Color = when (status) {
    HalTagStatus.ACCEPTED -> CamColors.FpsGreen
    HalTagStatus.FALLBACK_SCALAR -> CamColors.CameraGold
    HalTagStatus.PARTIAL -> CamColors.FpsAmber
    HalTagStatus.REJECTED -> CamColors.RecordRed
    HalTagStatus.UNSUPPORTED, HalTagStatus.UNKNOWN -> CamColors.TextSecondary
}

private fun yn(flag: Boolean) = if (flag) "да" else "нет"
