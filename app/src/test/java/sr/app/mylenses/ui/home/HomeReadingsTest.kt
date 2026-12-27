package sr.app.mylenses.ui.home

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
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

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun bothEyesNeedChangingFromTheSecondExpiryEvenWhenTheDatesDiffer() = runTest {
        val beforeMidnight = DateTime(2026, 12, 17, 23, 59, DateTimeZone.UTC)
        val days = calendarDays { beforeMidnight.plus(testScheduler.currentTime) }.take(3).toList()
        assertEquals(listOf(17, 18, 19), days.map { it.dayOfMonth })
        for (first in listOf(Type.Left, Type.Right)) {
            val pair = LensPair(
                Lens(Type.Left, Duration.weekly, if (first == Type.Left) opening else opening.plusDays(1)),
                Lens(Type.Right, Duration.weekly, if (first == Type.Right) opening else opening.plusDays(1)),
                true
            )
            val readings = days.map { HomeReadings(pair, it) }
            assertEquals(listOf(first, null, null), readings.map { it.singleEye })
            assertEquals(listOf(false, true, false), readings.map { it.hasOverdueAndDueToday })
        }
    }

    @Test
    fun summaryAndCardsFollowLocalExpiryDatesAcrossCalendarBoundaries() {
        fun verify(day: LocalDate, offsets: IntRange, left: Duration, right: Duration) {
            val noon = day.toDateTimeAtStartOfDay(DateTimeZone.forID("Europe/Rome")).withHourOfDay(12)
            for (leftOffset in offsets) for (rightOffset in offsets) {
                val pair = LensPair(
                    Lens(Type.Left, left, noon.plusDays(leftOffset - left.days)),
                    Lens(Type.Right, right, noon.plusDays(rightOffset - right.days)),
                    true
                )
                val readings = HomeReadings(pair, day)
                val case = "today=$day left=$leftOffset right=$rightOffset"
                val leftDays = leftOffset.coerceAtLeast(0)
                val rightDays = rightOffset.coerceAtLeast(0)
                val expectedEye = when {
                    leftDays < rightDays -> Type.Left
                    rightDays < leftDays -> Type.Right
                    else -> null
                }
                assertEquals(case, expectedEye, readings.singleEye)
                val mixed = (leftOffset < 0 && rightOffset == 0) || (rightOffset < 0 && leftOffset == 0)
                assertEquals(case, mixed, readings.hasOverdueAndDueToday)
                assertEquals(case, minOf(leftOffset, rightOffset), readings.untilChange)
                assertEquals(case, leftDays, readings.left.days)
                assertEquals(case, rightDays, readings.right.days)
            }
        }

        verify(LocalDate(2026, 12, 27), -30..30, Duration.monthly, Duration.monthly)
        for (day in listOf("2027-01-01", "2027-03-28", "2027-10-31", "2028-02-29")) {
            verify(LocalDate.parse(day), -6..6, Duration.weekly, Duration.annual)
        }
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
