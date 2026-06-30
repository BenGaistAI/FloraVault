package com.example.floravault.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "log_entries",
    foreignKeys = [ForeignKey(
        entity = Plant::class,
        parentColumns = ["id"],
        childColumns = ["plantId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("plantId")]
)
data class LogEntry(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val plantId: Int,
    val userId: String = "",
    val action: String,
    val timestamp: Long = System.currentTimeMillis(),
    val notes: String = ""
)
