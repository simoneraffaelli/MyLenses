package sr.app.mylenses.utils.notifications.local

import sr.app.mylenses.utils.data.database.models.LensModel
import sr.app.mylenses.utils.data.database.models.LensPairEmbeddedModel
import sr.app.mylenses.utils.data.enums.Type
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

internal data class Reminder(
    val pairId: Long,
    val type: Type,
    val expiration: LocalDate,
    val lensIds: List<Long>,
    val lastReminder: LocalDate?
) {
    val notificationId get() = getNotificationId(type)
    val key get() = "$pairId/$notificationId/$expiration"

    fun dueOn(day: LocalDate): Boolean =
        expiration <= day && (lastReminder == null || lastReminder < day)

    fun next(time: LocalTime, now: ZonedDateTime) =
        getNotificationTime(expiration, time, now, lastReminder)
}

internal fun LensPairEmbeddedModel.reminders(today: LocalDate = LocalDate.now()): List<Reminder> {
    if (!pair.isActive) return emptyList()

    fun LensModel.reminder(): Reminder? {
        if (reminderMuted || endDate != null || duration.days <= 0) return null
        val start = LocalDate.parse(initDay ?: initDate.toLocalDate().toString())
        return Reminder(
            pair.id, type, start.plusDays(duration.days.toLong()), listOf(id),
            remindedOn?.let { LocalDate.parse(it) }?.trustedOn(today)
        )
    }

    val left = leftLens.reminder()
    val right = rightLens.reminder()
    if (left == null || right == null || left.expiration != right.expiration) {
        return listOfNotNull(left, right)
    }
    return listOf(
        left.copy(
            type = Type.Undefined,
            lensIds = left.lensIds + right.lensIds,
            lastReminder = listOfNotNull(left.lastReminder, right.lastReminder).maxOrNull()
        )
    )
}
