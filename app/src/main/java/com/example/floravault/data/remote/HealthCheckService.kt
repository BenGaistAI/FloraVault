package com.example.floravault.data.remote

import android.content.Context
import android.graphics.Bitmap
import com.example.floravault.data.local.HealthCheckResult
import com.example.floravault.data.local.HealthIssue
import com.example.floravault.data.local.Plant
import com.example.floravault.data.local.PlantDatabase
import com.google.firebase.auth.FirebaseAuth
import org.json.JSONObject
import java.io.IOException
import java.net.UnknownHostException

object HealthCheckService {

    suspend fun analyzeHealth(
        context: Context,
        bitmap: Bitmap,
        plantId: Int?,
        photoUri: String
    ): HealthCheckResult {
        val plant: Plant? = if (plantId != null && plantId != -1) {
            val uid = FirebaseAuth.getInstance().currentUser?.uid
                ?: return buildErrorResult("Not signed in", plantId, photoUri)
            PlantDatabase.getInstance(context).plantDao().getPlantById(plantId, uid)
        } else null

        val prompt = if (plant != null) buildPlantPrompt(plant) else buildGenericPrompt()

        val responseText = try {
            GeminiService.generateContentWithImage(bitmap, prompt)
        } catch (e: UnknownHostException) {
            android.util.Log.e("HEALTH_CHECK", "UnknownHostException: ${e.message}", e)
            throw IOException("No internet connection", e)
        } catch (e: IOException) {
            android.util.Log.e("HEALTH_CHECK", "IOException: ${e.message}", e)
            throw IOException("No internet connection", e)
        } catch (e: Exception) {
            android.util.Log.e("HEALTH_CHECK",
                "Exception type: ${e.javaClass.name}, message: ${e.message}", e)
            return buildErrorResult(
                e.localizedMessage ?: e.javaClass.simpleName, plantId, photoUri)
        }

        return try {
            parseJson(responseText, plantId, photoUri)
        } catch (_: Exception) {
            HealthCheckResult(
                overallHealth = "Unknown",
                healthScore = 0,
                generalObservations = responseText,
                confidence = "Low",
                confidenceReason = "Could not parse structured response",
                plantId = plantId,
                photoUri = photoUri
            )
        }
    }

    private fun buildPlantPrompt(plant: Plant): String = """
You are an expert botanist and plant health specialist.
Analyze this photo of a ${plant.species.ifBlank { "plant" }} (common name: ${plant.name}).
This plant is kept in ${plant.lightRequirement} light and is watered every ${plant.wateringIntervalDays} days.

Respond in this exact JSON format (no markdown, no code fences, just raw JSON):
{
  "overallHealth": "Healthy|Fair|Poor|Critical",
  "healthScore": 0-100,
  "issuesDetected": [
    {
      "name": "issue name",
      "severity": "Minor|Moderate|Severe",
      "diagnosis": "brief explanation",
      "treatment": "specific steps"
    }
  ],
  "prevention": ["tip1", "tip2", "tip3"],
  "confidence": "High|Medium|Low",
  "confidenceReason": "reason if not High, else null",
  "generalObservations": "overall notes about the plant's appearance"
}
""".trimIndent()

    private fun buildGenericPrompt(): String = """
You are an expert botanist and plant health specialist.
Analyze this photo of a plant. First identify the species if possible, then examine for health issues.

Respond in this exact JSON format (no markdown, no code fences, just raw JSON):
{
  "detectedSpecies": "species name or null",
  "overallHealth": "Healthy|Fair|Poor|Critical",
  "healthScore": 0-100,
  "issuesDetected": [
    {
      "name": "issue name",
      "severity": "Minor|Moderate|Severe",
      "diagnosis": "brief explanation",
      "treatment": "specific steps"
    }
  ],
  "prevention": ["tip1", "tip2", "tip3"],
  "confidence": "High|Medium|Low",
  "confidenceReason": "reason if not High, else null",
  "generalObservations": "overall notes"
}
""".trimIndent()

    private fun parseJson(text: String, plantId: Int?, photoUri: String): HealthCheckResult {
        val cleaned = text.trim()
            .removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val json = JSONObject(cleaned)

        val issues = mutableListOf<HealthIssue>()
        json.optJSONArray("issuesDetected")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                issues += HealthIssue(
                    name = o.optString("name"),
                    severity = o.optString("severity", "Minor"),
                    diagnosis = o.optString("diagnosis"),
                    treatment = o.optString("treatment")
                )
            }
        }

        val prevention = mutableListOf<String>()
        json.optJSONArray("prevention")?.let { arr ->
            for (i in 0 until arr.length()) prevention += arr.optString(i)
        }

        return HealthCheckResult(
            detectedSpecies = json.optString("detectedSpecies").takeIf { it.isNotBlank() && it != "null" },
            overallHealth = json.optString("overallHealth", "Unknown"),
            healthScore = json.optInt("healthScore", 0).coerceIn(0, 100),
            issuesDetected = issues,
            prevention = prevention,
            confidence = json.optString("confidence", "Low"),
            confidenceReason = json.optString("confidenceReason").takeIf { it.isNotBlank() && it != "null" },
            generalObservations = json.optString("generalObservations"),
            plantId = plantId,
            timestamp = System.currentTimeMillis(),
            photoUri = photoUri
        )
    }

    private fun buildErrorResult(message: String, plantId: Int?, photoUri: String) = HealthCheckResult(
        overallHealth = "Unknown",
        healthScore = 0,
        confidence = "Low",
        confidenceReason = message,
        generalObservations = "Analysis could not complete. Please check your internet connection and try again.",
        plantId = plantId,
        photoUri = photoUri
    )
}
