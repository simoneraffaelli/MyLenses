package sr.app.mylenses.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import sr.app.mylenses.R
import sr.app.mylenses.ui.motion.indacoEntrance
import sr.app.mylenses.ui.theme.IndacoPage
import sr.app.mylenses.ui.theme.IndacoPanel
import sr.app.mylenses.utils.data.enums.Duration
import java.math.RoundingMode
import java.text.NumberFormat

private data class ChartColors(val onTime: Color, val late: Color, val track: Color)

private val LightChart = ChartColors(Color(0xFF5364E0), Color(0xFFAF623F), Color(0xFFE1E4F2))
private val DarkChart = ChartColors(Color(0xFFB6BAFF), Color(0xFFF6B493), Color(0xFF3C425F))

@Composable
internal fun ChartsScreen(
    state: ChartsUiState,
    title: String,
    emptyMessage: String,
    durationName: (Duration) -> String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = if (isSystemInDarkTheme()) DarkChart else LightChart
    val locale = LocalConfiguration.current.locales[0]
    val numbers = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    IndacoPage(title, onBack, modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            IndacoPanel {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ChartHeading(stringResource(R.string.charts_period))
                    if (state.total == 0) {
                        EmptyHistory(emptyMessage)
                    } else {
                        DeadlineRing(state.withinDeadline.toDouble() / state.total, colors)
                        CountRow(stringResource(R.string.charts_within), numbers.format(state.withinDeadline), colors.onTime)
                        CountRow(stringResource(R.string.charts_overdue), numbers.format(state.overdue), colors.late)
                        HorizontalDivider(color = colors.track)
                        CountRow(stringResource(R.string.charts_total), numbers.format(state.total))
                    }
                }
            }
            if (state.total == 0) return@Column

            IndacoPanel {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ChartHeading(stringResource(R.string.charts_by_duration))
                    val rows = state.byDuration.entries.sortedWith(
                        compareByDescending<Map.Entry<Duration, Int>> { it.value }.thenBy { it.key.ordinal }
                    )
                    for ((duration, count) in rows) {
                        if (count == 0) continue
                        val label = if (duration == Duration.undefined) {
                            stringResource(R.string.charts_unknown_duration)
                        } else {
                            durationName(duration)
                        }
                        DurationRow(label, numbers.format(count), count.toFloat() / state.total, colors)
                    }
                }
            }
            Text(
                text = stringResource(R.string.charts_note),
                modifier = Modifier.padding(horizontal = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ChartHeading(text: String) {
    Text(text, modifier = Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
}

@Composable
private fun EmptyHistory(message: String) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)
    ) {
        Box(Modifier.size(56.dp).background(colors.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_indaco_stats), contentDescription = null, tint = colors.onPrimaryContainer)
        }
        Text(message, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun DeadlineRing(fraction: Double, colors: ChartColors) {
    val locale = LocalConfiguration.current.locales[0]
    val percent = remember(locale) {
        NumberFormat.getPercentInstance(locale).apply { roundingMode = RoundingMode.HALF_UP }
    }
    val diameter = 176.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.3f)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier.widthIn(max = diameter).fillMaxWidth().aspectRatio(1f)
                .semantics(mergeDescendants = true) {},
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.matchParentSize().indacoEntrance(fraction)) {
                val unit = size.minDimension / 180f
                val width = 12f * unit
                val radius = 79f * unit
                if (fraction == 0.0 || fraction == 1.0) {
                    drawCircle(if (fraction == 1.0) colors.onTime else colors.late, radius, style = Stroke(width))
                } else {
                    val sweep = (360.0 * fraction).toFloat()
                    // Avoid rounding a small category out of the ring or covering it with the other cap.
                    val gap = if (minOf(sweep, 360f - sweep) > 15f) 14f else 0f
                    val stroke = Stroke(width, cap = if (gap > 0) StrokeCap.Round else StrokeCap.Butt)
                    val topLeft = center - Offset(radius, radius)
                    val bounds = Size(radius * 2, radius * 2)
                    val start = -90f + gap / 2
                    drawArc(colors.onTime, start, sweep - gap, false, topLeft, bounds, style = stroke)
                    drawArc(colors.late, start + sweep, 360f - sweep - gap, false, topLeft, bounds, style = stroke)
                }
            }
            Column(Modifier.fillMaxWidth(0.73f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = percent.format(fraction),
                    style = MaterialTheme.typography.headlineLarge.copy(lineHeight = 1.1.em),
                    autoSize = TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = 45.sp),
                    maxLines = 1
                )
                Text(
                    stringResource(R.string.charts_on_time),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun CountRow(label: String, value: String, dot: Color? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 26.dp).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (dot != null) Box(Modifier.size(11.dp).background(dot, CircleShape))
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Count(value)
    }
}

@Composable
private fun DurationRow(label: String, value: String, fraction: Float, colors: ChartColors) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 280.dp * LocalDensity.current.fontScale) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CountRow(label, value)
                DurationBar(fraction, colors, Modifier.fillMaxWidth())
            }
        } else {
            Row(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(label, Modifier.weight(1.15f), style = MaterialTheme.typography.bodyLarge)
                DurationBar(fraction, colors, Modifier.weight(1f))
                Count(value)
            }
        }
    }
}

@Composable
private fun DurationBar(fraction: Float, colors: ChartColors, modifier: Modifier) {
    Box(modifier.height(9.dp).background(colors.track, CircleShape)) {
        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().indacoEntrance(fraction).background(colors.onTime, CircleShape))
    }
}

@Composable
private fun Count(text: String) {
    Text(
        text = text,
        modifier = Modifier.widthIn(min = 24.dp),
        style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
        textAlign = TextAlign.End
    )
}
