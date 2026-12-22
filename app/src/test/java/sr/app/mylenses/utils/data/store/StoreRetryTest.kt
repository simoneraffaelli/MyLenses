package sr.app.mylenses.utils.data.store

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class StoreRetryTest {
    private val request = StoreRequest.markets()
    private val elapsed = AtomicLong()
    private val tokens = AtomicInteger()
    private val sends = AtomicInteger()
    private val unavailable = """{"error":"attestation_unavailable"}"""

    private fun repository(transport: StoreTransport) = StoreRepository(
        transport, {
            tokens.incrementAndGet()
            "synthetic"
        }, elapsedMillis = elapsed::get
    )

    private fun local() = OkHttpClient.Builder().dns(object : Dns {
        override fun lookup(hostname: String): List<InetAddress> = error("Unexpected DNS")
    })

    private suspend fun verify(store: StoreRepository, reason: StoreError) {
        store.clearCache()
        elapsed.set(304)
        assertEquals(StoreResult.Failure(reason, 60), store.load(request))
        elapsed.set(59_999)
        assertEquals(StoreResult.Failure(reason, 1), store.load(StoreRequest.filters("IT")))
        assertEquals(1, tokens.get())
        assertEquals(1, sends.get())
        elapsed.set(60_000)
        assertEquals(StoreResult.Failure(reason, 60), store.load(request))
        assertEquals(2, tokens.get())
        assertEquals(2, sends.get())
    }

    private fun direct(code: Int, reason: StoreError) = runBlocking {
        var withdrawals = 0
        val store = repository { _, _, _ ->
            val response = StoreReply("1", code, unavailable, retryAfter = 60)
            if (sends.incrementAndGet() == 1) currentCoroutineContext().cancel()
            response
        }
        val original = launch(StoreValidation { withdrawals++ }) { store.load(request) }
        original.join()
        assertTrue(original.isCancelled)
        assertEquals(0, withdrawals)
        verify(store, reason)
    }

    @Test fun delivered429SurvivesCancellationBeforeDecoding() = direct(429, StoreError.RATE_LIMITED)

    @Test fun delivered503SurvivesCancellationBeforeDecoding() = direct(503, StoreError.ATTESTATION_UNAVAILABLE)

    private fun cancelledCall(code: Int, reason: StoreError) = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val idle = CountDownLatch(1)
        val cancelled = AtomicBoolean()
        val http = local().addInterceptor { chain ->
            if (sends.incrementAndGet() == 1) {
                started.complete(Unit)
                check(release.await(5, TimeUnit.SECONDS))
                cancelled.set(chain.call().isCanceled())
            }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(code).message("Unavailable").header(STORE_CONTRACT_HEADER, "1")
                .header("Retry-After", "60").body(unavailable.toResponseBody()).build()
        }.build()
        http.dispatcher.idleCallback = Runnable { idle.countDown() }
        try {
            val store = repository(StoreClient(http))
            val original = launch { store.load(request) }
            withTimeout(5_000) {
                started.await()
                original.cancelAndJoin()
                // Neither a cancelled transport nor the wait observer can hold up the next operation.
                store.clearCache()
            }
            release.countDown()
            assertTrue(idle.await(5, TimeUnit.SECONDS))
            assertTrue(cancelled.get())
            verify(store, reason)
        } finally {
            release.countDown()
            http.dispatcher.executorService.shutdown()
        }
    }

    @Test fun cancelledRetrofitCallCanStillReceive429() = cancelledCall(429, StoreError.RATE_LIMITED)

    @Test fun cancelledRetrofitCallStillRecognizesBuffered503() =
        cancelledCall(503, StoreError.ATTESTATION_UNAVAILABLE)

    @Test
    fun cancelledInvalidResponseCannotBlockAnUrgentRead() = runBlocking {
        val replies = listOf(
            StoreReply(null, 429, retryAfter = 60),
            StoreReply("0", 503, retryAfter = 60),
            StoreReply("1", 429, retryAfter = 0),
            StoreReply("1", 409, retryAfter = 60)
        )
        val store = repository { _, _, _ ->
            val next = sends.getAndIncrement()
            if (next == replies.size) StoreReply("1", 409) else {
                currentCoroutineContext().cancel()
                replies[next]
            }
        }
        repeat(replies.size) { launch { store.load(request) }.join() }
        assertEquals(StoreResult.Failure(StoreError.CATALOG_CHANGED), store.load(request))
        assertEquals(replies.size + 1, sends.get())
    }

    private fun slowBody(at: Long): ResponseBody {
        val data = Buffer().writeUtf8(unavailable)
        val size = data.size
        val delayed = object : ForwardingSource(data) {
            override fun read(sink: Buffer, byteCount: Long): Long {
                elapsed.set(maxOf(at, elapsed.get()))
                return super.read(sink, byteCount)
            }
        }.buffer()
        return object : ResponseBody() {
            override fun contentType() = null
            override fun contentLength() = size
            override fun source() = delayed
        }
    }

    private fun slowRefusal(code: Int, reason: StoreError, at: Long, remaining: Long?) = runBlocking {
        val http = local().addInterceptor { chain ->
            sends.incrementAndGet()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(code).message("Unavailable").header(STORE_CONTRACT_HEADER, "1")
                .header("Retry-After", "2").body(slowBody(at)).build()
        }.build()
        try {
            val store = repository(StoreClient(http))
            assertEquals(StoreResult.Failure(reason, remaining), store.load(request))
            if (remaining != null) {
                assertEquals(StoreResult.Failure(reason, remaining), store.load(request))
                assertEquals(1, sends.get())
            }
            elapsed.set(2_000)
            store.load(request)
            assertEquals(2, sends.get())
        } finally {
            http.dispatcher.executorService.shutdown()
        }
    }

    @Test fun late503BodyRefinesTheRefusalWithoutRestartingIt() =
        slowRefusal(503, StoreError.ATTESTATION_UNAVAILABLE, 1_100, 1)

    @Test fun expired429StillRefusesButDoesNotRearmTheUiTimer() =
        slowRefusal(429, StoreError.RATE_LIMITED, 2_000, null)
}
