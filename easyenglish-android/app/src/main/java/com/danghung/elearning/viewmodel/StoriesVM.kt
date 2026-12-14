package com.danghung.elearning.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.danghung.elearning.api.StoryApi
import com.danghung.elearning.api.res.StoryDetailRes
import com.danghung.elearning.model.BilingualStory
import com.danghung.elearning.model.StoryLevel
import com.danghung.elearning.learning.LearningCache
import com.danghung.elearning.learning.LearningCacheEntry
import com.danghung.elearning.learning.ReviewReminder
import com.danghung.elearning.learning.catalogRequest
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.IOException

class StoriesVM : BaseViewModel() {
    sealed interface State<out T> {
        data object Loading : State<Nothing>
        data object Failed : State<Nothing>
        data class Ready<T>(val data: T) : State<T>
    }

    private val _library = MutableLiveData<State<List<BilingualStory>>>()
    val library: LiveData<State<List<BilingualStory>>> = _library
    private val _libraryRefreshing = MutableLiveData(false)
    val libraryRefreshing: LiveData<Boolean> = _libraryRefreshing
    private val _libraryError = MutableLiveData<String?>()
    val libraryError: LiveData<String?> = _libraryError
    private var libraryJob: Job? = null
    private val owner = ReviewReminder.currentIdentity()
    private val gson = Gson()

    private val _reader = MutableLiveData<State<StoryDetailRes>>()
    val reader: LiveData<State<StoryDetailRes>> = _reader

    var selectedLevel: StoryLevel? = null
    val expandedTranslations = mutableSetOf<Int>()
    var readingVietnamese = false

    fun loadLibrary(force: Boolean = false) {
        if (libraryJob?.isActive == true || (!force && _library.value is State.Ready)) return
        val previous = _library.value as? State.Ready<List<BilingualStory>>
        if (previous == null) _library.value = State.Loading
        _libraryRefreshing.value = true
        _libraryError.value = null
        libraryJob = viewModelScope.launch {
            try {
                if (previous == null && owner.isNotBlank()) {
                    val cached = withContext(Dispatchers.IO) {
                        runCatching {
                            LearningCache.database().cache().get(owner, "STORIES_LIBRARY", "all")?.let {
                                gson.fromJson<List<BilingualStory>>(it.payload, object : TypeToken<List<BilingualStory>>() {}.type)
                            }
                        }.getOrNull()
                    }
                    if (owner != ReviewReminder.currentIdentity()) return@launch
                    if (cached != null) _library.value = State.Ready(cached)
                }
                val rows = catalogRequest { api(StoryApi::class.java).getStories().result ?: throw IOException("Missing story catalog") }
                if (owner != ReviewReminder.currentIdentity()) return@launch
                if (owner.isNotBlank()) withContext(Dispatchers.IO) {
                    // A cache write failure must not discard a successful server response.
                    runCatching {
                        if (owner == ReviewReminder.currentIdentity()) LearningCache.database().cache()
                            .put(LearningCacheEntry(owner, "STORIES_LIBRARY", "all", gson.toJson(rows)))
                    }
                }
                if (owner == ReviewReminder.currentIdentity()) _library.value = State.Ready(rows)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                if (owner != ReviewReminder.currentIdentity()) return@launch
                if (_library.value !is State.Ready) _library.value = State.Failed
                else _libraryError.value = "Chưa cập nhật được truyện. Danh sách đang có vẫn được giữ."
            } finally { _libraryRefreshing.value = false }
        }
    }

    fun loadStory(id: Long) = load(_reader) { api(StoryApi::class.java).getStory(id).result }

    private fun <T : Any> load(state: MutableLiveData<State<T>>, fetch: suspend () -> T?) {
        if (state.value == State.Loading || state.value is State.Ready) return
        state.value = State.Loading
        viewModelScope.launch {
            state.value = try {
                val data = fetch()
                if (data == null) State.Failed else State.Ready(data)
            } catch (_: IOException) {
                State.Failed
            } catch (_: HttpException) {
                State.Failed
            }
        }
    }
}
