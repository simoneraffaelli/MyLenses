package sr.app.mylenses.ui.shop

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import sr.app.mylenses.utils.data.store.Availability
import sr.app.mylenses.utils.data.store.CatalogExamples
import sr.app.mylenses.utils.data.store.StoreFilters
import sr.app.mylenses.utils.data.store.StoreDetail
import sr.app.mylenses.utils.data.store.StoreSearch
import sr.app.mylenses.utils.data.store.StoreError
import sr.app.mylenses.utils.data.store.StoreExamples
import sr.app.mylenses.utils.data.store.StoreExamples.body
import sr.app.mylenses.utils.data.store.StoreExamples.data
import sr.app.mylenses.utils.data.store.StoreOffer
import sr.app.mylenses.utils.data.store.StorePage
import sr.app.mylenses.utils.data.store.StoreProduct
import sr.app.mylenses.utils.data.store.StoreReply
import sr.app.mylenses.utils.data.store.StoreRepository
import sr.app.mylenses.utils.data.store.StoreRequest
import java.time.Clock
import java.time.ZoneOffset

class ShopContractTest {
    private val clock = Clock.fixed(StoreExamples.now, ZoneOffset.UTC)
    private val replies = ArrayDeque<StoreReply>()
    private val validators = mutableListOf<String?>()
    private val views = mutableListOf<String?>()
    private val store = StoreRepository(
        transport = { key, _, validator ->
            views += key.params["view"]
            validators += validator
            replies.removeFirst()
        },
        tokens = { "local" },
        clock = clock,
        elapsedMillis = { 1_000L }
    )
    private val source = object : ShopSource {
        override val mode = "catalog"
        override suspend fun markets(revision: String?) = store.load(StoreRequest.markets(revision))
        override suspend fun products(request: StoreRequest<StorePage<StoreProduct>>) = store.load(request)
        override suspend fun filters(request: StoreRequest<StoreFilters>) = store.load(request)
        override suspend fun detail(request: StoreRequest<StoreDetail>) = store.load(request)
        override suspend fun offers(request: StoreRequest<StorePage<StoreOffer>>) = store.load(request)
    }

    private fun ok(text: String, tag: String? = null) = StoreReply("1", 200, text, tag, ttlMillis = 30_000)
    private fun renewed(tag: String) = StoreReply("1", 304, etag = tag, ttlMillis = 9_000)
    private fun read() = ShopRead(source, clock, { 1_000L })

    @Test
    fun availabilitySurvivesRevalidationAndMustMatchTheCatalogWinner() = runTest {
        val page = data.getValue("without_link").jsonObject
        val row = page.getValue("items").jsonArray.single().jsonObject
        val quote = Json.encodeToJsonElement(StoreExamples.presumed.copy(availability = Availability.IN_STOCK))
        val original = row.getValue("options").jsonArray.single().jsonObject
        val option = JsonObject(original + ("best" to quote))
        val products = JsonObject(page.toMutableMap().apply {
            put("revision", JsonPrimitive(StoreExamples.context.revision))
            put("total", JsonPrimitive(1))
            put("limit", JsonPrimitive(25))
            put("next_offset", JsonNull)
            val item = JsonObject(row + mapOf(
                "brand_key" to JsonPrimitive("cw5Dm_m0QxSfS9FO4t_6Uw"), "options" to JsonArray(listOf(option))
            ))
            put("items", JsonArray(listOf(item)))
        }).toString()
        val offers = JsonObject(data.getValue("offers").jsonObject.toMutableMap().apply {
            put("limit", JsonPrimitive(100))
            put("items", JsonArray(listOf(quote)))
        }).toString()
        val selection = StoreExamples.alba.select(StoreExamples.small)
        val market = ok(body("markets"))
        val detail = ok(body("detail"))
        val catalogTag = "\"presumed-catalog\""
        val offersTag = "\"presumed-offers\""
        val presumed = ok(products.replace("in_stock", "presumed"), catalogTag)
        val seller = ok(offers.replace("in_stock", "presumed"), offersTag)
        replies.addAll(listOf(market, presumed, detail, seller, market, renewed(catalogTag), detail, renewed(offersTag)))
        val initial = read().load(selection).state
        val current = read().load(selection).state
        assertEquals(initial, current)
        assertEquals(listOf(null, catalogTag, null, offersTag), validators.takeLast(4))
        val offer = current.offers.single()
        assertEquals(Availability.PRESUMED, offer.availability)
        assertEquals(offer, current.products.single().options.single().best)
        assertEquals(2000L, offer.amountCents)
        assertEquals(2299L, offer.totalCents)
        assertNull(offer.productUrl())
        assertTrue(offer.priceHistory(StoreExamples.context.asOf).isEmpty())

        // Same seller, amount and revision, but an incompatible stock assertion.
        replies.addAll(listOf(market, renewed(catalogTag), detail, ok(offers)))
        try {
            read().load(selection)
            throw AssertionError("Mismatched availability reached the comparison")
        } catch (failure: ReadFailure) {
            assertEquals(StoreError.INVALID_RESPONSE, failure.failure.reason)
        }
        // A previous server can ignore the header and still return a consistent in_stock view.
        val previous = "f".repeat(64)
        fun old(text: String) = ok(text.replace(StoreExamples.context.revision, previous))
        replies.addAll(listOf(old(market.body), old(products), old(detail.body), old(offers)))
        assertEquals(Availability.IN_STOCK, read().load(selection).state.offers.single().availability)
        assertTrue(validators.takeLast(4).all { it == null })
        assertTrue(replies.isEmpty())
    }

    @Test
    fun previousServiceCannotAuthorizeFilteredResultsEvenWithAnEmptySuccessfulReply() = runTest {
        val market = ok(body("markets"))
        val first = data.getValue("first").jsonObject
        fun oldPage(empty: Boolean) = ok(JsonObject(first.toMutableMap().apply {
            put("limit", JsonPrimitive(25))
            put("total", JsonPrimitive(if (empty) 0 else 1))
            put("count", JsonPrimitive(if (empty) 0 else 1))
            put("next_offset", kotlinx.serialization.json.JsonNull)
            if (empty) put("items", JsonArray(emptyList()))
        }).toString())
        val criteria = StoreSearch(drops = true)
        suspend fun rejected(reason: StoreError, vararg responses: StoreReply) {
            views.clear()
            replies += market
            replies.addAll(responses.toList())
            try {
                read().load(null, criteria)
                throw AssertionError("Previous service accepted as catalog")
            } catch (failure: ReadFailure) {
                assertEquals(reason, failure.failure.reason)
            }
            assertTrue(replies.isEmpty())
            assertEquals(listOf(null) + List(responses.size) { "catalog" }, views)
        }
        rejected(StoreError.INVALID_PARAMETERS, StoreReply("1", 400, """{"error":"invalid_parameters"}"""))
        rejected(StoreError.INVALID_RESPONSE, oldPage(false))
        rejected(StoreError.INVALID_RESPONSE, oldPage(true), ok(body("filters")))
        rejected(StoreError.INVALID_RESPONSE, oldPage(true), ok(CatalogExamples.body("filters")))
        replies.addAll(listOf(market, oldPage(true), ok(CatalogExamples.body("zero"))))
        val current = read().load(null, criteria)
        assertTrue(current.state.products.isEmpty() && current.state.context != null)
        assertTrue(replies.isEmpty())
    }

    @Test
    fun fullReadCanOnlyRenewMatchingPagesAndWithdrawsLinksAfterAnOfferConflict() = runTest {
        // Store v1 examples separate the two products at limit=1. The catalog requests 25 at a time.
        val first = data.getValue("first").jsonObject
        val second = data.getValue("second").jsonObject
        val products = JsonObject(first.toMutableMap().apply {
            put("limit", JsonPrimitive(25))
            put("count", JsonPrimitive(2))
            put("next_offset", second.getValue("next_offset"))
            val rows = first.getValue("items").jsonArray + second.getValue("items").jsonArray
            put("items", JsonArray(rows.map {
                JsonObject(it.jsonObject + ("brand_key" to JsonPrimitive("cw5Dm_m0QxSfS9FO4t_6Uw")))
            }))
        }).toString()
        val offers = body("offers").replace("\"limit\":null", "\"limit\":100")
        val market = ok(body("markets"))
        val detail = ok(body("detail"))
        val productsTag = "W/\"products\""
        val offersTag = "W/\"offers\""
        val firstRead = listOf(market, ok(products, productsTag), detail, ok(offers, offersTag))
        val renewal = listOf(market, renewed(productsTag), detail, renewed(offersTag))
        replies.addAll(firstRead + renewal)
        val selection = StoreExamples.alba.select(StoreExamples.small)
        val initial = read().load(selection)
        val secondRead = read().load(selection)
        assertEquals(31_000L, initial.deadline)
        assertEquals(10_000L, secondRead.deadline)
        assertEquals(initial.state, secondRead.state)
        assertEquals(StoreExamples.best.url, secondRead.state.offers.single().productUrl())
        assertEquals(listOf(null, productsTag, null, offersTag), validators.takeLast(4))

        replies.addAll(renewal.dropLast(1) + StoreReply("1", 409, body("changed_page")))
        try {
            read().load(selection)
            throw AssertionError("A conflict cannot return the cached seller")
        } catch (failure: ReadFailure) {
            assertEquals(StoreError.CATALOG_CHANGED, failure.failure.reason)
        }
        // The replacement is another revision of the same products with link authorization removed.
        val stripped = data.getValue("without_link").jsonObject
        val old = StoreExamples.context.revision
        val new = stripped.getValue("revision").toString().trim('"')
        fun replaceLink(text: String) = text.replace(old, new)
            .replace("\"https://www.1000lenti.it/alba-30-lenti/\"", "null")
            .replace("[\"www.1000lenti.it\"]", "[]")
        replies.addAll(listOf(ok(replaceLink(market.body)), ok(replaceLink(products)),
            ok(replaceLink(detail.body)), ok(replaceLink(offers))))
        val replacement = read().load(selection)
        assertTrue(replies.isEmpty())
        assertTrue(validators.takeLast(4).all { it == null })
        assertEquals(new, replacement.state.context?.revision)
        assertNull(replacement.state.offers.single().productUrl())
        assertEquals(2299L, replacement.state.offers.single().totalCents)
    }
}
