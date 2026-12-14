package com.danghung.elearning.api.req

data class LookupReq(val storyId: Long, val startOffset: Int, val endOffset: Int, val selectedText: String)
data class ReviewAnswerReq(val selectedAnswer: String, val reviewVersion: Int)
data class ReviewRevealReq(val reviewVersion: Int)
data class ReviewRatingReq(val reviewVersion: Int, val attemptToken: String, val rating: String)
