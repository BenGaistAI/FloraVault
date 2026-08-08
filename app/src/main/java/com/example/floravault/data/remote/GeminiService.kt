package com.example.floravault.data.remote

import android.graphics.Bitmap
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

object GeminiService {

    private var apiKey: String = ""
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private const val MODEL = "gpt-4o-mini"
    private const val API_URL =
        "https://api.openai.com/v1/chat/completions"

    fun init(apiKey: String) {
        val key = apiKey.trim()
        if (key.isNotBlank()) {
            this.apiKey = key
            android.util.Log.d("GEMINI",
                "OpenAI service initialised, key length: ${key.length}")
        }
    }

    suspend fun generateContent(prompt: String): String =
        withContext(Dispatchers.IO) {
            if (apiKey.isBlank())
                error("OpenAI service not initialised")

            val body = JSONObject().apply {
                put("model", MODEL)
                put("max_tokens", 1000)
                put("messages", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", prompt)
                    })
                })
            }

            callApi(body)
        }

    suspend fun generateContentWithImage(
        bitmap: Bitmap,
        prompt: String
    ): String = withContext(Dispatchers.IO) {
        if (apiKey.isBlank())
            error("OpenAI service not initialised")

        // Convert bitmap to base64
        val base64Image = bitmapToBase64(bitmap)

        val body = JSONObject().apply {
            put("model", MODEL)
            put("max_tokens", 1000)
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", JSONArray().apply {
                        // Text part
                        put(JSONObject().apply {
                            put("type", "text")
                            put("text", prompt)
                        })
                        // Image part
                        put(JSONObject().apply {
                            put("type", "image_url")
                            put("image_url", JSONObject().apply {
                                put("url",
                                    "data:image/jpeg;base64,$base64Image")
                                put("detail", "low")
                            })
                        })
                    })
                })
            })
        }

        callApi(body)
    }

    private fun callApi(body: JSONObject): String {
        val request = Request.Builder()
            .url(API_URL)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .post(
                body.toString()
                    .toRequestBody("application/json".toMediaType())
            )
            .build()

        val response = client.newCall(request).execute()
        val responseBody = response.body?.string()
            ?: error("Empty response from OpenAI")

        if (!response.isSuccessful) {
            android.util.Log.e("GEMINI",
                "OpenAI error ${response.code}: $responseBody")
            when (response.code) {
                429 -> error("Rate limit exceeded — please wait and try again")
                401 -> error("Invalid API key")
                else -> error("API error ${response.code}: $responseBody")
            }
        }

        val json = JSONObject(responseBody)
        return json
            .getJSONArray("choices")
            .getJSONObject(0)
            .getJSONObject("message")
            .getString("content")
            .trim()
    }

    private fun bitmapToBase64(bitmap: Bitmap): String {
        // Scale down if too large to keep API costs low
        val maxDim = 512
        val scaled = if (bitmap.width > maxDim || bitmap.height > maxDim) {
            val ratio = minOf(
                maxDim.toFloat() / bitmap.width,
                maxDim.toFloat() / bitmap.height
            )
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * ratio).toInt(),
                (bitmap.height * ratio).toInt(),
                true
            )
        } else bitmap

        val stream = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 80, stream)
        return Base64.encodeToString(
            stream.toByteArray(), Base64.NO_WRAP)
    }
}
