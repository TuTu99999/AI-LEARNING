package com.danghung.elearning.evaluation

import com.danghung.elearning.api.res.IELTSSpeakingRes

/** Feedback state is independent of the score/reviewer state. */
object SpeakingHistoryPresentation {
    val criterionLabels = linkedMapOf(
        "fluency_coherence" to "Fluency & Coherence",
        "lexical_resource" to "Lexical Resource",
        "grammatical_range_accuracy" to "Grammatical Range & Accuracy",
        "pronunciation" to "Pronunciation"
    )

    fun requestVisible(hasJob: Boolean, status: String?, submitting: Boolean) =
        hasJob && !submitting && status !in setOf("QUEUED", "GENERATING", "COMPLETED")

    fun generating(status: String?, submitting: Boolean) =
        submitting || status in setOf("QUEUED", "GENERATING")

    fun partComments(score: IELTSSpeakingRes?, part: String): Map<String, String> =
        score?.feedback?.partFeedback?.firstOrNull { it.part == part }?.criterionFeedback.orEmpty()

    fun pendingPartText(status: String?) = when (status) {
        "QUEUED", "GENERATING" -> "Đang tạo nhận xét cho phần này…"
        "COMPLETED" -> "Bài cũ có nhận xét toàn phiên. Xem mục Nhận xét chung ở cuối trang."
        "FAILED" -> "Chưa tạo được nhận xét. Bạn có thể thử lại ở đầu trang."
        else -> "Yêu cầu nhận xét để xem góp ý cho phần này."
    }
}
