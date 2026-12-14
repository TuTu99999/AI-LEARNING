package com.danghung.elearning.notebook

import org.junit.Assert.*
import org.junit.Test

class NotebookMergeTest {
    private val local = NotebookItem("id", "NOTE", "Goal", "old", version = 1, savedContent = "old", savedTitle = "Goal")
    private val remote = NotebookRemote("id", "NOTE", "Goal", "old", "2026-11-25T00:00:00Z", 2)
    @Test fun newItemsStayLocalUntilExplicitQueue() {
        val item = NotebookItem("id", "NOTE", "Goal", "text")
        assertTrue(item.dirty); assertNull(item.pending); assertEquals("Chỉ trên máy", item.status)
    }
    @Test fun newerEditSurvivesAnOlderUploadAcknowledgment() {
        val sent = NotebookUpload("id", "NOTE", "Goal", "sent", 1)
        val edited = local.copy(content = "new edit", pending = sent)
        val result = NotebookMerge.acknowledge(edited, sent, remote)
        assertEquals("new edit", result.content); assertEquals("sent", result.savedContent)
        assertTrue(result.dirty); assertNull(result.pending)
    }
    @Test fun nextExplicitRequestSurvivesOldAcknowledgment() {
        val sent = NotebookUpload("id", "NOTE", "Goal", "first", 1)
        val next = sent.copy(content = "second")
        val result = NotebookMerge.acknowledge(local.copy(content = "second", pending = next), sent, remote)
        assertEquals("second", result.pending?.content); assertEquals(2L, result.pending?.version)
    }
    @Test fun downloadDoesNotOverwriteLocalChangesOrQueuedUpload() {
        assertFalse(NotebookMerge.canDownload(local.copy(content = "edited"), remote))
        assertFalse(NotebookMerge.canDownload(local.copy(pending = NotebookUpload("id", "NOTE", "Goal", "pending", 1)), remote.copy(content = "cloud")))
    }
    @Test fun downloadMergesByIdAndAcknowledgesIdenticalContent() {
        assertTrue(NotebookMerge.canDownload(null, remote)); assertTrue(NotebookMerge.canDownload(local, remote))
        assertTrue(NotebookMerge.canDownload(local.copy(content = "cloud"), remote.copy(content = "cloud")))
    }
    @Test fun oldCloudVersionCannotReplaceNewerLocalVersion() {
        assertFalse(NotebookMerge.canDownload(local.copy(version = 4), remote.copy(content = "older")))
        assertFalse(NotebookMerge.canDownload(local.copy(version = 4), remote))
    }
    @Test fun downloadDoesNotResurrectDeletedLocalItem() {
        assertFalse(NotebookMerge.canDownload(local.copy(deleted = true, deletePending = true), remote))
        assertFalse(NotebookMerge.canDownload(local.copy(version = remote.version, deleted = true), remote))
        assertTrue(NotebookMerge.canDownload(local.copy(deleted = true), remote))
    }
    @Test fun lateUploadAckKeepsDeletionAndQueuesAccountDelete() {
        val sent = NotebookUpload("id", "NOTE", "Goal", "text", 1)
        val result = NotebookMerge.acknowledge(local.copy(deleted = true, content = "", title = "", pending = null), sent, remote)
        assertTrue(result.deleted); assertTrue(result.deletePending); assertNull(result.pending)
        assertEquals("", result.content); assertEquals("", result.title)
    }
}
