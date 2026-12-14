package com.danghung.elearning.evaluation

import com.danghung.elearning.api.res.IELTSSpeakingRes
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class SpeakingHistoryPresentationTest {
    @Test fun requestDisappearsThroughoutGenerationAndAfterCompletion() {
        for (state in listOf("QUEUED", "GENERATING", "COMPLETED")) {
            assertFalse(SpeakingHistoryPresentation.requestVisible(true, state, false))
        }
        assertFalse(SpeakingHistoryPresentation.requestVisible(true, "NOT_REQUESTED", true))
        assertFalse(SpeakingHistoryPresentation.requestVisible(false, "NOT_REQUESTED", false))
        assertTrue(SpeakingHistoryPresentation.requestVisible(true, "NOT_REQUESTED", false))
        assertTrue(SpeakingHistoryPresentation.requestVisible(true, "FAILED", false))
    }

    @Test fun feedbackForOtherPartsIsNeverCopiedIntoTheCurrentPart() {
        val result = Gson().fromJson("""{"feedback":{"criterion_feedback":{"lexical_resource":"Session"},
            "part_feedback":[{"part":"part2","criterion_feedback":{"lexical_resource":"Part 2 only"}}]}}""", IELTSSpeakingRes::class.java)
        assertEquals("Part 2 only", SpeakingHistoryPresentation.partComments(result, "part2")["lexical_resource"])
        assertTrue(SpeakingHistoryPresentation.partComments(result, "part1").isEmpty())
        assertTrue(SpeakingHistoryPresentation.partComments(result, "part3").isEmpty())
        assertEquals("Lexical Resource: --", SpeakingResultFormatter.criteria(result, false).lines()[2])
    }
}
