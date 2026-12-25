package com.antigravity.note.ui.tools

import kotlin.math.abs
import kotlin.math.pow

/**
 * Pure-Kotlin models, zero-dependency persistence codecs, and PageLoft-exact page-curl physics
 * for the Floating Syllabus Watcher. Kept Android-framework-free so JVM unit tests verify
 * curl math, pan clamping, and per-notebook highlight persistence directly.
 */
enum class SyllabusCurlDirection {
    NONE,
    FORWARD,
    BACKWARD
}

data class SyllabusHighlightPoint(
    val x: Float,
    val y: Float
)

data class SyllabusHighlightStroke(
    val pageIndex: Int,
    val colorHex: String,
    val widthFraction: Float,
    val points: List<SyllabusHighlightPoint>
)

data class SyllabusFitRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float
) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
}

data class SyllabusFoldQuad(
    val xfTop: Float,
    val xfBottom: Float,
    val xeTop: Float,
    val xeBottom: Float,
    val foldX: Float,
    val edgeX: Float
)

object PageLoftCurlPhysics {
    const val COMMIT_THRESHOLD = 0.38f
    const val FLICK_VELOCITY_THRESHOLD_PX_S = 900f
    const val HORIZONTAL_BIAS_RATIO = 0.55f

    /** Exact PageLoft DecelerateInterpolator(1.5f): 1 - (1 - t)^(2 * 1.5) = 1 - (1 - t)^3 */
    fun decelerateEase(t: Float): Float {
        val clamped = t.coerceIn(0f, 1f)
        return 1f - (1f - clamped).pow(3f)
    }

    fun isHorizontalCurlGesture(dx: Float, dy: Float): Boolean =
        abs(dx) > abs(dy) * HORIZONTAL_BIAS_RATIO

    fun computeDragProgress(dx: Float, pageWidth: Float, direction: SyllabusCurlDirection): Float {
        val dragSpan = (pageWidth * 0.75f).coerceAtLeast(100f)
        return when (direction) {
            SyllabusCurlDirection.FORWARD -> (-dx / dragSpan).coerceIn(0f, 1f)
            SyllabusCurlDirection.BACKWARD -> (dx / dragSpan).coerceIn(0f, 1f)
            SyllabusCurlDirection.NONE -> 0f
        }
    }

    fun shouldCommitCurl(
        progress: Float,
        velocityX: Float,
        direction: SyllabusCurlDirection
    ): Boolean = when (direction) {
        SyllabusCurlDirection.FORWARD -> progress >= COMMIT_THRESHOLD || velocityX < -FLICK_VELOCITY_THRESHOLD_PX_S
        SyllabusCurlDirection.BACKWARD -> progress >= COMMIT_THRESHOLD || velocityX > FLICK_VELOCITY_THRESHOLD_PX_S
        SyllabusCurlDirection.NONE -> false
    }

    fun computeAnimationDurationMs(startProgress: Float, commit: Boolean): Int {
        val p = startProgress.coerceIn(0f, 1f)
        return if (commit) {
            ((1f - p) * 320f).toInt().coerceIn(200, 380)
        } else {
            (p * 280f).toInt().coerceIn(180, 320)
        }
    }

    /**
     * Exact PageLoft DryInkCanvasView.drawPageCurl fold crease geometry.
     * Fold line tracks progress; vertical touch position tilts the fold edge naturally.
     */
    fun computeFoldQuad(
        pageWidth: Float,
        pageHeight: Float,
        progress: Float,
        touchY: Float,
        direction: SyllabusCurlDirection
    ): SyllabusFoldQuad {
        val pw = pageWidth.coerceAtLeast(1f)
        val ph = pageHeight.coerceAtLeast(1f)
        val p = progress.coerceIn(0f, 1f)
        val touchNormY = (touchY / ph).coerceIn(0.1f, 0.9f)
        val tiltOffset = (touchNormY - 0.5f) *
            (pw * 0.12f * (1f - p)).coerceIn(-pw * 0.15f, pw * 0.15f)

        return if (direction == SyllabusCurlDirection.FORWARD) {
            val foldX = pw * (1f - p)
            val xfTop = (foldX + tiltOffset).coerceIn(0f, pw)
            val xfBottom = (foldX - tiltOffset).coerceIn(0f, pw)
            SyllabusFoldQuad(
                xfTop = xfTop,
                xfBottom = xfBottom,
                xeTop = 2f * xfTop - pw,
                xeBottom = 2f * xfBottom - pw,
                foldX = foldX,
                edgeX = 2f * foldX - pw
            )
        } else {
            val foldX = pw * p
            val xfTop = (foldX + tiltOffset).coerceIn(0f, pw)
            val xfBottom = (foldX - tiltOffset).coerceIn(0f, pw)
            SyllabusFoldQuad(
                xfTop = xfTop,
                xfBottom = xfBottom,
                xeTop = 2f * xfTop,
                xeBottom = 2f * xfBottom,
                foldX = foldX,
                edgeX = 2f * foldX
            )
        }
    }

    fun computePageFitRect(
        viewportWidth: Float,
        viewportHeight: Float,
        contentWidth: Float,
        contentHeight: Float
    ): SyllabusFitRect {
        if (viewportWidth <= 0f || viewportHeight <= 0f || contentWidth <= 0f || contentHeight <= 0f) {
            return SyllabusFitRect(0f, 0f, viewportWidth.coerceAtLeast(1f), viewportHeight.coerceAtLeast(1f))
        }
        val scale = minOf(viewportWidth / contentWidth, viewportHeight / contentHeight)
        val w = contentWidth * scale
        val h = contentHeight * scale
        return SyllabusFitRect(
            left = (viewportWidth - w) * 0.5f,
            top = (viewportHeight - h) * 0.5f,
            width = w,
            height = h
        )
    }

    fun clampZoomPan(
        panX: Float,
        panY: Float,
        zoom: Float,
        viewportWidth: Float,
        viewportHeight: Float
    ): Pair<Float, Float> {
        if (zoom <= 1.02f) return 0f to 0f
        val maxPanX = ((viewportWidth * (zoom - 1f)) * 0.5f).coerceAtLeast(0f)
        val maxPanY = ((viewportHeight * (zoom - 1f)) * 0.5f).coerceAtLeast(0f)
        return panX.coerceIn(-maxPanX, maxPanX) to panY.coerceIn(-maxPanY, maxPanY)
    }
}

object SyllabusHighlightCodec {
    private const val HEADER = "INKFLOW_SYLLABUS_HL_V1"

    /**
     * Compact, deterministic line-oriented format (zero external JSON dependency so JVM tests pass):
     * Header: INKFLOW_SYLLABUS_HL_V1
     * Row: pageIndex|colorHex|widthFraction|x1,y1;x2,y2;...
     */
    fun encode(strokes: List<SyllabusHighlightStroke>): String {
        val sb = StringBuilder()
        sb.append(HEADER).append('\n')
        for (s in strokes) {
            if (s.points.isEmpty()) continue
            sb.append(s.pageIndex)
                .append('|')
                .append(s.colorHex.replace("|", "").replace("\n", ""))
                .append('|')
                .append("%.5f".format(java.util.Locale.US, s.widthFraction))
                .append('|')
            for (i in s.points.indices) {
                if (i > 0) sb.append(';')
                val p = s.points[i]
                sb.append("%.5f,%.5f".format(java.util.Locale.US, p.x.coerceIn(0f, 1f), p.y.coerceIn(0f, 1f)))
            }
            sb.append('\n')
        }
        return sb.toString()
    }

    fun decode(raw: String): List<SyllabusHighlightStroke> {
        if (raw.isBlank()) return emptyList()
        val lines = raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (lines.isEmpty()) return emptyList()
        val startIdx = if (lines.first() == HEADER) 1 else 0
        val out = ArrayList<SyllabusHighlightStroke>()
        for (i in startIdx until lines.size) {
            val parts = lines[i].split('|')
            if (parts.size != 4) continue
            val pageIndex = parts[0].toIntOrNull() ?: continue
            val colorHex = parts[1].ifBlank { "#FDE047" }
            val widthFraction = parts[2].toFloatOrNull()?.coerceIn(0.006f, 0.14f) ?: 0.032f
            val pts = parts[3].split(';').mapNotNull { token ->
                val xy = token.split(',')
                if (xy.size != 2) return@mapNotNull null
                val x = xy[0].toFloatOrNull() ?: return@mapNotNull null
                val y = xy[1].toFloatOrNull() ?: return@mapNotNull null
                SyllabusHighlightPoint(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
            }
            if (pts.isNotEmpty()) {
                out.add(SyllabusHighlightStroke(pageIndex, colorHex, widthFraction, pts))
            }
        }
        return out
    }

    /** Encodes text-checklist highlight markers (line -> colorHex). */
    fun encodeTextHighlights(map: Map<String, String>): String {
        val sb = StringBuilder()
        for ((line, hex) in map) {
            val safeKey = java.util.Base64.getEncoder().encodeToString(line.toByteArray(Charsets.UTF_8))
            sb.append(safeKey).append('\t').append(hex).append('\n')
        }
        return sb.toString()
    }

    fun decodeTextHighlights(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        raw.lineSequence().filter { it.isNotBlank() }.forEach { row ->
            val tab = row.indexOf('\t')
            if (tab <= 0 || tab >= row.lastIndex) return@forEach
            val key = runCatching {
                String(java.util.Base64.getDecoder().decode(row.substring(0, tab)), Charsets.UTF_8)
            }.getOrNull() ?: return@forEach
            out[key] = row.substring(tab + 1).trim()
        }
        return out
    }
}

fun sanitizeSyllabusNotebookKey(notebookId: String): String =
    notebookId.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "default" }

fun buildSyllabusConfirmMessage(
    actionVerb: String,
    notebookTitle: String,
    highlightCount: Int,
    highlightedPageCount: Int,
    textHighlightCount: Int,
    checkedCount: Int
): String {
    val details = mutableListOf<String>()
    if (highlightCount > 0) {
        details.add("$highlightCount highlight${if (highlightCount == 1) "" else "s"} across $highlightedPageCount page${if (highlightedPageCount == 1) "" else "s"}")
    }
    if (textHighlightCount > 0) {
        details.add("$textHighlightCount highlighted topic${if (textHighlightCount == 1) "" else "s"}")
    }
    if (checkedCount > 0) {
        details.add("$checkedCount checked item${if (checkedCount == 1) "" else "s"}")
    }
    val warning = if (details.isNotEmpty()) {
        "This notebook's syllabus has ${details.joinToString(", ")}. ${actionVerb.replaceFirstChar { it.uppercase() }}ing it will permanently remove the existing syllabus and all saved highlights."
    } else {
        "Are you sure you want to $actionVerb the current syllabus attached to \"$notebookTitle\"?"
    }
    return warning
}
