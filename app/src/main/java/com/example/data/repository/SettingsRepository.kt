package com.example.data.repository

import com.example.data.local.prefs.SettingsPreferences
import com.example.data.remote.OllamaClient
import com.example.data.remote.OllamaModelInfo
import com.example.domain.model.AppSettings
import com.example.utils.AppResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

class SettingsRepository(
    private val preferences: SettingsPreferences,
    private val ollamaClient: OllamaClient
) {
    val settingsFlow: Flow<AppSettings> = preferences.settingsFlow

    suspend fun getSettings(): AppSettings = preferences.settingsFlow.first()

    suspend fun saveSettings(
        baseUrl: String,
        model: String,
        temperature: Float,
        numCtx: Int,
        systemPrompt: String
    ) = preferences.updateSettings(baseUrl, model, temperature, numCtx, systemPrompt)

    suspend fun updateModel(model: String) = preferences.updateModel(model)

    suspend fun updateProject(uriString: String?, name: String) =
        preferences.updateProject(uriString, name)

    suspend fun listModels(baseUrl: String): AppResult<List<OllamaModelInfo>> =
        ollamaClient.listModels(baseUrl)
}
