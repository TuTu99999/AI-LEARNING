package com.danghung.elearning.learning

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.danghung.elearning.R
import com.danghung.elearning.api.res.TestHistoryRes
import com.danghung.elearning.databinding.FragmentLearnBinding
import com.danghung.elearning.databinding.DialogNotebookBinding
import com.danghung.elearning.notebook.*
import com.danghung.elearning.view.adapter.HistoryAdapter
import com.google.android.material.card.MaterialCardView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class LearnNotebookRedesignTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test fun learnHistoryAndNotebookFitNarrowScreensAndLargeFonts() {
        instrumentation.runOnMainSync {
            for (width in listOf(320, 412)) for (font in listOf(1f, 1.3f, 1.6f)) {
                val config = Configuration(instrumentation.targetContext.resources.configuration).apply { fontScale = font }
                val context = ContextThemeWrapper(instrumentation.targetContext.createConfigurationContext(config), R.style.Theme_ELearning)
                val density = context.resources.displayMetrics.density
                fun layout(view: View) {
                    view.measure(View.MeasureSpec.makeMeasureSpec((width * density).toInt(), View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec((840 * density).toInt(), View.MeasureSpec.EXACTLY))
                    view.layout(0, 0, view.measuredWidth, view.measuredHeight)
                }
                val learn = FragmentLearnBinding.inflate(LayoutInflater.from(context))
                learn.rvHistoryExams.layoutManager = androidx.recyclerview.widget.LinearLayoutManager(context)
                layout(learn.root)
                assertTextFits(learn.root)
                var chosen: TestHistoryRes? = null
                val row = TestHistoryRes(1, 1, 3, "[IELTS Academic Full Mock] Test 01", "2026-11-23T10:00:00", false, 6.5, "SPEAKING", null)
                val adapter = HistoryAdapter(listOf(row), object : HistoryAdapter.OnHistoryClickListener {
                    override fun onHistoryClick(item: TestHistoryRes, key: String) { chosen = item }
                })
                val holder = adapter.onCreateViewHolder(learn.rvHistoryExams, 0)
                adapter.onBindViewHolder(holder, 0)
                holder.itemView.measure(View.MeasureSpec.makeMeasureSpec(((width - 40) * density).toInt(), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                holder.itemView.layout(0, 0, holder.itemView.measuredWidth, holder.itemView.measuredHeight)
                assertTextFits(holder.itemView)
                holder.itemView.findViewById<View>(R.id.btnViewDetails).performClick()
                assertEquals(row, chosen)
                val notebook = DialogNotebookBinding.inflate(LayoutInflater.from(context))
                listOf("Ghi chú", "Highlight", "Từ vựng").forEach { notebook.notebookTabs.addTab(notebook.notebookTabs.newTab().setText(it)) }
                layout(notebook.root)
                assertTextFits(notebook.root)
                val card = MaterialCardView(context)
                val column = android.widget.LinearLayout(context).apply {
                    orientation = android.widget.LinearLayout.VERTICAL
                    setPadding((16*density).toInt(), (12*density).toInt(), (16*density).toInt(), (12*density).toInt())
                }
                card.addView(column)
                var opened = false
                var saved = false
                NotebookItemView(context).bind(column, NotebookItem("test", "NOTE", "Mục tiêu luyện nói tiếng Anh và đọc truyện mỗi ngày", "{}"),
                    "Nói tiếng Anh 10 phút và ghi lại câu cần sửa.", { opened = true }, { saved = true })
                card.measure(View.MeasureSpec.makeMeasureSpec(((width - 40)*density).toInt(), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                card.layout(0, 0, card.measuredWidth, card.measuredHeight)
                assertTextFits(card)
                val itemTitle = card.findViewById<View>(R.id.notebookItemTitle)
                val itemPreview = card.findViewById<View>(R.id.notebookItemPreview)
                assertTrue("Multiline title overlaps the preview", itemPreview.top >= itemTitle.bottom)
                assertTrue("Preview is separated too far from the title", itemPreview.top - itemTitle.bottom <= 9 * density)
                assertTrue(card.findViewById<View>(R.id.notebookItemMore).height >= 48 * density)
                card.performClick()
                assertTrue(opened)
                val save = descendants(card).filterIsInstance<TextView>().first { it.text.toString() == "Lưu lên tài khoản" }
                save.performClick()
                assertTrue(saved)
                if (width == 412 && font == 1f) capture(notebook.root, "notebook-redesign-layout.png")
            }
        }
    }

    private fun descendants(view: View): List<View> = listOf(view) + if (view is ViewGroup)
        (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()

    private fun assertTextFits(view: View) {
        if (view.visibility == View.GONE) return
        if (view is TextView && view.text.isNotEmpty()) {
            val layout = view.layout ?: return
            assertTrue("Clipped vertically: ${view.text}", layout.height <= view.height - view.compoundPaddingTop - view.compoundPaddingBottom)
            for (line in 0 until layout.lineCount) assertTrue("Clipped horizontally: ${view.text}", layout.getLineMax(line) <= layout.width + 1f)
        }
        if (view is ViewGroup) for (index in 0 until view.childCount) assertTextFits(view.getChildAt(index))
    }

    private fun capture(view: View, name: String) {
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val folder = File(instrumentation.targetContext.filesDir, "test-artifacts").apply { mkdirs() }
        File(folder, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
}
