package com.danghung.elearning.notebook

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import androidx.appcompat.widget.PopupMenu
import com.danghung.elearning.databinding.ItemNotebookBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Compact cards wrap their metadata/actions instead of squeezing them on narrow screens. */
internal class NotebookItemView(private val context: Context) {
    fun bind(column: LinearLayout, item: NotebookItem, preview: String, onOpen: () -> Unit, onSave: () -> Unit, onDelete: () -> Unit = {}) {
        column.removeAllViews()
        val b = ItemNotebookBinding.inflate(LayoutInflater.from(context), column, true)
        b.notebookItemTitle.text = item.title
        b.notebookItemPreview.text = preview.replace(Regex("\\s+"), " ").trim()
        b.notebookItemDate.text = SimpleDateFormat("dd/MM · HH:mm", Locale.getDefault()).format(Date(item.time))
        val saved = item.version > 0 && !item.dirty && !item.conflict && item.pending == null
        val attention = item.conflict || item.pending != null
        b.notebookItemStatus.text = when {
            item.conflict -> "Cần kiểm tra"
            item.pending != null -> "Đang chờ lưu"
            saved -> "Đã lưu lên tài khoản"
            item.version == 0L -> "Trên máy"
            else -> "Đã sửa trên máy"
        }
        b.notebookItemStatus.setTextColor(Color.parseColor(when { attention -> "#946515"; saved -> "#087E75"; else -> "#68778E" }))
        b.notebookItemStatus.background = GradientDrawable().apply {
            setColor(Color.parseColor(when { attention -> "#FFF4DE"; saved -> "#E4F5F0"; else -> "#EEF2F8" }))
            cornerRadius = 10 * context.resources.displayMetrics.density
        }
        b.saveNotebookItem.visibility = if (saved || item.pending != null) View.GONE else View.VISIBLE
        b.saveNotebookItem.text = if (item.conflict) "Kiểm tra bản lưu" else "Lưu lên tài khoản"
        b.saveNotebookItem.setOnClickListener { onSave() }
        b.notebookItemMore.contentDescription = "Tùy chọn ${item.title}"
        b.notebookItemMore.setOnClickListener { anchor ->
            PopupMenu(context, anchor).apply {
                menu.add(if (item.type == "NOTE") "Mở ghi chú" else "Xem chi tiết")
                    .setOnMenuItemClickListener { onOpen(); true }
                if (!saved && item.pending == null) menu.add(if (item.conflict) "Kiểm tra bản lưu" else "Lưu lên tài khoản")
                    .setOnMenuItemClickListener { onSave(); true }
                menu.add("Xóa").setOnMenuItemClickListener { onDelete(); true }
                show()
            }
        }
        (column.parent as? View)?.apply {
            isClickable = true
            isFocusable = true
            setOnClickListener { onOpen() }
            contentDescription = "${item.title}. ${item.status}"
        }
    }
}
