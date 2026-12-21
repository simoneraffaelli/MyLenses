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
import sr.app.mylenses.utils.data.store.MarketStatus
import sr.app.mylenses.utils.data.store.StoreContext
import sr.app.mylenses.utils.data.store.StoreError
import sr.app.mylenses.utils.data.store.StoreFormat
import sr.app.mylenses.utils.data.store.StoreOffer
import sr.app.mylenses.utils.data.store.StoreProduct
import sr.app.mylenses.utils.data.store.StoreResult
import sr.app.mylenses.utils.data.store.StoreValidation
import java.time.Clock
import java.time.Duration

// Queries stay on this device. Every filter and favorite sees the same complete revision.
internal fun filterProducts(products: List<StoreProduct>, query: String): List<StoreProduct> {
    if (query.isBlank()) return products
    val terms = query.trim().split(Regex("\\s+"))
    return products.filter { item ->
        val text = item.brand + " " + item.name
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

internal class ShopViewModel(
    private val source: ShopSource,
    private val clock: Clock = Clock.systemUTC(),
    private val elapsedMillis: () -> Long = SystemClock::elapsedRealtime
) : ViewModel() {
    private val state = MutableStateFlow(ShopState())
    val uiState = state.asStateFlow()
    private var active = false
    private var reading: Job? = null
    private var expiry: Job? = null
    private var renewal: Job? = null
    private var deadline = 0L
    private var returnToSeller: Comparison? = null

    fun start() {
        if (active) return
        active = true
        load(returnToSeller)
    }

    fun stop() {
        active = false
        clear(ShopState())
    }

    fun refresh() = load(null)

    private fun current(): Boolean {
        val context = state.value.context ?: return false
        return active && source.enabled && elapsedMillis() < deadline && clock.instant() < context.expiresAt
    }

    private fun load(selection: Comparison?, previous: ShopSnapshot? = null, renew: Boolean = false) {
        if (!active) return
        returnToSeller = null
        if (previous != null) {
            val pending = previous.state.copy(busy = true, comparison = selection, offers = emptyList())
            if (!state.compareAndSet(previous.state, pending)) return
        } else if (!renew) {
            clear(ShopState(busy = true))
        }
        val visible = state.value
        if (renew && visible.context == null) return
        reading?.cancel()
        if (previous == null) renewal?.cancel()
        // This is the only worker-side state change. It cannot restore a previous
        // snapshot or cancel work on main. A normal renewal keeps the screen intact.
        val validation = StoreValidation {
            if (visible.context != null) state.compareAndSet(visible, ShopState(busy = true))
        }
        reading = viewModelScope.launch(validation) {
            var first = true
            var conflicted = false
            while (true) {
                val reader = ShopRead(source, clock, elapsedMillis, previous.takeIf { first },
                    visible.context?.revision?.takeIf { first && renew })
                try {
                    val result = reader.load(selection)
                    if (state.value.context != null && !current()) throw ReadFailure(StoreError.EXPIRED)
                    display(result)
                    return@launch
                } catch (closed: ClosedMarket) {
                    clear(ShopState(status = closed.status))
                    return@launch
                } catch (_: CredentialsRenewed) {
                    // The validation permits one forced refresh across this entire read.
                } catch (error: ReadFailure) {
                    if (conflicted || error.failure.reason != StoreError.CATALOG_CHANGED) {
                        fail(error.failure)
                        return@launch
                    }
                    conflicted = true
                }
                retire(ShopState(busy = true))
                first = false
            }
        }
    }

    fun compare(selection: Comparison) {
        if (!current()) return
        val shown = state.value
        val open = shown.comparison
        if (open != null && (open.id != selection.id || open.format == selection.format)) return
        val product = shown.products.singleOrNull { it.id == selection.id } ?: return
        val option = product.options.singleOrNull { it.format == selection.format } ?: return
        load(product.select(option), ShopSnapshot(shown, deadline))
    }

    fun sellerUrl(offer: StoreOffer): String? {
        val shown = state.value
        if (!source.live || !current() || shown.busy || shown.comparison == null || offer !in shown.offers) return null
        if (clock.instant() >= offer.deadline) return null
        return offer.productUrl()?.takeIf { shown === state.value }
    }

    fun sellerOpened(offer: StoreOffer) {
        val shown = state.value
        val revision = shown.context?.revision ?: return
        if (sellerUrl(offer) == null || shown !== state.value) return
        returnToSeller = shown.comparison
        source.clicks?.opened(offer.shopId, ClickSource.CATALOG, revision)
    }

    fun dismiss() {
        returnToSeller = null
        val shown = state.value
        if (shown.comparison == null) return
        val catalog = shown.copy(comparison = null, offers = emptyList(), busy = false)
        if (!state.compareAndSet(shown, catalog)) return
        reading?.cancel()
        scheduleRenewal()
    }

    private fun display(snapshot: ShopSnapshot) {
        deadline = snapshot.deadline
        state.value = snapshot.state
        expiry?.cancel()
        // This timer remains independent while the repository or App Check is blocked.
        expiry = viewModelScope.launch {
            while (current()) {
                val wall = Duration.between(clock.instant(), checkNotNull(snapshot.state.context).expiresAt).toMillis()
                delay(minOf(wall, deadline - elapsedMillis(), 1_000L).coerceAtLeast(1L))
            }
            if (state.value.context == null) return@launch
            if (!source.enabled) fail(StoreResult.Failure(StoreError.ANDROID_UNAVAILABLE))
            else if (reading?.isActive == true) fail(StoreResult.Failure(StoreError.EXPIRED))
            else load(state.value.comparison)
        }
        scheduleRenewal()
    }

    private fun scheduleRenewal() {
        renewal?.cancel()
        if (!source.live) return
        val remaining = deadline - elapsedMillis()
        if (remaining <= 10_000L) return
        renewal = viewModelScope.launch {
            delay(remaining - 10_000L)
            // A successful market check alone cannot renew any page, detail or offer.
            if (current()) load(state.value.comparison, renew = true)
        }
    }

    private fun retire(next: ShopState) {
        expiry?.cancel()
        renewal?.cancel()
        deadline = 0L
        state.value = next
    }

    private fun clear(next: ShopState) {
        reading?.cancel()
        retire(next)
    }

    private fun fail(failure: StoreResult.Failure) {
        returnToSeller = null
        clear(ShopState(failure = failure))
        val wait = failure.retryAfterSeconds ?: return
        expiry = viewModelScope.launch {
            delay(wait.coerceAtMost(Int.MAX_VALUE.toLong()) * 1_000L)
            state.value = state.value.copy(failure = failure.copy(retryAfterSeconds = null))
        }
    }
}
