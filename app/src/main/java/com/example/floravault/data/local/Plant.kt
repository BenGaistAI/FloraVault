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
    val groupId: Long? = null,
    // Reminder fields (added in DB version 6)
    val reminderMode: String = "NONE",         // NONE | CYCLE | TIME_BASED
    val waterReminderTimeHour: Int = 9,
    val waterReminderTimeMinute: Int = 0,
    val waterReminderDays: String = "",        // comma-separated 1=Mon…7=Sun; empty = every day
    val fertilizeReminderTimeHour: Int = 9,
    val fertilizeReminderTimeMinute: Int = 0,
    val fertilizeReminderDays: String = "",
    val snoozedUntil: Long = 0L,
    // Nickname (added in DB version 7) — shown as display name when set
    val nickname: String? = null
)
