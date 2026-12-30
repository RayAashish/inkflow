package com.antigravity.note.inkengine.canvas

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.antigravity.note.document.model.PaperTemplate

/**
 * Shared renderer for paper backgrounds across the live canvas, PDF exporter, and PNG exporter.
 * Features batched drawLines/drawPoints rendering for 144Hz frame times and physical A4 Notebook framing.
 */
object PaperBackgroundRenderer {

    const val A4_WIDTH = 2100f
    const val A4_HEIGHT = 2970f
    const val MATH_GRID_SPACING = 36f // Crisp 0.56x math grid cell size (~half–3/4 of original 64f)

    private const val SCRATCH_FLOATS = 8192
    private val threadLocalLineBuffer = ThreadLocal.withInitial { FloatArray(SCRATCH_FLOATS) }

    private val deskPaintLight by lazy {
        Paint().apply {
            color = Color.parseColor("#E5E1D8")
            style = Paint.Style.FILL
        }
    }

    private val deskPaintDark by lazy {
        Paint().apply {
            color = Color.parseColor("#0D0F13")
            style = Paint.Style.FILL
        }
    }

    private val paperPaint by lazy {
        Paint().apply {
            color = Color.parseColor("#FCFAF6")
            style = Paint.Style.FILL
        }
    }

    private val darkPaperPaint by lazy {
        Paint().apply {
            color = Color.parseColor("#18191D")
            style = Paint.Style.FILL
        }
    }

    // Soft ambient A4 sheet elevation shadow
    private val sheetShadowPaintLight by lazy {
        Paint().apply {
            color = Color.parseColor("#1C0F172A")
            style = Paint.Style.FILL
        }
    }

    private val sheetShadowOuterPaintLight by lazy {
        Paint().apply {
            color = Color.parseColor("#0E0F172A")
            style = Paint.Style.FILL
        }
    }

    private val sheetShadowPaintDark by lazy {
        Paint().apply {
            color = Color.parseColor("#55000000")
            style = Paint.Style.FILL
        }
    }

    private val polarLabelPaintLight by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#334155")
            textSize = 26f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
    }
    private val polarLabelPaintDark by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            textSize = 26f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
    }
    private val coordAxisPaintLight by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111827")
            strokeWidth = 3.4f
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
    }
    private val coordAxisPaintDark by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E2E8F0")
            strokeWidth = 3.4f
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
    }
    private val coordTickPaintLight by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111827")
            strokeWidth = 2.4f
            style = Paint.Style.STROKE
        }
    }
    private val coordTickPaintDark by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E2E8F0")
            strokeWidth = 2.4f
            style = Paint.Style.STROKE
        }
    }
    private val coordNumPaintLight by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1F2937")
            textSize = 24f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
    }
    private val coordNumPaintDark by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            textSize = 24f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
    }
    private val coordLabelPaintLight by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111827")
            textSize = 34f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
    }
    private val coordLabelPaintDark by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E2E8F0")
            textSize = 34f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
    }

    // Subtle notebook spine gradient along left edge of A4 sheet
    private val spinePaintLight by lazy {
        Paint().apply {
            style = Paint.Style.FILL
            shader = LinearGradient(0f, 0f, 38f, 0f, Color.parseColor("#24000000"), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        }
    }

    private val spinePaintDark by lazy {
        Paint().apply {
            style = Paint.Style.FILL
            shader = LinearGradient(0f, 0f, 38f, 0f, Color.parseColor("#44000000"), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        }
    }

    private val notebookHeaderDividerLight by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#33B45309")
            strokeWidth = 2.2f
        }
    }

    private val notebookHeaderDividerDark by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#44F59E0B")
            strokeWidth = 2.2f
        }
    }

    private val notebookHeaderTextLight by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#88685D4E")
            textSize = 28f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
    }

    private val notebookHeaderTextDark by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#88CBD5E1")
            textSize = 28f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
    }

    private val notebookFooterTextLight by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#77685D4E")
            textSize = 24f
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
    }

    private val notebookFooterTextDark by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#7794A3B8")
            textSize = 24f
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
    }

    private val cornerCurlShadowPaint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#24000000")
            style = Paint.Style.FILL
        }
    }

    private val cornerCurlTabPaintLight by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F1EBE0")
            style = Paint.Style.FILL
        }
    }

    private val cornerCurlTabPaintDark by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2A2D35")
            style = Paint.Style.FILL
        }
    }

    private val cornerCurlBorderLight by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#4478716C")
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
    }

    private val cornerCurlBorderDark by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#4494A3B8")
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
    }

    private val cornerCurlPath = Path()
    private val cornerCurlShadowPath = Path()

    // Math Grid / Sub-grid Lines
    private val gridLinePaint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2A000000") // Crisp subtle minor grid in light mode
            strokeWidth = 1.25f
        }
    }

    private val darkGridLinePaint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#32FFFFFF") // Crisp subtle minor grid in dark mode
            strokeWidth = 1.25f
        }
    }

    // Major Grid Lines (every 5th line)
    private val majorGridLinePaint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#44000000") // 27% black
            strokeWidth = 1.95f
        }
    }

    private val darkMajorGridLinePaint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#52FFFFFF") // 32% white
            strokeWidth = 1.95f
        }
    }

    // Margin Lines (Ruled / Cornell)
    private val marginLinePaint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#55D32F2F")
            strokeWidth = 2.4f
        }
    }

    private val darkMarginLinePaint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#77EF5350")
            strokeWidth = 2.4f
        }
    }

    // Dot Grid (Paint configured with ROUND cap for ultra-fast batched drawPoints)
    private val dotPaint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#4A000000")
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = 5.6f
        }
    }

    private val darkDotPaint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#55FFFFFF")
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = 5.6f
        }
    }

    // Fixed Page Boundary Border
    private val pageBorderPaint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#33000000")
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
    }

    private val darkPageBorderPaint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#44FFFFFF")
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
    }

    private inline fun emitLine(
        canvas: Canvas,
        buf: FloatArray,
        idx: Int,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        paint: Paint
    ): Int {
        var nextIdx = idx
        if (nextIdx + 4 > buf.size) {
            canvas.drawLines(buf, 0, nextIdx, paint)
            nextIdx = 0
        }
        buf[nextIdx] = x1
        buf[nextIdx + 1] = y1
        buf[nextIdx + 2] = x2
        buf[nextIdx + 3] = y2
        return nextIdx + 4
    }

    private inline fun emitPoint(
        canvas: Canvas,
        buf: FloatArray,
        idx: Int,
        x: Float,
        y: Float,
        paint: Paint
    ): Int {
        var nextIdx = idx
        if (nextIdx + 2 > buf.size) {
            canvas.drawPoints(buf, 0, nextIdx, paint)
            nextIdx = 0
        }
        buf[nextIdx] = x
        buf[nextIdx + 1] = y
        return nextIdx + 2
    }

    fun drawDeskBackdrop(canvas: Canvas, isDark: Boolean) {
        canvas.drawColor(if (isDark) deskPaintDark.color else deskPaintLight.color)
    }

    fun drawPaper(
        canvas: Canvas,
        template: PaperTemplate,
        width: Float,
        height: Float,
        isDark: Boolean = false,
        isNotebookStyle: Boolean = false,
        pageTitle: String? = null,
        pageNumberText: String? = null,
        canTurnNext: Boolean = true,
        canTurnPrev: Boolean = false
    ) {
        val currentPaperPaint = if (isDark) darkPaperPaint else paperPaint
        val currentGridLinePaint = if (isDark) darkGridLinePaint else gridLinePaint
        val currentMajorGridLinePaint = if (isDark) darkMajorGridLinePaint else majorGridLinePaint
        val currentMarginLinePaint = if (isDark) darkMarginLinePaint else marginLinePaint
        val currentDotPaint = if (isDark) darkDotPaint else dotPaint
        val currentBorderPaint = if (isDark) darkPageBorderPaint else pageBorderPaint

        // Cast multi-stop elevation shadow onto desk surface
        if (isNotebookStyle) {
            if (!isDark) {
                canvas.drawRoundRect(16f, 20f, width + 24f, height + 28f, 12f, 12f, sheetShadowOuterPaintLight)
                canvas.drawRoundRect(8f, 10f, width + 14f, height + 16f, 8f, 8f, sheetShadowPaintLight)
            } else {
                canvas.drawRoundRect(10f, 14f, width + 18f, height + 20f, 10f, 10f, sheetShadowPaintDark)
            }
        }

        // Draw base paper background color
        canvas.drawRect(0f, 0f, width, height, currentPaperPaint)

        val buf = threadLocalLineBuffer.get()!!
        val topGridStart = if (isNotebookStyle) 136f else 64f
        val bottomGridEnd = if (isNotebookStyle) height - 80f else height

        when (template) {
            PaperTemplate.BLANK -> {
                // Pure clean paper
            }
            PaperTemplate.RULED -> {
                val lineSpacing = 64f
                var count = 0
                var y = maxOf(140f, topGridStart)
                while (y < bottomGridEnd) {
                    count = emitLine(canvas, buf, count, 0f, y, width, y, currentGridLinePaint)
                    y += lineSpacing
                }
                if (count > 0) canvas.drawLines(buf, 0, count, currentGridLinePaint)
                canvas.drawLine(180f, 0f, 180f, height, currentMarginLinePaint)
            }
            PaperTemplate.GRID -> {
                // Uniform crisp square math grid matching attached graph notebook reference
                val gridSize = 48f
                var count = 0
                val startY = if (isNotebookStyle) {
                    kotlin.math.ceil(topGridStart / gridSize) * gridSize
                } else gridSize
                var y = startY
                while (y < bottomGridEnd) {
                    count = emitLine(canvas, buf, count, 0f, y, width, y, currentGridLinePaint)
                    y += gridSize
                }
                var x = gridSize
                while (x < width) {
                    count = emitLine(canvas, buf, count, x, if (isNotebookStyle) startY - gridSize else 0f, x, bottomGridEnd, currentGridLinePaint)
                    x += gridSize
                }
                if (count > 0) canvas.drawLines(buf, 0, count, currentGridLinePaint)
            }
            PaperTemplate.COORDINATE_GRAPH -> {
                // Advanced Coordinate Graph Paper: crisp uniform grid + bold X & Y axes + arrows + ticks + unit numbers
                val unitPx = 80f
                val subTop = if (isNotebookStyle) (kotlin.math.ceil(topGridStart / unitPx) * unitPx) else 0f
                val originX = kotlin.math.round((width * 0.5f) / unitPx) * unitPx
                val originY = kotlin.math.round((((subTop + bottomGridEnd) * 0.5f)) / unitPx) * unitPx

                var count = 0
                var gy = if (isNotebookStyle) subTop else unitPx
                while (gy < bottomGridEnd) {
                    count = emitLine(canvas, buf, count, 0f, gy, width, gy, currentGridLinePaint)
                    gy += unitPx
                }
                var gx = unitPx
                while (gx < width) {
                    count = emitLine(canvas, buf, count, gx, subTop, gx, bottomGridEnd, currentGridLinePaint)
                    gx += unitPx
                }
                if (count > 0) canvas.drawLines(buf, 0, count, currentGridLinePaint)

                drawCoordinateAxesAndLabels(canvas, originX, originY, 0f, subTop, width, bottomGridEnd, unitPx, isDark)
            }
            PaperTemplate.DOT -> {
                val dotSpacing = 64f
                var count = 0
                var y = dotSpacing
                while (y < bottomGridEnd) {
                    if (y >= topGridStart - 16f) {
                        var x = dotSpacing
                        while (x < width) {
                            count = emitPoint(canvas, buf, count, x, y, currentDotPaint)
                            x += dotSpacing
                        }
                    }
                    y += dotSpacing
                }
                if (count > 0) canvas.drawPoints(buf, 0, count, currentDotPaint)
            }
            PaperTemplate.CORNELL -> {
                val cueColumnX = 400f
                val summaryY = (height - 800f).coerceAtLeast(600f)
                val lineSpacing = 64f

                canvas.drawLine(cueColumnX, 140f, cueColumnX, summaryY, currentMarginLinePaint)
                canvas.drawLine(0f, 140f, width, 140f, currentMarginLinePaint)
                canvas.drawLine(0f, summaryY, width, summaryY, currentMarginLinePaint)

                var count = 0
                var y = 140f + lineSpacing
                while (y < summaryY) {
                    count = emitLine(canvas, buf, count, cueColumnX, y, width, y, currentGridLinePaint)
                    y += lineSpacing
                }
                if (count > 0) canvas.drawLines(buf, 0, count, currentGridLinePaint)
            }
            PaperTemplate.HEX -> {
                val hexRadius = 42f
                val h = hexRadius * kotlin.math.sqrt(3f) / 2f
                var count = 0
                var y = h
                while (y < height) {
                    count = emitLine(canvas, buf, count, 0f, y, width, y, currentGridLinePaint)
                    y += h
                }
                val sqrt3 = kotlin.math.sqrt(3f)
                val diagSpacing = 2f * h
                var c1 = -sqrt3 * width
                while (c1 <= height) {
                    val y1 = maxOf(0f, c1)
                    val x1 = (y1 - c1) / sqrt3
                    val y2 = minOf(height, sqrt3 * width + c1)
                    val x2 = (y2 - c1) / sqrt3
                    count = emitLine(canvas, buf, count, x1, y1, x2, y2, currentGridLinePaint)
                    c1 += diagSpacing
                }
                var c2 = 0f
                while (c2 <= height + sqrt3 * width) {
                    val y1 = maxOf(0f, c2 - sqrt3 * width)
                    val x1 = (c2 - y1) / sqrt3
                    val y2 = minOf(height, c2)
                    val x2 = (c2 - y2) / sqrt3
                    count = emitLine(canvas, buf, count, x1, y1, x2, y2, currentGridLinePaint)
                    c2 += diagSpacing
                }
                if (count > 0) canvas.drawLines(buf, 0, count, currentGridLinePaint)
            }
            PaperTemplate.ISOMETRIC -> {
                val step = 56f
                val sqrt3 = kotlin.math.sqrt(3f)
                val vStep = step * sqrt3 * 0.5f
                var count = 0
                var y = topGridStart
                while (y < bottomGridEnd) {
                    count = emitLine(canvas, buf, count, 0f, y, width, y, currentGridLinePaint)
                    y += vStep
                }
                val diagSpacing = step * sqrt3
                var c1 = -sqrt3 * width
                while (c1 <= bottomGridEnd) {
                    val y1 = maxOf(topGridStart, c1)
                    val x1 = (y1 - c1) / sqrt3
                    val y2 = minOf(bottomGridEnd, sqrt3 * width + c1)
                    val x2 = (y2 - c1) / sqrt3
                    count = emitLine(canvas, buf, count, x1, y1, x2, y2, currentGridLinePaint)
                    c1 += diagSpacing
                }
                var c2 = topGridStart
                while (c2 <= bottomGridEnd + sqrt3 * width) {
                    val y1 = maxOf(topGridStart, c2 - sqrt3 * width)
                    val x1 = (c2 - y1) / sqrt3
                    val y2 = minOf(bottomGridEnd, c2)
                    val x2 = (c2 - y2) / sqrt3
                    count = emitLine(canvas, buf, count, x1, y1, x2, y2, currentGridLinePaint)
                    c2 += diagSpacing
                }
                if (count > 0) canvas.drawLines(buf, 0, count, currentGridLinePaint)
            }
            PaperTemplate.ENGINEERING_GRID -> {
                val minor = 24f
                val major = minor * 5f
                val startY = kotlin.math.ceil(topGridStart / minor) * minor
                var count = 0
                var y = startY
                while (y < bottomGridEnd) {
                    count = emitLine(canvas, buf, count, 0f, y, width, y, currentGridLinePaint)
                    y += minor
                }
                var x = minor
                while (x < width) {
                    count = emitLine(canvas, buf, count, x, topGridStart, x, bottomGridEnd, currentGridLinePaint)
                    x += minor
                }
                if (count > 0) canvas.drawLines(buf, 0, count, currentGridLinePaint)
                count = 0
                var my = kotlin.math.ceil(topGridStart / major) * major
                while (my < bottomGridEnd) {
                    count = emitLine(canvas, buf, count, 0f, my, width, my, currentMajorGridLinePaint)
                    my += major
                }
                var mx = major
                while (mx < width) {
                    count = emitLine(canvas, buf, count, mx, topGridStart, mx, bottomGridEnd, currentMajorGridLinePaint)
                    mx += major
                }
                if (count > 0) canvas.drawLines(buf, 0, count, currentMajorGridLinePaint)
            }
            PaperTemplate.POLAR_GRAPH -> {
                val cx = width * 0.5f
                val cy = (topGridStart + bottomGridEnd) * 0.5f
                val maxR = minOf(width, bottomGridEnd - topGridStart) * 0.45f
                val ringStep = (maxR / 10f).coerceAtLeast(36f)
                var r = ringStep
                var ringIdx = 1
                while (r <= maxR + 1f) {
                    canvas.drawCircle(cx, cy, r, if (ringIdx % 5 == 0) currentMajorGridLinePaint else currentGridLinePaint)
                    r += ringStep
                    ringIdx++
                }
                var deg = 0
                while (deg < 360) {
                    val rad = Math.toRadians(deg.toDouble())
                    val ex = cx + maxR * kotlin.math.cos(rad).toFloat()
                    val ey = cy + maxR * kotlin.math.sin(rad).toFloat()
                    canvas.drawLine(cx, cy, ex, ey, if (deg % 90 == 0) currentMajorGridLinePaint else currentGridLinePaint)
                    deg += 15
                }
                val lblPaint = if (isDark) polarLabelPaintDark else polarLabelPaintLight
                canvas.drawText("0°", cx + maxR + 30f, cy + 9f, lblPaint)
                canvas.drawText("90°", cx, cy - maxR - 16f, lblPaint)
                canvas.drawText("180°", cx - maxR - 38f, cy + 9f, lblPaint)
                canvas.drawText("270°", cx, cy + maxR + 34f, lblPaint)
            }
            PaperTemplate.WIDE_RULED -> {
                val spacing = 88f
                var count = 0
                var y = maxOf(160f, topGridStart)
                while (y < bottomGridEnd) {
                    count = emitLine(canvas, buf, count, 0f, y, width, y, currentGridLinePaint)
                    y += spacing
                }
                if (count > 0) canvas.drawLines(buf, 0, count, currentGridLinePaint)
                canvas.drawLine(200f, 0f, 200f, height, currentMarginLinePaint)
            }
            PaperTemplate.LEGAL_PAD -> {
                val spacing = 52f
                val hdrY = maxOf(160f, topGridStart + 40f)
                canvas.drawLine(0f, hdrY, width, hdrY, currentMarginLinePaint)
                var count = 0
                var y = hdrY + spacing
                while (y < bottomGridEnd) {
                    count = emitLine(canvas, buf, count, 0f, y, width, y, currentGridLinePaint)
                    y += spacing
                }
                if (count > 0) canvas.drawLines(buf, 0, count, currentGridLinePaint)
                canvas.drawLine(196f, 0f, 196f, height, currentMarginLinePaint)
                canvas.drawLine(210f, 0f, 210f, height, currentMarginLinePaint)
            }
            PaperTemplate.MUSIC_STAFF -> {
                val lineGap = 24f
                val staffGap = 108f
                val padX = 110f
                var count = 0
                var y = maxOf(190f, topGridStart + 50f)
                while (y + lineGap * 4f < bottomGridEnd - 40f) {
                    for (l in 0..4) {
                        val ly = y + l * lineGap
                        count = emitLine(canvas, buf, count, padX, ly, width - padX, ly, currentMajorGridLinePaint)
                    }
                    y += lineGap * 4f + staffGap
                }
                if (count > 0) canvas.drawLines(buf, 0, count, currentMajorGridLinePaint)
            }
            PaperTemplate.TWO_COLUMN -> {
                val midX = width * 0.5f
                val hdrY = maxOf(148f, topGridStart + 24f)
                val spacing = 64f
                canvas.drawLine(0f, hdrY, width, hdrY, currentMarginLinePaint)
                canvas.drawLine(midX, hdrY, midX, bottomGridEnd, currentMarginLinePaint)
                var count = 0
                var y = hdrY + spacing
                while (y < bottomGridEnd) {
                    count = emitLine(canvas, buf, count, 0f, y, width, y, currentGridLinePaint)
                    y += spacing
                }
                if (count > 0) canvas.drawLines(buf, 0, count, currentGridLinePaint)
            }
            PaperTemplate.SEYES -> {
                val minor = 24f
                val major = minor * 4f // 96px major square with 3 horizontal sub-guides
                var count = 0
                var y = kotlin.math.ceil(topGridStart / minor) * minor
                while (y < bottomGridEnd) {
                    count = emitLine(canvas, buf, count, 0f, y, width, y, currentGridLinePaint)
                    y += minor
                }
                if (count > 0) canvas.drawLines(buf, 0, count, currentGridLinePaint)
                count = 0
                var my = kotlin.math.ceil(topGridStart / major) * major
                while (my < bottomGridEnd) {
                    count = emitLine(canvas, buf, count, 0f, my, width, my, currentMajorGridLinePaint)
                    my += major
                }
                var mx = major
                while (mx < width) {
                    count = emitLine(canvas, buf, count, mx, topGridStart, mx, bottomGridEnd, currentMajorGridLinePaint)
                    mx += major
                }
                if (count > 0) canvas.drawLines(buf, 0, count, currentMajorGridLinePaint)
                canvas.drawLine(192f, 0f, 192f, height, currentMarginLinePaint)
            }
        }

        // Physical Notebook Spine, Header Title, Page Number, and Subtle Corner Peel Tabs
        if (isNotebookStyle) {
            // Left binding spine shade
            canvas.drawRect(0f, 0f, 38f, height, if (isDark) spinePaintDark else spinePaintLight)

            // Header rule
            val divPaint = if (isDark) notebookHeaderDividerDark else notebookHeaderDividerLight
            canvas.drawLine(88f, 108f, width - 88f, 108f, divPaint)

            if (!pageTitle.isNullOrBlank()) {
                val headerPaint = if (isDark) notebookHeaderTextDark else notebookHeaderTextLight
                val clippedTitle = if (pageTitle.length > 52) pageTitle.take(50) + "…" else pageTitle
                canvas.drawText(clippedTitle, 92f, 84f, headerPaint)
            }

            if (!pageNumberText.isNullOrBlank()) {
                val footerPaint = if (isDark) notebookFooterTextDark else notebookFooterTextLight
                canvas.drawText(pageNumberText, width - 92f, height - 34f, footerPaint)
            }

            // Subtle bottom-right dog-ear peel tab indicating interactive page-curl
            if (canTurnNext) {
                val peel = 68f
                cornerCurlShadowPath.reset()
                cornerCurlShadowPath.moveTo(width - peel, height)
                cornerCurlShadowPath.lineTo(width, height - peel)
                cornerCurlShadowPath.lineTo(width - peel + 10f, height - peel + 10f)
                cornerCurlShadowPath.close()
                canvas.drawPath(cornerCurlShadowPath, cornerCurlShadowPaint)

                cornerCurlPath.reset()
                cornerCurlPath.moveTo(width - peel, height)
                cornerCurlPath.lineTo(width - peel, height - peel)
                cornerCurlPath.lineTo(width, height - peel)
                cornerCurlPath.close()
                canvas.drawPath(cornerCurlPath, if (isDark) cornerCurlTabPaintDark else cornerCurlTabPaintLight)
                canvas.drawPath(cornerCurlPath, if (isDark) cornerCurlBorderDark else cornerCurlBorderLight)
            }

            // Subtle bottom-left dog-ear peel tab if previous page / index exists
            if (canTurnPrev) {
                val peel = 68f
                cornerCurlPath.reset()
                cornerCurlPath.moveTo(peel, height)
                cornerCurlPath.lineTo(peel, height - peel)
                cornerCurlPath.lineTo(0f, height - peel)
                cornerCurlPath.close()
                canvas.drawPath(cornerCurlPath, if (isDark) cornerCurlTabPaintDark else cornerCurlTabPaintLight)
                canvas.drawPath(cornerCurlPath, if (isDark) cornerCurlBorderDark else cornerCurlBorderLight)
            }
        }

        // Draw crisp page boundary border
        canvas.drawRect(0f, 0f, width, height, currentBorderPaint)
    }

    fun drawInfinitePaper(
        canvas: Canvas,
        template: PaperTemplate,
        viewport: RectF,
        isDark: Boolean = false
    ) {
        val currentGridLinePaint = if (isDark) darkGridLinePaint else gridLinePaint
        val currentMajorGridLinePaint = if (isDark) darkMajorGridLinePaint else majorGridLinePaint
        val currentMarginLinePaint = if (isDark) darkMarginLinePaint else marginLinePaint
        val currentDotPaint = if (isDark) darkDotPaint else dotPaint
        val buf = threadLocalLineBuffer.get()!!

        when (template) {
            PaperTemplate.BLANK -> {
                // Pure blank infinite canvas
            }
            PaperTemplate.RULED -> {
                val lineSpacing = 64f
                val startY = kotlin.math.floor((viewport.top - 50f) / lineSpacing) * lineSpacing
                val endY = kotlin.math.ceil((viewport.bottom + 50f) / lineSpacing) * lineSpacing
                var count = 0
                var y = startY
                while (y <= endY) {
                    count = emitLine(canvas, buf, count, viewport.left - 100f, y, viewport.right + 100f, y, currentGridLinePaint)
                    y += lineSpacing
                }
                if (count > 0) canvas.drawLines(buf, 0, count, currentGridLinePaint)
                if (viewport.left <= 200f && viewport.right >= 160f) {
                    canvas.drawLine(180f, viewport.top - 100f, 180f, viewport.bottom + 100f, currentMarginLinePaint)
                }
            }
            PaperTemplate.GRID -> {
                val gridSize = 48f
                val startY = kotlin.math.floor((viewport.top - 50f) / gridSize) * gridSize
                val endY = kotlin.math.ceil((viewport.bottom + 50f) / gridSize) * gridSize
                val startX = kotlin.math.floor((viewport.left - 50f) / gridSize) * gridSize
                val endX = kotlin.math.ceil((viewport.right + 50f) / gridSize) * gridSize

                var count = 0
                var y = startY
                while (y <= endY) {
                    count = emitLine(canvas, buf, count, viewport.left - 100f, y, viewport.right + 100f, y, currentGridLinePaint)
                    y += gridSize
                }
                var x = startX
                while (x <= endX) {
                    count = emitLine(canvas, buf, count, x, viewport.top - 100f, x, viewport.bottom + 100f, currentGridLinePaint)
                    x += gridSize
                }
                if (count > 0) canvas.drawLines(buf, 0, count, currentGridLinePaint)
            }
            PaperTemplate.COORDINATE_GRAPH -> {
                val unitPx = 80f
                val startY = kotlin.math.floor((viewport.top - 50f) / unitPx) * unitPx
                val endY = kotlin.math.ceil((viewport.bottom + 50f) / unitPx) * unitPx
                val startX = kotlin.math.floor((viewport.left - 50f) / unitPx) * unitPx
                val endX = kotlin.math.ceil((viewport.right + 50f) / unitPx) * unitPx

                var count = 0
                var y = startY
                while (y <= endY) {
                    count = emitLine(canvas, buf, count, viewport.left - 100f, y, viewport.right + 100f, y, currentGridLinePaint)
                    y += unitPx
                }
                var x = startX
                while (x <= endX) {
                    count = emitLine(canvas, buf, count, x, viewport.top - 100f, x, viewport.bottom + 100f, currentGridLinePaint)
                    x += unitPx
                }
                if (count > 0) canvas.drawLines(buf, 0, count, currentGridLinePaint)

                // Infinite graph origin anchored at (1040, 1440) = center of initial A4 view
                drawCoordinateAxesAndLabels(canvas, 1040f, 1440f, viewport.left, viewport.top, viewport.right, viewport.bottom, unitPx, isDark)
            }
            PaperTemplate.DOT -> {
                val dotSpacing = 64f
                val startY = kotlin.math.floor((viewport.top - 50f) / dotSpacing) * dotSpacing
                val endY = kotlin.math.ceil((viewport.bottom + 50f) / dotSpacing) * dotSpacing
                val startX = kotlin.math.floor((viewport.left - 50f) / dotSpacing) * dotSpacing
                val endX = kotlin.math.ceil((viewport.right + 50f) / dotSpacing) * dotSpacing
                var count = 0
                var y = startY
                while (y <= endY) {
                    var x = startX
                    while (x <= endX) {
                        count = emitPoint(canvas, buf, count, x, y, currentDotPaint)
                        x += dotSpacing
                    }
                    y += dotSpacing
                }
                if (count > 0) canvas.drawPoints(buf, 0, count, currentDotPaint)
            }
            PaperTemplate.CORNELL -> {
                val lineSpacing = 64f
                val startY = kotlin.math.floor((viewport.top - 50f) / lineSpacing) * lineSpacing
                val endY = kotlin.math.ceil((viewport.bottom + 50f) / lineSpacing) * lineSpacing
                var count = 0
                var y = startY
                while (y <= endY) {
                    count = emitLine(canvas, buf, count, viewport.left - 100f, y, viewport.right + 100f, y, currentGridLinePaint)
                    y += lineSpacing
                }
                if (count > 0) canvas.drawLines(buf, 0, count, currentGridLinePaint)
                if (viewport.left <= 420f && viewport.right >= 380f) {
                    canvas.drawLine(400f, viewport.top - 100f, 400f, viewport.bottom + 100f, currentMarginLinePaint)
                }
            }
            PaperTemplate.HEX -> {
                val hexRadius = 42f
                val h = hexRadius * kotlin.math.sqrt(3f) / 2f
                val startY = kotlin.math.floor((viewport.top - 50f) / h) * h
                val endY = kotlin.math.ceil((viewport.bottom + 50f) / h) * h
                var count = 0
                var y = startY
                while (y <= endY) {
                    count = emitLine(canvas, buf, count, viewport.left - 100f, y, viewport.right + 100f, y, currentGridLinePaint)
                    y += h
                }

                val sqrt3 = kotlin.math.sqrt(3f)
                val diagSpacing = 2f * h
                val minC1 = (viewport.top - 100f) - sqrt3 * (viewport.right + 100f)
                val maxC1 = (viewport.bottom + 100f) - sqrt3 * (viewport.left - 100f)
                val startC1 = kotlin.math.floor(minC1 / diagSpacing) * diagSpacing
                var c1 = startC1
                while (c1 <= maxC1) {
                    val y1 = viewport.top - 100f
                    val x1 = (y1 - c1) / sqrt3
                    val y2 = viewport.bottom + 100f
                    val x2 = (y2 - c1) / sqrt3
                    count = emitLine(canvas, buf, count, x1, y1, x2, y2, currentGridLinePaint)
                    c1 += diagSpacing
                }

                val minC2 = (viewport.top - 100f) + sqrt3 * (viewport.left - 100f)
                val maxC2 = (viewport.bottom + 100f) + sqrt3 * (viewport.right + 100f)
                val startC2 = kotlin.math.floor(minC2 / diagSpacing) * diagSpacing
                var c2 = startC2
                while (c2 <= maxC2) {
                    val y1 = viewport.top - 100f
                    val x1 = (c2 - y1) / sqrt3
                    val y2 = viewport.bottom + 100f
                    val x2 = (c2 - y2) / sqrt3
                    count = emitLine(canvas, buf, count, x1, y1, x2, y2, currentGridLinePaint)
                    c2 += diagSpacing
                }
                if (count > 0) canvas.drawLines(buf, 0, count, currentGridLinePaint)
            }
            PaperTemplate.ISOMETRIC -> {
                val step = 56f
                val sqrt3 = kotlin.math.sqrt(3f)
                val vStep = step * sqrt3 * 0.5f
                var count = 0
                var y = kotlin.math.floor((viewport.top - 50f) / vStep) * vStep
                while (y <= viewport.bottom + 50f) {
                    count = emitLine(canvas, buf, count, viewport.left - 100f, y, viewport.right + 100f, y, currentGridLinePaint)
                    y += vStep
                }
                val diagSpacing = step * sqrt3
                var c1 = kotlin.math.floor(((viewport.top - 100f) - sqrt3 * (viewport.right + 100f)) / diagSpacing) * diagSpacing
                val maxC1 = (viewport.bottom + 100f) - sqrt3 * (viewport.left - 100f)
                while (c1 <= maxC1) {
                    val y1 = viewport.top - 100f
                    val y2 = viewport.bottom + 100f
                    count = emitLine(canvas, buf, count, (y1 - c1) / sqrt3, y1, (y2 - c1) / sqrt3, y2, currentGridLinePaint)
                    c1 += diagSpacing
                }
                var c2 = kotlin.math.floor(((viewport.top - 100f) + sqrt3 * (viewport.left - 100f)) / diagSpacing) * diagSpacing
                val maxC2 = (viewport.bottom + 100f) + sqrt3 * (viewport.right + 100f)
                while (c2 <= maxC2) {
                    val y1 = viewport.top - 100f
                    val y2 = viewport.bottom + 100f
                    count = emitLine(canvas, buf, count, (c2 - y1) / sqrt3, y1, (c2 - y2) / sqrt3, y2, currentGridLinePaint)
                    c2 += diagSpacing
                }
                if (count > 0) canvas.drawLines(buf, 0, count, currentGridLinePaint)
            }
            PaperTemplate.ENGINEERING_GRID -> {
                val minor = 24f
                val major = minor * 5f
                var count = 0
                var y = kotlin.math.floor((viewport.top - 50f) / minor) * minor
                while (y <= viewport.bottom + 50f) {
                    count = emitLine(canvas, buf, count, viewport.left - 100f, y, viewport.right + 100f, y, currentGridLinePaint)
                    y += minor
                }
                var x = kotlin.math.floor((viewport.left - 50f) / minor) * minor
                while (x <= viewport.right + 50f) {
                    count = emitLine(canvas, buf, count, x, viewport.top - 100f, x, viewport.bottom + 100f, currentGridLinePaint)
                    x += minor
                }
                if (count > 0) canvas.drawLines(buf, 0, count, currentGridLinePaint)
                count = 0
                var my = kotlin.math.floor((viewport.top - 50f) / major) * major
                while (my <= viewport.bottom + 50f) {
                    count = emitLine(canvas, buf, count, viewport.left - 100f, my, viewport.right + 100f, my, currentMajorGridLinePaint)
                    my += major
                }
                var mx = kotlin.math.floor((viewport.left - 50f) / major) * major
                while (mx <= viewport.right + 50f) {
                    count = emitLine(canvas, buf, count, mx, viewport.top - 100f, mx, viewport.bottom + 100f, currentMajorGridLinePaint)
                    mx += major
                }
                if (count > 0) canvas.drawLines(buf, 0, count, currentMajorGridLinePaint)
            }
            PaperTemplate.POLAR_GRAPH -> {
                val cx = 1040f
                val cy = 1440f
                val maxR = 920f
                val ringStep = 92f
                var r = ringStep
                var idx = 1
                while (r <= maxR + 1f) {
                    canvas.drawCircle(cx, cy, r, if (idx % 5 == 0) currentMajorGridLinePaint else currentGridLinePaint)
                    r += ringStep
                    idx++
                }
                var deg = 0
                while (deg < 360) {
                    val rad = Math.toRadians(deg.toDouble())
                    canvas.drawLine(
                        cx, cy,
                        cx + maxR * kotlin.math.cos(rad).toFloat(),
                        cy + maxR * kotlin.math.sin(rad).toFloat(),
                        if (deg % 90 == 0) currentMajorGridLinePaint else currentGridLinePaint
                    )
                    deg += 15
                }
            }
            PaperTemplate.WIDE_RULED -> {
                val spacing = 88f
                var count = 0
                var y = kotlin.math.floor((viewport.top - 50f) / spacing) * spacing
                while (y <= viewport.bottom + 50f) {
                    count = emitLine(canvas, buf, count, viewport.left - 100f, y, viewport.right + 100f, y, currentGridLinePaint)
                    y += spacing
                }
                if (count > 0) canvas.drawLines(buf, 0, count, currentGridLinePaint)
                if (viewport.left <= 220f && viewport.right >= 180f) {
                    canvas.drawLine(200f, viewport.top - 100f, 200f, viewport.bottom + 100f, currentMarginLinePaint)
                }
            }
            PaperTemplate.LEGAL_PAD -> {
                val spacing = 52f
                var count = 0
                var y = kotlin.math.floor((viewport.top - 50f) / spacing) * spacing
                while (y <= viewport.bottom + 50f) {
                    count = emitLine(canvas, buf, count, viewport.left - 100f, y, viewport.right + 100f, y, currentGridLinePaint)
                    y += spacing
                }
                if (count > 0) canvas.drawLines(buf, 0, count, currentGridLinePaint)
                if (viewport.left <= 220f && viewport.right >= 180f) {
                    canvas.drawLine(196f, viewport.top - 100f, 196f, viewport.bottom + 100f, currentMarginLinePaint)
                    canvas.drawLine(210f, viewport.top - 100f, 210f, viewport.bottom + 100f, currentMarginLinePaint)
                }
            }
            PaperTemplate.MUSIC_STAFF -> {
                val lineGap = 24f
                val groupStep = lineGap * 4f + 108f
                var count = 0
                var y = kotlin.math.floor((viewport.top - 100f) / groupStep) * groupStep
                while (y <= viewport.bottom + 100f) {
                    for (l in 0..4) {
                        val ly = y + l * lineGap
                        count = emitLine(canvas, buf, count, viewport.left - 100f, ly, viewport.right + 100f, ly, currentMajorGridLinePaint)
                    }
                    y += groupStep
                }
                if (count > 0) canvas.drawLines(buf, 0, count, currentMajorGridLinePaint)
            }
            PaperTemplate.TWO_COLUMN -> {
                val spacing = 64f
                var count = 0
                var y = kotlin.math.floor((viewport.top - 50f) / spacing) * spacing
                while (y <= viewport.bottom + 50f) {
                    count = emitLine(canvas, buf, count, viewport.left - 100f, y, viewport.right + 100f, y, currentGridLinePaint)
                    y += spacing
                }
                if (count > 0) canvas.drawLines(buf, 0, count, currentGridLinePaint)
                if (viewport.left <= 1070f && viewport.right >= 1030f) {
                    canvas.drawLine(1050f, viewport.top - 100f, 1050f, viewport.bottom + 100f, currentMarginLinePaint)
                }
            }
            PaperTemplate.SEYES -> {
                val minor = 24f
                val major = minor * 4f
                var count = 0
                var y = kotlin.math.floor((viewport.top - 50f) / minor) * minor
                while (y <= viewport.bottom + 50f) {
                    count = emitLine(canvas, buf, count, viewport.left - 100f, y, viewport.right + 100f, y, currentGridLinePaint)
                    y += minor
                }
                if (count > 0) canvas.drawLines(buf, 0, count, currentGridLinePaint)
                count = 0
                var my = kotlin.math.floor((viewport.top - 50f) / major) * major
                while (my <= viewport.bottom + 50f) {
                    count = emitLine(canvas, buf, count, viewport.left - 100f, my, viewport.right + 100f, my, currentMajorGridLinePaint)
                    my += major
                }
                var mx = kotlin.math.floor((viewport.left - 50f) / major) * major
                while (mx <= viewport.right + 50f) {
                    count = emitLine(canvas, buf, count, mx, viewport.top - 100f, mx, viewport.bottom + 100f, currentMajorGridLinePaint)
                    mx += major
                }
                if (count > 0) canvas.drawLines(buf, 0, count, currentMajorGridLinePaint)
                if (viewport.left <= 210f && viewport.right >= 175f) {
                    canvas.drawLine(192f, viewport.top - 100f, 192f, viewport.bottom + 100f, currentMarginLinePaint)
                }
            }
        }
    }

    private fun drawCoordinateAxesAndLabels(
        canvas: Canvas,
        originX: Float,
        originY: Float,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        unitPx: Float,
        isDark: Boolean
    ) {
        val axisPaint = if (isDark) coordAxisPaintDark else coordAxisPaintLight
        val tickPaint = if (isDark) coordTickPaintDark else coordTickPaintLight
        val numPaint = if (isDark) coordNumPaintDark else coordNumPaintLight
        val labelPaint = if (isDark) coordLabelPaintDark else coordLabelPaintLight
        numPaint.textAlign = Paint.Align.CENTER
        labelPaint.textAlign = Paint.Align.CENTER
        val pad = 42f
        val xStart = left + pad
        val xEnd = right - pad
        val yStart = top + pad
        val yEnd = bottom - pad

        // Draw X-axis when visible
        if (originY in top..bottom) {
            canvas.drawLine(xStart, originY, xEnd, originY, axisPaint)
            // Arrowhead on +X end
            val ax = xEnd
            canvas.drawLine(ax - 18f, originY - 10f, ax, originY, axisPaint)
            canvas.drawLine(ax - 18f, originY + 10f, ax, originY, axisPaint)
            canvas.drawText("X", ax - 14f, originY - 22f, labelPaint)

            val minU = kotlin.math.ceil((xStart + 28f - originX) / unitPx).toInt()
            val maxU = kotlin.math.floor((xEnd - 44f - originX) / unitPx).toInt()
            for (u in minU..maxU) {
                if (u == 0) continue
                val tx = originX + u * unitPx
                canvas.drawLine(tx, originY - 9f, tx, originY + 9f, tickPaint)
                canvas.drawText(u.toString(), tx, originY + 34f, numPaint)
            }
        }

        // Draw Y-axis when visible
        if (originX in left..right) {
            canvas.drawLine(originX, yStart, originX, yEnd, axisPaint)
            // Arrowhead on +Y top
            val ay = yStart
            canvas.drawLine(originX - 10f, ay + 18f, originX, ay, axisPaint)
            canvas.drawLine(originX + 10f, ay + 18f, originX, ay, axisPaint)
            labelPaint.textAlign = Paint.Align.LEFT
            canvas.drawText("Y", originX + 18f, ay + 24f, labelPaint)

            numPaint.textAlign = Paint.Align.RIGHT
            val maxYUnit = kotlin.math.floor((originY - (yStart + 36f)) / unitPx).toInt()
            val minYUnit = -kotlin.math.floor(((yEnd - 24f) - originY) / unitPx).toInt()
            for (u in minYUnit..maxYUnit) {
                if (u == 0) continue
                val ty = originY - u * unitPx
                canvas.drawLine(originX - 9f, ty, originX + 9f, ty, tickPaint)
                canvas.drawText(u.toString(), originX - 16f, ty + 8f, numPaint)
            }
        }
    }
}
