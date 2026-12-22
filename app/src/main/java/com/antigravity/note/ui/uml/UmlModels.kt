package com.antigravity.note.ui.uml

import android.graphics.Color
import android.graphics.RectF
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

data class ProUmlPoint(val x: Float = 0f, val y: Float = 0f)

enum class ProUmlNodeKind(val label: String, val defaultW: Float, val defaultH: Float) {
    CLASS("Class", 220f, 150f),
    INTERFACE("Interface", 210f, 130f),
    ABSTRACT_CLASS("Abstract", 220f, 145f),
    ENUM("Enum", 190f, 130f),
    ENTITY_TABLE("DB Entity", 220f, 155f),
    COMPONENT("Component", 200f, 110f),
    ACTOR("Actor", 92f, 148f),
    USE_CASE("Use Case", 180f, 88f),
    SYSTEM_BOUNDARY("Boundary", 360f, 260f),
    LIFELINE("Lifeline", 140f, 300f),
    STATE("State", 164f, 72f),
    DECISION("Decision", 110f, 88f),
    INITIAL("Initial", 42f, 42f),
    FINAL("Final", 46f, 46f),
    NOTE("Note", 180f, 108f)
}

enum class ProUmlAnchor {
    TOP, RIGHT, BOTTOM, LEFT
}

enum class ProUmlResizeHandle {
    NONE, TOP_LEFT, TOP, TOP_RIGHT, RIGHT, BOTTOM_RIGHT, BOTTOM, BOTTOM_LEFT, LEFT
}

enum class ProUmlRelation(val displayName: String, val symbol: String) {
    ASSOCIATION("Association", "—"),
    DIRECTED("Directed", "➔"),
    INHERITANCE("Inheritance", "▷"),
    IMPLEMENTATION("Realization", "╌▷"),
    DEPENDENCY("Dependency", "╌>"),
    AGGREGATION("Aggregation", "◇—"),
    COMPOSITION("Composition", "◆—")
}

enum class ProUmlRouting(val displayName: String) {
    ORTHOGONAL("Elbow"),
    CURVED("Curve"),
    STRAIGHT("Straight")
}

enum class ProUmlAccent(val label: String, val hex: Int) {
    AMBER("Amber", Color.parseColor("#F59E0B")),
    EMERALD("Emerald", Color.parseColor("#10B981")),
    CORAL("Coral", Color.parseColor("#EF4444")),
    VIOLET("Violet", Color.parseColor("#8B5CF6")),
    TEAL("Teal", Color.parseColor("#14B8A6")),
    GRAPHITE("Slate", Color.parseColor("#64748B"))
}

data class ProUmlNode(
    val id: String = UUID.randomUUID().toString(),
    val kind: ProUmlNodeKind = ProUmlNodeKind.CLASS,
    val x: Float = 0f,
    val y: Float = 0f,
    val width: Float = kind.defaultW,
    val height: Float = kind.defaultH,
    val title: String = "ClassName",
    val stereotype: String = "",
    val attributes: List<String> = emptyList(),
    val methods: List<String> = emptyList(),
    val accent: ProUmlAccent = ProUmlAccent.AMBER
) {
    val right: Float get() = x + width
    val bottom: Float get() = y + height
    val centerX: Float get() = x + width * 0.5f
    val centerY: Float get() = y + height * 0.5f

    fun anchorPoint(anchor: ProUmlAnchor): ProUmlPoint = when (anchor) {
        ProUmlAnchor.TOP -> ProUmlPoint(centerX, y)
        ProUmlAnchor.RIGHT -> ProUmlPoint(right, centerY)
        ProUmlAnchor.BOTTOM -> ProUmlPoint(centerX, bottom)
        ProUmlAnchor.LEFT -> ProUmlPoint(x, centerY)
    }

    fun contains(wx: Float, wy: Float, pad: Float = 0f): Boolean {
        return wx >= x - pad && wx <= right + pad && wy >= y - pad && wy <= bottom + pad
    }

    fun hitTestResizeHandle(wx: Float, wy: Float, radius: Float): ProUmlResizeHandle {
        if (hypot(wx - x, wy - y) <= radius) return ProUmlResizeHandle.TOP_LEFT
        if (hypot(wx - right, wy - y) <= radius) return ProUmlResizeHandle.TOP_RIGHT
        if (hypot(wx - right, wy - bottom) <= radius) return ProUmlResizeHandle.BOTTOM_RIGHT
        if (hypot(wx - x, wy - bottom) <= radius) return ProUmlResizeHandle.BOTTOM_LEFT
        if (hypot(wx - centerX, wy - y) <= radius) return ProUmlResizeHandle.TOP
        if (hypot(wx - right, wy - centerY) <= radius) return ProUmlResizeHandle.RIGHT
        if (hypot(wx - centerX, wy - bottom) <= radius) return ProUmlResizeHandle.BOTTOM
        if (hypot(wx - x, wy - centerY) <= radius) return ProUmlResizeHandle.LEFT
        return ProUmlResizeHandle.NONE
    }

    fun hitTestAnchor(wx: Float, wy: Float, radius: Float): ProUmlAnchor? {
        var best: ProUmlAnchor? = null
        var bestDist = radius
        for (a in ProUmlAnchor.entries) {
            val pt = anchorPoint(a)
            val d = hypot(wx - pt.x, wy - pt.y)
            if (d <= bestDist) {
                bestDist = d
                best = a
            }
        }
        return best
    }

    fun closestAnchorTo(wx: Float, wy: Float): ProUmlAnchor {
        var best = ProUmlAnchor.LEFT
        var bestDist = Float.MAX_VALUE
        for (a in ProUmlAnchor.entries) {
            val pt = anchorPoint(a)
            val d = hypot(wx - pt.x, wy - pt.y)
            if (d < bestDist) {
                bestDist = d
                best = a
            }
        }
        return best
    }
}

data class ProUmlEdge(
    val id: String = UUID.randomUUID().toString(),
    val fromNodeId: String,
    val fromAnchor: ProUmlAnchor = ProUmlAnchor.RIGHT,
    val toNodeId: String,
    val toAnchor: ProUmlAnchor = ProUmlAnchor.LEFT,
    val relation: ProUmlRelation = ProUmlRelation.DIRECTED,
    val routing: ProUmlRouting = ProUmlRouting.ORTHOGONAL,
    val label: String = "",
    val fromMultiplicity: String = "",
    val toMultiplicity: String = ""
)

data class ProUmlDocument(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "UML Diagram",
    val nodes: List<ProUmlNode> = emptyList(),
    val edges: List<ProUmlEdge> = emptyList(),
    val isDarkCanvas: Boolean = false,
    val showGrid: Boolean = true,
    val zoom: Float = 1.0f,
    val panX: Float = 160f,
    val panY: Float = 140f
) {
    fun findNode(id: String): ProUmlNode? = nodes.firstOrNull { it.id == id }
    fun findEdge(id: String): ProUmlEdge? = edges.firstOrNull { it.id == id }

    fun updateNode(updated: ProUmlNode): ProUmlDocument =
        copy(nodes = nodes.map { if (it.id == updated.id) updated else it })

    fun removeNode(nodeId: String): ProUmlDocument = copy(
        nodes = nodes.filterNot { it.id == nodeId },
        edges = edges.filterNot { it.fromNodeId == nodeId || it.toNodeId == nodeId }
    )

    fun updateEdge(updated: ProUmlEdge): ProUmlDocument =
        copy(edges = edges.map { if (it.id == updated.id) updated else it })

    fun removeEdge(edgeId: String): ProUmlDocument =
        copy(edges = edges.filterNot { it.id == edgeId })

    fun computeBounds(padding: Float = 48f): RectF {
        if (nodes.isEmpty()) return RectF(0f, 0f, 640f, 420f)
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (n in nodes) {
            minX = min(minX, n.x)
            minY = min(minY, n.y)
            maxX = max(maxX, n.right)
            maxY = max(maxY, n.bottom)
        }
        return RectF(minX - padding, minY - padding, maxX + padding, maxY + padding)
    }

    /**
     * Arranges nodes cleanly using layered breadth-first grid spacing so tangled diagrams
     * immediately align into readable columns/rows without overlap.
     */
    fun autoTidyLayout(): ProUmlDocument {
        if (nodes.isEmpty()) return this
        val outDegree = HashMap<String, MutableList<String>>()
        val inDegree = HashMap<String, Int>()
        nodes.forEach { inDegree[it.id] = 0; outDegree[it.id] = mutableListOf() }
        edges.forEach { e ->
            if (e.fromNodeId != e.toNodeId && inDegree.containsKey(e.toNodeId)) {
                outDegree[e.fromNodeId]?.add(e.toNodeId)
                inDegree[e.toNodeId] = (inDegree[e.toNodeId] ?: 0) + 1
            }
        }
        val layerById = HashMap<String, Int>()
        val queue = ArrayDeque<String>()
        nodes.filter { (inDegree[it.id] ?: 0) == 0 }.forEach {
            layerById[it.id] = 0
            queue.add(it.id)
        }
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            val curLayer = layerById[cur] ?: 0
            outDegree[cur]?.forEach { nxt ->
                val nextLayer = max(layerById[nxt] ?: 0, curLayer + 1)
                if (nextLayer > (layerById[nxt] ?: -1) && nextLayer <= nodes.size) {
                    layerById[nxt] = nextLayer
                    queue.add(nxt)
                }
            }
        }
        var fallbackLayer = 0
        nodes.forEach {
            if (!layerById.containsKey(it.id)) {
                layerById[it.id] = fallbackLayer++ % 3
            }
        }
        val byLayer = nodes.groupBy { layerById[it.id] ?: 0 }.toSortedMap()
        val relocated = ArrayList<ProUmlNode>(nodes.size)
        var curX = 80f
        for ((_, colNodes) in byLayer) {
            var curY = 80f
            var maxW = 0f
            colNodes.forEach { node ->
                relocated.add(node.copy(x = curX, y = curY))
                curY += node.height + 56f
                maxW = max(maxW, node.width)
            }
            curX += maxW + 100f
        }
        return copy(nodes = relocated)
    }
}

object ProUmlCodec {
    fun toJson(doc: ProUmlDocument): String {
        val root = JSONObject().apply {
            put("id", doc.id)
            put("title", doc.title)
            put("isDarkCanvas", doc.isDarkCanvas)
            put("showGrid", doc.showGrid)
            put("zoom", doc.zoom.toDouble())
            put("panX", doc.panX.toDouble())
            put("panY", doc.panY.toDouble())
        }
        val nArr = JSONArray()
        doc.nodes.forEach { n ->
            nArr.put(JSONObject().apply {
                put("id", n.id)
                put("kind", n.kind.name)
                put("x", n.x.toDouble())
                put("y", n.y.toDouble())
                put("width", n.width.toDouble())
                put("height", n.height.toDouble())
                put("title", n.title)
                put("stereotype", n.stereotype)
                put("accent", n.accent.name)
                put("attributes", JSONArray(n.attributes))
                put("methods", JSONArray(n.methods))
            })
        }
        root.put("nodes", nArr)
        val eArr = JSONArray()
        doc.edges.forEach { e ->
            eArr.put(JSONObject().apply {
                put("id", e.id)
                put("fromNodeId", e.fromNodeId)
                put("fromAnchor", e.fromAnchor.name)
                put("toNodeId", e.toNodeId)
                put("toAnchor", e.toAnchor.name)
                put("relation", e.relation.name)
                put("routing", e.routing.name)
                put("label", e.label)
                put("fromMultiplicity", e.fromMultiplicity)
                put("toMultiplicity", e.toMultiplicity)
            })
        }
        root.put("edges", eArr)
        return root.toString(2)
    }

    fun fromJson(raw: String): ProUmlDocument {
        val root = JSONObject(raw)
        val nodes = mutableListOf<ProUmlNode>()
        val nArr = root.optJSONArray("nodes")
        if (nArr != null) {
            for (i in 0 until nArr.length()) {
                val obj = nArr.getJSONObject(i)
                val kind = runCatching { ProUmlNodeKind.valueOf(obj.optString("kind", "CLASS")) }
                    .getOrDefault(ProUmlNodeKind.CLASS)
                val accent = runCatching { ProUmlAccent.valueOf(obj.optString("accent", "AMBER")) }
                    .getOrDefault(ProUmlAccent.AMBER)
                val attrs = mutableListOf<String>()
                obj.optJSONArray("attributes")?.let { arr ->
                    for (j in 0 until arr.length()) attrs.add(arr.getString(j))
                }
                val meths = mutableListOf<String>()
                obj.optJSONArray("methods")?.let { arr ->
                    for (j in 0 until arr.length()) meths.add(arr.getString(j))
                }
                nodes.add(
                    ProUmlNode(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        kind = kind,
                        x = obj.optDouble("x", 0.0).toFloat(),
                        y = obj.optDouble("y", 0.0).toFloat(),
                        width = obj.optDouble("width", kind.defaultW.toDouble()).toFloat(),
                        height = obj.optDouble("height", kind.defaultH.toDouble()).toFloat(),
                        title = obj.optString("title", "Class"),
                        stereotype = obj.optString("stereotype", ""),
                        attributes = attrs,
                        methods = meths,
                        accent = accent
                    )
                )
            }
        }
        val edges = mutableListOf<ProUmlEdge>()
        val eArr = root.optJSONArray("edges")
        if (eArr != null) {
            for (i in 0 until eArr.length()) {
                val obj = eArr.getJSONObject(i)
                edges.add(
                    ProUmlEdge(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        fromNodeId = obj.getString("fromNodeId"),
                        fromAnchor = runCatching { ProUmlAnchor.valueOf(obj.optString("fromAnchor", "RIGHT")) }
                            .getOrDefault(ProUmlAnchor.RIGHT),
                        toNodeId = obj.getString("toNodeId"),
                        toAnchor = runCatching { ProUmlAnchor.valueOf(obj.optString("toAnchor", "LEFT")) }
                            .getOrDefault(ProUmlAnchor.LEFT),
                        relation = runCatching { ProUmlRelation.valueOf(obj.optString("relation", "DIRECTED")) }
                            .getOrDefault(ProUmlRelation.DIRECTED),
                        routing = runCatching { ProUmlRouting.valueOf(obj.optString("routing", "ORTHOGONAL")) }
                            .getOrDefault(ProUmlRouting.ORTHOGONAL),
                        label = obj.optString("label", ""),
                        fromMultiplicity = obj.optString("fromMultiplicity", ""),
                        toMultiplicity = obj.optString("toMultiplicity", "")
                    )
                )
            }
        }
        return ProUmlDocument(
            id = root.optString("id", UUID.randomUUID().toString()),
            title = root.optString("title", "UML Diagram"),
            nodes = nodes,
            edges = edges,
            isDarkCanvas = root.optBoolean("isDarkCanvas", false),
            showGrid = root.optBoolean("showGrid", true),
            zoom = root.optDouble("zoom", 1.0).toFloat(),
            panX = root.optDouble("panX", 160.0).toFloat(),
            panY = root.optDouble("panY", 140.0).toFloat()
        )
    }
}

object ProUmlGeometry {
    fun buildEdgePoints(edge: ProUmlEdge, fromNode: ProUmlNode, toNode: ProUmlNode): List<ProUmlPoint> {
        val p1 = fromNode.anchorPoint(edge.fromAnchor)
        val p2 = toNode.anchorPoint(edge.toAnchor)
        if (edge.routing == ProUmlRouting.STRAIGHT) return listOf(p1, p2)

        val stub = 28f
        val s1 = offsetStub(p1, edge.fromAnchor, stub)
        val s2 = offsetStub(p2, edge.toAnchor, stub)

        if (edge.routing == ProUmlRouting.CURVED) {
            return listOf(p1, s1, s2, p2)
        }

        val pts = mutableListOf(p1, s1)
        val isSrcHoriz = edge.fromAnchor == ProUmlAnchor.LEFT || edge.fromAnchor == ProUmlAnchor.RIGHT
        val isDstHoriz = edge.toAnchor == ProUmlAnchor.LEFT || edge.toAnchor == ProUmlAnchor.RIGHT

        if (isSrcHoriz && isDstHoriz) {
            val midX = (s1.x + s2.x) * 0.5f
            if ((edge.fromAnchor == ProUmlAnchor.RIGHT && s2.x >= s1.x) ||
                (edge.fromAnchor == ProUmlAnchor.LEFT && s2.x <= s1.x)
            ) {
                pts.add(ProUmlPoint(midX, s1.y))
                pts.add(ProUmlPoint(midX, s2.y))
            } else {
                val midY = if (abs(s1.y - s2.y) > 40f) (s1.y + s2.y) * 0.5f else min(fromNode.y, toNode.y) - 36f
                pts.add(ProUmlPoint(s1.x, midY))
                pts.add(ProUmlPoint(s2.x, midY))
            }
        } else if (!isSrcHoriz && !isDstHoriz) {
            val midY = (s1.y + s2.y) * 0.5f
            pts.add(ProUmlPoint(s1.x, midY))
            pts.add(ProUmlPoint(s2.x, midY))
        } else if (isSrcHoriz) {
            pts.add(ProUmlPoint(s2.x, s1.y))
        } else {
            pts.add(ProUmlPoint(s1.x, s2.y))
        }
        pts.add(s2)
        pts.add(p2)
        return pts
    }

    private fun offsetStub(p: ProUmlPoint, anchor: ProUmlAnchor, dist: Float): ProUmlPoint = when (anchor) {
        ProUmlAnchor.TOP -> ProUmlPoint(p.x, p.y - dist)
        ProUmlAnchor.RIGHT -> ProUmlPoint(p.x + dist, p.y)
        ProUmlAnchor.BOTTOM -> ProUmlPoint(p.x, p.y + dist)
        ProUmlAnchor.LEFT -> ProUmlPoint(p.x - dist, p.y)
    }

    fun hitTestEdge(wx: Float, wy: Float, doc: ProUmlDocument, tolerance: Float): ProUmlEdge? {
        for (edge in doc.edges.asReversed()) {
            val from = doc.findNode(edge.fromNodeId) ?: continue
            val to = doc.findNode(edge.toNodeId) ?: continue
            val pts = buildEdgePoints(edge, from, to)
            if (pts.size < 2) continue
            for (i in 0 until pts.size - 1) {
                if (distToSegment(wx, wy, pts[i], pts[i + 1]) <= tolerance) {
                    return edge
                }
            }
        }
        return null
    }

    private fun distToSegment(px: Float, py: Float, a: ProUmlPoint, b: ProUmlPoint): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val lenSq = dx * dx + dy * dy
        if (lenSq < 1e-4f) return hypot(px - a.x, py - a.y)
        val t = (((px - a.x) * dx + (py - a.y) * dy) / lenSq).coerceIn(0f, 1f)
        return hypot(px - (a.x + t * dx), py - (a.y + t * dy))
    }
}
