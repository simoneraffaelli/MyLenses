package sr.app.mylenses.utils.data.store

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

internal class FakeClickPreferences : DataStore<Preferences> {
    override val data = MutableStateFlow(emptyPreferences())
    var writeError = false

    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
        if (writeError) throw IOException()
        return transform(data.value).also { data.value = it }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class StoreClicksTest {
    private val preferences = FakeClickPreferences()
    private var tokens = 0
    private var attempts = 0
    private var token: suspend () -> String? = { "test-only" }

    private fun TestScope.counter(storeEnabled: () -> Boolean = { true }) = StoreClicks(
        preferences,
        StoreTokenSource { refresh ->
            assertFalse(refresh)
            tokens++
            token()
        },
        ClickTransport { _, _, _ ->
            attempts++
            // A failed post must never be retried.
            throw IOException()
        },
        backgroundScope, storeEnabled
    )

    @Test
    fun storeSwitchBlocksClicksWithoutChangingOptIn() = runTest {
        var enabled = false
        val clicks = counter { enabled }
        runCurrent()
        clicks.setEnabled(true)
        runCurrent()
        clicks.opened("mille", ClickSource.DEALS)
        runCurrent()
        assertEquals(0, tokens)
        enabled = true
        token = { enabled = false; "test-only" }
        clicks.opened("mille", ClickSource.DEALS)
        runCurrent()
        assertEquals(1, tokens)
        assertEquals(0, attempts)
        assertTrue(clicks.choice.value.enabled)
    }

    @Test
    fun onlyPersistedOptInAllowsCountingAndFailedPostsAreDiscarded() = runTest {
        val clicks = counter()
        runCurrent()
        assertFalse(clicks.choice.value.enabled)
        clicks.opened("mille", ClickSource.DEALS)
        clicks.setEnabled(true)
        clicks.opened("mille", ClickSource.DEALS)
        runCurrent()
        assertEquals(0, tokens)
        val restored = counter()
        runCurrent()
        assertTrue(restored.choice.value.enabled)
        restored.opened("mille", ClickSource.CATALOG)
        runCurrent()
        assertEquals(1, tokens)
        assertEquals(1, attempts)
        restored.setEnabled(false)
        runCurrent()
        val disabled = counter()
        runCurrent()
        assertFalse(disabled.choice.value.enabled)
        disabled.opened("mille", ClickSource.CATALOG)
        runCurrent()
        assertEquals(1, tokens)
    }

    @Test
    fun revocationDiscardsPendingAttestationEvenIfEnabledAgain() = runTest {
        val clicks = counter()
        runCurrent()
        clicks.setEnabled(true)
        runCurrent()
        val blocked = CompletableDeferred<String>()
        token = { blocked.await() }
        clicks.opened("sconta", ClickSource.DEALS)
        runCurrent()
        assertEquals(1, tokens)
        clicks.setEnabled(false)
        runCurrent()
        clicks.setEnabled(true)
        runCurrent()
        blocked.complete("test-only")
        runCurrent()
        assertEquals(0, attempts)
    }

    @Test
    fun invalidTokenAndFailedPreferenceWriteFailClosed() = runTest {
        val clicks = counter()
        runCurrent()
        clicks.setEnabled(true)
        runCurrent()
        token = { null }
        clicks.opened("mille", ClickSource.DEALS)
        runCurrent()
        assertEquals(1, tokens)
        assertEquals(0, attempts)
        preferences.writeError = true
        clicks.setEnabled(false)
        runCurrent()
        assertTrue(clicks.choice.value.failed)
        assertFalse(clicks.choice.value.enabled)
        clicks.opened("mille", ClickSource.DEALS)
        runCurrent()
        assertEquals(1, tokens)
        preferences.writeError = false
        clicks.setEnabled(false)
        runCurrent()
        assertEquals(ClickChoice(busy = false), clicks.choice.value)
    }
}
