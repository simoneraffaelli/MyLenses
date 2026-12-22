package sr.app.mylenses.ui.shop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import sr.app.mylenses.utils.data.store.StoreExamples

class CatalogSelectionTest {
    private val lens = StoreExamples.alba.copy(
        brandKey = "cw5Dm_m0QxSfS9FO4t_6Uw",
        replacement = "quarterly",
        options = listOf(
            StoreExamples.option(30, 1750),
            StoreExamples.option(60, 3200).copy(best = null, deliveredSellers = 0),
            StoreExamples.option(90, 5300, 400)
        )
    )
    private val combined = lens.copy(replacement = "monthly", name = "Vision", optics = "toric+multifocal")

    @Test
    fun filtersCombineBrandAndReplacementWithAllChosenTypes() {
        val filters = CatalogSelection(
            setOf(checkNotNull(lens.brandKey), "yv7K_loQRbugxxRhq0w5kw"), setOf("monthly", "daily"), setOf("toric", "multifocal")
        )
        assertTrue(filters.matches(combined))
        assertFalse(filters.matches(combined.copy(optics = "toric")))
        assertFalse(filters.matches(combined.copy(brandKey = null)))
        assertFalse(filters.matches(combined.copy(replacement = "annual")))
        assertTrue(CatalogSelection().matches(lens))
        assertTrue(CatalogSelection(periods = setOf("other")).matches(lens))
        val request = filters.search("vISion")
        assertEquals(filters.brands, request.brands)
        assertEquals(filters.periods, request.frequencies)
        assertEquals(filters.types, request.types)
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
