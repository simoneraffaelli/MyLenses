package sr.app.mylenses.ui.shop

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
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
    private val dispatcher = StandardTestDispatcher()
    private var offsetMillis = 0L
    private val model = ShopViewModel(source, Clock.fixed(now, ZoneOffset.UTC)) {
        dispatcher.scheduler.currentTime + offsetMillis
    }
    private val state get() = model.uiState.value
    private val selection = Comparison("alcon-dailies-total-1", "Dailies Total 1", StoreFormat(30, 1))
    private val large = selection.copy(format = StoreFormat(90, 1))

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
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
    fun immediateItalyOnlyAccessWithNoFallbackAndNoReadsWhileStopped() = runShopTest {
        source.country = "DE"
        model.start()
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
        assertEquals(1, state.products.size)
        model.stop()
        assertTrue(state.products.isEmpty())
    }

    @Test
    fun onlyAValidatedProductPageForTheSelectedShopCanOpen() = runShopTest {
        model.start()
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
    fun onlySuccessfulLiveHandoffsCountAsCatalogClicks() = runShopTest {
        val seen = mutableListOf<Pair<String, ClickSource>>()
        val clicks = StoreClicks(
            FakeClickPreferences(), StoreTokenSource { "test" },
            ClickTransport { shop, origin, _ -> seen.add(shop to origin) }, backgroundScope
        )
        source.clicks = clicks
        runCurrent()
        clicks.setEnabled(true)
        runCurrent()
        model.start()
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
        model.compare(selection)
        runCurrent()
        model.sellerOpened(offer.copy(url = "https://www.adrialenti.it/different-lenti"))
        runCurrent()
        assertEquals(1, seen.size)
        model.sellerOpened(offer)
        runCurrent()
        assertEquals(listOf(offer.shopId to ClickSource.CATALOG, offer.shopId to ClickSource.CATALOG), seen)
    }

    private fun TestScope.visitSeller(): StoreOffer {
        source.enableLive()
        model.start()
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
        runCurrent()
        val matches = filterProducts(state.products, "  TOTAL   alcon  ")
        assertEquals(selection.id, matches.single().id)
        assertTrue(filterProducts(state.products, "unknown").isEmpty())
        assertEquals(listOf("markets", "products"), source.calls)
        assertEquals(state.products, filterProducts(state.products, "  "))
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
        runCurrent()
        assertEquals(10L, state.failure?.retryAfterSeconds)
        advanceTimeBy(10_000)
        runCurrent()
        assertNull(state.failure?.retryAfterSeconds)
        assertEquals(1, source.calls.size)
    }

    @Test
    fun liveSourceRejectsAnOfflinePayload() = runShopTest {
        source.mode = "live"
        model.start()
        runCurrent()
        assertEquals(StoreError.INVALID_RESPONSE, state.failure?.reason)
        assertTrue(state.products.isEmpty())
    }

    @Test
    fun demoStartsOnCatalogAndDoesNotPoll() = runShopTest {
        val restored = ShopViewModel(source, Clock.fixed(now.minusSeconds(600), ZoneOffset.UTC))
        try {
            restored.start()
            advanceTimeBy(120_000)
            assertEquals(1, restored.uiState.value.products.size)
            assertEquals(listOf("markets", "products"), source.calls)
        } finally {
            restored.viewModelScope.cancel()
        }
    }

    @Test
    fun initialMarketAndPagesMustMatchThePublicationPolicy() = runShopTest {
        for (live in listOf(false, true)) {
            source.mode = if (live) "live" else "offline"
            source.livePayload = live
            source.marketPublication = !live
            source.calls.clear()
            model.start()
            runCurrent()
            assertEquals(listOf("markets"), source.calls)
            assertEquals(StoreError.INVALID_RESPONSE, state.failure?.reason)
            source.marketPublication = live
            source.pagePublication = !live
            model.refresh()
            runCurrent()
            assertEquals(StoreError.INVALID_RESPONSE, state.failure?.reason)
            assertTrue(state.products.isEmpty())
            source.pagePublication = live
            model.refresh()
            runCurrent()
            assertEquals(1, state.products.size)
            source.pagePublication = !live
            model.compare(selection)
            runCurrent()
            assertEquals(StoreError.INVALID_RESPONSE, state.failure?.reason)
            assertNull(state.comparison)
            assertTrue(state.offers.isEmpty())
            model.stop()
        }
    }

    @Test
    fun successfulChecksKeepTheComparisonAndDoNotReloadPages() = runShopTest {
        source.enableLive()
        model.start()
        advanceTimeBy(45_000)
        model.compare(selection)
        runCurrent()
        val offer = state.offers.first()
        advanceTimeBy(55_000)
        runCurrent()
        assertEquals(listOf("markets", "products", "offers", "markets", "markets"), source.calls)
        assertFalse(state.busy)
        assertEquals(selection, state.comparison)
        assertEquals(offer.url, model.sellerUrl(offer))
        model.dismiss()
        source.marketPublication = false
        advanceTimeBy(50_000)
        runCurrent()
        assertEquals(StoreError.INVALID_RESPONSE, state.failure?.reason)
        assertTrue(state.products.isEmpty())
        assertNull(state.context)
    }

    @Test
    fun remoteOffBlocksLinksBeforeUiDisposalAndPreventsFurtherReads() = runShopTest {
        source.enableLive()
        model.start()
        runCurrent()
        model.compare(selection)
        runCurrent()
        val offer = state.offers.first()
        assertEquals(offer.url, model.sellerUrl(offer))
        source.enabled = false
        assertNull(model.sellerUrl(offer))
        model.sellerOpened(offer)
        advanceTimeBy(60_000)
        assertNull(state.context)
        model.refresh()
        runCurrent()
        assertEquals(listOf("markets", "products", "offers"), source.calls)
    }

    @Test
    fun globalPauseClearsPricesLinksAndClicksUntilManualRetry() = runShopTest {
        val seen = mutableListOf<String>()
        val clicks = StoreClicks(
            FakeClickPreferences(), StoreTokenSource { "test" },
            ClickTransport { shop, _, _ -> seen.add(shop) }, backgroundScope
        )
        source.clicks = clicks
        source.enableLive()
        runCurrent()
        clicks.setEnabled(true)
        model.start()
        runCurrent()
        model.compare(selection)
        runCurrent()
        val offer = state.offers.first()
        source.failure = StoreResult.Failure(StoreError.ANDROID_UNAVAILABLE)
        advanceTimeBy(50_000)
        runCurrent()
        assertEquals(StoreError.ANDROID_UNAVAILABLE, state.failure?.reason)
        assertNull(state.comparison)
        assertNull(state.context)
        assertTrue(state.products.isEmpty() && state.offers.isEmpty())
        assertNull(model.sellerUrl(offer))
        model.sellerOpened(offer)
        source.failure = null
        advanceTimeBy(120_000)
        assertTrue(seen.isEmpty())
        assertEquals(listOf("markets", "products", "offers", "markets"), source.calls)
        model.refresh()
        runCurrent()
        assertEquals(1, state.products.size)
        assertNull(state.comparison)
    }

    @Test
    fun blockedRenewalCannotExtendValidityEvenBeforeTheDeadlineCallbackRuns() = runShopTest {
        source.enableLive()
        model.start()
        runCurrent()
        model.compare(selection)
        runCurrent()
        val offer = state.offers.first()
        val pending = CompletableDeferred<Unit>()
        source.marketBlock = pending
        advanceTimeBy(60_000)
        assertEquals(selection, state.comparison)
        assertNull(model.sellerUrl(offer))
        runCurrent()
        assertEquals(StoreError.NETWORK, state.failure?.reason)
        assertNull(state.comparison)
        assertNull(state.context)
        assertTrue(state.offers.isEmpty() && state.products.isEmpty())
        pending.complete(Unit)
        runCurrent()
        assertNull(state.context)
        assertNull(model.sellerUrl(offer))
    }

    @Test
    fun lateSuccessCannotRenewExpiredAccessWhenTheMainThreadWasDelayed() = runShopTest {
        source.enableLive()
        model.start()
        runCurrent()
        val pending = CompletableDeferred<Unit>()
        source.marketBlock = pending
        advanceTimeBy(50_000)
        runCurrent()
        offsetMillis = 11_000L
        pending.complete(Unit)
        runCurrent()
        assertEquals(StoreError.NETWORK, state.failure?.reason)
        assertNull(state.context)
        assertTrue(state.products.isEmpty())
    }

    @Test
    fun failedCheckCancelsAnInFlightComparisonEvenIfItsResultArrivesAfterRetry() = runShopTest {
        source.enableLive()
        model.start()
        runCurrent()
        val pending = CompletableDeferred<Unit>()
        source.offerBlock = pending
        model.compare(selection)
        runCurrent()
        assertTrue(state.busy)
        source.status = MarketStatus.DISABLED
        advanceTimeBy(50_000)
        runCurrent()
        assertEquals(MarketStatus.DISABLED, state.status)
        assertTrue(state.products.isEmpty())
        source.status = MarketStatus.READY
        model.refresh()
        runCurrent()
        pending.complete(Unit)
        runCurrent()
        assertTrue(state.offers.isEmpty())
        assertNull(state.comparison)
        assertEquals(1, state.products.size)
    }

    @Test
    fun stoppingDuringRenewalPreventsLateWorkAndRestartsFromTheCatalog() = runShopTest {
        source.enableLive()
        model.start()
        runCurrent()
        val pending = CompletableDeferred<Unit>()
        source.marketBlock = pending
        advanceTimeBy(50_000)
        runCurrent()
        model.stop()
        pending.complete(Unit)
        advanceTimeBy(120_000)
        assertTrue(state.products.isEmpty())
        assertNull(state.failure)
        assertEquals(listOf("markets", "products", "markets"), source.calls)
        model.start()
        runCurrent()
        assertEquals(1, state.products.size)
        assertEquals(listOf("markets", "products"), source.calls.takeLast(2))
    }

    @Test
    fun allPagesAreLoadedAtomicallyAndLastPageFavoritesCanReopenAfterTheBrowser() = runShopTest {
        source.enableLive()
        val pending = CompletableDeferred<Unit>()
        source.loadProducts = { request ->
            val offset = request.key.params["offset"]?.toInt() ?: 0
            if (offset == 200) pending.await()
            source.page(offset, total = 201)
        }
        model.start()
        runCurrent()
        assertTrue(state.busy)
        assertTrue(state.products.isEmpty())
        assertNull(state.context)
        pending.complete(Unit)
        runCurrent()
        assertEquals(201, state.products.size)
        assertEquals(listOf(null, "100", "200"), source.productRequests.map { it["offset"] })
        assertTrue(source.productRequests.drop(1).all { it["revision"] == state.context?.revision })
        assertTrue(source.productRequests.all { "q" !in it && "brand" !in it && "pack" !in it })
        assertEquals(selection.id, filterProducts(state.products, "IDRA total alcon").single().id)
        val saved = FavoriteFormat(selection.id, selection.name, "Alcon", large.format)
        model.compare(requireNotNull(saved.resolve(state.products)))
        runCurrent()
        assertEquals(90, state.offers.single().pack)
        model.sellerOpened(state.offers.single())
        model.stop()
        model.start()
        runCurrent()
        assertEquals(large, state.comparison)
        assertEquals("90", source.params["pack"])
        assertEquals(6, source.productRequests.size)
    }

    @Test
    fun oneCatalogRestartDiscardsOldPagesAndFurtherRestartsStopTheRead() = runShopTest {
        source.loadProducts = {
            when (source.productRequests.size) {
                1 -> source.page(0)
                2 -> source.page(0, revision = "b".repeat(64), restarted = true)
                else -> source.page(100, revision = "b".repeat(64))
            }
        }
        model.start()
        runCurrent()
        assertEquals(101, state.products.size)
        assertEquals("b-0", state.products.first().id)
        assertEquals("b".repeat(64), state.context?.revision)
        assertEquals(3, source.productRequests.size)
        source.productRequests.clear()
        source.loadProducts = { source.page(0, restarted = source.productRequests.size > 1) }
        model.refresh()
        runCurrent()
        assertEquals(StoreError.CATALOG_CHANGED, state.failure?.reason)
        assertTrue(state.products.isEmpty())
        assertEquals(3, source.productRequests.size)
    }

    @Test
    fun invalidContinuationsTotalsAndRevisionsNeverExposeAPartialCatalog() = runShopTest {
        model.start()
        runCurrent()
        for (invalid in listOf(
            source.page(0),
            source.page(100, total = 102),
            source.page(100, revision = "b".repeat(64)),
            StoreResult.Failure(StoreError.NETWORK)
        )) {
            source.productRequests.clear()
            source.loadProducts = { if (source.productRequests.size == 1) source.page(0) else invalid }
            model.refresh()
            runCurrent()
            assertTrue(state.products.isEmpty())
            assertNull(state.context)
            assertTrue(state.failure != null)
            assertEquals(2, source.productRequests.size)
        }
    }

    @Test
    fun formatSwitchClearsLinksImmediatelyAndRejectsLateOrUnlistedOffers() = runShopTest {
        source.enableLive()
        model.start()
        runCurrent()
        model.compare(selection.copy(id = "missing"))
        model.compare(selection.copy(format = StoreFormat(30, 2)))
        assertNull(state.comparison)
        model.compare(selection)
        runCurrent()
        val first = state.offers.first()
        assertEquals(first.url, model.sellerUrl(first))
        val pending = CompletableDeferred<Unit>()
        source.offerBlock = pending
        model.compare(large)
        assertTrue(state.offers.isEmpty())
        assertNull(model.sellerUrl(first))
        assertEquals(large, state.comparison)
        runCurrent()
        assertEquals("90", source.params["pack"])
        source.offerBlock = null
        model.compare(selection)
        runCurrent()
        pending.complete(Unit)
        runCurrent()
        assertEquals(selection, state.comparison)
        assertTrue(state.offers.all { it.pack == 30 })
        assertEquals(first.url, model.sellerUrl(first))
        assertEquals(3, source.calls.count { it == "offers" })
        model.compare(large.copy(name = "Old name"))
        runCurrent()
        assertEquals(large, state.comparison)
        assertEquals(90, state.offers.single().pack)
        assertNull(model.sellerUrl(first))
    }

    @Test
    fun revisionChangeInDetailReloadsCatalogWithoutMixingOffers() = runShopTest {
        model.start()
        runCurrent()
        model.compare(selection)
        runCurrent()
        source.offerRestart = true
        model.compare(large)
        runCurrent()
        assertNull(state.comparison)
        assertTrue(state.offers.isEmpty())
        assertEquals(1, state.products.size)
        assertEquals(2, source.calls.count { it == "products" })
    }

    @Test
    fun laterPagesAndFormatChangesNeverExtendTheFirstPriceDeadline() = runShopTest {
        source.enableLive()
        source.loadProducts = { request ->
            val offset = request.key.params["offset"]?.toInt() ?: 0
            source.page(offset, expiry = if (offset == 0) 5 else 60)
        }
        model.start()
        runCurrent()
        model.compare(selection)
        runCurrent()
        model.compare(large)
        runCurrent()
        assertEquals(now.plusSeconds(5), state.context?.expiresAt)
        source.failure = StoreResult.Failure(StoreError.NETWORK)
        advanceTimeBy(5000)
        runCurrent()
        assertNull(state.context)
        assertNull(state.comparison)
        assertTrue(state.products.isEmpty() && state.offers.isEmpty())
    }

    private inner class Catalog : ShopSource {
        private val data = Json.parseToJsonElement(
            checkNotNull(javaClass.getResourceAsStream("/store/mobile.json")).bufferedReader().use { it.readText() }
        ).jsonObject

        override var mode = "offline"
        override var enabled = true
        override var clicks: StoreClicks? = null
        var livePayload = false
        var marketPublication: Boolean? = null
        var pagePublication: Boolean? = null
        var removeSmallPack = false
        val calls = mutableListOf<String>()
        var country = "IT"
        var status = MarketStatus.READY
        var failure: StoreResult.Failure? = null
        var params = emptyMap<String, String>()
        var offerBlock: CompletableDeferred<Unit>? = null
        var offerRestart = false
        var loadProducts: (suspend (StoreRequest<StorePage<StoreProduct>>) -> StoreResult<StorePage<StoreProduct>>)? = null
        val productRequests = mutableListOf<Map<String, String>>()
        var marketBlock: CompletableDeferred<Unit>? = null

        fun enableLive() {
            mode = "live"
            livePayload = true
        }

        fun page(
            offset: Int,
            total: Int = 101,
            revision: String = "a".repeat(64),
            restarted: Boolean = false,
            expiry: Long = 600
        ): StoreResult.Loaded<StorePage<StoreProduct>> {
            val request = StoreRequest.products("IT", limit = 100)
            val base = decode("products", request) as StoreResult.Loaded<StorePage<StoreProduct>>
            val product = base.data.items.single()
            val rows = (offset until minOf(offset + 100, total)).map { index ->
                if (index == total - 1) product.copy(line = "Idra")
                else product.copy(id = "${revision.first()}-$index")
            }
            val next = (offset + rows.size).takeIf { it < total }
            return StoreResult.Loaded(
                StorePage(rows, rows.size, total, 100, offset, next),
                requireNotNull(base.context).copy(revision = revision, validUntil = now.plusSeconds(expiry).toString()),
                next?.let { request.next(it, revision) }, restarted, revalidated = false
            )
        }

        override suspend fun markets(): StoreResult<StoreMarkets> {
            calls += "markets"
            marketBlock?.let { withContext(NonCancellable) { it.await() } }
            return failure ?: StoreResult.Loaded(
                StoreMarkets(listOf(StoreMarket(country, "EUR", status)), marketPublication ?: live),
                null, null, restarted = false, revalidated = false
            )
        }

        override suspend fun products(request: StoreRequest<StorePage<StoreProduct>>): StoreResult<StorePage<StoreProduct>> {
            calls += "products"
            productRequests += request.key.params
            loadProducts?.let { return it(request) }
            val result = decode("products", request)
            if (!removeSmallPack || result !is StoreResult.Loaded) return result
            val rows = result.data.items.map { model -> model.copy(options = model.options.filter { it.pack != 30 }) }
            return StoreResult.Loaded(result.data.copy(items = rows), result.context, result.next,
                result.restarted, result.revalidated)
        }

        override suspend fun offers(request: StoreRequest<StorePage<StoreOffer>>): StoreResult<StorePage<StoreOffer>> {
            calls += "offers"
            params = request.key.params
            offerBlock?.let { withContext(NonCancellable) { it.await() } }
            return decode("offers", request)
        }

        private fun <T> decode(name: String, request: StoreRequest<T>): StoreResult<T> {
            val original = data.getValue(name).jsonObject
            val published = pagePublication ?: live
            val body = JsonObject(original.toMutableMap().apply {
                put("publishable", JsonPrimitive(published))
                put("limit", JsonPrimitive(request.key.params.getValue("limit").toInt()))
                request.key.params["revision"]?.let { put("revision", JsonPrimitive(it)) }
                if (name == "offers") {
                    put("product_id", JsonPrimitive(request.key.productId))
                    val pack = request.key.params.getValue("pack").toInt()
                    if (pack != 30) {
                        val product = data.getValue("products").jsonObject.getValue("items").jsonArray.single().jsonObject
                        val option = product.getValue("options").jsonArray.single {
                            it.jsonObject["pack"] == JsonPrimitive(pack)
                        }
                        put("items", JsonArray(listOf(option.jsonObject.getValue("best"))))
                        put("total", JsonPrimitive(1))
                        put("count", JsonPrimitive(1))
                    }
                }
                if (livePayload) {
                    put("mode", JsonPrimitive("live"))
                    put("valid_until", JsonPrimitive(now.plusSeconds(600).toString()))
                }
            })
            // Let malformed test sources reach the view model independently of the real decoder's guard.
            return StoreDecoder.decode(request, body.toString(), now, name == "offers" && offerRestart, revalidated = false,
                expectPublished = published)
        }
    }
}
