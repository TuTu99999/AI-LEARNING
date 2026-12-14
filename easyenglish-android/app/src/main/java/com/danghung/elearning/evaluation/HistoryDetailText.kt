package com.danghung.elearning.evaluation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.TextView

/** Android 14's selectable DynamicLayout can clip justified feedback. Keep display static. */
object HistoryDetailText {
    fun enableCopy(view: TextView) {
        view.setTextIsSelectable(false)
        view.setText(view.text, TextView.BufferType.NORMAL)
        view.setOnCreateContextMenuListener { menu, _, _ ->
            menu.add(android.R.string.copy).setOnMenuItemClickListener {
                val clipboard = view.context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Feedback", view.text.toString()))
                true
            }
        }
    }
}
