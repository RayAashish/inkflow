package com.antigravity.note.library.sync

import kotlinx.serialization.Serializable

@Serializable
data class SyncFolderRecord(
    val folderId: String,
    val parentFolderId: String? = null,
    val name: String,
    val colorHex: String? = null,
    val isPinned: Boolean = false,
    val createdAt: Long = 0L,
    val modifiedAt: Long = 0L,
    val iconKey: String? = null
)

@Serializable
data class SyncNotebookRecord(
    val notebookId: String,
    val folderId: String? = null,
    val title: String,
    val pageCount: Int = 1,
    val isStarred: Boolean = false,
    val createdAt: Long = 0L,
    val modifiedAt: Long = 0L,
    val iconKey: String? = null,
    val lastPageIndex: Int = 0,
    val pageLayoutMode: String = "NOTEBOOK_A4"
)

@Serializable
data class SyncPageRecord(
    val pageId: String,
    val notebookId: String,
    val pageIndex: Int,
    val title: String,
    val template: String = "GRID",
    val strokeCount: Int = 0,
    val createdAt: Long = 0L,
    val modifiedAt: Long = 0L,
    val isProblemPage: Boolean = false,
    val sourceUrl: String? = null,
    val difficulty: String? = null,
    val problemStatus: String = "Unsolved",
    val timeTakenMinutes: Int = 0,
    val tags: String = "",
    val approachSummary: String = "",
    val timeComplexity: String = "",
    val spaceComplexity: String = "",
    val codeSnippet: String = "",
    val codeLanguage: String = "Kotlin",
    val revisitIntervalDays: Int = 0,
    val nextReviewTimestamp: Long = 0L,
    val isDeleted: Boolean = false,
    val deletedAt: Long? = null,
    val problemDescriptionHtml: String? = null,
    val testCasesJson: String? = null
)

@Serializable
data class SyncLibrarySnapshot(
    val version: Int = 1,
    val updatedAt: Long = System.currentTimeMillis(),
    val deviceId: String = "",
    val folders: List<SyncFolderRecord> = emptyList(),
    val notebooks: List<SyncNotebookRecord> = emptyList(),
    val pages: List<SyncPageRecord> = emptyList()
)

@Serializable
data class SyncQuotaStatus(
    val month: String = "",
    val email: String = "",
    val classAOps: Long = 0L,
    val maxClassAOps: Long = 800_000L,
    val classBOps: Long = 0L,
    val maxClassBOps: Long = 8_000_000L,
    val storedBytes: Long = 0L,
    val maxStorageBytes: Long = 8_500_000_000L,
    val currentRev: Long = 0L,
    val guardTriggered: Boolean = false
)

@Serializable
data class SyncChangeEntry(
    val rev: Long,
    val obj_key: String,
    val op: String,
    val sha256: String? = null,
    val size_bytes: Long = 0L,
    val updated_at: Long = 0L,
    val device_id: String? = null
)

@Serializable
data class SyncChangesResponse(
    val currentRev: Long = 0L,
    val changes: List<SyncChangeEntry> = emptyList(),
    val hasMore: Boolean = false
)

@Serializable
data class SyncPutResponse(
    val deduped: Boolean = false,
    val objKey: String = "",
    val sha256: String = "",
    val sizeBytes: Long = 0L,
    val rev: Long = 0L
)

@Serializable
data class SyncWsTicketResponse(
    val ticket: String = "",
    val expiresInSec: Int = 60
)

enum class LiveSyncState {
    NOT_CONFIGURED,
    DISCONNECTED,
    CONNECTING,
    LIVE,
    SYNCING,
    GUARD_PAUSED,
    ERROR
}

data class SyncStatusSnapshot(
    val state: LiveSyncState = LiveSyncState.NOT_CONFIGURED,
    val message: String = "Configure Cloudflare Worker URL & Google Web Client ID",
    val lastSyncedAtMs: Long = 0L,
    val quota: SyncQuotaStatus? = null
)

/**
 * Last-Write-Wins pure merge helper for multi-device metadata conflicts.
 */
object SyncConflictResolver {
    fun pickNewerFolder(local: SyncFolderRecord?, remote: SyncFolderRecord): SyncFolderRecord {
        return if (local == null || remote.modifiedAt >= local.modifiedAt) remote else local
    }

    fun pickNewerNotebook(local: SyncNotebookRecord?, remote: SyncNotebookRecord): SyncNotebookRecord {
        return if (local == null || remote.modifiedAt >= local.modifiedAt) remote else local
    }

    fun pickNewerPage(local: SyncPageRecord?, remote: SyncPageRecord): SyncPageRecord {
        if (local == null) return remote
        return if (remote.modifiedAt >= local.modifiedAt) remote else local
    }
}
