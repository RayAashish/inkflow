package com.antigravity.note.ui.icon

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Custom vector icons tailored specifically for InkFlow note-taking tools.
 */
object InkFlowToolIcons {

    /**
     * Angled bevel block eraser icon (replaces misleading scissors icon for Precision/Stroke eraser).
     */
    val Eraser: ImageVector by lazy {
        ImageVector.Builder(
            name = "InkFlowEraser",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            // Main angled eraser body
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(15.2f, 3.6f)
                lineTo(20.4f, 8.8f)
                curveTo(21.1f, 9.5f, 21.1f, 10.6f, 20.4f, 11.3f)
                lineTo(11.6f, 20.1f)
                curveTo(11.1f, 20.6f, 10.4f, 20.9f, 9.7f, 20.9f)
                lineTo(6.2f, 20.9f)
                curveTo(5.6f, 20.9f, 5.1f, 20.7f, 4.7f, 20.3f)
                lineTo(3.1f, 18.7f)
                curveTo(2.4f, 18.0f, 2.4f, 16.9f, 3.1f, 16.2f)
                lineTo(12.7f, 3.6f)
                close()
            }
            // Diagonal rubber-sleeve dividing crease
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(7.1f, 11.5f)
                lineTo(14.3f, 17.5f)
            }
            // Subtle bottom erase baseline
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(9.5f, 20.9f)
                lineTo(20.6f, 20.9f)
            }
        }.build()
    }

    /**
     * Precision drafting graphite pencil icon with ferrule band and sharp lead tip.
     */
    val DraftingPencil: ImageVector by lazy {
        ImageVector.Builder(
            name = "InkFlowDraftingPencil",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(16.8f, 3.3f)
                lineTo(20.7f, 7.2f)
                lineTo(8.1f, 19.8f)
                lineTo(3.0f, 21.0f)
                lineTo(4.2f, 15.9f)
                close()
            }
            // Collar / wood shave line
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(4.5f, 15.6f)
                lineTo(8.4f, 19.5f)
                moveTo(14.6f, 5.5f)
                lineTo(18.5f, 9.4f)
            }
            // Inner graphite core guide line along hexagonal barrel
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.35f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(6.6f, 17.4f)
                lineTo(16.4f, 7.6f)
            }
        }.build()
    }
}
