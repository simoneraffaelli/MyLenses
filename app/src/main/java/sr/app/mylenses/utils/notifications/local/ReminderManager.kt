package sr.app.mylenses.utils.notifications.local

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import sr.app.mylenses.utils.data.database.AppDatabase
import sr.app.mylenses.utils.log.w
import sr.app.mylenses.utils.preferences.ReminderPreferences
import java.io.IOException
import java.time.LocalTime
import java.time.ZonedDateTime

internal class ReminderManager(
    context: Context,
    private val database: AppDatabase,
    private val preferences: ReminderPreferences,
    private val now: () -> ZonedDateTime = { ZonedDateTime.now() }
) {
    private val mutex = Mutex()
    private val scheduler = NotificationScheduler(context)
    private val notifications = NotificationsHelper(context)
    private val dao = database.lensesDao()

    val time = preferences.settings.map { it.time }.distinctUntilChanged()

    suspend fun setTime(time: LocalTime) = mutex.withLock {
        withContext(NonCancellable) {
            preferences.setTime(time)
            refreshLocked(reportFailure = true)
        }
    }

    suspend fun refresh(silenceKey: String? = null) = mutex.withLock {
        refreshLocked(silenceKey)
    }

    private suspend fun refreshLocked(silenceKey: String? = null, reportFailure: Boolean = false) {
        try {
            reconcile(silenceKey)
        } catch (failure: Exception) {
            if (failure !is IOException && failure !is SQLiteException) throw failure
            // The one-shot wake-up may already have fired. Retry even if the app stays closed.
            scheduler.retry()
            if (reportFailure) throw failure
            w(failure)
        }
    }

    private suspend fun reconcile(silenceKey: String? = null) = withContext(Dispatchers.IO) {
        val settings = preferences.settings.first()
        val current = now()
        val today = current.toLocalDate()
        val slot = today.atTime(settings.time).atZone(current.zone)
        val enabled = notifications.enabled()

        // Resolve every wake-up and action against Room, including alarms from older builds.
        val reminders = database.withTransaction {
            val active = dao.getActiveLensPair() ?: return@withTransaction emptyList<Reminder>()
            val pending = active.reminders(today)
            pending.firstOrNull { it.key == silenceKey }?.let {
                check(dao.muteReminders(it.lensIds) == it.lensIds.size)
            }
            val valid = pending.filter { it.key != silenceKey && it.expiration <= today }
            notifications.clearObsolete(if (enabled) valid else emptyList())

            // Only deliver a slot we actually armed for this pair and this local day.
            // A delayed alarm can still arrive today, but we never replay missed days.
            if (enabled && settings.scheduledPair == active.pair.id &&
                settings.scheduledAt == slot.toInstant().toEpochMilli() && !current.isBefore(slot)
            ) {
                valid.filter { it.dueOn(today) }.forEach {
                    if (notifications.notify(it)) {
                        check(dao.markReminded(it.lensIds, today.toString()) == it.lensIds.size)
                    }
                }
            }
            dao.getActiveLensPair()?.reminders(today).orEmpty()
        }

        if (reminders.isEmpty()) notifications.clearObsolete(emptyList())
        val next = if (enabled) reminders.minOfOrNull { it.next(settings.time, current) } else null
        val at = next?.toInstant()?.toEpochMilli()
        val pairId = if (at != null) reminders.first().pairId else null
        if (settings.scheduledAt != at || settings.scheduledPair != pairId) {
            preferences.rememberAlarm(pairId, at)
        }
        scheduler.schedule(at)
    }
}
