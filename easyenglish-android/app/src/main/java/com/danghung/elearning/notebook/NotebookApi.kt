package com.danghung.elearning.notebook

import com.danghung.elearning.api.res.ApiRes
import retrofit2.Call
import retrofit2.http.*

interface NotebookApi {
    @GET("learning/notebook") fun download(@Header("Authorization") auth: String, @Query("includeDeleted") includeDeleted: Boolean = true): Call<ApiRes<List<NotebookRemote>>>
    @PUT("learning/notebook") fun save(@Header("Authorization") auth: String, @Body item: NotebookUpload): Call<ApiRes<NotebookRemote>>
    @DELETE("learning/notebook/{id}") fun delete(@Header("Authorization") auth: String, @Path("id") id: String): Call<ApiRes<NotebookRemote>>
}
