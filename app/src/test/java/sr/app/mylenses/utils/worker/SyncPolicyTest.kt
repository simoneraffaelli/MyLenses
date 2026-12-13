package sr.app.mylenses.utils.worker

import com.google.gson.JsonSyntaxException
import com.google.gson.stream.MalformedJsonException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.joda.time.DateTime
import org.junit.Assert.*
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import sr.app.mylenses.utils.data.repository.SyncResult
import sr.app.mylenses.utils.data.repository.isRetryable
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

class SyncPolicyTest {
    @Test
    fun startupChecksWeeklyAndRecoversFromClockChanges() {
        val last = DateTime.parse("2026-12-28T15:00:00Z")
        assertTrue(isCheckDue(null, last))
        assertFalse(isCheckDue(last, last.plusDays(7).minusMillis(1)))
        assertTrue(isCheckDue(last, last.plusDays(7)))
        assertTrue(isCheckDue(last, last.minusDays(1)))
    }

    @Test
    fun onlyTransientHttpFailuresAreRetried() {
        fun retry(code: Int) = isRetryable(HttpException(Response.error<Unit>(code, "".toResponseBody())))
        listOf(408, 429, 500, 502, 503, 504).forEach { assertTrue("$it", retry(it)) }
        listOf(400, 401, 403, 404, 410, 422).forEach { assertFalse("$it", retry(it)) }
    }

    @Test
    fun networkAndStorageErrorsAreDifferentFromInvalidContent() {
        assertTrue(isRetryable(SocketTimeoutException()))
        assertTrue(isRetryable(UnknownHostException()))
        assertTrue(isRetryable(IOException("write failed")))
        assertFalse(isRetryable(SSLHandshakeException("invalid certificate")))
        assertFalse(isRetryable(MalformedJsonException("broken")))
        assertFalse(isRetryable(JsonSyntaxException("broken")))
        assertFalse(isRetryable(IllegalArgumentException("empty")))
    }

    @Test
    fun fourthFailureStopsRetriesButFourthSuccessIsAccepted() {
        for (attempt in 0..2) assertEquals(SyncResult.Retry, SyncResult.Retry.bounded(attempt))
        assertEquals(SyncResult.Failure, SyncResult.Retry.bounded(3))
        assertEquals(SyncResult.Failure, SyncResult.Retry.bounded(4))
        assertEquals(SyncResult.Success, SyncResult.Success.bounded(3))
        assertEquals(SyncResult.Failure, SyncResult.Failure.bounded(0))
    }

    @Test
    fun cancelledSyncIsNotConvertedToFailureOrSuccess() = runBlocking {
        val cancellation = CancellationException("stopped by WorkManager")
        try {
            syncResources({ throw cancellation }, { fail("Unexpected timestamp") })
            fail("Expected cancellation")
        } catch (failure: CancellationException) {
            assertSame(cancellation, failure)
        }
    }

    @Test
    fun pushesShareOneFollowUpAndWorkersCannotOverlap() = runBlocking {
        val queue = SyncQueue()
        val tag = "test"
        assertEquals(tag, queue.pushName(tag))
        val finish = CompletableDeferred<Unit>()
        val first = launch(start = CoroutineStart.UNDISPATCHED) {
            queue.run("one") {
                finish.await()
                SyncResult.Success
            }
        }
        val followUp = queue.pushName(tag)
        assertNotEquals(tag, followUp)
        repeat(30) { assertEquals(followUp, queue.pushName(tag)) }
        val second = launch(start = CoroutineStart.UNDISPATCHED) {
            queue.run("two") {
                assertTrue(finish.isCompleted)
                SyncResult.Success
            }
        }
        assertEquals(followUp, queue.pushName(tag))
        finish.complete(Unit)
        first.join()
        second.join()
        assertNotEquals(followUp, queue.pushName(tag))
    }
}
