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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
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
                .padding(horizontal = 18.dp, vertical = 12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Диагностика HAL", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "${Build.MANUFACTURER} ${Build.MODEL} • API ${Build.VERSION.SDK_INT}",
                        color = CamColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiquidGlassSurface(
                        shape = CircleShape,
                        borderColor = CamColors.CameraGold.copy(alpha = 0.6f),
                        modifier = Modifier.clickable {
                            val report = HalInspector.formatShareableReport(state)
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("LipSync HAL Report", report))
                            Toast.makeText(context, "Отчёт скопирован", Toast.LENGTH_SHORT).show()
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(CamIcons.Copy, null, tint = CamColors.CameraGold, modifier = Modifier.size(15.dp))
                            Text("Копия", color = CamColors.CameraGold, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    LiquidGlassSurface(
                        shape = CircleShape,
                        modifier = Modifier
                            .size(38.dp)
                            .clickable(onClick = onDismiss)
                    ) {
                        Icon(CamIcons.Close, "Закрыть", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Active runtime card
                DiagCard(title = "Активный пайплайн") {
                    DiagLine("Камера / режим", "Device ${state.activeCameraId} • ${state.pipeline.labelRu}")
                    DiagLine("Цель FPS", "${state.targetFps} fps" + if (state.sessionFallbackTo30) " (fallback → 30)" else "")
                    DiagLine("hfpsMode (0x80080002)", state.hfpsStatus.labelRu, statusColor(state.hfpsStatus))
                    DiagLine("autoFPSMode (0x900000a5)", state.autoFpsStatus.labelRu, statusColor(state.autoFpsStatus))
                    DiagLine("recordState (0x80080000)", state.recordStateStatus.labelRu, statusColor(state.recordStateStatus))
                    DiagLine("Ответ HAL", state.lastHalMessage, Color.White)
                }

                // Honest FPS card
                val m = state.fpsMetrics
                val fpsColor = if (m.liveFps >= 54f) CamColors.FpsGreen else CamColors.FpsAmber
                DiagCard(title = "Честный FPS (SENSOR_TIMESTAMP)") {
                    DiagLine("Текущий (live)", "${"%.1f".format(m.liveFps)} fps", fpsColor)
                    DiagLine("Min / Avg / Max", "${"%.1f".format(m.minFps)} / ${"%.1f".format(m.avgFps)} / ${"%.1f".format(m.maxFps)} fps")
                    DiagLine("Выборка", "${m.sampleCount} кадров • AE=${m.reportedAeRange}")
                    DiagLine("GPU / OpenGL", "${state.glRenderer} (${state.glesVersion})")
                }

                // Camera devices 0..3
                state.devices.forEach { d ->
                    DiagCard(title = "Device ${d.cameraId} — ${d.facing}") {
                        DiagLine("Hardware level", d.hardwareLevel, if (d.hardwareLevel == "FULL" || d.hardwareLevel == "LEVEL_3") CamColors.FpsGreen else CamColors.FpsAmber)
                        DiagLine("Вспышка / Per-frame", "${if (d.hasFlash) "Да" else "Нет"} / ${if (d.perFrameControl) "Да" else "Нет"}")
                        DiagLine("AE FPS ranges", d.aeFpsRanges)
                        DiagLine(
                            "Vendor-ключи",
                            "hfps=${yn(d.hasHfpsModeKey)} • autoFPS=${yn(d.hasAutoFpsKey)} • rec=${yn(d.hasRecordStateKey)}",
                            if (d.hasHfpsModeKey) CamColors.FpsGreen else CamColors.TextSecondary
                        )
                        DiagLine("availableHfpsModes", d.hfpsModes)
                        DiagLine("availableHfpsMaxRes", d.hfpsMaxResolutions)
                        DiagLine("availableHfpsEISMaxRes", d.hfpsEisMaxResolutions)
                    }
                }

                // Event log
                DiagCard(title = "Журнал событий Camera2") {
                    if (state.logs.isEmpty()) {
                        Text("Пока пусто", color = CamColors.TextSecondary, fontSize = 11.sp)
                    } else {
                        state.logs.takeLast(18).forEach { line ->
                            Text(
                                text = line,
                                color = Color(0xFFD0D0D8),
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
}

@Composable
private fun DiagCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(OuterGlassRadius)
            .background(Color(0xFF141417))
            .border(1.dp, CamColors.GlassBorder, OuterGlassRadius)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(title, color = CamColors.CameraGold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
private fun DiagLine(label: String, value: String, valueColor: Color = Color.White) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(label, color = CamColors.TextSecondary, fontSize = 11.sp, modifier = Modifier.weight(0.45f))
        Text(
            text = value,
            color = valueColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            style = TextStyle(fontFeatureSettings = "tnum"),
            modifier = Modifier.weight(0.55f)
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

private fun yn(flag: Boolean) = if (flag) "есть" else "нет"
