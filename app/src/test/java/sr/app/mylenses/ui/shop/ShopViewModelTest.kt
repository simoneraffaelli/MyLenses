package sr.app.mylenses.ui.shop

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import sr.app.mylenses.utils.data.store.ClickResult
import sr.app.mylenses.utils.data.store.ClickSource
import sr.app.mylenses.utils.data.store.ClickTransport
import sr.app.mylenses.utils.data.store.FakeClickPreferences
import sr.app.mylenses.utils.data.store.MarketStatus
import sr.app.mylenses.utils.data.store.StoreClicks
import sr.app.mylenses.utils.data.store.StoreTokenSource
import sr.app.mylenses.utils.data.store.StoreExamples
import sr.app.mylenses.utils.data.store.StoreDetail
import sr.app.mylenses.utils.data.store.StoreError
import sr.app.mylenses.utils.data.store.StoreFilters
import sr.app.mylenses.utils.data.store.StoreFormat
import sr.app.mylenses.utils.data.store.StoreMarket
import sr.app.mylenses.utils.data.store.StoreMarkets
import sr.app.mylenses.utils.data.store.StoreOffer
import sr.app.mylenses.utils.data.store.StorePage
import sr.app.mylenses.utils.data.store.StoreProduct
import sr.app.mylenses.utils.data.store.StoreRequest
import sr.app.mylenses.utils.data.store.StoreResult
import sr.app.mylenses.utils.data.store.StoreSearch
import sr.app.mylenses.utils.data.store.StoreValidation
import java.time.Clock
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class ShopViewModelTest {
    private val now = StoreExamples.now
    private val source = Catalog()
    private val dispatcher = StandardTestDispatcher()
    private var offsetMillis = 0L
    private val model = ShopViewModel(source, Clock.fixed(now, ZoneOffset.UTC)) {
        dispatcher.scheduler.currentTime + offsetMillis
    }
    private val state get() = model.uiState.value
    private val selection = Comparison(StoreExamples.alba.id, "Alba", StoreExamples.format)
    private val large = selection.copy(format = StoreFormat(90, 1, StoreExamples.id("format/90")))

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
    fun openingCoversTheFirstFrameAndResumeButNeverReplacesSearchControls() = runShopTest {
        assertTrue(state.opening)
        model.start()
        assertTrue(state.opening && state.busy)
        runCurrent()
        assertFalse(state.opening)
        model.query("Alba")
        assertTrue(state.busy && !state.opening)
        model.stop()
        assertTrue(state.opening && !state.busy)
        source.failure = StoreResult.Failure(StoreError.ANDROID_UNAVAILABLE)
        model.start()
        assertTrue(state.opening)
        runCurrent()
        assertTrue(state.paused && !state.opening)
        source.failure = null
        model.refresh()
        assertTrue(state.opening && !state.paused)
        runCurrent()
        assertFalse(state.opening || state.paused)
        assertEquals("Alba", state.query)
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
        assertEquals(StoreExamples.best.shopId, offer.shopId)
        assertNull(model.sellerUrl(offer)) // The fixture is offline even though its URLs look real.
        assertEquals(offer.url, offer.productUrl())
        assertNull(offer.copy(allowedDomains = listOf("other.invalid")).productUrl())
        assertNull(offer.copy(allowedDomains = emptyList()).productUrl())
        listOf(
            "https://www.1000lenti.it.example.com/example-lenti",
            "https://www.1000lenti.it:8443/example-lenti",
            "https://www.1000lenti.it/",
            "https://www.1000lenti.it/example-lenti?tracking=1",
            "https://www.1000lenti.it/example-lenti#details",
            "https://www.1000lenti.it/redirect/%2F%2Fexample.com",
            "https://www.1000lenti.it/../example-lenti"
        ).forEach { url -> assertNull(url, offer.copy(url = url).productUrl()) }
    }

    @Test
    fun onlySuccessfulLiveHandoffsCountAsCatalogClicks() = runShopTest {
        val seen = mutableListOf<Pair<String, ClickSource>>()
        val clicks = StoreClicks(
            FakeClickPreferences(), StoreTokenSource { "test" },
            ClickTransport { shop, origin, revision, _ ->
                assertEquals(source.revision, revision)
                seen.add(shop to origin)
                ClickResult.COUNTED
            }, backgroundScope
        )
        source.clicks = clicks
        runCurrent()
        clicks.setEnabled(true)
        runCurrent()
        model.start()
        runCurrent()
        model.compare(selection)
        runCurrent()
        model.openSeller(state.offers.first()) { error("Offline demo") }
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
        model.openSeller(offer.copy(url = "https://www.1000lenti.it/different-lenti")) { error("Wrong offer") }
        runCurrent()
        assertEquals(1, seen.size)
        model.openSeller(offer) { false }
        runCurrent()
        assertEquals(1, seen.size)
        model.openSeller(offer) { true }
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
        assertNull(model.sellerUrl(offer.copy(url = "https://www.1000lenti.it/different-lenti")))
        val opened = mutableListOf<String>()
        model.openSeller(offer) { opened.add(it) }
        assertTrue(opened.isEmpty())
        runCurrent()
        assertEquals(listOf(offer.url), opened)
        assertEquals(source.revision, source.marketRevisions.last())
        model.stop()
        assertNull(model.sellerUrl(offer))
        return offer
    }

    private fun TestScope.selectLiveOffer(): StoreOffer {
        source.enableLive()
        model.start()
        runCurrent()
        model.compare(selection)
        runCurrent()
        return state.offers.single()
    }

    private fun TestScope.countClicks(post: () -> ClickResult) {
        val clicks = StoreClicks(
            FakeClickPreferences(), StoreTokenSource { "test" }, ClickTransport { _, _, _, _ -> post() },
            backgroundScope
        )
        source.clicks = clicks
        runCurrent()
        clicks.setEnabled(true)
        runCurrent()
    }

    @Test
    fun incompatibleClickWithdrawsTheViewAndCacheWithoutRepeatingTheVisit() = runShopTest {
        var posts = 0
        var opened = 0
        countClicks {
            posts++
            ClickResult.INCOMPATIBLE
        }
        val offer = selectLiveOffer()
        model.openSeller(offer) { ++opened == 1 }
        runCurrent()
        assertEquals(StoreError.INVALID_RESPONSE, state.failure?.reason)
        assertTrue(state.products.isEmpty() && state.offers.isEmpty())
        assertNull(model.sellerUrl(offer))
        assertEquals(listOf(source.revision), source.discarded)
        advanceTimeBy(31_000)
        model.stop()
        model.start()
        runCurrent()
        assertNull(state.comparison)
        assertEquals(1, opened)
        assertEquals(1, posts)
    }

    @Test
    fun aFailedCounterWithConfirmedContractLeavesTheCatalogOpen() = runShopTest {
        countClicks { ClickResult.FAILED }
        val offer = selectLiveOffer()
        model.openSeller(offer) { true }
        runCurrent()
        assertEquals(offer.url, model.sellerUrl(offer))
        assertTrue(source.discarded.isEmpty())
        assertNull(state.failure)
    }

    @Test
    fun aLateIncompatibleClickCannotCloseAFreshViewOfTheSameRevision() = runShopTest {
        var posts = 0
        countClicks {
            posts++
            // Re-enter while the reply to the old handoff is pending.
            model.stop()
            model.start()
            ClickResult.INCOMPATIBLE
        }
        val offer = selectLiveOffer()
        model.openSeller(offer) { true }
        runCurrent()
        assertEquals(1, posts)
        assertEquals(source.revision, state.context?.revision)
        assertEquals(offer.url, model.sellerUrl(offer))
        assertTrue(source.discarded.isEmpty())
        assertNull(state.failure)
    }

    @Test
    fun aClickRejectionWhileStoppedForgetsTheComparisonBeforeTheNextVisit() = runShopTest {
        countClicks {
            model.stop()
            ClickResult.INCOMPATIBLE
        }
        val offer = selectLiveOffer()
        model.openSeller(offer) { true }
        runCurrent()
        assertEquals(listOf(source.revision), source.discarded)
        assertTrue(state.products.isEmpty())
        model.start()
        runCurrent()
        assertNull(state.comparison)
    }

    @Test
    fun linkCannotOpenOnAStaleRevisionEvenIfTheNewComparisonIsIdentical() = runShopTest {
        val offer = selectLiveOffer()
        val old = source.revision
        source.revision = "b".repeat(64)
        model.openSeller(offer) { error("Old tap must never be replayed") }
        runCurrent()
        assertEquals(listOf(null, old, null), source.marketRevisions)
        assertEquals(source.revision, state.context?.revision)
        assertEquals(selection, state.comparison)
    }

    @Test
    fun linkCheckConflictsShareOneRestartAndNetworkLossClearsTheComparison() = runShopTest {
        for (reason in listOf(StoreError.CATALOG_CHANGED, StoreError.NETWORK, StoreError.ANDROID_UNAVAILABLE)) {
            val offer = selectLiveOffer()
            source.failure = StoreResult.Failure(reason)
            val calls = source.calls.size
            model.openSeller(offer) { error("Negative market check") }
            runCurrent()
            assertEquals(if (reason == StoreError.CATALOG_CHANGED) 2 else 1, source.calls.size - calls)
            assertEquals(reason, state.failure?.reason)
            assertNull(state.context)
            assertTrue(state.offers.isEmpty())
            model.stop()
            source.failure = null
        }
    }

    @Test
    fun linkCheckCannotBypassRemoteRevocationOrOpenTwice() = runShopTest {
        val offer = selectLiveOffer()
        val pending = CompletableDeferred<Unit>()
        source.marketBlock = pending
        repeat(2) { model.openSeller(offer) { error("Revoked in flight") } }
        runCurrent()
        assertEquals(listOf(null, source.revision), source.marketRevisions)
        source.enabled = false
        pending.complete(Unit)
        runCurrent()
        assertEquals(StoreError.ANDROID_UNAVAILABLE, state.failure?.reason)
        assertNull(state.context)
    }

    @Test
    fun switchingFormatOrLeavingDuringALinkCheckCancelsTheHandoff() = runShopTest {
        for (action in listOf({ model.compare(large) }, { model.dismiss() }, { model.stop() })) {
            val offer = selectLiveOffer()
            val pending = CompletableDeferred<Unit>()
            source.marketBlock = pending
            model.openSeller(offer) { error("No longer the requested offer") }
            runCurrent()
            action()
            pending.complete(Unit)
            runCurrent()
            assertTrue(offer !in state.offers)
            model.stop()
            source.marketBlock = null
        }
    }

    @Test
    fun aShorterMarketLeaseAlsoWithdrawsPricesWhenTheBrowserDeclines() = runShopTest {
        val offer = selectLiveOffer()
        source.marketTtlMillis = 1_500
        val opened = mutableListOf<String>()
        model.openSeller(offer) {
            opened.add(it)
            false
        }
        runCurrent()
        assertEquals(listOf(offer.url), opened)
        val before = source.calls.size
        advanceTimeBy(499)
        assertEquals(offer.url, model.sellerUrl(offer))
        advanceTimeBy(1)
        runCurrent()
        assertNull(state.context)
        assertEquals(StoreError.EXPIRED, state.failure?.reason)
        advanceTimeBy(30_000)
        assertEquals(before, source.calls.size)
    }

    @Test
    fun aLinkCheckWithOnlyHalfASecondLeftNeverOpensTheSeller() = runShopTest {
        val offer = selectLiveOffer()
        source.marketTtlMillis = 500
        model.openSeller(offer) { error("Insufficient time to display this price") }
        runCurrent()
        assertNull(state.context)
        assertNull(model.sellerUrl(offer))
        assertEquals(StoreError.EXPIRED, state.failure?.reason)
    }

    @Test
    fun expiredOfferCannotOpenAtTheEndOfAnOtherwiseValidCheck() = runShopTest {
        val offer = selectLiveOffer()
        val pending = CompletableDeferred<Unit>()
        source.marketBlock = pending
        model.openSeller(offer) { error("Expired offer") }
        runCurrent()
        offsetMillis = 30_000
        pending.complete(Unit)
        runCurrent()
        assertEquals(StoreError.EXPIRED, state.failure?.reason)
        assertNull(state.context)
    }

    @Test
    fun returningFromSellerRevalidatesBeforeRestoringTheComparison() = runShopTest {
        val offer = visitSeller()
        model.start()
        assertTrue(state.offers.isEmpty())
        runCurrent()
        assertEquals(selection, state.comparison)
        assertEquals(offer.url, model.sellerUrl(offer))
        assertEquals(listOf("markets", "products", "detail", "offers"), source.calls.takeLast(4))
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
    fun remoteSearchValidatesBeforeSendingAndOffersPinPackBoxesAndRevision() = runShopTest {
        model.start()
        runCurrent()
        model.query("SPH2")
        runCurrent()
        assertTrue(state.invalidQuery && state.products.isEmpty())
        assertEquals(listOf("markets", "products"), source.calls)
        model.query("Alba")
        advanceTimeBy(250)
        model.query("Alba test")
        advanceTimeBy(299)
        assertEquals(1, source.productRequests.size)
        model.submit()
        runCurrent()
        model.submit()
        model.query("Alba test")
        advanceTimeBy(301)
        assertEquals(listOf(null, "Alba test"), source.productRequests.map { it["q"] })
        assertEquals(selection.id, state.products.single().id)
        val revision = state.context!!.revision
        model.compare(selection)
        runCurrent()
        assertEquals(revision, source.params["revision"])
        assertEquals("30", source.params["pack"])
        assertEquals("1", source.params["boxes"])
        assertEquals(1, state.offers.size)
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
        source.mode = "catalog"
        model.start()
        runCurrent()
        assertEquals(StoreError.INVALID_RESPONSE, state.failure?.reason)
        assertTrue(state.products.isEmpty())
    }

    @Test
    fun demoStartsOnCatalogAndDoesNotPoll() = runShopTest {
        val restored = ShopViewModel(source, Clock.fixed(now.minusSeconds(600), ZoneOffset.UTC)) {
            dispatcher.scheduler.currentTime
        }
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
            source.mode = if (live) "catalog" else "offline"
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
    fun successfulChecksKeepTheComparisonOnlyByRevalidatingEveryPage() = runShopTest {
        source.enableLive()
        model.start()
        advanceTimeBy(15_000)
        model.compare(selection)
        runCurrent()
        val offer = state.offers.first()
        advanceTimeBy(25_000)
        runCurrent()
        assertEquals(List(3) { listOf("markets", "products", "detail", "offers") }.flatten(), source.calls)
        assertFalse(state.busy)
        assertEquals(selection, state.comparison)
        assertEquals(offer.url, model.sellerUrl(offer))
        model.dismiss()
        source.marketPublication = false
        advanceTimeBy(20_000)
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
        model.openSeller(offer) { error("Not authorized") }
        advanceTimeBy(30_000)
        assertNull(state.context)
        model.refresh()
        runCurrent()
        assertEquals(listOf("markets", "products", "detail", "offers"), source.calls)
    }

    @Test
    fun globalPauseClearsPricesLinksAndClicksUntilManualRetry() = runShopTest {
        val seen = mutableListOf<String>()
        val clicks = StoreClicks(
            FakeClickPreferences(), StoreTokenSource { "test" },
            ClickTransport { shop, _, _, _ ->
                seen.add(shop)
                ClickResult.COUNTED
            }, backgroundScope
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
        advanceTimeBy(20_000)
        runCurrent()
        assertEquals(StoreError.ANDROID_UNAVAILABLE, state.failure?.reason)
        assertNull(state.comparison)
        assertNull(state.context)
        assertTrue(state.products.isEmpty() && state.offers.isEmpty())
        assertNull(model.sellerUrl(offer))
        model.openSeller(offer) { error("Not authorized") }
        source.failure = null
        advanceTimeBy(120_000)
        assertTrue(seen.isEmpty())
        assertEquals(listOf("markets", "products", "detail", "offers", "markets"), source.calls)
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
        advanceTimeBy(28_999)
        assertEquals(offer.url, model.sellerUrl(offer))
        advanceTimeBy(1)
        assertEquals(selection, state.comparison)
        assertNull(model.sellerUrl(offer))
        runCurrent()
        assertEquals(StoreError.EXPIRED, state.failure?.reason)
        assertNull(state.comparison)
        assertNull(state.context)
        assertTrue(state.offers.isEmpty() && state.products.isEmpty())
        pending.complete(Unit)
        runCurrent()
        assertNull(state.context)
        assertNull(model.sellerUrl(offer))
    }

    @Test
    fun renewalArrivingInsideTheDrawingMarginCannotReopenPricesOrRestartOnConflict() = runShopTest {
        source.enableLive()
        for (conflict in listOf(false, true)) {
            model.start()
            runCurrent()
            val gate = CompletableDeferred<Unit>()
            source.marketBlock = gate
            advanceTimeBy(20_000)
            runCurrent()
            assertTrue(state.renewing)
            val before = source.marketRevisions.size
            offsetMillis += 9_000
            if (conflict) source.revision = "b".repeat(64)
            gate.complete(Unit)
            runCurrent()
            assertNull(state.context)
            assertTrue(state.products.isEmpty())
            assertEquals(if (conflict) StoreError.CATALOG_CHANGED else StoreError.EXPIRED, state.failure?.reason)
            advanceTimeBy(20_000)
            assertEquals(before, source.marketRevisions.size)
            model.stop()
        }
    }

    @Test
    fun aWorkerWithdrawalBeforeDeliveringALateConflictCannotReopenTheView() = runShopTest {
        source.enableLive()
        model.start()
        runCurrent()
        val gate = CompletableDeferred<Unit>()
        var attempts = 0
        source.loadProducts = {
            attempts++
            gate.await()
            val conflict = StoreResult.Failure(StoreError.CATALOG_CHANGED)
            checkNotNull(currentCoroutineContext()[StoreValidation]).rejected(conflict)
            assertNull(state.context)
            conflict
        }
        advanceTimeBy(20_000)
        runCurrent()
        assertTrue(state.renewing)
        offsetMillis = 9_000
        gate.complete(Unit)
        runCurrent()
        assertNull(state.context)
        assertTrue(state.products.isEmpty())
        assertEquals(StoreError.CATALOG_CHANGED, state.failure?.reason)
        advanceTimeBy(30_000)
        assertEquals(1, attempts)
        assertEquals(2, source.marketRevisions.size)
    }

    @Test
    fun lateSuccessCannotRenewExpiredAccessWhenTheMainThreadWasDelayed() = runShopTest {
        source.enableLive()
        model.start()
        runCurrent()
        val pending = CompletableDeferred<Unit>()
        source.marketBlock = pending
        advanceTimeBy(20_000)
        runCurrent()
        offsetMillis = 11_000L
        pending.complete(Unit)
        runCurrent()
        assertEquals(StoreError.EXPIRED, state.failure?.reason)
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
        advanceTimeBy(20_000)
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
        advanceTimeBy(20_000)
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
    fun pagesFollowGesturesAndOffscreenFavoritesReopenAfterTheBrowser() = runShopTest {
        source.enableLive()
        val pending = CompletableDeferred<Unit>()
        source.loadProducts = { request ->
            val offset = request.key.params["offset"]?.toInt() ?: 0
            if (offset == 25) pending.await()
            if ("ids" in request.key.params) source.batch(request) else source.page(offset, total = 500)
        }
        model.start()
        runCurrent()
        assertEquals(25, state.products.size)
        assertEquals(500, state.total)
        assertEquals(1, source.productRequests.size)
        val last = state.products.last().id
        model.visible(last, 0, last, false)
        runCurrent()
        assertEquals(1, source.productRequests.size)
        repeat(2) { model.visible(last, 0, last, true) }
        runCurrent()
        assertTrue(state.adding)
        assertEquals(25, state.loadingPageOffset)
        assertEquals(25, state.products.size)
        pending.complete(Unit)
        runCurrent()
        assertNull(state.loadingPageOffset)
        assertEquals(50, state.products.size)
        assertEquals(listOf(null, "25"), source.productRequests.map { it["offset"] })
        assertTrue(source.productRequests.all { it["revision"] == state.context?.revision && it["view"] == "catalog" })
        val saved = FavoriteFormat(selection.id, selection.name, "Test", large.format)
        model.favorites(true)
        model.visibleFavorites(listOf(selection.id, selection.id))
        runCurrent()
        assertEquals(selection.id, source.productRequests.last()["ids"])
        model.compare(requireNotNull(saved.resolve(state.targeted)))
        runCurrent()
        assertEquals(90, state.offers.single().pack)
        model.openSeller(state.offers.single()) { true }
        runCurrent()
        model.stop()
        model.start()
        runCurrent()
        assertEquals(large, state.comparison)
        assertEquals("90", source.params["pack"])
        assertEquals(4, source.productRequests.size)
    }

    private fun nextPage() {
        val last = state.products.last().id
        model.visible(last, 0, last, true)
    }

    @Test
    fun oneCatalogRestartDiscardsOldPagesAndFurtherRestartsStopTheRead() = runShopTest {
        source.loadProducts = {
            when (source.productRequests.size) {
                2 -> {
                    source.revision = "b".repeat(64)
                    StoreResult.Failure(StoreError.CATALOG_CHANGED)
                }
                else -> source.page(it.key.params["offset"]?.toInt() ?: 0)
            }
        }
        model.start()
        runCurrent()
        nextPage()
        runCurrent()
        assertEquals(25, state.products.size)
        assertEquals(StoreExamples.id("b-0"), state.products.first().id)
        assertEquals("b".repeat(64), state.context?.revision)
        assertEquals(listOf(null, "25", "0"), source.productRequests.map { it["offset"] })
        assertEquals(StoreExamples.id("a-24"), source.productRequests.last()["anchor"])
        assertTrue(state.updated)
        source.productRequests.clear()
        source.loadProducts = { StoreResult.Failure(StoreError.CATALOG_CHANGED) }
        model.refresh()
        runCurrent()
        assertEquals(StoreError.CATALOG_CHANGED, state.failure?.reason)
        assertTrue(state.products.isEmpty())
        assertEquals(2, source.productRequests.size)
        source.loadProducts = null
        model.refresh()
        runCurrent()
        assertEquals(1, state.products.size)
    }

    @Test
    fun invalidContinuationsAndTotalsWithdrawTheCatalogWhileNetworkErrorsKeepOnlyValidRows() = runShopTest {
        source.loadProducts = { source.page(0) }
        model.start()
        runCurrent()
        for (invalid in listOf(
            source.page(0),
            source.page(25, total = 102),
            source.page(25, revision = "b".repeat(64))
        )) {
            source.loadProducts = { invalid }
            nextPage()
            runCurrent()
            assertTrue(state.products.isEmpty())
            assertNull(state.context)
            assertTrue(state.failure != null)
            source.loadProducts = { source.page(0) }
            model.refresh()
            runCurrent()
        }
        source.loadProducts = { StoreResult.Failure(StoreError.NETWORK) }
        nextPage()
        runCurrent()
        assertEquals(25, state.products.size)
        assertEquals(StoreError.NETWORK, state.pageFailure?.reason)
        source.loadProducts = { source.page(25) }
        model.retryPage()
        runCurrent()
        assertEquals(50, state.products.size)
    }

    @Test
    fun formatSwitchClearsLinksImmediatelyAndRejectsLateOrUnlistedOffers() = runShopTest {
        source.enableLive()
        model.start()
        runCurrent()
        model.compare(selection.copy(id = "missing"))
        model.compare(selection.copy(format = StoreExamples.format.copy(boxes = 2)))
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
        source.offerConflicts = 1
        model.compare(large)
        runCurrent()
        assertEquals(large, state.comparison)
        assertEquals(90, state.offers.single().pack)
        assertEquals(1, state.products.size)
        assertEquals(2, source.calls.count { it == "products" })
    }

    @Test
    fun laterPagesAndFormatChangesNeverExtendTheFirstPriceDeadline() = runShopTest {
        source.enableLive()
        source.loadProducts = { request ->
            val offset = request.key.params["offset"]?.toInt() ?: 0
            source.page(offset, total = 26, expiry = if (offset == 0) 5 else 60)
        }
        model.start()
        runCurrent()
        nextPage()
        runCurrent()
        model.compare(selection)
        runCurrent()
        model.compare(large)
        runCurrent()
        assertEquals(now.plusSeconds(5), state.context?.expiresAt)
        advanceTimeBy(3_999)
        assertEquals(large, state.comparison)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(StoreError.EXPIRED, state.failure?.reason)
        assertNull(state.context)
        assertNull(state.comparison)
        assertTrue(state.products.isEmpty() && state.offers.isEmpty())
    }

    @Test
    fun detailAndOfferConflictsShareOneRestartAndClearLinksUntilManualRecovery() = runShopTest {
        source.enableLive()
        model.start()
        runCurrent()
        model.compare(selection)
        runCurrent()
        val previous = state.offers.single()
        source.detailConflicts = 1
        source.offerConflicts = 1
        model.compare(large)
        runCurrent()
        assertEquals(2, source.productRequests.size)
        assertEquals(StoreError.CATALOG_CHANGED, state.failure?.reason)
        assertTrue(state.products.isEmpty() && state.offers.isEmpty())
        assertNull(model.sellerUrl(previous))
        model.refresh()
        runCurrent()
        assertEquals(1, state.products.size)
    }

    @Test
    fun aSlowInitialPageCannotMoveTheDeadlineToTheTimeTheBodyArrived() = runShopTest {
        source.enableLive()
        val pending = CompletableDeferred<Unit>()
        source.loadProducts = {
            pending.await()
            source.page(0, total = 1).copy(ttlMillis = 2_000)
        }
        model.start()
        runCurrent()
        advanceTimeBy(2_000)
        pending.complete(Unit)
        runCurrent()
        assertEquals(StoreError.EXPIRED, state.failure?.reason)
        assertTrue(state.products.isEmpty())
    }

    @Test
    fun shortestLeaseSurvivesDismissAndCalendarClockChanges() = runShopTest {
        source.enableLive()
        source.detailTtlMillis = 2_000
        model.start()
        runCurrent()
        model.compare(selection)
        runCurrent()
        val offer = state.offers.single()
        advanceTimeBy(999)
        assertEquals(offer.url, model.sellerUrl(offer))
        model.dismiss()
        advanceTimeBy(1)
        runCurrent()
        assertNull(model.sellerUrl(offer))
        assertTrue(state.products.isEmpty() && state.offers.isEmpty())
        assertEquals(StoreError.EXPIRED, state.failure?.reason)
    }

    @Test
    fun aMarketMustLeaveMoreThanTheDrawingMarginAndNeverPollsAtExpiry() = runShopTest {
        source.enableLive()
        source.marketTtlMillis = 1_000
        model.start()
        runCurrent()
        assertEquals(StoreError.EXPIRED, state.failure?.reason)
        assertTrue(state.products.isEmpty())
        advanceTimeBy(60_000)
        assertEquals(listOf("markets"), source.calls)
        source.marketTtlMillis = 1_001
        model.refresh()
        runCurrent()
        assertEquals(1, state.products.size)
        advanceTimeBy(1)
        runCurrent()
        assertTrue(state.products.isEmpty())
        assertEquals(StoreError.EXPIRED, state.failure?.reason)
        advanceTimeBy(60_000)
        assertEquals(listOf("markets", "markets", "products"), source.calls)
    }

    @Test
    fun aSlowPageArrivingAtTheDrawingBoundaryIsNeverPublished() = runShopTest {
        source.enableLive()
        val pending = CompletableDeferred<Unit>()
        source.loadProducts = {
            pending.await()
            source.page(0, total = 1).copy(ttlMillis = 2_000)
        }
        model.start()
        runCurrent()
        advanceTimeBy(1_000)
        pending.complete(Unit)
        runCurrent()
        assertEquals(StoreError.EXPIRED, state.failure?.reason)
        assertNull(state.context)
        assertTrue(state.products.isEmpty())
        advanceTimeBy(30_000)
        assertEquals(listOf("markets", "products"), source.calls)
    }

    @Test
    fun aForwardWallClockChangeAlsoReservesTimeToDrawTheEmptyView() = runShopTest {
        source.enableLive()
        var wall = now
        val moving = object : Clock() {
            override fun getZone() = ZoneOffset.UTC
            override fun withZone(zone: java.time.ZoneId): Clock = Clock.fixed(wall, zone)
            override fun instant() = wall
        }
        val catalog = ShopViewModel(source, moving) { dispatcher.scheduler.currentTime }
        try {
            catalog.start()
            runCurrent()
            wall = now.plusMillis(598_999)
            advanceTimeBy(1_000)
            runCurrent()
            assertEquals(1, catalog.uiState.value.products.size)
            wall = now.plusMillis(599_000)
            advanceTimeBy(1)
            runCurrent()
            assertNull(catalog.uiState.value.context)
            assertEquals(StoreError.EXPIRED, catalog.uiState.value.failure?.reason)
            assertEquals(listOf("markets", "products"), source.calls)
        } finally {
            catalog.stop()
            catalog.viewModelScope.cancel()
        }
    }

    @Test
    fun separateFormatIdsWithTheSamePackAndQuantityNeverShareOffers() = runShopTest {
        source.addOtherFormat = true
        model.start()
        runCurrent()
        model.compare(selection)
        runCurrent()
        assertEquals(StoreExamples.format.formatId, state.offers.single().formatId)
        val other = source.other.format
        model.compare(selection.copy(format = other))
        runCurrent()
        assertEquals(other.formatId, state.offers.single().formatId)
    }

    @Test
    fun firstPageAndEndOfListCoverZeroOneTwentyFiveTwentySixAndFiveHundred() = runShopTest {
        source.enableLive()
        model.start()
        for (total in listOf(0, 1, 25, 26, 500)) {
            source.productRequests.clear()
            source.readFilters = {
                assertEquals(0, total)
                StoreResult.Loaded(StoreFilters(emptyList(), emptyList(), emptyList(), total = 0),
                    StoreExamples.context.copy(revision = source.revision), null, 30_000)
            }
            source.loadProducts = { source.page(it.key.params["offset"]?.toInt() ?: 0, total) }
            if (total > 0) model.refresh()
            runCurrent()
            assertEquals(1, source.productRequests.size)
            assertEquals(minOf(25, total), state.products.size)
            assertEquals(total, state.total)
            val identities = mutableListOf<String>()
            for (offset in 0 until total step 25) {
                if (offset > 0) {
                    nextPage()
                    runCurrent()
                }
                assertEquals(minOf(total, offset + 25), state.offset + state.products.size)
                assertTrue(state.products.size <= 125)
                identities += state.products.drop(offset - state.offset).map { it.id }
            }
            if (total > 0) {
                nextPage()
                runCurrent()
            }
            assertEquals(total, identities.distinct().size)
            assertEquals(maxOf(1, (total + 24) / 25), source.productRequests.size)
            while (state.offset > 0) {
                val before = state.offset
                val first = state.products.first().id
                model.visible(first, 9, first, true)
                runCurrent()
                assertEquals(before - 25, state.offset)
                assertEquals(identities.drop(state.offset).take(125), state.products.map { it.id })
            }
            state.products.firstOrNull()?.let { model.visible(it.id, 0, it.id, false) }
        }
    }

    @Test
    fun staleSearchCannotReplaceTheNextQueryOrTargetedFavoritesEvenOnTheSameRevision() = runShopTest {
        source.enableLive()
        val late = CompletableDeferred<Unit>()
        var completed = false
        source.loadProducts = { request ->
            when {
                "ids" in request.key.params -> source.batch(request)
                request.key.params["q"] == "Prima" -> {
                    withContext(NonCancellable) {
                        late.await()
                        completed = true
                    }
                    source.page(0, 0)
                }
                else -> source.page(0, 25).let { it.copy(data = it.data.copy(
                    items = it.data.items.dropLast(1) + source.page(25, 27).data.items.first()
                )) }
            }
        }
        model.start()
        runCurrent()
        model.query("Prima")
        advanceTimeBy(300)
        runCurrent()
        assertTrue(state.busy && state.products.isEmpty())
        model.query("Seconda")
        model.submit()
        runCurrent()
        assertEquals(25, state.products.size)
        assertNull(state.product(selection.id))
        model.favorites(true)
        val missing = (1..52).map { StoreExamples.id("assente-$it") }
        val visible = missing + listOf(selection.id, selection.id)
        model.visibleFavorites(visible)
        runCurrent()
        assertEquals(missing.toSet(), state.missingIds)
        assertEquals(selection.id, state.targeted.single().id)
        assertEquals(listOf(25, 25, 3), source.productRequests.filter { "ids" in it }.map {
            assertTrue("q" !in it && "brands" !in it)
            it.getValue("ids").split(",").size
        })
        val before = source.productRequests.size
        model.visibleFavorites(visible)
        late.complete(Unit)
        runCurrent()
        assertTrue(completed && state.savedOnly && state.query == "Seconda")
        assertEquals(before, source.productRequests.size)
        assertEquals(selection.id, state.targeted.single().id)
        assertEquals(25, state.products.size)
    }

    @Test
    fun anEvictedVariantCanOpenByIdentityButCannotReappearInAnotherPosition() = runShopTest {
        source.enableLive()
        val all = (0 until 500 step 25).flatMap { source.page(it, 500).data.items }
        val ordered = listOf(all.last()) + all.dropLast(1)
        source.loadProducts = { request ->
            if ("ids" in request.key.params) source.batch(request) else source.forRows(request, ordered)
        }
        model.start()
        runCurrent()
        repeat(5) {
            nextPage()
            runCurrent()
        }
        assertEquals(25, state.offset)
        assertNull(state.product(selection.id))
        model.compare(selection)
        runCurrent()
        assertEquals(selection.id, source.productRequests.last()["ids"])
        assertEquals(selection, state.comparison)
        assertEquals(1, state.offers.size)
        model.dismiss()
        assertNull(state.product(selection.id))
        val inconsistent = ordered.toMutableList().apply { set(150, first()) }
        source.loadProducts = { request -> source.forRows(request, inconsistent) }
        nextPage()
        runCurrent()
        assertEquals(StoreError.INVALID_RESPONSE, state.failure?.reason)
        assertTrue(state.products.isEmpty() && state.offers.isEmpty())
    }

    private fun viewport(rows: List<StoreProduct>, first: Int, pixels: Int) {
        model.visible(rows[first].id, pixels, rows[first + 2].id, true)
        model.visible(rows[first].id, pixels, rows[first + 2].id, false)
    }

    private fun TestScope.pausedRenewal(
        start: Int,
        focus: Int,
        pages: Int = 2,
        filtered: Boolean = false
    ): Pair<List<StoreProduct>, CompletableDeferred<Unit>> {
        source.enableLive()
        val rows = (0 until 101 step 25).flatMap { source.page(it).data.items }
        source.loadProducts = { source.forRows(it, rows) }
        model.start()
        runCurrent()
        if (filtered) {
            model.query("Test")
            model.submit()
            runCurrent()
            model.editFilters()
            runCurrent()
            model.preview(CatalogSelection(periods = setOf("monthly")))
            advanceTimeBy(301)
            model.applyFilters()
            runCurrent()
        }
        repeat(pages - 1) {
            nextPage()
            runCurrent()
        }
        assertEquals(pages * 25, state.products.size)
        model.visible(rows[start].id, 16, rows[start + 2].id, false)
        source.productRequests.clear()
        source.marketRevisions.clear()
        val gate = CompletableDeferred<Unit>()
        source.loadProducts = { request ->
            val before = source.revision
            gate.await()
            if (source.revision == before) source.forRows(request, rows)
            else StoreResult.Failure(StoreError.CATALOG_CHANGED)
        }
        advanceTimeBy(20_001)
        runCurrent()
        assertTrue(state.renewing)
        assertEquals(rows[start].id, source.productRequests.single()["anchor"])
        viewport(rows, focus, 37)
        advanceTimeBy(600)
        return rows to gate
    }

    private fun retained(start: Int, focus: Int, changed: Boolean) = runShopTest {
        val (rows, gate) = pausedRenewal(start, focus)
        if (changed) source.revision = "b".repeat(64)
        source.loadProducts = { source.forRows(it, rows) }
        gate.complete(Unit)
        runCurrent()
        val expected = mutableListOf(rows[start].id)
        if (changed || start / 25 != focus / 25) expected += rows[focus].id
        assertEquals(expected, source.productRequests.map { it["anchor"] })
        assertEquals(if (changed) 2 else 1, source.marketRevisions.size)
        assertEquals(if (changed) 1 else 0, source.discarded.size)
        assertEquals(source.revision, state.context?.revision)
        assertEquals(focus, state.restore?.index)
        assertEquals(37, state.restore?.scroll)
        assertEquals(rows[focus], state.products[focus - state.offset])
        assertFalse(state.updated)
        assertFalse(state.renewing)
    }

    @Test fun stationaryRenewalKeepsTheLatestPixels() = retained(22, 22, false)
    @Test fun withinPageRenewalUsesTheLatestRowWithoutRereading() = retained(22, 18, false)
    @Test fun forwardRenewalFollowsTheLatestRow() = retained(22, 30, false)
    @Test fun crossingOneRowBackDuringRenewalKeepsTheLastRowOfThePage() = retained(26, 24, false)
    @Test fun reverseRenewalFollowsTheLatestRow() = retained(32, 12, false)

    @Test fun stationaryRestartKeepsTheLatestPixels() = retained(22, 22, true)
    @Test fun withinPageRestartSeeksTheLatestRow() = retained(22, 18, true)
    @Test fun forwardRestartSeeksTheLatestRow() = retained(22, 30, true)
    @Test fun crossingOneRowBackDuringRestartSeeksTheLastRowOfThePage() = retained(26, 24, true)
    @Test fun reverseRestartSeeksTheLatestRow() = retained(32, 12, true)

    @Test
    fun onlyAConfirmedRemovalOfTheNewAnchorReportsAChange() = runShopTest {
        val (rows, gate) = pausedRenewal(22, 30)
        source.revision = "b".repeat(64)
        source.loadProducts = { source.forRows(it, rows - rows[30]) }
        gate.complete(Unit)
        runCurrent()
        assertEquals(listOf(rows[22].id, rows[30].id), source.productRequests.map { it["anchor"] })
        assertTrue(state.updated)
        assertNull(state.product(rows[30].id))
        assertEquals(30, state.restore?.index)
        assertEquals(rows[31], state.products[30 - state.offset])
    }

    @Test
    fun furtherCrossingsOnlySeekTheSettledFilteredAnchorAndKeepTheOldLeaseUntilThen() = runShopTest {
        val (rows, gate) = pausedRenewal(22, 30, pages = 3, filtered = true)
        val second = CompletableDeferred<Unit>()
        source.loadProducts = { request ->
            second.await()
            source.forRows(request, rows)
        }
        gate.complete(Unit)
        runCurrent()
        viewport(rows, 58, 28)
        second.complete(Unit)
        runCurrent()
        assertTrue(state.renewing)
        assertEquals(75, state.products.size)
        for (row in 59..63) {
            advanceTimeBy(50)
            viewport(rows, row, 31)
        }
        assertEquals(2, source.productRequests.size)
        advanceTimeBy(601)
        runCurrent()
        assertEquals(listOf(22, 30, 63).map { rows[it].id }, source.productRequests.map { it["anchor"] })
        assertTrue(source.productRequests.all { it["q"] == "Test" && it["frequencies"] == "monthly" })
        assertEquals(63, state.restore?.index)
        assertEquals(31, state.restore?.scroll)
        assertFalse(state.updated)
    }

    @Test
    fun movementBackWhileSeekingReusesTheAlreadyValidatedPage() = runShopTest {
        val (rows, gate) = pausedRenewal(22, 30)
        val second = CompletableDeferred<Unit>()
        source.loadProducts = { request ->
            second.await()
            source.forRows(request, rows)
        }
        gate.complete(Unit)
        runCurrent()
        viewport(rows, 12, 41)
        second.complete(Unit)
        runCurrent()
        assertEquals(2, source.productRequests.size)
        assertEquals(12, state.restore?.index)
        assertEquals(41, state.restore?.scroll)
        assertFalse(state.updated)
    }

    @Test
    fun changedCriteriaCancelEvenANonCooperativeSecondAnchor() = runShopTest {
        val (rows, gate) = pausedRenewal(22, 30)
        val second = CompletableDeferred<Unit>()
        source.loadProducts = { request ->
            withContext(NonCancellable) { second.await() }
            source.forRows(request, rows)
        }
        gate.complete(Unit)
        runCurrent()
        assertEquals(2, source.productRequests.size)
        source.loadProducts = { source.forRows(it, rows.take(1)) }
        model.query("Test")
        model.submit()
        runCurrent()
        second.complete(Unit)
        runCurrent()
        assertEquals(3, source.productRequests.size)
        assertNull(source.productRequests.last()["anchor"])
        assertEquals("Test", state.query)
        assertEquals(rows.first(), state.products.single())
        assertFalse(state.updated)
    }

    @Test
    fun aSecondConflictAfterSeekingCannotRestartAgain() = runShopTest {
        val (rows, gate) = pausedRenewal(22, 30)
        source.loadProducts = { StoreResult.Failure(StoreError.CATALOG_CHANGED) }
        gate.complete(Unit)
        runCurrent()
        assertEquals(listOf(22, 30, 30).map { rows[it].id }, source.productRequests.map { it["anchor"] })
        assertEquals(2, source.marketRevisions.size)
        assertEquals(1, source.discarded.size)
        assertEquals(StoreError.CATALOG_CHANGED, state.failure?.reason)
        assertTrue(state.products.isEmpty())
    }

    @Test
    fun seekingDuringRenewalCannotExtendTheOldDisplayDeadlineOrReopenExpiredPrices() = runShopTest {
        val (rows, gate) = pausedRenewal(22, 30)
        val second = CompletableDeferred<Unit>()
        source.loadProducts = { request ->
            withContext(NonCancellable) { second.await() }
            source.forRows(request, rows)
        }
        gate.complete(Unit)
        runCurrent()
        advanceTimeBy(8_398)
        runCurrent()
        assertTrue(state.renewing)
        assertEquals(50, state.products.size)
        advanceTimeBy(1)
        runCurrent()
        assertTrue(state.products.isEmpty())
        second.complete(Unit)
        runCurrent()
        assertNull(state.context)
        assertEquals(StoreError.EXPIRED, state.failure?.reason)
        assertEquals(2, source.productRequests.size)
    }

    @Test
    fun refusalOnTheNewAnchorRequiresExplicitRetryAfterTheFullWait() = runShopTest {
        val (rows, gate) = pausedRenewal(22, 30)
        source.loadProducts = { StoreResult.Failure(StoreError.RATE_LIMITED, 60) }
        gate.complete(Unit)
        runCurrent()
        assertEquals(60L, state.failure?.retryAfterSeconds)
        assertTrue(state.products.isEmpty())
        source.loadProducts = { source.forRows(it, rows) }
        advanceTimeBy(59_999)
        model.refresh()
        runCurrent()
        advanceTimeBy(2)
        runCurrent()
        assertEquals(2, source.productRequests.size)
        assertEquals(1, source.marketRevisions.size)
        model.refresh()
        runCurrent()
        assertEquals(rows[30].id, source.productRequests.last()["anchor"])
        assertEquals(30, state.restore?.index)
        assertFalse(state.updated)
    }

    @Test
    fun revisionUsesTheAnchorAcrossPriceChangeInsertionRemovalAndRotationWithoutWalkingEarlierPages() = runShopTest {
        source.enableLive()
        var catalog = (0 until 500 step 25).flatMap { source.page(it, 500).data.items }
        source.loadProducts = { request -> source.forRows(request, catalog) }
        model.start()
        runCurrent()
        model.query("Test")
        model.submit()
        runCurrent()
        model.editFilters()
        runCurrent()
        val applied = CatalogSelection(periods = setOf("monthly"))
        model.preview(applied)
        advanceTimeBy(301)
        model.applyFilters()
        runCurrent()
        repeat(6) {
            nextPage()
            runCurrent()
        }
        val selected = catalog[174]
        model.visible(selected.id, 17, selected.id, false)
        val before = source.productRequests.size
        val firstPrice = checkNotNull(selected.options.first().best)
        val discounted = firstPrice.copy(amountCents = firstPrice.amountCents - 10,
            totalCents = checkNotNull(firstPrice.totalCents) - 10)
        catalog = catalog.toMutableList().apply {
            set(174, selected.copy(options = listOf(selected.options.first().copy(best = discounted))))
        }
        source.revision = "b".repeat(64)
        model.refresh()
        runCurrent()
        assertEquals(discounted, state.product(selected.id)?.options?.first()?.best)
        assertEquals(174, state.restore?.index)
        assertEquals(17, state.restore?.scroll)
        val added = source.page(0, 2, revision = "f".repeat(64)).data.items.first()
        catalog = listOf(added) + catalog
        source.revision = "c".repeat(64)
        model.refresh()
        runCurrent()
        assertEquals(175, state.restore?.index)
        assertEquals(175, state.offset)
        assertFalse(state.updated)
        model.stop()
        assertTrue(state.products.isEmpty())
        model.start()
        runCurrent()
        assertEquals(selected.id, state.products.first().id)
        assertEquals(17, state.restore?.scroll)
        catalog = catalog.filterNot { it.id == selected.id }
        source.revision = "d".repeat(64)
        model.refresh()
        runCurrent()
        assertTrue(state.updated)
        assertEquals(catalog[175].id, state.products.first().id)
        val requests = source.productRequests.drop(before)
        assertEquals(listOf("150", "150", "175", "175"), requests.map { it["offset"] })
        assertTrue(requests.all {
            it["q"] == "Test" && it["frequencies"] == "monthly" && it["anchor"] == selected.id
        })
        model.query("")
        runCurrent()
        assertNull(source.productRequests.last()["anchor"])
        assertEquals(0, state.offset)
    }

    @Test
    fun expiredWindowIsHiddenDuringBlockedNetworkAndRetryAfterSurvivesTabsAndRestart() = runShopTest {
        source.enableLive()
        val late = CompletableDeferred<Unit>()
        source.loadProducts = { request ->
            if ("offset" in request.key.params) withContext(NonCancellable) { late.await() }
            source.page(request.key.params["offset"]?.toInt() ?: 0, 500)
        }
        model.start()
        runCurrent()
        nextPage()
        runCurrent()
        source.marketBlock = late
        advanceTimeBy(30_001)
        assertEquals(StoreError.EXPIRED, state.failure?.reason)
        assertTrue(state.products.isEmpty() && state.offers.isEmpty())
        late.complete(Unit)
        source.marketBlock = null
        source.loadProducts = { request ->
            if ("offset" in request.key.params) StoreResult.Failure(StoreError.RATE_LIMITED, 45)
            else source.page(0, 500).copy(next = request.next(25, source.revision))
        }
        model.query("Alba")
        model.submit()
        runCurrent()
        nextPage()
        runCurrent()
        assertEquals(45L, state.pageFailure?.retryAfterSeconds)
        assertTrue(state.products.isNotEmpty())
        val count = source.calls.size
        model.retryPage()
        model.favorites(true)
        model.visibleFavorites(listOf(selection.id))
        model.favorites(false)
        model.query("")
        model.stop()
        model.start()
        advanceTimeBy(44_999)
        model.refresh()
        runCurrent()
        assertEquals(count, source.calls.size)
        assertTrue(state.products.isEmpty())
        advanceTimeBy(1)
        runCurrent()
        assertNull(state.failure?.retryAfterSeconds)
        assertEquals(count, source.calls.size)
        model.refresh()
        runCurrent()
        assertEquals(25, state.products.size)
    }

    @Test
    fun draftCountIgnoresLateResultsAndCancelPreservesGlobalSelections() = runShopTest {
        source.enableLive()
        val pending = CompletableDeferred<Unit>()
        source.readFilters = { request ->
            if ("drops" in request.key.params) withContext(NonCancellable) { pending.await() }
            val total = if ("types" in request.key.params) 0 else 500
            StoreResult.Loaded(StoreFilters(emptyList(), emptyList(), emptyList(), total = total),
                StoreExamples.context.copy(revision = source.revision), null, 30_000)
        }
        model.start()
        runCurrent()
        model.editFilters()
        runCurrent()
        assertEquals(500, state.facets?.total)
        model.preview(CatalogSelection(drops = true))
        advanceTimeBy(301)
        assertTrue(state.counting)
        val newest = CatalogSelection(types = setOf("toric", "multifocal"))
        model.preview(newest)
        advanceTimeBy(301)
        assertFalse(state.counting)
        assertEquals(0, state.facets?.total)
        pending.complete(Unit)
        runCurrent()
        assertEquals(newest, state.draft)
        assertEquals(0, state.facets?.total)
        model.cancelFilters()
        assertNull(state.draft)
        assertFalse(state.filters.active)
        assertEquals(1, source.productRequests.size)
    }

    @Test
    fun draftChangedJustBeforeRenewalCannotUseItsPreviousTotal() = runShopTest {
        source.enableLive()
        model.start()
        runCurrent()
        model.editFilters()
        runCurrent()
        assertEquals(500, state.draftTotal)
        advanceTimeBy(19_900)
        val market = CompletableDeferred<Unit>()
        source.marketBlock = market
        val counted = mutableListOf<String?>()
        source.readFilters = { request ->
            counted += request.key.params["types"]
            StoreResult.Loaded(StoreFilters(emptyList(), emptyList(), emptyList(), total = 17),
                StoreExamples.context.copy(revision = source.revision), null, 30_000)
        }
        val toric = CatalogSelection(types = setOf("toric"))
        model.preview(toric)
        advanceTimeBy(101)
        assertTrue(state.renewing && state.counting)
        assertEquals(toric, state.draft)
        assertNull(state.draftTotal)
        model.applyFilters()
        assertFalse(state.filters.active)
        assertTrue(counted.isEmpty())
        assertEquals(1, source.productRequests.size)
        market.complete(Unit)
        runCurrent()
        assertEquals(listOf("toric"), counted)
        assertEquals(17, state.draftTotal)
        assertFalse(state.renewing || state.counting)
        model.applyFilters()
        runCurrent()
        assertEquals(toric, state.filters)
        assertEquals("toric", source.productRequests.last()["types"])
    }

    @Test
    fun renewalUsesTheLastDraftAndNeverRestoresACancelledSheet() = runShopTest {
        source.enableLive()
        model.start()
        runCurrent()
        model.editFilters()
        runCurrent()
        val market = CompletableDeferred<Unit>()
        source.marketBlock = market
        advanceTimeBy(20_001)
        assertTrue(state.renewing && state.counting)
        val latest = CatalogSelection(periods = setOf("monthly"))
        model.preview(CatalogSelection(drops = true))
        model.preview(latest)
        assertTrue(state.renewing && state.counting)
        assertNull(state.draftTotal)
        val requests = mutableListOf<Map<String, String>>()
        source.readFilters = { request ->
            requests += request.key.params
            StoreResult.Loaded(StoreFilters(emptyList(), emptyList(), emptyList(), total = 13),
                StoreExamples.context.copy(revision = source.revision), null, 30_000)
        }
        market.complete(Unit)
        runCurrent()
        assertEquals("monthly", requests.single()["frequencies"])
        assertEquals(latest, state.draft)
        assertEquals(13, state.draftTotal)
        val delayed = CompletableDeferred<Unit>()
        source.marketBlock = delayed
        advanceTimeBy(20_001)
        assertTrue(state.renewing)
        model.cancelFilters()
        assertNull(state.draft)
        assertTrue(state.renewing)
        delayed.complete(Unit)
        runCurrent()
        assertNull(state.draft)
        assertNull(state.draftTotal)
        assertFalse(state.counting || state.renewing || state.filters.active)
        assertEquals(1, requests.size)
        assertEquals(3, source.productRequests.size)
    }

    @Test
    fun cancelledDraftDuringRenewalDoesNotRestartItsCount() = runShopTest {
        source.enableLive()
        model.start()
        runCurrent()
        model.editFilters()
        runCurrent()
        val gate = CompletableDeferred<Unit>()
        source.marketBlock = gate
        advanceTimeBy(20_001)
        assertTrue(state.renewing)
        source.readFilters = { error("Cancelled draft counted again") }
        model.cancelFilters()
        assertNull(state.draft)
        gate.complete(Unit)
        runCurrent()
        assertNull(state.draft)
        assertFalse(state.renewing || state.counting)
        assertEquals(2, source.productRequests.size)
    }

    @Test
    fun switchingTabsDuringRenewalRevalidatesOnlyTheFinalCatalog() = runShopTest {
        source.enableLive()
        model.start()
        runCurrent()
        val gate = CompletableDeferred<Unit>()
        source.marketBlock = gate
        advanceTimeBy(20_301)
        assertTrue(state.renewing)
        model.favorites(true)
        model.visibleFavorites(emptyList())
        advanceTimeBy(1_200)
        model.favorites(false)
        gate.complete(Unit)
        runCurrent()
        assertFalse(state.savedOnly || state.renewing)
        assertEquals(2, source.productRequests.size)
        advanceTimeBy(10_000)
        assertEquals(1, state.products.size)
        assertNull(state.failure)
    }

    @Test
    fun openingComparisonDuringRenewalRevalidatesItsPageAndOffersTogether() = runShopTest {
        source.enableLive()
        model.start()
        runCurrent()
        val gate = CompletableDeferred<Unit>()
        source.marketBlock = gate
        advanceTimeBy(20_301)
        model.compare(selection)
        runCurrent()
        assertTrue(state.busy && state.renewing)
        gate.complete(Unit)
        runCurrent()
        advanceTimeBy(10_000)
        assertEquals(listOf("markets", "products", "detail", "offers"), source.calls.takeLast(4))
        assertEquals(2, source.productRequests.size)
        assertEquals(selection.id, state.comparison?.id)
        assertEquals(1, state.offers.size)
        assertFalse(state.renewing || state.busy)
        assertNull(state.failure)
    }

    @Test
    fun interruptedRenewalCannotExtendTheDeadlineOrPublishALateResponse() = runShopTest {
        source.enableLive()
        model.start()
        runCurrent()
        val gate = CompletableDeferred<Unit>()
        source.marketBlock = gate
        advanceTimeBy(20_301)
        model.compare(selection)
        advanceTimeBy(1_200)
        model.dismiss()
        advanceTimeBy(7_500)
        assertEquals(StoreError.EXPIRED, state.failure?.reason)
        val before = source.calls.size
        gate.complete(Unit)
        runCurrent()
        assertEquals(before, source.calls.size)
        assertTrue(state.products.isEmpty() && state.offers.isEmpty())
        assertNull(state.context)
    }

    @Test
    fun dismissDuringRenewalRevalidatesOnceWithoutReopeningTheComparison() = runShopTest {
        source.enableLive()
        model.start()
        runCurrent()
        model.compare(selection)
        runCurrent()
        val offer = state.offers.single()
        val gate = CompletableDeferred<Unit>()
        source.marketBlock = gate
        advanceTimeBy(20_001)
        assertTrue(state.renewing)
        val before = source.calls.size
        model.dismiss()
        assertTrue(state.renewing && !state.busy)
        assertNull(state.comparison)
        assertNull(model.sellerUrl(offer))
        model.refresh()
        model.refresh()
        gate.complete(Unit)
        runCurrent()
        advanceTimeBy(10_000)
        assertEquals(listOf("markets", "products"), source.calls.drop(before))
        assertEquals(1, state.products.size)
        assertNull(state.failure)
        assertFalse(state.renewing || state.busy)
        assertNull(state.comparison)
        assertTrue(state.offers.isEmpty())
        assertNull(model.sellerUrl(offer))
    }

    @Test
    fun comparisonExpiryDuringBlockedRenewalAllowsOnlyAnExplicitFreshRead() = runShopTest {
        source.enableLive()
        model.start()
        runCurrent()
        model.compare(selection)
        runCurrent()
        val old = state.offers.single()
        assertEquals(old.url, model.sellerUrl(old))
        val gate = CompletableDeferred<Unit>()
        source.marketBlock = gate
        advanceTimeBy(30_001)
        assertTrue(state.products.isEmpty() && state.offers.isEmpty())
        assertNull(model.sellerUrl(old))
        val before = source.calls.size
        gate.complete(Unit)
        runCurrent()
        assertEquals(before, source.calls.size)
        model.refresh()
        model.refresh()
        runCurrent()
        assertEquals(listOf("markets", "products"), source.calls.drop(before))
        assertNull(state.comparison)
        assertNull(state.failure)
        assertNull(model.sellerUrl(old))
    }

    @Test
    fun filterRateLimitSurvivesDismissTabsExpiryAndRestartUntilManualRetry() = runShopTest {
        source.enableLive()
        model.start()
        runCurrent()
        var counts = 0
        source.readFilters = {
            counts++
            StoreResult.Failure(StoreError.RATE_LIMITED, 60)
        }
        model.editFilters()
        runCurrent()
        assertEquals(60L, state.filterFailure?.retryAfterSeconds)
        val before = source.calls.size
        model.cancelFilters()
        model.editFilters()
        model.refresh()
        runCurrent()
        assertNull(state.draft)
        assertTrue(state.waiting)
        assertEquals(60L, state.dismissedLimit?.retryAfterSeconds)
        model.favorites(true)
        model.visibleFavorites(listOf(selection.id))
        assertEquals(60L, state.dismissedLimit?.retryAfterSeconds)
        model.favorites(false)
        advanceTimeBy(28_999)
        assertTrue(state.waiting && state.products.isNotEmpty())
        assertEquals(60L, state.dismissedLimit?.retryAfterSeconds)
        advanceTimeBy(1)
        runCurrent()
        assertTrue(state.waiting && state.products.isEmpty())
        assertNull(state.context)
        assertEquals(StoreError.RATE_LIMITED, state.failure?.reason)
        advanceTimeBy(1_001)
        assertTrue(state.waiting && state.products.isEmpty())
        assertEquals(before, source.calls.size)
        model.stop()
        model.start()
        advanceTimeBy(29_998)
        model.refresh()
        runCurrent()
        assertTrue(state.waiting)
        assertEquals(before, source.calls.size)
        assertEquals(1, counts)
        advanceTimeBy(1)
        runCurrent()
        assertFalse(state.waiting)
        assertNull(state.failure?.retryAfterSeconds)
        assertEquals(before, source.calls.size)
        model.refresh()
        model.refresh()
        runCurrent()
        assertEquals(listOf("markets", "products"), source.calls.drop(before))
        assertEquals(1, counts)
        assertNull(state.failure)
    }

    @Test
    fun aRefusalAtTheDrawingBoundaryStillBlocksRequestsForTheEntireWait() = runShopTest {
        source.enableLive()
        model.start()
        runCurrent()
        val gate = CompletableDeferred<Unit>()
        source.readFilters = {
            gate.await()
            StoreResult.Failure(StoreError.RATE_LIMITED, 60)
        }
        model.editFilters()
        runCurrent()
        offsetMillis = 29_000
        gate.complete(Unit)
        runCurrent()
        assertTrue(state.waiting && state.products.isEmpty())
        assertEquals(60L, state.failure?.retryAfterSeconds)
        advanceTimeBy(59_999)
        model.refresh()
        runCurrent()
        assertTrue(state.waiting)
        advanceTimeBy(1)
        runCurrent()
        assertFalse(state.waiting)
        assertEquals(listOf("markets", "products"), source.calls)
    }

    @Test
    fun shortFilterRateLimitDoesNotResumeRequestsWhenTheWaitEnds() = runShopTest {
        source.enableLive()
        model.start()
        runCurrent()
        source.readFilters = { StoreResult.Failure(StoreError.RATE_LIMITED, 2) }
        model.editFilters()
        runCurrent()
        model.cancelFilters()
        val before = source.calls.size
        advanceTimeBy(2_001)
        assertEquals(StoreError.RATE_LIMITED, state.dismissedLimit?.reason)
        assertFalse(state.waiting)
        model.favorites(true)
        model.visibleFavorites(listOf(StoreExamples.id("another")))
        runCurrent()
        assertEquals(before, source.calls.size)
        model.favorites(false)
        model.refresh()
        runCurrent()
        assertEquals(listOf("markets", "products"), source.calls.drop(before))
        assertNull(state.dismissedLimit)
        assertNull(state.draft)
    }

    private inner class Catalog : ShopSource {
        override var mode = "offline"
        override var enabled = true
        override var clicks: StoreClicks? = null
        val discarded = mutableListOf<String>()

        override suspend fun discardRevision(revision: String) {
            discarded.add(revision)
        }

        var livePayload = false
        var marketPublication: Boolean? = null
        var pagePublication: Boolean? = null
        var removeSmallPack = false
        val calls = mutableListOf<String>()
        val marketRevisions = mutableListOf<String?>()
        var country = "IT"
        var status = MarketStatus.READY
        var failure: StoreResult.Failure? = null
        var params = emptyMap<String, String>()
        var offerBlock: CompletableDeferred<Unit>? = null
        var offerConflicts = 0
        var detailConflicts = 0
        var detailTtlMillis = 30_000L
        var marketTtlMillis = 30_000L
        var revision = "a".repeat(64)
        var loadProducts: (suspend (StoreRequest<StorePage<StoreProduct>>) -> StoreResult<StorePage<StoreProduct>>)? = null
        val productRequests = mutableListOf<Map<String, String>>()
        var marketBlock: CompletableDeferred<Unit>? = null
        var addOtherFormat = false
        val other = StoreExamples.option(30, 2100)
        private val item get() = StoreExamples.alba.copy(brandKey = "cw5Dm_m0QxSfS9FO4t_6Uw", options = buildList {
            if (!removeSmallPack) add(StoreExamples.small)
            if (addOtherFormat) add(other)
            add(StoreExamples.option(60, 3500))
            add(StoreExamples.option(90, 4900))
        })

        fun enableLive() {
            mode = "catalog"
            livePayload = true
        }

        private fun context() = StoreExamples.context.copy(
            revision = revision, validUntil = now.plusSeconds(if (livePayload) 600 else 2).toString(),
            mode = if (livePayload) "catalog" else "offline", publishable = pagePublication ?: live
        )

        fun page(
            offset: Int,
            total: Int = 101,
            revision: String = this.revision,
            expiry: Long = if (livePayload) 600 else 2
        ): StoreResult.Loaded<StorePage<StoreProduct>> {
            val request = StoreRequest.catalog("IT", StoreSearch(), revision)
            val rows = (offset until minOf(offset + 25, total)).map { index ->
                if (index == total - 1) item else {
                    val id = StoreExamples.id("${revision.first()}-$index")
                    item.copy(id = id, variantId = id, name = "Test $index",
                        options = listOf(StoreExamples.small.copy(best = StoreExamples.best.copy(variantId = id))))
                }
            }
            val next = (offset + rows.size).takeIf { it < total }
            return StoreResult.Loaded(
                StorePage(rows, rows.size, total, 25, offset, next),
                context().copy(revision = revision, validUntil = now.plusSeconds(expiry).toString()),
                next?.let { request.next(it, revision) }, 30_000
            )
        }

        fun batch(request: StoreRequest<StorePage<StoreProduct>>): StoreResult.Loaded<StorePage<StoreProduct>> {
            val ids = request.key.params.getValue("ids").split(",")
            val rows = listOf(item).filter { it.id in ids }
            val data = StorePage(rows, rows.size, rows.size, 25, 0, null, missingIds = ids - rows.map { it.id }.toSet())
            return StoreResult.Loaded(data, context(), null, 30_000)
        }

        var readFilters: (suspend (StoreRequest<StoreFilters>) -> StoreResult<StoreFilters>)? = null

        override suspend fun filters(request: StoreRequest<StoreFilters>): StoreResult<StoreFilters> =
            readFilters?.invoke(request) ?: StoreResult.Loaded(
                StoreFilters(emptyList(), emptyList(), emptyList(), total = 500), context(), null, 30_000
            )

        fun forRows(
            request: StoreRequest<StorePage<StoreProduct>>,
            catalog: List<StoreProduct>
        ): StoreResult.Loaded<StorePage<StoreProduct>> {
            val params = request.key.params
            val index = catalog.indexOfFirst { it.id == params["anchor"] }
            val position = if (index >= 0) index else params["offset"]?.toInt() ?: 0
            val offset = minOf(position, catalog.lastIndex.coerceAtLeast(0)) / 25 * 25
            val rows = catalog.drop(offset).take(25)
            val next = (offset + rows.size).takeIf { it < catalog.size }
            val data = StorePage(rows, rows.size, catalog.size, 25, offset, next)
            return StoreResult.Loaded(data, context(), next?.let { request.next(it, revision) }, 30_000)
        }

        override suspend fun markets(revision: String?): StoreResult<StoreMarkets> {
            marketRevisions += revision
            calls += "markets"
            marketBlock?.let { withContext(NonCancellable) { it.await() } }
            return failure ?: StoreResult.Loaded(
                StoreMarkets(listOf(StoreMarket(country, "EUR", status)), marketPublication ?: live),
                context().copy(publishable = marketPublication ?: live), null, marketTtlMillis
            )
        }

        override suspend fun products(request: StoreRequest<StorePage<StoreProduct>>): StoreResult<StorePage<StoreProduct>> {
            calls += "products"
            productRequests += request.key.params
            return loadProducts?.invoke(request) ?: page(0, total = 1)
        }

        override suspend fun detail(request: StoreRequest<StoreDetail>): StoreResult<StoreDetail> {
            calls += "detail"
            assertEquals(revision, request.key.params["revision"])
            if (detailConflicts-- > 0) return StoreResult.Failure(StoreError.CATALOG_CHANGED)
            return StoreResult.Loaded(StoreDetail(item.withoutPrices()), context(), null, detailTtlMillis)
        }

        override suspend fun offers(request: StoreRequest<StorePage<StoreOffer>>): StoreResult<StorePage<StoreOffer>> {
            calls += "offers"
            params = request.key.params
            offerBlock?.let { withContext(NonCancellable) { it.await() } }
            if (offerConflicts-- > 0) return StoreResult.Failure(StoreError.CATALOG_CHANGED)
            val amounts = request.key.params
            val rows = item.options.filter {
                it.pack.toString() == amounts["pack"] && it.boxes.toString() == amounts["boxes"]
            }.map { checkNotNull(it.best) }
            val result = StorePage(rows, rows.size, rows.size, 100, 0, null, request.key.productId, "total")
            return StoreResult.Loaded(result, context(), null, 30_000)
        }
    }
}
