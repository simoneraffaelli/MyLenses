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
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import sr.app.mylenses.utils.data.store.MarketStatus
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
            return decode("products", StoreRequest.products("IT"))
        }

        override suspend fun offers(request: StoreRequest<StorePage<StoreOffer>>): StoreResult<StorePage<StoreOffer>> {
            calls += "offers"
            params = request.key.params
            return decode("offers", StoreRequest.offers("IT", selection.id, selection.format))
        }

        private fun <T> decode(name: String, request: StoreRequest<T>) =
            StoreDecoder.decode(request, data.getValue(name).toString(), now, restarted, revalidated = false)
    }
}
