package com.danghung.elearning.view.fragment

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Build
import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.danghung.elearning.api.res.*
import com.danghung.elearning.databinding.FragmentSpacedReviewBinding
import com.danghung.elearning.learning.ReviewReminder
import com.danghung.elearning.viewmodel.LearningVM
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class SpacedReviewFragment : BaseFragment<FragmentSpacedReviewBinding, LearningVM>() {
    companion object { val TAG = SpacedReviewFragment::class.java.name }
    private val cards = mutableListOf<ReviewCardRes>()
    private var revealed: RevealedCardRes? = null
    private var summary: ReviewSummaryRes? = null
    private var dueDeadline: Long? = null
    private var countdown: Job? = null
    private var loading = false
    private var busy = false
    private var offline = false
    private var failedRequest: String? = null
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        context?.let {
            if (view != null) binding.swReminder.isChecked = granted
            ReviewReminder.setEnabled(it, granted)
        }
    }

    override fun getClassVM() = LearningVM::class.java
    override fun initViewBinding(inflater: LayoutInflater, container: ViewGroup?) =
        FragmentSpacedReviewBinding.inflate(inflater, container, false)

    override fun initViews() {
        binding.btnBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
        binding.swReminder.isChecked = ReviewReminder.isEnabled(requireContext())
        binding.swReminder.setOnCheckedChangeListener { _, enabled ->
            if (enabled && Build.VERSION.SDK_INT >= 33 && requireContext().checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else ReviewReminder.setEnabled(requireContext(), enabled)
        }
        binding.tvError.setOnClickListener { refresh() }
        binding.btnRefresh.setOnClickListener {
            if (summary?.total == 0L) callBack.showFragment(MenuFragment.TAG, MenuFragment.TYPE_STORIES, false) else refresh()
        }
        binding.btnReveal.setOnClickListener {
            val card = cards.firstOrNull() ?: return@setOnClickListener
            if (busy || loading || offline) return@setOnClickListener
            busy = true; updateButtons(); viewModel.reveal(card)
        }
        gradeButtons().forEach { (rating, button) -> button.setOnClickListener { rate(rating) } }
        refresh()
    }

    private fun refresh() {
        if (loading || busy) return
        countdown?.cancel(); countdown = null
        loading = true; offline = false
        failedRequest = null
        binding.tvError.visibility = View.GONE
        updateButtons()
        viewLifecycleOwner.lifecycleScope.launch {
            try { com.danghung.elearning.notebook.NotebookStore.syncVocabulary(ReviewReminder.currentIdentity()) }
            catch (_: java.io.IOException) { /* Review endpoints handle offline cache below. */ }
            if (view != null) { viewModel.summary(); viewModel.due() }
        }
    }

    private fun rate(rating: String) {
        val card = cards.firstOrNull() ?: return
        val answer = revealed ?: return
        if (busy || loading || offline) return
        busy = true; binding.tvError.visibility = View.GONE; updateButtons()
        viewModel.rate(card, answer, rating)
    }

    override fun handleApiSuccess(key: String, data: Any?) {
        if (failedRequest == key) {
            failedRequest = null
            binding.tvError.visibility = View.GONE
        }
        when (key) {
            LearningVM.OFFLINE -> if (data == LearningVM.DUE) {
                offline = true
                showError("Đang xem bản đã lưu. Kết nối mạng để ôn tiếp; chạm đây để tải lại.")
            }
            LearningVM.SUMMARY -> (data as? ReviewSummaryRes)?.let { renderSummary(it) }
            LearningVM.DUE -> {
                @Suppress("UNCHECKED_CAST")
                val values = data as? List<ReviewCardRes> ?: emptyList()
                cards.clear(); cards.addAll(values)
                loading = false; busy = false; revealed = null
                renderCard()
            }
            LearningVM.REVEAL -> (data as? RevealedCardRes)?.let { answer ->
                if (answer.id != cards.firstOrNull()?.id) return
                revealed = answer; busy = false
                binding.tvRecallHint.visibility = View.GONE
                binding.btnReveal.visibility = View.GONE
                binding.tvMeaning.text = answer.meaning
                binding.tvMeaning.visibility = View.VISIBLE
                binding.ratingPanel.visibility = View.VISIBLE
                gradeButtons().forEach { (rating, button) ->
                    answer.ratings.firstOrNull { it.rating == rating }?.let { option ->
                        val label = when (rating) { "AGAIN" -> "Quên"; "HARD" -> "Khó"; "GOOD" -> "Nhớ"; else -> "Dễ" }
                        button.text = SpannableString("$label\n${formatDelay(option.delaySeconds)}").apply {
                            setSpan(StyleSpan(Typeface.BOLD), 0, label.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            setSpan(RelativeSizeSpan(.82f), label.length+1, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        }
                    }
                }
                updateButtons()
            }
            LearningVM.RATE -> (data as? ReviewOutcomeRes)?.let { result ->
                busy = false; revealed = null
                cards.removeAll { it.id == result.id }
                renderSummary(result.summary)
                notify("Ôn lại sau ${formatDelay(result.delaySeconds)}.")
                renderCard(); refresh()
            }
        }
    }

    private fun renderSummary(value: ReviewSummaryRes) {
        summary = value
        binding.tvDueCount.text = value.due.toString()
        binding.tvReviewedCount.text = value.reviewedToday.toString()
        binding.tvTotalCount.text = value.total.toString()
        dueDeadline = try {
            value.nextReviewAt?.let {
                val serverNow = value.serverTime?.let(Instant::parse) ?: Instant.now()
                SystemClock.elapsedRealtime() + Duration.between(serverNow, Instant.parse(it)).toMillis().coerceAtLeast(0)
            }
        } catch (_: Exception) { null }
        if (cards.isEmpty() && !loading) renderEmpty()
    }

    private fun renderCard() {
        countdown?.cancel(); countdown = null
        val card = cards.firstOrNull()
        binding.studyCard.visibility = if (card == null) View.GONE else View.VISIBLE
        binding.emptyCard.visibility = if (card == null) View.VISIBLE else View.GONE
        if (card == null) { renderEmpty(); updateButtons(); return }
        binding.tvTerm.text = card.term
        binding.tvCardState.text = when {
            card.reviewCount == 0 -> "Từ mới"
            card.state == "REVIEW" -> "Ôn tập"
            card.state == "RELEARNING" -> "Học lại"
            else -> "Đang học"
        }
        binding.tvPronunciation.text = card.pronunciation
        binding.tvPronunciation.visibility = if (card.pronunciation.isNullOrBlank()) View.GONE else View.VISIBLE
        binding.tvExample.text = card.example
        binding.tvExample.visibility = if (card.example.isNullOrBlank()) View.GONE else View.VISIBLE
        binding.tvRecallHint.visibility = View.VISIBLE
        binding.btnReveal.visibility = View.VISIBLE
        binding.tvMeaning.visibility = View.GONE
        binding.ratingPanel.visibility = View.GONE
        updateButtons()
    }

    private fun renderEmpty() {
        binding.tvEmptyTitle.text = if (summary?.total == 0L) "Chưa có từ để ôn" else "Đã ôn xong lượt này!"
        binding.btnRefresh.text = if (summary?.total == 0L) "Đọc truyện, thêm từ" else "Kiểm tra lại"
        updateNextReview()
        countdown?.cancel(); countdown = null
        if (dueDeadline == null || offline) return
        countdown = viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (cards.isEmpty()) {
                    val remaining = (dueDeadline ?: break) - SystemClock.elapsedRealtime()
                    if (remaining <= 0) { countdown = null; refresh(); break }
                    updateNextReview()
                    delay(if (remaining < 86400000) 1000 else 60000)
                }
            }
        }
    }

    private fun updateNextReview() {
        val value = summary
        binding.tvNextReview.text = when {
            value == null -> "Đang tải lịch ôn…"
            value.total == 0L -> "Lưu từ khi đọc truyện hoặc hỏi chatbot để bắt đầu."
            value.nextReviewAt == null -> "Bạn đã hoàn thành các từ đến hạn."
            dueDeadline != null && dueDeadline!!-SystemClock.elapsedRealtime() < 86400000 -> {
                val seconds = ((dueDeadline!!-SystemClock.elapsedRealtime()).coerceAtLeast(0)+999)/1000
                "Ôn tiếp sau %02d:%02d:%02d".format(seconds/3600,(seconds%3600)/60,seconds%60)
            }
            else -> "Lượt ôn tiếp theo: ${formatDate(value.nextReviewAt)}"
        }
    }

    private fun updateButtons() {
        binding.progressReview.visibility = if (busy || loading) View.VISIBLE else View.GONE
        binding.btnReveal.isEnabled = !busy && !loading && !offline
        binding.btnRefresh.isEnabled = !busy && !loading
        gradeButtons().forEach { (rating, button) ->
            button.isEnabled = !busy && !loading && !offline && revealed?.ratings?.any { it.rating == rating } == true
        }
    }

    private fun gradeButtons() = listOf("AGAIN" to binding.btnAgain,"HARD" to binding.btnHard,
        "GOOD" to binding.btnGood,"EASY" to binding.btnEasy)
    private fun formatDelay(seconds: Long): String = when {
        seconds < 60 -> "$seconds giây"
        seconds < 3600 -> "${(seconds+59)/60} phút"
        seconds < 86400 -> "${(seconds+3599)/3600} giờ"
        else -> "${(seconds+86399)/86400} ngày"
    }
    private fun formatDate(value: String) = try {
        DateTimeFormatter.ofPattern("dd/MM, HH:mm").withZone(ZoneId.of("Asia/Ho_Chi_Minh")).format(Instant.parse(value))
    } catch (_: Exception) { value }
    private fun showError(message: String, request: String? = null) {
        failedRequest = request
        binding.tvError.text = message
        binding.tvError.visibility = View.VISIBLE
    }

    override fun apiError(key: String, code: Int, data: Any?) {
        if (code == 401) { super.apiError(key, code, data); return }
        loading = false; busy = false; updateButtons()
        if (code == 409) { notify("Thẻ đã cập nhật. Đang tải lại lịch ôn."); refresh() }
        else showError(when {
            code == 999 && key == LearningVM.RATE -> "Chưa nhận được xác nhận lưu. Chạm đây để kiểm tra lại lịch ôn."
            code == 999 -> "Mất kết nối tới hệ thống. Kiểm tra mạng và chạm đây để thử lại."
            code == 503 -> "Hệ thống chưa sẵn sàng. Chạm đây để thử lại sau ít giây."
            else -> "Chưa tải được dữ liệu. Chạm đây để thử lại."
        }, key)
    }

    override fun onDestroyView() {
        countdown?.cancel()
        super.onDestroyView()
    }
}
