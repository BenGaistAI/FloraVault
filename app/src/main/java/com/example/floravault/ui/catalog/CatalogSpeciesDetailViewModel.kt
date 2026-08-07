package com.example.floravault.ui.catalog

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.floravault.data.local.CatalogPhoto
import com.example.floravault.data.local.CatalogSpecies
import com.example.floravault.data.repository.CatalogRepository
import kotlinx.coroutines.launch

class CatalogSpeciesDetailViewModel(
    application: Application,
    private val repository: CatalogRepository,
    val speciesId: Long
) : AndroidViewModel(application) {

    val species: LiveData<CatalogSpecies?> = repository.getSpeciesByIdLive(speciesId)
    val photos: LiveData<List<CatalogPhoto>> = repository.getPhotosForSpecies(speciesId)

    fun setProfilePhoto(photo: CatalogPhoto) = viewModelScope.launch {
        repository.setProfilePhoto(photo.speciesId, photo.photoUri)
    }

    fun deletePhoto(photo: CatalogPhoto) = viewModelScope.launch {
        repository.deletePhoto(photo)
    }

    fun deleteSpecies() = viewModelScope.launch {
        species.value?.let { repository.deleteSpecies(it) }
    }

    fun addPhoto(photoUri: String, latitude: Double? = null, longitude: Double? = null, locationName: String? = null) {
        val sp = species.value ?: return
        viewModelScope.launch {
            repository.addToCatalog(
                scientificName = sp.scientificName,
                commonName = sp.commonName,
                familyName = sp.familyName,
                genusName = sp.genusName,
                photoUri = photoUri,
                latitude = latitude,
                longitude = longitude,
                locationName = locationName,
                fromGarden = sp.inGarden
            )
        }
    }

    class Factory(
        private val application: Application,
        private val repository: CatalogRepository,
        private val speciesId: Long
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            CatalogSpeciesDetailViewModel(application, repository, speciesId) as T
    }
}
