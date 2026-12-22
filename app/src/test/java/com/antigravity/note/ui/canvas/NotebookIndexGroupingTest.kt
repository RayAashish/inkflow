package com.antigravity.note.ui.canvas

import com.antigravity.note.library.db.PageEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class NotebookIndexGroupingTest {

    private fun page(idx: Int, title: String, id: String = "p_$idx") = PageEntity(
        pageId = id,
        notebookId = "nb_book",
        pageIndex = idx,
        title = title
    )

    @Test
    fun `extractBaseTopicTitle strips common continuation suffixes`() {
        assertEquals("Binary Trees", extractBaseTopicTitle("Binary Trees"))
        assertEquals("Binary Trees", extractBaseTopicTitle("Binary Trees (2)"))
        assertEquals("Binary Trees", extractBaseTopicTitle("Binary Trees - Part 3"))
        assertEquals("Binary Trees", extractBaseTopicTitle("Binary Trees Part 4"))
        assertEquals("Binary Trees", extractBaseTopicTitle("Binary Trees [Cont.]"))
        assertEquals("Binary Trees", extractBaseTopicTitle("Binary Trees Cont."))
        assertEquals("Untitled Topic (5)", extractBaseTopicTitle("   ", fallbackPageNumber = 5))
    }

    @Test
    fun `formatPageRangeSummary condenses contiguous ranges cleanly`() {
        assertEquals("03", formatPageRangeSummary(listOf(3)))
        assertEquals("03–05", formatPageRangeSummary(listOf(3, 4, 5)))
        assertEquals("01–02, 05, 08–10", formatPageRangeSummary(listOf(1, 2, 5, 8, 9, 10)))
    }

    @Test
    fun `groupPagesByTopic merges multi-page topics into one Index entry preserving order`() {
        val sorted = listOf(
            page(0, "Arrays & Prefix Sum"),
            page(1, "Sliding Window"),
            page(2, "Sliding Window (2)"),
            page(3, "Sliding Window - Part 3"),
            page(4, "Dynamic Programming"),
            page(5, "Dynamic Programming [Cont.]")
        )

        val groups = groupPagesByTopic(sorted)
        assertEquals(3, groups.size)

        assertEquals("Arrays & Prefix Sum", groups[0].baseTitle)
        assertEquals(listOf(1), groups[0].entries.map { it.displayNumber })

        assertEquals("Sliding Window", groups[1].baseTitle)
        assertEquals(listOf(2, 3, 4), groups[1].entries.map { it.displayNumber })
        assertEquals("02–04", formatPageRangeSummary(groups[1].entries.map { it.displayNumber }))

        assertEquals("Dynamic Programming", groups[2].baseTitle)
        assertEquals(listOf(5, 6), groups[2].entries.map { it.displayNumber })
        assertEquals("05–06", formatPageRangeSummary(groups[2].entries.map { it.displayNumber }))
    }

    @Test
    fun `groupPagesByTopic preserves physical page order when identical names are non-adjacent`() {
        val sorted = listOf(
            page(0, "Page 8"),
            page(1, "Page 9"),
            page(2, "Page 8")
        )
        val groups = groupPagesByTopic(sorted)
        assertEquals(3, groups.size)
        assertEquals(listOf(1), groups[0].entries.map { it.displayNumber })
        assertEquals(listOf(2), groups[1].entries.map { it.displayNumber })
        assertEquals(listOf(3), groups[2].entries.map { it.displayNumber })
    }
}
