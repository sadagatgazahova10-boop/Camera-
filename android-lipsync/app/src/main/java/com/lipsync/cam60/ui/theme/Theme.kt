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
 * Pro Dark Studio palette for TECNO Camon 30S Pro (TECNO-CLA6, 6.78" curved AMOLED).
 * No blur, no translucency, no neon gradients, uniform 16.dp cards / 12.dp buttons.
 */
object CamColors {
    val AmoledBlack = Color(0xFF0A0A0C)
    val PureBlack = Color(0xFF000000)
    val PanelFill = Color(0xFF141417)
    val PanelActive = Color(0xFF1F1F24)
    val PanelElevated = Color(0xFF19191D)
    val PanelBorder = Color(0xFF26262C)
    val PanelBorderActive = Color(0xFFFFD60A)
    val PanelBorderWhite = Color(0xFFFFFFFF)
    val CameraGold = Color(0xFFFFD60A)
    val RecordRed = Color(0xFFFF3B30)
    val FpsGreen = Color(0xFF30D158)
    val FpsAmber = Color(0xFFFFB340)
    val TextPrimary = Color(0xFFF5F5F7)
    val TextSecondary = Color(0xFF8E8E93)
}

object CamShapes {
    val Button = RoundedCornerShape(12.dp)
    val Card = RoundedCornerShape(16.dp)
    val Preview = RoundedCornerShape(18.dp)
}

object ExpressiveSprings {
    fun <T> bouncy() = spring<T>(
        dampingRatio = 0.80f,
        stiffness = Spring.StiffnessMediumLow
    )

    fun <T> crisp() = spring<T>(
        dampingRatio = 0.90f,
        stiffness = Spring.StiffnessMedium
    )

    fun offset() = spring<IntOffset>(
        dampingRatio = 0.84f,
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
