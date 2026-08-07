package com.example.floravault.ui.catalog

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MediatorLiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.floravault.data.local.CatalogSpecies
import com.example.floravault.data.local.Plant
import com.example.floravault.data.local.displayName
import com.example.floravault.data.repository.CatalogRepository
import com.example.floravault.data.repository.PlantRepository
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch

data class GardenPlantCatalogState(
    val plant: Plant,
    val isInCatalog: Boolean
)

class AddFromGardenViewModel(
    application: Application,
    private val plantRepository: PlantRepository,
    private val catalogRepository: CatalogRepository
) : AndroidViewModel(application) {

    private val uid = FirebaseAuth.getInstance().currentUser?.uid.orEmpty()

    val allGardenPlants: LiveData<List<Plant>> = plantRepository.getPlantsForUser(uid)
    val allCatalogSpecies: LiveData<List<CatalogSpecies>> = catalogRepository.getSpeciesForUser(uid)

    private val _searchQuery = MutableLiveData("")

    val gardenPlantStates: LiveData<List<GardenPlantCatalogState>> =
        MediatorLiveData<List<GardenPlantCatalogState>>().also { mediator ->
            fun refresh() {
                val plants = allGardenPlants.value ?: emptyList()
                val species = allCatalogSpecies.value ?: emptyList()
                val cataloged = species.map { it.scientificName.trim().lowercase() }.toSet()
                val query = _searchQuery.value.orEmpty().trim()
                val filtered = if (query.isBlank()) {
                    plants
                } else {
                    plants.filter {
                        it.displayName().contains(query, ignoreCase = true) ||
                            it.species.contains(query, ignoreCase = true)
                    }
                }
                mediator.value = filtered.map { plant ->
                    GardenPlantCatalogState(
                        plant = plant,
                        isInCatalog = plant.species.isNotBlank() &&
                            plant.species.trim().lowercase() in cataloged
                    )
                }
            }
            mediator.addSource(allGardenPlants) { refresh() }
            mediator.addSource(allCatalogSpecies) { refresh() }
            mediator.addSource(_searchQuery) { refresh() }
        }

    fun addPlantToCatalog(plant: Plant) = viewModelScope.launch {
        catalogRepository.addToCatalog(
            scientificName = plant.species,
            commonName = plant.species,
            familyName = "",
            genusName = "",
            photoUri = plant.photoUri,
            latitude = null,
            longitude = null,
            locationName = null,
            fromGarden = true
        )
    }

    fun filterPlants(query: String) {
        _searchQuery.value = query
    }

    fun findCatalogSpeciesId(plant: Plant): Long? =
        allCatalogSpecies.value?.firstOrNull {
            it.scientificName.trim().equals(plant.species.trim(), ignoreCase = true)
        }?.id

    class Factory(
        private val application: Application,
        private val plantRepository: PlantRepository,
        private val catalogRepository: CatalogRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            AddFromGardenViewModel(application, plantRepository, catalogRepository) as T
    }
}
