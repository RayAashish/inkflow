package com.antigravity.note.ui.uml

import android.graphics.RectF
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GridOff
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.UUID
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

private enum class StudioDragMode {
    NONE,
    PAN_CANVAS,
    MOVE_NODE,
    RESIZE_NODE,
    CONNECT_ANCHOR
}

/**
 * Built-from-scratch Professional UML Studio:
 * - Zero-allocation hardware-accelerated Canvas renderer (ProUmlCanvasEngine)
 * - 8-handle node resizing + magnetic sibling alignment snap guides
 * - Floating `+` outer quick-connect ports (tap to spawn-and-link, drag to wire existing node)
 * - 2-finger pinch/pan viewport controls separated cleanly from single-finger/stylus edits
 * - Inline property inspectors for classes, actors, databases, state machines, and relationships
 * - Strictly Zero-Blue palette (Imperial Amber / Emerald / Coral / Editorial Graphite)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProUmlStudioScreen(
    initialDocument: ProUmlDocument,
    onDismiss: () -> Unit,
    onConfirmSave: (ProUmlDocument) -> Unit
) {
    val context = LocalContext.current
    val renderer = remember { ProUmlCanvasEngine() }

    var doc by remember(initialDocument.id) { mutableStateOf(initialDocument) }
    val undoStack = remember { mutableStateListOf<ProUmlDocument>() }
    val redoStack = remember { mutableStateListOf<ProUmlDocument>() }

    var selectedNodeId by remember { mutableStateOf<String?>(initialDocument.nodes.firstOrNull()?.id) }
    var selectedEdgeId by remember { mutableStateOf<String?>(null) }

    var hoveredTarget by remember { mutableStateOf<Pair<String, ProUmlAnchor>?>(null) }
    var liveDragLine by remember { mutableStateOf<Pair<ProUmlPoint, ProUmlPoint>?>(null) }
    var snapGuideX by remember { mutableStateOf<Float?>(null) }
    var snapGuideY by remember { mutableStateOf<Float?>(null) }

    var paletteExpanded by remember { mutableStateOf(true) }
    var editingNode by remember { mutableStateOf<ProUmlNode?>(null) }
    var editingEdge by remember { mutableStateOf<ProUmlEdge?>(null) }
    var isEditingTitle by remember { mutableStateOf(false) }

    var canvasSize by remember { mutableStateOf(IntSize(1280, 760)) }
    var lastTapTimeMs by remember { mutableLongStateOf(0L) }
    var lastTappedId by remember { mutableStateOf<String?>(null) }

    fun pushUndoSnapshot(before: ProUmlDocument) {
        undoStack.add(before)
        if (undoStack.size > 40) undoStack.removeAt(0)
        redoStack.clear()
    }

    fun applyMutation(recordUndo: Boolean = true, transform: (ProUmlDocument) -> ProUmlDocument) {
        val before = doc
        val after = transform(before)
        if (after != before) {
            if (recordUndo) pushUndoSnapshot(before)
            doc = after
        }
    }

    fun fitDiagramToScreen() {
        if (canvasSize.width <= 0 || canvasSize.height <= 0) return
        val bounds = doc.computeBounds(padding = 72f)
        val availW = (canvasSize.width - if (paletteExpanded) 210f else 48f).coerceAtLeast(240f)
        val availH = (canvasSize.height - 96f).coerceAtLeast(240f)
        val fitZoom = min(availW / bounds.width().coerceAtLeast(1f), availH / bounds.height().coerceAtLeast(1f))
            .coerceIn(0.45f, 1.45f)
        val paletteOffset = if (paletteExpanded) 180f else 0f
        val newPanX = paletteOffset + (canvasSize.width - paletteOffset - bounds.width() * fitZoom) * 0.5f - bounds.left * fitZoom
        val newPanY = (canvasSize.height - bounds.height() * fitZoom) * 0.5f - bounds.top * fitZoom
        doc = doc.copy(zoom = fitZoom, panX = newPanX, panY = newPanY)
    }

    fun addNodeAtViewportCenter(kind: ProUmlNodeKind) {
        val offsetIndex = doc.nodes.size % 5
        val centerWx = ((canvasSize.width * 0.55f) - doc.panX) / doc.zoom - kind.defaultW * 0.5f + offsetIndex * 24f
        val centerWy = ((canvasSize.height * 0.48f) - doc.panY) / doc.zoom - kind.defaultH * 0.5f + offsetIndex * 24f
        val defaultTitle = when (kind) {
            ProUmlNodeKind.CLASS -> "NewClass"
            ProUmlNodeKind.INTERFACE -> "Repository"
            ProUmlNodeKind.ABSTRACT_CLASS -> "BaseHandler"
            ProUmlNodeKind.ENUM -> "StatusType"
            ProUmlNodeKind.ENTITY_TABLE -> "table_records"
            ProUmlNodeKind.COMPONENT -> "AuthService"
            ProUmlNodeKind.ACTOR -> "User"
            ProUmlNodeKind.USE_CASE -> "Perform Action"
            ProUmlNodeKind.SYSTEM_BOUNDARY -> "System Scope"
            ProUmlNodeKind.LIFELINE -> "Worker"
            ProUmlNodeKind.STATE -> "ActiveState"
            ProUmlNodeKind.DECISION -> "Condition?"
            ProUmlNodeKind.INITIAL -> ""
            ProUmlNodeKind.FINAL -> ""
            ProUmlNodeKind.NOTE -> "Architecture note"
        }
        val defaultStereotype = when (kind) {
            ProUmlNodeKind.INTERFACE -> "<<interface>>"
            ProUmlNodeKind.ABSTRACT_CLASS -> "<<abstract>>"
            ProUmlNodeKind.ENUM -> "<<enumeration>>"
            ProUmlNodeKind.ENTITY_TABLE -> "<<table>>"
            ProUmlNodeKind.COMPONENT -> "<<component>>"
            else -> ""
        }
        val newNode = ProUmlNode(
            kind = kind,
            x = centerWx,
            y = centerWy,
            width = kind.defaultW,
            height = kind.defaultH,
            title = defaultTitle,
            stereotype = defaultStereotype,
            attributes = when (kind) {
                ProUmlNodeKind.CLASS, ProUmlNodeKind.ABSTRACT_CLASS -> listOf("- id: String")
                ProUmlNodeKind.ENTITY_TABLE -> listOf("PK id: UUID", "created_at: TIMESTAMP")
                ProUmlNodeKind.ENUM -> listOf("PENDING", "COMPLETED", "FAILED")
                else -> emptyList()
            },
            methods = when (kind) {
                ProUmlNodeKind.CLASS, ProUmlNodeKind.INTERFACE, ProUmlNodeKind.ABSTRACT_CLASS -> listOf("+ execute(): Unit")
                else -> emptyList()
            },
            accent = when (kind) {
                ProUmlNodeKind.INTERFACE, ProUmlNodeKind.USE_CASE -> ProUmlAccent.EMERALD
                ProUmlNodeKind.ENTITY_TABLE, ProUmlNodeKind.COMPONENT -> ProUmlAccent.VIOLET
                ProUmlNodeKind.FINAL -> ProUmlAccent.CORAL
                ProUmlNodeKind.ENUM, ProUmlNodeKind.LIFELINE -> ProUmlAccent.TEAL
                ProUmlNodeKind.SYSTEM_BOUNDARY -> ProUmlAccent.GRAPHITE
                else -> ProUmlAccent.AMBER
            }
        )
        applyMutation { cur ->
            val updatedNodes = if (kind == ProUmlNodeKind.SYSTEM_BOUNDARY) {
                listOf(newNode) + cur.nodes
            } else {
                cur.nodes + newNode
            }
            cur.copy(nodes = updatedNodes)
        }
        selectedNodeId = newNode.id
        selectedEdgeId = null
    }

    fun hitOuterQuickConnectAnchor(node: ProUmlNode, wx: Float, wy: Float, radius: Float): ProUmlAnchor? {
        val offset = 22f
        val checks = listOf(
            ProUmlAnchor.TOP to Pair(node.centerX, node.y - offset),
            ProUmlAnchor.RIGHT to Pair(node.right + offset, node.centerY),
            ProUmlAnchor.BOTTOM to Pair(node.centerX, node.bottom + offset),
            ProUmlAnchor.LEFT to Pair(node.x - offset, node.centerY)
        )
        var best: ProUmlAnchor? = null
        var bestDist = radius
        for ((anchor, coords) in checks) {
            val d = hypot(wx - coords.first, wy - coords.second)
            if (d <= bestDist) {
                bestDist = d
                best = anchor
            }
        }
        return best
    }

    fun spawnLinkedNodeFromAnchor(source: ProUmlNode, anchor: ProUmlAnchor) {
        val gap = 110f
        val targetKind = when (source.kind) {
            ProUmlNodeKind.ACTOR -> ProUmlNodeKind.USE_CASE
            ProUmlNodeKind.INITIAL, ProUmlNodeKind.STATE, ProUmlNodeKind.DECISION -> ProUmlNodeKind.STATE
            ProUmlNodeKind.LIFELINE -> ProUmlNodeKind.LIFELINE
            else -> ProUmlNodeKind.CLASS
        }
        val (nx, ny) = when (anchor) {
            ProUmlAnchor.RIGHT -> (source.right + gap) to (source.centerY - targetKind.defaultH * 0.5f)
            ProUmlAnchor.LEFT -> (source.x - gap - targetKind.defaultW) to (source.centerY - targetKind.defaultH * 0.5f)
            ProUmlAnchor.BOTTOM -> (source.centerX - targetKind.defaultW * 0.5f) to (source.bottom + gap)
            ProUmlAnchor.TOP -> (source.centerX - targetKind.defaultW * 0.5f) to (source.y - gap - targetKind.defaultH)
        }
        val oppositeAnchor = when (anchor) {
            ProUmlAnchor.RIGHT -> ProUmlAnchor.LEFT
            ProUmlAnchor.LEFT -> ProUmlAnchor.RIGHT
            ProUmlAnchor.BOTTOM -> ProUmlAnchor.TOP
            ProUmlAnchor.TOP -> ProUmlAnchor.BOTTOM
        }
        val nextNode = ProUmlNode(
            kind = targetKind,
            x = nx,
            y = ny,
            title = if (targetKind == ProUmlNodeKind.STATE) "NextState" else "Connected${doc.nodes.size + 1}",
            accent = ProUmlAccent.EMERALD
        )
        val newEdge = ProUmlEdge(
            fromNodeId = source.id,
            fromAnchor = anchor,
            toNodeId = nextNode.id,
            toAnchor = oppositeAnchor,
            relation = if (source.kind == ProUmlNodeKind.ACTOR) ProUmlRelation.ASSOCIATION else ProUmlRelation.DIRECTED,
            routing = if (source.kind == ProUmlNodeKind.ACTOR) ProUmlRouting.STRAIGHT else ProUmlRouting.ORTHOGONAL
        )
        applyMutation { cur ->
            cur.copy(nodes = cur.nodes + nextNode, edges = cur.edges + newEdge)
        }
        selectedNodeId = nextNode.id
        selectedEdgeId = null
    }

    BackHandler {
        when {
            editingNode != null -> editingNode = null
            editingEdge != null -> editingEdge = null
            isEditingTitle -> isEditingTitle = false
            else -> onDismiss()
        }
    }

    val isDark = doc.isDarkCanvas
    val studioBg = if (isDark) Color(0xFF13161C) else Color(0xFFFAF8F3)
    val barBg = if (isDark) Color(0xFF1A1E26) else Color(0xFFFFFFFF)
    val barBorder = if (isDark) Color(0xFF2D3340) else Color(0xFFE5DFD3)
    val inkPrimary = if (isDark) Color(0xFFF3F4F6) else Color(0xFF181B22)
    val inkMuted = if (isDark) Color(0xFF9CA3AF) else Color(0xFF64748B)
    val amberAccent = Color(0xFFF59E0B)
    val amberText = if (isDark) Color(0xFFFBBF24) else Color(0xFFB45309)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(studioBg)
    ) {
        // 1. Hardware-Accelerated Full-Screen Studio Canvas
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { canvasSize = it }
                .pointerInput(doc.id, selectedNodeId) {
                    awaitEachGesture {
                        val firstDown = awaitFirstDown(requireUnconsumed = false)
                        val startDoc = doc
                        val downX = firstDown.position.x
                        val downY = firstDown.position.y
                        val wx0 = (downX - startDoc.panX) / startDoc.zoom
                        val wy0 = (downY - startDoc.panY) / startDoc.zoom

                        var mode = StudioDragMode.NONE
                        var activeNode: ProUmlNode? = null
                        var activeHandle = ProUmlResizeHandle.NONE
                        var connectFromAnchor = ProUmlAnchor.RIGHT
                        var connectOriginWorld = ProUmlPoint(wx0, wy0)
                        var hitEdge: ProUmlEdge? = null
                        var undoRecorded = false
                        var moved = false

                        val curSelected = selectedNodeId?.let { startDoc.findNode(it) }
                        if (curSelected != null) {
                            val outerAnchor = hitOuterQuickConnectAnchor(
                                node = curSelected,
                                wx = wx0,
                                wy = wy0,
                                radius = (20f / startDoc.zoom).coerceIn(14f, 34f)
                            )
                            if (outerAnchor != null) {
                                mode = StudioDragMode.CONNECT_ANCHOR
                                activeNode = curSelected
                                connectFromAnchor = outerAnchor
                                connectOriginWorld = curSelected.anchorPoint(outerAnchor)
                            } else {
                                val handle = curSelected.hitTestResizeHandle(
                                    wx = wx0,
                                    wy = wy0,
                                    radius = (22f / startDoc.zoom).coerceIn(14f, 34f)
                                )
                                if (handle != ProUmlResizeHandle.NONE) {
                                    mode = StudioDragMode.RESIZE_NODE
                                    activeNode = curSelected
                                    activeHandle = handle
                                }
                            }
                        }

                        if (mode == StudioDragMode.NONE) {
                            val foregroundHit = startDoc.nodes
                                .asReversed()
                                .firstOrNull { it.kind != ProUmlNodeKind.SYSTEM_BOUNDARY && it.contains(wx0, wy0, pad = 6f) }
                            val boundaryHit = startDoc.nodes
                                .asReversed()
                                .firstOrNull { it.kind == ProUmlNodeKind.SYSTEM_BOUNDARY && it.contains(wx0, wy0, pad = 6f) }
                            val hitNode = foregroundHit ?: boundaryHit
                            if (hitNode != null) {
                                mode = StudioDragMode.MOVE_NODE
                                activeNode = hitNode
                                selectedNodeId = hitNode.id
                                selectedEdgeId = null
                            } else {
                                val edge = ProUmlGeometry.hitTestEdge(
                                    wx = wx0,
                                    wy = wy0,
                                    doc = startDoc,
                                    tolerance = (18f / startDoc.zoom).coerceIn(12f, 32f)
                                )
                                if (edge != null) {
                                    hitEdge = edge
                                    selectedEdgeId = edge.id
                                    selectedNodeId = null
                                    mode = StudioDragMode.NONE
                                } else {
                                    mode = StudioDragMode.PAN_CANVAS
                                }
                            }
                        }

                        var dragDxWorld = 0f
                        var dragDyWorld = 0f
                        var prevMultiCount = 1

                        while (true) {
                            val event = awaitPointerEvent()
                            val activeChanges = event.changes.filter { it.pressed }
                            if (activeChanges.isEmpty()) {
                                // Gesture ended cleanly
                                liveDragLine = null
                                snapGuideX = null
                                snapGuideY = null
                                val targetSnap = hoveredTarget
                                hoveredTarget = null

                                if (mode == StudioDragMode.CONNECT_ANCHOR && activeNode != null) {
                                    val src = activeNode
                                    if (targetSnap != null && targetSnap.first != src.id) {
                                        val dst = doc.findNode(targetSnap.first)
                                        if (dst != null) {
                                            val newEdge = ProUmlEdge(
                                                fromNodeId = src.id,
                                                fromAnchor = connectFromAnchor,
                                                toNodeId = dst.id,
                                                toAnchor = targetSnap.second,
                                                relation = ProUmlRelation.DIRECTED,
                                                routing = ProUmlRouting.ORTHOGONAL
                                            )
                                            applyMutation { cur -> cur.copy(edges = cur.edges + newEdge) }
                                            selectedEdgeId = newEdge.id
                                            selectedNodeId = null
                                        }
                                    } else if (!moved) {
                                        spawnLinkedNodeFromAnchor(src, connectFromAnchor)
                                    }
                                } else if (!moved) {
                                    val now = System.currentTimeMillis()
                                    if (activeNode != null && (mode == StudioDragMode.MOVE_NODE)) {
                                        if (lastTappedId == activeNode.id && now - lastTapTimeMs <= 300L) {
                                            editingNode = activeNode
                                        }
                                        lastTappedId = activeNode.id
                                        lastTapTimeMs = now
                                    } else if (hitEdge != null) {
                                        if (lastTappedId == hitEdge.id && now - lastTapTimeMs <= 300L) {
                                            editingEdge = hitEdge
                                        }
                                        lastTappedId = hitEdge.id
                                        lastTapTimeMs = now
                                    } else if (mode == StudioDragMode.PAN_CANVAS) {
                                        selectedNodeId = null
                                        selectedEdgeId = null
                                    }
                                }
                                break
                            }

                            if (activeChanges.size >= 2) {
                                // Two-finger zoom + pan viewport transform overrides single-finger edit safely
                                prevMultiCount = activeChanges.size
                                liveDragLine = null
                                hoveredTarget = null
                                snapGuideX = null
                                snapGuideY = null
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = false)
                                val curDoc = doc
                                val nextZoom = (curDoc.zoom * zoomChange).coerceIn(0.35f, 2.6f)
                                val ratio = nextZoom / curDoc.zoom
                                val newPanX = centroid.x - (centroid.x - curDoc.panX) * ratio + panChange.x
                                val newPanY = centroid.y - (centroid.y - curDoc.panY) * ratio + panChange.y
                                doc = curDoc.copy(zoom = nextZoom, panX = newPanX, panY = newPanY)
                                activeChanges.forEach { it.consume() }
                                moved = true
                                continue
                            } else if (prevMultiCount >= 2) {
                                // Prevent jump when lifting one of two fingers
                                prevMultiCount = 1
                                activeChanges.forEach { it.consume() }
                                break
                            }

                            val ch = activeChanges.first()
                            val dxScreen = ch.position.x - ch.previousPosition.x
                            val dyScreen = ch.position.y - ch.previousPosition.y
                            if (!ch.positionChanged()) continue
                            if (hypot(ch.position.x - downX, ch.position.y - downY) > 6f) {
                                moved = true
                            }
                            if (!moved) continue

                            ch.consume()
                            val curDoc = doc
                            val stepWx = dxScreen / curDoc.zoom
                            val stepWy = dyScreen / curDoc.zoom
                            dragDxWorld += stepWx
                            dragDyWorld += stepWy

                            when (mode) {
                                StudioDragMode.PAN_CANVAS -> {
                                    doc = curDoc.copy(
                                        panX = curDoc.panX + dxScreen,
                                        panY = curDoc.panY + dyScreen
                                    )
                                }

                                StudioDragMode.MOVE_NODE -> {
                                    val base = activeNode ?: continue
                                    if (!undoRecorded) {
                                        pushUndoSnapshot(startDoc)
                                        undoRecorded = true
                                    }
                                    var targetX = base.x + dragDxWorld
                                    var targetY = base.y + dragDyWorld
                                    val centerX = targetX + base.width * 0.5f
                                    val centerY = targetY + base.height * 0.5f
                                    var guideX: Float? = null
                                    var guideY: Float? = null
                                    val snapTol = 10f
                                    for (other in curDoc.nodes) {
                                        if (other.id == base.id) continue
                                        if (abs(centerX - other.centerX) <= snapTol) {
                                            targetX = other.centerX - base.width * 0.5f
                                            guideX = other.centerX
                                        } else if (abs(targetX - other.x) <= snapTol) {
                                            targetX = other.x
                                            guideX = other.x
                                        }
                                        if (abs(centerY - other.centerY) <= snapTol) {
                                            targetY = other.centerY - base.height * 0.5f
                                            guideY = other.centerY
                                        } else if (abs(targetY - other.y) <= snapTol) {
                                            targetY = other.y
                                            guideY = other.y
                                        }
                                    }
                                    snapGuideX = guideX
                                    snapGuideY = guideY
                                    doc = curDoc.updateNode(base.copy(x = targetX, y = targetY))
                                }

                                StudioDragMode.RESIZE_NODE -> {
                                    val base = activeNode ?: continue
                                    if (!undoRecorded) {
                                        pushUndoSnapshot(startDoc)
                                        undoRecorded = true
                                    }
                                    val minW = if (base.kind == ProUmlNodeKind.INITIAL || base.kind == ProUmlNodeKind.FINAL) 34f else 84f
                                    val minH = if (base.kind == ProUmlNodeKind.INITIAL || base.kind == ProUmlNodeKind.FINAL) 34f else 56f
                                    var nx = base.x
                                    var ny = base.y
                                    var nw = base.width
                                    var nh = base.height
                                    when (activeHandle) {
                                        ProUmlResizeHandle.TOP_LEFT -> {
                                            nw = max(minW, base.width - dragDxWorld)
                                            nh = max(minH, base.height - dragDyWorld)
                                            nx = base.right - nw
                                            ny = base.bottom - nh
                                        }
                                        ProUmlResizeHandle.TOP -> {
                                            nh = max(minH, base.height - dragDyWorld)
                                            ny = base.bottom - nh
                                        }
                                        ProUmlResizeHandle.TOP_RIGHT -> {
                                            nw = max(minW, base.width + dragDxWorld)
                                            nh = max(minH, base.height - dragDyWorld)
                                            ny = base.bottom - nh
                                        }
                                        ProUmlResizeHandle.RIGHT -> {
                                            nw = max(minW, base.width + dragDxWorld)
                                        }
                                        ProUmlResizeHandle.BOTTOM_RIGHT -> {
                                            nw = max(minW, base.width + dragDxWorld)
                                            nh = max(minH, base.height + dragDyWorld)
                                        }
                                        ProUmlResizeHandle.BOTTOM -> {
                                            nh = max(minH, base.height + dragDyWorld)
                                        }
                                        ProUmlResizeHandle.BOTTOM_LEFT -> {
                                            nw = max(minW, base.width - dragDxWorld)
                                            nh = max(minH, base.height + dragDyWorld)
                                            nx = base.right - nw
                                        }
                                        ProUmlResizeHandle.LEFT -> {
                                            nw = max(minW, base.width - dragDxWorld)
                                            nx = base.right - nw
                                        }
                                        ProUmlResizeHandle.NONE -> Unit
                                    }
                                    doc = curDoc.updateNode(base.copy(x = nx, y = ny, width = nw, height = nh))
                                }

                                StudioDragMode.CONNECT_ANCHOR -> {
                                    val src = activeNode ?: continue
                                    val curWx = (ch.position.x - curDoc.panX) / curDoc.zoom
                                    val curWy = (ch.position.y - curDoc.panY) / curDoc.zoom
                                    liveDragLine = connectOriginWorld to ProUmlPoint(curWx, curWy)
                                    val targetNode = curDoc.nodes
                                        .asReversed()
                                        .firstOrNull { it.id != src.id && it.contains(curWx, curWy, pad = 24f) }
                                    hoveredTarget = targetNode?.let {
                                        it.id to (it.hitTestAnchor(curWx, curWy, 28f) ?: it.closestAnchorTo(curWx, curWy))
                                    }
                                }

                                StudioDragMode.NONE -> Unit
                            }
                        }
                    }
                }
        ) {
            val canvas = drawContext.canvas.nativeCanvas
            canvas.save()
            canvas.translate(doc.panX, doc.panY)
            canvas.scale(doc.zoom, doc.zoom)
            val vpWorld = RectF(
                -doc.panX / doc.zoom - 64f,
                -doc.panY / doc.zoom - 64f,
                (size.width - doc.panX) / doc.zoom + 64f,
                (size.height - doc.panY) / doc.zoom + 64f
            )
            renderer.render(
                canvas = canvas,
                doc = doc,
                viewportWorldRect = vpWorld,
                selectedNodeId = selectedNodeId,
                selectedEdgeId = selectedEdgeId,
                hoveredTarget = hoveredTarget,
                liveDragLine = liveDragLine,
                snapGuideX = snapGuideX,
                snapGuideY = snapGuideY,
                drawGrid = doc.showGrid,
                zoom = doc.zoom
            )
            canvas.restore()
        }

        // 2. Top Studio Bar
        Surface(
            color = barBg,
            tonalElevation = 4.dp,
            shadowElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .align(Alignment.TopCenter)
                .border(0.5.dp, barBorder)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close UML Studio", tint = inkPrimary)
                }

                // Diagram Title Chip
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isDark) Color(0xFF232834) else Color(0xFFF3EFE6),
                    modifier = Modifier.clickable { isEditingTitle = true }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = doc.title.ifBlank { "UML Diagram" },
                            color = inkPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.Default.Edit, contentDescription = null, tint = inkMuted, modifier = Modifier.size(14.dp))
                    }
                }

                IconButton(
                    enabled = undoStack.isNotEmpty(),
                    onClick = {
                        if (undoStack.isNotEmpty()) {
                            val prev = undoStack.removeAt(undoStack.lastIndex)
                            redoStack.add(doc)
                            doc = prev
                            selectedNodeId = null
                            selectedEdgeId = null
                        }
                    }
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Undo,
                        contentDescription = "Undo",
                        tint = if (undoStack.isNotEmpty()) inkPrimary else inkMuted.copy(alpha = 0.35f)
                    )
                }

                IconButton(
                    enabled = redoStack.isNotEmpty(),
                    onClick = {
                        if (redoStack.isNotEmpty()) {
                            val next = redoStack.removeAt(redoStack.lastIndex)
                            undoStack.add(doc)
                            doc = next
                            selectedNodeId = null
                            selectedEdgeId = null
                        }
                    }
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Redo,
                        contentDescription = "Redo",
                        tint = if (redoStack.isNotEmpty()) inkPrimary else inkMuted.copy(alpha = 0.35f)
                    )
                }

                OutlinedButton(
                    onClick = {
                        applyMutation { it.autoTidyLayout() }
                        fitDiagramToScreen()
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = amberText, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Auto Tidy", color = inkPrimary, fontSize = 12.sp)
                }

                IconButton(onClick = { fitDiagramToScreen() }) {
                    Icon(Icons.Default.CenterFocusStrong, contentDescription = "Fit Diagram", tint = inkPrimary)
                }

                IconButton(onClick = { doc = doc.copy(showGrid = !doc.showGrid) }) {
                    Icon(
                        if (doc.showGrid) Icons.Default.GridOn else Icons.Default.GridOff,
                        contentDescription = "Toggle Grid",
                        tint = inkPrimary
                    )
                }

                IconButton(onClick = { doc = doc.copy(isDarkCanvas = !doc.isDarkCanvas) }) {
                    Icon(
                        if (doc.isDarkCanvas) Icons.Default.LightMode else Icons.Default.DarkMode,
                        contentDescription = "Canvas Theme",
                        tint = amberText
                    )
                }

                IconButton(onClick = { ProUmlCanvasEngine.shareDiagramPng(context, doc) }) {
                    Icon(Icons.Default.Share, contentDescription = "Share PNG", tint = inkPrimary)
                }

                Spacer(Modifier.width(4.dp))

                Button(
                    onClick = { onConfirmSave(doc) },
                    colors = ButtonDefaults.buttonColors(containerColor = amberAccent, contentColor = Color(0xFF111827)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(36.dp)
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Insert into Book", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // 3. Collapsible Left Component Palette Rail
        Row(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(top = 68.dp, bottom = 78.dp, start = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AnimatedVisibility(visible = paletteExpanded) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = barBg.copy(alpha = 0.96f),
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .width(164.dp)
                        .fillMaxHeight(0.84f)
                        .border(1.dp, barBorder, RoundedCornerShape(16.dp))
                ) {
                    LazyColumn(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        item {
                            Text(
                                "STRUCTURAL",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = amberText,
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                        items(
                            listOf(
                                ProUmlNodeKind.CLASS,
                                ProUmlNodeKind.INTERFACE,
                                ProUmlNodeKind.ABSTRACT_CLASS,
                                ProUmlNodeKind.ENUM,
                                ProUmlNodeKind.ENTITY_TABLE,
                                ProUmlNodeKind.COMPONENT,
                                ProUmlNodeKind.NOTE
                            )
                        ) { kind ->
                            PaletteItemTile(kind = kind, isDark = isDark, onClick = { addNodeAtViewportCenter(kind) })
                        }
                        item {
                            Spacer(Modifier.height(4.dp))
                            HorizontalDivider(color = barBorder)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "BEHAVIORAL",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF10B981),
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                        items(
                            listOf(
                                ProUmlNodeKind.ACTOR,
                                ProUmlNodeKind.USE_CASE,
                                ProUmlNodeKind.SYSTEM_BOUNDARY,
                                ProUmlNodeKind.LIFELINE,
                                ProUmlNodeKind.STATE,
                                ProUmlNodeKind.DECISION,
                                ProUmlNodeKind.INITIAL,
                                ProUmlNodeKind.FINAL
                            )
                        ) { kind ->
                            PaletteItemTile(kind = kind, isDark = isDark, onClick = { addNodeAtViewportCenter(kind) })
                        }
                    }
                }
            }

            Surface(
                shape = CircleShape,
                color = barBg,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .padding(start = 6.dp)
                    .size(34.dp)
                    .border(1.dp, barBorder, CircleShape)
                    .clickable { paletteExpanded = !paletteExpanded }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        if (paletteExpanded) Icons.Default.ChevronLeft else Icons.Default.ChevronRight,
                        contentDescription = "Toggle Component Rail",
                        tint = inkPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // 4. Contextual Inspector Quick Bar (Node or Edge)
        val selNode = selectedNodeId?.let { doc.findNode(it) }
        val selEdge = selectedEdgeId?.let { doc.findEdge(it) }
        if (selNode != null || selEdge != null) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = barBg,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 18.dp, start = 16.dp, end = 16.dp)
                    .border(1.dp, barBorder, RoundedCornerShape(18.dp))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                        .horizontalScroll(rememberScrollState())
                ) {
                    if (selNode != null) {
                        Text(
                            text = selNode.title.ifBlank { selNode.kind.label },
                            color = inkPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            maxLines = 1
                        )
                        OutlinedButton(
                            onClick = { editingNode = selNode },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(14.dp), tint = amberText)
                            Spacer(Modifier.width(4.dp))
                            Text("Inspect", color = inkPrimary, fontSize = 12.sp)
                        }
                        ProUmlAccent.entries.forEach { acc ->
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(Color(acc.hex))
                                    .border(
                                        width = if (selNode.accent == acc) 2.5.dp else 0.dp,
                                        color = inkPrimary,
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        applyMutation { cur -> cur.updateNode(selNode.copy(accent = acc)) }
                                    }
                            )
                        }
                        IconButton(
                            onClick = {
                                val clone = selNode.copy(
                                    id = UUID.randomUUID().toString(),
                                    x = selNode.x + 36f,
                                    y = selNode.y + 36f,
                                    title = "${selNode.title} Copy"
                                )
                                applyMutation { cur -> cur.copy(nodes = cur.nodes + clone) }
                                selectedNodeId = clone.id
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate Node", tint = inkPrimary, modifier = Modifier.size(16.dp))
                        }
                        IconButton(
                            onClick = {
                                applyMutation { cur -> cur.removeNode(selNode.id) }
                                selectedNodeId = null
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Delete Node", tint = Color(0xFFEF4444), modifier = Modifier.size(18.dp))
                        }
                    } else if (selEdge != null) {
                        Text(
                            text = "${selEdge.relation.displayName} (${selEdge.routing.displayName})",
                            color = inkPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                        OutlinedButton(
                            onClick = {
                                val nextRel = ProUmlRelation.entries[(selEdge.relation.ordinal + 1) % ProUmlRelation.entries.size]
                                applyMutation { cur -> cur.updateEdge(selEdge.copy(relation = nextRel)) }
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text(selEdge.relation.symbol, color = amberText, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Spacer(Modifier.width(4.dp))
                            Text("Type", color = inkPrimary, fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                val nextRoute = ProUmlRouting.entries[(selEdge.routing.ordinal + 1) % ProUmlRouting.entries.size]
                                applyMutation { cur -> cur.updateEdge(selEdge.copy(routing = nextRoute)) }
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text(selEdge.routing.displayName, color = inkPrimary, fontSize = 12.sp)
                        }
                        IconButton(
                            onClick = {
                                applyMutation { cur ->
                                    cur.updateEdge(
                                        selEdge.copy(
                                            fromNodeId = selEdge.toNodeId,
                                            fromAnchor = selEdge.toAnchor,
                                            toNodeId = selEdge.fromNodeId,
                                            toAnchor = selEdge.fromAnchor,
                                            fromMultiplicity = selEdge.toMultiplicity,
                                            toMultiplicity = selEdge.fromMultiplicity
                                        )
                                    )
                                }
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.SwapHoriz, contentDescription = "Reverse Direction", tint = inkPrimary, modifier = Modifier.size(18.dp))
                        }
                        OutlinedButton(
                            onClick = { editingEdge = selEdge },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text("Details", color = amberText, fontSize = 12.sp)
                        }
                        IconButton(
                            onClick = {
                                applyMutation { cur -> cur.removeEdge(selEdge.id) }
                                selectedEdgeId = null
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Delete Edge", tint = Color(0xFFEF4444), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        } else {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = barBg.copy(alpha = 0.90f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 16.dp)
                    .border(0.5.dp, barBorder, RoundedCornerShape(12.dp))
            ) {
                Text(
                    text = "Tap node to select • Double-tap to edit • Drag amber ports to link • Pinch with 2 fingers to zoom",
                    color = inkMuted,
                    fontSize = 11.5.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }

    // 5. Title Edit Dialog
    if (isEditingTitle) {
        var titleDraft by remember(doc.title) { mutableStateOf(doc.title) }
        AlertDialog(
            onDismissRequest = { isEditingTitle = false },
            title = { Text("Diagram Title", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = titleDraft,
                    onValueChange = { titleDraft = it },
                    singleLine = true,
                    label = { Text("Title") }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        applyMutation { it.copy(title = titleDraft.trim().ifBlank { "UML Diagram" }) }
                        isEditingTitle = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = amberAccent, contentColor = Color(0xFF111827))
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { isEditingTitle = false }) { Text("Cancel") } }
        )
    }

    // 6. Node Inspector Dialog
    editingNode?.let { target ->
        var title by remember(target.id) { mutableStateOf(target.title) }
        var stereotype by remember(target.id) { mutableStateOf(target.stereotype) }
        var attrsRaw by remember(target.id) { mutableStateOf(target.attributes.joinToString("\n")) }
        var methsRaw by remember(target.id) { mutableStateOf(target.methods.joinToString("\n")) }
        var kind by remember(target.id) { mutableStateOf(target.kind) }
        var accent by remember(target.id) { mutableStateOf(target.accent) }

        AlertDialog(
            onDismissRequest = { editingNode = null },
            title = { Text("Edit ${kind.label}", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, singleLine = true, label = { Text("Name / Label") })
                    OutlinedTextField(value = stereotype, onValueChange = { stereotype = it }, singleLine = true, label = { Text("Stereotype (e.g. <<service>>)") })
                    OutlinedTextField(
                        value = attrsRaw,
                        onValueChange = { attrsRaw = it },
                        minLines = 2,
                        maxLines = 5,
                        label = { Text("Fields / Attributes (one per line)") }
                    )
                    OutlinedTextField(
                        value = methsRaw,
                        onValueChange = { methsRaw = it },
                        minLines = 2,
                        maxLines = 5,
                        label = { Text("Methods / Actions (one per line)") }
                    )
                    Text("Accent Color", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ProUmlAccent.entries.forEach { acc ->
                            FilterChip(
                                selected = accent == acc,
                                onClick = { accent = acc },
                                label = { Text(acc.label, fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Color(acc.hex).copy(alpha = 0.22f)
                                )
                            )
                        }
                    }
                    Text("Element Type", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ProUmlNodeKind.entries.forEach { k ->
                            FilterChip(
                                selected = kind == k,
                                onClick = { kind = k },
                                label = { Text(k.label, fontSize = 11.sp) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val attrs = attrsRaw.lines().map { it.trim() }.filter { it.isNotEmpty() }
                        val meths = methsRaw.lines().map { it.trim() }.filter { it.isNotEmpty() }
                        val autoHeight = max(
                            target.height,
                            76f + attrs.size * 22f + meths.size * 22f
                        )
                        applyMutation { cur ->
                            cur.updateNode(
                                target.copy(
                                    kind = kind,
                                    title = title.trim(),
                                    stereotype = stereotype.trim(),
                                    attributes = attrs,
                                    methods = meths,
                                    accent = accent,
                                    height = if (kind == target.kind) autoHeight else max(kHeightOrSelf(kind, autoHeight), 46f)
                                )
                            )
                        }
                        editingNode = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = amberAccent, contentColor = Color(0xFF111827))
                ) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { editingNode = null }) { Text("Cancel") }
            }
        )
    }

    // 7. Edge Inspector Dialog
    editingEdge?.let { edge ->
        var label by remember(edge.id) { mutableStateOf(edge.label) }
        var fromMult by remember(edge.id) { mutableStateOf(edge.fromMultiplicity) }
        var toMult by remember(edge.id) { mutableStateOf(edge.toMultiplicity) }
        var rel by remember(edge.id) { mutableStateOf(edge.relation) }
        var route by remember(edge.id) { mutableStateOf(edge.routing) }

        AlertDialog(
            onDismissRequest = { editingEdge = null },
            title = { Text("Relationship Connector", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    OutlinedTextField(value = label, onValueChange = { label = it }, singleLine = true, label = { Text("Connector Label") })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = fromMult,
                            onValueChange = { fromMult = it },
                            singleLine = true,
                            label = { Text("From (1, 0..*)") },
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = toMult,
                            onValueChange = { toMult = it },
                            singleLine = true,
                            label = { Text("To (1, *)") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text("Relationship Semantics", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ProUmlRelation.entries.forEach { r ->
                            FilterChip(
                                selected = rel == r,
                                onClick = { rel = r },
                                label = { Text("${r.symbol} ${r.displayName}", fontSize = 11.sp) }
                            )
                        }
                    }
                    Text("Line Routing", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ProUmlRouting.entries.forEach { rt ->
                            FilterChip(
                                selected = route == rt,
                                onClick = { route = rt },
                                label = { Text(rt.displayName, fontSize = 11.sp) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        applyMutation { cur ->
                            cur.updateEdge(
                                edge.copy(
                                    label = label.trim(),
                                    fromMultiplicity = fromMult.trim(),
                                    toMultiplicity = toMult.trim(),
                                    relation = rel,
                                    routing = route
                                )
                            )
                        }
                        editingEdge = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = amberAccent, contentColor = Color(0xFF111827))
                ) { Text("Save Connector") }
            },
            dismissButton = {
                TextButton(onClick = { editingEdge = null }) { Text("Cancel") }
            }
        )
    }
}

private fun kHeightOrSelf(kind: ProUmlNodeKind, computed: Float): Float {
    return if (kind == ProUmlNodeKind.INITIAL || kind == ProUmlNodeKind.FINAL) kind.defaultH else computed
}

@Composable
private fun PaletteItemTile(
    kind: ProUmlNodeKind,
    isDark: Boolean,
    onClick: () -> Unit
) {
    val bg = if (isDark) Color(0xFF232834) else Color(0xFFF6F3EC)
    val ink = if (isDark) Color(0xFFF3F4F6) else Color(0xFF181B22)
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bg,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Text(
            text = "+ ${kind.label}",
            color = ink,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
        )
    }
}
