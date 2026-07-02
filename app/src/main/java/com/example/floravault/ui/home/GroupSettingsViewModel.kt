package com.example.floravault.ui.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.example.floravault.data.local.Plant
import com.example.floravault.data.local.PlantDatabase
import com.example.floravault.data.local.PlantGroup
import com.example.floravault.data.repository.PlantRepository
import com.example.floravault.notifications.ReminderScheduler
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.concurrent.TimeUnit

sealed class GroupSettingsEvent {
    object Deleted : GroupSettingsEvent()
    data class Error(val message: String) : GroupSettingsEvent()
}

class GroupSettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val db = PlantDatabase.getInstance(application)
    val repository = PlantRepository(db.plantDao(), db.logEntryDao(), db.plantGroupDao())

    private val _group = MutableLiveData<PlantGroup?>()
    val group: LiveData<PlantGroup?> = _group

    private val _plants = MutableLiveData<List<Plant>>(emptyList())
    val plants: LiveData<List<Plant>> = _plants

    private val _allUserPlants = MutableLiveData<List<Plant>>(emptyList())
    val allUserPlants: LiveData<List<Plant>> = _allUserPlants

    private val _event = MutableLiveData<GroupSettingsEvent?>()
    val event: LiveData<GroupSettingsEvent?> = _event

    private val _nextReminderText = MutableLiveData("")
    val nextReminderText: LiveData<String> = _nextReminderText

    private val _isLoading = MutableLiveData(false)
    val isLoading: LiveData<Boolean> = _isLoading

    fun clearEvent() { _event.value = null }

    fun load(groupId: Long) = viewModelScope.launch {
        _isLoading.postValue(true)
        val g = repository.getGroupById(groupId)
        _group.postValue(g)
        val plantsInGroup = repository.getPlantsByGroup(groupId)
        _plants.postValue(plantsInGroup)
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        if (uid != null) {
            _allUserPlants.postValue(db.plantDao().getAllPlantsSuspend(uid))
        }
        g?.let { refreshNextReminderText(it) }
        _isLoading.postValue(false)
    }

    fun updateGroupName(name: String) = viewModelScope.launch {
        val g = _group.value ?: return@launch
        val updated = g.copy(name = name)
        repository.updateGroup(updated)
        _group.postValue(updated)
    }

    fun updateGroupColor(colorHex: String) = viewModelScope.launch {
        val g = _group.value ?: return@launch
        val updated = g.copy(colorHex = colorHex)
        repository.updateGroup(updated)
        _group.postValue(updated)
    }

    fun updateGroupSymbol(symbol: String) = viewModelScope.launch {
        val g = _group.value ?: return@launch
        val updated = g.copy(symbol = symbol)
        repository.updateGroup(updated)
        _group.postValue(updated)
    }

    fun toggleNotifications(enabled: Boolean) = viewModelScope.launch {
        val g = _group.value ?: return@launch
        val updated = g.copy(notificationsEnabled = enabled)
        repository.updateGroup(updated)
        _group.postValue(updated)
        val ctx = getApplication<Application>()
        if (enabled) {
            // Cancel all individual plant reminders; group reminder takes over
            _plants.value?.forEach { ReminderScheduler.cancelPlantReminders(ctx, it.id) }
            if (updated.reminderMode != "NONE") {
                ReminderScheduler.scheduleGroupReminder(ctx, updated, _plants.value?.size ?: 0)
            }
        } else {
            // Cancel group reminder; each plant goes back to its own schedule
            ReminderScheduler.cancelGroupReminder(ctx, g.id)
            _plants.value?.forEach { plant ->
                // DB already has notificationsEnabled=false so the group check won't suppress
                if (plant.reminderMode != "NONE") {
                    ReminderScheduler.schedulePlantReminders(ctx, plant)
                }
            }
        }
        refreshNextReminderText(updated)
    }

    fun updateReminderMode(mode: String) = viewModelScope.launch {
        val g = _group.value ?: return@launch
        val updated = g.copy(reminderMode = mode)
        repository.updateGroup(updated)
        _group.postValue(updated)
        val ctx = getApplication<Application>()
        if (updated.notificationsEnabled && mode != "NONE") {
            ReminderScheduler.scheduleGroupReminder(ctx, updated, _plants.value?.size ?: 0)
        } else {
            ReminderScheduler.cancelGroupReminder(ctx, g.id)
        }
        refreshNextReminderText(updated)
    }

    fun updateCycleInterval(days: Int) = viewModelScope.launch {
        val g = _group.value ?: return@launch
        val updated = g.copy(groupWateringIntervalDays = days)
        repository.updateGroup(updated)
        _group.postValue(updated)
        if (updated.notificationsEnabled && updated.reminderMode == "CYCLE") {
            ReminderScheduler.scheduleGroupReminder(getApplication(), updated, _plants.value?.size ?: 0)
        }
        refreshNextReminderText(updated)
    }

    fun updateTimeBasedSchedule(hour: Int, minute: Int, days: String) = viewModelScope.launch {
        val g = _group.value ?: return@launch
        val updated = g.copy(
            groupWaterReminderTimeHour = hour,
            groupWaterReminderTimeMinute = minute,
            groupWaterReminderDays = days
        )
        repository.updateGroup(updated)
        _group.postValue(updated)
        if (updated.notificationsEnabled && updated.reminderMode == "TIME_BASED") {
            ReminderScheduler.scheduleGroupReminder(getApplication(), updated, _plants.value?.size ?: 0)
        }
        refreshNextReminderText(updated)
    }

    fun removePlantFromGroup(plantId: Long) = viewModelScope.launch {
        val plant = _plants.value?.find { it.id == plantId.toInt() } ?: return@launch
        repository.assignGroup(listOf(plantId.toInt()), null)
        // groupId=null so scheduler doesn't see stale group suppression
        if (plant.reminderMode != "NONE") {
            ReminderScheduler.schedulePlantReminders(getApplication(), plant.copy(groupId = null))
        }
        _group.value?.id?.let { load(it) }
    }

    fun addPlantsToGroup(plantIds: List<Long>) = viewModelScope.launch {
        val groupId = _group.value?.id ?: return@launch
        repository.assignGroup(plantIds.map { it.toInt() }, groupId)
        plantIds.forEach { ReminderScheduler.cancelPlantReminders(getApplication(), it.toInt()) }
        load(groupId)
    }

    fun deleteGroup() = viewModelScope.launch {
        val g = _group.value ?: return@launch
        val ctx = getApplication<Application>()
        ReminderScheduler.cancelGroupReminder(ctx, g.id)
        val plantsInGroup = _plants.value ?: emptyList()
        repository.assignGroup(plantsInGroup.map { it.id }, null)
        // Schedule individual reminders — pass copy with groupId=null to bypass group check
        plantsInGroup.forEach { plant ->
            if (plant.reminderMode != "NONE") {
                ReminderScheduler.schedulePlantReminders(ctx, plant.copy(groupId = null))
            }
        }
        repository.deleteGroup(g)
        _event.postValue(GroupSettingsEvent.Deleted)
    }

    private fun refreshNextReminderText(g: PlantGroup) {
        if (!g.notificationsEnabled || g.reminderMode == "NONE") {
            _nextReminderText.postValue("")
            return
        }
        val now = System.currentTimeMillis()
        val fireMs = when (g.reminderMode) {
            "CYCLE" -> {
                val next = g.lastGroupWatered + g.groupWateringIntervalDays * 86_400_000L
                if (next > now) next else now + g.groupWateringIntervalDays * 86_400_000L
            }
            "TIME_BASED" -> ReminderScheduler.nextAlarmMs(
                g.groupWaterReminderTimeHour,
                g.groupWaterReminderTimeMinute,
                g.groupWaterReminderDays
            )
            else -> return
        }
        _nextReminderText.postValue(formatNextReminder(fireMs))
    }

    private fun formatNextReminder(fireMs: Long): String {
        val now = System.currentTimeMillis()
        val diffMs = fireMs - now
        val cal = Calendar.getInstance().apply { timeInMillis = fireMs }
        val h = cal.get(Calendar.HOUR_OF_DAY)
        val m = cal.get(Calendar.MINUTE)
        val timeStr = String.format("%d:%02d %s",
            if (h % 12 == 0) 12 else h % 12, m, if (h < 12) "AM" else "PM")
        return when {
            TimeUnit.MILLISECONDS.toMinutes(diffMs) < 60 ->
                "Next reminder: in ${TimeUnit.MILLISECONDS.toMinutes(diffMs)} minutes"
            TimeUnit.MILLISECONDS.toHours(diffMs) < 24 ->
                "Next reminder: Today at $timeStr"
            TimeUnit.MILLISECONDS.toDays(diffMs) == 1L ->
                "Next reminder: Tomorrow at $timeStr"
            else ->
                "Next reminder: in ${TimeUnit.MILLISECONDS.toDays(diffMs)} days at $timeStr"
        }
    }
}
