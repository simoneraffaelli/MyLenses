package sr.app.mylenses.ui.shop

import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTestConfig
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CompletableDeferred
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import sr.app.mylenses.MyLensesApp
import sr.app.mylenses.R
import sr.app.mylenses.ui.theme.IndacoScreen
import sr.app.mylenses.utils.data.store.Availability
import sr.app.mylenses.utils.data.store.StoreClient
import sr.app.mylenses.utils.data.store.StoreDetail
import sr.app.mylenses.utils.data.store.StoreError
import sr.app.mylenses.utils.data.store.StoreFilters
import sr.app.mylenses.utils.data.store.StoreOffer
import sr.app.mylenses.utils.data.store.StorePage
import sr.app.mylenses.utils.data.store.StoreProbeWire
import sr.app.mylenses.utils.data.store.StoreProduct
import sr.app.mylenses.utils.data.store.StoreRepository
import sr.app.mylenses.utils.data.store.StoreRequest
import sr.app.mylenses.utils.data.store.StoreResult
import sr.app.mylenses.utils.data.store.StoreTokenSource
import sr.app.mylenses.utils.data.store.storeHttpClient
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

private class WireShop(wire: StoreProbeWire, clock: Clock) : ShopSource {
    override val mode = "catalog"
    private val store = StoreRepository(
        StoreClient(storeHttpClient().newBuilder().addInterceptor(wire).build()),
        StoreTokenSource { "synthetic" }, clock
    )

    override suspend fun discardRevision(revision: String) = store.discardRevision(revision)
    override suspend fun markets(revision: String?) = store.load(StoreRequest.markets(revision))
    override suspend fun products(request: StoreRequest<StorePage<StoreProduct>>) = store.load(request)
    override suspend fun filters(request: StoreRequest<StoreFilters>) = store.load(request)
    override suspend fun detail(request: StoreRequest<StoreDetail>) = store.load(request)
    override suspend fun offers(request: StoreRequest<StorePage<StoreOffer>>) = store.load(request)
}

@RunWith(AndroidJUnit4::class)
class ShopPagingTest {
    @get:Rule val compose = createComposeRule(ComposeUiTestConfig())
    private val favorites = mutableStateOf(FavoriteList())
    private val fixture = PagingFixture()
    private lateinit var model: ShopViewModel
    private val state get() = model.uiState.value
    private val stock = 2
    private fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)
    private fun waitFor(condition: (ShopState) -> Boolean) {
        compose.waitUntil(20_000) { condition(state) }
        compose.waitForIdle()
    }

    private fun show(source: ShopSource, clock: Clock) {
        model = ShopViewModel(source, clock)
        compose.setContent {
            IndacoScreen {
                ShopRoute(model) {
                    FavoriteControls(favorites.value, stock, { _, _ -> error("unexpected write") },
                        { _, _ -> error("unexpected link") })
                }
            }
        }
        waitFor { it.products.size == 25 && it.total == 500 && !it.busy }
        node("shop-row-0").performScrollTo().assertIsDisplayed()
    }

    private fun nextPage() {
        val list = node("shop-catalog")
        list.performScrollToIndex(state.products.size - 3)
        list.performTouchInput { swipeUp() }
    }

    private fun rememberFavorite(product: StoreProduct): FavoriteFormat {
        val saved = FavoriteFormat(product.id, product.name, product.brand, product.options.first().format)
        compose.runOnIdle { favorites.value = FavoriteList(listOf(saved), saved) }
        return saved
    }

    private fun checkLocal(saved: FavoriteFormat) {
        check(favorites.value.entries == listOf(saved))
        check(favorites.value.linked == saved && favorites.value.lowStock(stock) == saved)
    }

    @Test
    fun presumedAvailabilityFollowsThePriceThroughCatalogFavoritesAndComparison() {
        val app = MyLensesApp.instance
        val label = app.getString(R.string.shop_availability_presumed)
        show(fixture, Clock.fixed(fixture.now, ZoneOffset.UTC))
        compose.onNodeWithText(label, useUnmergedTree = true).assertDoesNotExist()
        compose.runOnIdle {
            fixture.firstAvailability = Availability.PRESUMED
            fixture.revision = "b".repeat(64)
            model.refresh()
        }
        waitFor { it.context?.revision == fixture.revision && !it.busy }
        compose.onNodeWithText(label, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        val saved = rememberFavorite(state.products.first())
        node("shop-catalog").performScrollToIndex(0)
        node("shop-favorites").performScrollTo().performClick()
        waitFor { it.savedOnly && it.product(saved.id) != null && !it.favoriteLoading }
        compose.onNodeWithText(label, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        node("shop-saved-${saved.key}").performScrollTo().performClick()
        waitFor { it.comparison?.id == saved.id && it.offers.size == 1 && !it.busy }
        val detail = hasAnyAncestor(hasTestTag("shop-detail"))
        compose.onAllNodes(hasText(label) and detail, useUnmergedTree = true).assertCountEquals(2)
        compose.onNodeWithText(app.getString(R.string.catalog_visit)).assertDoesNotExist()
        compose.onNodeWithText(app.getString(R.string.shop_history)).assertDoesNotExist()
        checkLocal(saved)
        compose.runOnIdle { model.stop() }
    }

    @Test
    fun previousService() {
        val args = InstrumentationRegistry.getArguments()
        val mode = args.getString("shopWire")
        require(mode == null || mode == "previous")
        val simulated = object : ShopSource by fixture {
            override suspend fun products(request: StoreRequest<StorePage<StoreProduct>>): StoreResult<StorePage<StoreProduct>> {
                check(request.key.params["view"] == "catalog")
                fixture.reads++
                return StoreResult.Failure(StoreError.INVALID_PARAMETERS)
            }
        }
        val channel = if (mode == "previous") StoreProbeWire() else null
        channel.use { wire ->
            val clock = if (wire == null) Clock.fixed(fixture.now, ZoneOffset.UTC) else Clock.systemUTC()
            val source = if (wire == null) simulated else WireShop(wire, clock)
            model = ShopViewModel(source, clock)
            compose.setContent {
                IndacoScreen {
                    ShopRoute(model) {
                        FavoriteControls(favorites.value, stock, { _, _ -> error("write") }, { _, _ -> error("link") })
                    }
                }
            }
            waitFor { it.failure?.reason == StoreError.INVALID_PARAMETERS }
            check(state.context == null && state.products.isEmpty() && state.offers.isEmpty())
            check((wire?.pages ?: fixture.reads) == 1)
            if (wire != null) check(wire.codes == listOf(200, 400) && wire.markets == 1)
            Log.i("ShopPaging", "previous source=${mode ?: "fixture"} rejected=true productRequests=1 fallback=0")
            compose.runOnIdle { model.stop() }
        }
    }

    @Test
    fun catalogJourney() {
        val args = InstrumentationRegistry.getArguments()
        val mode = args.getString("shopWire")
        require(mode == null || mode == "local500")
        val epoch = args.getString("shopEpoch")?.toLong()?.let(Instant::ofEpochMilli)
        val clock = when {
            mode == null -> Clock.fixed(fixture.now, ZoneOffset.UTC)
            epoch != null -> Clock.offset(Clock.systemUTC(), Duration.between(Instant.now(), epoch))
            else -> Clock.systemUTC()
        }
        val measurements = JSONObject().put("source", mode ?: "fixture")
        fun mark() = SystemClock.elapsedRealtimeNanos()
        fun elapsed(start: Long) = (mark() - start) / 1_000_000.0
        val channel = if (mode == "local500") StoreProbeWire() else null
        channel.use { wire ->
            val source = if (wire == null) fixture else WireShop(wire, clock)
            var start = mark()
            show(source, clock)
            measurements.put("firstMs", elapsed(start))
            check((wire?.pages ?: fixture.reads) == 1)
            check(state.products.first().name == "Serie 00000")
            val first = state.products.map { it.id }
            start = mark()
            nextPage()
            waitFor { it.products.size >= 50 }
            measurements.put("nextMs", elapsed(start))
            check(state.products.take(25).map { it.id } == first && state.products.distinctBy { it.id }.size == 50)
            node("shop-catalog").performScrollToIndex(26)
            node("shop-row-25").assertIsDisplayed()
            node("shop-catalog").performScrollToIndex(0)
            node("shop-filters").performScrollTo().performClick()
            waitFor { it.facets?.total == 500 && !it.counting }
            check(state.facets?.brandOptions?.any { it.label == "Campione" } == true)
            node("shop-apply").performScrollTo().performClick()
            start = mark()
            node("shop-search").performScrollTo().performTextReplacement("Serie 00487")
            waitFor { it.total == 1 && it.products.singleOrNull()?.name == "Serie 00487" }
            measurements.put("queryMs", elapsed(start))
            check(state.products.single().id !in first)
            val saved = rememberFavorite(state.products.single())
            node("shop-search").performTextClearance()
            waitFor { it.total == 500 && it.products.size == 25 }
            check(state.product(saved.id) == null)
            start = mark()
            node("shop-favorites").performScrollTo().performClick()
            waitFor { it.savedOnly && it.product(saved.id) != null && !it.favoriteLoading }
            measurements.put("favoriteMs", elapsed(start))
            start = mark()
            node("shop-saved-${saved.key}").performScrollTo().performClick()
            waitFor { it.comparison?.id == saved.id && it.offers.isNotEmpty() && !it.busy }
            node("shop-detail").assertIsDisplayed()
            measurements.put("comparisonMs", elapsed(start)).put("sellers", state.offers.size)
            check(state.offers.all { it.variantId == saved.id && it.formatId == saved.format.formatId })
            checkLocal(saved)
            if (wire != null) {
                check(wire.offsets.take(2) == listOf(0, 25))
                check(wire.batches == 1 && wire.searches == 1 && wire.filters == 1)
                check(wire.details == 1 && wire.comparisons == 1 && state.offers.size == 5)
                check(wire.codes.all { it == 200 || it == 304 })
                measurements.put("markets", wire.markets).put("filters", wire.filters).put("details", wire.details)
                    .put("comparisons", wire.comparisons).put("anchors", wire.anchors).put("bytes", wire.bytes)
                    .put("offsets", wire.offsets.joinToString(",")).put("codes", wire.codes.joinToString(","))
            }
            measurements.put("productRequests", wire?.pages ?: fixture.reads)
                .put("searches", wire?.searches ?: fixture.searches).put("batches", wire?.batches ?: fixture.batches)
            Log.i("ShopPaging", measurements.toString())
            compose.runOnIdle { model.stop() }
        }
    }

    @Test
    fun searchAndOffersReplaceOnlyThePendingContent() {
        val offers = CompletableDeferred<Unit>()
        val source = object : ShopSource by fixture {
            override suspend fun offers(request: StoreRequest<StorePage<StoreOffer>>): StoreResult<StorePage<StoreOffer>> {
                offers.await()
                return fixture.offers(request)
            }
        }
        show(source, Clock.fixed(fixture.now, ZoneOffset.UTC))
        val results = CompletableDeferred<Unit>()
        compose.runOnIdle { fixture.pending = results }
        node("shop-catalog").performScrollToIndex(0)
        val search = node("shop-search")
        search.performScrollTo().performClick().performTextReplacement("Serie 00487")
        waitFor { it.busy && fixture.blocked }
        compose.mainClock.advanceTimeBy(250)
        search.assertIsFocused()
        node("shop-favorites").assertExists()
        node("shop-opening").assertDoesNotExist()
        node("shop-results-loading").assertExists()
        compose.runOnIdle { results.complete(Unit) }
        waitFor { it.products.size == 1 }
        node("shop-results-loading").assertDoesNotExist()
        node("shop-product-${state.products.single().id}").performScrollTo().performClick()
        waitFor { it.comparison != null && it.busy }
        compose.mainClock.advanceTimeBy(250)
        node("shop-detail").assertIsDisplayed()
        node("shop-offers-loading").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { offers.complete(Unit) }
        waitFor { !it.busy && it.offers.size == 1 }
        node("shop-offers-loading").assertDoesNotExist()
        compose.runOnIdle { model.stop() }
    }

    @Test
    fun pendingPageKeepsProductsAndOnlyAddsAPlaceholderAtTheEnd() {
        show(fixture, Clock.fixed(fixture.now, ZoneOffset.UTC))
        val gate = CompletableDeferred<Unit>()
        compose.runOnIdle {
            fixture.pending = gate
            val last = state.products.last().id
            model.visible(last, 0, last, true)
        }
        waitFor { it.adding && fixture.blocked }
        val list = node("shop-catalog")
        list.performScrollToIndex(25)
        compose.mainClock.advanceTimeBy(250)
        node("shop-row-24").assertIsDisplayed()
        node("shop-page-loading").performScrollTo().assertIsDisplayed()
        node("shop-next").assertDoesNotExist()
        compose.runOnIdle { gate.complete(Unit) }
        waitFor { it.products.size == 50 && !it.adding }
        node("shop-page-loading").assertDoesNotExist()
        list.performScrollToIndex(26)
        node("shop-row-25").assertIsDisplayed()
        compose.runOnIdle { model.stop() }
    }

    @Test
    fun closingRateLimitedFiltersKeepsTheWaitVisibleAcrossTabs() {
        var attempts = 0
        val source = object : ShopSource by fixture {
            override suspend fun filters(request: StoreRequest<StoreFilters>): StoreResult<StoreFilters> {
                attempts++
                return StoreResult.Failure(StoreError.RATE_LIMITED, 60)
            }
        }
        show(source, Clock.fixed(fixture.now, ZoneOffset.UTC))
        node("shop-catalog").performScrollToIndex(0)
        node("shop-filters").performScrollTo().performClick()
        waitFor { it.filterFailure?.retryAfterSeconds == 60L }
        node("shop-apply").performScrollTo().assertIsNotEnabled()
        compose.runOnIdle { model.cancelFilters() }
        waitFor { it.draft == null && it.waiting }
        node("shop-retry").assertIsDisplayed().assertIsNotEnabled()
        node("shop-filters").performScrollTo().assertIsNotEnabled()
        node("shop-favorites").performScrollTo().performClick()
        waitFor { it.savedOnly }
        node("shop-retry").assertIsDisplayed().assertIsNotEnabled()
        node("shop-all").performScrollTo().performClick()
        waitFor { !it.savedOnly }
        node("shop-retry").assertIsDisplayed().assertIsNotEnabled()
        node("shop-filters").performScrollTo().assertIsNotEnabled()
        compose.runOnIdle {
            check(attempts == 1 && fixture.reads == 1)
            model.stop()
        }
    }

    @Test
    fun filterCountKeepsChipUnderFinger() {
        val counting = CompletableDeferred<Unit>()
        val answer = CompletableDeferred<Unit>()
        var calls = 0
        val source = object : ShopSource by fixture {
            override suspend fun filters(request: StoreRequest<StoreFilters>): StoreResult<StoreFilters> {
                val result = fixture.filters(request)
                check(result is StoreResult.Loaded)
                calls++
                if (calls == 2) {
                    counting.complete(Unit)
                    answer.await()
                }
                val brand = fixture.brands.first()
                return result.copy(data = result.data.copy(
                    brands = listOf(brand.label), brandOptions = listOf(brand), types = listOf("spherical")
                ))
            }
        }
        show(source, Clock.fixed(fixture.now, ZoneOffset.UTC))
        node("shop-catalog").performScrollToIndex(0)
        node("shop-filters").performScrollTo().performClick()
        waitFor { it.draftTotal == 500 }
        val chip = node("shop-filter-TYPE-spherical").performScrollTo().assertIsDisplayed()
        val initial = chip.fetchSemanticsNode().boundsInRoot.center.y
        chip.performClick()
        waitFor { counting.isCompleted && it.draft?.types == setOf("spherical") && it.counting }
        node("shop-apply").assertIsNotEnabled()
        val pending = chip.fetchSemanticsNode().boundsInRoot
        chip.performTouchInput { down(center) }
        answer.complete(Unit)
        waitFor { it.draftTotal == 500 }
        val counted = chip.fetchSemanticsNode().boundsInRoot
        chip.performTouchInput {
            move()
            up()
        }
        compose.waitForIdle()
        check(state.draft == CatalogSelection())
        check(initial == pending.center.y && pending == counted)
        waitFor { it.draftTotal == 500 }
        compose.runOnIdle {
            check(calls == 3 && state.draft == CatalogSelection())
            model.stop()
        }
    }

    @Test
    fun scrollDuringRenewalKeepsTheLastVisibleVariant() {
        val anchors = mutableListOf<String>()
        val gate = CompletableDeferred<Unit>()
        val source = object : ShopSource by fixture {
            override suspend fun products(request: StoreRequest<StorePage<StoreProduct>>): StoreResult<StorePage<StoreProduct>> {
                request.key.params["anchor"]?.let { anchors += it }
                return fixture.products(request)
            }
        }
        show(source, Clock.fixed(fixture.now, ZoneOffset.UTC))
        nextPage()
        waitFor { it.products.size == 50 && !it.adding }
        val original = state.products[22]
        val focus = state.products[30]
        val list = node("shop-catalog")
        fun scrollTo(row: Int) {
            list.performScrollToIndex(row + 1)
            list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 20f) }
            compose.waitForIdle()
            node("shop-row-$row").assertIsDisplayed()
        }
        fun position() = node("shop-row-30").fetchSemanticsNode().boundsInRoot.top -
            list.fetchSemanticsNode().boundsInRoot.top
        scrollTo(22)
        compose.runOnIdle { fixture.pending = gate }
        waitFor { it.renewing && fixture.blocked }
        scrollTo(30)
        val before = position()
        compose.runOnIdle { gate.complete(Unit) }
        waitFor { !it.renewing && !it.busy }
        check(anchors == listOf(original.id, focus.id))
        check(state.restore?.index == 30 && !state.updated)
        node("shop-product-${focus.id}").assertIsDisplayed()
        check(position() == before)
        compose.runOnIdle { model.stop() }
    }

    @Test
    fun globalDraftReverseScrollAndRevocationDuringAppend() {
        show(fixture, Clock.fixed(fixture.now, ZoneOffset.UTC))
        val saved = rememberFavorite(state.products.first())
        node("shop-catalog").performScrollToIndex(0)
        node("shop-filters").performScrollTo().performClick()
        waitFor { it.facets?.total == 500 }
        for (brand in fixture.brands) node("shop-filter-BRAND-${brand.key}").performScrollTo().performClick()
        for (type in listOf("toric", "multifocal")) node("shop-filter-TYPE-$type").performScrollTo().performClick()
        waitFor { it.draft?.brands?.size == 2 && it.draft?.types?.size == 2 && !it.counting }
        check(state.facets?.total == 500)
        node("shop-apply").performScrollTo().performClick()
        waitFor { it.draft == null && it.filters.active && it.products.size == 25 }
        repeat(6) { page ->
            nextPage()
            waitFor { it.offset + it.products.size >= (page + 2) * 25 }
            check(state.products.size <= 125)
        }
        check(state.offset > 0)
        val row = state.products[state.products.size - 15]
        node("shop-catalog").performScrollToIndex(state.products.indexOf(row) + 1)
        node("shop-product-${row.id}").assertIsDisplayed()
        val oldPrice = checkNotNull(row.options.first().best).amountCents
        compose.runOnIdle {
            fixture.revision = "b".repeat(64)
            fixture.discount = 100
            model.refresh()
        }
        waitFor { it.context?.revision == fixture.revision && !it.busy }
        check(state.product(row.id)?.options?.first()?.best?.amountCents == oldPrice - 100)
        node("shop-product-${row.id}").assertIsDisplayed()
        while (state.offset > 0) {
            val before = state.offset
            node("shop-catalog").performScrollToIndex(0)
            compose.runOnIdle { model.visible(state.products.first().id, 0, state.products.first().id, true) }
            waitFor { it.offset < before }
        }
        node("shop-catalog").performScrollToIndex(1)
        node("shop-row-0").assertIsDisplayed()
        checkLocal(saved)
        compose.runOnIdle { fixture.interrupted = true }
        nextPage()
        waitFor { it.pageFailure?.reason == StoreError.NETWORK }
        check(state.products.isNotEmpty())
        compose.runOnIdle {
            fixture.interrupted = false
            fixture.pending = CompletableDeferred()
            model.retryPage()
        }
        compose.waitUntil(5_000) { fixture.blocked }
        compose.runOnIdle {
            fixture.revoke = true
            fixture.pending?.complete(Unit)
        }
        waitFor { it.failure?.reason == StoreError.UNAUTHORIZED }
        check(state.products.isEmpty() && state.targeted.isEmpty() && state.offers.isEmpty())
        checkLocal(saved)
        Log.i("ShopPaging", "fixture global=500 brands=2 types=2 window=5 reverse=true price=true interrupted=true withdrawn=true")
    }
}
