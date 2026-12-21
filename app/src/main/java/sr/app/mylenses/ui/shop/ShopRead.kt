package sr.app.mylenses.ui.shop

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import sr.app.mylenses.utils.data.store.MAX_STORE_TTL_MS
import sr.app.mylenses.utils.data.store.MarketStatus
import sr.app.mylenses.utils.data.store.StoreContext
import sr.app.mylenses.utils.data.store.StoreError
import sr.app.mylenses.utils.data.store.StorePage
import sr.app.mylenses.utils.data.store.StoreProduct
import sr.app.mylenses.utils.data.store.StoreRequest
import sr.app.mylenses.utils.data.store.StoreResult
import sr.app.mylenses.utils.data.store.StoreValidation
import java.time.Clock
import java.time.Duration

internal class ReadFailure(val failure: StoreResult.Failure) : Exception() {
    constructor(reason: StoreError) : this(StoreResult.Failure(reason))
}

internal class ClosedMarket(val status: MarketStatus) : Exception()

internal data class ShopSnapshot(val state: ShopState, val deadline: Long)

// A single attempt owns every partial page and comparison. Its result is published all at once.
internal class ShopRead(
    private val source: ShopSource,
    private val clock: Clock,
    private val elapsed: () -> Long,
    private val previous: ShopSnapshot? = null,
    private val renewing: String? = null
) {
    private var context = previous?.state?.context
    private var deadline = previous?.deadline ?: Long.MAX_VALUE

    private fun checkAccess() {
        if (!source.enabled) throw ReadFailure(StoreError.ANDROID_UNAVAILABLE)
        if (elapsed() >= deadline || context?.expiresAt?.let { clock.instant() >= it } == true) {
            throw ReadFailure(StoreError.EXPIRED)
        }
    }

    private fun valid(condition: Boolean) {
        if (!condition) throw ReadFailure(StoreError.INVALID_RESPONSE)
    }

    private suspend fun <T> read(fetch: suspend () -> StoreResult<T>): StoreResult.Loaded<T> {
        checkAccess()
        val validation = currentCoroutineContext()[StoreValidation]
        val hadFreshCredentials = validation?.refreshed
        val start = elapsed()
        val response = fetch()
        currentCoroutineContext().ensureActive()
        // A successful retry of a detail or later page cannot authorize earlier prices.
        // Discarding earlier pages uses the same restart as a revision change.
        // On the initial markets request only the credential needs refreshing.
        if (response is StoreResult.Loaded && context != null &&
            hadFreshCredentials == false && validation.refreshed
        ) throw ReadFailure(StoreError.CATALOG_CHANGED)
        checkAccess()
        when (response) {
            is StoreResult.Failure -> throw ReadFailure(response)
            is StoreResult.Inactive -> throw ClosedMarket(response.context.status)
            is StoreResult.Loaded -> {
                val received = response.context
                valid(received.market == SHOP_MARKET && received.currency == "EUR" &&
                    received.mode == source.mode && received.publishable == source.live &&
                    received.revision.matches(StoreRequest.REVISION))
                if (received.status != MarketStatus.READY) throw ClosedMarket(received.status)
                val first = context
                if ((first != null && received.revision != first.revision) ||
                    (renewing != null && renewing != received.revision)
                ) {
                    throw ReadFailure(StoreError.CATALOG_CHANGED)
                }
                if (first == null || received.expiresAt < first.expiresAt) context = received
                if (source.live) {
                    valid(response.ttlMillis in 0..MAX_STORE_TTL_MS)
                    deadline = minOf(deadline, start + response.ttlMillis)
                }
                // Also pin the absolute expiry against a later backwards change of the device clock.
                val wall = Duration.between(clock.instant(), received.expiresAt)
                deadline = minOf(deadline, elapsed() + wall.coerceIn(Duration.ZERO, Duration.ofDays(1)).toMillis())
                checkAccess()
                return response
            }
        }
    }

    private suspend fun <T> pages(
        first: StoreRequest<StorePage<T>>,
        fetch: suspend (StoreRequest<StorePage<T>>) -> StoreResult<StorePage<T>>
    ): List<T> {
        var request = first
        var total: Int? = null
        val rows = mutableListOf<T>()
        while (true) {
            val result = read { fetch(request) }
            val page = result.data
            valid(page.offset == rows.size && (total == null || page.total == total) &&
                page.productId == first.key.productId && page.limit?.toString() == first.key.params["limit"])
            total = page.total
            rows.addAll(page.items)
            val next = result.next
            if (next == null) {
                valid(page.nextOffset == null && rows.size == total)
                return rows
            }
            valid(page.nextOffset == rows.size && next.key == first.next(rows.size, result.context.revision).key)
            request = next
        }
    }

    private suspend fun checkMarket(revision: String? = null) {
        val markets = read { source.markets(revision) }.data
        valid(markets.publishable == source.live)
        val market = markets.items.singleOrNull { it.market == SHOP_MARKET }
        if (market?.status != MarketStatus.READY) throw ClosedMarket(market?.status ?: MarketStatus.UNSUPPORTED)
        valid(market.currency == "EUR")
    }

    // Checking a link can shorten the visible lease. Only a complete read may extend it.
    suspend fun checkSeller(): ShopSnapshot {
        val shown = checkNotNull(previous).state
        checkMarket(checkNotNull(shown.context).revision)
        return ShopSnapshot(shown.copy(context = checkNotNull(context)), deadline)
    }

    private suspend fun catalog(): List<StoreProduct> {
        checkMarket()
        val rows = pages(StoreRequest.products(SHOP_MARKET, limit = 100), source::products)
        valid(rows.distinctBy { it.id }.size == rows.size)
        return rows
    }

    suspend fun load(selection: Comparison?): ShopSnapshot {
        val products = previous?.state?.products ?: catalog()
        val product = selection?.let { chosen -> products.singleOrNull { it.id == chosen.id } }
        val option = product?.options?.singleOrNull { it.format == selection.format }
        val state = if (product == null || option == null) {
            ShopState(products = products)
        } else {
            val revision = checkNotNull(context).revision
            val detail = read { source.detail(StoreRequest.product(SHOP_MARKET, product.id, revision)) }.data
            valid(detail.product == product.withoutPrices())
            val request = StoreRequest.offers(SHOP_MARKET, product.id, option.format, limit = 100, revision = revision)
            // The wire filter selects pack and boxes. Distinct format UUIDs can share those quantities.
            val matching = product.options.filter { it.pack == option.pack && it.boxes == option.boxes }
            val rows = pages(request, source::offers)
            valid(rows.all { quote ->
                quote.variantId == product.id && quote.pack == option.pack && quote.boxes == option.boxes &&
                    matching.any { it.formatId == quote.formatId }
            })
            val offers = rows.filter { it.formatId == option.formatId }
            valid(offers.isNotEmpty() && offers.distinctBy { it.shopId }.size == offers.size)
            val winner = offers.filter { it.comparable }.minWithOrNull(compareBy({ it.totalCents }, { it.shopId }))
            valid(winner?.copy(historyData = null) == option.best?.copy(historyData = null))
            ShopState(products = products, comparison = product.select(option), offers = offers)
        }
        checkAccess()
        return ShopSnapshot(state.copy(context = checkNotNull(context)), deadline)
    }
}
