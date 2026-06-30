package com.example.floravault.data.local

import androidx.lifecycle.LiveData
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface LogEntryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(entry: LogEntry): Long

    @Query("SELECT * FROM log_entries WHERE plantId = :plantId AND userId = :userId ORDER BY timestamp DESC")
    fun getLogsForPlant(plantId: Int, userId: String): LiveData<List<LogEntry>>

    @Query("SELECT * FROM log_entries WHERE plantId = :plantId AND userId = :userId ORDER BY timestamp DESC LIMIT :limit")
    fun getRecentLogsForPlant(plantId: Int, userId: String, limit: Int): LiveData<List<LogEntry>>

    @Query("DELETE FROM log_entries WHERE plantId = :plantId")
    suspend fun deleteLogsForPlant(plantId: Int)

    @Query("DELETE FROM log_entries WHERE userId = :userId")
    suspend fun deleteAllLogsForUser(userId: String)
}
