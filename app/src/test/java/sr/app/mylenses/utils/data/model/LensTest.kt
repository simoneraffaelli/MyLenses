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
    fun weeklyLensIncludesLeapDay() {
        val start = DateTime(2028, 2, 23, 9, 0, DateTimeZone.UTC)
        val lens = Lens(Type.Right, Duration.weekly, start)

        assertEquals(DateTime(2028, 3, 1, 9, 0, DateTimeZone.UTC), lens.expirationDate)
    }
}
