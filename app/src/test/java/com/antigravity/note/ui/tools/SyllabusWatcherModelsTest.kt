package com.antigravity.note.ui.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyllabusWatcherModelsTest {

    @Test
    fun testPageLoftCurlPhysicsThresholdsAndEasing() {
        // DecelerateInterpolator(1.5f): 1 - (1 - t)^3
        assertEquals(0f, PageLoftCurlPhysics.decelerateEase(0f), 0.0001f)
        assertEquals(0.875f, PageLoftCurlPhysics.decelerateEase(0.5f), 0.0001f)
        assertEquals(1f, PageLoftCurlPhysics.decelerateEase(1f), 0.0001f)

        // Drag progress matches PageLoft 75% width span
        assertEquals(0.5f, PageLoftCurlPhysics.computeDragProgress(-150f, 400f, SyllabusCurlDirection.FORWARD), 0.001f)
        assertEquals(0.5f, PageLoftCurlPhysics.computeDragProgress(150f, 400f, SyllabusCurlDirection.BACKWARD), 0.001f)
        assertEquals(1f, PageLoftCurlPhysics.computeDragProgress(-999f, 400f, SyllabusCurlDirection.FORWARD), 0.001f)

        // Commit threshold (0.38) & flick velocity (900 px/s)
        assertFalse(PageLoftCurlPhysics.shouldCommitCurl(0.30f, -200f, SyllabusCurlDirection.FORWARD))
        assertTrue(PageLoftCurlPhysics.shouldCommitCurl(0.38f, 0f, SyllabusCurlDirection.FORWARD))
        assertTrue(PageLoftCurlPhysics.shouldCommitCurl(0.10f, -950f, SyllabusCurlDirection.FORWARD))
        assertFalse(PageLoftCurlPhysics.shouldCommitCurl(0.20f, 400f, SyllabusCurlDirection.BACKWARD))
        assertTrue(PageLoftCurlPhysics.shouldCommitCurl(0.15f, 950f, SyllabusCurlDirection.BACKWARD))

        // Fold crease quad moves right -> left on FORWARD and left -> right on BACKWARD
        val fwd = PageLoftCurlPhysics.computeFoldQuad(400f, 600f, 0.25f, 300f, SyllabusCurlDirection.FORWARD)
        assertEquals(300f, fwd.foldX, 0.01f)
        assertEquals(200f, fwd.edgeX, 0.01f)
        val bwd = PageLoftCurlPhysics.computeFoldQuad(400f, 600f, 0.25f, 300f, SyllabusCurlDirection.BACKWARD)
        assertEquals(100f, bwd.foldX, 0.01f)
        assertEquals(200f, bwd.edgeX, 0.01f)
    }

    @Test
    fun testFitRectAndClampedZoomPan() {
        val fit = PageLoftCurlPhysics.computePageFitRect(400f, 600f, 800f, 800f)
        assertEquals(400f, fit.width, 0.01f)
        assertEquals(400f, fit.height, 0.01f)
        assertEquals(0f, fit.left, 0.01f)
        assertEquals(100f, fit.top, 0.01f)

        val unzoomed = PageLoftCurlPhysics.clampZoomPan(80f, -60f, 1.0f, 400f, 600f)
        assertEquals(0f, unzoomed.first, 0.001f)
        assertEquals(0f, unzoomed.second, 0.001f)

        val zoomed = PageLoftCurlPhysics.clampZoomPan(500f, -500f, 2.0f, 400f, 600f)
        assertEquals(200f, zoomed.first, 0.01f)
        assertEquals(-300f, zoomed.second, 0.01f)
    }

    @Test
    fun testHighlightCodecRoundTrip() {
        val strokes = listOf(
            SyllabusHighlightStroke(
                pageIndex = 0,
                colorHex = "#FDE047",
                widthFraction = 0.032f,
                points = listOf(
                    SyllabusHighlightPoint(0.12f, 0.24f),
                    SyllabusHighlightPoint(0.55f, 0.25f),
                    SyllabusHighlightPoint(0.82f, 0.245f)
                )
            ),
            SyllabusHighlightStroke(
                pageIndex = 2,
                colorHex = "#67E8F9",
                widthFraction = 0.048f,
                points = listOf(SyllabusHighlightPoint(0.05f, 0.90f), SyllabusHighlightPoint(0.40f, 0.91f))
            )
        )
        val encoded = SyllabusHighlightCodec.encode(strokes)
        val decoded = SyllabusHighlightCodec.decode(encoded)
        assertEquals(2, decoded.size)
        assertEquals(0, decoded[0].pageIndex)
        assertEquals("#FDE047", decoded[0].colorHex)
        assertEquals(3, decoded[0].points.size)
        assertEquals(0.55f, decoded[0].points[1].x, 0.0005f)
        assertEquals(2, decoded[1].pageIndex)
        assertEquals("#67E8F9", decoded[1].colorHex)
    }

    @Test
    fun testTextHighlightsAndConfirmationCopy() {
        val orig = mapOf(
            "Unit 1: Graph Theory & Trees" to "#FDE047",
            "Unit 2|DP|Memoization" to "#86EFAC"
        )
        val decoded = SyllabusHighlightCodec.decodeTextHighlights(SyllabusHighlightCodec.encodeTextHighlights(orig))
        assertEquals(orig, decoded)

        assertEquals("nb_math_101", sanitizeSyllabusNotebookKey("nb/math:101"))

        val warn = buildSyllabusConfirmMessage(
            actionVerb = "replace",
            notebookTitle = "OS Notes",
            highlightCount = 5,
            highlightedPageCount = 2,
            textHighlightCount = 0,
            checkedCount = 3
        )
        assertTrue(warn.contains("5 highlights across 2 pages"))
        assertTrue(warn.contains("3 checked items"))
        assertTrue(warn.contains("permanently remove"))

        val plain = buildSyllabusConfirmMessage(
            actionVerb = "remove",
            notebookTitle = "DBMS",
            highlightCount = 0,
            highlightedPageCount = 0,
            textHighlightCount = 0,
            checkedCount = 0
        )
        assertTrue(plain.contains("DBMS"))
    }
}
