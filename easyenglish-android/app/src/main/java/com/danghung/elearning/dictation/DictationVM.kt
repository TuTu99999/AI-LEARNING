package com.danghung.elearning.dictation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.danghung.elearning.learning.ReviewReminder
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

data class DictationUi(val lessons: List<DictationLesson> = emptyList(), val attempts: List<DictationAttempt> = emptyList(),
    val active: DictationAttempt? = null, val loading: Boolean = false, val message: String = "", val summary: Boolean = false,
    val feedback: DictationResult? = null, val feedbackAnswer: String? = null,
    val feedbackVersion: Long = 0, val revealed: Boolean = false)

class DictationVM: ViewModel() {
    val owner = ReviewReminder.currentIdentity()
    // The small built-in catalog renders before encrypted storage or network work.
    private val mutable = MutableStateFlow(DictationUi(lessons = DictationStore.bundledLessons))
    val state = mutable.asStateFlow()
    private var saving: Job? = null
    private var prefetch: Job? = null
    private var opening: Job? = null
    private var refreshing: Job? = null
    private val localProgressLoaded = CompletableDeferred<Unit>()
    init { refresh() }
    fun refresh(replaceConflicts: Boolean = false): Job {
        refreshing?.takeIf { it.isActive }?.let { return it }
        return viewModelScope.launch {
            mutable.update { it.copy(loading = true, message = "") }
            try {
                val cached = DictationStore.lessons(owner)
                val cachedAttempts = DictationStore.attempts(owner)
                mutable.update { current -> current.copy(lessons = cached, attempts = mergeActive(current, cachedAttempts)) }
                localProgressLoaded.complete(Unit)
                val fresh = DictationStore.lessons(owner, true)
                // Content is usable now; progress uploads must not delay the lesson list.
                mutable.update { it.copy(lessons = fresh, loading = false) }
                DictationStore.sync(owner); DictationStore.download(owner, replaceConflicts)
                val downloaded = DictationStore.attempts(owner)
                // Read current UI state after the suspending calls. Opening or typing must
                // not be undone by a refresh that started before that interaction.
                mutable.update { current -> current.copy(lessons = fresh, attempts = mergeActive(current, downloaded)) }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                mutable.update { it.copy(message = if (it.lessons.isEmpty()) "Chưa tải được bài nghe. Kiểm tra kết nối rồi thử lại." else "Đang dùng dữ liệu trên máy. Tiến độ sẽ gửi lại khi có mạng.") }
            } finally { localProgressLoaded.complete(Unit); mutable.update { it.copy(loading = false) } }
        }.also { refreshing = it }
    }
    private fun mergeActive(current: DictationUi, rows: List<DictationAttempt>): List<DictationAttempt> {
        val active = current.active ?: return rows
        return (listOf(active) + rows.filter { it.id != active.id }).sortedByDescending { it.updatedAt }.take(50)
    }
    fun open(lesson: DictationLesson, resume: Boolean = true) {
        // A quick tap on the bundled list must still resume the saved draft.
        if (!localProgressLoaded.isCompleted) {
            if (opening?.isActive == true) return
            message("Đang mở bài…")
            opening = viewModelScope.launch { localProgressLoaded.await(); startLesson(lesson, resume) }
        } else startLesson(lesson, resume)
    }
    private fun startLesson(lesson: DictationLesson, resume: Boolean) {
        val old = if (resume) mutable.value.attempts.firstOrNull { it.state.lessonId == lesson.id && !it.completed } else null
        val next = old ?: DictationAttempt(UUID.randomUUID().toString(), DictationSnapshot(lesson.id,
            List(lesson.sentences.size) { "" }, List(lesson.sentences.size) { false }, List(lesson.sentences.size) { null },
            List(lesson.sentences.size) { false }, 0, 1))
        mutable.value = mutable.value.copy(active = next, summary = false, message = "", feedback = null, revealed = false)
        persist(next)
        prepareAudio(next)
    }
    fun resume(attempt: DictationAttempt) {
        mutable.value = mutable.value.copy(active = attempt, summary = attempt.completed, message = "", feedback = null, revealed = false)
        if (!attempt.completed) prepareAudio(attempt)
    }
    private fun prepareAudio(attempt: DictationAttempt) {
        prefetch?.cancel()
        prefetch = viewModelScope.launch {
            try { DictationStore.audio(owner, attempt.state.lessonId, attempt.state.index) }
            catch (error: Exception) { if (error is CancellationException) throw error }
        }
    }
    fun edit(text: String) = change { state -> state.copy(answers = state.answers.mapIndexed { index, old -> if (index == state.index) text.take(1000) else old }) }
    fun check() {
        val active = mutable.value.active ?: return
        if (DictationGrader.words(active.state.answers[active.state.index]).isEmpty()) { message("Nhập câu bạn nghe được trước khi kiểm tra nhé."); return }
        val lesson = mutable.value.lessons.first { it.id == active.state.lessonId }
        val result = DictationGrader.grade(lesson.sentences[active.state.index].text, active.state.answers[active.state.index])
        change { state -> state.copy(checked = state.checked.mapIndexed { i, value -> if (i == state.index) result.accuracy == 100 else value },
            firstAnswers = state.firstAnswers.mapIndexed { i, value -> if (i == state.index && value == null) state.answers[i] else value }) }
        mutable.value = mutable.value.copy(feedback = result, feedbackAnswer = active.state.answers[active.state.index], feedbackVersion = mutable.value.feedbackVersion + 1, revealed = false)
    }
    fun hint() = change { state -> state.copy(assisted = state.assisted.mapIndexed { i, value -> i == state.index || value }) }
    fun reveal() {
        val current = mutable.value.active ?: return
        val lesson = mutable.value.lessons.first { it.id == current.state.lessonId }
        change { state -> state.copy(answers = state.answers.mapIndexed { i, text -> if (i == state.index) lesson.sentences[i].text else text },
            firstAnswers = state.firstAnswers.mapIndexed { i, text -> if (i == state.index && text == null) "" else text },
            checked = state.checked.mapIndexed { i, value -> i == state.index || value },
            assisted = state.assisted.mapIndexed { i, value -> i == state.index || value }) }
        mutable.value = mutable.value.copy(feedback = null, revealed = true)
    }
    fun retrySentence() {
        change { state -> state.copy(checked = state.checked.mapIndexed { i, value -> if (i == state.index) false else value }, answers = state.answers.mapIndexed { i, text -> if (i == state.index) "" else text }) }
        mutable.value = mutable.value.copy(feedback = null, revealed = false)
    }
    fun move(index: Int) {
        val current = mutable.value.active ?: return
        if (index in current.state.answers.indices) {
            change { it.copy(index = index) }
            mutable.value = mutable.value.copy(feedback = null, revealed = false)
            mutable.value.active?.let { prepareAudio(it) }
        }
    }
    fun summary() { mutable.value = mutable.value.copy(summary = true) }
    fun leaveSummary() { mutable.value = mutable.value.copy(summary = false) }
    fun catalog() { flush(); mutable.value = mutable.value.copy(active = null, summary = false, message = ""); refresh() }
    fun message(value: String) { mutable.value = mutable.value.copy(message = value) }
    private fun change(update: (DictationSnapshot) -> DictationSnapshot) {
        val old = mutable.value.active ?: return
        val next = old.copy(state = update(old.state).copy(revision = old.state.revision + 1), updatedAt = System.currentTimeMillis())
        mutable.value = mutable.value.copy(active = next, message = "")
        persist(next)
    }
    private fun persist(next: DictationAttempt) {
        mutable.value = mutable.value.copy(attempts = (listOf(next) + mutable.value.attempts.filter { it.id != next.id }).sortedByDescending { it.updatedAt }.take(50))
        saving?.cancel()
        saving = viewModelScope.launch {
            try {
                delay(300)
                DictationStore.put(owner, next)
                val attempts = DictationStore.attempts(owner)
                if (mutable.value.active?.id != next.id || mutable.value.active?.state?.revision == next.state.revision)
                    mutable.value = mutable.value.copy(attempts = attempts)
            } catch (error: Exception) { if (error is CancellationException) throw error; message("Chưa lưu được tiến độ trên máy. Hãy thử lại trước khi thoát.") }
        }
    }
    fun flush() {
        saving?.cancel()
        mutable.value.active?.let { DictationStore.persistAfterClose(owner, it) }
    }
    override fun onCleared() { flush(); super.onCleared() }
}
