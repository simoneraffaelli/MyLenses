package sr.app.mylenses.ui.shop

import sr.app.mylenses.utils.data.store.StoreClicks
import sr.app.mylenses.utils.data.store.StoreDeal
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
    suspend fun markets(): StoreResult<StoreMarkets>
    suspend fun deals(request: StoreRequest<StorePage<StoreDeal>>): StoreResult<StorePage<StoreDeal>>
    suspend fun products(request: StoreRequest<StorePage<StoreProduct>>): StoreResult<StorePage<StoreProduct>>
    suspend fun offers(request: StoreRequest<StorePage<StoreOffer>>): StoreResult<StorePage<StoreOffer>>
}

internal val ShopSource.live: Boolean get() = mode == "live"
