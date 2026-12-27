package sr.app.mylenses.ui.home

import org.joda.time.Days
import org.joda.time.LocalDate
import sr.app.mylenses.utils.data.enums.Type
import sr.app.mylenses.utils.data.model.Lens
import sr.app.mylenses.utils.data.model.LensPair

internal data class Reading(val expiry: LocalDate, val days: Int, val level: Float)

internal class HomeReadings(pair: LensPair, today: LocalDate) {
    val left = pair.leftLens.reading(today)
    val right = pair.rightLens.reading(today)
    val next = minOf(left.expiry, right.expiry)
    private val latestExpiry = maxOf(left.expiry, right.expiry)
    // The existing daysLeft is clamped. Use the actual date to distinguish today from overdue.
    val untilChange = Days.daysBetween(today, next).days
    val hasOverdueAndDueToday = next < today && latestExpiry == today
    val singleEye = when {
        latestExpiry <= today -> null
        left.expiry < right.expiry -> Type.Left
        right.expiry < left.expiry -> Type.Right
        else -> null
    }

    private fun Lens.reading(day: LocalDate): Reading {
        val remaining = daysLeft(day)
        val level = if (duration.days > 0) remaining.toFloat() / duration.days else 0f
        return Reading(expirationDate.toLocalDate(), remaining, level.coerceIn(0f, 1f))
    }
}
