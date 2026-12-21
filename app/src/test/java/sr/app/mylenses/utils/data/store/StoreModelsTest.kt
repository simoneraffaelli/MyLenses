package sr.app.mylenses.utils.data.store

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import sr.app.mylenses.utils.data.store.StoreExamples.alba
import sr.app.mylenses.utils.data.store.StoreExamples.best
import sr.app.mylenses.utils.data.store.StoreExamples.first

class StoreModelsTest {
    @Test
    fun variantIdentityAndOpticsAreRequiredEvenWhenOneSellerIsEnough() {
        assertEquals(alba.id, alba.variantId)
        assertEquals(listOf("spherical"), alba.lensTypes)
        assertEquals("monthly", alba.replacement)
        assertEquals(1, alba.options.single().sellers)
        assertNull(alba.options.single().usualCents)
        for (field in listOf("variant_id", "model_id", "optics", "replacement", "id")) {
            assertThrows(IllegalArgumentException::class.java) {
                val _ = Json.decodeFromJsonElement<StoreProduct>(JsonObject(first.jsonObject - field))
            }
        }
        for (other in listOf("aria", alba.modelId)) {
            assertThrows(IllegalArgumentException::class.java) {
                val _ = Json.decodeFromJsonElement<StoreProduct>(JsonObject(first.jsonObject + ("id" to JsonPrimitive(other))))
            }
        }
    }

    @Test
    fun combinedTypesAndUsualPriceAreScopedToTheRightProductAndFormat() {
        val large = StoreExamples.option(90, 5300, 400).copy(usualCents = 5500)
        val item = alba.copy(optics = "toric+multifocal", options = alba.options + large)
        assertEquals(listOf("toric", "multifocal"), item.lensTypes)
        assertNull(item.options.first().usualCents)
        assertEquals(5500L, large.usualCents)
        assertEquals(5300L, large.best?.amountCents)
        assertEquals(5700L, large.best?.totalCents)
    }

    @Test
    fun onlyAComparableOfferOfThisVariantFormatAndQuantityCanWin() {
        for (wrong in listOf(
            best.copy(freshness = Freshness.YELLOW), best.copy(shippingCents = null, totalCents = null),
            best.copy(formatId = alba.id), best.copy(variantId = alba.modelId), best.copy(boxes = 2, lenses = 60)
        )) {
            assertThrows(IllegalArgumentException::class.java) {
                alba.copy(options = listOf(alba.options.single().copy(best = wrong)))
            }
        }
        assertThrows(IllegalArgumentException::class.java) { best.copy(promotion = "three_plus_one") }
        assertThrows(IllegalArgumentException::class.java) { best.copy(promotion = "coupon") }
        assertThrows(IllegalArgumentException::class.java) { best.copy(expiresAt = "2026-12-21T09:00:00Z") }
    }
}
