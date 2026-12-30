package com.antigravity.note.document

import com.antigravity.note.document.model.PaperTemplate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaperTemplateLockTest {

    @Test
    fun testExistingTemplateOrdinalsRemainBackwardsCompatible() {
        assertEquals(PaperTemplate.BLANK, PaperTemplate.fromOrdinal(0))
        assertEquals(PaperTemplate.RULED, PaperTemplate.fromOrdinal(1))
        assertEquals(PaperTemplate.GRID, PaperTemplate.fromOrdinal(2))
        assertEquals(PaperTemplate.DOT, PaperTemplate.fromOrdinal(3))
        assertEquals(PaperTemplate.CORNELL, PaperTemplate.fromOrdinal(4))
        assertEquals(PaperTemplate.HEX, PaperTemplate.fromOrdinal(5))
        assertEquals(PaperTemplate.COORDINATE_GRAPH, PaperTemplate.fromOrdinal(6))
        // New templates appended strictly at 7..14
        assertEquals(PaperTemplate.ISOMETRIC, PaperTemplate.fromOrdinal(7))
        assertEquals(PaperTemplate.ENGINEERING_GRID, PaperTemplate.fromOrdinal(8))
        assertEquals(PaperTemplate.POLAR_GRAPH, PaperTemplate.fromOrdinal(9))
        assertEquals(PaperTemplate.WIDE_RULED, PaperTemplate.fromOrdinal(10))
        assertEquals(PaperTemplate.LEGAL_PAD, PaperTemplate.fromOrdinal(11))
        assertEquals(PaperTemplate.MUSIC_STAFF, PaperTemplate.fromOrdinal(12))
        assertEquals(PaperTemplate.TWO_COLUMN, PaperTemplate.fromOrdinal(13))
        assertEquals(PaperTemplate.SEYES, PaperTemplate.fromOrdinal(14))
        assertEquals(15, PaperTemplate.entries.size)
    }

    @Test
    fun testCoordinateGraphPageTypeIsLockedOnceSelected() {
        assertTrue(PaperTemplate.COORDINATE_GRAPH.isLockedGraphTemplate)
        assertTrue(PaperTemplate.COORDINATE_GRAPH.canChangeTo(PaperTemplate.COORDINATE_GRAPH))

        for (target in PaperTemplate.entries) {
            if (target == PaperTemplate.COORDINATE_GRAPH) continue
            assertFalse(
                "Coordinate Graph must NOT allow switching to $target",
                PaperTemplate.COORDINATE_GRAPH.canChangeTo(target)
            )
            assertFalse(
                "Only COORDINATE_GRAPH should be locked by default ($target)",
                target.isLockedGraphTemplate
            )
            assertTrue(
                "Other templates like $target must remain switchable",
                target.canChangeTo(PaperTemplate.COORDINATE_GRAPH)
            )
        }
    }
}
