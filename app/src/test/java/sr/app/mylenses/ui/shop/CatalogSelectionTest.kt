package sr.app.mylenses.ui.shop

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import sr.app.mylenses.utils.data.store.StoreProduct

class CatalogSelectionTest {
    private val raw = checkNotNull(javaClass.getResourceAsStream("/store/mobile.json"))
        .bufferedReader().use { it.readText() }
    private val lens = Json.decodeFromJsonElement<StoreProduct>(
        Json.parseToJsonElement(raw).jsonObject.getValue("products").jsonObject.getValue("items").jsonArray.single()
    )
    private val combined = lens.copy(
        replacement = "monthly", line = "Vision", lensTypes = listOf("toric", "multifocal")
    )

    @Test
    fun filtersCombineBrandAndReplacementWithAllChosenTypes() {
        val filters = CatalogSelection(
            setOf(lens.brand, "Other"), setOf("monthly", "daily"), setOf("toric", "multifocal")
        )
        assertTrue(filters.matches(combined))
        assertFalse(filters.matches(combined.copy(lensTypes = listOf("toric"))))
        assertFalse(filters.matches(combined.copy(brand = "Missing")))
        assertFalse(filters.matches(combined.copy(replacement = null)))
        assertTrue(CatalogSelection().matches(lens))
        assertEquals(listOf(combined), filterProducts(listOf(lens, combined), "vISion"))
        assertEquals(CatalogSelection(setOf(lens.brand)), filters.restrictTo(listOf(lens)))
    }

    @Test
    fun priceDropFilterOpensTheExactDiscountedOption() {
        val product = lens.copy(options = lens.options.map { if (it.pack == 90) it.copy(usualCents = 6000) else it })
        val filters = CatalogSelection(drops = true)
        assertFalse(filters.matches(lens))
        assertTrue(filters.matches(product))
        assertEquals(90, product.startingOption(drops = true).pack)
        assertEquals(30, product.startingOption(drops = false).pack)
    }

    @Test
    fun compareDeliveredRatiosBeforeRoundingAndPutUnknownShippingLast() {
        val first = lens.options.first()
        val last = lens.options.last()
        val offer = requireNotNull(last.best)
        // 52.49 / 90 is cheaper than 17.50 / 30 although both display 0.58.
        val discounted = last.copy(best = offer.copy(amountCents = 4849, totalCents = 5249))
        val options = listOf(lens.options[1], first, discounted)
        assertEquals(listOf(90, 30, 60), options.sortedWith(byDeliveredUnit).map { it.pack })
        val samePrice = last.copy(best = offer.copy(amountCents = 4850, totalCents = 5250))
        assertEquals(0, compareUnitCost(first, samePrice))
    }
}
