package com.example.floravault.data.local

import androidx.lifecycle.LiveData
import androidx.room.*

@Dao
interface PlantGroupDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroup(group: PlantGroup): Long

    @Update
    suspend fun updateGroup(group: PlantGroup)

    @Delete
    suspend fun deleteGroup(group: PlantGroup)

    @Query("SELECT * FROM plant_groups WHERE userId = :userId ORDER BY createdAt DESC")
    fun getAllGroups(userId: String): LiveData<List<PlantGroup>>

    @Query("SELECT * FROM plant_groups WHERE userId = :userId ORDER BY createdAt DESC")
    suspend fun getAllGroupsSuspend(userId: String): List<PlantGroup>

    @Query("SELECT * FROM plant_groups WHERE id = :id LIMIT 1")
    suspend fun getGroupById(id: Long): PlantGroup?
}
