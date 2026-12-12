package sr.app.mylenses.utils.notifications.local

import sr.app.mylenses.utils.data.enums.Type
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

fun getNotificationId(lensType: Type): Int {
    return when (lensType) {
        Type.Left -> leftLensNotificationId
        Type.Right -> rightLensNotificationId
        Type.Undefined -> lensesNotificationId
    }
}

internal fun getNotificationTime(
    expiration: LocalDate,
    time: LocalTime,
    now: ZonedDateTime,
    lastReminder: LocalDate? = null
): ZonedDateTime {
    var day = maxOf(expiration, now.toLocalDate())
    if (lastReminder != null && day <= lastReminder) day = lastReminder.plusDays(1)

    val candidate = day.atTime(time).atZone(now.zone)
    return if (candidate.isBefore(now)) day.plusDays(1).atTime(time).atZone(now.zone) else candidate
}
