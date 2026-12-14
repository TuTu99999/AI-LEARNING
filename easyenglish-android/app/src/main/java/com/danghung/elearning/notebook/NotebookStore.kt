package com.danghung.elearning.notebook

import androidx.room.withTransaction
import com.danghung.elearning.App
import com.danghung.elearning.learning.*
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.danghung.elearning.api.res.HighlightRes
import com.danghung.elearning.api.res.StoryReadingRes
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import java.util.concurrent.Executors

/** All writes are serialized; an HTTP acknowledgment cannot discard a newer local edit. */
object NotebookStore {
    private const val KIND = "PERSONAL_NOTEBOOK"
    private val mutex = Mutex()
    private val gson = Gson()
    private val vocabularySync = Mutex()
    private val dispatcher = Executors.newSingleThreadExecutor { Thread(it, "notebook-store").apply { isDaemon = true } }.asCoroutineDispatcher()
    val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private fun db() = LearningCache.database()
    private fun read(owner: String, id: String): NotebookItem? = db().cache().get(owner, KIND, id)?.let { gson.fromJson(it.payload, NotebookItem::class.java) }
    private fun put(owner: String, item: NotebookItem) {
        require(owner.isNotBlank())
        db().cache().put(LearningCacheEntry(owner, KIND, item.id, gson.toJson(item), item.time))
    }
    suspend fun list(owner: String, includeDeleted: Boolean = false): List<NotebookItem> = withContext(Dispatchers.IO) {
        mutex.withLock {
            importExisting(owner)
            db().cache().list(owner, KIND).map { gson.fromJson(it.payload, NotebookItem::class.java) }.map { item ->
                if (item.type == "VOCABULARY" && !item.id.startsWith("vocab-card:") && !item.deleted && item.pending == null) {
                    item.copy(pending = NotebookUpload(item.id, item.type, item.title, item.content, item.version)).also { put(owner, it) }
                } else item
            }
                .filter { includeDeleted || !it.deleted }
        }
    }
    suspend fun get(owner: String, id: String): NotebookItem? = withContext(Dispatchers.IO) {
        mutex.withLock { read(owner, id) }
    }
    private fun vocabularyId(term: String) = "vocab:" + UUID.nameUUIDFromBytes(term.trim().lowercase(java.util.Locale.ROOT).toByteArray(Charsets.UTF_8))
    private fun importExisting(owner: String) {
        if (owner.isBlank()) return
        for (entry in db().cache().list(owner, "READER_INK")) {
            try {
                val id = "highlight:${entry.itemId}"
                val old = read(owner, id)
                if (old?.deleted == true) continue
                if (old != null && entry.updatedAt <= old.time) continue
                val ranges = gson.fromJson<List<ReaderInkRange>>(entry.payload, object : TypeToken<List<ReaderInkRange>>() {}.type)
                if (ranges.isEmpty() && old == null) continue
                val story = db().cache().get(owner, "LEARNING_STORY", entry.itemId)?.let { gson.fromJson(it.payload, StoryReadingRes::class.java) }
                val title = (story?.story?.title ?: old?.title ?: "Truyện #${entry.itemId}").take(200)
                val content = gson.toJson(HighlightContent(storyId = entry.itemId.toLong(), storyTitle = title, ranges = ranges))
                if (old == null || old.content != content || old.title != title) {
                    put(owner, (old ?: NotebookItem(id, "HIGHLIGHT", title, content)).copy(title = title, content = content, time = entry.updatedAt))
                }
            } catch (error: Exception) {
                android.util.Log.w("NotebookStore", "Skipped an unreadable legacy highlight entry", error)
            }
        }
        for (entry in db().cache().list(owner, "LEARNING_HIGHLIGHTS")) {
            val marks = gson.fromJson<List<HighlightRes>>(entry.payload, object : TypeToken<List<HighlightRes>>() {}.type)
            for (mark in marks.filter { it.savedForReview }) {
                val id = vocabularyId(mark.selectedText)
                if (read(owner, id) == null) put(owner, NotebookItem(id, "VOCABULARY", mark.selectedText,
                    gson.toJson(VocabularyContent(term = mark.selectedText, meaning = mark.meaning, explanation = mark.explanation.orEmpty())), entry.updatedAt))
            }
        }
    }
    suspend fun note(owner: String, id: String, title: String, text: String) = withContext(dispatcher) {
        mutex.withLock {
            val old = read(owner, id)
            check(old?.deleted != true) { "Ghi chú này đã được xóa." }
            put(owner, (old ?: NotebookItem(id, "NOTE", "", "")).copy(title = title.take(200).ifBlank { "Ghi chú mới" },
                content = gson.toJson(NoteContent(text = text.take(25000))), time = System.currentTimeMillis()))
        }
    }
    suspend fun vocabulary(owner: String, term: String, meaning: String, example: String = "", explanation: String = "") = withContext(Dispatchers.IO) {
        mutex.withLock {
            val existing = db().cache().list(owner, KIND).map { gson.fromJson(it.payload, NotebookItem::class.java) }
                .firstOrNull { it.type == "VOCABULARY" && !it.deleted && it.id.startsWith("vocab-card:") && normalized(it.title) == normalized(term) }
            if (existing != null) return@withLock
            val id = vocabularyId(term)
            val old = read(owner, id)
            put(owner, (old ?: NotebookItem(id, "VOCABULARY", term.take(200), "")).copy(
                    content = gson.toJson(VocabularyContent(term = term, meaning = meaning, example = example, explanation = explanation)), time = System.currentTimeMillis(),
                    deleted = false, deletePending = false, pending = if (old?.deleted == true) null else old?.pending))
        }
        NotebookSyncWorker.enqueue(App.instance, owner)
    }
    suspend fun highlight(owner: String, storyId: Long, title: String, ranges: List<ReaderInkRange>) = withContext(dispatcher) {
        mutex.withLock {
            db().withTransaction {
                val id = "highlight:$storyId"
                val old = read(owner, id)
                val content = gson.toJson(HighlightContent(storyId = storyId, storyTitle = title.take(200), ranges = ranges))
                val time = System.currentTimeMillis()
                db().cache().put(LearningCacheEntry(owner, "READER_INK", storyId.toString(), gson.toJson(ranges), time))
                if (old == null || old.deleted || old.content != content || old.title != title.take(200)) {
                    put(owner, (old ?: NotebookItem(id, "HIGHLIGHT", title.take(200), "")).copy(title = title.take(200), content = content, time = time,
                        deleted = false, deletePending = false, pending = if (old?.deleted == true) null else old?.pending))
                }
            }
        }
    }
    suspend fun queue(owner: String, id: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val item = read(owner, id) ?: return@withLock
            check(!item.deleted) { "Mục này đã được xóa." }
            check(!item.conflict) { "Tải bản tài khoản để kiểm tra trước khi lưu lại." }
            require(item.content.length <= 30000) { "Nội dung quá dài. Hãy chia thành các mục nhỏ hơn." }
            put(owner, item.copy(pending = NotebookUpload(item.id, item.type, item.title, item.content, item.version)))
        }
        NotebookSyncWorker.enqueue(App.instance, owner)
    }
    suspend fun delete(owner: String, id: String): Boolean = withContext(dispatcher) {
        val queued = mutex.withLock {
            db().withTransaction {
                val item = read(owner, id) ?: return@withTransaction false
                if (item.deleted) return@withTransaction item.deletePending
                val needsAccountDelete = item.version > 0 || item.pending != null
                clearReaderInk(owner, item)
                put(owner, item.copy(title = "", content = "", savedContent = null, savedTitle = null,
                    pending = null, conflict = false, deleted = true, deletePending = needsAccountDelete,
                    time = System.currentTimeMillis()))
                needsAccountDelete
            }
        }
        if (queued) NotebookSyncWorker.enqueue(App.instance, owner)
        queued
    }
    private fun clearReaderInk(owner: String, item: NotebookItem) {
        if (item.type != "HIGHLIGHT" && !item.id.startsWith("highlight:")) return
        val storyId = item.id.removePrefix("highlight:").toLongOrNull()
            ?: runCatching { gson.fromJson(item.content, HighlightContent::class.java).storyId }.getOrNull()
        if (storyId != null) db().cache().put(LearningCacheEntry(owner, "READER_INK", storyId.toString(), "[]", System.currentTimeMillis()))
    }
    suspend fun acknowledgeDelete(owner: String, id: String, remote: NotebookRemote) = withContext(dispatcher) {
        mutex.withLock {
            read(owner, id)?.let { local ->
                val version = maxOf(local.version, remote.version)
                put(owner, if (local.deleted) local.copy(version = version, deletePending = false, pending = null)
                else local.copy(version = version, pending = local.pending?.copy(version = version)))
            }
        }
    }
    suspend fun acknowledge(owner: String, sent: NotebookUpload, remote: NotebookRemote) = withContext(Dispatchers.IO) {
        mutex.withLock { read(owner, sent.id)?.let { local ->
            if (sent.type == "VOCABULARY" && remote.id != sent.id) {
                put(owner, local.copy(deleted = true, pending = null, deletePending = false))
                put(owner, remoteItem(remote).copy(deleted = local.deleted, deletePending = local.deleted))
            } else put(owner, NotebookMerge.acknowledge(local, sent, remote))
        } }
    }
    suspend fun conflict(owner: String, id: String) = withContext(Dispatchers.IO) {
        mutex.withLock { read(owner, id)?.let { put(owner, it.copy(conflict = true, pending = null)) } }
    }
    suspend fun keepLocal(owner: String, remote: NotebookRemote) = withContext(Dispatchers.IO) {
        mutex.withLock {
            read(owner, remote.id)?.let {
                put(owner, it.copy(version = remote.version, savedContent = remote.content, savedTitle = remote.title, conflict = false, pending = null))
            }
        }
    }
    /** Dirty local items are kept. The caller can explicitly choose a cloud version to resolve a conflict. */
    suspend fun download(owner: String, items: List<NotebookRemote>, replaceId: String? = null): Int = withContext(Dispatchers.IO) {
        mutex.withLock {
            var skipped = 0
            db().withTransaction {
                for (remote in items) {
                    if (remote.type !in setOf("NOTE", "HIGHLIGHT", "VOCABULARY")) continue
                    val local = read(owner, remote.id)
                    if (remote.type == "VOCABULARY" && remote.id.startsWith("vocab-card:")) {
                        if (local?.deletePending == true) continue
                        if (!remote.deleted) {
                            for (entry in db().cache().list(owner, KIND)) {
                                val alias = gson.fromJson(entry.payload, NotebookItem::class.java)
                                if (alias.type == "VOCABULARY" && alias.id != remote.id && normalized(alias.title) == normalized(remote.title))
                                    put(owner, alias.copy(deleted = true, pending = null, deletePending = false))
                            }
                        }
                        if (local == null || remote.version >= local.version) put(owner, remoteItem(remote))
                        continue
                    }
                    if (local != null && remote.version < local.version) continue
                    if (remote.deleted) {
                        if (local != null && !local.deleted && local.dirty && remote.id != replaceId) {
                            put(owner, local.copy(version = remote.version, pending = null, conflict = true))
                            skipped++
                        } else {
                            val row = local ?: NotebookItem(remote.id, remote.type, "", "")
                            clearReaderInk(owner, row)
                            put(owner, row.copy(title = "", content = "", version = remote.version,
                                savedTitle = null, savedContent = null, pending = null, conflict = false,
                                deleted = true, deletePending = false))
                        }
                        continue
                    }
                    if (remote.id != replaceId && !NotebookMerge.canDownload(local, remote)) { skipped++; continue }
                    put(owner, NotebookItem(remote.id, remote.type, remote.title, remote.content,
                        java.time.Instant.parse(remote.time).toEpochMilli(), remote.version, remote.content, remote.title))
                    if (remote.type == "HIGHLIGHT") {
                        val ink = gson.fromJson(remote.content, HighlightContent::class.java)
                        db().cache().put(LearningCacheEntry(owner, "READER_INK", ink.storyId.toString(), gson.toJson(ink.ranges), java.time.Instant.parse(remote.time).toEpochMilli()))
                    }
                }
            }
            skipped
        }
    }
    private fun normalized(term: String) = java.text.Normalizer.normalize(term.trim(), java.text.Normalizer.Form.NFKC)
        .lowercase(java.util.Locale.ROOT).replace('’', '\'').replace(Regex("\\s+"), " ")
    private fun remoteItem(remote: NotebookRemote) = NotebookItem(remote.id, remote.type, remote.title, remote.content,
        java.time.Instant.parse(remote.time).toEpochMilli(), remote.version, remote.content, remote.title, deleted = remote.deleted)

    suspend fun syncVocabulary(owner: String) = withContext(Dispatchers.IO) {
        vocabularySync.withLock {
            if (owner.isBlank() || owner != ReviewReminder.currentIdentity()) return@withLock
            val token = com.danghung.elearning.CommonUtils.getInstance().getPref(com.danghung.elearning.viewmodel.LoginVM.KEY_TOKEN) ?: return@withLock
            val api = com.danghung.elearning.api.ApiClient.retrofit.create(NotebookApi::class.java)
            for (item in list(owner, includeDeleted = true).filter { it.type == "VOCABULARY" }) {
                if (owner != ReviewReminder.currentIdentity()) return@withLock
                if (item.deletePending) {
                    val response = api.delete("Bearer $token", item.id).execute()
                    if (response.isSuccessful) response.body()?.result?.let { acknowledgeDelete(owner, item.id, it) }
                } else if (!item.deleted && item.pending != null) {
                    val response = api.save("Bearer $token", item.pending).execute()
                    if (response.isSuccessful) response.body()?.result?.let { acknowledge(owner, item.pending, it) }
                }
            }
            val response = api.download("Bearer $token").execute()
            if (response.isSuccessful && owner == ReviewReminder.currentIdentity())
                download(owner, response.body()?.result.orEmpty().filter { it.type == "VOCABULARY" })
        }
    }
}
