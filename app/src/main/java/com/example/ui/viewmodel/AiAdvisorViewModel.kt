package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiAdvisorRepository
import com.example.data.AiUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val TAG = "AiAdvisorViewModel"

class AiAdvisorViewModel(
    private val aiRepository: AiAdvisorRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<AiUiState>(AiUiState.Idle)
    val uiState: StateFlow<AiUiState> = _uiState.asStateFlow()

    fun analyzeQuery(prompt: String) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isEmpty()) return

        viewModelScope.launch {
            _uiState.value = AiUiState.Loading
            try {
                val fullText = aiRepository.streamAdvice(cleanPrompt) { partial ->
                    _uiState.value = AiUiState.Streaming(partial)
                }
                if (fullText.isNotBlank()) {
                    _uiState.value = AiUiState.Success(fullText)
                } else {
                    _uiState.value = AiUiState.Error("Model mengembalikan respons kosong.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI deep thinking timed out", e)
                _uiState.value = AiUiState.Error("Waktu analisis habis. Coba ringkas pertanyaan Anda dan ulangi.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI Advisor inference failed", e)
                _uiState.value = AiUiState.Error(e.localizedMessage ?: "Gagal menjalankan analisis AI.")
            }
        }
    }

    fun reset() {
        _uiState.value = AiUiState.Idle
    }
}
