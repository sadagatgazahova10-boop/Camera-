package com.lipsync.cam60.ui.components

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lipsync.cam60.ui.theme.CamColors

/**
 * iOS 26 Liquid Glass container:
 * translucent obsidian backdrop + subtle top specular highlight + crisp 1.dp inner rim.
 * Optional RenderEffect blur runs strictly on the small glass backdrop layer on API 31+,
 * keeping the camera preview texture 100% sharp with zero frame drops.
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    strong: Boolean = false,
    tint: Color? = null,
    borderColor: Color = CamColors.GlassBorder,
    borderWidth: Dp = 1.dp,
    blurRadiusPx: Float = 20f,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit
) {
    val baseFill = tint ?: if (strong) CamColors.GlassFillStrong else CamColors.GlassFill
    val sheen = Brush.verticalGradient(
        colors = listOf(
            Color(0x26FFFFFF),
            Color(0x0AFFFFFF),
            Color(0x05000000)
        )
    )

    Box(
        modifier = modifier
            .clip(shape)
            .border(width = borderWidth, color = borderColor, shape = shape),
        contentAlignment = contentAlignment
    ) {
        // Glass backdrop layer with optional hardware RenderEffect blur (API 31+)
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurRadiusPx > 0f) {
                        renderEffect = RenderEffect
                            .createBlurEffect(blurRadiusPx, blurRadiusPx, Shader.TileMode.CLAMP)
                            .asComposeRenderEffect()
                    }
                }
                .background(baseFill)
                .background(sheen)
        )
        content()
    }
}

val OuterGlassRadius = RoundedCornerShape(28.dp)
val InnerGlassRadius = RoundedCornerShape(20.dp)
val ThumbnailRadius = RoundedCornerShape(14.dp)
