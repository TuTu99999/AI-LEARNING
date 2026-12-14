package com.danghung.elearning.conversation

import com.danghung.elearning.api.res.ApiRes
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.*

data class Objective(val id: String, val label: String)
data class Scenario(val id: String, val title: String, val role: String, val description: String, val opening: String, val objectives: List<Objective>)
data class Catalog(val scenarios: List<Scenario>, val levels: List<String>, val version: String)
data class StartConversation(val scenarioId: String, val level: String, val requestId: String)
data class ConversationRequest(val requestId: String, val action: String, val text: String = "", val targetId: String = "")
data class ObjectiveEvidence(val objective_id: String, val evidence_turn_id: String, val quote: String)
data class Correction(val turn_id: String, val original: String, val improved: String, val explanation: String)
data class ConversationWord(val term: String, val meaning: String, val example: String)
data class AgentResult(val strengths: List<String>?, val corrections: List<Correction>?, val vocabulary: List<ConversationWord>?,
    val retry_comparison: String?, val audio_assessed: Boolean?, val prompt_version: String?, val feedback_tone: String? = null)
data class ConversationEvent(val id: String, val action: String, val text: String, val reply: String, val targetId: String?,
    val result: AgentResult, val timings: Map<String, Double>?, val time: String)
data class ConversationSession(val id: String, val scenarioId: String, val level: String, val status: String,
    val events: List<ConversationEvent>, val objectives: List<ObjectiveEvidence>, val createdAt: String, val updatedAt: String, val processing: Boolean, val turnCount: Int = 0, val scenario: Scenario? = null)

interface ConversationApi {
    @GET("learning/conversations/{id}/voice/{eventId}") suspend fun voice(@Header("Authorization") auth: String, @Path("id") id: String, @Path("eventId") eventId: String): okhttp3.ResponseBody
    @GET("learning/conversations/catalog") suspend fun catalog(@Header("Authorization") auth: String): ApiRes<Catalog>
    @GET("learning/conversations") suspend fun history(@Header("Authorization") auth: String): ApiRes<List<ConversationSession>>
    @POST("learning/conversations") suspend fun start(@Header("Authorization") auth: String, @Body body: StartConversation): ApiRes<ConversationSession>
    @GET("learning/conversations/{id}") suspend fun get(@Header("Authorization") auth: String, @Path("id") id: String): ApiRes<ConversationSession>
    @POST("learning/conversations/{id}/actions") suspend fun action(@Header("Authorization") auth: String, @Path("id") id: String, @Body body: ConversationRequest): ApiRes<ConversationSession>
    @Multipart @POST("learning/conversations/{id}/audio") suspend fun audio(@Header("Authorization") auth: String, @Path("id") id: String,
        @Part("request") body: RequestBody, @Part audio: MultipartBody.Part): ApiRes<ConversationSession>
}
