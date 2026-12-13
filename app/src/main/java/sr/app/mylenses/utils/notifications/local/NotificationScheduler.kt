package sr.app.mylenses.utils.notifications.local

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.core.net.toUri
import sr.app.mylenses.utils.data.enums.Type
import java.util.concurrent.TimeUnit

internal class NotificationScheduler(private val context: Context) {
    private val alarms = requireNotNull(context.getSystemService(AlarmManager::class.java))
    private val receiver = Intent(context, NotificationsBroadcastReceiver::class.java)

    // A separate PendingIntent keeps a still-valid daily alarm intact during recovery.
    fun retry(silenceKey: String? = null) {
        val intent = if (silenceKey == null) Intent(receiver).setAction(actionReminder)
        else silenceIntent(context, silenceKey)
        val pending = PendingIntent.getBroadcast(
            context, retryCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarms.setAndAllowWhileIdle(
            AlarmManager.ELAPSED_REALTIME_WAKEUP,
            SystemClock.elapsedRealtime() + TimeUnit.MINUTES.toMillis(15),
            pending
        )
    }

    fun cancelSilenceRetry(key: String) = cancelExisting(retryCode, silenceIntent(context, key))

    fun schedule(at: Long?) {
        // Old builds used one repeating, action-less PendingIntent for each notification ID.
        Type.entries.forEach { cancelExisting(getNotificationId(it), receiver) }
        val intent = Intent(receiver).setAction(actionReminder)
        if (at == null) {
            cancelExisting(0, intent)
            cancelExisting(retryCode, intent)
            return
        }

        // All lenses use the same local time. A single wake-up can serve both eyes.
        val alarm = PendingIntent.getBroadcast(
            context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm)
        cancelExisting(retryCode, intent)
    }

    companion object {
        const val retryCode = 1

        // Action and data are part of PendingIntent identity. Each silence retry is independent.
        fun silenceIntent(context: Context, key: String) =
            Intent(context, NotificationsBroadcastReceiver::class.java).apply {
                action = actionSilence
                data = "mylenses://reminder/${key}".toUri()
                putExtra(reminderKey, key)
            }
    }

    private fun cancelExisting(code: Int, intent: Intent) {
        val alarm = PendingIntent.getBroadcast(
            context, code, intent, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        alarms.cancel(alarm)
        alarm.cancel()
    }
}
