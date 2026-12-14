package com.danghung.elearning.view.widget

import android.content.Context
import android.text.method.ArrowKeyMovementMethod
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.appcompat.widget.AppCompatTextView
import com.danghung.elearning.learning.ReaderInk
import com.danghung.elearning.learning.ReaderInkRange
import kotlin.math.abs

/** Pen mode owns the gesture. Read mode delegates selection/copy to Android. */
class InkTextView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = android.R.attr.textViewStyle
) : AppCompatTextView(context, attrs, defStyleAttr) {
    var onInkPreview: ((ReaderInkRange?) -> Unit)? = null
    var onInkCommit: ((ReaderInkRange) -> Unit)? = null
    var onWordTap: ((Int) -> Boolean)? = null
    private var anchor: Int? = null
    private var stroke: ReaderInkRange? = null
    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    var inkEnabled = false
        set(value) {
            cancelStroke()
            field = value
            setTextIsSelectable(!value)
            movementMethod = if (value) null else ArrowKeyMovementMethod.getInstance()
            isLongClickable = !value
        }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!inkEnabled) {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                downX = event.x; downY = event.y; downTime = event.eventTime
            }
            if (event.actionMasked == MotionEvent.ACTION_UP &&
                event.eventTime - downTime < ViewConfiguration.getLongPressTimeout() &&
                abs(event.x - downX) < touchSlop && abs(event.y - downY) < touchSlop) {
                val offset = offsetAt(event, true)
                if (offset != null && onWordTap?.invoke(offset) == true) {
                    cancelLongPress()
                    isPressed = false
                    performClick()
                    return true
                }
            }
            return super.onTouchEvent(event)
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val offset = offsetAt(event, true) ?: return false
                if (ReaderInk.wordAt(text.toString(), offset) == null) return false
                anchor = offset
                parent?.requestDisallowInterceptTouchEvent(true)
                extendStroke(offset)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (anchor == null) return false
                offsetAt(event, false)?.let { extendStroke(it) }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (anchor == null) return false
                offsetAt(event, false)?.let { extendStroke(it) }
                val completed = stroke
                cancelStroke()
                completed?.let { onInkCommit?.invoke(it) }
                performClick()
                return true
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                cancelStroke()
                return true
            }
        }
        return anchor != null
    }

    private fun offsetAt(event: MotionEvent, strict: Boolean): Int? {
        val lines = layout ?: return null
        val x = event.x - totalPaddingLeft + scrollX
        val y = event.y - totalPaddingTop + scrollY
        if (strict && (y < 0 || y >= lines.height)) return null
        val line = lines.getLineForVertical(y.toInt().coerceIn(0, maxOf(0, lines.height - 1)))
        if (strict && (x < lines.getLineLeft(line) || x > lines.getLineRight(line))) return null
        return lines.getOffsetForHorizontal(line, x).coerceIn(0, text.length)
    }

    private fun extendStroke(offset: Int) {
        val content = text.toString()
        val next = ReaderInk.drag(content, anchor ?: return, offset) ?: return
        val previous = stroke
        val start = minOf(previous?.start ?: next.start, next.start)
        val end = maxOf(previous?.end ?: next.end, next.end)
        val expanded = ReaderInkRange(start, end, content.substring(start, end))
        if (expanded != stroke) {
            stroke = expanded
            onInkPreview?.invoke(expanded)
        }
    }

    private fun cancelStroke() {
        val hadStroke = stroke != null
        anchor = null
        stroke = null
        parent?.requestDisallowInterceptTouchEvent(false)
        if (hadStroke) onInkPreview?.invoke(null)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
