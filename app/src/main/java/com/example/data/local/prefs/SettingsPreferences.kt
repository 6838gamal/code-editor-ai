package com.example.data.local.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.AppSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "code_editor_settings")

class SettingsPreferences(private val context: Context) {
    private object Keys {
        val OLLAMA_URL = stringPreferencesKey("ollama_base_url")
        val MODEL = stringPreferencesKey("selected_model")
        val TEMPERATURE = floatPreferencesKey("temperature")
        val NUM_CTX = intPreferencesKey("num_ctx")
        val SYSTEM_PROMPT = stringPreferencesKey("system_prompt")
        val PROJECT_URI = stringPreferencesKey("project_tree_uri")
        val PROJECT_NAME = stringPreferencesKey("project_name")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            ollamaBaseUrl = prefs[Keys.OLLAMA_URL] ?: AppSettings.DEFAULT_OLLAMA_URL,
            selectedModel = prefs[Keys.MODEL] ?: AppSettings.DEFAULT_MODEL,
            temperature = prefs[Keys.TEMPERATURE] ?: 0.2f,
            numCtx = prefs[Keys.NUM_CTX] ?: 8192,
            systemPrompt = prefs[Keys.SYSTEM_PROMPT] ?: AppSettings.DEFAULT_SYSTEM_PROMPT,
            projectTreeUri = prefs[Keys.PROJECT_URI],
            projectName = prefs[Keys.PROJECT_NAME] ?: ""
        )
    }

    suspend fun updateSettings(
        baseUrl: String,
        model: String,
        temperature: Float,
        numCtx: Int,
        systemPrompt: String
    ) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.OLLAMA_URL] = baseUrl.trim().trimEnd('/').ifBlank { AppSettings.DEFAULT_OLLAMA_URL }
            prefs[Keys.MODEL] = model.trim().ifBlank { AppSettings.DEFAULT_MODEL }
            prefs[Keys.TEMPERATURE] = temperature.coerceIn(0f, 2f)
            prefs[Keys.NUM_CTX] = numCtx.coerceIn(512, 131072)
            prefs[Keys.SYSTEM_PROMPT] = systemPrompt.ifBlank { AppSettings.DEFAULT_SYSTEM_PROMPT }
        }
    }

    suspend fun updateModel(model: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.MODEL] = model.trim()
        }
    }

    suspend fun updateProject(uriString: String?, name: String) {
        context.settingsDataStore.edit { prefs ->
            if (uriString == null) {
                prefs.remove(Keys.PROJECT_URI)
                prefs.remove(Keys.PROJECT_NAME)
            } else {
                prefs[Keys.PROJECT_URI] = uriString
                prefs[Keys.PROJECT_NAME] = name
            }
        }
    }
}
