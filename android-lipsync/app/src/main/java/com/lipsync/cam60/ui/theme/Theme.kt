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
 * Minimalist Leica LUX / Halide / Final Cut Camera inspired dark studio palette.
 * Zero blur, zero glass, zero gradients, single restrained #FFD60A accent.
 */
object CamColors {
    val PureBlack = Color(0xFF000000)      // CameraScreen background
    val AmoledBlack = Color(0xFF0B0B0D)    // Home / Settings background
    val PanelFill = Color(0xFF161619)      // Matte card / button surface
    val PanelActive = Color(0xFF1F1F24)    // Subtle active tonal lift
    val PanelElevated = Color(0xFF1B1B1F)  // Sheet surface
    val PanelBorder = Color(0xFF26262B)    // Hairline 0.75.dp border
    val PanelBorderActive = Color(0xFFFFD60A)
    val PanelBorderWhite = Color(0xFFF5F5F7)
    val CameraGold = Color(0xFFFFD60A)     // Active icon / 4.dp dot / focus reticle only
    val RecordRed = Color(0xFFFF3B30)      // Recording only
    val FpsGreen = Color(0xFF30D158)
    val FpsAmber = Color(0xFFFFB340)
    val TextPrimary = Color(0xFFF5F5F7)
    val TextSecondary = Color(0xFF7D7D85)
}

object CamShapes {
    val Button = RoundedCornerShape(12.dp)
    val Card = RoundedCornerShape(16.dp)
    val Hero = RoundedCornerShape(20.dp)
    val Preview = RoundedCornerShape(20.dp)
}

object CamMetrics {
    val Hairline = 0.75.dp
    val ScreenPadding = 16.dp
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
