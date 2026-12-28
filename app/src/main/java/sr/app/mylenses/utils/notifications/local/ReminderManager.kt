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
import sr.app.mylenses.utils.log.LogEvent
import sr.app.mylenses.utils.log.w
import sr.app.mylenses.utils.preferences.ReminderPreferences
import java.io.IOException
import java.time.LocalTime
import java.time.ZonedDateTime

internal class ReminderManager(
    context: Context,
    private val database: AppDatabase,
    private val preferences: ReminderPreferences,
    private val notifications: NotificationsHelper = NotificationsHelper(context),
    private val now: () -> ZonedDateTime = { ZonedDateTime.now() }
) {
    private val mutex = Mutex()
    private val scheduler = NotificationScheduler(context)
    private val dao = database.lensesDao()

    val time = preferences.settings.map { it.time }.distinctUntilChanged()

    suspend fun setTime(time: LocalTime) = mutex.withLock {
        withContext(NonCancellable) {
            preferences.setTime(time)
            refreshLocked(reportFailure = true)
        }
    }

    suspend fun refresh(silenceKey: String? = null) = mutex.withLock {
        withContext(NonCancellable) {
            refreshLocked(silenceKey)
        }
    }

    private suspend fun refreshLocked(silenceKey: String? = null, reportFailure: Boolean = false) {
        var pendingSilence = silenceKey
        try {
            if (silenceKey != null) {
                silence(silenceKey)
                pendingSilence = null
                scheduler.cancelSilenceRetry(silenceKey)
            }
            reconcile()
        } catch (failure: Exception) {
            if (failure !is IOException && failure !is SQLiteException) throw failure
            // The one-shot wake-up may already have fired. Retry even if the app stays closed.
            scheduler.retry(pendingSilence)
            if (reportFailure) throw failure
            w(LogEvent.REMINDERS_REFRESH, failure)
        }
    }

    private suspend fun silence(key: String) {
        // Persist the action even if DataStore is unavailable. Revalidate delayed actions in Room.
        val today = now().toLocalDate()
        val remaining = database.withTransaction {
            val reminders = dao.getActiveLensPair()?.reminders(today).orEmpty()
            reminders.firstOrNull { it.key == key }?.let {
                check(dao.muteReminders(it.lensIds) == it.lensIds.size)
            }
            reminders.filter { it.key != key && it.expiration <= today }
        }
        notifications.clearObsolete(remaining)
    }

    private suspend fun reconcile() = withContext(Dispatchers.IO) {
        val settings = preferences.settings.first()
        val current = now()
        val today = current.toLocalDate()
        val slotDay = reachedReminderDay(settings.time, settings.scheduledAt, current)
        val enabled = notifications.enabled()

        // Keep a wake-up for rearming if the process dies between reservation and delivery.
        if (enabled && slotDay != null) scheduler.retry()

        // Commit the delivery day before posting. A rollback must never replay a dismissed alert.
        val (original, due) = database.withTransaction {
            val active = dao.getActiveLensPair()
            val due = if (enabled && slotDay != null && active != null && settings.scheduledPair == active.pair.id) {
                // Do not advance the other eye's first reminder. Reserve the actual delivery day below.
                active.reminders(today).filter { it.dueOn(slotDay) }
            } else emptyList()
            for (reminder in due) {
                check(dao.markReminded(reminder.lensIds, today.toString()) == reminder.lensIds.size)
            }
            active to due
        }

        // A concurrent edit can change the pair or its expiration after the reservation.
        val active = if (due.isEmpty()) original else dao.getActiveLensPair()
        val reminders = active?.reminders(today).orEmpty()
        val valid = if (enabled) reminders.filter { it.expiration <= today } else emptyList()
        notifications.clearObsolete(valid)
        val rejected = due.filter { reminder ->
            valid.any { it.key == reminder.key } && !notifications.notify(reminder)
        }
        if (rejected.isNotEmpty()) {
            // Only a definite rejection can release a reservation. Keep the original slot for retry.
            database.withTransaction {
                val ids = rejected.flatMap { it.lensIds }
                for (lens in listOfNotNull(original?.leftLens, original?.rightLens)) {
                    if (lens.id in ids) dao.restoreReminder(lens.id, today.toString(), lens.remindedOn)
                }
            }
            if (notifications.enabled()) {
                scheduler.retry()
                return@withContext
            }
        }
        val next = if (enabled && rejected.isEmpty()) {
            reminders.minOfOrNull { it.next(settings.time, current) }
        } else null
        val at = next?.toInstant()?.toEpochMilli()
        val pairId = if (at != null) reminders.first().pairId else null
        if (settings.scheduledAt != at || settings.scheduledPair != pairId) {
            preferences.rememberAlarm(pairId, at)
        }
        scheduler.schedule(at)
    }
}
