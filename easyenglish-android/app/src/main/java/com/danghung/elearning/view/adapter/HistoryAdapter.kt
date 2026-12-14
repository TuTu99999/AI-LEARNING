package com.danghung.elearning.view.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.danghung.elearning.R
import com.danghung.elearning.api.res.TestHistoryRes
import com.danghung.elearning.learning.LearningHistory

class HistoryAdapter(private var items: List<TestHistoryRes>, private val listener: OnHistoryClickListener) :
    RecyclerView.Adapter<HistoryAdapter.HistoryHolder>() {
    companion object {
        const val KEY_FULL_TEST = "KEY_FULL_TEST"
        const val KEY_SINGLE_SKILL = "KEY_SINGLE_SKILL"
    }
    interface OnHistoryClickListener { fun onHistoryClick(item: TestHistoryRes, key: String) }

    fun submit(value: List<TestHistoryRes>) {
        if (items == value) return
        items = value
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        HistoryHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_history_test, parent, false))
    override fun onBindViewHolder(holder: HistoryHolder, position: Int) = holder.bind(items[position])
    override fun getItemCount() = items.size

    inner class HistoryHolder(view: View) : RecyclerView.ViewHolder(view) {
        fun bind(item: TestHistoryRes) {
            itemView.findViewById<TextView>(R.id.tvSkillName).text = getSkillText(item.skillType, item.isFullTest)
            itemView.findViewById<TextView>(R.id.tvNameExam).text =
                "${LearningHistory.skill(item.skillType, item.isFullTest)} · ${LearningHistory.examTitle(item.examName)}"
            itemView.findViewById<TextView>(R.id.tvDateExam).text = formatTestDate(item.testDate)
            itemView.findViewById<TextView>(R.id.tvBandScore).text = LearningHistory.band(item.score)
            itemView.findViewById<ImageView>(R.id.historySkillIcon).setImageResource(when (item.skillType) {
                "READING" -> R.drawable.ic_learning_book
                "LISTENING" -> R.drawable.ic_conversation_slow
                "WRITING" -> R.drawable.ic_notebook
                else -> R.drawable.ic_conversation_mic
            })
            val open = View.OnClickListener {
                listener.onHistoryClick(item, if (item.isFullTest) KEY_FULL_TEST else KEY_SINGLE_SKILL)
            }
            itemView.setOnClickListener(open)
            itemView.findViewById<View>(R.id.btnViewDetails).setOnClickListener(open)
        }
    }

    fun getSkillText(skill: String?, isFullTest: Boolean) = if (isFullTest) "FULL TEST" else skill.orEmpty()
    fun getSkillColorRes(skill: String?, isFullTest: Boolean) = if (isFullTest) R.color.color_bg_fulltest else when (skill) {
        "LISTENING" -> R.color.color_bg_listening
        "READING" -> R.color.color_bg_reading
        "WRITING" -> R.color.color_bg_writing
        "SPEAKING" -> R.color.color_bg_speaking
        else -> R.color.color_app
    }
    fun formatTestDate(date: String) = LearningHistory.date(date)
}
