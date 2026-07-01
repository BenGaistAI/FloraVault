package com.example.floravault.data.local

import androidx.lifecycle.LiveData
import androidx.room.*

@Dao
interface PlantDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlant(plant: Plant): Long

    @Update
    suspend fun updatePlant(plant: Plant)

    @Delete
    suspend fun deletePlant(plant: Plant)

    @Query("SELECT * FROM plants WHERE userId = :userId ORDER BY dateAdded DESC")
    fun getAllPlants(userId: String): LiveData<List<Plant>>

    @Query("SELECT * FROM plants WHERE userId = :userId ORDER BY dateAdded DESC")
    suspend fun getAllPlantsSuspend(userId: String): List<Plant>

    @Query("SELECT * FROM plants WHERE id = :id AND userId = :userId LIMIT 1")
    suspend fun getPlantById(id: Int, userId: String): Plant?

    @Query("SELECT * FROM plants WHERE id = :id AND userId = :userId LIMIT 1")
    fun getPlantByIdLive(id: Int, userId: String): LiveData<Plant?>

    @Query("DELETE FROM plants WHERE userId = :userId")
    suspend fun deleteAllPlantsForUser(userId: String)

    @Query("DELETE FROM plants")
    suspend fun deleteAllPlants()

    @Query("SELECT * FROM plants WHERE groupId = :groupId AND userId = :userId ORDER BY dateAdded DESC")
    fun getPlantsByGroup(groupId: Long, userId: String): LiveData<List<Plant>>

    @Query("SELECT * FROM plants WHERE groupId = :groupId ORDER BY dateAdded DESC")
    suspend fun getPlantsByGroupSuspend(groupId: Long): List<Plant>

    @Query("UPDATE plants SET groupId = :groupId WHERE id IN (:ids)")
    suspend fun updateGroupForPlants(ids: List<Int>, groupId: Long?)
}
