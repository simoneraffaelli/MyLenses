package sr.app.mylenses.utils.notifications.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class ReminderSlotTest {
    private val slot = ZonedDateTime.parse("2026-12-31T23:59+01:00[Europe/Rome]")
    private val time = slot.toLocalTime()
    private val scheduledAt = slot.toInstant().toEpochMilli()

    @Test
    fun lateDeliveryRecoversOnlyTheLastHourAcrossMidnight() {
        for (minutes in listOf(0L, 2L, 60L)) {
            assertEquals(slot.toLocalDate(), reachedReminderDay(time, scheduledAt, slot.plusMinutes(minutes)))
        }
        assertNull(reachedReminderDay(time, scheduledAt, slot.plusHours(1).plusSeconds(1)))
        assertNull(reachedReminderDay(time, scheduledAt, slot.plusDays(1).plusMinutes(2)))
        val morning = slot.withHour(9).withMinute(0)
        assertEquals(morning.toLocalDate(), reachedReminderDay(
            morning.toLocalTime(), morning.toInstant().toEpochMilli(), morning.plusHours(6)
        ))
    }

    @Test
    fun anEarlyCancelledOrRescheduledSlotCannotBeReplayed() {
        val delayed = slot.plusMinutes(2)
        assertNull(reachedReminderDay(time, scheduledAt, slot.minusSeconds(1)))
        assertNull(reachedReminderDay(time, null, delayed))
        assertNull(reachedReminderDay(LocalTime.of(23, 58), scheduledAt, delayed))
        assertNull(reachedReminderDay(time, scheduledAt, delayed.withZoneSameInstant(ZoneId.of("Asia/Shanghai"))))
    }
}
