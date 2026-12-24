package sr.app.mylenses.ui.shop

import sr.app.mylenses.utils.data.store.StoreContext
import sr.app.mylenses.utils.data.store.StoreError
import sr.app.mylenses.utils.data.store.StoreFilters
import sr.app.mylenses.utils.data.store.StoreFormat
import sr.app.mylenses.utils.data.store.StoreOffer
import sr.app.mylenses.utils.data.store.StorePage
import sr.app.mylenses.utils.data.store.StoreProduct
import sr.app.mylenses.utils.data.store.StoreResult
import sr.app.mylenses.utils.data.store.MarketStatus

internal const val PAGE_SIZE = 25
internal const val PAGE_COUNT = 5
internal const val PREFETCH_ROWS = 5

internal data class Comparison(val id: String, val name: String, val format: StoreFormat)
internal data class CatalogRestore(val token: Long, val index: Int, val scroll: Int, val top: Boolean)
internal data class CatalogPoint(val id: String, val index: Int, val scroll: Int) {
    val offset get() = index / PAGE_SIZE * PAGE_SIZE
}

internal data class ShopState(
    // Hide the controls even on the first frame, before the lifecycle starts the read.
    val opening: Boolean = false,
    val busy: Boolean = false,
    val status: MarketStatus? = null,
    val failure: StoreResult.Failure? = null,
    val context: StoreContext? = null,
    val products: List<StoreProduct> = emptyList(),
    val comparison: Comparison? = null,
    val offers: List<StoreOffer> = emptyList(),
    val offset: Int = 0,
    val total: Int = 0,
    val restore: CatalogRestore? = null,
    val updated: Boolean = false,
    val query: String = "",
    val invalidQuery: Boolean = false,
    val filters: CatalogSelection = CatalogSelection(),
    val draft: CatalogSelection? = null,
    val facets: StoreFilters? = null,
    val countedDraft: CatalogSelection? = null,
    val counting: Boolean = false,
    val filterFailure: StoreResult.Failure? = null,
    val loadingPageOffset: Int? = null,
    val renewing: Boolean = false,
    val pageFailure: StoreResult.Failure? = null,
    val savedOnly: Boolean = false,
    val favoriteLoading: Boolean = false,
    val favoriteFailure: StoreResult.Failure? = null,
    val missingIds: Set<String> = emptySet(),
    val targeted: List<StoreProduct> = emptyList()
) {
    val adding get() = loadingPageOffset != null
    val paused get() = failure?.reason == StoreError.ANDROID_UNAVAILABLE

    // Options can remain selectable while the count for a new draft is pending.
    val draftTotal get() = facets?.total?.takeIf {
        draft != null && countedDraft == draft && !counting && !renewing && filterFailure == null
    }

    val filterLimit get() = filterFailure?.takeIf { it.reason == StoreError.RATE_LIMITED }
    val dismissedLimit get() = filterLimit?.takeIf { draft == null }
    val waiting get() = failure?.retryAfterSeconds != null || pageFailure?.retryAfterSeconds != null ||
        filterFailure?.retryAfterSeconds != null || favoriteFailure?.retryAfterSeconds != null

    fun product(id: String) = products.firstOrNull { it.id == id } ?: targeted.firstOrNull { it.id == id }

    fun idle() = copy(busy = false, loadingPageOffset = null, renewing = false, favoriteLoading = false, counting = false)

    // Keep diagnostics free of search terms, product identifiers, prices and links.
    override fun toString() = "ShopState(busy=$busy, rows=${products.size}, failure=${failure?.reason})"
}

// Retain only the identity and absolute position of evicted rows for one revision and one set of criteria.
internal class CatalogIndex {
    private val byId = mutableMapOf<String, Int>()
    private val byPosition = mutableMapOf<Int, String>()

    operator fun contains(id: String) = id in byId

    fun remember(offset: Int, rows: List<StoreProduct>) {
        rows.forEachIndexed { index, product ->
            val position = offset + index
            if (byId.getOrDefault(product.id, position) != position ||
                byPosition.getOrDefault(position, product.id) != product.id
            ) throw ReadFailure(StoreError.INVALID_RESPONSE)
            byId[product.id] = position
            byPosition[position] = product.id
        }
    }
}

internal fun ShopState.append(page: StorePage<StoreProduct>): ShopState {
    val forward = page.offset == offset + products.size
    if (page.total != total || page.items.isEmpty() || (!forward && page.offset + page.count != offset)) {
        throw ReadFailure(StoreError.INVALID_RESPONSE)
    }
    val start = if (forward) maxOf(offset, page.offset - (PAGE_COUNT - 1) * PAGE_SIZE) else page.offset
    val rows = if (forward) products.drop(start - offset) + page.items
        else (page.items + products).take(PAGE_COUNT * PAGE_SIZE)
    return copy(products = rows, offset = start, loadingPageOffset = null, pageFailure = null)
}
