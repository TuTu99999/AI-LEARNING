package com.danghung.elearning.notebook

import android.annotation.SuppressLint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.abs

/** Drag is a device UI preference, independent of account content and cloud sync. */
object NotebookDrag {
    @SuppressLint("ClickableViewAccessibility")
    fun attach(button: View, root: ViewGroup) {
        val prefs = root.context.getSharedPreferences("notebook-shortcut-position", 0)
        val slop = ViewConfiguration.get(root.context).scaledTouchSlop
        val margin = 12 * root.resources.displayMetrics.density
        fun limits(): RectF {
            val insets = ViewCompat.getRootWindowInsets(root)?.getInsets(WindowInsetsCompat.Type.systemBars())
            val left = margin + (insets?.left ?: 0)
            val top = margin + (insets?.top ?: 0)
            return RectF(left, top,
                maxOf(left, root.width - button.width - margin - (insets?.right ?: 0)),
                maxOf(top, root.height - button.height - margin - (insets?.bottom ?: 0)))
        }
        var fractionX = prefs.getFloat("x", -1f)
        var fractionY = prefs.getFloat("y", -1f)
        var activePointer = -1
        var downX = 0f
        var downY = 0f
        var startX = 0f
        var startY = 0f
        var dragging = false
        fun restore() {
            if (root.width == 0 || button.width == 0 || fractionX < 0 || fractionY < 0) return
            val bounds = limits()
            button.x = bounds.left + fractionX.coerceIn(0f, 1f) * bounds.width()
            button.y = bounds.top + fractionY.coerceIn(0f, 1f) * bounds.height()
        }
        button.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> if (!dragging) restore() }
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> if (!dragging) restore() }
        button.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    activePointer = event.getPointerId(0)
                    downX = event.rawX; downY = event.rawY
                    startX = button.x; startY = button.y
                    dragging = false; button.isPressed = true
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (event.getPointerId(0) != activePointer) return@setOnTouchListener true
                    val dx = event.rawX - downX; val dy = event.rawY - downY
                    if (!dragging && (abs(dx) > slop || abs(dy) > slop)) {
                        dragging = true; button.isPressed = false
                        root.requestDisallowInterceptTouchEvent(true)
                    }
                    if (dragging) {
                        val bounds = limits()
                        button.x = (startX + dx).coerceIn(bounds.left, bounds.right)
                        button.y = (startY + dy).coerceIn(bounds.top, bounds.bottom)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    button.isPressed = false
                    root.requestDisallowInterceptTouchEvent(false)
                    if (dragging) {
                        val bounds = limits()
                        fractionX = if (bounds.width() > 0) (button.x - bounds.left) / bounds.width() else 0f
                        fractionY = if (bounds.height() > 0) (button.y - bounds.top) / bounds.height() else 0f
                        prefs.edit().putFloat("x", fractionX).putFloat("y", fractionY).apply()
                    } else if (event.actionMasked == MotionEvent.ACTION_UP) button.performClick()
                    dragging = false; activePointer = -1
                    true
                }
                else -> true
            }
        }
        button.post { restore() }
    }
}
