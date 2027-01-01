package com.lipsync.cam60.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntOffset

object CamColors {
    val AmoledBlack = Color(0xFF000000)
    val GlassFill = Color(0x66161618)
    val GlassFillStrong = Color(0xB3141416)
    val GlassBorder = Color(0x33FFFFFF)
    val GlassHighlight = Color(0x1FFFFFFF)
    val CameraGold = Color(0xFFFFD60A)
    val RecordRed = Color(0xFFFF3B30)
    val FpsGreen = Color(0xFF30D158)
    val FpsAmber = Color(0xFFFFB340)
    val TextPrimary = Color(0xFFF5F5F7)
    val TextSecondary = Color(0xB8EBEBF5)
}

object ExpressiveSprings {
    fun <T> bouncy() = spring<T>(
        dampingRatio = 0.72f,
        stiffness = Spring.StiffnessMediumLow
    )

    fun <T> crisp() = spring<T>(
        dampingRatio = 0.82f,
        stiffness = Spring.StiffnessMedium
    )

    fun offset() = spring<IntOffset>(
        dampingRatio = 0.75f,
        stiffness = Spring.StiffnessMediumLow
    )
}

private val LipSyncDarkScheme = darkColorScheme(
    primary = CamColors.CameraGold,
    onPrimary = Color(0xFF141100),
    secondary = Color(0xFF3A3A3C),
    onSecondary = CamColors.TextPrimary,
    background = CamColors.AmoledBlack,
    onBackground = CamColors.TextPrimary,
    surface = Color(0xFF121214),
    onSurface = CamColors.TextPrimary,
    surfaceVariant = Color(0xFF1E1E22),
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
