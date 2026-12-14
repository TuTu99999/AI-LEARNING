package com.danghung.elearning.api

import com.danghung.elearning.api.res.*
import com.danghung.elearning.api.req.*
import retrofit2.Call
import retrofit2.http.*

interface LearningApi {
    @GET("stories") fun stories(@Query("level") level: String? = null): Call<ApiRes<List<StorySummaryRes>>>
    @GET("stories/{id}") fun story(@Path("id") id: Long): Call<ApiRes<StoryReadingRes>>
    @GET("learning/stories/{id}/highlights") fun highlights(@Header("Authorization") auth: String, @Path("id") id: Long): Call<ApiRes<List<HighlightRes>>>
    @POST("learning/lookup") fun lookup(@Header("Authorization") auth: String, @Body body: LookupReq): Call<ApiRes<HighlightRes>>
    @POST("learning/cards/{id}/activate") fun activate(@Header("Authorization") auth: String, @Path("id") id: Long): Call<ApiRes<ReviewCardRes>>
    @GET("learning/review/summary") fun summary(@Header("Authorization") auth: String): Call<ApiRes<ReviewSummaryRes>>
    @GET("learning/review/due") fun due(@Header("Authorization") auth: String): Call<ApiRes<List<ReviewCardRes>>>
    @POST("learning/review/{id}") fun answer(@Header("Authorization") auth: String, @Path("id") id: Long, @Body body: ReviewAnswerReq): Call<ApiRes<ReviewAnswerRes>>
    @POST("learning/review/{id}/reveal") fun reveal(@Header("Authorization") auth: String, @Path("id") id: Long, @Body body: ReviewRevealReq): Call<ApiRes<RevealedCardRes>>
    @POST("learning/review/{id}/rate") fun rate(@Header("Authorization") auth: String, @Path("id") id: Long, @Body body: ReviewRatingReq): Call<ApiRes<ReviewOutcomeRes>>
}
