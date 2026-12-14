package com.danghung.elearning.notebook

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.danghung.elearning.R
import com.danghung.elearning.databinding.DialogNotebookBinding
import com.danghung.elearning.databinding.DialogNotebookDetailBinding
import com.danghung.elearning.learning.ReaderInkRange
import com.danghung.elearning.view.activity.HomeActivity
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class NotebookDetailUiTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val word = NotebookItem("word", "VOCABULARY", "order", Gson().toJson(
        VocabularyContent(term = "order", meaning = "gọi món", example = "I would like to order a tea.")))
    private val highlight = NotebookItem("highlight:1", "HIGHLIGHT", "The Blue Umbrella", Gson().toJson(
        HighlightContent(storyId = 1, storyTitle = "The Blue Umbrella", ranges = listOf(
            ReaderInkRange(0, 37, "A boy from her class stood under a tree."),
            ReaderInkRange(50, 83, "They walked to the bus stop together.")))))

    @Test fun downloadIconAndTextStayTogetherAtBothButtonWidths() {
        ActivityScenario.launch(HomeActivity::class.java).use { scenario ->
            for (width in listOf(320, 412)) for (standalone in listOf(false, true)) {
                lateinit var window: android.app.Dialog
                lateinit var b: DialogNotebookBinding
                scenario.onActivity { host ->
                    window = android.app.Dialog(host, com.google.android.material.R.style.Theme_MaterialComponents_Light_NoActionBar)
                    b = DialogNotebookBinding.inflate(LayoutInflater.from(window.context))
                    listOf("Ghi chú", "Highlight", "Từ vựng").forEach { b.notebookTabs.addTab(b.notebookTabs.newTab().setText(it)) }
                    if (standalone) b.addNotebookNote.visibility = View.GONE
                    window.setContentView(b.root)
                    window.show()
                    val density = host.resources.displayMetrics.density
                    window.window!!.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
                    window.window!!.setLayout((width * density).toInt(), (840 * density).toInt())
                }
                instrumentation.waitForIdleSync()
                scenario.onActivity {
                val button = b.downloadNotebook
                val density = button.resources.displayMetrics.density
                assertTrue(button.isShown)
                val bitmap = Bitmap.createBitmap(button.width, button.height, Bitmap.Config.ARGB_8888)
                button.draw(Canvas(bitmap))
                // Measure the painted blue icon/text together, including wrapped text. The pale
                // outline is excluded; compound-drawable offsets alone do not describe its ink.
                var first = button.width
                var last = -1
                var iconPixels = 0
                val drawable = button.icon!!
                assertTrue("Icon has no drawable bounds", drawable.bounds.width() > 0)
                val iconLeft = button.paddingLeft + drawable.bounds.left
                val iconRight = iconLeft + drawable.bounds.width()
                for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
                    val pixel = bitmap.getPixel(x, y)
                    if (android.graphics.Color.alpha(pixel) > 200 && android.graphics.Color.red(pixel) < 100 &&
                        android.graphics.Color.green(pixel) < 160 && android.graphics.Color.blue(pixel) > 180) {
                        first = minOf(first, x)
                        last = maxOf(last, x)
                        if (x in iconLeft until iconRight) iconPixels++
                    }
                }
                capture(button, "notebook-download-${width}-${if (standalone) "full" else "half"}.png")
                bitmap.recycle()
                assertTrue("No icon/text pixels were rendered", last >= first)
                assertTrue("Cloud icon was not painted", iconPixels >= 20)
                assertEquals("Icon and text group is off-center (standalone=$standalone, width=$width)", button.width / 2f, (first + last) / 2f, 2 * density)
                checkTextFits(button)
                if (width == 412) capture(button, if (standalone) "notebook-download-full.png" else "notebook-download-half.png")
                window.dismiss()
                }
            }
        }
    }

    @Test fun detailsWrapAndHideMissingSections() {
        instrumentation.runOnMainSync {
            for (width in listOf(280, 372)) for (scale in listOf(1f, 1.3f, 1.6f)) for (item in listOf(word, highlight)) {
                val config = Configuration(instrumentation.targetContext.resources.configuration).apply { fontScale = scale }
                val context = ContextThemeWrapper(instrumentation.targetContext.createConfigurationContext(config), R.style.Theme_ELearning)
                val b = DialogNotebookDetailBinding.inflate(LayoutInflater.from(context))
                NotebookDetailDialog.bindContent(b, item.type, item.title, item.content)
                val density = context.resources.displayMetrics.density
                b.root.measure(View.MeasureSpec.makeMeasureSpec((width * density).toInt(), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec((560 * density).toInt(), View.MeasureSpec.AT_MOST))
                b.root.layout(0, 0, b.root.measuredWidth, b.root.measuredHeight)
                checkTextFits(b.root)
                assertTrue(b.root.height <= 560 * density)
                assertTrue(b.doneNotebookDetail.height >= 48 * density)
                assertEquals(View.GONE, b.detailExplanationGroup.visibility)
                assertEquals(if (item.type == "VOCABULARY") View.VISIBLE else View.GONE, b.detailExampleGroup.visibility)
                if (item.type == "VOCABULARY") {
                    assertEquals("gọi món", b.detailMeaning.text.toString())
                    assertEquals("I would like to order a tea.", b.detailExample.text.toString())
                } else assertTrue(b.detailMeaning.text.contains("A boy from her class stood under a tree."))
                NotebookDetailDialog.bindContent(b, "VOCABULARY", "word", "invalid json")
                assertTrue(b.detailMeaning.text.contains("Chưa đọc được"))
                assertEquals(View.GONE, b.detailExampleGroup.visibility)
            }
        }
    }

    @Test fun actualDialogShowsContentAndBothCloseActionsWork() {
        ActivityScenario.launch(HomeActivity::class.java).use { scenario ->
            lateinit var dialog: NotebookDetailDialog
            scenario.onActivity { dialog = NotebookDetailDialog.create(word).also { detail -> detail.showNow(it.supportFragmentManager, NotebookDetailDialog.TAG) } }
            instrumentation.waitForIdleSync()
            scenario.onActivity { host ->
                val b = DialogNotebookDetailBinding.bind(dialog.requireView())
                assertEquals("order", b.detailTitle.text.toString())
                capture(b.root, "notebook-vocabulary-detail.png")
                b.closeNotebookDetail.performClick()
                host.supportFragmentManager.executePendingTransactions()
                assertFalse(dialog.isAdded)
                dialog = NotebookDetailDialog.create(highlight).also { it.showNow(host.supportFragmentManager, NotebookDetailDialog.TAG) }
            }
            instrumentation.waitForIdleSync()
            scenario.onActivity { host ->
                val b = DialogNotebookDetailBinding.bind(dialog.requireView())
                capture(b.root, "notebook-highlight-detail.png")
                b.doneNotebookDetail.performClick()
                host.supportFragmentManager.executePendingTransactions()
                assertFalse(dialog.isAdded)
            }
        }
    }

    private fun checkTextFits(view: View) {
        if (view.visibility == View.GONE) return
        if (view is TextView && view.text.isNotEmpty()) {
            val layout = view.layout!!
            assertTrue("Clipped vertically: ${view.text}", layout.height <= view.height - view.compoundPaddingTop - view.compoundPaddingBottom)
            for (line in 0 until layout.lineCount) assertTrue("Clipped horizontally: ${view.text}", layout.getLineMax(line) <= layout.width + 1f)
        }
        if (view is ViewGroup) for (i in 0 until view.childCount) checkTextFits(view.getChildAt(i))
    }

    private fun capture(view: View, name: String) {
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(image))
        val file = File(instrumentation.targetContext.filesDir, "test-artifacts/$name")
        file.parentFile?.mkdirs()
        file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        image.recycle()
    }
}
