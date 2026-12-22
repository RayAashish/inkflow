package com.antigravity.note.inkengine.canvas

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotebookTransformTest {

    @Test
    fun a4DimensionsFollowIsoRatio() {
        assertEquals(2100f, PaperBackgroundRenderer.A4_WIDTH, 0.01f)
        assertEquals(2970f, PaperBackgroundRenderer.A4_HEIGHT, 0.01f)
    }

    @Test
    fun mathGridSpacingIsCompactHalfToThreeQuarterScale() {
        // Original spacing was 64f; requested smaller boxes ~0.5x to 0.75x (32f..48f)
        assertEquals(36f, PaperBackgroundRenderer.MATH_GRID_SPACING, 0.01f)
        assertTrue(PaperBackgroundRenderer.MATH_GRID_SPACING in 32f..48f)
    }

    @Test
    fun canvasTransformPermitsA4FitZoomOutScale() {
        val transform = CanvasTransform()
        transform.setTransform(0.35f, 120f, 40f)
        assertEquals(0.35f, transform.scale, 0.001f)

        transform.setTransform(0.10f, 0f, 0f)
        assertEquals(transform.minScale, transform.scale, 0.001f)
        assertEquals(0.25f, transform.minScale, 0.001f)
    }
}
