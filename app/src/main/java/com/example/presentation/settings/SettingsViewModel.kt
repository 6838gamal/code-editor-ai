package com.example.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.remote.OllamaModelInfo
import com.example.data.repository.SettingsRepository
import com.example.domain.model.AppSettings
import com.example.utils.AppResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val ollamaUrl: String = AppSettings.DEFAULT_OLLAMA_URL,
    val selectedModel: String = AppSettings.DEFAULT_MODEL,
    val temperature: Float = 0.2f,
    val numCtx: String = "8192",
    val systemPrompt: String = AppSettings.DEFAULT_SYSTEM_PROMPT,
    val availableModels: List<OllamaModelInfo> = emptyList(),
    val isFetchingModels: Boolean = false,
    val connectionError: String? = null,
    val savedBanner: String? = null
)

class SettingsViewModel(
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val current = settingsRepository.settingsFlow.first()
            _uiState.update {
                it.copy(
                    ollamaUrl = current.ollamaBaseUrl,
                    selectedModel = current.selectedModel,
                    temperature = current.temperature,
                    numCtx = current.numCtx.toString(),
                    systemPrompt = current.systemPrompt
                )
            }
        }
    }

    fun onUrlChange(value: String) = _uiState.update { it.copy(ollamaUrl = value, savedBanner = null) }
    fun onModelChange(value: String) = _uiState.update { it.copy(selectedModel = value, savedBanner = null) }
    fun onTemperatureChange(value: Float) = _uiState.update { it.copy(temperature = value, savedBanner = null) }
    fun onNumCtxChange(value: String) = _uiState.update {
        it.copy(numCtx = value.filter { ch -> ch.isDigit() }, savedBanner = null)
    }
    fun onSystemPromptChange(value: String) = _uiState.update { it.copy(systemPrompt = value, savedBanner = null) }
    fun resetSystemPrompt() = _uiState.update {
        it.copy(systemPrompt = AppSettings.DEFAULT_SYSTEM_PROMPT, savedBanner = null)
    }

    fun fetchModels() {
        val url = _uiState.value.ollamaUrl
        viewModelScope.launch {
            _uiState.update { it.copy(isFetchingModels = true, connectionError = null, savedBanner = null) }
            when (val res = settingsRepository.listModels(url)) {
                is AppResult.Success -> {
                    _uiState.update { state ->
                        val nextSelected = if (state.selectedModel.isBlank() && res.data.isNotEmpty()) {
                            res.data.first().name
                        } else {
                            state.selectedModel
                        }
                        state.copy(
                            availableModels = res.data,
                            selectedModel = nextSelected,
                            isFetchingModels = false,
                            connectionError = if (res.data.isEmpty()) "Connected, but no models are pulled on Ollama." else null
                        )
                    }
                }
                is AppResult.Error -> {
                    _uiState.update {
                        it.copy(isFetchingModels = false, connectionError = res.message)
                    }
                }
            }
        }
    }

    fun save() {
        val s = _uiState.value
        val parsedCtx = s.numCtx.toIntOrNull()?.coerceIn(512, 131072) ?: 8192
        viewModelScope.launch {
            settingsRepository.saveSettings(
                baseUrl = s.ollamaUrl,
                model = s.selectedModel,
                temperature = s.temperature,
                numCtx = parsedCtx,
                systemPrompt = s.systemPrompt
            )
            _uiState.update { it.copy(numCtx = parsedCtx.toString(), savedBanner = "Settings saved") }
        }
    }
}
