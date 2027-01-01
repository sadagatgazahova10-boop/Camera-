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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            LiquidGlassSurface(
                shape = CircleShape,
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
                fontWeight = FontWeight.SemiBold
            )

            Text(
                text = "Доступ к камере нужен для съёмки 1080p 60 fps. Микрофон можно не включать — запись пойдёт без звука, не прерывая фоновую музыку.",
                color = CamColors.TextInactive,
                fontSize = 13.5.sp,
                textAlign = TextAlign.Center,
                lineHeight = 19.sp
            )

            Spacer(Modifier.height(6.dp))

            LiquidGlassSurface(
                shape = CircleShape,
                tint = CamColors.GlassActivePill,
                borderColor = CamColors.GlassBorder,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clickable(onClick = onRequestPermissions)
            ) {
                Text(
                    text = "Разрешить камеру и микрофон",
                    color = CamColors.CameraGold,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            LiquidGlassSurface(
                shape = CircleShape,
                borderColor = CamColors.GlassBorderSoft,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clickable(onClick = onRequestCameraOnly)
            ) {
                Text(
                    text = "Только камера (без звука)",
                    color = CamColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
