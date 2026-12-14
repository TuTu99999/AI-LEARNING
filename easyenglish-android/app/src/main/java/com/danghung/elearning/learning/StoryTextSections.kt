package com.danghung.elearning.learning

/** Character positions refer to the original API text, including CRLF and blank lines. */
data class StoryTextSection(val start: Int, val end: Int, val text: String) {
    fun global(local: ReaderInkRange) = ReaderInkRange(start + local.start, start + local.end, local.selectedText)

    fun localOverlap(range: ReaderInkRange): ReaderInkRange? {
        val from = maxOf(start, range.start) - start
        val to = minOf(end, range.end) - start
        return if (from < to) ReaderInkRange(from, to, text.substring(from, to)) else null
    }
}

object StoryTextSections {
    private val breaks = Regex("""(?:\r\n|\r|\n)(?:[ \t]*(?:\r\n|\r|\n))+""")

    fun paragraphs(content: String): List<StoryTextSection> = buildList {
        var previous = 0
        fun addSection(from: Int, to: Int) {
            var start = from
            var end = to
            while (start < end && content[start].isWhitespace()) start++
            while (end > start && content[end-1].isWhitespace()) end--
            if (start < end) add(StoryTextSection(start, end, content.substring(start, end)))
        }
        breaks.findAll(content).forEach { separator ->
            addSection(previous, separator.range.first)
            previous = separator.range.last + 1
        }
        addSection(previous, content.length)
    }
}
