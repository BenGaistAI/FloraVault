package com.example.floravault.data.remote

import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Query

interface PlantNetService {
    @Multipart
    @POST("identify/all")
    suspend fun identifyPlant(
        @Query("api-key") apiKey: String,
        @Part images: MultipartBody.Part,
        @Part("organs") organs: RequestBody
    ): PlantNetResponse
}