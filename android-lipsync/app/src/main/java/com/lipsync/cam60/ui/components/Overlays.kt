package com.lipsync.cam60.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lipsync.cam60.ui.theme.CamColors
import com.lipsync.cam60.ui.theme.ExpressiveSprings
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Soft glowing perimeter Ring Light for front camera 60 fps lighting (keeps shutter at 1/60s clean).
 */
@Composable
fun RingLightOverlay(
    visible: Boolean,
    brightness: Float,
    warmth: Float,
    modifier: Modifier = Modifier
) {
    val alpha by animateFloatAsState(
        targetValue = if (visible) (0.6f + brightness * 0.4f).coerceIn(0f, 1f) else 0f,
        animationSpec = ExpressiveSprings.crisp(),
        label = "ringAlpha"
    )
    if (alpha <= 0.01f) return

    val lightColor = lerp(Color(0xFFFFFFFF), Color(0xFFFFDFB0), warmth.coerceIn(0f, 1f))
    val borderThickness = (18f + brightness * 20f).dp

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { this.alpha = alpha }
            .border(
                width = borderThickness,
                brush = Brush.radialGradient(
                    colors = listOf(lightColor, lightColor.copy(alpha = 0.92f))
                ),
                shape = RoundedCornerShape(34.dp)
            )
    )
}

@Composable
fun RuleOfThirdsGrid(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val stroke = 0.75.dp.toPx()
        val lineColor = Color(0x44FFFFFF)
        val w = size.width
        val h = size.height
        drawLine(lineColor, Offset(w / 3f, 0f), Offset(w / 3f, h), stroke)
        drawLine(lineColor, Offset(w * 2f / 3f, 0f), Offset(w * 2f / 3f, h), stroke)
        drawLine(lineColor, Offset(0f, h / 3f), Offset(w, h / 3f), stroke)
        drawLine(lineColor, Offset(0f, h * 2f / 3f), Offset(w, h * 2f / 3f), stroke)
    }
}

@Composable
fun HorizontalLevelGauge(
    angleDeg: Float,
    modifier: Modifier = Modifier
) {
    val isLevel = abs(angleDeg) < 1.2f
    val color = if (isLevel) CamColors.CameraGold else Color(0xCCFFFFFF)
    val smoothAngle by animateFloatAsState(
        targetValue = angleDeg,
        animationSpec = ExpressiveSprings.crisp(),
        label = "levelAngle"
    )

    Canvas(
        modifier = modifier
            .width(170.dp)
            .height(24.dp)
    ) {
        val cy = size.height / 2f
        val cx = size.width / 2f
        // Static center guide ticks
        drawLine(
            color = Color(0x66FFFFFF),
            start = Offset(cx - 80f, cy),
            end = Offset(cx - 46f, cy),
            strokeWidth = 2f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = Color(0x66FFFFFF),
            start = Offset(cx + 46f, cy),
            end = Offset(cx + 80f, cy),
            strokeWidth = 2f,
            cap = StrokeCap.Round
        )
        // Dynamic tilted horizon line
        val rad = Math.toRadians(smoothAngle.toDouble())
        val dx = (kotlin.math.cos(rad) * 38.0).toFloat()
        val dy = (kotlin.math.sin(rad) * 38.0).toFloat()
        drawLine(
            color = color,
            start = Offset(cx - dx, cy - dy),
            end = Offset(cx + dx, cy + dy),
            strokeWidth = if (isLevel) 3.5f else 2.5f,
            cap = StrokeCap.Round
        )
        drawCircle(
            color = color,
            radius = 3f,
            center = Offset(cx, cy),
            style = Stroke(width = 1.5f)
        )
    }
}

@Composable
fun FocusReticleOverlay(
    visible: Boolean,
    xPx: Float,
    yPx: Float,
    locked: Boolean,
    exposureNorm: Float, // 0..1
    onExposureChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + scaleIn(initialScale = 1.35f, animationSpec = ExpressiveSprings.bouncy()),
        exit = fadeOut(),
        modifier = modifier
    ) {
        val placeLeft = xPx > 640f
        Row(
            modifier = Modifier.offset {
                val ox = (xPx - 110f).roundToInt().coerceAtLeast(16)
                val oy = (yPx - 110f).roundToInt().coerceAtLeast(16)
                IntOffset(ox, oy)
            },
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (placeLeft) {
                VerticalExposureControl(exposureNorm = exposureNorm, onExposureChange = onExposureChange)
                Spacer(Modifier.width(8.dp))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .border(
                            width = if (locked) 2.dp else 1.5.dp,
                            color = CamColors.CameraGold,
                            shape = RoundedCornerShape(10.dp)
                        ),
                    contentAlignment = Alignment.TopCenter
                ) {
                    if (locked) {
                        Icon(
                            imageVector = CamIcons.Lock,
                            contentDescription = "AE/AF Lock",
                            tint = CamColors.CameraGold,
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .size(14.dp)
                        )
                    }
                }
            }
            if (!placeLeft) {
                Spacer(Modifier.width(8.dp))
                VerticalExposureControl(exposureNorm = exposureNorm, onExposureChange = onExposureChange)
            }
        }
    }
}

@Composable
private fun VerticalExposureControl(
    exposureNorm: Float,
    onExposureChange: (Float) -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .height(118.dp)
            .width(34.dp)
    ) {
        Icon(
            imageVector = CamIcons.Sun,
            contentDescription = "Экспозиция",
            tint = CamColors.CameraGold,
            modifier = Modifier.size(16.dp)
        )
        Box(
            modifier = Modifier
                .size(width = 34.dp, height = 96.dp),
            contentAlignment = Alignment.Center
        ) {
            Slider(
                value = exposureNorm,
                onValueChange = onExposureChange,
                modifier = Modifier
                    .width(96.dp)
                    .graphicsLayer { rotationZ = -90f },
                colors = SliderDefaults.colors(
                    thumbColor = CamColors.CameraGold,
                    activeTrackColor = CamColors.CameraGold,
                    inactiveTrackColor = Color(0x55FFFFFF)
                )
            )
        }
    }
}

@Composable
fun CountdownOverlay(secondsLeft: Int, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = secondsLeft > 0,
        enter = fadeIn() + scaleIn(initialScale = 1.4f, animationSpec = ExpressiveSprings.bouncy()),
        exit = fadeOut() + scaleOut(targetScale = 0.7f),
        modifier = modifier
    ) {
        LiquidGlassSurface(
            shape = CircleShape,
            strong = true,
            borderColor = CamColors.CameraGold.copy(alpha = 0.6f),
            modifier = Modifier.size(136.dp)
        ) {
            Text(
                text = secondsLeft.toString(),
                color = Color.White,
                fontSize = 68.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun SavedToastCapsule(
    message: String?,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = message != null,
        enter = slideInVertically(initialOffsetY = { -it / 2 }, animationSpec = ExpressiveSprings.offset()) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { -it / 2 }) + fadeOut(),
        modifier = modifier
    ) {
        if (message != null) {
            LiquidGlassSurface(
                shape = CircleShape,
                strong = true,
                borderColor = CamColors.FpsGreen.copy(alpha = 0.45f),
                modifier = Modifier.padding(horizontal = 20.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = CamIcons.CheckCircle,
                        contentDescription = null,
                        tint = CamColors.FpsGreen,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = message,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}
