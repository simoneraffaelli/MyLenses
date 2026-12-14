package sr.app.mylenses.utils.notifications.local

import org.joda.time.DateTime
import org.junit.Assert.*
import org.junit.Test
import sr.app.mylenses.utils.data.database.models.LensPairEmbeddedModel
import sr.app.mylenses.utils.data.database.models.LensPairModel
import sr.app.mylenses.utils.data.enums.Duration
import sr.app.mylenses.utils.data.enums.Type
import sr.app.mylenses.utils.data.model.Lens
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class NotificationTimeTest {
    private val morning = LocalTime.of(9, 0)
    private val rome = ZoneId.of("Europe/Rome")

    private fun next(expiration: String, now: String, time: LocalTime = morning) =
        getNotificationTime(LocalDate.parse(expiration), time, ZonedDateTime.parse(now))

    @Test
    fun monthlyLensesAddedInDecember_keepJanuaryExpiration() {
        val lens = Lens(Type.Left, Duration.monthly, DateTime.parse("2026-12-20T09:00:00Z"))
        val actual = next(lens.expirationDate.toLocalDate().toString(), "2026-12-20T09:00Z")
        assertEquals(ZonedDateTime.parse("2027-01-20T09:00Z"), actual)
    }

    @Test
    fun futureExpirationInSameYear_keepsOriginalTime() {
        assertEquals(
            ZonedDateTime.parse("2026-12-31T09:00Z"),
            next("2026-12-31", "2026-11-30T09:00Z")
        )
    }

    @Test
    fun pastExpiration_movesReminderToFollowingDay() {
        assertEquals(
            ZonedDateTime.parse("2027-01-01T09:00Z"),
            next("2026-12-31", "2026-12-31T10:00Z")
        )
    }

    @Test
    fun overdueLensesUseTheNextLocalSlotWithoutCatchUp() {
        val time = LocalTime.of(18, 30)
        assertEquals(ZonedDateTime.parse("2026-12-12T18:30Z"), next("2026-12-05", "2026-12-12T11:00Z", time))
        assertEquals(ZonedDateTime.parse("2026-12-13T09:00Z"), next("2026-12-05", "2026-12-12T11:00Z"))
    }

    @Test
    fun reminderGroupingIncludesTheYearAndLeapDay() {
        fun expires(day: String, type: Type) = Lens(
            type, Duration.weekly, DateTime.parse(day).minusDays(7)
        ).map()
        fun reminders(day: String) = LensPairEmbeddedModel(
            LensPairModel(1L, true, 2L, 3L),
            expires("2027-03-01T09:00:00Z", Type.Left).apply { id = 2L },
            expires(day, Type.Right).apply { id = 3L }
        ).reminders(LocalDate.parse("2027-03-01"))

        for (day in listOf("2026-03-01T09:00:00Z", "2028-02-29T09:00:00Z")) {
            assertEquals(listOf(Type.Left, Type.Right), reminders(day).map { it.type })
        }
        val shared = reminders("2027-03-01T19:00:00Z").single()
        assertEquals(Type.Undefined, shared.type)
        assertEquals(listOf(2L, 3L), shared.lensIds)
    }

    @Test
    fun remindersFollowLocalTimeAcrossBothClockChanges() {
        listOf("2027-03-27", "2027-10-30").forEach { date ->
            val start = LocalDate.parse(date).atTime(12, 0).atZone(rome)
            val actual = getNotificationTime(start.toLocalDate(), morning, start)
            assertEquals(start.toLocalDate().plusDays(1), actual.toLocalDate())
            assertEquals(morning, actual.toLocalTime())
        }
    }

    @Test
    fun nonexistentTimeMovesThroughTheGapAndRepeatedTimeOnlyFiresOnce() {
        val time = LocalTime.of(2, 30)
        val spring = next("2027-03-28", "2027-03-28T00:00+01:00[Europe/Rome]", time)
        assertEquals(LocalTime.of(3, 30), spring.toLocalTime())
        val fall = next("2027-10-31", "2027-10-31T00:00+02:00[Europe/Rome]", time)
        assertEquals(fall.withEarlierOffsetAtOverlap(), fall)
        val later = fall.withLaterOffsetAtOverlap()
        assertEquals(later.toLocalDate().plusDays(1),
            getNotificationTime(fall.toLocalDate(), time, later, fall.toLocalDate()).toLocalDate())
    }

    @Test
    fun clockCorrectionDiscardsImpossibleReminderDatesButAllowsDateLineTravel() {
        val current = ZonedDateTime.parse("2026-12-08T10:00Z")
        val today = current.toLocalDate()
        assertEquals(today.plusDays(1),
            getNotificationTime(today, morning, current, LocalDate.parse("2030-01-01")).toLocalDate())
        assertEquals(today.plusDays(2),
            getNotificationTime(today, morning, current, today.plusDays(1)).toLocalDate())
    }

    @Test
    fun changingTimeZoneKeepsTheCalendarDayAndWallTime() {
        val now = ZonedDateTime.parse("2027-01-19T13:00Z")
        val date = LocalDate.parse("2027-01-20")
        val italy = getNotificationTime(date, morning, now.withZoneSameInstant(rome))
        val china = getNotificationTime(date, morning, now.withZoneSameInstant(ZoneId.of("Asia/Shanghai")))
        assertEquals(italy.toLocalDateTime(), china.toLocalDateTime())
        assertNotEquals(italy.toInstant(), china.toInstant())
    }
}
