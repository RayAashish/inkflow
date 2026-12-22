package com.antigravity.note.ui.uml

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProUmlEngineTest {

    @Test
    fun codecRoundTripPreservesNodesAndRelations() {
        val doc = ProUmlTemplates.cleanArchitecture(dark = true)
        val json = ProUmlCodec.toJson(doc)
        val decoded = ProUmlCodec.fromJson(json)

        assertEquals(doc.title, decoded.title)
        assertEquals(doc.nodes.size, decoded.nodes.size)
        assertEquals(doc.edges.size, decoded.edges.size)
        assertEquals(ProUmlRelation.IMPLEMENTATION, decoded.edges.last().relation)
        assertEquals(ProUmlNodeKind.ENTITY_TABLE, decoded.nodes.last().kind)
    }

    @Test
    fun nodeResizeHandlesAndAnchorsHitTestAccurately() {
        val node = ProUmlNode(x = 100f, y = 200f, width = 200f, height = 120f)
        assertEquals(ProUmlResizeHandle.TOP_LEFT, node.hitTestResizeHandle(102f, 201f, 24f))
        assertEquals(ProUmlResizeHandle.BOTTOM_RIGHT, node.hitTestResizeHandle(299f, 319f, 24f))
        assertEquals(ProUmlAnchor.RIGHT, node.hitTestAnchor(300f, 260f, 24f))
        assertNull(node.hitTestAnchor(200f, 260f, 24f))
    }

    @Test
    fun autoTidyLayoutEliminatesNodeOverlaps() {
        val overlapping = ProUmlDocument(
            nodes = listOf(
                ProUmlNode(id = "a", x = 50f, y = 50f, width = 200f, height = 140f, title = "A"),
                ProUmlNode(id = "b", x = 50f, y = 50f, width = 200f, height = 140f, title = "B"),
                ProUmlNode(id = "c", x = 50f, y = 50f, width = 200f, height = 140f, title = "C")
            ),
            edges = listOf(
                ProUmlEdge(fromNodeId = "a", toNodeId = "b"),
                ProUmlEdge(fromNodeId = "b", toNodeId = "c")
            )
        )
        val tidy = overlapping.autoTidyLayout()
        val nA = tidy.findNode("a")
        val nB = tidy.findNode("b")
        val nC = tidy.findNode("c")
        assertNotNull(nA); assertNotNull(nB); assertNotNull(nC)
        assertTrue(nB!!.x > nA!!.right)
        assertTrue(nC!!.x > nB.right)
    }

    @Test
    fun edgeHitTestDetectsOrthogonalConnector() {
        val doc = ProUmlTemplates.classInheritanceHierarchy()
        val firstEdge = doc.edges[0]
        val secondEdge = doc.edges[1]
        val pts1 = ProUmlGeometry.buildEdgePoints(
            firstEdge,
            doc.findNode(firstEdge.fromNodeId)!!,
            doc.findNode(firstEdge.toNodeId)!!
        )
        assertTrue(pts1.size >= 4)
        // Unique horizontal elbow segment belonging only to card -> base
        val hitFirst = ProUmlGeometry.hitTestEdge(
            wx = (pts1[2].x + pts1[3].x) * 0.5f,
            wy = pts1[2].y,
            doc = doc,
            tolerance = 14f
        )
        assertEquals(firstEdge.id, hitFirst?.id)

        val pts2 = ProUmlGeometry.buildEdgePoints(
            secondEdge,
            doc.findNode(secondEdge.fromNodeId)!!,
            doc.findNode(secondEdge.toNodeId)!!
        )
        val hitSecond = ProUmlGeometry.hitTestEdge(
            wx = (pts2[2].x + pts2[3].x) * 0.5f,
            wy = pts2[2].y,
            doc = doc,
            tolerance = 14f
        )
        assertEquals(secondEdge.id, hitSecond?.id)
    }
}
