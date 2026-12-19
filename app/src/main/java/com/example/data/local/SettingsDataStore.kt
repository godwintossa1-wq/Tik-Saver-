package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.AccentColorOption
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.tikSaverDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "tik_saver_settings"
)

data class AppPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val accentColor: AccentColorOption = AccentColorOption.PURPLE,
    val dynamicColor: Boolean = false,
    val wifiOnly: Boolean = false,
    val autoPasteLink: Boolean = true,
    val extractMetadata: Boolean = true
)

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_COLOR = stringPreferencesKey("accent_color")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val AUTO_PASTE_LINK = booleanPreferencesKey("auto_paste_link")
        val EXTRACT_METADATA = booleanPreferencesKey("extract_metadata")
    }

    val preferencesFlow: Flow<AppPreferences> = context.tikSaverDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            AppPreferences(
                themeMode = ThemeMode.fromKey(prefs[Keys.THEME_MODE]),
                accentColor = AccentColorOption.fromKey(prefs[Keys.ACCENT_COLOR]),
                dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: false,
                wifiOnly = prefs[Keys.WIFI_ONLY] ?: false,
                autoPasteLink = prefs[Keys.AUTO_PASTE_LINK] ?: true,
                extractMetadata = prefs[Keys.EXTRACT_METADATA] ?: true
            )
        }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.tikSaverDataStore.edit { it[Keys.THEME_MODE] = mode.key }
    }

    suspend fun setAccentColor(accent: AccentColorOption) {
        context.tikSaverDataStore.edit { it[Keys.ACCENT_COLOR] = accent.key }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.tikSaverDataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setWifiOnly(enabled: Boolean) {
        context.tikSaverDataStore.edit { it[Keys.WIFI_ONLY] = enabled }
    }

    suspend fun setAutoPasteLink(enabled: Boolean) {
        context.tikSaverDataStore.edit { it[Keys.AUTO_PASTE_LINK] = enabled }
    }

    suspend fun setExtractMetadata(enabled: Boolean) {
        context.tikSaverDataStore.edit { it[Keys.EXTRACT_METADATA] = enabled }
    }
}
