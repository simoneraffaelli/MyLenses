package sr.app.mylenses.utils.data.store

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import sr.app.mylenses.ui.shop.plotDays
import java.time.Instant
import java.time.LocalDate

class StorePriceHistoryTest {
    private val date = LocalDate.of(2026, 12, 15)

    private fun offers(raw: String?): List<StoreOffer> {
        val fixture = checkNotNull(javaClass.getResourceAsStream("/store/mobile.json"))
            .bufferedReader().use { Json.parseToJsonElement(it.readText()) }.jsonObject
        val page = fixture.getValue("offers").jsonObject
        val items = page.getValue("items").jsonArray.toMutableList()
        if (raw != null) {
            items[1] = JsonObject(items[1].jsonObject + ("price_history" to Json.parseToJsonElement(raw)))
        }
        val body = JsonObject(page + ("items" to JsonArray(items)))
        val request = StoreRequest.offers("IT", "alcon-dailies-total-1", StoreFormat(30, 1))
        val response = StoreDecoder.decode(request, body.toString(), Instant.parse("2026-12-15T14:00:00Z"),
            restarted = false, revalidated = false)
        return (response as StoreResult.Loaded<StorePage<StoreOffer>>).data.items
    }

    private fun entry(day: String, amount: String) = """{"date":"$day","amount_cents":$amount}"""

    @Test
    fun historyBelongsToTheExactSellerAndExcludesShipping() {
        val rows = offers("""[${entry("2026-11-16", "2300")},${entry("2026-12-15", "2200")}]""")
        assertTrue(rows.first().priceHistory.isEmpty())
        assertEquals("mille", rows[1].shopId)
        assertEquals(2600L, rows[1].totalCents)
        assertEquals(listOf(StorePricePoint(date.minusDays(29), 2300), StorePricePoint(date, 2200)),
            rows[1].priceHistory)
        assertTrue(rows.last().priceHistory.isEmpty())
    }

    @Test
    fun malformedOptionalHistoryNeverDisablesTheSellerOrShowsPartialData() {
        val day = entry("2026-12-14", "2199")
        val invalid = listOf(null, "[]", "null", "{}", "[$day,$day]",
            "[$day,${entry("2026-12-11", "99")}]", "[${entry("2026-11-15", "2000")}]",
            "[$day,${entry("2026-12-16", "99")}]", "[$day,${entry("2026-02-29", "99")}]",
            "[$day,{}]", "[$day,${entry("2026-12-15", "0")}]",
            "[$day,${entry("2026-12-15", "22.95")}]", "[$day,${entry("2026-12-15", "\"100\"")}]",
            "[$day,${entry("2026-12-15", "9223372036854775808")}]")
        for (history in invalid) {
            val offer = offers(history)[1]
            assertEquals(2200L, offer.amountCents)
            assertTrue(history, offer.priceHistory.isEmpty())
        }
    }

    @Test
    fun dayBoundariesUseUtcAndALoneReadingDoesNotCreateATrend() {
        val json = Json.parseToJsonElement("""[${entry("2026-12-15", "2200")}]""")
        val readings = readPriceHistory(json, "2026-12-14T21:15:00-03:00")
        assertEquals(listOf(StorePricePoint(date, 2200)), readings)
        assertTrue(plotDays(readings).isEmpty())
    }

    @Test
    fun calendarGapsBreakTheLineAndFlatSeriesAreCentred() {
        val readings = listOf(StorePricePoint(date.minusDays(4), 3400), StorePricePoint(date.minusDays(3), 2800),
            StorePricePoint(date, 3100))
        val plot = plotDays(readings)
        assertEquals(listOf(0f, 0.25f, 1f), plot.map { it.x })
        assertEquals(listOf(0f, 1f, 0.5f), plot.map { it.y })
        assertEquals(listOf(false, true, false), plot.map { it.connected })
        assertTrue(plotDays(readings.map { it.copy(amountCents = 3400) }).all { it.y == 0.5f })
    }
}
