package com.antigravity.note.inkengine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Architectural regression guards locking in Android 17+ rendering stability,
 * near-zero ink latency, and isolated per-page template switching.
 */
class RenderingAndPerformanceGuardTest {

    private fun locateRepoFile(relativePath: String): File {
        var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(5) {
            val candidate = File(dir, relativePath)
            if (candidate.exists()) return candidate
            dir = dir.parentFile ?: return candidate
        }
        return File(relativePath)
    }

    @Test
    fun testDryInkAndExporterStayFreeOfCanvasStrokeRendererAndDoubleHardwareLayer() {
        val dry = locateRepoFile("ink-engine/src/main/java/com/antigravity/note/inkengine/canvas/DryInkCanvasView.kt").readText()
        val exporter = locateRepoFile("ink-engine/src/main/java/com/antigravity/note/inkengine/export/PageExporter.kt").readText()

        assertFalse(
            "DryInkCanvasView must never revert to CanvasStrokeRenderer (Android 17 filled-mesh wedge bug)",
            dry.contains("CanvasStrokeRenderer")
        )
        assertFalse(
            "PageExporter must never revert to CanvasStrokeRenderer (Android 17 filled-mesh wedge bug)",
            exporter.contains("CanvasStrokeRenderer")
        )
        assertFalse(
            "DryInkCanvasView must not stack LAYER_TYPE_HARDWARE on top of RenderNode",
            dry.contains("setLayerType(LAYER_TYPE_HARDWARE")
        )
    }

    @Test
    fun testLoadPageBypassesSinglePageGraphLockAndKeepsFastHandoff() {
        val canvas = locateRepoFile("ink-engine/src/main/java/com/antigravity/note/inkengine/canvas/InkCanvasView.kt").readText()
        assertTrue(
            "InkCanvasView.loadPage must call setPaperTemplate(..., bypassLock = true) so switching off a Coordinate Graph page restores the target page's true template",
            canvas.contains("dryInkView.setPaperTemplate(page.metadata.template, bypassLock = true)")
        )
        val debounceMatch = Regex("""handoffDebounceTimeMs\s*=\s*(\d+)L""").find(canvas)
        assertTrue("handoffDebounceTimeMs must stay configured explicitly", debounceMatch != null)
        val debounceMs = debounceMatch!!.groupValues[1].toLong()
        assertTrue("handoffDebounceTimeMs ($debounceMs ms) must stay <= 350ms for crisp wet->dry handoff", debounceMs <= 350L)
    }
}
