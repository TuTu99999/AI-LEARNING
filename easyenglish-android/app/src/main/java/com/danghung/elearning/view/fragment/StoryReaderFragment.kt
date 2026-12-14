package com.danghung.elearning.view.fragment

import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.danghung.elearning.R
import com.danghung.elearning.api.req.LookupReq
import com.danghung.elearning.api.res.HighlightRes
import com.danghung.elearning.api.res.StoryReadingRes
import com.danghung.elearning.databinding.FragmentStoryReaderBinding
import com.danghung.elearning.databinding.ItemStoryParagraphBinding
import com.danghung.elearning.learning.ReaderInk
import com.danghung.elearning.learning.ReaderInkRange
import com.danghung.elearning.learning.ReaderInkStore
import com.danghung.elearning.learning.ReaderTextController
import com.danghung.elearning.learning.ReviewReminder
import com.danghung.elearning.learning.StoryTextSection
import com.danghung.elearning.learning.StoryTextSections
import com.danghung.elearning.model.StoryLevel
import com.danghung.elearning.view.dialog.StoryMeaningDialog
import com.danghung.elearning.viewmodel.LearningVM
import kotlinx.coroutines.launch

class StoryReaderFragment : BaseFragment<FragmentStoryReaderBinding, LearningVM>() {
    companion object {
        val TAG = StoryReaderFragment::class.java.name
        private val SELECTED_PHRASE = Regex("[A-Za-z][A-Za-z’'\\- ]{0,79}")
    }

    private var storyId = 0L
    private var story: StoryReadingRes? = null
    private var highlights = emptyList<HighlightRes>()
    private var loadingMeaning = false
    private var highlighting = false
    private var erasing = false
    private var inkReady = false
    private var inkRanges = emptyList<ReaderInkRange>()
    private var inkPreview: ReaderInkRange? = null
    private var offlineNotified = false
    private var paired = false
    private var readingVietnamese = false
    private val expandedTranslations = mutableSetOf<Int>()
    private val paragraphRows = mutableListOf<ItemStoryParagraphBinding>()
    private lateinit var textController: ReaderTextController
    private var meaningDialog: Dialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        storyId = savedInstanceState?.getLong("story_id") ?: (data as? Number)?.toLong() ?: 0L
        readingVietnamese = savedInstanceState?.getBoolean("reading_vietnamese") ?: false
        savedInstanceState?.getIntArray("expanded_translations")?.let { expandedTranslations.addAll(it.toList()) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putLong("story_id", storyId)
        outState.putBoolean("reading_vietnamese", readingVietnamese)
        outState.putIntArray("expanded_translations", expandedTranslations.toIntArray())
        super.onSaveInstanceState(outState)
    }

    override fun getClassVM() = LearningVM::class.java
    override fun initViewBinding(inflater: LayoutInflater, container: ViewGroup?) =
        FragmentStoryReaderBinding.inflate(inflater, container, false)

    override fun initViews() {
        textController = ReaderTextController(::requestMeaning, { inkPreview = it; paintInk() }, ::saveInk)
        binding.ivBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
        binding.btnHighlighter.setOnClickListener {
            textController.finishSelection()
            highlighting = !highlighting
            erasing = false
            updatePen()
        }
        binding.btnEraser.setOnClickListener {
            textController.finishSelection()
            erasing = !erasing
            highlighting = false
            updatePen()
        }
        binding.btnRetry.setOnClickListener { loadStory() }
        updatePen()
        loadStory()
    }

    private fun loadStory() {
        if (storyId <= 0L) {
            binding.lnStoryError.isVisible = true
            binding.tvStoryError.setText(R.string.txt_story_not_found)
            binding.btnRetry.isVisible = false
            return
        }
        binding.lnStoryError.isVisible = false
        binding.lnStoryLoading.isVisible = true
        viewModel.story(storyId)
        viewModel.highlights(storyId)
    }

    override fun handleApiSuccess(key: String, data: Any?) {
        if (view == null) return
        when (key) {
            LearningVM.OFFLINE -> if (!offlineNotified) { offlineNotified = true; notify("Đang đọc bản đã lưu.") }
            LearningVM.STORY -> (data as? StoryReadingRes)?.let { current ->
                story = current
                binding.lnStoryLoading.isVisible = false
                binding.lnStoryError.isVisible = false
                binding.storyScroll.isVisible = true
                binding.tvTitle.text = current.story.title
                binding.tvTranslatedTitle.text = current.story.titleVi
                binding.tvTranslatedTitle.isVisible = !current.story.titleVi.isNullOrBlank()
                val level = runCatching { StoryLevel.valueOf(current.story.level) }.getOrDefault(StoryLevel.BEGINNER)
                binding.ivStoryCover.backgroundTintList = ColorStateList.valueOf(requireContext().getColor(level.surface))
                Glide.with(this).load(current.story.imageUrl).placeholder(R.drawable.ic_story_cover_default)
                    .fallback(R.drawable.ic_story_cover_default).error(R.drawable.ic_story_cover_default).into(binding.ivStoryCover)
                buildReadingText(current)
                restoreInk(current)
            }
            LearningVM.HIGHLIGHTS -> {
                @Suppress("UNCHECKED_CAST")
                highlights = data as? List<HighlightRes> ?: emptyList()
            }
            LearningVM.LOOKUP -> {
                setLookupLoading(false)
                (data as? HighlightRes)?.let { mark ->
                    highlights = highlights.filterNot { it.id == mark.id } + mark
                    showMeaning(mark)
                }
                viewModel.highlights(storyId)
            }
            LearningVM.ACTIVATE -> {
                com.danghung.elearning.notebook.NotebookSyncWorker.enqueue(requireContext(), ReviewReminder.currentIdentity())
                notify("Đã lưu vào Sổ tay và Ôn từ."); viewModel.highlights(storyId)
            }
        }
    }

    private fun buildReadingText(current: StoryReadingRes) {
        textController.clear()
        paragraphRows.clear()
        binding.lnStoryParagraphs.removeAllViews()
        val english = StoryTextSections.paragraphs(current.content)
        val vietnamese = StoryTextSections.paragraphs(current.translation)
        paired = english.size > 1 && english.size == vietnamese.size
        binding.lnStoryParagraphs.isVisible = paired
        binding.btnTranslate.isVisible = current.translation.isNotBlank()
        binding.tvFullTranslation.isVisible = false
        binding.tvStoryText.isVisible = !paired
        if (paired) {
            binding.tvReadingLanguage.setText(R.string.txt_story_english)
            english.zip(vietnamese).forEachIndexed { index, (original, translated) ->
                val row = ItemStoryParagraphBinding.inflate(layoutInflater, binding.lnStoryParagraphs, true)
                paragraphRows.add(row)
                textController.bind(row.tvParagraph, original)
                row.tvParagraphTranslation.text = translated.text
                row.btnParagraphTranslation.setOnClickListener {
                    if (!expandedTranslations.add(index)) expandedTranslations.remove(index)
                    renderParagraphTranslations()
                }
            }
            binding.btnTranslate.setOnClickListener {
                val expandAll = paragraphRows.indices.any { it !in expandedTranslations }
                expandedTranslations.clear()
                if (expandAll) expandedTranslations.addAll(paragraphRows.indices)
                renderParagraphTranslations()
            }
            renderParagraphTranslations()
        } else {
            textController.bind(binding.tvStoryText, StoryTextSection(0, current.content.length, current.content))
            binding.tvFullTranslation.text = current.translation
            binding.btnTranslate.setOnClickListener {
                textController.finishSelection()
                readingVietnamese = !readingVietnamese
                highlighting = false
                erasing = false
                renderFullTranslation()
            }
            renderFullTranslation()
        }
        paintInk()
    }

    private fun renderParagraphTranslations() {
        paragraphRows.forEachIndexed { index, row ->
            val expanded = index in expandedTranslations
            row.tvParagraphTranslation.isVisible = expanded
            row.btnParagraphTranslation.setText(if (expanded) R.string.txt_story_hide_translation else R.string.txt_story_show_translation)
        }
        binding.btnTranslate.setText(if (paragraphRows.indices.all { it in expandedTranslations })
            R.string.txt_story_hide_all_translations else R.string.txt_story_show_all_translations)
    }

    private fun renderFullTranslation() {
        val translated = readingVietnamese && story?.translation?.isNotBlank() == true
        binding.tvStoryText.isVisible = !translated
        binding.tvFullTranslation.isVisible = translated
        binding.tvReadingLanguage.setText(if (translated) R.string.txt_story_vietnamese else R.string.txt_story_english)
        binding.btnTranslate.setText(if (translated) R.string.txt_story_show_english else R.string.txt_story_show_translation)
        updatePen()
    }

    private fun updatePen() {
        val allowed = inkReady && story?.content?.isNotBlank() == true && (paired || !readingVietnamese)
        if (::textController.isInitialized) textController.setInkEnabled((highlighting || erasing) && allowed)
        binding.btnHighlighter.isEnabled = allowed
        binding.btnEraser.isEnabled = allowed && !loadingMeaning
        binding.btnEraser.isSelected = erasing
        binding.btnEraser.backgroundTintList = ColorStateList.valueOf(Color.parseColor(if (erasing) "#DBEAFE" else "#F1F5F9"))
        binding.btnEraser.contentDescription = if (erasing) "Bút xóa highlight đang bật" else "Bút xóa highlight đang tắt"
        binding.btnHighlighter.backgroundTintList = ColorStateList.valueOf(Color.parseColor(if (highlighting) "#FFF1AF" else "#F1F5F9"))
        binding.btnHighlighter.isSelected = highlighting
        binding.btnHighlighter.contentDescription = if (highlighting) "Bút tô vàng đang bật" else "Bút tô vàng đang tắt"
    }

    private fun paintInk() {
        val current = story ?: return
        val preview = inkPreview
        val painted = when {
            erasing && preview != null -> ReaderInk.erase(current.content, inkRanges, preview)
            erasing -> inkRanges
            else -> ReaderInk.merge(current.content, inkRanges + listOfNotNull(preview))
        }
        textController.paint(painted)
    }

    private fun restoreInk(current: StoryReadingRes) {
        val owner = ReviewReminder.currentIdentity()
        inkReady = false
        updatePen()
        viewLifecycleOwner.lifecycleScope.launch {
            val saved = ReaderInkStore.load(owner, current.story.id)
            if (story?.story?.id != current.story.id || owner != ReviewReminder.currentIdentity()) return@launch
            inkRanges = ReaderInk.merge(current.content, saved)
            inkReady = true
            updatePen()
            paintInk()
        }
    }

    private fun saveInk(range: ReaderInkRange) {
        val current = story ?: return
        if (!inkReady) return
        inkRanges = if (erasing) ReaderInk.erase(current.content, inkRanges, range) else ReaderInk.merge(current.content, inkRanges + range)
        paintInk()
        ReaderInkStore.save(ReviewReminder.currentIdentity(), current.story.id, inkRanges, current.story.title) {
            if (isAdded) notify("Chưa lưu được highlight. Hãy thử lại.")
        }
    }

    private fun requestMeaning(start: Int, end: Int): Boolean {
        val current = story ?: return false
        if (loadingMeaning || highlighting || erasing) return true
        if (start < 0 || end > current.content.length || end <= start) return false
        val selected = current.content.substring(start, end)
        if (!SELECTED_PHRASE.matches(selected) || selected.trim().split(Regex("\\s+")).size > 5) {
            notify("Chọn một từ hoặc cụm ngắn, từ 1 đến 5 từ tiếng Anh.")
            return false
        }
        highlights.firstOrNull { it.startOffset == start && it.endOffset == end }?.let { showMeaning(it); return true }
        setLookupLoading(true)
        viewModel.lookup(LookupReq(storyId, start, end, selected))
        return true
    }

    private fun setLookupLoading(loading: Boolean) {
        loadingMeaning = loading
        binding.btnEraser.isEnabled = !loading && inkReady
        binding.btnHighlighter.visibility = if (loading) View.INVISIBLE else View.VISIBLE
        binding.progressMeaning.isVisible = loading
    }

    private fun showMeaning(mark: HighlightRes) {
        meaningDialog?.dismiss()
        meaningDialog = StoryMeaningDialog.show(requireContext(), mark) {
            val owner = ReviewReminder.currentIdentity()
            val content = story?.content.orEmpty()
            val example = if (mark.startOffset in 0 until content.length && mark.endOffset <= content.length) {
                val from = content.lastIndexOfAny(charArrayOf('.', '!', '?', '\n'), maxOf(0, mark.startOffset - 1)).let { if (it < 0) 0 else it + 1 }
                val to = content.indexOfAny(charArrayOf('.', '!', '?', '\n'), mark.endOffset).let { if (it < 0) content.length else it + 1 }
                content.substring(from, to).trim().take(2000)
            } else ""
            com.danghung.elearning.notebook.NotebookStore.scope.launch {
                try {
                    com.danghung.elearning.notebook.NotebookStore.vocabulary(owner, mark.selectedText, mark.meaning, example, mark.explanation.orEmpty())
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { if (isAdded) {
                        viewModel.activate(mark.cardId)
                        notify("Đã lưu từ. Có mạng sẽ đồng bộ Sổ tay và Ôn từ.")
                    } }
                } catch (_: Exception) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { if (isAdded) notify("Chưa lưu được từ. Hãy thử lại.") }
                }
            }
        }
    }

    override fun apiError(key: String, code: Int, data: Any?) {
        if (view == null) return
        if (key == LearningVM.LOOKUP && code != 401) {
            setLookupLoading(false)
            notify(when (code) {
                999 -> "Không kết nối được. Kiểm tra mạng và thử lại nhé."
                429 -> "Bạn tra hơi nhanh. Đợi một chút rồi thử lại nhé."
                400 -> "Chọn một từ hoặc cụm tiếng Anh, tối đa 5 từ."
                else -> "Chưa tra được nghĩa lúc này. Hãy thử lại nhé."
            })
            return
        }
        if (key == LearningVM.STORY && code != 401) {
            binding.lnStoryLoading.isVisible = false
            binding.lnStoryError.isVisible = true
            return
        }
        super.apiError(key, code, data)
    }

    override fun onDestroyView() {
        meaningDialog?.dismiss()
        meaningDialog = null
        if (::textController.isInitialized) textController.clear()
        paragraphRows.clear()
        super.onDestroyView()
    }
}
