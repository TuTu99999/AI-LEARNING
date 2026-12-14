package com.danghung.elearning.learning

import android.graphics.Color
import android.text.SpannableString
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.widget.TextView
import com.danghung.elearning.view.widget.InkTextView

/** Connects paragraph widgets to the shared full-story offsets used by storage and the API. */
class ReaderTextController(
    private val onLookup: (Int, Int) -> Boolean,
    private val onPreview: (ReaderInkRange?) -> Unit,
    private val onCommit: (ReaderInkRange) -> Unit
) {
    private data class Block(val view: InkTextView, val section: StoryTextSection)
    private val blocks = mutableListOf<Block>()
    private var selection: ActionMode? = null

    fun bind(view: InkTextView, section: StoryTextSection) {
        blocks.add(Block(view, section))
        view.text = section.text
        view.onInkPreview = { onPreview(it?.let(section::global)) }
        view.onInkCommit = { onCommit(section.global(it)) }
        view.onWordTap = { offset ->
            ReaderInk.wordAt(section.text, offset)?.let {
                finishSelection()
                onLookup(section.start+it.start, section.start+it.end)
            } ?: false
        }
        view.customSelectionActionModeCallback = object : ActionMode.Callback {
            override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
                if (view.inkEnabled) return false
                selection = mode
                menu.add(0, LOOKUP_ACTION, 0, "Tra nghĩa")
                return true
            }
            override fun onPrepareActionMode(mode: ActionMode, menu: Menu) = true
            override fun onDestroyActionMode(mode: ActionMode) { if (selection == mode) selection = null }
            override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                if (item.itemId != LOOKUP_ACTION || view.inkEnabled) return false
                var start = minOf(view.selectionStart, view.selectionEnd)
                var end = maxOf(view.selectionStart, view.selectionEnd)
                if (start < 0 || end > section.text.length) return true
                while (start < end && section.text[start].isWhitespace()) start++
                while (end > start && section.text[end-1].isWhitespace()) end--
                if (onLookup(section.start+start, section.start+end)) mode.finish()
                return true
            }
        }
    }

    fun setInkEnabled(enabled: Boolean) { blocks.forEach { it.view.inkEnabled = enabled } }
    fun finishSelection() { selection?.finish(); selection = null }

    fun paint(ranges: List<ReaderInkRange>) {
        blocks.forEach { (view, section) ->
            val text = SpannableString(section.text)
            ranges.mapNotNull(section::localOverlap).forEach { local ->
                text.setSpan(BackgroundColorSpan(Color.rgb(255, 241, 118)), local.start, local.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            view.setText(text, TextView.BufferType.SPANNABLE)
            if (!view.inkEnabled) {
                view.setTextIsSelectable(true)
                view.isClickable = true
                view.isLongClickable = true
            }
        }
    }

    fun clear() {
        finishSelection()
        blocks.forEach { (view) ->
            view.onInkPreview = null
            view.onInkCommit = null
            view.onWordTap = null
            view.customSelectionActionModeCallback = null
        }
        blocks.clear()
    }

    private companion object { const val LOOKUP_ACTION = 901 }
}
