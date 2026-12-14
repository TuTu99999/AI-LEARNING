package com.danghung.elearning.conversation

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import com.danghung.elearning.R
import com.google.android.material.button.MaterialButton

/** Small view factory shared by the catalog, task sheet and transcript. */
internal class ConversationViews(val context: Context) {
    val blue = Color.rgb(40, 97, 239)
    val ink = Color.rgb(29, 41, 61)
    val muted = Color.rgb(104, 119, 142)

    fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()

    fun surface(color: String = "#FFFFFF", radius: Int = 18, border: Boolean = true) =
        GradientDrawable().apply {
            setColor(Color.parseColor(color))
            cornerRadius = dp(radius).toFloat()
            if (border) setStroke(dp(1), Color.rgb(225, 231, 242))
        }

    fun label(value: String, size: Float = 14f, bold: Boolean = false, color: Int = ink) =
        TextView(context).apply {
            text = value
            textSize = size
            setTextColor(color)
            setLineSpacing(dp(3).toFloat(), 1f)
            if (bold) setTypeface(null, Typeface.BOLD)
        }

    fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    fun row() = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    fun card(parent: LinearLayout, color: String = "#FFFFFF"): LinearLayout = column().apply {
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = surface(color)
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) }
        parent.addView(this)
    }

    fun button(value: String, solid: Boolean = false, action: () -> Unit) =
        MaterialButton(context, null, if (solid) com.google.android.material.R.attr.materialButtonStyle
        else androidx.appcompat.R.attr.borderlessButtonStyle).apply {
            text = value
            textSize = 13f
            isAllCaps = false
            maxLines = 3
            minHeight = dp(48)
            cornerRadius = dp(16)
            insetTop = 0
            insetBottom = 0
            if (solid) {
                backgroundTintList = ColorStateList.valueOf(blue)
                setTextColor(Color.WHITE)
            } else setTextColor(blue)
            setOnClickListener { action() }
        }

    fun icon(@DrawableRes drawable: Int, size: Int = 24, tint: Int = blue) = ImageView(context).apply {
        setImageResource(drawable)
        imageTintList = ColorStateList.valueOf(tint)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
    }

    fun replay(action: () -> Unit) = button("") { action() }.apply {
        icon = ContextCompat.getDrawable(context, R.drawable.ic_conversation_replay)
        iconTint = ColorStateList.valueOf(blue)
        iconSize = dp(22)
        iconPadding = 0
        setPadding(dp(12), 0, dp(12), 0)
        minWidth = dp(48)
        contentDescription = "Nghe lại"
        layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
    }


    fun bubble(
        parent: LinearLayout,
        text: String,
        bot: Boolean,
        title: String,
        captions: Boolean,
        onReplay: () -> Unit
    ) {
        val bubble = card(parent, if (bot) "#FFFFFF" else "#E5EDFF")
        bubble.layoutParams = (bubble.layoutParams as LinearLayout.LayoutParams).apply {
            if (bot) rightMargin = dp(16) else leftMargin = dp(44)
        }
        val header = row()
        header.addView(label(title, 11f, true, if (bot) Color.rgb(8, 126, 117) else blue).apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        if (bot) header.addView(replay(onReplay))
        bubble.addView(header)
        bubble.addView(label(if (captions || !bot) text else "Phụ đề đang tắt",
            if (captions || !bot) 16f else 13f, color = if (captions || !bot) ink else muted).apply {
            setPadding(0, dp(4), 0, dp(2))
        })
    }

    fun section(parent: LinearLayout, value: String) {
        parent.addView(label(value, 17f, true).apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(8)
                bottomMargin = dp(12)
            }
        })
    }

    fun scenarioIcon(id: String): Int = when (id) {
        "cafe" -> R.drawable.ic_conversation_coffee
        "directions" -> R.drawable.ic_conversation_map
        "hotel" -> R.drawable.ic_conversation_hotel
        "shopping" -> R.drawable.ic_conversation_shopping
        else -> R.drawable.ic_conversation_briefcase
    }

    fun iconTile(id: String): ImageView = icon(scenarioIcon(id), 44).apply {
        val colors = when (id) {
            "cafe" -> "#FFF3E5" to "#AC743E"
            "directions" -> "#E4F7F0" to "#168D7D"
            "hotel" -> "#E9F3FF" to "#357BCE"
            "shopping" -> "#FFEDF3" to "#CF6088"
            else -> "#EDF0FF" to "#526CC0"
        }
        background = surface(colors.first, 13, false)
        imageTintList = ColorStateList.valueOf(Color.parseColor(colors.second))
        setPadding(dp(10), dp(10), dp(10), dp(10))
    }
}

internal fun levelName(value: String) = when (value) {
    "EASY" -> "Dễ"
    "MEDIUM" -> "Vừa"
    "HARD" -> "Khó"
    else -> value
}
