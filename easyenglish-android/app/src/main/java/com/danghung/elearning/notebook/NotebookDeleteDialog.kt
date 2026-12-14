package com.danghung.elearning.notebook

import android.app.Dialog
import android.os.Bundle
import android.view.*
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import com.danghung.elearning.databinding.DialogNotebookDeleteBinding

class NotebookDeleteDialog : DialogFragment() {
    companion object {
        const val TAG = "notebook-delete"
        const val RESULT = "notebook-delete-confirmed"
        fun create(item: NotebookItem) = NotebookDeleteDialog().apply {
            arguments = bundleOf("itemId" to item.id, "title" to item.title, "type" to item.type,
                "account" to (item.version > 0 || item.pending != null))
        }
    }
    private var binding: DialogNotebookDeleteBinding? = null
    private var confirmed = false
    override fun onCreateDialog(state: Bundle?) = Dialog(requireContext(), com.google.android.material.R.style.Theme_MaterialComponents_Light_NoActionBar)
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        DialogNotebookDeleteBinding.inflate(inflater, container, false).also { binding = it }.root
    override fun onViewCreated(view: View, state: Bundle?) {
        val b = binding!!
        val args = requireArguments()
        b.deleteItemTitle.text = args.getString("title")
        val scope = if (args.getBoolean("account")) "Xóa trên máy và tài khoản. Thiết bị khác cập nhật khi tải lại dữ liệu. Nếu mất mạng, yêu cầu xóa sẽ chờ gửi lại."
            else "Mục này chỉ có trên máy và sẽ được xóa khỏi sổ tay."
        val extra = when (args.getString("type")) {
            "HIGHLIGHT" -> "\n\nCác đoạn tô của truyện này cũng sẽ được bỏ."
            "VOCABULARY" -> "\n\nTừ này cũng được bỏ khỏi Ôn từ. Tiến độ cũ được giữ nếu bạn lưu lại từ này."
            else -> ""
        }
        b.deleteItemMessage.text = scope + extra
        b.cancelNotebookDelete.setOnClickListener { dismiss() }
        b.confirmNotebookDelete.setOnClickListener {
            if (!confirmed) {
                confirmed = true
                b.confirmNotebookDelete.isEnabled = false
                parentFragmentManager.setFragmentResult(RESULT, bundleOf("itemId" to args.getString("itemId")))
                dismiss()
            }
        }
    }
    override fun onStart() { super.onStart(); binding?.root?.let { sizeNotebookCard(it) } }
    override fun onDestroyView() { binding = null; super.onDestroyView() }
}
