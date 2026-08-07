package com.example.floravault.ui.catalog

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MediatorLiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.map
import androidx.lifecycle.switchMap
import com.example.floravault.data.local.CatalogSortOrder
import com.example.floravault.data.local.CatalogSpecies
import com.example.floravault.data.local.PlantDatabase
import com.example.floravault.data.repository.CatalogRepository

class CatalogViewModel(application: Application) : AndroidViewModel(application) {

    private val db = PlantDatabase.getInstance(application)
    val repository = CatalogRepository(db.catalogDao())
    private val prefs = application.getSharedPreferences("floravault_prefs", Context.MODE_PRIVATE)

    private val _sortOrder = MutableLiveData(
        CatalogSortOrder.fromKey(prefs.getString(PREF_SORT_KEY, CatalogSortOrder.RECENT_FIRST.key))
    )
    val sortOrder: LiveData<CatalogSortOrder> = _sortOrder

    private val _searchQuery = MutableLiveData("")
    val searchQuery: LiveData<String> = _searchQuery

    private val sortedSpecies: LiveData<List<CatalogSpecies>> = _sortOrder.switchMap { order ->
        repository.getAllSpeciesSorted(order)
    }

    val allSpecies: LiveData<List<CatalogSpecies>> = MediatorLiveData<List<CatalogSpecies>>().also { mediator ->
        fun refresh() {
            val list = sortedSpecies.value ?: emptyList()
            val query = _searchQuery.value.orEmpty().trim()
            mediator.value = if (query.isBlank()) {
                list
            } else {
                list.filter {
                    it.scientificName.contains(query, ignoreCase = true) ||
                        it.commonName.contains(query, ignoreCase = true)
                }
            }
        }
        mediator.addSource(sortedSpecies) { refresh() }
        mediator.addSource(_searchQuery) { refresh() }
    }

    val totalSpecies: LiveData<Int> = sortedSpecies.map { it.size }
    val speciesInGarden: LiveData<Int> = sortedSpecies.map { list -> list.count { it.inGarden } }

    fun setSortOrder(order: CatalogSortOrder) {
        _sortOrder.value = order
        prefs.edit().putString(PREF_SORT_KEY, order.key).apply()
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    companion object {
        private const val PREF_SORT_KEY = "catalog_sort_order"
    }
}
