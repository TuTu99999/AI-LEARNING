package com.danghung.elearning.notebook

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.danghung.elearning.learning.*
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class NotebookStorageTest {
    private val owner = "notebook-test-${UUID.randomUUID()}"
    private val other = "$owner-other"
    @After fun clean() { LearningCache.database().cache().clearOwner(owner); LearningCache.database().cache().clearOwner(other) }
    @Test fun readerSaveUpdatesNotebookInSameCompletedWriteAndEraseClearsBoth() = runBlocking {
        val ranges = listOf(ReaderInkRange(0, 4, "Rain"))
        ReaderInkStore.save(owner, 71, ranges, "A story").join()
        val item = NotebookStore.list(owner).single()
        assertEquals("HIGHLIGHT", item.type)
        assertEquals(ranges, Gson().fromJson(item.content, HighlightContent::class.java).ranges)
        assertEquals(ranges, ReaderInkStore.load(owner, 71))
        ReaderInkStore.save(owner, 71, emptyList(), "A story").join()
        assertTrue(ReaderInkStore.load(owner, 71).isEmpty())
        assertTrue(Gson().fromJson(NotebookStore.list(owner).single().content, HighlightContent::class.java).ranges.isEmpty())
        assertTrue(NotebookStore.list(other).isEmpty())
    }
    @Test fun newerLegacyInkRepairsAnAlreadyExistingNotebookEntry() = runBlocking {
        NotebookStore.highlight(owner, 72, "Story", listOf(ReaderInkRange(0, 4, "Rain")))
        val old = NotebookStore.list(owner).single()
        val newer = listOf(ReaderInkRange(5, 10, "began"))
        LearningCache.database().cache().put(LearningCacheEntry(owner, "READER_INK", "72", Gson().toJson(newer), old.time + 1000))
        val repaired = NotebookStore.list(owner).single()
        assertEquals(newer, Gson().fromJson(repaired.content, HighlightContent::class.java).ranges)
        assertNull(repaired.pending)
    }

    @Test fun noteAutosavesPrivatelyWithoutUpload() = runBlocking {
        NotebookStore.note(owner, "note", "Mục tiêu", "Luyện Writing mỗi ngày")
        val saved = NotebookStore.list(owner).single()
        assertEquals("Mục tiêu", saved.title); assertNull(saved.pending); assertEquals(0L, saved.version)
        assertTrue(saved.content.contains("Luyện Writing")); assertTrue(NotebookStore.list(other).isEmpty())
    }
    @Test fun savedVocabularyIsDeduplicatedAndContainsNoSchedule() = runBlocking {
        NotebookStore.vocabulary(owner, "Umbrella", "cái ô", "A blue umbrella")
        NotebookStore.vocabulary(owner, "umbrella", "chiếc ô", "Her umbrella")
        val saved = NotebookStore.list(owner).single()
        assertEquals("VOCABULARY", saved.type); assertTrue(saved.content.contains("chiếc ô"))
        assertFalse(saved.content.contains("nextReviewAt")); assertNull(saved.pending)
    }
    @Test fun downloadingHighlightRestoresReaderAndRepeatedDownloadDoesNotDuplicate() = runBlocking {
        val content = Gson().toJson(HighlightContent(storyId = 2, storyTitle = "A story", ranges = listOf(ReaderInkRange(0, 4, "Rain"))))
        val remote = NotebookRemote("highlight:2", "HIGHLIGHT", "A story", content, "2026-11-25T01:00:00Z", 1)
        NotebookStore.download(owner, listOf(remote)); NotebookStore.download(owner, listOf(remote))
        assertEquals(1, NotebookStore.list(owner).size)
        assertFalse(NotebookStore.list(owner).single().dirty)
        assertTrue(LearningCache.database().cache().get(owner, "READER_INK", "2")!!.payload.contains("Rain"))
        assertNull(LearningCache.database().cache().get(other, "READER_INK", "2"))
    }
    @Test fun downloadingCloudNeverDiscardsEditedNote() = runBlocking {
        NotebookStore.note(owner, "note", "Title", "Local changes")
        val remote = NotebookRemote("note", "NOTE", "Title", Gson().toJson(NoteContent(text = "Cloud")), "2026-11-25T01:00:00Z", 1)
        assertEquals(1, NotebookStore.download(owner, listOf(remote)))
        assertTrue(NotebookStore.list(owner).single().content.contains("Local changes"))
        NotebookStore.download(owner, listOf(remote), "note")
        assertTrue(NotebookStore.list(owner).single().content.contains("Cloud"))
        assertFalse(NotebookStore.list(owner).single().dirty)
    }
    @Test fun localEditsAfterUploadRequireAnotherExplicitSave() = runBlocking {
        NotebookStore.note(owner, "note", "Title", "First")
        val initial = NotebookStore.list(owner).single()
        val sent = NotebookUpload(initial.id, initial.type, initial.title, initial.content, 0)
        NotebookStore.note(owner, "note", "Title", "Second")
        NotebookStore.acknowledge(owner, sent, NotebookRemote("note", "NOTE", "Title", initial.content, "2026-11-25T01:00:00Z", 1))
        val current = NotebookStore.list(owner).single()
        assertTrue(current.content.contains("Second")); assertTrue(current.dirty); assertNull(current.pending)
    }
}
