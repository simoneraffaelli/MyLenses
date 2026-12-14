package sr.app.mylenses.ui.home

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.joda.time.DateTime
import org.joda.time.DateTimeZone
import org.joda.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import sr.app.mylenses.ui.calendarDays
import sr.app.mylenses.utils.data.enums.Duration
import sr.app.mylenses.utils.data.enums.Type
import sr.app.mylenses.utils.data.model.Lens
import sr.app.mylenses.utils.data.model.LensPair

class HomeReadingsTest {
    private val today = LocalDate(2026, 12, 13)
    private val opening = DateTime(2026, 12, 10, 13, 30, DateTimeZone.UTC)

    private fun pair(left: Duration, right: Duration) =
        LensPair(Lens(Type.Left, left, opening), Lens(Type.Right, right, opening), true, 123L)

    @Test
    fun decemberMonthlyLensesCountIndividualDaysOverNewYear() {
        val readings = HomeReadings(pair(Duration.monthly, Duration.monthly), today)
        assertEquals(28, readings.left.days)
        assertEquals(28f / 31f, readings.left.level, 0.00001f)
        assertEquals(LocalDate(2027, 1, 10), readings.next)
        assertEquals(28, readings.untilChange)
        assertNull(readings.singleEye)
    }

    @Test
    fun unequalDurationsUseTheEarliestExpiryOnEitherSideAndKeepLateBarsEmpty() {
        val earlyLeft = pair(Duration.weekly, Duration.annual)
        val earlyRight = pair(Duration.annual, Duration.weekly)
        assertEquals(Type.Left, HomeReadings(earlyLeft, today).singleEye)
        assertEquals(Type.Right, HomeReadings(earlyRight, today).singleEye)
        val late = HomeReadings(earlyLeft, today.plusDays(6))
        assertEquals(-2, late.untilChange)
        assertEquals(0, late.left.days)
        assertEquals(0f, late.left.level, 0f)
        assertEquals(356, late.right.days)
    }

    @Test
    fun undefinedDurationAndFutureLocalOpeningDayNeverOverflowTheGauge() {
        val readings = HomeReadings(pair(Duration.undefined, Duration.annual), opening.toLocalDate().minusDays(1))
        assertEquals(0f, readings.left.level, 0f)
        assertEquals(1f, readings.right.level, 0f)
        assertEquals(365, readings.right.days)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun midnightChangesTomorrowToTodayWithoutAnotherPairEmission() = runTest {
        val pair = pair(Duration.monthly, Duration.weekly)
        val start = opening.plusDays(7).withTimeAtStartOfDay().minusMillis(50)
        val changes = mutableListOf<Int>()
        launch {
            calendarDays { start.plus(testScheduler.currentTime) }.take(2).collect { day ->
                changes.add(HomeReadings(pair, day).untilChange)
            }
        }
        runCurrent()
        assertEquals(listOf(1), changes)
        advanceTimeBy(50)
        runCurrent()
        assertEquals(listOf(1, 0), changes)
    }
}
