package com.danghung.elearning.viewmodel

import com.danghung.elearning.api.*
import com.danghung.elearning.api.req.*
import com.danghung.elearning.api.res.*
import com.danghung.elearning.learning.*
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LearningVM : BaseViewModel() {
    companion object {
        const val STORIES = "LEARNING_STORIES"
        const val STORY = "LEARNING_STORY"
        const val HIGHLIGHTS = "LEARNING_HIGHLIGHTS"
        const val LOOKUP = "LEARNING_LOOKUP"
        const val ACTIVATE = "LEARNING_ACTIVATE"
        const val SUMMARY = "LEARNING_SUMMARY"
        const val DUE = "LEARNING_DUE"
        const val ANSWER = "LEARNING_ANSWER"
        const val REVEAL = "LEARNING_REVEAL"
        const val RATE = "LEARNING_RATE"
        const val OFFLINE = "LEARNING_OFFLINE"
    }
    private val auth get() = "Bearer ${token.orEmpty()}"
    private val cacheKeys=mutableMapOf<String,Pair<String,String>>()
    private fun remember(key: String, id: String) { cacheKeys[key]=ReviewReminder.currentIdentity() to id }
    fun stories(level: String? = null) = executeApi { remember(STORIES,level ?: "all"); api(LearningApi::class.java).stories(level).enqueue(initHandleResponse(STORIES)) }
    fun story(id: Long) = executeApi { remember(STORY,id.toString()); api(LearningApi::class.java).story(id).enqueue(initHandleResponse(STORY)) }
    fun highlights(id: Long) = executeApi { remember(HIGHLIGHTS,id.toString()); api(LearningApi::class.java).highlights(auth,id).enqueue(initHandleResponse(HIGHLIGHTS)) }
    fun lookup(value: LookupReq) = executeApi { api(LearningApi::class.java).lookup(auth,value).enqueue(initHandleResponse(LOOKUP)) }
    fun activate(id: Long) = executeApi { api(LearningApi::class.java).activate(auth,id).enqueue(initHandleResponse(ACTIVATE)) }
    fun summary() = executeApi { remember(SUMMARY,"current"); api(LearningApi::class.java).summary(auth).enqueue(initHandleResponse(SUMMARY)) }
    fun due() = executeApi { remember(DUE,"current"); api(LearningApi::class.java).due(auth).enqueue(initHandleResponse(DUE)) }
    fun answer(card: ReviewCardRes, selected: String) = executeApi {
        api(LearningApi::class.java).answer(auth,card.id,ReviewAnswerReq(selected,card.reviewVersion)).enqueue(initHandleResponse(ANSWER))
    }
    fun reveal(card: ReviewCardRes) = executeApi {
        api(LearningApi::class.java).reveal(auth,card.id,ReviewRevealReq(card.reviewVersion)).enqueue(initHandleResponse(REVEAL))
    }
    fun rate(card: ReviewCardRes, reveal: RevealedCardRes, rating: String) = executeApi {
        api(LearningApi::class.java).rate(auth,card.id,ReviewRatingReq(card.reviewVersion,reveal.attemptToken,rating)).enqueue(initHandleResponse(RATE))
    }
    override fun handleSuccess(key: String?, data: Any?) {
        if (key?.startsWith("LEARNING_") == true) {
            val value=(data as? ApiRes<*>)?.result
            val cacheKey=cacheKeys[key]
            if(cacheKey!=null && cacheKey.first!=ReviewReminder.currentIdentity()) return
            if(cacheKey!=null && cacheKey.first.isNotEmpty() && value!=null) {
                viewModelScope.launch(Dispatchers.IO) { try {
                    LearningCache.database().cache().put(LearningCacheEntry(cacheKey.first,key,cacheKey.second,Gson().toJson(value)))
                } catch (_: Exception) { /* Cache failure never prevents reading server data. */ } }
            }
            callBack?.apiSuccess(key,value)
        }
        else super.handleSuccess(key,data)
    }
    override fun handleException(key: String?, t: Throwable) {
        val cacheKey=cacheKeys[key]
        val type=when(key) {
            STORIES -> object : TypeToken<List<StorySummaryRes>>() {}.type
            STORY -> StoryReadingRes::class.java
            HIGHLIGHTS -> object : TypeToken<List<HighlightRes>>() {}.type
            SUMMARY -> ReviewSummaryRes::class.java
            DUE -> object : TypeToken<List<ReviewCardRes>>() {}.type
            else -> null
        }
        if(cacheKey==null || type==null || cacheKey.first.isEmpty()) { super.handleException(key,t); return }
        viewModelScope.launch {
            val cached=withContext(Dispatchers.IO) { try {
                LearningCache.database().cache().get(cacheKey.first,key!!,cacheKey.second)?.let { Gson().fromJson<Any>(it.payload,type) }
            } catch (_: Exception) { null } }
            if(cacheKey.first!=ReviewReminder.currentIdentity()) return@launch
            if(cached!=null) { callBack?.apiSuccess(OFFLINE,key!!); callBack?.apiSuccess(key!!,cached) }
            else super.handleException(key,t)
        }
    }
}
