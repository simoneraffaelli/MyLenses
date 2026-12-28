package sr.app.mylenses.utils.data.store

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class StoreAccessTest {
    private class FakeConfig : StoreConfig {
        var calls = mutableListOf<Boolean>()
        val listeners = mutableListOf<() -> Unit>()
        var result: suspend () -> Boolean = { false }

        override fun listen(onUpdate: () -> Unit) {
            listeners += onUpdate
        }

        override suspend fun activate(fetch: Boolean): Boolean {
            calls += fetch
            return result()
        }
    }

    private val config = FakeConfig()

    @Test
    fun onlyExplicitRemoteTrueOnTheNewKeyOpensTheStore() {
        assertEquals("store_v1_enabled", STORE_ENABLED)
        val beta = mapOf("store_enabled" to "true")
        assertFalse(storeAllowed(true, beta[STORE_ENABLED]))
        for (invalid in listOf(null, "", "1", "True", "true ", "yes", "false")) {
            assertFalse(storeAllowed(true, invalid))
        }
        assertFalse(storeAllowed(false, "true"))
        assertTrue(storeAllowed(true, "true"))
    }

    @Test
    fun startsClosedRefreshesOnForegroundAndAppliesChangesWithoutAnotherFetch() = runTest {
        val gate = RemoteStoreAccess(backgroundScope, config)
        assertFalse(gate.enabled.value)
        gate.refresh()
        runCurrent()
        assertFalse(gate.enabled.value)
        config.result = { true }
        config.listeners.single()()
        runCurrent()
        assertTrue(gate.enabled.value)
        config.result = { false }
        config.listeners.single()()
        runCurrent()
        assertFalse(gate.enabled.value)
        gate.refresh()
        runCurrent()
        assertEquals(1, config.listeners.size)
        assertEquals(listOf(true, false, false, true), config.calls)
    }

    @Test
    fun errorsAndTimeoutsCloseAccessAndLaterUpdatesRecover() = runTest {
        val gate = RemoteStoreAccess(backgroundScope, config)
        config.result = { true }
        gate.refresh()
        runCurrent()
        assertTrue(gate.enabled.value)
        config.result = { throw IOException() }
        gate.refresh()
        runCurrent()
        assertFalse(gate.enabled.value)
        config.result = { true }
        gate.refresh()
        runCurrent()
        assertTrue(gate.enabled.value)
        val pending = CompletableDeferred<Boolean>()
        config.result = { pending.await() }
        gate.refresh()
        runCurrent()
        assertFalse(gate.enabled.value)
        advanceTimeBy(10_001)
        pending.complete(true)
        runCurrent()
        assertFalse(gate.enabled.value)
        config.result = { true }
        config.listeners.single()()
        runCurrent()
        assertTrue(gate.enabled.value)
    }

    @Test
    fun newerDisabledNotificationWinsWhenFetchingOverlapsAnUpdate() = runTest {
        val gate = RemoteStoreAccess(backgroundScope, config)
        val observed = mutableListOf<Boolean>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            gate.enabled.collect { observed += it }
        }
        val pending = CompletableDeferred<Boolean>()
        config.result = { pending.await() }
        gate.refresh()
        runCurrent()
        config.result = { false }
        config.listeners.single()()
        pending.complete(true)
        runCurrent()
        assertEquals(listOf(true, false), config.calls)
        assertEquals(listOf(false), observed)
    }
}
