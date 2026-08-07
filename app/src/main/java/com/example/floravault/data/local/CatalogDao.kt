package com.example.floravault.data.local

import androidx.lifecycle.LiveData
import androidx.room.*

@Dao
interface CatalogDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSpecies(species: CatalogSpecies): Long

    @Update
    suspend fun updateSpecies(species: CatalogSpecies)

    @Delete
    suspend fun deleteSpecies(species: CatalogSpecies)

    @Query("SELECT * FROM catalog_species WHERE id = :id LIMIT 1")
    suspend fun getSpeciesById(id: Long): CatalogSpecies?

    @Query("SELECT * FROM catalog_species WHERE id = :id LIMIT 1")
    fun getSpeciesByIdLive(id: Long): LiveData<CatalogSpecies?>

    @Query("SELECT * FROM catalog_species WHERE scientificName = :name COLLATE NOCASE AND userId = :userId LIMIT 1")
    suspend fun getSpeciesByScientificName(name: String, userId: String): CatalogSpecies?

    @Query("SELECT * FROM catalog_species WHERE userId = :userId ORDER BY dateFirstIdentified DESC")
    fun getAllSpecies(userId: String): LiveData<List<CatalogSpecies>>

    @Query("DELETE FROM catalog_species WHERE userId = :userId")
    suspend fun deleteAllSpeciesForUser(userId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPhoto(photo: CatalogPhoto): Long

    @Delete
    suspend fun deletePhoto(photo: CatalogPhoto)

    @Query("SELECT * FROM catalog_photos WHERE speciesId = :speciesId ORDER BY dateTaken DESC")
    fun getPhotosForSpecies(speciesId: Long): LiveData<List<CatalogPhoto>>

    @Query("SELECT * FROM catalog_photos WHERE speciesId = :speciesId ORDER BY dateTaken DESC")
    suspend fun getPhotosForSpeciesSuspend(speciesId: Long): List<CatalogPhoto>

    @Query("DELETE FROM catalog_photos WHERE userId = :userId")
    suspend fun deleteAllPhotosForUser(userId: String)

    @Query("UPDATE catalog_species SET profilePhotoUri = :photoUri WHERE id = :speciesId")
    suspend fun updateProfilePhoto(speciesId: Long, photoUri: String)

    @Query("UPDATE catalog_photos SET isProfilePhoto = 0 WHERE speciesId = :speciesId")
    suspend fun clearProfilePhotoFlags(speciesId: Long)

    @Query("UPDATE catalog_photos SET isProfilePhoto = 1 WHERE speciesId = :speciesId AND photoUri = :photoUri")
    suspend fun setProfilePhotoFlagByUri(speciesId: Long, photoUri: String)

    @Query("UPDATE catalog_species SET photoCount = photoCount + 1 WHERE id = :speciesId")
    suspend fun incrementPhotoCount(speciesId: Long)

    @Query("UPDATE catalog_species SET photoCount = CASE WHEN photoCount > 0 THEN photoCount - 1 ELSE 0 END WHERE id = :speciesId")
    suspend fun decrementPhotoCount(speciesId: Long)
}
