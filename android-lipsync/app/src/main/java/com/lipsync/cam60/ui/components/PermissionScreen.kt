package com.lipsync.cam60.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lipsync.cam60.ui.theme.CamColors
import com.lipsync.cam60.ui.theme.CamShapes

@Composable
fun PermissionScreen(
    onRequestPermissions: () -> Unit,
    onRequestCameraOnly: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CamColors.AmoledBlack)
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SolidPanel(
                shape = CamShapes.Card,
                backgroundColor = CamColors.PanelFill,
                borderColor = CamColors.PanelBorder,
                modifier = Modifier.size(72.dp)
            ) {
                Icon(
                    imageVector = CamIcons.Videocam,
                    contentDescription = null,
                    tint = CamColors.CameraGold,
                    modifier = Modifier.size(30.dp)
                )
            }

            Text(
                text = "LipSync Cam 60",
                color = CamColors.TextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = "Разрешите камеру и аудио для съёмки 1080p 60 fps и записи музыки из YouTube Music / ReVanced без остановки фонового воспроизведения.",
                color = CamColors.TextSecondary,
                fontSize = 13.5.sp,
                textAlign = TextAlign.Center,
                lineHeight = 19.sp
            )

            Spacer(Modifier.height(8.dp))

            SolidPanel(
                shape = CamShapes.Button,
                backgroundColor = CamColors.PanelActive,
                borderColor = CamColors.CameraGold,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clickable(onClick = onRequestPermissions)
            ) {
                Text(
                    text = "Разрешить камеру и аудио",
                    color = CamColors.CameraGold,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }

            SolidPanel(
                shape = CamShapes.Button,
                backgroundColor = CamColors.PanelFill,
                borderColor = CamColors.PanelBorder,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clickable(onClick = onRequestCameraOnly)
            ) {
                Text(
                    text = "Только камера (без звука)",
                    color = CamColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}
