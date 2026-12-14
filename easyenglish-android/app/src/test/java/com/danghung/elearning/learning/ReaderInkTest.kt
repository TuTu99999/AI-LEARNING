package com.danghung.elearning.learning

import org.junit.Assert.*
import org.junit.Test

class ReaderInkTest {
    private val text = "Rain began as Mai left school.\nShe opened her blue umbrella."

    @Test fun forwardAndReverseDragSelectWholeWordsAcrossLines() {
        val start = text.indexOf("began") + 2
        val end = text.indexOf("opened") + 3
        val forward = ReaderInk.drag(text, start, end)!!
        assertEquals("began as Mai left school.\nShe opened", forward.selectedText)
        assertEquals(forward, ReaderInk.drag(text, end, start))
    }

    @Test fun longStrokeIsNotLimitedToDictionaryPhraseLength() {
        val range = ReaderInk.drag(text, 0, text.lastIndex)!!
        assertTrue(range.selectedText.split(Regex("\\s+")).size > 5)
        assertTrue(ReaderInk.valid(text, range))
    }

    @Test fun overlappingAndDuplicateStrokesMergeWithoutLosingText() {
        val first = ReaderInk.drag(text, 0, text.indexOf("Mai"))!!
        val second = ReaderInk.drag(text, text.indexOf("as"), text.indexOf("school"))!!
        val merged = ReaderInk.merge(text, listOf(second, first, first))
        assertEquals(1, merged.size)
        assertEquals("Rain began as Mai left school", merged.single().selectedText)
    }

    @Test fun changedStoryAndInvalidOffsetsAreIgnored() {
        val valid = ReaderInk.drag(text, 0, 2)!!
        val result = ReaderInk.merge(text, listOf(valid, ReaderInkRange(-1, 4, "Rain"),
            ReaderInkRange(0, 900, text), ReaderInkRange(0, 4, "snow")))
        assertEquals(listOf(valid), result)
        assertNull(ReaderInk.wordAt(text, -3))
    }
}
