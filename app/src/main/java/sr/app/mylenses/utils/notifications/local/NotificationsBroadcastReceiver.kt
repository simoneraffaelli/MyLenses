package sr.app.mylenses.utils.notifications.local

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.joda.time.DateTimeZone
import sr.app.mylenses.utils.data.repository.RepositoryManager
import sr.app.mylenses.utils.log.LogEvent
import sr.app.mylenses.utils.log.e
import java.util.TimeZone

class NotificationsBroadcastReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        // Only alarms registered by earlier releases can arrive without an action.
        if (intent.action == null && !intent.hasExtra("notification-id")) return

        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                handle(intent, RepositoryManager.reminders)
            } catch (failure: Exception) {
                e(LogEvent.REMINDERS_RECEIVER, failure)
            } finally {
                pending.finish()
            }
        }
    }

    internal suspend fun handle(intent: Intent, reminders: ReminderManager) {
        val silenceKey = when (intent.action) {
            actionSilence -> intent.getStringExtra(reminderKey)
            Intent.ACTION_TIMEZONE_CHANGED -> {
                DateTimeZone.setDefault(DateTimeZone.forTimeZone(TimeZone.getDefault()))
                null
            }
            null, // Legacy alarm
            actionReminder,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            NotificationManager.ACTION_APP_BLOCK_STATE_CHANGED,
            NotificationManager.ACTION_NOTIFICATION_CHANNEL_BLOCK_STATE_CHANGED -> null
            else -> return
        }

        reminders.refresh(silenceKey)
    }
}
