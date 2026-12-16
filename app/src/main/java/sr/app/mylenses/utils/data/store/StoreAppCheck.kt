package sr.app.mylenses.utils.data.store

import com.google.firebase.appcheck.FirebaseAppCheck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

internal fun interface StoreTokenSource {
    suspend fun token(forceRefresh: Boolean): String?
}

// Only the Store uses App Check. Install on first use and leave token caching to the SDK.
internal object StoreAppCheck : StoreTokenSource {
    private val appCheck by lazy {
        FirebaseAppCheck.getInstance().apply {
            installAppCheckProviderFactory(storeAppCheckProvider(), false)
        }
    }

    override suspend fun token(forceRefresh: Boolean): String? = try {
        withTimeoutOrNull(15_000) {
            appCheck.getAppCheckToken(forceRefresh).await().token.takeIf { it.isNotBlank() }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // The repository logs only the final attestation failure. Keep SDK details and tokens local.
        null
    }
}
