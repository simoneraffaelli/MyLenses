package sr.app.mylenses.utils.data.store

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.IOException

internal enum class ClickSource(val key: String) { DEALS("deals"), CATALOG("catalog") }

internal data class ClickChoice(
    val enabled: Boolean = false,
    val busy: Boolean = true,
    val failed: Boolean = false
)

// Lives in the release for the process lifetime. No event queue or retries.
internal class StoreClicks(
    private val preferences: DataStore<Preferences>,
    private val tokens: StoreTokenSource,
    private val transport: ClickTransport,
    private val scope: CoroutineScope,
    private val storeEnabled: () -> Boolean = { true }
) {
    private val key = booleanPreferencesKey("aggregateSellerClicks")
    private val state = MutableStateFlow(ClickChoice())
    val choice = state.asStateFlow()

    init {
        scope.launch {
            state.value = try {
                ClickChoice(enabled = preferences.data.first()[key] == true, busy = false)
            } catch (_: IOException) {
                ClickChoice(busy = false, failed = true)
            }
        }
    }

    fun setEnabled(enabled: Boolean) {
        val current = state.value
        if (current.busy || !state.compareAndSet(current, ClickChoice())) return
        scope.launch {
            state.value = try {
                preferences.edit { it[key] = enabled }
                ClickChoice(enabled, busy = false)
            } catch (_: IOException) {
                // Stay off even if revocation could not be persisted. Offer a retry in the UI.
                ClickChoice(busy = false, failed = true)
            }
        }
    }

    fun opened(shopId: String, source: ClickSource, revision: String, incompatible: () -> Unit = {}) {
        if (!shopId.matches(PRODUCT_ID) || !revision.matches(StoreRequest.REVISION)) return
        val consent = state.value
        if (!consent.enabled || !storeEnabled()) return
        scope.launch {
            try {
                if (state.value !== consent) return@launch
                val token = tokens.token(false)?.takeIf { it.isNotBlank() } ?: return@launch
                if (state.value !== consent || !storeEnabled()) return@launch
                if (transport.send(shopId, source, revision, token) == ClickResult.INCOMPATIBLE) incompatible()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Counting is best effort. Never report the event, HTTP details or token to logs.
            }
        }
    }
}
