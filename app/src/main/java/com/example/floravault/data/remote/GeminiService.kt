package com.example.floravault.data.remote

import com.google.ai.client.generativeai.GenerativeModel

object GeminiService {
    private var model: GenerativeModel? = null

    fun init(apiKey: String) {
        if (apiKey.isNotBlank()) {
            model = GenerativeModel(modelName = "gemini-1.5-flash", apiKey = apiKey)
        }
    }

    suspend fun generateContent(prompt: String): String {
        val m = model ?: error("GeminiService not initialised — call init() with a valid API key first")
        return m.generateContent(prompt).text?.trim() ?: ""
    }
}
