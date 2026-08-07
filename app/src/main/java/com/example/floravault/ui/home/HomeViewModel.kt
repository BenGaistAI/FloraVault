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
import com.example.floravault.data.local.displayName
import com.example.floravault.data.repository.CatalogRepository
import com.example.floravault.data.repository.PlantRepository
import com.example.floravault.notifications.ReminderScheduler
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
    val catalogRepository = CatalogRepository(db.catalogDao())
    private val prefs = application.getSharedPreferences("floravault_prefs", Context.MODE_PRIVATE)

    private val _currentUid = MutableLiveData<String?>(auth.currentUser?.uid)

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

    // ── Sort ──────────────────────────────────────────────────────────────────

    private val _currentSortOrder = MutableLiveData(
        SortOrder.fromKey(prefs.getString(PREF_SORT_KEY, SortOrder.DATE_DESC.key))
    )
    val currentSortOrder: LiveData<SortOrder> = _currentSortOrder

    val sortedPlants: LiveData<List<Plant>> = MediatorLiveData<List<Plant>>().also { mediator ->
        mediator.addSource(allPlants) { plants ->
            mediator.value = plants.applySort(_currentSortOrder.value ?: SortOrder.DATE_DESC)
        }
        mediator.addSource(_currentSortOrder) { order ->
            mediator.value = (allPlants.value ?: emptyList()).applySort(order)
        }
    }

    // ── Selection ─────────────────────────────────────────────────────────────

    private val _selectedPlantIds = MutableLiveData<Set<Int>>(emptySet())
    val selectedPlantIds: LiveData<Set<Int>> = _selectedPlantIds

    private val _isSelectionMode = MutableLiveData(false)
    val isSelectionMode: LiveData<Boolean> = _isSelectionMode

    // Emits the shared group ID when every selected plant belongs to the same group, else null.
    val selectedGroupId: LiveData<Long?> = MediatorLiveData<Long?>().also { mediator ->
        fun refresh() {
            val ids = _selectedPlantIds.value ?: emptySet()
            val selected = allPlants.value?.filter { it.id in ids } ?: emptyList()
            val groupIds = selected.mapNotNull { it.groupId }.toSet()
            mediator.value = if (selected.isNotEmpty() && groupIds.size == 1) groupIds.first() else null
        }
        mediator.addSource(allPlants) { refresh() }
        mediator.addSource(_selectedPlantIds) { refresh() }
    }

    // ── Last inserted plant (used by AddPlantFragment to schedule reminder) ──

    private val _lastInsertedPlant = MutableLiveData<Plant?>()
    val lastInsertedPlant: LiveData<Plant?> = _lastInsertedPlant

    fun clearLastInsertedPlant() { _lastInsertedPlant.value = null }

    // ── Photo editor result ───────────────────────────────────────────────────

    private val _pendingEditedPhotoPath = MutableLiveData<String?>(null)
    val pendingEditedPhotoPath: LiveData<String?> = _pendingEditedPhotoPath

    fun setPendingEditedPhotoPath(path: String?) { _pendingEditedPhotoPath.value = path }

    // ── Auth ──────────────────────────────────────────────────────────────────

    init {
        auth.addAuthStateListener { fa -> _currentUid.postValue(fa.currentUser?.uid) }
    }

    // ── Plant CRUD ────────────────────────────────────────────────────────────

    fun insertPlant(plant: Plant) = viewModelScope.launch {
        val id = repository.insertPlant(plant)
        if (id > 0) _lastInsertedPlant.postValue(plant.copy(id = id))
    }

    fun updatePlant(plant: Plant) = viewModelScope.launch { repository.updatePlant(plant) }
    fun deletePlant(plant: Plant) = viewModelScope.launch { repository.deletePlant(plant) }
    fun logActivity(plantId: Int, action: String) = viewModelScope.launch {
        repository.logActivity(plantId, action)
    }

    // ── Catalog ───────────────────────────────────────────────────────────────

    fun addToCatalog(
        scientificName: String,
        commonName: String,
        photoUri: String,
        fromGarden: Boolean,
        familyName: String = "",
        genusName: String = "",
        latitude: Double? = null,
        longitude: Double? = null,
        locationName: String? = null,
        onComplete: (isNewSpecies: Boolean, speciesLabel: String) -> Unit = { _, _ -> }
    ) {
        if (scientificName.isBlank()) return
        viewModelScope.launch {
            val existedBefore = catalogRepository.speciesExists(scientificName)
            catalogRepository.addToCatalog(
                scientificName, commonName, familyName, genusName,
                photoUri, latitude, longitude, locationName, fromGarden
            )
            onComplete(!existedBefore, commonName.ifBlank { scientificName })
        }
    }

    // ── Sort ──────────────────────────────────────────────────────────────────

    fun setSortOrder(order: SortOrder) {
        _currentSortOrder.value = order
        prefs.edit().putString(PREF_SORT_KEY, order.key).apply()
    }

    // ── Selection ─────────────────────────────────────────────────────────────

    fun enterSelectionMode(plantId: Int) {
        _isSelectionMode.value = true
        _selectedPlantIds.value = setOf(plantId)
    }

    fun enterSelectionMode() {
        _isSelectionMode.value = true
        _selectedPlantIds.value = emptySet()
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

    // ── Group ─────────────────────────────────────────────────────────────────

    fun createGroupAndAssignSelected(
        name: String,
        colorHex: String,
        symbol: String = "CIRCLE",
        notificationsEnabled: Boolean = true,
        reminderMode: String = "NONE",
        intervalDays: Int = 7,
        hour: Int = 9,
        minute: Int = 0,
        reminderDays: String = ""
    ) = viewModelScope.launch {
        val groupId = repository.insertGroup(
            name, colorHex, symbol, notificationsEnabled,
            reminderMode, intervalDays, hour, minute, reminderDays
        )
        if (groupId > 0) {
            val ids = _selectedPlantIds.value?.toList().orEmpty()
            if (ids.isNotEmpty()) {
                repository.assignGroup(ids, groupId)
                ids.forEach { plantId -> ReminderScheduler.cancelPlantReminders(getApplication(), plantId) }
            }
            if (notificationsEnabled && reminderMode != "NONE") {
                val group = PlantGroup(
                    id = groupId,
                    name = name,
                    colorHex = colorHex,
                    userId = auth.currentUser?.uid ?: "",
                    symbol = symbol,
                    notificationsEnabled = true,
                    reminderMode = reminderMode,
                    groupWateringIntervalDays = intervalDays,
                    groupWaterReminderTimeHour = hour,
                    groupWaterReminderTimeMinute = minute,
                    groupWaterReminderDays = reminderDays
                )
                ReminderScheduler.scheduleGroupReminder(getApplication(), group, ids.size)
            }
        }
        clearSelection()
    }

    fun assignSelectedToGroup(groupId: Long) = viewModelScope.launch {
        val ids = (_selectedPlantIds.value ?: return@launch).toList()
        if (ids.isEmpty()) return@launch
        repository.assignGroup(ids, groupId)
        // Cancel individual reminders when added to a group
        ids.forEach { plantId -> ReminderScheduler.cancelPlantReminders(getApplication(), plantId) }
        clearSelection()
    }

    fun removeSelectedFromGroup() = viewModelScope.launch {
        val ids = (_selectedPlantIds.value ?: return@launch).toList()
        // Capture plants before assignGroup clears their groupId in the DB
        val plants = allPlants.value?.filter { it.id in ids } ?: emptyList()
        repository.assignGroup(ids, null)
        // Pass copy with groupId=null so the scheduler doesn't see a stale group suppression
        plants.forEach { plant ->
            if (plant.reminderMode != "NONE") {
                ReminderScheduler.schedulePlantReminders(getApplication(), plant.copy(groupId = null))
            }
        }
        clearSelection()
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private fun List<Plant>.applySort(order: SortOrder): List<Plant> = when (order) {
        SortOrder.NAME_ASC  -> sortedBy { it.displayName().lowercase() }
        SortOrder.NAME_DESC -> sortedByDescending { it.displayName().lowercase() }
        SortOrder.DATE_DESC -> sortedByDescending { it.dateAdded }
        SortOrder.DATE_ASC  -> sortedBy { it.dateAdded }
    }

    companion object {
        private const val PREF_SORT_KEY = "plant_sort_order"
    }
}
