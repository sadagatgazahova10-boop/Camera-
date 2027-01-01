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
 * Refined iOS 26 Liquid Glass surface:
 * dark smoke translucency + ultra-thin 0.5.dp white rim + subtle top specular sheen.
 * Hardware RenderEffect blur runs strictly on the glass backdrop (never blurs video!).
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    isMenu: Boolean = false,
    tint: Color? = null,
    borderColor: Color = CamColors.GlassBorder,
    borderWidth: Dp = 0.5.dp,
    blurRadiusPx: Float = 16f,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit
) {
    val baseFill = tint ?: if (isMenu) CamColors.GlassFillMenu else CamColors.GlassFill
    val sheen = Brush.verticalGradient(
        colors = listOf(
            Color(0x14FFFFFF),
            Color(0x05FFFFFF),
            Color(0x00000000)
        )
    )

    Box(
        modifier = modifier
            .clip(shape)
            .border(width = borderWidth, color = borderColor, shape = shape),
        contentAlignment = contentAlignment
    ) {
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

val PopoverRadius = RoundedCornerShape(22.dp)
val InnerControlRadius = RoundedCornerShape(14.dp)
val ThumbnailRadius = RoundedCornerShape(12.dp)
