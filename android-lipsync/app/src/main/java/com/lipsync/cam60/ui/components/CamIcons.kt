package com.lipsync.cam60.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Lightweight studio vector icon set (zero dependency on material-icons-extended).
 */
object CamIcons {
    private val White = SolidColor(Color.White)

    val ArrowBack: ImageVector by lazy {
        icon("ArrowBack") {
            path(stroke = White, strokeLineWidth = 2.1f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(19f, 12f); lineTo(5f, 12f)
                moveTo(11f, 6f); lineTo(5f, 12f); lineTo(11f, 18f)
            }
        }
    }

    val ChevronRight: ImageVector by lazy {
        icon("ChevronRight") {
            path(stroke = White, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9f, 6f); lineTo(15f, 12f); lineTo(9f, 18f)
            }
        }
    }

    val Sliders: ImageVector by lazy {
        icon("Sliders") {
            path(stroke = White, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round) {
                moveTo(4f, 6f); lineTo(10f, 6f); moveTo(14f, 6f); lineTo(20f, 6f)
                moveTo(4f, 12f); lineTo(6f, 12f); moveTo(10f, 12f); lineTo(20f, 12f)
                moveTo(4f, 18f); lineTo(14f, 18f); moveTo(18f, 18f); lineTo(20f, 18f)
                moveTo(12f, 4f); lineTo(12f, 8f)
                moveTo(8f, 10f); lineTo(8f, 14f)
                moveTo(16f, 16f); lineTo(16f, 20f)
            }
        }
    }

    val Eye: ImageVector by lazy {
        icon("Eye") {
            path(stroke = White, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(2f, 12f); curveTo(5f, 7f, 8.5f, 5f, 12f, 5f); curveTo(15.5f, 5f, 19f, 7f, 22f, 12f)
                curveTo(19f, 17f, 15.5f, 19f, 12f, 19f); curveTo(8.5f, 19f, 5f, 17f, 2f, 12f)
            }
            path(fill = White) {
                moveTo(12f, 9.5f); arcTo(2.5f, 2.5f, 0f, true, true, 11.99f, 9.5f)
            }
        }
    }

    val Sharpness: ImageVector by lazy {
        icon("Sharpness") {
            path(stroke = White, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 3f); lineTo(20f, 19f); lineTo(4f, 19f); close()
                moveTo(12f, 9f); lineTo(12f, 15f)
            }
        }
    }

    val Crop: ImageVector by lazy {
        icon("Crop") {
            path(stroke = White, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(7f, 2f); lineTo(7f, 17f); lineTo(22f, 17f)
                moveTo(2f, 7f); lineTo(17f, 7f); lineTo(17f, 22f)
            }
        }
    }

    val CameraPhoto: ImageVector by lazy {
        icon("CameraPhoto") {
            path(stroke = White, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 8f); lineTo(7.5f, 8f); lineTo(9f, 5f); lineTo(15f, 5f); lineTo(16.5f, 8f); lineTo(20f, 8f); lineTo(20f, 19f); lineTo(4f, 19f); close()
                moveTo(12f, 10f); arcTo(3.5f, 3.5f, 0f, true, true, 11.99f, 10f)
            }
        }
    }

    val Reset: ImageVector by lazy {
        icon("Reset") {
            path(stroke = White, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 12f); arcTo(8f, 8f, 0f, true, true, 6.3f, 17.6f)
                moveTo(4f, 7f); lineTo(4f, 12f); lineTo(9f, 12f)
            }
        }
    }

    val FlashOn: ImageVector by lazy {
        icon("FlashOn") {
            path(fill = White) {
                moveTo(13f, 2f); lineTo(4f, 14f); horizontalLineTo(11f); lineTo(10f, 22f); lineTo(20f, 10f); horizontalLineTo(13f); close()
            }
        }
    }

    val FlashOff: ImageVector by lazy {
        icon("FlashOff") {
            path(stroke = White, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(3f, 3f); lineTo(21f, 21f)
                moveTo(13f, 2f); lineTo(10.5f, 7f)
                moveTo(15f, 10f); lineTo(19f, 10f); lineTo(14.5f, 15.5f)
                moveTo(7.5f, 10.5f); lineTo(5f, 14f); lineTo(11f, 14f); lineTo(10f, 22f); lineTo(13f, 18.2f)
            }
        }
    }

    val RingLight: ImageVector by lazy {
        icon("RingLight") {
            path(stroke = White, strokeLineWidth = 2.1f, strokeLineCap = StrokeCap.Round) {
                moveTo(12f, 5f); arcTo(7f, 7f, 0f, true, true, 11.99f, 5f)
            }
            path(stroke = White, strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round) {
                moveTo(12f, 2f); lineTo(12f, 3f); moveTo(12f, 21f); lineTo(12f, 22f)
                moveTo(2f, 12f); lineTo(3f, 12f); moveTo(21f, 12f); lineTo(22f, 12f)
            }
        }
    }

    val Sun: ImageVector by lazy {
        icon("Sun") {
            path(fill = White) {
                moveTo(12f, 8f); arcTo(4f, 4f, 0f, true, true, 11.99f, 8f)
            }
            path(stroke = White, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round) {
                moveTo(12f, 2f); lineTo(12f, 4.5f); moveTo(12f, 19.5f); lineTo(12f, 22f)
                moveTo(2f, 12f); lineTo(4.5f, 12f); moveTo(19.5f, 12f); lineTo(22f, 12f)
                moveTo(4.9f, 4.9f); lineTo(6.7f, 6.7f); moveTo(17.3f, 17.3f); lineTo(19.1f, 19.1f)
                moveTo(19.1f, 4.9f); lineTo(17.3f, 6.7f); moveTo(6.7f, 17.3f); lineTo(4.9f, 19.1f)
            }
        }
    }

    val Lock: ImageVector by lazy {
        icon("Lock") {
            path(stroke = White, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(6f, 11f); lineTo(18f, 11f); lineTo(18f, 20f); lineTo(6f, 20f); close()
                moveTo(8.5f, 11f); lineTo(8.5f, 8f); arcTo(3.5f, 3.5f, 0f, false, true, 15.5f, 8f); lineTo(15.5f, 11f)
            }
        }
    }

    val CheckCircle: ImageVector by lazy {
        icon("CheckCircle") {
            path(stroke = White, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 3f); arcTo(9f, 9f, 0f, true, true, 11.99f, 3f)
                moveTo(8.5f, 12.2f); lineTo(11f, 14.8f); lineTo(16f, 9.5f)
            }
        }
    }

    val Close: ImageVector by lazy {
        icon("Close") {
            path(stroke = White, strokeLineWidth = 2.2f, strokeLineCap = StrokeCap.Round) {
                moveTo(6f, 6f); lineTo(18f, 18f)
                moveTo(18f, 6f); lineTo(6f, 18f)
            }
        }
    }

    val Play: ImageVector by lazy {
        icon("Play") {
            path(fill = White) {
                moveTo(7f, 5f); lineTo(19f, 12f); lineTo(7f, 19f); close()
            }
        }
    }

    val Pause: ImageVector by lazy {
        icon("Pause") {
            path(fill = White) {
                moveTo(6f, 5f); lineTo(10f, 5f); lineTo(10f, 19f); lineTo(6f, 19f); close()
                moveTo(14f, 5f); lineTo(18f, 5f); lineTo(18f, 19f); lineTo(14f, 19f); close()
            }
        }
    }

    val Replay: ImageVector by lazy {
        icon("Replay") {
            path(stroke = White, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(6f, 8f); lineTo(6f, 4f); lineTo(10f, 8f)
                moveTo(6.2f, 8f); arcTo(7f, 7f, 0f, true, true, 5.5f, 14f)
            }
        }
    }

    val Share: ImageVector by lazy {
        icon("Share") {
            path(stroke = White, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 3f); lineTo(12f, 14f)
                moveTo(8f, 7f); lineTo(12f, 3f); lineTo(16f, 7f)
                moveTo(5f, 13f); lineTo(5f, 19f); lineTo(19f, 19f); lineTo(19f, 13f)
            }
        }
    }

    val OpenInNew: ImageVector by lazy {
        icon("OpenInNew") {
            path(stroke = White, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(14f, 4f); lineTo(20f, 4f); lineTo(20f, 10f)
                moveTo(11f, 13f); lineTo(20f, 4f)
                moveTo(18f, 14f); lineTo(18f, 19f); lineTo(5f, 19f); lineTo(5f, 6f); lineTo(10f, 6f)
            }
        }
    }

    val Delete: ImageVector by lazy {
        icon("Delete") {
            path(stroke = White, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 7f); lineTo(20f, 7f)
                moveTo(9f, 4f); lineTo(15f, 4f)
                moveTo(6f, 7f); lineTo(7f, 20f); lineTo(17f, 20f); lineTo(18f, 7f)
                moveTo(10f, 11f); lineTo(10f, 16f); moveTo(14f, 11f); lineTo(14f, 16f)
            }
        }
    }

    val Flip: ImageVector by lazy {
        icon("Flip") {
            path(stroke = White, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 3f); lineTo(12f, 21f)
                moveTo(8f, 7f); lineTo(4f, 17f); lineTo(8f, 17f); close()
                moveTo(16f, 7f); lineTo(20f, 17f); lineTo(16f, 17f); close()
            }
        }
    }

    val Grid: ImageVector by lazy {
        icon("Grid") {
            path(stroke = White, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round) {
                moveTo(4f, 4f); lineTo(20f, 4f); lineTo(20f, 20f); lineTo(4f, 20f); close()
                moveTo(9.3f, 4f); lineTo(9.3f, 20f); moveTo(14.7f, 4f); lineTo(14.7f, 20f)
                moveTo(4f, 9.3f); lineTo(20f, 9.3f); moveTo(4f, 14.7f); lineTo(20f, 14.7f)
            }
        }
    }

    val Level: ImageVector by lazy {
        icon("Level") {
            path(stroke = White, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round) {
                moveTo(3f, 12f); lineTo(8f, 12f); moveTo(16f, 12f); lineTo(21f, 12f)
                moveTo(9.5f, 12f); lineTo(14.5f, 12f); moveTo(12f, 9.5f); lineTo(12f, 14.5f)
            }
        }
    }

    val Mic: ImageVector by lazy {
        icon("Mic") {
            path(stroke = White, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 3f); arcTo(3f, 3f, 0f, false, true, 15f, 6f); lineTo(15f, 11f); arcTo(3f, 3f, 0f, false, true, 9f, 11f); lineTo(9f, 6f); arcTo(3f, 3f, 0f, false, true, 12f, 3f)
                moveTo(5.5f, 11f); arcTo(6.5f, 6.5f, 0f, false, false, 18.5f, 11f)
                moveTo(12f, 17.5f); lineTo(12f, 21f); moveTo(9f, 21f); lineTo(15f, 21f)
            }
        }
    }

    val MicOff: ImageVector by lazy {
        icon("MicOff") {
            path(stroke = White, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(3f, 3f); lineTo(21f, 21f)
                moveTo(9f, 5.5f); arcTo(3f, 3f, 0f, false, true, 15f, 6f); lineTo(15f, 11f)
                moveTo(5.5f, 11f); arcTo(6.5f, 6.5f, 0f, false, false, 16.5f, 15.6f)
                moveTo(12f, 17.5f); lineTo(12f, 21f)
            }
        }
    }

    val Speed: ImageVector by lazy {
        icon("Speed") {
            path(stroke = White, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round) {
                moveTo(4f, 16f); arcTo(8.5f, 8.5f, 0f, true, true, 20f, 16f)
                moveTo(12f, 15f); lineTo(16.5f, 9.5f)
            }
        }
    }

    val HalDiag: ImageVector by lazy {
        icon("HalDiag") {
            path(stroke = White, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(3f, 12f); lineTo(7f, 12f); lineTo(10f, 5f); lineTo(14f, 19f); lineTo(17f, 12f); lineTo(21f, 12f)
            }
        }
    }

    val Timer: ImageVector by lazy {
        icon("Timer") {
            path(stroke = White, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round) {
                moveTo(9f, 2f); lineTo(15f, 2f)
                moveTo(12f, 5f); arcTo(8f, 8f, 0f, true, true, 11.99f, 5f)
                moveTo(12f, 13f); lineTo(15.5f, 9.5f)
            }
        }
    }

    val AutoStop: ImageVector by lazy {
        icon("AutoStop") {
            path(stroke = White, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round) {
                moveTo(12f, 4f); arcTo(8f, 8f, 0f, true, true, 11.99f, 4f)
            }
            path(fill = White) {
                moveTo(9f, 9f); lineTo(15f, 9f); lineTo(15f, 15f); lineTo(9f, 15f); close()
            }
        }
    }

    val CameraSwitch: ImageVector by lazy {
        icon("CameraSwitch") {
            path(stroke = White, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 10f); arcTo(8f, 8f, 0f, false, true, 18.2f, 6.8f)
                moveTo(18.5f, 3.5f); lineTo(18.5f, 7.5f); lineTo(14.5f, 7.5f)
                moveTo(20f, 14f); arcTo(8f, 8f, 0f, false, true, 5.8f, 17.2f)
                moveTo(5.5f, 20.5f); lineTo(5.5f, 16.5f); lineTo(9.5f, 16.5f)
            }
        }
    }

    val Copy: ImageVector by lazy {
        icon("Copy") {
            path(stroke = White, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9f, 9f); lineTo(19f, 9f); lineTo(19f, 20f); lineTo(9f, 20f); close()
                moveTo(5f, 15f); lineTo(5f, 5f); lineTo(15f, 5f)
            }
        }
    }

    val Videocam: ImageVector by lazy {
        icon("Videocam") {
            path(stroke = White, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(3f, 7f); lineTo(15f, 7f); lineTo(15f, 17f); lineTo(3f, 17f); close()
                moveTo(15f, 10.5f); lineTo(21f, 7.5f); lineTo(21f, 16.5f); lineTo(15f, 13.5f)
            }
        }
    }

    val SkipPrev: ImageVector by lazy {
        icon("SkipPrev") {
            path(fill = White) {
                moveTo(6f, 6f); lineTo(8f, 6f); lineTo(8f, 18f); lineTo(6f, 18f); close()
                moveTo(18f, 6f); lineTo(9f, 12f); lineTo(18f, 18f); close()
            }
        }
    }

    val MusicNote: ImageVector by lazy {
        icon("MusicNote") {
            path(stroke = White, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9f, 18f); lineTo(9f, 5f); lineTo(19f, 3f); lineTo(19f, 16f)
            }
            path(fill = White) {
                moveTo(9f, 18f); arcTo(3f, 2.5f, 0f, true, true, 8.99f, 18f)
                moveTo(19f, 16f); arcTo(3f, 2.5f, 0f, true, true, 18.99f, 16f)
            }
        }
    }

    val Settings: ImageVector by lazy {
        icon("Settings") {
            path(stroke = White, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round) {
                moveTo(12f, 8.5f); arcTo(3.5f, 3.5f, 0f, true, true, 11.99f, 8.5f)
                moveTo(12f, 2.5f); lineTo(12f, 5f); moveTo(12f, 19f); lineTo(12f, 21.5f)
                moveTo(2.5f, 12f); lineTo(5f, 12f); moveTo(19f, 12f); lineTo(21.5f, 12f)
                moveTo(5.3f, 5.3f); lineTo(7.1f, 7.1f); moveTo(16.9f, 16.9f); lineTo(18.7f, 18.7f)
                moveTo(18.7f, 5.3f); lineTo(16.9f, 7.1f); moveTo(7.1f, 16.9f); lineTo(5.3f, 18.7f)
            }
        }
    }

    val Menu: ImageVector by lazy {
        icon("Menu") {
            path(stroke = White, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round) {
                moveTo(4f, 7f); lineTo(20f, 7f)
                moveTo(4f, 12f); lineTo(20f, 12f)
                moveTo(4f, 17f); lineTo(20f, 17f)
            }
        }
    }

    val Minus: ImageVector by lazy {
        icon("Minus") {
            path(stroke = White, strokeLineWidth = 2.2f, strokeLineCap = StrokeCap.Round) {
                moveTo(6f, 12f); lineTo(18f, 12f)
            }
        }
    }

    val Plus: ImageVector by lazy {
        icon("Plus") {
            path(stroke = White, strokeLineWidth = 2.2f, strokeLineCap = StrokeCap.Round) {
                moveTo(12f, 6f); lineTo(12f, 18f)
                moveTo(6f, 12f); lineTo(18f, 12f)
            }
        }
    }

    private fun icon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector {
        return ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply(block).build()
    }
}
