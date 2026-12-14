package com.danghung.elearning.notebook

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotebookDragTest {
    @Test fun draggingClampsPersistsAndDoesNotOpenNotebook() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val prefs = context.getSharedPreferences("notebook-shortcut-position", 0)
        val original = prefs.all
        try {
            prefs.edit().clear().commit()
            instrumentation.runOnMainSync {
                val root = FrameLayout(context)
                val button = View(context)
                root.addView(button, FrameLayout.LayoutParams(156, 156).apply { leftMargin = 300; topMargin = 500 })
                fun layout() {
                    root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY))
                    root.layout(0, 0, 1080, 1920)
                }
                layout()
                var clicks = 0
                button.setOnClickListener { clicks++ }
                NotebookDrag.attach(button, root)
                fun touch(action: Int, x: Float, y: Float) {
                    val event = MotionEvent.obtain(SystemClock.uptimeMillis(), SystemClock.uptimeMillis(), action, x, y, 0)
                    button.dispatchTouchEvent(event); event.recycle()
                }
                touch(MotionEvent.ACTION_DOWN, 50f, 50f)
                touch(MotionEvent.ACTION_UP, 50f, 50f)
                assertEquals(1, clicks)
                touch(MotionEvent.ACTION_DOWN, 50f, 50f)
                touch(MotionEvent.ACTION_MOVE, -2000f, -2000f)
                touch(MotionEvent.ACTION_UP, -2000f, -2000f)
                assertEquals(1, clicks)
                assertTrue(button.x > 0 && button.y > 0)
                assertTrue(button.x < 300 && button.y < 500)
                touch(MotionEvent.ACTION_DOWN, 50f, 50f)
                touch(MotionEvent.ACTION_MOVE, 3000f, 3000f)
                touch(MotionEvent.ACTION_UP, 3000f, 3000f)
                assertEquals(1, clicks)
                assertTrue(button.x + button.width < root.width)
                assertTrue(button.y + button.height < root.height)
                val savedX = button.x; val savedY = button.y
                root.removeView(button)
                val restored = View(context)
                root.addView(restored, FrameLayout.LayoutParams(156, 156))
                NotebookDrag.attach(restored, root)
                layout()
                assertEquals(savedX, restored.x, 1f)
                assertEquals(savedY, restored.y, 1f)
            }
        } finally {
            prefs.edit().clear().apply {
                for ((key, value) in original) if (value is Float) putFloat(key, value)
            }.commit()
        }
    }
}
