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

// Allow travel across the date line, but do not suppress reminders for years after a clock correction.
internal fun LocalDate.trustedOn(today: LocalDate) = takeIf { it <= today.plusDays(2) }

internal fun getNotificationTime(
    expiration: LocalDate,
    time: LocalTime,
    now: ZonedDateTime,
    lastReminder: LocalDate? = null
): ZonedDateTime {
    var day = maxOf(expiration, now.toLocalDate())
    lastReminder?.trustedOn(now.toLocalDate())?.let { if (day <= it) day = it.plusDays(1) }

    val candidate = day.atTime(time).atZone(now.zone)
    return if (candidate.isBefore(now)) day.plusDays(1).atTime(time).atZone(now.zone) else candidate
}
