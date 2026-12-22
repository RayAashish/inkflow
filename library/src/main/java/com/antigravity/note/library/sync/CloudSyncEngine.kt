package com.antigravity.note.library.sync

import com.antigravity.note.document.storage.PageRepository
import com.antigravity.note.library.db.FolderEntity
import com.antigravity.note.library.db.NoteDatabase
import com.antigravity.note.library.db.NotebookEntity
import com.antigravity.note.library.db.PageEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.WebSocket
import java.io.File
import java.security.MessageDigest

/**
 * Coordinates real-time multi-device delta sync over Cloudflare Workers + D1 + R2 + Durable Objects.
 * Zero network runs on the stylus ink hot path: mutations are debounced off-thread (2s settled delay).
 */
class CloudSyncEngine(
    private val database: NoteDatabase,
    private val pageRepository: PageRepository,
    val storage: CloudSyncStorage,
    val client: CloudSyncClient
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val syncMutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var activeWebSocket: WebSocket? = null
    private var debounceSyncJob: Job? = null
    private var reconnectJob: Job? = null
    private var reconnectDelayMs = 5_000L

    private val _status = MutableStateFlow(
        SyncStatusSnapshot(
            state = if (storage.isConfigured()) LiveSyncState.DISCONNECTED else LiveSyncState.NOT_CONFIGURED,
            message = if (storage.isConfigured()) "Ready to sync" else "Add Worker URL & Web Client ID",
            lastSyncedAtMs = storage.lastSyncedAtMs
        )
    )
    val status: StateFlow<SyncStatusSnapshot> = _status.asStateFlow()

    var onRemotePageUpdated: ((notebookId: String, pageId: String) -> Unit)? = null

    fun scheduleDebouncedPush(delayMs: Long = 2_000L) {
        if (!storage.isLiveSyncEnabled || !storage.isConfigured()) return
        debounceSyncJob?.cancel()
        debounceSyncJob = scope.launch {
            delay(delayMs)
            syncNow(reason = "local-edit")
        }
    }

    fun startLiveConnection() {
        if (!storage.isLiveSyncEnabled || !storage.isConfigured()) {
            _status.value = _status.value.copy(
                state = LiveSyncState.NOT_CONFIGURED,
                message = "Configure Worker URL & Google Web Client ID"
            )
            return
        }
        reconnectJob?.cancel()
        scope.launch {
            connectSocketInternal()
            syncNow(reason = "startup")
        }
    }

    fun stopLiveConnection() {
        debounceSyncJob?.cancel()
        reconnectJob?.cancel()
        try {
            activeWebSocket?.close(1000, "app_paused")
        } catch (_: Exception) {}
        activeWebSocket = null
        if (_status.value.state == LiveSyncState.LIVE || _status.value.state == LiveSyncState.CONNECTING) {
            _status.value = _status.value.copy(state = LiveSyncState.DISCONNECTED, message = "Paused in background")
        }
    }

    private suspend fun connectSocketInternal() {
        if (activeWebSocket != null) return
        _status.value = _status.value.copy(state = LiveSyncState.CONNECTING, message = "Connecting live channel...")
        val res = client.openWebSocket(
            onDeltaMessage = { objKey, rev, _ ->
                if (rev > storage.lastSyncedRev) {
                    scope.launch {
                        syncNow(reason = "ws:$objKey")
                    }
                }
            },
            onConnected = {
                reconnectDelayMs = 5_000L
                _status.value = _status.value.copy(state = LiveSyncState.LIVE, message = "Live sync connected")
            },
            onDisconnected = { reason ->
                activeWebSocket = null
                if (_status.value.state != LiveSyncState.GUARD_PAUSED) {
                    _status.value = _status.value.copy(state = LiveSyncState.DISCONNECTED, message = "Reconnecting ($reason)...")
                    scheduleReconnect()
                }
            }
        )
        res.onSuccess { ws ->
            activeWebSocket = ws
        }.onFailure { err ->
            if (err is FreeTierGuardException) {
                _status.value = _status.value.copy(state = LiveSyncState.GUARD_PAUSED, message = err.message ?: "$0.00 Guard active")
            } else {
                _status.value = _status.value.copy(state = LiveSyncState.ERROR, message = err.message ?: "Live socket error")
                scheduleReconnect()
            }
        }
    }

    private fun scheduleReconnect() {
        if (!storage.isLiveSyncEnabled || !storage.isConfigured()) return
        reconnectJob?.cancel()
        val waitMs = reconnectDelayMs
        reconnectDelayMs = (reconnectDelayMs * 2).coerceAtMost(60_000L)
        reconnectJob = scope.launch {
            delay(waitMs)
            connectSocketInternal()
        }
    }

    suspend fun syncNow(reason: String = "manual"): Result<SyncQuotaStatus?> = withContext(Dispatchers.IO) {
        if (!storage.isConfigured()) {
            return@withContext Result.failure(IllegalStateException("Worker URL & Web Client ID are required."))
        }
        syncMutex.withLock {
            try {
                _status.value = _status.value.copy(state = LiveSyncState.SYNCING, message = "Syncing ($reason)...")

                // 1. Pull remote deltas since lastSyncedRev
                pullRemoteChanges()

                // 2. Push changed local assets & pages (deduped locally + on D1 by SHA-256)
                pushLocalDelta()

                // 3. Refresh $0.00 Free-Tier Guard quota telemetry
                val quota = client.fetchQuota().getOrNull()
                val now = System.currentTimeMillis()
                storage.lastSyncedAtMs = now
                val finalState = when {
                    quota?.guardTriggered == true -> LiveSyncState.GUARD_PAUSED
                    activeWebSocket != null -> LiveSyncState.LIVE
                    else -> LiveSyncState.DISCONNECTED
                }
                _status.value = SyncStatusSnapshot(
                    state = finalState,
                    message = if (quota?.guardTriggered == true) {
                        "Paused safely by $0.00 Free-Tier Guard"
                    } else {
                        "Up to date"
                    },
                    lastSyncedAtMs = now,
                    quota = quota
                )
                Result.success(quota)
            } catch (e: FreeTierGuardException) {
                _status.value = _status.value.copy(
                    state = LiveSyncState.GUARD_PAUSED,
                    message = e.message ?: "Paused safely by $0.00 Free-Tier Guard"
                )
                Result.failure(e)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _status.value = _status.value.copy(
                    state = LiveSyncState.ERROR,
                    message = e.message ?: "Sync failed"
                )
                Result.failure(e)
            }
        }
    }

    private suspend fun pullRemoteChanges() {
        var cursor = storage.lastSyncedRev
        var keepPaging = true
        val myDev = storage.getDeviceId()
        val updatedPages = mutableListOf<Pair<String, String>>()

        while (keepPaging) {
            val batch = client.fetchChanges(cursor).getOrThrow()
            for (chg in batch.changes) {
                if (chg.op == "put" && chg.device_id != myDev) {
                    val key = chg.obj_key
                    when {
                        key == "meta/library.json" -> {
                            val (bytes, sha) = client.getObject(key).getOrThrow()
                            val remoteSnap = json.decodeFromString(
                                SyncLibrarySnapshot.serializer(),
                                String(bytes, Charsets.UTF_8)
                            )
                            mergeRemoteLibrarySnapshot(remoteSnap)
                            if (!sha.isNullOrBlank()) storage.saveCachedObjectHash(key, sha)
                        }
                        key.startsWith("assets/") -> {
                            val segs = key.split("/")
                            if (segs.size == 3) {
                                val nbId = segs[1]
                                val assetRef = segs[2]
                                val target = File(pageRepository.getAssetsDir(nbId), assetRef)
                                if (!target.exists() || chg.sha256 != storage.getCachedObjectHash(key)) {
                                    val (bytes, sha) = client.getObject(key).getOrThrow()
                                    target.parentFile?.mkdirs()
                                    target.writeBytes(bytes)
                                    storage.saveCachedObjectHash(key, sha ?: sha256Hex(bytes))
                                }
                            }
                        }
                        key.startsWith("pages/") && key.endsWith(".inkpage") -> {
                            val segs = key.split("/")
                            if (segs.size == 3) {
                                val nbId = segs[1]
                                val pageFileName = segs[2]
                                val pageId = pageFileName.removeSuffix(".inkpage")
                                val target = File(pageRepository.getPagesDir(nbId), pageFileName)
                                if (!target.exists() || chg.sha256 != storage.getCachedObjectHash(key)) {
                                    val (bytes, sha) = client.getObject(key).getOrThrow()
                                    target.parentFile?.mkdirs()
                                    target.writeBytes(bytes)
                                    storage.saveCachedObjectHash(key, sha ?: sha256Hex(bytes))
                                    updatedPages.add(nbId to pageId)
                                }
                            }
                        }
                    }
                }
                if (chg.rev > cursor) cursor = chg.rev
            }
            storage.lastSyncedRev = maxOf(cursor, batch.currentRev)
            keepPaging = batch.hasMore
        }

        for ((nbId, pageId) in updatedPages.distinct()) {
            onRemotePageUpdated?.invoke(nbId, pageId)
        }
    }

    private suspend fun mergeRemoteLibrarySnapshot(remote: SyncLibrarySnapshot) {
        val folderDao = database.folderDao()
        val nbDao = database.notebookDao()
        val pageDao = database.pageDao()

        val localFolders = folderDao.getAllFolders().first().associateBy { it.folderId }
        for (rf in remote.folders) {
            val lf = localFolders[rf.folderId]?.let {
                SyncFolderRecord(it.folderId, it.parentFolderId, it.name, it.colorHex, it.isPinned, it.createdAt, it.modifiedAt, it.iconKey)
            }
            val winner = SyncConflictResolver.pickNewerFolder(lf, rf)
            if (winner === rf) {
                folderDao.insertFolder(
                    FolderEntity(
                        folderId = winner.folderId,
                        parentFolderId = winner.parentFolderId,
                        name = winner.name,
                        colorHex = winner.colorHex,
                        isPinned = winner.isPinned,
                        createdAt = winner.createdAt,
                        modifiedAt = winner.modifiedAt,
                        iconKey = winner.iconKey
                    )
                )
            }
        }

        val localNotebooks = nbDao.getAllNotebooks().first().associateBy { it.notebookId }
        for (rn in remote.notebooks) {
            val existing = localNotebooks[rn.notebookId]
            val ln = existing?.let {
                SyncNotebookRecord(it.notebookId, it.folderId, it.title, it.pageCount, it.isStarred, it.createdAt, it.modifiedAt, it.iconKey, it.lastPageIndex, it.pageLayoutMode)
            }
            val winner = SyncConflictResolver.pickNewerNotebook(ln, rn)
            if (winner === rn) {
                nbDao.insertNotebook(
                    NotebookEntity(
                        notebookId = winner.notebookId,
                        folderId = winner.folderId,
                        title = winner.title,
                        pageCount = winner.pageCount,
                        isStarred = winner.isStarred,
                        createdAt = winner.createdAt,
                        modifiedAt = winner.modifiedAt,
                        iconKey = winner.iconKey,
                        isDirty = false,
                        lastPageIndex = winner.lastPageIndex,
                        viewportOffsetX = existing?.viewportOffsetX ?: 0f,
                        viewportOffsetY = existing?.viewportOffsetY ?: 0f,
                        viewportZoomScale = existing?.viewportZoomScale ?: 1f,
                        pageLayoutMode = winner.pageLayoutMode
                    )
                )
            }
        }

        val localActive = pageDao.getAllActivePages().first().associateBy { it.pageId }
        for (rp in remote.pages) {
            val existing = pageDao.getPageById(rp.pageId) ?: localActive[rp.pageId]
            val lp = existing?.let {
                SyncPageRecord(
                    pageId = it.pageId,
                    notebookId = it.notebookId,
                    pageIndex = it.pageIndex,
                    title = it.title,
                    template = it.template,
                    strokeCount = it.strokeCount,
                    createdAt = it.createdAt,
                    modifiedAt = it.modifiedAt,
                    isProblemPage = it.isProblemPage,
                    sourceUrl = it.sourceUrl,
                    difficulty = it.difficulty,
                    problemStatus = it.problemStatus,
                    timeTakenMinutes = it.timeTakenMinutes,
                    tags = it.tags,
                    approachSummary = it.approachSummary,
                    timeComplexity = it.timeComplexity,
                    spaceComplexity = it.spaceComplexity,
                    codeSnippet = it.codeSnippet,
                    codeLanguage = it.codeLanguage,
                    revisitIntervalDays = it.revisitIntervalDays,
                    nextReviewTimestamp = it.nextReviewTimestamp,
                    isDeleted = it.isDeleted,
                    deletedAt = it.deletedAt,
                    problemDescriptionHtml = it.problemDescriptionHtml,
                    testCasesJson = it.testCasesJson
                )
            }
            val winner = SyncConflictResolver.pickNewerPage(lp, rp)
            if (winner === rp) {
                pageDao.insertPage(
                    PageEntity(
                        pageId = winner.pageId,
                        notebookId = winner.notebookId,
                        pageIndex = winner.pageIndex,
                        title = winner.title,
                        template = winner.template,
                        strokeCount = winner.strokeCount,
                        createdAt = winner.createdAt,
                        modifiedAt = winner.modifiedAt,
                        isProblemPage = winner.isProblemPage,
                        sourceUrl = winner.sourceUrl,
                        difficulty = winner.difficulty,
                        problemStatus = winner.problemStatus,
                        timeTakenMinutes = winner.timeTakenMinutes,
                        tags = winner.tags,
                        approachSummary = winner.approachSummary,
                        timeComplexity = winner.timeComplexity,
                        spaceComplexity = winner.spaceComplexity,
                        codeSnippet = winner.codeSnippet,
                        codeLanguage = winner.codeLanguage,
                        revisitIntervalDays = winner.revisitIntervalDays,
                        nextReviewTimestamp = winner.nextReviewTimestamp,
                        isDeleted = winner.isDeleted,
                        deletedAt = winner.deletedAt,
                        problemDescriptionHtml = winner.problemDescriptionHtml,
                        testCasesJson = winner.testCasesJson
                    )
                )
            }
        }
    }

    private suspend fun pushLocalDelta() {
        val folders = database.folderDao().getAllFolders().first()
        val notebooks = database.notebookDao().getAllNotebooks().first()
        val pages = database.pageDao().getAllActivePages().first() + database.pageDao().getTrashPages().first()

        // 1. Upload changed assets first so pages referencing them never arrive before their background/image
        for (nb in notebooks) {
            val assetsDir = pageRepository.getAssetsDir(nb.notebookId)
            assetsDir.listFiles()?.forEach { file ->
                if (file.isFile && file.length() > 0L) {
                    val objKey = "assets/${nb.notebookId}/${file.name}"
                    val bytes = file.readBytes()
                    val hash = sha256Hex(bytes)
                    if (hash != storage.getCachedObjectHash(objKey)) {
                        val putRes = client.putObject(objKey, bytes, guessContentType(file.name)).getOrThrow()
                        storage.saveCachedObjectHash(objKey, putRes.sha256.ifBlank { hash })
                        if (putRes.rev > storage.lastSyncedRev) storage.lastSyncedRev = putRes.rev
                    }
                }
            }
        }

        // 2. Upload changed .inkpage files
        for (nb in notebooks) {
            val pagesDir = pageRepository.getPagesDir(nb.notebookId)
            pagesDir.listFiles { _, name -> name.endsWith(".inkpage") }?.forEach { file ->
                if (file.isFile && file.length() > 0L) {
                    val objKey = "pages/${nb.notebookId}/${file.name}"
                    val bytes = file.readBytes()
                    val hash = sha256Hex(bytes)
                    if (hash != storage.getCachedObjectHash(objKey)) {
                        val putRes = client.putObject(objKey, bytes, "application/octet-stream").getOrThrow()
                        storage.saveCachedObjectHash(objKey, putRes.sha256.ifBlank { hash })
                        if (putRes.rev > storage.lastSyncedRev) storage.lastSyncedRev = putRes.rev
                    }
                }
            }
        }

        // 3. Upload library hierarchy metadata snapshot if changed
        val snapshot = SyncLibrarySnapshot(
            version = 1,
            updatedAt = System.currentTimeMillis(),
            deviceId = storage.getDeviceId(),
            folders = folders.map {
                SyncFolderRecord(it.folderId, it.parentFolderId, it.name, it.colorHex, it.isPinned, it.createdAt, it.modifiedAt, it.iconKey)
            },
            notebooks = notebooks.map {
                SyncNotebookRecord(it.notebookId, it.folderId, it.title, it.pageCount, it.isStarred, it.createdAt, it.modifiedAt, it.iconKey, it.lastPageIndex, it.pageLayoutMode)
            },
            pages = pages.map {
                SyncPageRecord(
                    it.pageId, it.notebookId, it.pageIndex, it.title, it.template, it.strokeCount, it.createdAt, it.modifiedAt,
                    it.isProblemPage, it.sourceUrl, it.difficulty, it.problemStatus, it.timeTakenMinutes, it.tags, it.approachSummary,
                    it.timeComplexity, it.spaceComplexity, it.codeSnippet, it.codeLanguage, it.revisitIntervalDays, it.nextReviewTimestamp,
                    it.isDeleted, it.deletedAt, it.problemDescriptionHtml, it.testCasesJson
                )
            }
        )
        val metaBytes = json.encodeToString(SyncLibrarySnapshot.serializer(), snapshot).toByteArray(Charsets.UTF_8)
        // Hash excluding volatile updatedAt check by comparing structural signature in local cache
        val structuralKey = "${folders.size}:${notebooks.size}:${pages.size}:" +
            "${folders.sumOf { it.modifiedAt }}:${notebooks.sumOf { it.modifiedAt }}:${pages.sumOf { it.modifiedAt }}"
        val metaHash = sha256Hex(structuralKey.toByteArray(Charsets.UTF_8))
        if (metaHash != storage.getCachedObjectHash("meta/library.json.sig")) {
            val putRes = client.putObject("meta/library.json", metaBytes, "application/json").getOrThrow()
            storage.saveCachedObjectHash("meta/library.json.sig", metaHash)
            storage.saveCachedObjectHash("meta/library.json", putRes.sha256)
            if (putRes.rev > storage.lastSyncedRev) storage.lastSyncedRev = putRes.rev
        }
    }

    private fun guessContentType(name: String): String = when {
        name.endsWith(".webp", true) -> "image/webp"
        name.endsWith(".png", true) -> "image/png"
        name.endsWith(".jpg", true) || name.endsWith(".jpeg", true) -> "image/jpeg"
        name.endsWith(".pdf", true) -> "application/pdf"
        else -> "application/octet-stream"
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return buildString(digest.size * 2) {
            for (b in digest) append("%02x".format(b))
        }
    }
}
