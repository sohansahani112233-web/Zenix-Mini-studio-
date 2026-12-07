package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.ExportFormat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.zenixDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "zenix_settings"
)

data class AppSettings(
    val darkMode: Boolean = true,
    val defaultExportFormat: ExportFormat = ExportFormat.APK_AND_AAB,
    val editorAutoSave: Boolean = true,
    val editorFontSizeSp: Int = 13,
    val editorWordWrap: Boolean = false
)

class SettingsDataStore(private val context: Context) {
    private object Keys {
        val DARK_MODE = booleanPreferencesKey("dark_mode")
        val EXPORT_FORMAT = stringPreferencesKey("default_export_format")
        val EDITOR_AUTO_SAVE = booleanPreferencesKey("editor_auto_save")
        val EDITOR_FONT_SIZE = intPreferencesKey("editor_font_size")
        val EDITOR_WORD_WRAP = booleanPreferencesKey("editor_word_wrap")
    }

    val settingsFlow: Flow<AppSettings> = context.zenixDataStore.data.map { prefs ->
        val formatName = prefs[Keys.EXPORT_FORMAT] ?: ExportFormat.APK_AND_AAB.name
        val format = runCatching { ExportFormat.valueOf(formatName) }
            .getOrDefault(ExportFormat.APK_AND_AAB)
        AppSettings(
            darkMode = prefs[Keys.DARK_MODE] ?: true,
            defaultExportFormat = format,
            editorAutoSave = prefs[Keys.EDITOR_AUTO_SAVE] ?: true,
            editorFontSizeSp = (prefs[Keys.EDITOR_FONT_SIZE] ?: 13).coerceIn(10, 22),
            editorWordWrap = prefs[Keys.EDITOR_WORD_WRAP] ?: false
        )
    }

    suspend fun setDarkMode(enabled: Boolean) {
        context.zenixDataStore.edit { prefs ->
            prefs[Keys.DARK_MODE] = enabled
        }
    }

    suspend fun setDefaultExportFormat(format: ExportFormat) {
        context.zenixDataStore.edit { prefs ->
            prefs[Keys.EXPORT_FORMAT] = format.name
        }
    }

    suspend fun setEditorAutoSave(enabled: Boolean) {
        context.zenixDataStore.edit { prefs ->
            prefs[Keys.EDITOR_AUTO_SAVE] = enabled
        }
    }

    suspend fun setEditorFontSize(sizeSp: Int) {
        context.zenixDataStore.edit { prefs ->
            prefs[Keys.EDITOR_FONT_SIZE] = sizeSp.coerceIn(10, 22)
        }
    }

    suspend fun setEditorWordWrap(enabled: Boolean) {
        context.zenixDataStore.edit { prefs ->
            prefs[Keys.EDITOR_WORD_WRAP] = enabled
        }
    }
}
