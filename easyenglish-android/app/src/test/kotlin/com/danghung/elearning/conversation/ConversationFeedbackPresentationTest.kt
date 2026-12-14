package com.danghung.elearning.conversation

import org.junit.Assert.*
import org.junit.Test

class ConversationFeedbackPresentationTest {
    private fun event(action: String) = ConversationEvent(action, action, "My sentence", "Bot reply", null,
        AgentResult(listOf("Good example"), emptyList(), emptyList(), null, false, "test"), null, "")
    private fun session(status: String) = ConversationSession("test", "cafe", "EASY", status,
        listOf(event("TURN"), event("COACH"), event("FINISH"), event("RETRY")), emptyList(), "", "", false)

    @Test fun finishedOpensOnFeedbackAndRetainsFullTranscript() {
        val finished = session("FINISHED")
        assertEquals(listOf("RETRY", "FINISH", "COACH"), ConversationFeedbackPresentation.events(finished, false).map { it.action })
        assertEquals(finished.events, ConversationFeedbackPresentation.events(finished, true))
        assertEquals(session("ACTIVE").events, ConversationFeedbackPresentation.events(session("ACTIVE"), false))
    }
    @Test fun finishedControlsReappearOnlyWhenPractisingACorrection() {
        assertFalse(ConversationFeedbackPresentation.showVoiceControls(session("FINISHED"), null))
        assertTrue(ConversationFeedbackPresentation.showVoiceControls(session("FINISHED"), "turn1"))
        assertTrue(ConversationFeedbackPresentation.showVoiceControls(session("ACTIVE"), null))
        assertFalse(ConversationFeedbackPresentation.showVoiceControls(null, null))
    }
}
