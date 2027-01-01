package com.lipsync.cam60.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

/**
 * Clean Solid Symmetrical Dark Camera palette (NO blur, NO translucency, NO liquid glass).
 */
object CamColors {
    val AmoledBlack = Color(0xFF000000)
    val PanelFill = Color(0xFF1A1A1D)
    val PanelActive = Color(0xFF2C2C32)
    val PanelBorder = Color(0xFF2E2E34)
    val PanelBorderActive = Color(0xFFFFD60A)
    val PanelBorderWhite = Color(0xFFFFFFFF)
    val CameraGold = Color(0xFFFFD60A)
    val RecordRed = Color(0xFFFF3B30)
    val FpsGreen = Color(0xFF30D158)
    val FpsAmber = Color(0xFFFFB340)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFFB4B4BC)
}

object CamShapes {
    val Button = RoundedCornerShape(14.dp)
    val Card = RoundedCornerShape(18.dp)
}

object ExpressiveSprings {
    fun <T> bouncy() = spring<T>(
        dampingRatio = 0.78f,
        stiffness = Spring.StiffnessMediumLow
    )

    fun <T> crisp() = spring<T>(
        dampingRatio = 0.88f,
        stiffness = Spring.StiffnessMedium
    )

    fun offset() = spring<IntOffset>(
        dampingRatio = 0.82f,
        stiffness = Spring.StiffnessMediumLow
    )
}

private val LipSyncDarkScheme = darkColorScheme(
    primary = CamColors.CameraGold,
    onPrimary = Color.Black,
    secondary = CamColors.PanelActive,
    onSecondary = CamColors.TextPrimary,
    background = CamColors.AmoledBlack,
    onBackground = CamColors.TextPrimary,
    surface = CamColors.PanelFill,
    onSurface = CamColors.TextPrimary,
    surfaceVariant = CamColors.PanelActive,
    onSurfaceVariant = CamColors.TextSecondary,
    error = CamColors.RecordRed,
    onError = Color.White
)

@Composable
fun LipSyncCamTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LipSyncDarkScheme,
        content = content
    )
}
