package com.example.floravault.data.local

import java.io.Serializable

data class HealthCheckResult(
    val detectedSpecies: String? = null,
    val overallHealth: String = "Unknown",
    val healthScore: Int = 0,
    val issuesDetected: List<HealthIssue> = emptyList(),
    val prevention: List<String> = emptyList(),
    val confidence: String = "Low",
    val confidenceReason: String? = null,
    val generalObservations: String = "",
    val plantId: Int? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val photoUri: String = ""
) : Serializable

data class HealthIssue(
    val name: String = "",
    val severity: String = "Minor",
    val diagnosis: String = "",
    val treatment: String = ""
) : Serializable
