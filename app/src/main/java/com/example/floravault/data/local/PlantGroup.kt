package com.example.floravault.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "plant_groups")
data class PlantGroup(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val colorHex: String = "#4CAF50",
    val userId: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    // Reminder fields (added in DB version 6)
    val reminderMode: String = "NONE",             // NONE | CYCLE | TIME_BASED
    val groupWateringIntervalDays: Int = 7,
    val groupWaterReminderTimeHour: Int = 9,
    val groupWaterReminderTimeMinute: Int = 0,
    val groupWaterReminderDays: String = "",       // comma-separated 1=Mon…7=Sun; empty = every day
    val notificationsEnabled: Boolean = true,
    val lastGroupWatered: Long = 0L,
    // Added in DB version 8
    val symbol: String = "CIRCLE"
)
