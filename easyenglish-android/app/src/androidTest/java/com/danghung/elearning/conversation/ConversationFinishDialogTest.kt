package com.danghung.elearning.conversation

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
import com.danghung.elearning.databinding.DialogConversationFinishBinding
import com.danghung.elearning.view.activity.HomeActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ConversationFinishDialogTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test fun contentFitsSmallScreensAndLargeFonts() {
        instrumentation.runOnMainSync {
            for (width in listOf(280, 372)) for (font in listOf(1f, 1.3f, 1.6f)) {
                val configuration = Configuration(instrumentation.targetContext.resources.configuration).apply { fontScale = font }
                val context = ContextThemeWrapper(instrumentation.targetContext.createConfigurationContext(configuration), R.style.Theme_ELearning)
                val b = DialogConversationFinishBinding.inflate(LayoutInflater.from(context))
                val density = context.resources.displayMetrics.density
                b.root.measure(View.MeasureSpec.makeMeasureSpec((width * density).toInt(), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec((500 * density).toInt(), View.MeasureSpec.AT_MOST))
                b.root.layout(0, 0, b.root.measuredWidth, b.root.measuredHeight)
                assertTextFits(b.root)
                assertTrue(b.finishConfirm.height >= 48 * density)
                assertTrue(b.finishContinue.height >= 48 * density)
                assertTrue(b.root.height <= 500 * density)
            }
        }
    }

    @Test fun onlyExplicitConfirmationEmitsOneResult() {
        ActivityScenario.launch(HomeActivity::class.java).use { activity ->
            lateinit var continuing: ConversationFinishDialog
            var confirmed = 0
            activity.onActivity { host ->
                val manager = host.supportFragmentManager
                manager.setFragmentResultListener(ConversationFinishDialog.RESULT_KEY, host) { _, _ -> confirmed++ }
                continuing = ConversationFinishDialog().also { it.showNow(manager, ConversationFinishDialog.TAG) }
            }
            instrumentation.waitForIdleSync()
            activity.onActivity { host ->
                val manager = host.supportFragmentManager
                fun open(): ConversationFinishDialog = ConversationFinishDialog().also { it.showNow(manager, ConversationFinishDialog.TAG) }
                capture(continuing.requireView(), "conversation-finish-dialog.png")
                val b = DialogConversationFinishBinding.bind(continuing.requireView())
                assertTrue("Close icon must be visible", (b.finishClose.icon?.bounds?.width() ?: 0) > 0)
                assertTrue("Primary arrow must be visible", (b.finishConfirm.icon?.bounds?.width() ?: 0) > 0)
                continuing.requireView().findViewById<View>(R.id.finishContinue).performClick()
                manager.executePendingTransactions()
                assertEquals(0, confirmed)
                val closing = open()
                closing.requireView().findViewById<View>(R.id.finishClose).performClick()
                manager.executePendingTransactions()
                assertEquals(0, confirmed)
                val cancelled = open()
                cancelled.requireDialog().cancel()
                manager.executePendingTransactions()
                assertEquals(0, confirmed)
                val finishing = open()
                val button = finishing.requireView().findViewById<View>(R.id.finishConfirm)
                button.performClick()
                button.performClick()
                manager.executePendingTransactions()
                assertEquals(1, confirmed)
                manager.clearFragmentResultListener(ConversationFinishDialog.RESULT_KEY)
            }
        }
    }

    private fun assertTextFits(view: View) {
        if (view is TextView && view.text.isNotEmpty()) {
            val layout = view.layout
            assertNotNull(layout)
            assertTrue("Clipped vertically: ${view.text}", layout.height <= view.height - view.compoundPaddingTop - view.compoundPaddingBottom)
            for (line in 0 until layout.lineCount) {
                assertEquals(0, layout.getEllipsisCount(line))
                assertTrue("Clipped horizontally: ${view.text}", layout.getLineMax(line) <= layout.width + 1f)
            }
        }
        if (view is ViewGroup) for (index in 0 until view.childCount) assertTextFits(view.getChildAt(index))
    }

    private fun capture(view: View, name: String) {
        if (view.width == 0 || view.height == 0) view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(image))
        val file = File(instrumentation.targetContext.filesDir, "test-artifacts/$name")
        file.parentFile?.mkdirs()
        file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        image.recycle()
    }
}
