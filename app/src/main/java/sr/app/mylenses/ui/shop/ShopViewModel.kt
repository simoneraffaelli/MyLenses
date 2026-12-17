package sr.app.mylenses.ui.shop

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import sr.app.mylenses.utils.data.store.ClickSource
import sr.app.mylenses.utils.data.store.MarketStatus
import sr.app.mylenses.utils.data.store.StoreContext
import sr.app.mylenses.utils.data.store.StoreError
import sr.app.mylenses.utils.data.store.StoreFormat
import sr.app.mylenses.utils.data.store.StoreOffer
import sr.app.mylenses.utils.data.store.StorePage
import sr.app.mylenses.utils.data.store.StoreProduct
import sr.app.mylenses.utils.data.store.StoreRequest
import sr.app.mylenses.utils.data.store.StoreResult
import java.time.Clock
import java.time.Duration
import java.time.Instant

// Queries stay on this device. Every filter and favorite sees the same complete revision.
internal fun filterProducts(products: List<StoreProduct>, query: String): List<StoreProduct> {
    if (query.isBlank()) return products
    val terms = query.trim().split(Regex("\\s+"))
    return products.filter { item ->
        val text = item.brand + " " + item.line.orEmpty() + " " + item.name
        terms.all { text.contains(it, ignoreCase = true) }
    }
}

internal data class Comparison(val id: String, val name: String, val format: StoreFormat)

internal data class ShopState(
    val busy: Boolean = false,
    val status: MarketStatus? = null,
    val failure: StoreResult.Failure? = null,
    val context: StoreContext? = null,
    val products: List<StoreProduct> = emptyList(),
    val comparison: Comparison? = null,
    val offers: List<StoreOffer> = emptyList()
)

private data class Snapshot<T>(val context: StoreContext, val items: List<T>)
private data class PriceRevision(val context: StoreContext, val id: String, val deadline: Instant)

internal class ShopViewModel(
    private val source: ShopSource,
    private val clock: Clock = Clock.systemUTC(),
    private val elapsedMillis: () -> Long = SystemClock::elapsedRealtime
) : ViewModel() {
    private val state = MutableStateFlow(ShopState())
    val uiState = state.asStateFlow()
    private val clicks get() = if (source.live) source.clicks else null
    private var active = false
    private var reading: Job? = null
    private var expiry: Job? = null
    private var marketCheck: Job? = null
    private var marketDeadline = 0L
    private var returnToSeller: Comparison? = null

    fun start() {
        if (active) return
        active = true
        loadList(returnToSeller)
    }

    fun stop() {
        active = false
        cancel()
        state.value = ShopState()
    }

    fun refresh() = loadList(null)

    private fun loadList(resume: Comparison?) {
        if (!active) return
        returnToSeller = null
        cancel()
        state.value = ShopState(busy = true)
        reading = viewModelScope.launch {
            if (!checkMarket()) return@launch
            val request = StoreRequest.products(SHOP_MARKET, limit = 100)
            val catalog = pages(request, null, source::products) ?: return@launch
            if (catalog.items.distinctBy { it.id }.size != catalog.items.size) {
                fail(StoreResult.Failure(StoreError.INVALID_RESPONSE))
                return@launch
            }
            display(ShopState(context = catalog.context, products = catalog.items))
            if (resume != null) compare(resume)
        }
    }

    private suspend fun checkMarket(): Boolean {
        if (!source.enabled) {
            fail(StoreResult.Failure(StoreError.ANDROID_UNAVAILABLE))
            return false
        }
        val markets = accept(source.markets())?.data ?: return false
        val market = markets.items.singleOrNull { it.market == SHOP_MARKET }
        when {
            markets.publishable != source.live -> fail(StoreResult.Failure(StoreError.INVALID_RESPONSE))
            market?.status != MarketStatus.READY -> unavailable(market?.status ?: MarketStatus.UNSUPPORTED)
            market.currency != "EUR" -> fail(StoreResult.Failure(StoreError.INVALID_RESPONSE))
            state.value.context != null && !accessCurrent() -> fail(StoreResult.Failure(StoreError.NETWORK))
            else -> {
                if (source.live) marketDeadline = elapsedMillis() + 60_000L
                return true
            }
        }
        return false
    }

    private fun accessCurrent() = source.enabled && (!source.live || elapsedMillis() < marketDeadline)

    // Keep an independent deadline even if App Check or a serialized catalog read stalls.
    // Pagination, seller comparisons and dismissals must never extend the market validity.
    private fun watchMarket() {
        if (!source.live || marketCheck != null) return
        marketCheck = viewModelScope.launch {
            while (isActive) {
                val remaining = marketDeadline - elapsedMillis()
                val deadline = launch {
                    delay(remaining)
                    fail(StoreResult.Failure(StoreError.NETWORK))
                }
                delay(remaining - 10_000L)
                if (!checkMarket()) break
                deadline.cancel()
            }
        }
    }

    // Keep partial pages private. The repository can restart at offset zero after a 409.
    // Accept one such restart for the whole catalog, never one per page.
    private suspend fun <T> pages(
        first: StoreRequest<StorePage<T>>,
        catalog: PriceRevision?,
        fetch: suspend (StoreRequest<StorePage<T>>) -> StoreResult<StorePage<T>>
    ): Snapshot<T>? {
        var request = first
        var revision = catalog
        var total: Int? = null
        var restarted = false
        val rows = mutableListOf<T>()
        while (true) {
            val result = accept(fetch(request)) ?: return null
            val page = result.data
            val received = verify(result.context) ?: return null
            if (catalog != null && (result.restarted || received.id != catalog.id)) {
                // A new comparison cannot be shown over a stale catalog.
                refresh()
                return null
            }
            if (result.restarted && !restarted) {
                restarted = true
                revision = null
                total = null
                rows.clear()
            } else if (result.restarted || revision != null && received.id != revision.id) {
                fail(StoreResult.Failure(StoreError.CATALOG_CHANGED))
                return null
            }
            if (page.offset != rows.size || total != null && page.total != total ||
                page.productId != first.key.productId || page.limit.toString() != first.key.params["limit"]
            ) {
                fail(StoreResult.Failure(StoreError.INVALID_RESPONSE))
                return null
            }
            total = page.total
            rows.addAll(page.items)
            // A later page or a different format must never extend the life of earlier prices.
            if (revision == null || received.deadline < revision.deadline) revision = received
            val next = result.next
            if (next == null && rows.size == total) return Snapshot(revision.context, rows)
            if (next == null || page.nextOffset != rows.size ||
                next.key != first.next(rows.size, revision.id).key
            ) {
                fail(StoreResult.Failure(StoreError.INVALID_RESPONSE))
                return null
            }
            request = next
        }
    }

    fun compare(selection: Comparison) {
        val current = state.value
        if (!active || !accessCurrent() || current.context == null) return
        val catalog = verify(current.context) ?: return
        val open = current.comparison
        if (open != null && (open.id != selection.id || open.format == selection.format)) return
        val product = current.products.singleOrNull { it.id == selection.id } ?: return
        if (product.options.none { it.pack == selection.format.pack && it.boxes == selection.format.boxes }) return
        reading?.cancel()
        returnToSeller = null
        state.value = current.copy(busy = true, comparison = selection.copy(name = product.name), offers = emptyList())
        val request = StoreRequest.offers(SHOP_MARKET, selection.id, selection.format, limit = 100, revision = catalog.id)
        reading = viewModelScope.launch {
            val result = pages(request, catalog, source::offers) ?: return@launch
            if (result.items.any { it.pack != selection.format.pack || it.boxes != selection.format.boxes }) {
                fail(StoreResult.Failure(StoreError.INVALID_RESPONSE))
                return@launch
            }
            display(state.value.copy(busy = false, offers = result.items, context = result.context))
        }
    }

    fun sellerUrl(offer: StoreOffer): String? {
        val current = state.value
        if (!active || !accessCurrent() || current.busy || current.comparison == null || offer !in current.offers) {
            return null
        }
        val context = current.context ?: return null
        if (context.mode != "live" || context.expiresAt?.isAfter(clock.instant()) != true) return null
        return offer.productUrl()
    }

    fun sellerOpened(offer: StoreOffer) {
        if (sellerUrl(offer) == null) return
        returnToSeller = state.value.comparison
        clicks?.opened(offer.shopId, ClickSource.CATALOG)
    }

    fun dismiss() {
        returnToSeller = null
        if (state.value.comparison == null) return
        reading?.cancel()
        state.value = state.value.copy(comparison = null, offers = emptyList(), busy = false)
    }

    private suspend fun <T> accept(result: StoreResult<T>): StoreResult.Loaded<T>? {
        currentCoroutineContext().ensureActive()
        if (!source.enabled) {
            fail(StoreResult.Failure(StoreError.ANDROID_UNAVAILABLE))
            return null
        }
        when (result) {
            is StoreResult.Loaded -> return result
            is StoreResult.Inactive -> unavailable(result.context.status)
            is StoreResult.Failure -> fail(result)
        }
        return null
    }

    private fun verify(context: StoreContext?): PriceRevision? {
        val deadline = context?.expiresAt
        val revision = context?.revision
        if (deadline == null || context.market != SHOP_MARKET || context.currency != "EUR" ||
            context.mode != source.mode || context.publishable != source.live || context.status != MarketStatus.READY ||
            revision == null || !revision.matches(StoreRequest.REVISION)
        ) {
            fail(StoreResult.Failure(StoreError.INVALID_RESPONSE))
            return null
        }
        if (!accessCurrent()) {
            fail(StoreResult.Failure(StoreError.NETWORK))
            return null
        }
        if (!clock.instant().isBefore(deadline)) {
            fail(StoreResult.Failure(StoreError.EXPIRED))
            return null
        }
        return PriceRevision(context, revision, deadline)
    }

    private fun display(value: ShopState) {
        val validated = verify(value.context) ?: return
        val remaining = Duration.between(clock.instant(), validated.deadline)
        state.value = value
        watchMarket()
        expiry?.cancel()
        expiry = viewModelScope.launch {
            delay(remaining.coerceAtMost(Duration.ofDays(1)).toMillis().coerceAtLeast(1))
            refresh()
        }
    }

    private fun unavailable(status: MarketStatus) {
        cancel()
        returnToSeller = null
        state.value = ShopState(status = status)
    }

    private fun fail(failure: StoreResult.Failure) {
        cancel()
        returnToSeller = null
        state.value = ShopState(failure = failure)
        val wait = failure.retryAfterSeconds ?: return
        expiry = viewModelScope.launch {
            delay(wait.coerceAtMost(Int.MAX_VALUE.toLong()) * 1000)
            state.value = state.value.copy(failure = failure.copy(retryAfterSeconds = null))
        }
    }

    private fun cancel() {
        reading?.cancel()
        expiry?.cancel()
        marketCheck?.cancel()
        marketCheck = null
        marketDeadline = 0L
    }
}
