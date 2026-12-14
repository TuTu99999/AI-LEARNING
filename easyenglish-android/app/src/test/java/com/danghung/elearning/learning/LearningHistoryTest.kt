package com.danghung.elearning.learning

import com.danghung.elearning.api.res.TestHistoryRes
import org.junit.Assert.*
import org.junit.Test

class LearningHistoryTest {
    private fun item(skill: String?, full: Boolean = false, parts: List<TestHistoryRes.PartScore>? = null) =
        TestHistoryRes(1, 1, 2, "[IELTS Academic Full Mock] Test 01", "2026-11-23T10:30:00", full, 6.5, skill, parts)

    @Test fun filtersKeepFullTestSkillDetailsReachable() {
        val reading = item("READING")
        val speaking = item("SPEAKING")
        val full = item(null, true, listOf(TestHistoryRes.PartScore("READING", 7.0)))
        assertEquals(listOf(reading, full), LearningHistory.filter(listOf(reading, speaking, full), "READING"))
        assertEquals(listOf(speaking), LearningHistory.filter(listOf(reading, speaking, full), "SPEAKING"))
        assertEquals(3, LearningHistory.filter(listOf(reading, speaking, full), null).size)
        assertTrue(LearningHistory.filter(listOf(reading), "WRITING").isEmpty())
    }

    @Test fun formattingNeverChangesScoreOrLosesCustomExamTitles() {
        assertEquals("Mock Test 01", LearningHistory.examTitle("[IELTS Academic Full Mock] Test 01"))
        assertEquals("My custom exam", LearningHistory.examTitle("My custom exam"))
        assertEquals("6.5", LearningHistory.band(6.5))
        assertEquals("—", LearningHistory.band(null))
        assertEquals("23/11/2026", LearningHistory.date("2026-11-23T10:30:00Z"))
        assertEquals("23/11/2026", LearningHistory.date("2026-11-23T10:30:00"))
        assertEquals("Chưa có ngày", LearningHistory.date("not-a-date"))
    }
}
