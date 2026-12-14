package sr.app.mylenses.ui.home

import org.joda.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class HomeDateTest {
    @Test
    fun standaloneMonthPatternsKeepTheLocalDay() {
        val day = LocalDate(2026, 12, 23)
        val persian = Locale.forLanguageTag("fa-IR")
        for (pattern in listOf("d LLL", "d LLLL")) {
            val label = formatHomeDate(day, pattern, persian)
            assertTrue(label, label.startsWith("23 ") && label.length > 3)
        }
        assertEquals("December 23", formatHomeDate(day, "LLLL d", Locale.US))
    }

    @Test
    fun newYearAndUnknownPatternsKeepTheCalendarDate() {
        val day = LocalDate(2026, 12, 31).plusDays(1)
        assertEquals("1 gennaio", formatHomeDate(day, "d MMMM", Locale.ITALY))
        assertEquals("January 1", formatHomeDate(day, "MMMM d", Locale.US))
        assertEquals("1 Jan", formatHomeDate(day, "d {unsupported}", Locale.US))
        assertEquals("1 Jan", formatHomeDate(day, "d HH", Locale.US))
    }
}
