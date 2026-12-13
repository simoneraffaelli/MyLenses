package sr.app.mylenses.utils.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

internal val Context.uiDataStore by preferencesDataStore(name = "ui")

internal enum class AppTheme(val key: String) {
    SYSTEM("system"), LIGHT("light"), DARK("dark")
}

internal class UiPreferences(private val store: DataStore<Preferences>) {
    private val themeKey = stringPreferencesKey("theme")

    private val rotationKey = booleanPreferencesKey("autoRotateCuriosities")
    val autoRotateCuriosities = store.data.map { it[rotationKey] ?: true }

    suspend fun setAutoRotateCuriosities(enabled: Boolean) {
        store.edit { it[rotationKey] = enabled }
    }

    suspend fun readTheme(): AppTheme {
        val saved = store.data.first()[themeKey]
        return AppTheme.entries.firstOrNull { it.key == saved } ?: AppTheme.SYSTEM
    }

    suspend fun setTheme(theme: AppTheme) {
        store.edit { it[themeKey] = theme.key }
    }
}
