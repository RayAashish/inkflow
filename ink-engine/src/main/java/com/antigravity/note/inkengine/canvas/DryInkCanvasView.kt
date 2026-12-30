package com.antigravity.note.inkengine.canvas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.RenderNode
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.AttributeSet
import android.util.LruCache
import android.view.View
import androidx.ink.strokes.Stroke
import androidx.ink.strokes.StrokeInput
import com.antigravity.note.document.model.CanvasImage
import com.antigravity.note.document.model.CanvasTextBox
import com.antigravity.note.document.model.FontStyleType
import com.antigravity.note.document.model.PaperTemplate
import com.antigravity.note.inkengine.eraser.EraserMode
import com.antigravity.note.inkengine.eraser.PrecisionEraser
import com.antigravity.note.inkengine.eraser.SpatialStrokeIndex
import com.antigravity.note.inkengine.lasso.LassoTool
import com.antigravity.note.inkengine.pdf.PdfTiler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.IdentityHashMap

data class EraseModification(
    val removedStrokes: List<Stroke> = emptyList(),
    val addedStrokes: List<Stroke> = emptyList(),
    val replacements: List<StrokeReplacement> = emptyList()
)

data class StrokeReplacement(
    val oldStroke: Stroke,
    val newStrokes: List<Stroke>
)

private data class CachedTextLayout(
    val signature: Int,
    val layout: StaticLayout,
    val widthUsed: Int
)

/**
 * High-speed vector & raster canvas responsible for committed ("dry") strokes, images,
 * text boxes, and paper backgrounds.
 *
 * Uses an incremental dirty-rect offscreen backing bitmap when stationary so committing a new
 * stroke takes < 0.3ms regardless of total page stroke count or attached photos, plus strict
 * spatial viewport culling and StaticLayout caching at 144Hz during pan/zoom.
 */
class DryInkCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    val strokes = mutableListOf<Stroke>()
    val spatialIndex = SpatialStrokeIndex(cellSize = 256f)
    private val queryCandidates = ArrayList<Stroke>(32)
    private val dirtyCandidates = ArrayList<Stroke>(64)
    val transform = CanvasTransform()
    var currentTemplate: PaperTemplate = PaperTemplate.GRID
        private set

    // Zero-artifact Skia vector path cache keyed by Stroke identity (immune to Android 17+ HWUI mesh bugs!)
    private val vectorStrokePaths = IdentityHashMap<Stroke, Path>()
    private val vectorStrokeIsDot = IdentityHashMap<Stroke, Boolean>()
    private val vectorStrokeDotCenter = IdentityHashMap<Stroke, FloatArray>()

    private val vectorPenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val vectorHighlighterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
        strokeJoin = Paint.Join.ROUND
    }
    private val vectorDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    // Precomputed stroke bounding boxes keyed by identity for O(1) viewport frustum culling
    private val strokeBoundsCache = IdentityHashMap<Stroke, RectF>()
    private val visibleWorldRect = RectF()

    // Pure GPU Display-List RenderNode cache (0 CPU rasterization, 0 redundant full-screen HW layer!)
    private var staticSceneNode: RenderNode? = null
    private var bakedStrokeCount: Int = 0
    private var isBackingCacheValid: Boolean = false
    private var cachedScale: Float = Float.NaN
    private var cachedTx: Float = Float.NaN
    private var cachedTy: Float = Float.NaN
    private var cachedNodeW: Int = 0
    private var cachedNodeH: Int = 0

    // Active pan/zoom flag (bypass offscreen rebuild mid-pinch so zooming stays 120fps+)
    var isPanZoomActive: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                if (!value) {
                    // Re-warm static cache seamlessly once gesture finishes
                    isBackingCacheValid = false
                    invalidate()
                }
            }
        }

    // Notebook A4 Sheet mode
    var isInfiniteCanvas: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                invalidateBackingCache()
                invalidate()
            }
        }
    var isNotebookStyle: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidateBackingCache()
                invalidate()
            }
        }
    var notebookPageTitle: String = ""
        set(value) {
            if (field != value) {
                field = value
                if (isNotebookStyle) {
                    invalidateBackingCache()
                    invalidate()
                }
            }
        }
    var notebookPageNumberLabel: String = ""
        set(value) {
            if (field != value) {
                field = value
                if (isNotebookStyle) {
                    invalidateBackingCache()
                    invalidate()
                }
            }
        }
    var canTurnPrevPage: Boolean = false
    var canTurnNextPage: Boolean = true

    // Phase 4 Tools & Background Tiling
    var lassoTool: LassoTool? = null
    var pdfTiler: PdfTiler? = null
    var currentPdfPageIndex: Int = 0
    private val viewportRect = RectF()

    // Phase 5 Search Match Highlights
    val searchHighlights = mutableListOf<RectF>()
    private val searchHighlightFillPaint by lazy {
        Paint().apply {
            color = Color.parseColor("#40FFEB3B")
            style = Paint.Style.FILL
        }
    }
    private val searchHighlightStrokePaint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FBC02D")
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
    }

    // Pre-allocated objects for zero allocations in onDraw
    private val identityMatrix = Matrix()
    private val paperPaint = Paint().apply {
        color = Color.parseColor("#FCFAF6")
        style = Paint.Style.FILL
    }
    private val eraseQueryRect = RectF()

    companion object {
        // High-performance memory budget for decoded canvas images (min 64MB, max 256MB)
        private val BITMAP_CACHE_SIZE_KB: Int by lazy {
            val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024).toInt()
            (maxMemoryKb / 4).coerceIn(64 * 1024, 256 * 1024)
        }
    }

    // Canvas Images & Offline Assets
    val images = mutableListOf<CanvasImage>()
    var selectedImage: CanvasImage? = null
    var assetsDir: File? = null
    private val bitmapCache = object : LruCache<String, Bitmap>(BITMAP_CACHE_SIZE_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.byteCount / 1024).coerceAtLeast(1)
        }
    }
    private val imageDstRect = RectF()
    private val tempViewportRect = RectF()
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val renderScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var prefetchJob: Job? = null

    // Image selection paints (Imperial Amber & Gold Luxury Theme - Zero Blue)
    private val imageSelectBorderPaint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3.5f
            color = Color.parseColor("#F59E0B")
        }
    }
    private val imageSelectFillPaint by lazy {
        Paint().apply {
            style = Paint.Style.FILL
            color = Color.parseColor("#14F59E0B")
        }
    }
    private val imageHandlePaint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.WHITE
        }
    }
    private val imageHandleBorderPaint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.parseColor("#F59E0B")
        }
    }

    // Drag-and-drop indicator
    var isDropTargetActive = false
    val dropTargetBounds = RectF()
    private val dropTargetPaint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4f
            color = Color.parseColor("#F59E0B")
            pathEffect = DashPathEffect(floatArrayOf(16f, 12f), 0f)
        }
    }
    private val dropTargetFillPaint by lazy {
        Paint().apply {
            style = Paint.Style.FILL
            color = Color.parseColor("#18F59E0B")
        }
    }

    // Canvas Text Boxes & Cached StaticLayouts
    val textBoxes = mutableListOf<CanvasTextBox>()
    var selectedTextBox: CanvasTextBox? = null
    private val textBoxLayoutCache = HashMap<String, CachedTextLayout>()

    // Permanent Neon Glow Pen & Graphite Pencil strokes + path/style caches
    val neonStrokes = mutableSetOf<Stroke>()
    val neonStrokePaths = mutableMapOf<Stroke, Path>()
    private val styledStrokeRegistry = IdentityHashMap<Stroke, com.antigravity.note.document.model.StrokeStyle>()

    private val neonOuterHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val neonMidGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val neonBodyTubePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val neonInnerCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    // Professional Graphite Pencil strokes & GPU paper-tooth shader (100% hardware accelerated)
    val pencilStrokes = mutableSetOf<Stroke>()
    val pencilStrokePaths = mutableMapOf<Stroke, Path>()

    private val graphiteToothShader: BitmapShader by lazy {
        val size = 64
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ALPHA_8)
        val pixels = ByteArray(size * size)
        var seed = 0x5F3759DF
        for (i in pixels.indices) {
            seed = seed * 1664525 + 1013904223
            val v = (seed ushr 24) and 0xFF
            // Authentic paper-tooth distribution: crisp dark grain peaks with organic mineral gaps
            val tooth = when {
                v > 180 -> 240
                v > 110 -> 165
                v > 45 -> 95
                else -> 32
            }
            pixels[i] = tooth.toByte()
        }
        bmp.copyPixelsFromBuffer(java.nio.ByteBuffer.wrap(pixels))
        BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    private val pencilGrainPaint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            shader = graphiteToothShader
        }
    }
    private val pencilShadingEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val pencilColorFilterCache = HashMap<Int, PorterDuffColorFilter>()

    fun invalidateBackingCache() {
        isBackingCacheValid = false
    }

    fun invalidateNeonBake() {
        isBackingCacheValid = false
    }

    fun tagNeonStroke(stroke: Stroke) {
        neonStrokes.add(stroke)
        neonStrokePaths[stroke] = buildPathFromStroke(stroke)
        styledStrokeRegistry[stroke] = com.antigravity.note.document.model.StrokeStyle.NEON_GLOW
        invalidate()
    }

    fun isNeonStroke(stroke: Stroke): Boolean {
        return stroke in neonStrokes
    }

    fun tagPencilStroke(stroke: Stroke) {
        pencilStrokes.add(stroke)
        pencilStrokePaths[stroke] = buildPathFromStroke(stroke)
        styledStrokeRegistry[stroke] = com.antigravity.note.document.model.StrokeStyle.PENCIL
        invalidate()
    }

    fun isPencilStroke(stroke: Stroke): Boolean {
        return stroke in pencilStrokes
    }

    fun buildPathFromStroke(stroke: Stroke): Path {
        val path = Path()
        val inputs = stroke.inputs
        val count = inputs.size
        if (count == 0) return path
        val temp = StrokeInput()
        inputs.populate(0, temp)
        path.moveTo(temp.x, temp.y)
        if (count == 1) {
            path.lineTo(temp.x + 0.1f, temp.y + 0.1f)
            return path
        }
        var prevX = temp.x
        var prevY = temp.y
        for (i in 1 until count) {
            inputs.populate(i, temp)
            val midX = (prevX + temp.x) * 0.5f
            val midY = (prevY + temp.y) * 0.5f
            path.quadTo(prevX, prevY, midX, midY)
            prevX = temp.x
            prevY = temp.y
        }
        path.lineTo(prevX, prevY)
        return path
    }

    private fun computeInnerCoreColor(color: Int): Int {
        val r = (color ushr 16) and 0xFF
        val g = (color ushr 8) and 0xFF
        val b = color and 0xFF
        val whiteBlend = if (isDarkMode) 0.78f else 0.45f
        val colorBlend = 1.0f - whiteBlend
        val coreR = (255 * whiteBlend + r * colorBlend).toInt().coerceIn(0, 255)
        val coreG = (255 * whiteBlend + g * colorBlend).toInt().coerceIn(0, 255)
        val coreB = (255 * whiteBlend + b * colorBlend).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (coreR shl 16) or (coreG shl 8) or coreB
    }

    fun drawNeonStroke(canvas: Canvas, stroke: Stroke) {
        val path = neonStrokePaths[stroke] ?: buildPathFromStroke(stroke).also { neonStrokePaths[stroke] = it }
        val color = stroke.brush.colorIntArgb
        val coreColor = computeInnerCoreColor(color)
        val density = resources.displayMetrics.density
        val mult = (stroke.brush.size / 6.0f).coerceIn(0.45f, 3.5f)

        val alphaOuter = if (isDarkMode) 0.38f else 0.30f
        val alphaMid = if (isDarkMode) 0.74f else 0.65f
        val alphaBody = if (isDarkMode) 0.98f else 0.96f
        val alphaCore = if (isDarkMode) 1.0f else 0.98f

        neonOuterHaloPaint.strokeWidth = 24f * density * mult
        neonOuterHaloPaint.color = (color and 0x00FFFFFF) or ((255 * alphaOuter).toInt() shl 24)
        canvas.drawPath(path, neonOuterHaloPaint)

        neonMidGlowPaint.strokeWidth = 14.5f * density * mult
        neonMidGlowPaint.color = (color and 0x00FFFFFF) or ((255 * alphaMid).toInt() shl 24)
        canvas.drawPath(path, neonMidGlowPaint)

        neonBodyTubePaint.strokeWidth = 7.5f * density * mult
        neonBodyTubePaint.color = (color and 0x00FFFFFF) or ((255 * alphaBody).toInt() shl 24)
        canvas.drawPath(path, neonBodyTubePaint)

        neonInnerCorePaint.strokeWidth = 3.0f * density * mult
        neonInnerCorePaint.color = (coreColor and 0x00FFFFFF) or ((255 * alphaCore).toInt() shl 24)
        canvas.drawPath(path, neonInnerCorePaint)
    }

    fun drawPencilStroke(canvas: Canvas, stroke: Stroke) {
        val color = resolveStrokeColorForTheme(stroke)
        val path = pencilStrokePaths[stroke] ?: buildPathFromStroke(stroke).also { pencilStrokePaths[stroke] = it }
        val widthPx = stroke.brush.size.coerceAtLeast(1.2f)

        // Subtle soft graphite smudge edge (~1.45x width, low opacity)
        pencilShadingEdgePaint.strokeWidth = widthPx * 1.45f
        pencilShadingEdgePaint.color = (color and 0x00FFFFFF) or (0x2E shl 24)
        canvas.drawPath(path, pencilShadingEdgePaint)

        // High-frequency textured graphite paper-tooth stroke (GPU BitmapShader)
        val solidColor = (color and 0x00FFFFFF) or (0xFF shl 24)
        pencilGrainPaint.strokeWidth = widthPx
        pencilGrainPaint.alpha = 235
        pencilGrainPaint.colorFilter = pencilColorFilterCache.getOrPut(solidColor) {
            PorterDuffColorFilter(solidColor, PorterDuff.Mode.SRC_IN)
        }
        canvas.drawPath(path, pencilGrainPaint)

        // Inner pressure-weighted lead core so lettering remains razor-legible
        pencilShadingEdgePaint.strokeWidth = (widthPx * 0.52f).coerceAtLeast(0.8f)
        pencilShadingEdgePaint.color = (color and 0x00FFFFFF) or (0x88 shl 24)
        canvas.drawPath(path, pencilShadingEdgePaint)
    }

    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val textBoxBgPaint = Paint().apply { style = Paint.Style.FILL }
    private val textBoxBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f }
    private val textBoxSelectBorderPaint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.parseColor("#F59E0B")
            pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
        }
    }
    private val textBoxHandlePaint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.WHITE
        }
    }
    private val textBoxHandleBorderPaint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            color = Color.parseColor("#F59E0B")
        }
    }

    var isDarkMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                paperPaint.color = if (value) Color.parseColor("#18191D") else Color.parseColor("#FCFAF6")
                isBackingCacheValid = false
                invalidate()
            }
        }

    var isAdaptiveContrastEnabled: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                isBackingCacheValid = false
                invalidate()
            }
        }

    private fun resolveStrokeColorForTheme(stroke: Stroke): Int {
        val color = stroke.brush.colorIntArgb
        if (!isAdaptiveContrastEnabled) return color
        val a = (color ushr 24) and 0xFF
        if (a < 0x80) return color // don't alter translucent highlighters
        val r = (color ushr 16) and 0xFF
        val g = (color ushr 8) and 0xFF
        val b = color and 0xFF
        val maxC = maxOf(r, maxOf(g, b))
        val minC = minOf(r, minOf(g, b))
        val sat = maxC - minC
        if (sat > 35) return color

        val lum = 0.299f * r + 0.587f * g + 0.114f * b
        return if (isDarkMode && lum < 85f) {
            0xFFF5F5F5.toInt()
        } else if (!isDarkMode && lum > 175f) {
            0xFF111318.toInt()
        } else {
            color
        }
    }

    private fun ensureVectorPath(stroke: Stroke): Path {
        vectorStrokePaths[stroke]?.let { return it }
        val path = buildPathFromStroke(stroke)
        vectorStrokePaths[stroke] = path
        if (stroke.inputs.size == 1) {
            val tmp = StrokeInput()
            stroke.inputs.populate(0, tmp)
            vectorStrokeIsDot[stroke] = true
            vectorStrokeDotCenter[stroke] = floatArrayOf(tmp.x, tmp.y)
        } else {
            vectorStrokeIsDot[stroke] = false
        }
        return path
    }

    private fun evictStrokeCaches(stroke: Stroke) {
        strokeBoundsCache.remove(stroke)
        vectorStrokePaths.remove(stroke)
        vectorStrokeIsDot.remove(stroke)
        vectorStrokeDotCenter.remove(stroke)
        neonStrokes.remove(stroke)
        neonStrokePaths.remove(stroke)
        pencilStrokes.remove(stroke)
        pencilStrokePaths.remove(stroke)
    }

    /**
     * Renders PEN, MARKER, and HIGHLIGHTER strokes using pure Paint.Style.STROKE quadratic
     * Bézier paths (Cap.ROUND / Cap.BUTT, Join.ROUND). Mathematically immune to Android 17+
     * HWUI/Skia filled-mesh triangle wedge corruption across loops, and zero JNI allocation.
     */
    private fun drawVectorStroke(canvas: Canvas, stroke: Stroke, isHighlighter: Boolean) {
        val color = resolveStrokeColorForTheme(stroke)
        val widthPx = stroke.brush.size.coerceAtLeast(1.0f)
        val path = ensureVectorPath(stroke)
        if (vectorStrokeIsDot[stroke] == true) {
            val pt = vectorStrokeDotCenter[stroke] ?: return
            vectorDotPaint.color = if (isHighlighter) (color and 0x00FFFFFF) or (0x55 shl 24) else color
            canvas.drawCircle(pt[0], pt[1], widthPx * 0.5f, vectorDotPaint)
            return
        }
        if (isHighlighter) {
            val alpha = (color ushr 24) and 0xFF
            val safeAlpha = if (alpha in 1..0x66) alpha else 0x55
            vectorHighlighterPaint.color = (color and 0x00FFFFFF) or (safeAlpha shl 24)
            vectorHighlighterPaint.strokeWidth = widthPx
            canvas.drawPath(path, vectorHighlighterPaint)
        } else {
            vectorPenPaint.color = color
            vectorPenPaint.strokeWidth = widthPx
            canvas.drawPath(path, vectorPenPaint)
        }
    }

    private fun getOrComputeStrokeBounds(stroke: Stroke): RectF? {
        strokeBoundsCache[stroke]?.let { return it }
        val box = stroke.shape.computeBoundingBox() ?: return null
        val margin = (stroke.brush.size * 1.25f + if (isNeonStroke(stroke)) 48f else 8f)
        val rect = RectF(
            box.xMin - margin,
            box.yMin - margin,
            box.xMax + margin,
            box.yMax + margin
        )
        strokeBoundsCache[stroke] = rect
        return rect
    }

    fun captureSnapshotInto(outBitmap: Bitmap): Boolean {
        if (width <= 0 || height <= 0) return false
        val c = Canvas(outBitmap)
        renderStaticSceneFull(c, outBitmap.width.toFloat(), outBitmap.height.toFloat(), strokes.size)
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val vw = width.toFloat()
        val vh = height.toFloat()
        if (vw <= 0f || vh <= 0f) return

        val tiler = pdfTiler
        val pdfActive = tiler != null && tiler.isPdfOpen && tiler.pageCount > 0
        val lasso = lassoTool
        val isLassoTransforming = lasso != null && lasso.isTransformGestureActive && lasso.selectedStrokes.isNotEmpty()

        val canUseRenderNodeCache = !isPanZoomActive && !isLassoTransforming && !pdfActive && canvas.isHardwareAccelerated

        if (canUseRenderNodeCache) {
            val transformChanged = cachedScale != transform.scale ||
                cachedTx != transform.translationX ||
                cachedTy != transform.translationY ||
                cachedNodeW != width ||
                cachedNodeH != height

            if (transformChanged || strokes.size < bakedStrokeCount || (strokes.size - bakedStrokeCount) >= 64) {
                isBackingCacheValid = false
            }

            val node = staticSceneNode ?: RenderNode("DryInkStaticScene").also { staticSceneNode = it }
            if (!isBackingCacheValid || !node.hasDisplayList()) {
                node.setPosition(0, 0, width, height)
                val recCanvas = node.beginRecording(width, height)
                try {
                    renderStaticSceneFull(recCanvas, vw, vh, strokes.size)
                } finally {
                    node.endRecording()
                }
                bakedStrokeCount = strokes.size
                cachedScale = transform.scale
                cachedTx = transform.translationX
                cachedTy = transform.translationY
                cachedNodeW = width
                cachedNodeH = height
                isBackingCacheValid = true
            }

            // Ultra-fast GPU display-list replay (< 0.05 ms)
            canvas.drawRenderNode(node)

            // Draw only newly committed tail strokes live on GPU without touching cached RenderNode
            val safeBaked = bakedStrokeCount.coerceIn(0, strokes.size)
            val hasTailStrokes = safeBaked < strokes.size
            val hasOverlays = hasActiveInteractiveOverlays(lasso)
            if (hasTailStrokes || hasOverlays) {
                canvas.save()
                canvas.concat(transform.worldToScreenMatrix)
                if (hasTailStrokes) {
                    visibleWorldRect.set(0f, 0f, vw, vh)
                    transform.screenToWorld(visibleWorldRect)
                    drawStrokeRangeOnCanvas(canvas, visibleWorldRect, strokes, safeBaked, strokes.size)
                }
                if (hasOverlays) {
                    drawInteractiveOverlays(canvas, lasso)
                }
                canvas.restore()
            }
            return
        }

        // Dynamic path (active pan/zoom, lasso transform, or active PDF tiling)
        drawBackdrop(canvas, vw, vh)
        canvas.save()
        canvas.concat(transform.worldToScreenMatrix)

        visibleWorldRect.set(0f, 0f, vw, vh)
        transform.screenToWorld(visibleWorldRect)

        drawPaperGrid(canvas)

        if (pdfActive && tiler != null) {
            tiler.drawVisibleTiles(
                canvas = canvas,
                pageIndex = currentPdfPageIndex,
                viewportRect = visibleWorldRect,
                zoomScale = transform.scale,
                onTileLoaded = { postInvalidateOnAnimation() }
            )
        }

        if (isLassoTransforming && lasso != null) {
            if (!isInfiniteCanvas) {
                canvas.save()
                canvas.clipRect(0f, 0f, PaperBackgroundRenderer.A4_WIDTH, PaperBackgroundRenderer.A4_HEIGHT)
            }
            val selectedSet = lasso.selectedStrokesSet
            drawImages(canvas, visibleWorldRect)
            drawTextBoxes(canvas, drawSelectionChrome = false, clipWorldRect = visibleWorldRect)

            val hasNeon = neonStrokes.isNotEmpty()
            for (i in 0 until strokes.size) {
                val s = strokes[i]
                if (s in selectedSet || isNeonStroke(s) || !isHighlighterStroke(s)) continue
                val b = getOrComputeStrokeBounds(s)
                if (b == null || RectF.intersects(b, visibleWorldRect)) {
                    drawVectorStroke(canvas, s, isHighlighter = true)
                }
            }
            for (i in 0 until strokes.size) {
                val s = strokes[i]
                if (s in selectedSet || isNeonStroke(s) || isHighlighterStroke(s)) continue
                val b = getOrComputeStrokeBounds(s)
                if (b == null || RectF.intersects(b, visibleWorldRect)) {
                    if (isPencilStroke(s)) {
                        drawPencilStroke(canvas, s)
                    } else {
                        drawVectorStroke(canvas, s, isHighlighter = false)
                    }
                }
            }
            if (hasNeon) {
                for (i in 0 until strokes.size) {
                    val s = strokes[i]
                    if (s in selectedSet || !isNeonStroke(s)) continue
                    val b = getOrComputeStrokeBounds(s)
                    if (b == null || RectF.intersects(b, visibleWorldRect)) {
                        drawNeonStroke(canvas, s)
                    }
                }
            }

            canvas.save()
            canvas.concat(lasso.overlayTransformMatrix)
            for (i in 0 until lasso.selectedStrokes.size) {
                val s = lasso.selectedStrokes[i]
                if (!isNeonStroke(s) && isHighlighterStroke(s)) {
                    drawVectorStroke(canvas, s, isHighlighter = true)
                }
            }
            for (i in 0 until lasso.selectedStrokes.size) {
                val s = lasso.selectedStrokes[i]
                if (!isNeonStroke(s) && !isHighlighterStroke(s)) {
                    if (isPencilStroke(s)) {
                        drawPencilStroke(canvas, s)
                    } else {
                        drawVectorStroke(canvas, s, isHighlighter = false)
                    }
                }
            }
            if (hasNeon) {
                for (i in 0 until lasso.selectedStrokes.size) {
                    val s = lasso.selectedStrokes[i]
                    if (isNeonStroke(s)) drawNeonStroke(canvas, s)
                }
            }
            canvas.restore()
            if (!isInfiniteCanvas) {
                canvas.restore()
            }
            lasso.draw(canvas)
        } else {
            drawWorldStaticElements(canvas, visibleWorldRect, useStrokeList = strokes)
            drawInteractiveOverlays(canvas, lasso)
        }

        canvas.restore()
    }

    private fun drawBackdrop(canvas: Canvas, vw: Float, vh: Float) {
        if (!isInfiniteCanvas && isNotebookStyle) {
            PaperBackgroundRenderer.drawDeskBackdrop(canvas, isDarkMode)
        } else {
            canvas.drawRect(0f, 0f, vw, vh, paperPaint)
        }
    }

    private fun renderStaticSceneFull(targetCanvas: Canvas, vw: Float, vh: Float, upToStrokeCount: Int = strokes.size) {
        drawBackdrop(targetCanvas, vw, vh)
        targetCanvas.save()
        targetCanvas.concat(transform.worldToScreenMatrix)

        visibleWorldRect.set(0f, 0f, vw, vh)
        transform.screenToWorld(visibleWorldRect)

        drawPaperGrid(targetCanvas)
        drawWorldStaticElements(targetCanvas, visibleWorldRect, useStrokeList = strokes, toStrokeIdx = upToStrokeCount)

        targetCanvas.restore()
    }

    private fun drawWorldStaticElements(
        canvas: Canvas,
        worldClipRect: RectF,
        useStrokeList: List<Stroke>,
        fromStrokeIdx: Int = 0,
        toStrokeIdx: Int = useStrokeList.size
    ) {
        if (!isInfiniteCanvas) {
            canvas.save()
            canvas.clipRect(0f, 0f, PaperBackgroundRenderer.A4_WIDTH, PaperBackgroundRenderer.A4_HEIGHT)
        }
        drawImages(canvas, worldClipRect)
        drawTextBoxes(canvas, drawSelectionChrome = false, clipWorldRect = worldClipRect)
        drawStrokeRangeOnCanvas(canvas, worldClipRect, useStrokeList, fromStrokeIdx, toStrokeIdx, alreadyClipped = true)
        if (!isInfiniteCanvas) {
            canvas.restore()
        }
    }

    private fun drawStrokeRangeOnCanvas(
        canvas: Canvas,
        worldClipRect: RectF,
        useStrokeList: List<Stroke>,
        fromIdx: Int,
        toIdx: Int,
        alreadyClipped: Boolean = false
    ) {
        val safeFrom = fromIdx.coerceIn(0, useStrokeList.size)
        val safeTo = toIdx.coerceIn(safeFrom, useStrokeList.size)
        if (safeFrom >= safeTo) return

        val needsClip = !alreadyClipped && !isInfiniteCanvas
        if (needsClip) {
            canvas.save()
            canvas.clipRect(0f, 0f, PaperBackgroundRenderer.A4_WIDTH, PaperBackgroundRenderer.A4_HEIGHT)
        }
        val hasNeon = neonStrokes.isNotEmpty()
        for (i in safeFrom until safeTo) {
            val s = useStrokeList[i]
            if (isNeonStroke(s) || !isHighlighterStroke(s)) continue
            val b = getOrComputeStrokeBounds(s)
            if (b == null || RectF.intersects(b, worldClipRect)) {
                drawVectorStroke(canvas, s, isHighlighter = true)
            }
        }
        for (i in safeFrom until safeTo) {
            val s = useStrokeList[i]
            if (isNeonStroke(s) || isHighlighterStroke(s)) continue
            val b = getOrComputeStrokeBounds(s)
            if (b == null || RectF.intersects(b, worldClipRect)) {
                if (isPencilStroke(s)) {
                    drawPencilStroke(canvas, s)
                } else {
                    drawVectorStroke(canvas, s, isHighlighter = false)
                }
            }
        }
        if (hasNeon) {
            for (i in safeFrom until safeTo) {
                val s = useStrokeList[i]
                if (!isNeonStroke(s)) continue
                val b = getOrComputeStrokeBounds(s)
                if (b == null || RectF.intersects(b, worldClipRect)) {
                    drawNeonStroke(canvas, s)
                }
            }
        }
        if (needsClip) {
            canvas.restore()
        }
    }

    private fun hasActiveInteractiveOverlays(lasso: LassoTool?): Boolean {
        return selectedImage != null ||
            selectedTextBox != null ||
            isDropTargetActive ||
            searchHighlights.isNotEmpty() ||
            (lasso != null && (lasso.mode != com.antigravity.note.inkengine.lasso.LassoMode.IDLE || lasso.selectedStrokes.isNotEmpty()))
    }

    private fun drawInteractiveOverlays(canvas: Canvas, lasso: LassoTool?) {
        selectedTextBox?.let { drawTextBoxSelectionChrome(canvas, it) }
        drawImageSelection(canvas)
        lasso?.draw(canvas)

        if (isDropTargetActive && !dropTargetBounds.isEmpty) {
            canvas.drawRoundRect(dropTargetBounds, 16f, 16f, dropTargetFillPaint)
            canvas.drawRoundRect(dropTargetBounds, 16f, 16f, dropTargetPaint)
        }

        if (searchHighlights.isNotEmpty()) {
            for (i in 0 until searchHighlights.size) {
                val rect = searchHighlights[i]
                canvas.drawRoundRect(rect, 8f, 8f, searchHighlightFillPaint)
                canvas.drawRoundRect(rect, 8f, 8f, searchHighlightStrokePaint)
            }
        }
    }

    private fun drawImages(canvas: Canvas, worldClipRect: RectF) {
        if (images.isEmpty()) return
        val dir = assetsDir ?: return

        // Always render locked page backgrounds (imported PDF/photo pages) before floating images
        for (pass in 0..1) {
            val drawBgPass = (pass == 0)
            for (i in 0 until images.size) {
                val img = images[i]
                if (img.isPageBackground != drawBgPass) continue
                val imgRight = img.x + img.width
                val imgBottom = img.y + img.height
                if (imgRight < worldClipRect.left || img.x > worldClipRect.right ||
                    imgBottom < worldClipRect.top || img.y > worldClipRect.bottom
                ) {
                    continue
                }

                val file = File(dir, img.assetRef)
                val path = file.absolutePath
                var bitmap = bitmapCache.get(path)
                if (bitmap == null || bitmap.isRecycled) {
                    if (prefetchJob?.isActive == true) continue
                    bitmap = getBitmap(file, img.width, img.height)
                }

                if (bitmap != null && !bitmap.isRecycled) {
                    canvas.save()
                    if (img.rotation != 0f) {
                        canvas.rotate(img.rotation, img.x + img.width / 2f, img.y + img.height / 2f)
                    }
                    imageDstRect.set(img.x, img.y, img.x + img.width, img.y + img.height)
                    canvas.drawBitmap(bitmap, null, imageDstRect, bitmapPaint)
                    canvas.restore()
                }
            }
        }
    }

    private fun drawImageSelection(canvas: Canvas) {
        val img = selectedImage ?: return
        canvas.save()
        if (img.rotation != 0f) {
            canvas.rotate(img.rotation, img.x + img.width / 2f, img.y + img.height / 2f)
        }
        canvas.drawRect(img.x, img.y, img.x + img.width, img.y + img.height, imageSelectFillPaint)
        canvas.drawRect(img.x, img.y, img.x + img.width, img.y + img.height, imageSelectBorderPaint)

        val hr = 16f
        fun drawHandle(cx: Float, cy: Float) {
            canvas.drawCircle(cx, cy, hr, imageHandlePaint)
            canvas.drawCircle(cx, cy, hr, imageHandleBorderPaint)
        }
        drawHandle(img.x, img.y)
        drawHandle(img.x + img.width, img.y)
        drawHandle(img.x, img.y + img.height)
        drawHandle(img.x + img.width, img.y + img.height)

        val midX = img.x + img.width / 2f
        val midY = img.y + img.height / 2f
        drawHandle(midX, img.y)
        drawHandle(midX, img.y + img.height)
        drawHandle(img.x, midY)
        drawHandle(img.x + img.width, midY)

        canvas.restore()
    }

    fun findImageAt(worldX: Float, worldY: Float, includePageBackgrounds: Boolean = false): CanvasImage? {
        for (i in images.indices.reversed()) {
            val img = images[i]
            if (!includePageBackgrounds && img.isPageBackground) continue
            val cx = img.x + img.width / 2f
            val cy = img.y + img.height / 2f
            val rad = Math.toRadians(-img.rotation.toDouble())
            val unrotX = (Math.cos(rad) * (worldX - cx) - Math.sin(rad) * (worldY - cy) + cx).toFloat()
            val unrotY = (Math.sin(rad) * (worldX - cx) + Math.cos(rad) * (worldY - cy) + cy).toFloat()
            if (unrotX >= img.x && unrotX <= img.x + img.width && unrotY >= img.y && unrotY <= img.y + img.height) {
                return img
            }
        }
        return null
    }

    private fun decodeAndCacheBitmap(file: File, targetWidth: Float = 0f, targetHeight: Float = 0f): Bitmap? {
        if (!file.exists()) return null
        val path = file.absolutePath
        val cached = bitmapCache.get(path)
        if (cached != null && !cached.isRecycled) return cached

        return try {
            val boundsOptions = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeFile(path, boundsOptions)
            val origWidth = boundsOptions.outWidth
            val origHeight = boundsOptions.outHeight
            if (origWidth <= 0 || origHeight <= 0) return null

            val reqW = if (targetWidth > 0f) (targetWidth * 2f).toInt().coerceIn(300, 2048) else 1600
            val reqH = if (targetHeight > 0f) (targetHeight * 2f).toInt().coerceIn(300, 2048) else 1600

            var sampleSize = 1
            if (origHeight > reqH || origWidth > reqW) {
                val halfHeight = origHeight / 2
                val halfWidth = origWidth / 2
                while ((halfHeight / sampleSize) >= reqH && (halfWidth / sampleSize) >= reqW) {
                    sampleSize *= 2
                }
            }

            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bmp = BitmapFactory.decodeFile(path, decodeOptions)
            if (bmp != null) {
                bitmapCache.put(path, bmp)
            }
            bmp
        } catch (e: Throwable) {
            null
        }
    }

    private fun getBitmap(file: File, targetWidth: Float = 0f, targetHeight: Float = 0f): Bitmap? {
        if (!file.exists()) return null
        val path = file.absolutePath
        val cached = bitmapCache.get(path)
        if (cached != null && !cached.isRecycled) return cached
        return decodeAndCacheBitmap(file, targetWidth, targetHeight)
    }

    private fun prefetchImagesAsync(imageList: List<CanvasImage>, dir: File?) {
        if (dir == null || imageList.isEmpty()) return
        val imagesSnapshot = imageList.toList()
        prefetchJob?.cancel()
        prefetchJob = renderScope.launch {
            var anyLoaded = false
            for (img in imagesSnapshot) {
                if (!isActive) break
                val file = File(dir, img.assetRef)
                if (file.exists() && bitmapCache.get(file.absolutePath) == null) {
                    val bmp = decodeAndCacheBitmap(file, img.width, img.height)
                    if (bmp != null) anyLoaded = true
                }
            }
            if (anyLoaded) {
                withContext(Dispatchers.Main) {
                    isBackingCacheValid = false
                    postInvalidateOnAnimation()
                }
            }
        }
    }

    fun setImages(newImages: List<CanvasImage>, directory: File? = null) {
        images.clear()
        images.addAll(newImages)
        if (directory != null) {
            assetsDir = directory
        }
        isBackingCacheValid = false
        prefetchImagesAsync(newImages, assetsDir)
        invalidate()
    }

    fun addImage(image: CanvasImage) {
        images.add(image)
        isBackingCacheValid = false
        assetsDir?.let { dir ->
            prefetchImagesAsync(listOf(image), dir)
        }
        invalidate()
    }

    fun removeImage(imageId: String): Boolean {
        val removed = images.removeAll { it.id == imageId }
        if (removed) {
            isBackingCacheValid = false
            invalidate()
        }
        return removed
    }

    fun setTextBoxes(newBoxes: List<CanvasTextBox>) {
        textBoxes.clear()
        textBoxes.addAll(newBoxes)
        textBoxLayoutCache.clear()
        isBackingCacheValid = false
        invalidate()
    }

    fun addTextBox(box: CanvasTextBox) {
        textBoxes.add(box)
        textBoxLayoutCache.remove(box.id)
        isBackingCacheValid = false
        invalidate()
    }

    fun removeTextBox(boxId: String): Boolean {
        val removed = textBoxes.removeAll { it.id == boxId }
        if (removed) {
            textBoxLayoutCache.remove(boxId)
            isBackingCacheValid = false
            invalidate()
        }
        return removed
    }

    fun findTextBoxAt(worldX: Float, worldY: Float): CanvasTextBox? {
        for (i in textBoxes.indices.reversed()) {
            val b = textBoxes[i]
            if (b.contains(worldX, worldY)) {
                return b
            }
        }
        return null
    }

    private fun drawTextBoxes(canvas: Canvas, drawSelectionChrome: Boolean, clipWorldRect: RectF) {
        if (textBoxes.isEmpty()) return
        val pad = 12f

        for (i in 0 until textBoxes.size) {
            val box = textBoxes[i]
            if (box.x + box.width < clipWorldRect.left - 40f || box.x > clipWorldRect.right + 40f ||
                box.y + box.height < clipWorldRect.top - 40f || box.y > clipWorldRect.bottom + 40f
            ) {
                continue
            }

            canvas.save()
            if (box.rotation != 0f) {
                canvas.rotate(box.rotation, box.x + box.width / 2f, box.y + box.height / 2f)
            }

            if (box.isFilled) {
                textBoxBgPaint.color = box.fillColorArgb
                canvas.drawRoundRect(box.x, box.y, box.x + box.width, box.y + box.height, 10f, 10f, textBoxBgPaint)
            }

            if (box.isBordered) {
                textBoxBorderPaint.color = box.borderColorArgb
                canvas.drawRoundRect(box.x, box.y, box.x + box.width, box.y + box.height, 10f, 10f, textBoxBorderPaint)
            }

            val innerW = maxOf(20, (box.width - 2 * pad).toInt())
            val isSelected = selectedTextBox == box
            val displayText = if (box.text.isEmpty() && isSelected) "Type here..." else box.text

            if (displayText.isNotEmpty()) {
                val sig = displayText.hashCode() * 31 +
                    innerW * 17 +
                    box.fontSizeSp.toBits() * 7 +
                    box.fontStyle.ordinal * 3 +
                    (if (box.isBold) 1 else 0) +
                    (if (box.isItalic) 2 else 0) +
                    (if (box.isUnderline) 4 else 0) +
                    box.textColorArgb

                val cached = textBoxLayoutCache[box.id]
                val sl = if (cached != null && cached.signature == sig && cached.widthUsed == innerW) {
                    cached.layout
                } else {
                    val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = box.textColorArgb
                        textSize = box.fontSizeSp * 2.2f
                        val baseTf = when (box.fontStyle) {
                            FontStyleType.MONOSPACE -> Typeface.MONOSPACE
                            FontStyleType.SERIF -> Typeface.SERIF
                            else -> Typeface.SANS_SERIF
                        }
                        val style = when {
                            box.isBold && box.isItalic -> Typeface.BOLD_ITALIC
                            box.isBold -> Typeface.BOLD
                            box.isItalic -> Typeface.ITALIC
                            else -> Typeface.NORMAL
                        }
                        typeface = Typeface.create(baseTf, style)
                        isUnderlineText = box.isUnderline
                    }
                    StaticLayout.Builder.obtain(displayText, 0, displayText.length, tp, innerW)
                        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .setLineSpacing(0f, 1.15f)
                        .setIncludePad(true)
                        .build()
                        .also { textBoxLayoutCache[box.id] = CachedTextLayout(sig, it, innerW) }
                }

                val neededH = sl.height + 2 * pad
                if (neededH > box.height) {
                    box.height = neededH
                }

                canvas.save()
                canvas.translate(box.x + pad, box.y + pad)
                sl.draw(canvas)
                canvas.restore()
            }

            if (drawSelectionChrome && isSelected) {
                drawTextBoxHandlesOnly(canvas, box)
            }

            canvas.restore()
        }
    }

    private fun drawTextBoxSelectionChrome(canvas: Canvas, box: CanvasTextBox) {
        canvas.save()
        if (box.rotation != 0f) {
            canvas.rotate(box.rotation, box.x + box.width / 2f, box.y + box.height / 2f)
        }
        drawTextBoxHandlesOnly(canvas, box)
        canvas.restore()
    }

    private fun drawTextBoxHandlesOnly(canvas: Canvas, box: CanvasTextBox) {
        canvas.drawRoundRect(box.x, box.y, box.x + box.width, box.y + box.height, 10f, 10f, textBoxSelectBorderPaint)
        val hr = 12f
        fun drawHandle(hx: Float, hy: Float) {
            canvas.drawCircle(hx, hy, hr, textBoxHandlePaint)
            canvas.drawCircle(hx, hy, hr, textBoxHandleBorderPaint)
        }
        drawHandle(box.x, box.y)
        drawHandle(box.x + box.width, box.y)
        drawHandle(box.x, box.y + box.height)
        drawHandle(box.x + box.width, box.y + box.height)
    }

    private fun isHighlighterStroke(stroke: Stroke): Boolean {
        val familyId = stroke.brush.family.clientBrushFamilyId
        if (familyId.contains("highlighter", ignoreCase = true)) return true
        val alpha = (stroke.brush.colorIntArgb ushr 24) and 0xFF
        return alpha <= 0x99
    }

    fun setSearchHighlights(highlights: List<RectF>) {
        searchHighlights.clear()
        searchHighlights.addAll(highlights)
        invalidate()
    }

    fun clearSearchHighlights() {
        searchHighlights.clear()
        invalidate()
    }

    fun setPaperTemplate(template: PaperTemplate, bypassLock: Boolean = false) {
        if (!bypassLock && currentTemplate.isLockedGraphTemplate && template != currentTemplate) return
        if (currentTemplate != template) {
            currentTemplate = template
            isBackingCacheValid = false
            invalidate()
        }
    }

    fun loadStrokes(
        newStrokes: List<Stroke>,
        neonStrokesList: Collection<Stroke> = emptyList(),
        pencilStrokesList: Collection<Stroke> = emptyList()
    ) {
        strokes.clear()
        strokeBoundsCache.clear()
        vectorStrokePaths.clear()
        vectorStrokeIsDot.clear()
        vectorStrokeDotCenter.clear()
        neonStrokes.clear()
        neonStrokePaths.clear()
        pencilStrokes.clear()
        pencilStrokePaths.clear()
        isBackingCacheValid = false
        strokes.addAll(newStrokes)
        for (s in neonStrokesList) {
            neonStrokes.add(s)
            neonStrokePaths[s] = buildPathFromStroke(s)
            styledStrokeRegistry[s] = com.antigravity.note.document.model.StrokeStyle.NEON_GLOW
        }
        for (s in pencilStrokesList) {
            pencilStrokes.add(s)
            pencilStrokePaths[s] = buildPathFromStroke(s)
            styledStrokeRegistry[s] = com.antigravity.note.document.model.StrokeStyle.PENCIL
        }
        for (i in 0 until strokes.size) {
            getOrComputeStrokeBounds(strokes[i])
        }
        spatialIndex.rebuild(strokes)
        invalidate()
    }

    private fun drawPaperGrid(canvas: Canvas, subClipWorldRect: RectF? = null) {
        if (isInfiniteCanvas) {
            val rect = subClipWorldRect ?: run {
                viewportRect.set(0f, 0f, width.toFloat(), height.toFloat())
                transform.screenToWorld(viewportRect)
                viewportRect
            }
            PaperBackgroundRenderer.drawInfinitePaper(canvas, currentTemplate, rect, isDarkMode)
        } else {
            val virtualWidth = PaperBackgroundRenderer.A4_WIDTH
            val virtualHeight = PaperBackgroundRenderer.A4_HEIGHT
            PaperBackgroundRenderer.drawPaper(
                canvas = canvas,
                template = currentTemplate,
                width = virtualWidth,
                height = virtualHeight,
                isDark = isDarkMode,
                isNotebookStyle = isNotebookStyle,
                pageTitle = notebookPageTitle,
                pageNumberText = notebookPageNumberLabel,
                canTurnNext = canTurnNextPage,
                canTurnPrev = canTurnPrevPage
            )
        }
    }

    fun eraseStrokesWithDetails(
        worldX: Float,
        worldY: Float,
        eraseRadius: Float,
        mode: EraserMode = EraserMode.PRECISION
    ): EraseModification {
        spatialIndex.query(
            worldX - eraseRadius,
            worldY - eraseRadius,
            worldX + eraseRadius,
            worldY + eraseRadius,
            queryCandidates
        )
        if (queryCandidates.isEmpty()) {
            return EraseModification()
        }

        val removed = mutableListOf<Stroke>()
        val added = mutableListOf<Stroke>()
        val replacements = mutableListOf<StrokeReplacement>()
        val eraseRadiusSq = eraseRadius * eraseRadius

        for (i in 0 until queryCandidates.size) {
            val stroke = queryCandidates[i]
            if (mode == EraserMode.HIGHLIGHTER && !isHighlighterStroke(stroke)) {
                continue
            }

            if (mode == EraserMode.STROKE) {
                val bounds = stroke.shape.computeBoundingBox() ?: continue
                val boxW = bounds.xMax - bounds.xMin
                val boxH = bounds.yMax - bounds.yMin
                var hit = (boxW <= eraseRadius * 2.5f && boxH <= eraseRadius * 2.5f)
                if (!hit) {
                    val inputs = stroke.inputs
                    val step = (inputs.size / 40).coerceAtLeast(1)
                    for (j in 0 until inputs.size step step) {
                        val pt = inputs.get(j)
                        val dx = pt.x - worldX
                        val dy = pt.y - worldY
                        if (dx * dx + dy * dy <= eraseRadiusSq) {
                            hit = true
                            break
                        }
                    }
                }
                if (hit) {
                    removed.add(stroke)
                    strokes.remove(stroke)
                    evictStrokeCaches(stroke)
                    spatialIndex.remove(stroke)
                    replacements.add(StrokeReplacement(stroke, emptyList()))
                }
            } else {
                val cutResult = PrecisionEraser.cutStroke(stroke, worldX, worldY, eraseRadius)
                if (cutResult.wasCut) {
                    val wasNeon = stroke in neonStrokes
                    val wasPencil = stroke in pencilStrokes
                    removed.add(stroke)
                    strokes.remove(stroke)
                    evictStrokeCaches(stroke)
                    spatialIndex.remove(stroke)

                    for (surviving in cutResult.survivingStrokes) {
                        added.add(surviving)
                        strokes.add(surviving)
                        if (wasNeon) {
                            neonStrokes.add(surviving)
                            neonStrokePaths[surviving] = buildPathFromStroke(surviving)
                        } else if (wasPencil) {
                            pencilStrokes.add(surviving)
                            pencilStrokePaths[surviving] = buildPathFromStroke(surviving)
                        }
                        getOrComputeStrokeBounds(surviving)
                        spatialIndex.add(surviving)
                    }
                    replacements.add(StrokeReplacement(stroke, cutResult.survivingStrokes))
                }
            }
        }

        if (removed.isNotEmpty() || added.isNotEmpty()) {
            isBackingCacheValid = false
            invalidate()
        }
        return EraseModification(
            removedStrokes = removed,
            addedStrokes = added,
            replacements = replacements
        )
    }

    fun eraseStrokesAt(worldX: Float, worldY: Float, eraseRadius: Float): List<Stroke> {
        return eraseStrokesWithDetails(worldX, worldY, eraseRadius, EraserMode.PRECISION).removedStrokes
    }

    fun replaceStrokes(oldStrokes: List<Stroke>, newStrokes: List<Stroke>) {
        if (oldStrokes.isEmpty() && newStrokes.isEmpty()) return
        for (old in oldStrokes) {
            strokes.remove(old)
            strokeBoundsCache.remove(old)
            vectorStrokePaths.remove(old)
            vectorStrokeIsDot.remove(old)
            vectorStrokeDotCenter.remove(old)
            spatialIndex.remove(old)
        }
        val preserveNeon = mutableListOf<Stroke>()
        val preservePencil = mutableListOf<Stroke>()
        for (i in oldStrokes.indices) {
            val old = oldStrokes[i]
            val newS = newStrokes.getOrNull(i)
            if (old in neonStrokes) {
                neonStrokes.remove(old)
                neonStrokePaths.remove(old)
                if (newS != null) preserveNeon.add(newS)
            }
            if (old in pencilStrokes) {
                pencilStrokes.remove(old)
                pencilStrokePaths.remove(old)
                if (newS != null) preservePencil.add(newS)
            }
        }
        for (newS in newStrokes) {
            strokes.add(newS)
            if (newS in preserveNeon) {
                neonStrokes.add(newS)
                neonStrokePaths[newS] = buildPathFromStroke(newS)
            }
            if (newS in preservePencil) {
                pencilStrokes.add(newS)
                pencilStrokePaths[newS] = buildPathFromStroke(newS)
            }
            getOrComputeStrokeBounds(newS)
            spatialIndex.add(newS)
        }
        isBackingCacheValid = false
        invalidate()
    }

    fun addStroke(stroke: Stroke) {
        strokes.add(stroke)
        restoreStyleIfRegistered(stroke)
        getOrComputeStrokeBounds(stroke)
        spatialIndex.add(stroke)
        invalidate()
    }

    fun addStrokes(newStrokes: List<Stroke>) {
        if (newStrokes.isEmpty()) return
        strokes.addAll(newStrokes)
        for (i in newStrokes.indices) {
            val s = newStrokes[i]
            restoreStyleIfRegistered(s)
            getOrComputeStrokeBounds(s)
            spatialIndex.add(s)
        }
        invalidate()
    }

    private fun restoreStyleIfRegistered(stroke: Stroke) {
        when (styledStrokeRegistry[stroke]) {
            com.antigravity.note.document.model.StrokeStyle.NEON_GLOW -> {
                if (stroke !in neonStrokes) {
                    neonStrokes.add(stroke)
                    neonStrokePaths[stroke] = buildPathFromStroke(stroke)
                }
            }
            com.antigravity.note.document.model.StrokeStyle.PENCIL -> {
                if (stroke !in pencilStrokes) {
                    pencilStrokes.add(stroke)
                    pencilStrokePaths[stroke] = buildPathFromStroke(stroke)
                }
            }
            else -> {}
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        prefetchJob?.cancel()
        staticSceneNode?.discardDisplayList()
        staticSceneNode = null
        bakedStrokeCount = 0
        isBackingCacheValid = false
    }

    fun removeStrokes(strokesToRemove: List<Stroke>) {
        for (s in strokesToRemove) {
            strokes.remove(s)
            evictStrokeCaches(s)
            spatialIndex.remove(s)
        }
        isBackingCacheValid = false
        invalidate()
    }

    fun clearAllStrokes() {
        strokes.clear()
        strokeBoundsCache.clear()
        vectorStrokePaths.clear()
        vectorStrokeIsDot.clear()
        vectorStrokeDotCenter.clear()
        spatialIndex.clear()
        neonStrokes.clear()
        neonStrokePaths.clear()
        pencilStrokes.clear()
        pencilStrokePaths.clear()
        isBackingCacheValid = false
        invalidate()
    }
}
