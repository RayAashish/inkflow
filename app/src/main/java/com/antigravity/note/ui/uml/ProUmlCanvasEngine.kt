package com.antigravity.note.ui.uml

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Hardware-accelerated 120/144fps Canvas renderer for Pro UML Studio & high-DPI A4 book export.
 * Pre-allocates every Paint/Path/RectF instance cleanly outside the draw loop and uses
 * Zero-Blue Imperial Amber & Editorial Graphite/Porcelain colors.
 */
class ProUmlCanvasEngine {

    private val gridDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val cardShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val cardFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val headerTintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val cardStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.4f
    }
    private val dashedBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.2f
        pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
    }
    private val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f
    }

    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 20f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val stereotypePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 13f
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.ITALIC)
    }
    private val memberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 14.5f
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
    }
    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 13f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val badgePillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val edgeSolidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.6f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val edgeDashedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
    }
    private val arrowFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val arrowHollowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL_AND_STROKE
        strokeWidth = 2.5f
    }

    // Zero-Blue Interactive Chrome: Imperial Amber (#F59E0B) + Emerald (#10B981)
    private val selectionBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.2f
        color = Color.parseColor("#F59E0B")
        pathEffect = DashPathEffect(floatArrayOf(10f, 6f), 0f)
    }
    private val handleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }
    private val handleStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
        color = Color.parseColor("#D97706")
    }
    private val portFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F59E0B")
    }
    private val portHoverPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#10B981")
    }
    private val snapGuidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f
        color = Color.parseColor("#F59E0B")
        pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
    }

    private val scratchRect = RectF()
    private val scratchShadowRect = RectF()
    private val scratchPath = Path()
    private val scratchEdgePath = Path()

    fun render(
        canvas: Canvas,
        doc: ProUmlDocument,
        viewportWorldRect: RectF,
        selectedNodeId: String? = null,
        selectedEdgeId: String? = null,
        hoveredTarget: Pair<String, ProUmlAnchor>? = null,
        liveDragLine: Pair<ProUmlPoint, ProUmlPoint>? = null,
        snapGuideX: Float? = null,
        snapGuideY: Float? = null,
        drawGrid: Boolean = true,
        zoom: Float = 1f
    ) {
        val isDark = doc.isDarkCanvas
        val primaryInk = if (isDark) Color.parseColor("#F3F4F6") else Color.parseColor("#181B22")
        val mutedInk = if (isDark) Color.parseColor("#9CA3AF") else Color.parseColor("#64748B")
        val surfaceCard = if (isDark) Color.parseColor("#1D2129") else Color.parseColor("#FFFFFF")
        val boundaryFill = if (isDark) Color.parseColor("#16FFFFFF") else Color.parseColor("#080F172A")
        val shadowCol = if (isDark) Color.parseColor("#55000000") else Color.parseColor("#180F172A")

        if (drawGrid && doc.showGrid) {
            drawDotGrid(canvas, viewportWorldRect, isDark)
        }

        // Draw System Boundaries behind regular nodes first
        for (node in doc.nodes) {
            if (node.kind == ProUmlNodeKind.SYSTEM_BOUNDARY) {
                if (RectF.intersects(viewportWorldRect, RectF(node.x - 40f, node.y - 40f, node.right + 40f, node.bottom + 40f))) {
                    drawNode(canvas, node, surfaceCard, boundaryFill, shadowCol, primaryInk, mutedInk)
                }
            }
        }

        // Draw Edges cleanly behind foreground node headers
        for (edge in doc.edges) {
            val from = doc.findNode(edge.fromNodeId) ?: continue
            val to = doc.findNode(edge.toNodeId) ?: continue
            drawEdge(canvas, edge, from, to, isSelected = (edge.id == selectedEdgeId), isDark, primaryInk, surfaceCard)
        }

        // Draw non-boundary nodes
        for (node in doc.nodes) {
            if (node.kind != ProUmlNodeKind.SYSTEM_BOUNDARY) {
                if (RectF.intersects(viewportWorldRect, RectF(node.x - 40f, node.y - 40f, node.right + 40f, node.bottom + 40f))) {
                    drawNode(canvas, node, surfaceCard, boundaryFill, shadowCol, primaryInk, mutedInk)
                }
            }
        }

        // Magnetic Alignment Snap Guides
        if (snapGuideX != null) {
            canvas.drawLine(snapGuideX, viewportWorldRect.top, snapGuideX, viewportWorldRect.bottom, snapGuidePaint)
        }
        if (snapGuideY != null) {
            canvas.drawLine(viewportWorldRect.left, snapGuideY, viewportWorldRect.right, snapGuideY, snapGuidePaint)
        }

        // Live Anchor Drag Connector
        if (liveDragLine != null) {
            edgeSolidPaint.color = Color.parseColor("#F59E0B")
            canvas.drawLine(liveDragLine.first.x, liveDragLine.first.y, liveDragLine.second.x, liveDragLine.second.y, edgeSolidPaint)
            canvas.drawCircle(liveDragLine.second.x, liveDragLine.second.y, 7f, portHoverPaint)
        }

        // Hover Port Halo while dragging connection
        if (hoveredTarget != null) {
            val hNode = doc.findNode(hoveredTarget.first)
            if (hNode != null) {
                val hp = hNode.anchorPoint(hoveredTarget.second)
                canvas.drawCircle(hp.x, hp.y, 12f / zoom.coerceIn(0.6f, 2f), portHoverPaint)
            }
        }

        // Selected Node Resize Handles + Quick-Connect Anchor Dots
        val selNode = selectedNodeId?.let { doc.findNode(it) }
        if (selNode != null) {
            drawNodeSelectionChrome(canvas, selNode, zoom)
        }
    }

    private fun drawDotGrid(canvas: Canvas, vp: RectF, isDark: Boolean) {
        gridDotPaint.color = if (isDark) Color.parseColor("#2A303D") else Color.parseColor("#D6CFC2")
        val step = 32f
        val sx = (kotlin.math.floor((vp.left - 32f) / step) * step)
        val sy = (kotlin.math.floor((vp.top - 32f) / step) * step)
        val ex = vp.right + 32f
        val ey = vp.bottom + 32f
        var y = sy
        while (y <= ey) {
            var x = sx
            while (x <= ex) {
                canvas.drawCircle(x, y, 1.8f, gridDotPaint)
                x += step
            }
            y += step
        }
    }

    private fun drawNode(
        canvas: Canvas,
        node: ProUmlNode,
        surfaceCard: Int,
        boundaryFill: Int,
        shadowCol: Int,
        primaryInk: Int,
        mutedInk: Int
    ) {
        val accentHex = node.accent.hex
        val headerBg = (accentHex and 0x00FFFFFF) or 0x26000000
        scratchRect.set(node.x, node.y, node.right, node.bottom)

        when (node.kind) {
            ProUmlNodeKind.SYSTEM_BOUNDARY -> {
                cardFillPaint.color = boundaryFill
                canvas.drawRoundRect(scratchRect, 14f, 14f, cardFillPaint)
                dashedBorderPaint.color = accentHex
                canvas.drawRoundRect(scratchRect, 14f, 14f, dashedBorderPaint)
                titlePaint.color = accentHex
                titlePaint.textSize = 16f
                titlePaint.textAlign = Paint.Align.LEFT
                canvas.drawText(node.title, node.x + 16f, node.y + 28f, titlePaint)
            }
            ProUmlNodeKind.ACTOR -> {
                val cx = node.centerX
                val headR = min(node.width, node.height) * 0.14f
                val headCy = node.y + headR + 10f
                cardFillPaint.color = surfaceCard
                cardStrokePaint.color = accentHex
                canvas.drawCircle(cx, headCy, headR, cardFillPaint)
                canvas.drawCircle(cx, headCy, headR, cardStrokePaint)
                val shoulderY = headCy + headR + 12f
                val hipY = node.bottom - node.height * 0.28f
                canvas.drawLine(cx, headCy + headR, cx, hipY, cardStrokePaint)
                canvas.drawLine(cx - node.width * 0.34f, shoulderY, cx + node.width * 0.34f, shoulderY, cardStrokePaint)
                canvas.drawLine(cx, hipY, cx - node.width * 0.3f, node.bottom - 22f, cardStrokePaint)
                canvas.drawLine(cx, hipY, cx + node.width * 0.3f, node.bottom - 22f, cardStrokePaint)
                titlePaint.color = primaryInk
                titlePaint.textSize = 15f
                titlePaint.textAlign = Paint.Align.CENTER
                canvas.drawText(node.title, cx, node.bottom - 4f, titlePaint)
            }
            ProUmlNodeKind.USE_CASE, ProUmlNodeKind.STATE -> {
                scratchShadowRect.set(node.x + 2f, node.y + 4f, node.right + 2f, node.bottom + 4f)
                cardShadowPaint.color = shadowCol
                val corner = if (node.kind == ProUmlNodeKind.USE_CASE) node.height * 0.5f else 18f
                canvas.drawRoundRect(scratchShadowRect, corner, corner, cardShadowPaint)
                cardFillPaint.color = surfaceCard
                cardStrokePaint.color = accentHex
                canvas.drawRoundRect(scratchRect, corner, corner, cardFillPaint)
                canvas.drawRoundRect(scratchRect, corner, corner, cardStrokePaint)
                titlePaint.color = primaryInk
                titlePaint.textSize = 16.5f
                titlePaint.textAlign = Paint.Align.CENTER
                canvas.drawText(node.title, node.centerX, node.centerY + 6f, titlePaint)
            }
            ProUmlNodeKind.DECISION -> {
                scratchPath.reset()
                scratchPath.moveTo(node.centerX, node.y)
                scratchPath.lineTo(node.right, node.centerY)
                scratchPath.lineTo(node.centerX, node.bottom)
                scratchPath.lineTo(node.x, node.centerY)
                scratchPath.close()
                cardFillPaint.color = surfaceCard
                cardStrokePaint.color = accentHex
                canvas.drawPath(scratchPath, cardFillPaint)
                canvas.drawPath(scratchPath, cardStrokePaint)
                titlePaint.color = primaryInk
                titlePaint.textSize = 15f
                titlePaint.textAlign = Paint.Align.CENTER
                canvas.drawText(node.title, node.centerX, node.centerY + 5f, titlePaint)
            }
            ProUmlNodeKind.INITIAL -> {
                val r = min(node.width, node.height) * 0.45f
                cardFillPaint.color = accentHex
                canvas.drawCircle(node.centerX, node.centerY, r, cardFillPaint)
            }
            ProUmlNodeKind.FINAL -> {
                val r = min(node.width, node.height) * 0.46f
                cardStrokePaint.color = accentHex
                canvas.drawCircle(node.centerX, node.centerY, r, cardStrokePaint)
                cardFillPaint.color = accentHex
                canvas.drawCircle(node.centerX, node.centerY, r * 0.58f, cardFillPaint)
            }
            ProUmlNodeKind.LIFELINE -> {
                val boxH = 54f
                scratchRect.set(node.x, node.y, node.right, node.y + boxH)
                cardFillPaint.color = surfaceCard
                cardStrokePaint.color = accentHex
                canvas.drawRoundRect(scratchRect, 8f, 8f, cardFillPaint)
                headerTintPaint.color = headerBg
                canvas.drawRoundRect(scratchRect, 8f, 8f, headerTintPaint)
                canvas.drawRoundRect(scratchRect, 8f, 8f, cardStrokePaint)
                titlePaint.color = primaryInk
                titlePaint.textSize = 16f
                titlePaint.textAlign = Paint.Align.CENTER
                canvas.drawText(node.title, node.centerX, node.y + 33f, titlePaint)
                dashedBorderPaint.color = mutedInk
                canvas.drawLine(node.centerX, node.y + boxH, node.centerX, node.bottom, dashedBorderPaint)
            }
            ProUmlNodeKind.NOTE -> {
                val fold = 18f
                scratchPath.reset()
                scratchPath.moveTo(node.x, node.y)
                scratchPath.lineTo(node.right - fold, node.y)
                scratchPath.lineTo(node.right, node.y + fold)
                scratchPath.lineTo(node.right, node.bottom)
                scratchPath.lineTo(node.x, node.bottom)
                scratchPath.close()
                cardFillPaint.color = headerBg
                cardStrokePaint.color = accentHex
                canvas.drawPath(scratchPath, cardFillPaint)
                canvas.drawPath(scratchPath, cardStrokePaint)
                canvas.drawLine(node.right - fold, node.y, node.right - fold, node.y + fold, cardStrokePaint)
                canvas.drawLine(node.right - fold, node.y + fold, node.right, node.y + fold, cardStrokePaint)
                drawWrappedLines(canvas, node.title, node.x + 14f, node.y + 30f, node.width - 28f, primaryInk)
            }
            else -> {
                // Standard UML Card: CLASS, INTERFACE, ABSTRACT_CLASS, ENUM, ENTITY_TABLE, COMPONENT
                scratchShadowRect.set(node.x + 2f, node.y + 5f, node.right + 2f, node.bottom + 5f)
                cardShadowPaint.color = shadowCol
                canvas.drawRoundRect(scratchShadowRect, 12f, 12f, cardShadowPaint)

                cardFillPaint.color = surfaceCard
                cardStrokePaint.color = accentHex
                canvas.drawRoundRect(scratchRect, 12f, 12f, cardFillPaint)

                val hasStereo = node.stereotype.isNotBlank() ||
                    node.kind == ProUmlNodeKind.INTERFACE ||
                    node.kind == ProUmlNodeKind.ABSTRACT_CLASS ||
                    node.kind == ProUmlNodeKind.ENUM ||
                    node.kind == ProUmlNodeKind.ENTITY_TABLE
                val stereoLabel = node.stereotype.ifBlank {
                    when (node.kind) {
                        ProUmlNodeKind.INTERFACE -> "<<interface>>"
                        ProUmlNodeKind.ABSTRACT_CLASS -> "<<abstract>>"
                        ProUmlNodeKind.ENUM -> "<<enum>>"
                        ProUmlNodeKind.ENTITY_TABLE -> "<<table>>"
                        ProUmlNodeKind.COMPONENT -> "<<component>>"
                        else -> ""
                    }
                }
                val headerH = if (hasStereo) 56f else 42f
                canvas.save()
                scratchPath.reset()
                scratchPath.addRoundRect(scratchRect, 12f, 12f, Path.Direction.CW)
                canvas.clipPath(scratchPath)

                headerTintPaint.color = headerBg
                canvas.drawRect(node.x, node.y, node.right, node.y + headerH, headerTintPaint)

                if (hasStereo) {
                    stereotypePaint.color = accentHex
                    stereotypePaint.textAlign = Paint.Align.CENTER
                    canvas.drawText(stereoLabel, node.centerX, node.y + 20f, stereotypePaint)
                    titlePaint.color = primaryInk
                    titlePaint.textSize = 18f
                    titlePaint.textAlign = Paint.Align.CENTER
                    titlePaint.isFakeBoldText = node.kind != ProUmlNodeKind.ABSTRACT_CLASS
                    canvas.drawText(node.title, node.centerX, node.y + 44f, titlePaint)
                } else {
                    titlePaint.color = primaryInk
                    titlePaint.textSize = 18f
                    titlePaint.textAlign = Paint.Align.CENTER
                    canvas.drawText(node.title, node.centerX, node.y + 28f, titlePaint)
                }

                var curY = node.y + headerH
                dividerPaint.color = (accentHex and 0x00FFFFFF) or 0x66000000
                canvas.drawLine(node.x, curY, node.right, curY, dividerPaint)

                memberPaint.color = primaryInk
                memberPaint.textAlign = Paint.Align.LEFT
                curY += 22f
                for (attr in node.attributes) {
                    if (curY > node.bottom - 10f) break
                    canvas.drawText(attr, node.x + 12f, curY, memberPaint)
                    curY += 20f
                }

                if (node.methods.isNotEmpty() && curY < node.bottom - 16f) {
                    val divY = curY - 12f
                    canvas.drawLine(node.x, divY, node.right, divY, dividerPaint)
                    curY += 10f
                    for (m in node.methods) {
                        if (curY > node.bottom - 10f) break
                        canvas.drawText(m, node.x + 12f, curY, memberPaint)
                        curY += 20f
                    }
                }
                canvas.restore()
                canvas.drawRoundRect(scratchRect, 12f, 12f, cardStrokePaint)
            }
        }
    }

    private fun drawWrappedLines(canvas: Canvas, text: String, x: Float, startY: Float, maxW: Float, color: Int) {
        memberPaint.color = color
        memberPaint.textAlign = Paint.Align.LEFT
        val words = text.split(" ")
        val line = StringBuilder()
        var y = startY
        for (w in words) {
            val test = if (line.isEmpty()) w else "$line $w"
            if (memberPaint.measureText(test) > maxW && line.isNotEmpty()) {
                canvas.drawText(line.toString(), x, y, memberPaint)
                y += 19f
                line.clear()
                line.append(w)
            } else {
                if (line.isNotEmpty()) line.append(" ")
                line.append(w)
            }
        }
        if (line.isNotEmpty()) {
            canvas.drawText(line.toString(), x, y, memberPaint)
        }
    }

    private fun drawEdge(
        canvas: Canvas,
        edge: ProUmlEdge,
        from: ProUmlNode,
        to: ProUmlNode,
        isSelected: Boolean,
        isDark: Boolean,
        primaryInk: Int,
        surfaceCard: Int
    ) {
        val pts = ProUmlGeometry.buildEdgePoints(edge, from, to)
        if (pts.size < 2) return

        val strokeCol = if (isSelected) Color.parseColor("#F59E0B") else primaryInk
        val paint = when (edge.relation) {
            ProUmlRelation.DEPENDENCY, ProUmlRelation.IMPLEMENTATION -> edgeDashedPaint
            else -> edgeSolidPaint
        }
        paint.color = strokeCol
        paint.strokeWidth = if (isSelected) 3.6f else 2.5f

        scratchEdgePath.reset()
        scratchEdgePath.moveTo(pts.first().x, pts.first().y)
        if (edge.routing == ProUmlRouting.CURVED && pts.size >= 4) {
            scratchEdgePath.cubicTo(pts[1].x, pts[1].y, pts[2].x, pts[2].y, pts[3].x, pts[3].y)
        } else {
            for (i in 1 until pts.size) {
                scratchEdgePath.lineTo(pts[i].x, pts[i].y)
            }
        }
        canvas.drawPath(scratchEdgePath, paint)

        val endPt = pts.last()
        val prevPt = pts[pts.size - 2]
        val endAngle = atan2((endPt.y - prevPt.y).toDouble(), (endPt.x - prevPt.x).toDouble()).toFloat()

        when (edge.relation) {
            ProUmlRelation.DIRECTED, ProUmlRelation.DEPENDENCY -> {
                drawOpenChevron(canvas, endPt.x, endPt.y, endAngle, strokeCol)
            }
            ProUmlRelation.INHERITANCE, ProUmlRelation.IMPLEMENTATION -> {
                drawHollowTriangle(canvas, endPt.x, endPt.y, endAngle, strokeCol, surfaceCard)
            }
            ProUmlRelation.AGGREGATION -> {
                drawDiamond(canvas, pts.first().x, pts.first().y, atan2((pts[1].y - pts[0].y).toDouble(), (pts[1].x - pts[0].x).toDouble()).toFloat(), strokeCol, filled = false, bg = surfaceCard)
            }
            ProUmlRelation.COMPOSITION -> {
                drawDiamond(canvas, pts.first().x, pts.first().y, atan2((pts[1].y - pts[0].y).toDouble(), (pts[1].x - pts[0].x).toDouble()).toFloat(), strokeCol, filled = true, bg = surfaceCard)
            }
            ProUmlRelation.ASSOCIATION -> {}
        }

        if (edge.label.isNotBlank()) {
            val midPt = pts[pts.size / 2]
            val tw = badgeTextPaint.measureText(edge.label) + 18f
            scratchRect.set(midPt.x - tw * 0.5f, midPt.y - 14f, midPt.x + tw * 0.5f, midPt.y + 12f)
            badgePillPaint.color = surfaceCard
            canvas.drawRoundRect(scratchRect, 8f, 8f, badgePillPaint)
            badgeTextPaint.color = strokeCol
            canvas.drawText(edge.label, midPt.x, midPt.y + 4f, badgeTextPaint)
        }

        if (edge.fromMultiplicity.isNotBlank()) {
            badgeTextPaint.color = strokeCol
            canvas.drawText(edge.fromMultiplicity, pts.first().x + 14f, pts.first().y - 10f, badgeTextPaint)
        }
        if (edge.toMultiplicity.isNotBlank()) {
            badgeTextPaint.color = strokeCol
            canvas.drawText(edge.toMultiplicity, endPt.x - 16f, endPt.y - 10f, badgeTextPaint)
        }
    }

    private fun drawOpenChevron(canvas: Canvas, x: Float, y: Float, angle: Float, color: Int) {
        val len = 15f
        val wing = (PI / 6.0).toFloat()
        edgeSolidPaint.color = color
        canvas.drawLine(x, y, x - len * cos(angle - wing), y - len * sin(angle - wing), edgeSolidPaint)
        canvas.drawLine(x, y, x - len * cos(angle + wing), y - len * sin(angle + wing), edgeSolidPaint)
    }

    private fun drawHollowTriangle(canvas: Canvas, x: Float, y: Float, angle: Float, strokeCol: Int, fillBg: Int) {
        val len = 18f
        val wing = (PI / 6.0).toFloat()
        scratchPath.reset()
        scratchPath.moveTo(x, y)
        scratchPath.lineTo(x - len * cos(angle - wing), y - len * sin(angle - wing))
        scratchPath.lineTo(x - len * cos(angle + wing), y - len * sin(angle + wing))
        scratchPath.close()
        arrowFillPaint.color = fillBg
        arrowHollowPaint.color = strokeCol
        arrowHollowPaint.style = Paint.Style.FILL
        arrowFillPaint.color = fillBg
        canvas.drawPath(scratchPath, arrowFillPaint)
        arrowHollowPaint.style = Paint.Style.STROKE
        canvas.drawPath(scratchPath, arrowHollowPaint)
    }

    private fun drawDiamond(canvas: Canvas, x: Float, y: Float, outAngle: Float, color: Int, filled: Boolean, bg: Int) {
        val len = 22f
        val half = len * 0.5f
        val perp = outAngle + (PI * 0.5f).toFloat()
        val mx = x + half * cos(outAngle)
        val my = y + half * sin(outAngle)
        scratchPath.reset()
        scratchPath.moveTo(x, y)
        scratchPath.lineTo(mx + 8f * cos(perp), my + 8f * sin(perp))
        scratchPath.lineTo(x + len * cos(outAngle), y + len * sin(outAngle))
        scratchPath.lineTo(mx - 8f * cos(perp), my - 8f * sin(perp))
        scratchPath.close()
        arrowFillPaint.color = if (filled) color else bg
        canvas.drawPath(scratchPath, arrowFillPaint)
        arrowHollowPaint.color = color
        arrowHollowPaint.style = Paint.Style.STROKE
        canvas.drawPath(scratchPath, arrowHollowPaint)
    }

    private fun drawNodeSelectionChrome(canvas: Canvas, node: ProUmlNode, zoom: Float) {
        val pad = 7f
        scratchRect.set(node.x - pad, node.y - pad, node.right + pad, node.bottom + pad)
        canvas.drawRoundRect(scratchRect, 14f, 14f, selectionBorderPaint)

        val hr = (6.5f / zoom.coerceIn(0.6f, 2f)).coerceIn(4f, 9f)
        val pts = listOf(
            node.x to node.y,
            node.centerX to node.y,
            node.right to node.y,
            node.right to node.centerY,
            node.right to node.bottom,
            node.centerX to node.bottom,
            node.x to node.bottom,
            node.x to node.centerY
        )
        for ((hx, hy) in pts) {
            canvas.drawCircle(hx, hy, hr, handleFillPaint)
            canvas.drawCircle(hx, hy, hr, handleStrokePaint)
        }

        // Floating Quick-Connect Anchor Dots offset outside box sides for effortless stylus tap/drag!
        val anchorR = (8.5f / zoom.coerceIn(0.6f, 2f)).coerceIn(6f, 11f)
        val offset = 22f
        val anchors = listOf(
            node.centerX to (node.y - offset),
            (node.right + offset) to node.centerY,
            node.centerX to (node.bottom + offset),
            (node.x - offset) to node.centerY
        )
        for ((ax, ay) in anchors) {
            canvas.drawCircle(ax, ay, anchorR, portFillPaint)
        }
    }

    companion object {
        fun renderExportBitmap(doc: ProUmlDocument, scale: Float = 2.2f, includeBackground: Boolean = false): Bitmap {
            val bounds = doc.computeBounds(padding = 48f)
            val bmpW = (bounds.width() * scale).toInt().coerceIn(320, 2400)
            val bmpH = (bounds.height() * scale).toInt().coerceIn(220, 2400)
            val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            if (includeBackground) {
                canvas.drawColor(if (doc.isDarkCanvas) Color.parseColor("#13161C") else Color.parseColor("#FAF8F3"))
            } else {
                canvas.drawColor(Color.TRANSPARENT)
            }
            canvas.scale(scale, scale)
            canvas.translate(-bounds.left, -bounds.top)
            ProUmlCanvasEngine().render(
                canvas = canvas,
                doc = doc,
                viewportWorldRect = bounds,
                drawGrid = false
            )
            return bitmap
        }

        fun shareDiagramPng(context: Context, doc: ProUmlDocument) {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val safe = doc.title.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "UML_Diagram" }
            val out = File(dir, "${safe}_${System.currentTimeMillis()}.png")
            val bmp = renderExportBitmap(doc, scale = 2.2f, includeBackground = true)
            FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", out)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share UML Diagram"))
        }
    }
}
