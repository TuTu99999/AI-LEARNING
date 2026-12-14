package com.danghung.elearning.learning

import android.os.SystemClock
import android.text.Selection
import android.text.Spannable
import android.text.SpannableString
import android.widget.TextView
import android.view.ContextThemeWrapper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.danghung.elearning.R
import com.danghung.elearning.view.widget.InkTextView
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ReaderInkInteractionTest {
    private val story = "Rain began as Mai left school and walked to the bus stop."

    @Test fun penDrawsImmediatelyWithoutSelectionOrDictionaryRequests() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val view = reader()
            val previews = mutableListOf<ReaderInkRange>()
            val commits = mutableListOf<ReaderInkRange>()
            var lookupRequests = 0
            view.onInkPreview = { if (it != null) previews.add(it) }
            view.onInkCommit = { commits.add(it) }
            view.onWordTap = { lookupRequests++; true }
            view.inkEnabled = true
            touch(view, MotionEvent.ACTION_DOWN, 1)
            touch(view, MotionEvent.ACTION_MOVE, story.indexOf("school") + 2)
            assertTrue(previews.last().selectedText.contains("school"))
            assertTrue(commits.isEmpty())
            touch(view, MotionEvent.ACTION_UP, story.indexOf("school") + 2)
            assertEquals(1, commits.size)
            assertTrue(commits.single().selectedText.split(' ').size > 5)
            assertFalse(view.isTextSelectable)
            assertFalse(view.hasSelection())
            assertEquals(0, lookupRequests)
            view.inkEnabled = false
            assertTrue(view.isTextSelectable)
            assertTrue(view.isLongClickable)
        }
    }

    @Test fun cancelledStrokeIsNotSaved() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val view = reader()
            var saved = false
            var preview: ReaderInkRange? = null
            view.onInkCommit = { saved = true }
            view.onInkPreview = { preview = it }
            view.inkEnabled = true
            touch(view, MotionEvent.ACTION_DOWN, 1)
            touch(view, MotionEvent.ACTION_MOVE, 10)
            touch(view, MotionEvent.ACTION_CANCEL, 10)
            assertFalse(saved)
            assertNull(preview)
        }
    }

    @Test fun unmarkedWordsCanBeLookedUpConsecutivelyWithAnOldSelection() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val view = reader()
            val lookedUp = mutableListOf<String>()
            view.inkEnabled = false
            view.onWordTap = { offset ->
                lookedUp.add(ReaderInk.wordAt(story, offset)!!.selectedText)
                true
            }
            touch(view, MotionEvent.ACTION_DOWN, 1)
            touch(view, MotionEvent.ACTION_UP, 1)
            Selection.setSelection(view.text as Spannable, 0, 4)
            touch(view, MotionEvent.ACTION_DOWN, story.indexOf("school")+1)
            Selection.setSelection(view.text as Spannable, 0, 4)
            assertTrue(view.hasSelection())
            touch(view, MotionEvent.ACTION_UP, story.indexOf("school")+1)
            assertEquals(listOf("Rain", "school"), lookedUp)
        }
    }

    @Test fun replacingPaintedTextPreservesReadModeSelection() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val view = reader()
            view.inkEnabled = false
            view.setText(SpannableString(story), TextView.BufferType.SPANNABLE)
            assertTrue(view.isTextSelectable)
            assertTrue(view.isLongClickable)
        }
    }

    @Test fun inkReopensFromEncryptedRoomWithoutCrossingAccounts() = runBlocking {
        val owner = "ink-test-${UUID.randomUUID()}"
        val ranges = listOf(ReaderInk.drag(story, 0, 10)!!)
        try {
            ReaderInkStore.save(owner, -99, ranges).join()
            assertEquals(ranges, ReaderInkStore.load(owner, -99))
            assertTrue(ReaderInkStore.load("other-$owner", -99).isEmpty())
        } finally {
            LearningCache.database().cache().clearOwner(owner)
        }
    }

    private fun reader(): InkTextView {
        val context = ContextThemeWrapper(InstrumentationRegistry.getInstrumentation().targetContext, R.style.Theme_ELearning)
        return InkTextView(context).apply {
            layoutParams = ViewGroup.LayoutParams(900, ViewGroup.LayoutParams.WRAP_CONTENT)
            text = story
            textSize = 18f
            measure(View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            layout(0, 0, measuredWidth, measuredHeight)
        }
    }

    private fun touch(view: InkTextView, action: Int, offset: Int) {
        val line = view.layout.getLineForOffset(offset)
        val x = view.layout.getPrimaryHorizontal(offset) + view.totalPaddingLeft
        val y = (view.layout.getLineTop(line) + view.layout.getLineBottom(line)) / 2f + view.totalPaddingTop
        MotionEvent.obtain(SystemClock.uptimeMillis(), SystemClock.uptimeMillis(), action, x, y, 0).let {
            view.onTouchEvent(it)
            it.recycle()
        }
    }
}
