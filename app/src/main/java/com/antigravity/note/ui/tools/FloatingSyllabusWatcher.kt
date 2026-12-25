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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Minimize
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

private enum class SyllabusSourceType { PDF, IMAGES, TEXT }

/**
 * Floating, draggable, resizable & minimizable Syllabus Watcher window.
 * Supports PDF documents, multiple imported Images, checkable Text/Markdown checklists,
 * and quick pinning of any page from the current notebook — persisted per notebook!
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
    val syllabusDir = remember(notebookId) {
        File(context.filesDir, "syllabus/${notebookId.replace(Regex("[^a-zA-Z0-9_-]"), "_")}").apply { mkdirs() }
    }
    val prefs = remember { context.getSharedPreferences("inkflow_syllabus_prefs", Context.MODE_PRIVATE) }

    var isMinimized by remember { mutableStateOf(false) }
    var offsetX by remember { mutableFloatStateOf(460f) }
    var offsetY by remember { mutableFloatStateOf(140f) }
    var widthDp by remember { mutableFloatStateOf(340f) }
    var heightDp by remember { mutableFloatStateOf(440f) }
    var opacity by remember { mutableFloatStateOf(0.96f) }

    var sourceType by remember(notebookId) {
        val raw = prefs.getString("src_$notebookId", null)
        mutableStateOf(raw?.let { runCatching { SyllabusSourceType.valueOf(it) }.getOrNull() })
    }
    var pageIdx by remember(notebookId) { mutableIntStateOf(0) }
    var pageCount by remember(notebookId) { mutableIntStateOf(0) }
    var currentBitmap by remember(notebookId) { mutableStateOf<Bitmap?>(null) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }

    var checklistLines by remember(notebookId) {
        val txtFile = File(syllabusDir, "syllabus.txt")
        mutableStateOf(if (txtFile.exists()) txtFile.readLines().filter { it.isNotBlank() } else emptyList())
    }
    var checkedSet by remember(notebookId) {
        mutableStateOf(prefs.getStringSet("checked_$notebookId", emptySet())?.toSet() ?: emptySet())
    }
    var showTextEditor by remember { mutableStateOf(false) }
    var draftText by remember { mutableStateOf("") }

    fun loadImageFiles(): List<File> =
        syllabusDir.listFiles { f -> f.isFile && f.name.startsWith("img_") }?.sortedBy { it.name } ?: emptyList()

    // Render active PDF or image page on IO thread
    LaunchedEffect(notebookId, sourceType, pageIdx) {
        when (sourceType) {
            SyllabusSourceType.PDF -> {
                val pdfFile = File(syllabusDir, "syllabus.pdf")
                if (!pdfFile.exists()) { currentBitmap = null; pageCount = 0; return@LaunchedEffect }
                val (bmp, total) = withContext(Dispatchers.IO) {
                    ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                        PdfRenderer(pfd).use { renderer ->
                            val count = renderer.pageCount
                            val safe = pageIdx.coerceIn(0, (count - 1).coerceAtLeast(0))
                            renderer.openPage(safe).use { page ->
                                val targetW = 1100
                                val targetH = (targetW * page.height.toFloat() / page.width.toFloat()).roundToInt().coerceAtLeast(1)
                                val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                                out.eraseColor(android.graphics.Color.WHITE)
                                page.render(out, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                out to count
                            }
                        }
                    }
                }
                pageCount = total
                currentBitmap = bmp
            }
            SyllabusSourceType.IMAGES -> {
                val files = loadImageFiles()
                pageCount = files.size
                if (files.isEmpty()) { currentBitmap = null; return@LaunchedEffect }
                val safe = pageIdx.coerceIn(0, files.lastIndex)
                val bmp = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(files[safe].absolutePath) }
                currentBitmap = bmp
            }
            else -> Unit
        }
    }

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val dest = File(syllabusDir, "syllabus.pdf")
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
            prefs.edit().putString("src_$notebookId", SyllabusSourceType.PDF.name).apply()
            sourceType = SyllabusSourceType.PDF
            pageIdx = 0; zoom = 1f; panX = 0f; panY = 0f
            Toast.makeText(context, "Syllabus PDF pinned!", Toast.LENGTH_SHORT).show()
        }.onFailure {
            Toast.makeText(context, "Could not load PDF: ${it.message}", Toast.LENGTH_SHORT).show()
        }
    }

    val imgPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        runCatching {
            loadImageFiles().forEach { it.delete() }
            uris.forEachIndexed { idx, uri ->
                val dest = File(syllabusDir, "img_${"%03d".format(idx)}.bin")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                }
            }
            prefs.edit().putString("src_$notebookId", SyllabusSourceType.IMAGES.name).apply()
            sourceType = SyllabusSourceType.IMAGES
            pageIdx = 0; zoom = 1f; panX = 0f; panY = 0f
            Toast.makeText(context, "${uris.size} syllabus image(s) pinned!", Toast.LENGTH_SHORT).show()
        }.onFailure {
            Toast.makeText(context, "Could not load images: ${it.message}", Toast.LENGTH_SHORT).show()
        }
    }

    val textFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val txt = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
            File(syllabusDir, "syllabus.txt").writeText(txt)
            checklistLines = txt.lines().filter { it.isNotBlank() }
            prefs.edit().putString("src_$notebookId", SyllabusSourceType.TEXT.name).apply()
            sourceType = SyllabusSourceType.TEXT
            Toast.makeText(context, "Syllabus checklist loaded!", Toast.LENGTH_SHORT).show()
        }
    }

    val surfaceBg = if (isDarkMode) Color(0xFF111B24) else Color(0xFFFFFCF7)
    val headerBg = if (isDarkMode) Color(0xFF1A2936) else Color(0xFFF3ECE0)
    val accent = if (isDarkMode) Color(0xFF34D399) else Color(0xFF0E6F56)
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
                    // Draggable Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(headerBg)
                            .pointerInput(Unit) {
                                detectDragGestures { change, drag ->
                                    change.consume(); offsetX += drag.x; offsetY += drag.y
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.DragHandle, contentDescription = null, tint = textMuted, modifier = Modifier.size(15.dp))
                            Icon(Icons.Default.MenuBook, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                            Text("Syllabus · $notebookTitle", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            listOf("S" to (280f to 360f), "M" to (360f to 460f), "L" to (460f to 580f)).forEach { (lbl, dims) ->
                                Text(
                                    lbl,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (kotlin.math.abs(widthDp - dims.first) < 15f) accent else textMuted,
                                    modifier = Modifier.clickable { widthDp = dims.first; heightDp = dims.second }.padding(horizontal = 4.dp)
                                )
                            }
                            IconButton(onClick = { isMinimized = true }, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Default.Minimize, contentDescription = "Minimize", tint = textMuted, modifier = Modifier.size(16.dp))
                            }
                            IconButton(onClick = onClose, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Close", tint = textMuted, modifier = Modifier.size(16.dp))
                            }
                        }
                    }

                    // Source Toolbar
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SmallSourceChip(Icons.Default.PictureAsPdf, "PDF", accent) { pdfPicker.launch(arrayOf("application/pdf")) }
                        SmallSourceChip(Icons.Default.Image, "Images", accent) { imgPicker.launch(arrayOf("image/*")) }
                        SmallSourceChip(Icons.Default.NoteAdd, "Text", accent) {
                            draftText = checklistLines.joinToString("\n")
                            showTextEditor = true
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        Text("Page 1", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = accent, modifier = Modifier.clickable { onJumpToNotebookFirstPage() })
                    }

                    // Main Viewer
                    Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp)) {
                        when {
                            sourceType == SyllabusSourceType.TEXT && checklistLines.isNotEmpty() -> {
                                val doneCount = checklistLines.count { it in checkedSet }
                                Column(modifier = Modifier.fillMaxSize()) {
                                    Text("$doneCount / ${checklistLines.size} topics completed", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = accent)
                                    LinearProgressIndicator(
                                        progress = { doneCount.toFloat() / checklistLines.size.coerceAtLeast(1) },
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                                        checklistLines.forEach { line ->
                                            val isDone = line in checkedSet
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        val next = checkedSet.toMutableSet()
                                                        if (!next.add(line)) next.remove(line)
                                                        checkedSet = next
                                                        prefs.edit().putStringSet("checked_$notebookId", next).apply()
                                                    }
                                                    .padding(vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Checkbox(checked = isDone, onCheckedChange = null, modifier = Modifier.size(22.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = line,
                                                    fontSize = 12.sp,
                                                    color = if (isDone) textMuted else textPrimary,
                                                    textDecoration = if (isDone) TextDecoration.LineThrough else TextDecoration.None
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
                                        .background(Color.White)
                                        .pointerInput(Unit) {
                                            detectTransformGestures { _, pan, zoomChange, _ ->
                                                val nextZ = (zoom * zoomChange).coerceIn(0.8f, 3.2f)
                                                zoom = nextZ
                                                if (nextZ > 1.05f) {
                                                    panX += pan.x
                                                    panY += pan.y
                                                } else {
                                                    panX = 0f; panY = 0f
                                                }
                                            }
                                        }
                                ) {
                                    Image(
                                        bitmap = currentBitmap!!.asImageBitmap(),
                                        contentDescription = "Syllabus page",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                scaleX = zoom; scaleY = zoom
                                                translationX = panX; translationY = panY
                                            }
                                    )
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
                                    Text("Stays pinned above your notes while writing.", fontSize = 11.sp, color = textMuted)
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text("Import .txt / .md file", fontSize = 11.sp, color = accent, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { textFilePicker.launch(arrayOf("text/*")) })
                                }
                            }
                        }
                    }

                    // Bottom Bar: Page Navigation + Opacity + Resize Handle
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        if (pageCount > 1 && sourceType != SyllabusSourceType.TEXT) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { if (pageIdx > 0) { pageIdx--; zoom = 1f; panX = 0f; panY = 0f } }, enabled = pageIdx > 0, modifier = Modifier.size(26.dp)) {
                                    Icon(Icons.Default.ChevronLeft, contentDescription = "Prev", tint = textPrimary)
                                }
                                Text("${pageIdx + 1}/$pageCount", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                                IconButton(onClick = { if (pageIdx < pageCount - 1) { pageIdx++; zoom = 1f; panX = 0f; panY = 0f } }, enabled = pageIdx < pageCount - 1, modifier = Modifier.size(26.dp)) {
                                    Icon(Icons.Default.ChevronRight, contentDescription = "Next", tint = textPrimary)
                                }
                            }
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Opacity", fontSize = 10.sp, color = textMuted)
                                Slider(value = opacity, onValueChange = { opacity = it }, valueRange = 0.55f..1.0f, modifier = Modifier.width(68.dp).height(18.dp))
                            }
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
                                        widthDp = (widthDp + drag.x / density).coerceIn(240f, 640f)
                                        heightDp = (heightDp + drag.y / density).coerceIn(280f, 760f)
                                    }
                                }
                        )
                    }
                }
            }
        }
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
                    File(syllabusDir, "syllabus.txt").writeText(draftText)
                    checklistLines = draftText.lines().filter { it.isNotBlank() }
                    prefs.edit().putString("src_$notebookId", SyllabusSourceType.TEXT.name).apply()
                    sourceType = SyllabusSourceType.TEXT
                    showTextEditor = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showTextEditor = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SmallSourceChip(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, accent: Color, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(7.dp),
        color = accent.copy(alpha = 0.14f),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(13.dp))
            Text(label, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = accent)
        }
    }
}
