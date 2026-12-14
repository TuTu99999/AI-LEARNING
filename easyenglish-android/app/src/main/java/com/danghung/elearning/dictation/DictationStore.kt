package com.danghung.elearning.dictation

import androidx.work.*
import android.content.Context
import com.danghung.elearning.App
import com.danghung.elearning.CommonUtils
import com.danghung.elearning.api.ApiClient
import com.danghung.elearning.learning.LearningCache
import com.danghung.elearning.learning.LearningCacheEntry
import com.danghung.elearning.learning.ReviewReminder
import com.danghung.elearning.learning.catalogRequest
import com.danghung.elearning.viewmodel.LoginVM
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant

object DictationStore {
    private val gson = Gson()
    val bundledLessons: List<DictationLesson> by lazy {
        App.instance.assets.open("dictation/catalog.json").bufferedReader().use {
            gson.fromJson(it, object: TypeToken<List<DictationLesson>>() {}.type)
        }
    }
    private val mutex = Mutex()
    private val syncMutex = Mutex()
    private val audioLocks = java.util.concurrent.ConcurrentHashMap<String, Mutex>()
    private val api = ApiClient.retrofit.create(DictationApi::class.java)
    private const val KIND = "DICTATION_ATTEMPT"
    private val diskScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    fun persistAfterClose(owner: String, attempt: DictationAttempt) {
        diskScope.launch { runCatching { put(owner, attempt) } }
    }
    private fun current(owner: String) { check(owner.isNotBlank() && owner == ReviewReminder.currentIdentity()) { "Tài khoản đã thay đổi. Hãy mở lại bài nghe." } }
    private fun auth() = "Bearer ${CommonUtils.getInstance().getPref(LoginVM.KEY_TOKEN).orEmpty()}"
    private fun dao() = LearningCache.database().cache()
    suspend fun lessons(owner: String, network: Boolean = false): List<DictationLesson> = withContext(Dispatchers.IO) {
        current(owner)
        if (network) {
            val rows = catalogRequest { api.lessons(auth()).result ?: error("Chưa tải được danh sách bài nghe.") }
            current(owner)
            dao().put(LearningCacheEntry(owner, "DICTATION_CATALOG", "v1", gson.toJson(rows)))
            rows
        } else {
            val cached = dao().get(owner, "DICTATION_CATALOG", "v1")
            val content = cached?.payload ?: App.instance.assets.open("dictation/catalog.json").bufferedReader().use { it.readText() }
            val rows: List<DictationLesson> = gson.fromJson(content, object: TypeToken<List<DictationLesson>>() {}.type)
            if (cached == null) dao().put(LearningCacheEntry(owner, "DICTATION_CATALOG", "v1", content))
            rows
        }
    }
    suspend fun attempts(owner: String): List<DictationAttempt> = withContext(Dispatchers.IO) {
        current(owner); dao().list(owner, KIND).map { gson.fromJson(it.payload, DictationAttempt::class.java) }.take(50)
    }
    suspend fun put(owner: String, attempt: DictationAttempt, enqueue: Boolean = true) = withContext(Dispatchers.IO) {
        mutex.withLock {
            current(owner)
            val old = dao().get(owner, KIND, attempt.id)?.let { gson.fromJson(it.payload, DictationAttempt::class.java) }
            if (old == null || attempt.state.revision >= old.state.revision) {
                val merged = attempt.copy(syncedRevision = maxOf(attempt.syncedRevision, old?.syncedRevision ?: 0))
                dao().put(LearningCacheEntry(owner, KIND, merged.id, gson.toJson(merged), merged.updatedAt))
            }
        }
        if (enqueue) DictationSyncWorker.enqueue(owner)
    }
    suspend fun download(owner: String, replaceConflicts: Boolean = false) = withContext(Dispatchers.IO) {
        current(owner)
        val rows = api.sessions(auth()).result ?: error("Chưa tải được tiến độ trên tài khoản.")
        mutex.withLock {
            current(owner)
            for (remote in rows) {
                val old = dao().get(owner, KIND, remote.id)?.let { gson.fromJson(it.payload, DictationAttempt::class.java) }
                val next = when {
                    old == null || !old.pending || (replaceConflicts && old.conflict) -> DictationAttempt(remote.id, remote.state, Instant.parse(remote.updatedAt).toEpochMilli(), remote.state.revision)
                    remote.state.revision > old.state.revision -> old.copy(conflict = true)
                    else -> old
                }
                dao().put(LearningCacheEntry(owner, KIND, next.id, gson.toJson(next), next.updatedAt))
            }
        }
    }
    suspend fun sync(owner: String) = withContext(Dispatchers.IO) { syncMutex.withLock {
        current(owner)
        repeat(100) {
            val pending = attempts(owner).firstOrNull { it.pending && !it.conflict } ?: return@withLock
            current(owner)
            try {
                val remote = api.save(auth(), pending.id, pending.state).result ?: error("Không lưu được tiến độ.")
                mutex.withLock {
                    current(owner)
                    val latest = dao().get(owner, KIND, pending.id)?.let { gson.fromJson(it.payload, DictationAttempt::class.java) } ?: return@withLock
                    dao().put(LearningCacheEntry(owner, KIND, latest.id, gson.toJson(latest.copy(syncedRevision = remote.state.revision)), latest.updatedAt))
                }
            } catch (error: retrofit2.HttpException) {
                if (error.code() != 409) throw error
                mutex.withLock {
                    val latest = dao().get(owner, KIND, pending.id)?.let { gson.fromJson(it.payload, DictationAttempt::class.java) }
                    if (latest != null) dao().put(LearningCacheEntry(owner, KIND, latest.id, gson.toJson(latest.copy(conflict = true)), latest.updatedAt))
                }
            }
        }
    } }
    fun audioFile(lessonId: String, index: Int) = File(App.instance.filesDir, "dictation-audio/$lessonId-$index.wav")
    suspend fun audio(owner: String, lessonId: String, index: Int): File = withContext(Dispatchers.IO) {
        current(owner)
        audioLocks.getOrPut("$lessonId:$index") { Mutex() }.withLock {
        val file = audioFile(lessonId, index)
        if (file.exists() && file.length() > 44) return@withLock file
        val bytes = api.audio(auth(), lessonId, index).use { it.bytes() }
        check(bytes.size in 45..2_000_000 && bytes.copyOfRange(0, 4).contentEquals("RIFF".toByteArray())) { "Audio không hợp lệ. Hãy thử tải lại." }
        current(owner); file.parentFile?.mkdirs()
        val temp = File.createTempFile("clip-", ".tmp", file.parentFile)
        try { temp.writeBytes(bytes); check(temp.renameTo(file) || file.exists()) } finally { temp.delete() }
        file
        }
    }
}

class DictationSyncWorker(context: Context, params: WorkerParameters): CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val owner = inputData.getString("owner") ?: return Result.failure()
        if (owner != ReviewReminder.currentIdentity()) return Result.success()
        return try { DictationStore.sync(owner); Result.success() }
        catch (error: retrofit2.HttpException) { if (error.code() in 400..499) Result.success() else Result.retry() }
        catch (_: java.io.IOException) { Result.retry() }
        catch (_: IllegalStateException) { Result.success() }
    }
    companion object {
        fun enqueue(owner: String) {
            val work = OneTimeWorkRequestBuilder<DictationSyncWorker>().setInputData(workDataOf("owner" to owner))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
            WorkManager.getInstance(App.instance).enqueueUniqueWork("dictation-${owner.hashCode()}", ExistingWorkPolicy.APPEND_OR_REPLACE, work)
        }
    }
}
