package sr.app.mylenses.ui.shop

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import sr.app.mylenses.R
import sr.app.mylenses.utils.data.store.StoreOffer
import sr.app.mylenses.utils.data.store.StorePricePoint
import java.time.format.DateTimeFormatter

@Composable
internal fun OfferHistory(offer: StoreOffer, asOf: String) {
    val points = remember(offer, asOf) { offer.priceHistory(asOf) }
    if (points.isEmpty()) return
    var expanded by rememberSaveable(offer) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val label = stringResource(if (expanded) R.string.shop_history_hide else R.string.shop_history_show, offer.merchant)
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = label) { expanded = !expanded }
            .heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(painterResource(R.drawable.ic_indaco_stats), null, Modifier.size(18.dp), tint = colors.primary)
        Text(stringResource(R.string.shop_history), Modifier.weight(1f),
            style = MaterialTheme.typography.labelLarge, color = colors.primary)
        if (!expanded && points.size > 1) HistoryPlot(points, selected = null)
        Icon(painterResource(R.drawable.ic_indaco_next), null,
            Modifier.size(18.dp).rotate(if (expanded) -90f else 90f), tint = colors.primary)
    }
    if (expanded) HistoryPanel(points)
}

@Composable
private fun HistoryPanel(points: List<StorePricePoint>) {
    val colors = MaterialTheme.colorScheme
    val locale = LocalConfiguration.current.locales[0]
    val date = remember(locale) {
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "dMMM"), locale)
    }
    var cursor by rememberSaveable(points) { mutableIntStateOf(points.lastIndex) }
    val selected = cursor.coerceIn(points.indices)
    val point = points[selected]
    Column(
        Modifier.fillMaxWidth().background(colors.primary.copy(alpha = 0.07f), MaterialTheme.shapes.large)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(stringResource(R.string.shop_history_product),
            style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
        Text(pluralStringResource(R.plurals.shop_history_days, points.size, points.size),
            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        if (points.size > 1) {
            HistoryPlot(points, selected)
            Row(Modifier.fillMaxWidth()) {
                Text(points.first().date.format(date), Modifier.weight(1f),
                    style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                Text(points.last().date.format(date), Modifier.weight(1f), textAlign = TextAlign.End,
                    style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (points.size > 1) {
                IconButton(enabled = selected > 0, onClick = { cursor = selected - 1 }) {
                    Icon(painterResource(R.drawable.ic_indaco_back), stringResource(R.string.shop_history_previous))
                }
            }
            Column(
                Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val last = stringResource(R.string.shop_history_last, price(point.amountCents))
                Text(
                    stringResource(R.string.shop_history_point, point.date.format(date), last),
                    textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium, color = colors.primary
                )
                Text(
                    stringResource(R.string.shop_history_minimum, price(point.minimumCents)),
                    textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, color = colors.onSurface
                )
            }
            if (points.size > 1) {
                IconButton(enabled = selected < points.lastIndex, onClick = { cursor = selected + 1 }) {
                    Icon(painterResource(R.drawable.ic_indaco_next), stringResource(R.string.shop_history_next))
                }
            }
        }
        if (points.size > 1) {
            val low = points.minOf { it.minimumCents }
            val high = points.maxOf { it.amountCents }
            Text(
                if (low == high) stringResource(R.string.shop_history_flat)
                else stringResource(R.string.shop_history_range, price(low), price(high)),
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun HistoryPlot(points: List<StorePricePoint>, selected: Int?) {
    val chart = remember(points) { plotDays(points) }
    val accent = MaterialTheme.colorScheme.primary
    val guideline = MaterialTheme.colorScheme.outlineVariant
    val bounds = if (selected == null) Modifier.size(70.dp, 24.dp).padding(3.dp)
        else Modifier.fillMaxWidth().height(100.dp).padding(horizontal = 8.dp, vertical = 10.dp)
    Canvas(bounds) {
        if (selected != null) for (i in 0..2) {
            val y = i * size.height / 2f
            drawLine(guideline, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        }
        val coords = chart.map { Offset(it.x * size.width, it.y * size.height) }
        coords.forEachIndexed { index, point ->
            if (chart[index].connected) drawLine(accent, coords[index - 1], point,
                (if (selected == null) 1.5.dp else 2.dp).toPx())
            // The line tracks closing prices. A tick below it marks a lower daily minimum.
            val low = Offset(point.x, chart[index].minimumY * size.height)
            if (selected != null && low.y > point.y) {
                val cap = Offset(3.dp.toPx(), 0f)
                drawLine(accent, point, low, 1.dp.toPx())
                drawLine(accent, low - cap, low + cap, 2.dp.toPx())
            }
            drawCircle(accent, (if (selected == null) 1.dp else 2.5.dp).toPx(), point)
        }
        if (selected == null) {
            drawCircle(accent, 2.5.dp.toPx(), coords.last())
            return@Canvas
        }
        drawCircle(accent.copy(alpha = 0.2f), 8.dp.toPx(), coords[selected])
        drawCircle(accent, 4.dp.toPx(), coords[selected])
    }
}

internal data class PlotDay(val x: Float, val y: Float, val minimumY: Float, val connected: Boolean)

// Use calendar spacing. No interpolated prices across gaps or artificial movement on flat series.
internal fun plotDays(points: List<StorePricePoint>): List<PlotDay> {
    if (points.size < 2) return emptyList()
    val start = points.first().date.toEpochDay()
    val days = points.last().date.toEpochDay() - start
    val low = points.minOf { it.minimumCents }
    val high = points.maxOf { it.amountCents }
    fun level(amount: Long) = if (low == high) 0.5f else (high - amount).toFloat() / (high - low)
    return points.mapIndexed { i, point ->
        val day = point.date.toEpochDay()
        PlotDay(
            x = (day - start).toFloat() / days,
            y = level(point.amountCents),
            minimumY = level(point.minimumCents),
            connected = i > 0 && day - points[i - 1].date.toEpochDay() == 1L
        )
    }
}
