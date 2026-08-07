package com.example.floravault.data.repository

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.map
import com.example.floravault.data.local.CatalogDao
import com.example.floravault.data.local.CatalogPhoto
import com.example.floravault.data.local.CatalogSortOrder
import com.example.floravault.data.local.CatalogSpecies
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class CatalogRepository(private val dao: CatalogDao) {

    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val auth = FirebaseAuth.getInstance()
    private val dbRef = FirebaseDatabase.getInstance().reference

    init {
        auth.addAuthStateListener { firebaseAuth ->
            firebaseAuth.currentUser?.uid?.let { uid -> syncFromFirebase(uid) }
        }
    }

    fun getSpeciesForUser(userId: String): LiveData<List<CatalogSpecies>> = dao.getAllSpecies(userId)

    fun getSpeciesByIdLive(speciesId: Long): LiveData<CatalogSpecies?> = dao.getSpeciesByIdLive(speciesId)

    fun getPhotosForSpecies(speciesId: Long): LiveData<List<CatalogPhoto>> = dao.getPhotosForSpecies(speciesId)

    fun getAllSpeciesSorted(sortOrder: CatalogSortOrder): LiveData<List<CatalogSpecies>> {
        val uid = auth.currentUser?.uid ?: return MutableLiveData(emptyList())
        return dao.getAllSpecies(uid).map { it.applySort(sortOrder) }
    }

    suspend fun speciesExists(scientificName: String): Boolean {
        val uid = auth.currentUser?.uid ?: return false
        return dao.getSpeciesByScientificName(scientificName, uid) != null
    }

    // ── Write operations ─────────────────────────────────────────────────────

    suspend fun addToCatalog(
        scientificName: String,
        commonName: String,
        familyName: String,
        genusName: String,
        photoUri: String,
        latitude: Double?,
        longitude: Double?,
        locationName: String?,
        fromGarden: Boolean
    ): Long {
        val uid = auth.currentUser?.uid ?: return -1L
        if (scientificName.isBlank()) return -1L
        val now = System.currentTimeMillis()
        val existing = dao.getSpeciesByScientificName(scientificName, uid)
        val hasPhoto = photoUri.isNotBlank()

        return if (existing != null) {
            val becomesProfile = hasPhoto && existing.profilePhotoUri.isBlank()
            if (hasPhoto) {
                val photo = CatalogPhoto(
                    speciesId = existing.id,
                    userId = uid,
                    photoUri = photoUri,
                    dateTaken = now,
                    locationLatitude = latitude,
                    locationLongitude = longitude,
                    locationName = locationName,
                    isProfilePhoto = becomesProfile
                )
                val photoId = dao.insertPhoto(photo)
                pushPhotoToFirebase(photo.copy(id = photoId))
                dao.incrementPhotoCount(existing.id)
            }

            val updated = existing.copy(
                photoCount = existing.photoCount + (if (hasPhoto) 1 else 0),
                profilePhotoUri = if (becomesProfile) photoUri else existing.profilePhotoUri,
                inGarden = existing.inGarden || fromGarden
            )
            dao.updateSpecies(updated)
            pushSpeciesToFirebase(updated)
            existing.id
        } else {
            val species = CatalogSpecies(
                userId = uid,
                scientificName = scientificName,
                commonName = commonName,
                familyName = familyName,
                genusName = genusName,
                profilePhotoUri = if (hasPhoto) photoUri else "",
                dateFirstIdentified = now,
                locationLatitude = latitude,
                locationLongitude = longitude,
                locationName = locationName,
                inGarden = fromGarden,
                photoCount = if (hasPhoto) 1 else 0
            )
            val speciesId = dao.insertSpecies(species)
            val saved = species.copy(id = speciesId)
            pushSpeciesToFirebase(saved)

            if (hasPhoto) {
                val photo = CatalogPhoto(
                    speciesId = speciesId,
                    userId = uid,
                    photoUri = photoUri,
                    dateTaken = now,
                    locationLatitude = latitude,
                    locationLongitude = longitude,
                    locationName = locationName,
                    isProfilePhoto = true
                )
                val photoId = dao.insertPhoto(photo)
                pushPhotoToFirebase(photo.copy(id = photoId))
            }
            speciesId
        }
    }

    suspend fun setProfilePhoto(speciesId: Long, photoUri: String) {
        dao.clearProfilePhotoFlags(speciesId)
        dao.setProfilePhotoFlagByUri(speciesId, photoUri)
        dao.updateProfilePhoto(speciesId, photoUri)
        val species = dao.getSpeciesById(speciesId) ?: return
        pushSpeciesToFirebase(species)
    }

    suspend fun deletePhoto(photo: CatalogPhoto) {
        dao.deletePhoto(photo)
        removePhotoFromFirebase(photo)
        dao.decrementPhotoCount(photo.speciesId)

        val remaining = dao.getPhotosForSpeciesSuspend(photo.speciesId)
        if (remaining.isEmpty()) {
            dao.getSpeciesById(photo.speciesId)?.let { deleteSpecies(it) }
        } else if (photo.isProfilePhoto) {
            setProfilePhoto(photo.speciesId, remaining.first().photoUri)
        }
    }

    suspend fun deleteSpecies(species: CatalogSpecies) {
        val photos = dao.getPhotosForSpeciesSuspend(species.id)
        photos.forEach { photo ->
            dao.deletePhoto(photo)
            removePhotoFromFirebase(photo)
        }
        dao.deleteSpecies(species)
        auth.currentUser?.uid?.let { uid ->
            speciesRef(uid).child(species.id.toString()).removeValue()
        }
    }

    suspend fun clearCatalogForUser(uid: String) {
        dao.deleteAllPhotosForUser(uid)
        dao.deleteAllSpeciesForUser(uid)
    }

    // ── Firebase helpers ──────────────────────────────────────────────────────

    private fun speciesRef(uid: String) =
        dbRef.child("users").child(uid).child("catalog").child("species")

    private fun photosRef(uid: String) =
        dbRef.child("users").child(uid).child("catalog").child("photos")

    private fun pushSpeciesToFirebase(species: CatalogSpecies) {
        auth.currentUser?.uid?.let { uid ->
            speciesRef(uid).child(species.id.toString()).setValue(species.toMap())
        }
    }

    private fun pushPhotoToFirebase(photo: CatalogPhoto) {
        auth.currentUser?.uid?.let { uid ->
            photosRef(uid).child(photo.id.toString()).setValue(photo.toMap())
        }
    }

    private fun removePhotoFromFirebase(photo: CatalogPhoto) {
        auth.currentUser?.uid?.let { uid ->
            photosRef(uid).child(photo.id.toString()).removeValue()
        }
    }

    private fun syncFromFirebase(uid: String) {
        speciesRef(uid).get().addOnSuccessListener { snapshot ->
            if (!snapshot.hasChildren()) return@addOnSuccessListener
            val speciesList = snapshot.children.mapNotNull { it.toCatalogSpecies(uid) }
            repoScope.launch {
                dao.deleteAllSpeciesForUser(uid)
                speciesList.forEach { dao.insertSpecies(it) }
            }
        }
        photosRef(uid).get().addOnSuccessListener { snapshot ->
            if (!snapshot.hasChildren()) return@addOnSuccessListener
            val photosList = snapshot.children.mapNotNull { it.toCatalogPhoto(uid) }
            repoScope.launch {
                dao.deleteAllPhotosForUser(uid)
                photosList.forEach { dao.insertPhoto(it) }
            }
        }
    }

    // ── Serialisation ─────────────────────────────────────────────────────────

    private fun DataSnapshot.toCatalogSpecies(uid: String): CatalogSpecies? {
        return try {
            val id = (child("id").value as? Number)?.toLong() ?: return null
            val scientificName = child("scientificName").getValue(String::class.java)
                ?.takeIf { it.isNotEmpty() } ?: return null
            CatalogSpecies(
                id = id,
                userId = uid,
                scientificName = scientificName,
                commonName = child("commonName").getValue(String::class.java) ?: "",
                familyName = child("familyName").getValue(String::class.java) ?: "",
                genusName = child("genusName").getValue(String::class.java) ?: "",
                profilePhotoUri = child("profilePhotoUri").getValue(String::class.java) ?: "",
                dateFirstIdentified = (child("dateFirstIdentified").value as? Number)?.toLong()
                    ?: System.currentTimeMillis(),
                locationLatitude = (child("locationLatitude").value as? Number)?.toDouble(),
                locationLongitude = (child("locationLongitude").value as? Number)?.toDouble(),
                locationName = child("locationName").getValue(String::class.java),
                inGarden = child("inGarden").getValue(Boolean::class.java) ?: false,
                photoCount = (child("photoCount").value as? Number)?.toInt() ?: 0
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun DataSnapshot.toCatalogPhoto(uid: String): CatalogPhoto? {
        return try {
            val id = (child("id").value as? Number)?.toLong() ?: return null
            val speciesId = (child("speciesId").value as? Number)?.toLong() ?: return null
            val photoUri = child("photoUri").getValue(String::class.java)
                ?.takeIf { it.isNotEmpty() } ?: return null
            CatalogPhoto(
                id = id,
                speciesId = speciesId,
                userId = uid,
                photoUri = photoUri,
                dateTaken = (child("dateTaken").value as? Number)?.toLong()
                    ?: System.currentTimeMillis(),
                locationLatitude = (child("locationLatitude").value as? Number)?.toDouble(),
                locationLongitude = (child("locationLongitude").value as? Number)?.toDouble(),
                locationName = child("locationName").getValue(String::class.java),
                isProfilePhoto = child("isProfilePhoto").getValue(Boolean::class.java) ?: false
            )
        } catch (_: Exception) {
            null
        }
    }
}

private fun List<CatalogSpecies>.applySort(order: CatalogSortOrder): List<CatalogSpecies> = when (order) {
    CatalogSortOrder.RECENT_FIRST -> sortedByDescending { it.dateFirstIdentified }
    CatalogSortOrder.NAME_ASC -> sortedBy { it.scientificName.lowercase() }
    CatalogSortOrder.NAME_DESC -> sortedByDescending { it.scientificName.lowercase() }
    CatalogSortOrder.COMMON_NAME_ASC -> sortedBy { it.commonName.lowercase() }
}

private fun CatalogSpecies.toMap(): Map<String, Any?> = mapOf(
    "id" to id,
    "userId" to userId,
    "scientificName" to scientificName,
    "commonName" to commonName,
    "familyName" to familyName,
    "genusName" to genusName,
    "profilePhotoUri" to profilePhotoUri,
    "dateFirstIdentified" to dateFirstIdentified,
    "locationLatitude" to locationLatitude,
    "locationLongitude" to locationLongitude,
    "locationName" to locationName,
    "inGarden" to inGarden,
    "photoCount" to photoCount
)

private fun CatalogPhoto.toMap(): Map<String, Any?> = mapOf(
    "id" to id,
    "speciesId" to speciesId,
    "userId" to userId,
    "photoUri" to photoUri,
    "dateTaken" to dateTaken,
    "locationLatitude" to locationLatitude,
    "locationLongitude" to locationLongitude,
    "locationName" to locationName,
    "isProfilePhoto" to isProfilePhoto
)
