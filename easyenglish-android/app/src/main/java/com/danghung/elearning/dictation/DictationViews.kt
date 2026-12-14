package com.danghung.elearning.dictation

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*
import com.google.android.material.button.MaterialButton

internal class DictationViews(val context: Context) {
    val ink = Color.rgb(29, 46, 71); val muted = Color.rgb(119, 137, 161); val blue = Color.rgb(44, 97, 239)
    fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()
    fun background(color: String = "#FFFFFF", radius: Int = 18, stroke: String = "#E3EAF4") = GradientDrawable().apply {
        setColor(Color.parseColor(color)); cornerRadius = dp(radius).toFloat(); setStroke(dp(1), Color.parseColor(stroke))
    }
    fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    fun row() = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    fun text(value: String, size: Float = 14f, bold: Boolean = false, color: Int = ink) = TextView(context).apply {
        text = value; textSize = size; setTextColor(color); if (bold) setTypeface(null, Typeface.BOLD)
        setLineSpacing(dp(2).toFloat(), 1.05f)
        layoutParams = LinearLayout.LayoutParams(-1, -2)
    }
    fun space(parent: LinearLayout, height: Int = 12) { parent.addView(View(context), LinearLayout.LayoutParams(1, dp(height))) }
    fun card(parent: LinearLayout, color: String = "#FFFFFF", padding: Int = 18): LinearLayout = column().also {
        it.background = background(color); it.setPadding(dp(padding), dp(padding), dp(padding), dp(padding))
        parent.addView(it, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
    }
    fun button(label: String, solid: Boolean = false, action: () -> Unit) = MaterialButton(context).apply {
        text = label; isAllCaps = false; textSize = 13f; minHeight = dp(48); insetTop = 0; insetBottom = 0
        cornerRadius = dp(14); elevation = 0f
        val states = arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf())
        backgroundTintList = ColorStateList(states, intArrayOf(Color.parseColor("#F0F3F8"), if (solid) blue else Color.parseColor("#EDF3FF")))
        setTextColor(ColorStateList(states, intArrayOf(Color.parseColor("#A5B1C3"), if (solid) Color.WHITE else blue)))
        iconTint = textColors
        setPadding(dp(12), 0, dp(12), 0); setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(-1, -2)
    }
    fun smallButton(label: String, action: () -> Unit) = button(label, false, action).apply { textSize = 11f; minWidth = 0; layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(5) } }

    fun link(label: String, action: () -> Unit) = button(label, false, action).apply {
        backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
        minHeight = dp(44); cornerRadius = dp(12)
        layoutParams = LinearLayout.LayoutParams(-2, dp(44))
    }

    fun iconButton(name: String, description: String, solid: Boolean = false, action: () -> Unit) = button("", solid, action).apply {
        contentDescription = description; icon = icon(name); iconSize = dp(22)
        iconTint = ColorStateList.valueOf(if (solid) Color.WHITE else ink)
        iconPadding = 0; iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
        minWidth = 0; setPadding(0, 0, 0, 0)
        if (!solid) backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
        layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
    }

    fun badge(label: String, color: Int = blue, fill: String = "#EDF3FF") = text(label, 11f, true, color).apply {
        background = background(fill, 8, fill); setPadding(dp(9), dp(5), dp(9), dp(5))
        layoutParams = LinearLayout.LayoutParams(-2, -2)
    }

    // Decorative audio motif, deliberately not presented as playback progress.
    fun waveform() = object : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = blue; strokeCap = Paint.Cap.ROUND; strokeWidth = dp(3).toFloat() }
        private val heights = floatArrayOf(.2f, .38f, .6f, .32f, .8f, .5f, 1f, .65f, .35f, .75f, .9f, .48f, .28f, .6f, .85f, .4f, .7f, .5f, .3f, .6f, .4f, .2f)
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            heights.forEachIndexed { index, value ->
                val x = dp(2) + index * (width - dp(4)).toFloat() / (heights.size - 1)
                val half = value * (height - dp(4)) / 2
                paint.alpha = if (index % 4 == 0) 95 else 180
                canvas.drawLine(x, height / 2f - half, x, height / 2f + half, paint)
            }
        }
    }

    fun icon(name: String): Drawable = object : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; style = Paint.Style.STROKE; strokeWidth = 1.8f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        private var tintColors: ColorStateList? = null
        override fun draw(canvas: Canvas) {
            val saved = canvas.save(); canvas.translate(bounds.left.toFloat(), bounds.top.toFloat()); canvas.scale(bounds.width() / 24f, bounds.height() / 24f)
            fun line(vararg points: Float) { val path = Path(); path.moveTo(points[0], points[1]); for (i in 2 until points.size step 2) path.lineTo(points[i], points[i + 1]); canvas.drawPath(path, paint) }
            when (name) {
                "back" -> { line(14f, 6f, 8f, 12f, 14f, 18f) }
                "close" -> { line(6f, 6f, 18f, 18f); line(18f, 6f, 6f, 18f) }
                "more" -> { paint.style = Paint.Style.FILL; for (x in listOf(5f, 12f, 19f)) canvas.drawCircle(x, 12f, 1.6f, paint) }
                "play" -> { paint.style = Paint.Style.FILL; val path = Path(); path.moveTo(9f, 5f); path.lineTo(19f, 12f); path.lineTo(9f, 19f); path.close(); canvas.drawPath(path, paint) }
                "pause" -> { paint.style = Paint.Style.FILL; canvas.drawRoundRect(7f, 5f, 10f, 19f, 1f, 1f, paint); canvas.drawRoundRect(14f, 5f, 17f, 19f, 1f, 1f, paint) }
                "check" -> line(5f, 12f, 10f, 17f, 19f, 7f)
                "arrow" -> { line(5f, 12f, 19f, 12f); line(13f, 6f, 19f, 12f, 13f, 18f) }
                "down" -> line(6f, 9f, 12f, 15f, 18f, 9f)
                "headphones" -> { canvas.drawArc(4f, 3f, 20f, 20f, 180f, 180f, false, paint); canvas.drawRoundRect(3f, 11f, 7f, 20f, 2f, 2f, paint); canvas.drawRoundRect(17f, 11f, 21f, 20f, 2f, 2f, paint) }
                "download" -> { line(12f, 3f, 12f, 15f); line(7f, 10f, 12f, 15f, 17f, 10f); line(4f, 16f, 4f, 21f, 20f, 21f, 20f, 16f) }
                "hint" -> { canvas.drawCircle(12f, 9f, 6f, paint); line(9f, 15f, 9f, 18f, 15f, 18f, 15f, 15f); line(10f, 21f, 14f, 21f) }
            }
            canvas.restoreToCount(saved)
        }
        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
        override fun setTint(tintColor: Int) { paint.color = tintColor; invalidateSelf() }
        override fun setTintList(tint: ColorStateList?) { tintColors = tint; onStateChange(state) }
        override fun isStateful() = tintColors?.isStateful == true
        override fun onStateChange(state: IntArray): Boolean {
            tintColors?.let { paint.color = it.getColorForState(state, it.defaultColor); invalidateSelf() }
            return true
        }
        @Deprecated("Deprecated in Android") override fun getOpacity() = PixelFormat.TRANSLUCENT
        override fun getIntrinsicWidth() = dp(24)
        override fun getIntrinsicHeight() = dp(24)
    }
}
