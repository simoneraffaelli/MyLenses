package sr.app.mylenses.utils.notifications.local

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class NotificationTimeTest {

    @Test
    fun monthlyLensesAddedInDecember_keepJanuaryExpiration() {
        val now = Instant.parse("2026-12-20T09:00:00Z").toEpochMilli()
        val expiration = Instant.parse("2027-01-20T09:00:00Z").toEpochMilli()

        assertEquals(expiration, getNotificationTime(expiration, now))
    }

    @Test
    fun futureExpirationInSameYear_keepsOriginalTime() {
        val now = Instant.parse("2026-11-30T09:00:00Z").toEpochMilli()
        val expiration = Instant.parse("2026-12-31T09:00:00Z").toEpochMilli()

        assertEquals(expiration, getNotificationTime(expiration, now))
    }

    @Test
    fun pastExpiration_movesReminderToFollowingDay() {
        val now = Instant.parse("2026-12-31T10:00:00Z").toEpochMilli()
        val expiration = Instant.parse("2026-12-31T09:00:00Z").toEpochMilli()
        val expected = Instant.parse("2027-01-01T09:00:00Z").toEpochMilli()

        assertEquals(expected, getNotificationTime(expiration, now))
    }
}
