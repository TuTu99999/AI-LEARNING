package com.danghung.elearning.evaluation

import android.graphics.Color
import android.text.Html
import android.text.Layout
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import com.danghung.elearning.databinding.ItemSpeakingHistoryBinding

object SpeakingPartCard {
    fun create(parent: ViewGroup, part: String, question: String, transcript: String,
               comments: Map<String, String>, emptyMessage: String): android.view.View {
        val b = ItemSpeakingHistoryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        b.tvPartLabel.text = part.replace(Regex("(?i)^part\\s*"), "Part ")
        b.tvPartQuestion.text = Html.fromHtml(question.replace("\n", "<br>"), Html.FROM_HTML_MODE_COMPACT)
        b.tvPartQuestion.isVisible = question.isNotBlank()
        b.tvPartAnswer.text = transcript.ifBlank { "Chưa có bản chép lời." }
        HistoryDetailText.enableCopy(b.tvPartQuestion)
        HistoryDetailText.enableCopy(b.tvPartAnswer)
        val density = parent.resources.displayMetrics.density
        fun text(value: String, heading: Boolean = false) = TextView(parent.context).apply {
            this.text = value
            textSize = if (heading) 14f else 15f
            setTextColor(Color.parseColor(if (heading) "#1D293D" else "#46566E"))
            if (heading) setTypeface(typeface, android.graphics.Typeface.BOLD)
            else {
                justificationMode = Layout.JUSTIFICATION_MODE_INTER_WORD
                hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE
                setLineSpacing(4 * density, 1f)
                HistoryDetailText.enableCopy(this)
            }
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = (8 * density).toInt() }
        }
        if (comments.values.none { it.isNotBlank() }) b.partComments.addView(text(emptyMessage))
        else SpeakingHistoryPresentation.criterionLabels.forEach { (key, label) ->
            comments[key]?.takeIf { it.isNotBlank() }?.let {
                b.partComments.addView(text(label, true))
                b.partComments.addView(text(it))
            }
        }
        return b.root
    }
}
