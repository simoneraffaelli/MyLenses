package sr.app.mylenses.utils.data.curiosities

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import sr.app.mylenses.utils.log.recordedWarnings
import java.io.IOException

class CuriositiesRepositoryTest {
    private val store = object : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }

    private val item = """{"id":"cur-4","it":"Ciao","en":"Hi"}"""
    private val raw = """{"schema":1,"revision":7,"enabled":true,"items":[$item]}"""
    private val tag = "\"cur-7\""
    private val day = 86_400_000L
    private var time = 3 * day
    private var answer: suspend () -> Reply = { Reply(200, tag, raw) }
    private val requests = mutableListOf<String?>()

    private fun TestScope.repository() = CuriositiesRepository(
        store, CuriositiesClient { requests.add(it); answer() }, { time }, backgroundScope
    )

    @Test
    fun reportsEachFailedSyncOnceWithoutLoggingCancellationOrCacheHits() = runTest {
        val repo = repository()
        val warnings = recordedWarnings {
            answer = { throw CancellationException() }
            try {
                repo.refresh()
                fail("Expected cancellation")
            } catch (_: CancellationException) {
                assertTrue(repo.isDue())
            }
            answer = { throw IOException() }
            repo.refresh()
            repo.refresh()
            answer = { Reply(503, null) }
            repo.refresh(retry = true)
            answer = { Reply(200, tag, "invalid content") }
            repo.refresh(retry = true)
        }
        assertEquals(listOf("CURIOSITIES_NETWORK", "CURIOSITIES_RETRY", "CURIOSITIES_REJECTED"), warnings)
    }

    @Test
    fun bilingualValidationAndExplicitEmpty() {
        assertEquals("Ciao", decodePublication(raw)?.items?.single()?.it)
        for (invalid in listOf(
            raw.replace("Hi", " "), raw.replace("Hi", "x".repeat(321)), raw.replace("Hi", "x\\ny"),
            raw.replace("cur-4", "bad"), raw.replace(item, "$item,$item"), raw.replace(item, ""),
            raw.replace("true", "false"), raw.replace(":7", ":7.0"), raw.replace(":1,", ":2,"),
            raw.replace("\"Hi\"", "true"), raw.replace(item, "null"), raw + "junk",
            raw.replace("Hi", "a".repeat(MAX_BYTES)), "{}", "[]", "null"
        )) assertNull(invalid.take(70), decodePublication(invalid))
    }

    @Test
    fun cachePersistsAndWithdrawalReplacesTheEntireList() = runTest {
        val repo = repository()
        assertNull(repo.content.first { it == null })
        assertEquals(SyncOutcome.Success, repo.refresh())
        assertFalse(repo.isDue())
        assertEquals("cur-4", repo.content.first { !it.isNullOrEmpty() }!!.single().id)
        time += day - 1
        repo.refresh()
        assertEquals(listOf<String?>(null), requests)
        time++
        answer = { Reply(304, tag) }
        assertEquals(SyncOutcome.Success, repository().refresh())
        assertEquals(tag, requests.last())
        time -= 2 * day
        assertTrue(repo.isDue())
        answer = { Reply(200, "\"cur-8\"", """{"schema":1,"revision":8,"enabled":false,"items":[]}""") }
        assertEquals(SyncOutcome.Success, repo.refresh())
        repo.content.first { it != null && it.isEmpty() }
        assertFalse(repo.isDue())
    }

    @Test
    fun rejectsDowngradeConflictingRevisionAndBrokenRevalidation() = runTest {
        val repo = repository()
        repo.refresh()
        time += day
        for (bad in listOf(
            Reply(200, "\"cur-6\"", raw.replace(":7", ":6")), Reply(200, tag, raw.replace("Hi", "Other")),
            Reply(200, tag, "bad"), Reply(304, null), Reply(200, "wrong", raw), Reply(404, null)
        )) {
            answer = { bad }
            assertEquals(SyncOutcome.Rejected, repo.refresh())
            assertFalse(repo.isDue())
            time += day / 24
            assertTrue(repo.isDue())
        }
        assertEquals("Hi", repo.content.first { !it.isNullOrEmpty() }!!.single().en)
        store.edit { it[stringPreferencesKey("bundle")] = "broken" }
        answer = { Reply(304, tag) }
        assertEquals(SyncOutcome.Rejected, repo.refresh())
        assertNull(requests.last())
        answer = { Reply(200, tag, raw) }
        assertEquals(SyncOutcome.Success, repo.refresh(retry = true))
        assertNull(requests.last())
    }

    @Test
    fun retriesAreBoundToTheWorkerAndCancellationDoesNotAdvanceTheClock() = runTest {
        val repo = repository()
        answer = { throw CancellationException() }
        try {
            repo.refresh()
            fail("Expected cancellation")
        } catch (_: CancellationException) {
            assertTrue(repo.isDue())
        }
        answer = { throw IOException() }
        assertEquals(SyncOutcome.Retry, repo.refresh())
        assertFalse(repo.isDue())
        for (code in listOf(408, 429, 503)) {
            answer = { Reply(code, null) }
            assertEquals(SyncOutcome.Retry, repo.refresh(retry = true))
        }
        time += day / 24
        assertTrue(repo.isDue())
    }
}
