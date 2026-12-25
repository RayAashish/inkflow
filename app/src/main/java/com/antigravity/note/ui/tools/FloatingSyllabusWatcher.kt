package com.antigravity.note.ui.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Minimize
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush as ComposeBrush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class SyllabusSourceType { PDF, IMAGES, TEXT }

private sealed class PendingSyllabusConfirm {
    data object ReplacePdf : PendingSyllabusConfirm()
    data object ReplaceImages : PendingSyllabusConfirm()
    data object EditOrReplaceText : PendingSyllabusConfirm()
    data object ImportTextFile : PendingSyllabusConfirm()
    data object RemoveSyllabus : PendingSyllabusConfirm()
    data object ClearPageHighlights : PendingSyllabusConfirm()
}

private val SYLLABUS_HIGHLIGHT_SWATCHES = listOf(
    "#FDE047" to Color(0xFFFDE047), // Yellow
    "#86EFAC" to Color(0xFF86EFAC), // Green
    "#67E8F9" to Color(0xFF67E8F9), // Cyan
    "#F9A8D4" to Color(0xFFF9A8D4), // Pink
    "#FDBA74" to Color(0xFFFDBA74)  // Orange
)

private val SYLLABUS_WIDTH_PRESETS = listOf(
    "S" to 0.020f,
    "M" to 0.032f,
    "L" to 0.048f
)

private val PageLoftEase = CubicBezierEasing(0.18f, 0.72f, 0.25f, 1.0f)

/**
 * Floating, draggable, resizable & minimizable Syllabus Watcher upgraded with:
 * - PageLoft-exact page-curl physics (interactive drag curl, tilt, dual drop shadows,
 *   warm underside paper flap, crease specular highlight, flick velocity commit)
 * - Smooth animated curl on `<` / `>` page buttons
 * - Normalized per-page freehand highlighting (PDF & Images) + per-line checklist highlighting
 * - Complete per-notebook isolation (each notebook remembers its own syllabus, page, & highlights)
 * - Confirmation dialog before removing or replacing any syllabus with saved highlights/state
 * - Persistent Opacity slider, S/M/L + corner resize grip, minimize pill, and Page 1 jump
 */
@Composable
fun FloatingSyllabusWatcher(
    notebookId: String,
    notebookTitle: String,
    isDarkMode: Boolean,
    onJumpToNotebookFirstPage: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val safeKey = remember(notebookId) { sanitizeSyllabusNotebookKey(notebookId) }
    val syllabusDir = remember(safeKey) {
        File(context.filesDir, "syllabus/$safeKey").apply { mkdirs() }
    }
    val prefs = remember { context.getSharedPreferences("inkflow_syllabus_prefs", Context.MODE_PRIVATE) }

    // Floating window geometry
    var isMinimized by remember { mutableStateOf(false) }
    var offsetX by remember { mutableFloatStateOf(420f) }
    var offsetY by remember { mutableFloatStateOf(120f) }
    var widthDp by remember { mutableFloatStateOf(360f) }
    var heightDp by remember { mutableFloatStateOf(480f) }
    var opacity by remember { mutableFloatStateOf(prefs.getFloat("opacity_global", 0.96f).coerceIn(0.45f, 1f)) }

    // Per-notebook syllabus state
    var sourceType by remember(notebookId) {
        val raw = prefs.getString("src_$safeKey", null) ?: prefs.getString("src_$notebookId", null)
        mutableStateOf(raw?.let { runCatching { SyllabusSourceType.valueOf(it) }.getOrNull() })
    }
    var pageIdx by remember(notebookId) {
        mutableIntStateOf(prefs.getInt("lastPage_$safeKey", 0).coerceAtLeast(0))
    }
    var pageCount by remember(notebookId) { mutableIntStateOf(0) }
    var contentRevision by remember(notebookId) { mutableIntStateOf(0) }

    // Pre-cached page triple for seamless real-underneath-page curl
    var prevBitmap by remember(notebookId) { mutableStateOf<Bitmap?>(null) }
    var currentBitmap by remember(notebookId) { mutableStateOf<Bitmap?>(null) }
    var nextBitmap by remember(notebookId) { mutableStateOf<Bitmap?>(null) }

    // Zoom & pan state
    var zoom by remember(notebookId) { mutableFloatStateOf(1f) }
    var panX by remember(notebookId) { mutableFloatStateOf(0f) }
    var panY by remember(notebookId) { mutableFloatStateOf(0f) }
    var viewportSize by remember { mutableStateOf(IntSize(1, 1)) }

    // PageLoft curl animation state
    var curlDirection by remember(notebookId) { mutableStateOf(SyllabusCurlDirection.NONE) }
    var curlProgress by remember(notebookId) { mutableFloatStateOf(0f) }
    var curlTouchY by remember(notebookId) { mutableFloatStateOf(200f) }
    var isCurlAnimating by remember(notebookId) { mutableStateOf(false) }
    val curlAnimatable = remember(notebookId) { Animatable(0f) }

    // Highlight tool state (per-notebook persisted!)
    var isHighlightMode by remember { mutableStateOf(false) }
    var activeHighlightHex by remember { mutableStateOf(SYLLABUS_HIGHLIGHT_SWATCHES.first().first) }
    var activeWidthFraction by remember { mutableFloatStateOf(SYLLABUS_WIDTH_PRESETS[1].second) }
    var allHighlights by remember(notebookId) {
        val f = File(syllabusDir, "highlights.dat")
        mutableStateOf(if (f.exists()) SyllabusHighlightCodec.decode(f.readText()) else emptyList())
    }
    var liveHighlightPoints by remember(notebookId) { mutableStateOf<List<SyllabusHighlightPoint>>(emptyList()) }

    // Text/checklist syllabus state
    var checklistLines by remember(notebookId) {
        val txtFile = File(syllabusDir, "syllabus.txt")
        mutableStateOf(if (txtFile.exists()) txtFile.readLines().filter { it.isNotBlank() } else emptyList())
    }
    var checkedSet by remember(notebookId) {
        val raw = prefs.getStringSet("checked_$safeKey", null)
            ?: prefs.getStringSet("checked_$notebookId", emptySet())
        mutableStateOf(raw?.toSet() ?: emptySet())
    }
    var textHighlights by remember(notebookId) {
        val f = File(syllabusDir, "text_highlights.dat")
        mutableStateOf(if (f.exists()) SyllabusHighlightCodec.decodeTextHighlights(f.readText()) else emptyMap())
    }

    // Dialog states
    var showTextEditor by remember { mutableStateOf(false) }
    var draftText by remember { mutableStateOf("") }
    var pendingConfirm by remember { mutableStateOf<PendingSyllabusConfirm?>(null) }

    fun loadImageFiles(): List<File> =
        syllabusDir.listFiles { f -> f.isFile && f.name.startsWith("img_") }?.sortedBy { it.name } ?: emptyList()

    fun persistHighlights(next: List<SyllabusHighlightStroke>) {
        allHighlights = next
        scope.launch(Dispatchers.IO) {
            runCatching { File(syllabusDir, "highlights.dat").writeText(SyllabusHighlightCodec.encode(next)) }
        }
    }

    fun persistTextHighlights(next: Map<String, String>) {
        textHighlights = next
        scope.launch(Dispatchers.IO) {
            runCatching { File(syllabusDir, "text_highlights.dat").writeText(SyllabusHighlightCodec.encodeTextHighlights(next)) }
        }
    }

    fun persistPageIndex(idx: Int) {
        pageIdx = idx
        prefs.edit().putInt("lastPage_$safeKey", idx).apply()
    }

    fun clearSyllabusData(deleteFiles: Boolean) {
        if (deleteFiles) {
            File(syllabusDir, "syllabus.pdf").delete()
            loadImageFiles().forEach { it.delete() }
            File(syllabusDir, "syllabus.txt").delete()
        }
        File(syllabusDir, "highlights.dat").delete()
        File(syllabusDir, "text_highlights.dat").delete()
        allHighlights = emptyList()
        liveHighlightPoints = emptyList()
        textHighlights = emptyMap()
        checkedSet = emptySet()
        zoom = 1f; panX = 0f; panY = 0f
        curlDirection = SyllabusCurlDirection.NONE
        curlProgress = 0f
        prefs.edit()
            .remove("checked_$safeKey")
            .remove("checked_$notebookId")
            .putInt("lastPage_$safeKey", 0)
            .apply()
        if (deleteFiles) {
            checklistLines = emptyList()
            prevBitmap = null; currentBitmap = null; nextBitmap = null
            pageCount = 0; pageIdx = 0
            sourceType = null
            prefs.edit().remove("src_$safeKey").remove("src_$notebookId").apply()
        }
    }

    // Smooth PageLoft curl transition helper (used by both finger release & `<`/`>` arrows)
    fun runCurlAnimation(direction: SyllabusCurlDirection, commit: Boolean, startP: Float, touchY: Float) {
        if (direction == SyllabusCurlDirection.NONE || isCurlAnimating) return
        val targetIdx = if (direction == SyllabusCurlDirection.FORWARD) pageIdx + 1 else pageIdx - 1
        if (commit && targetIdx !in 0 until pageCount) return

        isCurlAnimating = true
        curlDirection = direction
        curlTouchY = touchY
        val targetP = if (commit) 1f else 0f
        val duration = PageLoftCurlPhysics.computeAnimationDurationMs(startP, commit)

        scope.launch {
            try {
                curlAnimatable.snapTo(startP.coerceIn(0f, 1f))
                curlAnimatable.animateTo(
                    targetValue = targetP,
                    animationSpec = tween(durationMillis = duration, easing = PageLoftEase)
                ) {
                    curlProgress = value
                }
                if (commit) {
                    zoom = 1f; panX = 0f; panY = 0f
                    persistPageIndex(targetIdx)
                }
            } finally {
                curlDirection = SyllabusCurlDirection.NONE
                curlProgress = 0f
                isCurlAnimating = false
            }
        }
    }

    // Render active page + adjacent neighbor pages on IO for real-page PageLoft curl
    LaunchedEffect(notebookId, sourceType, pageIdx, contentRevision) {
        when (sourceType) {
            SyllabusSourceType.PDF -> {
                val pdfFile = File(syllabusDir, "syllabus.pdf")
                if (!pdfFile.exists()) {
                    prevBitmap = null; currentBitmap = null; nextBitmap = null; pageCount = 0
                    return@LaunchedEffect
                }
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                            PdfRenderer(pfd).use { renderer ->
                                val total = renderer.pageCount
                                if (total <= 0) return@runCatching Triple(0, null, null to null)
                                val safe = pageIdx.coerceIn(0, total - 1)
                                fun renderAt(index: Int, targetW: Int): Bitmap? {
                                    if (index !in 0 until total) return null
                                    return renderer.openPage(index).use { p ->
                                        val h = (targetW * p.height.toFloat() / p.width.toFloat()).roundToInt().coerceAtLeast(1)
                                        Bitmap.createBitmap(targetW, h, Bitmap.Config.ARGB_8888).apply {
                                            eraseColor(android.graphics.Color.WHITE)
                                            p.render(this, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                        }
                                    }
                                }
                                val cur = renderAt(safe, 1080)
                                val prev = renderAt(safe - 1, 900)
                                val next = renderAt(safe + 1, 900)
                                Triple(total, cur, prev to next)
                            }
                        }
                    }.getOrNull()
                }
                if (result != null) {
                    pageCount = result.first
                    if (pageIdx >= pageCount && pageCount > 0) persistPageIndex(pageCount - 1)
                    currentBitmap = result.second
                    prevBitmap = result.third.first
                    nextBitmap = result.third.second
                }
            }
            SyllabusSourceType.IMAGES -> {
                val files = loadImageFiles()
                pageCount = files.size
                if (files.isEmpty()) {
                    prevBitmap = null; currentBitmap = null; nextBitmap = null
                    return@LaunchedEffect
                }
                val safe = pageIdx.coerceIn(0, files.lastIndex)
                if (safe != pageIdx) persistPageIndex(safe)
                val (prev, cur, next) = withContext(Dispatchers.IO) {
                    fun decodeScaled(index: Int, maxDim: Int): Bitmap? {
                        val f = files.getOrNull(index) ?: return null
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(f.absolutePath, bounds)
                        var sample = 1
                        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxDim) sample *= 2
                        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                        return BitmapFactory.decodeFile(f.absolutePath, opts)
                    }
                    Triple(decodeScaled(safe - 1, 1024), decodeScaled(safe, 1280), decodeScaled(safe + 1, 1024))
                }
                prevBitmap = prev
                currentBitmap = cur
                nextBitmap = next
            }
            else -> {
                prevBitmap = null; currentBitmap = null; nextBitmap = null; pageCount = 0
            }
        }
    }

    // Activity result launchers
    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            clearSyllabusData(deleteFiles = true)
            val dest = File(syllabusDir, "syllabus.pdf")
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
            prefs.edit().putString("src_$safeKey", SyllabusSourceType.PDF.name).apply()
            sourceType = SyllabusSourceType.PDF
            persistPageIndex(0)
            contentRevision++
            Toast.makeText(context, "Syllabus PDF pinned to \"$notebookTitle\"!", Toast.LENGTH_SHORT).show()
        }.onFailure {
            Toast.makeText(context, "Could not load PDF: ${it.message}", Toast.LENGTH_SHORT).show()
        }
    }

    val imgPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        runCatching {
            clearSyllabusData(deleteFiles = true)
            uris.forEachIndexed { idx, uri ->
                val dest = File(syllabusDir, "img_${"%03d".format(idx)}.bin")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                }
            }
            prefs.edit().putString("src_$safeKey", SyllabusSourceType.IMAGES.name).apply()
            sourceType = SyllabusSourceType.IMAGES
            persistPageIndex(0)
            contentRevision++
            Toast.makeText(context, "${uris.size} syllabus image(s) pinned!", Toast.LENGTH_SHORT).show()
        }.onFailure {
            Toast.makeText(context, "Could not load images: ${it.message}", Toast.LENGTH_SHORT).show()
        }
    }

    val textFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val txt = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
            clearSyllabusData(deleteFiles = true)
            File(syllabusDir, "syllabus.txt").writeText(txt)
            checklistLines = txt.lines().filter { it.isNotBlank() }
            prefs.edit().putString("src_$safeKey", SyllabusSourceType.TEXT.name).apply()
            sourceType = SyllabusSourceType.TEXT
            contentRevision++
            Toast.makeText(context, "Syllabus checklist loaded!", Toast.LENGTH_SHORT).show()
        }
    }

    fun requestAction(action: PendingSyllabusConfirm) {
        val hasExisting = sourceType != null || allHighlights.isNotEmpty() || checklistLines.isNotEmpty()
        if (!hasExisting) {
            when (action) {
                PendingSyllabusConfirm.ReplacePdf -> pdfPicker.launch(arrayOf("application/pdf"))
                PendingSyllabusConfirm.ReplaceImages -> imgPicker.launch(arrayOf("image/*"))
                PendingSyllabusConfirm.EditOrReplaceText -> {
                    draftText = checklistLines.joinToString("\n")
                    showTextEditor = true
                }
                PendingSyllabusConfirm.ImportTextFile -> textFilePicker.launch(arrayOf("text/*"))
                PendingSyllabusConfirm.RemoveSyllabus, PendingSyllabusConfirm.ClearPageHighlights -> Unit
            }
        } else {
            pendingConfirm = action
        }
    }

    val currentPageHighlights = remember(allHighlights, pageIdx) {
        allHighlights.filter { it.pageIndex == pageIdx }
    }
    val totalHighlightedPages = remember(allHighlights) {
        allHighlights.map { it.pageIndex }.distinct().size
    }

    val surfaceBg = if (isDarkMode) Color(0xFF111B24) else Color(0xFFFFFCF7)
    val headerBg = if (isDarkMode) Color(0xFF1A2936) else Color(0xFFF3ECE0)
    val deskBg = if (isDarkMode) Color(0xFF0A121A) else Color(0xFFE7DFD3)
    val flapPaperColor = if (isDarkMode) Color(0xFF1E2638) else Color(0xFFFDFBF7)
    val accent = if (isDarkMode) Color(0xFF34D399) else Color(0xFF0E6F56)
    val highlightAccent = Color(0xFFF59E0B)
    val textPrimary = if (isDarkMode) Color(0xFFF1F5F9) else Color(0xFF0F172A)
    val textMuted = if (isDarkMode) Color(0xFF94A3B8) else Color(0xFF64748B)

    Box(modifier = modifier.offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }) {
        if (isMinimized) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = surfaceBg,
                border = BorderStroke(1.2.dp, accent.copy(alpha = 0.7f)),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .pointerInput(Unit) {
                        detectDragGestures { change, drag ->
                            change.consume(); offsetX += drag.x; offsetY += drag.y
                        }
                    }
                    .clickable { isMinimized = false }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.MenuBook, contentDescription = null, tint = accent, modifier = Modifier.size(17.dp))
                    Text("Syllabus", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                    if (allHighlights.isNotEmpty() || textHighlights.isNotEmpty()) {
                        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(highlightAccent))
                    }
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = textMuted, modifier = Modifier.size(15.dp).clickable { onClose() })
                }
            }
        } else {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = surfaceBg,
                border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
                modifier = Modifier
                    .width(widthDp.dp)
                    .height(heightDp.dp)
                    .alpha(opacity)
                    .shadow(16.dp, RoundedCornerShape(18.dp))
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // 1. Draggable Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(headerBg)
                            .pointerInput(Unit) {
                                detectDragGestures { change, drag ->
                                    change.consume(); offsetX += drag.x; offsetY += drag.y
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.DragHandle, contentDescription = null, tint = textMuted, modifier = Modifier.size(15.dp))
                            Icon(Icons.Default.MenuBook, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                            Text(
                                "Syllabus · $notebookTitle",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            listOf("S" to (290f to 390f), "M" to (370f to 490f), "L" to (480f to 610f)).forEach { (lbl, dims) ->
                                Text(
                                    lbl,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (abs(widthDp - dims.first) < 15f) accent else textMuted,
                                    modifier = Modifier
                                        .clickable { widthDp = dims.first; heightDp = dims.second }
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                            if (sourceType != null) {
                                IconButton(
                                    onClick = { requestAction(PendingSyllabusConfirm.RemoveSyllabus) },
                                    modifier = Modifier.size(25.dp)
                                ) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Remove syllabus", tint = Color(0xFFEF4444), modifier = Modifier.size(15.dp))
                                }
                            }
                            IconButton(onClick = { isMinimized = true }, modifier = Modifier.size(25.dp)) {
                                Icon(Icons.Default.Minimize, contentDescription = "Minimize", tint = textMuted, modifier = Modifier.size(15.dp))
                            }
                            IconButton(onClick = onClose, modifier = Modifier.size(25.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Close", tint = textMuted, modifier = Modifier.size(15.dp))
                            }
                        }
                    }

                    // 2. Source & Mode Toolbar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        SmallSourceChip(Icons.Default.PictureAsPdf, "PDF", accent) {
                            requestAction(PendingSyllabusConfirm.ReplacePdf)
                        }
                        SmallSourceChip(Icons.Default.Image, "Img", accent) {
                            requestAction(PendingSyllabusConfirm.ReplaceImages)
                        }
                        SmallSourceChip(Icons.Default.NoteAdd, "Text", accent) {
                            requestAction(PendingSyllabusConfirm.EditOrReplaceText)
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        if (sourceType != null && currentBitmap != null) {
                            Surface(
                                shape = RoundedCornerShape(7.dp),
                                color = if (isHighlightMode) highlightAccent.copy(alpha = 0.24f) else textMuted.copy(alpha = 0.14f),
                                border = if (isHighlightMode) BorderStroke(1.dp, highlightAccent) else null,
                                modifier = Modifier.clickable { isHighlightMode = !isHighlightMode }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isHighlightMode) Icons.Default.Brush else Icons.Default.TouchApp,
                                        contentDescription = "Toggle highlight",
                                        tint = if (isHighlightMode) highlightAccent else textMuted,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        if (isHighlightMode) "Highlight" else "Curl",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isHighlightMode) highlightAccent else textPrimary
                                    )
                                }
                            }
                        }
                        Text(
                            "P.1",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = accent,
                            modifier = Modifier
                                .clickable { onJumpToNotebookFirstPage() }
                                .padding(horizontal = 4.dp)
                        )
                    }

                    // 3. Highlighter Controls Row (visible in Highlight mode on PDF / Images)
                    if (isHighlightMode && currentBitmap != null && sourceType != SyllabusSourceType.TEXT) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(headerBg.copy(alpha = 0.65f))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SYLLABUS_HIGHLIGHT_SWATCHES.forEach { (hex, col) ->
                                val selected = activeHighlightHex == hex
                                Box(
                                    modifier = Modifier
                                        .size(if (selected) 20.dp else 16.dp)
                                        .clip(CircleShape)
                                        .background(col)
                                        .border(
                                            width = if (selected) 2.dp else 0.8.dp,
                                            color = if (selected) textPrimary else Color.Black.copy(alpha = 0.25f),
                                            shape = CircleShape
                                        )
                                        .clickable { activeHighlightHex = hex }
                                )
                            }
                            Spacer(modifier = Modifier.width(2.dp))
                            SYLLABUS_WIDTH_PRESETS.forEach { (lbl, wFrac) ->
                                Text(
                                    lbl,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (abs(activeWidthFraction - wFrac) < 0.004f) highlightAccent else textMuted,
                                    modifier = Modifier
                                        .clickable { activeWidthFraction = wFrac }
                                        .padding(horizontal = 3.dp)
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                            Icon(
                                Icons.Default.Undo,
                                contentDescription = "Undo highlight",
                                tint = if (currentPageHighlights.isNotEmpty()) textPrimary else textMuted.copy(alpha = 0.4f),
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable(enabled = currentPageHighlights.isNotEmpty()) {
                                        val lastIdx = allHighlights.indexOfLast { it.pageIndex == pageIdx }
                                        if (lastIdx >= 0) {
                                            persistHighlights(allHighlights.toMutableList().also { it.removeAt(lastIdx) })
                                        }
                                    }
                            )
                            Text(
                                "Clear",
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (currentPageHighlights.isNotEmpty()) Color(0xFFEF4444) else textMuted.copy(alpha = 0.4f),
                                modifier = Modifier
                                    .clickable(enabled = currentPageHighlights.isNotEmpty()) {
                                        pendingConfirm = PendingSyllabusConfirm.ClearPageHighlights
                                    }
                                    .padding(horizontal = 2.dp)
                            )
                        }
                    }

                    // 4. Main Viewer Surface (PageLoft Curl + Highlighting / Checklist)
                    Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp)) {
                        when {
                            sourceType == SyllabusSourceType.TEXT && checklistLines.isNotEmpty() -> {
                                val doneCount = checklistLines.count { it in checkedSet }
                                Column(modifier = Modifier.fillMaxSize()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("$doneCount / ${checklistLines.size} topics completed", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = accent)
                                        Text("Tap dot to highlight", fontSize = 9.5.sp, color = textMuted)
                                    }
                                    LinearProgressIndicator(
                                        progress = { doneCount.toFloat() / checklistLines.size.coerceAtLeast(1) },
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                                        checklistLines.forEach { line ->
                                            val isDone = line in checkedSet
                                            val hlHex = textHighlights[line]
                                            val hlColor = hlHex?.let {
                                                runCatching { Color(android.graphics.Color.parseColor(it)).copy(alpha = 0.36f) }.getOrNull()
                                            }
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(hlColor ?: Color.Transparent)
                                                    .clickable {
                                                        val next = checkedSet.toMutableSet()
                                                        if (!next.add(line)) next.remove(line)
                                                        checkedSet = next
                                                        prefs.edit().putStringSet("checked_$safeKey", next).apply()
                                                    }
                                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Checkbox(checked = isDone, onCheckedChange = null, modifier = Modifier.size(20.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = line,
                                                    fontSize = 12.sp,
                                                    color = if (isDone) textMuted else textPrimary,
                                                    textDecoration = if (isDone) TextDecoration.LineThrough else TextDecoration.None,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .padding(start = 6.dp)
                                                        .size(14.dp)
                                                        .clip(CircleShape)
                                                        .background(
                                                            hlHex?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() }
                                                                ?: textMuted.copy(alpha = 0.25f)
                                                        )
                                                        .border(0.8.dp, textMuted.copy(alpha = 0.4f), CircleShape)
                                                        .clickable {
                                                            val cycle = listOf(null) + SYLLABUS_HIGHLIGHT_SWATCHES.map { it.first }
                                                            val nextIdx = (cycle.indexOf(hlHex) + 1) % cycle.size
                                                            val nextHex = cycle[nextIdx]
                                                            val updated = textHighlights.toMutableMap()
                                                            if (nextHex == null) updated.remove(line) else updated[line] = nextHex
                                                            persistTextHighlights(updated)
                                                        }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            currentBitmap != null -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(deskBg)
                                        .onSizeChanged { viewportSize = it }
                                        .pointerInput(notebookId, isHighlightMode, zoom, pageIdx, pageCount, isCurlAnimating) {
                                            if (isHighlightMode) {
                                                // Freehand normalized highlight drawing directly over PDF/Image page
                                                awaitPointerEventScope {
                                                    while (true) {
                                                        val down = awaitPointerEvent().changes.firstOrNull { it.pressed } ?: continue
                                                        val bmp = currentBitmap ?: continue
                                                        val fit = PageLoftCurlPhysics.computePageFitRect(
                                                            viewportSize.width.toFloat(),
                                                            viewportSize.height.toFloat(),
                                                            bmp.width.toFloat(),
                                                            bmp.height.toFloat()
                                                        )
                                                        fun toNorm(pos: Offset): SyllabusHighlightPoint {
                                                            val cx = viewportSize.width * 0.5f
                                                            val cy = viewportSize.height * 0.5f
                                                            val worldX = (pos.x - cx - panX) / zoom + cx
                                                            val worldY = (pos.y - cy - panY) / zoom + cy
                                                            return SyllabusHighlightPoint(
                                                                x = ((worldX - fit.left) / fit.width).coerceIn(0f, 1f),
                                                                y = ((worldY - fit.top) / fit.height).coerceIn(0f, 1f)
                                                            )
                                                        }
                                                        val strokePts = mutableListOf(toNorm(down.position))
                                                        liveHighlightPoints = strokePts.toList()
                                                        down.consume()
                                                        val pid = down.id
                                                        while (true) {
                                                            val event = awaitPointerEvent()
                                                            val ch = event.changes.firstOrNull { it.id == pid } ?: break
                                                            if (!ch.pressed) {
                                                                ch.consume()
                                                                break
                                                            }
                                                            val pt = toNorm(ch.position)
                                                            val last = strokePts.last()
                                                            if (abs(pt.x - last.x) > 0.002f || abs(pt.y - last.y) > 0.002f) {
                                                                strokePts.add(pt)
                                                                liveHighlightPoints = strokePts.toList()
                                                            }
                                                            ch.consume()
                                                        }
                                                        if (strokePts.size >= 2) {
                                                            persistHighlights(
                                                                allHighlights + SyllabusHighlightStroke(
                                                                    pageIndex = pageIdx,
                                                                    colorHex = activeHighlightHex,
                                                                    widthFraction = activeWidthFraction,
                                                                    points = strokePts.toList()
                                                                )
                                                            )
                                                        }
                                                        liveHighlightPoints = emptyList()
                                                    }
                                                }
                                            }
                                        }
                                        .pointerInput(notebookId, isHighlightMode, pageIdx, pageCount, isCurlAnimating) {
                                            if (!isHighlightMode) {
                                                detectTapGestures(
                                                    onDoubleTap = {
                                                        if (zoom > 1.15f) {
                                                            zoom = 1f; panX = 0f; panY = 0f
                                                        } else {
                                                            zoom = 2.0f
                                                        }
                                                    }
                                                )
                                            }
                                        }
                                        .pointerInput(notebookId, isHighlightMode, pageIdx, pageCount, isCurlAnimating) {
                                            if (!isHighlightMode) {
                                                // Unified PageLoft gesture arbiter: 2-finger pinch zoom,
                                                // 1-finger pan when zoomed, or 1-finger interactive page curl.
                                                awaitPointerEventScope {
                                                    while (true) {
                                                        val downEvent = awaitPointerEvent()
                                                        val down = downEvent.changes.firstOrNull { it.pressed } ?: continue
                                                        val startPos = down.position
                                                        val tracker = VelocityTracker()
                                                        tracker.addPosition(down.uptimeMillis, startPos)
                                                        var activeDir = SyllabusCurlDirection.NONE
                                                        var draggingCurl = false
                                                        var prevCentroid = down.position
                                                        var prevSpan = 0f
                                                        var inPinch = false
                                                        val touchSlop = viewConfiguration.touchSlop

                                                        while (true) {
                                                            val ev = awaitPointerEvent()
                                                            val pressed = ev.changes.filter { it.pressed }
                                                            if (pressed.isEmpty()) {
                                                                if (draggingCurl) {
                                                                    val vx = tracker.calculateVelocity().x
                                                                    val commit = PageLoftCurlPhysics.shouldCommitCurl(curlProgress, vx, activeDir)
                                                                    runCurlAnimation(activeDir, commit = commit, startP = curlProgress, touchY = curlTouchY)
                                                                }
                                                                break
                                                            }
                                                            if (pressed.size >= 2) {
                                                                if (draggingCurl) {
                                                                    draggingCurl = false
                                                                    runCurlAnimation(activeDir, commit = false, startP = curlProgress, touchY = curlTouchY)
                                                                }
                                                                val p0 = pressed[0].position
                                                                val p1 = pressed[1].position
                                                                val centroid = Offset((p0.x + p1.x) * 0.5f, (p0.y + p1.y) * 0.5f)
                                                                val span = kotlin.math.hypot(p1.x - p0.x, p1.y - p0.y).coerceAtLeast(1f)
                                                                if (inPinch && prevSpan > 1f) {
                                                                    val zoomChange = span / prevSpan
                                                                    val nextZ = (zoom * zoomChange).coerceIn(1f, 3.2f)
                                                                    val panDelta = centroid - prevCentroid
                                                                    zoom = nextZ
                                                                    val (cx, cy) = PageLoftCurlPhysics.clampZoomPan(
                                                                        panX + panDelta.x,
                                                                        panY + panDelta.y,
                                                                        nextZ,
                                                                        viewportSize.width.toFloat(),
                                                                        viewportSize.height.toFloat()
                                                                    )
                                                                    panX = cx; panY = cy
                                                                }
                                                                inPinch = true
                                                                prevCentroid = centroid
                                                                prevSpan = span
                                                                pressed.forEach { it.consume() }
                                                                continue
                                                            }
                                                            if (inPinch) {
                                                                continue
                                                            }
                                                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                                            tracker.addPosition(ch.uptimeMillis, ch.position)
                                                            val dx = ch.position.x - startPos.x
                                                            val dy = ch.position.y - startPos.y
                                                            val dist = kotlin.math.hypot(dx, dy)

                                                            if (zoom > 1.08f) {
                                                                val delta = ch.position - ch.previousPosition
                                                                val (cx, cy) = PageLoftCurlPhysics.clampZoomPan(
                                                                    panX + delta.x,
                                                                    panY + delta.y,
                                                                    zoom,
                                                                    viewportSize.width.toFloat(),
                                                                    viewportSize.height.toFloat()
                                                                )
                                                                panX = cx; panY = cy
                                                                ch.consume()
                                                            } else if (pageCount > 1 && !isCurlAnimating) {
                                                                if (!draggingCurl && dist > touchSlop && PageLoftCurlPhysics.isHorizontalCurlGesture(dx, dy)) {
                                                                    activeDir = when {
                                                                        dx < 0 && pageIdx < pageCount - 1 -> SyllabusCurlDirection.FORWARD
                                                                        dx > 0 && pageIdx > 0 -> SyllabusCurlDirection.BACKWARD
                                                                        else -> SyllabusCurlDirection.NONE
                                                                    }
                                                                    if (activeDir != SyllabusCurlDirection.NONE) {
                                                                        draggingCurl = true
                                                                        curlDirection = activeDir
                                                                    }
                                                                }
                                                                if (draggingCurl) {
                                                                    ch.consume()
                                                                    val bmp = currentBitmap
                                                                    val pw = if (bmp != null) {
                                                                        PageLoftCurlPhysics.computePageFitRect(
                                                                            viewportSize.width.toFloat(),
                                                                            viewportSize.height.toFloat(),
                                                                            bmp.width.toFloat(),
                                                                            bmp.height.toFloat()
                                                                        ).width
                                                                    } else viewportSize.width.toFloat()
                                                                    curlTouchY = ch.position.y
                                                                    curlProgress = PageLoftCurlPhysics.computeDragProgress(dx, pw, activeDir)
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                ) {
                                    // GPU-accelerated PageLoft page-curl + highlight renderer
                                    Canvas(modifier = Modifier.fillMaxSize()) {
                                        val curBmp = currentBitmap ?: return@Canvas
                                        val fit = PageLoftCurlPhysics.computePageFitRect(
                                            size.width, size.height,
                                            curBmp.width.toFloat(), curBmp.height.toFloat()
                                        )
                                        withTransform({
                                            translate(left = panX, top = panY)
                                            scale(
                                                scaleX = zoom,
                                                scaleY = zoom,
                                                pivot = Offset(size.width * 0.5f, size.height * 0.5f)
                                            )
                                        }) {
                                            if (curlDirection != SyllabusCurlDirection.NONE && curlProgress > 0.001f) {
                                                drawPageLoftCurl(
                                                    fit = fit,
                                                    direction = curlDirection,
                                                    progress = curlProgress,
                                                    touchY = (curlTouchY - fit.top).coerceIn(0f, fit.height),
                                                    currentBmp = curBmp,
                                                    prevBmp = prevBitmap,
                                                    nextBmp = nextBitmap,
                                                    currentPageIndex = pageIdx,
                                                    allHighlights = allHighlights,
                                                    flapPaperColor = flapPaperColor
                                                )
                                            } else {
                                                drawSyllabusPageWithHighlights(
                                                    bmp = curBmp,
                                                    fit = fit,
                                                    highlights = currentPageHighlights,
                                                    livePoints = liveHighlightPoints,
                                                    liveColorHex = activeHighlightHex,
                                                    liveWidthFraction = activeWidthFraction
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            else -> {
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(Icons.Default.MenuBook, contentDescription = null, tint = textMuted, modifier = Modifier.size(34.dp))
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text("Attach a PDF, images, or checklist", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = textPrimary)
                                    Text("Each notebook remembers its own syllabus & highlights.", fontSize = 10.5.sp, color = textMuted)
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        "Import .txt / .md file",
                                        fontSize = 11.sp,
                                        color = accent,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.clickable { requestAction(PendingSyllabusConfirm.ImportTextFile) }
                                    )
                                }
                            }
                        }
                    }

                    // 5. Footer: Page Navigation (with smooth curl!) + Always-available Opacity + Corner Resize Grip
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (pageCount > 1 && sourceType != SyllabusSourceType.TEXT) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        if (pageIdx > 0 && !isCurlAnimating) {
                                            runCurlAnimation(SyllabusCurlDirection.BACKWARD, commit = true, startP = 0f, touchY = viewportSize.height * 0.65f)
                                        }
                                    },
                                    enabled = pageIdx > 0 && !isCurlAnimating,
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(Icons.Default.ChevronLeft, contentDescription = "Previous page", tint = textPrimary, modifier = Modifier.size(18.dp))
                                }
                                Text("${pageIdx + 1}/$pageCount", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                                IconButton(
                                    onClick = {
                                        if (pageIdx < pageCount - 1 && !isCurlAnimating) {
                                            runCurlAnimation(SyllabusCurlDirection.FORWARD, commit = true, startP = 0f, touchY = viewportSize.height * 0.65f)
                                        }
                                    },
                                    enabled = pageIdx < pageCount - 1 && !isCurlAnimating,
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(Icons.Default.ChevronRight, contentDescription = "Next page", tint = textPrimary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Opacity", fontSize = 9.5.sp, color = textMuted)
                            Slider(
                                value = opacity,
                                onValueChange = {
                                    opacity = it
                                    prefs.edit().putFloat("opacity_global", it).apply()
                                },
                                valueRange = 0.45f..1.0f,
                                modifier = Modifier.weight(1f).height(18.dp)
                            )
                        }

                        Icon(
                            imageVector = Icons.Default.OpenInFull,
                            contentDescription = "Resize Syllabus",
                            tint = textMuted,
                            modifier = Modifier
                                .size(16.dp)
                                .pointerInput(Unit) {
                                    detectDragGestures { change, drag ->
                                        change.consume()
                                        widthDp = (widthDp + drag.x / density).coerceIn(250f, 680f)
                                        heightDp = (heightDp + drag.y / density).coerceIn(300f, 780f)
                                    }
                                }
                        )
                    }
                }
            }
        }
    }

    // Confirmation dialog before replacing/removing syllabus or clearing page highlights
    pendingConfirm?.let { action ->
        val (title, verb, confirmLabel) = when (action) {
            PendingSyllabusConfirm.ReplacePdf -> Triple("Replace Syllabus with PDF?", "replace", "Choose PDF")
            PendingSyllabusConfirm.ReplaceImages -> Triple("Replace Syllabus with Images?", "replace", "Choose Images")
            PendingSyllabusConfirm.EditOrReplaceText -> Triple("Edit or Replace Checklist?", "replace", "Open Editor")
            PendingSyllabusConfirm.ImportTextFile -> Triple("Replace Syllabus with Text File?", "replace", "Choose File")
            PendingSyllabusConfirm.RemoveSyllabus -> Triple("Remove Syllabus?", "remove", "Remove")
            PendingSyllabusConfirm.ClearPageHighlights -> Triple("Clear Page Highlights?", "clear", "Clear")
        }
        val message = if (action == PendingSyllabusConfirm.ClearPageHighlights) {
            "Remove all ${currentPageHighlights.size} highlight(s) on page ${pageIdx + 1} of \"$notebookTitle\"?"
        } else {
            buildSyllabusConfirmMessage(
                actionVerb = verb,
                notebookTitle = notebookTitle,
                highlightCount = allHighlights.size,
                highlightedPageCount = totalHighlightedPages,
                textHighlightCount = textHighlights.size,
                checkedCount = checkedSet.size
            )
        }
        AlertDialog(
            onDismissRequest = { pendingConfirm = null },
            title = { Text(title, fontWeight = FontWeight.Bold) },
            text = { Text(message, fontSize = 13.5.sp) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingConfirm = null
                        when (action) {
                            PendingSyllabusConfirm.ReplacePdf -> pdfPicker.launch(arrayOf("application/pdf"))
                            PendingSyllabusConfirm.ReplaceImages -> imgPicker.launch(arrayOf("image/*"))
                            PendingSyllabusConfirm.EditOrReplaceText -> {
                                draftText = checklistLines.joinToString("\n")
                                showTextEditor = true
                            }
                            PendingSyllabusConfirm.ImportTextFile -> textFilePicker.launch(arrayOf("text/*"))
                            PendingSyllabusConfirm.RemoveSyllabus -> {
                                clearSyllabusData(deleteFiles = true)
                                Toast.makeText(context, "Syllabus removed from \"$notebookTitle\"", Toast.LENGTH_SHORT).show()
                            }
                            PendingSyllabusConfirm.ClearPageHighlights -> {
                                persistHighlights(allHighlights.filterNot { it.pageIndex == pageIdx })
                            }
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFDC2626))
                ) { Text(confirmLabel, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { pendingConfirm = null }) { Text("Cancel") }
            }
        )
    }

    if (showTextEditor) {
        AlertDialog(
            onDismissRequest = { showTextEditor = false },
            title = { Text("Paste / Edit Syllabus Checklist") },
            text = {
                OutlinedTextField(
                    value = draftText,
                    onValueChange = { draftText = it },
                    placeholder = { Text("One topic per line…") },
                    minLines = 6,
                    maxLines = 12,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val wasDifferentType = sourceType != null && sourceType != SyllabusSourceType.TEXT
                    if (wasDifferentType) {
                        clearSyllabusData(deleteFiles = true)
                    }
                    File(syllabusDir, "syllabus.txt").writeText(draftText)
                    checklistLines = draftText.lines().filter { it.isNotBlank() }
                    prefs.edit().putString("src_$safeKey", SyllabusSourceType.TEXT.name).apply()
                    sourceType = SyllabusSourceType.TEXT
                    contentRevision++
                    showTextEditor = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showTextEditor = false }) { Text("Cancel") }
            }
        )
    }
}

/**
 * Renders a syllabus page bitmap plus its persisted & live normalized highlights using
 * BlendMode.Multiply so underlying printed PDF text remains razor sharp.
 */
private fun DrawScope.drawSyllabusPageWithHighlights(
    bmp: Bitmap,
    fit: SyllabusFitRect,
    highlights: List<SyllabusHighlightStroke>,
    livePoints: List<SyllabusHighlightPoint> = emptyList(),
    liveColorHex: String = "#FDE047",
    liveWidthFraction: Float = 0.032f
) {
    // Base book drop shadow
    drawRect(
        color = Color.Black.copy(alpha = 0.16f),
        topLeft = Offset(fit.left + 3f, fit.top + 4f),
        size = Size(fit.width, fit.height)
    )
    drawRect(
        color = Color.White,
        topLeft = Offset(fit.left, fit.top),
        size = Size(fit.width, fit.height)
    )
    drawImage(
        image = bmp.asImageBitmap(),
        dstOffset = IntOffset(fit.left.roundToInt(), fit.top.roundToInt()),
        dstSize = IntSize(fit.width.roundToInt().coerceAtLeast(1), fit.height.roundToInt().coerceAtLeast(1))
    )
    drawNormalizedHighlights(fit, highlights)
    if (livePoints.size >= 2) {
        drawNormalizedHighlightStroke(
            fit = fit,
            points = livePoints,
            colorHex = liveColorHex,
            widthFraction = liveWidthFraction
        )
    }
}

private fun DrawScope.drawNormalizedHighlights(
    fit: SyllabusFitRect,
    highlights: List<SyllabusHighlightStroke>
) {
    for (s in highlights) {
        if (s.points.isEmpty()) continue
        drawNormalizedHighlightStroke(fit, s.points, s.colorHex, s.widthFraction)
    }
}

private fun DrawScope.drawNormalizedHighlightStroke(
    fit: SyllabusFitRect,
    points: List<SyllabusHighlightPoint>,
    colorHex: String,
    widthFraction: Float
) {
    val baseColor = runCatching { Color(android.graphics.Color.parseColor(colorHex)) }.getOrElse { Color(0xFFFDE047) }
    val strokeColor = baseColor.copy(alpha = 0.46f)
    val strokePx = (fit.width * widthFraction).coerceIn(6f, 42f)
    if (points.size == 1) {
        val p = points.first()
        drawCircle(
            color = strokeColor,
            radius = strokePx * 0.5f,
            center = Offset(fit.left + p.x * fit.width, fit.top + p.y * fit.height),
            blendMode = BlendMode.Multiply
        )
        return
    }
    val path = Path().apply {
        val p0 = points.first()
        moveTo(fit.left + p0.x * fit.width, fit.top + p0.y * fit.height)
        for (i in 1 until points.size) {
            val pt = points[i]
            lineTo(fit.left + pt.x * fit.width, fit.top + pt.y * fit.height)
        }
    }
    drawPath(
        path = path,
        color = strokeColor,
        style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round),
        blendMode = BlendMode.Multiply
    )
}

/**
 * Exact Compose port of PageLoft DryInkCanvasView.drawPageCurl:
 * 1. Base drop shadow behind page stack
 * 2. Underneath incoming page + its highlights
 * 3. Clipped front outgoing page + its highlights
 * 4. Fold-crease shadow cast onto revealed page
 * 5. Flap-edge shadow cast onto front page
 * 6. Warm cream underside paper flap with crease gradient & cylindrical bend highlight
 */
private fun DrawScope.drawPageLoftCurl(
    fit: SyllabusFitRect,
    direction: SyllabusCurlDirection,
    progress: Float,
    touchY: Float,
    currentBmp: Bitmap,
    prevBmp: Bitmap?,
    nextBmp: Bitmap?,
    currentPageIndex: Int,
    allHighlights: List<SyllabusHighlightStroke>,
    flapPaperColor: Color
) {
    val left = fit.left
    val top = fit.top
    val pw = fit.width
    val ph = fit.height

    val quad = PageLoftCurlPhysics.computeFoldQuad(pw, ph, progress, touchY, direction)
    val xfTop = left + quad.xfTop
    val xfBottom = left + quad.xfBottom
    val xeTop = left + quad.xeTop
    val xeBottom = left + quad.xeBottom
    val foldX = left + quad.foldX
    val edgeX = left + quad.edgeX

    // Base drop shadow
    drawRect(
        color = Color.Black.copy(alpha = 0.16f),
        topLeft = Offset(left + 3f, top + 4f),
        size = Size(pw, ph)
    )

    if (direction == SyllabusCurlDirection.FORWARD) {
        val targetIndex = currentPageIndex + 1
        // 1. Underneath revealed page (N+1) + its highlights
        clipRect(left, top, left + pw, top + ph) {
            drawRect(Color.White, Offset(left, top), Size(pw, ph))
            if (nextBmp != null) {
                drawImage(
                    nextBmp.asImageBitmap(),
                    dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                    dstSize = IntSize(pw.roundToInt().coerceAtLeast(1), ph.roundToInt().coerceAtLeast(1))
                )
                drawNormalizedHighlights(fit, allHighlights.filter { it.pageIndex == targetIndex })
            }
        }

        // 2. Front of outgoing page (N) left of fold
        val frontPath = Path().apply {
            moveTo(left, top)
            lineTo(xfTop, top)
            lineTo(xfBottom, top + ph)
            lineTo(left, top + ph)
            close()
        }
        clipPath(frontPath) {
            drawRect(Color.White, Offset(left, top), Size(pw, ph))
            drawImage(
                currentBmp.asImageBitmap(),
                dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                dstSize = IntSize(pw.roundToInt().coerceAtLeast(1), ph.roundToInt().coerceAtLeast(1))
            )
            drawNormalizedHighlights(fit, allHighlights.filter { it.pageIndex == currentPageIndex })
        }

        // 3. Fold shadow cast onto revealed page (right of fold)
        val shadowW = (pw * 0.08f).coerceIn(18f, 64f)
        val revealedPath = Path().apply {
            moveTo(xfTop, top)
            lineTo(left + pw, top)
            lineTo(left + pw, top + ph)
            lineTo(xfBottom, top + ph)
            close()
        }
        val foldShadowPath = Path().apply {
            moveTo(xfTop, top)
            lineTo(xfTop + shadowW, top)
            lineTo(xfBottom + shadowW, top + ph)
            lineTo(xfBottom, top + ph)
            close()
        }
        clipPath(revealedPath) {
            drawPath(
                path = foldShadowPath,
                brush = ComposeBrush.horizontalGradient(
                    colors = listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent),
                    startX = foldX,
                    endX = foldX + shadowW
                )
            )
        }

        // 4. Curling flap (back of page N)
        if (quad.foldX > quad.edgeX) {
            val edgeShadowW = (pw * 0.06f).coerceIn(12f, 48f)
            val edgeShadowPath = Path().apply {
                moveTo(xeTop - edgeShadowW, top)
                lineTo(xeTop, top)
                lineTo(xeBottom, top + ph)
                lineTo(xeBottom - edgeShadowW, top + ph)
                close()
            }
            clipPath(frontPath) {
                drawPath(
                    path = edgeShadowPath,
                    brush = ComposeBrush.horizontalGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.31f)),
                        startX = edgeX - edgeShadowW,
                        endX = edgeX
                    )
                )
            }

            val flapPath = Path().apply {
                moveTo(xfTop, top)
                lineTo(xeTop, top)
                lineTo(xeBottom, top + ph)
                lineTo(xfBottom, top + ph)
                close()
            }
            clipRect(left, top, left + pw, top + ph) {
                clipPath(flapPath) {
                    drawPath(flapPath, color = flapPaperColor)
                    val flapCurlW = (pw * 0.14f).coerceIn(24f, 80f)
                    drawPath(
                        path = flapPath,
                        brush = ComposeBrush.horizontalGradient(
                            colorStops = arrayOf(
                                0f to Color.Black.copy(alpha = 0.29f),
                                0.45f to Color.Black.copy(alpha = 0.08f),
                                1f to Color.Transparent
                            ),
                            startX = foldX,
                            endX = foldX - flapCurlW
                        )
                    )
                    drawPath(
                        path = flapPath,
                        brush = ComposeBrush.horizontalGradient(
                            colorStops = arrayOf(
                                0f to Color.Transparent,
                                0.5f to Color.White.copy(alpha = 0.18f),
                                1f to Color.Transparent
                            ),
                            startX = foldX - flapCurlW * 0.25f,
                            endX = foldX - flapCurlW * 0.65f
                        )
                    )
                }
            }
        }
    } else if (direction == SyllabusCurlDirection.BACKWARD) {
        val targetIndex = currentPageIndex - 1
        // 1. Underneath current page (N) + its highlights
        clipRect(left, top, left + pw, top + ph) {
            drawRect(Color.White, Offset(left, top), Size(pw, ph))
            drawImage(
                currentBmp.asImageBitmap(),
                dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                dstSize = IntSize(pw.roundToInt().coerceAtLeast(1), ph.roundToInt().coerceAtLeast(1))
            )
            drawNormalizedHighlights(fit, allHighlights.filter { it.pageIndex == currentPageIndex })
        }

        if (prevBmp != null) {
            // 2. Front of incoming previous page (N-1) left of fold
            val frontPath = Path().apply {
                moveTo(left, top)
                lineTo(xfTop, top)
                lineTo(xfBottom, top + ph)
                lineTo(left, top + ph)
                close()
            }
            clipPath(frontPath) {
                drawRect(Color.White, Offset(left, top), Size(pw, ph))
                drawImage(
                    prevBmp.asImageBitmap(),
                    dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                    dstSize = IntSize(pw.roundToInt().coerceAtLeast(1), ph.roundToInt().coerceAtLeast(1))
                )
                drawNormalizedHighlights(fit, allHighlights.filter { it.pageIndex == targetIndex })
            }

            // 3. Fold shadow cast left onto page N-1
            val shadowW = (pw * 0.08f).coerceIn(18f, 64f)
            clipPath(frontPath) {
                drawRect(
                    brush = ComposeBrush.horizontalGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.35f)),
                        startX = foldX - shadowW,
                        endX = foldX
                    ),
                    topLeft = Offset(left, top),
                    size = Size(pw, ph)
                )
            }

            // 4. Curling flap (back of page N-1)
            if (quad.edgeX > quad.foldX) {
                val edgeShadowW = (pw * 0.06f).coerceIn(12f, 48f)
                clipRect(left, top, left + pw, top + ph) {
                    drawRect(
                        brush = ComposeBrush.horizontalGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.31f), Color.Transparent),
                            startX = edgeX,
                            endX = edgeX + edgeShadowW
                        ),
                        topLeft = Offset(left, top),
                        size = Size(pw, ph)
                    )
                }

                val flapPath = Path().apply {
                    moveTo(xfTop, top)
                    lineTo(xeTop, top)
                    lineTo(xeBottom, top + ph)
                    lineTo(xfBottom, top + ph)
                    close()
                }
                clipRect(left, top, left + pw, top + ph) {
                    clipPath(flapPath) {
                        drawPath(flapPath, color = flapPaperColor)
                        val flapCurlW = (pw * 0.14f).coerceIn(24f, 80f)
                        drawPath(
                            path = flapPath,
                            brush = ComposeBrush.horizontalGradient(
                                colorStops = arrayOf(
                                    0f to Color.Black.copy(alpha = 0.29f),
                                    0.45f to Color.Black.copy(alpha = 0.08f),
                                    1f to Color.Transparent
                                ),
                                startX = foldX,
                                endX = foldX + flapCurlW
                            )
                        )
                        drawPath(
                            path = flapPath,
                            brush = ComposeBrush.horizontalGradient(
                                colorStops = arrayOf(
                                    0f to Color.Transparent,
                                    0.5f to Color.White.copy(alpha = 0.18f),
                                    1f to Color.Transparent
                                ),
                                startX = foldX + flapCurlW * 0.25f,
                                endX = foldX + flapCurlW * 0.65f
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallSourceChip(icon: ImageVector, label: String, accent: Color, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(7.dp),
        color = accent.copy(alpha = 0.14f),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(12.dp))
            Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = accent)
        }
    }
}
