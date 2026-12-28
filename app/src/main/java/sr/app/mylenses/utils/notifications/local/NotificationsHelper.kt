package sr.app.mylenses.utils.notifications.local

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import sr.app.mylenses.utils.data.enums.Type
import sr.app.mylenses.utils.log.LogEvent
import sr.app.mylenses.utils.log.w

internal class NotificationsHelper(
    private val context: Context,
    private val post: (Int, Notification) -> Unit = NotificationManagerCompat.from(context)::notify
) {
    private val manager = requireNotNull(context.getSystemService(NotificationManager::class.java))

    fun enabled(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return false

        return manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(channelId)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun clearObsolete(current: List<Reminder>) {
        val ids = Type.entries.map { getNotificationId(it) }
        manager.activeNotifications.filter { it.tag == null && it.id in ids }.forEach { posted ->
            val key = posted.notification.extras.getString(reminderKey)
            if (current.none { it.notificationId == posted.id && it.key == key }) {
                manager.cancel(posted.id)
            }
        }
    }

    fun notify(reminder: Reminder): Boolean {
        if (!enabled()) return false
        val notification = NotificationBuilder.build(context, reminder)
        return try {
            post(reminder.notificationId, notification)
            true
        } catch (failure: SecurityException) {
            // Permission may have changed between the check and delivery.
            w(LogEvent.REMINDERS_PERMISSION, failure)
            false
        } catch (failure: RuntimeException) {
            // The system may have accepted the post. Keep today's reservation and arm tomorrow.
            w(LogEvent.REMINDERS_DELIVERY, failure)
            true
        }
    }
}
