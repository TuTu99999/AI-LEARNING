package com.danghung.elearning.learning

import org.junit.Assert.*
import org.junit.Test

class StoryTextSectionsTest {
    @Test fun splittingKeepsOriginalOffsetsIncludingCrLfAndWhitespace() {
        val content = "  Rain began.\r\n \t\r\n  Mai left school.  \r\n\r\nThe bus arrived. "
        val sections = StoryTextSections.paragraphs(content)
        assertEquals(listOf("Rain began.", "Mai left school.", "The bus arrived."), sections.map { it.text })
        sections.forEach { assertEquals(it.text, content.substring(it.start, it.end)) }
    }

    @Test fun lookupInRepeatedParagraphMapsToItsOwnPosition() {
        val content = "Rain began.\n\nRain began."
        val second = StoryTextSections.paragraphs(content)[1]
        val range = second.global(ReaderInkRange(5, 10, "began"))
        assertEquals(content.lastIndexOf("began"), range.start)
        assertEquals("began", content.substring(range.start, range.end))
    }

    @Test fun offsetsUseUtf16JustLikeAndroidSelection() {
        val content = "A 🌧 day.\n\nRain began."
        val second = StoryTextSections.paragraphs(content)[1]
        val range = second.global(ReaderInkRange(0, 4, "Rain"))
        assertEquals(content.indexOf("Rain"), range.start)
        assertEquals("Rain", content.substring(range.start, range.end))
    }

    @Test fun oldFullStoryHighlightIsClippedForEachParagraph() {
        val content = "Rain began.\n\nMai left school."
        val sections = StoryTextSections.paragraphs(content)
        val range = ReaderInkRange(5, content.indexOf("school"), content.substring(5, content.indexOf("school")))
        assertEquals(ReaderInkRange(5, 11, "began."), sections[0].localOverlap(range))
        assertEquals(ReaderInkRange(0, 9, "Mai left "), sections[1].localOverlap(range))
        assertNull(sections[1].localOverlap(ReaderInkRange(0, 4, "Rain")))
    }

    @Test fun emptyParagraphsAreIgnoredWithoutSplittingSingleLineBreaks() {
        assertTrue(StoryTextSections.paragraphs(" \r\n\t\r\n ").isEmpty())
        assertEquals("First\nline", StoryTextSections.paragraphs("First\nline").single().text)
    }
}
