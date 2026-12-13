package sr.app.mylenses.utils.data.model

import org.joda.time.DateTime
import org.joda.time.DateTimeZone
import org.junit.Assert.assertEquals
import org.junit.Test
import sr.app.mylenses.utils.data.enums.Duration
import sr.app.mylenses.utils.data.enums.Type

class LensTest {

    @Test
    fun monthlyLensExpiresInTheFollowingYear() {
        val start = DateTime(2026, 12, 20, 9, 0, DateTimeZone.UTC)
        val lens = Lens(Type.Left, Duration.monthly, start)

        assertEquals(DateTime(2027, 1, 20, 9, 0, DateTimeZone.UTC), lens.expirationDate)
    }

    @Test
    fun fixedDayCountdownIgnoresOpeningHourAndNeverOverflows() {
        val start = DateTime(2027, 2, 1, 23, 30, DateTimeZone.UTC)
        val lens = Lens(Type.Left, Duration.monthly, start)
        val day = start.toLocalDate()
        assertEquals(31, lens.daysLeft(day.minusDays(1)))
        assertEquals(31, lens.daysLeft(day))
        assertEquals("2027-03-04", lens.expirationDate.toLocalDate().toString())
        assertEquals(1, lens.daysLeft(day.plusDays(30)))
        assertEquals(0, lens.daysLeft(day.plusDays(31)))
        assertEquals(0, lens.daysLeft(day.plusDays(32)))
        assertEquals(120, Duration.quarterly.days)
        assertEquals(Duration.quarterly, Duration.fromInt(120))
    }

    @Test
    fun weeklyLensIncludesLeapDay() {
        val start = DateTime(2028, 2, 23, 9, 0, DateTimeZone.UTC)
        val lens = Lens(Type.Right, Duration.weekly, start)

        assertEquals(DateTime(2028, 3, 1, 9, 0, DateTimeZone.UTC), lens.expirationDate)
    }
}
