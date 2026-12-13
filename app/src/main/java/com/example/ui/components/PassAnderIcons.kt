package com.example.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Lightweight bundled Material-style vector icons so PassAnder avoids shipping
 * the massive `material-icons-extended` DEX library.
 */
object PassAnderIcons {
    private val fillBrush = SolidColor(Color.Black)

    val Brightness6: ImageVector by lazy {
        vectorIcon("Brightness6") {
            path(fill = fillBrush) {
                moveTo(20f, 15.31f); lineTo(23.31f, 12f); lineTo(20f, 8.69f); lineTo(20f, 4f); lineTo(15.31f, 4f)
                lineTo(12f, 0.69f); lineTo(8.69f, 4f); lineTo(4f, 4f); lineTo(4f, 8.69f); lineTo(0.69f, 12f)
                lineTo(4f, 15.31f); lineTo(4f, 20f); lineTo(8.69f, 20f); lineTo(12f, 23.31f); lineTo(15.31f, 20f)
                lineTo(20f, 20f); close()
                moveTo(12f, 18f); lineTo(12f, 6f)
                arcToRelative(6f, 6f, 0f, false, true, 0f, 12f); close()
            }
        }
    }

    val ChevronRight: ImageVector by lazy {
        vectorIcon("ChevronRight") {
            path(fill = fillBrush) {
                moveTo(10f, 6f); lineTo(8.59f, 7.41f); lineTo(13.17f, 12f)
                lineTo(8.59f, 16.59f); lineTo(10f, 18f); lineTo(16f, 12f); close()
            }
        }
    }

    val CloudQueue: ImageVector by lazy {
        vectorIcon("CloudQueue") {
            path(fill = fillBrush) {
                moveTo(19.35f, 10.04f)
                curveTo(18.67f, 6.59f, 15.64f, 4f, 12f, 4f)
                curveTo(9.11f, 4f, 6.6f, 5.64f, 5.35f, 8.04f)
                curveTo(2.34f, 8.36f, 0f, 10.91f, 0f, 14f)
                curveToRelative(0f, 3.31f, 2.69f, 6f, 6f, 6f)
                horizontalLineToRelative(13f)
                curveToRelative(2.76f, 0f, 5f, -2.24f, 5f, -5f)
                curveToRelative(0f, -2.64f, -2.05f, -4.78f, -4.65f, -4.96f); close()
                moveTo(19f, 18f); horizontalLineTo(6f)
                curveToRelative(-2.21f, 0f, -4f, -1.79f, -4f, -4f)
                reflectiveCurveToRelative(1.79f, -4f, 4f, -4f)
                horizontalLineToRelative(0.71f)
                curveTo(7.37f, 7.69f, 9.48f, 6f, 12f, 6f)
                curveToRelative(3.04f, 0f, 5.5f, 2.46f, 5.5f, 5.5f)
                verticalLineToRelative(0.5f)
                horizontalLineTo(19f)
                curveToRelative(1.66f, 0f, 3f, 1.34f, 3f, 3f)
                reflectiveCurveToRelative(-1.34f, 3f, -3f, 3f); close()
            }
        }
    }

    val ContentCopy: ImageVector by lazy {
        vectorIcon("ContentCopy") {
            path(fill = fillBrush) {
                moveTo(16f, 1f); horizontalLineTo(4f)
                curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f); verticalLineToRelative(14f)
                horizontalLineToRelative(2f); verticalLineTo(3f); horizontalLineToRelative(12f); verticalLineTo(1f); close()
                moveTo(19f, 5f); horizontalLineTo(8f)
                curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f); verticalLineToRelative(14f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(11f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineTo(7f)
                curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f); close()
                moveTo(19f, 21f); horizontalLineTo(8f); verticalLineTo(7f); horizontalLineToRelative(11f); verticalLineToRelative(14f); close()
            }
        }
    }

    val Devices: ImageVector by lazy {
        vectorIcon("Devices") {
            path(fill = fillBrush) {
                moveTo(4f, 6f); horizontalLineToRelative(18f); verticalLineTo(4f); horizontalLineTo(4f)
                curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f); verticalLineToRelative(11f); horizontalLineTo(0f)
                verticalLineToRelative(3f); horizontalLineToRelative(14f); verticalLineToRelative(-3f); horizontalLineTo(4f); verticalLineTo(6f); close()
                moveTo(23f, 8f); horizontalLineToRelative(-6f)
                curveToRelative(-0.55f, 0f, -1f, 0.45f, -1f, 1f); verticalLineToRelative(10f)
                curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f); horizontalLineToRelative(6f)
                curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f); verticalLineTo(9f)
                curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f); close()
                moveTo(22f, 17f); horizontalLineToRelative(-4f); verticalLineToRelative(-7f); horizontalLineToRelative(4f); verticalLineToRelative(7f); close()
            }
        }
    }

    val Emergency: ImageVector by lazy {
        vectorIcon("Emergency") {
            path(fill = fillBrush) {
                moveTo(12f, 2f); lineTo(4.5f, 20.29f); lineTo(5.21f, 21f); lineTo(12f, 18f); lineTo(18.79f, 21f); lineTo(19.5f, 20.29f); close()
            }
        }
    }

    val EnhancedEncryption: ImageVector by lazy {
        vectorIcon("EnhancedEncryption") {
            path(fill = fillBrush) {
                moveTo(18f, 8f); horizontalLineToRelative(-1f); verticalLineTo(6f)
                curveToRelative(0f, -2.76f, -2.24f, -5f, -5f, -5f); reflectiveCurveTo(7f, 3.24f, 7f, 6f)
                verticalLineToRelative(2f); horizontalLineTo(6f)
                curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f); verticalLineToRelative(10f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(12f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineTo(10f)
                curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f); close()
                moveTo(8.9f, 6f); curveToRelative(0f, -1.71f, 1.39f, -3.1f, 3.1f, -3.1f)
                reflectiveCurveToRelative(3.1f, 1.39f, 3.1f, 3.1f); verticalLineToRelative(2f); horizontalLineTo(8.9f); verticalLineTo(6f); close()
                moveTo(16f, 16f); horizontalLineToRelative(-3f); verticalLineToRelative(3f); horizontalLineToRelative(-2f); verticalLineToRelative(-3f)
                horizontalLineTo(8f); verticalLineToRelative(-2f); horizontalLineToRelative(3f); verticalLineToRelative(-3f); horizontalLineToRelative(2f)
                verticalLineToRelative(3f); horizontalLineToRelative(3f); verticalLineToRelative(2f); close()
            }
        }
    }

    val Fingerprint: ImageVector by lazy {
        vectorIcon("Fingerprint") {
            path(
                stroke = fillBrush,
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 11f); verticalLineTo(17f)
                moveTo(9f, 15f); verticalLineTo(12f); curveToRelative(0f, -1.66f, 1.34f, -3f, 3f, -3f); curveToRelative(1.66f, 0f, 3f, 1.34f, 3f, 3f); verticalLineTo(16f)
                moveTo(6.5f, 16f); verticalLineTo(12f); curveToRelative(0f, -3.04f, 2.46f, -5.5f, 5.5f, -5.5f); curveToRelative(3.04f, 0f, 5.5f, 2.46f, 5.5f, 5.5f); verticalLineTo(15f)
                moveTo(4f, 13f); verticalLineTo(12f); curveToRelative(0f, -4.42f, 3.58f, -8f, 8f, -8f); curveToRelative(4.42f, 0f, 8f, 3.58f, 8f, 8f); verticalLineTo(13f)
            }
        }
    }

    val Folder: ImageVector by lazy {
        vectorIcon("Folder") {
            path(fill = fillBrush) {
                moveTo(10f, 4f); horizontalLineTo(4f)
                curveToRelative(-1.1f, 0f, -1.99f, 0.9f, -1.99f, 2f); lineTo(2f, 18f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(16f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineTo(8f)
                curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f); horizontalLineToRelative(-8f); lineTo(10f, 4f); close()
            }
        }
    }

    val History: ImageVector by lazy {
        vectorIcon("History") {
            path(fill = fillBrush) {
                moveTo(13f, 3f); curveToRelative(-4.97f, 0f, -9f, 4.03f, -9f, 9f); horizontalLineTo(1f)
                lineToRelative(3.89f, 3.89f); lineToRelative(0.07f, 0.14f); lineTo(9f, 12f); horizontalLineTo(6f)
                curveToRelative(0f, -3.87f, 3.13f, -7f, 7f, -7f); reflectiveCurveToRelative(7f, 3.13f, 7f, 7f)
                reflectiveCurveToRelative(-3.13f, 7f, -7f, 7f)
                curveToRelative(-1.93f, 0f, -3.68f, -0.79f, -4.94f, -2.06f); lineToRelative(-1.42f, 1.42f)
                curveTo(8.27f, 19.99f, 10.51f, 21f, 13f, 21f)
                curveToRelative(4.97f, 0f, 9f, -4.03f, 9f, -9f); reflectiveCurveToRelative(-4.03f, -9f, -9f, -9f); close()
                moveTo(12f, 8f); verticalLineToRelative(5f); lineToRelative(4.28f, 2.54f); lineToRelative(0.72f, -1.21f)
                lineToRelative(-3.5f, -2.08f); verticalLineTo(8f); horizontalLineTo(12f); close()
            }
        }
    }

    val Key: ImageVector by lazy {
        vectorIcon("Key") {
            path(fill = fillBrush) {
                moveTo(12.65f, 10f); curveTo(11.83f, 7.67f, 9.61f, 6f, 7f, 6f)
                curveToRelative(-3.31f, 0f, -6f, 2.69f, -6f, 6f); reflectiveCurveToRelative(2.69f, 6f, 6f, 6f)
                curveToRelative(2.61f, 0f, 4.83f, -1.67f, 5.65f, -4f); horizontalLineTo(17f); verticalLineToRelative(4f)
                horizontalLineToRelative(4f); verticalLineToRelative(-4f); horizontalLineToRelative(2f); verticalLineToRelative(-4f)
                horizontalLineTo(12.65f); close()
                moveTo(7f, 14f); curveToRelative(-1.1f, 0f, -2f, -0.9f, -2f, -2f)
                reflectiveCurveToRelative(0.9f, -2f, 2f, -2f); reflectiveCurveToRelative(2f, 0.9f, 2f, 2f)
                reflectiveCurveToRelative(-0.9f, 2f, -2f, 2f); close()
            }
        }
    }

    val KeyOff: ImageVector by lazy {
        vectorIcon("KeyOff") {
            path(fill = fillBrush) {
                moveTo(17f, 10f); horizontalLineToRelative(-4.35f); curveToRelative(-0.18f, -0.52f, -0.44f, -1f, -0.76f, -1.44f)
                lineTo(13.34f, 10f); horizontalLineTo(17f); close()
                moveTo(2.81f, 2.81f); lineTo(1.39f, 4.22f); lineToRelative(2.39f, 2.39f)
                curveTo(2.07f, 7.66f, 1f, 9.69f, 1f, 12f); curveToRelative(0f, 3.31f, 2.69f, 6f, 6f, 6f)
                curveToRelative(2.61f, 0f, 4.83f, -1.67f, 5.65f, -4f); horizontalLineToRelative(0.52f); lineToRelative(6.61f, 6.61f)
                lineToRelative(1.41f, -1.41f); lineTo(2.81f, 2.81f); close()
                moveTo(7f, 14f); curveToRelative(-1.1f, 0f, -2f, -0.9f, -2f, -2f); curveToRelative(0f, -0.32f, 0.08f, -0.62f, 0.21f, -0.89f)
                lineToRelative(2.68f, 2.68f); curveTo(7.62f, 13.92f, 7.32f, 14f, 7f, 14f); close()
                moveTo(19f, 14f); verticalLineToRelative(2.83f); lineToRelative(2f, 2f); verticalLineTo(14f); horizontalLineToRelative(2f)
                verticalLineToRelative(-4f); horizontalLineToRelative(-6f); verticalLineToRelative(2.83f); lineToRelative(1.17f, 1.17f); horizontalLineTo(19f); close()
            }
        }
    }

    val Language: ImageVector by lazy {
        vectorIcon("Language") {
            path(fill = fillBrush) {
                moveTo(11.99f, 2f); curveTo(6.47f, 2f, 2f, 6.48f, 2f, 12f); reflectiveCurveToRelative(4.47f, 10f, 9.99f, 10f)
                curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f); reflectiveCurveTo(17.52f, 2f, 11.99f, 2f); close()
                moveTo(18.92f, 8f); horizontalLineToRelative(-2.95f)
                curveToRelative(-0.32f, -1.25f, -0.78f, -2.45f, -1.38f, -3.56f)
                curveToRelative(1.84f, 0.63f, 3.37f, 1.91f, 4.33f, 3.56f); close()
                moveTo(12f, 4.04f); curveToRelative(0.83f, 1.2f, 1.48f, 2.53f, 1.91f, 3.96f); horizontalLineToRelative(-3.82f)
                curveToRelative(0.43f, -1.43f, 1.08f, -2.76f, 1.91f, -3.96f); close()
                moveTo(4.26f, 14f); curveTo(4.1f, 13.36f, 4f, 12.69f, 4f, 12f); reflectiveCurveToRelative(0.1f, -1.36f, 0.26f, -2f)
                horizontalLineToRelative(3.38f); curveToRelative(-0.08f, 0.66f, -0.14f, 1.32f, -0.14f, 2f)
                reflectiveCurveToRelative(0.06f, 1.34f, 0.14f, 2f); horizontalLineTo(4.26f); close()
                moveTo(5.08f, 16f); horizontalLineToRelative(2.95f)
                curveToRelative(0.32f, 1.25f, 0.78f, 2.45f, 1.38f, 3.56f)
                curveToRelative(-1.84f, -0.63f, -3.37f, -1.9f, -4.33f, -3.56f); close()
                moveTo(8.03f, 8f); horizontalLineTo(5.08f)
                curveToRelative(0.96f, -1.66f, 2.49f, -2.93f, 4.33f, -3.56f)
                curveTo(8.81f, 5.55f, 8.35f, 6.75f, 8.03f, 8f); close()
                moveTo(12f, 19.96f); curveToRelative(-0.83f, -1.2f, -1.48f, -2.53f, -1.91f, -3.96f); horizontalLineToRelative(3.82f)
                curveToRelative(-0.43f, 1.43f, -1.08f, 2.76f, -1.91f, 3.96f); close()
                moveTo(14.34f, 14f); horizontalLineTo(9.66f)
                curveToRelative(-0.09f, -0.66f, -0.16f, -1.32f, -0.16f, -2f); reflectiveCurveToRelative(0.07f, -1.35f, 0.16f, -2f)
                horizontalLineToRelative(4.68f); curveToRelative(0.09f, 0.65f, 0.16f, 1.32f, 0.16f, 2f); reflectiveCurveToRelative(-0.07f, 1.34f, -0.16f, 2f); close()
                moveTo(14.59f, 19.56f); curveToRelative(0.6f, -1.11f, 1.06f, -2.31f, 1.38f, -3.56f); horizontalLineToRelative(2.95f)
                curveToRelative(-0.96f, 1.65f, -2.49f, 2.93f, -4.33f, 3.56f); close()
                moveTo(16.36f, 14f); curveToRelative(0.08f, -0.66f, 0.14f, -1.32f, 0.14f, -2f)
                reflectiveCurveToRelative(-0.06f, -1.34f, -0.14f, -2f); horizontalLineToRelative(3.38f)
                curveToRelative(0.16f, 0.64f, 0.26f, 1.31f, 0.26f, 2f); reflectiveCurveToRelative(-0.1f, 1.36f, -0.26f, 2f); horizontalLineToRelative(-3.38f); close()
            }
        }
    }

    val LockOpen: ImageVector by lazy {
        vectorIcon("LockOpen") {
            path(fill = fillBrush) {
                moveTo(12f, 17f); curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); reflectiveCurveToRelative(-0.9f, -2f, -2f, -2f)
                reflectiveCurveToRelative(-2f, 0.9f, -2f, 2f); reflectiveCurveToRelative(0.9f, 2f, 2f, 2f); close()
                moveTo(18f, 8f); horizontalLineToRelative(-1f); verticalLineTo(6f)
                curveToRelative(0f, -2.76f, -2.24f, -5f, -5f, -5f); reflectiveCurveTo(7f, 3.24f, 7f, 6f)
                horizontalLineToRelative(1.9f); curveToRelative(0f, -1.71f, 1.39f, -3.1f, 3.1f, -3.1f)
                curveToRelative(1.71f, 0f, 3.1f, 1.39f, 3.1f, 3.1f); verticalLineToRelative(2f); horizontalLineTo(6f)
                curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f); verticalLineToRelative(10f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(12f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineTo(10f)
                curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f); close()
                moveTo(18f, 20f); horizontalLineTo(6f); verticalLineTo(10f); horizontalLineToRelative(12f); verticalLineToRelative(10f); close()
            }
        }
    }

    val LockPerson: ImageVector by lazy {
        vectorIcon("LockPerson") {
            path(fill = fillBrush) {
                moveTo(18f, 8f); horizontalLineToRelative(-1f); verticalLineTo(6f)
                curveToRelative(0f, -2.76f, -2.24f, -5f, -5f, -5f); reflectiveCurveTo(7f, 3.24f, 7f, 6f)
                verticalLineToRelative(2f); horizontalLineTo(6f)
                curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f); verticalLineToRelative(10f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(12f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineTo(10f)
                curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f); close()
                moveTo(12f, 3f); curveToRelative(1.66f, 0f, 3f, 1.34f, 3f, 3f); verticalLineToRelative(2f); horizontalLineTo(9f)
                verticalLineTo(6f); curveToRelative(0f, -1.66f, 1.34f, -3f, 3f, -3f); close()
                moveTo(12f, 17f); curveToRelative(-1.1f, 0f, -2f, -0.9f, -2f, -2f); reflectiveCurveToRelative(0.9f, -2f, 2f, -2f)
                reflectiveCurveToRelative(2f, 0.9f, 2f, 2f); reflectiveCurveToRelative(-0.9f, 2f, -2f, 2f); close()
            }
        }
    }

    val Logout: ImageVector by lazy {
        vectorIcon("Logout", autoMirror = true) {
            path(fill = fillBrush) {
                moveTo(17f, 7f); lineToRelative(-1.41f, 1.41f); lineTo(18.17f, 11f); horizontalLineTo(8f); verticalLineToRelative(2f)
                horizontalLineToRelative(10.17f); lineToRelative(-2.58f, 2.58f); lineTo(17f, 17f); lineToRelative(5f, -5f); close()
                moveTo(4f, 5f); horizontalLineToRelative(8f); verticalLineTo(3f); horizontalLineTo(4f)
                curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f); verticalLineToRelative(14f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(8f); verticalLineToRelative(-2f); horizontalLineTo(4f); verticalLineTo(5f); close()
            }
        }
    }

    val MarkEmailRead: ImageVector by lazy {
        vectorIcon("MarkEmailRead") {
            path(fill = fillBrush) {
                moveTo(12f, 19f); curveToRelative(0f, -3.87f, 3.13f, -7f, 7f, -7f)
                curveToRelative(1.08f, 0f, 2.09f, 0.25f, 3f, 0.68f); verticalLineTo(6f)
                curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f); horizontalLineTo(4f)
                curveTo(2.9f, 4f, 2f, 4.9f, 2f, 6f); verticalLineToRelative(12f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(8.08f)
                curveTo(12.03f, 19.67f, 12f, 19.34f, 12f, 19f); close()
                moveTo(4f, 6f); lineToRelative(8f, 5f); lineToRelative(8f, -5f); verticalLineToRelative(2f); lineToRelative(-8f, 5f); lineToRelative(-8f, -5f); verticalLineTo(6f); close()
                moveTo(17.34f, 22f); lineToRelative(-3.54f, -3.54f); lineToRelative(1.41f, -1.41f)
                lineToRelative(2.12f, 2.12f); lineToRelative(4.24f, -4.24f); lineTo(23f, 16.34f); lineTo(17.34f, 22f); close()
            }
        }
    }

    val Notes: ImageVector by lazy {
        vectorIcon("Notes", autoMirror = true) {
            path(fill = fillBrush) {
                moveTo(3f, 18f); horizontalLineToRelative(12f); verticalLineToRelative(-2f); horizontalLineTo(3f); verticalLineToRelative(2f); close()
                moveTo(3f, 6f); verticalLineToRelative(2f); horizontalLineToRelative(18f); verticalLineTo(6f); horizontalLineTo(3f); close()
                moveTo(3f, 13f); horizontalLineToRelative(18f); verticalLineToRelative(-2f); horizontalLineTo(3f); verticalLineToRelative(2f); close()
            }
        }
    }

    val NotificationsActive: ImageVector by lazy {
        vectorIcon("NotificationsActive") {
            path(fill = fillBrush) {
                moveTo(12f, 22f); curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); horizontalLineToRelative(-4f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); close()
                moveTo(18f, 16f); verticalLineToRelative(-5f); curveToRelative(0f, -3.07f, -1.63f, -5.64f, -4.5f, -6.32f)
                verticalLineTo(4f); curveToRelative(0f, -0.83f, -0.67f, -1.5f, -1.5f, -1.5f); reflectiveCurveTo(10.5f, 3.17f, 10.5f, 4f)
                verticalLineToRelative(0.68f); curveTo(7.64f, 5.36f, 6f, 7.92f, 6f, 11f); verticalLineToRelative(5f)
                lineToRelative(-2f, 2f); verticalLineToRelative(1f); horizontalLineToRelative(16f); verticalLineToRelative(-1f); lineToRelative(-2f, -2f); close()
            }
        }
    }

    val Password: ImageVector by lazy {
        vectorIcon("Password") {
            path(fill = fillBrush) {
                moveTo(2f, 17f); horizontalLineToRelative(20f); verticalLineToRelative(2f); horizontalLineTo(2f); close()
                moveTo(4.5f, 11f); curveToRelative(0.83f, 0f, 1.5f, 0.67f, 1.5f, 1.5f); reflectiveCurveTo(5.33f, 14f, 4.5f, 14f)
                reflectiveCurveTo(3f, 13.33f, 3f, 12.5f); reflectiveCurveTo(3.67f, 11f, 4.5f, 11f); close()
                moveTo(12f, 11f); curveToRelative(0.83f, 0f, 1.5f, 0.67f, 1.5f, 1.5f); reflectiveCurveTo(12.83f, 14f, 12f, 14f)
                reflectiveCurveToRelative(-1.5f, -0.67f, -1.5f, -1.5f); reflectiveCurveTo(11.17f, 11f, 12f, 11f); close()
                moveTo(19.5f, 11f); curveToRelative(0.83f, 0f, 1.5f, 0.67f, 1.5f, 1.5f); reflectiveCurveTo(20.33f, 14f, 19.5f, 14f)
                reflectiveCurveTo(18f, 13.33f, 18f, 12.5f); reflectiveCurveTo(18.67f, 11f, 19.5f, 11f); close()
            }
        }
    }

    val PhonelinkLock: ImageVector by lazy {
        vectorIcon("PhonelinkLock") {
            path(fill = fillBrush) {
                moveTo(19f, 1f); horizontalLineTo(9f)
                curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f); verticalLineToRelative(3f); horizontalLineToRelative(2f); verticalLineTo(4f)
                horizontalLineToRelative(10f); verticalLineToRelative(16f); horizontalLineTo(9f); verticalLineToRelative(-2f); horizontalLineTo(7f); verticalLineToRelative(3f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(10f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineTo(3f)
                curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f); close()
                moveTo(10.8f, 11f); verticalLineTo(9.5f)
                curveTo(10.8f, 8.1f, 9.4f, 7f, 8f, 7f); reflectiveCurveTo(5.2f, 8.1f, 5.2f, 9.5f); verticalLineTo(11f)
                curveTo(4.6f, 11f, 4f, 11.6f, 4f, 12.2f); verticalLineToRelative(3.5f)
                curveTo(4f, 16.4f, 4.6f, 17f, 5.2f, 17f); horizontalLineToRelative(5.5f)
                curveToRelative(0.7f, 0f, 1.3f, -0.6f, 1.3f, -1.2f); verticalLineToRelative(-3.5f)
                curveToRelative(0f, -0.7f, -0.6f, -1.3f, -1.2f, -1.3f); close()
                moveTo(9.5f, 11f); horizontalLineToRelative(-3f); verticalLineTo(9.5f)
                curveToRelative(0f, -0.8f, 0.7f, -1.3f, 1.5f, -1.3f); reflectiveCurveToRelative(1.5f, 0.5f, 1.5f, 1.3f); verticalLineTo(11f); close()
            }
        }
    }

    val QrCode2: ImageVector by lazy {
        vectorIcon("QrCode2") {
            path(fill = fillBrush) {
                moveTo(15f, 21f); horizontalLineToRelative(-2f); verticalLineToRelative(-2f); horizontalLineToRelative(2f); verticalLineToRelative(2f); close()
                moveTo(13f, 14f); horizontalLineToRelative(-2f); verticalLineToRelative(5f); horizontalLineToRelative(2f); verticalLineToRelative(-5f); close()
                moveTo(21f, 12f); horizontalLineToRelative(-2f); verticalLineToRelative(4f); horizontalLineToRelative(2f); verticalLineToRelative(-4f); close()
                moveTo(19f, 10f); horizontalLineToRelative(-2f); verticalLineToRelative(2f); horizontalLineToRelative(2f); verticalLineToRelative(-2f); close()
                moveTo(7f, 12f); horizontalLineTo(5f); verticalLineToRelative(2f); horizontalLineToRelative(2f); verticalLineToRelative(-2f); close()
                moveTo(5f, 10f); horizontalLineTo(3f); verticalLineToRelative(2f); horizontalLineToRelative(2f); verticalLineToRelative(-2f); close()
                moveTo(12f, 5f); horizontalLineToRelative(2f); verticalLineTo(3f); horizontalLineToRelative(-2f); verticalLineToRelative(2f); close()
                moveTo(4.5f, 4.5f); verticalLineToRelative(3f); horizontalLineToRelative(3f); verticalLineToRelative(-3f); horizontalLineToRelative(-3f); close()
                moveTo(9f, 9f); horizontalLineTo(3f); verticalLineTo(3f); horizontalLineToRelative(6f); verticalLineToRelative(6f); close()
                moveTo(4.5f, 16.5f); verticalLineToRelative(3f); horizontalLineToRelative(3f); verticalLineToRelative(-3f); horizontalLineToRelative(-3f); close()
                moveTo(9f, 21f); horizontalLineTo(3f); verticalLineToRelative(-6f); horizontalLineToRelative(6f); verticalLineToRelative(6f); close()
                moveTo(16.5f, 4.5f); verticalLineToRelative(3f); horizontalLineToRelative(3f); verticalLineToRelative(-3f); horizontalLineToRelative(-3f); close()
                moveTo(21f, 9f); horizontalLineToRelative(-6f); verticalLineTo(3f); horizontalLineToRelative(6f); verticalLineToRelative(6f); close()
                moveTo(19f, 19f); verticalLineToRelative(-3f); horizontalLineToRelative(-4f); verticalLineToRelative(2f); horizontalLineToRelative(2f); verticalLineToRelative(3f); horizontalLineToRelative(4f); verticalLineToRelative(-2f); horizontalLineToRelative(-2f); close()
                moveTo(17f, 12f); horizontalLineToRelative(-4f); verticalLineToRelative(2f); horizontalLineToRelative(4f); verticalLineToRelative(-2f); close()
                moveTo(13f, 10f); horizontalLineTo(7f); verticalLineToRelative(2f); horizontalLineToRelative(2f); verticalLineToRelative(2f); horizontalLineToRelative(2f); verticalLineToRelative(-2f); horizontalLineToRelative(2f); verticalLineToRelative(-2f); close()
                moveTo(14f, 9f); verticalLineTo(7f); horizontalLineToRelative(-2f); verticalLineTo(5f); horizontalLineToRelative(-2f); verticalLineToRelative(4f); horizontalLineToRelative(4f); close()
            }
        }
    }

    val QrCodeScanner: ImageVector by lazy {
        vectorIcon("QrCodeScanner") {
            path(fill = fillBrush) {
                moveTo(9.5f, 6.5f); verticalLineToRelative(3f); horizontalLineToRelative(-3f); verticalLineToRelative(-3f); horizontalLineToRelative(3f); close()
                moveTo(11f, 5f); horizontalLineTo(5f); verticalLineToRelative(6f); horizontalLineToRelative(6f); verticalLineTo(5f); close()
                moveTo(9.5f, 14.5f); verticalLineToRelative(3f); horizontalLineToRelative(-3f); verticalLineToRelative(-3f); horizontalLineToRelative(3f); close()
                moveTo(11f, 13f); horizontalLineTo(5f); verticalLineToRelative(6f); horizontalLineToRelative(6f); verticalLineToRelative(-6f); close()
                moveTo(17.5f, 6.5f); verticalLineToRelative(3f); horizontalLineToRelative(-3f); verticalLineToRelative(-3f); horizontalLineToRelative(3f); close()
                moveTo(19f, 5f); horizontalLineToRelative(-6f); verticalLineToRelative(6f); horizontalLineToRelative(6f); verticalLineTo(5f); close()
                moveTo(21f, 2f); verticalLineToRelative(4f); horizontalLineToRelative(-2f); verticalLineTo(4f); horizontalLineToRelative(-2f); verticalLineTo(2f); horizontalLineToRelative(4f); close()
                moveTo(21f, 18f); verticalLineToRelative(4f); horizontalLineToRelative(-4f); verticalLineToRelative(-2f); horizontalLineToRelative(2f); verticalLineToRelative(-2f); horizontalLineToRelative(2f); close()
                moveTo(3f, 6f); horizontalLineTo(1f); verticalLineTo(2f); horizontalLineToRelative(4f); verticalLineToRelative(2f); horizontalLineTo(3f); verticalLineToRelative(2f); close()
                moveTo(1f, 18f); horizontalLineToRelative(2f); verticalLineToRelative(2f); horizontalLineToRelative(2f); verticalLineToRelative(2f); horizontalLineTo(1f); verticalLineToRelative(-4f); close()
                moveTo(13f, 13f); horizontalLineToRelative(2f); verticalLineToRelative(2f); horizontalLineToRelative(-2f); close()
                moveTo(15f, 15f); horizontalLineToRelative(2f); verticalLineToRelative(2f); horizontalLineToRelative(-2f); close()
                moveTo(17f, 13f); horizontalLineToRelative(2f); verticalLineToRelative(2f); horizontalLineToRelative(-2f); close()
                moveTo(17f, 17f); horizontalLineToRelative(2f); verticalLineToRelative(2f); horizontalLineToRelative(-2f); close()
                moveTo(13f, 17f); horizontalLineToRelative(2f); verticalLineToRelative(2f); horizontalLineToRelative(-2f); close()
            }
        }
    }

    val Restore: ImageVector by lazy {
        vectorIcon("Restore") {
            path(fill = fillBrush) {
                moveTo(13f, 3f); curveToRelative(-4.97f, 0f, -9f, 4.03f, -9f, 9f); horizontalLineTo(1f)
                lineToRelative(3.89f, 3.89f); lineToRelative(0.07f, 0.14f); lineTo(9f, 12f); horizontalLineTo(6f)
                curveToRelative(0f, -3.87f, 3.13f, -7f, 7f, -7f); reflectiveCurveToRelative(7f, 3.13f, 7f, 7f)
                reflectiveCurveToRelative(-3.13f, 7f, -7f, 7f)
                curveToRelative(-1.93f, 0f, -3.68f, -0.79f, -4.94f, -2.06f); lineToRelative(-1.42f, 1.42f)
                curveTo(8.27f, 19.99f, 10.51f, 21f, 13f, 21f)
                curveToRelative(4.97f, 0f, 9f, -4.03f, 9f, -9f); reflectiveCurveToRelative(-4.03f, -9f, -9f, -9f); close()
                moveTo(12f, 8f); verticalLineToRelative(5f); lineToRelative(4.28f, 2.54f); lineToRelative(0.72f, -1.21f)
                lineToRelative(-3.5f, -2.08f); verticalLineTo(8f); horizontalLineTo(12f); close()
            }
        }
    }

    val Security: ImageVector by lazy {
        vectorIcon("Security") {
            path(fill = fillBrush) {
                moveTo(12f, 1f); lineTo(3f, 5f); verticalLineToRelative(6f)
                curveToRelative(0f, 5.55f, 3.84f, 10.74f, 9f, 12f)
                curveToRelative(5.16f, -1.26f, 9f, -6.45f, 9f, -12f); verticalLineTo(5f); lineTo(12f, 1f); close()
                moveTo(12f, 11.99f); horizontalLineToRelative(7f)
                curveToRelative(-0.53f, 4.12f, -3.28f, 7.79f, -7f, 8.94f); verticalLineTo(12f); horizontalLineTo(5f); verticalLineTo(6.3f)
                lineToRelative(7f, -3.11f); verticalLineToRelative(8.8f); close()
            }
        }
    }

    val SettingsEthernet: ImageVector by lazy {
        vectorIcon("SettingsEthernet") {
            path(fill = fillBrush) {
                moveTo(7.77f, 6.76f); lineTo(6.23f, 5.48f); lineTo(0.82f, 12f); lineToRelative(5.41f, 6.52f)
                lineToRelative(1.54f, -1.28f); lineTo(3.42f, 12f); lineToRelative(4.35f, -5.24f); close()
                moveTo(7f, 13f); horizontalLineToRelative(2f); verticalLineToRelative(-2f); horizontalLineTo(7f); verticalLineToRelative(2f); close()
                moveTo(17f, 11f); horizontalLineToRelative(-2f); verticalLineToRelative(2f); horizontalLineToRelative(2f); verticalLineToRelative(-2f); close()
                moveTo(11f, 13f); horizontalLineToRelative(2f); verticalLineToRelative(-2f); horizontalLineToRelative(-2f); verticalLineToRelative(2f); close()
                moveTo(17.77f, 5.48f); lineToRelative(-1.54f, 1.28f); lineTo(20.58f, 12f); lineToRelative(-4.35f, 5.24f)
                lineToRelative(1.54f, 1.28f); lineTo(23.18f, 12f); lineToRelative(-5.41f, -6.52f); close()
            }
        }
    }

    val Shield: ImageVector by lazy {
        vectorIcon("Shield") {
            path(fill = fillBrush) {
                moveTo(12f, 1f); lineTo(3f, 5f); verticalLineToRelative(6f)
                curveToRelative(0f, 5.55f, 3.84f, 10.74f, 9f, 12f)
                curveToRelative(5.16f, -1.26f, 9f, -6.45f, 9f, -12f); verticalLineTo(5f); lineTo(12f, 1f); close()
            }
        }
    }

    val StarBorder: ImageVector by lazy {
        vectorIcon("StarBorder") {
            path(fill = fillBrush) {
                moveTo(22f, 9.24f); lineToRelative(-7.19f, -0.62f); lineTo(12f, 2f); lineTo(9.19f, 8.63f); lineTo(2f, 9.24f)
                lineToRelative(5.46f, 4.73f); lineTo(5.82f, 21f); lineTo(12f, 17.27f); lineTo(18.18f, 21f)
                lineToRelative(-1.63f, -7.03f); lineTo(22f, 9.24f); close()
                moveTo(12f, 15.4f); lineToRelative(-3.76f, 2.27f); lineToRelative(1f, -4.28f)
                lineToRelative(-3.32f, -2.88f); lineToRelative(4.38f, -0.38f); lineTo(12f, 6.1f)
                lineToRelative(1.71f, 4.04f); lineToRelative(4.38f, 0.38f); lineToRelative(-3.32f, 2.88f)
                lineToRelative(1f, 4.28f); lineTo(12f, 15.4f); close()
            }
        }
    }

    val Storage: ImageVector by lazy {
        vectorIcon("Storage") {
            path(fill = fillBrush) {
                moveTo(2f, 20f); horizontalLineToRelative(20f); verticalLineToRelative(-4f); horizontalLineTo(2f); verticalLineToRelative(4f); close()
                moveTo(4f, 17f); horizontalLineToRelative(2f); verticalLineToRelative(2f); horizontalLineTo(4f); verticalLineToRelative(-2f); close()
                moveTo(2f, 4f); verticalLineToRelative(4f); horizontalLineToRelative(20f); verticalLineTo(4f); horizontalLineTo(2f); close()
                moveTo(6f, 7f); horizontalLineTo(4f); verticalLineTo(5f); horizontalLineToRelative(2f); verticalLineToRelative(2f); close()
                moveTo(2f, 14f); horizontalLineToRelative(20f); verticalLineToRelative(-4f); horizontalLineTo(2f); verticalLineToRelative(4f); close()
                moveTo(4f, 11f); horizontalLineToRelative(2f); verticalLineToRelative(2f); horizontalLineTo(4f); verticalLineToRelative(-2f); close()
            }
        }
    }

    val SupportAgent: ImageVector by lazy {
        vectorIcon("SupportAgent") {
            path(fill = fillBrush) {
                moveTo(12f, 2f); curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f); verticalLineToRelative(4f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(3f); verticalLineToRelative(-6f); horizontalLineTo(4f)
                curveToRelative(0f, -4.42f, 3.58f, -8f, 8f, -8f); reflectiveCurveToRelative(8f, 3.58f, 8f, 8f)
                horizontalLineToRelative(-3f); verticalLineToRelative(6f); horizontalLineToRelative(2f); verticalLineToRelative(2f); horizontalLineToRelative(-7f); verticalLineToRelative(2f)
                horizontalLineToRelative(8f); curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineToRelative(-8f)
                curveTo(22f, 6.48f, 17.52f, 2f, 12f, 2f); close()
            }
        }
    }

    val Sync: ImageVector by lazy {
        vectorIcon("Sync") {
            path(fill = fillBrush) {
                moveTo(12f, 4f); verticalLineTo(1f); lineTo(8f, 5f); lineToRelative(4f, 4f); verticalLineTo(6f)
                curveToRelative(3.31f, 0f, 6f, 2.69f, 6f, 6f); curveToRelative(0f, 1.01f, -0.25f, 1.97f, -0.7f, 2.8f)
                lineToRelative(1.46f, 1.46f); curveTo(19.54f, 15.03f, 20f, 13.57f, 20f, 12f); curveToRelative(0f, -4.42f, -3.58f, -8f, -8f, -8f); close()
                moveTo(12f, 18f); curveToRelative(-3.31f, 0f, -6f, -2.69f, -6f, -6f); curveToRelative(0f, -1.01f, 0.25f, -1.97f, 0.7f, -2.8f)
                lineTo(5.24f, 7.74f); curveTo(4.46f, 8.97f, 4f, 10.43f, 4f, 12f); curveToRelative(0f, 4.42f, 3.58f, 8f, 8f, 8f)
                verticalLineToRelative(3f); lineToRelative(4f, -4f); lineToRelative(-4f, -4f); verticalLineToRelative(3f); close()
            }
        }
    }

    val Visibility: ImageVector by lazy {
        vectorIcon("Visibility") {
            path(fill = fillBrush) {
                moveTo(12f, 4.5f); curveTo(7f, 4.5f, 2.73f, 7.61f, 1f, 12f); curveToRelative(1.73f, 4.39f, 6f, 7.5f, 11f, 7.5f)
                reflectiveCurveToRelative(9.27f, -3.11f, 11f, -7.5f); curveToRelative(-1.73f, -4.39f, -6f, -7.5f, -11f, -7.5f); close()
                moveTo(12f, 17f); curveToRelative(-2.76f, 0f, -5f, -2.24f, -5f, -5f); reflectiveCurveToRelative(2.24f, -5f, 5f, -5f)
                reflectiveCurveToRelative(5f, 2.24f, 5f, 5f); reflectiveCurveToRelative(-2.24f, 5f, -5f, 5f); close()
                moveTo(12f, 9f); curveToRelative(-1.66f, 0f, -3f, 1.34f, -3f, 3f); reflectiveCurveToRelative(1.34f, 3f, 3f, 3f)
                reflectiveCurveToRelative(3f, -1.34f, 3f, -3f); reflectiveCurveToRelative(-1.34f, -3f, -3f, -3f); close()
            }
        }
    }

    val VisibilityOff: ImageVector by lazy {
        vectorIcon("VisibilityOff") {
            path(fill = fillBrush) {
                moveTo(12f, 7f); curveToRelative(2.76f, 0f, 5f, 2.24f, 5f, 5f); curveToRelative(0f, 0.65f, -0.13f, 1.26f, -0.36f, 1.83f)
                lineToRelative(2.92f, 2.92f); curveToRelative(1.51f, -1.26f, 2.7f, -2.89f, 3.43f, -4.75f)
                curveToRelative(-1.73f, -4.39f, -6f, -7.5f, -11f, -7.5f); curveToRelative(-1.4f, 0f, -2.74f, 0.25f, -3.98f, 0.7f)
                lineToRelative(2.16f, 2.16f); curveTo(10.74f, 7.13f, 11.35f, 7f, 12f, 7f); close()
                moveTo(2f, 4.27f); lineToRelative(2.28f, 2.28f); lineToRelative(0.46f, 0.46f)
                curveTo(3.08f, 8.3f, 1.78f, 10.02f, 1f, 12f); curveToRelative(1.73f, 4.39f, 6f, 7.5f, 11f, 7.5f)
                curveToRelative(1.55f, 0f, 3.03f, -0.3f, 4.38f, -0.84f); lineToRelative(0.42f, 0.42f); lineTo(19.73f, 22f)
                lineTo(21f, 20.73f); lineTo(3.27f, 3f); lineTo(2f, 4.27f); close()
                moveTo(7.53f, 9.8f); lineToRelative(1.55f, 1.55f); curveToRelative(-0.05f, 0.21f, -0.08f, 0.43f, -0.08f, 0.65f)
                curveToRelative(0f, 1.66f, 1.34f, 3f, 3f, 3f); curveToRelative(0.22f, 0f, 0.44f, -0.03f, 0.65f, -0.08f)
                lineToRelative(1.55f, 1.55f); curveToRelative(-0.67f, 0.33f, -1.41f, 0.53f, -2.2f, 0.53f)
                curveToRelative(-2.76f, 0f, -5f, -2.24f, -5f, -5f); curveToRelative(0f, -0.79f, 0.2f, -1.53f, 0.53f, -2.2f); close()
            }
        }
    }

    val WarningAmber: ImageVector by lazy {
        vectorIcon("WarningAmber") {
            path(fill = fillBrush, pathFillType = PathFillType.EvenOdd) {
                moveTo(12f, 5.99f); lineTo(19.53f, 19f); horizontalLineTo(4.47f); lineTo(12f, 5.99f); close()
                moveTo(12f, 2f); lineTo(1f, 21f); horizontalLineToRelative(22f); lineTo(12f, 2f); close()
                moveTo(13f, 16f); horizontalLineToRelative(-2f); verticalLineToRelative(2f); horizontalLineToRelative(2f); verticalLineToRelative(-2f); close()
                moveTo(13f, 10f); horizontalLineToRelative(-2f); verticalLineToRelative(4f); horizontalLineToRelative(2f); verticalLineToRelative(-4f); close()
            }
        }
    }

    val Wifi: ImageVector by lazy {
        vectorIcon("Wifi") {
            path(fill = fillBrush) {
                moveTo(1f, 9f); lineToRelative(2f, 2f); curveToRelative(4.97f, -4.97f, 13.03f, -4.97f, 18f, 0f); lineToRelative(2f, -2f)
                curveTo(16.93f, 2.93f, 7.08f, 2.93f, 1f, 9f); close()
                moveTo(9f, 17f); lineToRelative(3f, 3f); lineToRelative(3f, -3f)
                curveToRelative(-1.65f, -1.66f, -4.34f, -1.66f, -6f, 0f); close()
                moveTo(5f, 13f); lineToRelative(2f, 2f); curveToRelative(2.76f, -2.76f, 7.24f, -2.76f, 10f, 0f); lineToRelative(2f, -2f)
                curveTo(15.14f, 9.14f, 8.87f, 9.14f, 5f, 13f); close()
            }
        }
    }

    private inline fun vectorIcon(
        name: String,
        autoMirror: Boolean = false,
        block: ImageVector.Builder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
        autoMirror = autoMirror
    ).apply(block).build()
}
