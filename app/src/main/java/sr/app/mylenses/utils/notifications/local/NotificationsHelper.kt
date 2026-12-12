package sr.app.mylenses.utils.notifications.local

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import sr.app.mylenses.utils.data.enums.Type
import sr.app.mylenses.utils.log.w

internal class NotificationsHelper(private val context: Context) {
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
        return try {
            NotificationManagerCompat.from(context).notify(
                reminder.notificationId, NotificationBuilder.build(context, reminder)
            )
            true
        } catch (failure: SecurityException) {
            // Permission may have changed between the check and delivery.
            w(failure)
            false
        }
    }
}
