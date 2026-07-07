package com.example.floravault.ui.plant

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.floravault.data.local.LogEntry
import com.example.floravault.data.local.Plant
import com.example.floravault.data.repository.PlantRepository
import com.example.floravault.notifications.ReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PlantProfileViewModel(
    application: Application,
    private val repository: PlantRepository,
    val plantId: Int
) : AndroidViewModel(application) {

    val plant: LiveData<Plant?> = repository.getPlantByIdLive(plantId)
    val logs: LiveData<List<LogEntry>> = repository.getLogsForPlant(plantId)

    private val _navigateBack = MutableLiveData(false)
    val navigateBack: LiveData<Boolean> = _navigateBack

    val reminderSectionExpanded = MutableLiveData(false)

    fun logWatering() = viewModelScope.launch {
        withContext(Dispatchers.IO) { repository.logWatering(plantId) }
    }

    fun logFertilizing() = viewModelScope.launch {
        withContext(Dispatchers.IO) { repository.logFertilizing(plantId) }
    }

    fun logActivity(action: String) = viewModelScope.launch {
        withContext(Dispatchers.IO) { repository.logActivity(plantId, action) }
    }

    fun updatePlantInfo(
        nickname: String?,
        name: String,
        species: String,
        sizeGoal: String,
        lightRequirement: String,
        wateringIntervalDays: Int,
        fertilizingIntervalDays: Int,
        notes: String
    ) = viewModelScope.launch {
        val current = plant.value ?: return@launch
        val updated = current.copy(
            nickname = nickname?.takeIf { it.isNotBlank() },
            name = name,
            species = species,
            sizeGoal = sizeGoal,
            lightRequirement = lightRequirement,
            wateringIntervalDays = wateringIntervalDays,
            fertilizingIntervalDays = fertilizingIntervalDays,
            notes = notes
        )
        withContext(Dispatchers.IO) { repository.updatePlant(updated) }
        if (updated.reminderMode != "NONE") {
            ReminderScheduler.schedulePlantReminders(getApplication(), updated)
        }
    }

    fun updatePlantPhoto(photoUri: String) = viewModelScope.launch {
        val current = plant.value ?: return@launch
        withContext(Dispatchers.IO) { repository.updatePlant(current.copy(photoUri = photoUri)) }
    }

    fun updateReminderSettings(
        reminderMode: String,
        wateringIntervalDays: Int,
        fertilizingIntervalDays: Int,
        waterReminderTimeHour: Int,
        waterReminderTimeMinute: Int,
        waterReminderDays: String,
        fertilizeReminderTimeHour: Int,
        fertilizeReminderTimeMinute: Int,
        fertilizeReminderDays: String
    ) = viewModelScope.launch {
        val current = plant.value ?: return@launch
        val updated = current.copy(
            reminderMode = reminderMode,
            wateringIntervalDays = wateringIntervalDays,
            fertilizingIntervalDays = fertilizingIntervalDays,
            waterReminderTimeHour = waterReminderTimeHour,
            waterReminderTimeMinute = waterReminderTimeMinute,
            waterReminderDays = waterReminderDays,
            fertilizeReminderTimeHour = fertilizeReminderTimeHour,
            fertilizeReminderTimeMinute = fertilizeReminderTimeMinute,
            fertilizeReminderDays = fertilizeReminderDays
        )
        withContext(Dispatchers.IO) { repository.updatePlant(updated) }
        if (reminderMode != "NONE") {
            ReminderScheduler.schedulePlantReminders(getApplication(), updated)
        } else {
            ReminderScheduler.cancelPlantReminders(getApplication(), plantId)
        }
    }

    fun deletePlant() = viewModelScope.launch {
        plant.value?.let { p ->
            withContext(Dispatchers.IO) { repository.deletePlant(p) }
            _navigateBack.postValue(true)
        }
    }

    fun onNavigatedBack() { _navigateBack.value = false }

    class Factory(
        private val application: Application,
        private val repository: PlantRepository,
        private val plantId: Int
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            PlantProfileViewModel(application, repository, plantId) as T
    }
}
