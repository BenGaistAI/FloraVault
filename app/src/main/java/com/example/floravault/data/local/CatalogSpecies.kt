package com.example.floravault.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "catalog_species")
data class CatalogSpecies(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: String = "",
    val scientificName: String,
    val commonName: String = "",
    val familyName: String = "",
    val genusName: String = "",
    val profilePhotoUri: String = "",
    val dateFirstIdentified: Long = System.currentTimeMillis(),
    val locationLatitude: Double? = null,
    val locationLongitude: Double? = null,
    val locationName: String? = null,
    val inGarden: Boolean = false,
    val photoCount: Int = 0
)
