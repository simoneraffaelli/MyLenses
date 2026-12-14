package sr.app.mylenses.utils.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.SharedPreferencesMigration
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.joda.time.DateTime
import sr.app.mylenses.utils.log.w
import java.io.IOException

internal fun syncMigration(context: Context, preferencesName: String) =
    SharedPreferencesMigration(context, preferencesName, keysToMigrate = setOf(lastUpdateCheckKey))

internal val Context.syncDataStore by preferencesDataStore(
    name = "sync",
    produceMigrations = { listOf(syncMigration(it, SPFileName)) }
)

internal class SyncPreferences(private val store: DataStore<Preferences>) {
    private val lastCheck = longPreferencesKey(lastUpdateCheckKey)

    val lastUpdateCheck = store.data.catch {
        if (it !is IOException) throw it
        w(it)
        emit(emptyPreferences())
    }.map { preferences ->
        preferences[lastCheck]?.takeIf { it > 0 }?.let { DateTime(it) }
    }

    suspend fun recordUpdateCheck(date: DateTime) {
        store.edit { it[lastCheck] = date.millis }
    }
}
