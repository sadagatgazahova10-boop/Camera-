package com.lipsync.cam60.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lipsync.cam60.ui.theme.CamColors
import com.lipsync.cam60.ui.theme.CamShapes

/**
 * Solid matte dark container (zero blur, zero glass, zero translucency).
 * Kept in this file path so existing repo file layout stays clean.
 */
@Composable
fun SolidPanel(
    modifier: Modifier = Modifier,
    shape: Shape = CamShapes.Card,
    backgroundColor: Color = CamColors.PanelFill,
    borderColor: Color = CamColors.PanelBorder,
    borderWidth: Dp = 1.dp,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(backgroundColor)
            .border(width = borderWidth, color = borderColor, shape = shape),
        contentAlignment = contentAlignment,
        content = content
    )
}
