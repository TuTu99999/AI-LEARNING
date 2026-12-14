package com.danghung.elearning.learning

import org.junit.Assert.*
import org.junit.Test

class ReaderInkEraseTest {
    private val text = "Rain began when Mai left school."
    @Test fun eraseMiddlePreservesOtherHighlightedTextAndOffsets() {
        val result = ReaderInk.erase(text, listOf(ReaderInkRange(0, text.length, text)), ReaderInkRange(5, 10, "began"))
        assertEquals(listOf("Rain ", " when Mai left school."), result.map { it.selectedText })
        assertTrue(result.all { ReaderInk.valid(text, it) })
    }
    @Test fun erasingAllRemovesHighlight() {
        val range = ReaderInkRange(0, text.length, text)
        assertTrue(ReaderInk.erase(text, listOf(range), range).isEmpty())
    }
    @Test fun invalidEraserNeverChangesSavedHighlights() {
        val range = ReaderInkRange(0, 4, "Rain")
        assertEquals(listOf(range), ReaderInk.erase(text, listOf(range), ReaderInkRange(0, 4, "fake")))
    }
}
