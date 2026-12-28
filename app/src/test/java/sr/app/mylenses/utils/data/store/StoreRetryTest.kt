package sr.app.mylenses.utils.data.store

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Dns
import okhttp3.Interceptor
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
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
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

    private data class Answer(val code: Int, val wait: Int, val error: String = "") {
        fun respond(chain: Interceptor.Chain): Response {
            val builder = Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(code).message("Synthetic")
                .header(STORE_CONTRACT_HEADER, "1")
            if (wait > 0) builder.header("Retry-After", wait.toString())
            if (code == 200 || code == 304) {
                builder.header("X-Store-Ttl-Ms", "30000").header("ETag", "\"valid\"")
            }
            val body = when (code) {
                200 -> CatalogExamples.body("first")
                304 -> ""
                else -> """{"error":"$error"}"""
            }
            return builder.body(body.toResponseBody()).build()
        }
    }

    private fun overlap(
        first: Answer, second: Answer, expected: StoreError, deliveryMs: Long? = null,
        subsequent: StoreError = expected
    ) = runBlocking {
        val cached = second.code == 304
        val priced = second.code == 200 || cached
        val page = StoreRequest.catalog("IT", StoreSearch(), CatalogExamples.revision, limit = 1)
        val now = AtomicLong()
        val sent = AtomicInteger()
        val acquired = AtomicInteger()
        val withdrawals = AtomicInteger()
        val originalStarted = CompletableDeferred<Unit>()
        val pending = CompletableDeferred<Unit>()
        val releaseOriginal = CountDownLatch(1)
        val releaseCurrent = CountDownLatch(1)
        val armed = AtomicBoolean()
        val reads = AtomicInteger()
        val clock = object : Clock() {
            override fun getZone() = ZoneOffset.UTC
            override fun withZone(zone: ZoneId) = Clock.fixed(StoreExamples.now, zone)
            override fun instant(): Instant {
                // A cached read also checks the old lease before requesting revalidation.
                if (priced && armed.get() && reads.incrementAndGet() == (if (cached) 3 else 2)) {
                    pending.complete(Unit)
                    check(releaseCurrent.await(5, TimeUnit.SECONDS))
                }
                return StoreExamples.now
            }
        }
        val http = local().addInterceptor { chain ->
            val number = sent.incrementAndGet() - (if (cached) 1 else 0)
            val validator = chain.request().header("If-None-Match")
            check(validator == (if (cached && number in 1..2) "\"valid\"" else null))
            when (number) {
                1 -> {
                    originalStarted.complete(Unit)
                    check(releaseOriginal.await(5, TimeUnit.SECONDS))
                    check(chain.call().isCanceled())
                    first.respond(chain)
                }
                2 -> {
                    if (!priced && deliveryMs == null) {
                        pending.complete(Unit)
                        check(releaseCurrent.await(5, TimeUnit.SECONDS))
                    }
                    second.respond(chain)
                }
                else -> Answer(200, 0).respond(chain)
            }
        }.build()
        val store = StoreRepository(StoreClient(http), {
            acquired.incrementAndGet()
            "synthetic"
        }, clock, now::get)
        try {
            withTimeout(5_000) {
                if (cached) assertTrue(store.load(page) is StoreResult.Loaded)
                val original = launch { store.load(page) }
                originalStarted.await()
                original.cancelAndJoin()
                armed.set(true)
                val validation = StoreValidation(retainOnNetwork = true) {
                    withdrawals.incrementAndGet()
                    if (deliveryMs != null) {
                        // B has resolved its 503 and withdrawn. Hold delivery until A also completes.
                        pending.complete(Unit)
                        check(releaseCurrent.await(5, TimeUnit.SECONDS))
                    }
                }
                val current = async(validation) { store.load(page) }
                pending.await()
                releaseOriginal.countDown()
                val running = if (priced || deliveryMs != null) 0 else 1
                while (http.dispatcher.runningCallsCount() > running) delay(1)
                now.set(deliveryMs ?: 0L)
                releaseCurrent.countDown()
                val end = maxOf(first.wait, second.wait) * 1_000L
                val residual = (end - now.get()).takeIf { it > 0 }?.let { (it + 999) / 1_000 }
                val refusal = StoreResult.Failure(expected, residual)
                assertEquals(refusal, current.await())
                assertEquals(if (expected == StoreError.RATE_LIMITED) 0 else 1, withdrawals.get())
                if (residual != null) {
                    now.set(maxOf(now.get(), 304L))
                    assertEquals(StoreResult.Failure(subsequent, residual), store.load(page))
                    now.set(end - 1)
                    assertEquals(StoreResult.Failure(subsequent, 1), store.load(page))
                }
                val before = if (cached) 3 else 2
                assertEquals(before, sent.get())
                assertEquals(before, acquired.get())
                now.set(end)
                assertTrue(store.load(page) is StoreResult.Loaded)
                assertEquals(before + 1, sent.get())
                assertEquals(before + 1, acquired.get())
            }
        } finally {
            releaseOriginal.countDown()
            releaseCurrent.countDown()
            http.dispatcher.executorService.shutdown()
        }
    }

    @Test
    fun aRefusalDuringFinalValidationRejectsFreshAndRevalidatedPrices() {
        for (code in listOf(200, 304)) {
            overlap(Answer(429, 2), Answer(code, 0), StoreError.RATE_LIMITED)
            overlap(Answer(503, 2, "attestation_unavailable"), Answer(code, 0), StoreError.ATTESTATION_UNAVAILABLE)
        }
    }

    @Test
    fun mandatoryWithdrawalOutranksTheRateLimitRegardlessOfArrivalOrderAndDuration() {
        for ((key, reason) in listOf("android_unavailable" to StoreError.ANDROID_UNAVAILABLE,
            "attestation_unavailable" to StoreError.ATTESTATION_UNAVAILABLE)
        ) {
            for ((a, b) in listOf(2 to 60, 60 to 2, 60 to 60)) {
                overlap(Answer(503, a, key), Answer(429, b), reason)
                overlap(Answer(429, a), Answer(503, b, key), reason)
            }
        }
    }

    @Test
    fun aGeneric503CannotMaskAnExplicitSuspension() {
        val explicit = Answer(503, 2, "android_unavailable")
        val generic = Answer(503, 60, "catalog_unavailable")
        overlap(explicit, generic, StoreError.ANDROID_UNAVAILABLE)
        overlap(generic, explicit, StoreError.ANDROID_UNAVAILABLE)
    }

    @Test
    fun a503QueuedForDeliveryUsesTheStrongestRefusalAndActualRemainingTime() {
        val queued = Answer(503, 2, "attestation_unavailable")
        overlap(Answer(429, 60), queued, StoreError.ATTESTATION_UNAVAILABLE, 0)
        overlap(Answer(503, 60, "android_unavailable"), queued, StoreError.ANDROID_UNAVAILABLE, 0)
        overlap(Answer(429, 60), queued, StoreError.ATTESTATION_UNAVAILABLE, 1_100)
        overlap(Answer(429, 2), queued, StoreError.ATTESTATION_UNAVAILABLE, 2_000)
    }

    @Test
    fun a503WithoutRemainingWaitKeepsItsWithdrawalAndInheritsANewWait() {
        val queued = Answer(503, 0, "android_unavailable")
        overlap(Answer(429, 60), queued, StoreError.ANDROID_UNAVAILABLE, 0, StoreError.RATE_LIMITED)
        overlap(
            Answer(503, 60, "attestation_unavailable"), queued, StoreError.ANDROID_UNAVAILABLE,
            1_100, StoreError.ATTESTATION_UNAVAILABLE
        )
    }

    @Test
    fun anExistingWaitCanExpireDuringDeliveryWithoutAnyNewResponse() = runBlocking {
        for (code in listOf(429, 503)) {
            elapsed.set(0)
            sends.set(0)
            tokens.set(0)
            val store = repository { _, _, _ ->
                sends.incrementAndGet()
                StoreReply("1", code, unavailable, retryAfter = 2)
            }
            val reason = if (code == 429) StoreError.RATE_LIMITED else StoreError.ATTESTATION_UNAVAILABLE
            assertEquals(StoreResult.Failure(reason, 2), store.load(request))
            var withdrawals = 0
            val validation = StoreValidation {
                withdrawals++
                elapsed.set(2_000)
            }
            val blocked = async(validation) { store.load(request) }
            assertEquals(StoreResult.Failure(reason, null), blocked.await())
            assertEquals(1, withdrawals)
            assertEquals(1, sends.get())
            assertEquals(1, tokens.get())
        }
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
