package com.danghung.elearning.conversation

/** An expression is feedback presentation, never an inferred pronunciation score. */
object MascotReaction {
    private val allowed = setOf("CELEBRATE", "PLEASED", "NEUTRAL", "ENCOURAGE")
    fun from(event: ConversationEvent?): String =
        if (event?.action in setOf("COACH", "FINISH", "RETRY")) event?.result?.feedback_tone?.takeIf { it in allowed } ?: "NEUTRAL"
        else "NEUTRAL"
}
