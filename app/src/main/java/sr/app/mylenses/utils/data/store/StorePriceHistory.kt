package sr.app.mylenses.utils.data.store

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.DateTimeException
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset

internal data class StorePricePoint(val date: LocalDate, val amountCents: Long, val minimumCents: Long)

private fun JsonObject.cents(key: String): Long? {
    val value = this[key] as? JsonPrimitive ?: return null
    return value.content.toLongOrNull()?.takeIf { !value.isString && it > 0 }
}

// A malformed optional series must never discard an otherwise valid price comparison.
// Preserve the seller's day order. Sorting or merging duplicate days could hide bad data.
internal fun readPriceHistory(data: JsonElement?, asOf: String): List<StorePricePoint> {
    if (data !is JsonArray || data.size !in 1..30) return emptyList()
    try {
        val snapshotDay = OffsetDateTime.parse(asOf).withOffsetSameInstant(ZoneOffset.UTC).toLocalDate()
        val oldest = snapshotDay.minusDays(29)
        val points = ArrayList<StorePricePoint>(data.size)
        for (row in data) {
            if (row !is JsonObject) return emptyList()
            val day = row["date"] as? JsonPrimitive ?: return emptyList()
            val amount = row.cents("amount_cents") ?: return emptyList()
            val minimum = row.cents("minimum_cents") ?: return emptyList()
            if (!day.isString || day.content.length != 10 || minimum > amount) return emptyList()
            val date = LocalDate.parse(day.content)
            if (date !in oldest..snapshotDay) return emptyList()
            if (points.isNotEmpty() && date <= points.last().date) return emptyList()
            points.add(StorePricePoint(date, amount, minimum))
        }
        return points
    } catch (_: DateTimeException) {
        return emptyList()
    }
}
