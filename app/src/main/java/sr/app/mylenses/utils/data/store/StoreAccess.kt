package sr.app.mylenses.utils.data.store

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

internal const val STORE_ENABLED = "store_v1_enabled"

internal fun storeAllowed(remote: Boolean, value: String?) = remote && value == "true"

internal interface StoreAccess {
    val enabled: StateFlow<Boolean>
    fun refresh()
}

internal interface StoreConfig {
    // Firebase fetches changed values before notifying its listener.
    fun listen(onUpdate: () -> Unit)
    suspend fun activate(fetch: Boolean): Boolean
}

internal class RemoteStoreAccess(
    private val scope: CoroutineScope,
    private val config: StoreConfig
) : StoreAccess {
    private val state = MutableStateFlow(false)
    override val enabled = state.asStateFlow()
    private val lock = Mutex()
    private var listening = false
    private var generation = 0L

    override fun refresh() {
        // Do not reopen with the previous foreground session while activation is pending.
        state.value = false
        update(fetch = true)
    }

    private fun update(fetch: Boolean) {
        scope.launch {
            val requested = ++generation
            // Foreground fetches and real-time notifications share a single activation order.
            lock.withLock {
                if (!listening) {
                    try {
                        config.listen { update(fetch = false) }
                        listening = true
                    } catch (_: RuntimeException) {
                        // A missing real-time connection must not prevent the regular fetch.
                    }
                }
                val allowed = try {
                    withTimeoutOrNull(10_000) { config.activate(fetch) } == true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    false
                }
                // Never briefly open the catalog with a superseded positive result.
                if (!allowed || requested == generation) state.value = allowed
            }
        }
    }
}
