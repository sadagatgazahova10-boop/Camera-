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
    // Ultra-refined Liquid Glass smoke layers
    val GlassFill = Color(0x6B121214)
    val GlassFillMenu = Color(0x88141416)
    val GlassFillSubtle = Color(0x4D121214)
    val GlassActivePill = Color(0x29FFFFFF)
    val GlassModePill = Color(0x1FFFFFFF)
    val GlassBorder = Color(0x2EFFFFFF)
    val GlassBorderSoft = Color(0x1FFFFFFF)
    // Micro-accent ONLY (never fill whole buttons solid yellow!)
    val CameraGold = Color(0xFFFFD60A)
    val RecordRed = Color(0xFFFF3B30)
    val FpsGreen = Color(0xFF30D158)
    val FpsAmber = Color(0xFFFFB340)
    val TextPrimary = Color(0xF2FFFFFF)
    val TextInactive = Color(0x99FFFFFF)
}

object ExpressiveSprings {
    fun <T> bouncy() = spring<T>(
        dampingRatio = 0.74f,
        stiffness = Spring.StiffnessMediumLow
    )

    fun <T> crisp() = spring<T>(
        dampingRatio = 0.85f,
        stiffness = Spring.StiffnessMedium
    )

    fun offset() = spring<IntOffset>(
        dampingRatio = 0.78f,
        stiffness = Spring.StiffnessMediumLow
    )
}

private val LipSyncDarkScheme = darkColorScheme(
    primary = CamColors.CameraGold,
    onPrimary = Color.Black,
    secondary = Color(0xFF2C2C2E),
    onSecondary = CamColors.TextPrimary,
    background = CamColors.AmoledBlack,
    onBackground = CamColors.TextPrimary,
    surface = Color(0xFF101012),
    onSurface = CamColors.TextPrimary,
    surfaceVariant = Color(0xFF1C1C1E),
    onSurfaceVariant = CamColors.TextInactive,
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
