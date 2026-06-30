package com.example.floravault.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "plants")
data class Plant(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val userId: String = "",
    val name: String,
    val species: String = "",
    val photoUri: String = "",
    val dateAdded: Long = System.currentTimeMillis(),
    val wateringIntervalDays: Int = 7,
    val lastWatered: Long = 0L,
    val fertilizingIntervalDays: Int = 30,
    val lastFertilized: Long = 0L,
    val sizeGoal: String = "Maintain",
    val lightRequirement: String = "Partial shade",
    val notes: String = "",
    val isHealthy: Boolean = true,
    val geminiAdvice: String = "",
    val groupId: Long? = null
)
