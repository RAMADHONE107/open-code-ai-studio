package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AiProviderType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.studioDataStore: DataStore<Preferences> by preferencesDataStore(name = "open_code_studio_prefs")

data class StudioUserSettings(
    val darkTheme: Boolean = true,
    val providerBaseUrls: Map<String, String> = emptyMap(),
    val providerCustomModels: Map<String, String> = emptyMap(),
    val rightPanelPinned: Boolean = false
) {
    fun baseUrlFor(provider: AiProviderType): String =
        providerBaseUrls[provider.id]?.takeIf { it.isNotBlank() } ?: provider.defaultBaseUrl

    fun customModelFor(provider: AiProviderType): String =
        providerCustomModels[provider.id].orEmpty()
}

class StudioPreferences(private val context: Context) {
    private val dataStore = context.applicationContext.studioDataStore

    val settingsFlow: Flow<StudioUserSettings> = dataStore.data.map { prefs ->
        val urls = AiProviderType.entries.associate { provider ->
            val key = stringPreferencesKey("base_url_${provider.id}")
            provider.id to (prefs[key] ?: provider.defaultBaseUrl)
        }
        val customModels = AiProviderType.entries.associate { provider ->
            val key = stringPreferencesKey("custom_model_${provider.id}")
            provider.id to (prefs[key] ?: "")
        }
        StudioUserSettings(
            darkTheme = prefs[KEY_DARK_THEME] ?: true,
            providerBaseUrls = urls,
            providerCustomModels = customModels,
            rightPanelPinned = prefs[KEY_RIGHT_PANEL] ?: false
        )
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        dataStore.edit { it[KEY_DARK_THEME] = enabled }
    }

    suspend fun setRightPanelPinned(pinned: Boolean) {
        dataStore.edit { it[KEY_RIGHT_PANEL] = pinned }
    }

    suspend fun setProviderConfig(providerId: String, baseUrl: String, customModel: String) {
        dataStore.edit { prefs ->
            prefs[stringPreferencesKey("base_url_$providerId")] = baseUrl.trim()
            prefs[stringPreferencesKey("custom_model_$providerId")] = customModel.trim()
        }
    }

    companion object {
        private val KEY_DARK_THEME = booleanPreferencesKey("dark_theme")
        private val KEY_RIGHT_PANEL = booleanPreferencesKey("right_panel_pinned")
    }
}
