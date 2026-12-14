package com.danghung.elearning.notebook

import android.app.Dialog
import android.graphics.Color
import android.os.Bundle
import android.view.*
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.core.widget.doAfterTextChanged
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.danghung.elearning.CommonUtils
import com.danghung.elearning.api.ApiClient
import com.danghung.elearning.databinding.DialogNotebookBinding
import com.danghung.elearning.learning.ReviewReminder
import com.danghung.elearning.viewmodel.LoginVM
import com.google.android.material.card.MaterialCardView
import com.google.android.material.tabs.TabLayout
import com.google.gson.Gson
import kotlinx.coroutines.*
import java.util.*

class NotebookDialog : DialogFragment() {
    private var binding: DialogNotebookBinding? = null
    private val owner = ReviewReminder.currentIdentity()
    private var selected = "NOTE"
    private var busy = false
    private val adapter = ItemsAdapter()
    private val gson = Gson()
    private var refreshRevision = 0
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        selected = (state?.getString("selected_type") ?: arguments?.getString("initial_type"))
            ?.takeIf { it in listOf("NOTE", "HIGHLIGHT", "VOCABULARY") } ?: "NOTE"
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("selected_type", selected)
        super.onSaveInstanceState(outState)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog = Dialog(requireContext(), com.google.android.material.R.style.Theme_MaterialComponents_Light_NoActionBar)
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        DialogNotebookBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = binding ?: return
        childFragmentManager.setFragmentResultListener(NotebookEditorDialog.CONFLICT_RESULT, viewLifecycleOwner) { _, result ->
            result.getString("id")?.let { download(it) }
        }
        childFragmentManager.setFragmentResultListener(NotebookDeleteDialog.RESULT, viewLifecycleOwner) { _, result ->
            result.getString("itemId")?.let { id ->
                viewLifecycleOwner.lifecycleScope.launch {
                    if (owner != ReviewReminder.currentIdentity()) return@launch
                    try {
                        val queued = NotebookStore.delete(owner, id)
                        toast(if (queued) "Đã xóa trên máy. Có mạng sẽ xóa bản trên tài khoản." else "Đã xóa khỏi sổ tay.")
                        refresh()
                    } catch (_: Exception) { toast("Chưa xóa được. Hãy thử lại.") }
                }
            }
        }
        ViewCompat.setOnApplyWindowInsetsListener(b.root) { root, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            root.setPadding(dp(20) + bars.left, dp(12) + bars.top, dp(20) + bars.right, dp(12) + maxOf(bars.bottom, ime.bottom))
            insets
        }
        b.closeNotebook.setOnClickListener { dismiss() }
        b.notebookItems.layoutManager = LinearLayoutManager(context)
        b.notebookItems.adapter = adapter
        listOf("Ghi chú", "Highlight", "Từ vựng").forEach { b.notebookTabs.addTab(b.notebookTabs.newTab().setText(it)) }
        (b.notebookTabs.getChildAt(0) as? LinearLayout)?.apply {
            showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
            dividerDrawable = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.parseColor("#D6DEEC"))
                setSize(dp(1), dp(1))
            }
        }
        b.notebookTabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) { selected = listOf("NOTE", "HIGHLIGHT", "VOCABULARY")[tab.position]; refresh() }
            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })
        b.addNotebookNote.setOnClickListener { edit(null) }
        b.downloadNotebook.setOnClickListener { download() }
        b.searchNotebook.doAfterTextChanged { refresh() }
        b.notebookTabs.getTabAt(listOf("NOTE", "HIGHLIGHT", "VOCABULARY").indexOf(selected))?.select()
        viewLifecycleOwner.lifecycleScope.launch {
            NotebookSyncWorker.enqueue(requireContext(), owner)
            try { NotebookStore.syncVocabulary(owner); refresh() } catch (_: java.io.IOException) { /* Keep encrypted local words available offline. */ }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (isActive) { refresh(); delay(2000) }
            }
        }
    }
    override fun onStart() {
        super.onStart()
        dialog?.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        dialog?.window?.let {
            WindowCompat.setDecorFitsSystemWindows(it, false)
            WindowCompat.getInsetsController(it, binding!!.root).apply {
                isAppearanceLightStatusBars = true
                isAppearanceLightNavigationBars = true
            }
        }
        binding?.root?.let { ViewCompat.requestApplyInsets(it) }
    }
    private fun refresh() {
        val revision = ++refreshRevision
        viewLifecycleOwner.lifecycleScope.launch {
            if (owner.isBlank() || owner != ReviewReminder.currentIdentity()) { dismiss(); return@launch }
            try {
                val query = binding?.searchNotebook?.text?.toString()?.trim().orEmpty()
                val items = NotebookStore.list(owner).filter { it.type == selected && visibleItem(it) &&
                    (query.isEmpty() || it.title.contains(query, ignoreCase = true) || preview(it).contains(query, ignoreCase = true)) }
                if (binding == null || revision != refreshRevision) return@launch
                adapter.submit(items)
                binding?.addNotebookNote?.visibility = if (selected == "NOTE") View.VISIBLE else View.GONE
                if (!busy) binding?.notebookMessage?.text = if (items.isEmpty() && query.isNotEmpty()) "Không có mục phù hợp. Thử từ khóa khác nhé." else if (items.isEmpty()) when (selected) {
                    "NOTE" -> "Chưa có ghi chú. Tạo một mục để bắt đầu."
                    "HIGHLIGHT" -> "Dùng bút tô trong truyện để lưu đoạn bạn thích."
                    else -> "Tra nghĩa trong truyện rồi chọn Lưu để ôn."
                } else "${items.size} ${if (selected == "NOTE") "ghi chú" else if (selected == "HIGHLIGHT") "truyện đã tô" else "từ đã lưu"}"
            } catch (_: Exception) { binding?.notebookMessage?.text = "Chưa mở được sổ tay. Hãy thử lại." }
        }
    }
    private fun edit(item: NotebookItem?) {
        if (childFragmentManager.isStateSaved || childFragmentManager.findFragmentByTag(NotebookEditorDialog.TAG) != null) return
        val body = item?.let { runCatching { gson.fromJson(it.content, NoteContent::class.java).text }.getOrDefault("") }.orEmpty()
        NotebookEditorDialog.create(owner, item?.id ?: UUID.randomUUID().toString(), item?.title.orEmpty(), body)
            .showNow(childFragmentManager, NotebookEditorDialog.TAG)
    }
    private fun refreshIfAttached() { if (view != null) refresh() }
    private fun save(item: NotebookItem) {
        if (item.conflict) { download(item.id); return }
        viewLifecycleOwner.lifecycleScope.launch {
            try { NotebookStore.queue(owner, item.id); toast("Đã ghi nhận. Có mạng sẽ lưu lên tài khoản."); refresh() }
            catch (error: Exception) { toast(error.message ?: "Chưa lưu được. Hãy thử lại.") }
        }
    }
    private fun delete(item: NotebookItem) {
        if (!childFragmentManager.isStateSaved && childFragmentManager.findFragmentByTag(NotebookDeleteDialog.TAG) == null) {
            NotebookDeleteDialog.create(item).showNow(childFragmentManager, NotebookDeleteDialog.TAG)
        }
    }
    private fun download(resolveId: String? = null) {
        if (busy) return
        busy = true
        binding?.downloadNotebook?.isEnabled = false
        binding?.notebookMessage?.text = "Đang tải dữ liệu…"
        val token = CommonUtils.getInstance().getPref(LoginVM.KEY_TOKEN).orEmpty()
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = withContext(Dispatchers.IO) { ApiClient.retrofit.create(NotebookApi::class.java).download("Bearer $token").execute() }
                check(response.isSuccessful && response.body()?.result != null) { "Chưa tải được. Kiểm tra mạng hoặc đăng nhập lại." }
                if (owner != ReviewReminder.currentIdentity()) return@launch
                val items = response.body()!!.result!!
                if (resolveId != null) {
                    val remote = items.firstOrNull { it.id == resolveId } ?: error("Mục này chưa có trên tài khoản.")
                    AlertDialog.Builder(requireContext()).setTitle("Có hai phiên bản")
                        .setMessage("Bản trên máy được giữ nguyên. Bạn muốn dùng bản trên tài khoản thay thế mục này?")
                        .setNegativeButton("Giữ bản trên máy") { _, _ ->
                            viewLifecycleOwner.lifecycleScope.launch {
                                NotebookStore.keepLocal(owner, remote)
                                toast("Đã giữ bản trên máy. Bấm Lưu lên tài khoản nếu muốn cập nhật.")
                                refresh()
                            }
                        }
                        .setPositiveButton("Dùng bản tài khoản") { _, _ ->
                            viewLifecycleOwner.lifecycleScope.launch { NotebookStore.download(owner, listOf(remote), resolveId); refresh() }
                        }.show()
                } else {
                    val skipped = NotebookStore.download(owner, items)
                    toast(if (skipped == 0) "Đã tải dữ liệu. Tiến độ ôn không bị thay đổi." else "Đã tải. Giữ $skipped mục có thay đổi trên máy.")
                }
            } catch (error: Exception) { toast(error.message ?: "Chưa tải được dữ liệu.") }
            finally { busy = false; binding?.downloadNotebook?.isEnabled = true; refreshIfAttached() }
        }
    }
    private fun preview(item: NotebookItem): String = try {
        when (item.type) {
            "NOTE" -> gson.fromJson(item.content, NoteContent::class.java).text
            "VOCABULARY" -> gson.fromJson(item.content, VocabularyContent::class.java).let { "${it.meaning}\n${it.example}" }.trim()
            else -> gson.fromJson(item.content, HighlightContent::class.java).ranges.joinToString("\n\n") { it.selectedText }
                .ifBlank { "Đã xóa các đoạn tô vàng. Bấm Lưu lên tài khoản để cập nhật." }
        }
    } catch (_: Exception) { "Không đọc được nội dung mục này." }
    private fun visibleItem(item: NotebookItem): Boolean = item.type != "HIGHLIGHT" ||
        runCatching { gson.fromJson(item.content, HighlightContent::class.java).ranges.isNotEmpty() ||
            (item.version > 0 && item.dirty) || item.pending != null }.getOrDefault(true)
    private fun toast(message: String) { context?.let { Toast.makeText(it, message, Toast.LENGTH_LONG).show() } }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private inner class ItemsAdapter : RecyclerView.Adapter<ItemsAdapter.Holder>() {
        private var items = emptyList<NotebookItem>()
        fun submit(value: List<NotebookItem>) { if (items != value) { items = value; notifyDataSetChanged() } }
        inner class Holder(val card: MaterialCardView, val column: LinearLayout) : RecyclerView.ViewHolder(card)
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val column = LinearLayout(parent.context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(8)) }
            val card = MaterialCardView(parent.context).apply {
                radius = dp(12).toFloat(); cardElevation = 0f; strokeWidth = dp(1); strokeColor = Color.parseColor("#CAD3E1"); setCardBackgroundColor(Color.WHITE)
                layoutParams = RecyclerView.LayoutParams(-1, -2).apply { bottomMargin = dp(12) }; addView(column)
            }
            return Holder(card, column)
        }
        override fun onBindViewHolder(holder: Holder, position: Int) {
            val item = items[position]
            NotebookItemView(holder.column.context).bind(holder.column, item, preview(item),
                onOpen = {
                    if (item.type == "NOTE") edit(item)
                    else if (!childFragmentManager.isStateSaved && childFragmentManager.findFragmentByTag(NotebookDetailDialog.TAG) == null) {
                        NotebookDetailDialog.create(item).showNow(childFragmentManager, NotebookDetailDialog.TAG)
                    }
                },
                onSave = { save(item) }, onDelete = { delete(item) })
        }
        override fun getItemCount() = items.size
    }
    override fun onDestroyView() { binding?.notebookItems?.adapter = null; binding = null; super.onDestroyView() }
}
