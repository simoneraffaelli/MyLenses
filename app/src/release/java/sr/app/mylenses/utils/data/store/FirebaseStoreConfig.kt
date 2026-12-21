package sr.app.mylenses.utils.data.store

import com.google.firebase.remoteconfig.ConfigUpdate
import com.google.firebase.remoteconfig.ConfigUpdateListener
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.FirebaseRemoteConfigException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.tasks.await

internal fun createStoreAccess(scope: CoroutineScope): StoreAccess =
    RemoteStoreAccess(scope, FirebaseStoreConfig())

private const val STORE_ENABLED = "store_v3_enabled"
private const val FETCH_INTERVAL_SECONDS = 900L

private class FirebaseStoreConfig : StoreConfig {
    private val remote by lazy { FirebaseRemoteConfig.getInstance() }

    // One listener for the application lifetime. The SDK disconnects in background.
    override fun listen(onUpdate: () -> Unit) {
        remote.addOnConfigUpdateListener(object : ConfigUpdateListener {
            override fun onUpdate(configUpdate: ConfigUpdate) {
                if (STORE_ENABLED in configUpdate.updatedKeys) onUpdate()
            }

            override fun onError(error: FirebaseRemoteConfigException) {
                // A failed stream does not invalidate a previously fetched value.
            }
        })
    }

    override suspend fun activate(fetch: Boolean): Boolean {
        if (fetch) remote.fetch(FETCH_INTERVAL_SECONDS).await()
        remote.activate().await()
        val value = remote.getValue(STORE_ENABLED)
        return value.source == FirebaseRemoteConfig.VALUE_SOURCE_REMOTE && value.asString() == "true"
    }
}
