package com.antigravity.note.export

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.antigravity.note.document.model.DocumentPage
import com.antigravity.note.inkengine.export.PageExporter
import com.antigravity.note.library.db.PageEntity
import com.antigravity.note.ui.canvas.TopicIndexGroup
import com.antigravity.note.ui.canvas.formatPageRangeSummary
import com.antigravity.note.ui.canvas.groupPagesByTopic
import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Exports an entire Notebook as a crisp multi-page ISO A4 Vector PDF book:
 * - Cover / Index page(s) with grouped multi-page topics ("XYZ  03–05")
 * - Every notebook page rendered at exact 2100x2970 A4 bounds with template paper rules,
 *   embedded images/UML diagrams, wrapped rich text boxes, highlighters, strokes & neon glow.
 */
object BookPdfExporter {

    private const val PDF_W = 1050 // Exact half-scale of A4_WIDTH (2100f) -> crisp vector PDF
    private const val PDF_H = 1485 // Exact half-scale of A4_HEIGHT (2970f)
    private const val PAGE_SCALE = 0.5f

    fun exportNotebookToPdf(
        context: Context,
        notebookTitle: String,
        subjectTitle: String?,
        sortedPages: List<PageEntity>,
        loadedPagesById: Map<String, DocumentPage>,
        assetsDir: File,
        outputStream: OutputStream
    ) {
        val pdfDocument = PdfDocument()
        val density = context.resources.displayMetrics.density
        try {
            val groupedTopics = groupPagesByTopic(sortedPages)
            val rowsPerTocPage = 24
            val tocPageChunks = if (groupedTopics.isEmpty()) {
                listOf(emptyList())
            } else {
                groupedTopics.chunked(rowsPerTocPage)
            }
            val tocPageCount = tocPageChunks.size
            var nextPdfPageNum = 1

            // 1. Render Table of Contents / Book Index Page(s)
            tocPageChunks.forEachIndexed { chunkIdx, topicChunk ->
                val pageInfo = PdfDocument.PageInfo.Builder(PDF_W, PDF_H, nextPdfPageNum++).create()
                val pdfPage = pdfDocument.startPage(pageInfo)
                drawTocPdfPage(
                    canvas = pdfPage.canvas,
                    notebookTitle = notebookTitle,
                    subjectTitle = subjectTitle,
                    totalContentPages = sortedPages.size,
                    totalTopics = groupedTopics.size,
                    topicChunk = topicChunk,
                    chunkIndex = chunkIdx,
                    totalChunks = tocPageCount,
                    tocOffset = tocPageCount
                )
                pdfDocument.finishPage(pdfPage)
            }

            // 2. Render Every Notebook Content Page
            sortedPages.forEachIndexed { idx, entity ->
                val docPage = loadedPagesById[entity.pageId] ?: return@forEachIndexed
                val pageInfo = PdfDocument.PageInfo.Builder(PDF_W, PDF_H, nextPdfPageNum++).create()
                val pdfPage = pdfDocument.startPage(pageInfo)
                val canvas = pdfPage.canvas

                canvas.save()
                canvas.scale(PAGE_SCALE, PAGE_SCALE)
                PageExporter.renderBookPageToA4Canvas(
                    density = density,
                    canvas = canvas,
                    docPage = docPage,
                    assetsDir = assetsDir,
                    pageTitle = entity.title,
                    pageNumberText = "${idx + 1} / ${sortedPages.size}"
                )
                canvas.restore()
                pdfDocument.finishPage(pdfPage)
            }

            pdfDocument.writeTo(outputStream)
        } finally {
            pdfDocument.close()
        }
    }

    private fun drawTocPdfPage(
        canvas: Canvas,
        notebookTitle: String,
        subjectTitle: String?,
        totalContentPages: Int,
        totalTopics: Int,
        topicChunk: List<TopicIndexGroup>,
        chunkIndex: Int,
        totalChunks: Int,
        tocOffset: Int
    ) {
        val bgPaint = Paint().apply { color = Color.parseColor("#FAF8F2"); style = Paint.Style.FILL }
        val spinePaint = Paint().apply { color = Color.parseColor("#F1ECE1"); style = Paint.Style.FILL }
        val marginPaint = Paint().apply { color = Color.parseColor("#66DC2626"); strokeWidth = 2f }
        val accentPaint = Paint().apply { color = Color.parseColor("#D97706"); strokeWidth = 2.5f }
        val dividerPaint = Paint().apply { color = Color.parseColor("#E6DFD1"); strokeWidth = 1.2f }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#181B22")
            textSize = 38f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#64748B")
            textSize = 15f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D97706")
            textSize = 13f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val rowNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#B45309")
            textSize = 16f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val rowTopicPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#181B22")
            textSize = 17f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val rowMetaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#64748B")
            textSize = 13f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textAlign = Paint.Align.RIGHT
        }

        canvas.drawRect(0f, 0f, PDF_W.toFloat(), PDF_H.toFloat(), bgPaint)
        canvas.drawRect(0f, 0f, 26f, PDF_H.toFloat(), spinePaint)
        canvas.drawLine(82f, 0f, 82f, PDF_H.toFloat(), marginPaint)

        var y = 78f
        val leftX = 104f
        val rightX = PDF_W - 62f

        val headerTag = buildString {
            append("BOOK INDEX · TABLE OF CONTENTS")
            if (!subjectTitle.isNullOrBlank()) append("   |   $subjectTitle")
            if (totalChunks > 1) append("   (Index ${chunkIndex + 1}/$totalChunks)")
        }
        canvas.drawText(headerTag, leftX, y, badgePaint)
        y += 42f

        canvas.drawText(notebookTitle.take(44), leftX, y, titlePaint)
        y += 28f

        val exportedDate = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date())
        canvas.drawText("$totalContentPages Pages  •  $totalTopics Topics  •  Exported $exportedDate", leftX, y, subtitlePaint)
        y += 22f

        canvas.drawLine(leftX, y, rightX, y, accentPaint)
        y += 26f

        canvas.drawText("PG", leftX, y, subtitlePaint)
        canvas.drawText("TOPIC / CHAPTER", leftX + 86f, y, subtitlePaint)
        canvas.drawText("PDF PAGE", rightX, y, rowMetaPaint)
        y += 14f
        canvas.drawLine(leftX, y, rightX, y, dividerPaint)
        y += 32f

        for (grp in topicChunk) {
            val range = formatPageRangeSummary(grp.entries.map { it.displayNumber })
            val firstPdfNum = grp.entries.first().displayNumber + tocOffset
            val lastPdfNum = grp.entries.last().displayNumber + tocOffset
            val pdfDestLabel = if (grp.entries.size == 1) {
                "p. $firstPdfNum"
            } else {
                "pp. $firstPdfNum–$lastPdfNum (${grp.entries.size} pgs)"
            }

            canvas.drawText(range, leftX, y, rowNumPaint)
            val topicText = if (grp.baseTitle.length > 46) grp.baseTitle.take(45) + "…" else grp.baseTitle
            canvas.drawText(topicText, leftX + 86f, y, rowTopicPaint)
            canvas.drawText(pdfDestLabel, rightX, y, rowMetaPaint)

            y += 16f
            canvas.drawLine(leftX, y, rightX, y, dividerPaint)
            y += 30f
        }
    }
}
