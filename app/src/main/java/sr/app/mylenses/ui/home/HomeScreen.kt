package sr.app.mylenses.ui.home

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import org.joda.time.LocalDate
import sr.app.mylenses.R
import sr.app.mylenses.ui.motion.HomeMotion
import sr.app.mylenses.ui.motion.motionTouch
import sr.app.mylenses.ui.motion.rememberHomeMotion
import sr.app.mylenses.ui.theme.IndacoPanel
import sr.app.mylenses.utils.data.enums.Type
import sr.app.mylenses.utils.data.curiosities.Curiosity
import java.text.NumberFormat
import java.time.DateTimeException
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class HomeLabels(val left: String, val right: String, val didYouKnow: String)

@Composable
internal fun HomeScreen(
    state: HomeUiState,
    today: LocalDate,
    labels: HomeLabels,
    facts: List<Curiosity>,
    autoRotate: Boolean,
    onSettings: () -> Unit,
    onStocks: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (Long, Type) -> Unit,
    modifier: Modifier = Modifier,
    fillReady: Boolean = true
) {
    val motion = rememberHomeMotion()
    val scroll = rememberScrollState()
    val pair = state.pair
    val readings = remember(pair, today) { pair?.let { HomeReadings(it, today) } }
    val dark = isSystemInDarkTheme()
    val scale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = maxWidth
        val short = maxHeight < 630.dp
        val stacked = width < 310.dp || width < 310.dp * scale
        Column(
            Modifier.fillMaxWidth().verticalScroll(scroll).padding(bottom = 8.dp)
        ) {
            Summary(motion, readings, state.stocks == null, dark, short, onSettings)
            val count = state.stocks ?: return@Column
            Column(Modifier.fillMaxWidth().padding(horizontal = 17.dp)) {
                if (readings == null || pair == null) {
                    EmptyPair(onAdd)
                } else {
                    val fill = rememberPairFill(pair.id, fillReady)
                    val left: @Composable (Modifier) -> Unit = {
                        EyeCard(motion, fill, labels.left, readings.left, today, false, dark, { onEdit(pair.id, Type.Left) }, it)
                    }
                    val right: @Composable (Modifier) -> Unit = {
                        EyeCard(motion, fill, labels.right, readings.right, today, true, dark, { onEdit(pair.id, Type.Right) }, it)
                    }
                    if (stacked) {
                        left(Modifier)
                        Spacer(Modifier.height(12.dp))
                        right(Modifier)
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            left(Modifier.weight(1f))
                            right(Modifier.weight(1f))
                        }
                    }
                }
                StockRow(count, onStocks, showBars = width >= 360.dp && scale <= 1.2f && count < 10_000, short = short)
                CuriosityCard(labels.didYouKnow, facts, autoRotate && !scroll.isScrollInProgress)
            }
        }
    }
}

@Composable
private fun Summary(
    motion: HomeMotion,
    readings: HomeReadings?,
    loading: Boolean,
    dark: Boolean,
    short: Boolean,
    onSettings: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val caption = when {
        loading || readings == null || readings.hasOverdueAndDueToday -> R.string.home_your_lenses
        readings.untilChange < 0 -> R.string.home_late
        else -> R.string.home_next
    }
    val next = when {
        loading -> stringResource(R.string.home_loading)
        readings == null -> stringResource(R.string.home_empty)
        readings.untilChange < 0 -> stringResource(R.string.home_replace)
        readings.untilChange == 0 -> stringResource(R.string.editor_today)
        readings.untilChange == 1 -> stringResource(R.string.home_tomorrow)
        else -> dateLabel(readings.next, "MMMMd")
    }
    val detail = when {
        loading -> null
        readings == null -> R.string.home_no_reminder
        readings.singleEye == Type.Left -> R.string.home_left
        readings.singleEye == Type.Right -> R.string.home_right
        else -> R.string.home_both
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val diameter = (maxWidth * (if (short) 0.53f else 0.56f)).coerceAtMost(245.dp)
        val titleSize = (maxWidth.value * 0.0745f).coerceIn(23f, 35f).sp
        val largeText = LocalDensity.current.fontScale > 1.3f
        val inset = (maxWidth * 0.065f).coerceAtMost(30.dp)
        val orb = if (largeText) diameter * 0.65f else diameter
        IndacoOrb(
            motion,
            dark,
            Modifier.align(Alignment.BottomEnd)
                .offset(x = orb * 0.09f, y = orb * 0.1f)
                .size(orb)
        )
        Column(
            Modifier.fillMaxWidth()
                .heightIn(min = diameter)
                .padding(start = inset, end = orb * 0.78f, top = 6.dp, bottom = 16.dp)
                .semantics(mergeDescendants = true) { heading() }
        ) {
            Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                Text(stringResource(caption), style = typography.bodyLarge, color = colors.onSurfaceVariant)
            }
            Text(
                text = next,
                style = typography.headlineLarge.copy(
                    fontSize = titleSize,
                    lineHeight = 1.16.em
                ),
                color = colors.onSurface
            )
            if (detail != null) {
                Text(
                    text = stringResource(detail),
                    modifier = Modifier.padding(top = 9.dp),
                    style = typography.bodyLarge,
                    color = colors.onSurfaceVariant
                )
            }
        }
        IconButton(onClick = onSettings, modifier = Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 12.dp)) {
            Icon(painterResource(R.drawable.ic_indaco_gear), stringResource(R.string.settings_title), tint = colors.onSurface)
        }
    }
}

@Composable
private fun dateLabel(day: LocalDate, skeleton: String): String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(day, locale, skeleton) {
        formatHomeDate(day, DateFormat.getBestDateTimePattern(locale, skeleton), locale)
    }
}

// Android may return standalone months (LLL/LLLL), which Joda-Time cannot parse.
internal fun formatHomeDate(day: LocalDate, pattern: String, locale: Locale): String {
    val date = java.time.LocalDate.of(day.year, day.monthOfYear, day.dayOfMonth)
    return try {
        date.format(DateTimeFormatter.ofPattern(pattern, locale))
    } catch (_: IllegalArgumentException) {
        day.toString("d MMM", locale)
    } catch (_: DateTimeException) {
        day.toString("d MMM", locale)
    }
}

@Composable
private fun EyeCard(
    motion: HomeMotion,
    fill: State<Float>,
    label: String,
    reading: Reading,
    today: LocalDate,
    right: Boolean,
    dark: Boolean,
    onEdit: () -> Unit,
    modifier: Modifier
) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val locale = LocalConfiguration.current.locales[0]
    val number = remember(locale, reading.days) { NumberFormat.getIntegerInstance(locale).format(reading.days) }
    val date = dateLabel(reading.expiry, "MMMd")
    val expiry = when {
        reading.expiry < today -> stringResource(R.string.home_expired, date)
        reading.expiry == today -> stringResource(R.string.editor_expires_today)
        else -> stringResource(R.string.home_expires, date)
    }
    val edit = if (right) R.string.home_edit_right else R.string.home_edit_left
    IndacoPanel(modifier) {
        Column(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}
                .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), style = typography.bodyLarge)
                IconButton(onClick = onEdit, modifier = Modifier.size(48.dp)) {
                    Icon(painterResource(R.drawable.ic_indaco_edit), stringResource(edit), Modifier.size(20.dp))
                }
            }
            Row(
                Modifier.fillMaxWidth().motionTouch(motion, orb = false).padding(end = 8.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        number,
                        style = typography.headlineLarge.copy(lineHeight = 1.05.em, fontFeatureSettings = "tnum"),
                        autoSize = TextAutoSize.StepBased(minFontSize = 21.sp, maxFontSize = if (reading.days >= 100) 44.sp else 54.sp),
                        maxLines = 1
                    )
                    Text(
                        pluralStringResource(R.plurals.home_days, reading.days),
                        style = typography.bodyMedium,
                        color = colors.onSurfaceVariant
                    )
                }
                LiquidLevel(motion, reading.level, fill, right, dark, Modifier.size(34.dp, 84.dp))
            }
            Text(expiry, Modifier.padding(end = 6.dp), style = typography.bodyMedium, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun EmptyPair(onAdd: () -> Unit) {
    IndacoPanel {
        Column(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onAdd).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Box(Modifier.size(46.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), Alignment.Center) {
                Icon(painterResource(R.drawable.ic_indaco_plus), null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Text(stringResource(R.string.home_add), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.home_add_hint),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
private fun StockRow(count: Int, onClick: () -> Unit, showBars: Boolean, short: Boolean) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp).heightIn(min = if (short) 50.dp else 64.dp)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(painterResource(R.drawable.ic_indaco_stock), null, tint = colors.onSurface)
            Text(stringResource(R.string.stocks_title), style = MaterialTheme.typography.bodyLarge, color = colors.onSurface)
        }
        Row(
            Modifier.weight(1.25f),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showBars) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    repeat(6) { index ->
                        val ink = if (count > index * 4) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.2f)
                        Box(Modifier.size(3.dp, 15.dp).background(ink, CircleShape))
                    }
                }
            }
            Text(
                pluralStringResource(R.plurals.home_stock, count, count),
                modifier = Modifier.weight(1f, fill = false),
                textAlign = TextAlign.End,
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodyLarge
            )
            Icon(painterResource(R.drawable.ic_indaco_next), null, Modifier.width(18.dp), tint = colors.onSurfaceVariant)
        }
    }
}
