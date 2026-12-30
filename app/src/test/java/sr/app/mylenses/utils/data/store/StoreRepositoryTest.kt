package sr.app.mylenses.utils.data.store

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import sr.app.mylenses.utils.data.store.StoreExamples.body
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
    private var elapsed = 0L
    private val requests = mutableListOf<StoreKey>()
    private val validators = mutableListOf<String?>()
    private val refreshes = mutableListOf<Boolean>()
    private val replies = ArrayDeque<StoreReply>()
    private val variant = StoreExamples.alba.id
    private val revision = StoreExamples.context.revision
    private val format = StoreExamples.format
    private val products = StoreRequest.products("IT", limit = 1)
    private val offers = StoreRequest.offers("IT", variant, format, limit = null, revision = revision)
    private fun ok(body: String, etag: String? = null, noStore: Boolean = false) =
        StoreReply("1", 200, body, etag, noStore, ttlMillis = 30_000)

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
        clock = clock,
        elapsedMillis = { elapsed }
    )

    @Test
    fun pilotOrOfflineDataCannotBePublishedOrRevalidated() = runTest {
        replies += ok(checkNotNull(javaClass.getResourceAsStream("/store/mobile.json")).bufferedReader().use { it.readText() })
        val invalid = StoreResult.Failure(StoreError.INVALID_RESPONSE)
        assertEquals(invalid, repository.load(StoreRequest.markets()))
        val filters = StoreRequest.filters("IT")
        for (invalidBody in listOf(
            body("filters").replace("\"publishable\":true", "\"publishable\":false"),
            body("filters").replace("\"catalog\"", "\"offline\""),
            body("filters").replace("\"catalog\"", "\"live\""),
            body("filters").replace("\"EUR\"", "\"USD\"")
        )) {
            replies += ok(invalidBody, TAG)
            assertEquals(invalid, repository.load(filters))
        }
        assertTrue(validators.all { it == null })
    }

    @Test
    fun evenValidBodiesAndTagsRequireConfirmationAndDoNotTriggerRetriesWithoutIt() = runTest {
        for (contract in listOf(null, "0", "1, 1", "True")) {
            for (status in listOf(200, 304, 401, 409)) {
                replies += ok(body("first"), TAG)
                read(products)
                assertNull(validators.last())
                replies += StoreReply(contract, status, body("first"), TAG, ttlMillis = 30_000)
                assertEquals(StoreResult.Failure(StoreError.INVALID_RESPONSE), repository.load(products))
                assertEquals(TAG, validators.last())
            }
        }
        assertFalse(refreshes.any { it })
    }

    @Test
    fun aContractFailureOnlyDropsValidatorsOfTheAffectedRevision() = runTest {
        replies += ok(body("first"), TAG)
        read(products)
        repository.discardRevision("f".repeat(64))
        replies += ok(body("first"), TAG)
        read(products)
        repository.discardRevision(revision)
        replies += ok(body("first"), TAG)
        read(products)
        assertEquals(listOf(null, TAG, null), validators)
    }

    @Test
    fun cacheExpiresFromStartOfAttestationEvenWhenTheWallClockStandsStill() = runTest {
        val store = StoreRepository(
            transport = { _, _, tag ->
                validators += tag
                replies.removeFirst()
            },
            tokens = {
                elapsed += 500L
                "token"
            },
            clock = clock,
            elapsedMillis = { elapsed }
        )
        val filters = StoreRequest.filters("IT")
        replies += ok(body("filters"), TAG)
        replies += StoreReply("1", 304, etag = TAG, ttlMillis = 1_000)
        replies += ok(body("filters"), TAG)
        replies += StoreReply("1", 304, etag = TAG, ttlMillis = 500)
        assertTrue(store.load(filters) is StoreResult.Loaded)
        elapsed = 29_499
        assertTrue((store.load(filters) as StoreResult.Loaded).revalidated)
        elapsed = 30_499
        assertFalse((store.load(filters) as StoreResult.Loaded).revalidated)
        assertEquals(StoreResult.Failure(StoreError.EXPIRED), store.load(filters))
        assertEquals(listOf(null, TAG, null, TAG), validators)
    }

    @Test
    fun marketCheckPinsTheExactRevisionAndCannotReuseThePreviousCatalog() = runTest {
        val request = StoreRequest.markets(revision)
        assertEquals(mapOf("revision" to revision), request.key.params)
        assertThrows(IllegalArgumentException::class.java) { StoreRequest.markets("old") }
        replies += ok(body("markets").replace(revision, "f".repeat(64)))
        assertEquals(StoreResult.Failure(StoreError.CATALOG_CHANGED), repository.load(request))
        replies += StoreReply("1", 409, body("changed_page"))
        assertEquals(StoreResult.Failure(StoreError.CATALOG_CHANGED), repository.load(request))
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
                ok(body("markets"))
            },
            tokens = {
                if (revokeOnToken) enabled = false
                "token"
            },
            elapsedMillis = { elapsed },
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
            replies.addAll(listOf(StoreReply("1", 401), ok(body("markets"))))
            read(request)
            replies += ok("invalid response")
            repository.load(request)
            replies += StoreReply("1", 429, retryAfter = 23)
            repeat(2) { repository.load(request) }
            val missing = StoreRepository({ _, _, _ -> error("Unexpected request") }, { null }, clock, elapsedMillis = { elapsed })
            missing.load(request)
            val offline = StoreRepository({ _, _, _ -> throw IOException("secret") }, { "token" }, clock, elapsedMillis = { elapsed })
            offline.load(request)
        }
        assertEquals(
            listOf("STORE_INVALID_RESPONSE", "STORE_RATE_LIMITED", "APPCHECK_UNAVAILABLE", "STORE_NETWORK"),
            warnings
        )
    }

    @Test
    fun approvedBackendResponsesPreserveIdentityAmountsLinksAndPagination() = runTest {
        for (name in listOf("markets", "filters", "first", "second", "detail", "offers", "deals", "without_link", "empty")) {
            replies += ok(body(name))
        }
        val market = read(StoreRequest.markets()).data.items.single().market
        val filters = read(StoreRequest.filters(market))
        assertEquals(revision, filters.context.revision)
        assertEquals(StoreSize(30, 1), filters.data.formats.single())
        val first = read(products)
        assertEquals(StoreExamples.alba, first.data.items.single())
        val next = checkNotNull(first.next)
        assertEquals(revision, next.key.params["revision"])
        assertEquals("1", next.key.params["offset"])
        val second = read(next)
        assertNull(second.data.items.single().options.single().best?.url)
        assertNull(second.next)
        val detail = read(StoreRequest.product(market, variant, revision)).data.product
        assertEquals(StoreExamples.alba.withoutPrices(), detail)
        val offer = read(offers).data.items.single()
        assertEquals(BigDecimal("0.6667"), offer.unitEur)
        assertEquals(2299L, offer.totalCents)
        assertEquals(2000L, offer.priceHistory(first.context.asOf).single().minimumCents)
        assertTrue(read(StoreRequest.deals(market, limit = 25, revision = revision)).data.items.isEmpty())
        assertEquals("prices", requests[2].params["include"])
        assertEquals("30", requests[5].params["pack"])
        assertEquals("1", requests[5].params["boxes"])
        assertEquals(revision, requests[5].params["revision"])
        val replaced = read(products)
        assertNull(replaced.data.items.single().options.single().best?.url)
        assertTrue(replaced.context.revision != revision)
        assertEquals(MarketStatus.EMPTY, (repository.load(products) as StoreResult.Inactive).context.status)
    }

    @Test
    fun onlyOneQuotedValidatorCanBeCachedAndRevalidated() = runTest {
        val request = StoreRequest.filters("IT")
        for (invalid in listOf("*", " * ", "plain", "W/*", "W/\"a\", \"b\"", "\"a b\"", "W/\"a\" x")) {
            replies.addAll(listOf(ok(body("filters"), invalid), StoreReply("1", 503)))
            read(request)
            assertTrue(repository.load(request) is StoreResult.Failure)
            assertEquals(listOf(null, null), validators.takeLast(2))
        }
        for (valid in listOf(TAG, "\"catalog\"")) {
            replies.addAll(listOf(ok(body("filters"), valid), StoreReply("1", 304, etag = valid, ttlMillis = 1000)))
            read(request)
            assertTrue(read(request).revalidated)
            assertEquals(valid, validators.last())
            repository.clearCache()
        }
    }

    @Test
    fun conditionalReadsRequireAttestationAndAnUnexpiredMatchingBody() = runTest {
        val request = StoreRequest.filters("it")
        replies += ok(body("filters"), TAG)
        replies += StoreReply("1", 304, etag = TAG, ttlMillis = 1_234)
        replies += StoreReply("1", 304, etag = TAG, ttlMillis = 12_345)
        replies += ok(body("filters"), TAG)
        read(request)
        val renewed = read(request)
        assertTrue(renewed.revalidated)
        assertEquals(1234L, renewed.ttlMillis)
        clock.now = Instant.parse("2026-12-19T00:00:00Z")
        assertEquals(StoreResult.Failure(StoreError.EXPIRED), repository.load(request))
        assertEquals(listOf(null, TAG, null, null), validators)
        assertEquals(List(4) { false }, refreshes)
    }

    @Test
    fun noStoreTextSearchAndOtherQueriesDoNotReuseValidators() = runTest {
        val request = products
        val response = ok(body("first"), TAG)
        replies += response
        replies += ok(body("first"), TAG, noStore = true)
        repeat(5) { replies += response }
        read(request)
        read(request)
        read(request)
        repeat(2) { read(StoreRequest.products("IT", StoreSearch(brand = "Test"), limit = 1)) }
        repeat(2) { read(StoreRequest.products("IT", StoreSearch(query = "Alba"), limit = 1)) }
        assertEquals(listOf(null, TAG, null, null, null, null, null), validators)
    }

    @Test
    fun aConflictDropsEveryValidatorAndNeverRestartsAnIndividualPage() = runTest {
        val page = ok(body("first"), TAG)
        val changed = StoreReply("1", 409, body("changed_page"))
        replies.addAll(listOf(page, changed, page, changed))
        repeat(2) {
            val first = read(products)
            assertEquals(StoreResult.Failure(StoreError.CATALOG_CHANGED), repository.load(checkNotNull(first.next)))
        }
        assertEquals(4, requests.size)
        assertEquals(listOf(null, "1", null, "1"), requests.map { it.params["offset"] })
        assertTrue(validators.all { it == null })
    }

    @Test
    fun aDeniedCatalogAndMissingOrInvalidLeasesCannotRenewAnOldPrice() = runTest {
        val page = ok(body("first"), TAG)
        for (lease in listOf(null, -1L, 0L, 30_001L)) {
            for (status in listOf(200, 304)) {
                replies += page
                read(products)
                assertNull(validators.last())
                replies += StoreReply("1", status, body("first"), TAG, ttlMillis = lease)
                assertTrue(repository.load(products) is StoreResult.Failure)
                assertEquals(TAG, validators.last())
            }
        }
        replies.addAll(listOf(page, StoreReply("1", 503, """{"error":"android_unavailable"}"""),
            StoreReply("1", 304, etag = TAG, ttlMillis = 30_000), ok(body("without_link"))))
        read(products)
        assertEquals(StoreResult.Failure(StoreError.ANDROID_UNAVAILABLE), repository.load(products))
        val fresh = read(products)
        assertFalse(fresh.revalidated)
        assertNull(fresh.data.items.single().options.single().best?.url)
        assertEquals(listOf(null, TAG, null, null), validators.takeLast(4))
    }

    @Test
    fun unauthorizedRefreshesOnceWithoutReusingTheFirstCredentialOrCache() = runTest {
        val request = StoreRequest.filters("IT")
        replies.addAll(listOf(ok(body("filters"), TAG), StoreReply("1", 401), StoreReply("1", 401)))
        read(request)
        assertEquals(StoreResult.Failure(StoreError.UNAUTHORIZED), repository.load(request))
        assertEquals(listOf(false, false, true), refreshes)
        assertEquals(listOf(null, TAG, null), validators)
    }

    @Test
    fun serverCooldownStopsEvenConditionalReadsAndSurvivesCacheClear() = runTest {
        val request = StoreRequest.markets()
        replies += StoreReply("1", 429, retryAfter = 23)
        replies += StoreReply("1", 503, """{"error":"attestation_unavailable"}""", retryAfter = 60)
        assertEquals(StoreResult.Failure(StoreError.RATE_LIMITED, 23), repository.load(request))
        repository.clearCache()
        clock.now = clock.now.plusSeconds(120)
        assertEquals(StoreResult.Failure(StoreError.RATE_LIMITED, 23), repository.load(request))
        elapsed = 1_100
        assertEquals(StoreResult.Failure(StoreError.RATE_LIMITED, 22), repository.load(request))
        elapsed = 22_999
        val batch = StoreRequest.batch("IT", listOf(variant), revision)
        assertEquals(StoreResult.Failure(StoreError.RATE_LIMITED, 1), repository.load(batch))
        assertEquals(1, requests.size)
        elapsed = 23_000
        val failure = StoreResult.Failure(StoreError.ATTESTATION_UNAVAILABLE, 60)
        assertEquals(failure, repository.load(request))
        assertEquals(failure, repository.load(StoreRequest.filters("IT")))
        assertEquals(2, refreshes.size)
        repository.discardRevision(revision)
        repository.clearCache()
        elapsed = 82_999
        val pinned = StoreRequest.catalog("IT", StoreSearch(), revision, anchor = variant)
        assertEquals(StoreResult.Failure(StoreError.ATTESTATION_UNAVAILABLE, 1), repository.load(pinned))
        assertEquals(2, requests.size)
        replies += ok(body("markets"))
        elapsed = 83_000
        read(request)
        assertEquals(3, refreshes.size)
        assertEquals(3, requests.size)
    }

    @Test
    fun aRateLimitWithoutAPositiveWaitDoesNotAuthorizeKeepingPrices() = runTest {
        var withdrawals = 0
        for (invalid in listOf(null, 0L, -1L)) {
            replies += StoreReply("1", 429, retryAfter = invalid)
            val result = withContext(StoreValidation(retainOnNetwork = true) { withdrawals++ }) {
                repository.load(products)
            }
            assertEquals(StoreResult.Failure(StoreError.INVALID_RESPONSE), result)
        }
        assertEquals(3, withdrawals)
        assertEquals(3, requests.size)
    }

    @Test
    fun supplementalReadsCanKeepValidRowsOnlyOnTransportFailureOrRateLimit() = runTest {
        var withdrawals = 0
        suspend fun supplemental(store: StoreRepository = repository) =
            withContext(StoreValidation(retainOnNetwork = true) { withdrawals++ }) {
                store.load(StoreRequest.catalog("IT", StoreSearch(), revision))
            }

        val offline = StoreRepository({ _, _, _ -> throw IOException() }, { "token" }, clock, { elapsed })
        assertEquals(StoreResult.Failure(StoreError.NETWORK), supplemental(offline))
        replies += StoreReply("1", 429, retryAfter = 2)
        repeat(2) { assertEquals(StoreResult.Failure(StoreError.RATE_LIMITED, 2), supplemental()) }
        assertEquals(1, requests.size)
        assertEquals(0, withdrawals)
        withContext(StoreValidation { withdrawals++ }) { repository.load(products) }
        assertEquals(1, withdrawals)
        elapsed = 2_000
        replies += StoreReply("1", 503, """{"error":"android_unavailable"}""")
        assertEquals(StoreResult.Failure(StoreError.ANDROID_UNAVAILABLE), supplemental())
        assertEquals(2, withdrawals)
        replies += StoreReply("1", 409)
        assertEquals(StoreResult.Failure(StoreError.CATALOG_CHANGED), supplemental())
        assertEquals(3, withdrawals)
        replies += StoreReply("1", 401)
        replies += StoreReply("1", 429, retryAfter = 2)
        assertEquals(StoreResult.Failure(StoreError.RATE_LIMITED, 2), supplemental())
        assertTrue(withdrawals > 3)
        assertEquals(listOf(false, true), refreshes.takeLast(2))
    }

    @Test
    fun aPrivateLookupCannotReuseAnEtagOrAcceptAnUnconfirmedBody() = runTest {
        val pin = CatalogExamples.revision
        val search = StoreSearch(query = "Bora")
        val bora = "7d4bb53a-0992-4b49-85cb-f74c42e8f3ed"
        val lookups = listOf(
            StoreRequest.catalog("IT", search, pin) to "selected",
            StoreRequest.catalog("IT", StoreSearch(), pin, anchor = variant, limit = 1) to "first",
            StoreRequest.filters("IT", search.copy(drops = true), pin) to "zero",
            StoreRequest.batch("IT", listOf(bora), pin) to "found"
        )
        for ((request, name) in lookups) {
            val payload = CatalogExamples.body(name)
            repeat(2) {
                replies += ok(payload, noStore = true)
                assertFalse(read(request).revalidated)
            }
            for (bad in listOf(
                ok(payload), ok(payload, TAG, noStore = true),
                StoreReply("1", 304, etag = TAG, ttlMillis = 30_000)
            )) {
                replies += bad
                assertEquals(StoreResult.Failure(StoreError.INVALID_RESPONSE), repository.load(request))
            }
        }
        assertTrue(validators.all { it == null })
        assertEquals(lookups.size * 5, requests.size)
    }

    @Test
    fun onlyAStillValidMatchingPageCanServeA304AndValidatorsRemainBounded() = runTest {
        val pin = CatalogExamples.revision
        val first = StoreRequest.catalog("IT", StoreSearch(), pin, limit = 1)
        val second = StoreRequest.catalog("IT", StoreSearch(), pin, offset = 1, limit = 1)
        val initial = ok(CatalogExamples.body("first"), TAG)
        replies += initial
        replies += ok(CatalogExamples.body("second"), TAG)
        replies += StoreReply("1", 304, etag = TAG, ttlMillis = 1_000)
        val old = read(first)
        read(second)
        val renewed = read(first)
        assertTrue(renewed.revalidated)
        assertEquals(old.data, renewed.data)
        assertEquals(second.key, renewed.next?.key)
        elapsed = 1_000
        replies += StoreReply("1", 304, etag = TAG, ttlMillis = 30_000)
        replies += initial
        assertFalse(read(first).revalidated)
        assertEquals(listOf(null, null, TAG, null, null), validators)
        // Twelve other distinct filter sets evict both pages from the session LRU.
        repeat(12) {
            replies += ok(CatalogExamples.body("empty"), TAG)
            read(StoreRequest.catalog("IT", StoreSearch(pack = 100 + it), pin))
        }
        replies += initial
        read(first)
        assertTrue(validators.takeLast(13).all { it == null })
    }

    @Test
    fun cancelledTransportCompletingLateCannotSeedAValidatorOrWithdrawANewerView() = runTest {
        val entered = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        var withdrawals = 0
        val store = StoreRepository(
            transport = { _, _, tag ->
                validators += tag
                entered.complete(Unit)
                withContext(NonCancellable) { finish.await() }
                ok(CatalogExamples.body("first"), TAG)
            },
            tokens = { "token" },
            clock = clock,
            elapsedMillis = { elapsed }
        )
        val page = StoreRequest.catalog("IT", StoreSearch(), CatalogExamples.revision, limit = 1)
        val stale = launch(StoreValidation { withdrawals++ }) { store.load(page) }
        entered.await()
        stale.cancel()
        finish.complete(Unit)
        stale.join()
        assertTrue(stale.isCancelled)
        assertTrue(store.load(page) is StoreResult.Loaded)
        assertEquals(listOf(null, null), validators)
        assertEquals(0, withdrawals)
    }

    @Test
    fun inactiveMarketOverridesExistingPricesAndNeverFallsBackToItaly() = runTest {
        val request = products
        val prices = ok(body("first"), TAG)
        replies += prices
        read(request)
        for (status in listOf("disabled", "empty", "unsupported")) {
            val market = if (status == "unsupported") "FR" else "IT"
            val inactive = body("first").replace("\"ready\"", "\"$status\"").replace("\"IT\"", "\"$market\"")
            replies += ok(inactive)
            val result = repository.load(StoreRequest.products(market, limit = 1))
            if (market != "IT") assertEquals(StoreResult.Failure(StoreError.INVALID_RESPONSE), result)
            else assertEquals(status, (result as StoreResult.Inactive).context.status.name.lowercase())
            assertEquals(market, requests.last().params["market"])
            replies += prices
            read(request)
            assertNull(validators.last())
        }
    }

    @Test
    fun malformedStaleOrUnsafeDataNeverBecomesAPrice() = runTest {
        val data = body("offers")
        val request = offers
        for (bad in listOf(
            "{}",
            data.replace("\"green\"", "\"red\""),
            data.replace("\"IT\"", "\"DE\""),
            data.replace("\"pack\":30", "\"pack\":3"),
            data.replace("\"total_cents\":2299", "\"total_cents\":2298"),
            data.replace("\"next_offset\":null", "\"next_offset\":0")
        )) {
            replies += ok(bad)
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
            replies += StoreReply("1", code, """{"error":"android_unavailable"}""")
            assertEquals(StoreResult.Failure(reason), repository.load(request))
        }
        assertEquals(4, requests.size)
    }

    @Test
    fun missingAttestationAndIoFailureAreLocalButCancellationPropagates() = runTest {
        val request = StoreRequest.markets()
        val offline = StoreTransport { _, _, _ -> throw IOException() }
        val missing = StoreRepository(offline, { null }, elapsedMillis = { elapsed })
        assertEquals(StoreResult.Failure(StoreError.ATTESTATION_FAILED), missing.load(request))
        assertEquals(StoreResult.Failure(StoreError.NETWORK), StoreRepository(offline, { "sdk" }, elapsedMillis = { elapsed }).load(request))
        try {
            StoreRepository(offline, { throw CancellationException() }, elapsedMillis = { elapsed }).load(request)
            throw AssertionError("Cancellation swallowed")
        } catch (_: CancellationException) {
            // Expected when leaving the Store.
        }
    }

    @Test
    fun refuseUnsafePathsObviousPrescriptionsAndInvalidFiltersBeforeNetworking() {
        assertThrows(IllegalArgumentException::class.java) { StoreRequest.product("IT", "../admin", revision) }
        assertThrows(IllegalArgumentException::class.java) { StoreRequest.products("", limit = 101) }
        assertThrows(IllegalArgumentException::class.java) { StoreRequest.deals("IT", limit = 0, revision = revision) }
        assertThrows(IllegalArgumentException::class.java) { StoreSearch(query = "Dailies -2,50") }
        assertThrows(IllegalArgumentException::class.java) { StoreSearch(brand = "Acuvue SPH") }
        assertThrows(IllegalArgumentException::class.java) { StoreSearch(query = "a@b.it") }
        assertThrows(IllegalArgumentException::class.java) { StoreFormat(0, 1, format.formatId) }
    }

    @Test
    fun successfulRefreshAndMissing304BodyHaveBoundedRetries() = runTest {
        val request = StoreRequest.filters("IT")
        replies.addAll(listOf(StoreReply("1", 401), ok(body("filters"), TAG)))
        assertFalse(read(request).revalidated)
        assertEquals(listOf(false, true), refreshes)
        repository.clearCache()
        replies.addAll(listOf(StoreReply("1", 304), StoreReply("1", 304)))
        assertEquals(StoreResult.Failure(StoreError.INVALID_RESPONSE), repository.load(request))
        assertEquals(List<String?>(4) { null }, validators)
    }

    @Test
    fun unrankedPresumedSellerLimitsTheEntirePageEvenOn304() = runTest {
        val seller = StoreExamples.presumed.copy(
            shopId = StoreExamples.id("another seller"), shippingCents = null, totalCents = null
        )
        val cutoff = seller.deadline
        clock.now = cutoff.minusSeconds(12)
        val winner = StoreExamples.best.copy(
            verifiedAt = clock.now.toString(), greenUntil = cutoff.plusSeconds(600).toString(),
            validUntil = cutoff.plusSeconds(600).toString()
        )
        val rows = JsonArray(listOf(Json.encodeToJsonElement(winner), Json.encodeToJsonElement(seller)))
        val page = JsonObject(StoreExamples.data.getValue("offers").jsonObject + mapOf(
            "as_of" to JsonPrimitive(clock.now.toString()), "valid_until" to JsonPrimitive(winner.validUntil),
            "count" to JsonPrimitive(2), "total" to JsonPrimitive(2), "items" to rows
        )).toString()
        replies += ok(page, TAG)
        val first = read(offers)
        assertEquals(cutoff, first.context.expiresAt)
        assertEquals(seller, first.data.items.last())
        assertFalse(first.data.items.last().comparable)
        elapsed = 8_000
        clock.now = cutoff.minusSeconds(4)
        replies += StoreReply("1", 304, etag = TAG, ttlMillis = 30_000)
        val renewed = read(offers)
        assertTrue(renewed.revalidated)
        assertEquals(cutoff, renewed.context.expiresAt)
        elapsed = 12_000
        clock.now = cutoff
        replies += ok(page, TAG)
        assertEquals(StoreResult.Failure(StoreError.EXPIRED), repository.load(offers))
        assertEquals(listOf(null, TAG, null), validators)
    }

    @Test
    fun unknownDeliveryAndUnverifiedLinksRemainUnavailable() = runTest {
        val data = body("offers")
            .replace("\"shipping_cents\":299", "\"shipping_cents\":null")
            .replace("\"total_cents\":2299", "\"total_cents\":null")
        replies += ok(data)
        val offer = read(offers).data.items.single()
        assertNull(offer.shippingCents)
        assertNull(offer.totalCents)
        assertNull(offer.deliveredUnitEur)
    }

    @Test
    fun stalePriceAndUnexpectedRevisionAreRejectedEvenWithAPlausiblePage() = runTest {
        replies += ok(body("offers").replace("2026-12-19T08:00:01.000001", "2026-12-18T08:01:00.000000"))
        assertEquals(StoreResult.Failure(StoreError.EXPIRED), repository.load(offers))
        replies += ok(body("detail").replace(revision, "f".repeat(64)))
        assertEquals(StoreResult.Failure(StoreError.CATALOG_CHANGED),
            repository.load(StoreRequest.product("IT", variant, revision)))
    }

    private class TestClock : Clock() {
        var now: Instant = Instant.parse("2026-12-18T08:01:00Z")
        override fun instant() = now
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = fixed(now, zone)
    }

    private companion object {
        const val TAG = "W/\"catalog\""
    }
}
