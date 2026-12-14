package com.danghung.elearning.learning

import android.app.Dialog
import android.os.Bundle
import android.view.*
import android.widget.*
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.DialogFragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.danghung.elearning.api.res.TestHistoryRes
import com.danghung.elearning.dictation.DictationViews
import com.danghung.elearning.view.adapter.HistoryAdapter
import com.danghung.elearning.view.fragment.LearnFragment

class ExamHistoryDialog: DialogFragment(), HistoryAdapter.OnHistoryClickListener {
    companion object {
        fun create(rows: List<TestHistoryRes>) = ExamHistoryDialog().apply { arguments = Bundle().apply { putSerializable("rows", ArrayList(rows)) } }
    }
    private var skill: String? = null
    private var page = 0
    override fun onCreateDialog(state: Bundle?) = Dialog(requireContext(), com.google.android.material.R.style.Theme_MaterialComponents_Light_NoActionBar)
    @Suppress("DEPRECATION", "UNCHECKED_CAST")
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        skill = state?.getString("skill"); page = state?.getInt("page") ?: 0
        val ui = DictationViews(requireContext()); val root = ui.column().apply { setBackgroundColor(android.graphics.Color.parseColor("#F6F8FD")); setPadding(ui.dp(20), ui.dp(20), ui.dp(20), ui.dp(20)) }
        val rows = arguments?.getSerializable("rows") as? ArrayList<TestHistoryRes> ?: arrayListOf()
        val bar = ui.row(); bar.addView(ui.text("Lịch sử bài thi", 23f, true).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }); bar.addView(ui.button("Đóng") { dismiss() }.apply { layoutParams = LinearLayout.LayoutParams(-2, -2) }); root.addView(bar); ui.space(root)
        val filters = ui.row(); root.addView(filters); ui.space(root)
        val count = ui.text("", 12f, color = ui.muted); root.addView(count)
        val list = RecyclerView(requireContext()).apply { layoutManager = LinearLayoutManager(context) }; root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        val controls = ui.row(); root.addView(controls)
        fun render() {
            val visible = LearningHistory.filter(rows, skill); val last = maxOf(0, (visible.size - 1) / 12); page = minOf(page, last)
            count.text = if (visible.isEmpty()) "Chưa có bài thi phù hợp." else "${page * 12 + 1}–${minOf((page + 1) * 12, visible.size)} / ${visible.size} bài gần đây"
            list.adapter = HistoryAdapter(visible.drop(page * 12).take(12), this)
            controls.removeAllViews()
            controls.addView(ui.smallButton("← Trang trước") { page--; render() }.apply { isEnabled = page > 0 })
            controls.addView(ui.smallButton("Trang sau →") { page++; render() }.apply { isEnabled = page < last })
        }
        listOf(null to "Tất cả", "LISTENING" to "Nghe", "READING" to "Đọc", "WRITING" to "Viết", "SPEAKING" to "Nói").forEach { (key, label) -> filters.addView(ui.smallButton(label) { skill = key; page = 0; render() }) }
        render()
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets -> val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()); view.setPadding(ui.dp(20) + bars.left, ui.dp(16) + bars.top, ui.dp(20) + bars.right, ui.dp(16) + bars.bottom); insets }
        return root
    }
    override fun onStart() { super.onStart(); dialog?.window?.let {
        WindowCompat.setDecorFitsSystemWindows(it, false); it.statusBarColor = android.graphics.Color.TRANSPARENT; it.navigationBarColor = android.graphics.Color.TRANSPARENT
        androidx.core.view.WindowInsetsControllerCompat(it, requireView()).apply { isAppearanceLightStatusBars = true; isAppearanceLightNavigationBars = true }
        it.setLayout(-1, -1)
    } }
    override fun onSaveInstanceState(outState: Bundle) { outState.putString("skill", skill); outState.putInt("page", page); super.onSaveInstanceState(outState) }
    override fun onHistoryClick(item: TestHistoryRes, key: String) { (parentFragment as? LearnFragment)?.onHistoryClick(item, key); dismiss() }
}
