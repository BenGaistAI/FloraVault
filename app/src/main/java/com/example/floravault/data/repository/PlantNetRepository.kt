package com.example.floravault.data.repository

import com.example.floravault.BuildConfig
import com.example.floravault.data.remote.PlantNetResponse
import com.example.floravault.data.remote.PlantNetService
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.File
import java.util.concurrent.TimeUnit

class PlantNetRepository {

    private val service: PlantNetService by lazy {
        Retrofit.Builder()
            .baseUrl("https://my-api.plantnet.org/v2/")
            .client(
                OkHttpClient.Builder()
                    .connectTimeout(30, TimeUnit.SECONDS)
                    .readTimeout(60, TimeUnit.SECONDS)
                    .build()
            )
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(PlantNetService::class.java)
    }

    suspend fun identifyPlant(imageFile: File, organ: String): Result<PlantNetResponse> =
        runCatching {
            val requestBody = imageFile.asRequestBody("image/jpeg".toMediaType())
            val imagePart = MultipartBody.Part.createFormData("images", imageFile.name, requestBody)
            val organBody = organ.toRequestBody("text/plain".toMediaType())
            service.identifyPlant(
                apiKey = BuildConfig.PLANTNET_API_KEY,
                images = imagePart,
                organs = organBody
            )
        }
}