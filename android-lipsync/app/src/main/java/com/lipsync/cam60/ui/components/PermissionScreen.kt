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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lipsync.cam60.ui.theme.CamColors

@Composable
fun PermissionScreen(
    onRequestPermissions: () -> Unit,
    onRequestCameraOnly: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CamColors.AmoledBlack)
            .padding(horizontal = 28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            LiquidGlassSurface(
                shape = CircleShape,
                borderColor = CamColors.CameraGold.copy(alpha = 0.55f),
                modifier = Modifier.size(88.dp)
            ) {
                Icon(
                    imageVector = CamIcons.Videocam,
                    contentDescription = null,
                    tint = CamColors.CameraGold,
                    modifier = Modifier.size(40.dp)
                )
            }

            Text(
                text = "LipSync Cam 60",
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = "Нужен доступ к камере для съёмки 1080p 60 fps. Микрофон можно не разрешать — приложение умеет писать видео без звука, не прерывая фоновую музыку.",
                color = CamColors.TextSecondary,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                lineHeight = 20.sp
            )

            Spacer(Modifier.height(6.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(CamColors.CameraGold)
                    .clickable(onClick = onRequestPermissions)
                    .padding(vertical = 15.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Разрешить камеру и микрофон",
                    color = Color(0xFF141100),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            LiquidGlassSurface(
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onRequestCameraOnly)
            ) {
                Text(
                    text = "Только камера (без звука)",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(vertical = 14.dp)
                )
            }
        }
    }
}
