package com.example.core

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.ahxanDataStore: DataStore<Preferences> by preferencesDataStore(name = "ahxan_prefs")

class PreferencesStore(private val context: Context) {
    private object Keys {
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val BACKEND_URL = stringPreferencesKey("backend_url")
    }

    val onboardingDone: Flow<Boolean> = context.ahxanDataStore.data.map { prefs ->
        prefs[Keys.ONBOARDING_DONE] ?: false
    }

    val themeMode: Flow<String> = context.ahxanDataStore.data.map { prefs ->
        prefs[Keys.THEME_MODE] ?: "dark"
    }

    val backendUrl: Flow<String> = context.ahxanDataStore.data.map { prefs ->
        val configured = prefs[Keys.BACKEND_URL]
        if (!configured.isNullOrBlank()) configured
        else BuildConfig.AHXAN_BACKEND_URL.ifBlank { "https://ahxanai-backend.onrender.com" }
    }

    suspend fun setOnboardingDone(done: Boolean) {
        context.ahxanDataStore.edit { it[Keys.ONBOARDING_DONE] = done }
    }

    suspend fun setThemeMode(mode: String) {
        context.ahxanDataStore.edit { it[Keys.THEME_MODE] = mode }
    }

    suspend fun setBackendUrl(url: String) {
        context.ahxanDataStore.edit { it[Keys.BACKEND_URL] = url.trim().trimEnd('/') }
    }
}
