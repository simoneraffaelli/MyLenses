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
import sr.app.mylenses.utils.data.store.StoreExamples.presumed

class StoreModelsTest {
    @Test
    fun presumedIsLimitedToOneOrdinaryBoxWithoutLinkPromotionOrHistory() {
        val option = StoreExamples.small.copy(best = presumed)
        assertEquals(2299L, option.best?.totalCents)
        assertThrows(IllegalArgumentException::class.java) { presumed.copy(boxes = 2, lenses = 60) }
        assertThrows(IllegalArgumentException::class.java) { presumed.copy(url = best.url) }
        assertThrows(IllegalArgumentException::class.java) { presumed.copy(allowedDomains = best.allowedDomains) }
        assertThrows(IllegalArgumentException::class.java) { presumed.copy(promotion = "automatic") }
        assertThrows(IllegalArgumentException::class.java) { presumed.copy(promotionUntil = best.validUntil) }
        assertThrows(IllegalArgumentException::class.java) { presumed.copy(historyData = first) }
        assertThrows(IllegalArgumentException::class.java) { option.copy(usualCents = 2500) }
        val deal = StoreDeal(alba.id, alba.name, alba.brand, presumed, 3, 100, 2500, 8.04, false, null)
        assertThrows(IllegalArgumentException::class.java) {
            deal.copy(historyConfirmed = true, history = StoreHistory(2500, 8.04, true))
        }
        assertThrows(IllegalArgumentException::class.java) {
            option.copy(best = presumed.copy(shippingCents = null, totalCents = null))
        }
    }

    @Test
    fun everyPresumedOfferMustBeGreenAndBoundedByOneDayFromVerification() {
        assertEquals(instant(presumed.verifiedAt).plusSeconds(86_400), presumed.deadline)
        val late = presumed.deadline.plusNanos(1000).toString()
        assertThrows(IllegalArgumentException::class.java) { presumed.copy(freshness = Freshness.YELLOW) }
        assertThrows(IllegalArgumentException::class.java) { presumed.copy(expiresAt = late) }
        assertThrows(IllegalArgumentException::class.java) { presumed.copy(validUntil = late) }
        assertThrows(IllegalArgumentException::class.java) { presumed.copy(greenUntil = late, expiresAt = late) }
        assertThrows(IllegalArgumentException::class.java) {
            presumed.copy(greenUntil = best.expiresAt, expiresAt = best.expiresAt, validUntil = best.expiresAt)
        }
    }

    @Test
    fun unknownOrAbsentAvailabilityIsNeverInferredFromAnOrdinaryPrice() {
        val request = StoreRequest.products("IT", limit = 1)
        val current = StoreExamples.body("without_link")
        for (invalid in listOf(current.replace("in_stock", "unknown"), current.replace("availability", "omitted"))) {
            assertEquals(StoreResult.Failure(StoreError.INVALID_RESPONSE),
                StoreDecoder.decode(request, invalid, StoreExamples.now, 30_000))
        }
    }

    @Test
    fun newCatalogPagesNeedBrandAndPriceMetadataButStillCompareToAnUnpricedV1Detail() {
        val pin = CatalogExamples.revision
        val request = StoreRequest.catalog("IT", StoreSearch(), pin, limit = 1)
        val current = CatalogExamples.body("first")
        fun decode(body: String) = StoreDecoder.decode(request, body, StoreExamples.now, 30_000)
        val loaded = decode(current) as StoreResult.Loaded
        val row = loaded.data.items.single()
        assertEquals("cw5Dm_m0QxSfS9FO4t_6Uw", row.brandKey)
        assertEquals(alba.withoutPrices(), row.withoutPrices())
        val historic = StoreExamples.body("first").replace(StoreExamples.context.revision, pin)
        for (incompatible in listOf(
            historic,
            current.replace("\"brand_key\"", "\"old_brand_key\""),
            current.replace("cw5Dm_m0QxSfS9FO4t_6Uw", "Test"),
            current.replace("\"best\"", "\"old_best\""),
            current.replace("\"usual_cents\"", "\"old_usual_cents\"")
        )) {
            assertEquals(StoreResult.Failure(StoreError.INVALID_RESPONSE), decode(incompatible))
        }
        val changed = current.replace(pin, "0".repeat(64)).replace("\"ready\"", "\"disabled\"")
        assertEquals(StoreResult.Failure(StoreError.CATALOG_CHANGED), decode(changed))
    }

    @Test
    fun equalQuantitiesDoNotCollapseDistinctFormatsOrMakeTheirWinnersInterchangeable() {
        val small = StoreExamples.small
        val id = StoreExamples.id("same size another format")
        val alternate = small.copy(formatId = id, best = best.copy(formatId = id))
        val product = alba.copy(options = listOf(small, alternate))
        assertEquals(listOf(small.formatId, id), product.options.map { it.best?.formatId })
        assertEquals(listOf(small.formatId, id), product.withoutPrices().options.map { it.formatId })
        assertThrows(IllegalArgumentException::class.java) { alternate.copy(best = best) }
        assertThrows(IllegalArgumentException::class.java) { alba.copy(options = listOf(small, small)) }
    }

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
