package com.example.floravault.ui.marketplace

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.example.floravault.BuildConfig
import com.example.floravault.data.local.CachedStore
import com.example.floravault.data.local.GardenSuggestion
import com.example.floravault.data.local.PlantDatabase
import com.example.floravault.data.remote.AiService
import com.example.floravault.data.repository.SuppliesRepository
import com.example.floravault.location.CatalogLocationHelper
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

sealed class SuppliesUiState {
    object Loading : SuppliesUiState()
    data class Success(
        val suggestions: List<GardenSuggestion>,
        val isFromCache: Boolean,
        val isStale: Boolean = false
    ) : SuppliesUiState()
    data class Error(val message: String) : SuppliesUiState()
}

sealed class SearchUiState {
    object Idle : SearchUiState()
    object Loading : SearchUiState()
    data class Success(val stores: List<CachedStore>) : SearchUiState()
    data class Error(val message: String) : SearchUiState()
}

class SuppliesViewModel(application: Application) : AndroidViewModel(application) {

    private val db = PlantDatabase.getInstance(application)
    private val suppliesRepository = SuppliesRepository(application, db.suppliesCacheDao())
    private val auth = FirebaseAuth.getInstance()

    private val _suggestionsState = MutableLiveData<SuppliesUiState>(SuppliesUiState.Loading)
    val suggestionsState: LiveData<SuppliesUiState> = _suggestionsState

    private val _searchState = MutableLiveData<SearchUiState>(SearchUiState.Idle)
    val searchState: LiveData<SearchUiState> = _searchState

    // Success/Error are one-shot triggers (navigate, show snackbar) — must be reset back to
    // Idle once handled, otherwise a fresh observer (e.g. after returning from Store Results
    // and MarketplaceFragment's view being recreated) gets the stale value redelivered by
    // LiveData and immediately re-fires the navigation/snackbar.
    fun resetSearchState() {
        _searchState.value = SearchUiState.Idle
    }

    private val _currentSearchTerm = MutableLiveData("")
    val currentSearchTerm: LiveData<String> = _currentSearchTerm

    private val _locationAvailable = MutableLiveData(true)
    val locationAvailable: LiveData<Boolean> = _locationAvailable

    /** Lat/lng resolved for the most recent successful search — needed by StoreResultsFragment for distance/sorting. */
    var lastSearchLocation: Pair<Double, Double>? = null
        private set

    init {
        AiService.init(BuildConfig.OPENAI_API_KEY)
        loadSuggestions()
    }

    fun loadSuggestions(forceRefresh: Boolean = false) {
        val uid = auth.currentUser?.uid ?: run {
            _suggestionsState.value = SuppliesUiState.Error("Not signed in")
            return
        }
        _suggestionsState.value = SuppliesUiState.Loading
        viewModelScope.launch {
            try {
                val plants = db.plantDao().getAllPlantsSuspend(uid)
                val result = suppliesRepository.getGardenSuggestions(uid, plants, forceRefresh)
                _suggestionsState.postValue(
                    SuppliesUiState.Success(result.suggestions, result.isFromCache, result.isStale)
                )
            } catch (e: Exception) {
                _suggestionsState.postValue(
                    SuppliesUiState.Error(e.localizedMessage ?: "Failed to load suggestions")
                )
            }
        }
    }

    fun searchForProduct(searchTerm: String) {
        if (searchTerm.isBlank()) return
        _currentSearchTerm.value = searchTerm
        _searchState.value = SearchUiState.Loading

        viewModelScope.launch {
            val context = getApplication<Application>()
            if (!CatalogLocationHelper.hasLocationPermission(context)) {
                _locationAvailable.postValue(false)
                _searchState.postValue(SearchUiState.Error("Location access is needed to find nearby stores"))
                return@launch
            }
            _locationAvailable.postValue(true)

            val latLng = CatalogLocationHelper.getCurrentLatLng(context)
            if (latLng == null) {
                _searchState.postValue(
                    SearchUiState.Error("Couldn't determine your location — make sure location is turned on")
                )
                return@launch
            }
            lastSearchLocation = latLng

            try {
                val mapping = suppliesRepository.getStoreMapping(searchTerm)
                val allStores = mutableListOf<CachedStore>()
                for ((index, storeType) in mapping.storeTypes.withIndex()) {
                    val query = mapping.searchQueries.getOrNull(index) ?: "$storeType near me"
                    allStores += suppliesRepository.searchNearbyStores(
                        searchQuery = query,
                        latitude = latLng.first,
                        longitude = latLng.second,
                        storeType = storeType
                    )
                }
                val sorted = allStores
                    .distinctBy { it.placeId }
                    .sortedBy { distanceKm(latLng.first, latLng.second, it.latitude, it.longitude) }
                _searchState.postValue(SearchUiState.Success(sorted))
            } catch (e: Exception) {
                _searchState.postValue(SearchUiState.Error(e.localizedMessage ?: "Search failed"))
            }
        }
    }

    fun loadStoreDetails(store: CachedStore) {
        viewModelScope.launch {
            val details = suppliesRepository.getStoreDetails(store.placeId) ?: return@launch
            val current = (_searchState.value as? SearchUiState.Success)?.stores ?: return@launch
            val updated = current.map {
                if (it.placeId == store.placeId) {
                    it.copy(
                        phoneNumber = details.phoneNumber ?: it.phoneNumber,
                        website = details.website ?: it.website,
                        isOpen = details.isOpen ?: it.isOpen
                    )
                } else it
            }
            _searchState.postValue(SearchUiState.Success(updated))
        }
    }

    companion object {
        fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val r = 6371.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = sin(dLat / 2).pow(2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
            val c = 2 * atan2(sqrt(a), sqrt(1 - a))
            return r * c
        }
    }
}
