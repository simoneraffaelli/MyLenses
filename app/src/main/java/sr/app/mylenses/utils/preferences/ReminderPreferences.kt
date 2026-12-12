package sr.app.mylenses.utils.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.map
import java.time.LocalTime

internal val Context.reminderDataStore by preferencesDataStore(name = "reminders")

internal data class ReminderSettings(
    val time: LocalTime,
    val scheduledPair: Long?,
    val scheduledAt: Long?
)

internal class ReminderPreferences(private val store: DataStore<Preferences>) {
    private val minuteOfDay = intPreferencesKey("minuteOfDay")
    private val scheduledPair = longPreferencesKey("scheduledPair")
    private val scheduledAt = longPreferencesKey("scheduledAt")

    val settings = store.data.map {
        val minute = it[minuteOfDay]?.takeIf { value -> value in 0..1439 } ?: 9 * 60
        ReminderSettings(LocalTime.of(minute / 60, minute % 60), it[scheduledPair], it[scheduledAt])
    }

    suspend fun setTime(time: LocalTime) {
        store.edit { it[minuteOfDay] = time.hour * 60 + time.minute }
    }

    suspend fun rememberAlarm(pairId: Long?, at: Long?) {
        store.edit {
            if (pairId != null && at != null) {
                it[scheduledPair] = pairId
                it[scheduledAt] = at
            } else {
                it.remove(scheduledPair)
                it.remove(scheduledAt)
            }
        }
    }
}
