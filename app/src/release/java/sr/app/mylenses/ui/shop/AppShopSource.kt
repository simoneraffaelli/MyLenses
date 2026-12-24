package sr.app.mylenses.ui.shop

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import sr.app.mylenses.MyLensesApp
import sr.app.mylenses.utils.data.repository.RepositoryManager
import sr.app.mylenses.utils.data.store.StoreAppCheck
import sr.app.mylenses.utils.data.store.StoreClickClient
import sr.app.mylenses.utils.data.store.StoreClicks
import sr.app.mylenses.utils.data.store.StoreDetail
import sr.app.mylenses.utils.data.store.StoreFilters
import sr.app.mylenses.utils.data.store.StoreOffer
import sr.app.mylenses.utils.data.store.StorePage
import sr.app.mylenses.utils.data.store.StoreProduct
import sr.app.mylenses.utils.data.store.StoreRequest
import java.io.File

internal object AppShopSource : ShopSource {
    override val mode = "catalog"
    override val enabled get() = MyLensesApp.instance.storeAccess.enabled.value
    override val clicks by lazy {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val choice = PreferenceDataStoreFactory.create(scope = scope) {
            File(MyLensesApp.instance.noBackupFilesDir, "store_clicks.preferences_pb")
        }
        StoreClicks(choice, StoreAppCheck, StoreClickClient(), scope) { enabled }
    }
    private val store get() = RepositoryManager.storeRepository

    override suspend fun discardRevision(revision: String) = store.discardRevision(revision)
    override suspend fun markets(revision: String?) = store.load(StoreRequest.markets(revision))
    override suspend fun products(request: StoreRequest<StorePage<StoreProduct>>) = store.load(request)
    override suspend fun filters(request: StoreRequest<StoreFilters>) = store.load(request)
    override suspend fun detail(request: StoreRequest<StoreDetail>) = store.load(request)
    override suspend fun offers(request: StoreRequest<StorePage<StoreOffer>>) = store.load(request)
}
