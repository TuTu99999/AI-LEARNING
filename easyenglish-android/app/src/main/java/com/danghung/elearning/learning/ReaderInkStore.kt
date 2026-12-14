package com.danghung.elearning.learning

import android.util.Log
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

/** Serial app-lifetime writes survive leaving the reader and cannot overwrite newer strokes. */
object ReaderInkStore {
    private const val KIND = "READER_INK"
    private val dispatcher = Executors.newSingleThreadExecutor { task ->
        Thread(task, "reader-ink-store").apply { isDaemon = true }
    }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val listType = object : TypeToken<List<ReaderInkRange>>() {}.type

    suspend fun load(owner: String, storyId: Long): List<ReaderInkRange> = withContext(dispatcher) {
        if (owner.isEmpty()) return@withContext emptyList()
        try {
            LearningCache.database().cache().get(owner, KIND, storyId.toString())?.let {
                Gson().fromJson<List<ReaderInkRange>>(it.payload, listType)
            } ?: emptyList()
        } catch (error: Exception) {
            Log.w("ReaderInkStore", "Could not load reader ink", error)
            emptyList()
        }
    }

    fun save(owner: String, storyId: Long, ranges: List<ReaderInkRange>, title: String? = null, onFailure: () -> Unit = {}) =
        scope.launch {
            if (owner.isEmpty()) return@launch
            try {
                val cachedTitle = title ?: LearningCache.database().cache().get(owner, "LEARNING_STORY", storyId.toString())?.let {
                    Gson().fromJson(it.payload, com.danghung.elearning.api.res.StoryReadingRes::class.java).story.title
                } ?: "Truyện #$storyId"
                com.danghung.elearning.notebook.NotebookStore.highlight(owner, storyId, cachedTitle, ranges)
            } catch (error: Exception) {
                Log.w("ReaderInkStore", "Could not save reader ink", error)
                withContext(Dispatchers.Main) { onFailure() }
            }
        }
}
