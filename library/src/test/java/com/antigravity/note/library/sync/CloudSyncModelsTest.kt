package com.antigravity.note.library.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class CloudSyncModelsTest {

    @Test
    fun `pickNewerPage chooses page with higher modifiedAt timestamp`() {
        val older = SyncPageRecord(
            pageId = "p1",
            notebookId = "nb1",
            pageIndex = 0,
            title = "Old Title",
            modifiedAt = 1000L
        )
        val newer = older.copy(title = "New Title", modifiedAt = 2500L)

        assertEquals("New Title", SyncConflictResolver.pickNewerPage(older, newer).title)
        assertEquals("New Title", SyncConflictResolver.pickNewerPage(newer, older).title)
    }

    @Test
    fun `pickNewerFolder and pickNewerNotebook preserve remote when local missing`() {
        val remoteFolder = SyncFolderRecord("f1", null, "DSA", modifiedAt = 500L)
        val remoteNotebook = SyncNotebookRecord("nb1", "f1", "Graphs", modifiedAt = 600L)

        assertEquals("DSA", SyncConflictResolver.pickNewerFolder(null, remoteFolder).name)
        assertEquals("Graphs", SyncConflictResolver.pickNewerNotebook(null, remoteNotebook).title)
    }
}
