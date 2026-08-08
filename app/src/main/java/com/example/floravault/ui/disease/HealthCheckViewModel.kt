package com.example.floravault.ui.disease

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.floravault.BuildConfig
import com.example.floravault.data.local.HealthCheckResult
import com.example.floravault.data.remote.GeminiService
import com.example.floravault.data.remote.HealthCheckService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class HealthCheckViewModel : ViewModel() {

    sealed class UiState {
        object Idle : UiState()
        object Loading : UiState()
        data class Success(val result: HealthCheckResult) : UiState()
        data class Error(val message: String) : UiState()
    }

    private val _uiState = MutableLiveData<UiState>(UiState.Idle)
    val uiState: LiveData<UiState> = _uiState

    init {
        Log.d("GEMINI", "Key length: ${BuildConfig.GEMINI_API_KEY.length}")
        GeminiService.init(BuildConfig.OPENAI_API_KEY)
    }

    fun analyzeHealth(context: Context, bitmap: Bitmap, plantId: Int?, imagePath: String) {
        _uiState.postValue(UiState.Loading)
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val r = HealthCheckService.analyzeHealth(context, bitmap, plantId, imagePath)
                    bitmap.recycle()
                    r
                }
            }
            result.fold(
                onSuccess = { _uiState.postValue(UiState.Success(it)) },
                onFailure = { e -> _uiState.postValue(UiState.Error(e.localizedMessage ?: "Analysis failed")) }
            )
        }
    }

    fun resetState() { _uiState.value = UiState.Idle }
}
