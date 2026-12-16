package sr.app.mylenses.ui.addnewlenses

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.joda.time.DateTimeZone
import org.joda.time.Days
import org.joda.time.LocalDate
import sr.app.mylenses.R

// Count civil days instead of 24-hour intervals. Index zero is the rightmost day.
internal class OpeningDays(val today: LocalDate, val first: LocalDate, selected: LocalDate) {
    private val last = maxOf(today, selected)
    val size = Days.daysBetween(first, last).days + 1
    val selectedIndex = Days.daysBetween(selected, last).days

    fun dayAt(index: Int): LocalDate = last.minusDays(index)
    fun selectable(day: LocalDate): Boolean = day in first..today
}

// Material date pickers encode a calendar date at midnight UTC, independently of the phone's zone.
internal fun LocalDate.pickerMillis(): Long = toDateTimeAtStartOfDay(DateTimeZone.UTC).millis
internal fun pickerDay(millis: Long): LocalDate = LocalDate(millis, DateTimeZone.UTC)

@Composable
internal fun OpeningDayPicker(
    title: String,
    selected: LocalDate,
    today: LocalDate,
    first: LocalDate,
    enabled: Boolean,
    onDay: (LocalDate) -> Unit
) {
    val locale = LocalConfiguration.current.locales[0]
    val days = remember(today, first, selected) { OpeningDays(today, first, selected) }
    var calendarOpen by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            TextButton(onClick = { calendarOpen = true }, enabled = enabled) {
                Text(selected.toString("d MMM yyyy", locale), modifier = Modifier.padding(end = 8.dp))
                Icon(painterResource(R.drawable.ic_indaco_calendar), stringResource(R.string.editor_calendar))
            }
        }
        DayStrip(days, enabled, onDay)
    }
    if (calendarOpen && enabled) {
        OpeningCalendar(
            days = days,
            selected = selected,
            onChoose = {
                calendarOpen = false
                onDay(it)
            },
            onDismiss = { calendarOpen = false }
        )
    }
}

@Composable
private fun DayStrip(days: OpeningDays, enabled: Boolean, onDay: (LocalDate) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val label = stringResource(R.string.editor_day_strip)
    val colors = MaterialTheme.colorScheme
    val target = (days.selectedIndex - 2).coerceAtLeast(0)
    val scroll = rememberLazyListState(initialFirstVisibleItemIndex = target)
    var lastSelection by rememberSaveable { mutableStateOf(days.selectedIndex) }
    LaunchedEffect(days.selectedIndex) {
        if (lastSelection != days.selectedIndex) {
            scroll.scrollToItem(target)
            lastSelection = days.selectedIndex
        }
    }
    val today = stringResource(R.string.editor_today)
    val density = LocalDensity.current
    val textWidth = rememberTextMeasurer().measure(today, style = MaterialTheme.typography.bodyMedium).size.width
    val todayWidth = with(density) { textWidth.toDp() + 6.dp }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxOf((maxWidth - 32.dp) / 5, 54.dp * density.fontScale, todayWidth)
        LazyRow(
            state = scroll,
            reverseLayout = true,
            modifier = Modifier.fillMaxWidth().selectableGroup().semantics { contentDescription = label },
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(count = days.size, key = { days.dayAt(it).toString() }) { index ->
                val day = days.dayAt(index)
                val selected = index == days.selectedIndex
                Surface(
                    selected = selected,
                    onClick = { onDay(day) },
                    enabled = enabled && days.selectable(day),
                    shape = MaterialTheme.shapes.large,
                    color = if (selected) colors.primary else colors.background,
                    contentColor = if (selected) colors.onPrimary else colors.onSurface,
                    modifier = Modifier.width(width).heightIn(min = 80.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 8.dp).clearAndSetSemantics {
                            contentDescription = day.toString("d MMMM yyyy", locale)
                        },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            if (day == days.today) today else day.toString("EEE", locale),
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center
                        )
                        Text(day.dayOfMonth.toString(), style = MaterialTheme.typography.titleLarge)
                        Text(day.toString("MMM", locale), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun OpeningCalendar(
    days: OpeningDays,
    selected: LocalDate,
    onChoose: (LocalDate) -> Unit,
    onDismiss: () -> Unit
) {
    val limits = remember(days) {
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = days.selectable(pickerDay(utcTimeMillis))
        }
    }
    val picker = rememberDatePickerState(
        initialSelectedDateMillis = selected.takeIf(days::selectable)?.pickerMillis(),
        initialDisplayedMonthMillis = minOf(selected, days.today).pickerMillis(),
        yearRange = days.first.year..days.today.year,
        selectableDates = limits
    )
    val choice = picker.selectedDateMillis?.let(::pickerDay)?.takeIf(days::selectable)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { choice?.let(onChoose) }, enabled = choice != null) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.editor_cancel)) }
        }
    ) {
        DatePicker(state = picker)
    }
}
