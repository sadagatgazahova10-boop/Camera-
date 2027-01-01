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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
                shape = CircleShape,
                backgroundColor = CamColors.PanelFill,
                borderColor = CamColors.PanelBorder,
                modifier = Modifier.size(72.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Videocam,
                    contentDescription = null,
                    tint = CamColors.TextPrimary,
                    modifier = Modifier.size(30.dp)
                )
            }

            Text(
                text = "Cam 60",
                color = CamColors.TextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold
            )

            Text(
                text = "Нужен доступ к камере и аудио",
                color = CamColors.TextSecondary,
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(10.dp))

            SolidPanel(
                shape = CamShapes.Card,
                backgroundColor = CamColors.TextPrimary,
                borderColor = CamColors.TextPrimary,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clickable(onClick = onRequestPermissions)
            ) {
                Text(
                    text = "Разрешить",
                    color = Color.Black,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }

            SolidPanel(
                shape = CamShapes.Card,
                backgroundColor = CamColors.PanelFill,
                borderColor = CamColors.PanelBorder,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clickable(onClick = onRequestCameraOnly)
            ) {
                Text(
                    text = "Только камера",
                    color = CamColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}
