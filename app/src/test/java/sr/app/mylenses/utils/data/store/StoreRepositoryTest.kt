package sr.app.mylenses.utils.data.store

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import sr.app.mylenses.utils.log.recordedWarnings
import java.io.IOException
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

class StoreRepositoryTest {
    private val clock = TestClock()
    private val requests = mutableListOf<StoreKey>()
    private val validators = mutableListOf<String?>()
    private val refreshes = mutableListOf<Boolean>()
    private val replies = ArrayDeque<StoreReply>()
    private val fixture = Json.parseToJsonElement(
        checkNotNull(javaClass.getResourceAsStream("/store/mobile.json")).bufferedReader().use { it.readText() }
    ).jsonObject
    private val repository = StoreRepository(
        transport = { key, token, etag ->
            assertEquals(if (refreshes.last()) "fresh" else "sdk", token)
            requests += key
            validators += etag
            replies.removeFirst()
        },
        tokens = { force ->
            refreshes += force
            if (force) "fresh" else "sdk"
        },
        clock = clock
    )

    // Keep the original offline backend fixture as a negative control.
    private fun body(key: String) = fixture.getValue(key).toString()
        .replace("\"publishable\":false", "\"publishable\":true")
        .replace("\"mode\":\"offline\"", "\"mode\":\"live\"")

    @Test
    fun pilotOrOfflineDataCannotBePublishedOrRevalidated() = runTest {
        replies += StoreReply(200, fixture.getValue("markets").toString())
        val invalid = StoreResult.Failure(StoreError.INVALID_RESPONSE)
        assertEquals(invalid, repository.load(StoreRequest.markets()))
        val filters = StoreRequest.filters("IT")
        for (invalidBody in listOf(
            body("filters").replace("\"publishable\":true", "\"publishable\":false"),
            body("filters").replace("\"live\"", "\"offline\""),
            body("filters").replace("\"EUR\"", "\"USD\"")
        )) {
            replies += StoreReply(200, invalidBody, TAG)
            assertEquals(invalid, repository.load(filters))
        }
        assertTrue(validators.all { it == null })
    }

    @Test
    fun remoteRevocationStopsRequestsBeforeAndDuringAttestationAndRejectsLateReplies() = runTest {
        var enabled = false
        var attempts = 0
        var revokeOnToken = true
        val store = StoreRepository(
            transport = { _, _, _ ->
                attempts++
                enabled = false
                StoreReply(200, body("markets"))
            },
            tokens = {
                if (revokeOnToken) enabled = false
                "token"
            },
            enabled = { enabled }
        )
        val blocked = StoreResult.Failure(StoreError.ANDROID_UNAVAILABLE)
        assertEquals(blocked, store.load(StoreRequest.markets()))
        enabled = true
        assertEquals(blocked, store.load(StoreRequest.markets()))
        assertEquals(0, attempts)
        enabled = true
        revokeOnToken = false
        assertEquals(blocked, store.load(StoreRequest.markets()))
        assertEquals(1, attempts)
    }

    private suspend fun <T> read(request: StoreRequest<T>) =
        repository.load(request) as StoreResult.Loaded<T>

    @Test
    fun warnsOnlyOnFinalFailuresAndSkipsCooldownAndRecoveredRefresh() = runTest {
        val request = StoreRequest.markets()
        val warnings = recordedWarnings {
            replies.addAll(listOf(StoreReply(401), StoreReply(200, body("markets"))))
            read(request)
            replies += StoreReply(200, "invalid response")
            repository.load(request)
            replies += StoreReply(429, retryAfter = 23)
            repeat(2) { repository.load(request) }
            val missing = StoreRepository({ _, _, _ -> error("Unexpected request") }, { null }, clock)
            missing.load(request)
            val offline = StoreRepository({ _, _, _ -> throw IOException("secret") }, { "token" }, clock)
            offline.load(request)
        }
        assertEquals(
            listOf("STORE_INVALID_RESPONSE", "STORE_RATE_LIMITED", "APPCHECK_UNAVAILABLE", "STORE_NETWORK"),
            warnings
        )
    }

    @Test
    fun sixBackendResponsesPreserveStockAmountsAndPagination() = runTest {
        for (name in listOf("markets", "filters", "products", "detail", "offers", "deals")) {
            replies += StoreReply(200, body(name))
        }
        val markets = read(StoreRequest.markets()).data
        assertTrue(markets.publishable)
        val market = markets.items.single().market
        val filters = read(StoreRequest.filters(market))
        val revision = filters.context!!.revision
        val format = filters.data.formats.first()
        val products = read(StoreRequest.products(market, revision = revision))
        val item = products.data.items.single()
        assertEquals(0L, item.options.first().best!!.shippingCents)
        assertNull(item.options[1].best)
        assertNull(products.next)
        val detail = read(StoreRequest.product(market, item.id, revision))
        assertEquals(item.id, detail.data.product.id)
        val offer = read(StoreRequest.offers(market, item.id, format, revision = revision)).data.items.first()
        assertEquals(BigDecimal("0.5833"), offer.unitEur)
        assertEquals(1750L, offer.totalCents)
        val deals = read(StoreRequest.deals(market, limit = 1))
        assertEquals(1300L, deals.data.items.single().gapCents)
        assertNull(deals.data.items.single().history)
        assertEquals("1", deals.next!!.key.params["offset"])
        assertEquals(revision, deals.next.key.params["revision"])
        assertEquals("prices", requests[2].params["include"])
        assertEquals("30", requests[4].params["pack"])
        assertEquals("1", requests[4].params["boxes"])
    }

    @Test
    fun conditionalReadsRequireAttestationAndAnUnexpiredMatchingBody() = runTest {
        val request = StoreRequest.filters("it")
        replies += StoreReply(200, body("filters"), TAG)
        replies += StoreReply(304)
        replies += StoreReply(304)
        replies += StoreReply(200, body("filters"), TAG)
        read(request)
        assertTrue(read(request).revalidated)
        clock.now = Instant.parse("2026-12-16T14:00:00Z")
        assertEquals(StoreResult.Failure(StoreError.EXPIRED), repository.load(request))
        assertEquals(listOf(null, TAG, null, null), validators)
        assertEquals(List(4) { false }, refreshes)
    }

    @Test
    fun noStoreTextSearchAndOtherQueriesDoNotReuseValidators() = runTest {
        val request = StoreRequest.products("IT")
        val response = StoreReply(200, body("products"), TAG)
        replies += response
        replies += StoreReply(200, body("products"), TAG, noStore = true)
        repeat(5) { replies += response }
        read(request)
        read(request)
        read(request)
        repeat(2) { read(StoreRequest.products("IT", StoreSearch(brand = "Alcon"))) }
        repeat(2) { read(StoreRequest.products("IT", StoreSearch(query = "Dailies Total 1"))) }
        assertEquals(listOf(null, TAG, null, null, null, null, null), validators)
    }

    @Test
    fun changedCatalogRestartsOnlyOnceAndKeepsFilters() = runTest {
        val request = StoreRequest.deals("IT", StoreSearch(pack = 90), limit = 1)
        val page = StoreReply(200, body("deals"), TAG)
        val changed = StoreReply(409, """{"error":"catalog_changed"}""")
        replies.addAll(listOf(page, changed, page, changed, changed))
        val first = read(request)
        val replacement = read(first.next!!)
        assertTrue(replacement.restarted)
        assertEquals(request.key, requests.last())
        assertNull(validators.last())
        assertEquals("90", requests[1].params["pack"])
        assertEquals(StoreResult.Failure(StoreError.CATALOG_CHANGED), repository.load(replacement.next!!))
        assertEquals(5, requests.size)
    }

    @Test
    fun unauthorizedRefreshesOnceWithoutReusingTheFirstCredentialOrCache() = runTest {
        val request = StoreRequest.filters("IT")
        replies.addAll(listOf(StoreReply(200, body("filters"), TAG), StoreReply(401), StoreReply(401)))
        read(request)
        assertEquals(StoreResult.Failure(StoreError.UNAUTHORIZED), repository.load(request))
        assertEquals(listOf(false, false, true), refreshes)
        assertEquals(listOf(null, TAG, null), validators)
    }

    @Test
    fun serverCooldownStopsEvenConditionalReadsAndSurvivesCacheClear() = runTest {
        val request = StoreRequest.markets()
        replies += StoreReply(429, retryAfter = 23)
        replies += StoreReply(503, """{"error":"attestation_unavailable"}""", retryAfter = 60)
        assertEquals(StoreResult.Failure(StoreError.RATE_LIMITED, 23), repository.load(request))
        repository.clearCache()
        clock.now = clock.now.plusMillis(1100)
        assertEquals(StoreResult.Failure(StoreError.RATE_LIMITED, 22), repository.load(request))
        clock.now = clock.now.plusSeconds(22)
        val failure = StoreResult.Failure(StoreError.ATTESTATION_UNAVAILABLE, 60)
        assertEquals(failure, repository.load(request))
        assertEquals(failure, repository.load(StoreRequest.filters("IT")))
        assertEquals(2, refreshes.size)
    }

    @Test
    fun inactiveMarketOverridesExistingPricesAndNeverFallsBackToItaly() = runTest {
        val request = StoreRequest.products("IT")
        val prices = StoreReply(200, body("products"), TAG)
        replies += prices
        read(request)
        for (status in listOf("disabled", "empty", "unsupported")) {
            val market = if (status == "unsupported") "FR" else "IT"
            val inactive = body("products").replace("\"ready\"", "\"$status\"").replace("\"IT\"", "\"$market\"")
            replies += StoreReply(200, inactive)
            val result = repository.load(StoreRequest.products(market)) as StoreResult.Inactive
            assertEquals(status, result.context.status.name.lowercase())
            assertEquals(market, requests.last().params["market"])
            replies += prices
            read(request)
            assertNull(validators.last())
        }
    }

    @Test
    fun malformedStaleOrUnsafeDataNeverBecomesAPrice() = runTest {
        val data = body("offers")
        val request = StoreRequest.offers("IT", "alcon-dailies-total-1", StoreFormat(30, 1))
        for (bad in listOf(
            "{}",
            data.replace("https://", "http://"),
            data.replace("\"IT\"", "\"DE\""),
            data.replace("\"pack\":30", "\"pack\":3"),
            data.replace("\"total_cents\":1750", "\"total_cents\":1749"),
            data.replace("\"next_offset\":null", "\"next_offset\":0")
        )) {
            replies += StoreReply(200, bad)
            assertEquals(StoreResult.Failure(StoreError.INVALID_RESPONSE), repository.load(request))
        }
    }

    @Test
    fun onlyDocumentedErrorsTriggerRetries() = runTest {
        val request = StoreRequest.markets()
        for ((code, reason) in listOf(
            400 to StoreError.INVALID_PARAMETERS, 404 to StoreError.NOT_FOUND,
            503 to StoreError.ANDROID_UNAVAILABLE, 502 to StoreError.HTTP
        )) {
            replies += StoreReply(code, """{"error":"android_unavailable"}""")
            assertEquals(StoreResult.Failure(reason), repository.load(request))
        }
        assertEquals(4, requests.size)
    }

    @Test
    fun missingAttestationAndIoFailureAreLocalButCancellationPropagates() = runTest {
        val request = StoreRequest.markets()
        val offline = StoreTransport { _, _, _ -> throw IOException() }
        val missing = StoreRepository(offline, { null })
        assertEquals(StoreResult.Failure(StoreError.ATTESTATION_FAILED), missing.load(request))
        assertEquals(StoreResult.Failure(StoreError.NETWORK), StoreRepository(offline, { "sdk" }).load(request))
        try {
            StoreRepository(offline, { throw CancellationException() }).load(request)
            throw AssertionError("Cancellation swallowed")
        } catch (_: CancellationException) {
            // Expected when leaving the Store.
        }
    }

    @Test
    fun refuseUnsafePathsObviousPrescriptionsAndInvalidFiltersBeforeNetworking() {
        assertThrows(IllegalArgumentException::class.java) { StoreRequest.product("IT", "../admin") }
        assertThrows(IllegalArgumentException::class.java) { StoreRequest.products("", limit = 101) }
        assertThrows(IllegalArgumentException::class.java) { StoreRequest.deals("IT", limit = 0) }
        assertThrows(IllegalArgumentException::class.java) { StoreSearch(query = "Dailies -2,50") }
        assertThrows(IllegalArgumentException::class.java) { StoreSearch(brand = "Acuvue SPH") }
        assertThrows(IllegalArgumentException::class.java) { StoreSearch(query = "a@b.it") }
        assertThrows(IllegalArgumentException::class.java) { StoreFormat(0, 1) }
    }

    @Test
    fun successfulRefreshAndMissing304BodyHaveBoundedRetries() = runTest {
        val request = StoreRequest.filters("IT")
        replies.addAll(listOf(StoreReply(401), StoreReply(200, body("filters"), TAG)))
        assertFalse(read(request).revalidated)
        assertEquals(listOf(false, true), refreshes)
        repository.clearCache()
        replies.addAll(listOf(StoreReply(304), StoreReply(304)))
        assertEquals(StoreResult.Failure(StoreError.INVALID_RESPONSE), repository.load(request))
        assertEquals(List<String?>(4) { null }, validators)
    }

    @Test
    fun unknownDeliveryAndManualObservationKeepTheirMeaning() = runTest {
        val data = body("offers")
            .replace("\"shipping_cents\":0", "\"shipping_cents\":null")
            .replace("\"total_cents\":1750", "\"total_cents\":null")
            .replace("\"delivered_unit_eur\":\"0.5833\"", "\"delivered_unit_eur\":null")
            .replace("\"observed_at\":\"2026-12-15T14:00:00+00:00\"", "\"observed_at\":\"2026-12-15\"")
        replies += StoreReply(200, data)
        val offer = read(StoreRequest.offers("IT", "alcon-dailies-total-1", StoreFormat(30, 1))).data.items.first()
        assertNull(offer.shippingCents)
        assertNull(offer.totalCents)
        assertNull(offer.deliveredUnitEur)
        assertEquals("2026-12-15", offer.observedAt)
    }

    private class TestClock : Clock() {
        var now: Instant = Instant.parse("2026-12-15T14:01:00Z")
        override fun instant() = now
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = fixed(now, zone)
    }

    private companion object {
        const val TAG = "W/\"catalog\""
    }
}
