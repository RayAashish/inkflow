package com.antigravity.note.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AllInclusive
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FirstPage
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.antigravity.note.document.model.PaperTemplate
import com.antigravity.note.library.db.FolderEntity
import com.antigravity.note.library.db.NotebookEntity
import com.antigravity.note.library.db.PageEntity
import com.antigravity.note.ui.icon.IconCatalog
import com.antigravity.note.ui.icon.IconPickerDialog

private fun parseFolderColorOrDefault(hex: String?, fallback: Color): Color {
    if (hex.isNullOrBlank()) return fallback
    return try {
        Color(android.graphics.Color.parseColor(hex))
    } catch (_: Exception) {
        fallback
    }
}

private fun getDescendantFolderIds(folderId: String, folders: List<FolderEntity>): Set<String> {
    val visited = mutableSetOf<String>()
    fun dfs(curId: String) {
        for (f in folders) {
            if (f.parentFolderId == curId && visited.add(f.folderId)) {
                dfs(f.folderId)
            }
        }
    }
    dfs(folderId)
    return visited
}

fun layoutModeDisplayBadge(layoutMode: String): String {
    return when (layoutMode) {
        "BOOK_INFINITE" -> "∞ Book + Infinite"
        "FIXED_A4" -> "📄 Plain A4"
        "INFINITE" -> "🗺 Free Infinite"
        else -> "📖 Book A4"
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryHubScreen(
    folders: List<FolderEntity>,
    notebooks: List<NotebookEntity>,
    pages: List<PageEntity>,
    trashPages: List<PageEntity>,
    activeNotebookId: String?,
    activePageId: String?,
    isDarkMode: Boolean,
    dueReviewCount: Int,
    folderStack: List<String>,
    onFolderStackChanged: (List<String>) -> Unit,
    isResumeLastPage: Boolean,
    onToggleResumeLastPage: (Boolean) -> Unit,
    defaultNewNotebookLayoutMode: String,
    onCloseHub: () -> Unit,
    onOpenNotebook: (notebook: NotebookEntity, resumeLastPage: Boolean) -> Unit,
    onOpenNotebookIndex: (notebookId: String) -> Unit,
    onOpenPage: (notebookId: String, pageId: String) -> Unit,
    onExportNotebookPdf: (notebookId: String) -> Unit,
    onOpenQuickSwitcher: () -> Unit,
    onOpenReviewToday: () -> Unit,
    onOpenBackupSettings: () -> Unit,
    onOpenLocalBackupSettings: () -> Unit,
    onImportNotesRequest: () -> Unit,
    onOpenSettings: () -> Unit,
    onCreateFolder: (name: String, parentFolderId: String?, iconKey: String?, colorHex: String?) -> Unit,
    onUpdateFolder: (folderId: String, name: String, iconKey: String?, colorHex: String?) -> Unit,
    onDeleteFolder: (folderId: String) -> Unit,
    onCreateNotebook: (title: String, folderId: String?, iconKey: String?, layoutMode: String) -> Unit,
    onUpdateNotebookMeta: (notebookId: String, title: String, iconKey: String?, layoutMode: String) -> Unit,
    onMoveNotebook: (notebookId: String, targetFolderId: String?) -> Unit,
    onToggleNotebookStar: (notebookId: String, isStarred: Boolean) -> Unit,
    onDeleteNotebook: (notebookId: String) -> Unit,
    onCreateGeneralPage: (notebookId: String, title: String, template: PaperTemplate) -> Unit,
    onCreateProblemPage: (notebookId: String, title: String, url: String, diff: String, tags: String) -> Unit,
    onRenamePage: (pageId: String, newTitle: String) -> Unit,
    onMovePageToTrash: (pageId: String) -> Unit,
    onRestorePageFromTrash: (pageId: String) -> Unit,
    onDeletePagePermanently: (pageId: String) -> Unit,
    onEmptyTrash: () -> Unit,
    onImportPdfPagesIntoNotebook: ((notebookId: String) -> Unit)? = null,
    onImportImagePagesIntoNotebook: ((notebookId: String) -> Unit)? = null,
    onToggleDarkMode: ((Boolean) -> Unit)? = null,
    recentNotebooksLimit: Int = 1,
    onRecentNotebooksLimitChanged: ((Int) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    // Luminous Liquid-Glass Palette (Aurora Sapphire, Teal Mint & Indigo over Translucent Frost)
    val pageBg = if (isDarkMode) Color(0xFF090E1A) else Color(0xFFF1F6FD)
    val headerBg = if (isDarkMode) Color(0xEA0D1526) else Color(0xEA10192D)
    val cardBg = if (isDarkMode) Color(0xBF152035) else Color(0xD4FFFFFF)
    val subtleTileBg = if (isDarkMode) Color(0x991A2742) else Color(0xB8F8FBFF)
    val textPrimary = if (isDarkMode) Color(0xFFF1F5F9) else Color(0xFF0F172A)
    val textSecondary = if (isDarkMode) Color(0xFF94A3B8) else Color(0xFF52637A)
    val subtleBorder = if (isDarkMode) Color(0x3D64748B) else Color(0xCCFFFFFF)
    val glassSpecularBrush = Brush.linearGradient(
        if (isDarkMode) {
            listOf(Color(0x45FFFFFF), Color(0x3838BDF8), Color(0x33818CF8))
        } else {
            listOf(Color(0xFFFFFFFF), Color(0x6693C5FD), Color(0x48A78BFA))
        }
    )
    val primaryAccent = Color(0xFF2563EB)
    val secondaryAccent = Color(0xFF0D9488)

    var browsingNotebookId by remember { mutableStateOf<String?>(null) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var creatingSubfolderIn by remember { mutableStateOf<FolderEntity?>(null) }
    var editingFolder by remember { mutableStateOf<FolderEntity?>(null) }

    var showCreateNotebookDialog by remember { mutableStateOf(false) }
    var creatingNotebookInFolderId by remember { mutableStateOf<String?>(null) }
    var editingNotebook by remember { mutableStateOf<NotebookEntity?>(null) }
    var movingNotebook by remember { mutableStateOf<NotebookEntity?>(null) }
    var notebookToDelete by remember { mutableStateOf<NotebookEntity?>(null) }

    var creatingPageInNotebook by remember { mutableStateOf<NotebookEntity?>(null) }
    var renamingPage by remember { mutableStateOf<PageEntity?>(null) }
    var showTrashDialog by remember { mutableStateOf(false) }
    var filterStarredOnly by remember { mutableStateOf(false) }
    var showAllRecentNotebooks by remember { mutableStateOf(false) }

    val folderById = remember(folders) { folders.associateBy { it.folderId } }
    val notebookById = remember(notebooks) { notebooks.associateBy { it.notebookId } }
    val pagesByNotebook = remember(pages) { pages.groupBy { it.notebookId } }

    LaunchedEffect(folders, notebooks) {
        if (folderStack.isNotEmpty()) {
            val valid = folderStack.filter { folderById.containsKey(it) }
            if (valid != folderStack) {
                onFolderStackChanged(valid)
            }
        }
        if (browsingNotebookId != null && !notebookById.containsKey(browsingNotebookId)) {
            browsingNotebookId = null
        }
    }

    val currentFolderId = folderStack.lastOrNull()
    val activeFolder = currentFolderId?.let { folderById[it] }
    val activeBrowseNotebook = browsingNotebookId?.let { notebookById[it] }

    val activeBrand = activeFolder?.let {
        resolveBrandTag(it.name, it.iconKey, isFolder = true, isSubject = it.parentFolderId == null)
    }
    val activeFolderAccent = activeFolder?.let {
        parseFolderColorOrDefault(it.colorHex, activeBrand?.iconTint ?: Color(0xFF16A34A))
    } ?: Color(0xFF4F46E5)

    fun totalNotebooksInTree(folderId: String): Int {
        val ids = getDescendantFolderIds(folderId, folders) + folderId
        return notebooks.count { it.folderId in ids }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(pageBg)
            .background(
                Brush.radialGradient(
                    colors = if (isDarkMode) {
                        listOf(Color(0x332563EB), Color(0x1806B6D4), Color.Transparent)
                    } else {
                        listOf(Color(0x3D60A5FA), Color(0x2038BDF8), Color.Transparent)
                    },
                    center = androidx.compose.ui.geometry.Offset(180f, 180f),
                    radius = 1350f
                )
            )
            .background(
                Brush.radialGradient(
                    colors = if (isDarkMode) {
                        listOf(Color(0x2E7C3AED), Color(0x1410B981), Color.Transparent)
                    } else {
                        listOf(Color(0x30A78BFA), Color(0x1A2DD4BF), Color.Transparent)
                    },
                    center = androidx.compose.ui.geometry.Offset(1750f, 2200f),
                    radius = 1550f
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // ================= TOP FROSTED LIQUID HEADER BAR =================
            // Responsive layout: stacks cleanly into 2 rows on phones (< 720dp) so the title
            // never gets crushed to 0dp width by the horizontalScroll action pills row.
            Surface(
                color = headerBg,
                border = BorderStroke(1.dp, Brush.horizontalGradient(listOf(Color(0x2838BDF8), Color(0x30FFFFFF), Color(0x28818CF8)))),
                shadowElevation = 6.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val isCompactHeader = maxWidth < 720.dp

                    val headerBrandBlock: @Composable (Modifier) -> Unit = { mod ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = mod
                        ) {
                            IconButton(
                                onClick = {
                                    when {
                                        browsingNotebookId != null -> browsingNotebookId = null
                                        folderStack.isNotEmpty() -> onFolderStackChanged(folderStack.dropLast(1))
                                        else -> onCloseHub()
                                    }
                                },
                                modifier = Modifier.size(if (isCompactHeader) 36.dp else 44.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = Color.White
                                )
                            }

                            Spacer(modifier = Modifier.width(4.dp))

                            if (activeBrowseNotebook != null) {
                                val nbBrand = resolveBrandTag(activeBrowseNotebook.title, activeBrowseNotebook.iconKey, isFolder = false, isSubject = false)
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(nbBrand.badgeBg),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (nbBrand.emoji != null) {
                                        Text(nbBrand.emoji, fontSize = 17.sp)
                                    } else {
                                        Icon(nbBrand.icon, contentDescription = null, tint = nbBrand.iconTint, modifier = Modifier.size(19.dp))
                                    }
                                }
                                Spacer(modifier = Modifier.width(9.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = activeBrowseNotebook.title,
                                        fontSize = if (isCompactHeader) 16.sp else 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val pgCount = pagesByNotebook[activeBrowseNotebook.notebookId]?.size ?: activeBrowseNotebook.pageCount
                                    Text(
                                        text = "$pgCount pages • ${layoutModeDisplayBadge(activeBrowseNotebook.pageLayoutMode)}",
                                        fontSize = 11.sp,
                                        color = Color(0xFF94A3B8),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            } else if (activeFolder != null && activeBrand != null) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(activeFolderAccent.copy(alpha = 0.22f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (activeBrand.emoji != null) {
                                        Text(activeBrand.emoji, fontSize = 17.sp)
                                    } else {
                                        Icon(activeBrand.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp))
                                    }
                                }
                                Spacer(modifier = Modifier.width(9.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = activeFolder.name,
                                        fontSize = if (isCompactHeader) 16.sp else 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val directNbCount = notebooks.count { it.folderId == activeFolder.folderId }
                                    Text(
                                        text = "$directNbCount direct books • Study Folder",
                                        fontSize = 11.sp,
                                        color = Color(0xFF94A3B8),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            } else {
                                Icon(
                                    painter = painterResource(id = com.antigravity.note.R.drawable.ic_app_symbol),
                                    contentDescription = "InkFlow Logo",
                                    tint = Color.Unspecified,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                                Spacer(modifier = Modifier.width(9.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "InkFlow",
                                        fontSize = if (isCompactHeader) 17.sp else 19.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${folders.size} folders • ${notebooks.size} books",
                                        fontSize = 11.sp,
                                        color = Color(0xFF94A3B8),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    val primaryCtaButton: @Composable () -> Unit = {
                        Button(
                            onClick = {
                                if (activeBrowseNotebook != null) {
                                    creatingPageInNotebook = activeBrowseNotebook
                                } else {
                                    creatingNotebookInFolderId = currentFolderId
                                    showCreateNotebookDialog = true
                                }
                            },
                            shape = RoundedCornerShape(11.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                            contentPadding = PaddingValues(horizontal = if (isCompactHeader) 10.dp else 12.dp, vertical = 6.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = when {
                                    activeBrowseNotebook != null -> if (isCompactHeader) "Page" else "Add Page"
                                    activeFolder != null -> if (isCompactHeader) "Book" else "New Book Here"
                                    else -> if (isCompactHeader) "New" else "New Notebook"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }

                    val actionPillsStrip: @Composable (Modifier, Boolean) -> Unit = { mod, includeCta ->
                        Row(
                            modifier = mod.horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (activeNotebookId != null) {
                                Surface(
                                    shape = RoundedCornerShape(11.dp),
                                    color = Color(0x521E3A8A),
                                    border = BorderStroke(1.dp, Color(0x6660A5FA)),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(11.dp))
                                        .clickable { onCloseHub() }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(Icons.Default.Edit, contentDescription = null, tint = Color(0xFF7DD3FC), modifier = Modifier.size(14.dp))
                                        Text(if (isCompactHeader) "Canvas" else "Back to Canvas", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
                                    }
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(11.dp),
                                color = Color(0x3DF59E0B),
                                border = BorderStroke(1.dp, Color(0x66FCD34D)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(11.dp))
                                    .clickable { onOpenReviewToday() }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Default.Schedule, contentDescription = null, tint = Color(0xFFFCD34D), modifier = Modifier.size(15.dp))
                                    Text("Review ($dueReviewCount)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFFEF3C7), maxLines = 1)
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(11.dp),
                                color = Color(0x3D8B5CF6),
                                border = BorderStroke(1.dp, Color(0x66C4B5FD)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(11.dp))
                                    .clickable { onOpenQuickSwitcher() }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Default.Search, contentDescription = null, tint = Color(0xFFC4B5FD), modifier = Modifier.size(15.dp))
                                    Text("Search", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFEDE9FE), maxLines = 1)
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(11.dp),
                                color = if (isResumeLastPage) Color(0x3D10B981) else Color(0x26FFFFFF),
                                border = BorderStroke(1.dp, if (isResumeLastPage) Color(0x706EE7B7) else Color(0x45FFFFFF)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(11.dp))
                                    .clickable { onToggleResumeLastPage(!isResumeLastPage) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isResumeLastPage) Icons.Default.AutoStories else Icons.Default.FirstPage,
                                        contentDescription = null,
                                        tint = if (isResumeLastPage) Color(0xFF6EE7B7) else Color(0xFFCBD5E1),
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = if (isResumeLastPage) "Resume: Last Page" else "Start: Page 1",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isResumeLastPage) Color(0xFFD1FAE5) else Color(0xFFF1F5F9),
                                        maxLines = 1
                                    )
                                }
                            }

                            if (includeCta) {
                                primaryCtaButton()
                            }
                        }
                    }

                    if (isCompactHeader) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                headerBrandBlock(Modifier.weight(1f))
                                primaryCtaButton()
                            }
                            actionPillsStrip(Modifier.fillMaxWidth(), false)
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            headerBrandBlock(Modifier.widthIn(min = 160.dp, max = 260.dp))
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                actionPillsStrip(Modifier, true)
                            }
                        }
                    }
                }
            }

            // ================= MAIN BODY =================
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isPhoneWidth = maxWidth < 600.dp
                val isLargeTablet = maxWidth >= 1000.dp
                val gridMinCellSize = when {
                    maxWidth < 420.dp -> 140.dp
                    maxWidth < 900.dp -> 158.dp
                    else -> 176.dp
                }
                val gridHPadding = if (isPhoneWidth) 12.dp else if (isLargeTablet) 28.dp else 20.dp
                val gridSpacing = if (isPhoneWidth) 12.dp else 16.dp

            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = gridMinCellSize),
                contentPadding = PaddingValues(horizontal = gridHPadding, vertical = if (isPhoneWidth) 12.dp else 16.dp),
                horizontalArrangement = Arrangement.spacedBy(gridSpacing),
                verticalArrangement = Arrangement.spacedBy(gridSpacing),
                modifier = Modifier.fillMaxSize()
            ) {
                // 1. Breadcrumb Trail + Quick Utility Bar (stacks cleanly on phones < 680dp)
                item(span = { GridItemSpan(maxLineSpan) }) {
                    val breadcrumbTrail: @Composable (Modifier) -> Unit = { mod ->
                        Row(
                            modifier = mod.horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(if (folderStack.isEmpty() && activeBrowseNotebook == null) Color(0xFF0D9488).copy(alpha = 0.16f) else cardBg)
                                    .border(
                                        1.dp,
                                        if (folderStack.isEmpty() && activeBrowseNotebook == null) Color(0xFF0D9488).copy(alpha = 0.45f) else subtleBorder,
                                        RoundedCornerShape(9.dp)
                                    )
                                    .clickable {
                                        browsingNotebookId = null
                                        onFolderStackChanged(emptyList())
                                    }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Home, contentDescription = null, tint = if (folderStack.isEmpty() && activeBrowseNotebook == null) secondaryAccent else textSecondary, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Library", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = textPrimary)
                            }

                            folderStack.forEachIndexed { idx, fId ->
                                val f = folderById[fId] ?: return@forEachIndexed
                                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = textSecondary, modifier = Modifier.size(16.dp))
                                val brand = resolveBrandTag(f.name, f.iconKey, isFolder = true, isSubject = f.parentFolderId == null)
                                val fColor = parseFolderColorOrDefault(f.colorHex, brand.iconTint)
                                val isCurrentCrumb = idx == folderStack.lastIndex && activeBrowseNotebook == null
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isCurrentCrumb) fColor.copy(alpha = 0.14f) else cardBg)
                                        .border(1.dp, if (isCurrentCrumb) fColor.copy(alpha = 0.45f) else subtleBorder, RoundedCornerShape(8.dp))
                                        .clickable {
                                            browsingNotebookId = null
                                            onFolderStackChanged(folderStack.take(idx + 1))
                                        }
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (brand.emoji != null) {
                                        Text(brand.emoji, fontSize = 12.sp)
                                    } else {
                                        Icon(brand.icon, contentDescription = null, tint = fColor, modifier = Modifier.size(13.dp))
                                    }
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = f.name,
                                        fontSize = 12.sp,
                                        fontWeight = if (isCurrentCrumb) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isCurrentCrumb) fColor else textPrimary
                                    )
                                }
                            }

                            if (activeBrowseNotebook != null) {
                                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = textSecondary, modifier = Modifier.size(16.dp))
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color(0xFF4F46E5).copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, Color(0xFF4F46E5).copy(alpha = 0.45f))
                                ) {
                                    Text(
                                        text = activeBrowseNotebook.title,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF4F46E5),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }

                    val utilityChips: @Composable (Modifier) -> Unit = { mod ->
                        Row(
                            modifier = mod.horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            HubMiniChip(Icons.Default.Cloud, "Drive", cardBg, subtleBorder, textPrimary, onOpenBackupSettings)
                            HubMiniChip(Icons.Default.Storage, "Local", cardBg, subtleBorder, textPrimary, onOpenLocalBackupSettings)
                            HubMiniChip(Icons.Default.UploadFile, "Import", cardBg, subtleBorder, textPrimary, onImportNotesRequest)
                            if (onToggleDarkMode != null) {
                                HubMiniChip(
                                    icon = if (isDarkMode) Icons.Default.LightMode else Icons.Default.DarkMode,
                                    label = if (isDarkMode) "Light" else "Dark",
                                    bg = cardBg,
                                    borderColor = subtleBorder,
                                    contentColor = if (isDarkMode) Color(0xFFFCD34D) else Color(0xFF1E293B),
                                    onClick = { onToggleDarkMode(!isDarkMode) }
                                )
                            }
                            HubMiniChip(
                                icon = Icons.Default.Delete,
                                label = if (trashPages.isNotEmpty()) "Trash (${trashPages.size})" else "Trash",
                                bg = if (trashPages.isNotEmpty()) Color(0xFFFEE2E2) else cardBg,
                                borderColor = if (trashPages.isNotEmpty()) Color(0xFFFCA5A5) else subtleBorder,
                                contentColor = if (trashPages.isNotEmpty()) Color(0xFFDC2626) else textPrimary,
                                onClick = { showTrashDialog = true }
                            )
                            HubMiniChip(Icons.Default.Settings, "Prefs", cardBg, subtleBorder, textPrimary, onOpenSettings)
                        }
                    }

                    if (isPhoneWidth) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            breadcrumbTrail(Modifier.fillMaxWidth())
                            utilityChips(Modifier.fillMaxWidth())
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            breadcrumbTrail(Modifier.weight(1f))
                            utilityChips(Modifier)
                        }
                    }
                }

                // ================= VIEW A: INSIDE NOTEBOOK (Pages & Problem Links) =================
                if (activeBrowseNotebook != null) {
                    val nbPages = (pagesByNotebook[activeBrowseNotebook.notebookId] ?: emptyList()).sortedBy { it.pageIndex }

                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Card(
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF2563EB).copy(alpha = if (isDarkMode) 0.16f else 0.10f)),
                            border = BorderStroke(
                                1.25.dp,
                                Brush.linearGradient(
                                    listOf(
                                        if (isDarkMode) Color(0x5093C5FD) else Color(0xCCFFFFFF),
                                        Color(0xFF3B82F6).copy(alpha = 0.42f)
                                    )
                                )
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(if (isPhoneWidth) 14.dp else 18.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = activeBrowseNotebook.title,
                                        fontSize = if (isPhoneWidth) 18.sp else 20.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = textPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${nbPages.size} pages · ${layoutModeDisplayBadge(activeBrowseNotebook.pageLayoutMode)}",
                                        fontSize = 13.sp,
                                        color = textSecondary
                                    )
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { onOpenNotebookIndex(activeBrowseNotebook.notebookId) },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Book Index", fontSize = 12.5.sp)
                                    }
                                    OutlinedButton(
                                        onClick = { onExportNotebookPdf(activeBrowseNotebook.notebookId) },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Export PDF", fontSize = 12.5.sp)
                                    }
                                    if (onImportPdfPagesIntoNotebook != null) {
                                        OutlinedButton(
                                            onClick = { onImportPdfPagesIntoNotebook(activeBrowseNotebook.notebookId) },
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("PDF → Pages", fontSize = 12.5.sp)
                                        }
                                    }
                                    if (onImportImagePagesIntoNotebook != null) {
                                        OutlinedButton(
                                            onClick = { onImportImagePagesIntoNotebook(activeBrowseNotebook.notebookId) },
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Photos → Pages", fontSize = 12.5.sp)
                                        }
                                    }
                                    Button(
                                        onClick = { creatingPageInNotebook = activeBrowseNotebook },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4F46E5)),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("New Note / Problem", fontSize = 12.5.sp)
                                    }
                                }
                            }
                        }
                    }

                    items(nbPages, key = { it.pageId }, span = { GridItemSpan(if (maxLineSpan > 1) 2 else 1) }) { page ->
                        val isActivePg = page.pageId == activePageId
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = cardBg),
                            border = BorderStroke(
                                if (isActivePg) 2.dp else 1.dp,
                                if (isActivePg) Color(0xFFF59E0B) else subtleBorder
                            ),
                            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenPage(activeBrowseNotebook.notebookId, page.pageId) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (page.isProblemPage) Color(0xFFEDE9FE) else Color(0xFFDBEAFE)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "P${page.pageIndex + 1}",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = if (page.isProblemPage) Color(0xFF6D28D9) else Color(0xFF1D4ED8)
                                        )
                                    }
                                    Column {
                                        Text(
                                            text = page.title.ifBlank { "Page ${page.pageIndex + 1}" },
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            color = textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = if (page.isProblemPage) "DSA Problem" else page.template,
                                                fontSize = 11.sp,
                                                color = textSecondary
                                            )
                                            if (page.isProblemPage && !page.difficulty.isNullOrBlank()) {
                                                val diffColor = when (page.difficulty?.lowercase()) {
                                                    "easy" -> Color(0xFF16A34A)
                                                    "hard" -> Color(0xFFDC2626)
                                                    else -> Color(0xFFD97706)
                                                }
                                                Text(
                                                    text = "• ${page.difficulty}",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = diffColor
                                                )
                                            }
                                            if (isActivePg) {
                                                Text("• Open", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFFF59E0B))
                                            }
                                        }
                                    }
                                }
                                Row {
                                    IconButton(onClick = { renamingPage = page }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Default.Edit, contentDescription = "Rename", tint = textSecondary, modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(onClick = { onMovePageToTrash(page.pageId) }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Default.Delete, contentDescription = "Trash", tint = Color(0xFFEF4444), modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                } else if (activeFolder != null) {
                    // ================= VIEW B: INSIDE FOLDER (matches Spring Boot screenshot!) =================
                    val directBooks = notebooks.filter { it.folderId == activeFolder.folderId }
                    val descendantIds = getDescendantFolderIds(activeFolder.folderId, folders)
                    val totalTreeBooks = notebooks.count { it.folderId == activeFolder.folderId || it.folderId in descendantIds }
                    val directSubfolders = folders.filter { it.parentFolderId == activeFolder.folderId }
                    val fBrand = activeBrand ?: resolveBrandTag(activeFolder.name, activeFolder.iconKey, isFolder = true, isSubject = false)

                    // Banner Card
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Card(
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(containerColor = activeFolderAccent.copy(alpha = if (isDarkMode) 0.16f else 0.10f)),
                            border = BorderStroke(
                                1.25.dp,
                                Brush.linearGradient(
                                    listOf(
                                        if (isDarkMode) Color(0x48FFFFFF) else Color(0xCCFFFFFF),
                                        activeFolderAccent.copy(alpha = 0.45f)
                                    )
                                )
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(if (isPhoneWidth) 14.dp else 18.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    Box(
                                        modifier = Modifier
                                            .size(if (isPhoneWidth) 46.dp else 54.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(activeFolderAccent.copy(alpha = 0.18f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (fBrand.emoji != null) {
                                            Text(fBrand.emoji, fontSize = if (isPhoneWidth) 24.sp else 28.sp)
                                        } else {
                                            Icon(fBrand.icon, contentDescription = null, tint = activeFolderAccent, modifier = Modifier.size(if (isPhoneWidth) 24.dp else 28.dp))
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = activeFolder.name,
                                            fontSize = if (isPhoneWidth) 18.sp else 20.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = textPrimary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${directBooks.size} direct books • ${directSubfolders.size} subtopics • $totalTreeBooks total",
                                            fontSize = 12.5.sp,
                                            color = textSecondary
                                        )
                                    }
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { editingFolder = activeFolder },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Edit Folder", fontSize = 12.5.sp)
                                    }
                                    Button(
                                        onClick = {
                                            creatingNotebookInFolderId = activeFolder.folderId
                                            showCreateNotebookDialog = true
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = activeFolderAccent),
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("New Book Here", fontSize = 12.5.sp)
                                    }
                                }
                            }
                        }
                    }

                    // Subtopics & Subfolders Header
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Subtopics & Subfolders (${directSubfolders.size})",
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = textPrimary
                                )
                                Text(
                                    text = "Organize chapters, frameworks, and specific modules",
                                    fontSize = 12.sp,
                                    color = textSecondary
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    creatingSubfolderIn = activeFolder
                                    showCreateFolderDialog = true
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = activeFolderAccent),
                                modifier = Modifier.height(34.dp)
                            ) {
                                Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("New Subfolder", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    // "+ Subfolder" square card
                    item {
                        Card(
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(containerColor = subtleTileBg),
                            border = BorderStroke(1.25.dp, glassSpecularBrush),
                            elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clickable {
                                    creatingSubfolderIn = activeFolder
                                    showCreateFolderDialog = true
                                }
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(
                                        modifier = Modifier
                                            .size(50.dp)
                                            .clip(CircleShape)
                                            .background(activeFolderAccent),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text("+ Subfolder", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = activeFolderAccent, textAlign = TextAlign.Center)
                                    Text("Custom Logos", fontSize = 10.sp, color = textSecondary, textAlign = TextAlign.Center)
                                }
                            }
                        }
                    }

                    // Direct Subfolder cards
                    items(directSubfolders, key = { it.folderId }) { subfolder ->
                        val subBrand = resolveBrandTag(subfolder.name, subfolder.iconKey, isFolder = true, isSubject = false)
                        val subColor = parseFolderColorOrDefault(subfolder.colorHex, subBrand.iconTint)
                        val subTotal = totalNotebooksInTree(subfolder.folderId)
                        FolderGridSquareCard(
                            folder = subfolder,
                            brand = subBrand,
                            accentColor = subColor,
                            bookCount = subTotal,
                            subfolderCount = folders.count { it.parentFolderId == subfolder.folderId },
                            cardBg = cardBg,
                            editBg = subtleTileBg,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            onClick = { onFolderStackChanged(folderStack + subfolder.folderId) },
                            onEdit = { editingFolder = subfolder }
                        )
                    }

                    // Books Section Header
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Column {
                            Text(
                                text = "Notebooks in ${activeFolder.name} (${directBooks.size})",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = textPrimary
                            )
                            Text(
                                text = "Real-World Book A4 or Book + Infinite notebooks assigned to this folder",
                                fontSize = 12.sp,
                                color = textSecondary
                            )
                        }
                    }

                    // "+ New Notebook" 2-span card
                    item(span = { GridItemSpan(if (maxLineSpan > 1) 2 else 1) }) {
                        Card(
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = cardBg),
                            border = BorderStroke(1.25.dp, glassSpecularBrush),
                            elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(152.dp)
                                .clickable {
                                    creatingNotebookInFolderId = activeFolder.folderId
                                    showCreateNotebookDialog = true
                                }
                        ) {
                            Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(activeFolderAccent.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null, tint = activeFolderAccent, modifier = Modifier.size(24.dp))
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text("+ New Notebook", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = activeFolderAccent)
                                    Text("Add directly into ${activeFolder.name}", fontSize = 11.sp, color = textSecondary)
                                }
                            }
                        }
                    }

                    // Direct Notebook Cards
                    items(directBooks, key = { it.notebookId }, span = { GridItemSpan(if (maxLineSpan > 1) 2 else 1) }) { nb ->
                        val nbPagesList = pagesByNotebook[nb.notebookId] ?: emptyList()
                        NotebookGridCard(
                            notebook = nb,
                            folder = activeFolder,
                            parentFolder = activeFolder.parentFolderId?.let { folderById[it] },
                            pageCount = maxOf(nb.pageCount, nbPagesList.size),
                            isActive = nb.notebookId == activeNotebookId,
                            isResumeLastPage = isResumeLastPage,
                            cardBg = cardBg,
                            subtleBorder = subtleBorder,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            onOpen = { onOpenNotebook(nb, isResumeLastPage) },
                            onRestartPage1 = { onOpenNotebook(nb.copy(lastPageIndex = 0), false) },
                            onOpenIndex = { onOpenNotebookIndex(nb.notebookId) },
                            onBrowsePages = { browsingNotebookId = nb.notebookId },
                            onExportPdf = { onExportNotebookPdf(nb.notebookId) },
                            onToggleStar = { onToggleNotebookStar(nb.notebookId, !nb.isStarred) },
                            onEdit = { editingNotebook = nb },
                            onMove = { movingNotebook = nb },
                            onDelete = { notebookToDelete = nb }
                        )
                    }
                } else {
                    // ================= VIEW C: MAIN LIBRARY ROOT (Folders Grid + Customizable Recent Notebooks) =================
                    val rootFolders = folders.filter { it.parentFolderId == null }
                    val baseNotebooks = if (filterStarredOnly) notebooks.filter { it.isStarred } else notebooks
                    val sortedRecent = baseNotebooks.sortedWith(
                        compareByDescending<NotebookEntity> { it.notebookId == activeNotebookId }
                            .thenByDescending { it.modifiedAt }
                    )
                    val safeLimit = recentNotebooksLimit.coerceIn(1, 20)
                    val displayedNotebooks = if (showAllRecentNotebooks) sortedRecent else sortedRecent.take(safeLimit)

                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Study Folders", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = textPrimary)
                                Text("Tap any folder to explore nested topics, subtopics & notebooks", fontSize = 12.sp, color = textSecondary)
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    creatingSubfolderIn = null
                                    showCreateFolderDialog = true
                                },
                                shape = RoundedCornerShape(11.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                                modifier = Modifier.height(34.dp)
                            ) {
                                Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("New Folder", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    // "+ New Folder" square card
                    item {
                        Card(
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(containerColor = subtleTileBg),
                            border = BorderStroke(1.25.dp, glassSpecularBrush),
                            elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clickable {
                                    creatingSubfolderIn = null
                                    showCreateFolderDialog = true
                                }
                        ) {
                            Box(modifier = Modifier.fillMaxSize().padding(14.dp), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(
                                        modifier = Modifier
                                            .size(52.dp)
                                            .clip(CircleShape)
                                            .background(
                                                Brush.linearGradient(listOf(Color(0xFF2563EB), Color(0xFF06B6D4)))
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text("+ New Folder", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = primaryAccent, textAlign = TextAlign.Center)
                                    Text("100+ Logos & Colors", fontSize = 11.sp, color = textSecondary, textAlign = TextAlign.Center)
                                }
                            }
                        }
                    }

                    items(rootFolders, key = { it.folderId }) { folder ->
                        val brand = resolveBrandTag(folder.name, folder.iconKey, isFolder = true, isSubject = true)
                        val fColor = parseFolderColorOrDefault(folder.colorHex, brand.iconTint)
                        val bookCount = totalNotebooksInTree(folder.folderId)
                        FolderGridSquareCard(
                            folder = folder,
                            brand = brand,
                            accentColor = fColor,
                            bookCount = bookCount,
                            subfolderCount = folders.count { it.parentFolderId == folder.folderId },
                            cardBg = cardBg,
                            editBg = subtleTileBg,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            onClick = { onFolderStackChanged(listOf(folder.folderId)) },
                            onEdit = { editingFolder = folder }
                        )
                    }

                    // Section Header: Recent (customizable 1..20, default 1)
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Spacer(modifier = Modifier.height(10.dp))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.widthIn(min = 180.dp, max = 460.dp)) {
                                Text(
                                    text = if (showAllRecentNotebooks) "All Notebooks (${sortedRecent.size})" else "Recent (${displayedNotebooks.size} of ${sortedRecent.size})",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = textPrimary
                                )
                                Text(
                                    text = if (showAllRecentNotebooks) "Showing all notebooks across folders" else "Showing latest $safeLimit · customize limit (1–20) or explore folders above",
                                    fontSize = 12.sp,
                                    color = textSecondary
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (onRecentNotebooksLimitChanged != null && !showAllRecentNotebooks) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = cardBg,
                                        border = BorderStroke(1.dp, subtleBorder)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                        ) {
                                            IconButton(
                                                onClick = { onRecentNotebooksLimitChanged((safeLimit - 1).coerceAtLeast(1)) },
                                                enabled = safeLimit > 1,
                                                modifier = Modifier.size(26.dp)
                                            ) {
                                                Icon(Icons.Default.Remove, contentDescription = "Decrease recent limit", tint = textPrimary, modifier = Modifier.size(15.dp))
                                            }
                                            Text(
                                                text = "$safeLimit",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = textPrimary,
                                                modifier = Modifier.padding(horizontal = 6.dp)
                                            )
                                            IconButton(
                                                onClick = { onRecentNotebooksLimitChanged((safeLimit + 1).coerceAtMost(20)) },
                                                enabled = safeLimit < 20,
                                                modifier = Modifier.size(26.dp)
                                            ) {
                                                Icon(Icons.Default.Add, contentDescription = "Increase recent limit", tint = textPrimary, modifier = Modifier.size(15.dp))
                                            }
                                        }
                                    }
                                }
                                if (sortedRecent.size > safeLimit) {
                                    FilterChip(
                                        selected = showAllRecentNotebooks,
                                        onClick = { showAllRecentNotebooks = !showAllRecentNotebooks },
                                        label = { Text(if (showAllRecentNotebooks) "Recent ($safeLimit)" else "Show All", fontSize = 12.sp) }
                                    )
                                }
                                FilterChip(
                                    selected = filterStarredOnly,
                                    onClick = { filterStarredOnly = !filterStarredOnly },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (filterStarredOnly) Icons.Default.Star else Icons.Default.StarBorder,
                                            contentDescription = null,
                                            tint = if (filterStarredOnly) Color(0xFFF59E0B) else textSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    label = { Text("Starred", fontSize = 12.sp) }
                                )
                            }
                        }
                    }

                    items(displayedNotebooks, key = { it.notebookId }, span = { GridItemSpan(if (maxLineSpan > 1) 2 else 1) }) { nb ->
                        val assignedFolder = nb.folderId?.let { folderById[it] }
                        val parentFolder = assignedFolder?.parentFolderId?.let { folderById[it] }
                        val nbPagesList = pagesByNotebook[nb.notebookId] ?: emptyList()
                        NotebookGridCard(
                            notebook = nb,
                            folder = assignedFolder,
                            parentFolder = parentFolder,
                            pageCount = maxOf(nb.pageCount, nbPagesList.size),
                            isActive = nb.notebookId == activeNotebookId,
                            isResumeLastPage = isResumeLastPage,
                            cardBg = cardBg,
                            subtleBorder = subtleBorder,
                            textPrimary = textPrimary,
                            textSecondary = textSecondary,
                            onOpen = { onOpenNotebook(nb, isResumeLastPage) },
                            onRestartPage1 = { onOpenNotebook(nb.copy(lastPageIndex = 0), false) },
                            onOpenIndex = { onOpenNotebookIndex(nb.notebookId) },
                            onBrowsePages = { browsingNotebookId = nb.notebookId },
                            onExportPdf = { onExportNotebookPdf(nb.notebookId) },
                            onToggleStar = { onToggleNotebookStar(nb.notebookId, !nb.isStarred) },
                            onEdit = { editingNotebook = nb },
                            onMove = { movingNotebook = nb },
                            onDelete = { notebookToDelete = nb }
                        )
                    }
                }
            }
            }
        }
    }

    // ==================== DIALOGS ====================

    if (showCreateFolderDialog) {
        HubFolderEditorDialog(
            initialFolder = null,
            parentFolder = creatingSubfolderIn,
            onSave = { name, iconKey, colorHex ->
                onCreateFolder(name, creatingSubfolderIn?.folderId, iconKey, colorHex)
                showCreateFolderDialog = false
                creatingSubfolderIn = null
            },
            onDelete = null,
            onDismiss = {
                showCreateFolderDialog = false
                creatingSubfolderIn = null
            }
        )
    }

    editingFolder?.let { target ->
        HubFolderEditorDialog(
            initialFolder = target,
            parentFolder = target.parentFolderId?.let { folderById[it] },
            onSave = { name, iconKey, colorHex ->
                onUpdateFolder(target.folderId, name, iconKey, colorHex)
                editingFolder = null
            },
            onDelete = {
                onDeleteFolder(target.folderId)
                editingFolder = null
            },
            onDismiss = { editingFolder = null }
        )
    }

    if (showCreateNotebookDialog) {
        HubNotebookEditorDialog(
            initialNotebook = null,
            defaultLayoutMode = defaultNewNotebookLayoutMode,
            onSave = { title, iconKey, layoutMode ->
                onCreateNotebook(title, creatingNotebookInFolderId, iconKey, layoutMode)
                showCreateNotebookDialog = false
                creatingNotebookInFolderId = null
            },
            onDismiss = {
                showCreateNotebookDialog = false
                creatingNotebookInFolderId = null
            }
        )
    }

    editingNotebook?.let { target ->
        HubNotebookEditorDialog(
            initialNotebook = target,
            defaultLayoutMode = target.pageLayoutMode,
            onSave = { title, iconKey, layoutMode ->
                onUpdateNotebookMeta(target.notebookId, title, iconKey, layoutMode)
                editingNotebook = null
            },
            onDismiss = { editingNotebook = null }
        )
    }

    movingNotebook?.let { nbToMove ->
        HubMoveNotebookDialog(
            notebook = nbToMove,
            folders = folders,
            onSelectFolder = { fId ->
                onMoveNotebook(nbToMove.notebookId, fId)
                movingNotebook = null
            },
            onDismiss = { movingNotebook = null }
        )
    }

    notebookToDelete?.let { nbDel ->
        AlertDialog(
            onDismissRequest = { notebookToDelete = null },
            title = { Text("Delete Notebook?", fontWeight = FontWeight.Bold) },
            text = { Text("Delete \"${nbDel.title}\"? Its pages will be moved to Trash for 30 days.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                    onClick = {
                        onDeleteNotebook(nbDel.notebookId)
                        notebookToDelete = null
                    }
                ) {
                    Text("Delete", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { notebookToDelete = null }) { Text("Cancel") }
            }
        )
    }

    creatingPageInNotebook?.let { nbTarget ->
        HubCreatePageDialog(
            notebookTitle = nbTarget.title,
            onCreateGeneral = { title, tpl ->
                onCreateGeneralPage(nbTarget.notebookId, title, tpl)
                creatingPageInNotebook = null
            },
            onCreateProblem = { title, url, diff, tags ->
                onCreateProblemPage(nbTarget.notebookId, title, url, diff, tags)
                creatingPageInNotebook = null
            },
            onDismiss = { creatingPageInNotebook = null }
        )
    }

    renamingPage?.let { pg ->
        var text by remember(pg.pageId) { mutableStateOf(pg.title) }
        AlertDialog(
            onDismissRequest = { renamingPage = null },
            title = { Text("Rename Page", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    label = { Text("Topic / Page Title") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val clean = text.trim()
                        if (clean.isNotEmpty()) onRenamePage(pg.pageId, clean)
                        renamingPage = null
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renamingPage = null }) { Text("Cancel") }
            }
        )
    }

    if (showTrashDialog) {
        HubTrashDialog(
            trashPages = trashPages,
            onRestore = onRestorePageFromTrash,
            onDeleteForever = onDeletePagePermanently,
            onEmptyTrash = onEmptyTrash,
            onDismiss = { showTrashDialog = false }
        )
    }
}

@Composable
private fun HubMiniChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    bg: Color,
    borderColor: Color,
    contentColor: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bg,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 2.dp,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = label, tint = contentColor, modifier = Modifier.size(14.dp))
            Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = contentColor)
        }
    }
}

@Composable
private fun FolderGridSquareCard(
    folder: FolderEntity,
    brand: BrandTag,
    accentColor: Color,
    bookCount: Int,
    subfolderCount: Int,
    cardBg: Color,
    editBg: Color,
    textPrimary: Color,
    textSecondary: Color,
    onClick: () -> Unit,
    onEdit: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        border = BorderStroke(
            1.25.dp,
            Brush.linearGradient(
                listOf(
                    Color(0xD8FFFFFF),
                    accentColor.copy(alpha = 0.36f),
                    accentColor.copy(alpha = 0.16f)
                )
            )
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.22f),
                            accentColor.copy(alpha = 0.04f)
                        )
                    )
                )
                .padding(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(editBg)
                    .clickable(onClick = onEdit),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Edit, contentDescription = "Edit Folder", tint = textSecondary, modifier = Modifier.size(13.dp))
            }

            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(accentColor.copy(alpha = 0.24f), accentColor.copy(alpha = 0.09f))
                            )
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(15.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (brand.emoji != null) {
                        Text(brand.emoji, fontSize = 26.sp)
                    } else {
                        Icon(brand.icon, contentDescription = null, tint = accentColor, modifier = Modifier.size(26.dp))
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = folder.name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(3.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(accentColor.copy(alpha = 0.12f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text("$bookCount Books", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = accentColor)
                    }
                    if (subfolderCount > 0) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(editBg)
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        ) {
                            Text("$subfolderCount topics", fontSize = 9.sp, fontWeight = FontWeight.Medium, color = textSecondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NotebookGridCard(
    notebook: NotebookEntity,
    folder: FolderEntity?,
    parentFolder: FolderEntity?,
    pageCount: Int,
    isActive: Boolean,
    isResumeLastPage: Boolean,
    cardBg: Color,
    subtleBorder: Color,
    textPrimary: Color,
    textSecondary: Color,
    onOpen: () -> Unit,
    onRestartPage1: () -> Unit,
    onOpenIndex: () -> Unit,
    onBrowsePages: () -> Unit,
    onExportPdf: () -> Unit,
    onToggleStar: () -> Unit,
    onEdit: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit
) {
    val nbBrand = resolveBrandTag(notebook.title, notebook.iconKey, isFolder = false, isSubject = false)
    val safePages = pageCount.coerceAtLeast(1)
    val currentPageNum = (notebook.lastPageIndex + 1).coerceIn(1, safePages)
    val progress = currentPageNum.toFloat() / safePages.toFloat()
    val pct = (progress * 100f).toInt().coerceIn(0, 100)
    val isInfiniteBook = notebook.pageLayoutMode == "BOOK_INFINITE" || notebook.pageLayoutMode == "INFINITE"

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        border = BorderStroke(
            if (isActive) 1.8.dp else 1.2.dp,
            Brush.linearGradient(
                if (isActive) {
                    listOf(Color(0xFF10B981), Color(0xFF06B6D4))
                } else {
                    listOf(Color(0xCCFFFFFF), subtleBorder, Color(0x333B82F6))
                }
            )
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.24f), Color.Transparent)
                    )
                )
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(nbBrand.badgeBg),
                    contentAlignment = Alignment.Center
                ) {
                    if (nbBrand.emoji != null) {
                        Text(nbBrand.emoji, fontSize = 20.sp)
                    } else {
                        Icon(nbBrand.icon, contentDescription = null, tint = nbBrand.iconTint, modifier = Modifier.size(22.dp))
                    }
                }

                Row(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .padding(start = 6.dp)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (notebook.lastPageIndex > 0) {
                        IconButton(onClick = onRestartPage1, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Refresh, contentDescription = "Start at Page 1", tint = Color(0xFFD97706), modifier = Modifier.size(16.dp))
                        }
                    }
                    IconButton(onClick = onToggleStar, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = if (notebook.isStarred) Icons.Default.Star else Icons.Default.StarBorder,
                            contentDescription = "Star",
                            tint = if (notebook.isStarred) Color(0xFFF59E0B) else textSecondary,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    IconButton(onClick = onBrowsePages, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Description, contentDescription = "Browse Pages", tint = Color(0xFF4F46E5), modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = onOpenIndex, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = "Book Index", tint = Color(0xFFD97706), modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = onExportPdf, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = "Export PDF", tint = Color(0xFF2563EB), modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = onMove, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.DriveFileMove, contentDescription = "Move Folder", tint = Color(0xFF2563EB), modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = onEdit, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit Book", tint = textSecondary, modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color(0xFFEF4444), modifier = Modifier.size(16.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (folder != null) {
                    val fBrand = resolveBrandTag(folder.name, folder.iconKey, isFolder = true, isSubject = parentFolder == null)
                    val fColor = parseFolderColorOrDefault(folder.colorHex, fBrand.iconTint)
                    Box(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clip(RoundedCornerShape(6.dp))
                            .background(fColor.copy(alpha = 0.12f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = if (parentFolder != null) "${parentFolder.name} / ${folder.name}" else folder.name,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = fColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isInfiniteBook) Color(0xFFE0E7FF) else Color(0xFFFEF3C7))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = layoutModeDisplayBadge(notebook.pageLayoutMode),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isInfiniteBook) Color(0xFF4338CA) else Color(0xFFB45309)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = notebook.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(10.dp))

            LinearProgressIndicator(
                progress = { progress },
                color = if (isActive) Color(0xFF0EA5E9) else Color(0xFF10B981),
                trackColor = Color(0x4594A3B8),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
            )

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isResumeLastPage && notebook.lastPageIndex > 0) "Resume: Page $currentPageNum of $safePages" else "Page 1 of $safePages",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = textSecondary
                )
                Text(
                    text = "$pct%",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isActive) Color(0xFF0284C7) else Color(0xFF0D9488)
                )
            }
        }
    }
}

@Composable
private fun HubFolderEditorDialog(
    initialFolder: FolderEntity?,
    parentFolder: FolderEntity?,
    onSave: (name: String, iconKey: String?, colorHex: String?) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initialFolder?.name ?: "") }
    var iconKey by remember { mutableStateOf(initialFolder?.iconKey ?: parentFolder?.iconKey ?: "folder") }
    var colorHex by remember { mutableStateOf(initialFolder?.colorHex ?: parentFolder?.colorHex ?: "#16A34A") }
    var showIconPicker by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val colors = listOf("#16A34A", "#4F46E5", "#EA580C", "#0284C7", "#7C3AED", "#EC4899", "#0D9488", "#DC2626", "#D97706")
    val previewBrand = resolveBrandTag(name.ifBlank { "Folder" }, iconKey, isFolder = true, isSubject = parentFolder == null)
    val accent = parseFolderColorOrDefault(colorHex, previewBrand.iconTint)

    if (showDeleteConfirm && initialFolder != null && onDelete != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete Folder?", fontWeight = FontWeight.Bold) },
            text = { Text("Delete \"${initialFolder.name}\" and all nested subfolders/books inside it?") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                    onClick = {
                        showDeleteConfirm = false
                        onDelete()
                    }
                ) { Text("Delete", color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 8.dp) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(accent.copy(alpha = 0.16f))
                                .clickable { showIconPicker = true },
                            contentAlignment = Alignment.Center
                        ) {
                            if (previewBrand.emoji != null) Text(previewBrand.emoji, fontSize = 22.sp)
                            else Icon(previewBrand.icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
                        }
                        Column {
                            Text(
                                text = when {
                                    initialFolder != null -> "Edit Folder"
                                    parentFolder != null -> "New Subfolder"
                                    else -> "New Study Folder"
                                },
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            )
                            Text(
                                text = parentFolder?.let { "Inside: ${it.name}" } ?: "Tap icon to customize logo",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Close") }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Folder Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { showIconPicker = true }, shape = RoundedCornerShape(10.dp)) {
                        Text("Choose Custom Logo", fontSize = 12.sp)
                    }
                }

                Text("Accent Color", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    colors.forEach { hex ->
                        val c = parseFolderColorOrDefault(hex, Color(0xFF4F46E5))
                        val picked = colorHex.equals(hex, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(c)
                                .border(if (picked) 3.dp else 1.dp, if (picked) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)
                                .clickable { colorHex = hex }
                        )
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    if (initialFolder != null && onDelete != null) {
                        TextButton(onClick = { showDeleteConfirm = true }) {
                            Text("Delete Folder", color = Color(0xFFDC2626), fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = onDismiss) { Text("Cancel") }
                        Button(
                            enabled = name.trim().isNotEmpty(),
                            onClick = { onSave(name.trim(), iconKey, colorHex) }
                        ) { Text("Save") }
                    }
                }
            }
        }
    }

    if (showIconPicker) {
        IconPickerDialog(
            initialIconKey = iconKey,
            targetName = name.ifBlank { "Folder" },
            onIconSelected = {
                iconKey = it
                showIconPicker = false
            },
            onDismissRequest = { showIconPicker = false }
        )
    }
}

@Composable
private fun HubNotebookEditorDialog(
    initialNotebook: NotebookEntity?,
    defaultLayoutMode: String,
    onSave: (title: String, iconKey: String?, layoutMode: String) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember { mutableStateOf(initialNotebook?.title ?: "") }
    var iconKey by remember { mutableStateOf(initialNotebook?.iconKey) }
    var layoutMode by remember { mutableStateOf(initialNotebook?.pageLayoutMode ?: defaultLayoutMode) }
    var showIconPicker by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 8.dp) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(if (initialNotebook == null) "Create Notebook" else "Edit Notebook", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Close") }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Notebook Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Notebook Page Style", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val modes = listOf(
                    Triple("NOTEBOOK_A4", "📖 Real-World Book (A4)", "Bounded A4 sheets, 3D Page Curl, Auto Index & clean A4 PDF book"),
                    Triple("BOOK_INFINITE", "∞ Book + Infinite Pages", "Unbounded infinite canvas pages paired with Book Index & Chapters")
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    modes.forEach { (id, heading, desc) ->
                        val selected = layoutMode == id
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(if (selected) 1.8.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { layoutMode = id }
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(heading, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                Text(desc, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                OutlinedButton(onClick = { showIconPicker = true }, shape = RoundedCornerShape(10.dp)) {
                    Text("Choose Notebook Icon", fontSize = 12.sp)
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        enabled = title.trim().isNotEmpty(),
                        onClick = { onSave(title.trim(), iconKey, layoutMode) }
                    ) { Text(if (initialNotebook == null) "Create" else "Save") }
                }
            }
        }
    }

    if (showIconPicker) {
        IconPickerDialog(
            initialIconKey = iconKey,
            targetName = title.ifBlank { "Notebook" },
            onIconSelected = {
                iconKey = it
                showIconPicker = false
            },
            onDismissRequest = { showIconPicker = false }
        )
    }
}

@Composable
private fun HubMoveNotebookDialog(
    notebook: NotebookEntity,
    folders: List<FolderEntity>,
    onSelectFolder: (targetFolderId: String?) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 8.dp) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Move \"${notebook.title}\"", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (notebook.folderId == null) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth().clickable { onSelectFolder(null) }
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.Home, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text("Library Root (Unfiled)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                        }
                    }
                    items(folders, key = { it.folderId }) { f ->
                        val fBrand = resolveBrandTag(f.name, f.iconKey, isFolder = true, isSubject = f.parentFolderId == null)
                        val isCurrent = notebook.folderId == f.folderId
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth().clickable { onSelectFolder(f.folderId) }
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (fBrand.emoji != null) Text(fBrand.emoji, fontSize = 15.sp)
                                else Icon(fBrand.icon, contentDescription = null, tint = fBrand.iconTint, modifier = Modifier.size(18.dp))
                                Text(f.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                }
            }
        }
    }
}

@Composable
private fun HubCreatePageDialog(
    notebookTitle: String,
    onCreateGeneral: (title: String, template: PaperTemplate) -> Unit,
    onCreateProblem: (title: String, url: String, diff: String, tags: String) -> Unit,
    onDismiss: () -> Unit
) {
    var isProblem by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var template by remember { mutableStateOf(PaperTemplate.GRID) }
    var url by remember { mutableStateOf("") }
    var difficulty by remember { mutableStateOf("Medium") }
    var tags by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Page in $notebookTitle", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !isProblem, onClick = { isProblem = false }, label = { Text("Note Page") })
                    FilterChip(selected = isProblem, onClick = { isProblem = true }, label = { Text("DSA Problem") })
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(if (isProblem) "Problem Name" else "Topic / Page Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (!isProblem) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(PaperTemplate.GRID, PaperTemplate.RULED, PaperTemplate.DOT, PaperTemplate.BLANK).forEach { tpl ->
                            FilterChip(
                                selected = template == tpl,
                                onClick = { template = tpl },
                                label = { Text(tpl.displayName.substringBefore(" "), fontSize = 11.sp) }
                            )
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("Problem Link (LeetCode / GFG / Code360)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Easy", "Medium", "Hard").forEach { d ->
                            FilterChip(selected = difficulty == d, onClick = { difficulty = d }, label = { Text(d, fontSize = 11.sp) })
                        }
                    }
                    OutlinedTextField(
                        value = tags,
                        onValueChange = { tags = it },
                        label = { Text("Tags (comma separated)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = title.trim().ifBlank { if (isProblem) "Untitled Problem" else "Untitled Page" }
                    if (isProblem) onCreateProblem(clean, url.trim(), difficulty, tags.trim())
                    else onCreateGeneral(clean, template)
                }
            ) { Text("Create & Open") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun HubTrashDialog(
    trashPages: List<PageEntity>,
    onRestore: (String) -> Unit,
    onDeleteForever: (String) -> Unit,
    onEmptyTrash: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Trash & Recovery (${trashPages.size})", fontWeight = FontWeight.Bold) },
        text = {
            if (trashPages.isEmpty()) {
                Text("Trash is empty.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(trashPages, key = { it.pageId }) { pg ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(pg.title.ifBlank { "Untitled Page" }, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Row {
                                TextButton(onClick = { onRestore(pg.pageId) }) { Text("Restore", fontSize = 11.sp) }
                                TextButton(onClick = { onDeleteForever(pg.pageId) }) { Text("Delete", fontSize = 11.sp, color = Color(0xFFDC2626)) }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (trashPages.isNotEmpty()) {
                Button(colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)), onClick = onEmptyTrash) {
                    Text("Empty Trash", color = Color.White)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
