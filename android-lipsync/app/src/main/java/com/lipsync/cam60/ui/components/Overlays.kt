package com.lipsync.cam60.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lipsync.cam60.ui.theme.CamColors
import com.lipsync.cam60.ui.theme.CamShapes
import com.lipsync.cam60.ui.theme.ExpressiveSprings
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun RingLightOverlay(
    visible: Boolean,
    brightness: Float,
    warmth: Float,
    modifier: Modifier = Modifier
) {
    val alpha by animateFloatAsState(
        targetValue = if (visible) (0.55f + brightness * 0.45f).coerceIn(0f, 1f) else 0f,
        animationSpec = ExpressiveSprings.crisp(),
        label = "ringAlpha"
    )
    if (alpha <= 0.01f) return

    val lightColor = lerp(Color(0xFFFFFFFF), Color(0xFFFFDFB0), warmth.coerceIn(0f, 1f))
    val borderThickness = (14f + brightness * 18f).dp

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { this.alpha = alpha }
            .border(
                width = borderThickness,
                brush = Brush.radialGradient(
                    colors = listOf(lightColor, lightColor.copy(alpha = 0.9f))
                ),
                shape = RoundedCornerShape(18.dp)
            )
    )
}

@Composable
fun RuleOfThirdsGrid(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val stroke = 1.dp.toPx()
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
            .width(160.dp)
            .height(20.dp)
    ) {
        val cy = size.height / 2f
        val cx = size.width / 2f
        drawLine(Color(0x66FFFFFF), Offset(cx - 72f, cy), Offset(cx - 42f, cy), 1.5f, StrokeCap.Round)
        drawLine(Color(0x66FFFFFF), Offset(cx + 42f, cy), Offset(cx + 72f, cy), 1.5f, StrokeCap.Round)
        val rad = Math.toRadians(smoothAngle.toDouble())
        val dx = (cos(rad) * 34.0).toFloat()
        val dy = (sin(rad) * 34.0).toFloat()
        drawLine(color, Offset(cx - dx, cy - dy), Offset(cx + dx, cy + dy), if (isLevel) 2.5f else 1.8f, StrokeCap.Round)
        drawCircle(color, radius = 2.5f, center = Offset(cx, cy), style = Stroke(width = 1.2f))
    }
}

@Composable
fun FocusReticleOverlay(
    visible: Boolean,
    xPx: Float,
    yPx: Float,
    locked: Boolean,
    exposureNorm: Float,
    onExposureChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + scaleIn(initialScale = 1.22f, animationSpec = ExpressiveSprings.bouncy()),
        exit = fadeOut(),
        modifier = modifier
    ) {
        val placeLeft = xPx > 620f
        Row(
            modifier = Modifier.offset {
                val ox = (xPx - 104f).roundToInt().coerceAtLeast(16)
                val oy = (yPx - 104f).roundToInt().coerceAtLeast(16)
                IntOffset(ox, oy)
            },
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (placeLeft) {
                VerticalExposureControl(exposureNorm = exposureNorm, onExposureChange = onExposureChange)
                Spacer(Modifier.width(6.dp))
            }
            Box(
                modifier = Modifier
                    .size(68.dp)
                    .border(
                        width = 1.5.dp,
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
                            .size(12.dp)
                    )
                }
            }
            if (!placeLeft) {
                Spacer(Modifier.width(6.dp))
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
            .height(110.dp)
            .width(28.dp)
    ) {
        Icon(
            imageVector = CamIcons.Sun,
            contentDescription = "Экспозиция",
            tint = CamColors.CameraGold,
            modifier = Modifier.size(14.dp)
        )
        Box(
            modifier = Modifier.size(width = 28.dp, height = 90.dp),
            contentAlignment = Alignment.Center
        ) {
            Slider(
                value = exposureNorm,
                onValueChange = onExposureChange,
                modifier = Modifier
                    .width(90.dp)
                    .graphicsLayer { rotationZ = -90f },
                colors = SliderDefaults.colors(
                    thumbColor = CamColors.CameraGold,
                    activeTrackColor = CamColors.CameraGold,
                    inactiveTrackColor = CamColors.PanelActive
                )
            )
        }
    }
}

@Composable
fun CountdownOverlay(secondsLeft: Int, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = secondsLeft > 0,
        enter = fadeIn() + scaleIn(initialScale = 1.3f, animationSpec = ExpressiveSprings.bouncy()),
        exit = fadeOut() + scaleOut(targetScale = 0.78f),
        modifier = modifier
    ) {
        SolidPanel(
            shape = CamShapes.Card,
            backgroundColor = CamColors.PanelFill,
            borderColor = CamColors.CameraGold,
            borderWidth = 2.dp,
            modifier = Modifier.size(116.dp)
        ) {
            Text(
                text = secondsLeft.toString(),
                color = CamColors.CameraGold,
                fontSize = 60.sp,
                fontWeight = FontWeight.Bold,
                style = TextStyle(fontFeatureSettings = "tnum")
            )
        }
    }
}

@Composable
fun SavedToastBanner(
    message: String?,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        if (message != null) {
            SolidPanel(
                shape = CamShapes.Button,
                backgroundColor = CamColors.PanelActive,
                borderColor = CamColors.FpsGreen,
                modifier = Modifier.padding(horizontal = 16.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = CamIcons.CheckCircle,
                        contentDescription = null,
                        tint = CamColors.FpsGreen,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = message,
                        color = CamColors.TextPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }
            }
        }
    }
}
