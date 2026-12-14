package com.danghung.elearning.conversation

object ConversationFeedbackPresentation {
    fun events(session: ConversationSession, showTranscript: Boolean): List<ConversationEvent> =
        if (session.status != "FINISHED" || showTranscript) session.events
        else session.events.filter { it.action in setOf("FINISH", "COACH", "RETRY") }.reversed()

    fun showVoiceControls(session: ConversationSession?, retryTurn: String?) =
        session != null && (session.status != "FINISHED" || retryTurn != null)
}
