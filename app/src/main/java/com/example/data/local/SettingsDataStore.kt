package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.CompressionMode
import com.example.data.model.ImageQualityPreset
import com.example.data.model.OcrLanguage
import com.example.data.model.PdfPageSize
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "docuscan_settings")

data class UserSettings(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val appLanguage: String = "English",
    val defaultPageSize: PdfPageSize = PdfPageSize.A4,
    val defaultImageQuality: ImageQualityPreset = ImageQualityPreset.HIGH,
    val defaultCompressionMode: CompressionMode = CompressionMode.RECOMMENDED,
    val defaultOcrLanguage: OcrLanguage = OcrLanguage.ENGLISH,
    val defaultFolder: String = "General",
    val autoEdgeDetection: Boolean = true,
    val hasSeededSamples: Boolean = false
)

class SettingsDataStore(private val context: Context) {
    companion object {
        private val KEY_THEME = stringPreferencesKey("theme_mode")
        private val KEY_LANGUAGE = stringPreferencesKey("app_language")
        private val KEY_PAGE_SIZE = stringPreferencesKey("default_page_size")
        private val KEY_IMAGE_QUALITY = stringPreferencesKey("default_image_quality")
        private val KEY_COMPRESSION = stringPreferencesKey("default_compression")
        private val KEY_OCR_LANG = stringPreferencesKey("default_ocr_lang")
        private val KEY_FOLDER = stringPreferencesKey("default_folder")
        private val KEY_AUTO_EDGE = booleanPreferencesKey("auto_edge_detection")
        private val KEY_SEEDED = booleanPreferencesKey("has_seeded_samples")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            themeMode = prefs[KEY_THEME]?.let {
                runCatching { AppThemeMode.valueOf(it) }.getOrNull()
            } ?: AppThemeMode.SYSTEM,
            appLanguage = prefs[KEY_LANGUAGE] ?: "English",
            defaultPageSize = prefs[KEY_PAGE_SIZE]?.let {
                runCatching { PdfPageSize.valueOf(it) }.getOrNull()
            } ?: PdfPageSize.A4,
            defaultImageQuality = prefs[KEY_IMAGE_QUALITY]?.let {
                runCatching { ImageQualityPreset.valueOf(it) }.getOrNull()
            } ?: ImageQualityPreset.HIGH,
            defaultCompressionMode = prefs[KEY_COMPRESSION]?.let {
                runCatching { CompressionMode.valueOf(it) }.getOrNull()
            } ?: CompressionMode.RECOMMENDED,
            defaultOcrLanguage = prefs[KEY_OCR_LANG]?.let {
                runCatching { OcrLanguage.valueOf(it) }.getOrNull()
            } ?: OcrLanguage.ENGLISH,
            defaultFolder = prefs[KEY_FOLDER] ?: "General",
            autoEdgeDetection = prefs[KEY_AUTO_EDGE] ?: true,
            hasSeededSamples = prefs[KEY_SEEDED] ?: false
        )
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.dataStore.edit { it[KEY_THEME] = mode.name }
    }

    suspend fun setAppLanguage(language: String) {
        context.dataStore.edit { it[KEY_LANGUAGE] = language }
    }

    suspend fun setDefaultPageSize(size: PdfPageSize) {
        context.dataStore.edit { it[KEY_PAGE_SIZE] = size.name }
    }

    suspend fun setDefaultImageQuality(quality: ImageQualityPreset) {
        context.dataStore.edit { it[KEY_IMAGE_QUALITY] = quality.name }
    }

    suspend fun setDefaultCompressionMode(mode: CompressionMode) {
        context.dataStore.edit { it[KEY_COMPRESSION] = mode.name }
    }

    suspend fun setDefaultOcrLanguage(language: OcrLanguage) {
        context.dataStore.edit { it[KEY_OCR_LANG] = language.name }
    }

    suspend fun setDefaultFolder(folder: String) {
        context.dataStore.edit { it[KEY_FOLDER] = folder }
    }

    suspend fun setAutoEdgeDetection(enabled: Boolean) {
        context.dataStore.edit { it[KEY_AUTO_EDGE] = enabled }
    }

    suspend fun markSeeded() {
        context.dataStore.edit { it[KEY_SEEDED] = true }
    }
}
