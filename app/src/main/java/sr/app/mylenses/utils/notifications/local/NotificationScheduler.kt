package sr.app.mylenses.utils.notifications.local

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import sr.app.mylenses.utils.data.enums.Type

internal class NotificationScheduler(private val context: Context) {
    private val alarms = requireNotNull(context.getSystemService(AlarmManager::class.java))
    private val receiver = Intent(context, NotificationsBroadcastReceiver::class.java)

    fun schedule(at: Long?) {
        // Old builds used one repeating, action-less PendingIntent for each notification ID.
        Type.entries.forEach { cancelExisting(getNotificationId(it), receiver) }
        val intent = Intent(receiver).setAction(actionReminder)
        if (at == null) {
            cancelExisting(0, intent)
            return
        }

        // All lenses use the same local time. A single wake-up can serve both eyes.
        val alarm = PendingIntent.getBroadcast(
            context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm)
    }

    private fun cancelExisting(code: Int, intent: Intent) {
        val alarm = PendingIntent.getBroadcast(
            context, code, intent, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        alarms.cancel(alarm)
        alarm.cancel()
    }
}
