package com.danghung.elearning.view.fragment

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.danghung.elearning.api.res.EvaluationJobRes
import com.danghung.elearning.api.res.IELTSSpeakingRes
import com.danghung.elearning.api.res.UserAnswerRes
import com.danghung.elearning.databinding.FragmentSpeakingHistoryBinding
import com.danghung.elearning.evaluation.SpeakingResultFormatter
import com.danghung.elearning.evaluation.HistoryDetailText
import com.danghung.elearning.evaluation.SpeakingHistoryPresentation
import com.danghung.elearning.evaluation.SpeakingPartCard
import com.danghung.elearning.model.ReviewDetailRequest
import com.danghung.elearning.view.fragment.MenuFragment.Companion.TYPE_LEARN
import com.danghung.elearning.viewmodel.SpeakingVM
import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Session bands stay together; each part's feedback follows its own transcript. */
@SuppressLint("SetTextI18n")
class SpeakingHistoryFragment : BaseFragment<FragmentSpeakingHistoryBinding, SpeakingVM>() {
    companion object { val TAG: String = SpeakingHistoryFragment::class.java.name }
    private var userExamPartId = 0L
    private val gson = Gson()
    private var poll: Job? = null
    private var pollCount = 0
    private var sessionLoaded = false
    private var answers = emptyList<UserAnswerRes>()
    private var currentScore: IELTSSpeakingRes? = null
    private var hasCurrentJob = false
    private var requestingFeedback = false
    private var receivedJobResult = false

    override fun getClassVM(): Class<SpeakingVM> = SpeakingVM::class.java
    override fun initViewBinding(inflater: LayoutInflater, container: ViewGroup?) =
        FragmentSpeakingHistoryBinding.inflate(inflater, container, false)

    override fun initViews() {
        sessionLoaded = false
        pollCount = 0
        requestingFeedback = false
        receivedJobResult = false
        answers = emptyList()
        HistoryDetailText.enableCopy(binding.tvCriteria)
        HistoryDetailText.enableCopy(binding.tvFeedback)
        val request = data as? ReviewDetailRequest
        userExamPartId = request?.userExamPartId ?: (data as? Long ?: 0L)
        currentScore = request?.speakingScore
        hasCurrentJob = request != null
        binding.tvStatus.text = "Đang tải kết quả…"
        binding.tvStatus.isVisible = true
        binding.feedbackProgress.isVisible = true
        currentScore?.let { bindScore(it, true) }
        viewModel.getSpeakingHistory(userExamPartId)
        binding.ivBack.setOnClickListener { callBack.showFragment(MenuFragment.TAG, TYPE_LEARN, false) }
        binding.btnRequestFeedback.setOnClickListener {
            requestReview()
        }
        setUpOnBackMenu(TYPE_LEARN)
        if (request?.requestFeedback == true) requestReview()
    }

    private fun requestReview() {
        if (!SpeakingHistoryPresentation.requestVisible(hasCurrentJob, currentScore?.feedbackStatus, requestingFeedback)) return
        requestingFeedback = true
        poll?.cancel()
        pollCount = 0
        bindScore(currentScore, hasCurrentJob)
        viewModel.requestSpeakingFeedback(userExamPartId)
    }

    @Suppress("UNCHECKED_CAST")
    override fun handleApiSuccess(key: String, data: Any?) {
        if (view == null) return
        when (key) {
            SpeakingVM.GET_SPEAKING_HISTORY -> bindAnswers(data as? List<UserAnswerRes> ?: emptyList())
            SpeakingVM.SPEAKING_RESULT, SpeakingVM.SPEAKING_FEEDBACK -> {
                val job = data as? EvaluationJobRes ?: return
                receivedJobResult = true
                if (key == SpeakingVM.SPEAKING_FEEDBACK) requestingFeedback = false
                var score = job.result?.let { gson.fromJson(gson.toJson(it), IELTSSpeakingRes::class.java) }
                // An earlier GET can arrive after the POST that accepted the request.
                if (key == SpeakingVM.SPEAKING_RESULT && currentScore?.feedbackStatus in setOf("QUEUED", "GENERATING") &&
                    score?.feedbackStatus in setOf(null, "NOT_REQUESTED")) {
                    score = score?.copy(feedbackStatus = currentScore?.feedbackStatus)
                }
                bindScore(score, true)
                if (job.shouldPollForFinalScore() || score?.feedbackStatus in setOf("QUEUED", "GENERATING")) {
                    if (++pollCount <= 180) {
                        poll?.cancel()
                        poll = viewLifecycleOwner.lifecycleScope.launch {
                            delay(2000)
                            viewModel.getSpeakingResult(userExamPartId)
                        }
                    } else {
                        binding.tvStatus.text = "Xử lý lâu hơn dự kiến. Mở lại Detail để kiểm tra."
                        binding.tvStatus.isVisible = true
                    }
                }
            }
        }
    }

    private fun bindAnswers(answers: List<UserAnswerRes>) {
        this.answers = answers.sortedWith(compareBy({ it.question?.section.orEmpty() }, { it.question?.id ?: 0L }))
        var sessionScore: IELTSSpeakingRes? = null
        var hasJob = false
        for (answer in this.answers) {
            val metadata = runCatching { gson.fromJson(answer.aiFeedback, JsonObject::class.java) }.getOrNull()
            val score = runCatching { gson.fromJson(answer.aiFeedback, IELTSSpeakingRes::class.java) }.getOrNull()
            if (sessionScore == null || metadata?.get("scope")?.asString == "full_session") sessionScore = score
            hasJob = hasJob || metadata?.has("job_id") == true
        }
        if (answers.isEmpty()) {
            binding.tvStatus.text = "Chưa có bài làm Speaking."
            binding.tvStatus.isVisible = true
        }
        else if (!receivedJobResult) bindScore(sessionScore ?: currentScore, hasJob || hasCurrentJob)
        else renderParts(currentScore)
        if (hasJob && !sessionLoaded) {
            sessionLoaded = true
            viewModel.getSpeakingResult(userExamPartId)
        }
    }

    private fun bindScore(score: IELTSSpeakingRes?, hasJob: Boolean) {
        currentScore = score
        hasCurrentJob = hasJob
        binding.tvAiScore.text = if (score?.overallBand != null) "AI-estimated band: " + SpeakingResultFormatter.band(score.overallBand)
            else "Language estimate (3 criteria): " + SpeakingResultFormatter.band(score?.languageBand)
        binding.tvCriteria.text = SpeakingResultFormatter.criteria(score, includeComments = false)
        binding.tvStatus.text = if (requestingFeedback) "Đang gửi yêu cầu nhận xét…" else SpeakingResultFormatter.notice(score)
        binding.tvStatus.isVisible = binding.tvStatus.text.isNotBlank()
        val feedback = score?.feedback
        val summary = listOf(
            "Điểm mạnh" to (feedback?.strengths ?: score?.strengths),
            "Ưu tiên cải thiện" to (feedback?.priorityImprovements ?: score?.areasForImprovement),
            "Bài tập tiếp theo" to feedback?.nextActions
        ).filter { !it.second.isNullOrEmpty() }.joinToString("\n\n") { (label, values) -> label + "\n" + values?.joinToString("\n") { "• $it" } }
        val legacy = if (feedback?.partFeedback.isNullOrEmpty()) feedback?.criterionFeedback?.entries?.joinToString("\n\n") { (key, value) ->
            "${SpeakingHistoryPresentation.criterionLabels[key] ?: key}\n$value"
        }.orEmpty() else ""
        binding.tvFeedback.text = listOf(legacy, summary).filter { it.isNotBlank() }.joinToString("\n\n")
        binding.tvFeedback.isVisible = binding.tvFeedback.text.isNotBlank()
        binding.tvFeedbackTitle.isVisible = binding.tvFeedback.isVisible
        binding.feedbackProgress.isVisible = SpeakingHistoryPresentation.generating(score?.feedbackStatus, requestingFeedback)
        binding.btnRequestFeedback.isVisible = SpeakingHistoryPresentation.requestVisible(hasJob, score?.feedbackStatus, requestingFeedback)
        binding.btnRequestFeedback.text = "Review"
        renderParts(score)
    }

    private fun renderParts(score: IELTSSpeakingRes?) {
        val column = binding.layoutSpeakingAnswers
        column.removeAllViews()
        answers.groupBy { it.question?.section ?: "Bài nói" }.forEach { (part, values) ->
            val prompts = values.joinToString("\n\n") { answer ->
                runCatching { gson.fromJson(answer.aiFeedback, JsonObject::class.java)?.get("question_text")?.asString }.getOrNull()
                    ?: answer.question?.content.orEmpty()
            }
            column.addView(SpeakingPartCard.create(column, part, prompts,
                values.joinToString("\n\n") { it.answerText.orEmpty() },
                SpeakingHistoryPresentation.partComments(score, part),
                SpeakingHistoryPresentation.pendingPartText(if (requestingFeedback) "QUEUED" else score?.feedbackStatus)))
        }
    }

    override fun apiError(key: String, code: Int, data: Any?) {
        if (view == null) return
        if (key == SpeakingVM.SPEAKING_FEEDBACK) {
            requestingFeedback = false
            bindScore(currentScore, hasCurrentJob)
            if (code !in setOf(401, 403)) {
                callBack.hideLoading()
                callBack.hideLoad()
                binding.tvStatus.text = "Chưa gửi được yêu cầu. Chọn Review để thử lại."
                binding.tvStatus.isVisible = true
                return
            }
        }
        if (key == SpeakingVM.SPEAKING_RESULT && code !in setOf(401, 403) && ++pollCount <= 180 &&
            currentScore?.feedbackStatus in setOf("QUEUED", "GENERATING")) {
            poll?.cancel()
            poll = viewLifecycleOwner.lifecycleScope.launch { delay(4000); viewModel.getSpeakingResult(userExamPartId) }
        }
        super.apiError(key, code, data)
    }

    override fun onDestroyView() {
        poll?.cancel()
        super.onDestroyView()
    }
}
