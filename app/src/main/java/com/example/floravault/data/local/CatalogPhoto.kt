package com.example.floravault.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "catalog_photos",
    foreignKeys = [ForeignKey(
        entity = CatalogSpecies::class,
        parentColumns = ["id"],
        childColumns = ["speciesId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("speciesId")]
)
data class CatalogPhoto(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val speciesId: Long,
    val userId: String = "",
    val photoUri: String,
    val dateTaken: Long = System.currentTimeMillis(),
    val locationLatitude: Double? = null,
    val locationLongitude: Double? = null,
    val locationName: String? = null,
    val isProfilePhoto: Boolean = false
)
