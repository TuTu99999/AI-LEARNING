package com.danghung.elearning.conversation

import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class MascotReactionTest {
    private fun event(action: String, tone: String? = null): ConversationEvent = Gson().fromJson(
        """{"action":"$action","result":${if(tone==null) "{}" else "{\"feedback_tone\":\"$tone\"}"}}""", ConversationEvent::class.java)
    @Test fun oldSessionsNeverInventAssessment() {
        assertEquals("NEUTRAL",MascotReaction.from(null))
        assertEquals("NEUTRAL",MascotReaction.from(event("COACH")))
        assertEquals("NEUTRAL",MascotReaction.from(event("TURN","CELEBRATE")))
    }
    @Test fun onlyValidatedCoachCueCanSelectFeedbackExpression() {
        for(tone in listOf("CELEBRATE","PLEASED","NEUTRAL","ENCOURAGE")) assertEquals(tone,MascotReaction.from(event("RETRY",tone)))
        assertEquals("NEUTRAL",MascotReaction.from(event("FINISH","FAKE_SCORE_9")))
    }
}
