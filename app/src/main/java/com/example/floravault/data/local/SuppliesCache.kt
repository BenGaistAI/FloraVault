package com.example.floravault.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "supplies_cache", indices = [Index(value = ["userId"], unique = true)])
data class SuppliesCache(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: String = "",
    val gardenHash: String = "",
    val suggestionsJson: String = "",
    val lastUpdated: Long = System.currentTimeMillis()
)
