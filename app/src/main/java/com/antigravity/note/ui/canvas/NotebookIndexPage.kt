package com.antigravity.note.ui.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.antigravity.note.library.db.PageEntity
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class IndexedTopicPage(
    val displayNumber: Int,
    val page: PageEntity
)

data class TopicIndexGroup(
    val baseTitle: String,
    val entries: List<IndexedTopicPage>
) {
    val stableKey: String get() = "grp_${entries.first().page.pageId}"
}

private val TOPIC_CONTINUATION_SUFFIX = Regex(
    """\s*(?:\(\d+\)|\[\s*(?:cont\.?|part\s*\d+)\s*\]|-\s*(?:part\s*\d+|cont\.?)|part\s*\d+|cont\.?)\s*$""",
    RegexOption.IGNORE_CASE
)

fun extractBaseTopicTitle(rawTitle: String, fallbackPageNumber: Int = 1): String {
    val trimmed = rawTitle.trim()
    if (trimmed.isEmpty()) return "Untitled Topic ($fallbackPageNumber)"
    val cleaned = trimmed.replace(TOPIC_CONTINUATION_SUFFIX, "").trim()
    return if (cleaned.isNotEmpty()) cleaned else trimmed
}

fun formatPageRangeSummary(numbers: List<Int>): String {
    if (numbers.isEmpty()) return ""
    val sorted = numbers.distinct().sorted()
    val ranges = mutableListOf<String>()
    var start = sorted[0]
    var prev = sorted[0]
    for (i in 1 until sorted.size) {
        val cur = sorted[i]
        if (cur == prev + 1) {
            prev = cur
        } else {
            ranges += if (start == prev) String.format(Locale.US, "%02d", start)
            else "${String.format(Locale.US, "%02d", start)}–${String.format(Locale.US, "%02d", prev)}"
            start = cur
            prev = cur
        }
    }
    ranges += if (start == prev) String.format(Locale.US, "%02d", start)
    else "${String.format(Locale.US, "%02d", start)}–${String.format(Locale.US, "%02d", prev)}"
    return ranges.joinToString(", ")
}

/**
 * Groups contiguous pages sharing the same normalized base topic title into unified Book Chapter
 * rows while preserving exact physical page order across the book (no out-of-order jumps).
 */
fun groupPagesByTopic(sortedPages: List<PageEntity>): List<TopicIndexGroup> {
    if (sortedPages.isEmpty()) return emptyList()
    val groups = mutableListOf<TopicIndexGroup>()
    var currentKey: String? = null
    var currentTitle = ""
    var currentEntries = mutableListOf<IndexedTopicPage>()

    sortedPages.forEachIndexed { idx, page ->
        val displayNum = idx + 1
        val baseTitle = extractBaseTopicTitle(page.title, displayNum)
        val normKey = baseTitle.lowercase(Locale.ROOT)
        if (currentKey == null || normKey == currentKey) {
            if (currentKey == null) {
                currentKey = normKey
                currentTitle = baseTitle
            }
            currentEntries.add(IndexedTopicPage(displayNum, page))
        } else {
            groups.add(TopicIndexGroup(currentTitle, currentEntries.toList()))
            currentKey = normKey
            currentTitle = baseTitle
            currentEntries = mutableListOf(IndexedTopicPage(displayNum, page))
        }
    }
    if (currentEntries.isNotEmpty()) {
        groups.add(TopicIndexGroup(currentTitle, currentEntries.toList()))
    }
    return groups
}

/**
 * Physical A4 Notebook Auto-Generated Index (Table of Contents):
 * - Clean red margin rule strictly separated between page numbers & topic titles
 * - Compact single-line book rows with subtle inline `+` continuation & Edit controls
 * - Chapters / Pages view switch + smooth 120fps zero-glitter drag-to-reorder handles
 * - Continuation inserts directly as the next page & shifts subsequent pages atomically
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotebookIndexPage(
    notebookTitle: String,
    subjectTitle: String?,
    isStarred: Boolean,
    pages: List<PageEntity>,
    activePageId: String?,
    isDarkMode: Boolean,
    onOpenPage: (pageId: String) -> Unit,
    onRenamePageTopic: (PageEntity) -> Unit,
    onCreateNewTopicPage: () -> Unit,
    onToggleStarNotebook: () -> Unit,
    onExportBookPdf: () -> Unit = {},
    onRenameTopicGroup: ((List<PageEntity>, String) -> Unit)? = null,
    onContinueTopic: ((afterPageId: String, baseTitle: String, templateName: String) -> Unit)? = null,
    onReorderPages: ((orderedPageIds: List<String>) -> Unit)? = null,
    isTopToolbarMinimized: Boolean = false,
    isBottomBarMinimized: Boolean = false,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var isFlatPageView by remember { mutableStateOf(false) }

    val sortedPages = remember(pages) {
        pages.sortedBy { it.pageIndex }
    }
    val topicGroups = remember(sortedPages) {
        groupPagesByTopic(sortedPages)
    }

    // Optimistic local state for zero-glitter 120fps drag-and-drop without Room Flow interference
    var optimisticGroups by remember { mutableStateOf(topicGroups) }
    var optimisticFlatPages by remember { mutableStateOf(sortedPages) }
    var draggedKey by remember { mutableStateOf<String?>(null) }
    var dragDeltaY by remember { mutableFloatStateOf(0f) }
    var commitPending by remember { mutableStateOf(false) }

    LaunchedEffect(topicGroups, sortedPages, draggedKey, commitPending) {
        if (draggedKey == null && !commitPending) {
            optimisticGroups = topicGroups
            optimisticFlatPages = sortedPages
        }
    }
    LaunchedEffect(commitPending) {
        if (commitPending) {
            delay(320L)
            commitPending = false
        }
    }

    val displayedGroups = remember(optimisticGroups, searchQuery) {
        if (searchQuery.isBlank()) optimisticGroups
        else optimisticGroups.filter { grp ->
            grp.baseTitle.contains(searchQuery, ignoreCase = true) ||
                grp.entries.any { (_, page) ->
                    page.title.contains(searchQuery, ignoreCase = true) ||
                        page.tags.contains(searchQuery, ignoreCase = true) ||
                        (page.difficulty?.contains(searchQuery, ignoreCase = true) == true)
                }
        }
    }

    val displayedFlatPages = remember(optimisticFlatPages, searchQuery) {
        if (searchQuery.isBlank()) optimisticFlatPages
        else optimisticFlatPages.filter { page ->
            page.title.contains(searchQuery, ignoreCase = true) ||
                page.tags.contains(searchQuery, ignoreCase = true) ||
                (page.difficulty?.contains(searchQuery, ignoreCase = true) == true)
        }
    }

    val dsaPagesCount = remember(sortedPages) { sortedPages.count { it.isProblemPage || it.difficulty != null } }
    val solvedCount = remember(sortedPages) {
        sortedPages.count { it.problemStatus == "Solved" || it.problemStatus == "Mastered" }
    }
    val dateFormatter = remember { SimpleDateFormat("dd MMM", Locale.getDefault()) }

    val deskColor = if (isDarkMode) Color(0xFF0E1015) else Color(0xFFE7E2D8)
    val sheetBg = if (isDarkMode) Color(0xFF1D2027) else Color(0xFFFBF8F2)
    val sheetBorder = if (isDarkMode) Color(0xFF313542) else Color(0xFFDAD3C5)
    val textPrimary = if (isDarkMode) Color(0xFFF3F4F6) else Color(0xFF1A1D24)
    val textMuted = if (isDarkMode) Color(0xFF9CA3AF) else Color(0xFF6B7280)
    val ruleLineColor = if (isDarkMode) Color(0xFF2B2F3A) else Color(0xFFE6DFD1)
    val marginRuleColor = if (isDarkMode) Color(0x55F59E0B) else Color(0x55DC2626)
    val goldAccent = Color(0xFFF59E0B)
    val goldDeep = Color(0xFFD97706)
    val emeraldAccent = Color(0xFF10B981)
    val rowHoverBg = if (isDarkMode) Color(0xFF252933) else Color(0xFFF3EFE6)

    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val canDragReorder = onReorderPages != null && searchQuery.isBlank()

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(deskColor)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(
                start = 10.dp,
                end = 10.dp,
                top = if (isTopToolbarMinimized) 48.dp else 72.dp,
                bottom = if (isBottomBarMinimized) 48.dp else 74.dp
            ),
        contentAlignment = Alignment.Center
    ) {
        val isPhoneSheet = maxWidth < 500.dp
        val marginXdp = if (isPhoneSheet) 50.dp else 76.dp
        val gutterWidthDp = if (isPhoneSheet) 36.dp else 50.dp
        val gutterGapDp = if (isPhoneSheet) 12.dp else 20.dp
        val headerStartPadDp = if (isPhoneSheet) 46.dp else 70.dp

        Box(
            modifier = (if (isPhoneSheet) {
                Modifier.fillMaxSize()
            } else {
                Modifier
                    .fillMaxHeight()
                    .aspectRatio(2100f / 2970f, matchHeightConstraintsFirst = true)
                    .widthIn(max = 840.dp)
            })
                .shadow(
                    elevation = 16.dp,
                    shape = RoundedCornerShape(10.dp),
                    ambientColor = Color.Black.copy(alpha = 0.45f),
                    spotColor = Color.Black.copy(alpha = 0.5f)
                )
                .clip(RoundedCornerShape(10.dp))
                .background(sheetBg)
                .border(1.dp, sheetBorder, RoundedCornerShape(10.dp))
                .pointerInput(sortedPages, draggedKey == null) {
                    if (sortedPages.isNotEmpty() && draggedKey == null) {
                        var totalDrag = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { totalDrag = 0f },
                            onHorizontalDrag = { _, dragAmount -> totalDrag += dragAmount },
                            onDragEnd = {
                                if (totalDrag < -110f) {
                                    onOpenPage(sortedPages.first().pageId)
                                }
                            }
                        )
                    }
                }
        ) {
            // Left Spine Shading & Dedicated Vertical Margin Line cleanly separating Page Gutter vs Content
            Canvas(modifier = Modifier.fillMaxSize()) {
                val spineW = (if (isPhoneSheet) 10.dp else 14.dp).toPx()
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = if (isDarkMode) 0.34f else 0.10f),
                            Color.Transparent
                        ),
                        startX = 0f,
                        endX = spineW
                    ),
                    size = androidx.compose.ui.geometry.Size(spineW, size.height)
                )
                val marginX = marginXdp.toPx()
                drawLine(
                    color = marginRuleColor,
                    start = Offset(marginX, 0f),
                    end = Offset(marginX, size.height),
                    strokeWidth = 1.3.dp.toPx()
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = if (isPhoneSheet) 10.dp else 16.dp, vertical = if (isPhoneSheet) 12.dp else 18.dp)
            ) {
                // Header Section (strictly right of vertical margin rule)
                Column(modifier = Modifier.padding(start = headerStartPadDp)) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(goldAccent.copy(alpha = 0.16f))
                                    .border(1.dp, goldAccent.copy(alpha = 0.38f), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.MenuBook,
                                        contentDescription = null,
                                        tint = goldAccent,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "INDEX",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.8.sp,
                                        color = goldAccent
                                    )
                                }
                            }
                            if (!subjectTitle.isNullOrBlank()) {
                                Text(
                                    text = subjectTitle,
                                    fontSize = 12.sp,
                                    color = textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            IconButton(
                                onClick = onToggleStarNotebook,
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = if (isStarred) Icons.Default.Star else Icons.Default.StarBorder,
                                    contentDescription = "Star Notebook",
                                    tint = if (isStarred) goldAccent else textMuted,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            if (sortedPages.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = rowHoverBg,
                                    modifier = Modifier
                                        .border(1.dp, goldAccent.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onExportBookPdf() }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.PictureAsPdf,
                                            contentDescription = "Export Book PDF",
                                            tint = goldAccent,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = "Book PDF",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = textPrimary
                                        )
                                    }
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = goldAccent,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onCreateNewTopicPage() }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Add,
                                        contentDescription = null,
                                        tint = Color(0xFF111318),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "New Topic",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF111318)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = notebookTitle,
                        fontSize = 23.sp,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Bold,
                        color = textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    // Stats, Mode Switch (Chapters vs All Pages) & Filter Row
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(rowHoverBg)
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "${sortedPages.size}p · ${topicGroups.size} topics",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = textMuted
                            )
                        }

                        // View Mode Switch: Chapters (Grouped) vs Pages (Every Page individually)
                        Surface(
                            shape = RoundedCornerShape(7.dp),
                            color = rowHoverBg,
                            modifier = Modifier.border(0.8.dp, ruleLineColor, RoundedCornerShape(7.dp))
                        ) {
                            Row(modifier = Modifier.padding(2.dp)) {
                                listOf(false to "Chapters", true to "Pages").forEach { (flatVal, label) ->
                                    val selected = (isFlatPageView == flatVal)
                                    Surface(
                                        shape = RoundedCornerShape(5.dp),
                                        color = if (selected) goldAccent else Color.Transparent,
                                        modifier = Modifier.clickable { isFlatPageView = flatVal }
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 10.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) Color(0xFF111318) else textMuted,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (dsaPagesCount > 0) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(emeraldAccent.copy(alpha = 0.14f))
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "$solvedCount/$dsaPagesCount",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = emeraldAccent
                                )
                            }
                        }

                        if (sortedPages.size > 4) {
                            Row(
                                modifier = Modifier
                                    .widthIn(min = 120.dp, max = if (isPhoneSheet) 220.dp else 185.dp)
                                    .height(27.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(rowHoverBg)
                                    .border(0.8.dp, ruleLineColor, RoundedCornerShape(7.dp))
                                    .padding(horizontal = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Search,
                                    contentDescription = null,
                                    tint = textMuted,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Box(modifier = Modifier.weight(1f)) {
                                    if (searchQuery.isEmpty()) {
                                        Text("Filter...", fontSize = 10.5.sp, color = textMuted)
                                    }
                                    BasicTextField(
                                        value = searchQuery,
                                        onValueChange = { searchQuery = it },
                                        singleLine = true,
                                        textStyle = TextStyle(color = textPrimary, fontSize = 10.5.sp),
                                        cursorBrush = SolidColor(goldAccent),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                if (searchQuery.isNotEmpty()) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Clear filter",
                                        tint = textMuted,
                                        modifier = Modifier
                                            .size(13.dp)
                                            .clickable { searchQuery = "" }
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = goldAccent.copy(alpha = 0.55f), thickness = 1.5.dp)

                // Aligned Column Header (PG gutter stays strictly left of 76dp line!)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "PG",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = textMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.width(gutterWidthDp)
                    )
                    Spacer(modifier = Modifier.width(gutterGapDp))
                    Text(
                        text = if (isFlatPageView) "PAGE TITLE (DRAG ≡ TO REORDER)" else "TOPIC / CHAPTER (DRAG ≡ TO REORDER)",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.7.sp,
                        color = textMuted,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "ACTIONS",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.7.sp,
                        color = textMuted,
                        modifier = Modifier.padding(end = 6.dp)
                    )
                }
                HorizontalDivider(color = ruleLineColor, thickness = 1.dp)

                val isListEmpty = if (isFlatPageView) displayedFlatPages.isEmpty() else displayedGroups.isEmpty()
                if (isListEmpty) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (sortedPages.isEmpty()) "This notebook has no topic pages yet." else "No matching topics found.",
                                fontSize = 14.sp,
                                color = textMuted
                            )
                            OutlinedButton(
                                onClick = onCreateNewTopicPage,
                                border = androidx.compose.foundation.BorderStroke(1.dp, goldAccent),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = goldAccent)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Add First Topic Page", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                } else {
                    val currentOnReorder by rememberUpdatedState(onReorderPages)

                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 2.dp),
                        userScrollEnabled = (draggedKey == null)
                    ) {
                        if (!isFlatPageView) {
                            itemsIndexed(
                                items = displayedGroups,
                                key = { _, grp -> grp.stableKey }
                            ) { _, group ->
                                val rowKey = group.stableKey
                                val isDragged = (draggedKey == rowKey)
                                val primaryEntry = group.entries.firstOrNull { it.page.pageId == activePageId }
                                    ?: group.entries.first()
                                val isGroupActive = group.entries.any { it.page.pageId == activePageId }
                                val rangeText = formatPageRangeSummary(group.entries.map { it.displayNumber })
                                val latestMod = group.entries.maxOf { it.page.modifiedAt }
                                val dateLabel = remember(latestMod) { dateFormatter.format(Date(latestMod)) }
                                val firstPage = group.entries.first().page
                                val lastPage = group.entries.last().page
                                val diff = group.entries.firstNotNullOfOrNull { it.page.difficulty }

                                IndexRowContainer(
                                    isDragged = isDragged,
                                    isActive = isGroupActive,
                                    dragOffsetY = dragDeltaY,
                                    goldAccent = goldAccent,
                                    rowHoverBg = rowHoverBg,
                                    ruleLineColor = ruleLineColor,
                                    onClick = { onOpenPage(primaryEntry.page.pageId) }
                                ) {
                                    // Gutter PG range (left of margin line)
                                    Text(
                                        text = rangeText,
                                        fontSize = if (rangeText.length > 5) 10.5.sp else 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        color = if (isGroupActive) goldAccent else goldDeep,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        modifier = Modifier.width(gutterWidthDp)
                                    )
                                    Spacer(modifier = Modifier.width(gutterGapDp))

                                    // Topic Title + Multi-Page Sub-Pills (compact, zero spam)
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 6.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = group.baseTitle,
                                                fontSize = 13.5.sp,
                                                fontWeight = if (isGroupActive) FontWeight.Bold else FontWeight.SemiBold,
                                                color = if (isGroupActive) goldAccent else textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (group.entries.size > 1) {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(goldAccent.copy(alpha = 0.16f))
                                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                                ) {
                                                    Text(
                                                        text = "${group.entries.size}p",
                                                        fontSize = 9.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = goldDeep
                                                    )
                                                }
                                            }
                                            diff?.let { d ->
                                                val diffColor = when (d) {
                                                    "Easy" -> Color(0xFF10B981)
                                                    "Medium" -> Color(0xFFF59E0B)
                                                    "Hard" -> Color(0xFFEF4444)
                                                    else -> textMuted
                                                }
                                                Text(
                                                    text = d,
                                                    fontSize = 9.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = diffColor
                                                )
                                            }
                                        }

                                        if (group.entries.size > 1) {
                                            Spacer(modifier = Modifier.height(3.dp))
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                group.entries.take(6).forEach { entry ->
                                                    val isCurrent = entry.page.pageId == activePageId
                                                    Surface(
                                                        shape = RoundedCornerShape(4.dp),
                                                        color = if (isCurrent) goldAccent else rowHoverBg,
                                                        modifier = Modifier
                                                            .border(
                                                                0.7.dp,
                                                                if (isCurrent) goldAccent else ruleLineColor,
                                                                RoundedCornerShape(4.dp)
                                                            )
                                                            .clip(RoundedCornerShape(4.dp))
                                                            .clickable { onOpenPage(entry.page.pageId) }
                                                    ) {
                                                        Text(
                                                            text = "P${entry.displayNumber}",
                                                            fontSize = 9.5.sp,
                                                            fontFamily = FontFamily.Monospace,
                                                            fontWeight = FontWeight.Bold,
                                                            color = if (isCurrent) Color(0xFF111318) else textPrimary,
                                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                        )
                                                    }
                                                }
                                                if (group.entries.size > 6) {
                                                    Text(
                                                        text = "+${group.entries.size - 6}",
                                                        fontSize = 9.5.sp,
                                                        color = textMuted
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // Compact Right Actions: Date · + Continuation · Edit · Drag Handle
                                    Text(
                                        text = dateLabel,
                                        fontSize = 10.sp,
                                        color = textMuted,
                                        modifier = Modifier.padding(end = 4.dp)
                                    )

                                    if (onContinueTopic != null) {
                                        IconButton(
                                            onClick = {
                                                onContinueTopic(lastPage.pageId, group.baseTitle, lastPage.template)
                                            },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Add,
                                                contentDescription = "Add continuation page after topic",
                                                tint = emeraldAccent,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }

                                    IconButton(
                                        onClick = {
                                            if (onRenameTopicGroup != null) {
                                                onRenameTopicGroup(group.entries.map { it.page }, group.baseTitle)
                                            } else {
                                                onRenamePageTopic(firstPage)
                                            }
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Edit,
                                            contentDescription = "Rename Topic",
                                            tint = textMuted,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }

                                    if (canDragReorder) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(32.dp)
                                                .pointerInput(rowKey) {
                                                    detectVerticalDragGestures(
                                                        onDragStart = {
                                                            draggedKey = rowKey
                                                            dragDeltaY = 0f
                                                        },
                                                        onVerticalDrag = { change, dragAmount ->
                                                            change.consume()
                                                            dragDeltaY += dragAmount
                                                            val visible = listState.layoutInfo.visibleItemsInfo
                                                            val curInfo = visible.firstOrNull { it.key == rowKey } ?: return@detectVerticalDragGestures
                                                            val curVisIdx = visible.indexOf(curInfo)
                                                            val curListIdx = optimisticGroups.indexOfFirst { it.stableKey == rowKey }
                                                            if (curListIdx < 0) return@detectVerticalDragGestures

                                                            val draggedCenterY = curInfo.offset + dragDeltaY + curInfo.size * 0.5f
                                                            if (dragDeltaY > 0f && curListIdx < optimisticGroups.lastIndex) {
                                                                val below = visible.getOrNull(curVisIdx + 1)
                                                                if (below != null && draggedCenterY > below.offset + below.size * 0.5f) {
                                                                    val mutable = optimisticGroups.toMutableList()
                                                                    val item = mutable.removeAt(curListIdx)
                                                                    mutable.add(curListIdx + 1, item)
                                                                    optimisticGroups = mutable
                                                                    dragDeltaY -= below.size.toFloat()
                                                                }
                                                            } else if (dragDeltaY < 0f && curListIdx > 0) {
                                                                val above = visible.getOrNull(curVisIdx - 1)
                                                                if (above != null && draggedCenterY < above.offset + above.size * 0.5f) {
                                                                    val mutable = optimisticGroups.toMutableList()
                                                                    val item = mutable.removeAt(curListIdx)
                                                                    mutable.add(curListIdx - 1, item)
                                                                    optimisticGroups = mutable
                                                                    dragDeltaY += above.size.toFloat()
                                                                }
                                                            }

                                                            val vpStart = listState.layoutInfo.viewportStartOffset
                                                            val vpEnd = listState.layoutInfo.viewportEndOffset
                                                            if (draggedCenterY < vpStart + 48f) {
                                                                coroutineScope.launch { listState.scrollBy(-14f) }
                                                            } else if (draggedCenterY > vpEnd - 48f) {
                                                                coroutineScope.launch { listState.scrollBy(14f) }
                                                            }
                                                        },
                                                        onDragEnd = {
                                                            draggedKey = null
                                                            dragDeltaY = 0f
                                                            commitPending = true
                                                            val newPageIds = optimisticGroups.flatMap { g -> g.entries.map { it.page.pageId } }
                                                            currentOnReorder?.invoke(newPageIds)
                                                        },
                                                        onDragCancel = {
                                                            draggedKey = null
                                                            dragDeltaY = 0f
                                                        }
                                                    )
                                                }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.DragHandle,
                                                contentDescription = "Drag to reorder topic",
                                                tint = if (isDragged) goldAccent else textMuted.copy(alpha = 0.75f),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            // Flat Single-Page Mode: Reorder ANY individual physical page smoothly at 120fps
                            itemsIndexed(
                                items = displayedFlatPages,
                                key = { _, page -> "pg_${page.pageId}" }
                            ) { idx, page ->
                                val rowKey = "pg_${page.pageId}"
                                val isDragged = (draggedKey == rowKey)
                                val displayNum = idx + 1
                                val isActive = page.pageId == activePageId
                                val dateLabel = remember(page.modifiedAt) { dateFormatter.format(Date(page.modifiedAt)) }

                                IndexRowContainer(
                                    isDragged = isDragged,
                                    isActive = isActive,
                                    dragOffsetY = dragDeltaY,
                                    goldAccent = goldAccent,
                                    rowHoverBg = rowHoverBg,
                                    ruleLineColor = ruleLineColor,
                                    onClick = { onOpenPage(page.pageId) }
                                ) {
                                    Text(
                                        text = String.format(Locale.US, "%02d", displayNum),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        color = if (isActive) goldAccent else goldDeep,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        modifier = Modifier.width(gutterWidthDp)
                                    )
                                    Spacer(modifier = Modifier.width(gutterGapDp))

                                    Text(
                                        text = page.title.ifBlank { "Untitled ($displayNum)" },
                                        fontSize = 13.5.sp,
                                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                                        color = if (isActive) goldAccent else textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 6.dp)
                                    )

                                    Text(
                                        text = dateLabel,
                                        fontSize = 10.sp,
                                        color = textMuted,
                                        modifier = Modifier.padding(end = 4.dp)
                                    )

                                    if (onContinueTopic != null) {
                                        val baseTitle = extractBaseTopicTitle(page.title, displayNum)
                                        IconButton(
                                            onClick = { onContinueTopic(page.pageId, baseTitle, page.template) },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Add,
                                                contentDescription = "Insert continuation page next",
                                                tint = emeraldAccent,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }

                                    IconButton(
                                        onClick = { onRenamePageTopic(page) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Edit,
                                            contentDescription = "Rename Page",
                                            tint = textMuted,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }

                                    if (canDragReorder) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(32.dp)
                                                .pointerInput(rowKey) {
                                                    detectVerticalDragGestures(
                                                        onDragStart = {
                                                            draggedKey = rowKey
                                                            dragDeltaY = 0f
                                                        },
                                                        onVerticalDrag = { change, dragAmount ->
                                                            change.consume()
                                                            dragDeltaY += dragAmount
                                                            val visible = listState.layoutInfo.visibleItemsInfo
                                                            val curInfo = visible.firstOrNull { it.key == rowKey } ?: return@detectVerticalDragGestures
                                                            val curVisIdx = visible.indexOf(curInfo)
                                                            val curListIdx = optimisticFlatPages.indexOfFirst { "pg_${it.pageId}" == rowKey }
                                                            if (curListIdx < 0) return@detectVerticalDragGestures

                                                            val draggedCenterY = curInfo.offset + dragDeltaY + curInfo.size * 0.5f
                                                            if (dragDeltaY > 0f && curListIdx < optimisticFlatPages.lastIndex) {
                                                                val below = visible.getOrNull(curVisIdx + 1)
                                                                if (below != null && draggedCenterY > below.offset + below.size * 0.5f) {
                                                                    val mutable = optimisticFlatPages.toMutableList()
                                                                    val item = mutable.removeAt(curListIdx)
                                                                    mutable.add(curListIdx + 1, item)
                                                                    optimisticFlatPages = mutable
                                                                    dragDeltaY -= below.size.toFloat()
                                                                }
                                                            } else if (dragDeltaY < 0f && curListIdx > 0) {
                                                                val above = visible.getOrNull(curVisIdx - 1)
                                                                if (above != null && draggedCenterY < above.offset + above.size * 0.5f) {
                                                                    val mutable = optimisticFlatPages.toMutableList()
                                                                    val item = mutable.removeAt(curListIdx)
                                                                    mutable.add(curListIdx - 1, item)
                                                                    optimisticFlatPages = mutable
                                                                    dragDeltaY += above.size.toFloat()
                                                                }
                                                            }

                                                            val vpStart = listState.layoutInfo.viewportStartOffset
                                                            val vpEnd = listState.layoutInfo.viewportEndOffset
                                                            if (draggedCenterY < vpStart + 48f) {
                                                                coroutineScope.launch { listState.scrollBy(-14f) }
                                                            } else if (draggedCenterY > vpEnd - 48f) {
                                                                coroutineScope.launch { listState.scrollBy(14f) }
                                                            }
                                                        },
                                                        onDragEnd = {
                                                            draggedKey = null
                                                            dragDeltaY = 0f
                                                            commitPending = true
                                                            currentOnReorder?.invoke(optimisticFlatPages.map { it.pageId })
                                                        },
                                                        onDragCancel = {
                                                            draggedKey = null
                                                            dragDeltaY = 0f
                                                        }
                                                    )
                                                }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.DragHandle,
                                                contentDescription = "Drag to reorder page",
                                                tint = if (isDragged) goldAccent else textMuted.copy(alpha = 0.75f),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom A4 Footer (aligned strictly right of 76dp vertical red margin line!)
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Drag ≡ to reorder pages · Tap + to insert continuation next",
                        fontSize = 10.sp,
                        color = textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .padding(start = 70.dp, end = 8.dp)
                            .weight(1f)
                    )
                    if (sortedPages.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = rowHoverBg,
                            modifier = Modifier
                                .border(1.dp, ruleLineColor, RoundedCornerShape(8.dp))
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onOpenPage(sortedPages.first().pageId) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = "Turn to Page 1",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = goldAccent
                                )
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = null,
                                    tint = goldAccent,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Bottom-Right Corner Curl Peel Trigger
            if (sortedPages.isNotEmpty()) {
                Canvas(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(24.dp)
                        .clickable { onOpenPage(sortedPages.first().pageId) }
                ) {
                    val fold = size.width
                    val path = Path().apply {
                        moveTo(size.width - fold, size.height)
                        lineTo(size.width, size.height - fold)
                        lineTo(size.width - fold, size.height - fold)
                        close()
                    }
                    drawPath(path, color = goldAccent.copy(alpha = 0.25f))
                }
            }
        }
    }
}

@Composable
private fun IndexRowContainer(
    isDragged: Boolean,
    isActive: Boolean,
    dragOffsetY: Float,
    goldAccent: Color,
    rowHoverBg: Color,
    ruleLineColor: Color,
    onClick: () -> Unit,
    content: @Composable RowScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(if (isDragged) 20f else 0f)
            .graphicsLayer {
                translationY = if (isDragged) dragOffsetY else 0f
                scaleX = if (isDragged) 1.012f else 1f
                scaleY = if (isDragged) 1.012f else 1f
                shadowElevation = if (isDragged) 14f else 0f
            }
            .clip(RoundedCornerShape(6.dp))
            .background(
                when {
                    isDragged -> rowHoverBg
                    isActive -> goldAccent.copy(alpha = 0.09f)
                    else -> Color.Transparent
                }
            )
            .then(
                if (isDragged) Modifier.border(1.dp, goldAccent.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                else Modifier
            )
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
        HorizontalDivider(color = ruleLineColor.copy(alpha = 0.65f), thickness = 0.7.dp)
    }
}
