package com.example.data.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppSettings
import com.example.data.model.ReaderMode
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.nekoSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "neko_reader_settings"
)

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val READER_MODE = stringPreferencesKey("reader_mode")
        val MANGA_RTL = booleanPreferencesKey("manga_rtl")
        val THIN_PROGRESS_LINE = booleanPreferencesKey("thin_progress_line")
        val SMART_SERIES_SORT = booleanPreferencesKey("smart_series_sort")
        val IGNORE_LEADING_ARTICLES = booleanPreferencesKey("ignore_leading_articles")
        val SORT_ASCENDING = booleanPreferencesKey("sort_ascending")
        val GRID_COLUMNS = intPreferencesKey("grid_columns")
    }

    val settingsFlow: Flow<AppSettings> = context.nekoSettingsDataStore.data.map { prefs ->
        val theme = prefs[Keys.THEME_MODE]?.let { name ->
            runCatching { AppThemeMode.valueOf(name) }.getOrNull()
        } ?: AppThemeMode.DARK
        val readerMode = prefs[Keys.READER_MODE]?.let { name ->
            runCatching { ReaderMode.valueOf(name) }.getOrNull()
        } ?: ReaderMode.VERTICAL

        AppSettings(
            themeMode = theme,
            readerMode = readerMode,
            mangaRtl = prefs[Keys.MANGA_RTL] ?: false,
            showThinProgressLine = prefs[Keys.THIN_PROGRESS_LINE] ?: true,
            smartSeriesSorting = prefs[Keys.SMART_SERIES_SORT] ?: true,
            ignoreLeadingArticles = prefs[Keys.IGNORE_LEADING_ARTICLES] ?: true,
            sortAscending = prefs[Keys.SORT_ASCENDING] ?: true,
            gridColumns = (prefs[Keys.GRID_COLUMNS] ?: 2).coerceIn(2, 4)
        )
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.nekoSettingsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setReaderMode(mode: ReaderMode) {
        context.nekoSettingsDataStore.edit { it[Keys.READER_MODE] = mode.name }
    }

    suspend fun setMangaRtl(enabled: Boolean) {
        context.nekoSettingsDataStore.edit { it[Keys.MANGA_RTL] = enabled }
    }

    suspend fun setShowThinProgressLine(enabled: Boolean) {
        context.nekoSettingsDataStore.edit { it[Keys.THIN_PROGRESS_LINE] = enabled }
    }

    suspend fun setSmartSeriesSorting(enabled: Boolean) {
        context.nekoSettingsDataStore.edit { it[Keys.SMART_SERIES_SORT] = enabled }
    }

    suspend fun setIgnoreLeadingArticles(enabled: Boolean) {
        context.nekoSettingsDataStore.edit { it[Keys.IGNORE_LEADING_ARTICLES] = enabled }
    }

    suspend fun setSortAscending(ascending: Boolean) {
        context.nekoSettingsDataStore.edit { it[Keys.SORT_ASCENDING] = ascending }
    }

    suspend fun setGridColumns(columns: Int) {
        context.nekoSettingsDataStore.edit { it[Keys.GRID_COLUMNS] = columns.coerceIn(2, 4) }
    }
}
