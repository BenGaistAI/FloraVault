package com.example.floravault.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "plant_groups")
data class PlantGroup(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val colorHex: String = "#4CAF50",
    val userId: String = "",
    val createdAt: Long = System.currentTimeMillis()
)
