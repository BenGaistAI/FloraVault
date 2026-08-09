package com.example.floravault.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface SuppliesCacheDao {
    @Query("SELECT * FROM supplies_cache WHERE userId = :userId LIMIT 1")
    suspend fun getSuggestionsForUser(userId: String): SuppliesCache?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(cache: SuppliesCache)

    @Query("DELETE FROM supplies_cache WHERE userId = :userId")
    suspend fun deleteForUser(userId: String)
}
