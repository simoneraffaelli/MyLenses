package sr.app.mylenses.utils.data.model

import org.joda.time.DateTime
import org.joda.time.Days
import org.joda.time.LocalDate
import sr.app.mylenses.utils.data.database.models.LensModel
import sr.app.mylenses.utils.data.mapper.Mapper
import sr.app.mylenses.utils.data.enums.Duration
import sr.app.mylenses.utils.data.enums.Type

class Lens(
    val type: Type,
    val duration: Duration,
    val initDate: DateTime,
    val endDate: DateTime? = null,
    val endDay: LocalDate? = endDate?.toLocalDate()
) : Mapper<LensModel> {

    val expirationDate: DateTime = initDate.plusDays(duration.days)
    val timeLeft get() = daysLeft(LocalDate.now())
    val usage get() = if (duration.days > 0) timeLeft.toFloat() / duration.days else 0f

    internal fun daysLeft(today: LocalDate): Int {
        if (endDate != null || duration.days <= 0) return 0
        return Days.daysBetween(today, expirationDate.toLocalDate()).days.coerceIn(0, duration.days)
    }

    override fun map(): LensModel {
        return LensModel(
            type = type,
            duration = duration,
            initDate = initDate,
            endDate = endDate,
            endDay = endDay?.toString()
        )
    }
}
