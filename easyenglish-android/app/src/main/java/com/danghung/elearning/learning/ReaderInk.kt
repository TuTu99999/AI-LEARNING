package com.danghung.elearning.learning

data class ReaderInkRange(val start: Int, val end: Int, val selectedText: String)

/** Offsets always refer to the original story; formatting never changes that text. */
object ReaderInk {
    fun erase(text: String, ranges: List<ReaderInkRange>, eraser: ReaderInkRange): List<ReaderInkRange> {
        if (!valid(text, eraser)) return merge(text, ranges)
        return merge(text, ranges).flatMap { range ->
            if (range.end <= eraser.start || range.start >= eraser.end) listOf(range)
            else buildList {
                if (range.start < eraser.start) add(ReaderInkRange(range.start, eraser.start, text.substring(range.start, eraser.start)))
                if (range.end > eraser.end) add(ReaderInkRange(eraser.end, range.end, text.substring(eraser.end, range.end)))
            }
        }
    }
    private val words = Regex("[A-Za-z]+(?:['’\\-][A-Za-z]+)*")

    fun wordAt(text: String, offset: Int): ReaderInkRange? = words.findAll(text)
        .firstOrNull { offset >= it.range.first && offset <= it.range.last + 1 }
        ?.let { ReaderInkRange(it.range.first, it.range.last + 1, it.value) }

    fun drag(text: String, anchor: Int, cursor: Int): ReaderInkRange? {
        val first = wordAt(text, anchor) ?: return null
        val last = wordAt(text, cursor)
        val start = minOf(first.start, last?.start ?: cursor.coerceIn(0, text.length))
        val end = maxOf(first.end, last?.end ?: cursor.coerceIn(0, text.length))
        return ReaderInkRange(start, end, text.substring(start, end))
    }

    fun valid(text: String, range: ReaderInkRange) = range.start >= 0 && range.end > range.start &&
        range.end <= text.length && text.substring(range.start, range.end) == range.selectedText

    fun merge(text: String, ranges: List<ReaderInkRange>): List<ReaderInkRange> {
        val result = mutableListOf<ReaderInkRange>()
        for (range in ranges.filter { valid(text, it) }.sortedBy { it.start }) {
            val previous = result.lastOrNull()
            if (previous != null && range.start <= previous.end) {
                val end = maxOf(previous.end, range.end)
                result[result.lastIndex] = ReaderInkRange(previous.start, end, text.substring(previous.start, end))
            } else result.add(range)
        }
        return result
    }
}
