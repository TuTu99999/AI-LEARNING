package com.danghung.elearning.notebook

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.*
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.DialogFragment
import com.danghung.elearning.databinding.DialogNotebookDetailBinding
import com.google.gson.Gson

/** Presents existing local content without another network or AI request. */
class NotebookDetailDialog : DialogFragment() {
    companion object {
        const val TAG = "notebook-detail"
        fun create(item: NotebookItem) = NotebookDetailDialog().apply {
            arguments = bundleOf("type" to item.type, "title" to item.title, "content" to item.content)
        }

        internal fun bindContent(b: DialogNotebookDetailBinding, type: String, title: String, content: String) {
            b.detailTitle.text = title
            b.detailExampleGroup.visibility = View.GONE
            b.detailExplanationGroup.visibility = View.GONE
            b.detailType.text = if (type == "VOCABULARY") "TỪ VỰNG" else "HIGHLIGHT"
            b.detailMeaningLabel.text = if (type == "VOCABULARY") "Nghĩa" else "Đoạn đã tô"
            try {
                if (type == "VOCABULARY") {
                    val word = Gson().fromJson(content, VocabularyContent::class.java)
                    b.detailTitle.text = word.term.takeIf { !it.isNullOrBlank() } ?: title
                    b.detailMeaning.text = word.meaning.takeIf { !it.isNullOrBlank() } ?: "Chưa có nghĩa đã lưu."
                    b.detailExample.text = word.example.orEmpty()
                    b.detailExampleGroup.visibility = if (word.example.isNullOrBlank()) View.GONE else View.VISIBLE
                    b.detailExplanation.text = word.explanation.orEmpty()
                    b.detailExplanationGroup.visibility = if (word.explanation.isNullOrBlank()) View.GONE else View.VISIBLE
                } else {
                    val highlight = Gson().fromJson(content, HighlightContent::class.java)
                    b.detailMeaning.text = highlight.ranges.joinToString("\n\n") { it.selectedText }.ifBlank { "Chưa có đoạn tô vàng." }
                }
            } catch (_: Exception) {
                b.detailMeaning.text = "Chưa đọc được nội dung đã lưu. Hãy đóng và mở lại mục này."
            }
        }
    }

    private var binding: DialogNotebookDetailBinding? = null
    override fun onCreateDialog(state: Bundle?) = Dialog(requireContext(), com.google.android.material.R.style.Theme_MaterialComponents_Light_NoActionBar)
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        DialogNotebookDetailBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, state: Bundle?) {
        val b = binding!!
        val args = requireArguments()
        bindContent(b, args.getString("type").orEmpty(), args.getString("title").orEmpty(), args.getString("content").orEmpty())
        b.closeNotebookDetail.setOnClickListener { dismiss() }
        b.doneNotebookDetail.setOnClickListener { dismiss() }
    }

    override fun onStart() {
        super.onStart()
        val window = dialog?.window ?: return
        val root = binding?.root ?: return
        val metrics = resources.displayMetrics
        fun dp(value: Int) = (value * metrics.density).toInt()
        val bars = ViewCompat.getRootWindowInsets(requireActivity().window.decorView)?.getInsets(WindowInsetsCompat.Type.systemBars())
        val width = minOf(dp(400), metrics.widthPixels - dp(40) - (bars?.left ?: 0) - (bars?.right ?: 0))
        val maxHeight = metrics.heightPixels - dp(48) - (bars?.top ?: 0) - (bars?.bottom ?: 0)
        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(maxHeight, View.MeasureSpec.AT_MOST))
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND or WindowManager.LayoutParams.FLAG_SECURE)
        window.setDimAmount(.30f)
        window.setGravity(Gravity.CENTER)
        window.setLayout(width, root.measuredHeight)
    }
    override fun onDestroyView() { binding = null; super.onDestroyView() }
}
