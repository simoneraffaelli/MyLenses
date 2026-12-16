package sr.app.mylenses.utils.data.store

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.DateTimeException
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset

internal data class StorePricePoint(val date: LocalDate, val amountCents: Long)

// A malformed optional series must never discard an otherwise valid price comparison.
// Preserve the seller's day order. Sorting or merging duplicate days could hide bad data.
internal fun readPriceHistory(data: JsonElement?, observedAt: String): List<StorePricePoint> {
    if (data !is JsonArray || data.size !in 1..30) return emptyList()
    try {
        val observedDay = if (observedAt.length == 10) LocalDate.parse(observedAt)
            else OffsetDateTime.parse(observedAt).withOffsetSameInstant(ZoneOffset.UTC).toLocalDate()
        val oldest = observedDay.minusDays(29)
        val points = ArrayList<StorePricePoint>(data.size)
        for (row in data) {
            if (row !is JsonObject) return emptyList()
            val day = row["date"] as? JsonPrimitive ?: return emptyList()
            val amount = row["amount_cents"] as? JsonPrimitive ?: return emptyList()
            if (!day.isString || day.content.length != 10 || amount.isString) return emptyList()
            val date = LocalDate.parse(day.content)
            val cents = amount.content.toLongOrNull() ?: return emptyList()
            if (cents <= 0 || date !in oldest..observedDay) return emptyList()
            if (points.isNotEmpty() && date <= points.last().date) return emptyList()
            points.add(StorePricePoint(date, cents))
        }
        return points
    } catch (_: DateTimeException) {
        return emptyList()
    }
}
