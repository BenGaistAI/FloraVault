package com.example.floravault.ui.marketplace

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.example.floravault.data.local.CachedStore
import com.example.floravault.data.local.PlantDatabase
import com.example.floravault.data.repository.SuppliesRepository
import kotlinx.coroutines.launch

enum class SortOrder { NEAREST, HIGHEST_RATED, OPEN_NOW }

class StoreResultsViewModel(application: Application) : AndroidViewModel(application) {

    private val db = PlantDatabase.getInstance(application)
    private val suppliesRepository = SuppliesRepository(application, db.suppliesCacheDao())

    private var userLat = 0.0
    private var userLng = 0.0
    private var rawStores: List<CachedStore> = emptyList()

    private val _stores = MutableLiveData<List<CachedStore>>(emptyList())
    val stores: LiveData<List<CachedStore>> = _stores

    private val _sortOrder = MutableLiveData(SortOrder.NEAREST)
    val sortOrder: LiveData<SortOrder> = _sortOrder

    fun setStores(stores: List<CachedStore>, latitude: Double, longitude: Double) {
        rawStores = stores
        userLat = latitude
        userLng = longitude
        applySort()
    }

    fun distanceKmFor(store: CachedStore): Double =
        SuppliesViewModel.distanceKm(userLat, userLng, store.latitude, store.longitude)

    fun sortBy(order: SortOrder) {
        _sortOrder.value = order
        applySort()
    }

    fun loadMissingDetails(store: CachedStore) {
        if (store.phoneNumber != null && store.website != null) return
        viewModelScope.launch {
            val details = suppliesRepository.getStoreDetails(store.placeId) ?: return@launch
            rawStores = rawStores.map {
                if (it.placeId == store.placeId) {
                    it.copy(
                        phoneNumber = details.phoneNumber ?: it.phoneNumber,
                        website = details.website ?: it.website,
                        isOpen = details.isOpen ?: it.isOpen
                    )
                } else it
            }
            applySort()
        }
    }

    private fun applySort() {
        _stores.value = when (_sortOrder.value) {
            SortOrder.HIGHEST_RATED -> rawStores.sortedByDescending { it.rating }
            SortOrder.OPEN_NOW -> rawStores.sortedByDescending { it.isOpen == true }
            else -> rawStores.sortedBy { distanceKmFor(it) }
        }
    }
}
