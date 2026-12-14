package com.danghung.elearning.notebook

import android.content.res.Configuration
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.danghung.elearning.R
import com.danghung.elearning.databinding.DialogNotebookEditorBinding
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotebookEditorLayoutTest {
    @Test fun editorFitsNarrowScreensLargeFontsAndKeyboardViewport() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            for (width in listOf(320, 412)) for (font in listOf(1f, 1.3f, 1.6f)) for (keyboard in listOf(false, true)) {
                val config = Configuration(instrumentation.targetContext.resources.configuration).apply { fontScale = font }
                val context = ContextThemeWrapper(instrumentation.targetContext.createConfigurationContext(config), R.style.Theme_ELearning)
                val b = DialogNotebookEditorBinding.inflate(LayoutInflater.from(context))
                val density = context.resources.displayMetrics.density
                b.notebookEditorTitle.setText("Mục tiêu luyện tiếng Anh tuần này")
                b.notebookEditorContent.setText("Luyện nói 10 phút mỗi ngày.\n\nGhi lại những từ mới gặp trong truyện và luyện đặt câu với chúng.")
                if (keyboard) b.notebookEditorCloudPanel.visibility = View.GONE
                b.root.measure(View.MeasureSpec.makeMeasureSpec((width * density).toInt(), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(((if (keyboard) 460 else 840) * density).toInt(), View.MeasureSpec.EXACTLY))
                b.root.layout(0, 0, b.root.measuredWidth, b.root.measuredHeight)
                checkTextAndBounds(b.root)
                assertTrue(b.notebookEditorScroll.height >= 80 * density)
                assertTrue(b.doneNotebookEditor.height >= 48 * density)
                assertTrue(b.backNotebookEditor.height >= 48 * density)
            }
        }
    }

    private fun checkTextAndBounds(view: View) {
        if (view.visibility == View.GONE) return
        val parent = view.parent as? View
        if (parent != null) assertTrue("Child exceeds width: ${view.javaClass.simpleName}", view.right <= parent.width)
        if (view is TextView && view.text.isNotEmpty()) {
            val layout = view.layout!!
            assertTrue("Clipped vertically: ${view.text}", layout.height <= view.height - view.compoundPaddingTop - view.compoundPaddingBottom)
            for (line in 0 until layout.lineCount) assertTrue("Clipped horizontally: ${view.text}", layout.getLineMax(line) <= layout.width + 1f)
        }
        if (view is ViewGroup) for (index in 0 until view.childCount) checkTextAndBounds(view.getChildAt(index))
    }
}
