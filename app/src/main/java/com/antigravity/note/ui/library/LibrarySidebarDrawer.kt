package com.antigravity.note.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import com.antigravity.note.ui.icon.IconCatalog
import com.antigravity.note.ui.icon.IconPickerDialog
import com.antigravity.note.ui.settings.AppSettings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DividerDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.note.document.model.PaperTemplate
import com.antigravity.note.library.db.FolderEntity
import com.antigravity.note.library.db.NotebookEntity
import com.antigravity.note.library.db.PageEntity

data class BrandTag(
    val icon: ImageVector,
    val badgeLabel: String,
    val badgeBg: Color,
    val badgeText: Color,
    val iconTint: Color,
    val emoji: String? = null
)

fun resolveBrandTag(
    name: String,
    iconKey: String? = null,
    isFolder: Boolean = true,
    isSubject: Boolean = true
): BrandTag {
    if (!iconKey.isNullOrBlank()) {
        if (iconKey.startsWith("emoji:")) {
            val emojiStr = iconKey.removePrefix("emoji:")
            return BrandTag(
                icon = Icons.Default.MenuBook,
                badgeLabel = "EMOJI",
                badgeBg = Color(0xFFF5F5F5),
                badgeText = Color(0xFF333333),
                iconTint = Color(0xFF333333),
                emoji = emojiStr
            )
        }
        if (iconKey.startsWith("badge:")) {
            val parts = iconKey.split(":")
            val label = parts.getOrNull(1) ?: "TAG"
            val colorHex = parts.getOrNull(2) ?: "#005AC1"
            val parsedColor = try {
                Color(android.graphics.Color.parseColor(colorHex))
            } catch (e: Exception) {
                Color(0xFF005AC1)
            }
            return BrandTag(
                icon = Icons.Default.Folder,
                badgeLabel = label.take(6).uppercase(),
                badgeBg = parsedColor.copy(alpha = 0.15f),
                badgeText = parsedColor,
                iconTint = parsedColor
            )
        }
        val item = IconCatalog.getIcon(iconKey)
        if (item != null) {
            return BrandTag(
                icon = item.iconVector,
                badgeLabel = item.badgeLabel,
                badgeBg = Color(item.containerColor),
                badgeText = Color(item.primaryColor),
                iconTint = Color(item.primaryColor)
            )
        }
    }

    // Fallback: smart auto-suggestion by name & hierarchy level
    val suggested = IconCatalog.suggestIcon(name, isFolder = isFolder, isSubject = isSubject)
    return BrandTag(
        icon = suggested.iconVector,
        badgeLabel = suggested.badgeLabel,
        badgeBg = Color(suggested.containerColor),
        badgeText = Color(suggested.primaryColor),
        iconTint = Color(suggested.primaryColor)
    )
}

@Composable
fun LibrarySidebarDrawer(
    folders: List<FolderEntity>,
    notebooks: List<NotebookEntity>,
    pages: List<PageEntity>,
    trashPages: List<PageEntity> = emptyList(),
    activePageId: String?,
    dueReviewCount: Int,
    onPageSelected: (notebookId: String, pageId: String) -> Unit,
    onOpenQuickSwitcher: () -> Unit,
    onCloseSidebar: () -> Unit,
    onOpenReviewToday: () -> Unit = {},
    onCreateFolder: (name: String, parentFolderId: String?, iconKey: String?) -> Unit = { _, _, _ -> },
    onCreateNotebook: (title: String, folderId: String?, iconKey: String?) -> Unit = { _, _, _ -> },
    onCreateGeneralPage: (notebookId: String, title: String, template: PaperTemplate) -> Unit = { _, _, _ -> },
    onCreateProblemPage: (notebookId: String, title: String, url: String, diff: String, tags: String) -> Unit = { _, _, _, _, _ -> },
    onOpenBackupSettings: () -> Unit = {},
    onOpenLocalBackupSettings: () -> Unit = {},
    onImportNotesRequest: () -> Unit = {},
    onRenamePage: (pageId: String, newTitle: String) -> Unit = { _, _ -> },
    onRenameNotebook: (notebookId: String, newTitle: String) -> Unit = { _, _ -> },
    onRenameFolder: (folderId: String, newName: String) -> Unit = { _, _ -> },
    onChangeFolderIcon: (folderId: String, iconKey: String?) -> Unit = { _, _ -> },
    onChangeNotebookIcon: (notebookId: String, iconKey: String?) -> Unit = { _, _ -> },
    onDeleteFolder: (folderId: String) -> Unit = {},
    onDeleteNotebook: (notebookId: String) -> Unit = {},
    onMovePagesToTrash: (pageIds: List<String>) -> Unit = {},
    onMoveItemsToTrash: (folderIds: List<String>, notebookIds: List<String>, pageIds: List<String>) -> Unit = { fIds, nbIds, pIds ->
        fIds.forEach { onDeleteFolder(it) }
        nbIds.forEach { onDeleteNotebook(it) }
        if (pIds.isNotEmpty()) onMovePagesToTrash(pIds)
    },
    onRestorePageFromTrash: (pageId: String) -> Unit = {},
    onDeletePagePermanently: (pageId: String) -> Unit = {},
    onEmptyTrash: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    activeNotebookId: String? = null,
    isNotebookStyleMode: Boolean = false,
    onToggleNotebookStar: (notebookId: String, isStarred: Boolean) -> Unit = { _, _ -> },
    onOpenNotebookIndex: (notebookId: String) -> Unit = {},
    onExportNotebookPdf: (notebookId: String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val appSettings = remember { AppSettings(context) }

    // Track expanded folders & notebooks
    val expandedFolders = remember { mutableStateMapOf<String, Boolean>() }
    val expandedNotebooks = remember { mutableStateMapOf<String, Boolean>() }
    var activeFilter by remember { mutableStateOf<String?>(null) }

    // Scalable navigation mode, live search filter, and breadcrumb drill-down state
    var sidebarViewMode by remember { mutableStateOf(appSettings.sidebarViewMode) }
    var inlineSearchQuery by remember { mutableStateOf("") }
    var browseFolderId by remember { mutableStateOf<String?>(null) }
    var browseNotebookId by remember { mutableStateOf<String?>(null) }
    var recentLimit by remember { mutableStateOf(30) }

    val folderById = remember(folders) { folders.associateBy { it.folderId } }
    val notebookById = remember(notebooks) { notebooks.associateBy { it.notebookId } }
    val pagesByNotebook = remember(pages) { pages.groupBy { it.notebookId } }
    val foldersByParent = remember(folders) { folders.groupBy { it.parentFolderId } }
    val notebooksByFolder = remember(notebooks) { notebooks.groupBy { it.folderId } }

    // Clear stale drill-down targets if items were deleted
    LaunchedEffect(folders, notebooks) {
        if (browseNotebookId != null && !notebookById.containsKey(browseNotebookId)) {
            browseNotebookId = null
        }
        if (browseFolderId != null && !folderById.containsKey(browseFolderId)) {
            browseFolderId = null
        }
    }

    fun countFolderPages(folderId: String): Int {
        var total = notebooksByFolder[folderId]?.sumOf { pagesByNotebook[it.notebookId]?.size ?: 0 } ?: 0
        foldersByParent[folderId]?.forEach { child ->
            total += countFolderPages(child.folderId)
        }
        return total
    }

    fun buildNotebookPathLabel(notebookId: String): String {
        val nb = notebookById[notebookId] ?: return ""
        val chain = mutableListOf(nb.title)
        var curFolderId = nb.folderId
        var guard = 0
        while (curFolderId != null && guard++ < 8) {
            val f = folderById[curFolderId] ?: break
            chain.add(f.name)
            curFolderId = f.parentFolderId
        }
        return chain.reversed().joinToString(" › ")
    }

    fun focusOnActivePage() {
        val targetNbId = activeNotebookId ?: pages.firstOrNull { it.pageId == activePageId }?.notebookId
        if (targetNbId == null) return
        val newCollapsedFolders = folders.map { it.folderId }.toMutableSet()
        val newCollapsedNotebooks = notebooks.map { it.notebookId }.toMutableSet()

        val nb = notebookById[targetNbId]
        newCollapsedNotebooks.remove(targetNbId)
        var fId = nb?.folderId
        var guard = 0
        while (fId != null && guard++ < 10) {
            newCollapsedFolders.remove(fId)
            fId = folderById[fId]?.parentFolderId
        }
        folders.forEach { expandedFolders[it.folderId] = !newCollapsedFolders.contains(it.folderId) }
        notebooks.forEach { expandedNotebooks[it.notebookId] = !newCollapsedNotebooks.contains(it.notebookId) }
        appSettings.collapsedFolderIds = newCollapsedFolders
        appSettings.collapsedNotebookIds = newCollapsedNotebooks
        browseNotebookId = targetNbId
        browseFolderId = nb?.folderId
    }

    fun collapseAllTreeItems() {
        val allFolderIds = folders.map { it.folderId }.toSet()
        val allNbIds = notebooks.map { it.notebookId }.toSet()
        folders.forEach { expandedFolders[it.folderId] = false }
        notebooks.forEach { expandedNotebooks[it.notebookId] = false }
        appSettings.collapsedFolderIds = allFolderIds
        appSettings.collapsedNotebookIds = allNbIds
    }

    // Multi-select state
    var isMultiSelectMode by remember { mutableStateOf(false) }
    val selectedPageIds = remember { mutableStateListOf<String>() }
    val selectedNotebookIds = remember { mutableStateListOf<String>() }
    val selectedFolderIds = remember { mutableStateListOf<String>() }
    var showConfirmMultiDelete by remember { mutableStateOf(false) }

    // Direct single delete state
    var folderToDelete by remember { mutableStateOf<FolderEntity?>(null) }
    var notebookToDelete by remember { mutableStateOf<NotebookEntity?>(null) }
    var itemForIconPicker by remember { mutableStateOf<Any?>(null) }

    // Dialog state
    var showCreateSubjectDialog by remember { mutableStateOf(false) }
    var parentFolderForNewSubtopic by remember { mutableStateOf<String?>(null) }
    var folderForNewNotebook by remember { mutableStateOf<String?>(null) }
    var targetNotebookForNewPage by remember { mutableStateOf<NotebookEntity?>(null) }

    // Rename state
    var pageToRename by remember { mutableStateOf<PageEntity?>(null) }
    var notebookToRename by remember { mutableStateOf<NotebookEntity?>(null) }
    var folderToRename by remember { mutableStateOf<FolderEntity?>(null) }

    // Trash dialog state
    var showTrashDialog by remember { mutableStateOf(false) }

    // Persistent expand/collapse state restoration
    remember(folders, notebooks) {
        val collapsedFolders = appSettings.collapsedFolderIds
        folders.forEach { f ->
            if (!expandedFolders.containsKey(f.folderId)) {
                expandedFolders[f.folderId] = !collapsedFolders.contains(f.folderId)
            }
        }
        val collapsedNotebooks = appSettings.collapsedNotebookIds
        notebooks.forEach { nb ->
            if (!expandedNotebooks.containsKey(nb.notebookId)) {
                expandedNotebooks[nb.notebookId] = !collapsedNotebooks.contains(nb.notebookId)
            }
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth(0.88f)
            .widthIn(max = 380.dp)
            .fillMaxHeight(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 6.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .statusBarsPadding()
                .padding(bottom = 12.dp)
        ) {
            // Row 1: Top Navigation Bar (Fixed: No overlapping text or buttons)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        painter = painterResource(id = com.antigravity.note.R.drawable.ic_app_symbol),
                        contentDescription = "InkFlow Logo",
                        tint = Color.Unspecified,
                        modifier = Modifier.size(24.dp)
                    )
                    Text(
                        text = "Notes & Library",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(onClick = onOpenQuickSwitcher, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.Search, contentDescription = "Quick Switcher", modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = onOpenLocalBackupSettings, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.Storage, contentDescription = "Local Persistent Backup", modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = onOpenBackupSettings, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.Default.Cloud,
                            contentDescription = "Google Drive Cloud Backup",
                            tint = Color(0xFF2E7D32),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(onClick = onOpenSettings, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings", modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = onCloseSidebar, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close Sidebar", modifier = Modifier.size(20.dp))
                    }
                }
            }

            // Row 2: Action Toolbar (+ Subject, Multi-select, Trash with badge)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // + Subject Button (Zero Blue: Imperial Amber)
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFFF59E0B),
                    modifier = Modifier.clickable { showCreateSubjectDialog = true }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Add Subject",
                            tint = Color(0xFF111318),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Subject",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF111318)
                        )
                    }
                }

                // Multi-Select Toggle Button
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isMultiSelectMode) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.clickable {
                        isMultiSelectMode = !isMultiSelectMode
                        if (!isMultiSelectMode) {
                            selectedPageIds.clear()
                            selectedNotebookIds.clear()
                            selectedFolderIds.clear()
                        }
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (isMultiSelectMode) Icons.Default.Check else Icons.Default.List,
                            contentDescription = "Multi-Select",
                            modifier = Modifier.size(16.dp),
                            tint = if (isMultiSelectMode) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = if (isMultiSelectMode) "Done" else "Select",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (isMultiSelectMode) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Import Archive Button (.zip / .inkflow)
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.clickable { onImportNotesRequest() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.FolderOpen,
                            contentDescription = "Import Notes",
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Import",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                // Trash / Recycle Bin (30-day put-back retention)
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (trashPages.isNotEmpty()) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.clickable { showTrashDialog = true }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Trash",
                            modifier = Modifier.size(15.dp),
                            tint = if (trashPages.isNotEmpty()) MaterialTheme.colorScheme.error else Color.Gray
                        )
                        Text(
                            text = "Trash (${trashPages.size})",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (trashPages.isNotEmpty()) MaterialTheme.colorScheme.error else Color.Gray
                        )
                    }
                }
            }

            // Multi-Select Action Banner
            if (isMultiSelectMode) {
                val totalSelected = selectedFolderIds.size + selectedNotebookIds.size + selectedPageIds.size
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "$totalSelected selected",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (totalSelected > 0) {
                                Button(
                                    onClick = { showConfirmMultiDelete = true },
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Move to Trash", fontSize = 11.sp)
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    isMultiSelectMode = false
                                    selectedPageIds.clear()
                                    selectedNotebookIds.clear()
                                    selectedFolderIds.clear()
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text("Cancel", fontSize = 11.sp)
                            }
                        }
                    }
                }
            }

            // Row 3: Quick Filter Chips (Spaced Repetition & DSA filters)
            // Inline Instant Library Search Pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .height(34.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                    .border(
                        width = 1.dp,
                        color = if (inlineSearchQuery.isNotBlank()) Color(0xFFF59E0B).copy(alpha = 0.7f) else DividerDefaults.color.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(9.dp)
                    )
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = if (inlineSearchQuery.isNotBlank()) Color(0xFFF59E0B) else Color.Gray,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (inlineSearchQuery.isEmpty()) {
                        Text(
                            text = "Filter ${pages.size} notes, notebooks, topics...",
                            fontSize = 12.sp,
                            color = Color.Gray
                        )
                    }
                    BasicTextField(
                        value = inlineSearchQuery,
                        onValueChange = { inlineSearchQuery = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 12.sp
                        ),
                        cursorBrush = SolidColor(Color(0xFFF59E0B)),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (inlineSearchQuery.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear filter",
                        tint = Color.Gray,
                        modifier = Modifier
                            .size(15.dp)
                            .clickable { inlineSearchQuery = "" }
                    )
                }
            }

            // 4-Mode Workspace Scaler Tabs (Browse / Recent / Starred / Tree)
            val viewTabs = listOf(
                "BROWSE" to "Browse",
                "RECENT" to "Recent",
                "STARRED" to "Starred",
                "TREE" to "Tree"
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                viewTabs.forEach { (key, label) ->
                    val selected = sidebarViewMode == key && activeFilter == null
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(7.dp))
                            .background(
                                if (selected) Color(0xFFF59E0B) else Color.Transparent
                            )
                            .clickable {
                                activeFilter = null
                                sidebarViewMode = key
                                appSettings.sidebarViewMode = key
                            }
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) Color(0xFF111318) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Compact Utility Strip (Review Today, Hard Only, Focus / Collapse in Tree)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (activeFilter == "review") Color(0xFFF59E0B).copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.clickable { onOpenReviewToday() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(13.dp), tint = Color(0xFFF59E0B))
                        Text("Review", fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        if (dueReviewCount > 0) {
                            Surface(shape = CircleShape, color = Color(0xFFBA1A1A)) {
                                Text(
                                    text = "$dueReviewCount",
                                    color = Color.White,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (activeFilter == "hard") Color(0xFFF59E0B).copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.clickable {
                        activeFilter = if (activeFilter == "hard") null else "hard"
                    }
                ) {
                    Text(
                        text = "Hard",
                        fontSize = 11.sp,
                        fontWeight = if (activeFilter == "hard") FontWeight.Bold else FontWeight.Medium,
                        color = if (activeFilter == "hard") Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.clickable { focusOnActivePage() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(Icons.Default.CenterFocusStrong, contentDescription = "Locate Active Note", modifier = Modifier.size(13.dp), tint = Color(0xFFF59E0B))
                        Text("Locate", fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    }
                }

                if (sidebarViewMode == "TREE") {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.clickable { collapseAllTreeItems() }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Default.UnfoldLess, contentDescription = "Collapse All", modifier = Modifier.size(13.dp))
                            Text("Fold", fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 5.dp),
                color = DividerDefaults.color.copy(alpha = 0.45f)
            )

            // Virtualized Body (Scales cleanly to thousands of notes with zero lag)
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                if (inlineSearchQuery.isNotBlank()) {
                    val q = inlineSearchQuery.trim()
                    val matchedFolders = folders.filter { it.name.contains(q, ignoreCase = true) }.take(12)
                    val matchedNotebooks = notebooks.filter { it.title.contains(q, ignoreCase = true) }.take(20)
                    val matchedPages = pages.filter {
                        it.title.contains(q, ignoreCase = true) ||
                            it.tags.contains(q, ignoreCase = true) ||
                            (it.difficulty?.contains(q, ignoreCase = true) == true)
                    }.sortedByDescending { it.modifiedAt }.take(60)

                    if (matchedFolders.isEmpty() && matchedNotebooks.isEmpty() && matchedPages.isEmpty()) {
                        item(key = "search_empty") {
                            Text(
                                text = "No subjects, notebooks, or topics match \"$q\".",
                                fontSize = 12.sp,
                                color = Color.Gray,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    } else {
                        if (matchedFolders.isNotEmpty()) {
                            item(key = "hdr_search_folders") {
                                Text(
                                    text = "SUBJECTS (${matchedFolders.size})",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.Gray,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                            }
                            items(matchedFolders, key = { "sf_${it.folderId}" }) { folder ->
                                val nbCount = notebooksByFolder[folder.folderId]?.size ?: 0
                                val pCount = countFolderPages(folder.folderId)
                                SidebarBrowseFolderRow(
                                    folder = folder,
                                    subSummary = "$nbCount notebooks · $pCount pages",
                                    isSelected = selectedFolderIds.contains(folder.folderId),
                                    isMultiSelectMode = isMultiSelectMode,
                                    onToggleSelect = {
                                        if (selectedFolderIds.contains(folder.folderId)) selectedFolderIds.remove(folder.folderId) else selectedFolderIds.add(folder.folderId)
                                    },
                                    onClick = {
                                        inlineSearchQuery = ""
                                        sidebarViewMode = "BROWSE"
                                        appSettings.sidebarViewMode = "BROWSE"
                                        browseNotebookId = null
                                        browseFolderId = folder.folderId
                                    },
                                    onAddNotebook = { folderForNewNotebook = folder.folderId },
                                    onRename = { folderToRename = folder },
                                    onDelete = { folderToDelete = folder }
                                )
                            }
                        }
                        if (matchedNotebooks.isNotEmpty()) {
                            item(key = "hdr_search_nb") {
                                Text(
                                    text = "NOTEBOOKS (${matchedNotebooks.size})",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.Gray,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                            }
                            items(matchedNotebooks, key = { "snb_${it.notebookId}" }) { nb ->
                                val pCount = pagesByNotebook[nb.notebookId]?.size ?: 0
                                SidebarBrowseNotebookRow(
                                    notebook = nb,
                                    pageCount = pCount,
                                    subtitle = buildNotebookPathLabel(nb.notebookId),
                                    isSelected = selectedNotebookIds.contains(nb.notebookId),
                                    isMultiSelectMode = isMultiSelectMode,
                                    onToggleSelect = {
                                        if (selectedNotebookIds.contains(nb.notebookId)) selectedNotebookIds.remove(nb.notebookId) else selectedNotebookIds.add(nb.notebookId)
                                    },
                                    onClick = {
                                        inlineSearchQuery = ""
                                        sidebarViewMode = "BROWSE"
                                        appSettings.sidebarViewMode = "BROWSE"
                                        browseFolderId = nb.folderId
                                        browseNotebookId = nb.notebookId
                                    },
                                    onToggleStar = { onToggleNotebookStar(nb.notebookId, !nb.isStarred) },
                                    onAddPage = { targetNotebookForNewPage = nb },
                                    onRename = { notebookToRename = nb },
                                    onDelete = { notebookToDelete = nb },
                                    onExportBookPdf = { onExportNotebookPdf(nb.notebookId) }
                                )
                            }
                        }
                        if (matchedPages.isNotEmpty()) {
                            item(key = "hdr_search_pages") {
                                Text(
                                    text = "PAGES (${matchedPages.size})",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.Gray,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                            }
                            items(matchedPages, key = { "sp_${it.pageId}" }) { page ->
                                SidebarRecentPageRow(
                                    page = page,
                                    pathSubtitle = buildNotebookPathLabel(page.notebookId),
                                    isActive = page.pageId == activePageId,
                                    onClick = { onPageSelected(page.notebookId, page.pageId) },
                                    onRename = { pageToRename = page },
                                    onMoveToTrash = { onMovePagesToTrash(listOf(page.pageId)) }
                                )
                            }
                        }
                    }
                } else if (activeFilter != null) {
                    val filteredPages = pages.filter { page ->
                        when (activeFilter) {
                            "review" -> page.problemStatus == "Revisit"
                            "hard" -> page.difficulty.equals("hard", ignoreCase = true)
                            else -> true
                        }
                    }.sortedByDescending { it.modifiedAt }

                    if (filteredPages.isEmpty()) {
                        item(key = "filter_empty") {
                            Text(
                                text = "No problems match this filter.",
                                fontSize = 12.sp,
                                color = Color.Gray,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    } else {
                        items(filteredPages, key = { "fp_${it.pageId}" }) { page ->
                            SidebarRecentPageRow(
                                page = page,
                                pathSubtitle = buildNotebookPathLabel(page.notebookId),
                                isActive = page.pageId == activePageId,
                                onClick = { onPageSelected(page.notebookId, page.pageId) },
                                onRename = { pageToRename = page },
                                onMoveToTrash = { onMovePagesToTrash(listOf(page.pageId)) }
                            )
                        }
                    }
                } else {
                    when (sidebarViewMode) {
                        "BROWSE" -> {
                            val activeBrowseNb = browseNotebookId?.let { notebookById[it] }
                            val activeBrowseFolder = browseFolderId?.let { folderById[it] }

                            if (activeBrowseNb != null) {
                                // Breadcrumb Header + Add Topic Page inside Notebook
                                item(key = "browse_nb_header") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 4.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(6.dp))
                                                .clickable {
                                                    browseFolderId = activeBrowseNb.folderId
                                                    browseNotebookId = null
                                                }
                                                .padding(vertical = 4.dp, horizontal = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(Icons.Default.ArrowBack, contentDescription = "Back", modifier = Modifier.size(16.dp), tint = Color(0xFFF59E0B))
                                            Text(
                                                text = buildNotebookPathLabel(activeBrowseNb.notebookId),
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            IconButton(
                                                onClick = { onToggleNotebookStar(activeBrowseNb.notebookId, !activeBrowseNb.isStarred) },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (activeBrowseNb.isStarred) Icons.Default.Star else Icons.Default.StarBorder,
                                                    contentDescription = "Star",
                                                    tint = if (activeBrowseNb.isStarred) Color(0xFFF59E0B) else Color.Gray,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = Color(0xFFEF4444).copy(alpha = 0.14f),
                                                modifier = Modifier
                                                    .border(0.8.dp, Color(0xFFEF4444).copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                                                    .clickable { onExportNotebookPdf(activeBrowseNb.notebookId) }
                                            ) {
                                                Text(
                                                    text = "Book PDF",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color(0xFFEF4444),
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = Color(0xFFF59E0B),
                                                modifier = Modifier.clickable { targetNotebookForNewPage = activeBrowseNb }
                                            ) {
                                                Text(
                                                    text = "+ Page",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color(0xFF111318),
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                val nbPages = (pagesByNotebook[activeBrowseNb.notebookId] ?: emptyList()).sortedBy { it.pageIndex }

                                // Auto-Generated Notebook Index Card at top of drilled notebook
                                item(key = "browse_nb_index_${activeBrowseNb.notebookId}") {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = Color(0xFFF59E0B).copy(alpha = 0.14f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp, horizontal = 2.dp)
                                            .border(1.dp, Color(0xFFF59E0B).copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                                            .clickable { onOpenNotebookIndex(activeBrowseNb.notebookId) }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(Icons.Default.MenuBook, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(16.dp))
                                                Column {
                                                    Text(
                                                        text = "Notebook Index (Table of Contents)",
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color(0xFFF59E0B)
                                                    )
                                                    Text(
                                                        text = "${nbPages.size} auto-indexed topics",
                                                        fontSize = 10.sp,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }

                                if (nbPages.isEmpty()) {
                                    item(key = "browse_nb_empty") {
                                        Text(
                                            text = "No topic pages yet. Tap + Page to add one.",
                                            fontSize = 12.sp,
                                            color = Color.Gray,
                                            modifier = Modifier.padding(16.dp)
                                        )
                                    }
                                } else {
                                    items(nbPages, key = { "bp_${it.pageId}" }) { page ->
                                        PageRowItem(
                                            page = page,
                                            isSelected = page.pageId == activePageId,
                                            isMultiSelectMode = isMultiSelectMode,
                                            isChecked = selectedPageIds.contains(page.pageId),
                                            onCheckedChange = { checked ->
                                                if (checked) selectedPageIds.add(page.pageId) else selectedPageIds.remove(page.pageId)
                                            },
                                            onClick = {
                                                if (isMultiSelectMode) {
                                                    if (selectedPageIds.contains(page.pageId)) selectedPageIds.remove(page.pageId) else selectedPageIds.add(page.pageId)
                                                } else {
                                                    onPageSelected(page.notebookId, page.pageId)
                                                }
                                            },
                                            onRenamePage = { pageToRename = it },
                                            onMoveToTrash = { onMovePagesToTrash(listOf(it.pageId)) },
                                            indentLevel = 0
                                        )
                                    }
                                }
                            } else if (activeBrowseFolder != null) {
                                // Folder Drill-Down View
                                item(key = "browse_folder_header") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 4.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(6.dp))
                                                .clickable { browseFolderId = activeBrowseFolder.parentFolderId }
                                                .padding(vertical = 4.dp, horizontal = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(Icons.Default.ArrowBack, contentDescription = "Up", modifier = Modifier.size(16.dp), tint = Color(0xFFF59E0B))
                                            Text(
                                                text = activeBrowseFolder.name,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.surfaceVariant,
                                                modifier = Modifier.clickable { parentFolderForNewSubtopic = activeBrowseFolder.folderId }
                                            ) {
                                                Text("+ Topic", fontSize = 11.sp, modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp))
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = Color(0xFFF59E0B),
                                                modifier = Modifier.clickable { folderForNewNotebook = activeBrowseFolder.folderId }
                                            ) {
                                                Text("+ Notebook", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111318), modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp))
                                            }
                                        }
                                    }
                                }

                                val childFolders = foldersByParent[activeBrowseFolder.folderId] ?: emptyList()
                                val childNotebooks = notebooksByFolder[activeBrowseFolder.folderId] ?: emptyList()

                                items(childFolders, key = { "bf_${it.folderId}" }) { subFolder ->
                                    val nbCount = notebooksByFolder[subFolder.folderId]?.size ?: 0
                                    val pCount = countFolderPages(subFolder.folderId)
                                    SidebarBrowseFolderRow(
                                        folder = subFolder,
                                        subSummary = "$nbCount notebooks · $pCount pages",
                                        isSelected = selectedFolderIds.contains(subFolder.folderId),
                                        isMultiSelectMode = isMultiSelectMode,
                                        onToggleSelect = {
                                            if (selectedFolderIds.contains(subFolder.folderId)) selectedFolderIds.remove(subFolder.folderId) else selectedFolderIds.add(subFolder.folderId)
                                        },
                                        onClick = { browseFolderId = subFolder.folderId },
                                        onAddNotebook = { folderForNewNotebook = subFolder.folderId },
                                        onRename = { folderToRename = subFolder },
                                        onDelete = { folderToDelete = subFolder }
                                    )
                                }

                                items(childNotebooks, key = { "bnb_${it.notebookId}" }) { nb ->
                                    val pCount = pagesByNotebook[nb.notebookId]?.size ?: 0
                                    SidebarBrowseNotebookRow(
                                        notebook = nb,
                                        pageCount = pCount,
                                        subtitle = null,
                                        isSelected = selectedNotebookIds.contains(nb.notebookId),
                                        isMultiSelectMode = isMultiSelectMode,
                                        onToggleSelect = {
                                            if (selectedNotebookIds.contains(nb.notebookId)) selectedNotebookIds.remove(nb.notebookId) else selectedNotebookIds.add(nb.notebookId)
                                        },
                                        onClick = { browseNotebookId = nb.notebookId },
                                        onToggleStar = { onToggleNotebookStar(nb.notebookId, !nb.isStarred) },
                                        onAddPage = { targetNotebookForNewPage = nb },
                                        onRename = { notebookToRename = nb },
                                        onDelete = { notebookToDelete = nb },
                                        onExportBookPdf = { onExportNotebookPdf(nb.notebookId) }
                                    )
                                }
                            } else {
                                // Root Level: Continue Strip + Root Subjects & Root Notebooks
                                val recentThree = pages.sortedByDescending { it.modifiedAt }.take(3)
                                if (recentThree.isNotEmpty()) {
                                    item(key = "root_continue_header") {
                                        Text(
                                            text = "CONTINUE RECENT",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.7.sp,
                                            color = Color(0xFFF59E0B),
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                        )
                                    }
                                    items(recentThree, key = { "rc_${it.pageId}" }) { page ->
                                        SidebarRecentPageRow(
                                            page = page,
                                            pathSubtitle = buildNotebookPathLabel(page.notebookId),
                                            isActive = page.pageId == activePageId,
                                            onClick = { onPageSelected(page.notebookId, page.pageId) },
                                            onRename = { pageToRename = page },
                                            onMoveToTrash = { onMovePagesToTrash(listOf(page.pageId)) }
                                        )
                                    }
                                    item(key = "root_divider") {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(vertical = 6.dp),
                                            color = DividerDefaults.color.copy(alpha = 0.35f)
                                        )
                                    }
                                }

                                val rootFolders = foldersByParent[null] ?: emptyList()
                                val rootNotebooks = notebooksByFolder[null] ?: emptyList()

                                item(key = "root_subjects_header") {
                                    Text(
                                        text = "SUBJECTS & NOTEBOOKS (${rootFolders.size + rootNotebooks.size})",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.7.sp,
                                        color = Color.Gray,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                    )
                                }

                                items(rootFolders, key = { "rf_${it.folderId}" }) { folder ->
                                    val nbCount = notebooksByFolder[folder.folderId]?.size ?: 0
                                    val subCount = foldersByParent[folder.folderId]?.size ?: 0
                                    val pCount = countFolderPages(folder.folderId)
                                    val summary = buildString {
                                        if (subCount > 0) append("$subCount topics · ")
                                        append("$nbCount notebooks · $pCount pages")
                                    }
                                    SidebarBrowseFolderRow(
                                        folder = folder,
                                        subSummary = summary,
                                        isSelected = selectedFolderIds.contains(folder.folderId),
                                        isMultiSelectMode = isMultiSelectMode,
                                        onToggleSelect = {
                                            if (selectedFolderIds.contains(folder.folderId)) selectedFolderIds.remove(folder.folderId) else selectedFolderIds.add(folder.folderId)
                                        },
                                        onClick = { browseFolderId = folder.folderId },
                                        onAddNotebook = { folderForNewNotebook = folder.folderId },
                                        onRename = { folderToRename = folder },
                                        onDelete = { folderToDelete = folder }
                                    )
                                }

                                items(rootNotebooks, key = { "rnb_${it.notebookId}" }) { nb ->
                                    val pCount = pagesByNotebook[nb.notebookId]?.size ?: 0
                                    SidebarBrowseNotebookRow(
                                        notebook = nb,
                                        pageCount = pCount,
                                        subtitle = null,
                                        isSelected = selectedNotebookIds.contains(nb.notebookId),
                                        isMultiSelectMode = isMultiSelectMode,
                                        onToggleSelect = {
                                            if (selectedNotebookIds.contains(nb.notebookId)) selectedNotebookIds.remove(nb.notebookId) else selectedNotebookIds.add(nb.notebookId)
                                        },
                                        onClick = { browseNotebookId = nb.notebookId },
                                        onToggleStar = { onToggleNotebookStar(nb.notebookId, !nb.isStarred) },
                                        onAddPage = { targetNotebookForNewPage = nb },
                                        onRename = { notebookToRename = nb },
                                        onDelete = { notebookToDelete = nb },
                                        onExportBookPdf = { onExportNotebookPdf(nb.notebookId) }
                                    )
                                }
                            }
                        }

                        "RECENT" -> {
                            val now = System.currentTimeMillis()
                            val dayMs = 24L * 60L * 60L * 1000L
                            val sortedRecent = pages.sortedByDescending { it.modifiedAt }
                            val visibleRecent = sortedRecent.take(recentLimit)
                            val grouped = linkedMapOf<String, MutableList<PageEntity>>()
                            visibleRecent.forEach { p ->
                                val age = now - p.modifiedAt
                                val bucket = when {
                                    age < dayMs -> "TODAY"
                                    age < 2L * dayMs -> "YESTERDAY"
                                    age < 7L * dayMs -> "THIS WEEK"
                                    else -> "EARLIER"
                                }
                                grouped.getOrPut(bucket) { mutableListOf() }.add(p)
                            }
                            if (visibleRecent.isEmpty()) {
                                item(key = "recent_empty") {
                                    Text("No notes created yet.", fontSize = 12.sp, color = Color.Gray, modifier = Modifier.padding(16.dp))
                                }
                            } else {
                                grouped.forEach { (bucket, list) ->
                                    item(key = "rec_hdr_$bucket") {
                                        Text(
                                            text = bucket,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.7.sp,
                                            color = if (bucket == "TODAY") Color(0xFFF59E0B) else Color.Gray,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                                        )
                                    }
                                    items(list, key = { "rec_${it.pageId}" }) { page ->
                                        SidebarRecentPageRow(
                                            page = page,
                                            pathSubtitle = buildNotebookPathLabel(page.notebookId),
                                            isActive = page.pageId == activePageId,
                                            onClick = { onPageSelected(page.notebookId, page.pageId) },
                                            onRename = { pageToRename = page },
                                            onMoveToTrash = { onMovePagesToTrash(listOf(page.pageId)) }
                                        )
                                    }
                                }
                                if (sortedRecent.size > recentLimit) {
                                    item(key = "rec_load_more") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 8.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                                                .clickable { recentLimit += 30 }
                                                .padding(vertical = 9.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "Show more (${sortedRecent.size - recentLimit} older notes)",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color(0xFFF59E0B)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        "STARRED" -> {
                            val starredNotebooks = notebooks.filter { it.isStarred }
                            if (starredNotebooks.isEmpty()) {
                                item(key = "star_empty") {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(18.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(Icons.Default.StarBorder, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(28.dp))
                                        Text(
                                            text = "No starred notebooks yet",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Tap the star on any active notebook in Browse to pin it here for instant daily access.",
                                            fontSize = 11.sp,
                                            color = Color.Gray
                                        )
                                    }
                                }
                            } else {
                                item(key = "star_hdr") {
                                    Text(
                                        text = "PINNED NOTEBOOKS (${starredNotebooks.size})",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.7.sp,
                                        color = Color(0xFFF59E0B),
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                                    )
                                }
                                items(starredNotebooks, key = { "st_${it.notebookId}" }) { nb ->
                                    val pCount = pagesByNotebook[nb.notebookId]?.size ?: 0
                                    SidebarBrowseNotebookRow(
                                        notebook = nb,
                                        pageCount = pCount,
                                        subtitle = buildNotebookPathLabel(nb.notebookId),
                                        isSelected = selectedNotebookIds.contains(nb.notebookId),
                                        isMultiSelectMode = isMultiSelectMode,
                                        onToggleSelect = {
                                            if (selectedNotebookIds.contains(nb.notebookId)) selectedNotebookIds.remove(nb.notebookId) else selectedNotebookIds.add(nb.notebookId)
                                        },
                                        onClick = {
                                            sidebarViewMode = "BROWSE"
                                            appSettings.sidebarViewMode = "BROWSE"
                                            browseFolderId = nb.folderId
                                            browseNotebookId = nb.notebookId
                                        },
                                        onToggleStar = { onToggleNotebookStar(nb.notebookId, false) },
                                        onAddPage = { targetNotebookForNewPage = nb },
                                        onRename = { notebookToRename = nb },
                                        onDelete = { notebookToDelete = nb },
                                        onOpenIndex = { onOpenNotebookIndex(nb.notebookId) },
                                        onExportBookPdf = { onExportNotebookPdf(nb.notebookId) }
                                    )
                                }
                            }
                        }

                        else -> { // "TREE"
                            val rootFolders = folders.filter { it.parentFolderId == null }
                            val rootNotebooks = notebooks.filter { it.folderId == null }

                            items(rootFolders, key = { "tf_${it.folderId}" }) { folder ->
                                FolderTreeItem(
                                    folder = folder,
                                    allFolders = folders,
                                    allNotebooks = notebooks,
                                    allPages = pages,
                                    activePageId = activePageId,
                                    expandedFolders = expandedFolders,
                                    expandedNotebooks = expandedNotebooks,
                                    isMultiSelectMode = isMultiSelectMode,
                                    isPageSelected = { selectedPageIds.contains(it) },
                                    onTogglePageSelection = {
                                        if (selectedPageIds.contains(it)) selectedPageIds.remove(it) else selectedPageIds.add(it)
                                    },
                                    isFolderSelected = { selectedFolderIds.contains(it) },
                                    onToggleFolderSelection = {
                                        if (selectedFolderIds.contains(it)) selectedFolderIds.remove(it) else selectedFolderIds.add(it)
                                    },
                                    onDeleteFolderClick = { folderToDelete = it },
                                    onChangeFolderIconClick = { itemForIconPicker = it },
                                    isNotebookSelected = { selectedNotebookIds.contains(it) },
                                    onToggleNotebookSelection = {
                                        if (selectedNotebookIds.contains(it)) selectedNotebookIds.remove(it) else selectedNotebookIds.add(it)
                                    },
                                    onDeleteNotebookClick = { notebookToDelete = it },
                                    onChangeNotebookIconClick = { itemForIconPicker = it },
                                    onPageSelected = onPageSelected,
                                    onAddSubtopic = { parentFolderForNewSubtopic = it },
                                    onAddNotebook = { folderForNewNotebook = it },
                                    onAddPage = { targetNotebookForNewPage = it },
                                    onRenameFolder = { folderToRename = it },
                                    onRenameNotebook = { notebookToRename = it },
                                    onRenamePage = { pageToRename = it },
                                    onMoveToTrash = { onMovePagesToTrash(listOf(it.pageId)) },
                                    onExportNotebookPdf = onExportNotebookPdf,
                                    indentLevel = 0
                                )
                            }

                            items(rootNotebooks, key = { "tnb_${it.notebookId}" }) { nb ->
                                NotebookTreeItem(
                                    notebook = nb,
                                    allPages = pages,
                                    activePageId = activePageId,
                                    expandedNotebooks = expandedNotebooks,
                                    isMultiSelectMode = isMultiSelectMode,
                                    isPageSelected = { selectedPageIds.contains(it) },
                                    onTogglePageSelection = {
                                        if (selectedPageIds.contains(it)) selectedPageIds.remove(it) else selectedPageIds.add(it)
                                    },
                                    isNotebookSelected = { selectedNotebookIds.contains(it) },
                                    onToggleNotebookSelection = {
                                        if (selectedNotebookIds.contains(it)) selectedNotebookIds.remove(it) else selectedNotebookIds.add(it)
                                    },
                                    onDeleteNotebookClick = { notebookToDelete = it },
                                    onChangeNotebookIconClick = { itemForIconPicker = it },
                                    onPageSelected = onPageSelected,
                                    onAddPage = { targetNotebookForNewPage = it },
                                    onRenameNotebook = { notebookToRename = it },
                                    onRenamePage = { pageToRename = it },
                                    onMoveToTrash = { onMovePagesToTrash(listOf(it.pageId)) },
                                    onExportBookPdf = { onExportNotebookPdf(nb.notebookId) },
                                    indentLevel = 0
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Dialog: Create Root Subject (Folder)
    if (showCreateSubjectDialog) {
        var subjectName by remember { mutableStateOf("") }
        var chosenIconKey by remember { mutableStateOf<String?>(null) }
        var showPickerForNewSubject by remember { mutableStateOf(false) }

        val activeTag = remember(subjectName, chosenIconKey) {
            resolveBrandTag(subjectName.ifBlank { "Subject" }, chosenIconKey, isFolder = true, isSubject = true)
        }

        AlertDialog(
            onDismissRequest = { showCreateSubjectDialog = false },
            title = { Text("New Subject / Root Folder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = subjectName,
                        onValueChange = { subjectName = it },
                        label = { Text("Subject Name (e.g. Java, System Design, DSA)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = activeTag.badgeBg,
                            modifier = Modifier.padding(end = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (activeTag.emoji != null) {
                                    Text(activeTag.emoji, fontSize = 14.sp)
                                } else {
                                    Icon(activeTag.icon, contentDescription = null, tint = activeTag.iconTint, modifier = Modifier.size(16.dp))
                                }
                                Text(activeTag.badgeLabel, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = activeTag.badgeText)
                            }
                        }

                        OutlinedButton(
                            onClick = { showPickerForNewSubject = true },
                            modifier = Modifier.height(36.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                        ) {
                            Icon(Icons.Default.Palette, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Choose Logo", fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val name = subjectName.trim()
                        if (name.isNotEmpty()) {
                            onCreateFolder(name, null, chosenIconKey)
                            showCreateSubjectDialog = false
                        }
                    }
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showCreateSubjectDialog = false }) {
                    Text("Cancel")
                }
            }
        )

        if (showPickerForNewSubject) {
            IconPickerDialog(
                initialIconKey = chosenIconKey,
                targetName = subjectName.ifBlank { "Subject" },
                onIconSelected = { key ->
                    chosenIconKey = key
                    showPickerForNewSubject = false
                },
                onDismissRequest = { showPickerForNewSubject = false }
            )
        }
    }

    // Dialog: Create Subtopic (Folder under Subject)
    parentFolderForNewSubtopic?.let { parentId ->
        var subtopicName by remember { mutableStateOf("") }
        var chosenIconKey by remember { mutableStateOf<String?>(null) }
        var showPickerForNewSubtopic by remember { mutableStateOf(false) }

        val activeTag = remember(subtopicName, chosenIconKey) {
            resolveBrandTag(subtopicName.ifBlank { "Topic" }, chosenIconKey, isFolder = true, isSubject = false)
        }

        AlertDialog(
            onDismissRequest = { parentFolderForNewSubtopic = null },
            title = { Text("New Topic / Folder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = subtopicName,
                        onValueChange = { subtopicName = it },
                        label = { Text("Topic Name (e.g. DP, Trees, Load Balancers)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = activeTag.badgeBg,
                            modifier = Modifier.padding(end = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (activeTag.emoji != null) {
                                    Text(activeTag.emoji, fontSize = 14.sp)
                                } else {
                                    Icon(activeTag.icon, contentDescription = null, tint = activeTag.iconTint, modifier = Modifier.size(16.dp))
                                }
                                Text(activeTag.badgeLabel, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = activeTag.badgeText)
                            }
                        }

                        OutlinedButton(
                            onClick = { showPickerForNewSubtopic = true },
                            modifier = Modifier.height(36.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                        ) {
                            Icon(Icons.Default.Palette, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Choose Logo", fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val name = subtopicName.trim()
                        if (name.isNotEmpty()) {
                            onCreateFolder(name, parentId, chosenIconKey)
                            parentFolderForNewSubtopic = null
                        }
                    }
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { parentFolderForNewSubtopic = null }) {
                    Text("Cancel")
                }
            }
        )

        if (showPickerForNewSubtopic) {
            IconPickerDialog(
                initialIconKey = chosenIconKey,
                targetName = subtopicName.ifBlank { "Topic" },
                onIconSelected = { key ->
                    chosenIconKey = key
                    showPickerForNewSubtopic = false
                },
                onDismissRequest = { showPickerForNewSubtopic = false }
            )
        }
    }

    // Dialog: Create Notebook under Folder
    folderForNewNotebook?.let { fId ->
        var notebookTitle by remember { mutableStateOf("") }
        var chosenIconKey by remember { mutableStateOf<String?>(null) }
        var showPickerForNewNotebook by remember { mutableStateOf(false) }

        val activeTag = remember(notebookTitle, chosenIconKey) {
            resolveBrandTag(notebookTitle.ifBlank { "Notebook" }, chosenIconKey, isFolder = false, isSubject = false)
        }

        AlertDialog(
            onDismissRequest = { folderForNewNotebook = null },
            title = { Text("New Topic Notebook") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = notebookTitle,
                        onValueChange = { notebookTitle = it },
                        label = { Text("Notebook Title (e.g. Consistent Hashing, Two Pointers)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = activeTag.badgeBg,
                            modifier = Modifier.padding(end = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (activeTag.emoji != null) {
                                    Text(activeTag.emoji, fontSize = 14.sp)
                                } else {
                                    Icon(activeTag.icon, contentDescription = null, tint = activeTag.iconTint, modifier = Modifier.size(16.dp))
                                }
                                Text(activeTag.badgeLabel, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = activeTag.badgeText)
                            }
                        }

                        OutlinedButton(
                            onClick = { showPickerForNewNotebook = true },
                            modifier = Modifier.height(36.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                        ) {
                            Icon(Icons.Default.Palette, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Choose Logo", fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val title = notebookTitle.trim()
                        if (title.isNotEmpty()) {
                            onCreateNotebook(title, fId, chosenIconKey)
                            folderForNewNotebook = null
                        }
                    }
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { folderForNewNotebook = null }) {
                    Text("Cancel")
                }
            }
        )

        if (showPickerForNewNotebook) {
            IconPickerDialog(
                initialIconKey = chosenIconKey,
                targetName = notebookTitle.ifBlank { "Notebook" },
                onIconSelected = { key ->
                    chosenIconKey = key
                    showPickerForNewNotebook = false
                },
                onDismissRequest = { showPickerForNewNotebook = false }
            )
        }
    }

    // Dialog: Create Page under Notebook
    targetNotebookForNewPage?.let { nb ->
        var pageTitle by remember { mutableStateOf("") }
        var isProblemType by remember { mutableStateOf(false) }
        var selectedTemplate by remember { mutableStateOf(PaperTemplate.GRID) }
        var difficulty by remember { mutableStateOf("Medium") }
        var sourceUrl by remember { mutableStateOf("") }
        var tags by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { targetNotebookForNewPage = null },
            title = { Text("Add Note to ${nb.title}") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (!isProblemType) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { isProblemType = false }
                        ) {
                            Text(
                                text = "General Note",
                                modifier = Modifier.padding(vertical = 8.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                fontWeight = if (!isProblemType) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 12.sp,
                                color = if (!isProblemType) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isProblemType) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { isProblemType = true }
                        ) {
                            Text(
                                text = "Problem / DSA",
                                modifier = Modifier.padding(vertical = 8.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                fontWeight = if (isProblemType) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 12.sp,
                                color = if (isProblemType) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    OutlinedTextField(
                        value = pageTitle,
                        onValueChange = { pageTitle = it },
                        label = { Text(if (isProblemType) "Problem Name (e.g. Q1 - Two Sum)" else "Note Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (!isProblemType) {
                        Text("Paper Template:", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(
                                PaperTemplate.RULED to "Ruled",
                                PaperTemplate.GRID to "Grid",
                                PaperTemplate.DOT to "Dot",
                                PaperTemplate.HEX to "Hex",
                                PaperTemplate.BLANK to "Blank"
                            ).forEach { (tmpl, label) ->
                                FilterChip(
                                    selected = selectedTemplate == tmpl,
                                    onClick = { selectedTemplate = tmpl },
                                    label = { Text(label, fontSize = 11.sp) }
                                )
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = sourceUrl,
                            onValueChange = { sourceUrl = it },
                            label = { Text("Problem URL (Code360, LeetCode, GFG, Codeforces, Wikipedia)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = tags,
                            onValueChange = { tags = it },
                            label = { Text("Tags (comma-separated, e.g. Array, Two Pointers)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Difficulty:", fontSize = 12.sp)
                            listOf("Easy", "Medium", "Hard").forEach { d ->
                                FilterChip(
                                    selected = difficulty == d,
                                    onClick = { difficulty = d },
                                    label = { Text(d, fontSize = 11.sp) }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val title = pageTitle.trim().ifEmpty { if (isProblemType) "Untitled Problem" else "Untitled Note" }
                        if (isProblemType) {
                            onCreateProblemPage(nb.notebookId, title, sourceUrl.trim(), difficulty, tags.trim())
                        } else {
                            onCreateGeneralPage(nb.notebookId, title, selectedTemplate)
                        }
                        targetNotebookForNewPage = null
                    }
                ) {
                    Text("Add Note")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { targetNotebookForNewPage = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Dialog: Rename Page
    pageToRename?.let { page ->
        var newTitle by remember { mutableStateOf(page.title) }
        AlertDialog(
            onDismissRequest = { pageToRename = null },
            icon = { Icon(Icons.Default.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Rename Note Page") },
            text = {
                OutlinedTextField(
                    value = newTitle,
                    onValueChange = { newTitle = it },
                    label = { Text("Page Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val title = newTitle.trim()
                        if (title.isNotEmpty()) {
                            onRenamePage(page.pageId, title)
                            pageToRename = null
                        }
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { pageToRename = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Dialog: Rename Notebook
    notebookToRename?.let { nb ->
        var newTitle by remember { mutableStateOf(nb.title) }
        AlertDialog(
            onDismissRequest = { notebookToRename = null },
            icon = { Icon(Icons.Default.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Rename Notebook") },
            text = {
                OutlinedTextField(
                    value = newTitle,
                    onValueChange = { newTitle = it },
                    label = { Text("Notebook Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val title = newTitle.trim()
                        if (title.isNotEmpty()) {
                            onRenameNotebook(nb.notebookId, title)
                            notebookToRename = null
                        }
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { notebookToRename = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Dialog: Rename Folder
    folderToRename?.let { folder ->
        var newName by remember { mutableStateOf(folder.name) }
        AlertDialog(
            onDismissRequest = { folderToRename = null },
            icon = { Icon(Icons.Default.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Rename Folder") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Folder Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val name = newName.trim()
                        if (name.isNotEmpty()) {
                            onRenameFolder(folder.folderId, name)
                            folderToRename = null
                        }
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { folderToRename = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Dialog: Confirm Multi-Delete
    if (showConfirmMultiDelete) {
        val totalSelected = selectedFolderIds.size + selectedNotebookIds.size + selectedPageIds.size
        AlertDialog(
            onDismissRequest = { showConfirmMultiDelete = false },
            icon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Move to Trash?") },
            text = {
                Text("Move $totalSelected selected item(s) to Trash? All contained notes will be safely preserved in the 30-day Trash where you can restore them.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onMoveItemsToTrash(selectedFolderIds.toList(), selectedNotebookIds.toList(), selectedPageIds.toList())
                        selectedFolderIds.clear()
                        selectedNotebookIds.clear()
                        selectedPageIds.clear()
                        isMultiSelectMode = false
                        showConfirmMultiDelete = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Move to Trash", color = MaterialTheme.colorScheme.onError)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showConfirmMultiDelete = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Dialog: Delete Single Folder / Subject
    folderToDelete?.let { folder ->
        AlertDialog(
            onDismissRequest = { folderToDelete = null },
            icon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Delete '${folder.name}'?") },
            text = {
                Text("Delete this folder and all its topics? All contained notes will be moved to the 30-day Trash where they can be restored.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteFolder(folder.folderId)
                        folderToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete to Trash", color = MaterialTheme.colorScheme.onError)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { folderToDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Dialog: Delete Single Notebook
    notebookToDelete?.let { nb ->
        AlertDialog(
            onDismissRequest = { notebookToDelete = null },
            icon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Delete '${nb.title}'?") },
            text = {
                Text("Delete this notebook? All contained notes will be moved to the 30-day Trash where they can be restored.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteNotebook(nb.notebookId)
                        notebookToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete to Trash", color = MaterialTheme.colorScheme.onError)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { notebookToDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Dialog: Trash / Recycle Bin (30-day put-back retention)
    if (showTrashDialog) {
        AlertDialog(
            onDismissRequest = { showTrashDialog = false },
            icon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Trash / Recycle Bin") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                ) {
                    Text(
                        text = "Notes are safely preserved here for 30 days before permanent deletion. Tap 'Put Back' to restore a note.",
                        fontSize = 12.sp,
                        color = Color.Gray,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )

                    if (trashPages.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Trash is empty.", color = Color.Gray, fontSize = 14.sp)
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            trashPages.forEach { page ->
                                val deletedAt = page.deletedAt ?: page.modifiedAt
                                val daysAgo = ((System.currentTimeMillis() - deletedAt) / (1000L * 60 * 60 * 24)).toInt().coerceAtLeast(0)
                                val daysRemaining = (30 - daysAgo).coerceAtLeast(1)

                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = page.title,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "Deleted $daysAgo days ago • $daysRemaining days left to put back",
                                                fontSize = 11.sp,
                                                color = Color(0xFFBA1A1A)
                                            )
                                        }

                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Button(
                                                onClick = {
                                                    onRestorePageFromTrash(page.pageId)
                                                },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                            ) {
                                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Put Back", fontSize = 11.sp)
                                            }

                                            IconButton(
                                                onClick = {
                                                    onDeletePagePermanently(page.pageId)
                                                },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.Delete,
                                                    contentDescription = "Delete Forever",
                                                    tint = MaterialTheme.colorScheme.error,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (trashPages.isNotEmpty()) {
                    OutlinedButton(
                        onClick = {
                            onEmptyTrash()
                            showTrashDialog = false
                        },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text("Empty Trash")
                    }
                }
            },
            dismissButton = {
                Button(onClick = { showTrashDialog = false }) {
                    Text("Close")
                }
            }
        )
    }

    // Icon Picker Dialog for Subject / Topic / Notebook
    when (val target = itemForIconPicker) {
        is FolderEntity -> {
            IconPickerDialog(
                initialIconKey = target.iconKey,
                targetName = target.name,
                onIconSelected = { key ->
                    onChangeFolderIcon(target.folderId, key)
                    itemForIconPicker = null
                },
                onDismissRequest = { itemForIconPicker = null }
            )
        }
        is NotebookEntity -> {
            IconPickerDialog(
                initialIconKey = target.iconKey,
                targetName = target.title,
                onIconSelected = { key ->
                    onChangeNotebookIcon(target.notebookId, key)
                    itemForIconPicker = null
                },
                onDismissRequest = { itemForIconPicker = null }
            )
        }
    }
}

@Composable
private fun FolderTreeItem(
    folder: FolderEntity,
    allFolders: List<FolderEntity>,
    allNotebooks: List<NotebookEntity>,
    allPages: List<PageEntity>,
    activePageId: String?,
    expandedFolders: MutableMap<String, Boolean>,
    expandedNotebooks: MutableMap<String, Boolean>,
    isMultiSelectMode: Boolean,
    isPageSelected: (String) -> Boolean,
    onTogglePageSelection: (String) -> Unit,
    isFolderSelected: (String) -> Boolean = { false },
    onToggleFolderSelection: (String) -> Unit = {},
    onDeleteFolderClick: (FolderEntity) -> Unit = {},
    onChangeFolderIconClick: (FolderEntity) -> Unit = {},
    isNotebookSelected: (String) -> Boolean = { false },
    onToggleNotebookSelection: (String) -> Unit = {},
    onDeleteNotebookClick: (NotebookEntity) -> Unit = {},
    onChangeNotebookIconClick: (NotebookEntity) -> Unit = {},
    onPageSelected: (notebookId: String, pageId: String) -> Unit,
    onAddSubtopic: (parentFolderId: String) -> Unit,
    onAddNotebook: (folderId: String) -> Unit,
    onAddPage: (NotebookEntity) -> Unit,
    onRenameFolder: (FolderEntity) -> Unit,
    onRenameNotebook: (NotebookEntity) -> Unit,
    onRenamePage: (PageEntity) -> Unit,
    onMoveToTrash: (PageEntity) -> Unit,
    onExportNotebookPdf: (notebookId: String) -> Unit = {},
    indentLevel: Int
) {
    val context = LocalContext.current
    val appSettings = remember { AppSettings(context) }
    val isExpanded = expandedFolders[folder.folderId] == true
    val subFolders = allFolders.filter { it.parentFolderId == folder.folderId }
    val childNotebooks = allNotebooks.filter { it.folderId == folder.folderId }
    val brandTag = resolveBrandTag(folder.name, folder.iconKey, isFolder = true, isSubject = indentLevel == 0)
    var isMenuOpen by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = (indentLevel * 14).dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable {
                    val next = !isExpanded
                    expandedFolders[folder.folderId] = next
                    val currentSet = appSettings.collapsedFolderIds.toMutableSet()
                    if (next) currentSet.remove(folder.folderId) else currentSet.add(folder.folderId)
                    appSettings.collapsedFolderIds = currentSet
                }
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (isMultiSelectMode) {
                Checkbox(
                    checked = isFolderSelected(folder.folderId),
                    onCheckedChange = { onToggleFolderSelection(folder.folderId) },
                    modifier = Modifier.size(24.dp)
                )
            }

            Icon(
                imageVector = if (isExpanded) Icons.Default.ExpandMore else Icons.Default.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = Color.Gray
            )
            if (brandTag.emoji != null) {
                Text(
                    text = brandTag.emoji,
                    fontSize = 16.sp,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            } else {
                Icon(
                    imageVector = brandTag.icon,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = brandTag.iconTint
                )
            }
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = brandTag.badgeBg
            ) {
                Text(
                    text = brandTag.badgeLabel,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = brandTag.badgeText,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
            Text(
                text = folder.name,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )

            // Menu button for Folder (Add Subtopic, Add Notebook, Rename, Delete)
            Box {
                IconButton(
                    onClick = { isMenuOpen = true },
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Add inside folder",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }

                DropdownMenu(
                    expanded = isMenuOpen,
                    onDismissRequest = { isMenuOpen = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(if (indentLevel == 0) "+ Add Topic (Folder)" else "+ Add Subtopic (Folder)") },
                        onClick = {
                            isMenuOpen = false
                            onAddSubtopic(folder.folderId)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("+ Add Subtopic Notebook") },
                        onClick = {
                            isMenuOpen = false
                            onAddNotebook(folder.folderId)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("✏️ Rename Folder") },
                        onClick = {
                            isMenuOpen = false
                            onRenameFolder(folder)
                        }
                    )
                    DropdownMenuItem(
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                Text("🎨 Change Logo / Icon")
                            }
                        },
                        onClick = {
                            isMenuOpen = false
                            onChangeFolderIconClick(folder)
                        }
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    DropdownMenuItem(
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                                Text(if (indentLevel == 0) "Delete Subject..." else "Delete Topic...", color = MaterialTheme.colorScheme.error)
                            }
                        },
                        onClick = {
                            isMenuOpen = false
                            onDeleteFolderClick(folder)
                        }
                    )
                }
            }
        }

        AnimatedVisibility(visible = isExpanded) {
            Column {
                // Subfolders
                subFolders.forEach { sub ->
                    FolderTreeItem(
                        folder = sub,
                        allFolders = allFolders,
                        allNotebooks = allNotebooks,
                        allPages = allPages,
                        activePageId = activePageId,
                        expandedFolders = expandedFolders,
                        expandedNotebooks = expandedNotebooks,
                        isMultiSelectMode = isMultiSelectMode,
                        isPageSelected = isPageSelected,
                        onTogglePageSelection = onTogglePageSelection,
                        isFolderSelected = isFolderSelected,
                        onToggleFolderSelection = onToggleFolderSelection,
                        onDeleteFolderClick = onDeleteFolderClick,
                        onChangeFolderIconClick = onChangeFolderIconClick,
                        isNotebookSelected = isNotebookSelected,
                        onToggleNotebookSelection = onToggleNotebookSelection,
                        onDeleteNotebookClick = onDeleteNotebookClick,
                        onChangeNotebookIconClick = onChangeNotebookIconClick,
                        onPageSelected = onPageSelected,
                        onAddSubtopic = onAddSubtopic,
                        onAddNotebook = onAddNotebook,
                        onAddPage = onAddPage,
                        onRenameFolder = onRenameFolder,
                        onRenameNotebook = onRenameNotebook,
                        onRenamePage = onRenamePage,
                        onMoveToTrash = onMoveToTrash,
                        onExportNotebookPdf = onExportNotebookPdf,
                        indentLevel = indentLevel + 1
                    )
                }
                // Child Notebooks
                childNotebooks.forEach { nb ->
                    NotebookTreeItem(
                        notebook = nb,
                        allPages = allPages,
                        activePageId = activePageId,
                        expandedNotebooks = expandedNotebooks,
                        isMultiSelectMode = isMultiSelectMode,
                        isPageSelected = isPageSelected,
                        onTogglePageSelection = onTogglePageSelection,
                        isNotebookSelected = isNotebookSelected,
                        onToggleNotebookSelection = onToggleNotebookSelection,
                        onDeleteNotebookClick = onDeleteNotebookClick,
                        onChangeNotebookIconClick = onChangeNotebookIconClick,
                        onPageSelected = onPageSelected,
                        onAddPage = onAddPage,
                        onRenameNotebook = onRenameNotebook,
                        onRenamePage = onRenamePage,
                        onMoveToTrash = onMoveToTrash,
                        onExportBookPdf = { onExportNotebookPdf(nb.notebookId) },
                        indentLevel = indentLevel + 1
                    )
                }
            }
        }
    }
}

@Composable
private fun NotebookTreeItem(
    notebook: NotebookEntity,
    allPages: List<PageEntity>,
    activePageId: String?,
    expandedNotebooks: MutableMap<String, Boolean>,
    isMultiSelectMode: Boolean,
    isPageSelected: (String) -> Boolean,
    onTogglePageSelection: (String) -> Unit,
    isNotebookSelected: (String) -> Boolean = { false },
    onToggleNotebookSelection: (String) -> Unit = {},
    onDeleteNotebookClick: (NotebookEntity) -> Unit = {},
    onChangeNotebookIconClick: (NotebookEntity) -> Unit = {},
    onPageSelected: (notebookId: String, pageId: String) -> Unit,
    onAddPage: (NotebookEntity) -> Unit,
    onRenameNotebook: (NotebookEntity) -> Unit,
    onRenamePage: (PageEntity) -> Unit,
    onMoveToTrash: (PageEntity) -> Unit,
    onExportBookPdf: () -> Unit = {},
    indentLevel: Int
) {
    val context = LocalContext.current
    val appSettings = remember { AppSettings(context) }
    val isExpanded = expandedNotebooks[notebook.notebookId] == true
    val childPages = allPages.filter { it.notebookId == notebook.notebookId }.sortedBy { it.pageIndex }
    val brandTag = resolveBrandTag(notebook.title, notebook.iconKey, isFolder = false, isSubject = false)
    var isMenuOpen by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = (indentLevel * 14).dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable {
                    val next = !isExpanded
                    expandedNotebooks[notebook.notebookId] = next
                    val currentSet = appSettings.collapsedNotebookIds.toMutableSet()
                    if (next) currentSet.remove(notebook.notebookId) else currentSet.add(notebook.notebookId)
                    appSettings.collapsedNotebookIds = currentSet
                }
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (isMultiSelectMode) {
                Checkbox(
                    checked = isNotebookSelected(notebook.notebookId),
                    onCheckedChange = { onToggleNotebookSelection(notebook.notebookId) },
                    modifier = Modifier.size(24.dp)
                )
            }

            Icon(
                imageVector = if (isExpanded) Icons.Default.ExpandMore else Icons.Default.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = Color.Gray
            )
            if (brandTag.emoji != null) {
                Text(
                    text = brandTag.emoji,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            } else {
                Icon(
                    imageVector = brandTag.icon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = brandTag.iconTint
                )
            }
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = brandTag.badgeBg
            ) {
                Text(
                    text = brandTag.badgeLabel,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = brandTag.badgeText,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
            Text(
                text = notebook.title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            if (notebook.isStarred) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = "Starred",
                    tint = Color(0xFFFFB300),
                    modifier = Modifier.size(14.dp)
                )
            }

            // Notebook Options (Add Note, Rename, Delete)
            Box {
                IconButton(
                    onClick = { isMenuOpen = true },
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Notebook options",
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(16.dp)
                    )
                }

                DropdownMenu(
                    expanded = isMenuOpen,
                    onDismissRequest = { isMenuOpen = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("+ Add Note") },
                        onClick = {
                            isMenuOpen = false
                            onAddPage(notebook)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("📕 Export Book PDF") },
                        onClick = {
                            isMenuOpen = false
                            onExportBookPdf()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("✏️ Rename Notebook") },
                        onClick = {
                            isMenuOpen = false
                            onRenameNotebook(notebook)
                        }
                    )
                    DropdownMenuItem(
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                Text("🎨 Change Logo / Icon")
                            }
                        },
                        onClick = {
                            isMenuOpen = false
                            onChangeNotebookIconClick(notebook)
                        }
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    DropdownMenuItem(
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                                Text("Delete Notebook...", color = MaterialTheme.colorScheme.error)
                            }
                        },
                        onClick = {
                            isMenuOpen = false
                            onDeleteNotebookClick(notebook)
                        }
                    )
                }
            }
        }

        AnimatedVisibility(visible = isExpanded) {
            Column {
                childPages.forEach { page ->
                    PageRowItem(
                        page = page,
                        isSelected = page.pageId == activePageId,
                        isMultiSelectMode = isMultiSelectMode,
                        isChecked = isPageSelected(page.pageId),
                        onCheckedChange = { onTogglePageSelection(page.pageId) },
                        onClick = {
                            if (isMultiSelectMode) {
                                onTogglePageSelection(page.pageId)
                            } else {
                                onPageSelected(notebook.notebookId, page.pageId)
                            }
                        },
                        onRenamePage = onRenamePage,
                        onMoveToTrash = onMoveToTrash,
                        indentLevel = indentLevel + 1
                    )
                }
            }
        }
    }
}

@Composable
private fun PageRowItem(
    page: PageEntity,
    isSelected: Boolean,
    isMultiSelectMode: Boolean,
    isChecked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onClick: () -> Unit,
    onRenamePage: (PageEntity) -> Unit,
    onMoveToTrash: (PageEntity) -> Unit,
    indentLevel: Int
) {
    val statusDotColor = when (page.problemStatus) {
        "Solved" -> Color(0xFF146C2E)
        "Revisit" -> Color(0xFFBA1A1A)
        "Mastered" -> Color(0xFF6750A4)
        else -> Color.Gray
    }
    var isMenuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (indentLevel * 14 + 10).dp, top = 2.dp, bottom = 2.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (isSelected && !isMultiSelectMode) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (isMultiSelectMode) {
            Checkbox(
                checked = isChecked,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.size(24.dp)
            )
        } else {
            // Status indicator dot
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(statusDotColor)
            )
        }

        // Page Number Badge: P1, P2... Pn
        Surface(
            shape = RoundedCornerShape(4.dp),
            color = if (isSelected && !isMultiSelectMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
        ) {
            Text(
                text = "P${page.pageIndex + 1}",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = if (isSelected && !isMultiSelectMode) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
            )
        }

        Icon(
            imageVector = Icons.Default.Description,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = if (isSelected && !isMultiSelectMode) MaterialTheme.colorScheme.primary else Color.Gray
        )

        Text(
            text = page.title,
            fontSize = 12.sp,
            fontWeight = if (isSelected && !isMultiSelectMode) FontWeight.Bold else FontWeight.Normal,
            color = if (isSelected && !isMultiSelectMode) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )

        // Difficulty tag if problem page
        page.difficulty?.let { diff ->
            val diffColor = when (diff.lowercase()) {
                "easy" -> Color(0xFF146C2E)
                "medium" -> Color(0xFFB26A00)
                "hard" -> Color(0xFFBA1A1A)
                else -> Color.Gray
            }
            Text(
                text = diff,
                fontSize = 10.sp,
                color = diffColor,
                fontWeight = FontWeight.Bold
            )
        }

        // Trailing 3-dots menu for Rename & Move to Trash
        if (!isMultiSelectMode) {
            Box {
                IconButton(
                    onClick = { isMenuOpen = true },
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Options",
                        tint = Color.Gray,
                        modifier = Modifier.size(16.dp)
                    )
                }

                DropdownMenu(
                    expanded = isMenuOpen,
                    onDismissRequest = { isMenuOpen = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("✏️ Rename Note") },
                        onClick = {
                            isMenuOpen = false
                            onRenamePage(page)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("🗑️ Move to Trash") },
                        onClick = {
                            isMenuOpen = false
                            onMoveToTrash(page)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SidebarBrowseFolderRow(
    folder: FolderEntity,
    subSummary: String,
    isSelected: Boolean,
    isMultiSelectMode: Boolean,
    onToggleSelect: () -> Unit,
    onClick: () -> Unit,
    onAddNotebook: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val brandTag = resolveBrandTag(folder.name, folder.iconKey, isFolder = true, isSubject = folder.parentFolderId == null)
    var isMenuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (isSelected) Color(0xFFF59E0B).copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
            .clickable {
                if (isMultiSelectMode) onToggleSelect() else onClick()
            }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isMultiSelectMode) {
            Checkbox(
                checked = isSelected,
                onCheckedChange = { onToggleSelect() },
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        if (brandTag.emoji != null) {
            Text(brandTag.emoji, fontSize = 16.sp)
        } else {
            Icon(brandTag.icon, contentDescription = null, tint = brandTag.iconTint, modifier = Modifier.size(18.dp))
        }
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = folder.name,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subSummary,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Box {
            IconButton(onClick = { isMenuOpen = true }, modifier = Modifier.size(26.dp)) {
                Icon(Icons.Default.MoreVert, contentDescription = "More", modifier = Modifier.size(15.dp), tint = Color.Gray)
            }
            DropdownMenu(expanded = isMenuOpen, onDismissRequest = { isMenuOpen = false }) {
                DropdownMenuItem(text = { Text("📓 New Notebook") }, onClick = { isMenuOpen = false; onAddNotebook() })
                DropdownMenuItem(text = { Text("✏️ Rename") }, onClick = { isMenuOpen = false; onRename() })
                DropdownMenuItem(text = { Text("🗑️ Delete") }, onClick = { isMenuOpen = false; onDelete() })
            }
        }
        Icon(Icons.Default.ChevronRight, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.Gray)
    }
}

@Composable
private fun SidebarBrowseNotebookRow(
    notebook: NotebookEntity,
    pageCount: Int,
    subtitle: String?,
    isSelected: Boolean,
    isMultiSelectMode: Boolean,
    onToggleSelect: () -> Unit,
    onClick: () -> Unit,
    onToggleStar: () -> Unit,
    onAddPage: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onOpenIndex: (() -> Unit)? = null,
    onExportBookPdf: (() -> Unit)? = null
) {
    val brandTag = resolveBrandTag(notebook.title, notebook.iconKey, isFolder = false, isSubject = false)
    var isMenuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (isSelected) Color(0xFFF59E0B).copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
            .clickable {
                if (isMultiSelectMode) onToggleSelect() else onClick()
            }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isMultiSelectMode) {
            Checkbox(
                checked = isSelected,
                onCheckedChange = { onToggleSelect() },
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        if (brandTag.emoji != null) {
            Text(brandTag.emoji, fontSize = 15.sp)
        } else {
            Icon(brandTag.icon, contentDescription = null, tint = brandTag.iconTint, modifier = Modifier.size(17.dp))
        }
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = notebook.title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val infoLine = buildString {
                append("$pageCount ${if (pageCount == 1) "page" else "pages"}")
                if (!subtitle.isNullOrBlank()) {
                    append(" · ")
                    append(subtitle)
                }
            }
            Text(
                text = infoLine,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (onOpenIndex != null) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color(0xFFF59E0B).copy(alpha = 0.18f),
                modifier = Modifier
                    .padding(end = 2.dp)
                    .clickable { onOpenIndex() }
            ) {
                Text(
                    text = "Index",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFF59E0B),
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }
        }
        IconButton(onClick = onToggleStar, modifier = Modifier.size(26.dp)) {
            Icon(
                imageVector = if (notebook.isStarred) Icons.Default.Star else Icons.Default.StarBorder,
                contentDescription = "Star Notebook",
                tint = if (notebook.isStarred) Color(0xFFF59E0B) else Color.Gray,
                modifier = Modifier.size(15.dp)
            )
        }
        Box {
            IconButton(onClick = { isMenuOpen = true }, modifier = Modifier.size(26.dp)) {
                Icon(Icons.Default.MoreVert, contentDescription = "More", modifier = Modifier.size(15.dp), tint = Color.Gray)
            }
            DropdownMenu(expanded = isMenuOpen, onDismissRequest = { isMenuOpen = false }) {
                DropdownMenuItem(text = { Text("📄 New Topic Page") }, onClick = { isMenuOpen = false; onAddPage() })
                if (onExportBookPdf != null) {
                    DropdownMenuItem(text = { Text("📕 Export Book PDF") }, onClick = { isMenuOpen = false; onExportBookPdf() })
                }
                DropdownMenuItem(text = { Text("✏️ Rename Notebook") }, onClick = { isMenuOpen = false; onRename() })
                DropdownMenuItem(text = { Text("🗑️ Delete") }, onClick = { isMenuOpen = false; onDelete() })
            }
        }
    }
}

@Composable
private fun SidebarRecentPageRow(
    page: PageEntity,
    pathSubtitle: String,
    isActive: Boolean,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onMoveToTrash: () -> Unit
) {
    val dateFormatter = remember { SimpleDateFormat("dd MMM", Locale.getDefault()) }
    val dateStr = remember(page.modifiedAt) { dateFormatter.format(Date(page.modifiedAt)) }
    var isMenuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (isActive) Color(0xFFF59E0B).copy(alpha = 0.16f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
            )
            .border(
                width = if (isActive) 1.dp else 0.dp,
                color = if (isActive) Color(0xFFF59E0B).copy(alpha = 0.45f) else Color.Transparent,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.Description,
            contentDescription = null,
            tint = if (isActive) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = page.title.ifBlank { "Page ${page.pageIndex + 1}" },
                fontSize = 12.sp,
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                color = if (isActive) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (pathSubtitle.isNotBlank()) "$pathSubtitle · $dateStr" else dateStr,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        page.difficulty?.let { diff ->
            val diffColor = when (diff) {
                "Easy" -> Color(0xFF10B981)
                "Medium" -> Color(0xFFF59E0B)
                "Hard" -> Color(0xFFEF4444)
                else -> Color.Gray
            }
            Text(
                text = diff,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = diffColor,
                modifier = Modifier.padding(end = 4.dp)
            )
        }
        Box {
            IconButton(onClick = { isMenuOpen = true }, modifier = Modifier.size(24.dp)) {
                Icon(Icons.Default.MoreVert, contentDescription = "More", modifier = Modifier.size(14.dp), tint = Color.Gray)
            }
            DropdownMenu(expanded = isMenuOpen, onDismissRequest = { isMenuOpen = false }) {
                DropdownMenuItem(text = { Text("✏️ Rename Topic") }, onClick = { isMenuOpen = false; onRename() })
                DropdownMenuItem(text = { Text("🗑️ Move to Trash") }, onClick = { isMenuOpen = false; onMoveToTrash() })
            }
        }
    }
}
