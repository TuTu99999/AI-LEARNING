package com.danghung.elearning.conversation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.danghung.elearning.CommonUtils
import com.danghung.elearning.api.ApiClient
import com.danghung.elearning.learning.*
import com.danghung.elearning.viewmodel.LoginVM
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.File
import java.util.UUID

data class ConversationState(val catalog: Catalog? = null, val history: List<ConversationSession> = emptyList(),
    val session: ConversationSession? = null, val busy: Boolean = false, val message: String = "", val offline: Boolean = false)

class ConversationVM : ViewModel() {
    val owner = ReviewReminder.currentIdentity()
    private val mutable = MutableStateFlow(ConversationState())
    val state = mutable.asStateFlow()
    private val api = ApiClient.retrofit.create(ConversationApi::class.java)
    private val auth get() = "Bearer ${CommonUtils.getInstance().getPref(LoginVM.KEY_TOKEN).orEmpty()}"
    private val gson = Gson()
    private var pending: ConversationRequest? = null
    private var pendingAudio: File? = null
    private var pendingStart: StartConversation? = null
    private var work: Job? = null
    private fun update(transform: (ConversationState) -> ConversationState) { mutable.value = transform(mutable.value) }
    private fun valid() = owner.isNotBlank() && owner == ReviewReminder.currentIdentity()
    fun load() {
        if (mutable.value.busy || mutable.value.session != null) return
        work = viewModelScope.launch {
            update { it.copy(busy = true, message = if (it.catalog == null) "Đang tải tình huống…" else "") }
            try {
                val (catalog, history) = catalogRequest {
                    val catalog = api.catalog(auth).result ?: error("Thiếu danh sách tình huống")
                    catalog to api.history(auth).result.orEmpty()
                }
                if (!valid()) return@launch
                update { it.copy(catalog = catalog, history = history, busy = false, message = "", offline = false) }
                withContext(Dispatchers.IO) {
                    LearningCache.database().cache().put(LearningCacheEntry(owner, "CONVERSATION", "catalog", gson.toJson(catalog)))
                    LearningCache.database().cache().put(LearningCacheEntry(owner, "CONVERSATION", "history", gson.toJson(history)))
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                val cached = withContext(Dispatchers.IO) { runCatching {
                    val dao = LearningCache.database().cache()
                    val c = dao.get(owner, "CONVERSATION", "catalog")?.let { gson.fromJson(it.payload, Catalog::class.java) }
                    val h = dao.get(owner, "CONVERSATION", "history")?.let { gson.fromJson<List<ConversationSession>>(it.payload, object : TypeToken<List<ConversationSession>>() {}.type) }.orEmpty()
                    c to h
                }.getOrNull() }
                if (valid()) update { it.copy(catalog = it.catalog ?: cached?.first, history = if (it.catalog != null) it.history else cached?.second.orEmpty(),
                    busy = false, message = errorMessage(e), offline = true) }
            }
        }
    }
    fun start(scenario: String, level: String) {
        if (mutable.value.busy || mutable.value.offline) return
        if (pendingStart?.scenarioId != scenario || pendingStart?.level != level)
            pendingStart = StartConversation(scenario, level, UUID.randomUUID().toString())
        runRequest { api.start(auth, pendingStart!!).result ?: error("Thiếu phiên hội thoại") }
    }
    fun open(id: String) {
        if (mutable.value.busy) return
        if (!mutable.value.offline) { runRequest { api.get(auth,id).result ?: error("Không tìm thấy phiên") }; return }
        work = viewModelScope.launch {
            val cached = withContext(Dispatchers.IO) { runCatching {
                LearningCache.database().cache().get(owner,"CONVERSATION_SESSION",id)?.let { gson.fromJson(it.payload,ConversationSession::class.java) }
            }.getOrNull() }
            if (valid()) update { it.copy(session=cached,message=if(cached==null) "Máy chưa có bản lưu của phiên này. Kết nối mạng để tải lại." else "Đang xem bản lưu trên máy. Kết nối mạng để tiếp tục nói.") }
        }
    }
    fun catalog() { if (!mutable.value.busy) { pending = null; pendingAudio?.delete(); pendingAudio = null; update { it.copy(session = null, message = "") }; load() } }
    fun send(action: String, text: String = "", target: String = "", audio: File? = null) {
        if (mutable.value.busy || !valid()) return
        pendingAudio?.takeIf { it != audio }?.delete()
        pendingAudio = audio
        pending = ConversationRequest(UUID.randomUUID().toString(), action, text.trim(), target)
        retry()
    }
    fun retry() {
        val request = pending ?: return
        val session = mutable.value.session ?: return
        val file = pendingAudio
        runRequest {
            val response = if (file != null) {
                api.audio(auth, session.id, gson.toJson(request).toRequestBody("application/json".toMediaType()),
                    MultipartBody.Part.createFormData("audio", "turn.m4a", file.asRequestBody("audio/mp4".toMediaType()))).result
            } else api.action(auth, session.id, request).result
            response ?: error("Thiếu phản hồi")
        }
    }
    fun hasPending() = pending != null
    private fun runRequest(block: suspend () -> ConversationSession) {
        if (mutable.value.busy) return
        work = viewModelScope.launch {
            val progressMessage = when (pending?.action) {
                "FINISH" -> "Đang tổng kết cuộc trò chuyện…"
                "COACH", "RETRY" -> "Đang tạo nhận xét cho câu trả lời…"
                else -> "Đang xử lý…"
            }
            update { it.copy(busy = true, message = progressMessage) }
            try {
                val value = block()
                if (!valid()) return@launch
                pending = null; pendingStart = null; pendingAudio?.delete(); pendingAudio = null
                update { it.copy(session = value, busy = false, offline = false, message = "") }
                withContext(Dispatchers.IO) { runCatching { LearningCache.database().cache().put(LearningCacheEntry(owner, "CONVERSATION_SESSION", value.id, gson.toJson(value))) } }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (valid()) update { it.copy(busy = false, message = errorMessage(e)) }
            }
        }
    }
    private fun errorMessage(error: Exception): String {
        if (error is HttpException) {
            if (error.code() in listOf(401, 403)) return "Phiên đăng nhập đã hết hạn. Hãy đăng nhập lại."
            return runCatching { gson.fromJson(error.response()?.errorBody()?.string(), com.google.gson.JsonObject::class.java)?.get("message")?.asString }.getOrNull()
                ?: "Chưa xử lý được lượt này. Chạm Thử lại; lịch sử vẫn được giữ."
        }
        return "Không kết nối được. Kiểm tra mạng và thử lại nhé."
    }
    override fun onCleared() { work?.cancel(); pendingAudio?.delete(); super.onCleared() }
}
