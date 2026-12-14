package com.danghung.elearning.api.res

data class StorySummaryRes(val id: Long, val title: String, val titleVi: String?, val summary: String?, val level: String,
    val imageUrl: String? = null)
data class StoryReadingRes(val story: StorySummaryRes, val content: String, val translation: String)
data class HighlightRes(val id: Long, val storyId: Long, val startOffset: Int, val endOffset: Int,
    val selectedText: String, val meaning: String, val explanation: String?, val cardId: Long, val savedForReview: Boolean)
data class ReviewSummaryRes(val total: Long, val due: Long, val nextReviewAt: String?, val reviewedToday: Long = 0, val serverTime: String? = null)
data class ReviewCardRes(val id: Long, val term: String, val question: String, val options: List<String>,
    val reviewVersion: Int, val nextReviewAt: String?, val reviewCount: Int,
    val pronunciation: String? = null, val partOfSpeech: String? = null, val example: String? = null,
    val state: String? = null, val algorithm: String? = null)

data class ReviewRatingOptionRes(val rating: String, val delaySeconds: Long, val nextReviewAt: String)
data class RevealedCardRes(val id: Long, val reviewVersion: Int, val attemptToken: String, val meaning: String,
    val explanation: String?, val pronunciation: String?, val partOfSpeech: String?, val example: String?,
    val ratings: List<ReviewRatingOptionRes>, val expiresAt: String)
data class ReviewOutcomeRes(val id: Long, val rating: String, val state: String, val nextReviewAt: String,
    val delaySeconds: Long, val reviewVersion: Int, val summary: ReviewSummaryRes)
data class ReviewAnswerRes(val correct: Boolean, val correctAnswer: String, val meaning: String,
    val explanation: String?, val nextReviewAt: String, val intervalDays: Int, val reviewVersion: Int)
