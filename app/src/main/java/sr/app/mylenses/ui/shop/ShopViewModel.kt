package sr.app.mylenses.ui.shop

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import sr.app.mylenses.utils.data.store.ClickSource
import sr.app.mylenses.utils.data.store.StoreError
import sr.app.mylenses.utils.data.store.StoreOffer
import sr.app.mylenses.utils.data.store.StoreResult
import sr.app.mylenses.utils.data.store.StoreSearch
import sr.app.mylenses.utils.data.store.StoreValidation
import java.time.Clock

private enum class Action { OPEN, RENEW, COMPARE, PAGE, PREVIEW, FAVORITES }

internal class ShopViewModel(
    private val source: ShopSource,
    private val clock: Clock = Clock.systemUTC(),
    private val elapsedMillis: () -> Long = SystemClock::elapsedRealtime
) : ViewModel() {
    private val state = MutableStateFlow(ShopState(opening = true))
    val uiState = state.asStateFlow()
    private var active = false
    private var reading: Job? = null
    private var expiry: Job? = null
    private var renewal: Job? = null
    private var waiting: Job? = null
    private var deadline = 0L
    private var blockedUntil = 0L
    private var cooldown: StoreResult.Failure? = null
    private var returnToSeller: Comparison? = null
    private var catalogView = Any()
    private var index = CatalogIndex()
    private var point: CatalogPoint? = null
    private var visibleIds = emptyList<String>()
    private var attemptedOffset: Int? = null
    private var restoreToken = 0L
    private var pendingSearch = false
    @Volatile private var generation = 0L

    private fun displayTimeLeft(shown: ShopState = state.value): Long {
        val context = shown.context ?: return 0L
        if (!active || !source.enabled) return 0L
        return context.displayMillis(clock, elapsedMillis(), deadline)
    }

    private fun current() = displayTimeLeft() > 0L

    // The IO worker may already have cleared state.value before a denial reaches Main.
    private fun expiredView(shown: ShopState) = shown.context != null && displayTimeLeft(shown) <= 0L

    private fun blocked() = cooldown != null && elapsedMillis() < blockedUntil

    private fun empty(shown: ShopState = state.value) = ShopState(
        query = shown.query, invalidQuery = shown.invalidQuery, filters = shown.filters, savedOnly = shown.savedOnly
    )

    private fun cancelReading() {
        generation++
        reading?.cancel()
        reading = null
        pendingSearch = false
    }

    private fun retire(next: ShopState) {
        expiry?.cancel()
        renewal?.cancel()
        deadline = 0L
        index = CatalogIndex()
        state.value = next
    }

    fun start() {
        if (active) return
        active = true
        load(returnToSeller)
    }

    fun stop() {
        active = false
        cancelReading()
        val local = empty().copy(opening = true)
        retire(if (local.invalidQuery) local.copy(query = "", invalidQuery = false) else local)
    }

    fun refresh() {
        if (state.value.busy || state.value.renewing) return
        load(null)
    }

    private fun load(
        selection: Comparison?,
        renew: Boolean = false,
        debounce: Boolean = false,
        restart: StoreValidation? = null
    ) {
        if (!active) return
        val shown = state.value
        if (blocked()) {
            if (shown.context == null) state.value = empty().copy(failure = cooldown)
            return
        }
        if (shown.invalidQuery && !shown.savedOnly) return
        returnToSeller = null
        if (renew) {
            if (!current()) return
            val renewing = shown.idle().copy(
                renewing = true, busy = selection != null && shown.busy,
                counting = shown.draft != null, countedDraft = null
            )
            if (!state.compareAndSet(shown, renewing)) return
        } else {
            catalogView = Any()
            retire(empty().copy(opening = shown.opening || shown.paused, busy = true))
        }
        runRead(if (renew) Action.RENEW else Action.OPEN, selection, restart, debounce) { reader ->
            catalog(reader, selection)
        }
    }

    private suspend fun catalog(reader: ShopRead, selection: Comparison?): ShopSnapshot {
        val shown = state.value
        if (shown.savedOnly) return reader.load(selection, saved = visibleIds)
        val search = shown.filters.search(shown.query)
        val requested = point
        val initial = reader.load(selection, search, requested)
        if (!shown.renewing || selection != null || point?.id == requested?.id) return initial
        return reader.followViewport(initial, search, requested) {
            if (expiredView(shown)) throw ReadFailure(StoreError.EXPIRED)
            point
        }
    }

    // One foreground operation. A new command supersedes previous IO, including a non-cooperative source.
    private fun runRead(
        action: Action,
        selection: Comparison? = null,
        restart: StoreValidation? = null,
        debounce: Boolean = false,
        fetch: suspend (ShopRead) -> ShopSnapshot
    ) {
        cancelReading()
        val requestId = generation
        val shown = state.value
        val supplement = action == Action.PAGE || action == Action.PREVIEW || action == Action.FAVORITES
        val validation = restart ?: StoreValidation(retainOnNetwork = supplement) {
            // A draft may be edited or dismissed while this renewal is in flight.
            val latest = state.value
            if (generation == requestId && latest.context != null) {
                state.compareAndSet(latest, empty(latest).copy(busy = true))
            }
        }
        val fresh = action == Action.OPEN || action == Action.RENEW
        val prior = if (fresh) null else ShopSnapshot(shown, deadline)
        pendingSearch = debounce && action == Action.OPEN
        reading = viewModelScope.launch(validation) {
            if (debounce) delay(300)
            if (generation != requestId) return@launch
            pendingSearch = false
            val reader = ShopRead(source, clock, elapsedMillis, prior, shown.context?.revision?.takeIf { fresh })
            try {
                val result = fetch(reader)
                if (generation != requestId || !active) return@launch
                if (expiredView(shown)) throw ReadFailure(StoreError.EXPIRED)
                if (fresh) {
                    index = CatalogIndex()
                    catalogView = Any()
                }
                if (fresh || action == Action.PAGE) index.remember(result.state.offset, result.state.products)
                val updated = if (fresh) restore(result.state.copy(
                    filters = shown.filters, query = shown.query, invalidQuery = shown.invalidQuery,
                    savedOnly = shown.savedOnly, draft = state.value.draft
                )) else result.state
                if (!display(result.copy(state = updated))) return@launch
                if (fresh && updated.draft != null) count(updated.draft, debounce = false)
            } catch (closed: ClosedMarket) {
                if (generation == requestId) retire(empty().copy(status = closed.status))
            } catch (error: ReadFailure) {
                if (generation != requestId || !active) return@launch
                val failure = error.failure
                if (failure.reason == StoreError.CATALOG_CHANGED &&
                    restart == null && source.enabled && !expiredView(shown)
                ) {
                    shown.context?.revision?.let { revision ->
                        retire(empty().copy(busy = true))
                        source.discardRevision(revision)
                    }
                    if (generation == requestId) load(selection, restart = validation)
                } else {
                    handleFailure(action, failure)
                }
            } catch (_: IllegalArgumentException) {
                if (generation == requestId) fail(StoreResult.Failure(StoreError.INVALID_RESPONSE))
            }
        }
    }

    private fun restore(shown: ShopState): ShopState {
        val previous = point
        val found = shown.products.indexOfFirst { it.id == previous?.id }
        val relative = if (found >= 0) found else ((previous?.index ?: 0) - shown.offset)
            .coerceIn(0, shown.products.lastIndex.coerceAtLeast(0))
        val row = shown.offset + relative
        val scroll = previous?.scroll ?: 0
        if (!shown.savedOnly && previous != null) {
            point = shown.products.getOrNull(relative)?.let { CatalogPoint(it.id, row, scroll) }
        }
        val target = CatalogRestore(++restoreToken, row, scroll, previous == null || (row == 0 && scroll < 0))
        return shown.copy(restore = target, updated = previous != null && found < 0 && !shown.savedOnly)
    }

    fun visible(firstId: String, scroll: Int, lastId: String, scrolled: Boolean) {
        val shown = state.value
        if (!current() || shown.savedOnly || shown.comparison != null) return
        val first = shown.products.indexOfFirst { it.id == firstId }
        val last = shown.products.indexOfLast { it.id == lastId }
        if (first < 0 || last < first) return
        val previous = point
        val position = CatalogPoint(firstId, shown.offset + first, scroll)
        point = position
        if (shown.busy || shown.adding || shown.renewing || shown.pageFailure != null ||
            shown.draft != null || shown.dismissedLimit != null) return
        val bottom = shown.offset + shown.products.size
        val more = bottom < shown.total && shown.products.lastIndex - last <= PREFETCH_ROWS
        val back = shown.offset > 0 && first <= PREFETCH_ROWS
        // At an anchor next to the page boundary the viewport may need one more page to fill.
        val nearEnd = shown.restore?.index?.let { it >= bottom - PREFETCH_ROWS } == true
        if (!scrolled && !(nearEnd && more)) return
        val towardsStart = previous != null && position.index < previous.index
        when {
            back && (towardsStart || !more) -> addPage(shown.offset - PAGE_SIZE)
            more -> addPage(bottom)
        }
    }

    private fun addPage(offset: Int) {
        val shown = state.value
        if (!current() || blocked() || shown.adding || shown.savedOnly || shown.comparison != null) return
        attemptedOffset = offset
        if (!state.compareAndSet(shown, shown.copy(loadingPageOffset = offset, pageFailure = null))) return
        runRead(Action.PAGE) { it.more(shown.filters.search(shown.query), offset) }
    }

    fun retryPage() {
        if (state.value.pageFailure != null) attemptedOffset?.let(::addPage)
    }

    fun query(text: String) {
        val shown = state.value
        if (!active || shown.savedOnly || shown.query == text) return
        val valid = StoreSearch.validQuery(text)
        val same = text.isBlank() && shown.query.isBlank() && !shown.invalidQuery
        if (valid && same) return
        changeCriteria(text, shown.filters, debounce = valid && text.isNotBlank())
    }

    fun submit() {
        if (pendingSearch && !state.value.invalidQuery) load(null)
    }

    private fun changeCriteria(text: String, filters: CatalogSelection, debounce: Boolean = false) {
        cancelReading()
        point = null
        attemptedOffset = null
        val valid = StoreSearch.validQuery(text)
        retire(ShopState(query = text, filters = filters, invalidQuery = !valid, busy = valid))
        if (valid) load(null, debounce = debounce)
    }

    fun editFilters() {
        val shown = state.value
        if (!current() || blocked() || shown.savedOnly || shown.draft != null || shown.busy) return
        count(shown.filters, debounce = false)
    }

    fun preview(value: CatalogSelection) {
        val shown = state.value
        if (!current() || blocked() || shown.draft == null) return
        if (value == shown.draft && shown.filterFailure == null) return
        count(value, debounce = value != shown.draft)
    }

    private fun count(value: CatalogSelection, debounce: Boolean) {
        val shown = state.value
        // A renewal already owns the foreground read. Count the latest draft on its new snapshot.
        val pending = shown.idle().copy(draft = value, counting = true, countedDraft = null,
            filterFailure = null, renewing = shown.renewing)
        if (!state.compareAndSet(shown, pending) || shown.renewing) return
        runRead(Action.PREVIEW, debounce = debounce) { it.preview(value.search(shown.query)) }
    }

    fun cancelFilters() {
        val shown = state.value
        if (shown.draft == null) return
        val closed = shown.copy(draft = null, counting = false, countedDraft = null,
            filterFailure = shown.filterLimit)
        if (!state.compareAndSet(shown, closed)) return
        if (shown.counting && !shown.renewing) cancelReading()
    }

    fun applyFilters() {
        val shown = state.value
        val draft = shown.draft ?: return
        if (shown.draftTotal == null || !current() || blocked()) return
        if (draft == shown.filters) cancelFilters() else changeCriteria(shown.query, draft)
    }

    fun resetFilters() {
        val shown = state.value
        if (shown.filters.active) changeCriteria(shown.query, CatalogSelection()) else cancelFilters()
    }

    fun favorites(enabled: Boolean) {
        val shown = state.value
        if (!active || shown.savedOnly == enabled) return
        val tab = shown.idle().copy(
            savedOnly = enabled, comparison = null, offers = emptyList(), draft = null, countedDraft = null,
            filterFailure = shown.filterLimit, targeted = emptyList(), missingIds = emptySet(),
            favoriteFailure = cooldown?.takeIf { enabled && blocked() && shown.context != null && shown.filterLimit == null }
        )
        if (!state.compareAndSet(shown, tab)) return
        cancelReading()
        visibleIds = emptyList()
        // The interrupted read owned the only renewal for this window. Revalidate
        // the new tab while the independent expiry still protects the old prices.
        if (shown.renewing && current()) {
            load(null, renew = true)
        } else if (enabled) {
            if (shown.context == null && shown.failure == null && shown.status == null) load(null)
        } else if (shown.products.isNotEmpty() && current()) {
            state.value = restore(tab)
        } else if (shown.failure == null && shown.status == null) {
            load(null)
        }
    }

    fun visibleFavorites(ids: List<String>) {
        val shown = state.value
        if (!active || !shown.savedOnly || shown.comparison != null) return
        val requested = ids.distinct()
        if (requested == visibleIds && (shown.favoriteLoading || shown.favoriteFailure != null)) return
        visibleIds = requested
        if (!current() || blocked() || shown.busy || shown.renewing || shown.dismissedLimit != null) return
        if (requested.all { it in shown.missingIds || shown.product(it) != null }) {
            val resolved = shown.copy(
                favoriteLoading = false, favoriteFailure = null,
                targeted = shown.targeted.filter { it.id in requested },
                missingIds = shown.missingIds.intersect(requested.toSet())
            )
            if (state.compareAndSet(shown, resolved) && shown.favoriteLoading) cancelReading()
            return
        }
        requestFavorites()
    }

    private fun requestFavorites() {
        if (!current() || blocked() || !state.value.savedOnly || visibleIds.isEmpty()) return
        val targets = visibleIds
        val shown = state.value
        if (!state.compareAndSet(shown, shown.copy(favoriteLoading = true, favoriteFailure = null))) return
        runRead(Action.FAVORITES) { it.favorites(targets) }
    }

    fun retryFavorites() {
        if (state.value.favoriteFailure != null) requestFavorites()
    }

    fun compare(selection: Comparison) {
        if (!current() || blocked()) return
        val shown = state.value
        val open = shown.comparison
        if (open != null && (open.id != selection.id || open.format == selection.format)) return
        val product = shown.product(selection.id)
        val selected = if (product == null) {
            // The tapped row can have left the window while the gesture was in progress.
            if (selection.id !in index || selection.id in shown.missingIds) return
            selection
        } else {
            val option = product.options.singleOrNull { it.format == selection.format } ?: return
            product.select(option)
        }
        val pending = shown.idle().copy(busy = true, comparison = selected, offers = emptyList())
        if (!state.compareAndSet(shown, pending)) return
        returnToSeller = null
        // Detail alone cannot renew the catalog underneath the comparison.
        if (shown.renewing) load(selected, renew = true)
        else runRead(Action.COMPARE, selected) { it.load(selected) }
    }

    fun sellerUrl(offer: StoreOffer): String? {
        val shown = state.value
        val selection = shown.comparison ?: return null
        if (!source.live || blocked() || !current() || shown.busy || offer !in shown.offers) return null
        if (selection.id != offer.variantId || selection.format.formatId != offer.formatId ||
            selection.format.pack != offer.pack || selection.format.boxes != offer.boxes
        ) return null
        if (clock.instant() >= offer.deadline) return null
        return offer.productUrl()?.takeIf { shown === state.value }
    }

    // A tap authorizes one handoff for this exact comparison. A reload may never replay it.
    fun openSeller(offer: StoreOffer, open: (String) -> Boolean) {
        val shown = state.value
        val context = shown.context ?: return
        if (reading?.isActive == true || sellerUrl(offer) == null || shown !== state.value) return
        cancelReading()
        val requestId = generation
        val snapshot = ShopSnapshot(shown, deadline)
        val validation = StoreValidation {
            if (requestId == generation) state.compareAndSet(shown, empty(shown).copy(busy = true))
        }
        reading = viewModelScope.launch(validation) {
            val checked = try {
                ShopRead(source, clock, elapsedMillis, snapshot).checkSeller()
            } catch (closed: ClosedMarket) {
                if (requestId == generation) retire(empty().copy(status = closed.status))
                return@launch
            } catch (error: ReadFailure) {
                if (requestId != generation) return@launch
                if (error.failure.reason == StoreError.CATALOG_CHANGED && source.enabled && !expiredView(shown)) {
                    load(shown.comparison, restart = validation)
                } else {
                    fail(error.failure)
                }
                return@launch
            }
            if (requestId != generation || shown !== state.value) return@launch
            if (checked.deadline < deadline || checked.state.context != context) display(checked)
            val url = sellerUrl(offer) ?: return@launch
            val openedView = catalogView
            if (!open(url)) return@launch
            returnToSeller = shown.comparison
            source.clicks?.opened(offer.shopId, ClickSource.CATALOG, context.revision) {
                rejectIncompatibleClick(openedView, context.revision)
            }
        }
    }

    private fun rejectIncompatibleClick(openedView: Any, revision: String) {
        viewModelScope.launch {
            // An earlier handoff may return after a fresh load, even at the same revision.
            if (catalogView !== openedView) return@launch
            returnToSeller = null
            if (active && state.value.context?.revision == revision) {
                fail(StoreResult.Failure(StoreError.INVALID_RESPONSE))
            }
            source.discardRevision(revision)
        }
    }

    fun dismiss() {
        returnToSeller = null
        val shown = state.value
        if (shown.comparison == null) return
        val catalog = shown.idle().copy(comparison = null, offers = emptyList(),
            targeted = if (shown.savedOnly) shown.targeted else emptyList())
        if (!state.compareAndSet(shown, catalog)) return
        cancelReading()
        if (shown.renewing) load(null, renew = true) else scheduleRenewal()
    }

    private fun display(snapshot: ShopSnapshot): Boolean {
        val context = checkNotNull(snapshot.state.context)
        if (context.displayMillis(clock, elapsedMillis(), snapshot.deadline) <= 0L) {
            fail(StoreResult.Failure(StoreError.EXPIRED))
            return false
        }
        deadline = snapshot.deadline
        state.value = snapshot.state
        expiry?.cancel()
        expiry = viewModelScope.launch {
            while (true) {
                val left = displayTimeLeft()
                if (left <= 0L) break
                delay(minOf(left, 1_000L))
            }
            val shown = state.value
            if (shown.context == null || !active) return@launch
            val interruption = shown.pageFailure ?: shown.filterFailure ?: shown.favoriteFailure
            when {
                !source.enabled -> fail(StoreResult.Failure(StoreError.ANDROID_UNAVAILABLE))
                blocked() -> fail(checkNotNull(cooldown))
                interruption != null -> fail(interruption)
                source.live || reading?.isActive == true -> fail(StoreResult.Failure(StoreError.EXPIRED))
                else -> load(shown.comparison)
            }
        }
        scheduleRenewal()
        return true
    }

    private fun scheduleRenewal() {
        renewal?.cancel()
        val remaining = deadline - elapsedMillis()
        if (!source.live || remaining <= 10_000L || blocked()) return
        renewal = viewModelScope.launch {
            delay(remaining - 10_000L)
            if (current() && !blocked()) load(state.value.comparison, renew = true)
        }
    }

    private fun handleFailure(action: Action, failure: StoreResult.Failure) {
        val shown = state.value.idle()
        if (current() && failure.reason in setOf(StoreError.NETWORK, StoreError.RATE_LIMITED)) {
            val partial = when (action) {
                Action.PAGE -> shown.copy(pageFailure = failure)
                Action.FAVORITES -> shown.copy(favoriteFailure = failure)
                Action.PREVIEW -> shown.copy(filterFailure = failure)
                else -> null
            }
            if (partial != null) {
                state.value = partial
                if (failure.reason == StoreError.RATE_LIMITED) renewal?.cancel()
                waitForRetry(failure)
                return
            }
        }
        fail(failure)
    }

    private fun fail(failure: StoreResult.Failure) {
        returnToSeller = null
        cancelReading()
        retire(empty().copy(failure = failure))
        waitForRetry(failure)
    }

    private fun waitForRetry(failure: StoreResult.Failure) {
        val seconds = failure.retryAfterSeconds ?: return
        if (blocked()) return
        cooldown = failure
        blockedUntil = elapsedMillis() + seconds.coerceIn(0L, Int.MAX_VALUE.toLong()) * 1_000L
        waiting?.cancel()
        waiting = viewModelScope.launch {
            delay((blockedUntil - elapsedMillis()).coerceAtLeast(0L))
            cooldown = null
            val shown = state.value
            fun ready(error: StoreResult.Failure?) = error?.copy(retryAfterSeconds = null)
            state.value = shown.copy(
                failure = ready(shown.failure), pageFailure = ready(shown.pageFailure),
                favoriteFailure = ready(shown.favoriteFailure), filterFailure = ready(shown.filterFailure)
            )
        }
    }
}
