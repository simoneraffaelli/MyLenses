package sr.app.mylenses.ui.shop

import sr.app.mylenses.utils.data.store.StoreClicks
import sr.app.mylenses.utils.data.store.StoreDetail
import sr.app.mylenses.utils.data.store.StoreFilters
import sr.app.mylenses.utils.data.store.StoreError
import sr.app.mylenses.utils.data.store.StoreMarkets
import sr.app.mylenses.utils.data.store.StoreOffer
import sr.app.mylenses.utils.data.store.StorePage
import sr.app.mylenses.utils.data.store.StoreProduct
import sr.app.mylenses.utils.data.store.StoreRequest
import sr.app.mylenses.utils.data.store.StoreResult

internal const val SHOP_MARKET = "IT"

// The debug source set supplies examples. Only release reads the public Android catalog.
internal interface ShopSource {
    val mode: String
    val enabled: Boolean get() = true
    val clicks: StoreClicks? get() = null
    suspend fun discardRevision(revision: String) = Unit
    suspend fun markets(revision: String? = null): StoreResult<StoreMarkets>
    suspend fun products(request: StoreRequest<StorePage<StoreProduct>>): StoreResult<StorePage<StoreProduct>>
    suspend fun filters(request: StoreRequest<StoreFilters>): StoreResult<StoreFilters> =
        StoreResult.Failure(StoreError.INVALID_RESPONSE)
    suspend fun detail(request: StoreRequest<StoreDetail>): StoreResult<StoreDetail>
    suspend fun offers(request: StoreRequest<StorePage<StoreOffer>>): StoreResult<StorePage<StoreOffer>>
}

internal val ShopSource.live: Boolean get() = mode == "catalog"
