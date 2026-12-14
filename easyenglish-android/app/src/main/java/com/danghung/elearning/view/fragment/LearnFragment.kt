package com.danghung.elearning.view.fragment

import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.View
import com.danghung.elearning.learning.LearningHistory
import com.google.android.material.chip.Chip
import androidx.recyclerview.widget.LinearLayoutManager
import com.danghung.elearning.api.res.TestHistoryRes
import com.danghung.elearning.api.res.TopicRes
import com.danghung.elearning.api.res.UserExamPartRes
import com.danghung.elearning.api.res.UserExamRes
import com.danghung.elearning.databinding.FragmentLearnBinding
import com.danghung.elearning.view.adapter.HistoryAdapter
import com.danghung.elearning.view.adapter.HistoryAdapter.Companion.KEY_FULL_TEST
import com.danghung.elearning.view.adapter.TopicAdapter
import com.danghung.elearning.view.dialog.FullTestSkillDialog
import com.danghung.elearning.view.fragment.PracticeFragment.Companion.LISTENING
import com.danghung.elearning.view.fragment.PracticeFragment.Companion.READING
import com.danghung.elearning.view.fragment.PracticeFragment.Companion.SPEAKING
import com.danghung.elearning.view.fragment.PracticeFragment.Companion.WRITING
import com.danghung.elearning.viewmodel.LearnVM
import com.danghung.elearning.viewmodel.LearnVM.Companion.GET_HISTORY
import com.danghung.elearning.viewmodel.LearnVM.Companion.GET_TOPICS
import com.danghung.elearning.viewmodel.LearnVM.Companion.GET_USER_EXAM


class LearnFragment : BaseFragment<FragmentLearnBinding, LearnVM>(),
    TopicAdapter.OnTopicClickListener, HistoryAdapter.OnHistoryClickListener {
    companion object {
        val TAG: String = LearnFragment::class.java.name
    }

    private lateinit var historyAdapter: HistoryAdapter
    private lateinit var topicAdapter: TopicAdapter
    private var pendingFullTestName: String? = null
    private var history = emptyList<TestHistoryRes>()
    private var historySkill: String? = null

    override fun getClassVM(): Class<LearnVM> = LearnVM::class.java

    override fun initViewBinding(
        inflater: LayoutInflater, container: ViewGroup?
    ): FragmentLearnBinding = FragmentLearnBinding.inflate(inflater, container, false)

    override fun initViews() {
        binding.btnDictation.setOnClickListener {
            if (parentFragmentManager.findFragmentByTag(com.danghung.elearning.dictation.DictationDialog.TAG) == null)
                com.danghung.elearning.dictation.DictationDialog().show(parentFragmentManager, com.danghung.elearning.dictation.DictationDialog.TAG)
        }
        binding.btnAllHistory.setOnClickListener {
            if (childFragmentManager.findFragmentByTag("exam-history") == null)
                com.danghung.elearning.learning.ExamHistoryDialog.create(history).show(childFragmentManager, "exam-history")
        }
        val openConversation = View.OnClickListener {
            if (parentFragmentManager.findFragmentByTag("conversation-practice") == null)
                com.danghung.elearning.conversation.ConversationDialog().show(parentFragmentManager, "conversation-practice")
        }
        binding.btnConversation.setOnClickListener(openConversation)
        binding.btnStartConversation.setOnClickListener(openConversation)
        binding.learnRobot.reaction = "PLEASED"
        binding.btnSpacedReview.setOnClickListener { callBack.showFragment(SpacedReviewFragment.TAG, null, true) }
        binding.btnReviewNow.setOnClickListener { binding.btnSpacedReview.performClick() }
        // History
        historyAdapter = HistoryAdapter(emptyList(), this)
        binding.rvHistoryExams.apply {
            layoutManager = LinearLayoutManager(context)
            adapter = historyAdapter
        }
        listOf(null to "Tất cả", READING to "Reading", LISTENING to "Listening", WRITING to "Writing", SPEAKING to "Speaking").forEach { (skill, title) ->
            binding.historyFilters.addView(Chip(requireContext(), null, com.google.android.material.R.attr.chipStyle).apply {
                id = View.generateViewId()
                text = title
                isCheckable = true
                isCheckedIconVisible = false
                val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
                chipBackgroundColor = android.content.res.ColorStateList(states, intArrayOf(android.graphics.Color.rgb(44, 97, 239), android.graphics.Color.WHITE))
                setTextColor(android.content.res.ColorStateList(states, intArrayOf(android.graphics.Color.WHITE, android.graphics.Color.rgb(81, 97, 120))))
                isChecked = historySkill == skill
                chipStrokeWidth = resources.displayMetrics.density
                chipStrokeColor = android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#D9E2F1"))
                chipCornerRadius = 18 * resources.displayMetrics.density
                setOnCheckedChangeListener { _, checked -> if (checked) { historySkill = skill; showHistory() } }
            })
        }

        // Topics
        topicAdapter = TopicAdapter(emptyList(), this)
        binding.rvVocabulary.apply {
            layoutManager = LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false)
            adapter = topicAdapter
        }

        // CALL API SONG SONG
        //callBack.showLoading()
        viewModel.getHistory()

        //callBack.showLoading()
        viewModel.getTopics()
        viewModel.getReviewSummary()

        setupBackPress()

    }

    @Suppress("UNCHECKED_CAST")
    override fun handleApiSuccess(key: String, data: Any?) {
        when (key) {
            LearnVM.GET_REVIEW_SUMMARY -> (data as? com.danghung.elearning.api.res.ReviewSummaryRes)?.let {
                binding.tvReviewDue.text = "${it.due} từ đến hạn"
                binding.tvReviewTotal.text = "${it.total} từ đã lưu"
            }
            GET_HISTORY -> {
                history = data as? List<TestHistoryRes> ?: emptyList()
                showHistory()
            }

            GET_TOPICS -> {
                val topics = (data as? List<TopicRes> ?: emptyList()).filter { it.type != "CHATBOT_QUIZ" }
                binding.vocabularyHeader.visibility = if (topics.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
                binding.vocabularySection.visibility = if (topics.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE

                if (topics.isEmpty()) {
                    binding.rvVocabulary.visibility = android.view.View.GONE
                    binding.tvEmptyVocabulary.visibility = android.view.View.VISIBLE
                } else {
                    binding.rvVocabulary.visibility = android.view.View.VISIBLE
                    binding.tvEmptyVocabulary.visibility = android.view.View.GONE

                    topicAdapter = TopicAdapter(topics, this)
                    binding.rvVocabulary.adapter = topicAdapter
                }
            }

            GET_USER_EXAM -> {
                val exam = data as? UserExamRes
                if (exam == null) {
                    notify("No exam data")
                    return
                }
                showFullTestSkillPicker(exam)
            }
        }
    }

    override fun onTopicClick(topic: TopicRes) {
        if (topic.type == "CHATBOT_QUIZ") {
            callBack.showFragment(SpacedReviewFragment.TAG, null, true)
            return
        }
        notify("Selected topic: ${topic.title}")
        callBack.showFragment(VocabularyFragment.TAG, topic.title, false)
    }
    private fun showHistory() {
        val visible = LearningHistory.filter(history, historySkill)
        historyAdapter.submit(visible.take(3))
        binding.rvHistoryExams.visibility = if (visible.isEmpty()) View.GONE else View.VISIBLE
        binding.tvEmptyHistory.visibility = if (visible.isEmpty()) View.VISIBLE else View.GONE
        binding.tvEmptyHistory.text = if (historySkill == null) "Chưa có bài thi đã hoàn thành." else "Chưa có lịch sử ${LearningHistory.skill(historySkill, false)}."
    }

    override fun apiError(key: String, code: Int, data: Any?) {
        if (key == LearnVM.GET_REVIEW_SUMMARY && code != 401) {
            binding.tvReviewDue.text = "Chưa tải được lịch ôn"
            return
        }
        super.apiError(key, code, data)
    }

    override fun onHistoryClick(item: TestHistoryRes, key: String) {
        //notify("Selected history: key=$key")
        if (key == KEY_FULL_TEST) {
            pendingFullTestName = item.examName
            //callBack.showLoading()
            viewModel.getUserExam(item.userExamId)
            return
        }

        when (item.skillType) {
            READING -> callBack.showFragment(ReadingHistoryFragment.TAG, item.userExamPartId, false)
            LISTENING -> callBack.showFragment(ListeningHistoryFragment.TAG, item.userExamPartId, false)
            SPEAKING -> callBack.showFragment(SpeakingHistoryFragment.TAG, item.userExamPartId, false)
            WRITING -> callBack.showFragment(WritingHistoryFragment.TAG, item.userExamPartId, false)
            else -> notify("Unknown skill type: ${item.skillType}")
        }
    }

    private fun showFullTestSkillPicker(exam: UserExamRes) {
        val submittedParts = exam.parts.filter { it.submitted }
        if (submittedParts.isEmpty()) {
            notify("No submitted parts")
            return
        }

        val ordered = listOf(LISTENING, READING, SPEAKING, WRITING)
        val partsBySkill = submittedParts.associateBy { it.skillType }
        val items = ordered.mapNotNull { skill -> partsBySkill[skill]?.let { it to skill } }

        if (items.isEmpty()) {
            notify("No submitted parts")
            return
        }

        val title = pendingFullTestName?.let { "Select skill - $it" } ?: "Select skill"
        val dialog = FullTestSkillDialog(requireContext(), title, items.map { it.first })
        dialog.setCallBack(object : FullTestSkillDialog.OnSkillSelectedCallBack {
            override fun onSkillSelected(item: UserExamPartRes) {
                openHistoryForSkill(item.skillType, item)
            }
        })
        dialog.show()
    }

    private fun openHistoryForSkill(skill: String, part: UserExamPartRes) {
        when (skill) {
            READING -> callBack.showFragment(ReadingHistoryFragment.TAG, part.id, false)
            LISTENING -> callBack.showFragment(ListeningHistoryFragment.TAG, part.id, false)
            SPEAKING -> callBack.showFragment(SpeakingHistoryFragment.TAG, part.id, false)
            WRITING -> callBack.showFragment(WritingHistoryFragment.TAG, part.id, false)
            else -> notify("Unknown skill type: $skill")
        }
    }

}
