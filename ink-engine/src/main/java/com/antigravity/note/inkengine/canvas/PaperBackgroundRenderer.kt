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
                val gridSize = MATH_GRID_SPACING
                var minorCount = 0
                var y = gridSize
                var lineIdx = 0
                while (y < bottomGridEnd) {
                    if (y >= topGridStart - gridSize * 0.5f && lineIdx % 5 != 0) {
                        minorCount = emitLine(canvas, buf, minorCount, 0f, y, width, y, currentGridLinePaint)
                    }
                    y += gridSize
                    lineIdx++
                }
                var x = gridSize
                lineIdx = 0
                while (x < width) {
                    if (lineIdx % 5 != 0) {
                        minorCount = emitLine(canvas, buf, minorCount, x, 0f, x, height, currentGridLinePaint)
                    }
                    x += gridSize
                    lineIdx++
                }
                if (minorCount > 0) canvas.drawLines(buf, 0, minorCount, currentGridLinePaint)

                var majorCount = 0
                y = gridSize
                lineIdx = 0
                while (y < bottomGridEnd) {
                    if (y >= topGridStart - gridSize * 0.5f && lineIdx % 5 == 0) {
                        majorCount = emitLine(canvas, buf, majorCount, 0f, y, width, y, currentMajorGridLinePaint)
                    }
                    y += gridSize
                    lineIdx++
                }
                x = gridSize
                lineIdx = 0
                while (x < width) {
                    if (lineIdx % 5 == 0) {
                        majorCount = emitLine(canvas, buf, majorCount, x, 0f, x, height, currentMajorGridLinePaint)
                    }
                    x += gridSize
                    lineIdx++
                }
                if (majorCount > 0) canvas.drawLines(buf, 0, majorCount, currentMajorGridLinePaint)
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
                val gridSize = MATH_GRID_SPACING
                val startY = kotlin.math.floor((viewport.top - 50f) / gridSize) * gridSize
                val endY = kotlin.math.ceil((viewport.bottom + 50f) / gridSize) * gridSize
                val startX = kotlin.math.floor((viewport.left - 50f) / gridSize) * gridSize
                val endX = kotlin.math.ceil((viewport.right + 50f) / gridSize) * gridSize

                var minorCount = 0
                var y = startY
                while (y <= endY) {
                    val idx = kotlin.math.round(y / gridSize).toInt()
                    if (idx % 5 != 0) {
                        minorCount = emitLine(canvas, buf, minorCount, viewport.left - 100f, y, viewport.right + 100f, y, currentGridLinePaint)
                    }
                    y += gridSize
                }
                var x = startX
                while (x <= endX) {
                    val idx = kotlin.math.round(x / gridSize).toInt()
                    if (idx % 5 != 0) {
                        minorCount = emitLine(canvas, buf, minorCount, x, viewport.top - 100f, x, viewport.bottom + 100f, currentGridLinePaint)
                    }
                    x += gridSize
                }
                if (minorCount > 0) canvas.drawLines(buf, 0, minorCount, currentGridLinePaint)

                var majorCount = 0
                y = startY
                while (y <= endY) {
                    val idx = kotlin.math.round(y / gridSize).toInt()
                    if (idx % 5 == 0) {
                        majorCount = emitLine(canvas, buf, majorCount, viewport.left - 100f, y, viewport.right + 100f, y, currentMajorGridLinePaint)
                    }
                    y += gridSize
                }
                x = startX
                while (x <= endX) {
                    val idx = kotlin.math.round(x / gridSize).toInt()
                    if (idx % 5 == 0) {
                        majorCount = emitLine(canvas, buf, majorCount, x, viewport.top - 100f, x, viewport.bottom + 100f, currentMajorGridLinePaint)
                    }
                    x += gridSize
                }
                if (majorCount > 0) canvas.drawLines(buf, 0, majorCount, currentMajorGridLinePaint)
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
        }
    }
}
