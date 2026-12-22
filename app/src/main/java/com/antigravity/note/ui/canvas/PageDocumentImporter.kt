package com.antigravity.note.ui.canvas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.antigravity.note.document.model.CanvasImage
import com.antigravity.note.document.storage.ImageProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Off-thread importer converting external multi-page PDFs (via native PdfRenderer)
 * and multi-selected notebook photos into locked full-page A4 `CanvasImage` assets.
 * Every page becomes a real standalone writable InkFlow page.
 */
object PageDocumentImporter {

    private const val PDF_RENDER_MAX_EDGE = 2400

    fun resolveDisplayName(context: Context, uri: Uri, fallback: String): String {
        val rawName = try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) {
            null
        } ?: uri.lastPathSegment?.substringAfterLast('/') ?: fallback
        return rawName.substringBeforeLast('.').replace(Regex("[_]+"), " ").trim().ifBlank { fallback }
    }

    suspend fun importPdfAsPageImages(
        context: Context,
        pdfUri: Uri,
        assetsDir: File,
        maxPages: Int = 120,
        onProgress: (current: Int, total: Int) -> Unit = { _, _ -> }
    ): List<CanvasImage> = withContext(Dispatchers.IO) {
        val results = mutableListOf<CanvasImage>()
        var tempCopy: File? = null
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        try {
            // Try direct seekable FD first; fall back to local cache copy for cloud/SAF providers
            pfd = try {
                context.contentResolver.openFileDescriptor(pdfUri, "r")
            } catch (_: Exception) {
                null
            }
            if (pfd == null) {
                tempCopy = File(context.cacheDir, "import_pdf_${System.currentTimeMillis()}.pdf")
                context.contentResolver.openInputStream(pdfUri)?.use { inp ->
                    tempCopy.outputStream().use { out -> inp.copyTo(out) }
                } ?: return@withContext emptyList()
                pfd = ParcelFileDescriptor.open(tempCopy, ParcelFileDescriptor.MODE_READ_ONLY)
            }

            renderer = PdfRenderer(pfd)
            val totalPages = renderer.pageCount.coerceAtMost(maxPages)
            for (i in 0 until totalPages) {
                withContext(Dispatchers.Main) { onProgress(i + 1, totalPages) }
                val page = renderer.openPage(i)
                var bmp: Bitmap? = null
                try {
                    val pw = page.width.coerceAtLeast(1)
                    val ph = page.height.coerceAtLeast(1)
                    val scale = PDF_RENDER_MAX_EDGE.toFloat() / maxOf(pw, ph).toFloat()
                    val targetW = (pw * scale).toInt().coerceIn(300, PDF_RENDER_MAX_EDGE)
                    val targetH = (ph * scale).toInt().coerceIn(300, PDF_RENDER_MAX_EDGE)
                    bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    val c = Canvas(bmp)
                    c.drawColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)

                    val stored = ImageProcessor.storeRenderedPageBitmap(
                        bitmap = bmp,
                        assetsDir = assetsDir,
                        quality = 86
                    )
                    if (stored != null) {
                        results.add(stored)
                    }
                } finally {
                    page.close()
                    if (bmp != null && !bmp.isRecycled) bmp.recycle()
                }
            }
        } finally {
            try { renderer?.close() } catch (_: Exception) {}
            try { pfd?.close() } catch (_: Exception) {}
            try { tempCopy?.delete() } catch (_: Exception) {}
        }
        results
    }

    suspend fun importImagesAsPageImages(
        context: Context,
        imageUris: List<Uri>,
        assetsDir: File,
        onProgress: (current: Int, total: Int) -> Unit = { _, _ -> }
    ): List<CanvasImage> = withContext(Dispatchers.IO) {
        val results = mutableListOf<CanvasImage>()
        val total = imageUris.size
        imageUris.forEachIndexed { idx, uri ->
            withContext(Dispatchers.Main) { onProgress(idx + 1, total) }
            try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val stored = ImageProcessor.processImageForFullA4Page(stream, assetsDir)
                    if (stored != null) {
                        results.add(stored)
                    }
                }
            } catch (_: Exception) {
                // Skip unreadable individual photo without failing entire batch
            }
        }
        results
    }
}
