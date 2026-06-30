package com.example.floravault.ui.scanner

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.floravault.data.remote.PlantNetResponse
import com.example.floravault.data.repository.PlantNetRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class PlantScannerViewModel : ViewModel() {

    private val repository = PlantNetRepository()

    private val _uiState = MutableLiveData<UiState>(UiState.Idle)
    val uiState: LiveData<UiState> = _uiState

    fun identifyPlant(imageFile: File, organ: String) {
        _uiState.postValue(UiState.Loading)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                repository.identifyPlant(imageFile, organ)
            }
            _uiState.postValue(
                result.fold(
                    onSuccess = { UiState.Success(it, imageFile.absolutePath) },
                    onFailure = { UiState.Error(it.localizedMessage ?: "Identification failed") }
                )
            )
        }
    }

    fun resetState() {
        _uiState.value = UiState.Idle
    }

    sealed class UiState {
        object Idle : UiState()
        object Loading : UiState()
        data class Success(val response: PlantNetResponse, val imagePath: String) : UiState()
        data class Error(val message: String) : UiState()
    }
}