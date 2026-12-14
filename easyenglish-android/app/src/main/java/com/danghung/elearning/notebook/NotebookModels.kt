package com.danghung.elearning.notebook

/** content is versioned JSON. No review schedule or authentication secret belongs here. */
data class NotebookItem(
    val id: String,
    val type: String,
    val title: String,
    val content: String,
    val time: Long = System.currentTimeMillis(),
    val version: Long = 0,
    val savedContent: String? = null,
    val savedTitle: String? = null,
    val pending: NotebookUpload? = null,
    val conflict: Boolean = false,
    val deleted: Boolean = false,
    val deletePending: Boolean = false
) {
    val dirty get() = version == 0L || content != savedContent || title != savedTitle
    val status get() = when {
        conflict -> "Cần kiểm tra bản trên tài khoản"
        pending != null -> "Đang chờ lưu lên tài khoản"
        version == 0L -> "Chỉ trên máy"
        dirty -> "Có thay đổi trên máy"
        else -> "Đã lưu lên tài khoản"
    }
}
data class NotebookUpload(val id: String, val type: String, val title: String, val content: String, val version: Long)
data class NotebookRemote(val id: String, val type: String, val title: String, val content: String, val time: String, val version: Long, val deleted: Boolean = false)
data class NoteContent(val schemaVersion: Int = 1, val text: String)
data class VocabularyContent(val schemaVersion: Int = 1, val term: String, val meaning: String, val example: String = "", val explanation: String = "")
data class HighlightContent(val schemaVersion: Int = 1, val storyId: Long, val storyTitle: String, val ranges: List<com.danghung.elearning.learning.ReaderInkRange>)

object NotebookMerge {
    fun acknowledge(local: NotebookItem, sent: NotebookUpload, remote: NotebookRemote): NotebookItem =
        if (local.deleted) local.copy(version = remote.version, pending = null, deletePending = true)
        else local.copy(version = remote.version, savedContent = sent.content, savedTitle = sent.title,
            pending = if (local.pending == sent) null else local.pending?.copy(version = remote.version), conflict = false)

    fun canDownload(local: NotebookItem?, remote: NotebookRemote): Boolean {
        if (local == null) return true
        if (local.deleted) return !local.deletePending && remote.version > local.version
        return remote.version >= local.version && ((!local.dirty && local.pending == null) ||
            (local.content == remote.content && local.title == remote.title))
    }
}
