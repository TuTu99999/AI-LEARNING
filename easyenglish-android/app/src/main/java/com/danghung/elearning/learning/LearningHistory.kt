package com.danghung.elearning.learning

import com.danghung.elearning.api.res.TestHistoryRes
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Presentation only: server scores and history IDs are never recalculated here. */
object LearningHistory {
    fun filter(items: List<TestHistoryRes>, skill: String?) = if (skill == null) items else items.filter {
        it.skillType == skill || (it.isFullTest && it.partScores.orEmpty().any { part -> part.skillType == skill })
    }

    fun examTitle(name: String): String {
        val match = Regex("""^\[IELTS Academic Full Mock\]\s*Test\s*(\d+)$""", RegexOption.IGNORE_CASE).matchEntire(name.trim())
        return match?.groupValues?.get(1)?.toIntOrNull()?.let { "Mock Test %02d".format(it) } ?: name
    }

    fun date(value: String): String {
        val date = runCatching { OffsetDateTime.parse(value).toLocalDate() }
            .recoverCatching { LocalDateTime.parse(value).toLocalDate() }.getOrNull()
        return date?.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) ?: "Chưa có ngày"
    }

    fun band(value: Double?) = value?.let { String.format(Locale.ROOT, "%.1f", it) } ?: "—"
    fun skill(value: String?, full: Boolean) = if (full) "Full Test" else when (value) {
        "READING" -> "Reading"
        "LISTENING" -> "Listening"
        "WRITING" -> "Writing"
        "SPEAKING" -> "Speaking"
        else -> "Bài thi"
    }
}
