package com.example.floravault.ui.home

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MediatorLiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.map
import androidx.lifecycle.switchMap
import androidx.lifecycle.viewModelScope
import com.example.floravault.data.local.Plant
import com.example.floravault.data.local.PlantDatabase
import com.example.floravault.data.local.PlantGroup
import com.example.floravault.data.repository.PlantRepository
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch

enum class SortOrder(val key: String, val label: String) {
    DATE_DESC("DATE_DESC", "Newest first"),
    DATE_ASC("DATE_ASC", "Oldest first"),
    NAME_ASC("NAME_ASC", "Name A→Z"),
    NAME_DESC("NAME_DESC", "Name Z→A");

    companion object {
        fun fromKey(key: String?) = entries.find { it.key == key } ?: DATE_DESC
    }
}

class HomeViewModel(application: Application) : AndroidViewModel(application) {

    private val auth = FirebaseAuth.getInstance()

    private val db = PlantDatabase.getInstance(application)
    val repository = PlantRepository(db.plantDao(), db.logEntryDao(), db.plantGroupDao())

    private val prefs = application.getSharedPreferences("floravault_prefs", Context.MODE_PRIVATE)

    private val _currentUid = MutableLiveData<String?>(auth.currentUser?.uid)

    // Raw plant list from Room (unordered)
    val allPlants: LiveData<List<Plant>> = _currentUid.switchMap { uid ->
        if (uid != null) repository.getPlantsForUser(uid)
        else MutableLiveData(emptyList())
    }

    val allGroups: LiveData<List<PlantGroup>> = _currentUid.switchMap { uid ->
        if (uid != null) repository.getGroupsForUser(uid)
        else MutableLiveData(emptyList())
    }

    val groupMap: LiveData<Map<Long, PlantGroup>> = allGroups.map { groups ->
        groups.associateBy { it.id }
    }

    // ── Sort state ────────────────────────────────────────────────────────────

    private val _currentSortOrder = MutableLiveData(
        SortOrder.fromKey(prefs.getString(PREF_SORT_KEY, SortOrder.DATE_DESC.key))
    )
    val currentSortOrder: LiveData<SortOrder> = _currentSortOrder

    // Sorted list — auto-updates when either the plant list or sort order changes
    val sortedPlants: LiveData<List<Plant>> = MediatorLiveData<List<Plant>>().also { mediator ->
        mediator.addSource(allPlants) { plants ->
            mediator.value = plants.applySort(_currentSortOrder.value ?: SortOrder.DATE_DESC)
        }
        mediator.addSource(_currentSortOrder) { order ->
            mediator.value = (allPlants.value ?: emptyList()).applySort(order)
        }
    }

    // ── Selection state ───────────────────────────────────────────────────────

    private val _selectedPlantIds = MutableLiveData<Set<Int>>(emptySet())
    val selectedPlantIds: LiveData<Set<Int>> = _selectedPlantIds

    private val _isSelectionMode = MutableLiveData(false)
    val isSelectionMode: LiveData<Boolean> = _isSelectionMode

    // ── Auth ──────────────────────────────────────────────────────────────────

    init {
        auth.addAuthStateListener { fa ->
            _currentUid.postValue(fa.currentUser?.uid)
        }
    }

    // ── Plant CRUD ────────────────────────────────────────────────────────────

    fun insertPlant(plant: Plant) = viewModelScope.launch { repository.insertPlant(plant) }
    fun updatePlant(plant: Plant) = viewModelScope.launch { repository.updatePlant(plant) }
    fun deletePlant(plant: Plant) = viewModelScope.launch { repository.deletePlant(plant) }
    fun logActivity(plantId: Int, action: String) = viewModelScope.launch {
        repository.logActivity(plantId, action)
    }

    // ── Sort operations ───────────────────────────────────────────────────────

    fun setSortOrder(order: SortOrder) {
        _currentSortOrder.value = order
        prefs.edit().putString(PREF_SORT_KEY, order.key).apply()
    }

    // ── Selection operations ──────────────────────────────────────────────────

    fun enterSelectionMode(plantId: Int) {
        _isSelectionMode.value = true
        _selectedPlantIds.value = setOf(plantId)
    }

    fun toggleSelection(plantId: Int) {
        val current = _selectedPlantIds.value ?: emptySet()
        _selectedPlantIds.value = if (plantId in current) current - plantId else current + plantId
    }

    fun selectAll() {
        _selectedPlantIds.value = allPlants.value?.map { it.id }?.toSet() ?: emptySet()
    }

    fun clearSelection() {
        _selectedPlantIds.value = emptySet()
        _isSelectionMode.value = false
    }

    fun deleteSelected() = viewModelScope.launch {
        val ids = _selectedPlantIds.value ?: return@launch
        val plants = allPlants.value?.filter { it.id in ids } ?: return@launch
        clearSelection()
        plants.forEach { repository.deletePlant(it) }
    }

    // ── Group operations ──────────────────────────────────────────────────────

    fun createGroupAndAssignSelected(name: String, colorHex: String) = viewModelScope.launch {
        val groupId = repository.insertGroup(name, colorHex)
        if (groupId > 0) {
            val ids = _selectedPlantIds.value?.toList().orEmpty()
            if (ids.isNotEmpty()) repository.assignGroup(ids, groupId)
        }
        clearSelection()
    }

    fun assignSelectedToGroup(groupId: Long) = viewModelScope.launch {
        val ids = (_selectedPlantIds.value ?: return@launch).toList()
        if (ids.isEmpty()) return@launch
        repository.assignGroup(ids, groupId)
        clearSelection()
    }

    fun removeSelectedFromGroup() = viewModelScope.launch {
        val ids = (_selectedPlantIds.value ?: return@launch).toList()
        repository.assignGroup(ids, null)
        clearSelection()
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private fun List<Plant>.applySort(order: SortOrder): List<Plant> = when (order) {
        SortOrder.NAME_ASC  -> sortedBy { it.name.lowercase() }
        SortOrder.NAME_DESC -> sortedByDescending { it.name.lowercase() }
        SortOrder.DATE_DESC -> sortedByDescending { it.dateAdded }
        SortOrder.DATE_ASC  -> sortedBy { it.dateAdded }
    }

    companion object {
        private const val PREF_SORT_KEY = "plant_sort_order"
    }
}
