package com.danghung.elearning.notebook

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentDialog
import androidx.activity.OnBackPressedCallback
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.danghung.elearning.databinding.DialogNotebookEditorBinding
import com.danghung.elearning.learning.ReviewReminder
import com.google.gson.Gson
import kotlinx.coroutines.*

/** The draft autosaves locally. Uploads are queued only by an explicit cloud action. */
class NotebookEditorDialog : DialogFragment() {
    companion object {
        const val TAG = "notebook-editor"
        const val CONFLICT_RESULT = "notebook-editor-conflict"
        fun create(owner: String, id: String, title: String, text: String) = NotebookEditorDialog().apply {
            arguments = bundleOf("owner" to owner, "id" to id, "title" to title, "text" to text)
        }
    }
    private data class Draft(val title: String, val text: String)
    private val owner get() = requireArguments().getString("owner").orEmpty()
    private val noteId get() = requireArguments().getString("id").orEmpty()
    private var binding: DialogNotebookEditorBinding? = null
    private var draft = Draft("", "")
    private var stored = draft
    private var queued: Draft? = null
    private var item: NotebookItem? = null
    private var write: Job? = null
    private var writeRevision = 0
    private var completedRevision = 0
    private var saveError: String? = null
    private var ready = false
    private var closing = false
    private var cloudBusy = false
    private var applyingStoredText = false
    private val handler = Handler(Looper.getMainLooper())
    private val autosave = Runnable { persist() }

    override fun onCreateDialog(savedInstanceState: Bundle?) = ComponentDialog(requireContext(),
        com.google.android.material.R.style.Theme_MaterialComponents_Light_NoActionBar).apply {
        onBackPressedDispatcher.addCallback(this@NotebookEditorDialog, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { closeEditor() }
        })
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        DialogNotebookEditorBinding.inflate(inflater, container, false).also { binding = it }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = binding!!
        stored = Draft(requireArguments().getString("title").orEmpty(), requireArguments().getString("text").orEmpty())
        draft = Draft(savedInstanceState?.getString("draft_title") ?: stored.title,
            savedInstanceState?.getString("draft_text") ?: stored.text)
        b.notebookEditorTitle.setText(draft.title)
        b.notebookEditorContent.setText(draft.text)
        ready = true
        ViewCompat.setOnApplyWindowInsetsListener(b.root) { root, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            b.notebookEditorCloudPanel.visibility = if (ime.bottom > 0) View.GONE else View.VISIBLE
            root.setPadding(dp(20) + bars.left, dp(8) + bars.top, dp(20) + bars.right,
                dp(12) + maxOf(bars.bottom, ime.bottom))
            insets
        }
        fun changed() {
            if (applyingStoredText) return
            draft = Draft(b.notebookEditorTitle.text.toString(), b.notebookEditorContent.text.toString())
            saveError = null
            handler.removeCallbacks(autosave)
            handler.postDelayed(autosave, 350)
            render()
        }
        b.notebookEditorTitle.doAfterTextChanged { changed() }
        b.notebookEditorContent.doAfterTextChanged { changed() }
        b.backNotebookEditor.setOnClickListener { closeEditor() }
        b.doneNotebookEditor.setOnClickListener { closeEditor() }
        b.saveNotebookEditorCloud.setOnClickListener { saveToAccount() }
        b.notebookEditorStatus.setOnClickListener { if (saveError != null) persist() }
        viewLifecycleOwner.lifecycleScope.launch {
            var firstRead = savedInstanceState == null
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (isActive) {
                    if (!currentOwner()) { dismiss(); break }
                    item = NotebookStore.get(owner, noteId)
                    if (firstRead && draft == stored && write?.isActive != true) {
                        item?.let { saved ->
                            val body = runCatching { Gson().fromJson(saved.content, NoteContent::class.java).text }.getOrDefault("")
                            stored = Draft(saved.title, body)
                            draft = stored
                            applyingStoredText = true
                            b.notebookEditorTitle.setText(stored.title)
                            b.notebookEditorContent.setText(stored.text)
                            applyingStoredText = false
                        }
                    }
                    firstRead = false
                    render()
                    delay(2000)
                }
            }
        }
        if (draft != stored) handler.post(autosave)
        render()
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.apply {
            setLayout(-1, -1)
            addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            WindowCompat.setDecorFitsSystemWindows(this, false)
            WindowCompat.getInsetsController(this, binding!!.root).apply {
                isAppearanceLightStatusBars = true
                isAppearanceLightNavigationBars = true
            }
        }
        binding?.root?.let { ViewCompat.requestApplyInsets(it) }
    }

    private fun currentOwner() = owner.isNotBlank() && owner == ReviewReminder.currentIdentity()

    /** Store's serial scope survives closing/rotation, so a queued final edit is not cancelled. */
    private fun persist(): Job? {
        handler.removeCallbacks(autosave)
        if (!ready || !currentOwner()) return null
        if (queued == draft && write?.isActive == true) return write
        if (stored == draft && write?.isActive != true) return null
        val snapshot = draft
        val revision = ++writeRevision
        queued = snapshot
        saveError = null
        write = NotebookStore.scope.launch {
            try {
                if (!currentOwner()) return@launch
                NotebookStore.note(owner, noteId, snapshot.title, snapshot.text)
                val saved = NotebookStore.get(owner, noteId)
                withContext(Dispatchers.Main) {
                    if (revision >= completedRevision) {
                        completedRevision = revision
                        stored = snapshot
                        item = saved
                        saveError = null
                        render()
                    }
                }
            } catch (error: CancellationException) { throw error }
            catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    if (revision == writeRevision) {
                        saveError = "Chưa lưu được. Chạm để thử lại."
                        render()
                    }
                }
            }
        }
        render()
        return write
    }

    private fun closeEditor() {
        if (closing || cloudBusy) return
        closing = true
        binding?.notebookEditorTitle?.isEnabled = false
        binding?.notebookEditorContent?.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch {
            persist()?.join()
            if (saveError == null) {
                binding?.let { b ->
                    (requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                        .hideSoftInputFromWindow(b.root.windowToken, 0)
                }
                dismiss()
            } else {
                closing = false
                binding?.notebookEditorTitle?.isEnabled = true
                binding?.notebookEditorContent?.isEnabled = true
                render()
            }
        }
    }

    private fun saveToAccount() {
        if (cloudBusy || closing) return
        cloudBusy = true
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                persist()?.join()
                check(saveError == null) { "Chưa lưu được trên máy. Hãy thử lại." }
                if (!currentOwner()) return@launch
                val saved = NotebookStore.get(owner, noteId) ?: error("Hãy viết ghi chú trước khi lưu lên tài khoản.")
                if (saved.conflict) {
                    parentFragmentManager.setFragmentResult(CONFLICT_RESULT, bundleOf("id" to noteId))
                    cloudBusy = false
                    closeEditor()
                } else {
                    NotebookStore.queue(owner, noteId)
                    item = NotebookStore.get(owner, noteId)
                }
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) {
                context?.let { android.widget.Toast.makeText(it, error.message ?: "Chưa lưu được lên tài khoản.", android.widget.Toast.LENGTH_LONG).show() }
            } finally { cloudBusy = false; render() }
        }
        render()
    }

    private fun render() {
        val b = binding ?: return
        b.notebookEditorStatus.text = saveError ?: when {
            draft != stored -> "Đang lưu trên máy…"
            item == null && draft.title.isBlank() && draft.text.isBlank() -> "Ghi chú mới"
            else -> "Đã lưu trên máy"
        }
        b.notebookEditorStatus.setTextColor(android.graphics.Color.parseColor(if (saveError == null) "#68778E" else "#C73B3B"))
        val row = item
        b.notebookEditorCloudStatus.text = if (row != null && !row.dirty && draft != stored) "Có thay đổi trên máy" else row?.status ?: "Chỉ lưu trên máy"
        b.saveNotebookEditorCloud.text = when {
            row?.conflict == true -> "Kiểm tra bản lưu"
            cloudBusy || row?.pending != null -> "Đang chờ lưu"
            row != null && !row.dirty && draft == stored -> "Đã lưu"
            else -> "Lưu lên tài khoản"
        }
        b.saveNotebookEditorCloud.isEnabled = !closing && !cloudBusy && row?.pending == null &&
            (row?.conflict == true || row?.dirty == true || draft != stored)
        b.saveNotebookEditorCloud.alpha = if (b.saveNotebookEditorCloud.isEnabled) 1f else .5f
        b.doneNotebookEditor.isEnabled = !closing && !cloudBusy
        b.backNotebookEditor.isEnabled = !closing && !cloudBusy
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("draft_title", draft.title)
        outState.putString("draft_text", draft.text)
        super.onSaveInstanceState(outState)
    }
    override fun onPause() { persist(); super.onPause() }
    override fun onDestroyView() {
        persist()
        handler.removeCallbacks(autosave)
        binding = null
        super.onDestroyView()
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
