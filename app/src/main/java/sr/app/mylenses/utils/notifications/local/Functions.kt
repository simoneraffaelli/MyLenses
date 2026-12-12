package sr.app.mylenses.utils.notifications.local

import sr.app.mylenses.utils.data.enums.Type
import java.util.Calendar

fun getNotificationId(lensType: Type): Int {
    return when (lensType) {
        Type.Left -> leftLensNotificationId
        Type.Right -> rightLensNotificationId
        Type.Undefined -> lensesNotificationId
    }
}

internal fun getNotificationTime(expirationMillis: Long, now: Long = System.currentTimeMillis()): Long {
    if (expirationMillis >= now) return expirationMillis

    return Calendar.getInstance().apply {
        timeInMillis = expirationMillis
        add(Calendar.DATE, 1)
    }.timeInMillis
}
