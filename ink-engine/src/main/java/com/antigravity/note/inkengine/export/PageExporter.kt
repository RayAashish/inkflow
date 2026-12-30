package com.antigravity.note.inkengine.export

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.ink.brush.Brush
import androidx.ink.strokes.Stroke
import androidx.ink.strokes.StrokeInput
import com.antigravity.note.document.model.CanvasTextBox
import com.antigravity.note.document.model.DocumentPage
import com.antigravity.note.document.model.FontStyleType
import com.antigravity.note.document.storage.PageSerializer
import com.antigravity.note.inkengine.canvas.PaperBackgroundRenderer
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * High-performance exporter for vector notebooks and pages.
 * Supports:
 * 1. Lossless .inkflow ZIP bundles (manifest, binary stroke pages, audio/media).
 * 2. Multi-page vector PDF documents.
 * 3. High-resolution flattened PNG images.
 */
object PageExporter {

    private val penPaint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    }
    private val hlPaint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.BUTT
            strokeJoin = Paint.Join.ROUND
        }
    }
    private val dotPaint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
    }

    private fun drawVectorStrokeForPrint(canvas: Canvas, stroke: Stroke, colorArgb: Int, isHighlighter: Boolean) {
        val widthPx = stroke.brush.size.coerceAtLeast(1.0f)
        if (stroke.inputs.size == 1) {
            val tmp = StrokeInput()
            stroke.inputs.populate(0, tmp)
            dotPaint.color = if (isHighlighter) (colorArgb and 0x00FFFFFF) or (0x55 shl 24) else colorArgb
            canvas.drawCircle(tmp.x, tmp.y, widthPx * 0.5f, dotPaint)
            return
        }
        val path = buildPathFromStrokeForPrint(stroke)
        if (isHighlighter) {
            val a = (colorArgb ushr 24) and 0xFF
            val safeA = if (a in 1..0x66) a else 0x55
            hlPaint.color = (colorArgb and 0x00FFFFFF) or (safeA shl 24)
            hlPaint.strokeWidth = widthPx
            canvas.drawPath(path, hlPaint)
        } else {
            penPaint.color = colorArgb
            penPaint.strokeWidth = widthPx
            canvas.drawPath(path, penPaint)
        }
    }

    /**
     * Export a single page to a flattened vector PDF document.
     */
    fun exportToPdf(
        page: DocumentPage,
        outputStream: OutputStream,
        width: Int = 2190,
        height: Int = 3504
    ) {
        exportMultiplePagesToPdf(listOf(page), outputStream, width, height)
    }

    /**
     * Export multiple pages to a single multi-page vector PDF document.
     */
    fun exportMultiplePagesToPdf(
        pages: List<DocumentPage>,
        outputStream: OutputStream,
        width: Int = 2190,
        height: Int = 3504
    ) {
        val pdfDocument = PdfDocument()

        try {
            for ((index, page) in pages.withIndex()) {
                val pageInfo = PdfDocument.PageInfo.Builder(width, height, index + 1).create()
                val pdfPage = pdfDocument.startPage(pageInfo)
                val canvas = pdfPage.canvas

                // Draw paper template
                PaperBackgroundRenderer.drawPaper(
                    canvas = canvas,
                    template = page.metadata.template,
                    width = width.toFloat(),
                    height = height.toFloat()
                )

                // Render vector ink strokes (pure Paint.Style.STROKE — immune to Android 17+ mesh artifacts)
                for (stroke in page.strokes) {
                    drawVectorStrokeForPrint(canvas, stroke, stroke.brush.colorIntArgb, isHighlighterForPrint(stroke))
                }

                pdfDocument.finishPage(pdfPage)
            }

            pdfDocument.writeTo(outputStream)
        } finally {
            pdfDocument.close()
        }
    }

    /**
     * Export a single page to a high-resolution PNG image.
     */
    fun exportToPng(
        page: DocumentPage,
        outputStream: OutputStream,
        width: Int = 2190,
        height: Int = 3504
    ) {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        try {
            // Draw paper template
            PaperBackgroundRenderer.drawPaper(
                canvas = canvas,
                template = page.metadata.template,
                width = width.toFloat(),
                height = height.toFloat()
            )

            // Render vector ink strokes (pure Paint.Style.STROKE — immune to Android 17+ mesh artifacts)
            for (stroke in page.strokes) {
                drawVectorStrokeForPrint(canvas, stroke, stroke.brush.colorIntArgb, isHighlighterForPrint(stroke))
            }

            bitmap.compress(Bitmap.CompressFormat.PNG, 100, outputStream)
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * Export a single page to a lightweight WebP raster preview.
     * Capped at maxDimension (default 1920px) on its longest side, preserving aspect ratio.
     * Produces high visual fidelity at 50-150 KB for instant loading on GitHub.
     */
    fun exportToWebp(
        page: DocumentPage,
        outputStream: OutputStream,
        maxDimension: Int = 1920,
        quality: Int = 85,
        baseWidth: Int = 2190,
        baseHeight: Int = 3504
    ) {
        val aspect = baseWidth.toFloat() / baseHeight.toFloat()
        val targetWidth: Int
        val targetHeight: Int
        if (baseWidth >= baseHeight) {
            targetWidth = maxDimension
            targetHeight = (maxDimension / aspect).toInt().coerceAtLeast(1)
        } else {
            targetHeight = maxDimension
            targetWidth = (maxDimension * aspect).toInt().coerceAtLeast(1)
        }

        val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        try {
            val scaleX = targetWidth.toFloat() / baseWidth.toFloat()
            val scaleY = targetHeight.toFloat() / baseHeight.toFloat()
            canvas.scale(scaleX, scaleY)

            // Draw paper template
            PaperBackgroundRenderer.drawPaper(
                canvas = canvas,
                template = page.metadata.template,
                width = baseWidth.toFloat(),
                height = baseHeight.toFloat()
            )

            // Render vector ink strokes (pure Paint.Style.STROKE — immune to Android 17+ mesh artifacts)
            for (stroke in page.strokes) {
                drawVectorStrokeForPrint(canvas, stroke, stroke.brush.colorIntArgb, isHighlighterForPrint(stroke))
            }

            @Suppress("DEPRECATION")
            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                Bitmap.CompressFormat.WEBP
            }
            bitmap.compress(format, quality, outputStream)
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * Export notes to a self-contained interactive offline HTML file.
     * Can be opened in any web browser on desktop, mobile, tablet with zero apps installed.
     */
    fun exportToInteractiveHtml(
        notebookTitle: String,
        pages: List<DocumentPage>,
        outputStream: OutputStream,
        initialDarkMode: Boolean = false
    ) {
        HtmlNoteExporter.exportToHtml(notebookTitle, pages, outputStream, initialDarkMode)
    }

    /**
     * Export an entire notebook as a lossless .inkflow ZIP bundle.
     * Embeds:
     * 1. manifest.json (metadata)
     * 2. pages directory containing page-id.inkpage (lossless raw vector binary)
     * 3. index.html (self-contained offline web viewer for instant viewing on PC/Mac)
     * 4. media directory containing audio recordings
     */
    fun exportToInkflow(
        manifest: InkflowManifest,
        pages: List<DocumentPage>,
        mediaFiles: Map<String, File> = emptyMap(),
        outputStream: OutputStream
    ) {
        val zipOut = ZipOutputStream(outputStream.buffered())

        try {
            // 1. Write manifest.json
            val manifestEntry = ZipEntry("manifest.json")
            zipOut.putNextEntry(manifestEntry)
            val manifestBytes = manifest.toJsonString().toByteArray(Charsets.UTF_8)
            zipOut.write(manifestBytes)
            zipOut.closeEntry()

            // 2. Write self-contained index.html web viewer into the bundle
            try {
                val htmlEntry = ZipEntry("index.html")
                zipOut.putNextEntry(htmlEntry)
                HtmlNoteExporter.exportToHtml(manifest.notebookTitle, pages, zipOut)
                zipOut.closeEntry()
            } catch (e: Exception) {
                android.util.Log.w("PageExporter", "Failed to embed index.html in .inkflow", e)
            }

            // 3. Write each page binary file
            for (page in pages) {
                val pageEntry = ZipEntry("pages/${page.metadata.pageId}.inkpage")
                zipOut.putNextEntry(pageEntry)
                // Write page directly into zip stream
                PageSerializer.serialize(page, zipOut)
                zipOut.closeEntry()
            }

            // 4. Write media files (audio recordings, etc.)
            for ((fileName, file) in mediaFiles) {
                if (file.exists() && file.isFile) {
                    val mediaEntry = ZipEntry("media/$fileName")
                    zipOut.putNextEntry(mediaEntry)
                    file.inputStream().buffered().use { fileIn ->
                        fileIn.copyTo(zipOut)
                    }
                    zipOut.closeEntry()
                }
            }

            zipOut.flush()
        } finally {
            zipOut.close()
        }
    }

    /**
     * Import and deserialize a lossless .inkflow ZIP bundle.
     */
    fun importFromInkflow(
        inputStream: InputStream
    ): Pair<InkflowManifest, List<DocumentPage>> {
        val zipIn = ZipInputStream(inputStream.buffered())
        var manifest: InkflowManifest? = null
        val pages = mutableListOf<DocumentPage>()
        val pageByteMap = mutableMapOf<String, ByteArray>()

        try {
            var entry: ZipEntry? = zipIn.nextEntry
            while (entry != null) {
                val name = entry.name
                if (name.endsWith("manifest.json")) {
                    val baos = ByteArrayOutputStream()
                    zipIn.copyTo(baos)
                    try {
                        manifest = InkflowManifest.fromJsonString(baos.toString("UTF-8"))
                    } catch (e: Exception) {
                        android.util.Log.w("PageExporter", "Failed to parse manifest.json", e)
                    }
                } else if (name.endsWith(".inkpage")) {
                    val baos = ByteArrayOutputStream()
                    zipIn.copyTo(baos)
                    pageByteMap[name] = baos.toByteArray()
                }
                zipIn.closeEntry()
                entry = zipIn.nextEntry
            }

            if (manifest != null && manifest.pages.isNotEmpty()) {
                // Deserialize pages in the manifest order
                for (pageEntry in manifest.pages) {
                    val bytes = pageByteMap["pages/${pageEntry.pageId}.inkpage"]
                        ?: pageByteMap.entries.firstOrNull { it.key.endsWith("${pageEntry.pageId}.inkpage") }?.value
                    if (bytes != null) {
                        try {
                            val page = PageSerializer.deserialize(ByteArrayInputStream(bytes))
                            pages.add(page)
                        } catch (e: Exception) {
                            android.util.Log.e("PageExporter", "Failed to deserialize page ${pageEntry.pageId}", e)
                        }
                    }
                }
            }

            // Fallback: If no pages loaded or manifest was missing, deserialize all .inkpage entries found!
            if (pages.isEmpty() && pageByteMap.isNotEmpty()) {
                for ((_, bytes) in pageByteMap) {
                    try {
                        val page = PageSerializer.deserialize(ByteArrayInputStream(bytes))
                        pages.add(page)
                    } catch (e: Exception) {
                        android.util.Log.e("PageExporter", "Failed to deserialize fallback inkpage", e)
                    }
                }
            }

            if (manifest == null) {
                val now = System.currentTimeMillis()
                manifest = InkflowManifest(
                    version = 1,
                    appName = "InkFlow",
                    notebookId = pages.firstOrNull()?.metadata?.notebookId ?: java.util.UUID.randomUUID().toString(),
                    notebookTitle = pages.firstOrNull()?.metadata?.title?.takeIf { it.isNotBlank() } ?: "Imported Note",
                    createdAt = pages.firstOrNull()?.metadata?.createdAt ?: now,
                    exportedAt = now,
                    pageCount = pages.size,
                    pages = pages.map {
                        InkflowPageEntry(
                            pageId = it.metadata.pageId,
                            title = it.metadata.title,
                            pageIndex = it.metadata.pageIndex,
                            template = it.metadata.template.name,
                            strokeCount = it.strokes.size
                        )
                    }
                )
            }

            if (pages.isEmpty()) {
                throw IllegalStateException("No valid note pages found in this archive.")
            }

            return Pair(manifest, pages)
        } finally {
            zipIn.close()
        }
    }

    /**
     * Renders a complete ISO A4 DocumentPage (paper rules, embedded images/UML, text boxes,
     * highlighters, strokes & permanent neon glow) onto a target PDF Canvas scaled into 2100x2970 A4 bounds.
     */
    fun renderBookPageToA4Canvas(
        density: Float,
        canvas: Canvas,
        docPage: DocumentPage,
        assetsDir: File,
        pageTitle: String,
        pageNumberText: String
    ) {
        canvas.save()
        canvas.clipRect(0f, 0f, PaperBackgroundRenderer.A4_WIDTH, PaperBackgroundRenderer.A4_HEIGHT)

        PaperBackgroundRenderer.drawPaper(
            canvas = canvas,
            template = docPage.metadata.template,
            width = PaperBackgroundRenderer.A4_WIDTH,
            height = PaperBackgroundRenderer.A4_HEIGHT,
            isDark = false,
            isNotebookStyle = true,
            pageTitle = pageTitle,
            pageNumberText = pageNumberText,
            canTurnNext = false,
            canTurnPrev = false
        )

        // Check if content (e.g. from an Infinite Page) extends beyond A4 sheet bounds; if so fit proportionally!
        val fitMatrix = computeInfiniteFitMatrixIfNeeded(docPage)
        canvas.save()
        if (fitMatrix != null) {
            canvas.concat(fitMatrix)
        }
        drawImagesForPrint(canvas, docPage, assetsDir)
        drawTextBoxesForPrint(canvas, docPage.textBoxes)
        drawStrokesForPrint(density, canvas, docPage)
        canvas.restore()
        canvas.restore()
    }

    internal fun computeInfiniteFitMatrixIfNeeded(page: DocumentPage): Matrix? {
        val params = computeInfiniteFitParams(page) ?: return null
        val minX = params[0]
        val minY = params[1]
        val scale = params[2]
        val dstX = params[3]
        val dstY = params[4]
        return Matrix().apply {
            postTranslate(-minX, -minY)
            postScale(scale, scale)
            postTranslate(dstX, dstY)
        }
    }

    /**
     * Pure-Kotlin viewport fit calculation for oversized infinite-canvas pages exported to A4 PDF.
     * Returns floatArrayOf(minX, minY, scale, dstX, dstY), or null when already within A4 bounds.
     */
    internal fun computeInfiniteFitParams(page: DocumentPage): FloatArray? {
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE

        for (s in page.strokes) {
            val b = s.shape.computeBoundingBox() ?: continue
            if (b.xMin < minX) minX = b.xMin
            if (b.yMin < minY) minY = b.yMin
            if (b.xMax > maxX) maxX = b.xMax
            if (b.yMax > maxY) maxY = b.yMax
        }
        for (img in page.images) {
            if (img.x < minX) minX = img.x
            if (img.y < minY) minY = img.y
            if (img.x + img.width > maxX) maxX = img.x + img.width
            if (img.y + img.height > maxY) maxY = img.y + img.height
        }
        for (tb in page.textBoxes) {
            if (tb.x < minX) minX = tb.x
            if (tb.y < minY) minY = tb.y
            if (tb.x + tb.width > maxX) maxX = tb.x + tb.width
            if (tb.y + tb.height > maxY) maxY = tb.y + tb.height
        }
        if (minX == Float.MAX_VALUE) return null

        val a4W = PaperBackgroundRenderer.A4_WIDTH
        val a4H = PaperBackgroundRenderer.A4_HEIGHT
        val fitsA4 = minX >= -16f && minY >= -16f && maxX <= a4W + 16f && maxY <= a4H + 16f
        if (fitsA4) return null

        val contentW = (maxX - minX).coerceAtLeast(100f)
        val contentH = (maxY - minY).coerceAtLeast(100f)
        val padLeft = 72f
        val padTop = 148f
        val padRight = 72f
        val padBottom = 96f
        val availW = a4W - padLeft - padRight
        val availH = a4H - padTop - padBottom
        val scale = minOf(availW / contentW, availH / contentH, 1f)
        val scaledW = contentW * scale
        val scaledH = contentH * scale
        val dstX = padLeft + (availW - scaledW) * 0.5f
        val dstY = padTop + (availH - scaledH) * 0.5f
        return floatArrayOf(minX, minY, scale, dstX, dstY)
    }

    private fun drawImagesForPrint(canvas: Canvas, page: DocumentPage, assetsDir: File) {
        if (page.images.isEmpty()) return
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val dst = RectF()
        val orderedImages = page.images.sortedBy { if (it.isPageBackground) -1 else 0 }
        for (img in orderedImages) {
            val file = File(assetsDir, img.assetRef)
            if (!file.exists()) continue
            val bmp = decodeBoundedBitmapForPrint(file, img.width, img.height) ?: continue
            try {
                canvas.save()
                if (img.rotation != 0f) {
                    canvas.rotate(img.rotation, img.x + img.width / 2f, img.y + img.height / 2f)
                }
                dst.set(img.x, img.y, img.x + img.width, img.y + img.height)
                canvas.drawBitmap(bmp, null, dst, paint)
                canvas.restore()
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }
        }
    }

    private fun decodeBoundedBitmapForPrint(file: File, targetW: Float, targetH: Float): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val reqW = (targetW * 1.5f).toInt().coerceIn(320, 1800)
            val reqH = (targetH * 1.5f).toInt().coerceIn(320, 1800)
            var sampleSize = 1
            while ((bounds.outHeight / (2 * sampleSize)) >= reqH && (bounds.outWidth / (2 * sampleSize)) >= reqW) {
                sampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        } catch (_: Throwable) {
            null
        }
    }

    private fun drawTextBoxesForPrint(canvas: Canvas, boxes: List<CanvasTextBox>) {
        if (boxes.isEmpty()) return
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.6f }
        val pad = 12f
        for (box in boxes) {
            if (box.text.isBlank()) continue
            canvas.save()
            if (box.rotation != 0f) {
                canvas.rotate(box.rotation, box.x + box.width / 2f, box.y + box.height / 2f)
            }
            if (box.isFilled) {
                bgPaint.color = box.fillColorArgb
                canvas.drawRoundRect(box.x, box.y, box.x + box.width, box.y + box.height, 10f, 10f, bgPaint)
            }
            if (box.isBordered) {
                borderPaint.color = adaptGrayForPrint(box.borderColorArgb)
                canvas.drawRoundRect(box.x, box.y, box.x + box.width, box.y + box.height, 10f, 10f, borderPaint)
            }
            val innerW = maxOf(20, (box.width - 2 * pad).toInt())
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = adaptGrayForPrint(box.textColorArgb)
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
            val layout = StaticLayout.Builder.obtain(box.text, 0, box.text.length, tp, innerW)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(0f, 1.15f)
                .setIncludePad(true)
                .build()
            canvas.save()
            canvas.translate(box.x + pad, box.y + pad)
            layout.draw(canvas)
            canvas.restore()
            canvas.restore()
        }
    }

    private fun drawStrokesForPrint(density: Float, canvas: Canvas, docPage: DocumentPage) {
        val highlighterIndices = mutableListOf<Int>()
        val standardIndices = mutableListOf<Int>()
        val neonIndices = mutableListOf<Int>()

        docPage.strokes.forEachIndexed { idx, stroke ->
            val id = docPage.strokeIds.getOrNull(idx)
            val isNeon = id != null && docPage.isNeonGlowStroke(id)
            if (isNeon) {
                neonIndices.add(idx)
            } else if (isHighlighterForPrint(stroke)) {
                highlighterIndices.add(idx)
            } else {
                standardIndices.add(idx)
            }
        }

        for (idx in highlighterIndices) {
            val s = docPage.strokes[idx]
            drawVectorStrokeForPrint(canvas, s, s.brush.colorIntArgb, isHighlighter = true)
        }
        for (idx in standardIndices) {
            val s = docPage.strokes[idx]
            drawVectorStrokeForPrint(canvas, s, adaptGrayForPrint(s.brush.colorIntArgb), isHighlighter = false)
        }
        if (neonIndices.isNotEmpty()) {
            val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
            }
            val midPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
            }
            val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
            }
            for (idx in neonIndices) {
                val stroke = docPage.strokes[idx]
                val path = buildPathFromStrokeForPrint(stroke)
                val col = stroke.brush.colorIntArgb
                val mult = (stroke.brush.size / 6.0f).coerceIn(0.45f, 3.5f)
                haloPaint.strokeWidth = 22f * density * mult
                haloPaint.color = (col and 0x00FFFFFF) or (76 shl 24)
                canvas.drawPath(path, haloPaint)
                midPaint.strokeWidth = 14f * density * mult
                midPaint.color = (col and 0x00FFFFFF) or (165 shl 24)
                canvas.drawPath(path, midPaint)
                bodyPaint.strokeWidth = 7.2f * density * mult
                bodyPaint.color = (col and 0x00FFFFFF) or (245 shl 24)
                canvas.drawPath(path, bodyPaint)
                corePaint.strokeWidth = 3f * density * mult
                corePaint.color = col
                canvas.drawPath(path, corePaint)
            }
        }
    }

    private fun isHighlighterForPrint(stroke: Stroke): Boolean {
        val alpha = (stroke.brush.colorIntArgb ushr 24) and 0xFF
        return alpha in 1..200 || stroke.brush.family.toString().contains("HIGHLIGHT", ignoreCase = true)
    }

    private fun adaptGrayForPrint(argb: Int): Int {
        val a = (argb ushr 24) and 0xFF
        if (a < 32) return argb
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        val sat = maxOf(r, maxOf(g, b)) - minOf(r, minOf(g, b))
        val lum = 0.299f * r + 0.587f * g + 0.114f * b
        return if (sat <= 35 && lum > 175f) (a shl 24) or 0x111318 else argb
    }

    private fun adaptStrokeForLightPrint(stroke: Stroke): Stroke {
        val c = stroke.brush.colorIntArgb
        val a = (c ushr 24) and 0xFF
        if (a < 0x80) return stroke
        val r = (c ushr 16) and 0xFF
        val g = (c ushr 8) and 0xFF
        val b = c and 0xFF
        val sat = maxOf(r, maxOf(g, b)) - minOf(r, minOf(g, b))
        if (sat > 35) return stroke
        val lum = 0.299f * r + 0.587f * g + 0.114f * b
        if (lum <= 175f) return stroke
        val darkBrush = Brush.createWithColorIntArgb(
            stroke.brush.family,
            0xFF111318.toInt(),
            stroke.brush.size,
            stroke.brush.epsilon
        )
        return stroke.copy(darkBrush)
    }

    private fun buildPathFromStrokeForPrint(stroke: Stroke): Path {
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
            path.quadTo(prevX, prevY, (prevX + temp.x) * 0.5f, (prevY + temp.y) * 0.5f)
            prevX = temp.x
            prevY = temp.y
        }
        path.lineTo(prevX, prevY)
        return path
    }
}
