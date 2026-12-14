package com.danghung.elearning.dictation

import com.danghung.elearning.api.res.ApiRes
import okhttp3.ResponseBody
import retrofit2.http.*

interface DictationApi {
    @GET("dictation/lessons?includeArchived=true") suspend fun lessons(@Header("Authorization") auth: String): ApiRes<List<DictationLesson>>
    @GET("dictation/sessions") suspend fun sessions(@Header("Authorization") auth: String): ApiRes<List<DictationRemote>>
    @PUT("dictation/sessions/{id}") suspend fun save(@Header("Authorization") auth: String, @Path("id") id: String, @Body state: DictationSnapshot): ApiRes<DictationRemote>
    @GET("dictation/audio/{id}/{index}") suspend fun audio(@Header("Authorization") auth: String, @Path("id") id: String, @Path("index") index: Int): ResponseBody
}
