package com.example.floravault.ui.plant

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.floravault.BuildConfig
import com.example.floravault.data.local.LogEntry
import com.example.floravault.data.local.Plant
import com.example.floravault.data.remote.GeminiService
import com.example.floravault.data.repository.PlantRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PlantProfileViewModel(
    application: Application,
    private val repository: PlantRepository,
    val plantId: Int
) : AndroidViewModel(application) {

    init {
        GeminiService.init(BuildConfig.GEMINI_API_KEY)
    }

    val plant: LiveData<Plant?> = repository.getPlantByIdLive(plantId)
    val logs: LiveData<List<LogEntry>> = repository.getLogsForPlant(plantId)

    private val _geminiState = MutableLiveData<GeminiState>(GeminiState.Idle)
    val geminiState: LiveData<GeminiState> = _geminiState

    private val _navigateBack = MutableLiveData(false)
    val navigateBack: LiveData<Boolean> = _navigateBack

    fun logWatering() = viewModelScope.launch {
        withContext(Dispatchers.IO) { repository.logWatering(plantId) }
    }

    fun logFertilizing() = viewModelScope.launch {
        withContext(Dispatchers.IO) { repository.logFertilizing(plantId) }
    }

    fun logActivity(action: String) = viewModelScope.launch {
        withContext(Dispatchers.IO) { repository.logActivity(plantId, action) }
    }

    fun getGeminiAdvice() {
        val current = plant.value ?: return
        val prompt = buildGeminiPrompt(current)
        _geminiState.value = GeminiState.Loading
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) { GeminiService.generateContent(prompt) }
            }
            result.fold(
                onSuccess = { advice ->
                    _geminiState.postValue(GeminiState.Success(advice))
                    withContext(Dispatchers.IO) { repository.updateGeminiAdvice(plantId, advice) }
                },
                onFailure = { e ->
                    _geminiState.postValue(GeminiState.Error(e.localizedMessage ?: "Failed to get advice"))
                }
            )
        }
    }

    fun deletePlant() = viewModelScope.launch {
        plant.value?.let { p ->
            withContext(Dispatchers.IO) { repository.deletePlant(p) }
            _navigateBack.postValue(true)
        }
    }

    fun onNavigatedBack() { _navigateBack.value = false }

    private fun buildGeminiPrompt(plant: Plant): String =
        "You are a plant care expert. Give concise, friendly care advice for a " +
        "${plant.species.ifBlank { plant.name }} plant. " +
        "The owner wants to ${plant.sizeGoal.lowercase()} it. " +
        "It needs ${plant.lightRequirement.lowercase()} light. " +
        "It is watered every ${plant.wateringIntervalDays} days and fertilized every " +
        "${plant.fertilizingIntervalDays} days. " +
        "Give 3-4 specific actionable tips. Keep it under 150 words."

    sealed class GeminiState {
        object Idle : GeminiState()
        object Loading : GeminiState()
        data class Success(val advice: String) : GeminiState()
        data class Error(val message: String) : GeminiState()
    }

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
