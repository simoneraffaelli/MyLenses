package sr.app.mylenses.ui.shop

import sr.app.mylenses.utils.data.repository.RepositoryManager
import sr.app.mylenses.utils.data.store.StoreDeal
import sr.app.mylenses.utils.data.store.StoreOffer
import sr.app.mylenses.utils.data.store.StorePage
import sr.app.mylenses.utils.data.store.StoreProduct
import sr.app.mylenses.utils.data.store.StoreRequest

internal object PilotSource : ShopSource {
    override val mode = "live"
    private val store get() = RepositoryManager.storeRepository

    override suspend fun markets() = store.load(StoreRequest.markets())
    override suspend fun deals(request: StoreRequest<StorePage<StoreDeal>>) = store.load(request)
    override suspend fun products(request: StoreRequest<StorePage<StoreProduct>>) = store.load(request)
    override suspend fun offers(request: StoreRequest<StorePage<StoreOffer>>) = store.load(request)
}
