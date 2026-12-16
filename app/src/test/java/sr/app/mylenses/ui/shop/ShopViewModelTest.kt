package sr.app.mylenses.ui.shop

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import sr.app.mylenses.utils.data.store.ClickSource
import sr.app.mylenses.utils.data.store.ClickTransport
import sr.app.mylenses.utils.data.store.FakeClickPreferences
import sr.app.mylenses.utils.data.store.MarketStatus
import sr.app.mylenses.utils.data.store.StoreClicks
import sr.app.mylenses.utils.data.store.StoreTokenSource
import sr.app.mylenses.utils.data.store.StoreDeal
import sr.app.mylenses.utils.data.store.StoreDecoder
import sr.app.mylenses.utils.data.store.StoreError
import sr.app.mylenses.utils.data.store.StoreFormat
import sr.app.mylenses.utils.data.store.StoreMarket
import sr.app.mylenses.utils.data.store.StoreMarkets
import sr.app.mylenses.utils.data.store.StoreOffer
import sr.app.mylenses.utils.data.store.StorePage
import sr.app.mylenses.utils.data.store.StoreProduct
import sr.app.mylenses.utils.data.store.StoreRequest
import sr.app.mylenses.utils.data.store.StoreResult
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class ShopViewModelTest {
    private val now = Instant.parse("2026-12-16T13:59:58Z")
    private val source = Catalog()
    private val saved = SavedStateHandle()
    private val model = ShopViewModel(source, saved, Clock.fixed(now, ZoneOffset.UTC))
    private val state get() = model.uiState.value
    private val selection = Comparison("alcon-dailies-total-1", "Dailies Total 1", StoreFormat(30, 1))

    @Before
    fun setup() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun cleanup() {
        model.viewModelScope.cancel()
        Dispatchers.resetMain()
    }

    private fun runShopTest(block: suspend TestScope.() -> Unit) = runTest {
        try {
            block()
        } finally {
            // Stop the foreground expiry timer before runTest drains virtual time.
            model.stop()
        }
    }

    @Test
    fun explicitDeliveryChoiceThenNoFallbackAndNoReadsWhileStopped() = runShopTest {
        model.start()
        runCurrent()
        assertTrue(source.calls.isEmpty())
        source.country = "DE"
        model.enter()
        runCurrent()
        assertEquals(MarketStatus.UNSUPPORTED, state.status)
        assertEquals(listOf("markets"), source.calls)
        source.country = "IT"
        source.status = MarketStatus.DISABLED
        model.refresh()
        runCurrent()
        assertEquals(MarketStatus.DISABLED, state.status)
        model.stop()
        source.status = MarketStatus.READY
        model.refresh()
        runCurrent()
        assertEquals(2, source.calls.size)
        model.start()
        runCurrent()
        assertEquals(1, state.deals.size)
        model.leave()
        assertFalse(state.entered)
        assertTrue(state.deals.isEmpty())
    }

    @Test
    fun dealsMatchAllWordsInBrandAndModelLocally() = runShopTest {
        model.start()
        model.enter()
        runCurrent()
        val deals = state.deals
        assertEquals(selection.id, filterDeals(deals, "   total  ALCON ").single().productId)
        assertEquals(deals, filterDeals(deals, "  "))
        assertTrue(filterDeals(deals, "Alcon toric").isEmpty())
        assertEquals(listOf("markets", "deals"), source.calls)
        assertEquals(setOf("italy"), saved.keys())
    }

    @Test
    fun onlyAValidatedProductPageForTheSelectedShopCanOpen() = runShopTest {
        model.start()
        model.enter()
        runCurrent()
        model.select(ShopTab.CATALOG)
        runCurrent()
        model.compare(selection)
        runCurrent()
        val offer = state.offers.first()
        assertEquals("adrialenti", offer.shopId)
        assertNull(model.sellerUrl(offer)) // The fixture is offline even though its URLs look real.
        assertEquals(offer.url, offer.productUrl())
        assertNull(offer.copy(shopId = "lentiamo").productUrl())
        assertNull(offer.copy(shopId = "unknown").productUrl())
        listOf(
            "https://www.adrialenti.it.example.com/example-lenti",
            "https://www.adrialenti.it:8443/example-lenti",
            "https://www.adrialenti.it/",
            "https://www.adrialenti.it/example-lenti?tracking=1",
            "https://www.adrialenti.it/example-lenti#details",
            "https://www.adrialenti.it/redirect/%2F%2Fexample.com",
            "https://www.adrialenti.it/../example-lenti"
        ).forEach { url -> assertNull(url, offer.copy(url = url).productUrl()) }
    }

    @Test
    fun onlySuccessfulLiveHandoffsCountOnceAndRememberTheOriginatingTab() = runShopTest {
        val seen = mutableListOf<Pair<String, ClickSource>>()
        val clicks = StoreClicks(
            FakeClickPreferences(), StoreTokenSource { "test" },
            ClickTransport { shop, origin, _ -> seen.add(shop to origin) }, backgroundScope
        )
        source.clicks = clicks
        runCurrent()
        clicks.setEnabled(true)
        runCurrent()
        assertNull(model.clicks)
        model.start()
        model.enter()
        runCurrent()
        model.compare(selection)
        runCurrent()
        model.sellerOpened(state.offers.first()) // Offline demo.
        model.stop()
        runCurrent()
        assertTrue(seen.isEmpty())

        val offer = visitSeller()
        model.start()
        runCurrent()
        assertEquals(listOf(offer.shopId to ClickSource.CATALOG), seen)
        model.dismiss()
        model.select(ShopTab.DEALS)
        runCurrent()
        model.compare(selection)
        runCurrent()
        model.sellerOpened(offer.copy(url = "https://www.adrialenti.it/different-lenti"))
        runCurrent()
        assertEquals(1, seen.size)
        model.sellerOpened(offer)
        runCurrent()
        assertEquals(listOf(offer.shopId to ClickSource.CATALOG, offer.shopId to ClickSource.DEALS), seen)
    }

    private fun TestScope.visitSeller(): StoreOffer {
        source.mode = "live"
        source.livePayload = true
        model.start()
        model.enter()
        runCurrent()
        model.select(ShopTab.CATALOG)
        runCurrent()
        model.compare(selection)
        runCurrent()
        val offer = state.offers.first()
        assertEquals(offer.url, model.sellerUrl(offer))
        assertNull(model.sellerUrl(offer.copy(url = "https://www.adrialenti.it/different-lenti")))
        model.sellerOpened(offer)
        model.stop()
        assertNull(model.sellerUrl(offer))
        return offer
    }

    @Test
    fun returningFromSellerRevalidatesBeforeRestoringTheComparison() = runShopTest {
        val offer = visitSeller()
        model.start()
        assertTrue(state.offers.isEmpty())
        runCurrent()
        assertEquals(selection, state.comparison)
        assertEquals(offer.url, model.sellerUrl(offer))
        assertEquals(listOf("markets", "products", "offers"), source.calls.takeLast(3))
    }

    @Test
    fun returningFromSellerNeverSubstitutesAnotherPack() = runShopTest {
        val offer = visitSeller()
        source.removeSmallPack = true
        model.start()
        runCurrent()
        assertEquals(listOf(60, 90), state.products.single().options.map { it.pack }.sorted())
        assertNull(state.comparison)
        assertNull(model.sellerUrl(offer))
        assertEquals("products", source.calls.last())
    }

    @Test
    fun returningFromSellerRespectsDisabledMarket() = runShopTest {
        val offer = visitSeller()
        source.status = MarketStatus.DISABLED
        model.start()
        runCurrent()
        assertNull(model.sellerUrl(offer))
        assertNull(state.comparison)
        assertTrue(state.offers.isEmpty())
        assertEquals("markets", source.calls.last())
    }

    @Test
    fun catalogTextNeverLeavesMemoryAndOffersPinPackBoxesAndRevision() = runShopTest {
        model.start()
        model.enter()
        runCurrent()
        model.select(ShopTab.CATALOG)
        runCurrent()
        val matches = filterProducts(state.products, "  TOTAL   alcon  ")
        assertEquals(selection.id, matches.single().id)
        assertTrue(filterProducts(state.products, "unknown").isEmpty())
        assertEquals(listOf("markets", "deals", "markets", "products"), source.calls)
        assertEquals(setOf("italy", "catalog"), saved.keys())
        val revision = state.context!!.revision
        model.compare(selection)
        runCurrent()
        assertEquals(revision, source.params["revision"])
        assertEquals("30", source.params["pack"])
        assertEquals("1", source.params["boxes"])
        assertEquals(3, state.offers.size)
        model.dismiss()
        assertTrue(state.offers.isEmpty())
        assertEquals(1, state.products.size)
    }

    @Test
    fun expiryDropsComparisonAndPreviousPricesBeforeRevalidation() = runShopTest {
        model.start()
        model.enter()
        runCurrent()
        model.select(ShopTab.CATALOG)
        runCurrent()
        model.compare(selection)
        runCurrent()
        assertTrue(state.offers.isNotEmpty())
        source.failure = StoreResult.Failure(StoreError.ANDROID_UNAVAILABLE)
        advanceTimeBy(2000)
        runCurrent()
        assertNull(state.comparison)
        assertNull(state.context)
        assertTrue(state.offers.isEmpty() && state.products.isEmpty())
        assertEquals(StoreError.ANDROID_UNAVAILABLE, state.failure?.reason)
    }

    @Test
    fun retryAfterDoesNotCauseAutomaticTraffic() = runShopTest {
        source.failure = StoreResult.Failure(StoreError.RATE_LIMITED, 10)
        model.start()
        model.enter()
        runCurrent()
        assertEquals(10L, state.failure?.retryAfterSeconds)
        advanceTimeBy(10_000)
        runCurrent()
        assertNull(state.failure?.retryAfterSeconds)
        assertEquals(1, source.calls.size)
    }

    @Test
    fun changingTabCancelsOldRequestAndRejectsLatePrices() = runShopTest {
        source.block = CompletableDeferred()
        model.start()
        model.enter()
        runCurrent()
        assertTrue(state.busy)
        model.select(ShopTab.CATALOG)
        runCurrent()
        source.block!!.complete(Unit)
        runCurrent()
        assertTrue(state.deals.isEmpty())
        assertEquals(1, state.products.size)
        model.stop()
        assertTrue(state.products.isEmpty())
    }

    @Test
    fun revisionChangeReplacesRowsInsteadOfAppendingOrMixingSellers() = runShopTest {
        model.start()
        model.enter()
        runCurrent()
        assertEquals(1, state.deals.size)
        source.restarted = true
        model.more()
        runCurrent()
        assertEquals(1, state.deals.size)
        assertEquals(2, source.calls.count { it == "deals" })
        model.select(ShopTab.CATALOG)
        runCurrent()
        model.compare(selection)
        runCurrent()
        assertNull(state.comparison)
        assertTrue(state.offers.isEmpty())
        assertEquals(2, source.calls.count { it == "products" })
    }

    @Test
    fun liveSourceRejectsAnOfflinePayload() = runShopTest {
        source.mode = "live"
        model.start()
        model.enter()
        runCurrent()
        assertEquals(StoreError.INVALID_RESPONSE, state.failure?.reason)
        assertTrue(state.deals.isEmpty())
    }

    private inner class Catalog : ShopSource {
        private val data = Json.parseToJsonElement(
            checkNotNull(javaClass.getResourceAsStream("/store/mobile.json")).bufferedReader().use { it.readText() }
        ).jsonObject

        override var mode = "offline"
        override var clicks: StoreClicks? = null
        var livePayload = false
        var removeSmallPack = false
        val calls = mutableListOf<String>()
        var country = "IT"
        var status = MarketStatus.READY
        var failure: StoreResult.Failure? = null
        var params = emptyMap<String, String>()
        var block: CompletableDeferred<Unit>? = null
        var restarted = false

        override suspend fun markets(): StoreResult<StoreMarkets> {
            calls += "markets"
            return failure ?: StoreResult.Loaded(
                StoreMarkets(listOf(StoreMarket(country, "EUR", status)), false),
                null, null, restarted = false, revalidated = false
            )
        }

        override suspend fun deals(request: StoreRequest<StorePage<StoreDeal>>): StoreResult<StorePage<StoreDeal>> {
            calls += "deals"
            block?.await()
            return decode("deals", StoreRequest.deals("IT", limit = 1))
        }

        override suspend fun products(request: StoreRequest<StorePage<StoreProduct>>): StoreResult<StorePage<StoreProduct>> {
            calls += "products"
            val result = decode("products", StoreRequest.products("IT"))
            if (!removeSmallPack || result !is StoreResult.Loaded) return result
            val rows = result.data.items.map { model -> model.copy(options = model.options.filter { it.pack != 30 }) }
            return StoreResult.Loaded(result.data.copy(items = rows), result.context, result.next,
                result.restarted, result.revalidated)
        }

        override suspend fun offers(request: StoreRequest<StorePage<StoreOffer>>): StoreResult<StorePage<StoreOffer>> {
            calls += "offers"
            params = request.key.params
            return decode("offers", StoreRequest.offers("IT", selection.id, selection.format))
        }

        private fun <T> decode(name: String, request: StoreRequest<T>): StoreResult<T> {
            val original = data.getValue(name).jsonObject
            val body = if (livePayload) JsonObject(original + ("mode" to JsonPrimitive("live"))) else original
            return StoreDecoder.decode(request, body.toString(), now, restarted, revalidated = false)
        }
    }
}
