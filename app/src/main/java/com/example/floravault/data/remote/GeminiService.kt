package com.example.floravault.data.remote

import android.graphics.Bitmap
import com.google.ai.client.generativeai.GenerativeModel
import com.google.ai.client.generativeai.type.content

object GeminiService {
    private var model: GenerativeModel? = null

    fun init(apiKey: String) {
        val key = apiKey.trim()
        if (key.isNotBlank()) {
            model = GenerativeModel(modelName = "gemini-2.0-flash", apiKey = key)
        }
    }

    suspend fun generateContent(prompt: String): String {
        val m = model ?: error("GeminiService not initialised — call init() with a valid API key first")
        return m.generateContent(prompt).text?.trim() ?: ""
    }

    suspend fun generateContentWithImage(bitmap: Bitmap, prompt: String): String {
        val m = model ?: error("GeminiService not initialised — call init() with a valid API key first")
        val inputContent = content("user") {
            image(bitmap)
            text(prompt)
        }
        return m.generateContent(inputContent).text?.trim() ?: ""
    }
}
