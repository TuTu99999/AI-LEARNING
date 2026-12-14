package com.danghung.elearning.view.dialog

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.appcompat.app.AppCompatDialog
import com.danghung.elearning.api.res.HighlightRes
import com.danghung.elearning.databinding.DialogStoryMeaningBinding

object StoryMeaningDialog {
    fun show(context: Context, mark: HighlightRes, onSave: (Long) -> Unit): AppCompatDialog {
        val binding = DialogStoryMeaningBinding.inflate(LayoutInflater.from(context))
        val dialog = AppCompatDialog(context)
        dialog.supportRequestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(binding.root)
        dialog.setCanceledOnTouchOutside(true)
        binding.tvWord.text = mark.selectedText
        binding.tvMeaning.text = mark.meaning
        binding.tvExplanation.text = mark.explanation
        binding.btnExplanation.visibility = if (mark.explanation.isNullOrBlank()) View.GONE else View.VISIBLE
        binding.btnExplanation.setOnClickListener {
            val expanded = binding.explanationPanel.visibility != View.VISIBLE
            binding.explanationPanel.visibility = if (expanded) View.VISIBLE else View.GONE
            binding.btnExplanation.text = if (expanded) "Thu gọn" else "Xem giải thích"
            binding.btnExplanation.contentDescription = if (expanded) "Thu gọn giải thích" else "Xem giải thích"
        }
        binding.btnClose.setOnClickListener { dialog.dismiss() }
        binding.btnSave.visibility = if (mark.savedForReview) View.GONE else View.VISIBLE
        binding.tvSaved.visibility = if (mark.savedForReview) View.VISIBLE else View.GONE
        binding.btnSave.setOnClickListener {
            dialog.dismiss()
            onSave(mark.cardId)
        }
        dialog.show()
        val metrics = context.resources.displayMetrics
        val width = minOf(metrics.widthPixels - (40 * metrics.density).toInt(), (440 * metrics.density).toInt())
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.CENTER)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.4f)
        }
        return dialog
    }
}
