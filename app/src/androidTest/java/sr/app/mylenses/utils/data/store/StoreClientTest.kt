package sr.app.mylenses.utils.data.store

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class StoreClientTest {
    private val shop = "76385e02-1faf-4b58-8976-b1f720685bb7"
    private val variant = "fadc8305-d8bf-4807-acea-04eab67cd894"
    private val revision = "a".repeat(64)

    @Test
    fun catalogUsesThePrivateRouteAndFitsEvenTheMaximumEncodedQuery() = runBlocking {
        val maximum = StoreSearch(
            query = String(Character.toChars(0x10400)).repeat(80),
            pack = 9999,
            boxes = 9999,
            brands = (1..28).map { it.toString().padStart(21, '0') + "A" }.toSet(),
            frequencies = STORE_FREQUENCIES.toSet(),
            types = STORE_TYPES.toSet(),
            drops = true
        )
        val search = StoreSearch(query = "Àcqua & L’onda +")
        val requests = listOf(
            StoreRequest.catalog("IT", maximum, revision, offset = 1_000_000, anchor = variant, limit = 100),
            StoreRequest.catalog("IT", search, revision),
            StoreRequest.filters("IT", search, revision),
            StoreRequest.catalog("IT", StoreSearch(), revision, anchor = variant),
            StoreRequest.batch("IT", List(25) { it.toString().padStart(8, '0') + variant.substring(8) }, revision)
        )
        val seen = mutableListOf<Request>()
        val client = StoreClient(storeHttpClient().newBuilder().addInterceptor { chain ->
            seen += chain.request()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK")
                .header("X-Store-Contract", "1")
                .header("Cache-Control", "private, no-store")
                .body("{}".toResponseBody()).build()
        }.build())
        for (request in requests) {
            assertTrue(client.get(request.key, "test-only", "\"do-not-forward\"").noStore)
        }
        assertEquals(requests.size, seen.size)
        assertEquals(14, seen.first().url.querySize)
        seen.forEachIndexed { index, request ->
            assertEquals("GET", request.method)
            assertEquals("https", request.url.scheme)
            assertEquals("api.mylenses.app", request.url.host)
            assertEquals(if (index == 2) "/v1/store/filters" else "/v1/store/products", request.url.encodedPath)
            assertEquals("no-store", request.header("Cache-Control"))
            assertEquals(listOf("presumed"), request.headers.values("X-MyLenses-Availability"))
            assertNull(request.header("If-None-Match"))
            assertEquals("test-only", request.header("X-Firebase-AppCheck"))
            assertEquals(listOf("1"), request.headers.values("X-Store-Contract"))
            assertEquals(requests[index].key.params, request.url.queryParameterNames.associateWith {
                request.url.queryParameter(it)
            })
            assertTrue(request.url.encodedPath.length + 1 + checkNotNull(request.url.encodedQuery).length <= 2048)
        }
    }

    @Test
    fun cancellingASuspendedRetrofitPageCancelsTheActualOkHttpCall() = runBlocking {
        val started = CompletableDeferred<Call>()
        val gate = CountDownLatch(1)
        // Stop the real async call before DNS, even if cancellation never arrives.
        val client = StoreClient(storeHttpClient().newBuilder().addInterceptor { chain ->
            started.complete(chain.call())
            gate.await(10, TimeUnit.SECONDS)
            throw IOException("Synthetic cancellation probe")
        }.build())
        val page = StoreRequest.catalog("IT", StoreSearch(), revision)
        val job = launch { client.get(page.key, "test-only", null) }
        try {
            withTimeout(5_000) {
                val call = started.await()
                job.cancelAndJoin()
                assertTrue(job.isCancelled)
                assertTrue(call.isCanceled())
            }
        } finally {
            gate.countDown()
            job.cancelAndJoin()
        }
    }

    @Test
    fun a503CannotRequestAnImmediateOkHttpReplayBelowRetrofit() {
        val request = Request.Builder().url(STORE_BASE_URL + "markets").build()
        fun response(vararg values: String): Response {
            val builder = Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(503).message("Unavailable").body("{}".toResponseBody())
            values.forEach { builder.addHeader("Retry-After", it) }
            return builder.build().preventStoreRetry()
        }
        assertEquals(1, storeHttpClient().networkInterceptors.size)
        response().use { assertNull(it.header("Retry-After")) }
        response("0").use { assertNull(it.header("Retry-After")) }
        response("0000").use { assertNull(it.header("Retry-After")) }
        response("2", "0").use { assertNull(it.header("Retry-After")) }
        response("60").use { assertEquals("60", it.header("Retry-After")) }
        response("2147483648").use { assertEquals(Int.MAX_VALUE.toString(), it.header("Retry-After")) }
    }

    @Test
    fun waitIntervalMustBeSingleAndPositiveForRateLimitsAndUnavailableResponses() = runBlocking {
        val values = listOf(listOf("21"), listOf("0"), listOf("+1"), listOf("5", "6"), listOf("1.5"))
        for (status in listOf(429, 503)) {
            var attempts = 0
            val client = StoreClient(storeHttpClient().newBuilder().addInterceptor { chain ->
                val response = Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                    .code(status).message("Wait").header("X-Store-Contract", "1")
                    .body("{}".toResponseBody())
                values[attempts++].forEach { response.addHeader("Retry-After", it) }
                response.build()
            }.build())
            for (expected in listOf(21L, null, null, null, null)) {
                val reply = client.get(StoreRequest.markets().key, "test-only", null)
                assertEquals(status, reply.code)
                assertEquals(expected, reply.retryAfter)
            }
            assertEquals(values.size, attempts)
        }
    }

    @Test
    fun sellerClickIsASingleAuthenticatedPostWithCurrentRevision() {
        var attempts = 0
        val client = StoreClickClient(storeHttpClient().newBuilder().addInterceptor { chain ->
            val request = chain.request()
            attempts++
            assertEquals("POST", request.method)
            assertEquals("https://api.mylenses.app/v1/store/clicks", request.url.toString())
            assertEquals(setOf("X-Firebase-AppCheck", "X-Store-Contract", "X-MyLenses-Availability"), request.headers.names())
            assertEquals(listOf("presumed"), request.headers.values("X-MyLenses-Availability"))
            assertEquals("test-only", request.header("X-Firebase-AppCheck"))
            assertEquals(listOf("1"), request.headers.values("X-Store-Contract"))
            val body = checkNotNull(request.body)
            assertTrue(body.isOneShot())
            assertEquals("application/json", body.contentType().toString())
            val buffer = Buffer()
            body.writeTo(buffer)
            assertEquals("""{"market":"IT","shop_id":"$shop","source":"deals","revision":"$revision"}""", buffer.readUtf8())
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").header("X-Store-Contract", "1")
                .body("""{"ok":true}""".toResponseBody()).build()
        }.build())
        assertEquals(ClickResult.COUNTED, client.send(shop, ClickSource.DEALS, revision, "test-only"))
        assertEquals(1, attempts)
    }

    @Test
    fun originalPilotAndDuplicateConfirmationsCannotAuthorizeReadsOrClicks() = runBlocking {
        for (confirmations in listOf(emptyList(), listOf("0"), listOf("1", "1"), listOf("1,1"))) {
            var attempts = 0
            val factory = storeHttpClient().newBuilder().addInterceptor { chain ->
                attempts++
                val request = chain.request()
                assertEquals(listOf("1"), request.headers.values("X-Store-Contract"))
                val response = Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                    .code(200).message("OK")
                    .header("X-Store-Ttl-Ms", "30000")
                    .body("""{"ok":true}""".toResponseBody())
                confirmations.forEach { response.addHeader("X-Store-Contract", it) }
                response.build()
            }.build()
            val client = StoreClient(factory)
            val reply = client.get(StoreRequest.markets().key, "test-only", null)
            assertEquals(confirmations.singleOrNull(), reply.contract)
            val clicked = StoreClickClient(factory).send(shop, ClickSource.DEALS, revision, "test-only")
            assertEquals(ClickResult.INCOMPATIBLE, clicked)
            assertEquals(2, attempts)
        }
    }

    @Test
    fun confirmingTheProtocolDoesNotConfirmAnInvalidClickReceipt() {
        for (invalid in listOf("", "{}", "[]", """{"ok":false}""", """{"ok":"true"}""")) {
            val client = StoreClickClient(storeHttpClient().newBuilder().addInterceptor { chain ->
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                    .code(200).message("OK").header("X-Store-Contract", "1")
                    .body(invalid.toResponseBody()).build()
            }.build())
            assertEquals(ClickResult.FAILED, client.send(shop, ClickSource.DEALS, revision, "test-only"))
        }
    }

    @Test
    fun leaseHeaderIsReadOn200And304WithoutInventingAMissingValue() = runBlocking {
        var index = 0
        val client = StoreClient(storeHttpClient().newBuilder().addInterceptor { chain ->
            val response = Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .header("X-Store-Contract", "1")
                .code(if (index == 0) 200 else 304).message("OK").body("".toResponseBody())
            when (index++) {
                0 -> response.header("X-Store-Ttl-Ms", "30000")
                1 -> response.header("X-Store-Ttl-Ms", "7")
                2 -> response.header("X-Store-Ttl-Ms", "-1")
                3 -> response.addHeader("X-Store-Ttl-Ms", "8").addHeader("X-Store-Ttl-Ms", "9")
            }
            response.build()
        }.build())
        for (expected in listOf(30000L, 7L, null, null, null)) {
            val reply = client.get(StoreRequest.products("IT").key, "test-only", null)
            assertEquals("1", reply.contract)
            assertEquals(expected, reply.ttlMillis)
        }
    }

    @Test
    fun onlyFixedHttpsRoutesReceiveAppCheckAndConditionalHeaders() = runBlocking {
        val http = storeHttpClient()
        assertFalse(http.followRedirects)
        assertFalse(http.followSslRedirects)
        assertFalse(http.retryOnConnectionFailure)
        assertTrue(http.interceptors.isEmpty())
        assertNull(http.cache)

        // Capture the real Retrofit requests before DNS or sockets.
        val seen = mutableListOf<Request>()
        val client = StoreClient(http.newBuilder().addInterceptor { chain ->
            val request = chain.request()
            seen += request
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(503).message("Unavailable")
                .header("X-Store-Contract", "1")
                .header("Cache-Control", "private, no-store")
                .header("Retry-After", "25")
                .body("""{"error":"attestation_unavailable"}""".toResponseBody())
                .build()
        }.build())
        val queries = listOf(
            StoreRequest.markets(revision), StoreRequest.filters("IT"),
            StoreRequest.products("IT", StoreSearch(query = "Bausch & Lomb")),
            StoreRequest.deals("IT", evidence = DealEvidence.BOTH, revision = revision),
            StoreRequest.product("IT", variant, revision),
            StoreRequest.offers("IT", variant, StoreFormat(30, 2, variant), delivery = Delivery.FREE, revision = revision)
        )
        for (request in queries) {
            val reply = client.get(request.key, "test-only", if (request.key.cacheable) "W/\"tag\"" else null)
            assertEquals(503, reply.code)
            assertTrue(reply.noStore)
            assertEquals(25L, reply.retryAfter)
            assertEquals("attestation_unavailable", StoreDecoder.errorCode(reply))
        }
        val paths = listOf("markets", "filters", "products", "deals", "products/$variant", "products/$variant/offers")
        assertEquals(paths.map { "/v1/store/$it" }, seen.map { it.url.encodedPath })
        seen.forEachIndexed { index, request ->
            assertEquals("GET", request.method)
            assertEquals("https", request.url.scheme)
            assertEquals("api.mylenses.app", request.url.host)
            assertEquals("test-only", request.header("X-Firebase-AppCheck"))
            assertEquals(listOf("1"), request.headers.values("X-Store-Contract"))
            assertEquals(listOf("presumed"), request.headers.values("X-MyLenses-Availability"))
            assertNull(request.header("Authorization"))
            assertEquals(queries[index].key.params, request.url.queryParameterNames.associateWith {
                request.url.queryParameter(it)
            })
        }
        assertEquals("revision=$revision", seen.first().url.encodedQuery)
        assertNull(seen.first().header("If-None-Match"))
        assertNull(seen[2].header("If-None-Match"))
        assertEquals("W/\"tag\"", seen.last().header("If-None-Match"))
        client.get(StoreRequest.markets().key, "test-only", null)
        assertEquals(listOf("presumed"), seen.last().headers.values("X-MyLenses-Availability"))
        client.get(StoreRequest.products("FR").key, "test-only", null)
        assertNull(seen.last().header("X-MyLenses-Availability"))
    }
}
