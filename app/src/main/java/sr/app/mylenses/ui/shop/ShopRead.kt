package sr.app.mylenses.ui.shop

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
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
import sr.app.mylenses.utils.data.store.StoreSearch
import java.time.Clock
import java.time.Duration

internal class ReadFailure(val failure: StoreResult.Failure) : Exception() {
    constructor(reason: StoreError) : this(StoreResult.Failure(reason))
}

internal class ClosedMarket(val status: MarketStatus) : Exception()

internal data class ShopSnapshot(val state: ShopState, val deadline: Long)

// Reserve one expiry polling interval for dispatch, recomposition and drawing.
// Keep the original deadline for subsequent reads and the scheduled renewal.
private const val DRAW_MARGIN_MS = 1_000L

internal fun StoreContext.displayMillis(clock: Clock, elapsed: Long, deadline: Long): Long {
    val wall = Duration.between(clock.instant(), expiresAt).coerceIn(Duration.ZERO, Duration.ofDays(1))
    return minOf(deadline - elapsed, wall.toMillis()) - if (publishable) DRAW_MARGIN_MS else 0L
}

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
        val current = context ?: return
        if (current.displayMillis(clock, elapsed(), deadline) <= 0L) {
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
        // A refusal at the display boundary still imposes its own retry interval.
        if (response is StoreResult.Failure && response.reason == StoreError.RATE_LIMITED) throw ReadFailure(response)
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

    private suspend fun <T> offers(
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

    private fun snapshot(state: ShopState): ShopSnapshot {
        checkAccess()
        return ShopSnapshot(state.idle().copy(context = checkNotNull(context)), deadline)
    }

    private val revision get() = checkNotNull(context).revision

    private suspend fun products(request: StoreRequest<StorePage<StoreProduct>>): StorePage<StoreProduct> {
        val response = read { source.products(request) }
        val page = response.data
        valid(page.limit == PAGE_SIZE && page.productId == null && page.total <= 1_000_000)
        valid(page.items.all { it.id == it.variantId && it.brandKey != null } &&
            page.items.distinctBy { it.id }.size == page.count)
        val next = page.nextOffset
        valid(response.next?.key == next?.let { request.next(it, revision).key })
        return page
    }

    private suspend fun page(search: StoreSearch, offset: Int, anchor: String? = null): StorePage<StoreProduct> {
        val page = products(StoreRequest.catalog(SHOP_MARKET, search, revision, offset, anchor))
        valid(page.missingIds == null && page.offset % PAGE_SIZE == 0)
        val fallback = minOf(offset, (page.total - 1).coerceAtLeast(0) / PAGE_SIZE * PAGE_SIZE)
        valid(if (anchor == null) page.offset == offset
            else page.items.any { it.id == anchor } || page.offset == fallback)
        return page
    }

    // A renewal keeps the old list interactive. A late reply for the former
    // anchor cannot determine whether a different visible variant disappeared.
    suspend fun followViewport(
        initial: ShopSnapshot,
        search: StoreSearch,
        original: CatalogPoint?,
        visible: () -> CatalogPoint?
    ): ShopSnapshot {
        var window = initial.state
        var requested = original?.id
        while (true) {
            val current = visible() ?: return snapshot(window)
            if (current.id == requested || window.product(current.id) != null) return snapshot(window)
            if (current.id == original?.id || initial.state.product(current.id) != null) {
                // A later read may have shortened this same revision's lease.
                return snapshot(initial.state)
            }
            if (window !== initial.state) {
                // Coalesce further gestures while the first correction is in flight.
                delay(300)
                if (visible()?.id != current.id) continue
            }
            val fresh = page(search, current.offset, current.id)
            valid(fresh.total == initial.state.total)
            requested = current.id
            window = if (fresh.offset + fresh.count == initial.state.offset) {
                // A backward crossing to the last row needs the adjacent page to fill the viewport.
                initial.state.append(fresh)
            } else {
                ShopState(products = fresh.items, offset = fresh.offset, total = fresh.total)
            }
        }
    }

    suspend fun more(search: StoreSearch, offset: Int): ShopSnapshot {
        val shown = checkNotNull(previous).state
        return snapshot(shown.append(page(search, offset)))
    }

    suspend fun preview(search: StoreSearch): ShopSnapshot {
        val shown = checkNotNull(previous).state
        val response = read { source.filters(StoreRequest.filters(SHOP_MARKET, search, revision)) }
        valid(response.next == null && response.data.total >= 0)
        return snapshot(shown.copy(facets = response.data, countedDraft = shown.draft, filterFailure = null))
    }

    private suspend fun targeted(shown: ShopState, ids: List<String>): ShopState {
        val needed = ids.distinct()
        val rows = shown.targeted.filter { it.id in needed }.toMutableList()
        val absent = shown.missingIds.intersect(needed.toSet()).toMutableSet()
        val unresolved = needed.filter { it !in absent && shown.product(it) == null }
        for (batch in unresolved.chunked(PAGE_SIZE)) {
            val result = products(StoreRequest.batch(SHOP_MARKET, batch, revision))
            val found = result.items.map { it.id }
            valid(result.offset == 0 && result.total == result.count && result.nextOffset == null &&
                result.missingIds == batch.filterNot { it in found } && found == batch.filter { it in found })
            absent += batch.filterNot { it in found }
            rows += result.items
        }
        return shown.copy(targeted = rows, missingIds = absent, favoriteFailure = null)
    }

    suspend fun favorites(ids: List<String>) = snapshot(targeted(checkNotNull(previous).state, ids))

    suspend fun load(
        selection: Comparison?,
        search: StoreSearch = StoreSearch(),
        point: CatalogPoint? = null,
        saved: List<String>? = null
    ): ShopSnapshot {
        var catalog = previous?.state
        if (catalog == null) {
            checkMarket()
            catalog = if (saved == null) {
                val result = page(search, point?.offset ?: 0, point?.id)
                // Empty responses have no product carrying brand_key. Confirm the opted-in
                // schema and count before interpreting a zero as the result of this search.
                if (result.total == 0) {
                    val counts = read { source.filters(StoreRequest.filters(SHOP_MARKET, search, revision)) }
                    valid(counts.next == null && counts.data.total == 0)
                }
                ShopState(products = result.items, offset = result.offset, total = result.total)
            } else {
                targeted(ShopState(savedOnly = true), saved)
            }
        }
        if (selection != null && catalog.product(selection.id) == null && selection.id !in catalog.missingIds) {
            catalog = targeted(catalog, catalog.targeted.map { it.id } + selection.id)
        }
        val product = if (selection != null) catalog.product(selection.id) else null
        val option = product?.options?.singleOrNull { it.format == selection?.format }
        val state = if (product == null || option == null) {
            catalog.copy(comparison = null, offers = emptyList())
        } else {
            val revision = checkNotNull(context).revision
            val detail = read { source.detail(StoreRequest.product(SHOP_MARKET, product.id, revision)) }.data
            valid(detail.product == product.withoutPrices())
            val request = StoreRequest.offers(SHOP_MARKET, product.id, option.format, limit = 100, revision = revision)
            // The wire filter selects pack and boxes. Distinct format UUIDs can share those quantities.
            val matching = product.options.filter { it.pack == option.pack && it.boxes == option.boxes }
            val rows = offers(request, source::offers)
            valid(rows.all { quote ->
                quote.variantId == product.id && quote.pack == option.pack && quote.boxes == option.boxes &&
                    matching.any { it.formatId == quote.formatId }
            })
            val offers = rows.filter { it.formatId == option.formatId }
            valid(offers.isNotEmpty() && offers.distinctBy { it.shopId }.size == offers.size)
            val winner = offers.filter { it.comparable }.minWithOrNull(compareBy({ it.totalCents }, { it.shopId }))
            valid(winner?.copy(historyData = null) == option.best?.copy(historyData = null))
            catalog.copy(comparison = product.select(option), offers = offers)
        }
        return snapshot(state)
    }
}
