package com.antigravity.note.ui.tools

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.note.inkengine.shape.RecognizedShape
import com.antigravity.note.inkengine.shape.ShapeRecognizer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

enum class MathInstrument(val label: String) {
    NONE("Off"),
    RULER("Ruler"),
    PROTRACTOR("Protractor"),
    SET_SQUARE("Set Square"),
    COMPASS("Compass")
}

/**
 * Interactive floating Mathematical Geometry Suite:
 * - Ruler (metric cm/mm ticks, magnetic 0/30/45/60/90 snap, scale, rotate, Stamp Line)
 * - Protractor (180°/360°, dual degree rings, adjustable angle ray, Stamp Angle)
 * - Set Square (45° & 30-60-90 drafting triangles, scale, rotate, Stamp Triangle)
 * - Compass (adjustable radius & sweep arc 30°–360°, Stamp Circle / Arc)
 */
@Composable
fun MathGeometryToolsOverlay(
    activeInstrument: MathInstrument,
    isDarkMode: Boolean,
    onSelectInstrument: (MathInstrument) -> Unit,
    onStampShape: (RecognizedShape) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var posX by remember { mutableFloatStateOf(140f) }
    var posY by remember { mutableFloatStateOf(260f) }
    var angleDeg by remember { mutableFloatStateOf(0f) }
    var scale by remember { mutableFloatStateOf(1.0f) }
    var protractor360 by remember { mutableStateOf(false) }
    var protractorRayDeg by remember { mutableFloatStateOf(45f) }
    var setSquare3060 by remember { mutableStateOf(false) }
    var compassRadiusDp by remember { mutableFloatStateOf(95f) }
    var compassSweepDeg by remember { mutableFloatStateOf(360f) }

    val panelBg = if (isDarkMode) Color(0xEB101924) else Color(0xEFFFFFFF)
    val accent = if (isDarkMode) Color(0xFF38BDF8) else Color(0xFF0369A1)
    val inkColor = if (isDarkMode) Color(0xFFE2E8F0) else Color(0xFF0F172A)
    val bodyTint = if (isDarkMode) Color(0x661E293B) else Color(0x70E0F2FE)
    val textMuted = if (isDarkMode) Color(0xFF94A3B8) else Color(0xFF64748B)

    fun snapAngle(raw: Float): Float {
        val norm = ((raw % 360f) + 360f) % 360f
        for (snap in listOf(0f, 30f, 45f, 60f, 90f, 120f, 135f, 150f, 180f, 270f, 360f)) {
            if (abs(norm - snap) < 2.2f) return if (snap == 360f) 0f else snap
        }
        return norm
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Floating Compact Control Strip at Top-Center of Canvas
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = panelBg,
            border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
            shadowElevation = 10.dp,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 74.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.Straighten, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                    listOf(MathInstrument.RULER, MathInstrument.PROTRACTOR, MathInstrument.SET_SQUARE, MathInstrument.COMPASS).forEach { inst ->
                        val sel = inst == activeInstrument
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (sel) accent else Color.Transparent,
                            modifier = Modifier.clickable { onSelectInstrument(inst) }
                        ) {
                            Text(
                                text = inst.label,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (sel) Color(0xFF0A1218) else inkColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    IconButton(onClick = onClose, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close Math Tools", tint = textMuted, modifier = Modifier.size(16.dp))
                    }
                }

                // Scale, Angle & Contextual Actions Row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Scale ${"%.1f".format(scale)}×", fontSize = 10.5.sp, color = textMuted)
                    Slider(
                        value = scale,
                        onValueChange = { scale = it },
                        valueRange = 0.6f..1.8f,
                        modifier = Modifier.width(86.dp).height(20.dp)
                    )
                    Text("${angleDeg.roundToInt()}°", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = accent)
                    Icon(
                        Icons.Default.RotateRight,
                        contentDescription = "Rotate +15°",
                        tint = inkColor,
                        modifier = Modifier.size(17.dp).clickable { angleDeg = snapAngle(angleDeg + 15f) }
                    )

                    when (activeInstrument) {
                        MathInstrument.RULER -> {
                            StampChip("Stamp Line", accent) {
                                val rad = angleDeg * PI.toFloat() / 180f
                                val halfLen = 220f * scale
                                onStampShape(
                                    RecognizedShape.Line(
                                        posX + 260f - halfLen * cos(rad),
                                        posY + 70f - halfLen * sin(rad),
                                        posX + 260f + halfLen * cos(rad),
                                        posY + 70f + halfLen * sin(rad)
                                    )
                                )
                            }
                        }
                        MathInstrument.PROTRACTOR -> {
                            Text(
                                text = if (protractor360) "360°" else "180°",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = inkColor,
                                modifier = Modifier.clickable { protractor360 = !protractor360 }
                            )
                            Text("θ=${protractorRayDeg.roundToInt()}°", fontSize = 10.5.sp, color = accent)
                            Slider(value = protractorRayDeg, onValueChange = { protractorRayDeg = it }, valueRange = 0f..if (protractor360) 360f else 180f, modifier = Modifier.width(74.dp).height(20.dp))
                            StampChip("Stamp ∠", accent) {
                                val cx = posX + 180f * scale
                                val cy = posY + 180f * scale
                                val r = 180f * scale
                                val rad = -protractorRayDeg * PI.toFloat() / 180f
                                val basePts = listOf(
                                    ShapeRecognizer.Point(cx + r, cy),
                                    ShapeRecognizer.Point(cx, cy),
                                    ShapeRecognizer.Point(cx + r * cos(rad), cy + r * sin(rad))
                                )
                                onStampShape(RecognizedShape.Polyline(basePts, isClosed = false))
                            }
                        }
                        MathInstrument.SET_SQUARE -> {
                            Text(
                                text = if (setSquare3060) "30–60°" else "45°",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = inkColor,
                                modifier = Modifier.clickable { setSquare3060 = !setSquare3060 }
                            )
                            StampChip("Stamp Δ", accent) {
                                val w = 240f * scale
                                val h = if (setSquare3060) w * 1.732f * 0.6f else w
                                onStampShape(RecognizedShape.Triangle(posX + 40f, posY + 40f, posX + 40f, posY + 40f + h, posX + 40f + w, posY + 40f + h))
                            }
                        }
                        MathInstrument.COMPASS -> {
                            Text("r=${compassRadiusDp.roundToInt()}", fontSize = 10.5.sp, color = textMuted)
                            Slider(value = compassRadiusDp, onValueChange = { compassRadiusDp = it }, valueRange = 36f..190f, modifier = Modifier.width(72.dp).height(20.dp))
                            Text("${compassSweepDeg.roundToInt()}°", fontSize = 10.5.sp, color = accent)
                            Slider(value = compassSweepDeg, onValueChange = { compassSweepDeg = it }, valueRange = 30f..360f, modifier = Modifier.width(64.dp).height(20.dp))
                            StampChip("Stamp Arc", accent) {
                                val cx = posX + 200f
                                val cy = posY + 200f
                                val r = compassRadiusDp * 1.5f * scale
                                if (compassSweepDeg >= 355f) {
                                    onStampShape(RecognizedShape.Circle(cx, cy, r))
                                } else {
                                    val steps = 42
                                    val pts = (0..steps).map { s ->
                                        val a = (angleDeg + compassSweepDeg * s / steps) * PI.toFloat() / 180f
                                        ShapeRecognizer.Point(cx + r * cos(a), cy + r * sin(a))
                                    }
                                    onStampShape(RecognizedShape.Polyline(pts, isClosed = false))
                                }
                            }
                        }
                        MathInstrument.NONE -> Unit
                    }
                }
            }
        }

        // Interactive Instrument Canvas Layer
        Box(
            modifier = Modifier
                .offset { IntOffset(posX.roundToInt(), posY.roundToInt()) }
                .graphicsLayer {
                    rotationZ = angleDeg
                    scaleX = scale
                    scaleY = scale
                }
                .pointerInput(activeInstrument) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        posX += drag.x
                        posY += drag.y
                    }
                }
        ) {
            when (activeInstrument) {
                MathInstrument.RULER -> RulerGraphic(bodyTint, inkColor, accent)
                MathInstrument.PROTRACTOR -> ProtractorGraphic(bodyTint, inkColor, accent, protractor360, protractorRayDeg)
                MathInstrument.SET_SQUARE -> SetSquareGraphic(bodyTint, inkColor, accent, setSquare3060)
                MathInstrument.COMPASS -> CompassGraphic(accent, inkColor, compassRadiusDp, compassSweepDeg)
                MathInstrument.NONE -> Unit
            }
        }
    }
}

@Composable
private fun StampChip(label: String, accent: Color, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(7.dp),
        color = accent,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(Icons.Default.Draw, contentDescription = null, tint = Color(0xFF0A1218), modifier = Modifier.size(12.dp))
            Text(label, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0A1218))
        }
    }
}

@Composable
private fun RulerGraphic(bodyTint: Color, ink: Color, accent: Color) {
    Canvas(modifier = Modifier.size(width = 420.dp, height = 74.dp)) {
        drawRoundRect(color = bodyTint, cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f, 10f))
        drawRoundRect(color = accent.copy(alpha = 0.7f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f, 10f), style = Stroke(width = 2.5f))
        val textPaint = android.graphics.Paint().apply {
            color = android.graphics.Color.argb((ink.alpha * 255).toInt(), (ink.red * 255).toInt(), (ink.green * 255).toInt(), (ink.blue * 255).toInt())
            textSize = 20f
            textAlign = android.graphics.Paint.Align.CENTER
            isAntiAlias = true
        }
        val totalMm = 150
        val usableW = size.width - 36f
        for (mm in 0..totalMm) {
            val x = 18f + (mm.toFloat() / totalMm) * usableW
            val h = when {
                mm % 10 == 0 -> 26f
                mm % 5 == 0 -> 18f
                else -> 11f
            }
            drawLine(ink, Offset(x, 0f), Offset(x, h), strokeWidth = if (mm % 10 == 0) 2.2f else 1.2f)
            if (mm % 10 == 0) {
                drawContext.canvas.nativeCanvas.drawText("${mm / 10}", x, 46f, textPaint)
            }
        }
    }
}

@Composable
private fun ProtractorGraphic(bodyTint: Color, ink: Color, accent: Color, full360: Boolean, rayDeg: Float) {
    val sz = 280.dp
    Canvas(modifier = Modifier.size(sz)) {
        val cx = size.width / 2f
        val cy = if (full360) size.height / 2f else size.height * 0.85f
        val r = size.width * 0.44f
        if (full360) {
            drawCircle(color = bodyTint, radius = r, center = Offset(cx, cy))
            drawCircle(color = accent.copy(alpha = 0.7f), radius = r, center = Offset(cx, cy), style = Stroke(2.5f))
        } else {
            drawArc(color = bodyTint, startAngle = 180f, sweepAngle = 180f, useCenter = true, topLeft = Offset(cx - r, cy - r), size = Size(r * 2f, r * 2f))
            drawArc(color = accent.copy(alpha = 0.7f), startAngle = 180f, sweepAngle = 180f, useCenter = true, topLeft = Offset(cx - r, cy - r), size = Size(r * 2f, r * 2f), style = Stroke(2.5f))
        }
        val maxDeg = if (full360) 360 else 180
        val tp = android.graphics.Paint().apply {
            color = android.graphics.Color.argb((ink.alpha * 255).toInt(), (ink.red * 255).toInt(), (ink.green * 255).toInt(), (ink.blue * 255).toInt())
            textSize = 18f
            textAlign = android.graphics.Paint.Align.CENTER
            isAntiAlias = true
        }
        for (d in 0..maxDeg step 5) {
            val rad = -d * PI.toFloat() / 180f
            val innerR = when {
                d % 30 == 0 -> r - 24f
                d % 10 == 0 -> r - 18f
                else -> r - 11f
            }
            drawLine(ink, Offset(cx + r * cos(rad), cy + r * sin(rad)), Offset(cx + innerR * cos(rad), cy + innerR * sin(rad)), strokeWidth = if (d % 10 == 0) 2f else 1.1f)
            if (d % 30 == 0 && !(full360 && d == 360)) {
                val lr = r - 40f
                drawContext.canvas.nativeCanvas.drawText("$d", cx + lr * cos(rad), cy + lr * sin(rad) + 6f, tp)
            }
        }
        // Interactive angle ray
        val rayRad = -rayDeg * PI.toFloat() / 180f
        drawLine(accent, Offset(cx, cy), Offset(cx + r * cos(rayRad), cy + r * sin(rayRad)), strokeWidth = 3.5f)
        drawCircle(accent, radius = 6f, center = Offset(cx, cy))
    }
}

@Composable
private fun SetSquareGraphic(bodyTint: Color, ink: Color, accent: Color, mode3060: Boolean) {
    Canvas(modifier = Modifier.size(width = 240.dp, height = if (mode3060) 280.dp else 240.dp)) {
        val w = size.width - 12f
        val h = size.height - 12f
        val path = Path().apply {
            moveTo(6f, 6f)
            lineTo(6f, h)
            lineTo(w, h)
            close()
        }
        drawPath(path, bodyTint)
        drawPath(path, accent.copy(alpha = 0.75f), style = Stroke(2.5f))
        // Right angle square mark
        drawLine(ink, Offset(24f, h), Offset(24f, h - 18f), 2f)
        drawLine(ink, Offset(6f, h - 18f), Offset(24f, h - 18f), 2f)
        for (i in 1..10) {
            val x = 6f + (w - 6f) * i / 10f
            drawLine(ink, Offset(x, h), Offset(x, h - 12f), 1.6f)
        }
    }
}

@Composable
private fun CompassGraphic(accent: Color, ink: Color, radiusDp: Float, sweepDeg: Float) {
    Canvas(modifier = Modifier.size((radiusDp * 2 + 40).dp)) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = radiusDp.dp.toPx()
        drawArc(
            color = accent,
            startAngle = 0f,
            sweepAngle = sweepDeg,
            useCenter = false,
            topLeft = Offset(cx - r, cy - r),
            size = Size(r * 2, r * 2),
            style = Stroke(width = 3f)
        )
        drawLine(ink.copy(alpha = 0.75f), Offset(cx, cy), Offset(cx + r, cy), strokeWidth = 2f)
        drawCircle(accent, radius = 6f, center = Offset(cx, cy))
        drawCircle(ink, radius = 5f, center = Offset(cx + r, cy))
    }
}
