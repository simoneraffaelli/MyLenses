package sr.app.mylenses.ui.shop

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import sr.app.mylenses.utils.data.store.ClickSource
import sr.app.mylenses.utils.data.store.MarketStatus
import sr.app.mylenses.utils.data.store.StoreContext
import sr.app.mylenses.utils.data.store.StoreDeal
import sr.app.mylenses.utils.data.store.StoreError
import sr.app.mylenses.utils.data.store.StoreFormat
import sr.app.mylenses.utils.data.store.StoreOffer
import sr.app.mylenses.utils.data.store.StorePage
import sr.app.mylenses.utils.data.store.StoreProduct
import sr.app.mylenses.utils.data.store.StoreRequest
import sr.app.mylenses.utils.data.store.StoreResult
import java.time.Clock
import java.time.Duration

internal enum class ShopTab { DEALS, CATALOG }

// Filter only the pages already in memory. Never send or persist the user's free text.
internal fun filterProducts(products: List<StoreProduct>, query: String) =
    products.matching(query) { it.brand + " " + it.name }

internal fun filterDeals(deals: List<StoreDeal>, query: String) =
    deals.matching(query) { it.brand + " " + it.name }

private inline fun <T> List<T>.matching(query: String, label: (T) -> String): List<T> {
    if (query.isBlank()) return this
    val terms = query.trim().split(Regex("\\s+"))
    return filter { item ->
        val text = label(item)
        terms.all { text.contains(it, ignoreCase = true) }
    }
}

internal data class Comparison(val id: String, val name: String, val format: StoreFormat)

internal data class ShopState(
    val entered: Boolean = false,
    val tab: ShopTab = ShopTab.DEALS,
    val busy: Boolean = false,
    val status: MarketStatus? = null,
    val failure: StoreResult.Failure? = null,
    val context: StoreContext? = null,
    val deals: List<StoreDeal> = emptyList(),
    val products: List<StoreProduct> = emptyList(),
    val moreDeals: StoreRequest<StorePage<StoreDeal>>? = null,
    val moreProducts: StoreRequest<StorePage<StoreProduct>>? = null,
    val comparison: Comparison? = null,
    val offers: List<StoreOffer> = emptyList()
)

internal class ShopViewModel(
    private val source: ShopSource,
    private val saved: SavedStateHandle,
    private val clock: Clock = Clock.systemUTC()
) : ViewModel() {
    private val state = MutableStateFlow(ShopState(
        entered = saved.get<Boolean>("italy") == true,
        tab = if (saved.get<Boolean>("catalog") == true) ShopTab.CATALOG else ShopTab.DEALS
    ))
    val uiState = state.asStateFlow()
    val clicks get() = if (source.mode == "live") source.clicks else null
    private var active = false
    private var reading: Job? = null
    private var expiry: Job? = null
    private var returnToSeller: Comparison? = null

    fun start() {
        active = true
        val resume = returnToSeller
        returnToSeller = null
        if (state.value.entered) loadList(resume)
    }

    fun stop() {
        active = false
        cancel()
        state.value = ShopState(entered = state.value.entered, tab = state.value.tab)
    }

    fun enter() {
        saved["italy"] = true
        state.value = ShopState(entered = true)
        refresh()
    }

    fun leave() {
        cancel()
        returnToSeller = null
        saved["italy"] = false
        saved["catalog"] = false
        state.value = ShopState()
    }

    fun select(tab: ShopTab) {
        if (tab == state.value.tab || !state.value.entered) return
        saved["catalog"] = tab == ShopTab.CATALOG
        state.value = ShopState(entered = true, tab = tab)
        refresh()
    }

    fun refresh() = loadList(null)

    private fun loadList(resume: Comparison?) {
        if (!active || !state.value.entered) return
        returnToSeller = null
        cancel()
        val tab = state.value.tab
        state.value = ShopState(entered = true, tab = tab, busy = true)
        reading = viewModelScope.launch {
            val markets = accept(source.markets())?.data ?: return@launch
            val market = markets.items.singleOrNull { it.market == SHOP_MARKET }
            if (market?.status != MarketStatus.READY) {
                unavailable(market?.status ?: MarketStatus.UNSUPPORTED)
            } else if (market.currency != "EUR") {
                fail(StoreResult.Failure(StoreError.INVALID_RESPONSE))
            } else if (tab == ShopTab.DEALS) {
                deals(StoreRequest.deals(SHOP_MARKET, limit = 100))
            } else {
                products(StoreRequest.products(SHOP_MARKET, limit = 100))
            }
            // Return from the browser only to a comparison still present in the refreshed list.
            if (resume != null && state.value.contains(resume)) compare(resume)
        }
    }

    fun more() {
        val current = state.value
        if (!active || current.busy || current.comparison != null) return
        if (current.moreProducts == null && current.moreDeals == null) return
        state.value = current.copy(busy = true)
        reading = viewModelScope.launch {
            current.moreProducts?.let { products(it) }
            current.moreDeals?.let { deals(it) }
        }
    }

    private suspend fun deals(request: StoreRequest<StorePage<StoreDeal>>) {
        val result = accept(source.deals(request)) ?: return
        val before = if (result.restarted) emptyList() else state.value.deals
        display(state.value.copy(context = result.context, deals = before + result.data.items,
            moreDeals = result.next, busy = false))
    }

    private suspend fun products(request: StoreRequest<StorePage<StoreProduct>>) {
        val result = accept(source.products(request)) ?: return
        val before = if (result.restarted) emptyList() else state.value.products
        display(state.value.copy(context = result.context, products = before + result.data.items,
            moreProducts = result.next, busy = false))
    }

    fun compare(selection: Comparison) {
        val current = state.value
        val revision = current.context?.revision ?: return
        if (!active || current.busy || current.comparison != null) return
        val request = StoreRequest.offers(SHOP_MARKET, selection.id, selection.format, limit = 100, revision = revision)
        state.value = current.copy(busy = true, comparison = selection)
        reading = viewModelScope.launch {
            val result = accept(source.offers(request)) ?: return@launch
            if (result.restarted || result.context?.revision != revision) {
                // A fresh comparison cannot be placed on top of a stale list.
                refresh()
                return@launch
            }
            display(state.value.copy(busy = false, offers = result.data.items, context = result.context))
        }
    }

    private fun ShopState.contains(selection: Comparison): Boolean {
        val (id, _, format) = selection
        return deals.any {
            it.productId == id && it.offer.pack == format.pack && it.offer.boxes == format.boxes
        } || products.any { product ->
            product.id == id && product.options.any { it.pack == format.pack && it.boxes == format.boxes }
        }
    }

    fun sellerUrl(offer: StoreOffer): String? {
        val current = state.value
        if (!active || current.busy || current.comparison == null || offer !in current.offers) return null
        val context = current.context ?: return null
        if (context.mode != "live" || context.expiresAt?.isAfter(clock.instant()) != true) return null
        return offer.productUrl()
    }

    fun sellerOpened(offer: StoreOffer) {
        if (sellerUrl(offer) == null) return
        returnToSeller = state.value.comparison
        val origin = if (state.value.tab == ShopTab.DEALS) ClickSource.DEALS else ClickSource.CATALOG
        clicks?.opened(offer.shopId, origin)
    }

    fun dismiss() {
        returnToSeller = null
        if (state.value.comparison == null) return
        reading?.cancel()
        state.value = state.value.copy(comparison = null, offers = emptyList(), busy = false)
    }

    private suspend fun <T> accept(result: StoreResult<T>): StoreResult.Loaded<T>? {
        currentCoroutineContext().ensureActive()
        when (result) {
            is StoreResult.Loaded -> return result
            is StoreResult.Inactive -> unavailable(result.context.status)
            is StoreResult.Failure -> fail(result)
        }
        return null
    }

    private fun display(value: ShopState) {
        val context = value.context
        val deadline = context?.expiresAt
        if (deadline == null || context.market != SHOP_MARKET || context.currency != "EUR" ||
            context.mode != source.mode || context.publishable
        ) {
            fail(StoreResult.Failure(StoreError.INVALID_RESPONSE))
            return
        }
        val remaining = Duration.between(clock.instant(), deadline)
        if (remaining.isNegative || remaining.isZero) {
            fail(StoreResult.Failure(StoreError.EXPIRED))
            return
        }
        state.value = value
        expiry?.cancel()
        expiry = viewModelScope.launch {
            delay(remaining.coerceAtMost(Duration.ofDays(1)).toMillis().coerceAtLeast(1))
            refresh()
        }
    }

    private fun unavailable(status: MarketStatus) {
        expiry?.cancel()
        state.value = ShopState(entered = true, tab = state.value.tab, status = status)
    }

    private fun fail(failure: StoreResult.Failure) {
        expiry?.cancel()
        state.value = ShopState(entered = true, tab = state.value.tab, failure = failure)
        val wait = failure.retryAfterSeconds ?: return
        expiry = viewModelScope.launch {
            delay(wait.coerceAtMost(Int.MAX_VALUE.toLong()) * 1000)
            state.value = state.value.copy(failure = failure.copy(retryAfterSeconds = null))
        }
    }

    private fun cancel() {
        reading?.cancel()
        expiry?.cancel()
    }
}
