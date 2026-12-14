package com.danghung.elearning.view.fragment

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.core.view.isVisible
import com.danghung.elearning.api.res.UserAnswerRes
import com.danghung.elearning.databinding.FragmentWritingHistoryBinding
import com.danghung.elearning.view.adapter.WritingHistoryAdapter
import com.danghung.elearning.view.fragment.MenuFragment.Companion.TYPE_LEARN
import com.danghung.elearning.viewmodel.WritingVM
import com.danghung.elearning.viewmodel.WritingVM.Companion.GET_WRITING_HISTORY
import com.danghung.elearning.viewmodel.WritingVM.Companion.REQUEST_WRITING_FEEDBACK
import com.danghung.elearning.model.ReviewDetailRequest
import com.google.gson.JsonParser

class WritingHistoryFragment : BaseFragment<FragmentWritingHistoryBinding, WritingVM>() {
    companion object {
        val TAG: String = WritingHistoryFragment::class.java.name
    }

    private var userExamPartId: Long = 0L
    private val historyAdapter = WritingHistoryAdapter()
    private var reviewRunning = false
    private var reviewCompleted = false
    private var reviewResponseReceived = false
    private var hasAnswers = false
    private var reviewError = false

    override fun getClassVM(): Class<WritingVM> = WritingVM::class.java

    override fun initViewBinding(
        inflater: LayoutInflater,
        container: ViewGroup?
    ): FragmentWritingHistoryBinding =
        FragmentWritingHistoryBinding.inflate(inflater, container, false)

    override fun initViews() {
        val request = data as? ReviewDetailRequest
        userExamPartId = request?.userExamPartId ?: (data as? Long ?: 0L)
        binding.rvWritingResults.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = historyAdapter
        }

        status("Đang tải kết quả…", true)
        binding.tvEmptyWritingHistory.isVisible = false
        viewModel.getWritingHistory(userExamPartId)
        binding.btnRequestReview.setOnClickListener { requestReview() }

        binding.ivBack.setOnClickListener {
            callBack.showFragment(MenuFragment.TAG, TYPE_LEARN, false)
        }
        setUpOnBackMenu(TYPE_LEARN)
        if (request?.requestFeedback == true) requestReview()
    }

    private fun requestReview() {
        if (reviewRunning || reviewCompleted) return
        reviewRunning = true
        reviewError = false
        status("Đang tạo Review… Bạn có thể rời trang và xem lại sau.", true)
        updateReviewButton()
        viewModel.requestWritingFeedback(userExamPartId)
    }

    private fun status(text: String, progress: Boolean) {
        binding.tvReviewStatus.text = text
        binding.tvReviewStatus.isVisible = text.isNotBlank()
        binding.reviewProgress.isVisible = progress
    }

    private fun updateReviewButton() {
        binding.btnRequestReview.isVisible = hasAnswers && !reviewRunning && !reviewCompleted
    }

    @Suppress("UNCHECKED_CAST")
    override fun handleApiSuccess(key: String, data: Any?) {
        if (view == null) return
        when (key) {
            GET_WRITING_HISTORY -> {
                val results = data as? List<UserAnswerRes> ?: emptyList()
                hasAnswers = results.isNotEmpty()
                if (!reviewResponseReceived) reviewCompleted = hasAnswers && results.all { answer ->
                    runCatching { JsonParser.parseString(answer.aiFeedback).asJsonObject.get("feedbackStatus")?.asString == "COMPLETED" }.getOrDefault(false)
                }
                historyAdapter.submitList(results)
                binding.rvWritingResults.isVisible = hasAnswers
                binding.tvEmptyWritingHistory.isVisible = !hasAnswers
                if (!reviewRunning && !reviewError) status("", false)
                updateReviewButton()
            }
            REQUEST_WRITING_FEEDBACK -> {
                reviewRunning = false
                reviewCompleted = true
                reviewResponseReceived = true
                status("Đang tải Review…", true)
                updateReviewButton()
                viewModel.getWritingHistory(userExamPartId)
            }
        }
    }

    override fun apiError(key: String, code: Int, data: Any?) {
        if (view == null) return
        if (code in setOf(401, 403)) { super.apiError(key, code, data); return }
        callBack.hideLoad()
        callBack.hideLoading()
        if (key == REQUEST_WRITING_FEEDBACK) {
            reviewRunning = false
            reviewError = true
            status("Chưa tạo được Review. Chọn Review để thử lại.", false)
            updateReviewButton()
        } else {
            status("Chưa tải được kết quả. Chạm để thử lại.", reviewRunning)
            binding.tvReviewStatus.setOnClickListener { viewModel.getWritingHistory(userExamPartId) }
        }
    }
}
