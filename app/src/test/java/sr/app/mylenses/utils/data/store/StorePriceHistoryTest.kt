package sr.app.mylenses.utils.data.store

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import sr.app.mylenses.ui.shop.plotDays
import java.time.LocalDate

class StorePriceHistoryTest {
    private val date = LocalDate.of(2026, 12, 15)

    private val reader = Json { ignoreUnknownKeys = true }
    private val example = checkNotNull(javaClass.getResourceAsStream("/store/store-v3.examples.json"))
        .bufferedReader().use { Json.parseToJsonElement(it.readText()) }.jsonObject
        .getValue("offers").jsonObject.getValue("items").jsonArray.single().jsonObject

    private fun offer(raw: String?): StoreOffer {
        val fields = example - "price_history"
        val body = if (raw == null) fields else fields + ("price_history" to Json.parseToJsonElement(raw))
        return reader.decodeFromJsonElement(JsonObject(body))
    }

    private fun entry(day: String, amount: String, minimum: String = amount) =
        """{"date":"$day","amount_cents":$amount,"minimum_cents":$minimum}"""

    @Test
    fun historyBelongsToTheExactSellerAndExcludesShipping() {
        val offer = reader.decodeFromJsonElement<StoreOffer>(example)
        assertEquals("76385e02-1faf-4b58-8976-b1f720685bb7", offer.shopId)
        assertEquals(2299L, offer.totalCents)
        assertEquals(listOf(StorePricePoint(date.plusDays(3), 2000, 2000)), offer.priceHistory(offer.verifiedAt))
    }

    @Test
    fun sparseDailyMinimumAndLastPriceUseSnapshotWindowNotSellerVerification() {
        val series = """[${entry("2026-11-20", "2300")},${entry("2026-12-18", "2000", "1800")}]"""
        val quote = offer(series)
        val points = quote.priceHistory("2026-12-19T13:00:00Z")
        assertEquals(listOf(StorePricePoint(date.minusDays(25), 2300, 2300),
            StorePricePoint(date.plusDays(3), 2000, 1800)), points)
        assertTrue(quote.priceHistory("2026-12-20T13:00:00Z").isEmpty())
    }

    @Test
    fun malformedOptionalHistoryNeverDisablesTheSellerOrShowsPartialData() {
        val day = entry("2026-12-14", "2199")
        val invalid = listOf(null, "[]", "null", "{}", "[$day,$day]",
            "[$day,${entry("2026-12-11", "99")}]", "[${entry("2026-11-15", "2000")}]",
            "[$day,${entry("2026-12-16", "99")}]", "[$day,${entry("2026-02-29", "99")}]",
            "[$day,{}]", "[$day,${entry("2026-12-15", "0")}]",
            "[$day,${entry("2026-12-15", "22.95")}]", "[$day,${entry("2026-12-15", "\"100\"")}]",
            "[$day,${entry("2026-12-15", "9223372036854775808")}]",
            """[$day,{"date":"2026-12-15","amount_cents":100}]""",
            "[$day,${entry("2026-12-15", "100", "null")}]",
            "[$day,${entry("2026-12-15", "100", "0")}]",
            "[$day,${entry("2026-12-15", "100", "101")}]",
            "[$day,${entry("2026-12-15", "100", "1.5")}]",
            "[$day,${entry("2026-12-15", "100", "\"5\"")}]")
        for (history in invalid) {
            val quote = offer(history)
            assertEquals(2000L, quote.amountCents)
            assertTrue(history, quote.priceHistory("2026-12-15T12:00:00Z").isEmpty())
        }
    }

    @Test
    fun dayBoundariesUseUtcAndALoneReadingDoesNotCreateATrend() {
        val json = Json.parseToJsonElement("""[${entry("2026-12-15", "2200")}]""")
        val readings = readPriceHistory(json, "2026-12-14T21:15:00-03:00")
        assertEquals(listOf(StorePricePoint(date, 2200, 2200)), readings)
        assertTrue(plotDays(readings).isEmpty())
    }

    @Test
    fun calendarGapsBreakTheLineAndFlatSeriesAreCentred() {
        val readings = listOf(StorePricePoint(date.minusDays(4), 3400, 3300), StorePricePoint(date.minusDays(3), 2800, 2800),
            StorePricePoint(date, 3100, 2900))
        val plot = plotDays(readings)
        assertEquals(listOf(0f, 0.25f, 1f), plot.map { it.x })
        assertEquals(listOf(0f, 1f, 0.5f), plot.map { it.y })
        assertEquals(listOf(false, true, false), plot.map { it.connected })
        assertEquals(listOf(1f / 6f, 1f, 5f / 6f), plot.map { it.minimumY })
        assertTrue(plotDays(readings.map { it.copy(amountCents = 3400, minimumCents = 3400) }).all { it.y == 0.5f })
    }
}
